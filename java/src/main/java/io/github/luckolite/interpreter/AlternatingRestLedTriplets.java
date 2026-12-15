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

/** Rest-led piano rhythms anchored by the opposing voice. */
final class AlternatingRestLedTriplets {
    private static final double THIRD = 1.0 / 3;
    private record Pulse(int quarter, int rest, int first, int second) {}
    private record Bar(int measure, List<Pulse> pulses, int numeralCandidate) {}

    private AlternatingRestLedTriplets() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] raw, int width, int height) {
        if (raw == null || width < 1 || height < 1 || raw.length != (long) width * height) return score;
        var bars = bars(score, false);
        if (bars.size() < 2) return score;
        var notes = new ArrayList<>(score.notes());
        var rests = new ArrayList<>(score.rests());
        var groups = new ArrayList<>(score.beamSource().groups());
        var owned = new HashSet<ScoreBeamSource.Anchor>();
        for (var group : groups) for (var column : group.columns()) owned.addAll(column.members());
        for (var column : score.beamSource().detachedColumns()) owned.addAll(column.members());
        var proved = new HashMap<Integer, Bar>();
        var newGroups = new HashMap<Integer, List<ScoreBeamSource.Group>>();
        for (var bar : bars.values()) {
            if (!repeated(score, bars, bar.measure())) continue;
            var recovered = recoverPairs(score, raw, width, height, groups, owned, bar);
            if (recovered == null) continue;
            proved.put(bar.measure(), bar);
            newGroups.put(bar.measure(), recovered);
        }
        boolean changed = false;
        var aliases = new java.util.BitSet();
        for (var bar : proved.values()) {
            if (!repeated(score, proved, bar.measure())) continue;
            changed = true;
            groups.addAll(newGroups.get(bar.measure()));
            int mark = bar.numeralCandidate();
            if (mark >= 0 && !owned.contains(score.beamSource().noteOrigins().get(mark).orElseThrow())
                    && ownsRuledNumeral(score, bar, raw, width, height)) aliases.set(mark);
            for (var pulse : bar.pulses()) {
                for (int n : new int[] {pulse.first(), pulse.second()})
                    notes.set(n, notes.get(n).withTupletRatio(3, 2).withLeadingRest(0).withFollowingRest(0));
                int quarter = pulse.quarter();
                notes.set(quarter, notes.get(quarter).withLeadingRest(0).withFollowingRest(0));
                var rest = rests.get(pulse.rest());
                rests.set(pulse.rest(), new ScoreRestEvent(rest.measureIndex(), rest.positionInMeasure(), rest.pageY(),
                        rest.pageHeight(), rest.staffIndex(), rest.staffCount(), THIRD));
            }
        }
        if (!changed) return score;
        var ordinals = java.util.stream.IntStream.range(0, notes.size())
                .filter(i -> !aliases.get(i)).boxed().toList();
        var retained = aliases.isEmpty() ? notes : ordinals.stream().map(notes::get).toList();
        return score.withBeamSource(new ScoreBeamSource(
                        groups, score.beamSource().detachedColumns(), score.beamSource().noteOrigins()))
                .withNotes(retained, ordinals).withRests(rests);
    }

    private static List<ScoreBeamSource.Group> recoverPairs(ScorePageInterpretation score, byte[] raw,
            int width, int height, List<ScoreBeamSource.Group> groups,
            HashSet<ScoreBeamSource.Anchor> owned, Bar bar) {
        var region = score.measures().get(bar.measure());
        var origins = score.beamSource().noteOrigins();
        var recovered = new ArrayList<ScoreBeamSource.Group>();
        for (var pulse : bar.pulses()) {
            var first = origins.get(pulse.first()).orElseThrow();
            var second = origins.get(pulse.second()).orElseThrow();
            if (ownsSingleBeam(groups, first, second)) continue;
            if (owned.contains(first) || owned.contains(second) || first.pageIndex() != second.pageIndex()
                    || !ownsRawSingleBeam(raw, width, height, region,
                            score.notes().get(pulse.first()), score.notes().get(pulse.second()))) return null;
            recovered.add(new ScoreBeamSource.Group("rest-led-eighth-pair:" + first.pageIndex() + ":" + first.noteIndex(),
                    List.of(new ScoreBeamSource.Column(List.of(first)), new ScoreBeamSource.Column(List.of(second))),
                    List.of(1), List.of()));
        }
        return recovered;
    }

    record RestPulse(double onset, double beats, boolean unmetered) {
        RestPulse(double onset, double beats) {
            this(onset, beats, false);
        }

        // Preserve the caller's bar span. The default fourth beat does not
        // stretch a fully written three-beat voice or turn it into a pickup.
        boolean accepts(float span) {
            return span == beats || unmetered && span == 4;
        }
    }

    static Map<ScoreNoteEvent, RestPulse> restPulses(ScorePageInterpretation score) {
        if (score.rests().size() < 4) return Map.of();
        var result = heldBassPulses(score);
        var alternating = alternatingPulses(score);
        if (result.isEmpty()) return alternating;
        result.putAll(alternating);
        return result;
    }

    // A common-time fallback can leave an extra beat after every complete
    // three-beat bar. Only shorten local spans proved by both voices together.
    static void applyHeldBassSpans(ScorePageInterpretation score, float[] beats) {
        if (beats.length < 3 || beats.length != score.measures().size()
                || !score.meterChanges().isEmpty() || score.rests().size() < 4) return;
        for (var note : heldBassPulses(score).keySet()) {
            int bar = note.measureIndex();
            if (beats[bar] == 4 || beats[bar] == Float.POSITIVE_INFINITY) beats[bar] = 3;
        }
    }

    // A dotted half on its own stem is displaced horizontally from the
    // simultaneously struck eighth. Require two neighboring complete bars
    // and an independent upper voice before treating that offset as a unison.
    private static Map<ScoreNoteEvent, RestPulse> heldBassPulses(ScorePageInterpretation score) {
        if (score.measures().size() < 3 || score.rests().stream().noneMatch(r ->
                r.staffCount() == 2 && r.staffIndex() == 0 && r.durationBeats() == 1)) return Map.of();
        var starts = new HashSet<Integer>();
        var rows = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : score.notes()) {
            if (n.staffIndex() != 1 || n.staffCount() != 2 || n.unbeamedDurationBeats() != 2
                    || n.augmentationDots() != 1 || n.beamCount() != 0 || n.stemDirection() != -1
                    || n.measureIndex() < 0 || n.measureIndex() > score.measures().size() - 3
                    || n.measureIndex() == 0 && score.openingPickup()) continue;
            starts.add(n.measureIndex());
            for (int m = n.measureIndex(); m <= n.measureIndex() + 2; m++)
                rows.computeIfAbsent(m, ignored -> new ArrayList<>());
        }
        if (starts.isEmpty()) return Map.of();
        var silences = new HashMap<Integer, List<ScoreRestEvent>>();
        for (var rest : score.rests())
            if (rows.containsKey(rest.measureIndex()))
                silences.computeIfAbsent(rest.measureIndex(), ignored -> new ArrayList<>()).add(rest);
        for (var n : score.notes()) {
            var row = rows.get(n.measureIndex());
            if (row != null) row.add(n);
        }
        boolean unmetered = score.meterChanges().isEmpty();
        var meter = new ScoreMeterMap(4, score.meterChanges());
        var result = new IdentityHashMap<ScoreNoteEvent, RestPulse>();
        for (int start : starts) {
            if (!silences.containsKey(start + 1) || !silences.containsKey(start + 2)) continue;
            var group = new IdentityHashMap<ScoreNoteEvent, RestPulse>();
            int m = start;
            for (; m <= start + 2; m++) {
                if (score.measures().get(m).cadenceQuarterBeats() != 0
                        || !unmetered && meter.beatsInMeasure(m) != 3
                        || !sixEighths(rows.get(m), silences.getOrDefault(m, List.of()),
                                m == start, unmetered, group)) break;
            }
            if (m == start + 3) result.putAll(group);
        }
        return result;
    }

    private static boolean sixEighths(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            boolean opening, boolean unmetered, Map<ScoreNoteEvent, RestPulse> group) {
        var bass = new ArrayList<ScoreNoteEvent>();
        ScoreNoteEvent held = null;
        for (var n : row) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || (n.articulations() & NoteOrnament.GRACE) != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return false;
            if (n.staffIndex() == 0) continue;
            if (n.staffIndex() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0)
                return false;
            if (n.beamCount() == 1 && n.augmentationDots() == 0 && n.unbeamedDurationBeats() == 0)
                bass.add(n);
            else if (opening && held == null && n.beamCount() == 0 && n.unbeamedDurationBeats() == 2
                    && n.augmentationDots() == 1 && n.stemDirection() == -1) held = n;
            else return false;
        }
        if (bass.size() < 6 || bass.size() > 12 || opening && held == null) return false;
        bass.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var first = bass.get(0);
        double x = first.positionInMeasure(), step = (bass.get(bass.size() - 1).positionInMeasure() - x) / 5;
        if (!(x <= .24 && step >= .12 && step <= .19 && x + 5 * step >= .79) || first.stemDirection() == 0) return false;
        if (opening) {
            double displacement = (held.positionInMeasure() - x) / step;
            if (first.stemDirection() != 1 || first.staffStep() != held.staffStep()
                    || first.writtenAccidental() != held.writtenAccidental()
                    || first.clefBottomDiatonic() != held.clefBottomDiatonic()
                    || !(displacement > .15 && displacement < .5)) return false;
            group.put(held, new RestPulse(0, 3, unmetered));
        }
        int bassSlots = 0, quarterSlots = 0, eighthSlots = 0, restSlots = 0;
        for (var r : rests) {
            double at = (r.positionInMeasure() - x) / step;
            int slot = (int) Math.round(at);
            if (r.staffCount() != 2 || r.staffIndex() != 0 || r.isFullMeasure() || r.durationBeats() != 1
                    || slot < 0 || slot > 4 || slot % 2 != 0 || !(Math.abs(at - slot) < .2)
                    || (restSlots & (3 << slot)) != 0) return false;
            restSlots |= 3 << slot;
        }
        for (var n : row) {
            if (n == held) continue;
            double at = (n.positionInMeasure() - x) / step;
            int slot = (int) Math.round(at);
            if (slot < 0 || slot > 5 || !(Math.abs(at - slot) < .14)) return false;
            if (n.staffIndex() == 1) {
                if (n.stemDirection() != first.stemDirection()) return false;
                bassSlots |= 1 << slot;
            } else {
                if (n.augmentationDots() != 0 || n.leadingRestBeats() > slot * .5
                        || n.followingRestBeats() > (5 - slot) * .5) return false;
                if (n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && slot % 2 == 0)
                    quarterSlots |= 3 << slot;
                else if (n.beamCount() == 1 && n.unbeamedDurationBeats() == 0)
                    eighthSlots |= 1 << slot;
                else return false;
            }
            group.put(n, new RestPulse(slot * .5, 3, unmetered));
        }
        // Each quarter covers two consecutive eighth slots. Eighths must form full pairs.
        return bassSlots == 0b111111 && quarterSlots != 0 && (quarterSlots | eighthSlots | restSlots) == 0b111111
                && (restSlots & (quarterSlots | eighthSlots)) == 0
                && (eighthSlots & 0b010101) == ((eighthSlots >> 1) & 0b010101);
    }

    private static Map<ScoreNoteEvent, RestPulse> alternatingPulses(ScorePageInterpretation score) {
        var candidates = new HashMap<Integer, List<ScoreRestEvent>>();
        for (var r : score.rests())
            if (r.staffCount() == 2 && r.staffIndex() == 0 && !r.isFullMeasure()
                    && (Math.abs(r.durationBeats() - THIRD / 2) <= .0001 || r.durationBeats() == .5))
                candidates.computeIfAbsent(r.measureIndex(), ignored -> new ArrayList<>());
        if (candidates.isEmpty()) return Map.of();
        for (var r : score.rests()) {
            var rests = candidates.get(r.measureIndex());
            if (rests != null) rests.add(r);
        }
        candidates.values().removeIf(row -> row.size() < 4 || row.size() > 8);
        if (candidates.isEmpty()) return Map.of();
        var rows = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : score.notes())
            if (candidates.containsKey(n.measureIndex()))
                rows.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(n);
        var result = new IdentityHashMap<ScoreNoteEvent, RestPulse>();
        for (var entry : rows.entrySet()) {
            int m = entry.getKey();
            if (m < 0 || m >= score.measures().size() || m == 0 && score.openingPickup()
                    || score.measures().get(m).cadenceQuarterBeats() != 0) continue;
            var rests = candidates.get(m);
            rests.sort(Comparator.comparingDouble(ScoreRestEvent::positionInMeasure));
            result.putAll(rests.stream().allMatch(r -> r.durationBeats() == .5)
                    ? alternatingEighths(rests, entry.getValue()) : sixteenthBar(rests, entry.getValue()));
        }
        return result;
    }

    // Opposing voices alternate eighth chords while an independent upstem quarter
    // line sounds across the rests. Each bass silence must meet an upper attack.
    private static Map<ScoreNoteEvent, RestPulse> alternatingEighths(
            List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes) {
        var melody = new ArrayList<ScoreNoteEvent>();
        for (var n : notes) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.augmentationDots() != 0
                    || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 && (n.beamCount() != 1 || n.followingRestBeats() != .5)
                    || (n.articulations() & NoteOrnament.GRACE) != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return Map.of();
            if (n.staffIndex() == 0 && n.stemDirection() == 1) melody.add(n);
        }
        int beats = melody.size();
        if (beats < 3 || beats > 4 || rests.size() < 2 * (beats - 1) - 1) return Map.of();
        melody.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float first = melody.get(0).positionInMeasure();
        float stride = (melody.get(beats - 1).positionInMeasure() - first) / (beats - 1);
        if (!(stride > .65f / beats && stride < 1.24f / beats)) return Map.of();
        for (int beat = 0; beat < beats; beat++) {
            var n = melody.get(beat);
            if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                    || !(Math.abs(n.positionInMeasure() - first - beat * stride) < .12f * stride)) return Map.of();
        }
        boolean[] occupied = new boolean[2 * (beats - 1)];
        for (var r : rests) {
            float slot = 2 * (r.positionInMeasure() - first) / stride;
            int i = Math.round(slot);
            if (r.staffCount() != 2 || r.durationBeats() != .5 || r.isFullMeasure()
                    || i < 0 || i >= 2 * (beats - 1) || r.staffIndex() != (i & 1)
                    || !(Math.abs(slot - i) < .20f) || occupied[i]) return Map.of();
            occupied[i] = true;
        }
        // A single rest under the melody may be obscured. Never assume a missing bass rest.
        for (int i = 1; i < 2 * (beats - 1); i += 2)
            if (!occupied[i]) return Map.of();
        var pulses = new IdentityHashMap<ScoreNoteEvent, RestPulse>();
        int[] bass = new int[beats], lowerVoice = new int[beats];
        int flaggedDown = 0;
        for (var n : notes) {
            float slot = 2 * (n.positionInMeasure() - first) / stride;
            int i = Math.round(slot), beat = i / 2;
            if (i < 0 || i > 2 * (beats - 1) || !(Math.abs(slot - i) < .20f)) return Map.of();
            boolean last = beat == beats - 1;
            if (n.staffIndex() == 0 && n.stemDirection() == 1) {
                pulses.put(n, new RestPulse(beat, beats));
                continue;
            }
            if (last ? n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 : n.beamCount() != 1)
                return Map.of();
            if (n.staffIndex() == 1) {
                if ((i & 1) != 0 || n.stemDirection() != 1) return Map.of();
                bass[beat]++;
            } else if (n.staffIndex() == 0) {
                if (last ? n.stemDirection() != -1 : (i & 1) != 1) return Map.of();
                lowerVoice[beat]++;
                if (!last && n.stemDirection() == -1) flaggedDown |= 1 << beat;
            } else return Map.of();
            pulses.put(n, new RestPulse(i * .5, beats));
        }
        for (int beat = 0; beat < beats; beat++)
            if (bass[beat] < 1 || bass[beat] > 3 || lowerVoice[beat] < 1 || lowerVoice[beat] > 3)
                return Map.of();
        return Integer.bitCount(flaggedDown) >= beats - 2 ? pulses : Map.of();
    }

    // A sixteenth rest and two triplet attacks fill one eighth in the upper voice.
    // Align to the regular eighth chord even when it moves onto the other staff.
    private static Map<ScoreNoteEvent, RestPulse> sixteenthBar(
            List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes) {
        int count = rests.size();
        if ((count & 1) != 0) return Map.of();
        int start = rests.get(0).durationBeats() == .5 ? 1 : 0;
        if (start == 1 && (rests.get(0).staffIndex() != 0 || rests.get(0).staffCount() != 2
                || rests.get(0).isFullMeasure())) return Map.of();
        var pulses = new IdentityHashMap<ScoreNoteEvent, RestPulse>();
        int[] members = new int[3 * count];
        float stride = (rests.get(count - 1).positionInMeasure() - rests.get(start).positionInMeasure())
                / (count - start - 1);
        if (!(stride > .55f / count && stride < 1.25f / count)) return Map.of();
        for (int i = start; i < count; i++) {
            var rest = rests.get(i);
            if (rest.isFullMeasure() || rest.staffCount() != 2 || rest.staffIndex() != 0
                    || Math.abs(rest.durationBeats() - THIRD / 2) > .0001) return Map.of();
            if (i > 0 && Math.abs(rest.positionInMeasure() - rests.get(i - 1).positionInMeasure() - stride)
                    > .35f * stride) return Map.of();
        }
        for (var n : notes) {
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffCount() != 2 || n.crossStaffBeam()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (n.articulations() & NoteOrnament.GRACE) != 0) return Map.of();
            // Leave the independent sustained bass voice on its written clock.
            if (n.beamCount() == 0) continue;
            int i = start;
            while (i + 1 < count && n.positionInMeasure() >= rests.get(i + 1).positionInMeasure()
                    - .12f * stride) i++;
            float local = i + 1 < count ? rests.get(i + 1).positionInMeasure()
                    - rests.get(i).positionInMeasure() : stride;
            float offset = (n.positionInMeasure() - rests.get(i).positionInMeasure()) / local;
            int part = Math.round(3 * offset);
            if (part < 0 || part > 2 || Math.abs(offset - part / 3f) > .14f || n.augmentationDots() != 0)
                return Map.of();
            if (part == 0) {
                if (n.beamCount() != 1 || n.tupletDivisor() != 1
                        || n.staffIndex() == 0 && n.stemDirection() != -1) return Map.of();
            } else if (n.staffIndex() != 0 || n.beamCount() != 2 || n.stemDirection() != 1
                    || n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2) return Map.of();
            members[3 * i + part]++;
            pulses.put(n, new RestPulse(i * .5 + part / 6., count * .5));
        }
        for (int i = 3 * start; i < members.length; i++)
            if (members[i] == 0 || members[i] > 2) return Map.of();
        return pulses;
    }

    static Map<ScoreNoteEvent, Double> onsets(ScorePageInterpretation score) {
        var bars = bars(score, true);
        var result = new IdentityHashMap<ScoreNoteEvent, Double>();
        for (var bar : bars.values()) {
            if (!repeated(score, bars, bar.measure())) continue;
            var notes = score.notes();
            var source = score.beamSource();
            if (bar.pulses().stream().anyMatch(p -> !ownsSingleBeam(source.groups(),
                    source.noteOrigins().get(p.first()).orElseThrow(), source.noteOrigins().get(p.second()).orElseThrow())))
                continue;
            for (int i = 0; i < 3; i++) {
                var pulse = bar.pulses().get(i);
                result.put(notes.get(pulse.quarter()), (double) i);
                result.put(notes.get(pulse.first()), i + THIRD);
                result.put(notes.get(pulse.second()), i + 2 * THIRD);
            }
        }
        return result;
    }

    private static Map<Integer, Bar> bars(ScorePageInterpretation score, boolean repaired) {
        var result = new HashMap<Integer, Bar>();
        if (score.meterChanges().stream().noneMatch(AlternatingRestLedTriplets::threeFour)) return result;
        var rests = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < score.rests().size(); i++) {
            var rest = score.rests().get(i);
            rests.computeIfAbsent(rest.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        var notes = new HashMap<Integer, List<Integer>>();
        if (score.beamSource().noteOrigins().size() != score.notes().size()) return result;
        for (int i = 0; i < score.notes().size(); i++) {
            int measure = score.notes().get(i).measureIndex();
            if (rests.containsKey(measure)) notes.computeIfAbsent(measure, ignored -> new ArrayList<>()).add(i);
        }
        for (var row : notes.entrySet()) {
            int measure = row.getKey();
            if (measure < 0 || measure >= score.measures().size() || measure == 0 && score.openingPickup()
                    || score.measures().get(measure).cadenceQuarterBeats() != 0 || !hasThreeFour(score, measure))
                continue;
            var bar = inspectBar(score, measure, row.getValue(), rests.get(measure), repaired);
            if (bar != null) result.put(measure, bar);
        }
        return result;
    }

    private static boolean threeFour(ScoreMeterChange meter) {
        return meter.numerator() == 3 && meter.denominator() == 4;
    }

    private static boolean hasThreeFour(ScorePageInterpretation score, int measure) {
        ScoreMeterChange meter = null;
        for (var m : score.meterChanges()) if (m.measureIndex() <= measure) meter = m;
        return meter != null && threeFour(meter);
    }

    private static boolean repeated(ScorePageInterpretation score, Map<Integer, Bar> bars, int measure) {
        var box = score.measures().get(measure);
        for (int other : new int[] {measure - 1, measure + 1}) {
            if (!bars.containsKey(other)) continue;
            var neighboring = score.measures().get(other);
            if (Math.abs(box.top() - neighboring.top()) <= .15f * (box.bottom() - box.top())) return true;
        }
        return false;
    }

    private static Bar inspectBar(ScorePageInterpretation score, int measure,
            List<Integer> row, List<Integer> rests, boolean repaired) {
        if (rests.size() != 3 || row.size() < 9 || row.size() > 10) return null;
        var notes = score.notes();
        var origins = score.beamSource().noteOrigins();
        rests.sort(Comparator.comparingDouble(i -> score.rests().get(i).positionInMeasure()));
        var quarters = new ArrayList<Integer>();
        for (int i : row) {
            var note = notes.get(i);
            if (origins.get(i).isEmpty() || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.crossStaffBeam()
                    || note.staffCount() != 2 || note.tiedFromPrevious() || note.boundaryTies() != 0
                    || (note.articulations() & NoteOrnament.GRACE) != 0) return null;
            if (note.staffIndex() == 1 && note.beamCount() == 0 && note.unbeamedDurationBeats() == 1
                    && note.tupletDivisor() == 1 && note.augmentationDots() == 0 && note.stemDirection() == -1)
                quarters.add(i);
        }
        if (quarters.size() != 3) return null;
        quarters.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        float[] x = new float[3];
        for (int i = 0; i < 3; i++) {
            var rest = score.rests().get(rests.get(i));
            x[i] = notes.get(quarters.get(i)).positionInMeasure();
            if (rest.isFullMeasure() || rest.staffCount() != 2 || rest.staffIndex() != (i == 1 ? 0 : 1)
                    || Math.abs(rest.durationBeats() - (repaired ? THIRD : .5)) > 1.e-6
                    || Math.abs(rest.positionInMeasure() - x[i]) > .035f) return null;
        }
        float span = (x[2] - x[0]) * .5f;
        if (span < .20f || span > .38f || Math.abs(x[1] - x[0] - span) > span * .11f) return null;
        var result = new ArrayList<Pulse>(3);
        var assigned = new HashSet<>(quarters);
        for (int i = 0; i < 3; i++) {
            int staff = i == 1 ? 0 : 1, stem = i == 1 ? -1 : 1;
            int first = -1, second = -1;
            for (int owner : row) {
                var note = notes.get(owner);
                if (note.staffIndex() != staff || note.stemDirection() != stem || note.beamCount() != 1
                        || note.augmentationDots() != 0 || note.unbeamedDurationBeats() != 0
                        || note.tupletDivisor() != (repaired ? 3 : 1)
                        || note.tupletNormalNotes() != (repaired ? 2 : 1)) continue;
                float relative = (note.positionInMeasure() - x[i]) / span;
                if (relative >= .23f && relative <= .43f) {
                    if (first >= 0) return null;
                    first = owner;
                }
                if (relative >= .55f && relative <= .77f) {
                    if (second >= 0) return null;
                    second = owner;
                }
            }
            if (first < 0 || second < 0 || !assigned.add(first) || !assigned.add(second)) return null;
            result.add(new Pulse(quarters.get(i), rests.get(i), first, second));
        }
        int numeralCandidate = -1;
        for (int i : row) if (!assigned.contains(i)) {
            var mark = notes.get(i);
            var upper = notes.get(result.get(1).first());
            if (mark.staffIndex() != 0 || mark.stemDirection() != 0 || mark.beamCount() != 1
                    || Math.abs(mark.positionInMeasure() - upper.positionInMeasure()) > .024f
                    || mark.staffStep() - upper.staffStep() < 4) return null;
            numeralCandidate = i;
        }
        return new Bar(measure, result, numeralCandidate);
    }

    private static boolean ownsRuledNumeral(ScorePageInterpretation score, Bar bar,
            byte[] raw, int width, int height) {
        var notes = score.notes();
        var mark = notes.get(bar.numeralCandidate());
        if (mark.articulations() != 0 || mark.augmentationDots() != 0 || mark.tupletDivisor() != 1
                || mark.unbeamedDurationBeats() != 0) return false;
        var region = score.measures().get(bar.measure());
        var upper = bar.pulses().get(1);
        var first = notes.get(upper.first());
        var second = notes.get(upper.second());
        int interval = Math.abs(first.staffStep() - second.staffStep());
        if (interval == 0) return false;
        float gap = Math.abs(first.pageY() - second.pageY()) * height * 2 / interval;
        float x = headX(region, mark, width), y = mark.pageY() * height;
        if (gap < 10 || gap > 28 || first.pageY() * height - y < gap * 2.3f
                || first.pageY() * height - y > gap * 4.1f) return false;
        var candidate = ruledNumeral(raw, width, height, x, y, gap);
        if (candidate == null) return false;
        var budget = new PrintedBeamShafts.Budget(100_000);
        if (!PrintedBeamShafts.at(raw, width, height, x, y, gap, budget).isEmpty()
                || budget.refused()) return false;
        var lowerFirst = notes.get(bar.pulses().get(0).first());
        var lowerLast = notes.get(bar.pulses().get(2).first());
        var opening = detachedNumeral(raw, width, height, headX(region, lowerFirst, width),
                lowerFirst.pageY() * height, gap);
        var closing = detachedNumeral(raw, width, height, headX(region, lowerLast, width),
                lowerLast.pageY() * height, gap);
        return opening != null && closing != null && similar(opening, closing)
                && similar(candidate, opening) && similar(candidate, closing);
    }

    private static float headX(MeasureRegion region, ScoreNoteEvent note, int width) {
        return (region.left() + note.positionInMeasure() * (region.right() - region.left())) * width;
    }

    private record NumeralShape(boolean[] normalized) {}

    /** Strip only thin rules witnessed on both sides of the candidate; keep two-sided crossings. */
    private static NumeralShape ruledNumeral(byte[] raw, int width, int height, float x, float y, float gap) {
        int center = Math.round(x);
        int inside = Math.round(gap * 1.10f), near = Math.round(gap * 1.20f);
        int far = Math.round(gap * 1.85f);
        int top = Math.round(y - gap * .8f), bottom = Math.round(y + gap * 1.22f);
        if (center - far <= 0 || center + far >= width - 1 || top <= 0 || bottom >= height - 1) return null;
        int w = inside * 2 + 1, h = bottom - top + 1, left = center - inside;
        var pixels = new byte[w * h];
        java.util.Arrays.fill(pixels, (byte) 255);
        var rule = new boolean[h];
        for (int row = top; row <= bottom; row++) {
            int a = 0, b = 0;
            for (int d = near; d <= far; d++) {
                if (dark(raw, width, center - d, row)) a++;
                if (dark(raw, width, center + d, row)) b++;
            }
            rule[row - top] = Math.min(a, b) >= (far - near + 1) * .78f;
        }
        boolean strippedRule = false;
        for (int row = top; row <= bottom; ) {
            int end = row;
            if (rule[row - top]) {
                while (end < bottom && rule[end + 1 - top]) end++;
                if (end - row + 1 > gap * .24f) return null;
                strippedRule = true;
            }
            for (int yy = row; yy <= end; yy++)
                for (int xx = left; xx < left + w; xx++)
                    if (dark(raw, width, xx, yy) && (!rule[row - top]
                            || neighborInk(raw, width, xx, row - 1)
                                    && neighborInk(raw, width, xx, end + 1)))
                        pixels[(yy - top) * w + xx - left] = 0;
            row = end + 1;
        }
        return strippedRule ? glyphShape(pixels, w, h, 0, 0, w - 1, h - 1,
                x - left, y - top, gap, true) : null;
    }

    private static boolean neighborInk(byte[] raw, int width, int x, int y) {
        return dark(raw, width, x - 1, y) || dark(raw, width, x, y) || dark(raw, width, x + 1, y);
    }

    private static boolean dark(byte[] raw, int width, int x, int y) {
        return (raw[y * width + x] & 255) < 130;
    }

    private static NumeralShape detachedNumeral(byte[] raw, int width, int height, float x, float y, float gap) {
        int left = Math.round(x - gap * 1.6f), right = Math.round(x + gap * 1.15f);
        int top = Math.round(y - gap * 5.8f), bottom = Math.round(y - gap * 2.85f);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return null;
        return glyphShape(raw, width, height, left, top, right, bottom, x, y, gap, false);
    }

    private static NumeralShape glyphShape(byte[] raw, int width, int height, int left, int top,
            int right, int bottom, float x, float y, float gap, boolean candidate) {
        var set = RawNumeralComponents.captureLongWindow(raw, width, height, left, top, right, bottom, 129);
        NumeralShape answer = null;
        for (var c : set.components()) {
            int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
            if (c.left <= left || c.right >= right || c.top <= top || c.bottom >= bottom
                    || w < gap * .82f || w > gap * 1.48f || h < gap * 1.10f || h > gap * 1.65f
                    || Math.abs((c.left + c.right) * .5f - x) > gap * .65f
                    || c.size() < w * h * .31f || c.size() > w * h * .73f) continue;
            if (candidate && (x < c.left || x > c.right || y < c.top || y > c.bottom)) continue;
            boolean[] mask = new boolean[w * h];
            for (int i = 0; i < c.size(); i++) {
                int at = c.pixel(i);
                mask[(at / width - c.top) * w + at % width - c.left] = true;
            }
            if (!twoBowls(mask, w, h)) continue;
            if (answer != null) return null;
            var normalized = new boolean[20 * 24];
            for (int yy = 0; yy < 24; yy++)
                for (int xx = 0; xx < 20; xx++)
                    normalized[yy * 20 + xx] = mask[((2 * yy + 1) * h / 48) * w + (2 * xx + 1) * w / 40];
            answer = new NumeralShape(normalized);
        }
        return answer;
    }

    /** A notehead has one filled oval or one continuous interior opening. */
    private static boolean twoBowls(boolean[] ink, int width, int height) {
        boolean upper = false, waist = false, lower = false;
        for (int y = 0; y < height; y++) {
            int first = width, last = -1, count = 0;
            for (int x = 0; x < width; x++)
                if (ink[y * width + x]) {
                    first = Math.min(first, x);
                    last = x;
                    count++;
                }
            if (last - first + 1 < width * .30f) continue;
            int innerPaper = last - first + 1 - count;
            float level = y / (float) height;
            if (level >= .12f && level <= .34f && innerPaper >= 2) upper = true;
            if (upper && level >= .37f && level <= .59f && innerPaper == 0) waist = true;
            if (waist && level >= .56f && level <= .83f && innerPaper >= 2) lower = true;
        }
        return upper && waist && lower;
    }

    private static boolean similar(NumeralShape a, NumeralShape b) {
        int common = 0, total = 0;
        for (int i = 0; i < a.normalized().length; i++) {
            if (a.normalized()[i]) total++;
            if (b.normalized()[i]) total++;
            if (a.normalized()[i] && b.normalized()[i]) common++;
        }
        return common * 2 >= total * .81f;
    }

    private static boolean ownsSingleBeam(List<ScoreBeamSource.Group> groups,
            ScoreBeamSource.Anchor first, ScoreBeamSource.Anchor second) {
        return groups.stream().anyMatch(group -> group.bridges().equals(List.of(1)) && group.hooks().isEmpty()
                && group.columns().get(0).members().equals(List.of(first))
                && group.columns().get(1).members().equals(List.of(second)));
    }

    private static boolean ownsRawSingleBeam(byte[] raw, int width, int height,
            MeasureRegion measure, ScoreNoteEvent first, ScoreNoteEvent second) {
        int difference = Math.abs(first.staffStep() - second.staffStep());
        if (difference < 1) return false;
        float gap = Math.abs(first.pageY() - second.pageY()) * height * 2 / difference;
        if (gap < 10 || gap > 28 || first.stemDirection() == 0 || first.stemDirection() != second.stemDirection())
            return false;
        float span = (measure.right() - measure.left()) * width;
        var budget = new PrintedBeamShafts.Budget(100_000);
        var left = PrintedBeamShafts.at(raw, width, height,
                measure.left() * width + first.positionInMeasure() * span, first.pageY() * height, gap, budget);
        var right = PrintedBeamShafts.at(raw, width, height,
                measure.left() * width + second.positionInMeasure() * span, second.pageY() * height, gap, budget);
        return !budget.refused() && left.size() == 1 && right.size() == 1
                && left.get(0).direction() == -first.stemDirection() && right.get(0).direction() == -first.stemDirection()
                && WrappedEighthTriplets.matchesBeamRails(raw, width, height, left.get(0), right.get(0), gap, 1);
    }
}
