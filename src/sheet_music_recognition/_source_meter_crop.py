"""Bounded recognition of decoder-selected cells on the original raster."""
import hashlib
import re
from collections import Counter

import numpy as np

_CAP = 16
_DIGIT = re.compile(r"[0-9]{1,2}\Z")
_ID = re.compile(r"[a-f0-9]{64}\Z")


def _digit_votes(reader, cell, minimum):
    import cv2
    images = []
    for gamma in (1.0, 1.5, 0.5):
        adjusted = np.uint8(255 * (cell.astype(np.float32) / 255) ** gamma)
        enlarged = cv2.resize(adjusted, None, fx=3, fy=3, interpolation=cv2.INTER_CUBIC)
        padded = cv2.copyMakeBorder(enlarged, 8, 8, 8, 8, cv2.BORDER_CONSTANT, value=255)
        images.append(cv2.cvtColor(padded, cv2.COLOR_GRAY2BGR))
    result = reader.recognize_txt(images)
    return Counter(int(text.strip()) for text, confidence in zip(result.txts, result.scores)
                   if confidence >= minimum and _DIGIT.fullmatch(text.strip())), result


def _remove_shared_ink(cell, edge):
    pixels = cell.astype(np.float32)
    paper = np.maximum(np.median(pixels[:, :edge], axis=1), np.median(pixels[:, -edge:], axis=1))
    return np.uint8(np.minimum(255, pixels + 255 - paper[:, None]))


class _Evidence:
    def __init__(self):
        self.numbers = set()
        self.direct = False
        self.normalized = False
        self.supported = False
        self.repeated_hint = False
        self.unanimous = False
        self.strong = False

    def observe(self, result):
        self.numbers.update(int(t.strip()) for t in result.txts if _DIGIT.fullmatch(t.strip()))


def _digit(reader, cell, evidence=None):
    if evidence is None:
        evidence = _Evidence()
    votes, unadjusted = _digit_votes(reader, cell, .82)
    evidence.observe(unadjusted)
    evidence.unanimous = len(evidence.numbers) == 1 and sum(
        bool(_DIGIT.fullmatch(t.strip())) for t in unadjusted.txts) == 3
    evidence.strong = bool(votes)
    evidence.direct = len(evidence.numbers) == 1 and max(votes.values(), default=0) >= 2
    if len(votes) > 1:
        return None
    if votes and max(votes.values()) >= 2:
        return next(iter(votes))
    # Shared darkness at both sides of a bounded cell can be staff or paper ink.
    # Recheck only an otherwise consistent numeral in two conservative views.
    hints = Counter(int(text.strip()) for text, confidence in zip(unadjusted.txts, unadjusted.scores)
                    if confidence >= .45 and _DIGIT.fullmatch(text.strip()))
    evidence.supported = bool(hints)
    evidence.repeated_hint = (len(evidence.numbers) == 1 and len(hints) == 1
                              and sum(bool(_DIGIT.fullmatch(t.strip())) for t in unadjusted.txts) >= 2)
    if len(hints) != 1 or max(hints.values()) < 2:
        return None
    digit = next(iter(hints))
    for edge in (1, 2):
        normalized = _remove_shared_ink(cell, edge)
        adjusted, result = _digit_votes(reader, normalized, .82)
        evidence.observe(result)
        if list(adjusted) != [digit] or adjusted[digit] < 2:
            return None
    evidence.normalized = True
    return digit


