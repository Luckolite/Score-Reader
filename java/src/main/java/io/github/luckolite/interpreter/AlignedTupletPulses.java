// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/** Solve recurring triplet subdivisions against a complete independent printed staff clock.
 * Literal notes and rests fix physical time anchors; the moving hand can be irregularly
 * spaced without stretching their written durations over the bar. */
final class AlignedTupletPulses {
    private AlignedTupletPulses() {}

    private record Attack(double position, double duration, List<Integer> owners) {}
    private record Anchor(double time, double position) {}
    private record Clock(List<Anchor> anchors, Map<Integer, GrandStaffPulseClock.Placement> placements) {}
    private record Slot(int offset, List<Integer> owners, double residual) {}
    private record Fit(int divisions, int attacks, double depthError, double residual,
                       Map<Integer, GrandStaffPulseClock.Placement> placements,
                       Set<Integer> moving) {}
    private record Decision(Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> placements,
                            Map<Integer, Integer> subdivisions) {}

    static ScorePageInterpretation reconcile(ScorePageInterpretation score, int page, ScoreMeterChange inherited) {
        if (page > 0 && inherited == null && score.meterChanges().isEmpty()) return score;
        var decision = solve(score, inherited);
        if (decision.subdivisions().isEmpty()) return score;
        var notes = new ArrayList<>(score.notes());
        boolean changed = false;
        for (var entry : decision.subdivisions().entrySet()) {
            int index = entry.getKey(), beams = entry.getValue() == 3 ? 1 : 2;
            var note = notes.get(index);
            if (note.beamCount() == beams && note.augmentationDots() == 0
                    && note.tupletDivisor() == 3 && note.tupletNormalNotes() == 2) continue;
            notes.set(index, note.withBeamDotsAndStem(beams, 0, note.stemDirection())
                    .withTupletRatio(3, 2));
            changed = true;
        }
        return changed ? score.withNotes(notes, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource()) : score;
    }

    // A change of stem direction can split a continuous run into two explicitly
    // numbered beams. Require both numerals, both physical rails and an isolated
    // voice. A fingering, detached column or single OCR hit cannot change time.
    static ScorePageInterpretation numberedRun(ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Word> words) {
        if (words.stream().noneMatch(w -> "6".equals(w.text()))
                || words.stream().noneMatch(w -> "3".equals(w.text()))) return score;
        var runs = numberedLanes(score, false);
        if (runs.isEmpty()) return score;
        var notes = new ArrayList<>(score.notes());
        boolean changed = false;
        for (var ids : runs) {
            var region = score.measures().get(notes.get(ids.get(0)).measureIndex());
            if (!numberAboveBeam(notes, ids.subList(0, 6), region, words)
                    || !numberAboveBeam(notes, ids.subList(6, 9), region, words)) continue;
            for (int i = 0; i < ids.size(); i++) {
                int id = ids.get(i);
                notes.set(id, notes.get(id).withTupletRatio(i < 6 ? 6 : 3, i < 6 ? 4 : 2));
            }
            changed = true;
        }
        return changed ? score.withNotes(notes, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource()) : score;
    }

    private static boolean numberAboveBeam(List<ScoreNoteEvent> notes, List<Integer> ids,
            MeasureRegion bar, List<PlayingTechniqueDetector.Word> words) {
        var first = notes.get(ids.get(0));
        var last = notes.get(ids.get(ids.size() - 1));
        float center = bar.left() + (first.positionInMeasure() + last.positionInMeasure())
                * .5f * (bar.right() - bar.left());
        float width = (last.positionInMeasure() - first.positionInMeasure()) * (bar.right() - bar.left());
        float y = (first.pageY() + last.pageY()) * .5f;
        int hits = 0;
        for (var word : words) {
            if (!Integer.toString(ids.size()).equals(word.text())) continue;
            float height = word.bottom() - word.top();
            float lift = ((word.top() + word.bottom()) * .5f - y) * first.stemDirection();
            if (height > 0 && lift < -height && lift > -5 * height
                    && word.top() >= bar.top() && word.bottom() <= bar.bottom()
                    && Math.abs((word.left() + word.right()) * .5f - center) < width * .20f) hits++;
        }
        return hits == 1;
    }

