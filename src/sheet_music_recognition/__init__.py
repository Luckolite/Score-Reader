# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Offline OMR with lightweight access to the score record codecs."""

from typing import TYPE_CHECKING

if TYPE_CHECKING:
    from .audio import write_mp3
    from .musicxml import write_musicxml
    from .reader import Interpreter

__version__ = "0.4.0"
__all__ = ["Interpreter", "write_musicxml", "write_mp3"]


def __getattr__(name):
    if name == "Interpreter":
        from .reader import Interpreter
        value = Interpreter
    elif name == "write_musicxml":
        from .musicxml import write_musicxml
        value = write_musicxml
    elif name == "write_mp3":
        from .audio import write_mp3
        value = write_mp3
    else:
        raise AttributeError(f"module {__name__!r} has no attribute {name!r}")
    globals()[name] = value
    return value


def __dir__():
    return sorted(globals().keys() | set(__all__))
