// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class BassInkAliasTest {
    private static final int W = 220, H = 220, X = 110, Y = 110;
    private final byte[] ink = new byte[W * H];

    public BassInkAliasTest() {
        Arrays.fill(ink, (byte) 248);
    }

    private void disc(int x, int y, int radius) {
        for (int dy = -radius; dy <= radius; dy++)
            for (int dx = -radius; dx <= radius; dx++)
                if (dx * dx + dy * dy <= radius * radius) ink[(y + dy) * W + x + dx] = 42;
    }

    @Test public void requireCompleteEightPetalRelease() {
        disc(X, Y, 5);
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4;
            for (int r = 4; r <= 15; r++)
                disc(X + (int) Math.round(r * Math.cos(angle)), Y + (int) Math.round(r * Math.sin(angle)),
                        r == 15 ? 4 : 1);
            if (i == 6) assertFalse(OmrScoreInterpreter.pedalPetalInk(ink, W, H, X - 10, Y + 10, 18));
        }
        assertTrue(OmrScoreInterpreter.pedalPetalInk(ink, W, H, X - 10, Y + 10, 18));
        assertFalse(OmrScoreInterpreter.pedalPetalInk(ink, W, H, X + 28, Y, 18));
    }

    @Test public void lowerRailNeedsAllThreeShafts() {
        for (int dx = -52; dx <= 9; dx++) {
            int y = Y - Math.round(dx * .43f);
            for (int dy = -6; dy <= 6; dy++) ink[(y + dy) * W + X + dx] = 42;
        }
        for (int dx : new int[]{-50, -20, 8}) {
            if (dx == 8) assertFalse(OmrScoreInterpreter.risingBassBeamInk(ink, W, H, X, Y, 20));
            int y = Y - Math.round(dx * .43f);
            for (int dy = 0; dy < 44; dy++) ink[(y - dy) * W + X + dx] = 42;
        }
        assertTrue(OmrScoreInterpreter.risingBassBeamInk(ink, W, H, X, Y, 20));
        disc(X, Y, 16);
        assertFalse(OmrScoreInterpreter.risingBassBeamInk(ink, W, H, X, Y, 20));
    }
    @Test public void repeatedLetterNeedsMatchingSymbolInkAndClearStemBands() {
        int w = 120, h = 100, x = 75, y = 42;
        byte[] gray = new byte[w * h], labels = new byte[w * h];
        java.util.Arrays.fill(gray, (byte) 240);
        for (int dy = -6; dy <= 13; dy++) {
            int shift = dy < 0 ? -2 : dy < 8 ? 2 : -2;
            for (int dx = shift - 3; dx <= shift + 3; dx++) {
                int at = (y + dy) * w + x + dx;
                gray[at] = gray[at - 20] = 43;
                labels[at] = (byte) (dy <= 4 ? 2 : 5);
                labels[at - 20] = 5;
            }
        }
        byte[] raw = gray.clone();
        assertTrue(OmrScoreInterpreter.repeatedDirectionGlyph(labels, gray, raw, w, h, x, y, 20));
        byte[] withoutPeer = raw.clone();
        for (int dy = -6; dy <= 13; dy++)
            java.util.Arrays.fill(withoutPeer, (y + dy) * w + x - 26, (y + dy) * w + x - 13, (byte) 240);
        assertFalse(OmrScoreInterpreter.repeatedDirectionGlyph(labels, gray, withoutPeer, w, h, x, y, 20));
        byte[] shaft = raw.clone();
        for (int dy = -24; dy <= 0; dy++) shaft[(y + dy) * w + x + 4] = 40;
        assertFalse(OmrScoreInterpreter.repeatedDirectionGlyph(labels, gray, shaft, w, h, x, y, 20));
        for (int i = 0; i < labels.length; i++) if (labels[i] == 5) labels[i] = 2;
        assertFalse(OmrScoreInterpreter.repeatedDirectionGlyph(labels, gray, raw, w, h, x, y, 20));
    }

    @Test public void tipNeedsSmallMaskConfinedToTheTerminalRail() {
        byte[] labels = new byte[W * H];
        for (int dx = -6; dx <= 5; dx++) {
            for (int dy = -5; dy <= 5; dy++) {
                int at = (Y + dy - Math.round(dx * .3f)) * W + X + dx;
                labels[at] = OmrMeasurePostProcessor.NOTEHEAD;
                ink[at] = 43;
            }
        }
        assertTrue(RepeatedBeamedTriplets.tipMaskInk(labels, ink, W, H, 20, X, Y, X + 5, Y, -.3f));
        assertFalse(RepeatedBeamedTriplets.tipMaskInk(labels, ink, W, H, 20, X, Y, X + 14, Y, -.3f));
        assertFalse(RepeatedBeamedTriplets.tipMaskInk(labels, ink, W, H, 20, X, Y, X + 5, Y + 7, -.3f));
        Arrays.fill(ink, (byte) 240);
        assertFalse(RepeatedBeamedTriplets.tipMaskInk(labels, ink, W, H, 20, X, Y, X + 5, Y, -.3f));
    }
}
