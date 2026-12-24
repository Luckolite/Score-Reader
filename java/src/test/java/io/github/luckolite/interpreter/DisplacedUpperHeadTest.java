// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplacedUpperHeadTest {
    private static final int W = 480, H = 400;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    public DisplacedUpperHeadTest() {
        Arrays.fill(gray, (byte) 255);
        head(142, 96);
        head(160, 88);
        for (int y = 104; y < 152; y++) {
            labels[W * y + 151] = OmrMeasurePostProcessor.STEM_OR_REST;
            gray[W * y + 151] = 0;
        }
    }

    private void head(int x, int y) {
        for (int u = x - 7; u <= x + 7; u++) for (int v = y - 7; v <= y + 7; v++) {
            labels[W * v + u] = OmrMeasurePostProcessor.NOTEHEAD;
            gray[W * v + u] = 0;
        }
    }

    private ScoreNoteEvent note(int x, int step) {
        return new ScoreNoteEvent(0, x/(float)W, step, 0, 2, (144 - 8 * step)/(float)H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(step == 2 ? -1 : 0).withClef(30);
    }

    private ScorePageInterpretation page(int lastStep) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(
                note(142, 6), note(160, 4), note(160, 2), note(240, 6), note(240, 7),
                note(320, 6), note(320, lastStep)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation s) {
        return RepeatedLedgerDyad.apply(s, labels, gray, W, H, List.of(
                new PlayingTechniqueDetector.Staff(80, 144, 16, 0, 2),
                new PlayingTechniqueDetector.Staff(260, 324, 16, 1, 2)));
    }

    @Test public void downstemBetweenTwoFilledHeads() {
        var result = read(page(7));
        assertEquals(8, result.notes().size());
        var restored = result.notes().get(3);
        assertEquals(7, restored.staffStep());
        assertEquals(160f / W, restored.positionInMeasure(), .0001f);
        assertSame(result, read(result));
    }

    @Test public void printedSecondNeedsBothHeads() {
        for (int y = 81; y <= 95; y++) Arrays.fill(gray, W * y + 153, W * y + 168, (byte) 255);
        var input = page(7);
        assertSame(input, read(input));
    }

    @Test public void independentShaftEvidenceRequired() {
        for (int y = 104; y < 152; y++) gray[W * y + 151] = (byte) 255;
        var input = page(7);
        assertSame(input, read(input));
    }

    @Test public void oneOtherSecondIsInsufficient() {
        var input = page(8);
        assertSame(input, read(input));
    }
}
