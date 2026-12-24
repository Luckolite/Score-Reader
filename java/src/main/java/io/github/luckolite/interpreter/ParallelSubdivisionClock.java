// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/** A separately stemmed voice bounds the beats. Both hands must independently
 * beam the same three attacks inside a quarter and also play straight eighths. */
final class ParallelSubdivisionClock {
    private ParallelSubdivisionClock() {}

    private record Beam(String id, int column) {}
    private record Fit(int beats, Map<Integer, GrandStaffPulseClock.Placement> placements, Set<String> triples) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, int page, ScoreMeterChange inherited) {
        if (page > 0 || inherited != null && inherited.quarterBeats() != 4) return score;
        var fit = solve(score);
        if (fit == null) return score;
        var notes = new ArrayList<>(score.notes());
        for (var entry : fit.placements().entrySet()) {
            if (entry.getValue().duration() != 1.0 / 3) continue;
            int index = entry.getKey();
            notes.set(index, notes.get(index).withBeamCount(1).withTupletRatio(3, 2));
        }
        var source = score.beamSource();
        var groups = new ArrayList<ScoreBeamSource.Group>();
        for (var group : source.groups()) {
            if (fit.triples().contains(group.id()) && group.tupletMark() == null)
                group = new ScoreBeamSource.Group(group.id(), group.columns(), group.bridges(), group.hooks(),
                        ScoreBeamSource.TupletMark.UNNUMBERED);
            groups.add(group);
        }
        var result = score.withNotes(notes, IntStream.range(0, notes.size()).boxed().toList())
                .withBeamSource(new ScoreBeamSource(groups, source.detachedColumns(), source.noteOrigins()))
                .withClockContextSource(score.clockContextSource());
        if (!score.meterChanges().isEmpty() && score.meterChanges().get(0).quarterBeats() == fit.beats())
            return result;
        return result.withMeterChanges(List.of(new ScoreMeterChange(0, fit.beats(), 4)));
    }

    static void place(ScorePageInterpretation score, Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> result) {
        if (score.meterChanges().size() != 1) return;
        var fit = solve(score);
        if (fit == null || score.meterChanges().get(0).quarterBeats() != fit.beats()) return;
        fit.placements().forEach((i, placement) -> result.put(score.notes().get(i), placement));
    }

    // The raster fallback can report a cut sign without locating it. Empty
    // retries of that crop provide no independent corroboration. Preserve
    // every bounded reading, disagreement and explicit source observation.
    static boolean unconfirmedCut(List<ScoreClockContextSource.MeterRead> reads) {
        boolean candidate = false;
        for (var m : reads) {
            if (m.measure() != 0 || m.sampledMembers() != 0 || !m.sampledSha256().isEmpty()) return false;
            if (m.route() == ScoreClockContextSource.MeterRoute.UNREAD_CANDIDATE
                    && m.status() == ScoreClockContextSource.Status.UNREAD && !m.originalProducerAccepted()
                    && m.text().isEmpty() && m.votes() == 0 && m.numerator() == 0 && m.denominator() == 0)
                continue;
            if (candidate || m.route() != ScoreClockContextSource.MeterRoute.RASTER_UNBOUNDED
                    || m.status() != ScoreClockContextSource.Status.UNKNOWN || m.bounds().known()
                    || !m.originalProducerAccepted() || m.votes() != 1 || !m.text().equals("2/2")
                    || m.numerator() != 2 || m.denominator() != 2) return false;
            candidate = true;
        }
        return candidate;
    }

    private static Fit solve(ScorePageInterpretation score) {
        int bars = score.measures().size();
        var notes = score.notes();
        if (bars < 2 || bars > 16 || score.openingPickup() || notes.size() > 2048
                || score.meterChanges().size() > 1 || score.beamSource().groups().size() < 2 * bars
                || !score.multiRestGroups().isEmpty()
                || score.measures().stream().anyMatch(m -> m.cadenceQuarterBeats() != 0)) return null;
        var meter = score.meterChanges().isEmpty() ? null : score.meterChanges().get(0);
        if (meter != null && (meter.measureIndex() != 0 || meter.denominator() != 4
                && meter.denominator() != 2)) return null;
        var reads = score.clockContextSource().meters();
        if (!reads.isEmpty() && (bars < 3 || meter == null || !unconfirmedCut(reads))) return null;
        var beams = new HashMap<Integer, Beam>();
        var resolved = score.beamSource().resolve().groups();
        for (var group : resolved) {
            if (group.columns().size() != 3 || !group.source().bridges().equals(List.of(1, 1))
                    || !group.source().hooks().isEmpty() || group.columns().stream().anyMatch(c -> !c.usable()))
                continue;
            for (int j = 0; j < 3; j++) {
                var beam = new Beam(group.source().id(), j);
                for (int owner : group.columns().get(j).owners())
                    if (beams.put(owner, beam) != null) return null;
            }
        }
        if (beams.size() < 6 * bars) return null;
        // Both cut time and common time contain four quarter-note spans.
        // Use the span for placement and retain the original signature.
        if (reads.isEmpty() && (meter == null || meter.denominator() == 4 || meter.numerator() == 2)) {
            var paired = pairedChords(score, beams, resolved, meter == null ? 4 : (int) meter.quarterBeats());
            if (paired != null) return paired;
        }
        var placements = new HashMap<Integer, GrandStaffPulseClock.Placement>();
        var triples = new HashSet<String>();
        int beats = 0;
        for (int bar = 0; bar < bars; bar++) {
            int span = measure(score, bar, beams, placements, triples);
            if (span == 0 || bar > 0 && span != beats) return null;
            beats = span;
        }
        // Only challenge an uncorroborated cut-time reading after repeated,
        // independently closed measures. Other printed meters remain authoritative.
        if (meter != null && meter.quarterBeats() != beats
                && (meter.numerator() != 2 || meter.denominator() != 2 || bars < 3)) return null;
        if (!reads.isEmpty() && beats != 3) return null;
        return new Fit(beats, placements, triples);
    }

    // Unnumbered groups can alternate between hands. A written quarter in each
    // measure establishes the beat, while both hands must independently witness
    // three-column beams. Do not derive triplets from even spacing alone.
    private static Fit pairedChords(ScorePageInterpretation score, Map<Integer, Beam> beams,
            List<ScoreBeamSource.ResolvedGroup> resolved, int beats) {
        if (beats < 2 || beats > 4 || beams.size() < 9 * score.measures().size()) return null;
        var tails = new HashMap<Integer, Beam>();
        for (var g : resolved) {
            if (!g.source().hooks().isEmpty() || g.source().bridges().stream().anyMatch(v -> v != 1)
                    || g.columns().stream().anyMatch(c -> !c.usable())) return null;
            if (g.columns().size() == 3) continue;
            if (g.columns().size() != 2) return null;
            for (int j = 0; j < 2; j++) {
                var tail = new Beam(g.source().id(), j + 1);
                for (int owner : g.columns().get(j).owners())
                    if (beams.containsKey(owner) || tails.put(owner, tail) != null) return null;
            }
        }
        var placements = new HashMap<Integer, GrandStaffPulseClock.Placement>();
        var triples = new HashSet<String>();
        var used = new HashSet<String>();
        var notes = score.notes();
        for (int m = 0; m < score.measures().size(); m++) {
            double first = 1, last = 0;
            var ids = new ArrayList<Integer>();
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() != m) continue;
                if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || n.crossStaffBeam()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.augmentationDots() != 0 || n.beamCount() > 1 || n.leadingRestBeats() != 0
                        || (n.articulations() & NoteOrnament.GRACE) != 0
                        || n.tupletDivisor() != 1 && (n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2))
                    return null;
                ids.add(i);
                if (n.stemDirection() == 0) continue;
                first = Math.min(first, n.positionInMeasure());
                last = Math.max(last, n.positionInMeasure());
            }
            if (first > .22 || last < .78) return null;
            double step = (last - first) / (3 * beats - 1);
            var slots = new ArrayList<List<Integer>>();
            for (int i = 0; i < beats * 6; i++) slots.add(new ArrayList<>());
            for (int i : ids) {
                var n = notes.get(i);
                double offset = (n.positionInMeasure() - first) / step;
                int tick = (int) Math.round(offset);
                if (tick < 0 || tick >= beats * 3 || Math.abs(offset - tick) > .30) return null;
                slots.get(n.staffIndex() * beats * 3 + tick).add(i);
            }
            var rests = new boolean[beats * 2];
            for (var r : score.rests()) {
                if (r.measureIndex() != m) continue;
                double offset = (r.positionInMeasure() - first) / step - 1.5;
                int beat = (int) Math.round(offset / 3);
                if (r.staffCount() != 2 || r.staffIndex() < 0 || r.staffIndex() > 1 || r.isFullMeasure()
                        || r.durationBeats() != .5 || beat < 0 || beat >= beats || Math.abs(offset - beat * 3) > .45
                        || rests[r.staffIndex() * beats + beat]) return null;
                rests[r.staffIndex() * beats + beat] = true;
            }
            boolean quarter = false, chord = false;
            int hands = 0;
            for (int b = 0; b < beats; b++) {
                boolean linked = false;
                for (int staff = 0; staff < 2; staff++) {
                    int k = staff * beats + b;
                    boolean triple = !slots.get(3 * k + 1).isEmpty();
                    if (triple && rests[k] || triple != !slots.get(3 * k + 2).isEmpty()) return null;
                    String group = null;
                    boolean partial = false;
                    Set<Integer> common = null;
                    int direction = 0;
                    for (int j = 0; j < (triple ? 3 : 1); j++) {
                        var column = slots.get(3 * k + j);
                        var pitches = new HashSet<Integer>();
                        boolean stem = false;
                        if (triple && column.size() > 1) chord = true;
                        for (int index : column) {
                            var n = notes.get(index);
                            if (!pitches.add(n.staffStep()) || n.followingRestBeats() != (rests[k] ? .5f : 0)) return null;
                            if (n.stemDirection() != 0) {
                                if (direction != 0 && direction != n.stemDirection()) return null;
                                direction = n.stemDirection();
                                stem = true;
                            }
                            var beam = beams.get(index);
                            if (beam == null && tails.containsKey(index)) {
                                beam = tails.get(index);
                                partial = true;
                            }
                            if (!triple) {
                                if (beam != null || n.tupletDivisor() != 1 || (rests[k] ? n.beamCount() != 1
                                        : n.beamCount() != 0 || n.unbeamedDurationBeats() != 1)) return null;
                                if (!rests[k]) quarter = true;
                            } else {
                                if (n.beamCount() != 1) return null;
                                if (beam != null) {
                                    if (beam.column() != j || group != null && !group.equals(beam.id())) return null;
                                    group = beam.id();
                                }
                            }
                            placements.put(index, new GrandStaffPulseClock.Placement(
                                    b + j / 3.0, triple ? 1.0 / 3 : rests[k] ? .5 : 1, beats));
                        }
                        if (!stem) return null;
                        if (common == null) common = pitches;
                        else common.retainAll(pitches);
                    }
                    if (!triple) continue;
                    if (group == null || !used.add(group)) return null;
                    // The opening column can lose its bridge to displaced seconds.
                    // Two repeated chord tones and a surviving tail must still agree.
                    if (partial) {
                        if (b != 0 || common == null || common.size() < 2) return null;
                    } else {
                        triples.add(group);
                        hands |= 1 << staff;
                    }
                    linked = true;
                }
                if (!linked) return null;
            }
            if (!quarter || !chord || hands != 3) return null;
        }
        return new Fit(beats, placements, triples);
    }


    private static int measure(ScorePageInterpretation score, int bar, Map<Integer, Beam> beams,
            Map<Integer, GrandStaffPulseClock.Placement> placements, Set<String> triples) {
        var notes = score.notes();
        var anchors = new ArrayList<Integer>();
        var moving = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != bar) continue;
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL)
                return 0;
            if (n.stemDirection() == 0) continue;
            if (n.augmentationDots() != 0 || n.beamCount() > 2
                    || n.tupletDivisor() != 1 && n.tupletDivisor() != 3) return 0;
            if (n.beamCount() == 0) anchors.add(i);
            else moving.add(i);
        }
        if (anchors.size() < 2 || moving.isEmpty()) return 0;
        Comparator<Integer> byPosition = Comparator.comparingDouble(i -> notes.get(i).positionInMeasure());
        anchors.sort(byPosition);
        moving.sort(byPosition);
        var first = notes.get(anchors.get(0));
        if (first.positionInMeasure() > .21) return 0;
        int beats = 0;
        for (int index : anchors) {
            var n = notes.get(index);
            double length = n.unbeamedDurationBeats();
            if (n.staffIndex() != first.staffIndex() || n.stemDirection() != first.stemDirection()
                    || n.tupletDivisor() != 1 || length < 1 || length != Math.rint(length)) return 0;
            beats += (int) length;
        }
        if (beats < 2 || beats > 6) return 0;
        var columns = new ArrayList<List<Integer>>();
        for (int index : moving) {
            var n = notes.get(index);
            if (n.staffIndex() == first.staffIndex() && n.stemDirection() == first.stemDirection()) return 0;
            if (columns.isEmpty() || n.positionInMeasure()
                    - notes.get(columns.get(columns.size() - 1).get(0)).positionInMeasure() > .025)
                columns.add(new ArrayList<>());
            columns.get(columns.size() - 1).add(index);
        }
        double time = 0;
        int next = 0;
        boolean straight = false, triplet = false;
        for (int a = 0; a < anchors.size(); a++) {
            int owner = anchors.get(a);
            var anchor = notes.get(owner);
            double duration = anchor.unbeamedDurationBeats();
            placements.put(owner, new GrandStaffPulseClock.Placement(time, duration, beats));
            double end = a + 1 == anchors.size() ? Double.POSITIVE_INFINITY
                    : notes.get(anchors.get(a + 1)).positionInMeasure();
            if (next >= columns.size()) return 0;
            double x = notes.get(columns.get(next).get(0)).positionInMeasure();
            double offset = 0;
            if (Math.abs(x - anchor.positionInMeasure()) > .03) {
                if (a != 0 || x <= anchor.positionInMeasure()) return 0;
                for (var rest : score.rests()) {
                    if (rest.measureIndex() == bar && rest.staffIndex() != first.staffIndex()
                            && rest.kind() == ScoreRestEvent.Kind.LITERAL
                            && Math.abs(rest.positionInMeasure() - anchor.positionInMeasure()) < .025)
                        offset = rest.durationBeats();
                }
                if (offset != .5) return 0;
            }
            int start = next;
            while (next < columns.size() && notes.get(columns.get(next).get(0)).positionInMeasure() < end - .025)
                next++;
            int count = next - start;
            boolean ternary = count == 3 && duration == 1 && offset == 0;
            if (!ternary && count != 2 * (duration - offset)) return 0;
            triplet |= ternary;
            straight |= !ternary;
            double step = ternary ? 1.0 / 3 : .5;
            String[] group = new String[2];
            for (int j = start; j < next; j++) {
                int hands = 0;
                for (int index : columns.get(j)) {
                    var n = notes.get(index);
                    int staff = n.staffIndex();
                    var beam = beams.get(index);
                    if (ternary) {
                        if (beam == null || beam.column() != j - start
                                || group[staff] != null && !group[staff].equals(beam.id())) return 0;
                        group[staff] = beam.id();
                    } else if (beam != null || n.beamCount() != 1 || n.tupletDivisor() != 1) return 0;
                    hands |= 1 << staff;
                    placements.put(index, new GrandStaffPulseClock.Placement(
                            time + offset + (j - start) * step, step, beats));
                }
                if (hands != 3) return 0;
            }
            if (ternary && (!triples.add(group[0]) || !triples.add(group[1]))) return 0;
            time += duration;
        }
        return straight && triplet && next == columns.size() ? beats : 0;
    }
}
