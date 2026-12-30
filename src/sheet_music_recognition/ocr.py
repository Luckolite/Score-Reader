# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Bundled, offline OCR for raster score text and scanned tablature frets."""

import os
import re
import sys
from itertools import repeat

import numpy as np


_TEMPO_NUMBER = re.compile(
    r"=\s*(\d{2,3})\s*[)\]]?"
    r"(?:\s+[A-G][#b♯♭]?(?:(?:maj|min|dim|aug|sus|add|m|M|Δ|∆|ø|°)?[0-9#b♯♭+\-]*)?"
    r"(?:/[A-G][#b♯♭]?)?)?\s*$"
)


def _isolated_numbers(words, max_digits=None):
    for word in words:
        value = str(word.get("text", "")).strip()
        if (max_digits is None or len(value) <= max_digits) and value.isascii() and value.isdigit():
            yield word, int(value), len(value)


def _number_box(word, number):
    return dict(value=number, left=word["left"], top=word["top"],
                right=word["right"], bottom=word["bottom"])


def measure_numbers(words):
    """Offer isolated numbers; the decoder validates system placement and sequence."""
    return [_number_box(word, number)
            for word, number, _ in _isolated_numbers(words, max_digits=4) if number >= 1]


def tempo_numbers(words):
    """Bound BPM digits within an OCR line; the Java decoder verifies the equals glyph."""
    result = []
    for word in words:
        value = str(word.get("text", ""))
        if "=" not in value:
            continue
        # OCR can join the adjacent chord symbol to the tempo direction.
        # Keep the BPM box separate; arbitrary trailing prose remains rejected.
        match = _TEMPO_NUMBER.search(value)
        if not match:
            continue
        bpm = int(match.group(1))
        if bpm < 30 or bpm > 400:
            continue
        width = word["right"] - word["left"]
        if width <= 0 or not value:
            continue
        left = word["left"] + width * match.start(1) / len(value)
        result.append(dict(value=bpm, left=left, top=word["top"],
                           right=word["left"] + width * match.end(1) / len(value), bottom=word["bottom"],
                           annotationLeft=word["left"]))
    return result


def rest_count_numbers(words):
    """Offer isolated numerals to the decoder's multi-measure-rest geometry check."""
    return [_number_box(word, number)
            for word, number, _ in _isolated_numbers(words) if 2 <= number <= 32]


def page_annotations(words, tab_words):
    """Keep musical OCR separate from native PDF tablature annotations."""
    words = list(words)
    measures, rests = [], []
    for word, number, digits in _isolated_numbers(words):
        if digits <= 4 and number >= 1:
            measures.append(_number_box(word, number))
        if 2 <= number <= 32:
            rests.append(_number_box(word, number))
    return {"words": words, "tabWords": list(tab_words),
            "measureNumbers": measures, "tempoNumbers": tempo_numbers(words), "restCounts": rests}


