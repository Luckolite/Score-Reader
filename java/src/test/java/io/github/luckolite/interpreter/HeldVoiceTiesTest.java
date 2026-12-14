// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HeldVoiceTiesTest {
    private static final int W = 800, H = 600;
    private final byte[] ink = new byte[W * H];

    private ScoreNoteEvent head(int x, int step, int stem, int beams, float length, boolean moving, int sign) {
        return new ScoreNoteEvent(x / 400, (x % 400) / 400f, step, 0, 2, (200 - step * 10f) / H,
                false, 0, beams, sign, length, moving ? 3 : 1, 0f, 0, 30, false, 0f,
                false, 0, 0, moving ? 2 : 1).withStemDirection(stem);
    }

    private ScorePageInterpretation fixture(boolean across, boolean curve, int sign) {
        Arrays.fill(ink, (byte) 255);
        int left = across ? 250 : 100;
        for (int x = left; x <= left + 180; x++) {
            for (int y = 120; y <= 200; y += 20) ink[y * W + x] = 0;
            float t = (x - left) / 180f;
            if (curve) ink[Math.round(200 - (across ? 14 : 4) - 20 * 4 * t * (1 - t)) * W + x] = 0;
        }
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(head(left, 0, across ? 1 : -1, 0, across ? 2 : 1, false, 2));
        for (int i = 0; i < 6; i++)
            notes.add(head(left + (across ? i : i / 2 * 2) * 28, across ? -7 + i : i % 2 == 0 ? -3 : 4,
                    across ? -1 : 1, 1, 0, true, 2));
        notes.add(head(left + 180, 0, 1, across ? 0 : 1, across ? 1 : 0, false, sign));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .499f, .1f, .766667f),
                new MeasureRegion(.5f, 1, .1f, .766667f)), notes, 1, List.of(new ScoreKeyChange(0, 0)), List.of());
    }

    @Test public void innerQuarterJoinsChordAfterOctaveTriplets() {
        verify(false);
    }

    @Test public void halfNoteContinuesAcrossBarOverTwoTriplets() {
        verify(true);
    }

    private void verify(boolean across) {
        var score = fixture(across, true, 2);
        var out = HeldVoiceTies.apply(score, ink, ink.clone(), W, H);
        assertTrue(out.notes().get(7).tiedFromPrevious());
        assertEquals(score.notes().subList(0, 7), out.notes().subList(0, 7));
        assertSame(out, HeldVoiceTies.apply(out, ink, ink.clone(), W, H));
    }

    @Test public void staffLinesAloneDoNotJoinRepeatedPitches() {
        for (boolean across : new boolean[]{true, false}) {
            var score = fixture(across, false, 2);
            assertSame(score, HeldVoiceTies.apply(score, ink, ink.clone(), W, H));
        }
    }

    @Test public void bothPlanesMustShowArc() {
        var score = fixture(true, true, 2);
        var curved = ink.clone();
        fixture(true, false, 2);
        assertSame(score, HeldVoiceTies.apply(score, ink, curved, W, H));
        assertSame(score, HeldVoiceTies.apply(score, curved, ink, W, H));
    }

    @Test public void changedAccidentalBlocksTie() {
        var score = fixture(false, true, 1);
        assertSame(score, HeldVoiceTies.apply(score, ink, ink.clone(), W, H));
    }

    private static final int SPLIT_W = 1000;

    @Test public void splitQuarterNeedsBothBowsAndAUniqueMatchingChordTone() {
        int h = 900;
        var bars = List.of(new MeasureRegion(0, .5f, 0, 400f / h),
                new MeasureRegion(.1f, .6f, 500f / h, 1));
        var lead = splitNote(0, 340, 160, 0, 0, -1);
        var toward = splitNote(1, 160, 660, 0, 1, -1);
        var notes = new java.util.ArrayList<>(List.of(lead,
                splitNote(0, 342, 120, 4, 1, 1).withTupletRatio(3, 2),
                splitNote(0, 390, 110, 5, 1, 1).withTupletRatio(3, 2),
                splitNote(0, 445, 100, 6, 1, 1).withTupletRatio(3, 2),
                toward, splitNote(1, 160, 690, -3, 1, -1)));
        var score = new ScorePageInterpretation(bars, notes, 1, List.of(), List.of());
        byte[] raw = new byte[SPLIT_W * h];
        Arrays.fill(raw, (byte) 232);
        splitCurve(raw, 356, 475, 160);
        byte[] one = raw.clone();
        splitCurve(raw, 106, 145, 669);
        assertSame(score, HeldVoiceTies.apply(score, raw, one, SPLIT_W, h));
        var fixed = HeldVoiceTies.apply(score, raw, raw.clone(), SPLIT_W, h);
        assertEquals(toward.withIncomingTie(2), fixed.notes().get(4));
        assertSame(lead, fixed.notes().get(0));
        assertSame(notes.get(5), fixed.notes().get(5));
        notes.set(4, toward.withWrittenAccidental(1));
        var conflict = new ScorePageInterpretation(bars, notes, 1, List.of(), List.of());
        assertSame(conflict, HeldVoiceTies.apply(conflict, raw, raw.clone(), SPLIT_W, h));
        notes.set(4, toward);
        notes.add(toward);
        var duplicate = new ScorePageInterpretation(bars, notes, 1, List.of(), List.of());
        assertSame(duplicate, HeldVoiceTies.apply(duplicate, raw, raw.clone(), SPLIT_W, h));
    }

    private static ScoreNoteEvent splitNote(int m, int x, int y, int step, int beams, int stem) {
        return new ScoreNoteEvent(m, (x - 100 * m) / 500f, step, 0, 2, y / 900f, false, 0, beams,
                2, beams == 0 ? 1 : 0, 1, 0, 0, 30, false, 0, false, 0, 0, 1).withStemDirection(stem);
    }

    private static void splitCurve(byte[] ink, int start, int end, int y) {
        for (int x = start; x <= end; x++) {
            float t = (x - start) / (float) (end - start);
            int row = Math.round(y + 6 * 4 * t * (1 - t));
            ink[row * SPLIT_W + x] = ink[(row + 1) * SPLIT_W + x] = 75;
        }
    }
}
