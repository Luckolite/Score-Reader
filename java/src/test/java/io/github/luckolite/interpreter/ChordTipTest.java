// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChordTipTest {
    private static final int W = 300, H = 310;
    private static final List<PlayingTechniqueDetector.Staff> LINES =
            List.of(new PlayingTechniqueDetector.Staff(100, 180, 20, 0, 1));

    private static ScoreNoteEvent note(int step, int flags) {
        return new ScoreNoteEvent(0, .5f, step, 0, 1, (180f-step*10)/H, false,
                0, flags, 2, flags == 0 ? 1 : 0).withStemDirection(-1);
    }

    @Test public void bothOtherHeadsAndShaftTipMustAgree() {
        var g = new byte[W*H];
        var labels = new byte[g.length];
        var bars = List.of(new MeasureRegion(0,1,0,1));
        var flagged = new ScorePageInterpretation(bars, List.of(note(8,0),note(5,1),note(2,1)));
        var bare = new ScorePageInterpretation(bars, List.of(note(8,0),note(5,0),note(2,3)));
        Arrays.fill(g,(byte)255);
        assertSame(bare,ShaftBeamInk.apply(bare,labels,g,W,H,LINES));
        for (int y=100;y<=210;y++) g[W*y+140]=0;
        var clear = ShaftBeamInk.apply(bare,labels,g,W,H,LINES);
        assertEquals(1,clear.notes().get(2).unbeamedDurationBeats(),0);
        assertSame(flagged,ShaftBeamInk.apply(flagged,labels,g,W,H,LINES));
        for (int y=199;y<=210;y++) Arrays.fill(g,W*y+140,W*y+195,(byte)0);
        var joined = ShaftBeamInk.apply(flagged,labels,g,W,H,LINES);
        assertEquals(1,joined.notes().get(0).beamCount());
        var tip = new ScorePageInterpretation(bars,
                List.of(note(8,0),note(5,1),note(2,1),note(-2,1).withStemDirection(0)));
        assertEquals(1,ShaftBeamInk.apply(tip,labels,g,W,H,LINES).notes().get(0).beamCount());
        var inside = new ScorePageInterpretation(bars,
                List.of(note(8,0),note(5,1),note(2,1),note(0,1).withStemDirection(0)));
        assertSame(inside,ShaftBeamInk.apply(inside,labels,g,W,H,LINES));
        assertSame(bare,ShaftBeamInk.apply(bare,labels,g,W,H,LINES));
    }
}
