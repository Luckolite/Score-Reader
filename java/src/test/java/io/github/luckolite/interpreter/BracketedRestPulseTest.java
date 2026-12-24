// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BracketedRestPulseTest {
    private static final List<PlayingTechniqueDetector.Staff> STAFF=List.of(
            new PlayingTechniqueDetector.Staff(66,130,16,0,3),
            new PlayingTechniqueDetector.Staff(246,310,16,1,3),
            new PlayingTechniqueDetector.Staff(426,490,16,2,3));

    private ScoreNoteEvent note(int hand,int step,float x,int beams) {
        return new ScoreNoteEvent(0,x,step,hand,3,hand*.3f+.2f,false,0,beams,2,beams==0?1:0)
                .withStemDirection(1);
    }

    private List<ScoreNoteEvent> run(boolean chord,boolean peer,double first) {
        var notes=new ArrayList<ScoreNoteEvent>();
        if (chord) notes.add(note(0,1,.55f,1));
        else for (int i=0;i<4;i++) notes.add(note(0,1,.07f+.12f*i,1));
        notes.add(note(0,4,.55f,2));
        if (peer) notes.add(note(1,3,.55f,0));
        var p=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes).withRests(List.of(
                new ScoreRestEvent(0,.82f,.2f,.05f,0,3,1),
                new ScoreRestEvent(0,chord?.09f:.70f,.2f,.05f,0,3,first)));
        return BracketedRestPulse.apply(p,400,STAFF).notes();
    }

    @Test public void chordBetweenHalfAndQuarterRests() {
        var c=run(true,true,2);
        for (int i=0;i<2;i++) {
            assertEquals(0,c.get(i).beamCount());
            assertEquals(2,c.get(i).leadingRestBeats(),0);
            assertEquals(1,c.get(i).followingRestBeats(),0);
        }
    }

    @Test public void shortRunBeforeEighthAndQuarterRests() {
        var notes=run(false,true,.5);
        assertEquals(1,notes.get(4).beamCount());
        assertEquals(1.5,notes.get(4).followingRestBeats(),0);
    }

    @Test public void requirePeerAndPrintedValues() {
        assertEquals(2,run(false,true,.25).get(4).beamCount());
        assertEquals(1,run(true,false,2).get(0).beamCount());
    }
}
