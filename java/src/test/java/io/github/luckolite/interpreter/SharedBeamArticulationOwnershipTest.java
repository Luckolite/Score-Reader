package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public class SharedBeamArticulationOwnershipTest {
    private static final int WIDTH = 180;
    private static final int HEIGHT = 130;
    private static final int X = 90;
    private static final int SHAFT_TIP = 50;
    private static final float GAP = 16;

    @Test
    public void keepsIndependentAccentAndTenutoBeyondAStaffRule() {
        byte[] ink = engraving(true, true);
        assertEquals(NoteArticulation.ACCENT | NoteArticulation.TENUTO,
                marks(ink, ink.clone()));
    }

    @Test
    public void ruleAndSinglePlaneChevronAreInsufficient() {
        byte[] noAccent = engraving(false, true);
        assertEquals(NoteArticulation.TENUTO, marks(engraving(true, true), noAccent));
        assertEquals(0, marks(engraving(false, false), engraving(false, false)));
    }

    private static int marks(byte[] prepared, byte[] original) {
        return NoteArticulationDetector.detachedMarksBeyondShaft(
                prepared, original, WIDTH, HEIGHT, X, GAP, SHAFT_TIP, 1);
    }

    private static byte[] engraving(boolean accent, boolean tenuto) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int row : new int[] {64, 80, 96})
            Arrays.fill(ink, row * WIDTH + 10, row * WIDTH + WIDTH - 10, (byte) 0);
        if (tenuto)
            for (int row = 71; row <= 72; row++)
                Arrays.fill(ink, row * WIDTH + X - 10, row * WIDTH + X + 11, (byte) 0);
        if (accent) {
            for (int offset = 0; offset <= 20; offset++) {
                int column = X - 10 + offset;
                int closing = Math.min(6, Math.round(offset * .42f));
                int top = 80 + closing, bottom = 92 - closing;
                for (int dy = 0; dy <= 1; dy++) {
                    ink[(top + dy) * WIDTH + column] = 0;
                    ink[(bottom + dy) * WIDTH + column] = 0;
                }
            }
        }
        return ink;
    }
}
