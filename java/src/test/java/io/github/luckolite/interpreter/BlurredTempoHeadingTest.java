// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BlurredTempoHeadingTest {
    private static final int W = 420, H = 480;
    private final byte[] ink = new byte[W * H];
    private final MeasureNumberReconciler.NumberToken token =
            new MeasureNumberReconciler.NumberToken(120, 201f / W, 54f / H, 280f / W, 146f / H, 55f / W);

    private void fill(int l, int t, int r, int b, int gray) {
        for (int y = t; y <= b; y++) Arrays.fill(ink, y * W + l, y * W + r + 1, (byte) gray);
    }

    public BlurredTempoHeadingTest() {
        Arrays.fill(ink, (byte) 245);
        fill(168, 104, 179, 114, 74);
        fill(177, 81, 179, 104, 182);
        fill(192, 101, 208, 110, 119);
        fill(192, 101, 208, 103, 104);
        fill(192, 108, 208, 110, 104);
        fill(223, 90, 230, 115, 62);
        fill(237, 90, 268, 115, 74);
    }

    private List<ScoreTempoChange> read(String text) {
        var word = new PlayingTechniqueDetector.Word(text, token.annotationLeft(), token.top(),
                token.right(), token.bottom());
        return TempoChangeDetector.detectWithWords(List.of(token), List.of(word), ink, W, H,
                List.of(new MeasureRegion(.13f, .92f, .3f, .62f)));
    }

    @Test public void paddedOcrWithFusedBarsStillRequiresTheBeatStem() {
        assertEquals(-1, TempoEquationInk.equalsSignLeft(token, ink, W, H));
        var result = read("Vivace=120");
        assertEquals(1, result.size());
        assertEquals(120, result.get(0).bpm(), .001);
        assertEquals(0, result.get(0).measureIndex());
        assertEquals(0, result.get(0).positionInMeasure(), .001);
        fill(177, 81, 179, 103, 245);
        assertTrue(read("Vivace=120").isEmpty());
    }

    @Test public void textAndTwoDarkRidgesMustAgree() {
        assertTrue(read("Vivace 120").isEmpty());
        assertTrue(read("Vivace=125").isEmpty());
        fill(192, 101, 208, 110, 104);
        assertTrue(read("Vivace=120").isEmpty());
    }
}
