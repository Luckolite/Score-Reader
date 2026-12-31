// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class ClosedBeamPairTest {
    private static final int W = 500, H = 500;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(10, 74, 16, 0, 1),
            new PlayingTechniqueDetector.Staff(116, 180, 16, 0, 3),
            new PlayingTechniqueDetector.Staff(236, 300, 16, 1, 3),
            new PlayingTechniqueDetector.Staff(396, 460, 16, 2, 3));

    private static ScoreNoteEvent head(int x, int step, int beams, int stem) {
        return new ScoreNoteEvent(0, x / (float) W, step, 1, 3, (300 - step * 8f) / H,
                false, 0, beams, 2, 0).withStemDirection(stem);
    }

    private static ScorePageInterpretation score(ScoreNoteEvent... notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(notes))
                .withBeamSource(ScoreBeamSource.capture(0, notes.length, List.of(), List.of()));
    }

    private static void box(byte[] ink, int x, int y, int w, int h) {
        for (int i = 0; i < h; i++) Arrays.fill(ink, (y + i) * W + x, (y + i) * W + x + w, (byte) 0);
    }

    private static byte[] white() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        return ink;
    }

    @Test public void completesChordOnlyOnAClosedBeam() {
        var page = score(head(100, -2, 1, 1), head(100, 0, 1, 1), head(100, 4, 1, 1), head(200, 4, 1, 1));
        var ink = white();
        box(ink, 108, 211, 3, 108);
        box(ink, 208, 211, 3, 60);
        box(ink, 108, 211, 103, 8);
        box(ink, 0, 214, W, 2);
        var fixed = PrintedBeamCompletion.secondary(page, ink, ink.clone(), W, H, STAFFS);
        var group = fixed.beamSource().groups().get(0);
        assertEquals(List.of(1), group.bridges());
        assertEquals(3, group.columns().get(0).members().size());
        assertEquals(page, fixed.withBeamSource(page.beamSource()));
        box(ink, 208, 211, 85, 8);
        assertSame(page, PrintedBeamCompletion.secondary(page, ink, ink.clone(), W, H, STAFFS));
    }

    @Test public void inferShaftOnlyWithBothRastersAndOneKnownDirection() {
        var page = score(head(100, 0, 1, 0), head(200, 0, 1, 1));
        var ink = white();
        box(ink, 108, 244, 3, 58);
        box(ink, 208, 244, 3, 58);
        var noRail = ink.clone();
        box(ink, 108, 244, 103, 8);
        assertSame(page, PrintedBeamCompletion.secondary(page, noRail, ink, W, H, STAFFS));
        assertEquals(1, PrintedBeamCompletion.secondary(page, ink, ink.clone(), W, H, STAFFS)
                .beamSource().groups().size());
        var unknown = score(head(100, 0, 1, 0), head(200, 0, 1, 0));
        assertSame(unknown, PrintedBeamCompletion.secondary(unknown, ink, ink.clone(), W, H, STAFFS));
    }

    @Test public void keepsOpposedQuarterOutOfTheBeam() {
        var page = score(head(100, 2, 0, -1), head(100, 2, 1, 1), head(200, 6, 1, 1));
        var ink = white();
        box(ink, 90, 284, 3, 50);
        box(ink, 108, 204, 3, 82);
        box(ink, 208, 204, 3, 50);
        box(ink, 108, 204, 103, 8);
        var fixed = PrintedBeamCompletion.secondary(page, ink, ink.clone(), W, H, STAFFS);
        var group = fixed.beamSource().groups().get(0);
        assertEquals(List.of(new ScoreBeamSource.Anchor(0, 1)), group.columns().get(0).members());
    }

    @Test public void reachesLongOuterShaftOnlyIfItConnectsToTheSameBeam() {
        var page = score(head(100, 0, 1, 1), head(200, 8, 1, 1));
        var ink = white();
        box(ink, 108, 196, 3, 107);
        box(ink, 208, 196, 3, 43);
        box(ink, 108, 196, 103, 8);
        assertEquals(1, PrintedBeamCompletion.secondary(page, ink, ink.clone(), W, H, STAFFS)
                .beamSource().groups().size());
        for (int y = 210; y < 250; y++)
            Arrays.fill(ink, y * W + 108, y * W + 111, (byte) 255);
        assertSame(page, PrintedBeamCompletion.secondary(page, ink, ink.clone(), W, H, STAFFS));
    }
}
