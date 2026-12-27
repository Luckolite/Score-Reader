# Copyright 2026 Luckolite
# SPDX-License-Identifier: Apache-2.0
"""One pinned CPU session shared by both print heads and retry workers."""

from hashlib import sha256
from pathlib import Path

import numpy as np


MODEL_SHA256 = "139e8aed756dcafecd5d8871ccaa5887e8a6247d2905803f6974b356ee5e7640"


class Backend:
    """One CPU session for all modes and workers of this reader."""

    model_sha256 = MODEL_SHA256

    def __init__(self, path):
        import onnxruntime as ort

        data = Path(path).read_bytes()
        if sha256(data).hexdigest() != self.model_sha256:
            raise ValueError("Unexpected print network")
        opts = ort.SessionOptions()
        # Parallel page workers must not retain a full page's largest convolution
        # workspace between calls. The two graph branches have different shapes.
        opts.enable_cpu_mem_arena = False
        opts.enable_mem_pattern = False
        opts.intra_op_num_threads = 3
        opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_EXTENDED
        self.session = ort.InferenceSession(
            data, opts, providers=["CPUExecutionProvider"]
        )
        self.defaults = {
            k: np.zeros(s, np.float32)
            for k, s in dict(
                tile=(1, 1, 320, 320), features=(1, 2, 1, 1), classes=(1, 6, 1, 1)
            ).items()
        }

    def segment(self, tiles):
        # Tiles are independent. Limit native workspace per process even when
        # the caller passes a batch, keeping the same session and label order.
        labels = np.empty((len(tiles), 320, 320), dtype=np.uint8)
        for index in range(len(tiles)):
            (logits,) = self.session.run(
                None, dict(self.defaults, tile=tiles[index:index + 1], shade=np.array(False))
            )
            labels[index] = logits[0].argmax(0)
            del logits
        return labels

    def shading(self, features, classes):
        (fields,) = self.session.run(
            None,
            dict(
                self.defaults, features=features, classes=classes, shade=np.array(True)
            ),
        )
        return fields[:, :1], fields[:, 1:2]
