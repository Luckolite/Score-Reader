// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class MeasuredChordStrokesTest {
    private static final int W = 320;
    private final byte[] ink = new byte[W * W];

    private ScoreNoteEvent head(int x, int y, boolean tied, int sign) {
        return new ScoreNoteEvent(0, x / (float) W, (180 - y) / 10, 0, 1, y / (float) W,
                tied, 0, 1, sign, 0).withStemDirection(1);
    }

    private ScorePageInterpretation page(boolean tied, int accidental) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(head(100, 180, false, 2), head(100, 220, false, 2),
                        head(180, 180, tied, 2), head(180, 220, tied, 2),
                        head(191, 140, false, accidental)));
    }

    private void draw(int dots, int slope, boolean bridge) {
        Arrays.fill(ink, (byte) 255);
        for (int y = 105; y <= 220; y++) Arrays.fill(ink, W * y + 190, W * y + 193, (byte) 0);
        for (int i = 0; i < dots; i++) {
            int x = 162 + i * 12;
            for (int y = 247; y <= 253; y++)
                Arrays.fill(ink, W * y + x - 3, W * y + x + 4, (byte) 0);
        }
        for (int x = -12; x <= 12; x++)
            for (int y = -4; y <= 4; y++)
                for (int center : new int[] {132, 150})
                    ink[W * (center + y - Math.round(slope * .5f * x)) + 191 + x] = 0;
        if (bridge) for (int y = 128; y <= 137; y++)
            Arrays.fill(ink, W * y + 100, W * y + 191, (byte) 0);
    }

    private ScorePageInterpretation read(ScorePageInterpretation page) {
        return TwinTremoloChords.apply(page, null, null, ink, W, W, List.of());
    }

    @Test public void pairedStrokesAndFourDotsOwnBothTonesAndTheSpuriousSlashHead() {
        draw(4, 1, false);
        var before = page(true, ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
        var after = read(before);
        assertEquals(4, after.notes().size());
        assertEquals(before.notes().subList(0, 2), after.notes().subList(0, 2));
        for (var n : after.notes().subList(2, 4)) {
            assertEquals(0, n.beamCount());
            assertEquals(1, n.unbeamedDurationBeats(), 0);
            assertEquals(2, NoteOrnament.tremoloBeams(n.articulations()));
            assertTrue(n.tiedFromPrevious());
        }
        assertSame(after, read(after));
    }

    @Test public void incompleteOrContradictoryWitnessesLeaveTheChordAlone() {
        var original = page(true, ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
        draw(3, 1, false);
        assertSame(original, read(original));
        draw(4, 0, false);
        assertSame(original, read(original));
        draw(4, 1, true);
        assertSame(original, read(original));
        draw(4, 1, false);
        var untied = page(false, ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
        assertSame(untied, read(untied));
        var signed = page(true, 1);
        assertSame(signed, read(signed));
    }

    private ScorePageInterpretation marked(int first, int second, int extra, int height, int beats) {
        var notes = List.of(head(40, 180, false, 2), head(40, 220, false, 2),
                head(100, 180, false, 2), head(100, 220, false, 2),
                head(180, 180, true, 2).withArticulations(first),
                head(180, 220, true, 2).withArticulations(second),
                head(191, height, false, 2).withStemDirection(-1).withArticulations(extra));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, beats, 4)));
    }

    @Test public void sharedStaccatoOnTheStrokeKeepsBothRealMarksAndClosesTheBar() {
        draw(4, 1, false);
        int dot = NoteArticulation.STACCATO;
        var before = marked(dot, dot, dot, 140, 2);
        var after = read(before);
        assertEquals(6, after.notes().size());
        assertEquals(before.notes().subList(0, 4), after.notes().subList(0, 4));
        for (var n : after.notes().subList(4, 6)) {
            assertEquals(NoteOrnament.withTremolo(dot, 2), n.articulations());
            assertEquals(1, ScoreNoteTiming.beatInMeasure(n, after.notes(), 2), 0);
            assertEquals(1, ScoreNoteTiming.resolvedWrittenDurationBeats(n, after.notes(), 2), 0);
        }
        assertSame(after, read(after));
    }

    @Test public void separateAccentOrStaccatoAndIncompletePhrasesRemainProtected() {
        draw(4, 1, false);
        int dot = NoteArticulation.STACCATO;
        for (var original : List.of(marked(0, dot, dot, 140, 2), marked(dot, 0, dot, 140, 2),
                marked(dot, dot, dot | NoteArticulation.ACCENT, 140, 2),
                marked(dot, dot, NoteArticulation.TENUTO, 140, 2), marked(dot, dot, dot, 155, 2),
                marked(dot, dot, dot, 140, 3), marked(dot, dot, dot, 140, 1)))
            assertSame(original, read(original));
    }
    @Test public void openingEighthMustBeVisibleBeforeAStaccatoStrokeCanCompleteTheBar() {
        draw(4, 1, false);
        int dot = NoteArticulation.STACCATO;
        var original = marked(dot, dot, dot, 140, 2);
        var two = new ScorePageInterpretation(original.measures(), original.notes().subList(2, 7))
                .withMeterChanges(original.meterChanges());
        assertSame(two, read(two));
        for (int y = 127; y <= 137; y++) Arrays.fill(ink, y * W + 38, y * W + 55, (byte) 0);
        assertSame(two, read(two));
        for (int y = 138; y <= 156; y++) {
            int x = 50 - Math.round(.66f * (y - 140));
            Arrays.fill(ink, y * W + x - 3, y * W + x + 4, (byte) 0);
        }
        var after = read(two);
        assertEquals(4, after.notes().size());
        assertEquals(1, after.rests().size());
        assertEquals(.5, after.rests().get(0).durationBeats(), 0);
        assertEquals(.5, after.notes().get(0).leadingRestBeats(), 0);
        assertEquals(.5, after.notes().get(1).leadingRestBeats(), 0);
        assertEquals(2, NoteOrnament.tremoloBeams(after.notes().get(2).articulations()));
        assertSame(after, read(after));
    }
}
