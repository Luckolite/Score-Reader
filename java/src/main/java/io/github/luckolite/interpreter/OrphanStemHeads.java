// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recover a filled oval at a printed stem endpoint when the segmentation missed the head. */
final class OrphanStemHeads {
    private OrphanStemHeads() {}

    record Head(int x, int y, float gap) {}

    static List<Head> find(byte[] labels, byte[] ink, int width, int height,
            List<OmrScoreInterpreter.Staff> staffs) {
        if (staffs.isEmpty() || labels == null || ink == null || width < 48 || height < 48
                || ink.length != (long) width * height || labels.length != ink.length)
            return List.of();
        var result = new ArrayList<Head>();
        long budget = 2L * ink.length;
        for (int p = width; p < labels.length; p++) {
            if (labels[p] != OmrMeasurePostProcessor.STEM_OR_REST
                    || (ink[p] & 255) >= 145
                    || labels[p - width] == OmrMeasurePostProcessor.STEM_OR_REST
                            && (ink[p - width] & 255) < 145) continue;
            int x = p % width, start = p / width, end = start;
            if (x < 12 || x >= width - 12) continue;
            while (start > 0 && end - start < 160 && (ink[(start - 1) * width + x] & 255) < 145) start--;
            if (start == 0 || start + 16 > height) continue;
            int votes = 0;
            while (end < height && end - start < 160 && (ink[end * width + x] & 255) < 145) {
                if (labels[end * width + x] == OmrMeasurePostProcessor.STEM_OR_REST) votes++;
                end++;
            }
            int length = end - start;
            budget -= length;
            if (budget < 0 || result.size() > 256) return List.of();
            if (length < 16 || length >= 160 || 2 * votes < length) continue;
            int span = 20, center = -1;
            // Sample several interior rows. Any one row may lie on a rule.
            for (int row = start + length / 3; row < start + 2 * length / 3;
                    row += Math.max(2, length / 9)) {
                int left = x, right = x;
                while (left > x - 9 && (ink[row * width + left - 1] & 255) < 145) left--;
                while (right < x + 9 && (ink[row * width + right + 1] & 255) < 145) right++;
                if (right - left + 1 < span) {
                    span = right - left + 1;
                    center = (left + right) / 2;
                }
            }
            if (center != x) continue;
            for (int dir = -1; dir <= 1; dir += 2) {
                int tip = dir < 0 ? start : end - 1;
                int far = dir < 0 ? end - 1 : start;
                for (var staff : staffs) {
                    float g = staff.gap;
                    if (!(g >= 8 && g <= 26) || length < 2 * g || length > 6 * g
                            || span > .36f * g
                            || tip < staff.top - 1.2f * g || tip > staff.bottom + 1.2f * g) continue;
                    int cx = Math.round(x - dir * .55f * g), cy = Math.round(tip - dir * .10f * g);
                    int margin = Math.round(g * 2);
                    if (x < margin || x >= width - margin || start < margin || end + margin > height)
                        continue;
                    // A sloped beam endpoint can look just like a tilted head. A labelled
                    // head at the opposite end of that shaft owns it, even across staves.
                    if (occupied(labels, width, x, far, Math.round(1.35f * g), Math.round(.95f * g))
                            || occupied(labels, width, cx, cy, Math.round(g), Math.round(.8f * g)))
                        continue;
                    if (oval(ink, width, cx, cy, dir * g)) {
                        var head = new Head(cx, cy, g);
                        if (!near(result, cx, cy, g)) result.add(head);
                    }
                }
            }
        }
        return result;
    }

    private static boolean near(List<Head> heads, int x, int y, float gap) {
        for (Head other : heads)
            if (Math.abs(other.x - x) < gap && Math.abs(other.y - y) < gap) return true;
        return false;
    }

