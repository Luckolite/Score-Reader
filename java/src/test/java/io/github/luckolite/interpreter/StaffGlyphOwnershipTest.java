// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class StaffGlyphOwnershipTest {
    private static final int W = 440, H = 400;
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(0, 210f / W, .05f, .95f),
            new MeasureRegion(230f / W, 1, .05f, .95f));

    private static byte[] paper() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int top : new int[]{60, 270}) for (int y = top; y <= top + 80; y += 20)
            Arrays.fill(ink, W * y, W * (y + 2), (byte) 0);
        return ink;
    }

    private static byte[] stroke(boolean wave, boolean chord) {
        var ink = paper();
        for (int y = 60; y <= 350; y++) {
            int x = W * y + 220 + (wave ? Math.round(2.5f * (float) Math.sin(y * Math.PI / 8)) : 0);
            int radius = y % 16 < 8 ? 3 : 2;
            Arrays.fill(ink, x - radius, x + radius + 1, (byte) 0);
            if (chord) Arrays.fill(ink, W * y + 252, W * y + 255, (byte) 0);
        }
        return ink;
    }

    @Test public void waveNeedsBothRastersAndANearbyShaft() {
        var wave = stroke(true, true);
        var rule = stroke(false, true);
        var bare = stroke(true, false);
        assertEquals(1, ArpeggioBarline.join(BARS, wave, wave.clone(), W, H).size());
        assertSame(BARS, ArpeggioBarline.join(BARS, rule, rule, W, H));
        assertSame(BARS, ArpeggioBarline.join(BARS, wave, rule, W, H));
        assertSame(BARS, ArpeggioBarline.join(BARS, bare, bare, W, H));
    }

    private static ScoreNoteEvent note(float y) {
        return new ScoreNoteEvent(0, .5f, 4, 0, 2, y, false, 0,
                0, 0, 1, 1, 0, 0, 30, false, 0, false, 0, 0, 1, 0,
                ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static List<StaffRestSilhouette.Claim> claims(byte[] ink, byte[] raw,
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        return StaffRestSilhouette.find(notes, rests, BARS, List.of(
                new SixteenthRestDetector.Staff(60, 140, 20, 0, 2),
                new SixteenthRestDetector.Staff(270, 350, 20, 1, 2)), ink, raw, W, H);
    }

    @Test public void splitRestRequiresTheWholeGroupAndIndependentEvidence() {
        var ink = paper();
        // Two opposing hooks and a diagonal, crossing the middle rule.
        int[] rows = {448, 995, 999, 1022, 1022, 492, 8, 24,
                48, 48, 96, 64, 222, 511, 511, 927, 798, 0};
        for (int y = 0; y < 36; y++) for (int x = 0; x < 20; x++)
            if ((rows[y / 2] & (1 << (x / 2))) != 0) ink[(82 + y) * W + 95 + x] = 0;
        var a = note(.23f);
        var b = note(.27f);
        var pair = List.of(a, b);
        var claims = claims(ink, ink.clone(), pair, List.of());
        assertEquals(1, claims.size());
        assertEquals(1, claims.get(0).rest().durationBeats(), 0);
        assertEquals(pair, claims.get(0).aliases());
        assertTrue(claims(ink, paper(), pair, List.of()).isEmpty());
        assertTrue(claims(ink, ink.clone(), pair, List.of(claims.get(0).rest())).isEmpty());
        assertTrue(claims(ink, ink.clone(), List.of(a, b.withStemDirection(1)), List.of()).isEmpty());
        assertTrue(claims(ink, ink.clone(), List.of(a, b.withTupletRatio(3, 2)), List.of()).isEmpty());
    }
}
