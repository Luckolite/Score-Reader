// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class SimpleOffbeatChordsTest {
    private static ScoreNoteEvent note(float x, int staff, int step, int beams, int length) {
        return new ScoreNoteEvent(0, x, step, staff, 2, staff == 0 ? .2f : .8f, false,
                0, beams, 2, length).withStemDirection(-1);
    }

    @Test public void repeatedRestsProveDisplacedChordsAgainstQuarterPulses() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < 4; i++) {
            float x = .08f + .24f * i;
            notes.add(note(x, 0, 5, 0, 1));
            notes.add(note(x, 0, 9, 0, 1));
            notes.add(note(x + .10f, 1, 3, 1, 0));
            notes.add(note(x + .13f, 1, 4, i == 2 ? 2 : 1, 0));
            rests.add(new ScoreRestEvent(0, x, .7f, .08f, 1, 2, .5));
        }
        var result = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        assertTrue(OffbeatChordPulse.simple(notes, rests, result));
        for (int i = 0; i < notes.size(); i++) {
            var pulse = result.get(notes.get(i));
            assertEquals(i / 4 + (i % 4 < 2 ? 0 : .5), pulse.onset(), 0);
            assertEquals(i % 4 < 2 ? 1 : .5, pulse.duration(), 0);
        }
        result.clear();
        assertFalse(OffbeatChordPulse.simple(notes, rests.subList(1, 4), result));
        notes.add(note(.62f, 1, 2, 1, 0));
        assertFalse(OffbeatChordPulse.simple(notes, rests, result));
        assertTrue(result.isEmpty());
    }

    @Test public void aMiddleRestLeavesFourEighthsBeforeAndThreeAfter() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            float x = .08f + .12f * i;
            if (i % 4 == 0) {
                notes.add(note(x, 0, 6, 0, 2));
                notes.add(note(x, 0, 10, 0, 2));
            }
            if (i == 4) continue;
            notes.add(note(x, 1, 2, i > 4 ? 2 : 1, 0));
            notes.add(note(x, 1, 5, i > 4 ? 2 : 1, 0));
        }
        var result = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        assertTrue(OffbeatChordPulse.simple(notes, List.of(new ScoreRestEvent(0, .56f,.7f,.1f,1,2,.5)), result));
        assertEquals(3.5, result.get(notes.get(notes.size()-1)).onset(), 0);
        assertEquals(.5, result.get(notes.get(notes.size()-1)).duration(), 0);
    }

    @Test public void joinedLetterGroupsRequireACommonBaseline() {
        byte[] raster = new byte[300*100];
        Arrays.fill(raster, (byte)255);
        for (int y = 36; y < 53; y++) {
            Arrays.fill(raster, y*300+40, y*300+85, (byte)0);
            Arrays.fill(raster, y*300+89, y*300+105, (byte)0);
        }
        assertFalse(FragmentedHeadRecovery.joinedCaption(raster,300,100,52,42,16));
        for (int y = 29; y < 53; y++) Arrays.fill(raster,y*300+109,y*300+168,(byte)0);
        assertTrue(FragmentedHeadRecovery.joinedCaption(raster,300,100,52,42,16));
        assertFalse(FragmentedHeadRecovery.joinedCaption(raster,300,100,86,42,16));
    }
    @Test public void aPairedPausePrecedesTwoWrittenEighths() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (float x : new float[]{.1f, .3f}) for (int hand = 0; hand <= 1; hand++) {
            notes.add(note(x,hand,4,0,1));
            notes.add(note(x,hand,6,0,1));
        }
        notes.add(note(.70f,0,4,1,0).withStemDirection(1));
        notes.add(note(.86f,0,5,0,1).withStemDirection(1));
        var rests = List.of(new ScoreRestEvent(0,.50f,.3f,.1f,0,2,1),
                new ScoreRestEvent(0,.50f,.7f,.1f,1,2,1),
                new ScoreRestEvent(0,.70f,.7f,.1f,1,2,1));
        var result = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        assertTrue(OffbeatChordPulse.simple(notes,rests,result));
        assertEquals(3.5,result.get(notes.get(9)).onset(),0);
        assertEquals(.5,result.get(notes.get(9)).duration(),0);
    }
}