    private static boolean occupied(byte[] labels, int width, int x, int y, int dx, int dy) {
        for (int row = y - dy; row <= y + dy; row++)
            for (int p = row * width + x - dx; p <= row * width + x + dx; p++)
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD
                        || labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY) return true;
        return false;
    }

    /** An isolated column missing from every peer may be the stem of an unlabelled oval.
     * Examine only the short corridor around that cut, never the full staff. */
    static boolean crossesStem(byte[] labels, byte[] ink, int width, int height,
            int cut, int top, int bottom, float gap) {
        if (labels == null || ink == null || labels.length != ink.length
                || ink.length != (long) width * height || !(gap >= 8 && gap <= 26)
                || top < 0 || bottom >= height || bottom <= top) return false;
        int middle = top + (bottom - top) / 2;
        int radius = Math.round(gap * .34f), margin = Math.round(2 * gap);
        for (int x = cut - radius; x <= cut + radius; x++) {
            if (x < margin || x >= width - margin || (ink[middle * width + x] & 255) >= 145)
                continue;
            int first = middle, last = middle;
            while (first > 0 && middle - first <= 4 * gap
                    && (ink[(first - 1) * width + x] & 255) < 145) first--;
            while (last + 1 < height && last - middle <= 4 * gap
                    && (ink[(last + 1) * width + x] & 255) < 145) last++;
            int length = last - first + 1;
            if (length < 3 * gap || length > 5.2f * gap || first < margin || last + margin >= height
                    || Math.abs(first - top) > gap || Math.abs(last - bottom) > gap)
                continue;
            int votes = 0;
            for (int y = first; y <= last; y++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST) votes++;
            if (2 * votes < length) continue;
            for (int dir = -1; dir <= 1; dir += 2) {
                int tip = dir < 0 ? first : last;
                int cx = Math.round(x - dir * .55f * gap), cy = Math.round(tip - dir * .10f * gap);
                if ((dir > 0 ? bottom - tip : tip - top) < gap * .18f) continue;
                if (!occupied(labels, width, cx, cy, Math.round(gap), Math.round(.8f * gap))
                        && !occupied(labels, width, x, dir < 0 ? last : first,
                                Math.round(1.35f * gap), Math.round(.95f * gap))
                        && oval(ink, width, cx, cy, dir * gap)
                        && onlyShaft(ink, width, x, top, bottom, gap)) return true;
            }
        }
        return false;
    }

    // A nearby independent rule retains the cut. Include pale ink, since
    // neighboring columns can vote for the same stem when its edge is gray.
    private static boolean onlyShaft(byte[] ink, int width, int x, int top, int bottom, float gap) {
        int scan = Math.round(.98f * gap), flank = Math.max(1, Math.round(.14f * gap));
        for (int col = x - scan; col <= x + scan; col++) {
            if (Math.abs(col - x) <= flank) continue;
            int count = 0;
            for (int row = top; row <= bottom; row++)
                if ((ink[row * width + col] & 255) < 205) count++;
            if (count >= (bottom - top + 1) * .70f) return false;
        }
        return true;
    }

    private static boolean oval(byte[] ink, int width, int x, int y, float unit) {
        if (fill(ink, width, x, y, unit, -.39f, .39f, -.22f, .22f) < .85f) return false;
        float top = fill(ink, width, x, y, unit, -.44f, .29f, -.86f, -.64f);
        float bottom = fill(ink, width, x, y, unit, -.44f, .29f, .64f, .86f);
        float left = fill(ink, width, x, y, unit, -1.06f, -.79f, -.39f, .39f);
        float right = fill(ink, width, x, y, unit, .82f, 1.05f, -.39f, .39f);
        if (top > .52f || bottom > .52f || left > .52f || right > .52f
                || top + bottom + left + right > 1f) return false;
        float diagonal = fill(ink, width, x, y, unit, -.49f, -.31f, .16f, .32f)
                + fill(ink, width, x, y, unit, .29f, .47f, -.32f, -.16f);
        float corners = fill(ink, width, x, y, unit, -.54f, -.36f, -.44f, -.28f)
                + fill(ink, width, x, y, unit, .30f, .48f, .32f, .48f);
        return diagonal >= 1.40f && diagonal - corners >= .24f;
    }

    private static float fill(byte[] ink, int width, int x, int y, float unit,
            float x0, float x1, float y0, float y1) {
        int a = x + Math.round(x0 * unit), b = x + Math.round(x1 * unit);
        int c = y + Math.round(y0 * unit), d = y + Math.round(y1 * unit);
        int count = 0;
        for (int row = Math.min(c, d); row <= Math.max(c, d); row++)
            for (int col = Math.min(a, b); col <= Math.max(a, b); col++)
                if ((ink[row * width + col] & 255) < 155) count++;
        return count / (float) ((Math.abs(a - b)+1) * (Math.abs(c - d)+1));
    }
}
