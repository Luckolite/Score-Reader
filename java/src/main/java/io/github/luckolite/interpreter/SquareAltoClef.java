// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Resolve ensemble clefs from spines, paired lobes and matching tall glyphs. */
final class SquareAltoClef {
    private SquareAltoClef() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int count = staffs.size();
        if (count < 3 || score.measures().isEmpty() || gray == null || gray.length != (long) w * h) return score;
        var notes = score.notes();
        int[] uniform = new int[count];
        int[] assigned = new int[count];
        for (var note : notes) {
            int index = note.staffIndex();
            if (note.staffCount() != count || index < 0 || index >= count) return score;
            if (uniform[index] == 0) assigned[index] = note.clefBottomDiatonic();
            if (note.clefBottomDiatonic() != assigned[index]
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.octaveShift() != 0) uniform[index] = -1;
            else if (uniform[index] >= 0) uniform[index]++;
        }
        ArrayList<ScoreNoteEvent> changed = null;
        for (int i = 0; i < count; i++) {
            var staff = staffs.get(i);
            if (uniform[i] < 2 || staff.count() != count || staff.index() != i) continue;
            int clef = assigned[i];
            if (clef != ScoreNoteEvent.CLEF_UNKNOWN && clef != ScoreNoteEvent.CLEF_BASS
                    && clef != ScoreNoteEvent.CLEF_TREBLE) continue;
            float left = score.measures().get(0).left() * w;
            int result = ScoreNoteEvent.CLEF_UNKNOWN;
            if (i > 0 && i + 1 < count) {
                var above = staffs.get(i - 1);
                boolean compare = clef == ScoreNoteEvent.CLEF_UNKNOWN && uniform[i - 1] >= 2
                        && (assigned[i - 1] == ScoreNoteEvent.CLEF_TREBLE
                        || (i == 1 && assigned[i - 1] == ScoreNoteEvent.CLEF_UNKNOWN));
                result = historical(gray, w, h, left, staff.bottom() - 2 * staff.gap(), staff.gap(),
                        compare ? above : null);
                if (result == ScoreNoteEvent.CLEF_UNKNOWN) {
                    float mid = staff.bottom() - 2 * staff.gap();
                    float[] rules = localRules(gray, w, h, left, mid, staff.gap());
                    if (rules != null)
                        result = historical(gray, w, h, left, rules[0], rules[1], null);
                }
            }
            if (result == ScoreNoteEvent.CLEF_UNKNOWN && clef == ScoreNoteEvent.CLEF_UNKNOWN
                    && marked(gray, w, h, left, staff.bottom(), staff.gap())) result = ScoreNoteEvent.CLEF_ALTO;
            if (result == ScoreNoteEvent.CLEF_UNKNOWN || result == clef) continue;
            if (changed == null) changed = new ArrayList<>(notes);
            for (int j = 0; j < notes.size(); j++) {
                var n = notes.get(j);
                if (n.staffIndex() == i) changed.set(j, n.withClef(result));
            }
        }
        if (changed == null) return score;
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return score.withNotes(changed, owners).withClockContextSource(score.clockContextSource());
    }

    static boolean marked(byte[] gray, int w, int h, float left, float bottom, float gap) {
        float mid = bottom - 2 * gap;
        if (!(gap >= 10 && gap <= 40 && mid > 2.4f * gap && mid + 2.4f * gap < h)) return false;
        int start = Math.max(Math.round(.16f * gap), Math.round(left - 10 * gap));
        int end = Math.min(w - Math.round(2 * gap), Math.round(left - 1.7f * gap));
        int radius = Math.round(1.4f * gap);
        for (int x = start; x < end; x++) {
            int misses = 0;
            for (int y = Math.round(mid) - radius; y <= Math.round(mid) + radius; y++) {
                if ((gray[y * w + x] & 255) >= 130 && ++misses > radius / 10) break;
            }
            if (misses > radius / 10) continue;
            for (int y = Math.round(mid - .33f * gap); y <= Math.round(mid + .33f * gap); y++)
                if (spines(gray, w, x, y, gap) && bowls(gray, w, x, y, gap)) return true;
        }
        return false;
    }

    private static boolean spines(byte[] g, int w, int x, int y, float gap) {
        int dark = 0, narrow = 0, channel = 0;
        for (int i = -7; i <= 7; i++) {
            if (i % 4 == 0) continue;
            int p = Math.round(y + i * .25f * gap) * w + x;
            if ((g[p - Math.round(.1f * gap)] & 255) < 130) dark++;
            if ((g[p + Math.round(.1f * gap)] & 255) < 130) dark++;
            if ((g[p + Math.round(.34f * gap)] & 255) < 135) channel++;
            if ((g[p + Math.round(.58f * gap)] & 255) < 135) narrow++;
        }
        return dark >= 22 && channel <= 4 && narrow >= 9;
    }

    private static boolean bowls(byte[] g, int w, int x, int y, float gap) {
        for (int sign = -1; sign <= 1; sign += 2) {
            if (!band(g, w, x, y + sign * .4f * gap, gap, true)
                    || !band(g, w, x, y + sign * 1.2f * gap, gap, true)
                    || !band(g, w, x, y + sign * .75f * gap, gap, false)
                    || !band(g, w, x, y + sign * 1.6f * gap, gap, false)) return false;
        }
        return true;
    }

    private static boolean band(byte[] g, int w, int x, float y, float gap, boolean ink) {
        int n = 0;
        for (int i = 7; i <= 12; i++) {
            int value = g[Math.round(y) * w + x + Math.round(.1f * i * gap)] & 255;
            if (ink ? value < 145 : value > 155) n++;
        }
        return n >= 4;
    }

    // A shared opening rule anchors the clef even when a false header event moved
    // the estimated first beat. Ignore any later marks in the row.
    static int historical(byte[] g, int w, int h, float left, float mid, float gap,
            PlayingTechniqueDetector.Staff above) {
        if (!(gap >= 10 && gap <= 40 && mid > 3.7f * gap && mid + 3.7f * gap < h)) return ScoreNoteEvent.CLEF_UNKNOWN;
        int stop = Math.min(w - Math.round(4.3f * gap), Math.round(left - 2 * gap));
        int bar = -1;
        for (int x = stop; x >= Math.max(0, Math.round(left - 13 * gap)); x--) {
            int n = 0;
            for (int j = -14; j <= 14; j++) if ((g[Math.round(mid + j * .25f * gap) * w + x] & 255) < 145) n++;
            if (n >= 27) { bar = x; break; }
        }
        if (bar < 0) return ScoreNoteEvent.CLEF_UNKNOWN;
        int result = fromOpeningRule(g, w, h, bar, mid, gap, above, 140);
        if (result != ScoreNoteEvent.CLEF_UNKNOWN || bar != stop) return result;
        // The estimated playable edge can cut through a bracket. Follow the
        // adjoining full-height strokes to its inner edge, never a loose stem.
        int edge = bar, last = Math.min(w - Math.round(4.3f * gap), Math.round(left - .75f * gap));
        for (int x = bar + 1; x <= last && x - edge <= .32f * gap; x++) {
            int hits = 0;
            for (int j = -14; j <= 14; j++)
                if ((g[Math.round(mid + j * .25f * gap) * w + x] & 255) < 145) hits++;
            if (hits >= 27) edge = x;
        }
        return edge - bar >= .5f * gap ? fromOpeningRule(g, w, h, edge, mid, gap, above, 130) : result;
    }

    private static int fromOpeningRule(byte[] g, int w, int h, int bar, float mid, float gap,
            PlayingTechniqueDetector.Staff above, int core) {
        if (above != null && repeatedTreble(g, w, bar, mid, gap, above)) return ScoreNoteEvent.CLEF_TREBLE;
        float local = localMiddle(g, w, bar, mid, gap);
        if (local > 3.7f * gap && local + 3.7f * gap < h) mid = local;
        for (int shift = -2; shift <= 2; shift++) {
            int y = Math.round(mid + shift * .15f * gap);
            for (int x = bar + Math.round(.55f * gap); x <= bar + 1.55f * gap; x++) {
                int spine = 0, outside = 0;
                for (int j = -7; j <= 7; j++) {
                    if (j % 4 == 0) continue;
                    int p = Math.round(y + j * .25f * gap) * w + x;
                    if ((g[p] & 255) < core && (g[p - Math.round(.11f * gap)] & 255) < core
                            && (g[p + Math.round(.11f * gap)] & 255) < core) spine++;
                }
                if (spine < 10) continue;
                boolean ok = true;
                for (int sign = -1; sign <= 1; sign += 2) {
                    for (int j = -2; j <= 15; j++) {
                        int p = Math.round(y + sign * 2.36f * gap) * w + x + Math.round(j * .1f * gap);
                        if ((g[p] & 255) < core) outside++;
                    }
                    int tips = 0, throat = 0, hollow = 0;
                    for (int j = 4; j <= 17; j++) {
                        int u = x + Math.round(.1f * j * gap);
                        if ((g[Math.round(y + sign * 1.49f * gap) * w + u] & 255) < core + 10) tips++;
                        if ((g[Math.round(y + sign * .5f * gap) * w + u] & 255) < core + 10) throat++;
                        if ((g[Math.round(y + sign * .74f * gap) * w + u] & 255) > core + 20) hollow++;
                    }
                    if (tips < 3 || throat < 5 || hollow < 3) ok = false;
                }
                if (outside <= 2 && (ok || splitSpine(g, w, x, y, gap, 0))) return ScoreNoteEvent.CLEF_ALTO;
            }
        }
        return ScoreNoteEvent.CLEF_UNKNOWN;
    }

    // Compare the complete tall glyph, including its projecting upper loop and tail.
    private static boolean repeatedTreble(byte[] g, int w, int bar, float mid, float gap,
            PlayingTechniqueDetector.Staff above) {
        float other = above.bottom() - 2 * above.gap();
        if (!(Math.abs(above.gap() - gap) <= .08f * gap && other > 3.7f * gap + 1 && other < mid - 6 * gap))
            return false;
        // A small horizontal drift between rows or a shifted line estimate
        // should not disqualify an otherwise identical sign.
        int reach = Math.round(.25f * gap);
        if (bar < reach) return false;
        for (int dx = -reach; dx <= reach; dx++)
            for (int dy = -reach; dy <= reach; dy++)
                if (sameTreble(g, w, bar, mid, gap, other + dy, above.gap(), dx, 145)) return true;
        return false;
    }

    private static boolean sameTreble(byte[] g, int w, int bar, float mid, float gap,
            float other, float priorGap, int shift, int threshold) {
        int both = 0, either = 0, upper = 0, lower = 0, near = 0;
        for (int j = -31; j <= 33; j++) {
            if (Math.abs(j) <= 21 && Math.abs(j - 10 * Math.round(j / 10f)) <= 1) continue;
            int a = Math.round(mid + j * .1f * gap) * w + bar;
            int b = Math.round(other + j * .1f * priorGap) * w + bar + shift;
            for (int x = 5; x <= 29; x++) {
                int dx = Math.round(.1f * x * gap);
                boolean row = (g[a + dx] & 255) < threshold, prior = (g[b + dx] & 255) < threshold;
                if (row || prior) either++;
                if (row != prior) {
                    int p = (row ? b : a) + dx;
                    if ((g[p - 1] & 255) < threshold || (g[p + 1] & 255) < threshold
                            || (g[p - w] & 255) < threshold || (g[p + w] & 255) < threshold
                            || (g[p - w - 1] & 255) < threshold || (g[p - w + 1] & 255) < threshold
                            || (g[p + w - 1] & 255) < threshold || (g[p + w + 1] & 255) < threshold) near++;
                }
                if (row && prior) {
                    both++;
                    if (j <= -25) upper++;
                    if (j >= 26) lower++;
                }
            }
        }
        boolean match = lower >= 20 && both >= 230 && either < 1050
                && ((upper >= 20 && both * 4 >= either * 3)
                || (upper >= 12 && both * 5 >= either * 3 && (both + near) * 20 >= either * 17));
        // A gray fringe can enlarge the union of two otherwise identical loops.
        // Require both projections and close registration before testing darker ink.
        return match || threshold == 145 && upper >= 12 && lower >= 20 && both >= 230
                && (upper + lower) * 4 < both && both * 2 >= either && (both + near) * 20 >= either * 17
                && sameTreble(g, w, bar, mid, gap, other, priorGap, shift, 130);
    }

    // The page-wide staff fit can drift at the margin of a skewed scan.
    // Require ink across all five parallel rules before moving the clef frame.
    // A tilted staff can move almost a space between the clef and the first attack.
    // Refit only when all five narrow, equally spaced rules cross the header.
    static float[] localRules(byte[] g, int w, int h, float left, float mid, float gap) {
        if (!(gap >= 10 && gap <= 40 && mid > 3.7f*gap && mid + 3.7f*gap < h)) return null;
        int l = Math.round(left - 8*gap), r = Math.round(left - gap);
        if (l < 0 || r > w) return null;
        float[] rows = new float[5];
        int start = -1, count = 0;
        for (int y = Math.round(mid - 3.25f*gap); y <= Math.round(mid + 3.25f*gap); y++) {
            int hits = 0;
            for (int x = l; x < r; x++) if ((g[y*w+x] & 255) < 160) hits++;
            if (hits >= .78f*(r-l)) {
                if (start < 0) start = y;
            } else if (start >= 0) {
                if (count >= 5 || y-start > .38f*gap) return null;
                rows[count++] = (start+y-1)*.5f;
                start = -1;
            }
        }
        if (count != 5 || start >= 0 || Math.abs(rows[2]-mid) > .8f*gap) return null;
        float spacing = (rows[4]-rows[0])*.25f;
        if (Math.abs(spacing-gap) > .10f*gap) return null;
        for (int i=1; i<5; i++)
            if (Math.abs(rows[i]-rows[i-1]-spacing) > .1f*spacing) return null;
        return new float[]{rows[2], spacing};
    }

    private static float localMiddle(byte[] g, int w, int bar, float mid, float gap) {
        int span = Math.round(3.5f * gap), reach = Math.round(.75f * gap);
        int best = 0;
        float center = mid;
        for (int delta = -reach; delta <= reach; delta++) {
            int total = 0;
            for (int line = -2; line <= 2; line++) {
                int row = Math.round(mid + delta + line * gap) * w + bar;
                int hits = 0;
                for (int x = 1; x <= span; x++) if ((g[row + x] & 255) < 160) hits++;
                if (hits < .72f * span) {
                    total = 0;
                    break;
                }
                total += hits;
            }
            int score = total * 3 - Math.abs(delta);
            if (score > best) {
                best = score;
                center = mid + delta;
            }
        }
        return center;
    }

    // Engraved C clefs can have a very thin inner upright and lobes that
    // touch the staff rules. Measure the uprights independently of those
    // rules, then verify the lobes on opposite sides of the middle line.
    // Follow the two uprights through a sheared photograph. Both rasters must
    // show the same separated strokes, mirrored lobes and clear staff margins.
    static boolean slantedAlto(byte[] gray, byte[] source, int w, int h, float first, float bottom, float gap) {
        return slantedAlto(gray, source, w, h, first, bottom, gap, 14, 2);
    }

    // A single signature sign is adjacent to the clef, unlike a later accidental.
    static boolean besideAlto(byte[] gray, byte[] source, int w, int h, float x, float bottom, float gap) {
        return source != gray && slantedAlto(gray, source, w, h, x, bottom, gap, 4, 2.75f);
    }

    private static boolean slantedAlto(byte[] gray, byte[] source, int w, int h, float first,
            float bottom, float gap, float far, float near) {
        if (gray == null || source == null || gray.length != (long) w * h || source.length != gray.length
                || !(gap >= 10 && gap <= 40 && first > 2 * gap && first < w)) return false;
        float mid = bottom - 2 * gap;
        int start = Math.max(Math.round(.7f * gap), Math.round(first - far * gap));
        int end = Math.min(Math.round(first - near * gap), w - Math.round(3 * gap));
        for (int phase = -3; phase <= 3; phase++) {
            int y = Math.round(mid + phase * .1f * gap);
            if (y < 2.5f * gap || y + 2.5f * gap >= h) continue;
            for (int x = start; x < end; x++) {
                if ((gray[(y - Math.round(.5f * gap)) * w + x] & 255) >= 150) continue;
                for (int tilt = -2; tilt <= 2; tilt++) {
                    float slope = tilt * .035f;
                    if (splitBody(gray, w, x, y, gap, slope)
                            && (source == gray || splitBody(source, w, x, y, gap, slope))) return true;
                }
            }
        }
        return false;
    }

    private static boolean splitBody(byte[] g, int w, int x, int y, float gap, float slope) {
        int radius = Math.round(.11f * gap);
        int misses = 0;
        for (int i = -7; i <= 7; i += 2) {
            int dy = Math.round(i * .25f * gap);
            int p = (y + dy) * w + x + Math.round(slope * dy);
            if (((g[p - radius] & 255) >= 150 || (g[p + radius] & 255) >= 150
                    || (g[p] & 255) >= 150) && ++misses > 1) return false;
        }
        for (int sign = -1; sign <= 1; sign += 2) {
            int dy = Math.round(sign * 2.36f * gap);
            if ((g[(y + dy) * w + x + Math.round(slope * dy)] & 255) < 150) return false;
        }
        return splitSpine(g, w, x, y, gap, slope);
    }

    private static boolean splitSpine(byte[] gray, int w, int x, int y, float gap, float slope) {
        int channel = 12, second = 0;
        for (int offset = Math.round(.23f * gap); offset <= .84f * gap; offset++) {
            int ink = 0;
            for (int j = -7; j <= 7; j++) {
                if (j % 4 == 0) continue;
                if ((gray[Math.round(y + j * .25f * gap) * w + x + offset + Math.round(slope * j * .25f * gap)] & 255) < 150) ink++;
            }
            if (ink <= 4) channel = Math.min(channel, ink);
            if (channel <= 4 && offset >= .36f * gap && ink >= 9) {
                second = offset;
                break;
            }
        }
        if (second == 0) return false;
        int both = 0, either = 0;
        for (int j = 3; j <= 18; j++) {
            if (j >= 9 && j <= 11) continue;
            int dy = Math.round(j * .1f * gap);
            for (int k = 0; k <= 14; k++) {
                int u = x + second + Math.round((.18f + k * .1f) * gap);
                boolean upper = (gray[(y - dy) * w + u - Math.round(slope * dy)] & 255) < 145;
                boolean lower = (gray[(y + dy) * w + u + Math.round(slope * dy)] & 255) < 145;
                if (upper || lower) either++;
                if (upper && lower) both++;
            }
        }
        if (both < 25 || either > 162 || both * 2 < either) return false;
        for (int sign = -1; sign <= 1; sign += 2) {
            int outer = 0;
            for (int j = 3; j <= 16; j++) {
                int row = Math.round(y + sign * j * .1f * gap) * w;
                if (j >= 9 && j <= 11) continue;
                for (int k = 8; k <= 15; k++)
                    if ((gray[row + x + Math.round(slope * sign * j * .1f * gap) + second + Math.round(.1f * k * gap)] & 255) < 145) outer++;
            }
            if (outer < 8) return false;
        }
        return true;
    }

    // A bracket can move the estimated starting edge inside a split alto clef.
    // Only extend the key window for a confirmed C clef and a separate F sharp.
    static boolean openingSharp(byte[] ink, int w, int h, float edge, float bottom,
            float gap, float sharp, float firstHead) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 10 && gap <= 40)
                || !(sharp > edge + 3 * gap && sharp <= edge + 4.5f * gap
                    && firstHead - sharp >= 2 * gap && sharp > gap && sharp < w - gap
                    && bottom > 5 * gap && bottom < h - 2 * gap)
                || historical(ink, w, h, edge, bottom - 2 * gap, gap, null) != ScoreNoteEvent.CLEF_ALTO)
            return false;
        int x = Math.round(sharp), y = Math.round(bottom - 3.5f * gap);
        int wing = Math.round(.29f * gap);
        int spines = 0, open = 0, upper = 0, lower = 0;
        int margin = Math.round(.95f * gap), arm = Math.round(.5f * gap);
        boolean upperArm = false, lowerArm = false;
        for (int j = -Math.round(1.2f * gap); j <= 1.2f * gap; j++) {
            int at = (y + j) * w + x;
            if ((ink[at - wing] & 255) >= 165 || (ink[at + wing] & 255) >= 165) continue;
            spines++;
            if ((ink[at] & 255) > 170) open++;
            if ((ink[at] & 255) < 140 && Math.abs(j) >= .2f * gap && Math.abs(j) < .85f * gap) {
                if (j < 0) upper++; else lower++;
                // Lines pass through the whole window. A crossbar ends beside the glyph.
                if ((ink[at - margin] & 255) > 165 && (ink[at + margin] & 255) > 165
                        && (ink[at - arm] & 255) < 140) {
                    if (j < 0) upperArm = true;
                    else lowerArm = true;
                }
            }
        }
        return upperArm && lowerArm && spines >= 2 * gap && open >= .55f * gap && upper >= .25f * gap && lower >= .25f * gap;
    }

    // Resolve each system before applying a carried clef. The opening rule
    // anchors the search and both images must agree on which line hosts C.
    static int innerOpening(byte[] gray, byte[] original, int w, int h, float left, float bottom, float gap) {
        if (gray == null || original == null || original == gray || gray.length != (long) w * h
                || original.length != gray.length || !(left > 2 * gap && left < w)) return ScoreNoteEvent.CLEF_UNKNOWN;
        int sign = opening(gray, w, h, left, bottom, gap);
        return sign != ScoreNoteEvent.CLEF_UNKNOWN && sign == opening(original, w, h, left, bottom, gap)
                ? sign : ScoreNoteEvent.CLEF_UNKNOWN;
    }

    private static int opening(byte[] ink, int w, int h, float left, float bottom, float gap) {
        boolean alto = historical(ink, w, h, left, bottom - 2 * gap, gap, null) == ScoreNoteEvent.CLEF_ALTO;
        boolean tenor = historical(ink, w, h, left, bottom - 3 * gap, gap, null) == ScoreNoteEvent.CLEF_ALTO;
        if (alto == tenor) return ScoreNoteEvent.CLEF_UNKNOWN;
        return alto ? ScoreNoteEvent.CLEF_ALTO : ScoreNoteEvent.CLEF_TENOR;
    }
}
