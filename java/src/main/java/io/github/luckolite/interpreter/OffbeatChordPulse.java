// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.GrandStaffPulseClock.Placement;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Two independent offbeat chords mark the final eighth of each compound pulse. */
final class OffbeatChordPulse {
    private OffbeatChordPulse() {}

    // Above a sustained bass, the highest notes may form a complete beamed
    // line over slower chords. A displaced second in the chord belongs to
    // that chord even when its edge resembles the other voice's stem.
    private static Map<ScoreNoteEvent, Placement> upperLine(List<ScoreNoteEvent> row) {
        if (row.size() < 10 || row.size() > 42) return null;
        var upper = new ArrayList<ScoreNoteEvent>();
        int bass = 0;
        for (var n : row) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            if (n.staffIndex() == 0) upper.add(n);
            else if (n.positionInMeasure() < .20f && ScoreNoteTiming.writtenDurationBeats(n) == 3) bass++;
            else return null;
        }
        if (bass == 0 || upper.size() < 8) return null;
        upper.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        if (upper.get(0).positionInMeasure() > .20f || upper.get(upper.size() - 1).positionInMeasure() < .78f)
            return null;
        var plan = new IdentityHashMap<ScoreNoteEvent, Placement>();
        double high = 0, low = 0;
        int chords = 0, repairs = 0, singles = 0;
        for (int i = 0; i < upper.size();) {
            int start = i++;
            while (i < upper.size() && upper.get(i).positionInMeasure()
                    - upper.get(start).positionInMeasure() <= .042f) i++;
            var group = upper.subList(start, i);
            group.sort(java.util.Comparator.comparingInt(ScoreNoteEvent::staffStep));
            var top = group.get(group.size() - 1);
            double d = ScoreNoteTiming.writtenDurationBeats(top);
            if (top.stemDirection() != 1 || top.beamCount() < 1 || !(d > 0 && d <= .75)
                    || high + d > 3 || high < 1.5 && high + d > 1.5) return null;
            plan.put(top, new Placement(high, d, 3));
            if (group.size() == 1) {
                if (low <= high) return null;
                singles++;
            } else {
                var chord = group.subList(0, group.size() - 1);
                var anchor = chord.get(chord.size() - 1);
                double value = ScoreNoteTiming.writtenDurationBeats(anchor);
                if (low != high || top.staffStep() - anchor.staffStep() < 3 || chord.size() < 2
                        || anchor.stemDirection() != -1 || value != 1 && value != .5) return null;
                for (var n : chord) {
                    if (n.stemDirection() > 0 || ScoreNoteTiming.writtenDurationBeats(n) != value) {
                        if (++repairs > 1 || value != .5 || ScoreNoteTiming.writtenDurationBeats(n) != 1
                                || chord.size() < 3 || chord.stream().noneMatch(a -> a.staffStep() == n.staffStep() + 1
                                        && a.stemDirection() < 0 && a.positionInMeasure() - n.positionInMeasure() > .015))
                            return null;
                    }
                    plan.put(n, new Placement(low, value, 3));
                }
                low += value;
                chords++;
            }
            high += d;
        }
        return high == 3 && low == 3 && singles >= 2 && chords >= 3 ? plan : null;
    }

    static Map<ScoreNoteEvent, Placement> resolve(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests) {
        if (rests.isEmpty()) return upperLine(row);
        if (rests.size() < 3 || rests.size() > 4 || row.size() < 10) return null;
        var chords = new ArrayList<ScoreNoteEvent>();
        for (var n : row) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.tiedFromPrevious() || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            if (n.staffIndex() == 0 && n.stemDirection() < 0) chords.add(n);
        }
        if (chords.size() < 4) return null;
        chords.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float step = chords.get(chords.size() - 1).positionInMeasure() - chords.get(0).positionInMeasure();
        if (step < .38f || step > .55f) return null;
        float origin = chords.get(0).positionInMeasure() - 2 * step / 3;
        if (origin < .02f || origin > .23f) return null;
        int silent = 0;
        for (var rest : rests) {
            float t = 3 * (rest.positionInMeasure() - origin) / step;
            int slot = Math.round(t);
            if (rest.staffCount() != 2 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                    || Math.abs(t - slot) > .28f || slot < 0 || slot > 4 || slot % 3 != rest.staffIndex()
                    || rest.durationBeats() != 1 && !(rest.staffIndex() == 1 && rest.durationBeats() == .5)
                    || (silent & (1 << slot)) != 0) return null;
            silent |= 1 << slot;
        }
        // Both bass rests must land on the middle eighth.
        if ((silent & (1 << 1)) == 0 || (silent & (1 << 4)) == 0) return null;
        var result = new IdentityHashMap<ScoreNoteEvent, Placement>();
        int[] bass = new int[6], melody = new int[6], inner = new int[6];
        boolean dotted = false;
        for (var n : row) {
            float t = 3 * (n.positionInMeasure() - origin) / step;
            int slot = Math.round(t);
            if (slot < 0 && n.staffIndex() == 1 && n.positionInMeasure() < .025f && n.beamCount() == 0)
                continue;
            if (slot < 0 || slot > 5 || Math.abs(t - slot) > .27f || slot % 3 == 1) return null;
            double duration = .5;
            if (n.staffIndex() == 0 && n.stemDirection() > 0) {
                if (slot % 3 != 0 || n.beamCount() > 1 || n.augmentationDots() > 1
                        || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1) return null;
                if (ScoreNoteTiming.writtenDurationBeats(n) == 1.5) dotted = true;
                melody[slot]++;
                duration = 1.5;
            } else {
                if (n.stemDirection() >= 0 || n.beamCount() != 1 || n.augmentationDots() != 0) return null;
                if (n.staffIndex() == 1) bass[slot]++;
                else if (slot % 3 == 2) inner[slot]++;
                else return null;
            }
            result.put(n, new Placement(slot * .5, duration, 3));
        }
        for (int i : new int[] {0, 3})
            if (melody[i] != 1 || bass[i] == 0 || bass[i + 2] == 0 || inner[i + 2] < 2) return null;
        return dotted ? result : null;
    }
}
