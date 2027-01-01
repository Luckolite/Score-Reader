# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Compatibility exports for established Score Reader callers."""
import sheet_music_recognition as _implementation

__version__ = _implementation.__version__
__all__ = ["Interpreter", "write_musicxml", "write_mp3"]


def __getattr__(name):
    if name in __all__:
        value = getattr(_implementation, name)
        globals()[name] = value
        return value
    raise AttributeError(f"module {__name__!r} has no attribute {name!r}")


def __dir__():
    return sorted(globals().keys() | set(__all__))
