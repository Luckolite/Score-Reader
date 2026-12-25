// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class ContrastingSubdivisionsTest {
    private static final int W = 800, H = 240;
    private final byte[] gray = new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staff = List.of(
            new PlayingTechniqueDetector.Staff(90, 170, 20, 0, 1));

    private void box(int x, int y, int w, int h) {
        for (int v=y; v<y+h; v++) Arrays.fill(gray, v*W+x, v*W+x+w, (byte)0);
    }

    private ScorePageInterpretation example(boolean numeral, boolean third) {
        Arrays.fill(gray,(byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m=0; m<2; m++) {
            int[] positions = m==0 ? new int[]{60,100,140,232} : new int[]{42,152,192,232,272};
            for (int x:positions) {
                int flags = x==42 || m==0 && x==232 ? 0 : 2;
                notes.add(new ScoreNoteEvent(m,x/400f,5,0,1,120f/H,false,0,flags,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,flags==0?1:0).withStemDirection(-1));
            }
        }
        for (int y:new int[]{155,175}) {
            box(51,y,81,10);
            box(543,y,121,10);
        }
        if (third) box(543,195,121,10);
        if (numeral) {
            box(94,70,11,3);
            box(103,72,4,6);
            box(98,78,7,3);
            box(103,81,4,6);
            box(94,87,11,3);
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,.5f,.1f,.9f),
                new MeasureRegion(.5f,1,.1f,.9f)), notes);
    }

    @Test public void inkEstablishesTheDurationOfEachShortGroup() {
        var score = ContrastingSubdivisions.apply(example(true,true),gray,W,H,staff);
        assertEquals(List.of(new ScoreMeterChange(0,3,8)),score.meterChanges());
        assertEquals(3,score.notes().get(1).tupletDivisor());
        assertEquals(3,score.notes().get(5).beamCount());
        assertEquals(1,score.notes().get(5).tupletDivisor());
    }

    @Test public void numeralAndBothContrastingGroupsAreRequired() {
        var unnumbered=example(false,true);
        assertSame(unnumbered,ContrastingSubdivisions.apply(unnumbered,gray,W,H,staff));
        var missing=example(true,false);
        assertSame(missing,ContrastingSubdivisions.apply(missing,gray,W,H,staff));
    }
}
