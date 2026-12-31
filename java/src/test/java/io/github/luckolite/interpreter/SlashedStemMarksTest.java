// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SlashedStemMarksTest {
    private final byte[] ink = new byte[800 * 220];
    private final List<PlayingTechniqueDetector.Staff> staff =
            List.of(new PlayingTechniqueDetector.Staff(70,150,20,0,1));

    private void slash(int x, int y, int span) {
        for (int i=-span; i<=span; i++)
            for (int j=-3; j<=3; j++) ink[(y+j-Math.round(.42f*i))*800+x+i] = 0;
    }

    private ScorePageInterpretation score() {
        var notes = new ArrayList<ScoreNoteEvent>();
        Arrays.fill(ink,(byte)246);
        for (int m=0; m<2; m++) {
            int start=m*400;
            for (int relative : List.of(110,290)) {
                int x=start+relative;
                for (int y=84; y<97; y++) Arrays.fill(ink,y*800+x-10,y*800+x+9,(byte)0);
                for (int y=90; y<140; y++) ink[y*800+x-10]=0;
                slash(x-10,120,18);
                slash(x-10,135,18);
                if (relative==290) {
                    int pos=x-40;
                    slash(pos,83,10);
                    slash(pos,97,10);
                    for (int y=60; y<=120; y++) ink[y*800+pos-5]=ink[y*800+pos+5]=0;
                    notes.add(new ScoreNoteEvent(m,(relative-40)/400f,6,0,1,90/220f,false));
                }
                notes.add(new ScoreNoteEvent(m,(relative-10)/400f,3,0,1,120/220f,false));
                notes.add(new ScoreNoteEvent(m,relative/400f,6,0,1,90/220f,false));
            }
        }
        var src = new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(),notes.size(),2,0,
                List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,.5f,0,1),
                new MeasureRegion(.5f,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4))).withClockContextSource(src);
    }

    private ScorePageInterpretation read(ScorePageInterpretation original) {
        return SlashedStemMarks.apply(original,ink,800,220,staff);
    }

    @Test public void retainAccidentalAndSubdivisions() {
        var revised = read(score());
        assertEquals(4,revised.notes().size());
        assertEquals(4,revised.clockContextSource().noteCount());
        for (var n:revised.notes()) {
            assertEquals(2, NoteOrnament.tremoloBeams(n.articulations()));
            assertEquals(1, n.unbeamedDurationBeats(),0);
            assertEquals(0, n.beamCount());
        }
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP,revised.notes().get(1).writtenAccidental());
    }

    @Test public void continuingRailRejectsTremolo() {
        var original = score();
        slash(100,120,45);
        assertSame(original,read(original));
    }

    @Test public void independentWitnessRequired() {
        var original = score();
        for (int y=50; y<155; y++) Arrays.fill(ink,y*800+400,y*800+800,(byte)246);
        assertSame(original,read(original));
    }

    @Test public void preserveMeterConflict() {
        var original = score().withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
        assertSame(original,read(original));
    }

    @Test public void sharedStrokeNeedsTwoHollowBodiesAndTwoDots() {
        Arrays.fill(ink,(byte)245);
        int gap=16, x=200, y=110;
        for (int row : new int[]{y, y+gap}) {
            for (int dx=-8;dx<=8;dx++) {
                int mid = row-Math.round(.63f*dx);
                for (int dy=-7;dy<=7;dy++)
                    if (Math.abs(dy)>2 || Math.abs(dx)>6) ink[(mid+dy)*800+x+dx]=15;
            }
            for (int dy=-2;dy<=2;dy++)
                Arrays.fill(ink,(row+dy-8)*800+x+17,(row+dy-8)*800+x+22,(byte)25);
        }
        for (int dy=-56;dy<=16;dy++) ink[(y+dy)*800+x+10]=18;
        slash(x+10,y-44,11);
        assertEquals(y-44,SlashedStemMarks.dottedStroke(ink,ink.clone(),800,220,x,y,gap,4,1),3);
        byte[] blank = ink.clone();
        Arrays.fill(blank, (y-54)*800, (y-36)*800, (byte)245);
        assertEquals(-1,SlashedStemMarks.dottedStroke(ink,blank,800,220,x,y,gap,4,1));
        for (int row=y+4;row<=y+12;row++)
            Arrays.fill(ink,row*800+x+16,row*800+x+24,(byte)245);
        assertEquals(-1,SlashedStemMarks.dottedStroke(ink,ink.clone(),800,220,x,y,gap,4,1));
    }

    @Test public void simultaneousOpposedVoicesMustEachFillTheMeasure() {
        var hold = new ScoreNoteEvent(0,.1f,5,0,1,.4f,false,1,0,2,2)
                .withStemDirection(1).withArticulations(NoteOrnament.withTremolo(0,1));
        var other = new ScoreNoteEvent(0,.1f,-1,0,1,.6f,false,0,1,2,0)
                .withStemDirection(-1).withFollowingRest(2.5f);
        var bar = List.of(hold, hold.withStaffStep(3), other, hold.withPositionInMeasure(.6f),
                hold.withStaffStep(3).withPositionInMeasure(.6f), other.withPositionInMeasure(.6f));
        assertEquals(3,SlashedStemMarks.opposedOnset(bar.get(3),bar),0);
        assertEquals(3,SlashedStemMarks.opposedOnset(bar.get(5),bar),0);
        assertTrue(Double.isNaN(SlashedStemMarks.opposedOnset(bar.get(3),bar.subList(0,5))));
    }

    @Test public void missingUpperPauseRequiresInkAndBothCompleteVoices() {
        var upper = new ScoreNoteEvent(0,.1f,4,0,1,.35f,false,1,0,2,1).withStemDirection(1);
        var held = new ScoreNoteEvent(0,.1f,2,0,1,.5f,false,1,0,2,2)
                .withStemDirection(-1).withArticulations(NoteOrnament.withTremolo(0,1));
        var notes = new ArrayList<>(List.of(upper,held,held.withStaffStep(-2),
                held.withPositionInMeasure(.48f).withStemDirection(1).withStaffStep(4),
                held.withPositionInMeasure(.48f)));
        var frame = new PlayingTechniqueDetector.Staff(70,134,16,0,1);
        var box = new MeasureRegion(0,1,.05f,.95f);
        var ids = List.of(0,1,2,3,4);
        var rests = new ArrayList<ScoreRestEvent>();
        Arrays.fill(ink,(byte)255);
        for (int y=0; y<40; y++) {
            int cx = 210 + (y<11 ? y/2 : y<22 ? 5-(y-11)*2/3 : y<30 ? -2+(y-22)/2 : -4);
            int radius = y<6 || y>=33 ? 2 : 5;
            for (int x=cx-radius;x<=cx+radius;x++) ink[(64+y)*800+x]=0;
        }
        assertFalse(SlashedStemMarks.upperPause(notes,ids,rests,box,frame,ink,ink.clone(),800,220,0));
        for (int y=74; y<=80; y++) Arrays.fill(ink,y*800+226,y*800+233,(byte)15);
        assertTrue(SlashedStemMarks.upperPause(notes,ids,rests,box,frame,ink,ink.clone(),800,220,0));
        assertEquals(1.5,rests.get(0).durationBeats(),0);
        assertEquals(3,SlashedStemMarks.opposedOnset(notes.get(3),notes),0);
        assertEquals(3,SlashedStemMarks.opposedOnset(notes.get(4),notes),0);
    }

    private static void diagonal(byte[] plane, int x, int y, int slope) {
        for (int i = -13; i <= 13; i++) {
            int center = y + Math.round(i * slope / 3f);
            for (int j = center - 4; j <= center + 4; j++) plane[j*800+x+i] = 12;
        }
    }

    @Test public void singleDetachedSlashNeedsTwoMatchingRastersAndNoSecondStroke() {
        Arrays.fill(ink, (byte)240);
        diagonal(ink,150,70,-1);
        var other = ink.clone();
        assertTrue(SlashedStemMarks.singleWholeStroke(ink,other,800,220,150,120,20));
        assertFalse(SlashedStemMarks.singleWholeStroke(ink,ink,800,220,150,120,20));
        Arrays.fill(other,(byte)240);
        diagonal(other,150,70,1);
        assertFalse(SlashedStemMarks.singleWholeStroke(ink,other,800,220,150,120,20));
        Arrays.fill(ink,(byte)240);
        diagonal(ink,150,60,-1);
        diagonal(ink,150,80,-1);
        assertFalse(SlashedStemMarks.singleWholeStroke(ink,ink.clone(),800,220,150,120,20));
    }

    @Test public void displacedSecondsShareTheSlashButTheIndependentVoiceDoesNot() {
        Arrays.fill(ink,(byte)240);
        diagonal(ink,198,70,-1);
        var events = List.of(
                new ScoreNoteEvent(0,.2f,3,0,1,120f/220,false,1,0,2,4),
                new ScoreNoteEvent(0,.2f,2,0,1,130f/220,false,1,0,2,4),
                new ScoreNoteEvent(0,.2f,-2,0,1,170f/220,false,0,1,2,0));
        var original = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),events);
        var revised = SlashedStemMarks.markedWholeTones(original,ink,ink.clone(),800,220,staff);
        for (int i=0; i<2; i++)
            assertEquals(events.get(i).withArticulations(NoteOrnament.withTremolo(0,1)),revised.notes().get(i));
        assertSame(events.get(2),revised.notes().get(2));
    }
}
