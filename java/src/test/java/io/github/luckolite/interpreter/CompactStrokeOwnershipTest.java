// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Geometric ownership controls, independent of a score, font, or private scan. */
public class CompactStrokeOwnershipTest {
    private static final int W = 112, H = 100;

    private static byte[] paper() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        return ink;
    }

    @Test public void flagTipNeedsBothItsCurvedStrokeAndAnAttachedShaft() {
        var a = new NoteArticulationDetector.Anchor(48, 42, 7, 0);
        int start = 49 * W + 48;
        var glyph = new NoteArticulationDetector.Glyph(48, 49, 49, 51, 4,
                new int[]{start, start + W, start + W + 1, start + 2 * W + 1});
        var ink = paper();
        for (int p : glyph.pixels()) ink[p] = 80;
        for (int y = 52; y < 57; y++) ink[y * W + 49] = (byte) 165;
        assertFalse(NoteArticulationDetector.flagTip(a, glyph, ink, W, H));
        for (int y = 42; y <= 66; y++) ink[y * W + 44] = 50;
        assertTrue(NoteArticulationDetector.flagTip(a, glyph, ink, W, H));
        ink[52 * W + 49] = (byte) 255;
        assertFalse(NoteArticulationDetector.flagTip(a, glyph, ink, W, H));
    }

    @Test public void aHollowRimNeedsAnEnclosedOpeningAndAnOpposingStroke() {
        float[] centers = new float[50];
        Arrays.fill(centers, 54);
        var ink = paper();
        for (int y = 46; y <= 54; y++)
            for (int x = 44; x <= 52; x++) {
                double r = Math.hypot(x - 48, y - 50);
                if (r >= 2.5 && r <= 4.5) ink[y * W + x] = 42;
            }
        assertTrue(TieArcBranchInk.hollowRim(ink, W, 44, 52, centers, 8, 1));
        assertFalse(TieArcBranchInk.hollowRim(ink, W, 44, 52, centers, 8, -1));
        for (int y = 46; y <= 50; y++) ink[y * W + 48] = (byte) 255;
        assertFalse(TieArcBranchInk.hollowRim(ink, W, 44, 52, centers, 8, 1));
    }

    private static Object detected(int x, int y, int step, float beat, int area) throws Exception {
        var owner = OmrScoreInterpreter.class.getName();
        var head = Class.forName(owner + "$Component").getDeclaredConstructors()[0];
        var entry = Class.forName(owner + "$DetectedNote").getDeclaredConstructors()[0];
        head.setAccessible(true);
        entry.setAccessible(true);
        var mask = head.newInstance(area, x - 3, x + 3, y - 3, y + 3, (float) x, (float) y);
        var n = new ScoreNoteEvent(0, beat, step, 0, 1, y / (float) H, false, 0, 1);
        return entry.newInstance(n, mask, 7f);
    }

    @Test public void displacedSecondSharesTheAttackButSeparatePrefixesDoNot() throws Exception {
        var check = LedgerSpaceOwnership.class.getDeclaredMethod("metricalSecond", List.class, int.class);
        check.setAccessible(true);
        var first = detected(44, 59, 2, .25f, 38);
        var upper = detected(51, 55, 3, .25f, 20);
        assertTrue((boolean) check.invoke(null, List.of(first, upper), 1));
        assertFalse((boolean) check.invoke(null, List.of(first, detected(51, 55, 3, .32f, 20)), 1));
        assertFalse((boolean) check.invoke(null, List.of(detected(44, 59, 2, .25f, 17), upper), 1));
    }

    @Test public void offCentreMaskStillNeedsFullInkInBothPlanes() throws Exception {
        var a = detected(46, 54, 3, .25f, 16);
        var check = LedgerSpaceOwnership.class.getDeclaredMethod("printedHeadNearby", a.getClass(),
                byte[].class, byte[].class, int.class, int.class);
        check.setAccessible(true);
        var ink = paper();
        for (int row = 49; row <= 55; row++)
            Arrays.fill(ink, row * W + 45, row * W + 53, (byte) 30);
        assertTrue((boolean) check.invoke(null, a, ink, ink.clone(), W, H));
        assertFalse((boolean) check.invoke(null, a, ink, paper(), W, H));
    }

    @Test public void aDetachedShoulderMustNotTurnASlopingRuleIntoAReturningBow() {
        var samples = new float[50];
        Arrays.fill(samples, Float.NaN);
        Arrays.fill(samples, 0, 6, 43);
        for (int i = 11; i < 48; i++) samples[i] = 36 + .08f * (i - 11);
        samples[14] = Float.NaN;
        assertTrue(TieArcBranchInk.jumpsToRule(samples, 56, 16));
        samples[29] -= 3;
        assertFalse(TieArcBranchInk.jumpsToRule(samples, 56, 16));
        samples[29] += 3;
        Arrays.fill(samples, 0, 6, 37);
        assertFalse(TieArcBranchInk.jumpsToRule(samples, 56, 16));
    }

    private boolean ledgerExit(int drop, int nextX, int step, boolean incoming) throws Exception {
        int w = 800, h = 320;
        var gray = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        var labels = new byte[gray.length];
        var type = OmrScoreInterpreter.class;
        var c = Class.forName(type.getName() + "$Component").getDeclaredConstructors()[0];
        var d = Class.forName(type.getName() + "$DetectedNote").getDeclaredConstructors()[0];
        c.setAccessible(true);
        d.setAccessible(true);
        var notes = new java.util.ArrayList<Object>();
        for (int i = 0; i < 2; i++) {
            int x = i == 0 ? 710 : nextX, y = 100 + i * drop;
            var box = c.newInstance(100, x - 8, x + 8, y - 6, y + 6, (float) x, (float) y);
            var note = new ScoreNoteEvent(i, i == 0 ? .75f : .1f, step, 0, 1, (float) y / h, false, 0, 1);
            notes.add(d.newInstance(note, box, 16f));
            if (i == 1 && !incoming) continue;
            for (int k = 0; k <= 40; k++) {
                int col = x + (i == 0 ? 12 + k : -12 - k);
                int row = y + 8 + Math.round(k * (40 - k) * .015f);
                for (int dy = 0; dy < 2; dy++) {
                    labels[(row + dy) * w + col] = 5;
                    gray[(row + dy) * w + col] = 0;
                }
            }
        }
        var ties = TieContinuationAnalysis.class.getDeclaredMethod("markTieContinuations", byte[].class, byte[].class,
                int.class, int.class, List.class);
        ties.setAccessible(true);
        var paired = (List<?>) ties.invoke(null, labels, gray, w, h, notes);
        var event = paired.get(1).getClass().getDeclaredMethod("event");
        event.setAccessible(true);
        return ((ScoreNoteEvent) event.invoke(paired.get(1))).tiedFromPrevious();
    }

    @Test public void lowerLedgerTieStillRequiresAPageResetAndBothCurves() throws Exception {
        assertTrue(ledgerExit(93, 110, -3, true));
        assertFalse(ledgerExit(93, 110, -3, false));
        assertFalse(ledgerExit(93, 240, -3, true));
        assertFalse(ledgerExit(93, 110, 2, true));
        assertFalse(ledgerExit(80, 110, -3, true));
    }
}
