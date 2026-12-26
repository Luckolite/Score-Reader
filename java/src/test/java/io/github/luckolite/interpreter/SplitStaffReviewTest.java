// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class SplitStaffReviewTest {
    private static final int W = 1200, H = 160;

    private static ScorePageInterpretation page(boolean merged, boolean separate, boolean mismatch) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < (merged ? 3 : 6); m++) {
            int col = m % 3;
            bars.add(new MeasureRegion(.05f + col * .3f, .35f + col * .3f,
                    m < 3 || !separate ? .08f : .52f, merged || m >= 3 ? .92f : .48f));
            for (int hand = 0; hand < 2; hand++) {
                if (!merged && hand != m / 3) continue;
                for (int beat = 0; beat < 4; beat++) {
                    int step = mismatch && hand == 1 && m == 1 && beat == 2 ? 7 : 4;
                    float y = ((hand == 0 ? 52 : 124) - 3f * step) / H;
                    notes.add(new ScoreNoteEvent(m, .1f + beat * .22f, step, merged ? hand : 0,
                            merged ? 2 : 1, y, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
                }
            }
        }
        var p = new ScorePageInterpretation(bars, notes);
        return merged ? p.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4))) : p;
    }

    @Test public void sameNoteCountStillNeedsOneClockWhenTheSystemIsJoined() {
        var raw = new byte[W * H];
        var labels = new byte[W * H];
        Arrays.fill(raw, (byte) 250);
        for (int base : new int[]{28, 100}) {
            for (int y = base; y <= base + 24; y += 6)
                Arrays.fill(raw, y * W + 60, y * W + 1140, (byte) 125);
            for (int x = 100; x < 1140; x += 80)
                for (int y = base + 12; y < base + 19; y++) {
                    Arrays.fill(raw, y * W + x, y * W + x + 8, (byte) 40);
                    Arrays.fill(labels, y * W + x, y * W + x + 8, OmrMeasurePostProcessor.NOTEHEAD);
                }
        }
        var a = page(false, true, false);
        var b = page(true, true, false);
        assertNull(StaffGeometryReview.undersampled(a, labels, raw, W, H));
        for (int y = 28; y <= 132; y++) raw[y * W + 420] = raw[y * W + 780] = 80;
        var frame = StaffGeometryReview.undersampled(a, labels, raw, W, H);
        var detail = raw.clone();
        for (int i = 0; i < detail.length; i++) if (detail[i] == 125) detail[i] = 40;
        assertTrue(RecognitionReview.restoresPair(a, b, frame, labels, detail, W, H));
        assertFalse(RecognitionReview.restoresPair(page(false, false, false), b, frame, labels, detail, W, H));
        assertFalse(RecognitionReview.restoresPair(a, page(true, true, true), frame, labels, detail, W, H));
    }

    @Test public void survivingApproachCannotBeDroppedAsAFlag() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 245);
        var frame = new StaffGeometryReview.Pair(.4f, .9f, .075f, 12f / W, 60, W, ink);
        var note = new ScoreNoteEvent(0, .5f, 3, 0, 2, 46f / H, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        Arrays.fill(ink, 52 * W, 53 * W, (byte) 60);
        assertTrue(StaffGeometryReview.clearApproach(frame, note, .5f));
        for (int i = 5; i <= 22; i++) ink[(46 + i / 2) * W + W / 2 - i] = 50;
        assertFalse(StaffGeometryReview.clearApproach(frame, note, .5f));
        assertFalse(StaffGeometryReview.clearApproach(frame, note, 0));
    }

    @Test public void splitHeadNeedsOnePitchOwnerAndCannotSwallowOrnaments() {
        var lower = new ScoreNoteEvent(0, .25f, 3, 0, 2, .51f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1);
        var upper = new ScoreNoteEvent(0, .26f, 4, 0, 2, .48f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1);
        var owner = upper.withBeamDotsAndStem(1, 0, -1, 0);
        assertTrue(RecognitionReview.sameShaft(lower, upper, owner));
        assertFalse(RecognitionReview.sameShaft(lower.withStemDirection(1), upper, owner));
        assertFalse(RecognitionReview.sameShaft(lower, upper, owner.withStemDirection(1)));
        assertFalse(RecognitionReview.sameShaft(lower, upper, owner.withWrittenAccidental(1)));
        assertFalse(RecognitionReview.sameShaft(lower.withArticulations(NoteOrnament.GRACE), upper, owner));
        assertFalse(RecognitionReview.sameShaft(lower, upper.withArticulations(NoteArticulation.ACCENT), owner));
        assertFalse(RecognitionReview.sameShaft(lower, upper, owner.withBoundaryTies(1)));
    }

    @Test public void aRealRestOnACompleteLineIsNotARescanRequest() {
        var bar = new MeasureRegion(.05f, .95f, .08f, .92f);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 3; i++)
            notes.add(new ScoreNoteEvent(0, .1f + .2f * i, 4, 0, 2, .25f,
                    false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1));
        notes.set(0, notes.get(0).withFollowingRest(.5f));
        notes.add(new ScoreNoteEvent(0, .7f, 4, 0, 2, .25f, false, 0, 1, 2, 0));
        var rest = new ScoreRestEvent(0, .2f, .3f, .13f, 0, 2, .5);
        var page = new ScorePageInterpretation(List.of(bar), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        assertFalse(RecognitionReview.loneEighth(page.withRests(List.of(rest))));
        var over = page.withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        assertTrue(RecognitionReview.loneEighth(over.withRests(List.of(rest))));
        assertFalse(RecognitionReview.loneEighth(over.withRests(List.of(rest, rest))));
        var other = new ScoreRestEvent(0, .2f, .3f, .13f, 1, 2, .5);
        assertFalse(RecognitionReview.loneEighth(over.withRests(List.of(other))));
    }
}
