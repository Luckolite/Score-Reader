// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class TiltedTechniqueAttachmentTest {
    private static ScoreNoteEvent note(float p, int step, float floor) {
        return new ScoreNoteEvent(
                0,
                p,
                step,
                0,
                1,
                (floor - step * 5) / 1000,
                false,
                0,
                0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                1,
                0,
                0,
                0,
                ScoreNoteEvent.CLEF_TREBLE);
    }

    private static List<ScoreTechniqueChange> detect(List<ScoreNoteEvent> notes) {
        return PlayingTechniqueDetector.detect(
                List.of(new PlayingTechniqueDetector.Word("pizz.", .155f, .199f, .21f, .214f)),
                List.of(new PlayingTechniqueDetector.Staff(200, 240, 10, 0, 1)),
                List.of(new MeasureRegion(.1f, .8f, .19f, .31f)),
                notes,
                1000,
                1000);
    }

    @Test
    public void labelAboveLocalRulesAttachesBeforeFirstAffectedHead() {
        var result = detect(List.of(note(.1f, 2, 263), note(.4f, 5, 258.8f), note(.7f, 8, 254.6f)));
        assertEquals(1, result.size());
        assertEquals(ScoreTechniqueChange.PIZZICATO, result.get(0).technique());
        assertEquals(0, result.get(0).measureIndex());
        assertTrue(result.get(0).positionInMeasure() <= .1f);
    }

    @Test
    public void inconsistentOrTooFewWrittenHeadsDoNotMoveALabelIntoOwnership() {
        assertTrue(detect(List.of(note(.1f, 2, 263), note(.7f, 8, 254.6f))).isEmpty());
        assertTrue(
                detect(List.of(note(.1f, 2, 248), note(.4f, 5, 259), note(.7f, 8, 248))).isEmpty());
    }

    private static List<ScoreTechniqueChange> raisedArco(ScoreNoteEvent head, float bottom) {
        return PlayingTechniqueDetector.detect(
                List.of(new PlayingTechniqueDetector.Word("arco.", .16f, bottom - .02f, .2f, bottom)),
                List.of(new PlayingTechniqueDetector.Staff(200, 240, 10, 0, 1)),
                List.of(new MeasureRegion(.1f, .8f, .14f, .31f)), List.of(head), 1000, 1000);
    }

    @Test
    public void elevatedArcoRequiresTheLedgerHeadUnderItsCaption() {
        var changes = raisedArco(note(.1f, 14, 240), .145f);
        assertEquals(1, changes.size());
        assertEquals(ScoreTechniqueChange.ARCO, changes.get(0).technique());
        assertEquals(.1f, changes.get(0).positionInMeasure(), .0001f);
        assertTrue(raisedArco(note(.4f, 14, 240), .145f).isEmpty());
        assertTrue(raisedArco(note(.1f, 8, 240), .145f).isEmpty());
        assertTrue(raisedArco(note(.1f, 14, 240), .11f).isEmpty());
        assertTrue(raisedArco(note(.1f, 20, 240), .145f).isEmpty());
    }
}
