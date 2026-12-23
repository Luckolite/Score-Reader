// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedBarEntranceTest {
    private static final int WIDTH = 960, HEIGHT = 400;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(70, 150, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(240, 320, 20, 1, 2));

    private static ScorePageInterpretation page() {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .0625f, 4, 1, 2, .7f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2));
        for (int bar = 0; bar < 2; bar++) for (int i = bar == 0 ? 1 : 0; i < 8; i++) {
            for (int step : i == 0 ? new int[]{0, 2} : new int[]{i % 3}) {
                notes.add(new ScoreNoteEvent(bar, (i + .5f) / 8, step, 0, 2,
                        (150 - 10 * step) / (float) HEIGHT, false, 0, bar == 0 && i == 1 ? 1 : 2,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, .1f, .9f),
                new MeasureRegion(.5f, 1, .1f, .9f)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    private static byte[] raster(boolean shaft, boolean both) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int x : new int[]{30, 510}) {
            for (int y : new int[]{150, 130}) {
                if (!both && x == 30 && y == 150) continue;
                for (int dy = -10; dy <= 10; dy++) for (int dx = -13; dx <= 13; dx++)
                    if (dx * dx * 100 + dy * dy * 169 <= 16900) gray[(y + dy) * WIDTH + x + dx] = 0;
            }
            if (shaft) for (int y = 70; y < 150; y++) gray[y * WIDTH + x + 11] = 0;
        }
        return gray;
    }

    @Test public void aCompleteParallelBarAndBothHeadsProveTheMissingAttack() {
        var score = page();
        var fixed = RepeatedBarEntrance.apply(score, raster(true, true), WIDTH, HEIGHT, STAFFS);
        assertEquals(score.notes().size() + 2, fixed.notes().size());
        assertEquals(0, fixed.notes().get(0).staffStep());
        assertEquals(2, fixed.notes().get(1).staffStep());
        assertEquals(2, fixed.notes().get(3).beamCount());
        assertEquals(fixed.notes().size(), fixed.clockContextSource().noteCount());
        assertSame(fixed, RepeatedBarEntrance.apply(fixed, raster(true, true), WIDTH, HEIGHT, STAFFS));
    }

    @Test public void neitherASingleHeadNorAnUnstemmedPairCanSupplyTheChord() {
        var score = page();
        assertSame(score, RepeatedBarEntrance.apply(score, raster(true, false), WIDTH, HEIGHT, STAFFS));
        assertSame(score, RepeatedBarEntrance.apply(score, raster(false, true), WIDTH, HEIGHT, STAFFS));
    }
}
