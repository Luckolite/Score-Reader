// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RestBeforeEntranceTest {
    private static final int W = 800, H = 420;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(60, 140, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(240, 320, 20, 1, 2));
    private final byte[] gray = new byte[W * H];

    private ScorePageInterpretation source(boolean sloped, int stem) {
        Arrays.fill(gray, (byte) 255);
        for (int dy = -4; dy <= 26; dy++) {
            int x = 392 + (sloped ? Math.min(4, (dy - 6) / 3) : 0);
            if (dy < 6 || dy >= 20) Arrays.fill(gray, (100 + dy) * W + 385, (100 + dy) * W + 400, (byte) 0);
            else Arrays.fill(gray, (100 + dy) * W + x, (100 + dy) * W + x + 3, (byte) 0);
        }
        var first = new ScoreNoteEvent(0,.5f,5,0,2,100f/H,false,0,1,2,0)
                .withStemDirection(stem).withLeadingRest(2).withFollowingRest(.5f);
        var entrance = new ScoreNoteEvent(0,.87f,2,0,2,120f/H,false,0,1,2,0).withStemDirection(1);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.05f,.9f)),
                List.of(first, entrance)).withRests(List.of(
                new ScoreRestEvent(0,.1f,.2f,.05f,0,2,2),
                new ScoreRestEvent(0,.7f,.2f,.05f,0,2,.5)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation score) {
        return RestBeforeEntrance.apply(score, null, gray, W, H, STAFFS);
    }

    @Test public void countEachPrintedRestExactlyOnce() {
        var score = source(true, 0);
        var result = read(score);
        assertEquals(1, result.notes().size());
        assertEquals(3.5, result.notes().get(0).leadingRestBeats(), 0);
        assertEquals(3, result.rests().size());
        assertSame(score.rests().get(1), result.rests().get(1));
        assertEquals(1, result.rests().get(2).durationBeats(), 0);
        assertSame(result, read(result));
    }

    @Test public void respectStemsAndContradictoryMeters() {
        var real = source(true, 1);
        assertSame(real, read(real));
        var shaft = source(false, 0);
        assertSame(shaft, read(shaft));
        var shortBar = source(true, 0).withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        assertSame(shortBar, read(shortBar));
    }
    @Test public void doubleFlagClassificationStillRequiresTheRestContour() {
        var score = source(true, 0);
        var input = score.withNotes(List.of(score.notes().get(0).withBeamCount(2), score.notes().get(1)),
                List.of(0, 1));
        assertEquals(3.5, read(input).notes().get(0).leadingRestBeats(), 0);
        source(false, 0);
        assertSame(input, read(input));
    }
}
