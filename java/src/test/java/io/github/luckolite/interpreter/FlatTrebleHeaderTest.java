package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.Arrays;

public class FlatTrebleHeaderTest {
    @Test public void requireCompleteOpening() {
        byte[] image = new byte[480 * 180];
        Arrays.fill(image, (byte) 255);
        for (int y = 40; y <= 120; y++) image[y * 480 + 30] = 0;
        for (int y = 40; y <= 120; y += 20) Arrays.fill(image, y * 480 + 30, y * 480 + 400, (byte) 0);
        assertNull(FlatTrebleHeader.read(image, 480, 180, 120, 20));
        assertNull(FlatTrebleHeader.read(image, 480, 180, 80, 20));
        assertNull(FlatTrebleHeader.read(image, 480, 180, Float.NaN, 20));
        assertNull(FlatTrebleHeader.read(image, 361, 180, 120, 20));
    }

    @Test public void requireStackedFractionToOwnUpperDigit() {
        var normal = new FlatTrebleHeader.Header(30, 120, 20, 2, false);
        var fraction = new FlatTrebleHeader.Header(30, 120, 20, 3, true);
        assertTrue(normal.owns(68, 78));
        assertFalse(normal.owns(202, 53));
        assertTrue(fraction.owns(202, 53));
        assertFalse(fraction.owns(202, 99));
        assertFalse(fraction.owns(247, 53));
        assertFalse(normal.owns(141, 78));
    }
}
