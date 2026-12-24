// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OuterLedgerRunTest {
    private static final int W=400, H=480;
    private final byte[] gray = new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> lines = List.of(
            new PlayingTechniqueDetector.Staff(48,112,16,0,3),
            new PlayingTechniqueDetector.Staff(208,272,16,1,3),
            new PlayingTechniqueDetector.Staff(384,448,16,2,3));

    private ScorePageInterpretation run(boolean below, boolean ledger, int attacks) {
        Arrays.fill(gray,(byte)255);
        int staff=below ? 2 : 0, y=below ? 478 : 32;
        var notes=new ArrayList<ScoreNoteEvent>();
        for(int v=y-6; v<Math.min(H,y+5); v++) Arrays.fill(gray,v*W+13,v*W+27,(byte)0);
        if(ledger) for (int v=0; v<3; v++) {
            int start=(y+v-(below ? 16 : 0))*W+5;
            Arrays.fill(gray,start,start+31,(byte)0);
        }
        notes.add(new ScoreNoteEvent(0,.05f,below ? -4 : 10,staff,3,(float)y/H,false,0,0,2,1));
        for(int i=0; i<attacks; i++)
            notes.add(new ScoreNoteEvent(0,.09f+.12f*i,4,staff,3,(below ? 416f : 80f)/H,
                    false,0,1,2,0).withStemDirection(1));
        var page=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes);
        return UnsupportedStaffMarks.apply(page,new byte[gray.length],gray,W,H,lines);
    }

    @Test public void separateLineOfInkRequiresLedgerSupportBesideACompleteRun() {
        assertEquals(8,run(false,false,8).notes().size());
        assertEquals(8,run(true,false,8).notes().size());
    }

    @Test public void preservesPrintedLedgerAndShortPassage() {
        assertEquals(9,run(false,true,8).notes().size());
        assertEquals(9,run(true,true,8).notes().size());
        assertEquals(6,run(false,false,5).notes().size());
    }
}
