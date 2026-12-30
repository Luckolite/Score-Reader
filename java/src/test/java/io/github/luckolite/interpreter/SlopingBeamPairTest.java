// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class SlopingBeamPairTest {
    private static final int W = 440;
    private final byte[] source = new byte[W * W], labels = new byte[W * W];

    private void ink(int x, int top, int bottom, byte label) {
        for (int y = top; y <= bottom; y++) {
            source[y * W + x] = 30;
            labels[y * W + x] = label;
        }
    }

    private void pair(boolean upper, boolean lower) {
        Arrays.fill(source, (byte) 245);
        Arrays.fill(labels, (byte) 0);
        for (int x = 200; x <= 290; x++) {
            int y = 190 - Math.round((x - 200) * .4f);
            if (upper) ink(x, y - 6, y + 6, OmrMeasurePostProcessor.SYMBOL);
            if (lower) ink(x, y + 12, y + 24, OmrMeasurePostProcessor.SYMBOL);
        }
    }

    private boolean matches(byte[] gray, boolean stem) throws ReflectiveOperationException {
        var method = OmrScoreInterpreter.class.getDeclaredMethod("slopingBeamPair",
                byte[].class, byte[].class, byte[].class, int.class, int.class,
                float.class, float.class, float.class, boolean.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, labels, gray, source, W, W,
                stem ? 189f : 205f, stem ? 290f : 206f, 20f, stem);
    }

    @Test
    public void aSingleBeamDoesNotSupplyOrConfirmThePair() throws ReflectiveOperationException {
        pair(true, true);
        assertTrue(matches(source.clone(), false));
        byte[] two = source.clone();
        pair(false, true);
        assertFalse(matches(two, false));
        byte[] one = source.clone();
        pair(true, true);
        assertFalse(matches(one, false));
    }

    @Test
    public void anUnattachedHeadDoesNotBorrowTheBeams() throws ReflectiveOperationException {
        pair(true, true);
        assertFalse(matches(source.clone(), true));
        ink(200, 213, 286, OmrMeasurePostProcessor.STEM_OR_REST);
        assertTrue(matches(source.clone(), true));
        Arrays.fill(labels, (byte) 0);
        assertFalse(matches(source.clone(), true));
    }

    private void terminalPair(boolean connected) {
        Arrays.fill(source, (byte) 245);
        Arrays.fill(labels, (byte) 0);
        for (int x = 120; x <= 236; x++) {
            int y = 220 + Math.round((x - 200) * (x < 200 ? .20f : .10f));
            int first = x <= 200 ? 6 : 2;
            int second = x <= (connected ? 200 : 160) ? 6 : 2;
            ink(x, y - 22, y - 18, OmrMeasurePostProcessor.STAFF);
            ink(x, y - first, y + first, first == 6 ? OmrMeasurePostProcessor.SYMBOL : OmrMeasurePostProcessor.STAFF);
            ink(x, y + 20 - second, y + 20 + second,
                    second == 6 ? OmrMeasurePostProcessor.SYMBOL : OmrMeasurePostProcessor.STAFF);
        }
        ink(200, 220, 286, OmrMeasurePostProcessor.STEM_OR_REST);
    }

    @Test
    public void anInclinedRuleCannotBridgeTheMissingSecondaryBeam() throws ReflectiveOperationException {
        terminalPair(false);
        assertFalse(matches(source.clone(), true));
        terminalPair(true);
        assertTrue(matches(source.clone(), true));
    }

    @Test public void sharedRailCanOverlapAThinRuleButNotAShortHook() {
        int left=65, right=110, y=114;
        byte[] a=new byte[160*160];
        Arrays.fill(a,(byte)170);
        for (int x=left; x<=right; x++) {
            for (int r=60;r<=69;r++) a[r*160+x]=25;
            for (int r=75;r<=77;r++) a[r*160+x]=45;
        }
        assertTrue(OmrScoreInterpreter.loneDyadRail(a,160,160,left,right,y,y,15));
        for (int edge:new int[]{left,right}) {
            byte[] hook=a.clone();
            for (int x=left;x<=right;x++) if (Math.abs(x-edge)<13)
                for (int r=74;r<=81;r++) hook[r*160+x]=25;
            assertFalse(OmrScoreInterpreter.loneDyadRail(hook,160,160,left,right,y,y,15));
        }
        for (int r=60;r<=69;r++) Arrays.fill(a,r*160+84,r*160+93,(byte)170);
        assertFalse(OmrScoreInterpreter.loneDyadRail(a,160,160,left,right,y,y,15));
    }

    @Test public void pairedSlashTipMustFollowTheRightWing() {
        assertTrue(OmrScoreInterpreter.cutTip(25,28,20,30,6,12));
        assertFalse(OmrScoreInterpreter.cutTip(15,33,20,30,6,12));
        assertFalse(OmrScoreInterpreter.cutTip(25,34,20,30,6,12));
        assertFalse(OmrScoreInterpreter.cutTip(31,24,20,30,6,12));
    }

    @Test public void symbolicHeadNeedsInkInBothPlanes() {
        byte[] labels = new byte[64*64], a = new byte[64*64], b = new byte[64*64];
        Arrays.fill(labels, (byte)OmrMeasurePostProcessor.SYMBOL);
        assertTrue(OmrScoreInterpreter.symbolOval(labels,a,b,64,32,32,7,5));
        Arrays.fill(b, (byte)255);
        assertFalse(OmrScoreInterpreter.symbolOval(labels,a,b,64,32,32,7,5));
        Arrays.fill(labels, (byte)0);
        assertFalse(OmrScoreInterpreter.symbolOval(labels,a,a.clone(),64,32,32,7,5));
    }
}
