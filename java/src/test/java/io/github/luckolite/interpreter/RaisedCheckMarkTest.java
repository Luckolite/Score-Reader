// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original brush strokes in gap-relative coordinates. No scan or trained labels. */
public class RaisedCheckMarkTest {
    private static final class Mark {
        final int gap, w, h;
        final byte[] gray;

        Mark(int gap) {
            this.gap = gap;
            w = h = 8 * gap;
            gray = new byte[w * h];
            Arrays.fill(gray, (byte) 255);
        }

        void stroke(double x0, double y0, double x1, double y1) {
            for (int y = (int) (y0 * gap); y <= (int) (y1 * gap); y++) {
                double t = (y / (double) gap - y0) / (y1 - y0);
                int x = (int) Math.round((x0 + t * (x1 - x0)) * gap);
                int radius = gap / 8;
                Arrays.fill(gray, y * w + x - radius, y * w + x + radius + 1, (byte) 20);
            }
        }

        void longArm() {
            stroke(4.25, 2, 3, 3.5);
            stroke(3, 3.5, 3, 4.5);
        }

        boolean matches() {
            return SixteenthRestDetector.raisedCheckMark(
                    gray, w, h, 3 * gap, 4 * gap + gap / 2, 2 * gap, 4 * gap, gap);
        }
    }

    @Test
    public void recognizesOnlyACompleteTwoArmMarkAtSeveralScales() {
        for (int gap : new int[] {8, 12, 16, 24, 32}) {
            var mark = new Mark(gap);
            mark.longArm();
            assertFalse(mark.matches());
            mark.stroke(2, 3, 3, 4.5);
            assertTrue("gap " + gap, mark.matches());
            mark.stroke(3, 4.5, 3, 5);
            assertFalse(mark.matches());
        }
    }

    @Test
    public void detachedNeighborOrUpperBulbCannotSupplyTheMissingArm() {
        var mark = new Mark(16);
        mark.longArm();
        mark.stroke(2, 3, 2.5, 4.25);
        assertFalse(mark.matches());

        var bulb = new Mark(16);
        bulb.longArm();
        bulb.stroke(3.5, 2, 4, 2.5);
        assertFalse(bulb.matches());
    }
}
