// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SquareAltoClefTest {
    private static final int W = 600, H = 480;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(40, 120, 20, 0, 3),
            new PlayingTechniqueDetector.Staff(196, 276, 20, 1, 3),
            new PlayingTechniqueDetector.Staff(330, 410, 20, 2, 3));
    private final byte[] g = new byte[W * H];

    private void ink(int x, int y, int width, int height) {
        for (int r = y; r < y + height; r++) Arrays.fill(g, r * W + x, r * W + x + width, (byte) 0);
    }

    private void header(int center) {
        Arrays.fill(g, (byte) 255);
        for (int i = -2; i <= 2; i++) ink(10, center + 20 * i - 1, 570, 3);
        ink(37, center - 40, 7, 81);
        ink(51, center - 40, 3, 81);
        for (int i : new int[]{-24, -8, 8, 24}) ink(52, center + i - 2, 18, 5);
        ink(68, center - 24, 2, 17);
        ink(68, center + 8, 2, 17);
    }

    private ScorePageInterpretation score(int endClef) {
        var a = new ScoreNoteEvent(0, .2f, 4, 1, 3, .5f, false, 0, 0, 2, 1);
        var b = new ScoreNoteEvent(0, .6f, 6, 1, 3, .45f, false, 0, 0, 2, 1);
        var c = new ScoreNoteEvent(0, .6f, 3, 0, 3, .15f, false, 0, 0, 2, 1);
        return new ScorePageInterpretation(List.of(new MeasureRegion(.25f, .95f, .04f, .95f)),
                List.of(a, b.withClef(endClef), c));
    }

    private ScorePageInterpretation read(ScorePageInterpretation p) {
        return SquareAltoClef.apply(p, g, W, H, STAFFS);
    }

    @Test public void shiftedLocalRulesAffectOnlyTheUnassignedRow() {
        header(240);
        var p = score(ScoreNoteEvent.CLEF_UNKNOWN);
        var q = read(p);
        assertEquals(ScoreNoteEvent.CLEF_ALTO, q.notes().get(0).clefBottomDiatonic());
        assertEquals(ScoreNoteEvent.CLEF_ALTO, q.notes().get(1).clefBottomDiatonic());
        assertEquals(p.notes().get(2), q.notes().get(2));
        assertSame(q, read(q));
    }

    @Test public void preserveExplicitClefsAndRejectTenorPosition() {
        header(236);
        var p = score(ScoreNoteEvent.CLEF_BASS);
        assertSame(p, read(p));
        header(216);
        var q = score(ScoreNoteEvent.CLEF_UNKNOWN);
        assertSame(q, read(q));
    }

    @Test public void aSolidBlockOrSingleSpineCannotSupplyASecondSpine() {
        var p = score(ScoreNoteEvent.CLEF_UNKNOWN);
        header(236);
        ink(37, 196, 32, 81);
        assertSame(p, read(p));
        header(236);
        for (int y = 196; y <= 276; y++) Arrays.fill(g, y * W + 51, y * W + 54, (byte) 255);
        assertSame(p, read(p));
        assertFalse(SquareAltoClef.marked(g, W, H, 150, 42, 20));
    }
}
