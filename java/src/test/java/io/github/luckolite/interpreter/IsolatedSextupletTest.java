// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class IsolatedSextupletTest {
    private static final int W = 480, H = 260;
    private final byte[] ink = new byte[W * H];

    private void rect(int x, int y, int w, int h, int shade) {
        for (int j = y; j < y + h; j++) Arrays.fill(ink, j*W+x, j*W+x+w, (byte) shade);
    }

    private void draw() {
        Arrays.fill(ink, (byte) 255);
        rect(136, 106, 163, 7, 0);
        rect(136, 118, 163, 7, 0);
        for (int i = 0; i < 6; i++) {
            rect(136 + i*32, 106, 3, 64, 0);
            rect(120 + i*32, 164, 18, 12, 0);
        }
        // A curved upper stroke feeding a lower bowl with a narrow paper counter.
        for (int i = 0; i < 10; i++) rect(219-i, 78+i, 5, 1, 0);
        rect(208, 86, 14, 11, 0);
        rect(210, 97, 10, 1, 0);
        rect(213, 88, 3, 7, 255);
    }

    private List<ScoreNoteEvent> read() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++)
            notes.add(new ScoreNoteEvent(0, (96+i*32)/416f, 4, 0, 1, 170f/H,
                    false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withBeamAndStem(2, 1));
        var bar = new MeasureRegion(32f/W, 448f/W, 106f/H, 234f/H);
        return TripletRhythmDetector.withRests(notes, List.of(), List.of(bar), ink, W, H).notes();
    }

    @Test public void narrowCounterOverCompleteDoubleBeam() {
        draw();
        for (var n : read()) {
            assertEquals(6, n.tupletDivisor());
            assertEquals(4, n.tupletNormalNotes());
        }
    }

    @Test public void secondFigureBrokenBeamOrOpenCounterVetoRecovery() {
        for (int mode = 0; mode < 3; mode++) {
            draw();
            if (mode == 0) rect(197, 78, 6, 20, 0);
            if (mode == 1) rect(205, 118, 22, 7, 255);
            if (mode == 2) rect(207, 90, 8, 3, 255);
            for (var n : read()) assertEquals(1, n.tupletDivisor());
        }
    }

    @Test public void lowerNumberNeedsBothContinuousRails() {
        Arrays.fill(ink, (byte) 255);
        rect(118, 147, 163, 7, 0);
        rect(118, 135, 163, 7, 0);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++) {
            rect(118 + i*32, 90, 3, 64, 0);
            rect(118 + i*32, 84, 18, 12, 0);
            notes.add(new ScoreNoteEvent(0, (96+i*32)/416f, 4, 0, 1, 90f/H,
                    false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withBeamAndStem(2, -1));
        }
        for (int i = 0; i < 10; i++) rect(201-i, 162+i, 5, 1, 0);
        rect(190, 170, 14, 11, 0);
        rect(192, 181, 10, 1, 0);
        rect(195, 172, 3, 7, 255);
        var bar = new MeasureRegion(32f/W, 448f/W, 26f/H, 154f/H);
        for (var n : TripletRhythmDetector.withRests(notes, List.of(), List.of(bar), ink, W, H).notes())
            assertEquals(6, n.tupletDivisor());
        rect(188, 135, 22, 7, 255);
        for (var n : TripletRhythmDetector.withRests(notes, List.of(), List.of(bar), ink, W, H).notes())
            assertEquals(1, n.tupletDivisor());
    }
}
