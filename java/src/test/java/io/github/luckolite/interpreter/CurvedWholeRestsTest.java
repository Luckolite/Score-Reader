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
}
