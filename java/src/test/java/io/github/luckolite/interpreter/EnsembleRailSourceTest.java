// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class EnsembleRailSourceTest {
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

    @Test public void closedQuartetUnifiesFragmentsWithoutChangingVoices() {
        var ink = white();
        box(ink, 49, 210, 340, 8);
        for (int x : new int[] {40, 152, 264, 376}) box(ink, x + 9, 210, 3, 92);
        var page = score(head(40, 0, 1, 1), head(152, 0, 1, 1), head(264, 4, 1, 1),
                head(264, 0, 1, 1), head(376, 0, 1, 1));
        var prior = new ScoreBeamSource.Group("fragment", List.of(
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 2))),
                new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 4)))), List.of(1), List.of());
        page = page.withBeamSource(ScoreBeamSource.capture(0, 5, List.of(prior), List.of()));
        var fixed = PrintedBeamCompletion.secondary(page, ink, ink.clone(), W, H, STAFFS);
        assertEquals(page, fixed.withBeamSource(page.beamSource()));
        assertEquals(1, fixed.beamSource().groups().size());
        var group = fixed.beamSource().groups().get(0);
        assertEquals(List.of(1, 1, 1), group.bridges());
        assertEquals(2, group.columns().get(2).members().size());
        assertSame(fixed, PrintedBeamCompletion.secondary(fixed, ink, ink.clone(), W, H, STAFFS));
        var missing = ink.clone();
        for (int y = 236; y < 295; y++) Arrays.fill(missing, y * W + 161, y * W + 164, (byte) 255);
        assertSame(page, PrintedBeamCompletion.secondary(page, ink, missing, W, H, STAFFS));
    }

    @Test public void neutralRatioCannotHideACompleteRailAndRealTupletsStaySeparate() {
        var ink = white();
        box(ink, 49, 210, 340, 8);
        for (int x : new int[] {40, 152, 264, 376}) box(ink, x + 9, 210, 3, 92);
        for (int ratio : new int[] {2, 3}) {
            var page = score(head(40, 0, 1, 1), head(152, 0, 1, 1).withTupletRatio(ratio, 2),
                    head(264, 0, 1, 1).withTupletRatio(ratio, 2), head(376, 0, 1, 1));
            var fixed = PrintedBeamCompletion.secondary(page, ink, ink.clone(), W, H, STAFFS);
            assertEquals(page, fixed.withBeamSource(page.beamSource()));
            assertEquals(ratio == 2 ? 1 : 0, fixed.beamSource().groups().size());
        }
    }

    @Test public void missingFlagNeedsBothWrittenEighthAndItsOwnShaft() {
        var ink = white();
        box(ink, 39, 339, 190, 8);
        for (int x : new int[] {50, 112, 174, 236}) box(ink, x - 11, 260, 3, 86);
        var page = score(head(50, 0, 1, -1), head(112, 5, 0, -1).withBeamAndStem(0, -1, 1),
                head(174, 4, 1, -1), head(236, 4, 1, -1), head(298, 4, 0, -1).withBeamAndStem(0, -1, 1),
                head(422, 0, 0, 1).withBeamAndStem(0, 1, 1));
        var meter = page.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        var fixed = PrintedBeamCompletion.secondary(meter, ink, ink.clone(), W, H, STAFFS);
        assertEquals(1, fixed.beamSource().groups().size());
        assertEquals(List.of(1, 1, 1), fixed.beamSource().groups().get(0).bridges());
        assertEquals(meter, fixed.withBeamSource(meter.beamSource()));
        var longer = page.withMeterChanges(List.of(new ScoreMeterChange(0, 9, 8)));
        assertSame(longer, PrintedBeamCompletion.secondary(longer, ink, ink.clone(), W, H, STAFFS));
        var erased = ink.clone();
        for (int y = 263; y < 335; y++) Arrays.fill(erased, y * W + 101, y * W + 104, (byte) 255);
        assertSame(meter, PrintedBeamCompletion.secondary(meter, ink, erased, W, H, STAFFS));
    }

    @Test public void wholeRunNeedsBothRailsAcrossEveryInterval() {
        var page = score(head(80, 2, 2, 1), head(140, 2, 2, 0), head(200, 2, 2, 1), head(260, 2, 2, 1));
        var ink = white();
        for (int x = 88; x <= 268; x += 60) box(ink, x, 214, 3, 72);
        box(ink, 88, 214, 181, 8);
        box(ink, 88, 227, 121, 8);
        var partial = ink.clone();
        box(ink, 208, 227, 61, 8);
        assertSame(page, PrintedBeamCompletion.secondary(page, ink, partial, W, H, STAFFS));
        assertSame(page, PrintedBeamCompletion.secondary(page, ink, ink.clone(), W, H, STAFFS.subList(0, 3)));
        var missingStem = ink.clone();
        for (int y = 235; y < 284; y++)
            Arrays.fill(missingStem, y * W + 148, y * W + 151, (byte) 255);
        assertSame(page, PrintedBeamCompletion.secondary(page, ink, missingStem, W, H, STAFFS));
        var fixed = PrintedBeamCompletion.secondary(page, ink, ink.clone(), W, H, STAFFS);
        assertEquals(List.of(3, 3, 3), fixed.beamSource().groups().get(0).bridges());
        assertEquals(page, fixed.withBeamSource(page.beamSource()));
        assertSame(fixed, PrintedBeamCompletion.secondary(fixed, ink, ink.clone(), W, H, STAFFS));
    }

    @Test public void opposedStemAndChordKeepIndependentBeams() {
        var page = score(head(120, 4, 1, 1), head(120, 1, 2, -1), head(200, 1, 2, -1),
                head(280, 4, 1, 1), head(280, 0, 1, 1));
        var ink = white();
        box(ink, 110, 292, 3, 60);
        box(ink, 190, 292, 3, 60);
        box(ink, 110, 344, 83, 8);
        box(ink, 110, 331, 83, 8);
        box(ink, 128, 211, 3, 60);
        box(ink, 288, 211, 3, 91);
        var broken = ink.clone();
        box(ink, 128, 211, 163, 8);
        var fixed = PrintedBeamCompletion.secondary(page, ink, ink.clone(), W, H, STAFFS);
        var groups = fixed.beamSource().groups();
        assertEquals(List.of(3), groups.get(0).bridges());
        assertEquals(List.of(1), groups.get(1).bridges());
        assertEquals(2, groups.get(1).columns().get(1).members().size());
        assertEquals(1, PrintedBeamCompletion.secondary(page, ink, broken, W, H, STAFFS)
                .beamSource().groups().size());
    }
}
