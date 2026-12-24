// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MaskedThirdTest {
    private static final int W = 420, H = 400, X = 240, Y = 128;
    private final byte[] g = new byte[W * H], labels = new byte[W * H];

    public MaskedThirdTest() {
        Arrays.fill(g, (byte) 255);
        for (int v = Y - 6; v <= Y + 6; v++) for (int u = X - 8; u <= X + 8; u++) {
            g[v*W+u] = 0;
            labels[v*W+u] = OmrMeasurePostProcessor.SYMBOL;
        }
    }

    private ScoreNoteEvent note(int x, int step) {
        return new ScoreNoteEvent(0, x/(float)W, step, 0, 2, (144 - 8*step)/(float)H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1).withClef(30);
    }

    private ScorePageInterpretation page(int step) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(
                note(120, step), note(X, 4), note(X, 0)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation page) {
        return RepeatedLedgerDyad.apply(page, labels, g, W, H, List.of(
                new PlayingTechniqueDetector.Staff(80, 144, 16, 0, 2),
                new PlayingTechniqueDetector.Staff(270, 334, 16, 1, 2)));
    }

    @Test public void symbolCoversFullPrintedCenter() {
        var result = read(page(2));
        assertEquals(4, result.notes().size());
        assertEquals(2, result.notes().get(3).staffStep());
        assertEquals(1, result.notes().get(3).unbeamedDurationBeats(), 0f);
        assertSame(result, read(result));
    }

    @Test public void requireMatchingPitch() {
        var input = page(1);
        assertSame(input, read(input));
    }

    @Test public void accidentalVetoesInsertion() {
        for (int v = Y - 6; v <= Y + 6; v++)
            Arrays.fill(labels, v*W + X-28, v*W + X-20, OmrMeasurePostProcessor.CLEF_OR_KEY);
        var input = page(2);
        assertSame(input, read(input));
    }

    @Test public void staffLineAloneIsInsufficient() {
        Arrays.fill(g, (byte) 255);
        Arrays.fill(g, Y*W, (Y+1)*W, (byte) 0);
        var input = page(2);
        assertSame(input, read(input));
    }
}
