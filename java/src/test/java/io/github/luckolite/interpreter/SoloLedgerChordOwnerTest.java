// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SoloLedgerChordOwnerTest {
    private static final int W = 280, H = 320, X = 140;

    private static Object head(int y) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return constructor.newInstance(250, X - 10, X + 10, y - 7, y + 7, (float) X, (float) y);
    }

    private static boolean transfers(boolean broken, boolean opposing, boolean duplicate, boolean pair)
            throws Exception {
        return testOwner(broken, opposing, duplicate, pair, 0);
    }

    private static boolean testOwner(boolean broken, boolean opposing, boolean duplicate, boolean pair,
            int nextTop) throws Exception {
        var upper = new OmrScoreInterpreter.Staff(48, 112, 16);
        var lower = nextTop == 0 ? new OmrScoreInterpreter.Staff(208, 272, 16)
                : new OmrScoreInterpreter.Staff(nextTop, nextTop + 64, 16);
        var partner = head(120);
        var outer = head(152);
        var labels = new byte[W * H];
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 245);
        for (int bottom : new int[]{112, 272})
            for (int y = bottom; y >= bottom - 64; y -= 16)
                Arrays.fill(ink, y * W + 10, (y + 1) * W - 10, (byte) 20);
        for (int y : new int[]{144, 176})
            Arrays.fill(ink, y * W + X - 16, y * W + X + 17, (byte) 20);
        for (int y = 64; y <= 152; y++) {
            Arrays.fill(ink, y * W + X + 8, y * W + X + 11, (byte) 20);
            labels[y * W + X + 9] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        for (int y : new int[]{120, 152})
            for (int j = -7; j <= 7; j++)
                for (int i = -10; i <= 10; i++)
                    if (i * i * .01 + j * j / 49.0 <= 1) {
                        int at = (y + j) * W + X + i;
                        ink[at] = 20;
                        labels[at] = OmrMeasurePostProcessor.NOTEHEAD;
                    }
        if (opposing) for (int y = 152; y <= 224; y++) {
            labels[y * W + X - 9] = OmrMeasurePostProcessor.STEM_OR_REST;
            Arrays.fill(ink, y * W + X - 10, y * W + X - 7, (byte) 20);
        }
        byte[] source = ink.clone();
        if (broken) for (int y = 130; y <= 142; y++)
            Arrays.fill(source, y * W + X + 8, y * W + X + 11, (byte) 245);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("retainContinuationChordOwner",
                byte[].class, byte[].class, byte[].class, int.class, int.class,
                outer.getClass(), upper.getClass(), List.class, List.class);
        method.setAccessible(true);
        var heads = duplicate ? List.of(partner, outer, head(121)) : pair ? List.of(partner, outer) : List.of(outer);
        if (nextTop != 0) {
            var keep = OmrScoreInterpreter.class.getDeclaredMethod("retainedSoloDyad", byte[].class,
                    byte[].class, byte[].class, int.class, int.class, outer.getClass(), upper.getClass(),
                    upper.getClass(), List.class, List.class);
            keep.setAccessible(true);
            return (boolean) keep.invoke(null, labels, ink, source, W, H, outer, upper, lower,
                    List.of(upper, lower), heads);
        }
        return method.invoke(null, labels, ink, source, W, H, outer, lower,
                List.of(upper, lower), heads) == upper;
    }

    @Test public void pairedUpstemOutweighsAnIncidentalLine() throws Exception {
        assertTrue(transfers(false, false, false, true));
    }

    @Test public void abstainsOnBrokenSourceOpposingStemOrAmbiguousPartners() throws Exception {
        assertFalse(transfers(true, false, false, true));
        assertFalse(transfers(false, true, false, true));
        assertFalse(transfers(false, false, true, true));
        assertFalse(transfers(false, false, false, false));
    }

    @Test public void midpointRequiresLocalOwnerAndAnUnopposedUpstem() throws Exception {
        assertTrue(testOwner(false, false, false, true, 192));
        assertFalse(testOwner(false, false, false, true, 186));
        assertFalse(testOwner(true, false, false, true, 192));
        assertFalse(testOwner(false, true, false, true, 192));
        assertFalse(testOwner(false, false, true, true, 192));
        assertFalse(testOwner(false, false, false, false, 192));
    }

    @Test public void midpointCanRetainASharedShaftAcrossBothLedgerRules() throws Exception {
        var lower = head(155);
        var partner = head(112);
        var labels = new byte[W * H];
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y : new int[] {128, 144}) {
            Arrays.fill(ink, y * W + X - 16, y * W + X + 17, (byte) 20);
        }
        for (int y = 71; y <= 155; y++) {
            Arrays.fill(ink, y * W + X + 8, y * W + X + 11, (byte) 20);
            labels[y * W + X + 9] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        for (int y : new int[] {112, 155})
            for (int j = -7; j <= 7; j++)
                for (int i = -10; i <= 10; i++)
                    if (i * i * .01 + j * j / 49.0 <= 1) ink[(y + j) * W + X + i] = 20;
        var read = OmrScoreInterpreter.class.getDeclaredMethod("midpointLedgerDyad",
                byte[].class, byte[].class, byte[].class, int.class, int.class,
                lower.getClass(), float[].class, List.class);
        read.setAccessible(true);
        var heads = List.of(partner, lower);
        byte[] original = ink.clone();
        assertTrue((boolean) read.invoke(null, labels, ink, original, W, H, lower, new float[]{112f, 16f}, heads));
        assertFalse((boolean) read.invoke(null, labels, ink, original, W, H, lower, new float[]{112f, 16f},
                List.of(partner, lower, head(113))));
        Arrays.fill(original, W * 128 + X - 16, W * 128 + X + 17, (byte) 255);
        assertFalse((boolean) read.invoke(null, labels, ink, original, W, H, lower, new float[]{112f, 16f}, heads));
        original = ink.clone();
        for (int y = 130; y < 141; y++)
            Arrays.fill(original, y * W + X + 8, y * W + X + 11, (byte) 255);
        assertFalse((boolean) read.invoke(null, labels, ink, original, W, H, lower, new float[]{112f, 16f}, heads));
    }
}
