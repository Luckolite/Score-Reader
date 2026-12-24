// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class EnsembleRestInkTest {
    private static final int W = 600, H = 800;

    private static void fill(byte[] gray, int x1, int y1, int x2, int y2, byte ink) {
        for (int y = y1; y <= y2; y++) Arrays.fill(gray, y * W + x1, y * W + x2 + 1, ink);
    }

    private static ScorePageInterpretation read(int silentParts, int signatures, boolean solid) {
        return read(silentParts, signatures, solid, false);
    }

    private static ScorePageInterpretation read(int silentParts, int signatures, boolean solid, boolean owned) {
        var gray = new byte[W * H];
        var labels = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (int i = 0; i < 4; i++) {
            int y = 100 + i * 180;
            staffs.add(new PlayingTechniqueDetector.Staff(y - 40, y + 40, 20, i, 4));
            for (int j = -2; j <= 2; j++) fill(gray, 10, y + 20*j - 1, W - 10, y + 20*j + 1, (byte) 0);
            if (i < silentParts) fill(gray, 300, y - 20, 324, y - 10, (byte) 0);
            if (i < signatures) {
                fill(gray, 56, y - 16, 64, y + 16, (byte) 0);
                fill(gray, 76, y - 16, 84, y - 4, (byte) 0);
            }
        }
        if (solid) fill(labels, 298, 74, 328, 104, OmrMeasurePostProcessor.NOTEHEAD);
        var notes = List.of(
                new ScoreNoteEvent(0, .025f, 4, 0, 4, 100f/H, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1),
                new ScoreNoteEvent(0, .525f, 5, 0, 4, 90f/H, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .94f, 0, 1)), notes);
        if (owned) {
            var rest = new ScoreRestEvent(0, .025f, 100f/H, .03f, 0, 4, .5);
            var noteGroup = new ScoreClockContextSource.VoiceGroup(0, 0, 4, "line", 0,
                    ScoreClockContextSource.GroupKind.ATTACK_CHORD, List.of(1), List.of(), "", "test",
                    ScoreClockContextSource.Status.OBSERVATION);
            var restGroup = new ScoreClockContextSource.VoiceGroup(0, 0, 4, "line", 1,
                    ScoreClockContextSource.GroupKind.REST, List.of(), List.of(1), "", "test",
                    ScoreClockContextSource.Status.OBSERVATION);
            var context = new ScoreClockContextSource(ScoreClockContextSource.Origin.unavailable(),
                    2, 1, 2, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                    List.of(noteGroup, restGroup), List.of(), List.of());
            score = score.withRests(List.of(rest, rest)).withClockContextSource(context);
        }
        return EnsembleRestInk.apply(score, labels, gray, W, H, staffs);
    }

    @Test public void requireMultipleSilentPartsAndMatchingSignatures() {
        assertEquals(0, read(4, 4, false).notes().size());
        assertEquals(2, read(2, 4, false).notes().size());
        assertEquals(1, read(4, 1, false).notes().size());
    }

    @Test public void retainStrongSemanticHeadAtTheRestPosition() {
        var notes = read(4, 4, true).notes();
        assertEquals(1, notes.size());
        assertEquals(5, notes.get(0).staffStep());
    }

    @Test public void keepOwnedAliasesAndRemapBothSourceLists() {
        var result = read(4, 4, false, true);
        assertEquals(1, result.notes().size());
        assertEquals(5, result.notes().get(0).staffStep());
        assertEquals(1, result.rests().size());
        var groups = result.clockContextSource().voiceGroups();
        assertEquals(2, groups.size());
        assertEquals(List.of(0), groups.get(0).noteIndices());
        assertEquals(List.of(0), groups.get(1).restIndices());
    }
}
