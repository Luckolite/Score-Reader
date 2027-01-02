// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class TripleFlagFragmentTest {
    private static final int W = 140, H = 120, G = 10;
    private static final class Page {
        final byte[] labels = new byte[W * H], ink = new byte[W * H];
        final List<Object> notes = new ArrayList<>();
        byte[] raw;

        Page() {
            Arrays.fill(ink, (byte) 255);
        }

        void put(int x, int y, byte label) {
            labels[y * W + x] = label;
            ink[y * W + x] = 0;
        }

        void flag(int axis, int end, int count) throws Exception {
            int cx = axis + 5, cy = end - 45;
            for (int x = -5; x <= 5; x++)
                for (int y = -4; y <= 4; y++)
                    if (x * x / 27f + y * y / 18f < 1) put(cx + x, cy + y, OmrMeasurePostProcessor.NOTEHEAD);
            notes.add(IncomingTieGridScenes.make("Component", 70, cx - 5, cx + 5, cy - 4, cy + 4,
                    (float) cx, (float) cy));
            for (int y = cy; y <= end; y++)
                put(axis, y, y < end - 21 ? OmrMeasurePostProcessor.STEM_OR_REST : OmrMeasurePostProcessor.SYMBOL);
            for (int i = 0; i < count; i++)
                for (int dx = 1; dx <= 9; dx++)
                    for (int dy = 2; dy <= 4; dy++)
                        put(axis + dx, end - dx - dy - i * 8, OmrMeasurePostProcessor.SYMBOL);
            raw = ink.clone();
        }

        boolean fragment(int x, int y, int area) throws Exception {
            var head = IncomingTieGridScenes.make("Component", area, x - 3, x + 3, y - 3, y + 3,
                    (float) x, (float) y);
            var method = LedgerSpaceOwnership.class.getDeclaredMethod("tripleFlagFragment",
                    head.getClass(), List.class, List.class, byte[].class, byte[].class, byte[].class,
                    int.class, int.class);
            method.setAccessible(true);
            var staff = new OmrScoreInterpreter.Staff(25f, 65f, G);
            return (boolean) method.invoke(null, head, notes, List.of(staff), labels, ink, raw, W, H);
        }
    }

    @Test
    public void theGapBetweenFlagsNeedsBothShafts() throws Exception {
        var page = new Page();
        page.flag(55, 80, 3);
        assertTrue(page.fragment(60, 60, 22));
        assertFalse(page.fragment(67, 52, 22));
        page.flag(71, 72, 3);
        assertTrue(page.fragment(67, 52, 22));
    }

    @Test
    public void noVetoOnIncompleteEvidenceOrFullHeads() throws Exception {
        var two = new Page();
        two.flag(55, 80, 2);
        assertFalse(two.fragment(60, 60, 22));
        var three = new Page();
        three.flag(55, 80, 3);
        assertFalse(three.fragment(60, 60, 70));
        three.raw = two.raw;
        assertFalse(three.fragment(60, 60, 22));
    }
}
