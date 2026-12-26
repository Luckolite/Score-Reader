// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class CompactOpeningSharpTest {
    private static final int W = 160, X = 20;

    private byte[] glyph(int g, boolean clipped, boolean closed) {
        var ink = new byte[W * W];
        Arrays.fill(ink, (byte) 247);
        int half = Math.round(.22f * g);
        for (int i = -Math.round(1.4f * g); i <= 1.4f * g; i++) {
            int center = (X + i) * W + X;
            if (!clipped || i < .6f * g) ink[center - half] = (byte) 168;
            if (!clipped || i > -.6f * g) ink[center + half] = (byte) 168;
            for (int j = -half - 1; j <= half + 1; j++)
                if (Math.abs(Math.abs(i + .38 * j) - .5 * g) < .2 * g
                        || closed && Math.abs(i) < .5 * g)
                    ink[center + j] = 35;
        }
        return ink;
    }

    private int read(boolean tagged, boolean source, int firstBar, int repeat) {
        byte[] gray = glyph(8, false, false);
        byte[] raw = source ? gray.clone() : glyph(8, true, false);
        byte[] labels = new byte[gray.length];
        if (tagged) for (int i = 0; i < gray.length; i++)
            if ((gray[i] & 255) < 180) labels[i] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        var a = new ScoreNoteEvent(firstBar, 31f / W, 1, 0, 2, X / (float) W,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1);
        var b = new ScoreNoteEvent(firstBar, .7f, repeat, 0, 2, .125f,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(1);
        var bar = new MeasureRegion(0, 1, 0, 1);
        var page = new ScorePageInterpretation(java.util.List.of(bar, bar), java.util.List.of(a, b), 1,
                java.util.List.of(), java.util.List.of());
        return PianoSharpCarry.apply(page, labels, raw, gray, W, W, mark -> {})
                .notes().get(0).writtenAccidental();
    }

    @Test public void isolatedSharpRequiresBothImagesAndAUniquePrintedOwner() {
        assertEquals(ScoreNoteEvent.ACCIDENTAL_SHARP, read(true, true, 1, 2));
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, read(false, true, 1, 2));
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, read(true, false, 1, 2));
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, read(true, true, 0, 2));
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, read(true, true, 1, 1));
    }
}
