// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class HookedDottedPulsesTest {
    private final byte[] gray = new byte[860*220];
    private final List<PlayingTechniqueDetector.Staff> staff = List.of(
            new PlayingTechniqueDetector.Staff(65,145,20,0,1));

    private void box(int x,int y,int w,int h) {
        for (int v=y;v<y+h;v++) Arrays.fill(gray,860*v+x,860*v+x+w,(byte)0);
    }

    private ScorePageInterpretation fixture(boolean dot, boolean lastHook) {
        Arrays.fill(gray,(byte)255);
        for (int y:new int[]{140,160}) box(90,y-5,121,10);
        for (int x:new int[]{130,210}) box(x-16,115,17,10);
        for (int x:new int[]{280,380}) box(x,155,41,10);
        for (int y:new int[]{40,60}) box(590,y-5,81,10);
        box(574,75,17,10);
        if (lastHook) box(654,75,17,10);
        box(513,91,15,19);
        if (dot) box(536,94,6,6);
        var notes = new ArrayList<ScoreNoteEvent>();
        var columns = new ArrayList<ScoreBeamSource.Column>();
        for (int x:new int[]{100,140,180,220,290,330,390,430,580,620,660}) {
            int i=notes.size();
            if (i<4) columns.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,i))));
            notes.add(new ScoreNoteEvent(0,x/860f,4,0,1,100/220f,false,
                    i==0 || i==2 || i==9 ? 1:0,i<4 ? 2:1,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0)
                    .withStemDirection(i<8?-1:1).withFollowingRest(i==7?.75f:0));
        }
        var group=new ScoreBeamSource.Group("dotted",columns,List.of(3,3,3),List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.1f,.9f)),notes)
                .withRests(List.of(new ScoreRestEvent(0,520/860f,110/220f,.2f,0,1,.75)))
                .withBeamSource(ScoreBeamSource.capture(0,notes.size(),List.of(group),List.of()));
    }

    @Test public void twoLevelsAndAlternatingHooksCloseTheBar() {
        var score=HookedDottedPulses.apply(fixture(true,true),gray,860,220,staff);
        assertEquals(.375,score.rests().get(0).durationBeats(),0);
        assertEquals(2,score.beamSource().groups().get(0).hooks().size());
        assertEquals(3,score.notes().get(1).beamCount());
        assertEquals(1,score.notes().get(9).augmentationDots());
    }

    @Test public void missingDotOrMissingHookLeavesPrintedValuesAlone() {
        var noDot=fixture(false,true);
        assertSame(noDot,HookedDottedPulses.apply(noDot,gray,860,220,staff));
        var missing=fixture(true,false);
        assertSame(missing,HookedDottedPulses.apply(missing,gray,860,220,staff));
    }
}
