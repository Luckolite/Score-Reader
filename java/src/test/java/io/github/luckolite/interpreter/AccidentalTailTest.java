// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class AccidentalTailTest {
    private final byte[] ink = new byte[100 * 100];

    public AccidentalTailTest() {
        Arrays.fill(ink,(byte)255);
        block(40, 41, 29, 58);
    }

    private void block(int left, int right, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(ink, y*100 + left, y*100 + right + 1, (byte)0);
    }

    private int sign() {
        return EnsembleAccidentalShapes.upright(ink,100,100,60,50,12);
    }

    @Test public void bowlLeavesWhiteUnderneath() {
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY,sign());
        block(41,47,45,49);
        block(45,47,49,53);
        block(41,45,53,56);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FLAT,sign());
    }

    @Test public void lowerUprightAndBothBarsRequired() {
        block(46,47,42,70);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY,sign());
        block(40,47,42,46);
        block(40,47,54,58);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL,sign());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                EnsembleAccidentalShapes.upright(ink,100,100,60,12,12));
    }
}
