package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.Arrays;

public class BoxedNaturalTest {
    @Test public void twoFullUprightsAndNoProjection() {
        byte[] ink = new byte[480 * 220];
        Arrays.fill(ink, (byte) 255);
        for (int y = 86; y <= 114; y++) {
            ink[y * 480 + 115] = 0;
            if (Math.abs(y - 100) >= 5 && Math.abs(y - 100) <= 9)
                Arrays.fill(ink, y * 480 + 115, y * 480 + 126, (byte) 0);
        }
        assertFalse(PrintedCClef.boxedNatural(ink, 480, 220, 143, 100, 20));
        for (int y = 86; y <= 114; y++) ink[y * 480 + 125] = 0;
        assertTrue(PrintedCClef.boxedNatural(ink, 480, 220, 143, 100, 20));
        for (int y = 86; y <= 114; y++)
            if (Math.abs(y - 100) >= 5 && Math.abs(y - 100) <= 9)
                Arrays.fill(ink, y * 480 + 109, y * 480 + 132, (byte) 0);
        assertFalse(PrintedCClef.boxedNatural(ink, 480, 220, 143, 100, 20));
    }

    @Test public void rejectSolidCrossAndMargin() {
        byte[] ink = new byte[480 * 220];
        Arrays.fill(ink, (byte) 255);
        for (int y = -10; y <= 10; y++) {
            Arrays.fill(ink, (100 + y) * 480 + 117 + y, (100 + y) * 480 + 124 + y, (byte) 0);
            Arrays.fill(ink, (100 + y) * 480 + 117 - y, (100 + y) * 480 + 124 - y, (byte) 0);
        }
        assertFalse(PrintedCClef.boxedNatural(ink, 480, 220, 143, 100, 20));
        assertFalse(PrintedCClef.boxedNatural(ink, 480, 220, 23, 100, 20));
    }
}
