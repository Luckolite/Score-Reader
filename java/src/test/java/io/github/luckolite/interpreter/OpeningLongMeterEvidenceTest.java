// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

public final class OpeningLongMeterEvidenceTest {
    private static final int WIDTH = 200;
    private static final int HEIGHT = 96;
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(.1f, .35f, .1f, .8f),
            new MeasureRegion(.35f, .6f, .1f, .8f),
            new MeasureRegion(.6f, .85f, .1f, .8f));
    private static final ScoreMeterChange LONG = new ScoreMeterChange(0, 7, 2);
    private static final ScoreMeterChange ODD = new ScoreMeterChange(0, 5, 8);

    @Test public void shortClockRequiresIndependentCompleteStaffLanes() {
        var labels = new byte[WIDTH * HEIGHT];
        var gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        assertEquals(ODD, review(labels, gray, notes(5, 2), 3));
        assertEquals(LONG, review(labels, gray, notes(5, 1), 3));
        assertEquals(LONG, review(labels, gray, notes(5, 2), 2));
        assertEquals(LONG, review(labels, gray, notes(28, 2), 3));
    }

    @Test public void longerClosedClockCannotReplaceAnUnreadPrintedSignature() {
        var labels = new byte[WIDTH * HEIGHT];
        var gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        var shortReading = new ScoreMeterChange(0, 3, 8);
        assertEquals(shortReading, WrittenMeterLaneEvidence.reviewShortOpening(
                shortReading, labels, gray, gray, WIDTH, HEIGHT, BARS, notes(12, 2), List.of(), 3));
    }

    @Test public void declinedHeaderSurvivesRecordingAsAnUnboundedRival() throws Exception {
        var labels = new byte[WIDTH * HEIGHT];
        var gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        var score = new ScorePageInterpretation(BARS, notes(5, 2)).withMeterChanges(List.of(ODD));
        var producer = ScoreMeterProducerSource.unavailable()
                .withContraryOpening(labels, gray, WIDTH, HEIGHT, LONG);
        var source = ScoreClockContextCapture.capture(labels, gray, WIDTH, HEIGHT, score, null, null, producer);
        var copy = ScoreClockContextWire.decode(ScoreClockContextWire.encode(source),
                score.notes().size(), BARS.size(), 0);
        assertEquals(source, copy);
        assertNotNull(copy);
        assertEquals(1, copy.meters().size());
        var read = copy.meters().get(0);
        assertEquals("7/2", read.text());
        assertEquals(ScoreClockContextSource.Status.CONTRARY, read.status());
        assertEquals(0, read.sampledMembers());
    }

    private static ScoreMeterChange review(byte[] labels, byte[] gray, List<ScoreNoteEvent> notes, int limit) {
        return WrittenMeterLaneEvidence.reviewLongOpening(LONG, labels, gray, gray, WIDTH, HEIGHT,
                BARS, notes, List.of(), limit);
    }

    private static List<ScoreNoteEvent> notes(int count, int staffs) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < BARS.size(); bar++) {
            for (int staff = 0; staff < staffs; staff++) {
                for (int i = 0; i < count; i++) {
                    float x = .06f + .90f * i / count;
                    notes.add(new ScoreNoteEvent(bar, x, 4, staff, 2, .25f + staff * .3f, false, 0, 1));
                }
            }
        }
        return notes;
    }
}
