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
}
