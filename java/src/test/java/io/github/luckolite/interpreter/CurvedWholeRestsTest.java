// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CurvedWholeRestsTest {
    private final byte[] ink=new byte[720*450];
    private final List<PlayingTechniqueDetector.Staff> staffs=List.of(
            new PlayingTechniqueDetector.Staff(90,130,10,0,3),
            new PlayingTechniqueDetector.Staff(190,230,10,1,3),
            new PlayingTechniqueDetector.Staff(290,330,10,2,3));

    private ScorePageInterpretation score() {
        Arrays.fill(ink,(byte)235);
        var bars=new ArrayList<MeasureRegion>();
        var notes=new ArrayList<ScoreNoteEvent>();
        for (int i=0;i<3;i++) {
            bars.add(new MeasureRegion(i/3f,(i+1)/3f,.1f,.9f));
            for (int staff=0;staff<2;staff++) {
                int x=i*240+120,y=100+100*staff;
                if (staff==1 && i==0) continue;
                for (int j=0;j<6;j++)
                    Arrays.fill(ink,(y-2+j)*720+x-4,(y-2+j)*720+x+17,(byte)69);
                notes.add(new ScoreNoteEvent(i,.5f,6,staff,3,y/450f,false).withBeamAndStem(0,0,1));
            }
        }
        var ctx=new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(),notes.size(),3,0,
                List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of());
        return new ScorePageInterpretation(bars,notes).withClockContextSource(ctx);
    }

    private ScorePageInterpretation apply(ScorePageInterpretation input) {
        return CurvedWholeRests.apply(input,ink,720,450,staffs);
    }

    @Test public void fullMeasureSemanticsWithOriginalStaff() {
        var result=apply(score());
        assertEquals(5,result.rests().size());
        assertEquals(5,result.clockContextSource().restCount());
        assertEquals(0,result.clockContextSource().noteCount());
        for(var rest:result.rests()) assertTrue(rest.isFullMeasure());
        assertEquals(1,result.rests().get(2).staffIndex());
    }

    @Test public void aFaintStemIsStillAnAttack() {
        var original=score();
        for (int y=180;y<201;y++) ink[y*720+362]=(byte)147;
        var result=apply(original);
        assertEquals(List.of(original.notes().get(2)),result.notes());
        assertEquals(4,result.rests().size());
    }

    @Test public void aBrokenSequenceIsInsufficient() {
        var original=score();
        for (int y=82;y<101;y++) ink[y*720+360]=(byte)64;
        assertSame(original,apply(original));
    }

    @Test public void noInferenceFromOnePart() {
        var original=score();
        Arrays.fill(ink,175*720,225*720,(byte)238);
        assertSame(original,apply(original));
    }

    private ScorePageInterpretation slashes() {
        var s=score();
        var notes=new ArrayList<>(s.notes());
        notes.add(new ScoreNoteEvent(0,.125f,4,2,3,310/450f,false).withBeamAndStem(0,0,4));
        for(int i=0;i<23;i++) for(int offset:new int[]{0,12}) {
            int at=(310+i/2+offset)*720+30-i;
            ink[at]=ink[at+720]=(byte)67;
        }
        return new ScorePageInterpretation(s.measures(),notes).withClockContextSource(
                s.clockContextSource().afterNoteInsertions(List.of(0,1,2,3,4,-1)));
    }

    @Test public void twoSlashesGiveNoPitchOrInventedRest() {
        var s=slashes();
        Arrays.fill(ink,175*720,225*720,(byte)238);
        var result=apply(s);
        assertEquals(5,result.notes().size());
        assertEquals(5,result.clockContextSource().noteCount());
        assertTrue(result.rests().isEmpty());
    }

    @Test public void closedCounterIsNotOpenSlashes() {
        var s=slashes();
        for(int j=309;j<=325;j++) ink[j*720+30]=60;
        assertEquals(1,apply(s).notes().size());
    }

    @Test public void oneStrokeCannotRemoveWholeHead() {
        var s=slashes();
        Arrays.fill(ink,322*720,336*720,(byte)238);
        assertEquals(1,apply(s).notes().size());
    }

    private ScorePageInterpretation partlyRead(boolean duplicate, boolean mixed) {
        var page = score();
        var notes = new ArrayList<>(page.notes().subList(2, 5));
        if (mixed) notes.add(page.notes().get(0));
        var rests = new ArrayList<ScoreRestEvent>();
        for (int m : new int[]{1, 0})
            rests.add(ScoreRestEvent.fullMeasure(m, .5f, 100f / 450, .013f, 0, 3));
        if (duplicate) rests.add(rests.get(0));
        var ctx = new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(), notes.size(),
                3, rests.size(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of());
        return new ScorePageInterpretation(page.measures(), notes).withRests(rests).withClockContextSource(ctx);
    }

    @Test public void twoPriorDashesCompleteTheSameRunWithoutDuplication() {
        var page = partlyRead(false, false);
        var result = apply(page);
        assertTrue(result.notes().isEmpty());
        assertEquals(5, result.rests().size());
        assertEquals(page.rests(), result.rests().subList(0, 2));
        assertEquals(5, result.clockContextSource().restCount());
        assertEquals(0, result.clockContextSource().noteCount());
    }

    @Test public void priorRestNeedsItsOwnVisibleDashAndSilentLane() {
        var page = partlyRead(false, false);
        Arrays.fill(ink, 96 * 720, 105 * 720, (byte) 235);
        assertSame(page, apply(page));
        page = partlyRead(false, false);
        for (int y = 79; y < 102; y++) ink[y * 720 + 120] = (byte) 141;
        assertSame(page, apply(page));
        page = partlyRead(true, false);
        assertSame(page, apply(page));
        page = partlyRead(false, true);
        assertSame(page, apply(page));
    }
}
