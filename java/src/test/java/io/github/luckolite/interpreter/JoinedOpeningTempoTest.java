// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class JoinedOpeningTempoTest {
    private static final int W = 300, H = 200;
    private static void rect(byte[] ink, int l, int t, int r, int b) {
        for (int y = t; y <= b; y++) Arrays.fill(ink, y * W + l, y * W + r + 1, (byte) 0);
    }

    private static byte[] print() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        rect(ink, 80, 30, 82, 60);
        rect(ink, 69, 56, 81, 64);
        for (int y = 59; y <= 61; y++) Arrays.fill(ink, y * W + 72, y * W + 79, (byte) 255);
        rect(ink, 100, 50, 111, 51);
        rect(ink, 100, 56, 111, 57);
        for (int x : new int[]{120, 136}) {
            rect(ink, x, 39, x + 15, 43);
            rect(ink, x, 44, x + 2, 46);
            for (int i = 3; i < 24; i++) {
                int a = x + 13 - i / 3;
                rect(ink, a, 41 + i, a + 3, 41 + i);
            }
        }
        return ink;
    }

    private static List<ScoreTempoChange> detect(byte[] ink) {
        return TempoChangeDetector.detectWithWords(List.of(), List.of(), ink, W, H,
                List.of(new MeasureRegion(.2f, .9f, .43f, .8f)));
    }

    @Test public void touchingDigitsNeedAnIndependentBeatAndTwoEqualsRules() {
        var ink = print();
        assertEquals(List.of(new ScoreTempoChange(0, 0, 154, 2)), detect(ink));
        for (int y = 50; y <= 51; y++) Arrays.fill(ink, y * W + 100, y * W + 112, (byte) 255);
        assertTrue(detect(ink).isEmpty());
        ink = print();
        for (int y = 30; y <= 64; y++) Arrays.fill(ink, y * W + 69, y * W + 83, (byte) 255);
        assertTrue(detect(ink).isEmpty());
    }

    @Test public void separatedDigitsMayExtendBeyondAPickupButRequireABeat() {
        var ink = print();
        for (int y = 39; y < 66; y++) {
            System.arraycopy(ink, y * W + 136, ink, y * W + 140, 16);
            Arrays.fill(ink, y * W + 136, y * W + 140, (byte) 255);
        }
        var pickup = List.of(new MeasureRegion(.2f, .36f, .43f, .8f));
        assertEquals(List.of(new ScoreTempoChange(0, 0, 154, 2)),
                TempoChangeDetector.detectWithWords(List.of(), List.of(), ink, W, H, pickup));
        for (int y = 30; y <= 64; y++) Arrays.fill(ink, y * W + 69, y * W + 83, (byte) 255);
        assertTrue(TempoChangeDetector.detectWithWords(List.of(), List.of(), ink, W, H, pickup).isEmpty());
    }
}
