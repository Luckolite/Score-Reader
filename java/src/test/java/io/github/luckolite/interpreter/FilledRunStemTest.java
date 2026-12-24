// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import java.util.Arrays;
import org.junit.Test;

public class FilledRunStemTest {
    private static final int W = 96, MID = W / 2;
    private final byte[] labels = new byte[W * W];
    private final byte[] gray = new byte[W * W];

    public FilledRunStemTest() {
        Arrays.fill(gray, (byte) 255);
        for (int y = MID - 5; y <= MID + 5; y++)
            Arrays.fill(gray, y * W + MID - 6, y * W + MID + 7, (byte) 20);
    }

    private void stem(int sign) {
        for (int j = 0; j < 26; j++) {
            int index = (MID + sign * j) * W + MID - sign * 8;
            labels[index] = OmrMeasurePostProcessor.STEM_OR_REST;
            gray[index] = 0;
        }
    }

    private boolean accepts() {
        return OmrScoreInterpreter.filledRunStem(labels, gray, W, W, MID, MID, 16);
    }

    @Test public void requiresOneSupportedStem() {
        assertFalse(accepts());
        stem(-1);
        assertTrue(accepts());
        stem(1);
        assertFalse(accepts());
    }

    @Test public void rejectsHollowCounter() {
        stem(1);
        assertTrue(accepts());
        for (int y = MID - 2; y <= MID + 2; y++)
            Arrays.fill(gray, y * W + MID - 3, y * W + MID + 4, (byte) 255);
        assertFalse(accepts());
    }

    @Test public void ignoresUnsupportedMaskAndClipping() {
        stem(1);
        Arrays.fill(gray, (MID + 6) * W, gray.length, (byte) 255);
        assertFalse(accepts());
        assertFalse(OmrScoreInterpreter.filledRunStem(labels, gray, W, W, 2, MID, 16));
    }
}
