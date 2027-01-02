// Copyright 2027 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class BeamedFilledThirdTest {
    private static final int W = 150, H = 180;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];

    private void draw() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 28; y <= 108; y++)
            for (int x = 84; x <= 85; x++) {
                labels[y * W + x] = OmrMeasurePostProcessor.STEM_OR_REST;
                gray[y * W + x] = 12;
            }
        for (int center : new int[] {90, 108}) {
            Arrays.fill(gray, center * W + 10, center * W + 140, (byte) 65);
            for (int x = -10; x <= 10; x++)
                for (int y = -9; y <= 9; y++) {
                    double v = y + .25 * x;
                    if (x * x / 115. + v * v / 78. > 1) continue;
                    int i = (center + y) * W + 74 + x;
                    labels[i] = OmrMeasurePostProcessor.NOTEHEAD;
                    gray[i] = 14;
                }
        }
        // The shaft and the next oval enclose white space outside the filled body.
        for (int y = 95; y <= 97; y++)
            Arrays.fill(gray, y * W + 78, y * W + 84, (byte) 255);
        Arrays.fill(gray, 98 * W + 73, 98 * W + 85, (byte) 70);
    }

    private float value(boolean peer, byte[] raw, int beams) throws Exception {
        var interpreter = OmrScoreInterpreter.class;
        var component = Class.forName(interpreter.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(300, 64, 85, 82, 98, 74f, 90f);
        var lower = ctor.newInstance(300, 64, 85, 100, 116, 74f, 108f);
        var detect = PrintedNoteValues.class.getDeclaredMethod("detectPrintedValue", byte[].class, byte[].class,
                int.class, int.class, component, float.class, int.class, List.class, byte[].class);
        detect.setAccessible(true);
        var result = detect.invoke(null, labels, gray, W, H, head, 18f, beams,
                peer ? List.of(head, lower) : List.of(head), raw);
        var field = result.getClass().getDeclaredField("value");
        field.setAccessible(true);
        return field.getFloat(result);
    }

    @Test public void preserveAnObservedDoubleBeamAcrossTwoFilledBodies() throws Exception {
        draw();
        assertEquals(2f, value(false, gray.clone(), 2), 0f);
        assertEquals(0f, value(true, gray.clone(), 2), 0f);
        assertEquals(2f, value(true, gray.clone(), 0), 0f);
    }

    @Test public void originalPocketAndDetachedShaftVetoTheFilledReading() throws Exception {
        draw();
        byte[] raw = gray.clone();
        for (int y = 86; y <= 94; y++)
            Arrays.fill(raw, y * W + 69, y * W + 80, (byte) 255);
        assertEquals(2f, value(true, raw, 2), 0f);
        raw = gray.clone();
        for (int y = 28; y < 81; y++)
            Arrays.fill(raw, y * W + 84, y * W + 86, (byte) 255);
        assertEquals(2f, value(true, raw, 2), 0f);
    }
}
