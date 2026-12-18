// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public class OctaveWindowTest {
    @Test public void highResolutionSystemDoesNotExhaustTheSmallGraph() {
        int w = 1728, h = 520;
        var staff = new PlayingTechniqueDetector.Staff(240, 336, 24, 0, 1);
        var region = new MeasureRegion(.10f, .92f, .25f, .80f);
        var notes = List.of(new ScoreNoteEvent(0, .3f, 2, 0, 1, .55f, false));
        byte[] paper = new byte[w * h];
        Arrays.fill(paper, (byte) 255);
        assertEquals(notes, OctaveMarkDetector.apply(List.of(), List.of(staff), List.of(region),
                notes, paper, w, h, paper.clone()));
    }

    @Test public void crossingTheWindowLimitRetainsInkThresholdAndOversizeAbstains() {
        int w = 1000, h = 651;
        byte[] pixels = new byte[w * h];
        Arrays.fill(pixels, (byte) 255);
        pixels[w + 1] = (byte) 165;
        pixels[w + 2] = (byte) 166;
        for (int right : new int[]{127, 128, 999}) {
            int bottom = right < 999 ? 127 : 649;
            var ink = RawNumeralComponents.captureWindow(pixels, w, h, 0, 0, right, bottom, 165);
            assertEquals(1, ink.components().size());
            assertEquals(1, ink.components().get(0).size());
        }
        assertNull(RawNumeralComponents.captureWindow(pixels, w, h, 0, 0, 999, 650, 165));
    }
}
