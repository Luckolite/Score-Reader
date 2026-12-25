package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class ScriptTerminalInkTest {
    @Test public void requireOppositeWings() {
        byte[] a = new byte[240 * 180];
        Arrays.fill(a, (byte) 255);
        for (int y = 77; y < 90; y++) Arrays.fill(a, y * 240 + 86, y * 240 + 109, (byte) 0);
        assertFalse(ScriptTerminalInk.squareRest(a, 240, 180, 100, 80, 20));
        for (int y = 56; y < 66; y++) Arrays.fill(a, y * 240 + 104, y * 240 + 126, (byte) 0);
        assertTrue(ScriptTerminalInk.squareRest(a, 240, 180, 100, 80, 20));
        for (int y = 56; y < 66; y++) Arrays.fill(a, y * 240 + 86, y * 240 + 105, (byte) 0);
        assertFalse(ScriptTerminalInk.squareRest(a, 240, 180, 100, 80, 20));
    }

    @Test public void protectAnIsolatedOpenHead() {
        byte[] a = new byte[240 * 180];
        Arrays.fill(a, (byte) 255);
        for (int y = 73; y <= 85; y++) {
            Arrays.fill(a, y * 240 + 95, y * 240 + 104, (byte) 0);
            Arrays.fill(a, y * 240 + 113, y * 240 + 121, (byte) 0);
        }
        assertFalse(ScriptTerminalInk.lettering(a, 240, 180, 100, 80, 20));
        for (int dy = 14; dy < 40; dy++) {
            int left = (80 - dy) * 240 + 54 + dy;
            Arrays.fill(a, left - 2, left + 2, (byte) 0);
            Arrays.fill(a, left + 67, left + 69, (byte) 0);
        }
        assertTrue(ScriptTerminalInk.lettering(a, 240, 180, 100, 80, 20));
        assertFalse(ScriptTerminalInk.lettering(a, 240, 180, 100, 12, 20));
    }
}
