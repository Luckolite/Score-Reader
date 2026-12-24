// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharedFilledStemTest {
    private static final int W = 280, H = 320;
    private final byte[] ink = new byte[W * H];
    private final Map<ScoreNoteEvent, ScoreNoteEvent> changes = new HashMap<>();

    private ScoreNoteEvent event(int y, int beam, int hand) {
        int x = y == 160 ? 96 : 100;
        return new ScoreNoteEvent(0, x/(float) W, (190-y)/10, hand, 2, y/(float) H, false,
                0, beam, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beam == 0 ? 1 : 0)
                .withBeamAndStem(beam, 1);
    }

    private void rect(int x, int y, int w, int h, int color) {
        for (int i = y; i < y+h; i++) Arrays.fill(ink, i*W+x, i*W+x+w, (byte) color);
    }

    private void draw(int beams) {
        Arrays.fill(ink, (byte) 255);
        for (int y : new int[]{120, 160, 190}) rect(90, y-6, 20, 13, 0);
        rect(110, 50, 2, 141, 0);
        for (int i = 0; i < beams; i++) rect(110, 50+16*i, 65, 9, 0);
    }

    private boolean run(int beams, boolean peer) {
        var low = event(190, beams, 0);
        var mid = event(160, beams+1, 0);
        var top = event(120, beams, 0);
        var notes = new ArrayList<>(List.of(low, mid, top));
        if (peer) notes.add(event(260, 0, 1));
        return ArtificialHarmonics.sharedFilledStem(low, mid, notes, changes,
                new MeasureRegion(0, 1, 0, 1), 100, 20, ink, W, H);
    }

    @Test public void railCountBelongsToAllHeads() {
        draw(2);
        assertTrue(run(2, false));
        assertEquals(3, changes.size());
        for (var n : changes.values()) assertEquals(2, n.beamCount());
    }

    @Test public void bareStemAlsoRequiresParallelQuarter() {
        draw(0);
        assertFalse(run(1, false));
        assertTrue(run(1, true));
        for (var n : changes.values()) {
            assertEquals(0, n.beamCount());
            assertEquals(1f, n.unbeamedDurationBeats(), 0);
        }
    }

    @Test public void hollowHeadIsNotFilled() {
        draw(2);
        rect(96, 156, 10, 9, 255);
        assertFalse(run(2, false));
    }

    @Test public void brokenShaftOrCompetingRailPreventsRepair() {
        draw(2);
        rect(110, 145, 2, 6, 255);
        assertFalse(run(2, false));
        draw(3);
        assertFalse(run(2, true));
    }
}
