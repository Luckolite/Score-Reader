// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class LoopedDownFlagsTest {
    private static final int W = 880, H = 200;
    private final byte[] gray = new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staff =
            List.of(new PlayingTechniqueDetector.Staff(50,130,20,0,1));

    private void box(int x, int y, int w, int h) {
        for (int i = y; i < y+h; i++) Arrays.fill(gray,W*i+x,W*i+x+w,(byte)0);
    }

    private ScorePageInterpretation page(boolean bend, boolean omitted) {
        Arrays.fill(gray,(byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 5; i++) box(0,50+i*20,W,2);
        for (int i = 0; i < 6; i++) {
            int x = 85 + 140*i;
            box(x-7,73,15,15);
            box(x+9,82,3,55);
            if (i != 1 && i != 4) {
                box(x+32,80,3,52);
                if (bend) box(x+9,130,26,5);
            }
            if (!omitted || i != 3) notes.add(new ScoreNoteEvent(0,(float)x/W,5,0,1,80f/H,
                    false,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes);
    }

    @Test public void pairedArmsAndJoinedBendsRecoverOnlyPrintedFlags() {
        var score = page(true,false);
        var result = LoopedDownFlags.apply(score,gray,W,H,staff);
        assertEquals(List.of(1,0,1,1,0,1),result.notes().stream().map(ScoreNoteEvent::beamCount).toList());
        var empty = page(false,false);
        assertSame(empty,LoopedDownFlags.apply(empty,gray,W,H,staff));
    }

    @Test public void missingFlagNeedsUniqueBodyAndLocalRules() {
        var score = page(true,true);
        var result = LoopedDownFlags.apply(score,gray,W,H,staff);
        assertEquals(6,result.notes().size());
        assertEquals(5,result.notes().get(3).staffStep());
        for (int i = 73; i <= 87; i++) Arrays.fill(gray,W*i+498,W*i+513,(byte)255);
        assertSame(score,LoopedDownFlags.apply(score,gray,W,H,staff));
    }

    @Test public void sharpMustHaveTwoCrossbars() {
        Arrays.fill(gray,(byte)255);
        var ink = new LoopedDownFlags.Ink(gray,W,H,20);
        box(190,49,2,60);
        box(200,49,2,60);
        box(185,70,22,4);
        assertFalse(ink.sharp(200,80));
        box(185,86,22,4);
        assertTrue(ink.sharp(200,80));
    }

    private static final List<PlayingTechniqueDetector.Staff> ROWS=List.of(
            new PlayingTechniqueDetector.Staff(50,130,20,0,3),
            new PlayingTechniqueDetector.Staff(136,164,7,1,3),
            new PlayingTechniqueDetector.Staff(170,198,7,2,3));

    private ScorePageInterpretation centeredFlags(boolean turn,boolean dot) {
        Arrays.fill(gray,(byte)255);
        for (int j=0;j<5;j++) box(0,50+j*20,W,1);
        var notes=new ArrayList<ScoreNoteEvent>();
        int[] xs={110,245,424,566,720};
        for (int j=0;j<xs.length;j++) {
            int x=xs[j],y=70;
            box(x-8,y-8,17,17);
            box(x+1,y,3,60);
            if (j>=2) {
                box(x+42,y-20,3,77);
                if (turn) box(x+2,y+52,42,6);
            }
            if (j==1 && dot) box(x+77,y-13,7,7);
            notes.add(new ScoreNoteEvent(0,x/(float)W,6,0,3,y/(float)H,false,0,0,2,1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes);
    }

    @Test public void centeredTurnsAndDotMustCloseWithoutAConnectingBeam() {
        var input=centeredFlags(true,true);
        var result=LoopedDownFlags.ensemble(input,null,gray,gray.clone(),W,H,ROWS);
        assertNotSame(input,result);
        double[] expected={1,1.5,.5,.5,.5};
        for (int i=0;i<expected.length;i++) assertEquals(expected[i],ScoreNoteTiming.writtenDurationBeats(result.notes().get(i)),0);
        assertSame(input,LoopedDownFlags.ensemble(input,new ScoreMeterChange(0,6,8),gray,gray.clone(),W,H,ROWS));
        assertSame(input,LoopedDownFlags.ensemble(input,null,gray,gray,W,H,ROWS));
        box(425,122,144,8);
        assertSame(input,LoopedDownFlags.ensemble(input,null,gray,gray.clone(),W,H,ROWS));
    }

    @Test public void straightShaftMissingDotAndOwnedRestStayUnchanged() {
        var input=centeredFlags(false,true);
        assertSame(input,LoopedDownFlags.ensemble(input,null,gray,gray.clone(),W,H,ROWS));
        input=centeredFlags(true,false);
        byte[] raw=gray.clone();
        input=centeredFlags(true,true);
        assertSame(input,LoopedDownFlags.ensemble(input,null,gray,raw,W,H,ROWS));
        input=input.withRests(List.of(new ScoreRestEvent(0,.4f,.5f,.1f,0,3,.5)));
        assertSame(input,LoopedDownFlags.ensemble(input,null,gray,gray.clone(),W,H,ROWS));
    }

    @Test public void missingInteriorQuarterNeedsItsOwnDotAndBothPhysicalArms() {
        var full=centeredFlags(true,true);
        var notes=new ArrayList<>(full.notes());
        notes.remove(1);
        var page=new ScorePageInterpretation(full.measures(),notes);
        var result=LoopedDownFlags.ensemble(page,null,gray,gray.clone(),W,H,ROWS);
        assertEquals(5,result.notes().size());
        assertEquals(5,result.clockContextSource().noteCount());
        assertEquals(1.5,ScoreNoteTiming.writtenDurationBeats(result.notes().get(1)),0);
        centeredFlags(true,false);
        assertSame(page,LoopedDownFlags.ensemble(page,null,gray,gray.clone(),W,H,ROWS));
    }

    private ScorePageInterpretation returningLine(boolean bend,int omit) {
        Arrays.fill(gray,(byte)255);
        for (int j=0;j<5;j++) box(0,50+20*j,W,1);
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int j=0;j<7;j++) {
            int x=85+106*j,y=j==6?110:70;
            box(x-8,y-8,17,17);
            if (j==6) box(x+1,y-60,3,60);
            else {
                box(x+1,y,3,60);
                box(x+42,y-20,3,77);
                if (bend || j!=2) box(x+2,y+52,42,6);
            }
            if (j<omit) continue;
            notes.add(new ScoreNoteEvent(0,x/(float)W,j==6?2:6,0,3,y/(float)H,false,0,0,2,1)
                    .withStemDirection(j==6?1:0));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes);
    }

    @Test public void returningFlagsDoNotShareARailWithTheUpwardQuarter() {
        var page=returningLine(true,3);
        var result=LoopedDownFlags.ensemble(page,null,gray,gray.clone(),W,H,ROWS);
        assertEquals(List.of(1,1,1,1,1,1,0),result.notes().stream().map(ScoreNoteEvent::beamCount).toList());
        assertEquals(7,result.clockContextSource().noteCount());
        assertSame(page.notes().get(3),result.notes().get(6));
        var raw=gray.clone();
        returningLine(false,3);
        assertSame(page,LoopedDownFlags.ensemble(page,null,gray,raw,W,H,ROWS));
        assertSame(page,LoopedDownFlags.ensemble(page,null,raw,gray,W,H,ROWS));
    }

    @Test public void anIsolatedDotCannotBeAbsorbedIntoAFlag() {
        var page=returningLine(true,0);
        var notes=new ArrayList<>(page.notes());
        notes.set(2,notes.get(2).withBeamDotsAndStem(0,1,0,1));
        var dotted=new ScorePageInterpretation(page.measures(),notes);
        box(85+106*2+65,60,7,7);
        assertSame(dotted,LoopedDownFlags.ensemble(dotted,null,gray,gray.clone(),W,H,ROWS));
    }
}
