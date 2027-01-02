# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Inference engine selection and lifecycle for the universal distribution."""


def release_inference_runtime(engine):
    """Drop a cached inference runtime and release its optional page arena."""
    try:
        runtime = engine.runtime
    except AttributeError:
        return
    del engine.runtime
    release = getattr(runtime, "_release_page_arena", None)
    if release is not None:
        release()


def is_litert(interpreter):
    """Recognize the graph runtime after version selection, including resident arenas."""
    return getattr(interpreter, "__module__", None) == "ai_edge_litert.interpreter"


def inference_interpreter(*, bundled):
    """Select an installed inference backend for the universal reader."""
    if bundled:
        from importlib.metadata import version
        try:
            if version("ai-edge-litert") == "2.3.0":
                from ai_edge_litert.interpreter import Interpreter
                return Interpreter
        except (ImportError, OSError):
            # LiteRT is optional. The base installation supplies TensorFlow.
            pass

    try:
        import tensorflow as tf
    except ImportError as error:
        raise RuntimeError("Recognition dependencies are missing. Run: pip install --upgrade score-reader") from error
    return tf.lite.Interpreter
