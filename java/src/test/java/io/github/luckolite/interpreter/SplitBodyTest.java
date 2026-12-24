// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SplitBodyTest {
    private static final int W = 300, H = 400;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80,160,20,0,2),
            new PlayingTechniqueDetector.Staff(220,300,20,1,2));

    private static ScoreNoteEvent note(int step) {
        return new ScoreNoteEvent(0,.5f,step,0,2,(160f-10*step)/H,false,0,0,2,1).withStemDirection(-1);
    }

    @Test public void oppositeSecondNeedsBothMaskAndInk() {
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),
                List.of(note(2), note(6), note(8)));
        var g = new byte[W*H];
        var labels = new byte[W*H];
        Arrays.fill(g,(byte)255);
        for (int y=80;y<=195;y++) g[y*W+140]=0;
        for (int y=102;y<=118;y++) Arrays.fill(g,y*W+122,y*W+139,(byte)0);
        assertSame(page,ShaftBeamInk.apply(page,labels,g,W,H,STAFFS));
        for (int y=102;y<=118;y++) Arrays.fill(labels,y*W+122,y*W+139,OmrMeasurePostProcessor.NOTEHEAD);
        var fixed = ShaftBeamInk.apply(page,labels,g,W,H,STAFFS);
        assertEquals(4,fixed.notes().size());
        assertEquals(5,fixed.notes().get(2).staffStep());
        assertSame(fixed,ShaftBeamInk.apply(fixed,labels,g,W,H,STAFFS));
        Arrays.fill(g,(byte)255);
        assertSame(page,ShaftBeamInk.apply(page,labels,g,W,H,STAFFS));
    }
}
