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
        var exemplars = new ArrayList<Endpoint>();
        var unresolved = new ArrayList<Endpoint>();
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
            if (length < 16 || length >= 160 || 3 * votes < length) continue;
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
                            || span > .42f * g
                            || tip < staff.top - 1.6f * g || tip > staff.bottom + 1.6f * g) continue;
                    int cx = Math.round(x - dir * .55f * g), cy = Math.round(tip - dir * .10f * g);
                    int margin = Math.round(g * 2);
                    if (x < margin || x >= width - margin || start < margin || end + margin > height)
                        continue;
                    // A broad, soft endpoint just beyond the first ledger may
                    // enter the page-template check, never the direct oval path.
                    boolean ledger = tip < staff.top - 1.2f * g || tip > staff.bottom + 1.2f * g;
                    if (ledger ? (dir < 0 ? staff.top - tip : tip - staff.bottom) < 1.2f * g
                            : span > .36f * g) continue;
                    // Watch for beam pixels misclassified as a tiny opposing head.
                    // Neither weak shafts nor ambiguous ends may seed the template set.
                    boolean sparse = 2 * votes < length;
                    boolean opposed = occupied(labels, width, x, far, Math.round(1.35f * g), Math.round(.95f * g));
                    boolean strong = !ledger && !sparse && !opposed;
                    if (occupied(labels, width, cx, cy, Math.round(g), Math.round(.8f * g))) {
                        if (strong && exemplars.size() < 160
                                && labels[cy * width + cx] == OmrMeasurePostProcessor.NOTEHEAD
                                && fill(ink, width, cx, cy, dir * g, -.30f, .30f, -.22f, .22f) >= .82f)
                            addExemplar(labels, width, cx, cy, dir, g, exemplars);
                        continue;
                    }
                    if (strong && oval(ink, width, cx, cy, dir * g)) {
                        if (!near(result, cx, cy, g)) result.add(new Head(cx, cy, g));
                        continue;
                    }
                    if (unresolved.size() >= 48
                            || fill(ink, width, cx, cy, dir * g, -.30f, .30f, -.20f, .20f) < .72f
                            || ((opposed || sparse) && !beamAt(labels, ink, width, x, far, dir, g))) continue;
                    // A wide beam can obscure where a shaft starts. At its free
                    // end, check the outward shoulder as well as the shaft tip.
                    int headX = cx - Math.round(.12f * dir * g);
                    int headY = cy + Math.round(.20f * dir * g);
                    if (opposed && !sparse && !ledger && oval(ink, width, headX, headY, dir * g)) {
                        if (!near(result, headX, headY, g)) result.add(new Head(headX, headY, g));
                    } else unresolved.add(new Endpoint(cx, cy, dir, g));
                }
            }
        }
        if (!unresolved.isEmpty() && exemplars.size() >= 2)
            matchExemplars(ink, width, unresolved, exemplars, result);
        return result;
    }

    // A second chord member may sit halfway along a shaft, away from both endpoints.
    static void interior(byte[] labels, byte[] ink, int width, int height, int x, int y,
            float gap, List<Head> result) {
        if (ink == null || labels == null || width <= 0 || height <= 0
                || ink.length != (long) width * height || labels.length != ink.length
                || !(gap >= 8 && gap <= 26) || result.size() >= 256) return;
        int margin = Math.round(1.5f * gap);
        if (x < margin || x >= width - margin || y < margin || y >= height - margin
                || labels[y * width + x] != OmrMeasurePostProcessor.NOTEHEAD) return;
        for (int dir = -1; dir <= 1; dir += 2) {
            int sx = x + dir * Math.round(.56f * gap);
            int range = Math.round(.17f * gap);
            int votes = 0, blank = 0;
            for (int d = Math.round(.55f * gap); d < 5.6f * gap; d++) {
                int row = y - dir * d;
                if (row < 0 || row >= height) break;
                int pos = row * width + sx;
                boolean found = false;
                for (int k = pos - range; k <= pos + range; k++) {
                    if (labels[k] == OmrMeasurePostProcessor.STEM_OR_REST && (ink[k] & 255) < 200) {
                        found = true;
                        break;
                    }
                }
                if (found) {
                    votes++;
                    blank = 0;
                } else if (++blank > .8f * gap) break;
                if (d < 2.8f * gap || votes < .55f * d) continue;
                int step = Math.round(2 * d / gap) - 3;
                if (d != Math.round((step + 3) * .5f * gap)) continue;
                int cy = y - dir * Math.round(.5f * step * gap);
                if (cy < margin || cy >= height - margin
                        || (ink[cy * width + x] & 255) >= 145
                        || occupied(labels, width, x, cy, Math.round(.72f * gap), Math.round(.7f * gap)))
                    continue;
                int offset = Math.round(.18f * gap);
                for (int k = 0; k <= 2 * offset; k++) {
                    int dy = (k % 2 == 0) ? k / 2 : -(k + 1) / 2;
                    if (oval(ink, width, x, cy + dy, dir * gap)
                            && fill(ink, width, x, cy + dy, gap, -.36f, .36f, -.28f, .28f) >= .94f
                            && !flatRail(ink, width, x, cy + dy, gap)
                            && !near(result, x, cy, gap)) {
                        result.add(new Head(x, cy + dy, gap));
                        break;
                    }
                }
            }
        }
    }

    // A broad ledger can look tilted where it meets the shaft. Require the
    // centre to swell vertically beyond the rule before restoring a chord tone.
    private static boolean flatRail(byte[] ink, int width, int x, int y, float gap) {
        if (fill(ink, width, x, y, gap, -.85f, -.68f, -.15f, .15f) < .55f
                || fill(ink, width, x, y, gap, .68f, .85f, -.15f, .15f) < .55f) return false;
        return fill(ink, width, x, y, gap, -.25f, .25f, -.47f, .47f) < .65f;
    }

    private record Endpoint(int x, int y, int dir, float gap) {}

    private static void addExemplar(byte[] labels, int width, int x, int y, int dir, float gap,
            List<Endpoint> exemplars) {
        int span = Math.round(.85f * gap), rise = Math.round(.72f * gap);
        int count = 0, sx = 0, sy = 0;
        for (int dy = -rise; dy <= rise; dy++) {
            int row = (y + dy) * width + x;
            for (int dx = -span; dx <= span; dx++) {
                if (labels[row + dx] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                count++;
                sx += dx;
                sy += dy;
            }
        }
        if (count < gap * gap * .54f || count > gap * gap * 1.55f
                || Math.abs(sx) > gap * count * .29f || Math.abs(sy) > gap * count * .29f) return;
        int cx = x + Math.round((float) sx / count), cy = y + Math.round((float) sy / count);
        for (var prior : exemplars)
            if (Math.abs(cx - prior.x) < gap && Math.abs(cy - prior.y) < gap) return;
        exemplars.add(new Endpoint(cx, cy, dir, gap));
    }

    // Compare independent printed heads on this page in stem-relative coordinates.
    // Keep the bound on comparisons independent of page size and density.
    private static void matchExemplars(byte[] ink, int width, List<Endpoint> unresolved,
            List<Endpoint> exemplars, List<Head> result) {
        var atlas = new byte[exemplars.size()][];
        var patch = new byte[225];
        int budget = 30000;
        for (var point : unresolved) {
            if (near(result, point.x, point.y, point.gap)) continue;
            int best = 26 * patch.length;
            Head choice = null;
            int step = Math.max(1, Math.round(point.gap * .10f));
            for (int dy = -2 * step; dy <= 2 * step; dy += step) {
                for (int dx = -step; dx <= step; dx += step) {
                    int x = point.x + dx, y = point.y + dy;
                    readPatch(ink, width, x, y, point.dir * point.gap, patch);
                    int first = best, second = best;
                    for (int i = 0; i < exemplars.size(); i++) {
                        var other = exemplars.get(i);
                        if (Math.abs(other.gap - point.gap) > .12f * point.gap) continue;
                        if (--budget < 0) return;
                        if (atlas[i] == null) {
                            atlas[i] = new byte[patch.length];
                            readPatch(ink, width, other.x, other.y, other.dir * other.gap, atlas[i]);
                        }
                        int error = 0;
                        byte[] reference = atlas[i];
                        for (int j = 0; j < patch.length && error < second; j++)
                            error += Math.abs((patch[j] & 255) - (reference[j] & 255));
                        if (error >= second) continue;
                        if (error < first) {
                            second = first;
                            first = error;
                        } else second = error;
                    }
                    if (second < best) {
                        best = second;
                        choice = new Head(x, y, point.gap);
                    }
                }
            }
            if (choice != null) result.add(choice);
        }
    }

    private static void readPatch(byte[] ink, int width, int x, int y, float unit, byte[] output) {
        int index = 0;
        for (int dy = -7; dy <= 7; dy++) {
            int offset = (y + Math.round(dy * unit * .12f)) * width + x;
            for (int dx = -7; dx <= 7; dx++) output[index++] = ink[offset + Math.round(dx * unit * .12f)];
        }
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
            if (length < 3 * gap || length > 5.8f * gap || first < margin || last + margin >= height
                    || Math.abs(first - top) > 2 * gap || Math.abs(last - bottom) > 2 * gap)
                continue;
            int votes = 0;
            for (int y = first; y <= last; y++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST) votes++;
            if (3 * votes < length) continue;
            for (int dir = -1; dir <= 1; dir += 2) {
                int tip = dir < 0 ? first : last;
                int cx = Math.round(x - dir * .55f * gap), cy = Math.round(tip - dir * .10f * gap);
                boolean shortStem = length <= 5.2f * gap && Math.abs(first - top) <= gap
                        && Math.abs(last - bottom) <= gap && (dir > 0 ? bottom - tip : tip - top) >= gap * .18f;
                // A close accidental can touch the outer shoulder of the missing head.
                if (!occupied(labels, width, cx, cy, Math.round(shortStem ? gap : .7f * gap), Math.round(.8f * gap))
                        && !occupied(labels, width, x, dir < 0 ? last : first,
                                Math.round(1.35f * gap), Math.round(.95f * gap))
                        && (oval(ink, width, cx, cy, dir * gap)
                                || (!shortStem && oval(ink, width, cx, cy + Math.round(.2f * dir * gap), dir * gap)))
                        && onlyShaft(ink, width, x, top, bottom, gap)
                        && (shortStem || connectedBeam(labels, ink, width, x, dir < 0 ? last : first, dir, gap)))
                    return true;
            }
        }
        return false;
    }

    // At a full-height endpoint require a thick rail physically linking this shaft
    // to a second labelled stem. A slur above an unrelated rule is insufficient.
    private static boolean connectedBeam(byte[] labels, byte[] ink, int width,
            int x, int tip, int dir, float gap) {
        int height = ink.length / width;
        for (int side = -1; side <= 1; side += 2) {
            int y = tip + dir * Math.round(.24f * gap);
            int depth = Math.round(gap * .30f), length = 0;
            for (int offset = 1; offset <= 5 * gap; offset++) {
                int col = x + side * offset;
                if (col < 0 || col >= width) break;
                int shift = Math.round(gap * (length == 0 ? .50f : .10f));
                int best = -1;
                for (int delta = -shift; delta <= shift; delta++) {
                    int v = y + delta;
                    if (v < depth || v >= height - depth
                            || labels[v * width + col] != OmrMeasurePostProcessor.SYMBOL) continue;
                    int count = 0;
                    for (int a = v - depth; a <= v + depth; a++)
                        if ((ink[a * width + col] & 255) < 145) count++;
                    if (count >= .40f * gap && (best == -1 || Math.abs(delta) < Math.abs(best - y))) best = v;
                }
                if (best >= 0) {
                    y = best;
                    length++;
                }
                if ((ink[y * width + col] & 255) >= 175) break;
                if (offset < 1.4f * gap) continue;
                if (length < .7f * offset) break;
                int stem = 0;
                for (int dy = 1; dy < 2.4f * gap; dy++) {
                    int row = y + dir * dy;
                    if (row < 0 || row >= height) break;
                    int p = row * width + col;
                    if ((ink[p] & 255) >= 145) break;
                    if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) stem++;
                }
                if (stem >= gap * 1.3f) return true;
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

    // A beam can fragment into small spurious head labels. Confirm an
    // uninterrupted thick bar attached to the shaft, not merely a flag.
    private static boolean beamAt(byte[] labels, byte[] ink, int width, int x, int y, int dir, float g) {
        int dx = Math.round(g * 1.35f), dy = Math.round(g);
        int taps = 0;
        for (int row = y - dy; row <= y + dy; row++) {
            for (int p = row * width + x - dx; p <= row * width + x + dx; p++) {
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD
                        || labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY) {
                    if (++taps > .10f * g * g) return false;
                }
            }
        }
        int span = Math.round(g * 1.8f);
        for (int side = -1; side <= 1; side += 2) {
            if (x + side * span < 0 || x + side * span >= width) continue;
            for (int slope = -2; slope <= 2; slope++) {
                int good = 0;
                for (int offset = 0; offset <= span; offset++) {
                    if (good + span - offset + 1 <= .78f * span) break;
                    int row = y + dir * Math.round(.25f * g) + Math.round(offset * slope * .1f);
                    int cx = x + side * offset;
                    int symbols = 0, dark = 0;
                    int radius = Math.round(.29f * g);
                    for (int sy = row - radius; sy <= row + radius; sy++) {
                        int p = sy * width + cx;
                        if ((ink[p] & 255) < 155) dark++;
                        if (labels[p] == OmrMeasurePostProcessor.SYMBOL) symbols++;
                    }
                    if (dark > .32f * g && symbols > .24f * g) good++;
                }
                if (good > .78f * span) return true;
            }
        }
        return false;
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
