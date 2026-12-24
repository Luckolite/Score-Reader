// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ThickLineDyadTest {
    private static final int W = 840, H = 400;
    private final byte[] gray = new byte[W * H];

    public ThickLineDyadTest() {
        Arrays.fill(gray, (byte) 255);
        for (int x : new int[]{120, 270, 420}) for (int v = 113; v <= 127; v++)
            Arrays.fill(gray, W * v + x - 9, W * v + x + 10, (byte) 0);
    }

    private ScoreNoteEvent note(int x, int step) {
        int y = step == 2 ? 124 : 144 - 8 * step;
        return new ScoreNoteEvent(0, x/(float)W, step, 0, 2, y/(float)H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1).withClef(30);
    }

    private ScorePageInterpretation page(int repeat) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(
                note(120, 6), note(120, 2), note(270, 6), note(270, 3), note(420, 6), note(420, repeat),
                note(570, 4), note(570, 1)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation s) {
        return PairedChordHeads.apply(s, gray, W, H, List.of(
                new PlayingTechniqueDetector.Staff(80, 144, 16, 0, 2),
                new PlayingTechniqueDetector.Staff(260, 324, 16, 1, 2)));
    }

    @Test public void repeatedDyadsConfirmFilledSpace() {
        var result = read(page(3));
        assertEquals(8, result.notes().size());
        assertEquals(3, result.notes().get(1).staffStep());
        assertSame(result, read(result));
    }

    @Test public void lowerInkConfirmsOriginalReading() {
        for (int v = 128; v <= 135; v++) Arrays.fill(gray, W*v + 110, W*v + 131, (byte) 0);
        var input = page(3);
        assertSame(input, read(input));
    }

    @Test public void twoIndependentRepetitionsRequired() {
        var input = page(4);
        assertSame(input, read(input));
    }

    @Test public void shapeMustAgreeInBothReferences() {
        for (int v = 113; v <= 127; v++) Arrays.fill(gray, W*v + 410, W*v + 431, (byte) 255);
        var input = page(3);
        assertSame(input, read(input));
    }
}
