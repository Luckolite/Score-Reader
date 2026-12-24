// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleBeamEndsTest {
    private static final int W = 400, H = 400;
    private final byte[] gray = new byte[W * H];

    private ScorePageInterpretation run(ScoreNoteEvent... notes) {
        var p = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(notes));
        return EnsembleBeamEnds.apply(p,gray,W,H,List.of(
                new PlayingTechniqueDetector.Staff(48,112,16,0,3),
                new PlayingTechniqueDetector.Staff(168,232,16,1,3),
                new PlayingTechniqueDetector.Staff(288,352,16,2,3)));
    }

    public EnsembleBeamEndsTest() {
        Arrays.fill(gray,(byte)255);
    }

    private ScoreNoteEvent note(int x, int y, int step, int dots, int beams, int duration) {
        return new ScoreNoteEvent(0,x/(float)W,step,0,3,y/(float)H,false,dots,beams,2,duration)
                .withStemDirection(1);
    }

    @Test public void thickBeamAboveDottedPairOwnsHook() {
        var dotted=note(148,112,0,1,1,0);
        var head=note(200,112,0,0,1,0);
        var hook=note(200,64,6,0,2,0).withStemDirection(0);
        assertEquals(3,run(dotted,head,hook).notes().size());
        for (int i=48;i<54;i++) Arrays.fill(gray,i*W+150,i*W+208,(byte)0);
        var output=run(dotted,head,hook).notes();
        assertEquals(2,output.size());
        assertEquals(2,output.get(1).beamCount());
        assertEquals(3,run(dotted.withoutAugmentationDots(),head,hook).notes().size());
        assertEquals(3,run(dotted,head,hook.withStemDirection(1)).notes().size());
        assertEquals(4,run(dotted,note(176,96,2,0,1,0),head,hook).notes().size());
    }

    @Test public void onlyOneHollowCounterBetweenAccidentalAndDuplicate() {
        var bass=note(200,136,-3,1,0,2);
        var upper=note(200,107,1,1,0,2).withWrittenAccidental(1);
        var lower=note(200,117,-1,0,0,1);
        assertEquals(3,run(bass,upper,lower).notes().size());
        gray[108*W+196]=gray[116*W+204]=0;
        assertEquals(2,run(upper,lower).notes().size());
        var output=run(bass,upper,lower).notes();
        assertEquals(2,output.size());
        assertEquals(0,output.get(1).staffStep());
        assertEquals(1,output.get(1).writtenAccidental());
        assertEquals(3,run(bass,upper,note(200,123,-1,0,0,1)).notes().size());
    }
}
