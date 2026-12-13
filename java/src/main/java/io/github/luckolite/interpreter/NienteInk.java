// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** The small hollow circle printed at the closed tip of a niente hairpin. */
final class NienteInk {
    private NienteInk() {}

    static boolean inBand(byte[] gray, int width, int height, int x, int fromY, int toY,
            float gap, int direction) {
        if (gray == null || gray.length != (long) width * height || !(gap >= 6 && gap <= 48)
                || (direction != -1 && direction != 1))
            return false;
        int reach = (int) Math.ceil(gap * 1.15), rise = (int) Math.ceil(gap * .85);
        int left = x - reach, top = fromY - rise, w = 2 * reach + 1, h = toY + rise - top + 1;
        if (left < 0 || top < 0 || left + w > width || top + h > height || h <= 0) return false;

        boolean[] white = new boolean[w * h];
        for (int row = 0; row < h; row++) {
            for (int col = 0; col < w; col++)
                white[row * w + col] = (gray[(top + row) * width + left + col] & 255) >= 173;
        }
        int[] queue = new int[white.length];
        int holes = 0;
        for (int seed = 0; seed < white.length; seed++) {
            if (!white[seed]) continue;
            queue[0] = seed;
            white[seed] = false;
            int size = 1, minX = w, minY = h, maxX = -1, maxY = -1;
            for (int i = 0; i < size; i++) {
                int at = queue[i], col = at % w, row = at / w;
                minX = Math.min(minX, col);
                maxX = Math.max(maxX, col);
                minY = Math.min(minY, row);
                maxY = Math.max(maxY, row);
                if (col > 0) size = visit(white, queue, size, at - 1);
                if (col + 1 < w) size = visit(white, queue, size, at + 1);
                if (row > 0) size = visit(white, queue, size, at - w);
                if (row + 1 < h) size = visit(white, queue, size, at + w);
            }
            if (minX == 0 || maxX == w - 1 || minY == 0 || maxY == h - 1) continue;
            int span = maxX - minX + 1, depth = maxY - minY + 1, area = span * depth;
            if (span >= gap * .25 && span <= gap * .73
                    && depth >= gap * .25 && depth <= gap * .73
                    && span >= depth * .72 && span <= depth * 1.4
                    && size >= area * .60 && size <= area * .92
                    && Math.abs((minX + maxX) * .5 - reach) <= gap * .8) {
                float centerY = top + (minY + maxY) * .5f;
                if (centerY < fromY - gap * .34 || centerY > toY + gap * .34) continue;
                if (joinedApex(gray, width, height,
                        left + (direction < 0 ? minX : maxX), Math.round(centerY), gap, direction))
                    holes++;
            }
        }
        return holes == 1;
    }

    /** Follow the apex away from the hole so a nearby unrelated o cannot claim the wedge. */
    private static boolean joinedApex(byte[] ink, int width, int height,
            int edge, int y, float gap, int direction) {
        int reach = Math.round(gap * 1.6f), half = Math.max(1, Math.round(gap * .17f));
        if (edge - reach < 0 || edge + reach >= width || y - half < 0 || y + half >= height)
            return false;
        int columns = 0;
        for (int step = Math.max(2, Math.round(gap * .3f)); step <= reach; step++) {
            int x = edge + step * direction;
            for (int row = y - half; row <= y + half; row++) {
                if ((ink[row * width + x] & 255) < 173) {
                    columns++;
                    break;
                }
            }
        }
        return columns >= gap * .9;
    }

    private static int visit(boolean[] white, int[] queue, int size, int index) {
        if (white[index]) {
            white[index] = false;
            queue[size++] = index;
        }
        return size;
    }
}
