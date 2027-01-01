# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Model inference and a file bridge to the platform-independent Java decoder."""
import gzip
import hashlib
import io
import json
import os
import struct
import subprocess
import sys
import tempfile
import zlib
from collections import OrderedDict
from concurrent.futures import ThreadPoolExecutor
from contextlib import ExitStack, contextmanager, nullcontext
from pathlib import Path
from threading import Event, Lock
from typing import Callable, NamedTuple

import numpy as np
from PIL import ExifTags, Image, ImageOps
from . import _short_arena, _tile_decoder
from ._tile_plan import (
    affected_interval as _affected_interval,
    repeated_tile_plan as _repeated_tile_plan,
    sparse_pairs as _sparse_pairs,
    tile_cache_plan as _tile_cache_plan,
    tile_edges as _tile_edges,
    tile_starts,
    tile_windows as _tile_windows,
)
from .runtime import (
    _ARCHIVE_TRAIN_AND_GEOMETRY_MAX_PIXELS,
    _SHORT_DECODER_MAX_PIXELS,
    inference_interpreter,
    java_executable,
    ready_page_decoder,
    release_inference_runtime as _release_inference_runtime,
    run_page_decoder,
    single_page_jvm_args,
)
from .whitening import PaperBackgroundWhitening, WhiteningResult, MODEL_SHA256 as PAPER_FIELD_SHA256, RASTER_POLICY

MODEL_SHA256 = "92ab7c34c27cb704d95f0cde247b3611d1563fdf1c114b9f9817abb18a7b6a93"
MODEL_NAME = "music_sheets_v4_float16.tflite"
_OCR_NUMBER = struct.Struct(">i5f")
_OCR_METER = struct.Struct(">iii")
_OCR_WORD_BOUNDS = struct.Struct(">4f")
_REUSABLE_PAGE_PIXELS = 500_000
_REUSABLE_PREDICTION_PIXELS = 12_000_000
# Reserve room for the two uncompressed uint8 buffers of one small page.
_LARGE_PREDICTION_CACHE_BYTES = 2 * (_REUSABLE_PREDICTION_PIXELS - _REUSABLE_PAGE_PIXELS)
_LARGE_PREDICTION_CACHE_PAGES = 8


def grayscale(image, width=2048):
    if not 64 <= width <= 4096:
        raise ValueError("Analysis width must be 64..4096")
    image.load()
    # Pillow copies even an unrotated image. The resize below already creates
    # a new image, so only make an orientation copy when the pixels need it.
    if image.getexif().get(ExifTags.Base.Orientation, 1) in (2, 3, 4, 5, 6, 7, 8):
        image = ImageOps.exif_transpose(image)
    height = max(1, round(image.height * width / image.width))
    if width * height > 20_000_000:
        raise ValueError("Analysis image exceeds 20 million pixels")
    gray = _luminance(image)
    if gray.size != (width, height):
        gray = gray.resize((width, height), Image.Resampling.BILINEAR)
    return np.asarray(gray, dtype=np.uint8)


def _luminance(image):
    if image.mode in ("L", "RGB") and "transparency" not in image.info:
        gray = image if image.mode == "L" else image.convert("L")
    else:
        white = Image.new("RGBA", image.size, "white")
        white.alpha_composite(image if image.mode == "RGBA" else image.convert("RGBA"))
        gray = white.convert("L")
    return gray


# Identity distinguishes an omitted meter from an explicit (4, 4).
_DEFAULT_METER = tuple([4, 4])
_SOURCE_PIXELS = 48_000_000
_SAMPLE_EDGE = 6144  # At most 36 MiB of grayscale, including square sheets.


def _sample_source(image, width, height, orientation):
    # Bound temporary RGBA storage even with transparency. Include the Lanczos
    # support on either side of each strip so there are no artificial seams.
    swap = orientation in (5, 6, 7, 8)
    if swap:
        width, height = height, width
    step = image.height / height
    halo = int(3 * step) + 1
    sample = Image.new("L", (width, height))
    for y in range(0, height, 64):
        end = min(height, y + 64)
        top = max(0, int(y * step) - halo)
        bottom = min(image.height, int(end * step) + halo)
        strip = _luminance(image.crop((0, top, image.width, bottom)))
        box = (0, y * step - top, image.width, min(strip.height, end * step - top))
        sample.paste(strip.resize((width, end - y), Image.Resampling.LANCZOS, box), (0, y))
    if orientation in range(2, 9):
        sample.getexif()[ExifTags.Base.Orientation] = orientation
        ImageOps.exif_transpose(sample, in_place=True)
    return np.asarray(sample, dtype=np.uint8)


def _crop_source(image, gray):
    if not isinstance(image, Image.Image) or max(image.size) <= gray.shape[1]:
        return None
    orientation = image.getexif().get(ExifTags.Base.Orientation, 1)
    width, height = image.size[::-1] if orientation in (5, 6, 7, 8) else image.size
    if width <= gray.shape[1]:
        return None
    if width * height > _SOURCE_PIXELS:
        target = round(width * _SAMPLE_EDGE / max(width, height))
        if target <= gray.shape[1]:
            return None
        return _sample_source(image, target, max(1, round(height * target / width)), orientation)
    if orientation in range(2, 9):
        image = ImageOps.exif_transpose(image)
    return np.asarray(_luminance(image), dtype=np.uint8)


def recognition_grayscale(image, width=None):
    """Select a smaller analysis raster for an oversized short score."""
    gray = grayscale(image, 2048 if width is None else width)
    if width is None:
        from ._staff_scale import has_oversized_staff_system

        if has_oversized_staff_system(gray):
            return grayscale(image, 1024 if gray.shape[0] > 1120 else 960)
    return gray


def write_page(path, labels, gray, annotations=None):
    height, width = gray.shape
    if labels.shape != gray.shape or labels.dtype != np.uint8 or gray.dtype != np.uint8:
        raise ValueError("Expected same-size uint8 mask and grayscale arrays")
    if annotations is not None and not isinstance(annotations, dict):
        raise ValueError("Each page's annotations must be an object")
    # The decoder reads this temporary file once. Favor fast compression.
    # Buffer the small annotation records so they reach gzip in batches.
    with gzip.open(path, "wb", compresslevel=1) as compressed, io.BufferedWriter(compressed) as stream:
        stream.write(struct.pack(">III", 0x52535031, width, height))
        stream.write(memoryview(np.ascontiguousarray(labels)))
        stream.write(memoryview(np.ascontiguousarray(gray)))
        if annotations is None:
            return
        stream.write(struct.pack(">I", 0x4F435231))
        for field in ("measureNumbers", "tempoNumbers", "restCounts"):
            rows = annotations.get(field, [])
            if len(rows) > 10000:
                raise ValueError("Too many OCR tokens")
            stream.write(struct.pack(">i", len(rows)))
            packed = bytearray(len(rows) * _OCR_NUMBER.size)
            for index, row in enumerate(rows):
                _OCR_NUMBER.pack_into(packed, index * _OCR_NUMBER.size, row["value"],
                                      row["left"], row["top"], row["right"], row["bottom"],
                                      row.get("annotationLeft", row["left"]))
            if packed:
                stream.write(packed)
        def write_words(words):
            if len(words) > 10000:
                raise ValueError("Too many OCR words")
            stream.write(struct.pack(">i", len(words)))
            for word in words:
                text = word["text"].encode("utf-8")
                if len(text) > 10000:
                    raise ValueError("OCR word too long")
                stream.write(struct.pack(">i", len(text)) + text)
                stream.write(_OCR_WORD_BOUNDS.pack(word["left"], word["top"], word["right"], word["bottom"]))
        write_words(annotations.get("words", []))
        meters = annotations.get("meters", [])
        if len(meters) > 10000:
            raise ValueError("Too many meter changes")
        stream.write(struct.pack(">i", len(meters)))
        packed = bytearray(len(meters) * _OCR_METER.size)
        for index, meter in enumerate(meters):
            _OCR_METER.pack_into(packed, index * _OCR_METER.size, meter["measureIndex"],
                                 meter["numerator"], meter["denominator"])
        if packed:
            stream.write(packed)
        write_words(annotations.get("tabWords", []))


