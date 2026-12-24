// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ReverseStemTest {
    private static final int W = 180, H = 200;
    private final byte[] gray = new byte[W * H];

    private void stretch(int from, int to) {
        for (int y = from; y <= to; y++) gray[y*W+108] = 0;
    }

    private void stroke(int start, int rows) {
        for (int j = start; j < start+rows; j++) Arrays.fill(gray, j*W+40, j*W+109, (byte) 0);
    }

    private boolean detects() {
        return EnsembleBeamEnds.beamFoot(gray, W, H, 120, 58, 120, 20);
    }

    @Test public void slenderRulesAndShortBeamsAreInsufficient() {
        Arrays.fill(gray, (byte) 255);
        stretch(58, 140);
        stroke(110, 3);
        stroke(130, 3);
        assertFalse(detects());
        stroke(130, 11);
        assertTrue(detects());
    }

    @Test public void requiresShaftEndingInsideBeamAndSafeBounds() {
        Arrays.fill(gray, (byte) 255);
        stroke(130, 11);
        assertFalse(detects());
        stretch(58, 166);
        assertFalse(detects());
        assertFalse(EnsembleBeamEnds.beamFoot(gray, W, H, 120, 105, 172, 20));
    }

    @Test public void ensembleBeamNeedsBothNeighborsAndARealJunction() {
        Arrays.fill(gray,(byte)255);
        stretch(58,130);
        stroke(116,11);
        var bars = List.of(new MeasureRegion(0,1,0,1));
        var staffs=List.of(new PlayingTechniqueDetector.Staff(20,100,20,0,3),
                new PlayingTechniqueDetector.Staff(115,195,20,1,3),
                new PlayingTechniqueDetector.Staff(215,295,20,2,3));
        var left=new ScoreNoteEvent(0,55f/W,5,0,3,63f/H,false,0,1,2,0).withStemDirection(-1);
        var right=new ScoreNoteEvent(0,120f/W,6,0,3,58f/H,false,0,1,2,0).withStemDirection(-1);
        var foot=new ScoreNoteEvent(0,100f/W,0,0,3,120f/H,false,0,0,2,1).withStemDirection(1);
        var page=new ScorePageInterpretation(bars,List.of(left,foot,right));
        assertEquals(List.of(left,right),EnsembleBeamEnds.apply(page,gray,W,H,staffs).notes());
        var single=new ScorePageInterpretation(bars,List.of(foot,right));
        assertSame(single,EnsembleBeamEnds.apply(single,gray,W,H,staffs));
        var chord=new ScorePageInterpretation(bars,List.of(left,foot,foot.withStaffStep(-2),right));
        assertSame(chord,EnsembleBeamEnds.apply(chord,gray,W,H,staffs));
        stretch(128,166);
        assertSame(page,EnsembleBeamEnds.apply(page,gray,W,H,staffs));
    }

    @Test public void protectsCoincidentOpposingVoiceAndRetainsOwner() {
        Arrays.fill(gray, (byte) 255);
        stretch(58, 140);
        stroke(130, 11);
        var bars = List.of(new MeasureRegion(0, 1, 0, 1));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(20, 100, 20, 0, 2),
                new PlayingTechniqueDetector.Staff(115, 195, 20, 1, 2));
        var foot = new ScoreNoteEvent(0, 100f/W, -2, 0, 2, 120f/H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1);
        var owner = new ScoreNoteEvent(0, 120f/W, 4, 0, 2, 58f/H, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
        var lower = new ScoreNoteEvent(0, 100f/W, -4, 0, 2, 140f/H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1);
        var chord = new ScorePageInterpretation(bars, List.of(foot, lower, owner), 0, List.of(),
                List.of(), List.of(), List.of());
        assertSame(chord, EnsembleBeamEnds.apply(chord, gray, W, H, staffs));
        var isolated = new ScorePageInterpretation(bars, List.of(foot, owner), 0, List.of(),
                List.of(), List.of(), List.of());
        var result = EnsembleBeamEnds.apply(isolated, gray, W, H, staffs);
        assertEquals(List.of(owner), result.notes());
        assertEquals(1, result.clockContextSource().noteCount());
    }
}
