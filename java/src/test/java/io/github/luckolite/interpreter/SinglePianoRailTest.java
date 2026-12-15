// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class SinglePianoRailTest {
    private static final int W = 600, H = 400;
    private static final List<MeasureRegion> BARS = List.of(new MeasureRegion(0, 1, 0, 1));

    private static List<ScoreNoteEvent> notes(int stem) {
        var result = new ArrayList<ScoreNoteEvent>();
        for (int k = 0; k < 6; k++) {
            int pitch = k == 0 ? 2 : 8;
            result.add(new ScoreNoteEvent(0, (80 + 85 * k) / (float) W, pitch, 1, 2,
                    (240 - pitch * 8) / (float) H, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(stem));
        }
        return result;
    }

    private static byte[] rail(int y) {
        byte[] plane = new byte[W * H];
        Arrays.fill(plane, (byte) 255);
        for (int t = y - 4; t <= y + 4; t++)
            Arrays.fill(plane, t * W + 70, t * W + 516, (byte) 0);
        return plane;
    }

    @Test public void aThinSlurDoesNotSubdivideTheContinuousBeam() {
        var notes = notes(1);
        var extra = new ArrayList<>(notes);
        extra.set(2, notes.get(2).withBeamCount(2));
        byte[] ink = rail(120);
        Arrays.fill(ink, 93 * W + 110, 93 * W + 400, (byte) 0);
        assertEquals(notes, TripletRhythmDetector.singlePianoRails(extra, extra, BARS, ink, ink.clone(), W, H));
        byte[] hook = ink.clone();
        for (int y = 128; y <= 137; y++) Arrays.fill(hook, y * W + 275, y * W + 315, (byte) 0);
        assertEquals(extra, TripletRhythmDetector.singlePianoRails(extra, extra, BARS, ink, hook, W, H));
    }

    @Test public void preservePrintedOrPreviouslyOwnedTriplets() {
        var notes = notes(-1);
        var inferred = new ArrayList<>(notes);
        for (int k = 0; k < 3; k++) inferred.set(k, notes.get(k).withTupletRatio(3, 2));
        byte[] ink = rail(280);
        assertEquals(notes, TripletRhythmDetector.singlePianoRails(notes, inferred, BARS, ink, ink.clone(), W, H));
        assertEquals(inferred, TripletRhythmDetector.singlePianoRails(inferred, inferred, BARS, ink, ink, W, H));
        // A partial margin does not prove the absence of a printed three.
        byte[] clipped = Arrays.copyOf(ink, 344 * W);
        var edge = new ArrayList<ScoreNoteEvent>();
        for (var n : notes) edge.add(new ScoreNoteEvent(0, n.positionInMeasure(), n.staffStep(), 1, 2,
                (240 - n.staffStep() * 7.99f) / 344f, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1));
        var marked = new ArrayList<>(edge);
        for (int i = 0; i < 3; i++) marked.set(i, edge.get(i).withTupletRatio(3, 2));
        assertEquals(marked, TripletRhythmDetector.singlePianoRails(edge, marked, BARS,
                clipped, clipped.clone(), W, 344));
        var upper = new ScoreRestEvent(0, .45f, .2f, .08f, 0, 2, 1);
        var lower = new ScoreRestEvent(0, .45f, .7f, .08f, 1, 2, 1);
        assertEquals(notes, TripletRhythmDetector.singlePianoRails(
                notes, inferred, BARS, ink, ink.clone(), W, H, List.of(upper)));
        assertEquals(inferred, TripletRhythmDetector.singlePianoRails(
                notes, inferred, BARS, ink, ink.clone(), W, H, List.of(lower)));
        byte[] symbol = ink.clone();
        for (int y = 308; y <= 320; y++) Arrays.fill(symbol, y * W + 162, y * W + 168, (byte) 0);
        assertEquals(inferred, TripletRhythmDetector.singlePianoRails(notes, inferred, BARS, symbol, ink, W, H));
    }
}
