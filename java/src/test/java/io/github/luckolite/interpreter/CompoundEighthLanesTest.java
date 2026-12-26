// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompoundEighthLanesTest {
    private static final int W=400,H=400;
    private static final int[] X={55,105,155,230,280,330},Y={318,303,288,318,303,288};
    private static final List<PlayingTechniqueDetector.Staff> ROWS=List.of(
            new PlayingTechniqueDetector.Staff(60,108,12,0,3),new PlayingTechniqueDetector.Staff(148,196,12,1,3),
            new PlayingTechniqueDetector.Staff(270,318,12,2,3));

    private static ScorePageInterpretation score() {
        var notes=new ArrayList<ScoreNoteEvent>();
        for(int i=0;i<X.length;i++) notes.add(new ScoreNoteEvent(0,X[i]/(float)W,2*i,2,3,Y[i]/(float)H,false)
                .withClef(ScoreNoteEvent.CLEF_BASS).withBeamAndStem(i%3==1?2:1,1,0));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.1f,.9f)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,6,8)));
    }

    private static byte[] ink(boolean doubleBeam) {
        byte[] image=new byte[W*H];Arrays.fill(image,(byte)255);
        for(int start:new int[]{0,3}) {
            int x0=X[start]+5;
            for(int x=x0;x<=x0+100;x++) {
                int y=274-(x-x0)/4;
                for(int k=0;k<4;k++) image[(y+k)*W+x]=0;
                if(doubleBeam) for(int k=8;k<12;k++) image[(y+k)*W+x]=0;
            }
            for(int i=start;i<start+3;i++) {
                for(int y=274-(X[i]+5-x0)/4;y<=Y[i];y++) image[y*W+X[i]+5]=0;
                for(int y=Y[i]-3;y<=Y[i]+3;y++) Arrays.fill(image,y*W+X[i]-5,y*W+X[i]+6,(byte)0);
            }
        }
        return image;
    }

    @Test public void readsTwoSingleRailsAndPlacesAllSixAttacks() {
        var changed=CompoundEighthLanes.apply(score(),null,ink(false),ink(false),W,H,ROWS,0);
        assertEquals(2,changed.beamSource().groups().size());
        var timings=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        CompoundEighthLanes.place(changed,timings);
        for(int i=0;i<6;i++) assertEquals(new GrandStaffPulseClock.Placement(i*.5,.5,3),
                timings.get(changed.notes().get(i)));
    }

    @Test public void rejectsSeparatelyVisibleSecondRailAndContraryMeter() {
        var score=score();
        assertSame(score,CompoundEighthLanes.apply(score,null,ink(false),ink(true),W,H,ROWS,0));
        var duple=score.withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
        assertSame(duple,CompoundEighthLanes.apply(duple,null,ink(false),ink(false),W,H,ROWS,0));
    }
}
