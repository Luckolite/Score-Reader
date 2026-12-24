// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ClefChangeNaturalTest {
    private static final int W = 320, H = 260;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    private void ink(int x, int y) {
        gray[y * W + x] = 0;
        labels[y * W + x] = 3;
    }

    private static ScoreNoteEvent head(float x, int y, int step, int clef, int stem) {
        return new ScoreNoteEvent(0, x, step, 1, 2, y / (float) H,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1, 1, 0, 0,
                clef, false, 0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED,
                ScoreNoteEvent.VisualSize.FULL);
    }

    @Test public void inlineClefNaturalCarriesOnlyWithinVoice() {
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)),
                List.of(head(.07f, 180, 2, 18, 1), head(106f / W, 149, 5, 30, 1),
                        head(106f / W, 168, 3, 30, 1), head(.61f, 168, 3, 30, -1),
                        head(.82f, 168, 3, 30, 1)));
        Arrays.fill(gray, (byte) 255);
        for (int y = 144; y <= 183; y++) for (int x = 79; x <= 81; x++) ink(x, y);
        for (int y = 158; y <= 193; y++) for (int x = 89; x <= 91; x++) ink(x, y);
        for (int row : new int[]{164, 183}) for (int x = 80; x <= 90; x++) {
            int center = row - Math.round((x - 80) * .55f);
            for (int dy = -1; dy <= 1; dy++) ink(x, center + dy);
        }
        var printed = new ArrayList<SourceLocalAccidental.ProvedMark>();
        var result = PrintedAccidentalSpineRecovery.reconcileLedgerNaturals(
                score, labels, gray, gray.clone(), W, H, printed::add);
        assertEquals(1, printed.size());
        assertEquals(0, result.notes().get(2).writtenAccidental());
        assertEquals(score.notes().get(3), result.notes().get(3));
        assertEquals(0, result.notes().get(4).writtenAccidental());
        for (int y = 144; y < 158; y++) for (int x = 89; x <= 91; x++) ink(x, y);
        assertSame(score, PrintedAccidentalSpineRecovery.reconcileLedgerNaturals(
                score, labels, gray, gray.clone(), W, H, printed::add));
    }
}
