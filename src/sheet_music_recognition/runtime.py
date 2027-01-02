# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""Launch the Java decoder and re-export inference runtime helpers."""
import os
import shutil
import subprocess
from pathlib import Path

from .page_processing_budget import decoder_timeout_seconds
from ._inference_runtime import (
    inference_interpreter as inference_interpreter,
    release_inference_runtime as release_inference_runtime,
)

CORE_JAR = Path(__file__).with_name('score-reader-core.jar')


def java_executable():
    if os.environ.get('JAVA_HOME'):
        path = Path(os.environ['JAVA_HOME']) / 'bin' / ('java.exe' if os.name == 'nt' else 'java')
        if path.is_file():
            return str(path)
    path = shutil.which('java')
    if not path:
        raise RuntimeError('Install Java 17 or newer and put java on PATH or set JAVA_HOME')
    return path


def run_page_decoder(java, jar, pixels, arguments):
    """Use the same launch and raster budget for every one-shot decode."""
    timeout = decoder_timeout_seconds(pixels, 1)
    return subprocess.run([java, "-Xmx1g", "-jar", str(jar), *arguments],
                          capture_output=True, text=True, timeout=timeout)
