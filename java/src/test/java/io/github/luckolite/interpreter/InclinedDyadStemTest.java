// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class InclinedDyadStemTest {
    private static final int W = 140, H = 150;

    private static byte[] draw(boolean opponent, boolean separate) {
        byte[] page = new byte[W * H];
        Arrays.fill(page, (byte) 255);
        for (int y = 35; y < 136; y++) {
            int column = 64 + Math.round((y - 80) * .125f);
            for (int x = 42; x < 90; x++) {
                boolean head = Math.hypot((x - column) / 8f, Math.min(Math.abs(y - 80), Math.abs(y - 104)) / 6f) < 1;
                boolean right = y <= 104 && Math.abs(x - column - 7) <= 1 && (!separate || y < 88 || y > 97);
                boolean left = y >= 104 && Math.abs(x - column + 7) <= 1;
                if (head || right || opponent && left) page[y * W + x] = 20;
            }
        }
        return page;
    }

    private static boolean joined(byte[] raw, byte[] gray) {
        return StemAttachmentEvidence.sharedSlopingStem(raw, gray, W, H, 64, 80, 67, 104, 12);
    }

    @Test public void twoIndependentExposuresFollowTheSameShaft() {
        byte[] page = draw(false, false);
        assertTrue(joined(page, page.clone()));
        byte[] shadow = page.clone();
        for (int i = 0; i < shadow.length; i++)
            if ((shadow[i] & 255) == 255) shadow[i] = (byte) 135;
        assertTrue(joined(shadow, page));
        assertTrue(joined(page, shadow));
        assertFalse(joined(page, page));
        assertFalse(joined(page, draw(false, true)));
        assertFalse(joined(draw(false, true), page));
        assertFalse(joined(page, draw(true, false)));
        assertFalse(joined(draw(true, false), page));
    }

    @Test public void inclinedStackRequiresEveryHeadOnTheProvedShaft() {
        byte[] frame = draw(false, false);
        for (int row = 52; row <= 64; row++)
            for (int x = 53; x <= 69; x++)
                if (Math.hypot((x - 61) / 8f, (row - 58) / 6f) < 1) frame[row * W + x] = 20;
        var source = frame.clone();
        assertTrue(StemAttachmentEvidence.slopingStackStem(frame, source, W, H, 61, 58, 64, 80, 67, 104, 12));
        assertFalse(StemAttachmentEvidence.slopingStackStem(frame, source, W, H, 61, 58, 60, 80, 67, 104, 12));
        assertFalse(StemAttachmentEvidence.slopingStackStem(frame, draw(false, true), W, H, 61, 58, 64, 80, 67, 104, 12));
        assertFalse(StemAttachmentEvidence.slopingStackStem(frame, draw(true, false), W, H, 61, 58, 64, 80, 67, 104, 12));
    }
}
