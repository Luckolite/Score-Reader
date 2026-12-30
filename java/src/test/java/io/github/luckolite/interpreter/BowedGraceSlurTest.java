// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class BowedGraceSlurTest {
    private final byte[] ink = new byte[160 * 160];

    private void draw(boolean staff) {
        Arrays.fill(ink, (byte) 245);
        if (staff) Arrays.fill(ink, 76 * 160, 78 * 160, (byte) 10);
        for (int i = 0; i <= 22; i++) {
            double f = i / 22.;
            int y = (int) Math.round(82 - 3 * f + 5 * 4 * f * (1 - f));
            for (int j = 0; j <= 2; j++) ink[(y - j) * 160 + 65 + i] = 20;
        }
    }

    private boolean bowed() {
        return GraceConnectorInk.bowedBelowRule(ink, 160, 160, 80, 80, 67, 96, 14, 135);
    }

    @Test public void risingOpenArcUnderRuling() {
        draw(true);
        assertTrue(bowed());
    }

    @Test public void missingRuleAbstains() {
        draw(false);
        assertFalse(bowed());
    }

    @Test public void actualHollowBodyKeepsItsUpperRim() {
        draw(true);
        for (int x = 65; x <= 87; x++) ink[79 * 160 + x] = 20;
        assertFalse(bowed());
    }

    @Test public void solidHeadRemains() {
        draw(true);
        for (int y = 80; y <= 87; y++) Arrays.fill(ink, y * 160 + 70, y * 160 + 84, (byte) 20);
        assertFalse(bowed());
    }

    @Test public void clippedRegionRemains() {
        draw(true);
        assertFalse(GraceConnectorInk.bowedBelowRule(ink, 160, 160, 8, 80, 5, 24, 14, 135));
    }

    @Test public void expandedMaskNeedsBothStemOwners() throws Exception {
        var p = new GraceSlurHeadTest.Page();
        draw(true);
        for (int y = 70; y < 90; y++)
            for (int x = 48; x < 115; x++)
                if ((ink[y * 160 + x] & 255) < 135) p.pixel(x + 32, y + 70);
        Object h = p.component(94, 105, 119, 145, 156, 112, 150);
        p.heads.add(h);
        assertEquals(java.util.List.of(h), p.rejected(true));
        p.heads.remove(0);
        assertTrue(p.rejected(true).isEmpty());
    }
}
