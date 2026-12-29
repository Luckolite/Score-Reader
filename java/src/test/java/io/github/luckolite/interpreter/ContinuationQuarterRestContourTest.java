// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class ContinuationQuarterRestContourTest {
    private static final int WIDTH = 230, HEIGHT = 180;
    private static final int[] CURVE_ROWS = {4, 9, 15, 22, 26, 31, 32, 34, 39, 44};
    private static final int[] HALF_WIDTH = {1, 2, 4, 4, 3, 3, 5, 5, 2, 1};
    private static final int[] CENTER = {3, 4, 4, 3, 2, 1, 0, 0, -2, -3};

    @Test public void recognizesAConnectedQuarterContourAtDifferentFloorsAndScales() throws Exception {
        assertTrue(contour(105, 112, 12, .29f, true, 40));
        assertTrue(contour(125, 134, 18, -.14f, true, 103));
    }

    @Test public void rejectsAContinuousShaftWithABulb() throws Exception {
        assertFalse(contour(105, 112, 12, .29f, false, 40));
        assertFalse(contour(125, 134, 18, -.14f, false, 103));
    }

    private static boolean contour(float center, float floor, float gap, float slope,
            boolean rest, int dark) throws Exception {
        byte[] plane = new byte[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                float local = floor + (x - center) * slope;
                float phase = 12 * (4 + (y - local) / gap);
                float dx = (x - center) * 12 / gap;
                boolean staff = phase >= -1 && phase <= 49
                        && Math.abs(phase - Math.round(phase / 12) * 12) < .8f;
                boolean glyph = rest
                        ? phase >= 4 && phase <= 44
                                && Math.abs(dx - at(phase, CENTER)) <= at(phase, HALF_WIDTH)
                        : phase >= 4 && phase <= 34 && Math.abs(dx - 2) <= 1.4f
                                || (dx * dx / 36 + (phase - 34) * (phase - 34) / 16 <= 1);
                plane[y * WIDTH + x] = (byte) (glyph ? dark : staff ? 90 : 233);
            }
        }
        var track = new StaffPitchTrack(List.of(
                new float[]{10, floor + (10 - center) * slope, gap},
                new float[]{WIDTH - 10, floor + (WIDTH - 10 - center) * slope, gap}));
        var frame = new SelectedMeasureOrigins.PhysicalMember(new Object(), null, gap,
                10, WIDTH - 10, slope, track);
        var test = OmrScoreInterpreter.class.getDeclaredMethod("continuationQuarterContour",
                byte[].class, int.class, int.class, SelectedMeasureOrigins.PhysicalMember.class,
                float.class, float.class);
        test.setAccessible(true);
        return (boolean) test.invoke(null, plane, WIDTH, HEIGHT, frame, center, gap);
    }

    private static float at(float phase, int[] values) {
        for (int i = 1; i < CURVE_ROWS.length; i++) {
            if (phase <= CURVE_ROWS[i]) {
                float t = (phase - CURVE_ROWS[i - 1]) / (CURVE_ROWS[i] - CURVE_ROWS[i - 1]);
                return values[i - 1] + t * (values[i] - values[i - 1]);
            }
        }
        return values[values.length - 1];
    }
}
