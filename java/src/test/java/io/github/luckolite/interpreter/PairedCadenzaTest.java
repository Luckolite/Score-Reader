// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PairedCadenzaTest {
    private static final int W = 1000, H = 400;
    private final byte[] gray = new byte[W*H], labels = new byte[W*H];
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    private final List<PlayingTechniqueDetector.Staff> staffs = List.of(
            new PlayingTechniqueDetector.Staff(100,140,10,0,2),
            new PlayingTechniqueDetector.Staff(240,280,10,1,2));

    private void ink(int x, int y, int width, int height) {
        for (int j = y; j < y+height; j++) Arrays.fill(gray,j*W+x,j*W+x+width,(byte)0);
    }

    private void note(int x, int y, int staff, int direction, int dots) {
        notes.add(new ScoreNoteEvent(0,x/(float)W,((staff==0 ? 140 : 280)-y)/5,staff,2,
                y/(float)H,false,dots,2,2,0).withStemDirection(direction));
    }

    private ScorePageInterpretation source() {
        Arrays.fill(gray,(byte)255);
        for (int i=0; i<4; i++) {
            int x=35+34*i;
            ink(x-5,255,2,45);
            note(x,255,1,-1,0);
            note(x,140,0,-1,0);
            if (i%2==0) note(x,110,0,1,0);
        }
        note(180,130,0,1,1);
        note(180,255,1,-1,1);
        ink(230,70,610,7);
        ink(220,277,610,6);
        ink(340,52,9,9);
        for (int i=1;i<=10;i++) ink(342+10*i,52,5,4);
        ink(443,52,3,10);
        for (int i=0;i<24;i++) {
            int x=226+26*i;
            boolean crossed=i>=4 && i<18;
            ink(x+4,72,2,39);
            ink(x-5,crossed ? 130 : 255,2,crossed ? 150 : 25);
            if (i==7) note(x-12,105,0,1,0);
            if (i!=10) note(x,110,0,1,0);
            else {
                ink(x-3,107,7,7);
                for (int j=107;j<=113;j++) Arrays.fill(labels,j*W+x-3,j*W+x+4,(byte)2);
            }
            note(x,crossed ? 130 : 255,crossed ? 0 : 1,-1,0);
        }
        for (int x : new int[]{852,888,924,960,985}) note(x,125,0,1,0);
        note(852,255,1,-1,1);
        note(985,255,1,0,0);
        ink(921,253,5,20);
        ink(985,253,2,13);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.2f,.8f)),notes);
    }

    private ScorePageInterpretation apply(ScorePageInterpretation source) {
        return PairedCadenza.read(source,staffs,labels,gray,W,H);
    }

    @Test public void twoRailsGiveIndependentWrittenClocksAndUpperGraceOwnership() {
        var result=apply(source());
        // Four sixteenths, dotted quarter, twenty-four paired eighths, three closing beats.
        assertEquals(17.5,FreeTimeCadenza.spans(result).getOrDefault(0,0d),0);
        assertEquals(2,result.rests().size());
        assertEquals(14,result.notes().stream().filter(ScoreNoteEvent::crossStaffBeam).count());
        assertTrue(result.notes().stream().anyMatch(n -> n.octaveShift()==1));
        assertTrue(result.notes().stream().noneMatch(n -> n.stemDirection()<0 && n.octaveShift()!=0));
        var row=result.notes();
        var grace=row.stream().filter(ScoreNoteTiming::grace).findFirst().orElseThrow();
        var up=row.get(row.indexOf(grace)+1);
        var down=row.get(row.indexOf(grace)+2);
        try (var session=ScoreNoteTiming.beginTimingSession(result)) {
            assertEquals(6,ScoreNoteTiming.beatInMeasure(grace,row,17.5f),0);
            assertEquals(6.125,ScoreNoteTiming.beatInMeasure(up,row,17.5f),0);
            assertEquals(6,ScoreNoteTiming.beatInMeasure(down,row,17.5f),0);
        }
    }

    @Test public void missingCounterBeamOrClosingRestRejectsEntireEdit() {
        var page=source();
        Arrays.fill(gray,277*W,284*W,(byte)255);
        assertSame(page,apply(page));
        ink(220,277,610,6);
        Arrays.fill(gray,253*W,274*W,(byte)255);
        assertSame(page,apply(page));
        assertTrue(FreeTimeCadenza.spans(page).isEmpty());
    }
}
