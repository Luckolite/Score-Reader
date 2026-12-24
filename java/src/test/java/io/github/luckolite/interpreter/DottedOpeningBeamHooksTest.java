// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DottedOpeningBeamHooksTest {
    private static final int WIDTH = 320;
    private static final int HEIGHT = 256;

    @Test
    public void retainsTerminalHookAndCompletesOnlyAnUnclaimedColumn() {
        for (boolean complete : new boolean[] {false, true}) {
            var score = score(complete, false);
            var raw = source(true, true);
            var result = DottedOpeningBeamHooks.apply(score, raw, raw, WIDTH, HEIGHT);
            var group = result.beamSource().groups().get(0);
            assertEquals(List.of(1, 3), group.bridges());
            assertEquals(
                    List.of(new ScoreBeamSource.Hook(2, 3, ScoreBeamSource.Direction.BACKWARD)),
                    group.hooks());
            assertEquals(score.notes(), result.notes());
            assertSame(result, DottedOpeningBeamHooks.apply(result, raw, raw, WIDTH, HEIGHT));
        }
    }

    @Test
    public void requiresIndependentHookAndClosedLowerRails() {
        var score = score(false, false);
        var complete = source(true, true);
        for (var erased : new byte[][] {source(false, true), source(true, false)})
            assertSame(score, DottedOpeningBeamHooks.apply(score, complete, erased, WIDTH, HEIGHT));
    }

    @Test
    public void leavesAnotherGroupOrDetachedFlagInControlOfItsOwnNote() {
        var score = score(false, true);
        var raw = source(true, true);
        assertSame(score, DottedOpeningBeamHooks.apply(score, raw, raw, WIDTH, HEIGHT));
    }

    private static ScorePageInterpretation score(boolean complete, boolean detached) {
        var notes = List.of(note(55, 1, 0), note(95, 2, 1), note(135, 3, 0));
        var first = column(0);
        var second = column(1);
        var third = column(2);
        var group =
                new ScoreBeamSource.Group(
                        "synthetic",
                        complete ? List.of(first, second, third) : List.of(first, second),
                        complete ? List.of(1, 3) : List.of(1),
                        List.of());
        var beams =
                ScoreBeamSource.capture(
                        0, notes.size(), List.of(group), detached ? List.of(third) : List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .15f, .6625f)), notes)
                .withBeamSource(beams);
    }

    private static ScoreNoteEvent note(int x, int beams, int dots) {
        return new ScoreNoteEvent(
                        0,
                        x / (float) WIDTH,
                        2,
                        0,
                        1,
                        112f / HEIGHT,
                        false,
                        dots,
                        beams,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                        0)
                .withStemDirection(1);
    }

    private static ScoreBeamSource.Column column(int index) {
        return new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, index)));
    }

    private static byte[] source(boolean hook, boolean joined) {
        byte[] raw = new byte[WIDTH * HEIGHT];
        Arrays.fill(raw, (byte) 255);
        for (int x : new int[] {55, 95, 135}) {
            fill(raw, x - 5, x + 9, 110, 114);
            fill(raw, x + 8, x + 10, 56, 112);
        }
        fill(raw, 63, 145, 56, 64);
        fill(raw, 103, 145, 68, 76);
        if (hook) fill(raw, 133, 145, 81, 89);
        if (!joined)
            for (int y = 55; y <= 77; y++)
                Arrays.fill(raw, y * WIDTH + 118, y * WIDTH + 125, (byte) 255);
        return raw;
    }

    private static void fill(byte[] raw, int left, int right, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(raw, y * WIDTH + left, y * WIDTH + right + 1, (byte) 0);
    }

    @Test
    public void restoresThirdBridgeOnlyWithClosedBarAndBothImages() {
        var notes = List.of(down(50, 4, 1, 1), down(98, 5, 2, 0), down(130, 6, 2, 0),
                down(185, 4, 0, 0), down(240, 5, 0, 0), down(290, 6, 0, 0));
        var group = new ScoreBeamSource.Group("bridges", List.of(column(0), column(1), column(2)),
                List.of(1, 3), List.of());
        var beams = ScoreBeamSource.capture(0, notes.size(), List.of(group), List.of());
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withBeamSource(beams);
        byte[] raw = new byte[WIDTH * HEIGHT];
        Arrays.fill(raw, (byte) 255);
        fill(raw, 88, 90, 88, 155);
        fill(raw, 120, 122, 80, 155);
        fill(raw, 89, 121, 146, 155);
        fill(raw, 89, 121, 131, 140);
        byte[] two = raw.clone();
        fill(raw, 89, 121, 116, 125);
        var result = DottedOpeningBeamHooks.apply(score, raw, raw, WIDTH, HEIGHT);
        assertEquals(List.of(1, 7), result.beamSource().groups().get(0).bridges());
        assertEquals(3, result.notes().get(1).beamCount());
        assertEquals(3, result.notes().get(2).beamCount());
        assertSame(score, DottedOpeningBeamHooks.apply(score, raw, two, WIDTH, HEIGHT));
        var altered = new java.util.ArrayList<>(notes);
        altered.set(1, notes.get(1).withStemDirection(0));
        var uncertain = new ScorePageInterpretation(score.measures(), altered).withBeamSource(beams);
        var restored = DottedOpeningBeamHooks.apply(uncertain, raw, raw, WIDTH, HEIGHT);
        assertEquals(3, restored.notes().get(1).beamCount());
        assertEquals(-1, restored.notes().get(1).stemDirection());
        assertSame(uncertain, DottedOpeningBeamHooks.apply(uncertain, raw, two, WIDTH, HEIGHT));
        altered.set(2, notes.get(2).withStemDirection(1));
        var opposed = new ScorePageInterpretation(score.measures(), altered).withBeamSource(beams);
        assertSame(opposed, DottedOpeningBeamHooks.apply(opposed, raw, raw, WIDTH, HEIGHT));
        var shorter = score.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        assertSame(shorter, DottedOpeningBeamHooks.apply(shorter, raw, raw, WIDTH, HEIGHT));
    }

    private static ScoreNoteEvent down(int x, int step, int beams, int dots) {
        return new ScoreNoteEvent(0, x / (float) WIDTH, step, 0, 1, (128f - step * 8) / HEIGHT, false,
                dots, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(-1);
    }

}
