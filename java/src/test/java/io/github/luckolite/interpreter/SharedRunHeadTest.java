// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharedRunHeadTest {
    private static final int W = 400, H = 400;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(60, 140, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(280, 360, 20, 1, 2));

    private static ScorePageInterpretation phrase() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            float x = (i+.5f)/8;
            if (i == 3) {
                notes.add(new ScoreNoteEvent(0, x, -1, 0, 2, 150f/H, false, 0, 0, 2, 1));
                continue;
            }
            notes.add(new ScoreNoteEvent(0, x, 3, 0, 2, 110f/H, false, 0, 2, 2, 0).withStemDirection(1));
            notes.add(new ScoreNoteEvent(0, x, 5, 1, 2, 310f/H, false, 0, 2, 2, 0).withStemDirection(-1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
    }

    @Test public void bridgeToSecondStaffMustBeContinuous() {
        var page = phrase();
        var g = new byte[W*H];
        Arrays.fill(g, (byte)255);
        for (int y = 50; y <= 150; y++) g[y*W+185] = 0;
        for (int y = 150; y <= 205; y++) g[y*W+165] = 0;
        assertSame(page, UnisonPhraseInk.apply(page, null, g, W, H, STAFFS));
        for (int y = 205; y <= 375; y++) g[y*W+165] = 0;
        var result = UnisonPhraseInk.apply(page, null, g, W, H, STAFFS);
        assertEquals(16, result.notes().size());
        var a = result.notes().get(6);
        var b = result.notes().get(7);
        assertEquals(1, a.stemDirection());
        assertEquals(-1, b.stemDirection());
        var placed = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        SharedSubdivisionGrid.alignedSixteenths(result.notes(), placed);
        assertEquals(16, placed.size());
        assertEquals(.75, placed.get(a).onset(), 0);
        assertEquals(placed.get(a), placed.get(b));
        assertSame(result, UnisonPhraseInk.apply(result, null, g, W, H, STAFFS));
        var unrelated = new ArrayList<>(result.notes());
        unrelated.set(7, b.withStaffStep(0));
        placed.clear();
        SharedSubdivisionGrid.alignedSixteenths(unrelated, placed);
        assertTrue(placed.isEmpty());
    }
}
