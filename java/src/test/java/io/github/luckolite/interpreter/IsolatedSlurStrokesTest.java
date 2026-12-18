// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class IsolatedSlurStrokesTest {
    private static final int W = 210, H = 180;

    private static byte[] ink(int side, int bend) {
        byte[] pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) 255);
        for (int x = 48; x <= 162; x++) {
            double t = (x - 105) / 57.0;
            int y = 90 + side * (int) Math.round(48 + bend * (1 - t * t)) + (int) Math.round(3 * t);
            for (int dy = -1; dy <= 1; dy++) pixels[(y + dy) * W + x] = 20;
        }
        return pixels;
    }

    private static ScoreNoteEvent note(int side, int step, boolean tied, float position) {
        return new ScoreNoteEvent(0, position, step, 0, 1, .5f, tied, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, 30, false, 0, false,
                0, 0, 1, -side);
    }

    private static List<ScoreSlurPages.Span> find(int side, byte[] raw, byte[] gray, boolean tied, int endStep) {
        var track = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[] {0, 114, 12}, new float[] {W - 1, 114, 12}));
        var heads = List.of(
                new PrintedSlurOwners.GeometryHead(0, 48 + 6 * side, 87, 0, 1, false),
                new PrintedSlurOwners.GeometryHead(1, 104, 81, 0, 1, false),
                new PrintedSlurOwners.GeometryHead(2, 162 + 6 * side, 93, 0, 1, false));
        var frame = new PrintedSlurPageCapture.Frame<>(0, 0, W - 1, H - 1, track, heads);
        var notes = List.of(note(side, 5, false, .2f), note(side, 6, false, .5f),
                note(side, endStep, tied, .8f));
        return IsolatedSlurStrokes.find(2, List.of(frame), notes, raw, gray, W, H);
    }

    @Test public void defersClassificationAndDeduplicatesOverlappingFrames() {
        var gray = ink(-1, 16);
        var track = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[] {0, 114, 12}, new float[] {W - 1, 114, 12}));
        var heads = List.of(
                new PrintedSlurOwners.GeometryHead(0, 42, 87, 0, 1, false),
                new PrintedSlurOwners.GeometryHead(1, 104, 81, 0, 1, false),
                new PrintedSlurOwners.GeometryHead(2, 156, 93, 0, 1, false));
        var frame = new PrintedSlurPageCapture.Frame<>(0, 0, W - 1, H - 1, track, heads);
        var notes = List.of(note(-1, 5, false, .2f), note(-1, 6, false, .5f), note(-1, 4, false, .8f));
        var empty = new PrintedSlurPageCapture.Result(ScoreSlurSource.empty(3), Map.of(), false);
        var result = DetachedPhraseBows.add(empty, 2, List.of(frame, frame), notes,
                gray.clone(), gray, W, H, List.of(new MeasureRegion(0, 1, 0, 1)));
        assertTrue(result.source().spans().isEmpty());
        assertEquals(1, result.source().candidates().size());
        assertEquals(new ScoreSlurPages.Anchor(2, 2), result.source().candidates().get(0).end());
    }

    @Test public void recoversStemSideCurvesAboveAndBelow() {
        for (int side : new int[]{1, -1}) {
            var gray = ink(side, 16);
            var found = find(side, gray.clone(), gray, false, 4);
            assertEquals(1, found.size());
            var arc = found.get(0);
            assertEquals(new ScoreSlurPages.Anchor(2, 0), arc.start());
            assertEquals(new ScoreSlurPages.Anchor(2, 2), arc.end());
            assertEquals(side < 0 ? ScoreSlurSpan.Placement.ABOVE : ScoreSlurSpan.Placement.BELOW,
                    arc.placement());
            assertEquals(48f / W, arc.evidence().get(0).startX(), .0001);
        }
    }

    @Test public void leavesChordTiesAndRepeatedPitchesAlone() {
        var gray = ink(1, 16);
        assertTrue(find(1, gray.clone(), gray, true, 4).isEmpty());
        assertTrue(find(1, gray.clone(), gray, false, 5).isEmpty());
    }

    @Test public void requiresIndependentNarrowInkAndARealBend() {
        var gray = ink(-1, 16);
        var blank = new byte[W * H];
        assertTrue(find(-1, blank, gray, false, 4).isEmpty());
        Arrays.fill(blank, (byte) 255);
        assertTrue(find(-1, blank, gray, false, 4).isEmpty());
        assertTrue(find(-1, gray, gray, false, 4).isEmpty());
        var line = ink(-1, 0);
        assertTrue(find(-1, line.clone(), line, false, 4).isEmpty());
    }
}
