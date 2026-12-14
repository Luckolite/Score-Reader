// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class BassLedgerFingeringTest {
    private static final int W = 200, H = 250;
    private final byte[] gray = new byte[W * H];

    private void draw(boolean upper, boolean faded, int lean) {
        Arrays.fill(gray, (byte) 245);
        for (int y : new int[]{150, 170}) {
            if (!upper && y == 150) continue;
            for (int dy = -1; dy <= 1; dy++)
                Arrays.fill(gray, (y + dy) * W + 82, (y + dy) * W + 119, (byte) 25);
        }
        for (int y = -9; y <= 9; y++)
            for (int x = -13; x <= 13; x++) {
                if (x*x/169. + y*y/81. > 1) continue;
                if ((faded || Math.abs(y) < 7) && Math.abs(x - lean * y * .35) < 4) continue;
                gray[(180 + y) * W + 100 + x] = 20;
            }
    }

    private int retained(int stem) {
        var n = new ScoreNoteEvent(0, .5f, -5, 1, 2, 180f / H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 4, 1, 0, 0, ScoreNoteEvent.CLEF_BASS,
                false, 0, false, 0, 0, 1, 0).withStemDirection(stem);
        return FingeringAnnotationFilter.apply(
                List.of(new PlayingTechniqueDetector.Word("11", .35f, .56f, .65f, .80f)),
                List.of(new PlayingTechniqueDetector.Staff(50, 130, 20, 1, 2)),
                List.of(new MeasureRegion(0, 1, 0, 1)), List.of(n), gray, W, H).size();
    }

    @Test public void ledgerWholeSurvivesDigitReading() {
        draw(true, false, 1);
        assertEquals(1, retained(0));
    }

    @Test public void incompleteLowerRimStillHasOpposedWalls() {
        draw(true, true, 1);
        assertEquals(1, retained(0));
    }

    @Test public void oneLineCannotProveAnOcrDigitIsMusic() {
        draw(false, true, 1);
        assertEquals(0, retained(0));
    }

    @Test public void parallelStrokesDoNotProveAWholeHead() {
        draw(true, true, 0);
        assertEquals(0, retained(0));
    }

    @Test public void stemmedHeadCannotBorrowThisException() {
        draw(true, true, 1);
        assertEquals(0, retained(1));
    }
}
