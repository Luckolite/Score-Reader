// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class AlignedAugmentationsTest {
    private static final int W = 300, H = 600;
    private final byte[] ink = new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staff = List.of(
            new PlayingTechniqueDetector.Staff(60,140,20,0,3),
            new PlayingTechniqueDetector.Staff(260,340,20,1,3),
            new PlayingTechniqueDetector.Staff(460,540,20,2,3));

    private ScorePageInterpretation page(boolean dots, boolean reference) {
        Arrays.fill(ink,(byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i=0; i<3; i++) {
            notes.add(new ScoreNoteEvent(0,.25f,4,i,3,(100+200*i)/(float)H,false,
                    i == 0 && reference ? 1 : 0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,2).withStemDirection(-1));
            if (dots) for (int y=86; y<95; y++) Arrays.fill(ink,W*(200*i+y)+111,W*(200*i+y)+120,(byte)0);
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
    }

    @Test public void independentDotAndClosedVoiceCompleteHolds() {
        var s = AlignedAugmentations.apply(page(true,true),ink,W,H,staff);
        assertTrue(s.notes().stream().allMatch(n -> n.augmentationDots() == 1));
    }

    @Test public void isolatedInkOrConsensusAloneNeverSuffices() {
        var s = page(true,false);
        assertSame(s,AlignedAugmentations.apply(s,ink,W,H,staff));
        s = page(false,true);
        assertSame(s,AlignedAugmentations.apply(s,ink,W,H,staff));
        s = page(true,true).withMeterChanges(List.of(new ScoreMeterChange(0,4,4)));
        assertSame(s,AlignedAugmentations.apply(s,ink,W,H,staff));
    }

    @Test public void genuineFlagAndItsIsolatedStemRemainDistinct() {
        for (boolean flagged : new boolean[]{false,true}) {
            Arrays.fill(ink,(byte)255);
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int i=0; i<3; i++) {
                notes.add(new ScoreNoteEvent(0,.2f,4,i,3,(100+200*i)/(float)H,false,
                        0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,2).withStemDirection(-1));
                notes.add(new ScoreNoteEvent(0,.7f,4,i,3,(100+200*i)/(float)H,false,
                        0,i==0?1:0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,i==0?0:1).withStemDirection(-1));
            }
            for (int y=100; y<161; y++) Arrays.fill(ink,y*W+200,y*W+203,(byte)0);
            if (flagged) for (int y=135; y<158; y++) Arrays.fill(ink,y*W+210,y*W+215,(byte)0);
            var s = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes)
                    .withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
            var result = AlignedAugmentations.apply(s,ink,W,H,staff);
            assertEquals(flagged ? 1 : 0,result.notes().get(1).beamCount());
        }
    }
}
