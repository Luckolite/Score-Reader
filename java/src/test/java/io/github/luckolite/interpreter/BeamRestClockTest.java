// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BeamRestClockTest {
    private static final int W = 400, H = 400;
    private static final List<PlayingTechniqueDetector.Staff> LINES = List.of(
            new PlayingTechniqueDetector.Staff(48,112,16,0,3),
            new PlayingTechniqueDetector.Staff(168,232,16,1,3),
            new PlayingTechniqueDetector.Staff(288,352,16,2,3));

    private static ScoreClockContextSource.PrintedValue reading(int index) {
        return new ScoreClockContextSource.PrintedValue(index, 0, index, 3,
                ScoreClockContextSource.ValueKind.UNKNOWN, .5f, 0, 1,
                ScoreClockContextSource.ValueRoute.OPAQUE_DEFAULT, "unknown", 0,
                0, 0, 0, 0, "", "", ScoreClockContextSource.Model.NONE,
                ScoreClockContextSource.Status.OBSERVATION);
    }

    private static ScoreClockContextSource.RestValue rest(int index) {
        return new ScoreClockContextSource.RestValue(index, 0, 0, 3,
                ScoreClockContextSource.RestKind.UNKNOWN, index == 0 ? 1 : .5f,
                0, "", "unknown", ScoreClockContextSource.Status.OBSERVATION);
    }

    @Test public void matchedQuarterRestsPreserveUnrelatedEvidence() {
        var high = new ScoreNoteEvent(0,.2f,10,0,3,.08f,false,0,1,2,0).withStemDirection(-1);
        var peer = new ScoreNoteEvent(0,.2f,4,1,3,.5f,false,0,1,2,0).withStemDirection(-1);
        var beam = ScoreBeamSource.capture(0,2,List.of(),List.of());
        var base = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,0,1)), List.of(high,peer))
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4)))
                .withRests(List.of(new ScoreRestEvent(0,.5f,.2f,.12f,0,3,1),
                        new ScoreRestEvent(0,.8f,.2f,.12f,0,3,.5)))
                .withBeamSource(beam);
        var origin = new ScoreClockContextSource.Origin("",0,1,W,H,"","");
        var voice = new ScoreClockContextSource.VoiceGroup(0,0,3,"v",0,
                ScoreClockContextSource.GroupKind.REST,List.of(),List.of(1),"","rest",
                ScoreClockContextSource.Status.OBSERVATION);
        byte[] gray = new byte[W*H];
        Arrays.fill(gray,(byte)255);
        for (int y = 32; y < 90; y++) gray[y*W+71] = 0;
        for (int y = 60; y < 100; y++)
            for (int x : new int[]{200,320}) Arrays.fill(gray,y*W+x-5,y*W+x+5,(byte)0);
        for (int mode = 0; mode < 3; mode++) {
            var context = new ScoreClockContextSource(origin,2,1,2,List.of(),List.of(),List.of(),
                    List.of(reading(0),reading(1)),List.of(),mode == 1 ? List.of(rest(0),rest(1)) : List.of(rest(0)),
                    mode == 2 ? List.of(voice) : List.of(),List.of(),List.of());
            var page = base.withClockContextSource(context);
            var result = EnsembleBeamEnds.apply(page,gray,W,H,LINES);
            if (mode == 0) {
                assertEquals(1, result.rests().get(1).durationBeats(),0);
                assertEquals(0, result.notes().get(0).beamCount());
                assertEquals(context.withoutNoteObservations(java.util.Set.of(0)), result.clockContextSource());
            } else assertSame(page,result);
            assertEquals(beam,result.beamSource());
        }
    }
}
