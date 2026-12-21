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
        if (beats < 2 || beats > 6 || row.size() < beats * 4 || row.size() > 72) return;
        for (var n : row) if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                || n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                || NoteOrnament.tremoloBeams(n.articulations()) != 0 || ScoreNoteTiming.grace(n)
                || out.containsKey(n)) return;
        var sorted = new ArrayList<>(row);
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var a = new ArrayList<Attack>();
        var b = new ArrayList<Attack>();
        for (var n : sorted) {
            var lane = n.staffIndex() == 0 ? a : b;
            if (lane.isEmpty() || n.positionInMeasure() - lane.get(lane.size() - 1).left > .038)
                lane.add(new Attack(n.positionInMeasure()));
            lane.get(lane.size() - 1).add(n);
        }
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
}
