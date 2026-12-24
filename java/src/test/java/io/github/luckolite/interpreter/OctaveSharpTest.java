// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OctaveSharpTest {
    private static final int W = 400, H = 400;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    public OctaveSharpTest() {
        Arrays.fill(gray, (byte) 255);
        sharp(160, 104);
        sharp(160, 160);
    }

    private void sharp(int x, int y) {
        for (int v = -18; v <= 18; v++) for (int u = -7; u <= 7; u++) {
            if (Math.abs(u) == 4 || Math.abs(v) == 7 || Math.abs(v) == 8) {
                int k = (y + v) * W + x + u;
                labels[k] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                gray[k] = 0;
            }
        }
    }

    private ScoreNoteEvent note(int x, int step, int stem) {
        return new ScoreNoteEvent(0, x/(float)W, step, 0, 2, (144 - 8 * step)/(float)H, false, 0,
                stem == 0 ? 0 : 1, stem == 0 ? ScoreNoteEvent.ACCIDENTAL_FROM_KEY : ScoreNoteEvent.ACCIDENTAL_SHARP,
                stem == 0 ? 1 : 0).withStemDirection(stem).withClef(30);
    }

    private ScorePageInterpretation page() {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(
                note(155, 6, 0), note(180, -2, 1), note(180, 4, 1), note(180, 5, -1), note(250, 4, 1)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation s) {
        return EnsembleSharpInk.apply(s, labels, gray, W, H, List.of(
                new PlayingTechniqueDetector.Staff(80, 144, 16, 0, 2),
                new PlayingTechniqueDetector.Staff(260, 324, 16, 1, 2)));
    }

    @Test public void onlyTheOctaveOwnsTheAlignedSharps() {
        var result = read(page());
        assertEquals(4, result.notes().size());
        for (var n : result.notes()) assertEquals(n.staffStep() == 4
                ? ScoreNoteEvent.ACCIDENTAL_FROM_KEY : ScoreNoteEvent.ACCIDENTAL_SHARP, n.writtenAccidental());
        assertSame(result, read(result));
    }

    @Test public void laterSharpRetained() {
        sharp(229, 112);
        var result = read(page());
        assertEquals(4, result.notes().size());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, result.notes().get(3).writtenAccidental());
    }

    @Test public void independentSecondSharpRetained() {
        sharp(138, 112);
        var input = page();
        assertSame(input, read(input));
    }

    @Test public void bothOctaveSignsRequired() {
        Arrays.fill(gray, 138 * W, 182 * W, (byte) 255);
        var input = page();
        assertSame(input, read(input));
    }
}
