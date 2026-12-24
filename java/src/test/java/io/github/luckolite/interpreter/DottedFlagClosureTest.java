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
}
