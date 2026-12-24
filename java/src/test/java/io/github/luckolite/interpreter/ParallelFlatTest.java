// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ParallelFlatTest {
    private static ScorePageInterpretation read(boolean bowl, boolean parallel, boolean accidental, boolean doubleBeam) {
        int w = 500, h = 800;
        byte[] gray = new byte[w*h];
        Arrays.fill(gray, (byte) 255);
        for (int y = 615; y <= 655; y++) gray[y*w+250] = 0;
        if (bowl) {
            gray[640*w+260] = gray[635*w+255] = gray[650*w+255] = 0;
        }
        var rows = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (int i = 0; i < 4; i++) rows.add(new PlayingTechniqueDetector.Staff(40+i*180,120+i*180,20,i,4));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int j = 0; j < 4; j++) for (int i = 2; i < 4; i++) {
            int step = 5-j + (i == 2 ? 2 : 0) + (!parallel && j == 1 && i == 2 ? 1 : 0);
            int beams = (i == 3 && (j == 1 || j == 2)) || (doubleBeam && j == 1) ? 2 : 1;
            var n = new ScoreNoteEvent(0, (100+j*60f)/w, step, i, 4, (120+i*180-10f*step)/h,
                    false, 0, beams, i == 2 && j == 3 && accidental ? -1 : ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                    .withStemDirection(1);
            notes.add(i == 3 && j == 2 ? n.withFollowingRest(.25f) : n);
        }
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withRests(List.of(new ScoreRestEvent(0, 255f/w, 633f/h, 50f/h, 3, 4, .25)));
        return EnsembleRestInk.parallelFlat(page, new EnsembleRestInk.Raster(gray,w,h), rows);
    }

    @Test public void parallelContourAndPrintedBowlAgree() {
        var page = read(true, true, true, false);
        assertTrue(page.rests().isEmpty());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FLAT, page.notes().get(7).writtenAccidental());
        assertEquals(0, page.notes().get(5).followingRestBeats(), 0);
        for (var n : page.notes()) assertEquals(1, n.beamCount());
    }

    @Test public void preservesRestWithoutIndependentEvidence() {
        for (var page : List.of(read(false,true,true,false), read(true,false,true,false),
                read(true,true,false,false), read(true,true,true,true))) {
            assertEquals(1, page.rests().size());
            assertEquals(.25, page.notes().get(5).followingRestBeats(), 0);
            assertEquals(2, page.notes().get(3).beamCount());
        }
    }
}
