// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class TerminalDyadFlagTest {
    private static final int W = 240, H = 200, X = 160, Y = 70, STEM = X - 11;
    private static final List<MeasureRegion> BAR = List.of(new MeasureRegion(0, 1, 0, 1));
    private static final List<ScoreRestEvent> RESTS = List.of(
            new ScoreRestEvent(0, .13f, .3f, .10f, 0, 2, 1),
            new ScoreRestEvent(0, .42f, .3f, .05f, 0, 2, .5));
    private static final List<ScoreNoteEvent> NOTES = List.of(head(7), head(9));

    private static ScoreNoteEvent head(int step) {
        return new ScoreNoteEvent(0, X / (float) W, step, 0, 2, (Y - 9 * (step - 7)) / (float) H,
                false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, ScoreNoteEvent.CLEF_TREBLE)
                .withStemDirection(-1).withLeadingRest(1.5f);
    }

    private static byte[] ink() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = 52; y <= 133; y++) line(ink, y, STEM - 1, STEM + 1);
        for (int cy : new int[]{52, 70})
            for (int y = cy - 6; y <= cy + 6; y++) line(ink, y, STEM, X + 10);
        for (int y = 77; y <= 133; y += 18)
            for (int r = y - 1; r <= y + 1; r++) line(ink, r, 20, W - 20);
        for (int y = 77; y <= 110; y++) line(ink, y, STEM + 14, STEM + 16);
        for (int y = 111; y <= 120; y++)
            line(ink, y, STEM + Math.max(1, 14 - (y - 110) * 2), STEM + 16 - (y - 110));
        return ink;
    }

    private static void line(byte[] plane, int y, int left, int right) {
        Arrays.fill(plane, W * y + left, W * y + right + 1, (byte) 0);
    }

    @Test public void staffRuleCrossingDoesNotAddASecondFlag() {
        var result = DownFlagBranchOwnership.restoreTerminalDyads(NOTES, RESTS, BAR, ink(), ink(), W, H);
        assertEquals(List.of(head(7).withBeamCount(1), head(9).withBeamCount(1)), result);
    }

    @Test public void secondBranchOrIncompleteRestEvidenceRetainsSubdivision() {
        byte[] second = ink();
        for (int y = 97; y <= 107; y++)
            line(second, y, STEM + 108 - y, STEM + 111 - y);
        assertSame(NOTES, DownFlagBranchOwnership.restoreTerminalDyads(NOTES, RESTS, BAR, second, ink(), W, H));
        assertSame(NOTES, DownFlagBranchOwnership.restoreTerminalDyads(NOTES, RESTS, BAR, ink(), second, W, H));
        assertSame(NOTES, DownFlagBranchOwnership.restoreTerminalDyads(
                NOTES, RESTS.subList(0, 1), BAR, ink(), ink(), W, H));
    }
}
