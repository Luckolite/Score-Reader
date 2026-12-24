// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OutsideQuarterRestTest {
    private static final int W = 1400, H = 520;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(100,180,20,0,2),
            new PlayingTechniqueDetector.Staff(300,380,20,1,2));

    private static byte[] ink() {
        byte[] g = new byte[W*H];
        Arrays.fill(g, (byte)255);
        // Independent synthetic zigzag and hook.
        for (int y=0; y<60; y++) {
            int start, end;
            if (y<15) {start=689+y;end=start+6;}
            else if (y<29) {start=704-(y-15);end=start+8;}
            else if (y<42) {start=690+(y-29);end=start+6;}
            else if (y<48) {start=689;end=712;}
            else {start=689+(y-48)/2;end=start+5;}
            Arrays.fill(g,(380+y)*W+start,(380+y)*W+end,(byte)0);
        }
        return g;
    }

    @Test public void preservesDotAndRefusesConnectedLedger() {
        var note = new ScoreNoteEvent(0,.5f,-3,1,2,405f/H,false,1,0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1);
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.1f,.9f)),
                List.of(note, note.withStaffStep(5).withStemDirection(1)));
        var g = ink();
        var fixed = OutsideQuarterRest.apply(score,g,W,H,STAFFS);
        assertEquals(1, fixed.notes().size());
        assertEquals(1.5, fixed.rests().get(0).durationBeats(), .001);
        Arrays.fill(g,405*W+670,405*W+730,(byte)0);
        assertSame(score, OutsideQuarterRest.apply(score,g,W,H,STAFFS));
    }
}
