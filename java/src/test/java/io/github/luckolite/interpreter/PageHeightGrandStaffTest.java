// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class PageHeightGrandStaffTest {
    private static final int W = 920, H = 1700, TOP = 138, BOTTOM = 1485, GAP = 12;
    private static final int[] UPPER_BARS = {65,257,442,625,856};
    private static final int[] LOWER_BARS = {65,257,625,856};

    private record Raster(byte[] gray, List<MeasureRegion> measures) {}

    private static Raster printed(int... connectors) {
        byte[] gray = new byte[W * H], labels = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int top : new int[]{TOP,BOTTOM}) {
            for (int line = 0; line < 5; line++)
                for (int x = 65; x <= 856; x++) {
                    int at = (top + line * GAP) * W + x;
                    gray[at] = 0;
                    labels[at] = OmrMeasurePostProcessor.STAFF;
                }
            int[] cuts = top == TOP ? UPPER_BARS : LOWER_BARS;
            for (int x : cuts)
                for (int y = top; y <= top + 4 * GAP; y++) {
                    int at = y * W + x;
                    gray[at] = 0;
                    labels[at] = OmrMeasurePostProcessor.STEM_OR_REST;
                }
        }
        for (int x : connectors)
            for (int y = TOP + 4 * GAP; y <= BOTTOM; y++) gray[y * W + x] = 0;
        return new Raster(gray, OmrMeasurePostProcessor.process(labels, gray, W, H));
    }

    @Test
    public void twoFullHeightRulesUnifyTheFramesAndKeepAnIndependentBar() {
        var page = printed(257,625);
        assertEquals(4, page.measures.size());
        assertTrue(page.measures.stream().allMatch(bar -> bar.bottom() - bar.top() > .7f));
        assertTrue(page.measures.get(1).right() * W < 442);
        assertTrue(page.measures.get(2).left() * W > 442);
    }

    @Test
    public void alignedStavesAndOneSharedRuleAreInsufficient() {
        var page = printed(65,257);
        assertEquals(7, page.measures.size());
        assertTrue(page.measures.stream().noneMatch(bar -> bar.bottom() - bar.top() > .7f));
    }

    private static PlayingTechniqueDetector.Word number(byte[] gray, int x, String text) {
        for (int y = 98; y < 119; y++)
            for (int u = 0; u < 15; u++)
                if (u == 1 || u == 9 || y == 102 && u < 13 || y >= 116 && u < 5)
                    gray[y * W + x + u] = 0;
        return new PlayingTechniqueDetector.Word(text, x / (float) W, 97f / H,
                (x+16f) / W, 120f / H);
    }

    @Test
    public void aLaterAlignedBarNumberCorroboratesThePageStart() {
        var page = printed(257,625);
        var lead = number(page.gray, 22, "17");
        var later = number(page.gray, 244, "18");
        assertEquals(17, TitledOpeningSourcePolicy.firstMeasureAfterTitledOpening(
                0,List.of(lead,later),page.gray,W,H,page.measures,List.of()));
        assertEquals(0, TitledOpeningSourcePolicy.firstMeasureAfterTitledOpening(
                0,List.of(lead),page.gray,W,H,page.measures,List.of()));
        assertEquals(0, TitledOpeningSourcePolicy.firstMeasureAfterTitledOpening(
                0,List.of(lead,number(page.gray,244,"24")),page.gray,W,H,page.measures,List.of()));
        assertEquals(21, TitledOpeningSourcePolicy.firstMeasureAfterTitledOpening(
                21,List.of(lead,later),page.gray,W,H,page.measures,List.of()));
    }
}
