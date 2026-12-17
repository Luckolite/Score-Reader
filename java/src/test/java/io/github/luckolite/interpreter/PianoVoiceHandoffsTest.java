// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PianoVoiceHandoffsTest {
    private static final int W = 600, H = 400;

    private static ScoreNoteEvent note(int x, int y, int staff, int step, int beams, int stem) {
        return new ScoreNoteEvent(0, x / (float) W, step, staff, 2, y / (float) H, false, 0, beams,
                2, beams > 0 ? 0 : 1, 1, 0, 0, staff == 1 ? 18 : 30, false, 0, false, 0, 0, 1)
                .withStemDirection(stem);
    }

    private static void box(byte[] ink, int x, int y, int w, int h) {
        for (int i = y; i < y + h; i++) Arrays.fill(ink, i * W + x, i * W + x + w, (byte) 35);
    }

    private static ScorePageInterpretation page(List<ScoreNoteEvent> notes, ScoreRestEvent... rests) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes, 1,
                List.of(), List.of()).withRests(List.of(rests));
    }

    @Test public void sustainedOpeningUnderFourSixteenthsRequiresAnOppositeShaft() {
        var notes = new ArrayList<ScoreNoteEvent>();
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 245);
        for (int i = 0; i < 4; i++) {
            int x = 25 + i * 40;
            notes.add(note(x, 310, 1, i, i == 3 ? 1 : 2, i == 0 ? -1 : 1));
            box(ink, x + 9, 230, 2, 81);
        }
        box(ink, 16, 310, 2, 52);
        box(ink, 34, 230, 121, 10);
        box(ink, 34, 245, 121, 10);
        notes.add(note(185, 240, 1, 7, 0, -1).withFollowingRest(.25f));
        for (int i = 0; i < 3; i++)
            notes.add(note(225 + 40 * i, 135, 0, 2, 2, 1).withLeadingRest(i == 0 ? .25f : 0));
        for (int step : new int[]{1, 8}) notes.add(note(345, 125, 0, step, 0, 1).withBeamDotsAndStem(0, 1, 1));
        for (int step : new int[]{1, 8}) notes.add(note(520, 125, 0, step, 1, 1));
        for (int i = 0; i < 7; i++) notes.add(note(375 + i * 32, 290, 1, 2, 2, -1));
        var score = page(notes, new ScoreRestEvent(0, 185f / W, .25f, .1f, 0, 2),
                new ScoreRestEvent(0, 345f / W, .7f, .1f, 1, 2));
        var fixed = PianoVoiceHandoffs.apply(score, ink, ink.clone(), W, H);
        assertEquals(20, fixed.notes().size());
        assertEquals(1, fixed.notes().get(0).stemDirection());
        assertEquals(-1, fixed.notes().get(1).stemDirection());
        assertEquals(1, fixed.notes().get(1).unbeamedDurationBeats(), 0);
        assertEquals(1.25, fixed.notes().get(6).leadingRestBeats(), 0);
        assertEquals(2, fixed.notes().get(4).beamCount());
        assertEquals(2, fixed.rests().size());
        assertSame(fixed, PianoVoiceHandoffs.apply(fixed, ink, ink.clone(), W, H));
        for (int[] rect : List.of(new int[]{15, 315, 4, 30}, new int[]{35, 245, 119, 10})) {
            var erased = ink.clone();
            for (int i = rect[1]; i < rect[1] + rect[3]; i++)
                Arrays.fill(erased, W * i + rect[0], W * i + rect[0] + rect[2], (byte) 245);
            assertSame(score, PianoVoiceHandoffs.apply(score, ink, erased, W, H));
        }
    }

    @Test public void quarterRestAndBeamCornerMustBePrintedOnBothPlanes() {
        for (float rest : new float[] {.5f, .75f, .875f}) verifyRest(rest);
    }

    private static void verifyRest(float restBeats) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 250);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int step : new int[]{4, 6, 11})
            notes.add(note(45, 120 - (step - 4) * 10, 0, step, 1, -1).withClef(18));
        notes.add(note(180, 90, 0, 5, 0, 1));
        notes.add(note(220, 120, 0, 2, 2, -1));
        for (int i = 0; i < 3; i++) {
            int x = 78 + 34 * i;
            notes.add(note(x, 330, 1, 2, 2, 1).withLeadingRest(i == 0 ? .25f : 0));
            box(ink, x + 9, 250, 2, 81);
        }
        box(ink, 87, 250, 70, 10);
        box(ink, 87, 265, 70, 10);
        notes.add(note(153, 255, 1, 8, 1, 0));
        notes.add(note(185, 300, 1, 2, 1, 1).withFollowingRest(restBeats));
        for (int step : new int[]{0, 2, 4}) notes.add(note(320, 300 - 10 * step, 1, step, 0, -1));
        notes.add(note(490, 300, 1, 2, 0, 1));
        for (int y = 240; y < 318; y++)
            box(ink, 293 + (int) Math.round(4 * Math.sin(y * .4)), y, 6, 1);
        for (int[] point : List.of(new int[]{105, 108}, new int[]{245, 268})) {
            int x = point[0], y = point[1];
            box(ink, x - 5, y - 3, 11, 7);
            box(ink, x + 12, y - 3, 3, 10);
            box(ink, x + 1, y + 3, 12, 3);
        }
        box(ink, 494, 260, 3, 6);
        box(ink, 489, 272, 12, 6);
        box(ink, 494, 286, 3, 6);
        box(ink, 486, 297, 20, 4);
        box(ink, 488, 301, 5, 4);
        box(ink, 501, 301, 5, 4);
        var input = page(notes, new ScoreRestEvent(0, .06f, .7f, .1f, 1, 2),
                new ScoreRestEvent(0, .42f, .7f, .1f, 1, 2, restBeats));
        var fixed = PianoVoiceHandoffs.apply(input, ink, ink.clone(), W, H);
        assertEquals(notes.size() - 2, fixed.notes().size());
        assertEquals(4, fixed.rests().size());
        assertEquals(.5, fixed.rests().get(1).durationBeats(), 0);
        assertEquals(.5, fixed.notes().get(0).followingRestBeats(), 0);
        assertEquals(1, fixed.notes().get(fixed.notes().size() - 1).followingRestBeats(), 0);
        for (int[] p : List.of(new int[]{105,108}, new int[]{245,268}, new int[]{494,275},
                new int[]{295,280}, new int[]{122,255})) {
            byte[] partial = ink.clone();
            for (int y = p[1] - 8; y <= p[1] + 8; y++)
                Arrays.fill(partial, y * W + p[0] - 12, y * W + p[0] + 13, (byte) 255);
            assertSame(input, PianoVoiceHandoffs.apply(input, ink, partial, W, H));
        }
    }
}