def _write_decoder_raster(folder, corrected):
    if not corrected.changed:
        return None
    path = folder / "decoder.gray"
    path.write_bytes(memoryview(np.ascontiguousarray(corrected.decoder_gray)))
    return path


_GENERAL_RECOGNITION_WARNINGS = (
    "Experimental recognition: review pitches, accidentals, ties and timing.",
    "OCR can miss small or faint text. The initial meter is a fallback when printed evidence is missing.",
)


# Identity distinguishes the default from an explicit 4/4, including in documents.
_DEFAULT_METER = tuple([4, 4])
PAGE_LAYOUTS = ("auto", "single", "spread", "left", "right",
                "rotate-left", "rotate-right", "rotate-180")


class _PreparedPage(NamedTuple):
    gray: np.ndarray
    labels: np.ndarray
    annotations: dict
    corrected: WhiteningResult
    original: np.ndarray | Image.Image | Callable[[], np.ndarray | None] | None = None
    review_gray: np.ndarray | None = None
    observed: tuple[int, int, int, int] | None = None


class Interpreter:
    """One reusable CPU interpreter. Use one instance per worker; calls are not thread-safe."""
    # Optional callable receiving per-frame structural decisions on the decoding thread.
    # Assign before reading, e.g. reader.structure_observer = records.append.
    structure_observer = None

    def __init__(self, model_path=None, threads=2, *, page_layout="auto", retry_uncertain=True, _defer_model=False):
        if page_layout not in PAGE_LAYOUTS:
            raise ValueError("Invalid page layout")
        self._page_layout = page_layout
        self._retry_uncertain = retry_uncertain
        if not 1 <= threads <= 32:
            raise ValueError("threads must be 1..32")
        self.jar = Path(__file__).with_name("interpreter.jar")
        if not self.jar.is_file():
            raise RuntimeError("Core JAR missing: run python scripts/build_java.py before installing from source")
        path = Path(model_path) if model_path else Path(__file__).parent / "data" / MODEL_NAME
        if not path.is_file():
            raise FileNotFoundError("Model missing: run python scripts/build_java.py or use the release wheel")
        self._threads = threads
        self._model_path = path if model_path else None
        self.edge = _tile_edges()
        self.ocr = None
        self._decoder_scope = None
        self._reusable_decoder = None
        self._tile_layout = None
        self.paper_whitening = PaperBackgroundWhitening(threads=threads)
        self._pending_model = (path, model_path is None) if _defer_model else None
        if self._pending_model is None:
            self._initialize_model(path, bundled=model_path is None)

    @contextmanager
    def reuse_decoder(self):
        """Keep one Java decoder open for a series of reads on this interpreter."""
        if getattr(self, "_decoder_scope", None) is not None:
            yield self
            return
        with ExitStack() as stack:
            self._decoder_scope = stack
            self._reusable_decoder = None
            self._last_page_prediction = None
            self._large_page_predictions = OrderedDict()
            self._last_page_ocr = None
            try:
                yield self
            finally:
                self._last_page_ocr = None
                self._last_page_prediction = None
                self._large_page_predictions.clear()
                self._reusable_decoder = None
                self._decoder_scope = None

    def _try_reusable_decoder(self, arguments, pixels):
        scope = getattr(self, "_decoder_scope", None)
        if scope is None:
            return False

        from .document import _DecoderPipeError, _decoder_pipe

        try:
            if self._reusable_decoder is None:
                # Keep the archive leased until the new worker has responded.
                # The resident worker keeps normal tiered compilation.
                with ready_page_decoder(self.jar, pixels, short_tier=False) as options:
                    command = options or [java_executable(), "-Xmx1g"]
                    _, decoder = scope.enter_context(_decoder_pipe(command, self.jar))
                    decoder(arguments, pixels)
                    self._reusable_decoder = decoder
            else:
                self._reusable_decoder(arguments, pixels)
        except subprocess.TimeoutExpired:
            self._reusable_decoder = None
            scope.close()
            raise
        except (OSError, _DecoderPipeError):
            # Retry using the ordinary decoder and the same prepared page.
            self._reusable_decoder = None
            scope.close()
            return False
        return True

    def _initialize_model(self, path, bundled, *, visible_height=320):
        self._last_page_prediction = None
        self._tile_layout = None
        requested_height = _short_arena.required_height(visible_height)
        can_crop_decoder = 0 < visible_height <= _short_arena.MAX_CROPPED_VISIBLE_HEIGHT
        content = path.read_bytes() if bundled and can_crop_decoder else None
        digest = hashlib.sha256()
        if content is None:
            with path.open("rb") as model:
                while chunk := model.read(256 * 1024):
                    digest.update(chunk)
        else:
            digest.update(content)
        model_sha256 = digest.hexdigest()
        if bundled and model_sha256 != MODEL_SHA256:
            raise ValueError("Bundled model checksum mismatch")

        interpreter = inference_interpreter(bundled=bundled)
        selected_height = visible_capacity = 320
        allocated = None
        if (content is not None and model_sha256 == _short_arena.MODEL_SHA256
                and getattr(interpreter, "__module__", None) == "ai_edge_litert.interpreter"):
            try:
                # The cropped decoder retains two halo rows beyond its visible output.
                allocated = self._allocate_model(
                    interpreter, requested_height,
                    output_height=requested_height - 78,
                    model_content=_short_arena.specialize_decoder(content, requested_height))
                selected_height = requested_height
                visible_capacity = requested_height - 80
            except (ImportError, OSError, RuntimeError, ValueError):
                pass
            if allocated is None and requested_height <= _short_arena.MAX_ARENA_HEIGHT:
                try:
                    allocated = self._allocate_model(
                        interpreter, requested_height,
                        model_content=_short_arena.specialize(content, requested_height))
                    selected_height = requested_height
                    visible_capacity = requested_height - 80
                except (OSError, RuntimeError, ValueError):
                    pass  # The original model remains available on this runtime.

        if allocated is None:
            allocated = self._allocate_model(interpreter, 320, model_path=str(path))
        self.runtime, self.input, self.output = allocated
        self.model_sha256 = model_sha256
        self._model_height = selected_height
        self._model_visible_height = visible_capacity
        self._compact_model_path = path if visible_capacity != 320 else None
        # A reusable reader may already have a full arena after a small first
        # page. Let the mixed planner reuse it for the full-size tiles.
        self._stock_tile_path = (path if bundled and selected_height == 320
                                 and type(self.runtime).__module__ == "ai_edge_litert.interpreter"
                                 else None)
        # Pairing relies on the spatial support of this exact graph.
        self._sparse_pairs_enabled = bundled and model_sha256 == (
            "92ab7c34c27cb704d95f0cde247b3611d1563fdf1c114b9f9817abb18a7b6a93")

    def _allocate_model(self, interpreter, height, *, output_height=None, **model):
        runtime = interpreter(**model, num_threads=self._threads)
        runtime.allocate_tensors()
        input_info = runtime.get_input_details()[0]
        output_info = runtime.get_output_details()[0]
        if input_info["shape"].tolist() != [1, 3, height, 320] or input_info["dtype"] != np.float32:
            raise ValueError(f"Expected float32 input [1,3,{height},320]")
        output_height = height if output_height is None else output_height
        if output_info["shape"].tolist() != [1, output_height, 320] or output_info["dtype"] != np.int64:
            raise ValueError(f"Expected int64 class IDs [1,{output_height},320]")
        return runtime, input_info, output_info

    def _initialize_tile_decoder(self, path, selection):
        factory = inference_interpreter(bundled=True)
        if getattr(factory, "__module__", None) != "ai_edge_litert.interpreter":
            return False
        content = path.read_bytes()
        if hashlib.sha256(content).hexdigest() != MODEL_SHA256:
            raise ValueError("Bundled model checksum mismatch")
        try:
            runtime = factory(model_content=_tile_decoder.specialize(content, selection),
                              num_threads=self._threads)
            runtime.allocate_tensors()
            inputs = runtime.get_input_details()
            output = runtime.get_output_details()[0]
            window = selection.window
            out_shape = [1, window if selection.rows is not None else 320,
                         window if selection.column is not None else 320]
            row_inputs = tuple((item["index"], int(item["shape"][0])) for item in inputs[1:]
                               if item["shape"].size == 1 and item["dtype"] == np.int32)
            sizes = tuple(length for length, _, _ in _tile_decoder.row_ports(window))
            if (inputs[0]["shape"].tolist() != [1, 3, 320, 320]
                    or inputs[0]["dtype"] != np.float32 or output["shape"].tolist() != out_shape
                    or output["dtype"] != np.int64 or len(row_inputs) != len(inputs) - 1
                    or tuple(size for _, size in row_inputs) != (sizes if selection.rows is not None else ())):
                return False
        except (ImportError, OSError, RuntimeError, ValueError):
            return False
        self.runtime, self.input, self.output = runtime, inputs[0], output
        self._tile_layout = path, selection.mode, selection.column
        self._tile_row_inputs = row_inputs
        self._model_height = self._model_visible_height = 320
        self._compact_model_path = self._last_page_prediction = None
        self._sparse_pairs_enabled = True
        self.model_sha256 = MODEL_SHA256
        return True

    def interpret_document(self, source, *, pages=None, meter=_DEFAULT_METER, bpm=120,
                           key_fifths=None, width=None, annotations=None, progress=None):
        """Recognize an image or PDF path and return the CLI's score document.

        PDF page numbers are one-based and strictly increasing. By default,
        all pages are read. If supplied, progress(completed, total, source_page)
        runs synchronously after each selected page is recognized. Pass width to
        require a fixed analysis width. Omitting key_fifths allows the
        preceding page to supply the key. Pass 0 for a natural fallback.
        """
        from .document import interpret_document

        return interpret_document(self, source, pages=pages, meter=meter, bpm=bpm,
                                  key_fifths=key_fifths, width=width,
                                  annotations=annotations, progress=progress)

    def predict(self, gray):
        if not isinstance(gray, np.ndarray) or gray.ndim != 2 or gray.dtype != np.uint8:
            raise ValueError("Expected a 2D uint8 grayscale array")
        height, width = gray.shape
        if not width or not height or gray.size > 20_000_000:
            raise ValueError("Invalid image dimensions")
        pending = getattr(self, "_pending_model", None)
        compact_path = getattr(self, "_compact_model_path", None)
        if compact_path is not None and height > self._model_visible_height:
            # The qualified model returns only background for a strictly white tile.
            # A blank spacer can keep the existing compact arena for the next score page.
            if gray[0, 0] == 255 and gray.min() == 255:
                return np.zeros_like(gray)
            # Release the short arena before allocating its replacement.
            pending = self._pending_model = (compact_path, True)
            self._compact_model_path = None
            _release_inference_runtime(self)
        ch, cw = min(320, height), min(320, width)
        rows = [slice(top, top + ch) for top in tile_starts(height)]
        columns = [slice(left, left + cw) for left in tile_starts(width)]
        selection = None
        tile_layout = getattr(self, "_tile_layout", None)
        mix_path = pending[0] if pending is not None and pending[1] else None
        previous_mix = None
        if tile_layout is None and pending is None and compact_path is None:
            mix_path = getattr(self, "_stock_tile_path", None)
            if mix_path is not None:
                previous_mix = (mix_path, 320, None)
        if tile_layout is not None and pending is None:
            mix_path, mode, column = tile_layout
            if mode == "mixed":
                previous_mix = self._mixed_tile_recipe
                if gray[0, 0] == 255 and gray.min() == 255:
                    return np.zeros_like(gray)
            elif mode == "joint":
                previous_mix = (mix_path, _tile_decoder.WINDOW, column)
        if (mix_path is not None and sys.platform == "win32" and self.edge is _tile_edges()
                and ch == cw == 320 and len(rows) * len(columns) >= 20):
            from . import _mixed_tile_decoder

            mixed = _mixed_tile_decoder.predict(self, gray, rows, columns, mix_path, previous_mix)
            if mixed is not None:
                return mixed
            pending = self._pending_model
            tile_layout = self._tile_layout
        if tile_layout is not None and tile_layout[1] == "mixed":
            path, window, column = self._mixed_tile_recipe
            self._mixed_tile_recipe = None
            if window == _tile_decoder.WINDOW:
                tile_layout = self._tile_layout = (path, "joint", column)
            elif window == 320:
                tile_layout = self._tile_layout = None
            else:
                _release_inference_runtime(self)
                pending = self._pending_model = (path, True)
                tile_layout = self._tile_layout = None
        if tile_layout is not None and pending is None:
            path, mode, column = tile_layout
            if gray[0, 0] == 255 and gray.min() == 255:
                return np.zeros_like(gray)
            if self.edge is _tile_edges():
                selection = _tile_decoder.select(gray, rows, columns, self.edge,
                                                 active_mode=mode, active_column=column)
            if selection is None:
                self._pending_model = (path, True)
                _release_inference_runtime(self)
                self._initialize_model(path, True)
        elif (pending is not None and pending[1] and compact_path is None and sys.platform == "win32"
              and self.edge is _tile_edges()):
            selection = _tile_decoder.select(gray, rows, columns, self.edge)
            if selection is not None and self._initialize_tile_decoder(pending[0], selection):
                pending = None
            else:
                selection = None
        if pending is not None:
            self._initialize_model(*pending, visible_height=height if compact_path is None else 320)
        self._pending_model = None
        labels = np.zeros_like(gray)
        bundled = getattr(self, "model_sha256", None) == MODEL_SHA256
        known_white = (bundled and getattr(self, "_sparse_pairs_enabled", False)
                       and type(self.runtime).__module__ == "ai_edge_litert.interpreter")
        # Only the qualified model guarantees background for exact white.
        if (known_white and gray[0, 0] == 255 and gray[::64, ::64].min() == 255
                and gray.min() == 255):
            return labels
        tensor_view = getattr(self.runtime, "tensor", None) if bundled else None
        if tensor_view is None:
            staging = np.empty((1, 3, 320, 320), dtype=np.float32)
            if ch < 320 or cw < 320:
                staging.fill(255)
        else:
            input_buffer = tensor_view(self.input["index"])
            output_buffer = tensor_view(self.output["index"])
        # Only the reviewed bundled graph has the deterministic-output contract.
        # Custom models keep one inference call per tile, including stateful models.
        reuse_predictions = (height > ch or width > cw) and bundled
        plan = selection.decisions if selection is not None else None
        if selection is None and reuse_predictions:
            plan = _repeated_tile_plan(gray, rows, columns)
        repeated = {}
        pairs, blank_tiles = {}, set()
        later = {}
        paper = None
        if (plan is not None and ch == cw == 320 and len(rows) * len(columns) >= 3
                and getattr(self, "_sparse_pairs_enabled", False)):
            regions = [(r, c) for r in rows for c in columns]
            if selection is None:
                decisions = list(plan)
                pairs, blank_tiles = _sparse_pairs(gray, regions, decisions)
            else:
                decisions, pairs, blank_tiles = selection.decisions, selection.pairs, selection.blank_tiles
            plan = iter(decisions)
            if pairs:
                paper = getattr(self, "_white_prediction", None)
                if paper is None:
                    if known_white:
                        # The pinned graph and runtime classify every pixel of a white tile as background.
                        paper = np.broadcast_to(np.uint8(0), (320, 320))
                    else:
                        paper = Interpreter.predict(self, np.full((320, 320), 255, np.uint8))
                        paper.setflags(write=False)
                    self._white_prediction = paper
        last_row = None
        for index, (region, wins) in enumerate(_tile_windows(height, width, self.edge, rows, columns)):
            tile = gray[region]
            cached = pixels = None
            if plan is not None:
                key, keep = next(plan)
                cached = later.pop(index, None)
                if cached is None and index in blank_tiles:
                    cached = paper
                if cached is not None:
                    np.copyto(labels[region], cached, where=wins)
                    continue
                entry = repeated.pop(key, None)
                if entry is not None and np.array_equal(tile, entry[0]):
                    cached = entry[1]
                    if keep:
                        repeated[key] = entry
            if cached is not None:
                prediction = cached
            elif known_white and not pairs and tile[0, 0] == 255 and tile.min() == 255:
                np.copyto(labels[region], 0, where=wins)
                continue
            else:
                if plan is not None and keep:
                    pixels = tile = tile.copy(order="C")
                pair = pairs.get(index)
                if pair is not None:
                    partner, first_box, second_box = pair
                    tile = np.minimum(tile, gray[regions[partner]])
                if tensor_view is None:
                    tensor = staging
                    tensor[0, :, :ch, :cw] = tile
                    self.runtime.set_tensor(self.input["index"], tensor)
                else:
                    tensor = input_buffer()
                    # The pinned bundled graph slices the first channel before normalization.
                    if ch < 320 or cw < 320:
                        tensor[0, 0].fill(255)
                    tensor[0, 0, :ch, :cw] = tile
                # TFLite may move its arena during invoke. Hold only the getter across calls.
                del tensor
                top = 0
                if selection is not None and selection.rows is not None:
                    top = selection.rows[index]
                    if top != last_row:
                        for input_index, size in self._tile_row_inputs:
                            first = top // (_tile_decoder.WINDOW // size)
                            self.runtime.set_tensor(input_index, np.arange(first, first + size, dtype=np.int32))
                        last_row = top
                self.runtime.invoke()
                prediction = (self.runtime.get_tensor(self.output["index"])
                              if tensor_view is None else output_buffer())[0]
                if prediction.min() < 0 or prediction.max() > 5:
                    del prediction
                    raise ValueError("Model returned classes outside 0..5")
                if selection is not None:
                    left = selection.column or 0
                    expanded = np.zeros((320, 320), dtype=np.uint8)
                    expanded[top:top + prediction.shape[0], left:left + prediction.shape[1]] = prediction
                    prediction = expanded
                if pair is not None:
                    next_tile = paper.copy()
                    next_tile[second_box] = prediction[second_box]
                    later[partner] = next_tile
                    first_tile = paper.copy()
                    first_tile[first_box] = prediction[first_box]
                    prediction = first_tile
                if pixels is not None:
                    # Only complete input equality authorizes prediction reuse.
                    prediction = prediction.astype(np.uint8)
                    repeated[key] = pixels, prediction
            np.copyto(labels[region], prediction[:ch, :cw], where=wins, casting="unsafe")
            del prediction
        return labels

    def interpret(self, image, *, meter=_DEFAULT_METER, key_fifths=0, width=None, annotations=None,
                  page_index=None, instrument=None, _release_after_prediction=False, _pdf_detail=None):
        """Recognize an image, using a fixed analysis width if supplied.

        The optional page_index is the zero-based physical source page.
        """
        self._validate_decode_context(meter, key_fifths, page_index, instrument)
        release = {"_release_after_prediction": True} if _release_after_prediction else {}
        if _pdf_detail is not None:
            release["_pdf_detail"] = _pdf_detail
        # Only synchronous reads own a live image through the crop request.
        if isinstance(image, Image.Image) and image.width * image.height > _SOURCE_PIXELS:
            release["_defer_source"] = True
        # An injected decoder owns all requests, including crop and review.
        if (annotations is None and getattr(self, "_decoder_scope", None) is None
                and getattr(self, "_inprocess_decoder", None) is None):
            from .document import _DecoderPipeError, _decoder_pipe

            with ExitStack() as stack:
                pipe = None
                launch_attempted = False
                launch_lock = Lock()

                def start_decoder(pixels):
                    nonlocal pipe, launch_attempted
                    with launch_lock:
                        if not launch_attempted:
                            launch_attempted = True
                            try:
                                java = stack.enter_context(ready_page_decoder(self.jar, pixels))
                                if java is not None:
                                    pipe = stack.enter_context(_decoder_pipe(java, self.jar))
                            except OSError:
                                pass  # An optional launch can fall back to the ordinary decoder.
                        return pipe

                def prepare_geometry(gray, labels, corrected):
                    nonlocal pipe
                    active = start_decoder(gray.size)
                    # The pipe can wait for a larger page, but Java only precomputes small geometry.
                    if active is None or gray.size > _ARCHIVE_TRAIN_AND_GEOMETRY_MAX_PIXELS:
                        return
                    try:
                        send, _ = active
                        folder = Path(stack.enter_context(tempfile.TemporaryDirectory(
                            prefix="score-reader-geometry-")))
                        page = folder / "geometry.page.gz"
                        write_page(page, labels, gray)
                        correction = _write_decoder_raster(folder, corrected)
                        send((str(page), str(correction) if correction is not None else ""))
                    except OSError:
                        with launch_lock:
                            pipe = None

                prepared = self._prepare_page(
                    image, width, annotations, prepare_geometry=prepare_geometry, start_decoder=start_decoder,
                    **release)
                if (pipe is None and getattr(self, "_retry_uncertain", False)
                        and prepared.gray.shape[1] >= 1024
                        and prepared.gray.size > _SHORT_DECODER_MAX_PIXELS
                        and not prepared.annotations.get("tabWords")):
                    # Keep the decoded preview available for a review of a large page.
                    try:
                        java = java_executable()
                        options = single_page_jvm_args(java, prepared.gray.size)
                        pipe = stack.enter_context(_decoder_pipe([java, "-Xmx1g", *options], self.jar))
                    except OSError:
                        pass
                if pipe is not None:
                    try:
                        return self._decode_page(
                            prepared, meter, key_fifths, page_index, instrument, run_decoder=pipe[1])
                    except _DecoderPipeError:
                        pass
        else:
            prepared = self._prepare_page(image, width, annotations, **release)
        return self._decode_page(prepared, meter, key_fifths, page_index, instrument)

    @staticmethod
    def _validate_decode_context(meter, key_fifths, page_index, instrument):
        if instrument not in (None, "violin"):
            raise ValueError("instrument must be None or 'violin' (standard tuning)")
        if page_index is not None and (type(page_index) is not int or not 0 <= page_index <= 100000):
            raise ValueError("page_index must be a zero-based physical page in 0..100000")
        if len(meter) != 2 or not all(isinstance(n, int) for n in meter):
            raise ValueError("meter must be a numerator/denominator integer pair")
        numerator, denominator = meter
        if not 1 <= numerator <= 32 or denominator not in (1, 2, 4, 8, 16, 32):
            raise ValueError("Invalid meter")
        if not isinstance(key_fifths, int) or not -7 <= key_fifths <= 7:
            raise ValueError("key_fifths must be -7..7")

    def _ocr_words(self, gray):
        from .ocr import LocalOcr

        if self.ocr is None:
            self.ocr = LocalOcr(threads=self._threads)
        read = self.ocr.words
        if getattr(self, "_decoder_scope", None) is None:
            return read(gray)
        eligible = (gray.size <= _REUSABLE_PAGE_PIXELS and type(self.ocr) is LocalOcr
                    and getattr(read, "__func__", None) is LocalOcr.words)
        cached = self._last_page_ocr
        if eligible and cached is not None:
            ocr_engine, image, words = cached
            if ocr_engine is self.ocr.engine and np.array_equal(gray, image):
                return [word.copy() for word in words]
        self._last_page_ocr = None
        words = read(gray)
        if eligible and len(words) <= 256 and sum(len(word["text"]) for word in words) <= 16_384:
            self._last_page_ocr = self.ocr.engine, gray.copy(), tuple(word.copy() for word in words)
        return words

    def _read_annotations(self, gray, annotations):
        from .ocr import LocalOcr, _opening_tempo, page_annotations

        if gray[0, 0] == 255 and gray.min() == 255:
            words = []
        else:
            words = self._ocr_words(gray)
        if annotations is None:
            result = page_annotations(words, [])
            if (not result["tempoNumbers"] and type(self.ocr) is LocalOcr
                    and getattr(self.ocr.words, "__func__", None) is LocalOcr.words):
                result["tempoNumbers"] = _opening_tempo(gray, words, self.ocr.engine.recognize_txt)
            return result
        if annotations.get("_nativeDirections"):
            from .pdf_annotations import prefer_direction_words
            words = prefer_direction_words(words, annotations["_nativeDirections"])
            annotations = {key: value for key, value in annotations.items() if key != "_nativeDirections"}
        return dict(page_annotations(words, annotations["tabWords"]), **annotations)

    @staticmethod
    def _observed_prediction(gray, predict, *, strip_only=False):
        from .scan_frame import prepare_scan_frame, prepare_rule_strip
        frame = prepare_rule_strip(gray) if strip_only else prepare_scan_frame(gray)
        return Interpreter._restore_observed_prediction(frame, gray, predict)

    @staticmethod
    def _restore_observed_prediction(frame, gray, predict):
        h, w = gray.shape
        if frame is None:
            return predict(gray), (0, 0, w, h)
        fh, fw = frame.gray.shape
        bounds = max(0, frame.left), max(0, frame.top), min(w, frame.left + fw), min(h, frame.top + fh)
        return frame.restore(predict(frame.gray), gray.shape), bounds

    def _predict_prepared_page(self, gray):
        if getattr(self, "_model_path", None) is None and getattr(self.predict, "__func__", None) is Interpreter.predict:
            return self._observed_prediction(gray, self._predict_cached_page)[0]
        return self._predict_cached_page(gray)

    def _cacheable_predictor(self):
        """Only standard predictors opt into shared decoder-scope tile caching."""
        return getattr(self.predict, "__func__", None) is Interpreter.predict

    def _predict_cached_page(self, gray):
        if getattr(self, "_decoder_scope", None) is None:
            return self.predict(gray)
        eligible = (gray.size <= _REUSABLE_PREDICTION_PIXELS and self.edge is _tile_edges()
                    and self._cacheable_predictor())
        if not eligible:
            self._large_page_predictions.clear()
        elif gray.size > _REUSABLE_PAGE_PIXELS and _LARGE_PREDICTION_CACHE_PAGES:
            self._last_page_prediction = None
            return self._predict_large_page(gray)
        cached = self._last_page_prediction
        if eligible and cached is not None:
            runtime, image, labels = cached
            if runtime is self.runtime and np.array_equal(gray, image):
                return labels.copy()
        self._last_page_prediction = None
        labels = self.predict(gray)
        if (eligible and getattr(self, "_sparse_pairs_enabled", False)
                and type(self.runtime).__module__ == "ai_edge_litert.interpreter"):
            # Own both buffers so changes to a prepared page cannot poison later reads.
            try:
                self._last_page_prediction = self.runtime, gray.copy(), labels.copy()
            except MemoryError:
                pass  # Caching is optional under memory pressure.
        return labels

    def _can_reuse_large_prediction(self):
        return (getattr(self, "model_sha256", None) == MODEL_SHA256
                and getattr(self, "_sparse_pairs_enabled", False)
                and type(getattr(self, "runtime", None)).__module__ == "ai_edge_litert.interpreter")

    def _predict_large_page(self, gray):
        if not gray.flags.c_contiguous:
            return self.predict(gray)
        cache = self._large_page_predictions
        try:
            key = gray.shape, hashlib.sha256(gray).digest()
        except MemoryError:
            cache.clear()
            return self.predict(gray)
        if self._can_reuse_large_prediction() and key in cache:
            compressed_gray, compressed_labels = cache[key]
            try:
                image = np.frombuffer(zlib.decompress(compressed_gray), np.uint8).reshape(gray.shape)
                if np.array_equal(gray, image):
                    labels = np.frombuffer(zlib.decompress(compressed_labels), np.uint8)
                    cache.move_to_end(key)
                    return labels.reshape(gray.shape).copy()
            except MemoryError:
                cache.clear()
        labels = self.predict(gray)
        if self._can_reuse_large_prediction():
            try:
                compressed_gray = zlib.compress(gray, level=1)
                compressed_labels = zlib.compress(labels, level=1)
                size = len(compressed_gray) + len(compressed_labels)
                if size <= _LARGE_PREDICTION_CACHE_BYTES:
                    cache.pop(key, None)
                    used = sum(len(image) + len(mask) for image, mask in cache.values())
                    while (len(cache) >= _LARGE_PREDICTION_CACHE_PAGES
                           or used + size > _LARGE_PREDICTION_CACHE_BYTES):
                        _, (image, mask) = cache.popitem(last=False)
                        used -= len(image) + len(mask)
                    cache[key] = compressed_gray, compressed_labels
            except MemoryError:
                cache.clear()
        return labels

    def _prepare_page(self, image, width, annotations, *, prepare_geometry=None, start_decoder=None,
                      _release_after_prediction=False, _document_has_later_pages=False, _defer_source=False,
                      _pdf_detail=None):
        auto_annotations = annotations is None
        fixed_width = 2048 if width is None and annotations is not None else width
        gray = recognition_grayscale(image, fixed_width)
        needs_ocr = annotations is None or ("tabWords" in annotations and "words" not in annotations)
        prediction_done = Event() if start_decoder is not None else None

        def read_annotations():
            result = self._read_annotations(gray, annotations)
            if prediction_done is not None and not prediction_done.is_set():
                start_decoder(gray.size)
            return result

        executor = ThreadPoolExecutor(max_workers=1, thread_name_prefix="score-ocr") if needs_ocr else nullcontext()
        with executor as worker:
            ocr = worker.submit(read_annotations) if worker is not None else None
            try:
                # The newly eligible heights previously used the full arena. Keep
                # it on nonfinal pages so later ink cannot force an extra allocation.
                pending = getattr(self, "_pending_model", None)
                if (_document_has_later_pages and pending is not None and pending[1]
                        and _short_arena.MAX_ARENA_HEIGHT - 80 < gray.shape[0]
                        <= _short_arena.MAX_CROPPED_VISIBLE_HEIGHT):
                    self._initialize_model(*pending)
                    self._pending_model = None
                observed = None
                if (getattr(self, "_model_path", None) is None
                        and getattr(self.predict, "__func__", None) is Interpreter.predict
                        and getattr(self._predict_prepared_page, "__func__", None) is Interpreter._predict_prepared_page):
                    from .scan_frame import prepare_rule_strip
                    frame = prepare_rule_strip(gray)
                    if frame is None:
                        labels, observed = self._observed_prediction(gray, self._predict_cached_page)
                    else:
                        labels, observed = self._restore_observed_prediction(frame, gray, self._predict_cached_page)
                elif getattr(self, "_observed_whole_preview", False):
                    labels, observed = self._observed_prediction(gray, self._predict_cached_page, strip_only=True)
                else:
                    labels = self._predict_prepared_page(gray)
                if (_release_after_prediction and ocr is not None and not ocr.done()
                        and getattr(self, "_sparse_pairs_enabled", False)
                        and type(self.runtime).__module__ == "ai_edge_litert.interpreter"):
                    # The CLI has no later page to predict. Let the detector use the memory
                    # while preserving the model identity for the score receipt.
                    self._last_page_prediction = None
                    self._compact_model_path = self._tile_layout = None
                    self._pending_model = (Path(__file__).parent / "data" / MODEL_NAME, True)
                    _release_inference_runtime(self)
            finally:
                if prediction_done is not None:
                    prediction_done.set()
            corrected = self.paper_whitening.correct(gray, labels)
            if ocr is not None:
                if prepare_geometry is not None and not ocr.done():
                    prepare_geometry(gray, labels, corrected)
                annotations = ocr.result()
        # PDF render buffers can close before asynchronous decoding starts.
        original = image if _defer_source else _crop_source(image, gray)
        if _pdf_detail is not None:
            fallback = original
            original = lambda: _pdf_detail(fallback, gray.shape)
        # A page may have closed by the time Java requests another scale.
        # Only retain extra detail when the first pass actually downsampled it.
        review = None
        if (1024 <= gray.shape[1] < 2048 and getattr(self, "_retry_uncertain", True)
                and isinstance(image, Image.Image) and image.width > gray.shape[1] and not annotations.get("tabWords")
                and round(gray.shape[0] * 2048 / gray.shape[1]) * 2048 <= 20_000_000):
            review = grayscale(image, 2048)
            # The source-size header can separate digits lost when taking the preview.
            # Reuse the retained image; the primary raster must still prove its own equation.
            if auto_annotations:
                from .ocr import LocalOcr, _refine_opening_tempo
                if (type(getattr(self, "ocr", None)) is LocalOcr
                        and getattr(self.ocr.words, "__func__", None) is LocalOcr.words):
                    annotations = _refine_opening_tempo(review, annotations, self.ocr.engine.recognize_txt)
        return _PreparedPage(gray, labels, annotations, corrected, original, review, observed)

    def _new_review_worker(self):
        """Return an independent crop/review worker, preserving the selected model."""
        return Interpreter(self._model_path, self._threads)

    def _predict_review(self, worker, gray):
        if self._model_path is not None:
            return worker.predict(gray)
        return self._observed_prediction(gray, worker.predict)[0]

    def _write_contrast_roster(self, worker, source, target, windows):
        """Resegment two faint crops while keeping the submitted source pixels intact."""
        tones = []
        with source.open("rb") as stream:
            digest = stream.read(32)
            for window in windows:
                width, height = window[2:4]
                size = width * height
                stream.read(8)  # The roster writer already validated both dimensions.
                gray = np.fromfile(stream, np.uint8, size)
                labels = np.fromfile(stream, np.uint8, size)
                stream.seek(size, 1)
                ink = gray[(labels == 2) | (labels == 4)]  # Noteheads and staff rules.
                if ink.size < 100:
                    return False
                low = np.bincount(ink, minlength=256).cumsum().searchsorted(ink.size // 8 + 1)
                high = np.bincount(gray, minlength=256).cumsum().searchsorted(int(gray.size * .9) + 1)
                if low < 95 or high - low < 48:
                    return False
                tones.append((low, high))
        changed = False
        with source.open("rb") as stream, target.open("xb") as output:
            stream.seek(len(digest))
            output.write(digest)
            for window, (low, high) in zip(windows, tones):
                width, height = window[2:4]
                size = width * height
                output.write(stream.read(8))
                gray = np.fromfile(stream, np.uint8, size).reshape(height, width)
                labels = np.fromfile(stream, np.uint8, size).reshape(height, width)
                stream.seek(size, 1)
                # Map the 256 possible tones with the same float32 arithmetic.
                levels = np.arange(256, dtype=np.float32)
                lookup = (25 + (levels - low) * (220 / (high - low))).clip(0, 255).astype(np.uint8)
                prepared = lookup[gray]
                mask = self._predict_review(worker, prepared)
                changed |= not np.array_equal(mask, labels)
                paper = worker.paper_whitening.correct(gray, mask)
                for raster in (gray, mask, paper.decoder_gray):
                    output.write(memoryview(np.ascontiguousarray(raster)))
        return changed

    def _decode_page(self, prepared, meter, key_fifths, page_index, instrument, *,
                     run_decoder=None, meter_context=None):
        if run_decoder is None:
            run_decoder = getattr(self, "_inprocess_decoder", None)
        gray, labels, annotations, corrected = prepared[:4]
        inferred_meter = None
        annotation_hash = corrected.raw_sha256
        numerator, denominator = meter
        with tempfile.TemporaryDirectory(prefix="sheet-music-recognition-") as folder:
            page = Path(folder) / "page.page.gz"
            output = Path(folder) / "score.json"
            write_page(page, labels, gray, annotations)
            arguments = [str(page), str(output), str(numerator), str(denominator), str(key_fifths)]
            decoder_raster = _write_decoder_raster(Path(folder), corrected)
            if decoder_raster is not None:
                arguments.extend(["--decoder-gray", str(decoder_raster)])
            if page_index is not None:
                arguments.extend(["--page-index", str(page_index)])
            if instrument is not None:
                arguments.extend(["--instrument", instrument])

            layout = getattr(self, "_page_layout", "auto")
            if layout != "auto":
                arguments.extend(["--layout", layout])

            def decode(options, pixels=gray.size, *, isolated=False):
                if isolated and meter_context is not None and getattr(meter_context, 'isolated_decoder', None):
                    meter_context.isolated_decoder(options, pixels)
                elif isolated:
                    run = run_page_decoder(java_executable(), self.jar, pixels, options)
                    if run.returncode:
                        raise RuntimeError('Decoder failed: ' + run.stderr.strip())
                elif run_decoder is not None:
                    run_decoder(options, pixels)
                elif not self._try_reusable_decoder(options, pixels):
                    run = run_page_decoder(java_executable(), self.jar, pixels, options)
                    if run.returncode:
                        raise RuntimeError("Decoder failed: " + run.stderr.strip())
                return json.loads(output.read_text(encoding="utf-8"))

            trace = None
            if self.structure_observer is not None:
                from ._structure_trace import StructureTrace
                trace = StructureTrace(self.structure_observer, output, page_index)
                decode = trace.wrap(decode)

            # A distant sheet needs inference at paper scale. Java owns all geometry.
            # The original labels stay available when the enlarged read is inconclusive.
            request = Path(folder) / "crop.gray"
            response = Path(folder) / "crop.mask"
            original = getattr(prepared, "original", None)
            option = "--request-detail" if original is not None else "--request-crop"
            evidence_request = (["--report-meter-evidence", "1"]
                                if meter_context is not None and meter_context.observe_page(page_index) else [])
            meter_reader = getattr(getattr(self, "ocr", None), "engine", None)
            meter_options = ["--source-meter-crops", "request"] if meter_reader is not None else []
            result = decode(arguments + [option, str(request)] + evidence_request + meter_options)
            if result.get("sourceRequest"):
                # Use the original for accepted layouts and distant paper candidates.
                if callable(original):
                    original = original()
                if isinstance(original, Image.Image):
                    original = _crop_source(original, gray)
                if original is not None:
                    source = Path(folder) / "original.gray"
                    with source.open("xb") as stream:
                        stream.write(struct.pack(">ii", original.shape[1], original.shape[0]))
                        stream.write(memoryview(original))
                    arguments.extend(["--crop-source", str(source)])
                    request = Path(folder) / "original-crop.gray"
                result = decode(arguments + ["--request-crop", str(request)] + meter_options)
            cropped = "cropRequest" in result
            crop_options = []
            crop_pixels = 0
            crop_accepted = False
            if cropped:
                w, h = result["cropRequest"]
                crop_pixels = w * h
                if (not 1 <= w <= gray.shape[1] or (w != gray.shape[1] and w < 1024)
                        or h < 1 or w * h > 20_000_000 or request.stat().st_size != w * h):
                    raise ValueError("Invalid crop dimensions from the page decoder")
                crop = np.fromfile(request, dtype=np.uint8).reshape(h, w)
                # A document decode can overlap prediction on the next page. Never
                # touch the other thread's TFLite arena, whitening model or tile memo.
                worker = self._new_review_worker()
                if worker.model_sha256 != self.model_sha256:
                    raise ValueError("The recognition model changed during a page read")
                mask = self._predict_review(worker, crop)
                paper = worker.paper_whitening.correct(crop, mask)
                with response.open("xb") as stream:
                    stream.write(hashlib.sha256(memoryview(crop)).digest())
                    stream.write(memoryview(np.ascontiguousarray(mask)))
                    stream.write(memoryview(np.ascontiguousarray(paper.decoder_gray)))
                del worker, crop, mask
                option = "--supply-auto-crop" if meter is _DEFAULT_METER else "--supply-crop"
                crop_options = [option, str(response)]
                result = decode(arguments + crop_options + meter_options, max(gray.size, w * h))
                crop_accepted = result.pop("cropAccepted", False)
                if crop_accepted:
                    corrected = paper
            roster = result.pop("staffRosterRequest", None)
            if roster is not None and not cropped and getattr(self, "_retry_uncertain", True):
                if (not isinstance(roster, list) or len(roster) not in (1, 2)
                        or any(not isinstance(window, list) or len(window) not in (4, 6) for window in roster)
                        or any(len(window) != len(roster[0]) for window in roster)
                        or len(roster[0]) == 6 and len(roster) != 2):
                    raise ValueError("Invalid staff roster request")
                try:
                    response = Path(folder) / "staff-roster.bin"
                    largest = gray.size
                    detail_pixels = 0
                    first_paper = None
                    system_crop = len(roster[0]) == 6
                    worker = self._new_review_worker()
                    if worker.model_sha256 != self.model_sha256:
                        raise ValueError("The recognition model changed during a page read")
                    with response.open("xb") as stream:
                        stream.write(hashlib.sha256(memoryview(gray)).digest())
                        for window in roster:
                            left, right, target, rows = window[:4]
                            top, bottom = window[4:] if system_crop else (0, gray.shape[0])
                            detail_pixels += rows * target
                            if not (0 <= left < right <= gray.shape[1] and 0 <= top < bottom <= gray.shape[0]
                                    and 1024 <= target <= 2048 and rows > 0 and detail_pixels <= 20_000_000
                                    and abs(rows - (bottom - top) * target / (right - left)) <= 0.5001):
                                raise ValueError("Invalid staff roster crop")
                            image = Image.fromarray(gray[top:bottom, left:right]).resize(
                                (target, rows), Image.Resampling.LANCZOS)
                            crop = np.ascontiguousarray(image)
                            mask = self._predict_review(worker, crop)
                            paper = worker.paper_whitening.correct(crop, mask)
                            if first_paper is None and len(roster) == 2 and not system_crop:
                                first_paper = paper
                            stream.write(struct.pack(">ii", target, rows))
                            for raster in (crop, mask, paper.decoder_gray):
                                stream.write(memoryview(np.ascontiguousarray(raster)))
                            largest = max(largest, crop.size)
                            del image, crop, mask, paper, raster
                    candidate = decode(arguments + ["--staff-roster-raster", str(response)], largest)
                    retry_contrast = candidate.pop("staffRosterContrastRequested", False)
                    if system_crop and retry_contrast and 2 * detail_pixels <= 20_000_000:
                        contrast = Path(folder) / "staff-roster-contrast.bin"
                        if self._write_contrast_roster(worker, response, contrast, roster):
                            candidate = decode(arguments + ["--staff-roster-raster", str(contrast)], largest)
                            candidate.pop("staffRosterContrastRequested", None)
                except (OSError, RuntimeError, subprocess.TimeoutExpired):
                    candidate = {}
                if candidate.pop("staffRosterAccepted", False):
                    result = candidate
                    if first_paper is not None:
                        corrected = first_paper
                    result["recognitionReview"] = dict(analysisWidth=roster[0][2], analysisHeight=roster[0][3],
                                                       partial=len(roster) == 1 or system_crop)
            deep = result.pop("deepReviewRequested", False)
            structural = result.pop("structureReviewRequested", False)
            frame_version = result.pop("reviewFrameVersion", None)
            crop_structural = result.pop("cropStructureReviewRequested", False) and crop_accepted and structural
            target = result.pop("reviewWidth", 1792 if gray.shape[1] == 2048 else 2048)
            if not isinstance(target, int) or not 512 <= target <= 2048:
                raise ValueError("Invalid review width")
            review_height, review_width = gray.shape
            if crop_structural:
                review_height, review_width = h, w
                target = 1792 if w == 2048 else 2048
            review_preparation_failed = False
            if (result.pop("reviewRequest", False) and getattr(self, "_retry_uncertain", True)
                    and (structural or not cropped and "--crop-source" not in arguments)
                    and (structural or deep or (meter is _DEFAULT_METER and page_index in (None, 0)
                                  and not annotations.get("meters")))
                    and round(review_height * target / review_width) * target <= 20_000_000):
                dispatched = False
                try:
                    review_source = (np.fromfile(request, dtype=np.uint8).reshape(h, w)
                                     if crop_structural else gray)
                    review = None if crop_structural else getattr(prepared, "review_gray", None)
                    resampled = review is None or review.shape[1] != target
                    if resampled:
                        review = grayscale(Image.fromarray(review_source), target)
                    worker = self._new_review_worker()
                    if worker.model_sha256 != self.model_sha256:
                        raise ValueError("The recognition model changed during a page read")
                    observed = getattr(prepared, "observed", None)
                    retry_bounds = None
                    if (frame_version == 1 and structural and resampled and page_index is not None
                            and observed is not None and not cropped and "--crop-source" not in arguments):
                        if getattr(self, "_observed_whole_preview", False):
                            mask = self._predict_review(worker, review)
                            retry_bounds = (0, 0, review.shape[1], review.shape[0])
                        elif getattr(self._predict_review, "__func__", None) is Interpreter._predict_review:
                            mask, retry_bounds = self._observed_prediction(review, worker.predict)
                        else:
                            mask = self._predict_review(worker, review)
                    else:
                        mask = self._predict_review(worker, review)
                    paper = worker.paper_whitening.correct(review, mask)
                    response = Path(folder) / "review.bin"
                    with response.open("xb") as stream:
                        decoder_plane = np.ascontiguousarray(paper.decoder_gray)
                        trailer = None
                        if retry_bounds is not None:
                            from .review_frame import raw_preview_registration
                            parent, trailer = raw_preview_registration(
                                page_index, review_source, review, mask, decoder_plane,
                                observed, retry_bounds)
                        else:
                            parent = hashlib.sha256(memoryview(review_source)).digest()
                        stream.write(parent)
                        stream.write(struct.pack(">i", review.shape[0]))
                        for raster in (review, mask, decoder_plane):
                            stream.write(memoryview(np.ascontiguousarray(raster)))
                        if trailer is not None:
                            stream.write(trailer)
                    dispatched = True
                    option = "--review-crop-raster" if crop_structural else "--review-raster"
                    candidate = decode(arguments + crop_options + [option, str(response)],
                                       max(gray.size, crop_pixels, review.size))
                except (OSError, RuntimeError, subprocess.TimeoutExpired) as exc:
                    # The original raster still supports a written-clock check if
                    # preparation failed before dispatch. Never retry a timeout.
                    review_preparation_failed = (not dispatched and not isinstance(exc, subprocess.TimeoutExpired)
                                                 and not result.get("recognitionReview"))
                    result["recognitionReview"] = {"unavailable": True}
                    candidate = {}
                # Keep diagnostics separate from recognitionReview, which controls meter selection.
                if candidate.get("headReviewMeasures"):
                    result["headReviewMeasures"] = sorted(set(result.get("headReviewMeasures", ()))
                                                         | set(candidate["headReviewMeasures"]))
                if candidate.get("pitchDisputes"):
                    result["recognitionReview"] = dict(analysisWidth=review.shape[1], analysisHeight=review.shape[0],
                                                       retainedOriginal=True, pitchDisputes=candidate["pitchDisputes"])
                if candidate.pop("cropReviewAccepted", False):
                    candidate.pop("cropAccepted", None)
                    result, corrected = candidate, paper
                    # Java projects the selected rectified raster directly to the original page.
                    result["recognitionReview"] = dict(analysisWidth=review.shape[1], analysisHeight=review.shape[0])
                elif candidate.pop("partialReviewAccepted", False):
                    result = candidate
                    result["recognitionReview"] = dict(analysisWidth=review.shape[1], analysisHeight=review.shape[0],
                                                       partial=True)
                elif candidate.pop("reviewAccepted", False):
                    # The caller's coordinate system stays fixed across rereads.
                    result, corrected = candidate, paper
                    for event in result["events"]:
                        event["x"] *= gray.shape[1] / review.shape[1]
                        event["y"] *= gray.shape[0] / review.shape[0]
                    result["height"], result["width"] = gray.shape
                    result["recognitionReview"] = dict(analysisWidth=review.shape[1], analysisHeight=review.shape[0])
            meter_request = result.pop("sourceMeterCrops", None)
            if (meter_request and meter_reader is not None and (not cropped or crop_accepted)
                    and not result.get("recognitionReview")):
                from ._source_meter_crop import responses_on_original
                try:
                    # The accepted raster is still on disk. Its digest and the decoder's
                    # cell identities must match before readings can affect playback.
                    meter_gray = np.fromfile(request, dtype=np.uint8).reshape(h, w) if cropped else gray
                    readings = responses_on_original(meter_request, meter_gray, meter_reader)
                    del meter_gray
                    if readings:
                        observed = Path(folder) / "source-meter-observations.txt"
                        observed.write_text("\n".join(readings) + "\n", encoding="ascii")
                        options = crop_options if cropped else evidence_request
                        candidate = decode(arguments + options + ["--source-meter-crops", str(observed)],
                                           max(gray.size, crop_pixels))
                        same_frame = not cropped or candidate.pop("cropAccepted", False)
                        if cropped:
                            for flag in ("reviewRequest", "structureReviewRequested", "cropStructureReviewRequested"):
                                candidate.pop(flag, None)
                        if (same_frame and candidate["score"]["measures"] == result["score"]["measures"]
                                and candidate["score"]["meterChanges"] != result["score"]["meterChanges"]):
                            if cropped and result.get("headReviewMeasures"):
                                candidate["headReviewMeasures"] = sorted(set(result["headReviewMeasures"])
                                                                        | set(candidate.get("headReviewMeasures", ())))
                            result = candidate
                except (OSError, RuntimeError, ValueError, subprocess.TimeoutExpired):
                    pass

            suggestion = result.pop("suggestedOpeningMeter", None)
            written_clock_proved = result.pop("suggestedOpeningMeterWrittenClock", False) is True
            if (suggestion is not None and meter is _DEFAULT_METER and page_index in (None, 0)
                    and not cropped and (not result.get("recognitionReview")
                                         or review_preparation_failed and written_clock_proved)):
                alternate = arguments.copy()
                alternate[2:4] = map(str, suggestion)
                try:
                    candidate = decode(alternate)
                    beats = candidate.get("measureBeats", [])
                    expected = suggestion[0] * 4 / suggestion[1]
                    original_beats = result["measureBeats"]
                    prior_reviews = set(result.get("timingReviewMeasures", []))
                    new_reviews = set(candidate.get("timingReviewMeasures", [])) - prior_reviews
                    established_prefix = len(original_beats) >= 3 and all(
                        abs(beat - expected) < .04 for beat in original_beats[:3])
                    acceptable_reviews = (
                        len(candidate.get("timingReviewMeasures", [])) <= len(prior_reviews)
                        or established_prefix and all(
                            abs(original_beats[i] - expected) >= .04 for i in new_reviews
                        )
                        # A newly flagged bar can reveal uncertainty hidden by the
                        # wrong default meter. Retain that warning if independent
                        # written clocks establish the corrected meter.
                        or written_clock_proved and len(new_reviews) == 1 and all(
                            0 <= i < len(original_beats) and abs(original_beats[i] - expected) >= .04
                            for i in new_reviews
                        ))
                    if (len(beats) == len(original_beats)
                            and all(abs(beat - expected) < .04 for beat in beats)
                            and not candidate["score"]["meterChanges"]
                            and len(candidate["events"]) >= .9 * len(result["events"])
                            and acceptable_reviews):
                        candidate["score"]["meterChanges"] = [dict(measureIndex=0,
                            numerator=suggestion[0], denominator=suggestion[1])]
                        if result.get("headReviewMeasures"):
                            candidate["headReviewMeasures"] = sorted(set(result["headReviewMeasures"])
                                                                    | set(candidate.get("headReviewMeasures", ())))
                        if review_preparation_failed:
                            candidate["recognitionReview"] = result["recognitionReview"]
                        result = candidate
                        inferred_meter = suggestion
                except (OSError, RuntimeError, subprocess.TimeoutExpired):
                    # Retain the first usable read if the optional retry fails.
                    pass
            evidence = result.pop("meterEvidence", {})
            if meter_context is not None:
                from .inherited_meter import retain_rhythm_only
                if cropped or inferred_meter is not None or result.get("recognitionReview"):
                    evidence = {}
                source_score = result["score"]
                if "printedSystemBraces" in result:
                    source_score = dict(source_score, printedSystemBraces=result["printedSystemBraces"])
                proof = meter_context.take_proof(page_index, evidence, meter, folder, source_score)
                if proof:
                    try:
                        candidate = decode(arguments + list(proof), isolated=True)
                    except (OSError, RuntimeError, subprocess.TimeoutExpired):
                        pass
                    else:
                        result = retain_rhythm_only(result, candidate)
            # Only compare reads on the same original frame. Keep prior camera,
            # navigation and meter decisions when the added ink cannot be isolated.
            if (getattr(self, "_retry_uncertain", True) and not cropped
                    and not result.get("recognitionReview") and not result.get("pageLayout")
                    and not evidence_request and inferred_meter is None and "--crop-source" not in arguments
                    and gray.shape == corrected.decoder_gray.shape and min(gray.shape) >= 320):
                from .chord_review import review
                from ._chord_admission import accepts
                try:
                    proposal = review(self, result, gray, corrected.decoder_gray, labels)
                    if proposal is not None:
                        alternate_labels, sites = proposal
                        packet = Path(folder) / "chords.page.gz"
                        write_page(packet, alternate_labels, gray, annotations)
                        candidate = decode([str(packet), *arguments[1:]])
                        if accepts(result, candidate, sites):
                            result = candidate
                except (OSError, RuntimeError, ValueError, subprocess.TimeoutExpired):
                    pass
            if trace is not None:
                trace.finish(result)
        result["paperWhitening"] = dict(policy=RASTER_POLICY, modelSha256=PAPER_FIELD_SHA256,
                                       segmentationRasterSha256=corrected.raw_sha256,
                                       annotationRasterSha256=annotation_hash,
                                       decoderRasterSha256=corrected.decoder_sha256,
                                       changed=corrected.changed)
        result["modelSha256"] = self.model_sha256
        result["initialMeter"] = list(meter)
        result["initialKeyFifths"] = key_fifths
        printed_warnings = result.get("warnings", [])
        result["warnings"] = list(_GENERAL_RECOGNITION_WARNINGS)
        result["warnings"].extend(printed_warnings)
        result["warnings"].extend(result.get("tablatureWarnings", []))
        if inferred_meter is not None:
            result["inferredOpeningMeter"] = list(inferred_meter)
            result["warnings"].append(f"Opening meter inferred as {inferred_meter[0]}/{inferred_meter[1]} "
                                      "from repeated written rhythms. Verify against the original score.")
        if result.get("recognitionReview", {}).get("unavailable"):
            result["warnings"].append("Additional recognition was unavailable. Check this page against the original.")
        if result.get("tempoReviewMeasures"):
            bars = ", ".join(str(i + 1) for i in result["tempoReviewMeasures"])
            result["warnings"].append("Check the printed tempo unit in page measures " + bars
                                      + ". Playback skips the unclear mark.")
        if result.get("headReviewMeasures"):
            bars = ", ".join(str(i + 1) for i in result["headReviewMeasures"])
            result["warnings"].append(
                "Check noteheads, staff assignment, dots or accidentals in page measures " + bars + ".")
        if result.get("measureGridUncertain"):
            result["warnings"].append("Check measure boundaries against the original page.")
        if result.get("timingReviewMeasures"):
            measures = ", ".join(str(i + 1) for i in result["timingReviewMeasures"])
            result["warnings"].append("Check rhythm in these page measures (counting from 1): " + measures)
        if not result["events"]:
            result["warnings"].append("No playable notes detected on this page.")
        return result
