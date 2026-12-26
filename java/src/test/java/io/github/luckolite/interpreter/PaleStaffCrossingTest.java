// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public class PaleStaffCrossingTest {
    private enum Case { PLAIN, BRANCH, SYMBOL, DARK, NO_SHAFT, NO_STAFF, ATTACHED, WEAK_BAND, SECOND_ROW }

    @Test
    public void removeOnlyThePaleRuleAtEitherStemDirection() {
        for (int gap : new int[] {11, 15, 19})
            for (boolean up : new boolean[] {true, false})
                for (int rails = 0; rails <= 2; rails++)
                    assertEquals(rails, read(gap, up, rails, Case.PLAIN));
    }

    @Test
    public void preserveIndependentInkAndUnprovenCrossings() {
        for (Case c : Case.values())
            if (c != Case.PLAIN)
                for (boolean up : new boolean[] {true, false})
                    assertEquals(c.name(), 2, read(13, up, 1, c));
    }

    private static int read(int gap, boolean up, int rails, Case c) {
        int width = 200, height = 170, y = 83, x = 100, p = y * width + x;
        byte[] labels = new byte[width * height], original = new byte[labels.length];
        Arrays.fill(original, (byte) 239);
        Arrays.fill(original, p - gap, p + gap + 1, (byte) 185);
        Arrays.fill(original, p + width - gap, p + width + gap + 1, (byte) 177);
        if (c != Case.NO_STAFF)
            Arrays.fill(labels, p + width - gap, p + width + gap + 1, OmrMeasurePostProcessor.STAFF);
        for (int j = -2 * gap; j <= 2 * gap; j++) original[p + j * width] = 91;
        if (c == Case.NO_SHAFT) original[p - 2 * width] = (byte) 239;
        if (c == Case.BRANCH) original[p + width - gap / 2] = 82;
        if (c == Case.SYMBOL) labels[p + gap / 2] = OmrMeasurePostProcessor.SYMBOL;
        if (c == Case.DARK) Arrays.fill(original, p, p + gap + 1, (byte) 120);
        var o = new ObservedStaffRuleFringe.Observation();
        o.frame(x, y + (up ? -2 : 2) * gap, up, y - 2 * gap, y + 2 * gap,
                x - gap * 4, x + gap * 4, gap, c == Case.ATTACHED);
        if (!up) crossing(o, y, c);
        for (int i = 0; i < rails; i++) {
            int first = y + (up ? -2 + i : i + 1) * gap;
            int rows = c == Case.WEAK_BAND ? 1 : gap / 2;
            for (int j = first; j < first + rows; j++) {
                Arrays.fill(original, j * width + x - gap, j * width + x + gap, (byte) 80);
                o.row(j, j == first);
            }
        }
        if (up) crossing(o, y, c);
        byte[] prepared = original.clone();
        Arrays.fill(prepared, p - gap, p + gap + 1, (byte) 142);
        return ObservedStaffRuleFringe.withoutPreparationFringes(
                labels, prepared, original, width, height, gap, o, rails + 1);
    }

    private static void crossing(ObservedStaffRuleFringe.Observation o, int y, Case c) {
        o.row(y, true);
        if (c == Case.SECOND_ROW) o.row(y + 1, false);
    }
}
