// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class RepeatInterveningNoteTest {
    private static List<PrintedRepeatGlyphs.Mark> marks(int g, int side, boolean clipped, boolean filled) {
        int width = 36 * g, height = 12 * g, top = 4 * g, x = width / 2;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        for (int y = top; y <= top + 4 * g; y += g)
            Arrays.fill(gray, y * width + g, y * width + width - g, (byte) 0);
        int stem = x + side * (g * 3 / 4), bar = x + side * (g * 9 / 4);
        for (int y = top; y <= top + 4 * g; y++) {
            if (!clipped || y >= top + g / 2) gray[y * width + stem] = 0;
            for (int i = 0; i < g / 4; i++) gray[y * width + bar + i * side] = 0;
        }
        int r = Math.max(1, g / 7);
        for (int dy = -r; dy <= r; dy++)
            for (int dx = -r; dx <= r; dx++)
                for (int step : new int[]{3, 5}) gray[(top + step * g / 2 + dy) * width + x + dx] = 0;
        if (filled) {
            for (int dx = 0; dx <= g; dx++)
                for (int dy = -g / 2; dy <= g / 2; dy++) {
                    if (Math.hypot(dx - g * .5, dy) > g * .51) continue;
                    gray[(top + g + dy) * width + stem + side * dx] = 0;
                }
        }
        var staff = new PlayingTechniqueDetector.Staff(top, top + 4 * g, g, 0, 1);
        var left = new MeasureRegion(.05f, .50f, .2f, .8f);
        var right = new MeasureRegion(.50f, .95f, .2f, .8f);
        return PrintedRepeatGlyphs.detect(gray, width, height, List.of(staff), List.of(left, right));
    }

    @Test
    public void aShortStemWithAHeadBetweenTheDotsAndBarIsNotARepeat() {
        for (int g : new int[]{8, 16}) for (int side : new int[]{-1, 1})
            assertTrue(marks(g, side, true, true).isEmpty());
    }

    @Test
    public void wideRailSpacingAndAFadedEndAlonePreserveTheRepeat() {
        for (int g : new int[]{8, 16}) for (int side : new int[]{-1, 1}) {
            var full = marks(g, side, false, false);
            assertEquals(1, full.size());
            assertEquals(side > 0, full.get(0).outgoing());
            assertEquals(full, marks(g, side, true, false));
        }
    }
}
