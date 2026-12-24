// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParallelPickupTest {
    private static final int W = 400, H = 240;

    private long count(int parts, int shift, int size, int meter) {
        var labels = new byte[W * H];
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < parts; i++) {
            int y = 40 + i * 80;
            int delta = shift * i;
            for (int x : new int[]{10 + delta, 32 + delta, 160 + delta, 280 + delta}) {
                boolean grace = x == 10 + delta;
                int radius = grace ? size : 7;
                for (int j = y - radius; j <= y + radius; j++)
                    Arrays.fill(labels, j * W + x - radius, j * W + x + radius + 1,
                            OmrMeasurePostProcessor.NOTEHEAD);
                notes.add(new ScoreNoteEvent(0, x / (float) W, grace ? 2 : 1, i, 3, y / (float) H,
                        false, 0, grace ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, grace ? 0 : 1)
                        .withStemDirection(1));
            }
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, meter, 4)));
        return RepeatedGraceFigure.betweenBeams(score, labels, W, H).notes().stream()
                .filter(ScoreNoteTiming::grace).count();
    }

    @Test public void independentCompactPickupsCloseBothBars() {
        assertEquals(2, count(2, 1, 4, 3));
    }

    @Test public void preserveSingleUnalignedFullSizeOrUnderfilledEntries() {
        assertEquals(0, count(1, 0, 4, 3));
        assertEquals(0, count(2, 9, 4, 3));
        assertEquals(0, count(2, 0, 7, 3));
        assertEquals(0, count(2, 0, 4, 4));
    }
}
