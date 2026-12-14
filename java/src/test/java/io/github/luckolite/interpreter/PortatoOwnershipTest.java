// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PortatoOwnershipTest {
    private static final int W = 320, H = 380;
    private final byte[] ink = new byte[W * H];

    public PortatoOwnershipTest() {
        Arrays.fill(ink, (byte) 230);
    }

    private void box(int x, int y, int w, int h) {
        for (int j = 0; j < h; j++) Arrays.fill(ink, (y + j) * W + x, (y + j) * W + x + w, (byte) 50);
    }

    private static NoteArticulationDetector.Anchor note(int x, int y, int staff) {
        int top = staff == 0 ? 100 : 260;
        return new NoteArticulationDetector.Anchor(x, y, 20, staff, null, top, top + 80, staff, 2);
    }

    @Test public void innerDashNeedsUnbrokenLedgerStackInBothPlanes() {
        var upper = note(120, 170, 0);
        var lower = note(120, 240, 0);
        var notes = List.of(upper, lower);
        var dash = new NoteArticulationDetector.Glyph(105, 218, 135, 222, 0, new int[0]);
        box(40, 179, 160, 3);
        box(105, 218, 31, 5);
        var missing = ink.clone();
        box(105, 198, 31, 5);
        assertTrue(NoteArticulationDetector.bracedLedger(upper, dash, notes, ink, ink.clone(), W, H));
        assertFalse(NoteArticulationDetector.bracedLedger(upper, dash, notes, missing, ink, W, H));
        assertFalse(NoteArticulationDetector.bracedLedger(upper, dash, notes, ink, missing, W, H));
        assertFalse(NoteArticulationDetector.bracedLedger(upper, dash, List.of(upper), ink, ink.clone(), W, H));
    }

    @Test public void raisedDurationDotNeedsAnotherDotOnTheAlignedOctave() {
        var bass = note(140, 298, 1);
        var upper = note(120, 170, 0);
        var lower = note(120, 240, 0);
        var notes = List.of(upper, lower, bass);
        var dot = new NoteArticulationDetector.Glyph(137, 225, 143, 231, 0, new int[0]);
        box(137, 225, 7, 7);
        var missing = ink.clone();
        box(137, 167, 7, 7);
        assertTrue(NoteArticulationDetector.raisedOctaveDot(bass, dot, notes, ink, ink.clone(), W, H));
        assertFalse(NoteArticulationDetector.raisedOctaveDot(bass, dot, notes, missing, ink, W, H));
        assertFalse(NoteArticulationDetector.raisedOctaveDot(bass, dot, List.of(lower, bass), ink, ink.clone(), W, H));
    }

    @Test public void pedalPeriodRequiresTheCapitalAndTheJoinedLowercaseBody() {
        box(158, 158, 5, 5);
        box(122, 128, 6, 35);
        box(150, 128, 6, 35);
        box(122, 157, 34, 6);
        assertFalse(PrintedPedalGlyphs.pedalPeriod(ink, W, H, 160, 160, 20));
        box(114, 130, 4, 25);
        box(102, 134, 7, 7);
        box(102, 153, 7, 7);
        assertTrue(PrintedPedalGlyphs.pedalPeriod(ink, W, H, 160, 160, 20));
        box(102, 141, 7, 12);
        assertFalse(PrintedPedalGlyphs.pedalPeriod(ink, W, H, 160, 160, 20));
    }

    @Test public void rotatedReleaseStillRequiresAllEightSeparatedPetals() {
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * (i / 4.0 + 1.0 / 24);
            int x = 160 + (int) Math.round(Math.cos(angle) * 14);
            int y = 160 + (int) Math.round(Math.sin(angle) * 14);
            if (i == 7) assertFalse(PrintedPedalGlyphs.eightPetals(ink, W, 160, 160, 14, 2));
            box(x - 1, y - 1, 3, 3);
        }
        assertTrue(PrintedPedalGlyphs.eightPetals(ink, W, 160, 160, 14, 2));
        assertFalse(PrintedPedalGlyphs.eightPetals(ink, W, 160, 160, 14));
    }

    @Test public void tiltedStaffUsesLocalRuleForLedgerCount() {
        var track = StaffPitchTrack.linear(W, 180, 20, -.1f);
        var lower = new NoteArticulationDetector.Anchor(80, 248, 20, 0, track, 100, 180, 0, 2);
        var dash = new NoteArticulationDetector.Glyph(65, 226, 95, 230, 0, new int[0]);
        box(30, 187, 160, 3);
        box(65, 206, 31, 5);
        box(65, 226, 31, 5);
        assertTrue(NoteArticulationDetector.bracedLedger(lower, dash, List.of(lower), ink, ink.clone(), W, H));
        var flat = note(80, 248, 0);
        assertFalse(NoteArticulationDetector.bracedLedger(flat, dash, List.of(flat), ink, ink.clone(), W, H));
    }
}
