// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNull;

public final class DisplacedOpeningDividerTest {
    private static final int WIDTH = 710, HEIGHT = 420, GAP = 11, X = 383;
    private static final int LEFT = 90, RIGHT = 575;

    @Test public void recoversAFiniteRuleWithTheLocalStaffPhase() throws Exception {
        var recovered = divider(SourceCase.BARLINE);
        assertTrue(recovered != null && Math.abs(recovered - X) <= 2);
    }

    @Test public void rejectsAnExtendedShaftAndUncorroboratedRaster() throws Exception {
        assertNull(divider(SourceCase.DOWNSTEM));
        assertNull(divider(SourceCase.CORRECTION_ONLY));
    }

    @Test public void doesNotSelectBetweenTwoIndependentAxes() throws Exception {
        assertNull(divider(SourceCase.TWO_RULES));
    }

    private enum SourceCase { BARLINE, DOWNSTEM, CORRECTION_ONLY, TWO_RULES }

    private static Integer divider(SourceCase kind) throws Exception {
        byte[] source = new byte[WIDTH * HEIGHT];
        Arrays.fill(source, (byte) 238);
        for (int x = LEFT; x <= RIGHT; x++) {
            for (int line = 0; line < 5; line++) {
                int y = floor(x) - line * GAP;
                source[y * WIDTH + x] = 88;
                source[(y + 1) * WIDTH + x] = 88;
            }
        }
        if (kind != SourceCase.CORRECTION_ONLY) shaft(source, X, kind == SourceCase.DOWNSTEM);
        if (kind == SourceCase.TWO_RULES) shaft(source, X + 95, false);
        byte[] prepared = source.clone();
        if (kind == SourceCase.CORRECTION_ONLY) shaft(prepared, X, false);
        var staff = new OmrMeasurePostProcessor.StaffRun(216, 260, GAP, LEFT, RIGHT,
                List.of(LEFT, RIGHT), .04f);
        var recovery = OmrMeasurePostProcessor.class.getDeclaredMethod("findDisplacedOpeningAxis",
                OmrMeasurePostProcessor.StaffRun.class, byte[].class, byte[].class,
                int.class, int.class, int.class, int.class);
        recovery.setAccessible(true);
        var found = recovery.invoke(null, staff, prepared, source, WIDTH, HEIGHT, LEFT, RIGHT);
        if (found == null) return null;
        var column = found.getClass().getDeclaredMethod("x");
        column.setAccessible(true);
        return (int) column.invoke(found);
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
