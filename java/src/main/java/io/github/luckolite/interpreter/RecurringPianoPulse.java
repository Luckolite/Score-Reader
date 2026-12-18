// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Recover a damaged beam clock only where adjacent bars independently repeat the figure.
 * Placements are conditional on the final bar length, including inherited meter. */
final class RecurringPianoPulse {
    private RecurringPianoPulse() {}

    private static final class Column extends ArrayList<ScoreNoteEvent> {
        float x() { return get(0).positionInMeasure(); }
        int hand() { return get(0).staffIndex(); }
        boolean sameChord(Column other) {
            if (size() != other.size()) return false;
            for (var n : this)
                if (other.stream().noneMatch(o -> o.staffStep() == n.staffStep())) return false;
            return true;
        }
        boolean quarter() {
            return stream().anyMatch(n -> n.beamCount() == 0 && n.unbeamedDurationBeats() == 1);
        }
        boolean singles() { return stream().allMatch(n -> n.beamCount() == 1); }
    }

    private static List<Column> columns(List<ScoreNoteEvent> notes, int hand) {
        List<Column> cols = new ArrayList<>();
        for (var n : notes) {
            if (hand >= 0 && n.staffIndex() != hand) continue;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(n)
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0 || n.unbeamedDurationBeats() > 1
                    || n.augmentationDots() > 0 && n.beamCount() < 2
                    && !(hand < 0 && n == notes.get(notes.size() - 1) && n.augmentationDots() == 1)) return List.of();
            if (cols.isEmpty() || n.positionInMeasure() - cols.get(cols.size() - 1).x() > .024f)
                cols.add(new Column());
            cols.get(cols.size() - 1).add(n);
        }
        return cols;
    }

    private static boolean regular(List<Column> cols, int count) {
        if (cols.size() != count) return false;
        float width = cols.get(count - 1).x() - cols.get(0).x();
        if (width < .48f || cols.get(0).x() > .29f || cols.get(count - 1).x() < .65f) return false;
        for (int i = 1; i < count; i++) {
            float ratio = (cols.get(i).x() - cols.get(i - 1).x()) * (count - 1) / width;
            if (ratio < (count == 9 ? .42f : .60f) || ratio > 1.55f) return false;
        }
        return true;
    }

    private enum Figure { WALTZ, BROKEN, OSTINATO, MIXED, SPLIT }
    private record Plan(Figure figure, List<Column> cols, List<Column> chords) {}

    private static Plan identify(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        if (notes.size() < 6 || notes.size() > 24) return null;
        for (var n : notes) if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1) return null;
        var row = new ArrayList<>(notes);
        row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var bass = columns(row, 1);
        var upper = columns(row, 0);
        if (rests.stream().noneMatch(r -> r.staffIndex() == 1)) {
            if (regular(bass, 3) && bass.get(0).size() == 1 && bass.get(0).quarter()
                    && bass.get(1).size() >= 2 && bass.get(1).sameChord(bass.get(2))
                    && (bass.get(1).quarter() || bass.get(2).quarter()))
                return new Plan(Figure.WALTZ, bass, List.of());
            // A missing initial attack may leave just the three answering chords.
            // Require an identical complete neighbor before using their offset.
            if (bass.size() == 3 && bass.get(0).x() > .32f && bass.get(2).x() > .73f
                    && bass.get(0).size() >= 2 && bass.get(0).sameChord(bass.get(2))
                    && bass.get(1).x() - bass.get(0).x() > .11f && bass.get(2).x() - bass.get(1).x() > .11f
                    && bass.stream().anyMatch(Column::singles))
                return new Plan(Figure.BROKEN, bass, List.of());
            if (regular(bass, 4) && bass.get(0).size() == 1 && bass.get(1).size() >= 2
                    && bass.get(1).sameChord(bass.get(3)) && bass.get(2).size() == bass.get(1).size()
                    && bass.stream().anyMatch(Column::singles)) {
                boolean paired = regular(upper, 2) && upper.get(0).quarter() && upper.get(1).quarter()
                        && upper.get(0).size() >= 2 && upper.get(1).size() >= 2
                        && Math.abs(upper.get(0).x() - bass.get(0).x()) < .055f
                        && Math.abs(upper.get(1).x() - bass.get(2).x()) < .055f;
                return new Plan(Figure.BROKEN, bass, paired ? upper : List.of());
            }
            if (regular(bass, 8) && bass.stream().filter(c -> c.get(0).beamCount() >= 2).count() >= 3
                    && bass.get(0).sameChord(bass.get(2)) && bass.get(4).sameChord(bass.get(6))
                    && bass.get(1).size() == bass.get(5).size())
                return new Plan(Figure.OSTINATO, bass, List.of());
        }
        // Two groups of three between matching outer bass anchors. The
        // remaining quarter chord can precede or follow the moving voice.
        if (regular(upper, 7) && bass.size() == 2 && bass.get(0).quarter() && bass.get(1).quarter()
                && Math.abs(bass.get(0).x() - upper.get(0).x()) < .035f
                && rests.stream().noneMatch(r -> r.staffIndex() == 0)) {
            int chord = upper.get(0).quarter() ? 0 : 6;
            if (!upper.get(chord).quarter() || upper.get(chord).size() < 2
                    || Math.abs(bass.get(1).x() - upper.get(chord == 0 ? 4 : 6).x()) > .035f) return null;
            int eighths = 0;
            for (int i = 0; i < 7; i++) if (i != chord) {
                if (upper.get(i).size() != 1 || upper.get(i).quarter()) return null;
                if (upper.get(i).singles()) eighths++;
            }
            if (eighths >= 5) return new Plan(Figure.MIXED, upper, bass);
        }
        // Recurring groups of three eighth-note columns spread over two
        // staves. A doubled downbeat may carry an independent bass eighth.
        var all = columns(row, -1);
        if (all.size() == 10 && all.get(0).quarter() && all.get(0).size() == 1
                && all.get(0).hand() == 1 && all.get(1).size() == 2
                && all.get(1).x() - all.get(0).x() < .065f) all = all.subList(1, 10);
        if (regular(all, 9) && all.stream().allMatch(Column::singles)
                && Math.abs(all.get(6).x() - 2 * all.get(3).x() + all.get(0).x()) < .08f) {
            for (int i = 0; i < 9; i++) {
                var col = all.get(i);
                if (col.size() > 2 || i % 3 != 0 && (col.size() > 1 || col.hand() != 0)
                        || i < 6 && i % 3 == 0 && col.hand() != 1) return null;
            }
            return new Plan(Figure.SPLIT, all, List.of());
        }
        return null;
    }

    private static boolean supports(Plan plan, Plan neighbor) {
        if (neighbor == null || neighbor.figure != plan.figure) return false;
        if (plan.figure != Figure.BROKEN) return true;
        if (neighbor.cols.size() != 4) return false;
        return plan.cols.size() == 4 || plan.cols.get(0).sameChord(neighbor.cols.get(1))
                && plan.cols.get(1).sameChord(neighbor.cols.get(2));
    }

    static void place(Map<Integer, List<ScoreNoteEvent>> rows, Map<Integer, List<ScoreRestEvent>> rests,
                      Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out, boolean pickup) {
        var plans = new HashMap<Integer, Plan>();
        for (var e : rows.entrySet()) {
            if (pickup && e.getKey() == 0) continue;
            var plan = identify(e.getValue(), rests.getOrDefault(e.getKey(), List.of()));
            if (plan != null) plans.put(e.getKey(), plan);
        }
        plans.forEach((bar, plan) -> {
            var prev = plans.get(bar - 1);
            var next = plans.get(bar + 1);
            if (!supports(plan, prev) && !supports(plan, next)) return;
            int span = plan.figure == Figure.BROKEN || plan.figure == Figure.OSTINATO ? 2 : 3;
            int tick = plan.figure == Figure.BROKEN && plan.cols.size() == 3 ? 6 : 0;
            for (var col : plan.cols) {
                int length = switch (plan.figure) {
                    case MIXED -> col.quarter() ? 12 : 4;
                    case BROKEN -> 6;
                    case WALTZ -> 12;
                    case OSTINATO -> 3;
                    case SPLIT -> 4;
                };
                for (var n : col) {
                    double duration = plan.figure == Figure.SPLIT && n.staffIndex() == 1 ? .5 : length / 12.0;
                    out.putIfAbsent(n, new GrandStaffPulseClock.Placement(tick / 12.0, duration, span));
                }
                tick += length;
            }
            int beat = 0;
            for (var col : plan.chords) {
                for (var n : col) out.putIfAbsent(n, new GrandStaffPulseClock.Placement(beat, 1, span));
                beat += span - 1;
            }
        });
    }
}
