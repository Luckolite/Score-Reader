// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

public class RepeatedBeamedTripletsTest {
    private static final int WIDTH = 2300;
    private static final int HEIGHT = 220;

    private record Page(ScorePageInterpretation score, byte[] gray) {}

    @Test public void repeatedBarsKeepTheirPrintedTripletPulse() {
        var page = page();
        var recovered = apply(page, null);
        assertEquals(48L, recovered.notes().stream().filter(n -> n.tupletDivisor() == 3).count());
        assertEquals(16, recovered.notes().stream()
                .mapToDouble(ScoreNoteTiming::writtenDurationBeats).sum(), 1e-8);
        assertEquals(0, recovered.meterChanges().size());
    }

    @Test public void otherMeterAndErasedBeamsPreserveOrdinaryEighths() {
        var page = page();
        assertSame(page.score(), apply(page, new ScoreMeterChange(0, 6, 4)));
        for (int y = 54; y <= 57; y++) paint(page.gray(), 670, y, 705, y, (byte) 255);
        assertSame(page.score(), apply(page, null));
    }

    private static ScorePageInterpretation apply(Page page, ScoreMeterChange inherited) {
        return RepeatedBeamedTriplets.apply(page.score(), null, page.gray(), WIDTH, HEIGHT, inherited);
    }

