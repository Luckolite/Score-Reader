// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PrintedRhythmFiguresTest {
    private static final int WIDTH = 480;
    private static final int HEIGHT = 200;
    private static final MeasureRegion BAR = new MeasureRegion(0, 1, .09f, .91f);
    private final byte[] ink = new byte[WIDTH * HEIGHT];

    public PrintedRhythmFiguresTest() {
        Arrays.fill(ink, (byte) 255);
    }

    private static ScoreNoteEvent note(int x, int beams) {
        return new ScoreNoteEvent(0, (float) x / WIDTH, 4, 0, 1, .5f, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0);
    }

    private void fill(int l, int r, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(ink, y * WIDTH + l, y * WIDTH + r + 1, (byte) 0);
    }

    private static ScorePageInterpretation page(ScoreNoteEvent... notes) {
        return new ScorePageInterpretation(List.of(BAR), List.of(notes), 0, List.of(),
                List.of(), List.of(), List.of());
    }

    @Test
    public void threeSlashesNeedThreeIndependentDiagonalStrokes() {
        var score = page(note(60, 0), note(80, 1), note(220, 0));
        for (int x : new int[]{60, 220, 380}) {
            assertSame(score, PrintedRhythmFigures.apply(score, ink, WIDTH, HEIGHT));
            for (int y = -17; y <= 17; y++) fill(x - y - 4, x - y + 4, 100 + y, 100 + y);
        }
        var result = PrintedRhythmFigures.apply(score, ink, WIDTH, HEIGHT);
        for (var n : result.notes()) {
            assertEquals(ScoreNoteEvent.Kind.UNPITCHED, n.kind());
            assertEquals(1, n.unbeamedDurationBeats(), 0);
            assertEquals(0, n.beamCount());
        }
        assertSame(result, PrintedRhythmFigures.apply(result, ink, WIDTH, HEIGHT));
    }

    @Test
    public void interveningSmallFlagMustHaveItsOwnShaft() {
        var score = page(note(40, 1), note(84, 1), note(136, 1), note(210, 1),
                note(284, 1), note(358, 1), note(432, 1));
        fill(26, 54, 92, 108);
        fill(122, 150, 92, 108);
        fill(77, 91, 95, 105);
        assertSame(score, PrintedRhythmFigures.apply(score, ink, WIDTH, HEIGHT));
        fill(90, 93, 52, 100);
        fill(94, 102, 66, 74);
        var result = PrintedRhythmFigures.apply(score, ink, WIDTH, HEIGHT);
        assertEquals(NoteOrnament.GRACE, result.notes().get(1).articulations());
        assertEquals(7, result.notes().size());
        fill(70, 98, 92, 108);
        assertSame(score, PrintedRhythmFigures.apply(score, ink, WIDTH, HEIGHT));
    }

    @Test
    public void blankColumnBelowTheStaffCannotInterruptASustainedLedgerNote() {
        var high = new ScoreNoteEvent(0, .5f, 12, 0, 1, .10f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2);
        var notes = List.of(note(80, 1).withFollowingRest(.5f), high, note(390, 1));
        var rests = List.of(new ScoreRestEvent(0, .48f, .87f, .15f, 0, 1, .5));
        var result = PrintedRestColumns.apply(notes, rests, List.of(BAR), ink, WIDTH, HEIGHT);
        assertTrue(result.rests().isEmpty());
        assertEquals(0, result.notes().get(0).followingRestBeats(), 0);
        fill(224, 230, 162, 180);
        assertSame(rests, PrintedRestColumns.reconcile(rests, notes, List.of(BAR), ink, WIDTH, HEIGHT));
    }

    @Test
    public void faintFlagBetweenAnEighthAndLongRestsRequiresASlantingTail() {
        var notes = List.of(note(40, 1));
        var rests = List.of(new ScoreRestEvent(0, .41f, .5f, .2f, 0, 1, 1),
                new ScoreRestEvent(0, .66f, .5f, .1f, 0, 1, 2));
        fill(110, 120, 86, 93);
        assertSame(rests, PrintedRestColumns.apply(notes, rests, List.of(BAR), ink, WIDTH, HEIGHT).rests());
        for (int y = 102; y <= 116; y++) {
            int center = 127 - Math.round((y - 100) * .43f);
            Arrays.fill(ink, y * WIDTH + center - 1, y * WIDTH + center + 2, (byte) 218);
        }
        var result = PrintedRestColumns.apply(notes, rests, List.of(BAR), ink, WIDTH, HEIGHT);
        assertEquals(3, result.rests().size());
        assertEquals(.5, result.rests().get(0).durationBeats(), 0);
        assertEquals(.5, result.notes().get(0).followingRestBeats(), 0);
    }

    @Test
    public void twoPrintedVoicesShareOneTerminalRestColumn() {
        var notes = List.of(note(80, 1), note(180, 1), note(280, 1));
        for (int y : new int[]{73, 133}) {
            assertTrue(PrintedRestColumns.reconcile(List.of(), notes, List.of(BAR), ink, WIDTH, HEIGHT).isEmpty());
            fill(371, 380, y - 14, y - 7);
            for (int k = -10; k <= 15; k++) {
                int center = 383 - Math.round(k * .35f);
                fill(center - 2, center + 2, y + k, y + k);
            }
        }
        var result = PrintedRestColumns.reconcile(List.of(), notes, List.of(BAR), ink, WIDTH, HEIGHT);
        assertEquals(1, result.size());
        assertEquals(.5, result.get(0).durationBeats(), 0);
        assertSame(result, PrintedRestColumns.reconcile(result, notes, List.of(BAR), ink, WIDTH, HEIGHT));
    }
}
