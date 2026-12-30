// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Checks vertical raster evidence for straight shafts across a printed rest crop. */
final class RestShaftEvidence {
    private RestShaftEvidence() {}

    // A lowered search window can cut a capital into a hook-sized fragment.
    // Require a heavy upright shank continuing into a broad foot below it.
    static boolean uprightLetter(byte[] ink, int w, int h, int left, int right,
            int top, int bottom, float gap) {
        if (ink == null || ink.length != (long) w * h || !(gap >= 9 && gap <= 32)
                || left < 0 || right >= w || top < 0 || bottom >= h
                || right - left + 1 < gap * .7f || right - left + 1 > gap * 1.65f
                || bottom - top + 1 < Math.round(gap * 1.45f) || bottom - top + 1 > gap * 1.95f) return false;
        int start = top + Math.round(.36f * gap), end = bottom - Math.round(.05f * gap);
        int thick = Math.max(3, Math.round(.2f * gap)), run = 0;
        for (int x = left; x <= right; x++) {
            int y = start;
            while (y <= end && (ink[y * w + x] & 255) < 145) y++;
            run = y > end ? run + 1 : 0;
            if (run < thick) continue;
            int base = x - thick / 2;
            int span = Math.round(gap * .8f);
            for (y = bottom - Math.round(.2f * gap); y <= bottom + Math.round(.36f * gap) && y < h; y++) {
                int reach = Math.round(gap * .28f);
                int low = Math.max(0, base - reach);
                int high = Math.min(w - 1, base + reach);
                for (int col = low; col <= high; col++) {
                    if ((ink[y * w + col] & 255) >= 145) continue;
                    int a = col, b = col;
                    while (a > 0 && col - a < span && (ink[y * w + a - 1] & 255) < 145) a--;
                    while (b + 1 < w && b - col < span && (ink[y * w + b + 1] & 255) < 145) b++;
                    if (b - a + 1 >= span) return true;
                    col = b;
                }
            }
        }
        return false;
    }


    // A disconnected stem above two small, level letters can mimic a raised eighth.
    static boolean textBelowStem(byte[] ink, int w, int h, int left, int right,
            int top, int bottom, float gap) {
        if (ink == null || ink.length != (long) w * h || gap < 8 || gap > 40 || right - left < .65f * gap || right - left > 1.25f * gap
                || bottom - top < 1.55f * gap || bottom - top > 2.15f * gap
                || left < 1.5f * gap || right >= w || top < .25f * gap || bottom >= h) return false;
        int stem = 0;
        for (int x = left - 1; x <= left + .3f * gap; x++) {
            int y = top - Math.round(.25f * gap);
            while (y <= top + .2f * gap && (ink[y * w + x] & 255) < 150) y++;
            if (y > top + .2f * gap) stem++;
        }
        if (stem == 0 || stem > .32f * gap) return false;
        int blank = 0, aligned = 0;
        int start = left - Math.round(1.25f * gap);
        for (int y = top + Math.round(.25f * gap); y <= bottom; y++) {
            int a = 0, b = 0, bridge = 0;
            for (int x = start; x <= right; x++) {
                if ((ink[y * w + x] & 255) >= 150) continue;
                if (x < left - 1) a++;
                else if (x > left) b++;
                else bridge++;
            }
            if (y < bottom - gap) {
                if (a + b + bridge == 0) blank++;
            } else if (bridge != 0) return false;
            else if (a >= .25f * gap && b >= .25f * gap) aligned++;
        }
        return blank >= .2f * gap && aligned >= .83f * gap;
    }

    // A quarter-note shaft crossing three rules has no rest body between the rules.
    private static boolean bareQuarter(byte[] ink, int w, int h, int x, int y, float g, int headY, float top) {
        if (y - headY < 1.95f * g || y - headY > 2.35f * g || x < g || x + g >= w
                || headY < 0 || y + 1.5f * g >= h) return false;
        int side = Math.round(.30f * g);
        int span = Math.round(.55f * g);
        for (int shaft = x - Math.round(.42f * g); shaft <= x - .12f * g; shaft++) {
            int rows = 0, solid = 0;
            boolean wide = false;
            for (int row = headY + Math.round(.65f * g); row < headY + 3.35f * g; row++) {
                float phase = (row - top) / g;
                if (Math.abs(phase - Math.round(phase)) < .26f) continue;
                if (wide) break;
                rows++;
                int base = row * w;
                if ((ink[base + shaft] & 255) < 155) solid++;
                for (int col = x - span; col <= x + span; col++) {
                    if (Math.abs(col - shaft) >= side && (ink[base + col] & 255) < 155) wide = true;
                }
            }
            if (!wide && rows >= g && solid >= .90f * rows) return true;
        }
        return false;
    }

