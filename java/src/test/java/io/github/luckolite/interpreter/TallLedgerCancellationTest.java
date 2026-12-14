// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class TallLedgerCancellationTest {
    private final byte[] ink = new byte[120 * 110];
    private final byte[] raw;
    private final Class<?> component;
    private final Object glyph;

    public TallLedgerCancellationTest() throws Exception {
        component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        glyph = ctor.newInstance(420, 38, 51, 20, 80, 45f, 50f);
        Arrays.fill(ink, (byte) 245);
        fill(ink, 39, 41, 20, 62, 0);
        fill(ink, 48, 50, 37, 80, 0);
        fill(ink, 39, 50, 38, 43, 0);
        fill(ink, 39, 50, 55, 61, 0);
        raw = ink.clone();
    }

    private static void fill(byte[] plane, int left, int right, int top, int bottom, int tone) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(plane, y * 120 + left, y * 120 + right + 1, (byte) tone);
    }

    private Object pick(int y) throws Exception {
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(330, 60, 80, y - 10, y + 10, 70f, (float) y);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("tallLedgerCancellation",
                byte[].class, byte[].class, int.class, int.class, List.class, component, float.class);
        method.setAccessible(true);
        return method.invoke(null, ink, raw, 120, 110, List.of(glyph), head, 20f);
    }

    @Test public void naturalWithCrossingRuleKeepsBothBars() throws Exception {
        for (var p : List.of(ink, raw)) fill(p, 10, 90, 59, 60, 0);
        assertSame(glyph, pick(50));
        assertNull(pick(60));
    }

    @Test public void topRuleThroughNaturalPreservesTheOpeningAboveIt() throws Exception {
        for (var p : List.of(ink, raw)) {
            fill(p, 10, 90, 48, 50, 0);
            fill(p, 10, 90, 68, 70, 0);
        }
        assertSame(glyph, pick(50));
    }

    @Test public void topRuleCannotConvertASharpIntoANatural() throws Exception {
        for (var p : List.of(ink, raw)) {
            fill(p, 10, 90, 48, 50, 0);
            fill(p, 10, 90, 68, 70, 0);
            fill(p, 48, 50, 20, 38, 0);
            fill(p, 39, 41, 62, 80, 0);
        }
        assertNull(pick(50));
    }

    @Test public void matchedSharpSpinesDoNotCancel() throws Exception {
        fill(raw, 48, 50, 20, 38, 0);
        fill(raw, 39, 41, 62, 80, 0);
        assertNull(pick(50));
    }

    @Test public void missingOriginalLowerTailPreservesFlat() throws Exception {
        fill(raw, 48, 50, 64, 80, 245);
        assertNull(pick(50));
    }

    @Test public void inkedCounterVetoesCancellation() throws Exception {
        fill(ink, 39, 50, 42, 57, 0);
        assertNull(pick(50));
    }
}
