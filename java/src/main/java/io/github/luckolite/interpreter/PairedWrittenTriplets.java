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
        score = RepeatedTripletOpening.apply(score, inherited);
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
}
