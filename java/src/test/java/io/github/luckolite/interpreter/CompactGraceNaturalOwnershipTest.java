// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Original geometry for an accidental candidate whose ink belongs to a reduced grace flag. */
public class CompactGraceNaturalOwnershipTest {
    private static final int WIDTH = 192, HEIGHT = 180;
    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final byte[] gray = new byte[WIDTH * HEIGHT];
    private final Constructor<?> component;
    private final Method borrowedFlag;

    public CompactGraceNaturalOwnershipTest() throws ReflectiveOperationException {
        Arrays.fill(gray, (byte) 255);
        Class<?> owner = OmrScoreInterpreter.class;
        Class<?> shape = Class.forName(owner.getName() + "$Component");
        component = shape.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        component.setAccessible(true);
        borrowedFlag = AccidentalOwnership.class.getDeclaredMethod("naturalOnPreviousFlag", byte[].class,
                byte[].class, int.class, int.class, shape, shape, List.class, float.class);
        borrowedFlag.setAccessible(true);
    }

    @Test
    public void twoPrintedHooksBelongToTheirCompactHead() throws ReflectiveOperationException {
        drawGraceFlag();
        assertTrue(ownsCandidate());
    }

    @Test
    public void detachedDoubleHookCannotBorrowTheNearbyHead() throws ReflectiveOperationException {
        drawGraceFlag();
        fill(86, 111, 2, 4, 255);
        assertFalse(ownsCandidate());
    }

    @Test
    public void aSeparateNaturalKeepsItsTwoSpinesAndCrossbars() throws ReflectiveOperationException {
        fill(86, 84, 2, 23, 0);
        fill(95, 91, 2, 24, 0);
        fill(87, 94, 9, 2, 0);
        fill(87, 104, 9, 2, 0);
        fill(74, 115, 13, 7, 0);
        assertFalse(ownsCandidate());
    }

    private void drawGraceFlag() {
        fill(86, 84, 2, 35, 0);
        fill(74, 115, 13, 7, 0);
        for (int root : new int[] {85, 94}) {
            for (int x = 0; x <= 10; x++) {
                int y = root + Math.round(x * 1.21f);
                fill(87 + x, y, 1, x < 8 ? 3 : 2, 0);
            }
        }
    }

    private boolean ownsCandidate() throws ReflectiveOperationException {
        var glyph = component.newInstance(118, 86, 98, 84, 114, 92f, 101f);
        var grace = component.newInstance(90, 73, 87, 113, 123, 80f, 118f);
        var note = component.newInstance(195, 111, 131, 102, 116, 122f, 109f);
        return (boolean) borrowedFlag.invoke(null, labels, gray, WIDTH, HEIGHT, glyph, note,
                List.of(grace, note), 16f);
    }

    private void fill(int left, int top, int width, int height, int value) {
        for (int y = top; y < top + height; y++)
            Arrays.fill(gray, y * WIDTH + left, y * WIDTH + left + width, (byte) value);
    }

    @Test public void fullSizeHooksRequireATraceToThePrecedingHead() throws ReflectiveOperationException {
        for (int gap : new int[]{7, 9, 12, 16}) {
            for (int direction : new int[]{-1, 1}) {
                Arrays.fill(gray, (byte) 255);
                int x = 78, y = 90, tip = y - direction * 4 * gap;
                int cx = x - direction * Math.round(.55f * gap);
                fill(x, Math.min(tip, y), 1, 4 * gap + 1, 0);
                fill(cx - gap / 2, y - gap / 3, gap, gap * 2 / 3, 0);
                for (int dx = 1; dx <= gap; dx++)
                    for (float offset : new float[]{.27f, 1.06f}) {
                        int row = tip + direction * (dx + Math.round(offset * gap));
                        fill(x + dx, row, 1, 1, 0);
                    }
                int end = tip + direction * Math.round(2.3f * gap);
                var glyph = component.newInstance(50, x, x + gap, Math.min(tip, end), Math.max(tip, end),
                        x + .5f * gap, (tip + end) * .5f);
                var head = component.newInstance(60, cx - 4, cx + 4, y - 3, y + 3, (float) cx, (float) y);
                var next = component.newInstance(60, 126, 136, 71, 78, 131f, 74f);
                assertTrue((boolean) borrowedFlag.invoke(null, labels, gray, WIDTH, HEIGHT, glyph,
                        next, List.of(head, next), (float) gap));
                fill(x, y - direction * gap - 2, 1, 5, 255);
                assertFalse((boolean) borrowedFlag.invoke(null, labels, gray, WIDTH, HEIGHT, glyph,
                        next, List.of(head, next), (float) gap));
            }
        }
    }

    @Test public void aSecondMovesTheShaftInsideTheHeadPair() throws ReflectiveOperationException {
        var glyph = component.newInstance(116, 86, 99, 74, 110, 92f, 92f);
        var pair = component.newInstance(244, 72, 100, 110, 128, 86f, 119f);
        var note = component.newInstance(98, 111, 125, 95, 106, 118f, 100f);
        for (int side : new int[]{-1, 1})
            for (int y = -6; y <= 6; y++)
                for (int x = -7; x <= 7; x++) {
                    if (x * x / 49.0 + y * y / 36.0 > 1) continue;
                    int at = (119 - 3 * side + y) * WIDTH + 86 + 7 * side + x;
                    labels[at] = OmrMeasurePostProcessor.NOTEHEAD;
                    gray[at] = 25;
                }
        fill(86, 74, 1, 46, 20);
        for (int root : new int[]{77, 87})
            for (int x = 1; x <= 11; x++) fill(86 + x, root + x - 1, 1, 3, 20);
        assertTrue((boolean) borrowedFlag.invoke(null, labels, gray, WIDTH, HEIGHT, glyph, note,
                List.of(pair, note), 12f));
        // A pale staff rule grazes the shaft above the printed tip.
        fill(35, 69, 110, 1, 179);
        fill(86, 70, 1, 4, 199);
        assertTrue((boolean) borrowedFlag.invoke(null, labels, gray, WIDTH, HEIGHT, glyph, note,
                List.of(pair, note), 12f));
        fill(86, 82, 1, 20, 255);
        assertFalse((boolean) borrowedFlag.invoke(null, labels, gray, WIDTH, HEIGHT, glyph, note,
                List.of(pair, note), 12f));
    }
}
