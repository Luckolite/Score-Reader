// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedClosingQuarterTest {
    private static final int W = 300, H = 360;

    private static List<ScoreRestEvent> read(int x, int height, boolean complete) {
        var labels = new byte[W * H];
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int top : new int[] {70, 250}) {
            for (int y = 0; y < 60; y++) {
                int span = y < 10 || y >= 28 && y <= 35 ? 6 : 15;
                int left = 230 + (y < 28 ? 4 : 0);
                int at = (top + y) * W + left;
                Arrays.fill(labels, at, at + span, OmrMeasurePostProcessor.STEM_OR_REST);
                Arrays.fill(ink, at, at + span, (byte) 25);
            }
        }
        byte[] raw = ink.clone();
        if (!complete) Arrays.fill(raw, W * 70, W * 130, (byte) 255);
        var suspect = new ScoreRestEvent(0, x / (float) W, 280f / H, height / (float) H, 1, 2, .25);
        var n = new ScoreNoteEvent(0, .50f, 4, 0, 2, .3f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1, 1, 0, 0);
        return OmrScoreInterpreter.recoverParallelTerminalQuarterRests(List.of(suspect), List.of(n),
                List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(new SixteenthRestDetector.Staff(60, 140, 20, 0, 2),
                        new SixteenthRestDetector.Staff(240, 320, 20, 1, 2)), labels, ink, raw, W, H);
    }

    @Test public void matchedTallContoursReplaceOneShortProposal() {
        var rests = read(239, 60, true);
        assertEquals(2, rests.size());
        for (int i = 0; i < 2; i++) {
            assertEquals(i, rests.get(i).staffIndex());
            assertEquals(1, rests.get(i).durationBeats(), 0);
        }
    }

    @Test public void mismatchedPositionSizeOrSourcePreservesOriginal() {
        for (var rests : List.of(read(211, 60, true), read(239, 34, true), read(239, 60, false))) {
            assertEquals(1, rests.size());
            assertEquals(.25, rests.get(0).durationBeats(), 0);
        }
    }

    @Test public void ledgerStrokeVetoesSpaceCorrection() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 245);
        assertTrue(OmrScoreInterpreter.clearLedgerShoulder(ink, W, H, 70, 90, 20));
        Arrays.fill(ink, 90 * W + 48, 90 * W + 90, (byte) 40);
        assertFalse(OmrScoreInterpreter.clearLedgerShoulder(ink, W, H, 70, 90, 20));
    }
}
