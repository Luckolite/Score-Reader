// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class QuarterRestOwnershipTest {
    private static byte[] page(int gap, boolean clef, boolean complete) {
        int w = 10 * gap, center = 5 * gap;
        byte[] gray = new byte[w * w];
        Arrays.fill(gray, (byte) 255);
        int axis = center - Math.round(.55f * gap);
        for (int r = center - 2 * gap; r <= center + 2 * gap; r++) {
            float dy = (r - center) / (float) gap;
            int at = r * w + axis;
            if (clef) {
                if (complete || dy < 0) gray[at] = 0;
                Arrays.fill(gray, at - Math.round(.61f * gap), at - Math.round(.32f * gap), (byte) 0);
                if (Math.abs(dy) < .4f) Arrays.fill(gray, at, r * w + center + 1, (byte) 0);
                if (Math.abs(dy) < 1) gray[r * w + center + Math.round(.49f * gap)] = 0;
            } else if (dy <= 1) {
                gray[at] = 0;
                if (dy < -.8f && dy >= -1.25f) gray[at + Math.round(.6f * gap)] = 0;
                if (dy > -.6f && dy < .4f) gray[at + gap] = 0;
                if (complete && dy > .5f) Arrays.fill(gray, at, at + gap, (byte) 0);
            }
        }
        return gray;
    }

    private static boolean owns(int gap, boolean edge, byte[] paper, byte[] source, int stem) {
        var staff = new SixteenthRestDetector.Staff(3 * gap, 7 * gap, gap, 2, 3);
        var bar = new MeasureRegion(edge ? .3f : 0, edge ? .7f : 1, 0, 1);
        var note = new ScoreNoteEvent(0, .5f, 7, 2, 3, .3f, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(stem);
        return RestShaftEvidence.ownsQuarter(paper, source, gap * 10, gap * 10, 5 * gap,
                5 * gap, staff, 0, bar, edge ? List.of() : List.of(note));
    }

    @Test public void pairedSpinesNeedBothHalvesNearBoundary() {
        for (int g : new int[]{10, 12, 16, 20}) {
            var full = page(g, true, true);
            var partial = page(g, true, false);
            assertTrue(owns(g, true, full, full, 0));
            assertFalse(owns(g, true, partial, partial, 0));
            assertFalse(owns(g, true, full, partial, 0));
            assertFalse(owns(g, false, full, full, 0));
        }
    }

    @Test public void descendingFlagNeedsMatchingStemAndShoulder() {
        for (int g : new int[]{10, 12, 16, 20}) {
            var full = page(g, false, true);
            var partial = page(g, false, false);
            assertTrue(owns(g, false, full, full, -1));
            assertTrue(owns(g, false, full, full, 0));
            assertFalse(owns(g, false, partial, partial, -1));
            assertFalse(owns(g, false, full, partial, -1));
            assertFalse(owns(g, false, full, full, 1));
            assertFalse(owns(g, true, full, full, -1));
        }
    }

    @Test public void curvedVoiceUsesVerifiedRestColumnAndPreservesOppositeVoices() {
        var staff = new OmrScoreInterpreter.Staff(120, 160, 10);
        staff.index = 1;
        staff.count = 2;
        staff.bowedPair = StaffPitchTrack.fromVerifiedSamples(List.of(
                new float[] {100, 120, 10}, new float[] {300, 100, 10}));
        var bars = List.of(new MeasureRegion(.2f, .8f, 0, 1));
        var centered = new ScoreRestEvent(0, .1f, .49f, .15f, 1, 2, 1);
        var raised = new ScoreRestEvent(0, .1f, .38f, .15f, 1, 2, 1);
        var outside = new ScoreRestEvent(0, .98f, .49f, .15f, 1, 2, 1);
        assertTrue(StaffHeadAssignment.restSharesStemVoice(staff, centered, bars, 500, 200, 140, 10, 1));
        assertFalse(StaffHeadAssignment.restSharesStemVoice(staff, raised, bars, 500, 200, 140, 10, 1));
        assertFalse(StaffHeadAssignment.restSharesStemVoice(staff, outside, bars, 500, 200, 140, 10, 1));
        staff.bowedPair = null;
        assertFalse(StaffHeadAssignment.restSharesStemVoice(staff, centered, bars, 500, 200, 140, 10, 1));
    }
}
