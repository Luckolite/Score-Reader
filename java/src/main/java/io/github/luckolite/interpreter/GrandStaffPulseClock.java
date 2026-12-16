// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Resolve grand-staff pulses from complementary voices and independent chord attacks. */
final class GrandStaffPulseClock {
    private GrandStaffPulseClock() {}

    // Count simultaneous chord members once. Retain the owner indices so a
    // decision can be applied without rebuilding beam, tie or slur ownership.
    private static final class Attack {
        final float x;
        final List<Integer> owners = new ArrayList<>();
        int rest = -1;
        double length;

        Attack(float x, double length) {
            this.x = x;
            this.length = length;
        }
    }

    private static final class Lane {
        final List<Attack> attacks = new ArrayList<>();
        boolean valid = true;
        double span;

        void add(float x, double length, int note, int rest) {
            if (!valid) return;
            if (!attacks.isEmpty()) {
                var last = attacks.get(attacks.size() - 1);
                if (x - last.x < .018f) {
                    if (rest >= 0 || last.rest >= 0 || length != last.length) valid = false;
                    else last.owners.add(note);
                    return;
                }
            }
            var a = new Attack(x, length);
            if (note >= 0) a.owners.add(note);
            a.rest = rest;
            attacks.add(a);
            span += length;
        }

        boolean fills(int beats) {
            return valid && span == beats && attacks.size() >= 2;
        }

        boolean eighthGrid(int beats) {
            if (!valid || attacks.size() != beats * 3) return false;
            float first = attacks.get(0).x;
            float step = (attacks.get(attacks.size() - 1).x - first) / (attacks.size() - 1);
            if (step < .75f / attacks.size() || first > 2 * step) return false;
            for (int i = 0; i < attacks.size(); i++) {
                var a = attacks.get(i);
                if (a.length != .5 || Math.abs(a.x - first - step * i) > .85f * step) return false;
                if (i > 0 && a.x - attacks.get(i - 1).x < .46f * step) return false;
            }
            return true;
        }
    }

