// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.BitSet;
import org.junit.Test;
import static org.junit.Assert.*;

public final class IndependentStaffInkTest {
    private static final int WIDTH = 320, HEIGHT = 224, GAP = 11;

    @Test public void sourceRuleAlreadyOwnedDoesNotSupplySecondStaff() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 235);
        BitSet owned = new BitSet(gray.length);
        for (int x = 24; x < 290; x++) for (int line = 0; line < 5; line++) {
            int pos = (34 + GAP * line) * WIDTH + x;
            gray[pos] = 25;
            owned.set(pos);
        }
        var frame = (PrintedStaffAdmission.Rules) (line, x) -> 34 + GAP * line;
        assertTrue(PrintedStaffAdmission.railEvidence(gray, WIDTH, HEIGHT, 0, WIDTH-1, GAP, frame).printed());
        assertEquals(0, PrintedStaffAdmission.railEvidence(gray, WIDTH, HEIGHT, 0, WIDTH-1, GAP, frame, owned).alignedColumns());
        assertFalse(InteriorStaffScaleEvidence.printedFragments(gray, WIDTH, HEIGHT, 0, WIDTH-1, GAP, frame, 30, owned));
    }

    @Test public void smallIndependentWitnessSurvivesOwnershipOfNearbyFullStaff() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 235);
        BitSet owned = new BitSet(gray.length);
        for (int x = 24; x < 290; x++) for (int line = 0; line < 5; line++) {
            int pos = (32 + GAP * line) * WIDTH + x;
            gray[pos] = 25;
            owned.set(pos);
        }
        int cueGap = 6;
        for (int x = 120; x < 177; x++) for (int line = 0; line < 5; line++)
            gray[(94 + cueGap * line) * WIDTH + x] = 36;
        var cue = (PrintedStaffAdmission.Rules) (line, x) -> 94 + cueGap * line;
        assertTrue(PrintedStaffAdmission.railEvidence(gray, WIDTH, HEIGHT, 0, WIDTH-1, cueGap, cue, owned).printed());
        assertTrue(InteriorStaffScaleEvidence.printedFragments(gray, WIDTH, HEIGHT, 0, WIDTH-1, cueGap, cue, 24, owned));
    }
}
