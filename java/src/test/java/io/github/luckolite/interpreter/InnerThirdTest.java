// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class InnerThirdTest {
    private static final int W = 840, H = 400;
    private final byte[] gray = new byte[W * H];

    public InnerThirdTest() {
        Arrays.fill(gray, (byte) 255);
        for (int x : new int[]{180, 300, 390})
            for (int y = 105; y <= 119; y++) Arrays.fill(gray, W * y + x - 9, W * y + x + 10, (byte) 0);
    }

    private ScorePageInterpretation page(boolean mixedTie, int lastStep) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{180, 300, 390}) {
            for (int step : new int[]{2, 6, -1, x == 390 ? lastStep : 4}) {
                if (x == 300 && step == 4) continue;
                notes.add(new ScoreNoteEvent(0, x/(float)W, step, 0, 2, (144 - 8 * step)/(float)H,
                        x == 300 && !(mixedTie && step == 6), 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                        .withStemDirection(1).withClef(30));
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
    }

    private ScorePageInterpretation read(ScorePageInterpretation s) {
        return PairedChordHeads.apply(s, gray, W, H, List.of(
                new PlayingTechniqueDetector.Staff(80, 144, 16, 0, 2),
                new PlayingTechniqueDetector.Staff(260, 324, 16, 1, 2)));
    }

    @Test public void restoredHeadKeepsTheCommonTie() {
        var result = read(page(false, 4));
        assertEquals(12, result.notes().size());
        var head = result.notes().get(5);
        assertEquals(4, head.staffStep());
        assertEquals(300f/W, head.positionInMeasure(), .0001f);
        assertTrue(head.tiedFromPrevious());
        assertSame(result, read(result));
    }

    @Test public void emptySpaceStaysEmpty() {
        for (int y = 105; y <= 119; y++) Arrays.fill(gray, W * y + 290, W * y + 311, (byte) 255);
        var input = page(false, 4);
        assertSame(input, read(input));
    }

    @Test public void mixedTiesAreAmbiguous() {
        var input = page(true, 4);
        assertSame(input, read(input));
    }

    @Test public void differentNextChordDoesNotSupportRecovery() {
        var input = page(false, 5);
        assertSame(input, read(input));
    }
}
