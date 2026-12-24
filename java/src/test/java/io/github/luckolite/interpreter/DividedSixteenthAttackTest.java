// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DividedSixteenthAttackTest {
    private static final int W = 640, H = 400, X = 90, Y = 125;
    private final byte[] g = new byte[W * H], labels = new byte[W * H];

    public DividedSixteenthAttackTest() {
        Arrays.fill(g, (byte)255);
        for (int sign : new int[]{-1, 1}) {
            for (int u = 4; u <= 20; u++) for (int v = 1; v <= 9; v++) {
                int k = (Y - sign*v)*W + X + sign*u;
                labels[k] = OmrMeasurePostProcessor.NOTEHEAD;
                g[k] = 0;
            }
            for (int j = 0; j < 66; j++) g[(Y - sign*j)*W + X + sign*20] = 0;
        }
        for (int y = Y+58; y <= Y+68; y++) Arrays.fill(g, y*W + X-20, y*W + X+64, (byte)0);
    }

    private ScoreNoteEvent note(int x, int step, int stem, int beam, int dots) {
        return new ScoreNoteEvent(0, x/(float)W, step, 0, 2, (float)Y/H, false, dots, beam,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(stem).withClef(30);
    }

    private ScorePageInterpretation page(int step) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(
                note(X, 6, 1, 2, 1), note(150, 3, -1, 2, 0), note(210, 5, -1, 2, 0),
                note(270, step, -1, 2, 0), note(330, 5, -1, 2, 0), note(390, 3, -1, 2, 0),
                note(450, 5, -1, 2, 0), note(450, 6, 1, 1, 0), note(510, 3, -1, 2, 0)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation page) {
        return OpposedTiedSeconds.apply(page, labels, g, W, H, List.of(
                new PlayingTechniqueDetector.Staff(60, 140, 20, 0, 2),
                new PlayingTechniqueDetector.Staff(250, 330, 20, 1, 2)));
    }

    @Test public void onlyLowerHeadBelongsToSixteenthBeam() {
        var result = read(page(3));
        assertEquals(10, result.notes().size());
        var melody = result.notes().get(0);
        assertEquals(0, melody.beamCount());
        assertEquals(1, melody.unbeamedDurationBeats(), 0f);
        assertEquals(1, melody.augmentationDots());
        var lower = result.notes().get(1);
        assertEquals(5, lower.staffStep());
        assertEquals(2, lower.beamCount());
        assertEquals(-1, lower.stemDirection());
        assertEquals(0, lower.augmentationDots());
        assertSame(result, read(result));
    }

    @Test public void doNotInferFromAChangingFigure() {
        var input = page(2);
        assertSame(input, read(input));
    }

    @Test public void requireBothShafts() {
        for (int j = 0; j < 65; j++) g[(Y - j)*W + X + 20] = (byte)255;
        var input = page(3);
        assertSame(input, read(input));
    }

    @Test public void rejectUpperBeam() {
        for (int y = Y-68; y <= Y-58; y++) Arrays.fill(g, y*W + X-20, y*W + X+64, (byte)0);
        var input = page(3);
        assertSame(input, read(input));
    }

    @Test public void coincidentEighthNeedsTwoSeparatedRailsBelow() {
        var notes = new java.util.ArrayList<>(page(3).notes());
        notes.set(6, notes.get(6).withBeamCount(1));
        var p = new ScorePageInterpretation(page(3).measures(), notes);
        assertSame(p, read(p));
        for (int y=Y+55; y<=Y+67; y++) Arrays.fill(g,y*W+417,y*W+464,(byte)0);
        assertSame(p, read(p));
        for (int y=Y+72; y<=Y+84; y++) Arrays.fill(g,y*W+417,y*W+464,(byte)0);
        var result = read(p);
        assertEquals(10,result.notes().size());
        assertEquals(2,result.notes().get(7).beamCount());
        assertEquals(1,result.notes().get(8).beamCount());
        assertSame(result, read(result));
        for (int y=Y+67; y<=Y+72; y++) Arrays.fill(g,y*W+417,y*W+464,(byte)0);
        assertSame(p, read(p));
    }
}
