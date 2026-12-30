// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class SustainedIntervalTest {
    private static final int W = 500, H = 320;
    private static final List<MeasureRegion> BARS = List.of(new MeasureRegion(0, 1, 0, 1));
    private static final List<SixteenthRestDetector.Staff> STAFFS =
            List.of(new SixteenthRestDetector.Staff(80, 160, 20, 1, 3));
    private static final ScoreNoteEvent BULB = new ScoreNoteEvent(0, .10f, 3, 1, 3,
            130f/H, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
    private static final ScoreRestEvent REST = new ScoreRestEvent(0, .10f, .45f, .1f, 1, 3, .5);

    private static ScoreNoteEvent note(int staff, float x, int step, int beams, int stem) {
        return new ScoreNoteEvent(0, x, step, staff, 3, (160 + (staff - 1) * 100 - step * 10f)/H,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 2 : 0)
                .withBeamAndStem(beams, stem);
    }

    private static List<ScoreNoteEvent> notes() {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(0, .16f, 6, 0, -1));
        notes.add(note(1, .16f, 6, 0, 1));
        notes.add(note(1, .16f, -2, 0, 1));
        for (float x : new float[]{.16f, .34f, .60f, .80f}) notes.add(note(2, x, 4, 1, 1));
        for (float x : new float[]{.34f, .47f, .60f, .80f}) {
            for (int step : new int[]{1, 3}) notes.add(note(1, x, step, x < .6f ? 2 : 1, -1));
        }
        return notes;
    }

    private static byte[] ink() {
        byte[] page = new byte[W * H];
        Arrays.fill(page, (byte) 255);
        for (int i = -3; i < 32; i++) {
            int row = (130 + i) * W, tail = row + 68 - Math.round(.4f * i);
            Arrays.fill(page, tail - 2, tail + 3, (byte) 0);
            if (i < 5) Arrays.fill(page, row + 46, row + 55, (byte) 0);
            if (i >= 4 && i < 10) Arrays.fill(page, row + 51, tail, (byte) 0);
        }
        return page;
    }

    @Test public void restNeedsBothPlanesAndNoShaft() {
        var ns = notes();
        ns.add(BULB);
        var found = PrintedEighthRestRecovery.exchanges(ns, List.of(), BARS, STAFFS, ink(), ink(), W, H);
        assertEquals(1, found.size());
        assertSame(BULB, found.get(0).alias());
        assertEquals(.5, found.get(0).rest().durationBeats(), 0);
        byte[] shaft = ink(), broken = ink();
        for (int y = 90; y < 130; y++) shaft[y * W + 56] = 0;
        Arrays.fill(broken, 143 * W, 170 * W, (byte) 255);
        for (var invalid : List.of(shaft, broken)) {
            assertTrue(PrintedEighthRestRecovery.exchanges(ns, List.of(), BARS, STAFFS,
                    invalid, ink(), W, H).isEmpty());
            assertTrue(PrintedEighthRestRecovery.exchanges(ns, List.of(), BARS, STAFFS,
                    ink(), invalid, W, H).isEmpty());
        }
        assertTrue(PrintedEighthRestRecovery.exchanges(ns, List.of(REST), BARS, STAFFS,
                ink(), ink(), W, H).isEmpty());
    }

    private static GrandStaffPulseClock.Placement placement(List<ScoreNoteEvent> ns, int index,
            List<ScoreMeterChange> meter) {
        var page = new ScorePageInterpretation(BARS, ns, 0, List.of(), List.of(), meter, List.of(REST));
        return GrandStaffPulseClock.resolve(page).get(ns.get(index));
    }

    @Test public void restDelaysOnlyTheMovingVoice() {
        var ns = notes();
        assertEquals(0, placement(ns, 1, List.of()).onset(), 0);
        assertEquals(.5, placement(ns, 7, List.of()).onset(), 0);
        assertEquals(.75, placement(ns, 9, List.of()).onset(), 0);
        assertEquals(.5, placement(ns, 11, List.of()).duration(), 0);
        assertEquals(1.5, placement(ns, 13, List.of()).onset(), 0);
        assertNull(placement(ns, 7, List.of(new ScoreMeterChange(0, 3, 4))));
        ns.set(4, note(2, .43f, 4, 1, 1));
        assertNull(placement(ns, 7, List.of()));
    }

    @Test public void recoveryBeforeQuarterNeedsDetachedBulbAndTailInBothPlanes() {
        var upper = new ScoreNoteEvent(0, .09f, 3, 0, 1, 106f/H, false, 0, 1, 2, 0).withStemDirection(1);
        var lower = new ScoreNoteEvent(0, .09f, 1, 0, 1, 118f/H, false, 0, 1, 2, 0).withStemDirection(1);
        var chord = List.of(upper, lower);
        var bars = List.of(new MeasureRegion(110f/W, 206f/W, 52f/H, 148f/H));
        var quarter = new ScoreRestEvent(0, 60f/96, 100f/H, 36f/H, 0, 1, 1);
        var staff = List.of(new SixteenthRestDetector.Staff(76, 124, 12, 0, 1));
        var page = new byte[W*H];
        Arrays.fill(page, (byte)255);
        for (int y = 93; y <= 97; y++) Arrays.fill(page, y*W+144, y*W+154, (byte)25);
        var broken = page.clone();
        for (int y = 98; y <= 109; y++) {
            int x = 150 + Math.round(2.64f - .35f * (y-100));
            Arrays.fill(page, y*W+x-1, y*W+x+2, (byte)25);
        }
        var recovered = PrintedEighthRestRecovery.exchanges(chord, List.of(quarter), bars, staff,
                page, page.clone(), W, H);
        assertEquals(1, recovered.size());
        var rest = recovered.get(0).rest();
        assertEquals(.5, rest.durationBeats(), 0);
        assertEquals(40f/96, rest.positionInMeasure(), .025);
        assertTrue(PrintedEighthRestRecovery.exchanges(chord, List.of(quarter, rest), bars, staff,
                page, page.clone(), W, H).isEmpty());
        assertTrue(PrintedEighthRestRecovery.exchanges(chord, List.of(quarter), bars, staff,
                page, broken, W, H).isEmpty());
        assertTrue(PrintedEighthRestRecovery.exchanges(chord, List.of(quarter), bars, staff,
                broken, page, W, H).isEmpty());
        assertTrue(PrintedEighthRestRecovery.exchanges(List.of(upper), List.of(quarter), bars, staff,
                page, page.clone(), W, H).isEmpty());
    }
}
