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

/** Reconcile independently written grand-staff clocks with literal beam topology.
 * A repeated, closed lane can establish an omitted meter. Unnumbered triplets
 * additionally require independently closed evidence from the opposite staff. */
final class PairedMetricalEvidence {
    private PairedMetricalEvidence() {}

    private record Lane(int measure, int staff) {}
    private record Pulse(List<Integer> owners, double position, double duration) {}
    private record Triple(String groupId, List<List<Integer>> columns) {}
    private record Clock(double duration, List<Triple> triplets, Set<Integer> converted) {}
    private record Reading(Clock straight, Clock triplet) {
        Clock matching(double beats) {
            if (straight != null && WrittenMeterLaneEvidence.closeDuration(straight.duration(), beats)) return straight;
            if (triplet != null && WrittenMeterLaneEvidence.closeDuration(triplet.duration(), beats)) return triplet;
            return null;
        }
    }
    private record Vote(double beats, int bars, int paired, int upper, int lower) {}

    /** A closed note grid proves bar duration, while printed copies decide its spelling. */
    static ScorePageInterpretation apply(ScorePageInterpretation score, int page,
            byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        var resolved = apply(score, page, width, height);
        if (!score.meterChanges().isEmpty() || resolved.meterChanges().size() != 1) return resolved;
        var inferred = resolved.meterChanges().get(0);
        if (inferred.measureIndex() != 0) return resolved;
        var printed = openingGlyphs(resolved, labels, prepared, width, height);
        if (printed == null || printed.equals(inferred)
                || printed.numerator() * inferred.denominator()
                        != inferred.numerator() * printed.denominator()) return resolved;
        if (prepared != original && !printed.equals(openingGlyphs(resolved, labels, original, width, height)))
            return resolved;
        return resolved.withMeterChanges(List.of(printed));
    }

