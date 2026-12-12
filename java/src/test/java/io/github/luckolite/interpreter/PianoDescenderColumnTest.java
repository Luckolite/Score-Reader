// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

/** Original padded OCR bounds for a piano descender and refusal controls. */
public final class PianoDescenderColumnTest {
    private static final int WIDTH = 128, HEIGHT = 96;
    private static final float PRIOR = 38f / WIDTH;
    private static final float EXPECTED_COLUMN = 50f / WIDTH;
    private final byte[] gray = new byte[WIDTH * HEIGHT];
    private final PlayingTechniqueDetector.Staff staff = new PlayingTechniqueDetector.Staff(20, 46, 12, 0, 1);
    private final List<MeasureRegion> bars = List.of(new MeasureRegion(.125f, .875f, .1f, .8f));
    private final List<ScoreNoteEvent> notes = List.of(new ScoreNoteEvent(0,
            (EXPECTED_COLUMN - .125f) / .75f, 4, 0, 1, .34f, false, 0, 0, 2, 1, 1, 0));

    public PianoDescenderColumnTest() {
        Arrays.fill(gray, (byte) 255);
        fill(43, 52, 15, 4);
        fill(43, 56, 3, 7);
        fill(54, 56, 3, 5);
        fill(43, 60, 13, 3);
        fill(43, 63, 3, 6);
    }

    @Test
    public void aSingleClippedPianoDescenderRowStillOwnsTheCoveredAttack() {
        assertEquals(EXPECTED_COLUMN, owner("p", 68), 0);
    }

    @Test
    public void continuousDarkInkBeyondTheOneRowAllowanceIsStillRejected() {
        fill(43, 69, 3, 2);
        assertEquals(PRIOR, owner("p", 68), 0);
    }

    @Test
    public void theForteCropHasItsOrdinaryBoundaryPolicy() {
        assertEquals(PRIOR, owner("f", 68), 0);
        assertEquals(EXPECTED_COLUMN, owner("f", 69), 0);
    }

    private float owner(String token, int bottom) {
        var word = new PlayingTechniqueDetector.Word(token, PRIOR, 50f / HEIGHT,
                60f / WIDTH, bottom / (float) HEIGHT);
        return PrintedDynamicInkColumn.anchor(word, staff, bars, notes, gray, WIDTH, HEIGHT, PRIOR, 0);
    }

    private void fill(int x, int y, int w, int h) {
        for (int row = y; row < y + h; row++) Arrays.fill(gray, row * WIDTH + x, row * WIDTH + x + w, (byte) 0);
    }
}
