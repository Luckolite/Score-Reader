// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class LongChordTiesTest {
    private static final int W = 800, H = 400;
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(0, .495f, 0, 1), new MeasureRegion(.505f, 1, 0, 1));
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(140, 220, 20, 0, 1));

    @Test public void completePairedArcsRecoverLongChordTiesAndAdjacentPitch() {
        var page = page(true);
        byte[] gray = image(true);
        var result = apply(page, gray, gray.clone());
        assertEquals(List.of(0, 4, 7, 0, 4, 7), result.notes().stream().map(ScoreNoteEvent::staffStep).toList());
        assertEquals(List.of(false, false, false, true, true, true), result.notes().stream()
                .map(ScoreNoteEvent::tiedFromPrevious).toList());
    }

    @Test public void absentExistingTieOrSecondRasterArcCannotAuthorizeLongRepair() {
        byte[] ink = image(true), noInk = image(false);
        var unanchored = page(false);
        var anchored = page(true);
        assertSame(unanchored, apply(unanchored, ink, ink.clone()));
        assertSame(anchored, apply(anchored, ink, noInk));
        assertSame(anchored, apply(anchored, noInk, noInk.clone()));
    }

    private static ScorePageInterpretation page(boolean anchor) {
        return new ScorePageInterpretation(BARS, List.of(
                note(0, 0, 220, false), note(0, 4, 180, false), note(0, 7, 150, false),
                note(1, 0, 220, anchor), note(1, 3, 184, false), note(1, 7, 150, false)));
    }

    private static ScoreNoteEvent note(int bar, int step, int y, boolean tied) {
        float pos = bar == 0 ? 180f / 396 : 216f / 396;
        return new ScoreNoteEvent(bar, pos, step, 0, 1, y / (float)H, tied, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2, 1, 0, 0, 30,
                false, 0, false, 0, 0, 1, 1);
    }

    private static byte[] image(boolean arcs) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte)255);
        for (int y = 140; y <= 220; y += 20) Arrays.fill(gray, y * W, (y + 1) * W, (byte)0);
        if (arcs) {
            arc(gray, 150, 150, -.5f, 1.9f);
            arc(gray, 180, 184, .25f, 1.3f);
        }
        return gray;
    }

    private static void arc(byte[] gray, float y1, float y2, float offset, float bend) {
        for (int x = 205; x <= 595; x++) {
            float t = (x - 180) / 440f;
            int y = Math.round(y1 + (y2 - y1) * t - 20 * (offset + bend * 4 * t * (1 - t)));
            for (int i = -1; i <= 1; i++) gray[(y + i) * W + x] = 0;
        }
    }

    private static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] a, byte[] b) {
        return PrintedBarlineTies.apply(page, a, b, W, H, STAFFS);
    }
}
