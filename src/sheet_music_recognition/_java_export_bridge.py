# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""File-based Java subprocess transport for export-time score operations."""
import json
import struct
import subprocess
import tempfile
from pathlib import Path

from .runtime import java_executable


_INTERPRETER_JAR = Path(__file__).with_name('interpreter.jar')
_MAX_REQUEST_BYTES = 64 * 1024 * 1024


def pack_measure_beats(beats):
    """Encode the duration vector shared by the export bridges."""
    return struct.pack(f'>{len(beats)}d', *beats)


def run_json_bridge(data, java_class, *, request_name, output_name, temp_prefix,
                    request_label, engine_label, missing_jar_error=None):
    if missing_jar_error is not None and not _INTERPRETER_JAR.is_file():
        raise RuntimeError(missing_jar_error)
    if len(data) > _MAX_REQUEST_BYTES:
        raise ValueError(f'{request_label} request too large')

    with tempfile.TemporaryDirectory(prefix=temp_prefix) as directory:
        request = Path(directory) / request_name
        output = request.with_name(output_name)
        request.write_bytes(data)
        result = subprocess.run(
            [java_executable(), '-Xmx512m', '-cp', str(_INTERPRETER_JAR),
             f'io.github.luckolite.interpreter.{java_class}', str(request), str(output)],
            capture_output=True, text=True, encoding='utf-8', timeout=60,
        )
        if result.returncode:
            raise ValueError(f'{engine_label} engine rejected decoded input: {result.stderr.strip()}')
        return json.loads(output.read_text(encoding='utf-8'))
