// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class TerminalFlagReturnTest {
    private static final int W = 420, H = 220;
    private final byte[] ink = new byte[W * H];

    private ScorePageInterpretation page() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 5; i++)
            notes.add(new ScoreNoteEvent(0, (50 + i * 75) / 370f, 3, 0, 1, .5f,
                    false, i == 4 ? 1 : 0, i == 3 ? 2 : 1, 2, 0).withStemDirection(1));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 370f / W, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    private ScoreNoteEvent last(byte[] source) {
        var line = new PlayingTechniqueDetector.Staff(85, 125, 10, 0, 1);
        return DottedFlagClosure.compactFlags(page(), ink, source, W, H, List.of(line)).notes().get(4);
    }

    @Test public void outgoingTiePreservesItsFlagWhenTheBarClosesExactly() {
        Arrays.fill(ink, (byte) 255);
        for (int y = 75; y <= 110; y++) ink[y * W + 355] = 0;
        for (int x = 1; x <= 9; x++)
            for (int y : new int[] {2, 3, 4, 10, 11, 12}) ink[(75 + x + y) * W + 355 + x] = 0;
        var line = new PlayingTechniqueDetector.Staff(85, 125, 10, 0, 1);
        var base = page();
        var notes = new ArrayList<>(base.notes());
        notes.set(4, notes.get(4).withBeamDotsAndStem(1, 0, 1).withBoundaryTies(4));
        var outgoing = base.withNotes(notes, List.of(0, 1, 2, 3, 4));
        var last = DottedFlagClosure.compactFlags(outgoing, ink, ink.clone(), W, H, List.of(line)).notes().get(4);
        assertEquals(2, last.beamCount());
        assertEquals(4, last.boundaryTies());

        var oneFlag = ink.clone();
        for (int x = 1; x <= 9; x++)
            for (int y : new int[] {10, 11, 12}) oneFlag[(75 + x + y) * W + 355 + x] = (byte) 255;
        assertEquals(1, DottedFlagClosure.compactFlags(outgoing, ink, oneFlag, W, H, List.of(line))
                .notes().get(4).beamCount());
        notes.set(4, notes.get(4).withBoundaryTies(1));
        assertEquals(1, DottedFlagClosure.compactFlags(base.withNotes(notes, List.of(0, 1, 2, 3, 4)), ink, ink.clone(), W, H, List.of(line))
                .notes().get(4).beamCount());
        notes.set(3, notes.get(3).withBeamCount(1));
        notes.set(4, notes.get(4).withBoundaryTies(4));
        assertEquals(1, DottedFlagClosure.compactFlags(base.withNotes(notes, List.of(0, 1, 2, 3, 4)), ink, ink.clone(), W, H, List.of(line))
                .notes().get(4).beamCount());
    }

    @Test public void removeOnlyTheEndOfAContinuousReturn() {
        Arrays.fill(ink, (byte) 255);
        for (int y = 75; y <= 110; y++) ink[y * W + 355] = 0;
        for (int x = 1; x <= 9; x++)
            for (int y : new int[] {2, 3, 4, 10, 11, 12}) ink[(75 + x + y) * W + 355 + x] = 0;
        for (int y = 95; y <= 107; y++) ink[y * W + 364] = 0;
        assertEquals(2, last(ink.clone()).beamCount());
        assertEquals(0, last(ink.clone()).augmentationDots());
        var original = ink.clone();
        for (int y = 109; y <= 111; y++) for (int x = 365; x <= 367; x++) original[y * W + x] = 0;
        assertEquals(1, last(original).augmentationDots());
        ink[101 * W + 364] = (byte) 255;
        assertEquals(1, last(ink.clone()).augmentationDots());
    }
}
