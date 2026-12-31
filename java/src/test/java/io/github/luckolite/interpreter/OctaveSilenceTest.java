// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OctaveSilenceTest {
    private static ScorePageInterpretation bar(int dir, double tail) {
        var a = new ScoreNoteEvent(0, .06f, 1, 0, 2, .4f, false, 0, 3, 2, 0).withStemDirection(1);
        var b = new ScoreNoteEvent(0, .06f, 8, 0, 2, .3f, false, 1, 1, 2, 0).withStemDirection(dir);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)), List.of(a,b))
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)))
                .withRests(List.of(new ScoreRestEvent(0, .2f, .4f, .05f, 0, 2, .25),
                        new ScoreRestEvent(0, .4f, .4f, .05f, 0, 2, .5),
                        new ScoreRestEvent(0, .6f, .4f, .05f, 0, 2, tail)));
    }

    @Test public void literalSilenceClosesOneFlaggedOctave() {
        var score = bar(0, 1);
        var result = PrintedBeamCompletion.closeFlaggedOctaves(score);
        for (var note : result.notes()) {
            assertEquals(2, note.beamCount());
            assertEquals(0, note.augmentationDots());
        }
        assertEquals(score.rests(), result.rests());
        assertSame(result, PrintedBeamCompletion.closeFlaggedOctaves(result));
    }

    @Test public void preservesIndependentVoicesAndIncompleteMeasures() {
        for (var score : List.of(bar(-1, 1), bar(1, .5), bar(0, 1).withMeterChanges(List.of())))
            assertSame(score, PrintedBeamCompletion.closeFlaggedOctaves(score));
    }
}
