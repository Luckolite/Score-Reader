// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.CLEF_OR_KEY;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.NOTEHEAD;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.STEM_OR_REST;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.countLabel;

import java.util.ArrayList;
import java.util.List;

/** Trims the playable extent when a double bar owns an adjacent cancellation preview. */
final class CourtesyCancellationClosing {
    private CourtesyCancellationClosing() {}

    static int find(byte[] labels, byte[] normalized, byte[] source, int width, int height,
            List<Integer> bounds, float bottom, float gap) {
        if (source == null || normalized == null || source == normalized || bounds.size() < 3
                || gap < 9 || gap > 25) return -1;
        int end = bounds.get(bounds.size() - 1);
        int previous = bounds.get(bounds.size() - 2);
        int from = Math.max(previous + Math.round(gap * 3), end - Math.round(gap * 5));
        int to = end - Math.round(gap * 1.8f);
        if (from <= 2 * gap || end >= width - 1 || from >= to) return -1;
        // Avoid fitting new geometry until there is a semantic signature seed near the edge.
        if (countLabel(labels, width, height, CLEF_OR_KEY, from, end,
                Math.round(bottom - gap * 5), Math.round(bottom + gap)) < gap * .55f) return -1;
        var frame = fitStaff(normalized, source, width, height, from - Math.round(gap * 1.3f), bottom, gap);
        if (frame == null) return -1;
        gap = frame[1];
        int top = Math.round(frame[0] - 4 * gap);
        if (top < gap * 3 || frame[0] >= height - gap * 3) return -1;
        var closing = closedDoubleRule(normalized, source, width, from, to, top, gap);
        if (closing == null) return -1;
        var sign = cancellation(normalized, source, width, closing.center(), end, top, gap);
        if (sign == null) return -1;
        // Ink belonging to the two ruled shafts or the literal cancellation is not timed ink.
        int key = 0;
        for (int y = top - Math.round(gap); y <= top + Math.round(gap * 5.25f); y++) {
            for (int x = closing.center() + 2; x <= end; x++) {
                byte label = labels[y * width + x];
                boolean glyphOwned = sign.contains(x, y);
                boolean ruleOwned = x <= closing.right() + Math.round(gap * .15f)
                        && y >= top && y <= frame[0] + 1;
                if (glyphOwned && label == CLEF_OR_KEY) key++;
                if (!glyphOwned && !ruleOwned && (label == NOTEHEAD || label == STEM_OR_REST)) return -1;
            }
        }
        return key >= gap * .55f ? closing.center() : -1;
    }

    private static float[] fitStaff(byte[] normalized, byte[] source,
            int width, int height, int anchor, float bottom, float gap) {
        for (float phase : new float[]{0, -.4f, .4f, -.7f, .7f}) {
            var raw = PrintedDirectionStaff.printedRules(source, width, height, anchor, bottom + gap * phase, gap);
            var fixed = PrintedDirectionStaff.printedRules(normalized, width, height, anchor, bottom + gap * phase, gap);
            if (raw != null && fixed != null && Math.abs(raw[0] - fixed[0]) <= gap * .2f
                    && Math.abs(raw[1] - fixed[1]) <= gap * .06f) return raw;
        }
        return null;
    }

    private record ClosingRule(int center, int right) {}

    private static ClosingRule closedDoubleRule(byte[] normalized, byte[] source, int width,
            int from, int to, int top, float gap) {
        var borders = new ArrayList<Integer>();
        int limit = Math.round(gap * .4f);
        for (int left = from; left <= to; left++) {
            for (int right = left + Math.round(gap * .42f); right <= left + Math.round(gap * .95f); right++) {
                if (right + limit + 7 >= width) break;
                for (int drift = -limit; drift <= limit; drift++) {
                    if (pairedRule(normalized, width, left, right, drift, top, gap)
                            && pairedRule(source, width, left, right, drift, top, gap)) {
                        borders.add(right + Math.round(drift * .5f));
                        break;
                    }
                }
            }
        }
        if (borders.isEmpty()) return null;
        borders.sort(Integer::compareTo);
        int first = borders.get(0), last = borders.get(borders.size() - 1);
        return last - first <= gap * .65f ? new ClosingRule(borders.get(borders.size() / 2), last) : null;
    }

    private record Cancellation(int left, int right, int top, int bottom) {
        boolean contains(int x, int y) {
            return x >= left && x <= right && y >= top && y <= bottom;
        }
    }

