// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Time surviving attacks in a repeated bass run cut off by the lower page edge. */
final class ClippedBassRun {
    private ClippedBassRun() {}

    static void place(ScorePageInterpretation score, Map<Integer, List<ScoreNoteEvent>> rows,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (rows.size() < 2 || rows.size() != score.measures().size() || !score.rests().isEmpty()
                || score.openingPickup() || score.meterChanges().size() != 1) return;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.numerator() != 6 || meter.denominator() != 8) return;
        var first = rows.get(0);
        if (first == null || first.size() != 11) return;
        var ordered = new ArrayList<List<ScoreNoteEvent>>();
        for (int m = 0; m < rows.size(); m++) {
            var row = rows.get(m);
            if (row == null || row.size() < 10 || row.size() > 11
                    || score.measures().get(m).bottom() < .99f
                    || score.measures().get(m).cadenceQuarterBeats() != 0) return;
            row = new ArrayList<>(row);
            if (m == 0) first = row;
            ordered.add(row);
            row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            if (!clipped(row, first)) return;
        }
        // Reserve the absent downbeat without adding a rest, pitch or beam.
        for (var row : ordered) for (int i = 0; i < row.size(); i++)
            out.put(row.get(i), new GrandStaffPulseClock.Placement((i + 1) * .25, .25, 3));
    }

    private static boolean clipped(List<ScoreNoteEvent> row, List<ScoreNoteEvent> first) {
        var low = row.get(0);
        var end = row.get(row.size() - 1);
        float start = low.positionInMeasure();
        float unit = (end.positionInMeasure() - start) / (row.size() - 1);
        if (start < .09f || start > (row == first ? .20f : .15f)
                || unit < .072f || unit > .09f || Math.abs(1 - end.positionInMeasure()
                - (11.5f - row.size()) * unit) > .32f * unit) return false;
        if (low.pageY() < .87f || end.pageY() < .91f || low.pageY() - row.get(1).pageY() < .06f
                || end.pageY() - row.get(row.size() - 2).pageY() < .04f) return false;
        int doubles = 0;
        for (int i = 0; i < row.size(); i++) {
            var n = row.get(i);
            if (n.staffCount() != 2 || n.staffIndex() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.beamCount() > 2
                    || n.tiedFromPrevious() || (n.boundaryTies() != 0 && n != end) || n.crossStaffBeam()
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || ScoreNoteTiming.grace(n)
                    || n.unbeamedDurationBeats() > 1 || n.staffStep() != first.get(i).staffStep()
                    || Math.abs(n.positionInMeasure() - start - i * unit) > .34f * unit) return false;
            if (n.beamCount() == 2) doubles++;
            else if (n.beamCount() == 0 && n.pageY() < .79f) return false;
        }
        return doubles >= 5;
    }
}
