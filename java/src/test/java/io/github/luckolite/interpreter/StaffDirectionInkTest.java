// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class StaffDirectionInkTest {
    private static final int W=400, H=400;
    private final byte[] gray=new byte[W*H];
    private final ScoreNoteEvent word=new ScoreNoteEvent(0,.25f,9,0,2,.2f,false,0,0,2,1).withBoundaryTies(12);
    private final ScoreNoteEvent lower=new ScoreNoteEvent(0,.25f,0,0,2,.4f,false,0,0,2,4);

    public StaffDirectionInkTest() {
        Arrays.fill(gray,(byte)255);
        for (int x=94;x<=154;x+=20)
            for (int y=70;y<87;y++) Arrays.fill(gray,y*W+x,y*W+x+12,(byte)0);
        for (int y=180;y<194;y++) {
            int x=87-(y-180)/3;
            Arrays.fill(gray,y*W+x,y*W+x+6,(byte)0);
        }
    }

    private ScorePageInterpretation run(boolean dynamic, ScoreNoteEvent... notes) {
        var p=new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(notes));
        if (dynamic) p=new ScorePageInterpretation(p.measures(),p.notes(),p.firstMeasureNumber(),
                p.keyChanges(),p.tempoChanges(),p.meterChanges(),p.rests(),p.techniqueChanges(),
                List.of(new ScoreDynamicChange(0,.25f,0,2,0,.25f,-8,0,false,false)),
                p.playbackDirections(),p.expressiveEvents(),p.slurSource(),p.openingPickup(),
                p.tremoloSource(),p.multiRestGroups(),p.beamSource());
        return StaffDirectionInk.apply(p,gray,W,H,List.of(
                new PlayingTechniqueDetector.Staff(96,160,16,0,2),
                new PlayingTechniqueDetector.Staff(272,336,16,1,2)));
    }

    @Test public void letterAndDynamicRemoveOnlyFalseAttacks() {
        var p=run(true,word,lower);
        assertTrue(p.notes().isEmpty());
        assertEquals(1,p.dynamicChanges().size());
        assertEquals(0,p.clockContextSource().noteCount());
    }

    @Test public void dynamicMustHaveARecognizedMarkAndASlantingDescender() {
        assertEquals(1,run(false,lower).notes().size());
        Arrays.fill(gray,(byte)255);
        assertEquals(1,run(true,lower).notes().size());
    }

    @Test public void retainActiveStaffAndIncomingTieEvidence() {
        assertEquals(2,run(true,word,lower.withStemDirection(-1)).notes().size());
        assertEquals(1,run(true,word.withBoundaryTies(1)).notes().size());
    }

    @Test public void singleLetterShapeIsNotAWord() {
        for (int y=70;y<87;y++) Arrays.fill(gray,y*W+120,y*W+170,(byte)255);
        assertEquals(1,run(true,word).notes().size());
    }
}
