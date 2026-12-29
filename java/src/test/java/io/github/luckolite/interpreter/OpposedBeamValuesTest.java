// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpposedBeamValuesTest {
    private static final int W = 460, H = 320;
    private final byte[] ink = new byte[W*H];
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    public OpposedBeamValuesTest() {
        Arrays.fill(ink, (byte) 255);
        for (int j = 0; j < 8; j++) {
            int x = 35 + 52*j;
            for (int v = 112; v < 190; v++) ink[v*W+x+8] = 0;
            var up = new ScoreNoteEvent(0, (float)x/W, -2, 1, 2, 192f/H, false, 0, 1)
                    .withBeamAndStem(j==2 ? 2 : 1, 1, 0);
            notes.add(up);
            if (j%4 != 0) continue;
            for (int v = 112; v < 122; v++) Arrays.fill(ink, v*W+x+8, v*W+x+165, (byte) 0);
            for (int v = 192; v < 218; v++) ink[v*W+x+16] = 0;
            notes.add(up.withPositionInMeasure((x+23f)/W).withBeamAndStem(1,-1,0));
        }
    }
    private List<ScoreNoteEvent> decode(byte[] original) {
        return UnisonPhraseInk.opposedBeamValues(notes, new ArrayList<>(notes), List.of(), List.of(new MeasureRegion(0,1,0,1,0)),
                List.of(new SixteenthRestDetector.Staff(112,176,16,1,2)), ink, original, W, H);
    }
    @Test public void keepsSeparateDurationsAndCommonOnsets() {
        var result = decode(ink.clone());
        for (int j : new int[]{0,5}) {
            assertEquals(result.get(j).positionInMeasure(), result.get(j+1).positionInMeasure(), 0);
            assertEquals(2, result.get(j+1).unbeamedDurationBeats(), 0);
            assertEquals(0, result.get(j+1).beamCount());
            assertEquals(1, result.get(j+3).beamCount());
        }
    }
    @Test public void missingSemanticCompanionRequiresItsOwnHeadAndShaft() {
        notes.remove(1);
        assertSame(notes, decode(ink.clone()));
        for (int v = 183; v < 199; v++) Arrays.fill(ink, v*W+51, v*W+65, (byte) 0);
        var result = decode(ink.clone());
        assertEquals(10, result.size());
        assertEquals(result.get(0).positionInMeasure(), result.get(9).positionInMeasure(), 0);
        assertEquals(2, result.get(9).unbeamedDurationBeats(), 0);
    }

    @Test public void rejectsMissingShaftOrSecondBeam() {
        byte[] erased = ink.clone();
        for (int v = 192; v < 218; v++) erased[v*W+51] = (byte)255;
        assertSame(notes,decode(erased));
        byte[] doubleBeam = ink.clone();
        for (int v = 128; v < 138; v++) Arrays.fill(doubleBeam,v*W+43,v*W+200,(byte)0);
        assertSame(notes,decode(doubleBeam));
    }
}
