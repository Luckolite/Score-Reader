// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RestEntryInkTest {
    private static final int W = 320, H = 400;
    private final byte[] gray = new byte[W * H];

    public RestEntryInkTest() {
        Arrays.fill(gray, (byte) 255);
    }

    private ScorePageInterpretation apply(ScorePageInterpretation p) {
        return RestEntryInk.apply(p, gray, W, H, List.of(
                new PlayingTechniqueDetector.Staff(48, 112, 16, 0, 3),
                new PlayingTechniqueDetector.Staff(168, 232, 16, 1, 3),
                new PlayingTechniqueDetector.Staff(288, 352, 16, 2, 3)));
    }

    private ScorePageInterpretation center(boolean peer) {
        var alias = new ScoreNoteEvent(0, .5f, 5, 1, 3, .48f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);
        var rests = new ArrayList<ScoreRestEvent>();
        rests.add(ScoreRestEvent.fullMeasure(0, .5f, .18f, .02f, 0, 3));
        if (peer) rests.add(ScoreRestEvent.fullMeasure(0, .5f, .78f, .02f, 2, 3));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(alias))
                .withRests(rests);
    }

    private void block() {
        for (int y = 188; y <= 196; y++) Arrays.fill(gray, y*W+150, y*W+171, (byte)0);
    }

    @Test public void twoIndependentWholeRestsAndPrintedBlock() {
        block();
        var result = apply(center(true));
        assertTrue(result.notes().isEmpty());
        assertEquals(3, result.rests().size());
        assertTrue(result.rests().get(2).isFullMeasure());
        assertEquals(0, result.clockContextSource().noteCount());
        assertEquals(3, result.clockContextSource().restCount());
    }

    @Test public void singlePeerDoesNotDiscardNote() {
        block();
        var p = center(false);
        assertSame(p, apply(p));
    }

    @Test public void requireLocalInk() {
        var p = center(true);
        assertSame(p, apply(p));
    }

    private void symbol(int y) {
        for (int v = -20; v <= 20; v++) for (int u = -9; u <= 9; u++)
            if (Math.abs(u + .24*v) < 3 || Math.abs(v+12) <= 3 || Math.abs(v-2) <= 3)
                gray[(y+v)*W+60+u] = 0;
    }

    private ScorePageInterpretation row(int count) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < count; i++)
            notes.add(new ScoreNoteEvent(0, (55+35*i)/280f, 4, 1, 3, .5f, false, 0, 2)
                    .withStemDirection(-1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(.125f, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)))
                .withRests(List.of(new ScoreRestEvent(0, 20f/280, 88f/H, 42f/H, 0, 3, .25)));
    }

    @Test public void repeatedOpeningSixteenth() {
        symbol(88);
        symbol(208);
        var result = apply(row(7));
        assertEquals(2, result.rests().size());
        assertEquals(.25f, result.notes().get(0).leadingRestBeats(), 0);
        assertSame(result, apply(result));
    }

    @Test public void noLocalCopy() {
        symbol(88);
        var p = row(7);
        assertSame(p, apply(p));
    }

    @Test public void doNotFillIncompleteRuns() {
        symbol(88);
        symbol(208);
        var p = row(6);
        assertSame(p, apply(p));
    }
}
