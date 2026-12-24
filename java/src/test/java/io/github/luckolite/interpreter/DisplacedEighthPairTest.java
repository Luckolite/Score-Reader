// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplacedEighthPairTest {
    private ScoreNoteEvent head(float x,int hand,int step,int dir) {
        return new ScoreNoteEvent(0,x,step,hand,2,hand==0?.3f:.7f,false,0,dir<0?1:0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,dir<0?0:1).withStemDirection(dir);
    }

    private ScorePageInterpretation sample(int shifted, boolean beam, float second) {
        var row=List.of(head(.11f,0,1,1),head(.11f,0,6,1),head(.12f,1,2,1),
                head(.56f,0,7,1),head(.56f,0,2,1),head(second,1,1,1),
                head(.68f,0,shifted,-1),head(.90f,0,5,-1));
        var score=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),row)
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4)));
        if (!beam) return score;
        var left=new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,6)));
        var right=new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,7)));
        var group=new ScoreBeamSource.Group("pair",List.of(left,right),List.of(1),List.of());
        return score.withBeamSource(ScoreBeamSource.capture(0,row.size(),List.of(group),List.of()));
    }

    @Test public void retainEighthDurationsUnderOppositeQuarter() {
        var score=sample(6,true,.565f);
        var out=GrandStaffPulseClock.resolve(score);
        var a=out.get(score.notes().get(6));
        var b=out.get(score.notes().get(7));
        assertEquals(1,a.onset(),0);
        assertEquals(.5,a.duration(),0);
        assertEquals(a.onset()+a.duration(),b.onset(),0);
        assertEquals(2,b.onset()+b.duration(),0);
        for (var invalid:List.of(sample(4,true,.565f),sample(6,false,.565f),sample(6,true,.4f)))
            assertFalse(GrandStaffPulseClock.resolve(invalid).containsKey(invalid.notes().get(6)));
    }
}
