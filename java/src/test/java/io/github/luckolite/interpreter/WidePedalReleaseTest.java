// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class WidePedalReleaseTest {
    @Test public void broadReleaseOwnsItsStemlessPatchesOnly() {
        int side = 37, w = 256, h = 208, cx = 130, cy = 168;
        byte[] sheet = new byte[w*h], tile = new byte[side*side], blank = new byte[side*side];
        Arrays.fill(sheet, (byte)255);
        Arrays.fill(tile, (byte)255);
        Arrays.fill(blank, (byte)255);
        for (int y = -18; y <= 18; y++) for (int x = -18; x <= 18; x++) {
            double radius = Math.hypot(x, y);
            if (radius > 9 && (radius > 18 || Math.cos(8 * Math.atan2(y, x)) < -.14)) continue;
            sheet[(cy+y)*w+cx+x] = tile[(18+y)*side+18+x] = 0;
        }
        var detector = new PrintedPedalGlyphs(blank, side, side, tile, side, side);
        var rows = List.of(new PlayingTechniqueDetector.Staff(36, 100, 16, 1, 2));
        var bars = List.of(new MeasureRegion(0,1,0,1));
        var patch = new ScoreNoteEvent(0, (cx - 6f) / w, -8, 1, 2, (cy + 4f) / h, false, 0, 1);
        var stem = patch.withStemDirection(1);
        var base = new ScoreNoteEvent(0, .1f, 2, 1, 2, .4f, false, 0, 0).withStemDirection(-1);
        var upper = new ScoreNoteEvent(0, .1f, 2, 0, 2, .2f, false, 0, 0);
        var notes = List.of(base, upper, stem, patch);
        var proof = detector.reconcileStaffContact(notes, bars, rows, sheet.clone(), sheet, w, h);
        assertEquals(List.of(base, upper, stem), proof.notes());
        assertEquals(2, proof.marks().get(0).mark().kind());
        byte[] missing = sheet.clone();
        Arrays.fill(missing, (byte)255);
        assertEquals(notes, detector.reconcileStaffContact(notes, bars, rows, missing, sheet, w, h).notes());
    }
}
