// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class RuledDownstemTest {
    private static final int W = 300, H = 300, X = 154, Y = 95, STEM = 144;

    private static byte[] page(float tilt) {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 223);
        for (int x = 10; x < W - 10; x++)
            for (int line = 0; line < 5; line++) {
                int middle = Y + 18 + line * 16 + Math.round(tilt * (x - X));
                for (int y = middle - 2; y <= middle + 2; y++) image[y * W + x] = 20;
            }
        for (int row = Y; row <= Y + 59; row++) image[row * W + STEM] = 10;
        return image;
    }

    private static boolean bare(byte[] prepared, byte[] source) {
        return StaffLocalRules.bareRuledDownstem(prepared, source, W, H,
                X, Y, X - 12, X + 12, Y + 102, 16, STEM, Y + 59);
    }

    @Test public void tiltedStaffCanCrossAShaftWithoutAddingSubdivisions() {
        for (float slope : new float[]{-.052f, .078f}) {
            var image = page(slope);
            assertTrue(bare(image, image.clone()));
            assertFalse(bare(image, image));
        }
    }

    @Test public void realSlashOnEitherPlaneSurvives() {
        var image = page(-.052f);
        var marked = image.clone();
        for (int dx = -14; dx <= 14; dx++) {
            int row = Y + 42 - Math.round(dx * .28f);
            for (int d = -2; d <= 2; d++) marked[(row + d) * W + STEM + dx] = 0;
        }
        assertFalse(bare(image, marked));
        assertFalse(bare(marked, image));
    }

    @Test public void terminalBeamAndFlagSurvive() {
        var image = page(.078f);
        for (int reach : new int[]{16, 65}) {
            var beam = image.clone();
            for (int row = Y + 53; row <= Y + 59; row++)
                Arrays.fill(beam, row * W + STEM, row * W + STEM + reach, (byte)0);
            assertFalse(bare(beam, beam.clone()));
        }
    }
}
