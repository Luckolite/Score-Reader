// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerSpaceRailsTest {
    private static final int W = 240, H = 200, X = 120, Y = 90;
    private final byte[] gray = new byte[W * H];
    private final byte[] labels = new byte[W * H];

    private void draw(int direction) {
        Arrays.fill(gray, (byte) 255);
        for (int y = Y - 8; y <= Y + 8; y++) {
            Arrays.fill(gray, y * W + X - 8, y * W + X + 9, (byte) 0);
            Arrays.fill(labels, y * W + X - 8, y * W + X + 9, OmrMeasurePostProcessor.NOTEHEAD);
        }
        line(12 * direction);
        line(34 * direction);
    }

    private void line(int offset) {
        for (int y = Y + offset; y < Y + offset + 2; y++)
            Arrays.fill(gray, y * W + X - 18, y * W + X + 19, (byte) 0);
    }

    private boolean supported(int direction) {
        return LedgerSpaceRails.supported(gray, labels, W, H, X, Y, 20, direction);
    }

    @Test public void requiresBothLinesTowardStaff() {
        for (int direction : new int[]{1, -1}) {
            draw(direction);
            assertTrue(supported(direction));
            assertFalse(supported(-direction));
            int at = (Y + 34 * direction) * W + X;
            Arrays.fill(gray, at - 18, at + W + 19, (byte) 255);
            assertFalse(supported(direction));
        }
    }

    @Test public void rejectsLineThroughHeadAndMissingHeadEvidence() {
        draw(1);
        line(0);
        assertFalse(supported(1));
        draw(1);
        Arrays.fill(labels, (byte) 0);
        assertFalse(supported(1));
    }

    @Test public void firstSpaceRequiresIndependentLongStaffRuleAboveShortLedger() {
        draw(-1);
        line(-26);
        assertFalse(LedgerSpaceRails.firstBelow(gray,labels,W,H,X,Y,20));
        for (int y=Y-26; y<=Y-25; y++) Arrays.fill(gray,y*W,(y+1)*W,(byte)0);
        assertTrue(LedgerSpaceRails.firstBelow(gray,labels,W,H,X,Y,20));
        line(0);
        assertFalse(LedgerSpaceRails.firstBelow(gray,labels,W,H,X,Y,20));
    }

    @Test public void expandedRulesNeedUniqueEvidenceInAnEnsembleGap() {
        draw(-1);
        assertTrue(LedgerSpaceRails.belowBetween(gray, labels, W, H, X, Y, 55, 58, 20));
        assertFalse(LedgerSpaceRails.belowBetween(gray, labels, W, H, X, Y, 30, 58, 20));
        assertFalse(LedgerSpaceRails.belowBetween(gray, labels, W, H, X, Y, 55, 30, 20));
        assertFalse(LedgerSpaceRails.belowBetween(gray, null, W, H, X, Y, 55, 58, 20));
        line(12);
        line(34);
        assertFalse(LedgerSpaceRails.belowBetween(gray, labels, W, H, X, Y, 55, 58, 20));
    }

    @Test public void deepSpaceRequiresAllThreeShortRulesAndNoFourthWing() {
        draw(-1);
        assertFalse(LedgerSpaceRails.belowThree(gray, W, H, X, Y, 20));
        line(-54);
        assertTrue(LedgerSpaceRails.belowThree(gray, W, H, X, Y, 20));
        gray[Y * W + X + 19] = 0;
        assertFalse(LedgerSpaceRails.belowThree(gray, W, H, X, Y, 20));
        line(0);
        assertFalse(LedgerSpaceRails.belowThree(gray, W, H, X, Y, 20));
    }

    @Test public void rejectsLongRulesAndClippedEvidenceOnDarkPaper() {
        draw(-1);
        line(-54);
        for (int i = 0; i < gray.length; i++) gray[i] = (byte) (gray[i] == 0 ? 20 : 115);
        assertTrue(LedgerSpaceRails.belowThree(gray, W, H, X, Y, 20));
        assertFalse(LedgerSpaceRails.belowThree(gray, W, H, 12, Y, 20));
        assertFalse(LedgerSpaceRails.belowThree(gray, W, H, X, 40, 20));
        assertFalse(LedgerSpaceRails.belowThree(gray, W, H, X, Y, Float.NaN));
        for (int y = Y - 34; y <= Y - 33; y++)
            Arrays.fill(gray, y * W, (y + 1) * W, (byte) 20);
        assertFalse(LedgerSpaceRails.belowThree(gray, W, H, X, Y, 20));
    }

    @Test public void continuousInkCannotSupplyThreeSeparateRules() {
        draw(-1);
        line(-54);
        for (int y = Y - 34; y <= Y - 12; y++)
            Arrays.fill(gray, y * W + X - 18, y * W + X + 19, (byte) 0);
        assertFalse(LedgerSpaceRails.belowThree(gray, W, H, X, Y, 20));
    }
}
