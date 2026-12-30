// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Bounded decoded-data bridge; shares the app's expressive policy and navigation projection. */
public final class PerformanceBridge {
    private PerformanceBridge() {}

    // Keep the performed document schema independent from playback-only staff routing.
    record PedalSpan(String sourceId, double startBeat, double endBeat, int staffIndex, int staffCount) {}


    private static int count(DataInputStream in, int max) throws IOException {
        int value = in.readInt();
        if (value < 0 || value > max) throw new IOException("Invalid performance count");
        return value;
    }

    private static String text(DataInputStream in) throws IOException {
        int bytes = count(in, 4096);
        byte[] raw = in.readNBytes(bytes);
        if (raw.length != bytes) throw new EOFException();
        String value = new String(raw, StandardCharsets.UTF_8);
        if (!Arrays.equals(raw, value.getBytes(StandardCharsets.UTF_8)) || value.isBlank())
            throw new IOException("Invalid performance identity");
        return value;
    }

    public static void main(String[] args) throws Exception {
        render(args, false, false);
    }

    /** MIDI hairpins may start or finish inside source bars skipped by a jump. */
    public static final class WithSourceClock {
        private WithSourceClock() {}

        public static void main(String[] args) throws Exception {
            render(args, true, false);
        }
    }

    /** Same EXP1 payload. Only a verified mixed roster may request this policy. */
    public static final class WithPiano {
        public static void main(String[] args) throws Exception { render(args, false, true); }
    }

    public static final class WithPianoClock {
        public static void main(String[] args) throws Exception { render(args, true, true); }
    }

    private static int[] roster(List<ScoreExpressivePerformance.Sound> sounds, ScoreMeterMap meter, int measures) {
        int[] counts = new int[measures];
        double[] starts = new double[measures];
        for (int i = 0; i < measures; i++) starts[i] = meter.startBeat(i);
        for (var sound : sounds) {
            int m = java.util.Arrays.binarySearch(starts, sound.startBeat());
            if (m < 0) m = -m - 2;
            if (m >= 0) counts[m] = counts[m] == 0 || counts[m] == sound.staffCount() ? sound.staffCount() : -1;
        }
        return counts;
    }

    private static void render(String[] args, boolean sourceClock, boolean piano) throws Exception {
        Map<String, Object> output;
        try (var in = ExportBridgeFiles.openRequest(
                args, "Usage: PerformanceBridge request.expr output.json", "Performance")) {
            if (in.readInt() != 0x45585031) throw new IOException("Not an EXP1 request");
            double bpm = in.readDouble();
            int measures = count(in, 100000);
            var durations = new ArrayList<Double>();
            for (int i = 0; i < measures; i++) durations.add(in.readDouble());
            var meter = ScoreMeterMap.fromExactPerformedDurations(durations);
            var numeric = new ArrayList<ScoreTempoChange>();
            int n = count(in, 100000);
            for (int i = 0; i < n; i++)
                numeric.add(
                        new ScoreTempoChange(
                                in.readInt(), in.readFloat(), in.readDouble(), in.readDouble()));
            var sounds = new ArrayList<ScoreExpressivePerformance.Sound>();
            n = count(in, 250000);
            for (int i = 0; i < n; i++)
                sounds.add(
                        new ScoreExpressivePerformance.Sound(
                                text(in),
                                in.readDouble(),
                                in.readDouble(),
                                in.readInt(),
                                in.readInt()));
            var bindings = new HashMap<String, Set<String>>();
            n = count(in, 250000);
            for (int i = 0; i < n; i++) {
                String id = text(in);
                int members = count(in, 250000);
                var targets = new HashSet<String>();
                for (int j = 0; j < members; j++)
                    if (!targets.add(text(in))) throw new IOException("Duplicate held sound");
                if (bindings.put(id, targets) != null)
                    throw new IOException("Duplicate expression binding");
            }
            var directions = ScoreSemanticWire.readDirections(in, measures);
            var expressions = ScoreSemanticWire.readExpressions(in, measures, ScoreSemanticWire.TEMPO_MARKING_VERSION);
            if (in.read() != -1) throw new IOException("Trailing performance bytes");
            var realized =
                    ScoreExpressivePerformance.resolve(
                            bpm,
                            meter,
                            measures,
                            numeric,
                            expressions,
                            sounds,
                            bindings,
                            ScoreExpressivePerformance.Policy.preview());
            var plan = ScoreNavigationPlan.create(measures, directions, meter);
            plan.traversal().requirePerformanceQualified();
            var source = new ArrayList<ScoreNavigationNoteProjection.SourceNote>();
            for (int i = 0; i < sounds.size(); i++) {
                var sound = sounds.get(i);
                source.add(
                        new ScoreNavigationNoteProjection.SourceNote(
                                sound.id(), i, sound.startBeat(), sound.endBeat()));
            }
            var notes =
                    ScoreNavigationNoteProjection.project(
                            source,
                            plan,
                            meter,
                            ScoreNavigationNoteProjection.EntryPolicy.REATTACK);
            var performed =
                    ScoreNavigationPerformance.project(
                            realized.timeline(),
                            plan,
                            meter,
                            realized.holdOwnership(),
                            notes.targetMapper());
            notes = MeasureRepeatProjection.append(notes, source, plan, meter, plan.measureRepeats());
            var attacks = new ArrayList<ScoreExpressivePerformance.Attack>();
            var pedal = PedalPerformance.resolve(expressions, meter, measures,
                    piano ? roster(sounds, meter, measures) : null);
            var pedalSpans = PedalPerformance.project(pedal.spans(), plan, meter);
            for (var occurrence : plan.traversal().occurrences()) {
                double start = occurrence.start().absoluteBeat(meter),
                        end = occurrence.end().absoluteBeat(meter);
                for (var attack : realized.attacks())
                    if (attack.beat() >= start && attack.beat() < end)
                        attacks.add(
                                new ScoreExpressivePerformance.Attack(
                                        occurrence.occurrenceId() + "/" + attack.eventId(),
                                        occurrence.performanceStartBeat() + attack.beat() - start,
                                        attack.staffIndex(),
                                        attack.staffCount(),
                                        attack.gain(),
                                        attack.settledGain(),
                                        attack.seconds()));
            }
            output = new LinkedHashMap<>();
            if (sourceClock)
                output.put("sourceClock", Map.of(
                        "openingBpm", realized.timeline().openingBpm(),
                        "segments", realized.timeline().tempoSegments()));
            output.put("policy", realized.policy());
            var diagnostics = new ArrayList<>(realized.diagnostics());
            diagnostics.addAll(pedal.diagnostics());
            output.put("diagnostics", diagnostics);
            output.put("openingBpm", performed.timeline().openingBpm());
            output.put("segments", performed.timeline().tempoSegments());
            output.put("holds", performed.timeline().holds());
            output.put("attacks", attacks);
            output.put("pedalPolicy", PedalPerformance.POLICY);
            output.put("pedalSpans", pedalSpans.stream().map(s -> new PedalSpan(
                    s.sourceId(), s.startBeat(), s.endBeat(), s.staffIndex(), s.staffCount())).toList());
            output.put("pedalControls", PedalPerformance.controls(pedalSpans));
            output.put("notes", notes.notes());
            output.put("navigationOccurrences", plan.traversal().occurrences());
            output.put("performedBeats", performed.performedBeats());
            output.put("durationSeconds", performed.durationSeconds());
        }
        ExportBridgeFiles.writeResult(args[1], output);
    }
}