    // In a rectified system, a divider continues above the lower staff. Check the
    // full printed frame, as displaced rest placements can hide that continuation.
    static boolean dividerQuarter(byte[] ink, int w, int h, int left, int right,
            float center, float gap, float edge) {
        if (edge < left || edge > right || right - left > 1.45f * gap
                || left < 0 || right >= w || gap < 8 || gap > 40) return false;
        int first = Math.round(center - 3.5f * gap), last = Math.round(center + 1.9f * gap);
        if (first < 0 || last >= h) return false;
        for (int x = Math.max(left, Math.round(edge - .4f * gap));
                x <= Math.min(right, edge + .4f * gap); x++) {
            if (!staffSpanningShaft(ink, w, h, x, x, first, last)) continue;
            int clear = 0;
            for (int y = Math.round(center - 2 * gap); y <= last; y++) {
                float offset = (y - center) / gap;
                if (Math.abs(offset - Math.round(offset)) < .28f) continue;
                int col = left;
                while (col <= right && (Math.abs(col - x) < .32f * gap
                        || (ink[y * w + col] & 255) >= 155)) col++;
                if (col > right) clear++;
            }
            if (clear >= gap * 1.5f) return true;
        }
        return false;
    }

    // A dark fleck attached to a rule can fill a tiny hanging rectangle after
    // thresholding. Require both a pointed core and the adjacent closing divider.
    static boolean edgeFleck(byte[] ink, int w, int h, int left, int right, int top, int bottom,
            float center, float gap, float edge) {
        if (gap < 8 || gap > 40 || left < 0 || right >= w || top < 0 || bottom >= h
                || right - left + 1 > .9f * gap || bottom - top < .3f * gap
                || edge - right < .3f * gap || edge - right > 1.25f * gap) return false;
        int peak = 0, neck = 0;
        for (int y = top; y < bottom; y++) {
            int dark = 0;
            for (int x = left; x <= right; x++) if ((ink[y * w + x] & 255) < 100) dark++;
            if (y == top) neck = dark;
            else peak = Math.max(peak, dark);
        }
        return peak >= .6f * gap && neck * 3 <= peak * 2
                && staffSpanningShaft(ink, w, h, Math.round(edge - .3f * gap),
                        Math.min(w - 1, Math.round(edge + .6f * gap)), center - 2 * gap, center + 2 * gap);
    }

    // A ledger half can have a thickened stem tip on the middle rule. A
    // sixteenth needs a tail below that tip, not just a piece of the last rule.
    static boolean ledgerStem(byte[] ink, int w, int h, int left, int right, int top, int bottom,
            float center, SixteenthRestDetector.Staff staff, int m, MeasureRegion bar,
            List<ScoreNoteEvent> notes) {
        float g = staff.gap();
        if (notes == null || center + 1.72f * g >= h
                || g < 8 || g > 40 || left < 0 || right >= w || top < 0 || bottom >= h
                || right - left > 1.3f * g || Math.abs(top - center + g) > .4f * g
                || Math.abs(bottom - center - 2 * g) > .35f * g) return false;
        for (var note : notes) {
            if (note.measureIndex() != m || note.staffIndex() != staff.index()
                    || note.staffCount() != staff.count() || note.unbeamedDurationBeats() != 2
                    || note.beamCount() != 0 || note.stemDirection() >= 0 || note.crossStaffBeam()
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(note)) continue;
            float x = w * (bar.left() + note.positionInMeasure() * (bar.right() - bar.left()));
            float y = note.pageY() * h;
            if (Math.abs(right - x) > .25f * g || center - y < 3.5f * g || center - y > 5 * g
                    || !staffSpanningShaft(ink, w, h, Math.max(left, Math.round(x - .8f * g)),
                            Math.min(right, Math.round(x - .3f * g)), y + .4f * g, center)) continue;
            int blank = 0;
            for (int row = Math.round(center + 1.25f * g); row <= center + 1.72f * g; row++) {
                int col = left;
                while (col <= right && (ink[row * w + col] & 255) >= 165) col++;
                if (col > right) blank++;
            }
            if (blank >= .35f * g) return true;
        }
        return false;
    }

