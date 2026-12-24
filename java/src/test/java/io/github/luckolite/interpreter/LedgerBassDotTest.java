// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerBassDotTest {
    private static final int W = 480, H = 520;
    private final byte[] gray = new byte[W * H];

    public LedgerBassDotTest() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 390; y <= 430; y++) gray[y * W + 38] = 0;
        for (int y = 384; y <= 400; y++) {
            Arrays.fill(gray, y * W + 38, y * W + 44, (byte) 0);
            Arrays.fill(gray, y * W + 54, y * W + 60, (byte) 0);
        }
        for (int y : new int[]{384, 400}) Arrays.fill(gray, y * W + 38, y * W + 60, (byte) 0);
        Arrays.fill(gray, 390 * W + 25, 390 * W + 72, (byte) 0);
        for (int y = 399; y <= 405; y++) Arrays.fill(gray, y * W + 93, y * W + 100, (byte) 0);
    }

    private ScorePageInterpretation bar(int attacks) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .1f, -2, 1, 2, 390f/H, false, 0, 0, 2, 1).withStemDirection(-1));
        for (int i = 0; i < attacks; i++)
            notes.add(new ScoreNoteEvent(0, .26f + .16f * i, 6, 1, 2, 310f/H, false, 0, 1, 2, 0)
                    .withStemDirection(1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
    }

    private ScorePageInterpretation apply(ScorePageInterpretation score, byte[] source) {
        return DottedOpenChordInk.apply(score, new ScoreMeterChange(0, 4, 4), gray, source, W, H,
                List.of(new PlayingTechniqueDetector.Staff(100, 180, 20, 0, 2),
                        new PlayingTechniqueDetector.Staff(290, 370, 20, 1, 2)));
    }

    @Test public void ledgerLineAcrossOpenHeadPreservesPrintedDuration() {
        var result = apply(bar(5), gray);
        assertEquals(2, result.notes().get(0).unbeamedDurationBeats(), 0);
        assertEquals(1, result.notes().get(0).augmentationDots());
        assertSame(result, apply(result, gray));
    }

    @Test public void incompleteMovingPartOrUnconfirmedDotIsInsufficient() {
        var partial = bar(4);
        assertSame(partial, apply(partial, gray));
        var complete = bar(5);
        byte[] without = gray.clone();
        for (int y = 399; y <= 405; y++) Arrays.fill(without, y * W + 93, y * W + 100, (byte) 255);
        assertSame(complete, apply(complete, without));
    }

    @Test public void preserveFilledQuarter() {
        var page = bar(5);
        for (int y = 384; y <= 400; y++) Arrays.fill(gray, y * W + 38, y * W + 60, (byte) 0);
        assertSame(page, apply(page, gray));
    }

    @Test public void matchedAttacksStayAfterThePrintedRest() {
        var score = apply(bar(5), gray);
        var notes = new ArrayList<>(score.notes());
        for (int j = 0; j < 5; j++)
            notes.add(new ScoreNoteEvent(0, .26f + .16f * j, 4, 0, 2, .28f, false, 0, 1, 2, 0)
                    .withStemDirection(1).withLeadingRest(j == 0 ? .5f : 0));
        var page = new ScorePageInterpretation(score.measures(), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)))
                .withRests(List.of(new ScoreRestEvent(0, .1f, .25f, .05f, 0, 2, .5)));
        var plan = GrandStaffPulseClock.resolve(page);
        assertEquals(3, plan.get(notes.get(0)).duration(), 0);
        for (int j = 1; j <= 5; j++) {
            assertEquals(.5 * j, plan.get(notes.get(j)).onset(), 0);
            assertEquals(.5 * j, plan.get(notes.get(j + 5)).onset(), 0);
        }
    }
}
