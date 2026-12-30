// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Resolve the last attack from the barline only when the spatial clock
 * would extend its complete written value into the next measure. */
final class ClosingAttack {
    private ClosingAttack() {}

    static double align(ScorePageInterpretation score, ScoreNoteEvent target,
            List<ScoreNoteEvent> notes, double span, double onset) {
        if (score == null || span < 1.5 || span > 6 || span * 2 != Math.rint(span * 2)
                || target.tupletDivisor() != 1 || target.beamCount() > 2 || target.stemDirection() == 0) return onset;
        double length = ScoreNoteTiming.writtenDurationBeats(target);
        double start = span - length;
        if (!(start >= 0 && onset > start + .0001 && onset <= start + Math.min(.5, .5 * length) + .0001)
                || target.positionInMeasure() * span < start - .16
                || target.positionInMeasure() * span > start + .7 * length || !plain(target)) return onset;
        int bar = target.measureIndex();
        if (bar < 0 || bar >= score.measures().size() || bar == 0 && score.openingPickup()
                || score.measures().get(bar).cadenceQuarterBeats() != 0
                || FreeTimeCadenza.spans(score).containsKey(bar)) return onset;
        for (var n : ScoreNoteTiming.measureNotes(target, score.notes()))
            if (ScoreNoteTiming.grace(n)) return onset;
        if (span == 4 && length == 2 && restAbovePedal(score, target)) return start;
        var next = ScoreNoteTiming.measureVoice(bar + 1, target, score.notes());
        for (var n : next)
            if (n.tiedFromPrevious() && n.staffStep() == target.staffStep()
                    && !internalTie(next, n)) return onset;
        var voice = ScoreNoteTiming.measureVoice(target, notes);
        if (voice.size() > 48 || onset * 8 != Math.rint(onset * 8)) return onset;
        // A tuplet or a separately established shorter value can already fit.
        // Do not feed beatInMeasure back through the duration resolver.
        if (!ScoreNoteTiming.hasIndependentDuration(target, notes)) {
            var groups = ScoreNoteTiming.rhythmGroups(voice);
            if (ScoreRhythmGeometry.implicitDottedTripletDurations(groups, span) != null) return onset;
            double[] repaired = ScoreWrittenDurationRepair.stabilizedDurations(groups, span);
            for (int i = 0; i < groups.size(); i++)
                if (groups.get(i).contains(target) && repaired[i] != length) return onset;
        }
        boolean support = false;
        for (var n : voice) {
            if (n == target) continue;
            double gap = target.positionInMeasure() - n.positionInMeasure();
            if (Math.abs(gap) <= .025) {
                if (!plain(n) || n.stemDirection() != target.stemDirection()
                        || ScoreNoteTiming.writtenDurationBeats(n) != length) return onset;
                support = true;
                continue;
            }
            if (n.stemDirection() * target.stemDirection() < 0) {
                if (length == span) support = true;
                continue;
            }
            if (gap < 0 || ScoreNoteTiming.voiceBeatInMeasure(n, notes, span) >= start - .0001) return onset;
            support = true;
        }
        return support ? start : onset;
    }

    record BracedOnset(double span, double onset) {}

    private record Voice(int bar, int count, int lane) {}

    /** A two-ended tie fixes the last complete value at the written seam.
     * Only resolve notes still using the spatial clock, and move a chord together. */
    static java.util.Map<ScoreNoteEvent, BracedOnset> bracedOnsets(
            List<ScoreNoteEvent> notes, java.util.function.IntToDoubleFunction spans,
            java.util.function.BiPredicate<ScoreNoteEvent, ScoreNoteEvent> ownership) {
        var voices = new java.util.HashMap<Voice, List<ScoreNoteEvent>>();
        for (var note : notes) if (note != null && (note.staffCount() == 2 || note.staffCount() == 3))
            voices.computeIfAbsent(new Voice(note.measureIndex(), note.staffCount(), note.staffIndex()),
                    key -> new java.util.ArrayList<>()).add(note);
        var result = new java.util.IdentityHashMap<ScoreNoteEvent, BracedOnset>();
        for (var next : notes) {
            if (next == null || next.measureIndex() < 1 || !next.tiedFromPrevious() || !seamNote(next) || next.positionInMeasure() > .35f
                    || next.staffCount() < 2 || next.staffCount() > 3
                    || next.staffIndex() < next.staffCount() - 2) continue;
            var after = voices.get(new Voice(next.measureIndex(), next.staffCount(), next.staffIndex()));
            if (after.stream().anyMatch(n -> n != next && (n.positionInMeasure() < next.positionInMeasure() - .018f
                            || Math.abs(n.positionInMeasure() - next.positionInMeasure()) <= .018f
                                    && sameWrittenPitch(n, next) && sameWrittenPitch(next, n)))
                    || ScoreNoteTiming.beatInMeasure(next, notes, (float) spans.applyAsDouble(next.measureIndex()))
                            != 0) continue;
            int earlierCount = 5 - next.staffCount(), bar = next.measureIndex() - 1;
            var before = voices.get(new Voice(bar, earlierCount, next.staffIndex() + earlierCount - next.staffCount()));
            if (before == null || before.size() > 48) continue;
            double last = before.stream().mapToDouble(ScoreNoteEvent::positionInMeasure).max().orElse(-1);
            if (last < .65f) continue;
            var chord = before.stream().filter(n -> last - n.positionInMeasure() <= .018f).toList();
            int matches = 0;
            for (var earlier : chord)
                if (ownership.test(earlier, next) && matchingSeam(earlier, next)) matches++;
            if (matches != 1) continue;

            float span = (float) spans.applyAsDouble(bar);
            var onset = closingChordOnset(before, chord, notes, last, span);
            if (onset != null) for (var head : chord) result.put(head, onset);
        }
        return result;
    }

