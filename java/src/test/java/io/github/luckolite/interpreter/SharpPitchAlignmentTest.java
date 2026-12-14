// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original sharp and note drawings test pitch alignment independently of titles. */
public final class SharpPitchAlignmentTest {
    static final int W = 420, H = 260;

    @Test
    public void opposedNaturalAndReturningLedgerNeedIndependentInk() {
        int width = 400, height = 288;
        var first = new ScoreNoteEvent(0, .2f, -2, 0, 2, 128f / height, false, 0, 2, 2, 0)
                .withStemDirection(-1);
        var lower = new ScoreNoteEvent(0, .6f, 0, 0, 2, 112f / height, false, 0, 2, 2, 0)
                .withStemDirection(-1);
        var upper = new ScoreNoteEvent(0, .6f, 2, 0, 2, 96f / height, false, 0, 1, 1, 0)
                .withStemDirection(1);
        var last = new ScoreNoteEvent(0, .665f, -3, 0, 2, 128f / height, false, 0, 2, 1, 0)
                .withStemDirection(-1);
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(first, lower, upper, last), 1, List.of(), List.of());
        var ink = new byte[width * height];
        Arrays.fill(ink, (byte) 255);
        for (int y = 72; y < 104; y++) ink[y * width + 218] = (byte) 175;
        for (int y = 89; y < 121; y++) ink[y * width + 224] = 0;
        for (int y : new int[]{89, 103})
            for (int dx = -3; dx <= 3; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    ink[(y + dy - Math.round(.46f * dx)) * width + 221 + dx] = 0;
        Arrays.fill(ink, 128 * width + 254, 128 * width + 279, (byte) 0);
        for (int variant = 0; variant < 5; variant++) {
            var raw = ink.clone();
            if (variant == 1) for (int y = 111; y < 121; y++) raw[y * width + 218] = 0;
            if (variant == 2) Arrays.fill(raw, 72 * width, 86 * width, (byte) 255);
            if (variant == 3) raw[128 * width + 277] = (byte) 255;
            if (variant == 4) Arrays.fill(raw, 128 * width, 129 * width, (byte) 0);
            var marks = new java.util.ArrayList<SourceLocalAccidental.ProvedMark>();
            var fixed = PrintedAccidentalSpineRecovery.reconcileLedgerSigns(score, raw, ink, width, height, marks::add);
            boolean natural = variant != 1 && variant != 2;
            assertEquals(natural ? 1 : 0, marks.size());
            assertEquals(natural ? 0 : 1, fixed.notes().get(2).writtenAccidental());
            assertEquals(variant < 3 ? -2 : -3, fixed.notes().get(3).staffStep());
            assertEquals(variant < 3 ? 2 : 1, fixed.notes().get(3).writtenAccidental());
            assertSame(first, fixed.notes().get(0));
            assertSame(lower, fixed.notes().get(1));
        }
    }

