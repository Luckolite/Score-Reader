package io.github.luckolite.interpreter;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class DoubleRailTest {
    private final byte[] ink = new byte[150 * 150];

    private void stroke(int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++)
            Arrays.fill(ink, j * 150 + x, j * 150 + x + w, (byte) 0);
    }

    @Test public void shaftAndTwoSeparatedStripesAreRequired() {
        Arrays.fill(ink, (byte) 255);
        stroke(73, 44, 14, 13);
        stroke(54, 84, 31, 8);
        stroke(54, 101, 31, 8);
        assertFalse(OmrScoreInterpreter.doubleRailEnd(ink, 150, 150, 80, 50, 20, 54));
        stroke(82, 51, 3, 54);
        assertTrue(OmrScoreInterpreter.doubleRailEnd(ink, 150, 150, 80, 50, 20, 54));
        stroke(54, 92, 31, 9);
        assertFalse(OmrScoreInterpreter.doubleRailEnd(ink, 150, 150, 80, 50, 20, 54));
    }

    @Test public void singleBeamAndBorderRejected() {
        Arrays.fill(ink, (byte) 255);
        stroke(73, 44, 14, 13);
        stroke(82, 51, 3, 54);
        stroke(54, 101, 31, 8);
        assertFalse(OmrScoreInterpreter.doubleRailEnd(ink, 150, 150, 80, 50, 20, 54));
        assertFalse(OmrScoreInterpreter.doubleRailEnd(ink, 150, 150, 70, 140, 20, 44));
    }
}
