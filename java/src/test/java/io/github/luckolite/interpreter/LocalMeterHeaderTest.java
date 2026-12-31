// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class LocalMeterHeaderTest {
    private static final int W = 240, H = 240;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];
    private final MeasureRegion bar = new MeasureRegion(100f / W, 200f / W, 119f / H, 201f / H);

    private void mark(int x, int y, int width, int height, byte label) {
        for (int row = y; row < y + height; row++) {
            Arrays.fill(labels, row * W + x, row * W + x + width, label);
            Arrays.fill(gray, row * W + x, row * W + x + width, (byte) 0);
        }
    }

    private void header() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 140; y <= 180; y += 10) mark(30, y, 180, 1, OmrMeasurePostProcessor.STAFF);
        mark(62, 138, 5, 42, OmrMeasurePostProcessor.CLEF_OR_KEY);
        mark(85, 142, 13, 16, OmrMeasurePostProcessor.SYMBOL);
        mark(85, 162, 13, 16, OmrMeasurePostProcessor.SYMBOL);
    }

    private List<Integer> hits(List<MeasureRegion> bars, Set<Integer> claimed, float at, int count) {
        var found = new ArrayList<Integer>();
        var note = new ScoreNoteEvent(bars.size() - 1, at, 4, 0, count, 160f / H, false, 0, 0);
        MeterSignatureGeometry.localHeaders(claimed, labels, gray, W, H, bars, List.of(note),
                (owner, header) -> {
                    var crop = header.source();
                    assertEquals(140, crop.firstLine(), 1);
                    assertEquals(10, crop.gap(), .5);
                    found.add(owner);
                });
        return found;
    }

    @Test public void onlyUnclaimedSystemHeadersReachFontEvidence() {
        header();
        assertEquals(List.of(0), hits(List.of(bar), Set.of(), .30f, 1));
        assertEquals(List.of(1), hits(List.of(new MeasureRegion(.2f, .9f, .05f, .4f), bar), Set.of(), .30f, 1));
        assertTrue(hits(List.of(bar), Set.of(0), .30f, 1).isEmpty());
        assertTrue(hits(List.of(bar), Set.of(), .30f, 2).isEmpty());
        assertTrue(hits(List.of(bar), Set.of(), .05f, 1).isEmpty());
        assertTrue(hits(List.of(new MeasureRegion(.05f, .3f, .5f, .81f), bar), Set.of(), .30f, 1).isEmpty());
    }

    @Test public void requireLocalRulesClefAndBothDigits() {
        header();
        Arrays.fill(gray, (byte) 255);
        assertTrue(hits(List.of(bar), Set.of(), .30f, 1).isEmpty());
        header();
        mark(62, 138, 5, 42, (byte) 0);
        assertTrue(hits(List.of(bar), Set.of(), .30f, 1).isEmpty());
        header();
        mark(85, 162, 13, 16, (byte) 0);
        assertTrue(hits(List.of(bar), Set.of(), .30f, 1).isEmpty());
    }

    private MeterSignatureGeometry.Header projected(int lostLine, boolean obscure, boolean barline) {
        header();
        Arrays.fill(gray, (byte) 255);
        for (int x = 45; x < 225; x++) {
            for (int line = -2; line <= 2; line++) {
                if (line == lostLine || obscure && x < 100 && line == -1) continue;
                int row = 160 + 10 * line + Math.round((x - 100) * .08f);
                gray[row * W + x] = gray[(row + 1) * W + x] = 0;
            }
        }
        if (barline) {
            for (int row = 149; row <= 188; row++) {
                int x = 205 + Math.round((row - 168) * .1f);
                gray[row * W + x] = gray[row * W + x + 1] = 0;
            }
        }
        for (int row = 139; row < 180; row++) {
            int x = 91 + Math.round((row - 160) * .1f);
            gray[row * W + x] = 0;
        }
        return MeterSignatureGeometry.projectedHeader(labels, gray, W, H, 100, 180, 10, 70, 124, 200);
    }

    @Test public void deskewUsesFiveRulesAndTheIndependentlyMeasuredBarline() {
        var sample = projected(9, false, true);
        assertNotNull(sample);
        assertNotSame(gray, sample.raster());
        assertEquals(10, sample.source().gap(), .5);
        int y = sample.sample().firstLine() + 5;
        int x = sample.width() / 2;
        assertTrue((sample.raster()[y * sample.width() + x] & 255) < 140);
        var unsupported = projected(9, false, false);
        assertNotNull(unsupported);
        assertTrue((unsupported.raster()[y * unsupported.width() + x] & 255) > 140);
    }

    @Test public void rejectOneSidedMissingAndClippedRules() {
        assertNull(projected(2, false, true));
        assertNull(projected(9, true, true));
        assertNull(MeterSignatureGeometry.projectedHeader(labels, gray, W, H, 100, 20, 10, 70, 124, 200));
        assertNull(MeterSignatureGeometry.projectedHeader(labels, gray, W, H, 10, 180, 10, 0, 34, 200));
    }

    private List<Integer> wrapped(MeasureRegion previous, int lowerStep) {
        var owners = new ArrayList<Integer>();
        var bar = new MeasureRegion(100f / W, 200f / W, 99f / H, 181f / H);
        var a = new ScoreNoteEvent(1, .30f, 4, 0, 1, 160f / H, false, 0, 0);
        var b = new ScoreNoteEvent(1, .31f, lowerStep, 0, 1, 175f / H, false, 0, 0);
        MeterSignatureGeometry.localHeaders(Set.of(), labels, gray, W, H, List.of(previous, bar), List.of(a, b),
                (index, result) -> owners.add(index));
        return owners;
    }

    @Test public void overlappingRowsRequireAnActualWrapAndAgreeingChordGeometry() {
        header();
        var prior = new MeasureRegion(.85f, .99f, .3f, .6f);
        assertEquals(List.of(1), wrapped(prior, 1));
        assertTrue(wrapped(prior, 3).isEmpty());
        assertTrue(wrapped(prior, 4).isEmpty());
        assertTrue(wrapped(new MeasureRegion(.15f, .4f, .3f, .6f), 1).isEmpty());
    }
}
