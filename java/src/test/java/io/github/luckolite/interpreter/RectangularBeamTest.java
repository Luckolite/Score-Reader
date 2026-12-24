// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RectangularBeamTest {
    private static final int W = 500, H = 400;
    private final byte[] paper = new byte[W * H];
    private final ScoreNoteEvent first = new ScoreNoteEvent(0, .4f, 5, 0, 2, .25f, false, 0, 1, 2, 0).withStemDirection(-1);
    private final ScoreNoteEvent second = new ScoreNoteEvent(0, .48f, 4, 0, 2, .275f, false, 0, 1, 2, 0).withStemDirection(-1);
    private final ScoreNoteEvent speck = new ScoreNoteEvent(0, .4f, 0, 0, 2, .375f, false, 0, 3, 2, 0);
    private final List<ScoreNoteEvent> row = List.of(first, speck, second);

    private void draw() {
        Arrays.fill(paper, (byte) 255);
        for (int y = 143; y <= 157; y++) Arrays.fill(paper, y*W + 188, y*W + 232, (byte) 0);
    }

    private List<ScoreNoteEvent> read(List<ScoreNoteEvent> notes, byte[] original) {
        return SixteenthBeamRailAlias.remove(notes, List.of(new MeasureRegion(0, 1, .1f, .9f)), paper, original, W, H);
    }

    @Test public void twoHeadsNeedAnUnbrokenRailOnBothRasters() {
        draw();
        assertEquals(List.of(first, second), read(row, paper.clone()));
        byte[] original = paper.clone();
        original[150*W + 205] = (byte) 255;
        assertSame(row, read(row, original));
        var one = List.of(first, speck);
        assertSame(one, read(one, paper.clone()));
    }

    @Test public void preserveAHeadExtendingBeyondTheRailOrBearingASign() {
        draw();
        var signed = List.of(first, speck.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL), second);
        assertSame(signed, read(signed, paper.clone()));
        Arrays.fill(paper, 140*W + 193, 140*W + 207, (byte) 0);
        assertSame(row, read(row, paper.clone()));
    }
}
