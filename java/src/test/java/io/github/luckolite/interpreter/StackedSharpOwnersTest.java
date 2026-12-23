// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class StackedSharpOwnersTest {
    private static final int WIDTH = 960, HEIGHT = 400;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(250, 330, 20, 1, 2));

    private static ScorePageInterpretation page() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int x : new int[]{80, 180}) for (int step : new int[]{2, 4, 6})
            notes.add(new ScoreNoteEvent(0, x / (float) WIDTH, step, 0, 2,
                    (160 - 10 * step) / (float) HEIGHT, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_SHARP, 1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)), notes);
    }

    private static void sharp(byte[] gray, int x, int y) {
        for (int d : new int[]{-5, 5}) for (int row = y - 25; row <= y + 25; row++)
            Arrays.fill(gray, row * WIDTH + x + d - 1, row * WIDTH + x + d + 2, (byte) 0);
        for (int d : new int[]{-10, 10}) for (int row = y + d - 1; row <= y + d + 1; row++)
            Arrays.fill(gray, row * WIDTH + x - 10, row * WIDTH + x + 11, (byte) 0);
    }

    @Test public void twoSharpsAroundAnUnmarkedThirdDoNotSupplyItsAccidental() {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        sharp(ink, 50, 100);
        sharp(ink, 26, 140);
        var score = page();
        var changed = StackedSharpOwners.apply(score, ink, ink, WIDTH, HEIGHT, STAFFS);
        assertEquals(List.of(1, 2, 1, 1, 2, 1),
                changed.notes().stream().map(ScoreNoteEvent::writtenAccidental).toList());
    }

    @Test public void aRealSharpOrMissingNeighborBlocksTheCorrection() {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        sharp(ink, 50, 100);
        var score = page();
        assertSame(score, StackedSharpOwners.apply(score, ink, ink, WIDTH, HEIGHT, STAFFS));
        sharp(ink, 26, 140);
        sharp(ink, 150, 120);
        assertSame(score, StackedSharpOwners.apply(score, ink, ink, WIDTH, HEIGHT, STAFFS));
    }
}
