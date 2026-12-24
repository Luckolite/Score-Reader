// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ContinuousTripleBeamsTest {
    private static final int W = 500, H = 280;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 1));

    @Test public void threeContinuousRailsOwnEveryStemAndRemoveFalseTremolo() {
        var page = page();
        byte[] raw = ink(3, true);
        var repaired = ContinuousTripleBeams.apply(page, raw, raw.clone(), W, H, STAFFS);
        assertEquals(8, repaired.notes().size());
        assertTrue(repaired.notes().stream().allMatch(n -> n.beamCount() == 3
                && n.stemDirection() == -1 && NoteOrnament.tremoloBeams(n.articulations()) == 0));
        assertEquals(List.of(7, 7, 7, 7, 7, 7, 7), repaired.beamSource().groups().get(0).bridges());
    }

    @Test public void insufficientRailsOrShaftContinuityCannotReplaceExistingOwnership() {
        var page = page();
        byte[] good = ink(3, true), doubleRail = ink(2, true), broken = ink(3, false);
        assertSame(page, ContinuousTripleBeams.apply(page, good, doubleRail, W, H, STAFFS));
        assertSame(page, ContinuousTripleBeams.apply(page, doubleRail, doubleRail.clone(), W, H, STAFFS));
        assertSame(page, ContinuousTripleBeams.apply(page, broken, broken.clone(), W, H, STAFFS));
    }

    @Test public void isolatedUnbeamedQuarterRequiresThreeContinuousRailsAndBothNeighbors() {
        var original = page();
        var notes = new ArrayList<>(original.notes());
        for (int i = 0; i < notes.size(); i++)
            notes.set(i, notes.get(i).withBeamAndStem(i == 3 ? 0 : 3, -1, i == 3 ? 1 : 0));
        var page = original.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList());
        byte[] rails = ink(3, true);
        var repaired = ContinuousTripleBeams.apply(page, rails, rails.clone(), W, H, STAFFS);
        assertEquals(3, repaired.notes().get(3).beamCount());
        assertEquals(0f, repaired.notes().get(3).unbeamedDurationBeats(), 0f);
        assertEquals(8, repaired.beamSource().groups().get(0).columns().size());
        byte[] doubleRail = ink(2, true);
        var rejected = ContinuousTripleBeams.apply(page, doubleRail, doubleRail.clone(), W, H, STAFFS);
        assertEquals(0, rejected.notes().get(3).beamCount());
        assertEquals(1f, rejected.notes().get(3).unbeamedDurationBeats(), 0f);
    }

    @Test public void missingTerminalHeadRequiresPartialLabelAndContinuousOwnedRail() {
        var tail = new ScoreClockContextSource.VoiceGroup(0, 0, 1, "line", 0,
                ScoreClockContextSource.GroupKind.ATTACK_CHORD, List.of(8), List.of(), "", "test",
                ScoreClockContextSource.Status.OBSERVATION);
        var clock = new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(), 9, 1, 0,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(tail), List.of(), List.of());
        var page = tailPage().withClockContextSource(clock);
        byte[] labels = new byte[W * H];
        for (int y = 118; y <= 122; y++)
            for (int x = 422; x <= 426; x++) labels[y * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
        byte[] raw = terminalInk(true);
        var result = ContinuousTripleBeams.apply(page, raw, raw.clone(), W, H, STAFFS, labels);
        assertEquals(10, result.notes().size());
        assertEquals(List.of(9), result.clockContextSource().voiceGroups().get(0).noteIndices());
        assertFalse(result.clockContextSource().ownsNote(8));
        assertEquals(4, result.notes().get(8).staffStep());
        assertEquals(3, result.notes().get(8).beamCount());
        assertEquals(424 / (float)W, result.notes().get(8).positionInMeasure(), .007f);
        assertEquals(9, result.beamSource().groups().get(0).columns().size());
        assertEquals(10, result.beamSource().noteOrigins().stream().distinct().count());

        var noLabel = ContinuousTripleBeams.apply(page, raw, raw.clone(), W, H, STAFFS, new byte[labels.length]);
        assertEquals(9, noLabel.notes().size());
        byte[] interrupted = terminalInk(false);
        var noBridge = ContinuousTripleBeams.apply(page, interrupted, interrupted.clone(), W, H, STAFFS, labels);
        assertEquals(9, noBridge.notes().size());
    }

    private static ScorePageInterpretation tailPage() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            int x = 80 + 43 * i, y = 110 - 3 * i;
            notes.add(new ScoreNoteEvent(0, x / (float)W, 5, 0, 1, y / (float)H, false, 0,
                    i < 2 || i == 7 ? 3 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0,
                    30, false, 0, false, 0, 0, 1, -1));
        }
        notes.add(new ScoreNoteEvent(0, 467 / (float)W, 3, 0, 1, 130 / (float)H, false, 0,
                0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1, 1, 0, 0, 30, false, 0, false, 0, 0, 1, -1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.1f,.9f)), notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(), List.of()));
    }

    private static byte[] terminalInk(boolean bridge) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte)255);
        for (int y = 80; y <= 160; y += 20) Arrays.fill(gray, y * W, (y + 1) * W, (byte)0);
        for (int i = 0; i < 3; i++) {
            int rail = 187 - i * 11;
            for (int x = 72; x <= (bridge ? 416 : 373); x++)
                for (int dy = -2; dy <= 2; dy++) gray[(rail + dy) * W + x] = 0;
        }
        for (int i = 0; i < 8; i++) {
            int x = 72 + 43 * i;
            for (int y = 110 - 3 * i; y <= 187; y++) gray[y * W + x] = 0;
        }
        for (int dy = -7; dy <= 7; dy++)
            for (int dx = -10; dx <= 10; dx++)
                if (dx * dx / 100.0 + dy * dy / 49.0 <= 1)
                    gray[(120 + dy) * W + 424 + dx] = 0;
        for (int y = 120; y <= 187; y++) gray[y * W + 416] = 0;
        return gray;
    }
    private static ScorePageInterpretation page() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 8; i++) {
            int x = 80 + 43 * i, y = 110 - 3 * i;
            int beams = i < 2 || i == 7 ? 3 : 1;
            var note = new ScoreNoteEvent(0, x / (float) W, 5, 0, 1, y / (float) H,
                    false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(i == 0 ? 0 : -1);
            if (i == 4) note = note.withArticulations(NoteOrnament.withTremolo(note.articulations(), 2));
            notes.add(note);
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)), notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(), List.of()));
    }

    private static byte[] ink(int rails, boolean stems) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte)255);
        for (int i = 0; i < rails; i++) {
            int rail = 158 - i * 11;
            for (int x = 72; x <= 373; x++)
                for (int dy = -2; dy <= 2; dy++) gray[(rail + dy) * W + x] = 0;
        }
        for (int i = 0; i < 8; i++) {
            if (!stems && i == 4) continue;
            int x = 72 + 43 * i;
            for (int y = 110 - 3 * i; y <= 158; y++) gray[y * W + x] = 0;
        }
        return gray;
    }
}
