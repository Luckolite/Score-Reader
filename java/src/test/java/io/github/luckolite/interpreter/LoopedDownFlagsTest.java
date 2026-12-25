// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class LoopedDownFlagsTest {
    private static final int W = 880, H = 200;
    private final byte[] gray = new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staff =
            List.of(new PlayingTechniqueDetector.Staff(50,130,20,0,1));

    private void box(int x, int y, int w, int h) {
        for (int i = y; i < y+h; i++) Arrays.fill(gray,W*i+x,W*i+x+w,(byte)0);
    }

    private ScorePageInterpretation page(boolean bend, boolean omitted) {
        Arrays.fill(gray,(byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 5; i++) box(0,50+i*20,W,2);
        for (int i = 0; i < 6; i++) {
            int x = 85 + 140*i;
            box(x-7,73,15,15);
            box(x+9,82,3,55);
            if (i != 1 && i != 4) {
                box(x+32,80,3,52);
                if (bend) box(x+9,130,26,5);
            }
            if (!omitted || i != 3) notes.add(new ScoreNoteEvent(0,(float)x/W,5,0,1,80f/H,
                    false,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes);
    }

    @Test public void pairedArmsAndJoinedBendsRecoverOnlyPrintedFlags() {
        var score = page(true,false);
        var result = LoopedDownFlags.apply(score,gray,W,H,staff);
        assertEquals(List.of(1,0,1,1,0,1),result.notes().stream().map(ScoreNoteEvent::beamCount).toList());
        var empty = page(false,false);
        assertSame(empty,LoopedDownFlags.apply(empty,gray,W,H,staff));
    }

    @Test public void missingFlagNeedsUniqueBodyAndLocalRules() {
        var score = page(true,true);
        var result = LoopedDownFlags.apply(score,gray,W,H,staff);
        assertEquals(6,result.notes().size());
        assertEquals(5,result.notes().get(3).staffStep());
        for (int i = 73; i <= 87; i++) Arrays.fill(gray,W*i+498,W*i+513,(byte)255);
        assertSame(score,LoopedDownFlags.apply(score,gray,W,H,staff));
    }

    @Test public void sharpMustHaveTwoCrossbars() {
        Arrays.fill(gray,(byte)255);
        var ink = new LoopedDownFlags.Ink(gray,W,H,20);
        box(190,49,2,60);
        box(200,49,2,60);
        box(185,70,22,4);
        assertFalse(ink.sharp(200,80));
        box(185,86,22,4);
        assertTrue(ink.sharp(200,80));
    }
}
