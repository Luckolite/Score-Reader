// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MiddleQuarterTest {
    private static final int W = 160, H = 400;
    private final byte[] gray = new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> lines = new ArrayList<>();
    private final List<ScoreNoteEvent> notes = new ArrayList<>();

    public MiddleQuarterTest() {
        Arrays.fill(gray,(byte)255);
        for (int i=0; i<4; i++) {
            int y = 50+100*i;
            lines.add(new PlayingTechniqueDetector.Staff(y-24,y+24,12,i,4));
            for (float x : new float[]{.2f,.8f})
                notes.add(new ScoreNoteEvent(0,x,4,i,4,(float)y/H,false,0,0,2,1).withStemDirection(-1));
            for (int[] point : new int[][]{{-1,-16},{1,-13},{3,-7},{-2,-4},{0,3},{-5,6},{-3,13}})
                gray[(y+point[1])*W+W/2+point[0]] = 0;
        }
    }

    private ScorePageInterpretation read() {
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.01f,.99f)),notes)
                .withRests(List.of(new ScoreRestEvent(0,.5f,.125f,36f/H,0,4,.25f)))
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
        return RepeatedQuarterRests.apply(page,new byte[W*H],gray,W,H,lines);
    }

    @Test public void independentPrintedQuartersAgree() {
        var result = read();
        assertEquals(4,result.rests().size());
        for (var z : result.rests()) assertEquals(1,z.durationBeats(),0);
        for (int i=0; i<8; i+=2) assertEquals(1,result.notes().get(i).followingRestBeats(),0);
    }

    @Test public void oneBlankPartOrIndependentPulseAbstains() {
        var old = notes.set(1,notes.get(1).withPositionInMeasure(.69f));
        assertEquals(1,read().rests().size());
        notes.set(1,old);
        Arrays.fill(gray,300*W,400*W,(byte)255);
        assertEquals(1,read().rests().size());
    }
}
