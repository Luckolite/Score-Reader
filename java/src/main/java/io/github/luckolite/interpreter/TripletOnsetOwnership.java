// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.TripletRhythmDetector.Onset;
import io.github.luckolite.interpreter.TripletRhythmDetector.Glyph;
import static io.github.luckolite.interpreter.TripletRhythmDetector.onsets;
import static io.github.luckolite.interpreter.TripletRhythmDetector.sameVoice;
import java.util.ArrayList;
import java.util.List;

/** Matches written attacks to the voice and beam evidence of a triplet. */
abstract class TripletOnsetOwnership {
    TripletOnsetOwnership() {}

    static List<ScoreNoteEvent> neutralPrintedPairs(
            List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            List<ScoreMeterChange> meters, byte[] gray, int width, int height, boolean openingPickup) {
        if (gray == null || gray.length != (long) width * height || notes.isEmpty()) return notes;
        var result = new ArrayList<>(notes);
        var groups = onsets(notes);
        var weakPairs = new ArrayList<Integer>();
        boolean printedPair = false;
        for (int i = 0; i + 1 < groups.size(); i++) {
            var a = groups.get(i);
            var b = groups.get(i + 1);
            if (a.indices().size() != 1 || b.indices().size() != 1) continue;
            int ai = a.indices().get(0), bi = b.indices().get(0);
            var first = result.get(ai);
            var last = result.get(bi);
            if (!sameVoice(first, last) || first.measureIndex() < 0
                    || first.measureIndex() >= measures.size()
                    || !ordinaryBeamedEighth(first) || !ordinaryBeamedEighth(last)
                    || first.stemDirection() != last.stemDirection()
                    || first.followingRestBeats() != 0 || last.leadingRestBeats() != 0
                    || !canOwnPrintedPair(meters, first.measureIndex(),
                            neutralStaffClock(groups, notes, first))) continue;
            var bar = measures.get(first.measureIndex());
            float gap = Math.max(4, (bar.bottom() - bar.top()) * height / (8 * first.staffCount()));
            float x1 = (bar.left() + a.position() * (bar.right() - bar.left())) * width;
            float x2 = (bar.left() + b.position() * (bar.right() - bar.left())) * width;
            if (x2 - x1 < gap * 1.15f || x2 - x1 > gap * 12) continue;
            float y1 = first.pageY() * height, y2 = last.pageY() * height;
            if (!PrintedTupletBeamOwner.connectedHeads(
                    gray, width, height, x1, y1, x2, y2, gap, first.stemDirection())) continue;
            var glyph = TupletNumeralSearch.findContrastedNumeral(
                    gray, width, height, x1, x2, Math.min(y1, y2), Math.max(y1, y2), gap, true,
                    Float.NaN, Float.NaN, 2, false,
                    numeral -> {
                        float distance = PrintedTupletBeamOwner.compactPairDistance(
                                gray, width, height, x1, y1, x2, y2, gap, first.stemDirection(),
                                numeral.left(), numeral.top(), numeral.right(), numeral.bottom());
                        return Float.isFinite(distance)
                                && !TupletNumeralOwnership.insideOtherSystem(numeral, bar, measures, width, height)
                                && !TupletNumeralOwnership.numeralCrossedByShaft(numeral, gray, width, height, gap)
                                && !TupletNumeralOwnership.hasCompetingBeamOwner(
                                        numeral, first, notes, bar, gray, width, height, gap, distance);
                    },
                    numeral -> false);
            if (glyph == null) {
                // A broken numeral alone must never establish duplet timing.
                if (neutralStaffClock(groups, notes, first) < 3 && first.staffCount() == 1
                        && brokenTwo(gray, width, height, (x1 + x2) * .5f, (y1 + y2) * .5f, gap,
                                first.stemDirection())) weakPairs.add(i);
                continue;
            }
            printedPair = true;
            result.set(ai, first.withTupletRatio(2, 2));
            result.set(bi, last.withTupletRatio(2, 2));
        }
        if (printedPair) {
            for (int i : weakPairs) {
                int left = groups.get(i).indices().get(0), right = groups.get(i + 1).indices().get(0);
                if (result.get(left).tupletDivisor() != 1 || result.get(right).tupletDivisor() != 1) continue;
                result.set(left, result.get(left).withTupletRatio(2, 2));
                result.set(right, result.get(right).withTupletRatio(2, 2));
            }
        }
        return BracketedDuplets.resolve(List.copyOf(result), meters, openingPickup);
    }

