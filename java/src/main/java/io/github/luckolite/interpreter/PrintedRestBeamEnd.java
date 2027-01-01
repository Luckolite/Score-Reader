// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Distinguish a printed rest at the open end of a beam from a flag or dot. */
final class PrintedRestBeamEnd {
    private final byte[] gray, source;
    private final int width, height;
    private final float gap;

    PrintedRestBeamEnd(byte[] gray, byte[] source, int width, int height, float gap) {
        this.gray = gray;
        this.source = source;
        this.width = width;
        this.height = height;
        this.gap = gap;
    }

    boolean hook(float x, float cy, boolean joined) {
        float cx = x - .25f * gap, y = cy - .5f * gap;
        if (!dark(cx, y) || !dark(cx - .12f * gap, y) || !dark(cx + .12f * gap, y)
                || !dark(cx, y - .12f * gap) || !dark(cx, y + .12f * gap)
                || !joined && dark(cx - .5f * gap, y)
                || dark(cx, y - gap) || dark(x, y - gap)
                || dark(cx, cy + .45f * gap)) return false;
        int hits = 0;
        for (int i = -3; i <= 7; i++) {
            if (Math.abs(i) < 2) continue;
            float row = cy + .1f * gap * i, shaft = x + (.25f - .032f * i) * gap;
            if ((dark(shaft, row) || dark(shaft + 1, row) || dark(shaft - 1, row))
                    && !dark(shaft + .3f * gap, row) && !dark(shaft - .3f * gap, row)) hits++;
        }
        return hits >= 6;
    }

    boolean beamEnd(float x, float mid, float headX, int stemDirection, boolean pair) {
        int direction = headX > x ? 1 : -1;
        float stem = headX + .5f * gap * stemDirection;
        if (Math.abs(x - stem) > 10 * gap) return false;
        for (int y = Math.round(mid - 3 * gap); y < mid + 3 * gap; y++) {
            if (!pair && (mid - y) * stemDirection < .25f * gap) continue;
            int hits = 0;
            for (int i = 2; i <= 8; i++) {
                float col = x + direction * i * .1f * gap;
                if (rail(col, y) && (!pair || rail(col, y + .76f * gap))) hits++;
            }
            if (hits < 6 || rail(x - direction * .4f * gap, y)) continue;
            if (pair) return true;
            // A single-beam endpoint needs continuous ink back to its owner's stem.
            int checked = 0;
            for (int i = 1; i < 10; i++)
                if (rail(x + .1f * i * (stem - x), y)) checked++;
            if (checked == 9) return true;
        }
        return false;
    }

    boolean dark(float x, float y) {
        int col = Math.round(x), row = Math.round(y);
        if (row < 0 || row >= height || col < 0 || col >= width) return false;
        int i = row * width + col;
        return (gray[i] & 255) < 155 && (source[i] & 255) < 175;
    }

    boolean rail(float x, float y) {
        return dark(x, y - .13f*gap) && dark(x, y + .13f*gap);
    }
}
