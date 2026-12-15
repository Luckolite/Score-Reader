// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class CrossStaffDyadRecoveryTest {
    private static final int W = 480, H = 400;
    private final byte[] labels = new byte[W * H], gray = new byte[W * H];
    private final List<ScoreNoteEvent> notes = new ArrayList<>();
    private final ScorePageInterpretation page;

    public CrossStaffDyadRecoveryTest() {
        Arrays.fill(gray, (byte) 255);
        for (int x = 80; x <= 320; x += 120) {
            add(x, 260, 9, 1, 1, 0);
            if (x != 200) add(x, 236, 11, 1, 1, 0);
            add(x + 60, 100, 1, 0, 1, 0);
            add(x, 40, 5, 0, 0, 0);
            for (int y = 230; y <= 242; y++) {
                Arrays.fill(labels, y * W + x - 6, y * W + x + 7, (byte) 2);
                Arrays.fill(gray, y * W + x - 6, y * W + x + 7, (byte) 0);
            }
            for (int y = 260; y <= 302; y++) gray[y * W + x - 11] = 0;
            for (int y = 100; y <= 292; y++) gray[y * W + x + 49] = 0;
            for (int i = 0; i <= 60; i++)
                for (int dy = -4; dy <= 4; dy++) gray[(302 - i / 6 + dy) * W + x - 11 + i] = 0;
        }
        add(222, 297, 5, 1, 0, NoteOrnament.withTremolo(0, 1));
        page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
    }

    private void add(int x, int y, int step, int staff, int beams, int marks) {
        notes.add(new ScoreNoteEvent(0, (float) x / W, step, staff, 2, (float) y / H, false, 0,
                beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0, 1, 0, marks,
                staff == 0 ? ScoreNoteEvent.CLEF_TREBLE : ScoreNoteEvent.CLEF_BASS, false,
                0, false, 0, 0, 1, beams == 0 ? 1 : -1, ScoreNoteEvent.Kind.PITCHED,
                ScoreNoteEvent.VisualSize.FULL));
    }

    private ScorePageInterpretation restore(byte[] original) {
        return CrossStaffBassAccompaniment.restore(page, labels, gray, original, W, H);
    }

    @Test public void recoversTheThirdAndRemovesOnlyTheBeamAlias() {
        var result = restore(gray.clone());
        assertEquals(12, result.notes().size());
        assertEquals(3, result.notes().stream().filter(n -> n.staffStep() == 11).count());
        assertEquals(9, result.notes().stream().filter(n -> n.staffIndex() == 1 && n.beamCount() == 1).count());
        assertTrue(result.notes().stream().noneMatch(n -> n.articulations() != 0));
    }

    @Test public void aShadowWithoutHeadLabelsCannotSupplyAChordTone() {
        Arrays.fill(labels, (byte) 0);
        assertSame(page, restore(gray.clone()));
    }

    @Test public void theOriginalMustAlsoShowTheHead() {
        byte[] original = gray.clone();
        Arrays.fill(original, 230 * W, 243 * W, (byte) 255);
        assertSame(page, restore(original));
    }

    @Test public void aBrokenBeamCannotCloseThePattern() {
        for (int y = 284; y < 310; y++) Arrays.fill(gray, y * W + 200, y * W + 231, (byte) 255);
        assertSame(page, restore(gray.clone()));
    }

    @Test public void anIndependentVerticalStrokeProtectsTheTremolo() {
        for (int y = 278; y <= 316; y++) gray[y * W + 222] = 0;
        assertEquals(13, restore(gray.clone()).notes().size());
    }

    @Test public void closingEighthFollowsTheRestInsteadOfShiftingTheWholeMeasure() {
        for (int y = 0; y <= 60; y++) gray[y * W + 389] = 0;
        for (int i = 0; i < 22; i++) {
            int x = 393 + i / 2;
            for (int dx = -1; dx <= 1; dx++) gray[(27 + i) * W + x + dx] = 0;
        }
        var melody = new ArrayList<>(notes);
        for (int i = 0; i < melody.size(); i++) {
            var n = melody.get(i);
            if (n.staffIndex() == 0 && n.staffStep() == 5) {
                int x = n.positionInMeasure() > .6f ? 380 : Math.round(n.positionInMeasure() * W);
                melody.set(i, new ScoreNoteEvent(0, (float) x / W, 5, 0, 2, 58f / H, false,
                        0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1, 1, 0, 0, ScoreNoteEvent.CLEF_TREBLE,
                        false, 0, false, 0, 0, 1, 1, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL));
            }
        }
        var literal = new ScoreRestEvent(0, .65f, .2f, .03f, 0, 2, .5, ScoreRestEvent.Kind.LITERAL);
        var framed = new ScorePageInterpretation(page.measures(), melody, 0, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 3, 4)), List.of(literal));
        var result = CrossStaffBassAccompaniment.restore(framed, labels, gray, gray.clone(), W, H);
        var upper = result.notes().stream().filter(n -> n.staffIndex() == 0).toList();
        assertEquals(3, upper.size());
        assertEquals(.5f, upper.get(1).followingRestBeats(), 0);
        assertEquals(1, upper.get(2).beamCount());
        assertEquals(0, ScoreNoteTiming.beatInMeasure(upper.get(0), result.notes(), 3), 0);
        assertEquals(2.5, ScoreNoteTiming.beatInMeasure(upper.get(2), result.notes(), 3), 0);
    }
}
