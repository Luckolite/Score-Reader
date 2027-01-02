// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class BlurredHalfPocketTest {
    private float value(int direction, boolean preparedChannel, boolean originalChannel, int beams)
            throws Exception {
        int w = 128, h = 160;
        byte[] labels = new byte[w * h], gray = new byte[w * h], raw = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(raw, (byte) 255);
        for (int y = -9; y <= 9; y++) {
            for (int x = -11; x <= 11; x++) {
                if (x*x*81 + y*y*121 > 121*81) continue;
                int at = (80 + y) * w + 64 + x;
                labels[at] = 2;
                boolean inside = Math.abs(x) <= 6 && Math.abs(y + x * .58) <= 2;
                gray[at] = (byte) (preparedChannel && inside ? 120 : 50);
                raw[at] = (byte) (originalChannel && inside ? 140 : 50);
            }
        }
        if (direction != 0) for (int i = 0; i <= 48; i++) {
            for (int j = -1; j <= 1; j++) {
                int at = (80 - direction * i) * w + 64 + direction * 10 + j;
                labels[at] = 1;
                gray[at] = raw[at] = 40;
            }
        }
        var interpreter = OmrScoreInterpreter.class;
        var component = Class.forName(interpreter.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(310, 53, 75, 71, 89, 64f, 80f);
        var detect = PrintedNoteValues.class.getDeclaredMethod("detectPrintedValue", byte[].class, byte[].class,
                int.class, int.class, component, float.class, int.class, List.class, byte[].class);
        detect.setAccessible(true);
        var result = detect.invoke(null, labels, gray, w, h, head, 16f, beams, List.of(head), raw);
        var field = result.getClass().getDeclaredField("value");
        field.setAccessible(true);
        return field.getFloat(result);
    }

    @Test public void pairedRimsSurviveBlurInEitherStemDirection() throws Exception {
        assertEquals(2f, value(1, true, true, 0), 0f);
        assertEquals(2f, value(-1, true, true, 0), 0f);
    }

    @Test public void preserveFilledAndUnconfirmedBodies() throws Exception {
        assertEquals(1f, value(-1, false, false, 0), 0f);
        assertEquals(1f, value(1, true, false, 0), 0f);
        assertEquals(1f, value(-1, false, true, 0), 0f);
        assertEquals(1f, value(0, true, true, 0), 0f);
        assertEquals(0f, value(1, true, true, 1), 0f);
    }

    private static void roundDot(byte[] gray, int x, int y) {
        for (int dy = -4; dy <= 4; dy++)
            for (int dx = -4; dx <= 4; dx++)
                if (dx*dx + dy*dy <= 16) gray[(y + dy) * 160 + x + dx] = 65;
    }

    private int dots(boolean opposed, boolean secondDot, boolean stem) throws Exception {
        byte[] gray = new byte[160 * 192];
        Arrays.fill(gray, (byte) 255);
        if (stem) for (int row = 32; row <= (opposed ? 160 : 80); row++)
            for (int x = 71; x <= 73; x++) gray[row * 160 + x] = 20;
        if (opposed) {
            roundDot(gray, 102, 72);
            if (secondDot) roundDot(gray, 102, 88);
        } else roundDot(gray, 85, 80);
        var interpreter = OmrScoreInterpreter.class;
        var component = Class.forName(interpreter.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(260, 53, 74, 72, 88, 64f, 80f);
        var right = ctor.newInstance(280, 72, 92, 80, 96, 82f, 88f);
        var merged = ctor.newInstance(230, 69, 89, 32, 92, 79f, 68f);
        var count = AugmentationDotCount.class.getDeclaredMethod("countAugmentationDots", List.class, component,
                float.class, byte[].class, int.class, int.class, boolean.class, List.class, List.class);
        count.setAccessible(true);
        return (int) count.invoke(null, List.of(), head, 16f, gray, 160, 192, true,
                opposed ? List.of() : List.of(merged), opposed ? List.of(head, right) : List.of(head));
    }

    @Test public void opposedSecondsUseRightmostDotColumnOnlyWithBothMarks() throws Exception {
        assertEquals(1, dots(true, true, true));
        assertEquals(0, dots(true, false, true));
        assertEquals(0, dots(true, true, false));
    }

    @Test public void mergedAccidentalBoundsNeedEvidenceOfAnActualShaft() throws Exception {
        assertEquals(1, dots(false, false, true));
        assertEquals(0, dots(false, false, false));
    }

    private int secondMark(int tone, int rows) throws Exception {
        byte[] gray = new byte[160 * 192];
        Arrays.fill(gray, (byte) 255);
        roundDot(gray, 85, 80);
        int width = Math.max(3, rows);
        for (int y = 79; y < 79 + rows; y++)
            Arrays.fill(gray, 160 * y + 93, 160 * y + 93 + width, (byte) tone);
        var interpreter = OmrScoreInterpreter.class;
        var component = Class.forName(interpreter.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(260, 53, 74, 72, 88, 64f, 80f);
        var dot = ctor.newInstance(49, 81, 89, 76, 84, 85f, 80f);
        var next = ctor.newInstance(width * rows, 93, 92 + width, 79, 78 + rows, 92.5f + width / 2f, 78.5f + rows / 2f);
        var count = AugmentationDotCount.class.getDeclaredMethod("countAugmentationDots", List.class, component,
                float.class, byte[].class, int.class, int.class, boolean.class, List.class, List.class);
        count.setAccessible(true);
        return (int) count.invoke(null, List.of(dot, next), head, 16f, gray, 160, 192, true,
                List.of(), List.of(head));
    }

    @Test public void onlyAnUndersizedFaintSecondMarkIsRejected() throws Exception {
        assertEquals(1, secondMark(120, 2));
        assertEquals(2, secondMark(65, 2));
        assertEquals(2, secondMark(115, 5));
    }
}
