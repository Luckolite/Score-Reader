// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertNotSame;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PrintedChordGridsTest {
    @Test
    public void suppressesOnlyWeakStaffAndHeadOwnershipOutsidePrintedRulesAtThreeScales() {
        for (int gap : new int[] {8, 13, 19}) {
            var page = new Page(gap);
            page.grid(10, 4, 4, 4);
            page.grid(19, 19, 6, 4);
            page.label(11, 5, OmrMeasurePostProcessor.NOTEHEAD);
            page.label(10, 4, OmrMeasurePostProcessor.STAFF);
            page.label(12, 6, OmrMeasurePostProcessor.CLEF_OR_KEY);
            page.label(20, 20, OmrMeasurePostProcessor.NOTEHEAD);
            byte[] before = page.source.clone();
            var masked = page.suppress();

            assertNotSame(page.labels, masked);
            assertEquals(0, masked[page.index(11, 5)]);
            assertEquals(0, masked[page.index(10, 4)]);
            assertEquals(OmrMeasurePostProcessor.CLEF_OR_KEY, masked[page.index(12, 6)]);
            assertEquals(OmrMeasurePostProcessor.NOTEHEAD, masked[page.index(20, 20)]);
            assertArrayEquals(before, page.source);
        }
    }

    @Test
    public void protectsSmallStavesTablatureAndIncompleteBoxesAboveTheMusicalSystem() {
        var page = new Page(13);
        page.grid(5, 6, 2, 5);
        page.grid(13, 6, 2, 6);
        page.grid(21, 6, 3, 3);
        page.label(5, 6, OmrMeasurePostProcessor.NOTEHEAD);
        page.label(13, 6, OmrMeasurePostProcessor.STAFF);
        page.label(21, 6, OmrMeasurePostProcessor.STAFF);

        assertSame(page.labels, page.suppress());
    }

    @Test public void shadedPaperDoesNotJoinADiagramToItsSurroundings() {
        for (int gap : new int[] {8, 13, 19}) {
            var page = new Page(gap);
            for (int y = 0; y < page.height; y++)
                for (int x = 0; x < page.width; x++)
                    page.source[y * page.width + x] = (byte) (97 + x / gap);
            page.grid(10, 4, 4, 4);
            page.grid(21, 6, 3, 3);
            page.label(11, 5, OmrMeasurePostProcessor.NOTEHEAD);
            page.label(21, 6, OmrMeasurePostProcessor.NOTEHEAD);
            var source = page.source.clone();
            byte[] masked = page.suppress();
            assertEquals(0, masked[page.index(11, 5)]);
            assertEquals(OmrMeasurePostProcessor.NOTEHEAD, masked[page.index(21, 6)]);
            assertArrayEquals(source, page.source);
        }
    }

    @Test public void fingerDotsAbuttingRulesStillNeedBothAxesAndOpenCells() {
        for (int gap : new int[]{10, 14, 20}) {
            for (boolean transpose : new boolean[]{false, true}) {
                for (int lines : new int[]{3, 4}) {
                    var page = new Page(gap);
                    page.grid(10, 4, transpose ? lines : 4, transpose ? 4 : lines);
                    int start = page.index(10, 4);
                    // Two finger marks touch a thin rule, merging their projected ink.
                    for (int i = gap; i <= gap * 1.65; i++) {
                        for (int j = 0; j <= 3 * gap; j++) {
                            if (Math.min(Math.abs(j - gap), Math.abs(j - 2 * gap)) <= .45 * gap)
                                page.source[start + (transpose ? j * page.width + i : i * page.width + j)] = 20;
                        }
                    }
                    page.label(11, 5, OmrMeasurePostProcessor.NOTEHEAD);
                    byte[] result = page.suppress();
                    assertEquals(gap + " rotated " + transpose + " lines " + lines,
                            lines == 4 ? 0 : OmrMeasurePostProcessor.NOTEHEAD, result[page.index(11, 5)]);
                }
            }
        }
    }


    private static final class Page {
        final int gap, width, height;
        final byte[] source, labels;

        Page(int gap) {
            this.gap = gap;
            width = 37 * gap;
            height = 25 * gap;
            source = new byte[width * height];
            labels = new byte[source.length];
            Arrays.fill(source, (byte) 242);
        }

        int index(int x, int y) {
            return y * gap * width + x * gap;
        }

        void label(int x, int y, byte label) {
            labels[index(x, y)] = label;
        }

        void grid(int left, int top, int vertical, int horizontal) {
            int origin = index(left, top), dx = (vertical - 1) * gap, dy = (horizontal - 1) * gap;
            for (int y = 0; y <= dy; y++) {
                for (int x = 0; x <= dx; x++) {
                    if (x % gap < 2 || y % gap < 2) source[origin + y * width + x] = 30;
                }
            }
        }

        byte[] suppress() {
            var staff = new OmrMeasurePostProcessor.StaffRun(11 * gap, 15 * gap, gap,
                    2 * gap, 35 * gap, List.of(2 * gap, 35 * gap), 0);
            var layout = new OmrMeasurePostProcessor.StaffSystems(
                    List.of(new OmrMeasurePostProcessor.SystemRun(staff)), source, width, height);
            return PrintedChordGrids.suppress(labels, source, width, height, layout);
        }
    }
}
