// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Two enclosed white pockets straddle the printed line of a hollow ledger head. */
final class HollowLedgerCenter {
    private HollowLedgerCenter() {}

    static boolean straddles(byte[] gray, int width, int height, float x, float line, float gap) {
        return straddles(gray, width, height, x, line, gap, 185, 160, 45, .025f);
    }

    static boolean straddlesShadedStaffRule(byte[] gray, int width, int height, float x, float line, float gap) {
        return straddles(gray, width, height, x, line, gap, 170, 165, 42, .018f);
    }

    private static boolean straddles(
            byte[] gray, int width, int height, float x, float line, float gap,
            int minimumPaper, int maximumRim, int contrast, float minimumArea) {
        if (gray == null
                || width < 1
                || height < 1
                || gray.length != (long) width * height
                || gap < 8
                || !Float.isFinite(gap)
                || !Float.isFinite(x)
                || !Float.isFinite(line)) return false;
        int cx = Math.round(x),
                cy = Math.round(line),
                rx = Math.round(gap * .8f),
                ry = Math.round(gap * .72f);
        if (cx - rx < 0 || cx + rx >= width || cy - ry < 0 || cy + ry >= height) return false;
        int[] area = new int[2], rows = new int[2];
        long[] sumX = new long[2];
        for (int side = 0; side < 2; side++)
            for (int d = 2; d <= gap * .5f; d++) {
                int y = cy + (side == 0 ? -d : d), count = 0;
                for (int xx = cx - Math.round(gap * .38f);
                        xx <= cx + Math.round(gap * .38f);
                        xx++) {
                    int paper = gray[y * width + xx] & 255;
                    if (paper < minimumPaper) continue;
                    int left = 255, right = 255, above = 255, below = 255;
                    for (int a = cx - rx; a < xx; a++)
                        left = Math.min(left, gray[y * width + a] & 255);
                    for (int a = xx + 1; a <= cx + rx; a++)
                        right = Math.min(right, gray[y * width + a] & 255);
                    for (int b = cy - ry; b < y; b++)
                        above = Math.min(above, gray[b * width + xx] & 255);
                    for (int b = y + 1; b <= cy + ry; b++)
                        below = Math.min(below, gray[b * width + xx] & 255);
                    if (Math.max(Math.max(left, right), Math.max(above, below))
                            <= Math.min(maximumRim, paper - contrast)) {
                        count++;
                        sumX[side] += xx;
                    }
                }
                area[side] += count;
                if (count >= 2) rows[side]++;
            }
        return area[0] >= Math.max(4, Math.round(gap * gap * minimumArea))
                && area[1] >= Math.max(4, Math.round(gap * gap * minimumArea))
                && rows[0] >= 2
                && rows[1] >= 2
                && Math.abs(sumX[0] / (float) area[0] - sumX[1] / (float) area[1]) < gap * .55f;
    }

    // A dark ledger can bisect a sloping white counter into two gray pockets.
    // Each must be enclosed, and one must stand out strongly from the rim.
    static boolean slopedCounter(byte[] ink, int w, int h, float x, float y, float gap) {
        return slopedCounter(ink, w, h, x, y, gap, false);
    }

    // A shaded exposure may retain only local contrast at one rim.
    // Use this only beside a fully proved hollow head on the same shaft.
    static boolean slopedCounter(byte[] ink, int w, int h, float x, float y, float gap, boolean shaded) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 10 && gap <= 28)
                || !(x >= gap && y >= gap && x < w - gap && y < h - gap)) return false;
        int cx = Math.round(x), cy = Math.round(y), rx = Math.round(.83f * gap), ry = Math.round(.72f * gap);
        int edge = Math.round(.42f * gap);
        int strong = 0;
        for (int side = -1; side <= 1; side += 2) {
            int count = 0, rows = 0;
            for (int d = 2; d <= .5f * gap; d++) {
                int row = (cy - d * side) * w, before = count;
                for (int dx = 0; dx <= edge; dx++) {
                    int col = cx + side * dx;
                    int center = ink[row + col] & 255;
                    if (!shaded && center < 65) continue;
                    int left = 255, right = 255, top = 255, bottom = 255;
                    for (int k = cx - rx; k < col; k++) left = Math.min(left, ink[row + k] & 255);
                    for (int k = cx + rx; k > col; k--) right = Math.min(right, ink[row + k] & 255);
                    for (int k = cy - ry; k < cy - d * side; k++) top = Math.min(top, ink[k*w + col] & 255);
                    for (int k = cy + ry; k > cy - d * side; k--) bottom = Math.min(bottom, ink[k*w + col] & 255);
                    int contrast = center - Math.max(Math.max(left, right), Math.max(top, bottom));
                    if (contrast >= (shaded ? 12 : 18)) count++;
                    if (contrast >= 42) strong++;
                }
                if (count - before >= 2) rows++;
            }
            if (shaded ? count < Math.max(2, .012f * gap * gap) : rows < 2 || count < .016f * gap * gap)
                return false;
        }
        return strong >= (shaded ? Math.max(2, Math.round(.015f * gap * gap)) : .03f * gap * gap);
    }


    // The label may cover just the upper arc of an open whole touching a
    // staff. Its continuous counter crosses the expected ledger position.
    static boolean restsOnTopRule(byte[] ink, int w, int h, int x, int y, float top, float gap) {
        if (ink == null || (long)w * h != ink.length || !(gap >= 10 && gap <= 30)
                || !(top - y >= .65f * gap && top - y <= gap)
                || x < 2 * gap || x + 2 * gap >= w || y < gap || y + 2 * gap >= h) return false;
        int side = Math.round(.94f * gap);
        int paper = 0, black = 255;
        for (int j = y - side; j <= y + side; j++) {
            for (int i = x - side; i <= x + side; i++) {
                int value = ink[j*w + i] & 255;
                paper = Math.max(paper, value);
                black = Math.min(black, value);
            }
        }
        if (paper - black < 85) return false;
        int threshold = black + (paper - black) * 2 / 3;
        int left = x - side, right = x + side;
        for (int row = Math.round(top - gap); row <= y + Math.round(.36f * gap); row++) {
            int best = 0, start = 0;
            int edge = x - side;
            for (int i = x - side; i <= x + side; i++) {
                if ((ink[row*w+i] & 255) >= threshold) continue;
                if (i - edge > best && edge >= x - side + .12f * gap && i <= x + side - .12f * gap
                        && Math.abs((edge + i - 1) * .5f - x) < .32f * gap) {
                    best = i - edge;
                    start = edge;
                }
                edge = i + 1;
            }
            if (best < .16f * gap) return false;
            left = Math.max(left, start);
            right = Math.min(right, start + best - 1);
        }
        if (right - left < .07f * gap) return false;
        int reach = Math.round(1.4f * gap);
        for (int row = Math.round(top - .13f*gap); row <= top + .13f*gap; row++) {
            int dark = 0;
            for (int i = x - reach; i <= x + reach; i++)
                if ((ink[row*w+i] & 255) < threshold) dark++;
            if (dark >= .78f * (2*reach + 1)) return true;
        }
        return false;
    }
}
