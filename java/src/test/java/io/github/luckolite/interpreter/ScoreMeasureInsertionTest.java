// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.ScoreClockContextSource.*;
import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.List;
import org.junit.Test;

public final class ScoreMeasureInsertionTest {
    @Test
    public void insertionMovesWrittenOwnersAndPreservesTheWireFacts() throws Exception {
        var original = source(List.of());
        var score = insert(original);
        assertNotSame(original, score);
        assertEquals(List.of(0, 1, 2), score.notes().stream().map(ScoreNoteEvent::measureIndex).toList());
        assertEquals(original.notes().get(0), score.notes().get(0));
        assertEquals(original.notes().get(1).withMeasureIndex(2), score.notes().get(2));
        assertEquals(new ScoreKeyChange(2, -2), score.keyChanges().get(1));
        assertEquals(new ScoreMeterChange(2, 3, 4), score.meterChanges().get(0));
        assertEquals(2, score.tempoChanges().get(0).measureIndex());
        assertEquals(2, score.techniqueChanges().get(0).measureIndex());
        assertEquals(2, score.dynamicChanges().get(0).measureIndex());
        assertTrue(score.dynamicChanges().get(0).sectionReset());
        // Playback synthesizes a reset. It is never part of a decoded page.
        String dynamics = Main.json(score.dynamicChanges());
        assertTrue(dynamics.contains("\"sharedTiming\""));
        assertFalse(dynamics.contains("\"sectionReset\""));
        assertEquals(original.rests().get(0).withMeasureIndex(2), score.rests().get(0));
        assertEquals(original.playbackDirections().get(0).offset(1), score.playbackDirections().get(0));

        var c = score.clockContextSource();
        assertEquals(original.clockContextSource().origin(), c.origin());
        assertEquals(List.of(0, 2), c.printedValues().stream().map(PrintedValue::noteIndex).toList());
        assertEquals(List.of(0, 2), c.printedValues().stream().map(PrintedValue::measure).toList());
        assertEquals(1, c.partWords().get(0).measureAfterLast());
        assertEquals(2, c.partWords().get(1).firstMeasure());
        assertEquals(2, c.partWords().get(1).system());
        assertEquals(3, c.partWords().get(1).measureAfterLast());
        assertEquals(2, c.meters().get(0).measure());
        assertEquals(2, c.glyphLedgers().get(0).measure());
        assertEquals(2, c.restValues().get(0).measure());
        assertEquals(2, c.voiceGroups().get(0).measure());
        assertEquals(List.of(2), c.voiceGroups().get(0).noteIndices());
        assertEquals(2, c.syncAnchors().get(0).measure());
        assertEquals(2, c.missing().get(0).measure());
        assertEquals(-1, c.missing().get(1).measure());
        assertTrue(c.missing().contains(new Missing(Requirement.PRINTED_VALUES, 1)));
        assertTrue(c.missing().contains(new Missing(Requirement.VOICE_OWNERSHIP, 1)));

        var bytes = new ByteArrayOutputStream();
        ScoreClockContextWire.write(new DataOutputStream(bytes), c);
        assertEquals(c, ScoreClockContextWire.read(
                new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())), 3, 3, 1));
    }

    @Test
    public void retainsPrimaryWhenTrustedMeasureNumberOrGeometryConflicts() {
        var numbered = source(List.of(new NumberRead(0, 1, "9", 9, 8, Box.unknown(),
                NumberRoute.TRUSTED_ASSIGNED, Status.OBSERVATION)));
        assertSame(numbered, insert(numbered));
        var original = source(List.of());
        assertSame(original, ScoreMeasureInsertion.insert(original, 1, 1,
                List.of(new MeasureRegion(.1f, .8f, .27f, .6f)), List.of(note(1, .4f))));
    }

    private static ScorePageInterpretation insert(ScorePageInterpretation original) {
        return ScoreMeasureInsertion.insert(original, 1, 1,
                List.of(new MeasureRegion(.1f, .8f, .4f, .6f)), List.of(note(1, .5f)));
    }

    private static ScorePageInterpretation source(List<NumberRead> numbers) {
        var parts = List.of(
                new PartWord(0, 0, 0, 1, "Pno", "", "Piano", Box.unknown(), WordRole.PART_LABEL,
                        0, "", Status.OBSERVATION),
                new PartWord(1, 1, 1, 2, "Pno", "", "Piano", Box.unknown(), WordRole.PART_LABEL,
                        0, "", Status.OBSERVATION));
        var context = new ScoreClockContextSource(Origin.unavailable(), 2, 2, 1, parts, numbers,
                List.of(new MeterRead(0, 1, "3/4", 3, 4, RasterBox.unknown(), 0, 0, 0, 0, "",
                        MeterRoute.READER_BOUNDED, true, Status.OBSERVATION)),
                List.of(value(0), value(1)),
                List.of(new GlyphLedger(1, 2, 4, 4, 4, 0, 0, 0, "", "unit", Status.OBSERVATION)),
                List.of(new RestValue(0, 1, 1, 2, RestKind.QUARTER, 1, 0, "", "unit", Status.OBSERVATION)),
                List.of(new VoiceGroup(1, 0, 2, "voice", 0, GroupKind.ATTACK_CHORD, List.of(1), List.of(),
                        "", "unit", Status.OBSERVATION)),
                List.of(new SyncAnchor(1, "voice", 0, "bass", 0, SyncKind.SAME_PRINTED_ATTACK_COLUMN,
                        Box.unknown(), "", "unit", Status.OBSERVATION)),
                List.of(new Missing(Requirement.METER_SCOPE, 1), new Missing(Requirement.DOCUMENT_ORIGIN, -1)));
        return new ScorePageInterpretation(
                List.of(new MeasureRegion(.1f, .8f, .1f, .3f), new MeasureRegion(.1f, .8f, .7f, .9f)),
                List.of(note(0, .2f), note(1, .8f)), 0,
                List.of(new ScoreKeyChange(0, 2), new ScoreKeyChange(1, -2)),
                List.of(new ScoreTempoChange(1, .2f, 85)),
                List.of(new ScoreMeterChange(1, 3, 4)), List.of(new ScoreRestEvent(1, .5f, .8f, .04f, 1, 2, 1)),
                List.of(new ScoreTechniqueChange(1, .3f, 0, 2, ScoreTechniqueChange.UP_BOW)),
                List.of(new ScoreDynamicChange(1, .2f, 0, 2, 1, .2f, -4, 0, false, false, false, true)),
                List.of(new ScorePlaybackDirection(2, ScorePlaybackDirection.Kind.REPEAT_END)))
                .withClockContextSource(context);
    }

    private static PrintedValue value(int measure) {
        return new PrintedValue(measure, measure, 0, 2, ValueKind.QUARTER, 1, 0, 0,
                ValueRoute.UNKNOWN, "", 0, 0, 0, 0, 0, "", "", Model.NONE, Status.OBSERVATION);
    }

    private static ScoreNoteEvent note(int measure, float y) {
        return new ScoreNoteEvent(measure, .5f, 4, 0, 2, y, false, 0, 0);
    }
}