    /** The next page still has to prove which of these printed shoulders continues. */
    static java.util.Map<ScoreNoteEvent, BracedOnset> bracedPageTails(ScorePageInterpretation score,
            List<MixedStaffBrace.SystemPair> braces, float span) {
        if (braces.isEmpty() || score.measures().size() == 1 && score.openingPickup()) return java.util.Map.of();
        int bar = score.measures().size() - 1;
        if (score.measures().get(bar).cadenceQuarterBeats() != 0) return java.util.Map.of();
        int count = braces.get(braces.size() - 1).staffCount();
        if (count != 2 && count != 3) return java.util.Map.of();
        var notes = score.notes();
        var result = new java.util.IdentityHashMap<ScoreNoteEvent, BracedOnset>();
        for (int hand = count - 2; hand < count; hand++) {
            int lane = hand;
            int clef = lane == count - 1 ? ScoreNoteEvent.CLEF_BASS : ScoreNoteEvent.CLEF_TREBLE;
            var voice = notes.stream().filter(n ->
                    n.measureIndex() == bar && n.staffCount() == count && n.staffIndex() == lane).toList();
            if (voice.isEmpty() || voice.size() > 48) continue;
            double last = voice.stream().mapToDouble(ScoreNoteEvent::positionInMeasure).max().orElse(-1);
            if (last < .65f) continue;
            var chord = voice.stream().filter(n -> last - n.positionInMeasure() <= .018f).toList();
            if (chord.stream().anyMatch(n -> n.clefBottomDiatonic() != clef
                        || n.harmonicSemitones() != 0 || n.openStringTouch() != null || (n.boundaryTies() & 3) != 0)
                    || chord.stream().noneMatch(n -> (n.boundaryTies() & 12) != 0)) continue;
            var onset = closingChordOnset(voice, chord, notes, last, span);
            if (onset != null) for (var head : chord) result.put(head, onset);
        }
        return result;
    }

    private static BracedOnset closingChordOnset(List<ScoreNoteEvent> voice, List<ScoreNoteEvent> chord,
            List<ScoreNoteEvent> notes, double last, float span) {
        var first = chord.get(0);
        double duration = ScoreNoteTiming.writtenDurationBeats(first);
        double start = span - duration;
        if (span < 1.5 || span > 6 || span * 2 != Math.rint(span * 2) || start < 0
                || !spatialChord(chord, notes, span, duration, start)) return null;
        for (var earlier : voice) {
            if (last - earlier.positionInMeasure() <= .018f) continue;
            double beat = ScoreNoteTiming.beatInMeasure(earlier, notes, span);
            double length = ScoreNoteTiming.resolvedWrittenDurationBeats(earlier, notes, span);
            if (ScoreNoteTiming.grace(earlier) || beat + length > start + .0001) return null;
        }
        for (var other : ScoreNoteTiming.measureNotes(first, notes)) {
            if (other.staffIndex() == first.staffIndex() || Math.abs(other.positionInMeasure() - last) > .018f)
                continue;
            double beat = ScoreNoteTiming.beatInMeasure(other, notes, span);
            if (Math.abs(beat - start) > .0001) return null;
        }
        return new BracedOnset(span, start);
    }

