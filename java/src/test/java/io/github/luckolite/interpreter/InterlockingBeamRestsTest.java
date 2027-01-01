// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class InterlockingBeamRestsTest {
    private static final int W = 320, H = 360;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(70, 134, 16, 0, 2),
            new PlayingTechniqueDetector.Staff(204, 268, 16, 1, 2));
    private final byte[] gray = new byte[W * H];

    private void box(int x, int y, int right, int bottom) {
        for (int row = y; row <= bottom; row++)
            Arrays.fill(gray, row * W + x, row * W + right + 1, (byte) 0);
    }

    private ScoreNoteEvent note(int x, int hand, int beams, int dots) {
        int y = hand == 0 ? 120 : 218;
        box(x-10, y-5, x+10, y+5);
        if (hand == 0) box(x+9, 60, x+10, y);
        else box(x-10, y, x-9, 292);
        return new ScoreNoteEvent(0, x/(float) W, 4, hand, 2, y/(float) H, false, dots,
                beams, 0, beams > 0 ? 0 : 1, 1, 0, 0, 30, false, 0, false, 0, 0, 1,
                hand == 0 ? 1 : -1, ScoreNoteEvent.Kind.PITCHED);
    }

    private void rest(int x, int y) {
        box(x-7, y-3, x, y+3);
        box(x-11, y+13, x-4, y+19);
        for (int row = y-3; row <= y+38; row++) {
            int cx = x+9-(row-y)/3;
            box(cx-1, row, cx+1, row);
        }
    }

    private ScorePageInterpretation page(boolean duplicate) {
        Arrays.fill(gray, (byte) 255);
        var notes = List.of(note(26, 0, 0, 0), note(26, 1, 0, 0), note(180, 1, 2, 0),
                note(216, 0, 2, 0), note(216, 1, 2, 0).withFollowingRest(1),
                note(252, 0, 2, 1), note(288, 1, 2, 0));
        box(180, 60, 288, 68);
        box(180, 73, 288, 80);
        box(170, 272, 278, 279);
        box(170, 284, 278, 292);
        rest(180, 120);
        rest(288, 120);
        rest(252, 218);
        var rests = new ArrayList<ScoreRestEvent>();
        rests.add(new ScoreRestEvent(0, 252f/W, 238f/H, .12f, 1, 2, 1));
        rests.add(new ScoreRestEvent(0, 288f/W, 140f/H, .08f, 0, 2, .5));
        if (duplicate) rests.add(new ScoreRestEvent(0, 288f/W, 140f/H, .12f, 1, 2, 1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes, 0,
                List.of(), List.of(), List.of(new ScoreMeterChange(0, 2, 4)), rests);
    }

    @Test public void simultaneousBeamsResolveOneDisplacedRestOnlyOnce() {
        var score = page(true);
        var read = BeamedStaffRests.apply(score, gray, gray, W, H, STAFFS);
        for (var r : read.rests()) assertEquals(.25, r.durationBeats(), 0);
        assertEquals(3, read.rests().size());
        assertEquals(0, read.notes().get(5).augmentationDots());
        assertSame(read, BeamedStaffRests.apply(read, gray, gray, W, H, STAFFS));
    }

    @Test public void requireBothBulbsAnExtendedBeamAndTheConflictingOwner() {
        var score = page(false);
        assertSame(score, BeamedStaffRests.apply(score, gray, gray, W, H, STAFFS));
        score = page(true);
        byte[] noBulb = gray.clone();
        Arrays.fill(noBulb, 132 * W, 140 * W, (byte) 255);
        assertSame(score, BeamedStaffRests.apply(score, noBulb, gray, W, H, STAFFS));
        for (int i = 59; i <= 81; i++) Arrays.fill(gray, i*W+180, i*W+213, (byte) 255);
        assertSame(score, BeamedStaffRests.apply(score, gray, gray, W, H, STAFFS));
    }
}