def _opening_tempo(gray, words, recognize):
    """Re-read at most one missed opening equation, leaving final ink proof to Java."""
    import cv2
    height, width = gray.shape
    # Limit work to the upper-left header. Require two distinct, aligned rules.
    patch = gray[:256, :min(512, width // 4)]
    if min(patch.shape) < 32:
        return []
    stats = cv2.connectedComponentsWithStats((patch < 160).astype(np.uint8))[2][1:]
    if len(stats) > 384:
        return []
    parts = stats.tolist()
    lines = [(x, y, w, h) for x, y, w, h, area in parts
             if 6 <= w <= 32 and h <= .25*w and area >= .72*w*h]
    for x, y, size, thick in lines:
        if not any(abs(u-x) <= 1 and abs(w-size) <= 1 and v > y+thick
                   and v-y <= .55*size for u, v, w, h in lines):
            continue
        # A beat note sits to the left, with a stem above and head below the rules.
        if not any(0 < x-u-w < 1.2*size and .65*size < w < 2*size
                   and 1.5*size < h < 4*size and v < y-size and v+h > y+.6*size
                   for u, v, w, h, area in parts):
            continue
        digits = sorted((u, v, w, h) for u, v, w, h, area in parts
                        if x+size < u < x+5*size and v <= y < v+h
                        and .25*size <= w <= 1.2*size and .8*size <= h <= 2*size)
        if len(digits) not in (2, 3) or digits[0][0] > x+2*size:
            continue
        if any(not 0 < b[0]-a[0]-a[2] <= .6*size for a, b in zip(digits,digits[1:])):
            continue
        left = digits[0][0]
        right = max(u+w for u, v, w, h in digits)
        top = min(v for u, v, w, h in digits)
        bottom = max(v+h for u, v, w, h in digits)
        if (right+size >= patch.shape[1] or top < 3 or bottom+3 >= len(patch)
                or np.any(patch[top:bottom, right:right+size] < 160)):
            continue
        if any(w['left']*width < right and w['right']*width > left
               and w['top']*height < bottom and w['bottom']*height > top
               and any(c.isdigit() for c in w['text']) for w in words):
            return []
        crops = [cv2.cvtColor(gray[top-p:bottom+p, left-p:right+p], cv2.COLOR_GRAY2BGR)
                 for p in (1, 3)]
        result = recognize(crops)
        if (result.txts is None or result.scores is None or len(result.txts) != 2
                or len(result.scores) != 2 or result.txts[0] != result.txts[1]
                or not all(score >= .97 for score in result.scores) or not re.fullmatch('[0-9]{2,3}', result.txts[0])
                or len(result.txts[0]) != len(digits) or not 30 <= int(result.txts[0]) <= 400):
            return []
        return [dict(value=int(result.txts[0]), left=left/width, top=top/height, right=right/width,
                     bottom=bottom/height, annotationLeft=x/width)]
    return []


def _refine_opening_tempo(review, annotations, recognize):
    """Sharpen a loose equation box without overruling a different printed value."""
    tokens = annotations.get("tempoNumbers", [])
    if len(tokens) > 1:
        return annotations
    words = annotations.get("words", [])
    if tokens:
        box = tokens[0]
        if box["left"] >= .25 or box["top"] * review.shape[0] >= 256:
            return annotations
        # Ignore only the original equation, leaving conflicting digits as vetoes.
        words = [w for w in words if not any(t["value"] == box["value"] for t in tempo_numbers([w]))]
    result = _opening_tempo(review, words, recognize)
    if not result:
        return annotations
    if tokens:
        new = result[0]
        if (box["value"] != new["value"] or new["left"] >= box["right"]
                or new["right"] <= box["left"] or new["top"] >= box["bottom"]
                or new["bottom"] <= box["top"]
                or new["bottom"] - new["top"] >= box["bottom"] - box["top"]):
            return annotations
    return dict(annotations, tempoNumbers=result)


def _byte_detector_input(preprocess):
    import cv2

    # Each byte has only 256 possible normalized values per channel. Generate
    # them with the pinned detector's own arithmetic, including float rounding.
    levels = np.repeat(np.arange(256, dtype=np.uint8)[:, None, None], 3, axis=2)
    lookup = preprocess.normalize(levels).astype(np.float32)
    tables = [np.ascontiguousarray(lookup[:, 0, index]) for index in range(3)]

    def prepare(image):
        resized = preprocess.resize(image)
        if resized is None:
            return None
        # Write directly to the detector's planar input, reusing one byte channel.
        height, width = resized.shape[:2]
        tensor = np.empty((1, 3, height, width), dtype=np.float32)
        channel = np.empty((height, width), dtype=np.uint8)
        for index, table in enumerate(tables):
            cv2.extractChannel(resized, index, dst=channel)
            cv2.LUT(channel, table, dst=tensor[0, index])
        return tensor

    return prepare


def _detector_inference(run, *, fallback=None):
    ordinary = run if fallback is None else fallback
    if sys.platform != "win32":
        return ordinary
    import platform
    if platform.machine() != "AMD64":
        return ordinary
    import ctypes

    # The pinned text detector contains subnormal convolution weights. Limit
    # the Windows floating-point mode change to the calling inference thread.
    control = ctypes.CDLL("ucrtbase")._controlfp_s
    control.argtypes = [ctypes.POINTER(ctypes.c_uint), ctypes.c_uint, ctypes.c_uint]
    denormal_mask, flush_denormals = 0x03000000, 0x01000000

    def detect(*args, **kwargs):
        previous = ctypes.c_uint()
        current = ctypes.c_uint()
        if control(ctypes.byref(previous), 0, 0):
            return ordinary(*args, **kwargs)
        try:
            if control(ctypes.byref(current), flush_denormals, denormal_mask):
                return ordinary(*args, **kwargs)
            return run(*args, **kwargs)
        finally:
            control(ctypes.byref(current), previous.value, denormal_mask)

    return detect


class LocalOcr:
    def __init__(self, threads=2):
        try:
            from ._ocr_engine import ScorePageOcr
        except ImportError as error:
            raise RuntimeError(
                "Recognition dependencies are missing. Run: "
                "pip install --upgrade score-reader"
            ) from error
        self.engine = ScorePageOcr(params={
            "EngineConfig.onnxruntime.intra_op_num_threads": min(threads, os.cpu_count() or 1),
        })
        detector = self.engine.text_det
        detector.session = _detector_inference(detector.session)
        # With the minimum-side policy the preprocessor is independent of page size.
        if detector.limit_type == "min":
            prepare = _byte_detector_input(detector.get_preprocess(0))
            detector.get_preprocess = lambda _max_wh: prepare

    def words(self, gray):
        """Return decoder words in normalized page coordinates."""
        if not isinstance(gray, np.ndarray) or gray.ndim != 2 or gray.dtype != np.uint8:
            raise ValueError("OCR expects a 2D uint8 grayscale page")
        height, width = gray.shape
        result = self.engine(gray)
        if result.boxes is None or result.txts is None:
            return []
        words = []
        scores = result.scores if result.scores is not None else repeat(1.0)
        if len(result.boxes) == 0:
            return words
        minima = result.boxes.min(axis=1)
        maxima = result.boxes.max(axis=1)
        for low, high, value, score in zip(minima, maxima, result.txts, scores):
            value = value.strip()
            # A tab string crossing a fret can be read as a leading minus sign.
            # Negative frets do not exist, so retain the printed digit evidence.
            numeric = value.strip("-–—")
            if numeric.isdigit():
                value = numeric
            if score < .5 or not value:
                continue
            byte_length = len(value) if value.isascii() else len(value.encode("utf-8"))
            if byte_length > 10000:
                continue
            left = max(0.0, min(1.0, float(low[0]) / width))
            right = max(0.0, min(1.0, float(high[0]) / width))
            top = max(0.0, min(1.0, float(low[1]) / height))
            bottom = max(0.0, min(1.0, float(high[1]) / height))
            if left < right and top < bottom:
                words.append(dict(text=value, left=left, top=top, right=right, bottom=bottom))
                if len(words) == 10000:
                    break
        if len(words) < 10000:
            self._return_instruction(gray, words)
        return words

    def _return_instruction(self, gray, words):
        """Retry a small, higher resolution band above an isolated Coda caption."""
        captions = [w for w in words if w["text"].casefold() == "coda"]
        if len(captions) != 1 or captions[0]["right"] > .45:
            return
        jump = re.compile(r"(?:d[.\s]*[sc](?:[.\s]|al|$)|da\s*capo|dal\s*segno)", re.I)
        if any(jump.match(w["text"]) for w in words):
            return
        height, width = gray.shape
        top = round(captions[0]["top"] * height)
        bottom = round(captions[0]["bottom"] * height)
        unit = bottom - top
        x, y = int(width * .48), max(0, top - 5 * unit)
        end = min(height, bottom + unit)
        if not 8 <= unit <= height * .04 or (end - y) * (width - x) > 1_000_000:
            return
        import cv2

        result = self.engine(cv2.resize(gray[y:end, x:], None, fx=2, fy=2))
        if result.boxes is None or result.txts is None or result.scores is None:
            return
        candidate = None
        for box, text, score in zip(result.boxes, result.txts, result.scores):
            if not jump.match(text.strip()):
                continue
            if not re.fullmatch(r"D\.\s*[SC]\.\s*al", text.strip(), re.I):
                return
            if candidate is not None or not score >= .8:
                return
            left, upper = box.min(axis=0) / 2
            right, lower = box.max(axis=0) / 2
            if not (0 <= left < right <= width - x and 0 <= upper < lower <= top - y):
                return
            # Keep the fused box. The decoder must independently see the
            # printed sign inside it before interpreting a return to Coda.
            candidate = dict(text=text.strip(), left=(x + float(left)) / width,
                             top=(y + float(upper)) / height, right=(x + float(right)) / width,
                             bottom=(y + float(lower)) / height)
        if candidate:
            words.append(candidate)