    /** The diagonal of a small two can break where it crosses a ruling or meets its base. */
    private static boolean brokenTwo(byte[] gray, int width, int height,
            float center, float y, float gap, int direction) {
        if (gap < 7 || gap > 40) return false;
        center += direction * gap * .6f;
        int left = Math.round(center - gap), right = Math.round(center + gap);
        int top = Math.round(y - direction * gap * 4.9f - gap * 1.8f);
        int bottom = Math.round(y - direction * gap * 4.9f + gap * 1.8f);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        int w = right - left + 1, h = bottom - top + 1;
        byte[] crop = new byte[w * h];
        for (int j = 0; j < h; j++) {
            int row = (top + j) * width + left;
            int total = 0;
            for (int x = 0; x < w; x++) if ((gray[row + x] & 255) <= 180) total++;
            if (total >= w * .75f) java.util.Arrays.fill(crop, j*w, j*w+w, (byte)255);
            else System.arraycopy(gray, row, crop, j*w, w);
        }
        // A curved cap, descending diagonal and flat base must all survive ruling removal.
        var components = RawNumeralComponents.captureLongWindow(crop, w, h, 0, 0, w-1, h-1, 185).components();
        for (var cap : components) {
            if (cap.top == 0 || cap.right - cap.left < gap * .31f || cap.right - cap.left > gap * .92f
                    || Math.abs((cap.left + cap.right) * .5f - gap) > gap * .39f) continue;
            for (var base : components) {
                if (base.top <= cap.bottom || base.bottom - base.top > gap * .35f
                        || base.right - base.left < gap * .39f || base.right - base.left > gap * .97f
                        || base.bottom - cap.top < gap * .95f || base.bottom - cap.top > gap * 1.62f
                        || base.left > cap.left || base.left < cap.left - gap * .48f
                        || base.right >= cap.right) continue;
                int upper = 0, lower = 0, stem = 0;
                for (int row = cap.top; row < base.top; row++) {
                    float fraction = (row - cap.top) / (float)(base.bottom - cap.top);
                    for (int x = base.left; x <= cap.right; x++) {
                        if ((crop[row*w+x] & 255) > 185) continue;
                        if (fraction > .15f && fraction < .48f && x > cap.right - gap * .26f) upper++;
                        if (fraction > .48f && fraction < .84f && x < cap.right - gap * .24f) lower++;
                        if (fraction > .48f && x >= cap.right - gap * .08f) stem++;
                    }
                }
                if (upper >= gap * .28f && lower >= gap * .17f && stem < gap * .18f) return true;
            }
        }
        return false;
    }

