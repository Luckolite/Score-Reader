// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import io.github.luckolite.interpreter.GrandStaffPulseClock.Placement;

/** Match paired chord attacks against an independently complete rhythmic sequence. */
final class PairedChordSequence {
    private PairedChordSequence() {}

    private static final class Attack {
        final List<ScoreNoteEvent> notes = new ArrayList<>();
        final double left;
        int halves, quarters, eighths;
        Attack(double x) { left = x; }
        void add(ScoreNoteEvent n) {
            notes.add(n);
            if (n.augmentationDots() != 0) return;
            if (n.beamCount() == 1) eighths++;
            else if (n.beamCount() == 0) {
                if (n.unbeamedDurationBeats() == 2) halves++;
                if (n.unbeamedDurationBeats() == 1) quarters++;
            }
        }
        double x() { return notes.get(notes.size() / 2).positionInMeasure(); }
        boolean aligned(Attack b) { return Math.abs(x() - b.x()) <= .035; }
        boolean fragment() {
            return notes.size() == 1 && notes.get(0).measureIndex() == 0 && x() < .10 && notes.get(0).stemDirection() == 0;
        }
        void place(Map<ScoreNoteEvent, Placement> out, double onset, double duration) {
            var p = new Placement(onset, duration, 4);
            for (var n : notes) out.put(n, p);
        }
    }

    static void place(List<ScoreNoteEvent> row, Map<ScoreNoteEvent, Placement> out) {
        place(row, out, 4);
    }

