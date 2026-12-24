// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MissingPickupStaffTest {
    private static final int W = 400, H = 480, X = 30;
    private final List<PlayingTechniqueDetector.Staff> lines = new ArrayList<>();
    private final byte[] ink = new byte[W * H];

    public MissingPickupStaffTest() {
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 4; i++)
            lines.add(new PlayingTechniqueDetector.Staff(28 + 120*i,92 + 120*i,16,i,4));
    }

    private void hook(int y, boolean head) {
        if (head) for (int j = -5; j <= 5; j++)
            Arrays.fill(ink,(y+j)*W+X-7,(y+j)*W+X+8,(byte) 0);
        for (int i = 0; i <= 48; i++) {
            ink[(y+i)*W+X-9] = 0;
            if (i >= 16) ink[(y+i)*W+X+(i < 29 ? 7 : i < 39 ? 2 : -5)] = 0;
        }
    }

    private ScorePageInterpretation page(boolean restored) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0,.5f,4,0,4,60f/H,false,0,0,2,1).withStemDirection(-1));
        if (restored) notes.add(new ScoreNoteEvent(0,.5f,4,1,4,180f/H,false,0,1,2,0).withStemDirection(-1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,.15f,0,1),
                new MeasureRegion(.16f,.55f,0,1),new MeasureRegion(.56f,1,0,1)),notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0,6,8)))
                .withRests(List.of(new ScoreRestEvent(0,.5f,.625f,.08f,2,4,.5),
                        new ScoreRestEvent(0,.5f,.875f,.08f,3,4,.5)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation p, byte[] original) {
        return OpeningPickupContent.pairedChord(p,0,ink,original,W,H,lines);
    }

    @Test public void needAHeadAndHookInBothRasters() {
        hook(60,true);
        hook(180,false);
        var p = page(false);
        assertSame(p,read(p,ink.clone()));
        var blank = ink.clone();
        hook(180,true);
        assertSame(p,read(p,blank));
        var fixed = read(p,ink.clone());
        assertTrue(fixed.openingPickup());
        assertEquals(1,fixed.notes().size());
        assertEquals(1,fixed.notes().get(0).beamCount());
    }

    @Test public void aRecognizedPartnerIsNotDuplicated() {
        hook(60,true);
        hook(180,true);
        var fixed = read(page(true),ink.clone());
        assertTrue(fixed.openingPickup());
        assertEquals(2,fixed.notes().size());
        assertEquals(1,fixed.notes().get(0).beamCount());
        assertSame(fixed,read(fixed,ink.clone()));
    }
}
