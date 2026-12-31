// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OpposedTechniqueCaptionTest {
    private static ScoreNoteEvent head(int step, int stem) {
        return new ScoreNoteEvent(0, .4f, step, 0, 1, (200 - step * 5) / 360f, false,
                0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, 30)
                .withBeamDotsAndStem(1, 0, stem);
    }

    private static long detect(float offset, int stem, boolean visible) {
        return detect(offset, stem, visible, "arco.", "pizz.");
    }

    private static long detect(float offset, int stem, boolean visible, String top, String bottom) {
        var staff = new PlayingTechniqueDetector.Staff(160, 200, 10, 0, 1);
        var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .3f, .68f)),
                List.of(head(6, 1), head(-4, stem)), 1, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 2, 4)), List.of(), List.of(), List.of());
        var upper = new PlayingTechniqueDetector.Word(top, .36f + offset, 122f/360, .48f + offset, 143f/360);
        var lower = new PlayingTechniqueDetector.Word(bottom, .36f, 255f/360, .48f, 286f/360);
        byte[] gray = new byte[400 * 360];
        Arrays.fill(gray, (byte) 255);
        for (int y = 160; y <= 200; y += 10) Arrays.fill(gray, y*400, y*400+400, (byte) 0);
        for (int y : new int[]{130, 270}) if (visible || y == 270)
            for (int k = 0; k < 5; k++)
                Arrays.fill(gray, (y+k)*400+148, (y+k)*400+186, (byte) 0);
        return ScoreExpressionDetector.apply(page, List.of(upper, lower), List.of(staff), gray, 400, 360)
                .expressiveEvents().stream().filter(e -> e.eventId().startsWith("printed-voice-technique:")
                        && e.qualifierText().equals("staff-text-below")).count();
    }

    @Test public void lowerCaptionNeedsTwoVoicesAndIndependentUpperText() {
        assertEquals(1, detect(0, -1, true));
        assertEquals(0, detect(.2f, -1, true));
        assertEquals(0, detect(0, 1, true));
        assertEquals(0, detect(0, -1, false));
    }

    @Test public void lowerBowRequiresVisibleOpposingPluckAtTheSameColumn() {
        assertEquals(1, detect(0, -1, true, "pizz.", "arco."));
        assertEquals(0, detect(.2f, -1, true, "pizz.", "arco."));
        assertEquals(0, detect(0, 1, true, "pizz.", "arco."));
        assertEquals(0, detect(0, -1, false, "pizz.", "arco."));
        assertEquals(0, detect(0, -1, true, "arco.", "arco."));
    }

    @Test public void isolatedLowerPairNeedsBothAttacksUnderAContinuingRun() {
        var first = head(-4, -1);
        var notes = new java.util.ArrayList<>(List.of(first, head(-1, -1).withPositionInMeasure(.55f).withFollowingRest(.25f),
                head(8, 1).withPositionInMeasure(.25f), head(6, 1), head(5, 1).withPositionInMeasure(.55f),
                head(4, 1).withPositionInMeasure(.7f)));
        notes.replaceAll(n -> n.withBeamAndStem(2, n.stemDirection()));
        first = notes.get(0);
        assertTrue(PrintedExpressionRecognition.isolatedPair(first, notes, 200, 10));
        notes.remove(5);
        assertFalse(PrintedExpressionRecognition.isolatedPair(first, notes, 200, 10));
        notes.add(head(4, 1).withPositionInMeasure(.7f).withBeamAndStem(2, 1));
        notes.remove(3);
        assertFalse(PrintedExpressionRecognition.isolatedPair(first, notes, 200, 10));
    }

    @Test public void lowerReturnNeedsTheStartOfABeamedRun() {
        var staff = new PlayingTechniqueDetector.Staff(160, 200, 10, 0, 1);
        var word = new PlayingTechniqueDetector.Word("arco.", .37f, 237f/360, .49f, 253f/360);
        var region = new MeasureRegion(0, 1, .3f, .68f);
        var first = head(0, -1);
        var run = List.of(first, first.withPositionInMeasure(.46f), first.withPositionInMeasure(.52f));
        assertTrue(PlayingTechniqueDetector.lowerArcoRun(word, staff, run, region, 0, 400, 360));
        assertFalse(PlayingTechniqueDetector.lowerArcoRun(word, staff, run.subList(1, 3), region, 0, 400, 360));
    }
}
