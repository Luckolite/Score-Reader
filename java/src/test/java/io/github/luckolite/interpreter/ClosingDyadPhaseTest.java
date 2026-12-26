// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class ClosingDyadPhaseTest {
    private static final int W = 360, H = 300, X = 240, G = 16, BOTTOM = 160;

    private static byte[] draw(int phase, boolean shaft, boolean filled) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 5; i++) {
            int row = BOTTOM + phase * G / 2 - i * G;
            for (int y = row - 1; y <= row + 1; y++) Arrays.fill(ink, y * W + 25, y * W + 330, (byte) 0);
        }
        for (int cy : new int[]{120, 152}) {
            for (int dy = -8; dy <= 8; dy++) for (int dx = -11; dx <= 11; dx++) {
                if (dx * dx * 64 + dy * dy * 121 > 121 * 64) continue;
                if (!filled && dx * dx * 16 + dy * dy * 36 <= 36 * 16) continue;
                ink[(cy + dy) * W + X + dx] = 0;
            }
        }
        if (shaft) for (int y = 87; y <= 152; y++) Arrays.fill(ink, y * W + X + 9, y * W + X + 12, (byte) 0);
        return ink;
    }

    private static ScorePageInterpretation score(int shift) {
        var bar = new MeasureRegion(0, 1, 62f / H, 194f / H);
        var a = new ScoreNoteEvent(0, X / (float) W, 5 + shift, 0, 1, 120f / H, false).withBeamAndStem(0, 1, 2);
        var b = new ScoreNoteEvent(0, X / (float) W, 1 + shift, 0, 1, 152f / H, false).withBeamAndStem(0, 1, 2);
        var anchor = new ScoreNoteEvent(0, (X - G * 5f) / W, 3, 0, 1,
                (BOTTOM - 1.5f * G) / H, false).withBeamAndStem(0, 1, 1);
        return new ScorePageInterpretation(List.of(bar), List.of(anchor, a, b));
    }

    @Test public void pairedHollowsRetainOwnersAndInterval() {
        var raw = draw(0, true, false);
        for (int shift : new int[]{-2, 2}) {
            var src = score(shift);
            var fixed = ClosedLedgerHalfDyad.recenterClosingDyads(src, raw, raw.clone(), W, H);
            assertEquals(score(0).notes(), fixed.notes());
            assertSame(fixed, ClosedLedgerHalfDyad.recenterClosingDyads(fixed, raw, raw.clone(), W, H));
        }
    }

    @Test public void needsBothHollowsShaftAndConsistentRules() {
        var raw = draw(0, true, false);
        var src = score(2);
        for (var conflict : List.of(raw, draw(2, true, false), draw(0, false, false), draw(0, true, true)))
            assertSame(src, ClosedLedgerHalfDyad.recenterClosingDyads(src, raw, conflict, W, H));
        var isolated = new ScorePageInterpretation(src.measures(), src.notes().subList(1, 3));
        assertSame(isolated, ClosedLedgerHalfDyad.recenterClosingDyads(isolated, raw, raw.clone(), W, H));
        var near = score(1);
        assertSame(near, ClosedLedgerHalfDyad.recenterClosingDyads(near, raw, raw.clone(), W, H));
    }
}
