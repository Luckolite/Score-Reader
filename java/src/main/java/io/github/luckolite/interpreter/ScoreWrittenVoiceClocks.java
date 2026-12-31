// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.ScoreNoteTiming.OpeningBassClock;
import io.github.luckolite.interpreter.ScoreNoteTiming.OpeningDupleClock;
import io.github.luckolite.interpreter.ScoreNoteTiming.RhythmGroup;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static io.github.luckolite.interpreter.ScoreNoteTiming.CROSS_STAFF_ONSET_POSITION;
import static io.github.luckolite.interpreter.ScoreNoteTiming.LEARNED_INSET_TOLERANCE;
import static io.github.luckolite.interpreter.ScoreNoteTiming.MAX_LEARNABLE_MEASURE_INSET;
import static io.github.luckolite.interpreter.ScoreNoteTiming.MAX_ORDINARY_MEASURE_INSET;
import static io.github.luckolite.interpreter.ScoreNoteTiming.SAME_ONSET_POSITION;

/** Printed rhythmic agreement between voices at openings, attacks, and closing rests. */
final class ScoreWrittenVoiceClocks {
    private ScoreWrittenVoiceClocks() {}

    /** A separately stemmed lower voice can fill the bar under a printed tied tremolo. */
    static double onsetUnderHeldTremolo(
            ScoreNoteEvent target, List<ScoreNoteEvent> voice, double beats) {
        if (voice.size() < 3 || !Double.isFinite(beats) || voice.get(0).positionInMeasure() > .22f)
            return Double.NaN;
        ScoreNoteEvent held = null;
        for (var note : voice) {
            if (note.positionInMeasure() > voice.get(0).positionInMeasure() + .045f) break;
            if (note.tiedFromPrevious() && note.stemDirection() == 0
                    && NoteOrnament.tremoloBeams(note.articulations()) > 0
                    && Math.abs(ScoreNoteTiming.advanceDurationBeats(note) - beats) < .001) {
                if (held != null) return Double.NaN;
                held = note;
            }
        }
        if (held == null || held.leadingRestBeats() != 0 || held.followingRestBeats() != 0)
            return Double.NaN;
        double total = 0, onset = target.equals(held) ? 0 : Double.NaN;
        float previous = -1;
        for (var note : voice) {
            if (note == held) continue;
            if (note.stemDirection() >= 0 || note.staffStep() >= held.staffStep()
                    || note.crossStaffBeam() || ScoreNoteTiming.grace(note) || note.tiedFromPrevious()
                    || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0
                    || note.positionInMeasure() - previous <= SAME_ONSET_POSITION)
                return Double.NaN;
            double duration = ScoreNoteTiming.advanceDurationBeats(note);
            if (!Double.isFinite(duration) || duration <= 0) return Double.NaN;
            if (note.equals(target)) onset = total;
            total += duration;
            previous = note.positionInMeasure();
        }
        return Math.abs(total - beats) < .001 ? onset : Double.NaN;
    }

    /** The up-stem chords fill four beats while a down-stem eighth run
     * occupies the last two. The first eighth may be offset to clear a hollow head. */
    private static double movingBassUnderChords(ScoreNoteEvent target, List<ScoreNoteEvent> voice) {
        int tail = voice.size() - 4;
        var moving = voice.get(tail);
        if (voice.get(0).positionInMeasure() > MAX_LEARNABLE_MEASURE_INSET
                || moving.positionInMeasure() < .40f || moving.positionInMeasure() > .62f
                || moving.beamCount() != 1 || moving.stemDirection() != -1
                || voice.get(tail - 1).unbeamedDurationBeats() != 2) return Double.NaN;

        double onset = Double.NaN;
        int beat = 0;
        for (int start = 0, end; start < tail; start = end) {
            var first = voice.get(start);
            float x = first.positionInMeasure();
            if (start > 0) {
                float gap = x - voice.get(start - 1).positionInMeasure();
                if (gap < .12f || gap > .32f) return Double.NaN;
            }
            boolean hold = first.unbeamedDurationBeats() == 2;
            if (beat > 2 || hold && beat == 0 || !hold && beat == 2) return Double.NaN;
            int up = 0, dots = 0;
            end = start;
            while (end < tail && voice.get(end).positionInMeasure() - x <= SAME_ONSET_POSITION) {
                var note = voice.get(end++);
                if (!plainBassOwner(note) || note.beamCount() != 0
                        || note.unbeamedDurationBeats() != (hold ? 2 : 1)
                        || note.augmentationDots() > (hold && beat == 1 ? 1 : 0)
                        || note.stemDirection() < 0 && beat != 0) return Double.NaN;
                if (note.stemDirection() == 1) up++;
                dots += note.augmentationDots();
                if (note.equals(target)) onset = beat;
            }
            if (up == 0 || end - start < 2) return Double.NaN;
            if (hold) {
                if (end != tail || up != end - start || beat == 1 && dots != end - start) return Double.NaN;
                float offset = moving.positionInMeasure() - x;
                if (beat == 2 ? offset > .10f : offset < .10f || offset > .32f) return Double.NaN;
            }
            beat++;
        }
        for (int i = tail; i < voice.size(); i++) {
            var note = voice.get(i);
            if (!plainBassOwner(note) || note.stemDirection() != -1 || note.beamCount() != 1
                    || note.augmentationDots() != 0 || note.unbeamedDurationBeats() != 0) return Double.NaN;
            if (i > tail) {
                float gap = note.positionInMeasure() - voice.get(i - 1).positionInMeasure();
                if (gap < .05f || gap > .19f) return Double.NaN;
            }
            if (note.equals(target)) onset = 2 + (i - tail) * .5;
        }
        return onset;
    }

    private static boolean plainBassOwner(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !note.crossStaffBeam() && !ScoreNoteTiming.grace(note) && note.tupletDivisor() == 1
                && note.tupletNormalNotes() == 1 && NoteOrnament.tremoloBeams(note.articulations()) == 0
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0;
    }

    // A dotted opening and its closing attack can span the bar above a shorter
    // sequence of chords. Prove both lanes before placing a missing entrance rest.
    private static double chordsUnderDottedHold(ScoreNoteEvent target, List<ScoreNoteEvent> voice) {
        var first = voice.get(0);
        int stem = first.stemDirection();
        if (stem == 0 || first.augmentationDots() != 1 || first.unbeamedDurationBeats() != 1
                || first.positionInMeasure() > .18f) return Double.NaN;
        var groups = ScoreNoteTiming.rhythmGroups(voice);
        if (groups.size() < 5) return Double.NaN;
        int close = 1;
        while (close < groups.size() && groups.get(close).notes.get(0).stemDirection() == -stem)
            close++;
        if (close < 4 || close == groups.size()) return Double.NaN;
        double start = groups.get(0).position, width = groups.get(close).position - start;
        if (!(width >= .52 && width <= .9)) return Double.NaN;
        // A release can have its own spacing, especially under syllables.
        double release = groups.get(close).position;
        if (release >= 1) return Double.NaN;
        // A leading rest assigned to the held chord would overfill its complete voice.
        // The final rest of the opposing chords must confirm the shorter inner span.
        boolean displaced = first.leadingRestBeats() == .5 && groups.get(0).notes.size() > 1
                && groups.get(0).notes.stream().allMatch(n -> n.leadingRestBeats() == .5)
                && groups.get(close - 1).notes.stream().allMatch(n -> n.followingRestBeats() == .5);
        double moving = .5, melody = 0, onset = Double.NaN;
        for (int i = 0; i < groups.size(); i++) {
            var group = groups.get(i);
            boolean chord = i > 0 && i < close;
            double at = chord ? moving : melody;
            var lead = group.notes.get(0);
            double length = ScoreNoteTiming.writtenDurationBeats(lead);
            if (chord && (group.notes.size() < 2 || group.notes.stream()
                    .noneMatch(n -> n.staffStep() != lead.staffStep()))) return Double.NaN;
            if (i > close) {
                double offset = (group.position - release) / (1 - release);
                if (Math.abs(offset - (at - 1.5) * 2) > .24) return Double.NaN;
            } else if (Math.abs((group.position - start) * 1.5 / width - at) > .18) return Double.NaN;
            for (var n : group.notes) {
                if (!Float.isFinite(n.positionInMeasure()) || n.stemDirection() != (chord ? -stem : stem) || n.crossStaffBeam()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || ScoreNoteTiming.grace(n) || n.tupletDivisor() != 1 || n.tupletNormalNotes() != 1
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0
                        || n.leadingRestBeats() != 0 && !(i == 0 && displaced)
                                && (i != 1 || displaced || n.leadingRestBeats() != at)
                        || n.followingRestBeats() != 0 && (i != close - 1 || n.followingRestBeats() != 2 - at - length)
                        || n.augmentationDots() != (i == 0 ? 1 : 0)
                        || ScoreNoteTiming.writtenDurationBeats(n) != length) return Double.NaN;
                if (target.equals(n)) onset = at;
            }
            if (chord) moving += length;
            else melody += length;
        }
        return melody == 2 && (moving == 1.5 || moving == 2) ? onset : Double.NaN;
    }

