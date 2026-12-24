// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class OpposedTripletsTest {
    static final int W = 480, H = 300;
    private static void fill(byte[] gray, int x1, int y1, int x2, int y2) {
        for (int y = y1; y <= y2; y++) Arrays.fill(gray, y*W + x1, y*W + x2 + 1, (byte) 0);
    }
    private static ScorePageInterpretation read(boolean upperBeam, boolean allStems, boolean tuplets) {
        byte[] gray = new byte[W*H];
        Arrays.fill(gray, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++) {
            int x = 80 + 48*i;
            var n = new ScoreNoteEvent(0, (float)x/W, 4, 0, 1, .5f, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0f).withStemDirection(-1);
            notes.add(tuplets ? n.withTupletRatio(3, 2) : n);
            fill(gray, x-11, 145, x+11, 155);
            fill(gray, x-12, 150, x-10, 220);
            if (i%3 != 1 && (allStems || i != 5)) fill(gray, x+10, 80, x+12, 150);
            if (i%3 == 0) fill(gray, x-12, 211, x+86, 220);
        }
        if (upperBeam) fill(gray, 90, 80, 332, 89);
        var p = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
        var group = new ScoreClockContextSource.VoiceGroup(0, 0, 1, "line", 0,
                ScoreClockContextSource.GroupKind.ATTACK_CHORD, List.of(4), List.of(), "", "test",
                ScoreClockContextSource.Status.OBSERVATION);
        p = p.withClockContextSource(new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(),
                6, 1, 0, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(group), List.of(), List.of()));
        return OpposedTriplets.apply(p, gray, W, H, List.of(new PlayingTechniqueDetector.Staff(110,190,20,0,1)));
    }
    @Test public void keepOppositeStemsAndTupletDurations() {
        var result = read(true, true, true);
        assertEquals(List.of(9), result.clockContextSource().voiceGroups().get(0).noteIndices());
        var notes = result.notes();
        assertEquals(12, notes.size());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            assertEquals(3, n.tupletDivisor());
            assertEquals((i&1) == 0 ? 1 : -1, n.stemDirection());
        }
    }
    @Test public void requireRepeatedPrintedPairs() {
        assertEquals(6, read(false, true, true).notes().size());
        assertEquals(6, read(true, false, true).notes().size());
        assertEquals(6, read(true, true, false).notes().size());
    }
}
