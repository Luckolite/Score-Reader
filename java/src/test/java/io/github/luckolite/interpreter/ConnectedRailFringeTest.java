// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public class ConnectedRailFringeTest {
    private static final int H = 140, Y = 75;

    @Test
    public void remoteSymbolCannotTurnAStaffEdgeIntoASecondBeam() {
        for (int gap : new int[] {10, 13, 18})
            for (int pad = 0; pad < 3; pad++)
                assertEquals(1, read(gap, pad, Change.NONE));
    }

    @Test
    public void anIndependentRailOrHookVetoesTheChange() {
        assertEquals(2, read(13, 0, Change.RAIL));
        assertEquals(2, read(13, 0, Change.HOOK));
        assertEquals(2, read(13, 0, Change.SYMBOL));
        assertEquals(2, read(13, 0, Change.SECOND_ROW));
    }

    @Test
    public void requireSourceAndPreparedShaftAndTwoSidedPrimary() {
        assertEquals(2, read(13, 0, Change.GAP));
        assertEquals(2, read(13, 0, Change.BROKEN_PRIMARY));
        assertEquals(2, read(13, 0, Change.MISSING_PRIMARY_LABEL));
        assertEquals(2, read(13, 0, Change.NO_RULE));
        assertEquals(2, read(13, 0, Change.NO_SOURCE));
        assertEquals(2, read(13, 0, Change.NO_PREPARED));
    }

    private enum Change {
        NONE, RAIL, HOOK, SYMBOL, SECOND_ROW, GAP, BROKEN_PRIMARY, MISSING_PRIMARY_LABEL, NO_RULE, NO_SOURCE, NO_PREPARED
    }

    private static int read(int gap, int pad, Change change) {
        int w = 210 + pad, x = 100 + pad;
        int first = Y + Math.round(gap * .32f), last = first + Math.round(gap * .7f);
        byte[] source = new byte[w * H], labels = new byte[source.length];
        Arrays.fill(source, (byte) 242);
        int edge = Y * w + x;
        // Another group crosses the staff edge three spaces away.
        Arrays.fill(labels, edge + 2 * gap, edge + 4 * gap, OmrMeasurePostProcessor.SYMBOL);
        if (change != Change.NO_RULE) {
            Arrays.fill(source, edge + w - 5 * gap, edge + w + 5 * gap, (byte) 165);
            Arrays.fill(labels, edge + w - 5 * gap, edge + w + 5 * gap, OmrMeasurePostProcessor.STAFF);
        }
        for (int y = Y - gap; y <= last; y++) source[y * w + x] = 71;
        for (int y = first; y <= last; y++) {
            Arrays.fill(source, y * w + x - gap, y * w + x + gap + 1, (byte) 70);
            Arrays.fill(labels, y * w + x - gap, y * w + x + gap + 1, OmrMeasurePostProcessor.SYMBOL);
        }
        if (change == Change.RAIL) Arrays.fill(source, edge, edge + gap + 1, (byte) 90);
        if (change == Change.HOOK) Arrays.fill(source, edge + w, edge + w + gap, (byte) 90);
        if (change == Change.SYMBOL) labels[edge - 5] = OmrMeasurePostProcessor.SYMBOL;
        byte[] prepared = source.clone();
        Arrays.fill(prepared, edge - gap, edge + gap + 1, (byte) 150);
        if (change == Change.GAP) source[edge - 2 * w] = (byte) 242;
        for (int y = first; y <= last; y++) {
            if (change == Change.BROKEN_PRIMARY) prepared[y * w + x + gap] = (byte) 242;
            if (change == Change.MISSING_PRIMARY_LABEL) labels[y * w + x - gap] = 0;
        }
        var observation = new ObservedStaffRuleFringe.Observation();
        observation.frame(x, last - 2, false, Y - gap, last + 1, x - gap * 4, x + gap * 4, gap, false);
        observation.row(Y, true);
        if (change == Change.SECOND_ROW) observation.row(Y + 1, false);
        for (int y = first; y <= last; y++) observation.row(y, y == first);
        return ObservedStaffRuleFringe.withoutPreparationFringes(
                labels, change == Change.NO_PREPARED ? null : prepared,
                change == Change.NO_SOURCE ? null : source, w, H, gap, observation, 2);
    }
}
