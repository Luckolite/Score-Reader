// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class CommonTimeFlagTest {
    private static int count(boolean head, boolean stem) {
        var page = new HeaderSymbolNormalizationTest.Page(false, true);
        if (head) {
            for (int y = 52; y <= 65; y++)
                for (int x = 114; x <= 134; x++) {
                    page.gray[y * page.w + x] = 0;
                    page.labels[y * page.w + x] = OmrMeasurePostProcessor.NOTEHEAD;
                }
        }
        if (stem) {
            for (int y = 66; y <= 95; y++) {
                page.gray[y * page.w + 114] = 0;
                page.labels[y * page.w + 114] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }
        return CommonTimeMeter.candidates(page.labels, page.gray, page.w, page.h, 80, 16, 0).size();
    }

    @Test public void descendingFlagWithHeadAboveStaffDoesNotSetTheMeter() {
        assertEquals(0, count(true, true));
    }

    @Test public void headOrStrokeAloneCannotVetoCommonTime() {
        assertEquals(1, count(false, false));
        assertEquals(1, count(true, false));
        assertEquals(1, count(false, true));
    }
}
