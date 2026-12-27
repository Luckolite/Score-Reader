// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class SystemStaffRosterReviewTest {
    private static final int W = 1088, H = 340, LEFT = 48, RIGHT = 340;
    private static final int[] HEAD_X = {90, 159, 228, 288};
    private static final ScoreMeterChange METER = new ScoreMeterChange(0, 4, 4);

    @Test
    public void missingLaneInLaterSystemKeepsTheRestOfThePage() {
        var frame = new Fixture();
        var page = frame.page(false);
        var plan = frame.plan(page);
        assertNotNull(plan);
        assertEquals(1, plan.bars().first());
        assertEquals(2, plan.bars().afterLast());
        assertEquals(0, plan.kept());
        var merged = frame.recover(page, plan, 0);
        assertEquals(page.notes().size() + 4, merged.notes().size());
        assertEquals(page.measures().get(0), merged.measures().get(0));
        assertEquals(page.notes().subList(0, 2), merged.notes().subList(0, 2));
        assertEquals(page.keyChanges(), merged.keyChanges());
        assertEquals(page.meterChanges(), merged.meterChanges());
        assertEquals(13, merged.firstMeasureNumber());
        for (int i = 2; i < 6; i++) {
            var before = page.notes().get(i);
            var after = merged.notes().get(i);
            assertEquals(before.pageY(), after.pageY(), 0);
            assertEquals(before.positionInMeasure(), after.positionInMeasure(), 0);
            assertEquals(0, after.staffIndex());
            assertEquals(2, after.staffCount());
        }
        assertTrue(merged.notes().subList(6, 10).stream().allMatch(note ->
                note.measureIndex() == 1 && note.staffIndex() == 1 && note.staffCount() == 2));
    }

    @Test
    public void keepThePrimaryOnAConflictingKeyOrMissingPrintedHead() {
        var frame = new Fixture();
        var page = frame.page(false);
        var plan = frame.plan(page);
        assertNotNull(plan);
        assertSame(page, frame.recover(page, plan, 2));
        frame.erase(HEAD_X[0] - 8, HEAD_X[0] + 8, 274, 286);
        assertSame(page, frame.recover(page, plan, 0));
    }

    @Test
    public void completeSystemSilentLaneAndBrokenConnectorNeverRequest() {
        var frame = new Fixture();
        assertNull(frame.plan(frame.page(true)));
        frame.erase(48, 53, 229, 266);
        assertNull(frame.plan(frame.page(false)));
        frame = new Fixture();
        for (int x : HEAD_X) frame.erase(x - 9, x + 9, 274, 286);
        assertNull(frame.plan(frame.page(false)));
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

        ScorePageInterpretation page(boolean complete) {
            var bars = List.of(new MeasureRegion(.10f, .91f, .075f, .46f),
                    new MeasureRegion((float) LEFT / W, (float) RIGHT / W, .54f, .71f));
            var notes = new ArrayList<ScoreNoteEvent>();
            notes.add(note(0, 0, 2, .3f, .20f));
            notes.add(note(0, 1, 2, .3f, .35f));
            for (int x : HEAD_X) {
                float pos = (x - LEFT) / (float) (RIGHT - LEFT);
                notes.add(note(1, 0, complete ? 2 : 1, pos, 217f / H));
                if (complete) notes.add(note(1, 1, 2, pos, 280f / H));
            }
            return new ScorePageInterpretation(bars, notes, 13, List.of(), List.of(), List.of(METER),
                    List.of(), List.of(), List.of(), List.of());
        }

        SystemStaffRosterReview.Plan plan(ScorePageInterpretation page) {
            return SystemStaffRosterReview.plan(page, labels, raw, W, H);
        }

        ScorePageInterpretation recover(ScorePageInterpretation page, SystemStaffRosterReview.Plan plan,
                int secondKey) {
            var a = detail(plan.crops().get(0), 0);
            var b = detail(plan.crops().get(1), secondKey);
            return SystemStaffRosterReview.recover(page, a, b, plan, labels, raw, W, H, 0, METER);
        }

        private ScorePageInterpretation detail(StaffRosterReview.Crop crop, int key) {
            float left = LEFT / (float) crop.right(), right = RIGHT / (float) crop.right();
            float top = (183 - crop.top()) / (float) (crop.bottom() - crop.top());
            float bottom = (318 - crop.top()) / (float) (crop.bottom() - crop.top());
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int x : HEAD_X) {
                float pos = (x - LEFT) / (float) (RIGHT - LEFT);
                notes.add(note(0, 0, 2, pos, (217 - crop.top()) / (float) (crop.bottom() - crop.top())));
                notes.add(note(0, 1, 2, pos, (280 - crop.top()) / (float) (crop.bottom() - crop.top())));
            }
            return new ScorePageInterpretation(List.of(new MeasureRegion(left, right, top, bottom)), notes,
                    0, List.of(new ScoreKeyChange(0, key)), List.of(), List.of(METER),
                    List.of(), List.of(), List.of(), List.of());
        }

        private static ScoreNoteEvent note(int bar, int staff, int count, float position, float y) {
            return new ScoreNoteEvent(bar, position, 4, staff, count, y,
                    false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);
        }
    }
}
