// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Resolves independently printed shoulders only at actual adjacent-page boundaries. */
final class ScoreBoundaryTies {
    private ScoreBoundaryTies() {}

    private static final class SharpOrder {
        private static final int[] VALUES = {3, 0, 4, 1, 5, 2, 6};
    }

    private static final class FlatOrder {
        private static final int[] VALUES = {6, 2, 5, 1, 4, 0, 3};
    }

    private record Match(int current, int earlier, int accidental) {}

    static List<ScoreNoteEvent> resolve(
            List<ScoreNoteEvent> notes, List<ScoreKeyChange> keys, List<Integer> boundaries) {
        return resolve(notes, keys, boundaries, null);
    }

    static List<ScoreNoteEvent> resolve(
            List<ScoreNoteEvent> notes, List<ScoreKeyChange> keys, List<Integer> boundaries,
            Map<Integer, Integer> sounding) {
        return resolve(notes, keys, boundaries, sounding, java.util.Set.of());
    }

    static List<ScoreNoteEvent> resolve(
            List<ScoreNoteEvent> notes, List<ScoreKeyChange> keys, List<Integer> boundaries,
            Map<Integer, Integer> sounding,
            java.util.Set<Integer> detached) {
        return resolve(notes, keys, boundaries, sounding, detached, Map.of());
    }

    static List<ScoreNoteEvent> resolve(
            List<ScoreNoteEvent> notes, List<ScoreKeyChange> keys, List<Integer> boundaries,
            Map<Integer, Integer> sounding,
            java.util.Set<Integer> detached, Map<Integer, List<MixedStaffBrace.SystemPair>> bracedSeams) {
        var result = new ArrayList<>(notes);
        var byMeasure = new HashMap<Integer, List<Integer>>();
        for (int index = 0; index < notes.size(); index++) {
            var note = notes.get(index);
            if (note.kind() == ScoreNoteEvent.Kind.UNPITCHED
                    && (note.tiedFromPrevious() || note.boundaryTies() != 0))
                throw new IllegalArgumentException(
                        "Unpitched source tie flags do not prove shared instrument ownership");
            // A cached incoming shoulder belonged to the old page selection. Keep its
            // written pitch and evidence, but require the new neighbor to prove the tie.
            if (note.tiedFromPrevious() && (note.boundaryTies() & 3) != 0)
                result.set(index, note.withoutIncomingTie());
            byMeasure.computeIfAbsent(note.measureIndex(), ignored -> new ArrayList<>()).add(index);
        }
        // Resolve in score order so a note can carry an accidental through several page breaks.
        int firstBar = 0;
        for (int boundary : new TreeSet<>(boundaries)) {
            var braces = bracedSeams.getOrDefault(boundary, List.of());
            var outgoing = byMeasure.getOrDefault(boundary - 1, List.of());
            var incoming = byMeasure.getOrDefault(boundary, List.of());
            var claims = new HashMap<Integer, Integer>();
            var unique = new ArrayList<Match>();
            for (int currentIndex : incoming) {
                var current = notes.get(currentIndex);
                if (current.kind() != ScoreNoteEvent.Kind.PITCHED
                        || (current.boundaryTies() & 3) == 0
                        || current.leadingRestBeats() > 0
                        || current.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                        || hasEarlierNote(notes, incoming, current))
                    continue;
                Match candidate = null;
                int candidateCount = 0;
                for (int earlierIndex : outgoing) {
                    var earlier = result.get(earlierIndex);
                    if (!compatible(earlier, current, braces)
                            || hasLaterNote(notes, outgoing, earlier))
                        continue;
                    int accidental;
                    if (sounding != null) {
                        Integer currentMidi = sounding.get(currentIndex);
                        if (currentMidi == null || !currentMidi.equals(sounding.get(earlierIndex))) continue;
                        accidental = current.writtenAccidental();
                    } else {
                        accidental = accidental(
                                ScoreTiePitchGuard.heldOrigin(result, earlierIndex, firstBar), keys);
                        if (accidental == Integer.MIN_VALUE
                                || (current.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                        && ScoreNoteEvent.accidentalSemitones(current.writtenAccidental())
                                                != ScoreNoteEvent.accidentalSemitones(accidental)))
                            continue;
                    }
                    candidate = new Match(currentIndex, earlierIndex, accidental);
                    candidateCount++;
                    claims.merge(earlierIndex, 1, Integer::sum);
                }
                if (candidateCount == 1) unique.add(candidate);
            }
            for (var match : unique)
                if (claims.get(match.earlier()) == 1 && !detached.contains(match.earlier()))
                    result.set(match.current(), notes.get(match.current()).withIncomingTie(match.accidental()));
            firstBar = boundary;
        }
        return List.copyOf(result);
    }

    private static boolean hasEarlierNote(
            List<ScoreNoteEvent> notes, List<Integer> indices, ScoreNoteEvent current) {
        float start = current.positionInMeasure() - .018f;
        for (int index : indices) {
            var note = notes.get(index);
            if (sameStaff(note, current) && note.positionInMeasure() < start) return true;
        }
        return false;
    }

    private static boolean hasLaterNote(
            List<ScoreNoteEvent> notes, List<Integer> indices, ScoreNoteEvent earlier) {
        float end = earlier.positionInMeasure() + .018f;
        for (int index : indices) {
            var note = notes.get(index);
            if (sameStaff(note, earlier) && note.positionInMeasure() > end) return true;
        }
        return false;
    }

    private static boolean sameStaff(ScoreNoteEvent a, ScoreNoteEvent b) {
        return a.staffIndex() == b.staffIndex() && a.staffCount() == b.staffCount();
    }

    private static boolean compatible(ScoreNoteEvent earlier, ScoreNoteEvent current,
            List<MixedStaffBrace.SystemPair> braces) {
        return earlier.kind() == ScoreNoteEvent.Kind.PITCHED
                && (sameStaff(earlier, current) || MixedStaffBrace.continuesAcrossPage(braces, earlier, current))
                && ((earlier.boundaryTies() >> 2) & current.boundaryTies() & 3) != 0
                && TabTieIdentity.compatible(earlier.boundaryTies(), current.boundaryTies())
                && earlier.followingRestBeats() <= 0
                && earlier.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                && earlier.diatonicPitchIdentity() + 7 * earlier.octaveShift()
                        == current.diatonicPitchIdentity() + 7 * current.octaveShift()
                && earlier.harmonicSemitones() == current.harmonicSemitones();
    }

    private static int accidental(ScoreNoteEvent note, List<ScoreKeyChange> keys) {
        if (note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
            return note.writtenAccidental();
        int fifths = ScoreTiePitchGuard.keyAt(note.measureIndex(), keys);
        if (fifths == Integer.MIN_VALUE) return Integer.MIN_VALUE;
        int letter = Math.floorMod(note.diatonicPitchIdentity(), 7);
        int[] order = fifths >= 0 ? SharpOrder.VALUES : FlatOrder.VALUES;
        for (int k = 0; k < Math.min(7, Math.abs(fifths)); k++)
            if (order[k] == letter) return fifths > 0 ? 1 : -1;
        return ScoreNoteEvent.ACCIDENTAL_NATURAL;
    }
}
