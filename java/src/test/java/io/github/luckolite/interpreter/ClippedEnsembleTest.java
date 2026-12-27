// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClippedEnsembleTest {
    private static final int W = 1080, H = 900;

    private enum Layout { CUT, INDEPENDENT, EVEN, CONFLICT, MARGIN, TWO_PAIRS, WEAK, MISSING, SEPARATE }

    private static int systems(Layout layout) {
        byte[] labels = new byte[W * H], gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        int[] bars = layout == Layout.EVEN ? new int[] {200, 400, 600, 800, 1000}
                : new int[] {170, 380, 645, 780, 1000};
        for (int i = 0; i < 6; i++) {
            int top = 55 + 123 * i + (layout == Layout.SEPARATE && i >= 4 ? 70 : 0);
            int left = layout == Layout.MARGIN ? 50 : 0;
            for (int line = 0; line < 5; line++)
                for (int x = left; x <= 1000; x++) {
                    int p = (top + line * 10) * W + x;
                    labels[p] = OmrMeasurePostProcessor.STAFF;
                    gray[p] = 0;
                }
            for (int bar : bars) {
                if (layout == Layout.MISSING && i < 2 && bar == 380) continue;
                int x = layout == Layout.CONFLICT && i == 1 && bar == 380 ? 460 : bar;
                boolean link = i == 4 && layout != Layout.INDEPENDENT && (layout != Layout.WEAK || bar < 500)
                        || i == 1 && layout == Layout.TWO_PAIRS;
                for (int y = top; y <= top + (link ? 123 : 40); y++) {
                    labels[y * W + x] = OmrMeasurePostProcessor.STEM_OR_REST;
                    gray[y * W + x] = 0;
                }
            }
        }
        return OmrMeasurePostProcessor.detectSystems(labels, gray, W, H, null).systems().size();
    }

    @Test public void croppedSharedGridWithConnectedAccompaniment() {
        assertEquals(1, systems(Layout.CUT));
    }

    @Test public void independentRowsKeepTheirOwnBars() {
        assertEquals(6, systems(Layout.INDEPENDENT));
    }

    @Test public void ambiguousOrConflictingLayoutsStaySeparate() {
        for (var layout : new Layout[] {Layout.EVEN, Layout.CONFLICT, Layout.MARGIN,
                Layout.TWO_PAIRS, Layout.WEAK, Layout.MISSING, Layout.SEPARATE})
            assertTrue(layout.name(), systems(layout) > 1);
    }
}
