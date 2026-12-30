// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public final class BowedMeasurePitchTest {
    private static final int WIDTH = 400;
    private static final int HEIGHT = 300;
    private static final MeasureRegion BAR = new MeasureRegion(.125f, .875f, .3f, .7f);

    private static float middle(int x) {
        float offset = x - WIDTH / 2;
        return 150 - .08f * offset - .00018f * offset * offset;
    }

    private static byte[] drawing(int rules, int delta) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 240);
        for (int x = 50; x < 350; x++) {
            for (int i = 0; i < rules; i++) {
                int y = Math.round(middle(x) + (i - 2) * 14.5f) + delta;
                for (int row = y - 1; row <= y + 1; row++) ink[row * WIDTH + x] = 37;
            }
        }
        return ink;
    }

    @Test public void followsChangingTiltWhenTheLongRangeEstimateDiverges() {
        var fit = StaffLocalRules.Bend.confirmed(drawing(5, 0), drawing(5, 0), WIDTH, HEIGHT, BAR, 14, 0);
        assertNotNull(fit);
        for (int x = 65; x <= 335; x += 30) {
            float y = middle(x) - 14.5f;
            var frame = fit.pitch(x, y);
            assertNotNull(frame);
            assertEquals(6, Math.round((frame.bottom() - y) * 2 / frame.gap()));
        }
        assertNull(fit.pitch(200, middle(200) + 3.6f));
        assertNull(fit.pitch(182, middle(182) + 44));
    }

    @Test public void rejectsMissingRailsConflictingPlanesAndConsistentTrack() {
        byte[] gray = drawing(5, 0);
        assertNull(StaffLocalRules.Bend.confirmed(gray, drawing(4, 0), WIDTH, HEIGHT, BAR, 14, 0));
        assertNull(StaffLocalRules.Bend.confirmed(gray, drawing(5, 6), WIDTH, HEIGHT, BAR, 14, 0));
        assertNull(StaffLocalRules.Bend.confirmed(gray, gray.clone(), WIDTH, HEIGHT, BAR, 14, -.08f));
    }
}
