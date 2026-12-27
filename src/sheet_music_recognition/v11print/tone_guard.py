# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Keep paper estimates independent of ambiguous ink under uneven light."""

import cv2
import numpy as np
from .tone import route, stats


def ambiguous(src, prepared):
    if src != prepared or src.suffix.lower() not in (".png", ".jpg", ".jpeg"):
        return False
    a = cv2.imdecode(
        np.frombuffer(src.read_bytes(), dtype=np.uint8), cv2.IMREAD_GRAYSCALE
    )
    return (
        a is not None and min(a.shape) >= 128 and a.size <= 24000000 and route(stats(a))
    )