    static void place(List<ScoreNoteEvent> row, Map<ScoreNoteEvent, Placement> out, int beats) {
        if (beats < 2 || beats > 6 || row.size() < (beats <= 4 ? 6 : beats * 4) || row.size() > 72) return;
        for (var n : row) if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                || n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                || ScoreNoteTiming.grace(n)
                || out.containsKey(n)) return;
        var sorted = new ArrayList<>(row);
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        boolean tremolo = false;
        for (var n : sorted) if (NoteOrnament.tremoloBeams(n.articulations()) != 0) tremolo = true;
        if (!tremolo && dividedChords(sorted, beats, out)) return;
        if (!tremolo && openingHalves(sorted, out, beats)) return;
        var a = new ArrayList<Attack>();
        var b = new ArrayList<Attack>();
        for (var n : sorted) {
            var lane = n.staffIndex() == 0 ? a : b;
            if (lane.isEmpty() || n.positionInMeasure() - lane.get(lane.size() - 1).left > .038)
                lane.add(new Attack(n.positionInMeasure()));
            lane.get(lane.size() - 1).add(n);
        }
        if (!tremolo && (splitQuarter(a, b, beats, out) || splitQuarter(b, a, beats, out))) return;
        if (!tremolo && (displacedSecond(a, b, beats, out) || displacedSecond(b, a, beats, out))) return;
        if (row.size() < beats * 4) {
            // A provisional common-time clock can precede inferred duple meter.
            // The placements are consumed only when the final span agrees.
            if (!tremolo && beats == 4) dividedChords(sorted, 2, out);
            return;
        }
        if (mirroredEighths(a, b, beats, out) || mirroredEighths(b, a, beats, out)) return;
        if (a.size() == 2 * beats && b.size() == beats) counterpoint(a, b, out, beats);
        if (b.size() == 2 * beats && a.size() == beats) counterpoint(b, a, out, beats);
        if (tremolo) return;
        if (a.size() == beats && b.size() == beats && quarterPulse(a, b)) {
            for (int beat = 0; beat < beats; beat++) {
                var pulse = new Placement(beat, 1, beats);
                for (var n : a.get(beat).notes) out.put(n, pulse);
                for (var n : b.get(beat).notes) out.put(n, pulse);
            }
            return;
        }
        if (beats != 4 || row.size() < 18 || a.size() < 4 || b.size() < 4) return;
        if (a.get(0).fragment() && b.get(0).fragment() && a.get(0).aligned(b.get(0))
                && a.get(1).aligned(b.get(1)) && a.get(1).x() < .23 && a.get(1).x() - a.get(0).x() > .06) {
            a.remove(0);
            b.remove(0);
        }
        for (var lane : List.of(a, b)) for (var c : lane) {
            if (c.notes.size() < 2 || c.notes.stream().anyMatch(n -> n.augmentationDots() != 0)) return;
        }
        if (a.size() == b.size()) sustained(a, b, out);
        else if (a.size() > b.size()) mixed(a, b, out);
        else mixed(b, a, out);
    }

    // Opposed stems at an adjacent second may be offset far enough to
    // resemble consecutive attacks. Require a repeated split chord and a
    // separately closed dotted rhythm in the other hand.
    private static boolean splitQuarter(List<Attack> hand, List<Attack> other, int beats,
            Map<ScoreNoteEvent, Placement> out) {
        if (beats < 3 || hand.size() != other.size() + 2 || other.size() < 3 || other.size() > 6)
            return false;
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, Placement>();
        double pulse = 0;
        int j = 0;
        boolean divided = false, displaced = false;
        for (int i = 0; i < other.size(); i++) {
            if (j >= hand.size()) return false;
            var anchor = other.get(i);
            var a = hand.get(j++);
            if (!a.aligned(anchor)) return false;
            double duration = uniformLength(anchor);
            double shortValue = uniformLength(a);
            if (duration <= 0 || shortValue <= 0) return false;
            if (duration == 1.5 && shortValue == 1 && anchor.notes.size() >= 2 && oppositeSecond(a, a)) {
                if (divided || j >= hand.size()) return false;
                var extra = hand.get(j++);
                if (uniformLength(extra) != .5 || extra.notes.size() != 1) return false;
                plan.put(extra.notes.get(0), new Placement(pulse + 1, .5, beats));
                divided = true;
            } else if (duration == 1 && shortValue == 1 && divided && !displaced && a.notes.size() == 1
                    && anchor.notes.size() >= 2 && i + 1 < other.size() && j < hand.size()) {
                var neighbor = hand.get(j++);
                if (neighbor.notes.size() < 2 || uniformLength(neighbor) != 1 || neighbor.left - a.left > .085
                        || other.get(i + 1).left - neighbor.left < .12 || !oppositeSecond(a, neighbor))
                    return false;
                for (var n : neighbor.notes) plan.put(n, new Placement(pulse, 1, beats));
                displaced = true;
            } else if (duration != shortValue) return false;
            for (var n : anchor.notes) plan.put(n, new Placement(pulse, duration, beats));
            for (var n : a.notes) plan.put(n, new Placement(pulse, shortValue, beats));
            pulse += duration;
        }
        if (!displaced || j != hand.size() || !(pulse == beats || beats == 4 && pulse == 3)) return false;
        out.putAll(plan);
        return true;
    }

    private static double uniformLength(Attack a) {
        double length = ScoreNoteTiming.writtenDurationBeats(a.notes.get(0));
        for (var n : a.notes)
            if (n.tiedFromPrevious() || n.boundaryTies() != 0 || ScoreNoteTiming.writtenDurationBeats(n) != length)
                return 0;
        return length;
    }

    private static boolean oppositeSecond(Attack a, Attack b) {
        for (var n : a.notes) for (var m : b.notes)
            if (n.stemDirection() * m.stemDirection() < 0 && Math.abs(n.staffStep() - m.staffStep()) == 1) return true;
        return false;
    }

    // A displaced second can split a beamed chord into two apparent attacks.
    // Require both written lines to fill the measure and agree at shared beats.
    private static boolean displacedSecond(List<Attack> hand, List<Attack> other, int beats,
            Map<ScoreNoteEvent, Placement> out) {
        if (hand.size() <= beats || other.size() < 3 || other.size() > beats) return false;
        int otherEnd = 0;
        boolean displaced = false;
        double end = 0;
        int j = 0;
        for (var a : hand) {
            if (a.notes.size() != a.quarters && a.notes.size() != a.eighths) return false;
            int direction = 0;
            for (var n : a.notes) {
                if (n.stemDirection() * direction < 0 || n.tiedFromPrevious() || n.boundaryTies() != 0)
                    return false;
                if (n.stemDirection() != 0) direction = n.stemDirection();
            }
            if (direction == 0) return false;
            if (a.notes.get(a.notes.size() - 1).positionInMeasure() - a.left > .02) {
                if (a.eighths < 3) return false;
                boolean second = false;
                for (int k = 1; k < a.notes.size(); k++) for (int i = 0; i < k; i++)
                    second |= Math.abs(a.notes.get(i).staffStep() - a.notes.get(k).staffStep()) == 1;
                if (!second) return false;
                displaced = true;
            }
            if (j < other.size() && a.aligned(other.get(j))) {
                var b = other.get(j++);
                if (end != otherEnd || b.notes.size() != b.quarters && b.notes.size() != b.halves) return false;
                otherEnd += b.quarters > 0 ? 1 : 2;
            }
            end += a.quarters > 0 ? 1 : .5;
        }
        if (!displaced || j != other.size() || otherEnd != beats || end != beats) return false;
        double onset = 0;
        for (var a : hand) {
            double duration = a.quarters > 0 ? 1 : .5;
            var placement = new Placement(onset, duration, beats);
            for (var n : a.notes) out.put(n, placement);
            onset += duration;
        }
        return true;
    }


    // When a moving bass closes the bar independently, stemless heads on the
    // last few chord attacks cannot consume a separate subdivision.
    private static boolean mirroredEighths(List<Attack> hand, List<Attack> bass, int beats,
            Map<ScoreNoteEvent, Placement> out) {
        if (bass.size() != 2 * beats || hand.size() < 3 || hand.size() > bass.size() + 1) return false;
        if (bass.get(0).x() > .24 || bass.get(bass.size() - 1).x() < .78) return false;
        int stem = 0;
        for (var column : bass) {
            if (column.eighths != 1 || column.notes.stream().anyMatch(n -> n.beamCount() > 1
                    || n.augmentationDots() != 0 || n.beamCount() == 0 && n.unbeamedDurationBeats() < 1)) return false;
            for (var n : column.notes) if (n.beamCount() == 1) {
                if (n.stemDirection() == 0 || stem != 0 && n.stemDirection() != stem) return false;
                stem = n.stemDirection();
            }
        }
        for (var column : bass) for (var n : column.notes)
            if (n.beamCount() == 0 && n.stemDirection() != -stem) return false;
        int tick = 0, chords = 0, conflicts = 0;
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, Placement>();
        for (int i = 0; i < hand.size(); i++) {
            var col = hand.get(i);
            if (tick >= bass.size() || !col.aligned(bass.get(tick)) || col.notes.size() < 2) return false;
            if (col.eighths == 0) {
                if (i > 0) return false;
                double value = ScoreNoteTiming.writtenDurationBeats(col.notes.get(0));
                if (value < 1 || value * 2 != Math.rint(value * 2) || col.notes.stream().anyMatch(
                        n -> n.beamCount() != 0 || ScoreNoteTiming.writtenDurationBeats(n) != value)) return false;
                tick = (int) (value * 2);
                continue;
            }
            int direction = 0;
            for (var n : col.notes) {
                if (n.augmentationDots() != 0 || (n.beamCount() != 1 && n.beamCount() != 2)
                        || n.tiedFromPrevious() || n.boundaryTies() != 0) return false;
                if (n.stemDirection() == 0) {
                    if (n.beamCount() == 2) conflicts++;
                    continue;
                }
                if (n.beamCount() != 1 || direction != 0 && direction != n.stemDirection()) return false;
                direction = n.stemDirection();
            }
            if (direction == 0) return false;
            var pulse = new Placement(tick * .5, .5, beats);
            for (var n : col.notes) plan.put(n, pulse);
            if (i + 1 < hand.size() && hand.get(i + 1).notes.size() == 1) {
                var displaced = hand.get(++i).notes.get(0);
                if (tick + 1 != bass.size() || displaced.stemDirection() != 0 || direction != 1
                        || displaced.tiedFromPrevious() || displaced.boundaryTies() != 0
                        || displaced.augmentationDots() != 0 || displaced.beamCount() != 2
                        || displaced.positionInMeasure() - col.x() > .09
                        || col.notes.stream().noneMatch(n -> n.staffStep() == displaced.staffStep() + 1
                                && n.stemDirection() == 1)) return false;
                plan.put(displaced, pulse);
                conflicts++;
            }
            tick++;
            chords++;
        }
        if (tick != bass.size() || chords < 3 || conflicts == 0) return false;
        out.putAll(plan);
        return true;
    }

    // Under a complete quarter pulse a shifted head can still belong to the
    // same attack. Follow each stem direction to its next attack independently.
    private static boolean dividedChords(List<ScoreNoteEvent> sorted, int beats,
            Map<ScoreNoteEvent, Placement> out) {
        if (beats > 3 || sorted.size() > 24) return false;
        var attacks = new ArrayList<Attack>();
        for (var n : sorted) {
            if (n.tiedFromPrevious() || n.beamCount() > 1
                    || n.augmentationDots() > 1) return false;
            if (attacks.isEmpty() || n.positionInMeasure() - attacks.get(attacks.size() - 1).left > .045)
                attacks.add(new Attack(n.positionInMeasure()));
            if (attacks.size() > 3) return false;
            attacks.get(attacks.size() - 1).add(n);
        }
        if (attacks.size() != 3 || attacks.get(0).x() > .20 || attacks.get(1).x() < .43
                || attacks.get(1).x() > .67 || attacks.get(2).x() < .70) return false;
        hands: for (int hand = 0; hand < 2; hand++) {
            var plan = new java.util.IdentityHashMap<ScoreNoteEvent, Placement>();
            boolean divided = false, dotted = false;
            int pulses = 0;
            boolean held = false;
            double up = beats, down = beats;
            for (int i = 2; i >= 0; i--) {
                double onset = i == 2 && beats == 2 ? 1.5 : i;
                boolean rising = false, falling = false, pulse = false;
                for (var n : attacks.get(i).notes) {
                    if (n.staffIndex() == hand) {
                        if (n.beamCount() != 0 || n.augmentationDots() != 0 || n.unbeamedDurationBeats() != 1
                                && !(beats == 2 && i == 0 && n.unbeamedDurationBeats() == 2)) continue hands;
                        if (pulse && held != (n.unbeamedDurationBeats() == 2)) continue hands;
                        held |= n.unbeamedDurationBeats() == 2;
                        pulse = true;
                        continue;
                    }
                    int stem = n.stemDirection();
                    rising |= stem > 0;
                    falling |= stem < 0;
                    double duration = (stem == 0 ? Math.min(up, down) : stem > 0 ? up : down) - onset;
                    if (n.boundaryTies() != 0 && (i != 0 || ScoreNoteTiming.writtenDurationBeats(n) != duration))
                        continue hands;
                    if (duration == 2 && attacks.get(i).notes.stream().filter(q ->
                            q.staffIndex() == n.staffIndex() && q.stemDirection() == stem).count() < 2) continue hands;
                    if (duration == 1.5 && n.beamCount() == 0 && n.augmentationDots() == 1 && n.unbeamedDurationBeats() == 1) dotted = true;
                    else if (duration == 1.5 || n.augmentationDots() != 0 || n.beamCount() == 0 && n.unbeamedDurationBeats() != duration
                            || duration == .5 && n.beamCount() != 1) continue hands;
                    plan.put(n, new Placement(onset, duration, beats));
                }
                if (!rising && !falling) continue hands;
                if (rising) up = onset;
                if (falling) down = onset;
                divided |= rising && falling;
                if (pulse) pulses |= 1 << i;
            }
            if (!divided || (held ? !dotted || pulses != 1 : pulses != (1 << beats) - 1)) continue hands;
            out.putAll(plan);
            return true;
        }
        return false;
    }



    // A stray flag inside a solid chord must not shift both hands.
    // Require a unanimous hand and independent majorities on every beat.
    private static boolean quarterPulse(List<Attack> a, List<Attack> b) {
        int suspect = -1;
        for (int h = 0; h < 2; h++) {
            var lane = h == 0 ? a : b;
            double first = lane.get(0).x();
            double step = (lane.get(lane.size() - 1).x() - first) / (lane.size() - 1);
            if (step < .62 / lane.size() || first > 1.65 * step
                    || 1 - lane.get(lane.size() - 1).x() > 1.3 * step) return false;
            for (int i = 0; i < lane.size(); i++) {
                var c = lane.get(i);
                if (!c.aligned(b.get(i)) || Math.abs(c.x() - first - step * i) > .18 * step
                        || c.quarters < 2 || c.notes.size() > c.quarters + 1) return false;
                int stem = 0;
                for (var n : c.notes) {
                    // An isolated final flag can face away from the chord. Require
                    // another suspect flag in this hand and no tie or rest evidence.
                    if (i == lane.size() - 1 && suspect == h && n.beamCount() == 1
                            && n.augmentationDots() == 0 && !n.tiedFromPrevious() && n.boundaryTies() == 0)
                        continue;
                    if (n.augmentationDots() != 0 || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1
                            || stem * n.stemDirection() < 0) return false;
                    if (n.stemDirection() != 0) stem = n.stemDirection();
                    if (n.beamCount() > 0) {
                        if (suspect >= 0 && suspect != h) return false;
                        suspect = h;
                    }
                }
            }
        }
        return suspect >= 0;
    }

    // A sustained pair of half-note chords in each hand bounds the
    // interleaved answering voices. Reconstruct both replies from their ends.
    private static void sustained(List<Attack> a, List<Attack> b, Map<ScoreNoteEvent, Placement> out) {
        if (a.size() % 2 != 0 || a.size() > 8) return;
        int half = a.size() / 2;
        double[] durations = new double[half];
        double total = 0;
        for (int i = 0; i < half; i++) {
            var first = a.get(i);
            var next = a.get(i + half);
            if (!first.aligned(b.get(i)) || !next.aligned(b.get(i + half))) return;
            int held = 0, quarter = 0, eighth = 0;
            for (var c : List.of(first, next, b.get(i), b.get(i + half))) {
                if (c.halves > 0) held++;
                if (c.quarters * 2 > c.notes.size()) quarter++;
                if (c.eighths * 2 > c.notes.size()) eighth++;
            }
            if (i == 0) {
                if (held != 4 || first.x() > .18 || Math.abs(next.x() - .5) > .09) return;
                continue;
            }
            if (held != 0 || Math.max(quarter, eighth) != 4) return;
            durations[i] = quarter == 4 ? 1 : .5;
            total += durations[i];
        }
        if (total != 1.5) return;
        for (var lane : List.of(a, b)) for (int part = 0; part < 2; part++) {
            var held = lane.get(part * half);
            int stem = 0;
            for (var n : held.notes) if (n.unbeamedDurationBeats() == 2 && n.stemDirection() != 0) {
                if (stem != 0 && n.stemDirection() != stem) return;
                stem = n.stemDirection();
            }
            if (stem == 0) return;
            double onset = 2 * part + .5;
            for (int i = 1; i < half; i++) {
                var reply = lane.get(part * half + i);
                if (Math.abs(reply.x() - onset / 4) > .13) return;
                int opposite = 0;
                for (var n : reply.notes) if (n.stemDirection() == -stem) opposite++;
                if (opposite == 0) return;
                onset += durations[i];
            }
        }
        for (var lane : List.of(a, b)) for (int part = 0; part < 2; part++) {
            double onset = 2 * part;
            lane.get(part * half).place(out, onset, 2);
            onset += .5;
            for (int i = 1; i < half; i++) {
                lane.get(part * half + i).place(out, onset, durations[i]);
                onset += durations[i];
            }
        }
    }

    // Infer beat boundaries from a closed syncopated voice. The second
    // voice must independently span all beats, including both halves and
    // thirds, with repeated chord attacks and corroborating beam depths.
    private static void mixed(List<Attack> moving, List<Attack> clock, Map<ScoreNoteEvent, Placement> out) {
        if (clock.size() < 5 || clock.size() > 8 || moving.size() > 12 || !moving.get(0).aligned(clock.get(0))) return;
        double[] x = new double[5];
        int[] times = new int[clock.size()];
        int tick = 0;
        for (int i = 0; i < clock.size(); i++) {
            var c = clock.get(i);
            if (c.halves != 0 || Math.max(c.eighths, c.quarters) * 2 <= c.notes.size() || tick >= 8) return;
            times[i] = tick;
            if (tick % 2 == 0) x[tick / 2] = c.x();
            else if (c.quarters > c.eighths && i + 1 < clock.size())
                x[(tick + 1) / 2] = (c.x() + clock.get(i + 1).x()) * .5;
            tick += c.eighths > c.quarters ? 1 : 2;
        }
        if (tick != 8 || x[0] > .23 || clock.get(clock.size() - 1).quarters == 0) return;
        x[4] = 1;
        int index = 0, halves = 0, thirds = 0;
        int[] counts = new int[4];
        for (int beat = 0; beat < 4; beat++) {
            double step = x[beat + 1] - x[beat];
            if (step < .14 || step > .33) return;
            int start = index;
            while (index < moving.size() && moving.get(index).x() < x[beat + 1] - .04) index++;
            int count = index - start;
            if (count < 1 || count > 3) return;
            counts[beat] = count;
            if (count == 2) halves++;
            if (count == 3) thirds++;
            for (int j = 0; j < count; j++) {
                var c = moving.get(start + j);
                double phase = (c.x() - x[beat]) / step;
                if (Math.abs(phase - (double) j / count) > .17 || c.halves > 0
                        || (count == 1 ? c.quarters == 0 : c.eighths * 2 < c.notes.size())) return;
            }
        }
        if (index != moving.size() || halves == 0 || thirds == 0) return;
        for (int i = 0; i < clock.size(); i++) {
            var c = clock.get(i);
            c.place(out, times[i] * .5, c.eighths > c.quarters ? .5 : 1);
        }
        index = 0;
        for (int beat = 0; beat < 4; beat++) for (int j = 0; j < counts[beat]; j++)
            moving.get(index++).place(out, beat + (double) j / counts[beat], 1.0 / counts[beat]);
    }

    // A continuous eighth line under a quarter on every beat can lend
    // false beam levels to either quarter line. Require two independently
    // supported lines, and preserve opposing sustained notes.
    private static void counterpoint(List<Attack> fast, List<Attack> slow,
            Map<ScoreNoteEvent, Placement> out, int beats) {
        if (beats < 3) return;
        double first = fast.get(0).x();
        double step = (fast.get(2 * beats - 1).x() - first) / (2 * beats - 1);
        if (first > 1.25 * step || step * beats < .37 || first + step * (2 * beats - 1) < .8) return;
        int stem = 0, upper = 0, lower = 0;
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, Placement>();
        for (int i = 0; i < beats; i++) {
            var off = fast.get(i * 2 + 1);
            var on = fast.get(i * 2);
            var bass = slow.get(i);
            if (off.notes.size() != 1 || on.notes.size() != 2 || !on.aligned(bass)
                    || Math.abs(off.x() - first - (2 * i + 1) * step) > .31 * step
                    || Math.abs(on.x() - first - 2 * i * step) > .31 * step) return;
            var eighth = off.notes.get(0);
            if (i == 0) stem = eighth.stemDirection();
            if (stem == 0 || eighth.stemDirection() != stem || eighth.beamCount() != 1
                    || eighth.augmentationDots() != 0) return;
            var a = on.notes.get(0);
            var b = on.notes.get(1);
            var run = a.stemDirection() == stem ? a : b;
            var held = run == a ? b : a;
            if (run.stemDirection() != stem || held.stemDirection() != -stem
                    || run.beamCount() != 1 || run.augmentationDots() != 0
                    || held.augmentationDots() != 0 || held.beamCount() > 1
                    || held.beamCount() == 0 && held.unbeamedDurationBeats() != 1) return;
            if (held.beamCount() == 0) upper++;
            var pulse = new Placement(i, 1, beats);
            if (NoteOrnament.tremoloBeams(eighth.articulations()) != 0
                    || NoteOrnament.tremoloBeams(run.articulations()) != 0) return;
            if (NoteOrnament.tremoloBeams(held.articulations()) == 0) plan.put(held, pulse);
            plan.put(run, new Placement(i, .5, beats));
            plan.put(eighth, new Placement(i + .5, .5, beats));
            boolean found = false;
            for (var n : bass.notes) {
                if (n.stemDirection() == 0 || n.beamCount() > 1
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0) return;
                if (n.unbeamedDurationBeats() > 1) {
                    // A long head may borrow an adjacent hollow head only
                    // if its own stem direction reattacks on the next beat.
                    if (i + 1 == beats || slow.get(i + 1).notes.stream().noneMatch(next ->
                            next.stemDirection() == n.stemDirection())) continue;
                    if (bass.notes.size() != 2 || n.unbeamedDurationBeats() != 2) return;
                } else if (n.unbeamedDurationBeats() == 1) lower++;
                else if (n.beamCount() != 1) return;
                if (found || n.augmentationDots() != 0) return;
                plan.put(n, pulse);
                found = true;
            }
            if (!found) return;
        }
        if (upper * 2 >= beats && lower >= 2) out.putAll(plan);
    }



    // The second half may divide into quarters beneath the closing chord.
    // The sustained voices in both hands must agree on the midpoint.
    private static void closingHalves(List<ScoreNoteEvent> tail, Map<ScoreNoteEvent, Placement> out) {
        if (tail.size() < 6) return;
        float middle = tail.get(0).positionInMeasure();
        if (middle < .4f || middle > .62f) return;
        var last = tail.get(tail.size() - 1);
        int[] counts = new int[2];
        int[] stems = new int[2];
        boolean divided = false;
        for (var n : tail) {
            if (n.beamCount() != 0 || n.stemDirection() == 0 || n.augmentationDots() != 0) return;
            if (n == last) {
                if (n.unbeamedDurationBeats() != 1 || n.positionInMeasure() < .7f
                        || n.positionInMeasure() - middle < .16f) return;
                break;
            }
            if (n.positionInMeasure() - middle > .045f) return;
            int hand = n.staffIndex();
            if (n.unbeamedDurationBeats() == 1) {
                if (divided || hand != last.staffIndex() || n.stemDirection() != last.stemDirection()) return;
                divided = true;
            } else if (n.unbeamedDurationBeats() == 2) {
                if (stems[hand] != 0 && stems[hand] != n.stemDirection()) return;
                stems[hand] = n.stemDirection();
                counts[hand]++;
            } else return;
        }
        if (!divided || counts[0] < 2 || counts[1] < 2 || stems[last.staffIndex()] != -last.stemDirection()) return;
        for (var n : tail) out.put(n, new Placement(n == last ? 3 : 2, n.unbeamedDurationBeats(), 4));
    }

    // A displaced second can sit beyond the normal chord window. Both
    // hands must agree on the opening duration before widening it.
    private static boolean openingHalves(List<ScoreNoteEvent> row, Map<ScoreNoteEvent, Placement> out, int beats) {
        if (row.get(0).unbeamedDurationBeats() != 2 || row.get(0).positionInMeasure() > .2f) return false;
        int[] counts = new int[2];
        int end = 0;
        boolean displaced = false;
        float start = row.get(0).positionInMeasure();
        for (var n : row) {
            if (n.positionInMeasure() >= .32f) break;
            if (n.positionInMeasure() - start > .1f || n.stemDirection() == 0
                    || n.unbeamedDurationBeats() != 2 || n.beamCount() != 0 || n.augmentationDots() != 0) return false;
            for (int i = 0; i < end; i++) {
                var prev = row.get(i);
                if (n.staffIndex() == prev.staffIndex() && n.stemDirection() == prev.stemDirection()
                        && Math.abs(n.staffStep() - prev.staffStep()) == 1
                        && n.positionInMeasure() - prev.positionInMeasure() > .035f) displaced = true;
            }
            counts[n.staffIndex()]++;
            end++;
        }
        if (!displaced || counts[0] < 2 || counts[1] < 2) return false;
        for (int i = 0; i < end; i++) out.put(row.get(i), new Placement(0, 2, beats));
        if (beats == 4) closingHalves(row.subList(end, row.size()), out);
        return true;
    }
}
