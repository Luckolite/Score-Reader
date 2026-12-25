package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;

public class ScriptNaturalTest {
    @Test public void offsetStemsRequireBothJoiningBars() {
        byte[] page = new byte[480 * 240];
        Arrays.fill(page, (byte) 255);
        for (int y = 60; y <= 103; y++) page[y * 480 + 113] = 0;
        for (int y = 85; y <= 130; y++) page[y * 480 + 126] = 0;
        assertFalse(ScriptNatural.printed(page, 480, 240, 120, 110, 20));
        for (int x = 112; x <= 126; x++)
            for (int y = 108; y <= 113; y++) page[(y - Math.round(.55f*(x-112)))*480 + x] = 0;
        assertFalse(ScriptNatural.printed(page, 480, 240, 120, 110, 20));
        for (int x = 112; x <= 126; x++)
            for (int y = 86; y <= 91; y++) page[(y - Math.round(.55f*(x-112)))*480 + x] = 0;
        assertTrue(ScriptNatural.printed(page, 480, 240, 120, 110, 20));
        assertFalse(ScriptNatural.printed(page, 480, 240, 120, 30, 20));
    }
}
