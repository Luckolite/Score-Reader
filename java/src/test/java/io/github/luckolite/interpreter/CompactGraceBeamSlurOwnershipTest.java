// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompactGraceBeamSlurOwnershipTest {
    private static final int W = 220, H = 220;

    @Test
    public void thinShaftAndThreeSeparatedRailsOwnTheirContour() {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        var points = new ArrayList<PrintedSlurContours.Point>();
        for (int x = 88; x <= 112; x++) {
            int top = 122 + Math.round((x - 88) * .15f);
            for (int band = 0; band < 3; band++)
                for (int y = top + band * 7; y < top + band * 7 + 4; y++) gray[y * W + x] = 10;
            points.add(new PrintedSlurContours.Point(x, top + 15 + (x == 112 ? 6 : 0)));
        }
        drawHeadAndShaft(gray, 80, 156, 122);
        drawHeadAndShaft(gray, 104, 163, 126);
        var bow = new PrintedSlurContours.Bow(points, true, .26f, .07f);
        var track = StaffPitchTrack.fromVerifiedSamples(List.of(
                new float[] {0, 177, 14}, new float[] {W - 1, 177, 14}));
        var heads = List.of(
                new PrintedSlurOwners.GeometryHead(0, 80, 156, 0, 1, false),
                new PrintedSlurOwners.GeometryHead(1, 104, 163, 0, 1, false));
        var notes = List.of(note(.25f, 156, 0), note(.55f, 163, 1));
        var span = new ScoreSlurPages.Span("compact-rails",
                new ScoreSlurPages.Anchor(0, 0), new ScoreSlurPages.Anchor(0, 1),
                ScoreSlurSpan.Placement.ABOVE, ScoreSlurSpan.LineType.SOLID,
                List.of(new ScoreSlurSpan.ArcEvidence(0, .40f, .62f, .51f, .65f)));
        assertTrue(new ObservedStemBeam(notes, gray, W, H).owns(bow, span, heads, track));

        // Closed ink between the visible rails removes the ownership certificate.
        for (int x = 89; x <= 111; x++) {
            int top = 122 + Math.round((x - 88) * .15f);
            for (int y = top; y < top + 18; y++) gray[y * W + x] = 10;
        }
        assertFalse(new ObservedStemBeam(notes, gray, W, H).owns(bow, span, heads, track));
    }

    private static void drawHeadAndShaft(byte[] gray, int x, int y, int stemTop) {
        for (int row = y - 3; row <= y + 3; row++)
            Arrays.fill(gray, row * W + x - 7, row * W + x + 8, (byte) 5);
        for (int row = stemTop; row < y - 3; row++) gray[row * W + x + 8] = 25;
        gray[(y - 3) * W + x + 8] = (byte) 202;
    }

    private static ScoreNoteEvent note(float x, int y, int stem) {
        return new ScoreNoteEvent(0, x, 10, 0, 1, y / (float) H,
                false, 0, 3, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0,
                1, 0, 0, 30, false, 0, false, 0, 0, 1, stem);
    }
}
