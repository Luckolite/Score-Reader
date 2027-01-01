// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DottedFlagClosureTest {
    private static final int W = 400, H = 480;
    private final byte[] ink = new byte[W * H];
    private final List<PlayingTechniqueDetector.Staff> lines = new ArrayList<>();

    public DottedFlagClosureTest() {
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 3; i++)
            lines.add(new PlayingTechniqueDetector.Staff(50 + i * 140, 114 + i * 140, 16, i, 3));
    }

    private ScoreNoteEvent note(float x, int step, int flags, int stem) {
        return new ScoreNoteEvent(0, x, step, 1, 3, (254f - step * 8) / H, false,
                0, flags, 2, flags == 0 ? 1 : 0).withStemDirection(stem);
    }

    private ScorePageInterpretation score(List<ScoreNoteEvent> notes, double rest) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)))
                .withRests(List.of(new ScoreRestEvent(0, .1f, .5f, .05f, 1, 3, rest)));
    }

    private ScorePageInterpretation read(ScorePageInterpretation page) {
        return DottedFlagClosure.apply(page, ink, W, H, lines);
    }

    private ScorePageInterpretation flagged(int stem, double rest) {
        return score(List.of(note(.3f, 4, 1, 1).withLeadingRest(.875f),
                note(.3f, 0, 1, stem).withLeadingRest(.875f), note(.6f, 3, 0, 1)), rest);
    }

    private void band(int y) {
        for (int j = y; j < y + 4; j++) Arrays.fill(ink, j * W + 132, j * W + 140, (byte) 0);
    }

    @Test public void threeFlagsOnOneShaftCloseThePulse() {
        var page = flagged(1, .875);
        band(190);
        band(179);
        assertSame(page, read(page));
        band(168);
        var result = read(page);
        assertEquals(3, result.notes().get(0).beamCount());
        assertEquals(3, result.notes().get(1).beamCount());
        assertSame(result, read(result));
    }

    @Test public void oppositeStemsAndConflictingRestRejectCorrection() {
        band(190);
        band(179);
        band(168);
        var independent = flagged(-1, .875);
        assertSame(independent, read(independent));
        var differentRest = flagged(1, .5);
        assertSame(differentRest, read(differentRest));
    }

    @Test public void detachedHeadSharesTwoAnchoredFlagsBeforeSilence() {
        var notes = List.of(note(.1f, 2, 0, 1), note(.7f, 7, 2, 0).withFollowingRest(.5f),
                note(.7f, 4, 1, -1).withFollowingRest(.5f), note(.7f, 1, 1, -1).withFollowingRest(.5f));
        var result = read(score(notes, .5));
        assertEquals(1, result.notes().get(1).beamCount());
        assertEquals(.5, result.notes().get(1).followingRestBeats(), 0);
    }

    @Test public void shortBeamNeedsThickBandsAndFollowingDownStem() {
        var score = score(List.of(note(.3f, 4, 2, 0).withLeadingRest(.875f),
                note(.55f, 3, 1, -1), note(.75f, 2, 1, -1)), .875);
        assertSame(score, read(score));
        for (int offset : new int[]{25, 39, 53})
            for (int y = 222 + offset; y < 232 + offset; y++)
                Arrays.fill(ink, y * W + 115, y * W + 130, (byte) 0);
        assertEquals(3, read(score).notes().get(0).beamCount());
    }

    private ScorePageInterpretation paired(int direction, boolean shortLast) {
        var notes = List.of(
                new ScoreNoteEvent(0, .2f, 4, 0, 1, .5f, false, 1, 1, 2, 0),
                new ScoreNoteEvent(0, .5f, 5, 0, 1, .5f, false, 0, 1, 2, 0)
                        .withStemDirection(direction),
                new ScoreNoteEvent(0, .8f, 6, 0, 1, .5f, false, 0, shortLast ? 1 : 0, 2, shortLast ? 0 : 1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    private ScorePageInterpretation hooks(ScorePageInterpretation p, int direction, int flags,
            boolean stem, boolean classified) {
        byte[] labels = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        int axis = W / 2 + 9 * direction;
        if (stem) for (int j = 0; j < 56; j++) ink[(H / 2 - direction * j) * W + axis] = 0;
        for (int i = 0; i < flags; i++) {
            int reach = 44 - 13 * i;
            for (int j = 0; j < 6; j++) for (int k = 0; k < 13; k++) {
                int pos = (H / 2 - direction * (reach + j - k / 4)) * W + axis + k;
                if (classified) labels[pos] = OmrMeasurePostProcessor.SYMBOL;
                ink[pos] = 20;
            }
        }
        return DottedFlagClosure.shortFlags(p, labels, ink, W, H,
                List.of(new PlayingTechniqueDetector.Staff(208, 272, 16, 0, 1)));
    }

    @Test public void aDottedPredecessorNeedsTwoVisibleRootsAndACompleteBar() {
        for (int direction : new int[] {-1, 1}) {
            var p = paired(direction, false);
            assertSame(p, hooks(p, direction, 1, true, true));
            assertSame(p, hooks(p, direction, 2, false, true));
            assertSame(p, hooks(p, direction, 2, true, false));
            var other = paired(direction, true);
            assertSame(other, hooks(other, direction, 2, true, true));
            var result = hooks(p, direction, 2, true, true);
            assertEquals(1, result.notes().get(0).augmentationDots());
            assertEquals(2, result.notes().get(1).beamCount());
            assertSame(result, hooks(result, direction, 2, true, true));
        }
    }


    @Test public void aSharedHookNeedsItsOwnShaftAndBothPitches() {
        var pair = List.of(new PlayingTechniqueDetector.Staff(208, 272, 16, 0, 1));
        var notes = List.of(
                new ScoreNoteEvent(0, .2f, 4, 0, 1, .5f, false, 0, 0, 2, 1).withStemDirection(1),
                new ScoreNoteEvent(0, .2f, 5, 0, 1, 232f / H, false, 0, 0, 2, 1),
                new ScoreNoteEvent(0, .5f, 6, 0, 1, 224f / H, false, 0, 1, 2, 0),
                new ScoreNoteEvent(0, .8f, 4, 0, 1, .5f, false, 0, 0, 2, 1));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
        byte[] labels = new byte[ink.length];
        for (int y = 180; y <= 240; y++) Arrays.fill(ink, y * W + 79, y * W + 82, (byte) 0);
        assertSame(page, DottedFlagClosure.shortFlags(page, labels, ink, W, H, pair));
        for (int d = 0; d <= 34; d++) {
            int x = 80 + Math.round(20 * (float) Math.sin(Math.PI * d / 34));
            Arrays.fill(ink, (180 + d) * W + x, (180 + d) * W + x + 3, (byte) 0);
        }
        var result = DottedFlagClosure.shortFlags(page, labels, ink, W, H, pair);
        assertEquals(1, result.notes().get(0).beamCount());
        assertEquals(1, result.notes().get(1).beamCount());
        assertEquals(0, result.notes().get(3).beamCount());
    }

    @Test public void thirdReturnNeedsAStemAndAnOverfullHalfBeat() {
        var notes = List.of(
                new ScoreNoteEvent(0, .12f, 4, 0, 1, .5f, false, 1, 2, 2, 0).withStemDirection(1),
                new ScoreNoteEvent(0, .5f, 4, 0, 1, .5f, false, 0, 2, 2, 0).withStemDirection(1),
                new ScoreNoteEvent(0, .8f, 4, 0, 1, .5f, false, 0, 1, 2, 0).withStemDirection(1));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 8)));
        var line = List.of(new PlayingTechniqueDetector.Staff(208, 272, 16, 0, 1));
        byte[] labels = new byte[ink.length];
        for (int root : new int[]{28, 41, 54})
            for (int i = 0; i < 12; i++)
                for (int j = 0; j < 5; j++) ink[(240 - root - j + i / 3) * W + 209 + i] = 0;
        assertSame(page, DottedFlagClosure.shortFlags(page, labels, ink, W, H, line));
        for (int y = 182; y <= 240; y++) ink[y * W + 209] = 0;
        var result = DottedFlagClosure.shortFlags(page, labels, ink, W, H, line);
        assertEquals(3, result.notes().get(1).beamCount());
        assertSame(result, DottedFlagClosure.shortFlags(result, labels, ink, W, H, line));
        var longer = page.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 8)));
        assertSame(longer, DottedFlagClosure.shortFlags(longer, labels, ink, W, H, line));
    }

    @Test public void mixedShortFlagsMustCloseTheEntireLine() {
        var line = List.of(new PlayingTechniqueDetector.Staff(208, 272, 16, 0, 1));
        var notes = List.of(
                new ScoreNoteEvent(0, .1f, 4, 0, 1, .5f, false, 0, 1, 2, 0).withStemDirection(1),
                new ScoreNoteEvent(0, .3f, 4, 0, 1, .5f, false, 0, 2, 2, 0).withStemDirection(-1),
                new ScoreNoteEvent(0, .5f, 4, 0, 1, .5f, false, 0, 1, 2, 0).withStemDirection(1),
                new ScoreNoteEvent(0, .8f, 4, 0, 1, .5f, false, 0, 1, 2, 0).withStemDirection(-1));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 8)));
        byte[] labels = new byte[ink.length];
        for (int k = 0; k < 3; k++) {
            int sign = k == 1 ? -1 : 1;
            int end = 240 - sign * 56, axis = 40 + 80 * k + sign * 9;
            for (int y = end; y != 240; y += sign) ink[y * W + axis] = 0;
            for (int col = 1; col <= 15; col++)
                for (int row = 0; row < 48; row++) {
                    int d = row - col;
                    if (d >= 2 && d <= 7 || d >= 15 && d <= 20 || k < 2 && d >= 27 && d <= 33) {
                        int at = (end + sign * row) * W + axis + col;
                        ink[at] = 0;
                        labels[at] = OmrMeasurePostProcessor.SYMBOL;
                    }
                }
            if (k < 2) assertSame(page, DottedFlagClosure.shortFlags(page, labels, ink, W, H, line));
        }
        var result = DottedFlagClosure.shortFlags(page, labels, ink, W, H, line);
        assertEquals(List.of(3, 3, 2, 1), result.notes().stream().map(ScoreNoteEvent::beamCount).toList());
        assertSame(result, DottedFlagClosure.shortFlags(result, labels, ink, W, H, line));
        var longer = page.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 8)));
        assertSame(longer, DottedFlagClosure.shortFlags(longer, labels, ink, W, H, line));
    }

    private void downFlag(int x, int flags) {
        for (int y = 110; y <= 180; y++) ink[y * W + x - 11] = 0;
        for (int f = 0; f < flags; f++)
            for (int dx = 1; dx <= 19; dx++)
                for (int i = 0; i < 10; i++)
                    ink[(170 - 20 * f - Math.round(.75f * dx) + i) * W + x - 11 + dx] = 0;
    }

    private ScorePageInterpretation dottedPair(boolean tied, int beats) {
        var line = List.of(new PlayingTechniqueDetector.Staff(90, 170, 20, 0, 1));
        var notes = List.of(
                new ScoreNoteEvent(0, .15f, 6, 0, 1, 110f / H, false, 0, 0, 2, 1).withStemDirection(-1),
                new ScoreNoteEvent(0, .5f, 6, 0, 1, 110f / H, tied, 1, 0, 2, 1).withStemDirection(-1),
                new ScoreNoteEvent(0, .8f, 6, 0, 1, 110f / H, false, 0, 2, 2, 0).withStemDirection(-1));
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, beats, 4)));
        return DottedFlagClosure.shortFlags(page, new byte[ink.length], ink, W, H, line);
    }

    @Test public void aDottedEighthNeedsItsOwnFlagAndTheSeparateSixteenth() {
        downFlag(200, 0);
        downFlag(320, 2);
        assertEquals(0, dottedPair(false, 2).notes().get(1).beamCount());
        downFlag(200, 1);
        assertEquals(0, dottedPair(true, 2).notes().get(1).beamCount());
        assertEquals(0, dottedPair(false, 3).notes().get(1).beamCount());
        var notes = dottedPair(false, 2).notes();
        assertEquals(1, notes.get(1).beamCount());
        assertEquals(.75, ScoreNoteTiming.writtenDurationBeats(notes.get(1)), 0);
        assertEquals(2, notes.get(2).beamCount());
        Arrays.fill(ink, (byte) 255);
        downFlag(200, 1);
        downFlag(320, 1);
        assertEquals(0, dottedPair(false, 2).notes().get(1).beamCount());
    }
}