    private static Cancellation cancellation(byte[] normalized, byte[] source, int width,
            int edge, int end, int top, float gap) {
        int glyphLeft = Integer.MAX_VALUE, glyphRight = -1;
        int glyphTop = Integer.MAX_VALUE, glyphBottom = -1;
        for (int a = edge + Math.round(gap * .73f); a < end - Math.round(gap * 1.2f); a++) {
            int last = Math.min(width - 6, Math.min(end - 2, a + Math.round(gap * .87f)));
            for (int b = a + Math.round(gap * .46f); b <= last; b++) {
                for (int y = Math.round(top + gap * .7f); y <= Math.round(top + gap * 3.2f); y++) {
                    if (!staggered(normalized, width, a, b, y, gap) || !staggered(source, width, a, b, y, gap))
                        continue;
                    glyphLeft = Math.min(glyphLeft, a - 4);
                    glyphRight = Math.max(glyphRight, b + 4);
                    glyphTop = Math.min(glyphTop, y - Math.round(gap * 1.55f));
                    glyphBottom = Math.max(glyphBottom, y + Math.round(gap * 1.55f));
                }
            }
        }
        return glyphRight >= 0 && glyphRight - glyphLeft <= gap * 1.8f && glyphBottom - glyphTop <= gap * 3.65f
                ? new Cancellation(glyphLeft, glyphRight, glyphTop, glyphBottom) : null;
    }

    private static boolean pairedRule(byte[] ink, int width, int first, int last,
            int drift, int top, float gap) {
        int distinct = 0, rows = 0, spaces = 0;
        for (int space = 0; space < 4; space++) {
            int matches = 0, tested = 0;
            int from = Math.round(top + (space + .26f) * gap);
            int to = Math.round(top + (space + .74f) * gap);
            for (int y = from; y <= to; y++) {
                int shift = Math.round((y - top) * drift / (4 * gap));
                int left = first + shift, right = last + shift, row = y * width;
                int leftInk = lowest(ink, row, left), rightInk = lowest(ink, row, right);
                int middle = ((ink[row + (left + right) / 2] & 255)
                        + (ink[row + (left + right + 1) / 2] & 255)) / 2;
                int leftPaper = ink[row + left - 6] & 255;
                int rightPaper = ink[row + right + 7] & 255;
                if (middle >= Math.max(leftInk, rightInk) + 19
                        && leftPaper >= leftInk + 30 && rightPaper >= rightInk + 30) matches++;
                tested++;
            }
            if (matches >= tested * .60f) spaces++;
            distinct += matches;
            rows += tested;
        }
        return spaces >= 3 && distinct >= rows * .62f;
    }

    private static int lowest(byte[] ink, int row, int x) {
        return Math.min(ink[row + x] & 255, Math.min(ink[row + x - 1] & 255, ink[row + x + 1] & 255));
    }

    private static boolean staggered(byte[] ink, int width, int left, int right, int y, float gap) {
        // A cancellation has exposed tails on opposite sides of its two crossbars.
        int at = y * width, above = 0, below = 0, clear = 0;
        for (int i = Math.round(gap * 1.18f); i <= Math.round(gap * 1.5f); i++) {
            int up = (y - i) * width, down = (y + i) * width;
            int leftInk = lowest(ink, up, left), rightInk = lowest(ink, down, right);
            int leftPaper = ink[down + left - 3] & 255;
            int rightPaper = ink[up + right + 3] & 255;
            if ((ink[up + right] & 255) >= leftInk + 35 && rightPaper >= leftInk + 35) above++;
            if ((ink[down + left] & 255) >= rightInk + 35 && leftPaper >= rightInk + 35) below++;
        }
        if (above < 3 || below < 3) return false;
        int middle = (left + right) / 2;
        for (int i = -Math.round(gap * .34f); i <= Math.round(gap * .34f); i++) {
            int row = at + i * width;
            int core = ink[row + middle] & 255;
            if (core >= Math.max(lowest(ink, row, left), lowest(ink, row, right)) + 35) clear++;
        }
        if (clear < 2) return false;
        for (int sign : new int[]{-1, 1}) {
            int bars = 0;
            for (int i = Math.round(.46f * gap); i <= Math.round(.85f * gap); i++) {
                int row = at + sign * i * width, body = ink[row + middle] & 255;
                int leftPaper = ink[row + left - 5] & 255, rightPaper = ink[row + right + 5] & 255;
                if (leftPaper >= body + 25 && rightPaper >= body + 25
                        && body <= Math.max(lowest(ink, row, left), lowest(ink, row, right)) + 18) bars++;
            }
            if (bars < 3) return false;
        }
        return true;
    }
}
