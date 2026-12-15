// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedQuarterSilenceTest {
    private static final int W = 600, H = 320;

    private static ScoreNoteEvent note(int x, int staff, int step, int duration) {
        return new ScoreNoteEvent(0, x / (float) W, step, staff, 2,
                ((staff == 0 ? 124 : 260) - step * 8f) / H,
                false, 0, staff, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration);
    }

    private static void shape(byte[] ink, int x) {
        for (int y = 0; y < 44; y++) {
            int left = y < 8 ? -1 : y < 19 ? -4 : y < 28 ? -2 : -8;
            int length = y < 8 ? 3 : y < 19 ? 12 : y < 28 ? 5 : y < 39 ? 13 : 4;
            int p = (66 + y) * W + x + left;
            Arrays.fill(ink, p, p + length, (byte) 0);
        }
    }

    private static List<BeamedHeadQuarterRests.QuarterPair> recover(List<ScoreNoteEvent> notes,
            byte[] ready, byte[] original) {
        return BeamedHeadQuarterRests.pairedUpperRests(notes, List.of(),
                List.of(new MeasureRegion(0, 1, .10f, .95f)),
                List.of(new SixteenthRestDetector.Staff(60, 124, 16, 0, 2)), ready, original, W, H);
    }

    @Test public void requireBothContoursAndProtectAnIndependentAttack() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++) notes.add(note(60 + i * 90, 1, 9, 0));
        notes.add(note(60, 0, 5, 1));
        var alias = note(240, 0, 2, 2);
        notes.add(alias);
        byte[] page = new byte[W * H];
        Arrays.fill(page, (byte) 245);
        for (int y = 60; y <= 124; y += 16) Arrays.fill(page, y * W, (y + 1) * W, (byte) 0);
        shape(page, 240);
        byte[] one = page.clone();
        shape(page, 420);
        assertTrue(recover(notes, page, one).isEmpty());
        assertTrue(recover(notes, one, page).isEmpty());
        var pairs = recover(notes, page, page.clone());
        assertEquals(1, pairs.size());
        assertSame(alias, pairs.get(0).alias());
        assertEquals(1, pairs.get(0).first().durationBeats(), 0);
        assertEquals(.70, pairs.get(0).second().positionInMeasure(), .02);
        notes.remove(alias);
        assertNull(recover(notes, page, page.clone()).get(0).alias());
        notes.add(note(240, 0, 2, 1));
        assertTrue(recover(notes, page, page.clone()).isEmpty());
    }
}
