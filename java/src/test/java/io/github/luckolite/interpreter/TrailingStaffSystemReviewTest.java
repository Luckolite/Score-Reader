// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class TrailingStaffSystemReviewTest {
    private static final int W = 1088, H = 340, LEFT = 48, RIGHT = 340;
    private static final int[] HEAD_X = {90, 159, 228, 288};


    @Test
    public void restoresOnlyThePhysicalTailWithIndependentClockAndClefEvidence() {
        var frame = new Fixture();
        var page = frame.page();
        var plan = frame.plan(page);
        assertNotNull(plan);
        var result = frame.append(page, plan, ScoreNoteEvent.CLEF_UNKNOWN);
        assertEquals(2, result.measures().size());
        assertEquals(page.measures().get(0), result.measures().get(0));
        assertTrue(result.measures().get(1).top() > page.measures().get(0).bottom());
        assertEquals(page.notes(), result.notes().subList(0, 2));
        assertEquals(10, result.notes().size());
        for (var note : result.notes().subList(2, 10)) {
            assertEquals(1, note.measureIndex());
            assertEquals(note.staffIndex() == 0 ? ScoreNoteEvent.CLEF_TREBLE : ScoreNoteEvent.CLEF_BASS,
                    note.clefBottomDiatonic());
        }
        assertEquals(13, result.firstMeasureNumber());
        assertEquals(page.keyChanges(), result.keyChanges());
    }

    @Test
    public void explicitClefConflictOrMissingBarlineKeepsOriginal() {
        var frame = new Fixture();
        var page = frame.page();
        var plan = frame.plan(page);
        assertNotNull(plan);
        assertSame(page, frame.append(page, plan, ScoreNoteEvent.CLEF_BASS));
        frame.erase(RIGHT - 6, RIGHT + 6, 199, 296);
        assertSame(page, frame.append(page, plan, ScoreNoteEvent.CLEF_TREBLE));
    }

    @Test
    public void noRereadWhenSourceLacksTheConnectorOrIsAlreadyCovered() {
        var frame = new Fixture();
        var page = frame.page();
        var plan = frame.plan(page);
        assertNotNull(plan);
        assertNull(frame.plan(frame.append(page, plan, ScoreNoteEvent.CLEF_TREBLE)));
        frame.erase(48, 53, 229, 266);
        assertNull(frame.plan(page));
    }

    private static final class Fixture {
        final byte[] labels = new byte[W * H], raw = new byte[labels.length];

        Fixture() {
            Arrays.fill(raw, (byte) 250);
            for (int top : new int[] {200, 267}) {
                for (int y = top; y <= top + 28; y += 7) {
                    Arrays.fill(raw, y * W + LEFT, y * W + RIGHT + 1, (byte) 85);
                    Arrays.fill(labels, y * W + LEFT, y * W + RIGHT + 1, OmrMeasurePostProcessor.STAFF);
                }
            }
            for (int y = 200; y <= 295; y++) {
                raw[y * W + 50] = 55;
                raw[y * W + RIGHT] = 55;
            }
            for (int x : HEAD_X) {
                for (int y : new int[] {217, 280}) {
                    for (int row = y - 2; row <= y + 2; row++) {
                        Arrays.fill(raw, row * W + x - 4, row * W + x + 5, (byte) 50);
                        Arrays.fill(labels, row * W + x - 4, row * W + x + 5, OmrMeasurePostProcessor.NOTEHEAD);
                    }
                }
            }
        }

        void erase(int left, int right, int top, int bottom) {
            for (int y = top; y < bottom; y++) Arrays.fill(raw, y * W + left, y * W + right, (byte) 250);
        }


        ScorePageInterpretation page() {
            var bars = List.of(new MeasureRegion(.05f, .32f, .075f, .46f));
            var notes = List.of(note(0, .3f, .20f, ScoreNoteEvent.CLEF_TREBLE),
                    note(1, .3f, .35f, ScoreNoteEvent.CLEF_BASS));
            return new ScorePageInterpretation(bars, notes, 13, List.of(new ScoreKeyChange(0, 2)),
                    List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        }

        TrailingStaffSystemReview.Plan plan(ScorePageInterpretation page) {
            return TrailingStaffSystemReview.plan(page, labels, raw, W, H);
        }

        ScorePageInterpretation append(ScorePageInterpretation page, TrailingStaffSystemReview.Plan plan, int checkClef) {
            var a = detail(plan.crops().get(0), ScoreNoteEvent.CLEF_TREBLE);
            var b = detail(plan.crops().get(1), checkClef);
            return TrailingStaffSystemReview.append(page, a, b, plan, labels, raw, W, H);
        }

        private ScorePageInterpretation detail(StaffRosterReview.Crop crop, int clef) {
            float left = LEFT / (float) crop.right(), right = RIGHT / (float) crop.right();
            float top = (183 - crop.top()) / (float) (crop.bottom() - crop.top());
            float bottom = (318 - crop.top()) / (float) (crop.bottom() - crop.top());
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int x : HEAD_X) {
                float pos = (x - LEFT) / (float) (RIGHT - LEFT);
                notes.add(note(0, pos, (217 - crop.top()) / (float) (crop.bottom() - crop.top()), clef));
                notes.add(note(1, pos, (280 - crop.top()) / (float) (crop.bottom() - crop.top()),
                        ScoreNoteEvent.CLEF_BASS));
            }
            return new ScorePageInterpretation(List.of(new MeasureRegion(left, right, top, bottom)), notes,
                    0, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        }

        private static ScoreNoteEvent note(int staff, float position, float y, int clef) {
            return new ScoreNoteEvent(0, position, 4, staff, 2, y,
                    false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(clef);
        }
    }
}
