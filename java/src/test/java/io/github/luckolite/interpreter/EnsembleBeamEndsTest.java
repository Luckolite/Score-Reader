// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleBeamEndsTest {
    private static final int W = 400, H = 400;
    private final byte[] gray = new byte[W * H];

    private ScorePageInterpretation run(ScoreNoteEvent... notes) {
        var p = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)),List.of(notes));
        return EnsembleBeamEnds.apply(p,gray,W,H,List.of(
                new PlayingTechniqueDetector.Staff(48,112,16,0,3),
                new PlayingTechniqueDetector.Staff(168,232,16,1,3),
                new PlayingTechniqueDetector.Staff(288,352,16,2,3)));
    }

    public EnsembleBeamEndsTest() {
        Arrays.fill(gray,(byte)255);
    }

    private ScoreNoteEvent note(int x, int y, int step, int dots, int beams, int duration) {
        return new ScoreNoteEvent(0,x/(float)W,step,0,3,y/(float)H,false,dots,beams,2,duration)
                .withStemDirection(1);
    }

    @Test public void thickBeamAboveDottedPairOwnsHook() {
        var dotted=note(148,112,0,1,1,0);
        var head=note(200,112,0,0,1,0);
        var hook=note(200,64,6,0,2,0).withStemDirection(0);
        assertEquals(3,run(dotted,head,hook).notes().size());
        for (int i=48;i<54;i++) Arrays.fill(gray,i*W+150,i*W+208,(byte)0);
        var output=run(dotted,head,hook).notes();
        assertEquals(2,output.size());
        assertEquals(2,output.get(1).beamCount());
        assertEquals(3,run(dotted.withoutAugmentationDots(),head,hook).notes().size());
        assertEquals(3,run(dotted,head,hook.withStemDirection(1)).notes().size());
        assertEquals(4,run(dotted,note(176,96,2,0,1,0),head,hook).notes().size());
    }

    @Test public void onlyOneHollowCounterBetweenAccidentalAndDuplicate() {
        var bass=note(200,136,-3,1,0,2);
        var upper=note(200,107,1,1,0,2).withWrittenAccidental(1);
        var lower=note(200,117,-1,0,0,1);
        assertEquals(3,run(bass,upper,lower).notes().size());
        gray[108*W+196]=gray[116*W+204]=0;
        assertEquals(2,run(upper,lower).notes().size());
        var output=run(bass,upper,lower).notes();
        assertEquals(2,output.size());
        assertEquals(0,output.get(1).staffStep());
        assertEquals(1,output.get(1).writtenAccidental());
        assertEquals(3,run(bass,upper,note(200,123,-1,0,0,1)).notes().size());
    }

    @Test public void sharedRuleNeedsAContinuousLineAndNoIndependentSecondStroke() {
        var staves = List.of(new PlayingTechniqueDetector.Staff(48,112,16,0,3),
                new PlayingTechniqueDetector.Staff(168,232,16,1,3),
                new PlayingTechniqueDetector.Staff(288,352,16,2,3));
        var columns = List.of(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,0))),
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0,1))));
        var hook = new ScoreBeamSource.Hook(0,2,ScoreBeamSource.Direction.FORWARD);
        var group = new ScoreBeamSource.Group("pair",columns,List.of(1),List.of(hook));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)), List.of(
                note(100,88,3,0,2,0),note(180,80,4,0,1,0),note(260,72,5,0,0,1).withStemDirection(-1)))
                .withBeamSource(ScoreBeamSource.capture(0,3,List.of(group),List.of()))
                .withMeterChanges(List.of(new ScoreMeterChange(0,2,4)));
        for (int y=32;y<=88;y++) Arrays.fill(gray,y*W+107,y*W+110,(byte)0);
        for (int y=32;y<=42;y++) Arrays.fill(gray,y*W+107,y*W+190,(byte)0);
        assertEquals(score,EnsembleBeamEnds.apply(score,gray,W,H,staves));
        Arrays.fill(gray,47*W,49*W,(byte)0);
        var fixed = EnsembleBeamEnds.apply(score,gray,W,H,staves);
        assertEquals(1,fixed.notes().get(0).beamCount());
        assertTrue(fixed.beamSource().groups().get(0).hooks().isEmpty());
        assertEquals(List.of(1),fixed.beamSource().groups().get(0).bridges());
        var longer = score.withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
        assertEquals(longer,EnsembleBeamEnds.apply(longer,gray,W,H,staves));
        for (int y=48;y<=55;y++) Arrays.fill(gray,y*W+107,y*W+124,(byte)0);
        assertEquals(score,EnsembleBeamEnds.apply(score,gray,W,H,staves));
    }
}
