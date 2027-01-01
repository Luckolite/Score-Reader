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

    private ScorePageInterpretation alternating(double first, boolean quarter) {
        Arrays.fill(gray, (byte) 255);
        var notes = List.of(note(42, 0, 0, 0), note(42, 1, 2, 0).withFollowingRest((float) first),
                note(102, 1, 2, quarter ? 0 : 1).withFollowingRest(quarter ? 1 : 0),
                note(162, 0, 0, 0), note(162, 1, 0, 0));
        box(32, 272, 134, 279);
        box(32, 284, 134, 292);
        rest(72, 200);
        rest(132, 200);
        var rests = new ArrayList<ScoreRestEvent>();
        rests.add(new ScoreRestEvent(0, 72f/W, 218f/H, .12f, 1, 2, first));
        if (quarter) rests.add(new ScoreRestEvent(0, 132f/W, 218f/H, .12f, 1, 2, 1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes, 0,
                List.of(), List.of(), List.of(new ScoreMeterChange(0, 2, 4)), rests);
    }

    @Test public void pairedSixteenthRestsResolveQuarterOrMissingTailAndBulbDot() {
        for (boolean quarter : new boolean[]{true, false}) {
            var score = alternating(quarter ? .25 : .5, quarter);
            var read = BeamedStaffRests.apply(score, gray, gray, W, H, STAFFS);
            assertEquals(2, read.rests().size());
            for (var r : read.rests()) assertEquals(.25, r.durationBeats(), 0);
            assertEquals(0, read.notes().get(2).augmentationDots());
            for (int i : new int[]{1, 2}) assertEquals(.25, read.notes().get(i).followingRestBeats(), 0);
            assertSame(read, BeamedStaffRests.apply(read, gray, gray, W, H, STAFFS));
        }
    }

    @Test public void alternatingNeedsBothPostsExtendedRailsAndNoSeparateDot() {
        var score = alternating(.5, false);
        box(116, 216, 119, 220);
        assertSame(score, BeamedStaffRests.apply(score, gray, gray, W, H, STAFFS));
        score = alternating(.5, false);
        for (int y = 272; y <= 279; y++) Arrays.fill(gray, y*W + 95, y*W + 135, (byte) 255);
        assertSame(score, BeamedStaffRests.apply(score, gray, gray, W, H, STAFFS));
        for (int x : new int[]{72, 132}) {
            score = alternating(.25, true);
            var damaged = gray.clone();
            for (int y = 197; y <= 203; y++) Arrays.fill(damaged, y*W + x-7, y*W + x+1, (byte) 255);
            assertSame(score, BeamedStaffRests.apply(score, damaged, gray, W, H, STAFFS));
            assertSame(score, BeamedStaffRests.apply(score, gray, damaged, W, H, STAFFS));
        }
    }

    @Test public void faintSourceRequiresPreparedContoursAndSharedTiming() {
        var score = alternating(.25, false);
        byte[] faint = gray.clone();
        for (int i = 0; i < 272*W; i++) if (faint[i] == 0) faint[i] = (byte) 170;
        var read = BeamedStaffRests.apply(score, gray, faint, W, H, STAFFS);
        assertEquals(2, read.rests().size());
        assertSame(score.rests().get(0), read.rests().get(0));
        assertSame(score, BeamedStaffRests.apply(score, faint, faint, W, H, STAFFS));
        var notes = new ArrayList<>(score.notes());
        notes.set(3, note(174, 0, 0, 0));
        var misaligned = score.withRestTiming(notes, score.rests());
        assertSame(misaligned, BeamedStaffRests.apply(misaligned, gray, gray, W, H, STAFFS));
    }

    @Test public void retainConflictingRestAndNoteHints() {
        var score = alternating(.5, false);
        var misplaced = score.withRests(List.of(new ScoreRestEvent(0, 83f/W, 218f/H, .12f, 1, 2, .5)));
        assertSame(misplaced, BeamedStaffRests.apply(misplaced, gray, gray, W, H, STAFFS));
        var disputed = score.withRests(List.of(new ScoreRestEvent(0, 72f/W, 218f/H, .12f, 1, 2, .25)));
        assertSame(disputed, BeamedStaffRests.apply(disputed, gray, gray, W, H, STAFFS));
    }
}