    private static Page page() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        for (int y = 77; y <= 141; y += 16) paint(gray, 65, y, 2150, y, (byte) 0);
        for (int x = 100; x <= 2100; x += 500) paint(gray, x - 1, 77, x + 1, 141, (byte) 0);
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 4; m++) {
            int left = 100 + 500 * m;
            bars.add(new MeasureRegion(left / (float) WIDTH, (left + 500f) / WIDTH,
                    42f / HEIGHT, 174f / HEIGHT));
            for (int i = 0; i < 12; i++) {
                int x = left + 40 + i * 38;
                int step = (m % 2 == 0 ? 3 : 0) + i % 3;
                int y = 141 - step * 8;
                var note = new ScoreNoteEvent(m, (x - left) / 500f, step, 0, 1, y / (float) HEIGHT,
                        false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                        .withStemDirection(1).withClef(30);
                if ((m == 0 && i < 9) || (m == 2 && i < 3)) note = note.withTupletRatio(3, 2);
                notes.add(note);
                paint(gray, x - 9, y - 3, x + 9, y + 3, (byte) 0);
                paint(gray, x + 8, 54, x + 10, y, (byte) 0);
                if (i % 3 == 0) paint(gray, x + 8, 54, x + 86, 57, (byte) 0);
            }
        }
        return new Page(new ScorePageInterpretation(List.copyOf(bars), List.copyOf(notes)), gray);
    }

    private static void paint(byte[] gray, int x1, int y1, int x2, int y2, byte shade) {
        for (int y = y1; y <= y2; y++) Arrays.fill(gray, y * WIDTH + x1, y * WIDTH + x2 + 1, shade);
    }

    @Test public void reverseShaftRequiresAnIntactSlopingBeam() {
        int w = 210, h = 210;
        var ink = new byte[w * h];
        Arrays.fill(ink, (byte) 255);
        float[] xs = {60, 88, 116}, ys = {87, 77, 67};
        for (int k = 0; k < 3; k++) {
            int x = (int) xs[k] - 10;
            for (int y = (int) ys[k]; y < 155 - k * 8; y++)
                Arrays.fill(ink, y * w + x - 1, y * w + x + 2, (byte) 0);
        }
        for (int x = 50; x <= 106; x++) {
            int end = 155 - Math.round((x - 50) * 2f / 7);
            for (int y = end - 10; y < end; y++) ink[y * w + x] = 0;
        }
        assertTrue(RepeatedBeamedTriplets.beamIslandInk(ink, w, h, xs, ys, 94, 138, 20));
        assertFalse(RepeatedBeamedTriplets.beamIslandInk(ink, w, h, xs, ys, 94, 114, 20));
        for (int y = 117; y < 167; y++) Arrays.fill(ink, y * w + 58, y * w + 71, (byte) 255);
        assertFalse(RepeatedBeamedTriplets.beamIslandInk(ink, w, h, xs, ys, 94, 138, 20));
    }

    @Test public void repeatedLedgerTripletRequiresAllFourClosedBeams() {
        int w = 520, h = 400;
        byte[] raw = new byte[w * h], labels = new byte[w * h];
        Arrays.fill(raw, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int beat = 0; beat < 4; beat++) {
            int left = 40 + beat * 120;
            notes.add(ledgerNote(left, 310, 1, 2, 1));
            if (beat % 2 == 0) notes.add(ledgerNote(left, 60, 0, 6, 2));
            for (int k = 0; k < 3; k++) {
                int x = left + k * 36, y = k == 0 ? 160 : k == 1 ? 110 : 130;
                boolean misplaced = beat == 0 && k == 0;
                notes.add(ledgerNote(beat == 0 && k == 1 ? left : x, y, misplaced ? 1 : 0,
                        misplaced ? 17 : (120 - y) / 10, 0));
                for (int row = y - 8; row <= y + 8; row++)
                    Arrays.fill(raw, row * w + x - 11, row * w + x + 11, (byte) 20);
                for (int row = y; row <= 224; row++)
                    Arrays.fill(raw, row * w + x - 11, row * w + x - 8, (byte) 20);
            }
            for (int row = 215; row <= 224; row++)
                Arrays.fill(raw, row * w + left - 11, row * w + left + 64, (byte) 20);
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                notes, 1, List.of(), List.of()).withBeamSource(
                        ScoreBeamSource.capture(0, notes.size(), List.of(), List.of()));
        byte[] broken = raw.clone();
        for (int row = 215; row <= 224; row++)
            Arrays.fill(broken, row * w + 410, row * w + 420, (byte) 255);
        assertSame(score, RepeatedBeamedTriplets.restoreClosedBassTriplets(score, null,
                labels, raw.clone(), broken, w, h));
        var result = RepeatedBeamedTriplets.restoreClosedBassTriplets(score, null, labels, raw.clone(), raw, w, h);
        assertEquals(4, result.beamSource().groups().size());
        assertEquals(12, result.notes().stream().filter(n -> n.tupletDivisor() == 3).count());
        assertEquals(0, result.notes().get(2).staffIndex());
        assertEquals(-4, result.notes().get(2).staffStep());
        assertEquals(76f / w, result.notes().get(3).positionInMeasure(), .0001f);
        assertSame(notes.get(0), result.notes().get(0));
        assertSame(notes.get(1), result.notes().get(1));
    }

    private static ScoreNoteEvent ledgerNote(int x, int y, int staff, int step, int duration) {
        return new ScoreNoteEvent(0, x / 520f, step, staff, 2, y / 400f, false, 0, duration == 0 ? 1 : 0,
                2, duration, 1, 0, 0, staff == 1 ? 18 : 30, false, 0, false, 0, 0, 1)
                .withStemDirection(duration == 0 ? -1 : 1);
    }

    @Test public void twoSeparateDoubleRailPacketsRestoreTheImpliedPulse() {
        var notes = new ArrayList<ScoreNoteEvent>();
        int w = 420, h = 164;
        byte[] gray = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < 12; i++) {
            int x = 20 + i * 34;
            notes.add(new ScoreNoteEvent(0, x / (float) w, 3, 0, 1, 120f/h, false, 0,
                    i % 4 == 0 ? 2 : 1, 2, 0, 1, 0, 0, 30).withStemDirection(1));
            if (i % 6 == 5) continue;
            for (int y = 38; y <= 62; y++)
                Arrays.fill(gray, w*y + x + 11, w*y + x + 45, (byte) (Math.abs(y-50) < 3 ? 68 : 24));
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes, 1, List.of(), List.of());
        var meter = new ScoreMeterChange(0, 2, 4);
        var fixed = RepeatedBeamedTriplets.apply(score, null, gray, w, h, meter);
        assertEquals(12, fixed.notes().stream().filter(n -> n.beamCount()==2 && n.tupletDivisor()==3).count());
        assertEquals(2, fixed.notes().stream().mapToDouble(ScoreNoteTiming::writtenDurationBeats).sum(), 1e-6);
        assertSame(score, RepeatedBeamedTriplets.apply(score, null, gray, w, h, new ScoreMeterChange(0, 3, 4)));
        notes.set(3, notes.get(3).withStemDirection(0));
        var missing = new ScorePageInterpretation(score.measures(), notes, 1, List.of(), List.of());
        assertEquals(12, RepeatedBeamedTriplets.apply(missing, null, gray, w, h, meter).notes()
                .stream().filter(n -> n.tupletDivisor() == 3).count());
        notes.set(3, notes.get(3).withStemDirection(-1));
        var opposed = new ScorePageInterpretation(score.measures(), notes, 1, List.of(), List.of());
        assertSame(opposed, RepeatedBeamedTriplets.apply(opposed, null, gray, w, h, meter));
        notes.set(3, notes.get(3).withBeamDotsAndStem(1, 1, 1));
        var fleck = new ScorePageInterpretation(score.measures(), notes, 1, List.of(), List.of());
        assertEquals(0, RepeatedBeamedTriplets.apply(fleck, null, gray, w, h, meter).notes().get(3).augmentationDots());
        byte[] printed = gray.clone();
        for (int y = 117; y <= 123; y++)
            Arrays.fill(printed, w*y + 139, w*y + 146, (byte) 20);
        assertSame(fleck, RepeatedBeamedTriplets.apply(fleck, null, printed, w, h, meter));
        notes.set(4, notes.get(4).withBeamDotsAndStem(1, 1, 1));
        var repeated = new ScorePageInterpretation(score.measures(), notes, 1, List.of(), List.of());
        assertSame(repeated, RepeatedBeamedTriplets.apply(repeated, null, gray, w, h, meter));
        for (int y = 38; y <= 62; y++)
            Arrays.fill(gray, w*y + 201, w*y + 235, (byte) (Math.abs(y-50) < 3 ? 68 : 24));
        assertSame(score, RepeatedBeamedTriplets.apply(score, null, gray, w, h, meter));
        for (int y = 38; y <= 62; y++) Arrays.fill(gray, w*y, w*y + w, (byte) 24);
        assertSame(score, RepeatedBeamedTriplets.apply(score, null, gray, w, h, meter));
    }

    @Test public void isolatedSixAfterFourKeepsTheFirstBeatStraight() {
        var notes = new ArrayList<ScoreNoteEvent>();
        int w = 420, h = 164;
        byte[] gray = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < 10; i++) {
            int x = i < 4 ? 18 + i * 48 : 220 + (i - 4) * 34;
            notes.add(new ScoreNoteEvent(0, x / (float) w, 3, 0, 1, 44f/h, false, 0,
                    i == 4 ? 0 : 2, 2, i == 4 ? 1 : 0, 1, 0, 0, 30).withStemDirection(-1));
            if (i == 3 || i == 9) continue;
            for (int y = 104; y <= 128; y++)
                Arrays.fill(gray, w*y + x - 11, w*y + x - 11 + (i < 4 ? 48 : 34),
                        (byte) (Math.abs(y-116) < 3 ? 255 : 24));
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                notes, 1, List.of(), List.of());
        var meter = new ScoreMeterChange(0, 2, 4);
        var fixed = RepeatedBeamedTriplets.apply(score, null, gray, w, h, meter);
        assertEquals(notes.subList(0, 4), fixed.notes().subList(0, 4));
        assertEquals(6, fixed.notes().stream().filter(n -> n.beamCount()==2 && n.tupletDivisor()==3).count());
        for (int y = 104; y <= 128; y++) Arrays.fill(gray, w*y + 209, w*y + 243, (byte) 255);
        assertSame(score, RepeatedBeamedTriplets.apply(score, null, gray, w, h, meter));
    }

}
