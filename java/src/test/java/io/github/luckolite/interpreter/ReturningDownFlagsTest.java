// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class ReturningDownFlagsTest {
    private static final int W = 600, H = 180;
    private final byte[] gray = new byte[W*H];
    private final List<PlayingTechniqueDetector.Staff> staff = List.of(
            new PlayingTechniqueDetector.Staff(50, 130, 20, 0, 1));

    private void fill(int x, int y, int w, int h) {
        for (int v = y; v < y+h; v++) Arrays.fill(gray, v*W+x, v*W+x+w, (byte)0);
    }

    private void curl(int x) {
        fill(x-9, 79, 20, 7);
        fill(x-12, 82, 6, 18);
    }

    private ScorePageInterpretation example(boolean trailing) {
        Arrays.fill(gray, (byte)255);
        var notes = new ArrayList<ScoreNoteEvent>();
        var measures = new ArrayList<MeasureRegion>();
        for (int m = 0; m < 2; m++) {
            measures.add(new MeasureRegion(m*.5f, (m+1)*.5f, .2f, .8f));
            for (int i = 0; i < 2; i++) {
                int x = (m == 0 ? 150 : 350) + i*64;
                notes.add(new ScoreNoteEvent(m, (x-m*300)/300f, 6, 0, 1, 70f/H, false, 0,
                        2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1));
                fill(x-10, 70, 2, 53);
                fill(x-9, 62, 19, 16);
                for (int j = 1; j <= 19; j++) fill(x-10+j, 116-Math.round(.75f*j), 1, 10);
            }
        }
        curl(60);
        if (trailing) curl(520);
        return new ScorePageInterpretation(measures, notes);
    }

    @Test public void mirroredRestClocksAgreeWithStraightFlags() {
        var page = example(true);
        var edited = ReturningDownFlags.apply(page, gray, W, H, staff);
        assertEquals(List.of(new ScoreMeterChange(0, 2, 4)), edited.meterChanges());
        assertEquals(2, edited.rests().size());
        assertEquals(4, edited.notes().size());
        assertTrue(edited.notes().stream().allMatch(n -> n.beamCount() == 1));
        assertEquals(1, edited.notes().get(0).leadingRestBeats(), 0);
        assertEquals(1, edited.notes().get(3).followingRestBeats(), 0);
    }

    @Test public void loneCurlAndExplicitMeterCannotBeOverwritten() {
        var page = example(false);
        assertSame(page, ReturningDownFlags.apply(page, gray, W, H, staff));
        var explicit = example(true).withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        assertSame(explicit, ReturningDownFlags.apply(explicit, gray, W, H, staff));
    }

    @Test public void blankOrClippedPaperCannotConfirmAFlag() {
        Arrays.fill(gray, (byte)255);
        assertEquals(0, ReturningDownFlags.count(gray, W, H, 200, 80, 20));
        assertEquals(0, ReturningDownFlags.count(gray, W, H, 10, 80, 20));
        assertEquals(0, ReturningDownFlags.count(gray, W, H, 200, H-1, 20));
    }
}
