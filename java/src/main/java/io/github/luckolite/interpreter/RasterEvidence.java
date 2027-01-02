// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;

final class RasterEvidence {
    private RasterEvidence() {}

    static boolean sameRaster(byte[] gray, byte[] raw) {
        return gray != null && raw != null && gray.length == raw.length;
    }

    static int grayInk(byte[] gray, int width, int left, int right, int top, int bottom, int cutoff) {
        int count = 0;
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++)
                if ((gray[y * width + x] & 255) < cutoff) count++;
        return count;
    }

    static int countVertical(byte[] labels, int width, int x, int top, int bottom) {
        int first = Math.max(0, x - 1), last = Math.min(width - 1, x + 1);
        if (first > last) return 0;
        int span = last - first;
        int count = 0;
        for (int y = top, at = top * width + first; y <= bottom; y++, at += width) {
            if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                    || (span >= 1 && labels[at + 1] == OmrMeasurePostProcessor.STEM_OR_REST)
                    || (span == 2 && labels[at + 2] == OmrMeasurePostProcessor.STEM_OR_REST)) count++;
        }
        return count;
    }
}
