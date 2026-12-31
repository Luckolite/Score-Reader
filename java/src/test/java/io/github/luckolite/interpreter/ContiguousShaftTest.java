// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class ContiguousShaftTest {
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

    private static ScoreBeamSource.Column column(int id) {
        return new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, id)));
    }

    private static ScorePageInterpretation fragment(boolean quartet, boolean blocked) {
        var notes = new java.util.ArrayList<>(List.of(
                head(100, -2, 1, 1), head(100, 0, 1, 1), head(200, 0, 1, 1)));
        if (quartet) notes.addAll(List.of(head(300, 0, 1, 1), head(400, 0, 1, 1)));
        var columns = new java.util.ArrayList<ScoreBeamSource.Column>();
        for (int i = 1; i < notes.size(); i++) columns.add(column(i));
        var group = new ScoreBeamSource.Group("original", columns,
                java.util.Collections.nCopies(columns.size() - 1, 1), List.of());
        return score(notes.toArray(ScoreNoteEvent[]::new)).withBeamSource(
                ScoreBeamSource.capture(0, notes.size(), List.of(group), blocked ? List.of(column(0)) : List.of()));
    }

    private static byte[] rail(boolean quartet) {
        var ink = white();
        for (int i = 0; i < (quartet ? 4 : 2); i++) box(ink, 108 + 100 * i, 240, 3, 62);
        box(ink, 108, 240, quartet ? 303 : 103, 8);
        box(ink, 108, 300, 3, 17);
        box(ink, 80, 299, 43, 3);
        return ink;
    }

    @Test public void recoversOwnersWithoutChangingGroupIdentityOrNotes() {
        for (boolean quartet : List.of(false, true)) {
            var page = fragment(quartet, false);
            var ink = rail(quartet);
            var fixed = PrintedBeamCompletion.secondary(page, ink, ink.clone(), W, H, STAFFS);
            assertEquals(1, fixed.beamSource().groups().size());
            var group = fixed.beamSource().groups().get(0);
            assertEquals("original", group.id());
            assertEquals(page.beamSource().groups().get(0).bridges(), group.bridges());
            assertEquals(List.of(new ScoreBeamSource.Anchor(0, 0), new ScoreBeamSource.Anchor(0, 1)),
                    group.columns().get(0).members());
            assertEquals(page, fixed.withBeamSource(page.beamSource()));
            assertSame(fixed, PrintedBeamCompletion.secondary(fixed, ink, ink.clone(), W, H, STAFFS));
        }
    }

    @Test public void requiresContinuousShaftOnBothPlanesAndAnUnclaimedMember() {
        var page = fragment(false, false);
        var ink = rail(false);
        var broken = ink.clone();
        for (int y = 303; y < 315; y++)
            Arrays.fill(broken, y * W + 108, y * W + 111, (byte) 255);
        assertSame(page, PrintedBeamCompletion.secondary(page, ink, broken, W, H, STAFFS));
        assertSame(page, PrintedBeamCompletion.secondary(page, broken, ink, W, H, STAFFS));
        var blocked = fragment(false, true);
        assertSame(blocked, PrintedBeamCompletion.secondary(blocked, ink, ink.clone(), W, H, STAFFS));
    }
}
