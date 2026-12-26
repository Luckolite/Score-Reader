// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ShortDownStemRestOwnershipTest {
    private static final int WIDTH = 220, HEIGHT = 220;
    private static final float GAP = 20;

    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final byte[] prepared = new byte[labels.length];
    private final byte[] raw = new byte[labels.length];

    private void point(int x, int y, byte role) {
        int at = y * WIDTH + x;
        labels[at] = role;
        prepared[at] = 75;
        raw[at] = 105;
    }

    private boolean scene(int moveX, int moveY, int variant) {
        Arrays.fill(raw, (byte) 244);
        Arrays.fill(prepared, (byte) 253);
        Arrays.fill(labels, (byte) 0);
        int left = 90 + moveX, y = 110 + moveY;
        for (int dy = -7; dy <= 7; dy++)
            for (int dx = -9; dx <= 9; dx++)
                if (dx * dx * 49 + dy * dy * 81 <= 3969)
                    point(left + 9 + dx, y + dy, OmrMeasurePostProcessor.NOTEHEAD);
        for (int dy = 0; dy <= 40; dy++) {
            if (variant == 1 && dy > 12 && dy < 18) continue;
            int lean = variant == 2 ? Math.round(dy * .26f) : 0;
            int shaft = left + 2 - lean;
            for (int dx = 0; dx < 2; dx++)
                point(shaft + dx, y + dy, OmrMeasurePostProcessor.STEM_OR_REST);
        }
        for (int dy = 20; dy <= 21; dy++)
            for (int x = 44; x <= 170; x++)
                point(x + moveX, y + dy, variant == 3
                        ? OmrMeasurePostProcessor.SYMBOL : OmrMeasurePostProcessor.STAFF);
        if (variant == 4)
            for (int dy = 23; dy <= 38; dy++)
                for (int dx = 0; dx <= 6; dx++) raw[(y + dy) * WIDTH + left + dx] = (byte) 244;
        return FadedUpStemNoteSupport.provesShortDownStemThroughStaff(
                labels, prepared, raw, WIDTH, HEIGHT, left, y - 7, left + 18, y + 7, y, GAP);
    }

    @Test public void aPrintedLeftShaftOwnsItsNoteAtEachPixelPhase() {
        for (int x = -2; x <= 2; x++)
            for (int y = -2; y <= 2; y++) assertTrue(scene(x, y, 0));
    }

    @Test public void brokenAndDiagonalTailsOrOneRasterDoNotProveANote() {
        for (int variant = 1; variant <= 4; variant++) assertFalse("variant " + variant, scene(0, 0, variant));
    }
}