    static boolean ownsQuarter(byte[] gray, byte[] source, int w, int h, int x, int y,
            SixteenthRestDetector.Staff staff, int measure, MeasureRegion region, List<ScoreNoteEvent> notes) {
        float gap = staff.gap();
        if (gap < 8 || gap > 40 || gray == null || gray.length != (long) w * h
                || source != null && source.length != gray.length) return false;
        // A small C clef points to a staff rule, even if its crop is off by one row.
        int rule = Math.round(staff.top() + Math.round((y - staff.top()) / gap) * gap);
        if (region.right() * w - x < 2.5f * gap && Math.abs(rule - y) < .18f * gap) {
            // Labels and sampled rule centers can round in opposite directions.
            for (int row = rule - 1; row <= rule + 1; row++) {
                for (int col = x - 1; col <= x + 1; col++) {
                    if (pairedClefSpines(gray, w, h, col, row, gap) && (source == null || source == gray
                            || pairedClefSpines(source, w, h, col, row, gap))) return true;
                }
            }
        }
        if (notes == null) return false;
        for (var owner : notes) {
            if (owner.staffIndex() != staff.index() || owner.staffCount() != staff.count()
                    || owner.measureIndex() != measure || owner.stemDirection() > 0
                    || owner.crossStaffBeam()
                    || owner.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(owner)) continue;
            float noteX = w * (region.left() + owner.positionInMeasure() * (region.right() - region.left()));
            int headY = Math.round(owner.pageY() * h);
            if (owner.beamCount() == 0 && owner.unbeamedDurationBeats() == 1
                    && noteX - x > .1f * gap && noteX - x < .39f * gap
                    && bareQuarter(gray, w, h, x, y, gap, headY, staff.top())
                    && (source == null || source == gray
                            || bareQuarter(source, w, h, x, y, gap, headY, staff.top()))) return true;
            if (owner.beamCount() != 1 || owner.unbeamedDurationBeats() > 0) continue;
            if (Math.abs(noteX - x) < .32f * gap && descendingFlag(gray, w, h, x, y, gap, headY)
                    && (source == null || source == gray || descendingFlag(source, w, h, x, y, gap, headY)))
                return true;
        }
        return false;
    }

    // In a reduced C clef the two lobes can resemble a zigzag quarter rest.
    // Look for the same broad spine, open channel and narrow upright on both sides of the center.
    private static boolean pairedClefSpines(byte[] paper, int w, int h, int x, int y, float g) {
        if (g < 8 || g > 40 || x < 1.5f * g || x + 1.1f * g >= w || y < 1.6f * g || y + 1.6f * g >= h)
            return false;
        int broad = Math.round(.46f * g), space = Math.round(.23f * g), rim = Math.round(.09f * g);
        for (int axis = x - Math.round(.75f * g); axis <= x - .39f * g; axis++) {
            int sides = 0;
            for (int sign = -1; sign <= 1; sign += 2) {
                int support = 0;
                for (int i = 2; i <= 9; i++) {
                    if (i == 7 || i == 8) continue;
                    int at = (y + sign * Math.round(i * g / 8)) * w + axis;
                    if ((paper[at] & 255) < 150 && (paper[at - space] & 255) > 175
                            && (paper[at - broad - rim] & 255) < 145
                            && (paper[at - broad + rim] & 255) < 145) support++;
                }
                int row = (y + sign * Math.round(.65f * g)) * w;
                int inner = (y + sign * Math.round(.25f * g)) * w;
                if (support >= 5 && (paper[row + x] & 255) > 155
                        && (paper[row + x + Math.round(.49f * g)] & 255) < 145
                        && (paper[inner + x] & 255) < 145) sides++;
            }
            if (sides == 2) return true;
        }
        return false;
    }

    // A descending eighth flag has a full left shaft, an open counter,
    // a returning tip and a solid lower shoulder.
    private static boolean descendingFlag(byte[] paper, int w, int h, int x, int y, float g, int headY) {
        if (g < 8 || g > 40 || x < g || x + g >= w || headY < 0 || y + 1.3f * g >= h
                || y - headY < 1.55f * g || y - headY > 2.45f * g) return false;
        for (int axis = x - Math.round(.7f * g); axis <= x - .37f * g; axis++) {
            int shaft = 0, open = 0, shoulder = 0, tip = 0;
            int end = y + Math.round(g);
            for (int row = headY; row <= end; row++) {
                int at = row * w + axis;
                if ((paper[at] & 255) > 170) continue;
                shaft++;
                float dy = (row - y) / g;
                if (dy > .58f) {
                    int i = 1;
                    while (i <= .42f * g && (paper[at + i] & 255) < 155) i++;
                    if (i > .42f * g) shoulder++;
                } else if (dy >= -1.25f && dy < .27f) {
                    int i = Math.round(.25f * g);
                    while (i < 1.23f * g && (paper[at + i] & 255) > 175) i++;
                    if (dy < -.8f && i >= .4f * g && i <= .87f * g) tip++;
                    if (dy > -.58f && i >= .79f * g && i < 1.23f * g) open++;
                }
            }
            if (shaft >= .92f * (end - headY + 1) && shoulder >= .2f * g
                    && open >= .45f * g && tip >= .15f * g) return true;
        }
        return false;
    }


