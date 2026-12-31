// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PaleHangingPlateTest {
    private static final int W = 400, H = 260;
    private static final SixteenthRestDetector.Staff STAFF = new SixteenthRestDetector.Staff(60, 140, 20, 0, 2);

    private static byte[] scene(boolean support, int offset) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int k = 0; k < 5; k++) {
            if (!support && k == 1) continue;
            for (int y = 60 + k * 20; y <= 62 + k * 20; y++)
                Arrays.fill(gray, y * W + 20, y * W + 380, (byte) 204);
        }
        for (int y = 82 + offset; y < 92 + offset; y++)
            Arrays.fill(gray, y * W + 185, y * W + 215, (byte) 38);
        return gray;
    }

    private static boolean full(byte[] gray, ScoreNoteEvent... notes) {
        return WholeRestClassifier.detect(gray, W, H, List.of(new MeasureRegion(.1f, .9f, .1f, .9f)),
                List.of(STAFF), List.of(notes), List.of()).stream()
                .anyMatch(d -> d.status() == WholeRestClassifier.Status.PROVED_FULL);
    }

    @Test public void weakStaffCanSupportAStrongHangingRest() {
        assertTrue(full(scene(true, 0)));
        assertFalse(full(scene(false, 0)));
        assertFalse(full(scene(true, 9)));
    }

    @Test public void independentInkAndActiveLaneVetoFullBarSilence() {
        byte[] gray = scene(true, 0);
        assertFalse(full(gray, new ScoreNoteEvent(0, .2f, 1, 0, 2, .5f, false, 0, 1)));
        for (int y = 87; y <= 91; y++) Arrays.fill(gray, y * W + 227, y * W + 232, (byte) 180);
        assertFalse(full(gray));
    }
}