    // Do not let uncertain stemless ink above a complete voice move its clock.
    // Each lower attack must have its own stem, a full written quarter and
    // regular spacing. Keep the upper evidence for its independent review.
    static double separateQuarterLine(ScoreNoteEvent target, List<ScoreNoteEvent> voice, double beats) {
        if (target.staffCount() != 1 || target.stemDirection() != -1 || beats < 3 || beats > 6
                || voice.size() < beats + 2 || voice.size() > beats * 2) return Double.NaN;
        int count = 0, lowUpper = Integer.MAX_VALUE, highLower = Integer.MIN_VALUE;
        double onset = Double.NaN;
        float first = 0, last = 0, shortest = 1, longest = 0;
        for (var n : voice) {
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.beamCount() != 0 || n.augmentationDots() != 0
                    || n.unbeamedDurationBeats() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.tupletDivisor() != 1 || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.articulations() != 0) return Double.NaN;
            if (n.stemDirection() == 0) {
                lowUpper = Math.min(lowUpper,n.staffStep());
                continue;
            }
            if (n.stemDirection() != -1) return Double.NaN;
            highLower = Math.max(highLower,n.staffStep());
            float x = n.positionInMeasure();
            if (count == 0) first = x;
            else {
                shortest = Math.min(shortest,x-last);
                longest = Math.max(longest,x-last);
            }
            if (n == target) onset = count;
            last = x;
            count++;
        }
        if (count != beats || lowUpper-highLower < 4 || first > .24f || last < .68f
                || shortest * beats < .55f || longest > 1.55f * shortest
                || Math.abs(voice.get(0).positionInMeasure()-first) > .045f) return Double.NaN;
        return onset;
    }

    // Offset noteheads inside a held chord can start a second voice at the same
    // pulse. Require the beamed chords and the hold to reach the same next beat.
    private static double insetChordOnset(ScoreNoteEvent target, List<ScoreNoteEvent> voice) {
        var first = voice.get(0);
        int stem = first.stemDirection();
        if (stem == 0 || first.beamCount() != 0 || first.augmentationDots() != 0
                || first.unbeamedDurationBeats() != 1 || first.positionInMeasure() > .16f)
            return Double.NaN;
        var groups = ScoreNoteTiming.rhythmGroups(voice);
        if (groups.size() < 4) return Double.NaN;
        var opening = groups.get(0);
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (var note : opening.notes) {
            if (!plainBassOwner(note) || note.stemDirection() != stem || note.beamCount() != 0
                    || note.augmentationDots() != 0 || note.unbeamedDurationBeats() != 1) return Double.NaN;
            low = Math.min(low, note.staffStep());
            high = Math.max(high, note.staffStep());
        }
        float start = groups.get(1).position;
        if (high <= low || start - opening.position < .04f || start - opening.position > .13f)
            return Double.NaN;
        double onset = opening.contains(target) ? 0 : Double.NaN;
        double pulse = 0;
        for (int i = 1; i < groups.size(); i++) {
            var group = groups.get(i);
            if (pulse == 1) {
                if (group.position < .43f || group.position > .68f) return Double.NaN;
                int owners = 0;
                for (var note : group.notes) {
                    if (note.stemDirection() != -stem) continue;
                    if (!plainBassOwner(note) || note.beamCount() != 0
                            || note.augmentationDots() != 0 || note.unbeamedDurationBeats() != 1)
                        return Double.NaN;
                    owners++;
                    if (target.equals(note)) onset = 1;
                }
                return owners >= 2 ? onset : Double.NaN;
            }
            int beams = group.notes.get(0).beamCount();
            if (beams < 1 || beams > 2 || group.notes.size() < 2
                    || Math.abs(group.position - start - pulse * .5) > .085) return Double.NaN;
            for (var note : group.notes) {
                if (!plainBassOwner(note) || note.stemDirection() != -stem
                        || note.beamCount() != beams || note.augmentationDots() != 0
                        || i == 1 && (note.staffStep() <= low || note.staffStep() >= high))
                    return Double.NaN;
                if (target.equals(note)) onset = pulse;
            }
            pulse += beams == 1 ? .5 : .25;
            if (pulse > 1) return Double.NaN;
        }
        return Double.NaN;
    }

    // Resolve each stem direction on its own clock. A rest in one line can
    // coincide with a sustained note in the other, even in a single staff.
    static double restLedParallelOnset(ScoreNoteEvent target, List<ScoreNoteEvent> voice, double beats) {
        if (voice.size() < 5 || voice.size() > 32 || voice.get(0).leadingRestBeats() != 0)
            return Double.NaN;
        int up = 0, down = 1, column = 0;
        double result = Double.NaN;
        for (int i = 0; i < voice.size();) {
            float x = voice.get(i).positionInMeasure();
            boolean top = false, bottom = false;
            boolean owner = false;
            do {
                var note = voice.get(i++);
                if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || note.crossStaffBeam() || note.tupletDivisor() != 1 || note.augmentationDots() != 0
                        || note.beamCount() != 0 || note.followingRestBeats() != 0 || ScoreNoteTiming.grace(note)
                        || note.positionInMeasure() < x || NoteOrnament.tremoloBeams(note.articulations()) != 0)
                    return Double.NaN;
                owner |= note == target;
                if (note.stemDirection() == 1 && note.unbeamedDurationBeats() == 2 && note.leadingRestBeats() == 0) {
                    top = true;
                } else if (note.stemDirection() == -1 && note.unbeamedDurationBeats() == 1) {
                    int before = down == 1 ? 1 : 0;
                    if (note.leadingRestBeats() != before) return Double.NaN;
                    bottom = true;
                } else return Double.NaN;
            } while (i < voice.size() && voice.get(i).positionInMeasure() - x <= SAME_ONSET_POSITION);
            if (i < voice.size() && voice.get(i).positionInMeasure() - x < .06f) return Double.NaN;
            if (top != (column == up) || bottom != (column == down)) return Double.NaN;
            if (owner) result = column;
            if (top) up += 2;
            if (bottom) down++;
            column++;
        }
        return column == beats && up == beats && down == beats ? result : Double.NaN;
    }

    // Two stemless holds can force the adjacent moving half to the far side
    // of its downstem. Both written voices must independently fill the bar.
    private static double displacedHalfUnderWholes(ScoreNoteEvent target, List<ScoreNoteEvent> voice) {
        var a = voice.get(0);
        var b = voice.get(1);
        var lower = a.staffStep() < b.staffStep() ? a : b;
        var upper = lower == a ? b : a;
        var first = voice.get(2);
        var last = voice.get(3);
        float dx = first.positionInMeasure() - lower.positionInMeasure();
        if (a.positionInMeasure() > .14f
                || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > SAME_ONSET_POSITION
                || dx <= SAME_ONSET_POSITION || dx > .09f
                || Math.abs(last.positionInMeasure() - (.5f + .5f * a.positionInMeasure())) > .075f
                || upper.staffStep() - lower.staffStep() != 2 || lower.staffStep() - first.staffStep() != 1
                || last.staffStep() >= lower.staffStep()
                || !(upper.pageY() < lower.pageY() && lower.pageY() < first.pageY())) return Double.NaN;
        for (var n : voice) {
            boolean held = n == a || n == b;
            if (n.stemDirection() != (held ? 0 : -1) || !fullBarHold(n, held ? 4 : 2)
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.augmentationDots() != 0
                    || n.tupletDivisor() != 1 || NoteOrnament.tremoloBeams(n.articulations()) != 0)
                return Double.NaN;
        }
        return last.equals(target) ? 2 : voice.contains(target) ? 0 : Double.NaN;
    }

    // A rest printed opposite a stemless whole can be attached to either
    // column. Require a complete independent, single-stem moving line and
    // count the opening silence once, even when both anchors carry it.
    private static double restUnderWhole(ScoreNoteEvent target, List<ScoreNoteEvent> voice) {
        if (voice.size() < 3 || voice.size() > 8 || target.staffCount() != 2) return Double.NaN;
        var held = voice.get(0);
        var first = voice.get(1);
        int stem = first.stemDirection();
        if (held.stemDirection() != 0 || stem == 0 || held.beamCount() != 0
                || held.unbeamedDurationBeats() != 4 || held.augmentationDots() != 0
                || held.positionInMeasure() > .14f || held.leadingRestBeats() + held.followingRestBeats() > .5f
                || held.followingRestBeats() > 0 && first.leadingRestBeats() != .5f
                || Math.max(first.leadingRestBeats(), held.leadingRestBeats()) != .5f)
            return Double.NaN;
        float last = held.positionInMeasure();
        double beat = .5, result = target == held ? 0 : Double.NaN;
        for (var n : voice) {
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return Double.NaN;
            if (n == held) continue;
            if (n.stemDirection() != stem || (n.staffStep() - held.staffStep()) * stem <= 0
                    || n.beamCount() > 1 || n.augmentationDots() > 1 || n.followingRestBeats() != 0
                    || n.leadingRestBeats() != 0 && (n != first || n.leadingRestBeats() != .5f)
                    || n.positionInMeasure() - last < .055f || Math.abs(n.positionInMeasure() - beat / 4) > .15)
                return Double.NaN;
            double duration = ScoreNoteTiming.writtenDurationBeats(n);
            if (duration < .5 || duration * 2 != Math.rint(duration * 2)) return Double.NaN;
            if (n == target) result = beat;
            beat += duration;
            last = n.positionInMeasure();
        }
        return beat == 4 ? result : Double.NaN;
    }

    // A down-stem half chord displaces the lower member of a second
    // to the left. The split is horizontal only when both earlier
    // voices independently close at the same half-bar boundary.
    private static boolean displacedClosingHalf(ScoreNoteEvent member, List<ScoreNoteEvent> row) {
        if (member.staffCount() != 2 || member.unbeamedDurationBeats() != 2
                || row.size() < 6 || row.size() > 14 || member.positionInMeasure() < .32f) return false;
        ScoreNoteEvent target = null;
        for (var n : row) if (n.stemDirection() == 0) {
            if (target != null) return false;
            target = n;
        }
        if (target == null || member.positionInMeasure() < target.positionInMeasure()
                || target.unbeamedDurationBeats() != 2 || target.positionInMeasure() < .32f
                || target.positionInMeasure() > .58f) return false;

        boolean lower = false, second = false, closing = false;
        float start = row.get(0).positionInMeasure(), end = row.get(row.size() - 1).positionInMeasure();
        float offset = end - target.positionInMeasure();
        if (start > .15f || offset < .023f || offset > .075f) return false;
        int heldStep = Integer.MIN_VALUE;
        double beat = 0;
        float previous = -1;
        for (var n : row) {
            if (!plainBassOwner(n) || n.augmentationDots() != 0 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0) return false;
            float x = n.positionInMeasure();
            if (n == target) {
                closing = true;
            } else if (closing) {
                if (end - x > .012f || n.stemDirection() != -1 || n.beamCount() != 0
                        || n.unbeamedDurationBeats() != 2 || n.staffStep() == target.staffStep()) return false;
                lower |= n.staffStep() < target.staffStep() && n.pageY() > target.pageY();
                second |= n.staffStep() == target.staffStep() + 1 && n.pageY() < target.pageY();
            } else if (n.stemDirection() == -1) {
                if (heldStep != Integer.MIN_VALUE || n.beamCount() != 0 || n.unbeamedDurationBeats() != 2
                        || x - start > .015f) return false;
                heldStep = n.staffStep();
            } else {
                if (n.stemDirection() != 1 || n.beamCount() > 1 || x - previous < .05f
                        || Math.abs(x - start - beat / 4) > .08 || target.positionInMeasure() - x < .065f)
                    return false;
                previous = x;
                beat += ScoreNoteTiming.writtenDurationBeats(n);
            }
        }
        if (!lower || !second || beat != 2 || heldStep == Integer.MIN_VALUE) return false;
        for (var n : row) if (n.stemDirection() == 1 && n.staffStep() <= heldStep) return false;
        return true;
    }

    static double onsetBesideHold(ScoreNoteEvent target, List<ScoreNoteEvent> voice, double beats) {
        if (target.staffCount() >= 2 && beats == 4) {
            if (voice.size() == 4) {
                double half = displacedHalfUnderWholes(target, voice);
                if (Double.isFinite(half)) return half;
            }
            if (displacedClosingHalf(target, voice)) return 2;
            double rest = restUnderWhole(target, voice);
            if (Double.isFinite(rest)) return rest;
            double onset = restLedParallelOnset(target, voice, beats);
            if (Double.isFinite(onset)) return onset;
        }
        if (beats == 2 && voice.size() >= 8) {
            double onset = voice.get(0).augmentationDots() == 0
                    ? insetChordOnset(target, voice) : chordsUnderDottedHold(target, voice);
            if (Double.isFinite(onset)) return onset;
        }
        if (beats == 4 && target.staffCount() == 2 && target.staffIndex() == 1
                && voice.size() >= 8 && voice.size() <= 18) {
            double onset = movingBassUnderChords(target, voice);
            if (Double.isFinite(onset)) return onset;
        }
        if (beats == 3 && target.staffCount() == 2 && target.staffIndex() == 1
                && (voice.size() == 4 || voice.size() == 5)) {
            double onset = displacedHalfDyadOnset(target, voice);
            if (Double.isFinite(onset)) return onset;
        }
        double line = separateQuarterLine(target, voice, beats);
        if (Double.isFinite(line)) return line;
        return onsetBesideFullBarHold(target, voice, beats);
    }

    /** A filled quarter and the upper half of an opposed dyad share a pitch and attack.
     * Engraving moves the hollow oval right to keep the two heads legible. */
    private static double displacedHalfDyadOnset(ScoreNoteEvent target, List<ScoreNoteEvent> voice) {
        var opening = voice.get(0);
        var moving = voice.get(1);
        var a = voice.get(2);
        var b = voice.get(3);
        var upper = a.staffStep() > b.staffStep() ? a : b;
        var lower = upper == a ? b : a;
        float displacement = upper.positionInMeasure() - moving.positionInMeasure();
        if (opening.positionInMeasure() > MAX_LEARNABLE_MEASURE_INSET
                || moving.positionInMeasure() - opening.positionInMeasure() <= displacement * 1.5f
                || displacement <= SAME_ONSET_POSITION || displacement > .13f
                || Math.abs(upper.positionInMeasure() - 1f / 3) > .12f
                || Math.abs(upper.positionInMeasure() - lower.positionInMeasure()) > SAME_ONSET_POSITION
                || upper.diatonicPitchIdentity() != moving.diatonicPitchIdentity()
                || upper.writtenAccidental() != moving.writtenAccidental()
                || Math.abs(upper.pageY() - moving.pageY()) > .003f
                || upper.staffStep() - lower.staffStep() < 2 || upper.pageY() >= lower.pageY())
            return Double.NaN;
        for (var n : voice) {
            boolean held = n == upper || n == lower;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n) || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.tiedFromPrevious() || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.beamCount() != 0 || n.augmentationDots() != 0
                    || n.stemDirection() != (held ? -1 : 1)
                    || ScoreNoteTiming.advanceDurationBeats(n) != (held ? 2 : 1)) return Double.NaN;
        }
        if (voice.size() == 5) {
            var last = voice.get(4);
            if (last.positionInMeasure() - upper.positionInMeasure() < .20f
                    || Math.abs(last.positionInMeasure() - 2f / 3) > .18f) return Double.NaN;
            if (last == target) return 2;
        }
        return target == opening ? 0 : 1;
    }

    /** A full written moving voice can start beside a laterally displaced held note. */
    static double onsetBesideFullBarHold(
            ScoreNoteEvent target, List<ScoreNoteEvent> voice, double beats) {
        // A grace can displace the opening hold whether or not it continues a tie.
        boolean shortTail = voice.size() == 4 && beats == 3;
        if (!shortTail && (voice.size() < 5 || !Double.isFinite(beats))) return Double.NaN;
        boolean quarterLine = beats == 4 && voice.size() == 5;
        ScoreNoteEvent held = null;
        for (var note : voice) {
            if (note.positionInMeasure() > (shortTail ? .24f : quarterLine ? .18f : .12f)) break;
            if (fullBarHold(note, beats)) {
                if (quarterLine && note.positionInMeasure() > .12f && note.stemDirection() != 0)
                    return Double.NaN;
                held = note;
                break;
            }
        }
        if (held == null) return Double.NaN;
        var moving = new ArrayList<ScoreNoteEvent>();
        // A whole has no stem to oppose. Confirm its independent voice from the
        // repeated chord shafts, pitch separation and complete written bar instead.
        boolean whole = held.stemDirection() == 0;
        int stem = -held.stemDirection();
        boolean targetHeld = false;
        for (var note : voice) {
            if (note.stemDirection() == held.stemDirection()
                    && Math.abs(note.positionInMeasure() - held.positionInMeasure()) <= SAME_ONSET_POSITION
                    && fullBarHold(note, beats)) {
                if (whole && note != held) return Double.NaN;
                targetHeld |= note.equals(target);
                continue;
            }
            if (whole) {
                if (stem == 0) stem = note.stemDirection();
                if (stem == 0 || (note.staffStep() - held.staffStep()) * stem <= 0
                        || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || NoteOrnament.tremoloBeams(note.articulations()) != 0) return Double.NaN;
            }
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.stemDirection() != stem
                    || note.tupletDivisor() != 1 || note.crossStaffBeam() || ScoreNoteTiming.grace(note)
                    || note.followingRestBeats() != 0)
                return Double.NaN;
            moving.add(note);
        }
        var attacks = ScoreWrittenAttackClock.buildRhythmGroups(moving);
        if (attacks.isEmpty()) return Double.NaN;
        // A rest assigned to the moving voice advances it once, independently
        // of the sustained chord. Demand agreement within every attack.
        double lead = moving.get(0).leadingRestBeats();
        if (lead != 0 && (whole || shortTail || !(lead > 0 && lead < beats))) return Double.NaN;
        for (int i = 0; i < attacks.size(); i++) {
            var attack = attacks.get(i);
            if (lead > 0 && (attack.notes.size() < 2 || attack.notes.get(0).beamCount() == 0))
                return Double.NaN;
            for (var member : attack.notes)
                if (member.leadingRestBeats() != (i == 0 ? lead : 0)) return Double.NaN;
        }
        if (whole && quarterLine) {
            // One complete line of equally spaced quarters can move over a
            // stemless whole. A missing member of a mixed chord run cannot.
            if (attacks.size() != 4 || Math.abs(held.positionInMeasure() - attacks.get(0).position) > .03f)
                return Double.NaN;
            float first = attacks.get(0).position;
            float pulse = (attacks.get(3).position - first) / 3;
            if (pulse < .17f || pulse > .30f) return Double.NaN;
            for (int i = 0; i < 4; i++) {
                var attack = attacks.get(i);
                var note = attack.notes.get(0);
                if (attack.notes.size() != 1 || note.beamCount() != 0 || note.augmentationDots() != 0
                        || note.unbeamedDurationBeats() != 1 || note.tupletNormalNotes() != 1
                        || Math.abs(attack.position - first - pulse * i) > pulse * .18f)
                    return Double.NaN;
            }
        } else if (whole) {
            if (attacks.size() < 4) return Double.NaN;
            for (var attack : attacks)
                if (attack.notes.stream().noneMatch(n -> n.staffStep() != attack.notes.get(0).staffStep()))
                    return Double.NaN;
        } else if (shortTail) {
            if (held.stemDirection() != 1 || attacks.size() != 3
                    || !held.tiedFromPrevious() && (held.unbeamedDurationBeats() != 2
                            || held.augmentationDots() != 1 || held.tupletDivisor() != 1)
                    || Math.abs(held.positionInMeasure() - attacks.get(0).position) > SAME_ONSET_POSITION
                    || moving.get(0).staffStep() >= held.staffStep() || moving.get(0).beamCount() != 0
                    || moving.get(1).beamCount() != 1 || moving.get(2).beamCount() != 1
                    || uniformLiteralDuration(attacks.get(0)) != 2
                    || uniformLiteralDuration(attacks.get(1)) != .5
                    || uniformLiteralDuration(attacks.get(2)) != .5) return Double.NaN;
        } else if (attacks.size() < 4
                || attacks.stream().filter(a -> a.notes.get(0).beamCount() > 0).count() < 3)
            return Double.NaN;
        double onset = targetHeld ? 0 : Double.NaN;
        double time = lead, weights = 0;
        double[] steps = new double[attacks.size() - 1];
        for (int i = 0; i < attacks.size(); i++) {
            var attack = attacks.get(i);
            double duration = uniformLiteralDuration(attack);
            if (!(duration > 0)) return Double.NaN;
            if (attack.contains(target)) onset = time;
            time += duration;
            if (i < steps.length) {
                steps[i] = Math.sqrt(duration);
                weights += steps[i];
            }
        }
        if (Math.abs(time - beats) > .001) return Double.NaN;
        double first = attacks.get(0).position;
        double last = attacks.get(attacks.size() - 1).position;
        // Engravers compress longer values. Compare relative spacing without requiring it
        // to scale linearly with duration; the printed values already fix the beat total.
        double pulse = (last - first) / weights;
        double typical = (last - first) / steps.length;
        double tailWeight = Math.sqrt(uniformLiteralDuration(attacks.get(attacks.size() - 1)));
        double opening = first - held.positionInMeasure();
        double expectedLead = pulse * Math.sqrt(lead);
        if (!(pulse > 0) || (lead == 0
                ? Math.abs(opening) > typical * (whole ? .72 : .68)
                : !(opening >= expectedLead * .6 && opening <= expectedLead * 1.6))
                || 1 - last > Math.max(typical, pulse * tailWeight) * 1.5) return Double.NaN;
        int wideGaps = 0;
        for (int i = 0; i < steps.length; i++) {
            double distance = attacks.get(i + 1).position - attacks.get(i).position;
            double expected = steps[i] * pulse;
            double lower = i == 0 ? .60 : .70;
            double upper = i == 0 && held.positionInMeasure() > first ? 1.60 : 1.30;
            if (distance < expected * lower || distance > expected * 1.75) return Double.NaN;
            if (distance > expected * upper && ++wideGaps > 1) return Double.NaN;
        }
        return onset;
    }

    private static boolean fullBarHold(ScoreNoteEvent note, double beats) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && !ScoreNoteTiming.grace(note)
                && (note.stemDirection() != 0
                        || note.unbeamedDurationBeats() == 4 && note.augmentationDots() == 0
                                && note.tupletDivisor() == 1 && note.visualSize() == ScoreNoteEvent.VisualSize.FULL)
                && note.beamCount() == 0 && !note.crossStaffBeam()
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0
                && Math.abs(ScoreNoteTiming.writtenDurationBeats(note) - beats) <= .001;
    }

    /** One printed head can own an independent unbeamed flag and an opposing double beam. */
    static boolean sharedOpeningFlagCandidate(ScoreNoteEvent note) {
        return note != null && note.staffIndex() == 0 && note.staffCount() == 2
                && note.stemDirection() == 1 && note.beamCount() == 0
                && note.unbeamedDurationBeats() == .5f && note.augmentationDots() == 0
                && note.tupletDivisor() == 1 && !note.crossStaffBeam()
                && note.leadingRestBeats() == 0 && note.positionInMeasure() <= .20f;
    }

    static boolean sharedOpeningFlagDuration(ScoreNoteEvent note, List<ScoreNoteEvent> voice) {
        if (!sharedOpeningFlagCandidate(note)) return false;
        for (var other : voice) {
            if (other.measureIndex() == note.measureIndex() && other.staffIndex() == note.staffIndex()
                    && other.positionInMeasure() == note.positionInMeasure() && other.pageY() == note.pageY()
                    && other.staffStep() == note.staffStep() && other.writtenAccidental() == note.writtenAccidental()
                    && other.stemDirection() == -1 && other.beamCount() == 2
                    && other.augmentationDots() == 0 && other.tupletDivisor() == 1 && !other.crossStaffBeam())
                return true;
        }
        return false;
    }

    static boolean uncachedIndependentDuration(
            ScoreNoteEvent note, List<ScoreNoteEvent> notes) {
        if (sharedOpeningFlagDuration(note, notes)) return true;
        if (note.beamCount() > 0 && hasRepeatedDottedVoice(ScoreNoteTiming.rhythmGroups(notes))) return true;
        // Explicitly different tuplet values at one attack prove parallel rhythms.
        // The faster attack clock must not shorten the other voice's written value.
        for (ScoreNoteEvent other : notes)
            if (other.measureIndex() == note.measureIndex()
                    && other.staffIndex() == note.staffIndex()
                    && other.staffCount() == note.staffCount()
                    && Math.abs(other.positionInMeasure() - note.positionInMeasure())
                            <= SAME_ONSET_POSITION
                    && (other.tupletDivisor() != note.tupletDivisor()
                            || other.tupletNormalNotes() != note.tupletNormalNotes())) return true;
        if (note.beamCount() != 0 || note.unbeamedDurationBeats() < 1) return false;
        for (ScoreNoteEvent a : notes) {
            if (a.measureIndex() != note.measureIndex()
                    || a.staffIndex() != note.staffIndex()
                    || a.staffCount() != note.staffCount()
                    || a.beamCount() != 0
                    || a.unbeamedDurationBeats() < 1) continue;
            for (ScoreNoteEvent b : notes)
                if (b.measureIndex() == a.measureIndex()
                        && b.staffIndex() == a.staffIndex()
                        && b.staffCount() == a.staffCount()
                        && b.beamCount() > 0
                        && independentVoiceOnset(a, b, notes)
                        && ScoreNoteTiming.advanceDurationBeats(b) < ScoreNoteTiming.advanceDurationBeats(a)) return true;
        }
        return false;
    }

    /** Repeated coincident dotted/shorter values prove two beamed rhythms, rather than
     * one isolated missing chord dot. Keep the existing dense-onset spacing guard. */
    private static boolean hasRepeatedDottedVoice(List<RhythmGroup> groups) {
        int mixed = 0, opposed = 0;
        List<ScoreNoteEvent> voice = new ArrayList<>();
        for (RhythmGroup group : groups) voice.addAll(group.notes);
        for (RhythmGroup group : groups) {
            boolean different = false, counterChord = false;
            for (ScoreNoteEvent dotted : group.notes) {
                if (dotted.beamCount() == 0 || dotted.augmentationDots() == 0) continue;
                int counterEighths = 0, lowerHeads = 0;
                boolean upperDottedSixteenth = dotted.stemDirection() == 1
                        && dotted.beamCount() == 2 && dotted.augmentationDots() == 1;
                for (ScoreNoteEvent moving : group.notes) {
                    boolean lower = upperDottedSixteenth && dotted.staffStep() > moving.staffStep();
                    boolean shorter = moving.beamCount() > 0 && moving.augmentationDots() == 0
                            && ScoreNoteTiming.advanceDurationBeats(moving)
                                    < ScoreNoteTiming.advanceDurationBeats(dotted);
                    if (!(lower || shorter) || !independentVoiceOnset(dotted, moving, voice)) continue;
                    if (lower) {
                        lowerHeads++;
                        if (moving.stemDirection() == -1 && moving.beamCount() == 1
                                && moving.augmentationDots() == 0) counterEighths++;
                    }
                    different |= shorter;
                }
                counterChord |= counterEighths >= 2 && counterEighths == lowerHeads;
            }
            if (different) mixed++;
            if (counterChord) opposed++;
            if (mixed >= 2 || opposed >= 2) return true;
        }
        return mixed == 1 && closedDottedCounterline(groups);
    }

    // A single dotted onset can prove two independent voices when the
    // faster line keeps a uniform pulse and every slower attack lands on it.
    static boolean closedDottedCounterline(List<RhythmGroup> groups) {
        if (groups.size() < 4) return false;
        int slowStem = 0, attacks = 0, unknown = 0;
        double remaining = 0, pulse = 0;
        for (var group : groups) {
            if (group.notes.size() > 2) return false;
            ScoreNoteEvent fast = null, slow = null;
            for (var n : group.notes) {
                if (n.staffCount() != 1 || n.crossStaffBeam() || n.beamCount() == 0
                        || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return false;
                if (n.augmentationDots() == 1 && n.stemDirection() != 0 && slowStem == 0)
                    slowStem = n.stemDirection();
            }
            if (slowStem == 0) return false;
            for (var n : group.notes) {
                if (n.stemDirection() == slowStem) slow = n;
                else {
                    if (n.augmentationDots() != 0 || fast != null) return false;
                    if (n.stemDirection() == 0 && (group.notes.size() != 1 || ++unknown > 1)) return false;
                    fast = n;
                }
            }
            if (fast == null) return false;
            double length = ScoreNoteTiming.advanceDurationBeats(fast);
            if (pulse == 0) pulse = length;
            if (!(pulse > 0) || pulse != length) return false;
            if (slow != null) {
                if (remaining != 0 || (fast.staffStep() - slow.staffStep()) * slowStem >= 0) return false;
                remaining = ScoreNoteTiming.advanceDurationBeats(slow);
                attacks++;
            }
            remaining -= pulse;
            if (remaining < 0) return false;
        }
        return remaining == 0 && attacks >= 2;
    }


    // When the same tremolo stroke belongs to a held note and a shorter
    // chord member, the longer clock can explain the space before the next
    // attack. Require both the printed position and exact bar closure.
    private static double openingTremoloSpan(List<RhythmGroup> groups, double beats) {
        var first = groups.get(0);
        if (first.notes.size() < 2 || first.position > .12f) return 0;
        for (var held : first.notes) {
            if (held.staffCount() != 1 || held.stemDirection() == 0 || held.unbeamedDurationBeats() != 2
                    || held.augmentationDots() != 1 || NoteOrnament.tremoloBeams(held.articulations()) != 1
                    || Math.abs(groups.get(1).position * beats - 3) > .25) continue;
            for (var peer : first.notes)
                if (peer != held && peer.stemDirection() == held.stemDirection()
                        && peer.unbeamedDurationBeats() == 1 && peer.augmentationDots() == 1
                        && NoteOrnament.tremoloBeams(peer.articulations()) == 1) return 3;
        }
        return 0;
    }

    // A dotted quarter displaced by its own dot and an opposing second may
    // share the first attack of a group of three eighths. Accept only a
    // unique match that closes the written bar without moving the ink.
    private static double[] displacedDottedPulse(List<RhythmGroup> groups, double beats) {
        if (groups.size() < 5 || beats < 3 || beats % 1.5 != 0) return null;
        int shared = -1;
        for (int i = 1; i + 3 < groups.size(); i++) {
            var g = groups.get(i);
            if (g.notes.size() != 1) continue;
            var hold = g.notes.get(0);
            if (hold.staffCount() != 1 || hold.beamCount() != 0 || hold.unbeamedDurationBeats() != 1
                    || hold.augmentationDots() != 1 || hold.stemDirection() == 0 || hold.tupletDivisor() != 1
                    || groups.get(i - 1).writtenDuration() != 1.5) continue;
            var first = groups.get(i + 1);
            float offset = first.position - g.position;
            float span = groups.get(i + 3).position - first.position;
            if (offset <= 0 || offset > .55f*span || offset > .5f*(g.position - groups.get(i - 1).position)
                    || first.notes.size() != 1 || Math.abs(hold.staffStep() - first.notes.get(0).staffStep()) != 1)
                continue;
            boolean run = true;
            for (int j = i + 1; j <= i + 3; j++)
                for (var n : groups.get(j).notes)
                    if (n.beamCount() != 1 || n.stemDirection() != -hold.stemDirection()
                            || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()) run = false;
            if (!run) continue;
            if (shared >= 0) return null;
            shared = i;
        }
        double opening = shared < 0 ? openingTremoloSpan(groups, beats) : 0;
        if (shared < 0 && opening == 0 || ScoreRhythmGeometry.leadingRest(groups) > 0) return null;
        double[] advances = new double[groups.size()];
        double total = 0;
        for (int i = 0; i < groups.size(); i++) {
            var group = groups.get(i);
            if (ScoreRhythmGeometry.followingRest(group) > 0 || group.hasTuplet()) return null;
            if (i == shared) {
                if (total % 1.5 != 0) return null;
            } else {
                advances[i] = i == 0 && opening > 0 ? opening : group.writtenDuration();
                total += advances[i];
            }
        }
        return Math.abs(total - beats) < .001 ? advances : null;
    }


    /** Sounding length belongs to each voice. The shortest coincident value advances
     * the moving attack clock only when every symbol/rest exactly fills this meter. */
    static double[] parallelWrittenClock(List<RhythmGroup> groups, double beats) {
        if (!Double.isFinite(beats)) return null;
        double[] displaced = displacedDottedPulse(groups, beats);
        if (displaced != null) return displaced;
        if (!hasRepeatedDottedVoice(groups)) return null;
        double[] result = new double[groups.size()];
        double total = ScoreRhythmGeometry.leadingRest(groups);
        for (int i = 0; i < groups.size(); i++) {
            double shortest = Double.POSITIVE_INFINITY;
            for (ScoreNoteEvent note : groups.get(i).notes)
                shortest = Math.min(shortest, ScoreNoteTiming.advanceDurationBeats(note));
            if (!Double.isFinite(shortest) || shortest <= 0) return null;
            result[i] = shortest;
            total += shortest + ScoreRhythmGeometry.followingRest(groups.get(i));
        }
        return Math.abs(total - beats) < .001 ? result : null;
    }

    /** In a dense passage, the fixed onset tolerance can span successive attacks.
     * A mixed-value pair must be closer than half the ordinary attack spacing. */
    private static boolean independentVoiceOnset(
            ScoreNoteEvent a, ScoreNoteEvent b, List<ScoreNoteEvent> notes) {
        float distance = Math.abs(a.positionInMeasure() - b.positionInMeasure());
        if (distance > SAME_ONSET_POSITION) return false;
        if (distance < .00001f) return true;
        List<Float> positions = new ArrayList<>();
        for (ScoreNoteEvent n : notes)
            if (n.measureIndex() == a.measureIndex()
                    && n.staffIndex() == a.staffIndex()
                    && n.staffCount() == a.staffCount()
                    && !ScoreNoteTiming.grace(n)) positions.add(n.positionInMeasure());
        positions.sort(Float::compare);
        List<Float> gaps = new ArrayList<>();
        for (int i = 1; i < positions.size(); i++) {
            float gap = positions.get(i) - positions.get(i - 1);
            if (gap > .00001f) gaps.add(gap);
        }
        if (gaps.size() < 7) return true;
        gaps.sort(Float::compare);
        // Weight gaps by horizontal span so several slightly offset chord heads
        // cannot outvote the spaces between their actual attacks.
        float span = 0;
        for (float gap : gaps) span += gap;
        float accumulated = 0, ordinary = gaps.get(gaps.size() - 1);
        for (float gap : gaps) {
            accumulated += gap;
            if (accumulated >= span * .5f) {
                ordinary = gap;
                break;
            }
        }
        return distance < ordinary * .5f;
    }

    /** Matching explicit closing silence on every stave proves a shorter written bar.
     * Its engraving may fill a nominal full-bar width, so positions cannot add beats. */
    static boolean sharedShortRestRhythm(
            ScoreNoteEvent target,
            List<ScoreNoteEvent> notes,
            List<RhythmGroup> groups,
            double beats) {
        if (target.staffCount() < 2 || !Double.isFinite(beats) || groups.isEmpty()) return false;
        double span = ScoreRhythmGeometry.restBoundedSpan(groups);
        if (Double.isNaN(span)) return sharedTerminalChordClock(target, notes, groups, beats);
        if (!Double.isFinite(span) || span <= 0 || span >= beats - .03125) return false;
        for (int staff = 0; staff < target.staffCount(); staff++)
            if (staff != target.staffIndex()) {
                var voice = new ArrayList<ScoreNoteEvent>();
                for (ScoreNoteEvent note : notes)
                    if (note.measureIndex() == target.measureIndex()
                            && note.staffIndex() == staff
                            && note.staffCount() == target.staffCount()
                            && !ScoreNoteTiming.grace(note)) voice.add(note);
                var opposite = ScoreNoteTiming.rhythmGroups(voice);
                if (target.staffCount() == 2 && sharedRestPrefix(groups, opposite, beats)) return true;
                double other = ScoreRhythmGeometry.restBoundedSpan(opposite);
                if (!Double.isFinite(other) || Math.abs(other - span) >= .03125) return false;
            }
        return true;
    }

    // Both hands can share successive chords and rests until only one
    // sounds the closing subdivision. Keep the shorter line literal when
    // the other supplies that final attack and closes the bar exactly.
    private static boolean sharedRestPrefix(List<RhythmGroup> groups, List<RhythmGroup> other, double beats) {
        if (groups.size() < 2 || other.size() != groups.size() + 1
                || ScoreRhythmGeometry.leadingRest(groups) != ScoreRhythmGeometry.leadingRest(other)
                || !ScoreRhythmGeometry.completePrintedRestRhythm(other, beats)) return false;
        for (int i = 0; i < groups.size(); i++) {
            var a = groups.get(i);
            var b = other.get(i);
            double duration = a.writtenDuration();
            double rest = ScoreRhythmGeometry.followingRest(a);
            if (a.notes.size() < 2 || b.notes.size() < 2 || Math.abs(a.position - b.position) > .025
                    || duration != b.writtenDuration() || rest <= 0 || rest != ScoreRhythmGeometry.followingRest(b))
                return false;
            for (var col : List.of(a, b)) for (var n : col.notes) {
                if (n.crossStaffBeam() || n.tupletDivisor() != 1 || n.tiedFromPrevious() || n.boundaryTies() != 0
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.followingRestBeats() != rest || ScoreNoteTiming.writtenDurationBeats(n) != duration)
                    return false;
            }
        }
        var last = other.get(groups.size());
        return last.position > other.get(groups.size() - 1).position + .07
                && Double.isFinite(uniformLiteralDuration(last));
    }

    /** A literal rest sequence and an adjacent attack sequence can prove the same chord clock.
     * Allow a longer nominal meter when the two written timelines independently agree. */
    private static boolean sharedTerminalChordClock(
            ScoreNoteEvent target,
            List<ScoreNoteEvent> notes,
            List<RhythmGroup> groups,
            double beats) {
        if (target.staffCount() != 2 || !terminalClockLane(groups)) return false;
        ScoreNoteEvent opposite = null;
        for (ScoreNoteEvent note : ScoreNoteTiming.measureNotes(target, notes)) {
            if (note.staffIndex() != target.staffIndex() && !ScoreNoteTiming.grace(note)) {
                opposite = note;
                break;
            }
        }
        if (opposite == null) return false;
        List<RhythmGroup> other = ScoreNoteTiming.rhythmGroups(ScoreNoteTiming.measureVoice(opposite, notes));
        if (!terminalClockLane(other) || (groups.size() == 1) == (other.size() == 1)) return false;
        List<RhythmGroup> rested = groups.size() == 1 ? groups : other;
        List<RhythmGroup> moving = groups.size() == 1 ? other : groups;
        RhythmGroup restAnchor = rested.get(0);
        RhythmGroup terminal = moving.get(moving.size() - 1);
        if (Math.abs(restAnchor.position - terminal.position) > CROSS_STAFF_ONSET_POSITION)
            return false;
        double anchorDuration = uniformLiteralDuration(restAnchor);
        double terminalDuration = uniformLiteralDuration(terminal);
        if (!Double.isFinite(anchorDuration)
                || !Double.isFinite(terminalDuration)
                || Math.abs(anchorDuration - terminalDuration) >= .001)
            return false;
        double arrival = 0;
        for (int i = 0; i < moving.size() - 1; i++) arrival += uniformLiteralDuration(moving.get(i));
        double span = arrival + terminalDuration;
        return Double.isFinite(arrival)
                && Math.abs(arrival - ScoreRhythmGeometry.leadingRest(rested)) < .001
                && span < beats - .03125
                && ScoreRhythmGeometry.completeWrittenRhythm(moving, span);
    }

    private static boolean terminalClockLane(List<RhythmGroup> groups) {
        return groups.size() == 1
                ? ScoreRhythmGeometry.leadingRest(groups) > 0
                : groups.size() >= 3 && groups.get(0).position <= MAX_ORDINARY_MEASURE_INSET
                        && ScoreRhythmGeometry.leadingRest(groups) == 0;
    }

    static double uniformLiteralDuration(RhythmGroup group) {
        double duration = group.writtenDuration();
        if (!Double.isFinite(duration) || duration <= 0) return Double.NaN;
        for (ScoreNoteEvent note : group.notes) {
            double written = ScoreNoteTiming.writtenDurationBeats(note);
            if (ScoreNoteTiming.grace(note) || note.crossStaffBeam() || note.followingRestBeats() != 0
                    || !Double.isFinite(written) || Math.abs(written - duration) >= .001)
                return Double.NaN;
        }
        return duration;
    }

    /** Finest written subdivision in one staff/measure, capped at the ordinary 16th-note grid. */
    static double rhythmicGrid(List<ScoreNoteEvent> voice) {
        double grid = .25;
        double minimum = .0625;
        if (voice == null) return grid;
        for (ScoreNoteEvent note : voice) {
            if (note.tupletDivisor() == 3 || note.tupletDivisor() == 6)
                grid = Math.min(grid, 1.0 / 12.0);
            if (note.tupletDivisor() == 5) {
                grid = Math.min(grid, 1.0 / 20.0);
                minimum = Math.min(minimum, 1.0 / 20.0);
            }
            if (note.tupletDivisor() == 7) {
                grid = Math.min(grid, 1.0 / 28.0);
                minimum = 1.0 / 28.0;
            }
            double written = ScoreNoteTiming.advanceDurationBeats(note);
            if (Double.isFinite(written))
                grid =
                        Math.min(
                                grid,
                                ScoreRhythmGeometry.rhythmicBeamCount(note) <= 0
                                        ? .25
                                        : 1.0 / (1 << ScoreRhythmGeometry.rhythmicBeamCount(note)));
        }
        return Math.max(minimum, grid);
    }

    static boolean startsAtBarline(
            ScoreNoteEvent target,
            List<ScoreNoteEvent> allNotes,
            List<RhythmGroup> groups,
            double[] durations,
            double beatsPerMeasure,
            float correctedFirstPosition) {
        if (groups.isEmpty()) return false;
        // A fully written measure cannot also contain a leading rest without overflowing.
        if (ScoreRhythmGeometry.fillsMeasure(durations, beatsPerMeasure)) return true;

        float learnedInset = ScoreNoteTiming.learnedLeadingInset(target, allNotes);
        float ordinaryLimit = MAX_ORDINARY_MEASURE_INSET;
        if (Float.isFinite(learnedInset) && learnedInset <= MAX_LEARNABLE_MEASURE_INSET)
            ordinaryLimit = Math.max(ordinaryLimit, learnedInset + LEARNED_INSET_TOLERANCE);
        return correctedFirstPosition <= ordinaryLimit
                || target.staffCount() >= 3 && correctedFirstPosition <= MAX_ORDINARY_MEASURE_INSET + LEARNED_INSET_TOLERANCE
                && adjacentDownbeat(allNotes, groups, beatsPerMeasure);
    }

    private static boolean adjacentDownbeat(
            List<ScoreNoteEvent> allNotes, List<RhythmGroup> groups, double beatsPerMeasure) {
        // An early attack recovered elsewhere can lower the page-wide padding
        // estimate. A complete neighboring part can prove the local downbeat.
        if (groups.size() < 3 || groups.get(0).notes.size() != 1) return false;
        var first = groups.get(0).notes.get(0);
        if (!literalOpeningAttack(first) || ScoreNoteTiming.writtenDurationBeats(first) != 1) return false;
        for (var n : ScoreNoteTiming.measureNotes(first, allNotes)) {
            if (Math.abs(first.staffIndex() - n.staffIndex()) != 1
                    || Math.abs(first.positionInMeasure() - n.positionInMeasure()) > SAME_ONSET_POSITION
                    || ScoreNoteTiming.writtenDurationBeats(n) != 1) continue;
            var part = ScoreNoteTiming.measureVoice(n, allNotes);
            if (part.size() < 3 || part.get(0) != n) continue;
            float last = -1;
            double written = 0;
            for (var note : part) {
                if (!literalOpeningAttack(note) || note.positionInMeasure() - last <= CROSS_STAFF_ONSET_POSITION) {
                    written = 0;
                    break;
                }
                written += ScoreNoteTiming.writtenDurationBeats(note);
                last = note.positionInMeasure();
            }
            if (written == beatsPerMeasure) return true;
        }
        return false;
    }

    private static boolean literalOpeningAttack(ScoreNoteEvent note) {
        return note.boundaryTies() == 0 && regularOpeningAttack(note);
    }

    private static boolean regularOpeningAttack(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !ScoreNoteTiming.grace(note) && !note.crossStaffBeam() && !note.tiedFromPrevious()
                && note.leadingRestBeats() == 0
                && note.followingRestBeats() == 0 && note.augmentationDots() == 0
                && note.tupletDivisor() == 1 && note.tupletNormalNotes() == 1
                && Float.isFinite(note.positionInMeasure());
    }

    /** A dense written bass line can span the whole image of an unrecognized opening meter. */
    static OpeningBassClock openingBassClock(ScorePageInterpretation score) {
        if (score.firstMeasureNumber() > 1 || score.openingPickup() || score.measures().isEmpty()
                || score.measures().get(0).cadenceQuarterBeats() != 0
                || score.meterChanges().stream().anyMatch(meter -> meter.measureIndex() == 0)
                || score.rests().stream().anyMatch(rest -> rest.measureIndex() == 0
                        && (rest.staffIndex() != 0 || rest.staffCount() != 2))) return null;
        var upper = new ArrayList<ScoreNoteEvent>();
        var lower = new ArrayList<ScoreNoteEvent>();
        for (var note : score.notes()) {
            if (note.measureIndex() != 0) continue;
            if (note.staffCount() != 2) return null;
            if (note.staffIndex() == 0) {
                upper.add(note);
                continue;
            }
            if (note.staffIndex() != 1 || !literalOpeningAttack(note)
                    || note.stemDirection() != -1 || note.beamCount() != 3
                    || ScoreNoteTiming.writtenDurationBeats(note) != .125) return null;
            lower.add(note);
        }
        if (lower.size() < 12) return null;
        lower.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        double first = lower.get(0).positionInMeasure();
        double last = lower.get(lower.size() - 1).positionInMeasure();
        double step = (last - first) / (lower.size() - 1);
        if (first < 0 || last > 1 || step <= 0 || first > 1.3 * step || 1 - last > 1.3 * step)
            return null;
        for (int i = 1; i < lower.size(); i++) {
            double gap = lower.get(i).positionInMeasure() - lower.get(i - 1).positionInMeasure();
            if (gap < .80 * step || gap > 1.20 * step) return null;
        }

        // Independent upper-staff columns confirm two consecutive sixteenth pulses.
        // A shared beam count in the bass alone cannot prove consecutive slots.
        double tolerance = .25 * step;
        double fourthSlot = lower.get(4).positionInMeasure();
        if (score.rests().stream().anyMatch(rest -> rest.measureIndex() == 0
                && rest.staffIndex() == 0 && rest.positionInMeasure() >= first - tolerance
                && rest.positionInMeasure() <= fourthSlot + tolerance)) return null;
        var anchors = upper.stream()
                .filter(note -> note.positionInMeasure() >= first - tolerance
                        && note.positionInMeasure() <= fourthSlot + tolerance)
                .sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure))
                .toList();
        if (anchors.size() != 3 || anchors.get(0).stemDirection() == 0
                || anchors.get(0).stemDirection() != anchors.get(1).stemDirection()) return null;
        for (int i = 0; i < anchors.size(); i++) {
            var anchor = anchors.get(i);
            if (!literalOpeningAttack(anchor)
                    || Math.abs(anchor.positionInMeasure() - lower.get(2 * i).positionInMeasure())
                            > tolerance
                    || (i < 2 && ScoreNoteTiming.writtenDurationBeats(anchor) != .25)) return null;
        }

        var beats = new java.util.IdentityHashMap<ScoreNoteEvent, Double>();
        for (int i = 0; i < lower.size(); i++) beats.put(lower.get(i), i * .125);
        return new OpeningBassClock(beats, lower.size() * .125);
    }

    /** Printed 2/4 can align both opening staves even when its header shifts the playable edge. */
    static OpeningDupleClock openingDupleClock(ScorePageInterpretation score) {
        if (score.firstMeasureNumber() > 1 || score.measures().isEmpty()
                || !score.meterChanges().contains(new ScoreMeterChange(0, 2, 4))
                || score.rests().stream().anyMatch(rest -> rest.measureIndex() == 0)) return null;
        var upper = new ArrayList<ScoreNoteEvent>();
        var lower = new ArrayList<ScoreNoteEvent>();
        for (var note : score.notes()) {
            if (note.measureIndex() != 0) continue;
            if (note.staffCount() != 2 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || ScoreNoteTiming.grace(note) || note.crossStaffBeam() || note.tiedFromPrevious()
                    || note.leadingRestBeats() > 0 || note.followingRestBeats() > 0) return null;
            (note.staffIndex() == 0 ? upper : lower).add(note);
        }
        Comparator<ScoreNoteEvent> byPosition = Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure);
        upper.sort(byPosition);
        lower.sort(byPosition);
        var a = ScoreWrittenAttackClock.buildRhythmGroups(upper);
        var b = ScoreWrittenAttackClock.buildRhythmGroups(lower);
        if (a.isEmpty() || a.size() != b.size() || a.size() > 2) return null;
        var first = a.get(0);
        var otherFirst = b.get(0);
        if (first.notes.size() < 2 || otherFirst.notes.size() < 2) return null;
        double separation = Math.abs(first.position - otherFirst.position);
        double pickup = Double.NaN;
        if (a.size() == 1) {
            if (separation > .025f || first.position < .30f || first.position > .72f
                    || !(uniformLiteralDuration(first) == .5 && supportsEighthPickup(otherFirst)
                            || uniformLiteralDuration(otherFirst) == .5 && supportsEighthPickup(first))
                    || !narrowOpeningBar(score.measures())) return null;
            pickup = .5;
        } else {
            var second = a.get(1);
            var otherSecond = b.get(1);
            if (separation > .085f || Math.max(first.position, otherFirst.position) > .40f
                    || Math.min(second.position, otherSecond.position) < .58f
                    || Math.max(second.position, otherSecond.position) > .86f
                    || Math.abs(second.position - otherSecond.position) > .045f) return null;
            boolean lowerClock = uniformLiteralDuration(otherFirst) == 1 && uniformLiteralDuration(otherSecond) == 1;
            boolean upperClock = uniformLiteralDuration(first) == 1 && uniformLiteralDuration(second) == 1;
            if (!(lowerClock && hasQuarterChord(first) && hasQuarterChord(second)
                    || upperClock && hasQuarterChord(otherFirst) && hasQuarterChord(otherSecond))) return null;
        }
        var beats = new java.util.IdentityHashMap<ScoreNoteEvent, Double>();
        for (int attack = 0; attack < a.size(); attack++) {
            for (var note : a.get(attack).notes) beats.put(note, (double) attack);
            for (var note : b.get(attack).notes) beats.put(note, (double) attack);
        }
        return new OpeningDupleClock(beats, pickup);
    }

    /** The complete bass half-note voice fixes the written pulse after a long printed header. */
    static java.util.Map<ScoreNoteEvent, Double> openingCommonTimeClock(ScorePageInterpretation score) {
        if (score.firstMeasureNumber() > 1 || score.openingPickup() || score.measures().isEmpty()
                || !score.meterChanges().contains(new ScoreMeterChange(0, 4, 4))
                || score.rests().stream().anyMatch(rest -> rest.measureIndex() == 0)) return java.util.Map.of();

        var upper = new ArrayList<ScoreNoteEvent>();
        var bass = new ArrayList<ScoreNoteEvent>();
        for (var note : score.notes()) {
            if (note.measureIndex() != 0) continue;
            // A boundary hint without a proved tie does not move a first-bar attack.
            if (!regularOpeningAttack(note) || note.staffCount() != 2
                    || note.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                    || note.stemDirection() < 0 || note.beamCount() != 0) return java.util.Map.of();
            (note.staffIndex() == 0 ? upper : bass).add(note);
        }
        if (upper.size() != 6 || bass.size() != 2
                || bass.stream().anyMatch(note -> ScoreNoteTiming.writtenDurationBeats(note) != 2 || note.stemDirection() != 1))
            return java.util.Map.of();

        var order = Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure);
        upper.sort(order);
        bass.sort(order);
        var attacks = ScoreWrittenAttackClock.buildRhythmGroups(upper);
        if (attacks.size() != 3 || attacks.stream().anyMatch(group -> group.notes.size() != 2
                || group.notes.stream().noneMatch(note -> note.stemDirection() == 1))) return java.util.Map.of();
        var first = attacks.get(0);
        var middle = attacks.get(1);
        var last = attacks.get(2);
        double left = middle.position - first.position, right = last.position - middle.position;
        if (first.position < .16 || first.position > .43 || last.position < .60
                || Math.abs(first.position - bass.get(0).positionInMeasure()) > .035
                || Math.abs(last.position - bass.get(1).positionInMeasure()) > .035
                || Math.min(left, right) < .12 || Math.max(left, right) > 1.35 * Math.min(left, right)
                || uniformLiteralDuration(first) != 1 || uniformLiteralDuration(middle) != 1
                || last.notes.stream().noneMatch(note -> ScoreNoteTiming.writtenDurationBeats(note) == 2)
                || last.notes.stream().anyMatch(note -> ScoreNoteTiming.writtenDurationBeats(note) != 1
                        && ScoreNoteTiming.writtenDurationBeats(note) != 2)) return java.util.Map.of();

        var onsets = new java.util.IdentityHashMap<ScoreNoteEvent, Double>();
        for (int i = 0; i < attacks.size(); i++)
            for (var note : attacks.get(i).notes) onsets.put(note, (double) i);
        return onsets;
    }

    private static boolean supportsEighthPickup(RhythmGroup chord) {
        boolean flagged = false;
        for (var note : chord.notes) {
            double duration = ScoreNoteTiming.writtenDurationBeats(note);
            if (duration == .5) flagged = true;
            else if (duration != 1 || note.stemDirection() != 0 || note.beamCount() != 0) return false;
        }
        return flagged;
    }

    private static boolean hasQuarterChord(RhythmGroup chord) {
        long quarters = chord.notes.stream().filter(note -> ScoreNoteTiming.writtenDurationBeats(note) == 1).count();
        return quarters >= 2 && quarters * 3 >= chord.notes.size() * 2;
    }

    private static boolean narrowOpeningBar(List<MeasureRegion> measures) {
        if (measures.size() < 3) return false;
        var first = measures.get(0);
        var next = measures.get(1);
        var following = measures.get(2);
        float firstWidth = first.right() - first.left();
        float tolerance = (first.bottom() - first.top()) * .20f;
        return first.right() < next.left() && next.right() < following.left()
                && Math.abs(first.top() - next.top()) < tolerance
                && Math.abs(first.top() - following.top()) < tolerance
                && firstWidth <= Math.min(next.right() - next.left(), following.right() - following.left()) * .50f;
    }

    // A mixed first beat can be flattened by equal spacing elsewhere in a damaged
    // ensemble part. Protect only this stem group, leaving the estimates for the
    // rest of the bar alone. The ordinary clock must leave a full beat available.
    static double mixedOpeningOnset(ScoreNoteEvent target, List<ScoreNoteEvent> notes, double beats) {
        if (target.staffCount() < 3 || target.stemDirection() == 0
                || target.beamCount() < 1 || target.beamCount() > 2
                || !Double.isFinite(beats) || beats < 2 || target.positionInMeasure() * beats >= 1)
            return Double.NaN;
        List<ScoreNoteEvent> voice = ScoreNoteTiming.measureVoice(target, notes);
        if (voice.size() < 4) return Double.NaN;
        var first = voice.get(0);
        var next = voice.get(3);
        if (first.positionInMeasure() * beats > .25
                || Math.abs((next.positionInMeasure() - first.positionInMeasure()) * beats - 1) > .125
                || next.stemDirection() == target.stemDirection() || next.leadingRestBeats() != 0)
            return Double.NaN;
        double separation = next.positionInMeasure() - voice.get(2).positionInMeasure();
        if (separation <= Math.max(voice.get(1).positionInMeasure() - first.positionInMeasure(),
                voice.get(2).positionInMeasure() - voice.get(1).positionInMeasure())) return Double.NaN;
        double onset = Double.NaN, elapsed = 0;
        for (int i = 0; i < 3; i++) {
            var note = voice.get(i);
            if (voice.get(i + 1).positionInMeasure() - note.positionInMeasure() <= SAME_ONSET_POSITION
                    || note.beamCount() < 1 || note.beamCount() > 2
                    || note.stemDirection() != target.stemDirection()
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.tupletDivisor() != 1
                    || note.augmentationDots() != 0 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.compactOpening() || note.crossStaffBeam() || note.leadingRestBeats() != 0
                    || note.followingRestBeats() != 0 || note.tiedFromPrevious() || note.boundaryTies() != 0)
                return Double.NaN;
            if (note.equals(target)) onset = elapsed;
            elapsed += ScoreNoteTiming.writtenDurationBeats(note);
        }
        if (elapsed != 1 || !Double.isFinite(onset)
                || ScoreNoteTiming.voiceBeatInMeasure(first, notes, beats) != 0) return Double.NaN;
        double boundary = ScoreNoteTiming.voiceBeatInMeasure(next, notes, beats);
        if (boundary < 1 || boundary > 1.25
                || ScoreCrossStaffAttackClock.alignedCrossStaffOnset(first, notes, beats, 0) != 0)
            return Double.NaN;
        double aligned = ScoreCrossStaffAttackClock.alignedCrossStaffOnset(next, notes, beats, boundary);
        return aligned >= 1 && aligned <= 1.25 ? onset : Double.NaN;
    }
}
