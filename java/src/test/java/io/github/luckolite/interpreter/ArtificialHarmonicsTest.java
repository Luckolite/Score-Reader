// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original raster drawings, not extracted score material. */
public class ArtificialHarmonicsTest {
    private static final int W = 240, H = 240, X = 100, Y = 160, G = 20;
    private final byte[] gray = new byte[W * H];

    public ArtificialHarmonicsTest() {
        Arrays.fill(gray, (byte) 255);
    }

    private void shape(boolean diamond) {
        for (int y = Y - 45; y <= Y - 15; y++)
            for (int x = X - 15; x <= X + 15; x++) {
                double r =
                        diamond
                                ? (Math.abs(x - X) + Math.abs(y - (Y - 30))) / 12d
                                : Math.sqrt(
                                        Math.pow((x - X) / 12d, 2)
                                                + Math.pow((y - (Y - 30)) / 7d, 2));
                if (r >= .65 && r <= 1.1) gray[y * W + x] = 0;
            }
        for (int y = Y - 7; y <= Y + 7; y++)
            for (int x = X - 11; x <= X + 11; x++)
                if (Math.pow((x - X) / 11d, 2) + Math.pow((y - Y) / 7d, 2) <= 1)
                    gray[y * W + x] = 0;
        for (int y = Y - 42; y <= Y; y++) for (int x = X + 9; x <= X + 11; x++) gray[y * W + x] = 0;
    }

    private ScoreNoteEvent note(int step, float y) {
        return new ScoreNoteEvent(
                0,
                X / (float) W,
                step,
                0,
                1,
                y / H,
                false,
                0,
                1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                0,
                0,
                0,
                0,
                ScoreNoteEvent.CLEF_TREBLE);
    }

    private ScoreNoteEvent heldUpper() {
        return new ScoreNoteEvent(
                0,
                X / (float) W,
                3,
                0,
                1,
                (Y - 30) / (float) H,
                false,
                0,
                0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                ScoreNoteEvent.DURATION_HALF,
                0,
                0,
                0,
                ScoreNoteEvent.CLEF_TREBLE);
    }

    private ScoreNoteEvent beamedStopped() {
        return new ScoreNoteEvent(
                0,
                X / (float) W,
                0,
                0,
                1,
                Y / (float) H,
                false,
                0,
                2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                0,
                0,
                0,
                0,
                ScoreNoteEvent.CLEF_TREBLE);
    }

    private ScoreNoteEvent beamedUpper() {
        return new ScoreNoteEvent(
                0,
                X / (float) W,
                3,
                0,
                1,
                (Y - 30) / (float) H,
                false,
                0,
                2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                0,
                0,
                0,
                0,
                ScoreNoteEvent.CLEF_TREBLE);
    }

    private List<ScoreNoteEvent> apply(List<ScoreNoteEvent> notes) {
        return ArtificialHarmonics.apply(
                gray,
                W,
                H,
                List.of(new MeasureRegion(0, 1, 0, 1)),
                notes,
                List.of(new PlayingTechniqueDetector.Staff(80, 160, G, 0, 1)));
    }

    @Test
    public void fourthDiamondSoundsTwoOctavesAboveStoppedNote() {
        shape(true);
        var n = note(0, Y);
        var result = apply(List.of(n));
        assertEquals(2, result.get(0).octaveShift());
        assertEquals(n.beamCount(), result.get(0).beamCount());
    }

    @Test
    public void recognizedTouchHeadDoesNotBecomeASecondAttack() {
        shape(true);
        var result = apply(List.of(note(0, Y), note(3, Y - 30)));
        assertEquals(1, result.size());
        assertEquals(2, result.get(0).octaveShift());
    }

    private void downStem(boolean diamond) {
        shape(diamond);
        for (int y = Y - 24; y <= Y - 8; y++)
            for (int x = X + 6; x <= X + 19; x++) gray[y * W + x] = (byte) 255;
        for (int y = Y - 30; y <= Y + 32; y++)
            for (int x = X - 11; x <= X - 9; x++) gray[y * W + x] = 0;
    }

    @Test
    public void downStemFourthSoundsTwoOctavesAboveStoppedNote() {
        downStem(true);
        var result = apply(List.of(note(0, Y), note(3, Y - 30)));
        assertEquals(1, result.size());
        assertEquals(2, result.get(0).octaveShift());
    }

    @Test
    public void downStemOrdinaryHollowChordIsRetained() {
        downStem(false);
        var notes = List.of(note(0, Y), note(3, Y - 30));
        assertEquals(notes, apply(notes));
    }

