// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Recover a regular chord accompaniment when inner heads have spurious flags. */
final class LayeredChordPulse {
    private LayeredChordPulse() {}

    static void place(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, int beats,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (beats < 3 || beats > 6 || row.size() < 3 * beats - 1 || row.size() > 128) return;
        int count = row.get(0).staffCount();
        if (count < 3 || count > 12) return;
        int high = count - 2, low = count - 1;
        var upper = new ArrayList<ScoreNoteEvent>();
        var lower = new ArrayList<ScoreNoteEvent>();
        for (var n : row) {
            if (n.staffCount() != count) return;
            if (n.staffIndex() < high) continue;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.crossStaffBeam() || n.augmentationDots() != 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
            if (n.staffIndex() == high) upper.add(n);
            else lower.add(n);
        }
        if (upper.size() < 2 * beats || lower.size() < 2) return;
        upper.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        double[] x = new double[beats];
        int[] size = new int[beats], quarters = new int[beats];
        int last = -1, total = 0;
        for (var n : upper) {
            if (!plain(n) || out.containsKey(n)) return;
            if (last < 0 || n.positionInMeasure() - x[last] > .045) {
                if (++last >= beats) return;
                x[last] = n.positionInMeasure();
            }
            if (n.beamCount() == 0) {
                quarters[last]++;
                total++;
            }
            size[last]++;
        }
        if (last != beats - 1 || total * 3 < upper.size() * 2) return;
        double step = (x[last] - x[0]) / last;
        if (step < .74 / beats || step > 1.12 / beats || x[0] > 1.05 * step || x[last] < .7) return;
        for (int i = 0; i < beats; i++)
            if (size[i] < 2 || quarters[i] == 0 || Math.abs(x[i] - x[0] - i * step) > step * .17) return;
        for (var r : rests) {
            if (r.staffIndex() == high || r.staffIndex() == low && r.positionInMeasure() > x[0] - .06)
                return;
        }
        // Keep any isolated leading symbol out of the time grid.
        int support = 0;
        for (var n : lower) {
            if (n.positionInMeasure() < x[0] - .06 && n.stemDirection() == 0) continue;
            int i = (int) Math.round((n.positionInMeasure() - x[0]) / step);
            if (i < 0 || i >= beats || Math.abs(n.positionInMeasure() - x[i]) > .045
                    || !plain(n) || out.containsKey(n)) return;
            support |= 1 << i;
        }
        if (Integer.bitCount(support) * 2 < beats) return;
        for (var n : row) {
            if (n.staffIndex() < high || n.positionInMeasure() < x[0] - .06) continue;
            int i = (int) Math.round((n.positionInMeasure() - x[0]) / step);
            out.put(n, new GrandStaffPulseClock.Placement(i, 1, beats));
        }
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && (n.beamCount() == 0 ? n.unbeamedDurationBeats() == 1 : n.beamCount() <= 3);
    }
}
