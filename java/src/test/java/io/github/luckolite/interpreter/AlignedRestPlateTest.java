// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class AlignedRestPlateTest {
    private static final int W = 400, H = 300;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(30,110,20,0,2),
            new PlayingTechniqueDetector.Staff(160,240,20,1,2));
    private static byte[] printed(boolean complete) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte)255);
        for (var row : STAFFS) for (int j = (int)row.top(); j <= row.bottom(); j += 20)
            Arrays.fill(ink,j*W,(j+1)*W,(byte)0);
        for (int j = complete ? 56 : 66; j < 70; j++)
            Arrays.fill(ink,j*W+188,j*W+213,(byte)0);
        return ink;
    }

    private static CenteredWholeMeasureRest.OwnedSilence proof(boolean aligned, boolean complete) {
        var bars = List.of(new MeasureRegion(0,1,0,1));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 2; i++) for (int h = 0; h < 2; h++) for (int k = 0; k < 2; k++)
            notes.add(new ScoreNoteEvent(0, .1f + i * .2f, k*3, h, 2,
                    (100f + 130*h - 30*k)/H, false, 0, 0).withStemDirection(-1));
        notes.add(new ScoreNoteEvent(0,.50f,5,0,2, 60f/H,false,0,0));
        var rests = List.of(new ScoreRestEvent(0, aligned ? .50f : .60f,.68f,.10f,1,2,1),
                new ScoreRestEvent(0, .77f,.68f,.08f,1,2,.5));
        return CenteredWholeMeasureRest.reconcilePitchAliases(
                notes, rests, bars, STAFFS, printed(true), printed(complete), W, H);
    }

    @Test public void fullPlateAboveAnIndependentQuarterRestOwnsTheEmptyTail() {
        var result = proof(true,true);
        assertEquals(8, result.notes().size());
        assertEquals(1, result.rests().stream().filter(r -> r.durationBeats() == 2 && r.staffIndex() == 0).count());
    }

    @Test public void incompleteOrUnpairedInkCannotEraseAPitch() {
        for (var result : List.of(proof(false, true), proof(true,false))) {
            assertEquals(9,result.notes().size());
            assertEquals(2,result.rests().size());
        }
    }
}
