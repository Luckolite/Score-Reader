# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Coverage codec for the negotiated whole-preview structural-review case."""

from hashlib import sha256
from struct import Struct


_RECORD = Struct('>4s14i')
_MAGIC = b'GSR1'
_PREVIEW_BILINEAR = 1
_MAX_PIXELS = 20_000_000


def _bounds(rect, width, height):
    left, top, right, bottom = rect
    if not 0 <= left < right <= width or not 0 <= top < bottom <= height:
        raise ValueError('Observed coverage is outside its raster')
    return rect


def raw_preview_trailer(page, preview, candidate, labels, corrected, primary_observed, retry_observed):
    return raw_preview_registration(page, preview, candidate, labels, corrected,
                                    primary_observed, retry_observed)[1]


def raw_preview_registration(page, preview, candidate, labels, corrected, primary_observed, retry_observed):
    """Caller has chosen the exact primary-preview bilinear resample branch."""
    if not 0 <= page <= 100_000:
        raise ValueError('Structural support requires a known physical page')
    before_height, before_width = preview.shape
    height, width = candidate.shape
    if (min(before_width, before_height, width, height) <= 0
            or preview.size > _MAX_PIXELS or candidate.size > _MAX_PIXELS
            or height != max(1, round(before_height * width / before_width))):
        raise ValueError('Invalid registered preview dimensions')
    header = _RECORD.pack(_MAGIC, page, _PREVIEW_BILINEAR, before_width, before_height, width, height,
                          *_bounds(primary_observed, before_width, before_height),
                          *_bounds(retry_observed, width, height))
    # Use the same parent digest for both fields of this packet. A mutable
    # preview must be hashed afresh for every registration.
    parent = sha256(memoryview(preview)).digest()
    digest = sha256(parent)
    digest.update(header)
    for plane in (candidate, labels, corrected):
        if plane.shape != (height, width) or plane.dtype.name != 'uint8' or not plane.flags.c_contiguous:
            raise ValueError('Structural support requires aligned byte planes')
        digest.update(memoryview(plane))
    return parent, header + digest.digest()
