// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OpeningPostTest {
    private static final int W = 240, H = 200;
    private static final PlayingTechniqueDetector.Staff STAFF =
            new PlayingTechniqueDetector.Staff(70, 134, 16, 1, 3);

    private static byte[] image() {
        var plane = new byte[W * H];
        Arrays.fill(plane, (byte) 255);
        for (int y = 70; y <= 134; y++) {
            Arrays.fill(plane, y * W + 100, y * W + 110, (byte) 0);
            Arrays.fill(plane, y * W + 118, y * W + 121, (byte) 0);
        }
        for (int y : new int[]{94, 110}) for (int dy = -3; dy <= 3; dy++)
            Arrays.fill(plane, (y + dy) * W + 133, (y + dy) * W + 140, (byte) 0);
        return plane;
    }

    private static boolean post(byte[] a, byte[] b) {
        return RepeatBarlineNoteAliases.forwardPost(a, b, W, H, STAFF, 99, 111, 105, 94);
    }

    @Test public void raggedMaskOverHeavyOpeningStroke() {
        assertTrue(post(image(), image()));
    }

    @Test public void requireBothDotsAndNoHeadInBothPlanes() {
        var raw = image();
        for (int y = 107; y <= 113; y++)
            Arrays.fill(raw, y * W + 133, y * W + 140, (byte) 255);
        assertFalse(post(image(), raw));
        raw = image();
        for (int y = 89; y <= 99; y++)
            Arrays.fill(raw, y * W + 89, y * W + 102, (byte) 0);
        assertFalse(post(raw, image()));
    }
}
