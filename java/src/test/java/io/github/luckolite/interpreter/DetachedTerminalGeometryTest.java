// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class DetachedTerminalGeometryTest {
    private static final int W = 800, H = 560, LEFT = 72, CLOSE = 600;
    private static final int GAP = 10, FALSE_END = 668;
    private static final int[] TOPS = {38, 199, 360};

    private record Fixture(byte[] labels, byte[] original, byte[] prepared,
            OmrMeasurePostProcessor.StaffSystems expected,
            OmrMeasurePostProcessor.StaffSystems provisional) {}

    @Test
    public void sourceRecoversTheThreeProvedClosingBars() {
        var input = fixture();
        var origins = new SelectedMeasureOrigins();
        var selected = OmrMeasurePostProcessor.sourceForDetachedTails(
                input.provisional(), input.labels(), input.original(), origins);
        assertNotNull(selected);
        assertEquals(bounds(input.expected()), bounds(selected));
        assertEquals(9, selected.measures(input.labels(), origins).size());
        org.junit.Assert.assertFalse(origins.incomplete());
    }

    @Test
    public void sourceNeverOverridesAnAttackOrConnectedStaffRailsInAnExtension() {
        var input = fixture();
        byte[] labels = input.labels().clone();
        int noteY = TOPS[1] + GAP * 2;
        for (int y = noteY - 2; y <= noteY + 2; y++)
            Arrays.fill(labels, y * W + CLOSE + 30, y * W + CLOSE + 36, OmrMeasurePostProcessor.NOTEHEAD);
        assertNull(OmrMeasurePostProcessor.sourceForDetachedTails(input.provisional(), labels, input.original(), null));

        // The original page may be faded. Keep an extension witnessed by continuous prepared rails.
        for (int line = 0; line < 5; line++) {
            int y = TOPS[1] + line * GAP;
            Arrays.fill(input.prepared(), y * W + CLOSE + 1, y * W + FALSE_END + 1, (byte) 54);
        }
        assertNull(OmrMeasurePostProcessor.sourceForDetachedTails(
                input.provisional(), input.labels(), input.original(), null));
    }

    private static Fixture fixture() {
        byte[] labels = new byte[W * H], original = new byte[W * H];
        Arrays.fill(original, (byte) 245);
        for (int top : TOPS) {
            for (int staff : new int[] {top, top + 75}) {
                for (int line = 0; line < 5; line++) {
                    int y = staff + line * GAP;
                    Arrays.fill(original, y * W + LEFT, y * W + CLOSE + 1, (byte) 54);
                    Arrays.fill(labels, y * W + LEFT, y * W + CLOSE + 1, OmrMeasurePostProcessor.STAFF);
                }
                for (int x : new int[] {120, 290, 490}) {
                    int row = (staff + 20) * W + x;
                    for (int dy = -2; dy <= 2; dy++) {
                        Arrays.fill(original, row + dy * W, row + dy * W + 7, (byte) 30);
                        Arrays.fill(labels, row + dy * W, row + dy * W + 7, OmrMeasurePostProcessor.NOTEHEAD);
                    }
                }
            }
            for (int x : new int[] {LEFT, 228, 407, CLOSE}) {
                for (int y = top; y <= top + 115; y++) {
                    original[y * W + x] = original[y * W + x + 1] = 45;
                    labels[y * W + x] = labels[y * W + x + 1] = OmrMeasurePostProcessor.STEM_OR_REST;
                }
            }
        }
        var source = OmrMeasurePostProcessor.detectSystems(labels, original, W, H, null);
        assertEquals(3, source.systems().size());
        byte[] prepared = original.clone();
        var proposed = OmrMeasurePostProcessor.detectSystems(labels, prepared, W, H, null);
        for (var row : proposed.systems()) {
            var cuts = new ArrayList<>(row.boundaries);
            cuts.add(FALSE_END);
            row.boundaries = List.copyOf(cuts);
        }
        return new Fixture(labels, original, prepared, source, proposed);
    }

    private static List<List<Integer>> bounds(OmrMeasurePostProcessor.StaffSystems rows) {
        return rows.systems().stream().map(row -> row.boundaries).toList();
    }
}
