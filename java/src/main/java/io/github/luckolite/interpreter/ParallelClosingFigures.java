// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

/** Reconstruct a short closing beam from independent parts in a four-beat bar. */
final class ParallelClosingFigures {
    private ParallelClosingFigures() {}

    static ScorePageInterpretation apply(ScorePageInterpretation s, ScoreMeterChange inherited) {
        if (s.notes().size() < 7 || s.notes().get(0).staffCount() < 3
                || inherited != null && inherited.quarterBeats() != 4
                || s.meterChanges().stream().anyMatch(m -> m.quarterBeats() != 4)) return s;
        var rows = new HashMap<Integer, HashMap<Integer, List<Integer>>>();
        for (int i = 0; i < s.notes().size(); i++) {
            var n = s.notes().get(i);
            rows.computeIfAbsent(n.measureIndex(), k -> new HashMap<>())
                    .computeIfAbsent(n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        var notes = new ArrayList<>(s.notes());
        var rests = new ArrayList<>(s.rests());
        boolean changed = false;
        for (var entry : rows.entrySet()) {
            int m = entry.getKey();
            if (m < 0 || m >= s.measures().size() || m == 0 && s.openingPickup()
                    || s.measures().get(m).cadenceQuarterBeats() != 0) continue;
            var parts = entry.getValue();
            var lines = new ArrayList<List<Integer>>();
            for (var line : parts.values()) {
                if (line.size() > 6) continue;
                line.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
                if (line.size() == 6 && cadence(notes, line)) lines.add(line);
            }
            if (lines.size() == 2 && parallel(notes, lines.get(0), lines.get(1))) {
                int a = rest(rests, notes, lines.get(0)), b = rest(rests, notes, lines.get(1));
                if (a >= 0 && b >= 0 && (rests.get(a).durationBeats() == .75 || rests.get(b).durationBeats() == .75)) {
                    for (int id : new int[]{a, b}) {
                        var r = rests.get(id);
                        rests.set(id, new ScoreRestEvent(m, r.positionInMeasure(), r.pageY(), r.pageHeight(),
                                r.staffIndex(), r.staffCount(), .75));
                    }
                    for (var line : lines) {
                        int first = line.get(0), held = line.get(2);
                        notes.set(first, notes.get(first).withFollowingRest(.75f));
                        notes.set(held, notes.get(held).withBeamDotsAndStem(0, 1, notes.get(held).stemDirection(), 1));
                        for (int id : line.subList(3, 6)) notes.set(id, notes.get(id).withTupletRatio(3, 2));
                    }
                    changed = true;
                }
            }
            for (var line : parts.values()) if (line.size() == 4 && turn(notes, line)) {
                var anchor = notes.get(line.get(1));
                int count = 0;
                for (var other : parts.values()) if (other.size() == 3 && quarters(notes, other, anchor)) count++;
                if (count == 0) continue;
                notes.set(line.get(1), anchor.withBeamAndStem(1, anchor.stemDirection(), 0));
                var next = notes.get(line.get(2));
                notes.set(line.get(2), next.withBeamCount(2));
                changed = true;
            }
        }
        return !changed ? s : s.withNotes(notes, IntStream.range(0, notes.size()).boxed().toList())
                .withRests(rests).withClockContextSource(s.clockContextSource());
    }

    private static boolean clean(List<ScoreNoteEvent> notes, List<Integer> ids) {
        float x = -1;
        for (int id : ids) {
            var n = notes.get(id);
            if (n.positionInMeasure() - x < .045 || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.crossStaffBeam() || n.stemDirection() == 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n)) return false;
            x = n.positionInMeasure();
        }
        return true;
    }

    private static boolean quarters(List<ScoreNoteEvent> notes, List<Integer> ids, ScoreNoteEvent anchor) {
        if (!clean(notes, ids) || Math.abs(anchor.positionInMeasure() - notes.get(ids.get(2)).positionInMeasure()) > .03)
            return false;
        for (int i = 0; i < 3; i++) {
            var n = notes.get(ids.get(i));
            if (ScoreNoteTiming.writtenDurationBeats(n) != 1 || n.leadingRestBeats() != (i == 0 ? 1 : 0)
                    || n.followingRestBeats() != 0) return false;
        }
        return true;
    }

    private static boolean turn(List<ScoreNoteEvent> notes, List<Integer> ids) {
        if (!clean(notes, ids)) return false;
        var longNote = notes.get(ids.get(0));
        var a = notes.get(ids.get(1));
        var b = notes.get(ids.get(2));
        var c = notes.get(ids.get(3));
        for (int id : ids) {
            var n = notes.get(id);
            if (n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return false;
        }
        return ScoreNoteTiming.writtenDurationBeats(longNote) == 3 && ScoreNoteTiming.writtenDurationBeats(a) == 2
                && NoteOrnament.type(a.articulations()) == NoteOrnament.TRILL && a.staffStep() == c.staffStep() && Math.abs(a.staffStep() - b.staffStep()) == 1
                && a.stemDirection() == b.stemDirection() && b.stemDirection() == c.stemDirection()
                && (b.beamCount() == 2 || b.beamCount() == 3) && c.beamCount() == 2 && b.augmentationDots() == 0 && c.augmentationDots() == 0;
    }

    private static boolean cadence(List<ScoreNoteEvent> notes, List<Integer> ids) {
        if (!clean(notes, ids)) return false;
        for (int i = 0; i < ids.size(); i++) {
            var n = notes.get(ids.get(i));
            if (n.leadingRestBeats() != 0 || i > 0 && n.followingRestBeats() != 0
                    || n.beamCount() != (i == 0 || i == 2 ? 0 : 2)
                    || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1
                    || n.augmentationDots() > (i == 2 ? 1 : 0)
                    || i > 3 && n.stemDirection() != notes.get(ids.get(3)).stemDirection()) return false;
        }
        return true;
    }

    private static boolean parallel(List<ScoreNoteEvent> notes, List<Integer> a, List<Integer> b) {
        if (notes.get(a.get(2)).augmentationDots() + notes.get(b.get(2)).augmentationDots() == 0) return false;
        for (int i = 0; i < 6; i++) {
            var n = notes.get(a.get(i));
            var m = notes.get(b.get(i));
            if (Math.abs(n.positionInMeasure() - m.positionInMeasure()) > .035) return false;
            if (i > 1 && n.staffStep() - notes.get(a.get(1)).staffStep()
                    != m.staffStep() - notes.get(b.get(1)).staffStep()) return false;
        }
        return true;
    }

    private static int rest(List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes, List<Integer> ids) {
        var first = notes.get(ids.get(0));
        int found = -1;
        for (int i = 0; i < rests.size(); i++) {
            var r = rests.get(i);
            if (r.measureIndex() != first.measureIndex() || r.staffIndex() != first.staffIndex()) continue;
            if (found >= 0 || r.positionInMeasure() <= first.positionInMeasure()
                    || r.positionInMeasure() >= notes.get(ids.get(1)).positionInMeasure()
                    || r.durationBeats() != first.followingRestBeats()
                    || r.durationBeats() != .5 && r.durationBeats() != .75) return -1;
            found = i;
        }
        return found;
    }
}
