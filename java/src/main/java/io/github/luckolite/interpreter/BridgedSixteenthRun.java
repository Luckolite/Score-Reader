// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.GrandStaffPulseClock.Placement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Follow an opening sixteenth run from a shared bass attack across the staves. */
final class BridgedSixteenthRun {
    private BridgedSixteenthRun() {}

    static void place(List<ScoreNoteEvent> row, Map<ScoreNoteEvent, Placement> result) {
        if (row.size() < 7) return;
        boolean bridge = false;
        for (var n : row)
            if (n.crossStaffBeam() && n.beamCount() == 2 && n.staffIndex() == 1
                    && n.stemDirection() > 0) bridge = true;
        if (!bridge) return;
        var path = new ArrayList<ScoreNoteEvent>();
        var ordered = new ArrayList<>(row);
        ordered.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        boolean upper = false;
        ScoreNoteEvent held = null;
        float start = ordered.get(0).positionInMeasure();
        if (start > .15f) return;
        for (var n : ordered) {
            if (n.staffCount() != 2 || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)) return;
            if (n.staffIndex() == 1 && n.stemDirection() < 0 && n.positionInMeasure() - start < .015f
                    && n.beamCount() == 0 && n.unbeamedDurationBeats() >= 1) held = n;
            if (n.stemDirection() != (n.staffIndex() == 1 ? 1 : -1)) continue;
            if (upper && n.staffIndex() != 0) break;
            if (n.staffIndex() == 0 && !upper) {
                if (path.size() < 2 || !path.get(path.size() - 1).crossStaffBeam()
                        || !n.crossStaffBeam()) return;
                upper = true;
            }
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.beamCount() != 2 || n.augmentationDots() != 0 || n.leadingRestBeats() != 0
                    || n.tiedFromPrevious() || result.containsKey(n)) break;
            path.add(n);
            if (n.followingRestBeats() > 0) break;
        }
        if (held == null || !upper || path.size() < 6 || path.size() > 16
                || held.staffStep() != path.get(0).staffStep()
                || path.get(0).positionInMeasure() - start > .015f) return;
        float spacing = (path.get(path.size() - 1).positionInMeasure() - start) / (path.size() - 1);
        if (spacing < .035f || spacing > .13f) return;
        for (int i = 1; i < path.size(); i++) {
            float gap = path.get(i).positionInMeasure() - path.get(i - 1).positionInMeasure();
            if (gap < spacing * .6f || gap > spacing * 1.6f) return;
        }
        for (int i = 0; i < path.size(); i++)
            result.put(path.get(i), new Placement(i * .25, .25, 4));
    }
}
