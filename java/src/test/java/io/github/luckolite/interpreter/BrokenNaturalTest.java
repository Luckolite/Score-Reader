// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class BrokenNaturalTest {
    @Test public void interruptedRightStemStillNeedsTwoCrossbarsAndDescendingTail() {
        byte[] ink = new byte[10000], labels = new byte[10000];
        Arrays.fill(ink, (byte) 245);
        for (int y = 24; y <= 62; y++) mark(ink, labels, 46, y);
        for (int y = 63; y <= 70; y++) mark(ink, labels, 58, y);
        for (int x = 46; x <= 58; x++) {
            int slope = (x - 46) / 4;
            for (int y = 36; y <= 40; y++) mark(ink, labels, x, y - slope);
            for (int y = 57; y <= 61; y++) mark(ink, labels, x, y - slope);
        }
        assertTrue(matches(labels, ink));
        byte[] flat = ink.clone();
        for (int y = 32; y <= 41; y++) Arrays.fill(flat, y*100+49, y*100+60, (byte) 245);
        assertFalse(matches(labels, flat));
        byte[] closed = ink.clone();
        for (int y = 37; y <= 62; y++) Arrays.fill(closed, y*100+56, y*100+60, (byte) 0);
        assertFalse(matches(labels, closed));
        Arrays.fill(ink, 6300, 7100, (byte) 245);
        assertFalse(matches(labels, ink));
    }

    private static boolean matches(byte[] labels, byte[] ink) {
        return OmrScoreInterpreter.brokenNaturalInk(labels, ink, 100, 50, 50, 20);
    }

    private static void mark(byte[] ink, byte[] labels, int x, int y) {
        ink[y*100+x] = 0;
        labels[y*100+x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
    }

    @Test public void faintTailMustLineUpBelowBothCrossbarsInBothImages() {
        byte[] sign = new byte[10000];
        Arrays.fill(sign, (byte) 247);
        for (int x = 46; x <= 57; x++) {
            int slope = (x - 50) / 4;
            for (int y = 39; y <= 43; y++) {
                sign[(y - slope) * 100 + x] = 80;
                sign[(y + 17 - slope) * 100 + x] = 80;
            }
        }
        for (int y = 29; y < 60; y++) sign[y * 100 + 46] = 80;
        var flat = sign.clone();
        for (int y = 71; y < 78; y++) sign[y * 100 + 56] = (byte) 187;
        assertTrue(OmrScoreInterpreter.splitNatural(sign, sign.clone(), 100, 50, 50, 20));
        var shifted = flat.clone();
        for (int y = 71; y < 78; y++) shifted[y * 100 + 53] = (byte) 187;
        var solid = sign.clone();
        Arrays.fill(solid, 4200, 5700, (byte) 80);
        var missing = sign.clone();
        Arrays.fill(missing, 3600, 4600, (byte) 247);
        var rule = flat.clone();
        Arrays.fill(rule, 7100, 7800, (byte) 93);
        for (var other : new byte[][] {flat, shifted, solid, missing, rule}) {
            assertFalse(OmrScoreInterpreter.splitNatural(sign, other, 100, 50, 50, 20));
            assertFalse(OmrScoreInterpreter.splitNatural(other, sign, 100, 50, 50, 20));
        }
    }

    @Test public void sharpHasTwoAdditionalEndsOnOppositeCorners() {
        var sign = new byte[10000];
        Arrays.fill(sign, (byte) 248);
        for (int row = 23; row <= 77; row++) {
            if (row <= 60) sign[row * 100 + 45] = 65;
            if (row >= 40) sign[row * 100 + 56] = 65;
        }
        for (int row = 39; row < 44; row++) {
            Arrays.fill(sign, row * 100 + 45, row * 100 + 57, (byte) 45);
            Arrays.fill(sign, (row + 17) * 100 + 45, (row + 17) * 100 + 57, (byte) 45);
        }
        var sharp = sign.clone();
        for (int row = 23; row <= 77; row++) {
            sharp[row * 100 + 45] = 65;
            if (row < 40) sharp[row * 100 + 56] = 65;
        }
        assertTrue(OmrScoreInterpreter.splitNatural(sharp, sharp.clone(), 100, 50, 50, 20));
        assertTrue(OmrScoreInterpreter.secondPostEnds(sharp, sharp.clone(), 100, 50, 50, 20));
        assertFalse(OmrScoreInterpreter.secondPostEnds(sharp, sign, 100, 50, 50, 20));
        assertFalse(OmrScoreInterpreter.secondPostEnds(sign, sharp, 100, 50, 50, 20));
        for (int row = 23; row <= 39; row++) sharp[row * 100 + 56] = (byte) 248;
        assertFalse(OmrScoreInterpreter.secondPostEnds(sharp, sharp.clone(), 100, 50, 50, 20));
    }

    @Test public void neighbouringStemCannotSupplyAnUnrelatedTail() {
        var sign = new byte[10000];
        Arrays.fill(sign, (byte) 245);
        for (int y = 39; y < 44; y++) {
            Arrays.fill(sign, y * 100 + 46, y * 100 + 57, (byte) 40);
            Arrays.fill(sign, (y + 17) * 100 + 46, (y + 17) * 100 + 57, (byte) 40);
        }
        for (int y = 66; y < 79; y++) sign[y * 100 + 59] = 30;
        assertFalse(OmrScoreInterpreter.splitNatural(sign, sign.clone(), 100, 50, 50, 20));
    }
}
