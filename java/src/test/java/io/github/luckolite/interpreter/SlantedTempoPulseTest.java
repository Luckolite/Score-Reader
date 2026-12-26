// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SlantedTempoPulseTest {
    private static double unit(int scale, int tilt, boolean dotted, boolean broken, int threshold) {
        int w = 140*scale, h = 100*scale;
        byte[] page = new byte[w*h];
        Arrays.fill(page, (byte) 255);
        for (int y = 20*scale; y < 62*scale; y++) {
            for (int x = 40*scale; x < 59*scale; x++) {
                double dx = (x+.5)/scale-49.5;
                double dy = (y+.5)/scale-54;
                boolean cavity = tilt != 0 && dx*dx/45 + Math.pow(dy+tilt*dx*.52, 2)/15 < 1;
                if (y >= 46*scale && !cavity && !(broken && dx < 0 && Math.abs(dy) <= 1)
                        || x >= 57*scale && y < 49*scale) page[y*w+x] = 30;
            }
        }
        if (dotted)
            for (int y = 53*scale; y < 56*scale; y++)
                Arrays.fill(page, y*w+64*scale, y*w+67*scale, (byte) 20);
        var digits = new MeasureNumberReconciler.NumberToken(72, .65f, .36f, .85f, .56f);
        return TempoEquationInk.printedBeatUnitWithDigitHeight(
                digits, page, w, h, 74*scale, threshold, 20*scale);
    }

    @Test public void anEnclosedRisingOvalSurvivesScaleAndRetainsItsDot() {
        for (int scale : new int[]{1, 2, 3}) for (int threshold : new int[]{165, 200}) {
            assertEquals(2, unit(scale, 1, false, false, threshold), 0);
            assertEquals(3, unit(scale, 1, true, false, threshold), 0);
        }
    }

    @Test public void rejectAnOpenCounterReversedSlantAndFilledQuarter() {
        for (int scale : new int[]{1, 2, 3}) {
            assertFalse(unit(scale, 1, false, true, 200) >= 2);
            assertFalse(unit(scale, -1, false, false, 200) >= 2);
            assertEquals(1, unit(scale, 0, false, false, 200), 0);
            assertEquals(1.5, unit(scale, 0, true, false, 200), 0);
        }
    }
}
