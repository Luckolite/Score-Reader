// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class EnsembleStrokeTest {
    private static final int W = 240, H = 224;

    private static void rule(byte[] ink, int y, int start, int end) {
        for (int row = y - 1; row <= y + 1; row++)
            Arrays.fill(ink, row * W + start, row * W + end, (byte) 0);
    }

    private static byte[] staff() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = 68; y <= 132; y += 16) rule(ink, y, 0, W);
        for (int y = 52; y <= 172; y++) Arrays.fill(ink, y * W + 109, y * W + 112, (byte) 0);
        return ink;
    }

    @Test public void firstLedgerNeedsAnIndependentSecondRule() {
        var ink = staff();
        rule(ink, 148, 86, 121);
        var original = ink.clone();
        rule(ink, 164, 86, 121);
        assertTrue(PrintedRuleInkOwnership.ensembleCrossing(ink, ink.clone(), W, H, 110, 148, 132, 16, -6));
        assertFalse(PrintedRuleInkOwnership.ensembleCrossing(ink, original, W, H, 110, 148, 132, 16, -6));
        assertFalse(PrintedRuleInkOwnership.ensembleCrossing(ink, ink.clone(), W, H, 110, 155, 132, 16, -6));
    }

    @Test public void preserveInclinedCutAcrossContinuousLine() {
        var ink = staff();
        var original = ink.clone();
        assertTrue(PrintedRuleInkOwnership.ensembleCrossing(ink, original, W, H, 110, 100, 132, 16, -1));
        for (int dx = -12; dx <= 12; dx++) rule(ink, 100 - dx / 2, 110 + dx, 111 + dx);
        assertFalse(PrintedRuleInkOwnership.ensembleCrossing(ink, original, W, H, 110, 100, 132, 16, -1));
    }

    @Test public void distinguishAThirdChordToneFromAnOffsetSlash() throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class,
                float.class, float.class);
        ctor.setAccessible(true);
        var column = (Object[]) java.lang.reflect.Array.newInstance(type, 2);
        column[1] = ctor.newInstance(226, 90, 110, 92, 108, 100f, 100f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("centeredThirdAbove",
                column.getClass(), int.class, float.class);
        method.setAccessible(true);
        column[0] = ctor.newInstance(224, 90, 110, 76, 92, 100f, 84f);
        assertTrue((boolean) method.invoke(null, column, 1, 16f));
        column[0] = ctor.newInstance(224, 100, 120, 76, 92, 110f, 84f);
        assertFalse((boolean) method.invoke(null, column, 1, 16f));
        column[0] = ctor.newInstance(42, 97, 105, 80, 88, 101f, 84f);
        assertFalse((boolean) method.invoke(null, column, 1, 16f));
    }
}
