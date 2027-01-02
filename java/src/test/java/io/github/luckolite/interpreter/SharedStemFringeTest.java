// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharedStemFringeTest extends IndependentTieVoiceTest {
    private Object half(int x, int step) throws Exception {
        int y = 80 - step * 7;
        var head = make("Component", 150, x - 7, x + 7, y - 7, y + 7, (float) x, (float) y);
        var event = new ScoreNoteEvent(0, x / (float) W, step, 0, 2, y / (float) H,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2);
        return make("DetectedNote", event, head, 14f);
    }

    private boolean joined(int edge, int core, int direction, int length) throws Exception {
        var pair = List.of(half(220, 1), half(235, 2));
        int x = direction < 0 ? 227 : 228;
        for (int i = 0; i < length; i++) {
            int p = (70 + direction * i) * W + x;
            gray[p] = (byte) edge;
            gray[p + direction] = (byte) core;
        }
        var method = DisplacedChordAlignment.class.getDeclaredMethod(
                "alignDisplacedSeconds", List.class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        var rows = (List<?>) method.invoke(null, pair, gray, W, H);
        var event = rows.get(0).getClass().getDeclaredMethod("event");
        event.setAccessible(true);
        var a = (ScoreNoteEvent) event.invoke(rows.get(0));
        var b = (ScoreNoteEvent) event.invoke(rows.get(1));
        assertEquals(2, b.unbeamedDurationBeats(), 0);
        return a.positionInMeasure() == b.positionInMeasure();
    }

    @Test public void darkShaftJustInsideBothTouchingHalves() throws Exception {
        assertTrue(joined(172, 60, -1, 42));
        assertTrue(new SharedStemFringeTest().joined(177, 121, 1, 42));
        assertTrue(new SharedStemFringeTest().joined(174, 48, 1, 42));
    }

    @Test public void hazeWhiteSeamAndShortMarksAreInsufficient() throws Exception {
        assertFalse(joined(172, 179, -1, 42));
        assertFalse(new SharedStemFringeTest().joined(178, 156, 1, 42));
        assertFalse(new SharedStemFringeTest().joined(255, 30, -1, 42));
        assertFalse(new SharedStemFringeTest().joined(172, 60, 1, 24));
    }
}
