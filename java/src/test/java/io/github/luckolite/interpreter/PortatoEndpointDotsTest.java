// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

public class PortatoEndpointDotsTest {
    private static final int W = 200;

    private static ScoreNoteEvent note(int x) {
        return new ScoreNoteEvent(0, x / (float) W, 6, 0, 1, .5f,
                false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0f)
                .withBeamAndStem(1, -1, 0);
    }

    private static boolean recognized(boolean below, int offset, boolean rawStroke, boolean normalizedStroke) {
        var start = new ScoreSlurPages.Anchor(0, 0);
        var end = new ScoreSlurPages.Anchor(0, 1);
        float y = below ? .6f : .4f;
        var span = new ScoreSlurPages.Span("slur", start, end,
                below ? ScoreSlurSpan.Placement.BELOW : ScoreSlurSpan.Placement.ABOVE,
                ScoreSlurSpan.LineType.SOLID, List.of(new ScoreSlurSpan.ArcEvidence(0, .3f, y, .7f, y)));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .09f, .91f)),
                List.of(note(60), note(140))).withSlurSource(new ScoreSlurSource(
                        List.of(span), List.of(Optional.of(start), Optional.of(end))));
        var result = PortatoEndpointDots.retain(score, ink(below, offset, rawStroke),
                ink(below, offset, normalizedStroke), W, W, 0);
        assertEquals(0, result.notes().get(1).articulations());
        return (result.notes().get(0).articulations() & NoteArticulation.STACCATO) != 0;
    }

    private static byte[] ink(boolean below, int offset, boolean stroke) {
        byte[] image = new byte[W * W];
        Arrays.fill(image, (byte) 255);
        int cx = 60 + offset, cy = below ? 120 : 80;
        for (int dy = -5; dy <= 5; dy++)
            for (int dx = -5; dx <= 5; dx++)
                if (dx * dx + dy * dy <= 20) image[(cy + dy) * W + cx + dx] = 0;
        if (stroke) for (int i = 0; i < 20; i++)
            image[(cy + (below ? i : -i) / 2) * W + cx + i] = 0;
        return image;
    }

    @Test public void displacedTipRequiresSeparateInkInBothRasters() {
        for (boolean below : new boolean[]{false, true}) {
            assertFalse(recognized(below, 11, true, true));
            assertFalse(recognized(below, 11, true, false));
            assertFalse(recognized(below, 11, false, true));
            assertTrue(recognized(below, 11, false, false));
            assertTrue(recognized(below, -10, false, false));
        }
    }

    @Test public void centeredDotMayTouchSlur() {
        assertTrue(recognized(false, 0, true, true));
        assertTrue(recognized(true, 0, true, true));
    }
}
