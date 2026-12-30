// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class FusedCompoundBeamTest {
    private static final int W = 1200, H = 280;
    private final byte[] paper = new byte[W * H];
    private final byte[] labels = new byte[W * H];
    private final List<ScoreNoteEvent> heads = new ArrayList<>();
    private final List<MeasureRegion> bars = new ArrayList<>();

    private void rect(byte[] raster, int x, int y, int width, int height, int value) {
        for (int j = y; j < y + height; j++)
            Arrays.fill(raster, j * W + x, j * W + x + width, (byte) value);
    }

    private void head(int bar, int x, int y, int staff, int stem) {
        rect(labels, x - 6, y - 5, 13, 11, OmrMeasurePostProcessor.NOTEHEAD);
        heads.add(new ScoreNoteEvent(bar, (x - 400 * bar) / 400f, 2, staff, 2, y / (float) H,
                false, 0, 1, 2, 0, 1, 0, 0, staff == 0 ? 30 : 18).withStemDirection(stem));
    }

    private ScorePageInterpretation sample(int thickness, boolean delayed, boolean ink) {
        Arrays.fill(paper, (byte) 255);
        for (int b = 0; b < 2; b++) {
            bars.add(new MeasureRegion(b / 3f, (b + 1) / 3f, 0, 1));
            for (int i = 0; i < 12; i++) {
                int x = 400 * b + 20 + 200 * (i / 6) + 30 * (i % 6);
                if (i % 6 == 0) rect(paper, x, 105, 153, thickness, 0);
                rect(paper, x, 75, 3, 36, 0);
                if (i % 2 == 0) head(b, x + 6, 45, 0, 1);
                head(b, x + 6, 75, 0, -1);
                if (i != 5) head(b, x + 6, 182, 1, -1);
            }
        }
        if (delayed) {
            bars.add(new MeasureRegion(2 / 3f, 1, 0, 1));
            for (int j = 0; j < 6; j++) {
                int x = 830 + j * 60;
                head(2, x, 75, 0, -1);
                if (j >= 3) head(2, x, 185, 1, -1);
                if (j == 0 || j == 2) {
                    head(2, x, j == 0 ? 205 : 185, 1, 0);
                    rect(labels, x - 7, 177, 15, 35, OmrMeasurePostProcessor.STEM_OR_REST);
                    if (ink) rect(paper, x - 4, 182, 9, j == 0 ? 27 : 16, 0);
                }
            }
        }
        return new ScorePageInterpretation(bars, heads, 0, List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private ScorePageInterpretation read(ScorePageInterpretation score) {
        return PairedPrintedTriplets.FusedSixteenths.apply(score, labels, paper, W, H, List.of(
                new PlayingTechniqueDetector.Staff(40, 80, 10, 0, 2),
                new PlayingTechniqueDetector.Staff(170, 210, 10, 1, 2)));
    }

    @Test public void sixShaftGroupsSeparateTheMelodyAndTheShorterNotes() {
        var score = read(sample(18, false, false));
        assertEquals(List.of(new ScoreMeterChange(0, 6, 8)), score.meterChanges());
        var plan = GrandStaffPulseClock.resolve(score);
        assertEquals(58, plan.size());
        for (var n : score.notes()) {
            int i = (int) (n.positionInMeasure() * 400);
            int slot = i / 200 * 6 + (i % 200 - 20) / 30;
            assertEquals(slot * .25, plan.get(n).onset(), 1e-6);
            boolean longValue = n.stemDirection() == 1 || n.staffIndex() == 1 && slot == 4;
            assertEquals(longValue ? .5 : .25, plan.get(n).duration(), 1e-6);
        }
    }

    @Test public void thinBeamsAndPrintedMetersAreRetained() {
        var score = sample(8, false, false);
        assertSame(score, read(score));
        var other = new FusedCompoundBeamTest();
        var metered = other.sample(18, false, false).withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        assertSame(metered, other.read(metered));
    }

    @Test public void aMissingShaftPreventsInference() {
        var score = sample(18, false, false);
        rect(paper, 480, 75, 3, 30, 255);
        assertSame(score, read(score));
    }

    @Test public void requireBothRestShapesBeforeReassigningTheEntrance() {
        var score = read(sample(18, true, true));
        assertEquals(List.of(1.0, .5), score.rests().stream().map(ScoreRestEvent::durationBeats).toList());
        assertEquals(67, score.notes().size());
        var other = new FusedCompoundBeamTest();
        assertTrue(other.read(other.sample(18, true, false)).rests().isEmpty());
    }

    @Test public void opposedOctaveMustAgreeWithTheFirstLedger() {
        Arrays.fill(paper, (byte) 255);
        var high = new ScoreNoteEvent(0, .5f, 5, 0, 2, 55f/H, false, 0, 1, 2, 0);
        var low = new ScoreNoteEvent(0, .5f, -3, 0, 2, 91f/H, false, 0, 2, 2, 0);
        assertFalse(PairedPrintedTriplets.FusedSixteenths.ledgerOctave(low, high, paper, W, H, 200, 10));
        rect(paper, 191, 89, 19, 3, 0);
        assertTrue(PairedPrintedTriplets.FusedSixteenths.ledgerOctave(low, high, paper, W, H, 200, 10));
        assertFalse(PairedPrintedTriplets.FusedSixteenths.ledgerOctave(
                low, high.withStaffStep(6), paper, W, H, 200, 10));
        var below = new ScoreNoteEvent(0, .5f, -4, 0, 2, 96f/H, false, 0, 2, 2, 0);
        var next = new ScoreNoteEvent(0, .5f, 4, 0, 2, 60f/H, false, 0, 1, 2, 0);
        assertTrue(PairedPrintedTriplets.FusedSixteenths.ledgerOctave(below, next, paper, W, H, 200, 10));
        rect(paper, 191, 98, 19, 3, 0);
        assertFalse(PairedPrintedTriplets.FusedSixteenths.ledgerOctave(below, next, paper, W, H, 200, 10));
        var ninth = new ScoreNoteEvent(0, .5f, -4, 0, 2, 100f/H, false, 0, 2, 2, 0);
        assertFalse(PairedPrintedTriplets.FusedSixteenths.ledgerOctave(ninth, next, paper, W, H, 200, 10));
    }
}
