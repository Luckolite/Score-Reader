// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplacedChordFlatTest {
    private static final int W = 400, H = 400;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    public DisplacedChordFlatTest() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 129; y <= 143; y++) for (int x : new int[]{151, 216})
            for (int u = x - 7; u <= x + 7; u++) mark(u, y, OmrMeasurePostProcessor.NOTEHEAD);
        for (int y = 115; y <= 147; y++) mark(124, y, OmrMeasurePostProcessor.CLEF_OR_KEY);
        for (int y = 132; y <= 144; y++) for (int x = 125; x <= 133; x++)
            if (x >= 131 || y == 132 || y >= 143) mark(x, y, OmrMeasurePostProcessor.CLEF_OR_KEY);
    }

    private void mark(int x, int y, byte kind) {
        gray[W * y + x] = 0;
        labels[W * y + x] = kind;
    }

    private ScoreNoteEvent note(int x, int step) {
        return new ScoreNoteEvent(0, x/(float)W, step, 0, 2, (144 - 8 * step)/(float)H, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1).withClef(30);
    }

    private ScorePageInterpretation page(ScoreNoteEvent lower) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(
                note(160, 3), note(160, 4), lower, note(216, 3), note(216, 4)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation s) {
        return RepeatedLedgerDyad.apply(s, labels, gray, W, H, List.of(
                new PlayingTechniqueDetector.Staff(80, 144, 16, 0, 2),
                new PlayingTechniqueDetector.Staff(260, 324, 16, 1, 2)));
    }

    @Test public void flatCarriesToTheMatchingHead() {
        var result = read(page(note(216, 1)));
        assertEquals(6, result.notes().size());
        for (int i : new int[]{0, 3}) {
            var n = result.notes().get(i);
            assertEquals(1, n.staffStep());
            assertEquals(1, n.beamCount());
            assertEquals(ScoreNoteEvent.ACCIDENTAL_FLAT, n.writtenAccidental());
            assertEquals(result.notes().get(i + 1).positionInMeasure(), n.positionInMeasure(), 0f);
        }
        assertSame(result, read(result));
    }

    @Test public void fullBowlIsNotAFlat() {
        for (int y = 132; y < 144; y++) for (int x = 125; x < 133; x++)
            mark(x, y, OmrMeasurePostProcessor.CLEF_OR_KEY);
        var input = page(note(216, 1));
        assertSame(input, read(input));
    }

    @Test public void accidentalAloneCannotCreateAHead() {
        for (int y = 129; y <= 143; y++) Arrays.fill(gray, y * W + 144, y * W + 159, (byte) 255);
        var input = page(note(216, 1));
        assertSame(input, read(input));
    }

    @Test public void explicitNaturalBlocksCarry() {
        var input = page(note(216, 1).withWrittenAccidental(0));
        assertSame(input, read(input));
    }
}
