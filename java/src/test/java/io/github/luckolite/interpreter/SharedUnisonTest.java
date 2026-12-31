// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SharedUnisonTest {
    private static final int W = 256, H = 180;
    private static ScoreNoteEvent note(int x) {
        return new ScoreNoteEvent(0, (float) x / W, 4, 0, 1, 80f / H, false, 0, 1);
    }

    private static byte[] ink(boolean twins, boolean shaft) {
        byte[] p = new byte[W * H];
        Arrays.fill(p, (byte) 255);
        for (int x : new int[] {60, 184}) {
            for (int y = 74; y <= 86; y++)
                Arrays.fill(p, y * W + x - 18, y * W + x + (twins ? 19 : 1), (byte) 0);
            if (shaft) for (int y = 80; y <= 124; y++) p[y * W + x] = 0;
        }
        return p;
    }

    private static ScorePageInterpretation capture(byte[] source, ScoreNoteEvent... notes) {
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 10f / H, 141.2f / H)), List.of(notes));
        return ScoreSharedUnison.capture(score, ink(true, true), source, W, H);
    }

    @Test public void twoSharedShaftsRetainWrittenHeadsWithoutNewAttacks() {
        var notes = List.of(note(60), note(184));
        var page = capture(ink(true, true), notes.get(0), notes.get(1));
        assertEquals(notes, page.notes());
        assertEquals(2, page.expressiveEvents().size());
        for (int i = 0; i < 2; i++) {
            var mark = page.expressiveEvents().get(i);
            assertEquals(i, ScoreSharedUnison.owner(mark, notes));
            assertEquals(2, ScoreSharedUnison.targetMeasure(mark.offset(2)).orElseThrow());
        }
    }

    @Test public void rejectMissingHalfMissingShaftSingleOrAmbiguousOwner() {
        var rule = ink(true, true);
        for (int y : new int[]{74, 75, 85, 86}) Arrays.fill(rule, y * W, (y + 1) * W, (byte) 255);
        assertTrue(capture(rule, note(60), note(184)).expressiveEvents().isEmpty());
        assertTrue(capture(ink(true, false), note(60), note(184)).expressiveEvents().isEmpty());
        assertTrue(capture(ink(false, true), note(60), note(184)).expressiveEvents().isEmpty());
        assertTrue(capture(ink(true, true), note(60)).expressiveEvents().isEmpty());
        assertTrue(capture(ink(true, true), note(60), note(60), note(184)).expressiveEvents().isEmpty());
    }
}
