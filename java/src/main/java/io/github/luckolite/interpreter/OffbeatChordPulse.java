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

    static Map<ScoreNoteEvent, Placement> resolve(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests) {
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
