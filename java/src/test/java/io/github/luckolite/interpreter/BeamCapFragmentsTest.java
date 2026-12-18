// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class BeamCapFragmentsTest {
    private static final int W = 1000, H = 800;
    private final byte[] labels = new byte[W * H];
    private final byte[] raw = new byte[W * H];

    private void rect(int x, int y, int w, int h, byte label) {
        for (int i = y; i < y + h; i++)
            Arrays.fill(labels, i * W + x, i * W + x + w, label);
    }

    private ScorePageInterpretation page(boolean rail, int side, int heads, int marks) {
        Arrays.fill(labels, (byte) 0);
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .5f, 9, 0, 2, .25f, false, 0).withArticulations(marks));
        rect(500 - side / 2, 200 - side / 2, side, side, OmrMeasurePostProcessor.NOTEHEAD);
        if (rail) rect(500, 215, 55, 10, OmrMeasurePostProcessor.SYMBOL);
        for (int i = 0; i < heads; i++) {
            int x = 510 + 25 * i;
            rect(x - 8, 267, 16, 16, OmrMeasurePostProcessor.NOTEHEAD);
            notes.add(new ScoreNoteEvent(0, (x - 100) / 800f, 2, 0, 2, 275f / H, false, 0));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f,.9f,.1f,.6f)), notes);
    }

    @Test public void removesOnlyCorroboratedSmallFragments() {
        var score = page(true, 8, 3, 0);
        assertEquals(score.notes().subList(1, 4), BeamCapFragments.apply(score, labels, raw, W, H).notes());
        Arrays.fill(raw, (byte) 255);
        assertSame(score, BeamCapFragments.apply(score, labels, raw, W, H));
    }

    @Test public void protectsRealHeadsGraceNotesAndUnconfirmedFragments() {
        for (int i = 0; i < 4; i++) {
            var score = page(i != 0, i == 1 ? 16 : 8, i == 2 ? 2 : 3, i == 3 ? NoteOrnament.GRACE : 0);
            assertSame(score, BeamCapFragments.apply(score, labels, raw, W, H));
        }
    }

    @Test public void shortBeamHooksNeedBothFragmentsAndDottedNeighbour() {
        var lead = new ScoreNoteEvent(0, .1f, 9, 0, 2, .25f, false, 0).withBeamAndStem(1, -1);
        var upper = new ScoreNoteEvent(0, .1f, 5, 0, 2, .30f, false, 0);
        var lower = new ScoreNoteEvent(0, .1f, 3, 0, 2, .325f, false, 0);
        var next = new ScoreNoteEvent(0, .15f, 8, 0, 2, .26f, false, 1).withBeamCount(1);
        rect(171, 191, 18, 18, OmrMeasurePostProcessor.NOTEHEAD);
        rect(174, 234, 12, 12, OmrMeasurePostProcessor.NOTEHEAD);
        rect(174, 254, 12, 12, OmrMeasurePostProcessor.NOTEHEAD);
        rect(180, 275, 45, 10, OmrMeasurePostProcessor.SYMBOL);
        var bars = List.of(new MeasureRegion(.1f,.9f,.1f,.6f));
        var score = new ScorePageInterpretation(bars, List.of(lead, upper, lower, next));
        assertEquals(List.of(lead.withBeamCount(3), next), BeamCapFragments.apply(score, labels, raw, W, H).notes());
        var chord = new ScorePageInterpretation(bars, List.of(lead, upper, lower, next.withoutAugmentationDots()));
        assertSame(chord, BeamCapFragments.apply(chord, labels, raw, W, H));
    }

    @Test public void twoContinuousRailsAndAlignedBassConfirmRepeatedSixteenths() {
        var lead = new ScoreNoteEvent(0, .1f, 9, 0, 2, .25f, false, 0).withBeamAndStem(1, -1);
        var upper = new ScoreNoteEvent(0, .1f, 5, 0, 2, .30f, false, 0);
        var lower = new ScoreNoteEvent(0, .1f, 3, 0, 2, .325f, false, 0);
        var next = new ScoreNoteEvent(0, .15f, 8, 0, 2, .26f, false, 1).withBeamCount(1);
        rect(171, 191, 18, 18, OmrMeasurePostProcessor.NOTEHEAD);
        rect(174, 234, 12, 12, OmrMeasurePostProcessor.NOTEHEAD);
        rect(174, 254, 12, 12, OmrMeasurePostProcessor.NOTEHEAD);
        rect(180, 275, 45, 10, OmrMeasurePostProcessor.SYMBOL);
        var bars = List.of(new MeasureRegion(.1f,.9f,.1f,.6f));
        var notes = new ArrayList<>(List.of(lead, upper, lower, next));
        for (float x : new float[]{.50f, .66f, .75f, .82f, .89f, .96f}) {
            boolean tied = x == .50f || x == .75f;
            notes.add(new ScoreNoteEvent(0, x, 8, 0, 2, .26f, tied, 0)
                    .withBeamAndStem(x == .75f || x == .96f ? 2 : 1, -1));
            if (tied) notes.add(new ScoreNoteEvent(0, x, 2, 1, 2, .52f, false, 0));
        }
        var score = new ScorePageInterpretation(bars, notes);
        rect(700, 250, 160, 11, OmrMeasurePostProcessor.SYMBOL);
        assertEquals(1, BeamCapFragments.apply(score, labels, raw, W, H).notes().get(2).beamCount());
        rect(700, 272, 160, 11, OmrMeasurePostProcessor.SYMBOL);
        var seen = BeamCapFragments.apply(score, labels, raw, W, H).notes();
        assertEquals(0, seen.get(2).beamCount());
        assertEquals(2, seen.get(7).beamCount());
        assertEquals(2, seen.get(8).beamCount());
    }
}
