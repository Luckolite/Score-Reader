// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Procedural double beam with ratio figures from the licensed Bravura fixture. */
public class PrintedTupletRatioTest {
    private static final int W = 320, H = 240;
    private final byte[] gray = new byte[W * H];

    private void rect(int x, int y, int w, int h) {
        for (int i = y; i < y + h; i++) Arrays.fill(gray, i * W + x, i * W + x + w, (byte) 0);
    }

    private void digit(int value, int cx) throws Exception {
        // The fixture helper indexes from U+E080. Tuplet digits start at U+E880.
        var r = CurledTupletThreeTest.glyph(0x800 + value, 20, .25f, 0, 1);
        for (int j = 0; j < r.height(); j++)
            System.arraycopy(r.gray(), (j + r.top()) * 100 + r.left(), gray,
                    (j + 86 - r.height()/2) * W + cx - r.width()/2, r.width());
    }

    private List<ScoreNoteEvent> read(int count, int normal, boolean complete) throws Exception {
        return read(count, normal, complete, false);
    }

    private List<ScoreNoteEvent> read(int count, int normal, boolean complete, boolean anotherBar)
            throws Exception {
        Arrays.fill(gray, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        int first = W/2 - 14 * (count - 1);
        for (int i = 0; i < count; i++) {
            int x = first + 28 * i;
            rect(x, 104, 3, 64);
            rect(x - 16, 162, 18, 12);
            notes.add(new ScoreNoteEvent(0, (x - 8f)/W, 4, 0, 1, 168f/H, false, 0, 2,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withBeamAndStem(2, 1));
        }
        rect(first, 104, 28 * (count - 1) + 2, 7);
        rect(first, 116, 28 * (count - 1) + 2, 7);
        digit(count, W/2 - 14);
        digit(normal, W/2 + 14);
        rect(W/2 - 2, 88, 4, 4);
        if (complete) rect(W/2 - 2, 80, 4, 4);
        var bar = new MeasureRegion(0, 1, 104f/H, 232f/H);
        if (!anotherBar)
            return TripletRhythmDetector.withRests(notes, List.of(), List.of(bar), gray, W, H).notes();
        var rest = new ScoreRestEvent(1, .5f, .2f, .08f, 0, 1, 1);
        var result = TripletRhythmDetector.withRests(notes, List.of(rest),
                List.of(bar, new MeasureRegion(.05f, .95f, .1f, .3f)), gray, W, H);
        assertEquals(List.of(rest), result.rests());
        return result.notes();
    }

    @Test public void unrelatedRestDoesNotChangeThePrintedRatio() throws Exception {
        assertEquals(read(3, 4, true), read(3, 4, true, true));
    }

    @Test public void bothFiguresSetTheWrittenAndSoundingRatio() throws Exception {
        for (int[] ratio : new int[][] {{3,4}, {4,3}, {6,5}, {6,4}}) {
            int actual = ratio[0], normal = ratio[1];
            var notes = read(actual, normal, true);
            assertEquals(actual, notes.size());
            for (var n : notes) {
                assertEquals(actual + ":" + normal, actual, n.tupletDivisor());
                assertEquals(actual + ":" + normal, normal, n.tupletNormalNotes());
                assertEquals(normal / (4.0 * actual), ScoreNoteTiming.writtenDurationBeats(n), 1e-8);
            }
        }
    }

    @Test public void oneDotCannotAuthorizeEitherFigure() throws Exception {
        for (var n : read(6, 4, false)) assertEquals(1, n.tupletDivisor());
    }
}
