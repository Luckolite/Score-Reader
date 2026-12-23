// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import io.github.luckolite.interpreter.GrandStaffPulseClock.Placement;

/** Separate a repeated dyad from a moving voice inside a three-eighth bar. */
final class DividedEighthDyads {
    private DividedEighthDyads() {}

    static void place(List<ScoreNoteEvent> row, Map<ScoreNoteEvent, Placement> result) {
        for (int hand = 0; hand < 2; hand++) {
            var bass = new ArrayList<ScoreNoteEvent>();
            var line = new ArrayList<ScoreNoteEvent>();
            for (var n : row) {
                if (n.staffIndex() != hand) continue;
                if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.stemDirection() == 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.tiedFromPrevious() || ScoreNoteTiming.grace(n)
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0 || result.containsKey(n)) {
                    bass.clear();
                    break;
                }
                (n.stemDirection() < 0 ? bass : line).add(n);
            }
            if (bass.size() == 4 && line.size() == 5) close(bass, line, result);
        }
    }

    private static void close(List<ScoreNoteEvent> bass, List<ScoreNoteEvent> line,
            Map<ScoreNoteEvent, Placement> result) {
        float start = bass.get(0).positionInMeasure(), change = bass.get(2).positionInMeasure();
        if (start > .22f || change - start < .18f) return;
        int bottom = Math.min(bass.get(0).staffStep(), bass.get(1).staffStep());
        int top = Math.max(bass.get(0).staffStep(), bass.get(1).staffStep());
        if (bottom == top || bottom != Math.min(bass.get(2).staffStep(), bass.get(3).staffStep())
                || top != Math.max(bass.get(2).staffStep(), bass.get(3).staffStep())) return;
        for (int i = 0; i < 4; i++) {
            var n = bass.get(i);
            if (Math.abs(n.positionInMeasure() - (i < 2 ? start : change)) > .025f
                    || n.augmentationDots() != 0 || n.beamCount() > 1
                    || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1) return;
        }
        // A sixteenth run starting on the repeated chord leaves one eighth
        // for the first attack. Both voices close independently at the bar.
        if (change > .5f || Math.abs(line.get(0).positionInMeasure() - start) > .025f
                || Math.abs(line.get(1).positionInMeasure() - change) > .025f
                || bass.get(2).beamCount() != 0 || bass.get(3).beamCount() != 0) return;
        float step = (line.get(4).positionInMeasure() - change) / 3;
        if (step < .10f || step > .20f || line.get(4).positionInMeasure() < .75f
                || change - start < 1.25f * step || change - start > 2.75f * step) return;
        for (int i = 0; i < line.size(); i++) {
            var n = line.get(i);
            if (n.staffStep() <= top || n.augmentationDots() != 0) return;
            if (i == 0) {
                double duration = ScoreNoteTiming.writtenDurationBeats(n);
                if (duration != 1 && duration != .5) return;
            } else if (n.beamCount() != 2
                    || Math.abs(n.positionInMeasure() - change - step * (i - 1)) > .25f * step) return;
        }
        for (int i = 0; i < bass.size(); i++)
            result.put(bass.get(i), i < 2 ? new Placement(0, .5, 1.5f) : new Placement(.5, 1, 1.5f));
        result.put(line.get(0), new Placement(0, .5, 1.5f));
        for (int i = 1; i < line.size(); i++)
            result.put(line.get(i), new Placement(.5 + (i - 1) * .25, .25, 1.5f));
    }
}
