// Copyright 2027 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Original synthetic clocks. No PDF, audio, or model needed. */
public final class SourceTempoProbe {
    private static final float POS = .374f, OWNER = .46f;
    private static final String[] CASES = {
        "ordinary",
        "edge",
        "outside",
        "raw",
        "conflict",
        "duplicate",
        "ambiguous",
        "other-bar",
        "order",
        "tie",
        "silent",
        "conflicting-bars",
        "retained-chord",
        "include-limit",
        "exclude-limit",
        "same-x"
    };
    private final ScorePageInterpretation score;
    private final ScoreTempoChange tempo;
    private final ScoreMeterMap meter;
    private final Map<Integer, ScoreNoteTiming.WrittenPlacement> retained;
    private final float beats;

    private static ScoreExpressiveEvent caption(
            String id, int bar, float pos, double anchor, boolean raw) {
        float target =
                id.equals("include-limit") ? .031f : id.equals("exclude-limit") ? .55f : OWNER;
        return new ScoreExpressiveEvent(
                id,
                ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                raw ? Optional.empty() : Optional.of(new ScoreAnchor(bar, anchor)),
                Optional.empty(),
                ScoreExpressiveEvent.Scope.UNRESOLVED,
                0,
                1,
                Optional.of("expression-column:" + bar + ":0:1:" + Float.floatToIntBits(target)),
                ScoreExpressiveEvent.Strength.UNSPECIFIED,
                "",
                List.of(
                        new ScoreExpressiveEvent.Evidence(
                                "printed-expression-word", 0, .2f + pos * .6f, 0, 1, "Flowing")));
    }

    private static ScoreNoteEvent note(int bar, int step, float rest, boolean tied) {
        return new ScoreNoteEvent(bar, OWNER, step, 0, 1, .4f, tied, 0, 0, 0, 1f)
                .withLeadingRest(rest);
    }

    private static ScoreNoteTiming.WrittenPlacement placement(double at) {
        return new ScoreNoteTiming.WrittenPlacement(at, 1, -1, -1, false, 0);
    }

    private SourceTempoProbe(String name) {
        boolean edge = name.equals("edge") || name.equals("outside");
        float pos = edge ? .072916664f : POS;
        double anchor = edge ? .25 : 1.5;
        if (name.equals("outside")) anchor = Math.nextUp(anchor);
        beats = edge ? 3 : 4;
        meter = new ScoreMeterMap(beats, List.of());
        boolean chord = name.equals("conflict") || name.equals("retained-chord");
        boolean tie = name.equals("tie");
        int bar = tie ? 1 : 0;
        tempo = new ScoreTempoChange(bar, pos, 96, .5);
        var notes = new ArrayList<ScoreNoteEvent>();
        if (name.endsWith("-limit")) {
            float x = name.equals("include-limit") ? .049f : .568f;
            notes.add(
                    new ScoreNoteEvent(bar, x, 0, 0, 1, .4f, false, 0, 0, 0, 1f)
                            .withLeadingRest((float) anchor));
        } else notes.add(note(bar, 0, (float) anchor, tie));
        if (chord) notes.add(note(bar, 2, (float) anchor, false));
        else notes.add(note(1 - bar, 0, (float) anchor, false));
        retained =
                name.equals("ordinary")
                        ? Map.of()
                        : Map.of(0, placement(2), 1, placement(name.equals("conflict") ? 2.25 : 2));
        var events = new ArrayList<ScoreExpressiveEvent>();
        if (!name.equals("silent"))
            events.add(
                    caption(
                            name,
                            name.equals("other-bar") ? 1 : bar,
                            pos,
                            anchor,
                            name.equals("raw")));
        if (name.equals("ambiguous")) events.add(caption("b", bar, pos, anchor, false));
        if (name.equals("conflicting-bars")) events.add(caption("c", 1, pos, anchor, true));
        var changes = new ArrayList<ScoreTempoChange>();
        if (name.equals("order")) {
            changes.add(new ScoreTempoChange(1, 0, 122));
            changes.add(new ScoreTempoChange(0, 1, 100));
        }
        changes.add(tempo);
        if (name.equals("duplicate")) changes.add(new ScoreTempoChange(bar, pos, 97));
        if (name.equals("same-x")) {
            changes.add(new ScoreTempoChange(1, pos, 101));
            events.add(caption("second", 1, pos, anchor, false));
        }
        score =
                new ScorePageInterpretation(
                        List.of(
                                new MeasureRegion(.2f, .8f, .2f, .5f),
                                new MeasureRegion(.2f, .8f, .55f, .8f)),
                        notes,
                        1,
                        List.of(),
                        changes,
                        List.of(),
                        List.of(new ScoreRestEvent(bar, .08f, .3f, .02f, 0, 1, .25)),
                        List.of(),
                        List.of(),
                        List.of(),
                        events);
    }

    private String projection() {
        var out = new StringBuilder();
        out.append(SourceTempoClock.onset(score, tempo, retained, beats).orElse(-1));
        for (var t : SourceTempoClock.rhythmicChanges(score, retained, meter)) {
            out.append(" ")
                    .append(t.measureIndex())
                    .append(":")
                    .append(Float.floatToIntBits(t.positionInMeasure()))
                    .append(":")
                    .append(t.bpm())
                    .append(":")
                    .append(t.beatUnit());
        }
        return out.toString();
    }

    public static void verify() {
        for (var name : CASES) {
            var data = new SourceTempoProbe(name);
            double expected =
                    switch (name) {
                        case "outside",
                                        "exclude-limit",
                                        "conflict",
                                        "duplicate",
                                        "ambiguous",
                                        "other-bar",
                                        "silent" ->
                                -1;
                        case "ordinary" -> 1.5;
                        default -> 2;
                    };
            double onset =
                    SourceTempoClock.onset(data.score, data.tempo, data.retained, data.beats)
                            .orElse(-1);
            if (expected != onset) throw new AssertionError(name + " " + expected + " != " + onset);
            var out = SourceTempoClock.rhythmicChanges(data.score, data.retained, data.meter);
            if (out.size() != data.score.tempoChanges().size()
                    || out.get(0).measureIndex() != data.tempo.measureIndex())
                throw new AssertionError(name + " order");
        }
        var invalid = new SourceTempoProbe("ordinary");
        try {
            SourceTempoClock.onset(
                    invalid.score, invalid.tempo, Map.of(0, placement(-1)), invalid.beats);
            throw new AssertionError("Unverified retained placement");
        } catch (IllegalArgumentException expected) {
        }
    }

    public static void main(String[] args) {
        for (var name : CASES)
            System.out.println(name + " " + new SourceTempoProbe(name).projection());
        verify();
    }
}
