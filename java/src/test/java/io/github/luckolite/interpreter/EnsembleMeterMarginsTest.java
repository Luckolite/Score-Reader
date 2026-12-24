// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleMeterMarginsTest {
    private static final int W = 400, H = 480;
    private final byte[] gray = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> staves = new ArrayList<>();
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    private static final List<MeasureRegion> BARS = List.of(new MeasureRegion(.2f,.9f,0,1));

    public EnsembleMeterMarginsTest() {
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < 4; i++) {
            int y = 60 + 120*i;
            staves.add(new PlayingTechniqueDetector.Staff(y-32,y+32,16,i,4));
            for (int j = -2; j <= 2; j++) {
                gray[(y-8+j)*W+88] = gray[(y+8+j)*W+88] = gray[(y-8+j)*W+104] = 0;
            }
            notes.add(new ScoreNoteEvent(0,16f/280,4,i,4,y/(float)H,false,0,0,2,1));
            notes.add(new ScoreNoteEvent(0,.5f,4,i,4,y/(float)H,false,0,0,2,2)
                    .withBeamDotsAndStem(0,1,1,2));
        }
    }

    private ScorePageInterpretation run() {
        return EnsembleMeterMargins.apply(new ScorePageInterpretation(BARS,notes),gray,W,H,staves);
    }

    @Test public void repeatedSignsLeaveDottedChord() {
        notes.set(1,notes.get(1).withBeamDotsAndStem(1,1,-1,0));
        assertEquals(1,run().notes().get(0).beamCount());
        gray[56*W+216] = gray[64*W+224] = 0;
        var result = run();
        assertEquals(4,result.notes().size());
        assertEquals(2,result.notes().get(0).unbeamedDurationBeats(),0);
        assertEquals(1,result.notes().get(0).augmentationDots());
    }

    @Test public void sparseOrStemmedHeadersRetainNotes() {
        notes.set(0,notes.get(0).withStemDirection(1));
        assertEquals(5,run().notes().size());
        notes.set(2,notes.get(2).withStemDirection(-1));
        assertEquals(8,run().notes().size());
    }

    @Test public void absenceOfSignsRetainsEveryAttack() {
        Arrays.fill(gray,(byte)255);
        assertEquals(notes,run().notes());
    }

    @Test public void onlyEndPillarWithContinuousInkRemovesFlaggedFragment() {
        var n = new ScoreNoteEvent(0,1,5,1,4,.38f,false,0,3,2,0).withStemDirection(-1);
        notes.add(n);
        assertEquals(5,run().notes().size());
        for (int i=0;i<H;i++) gray[i*W+360]=0;
        assertEquals(4,run().notes().size());
        notes.add(new ScoreNoteEvent(0,.96f,5,1,4,.38f,false,0,3,2,0).withStemDirection(-1));
        assertEquals(5,run().notes().size());
    }

    @Test public void courtesyRequiresSeparatedRulesAndThreeIndependentSymbols() {
        byte[] labels = new byte[W*H];
        for (int i=0; i<3; i++) {
            int y=60+120*i;
            for (int row=y-20;row<y+20;row++)
                Arrays.fill(labels,row*W+360,row*W+378,OmrMeasurePostProcessor.SYMBOL);
        }
        for (int row=28;row<=452;row++) gray[row*W+332]=0;
        assertEquals(-1, EnsembleMeterMargins.courtesyPillar(labels,gray,W,360,28,452,staves));
        for (int row=28;row<=452;row++) gray[row*W+342]=0;
        assertEquals(332, EnsembleMeterMargins.courtesyPillar(labels,gray,W,360,28,452,staves));
        var n = new ScoreNoteEvent(0,.99f,5,1,4,.38f,false,0,3,2,0).withStemDirection(-1)
                .withArticulations(NoteOrnament.GRACE);
        var slashed = n.withArticulations(NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH);
        var before = n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
        var score = new ScorePageInterpretation(BARS,List.of(n,slashed,before));
        assertEquals(List.of(slashed,before),
                EnsembleMeterMargins.apply(score,labels,gray,null,W,H,staves).notes());
        Arrays.fill(labels,300*W,320*W,(byte)0);
        assertSame(score,EnsembleMeterMargins.apply(score,labels,gray,null,W,H,staves));
        assertEquals(-1, EnsembleMeterMargins.courtesyPillar(labels,gray,W,360,28,452,staves));
    }
}