    /** Resolve missing bar length and recurring triplet subdivisions across a system. */
    static ScorePageInterpretation reconcile(ScorePageInterpretation score,
            int page, ScoreMeterChange initial) {
        // Only the first page has a default clock rather than inherited context.
        if (page != 0 || (initial != null && (initial.numerator() != 4 || initial.denominator() != 4)))
            return score;
        int count = score.measures().size();
        if (count < 2 || score.notes().size() < 12 || score.openingPickup()
                || score.firstMeasureNumber() != 0 || score.meterChanges().size() > 1) return score;
        var printed = score.meterChanges().isEmpty() ? null : score.meterChanges().get(0);
        if (printed != null && (printed.measureIndex() != 0 || printed.denominator() != 4
                || printed.numerator() < 2)) return score;
        // Full pages already resolve the clock across systems. Do not turn
        // an excerpt's rhythm into a printed change for later systems.
        var first = score.measures().get(0);
        float mid = (first.top() + first.bottom()) * .5f;
        float previous = -1;
        for (var bar : score.measures()) {
            if (bar.left() <= previous || bar.top() >= mid || bar.bottom() <= mid
                    || bar.cadenceQuarterBeats() != 0) return score;
            previous = bar.left();
        }
        var notes = score.notes();
        var rests = score.rests();
        var lanes = new Lane[count * 2];
        for (int i = 0; i < lanes.length; i++) lanes[i] = new Lane();
        var order = new ArrayList<Integer>(notes.size() + rests.size());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() < 0 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.measureIndex() >= count) return score;
            int lane = 2 * n.measureIndex() + n.staffIndex();
            if (n.crossStaffBeam() || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) lanes[lane].valid = false;
            order.add(i);
        }
        for (int i = 0; i < rests.size(); i++) {
            var r = rests.get(i);
            if (r.measureIndex() < 0 || r.staffIndex() < 0 || r.staffIndex() > 1
                    || r.staffCount() != 2 || r.measureIndex() >= count) return score;
            order.add(~i);
        }
        order.sort(Comparator.comparingDouble(i -> i < 0 ? rests.get(~i).positionInMeasure()
                : notes.get(i).positionInMeasure()));
        for (int i : order) {
            if (i < 0) {
                var r = rests.get(~i);
                lanes[2 * r.measureIndex() + r.staffIndex()].add(r.positionInMeasure(), r.durationBeats(), -1, ~i);
            } else {
                var n = notes.get(i);
                lanes[2 * n.measureIndex() + n.staffIndex()].add(n.positionInMeasure(),
                        ScoreNoteTiming.writtenDurationBeats(n), i, -1);
            }
        }
        if (printed != null) return meteredThirds(score, lanes, printed.numerator());
        int beats = consensus(lanes);
        if (beats != 4) return score.withMeterChanges(List.of(new ScoreMeterChange(0, beats, 4)));
        return recurrentTriplets(score, lanes, beats);
    }

    // A complete, regular three-way division on one staff, corroborated
    // independently at each beat by the other hand. Reject alternate beam
    // levels when the actual printed topology supports them.
    private static boolean alignedThirds(Lane moving, Lane pulse, int beats) {
        if (!moving.valid || !pulse.valid || moving.attacks.size() != 3 * beats
                || pulse.attacks.size() != beats || moving.span <= beats || pulse.span > beats) return false;
        float step = (moving.attacks.get(3 * beats - 1).x - moving.attacks.get(0).x) / (3 * beats - 1);
        if (step < .8f / (3 * beats) || moving.attacks.get(0).x > 1.6f * step) return false;
        int eighths = 0;
        for (int i = 0; i < moving.attacks.size(); i++) {
            var a = moving.attacks.get(i);
            if ((a.length != .5 && a.length != .25) || a.rest >= 0) return false;
            if (a.length == .5) eighths++;
            if (i % 3 == 0) {
                var p = pulse.attacks.get(i / 3);
                if (p.rest >= 0 || Math.abs(p.x - a.x) > .35f * step
                        || p.length != 1 && p.length != .5 && p.length != .25) return false;
            }
            if (i > 0 && Math.abs((a.x - moving.attacks.get(i - 1).x) / step - 1) > .45f) return false;
        }
        return eighths >= 2 * beats;
    }

    private static ScorePageInterpretation meteredThirds(ScorePageInterpretation score, Lane[] lanes, int beats) {
        var matches = new ArrayList<Integer>();
        for (int i = 0; i < lanes.length; i++)
            if (alignedThirds(lanes[i], lanes[i ^ 1], beats)) matches.add(i);
        if (matches.size() < 2) return score;
        var notes = new ArrayList<>(score.notes());
        // A marked subdivision or a surviving cross-beat beam has priority over spacing.
        var protectedNotes = new java.util.BitSet();
        var beamed = new java.util.BitSet();
        for (var group : score.beamSource().resolve().groups()) {
            boolean secondary = !group.source().hooks().isEmpty()
                    || group.source().bridges().stream().anyMatch(mask -> mask != 1);
            for (var column : group.columns())
                for (int owner : column.owners()) {
                    beamed.set(owner);
                    if (secondary || !column.usable()) protectedNotes.set(owner);
                }
        }
        matches.removeIf(i -> {
            for (var a : lanes[i].attacks) for (int n : a.owners)
                if (protectedNotes.get(n) || silentGap(notes.get(n))) return true;
            for (var a : lanes[i ^ 1].attacks) for (int n : a.owners)
                if (beamed.get(n) || silentGap(notes.get(n))) return true;
            return false;
        });
        // Require recurrence in the same hand. Allow an intervening damaged bar.
        var agreed = new java.util.BitSet();
        for (int i : matches) agreed.set(i);
        matches.removeIf(i -> !(i >= 2 && agreed.get(i - 2)) && !agreed.get(i + 2)
                && !(i >= 4 && agreed.get(i - 4)) && !agreed.get(i + 4));
        if (matches.isEmpty()) return score;
        for (int i : matches) {
            for (var a : lanes[i].attacks) for (int owner : a.owners) {
                var n = notes.get(owner);
                notes.set(owner, n.withBeamCount(1).withTupletRatio(3, 2));
            }
            for (var a : lanes[i ^ 1].attacks) for (int owner : a.owners) {
                var n = notes.get(owner);
                if (n.beamCount() != 0) notes.set(owner, n.withBeamAndStem(0, n.stemDirection(), 1));
            }
        }
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return score.withNotes(notes, owners).withClockContextSource(score.clockContextSource());
    }

    private static boolean silentGap(ScoreNoteEvent note) {
        return note.leadingRestBeats() > 0 || note.followingRestBeats() > 0;
    }


    private static int consensus(Lane[] lanes) {
        int usable = 0;
        int[] votes = new int[5], pairs = new int[5], dense = new int[5];
        for (int i = 0; i < lanes.length; i++) {
            var lane = lanes[i];
            if (lane.valid) usable++;
            for (int beat = 2; beat <= 4; beat++) {
                if (!lane.fills(beat)) continue;
                votes[beat]++;
                if (lane.attacks.size() >= 4) dense[beat]++;
                if (i % 2 == 1 && lanes[i - 1].fills(beat)) pairs[beat]++;
            }
        }
        // One short voice can mean silence, a pickup or missing ink. Require
        // repeated agreement in both hands and independent subdivisions.
        if (pairs[4] != 0) return 4;
        for (int b : new int[] {2, 3}) {
            if (pairs[b] >= 2 && dense[b] >= 2 && votes[b] * 2 >= usable
                    && votes[b] * 3 >= lanes.length
                    && votes[b] > 2 * votes[5 - b] && votes[b] > 2 * votes[4]) return b;
        }
        return 4;
    }

    private static ScorePageInterpretation recurrentTriplets(ScorePageInterpretation score, Lane[] lanes, int beats) {
        var grids = new ArrayList<Lane>();
        boolean anchored = false;
        for (int i = 0; i < lanes.length; i++) {
            if (!lanes[i].eighthGrid(beats)) continue;
            grids.add(lanes[i]);
            if (lanes[i ^ 1].fills(beats)) anchored = true;
        }
        if (grids.size() < 2 || !anchored || score.beamSource().groups().isEmpty()) return score;
        var starts = new HashMap<Integer, ScoreBeamSource.ResolvedGroup>();
        for (var group : score.beamSource().resolve().groups()) {
            if (group.columns().size() != 3 || group.columns().stream().anyMatch(c -> !c.usable())
                    || group.source().bridges().stream().anyMatch(mask -> mask != 1)) continue;
            for (int owner : group.columns().get(0).owners()) starts.put(owner, group);
        }
        int triples = 0;
        var supported = new ArrayList<Lane>();
        for (var lane : grids) {
            int groups = 0;
            for (int i = 0; i < lane.attacks.size(); i += 3) {
                for (int owner : lane.attacks.get(i).owners) {
                    var group = starts.get(owner);
                    if (group != null
                            && lane.attacks.get(i + 1).owners.containsAll(group.columns().get(1).owners())
                            && lane.attacks.get(i + 2).owners.containsAll(group.columns().get(2).owners())) {
                        groups++;
                        break;
                    }
                }
            }
            if (groups > 0) {
                supported.add(lane);
                triples += groups;
            }
        }
        if (supported.size() < 2 || triples < beats) return score;
        var notes = new ArrayList<>(score.notes());
        var rests = new ArrayList<>(score.rests());
        for (var lane : supported) {
            for (var a : lane.attacks) {
                for (int owner : a.owners) {
                    var n = notes.get(owner).withTupletRatio(3, 2);
                    if (n.leadingRestBeats() == .5f) n = n.withLeadingRest(1f / 3);
                    if (n.followingRestBeats() == .5f) n = n.withFollowingRest(1f / 3);
                    notes.set(owner, n);
                }
                if (a.rest >= 0) {
                    var r = rests.get(a.rest);
                    rests.set(a.rest, new ScoreRestEvent(r.measureIndex(), r.positionInMeasure(), r.pageY(),
                            r.pageHeight(), r.staffIndex(), r.staffCount(), 1.0 / 3));
                }
            }
        }
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return score.withNotes(notes, owners)
                .withRests(rests);
    }



    record Placement(double onset, double duration, float span) {}

    static Map<ScoreNoteEvent, Placement> resolve(ScorePageInterpretation score) {
        if (score.notes().size() < 5) return Map.of();
        var rows = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : score.notes()) rows.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(n);
        var rests = new HashMap<Integer, List<ScoreRestEvent>>();
        for (var r : score.rests()) rests.computeIfAbsent(r.measureIndex(), k -> new ArrayList<>()).add(r);
        var result = new IdentityHashMap<ScoreNoteEvent, Placement>();
        for (var entry : rows.entrySet()) {
            int bar = entry.getKey();
            if (bar == 0 && score.openingPickup()) continue;
            ScoreMeterChange meter = null;
            for (var change : score.meterChanges())
                if (change.measureIndex() <= bar && (meter == null || change.measureIndex() > meter.measureIndex()))
                    meter = change;
            if (meter == null || !compound(meter)) {
                if (!rests.containsKey(bar) && (meter == null || meter.numerator() == meter.denominator() && meter.numerator() <= 4)) {
                    if (score.beamSource().groups().isEmpty()) quarterChords(entry.getValue(), result);
                    halfChords(entry.getValue(), result);
                }
                continue;
            }
            var placements = measure(entry.getValue(), rests.getOrDefault(bar, List.of()), meter.numerator() / 3);
            if (placements != null) result.putAll(placements);
        }
        return result;
    }

    // Four regularly spaced chords, with independent quarter anchors in both hands.
    // A missing anchor, extra attack, rest or recorded beam makes the clock ambiguous.
    // Adjacent seconds are engraved to either side of a stem. When both staves
    // independently fill the bar with two half-note attacks, keep them together.
    private static void halfChords(List<ScoreNoteEvent> notes, Map<ScoreNoteEvent, Placement> result) {
        if (notes.size() < 5 || notes.size() > 16) return;
        int occupied = 0;
        float first = 1, second = 1, endFirst = 0, endSecond = 0;
        for (var n : notes) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.beamCount() != 0 || n.augmentationDots() != 0 || n.unbeamedDurationBeats() != 2
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.articulations() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return;
            float x = n.positionInMeasure();
            if (x < .4f) {
                first = Math.min(first, x);
                endFirst = Math.max(endFirst, x);
                occupied |= 1 << n.staffIndex();
            } else {
                second = Math.min(second, x);
                endSecond = Math.max(endSecond, x);
                occupied |= 4 << n.staffIndex();
            }
        }
        if (occupied != 15 || endFirst > .34f || second < .48f || endSecond > .84f
                || second - endFirst < .30f || endFirst - first > .12f || endSecond - second > .12f) return;
        for (var n : notes) result.put(n, new Placement(n.positionInMeasure() < .4f ? 0 : 2, 2, 4));
    }

    private static void quarterChords(List<ScoreNoteEvent> notes, Map<ScoreNoteEvent, Placement> result) {
        if (notes.size() < 12 || notes.size() > 32) return;
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float first = notes.get(0).positionInMeasure();
        float spacing = (notes.get(notes.size() - 1).positionInMeasure() - first) / 3;
        if (first > .3f || spacing < .17f || spacing > .29f || 1 - first - 3 * spacing > spacing) return;
        int start = 0, opposed = 0, upper = 0;
        for (int beat = 0; beat < 4; beat++) {
            if (start == notes.size()) return;
            float x = notes.get(start).positionInMeasure();
            if (Math.abs(x - first - spacing * beat) > spacing * .16f) return;
            int up = 0, down = 0, treble = 0;
            boolean quarter = false, flagged = false;
            while (start < notes.size() && notes.get(start).positionInMeasure() - x <= .022f) {
                var n = notes.get(start++);
                if (n.staffCount() != 2 || n.stemDirection() == 0 || n.augmentationDots() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.beamCount() > 3
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || (n.articulations() & NoteOrnament.GRACE) != 0
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
                if (n.beamCount() == 0) {
                    if (ScoreNoteTiming.writtenDurationBeats(n) != 1) return;
                    quarter = true;
                } else {
                    if (n.staffIndex() == 0) return;
                    flagged = true;
                }
                if (n.staffIndex() == 0) treble++;
                else if (n.stemDirection() > 0) up++;
                else down++;
            }
            if (!quarter || up + down < 2 || up == 1 || down == 1) return;
            if (up > 0 && down > 0) opposed++;
            else if (flagged) return;
            if (treble > 0) upper++;
        }
        if (start != notes.size() || opposed < 2 || upper < 3) return;
        for (var n : notes)
            result.put(n, new Placement(Math.round((n.positionInMeasure() - first) / spacing), 1, 4));
    }

    private static boolean compound(ScoreMeterChange m) {
        return m.denominator() == 8 && m.numerator() >= 6 && m.numerator() <= 12 && m.numerator() % 3 == 0;
    }

    private static Map<ScoreNoteEvent, Placement> measure(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, int pulses) {
        if (notes.size() < 5 * pulses || notes.size() > 16 * pulses || rests.size() > pulses) return null;
        var columns = new ArrayList<List<ScoreNoteEvent>>();
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (var n : notes) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.beamCount() > 2 || n.augmentationDots() > 1
                    || n.leadingRestBeats() != 0
                    || (n.articulations() & NoteOrnament.GRACE) != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            if (columns.isEmpty() || n.positionInMeasure() - x(columns.get(columns.size() - 1)) > .018f)
                columns.add(new ArrayList<>());
            columns.get(columns.size() - 1).add(n);
        }
        int count = columns.size();
        if (count != 3 * pulses || x(columns.get(0)) > .20f || x(columns.get(count - 1)) < .76f)
            return null;
        float span = pulses * 1.5f;
        var result = new IdentityHashMap<ScoreNoteEvent, Placement>();
        int used = 0;
        for (int i = 0; i < count; i += 3) {
            var start = columns.get(i);
            var inner = columns.get(i + 1);
            var end = columns.get(i + 2);
            float next = i + 3 == count ? 1 : x(columns.get(i + 3));
            float size = next - x(start);
            if (size * pulses < .60f || size * pulses > 1.30f
                    || x(inner) - x(start) < .23f * size || x(end) - x(inner) < .12f * size
                    || next - x(end) < .14f * size) return null;
            boolean gap = false;
            for (var r : rests) {
                if (r.positionInMeasure() <= x(start) || r.positionInMeasure() >= x(inner)) continue;
                if (gap || r.staffIndex() != 0 || r.staffCount() != 2 || r.durationBeats() != .25) return null;
                gap = true;
                used++;
            }
            double beat = i * .5;
            // An eighth and a printed sixteenth rest occupy the same time as a dotted eighth.
            // The next attack divides the last eighth of the bass quarter in half.
            boolean melody = false, bass = false, bassQuarter = false, held = false;
            boolean bassUp = false, bassDown = false;
            for (var n : start) {
                if (n.followingRestBeats() != 0 && !(gap && n.staffIndex() == 0 && n.beamCount() == 1
                        && n.followingRestBeats() == .25f)) return null;
                double length = ScoreNoteTiming.writtenDurationBeats(n);
                if (n.staffIndex() == 1) {
                    if (length == 1) {
                        bassQuarter = true;
                        bassUp |= n.stemDirection() == 1;
                        bassDown |= n.stemDirection() == -1;
                    }
                    else if (length == 1.5 && n.stemDirection() == -1) held = true;
                    else if (length != .25 || n.stemDirection() == 0) return null;
                } else if (length == (gap ? .5 : .75)) melody = true;
                else if (length != 1 && length != 1.5) return null;
            }
            if (!melody || !bassQuarter || held && !bassUp) return null;
            for (var n : start) {
                double d = ScoreNoteTiming.writtenDurationBeats(n);
                if (n.staffIndex() == 1 && d == .25) {
                    // An isolated short value cannot own a second clock on the same shaft.
                    if (n.stemDirection() == 1 ? !bassUp : !bassDown) return null;
                    d = 1;
                }
                result.put(n, new Placement(beat, d, span));
            }
            for (var n : inner) {
                if (n.followingRestBeats() != 0 || n.staffIndex() != 0
                        || n.augmentationDots() != 0
                        || n.beamCount() != 2 && !(gap && n.beamCount() == 1)) return null;
                result.put(n, new Placement(beat + .75, .25, span));
            }
            boolean treble = false;
            for (var n : end) {
                if (n.staffIndex() == 1) {
                    if (held && n.stemDirection() != 1) return null;
                    bass = true;
                } else treble = true;
                if (n.followingRestBeats() != 0) return null;
                double length = ScoreNoteTiming.writtenDurationBeats(n);
                // A same-direction bass reattack on the next pulse bounds a missing flag.
                if (length != .5 && !(length == 1 && n.staffIndex() == 1 && !held
                        && i + 3 < count && n.stemDirection() != 0
                        && columns.get(i + 3).stream().anyMatch(nextNote -> nextNote.staffIndex() == 1
                                && nextNote.stemDirection() == n.stemDirection()))) return null;
                result.put(n, new Placement(beat + 1, .5, span));
            }
            if (!treble || !bass) return null;
        }
        return used == rests.size() ? result : null;
    }

    private static float x(List<ScoreNoteEvent> column) {
        return column.get(0).positionInMeasure();
    }
}
