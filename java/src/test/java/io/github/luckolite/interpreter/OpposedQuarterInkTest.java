// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import java.util.ArrayList;
import java.util.Optional;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpposedQuarterInkTest {
    private static final int W = 144, H = 144, X = 72, Y = 60;

    private static void band(byte[] ink, int left, int right, int from, int to) {
        for (int dy = from; dy <= to; dy++)
            Arrays.fill(ink, (Y + dy) * W + X + left, (Y + dy) * W + X + right + 1, (byte) 45);
    }

    private static byte[] glyph(boolean cap, boolean foot) {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = -30; y <= 50; y += 20) band(ink, -50, 50, y - 1, y + 1);
        if (cap) band(ink, -1, 2, -18, -5);
        band(ink, -6, 7, -5, 1);
        band(ink, -8, 2, 2, 8);
        band(ink, -2, 1, 9, 17);
        if (foot) band(ink, -11, 6, 18, 25);
        return ink;
    }

    private static boolean proves(byte[] gray, byte[] raw, int y) {
        return LedgerPitchCorrection.opposedQuarterInk(gray, raw, W, H, X, y, 20);
    }

    @Test public void eitherLobeCanBeMistakenForAHead() {
        var gray = glyph(true, true);
        assertTrue(proves(gray, gray.clone(), Y));
        assertTrue(proves(gray, gray.clone(), Y + 21));
    }

    @Test public void bothPlanesNeedCapAndFoot() {
        var gray = glyph(true, true);
        assertFalse(proves(gray, glyph(false, true), Y));
        assertFalse(proves(glyph(true, false), gray, Y));
        assertFalse(proves(gray, gray, Y));
        assertFalse(proves(gray, gray.clone(), 4));
    }

    @Test public void ordinaryStemAndSolidHeadAreNotARest() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        band(ink, 8, 10, -48, 0);
        band(ink, -9, 10, -6, 6);
        assertFalse(proves(ink, ink.clone(), Y));
    }

    private static ScoreNoteEvent tone(int x, int y, int step, int beams, int stem) {
        return new ScoreNoteEvent(0, x / 500f, step, 0, 2, y / 400f, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0, 1, 0, 0, 30, false,
                0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL, 0, null);
    }

    private static void stamp(byte[] image, int x, int y) {
        var sample = glyph(true, true);
        for (int dy = -30; dy <= 35; dy++)
            System.arraycopy(sample, (Y + dy) * W + X - 34, image, (y + dy) * 500 + x - 34, 69);
    }

    @Test public void restsAndPartialBeamCloseTwoIndependentVoices() {
        var image = new byte[500 * 400];
        Arrays.fill(image, (byte) 250);
        stamp(image, 55, 170);
        stamp(image, 406, 140);
        var notes = List.of(tone(55, 170, 4, 1, 1), tone(56, 110, 10, 0, 1),
                tone(165, 165, 4, 0, -1), tone(166, 110, 10, 1, 1), tone(206, 120, 9, 1, 1),
                tone(246, 130, 8, 1, 1), tone(305, 178, 3, 0, -1), tone(306, 130, 8, 0, 1),
                tone(406, 200, 1, 0, -1));
        var origins = new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        for (int i = 0; i < notes.size(); i++) origins.add(Optional.of(new ScoreBeamSource.Anchor(0, i)));
        var columns = List.of(new ScoreBeamSource.Column(List.of(origins.get(4).get())),
                new ScoreBeamSource.Column(List.of(origins.get(5).get())));
        var fragment = new ScoreBeamSource.Group("fragment", columns, List.of(1), List.of());
        var input = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                notes, 1, List.of(), List.of(), List.of(), List.of())
                .withBeamSource(new ScoreBeamSource(List.of(fragment), List.of(), origins));
        assertSame(input, RepeatedBeamedTriplets.restoreOpposedQuarterRests(input, null, image,
                image.clone(), 500, 400));
        for (int x = 175; x <= 259; x++) {
            int center = 55 + Math.round(.25f * (x - 177));
            for (int dy = -6; dy <= 6; dy++) image[(center + dy) * 500 + x] = 30;
        }
        var fixed = RepeatedBeamedTriplets.restoreOpposedQuarterRests(input, null, image,
                image.clone(), 500, 400);
        assertEquals(2, fixed.rests().size());
        assertEquals(8, fixed.notes().size());
        double[] starts = {0, 1, 1, 4.0 / 3, 5.0 / 3, 2, 2, 3};
        for (int i = 0; i < starts.length; i++)
            assertEquals(starts[i], ScoreNoteTiming.beatInMeasure(fixed.notes().get(i), fixed.notes(), 4), .001);
        assertEquals(3, fixed.beamSource().groups().get(0).columns().size());
    }

    private static ScoreNoteEvent pivotTone(int column, int staff, int duration, int stem) {
        return new ScoreNoteEvent(0, (column + .4f) / 12, 5, staff, 2, staff == 0 ? .2f : .7f,
                false, 0, duration == 0 ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration,
                1, 0, 0, staff == 0 ? 30 : 18, false, 0, false, 0, 0, 1, stem,
                ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL, 0, null);
    }

    @Test public void heldHeadNeedsBothDownbeatsAndAStemReversal() {
        var bar = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 12; i++)
            bar.add(pivotTone(i, 1, i == 6 ? 2 : 0, Integer.compare(i, 6)));
        var held = bar.get(6);
        bar.add(pivotTone(0, 0, 1, -1));
        bar.add(pivotTone(3, 0, 2, 1));
        bar.add(pivotTone(9, 0, 1, -1));
        assertEquals(2, ParallelTripletClock.find(held, bar, 4).onset(held, bar), .001);
        bar.add(pivotTone(6, 0, 0, 0));
        assertEquals(2, ScoreNoteTiming.beatInMeasure(held, bar, 4), .001);
        assertNull(ParallelTripletClock.find(held, bar, 3));
        bar.set(14, pivotTone(10, 0, 1, -1));
        assertNull(ParallelTripletClock.find(held, bar, 4));
        bar.set(14, pivotTone(9, 0, 1, -1));
        bar.set(7, pivotTone(7, 1, 0, -1));
        assertNull(ParallelTripletClock.find(held, bar, 4));
    }
}
