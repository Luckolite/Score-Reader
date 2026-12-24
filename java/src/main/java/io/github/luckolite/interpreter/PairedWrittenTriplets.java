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
import java.util.stream.IntStream;

/** A simple triple meter, independently closed quarter-note voice and literal beams
 * establish unnumbered eighth triplets even when their numerals have been omitted. */
final class PairedWrittenTriplets {
    private record Pulse(List<Integer> notes, int rest, float start, int staff) {}
    private record Bar(int measure, int staff, List<Pulse> pulses, Map<Integer, Double> opposite, boolean relay) {}

    private PairedWrittenTriplets() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited) {
        score = ParallelClosingFigures.apply(score, inherited);
        score = RepeatedTripletOpening.apply(score, inherited);
        score = handoff(score, inherited);
        score = nestedDivisions(score, inherited);
        score = repeatedDivisions(score, inherited);
        score = quarterDivisions(score, inherited);
        var bars = prove(score, false, inherited);
        if (bars.isEmpty()) return score;
        var notes = new ArrayList<>(score.notes());
        var rests = new ArrayList<>(score.rests());
        for (var bar : bars) for (var pulse : bar.pulses()) {
            for (int index : pulse.notes()) {
                var note = notes.get(index);
                notes.set(index, note.withBeamCount(1).withTupletRatio(3, 2)
                        .withLeadingRest(0).withFollowingRest(0));
            }
            if (pulse.rest() >= 0) {
                var rest = rests.get(pulse.rest());
                rests.set(pulse.rest(), new ScoreRestEvent(rest.measureIndex(), rest.positionInMeasure(),
                        rest.pageY(), rest.pageHeight(), rest.staffIndex(), rest.staffCount(), 1.0 / 3));
            }
        }
        return score.withNotes(notes, IntStream.range(0, notes.size()).boxed().toList())
                .withRests(rests).withClockContextSource(score.clockContextSource());
    }

    // The last eighth-rest-eighth can sit on three columns of a repeated
    // triplet accompaniment. Require the preceding music to leave one
    // beat and every rest and attack to line up independently.
    static ScorePageInterpretation closingRest(ScorePageInterpretation score, ScoreMeterChange inherited) {
        if (score.rests().isEmpty() || score.notes().size() < 8 || score.notes().get(0).staffCount() != 2)
            return score;
        var notes = new ArrayList<>(score.notes());
        var rests = new ArrayList<>(score.rests());
        boolean changed = false;
        bars: for (int i = 0; i < rests.size(); i++) {
            var r = rests.get(i);
            int m = r.measureIndex();
            if (r.staffCount() != 2 || r.durationBeats() != .5 || r.positionInMeasure() < .65
                    || m < 0 || m >= score.measures().size() || m == 0 && score.openingPickup()
                    || score.measures().get(m).cadenceQuarterBeats() != 0) continue;
            var meter = inherited;
            for (var change : score.meterChanges()) if (change.measureIndex() <= m) meter = change;
            if (meter == null || meter.denominator() != 4 || meter.numerator() < 2 || meter.numerator() > 6) continue;
            for (var rest : rests) if (rest != r && rest.measureIndex() == m) continue bars;
            int beats = meter.numerator();
            var line = new ArrayList<Integer>();
            var chords = new ArrayList<Integer>();
            for (int j = 0; j < notes.size(); j++) {
                var n = notes.get(j);
                if (n.measureIndex() != m) continue;
                if (n.staffCount() != 2 || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.leadingRestBeats() != 0 || ScoreNoteTiming.grace(n)
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0) continue bars;
                (n.staffIndex() == r.staffIndex() ? line : chords).add(j);
            }
            if (line.size() < 3 || chords.size() < beats * 3 || chords.size() > beats * 24) continue;
            line.sort(Comparator.comparingDouble(j -> notes.get(j).positionInMeasure()));
            chords.sort(Comparator.comparingDouble(j -> notes.get(j).positionInMeasure()));
            int a = line.get(line.size() - 2), b = line.get(line.size() - 1);
            var left = notes.get(a);
            var right = notes.get(b);
            if (score.clockContextSource().ownsNote(a) || score.clockContextSource().ownsNote(b)) continue;
            if (left.beamCount() != 1 || right.beamCount() != 1 || left.followingRestBeats() != .5
                    || right.followingRestBeats() != 0 || left.augmentationDots() != 0 || right.augmentationDots() != 0
                    || left.tupletDivisor() != 1 || right.tupletDivisor() != 1) continue;
            double before = 0;
            float previous = -1;
            for (int j : line.subList(0, line.size() - 2)) {
                var n = notes.get(j);
                if (n.followingRestBeats() != 0 || n.positionInMeasure() < previous + .025) continue bars;
                previous = n.positionInMeasure();
                before += ScoreNoteTiming.writtenDurationBeats(n);
            }
            if (Math.abs(before - (beats - 1)) > .001 || left.positionInMeasure() < previous + .025) continue;
            var xs = new ArrayList<Float>();
            int marked = 0;
            for (int j : chords) {
                var n = notes.get(j);
                if (n.beamCount() != 1 || n.augmentationDots() != 0 || n.followingRestBeats() != 0
                        || n.tupletDivisor() == 1 && score.clockContextSource().ownsNote(j)
                        || n.tupletDivisor() != 1 && n.tupletDivisor() != 3) continue bars;
                if (xs.isEmpty() || n.positionInMeasure() - xs.get(xs.size() - 1) > .025) {
                    xs.add(n.positionInMeasure());
                    if (n.tupletDivisor() == 3 && n.tupletNormalNotes() == 2) marked++;
                }
            }
            int tail = 3 * (beats - 1);
            if (xs.size() != tail + 3 || marked < tail
                    || Math.abs(left.positionInMeasure() - xs.get(tail)) > .015
                    || Math.abs(r.positionInMeasure() - xs.get(tail + 1)) > .015
                    || Math.abs(right.positionInMeasure() - xs.get(tail + 2)) > .015) continue;
            notes.set(a, left.withTupletRatio(3, 2).withFollowingRest(1f / 3));
            notes.set(b, right.withTupletRatio(3, 2));
            for (int j : chords) notes.set(j, notes.get(j).withTupletRatio(3, 2));
            rests.set(i, new ScoreRestEvent(m, r.positionInMeasure(), r.pageY(), r.pageHeight(),
                    r.staffIndex(), r.staffCount(), 1.0 / 3));
            changed = true;
        }
        return !changed ? score : score.withNotes(notes, IntStream.range(0, notes.size()).boxed().toList())
                .withRests(rests).withClockContextSource(score.clockContextSource());
    }


    /** A continuous sixteenth run can pass between staves into a single
     * eighth triplet. Require independent beams and a closed rest prefix. */
    private static ScorePageInterpretation handoff(ScorePageInterpretation score, ScoreMeterChange inherited) {
        var source = score.beamSource();
        if (score.rests().size() < 2 || source.noteOrigins().size() != score.notes().size()
                || !tripleMeter(inherited) && score.meterChanges().stream().noneMatch(PairedWrittenTriplets::tripleMeter))
            return score;
        var heads = new HashMap<ScoreBeamSource.Anchor, ScoreBeamSource.Group>();
        for (var g : source.groups()) {
            if (g.columns().size() < 3 || g.columns().size() > 4 || !g.hooks().isEmpty()
                    || g.columns().stream().anyMatch(c -> c.members().size() != 1)) continue;
            heads.put(g.columns().get(0).members().get(0), g);
        }
        if (heads.size() < 2) return score;
        var rows = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < score.notes().size(); i++)
            rows.computeIfAbsent(score.notes().get(i).measureIndex(), k -> new ArrayList<>()).add(i);
        var meter = inherited;
        int next = 0;
        for (int m = 0; m < score.measures().size(); m++) {
            while (next < score.meterChanges().size() && score.meterChanges().get(next).measureIndex() <= m)
                meter = score.meterChanges().get(next++);
            var row = rows.getOrDefault(m, List.of());
            if (row.size() != 8 || !tripleMeter(meter) || m == 0 && score.openingPickup()
                    || score.measures().get(m).cadenceQuarterBeats() != 0) continue;
            var notes = score.notes();
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            if (!run(notes, row, source, heads)) continue;
            var rests = new ArrayList<Integer>();
            for (int i = 0; i < score.rests().size(); i++)
                if (score.rests().get(i).measureIndex() == m) rests.add(i);
            if (rests.size() != 2) continue;
            var a = score.rests().get(rests.get(0));
            var b = score.rests().get(rests.get(1));
            var start = notes.get(row.get(0));
            if (a.kind() != ScoreRestEvent.Kind.LITERAL || b.kind() != ScoreRestEvent.Kind.LITERAL
                    || a.staffIndex() != start.staffIndex() || b.staffIndex() != start.staffIndex()
                    || a.durationBeats() != .5 || b.durationBeats() != .5 && b.durationBeats() != .25
                    || a.positionInMeasure() >= b.positionInMeasure() || b.positionInMeasure() >= start.positionInMeasure()
                    || b.positionInMeasure() - a.positionInMeasure()
                    < 1.3 * (start.positionInMeasure() - b.positionInMeasure())) continue;
            var changed = new ArrayList<>(notes);
            for (int j = 0; j < row.size(); j++) {
                int i = row.get(j);
                var n = notes.get(i);
                changed.set(i, j < 5 ? n.withBeamCount(2).withLeadingRest(j == 0 ? .75f : 0)
                        : n.withTupletRatio(3, 2));
            }
            var silence = new ArrayList<>(score.rests());
            silence.set(rests.get(1), new ScoreRestEvent(m, b.positionInMeasure(), b.pageY(), b.pageHeight(),
                    b.staffIndex(), b.staffCount(), .25));
            score = score.withNotes(changed, IntStream.range(0, notes.size()).boxed().toList())
                    .withRests(silence).withClockContextSource(score.clockContextSource());
        }
        return score;
    }

    private static boolean run(List<ScoreNoteEvent> notes, List<Integer> row, ScoreBeamSource source,
            Map<ScoreBeamSource.Anchor, ScoreBeamSource.Group> heads) {
        var first = notes.get(row.get(0));
        float step = (notes.get(row.get(7)).positionInMeasure() - first.positionInMeasure()) / 7;
        if (step < .05f || first.leadingRestBeats() < .75 || first.leadingRestBeats() > 1) return false;
        int doubles = 0;
        for (int j = 0; j < row.size(); j++) {
            var n = notes.get(row.get(j));
            if (!eighth(n, false) || n.staffIndex() != (j < 5 ? first.staffIndex() : 1 - first.staffIndex())
                    || n.followingRestBeats() != 0 || j != 0 && n.leadingRestBeats() != 0
                    || j >= 5 && n.beamCount() != 1
                    || Math.abs(n.positionInMeasure() - first.positionInMeasure() - j * step) > .32 * step)
                return false;
            if (n.beamCount() == 2) doubles++;
        }
        if (doubles < 3) return false;
        for (int start : new int[]{1, 5}) {
            var g = heads.get(source.noteOrigins().get(row.get(start)).orElse(null));
            if (g == null || g.columns().size() != (start == 1 ? 4 : 3)
                    || g.bridges().contains(3) != (start == 1)
                    || g.bridges().stream().anyMatch(mask -> mask != 1 && mask != 3)) return false;
            for (int k = 0; k < g.columns().size(); k++)
                if (!g.columns().get(k).members().get(0).equals(
                        source.noteOrigins().get(row.get(start + k)).orElse(null))) return false;
        }
        return true;
    }

    // A single quarter pulse may be divided into three written eighths in
    // one voice. Both lines must close exactly after this one substitution.
    private static ScorePageInterpretation quarterDivisions(ScorePageInterpretation score, ScoreMeterChange inherited) {
        var source = score.beamSource();
        if (source.noteOrigins().size() != score.notes().size() || source.groups().stream().noneMatch(
                g -> g.columns().size() == 3 && g.bridges().equals(List.of(1, 1)))) return score;
        var notes = score.notes();
        var byBar = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) byBar.computeIfAbsent(notes.get(i).measureIndex(), k -> new ArrayList<>()).add(i);
        var corrections = new HashMap<Integer, java.util.Set<Integer>>();
        groups: for (var group : source.resolve().groups()) {
            if (group.columns().size() != 3 || !group.source().hooks().isEmpty()
                    || group.bridgeMask(0) != 1 || group.bridgeMask(1) != 1) continue;
            var first = notes.get(group.columns().get(0).owners().get(0));
            int bar = first.measureIndex();
            if (bar < 0 || bar >= score.measures().size() || bar == 0 && score.openingPickup()
                    || score.measures().get(bar).cadenceQuarterBeats() != 0) continue;
            var meter = inherited;
            for (var m : score.meterChanges()) if (m.measureIndex() <= bar) meter = m;
            if (meter == null || meter.denominator() != 4 || meter.numerator() < 2 || meter.numerator() > 6)
                continue;
            int beats = meter.numerator();
            var ids = new HashSet<Integer>();
            float left = first.positionInMeasure();
            float step = (notes.get(group.columns().get(2).owners().get(0)).positionInMeasure() - left) / 2;
            if (step * beats < .18 || step * beats > .52) continue;
            for (int j = 0; j < 3; j++) {
                var col = group.columns().get(j);
                if (col.owners().size() != col.source().members().size()) continue groups;
                for (int i : col.owners()) {
                    var n = notes.get(i);
                    if (!eighth(n, false) || n.beamCount() != 1 || n.measureIndex() != bar
                            || n.staffIndex() != first.staffIndex() || n.stemDirection() != first.stemDirection()
                            || Math.abs(n.positionInMeasure() - left - j * step) > .14 * step) continue groups;
                    ids.add(i);
                }
            }
            var row = byBar.get(bar);
            if (row.size() > 96) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            boolean split = row.stream().map(notes::get).anyMatch(n ->
                    n.staffIndex() == first.staffIndex() && n.stemDirection() == -first.stemDirection());
            for (var r : score.rests()) if (r.measureIndex() == bar
                    && (!split || r.staffIndex() == first.staffIndex())) continue groups;
            double[] time = {0, 0}, onset = {-1, -1}, duration = {0, 0};
            float[] x = {-1, -1};
            for (int i : row) {
                var n = notes.get(i);
                boolean same = n.staffIndex() == first.staffIndex();
                if (split && !same) continue;
                if (n.staffCount() != 2 || n.stemDirection() == 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam() || n.tiedFromPrevious()
                        || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || ScoreNoteTiming.grace(n) || NoteOrnament.tremoloBeams(n.articulations()) != 0) continue groups;
                int lane = same && n.stemDirection() == first.stemDirection() ? 0 : 1;
                double length = ScoreNoteTiming.writtenDurationBeats(n);
                if (n.positionInMeasure() - x[lane] <= .018f) {
                    if (duration[lane] != length) continue groups;
                    continue;
                }
                x[lane] = n.positionInMeasure();
                if (Math.abs(x[lane] - left) < .018f && (lane == 0 ? ids.contains(i) : length == 1))
                    onset[lane] = time[lane];
                if (x[lane] > left + .018f && x[lane] < left + 2.5 * step && !ids.contains(i)) continue groups;
                duration[lane] = length;
                time[lane] += length;
            }
            if (onset[0] >= 0 && onset[0] == Math.rint(onset[0]) && onset[0] == onset[1]
                    && time[0] == beats + .5 && time[1] == beats)
                corrections.merge(bar, ids, (a, b) -> java.util.Set.of());
        }
        // Two equally valid groups leave the substitution ambiguous.
        corrections.values().removeIf(java.util.Set::isEmpty);
        if (corrections.isEmpty()) return score;
        var repaired = new ArrayList<>(notes);
        for (var ids : corrections.values())
            for (int i : ids) repaired.set(i, notes.get(i).withTupletRatio(3, 2));
        return score.withNotes(repaired, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    // In duple time a tied bass dividing its last beat into thirds can support
    // a slower 1:2 division above it. Require nearby printed triplets, no
    // connecting beam, and a half chord that otherwise exceeds the bar.
    private static ScorePageInterpretation nestedDivisions(ScorePageInterpretation score, ScoreMeterChange inherited) {
        var notes = score.notes();
        if ((inherited == null || inherited.numerator() != 2 || inherited.denominator() != 4)
                && score.meterChanges().stream().noneMatch(m -> m.numerator() == 2 && m.denominator() == 4))
            return score;
        var nearby = new HashSet<Integer>();
        for (var n : notes) if (n.tupletDivisor() == 3 && n.tupletNormalNotes() == 2) {
            nearby.add(n.measureIndex() - 1);
            nearby.add(n.measureIndex() + 1);
        }
        if (nearby.isEmpty()) return score;
        for (var r : score.rests()) nearby.remove(r.measureIndex());
        for (var group : score.beamSource().resolve().groups())
            for (var c : group.columns()) for (int i : c.owners()) nearby.remove(notes.get(i).measureIndex());
        var rows = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) if (nearby.contains(notes.get(i).measureIndex()))
            rows.computeIfAbsent(notes.get(i).measureIndex(), k -> new ArrayList<>()).add(i);
        var changed = new ArrayList<>(notes);
        boolean found = false;
        bars: for (var entry : rows.entrySet()) {
            int m = entry.getKey();
            var meter = inherited;
            for (var change : score.meterChanges()) if (change.measureIndex() <= m) meter = change;
            if (meter == null || meter.numerator() != 2 || meter.denominator() != 4
                    || m < 0 || m >= score.measures().size() || m == 0 && score.openingPickup()
                    || score.measures().get(m).cadenceQuarterBeats() != 0) continue;
            var row = entry.getValue();
            if (row.size() < 7 || row.size() > 15) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var bass = new ArrayList<Integer>();
            var shortChord = new ArrayList<Integer>();
            var longChord = new ArrayList<Integer>();
            for (int i : row) {
                var n = notes.get(i);
                if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                        || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.beamCount() != 1 && NoteOrnament.tremoloBeams(n.articulations()) != 0) continue bars;
                if (n.staffIndex() == 1) bass.add(i);
                else if (n.beamCount() == 1) shortChord.add(i);
                else if (n.beamCount() == 0 && n.unbeamedDurationBeats() == 2) longChord.add(i);
                else continue bars;
            }
            if (bass.size() != 3 || shortChord.size() < 2 || longChord.size() < 2) continue;
            var start = notes.get(bass.get(0));
            var tie = notes.get(bass.get(1));
            var end = notes.get(bass.get(2));
            if (!tie.tiedFromPrevious() || start.staffStep() != tie.staffStep()
                    || ScoreNoteTiming.writtenDurationBeats(start) != 1 || tie.beamCount() != 1
                    || end.beamCount() != 1 || end.tiedFromPrevious()) continue;
            double unit = (tie.positionInMeasure() - start.positionInMeasure()) / 3;
            if (unit < .10 || unit > .18 || Math.abs(end.positionInMeasure() - tie.positionInMeasure() - unit) > .3 * unit)
                continue;
            for (int i : shortChord)
                if (Math.abs(notes.get(i).positionInMeasure() - start.positionInMeasure()) > .025) continue bars;
            for (int i : longChord)
                if (Math.abs(notes.get(i).positionInMeasure() - start.positionInMeasure() - 2 * unit) > .35 * unit)
                    continue bars;
            for (int i : row) if (i != bass.get(0)) {
                var n = notes.get(i);
                if (i == bass.get(2) || shortChord.contains(i)) n = n.withBeamAndStem(0, n.stemDirection(), 1);
                changed.set(i, n.withTupletRatio(3, 2));
            }
            found = true;
        }
        return found ? score.withNotes(changed, IntStream.range(0, changed.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource()) : score;
    }


    static Map<ScoreNoteEvent, Double> onsets(ScorePageInterpretation score) {
        var result = new IdentityHashMap<ScoreNoteEvent, Double>();
        for (var bar : prove(score, true, new ScoreMeterChange(0, 3, 4))) {
            for (var entry : bar.opposite().entrySet())
                result.put(score.notes().get(entry.getKey()), entry.getValue());
            for (int beat = 0; beat < bar.pulses().size(); beat++) {
                var pulse = bar.pulses().get(beat);
                int offset = pulse.rest() < 0 ? 0 : 1;
                for (int i = 0; i < pulse.notes().size(); i++)
                    result.put(score.notes().get(pulse.notes().get(i)), beat + (i + offset) / 3.0);
            }
        }
        return result;
    }

    private static List<Bar> prove(ScorePageInterpretation score, boolean repaired, ScoreMeterChange inherited) {
        var source = score.beamSource();
        if (score.measures().size() < 2 || source.noteOrigins().size() != score.notes().size()
                || !tripleMeter(inherited) && score.meterChanges().stream().noneMatch(PairedWrittenTriplets::tripleMeter)) return List.of();
        var owners = new HashMap<ScoreBeamSource.Anchor, Integer>();
        for (int i = 0; i < source.noteOrigins().size(); i++) {
            final int index = i;
            source.noteOrigins().get(i).ifPresent(anchor -> owners.merge(anchor, index, (a, b) -> -1));
        }
        var grouped = new HashMap<Integer, List<List<Integer>>>();
        for (var group : source.groups()) {
            if (group.columns().size() < 2 || group.columns().size() > 3 || !group.hooks().isEmpty()
                    || group.bridges().stream().anyMatch(mask -> mask != 1)) continue;
            var members = new ArrayList<Integer>();
            for (var column : group.columns()) {
                if (column.members().size() != 1) break;
                int index = owners.getOrDefault(column.members().get(0), -1);
                if (index < 0 || !eighth(score.notes().get(index), repaired)) break;
                members.add(index);
            }
            if (members.size() != group.columns().size()) continue;
            var first = score.notes().get(members.get(0));
            if (members.stream().anyMatch(i -> {
                var n = score.notes().get(i);
                return n.measureIndex() != first.measureIndex() || n.staffIndex() != first.staffIndex()
                        || n.stemDirection() != first.stemDirection();
            })) continue;
            grouped.computeIfAbsent(2 * first.measureIndex() + first.staffIndex(), ignored -> new ArrayList<>())
                    .add(members);
        }
        var candidates = new ArrayList<Bar>();
        var relays = new ArrayList<Bar>();
        var meter = inherited;
        int next = 0;
        for (int measure = 0; measure < score.measures().size(); measure++) {
            while (next < score.meterChanges().size() && score.meterChanges().get(next).measureIndex() <= measure)
                meter = score.meterChanges().get(next++);
            if (!tripleMeter(meter) || measure == 0 && score.openingPickup()
                    || score.measures().get(measure).cadenceQuarterBeats() != 0) continue;
            var upper = grouped.getOrDefault(2 * measure, List.of());
            var lower = grouped.getOrDefault(2 * measure + 1, List.of());
            for (int staff = 0; staff < 2; staff++) {
                var groups = staff == 0 ? upper : lower;
                if (groups.size() != 3) continue;
                var bar = inspect(score, measure, groups, repaired, false);
                if (bar != null) candidates.add(bar);
            }
            if (!upper.isEmpty() && !lower.isEmpty() && upper.size() + lower.size() == 3) {
                var groups = new ArrayList<>(upper);
                groups.addAll(lower);
                var bar = inspect(score, measure, groups, repaired, true);
                if (bar != null) relays.add(bar);
            }
        }
        var proved = new ArrayList<>(candidates.stream().filter(bar -> candidates.stream().anyMatch(other ->
                other != bar && other.staff() == bar.staff() && sameSystem(score, bar, other))).toList());
        for (var relay : relays) {
            boolean before = proved.stream().anyMatch(bar -> bar.measure() + 1 == relay.measure()
                    && bar.staff() == relay.staff() && !bar.relay() && sameSystem(score, bar, relay));
            boolean after = proved.stream().anyMatch(bar -> bar.measure() - 1 == relay.measure()
                    && bar.staff() == relay.staff() && !bar.relay() && sameSystem(score, bar, relay));
            if (before && after) proved.add(relay);
        }
        return proved;
    }

    private static boolean sameSystem(ScorePageInterpretation score, Bar a, Bar b) {
        return Math.abs(score.measures().get(a.measure()).top()
                - score.measures().get(b.measure()).top()) < .025f;
    }

    private static boolean tripleMeter(ScoreMeterChange meter) {
        return meter != null && meter.numerator() == 3 && meter.denominator() == 4;
    }

    private static boolean eighth(ScoreNoteEvent note, boolean repaired) {
        return note.staffCount() == 2 && note.staffIndex() >= 0 && note.staffIndex() < 2
                && note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !note.crossStaffBeam() && note.stemDirection() != 0 && !note.tiedFromPrevious()
                && note.boundaryTies() == 0 && (note.articulations() & NoteOrnament.GRACE) == 0
                && note.unbeamedDurationBeats() == 0 && note.augmentationDots() == 0
                && (repaired ? note.beamCount() == 1 && note.tupletDivisor() == 3 && note.tupletNormalNotes() == 2
                        : note.beamCount() >= 1 && note.beamCount() <= 2 && note.tupletDivisor() == 1);
    }

    private static Bar inspect(ScorePageInterpretation score, int measure,
            List<List<Integer>> groups, boolean repaired, boolean relay) {
        var notes = score.notes();
        var owned = new HashSet<Integer>();
        var rests = new ArrayList<Integer>();
        for (int i = 0; i < score.rests().size(); i++) {
            var rest = score.rests().get(i);
            if (rest.measureIndex() != measure) continue;
            if (rest.staffCount() != 2 || rest.isFullMeasure()
                    || Math.abs(rest.durationBeats() - (repaired ? 1.0 / 3 : .5)) > 1e-5) return null;
            rests.add(i);
        }
        var pulses = new ArrayList<Pulse>();
        for (var group : groups) {
            int staff = notes.get(group.get(0)).staffIndex();
            float first = notes.get(group.get(0)).positionInMeasure();
            float last = notes.get(group.get(group.size() - 1)).positionInMeasure();
            if (!(first < last)) return null;
            float step = (last - first) / (group.size() - 1);
            if (step < .035 || step > .16) return null;
            for (int i = 0; i < group.size(); i++) {
                if (!owned.add(group.get(i)) || Math.abs(notes.get(group.get(i)).positionInMeasure()
                        - first - i * step) > step * .20f) return null;
            }
            int rest = -1;
            if (group.size() == 2) {
                for (int i : rests) {
                    float distance = first - score.rests().get(i).positionInMeasure();
                    if (score.rests().get(i).staffIndex() == staff
                            && distance > step * .62f && distance < step * 1.38f) {
                        if (rest >= 0) return null;
                        rest = i;
                    }
                }
                if (rest < 0) return null;
                rests.remove(Integer.valueOf(rest));
                first = score.rests().get(rest).positionInMeasure();
            }
            pulses.add(new Pulse(group, rest, first, staff));
        }
        if (!rests.isEmpty()) return null;
        pulses.sort(Comparator.comparingDouble(Pulse::start));
        int staff = pulses.get(0).staff(), switchBeat = 3;
        for (int i = 1; i < pulses.size(); i++) {
            if (pulses.get(i).staff() != staff && switchBeat == 3) switchBeat = i;
            if (i >= switchBeat && pulses.get(i).staff() == staff) return null;
        }
        if (relay != (switchBeat < 3)) return null;
        float stride = (pulses.get(2).start() - pulses.get(0).start()) / 2;
        if (pulses.get(0).start() > .25f || stride < .23f || stride > .38f
                || Math.abs(pulses.get(1).start() - pulses.get(0).start() - stride) > stride * .17f) return null;
        for (var pulse : pulses) {
            float end = notes.get(pulse.notes().get(pulse.notes().size() - 1)).positionInMeasure();
            if (Math.abs(end - pulse.start() - 2 * stride / 3) > stride * .17f) return null;
        }
        var opposite = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.measureIndex() != measure) continue;
            if (note.staffCount() != 2) return null;
            if (owned.contains(i)) continue;
            if (note.staffIndex() == 1 - staff) opposite.add(i);
            else return null;
        }
        opposite.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var anchors = new HashMap<Integer, Double>();
        int beat = 0;
        for (int i = 1; i <= opposite.size();) {
            var first = notes.get(opposite.get(i - 1));
            int duration = (int) first.unbeamedDurationBeats();
            if (beat >= switchBeat || duration < 1 || first.unbeamedDurationBeats() != duration
                    || Math.abs(first.positionInMeasure() - pulses.get(beat).start()) > stride * .13f) return null;
            int j = i - 1;
            do {
                var n = notes.get(opposite.get(j));
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.beamCount() != 0 || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                        || n.crossStaffBeam() || n.unbeamedDurationBeats() != duration || n.leadingRestBeats() != 0
                        || n.followingRestBeats() != 0 || (n.articulations() & NoteOrnament.GRACE) != 0) return null;
                anchors.put(opposite.get(j), (double) beat);
                j++;
            } while (j < opposite.size() && notes.get(opposite.get(j)).positionInMeasure()
                    - first.positionInMeasure() < stride * .10f);
            beat += duration;
            i = j + 1;
        }
        if (beat != switchBeat || anchors.isEmpty() || !relay && !anchors.containsValue(2.0)) return null;
        return new Bar(measure, staff, pulses, anchors, relay);
    }
    // A repeated phrase can confirm a missing triplet when its transposed
    // copy retains the ratio. Two adjacent divided beats must account for the
    // entire excess, and the final figure must retain its printed beam.
    private static ScorePageInterpretation repeatedDivisions(ScorePageInterpretation score, ScoreMeterChange inherited) {
        var notes = score.notes();
        if (score.beamSource().groups().isEmpty() || notes.stream().noneMatch(n -> n.tupletDivisor() == 3))
            return score;
        var rows = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++)
            rows.computeIfAbsent(notes.get(i).measureIndex(), k -> new ArrayList<>()).add(i);
        var anchors = new HashMap<Integer, List<Integer>>();
        for (var row : rows.values()) {
            if (row.size() < 4 || row.size() > 20) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            if (row.stream().anyMatch(i -> notes.get(i).tupletDivisor() == 3)) anchors.put(notes.get(row.get(0)).measureIndex(), row);
        }
        if (anchors.isEmpty()) return score;
        var restored = new HashSet<Integer>();
        var endings = new HashMap<Integer, Integer>();
        for (var g : score.beamSource().resolve().groups())
            if (g.columns().size() == 2 && g.bridgeMask(0) == 1 && g.columns().get(0).owners().size() == 1
                    && g.columns().get(1).owners().size() == 1)
                endings.put(g.columns().get(0).owners().get(0), g.columns().get(1).owners().get(0));
        if (endings.isEmpty()) return score;
        bars: for (var entry : rows.entrySet()) {
            var row = entry.getValue();
            int bar = entry.getKey();
            if (row.size() < 5 || row.size() > 20 || bar < 0 || bar >= score.measures().size()
                    || bar == 0 && score.openingPickup() || score.measures().get(bar).cadenceQuarterBeats() != 0) continue;
            var meter = inherited;
            for (var m : score.meterChanges()) if (m.measureIndex() <= bar) meter = m;
            if (meter != null && meter.denominator() != 4) continue;
            int beats = meter == null ? 4 : meter.numerator();
            if (!row.get(row.size() - 1).equals(endings.get(row.get(row.size() - 2)))) continue;
            var first = notes.get(row.get(0));
            for (var r : score.rests()) if (r.measureIndex() == bar && r.staffIndex() == first.staffIndex()) continue bars;
            double t = 0;
            float prev = -1;
            int start = -1, split = -1;
            for (int j = 0; j < row.size(); j++) {
                var n = notes.get(row.get(j));
                if (n.staffIndex() != first.staffIndex() || n.stemDirection() != first.stemDirection()
                        || n.stemDirection() == 0 || n.positionInMeasure() - prev < .025f
                        || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(n)
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.beamCount() > 2
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0) continue bars;
                if (t == beats - 2) start = j;
                if (t == beats - .5) split = j;
                if (split >= 0 && n.beamCount() == 0) continue bars;
                prev = n.positionInMeasure();
                t += ScoreNoteTiming.writtenDurationBeats(n);
            }
            if (t != beats + 1 || start < 1 || split - start < 2 || row.size() - split < 2) continue;
            copies: for (int nearby = bar - 4; nearby <= bar + 4; nearby++) {
                var copy = anchors.get(nearby);
                if (copy == null || copy.size() < split) continue;
                var other = notes.get(copy.get(0));
                if (Math.abs(score.measures().get(bar).top() - score.measures().get(other.measureIndex()).top()) > .08f)
                    continue;
                for (int j = 0; j < split; j++) {
                    var n = notes.get(row.get(j));
                    var c = notes.get(copy.get(j));
                    if (c.staffIndex() != n.staffIndex() || c.stemDirection() != n.stemDirection()
                            || c.tiedFromPrevious() != n.tiedFromPrevious() || c.beamCount() != n.beamCount()
                            || c.unbeamedDurationBeats() != n.unbeamedDurationBeats() || c.augmentationDots() != n.augmentationDots()
                            || c.staffStep() - n.staffStep() != other.staffStep() - first.staffStep()
                            || Math.abs(c.positionInMeasure() - n.positionInMeasure()) > .052f
                            || c.tupletDivisor() != (j >= start ? 3 : 1)
                            || j >= start && c.tupletNormalNotes() != 2) continue copies;
                }
                restored.addAll(row.subList(start, row.size()));
                break;
            }
        }
        if (restored.isEmpty()) return score;
        var revised = new ArrayList<>(notes);
        for (int i : restored) revised.set(i, notes.get(i).withTupletRatio(3, 2));
        return score.withNotes(revised, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

}
