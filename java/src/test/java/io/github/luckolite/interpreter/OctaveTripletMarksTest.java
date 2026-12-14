// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OctaveTripletMarksTest {
    private static final int W = 600, H = 600;
    private final byte[] ink = new byte[W * H];

    private ScorePageInterpretation row(int stem, int count, boolean ledger) {
        Arrays.fill(ink, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 3; i++) {
            int x = 120 + 55 * i, y = 200 - i * 10;
            int dash = y - (stem > 0 ? 64 : 26);
            int half = ledger ? 17 : 12;
            if (i < count) for (int r = dash; r < dash + 4; r++)
                Arrays.fill(ink, r * W + x - half, r * W + x + half, (byte) 0);
            notes.add(new ScoreNoteEvent(0, x / (float) W, 8 + i, 0, 2, y / (float) H,
                    false, 0, 1, 2, 0, 3, 0, 0, 30, false, 0, false, 0, 0, 2).withStemDirection(stem));
            notes.add(new ScoreNoteEvent(0, x / (float) W, 1 + i, 0, 2, (y + 70f) / H,
                    false, 0, 1, 2, 0, 3, 0, 0, 30, false, 0, false, 0, 0, 2).withStemDirection(stem));
            if (i == 0) notes.add(new ScoreNoteEvent(0, (x + 3f) / W, 5, 0, 2, (y + 30f) / H,
                    false, 0, 0, 2, 1, 1, 0, 0, 30, false, 0, false, 0, 0, 1).withStemDirection(-stem));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .766667f)),
                notes, 1, List.of(), List.of());
    }

    @Test public void followsBothMovingOctaveHeadsAndLeavesHeldVoiceAlone() {
        for (int stem : new int[]{-1, 1}) {
            var score = row(stem, 3, false);
            var fixed = OctaveTripletMarks.apply(score, ink, ink.clone(), W, H);
            for (int i = 0; i < 7; i++)
                assertEquals(i == 2 ? 0 : NoteArticulation.TENUTO, fixed.notes().get(i).articulations());
            assertSame(fixed, OctaveTripletMarks.apply(fixed, ink, ink.clone(), W, H));
        }
    }

    @Test public void twoDashesDoNotAuthorizeAThird() {
        var score = row(1, 2, false);
        var partial = ink.clone();
        row(1, 3, false);
        assertSame(score, OctaveTripletMarks.apply(score, partial, ink, W, H));
        assertSame(score, OctaveTripletMarks.apply(score, ink, partial, W, H));
    }

    @Test public void longLedgerRulesDoNotBecomeTenutos() {
        var score = row(-1, 3, true);
        assertSame(score, OctaveTripletMarks.apply(score, ink, ink.clone(), W, H));
    }

    @Test public void leadingAndTrailingOctaveDotsAreNotStaccatos() {
        Arrays.fill(ink, (byte) 255);
        for (int x = 120; x <= 211; x += 13)
            for (int y = 170; y < 176; y++)
                Arrays.fill(ink, y * W + x - 3, y * W + x + 3, (byte) 0);
        var anchors = List.of(new NoteArticulationDetector.Anchor(120, 196, 20, 0),
                new NoteArticulationDetector.Anchor(211, 196, 20, 0));
        assertArrayEquals(new int[]{0, 0}, NoteArticulationDetector.detect(new byte[ink.length], ink, W, H, anchors));
        Arrays.fill(ink, (byte) 255);
        for (int y = 170; y < 176; y++)
            Arrays.fill(ink, y * W + 117, y * W + 123, (byte) 0);
        assertArrayEquals(new int[]{NoteArticulation.STACCATO, 0},
                NoteArticulationDetector.detect(new byte[ink.length], ink, W, H, anchors));
    }
}
