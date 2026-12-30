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
        place(row, rests, beats, out, null);
    }

    // A cut-time bar or beams elsewhere on the page need stronger local proof.
    // Only assign onsets when both staves independently print every quarter.
    static void place(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, int beats,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out, ScorePageInterpretation strict) {
        if (beats < 3 || beats > 6 || row.size() < 3 * beats - 1 || row.size() > 128) return;
        int count = row.get(0).staffCount();
        if (count == 2) RecurringPianoPulse.octaveReplies(row, rests, beats, out);
        if (count < 3 || count > 12) return;
        if (strict == null && rests.isEmpty()) sharedOpening(row, beats, count, out);
        int high = count - 2, low = count - 1;
        var upper = new ArrayList<ScoreNoteEvent>();
        var lower = new ArrayList<ScoreNoteEvent>();
        for (var n : row) {
            if (n.staffCount() != count) return;
            if (n.staffIndex() < high) continue;
            if (strict != null && (n.beamCount() != 0 || n.stemDirection() == 0)) return;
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
            if (size[i] < 2 || quarters[i] == 0 || Math.abs(x[i] - x[0] - i * step) > step * (strict == null ? .17 : .23)) return;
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
        if (strict != null && (Integer.bitCount(support) != beats
                || hasLocalBeam(strict, row.get(0).measureIndex(), high))) return;
        for (var n : row) {
            if (n.staffIndex() < high || n.positionInMeasure() < x[0] - .06) continue;
            int i = (int) Math.round((n.positionInMeasure() - x[0]) / step);
            out.put(n, new GrandStaffPulseClock.Placement(i, 1, beats));
        }
    }

    // A slur entering a clipped stem can resemble a returning flag. Only
    // lengthen the dotted opening when every staff proves the same complete line.
    private static void sharedOpening(List<ScoreNoteEvent> row, int beats, int count,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        ScoreNoteEvent candidate = null;
        for (var n : row) {
            if (n.positionInMeasure() > .20 || n.augmentationDots() != 1 || n.beamCount() != 1) continue;
            if (candidate != null || n.staffIndex() != 0 || n.stemDirection() != 1) return;
            candidate = n;
        }
        if (candidate == null || out.containsKey(candidate)) return;
        var sorted = new ArrayList<>(row);
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        double end = 0, length = 0, x = -1;
        int mask = 0, all = (1 << count) - 1;
        for (var n : sorted) {
            if (n.staffCount() != count || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.tupletDivisor() != 1
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
            if (n.positionInMeasure() - x > .035) {
                if (mask != 0 && mask != all) return;
                x = n.positionInMeasure();
                if (Math.abs(x * beats - end) > .55) return;
                length = end == 0 ? 1.5 : ScoreNoteTiming.writtenDurationBeats(n);
                end += length;
                mask = 0;
            }
            if (n == candidate) {
                if (end != 1.5) return;
            } else if (ScoreNoteTiming.writtenDurationBeats(n) != length) return;
            mask |= 1 << n.staffIndex();
        }
        if (mask == all && end == beats) out.put(candidate, new GrandStaffPulseClock.Placement(0, 1.5, beats));
    }

    private static boolean hasLocalBeam(ScorePageInterpretation score, int bar, int high) {
        var beam = score.beamSource();
        if (beam.groups().isEmpty()) return false;
        if (beam.noteOrigins().size() != score.notes().size()) return true;
        for (var group : beam.resolve().groups()) {
            for (var column : group.columns()) {
                if (!column.usable()) return true;
                for (int owner : column.owners()) {
                    var note = score.notes().get(owner);
                    if (note.measureIndex() == bar && note.staffIndex() >= high) return true;
                }
            }
        }
        return false;
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && (n.beamCount() == 0 ? n.unbeamedDurationBeats() == 1 : n.beamCount() <= 3);
    }
}
