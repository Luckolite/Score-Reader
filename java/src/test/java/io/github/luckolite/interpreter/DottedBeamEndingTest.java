// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class DottedBeamEndingTest {
    private static final int W = 240, H = 225;

    private static void rail(byte[] ink, int left, int right, int center) {
        for (int y = center - 6; y <= center + 6; y++)
            Arrays.fill(ink, y * W + left, y * W + right, (byte) 30);
    }

    private static ScoreNoteEvent note(int x, int pitch, int beams, int dots) {
        return new ScoreNoteEvent(0, (x - 10) / 360f, pitch, 0, 2, .6f, false, dots, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0, 1, 0, 0,
                ScoreNoteEvent.CLEF_TREBLE).withStemDirection(beams == 1 ? 1 : 0);
    }

    private static List<ScoreNoteEvent> read(int lastLeft, int lastRight, boolean sourceRail, boolean merged) {
        var notes = new ArrayList<>(List.of(note(40, 7, 1, 1), note(100, 9, 2, 0),
                note(140, 8, 3, 0), note(180, 6, 0, 0).withFollowingRest(1)));
        var heads = List.of(new CrossStaffBeamDetector.Head(40, 138, 20),
                new CrossStaffBeamDetector.Head(100, 130, 20),
                new CrossStaffBeamDetector.Head(140, 140, 20),
                new CrossStaffBeamDetector.Head(180, 150, 20));
        byte[] original = new byte[W * H];
        Arrays.fill(original, (byte) 245);
        rail(original, 50, 152, 60);
        rail(original, 110, 152, 78);
        if (sourceRail) rail(original, lastLeft, lastRight, merged ? 88 : 96);
        byte[] prepared = original.clone();
        if (!sourceRail) rail(prepared, lastLeft, lastRight, 96);
        CrossStaffBeamDetector.restoreDottedBeamEnding(notes, heads, 0,
                new byte[][] {prepared, original}, W, H);
        return notes;
    }

    @Test public void terminalRestSeparatesTheUpperVoiceFromBassPickup() {
        var notes = new ArrayList<>(List.of(note(60, 10, 1, 1), note(61, 8, 1, 1),
                note(119, 9, 2, 0), note(120, 7, 1, 0), note(169, 8, 0, 0).withStemDirection(1),
                note(170, 6, 0, 0)));
        var opposed = new ArrayList<>(notes);
        opposed.set(2, notes.get(2).withStemDirection(-1));
        CrossStaffBeamDetector.closeDottedTrebleDyads(opposed, 0, .05f);
        assertEquals(1, opposed.get(3).beamCount());
        assertEquals(0, opposed.get(4).followingRestBeats(), 0);
        CrossStaffBeamDetector.closeDottedTrebleDyads(notes, 0, .05f);
        assertEquals(2, notes.get(3).beamCount());
        assertEquals(1, notes.get(4).followingRestBeats(), 0);
        assertEquals(1, notes.get(5).followingRestBeats(), 0);
    }

    private static int dyadHook(boolean sourceHook) {
        var notes = new ArrayList<>(List.of(note(40, 9, 1, 1), note(40, 7, 1, 1),
                note(120, 8, 1, 0), note(120, 10, 0, 0)));
        var heads = List.of(new CrossStaffBeamDetector.Head(40, 140, 20),
                new CrossStaffBeamDetector.Head(40, 160, 20), new CrossStaffBeamDetector.Head(120, 160, 20),
                new CrossStaffBeamDetector.Head(120, 140, 20));
        byte[] raw = new byte[W * H];
        Arrays.fill(raw, (byte) 245);
        rail(raw, 51, 132, 80);
        for (int y = 80; y <= 140; y++) {
            raw[y * W + 51] = (byte) 184;
            raw[y * W + 131] = 0;
        }
        byte[] prepared = raw.clone();
        rail(prepared, 116, 132, 98);
        if (sourceHook) rail(raw, 116, 132, 98);
        CrossStaffBeamDetector.restoreDottedDyadHook(notes, heads, 0, new byte[][] {prepared, raw}, W, H);
        return notes.get(3).beamCount();
    }

    @Test public void shortHookNeedsSourceAndPreparedInk() {
        assertEquals(2, dyadHook(true));
        assertEquals(0, dyadHook(false));
    }

    @Test public void threeSeparateRailsCompleteTheDottedBeat() {
        var notes = read(110, 152, true, false);
        assertEquals(3, notes.get(1).beamCount());
        assertEquals(3, notes.get(2).beamCount());
        assertEquals(.875, ScoreNoteTiming.beatInMeasure(notes.get(2), notes, 3), .001);
        assertEquals(1, ScoreNoteTiming.beatInMeasure(notes.get(3), notes, 3), .001);
        assertEquals(1, ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(3), notes, 3), .001);
    }

    @Test public void mergedDarkBlockAndUnconfirmedRailDoNotCount() {
        assertEquals(2, read(110, 152, true, true).get(1).beamCount());
        assertEquals(2, read(110, 152, false, false).get(1).beamCount());
    }

    @Test public void unrelatedAndPartialRailsDoNotCount() {
        assertEquals(2, read(50, 152, true, false).get(1).beamCount());
        assertEquals(2, read(120, 146, true, false).get(1).beamCount());
    }
}