    /** A fixed shaft spanning every printed staff space cannot be a wide rest's diagonal tail. */
    static boolean staffSpanningShaft(
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float staffTop,
            float staffBottom) {
        return staffSpanningShaft(gray, width, height, left, right, staffTop, staffBottom, null);
    }

    static boolean staffSpanningShaft(
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float staffTop,
            float staffBottom,
            FaintQuarterRestInk.Budget quarterBudget) {
        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

        if (gray == null
                || gray.length != (long) width * height
                || !Float.isFinite(staffTop)
                || !Float.isFinite(staffBottom)
                || left < 0
                || right >= width
                || right < left
                || staffTop < 0
                || staffBottom >= height
                || staffBottom - staffTop < 16) return false;
        int top = Math.round(staffTop), bottom = Math.round(staffBottom);
        if (top < 0 || bottom >= height) return false;
        if (ShortRestContourSourcePolicy.USE_EARLY_EXITS) {
            float minDark = (bottom - top + 1) * .94f;
            int maxBlank = Math.max(1, Math.round((staffBottom - staffTop) * .03f));
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            for (int x = left; x <= right; x++) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                int dark = 0, blank = 0;
                boolean gapTooLong = false;
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                for (int y = top, at = top * width + x; y <= bottom; y++, at += width) {
                    if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                    if ((gray[at] & 255) < 170) {
                        dark++;
                        blank = 0;
                    } else if (++blank > maxBlank) {
                        gapTooLong = true;
                        if (quarterBudget == null) break;
                    }
                }
                if (!gapTooLong && dark >= minDark) return true;
            }
            return false;
        } else {
            {if(quarterBudget!=null)FaintQuarterRestInk.charge(quarterBudget,1,0);
    for (int x = left; x <= right; x++) {if(quarterBudget!=null)FaintQuarterRestInk.charge(quarterBudget,1,0);

                int dark = 0, blank = 0, longest = 0;
                {if(quarterBudget!=null)FaintQuarterRestInk.charge(quarterBudget,1,0);
    for (int y = top; y <= bottom; y++)
                    {if(quarterBudget!=null)FaintQuarterRestInk.charge(quarterBudget,1,0);
    if ((gray[y * width + x] & 255) < 170) {
                        dark++;
                        blank = 0;
                    } else longest = Math.max(longest, ++blank);}
    }

                if (dark >= (bottom - top + 1) * .94f
                        && longest <= Math.max(1, Math.round((staffBottom - staffTop) * .03f)))
                    return true;
            }}

            return false;
        }
    }

    static boolean straightShafts(
            byte[] gray,
            int width,
            int left,
            int right,
            int minY,
            int maxY,
            boolean[] line,
            int top,
            float gap,
            boolean pair) {
        return straightShafts(gray, width, left, right, minY, maxY, line, top, gap, pair, null);
    }

    static boolean straightShafts(
            byte[] gray,
            int width,
            int left,
            int right,
            int minY,
            int maxY,
            boolean[] line,
            int top,
            float gap,
            boolean pair,
            FaintQuarterRestInk.Budget quarterBudget) {
        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

        return straightShafts(
                gray, width, left, right, minY, maxY, line, top, gap, pair, false, quarterBudget);
    }

    /**
     * Faded shaft evidence is allowed only beside an independently recognized sharp. Applying it to
     * unowned rest shapes can erase real paired-bulb rests.
     */
    static boolean straightShafts(
            byte[] gray,
            int width,
            int left,
            int right,
            int minY,
            int maxY,
            boolean[] line,
            int top,
            float gap,
            boolean pair,
            boolean faded) {
        return straightShafts(
                gray, width, left, right, minY, maxY, line, top, gap, pair, faded, null);
    }

    static boolean straightShafts(
            byte[] gray,
            int width,
            int left,
            int right,
            int minY,
            int maxY,
            boolean[] line,
            int top,
            float gap,
            boolean pair,
            boolean faded,
            FaintQuarterRestInk.Budget quarterBudget) {
        if (quarterBudget == null && gray != null && left >= 0 && right < width && minY >= 0
                && width > 0 && maxY < gray.length / width && gap >= 2 && gap <= 128)
            return scanStraightShafts(gray, width, left, right, minY, maxY, line, top, gap, pair, faded);
        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

        int span = Math.round(gap * 1.65f);
        List<Integer> shafts =
                (quarterBudget == null || quarterBudget.allocate(1, 256)
                        ? new ArrayList<>()
                        : null);
        int flank = Math.max(2, Math.round(gap * .25f));
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            for (int x = left; x <= right; x++) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                {
                    if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                    for (int start = minY; start + span <= maxY + 1; start++) {
                        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

                        int ink = 0, total = 0;
                        {
                            if (quarterBudget != null)
                                FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                            for (int y = start; y < start + span; y++) {
                                if (quarterBudget != null)
                                    FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                                if (y < top || y - top >= line.length || !line[y - top]) {
                                    total++;
                                    int shade = gray[y * width + x] & 255;
                                    boolean contrasted =
                                            faded
                                                    && pair
                                                    && shade < 185
                                                    && x >= flank
                                                    && x + flank < width
                                                    && ((gray[y * width + x - flank] & 255)
                                                                                    + (gray[
                                                                                                    y
                                                                                                                    * width
                                                                                                            + x
                                                                                                            + flank]
                                                                                            & 255))
                                                                            * .5f
                                                                    - shade
                                                            >= 30;
                                    if (shade < 125 || contrasted) ink++;
                                }
                            }
                        }

                        // Broad staff-rule masks can hide over half of a short shaft. Require
                        // a full-space span, but count only the independently visible rows.
                        if (total >= gap * .65f && ink >= total * .9f) {
                            FaintQuarterRestInk.add(
                                    quarterBudget,
                                    shafts,
                                    FaintQuarterRestInk.boxInt(quarterBudget, x));
                            break;
                        }
                    }
                }
            }
        }

        if (!pair) return !shafts.isEmpty();
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 64);
            for (int a : shafts) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                {
                    if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 64);
                    for (int b : shafts) {
                        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                        if (b - a >= gap * .35f && b - a <= gap * .9f) return true;
                    }
                }
            }
        }

        return false;
    }

    /** Count the next window by dropping its first row and adding its new last row. */
    private static boolean scanStraightShafts(
            byte[] gray,
            int width,
            int left,
            int right,
            int minY,
            int maxY,
            boolean[] line,
            int top,
            float gap,
            boolean pair,
            boolean faded) {
        int span = Math.round(gap * 1.65f);
        if (span > maxY - minY + 1) return false;
        int flank = Math.max(2, Math.round(gap * .25f));
        int[] rows = new int[span];
        int firstShaft = 0, nextShaft = 0;
        int[] shafts = pair ? new int[right < left ? 0 : Math.min(right - left + 1,
                (int) Math.ceil(gap * .9f) + 1)] : null;
        // Every qualifying window needs this much ink, even before masked rows
        // and faded-ink contrast are checked.
        int minInk = (int) Math.ceil(Math.ceil(gap * .65f) * .9f);
        for (int x = left; x <= right; x++) {
            boolean contrast = faded && pair && x >= flank && x + flank < width;
            int cutoff = contrast ? 185 : 125;
            int possibleInk = 0;
            for (int y = minY; y <= maxY && possibleInk < minInk; y++)
                if ((gray[y * width + x] & 255) < cutoff) possibleInk++;
            if (possibleInk < minInk) continue;
            int ink = 0, total = 0, oldest = 0;
            for (int y = minY; y <= maxY; y++) {
                int previous = y - minY >= span ? rows[oldest] : 0;
                int current = 0;
                if (y < top || y - top >= line.length || !line[y - top]) {
                    int at = y * width + x, shade = gray[at] & 255;
                    boolean dark = shade < 125 || contrast && shade < 185
                            && ((gray[at - flank] & 255) + (gray[at + flank] & 255)) * .5f
                                    - shade >= 30;
                    current = dark ? 2 : 1;
                }
                rows[oldest] = current;
                if (++oldest == span) oldest = 0;
                total += (current == 0 ? 0 : 1) - (previous == 0 ? 0 : 1);
                ink += (current == 2 ? 1 : 0) - (previous == 2 ? 1 : 0);
                if (y - minY + 1 < span || total < gap * .65f || ink < total * .9f) continue;
                if (!pair) return true;
                while (firstShaft < nextShaft && x - shafts[firstShaft % shafts.length] > gap * .9f)
                    firstShaft++;
                // The oldest remaining shaft has the largest possible separation.
                if (firstShaft < nextShaft && x - shafts[firstShaft % shafts.length] >= gap * .35f)
                    return true;
                shafts[nextShaft++ % shafts.length] = x;
                break;
            }
        }
        return false;
    }
}