def _above_rule(reader, cell, evidence, *, upper=False, trim_start=False):
    # Only shorten the original cell at a dark staff line near its lower edge.
    # The line must cross both margins. Never include a neighbouring symbol.
    if len(evidence.numbers) > 1:
        return None
    height = len(cell)
    start = max(10, height - height // 5)
    if height - start < 3:
        return None
    left = cell[:, :2].sum(axis=1, dtype=np.int32)
    right = cell[:, -2:].sum(axis=1, dtype=np.int32)
    edges = np.maximum(left, right)
    rule = start + int(edges[start:].argmin())
    if rule <= 10 or rule >= height - 1 or min(left.max(), right.max()) - edges[rule] < 48:
        return None
    # The unresolved slot must also contain a body darker than its surroundings.
    ink = cell[:rule-1, 2:-2].min(axis=1).astype(np.int32)
    if np.count_nonzero(edges[:rule-1] - 2 * ink >= 48) < height // 4:
        return None
    # For a normalized upper digit hold the proven bottom line fixed and
    # vary the start instead. The middle line may touch the denominator.
    for index, stop in enumerate((rule, rule - 1), 1):
        view = cell[index-1:rule] if trim_start else cell[:stop]
        if upper:
            view = _remove_shared_ink(view, index)
        votes, result = _digit_votes(reader, view, .82)
        evidence.observe(result)
        if len(evidence.numbers) != 1 or max(votes.values(), default=0) < 2:
            return None
    return next(iter(evidence.numbers))


def _across_rule(reader, upper, lower, above, below):
    # The middle staff line can obscure the start of the lower numeral.
    # Keep every view inside the selected cells and reject competing digits.
    height, width = lower.shape
    if (not above.repeated_hint or len(above.numbers) != 1 or below.numbers
            or width < 12 or height < 16 or len(upper) < 16):
        return None, None
    numerator = next(iter(above.numbers))
    if not 1 <= numerator <= 24:
        return None, None
    left = lower[:, :2].sum(axis=1, dtype=np.int32)
    right = lower[:, -2:].sum(axis=1, dtype=np.int32)
    edges = np.maximum(left, right)
    rule = int(edges[:height // 5].argmin())
    if rule == 0 or min(left.max(), right.max()) - edges[rule] < 48:
        return None, None
    ink = lower[:, 2:-2].min(axis=1).astype(np.int32)
    if np.count_nonzero(edges - 2 * ink >= 48) < height // 4:
        return None, None
    if above.normalized:
        for edge in (1, 2):
            votes, result = _digit_votes(reader, _remove_shared_ink(lower[rule+2:], edge), .82)
            below.observe(result)
            if len(below.numbers) != 1 or max(votes.values(), default=0) < 2:
                return None, None
        return numerator, next(iter(below.numbers))
    for edge in (1, 2):
        votes, result = _digit_votes(reader, _remove_shared_ink(upper, edge), .82)
        above.observe(result)
        if len(above.numbers) != 1 or votes[numerator] < 2:
            return None, None
    for cell in (lower[rule+1:], lower[rule+1:, 2:-2]):
        votes, result = _digit_votes(reader, cell, .82)
        below.observe(result)
        if len(below.numbers) != 1 or max(votes.values(), default=0) < 2:
            return None, None
    return numerator, next(iter(below.numbers))


def _sloped_pair(reader, cell, split, above, below):
    # A tilted middle rule can enter both cells. Locate each margin separately,
    # keeping every view inside the original proposed rectangle.
    height, width = cell.shape
    band = min(split, height - split) // 5
    if (band < 5 or width < 16 or not .5 * split <= width <= 1.3 * split
            or len(above.numbers) > 1 or len(below.numbers) > 1
            or below.numbers.difference((2, 4, 8, 16, 32))):
        return None, None
    weights = np.maximum(int(cell.max()) * 2 // 3 - cell.astype(np.int32), 0).sum(axis=0)
    if not weights.any():
        return None, None
    center = round(float(np.average(np.arange(width), weights=weights)))
    radius = (width - 2) // 2
    if center < radius or center + radius > width:
        return None, None
    body = cell[:, center - radius:center + radius]
    left = body[:, :2].sum(axis=1, dtype=np.int32)
    right = body[:, -2:].sum(axis=1, dtype=np.int32)
    lines = []
    for start, stop in ((0, band), (split - band, split + band), (height - band, height)):
        a = start + int(left[start:stop].argmin())
        b = start + int(right[start:stop].argmin())
        if abs(a - b) > band or min(left.max() - left[a], right.max() - right[b]) < 48:
            return None, None
        lines.append((a, b))
    first, middle, last = lines
    if (abs(middle[0] - middle[1]) < 2 or (middle[0] - middle[1]) * (first[0] - first[1]) <= 0
            or min(last) - max(middle) < 3 * band or min(middle) - max(first) < 3 * band):
        return None, None
    if not above.numbers and not below.numbers:
        # Without an original numeric hint, require independent recognition
        # on the unnormalized body before touching either staff line.
        hints, result = _digit_votes(reader, body[:split, 1:-1], .45)
        above.observe(result)
        if len(above.numbers) != 1 or max(hints.values(), default=0) < 2:
            return None, None
    upper = body[sum(first) // 2:min(middle) - 1, 1:-1]
    lower = body[max(middle):min(last)]
    for view, evidence in ((_remove_shared_ink(upper, 2), above),
                           (_remove_shared_ink(upper, 3), above), (lower, below), (lower[1:], below)):
        votes, result = _digit_votes(reader, view, .82)
        evidence.observe(result)
        if len(evidence.numbers) != 1 or max(votes.values(), default=0) < 2:
            return None, None
    return next(iter(above.numbers)), next(iter(below.numbers))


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
        upper_cell = gray[y:y+upper, x:x+size]
        lower_cell = gray[y+upper:y+upper+lower, x:x+size]
        above, below = _Evidence(), _Evidence()
        top = _digit(reader, upper_cell, above)
        bottom = _digit(reader, lower_cell, below)
        if above.direct and top and top <= 24 and bottom is None:
            bottom = _above_rule(reader, lower_cell, below)
        elif below.direct and bottom in (2, 4, 8, 16, 32) and top is None and above.numbers:
            top = _above_rule(reader, upper_cell, above, upper=True)
        elif (top is None and bottom is None and above.unanimous and below.unanimous
              and above.supported and below.strong and len(above.numbers) == len(below.numbers) == 1
              and next(iter(below.numbers)) in (2, 4, 8, 16, 32)):
            # Both digits survived every gamma. Verify the lower digit above
            # the staff line and the upper digit at both paper edge widths.
            bottom = _above_rule(reader, lower_cell, below)
            if bottom:
                for edge in (1, 2):
                    votes, result = _digit_votes(reader, _remove_shared_ink(upper_cell, edge), .82)
                    above.observe(result)
                    if len(above.numbers) != 1 or max(votes.values(), default=0) < 2:
                        break
                else:
                    top = next(iter(above.numbers))
        elif top is None and bottom is None:
            top, bottom = _across_rule(reader, upper_cell, lower_cell, above, below)
        elif (above.normalized and bottom is None and not below.supported and len(below.numbers) == 1
              and below.numbers.isdisjoint((2, 4, 8, 16, 32))):
            top, bottom = _across_rule(reader, upper_cell, lower_cell, above, _Evidence())
        if (above.normalized and top and top <= 24 and above.numbers == {top}
                and bottom is None and crop.get("measure") == 0
                and below.repeated_hint and len(below.numbers) == 1
                and not below.numbers.isdisjoint((2, 4, 8, 16, 32))):
            bottom = _above_rule(reader, lower_cell, below, trim_start=True)
        if top is None and bottom is None and crop.get("measure") == 0:
            top, bottom = _sloped_pair(reader, gray[y:y+upper+lower, x:x+size], upper, above, below)
        recognized[identity] = f"{top}/{bottom}" if top and top <= 24 and bottom in (2, 4, 8, 16, 32) else None
    return tuple(f"{identity} {reading}" for identity, reading in recognized.items() if reading is not None)
