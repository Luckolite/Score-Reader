// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

/** Local accidentals must use their complete printed shape, including mixed semantic pieces. */
public class CompleteLocalSharpTest {
    @Test public void offsetNaturalCloseToTheHeadKeepsBothExposedEnds() {
        int width = 420, height = 260;
        var drawing = new SharpPitchAlignmentTest.Page(116, 116);
        for (int y = 92; y <= 140; y++) {
            for (int x = 248; x <= 267; x++) {
                int p = y * width + x;
                boolean rule = (y - 100) % 16 == 0;
                drawing.gray[p] = rule ? 0 : (byte)255;
                drawing.labels[p] = rule ? (byte)4 : 0;
            }
        }
        for (int y = -21; y <= 21; y++) {
            for (int x = -1; x <= 10; x++) {
                boolean stem = x <= 1 && y <= 10 || x >= 8 && y >= -10;
                int row = y + Math.round((x - 4.5f) * .3f);
                if (stem || Math.abs(Math.abs(row) - 8) <= 2) drawing.pixel(257 + x, 116 + y, 3);
            }
        }
        // Faint shading beside the offset stems should not complete a sharp.
        // Full dark extensions on the source invalidate the natural proof.
        for (int tone : new int[]{178, 120}) {
            byte[] raw = drawing.gray.clone();
            for (int y = 95; y <= 137; y++) {
                for (int x = 256; x <= 267; x++) {
                    int at = y * width + x;
                    if ((x <= 258 || x >= 265) && drawing.labels[at] == 0) raw[at] = (byte)tone;
                }
            }
            var notes = OmrScoreInterpreter.analyze(drawing.labels, drawing.gray, width, height,
                    java.util.List.of(new MeasureRegion(0, 1, .1f, .9f)), raw).notes();
            assertEquals(1, notes.size());
            assertEquals(tone == 178 ? ScoreNoteEvent.ACCIDENTAL_NATURAL : ScoreNoteEvent.ACCIDENTAL_SHARP,
                    notes.get(0).writtenAccidental());
        }
    }

    private SharpPitchAlignmentTest.Page fragment(boolean mixed) {
        var p = new SharpPitchAlignmentTest.Page(124, 124);
        for (int y = 102; y <= 146; y++)
            for (int x = 248; x <= 263; x++)
                if (p.labels[y * 420 + x] == 3) p.labels[y * 420 + x] = 0;
        for (int y = 104; y <= 131; y++) for (int x = 251; x <= 253; x++) p.labels[y * 420 + x] = 3;
        for (int y = 119; y <= 129; y++) for (int x = 260; x <= 262; x++) p.labels[y * 420 + x] = 3;
        for (int cy : new int[] {119, 128})
            for (int y = cy; y <= cy + 2; y++)
                for (int x = 251; x <= 262; x++) p.labels[y * 420 + x] = 3;
        if (mixed)
            for (int y = 102; y <= 146; y++)
                for (int x = 248; x <= 263; x++)
                    if (p.gray[y * 420 + x] == 0 && p.labels[y * 420 + x] == 0)
                        p.labels[y * 420 + x] = 5;
        return p;
    }

    @Test
    public void fullPrintedSharpOverridesFlatShapedSemanticFragment() {
        var p = fragment(false);
        assertEquals(1, p.accidental(p.gray));
    }

    @Test
    public void mixedSemanticFragmentsStillDescribeOneSharp() {
        var p = fragment(true);
        assertEquals(1, p.accidental(p.gray));
    }

    @Test
    public void semanticFlatWithoutPrintedSharpRemainsFlat() {
        var p = fragment(false);
        for (int y = 102; y <= 146; y++)
            for (int x = 248; x <= 263; x++)
                p.gray[y * 420 + x] = p.labels[y * 420 + x] == 3 ? (byte) 0 : (byte) 255;
        assertEquals(-1, p.accidental(p.gray));
    }

    @Test
    public void missingRawInkCannotOverrideSemanticFlat() {
        var p = fragment(false);
        assertEquals(-1, p.accidental(null));
    }

    @Test
    public void sourcePixelsRemainUnchanged() {
        var p = fragment(true);
        var l = p.labels.clone();
        var g = p.gray.clone();
        p.accidental(p.gray);
        assertArrayEquals(l, p.labels);
        assertArrayEquals(g, p.gray);
    }
}
