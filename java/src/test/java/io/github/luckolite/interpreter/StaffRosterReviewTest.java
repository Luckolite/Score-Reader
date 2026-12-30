// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class StaffRosterReviewTest {
    private static final int WIDTH = 2048, HEIGHT = 160;
    private static final int[] LEFT = {95, 241}, RIGHT = {235, 430};
    private static final int[] HEADS = {117, 148, 179, 291, 341, 391};
    private static final ScoreMeterChange METER = new ScoreMeterChange(0, 4, 4);

    @Test
    public void physicalSupportScalesWithThePrintedStaffRatherThanBlankPageWidth() {
        var page = new Fixture();
        var evidence = page.request();
        assertNotNull(evidence);
        assertEquals(0, evidence.owner(36));
        assertEquals(1, evidence.owner(102));
        assertTrue(evidence.right() - evidence.left() < WIDTH / 3);
        assertEquals(2, StaffRosterReview.crops(evidence, true, WIDTH, HEIGHT).size());
        assertTrue(StaffRosterReview.crops(evidence, true, WIDTH, 10000).isEmpty());
        var alreadyRead = page.score(page.crops().get(0), false, 0);
        assertNull(StaffRosterReview.plan(alreadyRead, page.labels, page.gray, WIDTH, HEIGHT));

        for (int y = 49; y < 90; y++) Arrays.fill(page.gray, y * WIDTH + 44, y * WIDTH + 57, (byte) 250);
        assertNull(page.request());
    }

    @Test
    public void twoReadsNeedBothPhysicalBarlinesAndEverySourceHead() {
        var fixture = new Fixture();
        var evidence = fixture.request();
        assertNotNull(evidence);
        var crops = fixture.crops();
        var first = fixture.score(crops.get(0), false, 0);
        var second = fixture.score(crops.get(1), false, 0);
        assertTrue(fixture.agrees(first, second, evidence));
        assertFalse(fixture.agrees(first, fixture.score(crops.get(1), false, 1), evidence));
        fixture.erase(HEADS[0] - 6, HEADS[0] + 7, 96, 109);
        assertFalse(fixture.agrees(first, second, evidence));

        var erasedLine = new Fixture();
        erasedLine.erase(230, 241, 20, 120);
        assertFalse(erasedLine.agrees(first, second, evidence));
    }

    @Test
    public void mergePreservesPrimaryNoteFieldsAndRejectsDifferentKey() {
        var f = new Fixture();
        var ev = f.request();
        assertNotNull(ev);
        var crop = f.crops().get(0);
        var primary = f.score(new StaffRosterReview.Crop(0, WIDTH, WIDTH, HEIGHT), true, 0);
        var detail = f.score(crop, false, 0);
        var recovered = StaffRosterReview.recover(primary, detail, ev, f.labels, f.gray, WIDTH, HEIGHT, 0, METER);
        assertEquals(12, recovered.notes().size());
        var retained = recovered.notes().get(0);
        assertEquals(2, retained.staffCount());
        assertEquals(primary.notes().get(0).positionInMeasure(), retained.positionInMeasure(), 0);
        assertEquals(primary.notes().get(0).staffStep(), retained.staffStep());
        assertEquals(primary.keyChanges(), recovered.keyChanges());
        assertSame(primary, StaffRosterReview.recover(primary, f.score(crop, false, 1), ev,
                f.labels, f.gray, WIDTH, HEIGHT, 0, METER));
    }

    @Test public void insetBandUsesLocalCoordinatesEvenWithInkOutsideBothEdges() {
        var page = new Fixture();
        int first = 37;
        byte[] labels = new byte[(HEIGHT + 80) * WIDTH], gray = new byte[labels.length];
        Arrays.fill(labels, OmrMeasurePostProcessor.STAFF);
        System.arraycopy(page.labels, 0, labels, WIDTH * first, page.labels.length);
        System.arraycopy(page.gray, 0, gray, WIDTH * first, page.gray.length);
        var reference = StaffRosterReview.find(page.labels, page.gray, WIDTH, HEIGHT);
        assertNotNull(reference);
        assertEquals(reference, StaffRosterReview.findBand(labels, gray, WIDTH, first, first + HEIGHT));
        Arrays.fill(labels, OmrMeasurePostProcessor.STAFF);
        Arrays.fill(gray, (byte) 42);
        assertNull(StaffRosterReview.findBand(labels, gray, WIDTH, first, first + HEIGHT));
        assertNull(StaffRosterReview.findBand(labels, gray, WIDTH, first, first + HEIGHT + 100));
    }

    private static final class Fixture {
        final byte[] labels = new byte[WIDTH * HEIGHT], gray = new byte[labels.length];

        Fixture() {
            Arrays.fill(gray, (byte) 250);
            for (int top : new int[] {24, 90}) {
                for (int y = top; y <= top + 24; y += 6) {
                    Arrays.fill(gray, y * WIDTH + 51, y * WIDTH + 434, (byte) 78);
                    Arrays.fill(labels, y * WIDTH + 51, y * WIDTH + 434, OmrMeasurePostProcessor.STAFF);
                }
            }
            for (int x : new int[] {51, RIGHT[0], RIGHT[1]})
                for (int y = 24; y <= 114; y++) gray[y * WIDTH + x] = 30;
            for (int x : HEADS) {
                for (int y : new int[] {36, 102}) {
                    for (int row = y - 2; row <= y + 2; row++) {
                        Arrays.fill(gray, row * WIDTH + x - 4, row * WIDTH + x + 5, (byte) 44);
                        Arrays.fill(labels, row * WIDTH + x - 4, row * WIDTH + x + 5, OmrMeasurePostProcessor.NOTEHEAD);
                    }
                }
            }
        }

        void erase(int x0, int x1, int y0, int y1) {
            for (int y = y0; y < y1; y++) Arrays.fill(gray, y * WIDTH + x0, y * WIDTH + x1, (byte) 250);
        }

        StaffRosterReview.Evidence request() {
            return StaffRosterReview.find(labels, gray, WIDTH, HEIGHT);
        }

        List<StaffRosterReview.Crop> crops() {
            return StaffRosterReview.crops(request(), true, WIDTH, HEIGHT);
        }

        boolean agrees(ScorePageInterpretation a, ScorePageInterpretation b, StaffRosterReview.Evidence evidence) {
            var crops = crops();
            return StaffRosterReview.corroboratesEmpty(a, crops.get(0), b, crops.get(1),
                    evidence, labels, gray, WIDTH, HEIGHT);
        }

        ScorePageInterpretation score(StaffRosterReview.Crop crop, boolean single, int key) {
            var notes = new ArrayList<ScoreNoteEvent>();
            var measures = new ArrayList<MeasureRegion>();
            for (int bar = 0; bar < LEFT.length; bar++) {
                float left = (LEFT[bar] - crop.left()) / (float) (crop.right() - crop.left());
                float right = (RIGHT[bar] - crop.left()) / (float) (crop.right() - crop.left());
                measures.add(new MeasureRegion(left, right, .1f, .86f));
                for (int staff = 0; staff < (single ? 1 : 2); staff++) {
                    for (int i = bar * 3; i < bar * 3 + 3; i++) {
                        float position = (HEADS[i] - LEFT[bar]) / (float) (RIGHT[bar] - LEFT[bar]);
                        notes.add(new ScoreNoteEvent(bar, position, 4, staff, single ? 1 : 2,
                                (staff == 0 ? 36f : 102f) / HEIGHT, false, 0, 0,
                                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
                    }
                }
            }
            return new ScorePageInterpretation(measures, notes, 0, List.of(new ScoreKeyChange(0, key)),
                    List.of(), List.of(METER), List.of(), List.of(), List.of(), List.of());
        }
    }
}
