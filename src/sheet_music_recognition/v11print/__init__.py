# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Optional offline printed raster recognition. The default Interpreter stays available."""

from .onnx_backend import Backend
from .reader11 import Reader11, emit

__all__ = ["Reader11", "emit", "Backend"]
