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
                (owner, crop) -> {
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
}
