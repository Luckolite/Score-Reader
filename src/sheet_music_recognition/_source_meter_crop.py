"""Bounded recognition of decoder-selected cells on the original raster."""
import hashlib
import re
from collections import Counter

import numpy as np

_CAP = 16
_DIGIT = re.compile(r"[0-9]{1,2}\Z")
_ID = re.compile(r"[a-f0-9]{64}\Z")


def _digit(reader, cell):
    import cv2

    images = []
    for gamma in (1.0, 1.5, 0.5):
        adjusted = np.uint8(255 * (cell.astype(np.float32) / 255) ** gamma)
        enlarged = cv2.resize(adjusted, None, fx=3, fy=3, interpolation=cv2.INTER_CUBIC)
        padded = cv2.copyMakeBorder(enlarged, 8, 8, 8, 8, cv2.BORDER_CONSTANT, value=255)
        images.append(cv2.cvtColor(padded, cv2.COLOR_GRAY2BGR))
    result = reader.recognize_txt(images)
    votes = Counter(int(text.strip()) for text, confidence in zip(result.txts, result.scores)
                    if confidence >= .82 and _DIGIT.fullmatch(text.strip()))
    if len(votes) != 1 or max(votes.values()) < 2:
        return None
    return next(iter(votes))


def responses_on_original(request, gray, reader):
    if not isinstance(request, dict) or not isinstance(request.get("crops"), list):
        return ()
    crops = request["crops"]
    if not 0 < len(crops) <= _CAP or request.get("sha256") != hashlib.sha256(memoryview(gray)).hexdigest():
        return ()
    height, width = gray.shape
    recognized = {}
    for crop in crops:
        if not isinstance(crop, dict):
            return ()
        identity = crop.get("id")
        if not isinstance(identity, str) or not _ID.fullmatch(identity) or identity in recognized:
            return ()
        x, y, size, upper, lower = (crop.get(k) for k in ("left", "top", "width", "upperHeight", "lowerHeight"))
        if (not all(type(value) is int for value in (x, y, size, upper, lower))
                or not 5 <= size <= 120 or not 10 <= upper <= 80 or not 10 <= lower <= 80
                or not 0 <= x <= width-size or not 0 <= y <= height-upper-lower):
            return ()
        top = _digit(reader, gray[y:y+upper, x:x+size])
        bottom = _digit(reader, gray[y+upper:y+upper+lower, x:x+size])
        recognized[identity] = f"{top}/{bottom}" if top and top <= 24 and bottom in (2, 4, 8, 16, 32) else None
    return tuple(f"{identity} {reading}" for identity, reading in recognized.items() if reading is not None)
