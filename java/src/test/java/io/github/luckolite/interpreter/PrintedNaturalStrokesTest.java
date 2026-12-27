// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class PrintedNaturalStrokesTest {
    private static byte[] sign(int gap, boolean bottom, boolean sharp) {
        byte[] pixels = new byte[64 * gap * gap];
        Arrays.fill(pixels, (byte) 255);
        int mid = 4 * gap;
        for (int y = -2 * gap; y <= 2 * gap; y++) {
            for (int x = -4 * gap; x < 4 * gap; x++) {
                boolean left = x == -gap / 4 && (sharp || y <= gap / 2);
                boolean right = x == gap / 4 && (sharp || y >= -gap / 2);
                boolean bar = Math.abs(x) <= gap / 4 && (y < 0 || bottom)
                        && Math.abs(Math.abs(y) - gap / 2) <= gap / 8;
                if (left || right || bar || Math.abs(y) % gap == gap / 2)
                    pixels[(mid + y) * 8 * gap + mid + x] = 0;
            }
        }
        return pixels;
    }

    private static int find(byte[] a, byte[] b, int gap) {
        return PrintedNaturalStrokes.find(a, b, 8 * gap, 8 * gap, 5.5f * gap, 4 * gap, gap);
    }

    @Test public void shadedOriginalStillRequiresTwoOffsetStemsAndBothBars() {
        var prepared = sign(16, true, false);
        for (int paper : new int[] {150, 180, 215}) {
            for (int mode = 0; mode < 3; mode++) {
                var raw = sign(16, mode != 1, mode == 2);
                for (int i = 0; i < raw.length; i++) raw[i] = (byte) (raw[i] == 0 ? 45 : paper);
                assertEquals(mode == 0 ? 64 : -1, find(prepared, raw, 16));
            }
        }
    }

    @Test public void rulesThroughBarsAtDifferentScales() {
        for (int gap : new int[]{8, 16, 24, 32}) {
            byte[] a = sign(gap, true, false);
            assertEquals(4 * gap, find(a, a.clone(), gap));
        }
    }

    @Test public void staffLineAloneCannotCompleteBar() {
        byte[] a = sign(16, false, false);
        assertEquals(-1, find(a, a.clone(), 16));
    }

    @Test public void sharpHasTwoLongStems() {
        byte[] a = sign(16, true, true);
        assertEquals(-1, find(a, a.clone(), 16));
    }

    @Test public void preprocessingCannotInventBar() {
        assertEquals(-1, find(sign(16, true, false), sign(16, false, false), 16));
    }

    @Test public void noIndependentSourceOrInsufficientMargin() {
        byte[] a = sign(16, true, false);
        assertEquals(-1, find(a, a, 16));
        assertEquals(-1, PrintedNaturalStrokes.find(a, a.clone(), 128, 128, 20, 64, 16));
    }

    @Test public void cancellationRequiresAnUnambiguousOriginalAndPreparedCenter() {
        byte[] prepared = sign(16, true, false);
        assertEquals(64, OmrScoreInterpreter.cancellationNaturalCenter(
                prepared, prepared.clone(), 128, 128, 64, 61, 88, 16));
        for (byte[] other : new byte[][] {prepared, sign(16, true, true), sign(16, false, false)}) {
            assertEquals(-1, OmrScoreInterpreter.cancellationNaturalCenter(
                    prepared, other, 128, 128, 64, 61, 88, 16));
        }
    }
}
