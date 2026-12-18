// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class DottedRunFragmentsTest {
    private static final int W = 900, H = 520;
    private final byte[] gray = new byte[W * H], mask = new byte[W * H];

    private ScoreNoteEvent note(int x, int y, int step) {
        return new ScoreNoteEvent(0, (x - 60) / 700f, step, 0, 2, y / (float) H,
                false, x == 100 ? 2 : 0, x == 100 ? 1 : 2, 0, 0).withStemDirection(-1);
    }

    private void box(int left, int top, int right, int bottom, byte label) {
        for (int y = top; y <= bottom; y++) {
            Arrays.fill(gray, y * W + left, y * W + right + 1, (byte) 0);
            Arrays.fill(mask, y * W + left, y * W + right + 1, label);
        }
    }

    private ScorePageInterpretation fixture(boolean restHead) {
        Arrays.fill(gray, (byte) 255);
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(100, 110, 8));
        notes.add(note(200, 184, 1));
        notes.add(note(218, 150, 4));
        for (int i = 0; i < 7; i++) notes.add(note(250 + 30 * i, 150, 4).withTupletRatio(7, 4));
        notes.add(note(500, 210, -2));
        notes.add(note(501, 150, 4));
        notes.add(note(560, 120, 7));
        if (restHead) notes.add(note(587, 160, 3));
        notes.add(note(622, 130, 6));
        byte symbol = OmrMeasurePostProcessor.SYMBOL;
        box(191, 180, 209, 209, symbol);
        box(155, 210, 209, 224, symbol);
        box(475, 200, 525, 255, symbol);
        box(577, 160, 599, 206, OmrMeasurePostProcessor.STEM_OR_REST);
        gray[172 * W + 579] = gray[188 * W + 585] = (byte) 255;
        return new ScorePageInterpretation(List.of(new MeasureRegion(60f/W, 760f/W, 55f/H, 455f/H)), notes);
    }

    private ScorePageInterpretation apply(ScorePageInterpretation score) {
        return DottedRunFragments.apply(score, mask, gray, gray.clone(), W, H);
    }

    @Test public void removesOnlyFragmentsAndPreservesRest() {
        var original = fixture(true);
        var score = apply(original);
        assertEquals(original.notes().size() - 3, score.notes().size());
        assertEquals(3, score.notes().get(1).beamCount());
        assertEquals(4, score.notes().get(1).staffStep());
        assertEquals(.125, score.rests().get(0).durationBeats(), 0);
        assertEquals(1, score.rests().size());
        assertSame(score, apply(score));
    }

    @Test public void recognizesRestWithoutFalseAttack() {
        var score = apply(fixture(false));
        assertEquals(12, score.notes().size());
        assertEquals(1, score.rests().size());
    }

    @Test public void preservesSupportedHeadsAndRequiresIndependentInk() {
        var original = fixture(true);
        assertSame(original, DottedRunFragments.apply(original, mask, gray, gray, W, H));
        box(190, 174, 210, 194, OmrMeasurePostProcessor.NOTEHEAD);
        box(490, 200, 510, 220, OmrMeasurePostProcessor.NOTEHEAD);
        box(577, 150, 597, 170, OmrMeasurePostProcessor.NOTEHEAD);
        assertSame(original, apply(original));
    }

    @Test public void anEmptyTieInteriorIsNotAnAttack() {
        var score = fixture(false);
        var notes = new ArrayList<>(score.notes());
        notes.add(new ScoreNoteEvent(0, .55f, 10, 1, 2, .6f, false, 0));
        var falseHead = new ScoreNoteEvent(0, .65f, 3, 1, 2, .7f, false, 0)
                .withBeamAndStem(0, 0, 1);
        notes.add(falseHead);
        var oneSided = new ScorePageInterpretation(score.measures(), notes);
        assertTrue(apply(oneSided).notes().contains(falseHead));
        notes.add(new ScoreNoteEvent(0, .75f, 10, 1, 2, .6f, false, 0));
        var both = new ScorePageInterpretation(score.measures(), notes);
        assertFalse(apply(both).notes().contains(falseHead));
        box(507, 356, 523, 372, OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(apply(both).notes().contains(falseHead));
    }

    @Test public void fullStackAndIsolatedNoteSurviveWhereTheBeamHasNoSeparateHead() {
        var score = fixture(false);
        var notes = new ArrayList<>(score.notes());
        var beam = note(560, 196, 0).withStemDirection(0);
        notes.add(beam);
        var stacked = new ScorePageInterpretation(score.measures(), notes);
        box(551, 111, 569, 129, OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(apply(stacked).notes().contains(beam));
        box(535, 184, 584, 208, OmrMeasurePostProcessor.SYMBOL);
        assertFalse(apply(stacked).notes().contains(beam));
        box(551, 187, 569, 205, OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(apply(stacked).notes().contains(beam));
    }
}
