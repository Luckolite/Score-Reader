// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleWholeRestTest {
    private static final int W = 500, H = 400;
    private static final List<PlayingTechniqueDetector.Staff> LINES = List.of(
            new PlayingTechniqueDetector.Staff(50,98,12,0,3),
            new PlayingTechniqueDetector.Staff(170,218,12,1,3),
            new PlayingTechniqueDetector.Staff(290,338,12,2,3));
    private static final ScoreRestEvent REST = new ScoreRestEvent(0,.5f,66.5f/H,6f/H,0,3,4);

    private static byte[] plate() {
        var g = new byte[W*H];
        Arrays.fill(g,(byte)255);
        for (int y = 50; y <= 98; y += 12)
            for (int i = 0; i < 2; i++) Arrays.fill(g,(y+i)*W+200,(y+i)*W+300,(byte)0);
        for (int y = 64; y <= 69; y++) Arrays.fill(g,y*W+242,y*W+258,(byte)0);
        return g;
    }

    private static ScorePageInterpretation page() {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of())
                .withRests(List.of(REST)).withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
    }

    @Test public void localRulesAndHangingBodyConfirmSilence() {
        var s = WholeRestMeterContext.apply(page(),plate(),W,H,LINES);
        assertTrue(s.rests().get(0).isFullMeasure());
        assertEquals(3, s.rests().get(0).resolvedDurationBeats(3), 0);
        assertEquals(REST.positionInMeasure(), s.rests().get(0).positionInMeasure(), 0);
        assertEquals(REST.pageY(), s.rests().get(0).pageY(), 0);
    }

    @Test public void requiresFiveRulesNoDotsAndNoConflictingContent() {
        var base = page();
        for (int y : new int[]{50,62,74,86,98,66}) {
            var g = plate();
            Arrays.fill(g,y*W,(y+2)*W,(byte)255);
            assertSame(base, WholeRestMeterContext.apply(base,g,W,H,LINES));
        }
        var dot = plate();
        dot[66*W+265] = (byte)200;
        assertSame(base, WholeRestMeterContext.apply(base,dot,W,H,LINES));
        var sound = new ScoreNoteEvent(0,.8f,3,0,3,.2f,false,0,0,2,1);
        for (var s : List.of(base.withNotes(List.of(sound), List.of(-1)),
                base.withRests(List.of(REST,REST)),base.withOpeningPickup(true),
                base.withMeterChanges(List.of(new ScoreMeterChange(0,4,4)))))
            assertSame(s, WholeRestMeterContext.apply(s,plate(),W,H,LINES));
    }
}
