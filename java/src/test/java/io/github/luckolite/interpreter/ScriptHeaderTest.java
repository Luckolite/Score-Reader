package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScriptHeaderTest {
    private final byte[] ink = new byte[1440 * 200];

    private void block(int x, int y, int xmax, int ymax) {
        for (int row = y; row <= ymax; row++)
            Arrays.fill(ink, row * 1440 + x, row * 1440 + xmax + 1, (byte) 0);
    }

    private void flat(int x, int y) {
        block(x, y - 18, x + 1, y + 9);
        block(x + 3, y - 4, x + 10, y + 3);
    }

    private ScriptHeader.Reading detect() {
        return ScriptHeader.read(ink, 1440, 200, 48, 64, 16);
    }

    @Test public void requireClefAndOrderedFlats() {
        Arrays.fill(ink, (byte) 255);
        for (int y = 64; y <= 128; y += 16) block(48, y, 310, y);
        block(48, 64, 51, 128);
        flat(116, 96);
        flat(136, 72);
        assertNull(detect());
        block(75, 42, 80, 78);
        block(70, 84, 86, 117);
        block(77, 125, 82, 143);
        var pair = detect();
        assertNotNull(pair);
        assertEquals(2, pair.flats());
        assertEquals(0, pair.meter());
        flat(156, 104);
        assertEquals(3, detect().flats());
        flat(176, 80);
        assertNull(detect());
    }

    @Test public void protectInkBetweenTwoHeavyRules() {
        Arrays.fill(ink, (byte) 255);
        for (int y = 64; y <= 128; y += 16) block(48, y, 310, y);
        block(48, 64, 60, 128);
        block(252, 64, 264, 128);
        var header = new ScriptHeader.Reading(252, 64, 16, 2, 2, 371);
        assertTrue(ScriptHeader.silentInterval(ink, 1440, 200, 63, header, .085f));
        block(118, 84, 132, 95);
        assertFalse(ScriptHeader.silentInterval(ink, 1440, 200, 63, header, .085f));
    }

    @Test public void preserveExplicitMeterAndCropBounds() {
        assertNull(ScriptHeader.read(ink, 1440, 200, 1410, 64, 16));
        assertNull(ScriptHeader.read(ink, 1440, 200, 48, 8, 16));
        var meter = new ScoreMeterChange(0, 3, 4);
        var original = new ScoreMeterChange(0, 2, 4);
        var result = new ScriptHeader.Result(java.util.List.of(), java.util.List.of(meter), java.util.List.of());
        assertEquals(java.util.List.of(original), result.supplement(java.util.List.of(original)));
    }
}
