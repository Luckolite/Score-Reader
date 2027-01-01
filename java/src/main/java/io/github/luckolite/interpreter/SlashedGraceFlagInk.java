// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Separates descending grace flags from the oppositely sloping acciaccatura slash. */
final class SlashedGraceFlagInk {
    private SlashedGraceFlagInk() {}

    /** Size the crossed flag from the miniature shaft, independent of the full-size staff. */
    static boolean shortUnisonFlag(byte[] gray, byte[] raw, int width, int height, float x, float y, float gap) {
        if (gap < 10 || gap > 27) return false;
        var a = PairedTremoloInk.stem(gray, width, height, x, y, gap * .62f, 1);
        var b = PairedTremoloInk.stem(raw, width, height, x, y, gap * .62f, 1);
        if (a == null || b == null || a.x() != b.x() || Math.abs(a.endY() - b.endY()) > 2) return false;
        float length = y - (a.endY() + b.endY()) * .5f;
        if (length < gap * 1.65f || length > gap * 2.35f) return false;
        float scale = length * .375f;
        return count(gray, width, height, x, y, a.x(), scale) == 1
                && count(raw, width, height, x, y, b.x(), scale) == 1;
    }

    /** A compressed upstem needs the slash checked at the printed grace size. */
    static ScorePageInterpretation restoreCompactUpstems(ScorePageInterpretation score,
            byte[] gray, byte[] raw, int width, int height, java.util.List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || raw == null || gray.length != (long) width * height || raw.length != gray.length)
            return score;
        var notes = new java.util.ArrayList<>(score.notes());
        boolean changed = false;
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if ((note.articulations() & NoteOrnament.GRACE) == 0
                    || (note.articulations() & NoteOrnament.GRACE_SLASH) != 0
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.staffCount() < 2
                    || note.beamCount() != 1 || note.stemDirection() != 1 || note.crossStaffBeam()) continue;
            var bar = score.measures().get(note.measureIndex());
            float barWidth = (bar.right() - bar.left()) * width;
            float x = bar.left() * width + note.positionInMeasure() * barWidth, y = note.pageY() * height;
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.index() != note.staffIndex() || staff.count() != note.staffCount()
                        || gap < 11 || gap > 23
                        || Math.abs(y + note.staffStep() * gap * .5f - staff.bottom()) > gap * .6f) continue;
                if (compactCrossing(gray, width, height, x, y, gap)
                        && (gray == raw || compactCrossing(raw, width, height, x, y, gap))) {
                    notes.set(i, note.withArticulations(note.articulations() | NoteOrnament.GRACE_SLASH));
                    changed = true;
                }
                break;
            }
        }
        return changed ? score.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource())
                : score;
    }

    private static boolean compactCrossing(byte[] gray, int width, int height, float x, float y, float gap) {
        var shaft = PairedTremoloInk.stem(gray, width, height, x, y, gap * .62f, 1);
        return shaft != null && y - shaft.endY() <= gap * 2.15f
                && crossesUpstem(gray, width, height, shaft.x(), shaft.endY(), y, gap * .56f);
    }

    /** A second flag stays to the right, while the printed slash rises across both sides. */
    /** A slash on the first member of a paired upstem grace shows ink on both sides of its outer rail. */
    static boolean crossesFirstPairedUpstem(byte[] prepared, byte[] original, int width, int height,
            int[] first, int[] last, float gap) {
        if (prepared == null || original == null || prepared.length != (long) width * height
                || original.length != prepared.length || first[2] != -1 || last[2] != -1
                || gap < 9 || gap > 27) return false;
        // The measured stem can lead the dark outer rail by one antialiased pixel.
        return pairedCrossing(prepared, original, width, height, first, last, gap, 0)
                || pairedCrossing(prepared, original, width, height, first, last, gap, 1);
    }

    private static boolean pairedCrossing(byte[] prepared, byte[] original, int width, int height,
            int[] first, int[] last, float gap, int tipShift) {
        int span = last[0] - first[0];
        if (span < gap * .95f || span > gap * 2.1f
                || Math.abs(last[1] - first[1]) > gap * .45f) return false;
        int slack = Math.max(1, Math.round(gap * .135f));
        int wing = Math.max(3, Math.round(gap * .33f));
        int flank = Math.max(2, Math.round(gap * .17f));
        int outsideShaft = Math.max(flank, Math.round(gap * .38f));
        int reach = Math.min(span - slack - flank, Math.round(gap * .73f));
        int paperProbe = Math.round(gap * .85f);
        if (first[0] - slack - wing < 0 || first[0] + slack + reach >= width
                || first[1] - slack - reach - 3 < 0
                || first[1] + slack + wing + Math.round(gap * .62f) + paperProbe + 2 >= height)
            return false;
        float roofOffset = pairedRoofOffset(prepared, original, width, first, last, reach, gap);
        if (!Float.isFinite(roofOffset)) return false;
        for (int dx = -slack; dx <= slack; dx++) {
            int axis = first[0] + dx;
            for (int origin = first[1] + tipShift - slack; origin <= first[1] + tipShift + slack; origin++) {
                float railSlope = (last[1] + tipShift - origin) / (float) (last[0] - axis);
                for (int center = origin - 1; center <= origin + Math.round(gap * .61f); center++) {
                    for (float slashSlope : PAIRED_SLASH_SLOPES) {
                        int leftInk = 0, totalInk = 0, aboveBeam = 0;
                        for (int x = -wing; x <= reach; x++) {
                            int y = Math.round(center - slashSlope * x);
                            int pixel = y * width + axis + x;
                            if (slashPixel(prepared, width, pixel) && slashPixel(original, width, pixel)) {
                                if (x <= 0) leftInk++;
                                totalInk++;
                            }
                            float rail = origin + x * railSlope;
                            float fixedRail = first[1] + (last[1] - first[1])
                                    * (axis + x - first[0]) / (float) span;
                            if (x >= outsideShaft && y <= rail
                                    && separatedRailUnderSlash(prepared, width, axis + x, y, fixedRail, roofOffset, tipShift, gap)
                                    && separatedRailUnderSlash(original, width, axis + x, y, fixedRail, roofOffset, tipShift, gap))
                                aboveBeam++;
                        }
                        if (leftInk >= wing && totalInk >= wing + reach - 1
                                && aboveBeam > 0) return true;
                    }
                }
            }
        }
        return false;
    }

    private static final float[] PAIRED_SLASH_SLOPES = {.54f, .65f, .76f, .87f, .98f};

    private static float pairedRoofOffset(byte[] prepared, byte[] original, int width,
            int[] first, int[] last, int reach, float gap) {
        int span = last[0] - first[0];
        int count = 0;
        float total = 0;
        int radius = Math.max(2, Math.round(gap * .36f));
        for (int dx = reach + 2; dx < span - 1; dx++) {
            int x = first[0] + dx;
            float nominal = first[1] + (last[1] - first[1]) * dx / (float) span;
            int lo = Math.round(nominal) - radius;
            int hi = Math.round(nominal) + radius;
            int a = pairedRailStart(prepared, width, x, lo, hi);
            int b = pairedRailStart(original, width, x, lo, hi);
            if (a < lo || b < lo || Math.abs(a - b) > 1) continue;
            float offset = (a + b) * .5f - nominal;
            if (count > 0 && Math.abs(offset - total / count) > gap * .2f) return Float.NaN;
            total += offset;
            count++;
        }
        return count >= 2 ? total / count : Float.NaN;
    }

    private static int pairedRailStart(byte[] gray, int width, int x, int lo, int hi) {
        for (int y = lo; y <= hi; y++)
            if ((gray[y * width + x] & 255) < 150 && (gray[(y + 1) * width + x] & 255) < 150
                    && (gray[(y + 2) * width + x] & 255) < 175) return y;
        return lo - 1;
    }

    private static boolean separatedRailUnderSlash(byte[] gray, int width, int x, int y,
            float rail, float roofOffset, int tipShift, float gap) {
        int start = y - 2;
        while (start <= y + 1 && (gray[start * width + x] & 255) >= 175) start++;
        if (start > y + 1 || start + Math.max(2, gap * .12f) > rail + roofOffset) return false;
        int bottom = start;
        int end = start + Math.round(gap * .32f);
        while (bottom < end && (gray[(bottom + 1) * width + x] & 255) < 175) bottom++;
        if ((gray[(bottom + 1) * width + x] & 255) < 175) return false;
        for (int next = bottom + 2; next <= bottom + Math.max(3, Math.round(gap * .20f)); next++)
            if ((gray[next * width + x] & 255) < 150)
                return next >= rail - gap * .25f && next <= rail + tipShift + gap * .42f;
        return false;
    }

    private static boolean slashPixel(byte[] ink, int width, int at) {
        return (ink[at - width] & 255) < 150 || (ink[at] & 255) < 150 || (ink[at + width] & 255) < 150;
    }

    static boolean crossesUpstem(
            byte[] gray, int width, int height, int stemX, int tipY, float headY, float gap) {
        int wing = Math.round(gap * .64f), inset = Math.max(2, Math.round(gap * .28f));
        int top = tipY + Math.round(gap * .25f);
        int bottom = Math.round(headY - gap * .55f) - wing;
        if (wing - inset < 2 || top > bottom || stemX - wing < 0 || stemX + wing >= width
                || top - wing < 1 || bottom + wing >= height - 1) return false;
        int threshold = Math.min(185, BeamInkThreshold.at(gray, width, height, stemX, tipY, bottom, gap));
        int firstRow = top - wing - 1;
        boolean[] rules = new boolean[bottom + wing + 2 - firstRow];
        for (int row = 0; row < rules.length; row++)
            rules[row] = FlagRootStaffRule.matches(
                    gray, width, height, firstRow + row, stemX, gap, threshold);
        for (int center = top; center <= bottom; center++) {
            if ((gray[center * width + stemX] & 255) >= threshold) continue;
            for (float slope : new float[] {.5f, .75f, 1f}) {
                if (slashWing(gray, width, stemX, center, -1, slope, inset, wing, threshold, rules, firstRow)
                        && slashWing(gray, width, stemX, center, 1, slope, inset, wing, threshold, rules, firstRow))
                    return true;
            }
        }
        return false;
    }

    private static boolean slashWing(
            byte[] gray, int width, int x, int y, int side, float slope, int inset, int wing,
            int threshold, boolean[] rules, int firstRow) {
        int hits = 0;
        for (int offset = inset; offset <= wing; offset++) {
            int row = y - Math.round(side * offset * slope);
            int column = x + side * offset;
            for (int test = row - 1; test <= row + 1; test++) {
                if (!rules[test - firstRow] && (gray[test * width + column] & 255) < threshold) {
                    hits++;
                    break;
                }
            }
        }
        return hits >= wing - inset;
    }

    static int count(
            byte[] gray, int width, int height, float headX, float headY, int stemX, float gap) {
        if (gray == null
                || width <= 0
                || height <= 0
                || gray.length != (long) width * height
                || gap < 5
                || !Float.isFinite(gap)
                || !Float.isFinite(headX)
                || !Float.isFinite(headY)
                || stemX < 0
                || stemX >= width) return 0;
        int left = stemX + Math.max(2, Math.round(gap * .15f)),
                right = stemX + Math.max(5, Math.round(gap * .65f));
        int top = Math.max(1, Math.round(headY - gap * 2.8f)),
                bottom = Math.min(height - 2, Math.round(headY - gap * .45f));
        if (SlashedGraceFlagScan.REJECT_SHORT_SCAN) {
            if (left < 1 || right >= width - 1 || top >= bottom
                    || top + (right - left) * .75f > bottom) return 0;
        } else {
            if (left < 1 || right >= width - 1 || top >= bottom) return 0;
        }
        int threshold = BeamInkThreshold.at(gray, width, height, stemX, top, bottom, gap);
        int original = SlashedGraceFlagScan.scan(gray, width, height, left, right, top, bottom, threshold, gap, null);
        if (original == 0 || !hasOffRuleInk(gray, width, height, stemX, top, bottom, right, gap, threshold))
            return 0;
        if (original == 1) return 1;
        // A lower staff rule can complete a second apparent diagonal between the
        // stem and the returning tail of one flag. Only ignore rows independently
        // witnessed well outside BOTH sides of this miniature glyph.
        boolean[] rules = new boolean[height];
        boolean hasRule = false;
        int reach = Math.round(gap), span = Math.max(4, Math.round(gap * .5f));
        if (stemX - reach - span < 0 || stemX + reach + span >= width) return original;
        int ruleThreshold = Math.round(threshold * .8f);
        for (int y = Math.max(0, top - 1); y <= Math.min(height - 1, bottom + 1); y++) {
            int a = 0, b = 0;
            for (int dx = 0; dx < span; dx++) {
                if ((gray[y * width + stemX - reach - dx] & 255) < ruleThreshold) a++;
                if ((gray[y * width + stemX + reach + dx] & 255) < ruleThreshold) b++;
            }
            rules[y] = a >= span * .85f && b >= span * .85f;
            hasRule |= rules[y];
        }
        if (!hasRule) return original;
        int clean = SlashedGraceFlagScan.scan(gray, width, height, left, right, top, bottom, threshold, gap, rules);
        return clean == 1 ? 1 : original;
    }

    /** The left edge of a wide shaft can reveal where the slash crosses its flag. */
    static boolean pairedAtLeftShaftEdge(byte[] gray, byte[] source, int width, int height,
            float headX, float headY, int stemX, int stemTop, float gap) {
        if (gray == null || source == null || gray == source || gray.length != (long) width * height
                || source.length != gray.length || !Float.isFinite(gap) || gap < 10
                || !Float.isFinite(headY) || headY - stemTop > gap * 3.3f) return false;
        int x = stemX - 1, flank = Math.round(gap * .36f);
        int first = stemTop + Math.round(gap * .24f), last = Math.round(headY - gap * .46f);
        if (x - flank < 0 || x + 1 >= width || first < 0 || last >= height || last - first < gap * 1.4f)
            return false;
        return shaftEdge(gray, width, x, first, last, flank)
                && shaftEdge(source, width, x, first, last, flank)
                && count(gray, width, height, headX, headY, x, gap) == 1
                && count(source, width, height, headX, headY, x, gap) == 1;
    }

    /** Some small printed heads leave a white gap below the slashed shaft. */
    static boolean detachedUpstemPrefix(byte[] prepared, byte[] original, int width, int height,
            float headX, float headY, int headRight, float gap) {
        if (original == null || original == prepared || original.length != prepared.length || gap < 10)
            return false;
        int first = Math.round(headY - gap * 2.35f), last = Math.round(headY - gap * 1.65f);
        int flank = Math.max(3, Math.round(gap * .35f));
        if (first < 0 || last >= height || headRight - flank < 0 || headRight + 2 >= width)
            return false;
        return shaftEdge(prepared, width, headRight, first, last, flank)
                && shaftEdge(original, width, headRight, first, last, flank)
                && count(prepared, width, height, headX, headY, headRight - 1, gap) == 1
                && count(original, width, height, headX, headY, headRight - 1, gap) == 1;
    }

    private static boolean shaftEdge(byte[] ink, int width, int x, int first, int last, int flank) {
        int hits = 0;
        for (int y = first; y <= last; y++) {
            int at = y * width + x;
            int stroke = ink[at] & 255;
            if (stroke < 195 && Math.min(stroke, ink[at + 1] & 255) + 18 <= (ink[at - flank] & 255))
                hits++;
        }
        return hits >= (last - first + 1) * .78f;
    }

    /** The candidate dot must lie on the descending flag rooted at the compact shaft. */
    static boolean ownsDot(byte[] prepared, byte[] original, int width, int height,
            float headX, float headY, int axis, float dotX, float dotY, float gap) {
        if (prepared == null || original == null || prepared.length != (long) width * height
                || original.length != prepared.length) return false;
        return flagMeetsDot(original, width, height, headX, headY, axis, dotX, dotY, gap)
                && (prepared == original || flagMeetsDot(prepared, width, height,
                        headX, headY, axis, dotX, dotY, gap));
    }

    private static boolean flagMeetsDot(byte[] ink, int width, int height,
            float headX, float headY, int axis, float dotX, float dotY, float gap) {
        int end = Math.round(dotX), center = Math.round(dotY);
        int dx = end - axis;
        if (dx < .23f * gap || dx > .65f * gap || headY - dotY < .7f * gap
                || headY - dotY > 1.7f * gap || axis < 2 || end + 1 >= width
                || center - 1.75f * gap < 1 || center + 2 >= height
                || count(ink, width, height, headX, headY, axis, gap) != 1) return false;
        for (float slope = .75f; slope <= 1.50f; slope += .15f) {
            int root = center - Math.round(slope * dx);
            int hits = 0;
            for (int x = axis; x <= end; x++) {
                int y = root + Math.round(slope * (x - axis));
                int pixel = y * width + x;
                if ((ink[pixel - width] & 255) < 178 || (ink[pixel] & 255) < 178
                        || (ink[pixel + width] & 255) < 178) hits++;
            }
            if (hits < (dx + 1) * .91f) continue;
            int shaft = 0, farShaft = 0, reach = Math.round(.55f * gap);
            for (int step = 1; step <= reach; step++) {
                int pixel = (root - step) * width + axis;
                if ((ink[pixel - 2] & 255) >= 185 && (ink[pixel - 1] & 255) >= 185
                        && (ink[pixel] & 255) >= 185 && (ink[pixel + 1] & 255) >= 185) continue;
                if (step <= .23f * gap) shaft++;
                if (step >= .30f * gap) farShaft++;
            }
            if (shaft >= .11f * gap && farShaft >= .09f * gap) return true;
        }
        return false;
    }

    private static boolean hasOffRuleInk(byte[] gray, int width, int height, int stemX,
            int top, int bottom, int right, float gap, int threshold) {
        // A rectified staff rule can have a thick antialiased edge. If every
        // pixel beyond the shaft also belongs to rules proved on both flanks,
        // the two apparent diagonals carry no independent flag or slash ink.
        int left = stemX + Math.max(3, Math.round(gap * .40f));
        for (int y = Math.max(0, top - 1); y <= Math.min(height - 1, bottom + 1); y++) {
            for (int x = left; x <= right; x++) {
                if ((gray[y * width + x] & 255) >= threshold) continue;
                if (!FlagRootStaffRule.matches(gray, width, height, y, stemX, gap, threshold))
                    return true;
                break;
            }
        }
        return false;
    }

    /** A miniature ledger head before an otherwise complete descending-stem run. */
    static ScoreNoteEvent ledgerGrace(ScoreNoteEvent principal, MeasureRegion bar,
            byte[] gray, byte[] raw, int width, int height) {
        if (principal.staffStep() != 10 || principal.staffCount() != 2 || principal.staffIndex() != 0
                || principal.stemDirection() != -1 || principal.beamCount() != 2
                || principal.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || principal.tiedFromPrevious() || principal.octaveShift() != 0
                || principal.positionInMeasure() < .10f || principal.positionInMeasure() > .20f
                || gray == raw || gray == null || raw == null || gray.length != (long) width * height
                || raw.length != gray.length) return null;
        float gap = (bar.bottom() - bar.top()) * height / 18;
        float span = (bar.right() - bar.left()) * width, left = bar.left() * width;
        float px = left + span * principal.positionInMeasure();
        float py = principal.pageY() * height;
        if (!Float.isFinite(px + py + gap) || gap < 12 || gap > 24 || span < 10 * gap
                || px - left < 1.85f * gap || px - left > 3.5f * gap
                || left < 2 * gap || px + gap >= width || py < 5 * gap || py + gap >= height)
            return null;
        int y = Math.round(py - .62f * gap);
        int lo = Math.round(left), hi = Math.round(px - gap);
        int x = compactHead(gray, width, y, lo, hi, gap);
        if (x < 0 || Math.abs(x - compactHead(raw, width, y, lo, hi, gap)) > gap * .1f
                || x - left < .32f * gap || (x - left) / span > .08f
                || px - x < 1.45f * gap || px - x > 2.55f * gap
                || !crossedOpening(gray, raw, width, height, x, y, gap)) return null;
        return new ScoreNoteEvent(principal.measureIndex(), (x - left) / span, principal.staffStep() + 1,
                0, 2, (float) y / height, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0,
                NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH, principal.clefBottomDiatonic(),
                false, 0, false, 0, 0, 1).withStemDirection(1);
    }

    private static int compactHead(byte[] ink, int width, int y, int lo, int hi, float gap) {
        int first = -1, last = -1, offset = Math.round(.17f * gap) * width;
        for (int x = lo; x <= hi; x++) {
            int at = y * width + x;
            if ((ink[at] & 255) > 130 || (ink[at - offset] & 255) + (ink[at + offset] & 255) > 265)
                continue;
            if (last >= 0 && x > last + 1) return -1;
            if (first < 0) first = x;
            last = x;
        }
        if (last - first + 1 < .38f * gap || last - first + 1 > .84f * gap) return -1;
        int cx = (first + last + 1) / 2, wing = Math.round(.36f * gap);
        int center = y * width + cx;
        if ((ink[center - Math.round(.5f * gap) * width] & 255) < 145) return -1;
        for (int row = y + Math.round(.42f * gap); row <= y + .66f * gap; row++) {
            int at = row * width + cx;
            if ((ink[at] & 255) < 125 && (ink[at + wing] & 255) < 125 && (ink[at - wing] & 255) < 125
                    && (ink[at - wing + offset] & 255) > 145 && (ink[at + wing + offset] & 255) > 145)
                return cx;
        }
        return -1;
    }

    static boolean crossedOpening(byte[] gray, byte[] raw, int width, int height, float x, float y, float gap) {
        if (gray == raw || !Float.isFinite(x + y + gap) || gap < 12 || gap > 24
                || x < 2 * gap || x + 2 * gap >= width || y < 4 * gap || y + gap >= height) return false;
        int first = Math.round(y - gap * 2.35f), last = Math.round(y - gap * .48f);
        int tip = Math.round(y - gap * 2.55f), flank = Math.round(.32f * gap);
        for (int axis = Math.round(x + .2f * gap); axis <= Math.round(x + .44f * gap); axis++) {
            if (shaftEdge(gray, width, axis, first, last, flank)
                    && shaftEdge(raw, width, axis, first, last, flank)
                    && count(gray, width, height, x, y, axis, gap) == 1
                    && count(raw, width, height, x, y, axis, gap) == 1
                    && (crossesUpstem(gray, width, height, axis, tip, y, gap)
                    && crossesUpstem(raw, width, height, axis, tip, y, gap)
                    || crossesUpstem(gray, width, height, axis + 1, tip, y, gap)
                    && crossesUpstem(raw, width, height, axis + 1, tip, y, gap))) return true;
        }
        return false;
    }

    // Read distinct flag roots on a slashed miniature octave. The shaft runs
    // to the lower head. Its tip is measured relative to the upper head.
    static int octaveFlags(byte[] gray, byte[] raw, int w, int h, float x, float top, float bottom, float gap) {
        if (gray == null || raw == null || gray.length != (long) w * h || raw.length != gray.length
                || !(gap >= 8 && gap <= 26 && x >= 3 * gap && x < w - 3 * gap
                        && top >= 6 * gap && bottom < h - gap && bottom > top)) return 0;
        for (int axis = Math.round(x + .3f * gap); axis <= x + .56f * gap; axis++) {
            int y = Math.round(bottom) - 1;
            while (y > top - 5 * gap && (gray[y * w + axis] & 255) < 170
                    && (raw[y * w + axis] & 255) < 170) y--;
            int tip = y + 1;
            if (top - tip < 3.35f * gap || top - tip > 4.6f * gap
                    || !crossesUpstem(gray, w, h, axis, tip, top, gap)
                    || !crossesUpstem(raw, w, h, axis, tip, top, gap)) continue;
            int inner = axis + Math.round(.48f * gap), outer = inner + Math.max(1, Math.round(.10f * gap));
            int a = separatedFlags(gray, w, inner, tip, gap), b = separatedFlags(raw, w, inner, tip, gap);
            if (a >= 2 && a <= 4 && a == b && a == separatedFlags(gray, w, outer, tip, gap)
                    && a == separatedFlags(raw, w, outer, tip, gap)) return a;
        }
        return 0;
    }

    private static int separatedFlags(byte[] gray, int w, int x, int tip, float gap) {
        int count = 0, last = 0;
        boolean previous = false;
        for (int y = tip + Math.round(.8f * gap); y <= tip + 2.75f * gap; y++) {
            boolean ink = (gray[y * w + x] & 255) < 125;
            if (!previous && ink) {
                if (count > 0 && (y - last < .34f * gap || y - last > .74f * gap)) return 0;
                count++;
                last = y;
            }
            previous = ink;
        }
        return count;
    }
}
