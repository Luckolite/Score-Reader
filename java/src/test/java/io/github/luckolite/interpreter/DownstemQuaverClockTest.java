// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class DownstemQuaverClockTest {
    private static final int W = 1080, H = 200;
    private final byte[] gray = new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staff = List.of(
            new PlayingTechniqueDetector.Staff(60, 140, 20, 0, 1));

    private void box(int x, int y, int w, int h) {
        for (int v = y; v < y+h; v++) Arrays.fill(gray, v*W+x, v*W+x+w, (byte)0);
    }

    private ScorePageInterpretation example(boolean dotted) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var measures = new ArrayList<MeasureRegion>();
        Arrays.fill(gray, (byte)255);
        for (int m = 0; m < 3; m++) {
            measures.add(new MeasureRegion(m/3f, (m+1)/3f, .2f, .8f));
            int[] positions = m == 2 ? new int[]{35, 188, 284} : new int[]{40, 70, 122, 181, 211, 277};
            for (int j = 0; j < positions.length; j++) {
                int x = 360*m + positions[j];
                boolean quarter = m == 2 && j < 2;
                box(x-10, 70, 2, 53);
                box(x-9, 62, 19, 16);
                if (m != 2 && j%3 == 0) box(x-10, 113, 32, 10);
                if (j%3 == 2) for (int k = 1; k <= 19; k++)
                    box(x-10+k, 116-Math.round(.75f*k), 1, 10);
                if (m == 1 && j == 1) continue;
                notes.add(new ScoreNoteEvent(m, positions[j]/360f, 7, 0, 1, 70f/H,
                        false, dotted && m == 2 && j == 0 ? 1 : 0, quarter ? 0 : 2,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, quarter ? 1 : 0).withStemDirection(-1));
            }
        }
        return new ScorePageInterpretation(measures, notes);
    }

    @Test public void completeBeatsRecoverAnOmittedShaftAndKeepTheDot() {
        var page = example(true);
        var result = DownstemQuaverClock.apply(page, gray, W, H, staff);
        assertEquals(List.of(new ScoreMeterChange(0, 6, 8)), result.meterChanges());
        assertEquals(15, result.notes().size());
        assertEquals(7, result.notes().get(7).staffStep());
        assertEquals(1, result.notes().get(12).augmentationDots());
        assertEquals(1, result.notes().get(14).beamCount());
    }

    @Test public void incompleteClockAndUnlinkedMissingAttackRemainUntouched() {
        var page = example(false);
        assertSame(page, DownstemQuaverClock.apply(page, gray, W, H, staff));
        page = example(true);
        for (int v = 112; v < 124; v++) Arrays.fill(gray, v*W+393, v*W+416, (byte)255);
        assertSame(page, DownstemQuaverClock.apply(page, gray, W, H, staff));
    }
}
