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
    private ScorePageInterpretation repeated(boolean dot, boolean disagreement) {
        Arrays.fill(ink,(byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 2; m++) {
            int y = 100+200*m, stem = m == 0 ? 1 : -1;
            if (dot || m == 0)
                for (int v = y-4; v <= y+4; v++) Arrays.fill(ink,W*v+64,W*v+73,(byte)0);
            int[] flags = {0,2,2,1,1};
            for (int i=0; i<flags.length; i++) {
                int x = i == 0 ? 15 : 55+i*50;
                notes.add(new ScoreNoteEvent(m,(float)x/W,4,m,3,(float)y/H,false,
                        0,m==0 && i==3 ? 3 : flags[i],ScoreNoteEvent.ACCIDENTAL_FROM_KEY,i==0?1:0).withStemDirection(stem));
                for (int count=0; count<(disagreement && i==3 && m==1 ? 2 : flags[i]); count++) {
                    for (int j=0; j<9; j++) {
                        int v = y-stem*(32+count*17+j), u = x+(stem>0?16:-3);
                        Arrays.fill(ink,W*v+u,W*v+u+7,(byte)0);
                    }
                }
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1),new MeasureRegion(0,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
    }

    @Test public void repeatedSyllablesNeedTheirOwnDotsAndMatchingVisibleFlags() {
        var printed = repeated(true,false);
        var recovered = AlignedAugmentations.apply(printed,ink,W,H,staff);
        assertEquals(1,recovered.notes().get(0).augmentationDots());
        assertEquals(1,recovered.notes().get(3).beamCount());
        assertEquals(1,recovered.notes().get(5).augmentationDots());
        var undotted = repeated(false,false);
        assertSame(undotted,AlignedAugmentations.apply(undotted,ink,W,H,staff));
        var contrary = repeated(true,true);
        assertSame(contrary,AlignedAugmentations.apply(contrary,ink,W,H,staff));
    }
    private ScorePageInterpretation reduction(boolean secondRail, boolean mismatch) {
        int width = 400, height = 900;
        var gray = new byte[width*height];
        Arrays.fill(gray,(byte)255);
        var staves = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (int i=0; i<4; i++) staves.add(new PlayingTechniqueDetector.Staff(70+200*i,150+200*i,20,i,4));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int j=0; j<3; j++) {
            int x = 70+110*j;
            for (int i=0; i<4; i++) {
                int step = 6-2*(i%2)+(mismatch && i==1 && j==1 ? 1 : 0);
                int line = i < 2 ? i : 3;
                int beams = j==0 ? (i==3 ? 1 : 0) : j==2 && i==2 ? 3 : 1;
                notes.add(new ScoreNoteEvent(0,(float)x/width,step,line,4,(float)(150+200*line-10*step)/height,
                        false,0,beams,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,beams==0?1:0).withStemDirection(i%2==0?1:-1));
            }
        }
        for (int y=710; y<752; y++) gray[width*y+60] = 0;
        if (secondRail) for (int y=735; y<745; y++) Arrays.fill(gray,width*y+63,width*y+79,(byte)0);
        for (int y=640; y<=647; y++) Arrays.fill(gray,width*y+181,width*y+295,(byte)0);
        if (secondRail) for (int y=656; y<=663; y++) Arrays.fill(gray,width*y+181,width*y+295,(byte)0);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4)));
        return AlignedAugmentations.apply(page,gray,width,height,staves);
    }

    @Test public void aReductionNeedsTwoIndependentPartsAndOnePhysicalRail() {
        assertEquals(0,reduction(false,false).notes().get(3).beamCount());
        assertEquals(1,reduction(true,false).notes().get(3).beamCount());
        assertEquals(1,reduction(false,false).notes().get(10).beamCount());
        assertEquals(3,reduction(true,false).notes().get(10).beamCount());
        assertEquals(3,reduction(false,true).notes().get(10).beamCount());
    }
}