    @Test
    public void upperNaturalCarriesAcrossTheBarOnlyWithAReturningTie() {
        int width = 640, height = 288;
        var bars = List.of(new MeasureRegion(0, .5f, 0, 1), new MeasureRegion(.5f, 1, 0, 1));
        var first = new ScoreNoteEvent(0, .5f, 2, 0, 2, 96f / height, false, 0, 0, 2, 1)
                .withStemDirection(1);
        var lower = new ScoreNoteEvent(0, .9f, -4, 0, 2, 144f / height, false, 0, 2, 2, 0)
                .withStemDirection(-1);
        var last = new ScoreNoteEvent(1, .1f, 2, 0, 2, 96f / height, false, 0, 0, 2, 1)
                .withStemDirection(1);
        var score = new ScorePageInterpretation(bars, List.of(first, lower, last), 1, List.of(), List.of());
        var ink = new byte[width * height];
        Arrays.fill(ink, (byte) 255);
        for (int y = 72; y <= 103; y++) ink[y * width + 140] = 0;
        for (int y = 89; y <= 120; y++) ink[y * width + 146] = 0;
        for (int center : new int[] {89, 103})
            for (int y = center - 1; y <= center + 1; y++)
                Arrays.fill(ink, y * width + 140, y * width + 147, (byte) 0);
        for (int x = 190; x <= 345; x++) {
            double t = (x - 267.5) / 77;
            int y = (int) Math.round(68 + 10 * t * t);
            for (int dy = -1; dy <= 1; dy++) ink[(y + dy) * width + x] = 0;
        }
        for (int variant = 0; variant < 4; variant++) {
            var raw = ink.clone();
            if (variant == 1) Arrays.fill(raw, 65 * width, 72 * width, (byte) 255);
            if (variant == 2)
                for (int y = 72; y < 88; y++) raw[y * width + 146] = 0;
            if (variant == 3)
                for (int y = 105; y <= 120; y++) raw[y * width + 146] = (byte) 255;
            var marks = new java.util.ArrayList<SourceLocalAccidental.ProvedMark>();
            var fixed = PrintedAccidentalSpineRecovery.reconcileLedgerSigns(score, raw, ink, width, height, marks::add);
            assertEquals(variant == 0 ? 1 : 0, marks.size());
            assertEquals(variant == 0, fixed.notes().get(2).tiedFromPrevious());
            assertEquals(variant == 0 ? 0 : 2, fixed.notes().get(0).writtenAccidental());
            assertEquals(fixed.notes().get(0).writtenAccidental(), fixed.notes().get(2).writtenAccidental());
            assertSame(lower, fixed.notes().get(1));
        }
    }

