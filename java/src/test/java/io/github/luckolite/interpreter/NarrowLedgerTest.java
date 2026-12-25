package io.github.luckolite.interpreter;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class NarrowLedgerTest {
    private final byte[] ink = new byte[150 * 150];

    private void stroke(int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++)
            Arrays.fill(ink, j * 150 + x, j * 150 + x + w, (byte) 0);
    }

    @Test public void railAloneIsInsufficient() {
        Arrays.fill(ink, (byte) 255);
        stroke(45, 57, 29, 10);
        assertEquals(0, OmrScoreInterpreter.narrowLedgerStep(ink, 150, 150, 60, 80, 20));
        stroke(56, 50, 8, 14);
        assertEquals(10, OmrScoreInterpreter.narrowLedgerStep(ink, 150, 150, 60, 80, 20));
        stroke(20, 57, 85, 10);
        assertEquals(0, OmrScoreInterpreter.narrowLedgerStep(ink, 150, 150, 60, 80, 20));
    }

    @Test public void raisedHeadAndBorder() {
        Arrays.fill(ink, (byte) 255);
        stroke(48, 65, 24, 9);
        stroke(54, 49, 12, 13);
        assertEquals(11, OmrScoreInterpreter.narrowLedgerStep(ink, 150, 150, 60, 80, 20));
        assertEquals(0, OmrScoreInterpreter.narrowLedgerStep(ink, 150, 150, 60, 20, 20));
    }
}
