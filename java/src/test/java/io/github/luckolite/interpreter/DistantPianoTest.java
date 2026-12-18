// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DistantPianoTest {
    private static final int WIDTH = 1000, HEIGHT = 1100;

    private DistantPiano.Reading page(int[] pulses, int upperClef, boolean printed,
            List<ScoreMeterChange> meters) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int bar = 0; bar < pulses.length; bar++) {
            int row = bar / 4, col = bar % 4;
            float top = .06f + .31f * row, left = .1f + col * .2f;
            bars.add(new MeasureRegion(left + .002f, left + .198f, top, top + .22f));
            if (printed && col > 0)
                for (int y = Math.round(HEIGHT * top); y <= Math.round(HEIGHT * (top + .22f)); y++)
                    gray[y * WIDTH + Math.round(left * WIDTH)] = 0;
            for (int hand = 0; hand < 2; hand++) {
                for (int i = 0; i < 2 * pulses[bar]; i++) {
                    var note = new ScoreNoteEvent(bar, (i + .5f) / (2 * pulses[bar]), i, hand, 2,
                            top + hand * .1f, false, 0).withBeamCount(1)
                            .withClef(hand == 0 ? upperClef : ScoreNoteEvent.CLEF_BASS);
                    notes.add(note);
                    // Two vertically aligned heads are one attack.
                    notes.add(new ScoreNoteEvent(bar, note.positionInMeasure() + .004f, i + 2, hand, 2,
                            note.pageY() - .01f, false, 0).withBeamCount(1).withClef(note.clefBottomDiatonic()));
                }
            }
        }
        var score = new ScorePageInterpretation(bars, notes, 0, List.of(new ScoreKeyChange(0, 1)), List.of(), meters);
        return DistantPiano.inspect(score, gray, gray, WIDTH, HEIGHT);
    }

    @Test public void requiresRepeatedIndependentHandsAndPrintedDividers() {
        int[] two = {2,2,2,2,2,2,2,2};
        assertEquals(2, page(two, ScoreNoteEvent.CLEF_TREBLE, true, List.of()).quarters());
        assertFalse(page(two, ScoreNoteEvent.CLEF_TREBLE, false, List.of()).credible());
        assertFalse(page(two, ScoreNoteEvent.CLEF_BASS, true, List.of()).credible());
        assertFalse(page(two, ScoreNoteEvent.CLEF_UNKNOWN, true, List.of()).credible());
    }

    @Test public void preservesPrintedMeterAndRejectsConflictingSystems() {
        int[] three = {3,3,3,3,3,3,3,3};
        assertEquals(3, page(three, ScoreNoteEvent.CLEF_TREBLE, true, List.of()).quarters());
        var explicit = page(three, ScoreNoteEvent.CLEF_TREBLE, true, List.of(new ScoreMeterChange(0, 3, 4)));
        assertTrue(explicit.credible());
        assertEquals(0, explicit.quarters());
        assertFalse(page(three, ScoreNoteEvent.CLEF_TREBLE, true, List.of(new ScoreMeterChange(0, 6, 8))).credible());
        assertFalse(page(three, ScoreNoteEvent.CLEF_TREBLE, true, List.of(new ScoreMeterChange(2, 3, 4))).credible());
        assertFalse(page(new int[]{2,2,2,2,3,3,3,3}, ScoreNoteEvent.CLEF_TREBLE, true, List.of()).credible());
    }
}
