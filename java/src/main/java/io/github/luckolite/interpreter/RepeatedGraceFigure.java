// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

/** Recover repeated ornamental runs from an independently recognized grace figure. */
final class RepeatedGraceFigure {
    private RepeatedGraceFigure() {}

    private record Figure(List<Integer> run, ScoreNoteEvent principal) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score) {
        if (score.meterChanges().size() != 1 || score.openingPickup() || score.notes().size() > 512) return score;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.denominator() != 8 || meter.numerator() < 6
                || meter.numerator() % 3 != 0 || score.notes().stream().noneMatch(ScoreNoteTiming::grace)) return score;
        var notes = score.notes();
        var rows = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1) return score;
            rows.computeIfAbsent(2 * n.measureIndex() + n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        var examples = new ArrayList<Figure>();
        var candidates = new ArrayList<Figure>();
        for (var row : rows.values()) {
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            for (int i = 2; i < row.size(); i++) {
                var end = notes.get(row.get(i));
                if (!dotted(end)) continue;
                int j = i;
                while (j > 0) {
                    var n = notes.get(row.get(j - 1));
                    var next = notes.get(row.get(j));
                    float dx = next.positionInMeasure() - n.positionInMeasure();
                    if (j < i && ScoreNoteTiming.grace(next) != ScoreNoteTiming.grace(n)) break;
                    if (dx < .015f || dx > .08f || n.beamCount() < 1 || n.beamCount() > 3
                            || n.augmentationDots() != 0 || n.stemDirection() * end.stemDirection() < 0
                            || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                            || n.tupletDivisor() != 1 || n.tiedFromPrevious() || n.boundaryTies() != 0
                            || n.followingRestBeats() != 0 || NoteOrnament.tremoloBeams(n.articulations()) != 0) break;
                    j--;
                }
                if (i - j < 2 || i - j > 5) continue;
                var run = row.subList(j, i);
                if (run.stream().allMatch(k -> ScoreNoteTiming.grace(notes.get(k)) && notes.get(k).beamCount() == 2))
                    examples.add(new Figure(run, end));
                else if (run.stream().noneMatch(k -> ScoreNoteTiming.grace(notes.get(k))))
                    candidates.add(new Figure(run, end));
            }
        }
        if (examples.isEmpty() || candidates.isEmpty()) return score;
        var edits = new HashMap<Integer, ScoreNoteEvent>();
        var measures = new java.util.HashSet<Integer>();
        for (var f : candidates) {
            if (examples.stream().noneMatch(e -> same(notes, f, e))) continue;
            if (f.run.stream().anyMatch(score.clockContextSource()::ownsNote)) continue;
            measures.add(f.principal.measureIndex());
            for (var e : examples) if (same(notes, f, e)) measures.add(e.principal.measureIndex());
            for (int i : f.run) {
                var n = notes.get(i);
                edits.put(i, n.withBeamCount(2).withArticulations(n.articulations() | NoteOrnament.GRACE));
            }
        }
        if (edits.isEmpty()) return score;
        // A missing dot on one head cannot shorten a simultaneous dotted chord.
        for (var row : rows.values()) for (int id : row) {
            var n = notes.get(id);
            if (!dotted(n) || !measures.contains(n.measureIndex()) || row.size() > 32) continue;
            for (int j : row) {
                var other = notes.get(j);
                if (j == id || Math.abs(other.positionInMeasure() - n.positionInMeasure()) > .012
                        || score.clockContextSource().ownsNote(j) || other.crossStaffBeam()
                        || other.tupletDivisor() != 1 || other.kind() != ScoreNoteEvent.Kind.PITCHED
                        || other.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || NoteOrnament.tremoloBeams(other.articulations()) != 0
                        || other.tiedFromPrevious() || other.boundaryTies() != 0 || ScoreNoteTiming.grace(other)) continue;
                boolean shared = other.stemDirection() == n.stemDirection() && other.beamCount() == 0
                        && other.unbeamedDurationBeats() == 1 && other.augmentationDots() == 0;
                boolean alias = other.stemDirection() == 0 && other.beamCount() > 0
                        && other.beamCount() <= 2 && other.augmentationDots() <= 1;
                if (shared || alias) edits.put(j, other.withBeamDotsAndStem(0, 1, n.stemDirection(), 1));
            }
        }
        var beams = score.beamSource().resolve();
        for (var g : beams.groups())
            for (var c : g.columns()) for (int i : c.owners()) if (edits.containsKey(i)) return score;
        for (var c : beams.detachedColumns())
            for (int id : c.owners()) if (edits.containsKey(id)) return score;
        var revised = new ArrayList<>(notes);
        edits.forEach(revised::set);
        return score.withNotes(revised, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource().withoutNoteObservations(edits.keySet()));
    }

    private static boolean same(List<ScoreNoteEvent> notes, Figure a, Figure b) {
        if (a.run.size() != b.run.size() || a.principal.staffIndex() != b.principal.staffIndex()
                || a.principal.measureIndex() == b.principal.measureIndex()
                || a.principal.stemDirection() != b.principal.stemDirection()) return false;
        for (int i = 0; i < a.run.size(); i++) {
            var x = notes.get(a.run.get(i));
            var y = notes.get(b.run.get(i));
            if (x.staffStep() - a.principal.staffStep() != y.staffStep() - b.principal.staffStep()) return false;
            double ratio = (x.positionInMeasure() - a.principal.positionInMeasure())
                    / (y.positionInMeasure() - b.principal.positionInMeasure());
            if (ratio < .65 || ratio > 1.55) return false;
        }
        return true;
    }

    static boolean dotted(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                && n.augmentationDots() == 1 && n.tupletDivisor() == 1 && !n.crossStaffBeam()
                && n.stemDirection() != 0 && !ScoreNoteTiming.grace(n);
    }

    // The ornamental prefix does not occupy a metric slot. Use only a complete
    // dotted pulse, supported by a separate chord in the other hand.
    static double dottedBeat(ScoreNoteEvent target, List<ScoreNoteEvent> all, float beats) {
        if (beats != 4.5f || target.staffCount() != 2 || !dotted(target)) return Double.NaN;
        int grace = 0, hands = 0;
        int[] masks = new int[2];
        var row = ScoreNoteTiming.measureNotes(target, all);
        if (row.size() > 40) return Double.NaN;
        for (var n : row) {
            if (n.staffIndex() < 0 || n.staffIndex() > 1 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tiedFromPrevious()) return Double.NaN;
            if (ScoreNoteTiming.grace(n)) {
                if (n.beamCount() != 2) return Double.NaN;
                grace++;
                continue;
            }
            if (!dotted(n)) {
                if (n.positionInMeasure() >= .30) return Double.NaN;
                continue;
            }
            int slot = (int) (3 * n.positionInMeasure());
            if (slot >= 3 || Math.abs(3 * n.positionInMeasure() - slot - .28) > .37) return Double.NaN;
            masks[n.staffIndex()] |= 1 << slot;
            hands |= 1 << n.staffIndex();
        }
        if (grace < 2 || hands != 3 || ((masks[0] | masks[1]) & 6) != 6) return Double.NaN;
        return 1.5 * (int) (3 * target.positionInMeasure());
    }
}
