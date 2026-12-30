# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
from pathlib import Path
import cv2
import numpy as np


def _statistics(a):
    """Return the same linear ranks as numpy.percentile for supported gray pages."""
    if a.ndim != 2 or a.dtype != np.uint8 or min(a.shape) < 8:
        raise ValueError("Expected a uint8 grayscale image at least 8x8")

    # Split exactly as np.array_split, allocating the remainder to the first cells.
    def edges(length):
        width, extra = divmod(length, 8)
        return [i * width + min(i, extra) for i in range(9)]

    rows, cols = map(edges, a.shape)
    # Each tile has < 2**24 samples under the page cap, so float32 histogram
    # counts are exact. Use int64 for accumulation, including the global row.
    hist = np.empty((65, 256), dtype=np.int64)
    for i in range(8):
        strip = a[rows[i] : rows[i + 1]]
        for j in range(8):
            tile = strip[:, cols[j] : cols[j + 1]]
            if tile.size <= 2**24:
                hist[8 * i + j] = cv2.calcHist([tile], [0], None, [256], [0, 256])[:, 0]
            else:
                hist[8 * i + j] = np.bincount(tile.ravel(), minlength=256)
    hist[-1] = hist[:-1].sum(axis=0)
    np.cumsum(hist, axis=1, out=hist)
    rank = (hist[:, -1] - 1) * 0.80
    rank[-1] = (a.size - 1) * 0.008
    left = np.floor(rank).astype(np.int64)
    right = np.ceil(rank).astype(np.int64)
    lower = (hist > left[:, None]).argmax(axis=1)
    upper = (hist > right[:, None]).argmax(axis=1)
    weight = rank - left
    delta = upper - lower
    # NumPy's _lerp uses the nearer endpoint to control rounding.
    levels = np.where(
        weight < 0.5, lower + delta * weight, upper - delta * (1.0 - weight)
    )
    lo, hi = np.percentile(levels[:-1], [10, 90])
    return [float(lo), float(hi), float(levels[-1])], hist[-1]


def stats(a):
    return _statistics(a)[0]


