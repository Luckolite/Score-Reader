// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class ThinThirdRailTest {
    private static final int SIZE = 160;

    @Test public void thinStrokeBesideDoubleRailsCannotOwnAThirdBeam() throws Exception {
        assertTrue(proof(5, 8, 8));
        assertFalse(proof(8, 8, 8));
        assertFalse(proof(5, 5, 5));
        assertFalse(proof(0, 8, 8));
    }

    @Test public void slopedSingleRailSurvivesAStaffRuleCrossing() throws Exception {
        byte[] raster = new byte[SIZE * SIZE];
        Arrays.fill(raster, (byte) 255);
        Arrays.fill(raster, 102 * SIZE + 6, 102 * SIZE + 150, (byte) 0);
        Arrays.fill(raster, 103 * SIZE + 6, 103 * SIZE + 150, (byte) 0);
        byte[] ruleOnly = raster.clone();
        for (int x = 36; x <= 110; x++) {
            int tip = 110 + Math.round((x - 36) * (-8f / 74));
            for (int y = tip - 7; y <= tip; y++) raster[y * SIZE + x] = 0;
        }
        assertTrue(bottomRuleBeam(raster, raster));
        assertFalse(bottomRuleBeam(ruleOnly, ruleOnly));
        assertFalse(bottomRuleBeam(raster, ruleOnly));

        byte[] withHook = raster.clone();
        for (int x = 36; x <= 57; x++) {
            int tip = 110 + Math.round((x - 36) * (-8f / 74));
            for (int y = tip - 20; y <= tip - 15; y++) withHook[y * SIZE + x] = 0;
        }
        assertFalse(bottomRuleBeam(withHook, withHook));
    }

    private static boolean bottomRuleBeam(byte[] prepared, byte[] raw) throws Exception {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("bottomRuleBeamBody",
                byte[].class, byte[].class, int.class, int.class, int[].class, int[].class,
                float.class, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, prepared, raw, SIZE, SIZE,
                new int[] {36, 110, 1}, new int[] {110, 102, 1}, 17f, -8f / 74);
    }

    private static boolean proof(int third, int first, int second) throws Exception {
        byte[] gray = new byte[SIZE * SIZE];
        Arrays.fill(gray, (byte) 255);
        rail(gray, 65, first);
        rail(gray, 77, second);
        rail(gray, 91, third);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("thinBesideTwoFullRails",
                byte[].class, int.class, int.class, int[].class, int[].class, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, gray, SIZE, SIZE,
                new int[] {42, 65, -1}, new int[] {83, 65, -1}, 17f);
    }

    private static void rail(byte[] gray, int top, int thickness) {
        for (int y = top; y < top + thickness; y++)
            Arrays.fill(gray, y * SIZE + 42, y * SIZE + 84, (byte) 0);
    }
}
