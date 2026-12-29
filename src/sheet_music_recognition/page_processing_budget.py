# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Hard time limit for native page decoding."""

DECODER_TIMEOUT_SECONDS = 600
MAX_RASTER_PIXELS = 20_000_000


def decoder_timeout_seconds(width, height):
    """Allow dense notation at any accepted raster size the full decoder budget."""
    if (type(width) is not int or type(height) is not int
            or width < 1 or height < 1 or width * height > MAX_RASTER_PIXELS):
        raise ValueError("Invalid decoder raster dimensions")
    return DECODER_TIMEOUT_SECONDS