def veto(gray, cutoff, cdf):
    """Avoid dropping pencil marks and weak ledger strokes between the two peaks."""
    ink = int(cdf[cutoff])
    total = int(cdf[-1])
    black = int(cdf.searchsorted((ink + 1) // 2))
    white = int(cdf.searchsorted((ink + total + 1) // 2))
    first, last = cdf.searchsorted(
        [ink + (total - ink) * 0.25, ink + (total - ink) * 0.75]
    )
    limit = int(white - max(0.12 * (white - black), 2.6 * (last - first)))
    if limit <= cutoff or cdf[limit] - ink < 4:
        return False
    intermediate = cv2.inRange(gray, cutoff + 1, limit)
    local = cv2.boxFilter(
        intermediate,
        cv2.CV_16U,
        (5, 5),
        normalize=False,
        borderType=cv2.BORDER_CONSTANT,
    )
    return cv2.minMaxLoc(local)[1] >= 4 * 255


def faded_cutoff(info, cumulative):
    """Restore only faded, two-level scans with a clean gap between the two modes."""
    lo, hi, dark = info
    if hi - lo >= 24 or hi < 135 or not 30 <= hi - dark <= 163:
        return None
    # Use robust medians from opposite sides of the initial midpoint.
    total = int(cumulative[-1])
    pivot = int((hi + dark) * 0.5)
    ink = int(cumulative[pivot])
    if not 0.008 * total <= ink <= 0.40 * total:
        return None
    black = int(cumulative.searchsorted((ink + 1) // 2))
    white = int(cumulative.searchsorted((ink + total + 1) // 2))
    gap = white - black
    if not 32 <= gap <= 155:
        return None
    margin = max(5, int(0.27 * gap))
    below = lambda v: 0 if v < 0 else int(cumulative[min(v, 255)])
    ink_core = below(black + margin) - below(black - margin - 1)
    paper_core = below(white + margin) - below(white - margin - 1)
    if ink_core < 0.985 * ink or paper_core < 0.985 * (total - ink):
        return None
    between = below(white - margin - 1) - below(black + margin)
    if between > 0.002 * total:
        return None
    return (black + white) // 2


def route(info):
    (lo, hi, dark) = info
    return bool(hi - lo >= 30 and hi < 244 and (hi - dark >= 38))


def simplify(a, threshold=0.90):
    if min(a.shape) < 128 or a.size > 24000000 or not route(stats(a)):
        return a, 0.0
    return _simplify_routed(a, threshold)


def _simplify_routed(a, threshold=0.90):
    """Apply two-tone cleanup after the size and histogram checks have passed."""
    h, w = a.shape
    s = 48
    # Quartiles of byte samples interpolate exactly. Convert only the paper grid,
    # rather than padding a second full-size float image.
    tiles = (
        cv2.copyMakeBorder(a, 0, -h % s, 0, -w % s, cv2.BORDER_REFLECT)
        .reshape(-1, s, (w + s - 1) // s, s)
        .transpose(0, 2, 1, 3)
    )
    paper = np.percentile(tiles, 75, axis=(2, 3)).astype("f")
    median = cv2.medianBlur(paper, 5)
    paper = np.where(paper < median - 12, median, paper)
    bg = cv2.resize(
        paper, (paper.shape[1] * s, paper.shape[0] * s), interpolation=cv2.INTER_LINEAR
    )[:h, :w]
    diff = bg - a
    # A two-tone residual should have little probability mass between
    # background and dark ink. Use the upper ink quartile for scale.
    samples = diff[diff > 25]
    if samples.size < 64:
        return a, 0.0
    level = np.percentile(samples, 75)
    dark = samples[(samples > 0.65 * level) & (samples < 1.45 * level)]
    confidence = dark.size / samples.size
    if confidence < threshold or dark.size < 64:
        return a, confidence
    spread = np.median(dark)
    deep = (diff > 0.58 * spread) & (diff < 1.6 * spread)
    if deep.sum() < 64:
        return a, confidence
    med = np.median(diff[deep])

    def avg(x):
        return cv2.boxFilter(x, cv2.CV_32F, (101, 101), borderType=cv2.BORDER_REFLECT)

    m = avg(deep.astype("f"))
    delta = avg(diff * deep) / np.maximum(m, 0.001)
    cutoff = np.where(m < 0.006, med, np.clip(delta, 0.7 * med, 1.3 * med)) * 0.5
    return (diff < cutoff).astype("uint8") * 255, confidence


def prepare(gray):
    """Return the original array when the input falls outside the tested domain."""
    if gray.ndim != 2 or gray.dtype != np.uint8:
        raise ValueError("Expected uint8 grayscale")
    if min(gray.shape) < 128 or gray.size > 24000000:
        return gray
    return _prepare(gray, *_statistics(gray))


def _prepare(gray, info, cumulative):
    if not route(info):
        cutoff = faded_cutoff(info, cumulative)
        lo, hi, dark = info
        # Narrow tonal range with a continuous ink distribution. Preserve gray edges.
        if cutoff is None and hi - lo < 16 and 30 <= hi - dark <= 80 and dark >= 125:
            lower = int(cumulative.searchsorted(max(1, gray.size // 1000)))
            upper = int(cumulative.searchsorted(gray.size // 2))
            if 32 <= upper - lower <= 90:
                bg = cv2.blur(
                    cv2.morphologyEx(
                        gray, cv2.MORPH_CLOSE, np.ones((15, 15), "u1")
                    ).astype("f"),
                    (41, 41),
                )
                ink = bg - gray
                ink -= np.median(ink)
                depth = np.percentile(ink, 99.9)
                if depth >= 24:
                    return np.clip(
                        np.rint(255 * (1 - ink * 1.1 / depth)), 0, 255
                    ).astype("uint8")
        if cutoff is None or veto(gray, cutoff, cumulative):
            return gray
        return cv2.threshold(gray, cutoff, 255, cv2.THRESH_BINARY)[1]
    return _simplify_routed(gray)[0]


def prepare_path(source, destination):
    return prepare_with_context(source, destination)[0]


def prepare_with_context(source, destination):
    """Return the prepared path and its ambiguity, or None for unexamined sources."""
    src = Path(source)
    dst = Path(destination)
    if src.suffix.lower() not in (".png", ".jpeg", ".jpg"):
        return src, False
    from PIL import Image

    # Let the original reader handle transparency, animation and orientation.
    with Image.open(src) as metadata:
        if (
            metadata.width * metadata.height > 24_000_000
            or min(metadata.size) < 128
            or metadata.mode not in ("L", "RGB")
            or metadata.getexif().get(274, 1) != 1
            or "transparency" in metadata.info
            or getattr(metadata, "n_frames", 1) != 1
        ):
            return src, None
    gray = cv2.imdecode(
        np.frombuffer(src.read_bytes(), dtype=np.uint8), cv2.IMREAD_GRAYSCALE
    )
    if gray is None:
        raise ValueError("Image unreadable")
    if min(gray.shape) < 128 or gray.size > 24000000:
        return src, False
    info, cumulative = _statistics(gray)
    out = _prepare(gray, info, cumulative)
    if out is gray:
        return src, route(info)
    if dst.suffix.lower() != ".png":
        raise ValueError("Use lossless PNG")
    (ok, payload) = cv2.imencode(".png", out)
    if not ok:
        raise ValueError("Could not encode image")
    with dst.open("xb") as stream:
        stream.write(payload.tobytes())
    return dst, False
