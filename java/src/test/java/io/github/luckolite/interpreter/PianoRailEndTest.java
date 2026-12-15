// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PianoRailEndTest {
    private static final int W = 560, H = 320;

    private static ScoreNoteEvent note(int x, int y, int beams, int stem) {
        return new ScoreNoteEvent(0, x / (float) W, 6, 0, 2, y / (float) H, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, ScoreNoteEvent.CLEF_TREBLE)
                .withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> read(int candidateY, boolean missingRail) {
        var notes = new ArrayList<ScoreNoteEvent>();
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int group = 0; group < 3; group++) {
            int left = 40 + group * 170;
            for (int i = 0; i < 4; i++) {
                int axis = left + i * 40;
                for (int y = 80; y < 157; y++)
                    Arrays.fill(ink, y * W + axis - 1, y * W + axis + 2, (byte) 10);
                notes.add(note(axis + 10, 80, group == 0 && i == 3 ? 1 : 2, -1));
            }
            for (int y : new int[] {140, 156})
                for (int row = y - 5; row <= y + 5; row++)
                    Arrays.fill(ink, row * W + left, row * W + left + 121, (byte) 10);
        }
        byte[] original = ink.clone();
        if (missingRail) Arrays.fill(original, 150 * W, 163 * W, (byte) 255);
        notes.add(11, note(494, candidateY, 1, 1));
        var owners = new ArrayList<>(notes);
        var result = ShortSixteenthMeasure.removeQuartetRailHeads(notes, owners,
                List.of(new MeasureRegion(0, 1, 0, 1)), List.of(),
                List.of(new SixteenthRestDetector.Staff(80, 160, 20, 0, 2)), ink, original, W, H);
        assertEquals(result.size(), owners.size());
        assertSame(notes.get(12), owners.get(owners.size() - 1));
        return result;
    }

    @Test public void sharedShaftAndSixRailsRestoreTwelveAttacks() {
        var result = read(142, false);
        assertEquals(12, result.size());
        assertTrue(result.stream().allMatch(n -> n.beamCount() == 2));
    }

    @Test public void independentHeadAndMissingSourceBeamPreserveVoice() {
        assertEquals(13, read(121, false).size());
        assertEquals(13, read(142, true).size());
    }
}
