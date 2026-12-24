// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SustainedLedgerTieTest {
    private static final int W=800,H=320;
    private static final List<MeasureRegion> BARS=List.of(new MeasureRegion(.05f,.5f,0,1),
            new MeasureRegion(.5f,.95f,0,1));
    private static final List<SixteenthRestDetector.Staff> STAFFS=List.of(
            new SixteenthRestDetector.Staff(90,170,20,2,3));

    private static ScoreNoteEvent note(int bar) {
        return new ScoreNoteEvent(bar,1f/9,-3,2,3,200f/H,false,bar,0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,2).withStemDirection(1);
    }

    private static byte[] paper(boolean dot, boolean curve) {
        byte[] gray = new byte[W*H];
        Arrays.fill(gray,(byte)255);
        if (dot) for (int y=197;y<=203;y++) Arrays.fill(gray,y*W+118,y*W+125,(byte)0);
        for (int x=100;x<=420;x++) {
            double t=(x-100)/320d;
            int y=212+(curve?(int)Math.round(60*t*(1-t)):0);
            for (int j=0;j<3;j++) gray[(y+j)*W+x]=0;
        }
        return gray;
    }

    private static List<ScoreNoteEvent> read(List<ScoreNoteEvent> notes,byte[] gray,byte[] raw) {
        return SustainedLedgerTie.restore(notes,List.of(),BARS,STAFFS,List.of(),gray,raw,W,H);
    }

    @Test public void requiresMatchingInkAndUnambiguousAdjacentHalves() {
        var notes=List.of(note(0),note(1));
        byte[] gray=paper(true,true);
        var recovered=read(notes,gray,gray.clone());
        assertEquals(1,recovered.get(0).augmentationDots());
        assertTrue(recovered.get(1).tiedFromPrevious());
        assertSame(notes,read(notes,paper(false,true),gray));
        assertSame(notes,read(notes,gray,paper(true,false)));
        var repeated=List.of(note(0),note(0),note(1));
        assertSame(repeated,read(repeated,gray,gray));
        var split=List.of(note(0),note(1).withStaffStep(-4));
        assertSame(split,read(split,gray,gray));
        var broken=gray.clone();
        for (int y=210;y<239;y++) Arrays.fill(broken,y*W+200,y*W+211,(byte)255);
        assertSame(notes,read(notes,gray,broken));
    }
}
