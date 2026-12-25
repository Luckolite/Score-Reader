package io.github.luckolite.interpreter;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class LongNaturalTest {
    private final byte[] gray = new byte[200 * 150];

    private void stroke(int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++)
            Arrays.fill(gray, j * 200 + x, j * 200 + x + w, (byte) 0);
    }

    @Test public void twoSeparatedBarsAndOppositeTails() {
        Arrays.fill(gray, (byte) 255);
        stroke(73, 44, 3, 26);
        stroke(81, 61, 3, 45);
        stroke(72, 60, 12, 5);
        assertFalse(ScriptNatural.longNatural(gray, 200, 150, 100, 70, 16));
        stroke(72, 80, 12, 5);
        assertTrue(ScriptNatural.longNatural(gray, 200, 150, 100, 70, 16));
        stroke(71, 65, 14, 16);
        assertFalse(ScriptNatural.longNatural(gray, 200, 150, 100, 70, 16));
    }

    @Test public void flatHasNoLowerShaft() {
        Arrays.fill(gray, (byte) 255);
        stroke(72, 44, 3, 40);
        stroke(81, 61, 3, 20);
        stroke(72, 60, 12, 5);
        stroke(72, 80, 12, 5);
        assertFalse(ScriptNatural.longNatural(gray, 200, 150, 100, 70, 16));
        assertFalse(ScriptNatural.longNatural(gray, 200, 150, 10, 70, 16));
    }
}
