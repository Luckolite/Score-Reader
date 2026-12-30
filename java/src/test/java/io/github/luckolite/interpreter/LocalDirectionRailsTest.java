// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LocalDirectionRailsTest {
    private static final int WIDTH = 580, HEIGHT = 490, GAP = 12, X = 404, Y = 232;

    private static void staff(byte[] plane, float slope, int middle, int lines) {
        for (int x = 100; x < 535; x++) {
            int mid = middle + Math.round((x - X) * slope);
            for (int i = 0; i < lines; i++) {
                int at = (mid + (i - 2) * GAP) * WIDTH + x;
                plane[at] = plane[at + WIDTH] = 42;
            }
        }
    }

    private static byte[] page(float slope, int offset, int lines) {
        var p = new byte[WIDTH * HEIGHT];
        Arrays.fill(p, (byte) 245);
        staff(p, slope, Y + offset, lines);
        return p;
    }

    private static MeasureRegion bar(int left, int right, float slope, int offset) {
        float center = Y + offset + ((left + right) * .5f - X) * slope;
        float half = GAP * 4.1f + Math.abs(slope) * (right - left) * .5f;
        return new MeasureRegion(left / (float) WIDTH, right / (float) WIDTH,
                (center - half) / HEIGHT, (center + half) / HEIGHT);
    }

    private static LocalDirectionRails.Frame read(byte[] prepared, byte[] source, float slope, int x, int offset) {
        return LocalDirectionRails.at(prepared, source, WIDTH, HEIGHT, bar(148, 308, slope, offset),
                bar(310, 490, slope, offset), x, GAP);
    }

    @Test public void followsTheFiveRulesAtTheDirectionColumn() {
        for (float slope : new float[]{-.24f, 0, .24f}) {
            var p = page(slope, 0, 5);
            for (int x : new int[]{364, X, 444}) {
                var frame = read(p, p.clone(), slope, x, 0);
                assertNotNull(frame);
                assertEquals(Y + 2 * GAP + slope * (x - X), frame.bottom(), 1.6f);
                assertEquals(GAP, frame.gap(), .5f);
            }
        }
    }

    @Test public void refusesIncompleteOrContradictoryPrint() {
        var p = page(.24f, 0, 5);
        assertNull(read(p, p, .24f, X, 0));
        assertNull(read(p, page(.24f, 0, 4), .24f, X, 0));
        assertNull(read(p, page(.24f, 6, 5), .24f, X, 0));
        assertNull(read(p, page(-.24f, 0, 5), .24f, X, 0));
        assertNull(read(p, p.clone(), .24f, 512, 0));
        assertNull(read(p, p.clone(), .24f, X, GAP * 6));
    }

    @Test public void neighboringSystemsStayOnTheirOwnStaff() {
        var p = page(-.2f, 0, 5);
        staff(p, -.2f, Y - 10 * GAP, 5);
        staff(p, -.2f, Y + 10 * GAP, 5);
        float text = Y + 4.5f * GAP;
        for (int offset : new int[]{-10 * GAP, 0, 10 * GAP}) {
            var frame = read(p, p.clone(), -.2f, X, offset);
            assertNotNull(frame);
            assertEquals(2.5f - offset / (float) GAP, (text - frame.bottom()) / frame.gap(), .6f);
        }
        assertNull(LocalDirectionRails.at(p, p.clone(), WIDTH, HEIGHT,
                bar(148, 308, -.2f, -10 * GAP), bar(310, 490, -.2f, 0), X, GAP));
    }

    private boolean returns(int sign, boolean erase) {
        int w = 1000, h = 600;
        var words = java.util.List.of(
                new PlayingTechniqueDetector.Word("D.S.al", .70f, .495f, .815f, .555f),
                new PlayingTechniqueDetector.Word("Coda", .11f, .64f, .20f, .68f));
        var staffs = java.util.List.of(
                new PlayingTechniqueDetector.Staff(100, 140, 10, 0, 1),
                new PlayingTechniqueDetector.Staff(263, 303, 10, 0, 1),
                new PlayingTechniqueDetector.Staff(380, 420, 10, 0, 1));
        var bars = java.util.List.of(
                new MeasureRegion(.10f, .23f, .14f, .25f),
                new MeasureRegion(.25f, .47f, .14f, .25f),
                new MeasureRegion(.49f, .80f, .14f, .25f),
                new MeasureRegion(.25f, .48f, .38f, .52f),
                new MeasureRegion(.50f, .80f, .38f, .52f),
                new MeasureRegion(.27f, .57f, .60f, .73f));
        var signs = java.util.List.of(
                new ScoreNavigationDetector.Glyph(ScorePlaybackDirection.Kind.SEGNO, .24f, .12f, .153f),
                new ScoreNavigationDetector.Glyph(ScorePlaybackDirection.Kind.CODA, .48f, .125f, .156f),
                new ScoreNavigationDetector.Glyph(ScorePlaybackDirection.Kind.CODA, .25f, .60f, .622f));
        byte[] plane = new byte[w * h];
        Arrays.fill(plane, (byte) 255);
        for (int y = 250; y <= 290; y += 10) Arrays.fill(plane, y * w + 500, y * w + 800, (byte) 0);
        byte[] symbol = CodaGlyphInkTest.draw(21, "coda");
        for (int i = 0; i < 21; i++)
            System.arraycopy(symbol, i * 21, plane, (305 + i) * w + sign - 10, 21);
        var other = plane.clone();
        if (erase) Arrays.fill(other, 245 * w, 296 * w, (byte) 255);
        return ScoreNavigationDetector.detect(words, signs, staffs, bars, w, h, plane, other)
                .stream().anyMatch(d -> d.measureBoundary() == 5
                        && d.kind() == ScorePlaybackDirection.Kind.DAL_SEGNO_AL_CODA);
    }

    @Test public void longReturnCaptionNeedsAnAlignedSignAndLocalRails() {
        assertTrue(returns(800, false));
        assertFalse(returns(777, false));
        assertFalse(returns(800, true));
    }
}