    private static boolean spatialChord(List<ScoreNoteEvent> chord, List<ScoreNoteEvent> notes,
            float span, double duration, double start) {
        for (var head : chord) {
            double actual = ScoreNoteTiming.beatInMeasure(head, notes, span);
            if (!seamNote(head) || head.tiedFromPrevious()
                    || AcceptedClock.find(head, notes, span) != null
                    || ScoreNoteTiming.resolvedWrittenDurationBeats(head, notes, span) != duration
                    || actual != ScoreNoteTiming.beatInMeasure(head, span)
                    || actual <= start + .0001 || actual > start + Math.min(.5, .5 * duration) + .0001)
                return false;
        }
        return true;
    }

    private static boolean seamNote(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                && (note.boundaryTies() & ~15) == 0 && !note.crossStaffBeam() && note.tupletDivisor() == 1
                && !ScoreNoteTiming.grace(note) && NoteOrnament.tremoloBeams(note.articulations()) == 0
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0;
    }

    private static boolean matchingSeam(ScoreNoteEvent earlier, ScoreNoteEvent later) {
        int outgoing = earlier.boundaryTies(), incoming = later.boundaryTies();
        if ((outgoing | incoming) == 0) return sameWrittenPitch(earlier, later);
        if ((outgoing & 3) != 0 || (incoming & 12) != 0 || ((outgoing >> 2) & incoming) == 0)
            return false;
        // The page join already checked the sounding pitch and carried the inferred accidental.
        return sameWrittenPitch(earlier, later)
                || earlier.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && sameWrittenPitch(earlier.withWrittenAccidental(later.writtenAccidental()), later);
    }

    private static boolean sameWrittenPitch(ScoreNoteEvent earlier, ScoreNoteEvent later) {
        return earlier.diatonicPitchIdentity() == later.diatonicPitchIdentity()
                && earlier.octaveShift() == later.octaveShift()
                && earlier.harmonicSemitones() == 0 && later.harmonicSemitones() == 0
                && earlier.openStringTouch() == null && later.openStringTouch() == null
                && (earlier.writtenAccidental() == later.writtenAccidental()
                        || later.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
    }

    // A sustained lower voice can inherit the upper half rest at the same column.
    // The upper voice then fills the bar exactly, even if it ties into the next bar.
    private static boolean restAbovePedal(ScorePageInterpretation score, ScoreNoteEvent target) {
        var voice = ScoreNoteTiming.measureVoice(target, score.notes());
        if (voice.size() != 2 || target.stemDirection() != 1 || target.unbeamedDurationBeats() != 2
                || target.augmentationDots() != 0 || target.beamCount() != 0) return false;
        var lower = voice.get(0) == target ? voice.get(1) : voice.get(0);
        if (!lower.tiedFromPrevious() || lower.stemDirection() != 0 || lower.staffStep() >= target.staffStep()
                || lower.positionInMeasure() > .25 || lower.leadingRestBeats() != 2
                || lower.followingRestBeats() != 0 || lower.crossStaffBeam() || lower.tupletDivisor() != 1
                || lower.beamCount() != 0 || lower.unbeamedDurationBeats() != 4 || lower.augmentationDots() != 0)
            return false;
        boolean found = false;
        for (var r : score.rests()) {
            if (r.measureIndex() != target.measureIndex() || r.staffIndex() != target.staffIndex()) continue;
            if (found || r.staffCount() != target.staffCount() || r.durationBeats() != 2
                    || r.pageY() >= target.pageY()
                    || Math.abs(r.positionInMeasure() - lower.positionInMeasure()) > .04) return false;
            found = true;
        }
        return found;
    }

    // An internal tie in the next bar cannot extend the preceding bar's chord.
    // Retain the veto for a seam tie or an uncertain predecessor in another voice.
    private static boolean internalTie(List<ScoreNoteEvent> next, ScoreNoteEvent end) {
        if (end.stemDirection() == 0 || end.boundaryTies() != 0
                || end.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(end)) return false;
        for (var start : next)
            if (start.staffStep() == end.staffStep() && start.stemDirection() == end.stemDirection()
                    && start.diatonicPitchIdentity() == end.diatonicPitchIdentity()
                    && start.octaveShift() == end.octaveShift()
                    && start.writtenAccidental() == end.writtenAccidental()
                    && start.positionInMeasure() + ScoreNoteTiming.SAME_ONSET_POSITION < end.positionInMeasure()
                    && plain(start)) return true;
        return false;
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.tupletDivisor() == 1 && !n.crossStaffBeam()
                && !ScoreNoteTiming.grace(n) && NoteOrnament.tremoloBeams(n.articulations()) == 0
                && n.followingRestBeats() == 0 && n.leadingRestBeats() == 0;
    }
}
