// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

public final class CurvedStaffSlurRulesTest {
    private static final int WIDTH = 1600, HEIGHT = 340, GAP = 16;
    private static final PlayingTechniqueDetector.Staff STAFF =
            new PlayingTechniqueDetector.Staff(96, 160, GAP, 0, 1);

    private static float floor(int x) {
        float t = (x - 800) / 600f;
        return 158 + 21 * t * t;
    }

    private static List<float[]> hints() {
        var points = new ArrayList<float[]>();
        for (int x = 200; x <= 1400; x += 75) points.add(new float[]{x, floor(x)});
        return points;
    }

    private static byte[] ruled(int lines, boolean broken) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 248);
        for (int x = 160; x < WIDTH - 160; x++) {
            int bottom = Math.round(floor(x));
            for (int i = 0; i < lines; i++) {
                if (broken && i == 2 && x >= 675 && x < 925) continue;
                int index = (bottom - i * GAP) * WIDTH + x;
                gray[index] = 30;
                gray[index + WIDTH] = 65;
            }
        }
        return gray;
    }

    @Test
    public void followsBowedStaffWithoutSpendingTheNextRowsBudget() {
        var gray = ruled(5, false);
        var page = new WholeStaffSlurRules.Page(gray, WIDTH, HEIGHT, 5_000_000, 1_000_000);
        var phase = page.proveSoundingNotes(STAFF, hints());
        assertNotNull(phase);
        assertTrue(page.finish());
        for (int x = 200; x <= 1400; x += 10) {
            assertTrue(phase.track().verifiedAt(x));
            assertEquals(floor(x), phase.track().at(x)[0], 1.5f);
        }
        assertFalse(phase.track().verifiedAt(160));
        assertFalse(phase.track().verifiedAt(1440));
    }

    @Test
    public void notesCannotReplaceMissingInkOrResolveCompetingLines() {
        for (var gray : List.of(ruled(0, false), ruled(4, false), ruled(5, true), ruled(6, false))) {
            var page = new WholeStaffSlurRules.Page(gray, WIDTH, HEIGHT);
            assertNull(page.proveSoundingNotes(STAFF, hints()));
            assertTrue(page.finish());
        }
    }

    @Test
    public void localProofStillRequiresTheOriginalPixelsAndBudget() {
        var gray = ruled(5, false);
        var limited = new WholeStaffSlurRules.Page(gray, WIDTH, HEIGHT, gray.length, 1_000_000);
        assertNull(limited.proveSoundingNotes(STAFF, hints()));
        assertFalse(limited.finish());
        var changed = new WholeStaffSlurRules.Page(gray, WIDTH, HEIGHT);
        assertNotNull(changed.proveSoundingNotes(STAFF, hints()));
        gray[0]++;
        assertFalse(changed.finish());
    }
}
