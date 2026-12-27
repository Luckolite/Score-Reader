// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompactStaffCrossingTest {
    private static final int W = 128, H = 120;
    private static byte[] paper() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        return ink;
    }

    @Test public void aFaintStrokeThroughARuleNeedsBothAxes() {
        var head = new NoteArticulationDetector.Anchor(64, 57, 7, 0, null, 36, 64, 0, 1);
        int p = W * 50 + 64;
        var glyph = new NoteArticulationDetector.Glyph(64, 50, 65, 51, 3,
                new int[]{p, p + 1, p + W});
        byte[] ink = paper();
        Arrays.fill(ink, 50 * W, 51 * W, (byte) 188);
        for (int i : glyph.pixels()) ink[i] = (byte) 126;
        assertFalse(NoteArticulationDetector.compactRuleCrossing(head, glyph, ink, W, H));
        for (int j = 1; j <= 3; j++) ink[p - W * j + j / 2] = (byte) 167;
        assertTrue(NoteArticulationDetector.compactRuleCrossing(head, glyph, ink, W, H));
        ink[p] = 22;
        assertFalse(NoteArticulationDetector.compactRuleCrossing(head, glyph, ink, W, H));
        ink[p] = (byte) 126;
        ink[p - 3] = (byte) 249;
        assertFalse(NoteArticulationDetector.compactRuleCrossing(head, glyph, ink, W, H));
    }

    @Test public void crossingVetoAlsoAppliesWhenOnlyTheOriginalRasterIsAvailable() {
        var head = new NoteArticulationDetector.Anchor(64, 57, 7, 0, null, 36, 64, 0, 1);
        byte[] labels = new byte[W * H], ink = paper();
        int p = W * 50 + 64;
        Arrays.fill(ink, 50 * W, 51 * W, (byte) 188);
        ink[p] = ink[p + 1] = ink[p + W] = (byte) 126;
        for (int j = 1; j <= 3; j++) ink[p - W * j + j / 2] = (byte) 167;
        assertEquals(0, NoteArticulationDetector.detect(labels, ink, W, H, List.of(head))[0]);
        assertEquals(0, NoteArticulationDetector.detect(labels, ink, W, H, List.of(head), ink.clone())[0]);
        for (int j = 1; j <= 3; j++) ink[p - W * j + j / 2] = (byte) 255;
        assertEquals(NoteArticulation.STACCATO,
                NoteArticulationDetector.detect(labels, ink, W, H, List.of(head))[0]);
    }

    @Test public void aStemBeyondATrimmedWedgeMustStayConnected() {
        byte[] ink = paper();
        var tip = new NoteArticulationDetector.Glyph(61, 44, 63, 50, 0, new int[0]);
        for (int j = 52; j <= 56; j++) ink[j * W + 62] = (byte) 159;
        assertTrue(NoteArticulationDetector.thinContinuation(ink, W, H, tip, 52, 1, 7));
        ink[53 * W + 62] = (byte) 249;
        assertFalse(NoteArticulationDetector.thinContinuation(ink, W, H, tip, 52, 1, 7));
        assertFalse(NoteArticulationDetector.thinContinuation(ink, W, H, tip, 1, -1, 7));
    }

    private static ScoreNoteEvent note(int m) {
        return new ScoreNoteEvent(m, (m == 0 ? 40 : 17) / 63f, -2, 0, 1,
                (72.15f + m * .35f) / H, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                1, 1, 0, 0, 30, false, 0, false, 0, 0, 1, 1);
    }

    @Test public void aStaffRowOnePixelFromThePredictedCrestCannotJoinAttacks() {
        var bars = List.of(new MeasureRegion(0, 63f / W, 0, 1), new MeasureRegion(65f / W, 1, 0, 1));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(38, 65, 6.75f, 0, 1));
        var score = new ScorePageInterpretation(bars, List.of(note(0), note(1)), 0,
                List.of(), List.of(), List.of(), List.of());
        byte[] ink = paper();
        Arrays.fill(ink, 65 * W, 66 * W, (byte) 166);
        for (int y = 67; y <= 72; y++)
            for (int x = 43; x <= 47; x++) ink[y * W + x] = 0;
        for (int y = 67; y <= 72; y++) ink[y * W + 78] = 0;
        assertSame(score, PrintedBarlineTies.apply(score, ink, ink.clone(), W, H, staffs));
        for (int x = 43; x <= 79; x++) {
            float t = (x - 40) / 42f;
            int y = Math.round(72.3f + 6.75f * (.35f + 1.28f * 4 * t * (1 - t)));
            ink[y * W + x] = 0;
        }
        assertTrue(PrintedBarlineTies.apply(score, ink, ink.clone(), W, H, staffs)
                .notes().get(1).tiedFromPrevious());
    }

    @Test public void fourPixelReturnAtFractionalSpacingNeedsContinuousInk() {
        var head = new NoteArticulationDetector.Anchor(64, 57, 6.5f, 0, null, 37, 63, 0, 1);
        int p = W * 50 + 64;
        var glyph = new NoteArticulationDetector.Glyph(64, 48, 65, 51, 5,
                new int[]{p - 2 * W, p - W, p, p + 1, p + W + 1});
        byte[] ink = paper();
        Arrays.fill(ink, 50 * W, 51 * W, (byte) 186);
        for (int pixel : glyph.pixels()) ink[pixel] = (byte) 129;
        assertFalse(NoteArticulationDetector.compactRuleCrossing(head, glyph, ink, W, H));
        for (int j = 3; j <= 5; j++) ink[p - W * j] = (byte) 169;
        assertTrue(NoteArticulationDetector.compactRuleCrossing(head, glyph, ink, W, H));
        ink[p - 4 * W] = (byte) 255;
        assertFalse(NoteArticulationDetector.compactRuleCrossing(head, glyph, ink, W, H));
    }
}
