// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.*;

public class ThinRuleTipTest {
    private static final int W = 164, H = 144, X = 81, Y = 110, GAP = 16;

    private static byte[] staff(int paper, float slope) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) paper);
        for (int x = 0; x < W; x++) {
            for (int i = 0; i < 5; i++) {
                int center = Y - i * GAP + Math.round((x - X) * slope);
                for (int y = center - 1; y <= center + 1; y++) ink[y * W + x] = 19;
            }
        }
        mark(ink, X - 1, X + 1, Y - 4 * GAP, Y);
        return ink;
    }

    private static void mark(byte[] ink, int x1, int x2, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(ink, y * W + x1, y * W + x2 + 1, (byte) 19);
    }

    private static boolean bare(byte[] ink) {
        return OmrScoreInterpreter.thinRuleTip(ink, W, H, X, Y, GAP, 104);
    }

    @Test public void bareRuleMaySlopeInEitherDirection() {
        for (float slope : new float[] {-.1f, 0, .1f}) {
            byte[] ink = staff(159, slope);
            assertTrue(bare(ink));
            mark(ink, X - 9, X - 5, Y - 3, Y - 1);
            assertTrue(bare(ink));
        }
    }

    @Test public void flagsStillReturnAcrossTheSpace() {
        byte[] ink = staff(255, 0);
        mark(ink, X + 7, X + 9, Y - GAP, Y - 4);
        mark(ink, X, X + 7, Y - 4, Y - 1);
        assertFalse(bare(ink));
    }

    @Test public void singleAndDoubleBeamsVetoEitherSide() {
        for (int direction : new int[] {-1, 1}) {
            byte[] ink = staff(255, .03f);
            mark(ink, direction < 0 ? X - 40 : X, direction < 0 ? X : X + 40, Y - 5, Y + 2);
            assertFalse(bare(ink));
            mark(ink, direction < 0 ? X - 40 : X, direction < 0 ? X : X + 40, Y - 18, Y - 12);
            assertFalse(bare(ink));
        }
    }

    @Test public void noRuleNoProof() {
        assertFalse(bare(new byte[W * H]));
        byte[] paper = new byte[W * H];
        Arrays.fill(paper, (byte) 200);
        mark(paper, X - 1, X + 1, Y - 4 * GAP, Y);
        assertFalse(bare(paper));
        assertFalse(OmrScoreInterpreter.thinRuleTip(paper, W, H, X, Float.NaN, GAP, 104));
        assertFalse(OmrScoreInterpreter.thinRuleTip(paper, W, H, 2, Y, GAP, 104));
    }

    @Test public void exposedStemNeedsAFreeTipAndClearSides() {
        byte[] ink = staff(176, .06f);
        mark(ink, X - 1, X + 1, Y, Y + 14);
        assertTrue(OmrScoreInterpreter.exposedLowerTip(ink, W, H, X, Y + 14, Y, GAP, 130));
        assertFalse(OmrScoreInterpreter.exposedLowerTip(ink, W, H, X, Y + 8, Y, GAP, 130));
        for (int side : new int[] {-1, 1}) {
            byte[] flagged = ink.clone();
            mark(flagged, X + side * 7, X + side * 7, Y + 7, Y + 12);
            assertFalse(OmrScoreInterpreter.exposedLowerTip(flagged, W, H, X, Y + 14, Y, GAP, 130));
        }
        mark(ink, X, X, Y + 14, Y + 24);
        assertFalse(OmrScoreInterpreter.exposedLowerTip(ink, W, H, X, Y + 14, Y, GAP, 130));
        assertFalse(OmrScoreInterpreter.exposedLowerTip(staff(156, 0), W, H, X, Y + 14, Y, GAP, 130));
    }

    @Test public void blurredRuleNeedsAnExposedTipAndOneThinSide() {
        byte[] ink = staff(214, 0);
        for (int y = Y - 3; y <= Y + 3; y++)
            Arrays.fill(ink, y * W + X + 5, y * W + X + 35,
                    (byte) (Math.abs(y - Y) == 3 ? 82 : 21));
        assertFalse(bare(ink));
        assertTrue(OmrScoreInterpreter.thinRuleTip(ink, W, H, X, Y, GAP, 104, true));
        var broken = ink.clone();
        for (int row = Y - 3; row <= Y + 3; row++) broken[row * W + X + 21] = 81;
        assertFalse(OmrScoreInterpreter.thinRuleTip(broken, W, H, X, Y, GAP, 104, true));
        var staggered = ink.clone();
        for (int row = Y - 3; row <= Y + 3; row++)
            for (int dx = 18; dx <= 29; dx++)
                staggered[row * W + X + dx] = (byte) ((dx + row) % 2 == 0 ? 82 : 10);
        assertFalse(OmrScoreInterpreter.thinRuleTip(staggered, W, H, X, Y, GAP, 104, true));
        var both = ink.clone();
        for (int y = Y - 3; y <= Y + 3; y++)
            Arrays.fill(both, y * W + X - 35, y * W + X - 5,
                    (byte) (Math.abs(y - Y) == 3 ? 82 : 21));
        assertFalse(OmrScoreInterpreter.thinRuleTip(both, W, H, X, Y, GAP, 104, true));
        mark(ink, X + 1, X + 37, Y - 3, Y + 3);
        assertFalse(OmrScoreInterpreter.thinRuleTip(ink, W, H, X, Y, GAP, 104, true));
    }

    @Test public void soloTopSpaceMayRejectOnlyAnUnconfirmedSingleRail() {
        assertTrue(OmrScoreInterpreter.lowerRuleCandidate(1,0,7,1,false));
        assertFalse(OmrScoreInterpreter.lowerRuleCandidate(1,0,7,1,true));
        assertFalse(OmrScoreInterpreter.lowerRuleCandidate(1,0,7,2,false));
        assertFalse(OmrScoreInterpreter.lowerRuleCandidate(1,0,8,1,false));
        assertFalse(OmrScoreInterpreter.lowerRuleCandidate(2,0,7,1,false));
        assertTrue(OmrScoreInterpreter.lowerRuleCandidate(2,1,7,2,true));
        byte[] ink = staff(155,-.04f);
        mark(ink,X-2,X+19,Y-60,Y-50);
        assertTrue(bare(ink));
        mark(ink,X+1,X+34,Y-4,Y+3);
        assertFalse(bare(ink));
    }
}
