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
        closedLayers(row, rests, beats, out, strict);
        if (strict != null && row.size() < 12) return;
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

    // A rest under a held tone can begin a separate chord line. Preserve
    // the held durations and use the other staves to verify the common pulse.
    private static void closedLayers(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, int beats,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out, ScorePageInterpretation score) {
        if (beats < 3 || beats > 4 || row.size() < 2 * beats || row.size() > 48 || rests.size() > beats) return;
        int count = row.get(0).staffCount();
        if (count < 3 || count > 8) return;
        int hand = count - 2;
        var positions = new float[row.size()];
        int size = 0;
        for (var n : row) {
            if (n.staffCount() != count || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                    || n.augmentationDots() != 0 || n.beamCount() != 0 || n.tupletDivisor() != 1
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || n.unbeamedDurationBeats() != 1 && n.unbeamedDurationBeats() != 2
                    && n.unbeamedDurationBeats() != 4) return;
            positions[size++] = n.positionInMeasure();
        }
        java.util.Arrays.sort(positions);
        var columns = new float[beats];
        int used = 0;
        for (float x : positions) {
            if (used != 0 && x - columns[used - 1] <= .045f) continue;
            if (used == beats) return;
            columns[used++] = x;
        }
        if (used != beats || columns[0] > .28f || columns[beats - 1] < .65f) return;
        for (int i = 1; i < beats; i++)
            if (columns[i] - columns[i - 1] < .12f || columns[i] - columns[i - 1] > .39f) return;
        int[] coverage = new int[beats], heads = new int[beats];
        boolean[] quarters = new boolean[beats];
        int[] corroboration = new int[beats];
        boolean held = false;
        for (var n : row) {
            int slot = matchingColumn(columns, n.positionInMeasure());
            int duration = (int) n.unbeamedDurationBeats();
            if (slot < 0 || slot + duration > beats) return;
            var existing = out.get(n);
            if (existing != null && (existing.onset() != slot || existing.duration() != duration)) return;
            for (int t = slot; t < slot + duration; t++) coverage[t] |= 1 << n.staffIndex();
            if (n.staffIndex() != hand) corroboration[slot] |= 1 << n.staffIndex();
            else {
                heads[slot]++;
                if (duration == 1) quarters[slot] = true;
                else held = true;
            }
        }
        if (!held) return;
        for (var r : rests) {
            int slot = matchingColumn(columns, r.positionInMeasure());
            if (r.staffCount() != count || r.kind() != ScoreRestEvent.Kind.LITERAL
                    || r.durationBeats() != 1 || slot < 0) return;
            coverage[slot] |= 1 << r.staffIndex();
            if (r.staffIndex() == hand) {
                if (quarters[slot]) return;
                quarters[slot] = true;
            } else corroboration[slot] |= 1 << r.staffIndex();
        }
        bassCounterpoint(row, rests, hand, columns, coverage, heads, score, out);
        if (score != null && row.size() < 12) return;
        int chords = 0, anchors = 0;
        for (int i = 0; i < beats; i++) {
            if (coverage[i] != (1 << count) - 1 || heads[i] == 0 || !quarters[i]) return;
            if (heads[i] >= 2) chords++;
            if (corroboration[i] != 0) anchors++;
        }
        if (chords < 2 || anchors < beats - 1 || score != null && hasLocalBeam(score, row.get(0).measureIndex(), hand)) return;
        for (var n : row) if (n.staffIndex() == hand)
            out.put(n, new GrandStaffPulseClock.Placement(matchingColumn(columns, n.positionInMeasure()),
                    n.unbeamedDurationBeats(), beats));
    }

    private static int matchingColumn(float[] columns, float x) {
        for (int i = 0; i < columns.length; i++) if (Math.abs(columns[i] - x) <= .045f) return i;
        return -1;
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

    // When one bass voice spans the bar and the other fills its offbeats,
    // grade each attack against the simultaneous, complete chord sequence.
    // Equal physical spacing is not required around wide accidentals.
    private static void bassCounterpoint(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            int hand, float[] columns, int[] coverage, int[] heads, ScorePageInterpretation score,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (columns.length != 4) return;
        var bass = new ScoreNoteEvent[4];
        for (var n : row) if (n.staffIndex() == hand + 1) {
            int slot = matchingColumn(columns, n.positionInMeasure());
            if (bass[slot] != null || n.followingRestBeats() != 0 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0) return;
            bass[slot] = n;
        }
        int until = 0, moving = 0, anchored = 0, previous = -1;
        for (int i = 0; i < 4; i++) {
            var n = bass[i];
            if (n == null || coverage[i] != (1 << (hand + 2)) - 1) return;
            int d = (int) n.unbeamedDurationBeats();
            if (i == until) {
                if (d < 2 || n.leadingRestBeats() != 0 || d == 2 && n.stemDirection() == 0) return;
                until += d;
            } else {
                if (d != 1 || n.stemDirection() == 0 || moving != 0 && moving != n.stemDirection()
                        || n.leadingRestBeats() != 0 && n.leadingRestBeats() != i - previous - 1) return;
                moving = n.stemDirection();
                previous = i;
            }
            if (heads[i] == 0) continue;
            int next = i + 1;
            while (next < 4 && heads[next] == 0) next++;
            int aligned = 0;
            for (var chord : row) if (chord.staffIndex() == hand && chord.unbeamedDurationBeats() == next - i
                    && matchingColumn(columns, chord.positionInMeasure()) == i) aligned++;
            if (aligned < 2) return;
            anchored++;
        }
        if (until != 4 || anchored < 2 || moving == 0) return;
        for (var n : bass) if (n.unbeamedDurationBeats() == 2 && n.stemDirection() != -moving) return;
        for (var r : rests)
            if (r.staffIndex() != hand + 1 || bass[matchingColumn(columns, r.positionInMeasure())]
                    .unbeamedDurationBeats() == 1) return;
        if (score != null && hasLocalBeam(score, row.get(0).measureIndex(), hand)) return;
        for (int i = 0; i < 4; i++)
            out.put(bass[i], new GrandStaffPulseClock.Placement(i, bass[i].unbeamedDurationBeats(), 4));
    }
}
