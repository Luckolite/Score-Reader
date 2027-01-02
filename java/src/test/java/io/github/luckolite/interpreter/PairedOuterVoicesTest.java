// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class PairedOuterVoicesTest {
    private static ScoreNoteEvent note(float x, int staff, int direction, int beams, int dots) {
        return note(0, x, staff, direction, beams, dots);
    }

    private static ScoreNoteEvent note(int bar, float x, int staff, int direction, int beams, int dots) {
        return new ScoreNoteEvent(bar, x, direction * 3, staff, 2, staff == 0 ? .3f : .7f, false, dots,
                beams, 0, beams == 0 ? 1 : 0, 1, 0, 0, staff == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, direction, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static List<ScoreNoteEvent> voices() {
        var values = new ArrayList<ScoreNoteEvent>();
        for (int staff = 0; staff < 2; staff++) {
            int stem = staff == 0 ? 1 : -1;
            values.add(note(.02f, staff, stem, 1, 1));
            values.add(note(.203f, staff, stem, 2, 0));
            values.add(note(.264f, staff, stem, 1, 1));
            values.add(note(.447f, staff, stem, 2, 0));
            values.add(note(.508f, staff, stem, 0, 0));
            values.add(note(.752f, staff, stem, 0, 0));
            for (int slot = 0; slot < 16; slot += slot % 4 < 2 ? 1 : 2) {
                int beams = slot % 4 < 2 ? 2 : 1;
                if (staff == 1 && slot == 1) beams = 1;
                values.add(note(.02f + .061f * slot, staff, -stem, beams, 0));
            }
        }
        return values;
    }

    private static IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement> plan(
            List<ScoreNoteEvent> row) throws ReflectiveOperationException {
        var method = GrandStaffPulseClock.class.getDeclaredMethod("pairedOuterVoices", List.class, java.util.Map.class);
        method.setAccessible(true);
        var result = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        method.invoke(null, row, result);
        return result;
    }

    @Test
    public void pairedAnchorsAndClearWidthsRepairOneBrokenSixteenth() throws ReflectiveOperationException {
        var row = voices();
        var result = plan(row);
        assertEquals(row.size(), result.size());
        assertEquals(.25, result.get(row.get(25)).onset(), 0);
        assertEquals(.25, result.get(row.get(25)).duration(), 0);
        assertEquals(0.75, result.get(row.get(0)).duration(), 0);
    }

    @Test
    public void missingOrMismatchedWitnessCannotSetAnyPlacement() throws ReflectiveOperationException {
        var row = voices();
        row.set(18, note(.02f, 1, -1, 0, 1));
        assertTrue(plan(row).isEmpty());
        row = voices();
        row.set(25, note(.20f, 1, 1, 2, 0));
        assertTrue(plan(row).isEmpty());
        row = voices();
        row.remove(0);
        assertTrue(plan(row).isEmpty());
    }

    private static ScorePageInterpretation clipped(float right) {
        var row = voices();
        for (int hand = 0; hand < 2; hand++) {
            int stem = hand == 0 ? 1 : -1;
            row.add(note(1, .11f, hand, stem, 2, 0));
            row.add(note(1, .32f, hand, stem, 2, 1));
            row.add(note(1, .74f, hand, stem, hand, 0));
            row.add(note(1, .12f, hand, -stem, 1, 0));
            row.add(note(1, .51f, hand, -stem, 1, 0));
            row.add(note(1, hand == 0 ? .76f : .86f, hand, -stem, 1, 0));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .7f, .1f, .9f),
                new MeasureRegion(.71f, right, .1f, .9f)), row, 0, List.of(),
                List.of(), List.of(), List.of()).withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
    }

    @Test public void clippedEndingPreservesFourIndependentVoicesWithoutStretchingThePrefix() {
        var page = clipped(.99f);
        var plan = GrandStaffPulseClock.resolve(page);
        double[] starts = {0, .25, 1, 0, .5, 1}, lengths = {.25, .75, 1, .5, .5, .5};
        for (int i = 0; i < 12; i++) {
            var placement = plan.get(page.notes().get(36 + i));
            assertEquals(starts[i % 6], placement.onset(), 0);
            assertEquals(lengths[i % 6], placement.duration(), 0);
        }
        assertArrayEquals(new int[0], RecognitionReview.suspectMeasures(page, new ScoreMeterChange(0, 4, 4)));
        assertTrue(GrandStaffPulseClock.croppedAttacks(clipped(.92f)).isEmpty());
    }

    @Test public void ledgerWingsNeedBothPlanesAndSymbolEvidence() throws Exception {
        int w = 180, h = 300;
        var staff = new OmrScoreInterpreter.Staff(50, 170, 30);
        staff.count = 2;
        staff.index = 1;
        var c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = c.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(525, 77, 103, 213, 241, 90f, 227f);
        var step = LedgerPitchCorrection.class.getDeclaredMethod("compressedBassStep", byte[].class,
                byte[].class, byte[].class, int.class, int.class, c, OmrScoreInterpreter.Staff.class, int.class);
        step.setAccessible(true);
        byte[] ink = new byte[w*h], labels = new byte[w*h];
        java.util.Arrays.fill(ink, (byte) 245);
        var blank = ink.clone();
        for (int y : new int[]{192, 214}) {
            java.util.Arrays.fill(ink, y*w+71, y*w+110, (byte) 0);
            java.util.Arrays.fill(labels, y*w+71, y*w+110, OmrMeasurePostProcessor.SYMBOL);
        }
        assertEquals(-5, step.invoke(null, labels, ink, ink, w, h, head, staff, -4));
        assertEquals(-4, step.invoke(null, labels, ink, blank, w, h, head, staff, -4));
        assertEquals(-4, step.invoke(null, new byte[w*h], ink, ink, w, h, head, staff, -4));
    }

    @Test public void edgePairNeedsBothStemsAndTwoBeams() {
        var page = clipped(.99f);
        var staffs = List.of(new PlayingTechniqueDetector.Staff(60, 140, 20, 0, 2),
                new PlayingTechniqueDetector.Staff(240, 320, 20, 1, 2));
        int w = 600, h = 440;
        byte[] labels = new byte[w*h], ink = new byte[w*h];
        java.util.Arrays.fill(ink, (byte) 255);
        for (int y : new int[]{100, 280}) {
            for (int j = y-8; j <= y+8; j++)
                java.util.Arrays.fill(labels, j*w+590, j*w+600, OmrMeasurePostProcessor.NOTEHEAD);
            for (int j = y+10; j <= y+77; j++) {
                labels[j*w+587] = OmrMeasurePostProcessor.STEM_OR_REST;
                ink[j*w+587] = 0;
            }
            for (int j = y-26; j <= y+6; j++) ink[j*w+568] = 0;
            for (int j = y-10; j <= y+1; j++) ink[j*w+575] = 0;
            for (int z : new int[]{60, 74})
                for (int j = y+z; j < y+z+8; j++)
                    java.util.Arrays.fill(ink, j*w+576, j*w+587, (byte) 0);
        }
        var fixed = GrandStaffPulseClock.clippedPair(page, labels, ink, w, h, staffs);
        assertEquals(50, fixed.notes().size());
        var plan = GrandStaffPulseClock.croppedAttacks(fixed);
        assertEquals(14, plan.size());
        assertEquals(1.5, plan.get(fixed.notes().get(49)).onset(), 0);
        assertSame(fixed, GrandStaffPulseClock.clippedPair(fixed, labels, ink, w, h, staffs));
        byte[] noStem = labels.clone();
        for (int j = 290; j <= 357; j++) noStem[j*w+587] = 0;
        assertSame(page, GrandStaffPulseClock.clippedPair(page, noStem, ink, w, h, staffs));
        for (int j = 160; j < 168; j++) java.util.Arrays.fill(ink, j*w+576, j*w+587, (byte) 255);
        assertSame(page, GrandStaffPulseClock.clippedPair(page, labels, ink, w, h, staffs));
    }
}