    private static List<List<Integer>> numberedLanes(ScorePageInterpretation score, boolean marked) {
        if (score.beamSource().groups().size() < 2 || score.notes().size() < 9
                || score.notes().size() > 20000) return List.of();
        var notes = score.notes();
        var lanes = new HashMap<Long, List<Integer>>();
        var rails = new HashSet<List<Integer>>();
        for (var group : score.beamSource().resolve().groups()) {
            int count = group.columns().size();
            if ((count == 3 || count == 6) && group.source().hooks().isEmpty()
                    && group.source().bridges().stream().allMatch(mask -> mask == 3)
                    && group.columns().stream().allMatch(c -> c.usable() && c.owners().size() == 1))
                rails.add(group.columns().stream().map(c -> c.owners().get(0)).toList());
        }
        if (rails.size() < 2) return List.of();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            lanes.computeIfAbsent(((long)n.measureIndex() << 32) | n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        for (var r : score.rests()) lanes.remove(((long)r.measureIndex() << 32) | r.staffIndex());
        var runs = new ArrayList<List<Integer>>();
        lane: for (var ids : lanes.values()) {
            if (ids.size() != 9) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            if (!rails.contains(ids.subList(0, 6)) || !rails.contains(ids.subList(6, 9))) continue;
            var first = notes.get(ids.get(0));
            if (first.positionInMeasure() > .15f || first.stemDirection() == 0 || first.measureIndex() < 0
                    || first.measureIndex() >= score.measures().size()
                    || first.measureIndex() == 0 && score.openingPickup()) continue;
            float last = -1;
            for (int i = 0; i < ids.size(); i++) {
                var n = notes.get(ids.get(i));
                if (n.staffCount() != 2 || n.positionInMeasure() <= last || n.beamCount() != 2
                        || n.augmentationDots() != 0 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.stemDirection() != (i < 6 ? 1 : -1) * first.stemDirection()
                        || n.tupletDivisor() != (marked ? (i < 6 ? 6 : 3) : 1)
                        || n.tupletNormalNotes() != (marked ? (i < 6 ? 4 : 2) : 1)) continue lane;
                last = n.positionInMeasure();
            }
            runs.add(ids);
        }
        return runs;
    }

    static Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> placements(ScorePageInterpretation score) {
        var placements = solve(score, null).placements();
        if (score.notes().stream().noneMatch(n -> n.tupletDivisor() == 6)) return placements;
        var runs = numberedLanes(score, true);
        if (runs.isEmpty()) return placements;
        var result = new IdentityHashMap<>(placements);
        for (var ids : runs) {
            for (int i = 0; i < ids.size(); i++)
                result.put(score.notes().get(ids.get(i)), new GrandStaffPulseClock.Placement(i / 6., 1 / 6., 4));
        }
        return result;
    }

    private static Decision solve(ScorePageInterpretation score, ScoreMeterChange inherited) {
        var empty = new Decision(Map.of(), Map.of());
        if (score.measures().size() < 1 || score.notes().size() < 12
                || score.notes().size() > 20_000) return empty;
        var notes = score.notes();
        var byBar = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            byBar.computeIfAbsent(n.measureIndex(), unused -> new ArrayList<>()).add(i);
        }
        var withRests = new HashSet<Integer>();
        for (var rest : score.rests()) withRests.add(rest.measureIndex());
        var protectedDots = new HashSet<Integer>();
        for (var v : score.clockContextSource().printedValues())
            if (v.dots() > 0 && (v.selectedMembers() > 0
                    || v.status() == ScoreClockContextSource.Status.SOURCE_PREMISE))
                protectedDots.add(v.noteIndex());
        var placements = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var subdivisions = new HashMap<Integer, Integer>();
        var meter = inherited;
        int next = 0;
        for (int bar = 0; bar < score.measures().size(); bar++) {
            while (next < score.meterChanges().size() && score.meterChanges().get(next).measureIndex() <= bar)
                meter = score.meterChanges().get(next++);
            float span = meter == null ? 4 : meter.quarterBeats();
            if (span < 2 || span > 6 || span != (int) span || bar == 0 && score.openingPickup()
                    || score.measures().get(bar).cadenceQuarterBeats() != 0) continue;
            var local = byBar.getOrDefault(bar, List.of());
            if (local.size() < 12 || local.stream().map(notes::get)
                    .anyMatch(n -> n.staffCount() != 2 || n.staffIndex() > 1)) continue;
            var choices = new ArrayList<Fit>();
            for (int staff = 0; staff < 2; staff++) {
                var lane = indices(notes, local, staff);
                var opposing = indices(notes, local, 1 - staff);
                if (lane.size() + opposing.size() == local.size() && !withRests.contains(bar)) {
                    var mixed = mixedSixteenths(notes, opposing, lane, protectedDots, (int) span);
                    if (mixed != null) choices.add(mixed);
                }
                if (meter != null && meter.denominator() == 4 && !withRests.contains(bar)
                        && lane.size() >= 4 * span && opposing.size() >= 6) {
                    for (int stem : new int[]{-1, 1}) {
                        var pairs = alternatingTripletPairs(notes, lane, opposing, protectedDots, stem, (int) span);
                        if (pairs != null) choices.add(pairs);
                    }
                }
                var clocks = clocks(score, bar, staff, lane, span);
                var chords = moving(notes, opposing, protectedDots);
                if (chords.size() < 6) continue;
                if (meter != null && meter.denominator() == 4 && span >= 3 && chords.size() == span * 3
                        && lane.size() + opposing.size() == local.size()) {
                    var continuation = continuedTriplets(score, opposing, lane, chords, 1 - staff, bar);
                    if (continuation != null) choices.add(continuation);
                }
                for (var clock : clocks) for (int divisions : new int[]{3, 6}) {
                    Fit fit = fit(notes, chords, clock, divisions, (int) span);
                    if (fit != null) choices.add(fit);
                }
            }
            choices.sort(Comparator.comparingInt(Fit::attacks).reversed()
                    .thenComparingDouble(Fit::depthError).thenComparingDouble(Fit::residual));
            if (choices.isEmpty()) continue;
            Fit best = choices.get(0);
            if (choices.size() > 1) {
                var other = choices.get(1);
                if (other.divisions() != best.divisions() && other.attacks() >= best.attacks()
                        && other.depthError() <= best.depthError() + 1) continue;
            }
            for (var entry : best.placements().entrySet())
                placements.put(notes.get(entry.getKey()), entry.getValue());
            for (int i : best.moving())
                subdivisions.put(i, best.placements().get(i).duration() == 1.0 / 3 ? 3 : 6);
        }
        return new Decision(placements, subdivisions);
    }

