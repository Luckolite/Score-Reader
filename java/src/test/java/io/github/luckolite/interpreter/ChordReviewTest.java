// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChordReviewTest {
    private static ScorePageInterpretation page(boolean clear, boolean separate, boolean changePitch,
                                                boolean differentPeer, boolean reverse) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 2; bar++) {
            for (int hand = 0; hand < 2; hand++) {
                for (int attack = 0; attack < 5; attack++) {
                    int count = hand == 0 && attack == 1 ? 2 : 1;
                    boolean eighth = hand == 1 && differentPeer ? attack >= 3 : attack < 2;
                    if (!clear && hand == 0 && attack == 1 && bar == 1) eighth = false;
                    for (int i = 0; i < count; i++) {
                        int member = reverse ? count - i - 1 : i;
                        int step = attack + member * 2 + (member == 1 && changePitch ? 1 : 0);
                        notes.add(new ScoreNoteEvent(bar, .1f + .19f * attack, step, hand, 2,
                                .3f + hand * .4f - .01f * step, false, 0, eighth ? 1 : 0,
                                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, eighth ? 0 : 1)
                                .withStemDirection(member == 1 && separate ? -1 : 1));
                    }
                }
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
    }

    @Test public void alignedStaffAndIndependentReadCloseOverfullChord() {
        var first = page(false, false, false, false, false);
        var retry = page(true, false, false, false, true);
        assertTrue(RecognitionReview.needsDeepReview(first, null, new int[0]));
        assertFalse(RecognitionReview.needsDeepReview(retry, null, new int[0]));
        assertTrue(RecognitionReview.preferRetry(first, retry, null, false));
        assertFalse(RecognitionReview.preferRetry(retry, first, null, false));
    }

    @Test public void refuseContraryVoicesMovedPitchesOrDifferentPeerPulses() {
        var first = page(false, false, false, false, false);
        var voices = page(false, true, false, false, false);
        assertFalse(RecognitionReview.needsDeepReview(voices, null, new int[0]));
        assertFalse(RecognitionReview.preferRetry(first, page(true, false, true, false, false), null, false));
        assertFalse(RecognitionReview.preferRetry(page(false, false, false, true, false),
                page(true, false, false, true, false), null, false));
    }

    private static final int W = 180, H = 100, Y = 34, X = 90;

    private static byte[] curvedReturn() {
        byte[] raw = new byte[W * H];
        java.util.Arrays.fill(raw, (byte)255);
        for (int d = -2; d <= 33; d++) raw[(Y + d) * W + X - 6] = 0;
        for (int d = 5; d <= 30; d++) {
            int col = X - 6 + (30 - d) / 2;
            raw[(Y + d) * W + col] = 0;
            raw[(Y + d) * W + col + 1] = 0;
        }
        return raw;
    }

    private static boolean isolated(byte[] raw) {
        var frame = new StaffGeometryReview.Pair((Y + 20f) / H, .9f, 10f / H, 10f / W, 1, W, raw);
        return RecognitionReview.singleCurve(frame, X / (float)W, Y / (float)H, 0);
    }

    @Test public void onlyPrintedRulesCanCrossAnIsolatedFlag() {
        byte[] raw = curvedReturn();
        assertTrue(isolated(raw));
        for (int x = X - 12; x <= X + 12; x++) raw[(Y + 10) * W + x] = 0;
        assertTrue(isolated(raw));
        for (int x = X - 12; x <= X + 12; x++) raw[(Y + 15) * W + x] = 0;
        assertFalse(isolated(raw));
    }

    @Test public void aSecondBodyOrBrokenCurveProtectsTheRest() {
        byte[] broken = curvedReturn();
        java.util.Arrays.fill(broken, (Y + 13) * W + X, (Y + 13) * W + X + 12, (byte)255);
        assertFalse(isolated(broken));
        for (int offset : new int[]{-2, 0, 2}) {
            byte[] rest = curvedReturn();
            for (int d = 8; d <= 22; d++) {
                int col = X + offset + Math.abs(15 - d) / 2;
                for (int k = 0; k < 4; k++) rest[(Y + d) * W + col + k] = 0;
            }
            assertFalse(isolated(rest));
        }
    }
}
