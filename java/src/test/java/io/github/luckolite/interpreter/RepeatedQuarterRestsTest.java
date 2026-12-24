// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedQuarterRestsTest {
    private static final int W = 640, H = 500, S = 16, Y = 380;
    private final byte[] g = new byte[W * H], labels = new byte[W * H];

    public RepeatedQuarterRestsTest() {
        Arrays.fill(g, (byte) 255);
        rest(200);
    }

    private void rest(int x) {
        rest(x, Y);
    }

    private void rest(int x, int middle) {
        int[][] bands = {{-26,-2,2},{-21,1,4},{-12,2,6},{-6,-2,6},{5,-2,5},
                {9,-4,8},{21,-6,3}};
        for (int[] b : bands)
            for (int v = b[0]-3; v <= b[0]+3; v++)
                for (int u = b[1]-b[2]; u <= b[1]+b[2]; u++)
                    g[(middle + v) * W + x + u] = 0;
    }

    private static ScoreNoteEvent note(int step, int x) {
        return new ScoreNoteEvent(0, (float) x/W, step, 2, 3, (Y + (4-step)*8f)/H, false, 0, 1);
    }

    private static ScorePageInterpretation input(int direction) {
        var notes = List.of(note(9, 60).withStemDirection(-1).withFollowingRest(.5f),
                note(0, 60).withStemDirection(-1).withFollowingRest(.5f),
                note(4, 200).withStemDirection(direction), note(2, 480).withBeamAndStem(0, 1, 1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withRests(List.of(new ScoreRestEvent(0, 130f/W, (float)Y/H, 32f/H, 2, 3, .5)));
    }

    private ScorePageInterpretation apply(ScorePageInterpretation p) {
        return RepeatedQuarterRests.apply(p, labels, g, W, H, List.of(
                new PlayingTechniqueDetector.Staff(40, 104, S, 0, 3),
                new PlayingTechniqueDetector.Staff(170, 234, S, 1, 3),
                new PlayingTechniqueDetector.Staff(Y-32, Y+32, S, 2, 3)));
    }

    @Test public void oneGlyphIsInsufficient() {
        var p = input(0);
        assertSame(p, apply(p));
    }

    @Test public void stemmedAttackIsRetained() {
        rest(340);
        var p = input(1);
        assertSame(p, apply(p));
    }

    @Test public void repeatedSilhouettesRestoreOnlyRests() {
        rest(340);
        var p = apply(input(0));
        assertEquals(3, p.notes().size());
        assertEquals(3, p.rests().size());
        assertEquals(3, p.clockContextSource().noteCount());
        assertEquals(3, p.clockContextSource().restCount());
    }

    @Test public void restoreHeadAtItsPrintedPosition() {
        rest(340);
        for (int y = Y-14; y <= Y-2; y++) for (int x = 52; x <= 68; x++) {
            g[y*W+x] = 0;
            labels[y*W+x] = OmrMeasurePostProcessor.NOTEHEAD;
        }
        var p = apply(input(0));
        assertEquals(4, p.notes().size());
        assertEquals(5, p.notes().get(1).staffStep());
        assertEquals(60f/W, p.notes().get(1).positionInMeasure(), 0);
        assertEquals(4, p.clockContextSource().noteCount());
    }

    @Test public void everyPartNeedsAVisibleClosingQuarter() {
        var lines = new java.util.ArrayList<PlayingTechniqueDetector.Staff>();
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 3; i++) {
            int middle = 100 + 140 * i;
            lines.add(new PlayingTechniqueDetector.Staff(middle - 32, middle + 32, S, i, 3));
            notes.add(new ScoreNoteEvent(0, .1f, 4, i, 3, (float) middle / H, false, 0, 0, 2, 2));
            notes.add(new ScoreNoteEvent(0, .6f, 4, i, 3, (float) middle / H, false, 0, 0, 2, 1)
                    .withFollowingRest(i == 0 ? .25f : 0));
            if (i != 2) rest(544, middle);
        }
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 2)))
                .withRests(List.of(new ScoreRestEvent(0, .85f, .2f, .1f, 0, 3, .25)));
        assertSame(page, RepeatedQuarterRests.apply(page, labels, g, W, H, lines));
        rest(544, Y);
        var result = RepeatedQuarterRests.apply(page, labels, g, W, H, lines);
        assertEquals(3, result.rests().size());
        assertEquals(3, result.clockContextSource().restCount());
        for (var r : result.rests()) assertEquals(1, r.durationBeats(), 0);
        for (int i = 1; i < 6; i += 2) assertEquals(1, result.notes().get(i).followingRestBeats(), 0);
        assertSame(result, RepeatedQuarterRests.apply(result, labels, g, W, H, lines));
    }

    @Test public void leaveIncompletePartUntouchedWhenAllClosingRestsAreVisible() {
        var lines = new java.util.ArrayList<PlayingTechniqueDetector.Staff>();
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++) {
            int middle = 60 + 120 * i;
            lines.add(new PlayingTechniqueDetector.Staff(middle - 32, middle + 32, S, i, 4));
            notes.add(new ScoreNoteEvent(0, .1f, 4, i, 4, (float) middle / H, false, 0, 0, 2, 2)
                    .withFollowingRest(i == 0 ? 1 : 0));
            if (i > 0) notes.add(new ScoreNoteEvent(0, .6f, 4, i, 4, (float) middle / H, false, 0, 0, 2, 1)
                    .withFollowingRest(i == 1 ? .25f : 0));
            if (i > 0) rest(544,middle);
        }
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 2)))
                .withRests(List.of(new ScoreRestEvent(0,.85f,.12f,.1f,0,4,1),
                        new ScoreRestEvent(0,.85f,.36f,.1f,1,4,.25)));
        assertSame(page, RepeatedQuarterRests.closing(page,g,W,H,lines));
        rest(544,60);
        var result = RepeatedQuarterRests.closing(page,g,W,H,lines);
        assertEquals(4,result.rests().size());
        assertEquals(7,result.notes().size());
        assertEquals(notes.get(0),result.notes().get(0));
        assertEquals(page.rests().get(0),result.rests().get(0));
        assertEquals(1,result.notes().get(2).followingRestBeats(),0);
        var fewer = page.withRests(List.of(page.rests().get(1)));
        assertSame(fewer,RepeatedQuarterRests.closing(fewer,g,W,H,lines));
    }

    @Test public void fragmentRequiresMatchingRestAndClearEnds() {
        var rows = List.of(new PlayingTechniqueDetector.Staff(40, 104, S, 0, 3),
                new PlayingTechniqueDetector.Staff(170, 234, S, 1, 3),
                new PlayingTechniqueDetector.Staff(Y-32, Y+32, S, 2, 3));
        int x = 200, y = Y-8;
        for (int j = y-9; j <= y+9; j++) Arrays.fill(labels, j*W+x-6, j*W+x+7, OmrMeasurePostProcessor.SYMBOL);
        for (int j = y-2; j <= y+2; j++) Arrays.fill(labels, j*W+x-2, j*W+x+3, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(RepeatedQuarterRests.embeddedQuarter(labels,g,W,H,25,x,y,rows));
        rest(x,202);
        assertTrue(RepeatedQuarterRests.embeddedQuarter(labels,g,W,H,25,x,y,rows));
        assertFalse(RepeatedQuarterRests.embeddedQuarter(labels,g,W,H,140,x,y,rows));
        for (int j = Y; j < Y+40; j++) g[j*W+x+5] = 0;
        assertFalse(RepeatedQuarterRests.embeddedQuarter(labels,g,W,H,25,x,y,rows));
        assertFalse(RepeatedQuarterRests.embeddedQuarter(labels,g,W,H,25,0,y,rows));
    }
}
