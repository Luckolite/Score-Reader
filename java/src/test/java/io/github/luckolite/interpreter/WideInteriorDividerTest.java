// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertTrue;

public final class WideInteriorDividerTest {
    private static final int WIDTH = 710, HEIGHT = 420, GAP = 11, X = 383;
    private static final int LEFT = 90, RIGHT = 575;

    @Test public void insertsOneOwnedAxisOnlyInAnOversizedInteriorInterval() throws Exception {
        var original = List.of(90, 164, 239, 568, 635, 700);
        var recovered = divisions(original, false, false);
        assertTrue(recovered.size() == original.size() + 1);
        assertTrue(original.stream().allMatch(recovered::contains));
        assertTrue(Math.abs(recovered.get(3) - X) <= 2);
    }

    @Test public void ordinaryWidthAndAnUnboundedStemStayUnchanged() throws Exception {
        var narrow = List.of(90, 178, 277, 469, 565, 648);
        assertTrue(narrow.equals(divisions(narrow, false, false)));
        var wide = List.of(90, 164, 239, 568, 635, 700);
        assertTrue(wide.equals(divisions(wide, true, false)));
        assertTrue(wide.equals(divisions(wide, false, true)));
    }

    @Test public void twoUnclassifiedRulesRequireBothImagesAndNoAttachedHeads() {
        int w = 540, h = 120, gap = 12;
        byte[] raw = new byte[w * h], labels = new byte[w * h];
        Arrays.fill(raw, (byte) 250);
        for (int row = 30; row <= 78; row += gap)
            Arrays.fill(raw, row * w, (row + 1) * w, (byte) 70);
        for (int row = 30; row <= 78; row++)
            for (int x : new int[]{182, 284}) raw[row * w + x] = 30;
        byte[] clean = raw.clone();
        var staff = new OmrMeasurePostProcessor.StaffRun(30, 78, gap, 0, 530,
                List.of(0, 80, 386, 470, 530), 0f);
        var cuts = new java.util.ArrayList<Integer>();
        OmrMeasurePostProcessor.recoverRepeatedRules(cuts, staff, labels, clean, raw, w, h, 80, 386, 100);
        org.junit.Assert.assertEquals(List.of(182, 284), cuts);
        cuts.clear();
        for (int y = 40; y < 65; y++) clean[y * w + 182] = (byte) 250;
        OmrMeasurePostProcessor.recoverRepeatedRules(cuts, staff, labels, clean, raw, w, h, 80, 386, 100);
        assertTrue(cuts.isEmpty());
        for (int y = 62; y < 70; y++) Arrays.fill(labels, y * w + 284, y * w + 292, (byte) 2);
        OmrMeasurePostProcessor.recoverRepeatedRules(cuts, staff, labels, raw.clone(), raw, w, h, 80, 386, 100);
        assertTrue(cuts.isEmpty());
    }

    private static List<Integer> divisions(List<Integer> cuts, boolean stem, boolean onePlane) throws Exception {
        byte[] source = new byte[WIDTH * HEIGHT];
        Arrays.fill(source, (byte) 238);
        for (int x = LEFT; x < WIDTH - 5; x++) {
            for (int line = 0; line < 5; line++) {
                int y = floor(x) - line * GAP;
                source[y * WIDTH + x] = 88;
                source[(y + 1) * WIDTH + x] = 88;
            }
        }
        if (!onePlane) shaft(source, X, stem);
        byte[] prepared = source.clone();
        if (onePlane) shaft(prepared, X, false);
        var staff = new OmrMeasurePostProcessor.StaffRun(216,260,GAP,cuts.get(0),
                cuts.get(cuts.size()-1),cuts,.04f);
        var system = new OmrMeasurePostProcessor.SystemRun(staff);
        var recovery = OmrMeasurePostProcessor.class.getDeclaredMethod("recoverWideInteriorDividers",
                List.class,byte[].class,byte[].class,byte[].class,int.class,int.class);
        recovery.setAccessible(true);
        recovery.invoke(null,List.of(system),new byte[WIDTH * HEIGHT],prepared,source,WIDTH,HEIGHT);
        return system.boundaries;
    }

    private static int floor(int x) {
        return Math.round(275 + .085f * (x - X));
    }

    private static void shaft(byte[] image, int x, boolean stem) {
        int top = floor(x) - 4 * GAP, end = floor(x) + (stem ? GAP : 0);
        for (int y = top; y <= end; y++) {
            image[y * WIDTH + x] = 31;
            image[y * WIDTH + x + 1] = 31;
        }
        if (stem)
            for (int y = top - 4; y <= top + 4; y++)
                for (int dx = 1; dx <= 12; dx++) image[y * WIDTH + x + dx] = 38;
    }
}
