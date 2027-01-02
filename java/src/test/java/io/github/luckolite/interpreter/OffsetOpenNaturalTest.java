// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class OffsetOpenNaturalTest {
    private final byte[] labels = new byte[96 * 96], gray = new byte[96 * 96];

    private boolean owned(byte[] original) {
        return AccidentalOwnership.maskedChordSeam(labels, gray, original, 96, 96,
                46, 49, 20, 44, 16);
    }

    @Test public void misclassifiedUpperShaftMustContinueOnSameAxis() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 20; y < 80; y++) {
            int p = y * 96 + 48;
            gray[p] = (byte) 143;
            labels[p] = y < 40 ? OmrMeasurePostProcessor.CLEF_OR_KEY : OmrMeasurePostProcessor.STEM_OR_REST;
        }
        assertTrue(owned(gray.clone()));
        var faded = gray.clone();
        for (int y = 25; y < 39; y++) faded[y * 96 + 48] = (byte) 255;
        assertFalse(owned(faded));
        for (int y = 55; y < 80; y++) {
            labels[y * 96 + 48] = 0;
            labels[y * 96 + 52] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        assertFalse(owned(gray.clone()));
    }
}
