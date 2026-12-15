// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrossedBassEndingTest {
    private static final int W = 240, H = 560;
    private final byte[] ink = new byte[W * H];
    private final List<CrossStaffBeamDetector.Head> heads = new ArrayList<>();
    private final List<ScoreNoteEvent> notes = new ArrayList<>();

    private void note(int x, int y, int staff, int step, int beams, int dots, int stem) {
        heads.add(new CrossStaffBeamDetector.Head(x, y, 20));
        notes.add(new ScoreNoteEvent(0, x / (float) W, step, staff, 2, y / (float) H, false, dots,
                beams, 2, beams == 0 ? 1 : 0, 1, 0, 0, staff == 0 ? ScoreNoteEvent.CLEF_TREBLE :
                ScoreNoteEvent.CLEF_UNKNOWN, false, 0, false, 0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED,
                ScoreNoteEvent.VisualSize.FULL, 0, null));
    }

    private void rect(int x, int y, int w, int h, int value) {
        for (int row = y; row < y + h; row++) Arrays.fill(ink, row * W + x, row * W + x + w, (byte) value);
    }

    public CrossedBassEndingTest() {
        Arrays.fill(ink, (byte) 255);
        note(80, 160, 0, 8, 1, 2, 1);
        note(80, 420, 1, 7, 1, 0, -1);
        note(140, 420, 1, 7, 1, 0, -1);
        note(141, 260, 0, -2, 0, 0, -1);
        note(142, 220, 0, 2, 1, 0, 0);
        note(170, 170, 0, 7, 2, 0, 1);
        rect(89, 100, 3, 60, 0);
        rect(179, 100, 3, 70, 0);
        rect(90, 94, 91, 13, 0);
        rect(164, 114, 17, 13, 0);
        rect(105, 157, 7, 7, 0);
        rect(69, 420, 3, 65, 0);
        rect(129, 220, 3, 265, 0);
        rect(70, 479, 61, 13, 0);
    }

    private void restore() {
        CrossStaffBeamDetector.restoreCrossedBassDyads(notes, heads, ink, ink.clone(), W, H);
    }

    @Test public void preservesWrittenPitchAndRejoinsEighthChord() {
        restore();
        assertEquals(1, notes.get(0).augmentationDots());
        for (int i = 3; i <= 4; i++) {
            var n = notes.get(i);
            assertEquals(1, n.staffIndex());
            assertEquals(i == 3 ? 28 : 32, n.clefBottomDiatonic() + n.staffStep());
            assertEquals(notes.get(2).positionInMeasure(), n.positionInMeasure(), 0);
            assertEquals(1, n.beamCount());
            assertEquals(-1, n.stemDirection());
            assertEquals(.5f, ScoreNoteTiming.beatInMeasure(n, notes, 1), .001);
        }
        assertEquals(.75f, ScoreNoteTiming.beatInMeasure(notes.get(5), notes, 1), .001);
    }

    private void unchanged() {
        var before = List.copyOf(notes);
        restore();
        assertEquals(before, notes);
    }

    @Test public void disconnectedLowerStem() { rect(129, 310, 3, 55, 255); unchanged(); }
    @Test public void disconnectedUpperStem() { rect(129, 225, 3, 30, 255); unchanged(); }
    @Test public void doubleHook() { rect(164, 134, 17, 13, 0); unchanged(); }
    @Test public void twoStrongDots() { rect(121, 157, 7, 7, 0); unchanged(); }
    @Test public void brokenBassBeam() { rect(93, 479, 18, 13, 255); unchanged(); }
}
