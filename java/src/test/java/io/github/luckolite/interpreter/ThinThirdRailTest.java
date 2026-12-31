// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class ThinThirdRailTest {
    private static final int SIZE = 160;

    @Test public void finalBarNeedsAFullHeightBandRatherThanAStemAndHead() {
        byte[] ink = new byte[SIZE * SIZE];
        Arrays.fill(ink, (byte)255);
        for (int y = 30; y <= 90; y++)
            Arrays.fill(ink, y * SIZE + 118, y * SIZE + 121, (byte)0);
        for (int y = 73; y <= 87; y++)
            Arrays.fill(ink, y * SIZE + 111, y * SIZE + 121, (byte)0);
        assertFalse(OmrScoreInterpreter.solidClosingRule(ink,SIZE,SIZE,111,121,30,90,15));
        for (int y = 30; y <= 90; y++)
            Arrays.fill(ink, y * SIZE + 111, y * SIZE + 121, (byte)0);
        assertTrue(OmrScoreInterpreter.solidClosingRule(ink,SIZE,SIZE,111,121,30,90,15));
        assertFalse(OmrScoreInterpreter.solidClosingRule(ink,SIZE,SIZE,111,125,30,90,15));
    }

    @Test public void slantedTerminalMaskNeedsTwoRulesAndClearMargin() {
        byte[] ink = new byte[SIZE * SIZE];
        Arrays.fill(ink, (byte) 255);
        for (int y = 30; y <= 90; y++)
            Arrays.fill(ink, y * SIZE + 110, y * SIZE + 119, (byte) 0);
        assertFalse(OmrScoreInterpreter.closingPair(ink, SIZE, SIZE, 110, 60, 15));
        for (int y = 30; y <= 90; y++) {
            int x = y * SIZE + 103 + (y - 30) / 20;
            Arrays.fill(ink, x, x + 4, (byte) 0);
        }
        assertTrue(OmrScoreInterpreter.closingPair(ink, SIZE, SIZE, 110, 60, 15));
        for (int y = 50; y <= 64; y++)
            Arrays.fill(ink, y * SIZE + 119, y * SIZE + 126, (byte) 0);
        assertFalse(OmrScoreInterpreter.closingPair(ink, SIZE, SIZE, 110, 60, 15));
    }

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

    @Test public void bothRastersProveShaftInterruptedByCrossingInk() throws Exception {
        byte[] prepared = new byte[SIZE * SIZE];
        Arrays.fill(prepared, (byte) 255);
        for (int y = 69; y <= 125; y++) prepared[y * SIZE + 79] = 0;
        for (int y = 76; y <= 116; y += 8)
            Arrays.fill(prepared, y * SIZE + 61, y * SIZE + 96, (byte) 0);
        byte[] interrupted = prepared.clone();
        for (int y = 80; y < 113; y++) interrupted[y * SIZE + 79] = (byte) 255;
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = component.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var head = constructor.newInstance(280, 60, 80, 117, 133, 70f, 125f);
        var narrow = OmrScoreInterpreter.class.getDeclaredMethod("directionalVoiceShaft",
                byte[].class, int.class, int.class, component, float.class, int.class);
        narrow.setAccessible(true);
        assertTrue(narrow.invoke(null, prepared, SIZE, SIZE, head, 17f, -1) == null);
        var proved = OmrScoreInterpreter.class.getDeclaredMethod("thinRailShaft",
                byte[].class, byte[].class, int.class, int.class, component, float.class, int.class);
        proved.setAccessible(true);
        assertTrue(Arrays.equals(new int[]{79, 69, -1},
                (int[]) proved.invoke(null, prepared, prepared, SIZE, SIZE, head, 17f, -1)));
        assertTrue(proved.invoke(null, prepared, interrupted, SIZE, SIZE, head, 17f, -1) == null);
    }

    @Test public void wholePixelRoundingPreservesHeavyDoubleRails() throws Exception {
        assertTrue(proof(3, 11, 10, 15f));
        assertFalse(proof(9, 11, 10, 15f));
        assertFalse(proof(3, 12, 10, 15f));
    }

    private static boolean proof(int third, int first, int second) throws Exception {
        return proof(third, first, second, 17f);
    }

    private static boolean proof(int third, int first, int second, float gap) throws Exception {
        byte[] gray = new byte[SIZE * SIZE];
        Arrays.fill(gray, (byte) 255);
        rail(gray, 65, first);
        rail(gray, 77, second);
        rail(gray, 91, third);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("thinBesideTwoFullRails",
                byte[].class, int.class, int.class, int[].class, int[].class, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, gray, SIZE, SIZE,
                new int[] {42, 65, -1}, new int[] {83, 65, -1}, gap);
    }

    private static void rail(byte[] gray, int top, int thickness) {
        for (int y = top; y < top + thickness; y++)
            Arrays.fill(gray, y * SIZE + 42, y * SIZE + 84, (byte) 0);
    }
}
