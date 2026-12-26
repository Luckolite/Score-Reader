// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class FlagReturnDotTest {
    private static final int W = 96, H = 96, X = 45, Y = 45;
    private static final NoteArticulationDetector.Anchor HEAD =
            new NoteArticulationDetector.Anchor(X, Y, 7.5f, 0, null, 41, 71, 0, 2);

    private int read(boolean line, boolean broken) {
        byte[] pixels = new byte[W * H], labels = new byte[W * H];
        Arrays.fill(pixels, (byte) 255);
        int p = (Y + 15) * W + X + 1;
        if (line)
            for (int i = -5; i <= 5; i++) pixels[p + i * W + i / 3] = (byte) 182;
        for (int i : new int[] {0, 1, W, W + 1}) {
            pixels[p + i] = 90;
            labels[p + i] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        }
        byte[] raw = pixels.clone();
        if (broken) raw[p - 2 * W] = (byte) 255;
        return NoteArticulationDetector.detect(labels, pixels, W, H, List.of(HEAD), raw)[0]
                & NoteArticulation.STACCATO;
    }

    @Test public void thresholdedMiddleOfAContinuousReturnIsNotDetached() {
        assertEquals(0, read(true, false));
    }

    @Test public void genuineDotAndUnconfirmedContinuationArePreserved() {
        assertEquals(NoteArticulation.STACCATO, read(false, false));
        assertEquals(NoteArticulation.STACCATO, read(true, true));
    }
}
