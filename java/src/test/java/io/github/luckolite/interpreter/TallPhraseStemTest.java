// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class TallPhraseStemTest {
    private static boolean owns(boolean stem, int rise, boolean rival) {
        int w = 430, h = 300;
        byte[] gray = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        var track = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[] {0, 208, 16}, new float[] {w - 1, 208, 16}));
        var heads = new ArrayList<PrintedSlurOwners.Head>();
        heads.add(new PrintedSlurOwners.Head(0, 60, 75 + rise, 0, 1, 0, 0, 60));
        heads.add(new PrintedSlurOwners.Head(1, 365, 96, 0, 1, 0, 720, 68));
        if (rival) heads.add(new PrintedSlurOwners.Head(2, 60, 75 + rise + 4, 0, 1, 0, 0, 59));
        if (stem) for (int y = 90; y <= 75 + rise; y++) gray[y * w + 70] = 0;
        var points = new ArrayList<PrintedSlurContours.Point>();
        for (int x = 70; x <= 365; x++) {
            float t = (x - 70) / 295f;
            points.add(new PrintedSlurContours.Point(x, 75 - 120 * t * (1 - t)));
        }
        var bow = new PrintedSlurContours.Bow(points, true, 1.875f, 0);
        return PrintedSlurOwners.bind("tall", 0, bow, heads, gray, w, h, track).span().isPresent();
    }

    @Test public void exposedStemExtendsLongPhraseReach() {
        assertTrue(owns(true, 144, false));
        assertFalse(owns(false, 144, false));
        assertFalse(owns(true, 165, false));
        assertFalse(owns(true, 144, true));
    }
}
