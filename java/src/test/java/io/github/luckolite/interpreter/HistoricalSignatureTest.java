package io.github.luckolite.interpreter;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class HistoricalSignatureTest {
    private final byte[] img = new byte[240 * 220];

    private void ink(int left, int right, int top, int bottom) {
        for (int i = top; i <= bottom; i++)
            Arrays.fill(img, (96 + i) * 240 + 120 + left, (96 + i) * 240 + 121 + right, (byte) 0);
    }

    @Test public void onlyShortCrossbarsCountAsNatural() {
        Arrays.fill(img, (byte) 255);
        ink(-5, -5, -14, 14);
        ink(-5, 5, -9, -6);
        ink(-5, 5, 6, 9);
        assertFalse(PrintedCClef.squareNatural(img, 240, 220, 120, 96, 20));
        ink(5, 5, -14, 14);
        assertTrue(PrintedCClef.squareNatural(img, 240, 220, 120, 96, 20));
        ink(-11, 11, -10, -5);
        assertFalse(PrintedCClef.squareNatural(img, 240, 220, 120, 96, 20));
    }

    @Test public void rejectSolidHeadAndBorder() {
        Arrays.fill(img, (byte) 255);
        for (int y = -7; y <= 7; y++) {
            ink(y - 4, y + 4, y, y);
            ink(-y - 4, -y + 4, y, y);
        }
        assertEquals(120, PrintedCClef.cross(img, 240, 96, 120, 120, 20));
        ink(-10, 10, -6, 6);
        assertEquals(-1, PrintedCClef.cross(img, 240, 96, 120, 120, 20));
        assertEquals(-1, PrintedCClef.cross(img, 240, 10, 120, 120, 20));
    }

    @Test public void ownershipRequiresSamePrintedSlot() {
        var key = new PrintedCClef.KeyInk(3, 10, 160, 20, 100, 124, 148);
        assertTrue(key.owns(124, 90));
        assertTrue(key.owns(148, 120));
        assertFalse(key.owns(111, 90));
        assertFalse(key.owns(124, 120));
        assertFalse(key.owns(170, 120));
    }
}
