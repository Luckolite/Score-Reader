// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class StaggeredChordSignsTest {
    private static final int W = 360, H = 180;
    private final byte[] g = new byte[W * H];

    public StaggeredChordSignsTest() {
        Arrays.fill(g, (byte) 255);
    }

    private void sign(int x, int y, boolean sharp) {
        for (int a = -1; a <= 1; a += 2) {
            for (int u = -8; u <= 8; u++)
                for (int v = -23; v <= 23; v++)
                    if ((Math.abs(u - a * 5) <= 1 && (sharp || a * v >= -10))
                            || (Math.abs(u) <= (sharp ? 8 : 5) && Math.abs(v + .35 * u - a * 9) <= 3))
                        g[(y + v) * W + x + u] = 0;
        }
    }

    private int detect() {
        return StaggeredChordSigns.detect(g, W, H, 160, 60, 80, 20);
    }

    @Test public void crossbarsTouch() {
        sign(132, 60, false);
        sign(112, 80, true);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, detect());
    }

    @Test public void separateCancellations() {
        sign(132, 60, false);
        sign(112, 80, false);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL, detect());
    }

    @Test public void singleSignIsInsufficient() {
        sign(132, 60, false);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, detect());
    }

    @Test public void solidInkIsNotTwoSigns() {
        Arrays.fill(g, (byte) 0);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, detect());
    }

    private static ScoreNoteEvent note(int x, int step) {
        return new ScoreNoteEvent(0, (float) x / W, step, 1, 2, (140f - 10 * step) / H, false, 0, 0);
    }

    private ScorePageInterpretation apply(ScorePageInterpretation p) {
        sign(132, 60, false);
        sign(112, 80, true);
        return StaggeredChordSigns.apply(p, g, W, H, List.of(
                new PlayingTechniqueDetector.Staff(0, 80, 20, 0, 2),
                new PlayingTechniqueDetector.Staff(60, 140, 20, 1, 2)));
    }

    private static ScorePageInterpretation page(ScoreNoteEvent next) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(note(160, 8), note(160, 6), note(160, 3),
                        note(280, 8), next, note(280, 3)));
    }

    @Test public void carryOnlyMatchingSteps() {
        var result = apply(page(note(280, 6)));
        assertEquals(List.of(0, 1, 2, 0, 1, 2),
                result.notes().stream().map(ScoreNoteEvent::writtenAccidental).toList());
    }

    @Test public void respectSecondPrintedSign() {
        var p = page(note(280, 6).withWrittenAccidental(-1));
        assertSame(p, apply(p));
    }
}
