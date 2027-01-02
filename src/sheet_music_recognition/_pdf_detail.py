# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Optional second PDF render for a distant sheet on a scanned page."""

import math

import numpy as np

from .reader import _SAMPLE_EDGE


def possible_surround(gray):
    """Screen the page border before requesting a higher-resolution raster. The decoder still proves the paper and staves."""
    h, w = gray.shape
    sample = gray[::max(1, h // 96), ::max(1, w // 96)]
    edge = np.concatenate((sample[0], sample[-1], sample[:, 0], sample[:, -1]))
    outside = int(np.median(edge))
    if np.count_nonzero(abs(edge.astype(np.int16) - outside) <= 18) < .8 * edge.size:
        return False
    paper = sample >= max(140, outside + 18)
    return .012 <= paper.mean() <= .65


def render_detail(page, fallback, shape):
    """Preserve native image density. Never count renderer interpolation as source pixels."""
    try:
        import pypdfium2.raw as pdfium

        # A composite or nested form has no single trustworthy pixel scale.
        objects = iter(page.get_objects(filter=[pdfium.FPDF_PAGEOBJ_IMAGE,
                                                pdfium.FPDF_PAGEOBJ_FORM], max_depth=1))
        obj = next(objects, None)
        if obj is None or obj.type != pdfium.FPDF_PAGEOBJ_IMAGE or next(objects, None) is not None:
            return fallback
        matrix = obj.get_matrix()
        width, height = page.get_size()
        if abs(matrix.b) > .001 or abs(matrix.c) > .001 or page.get_rotation() % 180:
            return fallback
        if (abs(abs(matrix.a) - width) > 1 or abs(abs(matrix.d) - height) > 1
                or abs(min(matrix.e, matrix.e + matrix.a)) > 1
                or abs(min(matrix.f, matrix.f + matrix.d)) > 1):
            return fallback
        iw, ih = obj.get_size()
        scale = min(iw / max(width, abs(matrix.a)), ih / max(height, abs(matrix.d)),
                    _SAMPLE_EDGE / max(width, height))
        target = math.floor(width * scale)
        if target <= max(shape[1], fallback.shape[1] if fallback is not None else 0):
            return fallback
        bitmap = page.render(scale=math.nextafter(target / width, 0.), grayscale=True)
        try:
            pixels = bitmap.to_numpy()
            h, w = pixels.shape[:2]
            if (w > iw or h > ih or max(w, h) > _SAMPLE_EDGE
                    or abs(h * shape[1] / w - shape[0]) > 1):
                return fallback
            return pixels.reshape(h, w).copy()
        finally:
            bitmap.close()
    except Exception:
        # Unsupported metadata, rendering errors or memory pressure leave the first read usable.
        return fallback
