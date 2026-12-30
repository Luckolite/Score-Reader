# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Isolated fret numbers in gaps of six equally spaced string rules."""

from functools import lru_cache
import cv2
import numpy as np


def _normal(mask):
    x, y, w, h = cv2.boundingRect(mask)
    shape = cv2.resize(
        mask[y : y + h, x : x + w].astype("f"), (18, 24), interpolation=cv2.INTER_AREA
    )
    return cv2.GaussianBlur(shape, (5, 5), 1)


@lru_cache(maxsize=1)
def _digits():
    bank = []
    for digit in range(10):
        examples = []
        for style in (
            cv2.FONT_HERSHEY_SIMPLEX,
            cv2.FONT_HERSHEY_DUPLEX,
            cv2.FONT_HERSHEY_COMPLEX,
        ):
            for stroke in (2, 4, 6):
                canvas = np.zeros((80, 80), np.uint8)
                cv2.putText(canvas, str(digit), (8, 60), style, 2, 1, stroke)
                examples.append(_normal(canvas))
        bank.append(examples)
    return np.asarray(bank)


def _scores(mask):
    a = _normal(mask)
    return np.mean((_digits() - a) ** 2, axis=(2, 3)).min(axis=1)


def frets(gray, labels, boxes):
    height, width = gray.shape
    # Restrict the search to six long rules with clear space on either side.
    mask = (cv2.threshold(gray, 154, 1, cv2.THRESH_BINARY_INV)[1]
            if gray.dtype == np.uint8 else (gray < 155).astype("uint8"))
    rows = np.flatnonzero(cv2.reduce(mask, 1, cv2.REDUCE_SUM, dtype=cv2.CV_32S) > width * 0.42)
    del mask
    if len(rows) < 6:
        return []
    lines = np.array(
        [np.mean(g) for g in np.split(rows, np.where(np.diff(rows) > 1)[0] + 1)]
    )
    out = []
    for start in range(len(lines) - 5):
        staff = lines[start : start + 6]
        gap = (staff[-1] - staff[0]) / 5
        if gap < 12 or np.max(np.abs(np.diff(staff) - gap)) > 0.12 * gap:
            continue
        if (start and staff[0] - lines[start - 1] < 1.6 * gap) or (
            start + 6 < len(lines) and lines[start + 6] - staff[-1] < 1.6 * gap
        ):
            continue
        selected = np.flatnonzero(
            (boxes[:, 1] >= staff[0] - gap)
            & (boxes[:, 1] <= staff[-1] + gap)
            & (boxes[:, 3] >= 0.38 * gap)
            & (boxes[:, 3] <= 0.95 * gap)
        )
        if len(selected) > 256:
            continue
        digits = []
        for i in selected:
            x, y, w, h, area = map(int, boxes[i])
            lane = int(round((y + h / 2 - staff[0]) / gap))
            if not (
                0 <= lane < 6
                and abs(y + h / 2 - staff[lane]) < 0.17 * gap
                and 0.22 * h < w < 0.97 * h
                and 0.12 * w * h < area < 0.69 * w * h
            ):
                continue
            loss = _scores((labels[y : y + h, x : x + w] == i).astype("uint8"))
            best, other = np.argsort(loss)[:2]
            if loss[best] < 0.060 and loss[other] - loss[best] > 0.024:
                digits.append((lane, x, y, x + w, y + h, str(best)))
        words = []
        for lane, x, y, r, b, text in sorted(digits):
            if words and words[-1][0] == lane and x - words[-1][3] < 0.27 * gap:
                _, l, t, _, bottom, prefix = words.pop()
                words.append((lane, l, min(t, y), r, max(b, bottom), prefix + text))
            else:
                words.append((lane, x, y, r, b, text))
        valid = [item for item in words if len(item[-1]) <= 2 and int(item[-1]) <= 36]
        if len(valid) >= 2 and len({item[0] for item in valid}) >= 2:
            for _, x, y, r, b, text in valid:
                out.append(
                    dict(
                        text=text,
                        left=x / width,
                        top=y / height,
                        right=r / width,
                        bottom=b / height,
                    )
                )
    return out
