// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedChordHeadsTest {
    private static final int WIDTH = 960, HEIGHT = 400;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(250, 330, 20, 1, 2));

    private static ScorePageInterpretation page() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int col = 0; col < 4; col++) for (int step : new int[]{1, 3, 5}) {
            if (col == 2 && step == 1) continue;
            notes.add(new ScoreNoteEvent(0, .125f + .25f * col, step, 0, 2,
                    (160 - 10 * step) / (float) HEIGHT, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)), notes);
    }

    private static void oval(byte[] gray, int x, int y) {
        for (int dy = -10; dy <= 10; dy++) for (int dx = -13; dx <= 13; dx++)
            if (dx * dx * 100 + dy * dy * 169 <= 16900) gray[(y + dy) * WIDTH + x + dx] = 0;
    }

    @Test public void onlyInkOnBothChordsCanEstablishTheMissingMember() {
        var score = page();
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        oval(ink, 840, 150);
        assertSame(score, PairedChordHeads.apply(score, ink, WIDTH, HEIGHT, STAFFS));
        oval(ink, 600, 150);
        var fixed = PairedChordHeads.apply(score, ink, WIDTH, HEIGHT, STAFFS);
        assertEquals(12, fixed.notes().size());
        assertEquals(12, fixed.clockContextSource().noteCount());
        assertEquals(1, fixed.notes().get(7).staffStep());
        assertSame(fixed, PairedChordHeads.apply(fixed, ink, WIDTH, HEIGHT, STAFFS));
    }

    @Test public void printedStemAndLedgerStrokeCannotSupplyAHead() {
        var score = page();
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        oval(ink, 840, 150);
        for (int y = 100; y <= 165; y++) for (int x = 597; x <= 600; x++) ink[y * WIDTH + x] = 0;
        for (int y = 148; y <= 151; y++) for (int x = 575; x <= 625; x++) ink[y * WIDTH + x] = 0;
        assertSame(score, PairedChordHeads.apply(score, ink, WIDTH, HEIGHT, STAFFS));
    }

    @Test public void requiresReferenceInkAndValidImageSize() {
        var score = page();
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        oval(ink, 600, 150);
        assertSame(score, PairedChordHeads.apply(score, ink, WIDTH, HEIGHT, STAFFS));
        assertSame(score, PairedChordHeads.apply(score, ink, WIDTH - 1, HEIGHT, STAFFS));
    }

    @Test public void threeRepeatedQuarterChordsCanConfirmAnOuterLedgerHead() {
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int col = 0; col < 3; col++) {
            for (int step : new int[]{4, 8, 13}) {
                if (col == 2 && step == 13) continue;
                notes.add(new ScoreNoteEvent(0, .25f * (col + 1), step, 0, 2,
                        (160 - 10 * step) / (float) HEIGHT, false, 0, 0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1));
            }
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .04f, .9f)), notes);
        oval(ink, 480, 30);
        assertSame(score, PairedChordHeads.apply(score, ink, WIDTH, HEIGHT, STAFFS));
        oval(ink, 720, 30);
        var fixed = PairedChordHeads.apply(score, ink, WIDTH, HEIGHT, STAFFS);
        assertEquals(9, fixed.notes().size());
        assertEquals(13, fixed.notes().get(7).staffStep());
        assertEquals(1f, fixed.notes().get(7).unbeamedDurationBeats(), 0f);
    }

    @Test public void touchingSecondsRequireInkOnTheOppositeSideOfTheStem() {
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int col = 0; col < 3; col++) {
            for (int step : new int[]{1, 2, 5}) {
                if (col == 1 && step == 2) continue;
                notes.add(new ScoreNoteEvent(0, .25f * (col + 1), step, 0, 2,
                        (160 - 10 * step) / (float) HEIGHT, false, 0, 1,
                        step == 2 ? ScoreNoteEvent.ACCIDENTAL_NATURAL : ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                        0).withStemDirection(step == 2 ? 0 : 1));
            }
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .04f, .9f)), notes);
        oval(ink, 263, 140);
        oval(ink, 480, 150);
        assertSame(score, PairedChordHeads.apply(score, ink, WIDTH, HEIGHT, STAFFS));
        oval(ink, 503, 140);
        var fixed = PairedChordHeads.apply(score, ink, WIDTH, HEIGHT, STAFFS);
        assertEquals(9, fixed.notes().size());
        assertEquals(2, fixed.notes().get(4).staffStep());
        assertEquals(ScoreNoteEvent.ACCIDENTAL_NATURAL, fixed.notes().get(4).writtenAccidental());
    }
}
