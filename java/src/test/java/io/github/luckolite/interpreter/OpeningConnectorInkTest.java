package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.Arrays;

public class OpeningConnectorInkTest {
    @Test public void requireSeparateParallelRule() {
        byte[] ink = new byte[480 * 220];
        Arrays.fill(ink, (byte) 255);
        for (int y = 48; y <= 185; y++) Arrays.fill(ink, y * 480 + 24, y * 480 + 35, (byte) 0);
        assertFalse(OpeningConnectorInk.covers(ink, 480, 220, 24, 130, 20, 31));
        for (int y = 48; y <= 185; y++) ink[y * 480 + 47] = 0;
        assertTrue(OpeningConnectorInk.covers(ink, 480, 220, 24, 130, 20, 31));
        assertFalse(OpeningConnectorInk.covers(ink, 480, 220, 24, 130, 20, 58));
        assertFalse(OpeningConnectorInk.covers(ink, 480, 180, 24, 130, 20, 31));
    }

    @Test public void aStrokeExtendingIntoAnotherSpaceIsProtected() {
        byte[] ink = new byte[480 * 220];
        Arrays.fill(ink, (byte) 255);
        assertFalse(OpeningConnectorInk.fleck(ink, 480, 220, 100, 120, 20));
        for (int y = 116; y < 125; y++) ink[y * 480 + 70] = 0;
        assertTrue(OpeningConnectorInk.fleck(ink, 480, 220, 100, 120, 20));
        for (int y = 95; y < 120; y++) ink[y * 480 + 70] = 0;
        assertFalse(OpeningConnectorInk.fleck(ink, 480, 220, 100, 120, 20));
    }
}
