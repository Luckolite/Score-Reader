# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Unified print predictions and optional in-process page decoder."""

from pathlib import Path
import tempfile

import cv2
import numpy as np
from sheet_music_recognition import reader as R, write_musicxml
from sheet_music_recognition.whitening import PaperBackgroundWhitening
from .onnx_backend import Backend, MODEL_SHA256
from .tone import prepare_with_context
from .tone_guard import ambiguous


class Paper(PaperBackgroundWhitening):
    def __init__(self, backend):
        self.net = backend

    def correct(self, gray, labels):
        self.labels = labels
        try:
            result = super().correct(gray, labels)
            if hasattr(self, "uncertain_context"):
                from .join import joins

                gaps = joins(gray)
                if len(gaps) >= 2:
                    out = result.decoder_gray.copy()
                    for x, y, z, w in gaps:
                        out[y:z, x - 1 : x + 2] = 0
                    return self._result(gray, out, result.raw_sha256)
            return result
        finally:
            self.labels = None

    def _inference(self, features):
        height, width = features.shape[1:]
        shape = (1, 6, height, width)
        if getattr(self, "uncertain_context", False):
            classes = np.zeros(shape, dtype=np.float32)
        else:
            labels = cv2.resize(
                self.labels, (width, height), interpolation=cv2.INTER_NEAREST_EXACT
            )
            classes = np.empty(shape, dtype=np.float32)
            for i in range(6):
                classes[0, i] = labels == i
        paper, contrast = self.net.shading(features[None], classes)
        return paper[0, 0], contrast[0, 0]


class Reader(R.Interpreter):
    """Single-session print reader. Only the page-level state is worker-local.

    Supply a physical ONNX path or an existing backend with model_sha256,
    segment(float32[N,1,320,320]) -> uint8[N,320,320] and
    shading(features, classes) -> (paper, contrast) float32[1,1,H,W].
    A decoder(options, pixels) callback synchronously processes each page
    request in process. It must write the UTF-8 JSON result to options[1]
    and support the same crop, meter and review requests as the Java core.
    The host owns the backend and decoder lifetimes.
    """

    def __init__(self, backend=None, threads=2, *, model_path=None, decoder=None):
        if not 1 <= threads <= 32:
            raise ValueError("threads must be 1..32")
        if decoder is not None and not callable(decoder):
            raise TypeError("Expected a callable page decoder")
        self._inprocess_decoder = decoder
        self.jar = Path(R.__file__).with_name("interpreter.jar")
        if decoder is None and not self.jar.is_file():
            raise RuntimeError(
                "Core JAR missing: run python scripts/build_java.py before installing from source"
            )
        if backend is not None and model_path is not None:
            raise ValueError("Choose either a backend or a model path")
        self._model_path = None
        if backend is None:
            self._model_path = (
                Path(model_path)
                if model_path is not None
                else self.jar.parent / "data" / "printed-score-v11.onnx"
            )
            backend = Backend(self._model_path)
        if backend.model_sha256 != MODEL_SHA256:
            raise ValueError("Unexpected print network")
        self.runtime = backend
        self.model_sha256 = backend.model_sha256
        self._threads = threads
        self.edge = R._tile_edges()
        self._pending_model = self._tile_layout = self._decoder_scope = (
            self._reusable_decoder
        ) = None
        self._last_page_prediction = self.ocr = None
        self._page_layout = "auto"
        self._retry_uncertain = True
        self.paper_whitening = Paper(backend)

    def _cacheable_predictor(self):
        return getattr(self.predict, "__func__", None) is Reader.predict

    def _new_review_worker(self):
        # Do not inherit page-specific context or attach a second session.
        return Reader(self.runtime, self._threads, decoder=self._inprocess_decoder)

    def _predict_review(self, worker, gray):
        # V11 receives the decoder's requested raster without a second frame transform.
        return worker.predict(gray)

    def _ocr_words(self, gray):
        from .digits import numerals

        return numerals(gray)

    def _decode_page(self, *a, **kw):
        page = super()._decode_page(*a, **kw)
        page["paperWhitening"].update(
            policy="joint-paper", modelSha256=self.model_sha256
        )
        return page

    def predict(self, gray):
        h, w = gray.shape

        def axis(n):
            return [slice(i, i + min(n, 320)) for i in R.tile_starts(n)]

        rows, columns = axis(h), axis(w)
        windows = list(R._tile_windows(h, w, self.edge, rows, columns))
        # Both pinned V4 hosts consume bytes and run each tile independently.
        # Keep the documented float32 batch contract for all other backends.
        byte_tiles = getattr(self.runtime, "independent_byte_tiles", False) is True
        independent = byte_tiles or type(self.runtime) is Backend
        repeats = (R._repeated_tile_plan(gray, rows, columns)
                   if independent and len(windows) > 1 else None)
        cache = {}
        labels = np.zeros_like(gray)
        for start in range(0, len(windows), 8):
            chunk = windows[start : start + 8]
            unique, sources = [], []
            for region, _ in chunk:
                key, keep = next(repeats) if repeats is not None else (None, False)
                previous = cache.pop(key, None)
                # A sample hash or CRC match alone never certifies a repeated tile.
                if previous is not None and np.array_equal(gray[region], gray[previous[0]]):
                    source = previous[1]
                else:
                    source = len(unique)
                    unique.append(region)
                sources.append(source)
                if keep:
                    cache[key] = region, source

            if unique:
                batch = np.empty((len(unique), 1, 320, 320), dtype=np.uint8)
                if h < 320 or w < 320:
                    batch.fill(255)
                for n, region in enumerate(unique):
                    batch[n, 0, :h, :w] = gray[region]
                masks = self.runtime.segment(batch if byte_tiles else batch.astype(np.float32))
                if masks.shape != (len(unique), 320, 320) or masks.dtype != np.uint8:
                    raise ValueError("Expected a batch of uint8 segmentation labels")
                # Own just the masks selected by the bounded next-use plan.
                for key, (region, source) in cache.items():
                    if isinstance(source, int):
                        cache[key] = region, masks[source].copy()
            # Apply even ties in traversal order, regardless of inference order.
            for (region, wins), source in zip(chunk, sources):
                mask = masks[source] if isinstance(source, int) else source
                np.copyto(labels[region], mask[:h, :w], where=wins)
        return labels

    def read(self, src, dst):
        with tempfile.TemporaryDirectory() as d:
            path, uncertain = prepare_with_context(Path(src), Path(d) / "tone.png")
            # Avoid magnifying interpolated edges on small continuous-tone recoveries.
            width = None
            # The page head learned on crops at least 160 pixels tall.
            from PIL import Image

            with Image.open(path) as scan:
                if path != Path(src) and scan.width < 1024 and scan.getcolors(2) is None:
                    width = max(768, ((scan.width + 127) // 128) * 128)
                self.paper_whitening.uncertain_context = (
                    scan.height * 960 < scan.width * 160
                    or (ambiguous(Path(src), path) if uncertain is None else uncertain)
                )
            doc = self.interpret_document(path, width=width)
            write_musicxml(doc, Path(dst))
            return doc
