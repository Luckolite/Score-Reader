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

    // A primary bridge linking adjacent attacks supports the repeated eighths.
    // Leave hooks, extra levels, chord owners and incomplete source maps alone.
    private static boolean primaryRun(ScoreBeamSource.ResolvedGroup group, List<Integer> row) {
        if (row == null || group.columns().size() > 3 || !group.source().hooks().isEmpty()
                || group.source().tupletMark() != null) return false;
        int prior = -1;
        for (var column : group.columns()) {
            if (!column.usable() || column.source().members().size() != 1) return false;
            int position = row.indexOf(column.owners().get(0));
            if (position < row.size() - 3 || prior >= 0 && position != prior + 1) return false;
            prior = position;
        }
        for (int mask : group.source().bridges()) if (mask != 1) return false;
        return true;
    }

    private record Figure(List<Integer> run, ScoreNoteEvent principal) {}

    // In a repeated eighth-note line the principal attacks retain their
    // alignment even when a small slashed pickup loses its grace marking
    // or a staff rule is read as a second beam.
    private static ScorePageInterpretation repeatedEighths(ScorePageInterpretation score,
            byte[] labels, int w, int h) {
        var notes = score.notes();
        if (notes.isEmpty() || notes.get(0).staffCount() < 3 || labels == null || labels.length != (long) w * h
                || score.meterChanges().size() != 1 || notes.size() > 2048) return score;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.denominator() != 8 || meter.numerator() != 3) return score;
        record Part(int bar, int staff) {}
        var rows = new HashMap<Part, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            rows.computeIfAbsent(new Part(n.measureIndex(), n.staffIndex()), k -> new ArrayList<>()).add(i);
        }
        for (var r : score.rests()) rows.remove(new Part(r.measureIndex(), r.staffIndex()));
        var edits = new HashMap<Integer, ScoreNoteEvent>();
        var clean = new ArrayList<List<Integer>>();
        var damaged = new ArrayList<List<Integer>>();
        rows: for (var row : rows.values()) {
            if (row.size() != 3 && row.size() != 4) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            int first = row.size() - 3;
            var a = notes.get(row.get(first));
            int m = a.measureIndex();
            if (m < 0 || m >= score.measures().size() || m == 0 && score.openingPickup()
                    || score.measures().get(m).cadenceQuarterBeats() != 0) continue;
            int repairs = 0;
            for (int i = 0; i < row.size(); i++) {
                var n = notes.get(row.get(i));
                if (n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.tupletDivisor() != 1
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.crossStaffBeam() || n.augmentationDots() != 0) continue rows;
                if (i < first) {
                    if (n.positionInMeasure() > .15f || n.beamCount() > 1) continue rows;
                    if (!ScoreNoteTiming.grace(n)) repairs++;
                    else if ((n.articulations() & NoteOrnament.GRACE_SLASH) == 0) continue rows;
                } else {
                    if (ScoreNoteTiming.grace(n) || n.beamCount() < 1 || n.beamCount() > 2
                            || n.stemDirection() == 0 || n.stemDirection() != a.stemDirection()) continue rows;
                    if (n.beamCount() == 2) repairs++;
                    if (i > first) {
                        float distance = n.positionInMeasure() - notes.get(row.get(i - 1)).positionInMeasure();
                        if (distance < .20f || distance > .4f) continue rows;
                    }
                }
            }
            if (repairs == 0) clean.add(row);
            else if (repairs == 1) damaged.add(row);
        }
        // Match the entire contour on the same staff. Only one printed value
        // may be in doubt, and any conflicting printed beam vetoes the change.
        for (var row : damaged) {
            boolean match = false;
            candidates: for (var other : clean) {
                if (other.size() != row.size()) continue;
                for (int i = 0; i < row.size(); i++) {
                    var n = notes.get(row.get(i));
                    var ref = notes.get(other.get(i));
                    if (n.staffIndex() != ref.staffIndex() || n.staffStep() != ref.staffStep()
                            || n.staffCount() != ref.staffCount() || n.stemDirection() != ref.stemDirection() && (i > 0 || row.size() == 3)
                            || Math.abs(n.positionInMeasure() - ref.positionInMeasure()) > .075f) continue candidates;
                }
                match = true;
                break;
            }
            if (!match) continue;
            for (int i : row) {
                var n = notes.get(i);
                if (score.clockContextSource().ownsNote(i)) continue;
                if (n.beamCount() == 2 && NoteOrnament.tremoloBeams(n.articulations()) == 0)
                    edits.put(i, n.withBeamCount(1));
                if (row.size() != 4 || i != row.get(0) || n.stemDirection() != 0 || ScoreNoteTiming.grace(n)) continue;
                var bar = score.measures().get(n.measureIndex());
                var principal = notes.get(row.get(1));
                int radius = Math.min(32, (int) (.35 * (principal.positionInMeasure() - n.positionInMeasure())
                        * w * (bar.right() - bar.left())));
                if (radius < 5) continue;
                int small = area(n, bar, labels, w, h, radius);
                int normal = area(principal, bar, labels, w, h, radius);
                if (small >= 12 && small > .2 * normal && small < .62 * normal)
                    edits.put(i, n.withBeamAndStem(1, 0, 0).withArticulations(n.articulations()
                            | NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH));
            }
        }
        if (edits.isEmpty()) return score;
        for (var group : score.beamSource().resolve().groups()) {
            for (var column : group.columns()) for (int i : column.owners()) {
                if (!edits.containsKey(i)) continue;
                var n = notes.get(i);
                if (n.beamCount() != 2 || !primaryRun(group, rows.get(new Part(n.measureIndex(), n.staffIndex()))))
                    edits.remove(i);
            }
        }
        if (edits.isEmpty()) return score;
        var revised = new ArrayList<>(notes);
        edits.forEach(revised::set);
        return score.withNotes(revised, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource().withoutNoteObservations(edits.keySet()));
    }


    // A compact ornamental beam may recur at another pitch after the same
    // tied rhythm. Match its contour, spacing and the time left in the bar.
    static ScorePageInterpretation afterTie(ScorePageInterpretation score) {
        if (score.notes().size() > 512 || score.beamSource().groups().isEmpty()
                || score.meterChanges().stream().anyMatch(m -> m.quarterBeats() != 4)
                || score.notes().stream().noneMatch(ScoreNoteTiming::grace)) return score;
        var notes = score.notes();
        var rows = new HashMap<Long, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            rows.computeIfAbsent((long) n.measureIndex() << 32 | n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        for (var r : score.rests()) rows.remove((long) r.measureIndex() << 32 | r.staffIndex());
        for (var row : rows.values()) row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var edits = new HashMap<Integer, ScoreNoteEvent>();
        examples: for (var group : score.beamSource().resolve().groups()) {
            if (group.columns().size() < 4 || group.columns().size() > 8) continue;
            var seed = new ArrayList<ScoreNoteEvent>();
            for (var c : group.columns()) {
                if (!c.usable() || c.owners().size() != 1) continue examples;
                var n = notes.get(c.owners().get(0));
                if (!ScoreNoteTiming.grace(n) || n.beamCount() != 1 || n.crossStaffBeam()) continue examples;
                seed.add(n);
            }
            var start = seed.get(0);
            if (start.measureIndex() < 0 || start.measureIndex() >= score.measures().size()) continue;
            var seedBar = score.measures().get(start.measureIndex());
            var source = rows.get((long) start.measureIndex() << 32 | start.staffIndex());
            if (source == null) continue;
            int pos = source.indexOf(group.columns().get(0).owners().get(0));
            if (pos < 2 || !notes.get(source.get(pos - 1)).tiedFromPrevious()
                    || notes.get(source.get(pos - 1)).staffStep() != start.staffStep()) continue;
            for (var row : rows.values()) {
                if (row.size() < seed.size() + 3 || row.size() > 24) continue;
                var first = notes.get(row.get(0));
                int m = first.measureIndex();
                if (m < 0 || m >= score.measures().size() || first.staffIndex() != seed.get(0).staffIndex()
                        || m == seed.get(0).measureIndex() || m == 0 && score.openingPickup()
                        || score.measures().get(m).cadenceQuarterBeats() != 0) continue;
                for (int j = 2; j + seed.size() < row.size(); j++) {
                    var before = notes.get(row.get(j - 2));
                    var tie = notes.get(row.get(j - 1));
                    if (!tie.tiedFromPrevious() || tie.staffStep() != before.staffStep()
                            || tie.staffStep() != notes.get(row.get(j)).staffStep()
                            || before.beamCount() != 1 || before.augmentationDots() != 0
                            || ScoreNoteTiming.grace(before) || ScoreNoteTiming.writtenDurationBeats(tie) != 1
                            || !sameTurn(notes, row, j, seed, seedBar, score.measures().get(m))
                            || row.subList(j - 2, j + seed.size()).stream().anyMatch(score.clockContextSource()::ownsNote))
                        continue;
                    edits.put(row.get(j - 2), before.withBeamAndStem(0, before.stemDirection(), 1));
                    for (int id : row.subList(j, j + seed.size())) {
                        var n = notes.get(id);
                        edits.put(id, n.withBeamCount(1).withArticulations(n.articulations() | NoteOrnament.GRACE));
                    }
                    break;
                }
            }
        }
        if (edits.isEmpty()) return score;
        var revised = new ArrayList<>(notes);
        edits.forEach(revised::set);
        return score.withNotes(revised, java.util.stream.IntStream.range(0, revised.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean sameTurn(List<ScoreNoteEvent> notes, List<Integer> row, int j, List<ScoreNoteEvent> seed,
            MeasureRegion seedBar, MeasureRegion bar) {
        double beats = 0;
        boolean relative = true, physical = true;
        double width = bar.right() - bar.left(), original = seedBar.right() - seedBar.left();
        for (int i = 0; i < row.size(); i++) {
            var n = notes.get(row.get(i));
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam() || n.boundaryTies() != 0
                    || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return false;
            if (i < j || i >= j + seed.size()) {
                if (!ScoreNoteTiming.grace(n)) beats += i == j - 2 ? 1 : ScoreNoteTiming.writtenDurationBeats(n);
                continue;
            }
            int k = i - j;
            if (n.beamCount() < 2 || n.beamCount() > 3 || n.augmentationDots() != 0 || n.tiedFromPrevious()
                    || n.articulations() != 0 || n.stemDirection() * seed.get(k).stemDirection() < 0) return false;
            if (k == 0) continue;
            var prev = notes.get(row.get(i - 1));
            double dx = n.positionInMeasure() - prev.positionInMeasure();
            double gap = seed.get(k).positionInMeasure() - seed.get(k - 1).positionInMeasure();
            // Different bar boundaries can change every fractional gap in the same direction.
            // Compare the complete figure in one coordinate system, never switch per interval.
            relative &= Math.abs(dx - gap) <= .022;
            physical &= width > 0 && original > 0 && gap > 0
                    && Math.abs(dx * width - gap * original) <= .15 * gap * original;
            if (dx < .015 || dx > .11 || !relative && !physical
                    || n.staffStep() - prev.staffStep() != seed.get(k).staffStep() - seed.get(k - 1).staffStep())
                return false;
        }
        return beats == 4;
    }


    // A small, isolated head between complete beams can consume written
    // time when its flag is mistaken for an ordinary eighth. Require a
    // closed bar without it and compare both neighboring head areas.
    static ScorePageInterpretation betweenBeams(ScorePageInterpretation score, byte[] labels, int w, int h) {
        score = afterTie(score);
        score = parallelPickups(score, labels, w, h);
        score = repeatedEighths(score, labels, w, h);
        if (labels == null || labels.length != (long) w * h || score.meterChanges().size() > 1
                || score.beamSource().groups().size() < 2) return score;
        var meter = score.meterChanges().isEmpty() ? null : score.meterChanges().get(0);
        if (meter != null && (meter.measureIndex() != 0 || meter.denominator() != 4
                || meter.numerator() < 2 || meter.numerator() > 6))
            return score;
        var notes = score.notes();
        var owners = new int[notes.size()];
        int group = 0;
        var source = score.beamSource().resolve();
        for (var g : source.groups()) {
            group++;
            for (var c : g.columns()) for (int id : c.owners())
                owners[id] = owners[id] == 0 && c.usable() && c.owners().size() == 1 ? group : -1;
        }
        for (var c : source.detachedColumns()) for (int id : c.owners()) owners[id] = -1;
        var rows = new HashMap<Long, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            long key = (long) n.measureIndex() << 32 | n.staffIndex();
            rows.computeIfAbsent(key, k -> new ArrayList<>()).add(i);
        }
        for (var r : score.rests()) rows.remove((long) r.measureIndex() << 32 | r.staffIndex());
        var edits = new HashMap<Integer, ScoreNoteEvent>();
        bars: for (var row : rows.values()) {
            if (row.size() < 5 || row.size() > 25) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            int m = notes.get(row.get(0)).measureIndex();
            if (m < 0 || m >= score.measures().size() || m == 0 && score.openingPickup()) continue;
            var bar = score.measures().get(m);
            if (bar.cadenceQuarterBeats() != 0) continue;
            int ticks = 0, isolated = -1;
            for (int j = 0; j < row.size(); j++) {
                int i = row.get(j);
                var n = notes.get(i);
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.beamCount() < 1 || n.beamCount() > 2
                        || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || ScoreNoteTiming.grace(n)
                        || n.crossStaffBeam() || owners[i] < 0 || n.tiedFromPrevious() || n.boundaryTies() != 0)
                    continue bars;
                if (owners[i] == 0) {
                    if (isolated >= 0 || n.beamCount() != 1 || j < 2 || j + 2 >= row.size()) continue bars;
                    isolated = j;
                } else ticks += n.beamCount() == 1 ? 2 : 1;
            }
            if (isolated < 0 || meter != null && ticks != meter.numerator() * 4) continue;
            int id = row.get(isolated), left = row.get(isolated - 1), right = row.get(isolated + 1);
            var n = notes.get(id);
            var a = notes.get(left);
            var b = notes.get(right);
            if (owners[left] == owners[right] || n.stemDirection() == 0 || n.stemDirection() != a.stemDirection()
                    || n.stemDirection() != b.stemDirection() || score.clockContextSource().ownsNote(id)) continue;
            // Before meter resolution, require an exact neighbor-note return
            // between two complete, independently beamed beats.
            if (meter == null) {
                if (ticks != 8 || a.staffStep() != b.staffStep() || Math.abs(a.staffStep() - n.staffStep()) != 1)
                    continue;
                int before = 0;
                for (int i = 0; i < isolated; i++) before += notes.get(row.get(i)).beamCount() == 1 ? 2 : 1;
                if (before != 4) continue;
            }
            double dx = Math.min(n.positionInMeasure() - a.positionInMeasure(), b.positionInMeasure() - n.positionInMeasure());
            int radius = Math.min(32, (int) (.35 * dx * w * (bar.right() - bar.left())));
            if (radius < 5) continue;
            int small = area(n, bar, labels, w, h, radius);
            int prior = area(a, bar, labels, w, h, radius);
            int next = area(b, bar, labels, w, h, radius);
            if (small < 12 || small > .60 * Math.min(prior, next) || small < .22 * Math.max(prior, next)
                    || Math.min(prior, next) < .75 * Math.max(prior, next)) continue;
            edits.put(id, n.withArticulations(n.articulations() | NoteOrnament.GRACE));
        }
        if (edits.isEmpty()) return score;
        var revised = new ArrayList<>(notes);
        edits.forEach(revised::set);
        return score.withNotes(revised, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource().withoutNoteObservations(edits.keySet()));
    }

    static int area(ScoreNoteEvent n, MeasureRegion bar, byte[] labels, int w, int h, int radius) {
        int x = Math.round((bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w);
        int y = Math.round(n.pageY() * h);
        if (x < radius || x + radius >= w || y < radius || y + radius >= h) return 0;
        int area = 0;
        for (int j = y - radius; j <= y + radius; j++)
            for (int i = x - radius; i <= x + radius; i++)
                if (labels[j * w + i] == OmrMeasurePostProcessor.NOTEHEAD) area++;
        return area;
    }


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

    // A reduced opening flag can be mistaken for an extra eighth. Require
    // parallel attacks in separate parts and a full bar without either flag.
    private static ScorePageInterpretation parallelPickups(ScorePageInterpretation score,
            byte[] labels, int w, int h) {
        if (labels == null || labels.length != (long) w * h || score.meterChanges().size() != 1
                || score.notes().size() > 1024) return score;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0) return score;
        var notes = score.notes();
        record Entry(int id, float attack, float principal) {}
        var candidates = new HashMap<Integer, List<Entry>>();
        var context = score.clockContextSource();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() < 3 || n.positionInMeasure() > .12f || n.beamCount() != 1
                    || n.stemDirection() != 1 || n.augmentationDots() != 0 || n.tiedFromPrevious()
                    || n.articulations() != 0 || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || context.ownsNote(i)) continue;
            var bar = score.measures().get(n.measureIndex());
            if (bar.cadenceQuarterBeats() != 0) continue;
            float width = w * (bar.right() - bar.left());
            double beats = 0;
            ScoreNoteEvent principal = null;
            boolean simple = true;
            float prior = n.positionInMeasure();
            for (var other : notes) {
                if (n == other || other.measureIndex() != n.measureIndex() || other.staffIndex() != n.staffIndex()) continue;
                if ((other.positionInMeasure() - prior) * width < 5 || other.staffCount() != n.staffCount()
                        || other.crossStaffBeam() || ScoreNoteTiming.grace(other)) {
                    simple = false;
                    break;
                }
                if (principal == null) principal = other;
                beats += ScoreNoteTiming.writtenDurationBeats(other);
                prior = other.positionInMeasure();
            }
            if (!simple || principal == null || principal.tiedFromPrevious()
                    || principal.beamCount() != 0 || principal.unbeamedDurationBeats() < 1) continue;
            for (var rest : score.rests()) {
                if (rest.measureIndex() != n.measureIndex() || rest.staffIndex() != n.staffIndex()) continue;
                if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.positionInMeasure() <= prior) simple = false;
                beats += rest.durationBeats();
            }
            if (!simple || Math.abs(beats - meter.quarterBeats()) > .01) continue;
            float delta = (principal.positionInMeasure() - n.positionInMeasure()) * width;
            if (delta < 12 || delta > 60) continue;
            int radius = Math.round(.45f * delta);
            int small = area(n, bar, labels, w, h, radius);
            int normal = area(principal, bar, labels, w, h, radius);
            if (small < 12 || small * 5 < normal || small * 5 > normal * 3) continue;
            candidates.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>())
                    .add(new Entry(i, n.positionInMeasure() * width, principal.positionInMeasure() * width));
        }
        var edits = new HashMap<Integer, ScoreNoteEvent>();
        for (var row : candidates.values()) for (var a : row) for (var b : row) {
            var note = notes.get(a.id());
            if (note.staffIndex() != notes.get(b.id()).staffIndex() && Math.abs(a.attack() - b.attack()) <= 3
                    && Math.abs(a.principal() - b.principal()) <= 4)
                edits.put(a.id(), note.withArticulations(NoteOrnament.GRACE));
        }
        if (edits.isEmpty()) return score;
        var revised = new ArrayList<>(notes);
        edits.forEach(revised::set);
        return score.withNotes(revised, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(context.withoutNoteObservations(edits.keySet()));
    }
}
