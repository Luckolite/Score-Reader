# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Optional CPU ONNX segmentation for the supplied v3 model."""

import hashlib
from pathlib import Path
import struct
from threading import Lock

import numpy as np

from ._tile_plan import tile_edges as _tile_edges, tile_windows as _tile_windows, tile_starts


MODEL_SHA256 = "e436efe12ddc598add9540378d6772622a2ad9d7bdb1f9d4c0ab87e3144402a7"
WINDOW = 320
MAX_PAGE_PIXELS = 20_000_000
_CPU_PROVIDER = "CPUExecutionProvider"


def _read_model(path, digest):
    model = Path(path).read_bytes()
    if hashlib.sha256(model).hexdigest() != digest:
        raise ValueError("ONNX segmentation model checksum mismatch")
    return model


def _asymmetric_cpu_model(model):
    # For nearest-neighbor 2×, both coordinate modes select floor(output / 2).
    # The checked recipe updates only the coordinate attributes in the pinned graph.
    recipe = Path(__file__).with_name("asymmetric-stock.recipe").read_bytes()
    if hashlib.sha256(recipe).hexdigest() != "42a486a8bcc2cf5feb7ac815f1432fbd30145d8add862ad02a2ef72341c8d9bb":
        raise ValueError("ONNX nearest-neighbor recipe checksum mismatch")
    magic, source_sha, output_sha, count = struct.unpack_from(">4s32s32sI", recipe)
    if magic != b"ONX1" or count != 4 or hashlib.sha256(model).digest() != source_sha:
        raise ValueError("ONNX nearest-neighbor recipe model mismatch")
    source = memoryview(model)
    chunks = []
    cursor, previous = 72, 0
    for _ in range(count):
        offset, removed, length = struct.unpack_from(">IHH", recipe, cursor)
        cursor += 8
        chunks.extend((source[previous:offset], recipe[cursor:cursor + length]))
        cursor += length
        previous = offset + removed
    chunks.append(source[previous:])
    result = b"".join(chunks)
    if cursor != len(recipe) or hashlib.sha256(result).digest() != output_sha:
        raise ValueError("ONNX nearest-neighbor output checksum mismatch")
    return result


def _open_session(ort, model, threads):
    options = ort.SessionOptions()
    options.intra_op_num_threads = threads
    options.log_severity_level = 3
    session = ort.InferenceSession(model, options, providers=[_CPU_PROVIDER])
    session.disable_fallback()
    if session.get_providers()[:1] != [_CPU_PROVIDER]:
        raise RuntimeError("Requested segmentation provider is unavailable")
    inputs = session.get_inputs()
    if ([(port.shape, port.type) for port in inputs] != [([1, 3, WINDOW, WINDOW], "tensor(float)")]
            or [port.type for port in session.get_outputs()] != ["tensor(int64)"]):
        raise ValueError("Unexpected ONNX segmentation tensor contract")
    return session, inputs[0].name


def _label_plane(prediction):
    if prediction.size != WINDOW * WINDOW or prediction.dtype != np.int64:
        raise ValueError("Unexpected ONNX segmentation output")
    if prediction.min() < 0 or prediction.max() > 5:
        raise ValueError("Invalid ONNX segmentation class")
    return prediction.reshape(WINDOW, WINDOW)


class OnnxTileSegmentation:
    """Keep the stock input, output and ownership rules for an optional ONNX runtime."""

    def __init__(self, model_path, threads=2):
        import onnxruntime as ort

        if threads < 1:
            raise ValueError("ONNX segmentation requires a positive thread count")
        model = _asymmetric_cpu_model(_read_model(model_path, MODEL_SHA256))
        self._session, self._input_name = _open_session(ort, model, threads)
        self._lock = Lock()

    def predict(self, gray):
        """Return one class per pixel of the supplied grayscale page."""
        if (not isinstance(gray, np.ndarray) or gray.dtype != np.uint8
                or gray.ndim != 2 or not gray.size or gray.size > MAX_PAGE_PIXELS):
            raise ValueError("Invalid grayscale page")
        with self._lock:
            return self._predict(gray)

    def _predict(self, gray):
        height, width = gray.shape
        rows = [slice(at, min(height, at + WINDOW)) for at in tile_starts(height)]
        columns = [slice(at, min(width, at + WINDOW)) for at in tile_starts(width)]
        labels = np.empty_like(gray)
        tensor = np.full((1, 3, WINDOW, WINDOW), 255, dtype=np.float32)
        white_prediction = None
        for (row, column), owned in _tile_windows(height, width, _tile_edges(), rows, columns):
            plane = gray[row, column]
            h, w = plane.shape
            white = bool(np.all(plane == 255))
            if white and white_prediction is not None:
                prediction = white_prediction
            else:
                tensor[0, :, :h, :w] = plane
                raw, = self._session.run(None, {self._input_name: tensor})
                prediction = _label_plane(raw)
                if white:
                    white_prediction = prediction
            np.copyto(labels[row, column], prediction[:h, :w], where=owned, casting="unsafe")
        return labels
