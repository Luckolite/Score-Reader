// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class TinyExcessReviewTest {
    private boolean requested(boolean extra, boolean aligned, boolean terminal) {
        int width = 1200, height = 180;
        byte[] source = new byte[width * height], labels = new byte[source.length];
        Arrays.fill(source, (byte) 255);
        for (int base : new int[]{28, 110})
            for (int row = base; row <= base + 32; row += 8)
                Arrays.fill(source, row * width + 60, row * width + 1140, (byte) 125);
        for (int row = 28; row < 143; row++) source[row * width + 420] = source[row * width + 780] = 50;
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int bar = 0; bar < 3; bar++) {
            bars.add(new MeasureRegion(.05f + bar * .3f, .35f + bar * .3f, .08f, .92f));
            for (int hand = 0; hand < 2; hand++) for (int i = 0; i < 5; i++) {
                float pos = .1f + i * .19f;
                if (!aligned && hand == 1 && bar == 1 && i == 1) pos += .05f;
                int x = 60 + bar * 360 + Math.round(pos * 360);
                int y = 44 + hand * 82;
                for (int row = y - 3; row <= y + 3; row++) {
                    Arrays.fill(source, row * width + x - 4, row * width + x + 5, (byte) 30);
                    Arrays.fill(labels, row * width + x - 4, row * width + x + 5, OmrMeasurePostProcessor.NOTEHEAD);
                }
                if (terminal && hand == 1 && i == 4) continue;
                int flags = terminal ? hand == 0 && i >= 3 ? i - 2 : 0 : i < 2 ? i + 1 : 0;
                int dots = terminal
                        ? hand == 0 && (i == 3 || extra && i == 4 && bar == 1) ? 1 : 0
                        : i == 0 || extra && i == 1 && bar == 1 && hand == 0 ? 1 : 0;
                notes.add(new ScoreNoteEvent(bar, pos, 4, hand, 2, y / (float) height, false,
                        dots, flags, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, flags == 0 ? 1 : 0));
            }
        }
        var meter = new ScoreMeterChange(0, 4, 4);
        var page = new ScorePageInterpretation(bars, notes).withMeterChanges(List.of(meter));
        return RecognitionReview.plan(page, meter, width, 0, new int[0], labels, source, height).pair() != null;
    }

    @Test public void aSingleDotNeedsAnAlignedUndottedSixteenthInTheOtherHand() {
        assertTrue(requested(true, true, false));
        assertFalse(requested(false, true, false));
        assertFalse(requested(true, false, false));
    }
    @Test public void terminalSixteenthCanDisagreeWithAClosedStaffOfQuarters() {
        assertTrue(requested(true, true, true));
        assertFalse(requested(false, true, true));
    }
}
