// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class InsetHalfStemTest extends IndependentTieVoiceTest {
    private Object half(int x, int step, int stem) throws Exception {
        int y = 114 - step * 12;
        var head = make("Component", 410, x - 13, x + 14, y - 12, y + 12, (float) x, (float) y);
        var event = new ScoreNoteEvent(0, x / (float) W, step, 0, 2, y / (float) H,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withStemDirection(stem);
        return make("DetectedNote", event, head, 24f);
    }

    private boolean joined(int side, int columns, int length, boolean opposing) throws Exception {
        Arrays.fill(gray, (byte) 255);
        var pair = List.of(half(210, 1, opposing ? side : 0), half(238, 2, -side));
        for (int i = 0; i < length; i++)
            for (int j = 0; j < columns; j++)
                gray[(96 + side * i) * W + 222 + j] = 0;
        var method = DisplacedChordAlignment.class.getDeclaredMethod(
                "alignDisplacedSeconds", List.class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        var rows = (List<?>) method.invoke(null, pair, gray, W, H);
        var event = rows.get(0).getClass().getDeclaredMethod("event");
        event.setAccessible(true);
        var a = (ScoreNoteEvent) event.invoke(rows.get(0));
        var b = (ScoreNoteEvent) event.invoke(rows.get(1));
        return a.positionInMeasure() == b.positionInMeasure();
    }

    @Test public void broadCentralShaftOnEitherSideOfTheHeads() throws Exception {
        for (int side : new int[] {-1, 1}) assertTrue(joined(side, 2, 72, false));
    }

    @Test public void singlePixelShortOrOpposingStemsStayIndependent() throws Exception {
        assertFalse(joined(1, 1, 72, false));
        assertFalse(joined(1, 2, 45, false));
        assertFalse(joined(-1, 2, 72, true));
    }
}
