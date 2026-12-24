// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Resolve simultaneous attacks once for both hands, with independent held voices. */
final class SharedSubdivisionGrid {
    private SharedSubdivisionGrid() {}
    private static final class Column {
        final float x;
        final List<Integer> owners = new ArrayList<>();
        int hands;
        Column(float x) { this.x = x; }
        int highest(List<ScoreNoteEvent> notes, int hand) {
            int best = -1;
            for (int i : owners) {
                var n = notes.get(i);
                if (n.staffIndex() == hand && (best < 0 || n.staffStep() > notes.get(best).staffStep())) best = i;
            }
            return best;
        }
    }

    private record Row(int bar, List<Column> cols, List<Integer> order) {}
    private record Plan(Row row, List<Integer> sizes, BitSet straight) {}

    private static List<Row> rows(ScorePageInterpretation score) {
        var rows = new ArrayList<Row>();
        for (int m = 0; m < score.measures().size(); m++)
            rows.add(new Row(m, new ArrayList<>(), new ArrayList<>()));
        var notes = score.notes();
        for (int i = 0; i < notes.size(); i++) {
            int bar = notes.get(i).measureIndex();
            if (bar < 0 || bar >= rows.size()) return List.of();
            rows.get(bar).order.add(i);
        }
        for (var row : rows) {
            row.order.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            Column c = null;
            for (int i : row.order) {
                var n = notes.get(i);
                if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.beamCount() > 0 && NoteOrnament.tremoloBeams(n.articulations()) != 0
                        || n.augmentationDots() != 0 || n.beamCount() > 2
                        || n.tupletDivisor() != 1 && (n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2) || ScoreNoteTiming.grace(n)) {
                    row.cols.clear();
                    break;
                }
                if (c == null || n.positionInMeasure() - c.x > .030f) {
                    c = new Column(n.positionInMeasure());
                    row.cols.add(c);
                }
                c.owners.add(i);
                c.hands |= 1 << n.staffIndex();
            }
        }
        return rows;
    }

    // A sustained outer voice and a moving lower voice share the first
    // attack. A rearticulation after the middle note closes the beat.
    private static boolean overlap(List<ScoreNoteEvent> notes, List<Column> cols, int k) {
        if (k + 3 > cols.size()) return false;
        Column a = cols.get(k), b = cols.get(k + 1), c = cols.get(k + 2);
        if (a.owners.size() < 4 || c.owners.size() < 3 || b.owners.size() >= a.owners.size()) return false;
        int evidence = 0;
        for (int hand = 0; hand < 2; hand++) {
            var first = notes.get(a.highest(notes, hand));
            var last = notes.get(c.highest(notes, hand));
            if (Math.abs(first.staffStep() - last.staffStep()) > 1) return false;
            if (first.stemDirection() > 0 && first.beamCount() == 0) evidence += 2;
            if (first.stemDirection() > 0 && last.stemDirection() > 0) evidence++;
            if (first.staffStep() - notes.get(b.highest(notes, hand)).staffStep() >= 2) evidence++;
        }
        return evidence >= 3;
    }

    private static void divide(List<ScoreNoteEvent> notes, Row row, int col, int beats,
            List<Integer> prefix, List<List<Integer>> solutions) {
        if (solutions.size() > 1) return;
        int left = row.cols.size() - col;
        if (left < 2 * beats || left > 3 * beats) return;
        if (beats == 0) {
            solutions.add(List.copyOf(prefix));
            return;
        }
        for (int size = 2; size <= Math.min(3, left); size++) {
            if (size == 3 && !overlap(notes, row.cols, col)) continue;
            boolean ok = true;
            for (int j = col; j < col + size; j++) for (int i : row.cols.get(j).owners) {
                var n = notes.get(i);
                if (NoteOrnament.tremoloBeams(n.articulations()) != 0) ok = false;
                if (size == 2 && (n.tupletDivisor() == 3 || n.beamCount() != 1)) ok = false;
            }
            if (!ok) continue;
            prefix.add(size);
            divide(notes, row, col + size, beats - 1, prefix, solutions);
            prefix.remove(prefix.size() - 1);
        }
    }

    // A repeated downstem chord establishes all three attacks. A separate
    // upstem lying between its second and third attacks belongs to a duple voice.
    private static BitSet straightPairs(Row row, List<ScoreNoteEvent> notes) {
        var straight = new BitSet();
        for (int k = 0; k + 2 < row.cols.size(); k += 3) {
            var first = row.cols.get(k);
            var middle = row.cols.get(k + 1);
            var last = row.cols.get(k + 2);
            for (int staff = 0; staff < 2; staff++) {
                int a = first.highest(notes, staff), b = middle.highest(notes, staff), c = last.highest(notes, staff);
                if (a < 0 || b < 0 || c < 0) continue;
                var upper = notes.get(a);
                var inner = notes.get(b);
                var end = notes.get(c);
                if (upper.stemDirection() != 1 || end.stemDirection() != 1 || inner.stemDirection() != -1
                        || upper.beamCount() != 1 || end.beamCount() != 1 || inner.beamCount() != 1
                        || Math.min(upper.staffStep(), end.staffStep()) < inner.staffStep() + 3
                        || upper.tiedFromPrevious() || end.tiedFromPrevious()) continue;
                int firstPitch = Integer.MIN_VALUE;
                for (int owner : middle.owners) {
                    var root = notes.get(owner);
                    if (root.staffIndex() != staff || root.stemDirection() != -1 || root.beamCount() != 1) continue;
                    var left = repeatedTone(first, root, notes);
                    var right = repeatedTone(last, root, notes);
                    if (left == null || right == null) continue;
                    float start = left.positionInMeasure(), range = right.positionInMeasure() - start;
                    float second = (end.positionInMeasure() - start) / range;
                    if (range > 0 && Math.abs(upper.positionInMeasure() - start) <= range * .06f
                            && Math.abs((root.positionInMeasure() - start) / range - .5f) <= .07f
                            && second >= .62f && second <= .89f) {
                        if (firstPitch == Integer.MIN_VALUE) firstPitch = root.staffStep();
                        else if (firstPitch != root.staffStep()) {
                            straight.set(a);
                            straight.set(c);
                            break;
                        }
                    }
                }
            }
        }
        return straight;
    }

    private static ScoreNoteEvent repeatedTone(Column col, ScoreNoteEvent root, List<ScoreNoteEvent> notes) {
        for (int index : col.owners) {
            var n = notes.get(index);
            if (n.staffIndex() == root.staffIndex() && n.staffStep() == root.staffStep()
                    && n.stemDirection() == -1 && n.beamCount() == 1) return n;
        }
        return null;
    }

    // A uniform grid needs a fully marked neighbor and regular spacing.
    // Unbeamed notes on the pulse can belong to a slower accompaniment.
    private static boolean continuation(Row row, int beats, List<ScoreNoteEvent> notes,
            List<Row> rows, boolean timing, BitSet straight) {
        if (row.cols.size() != beats * 3) return false;
        int eighths = 0;
        for (int i : row.order) {
            var n = notes.get(i);
            if (n.beamCount() > 1 || !timing && n.tupletDivisor() != 1) return false;
            if (n.beamCount() == 1) {
                if (timing && n.tupletDivisor() != 3 && !straight.get(i)) return false;
                eighths++;
            }
        }
        if (eighths * 4 < 3 * row.order.size()) return false;
        float first = row.cols.get(0).x, last = row.cols.get(row.cols.size() - 1).x;
        float step = (last - first) / (row.cols.size() - 1);
        if (first > 2.25 * step || last < .82f) return false;
        for (int i = 0; i < row.cols.size(); i++)
            if (Math.abs(row.cols.get(i).x - first - i * step) > .48 * step) return false;
        for (int index : new int[]{row.bar - 1, row.bar + 1}) {
            if (index < 0 || index >= rows.size()) continue;
            var neighbor = rows.get(index);
            if (neighbor.cols.size() == beats * 3 && neighbor.cols.stream().allMatch(c ->
                    c.owners.stream().anyMatch(i -> notes.get(i).tupletDivisor() == 3
                            && notes.get(i).beamCount() == 1))) return true;
        }
        return false;
    }

    private static List<Plan> solve(ScorePageInterpretation score, boolean timing) {
        var notes = score.notes();
        if (score.measures().size() < 2 || notes.size() < 12 || score.meterChanges().size() > 1
                || notes.stream().noneMatch(n -> n.staffCount() == 2 && n.tupletDivisor() == 3)) return List.of();
        int beats = 4;
        if (!score.meterChanges().isEmpty()) {
            var meter = score.meterChanges().get(0);
            if (meter.measureIndex() != 0 || meter.denominator() != 4
                    || meter.numerator() < 2 || meter.numerator() > 6) return List.of();
            beats = meter.numerator();
        }
        var plans = new ArrayList<Plan>();
        var all = rows(score);
        boolean mixed = false;
        for (var row : all) {
            int count = row.cols.size();
            if (count < 3 || count > beats * 3 || score.measures().get(row.bar).cadenceQuarterBeats() != 0) continue;
            var straight = count == beats * 3 ? straightPairs(row, notes) : null;
            if (continuation(row, beats, notes, all, timing, straight)) {
                plans.add(new Plan(row, java.util.Collections.nCopies(beats, 3), straight));
                continue;
            }
            if (row.cols.stream().anyMatch(c -> c.hands != 3)) continue;
            int span = row.bar == 0 && count == 3 ? 1 : beats;
            if (span == 1 && !shortOpening(score)) continue;
            var solutions = new ArrayList<List<Integer>>();
            divide(notes, row, 0, span, new ArrayList<>(), solutions);
            if (solutions.size() != 1 || !solutions.get(0).contains(3)) continue;
            var sizes = solutions.get(0);
            if (span == beats && sizes.contains(2)
                    && row.order.stream().anyMatch(i -> notes.get(i).tupletDivisor() == 3)) mixed = true;
            plans.add(new Plan(row, sizes, null));
        }
        // An incomplete opening bar alone is never evidence for a pickup.
        if (!mixed) plans.removeIf(p -> p.straight == null);
        return plans;
    }

    private static boolean shortOpening(ScorePageInterpretation score) {
        var a = score.measures().get(0);
        var b = score.measures().get(1);
        return score.firstMeasureNumber() <= 1 && b.left() > a.right()
                && a.right() - a.left() < .6f * (b.right() - b.left())
                && score.rests().stream().noneMatch(r -> r.measureIndex() == 0);
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score) {
        var plans = solve(score, false);
        if (plans.isEmpty()) return score;
        var notes = new ArrayList<>(score.notes());
        var continued = new BitSet();
        for (var plan : plans) {
            if (plan.straight != null) continued.set(plan.row.bar);
            var straight = plan.straight;
            int k = 0;
            for (int size : plan.sizes) {
                for (int j = 0; j < size; j++) {
                    var c = plan.row.cols.get(k++);
                    if (size == 2) continue;
                    for (int i : c.owners) {
                        var n = notes.get(i);
                        if (plan.straight != null) {
                            if (straight.get(i)) continue;
                            if (n.beamCount() == 0 && (j == 0 || NoteOrnament.tremoloBeams(n.articulations()) != 0)) continue;
                            n = n.withLeadingRest(n.leadingRestBeats() * 2 / 3)
                                    .withFollowingRest(n.followingRestBeats() * 2 / 3);
                        } else {
                            boolean held = j == 0 && c.highest(notes, n.staffIndex()) == i;
                            n = n.withBeamDotsAndStem(held ? 0 : 1, 0, held ? 1 : n.stemDirection(), held ? 1 : 0);
                        }
                        notes.set(i, n.withTupletRatio(3, 2));
                    }
                }
            }
        }
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        var rests = new ArrayList<>(score.rests());
        for (int i = 0; i < rests.size(); i++) {
            var r = rests.get(i);
            if (r.kind() == ScoreRestEvent.Kind.LITERAL && r.durationBeats() == .5
                    && r.measureIndex() >= 0 && continued.get(r.measureIndex()))
                rests.set(i, new ScoreRestEvent(r.measureIndex(), r.positionInMeasure(), r.pageY(),
                        r.pageHeight(), r.staffIndex(), r.staffCount(), 1.0 / 3));
        }
        return score.withNotes(notes, owners).withRests(rests).withOpeningPickup(score.openingPickup()
                || plans.get(0).row.bar == 0 && plans.get(0).sizes.size() == 1);
    }

    static double pickup(ScorePageInterpretation score, float nominal) {
        if (!score.openingPickup() || nominal <= 1 || score.firstMeasureNumber() > 1) return Double.NaN;
        for (var plan : solve(score, true)) {
            if (plan.row.bar == 0 && plan.sizes.size() == 1
                    && plan.row.order.stream().allMatch(i -> score.notes().get(i).tupletDivisor() == 3))
                return 1;
        }
        return Double.NaN;
    }

    // At the turn of a mirrored run one printed head can carry both
    // shafts. Keep independent sustained notes elsewhere in the measure.
    private static void mirroredTurn(List<ScoreNoteEvent> sorted,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        int end = sorted.size() - 1;
        if (end < 14 || end > 54) return;
        var turn = sorted.get(end - 4);
        if (turn.beamCount() != 0 || turn.unbeamedDurationBeats() != 1
                || turn.positionInMeasure() < .63 || turn.stemDirection() == 0) return;
        float first = sorted.get(0).positionInMeasure(), last = sorted.get(end).positionInMeasure();
        float step = (last - turn.positionInMeasure()) / 2;
        if (step <= 0) return;
        int count = 1 + Math.round((last - first) / step);
        if (count < 8 || count > 24 || count % 4 != 0 || first > 1.5 * step || 1 - last > 1.5 * step) return;
        step = (last - first) / (count - 1);
        int[] hands = new int[count];
        var ending = new ScoreNoteEvent[5][2];
        int doubles = 0;
        for (var n : sorted) {
            double at = (n.positionInMeasure() - first) / step;
            int i = (int) Math.round(at);
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || Math.abs(i - at) > .2 || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                    || n.crossStaffBeam() || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.augmentationDots() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
            if (i == count - 3 && n != turn) return;
            if (i >= count - 5) {
                var pair = ending[i - (count - 5)];
                if (pair[n.staffIndex()] != null) return;
                pair[n.staffIndex()] = n;
            }
            hands[i] |= 1 << n.staffIndex();
            if (n.beamCount() == 2) doubles++;
        }
        if (doubles < 2 * count - 5) return;
        for (int i = 0; i < count; i++) if (i != count - 3 && hands[i] != 3) return;
        for (int hand = 0; hand < 2; hand++) {
            int stem = hand == turn.staffIndex() ? turn.stemDirection() : -turn.stemDirection();
            for (int i = 0; i < 2; i++) {
                var left = ending[i][hand];
                var right = ending[4 - i][hand];
                if (left.staffStep() != right.staffStep() || left.stemDirection() != stem
                        || right.stemDirection() != stem || right.beamCount() != 2 || left.beamCount() == 0) return;
            }
        }
        out.putIfAbsent(turn, new GrandStaffPulseClock.Placement((count - 3) * .25, .25, count / 4));
    }

    // Two runs on the same printed grid can have a shared unison head in one
    // column. Keep its place in both voices when a rail or dot is misread.
    static void alignedSixteenths(List<ScoreNoteEvent> sorted,
            Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        mirroredTurn(sorted, out);
        int count = (sorted.size() + 1) / 2;
        if (count < 8 || count > 24 || count % 4 != 0) return;
        double first = sorted.get(0).positionInMeasure();
        double last = sorted.get(sorted.size() - 1).positionInMeasure();
        double step = (last - first) / (count - 1);
        if (step <= 0 || first > step * 1.6 || 1 - last > step * 1.6) return;
        int[] seen = new int[count], beams = new int[2], stems = new int[2];
        ScoreNoteEvent priorHead = null;
        int dots = 0;
        for (var n : sorted) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.tiedFromPrevious()
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0
                    || n.beamCount() > 2) return;
            double at = (n.positionInMeasure() - first) / step;
            int i = (int) Math.round(at), hand = n.staffIndex();
            if (i > 0 && i < count - 1 && hand == 0 && seen[i] == 1 && n.stemDirection() == -1
                    && n.beamCount() == 2 && n.augmentationDots() == 0 && priorHead != null
                    && priorHead.positionInMeasure() == n.positionInMeasure()
                    && priorHead.staffIndex() == 0 && priorHead.staffStep() == n.staffStep()
                    && priorHead.stemDirection() == 1 && priorHead.beamCount() == 2
                    && priorHead.augmentationDots() == 0 && priorHead.writtenAccidental() == n.writtenAccidental())
                hand = 1;
            priorHead = n;
            if (Math.abs(i - at) > .24 || (seen[i] & (1 << hand)) != 0) return;
            seen[i] |= 1 << hand;
            dots += n.augmentationDots();
            if (dots > 1 || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1) return;
            if (n.beamCount() == 2) beams[hand]++;
            if (n.stemDirection() != 0) {
                if (stems[hand] != 0 && stems[hand] != n.stemDirection()) return;
                stems[hand] = n.stemDirection();
            }
            var prior = out.get(n);
            if (prior != null && (prior.onset() != i * .25 || prior.duration() != .25)) return;
        }
        if (Math.min(beams[0], beams[1]) < count - 2 || stems[0] * stems[1] != -1) return;
        for (var n : sorted) {
            long i = Math.round((n.positionInMeasure() - first) / step);
            out.put(n, new GrandStaffPulseClock.Placement(i * .25, .25, count / 4));
        }
    }

    static void place(ScorePageInterpretation score, Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        var notes = score.notes();
        for (var plan : solve(score, true)) {
            var straight = plan.straight;
            int k = 0, beat = 0;
            for (int size : plan.sizes) {
                for (int j = 0; j < size; j++) for (int i : plan.row.cols.get(k++).owners) {
                    var n = notes.get(i);
                    if (NoteOrnament.tremoloBeams(n.articulations()) != 0) continue;
                    if (straight != null && straight.get(i)) {
                        out.put(n, new GrandStaffPulseClock.Placement(beat + (j == 0 ? 0 : .5), .5, plan.sizes.size()));
                        continue;
                    }
                    out.put(n, new GrandStaffPulseClock.Placement(beat + j / (double) size,
                            ScoreNoteTiming.writtenDurationBeats(n), plan.sizes.size()));
                }
                beat++;
            }
        }
    }
}
