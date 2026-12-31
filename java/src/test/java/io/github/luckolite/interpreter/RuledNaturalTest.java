// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RuledNaturalTest {
    private static final int W = 88, H = 92;
    private final byte[] mask = new byte[W*H], gray = new byte[W*H], raw = new byte[W*H];

    public RuledNaturalTest() {
        Arrays.fill(gray, (byte) 246);
        Arrays.fill(raw, (byte) 170);
        ink(25, 26, 27, 56);
        ink(34, 38, 36, 71);
        ink(26, 39, 35, 43);
        ink(26, 52, 35, 56);
        ink(25, 45, 36, 46);
        ink(34, 68, 66, 72);
    }

    private void ink(int x, int y, int right, int bottom) {
        for (; y <= bottom; y++) for (int i = x; i <= right; i++) {
            mask[y*W+i] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            gray[y*W+i] = 23;
            raw[y*W+i] = 52;
        }
    }

    private boolean proved() {
        return BeamOccludedNatural.ruledNatural(mask, gray, raw, W, H, 25, 39, 46, 14);
    }

    @Test public void labelJoinedToBeamStillHasOffsetTips() {
        assertTrue(proved());
        assertFalse(BeamOccludedNatural.ruledNatural(mask, gray, raw, W, H, 25, 39, 39, 14));
        Arrays.fill(raw, (byte) 170);
        assertFalse(proved());
    }

    @Test public void aSharpHasNoOpposingOpenTips() {
        ink(25, 55, 27, 69);
        ink(34, 26, 36, 39);
        assertFalse(proved());
    }

    @Test public void aSolidMaskOrMissingConnectorIsInsufficient() {
        ink(25, 45, 36, 55);
        assertFalse(proved());
        for (int i = 38; i <= 51; i++) Arrays.fill(mask, i*W+28, i*W+34, (byte)0);
        assertFalse(proved());
    }

    @Test public void joinedStemNeedsBothOffsetTipsInEachPlane() {
        byte[] ink = new byte[W*H];
        Arrays.fill(ink, (byte) 215);
        Arrays.fill(mask, (byte) 0);
        for (int y = 30; y <= 70; y++) for (int x = 20; x <= 30; x++) {
            if (x <= 22 && y <= 59 || x >= 28 && y >= 41 || Math.abs(y - 50) <= 9) {
                mask[y*W+x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                ink[y*W+x] = 30;
            }
        }
        assertTrue(BeamOccludedNatural.joinedNatural(mask, ink, ink.clone(), W, H, 20, 35, 50, 15));
        var sharp = ink.clone();
        for (int y = 30; y <= 70; y++)
            Arrays.fill(sharp, y*W+20, y*W+31, (byte) 30);
        assertFalse(BeamOccludedNatural.joinedNatural(mask, ink, sharp, W, H, 20, 35, 50, 15));
        assertFalse(BeamOccludedNatural.joinedNatural(mask, ink, ink.clone(), W, H, 20, 48, 50, 15));
    }
}