    private static boolean ordinaryBeamedEighth(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.beamCount() == 1
                && note.augmentationDots() == 0 && note.tupletDivisor() == 1
                && note.stemDirection() != 0 && !note.crossStaffBeam()
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static boolean canOwnPrintedPair(
            List<ScoreMeterChange> meters, int measure, double clock) {
        if (!Double.isFinite(clock)) return false;
        if (Math.abs(clock - 4) <= .001 && fourQuarterContext(meters, measure)) return true;
        ScoreMeterChange active = null;
        for (var meter : meters) {
            if (meter.measureIndex() < 0 || meter.measureIndex() > measure) continue;
            if (active == null || meter.measureIndex() > active.measureIndex()) active = meter;
        }
        if (active != null) {
            for (var meter : meters)
                if (meter.measureIndex() == active.measureIndex() && !meter.equals(active))
                    return false;
            return active.denominator() == 8 && active.numerator() >= 6
                    && active.numerator() % 3 == 0
                    && possibleDupletGain(active.quarterBeats(), clock);
        }
        for (double length : new double[] {3, 4.5, 6})
            if (possibleDupletGain(length, clock)) return true;
        return false;
    }

    private static boolean possibleDupletGain(double target, double clock) {
        double pairs = (target - clock) * 2;
        return pairs >= 1 && pairs <= Math.floor(target / 1.5)
                && Math.abs(pairs - Math.rint(pairs)) <= .001;
    }

    private static boolean fourQuarterContext(List<ScoreMeterChange> meters, int measure) {
        ScoreMeterChange active = null;
        for (var meter : meters) {
            if (meter.measureIndex() < 0 || meter.measureIndex() > measure) continue;
            if (active == null || meter.measureIndex() > active.measureIndex()) active = meter;
        }
        if (active == null) return true;
        for (var meter : meters)
            if (meter.measureIndex() == active.measureIndex() && !meter.equals(active)) return false;
        return active.numerator() == active.denominator()
                && (active.denominator() == 2 || active.denominator() == 4);
    }

    private static double neutralStaffClock(
            List<Onset> groups, List<ScoreNoteEvent> notes, ScoreNoteEvent first) {
        double total = 0;
        boolean seen = false;
        for (var group : groups) {
            var note = notes.get(group.indices().get(0));
            if (!sameVoice(first, note)) continue;
            double value = ScoreNoteTiming.writtenDurationBeats(note);
            if (!Double.isFinite(value) || value <= 0) return Double.POSITIVE_INFINITY;
            for (int index : group.indices()) {
                var member = notes.get(index);
                if (member.tupletDivisor() != 1 || member.crossStaffBeam()
                        || (member.articulations() & NoteOrnament.GRACE) != 0
                        || Math.abs(ScoreNoteTiming.writtenDurationBeats(member) - value) > .001
                        || member.leadingRestBeats() != note.leadingRestBeats()
                        || member.followingRestBeats() != note.followingRestBeats())
                    return Double.POSITIVE_INFINITY;
            }
            if (seen && note.leadingRestBeats() != 0) return Double.POSITIVE_INFINITY;
            total += value + note.leadingRestBeats() + note.followingRestBeats();
            seen = true;
        }
        return total;
    }

    static boolean completeOrdinaryDyads(List<ScoreNoteEvent> notes, List<Onset> groups,
            List<MeasureRegion> measures, MeasureRegion bar, byte[] gray, int width, int height) {
        if (bar.cadenceQuarterBeats() != 0) return false;
        float gap = (bar.bottom() - bar.top()) * height / 8;
        float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
        for (int i = 0; i < groups.size(); i++) {
            var indices = groups.get(i).indices();
            if (indices.size() != 2) return false;
            int ratio = i < 13 ? 1 : 3;
            int stem = notes.get(groups.get(i / 4 * 4).indices().get(0)).stemDirection();
            if (stem == 0) return false;
            for (int index : indices) {
                var note = notes.get(index);
                if (note.staffIndex() != 0 || note.staffCount() != 1 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                        || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.beamCount() != 2
                        || note.tupletDivisor() != ratio || note.tupletNormalNotes() != (ratio == 1 ? 1 : 2)
                        || note.augmentationDots() != 0 || note.unbeamedDurationBeats() != 0
                        || note.stemDirection() != stem || note.tiedFromPrevious() || note.boundaryTies() != 0
                        || note.crossStaffBeam() || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0
                        || note.harmonicSemitones() != 0 || note.openStringTouch() != null
                        || (note.articulations() & NoteOrnament.GRACE) != 0) return false;
            }
        }
        float x1 = left + groups.get(13).position() * span;
        float x2 = left + groups.get(14).position() * span;
        float x3 = left + groups.get(15).position() * span;
        float y1 = (float) groups.subList(13, 16).stream().mapToDouble(Onset::top).min().orElseThrow() * height;
        float y2 = (float) groups.subList(13, 16).stream().mapToDouble(Onset::bottom).max().orElseThrow() * height;
        var first = notes.get(groups.get(13).indices().get(0));
        var digit = TupletNumeralOwnership.findOwnedNumeral(gray, width, height, x1, x3, y1, y2, gap, true,
                Float.NaN, Float.NaN, 3, true, false, first, notes, bar, measures);
        if (digit == null || Math.abs((digit.left() + digit.right()) * .5f - x2) > gap * .30f
                || TupletBracketEvidence.bracketArm(gray, width, height, Math.round(x1 - gap * .3f), digit.left() - 2,
                            digit.top(), digit.bottom(), gap * .25f)
                        && TupletBracketEvidence.bracketArm(gray, width, height, digit.right() + 2, Math.round(x3 + gap * .3f),
                            digit.top(), digit.bottom(), gap * .25f)) return false;
        for (int start = 0; start < groups.size(); start += 4) {
            var heads = new ClosedFourDyadBeam.Head[4];
            for (int j = 0; j < heads.length; j++) {
                var onset = groups.get(start + j);
                heads[j] = new ClosedFourDyadBeam.Head(left + onset.position() * span,
                        onset.top() * height, onset.bottom() * height);
            }
            int stem = notes.get(groups.get(start).indices().get(0)).stemDirection();
            if (!ClosedFourDyadBeam.proves(gray, width, height, heads, gap, -stem)) return false;
        }
        return true;
    }

    /**
     * Keep independent held voices out of a moving chord's rhythmic group. The three attack columns
     * themselves remain consecutive: an intervening different-value attack must not be skipped to
     * manufacture a triplet.
     */
    static Onset matching(Onset onset, List<ScoreNoteEvent> notes, ScoreNoteEvent first) {
        return matching(onset, notes, first, false);
    }

    static Onset matching(
            Onset onset, List<ScoreNoteEvent> notes, ScoreNoteEvent first, boolean allowDotted) {
        double value = ScoreNoteTiming.writtenDurationBeats(first);
        if (!Double.isFinite(value) || value <= 0 || value > 1) return null;
        List<Integer> members = new ArrayList<>();
        float top = Float.POSITIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY;
        for (int index : onset.indices()) {
            ScoreNoteEvent n = notes.get(index);
            double written = ScoreNoteTiming.writtenDurationBeats(n);
            if (!Double.isFinite(written)
                    || !sameVoice(first, n)
                    || n.beamCount() != first.beamCount()
                    || n.augmentationDots() != (allowDotted ? first.augmentationDots() : 0)
                    || n.tupletDivisor() != 1
                    || (n.articulations() & NoteOrnament.GRACE) != 0
                    || Math.abs(written - value) > .001) continue;
            members.add(index);
            top = Math.min(top, n.pageY());
            bottom = Math.max(bottom, n.pageY());
        }
        return members.isEmpty()
                ? null
                : new Onset(List.copyOf(members), onset.position(), top, bottom);
    }

    static List<List<Onset>> triples(
            Onset a, Onset b, Onset c, List<ScoreNoteEvent> notes, boolean beamed) {
        List<List<Onset>> result = new ArrayList<>();
        float ab = b.position() - a.position(), bc = c.position() - b.position();
        if (ab <= .012f || bc <= .012f || (beamed && Math.max(ab, bc) > Math.min(ab, bc) * 1.5f))
            return result;
        for (int index : a.indices()) {
            ScoreNoteEvent first = notes.get(index);
            if (beamed && first.beamCount() < 1) continue;
            boolean seen = false;
            for (List<Onset> group : result)
                if (group.get(0).indices().contains(index)) {
                    seen = true;
                    break;
                }
            if (seen) continue;
            Onset aa = matching(a, notes, first),
                    bb = matching(b, notes, first),
                    cc = matching(c, notes, first);
            if (aa != null && bb != null && cc != null) result.add(List.of(aa, bb, cc));
        }
        return result;
    }

    /**
     * Close attacks may belong to separate printed beam groups; an ink gap alone is insufficient.
     */
    static boolean oppositeSingleStem(Onset left, Onset right, List<ScoreNoteEvent> notes) {
        if (left.indices().size() != 1 || right.indices().size() != 1) return false;
        var a = notes.get(left.indices().get(0));
        var b = notes.get(right.indices().get(0));
        return sameVoice(a, b) && a.stemDirection() != 0 && b.stemDirection() == -a.stemDirection()
                && !a.crossStaffBeam() && !b.crossStaffBeam();
    }

    static boolean separateTupletBoundary(
            Onset left,
            Onset right,
            MeasureRegion bar,
            byte[] gray,
            int width,
            int height,
            float gap,
            int maximumGapCount) {
        return SeparateBeamGroups.between(
                gray,
                width,
                height,
                (bar.left() + left.position() * (bar.right() - bar.left())) * width,
                left.top() * height,
                (bar.left() + right.position() * (bar.right() - bar.left())) * width,
                right.top() * height,
                gap,
                maximumGapCount);
    }

    /** Two explicitly labelled six-note groups may be adjacent without a spacing gap. */
    static boolean adjacentTuplet(
            List<Onset> groups,
            List<ScoreNoteEvent> notes,
            int start,
            ScoreNoteEvent first,
            MeasureRegion bar,
            byte[] gray,
            int width,
            int height,
            float gap, int divisor) {
        if (start < 0 || start + divisor > groups.size()) return false;
        float top = Float.MAX_VALUE, bottom = 0, min = Float.MAX_VALUE, max = 0;
        for (int j = 0; j < divisor; j++) {
            Onset onset = matching(groups.get(start + j), notes, first, divisor == 7);
            if (onset == null) return false;
            top = Math.min(top, onset.top() * height);
            bottom = Math.max(bottom, onset.bottom() * height);
            if (j > 0) {
                float d = onset.position() - groups.get(start + j - 1).position();
                min = Math.min(min, d);
                max = Math.max(max, d);
            }
        }
        if (min < .012f || max > min * 1.6f) return false;
        float x1 = (bar.left() + groups.get(start).position() * (bar.right() - bar.left())) * width;
        float x2 =
                (bar.left() + groups.get(start + divisor - 1).position() * (bar.right() - bar.left()))
                        * width;
        if (x2 - x1 < gap * 3 || x2 - x1 > gap * 26) return false;
        Glyph glyph =
                TupletNumeralSearch.findContrastedNumeral(
                        gray, width, height, x1, x2, top, bottom, gap, true, Float.NaN, Float.NaN,
                        divisor);
        return glyph != null;
    }
}
