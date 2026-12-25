// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class InkedTriplePhrasesTest {
    private static final int W = 400, H = 200;
    private final byte[] ink = new byte[W*H];

    private static ScoreNoteEvent note(float x, int y, int step, int beams, float base, int dir) {
        return new ScoreNoteEvent(0, x, step, 0, 1, y/(float)H, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, base).withStemDirection(dir);
    }

    private static ScorePageInterpretation page(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.1f,.9f)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
    }

    private void rect(int x, int y, int w, int h) {
        for (int i=y; i<y+h; i++) Arrays.fill(ink,i*W+x,i*W+x+w,(byte)0);
    }

    @Test public void centeredSustainAndOpposingStemLaneBothCloseIndependently() {
        var held = note(.5f,150,-1,0,2,-1).withBeamDotsAndStem(0,1,-1,2);
        var row = List.of(note(.12f,70,6,1,0,1), note(.37f,70,6,0,1,1), held,
                note(.61f,80,5,0,1,1), note(.87f,70,6,1,0,1));
        var out = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        InkedTriplePhrases.place(row,List.of(),out);
        assertEquals(3,out.get(held).duration(),0);
        assertEquals(0,out.get(held).onset(),0);
        assertEquals(2.5,out.get(row.get(4)).onset(),0);
        out.clear();
        InkedTriplePhrases.place(row.subList(0,4),List.of(),out);
        assertTrue(out.isEmpty());
        InkedTriplePhrases.place(row,List.of(new ScoreRestEvent(0,.3f,.5f,.1f,0,1,.5)),out);
        assertTrue(out.isEmpty());
    }

    @Test public void fullSizeShaftsAndRestRequiredForClosingQuarters() {
        Arrays.fill(ink,(byte)255);
        var a = note(.15f,90,5,0,1,-1).withArticulations(NoteOrnament.GRACE);
        var b = note(.45f,80,6,0,1,-1).withFollowingRest(1);
        var page = page(List.of(a,b)).withRests(List.of(new ScoreRestEvent(0,.78f,.5f,.1f,0,1,1)));
        for (int x : new int[]{60,180}) {
            int y = x == 60 ? 90 : 80;
            rect(x-9,y-6,19,13);
            rect(x-5,y,3,55);
        }
        assertFalse(ScoreNoteTiming.grace(InkedTriplePhrases.apply(page,ink,W,H).notes().get(0)));
        assertTrue(ScoreNoteTiming.grace(InkedTriplePhrases.apply(page.withRests(List.of()),ink,W,H).notes().get(0)));
        Arrays.fill(ink,(byte)255);
        assertTrue(ScoreNoteTiming.grace(InkedTriplePhrases.apply(page,ink,W,H).notes().get(0)));
    }

    @Test public void separateShaftOnBeamNeedsTheInterveningRest() {
        Arrays.fill(ink,(byte)255);
        var page = page(List.of(note(.1f,80,6,2,0,0), note(.1f,120,2,2,0,0),
                note(.65f,110,3,1,0,1), note(.88f,70,7,0,1,0), note(.89f,110,3,1,0,1)));
        rect(260,65,97,10);
        rect(351,70,3,41);
        assertEquals(5,InkedTriplePhrases.apply(page,ink,W,H).notes().size());
        rect(150,82,4,38);
        var s = InkedTriplePhrases.apply(page,ink,W,H);
        assertEquals(4,s.notes().size());
        assertEquals(1,s.rests().size());
        assertEquals(1,s.notes().get(0).followingRestBeats(),0);
    }

    @Test public void terminalLedgerNeedsBothShaftAndHead() {
        Arrays.fill(ink,(byte)255);
        var page = page(List.of(note(.1f,115,3,1,0,1),note(.24f,130,1,1,0,1),
                note(.36f,140,0,1,0,1),note(.5f,150,-2,1,0,1),note(.64f,160,-3,1,0,1)));
        for (int x=40; x<=326; x++) rect(x,75+(x-40)/5,1,10);
        rect(235,157,43,6);
        rect(306,157,40,6);
        rect(324,128,3,49);
        assertEquals(5,InkedTriplePhrases.apply(page,ink,W,H).notes().size());
        rect(316,170,20,13);
        var s = InkedTriplePhrases.apply(page,ink,W,H);
        assertEquals(6,s.notes().size());
        assertEquals(-1,s.notes().get(3).staffStep());
        assertEquals(-3,s.notes().get(5).staffStep());
    }
}