    private static ScoreMeterChange openingGlyphs(ScorePageInterpretation score,
            byte[] labels, byte[] gray, int width, int height) {
        for (var meter : MeterFontMatcher.standaloneReadings(
                labels, gray, width, height, score.measures(), score.notes())) {
            if (meter.measureIndex() == 0) return meter;
        }
        return null;
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, int page, int width, int height) {
        int count = score.measures().size();
        if (page > 0 || height <= 0 || width < 2L * height || count < 2 || count > 24
                || score.openingPickup() || !score.multiRestGroups().isEmpty()
                || score.notes().isEmpty() || score.notes().size() > 4096
                || score.notes().stream().anyMatch(n -> n.staffCount() != 2)
                || score.measures().stream().anyMatch(m -> m.cadenceQuarterBeats() != 0)) return score;
        float middle = (score.measures().get(0).top() + score.measures().get(0).bottom()) * .5f;
        if (score.measures().stream().anyMatch(m -> m.top() >= middle || m.bottom() <= middle)) return score;

        if (!score.meterChanges().isEmpty()) return sustainedOpening(score);

        var grouped = new HashMap<Lane, List<Integer>>();
        var notes = score.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            grouped.computeIfAbsent(new Lane(n.measureIndex(), n.staffIndex()), unused -> new ArrayList<>()).add(i);
        }
        var triples = triples(score);
        Reading[][] readings = new Reading[count][2];
        for (int measure = 0; measure < count; measure++) for (int staff = 0; staff < 2; staff++) {
            var lane = new Lane(measure, staff);
            readings[measure][staff] = read(score, lane, grouped.getOrDefault(lane, List.of()),
                    triples.getOrDefault(lane, List.of()));
        }
        var repeated = repeatedPulses(score, grouped, readings);
        if (repeated != null) return score.withMeterChanges(List.of(repeated));
        if (count < 3) return score;
        var votes = new ArrayList<Vote>();
        for (double beats : new double[]{1.5, 2, 3, 4, 4.5, 6}) {
            int bars = 0, paired = 0, upper = 0, lower = 0;
            for (var row : readings) {
                var a = row[0].matching(beats);
                var b = row[1].matching(beats);
                // A transformed lane cannot select a meter on its own.
                boolean u = a != null && (a.converted().isEmpty() || b != null && b.converted().isEmpty());
                boolean l = b != null && (b.converted().isEmpty() || a != null && a.converted().isEmpty());
                if (u) upper++;
                if (l) lower++;
                if (u || l) bars++;
                if (u && l) paired++;
            }
            votes.add(new Vote(beats, bars, paired, upper, lower));
        }
        votes.sort(Comparator.comparingInt(Vote::paired).reversed()
                .thenComparing(Comparator.comparingInt(Vote::bars).reversed()));
        Vote winner = votes.get(0);
        if (winner.beats() == 4) return score;
        // Two closed bars can suffice when incomplete voices prevent a majority.
        // Require a repeated staff and either simultaneous agreement or an
        // uncontested majority on that staff. Never displace a closed 4/4 lane.
        boolean majority = winner.bars() * 2 > count;
        boolean strong = majority && (winner.paired() > 0 || winner.bars() >= 3);
        if (!strong) {
            if (Math.max(winner.upper(), winner.lower()) < 2
                    || !majority && (winner.paired() == 0 || winner.bars() * 3 < count)) return score;
            for (Vote other : votes.subList(1, votes.size())) {
                if (other.bars() > 0 && (other.beats() == 4 || winner.paired() == 0
                        || other.bars() >= winner.bars())) return score;
            }
        }
        for (Vote other : votes.subList(1, votes.size())) {
            if (other.paired() >= winner.paired() && other.bars() >= winner.bars()
                    || other.beats() == 4 && other.bars() >= 2) return score;
            if (winner.paired() == 0 && other.bars() >= winner.bars()) return score;
        }
        ScoreMeterChange meter = meter(winner.beats());
        // Retain original note ownership and only transform a lane whose opposite
        // staff independently closes this same duration in this physical bar.
        var edited = new ArrayList<>(notes);
        var marked = new HashSet<String>();
        for (var row : readings) {
            var a = row[0].matching(winner.beats());
            var b = row[1].matching(winner.beats());
            if (a == null || b == null) continue;
            if (a.converted().isEmpty() == b.converted().isEmpty()) continue;
            Clock triplet = a.converted().isEmpty() ? b : a;
            for (int i : triplet.converted()) {
                edited.set(i, edited.get(i).withBeamCount(1).withTupletRatio(3, 2));
            }
            for (Triple group : triplet.triplets()) marked.add(group.groupId());
        }
        // Preserve the established contextual retry for a clock already proved by complete lanes.
        // A separately proved short pickup requires the meter of the following full bars.
        double pickup = ScoreOpeningDuration.provedQuarterBeats(score, 4);
        if (meter.equals(WrittenMeterLaneEvidence.croppedMeter(score.measures(), score.notes(), width, height))
                && (!Double.isFinite(pickup) || pickup >= winner.beats())) return score;
        var result = score.withMeterChanges(List.of(meter));
        if (marked.isEmpty()) return result;
        var source = score.beamSource();
        var newGroups = new ArrayList<ScoreBeamSource.Group>();
        for (var g : source.groups()) newGroups.add(marked.contains(g.id())
                ? new ScoreBeamSource.Group(g.id(), g.columns(), g.bridges(), g.hooks(), ScoreBeamSource.TupletMark.UNNUMBERED)
                : g);
        return result.withNotes(edited, IntStream.range(0, edited.size()).boxed().toList())
                .withBeamSource(new ScoreBeamSource(newGroups, source.detachedColumns(), source.noteOrigins()))
                .withClockContextSource(score.clockContextSource());
    }

    /** Two simultaneous sustained voices establish the length before a printed change. */
    private static ScorePageInterpretation sustainedOpening(ScorePageInterpretation score) {
        if (score.meterChanges().get(0).measureIndex() != 1
                || score.rests().stream().anyMatch(r -> r.measureIndex() == 0)) return score;
        var opening = score.notes().stream().filter(n -> n.measureIndex() == 0).toList();
        double start = opening.stream().mapToDouble(ScoreNoteEvent::positionInMeasure).min().orElse(1);
        if (start > .16) return score;
        int sustained = 0, moving = 0;
        double last = 0;
        for (var n : opening) {
            if (n.staffIndex() < 0 || n.staffIndex() > 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()) return score;
            if (n.positionInMeasure() <= start + .024 && n.unbeamedDurationBeats() == 2
                    && n.augmentationDots() == 1 && n.beamCount() == 0) {
                sustained |= 1 << n.staffIndex();
            } else {
                if (n.beamCount() < 1) return score;
                moving++;
                last = Math.max(last, n.positionInMeasure());
            }
        }
        if (sustained != 3 || moving < 6 || last < .78
                || score.meterChanges().get(0).quarterBeats() == 3) return score;
        var changes = new ArrayList<>(score.meterChanges());
        changes.add(0, meter(3));
        return score.withMeterChanges(changes);
    }

    // Read complete sequences before choosing a meter. Each chord casts
    // one duration vote. A beam attached to a minority of chord members
    // cannot by itself shorten the whole voice.
    private record Sequence(List<Double> positions, List<Integer> ticks, boolean chords) {
        boolean aligned(Sequence other) {
            if (other == null || !ticks.equals(other.ticks)) return false;
            for (int i = 0; i < ticks.size(); i++)
                if (Math.abs(positions.get(i) - other.positions.get(i)) > .035) return false;
            return true;
        }

        boolean supports(List<Integer> pattern) {
            if (ticks.size() != pattern.size()) return false;
            int missing = 0;
            for (int i = 0; i < ticks.size(); i++) {
                if (ticks.get(i).equals(pattern.get(i))) continue;
                // Permit one missing dot only in a repeated compound pulse.
                if (ticks.get(i) != 4 || pattern.get(i) != 6 || ++missing > 1
                        || !pattern.stream().allMatch(t -> t == 6)) return false;
            }
            return true;
        }
    }

    private static ScoreMeterChange repeatedPulses(ScorePageInterpretation score,
            Map<Lane, List<Integer>> grouped, Reading[][] readings) {
        if (!score.clockContextSource().meters().isEmpty()) return null;
        for (var row : readings) for (var reading : row)
            if (reading.matching(4) != null) return null;
        if (score.rests().isEmpty()
                && (dividedHalf(score.notes(), grouped, readings.length, 0)
                || dividedHalf(score.notes(), grouped, readings.length, 1))) return meter(2);
        int closed = RestClosedPulses.resolve(score, null);
        if (closed != 0) return meter(closed);
        var silent = new HashSet<Lane>();
        for (var rest : score.rests()) silent.add(new Lane(rest.measureIndex(), rest.staffIndex()));
        var sequences = new HashMap<Lane, Sequence>();
        for (var entry : grouped.entrySet()) {
            if (silent.contains(entry.getKey())) continue;
            var sequence = sequence(score.notes(), entry.getValue());
            if (sequence != null) sequences.put(entry.getKey(), sequence);
        }
        ScoreMeterChange winner = null;
        // Never invent a duration pattern. Only test sequences actually
        // observed in full, retaining the competing default four-beat clock.
        for (var seed : sequences.entrySet()) {
            var pattern = seed.getValue().ticks();
            int ticks = pattern.stream().mapToInt(Integer::intValue).sum();
            if (ticks == 16) return null;
            if (ticks != 8 && ticks != 12 && ticks != 18 && ticks != 24) continue;
            boolean compound = pattern.stream().allMatch(t -> t == 6);
            if (!compound && !seed.getValue().chords()) continue;
            int votes = 0, hand = seed.getKey().staff();
            for (int bar = 0; bar < readings.length; bar++) {
                var seq = sequences.get(new Lane(bar, hand));
                if (seq == null || !seq.supports(pattern)) continue;
                var other = new Lane(bar, 1 - hand);
                if (compound) {
                    var attacks = grouped.getOrDefault(other, List.of());
                    if (attacks.size() < 2 * pattern.size() || seq.positions().stream().anyMatch(x ->
                            attacks.stream().noneMatch(j -> Math.abs(score.notes().get(j).positionInMeasure() - x) < .045)
                            && score.rests().stream().noneMatch(r -> r.measureIndex() == other.measure()
                                && r.staffIndex() == other.staff() && Math.abs(r.positionInMeasure() - x) < .045))) continue;
                } else {
                    var opposite = sequences.get(other);
                    if (!seq.chords() || !seq.aligned(opposite) || !opposite.chords()) continue;
                }
                votes++;
            }
            if (votes < 2 || votes * 2 < readings.length) continue;
            var meter = compound ? new ScoreMeterChange(0, ticks / 2, 8) : meter(ticks / 4.0);
            if (winner != null && !winner.equals(meter)) return null;
            winner = meter;
        }
        return winner;
    }

    // A half note sharing a staff with four opposed eighths gives the span
    // independently of the other hand's two sixteenth-note groups.
    private static boolean dividedHalf(List<ScoreNoteEvent> notes, Map<Lane, List<Integer>> grouped,
            int bars, int slow) {
        boolean clearFast = false, clearSlow = false;
        for (int m = 0; m < bars; m++) {
            var slowIds = grouped.get(new Lane(m, slow));
            var fastIds = grouped.get(new Lane(m, 1 - slow));
            if (slowIds == null || fastIds == null || slowIds.size() < 5 || fastIds.size() < 8) return false;
            ScoreNoteEvent held = null;
            for (int id : slowIds) {
                var n = notes.get(id);
                if (n.unbeamedDurationBeats() != 2 || n.beamCount() != 0) continue;
                if (held != null || n.positionInMeasure() > .18f || n.stemDirection() == 0) return false;
                held = n;
            }
            if (held == null) return false;
            double end = 0;
            for (int id : fastIds) end = Math.max(end, notes.get(id).positionInMeasure());
            double step = (end - held.positionInMeasure()) / 7;
            if (end < .80 || step < .09) return false;
            for (var ids : List.of(slowIds, fastIds)) {
                boolean fast = ids == fastIds;
                int occupied = 0, damaged = 0, direction = fast ? 0 : -held.stemDirection();
                for (int id : ids) {
                    var n = notes.get(id);
                    if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                            || n.tupletDivisor() != 1 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                            || n.augmentationDots() != 0 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                            || NoteOrnament.tremoloBeams(n.articulations()) != 0) return false;
                    if (n == held) continue;
                    double offset = (n.positionInMeasure() - held.positionInMeasure()) / step;
                    int slot = (int) Math.round(offset);
                    if (slot < 0 || slot > 7 || Math.abs(offset - slot) > .24 || !fast && slot % 2 != 0) return false;
                    if (n.stemDirection() != 0) {
                        if (direction != 0 && n.stemDirection() != direction) return false;
                        direction = n.stemDirection();
                    }
                    int depth = fast ? 2 : 1;
                    if (n.beamCount() != depth) {
                        if (n.beamCount() != depth - 1 || !fast && n.unbeamedDurationBeats() != 1) return false;
                        damaged |= 1 << slot;
                    }
                    occupied |= 1 << slot;
                }
                if (direction == 0 || occupied != (fast ? 0xff : 0x55) || Integer.bitCount(damaged) > 1) return false;
                if (damaged == 0) {
                    if (fast) clearFast = true;
                    else clearSlow = true;
                }
            }
        }
        return clearFast && clearSlow;
    }


    private static Sequence sequence(List<ScoreNoteEvent> notes, List<Integer> ids) {
        if (ids.size() < 3 || ids.size() > 48) return null;
        var ordered = new ArrayList<>(ids);
        ordered.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var positions = new ArrayList<Double>();
        var ticks = new ArrayList<Integer>();
        boolean chords = true;
        int sum = 0;
        for (int k = 0; k < ordered.size();) {
            double x = notes.get(ordered.get(k)).positionInMeasure();
            positions.add(x);
            int total = 0, best = 0, duration = 0;
            var votes = new int[9];
            while (k < ordered.size()) {
                var n = notes.get(ordered.get(k));
                if (n.positionInMeasure() - x > .035) break;
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
                double value = ScoreNoteTiming.writtenDurationBeats(n) * 4;
                if (value >= 1 && value <= 8 && value == (int) value && ++votes[(int) value] > best) {
                    duration = (int) value;
                    best = votes[duration];
                }
                total++;
                k++;
            }
            if (best * 2 <= total) return null;
            chords &= total >= 2;
            ticks.add(duration);
            sum += duration;
            if (sum > 24) return null;
        }
        int size = positions.size();
        if (size < 3) return null;
        double first = positions.get(0), last = positions.get(size - 1);
        if (first > .36 || last < .68 || last - first < .4) return null;
        double unit = (last - first) / (sum - ticks.get(size - 1));
        int onset = 0;
        for (int j = 1; j < size; j++) {
            onset += ticks.get(j - 1);
            if (Math.abs(positions.get(j) - first - onset * unit) > .09) return null;
        }
        return new Sequence(positions, ticks, chords);
    }

    private static ScoreMeterChange meter(double beats) {
        if (beats == 1.5 || beats == 4.5) return new ScoreMeterChange(0, (int) (beats * 2), 8);
        return new ScoreMeterChange(0, (int) beats, 4);
    }

    private static Map<Lane, List<Triple>> triples(ScorePageInterpretation score) {
        var byLane = new HashMap<Lane, List<Triple>>();
        var notes = score.notes();
        for (var group : score.beamSource().resolve().groups()) {
            if (group.columns().size() != 3 || !group.source().bridges().equals(List.of(1, 1))
                    || !group.source().hooks().isEmpty() || group.source().tupletMark() != null
                    || group.columns().stream().anyMatch(c -> !c.usable())) continue;
            var columns = group.columns().stream().map(ScoreBeamSource.ResolvedColumn::owners).toList();
            var first = notes.get(columns.get(0).get(0));
            var lane = new Lane(first.measureIndex(), first.staffIndex());
            if (columns.stream().flatMap(List::stream).map(notes::get).anyMatch(n ->
                    n.measureIndex() != lane.measure() || n.staffIndex() != lane.staff()
                            || n.beamCount() < 1 || n.beamCount() > 2 || n.tupletDivisor() != 1
                            || n.augmentationDots() != 0 || n.crossStaffBeam())) continue;
            double a = position(notes, columns.get(0)), b = position(notes, columns.get(1)),
                    c = position(notes, columns.get(2));
            if (!(a < b && b < c) || Math.abs((b - a) - (c - b)) > .20 * (c - a)) continue;
            byLane.computeIfAbsent(lane, unused -> new ArrayList<>()).add(new Triple(group.source().id(), columns));
        }
        return byLane;
    }

    private static Reading read(ScorePageInterpretation score, Lane lane, List<Integer> indices,
                                List<Triple> triples) {
        var notes = score.notes();
        if (indices.isEmpty()) return new Reading(null, null);
        var sorted = new ArrayList<>(indices);
        sorted.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var columns = new ArrayList<List<Integer>>();
        for (int i : sorted) {
            if (columns.isEmpty() || notes.get(i).positionInMeasure()
                    - position(notes, columns.get(columns.size() - 1)) > .023)
                columns.add(new ArrayList<>());
            columns.get(columns.size() - 1).add(i);
        }
        var mapped = new ArrayList<Triple>();
        var converted = new HashSet<Integer>();
        var owned = new HashSet<Integer>();
        for (Triple triple : triples) {
            int[] locations = new int[3];
            java.util.Arrays.fill(locations, -1);
            for (int j = 0; j < 3; j++) {
                for (int k = 0; k < columns.size(); k++) {
                    if (!columns.get(k).containsAll(triple.columns().get(j))) continue;
                    if (locations[j] >= 0) return new Reading(null, null);
                    locations[j] = k;
                }
            }
            if (locations[0] < 0 || locations[1] != locations[0] + 1
                    || locations[2] != locations[1] + 1) continue;
            var actual = List.of(columns.get(locations[0]), columns.get(locations[1]), columns.get(locations[2]));
            for (var col : actual) {
                if (col.stream().map(notes::get).anyMatch(n -> n.beamCount() < 1 || n.beamCount() > 2
                        || n.tupletDivisor() != 1 || n.augmentationDots() != 0)) return new Reading(null, null);
                for (int i : col) {
                    if (!converted.add(i)) return new Reading(null, null);
                    var n = notes.get(i);
                    if (n.stemDirection() == 0 || n.beamCount() == 1) owned.add(i);
                }
            }
            mapped.add(triple);
        }
        var pulses = new ArrayList<Pulse>();
        for (int j = 0; j < columns.size(); j++) {
            var col = columns.get(j);
            double duration = chordDuration(notes, col, owned);
            if (!Double.isFinite(duration)) return new Reading(null, null);
            pulses.add(new Pulse(col, position(notes, col), duration));
        }
        for (var rest : score.rests()) {
            if (rest.measureIndex() != lane.measure() || rest.staffIndex() != lane.staff()) continue;
            if (rest.isFullMeasure() || rest.durationBeats() <= 0 || pulses.stream().anyMatch(
                    p -> Math.abs(p.position() - rest.positionInMeasure()) < .024)) return new Reading(null, null);
            pulses.add(new Pulse(List.of(), rest.positionInMeasure(), rest.durationBeats()));
        }
        pulses.sort(Comparator.comparingDouble(Pulse::position));
        if (pulses.size() == 1) {
            var p = pulses.get(0);
            return new Reading(!p.owners().isEmpty() && p.position() <= .19 && p.duration() >= 1.5
                    ? new Clock(p.duration(), List.of(), Set.of()) : null, null);
        }
        var straight = closed(pulses, List.of(), Set.of());
        var triplet = converted.isEmpty() ? null : closed(pulses, mapped, converted);
        return new Reading(straight, triplet);
    }

    private static double position(List<ScoreNoteEvent> notes, List<Integer> indices) {
        return indices.stream().mapToDouble(i -> notes.get(i).positionInMeasure()).min().orElseThrow();
    }

    private static double chordDuration(List<ScoreNoteEvent> notes, List<Integer> col, Set<Integer> owned) {

        double min = Double.POSITIVE_INFINITY, max = 0;
        for (int i : col) {
            var n = notes.get(i);
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || ScoreNoteTiming.grace(n)) return Double.NaN;
            double d = ScoreNoteTiming.writtenDurationBeats(n);
            if (owned.contains(i) && n.beamCount() >= 1 && n.beamCount() <= 2
                    && n.tupletDivisor() == 1 && n.augmentationDots() == 0) d = .5;
            if (!Double.isFinite(d)) return Double.NaN;
            min = Math.min(min, d);
            max = Math.max(max, d);

        }
        return max - min <= 1.0 / 16 ? max : Double.NaN;
    }

    private static Clock closed(List<Pulse> pulses, List<Triple> groups, Set<Integer> converted) {
        double[] durations = new double[pulses.size()];
        double total = 0;
        for (int i = 0; i < pulses.size(); i++) {
            var p = pulses.get(i);
            durations[i] = !p.owners().isEmpty() && converted.contains(p.owners().get(0)) ? 1.0 / 3 : p.duration();
            total += durations[i];
        }
        if (total <= 0) return null;
        double first = pulses.get(0).position(), last = pulses.get(pulses.size() - 1).position();
        double tail = durations[durations.length - 1], span = last - first;
        if (first > .30 || span < .16 || last + tail / total < .78 || last + tail / total > 1.30) return null;
        double scale = span / Math.max(.01, (total - tail) / total);
        double onset = 0, squared = 0;
        for (int i = 0; i < pulses.size(); i++) {
            double delta = pulses.get(i).position() - first - onset / total * scale;
            squared += delta * delta;
            onset += durations[i];
        }
        if (Math.sqrt(squared / pulses.size()) > .13) return null;
        return new Clock(total, List.copyOf(groups), Set.copyOf(converted));
    }
}
