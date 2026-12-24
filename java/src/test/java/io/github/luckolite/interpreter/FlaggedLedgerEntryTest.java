// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class FlaggedLedgerEntryTest {
    private static final int W = 480, H = 540, X = 120, B = 350, Y = 440;
    private final byte[] gray = new byte[W * H];

    public FlaggedLedgerEntryTest() {
        Arrays.fill(gray, (byte)255);
        for (int y = B + 20; y < Y; y += 20) Arrays.fill(gray, y*W + X-18, y*W + X+19, (byte)0);
        for (int y = B-20; y < Y; y++) gray[y*W + X+10] = 0;
        for (int y = B-15; y <= B+15; y++) gray[y*W + X+26 - (y-B)*(y-B)/50] = 0;
        for (int y = Y-8; y <= Y+8; y++) Arrays.fill(gray, y*W + X-10, y*W + X+11, (byte)0);
        for (int v = -18; v <= 18; v++) for (int u = -5; u <= 5; u++)
            if (Math.abs(u) == 5 || Math.abs(v) >= 7 && Math.abs(v) <= 12)
                gray[(Y+v)*W+X-36+u] = 0;
    }

    private ScorePageInterpretation page() {
        var first = new ScoreNoteEvent(0, X/(float)W, 3, 0, 2, .2f, false, 0, 1, 2, 0)
                .withStemDirection(-1).withClef(30);
        var bass = new ScoreNoteEvent(0, .75f, 6, 1, 2, .54f, false, 0, 2, 2, 0)
                .withStemDirection(-1).withClef(18).withLeadingRest(.5f);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(first, bass))
                .withRests(List.of(new ScoreRestEvent(0, .50f, .57f, .05f, 1, 2, .5)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation page) {
        return LedgerOctaveHeads.apply(page, gray, W, H, List.of(
                new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
                new PlayingTechniqueDetector.Staff(270, B, 20, 1, 2)));
    }

    @Test public void ladderLengthControlsPitchAndKeepsRest() {
        var result = read(page());
        assertEquals(3, result.notes().size());
        var n = result.notes().get(1);
        assertEquals(-9, n.staffStep());
        assertEquals(1, n.beamCount());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL, n.writtenAccidental());
        assertEquals(.5f, n.followingRestBeats(), 0f);
        assertEquals(0, result.notes().get(2).leadingRestBeats(), 0f);
        assertSame(result, read(result));
    }

    @Test public void noFlagNoEntry() {
        for (int y = B-15; y <= B+15; y++) Arrays.fill(gray, y*W + X+18, y*W + X+30, (byte)255);
        var input = page();
        assertSame(input, read(input));
    }

    @Test public void missingLedgerDoesNotShiftPitch() {
        Arrays.fill(gray, (B+40)*W, (B+41)*W, (byte)255);
        var input = page();
        assertSame(input, read(input));
    }

    @Test public void unresolvedAccidentalVetoesEntry() {
        for (int v = Y-18; v <= Y+18; v++) Arrays.fill(gray, v*W + X-46, v*W + X-25, (byte)255);
        var input = page();
        assertSame(input, read(input));
    }
}
