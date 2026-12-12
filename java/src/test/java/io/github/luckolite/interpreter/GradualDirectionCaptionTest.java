// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class GradualDirectionCaptionTest {
    @Test
    public void gradualQualifierKeepsTheDirectionTokenBounds() {
        int width = 400, height = 200;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        for (int y = 100; y < 110; y++)
            Arrays.fill(gray, y * width + 100, y * width + 180, (byte) 0);
        var token = new PlayingTechniqueDetector.Word("cresc.", .25f, .5f, .45f, .55f);
        var qualified = new PlayingTechniqueDetector.Word("cresc. poco a poco", .25f, .5f, .45f, .55f);
        assertEquals(List.of(qualified),
                ScoreDynamicsDetector.ocrWords("mf cresc. poco a poco", token, gray, width, height));
        assertEquals(-1, ScoreDynamicsDetector.textDirection("dim. poco a poco"));
        assertEquals(0, ScoreDynamicsDetector.textDirection("mf cresc. poco a poco"));
        assertEquals(List.of(token), ScoreDynamicsDetector.ocrWords(
                "cresc. poco a poco after the verse", token, gray, width, height));
    }
}
