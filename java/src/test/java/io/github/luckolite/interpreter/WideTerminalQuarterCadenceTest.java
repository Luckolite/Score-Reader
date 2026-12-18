// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class WideTerminalQuarterCadenceTest {
    private static final int WIDTH = 660;
    private static final int HEIGHT = 350;
    private static final int LEFT = 420;
    private static final int RIGHT = 582;
    private static final int HEAD = 480;
    private static final int SHAFT = 469;
    private static final MeasureRegion BEFORE = region(48, 402, 73, 204);
    private static final MeasureRegion END = region(LEFT, RIGHT, 73, 204);
    private static final MeasureRegion NEXT = region(55, 505, 226, 342);

    @Test
    public void sharedQuarterShaftBetweenIndependentRulesClosesTheShortBar() {
        assertEquals(1, capacity(paper(), NEXT, 4));
    }

    @Test
    public void needsTheOpeningRuleAndBothClosingStrokes() {
        var withoutOpening = paper();
        paint(withoutOpening, 408, 414, 104, 168, 255);
        assertEquals(0, capacity(withoutOpening, NEXT, 4));

        var withoutSecondStroke = paper();
        paint(withoutSecondStroke, 583, 587, 104, 168, 255);
        assertEquals(0, capacity(withoutSecondStroke, NEXT, 4));
    }

    @Test
    public void interruptedShaftOrAttachedFlagLeavesMeterInPlace() {
        var severed = paper();
        paint(severed, SHAFT, SHAFT + 1, 121, 132, 255);
        assertEquals(0, capacity(severed, NEXT, 4));

        var flagged = paper();
        paint(flagged, SHAFT, SHAFT + 13, 189, 194, 0);
        assertEquals(0, capacity(flagged, NEXT, 4));
    }

    @Test
    public void needsTheMeterReturnAndSystemEnd() {
        assertEquals(0, capacity(paper(), NEXT, 2));
        assertEquals(0, capacity(paper(), region(600, 650, 73, 204), 4));
    }

    private static int capacity(byte[] paper, MeasureRegion next, int nextMeter) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 12; i++) {
            notes.add(note(0, .07f + i * .07f, 8, 104, 0, 2));
            notes.add(note(0, .07f + i * .07f, 1, 160, 0, 2));
        }
        float position = (HEAD - LEFT) / (float) (RIGHT - LEFT);
        notes.add(note(1, position, 8, 104, 1, 0));
        notes.add(note(1, position, 1, 160, 1, 0));
        var score = new ScorePageInterpretation(
                List.of(BEFORE, END, next), notes, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 3, 4), new ScoreMeterChange(2, nextMeter, 4)));
        return PrintedCadenceDurations.capture(score, new byte[paper.length], paper, WIDTH, HEIGHT)
                .measures().get(1).cadenceQuarterBeats();
    }

    private static MeasureRegion region(int left, int right, int top, int bottom) {
        return new MeasureRegion(left / (float) WIDTH, right / (float) WIDTH,
                top / (float) HEIGHT, bottom / (float) HEIGHT);
    }

    private static ScoreNoteEvent note(int region, float position, int step, int y,
            float quarterBeats, int beams) {
        return new ScoreNoteEvent(region, position, step, 0, 1, y / (float) HEIGHT,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, quarterBeats, 1,
                0, 0, ScoreNoteEvent.CLEF_TREBLE, false, 0, false, 0, 0, 1, -1);
    }

    private static byte[] paper() {
        var gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int y = 104; y <= 168; y += 16) paint(gray, 45, 587, y, y + 1, 0);
        paint(gray, 410, 412, 104, 168, 0);
        paint(gray, 576, 579, 104, 168, 0);
        paint(gray, 583, 587, 104, 168, 0);
        paint(gray, SHAFT, SHAFT + 1, 104, 204, 0);
        paint(gray, SHAFT, HEAD + 6, 100, 108, 0);
        paint(gray, SHAFT, HEAD + 6, 156, 164, 0);
        return gray;
    }

    private static void paint(byte[] gray, int left, int right, int top, int bottom, int value) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(gray, y * WIDTH + left, y * WIDTH + right + 1, (byte) value);
    }
}
