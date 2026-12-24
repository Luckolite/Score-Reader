// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.List;
import org.junit.Test;

public class EnsembleDupleHeaderTest {
    private final byte[] labels = new byte[200*300];
    private final List<MeasureRegion> bars = List.of(new MeasureRegion(.1f,.9f,0,1,0));
    private final List<PlayingTechniqueDetector.Staff> lines = List.of(
            new PlayingTechniqueDetector.Staff(20,60,10,0,3),
            new PlayingTechniqueDetector.Staff(110,150,10,1,3),
            new PlayingTechniqueDetector.Staff(200,240,10,2,3));

    public EnsembleDupleHeaderTest() {
        for (int y=0; y<300; y++) {
            labels[y*200+30] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            labels[y*200+65] = labels[y*200+75] = OmrMeasurePostProcessor.SYMBOL;
        }
    }

    private int end(EnsembleDupleHeader.Vote vote) {
        return EnsembleDupleHeader.end(labels,labels,200,300,bars,lines,vote);
    }

    @Test public void requiresIndependentCopiesAndNoConflictingDuple() {
        assertEquals(80,end((g,w,c)->c.firstLine()>100 ? "6/8" : ""));
        assertEquals(0,end((g,w,c)->c.firstLine()>100 ? "6/8" : "2/4"));
        assertEquals(0,end((g,w,c)->c.firstLine()<100 ? "6/8" : ""));
    }

    @Test public void duplicateFrameNeverCorroboratesItself() {
        assertEquals(0,EnsembleDupleHeader.end(labels,labels,200,300,bars,
                List.of(lines.get(0),lines.get(0),lines.get(2)),(g,w,c)->"6/8"));
    }

    @Test public void absentKeyColumnBlocksVotes() {
        for (int y=0; y<300; y++) labels[y*200+30]=0;
        assertEquals(0,end((g,w,c)->"6/8"));
    }
}
