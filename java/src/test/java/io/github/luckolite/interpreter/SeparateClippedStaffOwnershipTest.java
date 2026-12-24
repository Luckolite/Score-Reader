// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** The clipped edge may be a separate printed system with its own measure grid. */
public final class SeparateClippedStaffOwnershipTest {
    private static final int WIDTH = 1280;
    private record Page(byte[] gray, byte[] labels, int height, int edgeY, int otherY) {}

    private static void ink(byte[] labels, byte[] gray, int height, int x, int y, int kind, boolean semantic) {
        if (x < 0 || y < 0 || x >= WIDTH || y >= height) return;
        int p = y * WIDTH + x;
        if (semantic) labels[p] = (byte) kind;
        gray[p] = 0;
    }

    private static void staff(byte[] labels, byte[] gray, int height, int top, int gap,
            int left, int right, int[] bars, boolean semantic, boolean barMask) {
        for (int line = 0; line < 5; line++)
            for (int y = top + line * gap - 1; y <= top + line * gap + 1; y++)
                for (int x = left; x <= right; x++) ink(labels, gray, height, x, y, 4, semantic);
        for (int bar : bars)
            for (int y = top; y <= top + 4 * gap; y++)
                for (int x = bar - 1; x <= bar + 1; x++) ink(labels, gray, height, x, y, 1, semantic && barMask);
    }

    private static void head(byte[] labels, byte[] gray, int height, int gap, int x, int y, boolean semantic) {
        int rx = Math.round(gap * .625f), ry = Math.round(gap * .375f);
        for (int dx = -rx; dx <= rx; dx++)
            for (int dy = -ry; dy <= ry; dy++)
                if (dx * dx / (double) (rx * rx) + dy * dy / (double) (ry * ry) <= 1)
                    ink(labels, gray, height, x + dx, y + dy, 2, semantic);
        for (int row = y - Math.round(gap * 2.5f); row <= y; row++) {
            ink(labels, gray, height, x + rx - 1, row, 1, semantic);
            ink(labels, gray, height, x + rx, row, 1, semantic);
        }
    }

    private static Page page(int gap, int crop, boolean upper, String mode) {
        int height = gap * 24;
        int edge = upper ? -crop : height - 4 * gap + crop;
        int other = upper ? edge + 13 * gap : edge - 13 * gap;
        byte[] labels = new byte[WIDTH * height], gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        // The clipped row has a different grid from its neighboring full staff.
        boolean barMask = !mode.startsWith("raw-");
        mode = barMask ? mode : mode.substring(4);
        int[] bars = switch (mode) {
            case "short" -> new int[]{220, 390, 560};
            case "missing-bars" -> new int[]{70, 1210};
            case "head-only" -> new int[0];
            default -> new int[]{70, 425, 790, 1210};
        };
        boolean semantic = !mode.equals("no-mask");
        staff(labels, gray, height, edge, gap, mode.equals("short") ? 220 : 70,
                mode.equals("short") ? 560 : 1210, bars, semantic, barMask);
        staff(labels, gray, height, other, gap, 120, 1150, new int[]{120, 455, 800, 1150}, true, true);
        if (!mode.equals("blank")) head(labels, gray, height, gap, 325, edge + 2 * gap, semantic);
        head(labels, gray, height, gap, 610, other + 2 * gap, true);
        return new Page(gray, labels, height, edge + 2 * gap, other + 2 * gap);
    }

    @Test public void separatelyPrintedEdgeSystemKeepsItsOwnBarGridAndBothStaffsIndexZero() {
        for (boolean upper : new boolean[]{true, false})
            for (int gap : new int[]{12, 16})
                for (int crop : new int[]{2, gap / 2})
                    for (String mode : new String[]{"positive", "raw-positive"}) {
                    var page = page(gap, crop, upper, mode);
                    var measures = OmrMeasurePostProcessor.process(page.labels, page.gray, WIDTH, page.height);
                    assertEquals(6, measures.size());
                    int start = upper ? 0 : 3;
                    // Preserve the clipped row's own 425 and 790 boundaries, distinct from 455 and 800.
                    assertEquals(425, measures.get(start + 1).left() * WIDTH, 1.5 * gap);
                    assertEquals(790, measures.get(start + 2).left() * WIDTH, 1.5 * gap);
                    var notes = OmrScoreInterpreter.analyze(page.labels, page.gray, WIDTH, page.height, measures).notes();
                    assertEquals(2, notes.size());
                    for (int y : new int[]{page.edgeY, page.otherY}) {
                        var match = notes.stream().filter(n -> Math.abs(n.pageY() * page.height - y) < 5).toList();
                        assertEquals(1, match.size());
                        assertEquals(0, match.get(0).staffIndex());
                        assertEquals(1, match.get(0).staffCount());
                        assertEquals(4, match.get(0).staffStep());
                    }
                }
    }

    @Test public void incompleteFragmentsArtworkAndSingleVerticalMarkCannotOwnASeparateSystem() {
        for (boolean upper : new boolean[]{true, false})
            for (String mode : new String[]{"blank", "short", "missing-bars", "head-only", "no-mask",
                    "raw-blank", "raw-short", "raw-missing-bars", "raw-head-only", "raw-no-mask"}) {
                var page = page(16, 8, upper, mode);
                var measures = OmrMeasurePostProcessor.process(page.labels, page.gray, WIDTH, page.height);
                assertEquals(mode, 3, measures.size());
                var staffs = OmrScoreInterpreter.techniqueStaffs(page.labels, page.gray, WIDTH, page.height, measures);
                assertEquals(mode, List.of("0/1"), staffs.stream().map(s -> s.index() + "/" + s.count()).toList());
            }
    }
}
