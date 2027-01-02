// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class SharedPianoBeatTest {
    private static ScoreNoteEvent note(int hand, float x, int step, int beams, int dots, int stem, boolean tie) {
        return new ScoreNoteEvent(0, x, step, hand, 2, hand == 0 ? .3f : .7f, tie,
                dots, beams, 2, beams == 0 ? 1 : 0, 1, 0, 0, hand == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static final int W = 320, H = 260;
    private static List<ScoreNoteEvent> dyads(boolean erase, boolean moving, boolean ambiguous) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var heads = new ArrayList<CrossStaffBeamDetector.Head>();
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 245);
        for (int x : new int[] {50, 230}) {
            notes.add(note(0, x / (float) W, 0, x == 50 ? 1 : 2, 0, 1, false));
            heads.add(new CrossStaffBeamDetector.Head(x, 72, 16));
            notes.add(note(1, x / (float) W, 7, 0, 0, 1, false));
            heads.add(new CrossStaffBeamDetector.Head(x, 154, 16));
            for (int y = 30; y < 155; y++) ink[y * W + x + 9] = 15;
        }
        if (ambiguous) {
            notes.add(notes.get(1));
            heads.add(heads.get(1));
        }
        for (int x = 65; x <= 245; x += 45) {
            notes.add(note(1, x / (float) W, 1, moving ? 3 : 0, 0, -1, false));
            heads.add(new CrossStaffBeamDetector.Head(x, 202, 16));
        }
        var raw = ink.clone();
        if (erase) for (int y = 94; y < 120; y++) raw[y * W + 59] = (byte) 245;
        CrossStaffBeamDetector.restoreCrossedUpperDottedDyads(notes, heads, ink, raw, W, H);
        return notes;
    }

    @Test public void sharedStemsRetainPitchAndBothPrintedDurations() {
        var n = dyads(false, true, false);
        for (int i : new int[] {1, 3}) {
            assertEquals(0, n.get(i).staffIndex());
            assertEquals(25, n.get(i).diatonicPitchIdentity());
            assertEquals(.7f, n.get(i).pageY(), 0);
            assertEquals(n.get(i - 1).beamCount(), n.get(i).beamCount());
        }
        assertEquals(1, n.get(4).staffIndex());
    }

    @Test public void ambiguousHeadsMissingShaftOrInactiveBassKeepTheirStaff() {
        for (var n : List.of(dyads(true, true, false), dyads(false, false, false), dyads(false, true, true))) {
            assertEquals(1, n.get(1).staffIndex());
            assertEquals(1, n.get(3).staffIndex());
        }
    }

    private static ScorePageInterpretation beats(boolean displaced, boolean tied, boolean conflict) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(0, .04f, 4, 3, 0, -1, false));
        notes.add(note(0, .10f, 3, 1, 1, -1, false));
        notes.add(note(0, .31f, 3, 1, 0, -1, tied));
        notes.add(note(0, .42f, 3, 1, 0, -1, false));
        notes.add(note(0, .52f, 3, 0, 0, -1, true));
        notes.add(note(0, .68f, 3, 1, 0, -1, false));
        notes.add(note(0, .78f, conflict ? 2 : 3, 2, 0, -1, true));
        for (int i = 1; i < 4; i++) notes.add(note(0, .78f + i * .06f, 4, 2, 0, -1, false));
        for (float pos : new float[] {.04f, .31f, displaced ? .6f : .52f, .78f})
            notes.add(note(1, pos, 1, 0, 0, 1, false));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes, 0,
                List.of(), List.of(), List.of(), List.of());
    }

    @Test public void independentlyAlignedBeatsProtectTiedValuesAndLaterSubdivisions() {
        var page = beats(false, true, false);
        var placements = GrandStaffPulseClock.resolve(page);
        double[] lengths = {.125, .875, .5, .5, 2.0 / 3, 1.0 / 3, .25, .25, .25, .25};
        double t = 0;
        for (int i = 0; i < lengths.length; i++) {
            var p = placements.get(page.notes().get(i));
            assertNotNull(p);
            assertEquals(t, p.onset(), .00001);
            assertEquals(lengths[i], p.duration(), .00001);
            t += lengths[i];
        }
        assertEquals(4, t, .00001);
    }

    @Test public void oneWrongBoundaryRejectsTheWholeProposal() {
        for (var page : List.of(beats(true, true, false), beats(false, false, false), beats(false, true, true)))
            assertNull(GrandStaffPulseClock.resolve(page).get(page.notes().get(0)));
    }

    private static ScoreNoteEvent pulse(int hand, float x, int stem, int beam, float beats,
            int dots, boolean marked, float lead, float end) {
        return new ScoreNoteEvent(0, x, 1, hand, 2, hand == 0 ? .3f : .7f, false,
                dots, beam, 2, beats, marked ? 3 : 1, end, 0, hand == 0 ? 30 : 18, false,
                lead, false, 0, 0, marked ? 2 : 1, stem, ScoreNoteEvent.Kind.PITCHED,
                ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScorePageInterpretation partialTriplets(boolean sustained, float shift, boolean explicit) {
        var bars = List.of(new MeasureRegion(0, .5f, 0, 1), new MeasureRegion(.5f, .75f, 0, 1),
                new MeasureRegion(.75f, 1, 0, 1));
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        rests.add(new ScoreRestEvent(0, .03f, .7f, .03f, 1, 2, 1.0 / 3));
        notes.add(pulse(1, .13f, 1, 1, 0, 0, true, 1f / 3, 0));
        notes.add(pulse(1, .23f, 1, 1, 0, 0, true, 0, 0));
        if (sustained) {
            notes.add(pulse(1, .33f, -1, 0, 1, 0, false, 0, 0));
            notes.add(pulse(1, .49f + shift, 1, 1, 0, 0, false, 0, 0));
            notes.add(pulse(1, .59f, -1, 0, 1, 0, true, 0, 0));
            notes.add(pulse(1, .79f, 1, 1, 0, 0, true, 0, 0));
            rests.add(new ScoreRestEvent(0, .03f, .3f, .03f, 0, 2, .5));
            notes.add(pulse(0, .06f, 1, 0, 1, 1, false, 0, 0));
            notes.add(pulse(0, .48f, 1, 0, 1, 0, false, 0, 0));
            notes.add(pulse(0, .76f, 1, 1, 0, 0, false, 0, 0));
            for (int step : new int[] {0, 2}) {
                notes.add(pulse(0, .13f, -1, 0, 1, 0, false, 0, 0).withStaffStep(step));
                notes.add(pulse(0, .33f, -1, 0, 2, 0, false, 0, 0).withStaffStep(step));
            }
        } else {
            notes.add(pulse(1, .33f, -1, 1, 0, 0, false, 0, 0));
            notes.add(pulse(1, .43f + shift, -1, 1, 0, 0, false, 0, 0));
            notes.add(pulse(1, .53f, -1, 1, 0, 0, false, 0, 2));
            rests.add(new ScoreRestEvent(0, .63f, .7f, .03f, 1, 2, 2));
            rests.add(new ScoreRestEvent(0, .03f, .3f, .03f, 0, 2, 2));
            notes.add(pulse(0, .63f, 1, 0, 1, 0, false, 2, 0));
            notes.add(pulse(0, .85f, 1, 0, 1, 0, false, 0, 0));
        }
        var meters = new ArrayList<ScoreMeterChange>();
        if (explicit) meters.add(new ScoreMeterChange(0, 4, 4));
        meters.add(new ScoreMeterChange(1, 2, 4));
        meters.add(new ScoreMeterChange(2, 3, 4));
        var score = new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(), meters, rests);
        return GrandStaffPulseClock.reconcile(score, 0, new ScoreMeterChange(0, 4, 4));
    }

    @Test public void alignedTripletsKeepTheMelodyIndependentOfTheInnerRest() {
        var page = partialTriplets(true, 0, false);
        assertEquals(new ScoreMeterChange(0, 3, 4), page.meterChanges().get(0));
        assertEquals(1.0 / 3, page.rests().get(1).durationBeats(), .00001);
        assertEquals(3, page.notes().get(2).tupletDivisor());
        assertEquals(3, page.notes().get(9).tupletDivisor());
        assertEquals(1.5, GrandStaffPulseClock.resolve(page).get(page.notes().get(7)).onset(), .00001);
    }

    @Test public void handOffAtHalfRestCompletesJustTheMissingBeat() {
        var page = partialTriplets(false, 0, false);
        for (int i = 0; i < 5; i++) assertEquals(3, page.notes().get(i).tupletDivisor());
        assertEquals(1, page.notes().get(5).tupletDivisor());
        assertEquals(2, page.meterChanges().size());
    }

    @Test public void brokenSpacingAndConflictingPrintedMeterPreventExtension() {
        for (boolean sustained : new boolean[] {true, false})
            assertEquals(1, partialTriplets(sustained, .09f, false).notes().get(2).tupletDivisor());
        assertEquals(1, partialTriplets(true, 0, true).notes().get(2).tupletDivisor());
    }

    private static ScorePageInterpretation parallel(boolean differentPitch, float displacement) {
        var notes = new ArrayList<ScoreNoteEvent>();
        float[] x = {.06f, .18f, .30f, .42f, .54f, .78f};
        int[] step = {-1, 0, 1, 0, -1, -4};
        for (int i = 0; i < x.length; i++) {
            notes.add(note(1, x[i], step[i] + (differentPitch && i == 2 ? 1 : 0), i < 4 ? 1 : 0, 0, -1, false));
            notes.add(note(0, x[i], step[i] + 2, i < 5 ? 1 : 0, 0, -1, false));
            if (i == 0 || i == 2 || i >= 4) {
                notes.add(note(1, x[i], 4, 0, 0, 1, false));
                for (int pitch : new int[] {1, 8})
                    notes.add(note(0, x[i] + displacement, pitch, i == 2 ? 0 : 1, 0, 1, false));
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes, 0,
                List.of(), List.of(), List.of(new ScoreMeterChange(0, 4, 4)), List.of());
    }

    @Test public void parallelOctavesConfirmAnIsolatedShortValueAndOffsetChords() {
        var page = parallel(false, .03f);
        var map = GrandStaffPulseClock.resolve(page);
        for (var n : page.notes()) {
            if (n.staffIndex() != 0 || n.positionInMeasure() < .53f) continue;
            var p = map.get(n);
            assertNotNull(p);
            assertEquals(n.positionInMeasure() > .7f ? 3 : 2, p.onset(), .0001);
            assertEquals(1, p.duration(), .0001);
        }
        var mismatch = parallel(true, .03f);
        var partial = GrandStaffPulseClock.resolve(mismatch);
        for (var n : mismatch.notes())
            if (n.staffIndex() == 0 && n.stemDirection() == -1 && n.positionInMeasure() == .54f)
                assertNull(partial.get(n));
    }

    private static boolean sharedQuarter(byte[] image, byte[] raw, int direction) throws Exception {
        Class<?> owner = OmrScoreInterpreter.class;
        Class<?> head = Class.forName(owner.getName() + "$Component");
        Class<?> detected = Class.forName(owner.getName() + "$DetectedNote");
        var component = head.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        var printed = detected.getDeclaredConstructor(ScoreNoteEvent.class, head, float.class);
        component.setAccessible(true);
        printed.setAccessible(true);
        var notes = new ArrayList<ScoreNoteEvent>();
        var heads = new ArrayList<Object>();
        for (int i = 0; i < 6; i++) {
            int x = i < 2 ? 150 : 20 + 25 * (i - 2);
            int y = i == 1 ? 70 : 120;
            var n = note(0, x / 200f, i == 1 ? 6 : 1, 0, 0, i == 0 ? 0 : i == 1 ? direction :
                    i % 2 == 0 ? -1 : 1, false);
            notes.add(n);
            var h = component.newInstance(155, x - 10, x + 10, y - 8, y + 8, (float) x, (float) y);
            heads.add(printed.newInstance(n, h, 18f));
        }
        var method = FloatingTremoloPairs.class.getDeclaredMethod("sharedChordQuarter", List.class, List.class, int.class,
                byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, notes, heads, 0, image, raw, 200, 200);
    }

    @Test public void sharedQuarterNeedsTwoBareShaftsAndAConsistentChord() throws Exception {
        var gray = new byte[200 * 200];
        java.util.Arrays.fill(gray, (byte) 245);
        for (int y = 17; y <= 120; y++) gray[y * 200 + 160] = 0;
        var upOnly = gray.clone();
        for (int y = 120; y <= 173; y++) gray[y * 200 + 140] = 0;
        assertTrue(sharedQuarter(gray, gray.clone(), 1));
        assertFalse(sharedQuarter(gray, upOnly, 1));
        assertFalse(sharedQuarter(upOnly, gray, 1));
        assertFalse(sharedQuarter(gray, gray.clone(), -1));
        assertFalse(sharedQuarter(gray, gray, 1));
    }

    private static ScorePageInterpretation balance(boolean pair, boolean consistent) {
        var bars = List.of(new MeasureRegion(0, .5f, 0, 1), new MeasureRegion(.5f, 1, 0, 1));
        var notes = new ArrayList<ScoreNoteEvent>();
        if (pair) {
            for (int staff : new int[] {0, 1}) for (int beat : new int[] {0, 2}) {
                float x = beat == 0 ? .34f : .72f;
                if (!consistent && staff == 1) x -= .1f;
                for (int step : new int[] {1, 3, 5})
                    notes.add(pulse(staff, x, 1, 0, 2, 0, false,
                            staff == 0 && beat == 0 ? .5f : 0, 0).withStaffStep(step));
            }
        } else {
            for (int i = 0; i < 5; i++) {
                float x = .42f + .12f * i;
                if (!consistent && i == 2) x += .08f;
                notes.add(new ScoreNoteEvent(0, x, i, 0, 1, .3f, false, 0, i == 4 ? 0 : 1, 2,
                        i == 4 ? 1 : 0, 1, 0, 0, 30, false, i == 0 ? .25f : 0, false, 0, 0, 1, 1,
                        ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL));
            }
        }
        var rest = new ScoreRestEvent(0, pair ? .1f : .3f, .3f, .1f, 0, pair ? 2 : 1, pair ? .5 : .25);
        var page = new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(), List.of(), List.of(rest));
        return GrandStaffPulseClock.reconcile(page, 0, new ScoreMeterChange(0, 4, 4));
    }

    @Test public void twoCompleteHandsExcludeAnExtraOpeningRest() {
        var page = balance(true, true);
        assertTrue(page.rests().isEmpty());
        for (var n : page.notes()) assertEquals(0, n.leadingRestBeats(), 0);
        assertEquals(1, balance(true, false).rests().size());
    }

    @Test public void onlyEvenSubdivisionsJustifyRepairingTheOpeningRest() {
        var page = balance(false, true);
        assertEquals(1, page.rests().get(0).durationBeats(), 0);
        assertEquals(1, page.notes().get(0).leadingRestBeats(), 0);
        assertEquals(.25, balance(false, false).rests().get(0).durationBeats(), 0);
    }

    @Test public void onlyTiesInBothHandsAnchorAClosingHalfChord() {
        for (boolean complete : new boolean[] {true, false}) {
            var bars = List.of(new MeasureRegion(0, .5f, 0, 1), new MeasureRegion(.5f, 1, 0, 1));
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int staff = 0; staff < 2; staff++) {
                for (int step = 0; step < 3; step++)
                    notes.add(pulse(staff, .61f, -1, 0, 2, 0, false, 0, 0).withStaffStep(step));
                notes.add(new ScoreNoteEvent(1, .1f, 1, staff, 2, .3f, staff == 0 || complete, 0, 0, 2,
                        2, 1, 0, 0, staff == 0 ? 30 : 18, false, 0, false, 0, 0, 1, -1,
                        ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL));
            }
            var page = new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(), List.of(), List.of());
            var result = GrandStaffPulseClock.resolve(page);
            if (complete) assertEquals(2, result.get(notes.get(0)).onset(), 0);
            else assertNull(result.get(notes.get(0)));
        }
    }
}
