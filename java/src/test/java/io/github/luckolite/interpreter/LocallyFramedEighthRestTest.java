// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class LocallyFramedEighthRestTest {
    private static final int WIDTH = 480, HEIGHT = 280, TOP = 80, GAP = 18, BOTTOM = TOP + GAP * 4;
    private final byte[] labels = new byte[WIDTH * HEIGHT];
    private final byte[] gray = new byte[WIDTH * HEIGHT];
    private final List<MeasureRegion> measures = List.of(new MeasureRegion(0, 1, .2f, .95f));
    private final List<ScoreNoteEvent> notes = List.of(
            note(97, 4, 0), note(259, 5, 2), note(315, 6, 2), note(372, 7, 2));

    @Test
    public void recoversTheRestUnderTheLocallyProvedStaff() {
        draw();
        var rests = recover(gray.clone(), 8, notes);
        assertEquals(1, rests.size());
        assertEquals(.5, rests.get(0).durationBeats(), 0);
        assertEquals(178f / WIDTH, rests.get(0).positionInMeasure(), .012);
    }

    @Test
    public void requiresTheBodyOnTheOriginalPlane() {
        draw();
        byte[] original = gray.clone();
        for (int y = 101; y < 113; y++)
            Arrays.fill(original, y * WIDTH + 165, y * WIDTH + 190, (byte) 255);
        assertTrue(recover(original, 8, notes).isEmpty());
    }

    @Test
    public void requiresBothTheShiftedTrackAndTheSixteenthRun() {
        draw();
        assertTrue(recover(gray.clone(), 0, notes).isEmpty());
        assertTrue(recover(gray.clone(), 8, List.of(
                notes.get(0), note(259, 5, 1), notes.get(2), notes.get(3))).isEmpty());
    }

    private static ScoreNoteEvent note(int x, int step, int beams) {
        return new ScoreNoteEvent(0, x / (float) WIDTH, step, 0, 1,
                (BOTTOM - step * GAP * .5f) / HEIGHT, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0);
    }

    private List<ScoreRestEvent> recover(byte[] original, int shift, List<ScoreNoteEvent> voice) {
        var track = StaffPitchTrack.linear(WIDTH, BOTTOM + shift, GAP, 0);
        var staff = new SixteenthRestDetector.Staff(TOP + shift, BOTTOM + shift, GAP, 0, 1, track);
        return SixteenthRestDetector.recoverLocallyFramedEighths(
                List.of(), voice, measures, List.of(staff), labels, gray, original, WIDTH, HEIGHT);
    }

    private void draw() {
        Arrays.fill(gray, (byte) 255);
        for (int y = TOP; y <= BOTTOM; y += GAP)
            Arrays.fill(gray, y * WIDTH + 10, (y + 1) * WIDTH - 10, (byte) 0);
        for (int y = 108; y <= 133; y++) {
            int x = 185 - (y - 108) * 10 / 25;
            for (int dx = 0; dx < 3; dx++) ink(x + dx, y);
        }
        for (int y = 102; y <= 114; y++)
            for (int x = 168; x <= 186; x++) {
                int dx = x - 175, dy = y - 108;
                if (dx * dx * 36 + dy * dy * 49 <= 49 * 36
                        || (y >= 107 && y <= 111 && x >= 176)) ink(x, y);
            }
    }

    private void ink(int x, int y) {
        int index = y * WIDTH + x;
        gray[index] = 0;
        labels[index] = OmrMeasurePostProcessor.STEM_OR_REST;
    }

    @Test public void pickupNeedsInkInBothPlanesAndNoCompetingHead() {
        int LOWER_MIDDLE = 210, GAP = 20;
        byte[] labels = new byte[WIDTH * HEIGHT], gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        int[] from = {-9, -6, 4, 3, 2}, to = {10, 10, 8, 7, 6};
        for (int y = 0; y < 35; y++) {
            int band = y / 7;
            for (int x = from[band]; x <= to[band]; x++) {
                int p = (LOWER_MIDDLE - 17 + y) * WIDTH + 72 + x;
                labels[p] = OmrMeasurePostProcessor.STEM_OR_REST;
                gray[p] = 0;
            }
        }
        var staffs = List.of(
                new SixteenthRestDetector.Staff(70, 150, GAP, 0, 2),
                new SixteenthRestDetector.Staff(170, 250, GAP, 1, 2));
        var bars = List.of(new MeasureRegion(0, .25f, .1f, .95f),
                new MeasureRegion(.25f, .75f, .1f, .95f), new MeasureRegion(0, .5f, .1f, .95f));
        var n = new ScoreNoteEvent(0, .6f, 2, 0, 2, .3f, false, 0, 1, 0, 0);
        var raw = gray.clone();
        var actual = OmrScoreInterpreter.alignedPickupRest(List.of(), List.of(n), bars,
                staffs, labels, gray, raw, WIDTH, HEIGHT);
        assertEquals(1, actual.size());
        assertEquals(.5, actual.get(0).durationBeats(), 0);
        assertEquals(1, actual.get(0).staffIndex());
        assertTrue(OmrScoreInterpreter.alignedPickupRest(List.of(), List.of(n, n), bars,
                staffs, labels, gray, raw, WIDTH, HEIGHT).isEmpty());
        Arrays.fill(labels, LOWER_MIDDLE * WIDTH + 72, LOWER_MIDDLE * WIDTH + 76, (byte) OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(OmrScoreInterpreter.alignedPickupRest(List.of(), List.of(n), bars,
                staffs, labels, gray, raw, WIDTH, HEIGHT).isEmpty());
        Arrays.fill(labels, LOWER_MIDDLE * WIDTH + 72, LOWER_MIDDLE * WIDTH + 76, (byte) 0);
        Arrays.fill(raw, (byte) 255);
        assertTrue(OmrScoreInterpreter.alignedPickupRest(List.of(), List.of(n), bars,
                staffs, labels, gray, raw, WIDTH, HEIGHT).isEmpty());
    }

    @Test public void quarterPickupRequiresTwoMatchingRestContoursBelowTheAttack() {
        byte[] mask = new byte[WIDTH * HEIGHT], ink = new byte[mask.length];
        Arrays.fill(ink, (byte) 255);
        var staffs = List.of(new SixteenthRestDetector.Staff(70, 150, 20, 0, 2),
                new SixteenthRestDetector.Staff(170, 250, 20, 1, 2));
        var bars = List.of(new MeasureRegion(0, .25f, .1f, .95f),
                new MeasureRegion(.25f, .75f, .1f, .95f), new MeasureRegion(0, .5f, .1f, .95f));
        var attack = new ScoreNoteEvent(0, .6f, 10, 0, 2, .18f, false, 0, 0, 0, 1);
        int[] from = {-4, -1, -6, -10, -7}, to = {-2, 10, 5, 7, -4};
        for (int middle : new int[]{210, 110}) {
            for (int row = 0; row < 60; row++) {
                int band = row / 12;
                for (int x = from[band]; x <= to[band]; x++) {
                    int p = (middle - 30 + row) * WIDTH + 72 + x;
                    mask[p] = OmrMeasurePostProcessor.STEM_OR_REST;
                    ink[p] = 0;
                }
            }
            var rests = OmrScoreInterpreter.alignedPickupRest(List.of(), List.of(attack), bars,
                    staffs, mask, ink, ink.clone(), WIDTH, HEIGHT);
            if (middle == 210) assertTrue(rests.isEmpty());
            else assertEquals(1, rests.get(0).durationBeats(), 0);
        }
    }
    @Test public void interiorRestRequiresIndependentInkAndAnUnambiguousOpening() {
        draw();
        var voice=List.of(note(16,4,1),note(97,5,1),note(259,6,0),note(340,8,1));
        var recovered=recover(gray.clone(),0,voice);
        assertEquals(1,recovered.size());
        assertEquals(.5,recovered.get(0).durationBeats(),0);
        assertEquals(1,recover(gray.clone(),16,voice).size());
        assertTrue(recover(gray.clone(),21,voice).isEmpty());
        var absent=gray.clone();
        for(int j=100;j<135;j++) Arrays.fill(absent,j*WIDTH+160,j*WIDTH+195,(byte)250);
        assertTrue(recover(absent,0,voice).isEmpty());
        assertTrue(recover(gray.clone(),0,List.of(note(55,4,1),voice.get(1),voice.get(2),voice.get(3))).isEmpty());
        assertTrue(recover(gray.clone(),0,List.of(voice.get(0),voice.get(1),voice.get(2),note(340,8,0))).isEmpty());
        assertTrue(recover(gray.clone(),0,List.of(voice.get(0),voice.get(1).withBoundaryTies(1),
                voice.get(2),voice.get(3))).isEmpty());
    }

    @Test public void verifiesAnInteriorRestBetweenTwoChordAttacks() {
        draw();
        var notes = List.of(note(97, 8, 1), note(97, 3, 1), note(97, -1, 1),
                note(259, 7, 0), note(260, 4, 0));
        var recovered = recover(gray.clone(), 0, notes);
        assertEquals(1, recovered.size());
        assertEquals(.5, recovered.get(0).durationBeats(), 0);
        byte[] absent = gray.clone();
        for (int y = 100; y < 135; y++)
            Arrays.fill(absent, y * WIDTH + 160, y * WIDTH + 195, (byte) 255);
        assertTrue(recover(absent, 0, notes).isEmpty());
        assertTrue(recover(gray.clone(), 0, List.of(notes.get(0), note(120, 3, 1),
                notes.get(2), notes.get(3), notes.get(4))).isEmpty());
    }

    @Test public void narrowBarsRequireOneClockOnsetBeforeRestRecovery() {
        draw();
        var bars = List.of(new MeasureRegion(76f / WIDTH, 269f / WIDTH, .2f, .95f));
        var track = StaffPitchTrack.linear(WIDTH, BOTTOM, GAP, 0);
        var staff = new SixteenthRestDetector.Staff(TOP, BOTTOM, GAP, 0, 1, track);
        for (int offset : new int[]{0, 4}) {
            var voice = List.of(note(97, 8, 1).withPositionInMeasure(21f / 193),
                    note(98, 3, 1).withPositionInMeasure(22f / 193),
                    note(97 + offset, -1, 1).withPositionInMeasure((21f + offset) / 193),
                    note(259, 7, 0).withPositionInMeasure(183f / 193),
                    note(260, 4, 0).withPositionInMeasure(184f / 193));
            var rests = SixteenthRestDetector.recoverLocallyFramedEighths(
                    List.of(), voice, bars, List.of(staff), labels, gray, gray.clone(), WIDTH, HEIGHT);
            assertEquals(offset == 0 ? 1 : 0, rests.size());
        }
    }
}
