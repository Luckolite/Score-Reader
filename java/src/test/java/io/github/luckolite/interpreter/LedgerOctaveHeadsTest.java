// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerOctaveHeadsTest {
    private static final int W = 320, H = 400, X = 160, Y = 225, B = 295, S = 20;
    private final byte[] g = new byte[W * H];

    public LedgerOctaveHeadsTest() {
        Arrays.fill(g, (byte) 255);
    }

    private void draw(boolean open, boolean shaft, boolean line) {
        if (shaft) for (int y = Y; y < B; y++) g[y*W + X + 11] = 0;
        if (line) for (int x = X-20; x <= X+20; x++) g[(B-10)*W+x] = 0;
        for (int v = -11; v <= 11; v++) for (int u = -13; u <= 13; u++)
            if ((u*u/180. + v*v/121. < 1) && (!open || Math.abs(u+v) > 6))
                g[(B+v)*W+X+u] = 0;
    }

    private int detect(boolean open) {
        return LedgerOctaveHeads.detect(g, W, H, X, Y, S, -3, open);
    }

    @Test public void openCounter() {
        draw(true, true, true);
        assertTrue(Math.abs(detect(true)-B) < 3);
        assertEquals(-1, detect(false));
    }

    @Test public void filledPartner() {
        draw(false, true, true);
        assertTrue(Math.abs(detect(false)-B) < 3);
        assertEquals(-1, detect(true));
    }

    @Test public void rejectDetachedNotation() {
        draw(true, false, true);
        assertEquals(-1, detect(true));
    }

    @Test public void requireLedger() {
        draw(true, true, false);
        assertEquals(-1, detect(true));
    }

    @Test public void insertOnceAndKeepOwners() {
        draw(true, true, true);
        var staff = List.of(new PlayingTechniqueDetector.Staff(70, 150, S, 0, 2),
                new PlayingTechniqueDetector.Staff(185, 265, S, 1, 2));
        var upper = new ScoreNoteEvent(0, .5f, 4, 1, 2, (float)Y/H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withClef(18).withStemDirection(1);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(upper));
        var result = LedgerOctaveHeads.apply(page, g, W, H, staff);
        assertEquals(2, result.clockContextSource().noteCount());
        assertEquals(-3, result.notes().get(1).staffStep());
        assertSame(upper, result.notes().get(0));
        assertSame(result, LedgerOctaveHeads.apply(result, g, W, H, staff));
    }
}