    @Test
    public void interruptedDownStemDoesNotProveHarmonic() {
        downStem(true);
        for (int y = Y + 8; y <= Y + 20; y++)
            for (int x = X - 19; x <= X - 6; x++) gray[y * W + x] = (byte) 255;
        var notes = List.of(note(0, Y), note(3, Y - 30));
        assertEquals(notes, apply(notes));
    }

    @Test
    public void detachedFingeringAboveDownStemDoesNotTranspose() {
        downStem(true);
        for (int y = Y - 20; y <= Y - 8; y++)
            for (int x = X - 19; x <= X - 6; x++) gray[y * W + x] = (byte) 255;
        var notes = List.of(note(0, Y));
        assertEquals(notes, apply(notes));
    }

    @Test
    public void hollowStoppedFourthNeedsStrongerEvidence() {
        downStem(true);
        var hollow =
                new ScoreNoteEvent(
                        0,
                        X / (float) W,
                        0,
                        0,
                        1,
                        Y / (float) H,
                        false,
                        0,
                        0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                        ScoreNoteEvent.DURATION_HALF,
                        0,
                        0,
                        0,
                        ScoreNoteEvent.CLEF_TREBLE);
        var notes = List.of(hollow, note(3, Y - 30));
        assertEquals(notes, apply(notes));
    }

    @Test
    public void ordinaryHollowChordHeadIsNotAHarmonic() {
        shape(false);
        var notes = List.of(note(0, Y), note(3, Y - 30));
        assertEquals(notes, apply(notes));
    }

    @Test
    public void detachedDiamondIsInsufficient() {
        shape(true);
        for (int y = Y - 24; y <= Y - 4; y++)
            for (int x = X + 6; x <= X + 19; x++) gray[y * W + x] = (byte) 255;
        var notes = List.of(note(0, Y));
        assertEquals(notes, apply(notes));
    }

    @Test
    public void unrelatedChordToneIsRetained() {
        shape(true);
        var other = note(-4, Y + 40);
        assertTrue(apply(List.of(note(0, Y), other)).contains(other));
    }

    @Test
    public void staffLineCanCrossHollowDiamond() {
        shape(true);
        for (int x = 20; x < 220; x++) gray[(Y - 30) * W + x] = 0;
        assertEquals(2, apply(List.of(note(0, Y))).get(0).octaveShift());
    }

    @Test
    public void crowdedDiamondWithHeldUpperIsRecovered() {
        shape(true);
        for (int rule : new int[] {Y - 48, Y - 40})
            for (int dy = 0; dy < 4; dy++)
                for (int x = 20; x < 220; x++) gray[(rule + dy) * W + x] = 0;
        var stopped = beamedStopped();
        var upper = heldUpper();
        assertFalse(ArtificialHarmonics.diamond(gray, W, H, X, Y - 30, G));
        var result = apply(List.of(stopped, upper));
        assertEquals(1, result.size());
        assertEquals(2, result.get(0).octaveShift());
    }

