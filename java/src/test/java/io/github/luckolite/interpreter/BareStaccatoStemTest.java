// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class BareStaccatoStemTest {
    private final int w = 120, h = 140, gap = 16;
    private final byte[] ink = new byte[w*h];

    public BareStaccatoStemTest() {
        Arrays.fill(ink, (byte) 255);
        fill(39, 41, 40, 80);
    }

    private void fill(int a, int b, int first, int last) {
        for (int y = first; y <= last; y++) Arrays.fill(ink, y*w+a, y*w+b+1, (byte) 0);
    }

    private boolean bare() {
        return OmrScoreInterpreter.bareStaccatoTip(ink,w,h,40,80,gap,145);
    }

    @Test public void needsDetachedMarkAndNoRail() {
        assertFalse(bare());
        fill(38,42,90,94);
        assertTrue(bare());
        fill(22,40,75,80);
        assertFalse(bare());
    }

    @Test public void hookOnOtherSideVetoes() {
        fill(38,42,90,94);
        fill(40,46,78,80);
        assertFalse(bare());
    }

    @Test public void joinedMarkIsNotStaccato() {
        fill(38,42,81,94);
        assertFalse(bare());
    }

    private boolean beamed() {
        return OmrScoreInterpreter.downBeamInk(ink,w,h,40,76,40,80,gap);
    }

    @Test public void sharedRailToleratesSmallDropout() {
        fill(40,76,73,80);
        for (int y = 50; y < 53; y++) Arrays.fill(ink,y*w+39,y*w+42,(byte) 255);
        assertTrue(beamed());
        for (int y = 53; y < 57; y++) Arrays.fill(ink,y*w+39,y*w+42,(byte) 255);
        assertFalse(beamed());
    }

    @Test public void ruleAndHookAreNotFullRail() {
        fill(40,76,77,79);
        fill(40,53,73,80);
        assertFalse(beamed());
    }

    private boolean headDot() {
        return OmrScoreInterpreter.headCenteredTip(ink,w,h,40,80,47,gap,145);
    }

    @Test public void detachedDotCanCenterOnTheHead() {
        assertFalse(headDot());
        fill(44,50,85,91);
        assertTrue(headDot());
        fill(40,49,80,86);
        assertFalse(headDot());
    }

    @Test public void dotCannotEraseHook() {
        fill(44,50,85,91);
        fill(29,40,74,78);
        assertFalse(headDot());
    }

    private boolean shortBridge() {
        return OmrScoreInterpreter.shortDownBeamInk(ink,w,h,40,76,40,80,gap);
    }

    @Test public void railMustConnectBothShafts() {
        fill(40,76,73,80);
        assertFalse(shortBridge());
        fill(75,77,40,79);
        assertTrue(shortBridge());
        fill(30,85,60,63);
        assertTrue(shortBridge());
        for (int y = 72; y <= 80; y++) Arrays.fill(ink,y*w+55,y*w+62,(byte) 255);
        assertFalse(shortBridge());
    }
}
