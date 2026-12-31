// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class AdjacentPhraseTest {
    private static boolean detects(boolean above, boolean broken, boolean straight,
            boolean tied, boolean raw, boolean symbol, boolean extraHead, boolean samePitch) {
        int w = 256, h = 256;
        byte[] gray = new byte[w * h], labels = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        int side = above ? -1 : 1;
        for (int y = 72; y <= 136; y += 16) {
            Arrays.fill(gray, y * w, (y + 2) * w, (byte) 64);
        }
        for (int x = 76; x <= 132; x++) {
            if (broken && x >= 100 && x <= 108) continue;
            double t = (x - 76) / 56.;
            int y = (int) Math.round(88 + (above ? 24 : 48) * t
                    + side * (20 + (straight ? 0 : 52 * t * (1 - t))));
            for (int i = -2; i <= 2; i++) {
                int p = (y + i) * w + x;
                gray[p] = 70;
                if (symbol) labels[p] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        var track = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[]{0, 136, 16}, new float[]{w - 1, 136, 16}));
        var heads = new ArrayList<PrintedSlurOwners.GeometryHead>();
        var notes = new ArrayList<ScoreNoteEvent>();
        heads.add(new PrintedSlurOwners.GeometryHead(0, 76, 88, 0, 1));
        heads.add(new PrintedSlurOwners.GeometryHead(1, 132, 136, 0, 1));
        notes.add(new ScoreNoteEvent(0, .25f, 6, 0, 1, 88f / h, false, 0, 1));
        notes.add(new ScoreNoteEvent(0, .5f, samePitch ? 6 : 0, 0, 1, 136f / h, tied, 0, 1));
        if (extraHead) {
            heads.add(new PrintedSlurOwners.GeometryHead(2, 132, 152, 0, 1));
            notes.add(new ScoreNoteEvent(0, .5f, -2, 0, 1, 152f / h, false, 0, 1));
        }
        var frame = new PrintedSlurPageCapture.Frame<>(0, 0, w - 1, h - 1, track, heads);
        byte[] original = gray.clone();
        if (!raw) Arrays.fill(original, (byte) 255);
        return !PrintedSlurPageCapture.adjacentArcs(frame, notes, gray, original, labels,
                w, h, new long[]{100000}).isEmpty();
    }

    @Test public void steepArcCrossesStaffRulesOnEitherSide() {
        for (boolean above : List.of(true, false))
            assertTrue(detects(above, false, false, false, true, true, false, false));
    }

    @Test public void requiresTheSameContinuousCurveInBothPlanesAndLabels() {
        assertFalse(detects(false, true, false, false, true, true, false, false));
        assertFalse(detects(false, false, true, false, true, true, false, false));
        assertFalse(detects(false, false, false, false, false, true, false, false));
        assertFalse(detects(false, false, false, false, true, false, false, false));
    }

    @Test public void neverRedirectsTieOrAmbiguousChord() {
        assertFalse(detects(false, false, false, true, true, true, false, false));
        assertFalse(detects(false, false, false, false, true, true, true, false));
        assertFalse(detects(false, false, false, false, true, true, false, true));
    }

    @Test public void fadedFrameNeedsFiveIndependentRulesOnBothPlanes() {
        int width = 400, height = 240;
        var staff = new PlayingTechniqueDetector.Staff(64, 128, 16, 0, 1);
        byte[] gray = new byte[width * height], labels = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        for (int y = 64; y <= 128; y += 16) {
            Arrays.fill(gray, y * width, (y + 1) * width, (byte) 202);
            Arrays.fill(labels, y * width, (y + 1) * width, OmrMeasurePostProcessor.STAFF);
        }
        byte[] original = gray.clone();
        var track = PrintedSlurFrames.faintSolo(gray, original, labels, width, height, staff);
        assertNotNull(track);
        assertArrayEquals(new float[] {128, 16}, track.at(150), .01f);
        assertNull(PrintedSlurFrames.faintSolo(gray, original, new byte[gray.length], width, height, staff));
        Arrays.fill(original, 48 * width, 49 * width, (byte) 202);
        assertNull(PrintedSlurFrames.faintSolo(gray, original, labels, width, height, staff));
        Arrays.fill(original, 48 * width, 65 * width, (byte) 255);
        assertNull(PrintedSlurFrames.faintSolo(gray, original, labels, width, height, staff));
    }

    @Test public void fadedFrameRejectsOverlappingColumns() {
        var staff = new PlayingTechniqueDetector.Staff(72, 136, 16, 0, 1);
        var first = new PrintedSlurOwners.GeometryHead(0, 70, 98, 0, 1);
        var last = new PrintedSlurOwners.GeometryHead(1, 132, 136, 0, 1);
        assertTrue(PrintedSlurFrames.singleLine(staff, List.of(first, last)));
        var held = new PrintedSlurOwners.GeometryHead(2, 129, 64, 0, 1);
        assertFalse(PrintedSlurFrames.singleLine(staff, List.of(first, last, held)));
    }
}
