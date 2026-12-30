// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class DetachedRepeatTest {
    private static final int W = 230, H = 380;
    private static final List<PlayingTechniqueDetector.Staff> STAVES = List.of(
            new PlayingTechniqueDetector.Staff(30, 94, 16, 0, 3),
            new PlayingTechniqueDetector.Staff(170, 234, 16, 1, 3),
            new PlayingTechniqueDetector.Staff(290, 354, 16, 2, 3));

    private static byte[] page(int paper) {
        var pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) paper);
        for (int y = 170; y <= 354; y++) {
            Arrays.fill(pixels, y * W + 100, y * W + 104, (byte) 12);
            Arrays.fill(pixels, y * W + 111, y * W + 121, (byte) 12);
        }
        for (int y : new int[]{194, 210, 314, 330}) {
            for (int i = y - 3; i <= y + 3; i++)
                Arrays.fill(pixels, i * W + 86, i * W + 93, (byte) 12);
        }
        return pixels;
    }

    private static boolean alias(byte[] prepared, byte[] raw) {
        return RepeatBarlineNoteAliases.pairedRuleHead(STAVES,
                new MeasureRegion(.5f, .95f, 0, 1), prepared, raw, W, H, 111, 121, 116, 194, 115);
    }

    @Test public void repeatOnLowerPairCanStopBeforeAnIndependentStaff() {
        assertTrue(alias(page(255), page(121)));
        assertFalse(alias(page(255), page(25)));
    }

    @Test public void requireBothDotsAndRejectAnAttachedHeadOnEitherPlane() {
        for (int paper : new int[]{121, 255}) {
            var missing = page(paper);
            var joined = page(paper);
            for (int y = 191; y <= 197; y++) {
                Arrays.fill(missing, y * W + 86, y * W + 93, (byte) paper);
                Arrays.fill(joined, y * W + 121, y * W + 131, (byte) 12);
            }
            for (byte[] invalid : List.of(missing, joined))
                assertFalse(paper == 121 ? alias(page(255), invalid) : alias(invalid, page(121)));
        }
    }
}