    @Test
    public void printedIndependentHalfDotKeepsItsOwnSustainedVoice() {
        shape(true);
        for (int rail : new int[] {Y - 48, Y - 40})
            for (int y = rail; y < rail + 4; y++)
                for (int x = 20; x < 220; x++) gray[y * W + x] = 0;
        var withoutDot = gray.clone();
        for (int dy = -3; dy <= 3; dy++)
            for (int dx = -3; dx <= 3; dx++)
                if (dx * dx + dy * dy <= 11) gray[(Y - 32 + dy) * W + X + 27 + dx] = 0;
        var stopped = beamedStopped();
        var upper = heldUpper().withBeamDotsAndStem(0, 1, 0);
        var notes = List.of(stopped, upper);
        var measures = List.of(new MeasureRegion(0, 1, 0, 1));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(80, 160, G, 0, 1));
        assertEquals(notes, ArtificialHarmonics.apply(null, gray, gray.clone(), W, H, measures, notes, staffs));
        var unmatched = ArtificialHarmonics.apply(null, gray, withoutDot, W, H, measures, notes, staffs);
        assertEquals(1, unmatched.size());
        assertEquals(2, unmatched.get(0).octaveShift());
    }

    @Test
    public void crowdedOrdinaryHollowFourthRemainsTwoNotes() {
        shape(false);
        for (int rule : new int[] {Y - 48, Y - 40})
            for (int dy = 0; dy < 4; dy++)
                for (int x = 20; x < 220; x++) gray[(rule + dy) * W + x] = 0;
        var notes = List.of(beamedStopped(), heldUpper());
        assertEquals(notes, apply(notes));
    }

    @Test
    public void crowdedBeamedOrdinaryFourthRemainsTwoNotes() {
        shape(false);
        for (int rule : new int[] {Y - 48, Y - 40})
            for (int dy = 0; dy < 4; dy++)
                for (int x = 20; x < 220; x++) gray[(rule + dy) * W + x] = 0;
        var notes = List.of(beamedStopped(), beamedUpper());
        assertEquals(notes, apply(notes));
    }

    @Test
    public void crowdedBeamedTouchIsRemoved() {
        shape(true);
        for (int rule : new int[] {Y - 48, Y - 40})
            for (int dy = 0; dy < 4; dy++)
                for (int x = 20; x < 220; x++) gray[(rule + dy) * W + x] = 0;
        var result = apply(List.of(beamedStopped(), beamedUpper()));
        assertEquals(1, result.size());
        assertEquals(2, result.get(0).octaveShift());
    }

    @Test
    public void crowdedCoreWithAStaffRuleStillFormsDiamond() {
        shape(true);
        for (int rule : new int[] {Y - 48, Y - 40})
            for (int dy = 0; dy < 4; dy++)
                for (int x = 20; x < 220; x++) gray[(rule + dy) * W + x] = 0;
        for (int y = Y - 31; y <= Y - 29; y++)
            for (int x = X - 2; x <= X + 2; x++) gray[y * W + x] = 0;
        var result = apply(List.of(beamedStopped(), beamedUpper()));
        assertEquals(1, result.size());
        assertEquals(2, result.get(0).octaveShift());
    }

    @Test
    public void pairedBeamCanWitnessAnInterruptedRawStem() {
        shape(true);
        for (int rule : new int[] {Y - 48, Y - 40})
            for (int dy = 0; dy < 4; dy++)
                for (int x = 20; x < 220; x++) gray[(rule + dy) * W + x] = 0;
        for (int y = Y - 10; y <= Y - 3; y++)
            for (int x = X + 6; x <= X + 19; x++) gray[y * W + x] = (byte) 255;
        var result = apply(List.of(beamedStopped(), heldUpper()));
        assertEquals(1, result.size());
        assertEquals(2, result.get(0).octaveShift());
    }

    @Test
    public void ledgerDiamondRecordedAsAWholeHeadUsesTheStoppedSixteenthShaft() {
        final int ty = Y - 30;
        for (int y = ty - 14; y <= ty + 14; y++)
            for (int x = X - 14; x <= X + 14; x++) {
                double r = Math.abs(x - X) / 12d + Math.abs(y - ty + 2) / 10d;
                if (r >= .25 && r <= 1) gray[y * W + x] = 0;
            }
        for (int y = Y - 7; y <= Y + 7; y++)
            for (int x = X - 11; x <= X + 11; x++)
                if (Math.pow((x - X) / 11d, 2) + Math.pow((y - Y) / 7d, 2) <= 1)
                    gray[y * W + x] = 0;
        for (int y = 65; y <= Y; y++)
            Arrays.fill(gray, y * W + X + 11, y * W + X + 14, (byte) 0);
        for (int y : new int[] {65, 73, ty + 7, ty + 8})
            Arrays.fill(gray, y * W + X - 24, y * W + X + 26, (byte) 0);
        var stopped = beamedStopped().withStemDirection(1);
        var whole = new ScoreNoteEvent(0, X / (float) W, 3, 0, 1, ty / (float) H,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, ScoreNoteEvent.DURATION_WHOLE)
                .withClef(ScoreNoteEvent.CLEF_TREBLE);
        var notes = List.of(stopped, whole);
        var bar = List.of(new MeasureRegion(0, 1, 0, 1));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(80, 160, G, 0, 1));
        assertEquals(notes, apply(notes));
        assertEquals(List.of(stopped.withOctaveShift(2)),
                ArtificialHarmonics.apply(null, gray, gray.clone(), W, H, bar, notes, staffs));

        var filled = gray.clone();
        for (int y = ty - 6; y <= ty + 6; y++)
            Arrays.fill(filled, y * W + X - 6, y * W + X + 7, (byte) 0);
        assertEquals(notes, ArtificialHarmonics.apply(null, gray, filled, W, H, bar, notes, staffs));
        var cutShaft = gray.clone();
        for (int y = ty + 16; y <= ty + 22; y++)
            Arrays.fill(cutShaft, y * W + X + 8, y * W + X + 17, (byte) 255);
        assertEquals(notes, ArtificialHarmonics.apply(null, gray, cutShaft, W, H, bar, notes, staffs));
    }

    @Test
    public void aProvenThirdHookOccupiesTheCounterOnlyWithASolidInterior() throws Exception {
        int center = Y - 30, shaft = X + 10, tip = center - 43;
        for (int row = center - 2; row <= center + 2; row++)
            for (int col = X - 3; col <= shaft; col++) gray[row * W + col] = 0;
        assertTrue(beamOccupiesCounter(center, shaft, tip));
        assertFalse(beamOccupiesCounter(center, shaft, tip - 16));
        for (int row : new int[] {center - 2, center - 1, center + 2})
            for (int col = X - 3; col <= X + 3; col++) gray[row * W + col] = (byte) 255;
        assertFalse(beamOccupiesCounter(center, shaft, tip));
    }

    private boolean beamOccupiesCounter(int y, int shaft, int tip) throws ReflectiveOperationException {
        var judge = ArtificialHarmonics.class.getDeclaredMethod("beamOccupiesTouchCounter",
                byte[].class, int.class, int.class, int.class, int.class, float.class, int.class, int.class);
        judge.setAccessible(true);
        return (boolean) judge.invoke(null, gray, W, H, X, y, G, shaft, tip);
    }

    @Test
    public void missingRawImageDoesNotChangeNotes() {
        var notes = List.of(note(0, Y));
        assertEquals(notes, ArtificialHarmonics.apply(null, W, H, List.of(), notes, List.of()));
    }

    @Test
    public void existingOctaveShiftIsNotStacked() {
        shape(true);
        var notes = List.of(note(0, Y).withOctaveShift(1));
        assertEquals(notes, apply(notes));
    }

    @Test
    public void pixelsAreUnchanged() {
        shape(true);
        byte[] original = gray.clone();
        apply(List.of(note(0, Y)));
        assertArrayEquals(original, gray);
    }

    @Test
    public void unpairedBeamedTouchNeedsOriginalRasterEvidence() {
        int width = 160, height = 180, x = 72, stoppedY = 125, gap = 20;
        int touchY = stoppedY - 30;
        byte[] original = new byte[width * height];
        Arrays.fill(original, (byte) 255);
        for (int row = stoppedY - 25; row <= stoppedY; row++)
            original[row * width + x + 9] = 0;

        byte[] prepared = original.clone();
        byte[] symbols = new byte[prepared.length];
        for (int dx = -10; dx <= 10; dx++) {
            for (int dy = -10; dy <= 10; dy++) {
                int distance = Math.abs(dx) + Math.abs(dy);
                if (distance < 6 || distance > 10 || (dx >= 0 && dy == 2)) continue;
                int index = (touchY + dy) * width + x + dx;
                prepared[index] = 0;
                symbols[index] = OmrMeasurePostProcessor.SYMBOL;
            }
        }

        var stopped = new ScoreNoteEvent(0, x / (float) width, 0, 0, 1, stoppedY / (float) height,
                false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 0, 0, 0, ScoreNoteEvent.CLEF_TREBLE)
                .withStemDirection(1);
        var notes = List.of(stopped);
        var measures = List.of(new MeasureRegion(0, 1, 0, 1));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(stoppedY - 4 * gap, stoppedY, gap, 0, 1));
        var quarter = stopped.withBeamAndStem(0,1,1).withArticulations(NoteOrnament.withTremolo(0,2));
        var measured = List.of(quarter);
        byte[] corrected = prepared.clone(), plain = original.clone();
        for (int row = stoppedY - 44; row <= stoppedY; row++)
            corrected[row * width + x + 12] = plain[row * width + x + 12] = 0;
        assertEquals(measured, ArtificialHarmonics.apply(symbols, corrected, plain, width, height,
                measures, measured, staffs));
        assertEquals(2, ArtificialHarmonics.apply(symbols, corrected, corrected.clone(), width, height,
                measures, measured, staffs).get(0).octaveShift());
        assertTrue(ArtificialHarmonics.symbolDiamond(symbols, prepared, width, height, x, touchY, gap));
        assertFalse(ArtificialHarmonics.diamond(prepared, width, height, x, touchY, gap));
        assertEquals(notes, ArtificialHarmonics.apply(symbols, prepared, original, width, height, measures, notes, staffs));
        assertEquals(2, ArtificialHarmonics.apply(symbols, prepared, prepared.clone(), width, height,
                measures, notes, staffs).get(0).octaveShift());
    }

    @Test public void aMeasuredThirdOwnsTheApparentTouchPocket() {
        shape(true);
        int cuts = NoteOrnament.withTremolo(0, 2);
        var lower = note(0, Y).withStemDirection(1).withArticulations(cuts);
        var upper = note(2, Y - G).withStemDirection(0).withArticulations(cuts);
        assertEquals(0, apply(List.of(lower, upper)).get(0).octaveShift());
        assertEquals(2, apply(List.of(lower)).get(0).octaveShift());
    }


    @Test
    public void repeatedSmallCuesAboveFourthTouchesSoundOnlyOnce() {
        var result = cueColumns(3, false, false, false, true);
        assertEquals(3, result.size());
        for (var n : result) {
            assertEquals(0, n.staffStep());
            assertEquals(0, n.octaveShift());
            assertEquals(24, n.harmonicSemitones());
            assertEquals(1, n.beamCount());
            assertEquals(-1, n.stemDirection());
        }
    }

    @Test
    public void preserveFullSizedTonesAndUnprovedCueColumns() {
        assertEquals(3, highCueCount(cueColumns(3, true, false, false, false)));
        assertEquals(3, highCueCount(cueColumns(3, false, true, false, false)));
        assertEquals(3, highCueCount(cueColumns(3, false, false, true, false)));
        assertEquals(1, highCueCount(cueColumns(1, false, false, false, false)));
    }

    private static long highCueCount(List<ScoreNoteEvent> result) {
        return result.stream().filter(n -> n.staffStep() == 14).count();
    }

    private static List<ScoreNoteEvent> cueColumns(int count, boolean fullSize,
            boolean missingTouch, boolean brokenStem, boolean alias) {
        int y = 184, g = 16;
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < count; i++) {
            int x = 48 + i*64, high = y-7*g;
            for (int row = high-10; row <= y+26; row++) {
                for (int u = -12; u <= 16; u++) {
                    int touch = Math.abs(u) + Math.abs(row-y+24);
                    if (Math.hypot(u/(fullSize ? 11d : 7d), (row-high)/(fullSize ? 8d : 5d)) <= 1
                            || Math.hypot((u-3)/11d, (row-y)/8d) <= 1
                            || row >= high && u >= -8 && u <= -6
                            || !missingTouch && touch >= 4 && touch <= 8)
                        ink[row*W+x+u] = 0;
                }
            }
            notes.add(cueEvent(x,high,14));
            if (alias && i == 1) notes.add(cueEvent(x+1,y-20,2));
            notes.add(cueEvent(x+3,y,0));
        }
        var original = ink.clone();
        if (brokenStem) Arrays.fill(original, (y-82)*W, (y-60)*W, (byte)255);
        return ArtificialHarmonics.apply(new byte[ink.length], ink, original, W, H,
                List.of(new MeasureRegion(0,1,0,1)), notes,
                List.of(new PlayingTechniqueDetector.Staff(y-4*g,y,g,0,1)));
    }

    private static ScoreNoteEvent cueEvent(int x, int y, int step) {
        return new ScoreNoteEvent(0,x/(float)W,step,0,1,y/(float)H,false,0,1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0,1,0,0,ScoreNoteEvent.CLEF_TREBLE).withStemDirection(-1);
    }

    @Test
    public void sourceTripletEighthKeepsStoppedTouchAndSoundingPitches() throws Exception {
        var stop = cueEvent(X, Y, 0).withHarmonicSemitones(24);
        var triplet = stop.withTupletRatio(3, 2);
        var identity = HarmonicEventNotation.noteIdentity(triplet, 0);
        String flag = "beamedArtificialHarmonicFourth";
        assertEquals(true, identity.get(flag));
        assertEquals(64, identity.get("writtenMidi"));
        assertEquals(69, identity.get("harmonicTouchMidi"));
        assertEquals(88, identity.get("midi"));
        assertEquals(true, HarmonicEventNotation.noteIdentity(stop.withBeamCount(2), 0).get(flag));
        for (var other : List.of(stop, triplet.withBeamCount(2), stop.withTupletRatio(5, 4),
                triplet.withStemDirection(0), triplet.withBeamDotsAndStem(1, 1, -1)))
            assertFalse(HarmonicEventNotation.noteIdentity(other, 0).containsKey(flag));
    }
}