    @Test
    public void tiedNeighborNeedsAnAlignedSharpInBothPlanes() {
        var notes = List.of(neighbor(238, 116, true), neighbor(280, 123, false), neighbor(304, 116, false));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                notes, 1, List.of(), List.of());
        for (int offset : new int[] {0, -8, 8}) {
            var marks = new java.util.ArrayList<SourceLocalAccidental.ProvedMark>();
            var result = PrintedAccidentalSpineRecovery.reconcileLedgerSigns(score, new Page(123, 123 + offset).gray,
                    new Page(123, 123).gray, W, H, marks::add);
            assertEquals(offset == 0 ? 1 : 0, marks.size());
            assertEquals(offset == 0 ? ScoreNoteEvent.ACCIDENTAL_SHARP : ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                    result.notes().get(1).writtenAccidental());
            assertSame(notes.get(0), result.notes().get(0));
            assertSame(notes.get(2), result.notes().get(2));
        }
    }

    private static ScoreNoteEvent neighbor(int x, int y, boolean tied) {
        return new ScoreNoteEvent(0, (float) x / W, y == 116 ? 6 : 5, 0, 2, (float) y / H,
                tied, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
    }

    static class Page {
        byte[] labels = new byte[W * H], gray = new byte[W * H];

        Page(int headY, int sharpY) {
            Arrays.fill(gray, (byte) 255);
            for (int y = 100; y <= 164; y += 16) for (int x = 10; x < 410; x++) pixel(x, y, 4);
            for (int y = headY - 6; y <= headY + 6; y++)
                for (int x = 272; x <= 288; x++)
                    if (Math.pow((x - 280) / 8d, 2) + Math.pow((y - headY) / 6d, 2) <= 1)
                        pixel(x, y, 2);
            for (int y = headY; y <= headY + 48; y++) pixel(272, y, 1);
            for (int x : new int[] {251, 252, 259, 260})
                for (int y = sharpY - 22; y <= sharpY + 22; y++) pixel(x, y, 3);
            for (int center : new int[] {sharpY - 5, sharpY + 5})
                for (int y = center - 1; y <= center + 1; y++)
                    for (int x = 248; x <= 263; x++) pixel(x, y, 3);
        }

        void pixel(int x, int y, int label) {
            labels[y * W + x] = (byte) label;
            gray[y * W + x] = 0;
        }

        int accidental(byte[] raw) {
            return OmrScoreInterpreter.analyze(
                            labels, raw, W, H, List.of(new MeasureRegion(0, 1, .1f, .9f)))
                    .notes()
                    .stream()
                    .filter(n -> Math.abs(n.positionInMeasure() * W - 280) < 6)
                    .findFirst()
                    .orElseThrow()
                    .writtenAccidental();
        }
    }

    @Test
    public void matchingSharpApplies() {
        var p = new Page(124, 124);
        assertEquals(1, p.accidental(p.gray));
    }

    @Test
    public void sharpOnAdjacentLowerPositionDoesNotApply() {
        var p = new Page(116, 124);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, p.accidental(p.gray));
    }

    @Test
    public void sharpOnAdjacentUpperPositionDoesNotApply() {
        var p = new Page(132, 124);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, p.accidental(p.gray));
    }

    @Test
    public void smallUpwardRoundingRetainsSharp() {
        var p = new Page(122, 124);
        assertEquals(1, p.accidental(p.gray));
    }

    @Test
    public void smallDownwardRoundingRetainsSharp() {
        var p = new Page(126, 124);
        assertEquals(1, p.accidental(p.gray));
    }

    @Test
    public void fartherSharpDoesNotApply() {
        var p = new Page(140, 124);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, p.accidental(p.gray));
    }

    @Test
    public void semanticOnlyInputUsesSamePitchAlignment() {
        var p = new Page(116, 124);
        assertEquals(ScoreNoteEvent.ACCIDENTAL_FROM_KEY, p.accidental(null));
    }

    @Test
    public void inputArraysRemainUnchanged() {
        var p = new Page(116, 124);
        var l = p.labels.clone();
        var g = p.gray.clone();
        p.accidental(p.gray);
        assertArrayEquals(l, p.labels);
        assertArrayEquals(g, p.gray);
    }

    @Test
    public void doubleSharpOnShortLedgerRequiresCrossAndBothWings() {
        int w = 400, h = 400, x = 180, y = 112;
        var notes = new java.util.ArrayList<ScoreNoteEvent>();
        for (int cx : new int[]{136, 180, 212})
            notes.add(new ScoreNoteEvent(0, cx / (float) w, cx == x ? -3 : -1, 0, 2,
                    (cx == x ? y : y - 11f) / h, false, 0, 2, 2, 0).withStemDirection(-1));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, .9f)),
                notes, 1, List.of(), List.of());
        byte[] ink = new byte[w * h];
        Arrays.fill(ink, (byte) 240);
        for (int k = -7; k <= 7; k++) {
            int p = (y + k) * w + x - 24;
            Arrays.fill(ink, p + k - 2, p + k + 3, (byte) 20);
            Arrays.fill(ink, p - k - 2, p - k + 3, (byte) 20);
        }
        Arrays.fill(ink, y * w + x - 15, y * w + x + 16, (byte) 10);
        for (int control = 0; control < 3; control++) {
            byte[] raw = ink.clone();
            if (control == 1) for (int row = y - 8; row <= y + 8; row++)
                Arrays.fill(raw, row * w + x - 35, row * w + x - 15, (byte) 240);
            if (control == 2) Arrays.fill(raw, y * w + x + 9, y * w + x + 17, (byte) 240);
            var marks = new java.util.ArrayList<SourceLocalAccidental.ProvedMark>();
            var fixed = PrintedAccidentalSpineRecovery.reconcileLedgerSigns(score, raw, ink, w, h, marks::add);
            assertEquals(control == 0 ? -2 : -3, fixed.notes().get(1).staffStep());
            assertEquals(control == 0 ? 3 : 2, fixed.notes().get(1).writtenAccidental());
            assertEquals(control == 0 ? 1 : 0, marks.size());
        }
    }

    @Test
    public void signatureSharpAboveTiedBassIsNotALocalSharp() {
        int w = 400, h = 400;
        byte[] ink = new byte[w * h];
        Arrays.fill(ink, (byte) 235);
        var low = new ScoreNoteEvent(0, .1f, 2, 1, 2, .75f, false, 0, 0, 1, 1,
                1, 0, 0, 18, false, 0, false, 0, 2, 1).withStemDirection(-1);
        var high = low.withStaffStep(6).withBoundaryTies(0);
        for (int dir = -1; dir <= 1; dir += 2)
            for (int col = -7; col <= 7; col++) {
                int p = (280 + 9 * dir - Math.round(.5f * col)) * w + 72 + col;
                ink[p] = ink[p - w] = ink[p + w] = 20;
            }
        for (int control = 0; control < 4; control++) {
            var score = new ScorePageInterpretation(List.of(new MeasureRegion(.25f, 1, 0, .9f)),
                    List.of(high, low), 1, List.of(new ScoreKeyChange(0, control == 1 ? 3 : 4)), List.of());
            byte[] raw = ink.clone();
            if (control == 2) Arrays.fill(raw, (300 - 9) * w + 103, (300 - 9) * w + 112, (byte) 20);
            if (control == 3) Arrays.fill(raw, (280 - 16) * w, (280 + 16) * w, (byte) 245);
            var fixed = PrintedAccidentalSpineRecovery.reconcileLedgerSigns(score, raw, ink, w, h,
                    mark -> fail("No literal mark expected"));
            assertEquals(control == 0 ? 2 : 1, fixed.notes().get(1).writtenAccidental());
        }
    }

    @Test
    public void compactNaturalTieSkipsOnlyTheSimultaneousLowerAttack() {
        int width = 400, height = 288;
        var bars = List.of(new MeasureRegion(0, .5f, 0, 1), new MeasureRegion(.5f, 1, 0, 1));
        var start = new ScoreNoteEvent(0, .8f, 6, 0, 2, 96f / height, false, 0, 0, 2, 1)
                .withStemDirection(1);
        var lower = new ScoreNoteEvent(0, .92f, 2, 0, 2, 128f / height, false, 0, 1, 2, 0)
                .withStemDirection(-1);
        var other = new ScoreNoteEvent(1, .18f, 2, 0, 2, 128f / height, false, 0, 1, 2, 0)
                .withStemDirection(-1);
        var end = new ScoreNoteEvent(1, .19f, 6, 0, 2, 96f / height, false, 0, 0, 2, 1)
                .withStemDirection(1);
        byte[] ink = new byte[width * height];
        Arrays.fill(ink, (byte) 255);
        for (int y = 72; y <= 103; y++) ink[y * width + 140] = 0;
        for (int y = 89; y <= 120; y++) ink[y * width + 146] = 0;
        for (int center : new int[] {89, 103})
            for (int y = center - 1; y <= center + 1; y++)
                Arrays.fill(ink, y * width + 140, y * width + 147, (byte) 0);
        for (int x = 175; x <= 232; x++) {
            double t = (x - 204) / 31.2;
            int y = (int) Math.round(70 + 10 * t * t);
            for (int dy = -1; dy <= 1; dy++) ink[(y + dy) * width + x] = 0;
        }
        for (int control = 0; control < 5; control++) {
            var raw = ink.clone();
            if (control == 1) Arrays.fill(raw, 68 * width, 75 * width, (byte) 255);
            if (control == 2)
                for (int y = 106; y <= 120; y++) raw[y * width + 146] = (byte) 255;
            var attack = control == 3 ? other.withStemDirection(1)
                    : control == 4 ? other.withPositionInMeasure(.1f) : other;
            var score = new ScorePageInterpretation(bars, List.of(start, lower, attack, end), 1,
                    List.of(), List.of());
            var marks = new java.util.ArrayList<SourceLocalAccidental.ProvedMark>();
            var result = PrintedAccidentalSpineRecovery.reconcileLedgerSigns(score, raw, ink,
                    width, height, marks::add);
            assertEquals(control == 0 ? 1 : 0, marks.size());
            assertEquals(control == 0, result.notes().get(3).tiedFromPrevious());
            assertEquals(control == 0 ? 0 : 2, result.notes().get(0).writtenAccidental());
            assertEquals(control == 0 ? 0 : 2, result.notes().get(3).writtenAccidental());
        }
    }
}