    // Repeated eighth-sixteenth pairs can occupy three triplet slots.
    // Require a full metered voice and a second staff spelling out at least
    // three consecutive pairs on that grid, including every intermediate slot.
    private static Fit alternatingTripletPairs(List<ScoreNoteEvent> notes, List<Integer> lane, List<Integer> other,
            Set<Integer> protectedDots, int stem, int beats) {
        var pairs = lane.stream().filter(i -> notes.get(i).stemDirection() == stem)
                .sorted(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure())).toList();
        if (pairs.size() != beats * 4 || other.size() > beats * 6 || other.size() < Math.min(12, beats * 6 - 3))
            return null;
        double start = notes.get(pairs.get(0)).positionInMeasure();
        double step = (notes.get(pairs.get(pairs.size() - 1)).positionInMeasure() - start) / (beats * 6 - 1);
        if (step * beats * 6 < .8 || start > 2 * step || 1 - start - step * (beats * 6 - 1) > 1.8 * step)
            return null;
        var placed = new HashMap<Integer, GrandStaffPulseClock.Placement>();
        var run = new ArrayList<>(other);
        run.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        for (int j = 0; j < pairs.size() + run.size(); j++) {
            boolean pair = j < pairs.size();
            int slot = pair ? j / 2 * 3 + j % 2 * 2 : j - pairs.size();
            int i = pair ? pairs.get(j) : run.get(slot);
            var n = notes.get(i);
            boolean longer = pair && j % 2 == 0;
            if (n.beamCount() != (longer ? 1 : 2) || n.augmentationDots() != 0 || protectedDots.contains(i)
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.tupletDivisor() != 1 && !(n.tupletDivisor() == 3 && n.tupletNormalNotes() == 2)
                    || Math.abs(n.positionInMeasure() - start - slot * step) > step * .18) return null;
            placed.put(i, new GrandStaffPulseClock.Placement(slot / 6.0, longer ? 1.0 / 3 : 1.0 / 6, beats));
        }
        return new Fit(6, placed.size(), 0, 0, placed, placed.keySet());
    }

    // A missing final bracket can leave a regular triplet accompaniment
    // overfull. Require every preceding beat to carry the same ratio and
    // a simultaneous attack in the other hand at each beat boundary.
    private static Fit continuedTriplets(ScorePageInterpretation score, List<Integer> lane,
            List<Integer> other, List<List<Integer>> chords, int staff, int bar) {
        if (chords.stream().mapToInt(List::size).sum() != lane.size()) return null;
        for (var r : score.rests()) if (r.measureIndex() == bar && r.staffIndex() == staff) return null;
        var notes = score.notes();
        int count = chords.size(), beats = count / 3;
        double start = position(notes, chords.get(0));
        double step = (position(notes, chords.get(count - 1)) - start) / (count - 1);
        if (step * count < .82 || start > 1.6 * step || 1 - start - step * (count - 1) > 1.6 * step)
            return null;
        var placed = new HashMap<Integer, GrandStaffPulseClock.Placement>();
        double previous = start;
        for (int slot = 0; slot < count; slot++) {
            var chord = chords.get(slot);
            double x = position(notes, chord);
            if (Math.abs(x - start - slot * step) > .42 * step
                    || slot > 0 && Math.abs(x - previous - step) > .42 * step) return null;
            if (slot % 3 == 0 && other.stream().noneMatch(i ->
                    Math.abs(notes.get(i).positionInMeasure() - x) < .18 * step)) return null;
            previous = x;
            for (int i : chord) {
                var n = notes.get(i);
                if (n.beamCount() != 1 || n.augmentationDots() != 0 || n.followingRestBeats() != 0
                        || n.leadingRestBeats() != 0 || slot < count - 3 && n.tupletDivisor() != 3) return null;
                placed.put(i, new GrandStaffPulseClock.Placement(slot / 3.0, 1.0 / 3, beats));
            }
        }
        return new Fit(3, count, 0, 0, placed, new HashSet<>(lane));
    }

    /** A complete opposing voice can bound a chain of three sixteenths per
     * eighth interspersed with ordinary eighths. Every boundary must coincide
     * with a written attack and the lane must close without stretching. */
    private static Fit mixedSixteenths(List<ScoreNoteEvent> notes, List<Integer> lane,
            List<Integer> opposing, Set<Integer> protectedDots, int span) {
        if (lane.size() < 4 * span || lane.size() >= 6 * span) return null;
        var moving = new ArrayList<>(lane);
        moving.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var triples = new HashSet<Integer>();
        var placements = new HashMap<Integer, GrandStaffPulseClock.Placement>();
        var boundaries = new ArrayList<Double>();
        int singles = 0, marked = 0;
        for (int start = 0; start < moving.size();) {
            var first = notes.get(moving.get(start));
            boolean single = first.beamCount() == 1 && first.tupletDivisor() == 1;
            int count = single ? 1 : 3;
            if (start + count > moving.size()) return null;
            double time = boundaries.size() * .5;
            boundaries.add((double) first.positionInMeasure());
            if (single) singles++;
            for (int j = 0; j < count; j++) {
                int index = moving.get(start + j);
                var n = notes.get(index);
                if (n.beamCount() < 1 || n.beamCount() > 2 || n.augmentationDots() != 0
                        || n.stemDirection() == 0 || n.stemDirection() != first.stemDirection()
                        || protectedDots.contains(index) || n.tupletDivisor() != 1 && n.tupletDivisor() != 3
                        || !single && n.beamCount() == 1 && n.tupletDivisor() != 3) return null;
                if (start + j > 0 && n.positionInMeasure()
                        - notes.get(moving.get(start + j - 1)).positionInMeasure() < .014) return null;
                if (!single) {
                    triples.add(index);
                    if (n.tupletDivisor() == 3 && n.beamCount() == 2) marked++;
                }
                placements.put(index, new GrandStaffPulseClock.Placement(time + j / 6.0, .5 / count, span));
            }
            if (!single) {
                double middle = notes.get(moving.get(start + 1)).positionInMeasure();
                double end = notes.get(moving.get(start + 2)).positionInMeasure();
                if (Math.abs(2 * middle - first.positionInMeasure() - end) > .22 * (end - first.positionInMeasure()))
                    return null;
            }
            start += count;
        }
        if (boundaries.size() != span * 2 || singles < 1 || marked < 3) return null;
        // A longer note can ring over a complete rhythm in the opposite voice.
        if (!alignedAttacks(notes, opposing, boundaries, span)) {
            boolean aligned = false;
            for (int direction : new int[]{-1, 1}) {
                var voice = opposing.stream().filter(i -> notes.get(i).stemDirection() == direction).toList();
                if (voice.size() < 3 || voice.size() == opposing.size()
                        || !alignedAttacks(notes, voice, boundaries, span)) continue;
                if (opposing.stream().map(notes::get).filter(n -> n.stemDirection() != direction)
                        .allMatch(n -> n.stemDirection() == -direction && n.beamCount() == 0
                                && boundaries.stream().anyMatch(x -> Math.abs(x - n.positionInMeasure()) <= .022))) {
                    aligned = true;
                    break;
                }
            }
            if (!aligned) return null;
        }
        return new Fit(6, moving.size(), 0, 0, placements, triples);
    }

    private static boolean alignedAttacks(List<ScoreNoteEvent> notes, List<Integer> opposing,
            List<Double> boundaries, int span) {
        int tick = 0, anchors = 0;
        for (var col : columns(notes, opposing)) {
            if (tick >= boundaries.size() || Math.abs(position(notes, col) - boundaries.get(tick)) > .022) return false;
            double value = col.stream().map(notes::get).mapToDouble(ScoreNoteTiming::writtenDurationBeats)
                    .max().orElse(0);
            if (!(value >= .5) || value * 2 != Math.rint(value * 2)) return false;
            tick += (int) (value * 2);
            anchors++;
        }
        if (anchors < 3 || tick != span * 2 || boundaries.get(0) > .20
                || boundaries.get(boundaries.size() - 1) < .74) return false;
        return true;
    }

    private static List<Integer> indices(List<ScoreNoteEvent> notes, List<Integer> row, int staff) {
        return row.stream().filter(i -> {
            var n = notes.get(i);
            return n.staffIndex() == staff && n.kind() == ScoreNoteEvent.Kind.PITCHED
                    && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && !n.crossStaffBeam()
                    && !ScoreNoteTiming.grace(n) && NoteOrnament.tremoloBeams(n.articulations()) == 0;
        }).toList();
    }

    private static List<List<Integer>> columns(List<ScoreNoteEvent> notes, List<Integer> owners) {
        var sorted = new ArrayList<>(owners);
        sorted.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var result = new ArrayList<List<Integer>>();
        for (int i : sorted) {
            if (result.isEmpty() || notes.get(i).positionInMeasure()
                    - notes.get(result.get(result.size() - 1).get(0)).positionInMeasure() > .014)
                result.add(new ArrayList<>());
            result.get(result.size() - 1).add(i);
        }
        return result;
    }

    private static double position(List<ScoreNoteEvent> notes, List<Integer> owners) {
        var xs = owners.stream().mapToDouble(i -> notes.get(i).positionInMeasure()).sorted().toArray();
        return xs.length % 2 == 0 ? (xs[xs.length / 2 - 1] + xs[xs.length / 2]) / 2 : xs[xs.length / 2];
    }

    private static List<List<Integer>> moving(List<ScoreNoteEvent> notes, List<Integer> indices, Set<Integer> protectedDots) {
        var result = new ArrayList<List<Integer>>();
        for (var col : columns(notes, indices)) {
            var beam = col.stream().filter(i -> {
                var n = notes.get(i);
                return n.beamCount() > 0 && (n.tupletDivisor() == 1
                        || n.tupletDivisor() == 3 && n.tupletNormalNotes() == 2)
                        && !protectedDots.contains(i);
            }).toList();
            if (beam.size() < 2) continue;
            int stem = 0;
            boolean valid = true;
            for (int i : beam) {
                int direction = notes.get(i).stemDirection();
                if (direction == 0) continue;
                if (stem != 0 && stem != direction) valid = false;
                stem = direction;
            }
            if (valid) result.add(beam);
        }
        return result;
    }

    private static List<Clock> clocks(ScorePageInterpretation score, int measure, int staff,
                                      List<Integer> indices, float span) {
        var notes = score.notes();
        var rests = new ArrayList<Attack>();
        for (var r : score.rests()) {
            if (r.measureIndex() != measure || r.staffIndex() != staff) continue;
            if (r.kind() != ScoreRestEvent.Kind.LITERAL || r.durationBeats() <= 0) return List.of();
            rests.add(new Attack(r.positionInMeasure(), r.durationBeats(), List.of()));
        }
        var clocks = new ArrayList<Clock>();
        var signatures = new HashSet<List<Anchor>>();
        for (var selected : List.of(indices,
                indices.stream().filter(i -> notes.get(i).stemDirection() > 0).toList(),
                indices.stream().filter(i -> notes.get(i).stemDirection() < 0).toList())) {
            var cols = columns(notes, selected);
            if (cols.size() < 2) continue;
            var attacks = new ArrayList<Attack>();
            for (var col : cols) {
                double value = ScoreNoteTiming.writtenDurationBeats(notes.get(col.get(0)));
                if (!Double.isFinite(value) || col.stream().anyMatch(i ->
                        !WrittenMeterLaneEvidence.closeDuration(value, ScoreNoteTiming.writtenDurationBeats(notes.get(i))))) break;
                attacks.add(new Attack(position(notes, col), value, col));
            }
            if (attacks.size() != cols.size()) continue;
            attacks.addAll(rests);
            var clock = clock(attacks, span);
            if (clock != null && signatures.add(clock.anchors())) clocks.add(clock);
        }
        return clocks;
    }

    private static Clock clock(List<Attack> attacks, float span) {
        attacks.sort(Comparator.comparingDouble(Attack::position));
        double total = attacks.stream().mapToDouble(Attack::duration).sum();
        if (!WrittenMeterLaneEvidence.closeDuration(total, span) || attacks.get(0).position() > .25) return null;
        var last = attacks.get(attacks.size() - 1);
        if (last.position() + last.duration() / span < .78) return null;
        var anchors = new ArrayList<Anchor>();
        var placements = new HashMap<Integer, GrandStaffPulseClock.Placement>();
        double beat = 0;
        for (var attack : attacks) {
            if (!anchors.isEmpty() && attack.position() - anchors.get(anchors.size() - 1).position() < .015) return null;
            anchors.add(new Anchor(beat, attack.position()));
            for (int owner : attack.owners()) placements.put(owner,
                    new GrandStaffPulseClock.Placement(beat, attack.duration(), span));
            beat += attack.duration();
        }
        var starts = new ArrayList<Double>();
        for (int i = 0; i < (int) span; i++) {
            final int b = i;
            var found = anchors.stream().filter(a -> Math.abs(a.time() - b) < .01).findFirst();
            if (found.isEmpty()) return null;
            starts.add(found.get().position());
        }
        var strides = new ArrayList<Double>();
        for (int j = 1; j < starts.size(); j++) strides.add(starts.get(j) - starts.get(j - 1));
        if (strides.stream().mapToDouble(Double::doubleValue).max().orElse(0)
                > 1.6 * strides.stream().mapToDouble(Double::doubleValue).min().orElse(0)) return null;
        var rates = new ArrayList<Double>();
        for (int i = 1; i < anchors.size(); i++) {
            var a = anchors.get(i - 1); var b = anchors.get(i);
            rates.add((b.position() - a.position()) / (b.time() - a.time()));
        }
        rates.sort(Double::compare);
        double rate = rates.size() % 2 == 0
                ? (rates.get(rates.size() / 2 - 1) + rates.get(rates.size() / 2)) / 2
                : rates.get(rates.size() / 2);
        var tail = anchors.get(anchors.size() - 1);
        double end = tail.position() + (span - tail.time()) * rate;
        if (end < .85 || end > 1.30) return null;
        anchors.add(new Anchor(span, end));
        return new Clock(List.copyOf(anchors), placements);
    }

    private static Fit fit(List<ScoreNoteEvent> notes, List<List<Integer>> chords, Clock clock,
                           int divisions, int span) {
        int expectedBeam = divisions == 3 ? 1 : 2;
        Map<Integer, List<Slot>> pulses = new HashMap<>();
        for (var chord : chords) {
            double x = position(notes, chord), time = mappedTime(clock.anchors(), x);
            if (!Double.isFinite(time) || time < 0 || time >= span) continue;
            int beat = (int) time;
            double unit = (time - beat) * divisions;
            int slot = (int) Math.round(unit);
            double residual = Math.abs(unit - slot);
            if (slot == divisions && beat + 1 < span) { beat++; slot = 0; }
            if (slot >= divisions || residual > .38 || chord.stream().allMatch(i ->
                    Math.abs(notes.get(i).beamCount() - expectedBeam) > 1)) continue;
            pulses.computeIfAbsent(beat, unused -> new ArrayList<>()).add(new Slot(slot, chord, residual));
        }
        var good = new HashMap<Integer, List<Slot>>();
        var occupancy = new HashMap<List<Integer>, Integer>();
        int total = 0;
        for (var entry : pulses.entrySet()) {
            var slots = new ArrayList<>(entry.getValue());
            slots.sort(Comparator.comparingInt(Slot::offset));
            var offsets = slots.stream().map(Slot::offset).toList();
            if (slots.size() < Math.max(2, divisions - 2)
                    || new HashSet<>(offsets).size() != slots.size()) continue;
            occupancy.merge(offsets, 1, Integer::sum);
            good.put(entry.getKey(), slots);
            total += slots.size();
        }
        if (good.size() < 2 || good.size() * 2 < span || total < chords.size() * .66
                || occupancy.values().stream().mapToInt(Integer::intValue).max().orElse(0) < 2) return null;
        var placements = new HashMap<>(clock.placements());
        var moving = new HashSet<Integer>();
        double residual = 0, depthError = 0;
        int literalDepth = 0;
        for (var entry : good.entrySet()) for (var slot : entry.getValue()) {
            residual += slot.residual();
            if (slot.owners().stream().anyMatch(i -> notes.get(i).beamCount() == expectedBeam)) literalDepth++;
            double error = 0;
            for (int owner : slot.owners()) {
                moving.add(owner);
                placements.put(owner, new GrandStaffPulseClock.Placement(
                        entry.getKey() + slot.offset() / (double) divisions, 1.0 / divisions, span));
                error += Math.abs(notes.get(owner).beamCount() - expectedBeam);
            }
            depthError += error / slot.owners().size();
        }
        if (literalDepth * 2 < total) return null;
        return new Fit(divisions, total, depthError, residual / total, placements, moving);
    }

    private static double mappedTime(List<Anchor> anchors, double x) {
        for (int i = 1; i < anchors.size(); i++) {
            var previous = anchors.get(i - 1);
            var next = anchors.get(i);
            if (previous.position() <= x && x < next.position()) {
                return previous.time() + (x - previous.position())
                        / (next.position() - previous.position()) * (next.time() - previous.time());
            }
        }
        return Double.NaN;
    }
}
