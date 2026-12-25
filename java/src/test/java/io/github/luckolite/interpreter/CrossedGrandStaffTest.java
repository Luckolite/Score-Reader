// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrossedGrandStaffTest {
    private static final int W=400,H=420;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS=List.of(
            new PlayingTechniqueDetector.Staff(40,88,12,0,2),
            new PlayingTechniqueDetector.Staff(130,178,12,1,2),
            new PlayingTechniqueDetector.Staff(220,268,12,0,2),
            new PlayingTechniqueDetector.Staff(310,358,12,1,2));
    private static ScorePageInterpretation score(boolean crossing) {
        var bars=new java.util.ArrayList<MeasureRegion>();
        for(int y:new int[]{30,210})
            for(int x:new int[]{10,110,210})
                bars.add(new MeasureRegion((float)x/W,(float)(x+90)/W,(float)y/H,(float)(y+155)/H));
        var a=new ScoreNoteEvent(0,.35f,6,1,2,.35f,false,0,1,2,0).withCrossStaffBeam();
        var b=new ScoreNoteEvent(0,.65f,4,0,2,.17f,false,0,1,2,0).withCrossStaffBeam();
        var score=new ScorePageInterpretation(bars,List.of(a,b));
        if(!crossing)return score;
        var left=new ScoreBeamSource.Anchor(0,0);var right=new ScoreBeamSource.Anchor(0,1);
        var group=new ScoreBeamSource.Group("transfer",List.of(new ScoreBeamSource.Column(List.of(left)),
                new ScoreBeamSource.Column(List.of(right))),List.of(1),List.of());
        return score.withBeamSource(new ScoreBeamSource(List.of(group),List.of(),List.of(Optional.of(left),Optional.of(right))));
    }
    private static byte[] ruled(boolean second) {
        byte[] gray=new byte[W*H];Arrays.fill(gray,(byte)255);
        for(int x:new int[]{100,200}){
            for(int y=40;y<=178;y++)gray[y*W+x]=0;
            if(second)for(int y=220;y<=358;y++)gray[y*W+x]=0;
        }
        return gray;
    }
    @Test public void requireOwnedCrossingAndRepeatedSharedRulesInEverySystem(){
        assertNotNull(PrintedGrandStaff.find(STAFFS,score(true),ruled(true),W,H));
        assertNull(PrintedGrandStaff.find(STAFFS,score(false),ruled(true),W,H));
        assertNull(PrintedGrandStaff.find(STAFFS,score(true),ruled(false),W,H));
    }
}
