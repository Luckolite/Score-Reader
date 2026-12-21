// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PairedDottedQuarterBeamsTest {
    private static final int W = 580, H = 400;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(128, 208, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(272, 352, 20, 1, 2));

    @Test public void thickRailAndOpposingPrintedDotsRecoverChordDurations() {
        var page = page();
        byte[] ink = ink(true, true, false, false);
        var result = PairedDottedQuarterBeams.apply(page, ink, ink.clone(), W, H, STAFFS);
        assertEquals(page.notes().size(), result.notes().size());
        assertTrue(result.notes().stream().filter(n -> n.staffIndex() == 0)
                .allMatch(n -> n.beamCount() == 2 && n.stemDirection() == 1 && n.augmentationDots() == 0));
        assertEquals(2, result.beamSource().groups().size());
        assertTrue(result.beamSource().groups().stream().allMatch(g -> g.columns().size() == 6
                && g.bridges().equals(List.of(3, 3, 3, 3, 3))));
    }

    @Test public void missingRailOrPulseCannotOverwriteTheModel() {
        var page = page();
        byte[] complete = ink(true, true, false, false), single = ink(false, true, false, false);
        assertSame(page, PairedDottedQuarterBeams.apply(page, complete, single, W, H, STAFFS));
        byte[] noDots = ink(true, false, false, false);
        assertSame(page, PairedDottedQuarterBeams.apply(page, noDots, noDots.clone(), W, H, STAFFS));
        byte[] uninterrupted = ink(true, true, false, true);
        assertSame(page, PairedDottedQuarterBeams.apply(page, uninterrupted, uninterrupted.clone(), W, H, STAFFS));
    }

    @Test public void actualUpperDotPreventsRegularizingItsPulse() {
        var page = page();
        byte[] ink = ink(true, true, true, false);
        var result = PairedDottedQuarterBeams.apply(page, ink, ink.clone(), W, H, STAFFS);
        assertEquals(1, result.notes().get(2).augmentationDots());
        assertEquals(1, result.beamSource().groups().size());
        assertEquals(6, result.beamSource().groups().get(0).columns().size());
    }

    private static ScorePageInterpretation page() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 12; i++) {
            int x = 48 + 44 * i;
            if (i % 3 == 0) notes.add(note(x, 188, 2, 0, 2, 0, 0, 1));
            notes.add(note(x, 168, 4, 0, i % 3 == 1 ? 1 : 2, i == 1 ? 1 : 0, 0, 1));
        }
        notes.add(note(48, 300, 5, 1, 0, 1, 1, -1));
        notes.add(note(48 + 44 * 6, 300, 5, 1, 0, 1, 1, -1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .95f)), notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(), List.of()));
    }

    private static ScoreNoteEvent note(int x, int y, int step, int staff, int beams, int dots,
            float duration, int stem) {
        return new ScoreNoteEvent(0, x / (float) W, step, staff, 2, y / (float) H,
                false, dots, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration, 1, 0, 0,
                30, false, 0, false, 0, 0, 1, stem);
    }

    private static byte[] ink(boolean secondRail, boolean bassDots, boolean upperDot, boolean continuous) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int i = 0; i < 12; i++) {
            int x = 56 + 44 * i;
            for (int y = 92; y <= (i % 3 == 0 ? 188 : 168); y++) gray[y * W + x] = 0;
        }
        for (int pulse = 0; pulse < 2; pulse++) {
            int from = 56 + 44 * pulse * 6, to = from + 44 * 5;
            if (continuous && pulse == 0) to += 44;
            for (int rail = 0; rail < (secondRail ? 2 : 1); rail++) {
                int y = 92 + rail * 19;
                for (int row = y - 4; row <= y + 4; row++)
                    Arrays.fill(gray, row * W + from, row * W + to + 1, (byte) 0);
            }
            if (bassDots) dot(gray, from + 19, 298);
        }
        if (upperDot) dot(gray, 48 + 44 + 27, 163);
        else dot(gray, 48 + 44 + 27, 163, 1);
        return gray;
    }

    private static void dot(byte[] gray, int x, int y) { dot(gray, x, y, 4); }

    private static void dot(byte[] gray, int x, int y, int radius) {
        for (int dy = -radius; dy <= radius; dy++) for (int dx = -radius; dx <= radius; dx++)
            if (Math.abs(dx) + Math.abs(dy) <= radius * 1.5f) gray[(y + dy) * W + x + dx] = 0;
    }
}
