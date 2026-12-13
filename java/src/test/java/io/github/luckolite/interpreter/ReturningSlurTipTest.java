// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public final class ReturningSlurTipTest {
    private static final int W = 200, H = 200;

    @Test
    public void aThinReturningSlurOwnsItsPartialNoteheadLabel() throws Exception {
        byte[] ink = staffWithStemmedNotes();
        for (int x = 76; x <= 117; x++) {
            double f = (x - 76) / 41.0;
            int row = 142 + (int) Math.round(8 * 4 * f * (1 - f));
            for (int y = row - 1; y <= row + 1; y++) ink[y * W + x] = 0;
        }
        assertEquals(1, rejected(ink, ink.clone()).size());
        assertEquals(List.of(), rejected(ink, staffWithStemmedNotes()));
    }

    @Test
    public void anIndependentSmallOpenNoteRetainsItsHead() throws Exception {
        byte[] ink = staffWithStemmedNotes();
        for (int y = -3; y <= 3; y++) {
            for (int x = -6; x <= 6; x++) {
                double radius = x * x / 36.0 + y * y / 9.0;
                if (radius >= .50 && radius <= 1.1) ink[(144 + y) * W + 111 + x] = 0;
            }
        }
        assertEquals(List.of(), rejected(ink, ink.clone()));
    }

    @Test
    public void theReturningRuleStrokeRetainsABelowSlurOnTheTwoBeamOwners() {
        byte[] printed = staffWithStemmedNotes();
        for (int x = 76; x <= 117; x++) {
            double f = (x - 76) / 41.0;
            int row = 142 + (int) Math.round(8 * 4 * f * (1 - f));
            for (int y = row - 1; y <= row + 1; y++) printed[y * W + x] = 0;
        }
        var track = StaffPitchTrack.fromVerifiedSamples(List.of(
                new float[] {55, 140, 14}, new float[] {70, 140, 14},
                new float[] {95, 140, 14}, new float[] {120, 140, 14},
                new float[] {135, 140, 14}));
        var frame = new PrintedSlurPageCapture.Frame<>(10, 75, 190, 160, track, List.of(
                new PrintedSlurOwners.GeometryHead(0, 70, 118, 0, 2),
                new PrintedSlurOwners.GeometryHead(1, 120, 111, 0, 2)));
        var first = new ScoreNoteEvent(0, .55f, 3, 0, 2, 118f / H, false, 0, 2)
                .withStemDirection(1);
        var second = new ScoreNoteEvent(0, .80f, 4, 0, 2, 111f / H, false, 0, 2)
                .withStemDirection(1);
        var empty = new PrintedSlurPageCapture.Result(ScoreSlurSource.empty(2), Map.of(), false);
        var proved = PrintedSlurRecognition.recoverBottomRulePhrases(empty, 1, List.of(first, second),
                List.of(frame), printed, printed.clone(), W, H);
        var spans = proved.source().spans();
        assertEquals(1, spans.size());
        assertEquals(ScoreSlurSpan.Placement.BELOW, spans.get(0).placement());
        assertEquals(new ScoreSlurPages.Anchor(1, 0), spans.get(0).start());
        assertEquals(new ScoreSlurPages.Anchor(1, 1), spans.get(0).end());
        var erased = PrintedSlurRecognition.recoverBottomRulePhrases(empty, 1, List.of(first, second),
                List.of(frame), printed, staffWithStemmedNotes(), W, H);
        assertEquals(List.of(), erased.source().spans());
    }

    private static byte[] staffWithStemmedNotes() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = 84; y <= 140; y += 14) Arrays.fill(ink, y * W + 10, y * W + 190, (byte) 0);
        stemmedHead(ink, 70, 118);
        stemmedHead(ink, 120, 111);
        return ink;
    }

    private static void stemmedHead(byte[] ink, int x, int y) {
        for (int row = y - 6; row <= y + 6; row++)
            Arrays.fill(ink, row * W + x - 7, row * W + x + 8, (byte) 0);
        for (int row = y - 31; row < y; row++) ink[row * W + x + 7] = 0;
    }

    private static List<?> rejected(byte[] prepared, byte[] original) throws Exception {
        Class<?> staff = Class.forName(OmrScoreInterpreter.class.getName() + "$Staff");
        var staffConstructor = staff.getDeclaredConstructor(float.class, float.class, float.class);
        staffConstructor.setAccessible(true);
        Class<?> component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var head = component.getDeclaredConstructor(
                int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        head.setAccessible(true);
        var reject = OmrScoreInterpreter.class.getDeclaredMethod("returningSlurTips",
                byte[].class, byte[].class, int.class, int.class, List.class, List.class);
        reject.setAccessible(true);
        List<Object> heads = List.of(
                head.newInstance(185, 63, 77, 112, 124, 70f, 118f),
                head.newInstance(185, 113, 127, 105, 117, 120f, 111f),
                head.newInstance(45, 106, 117, 141, 148, 111f, 144f));
        return (List<?>) reject.invoke(null, prepared, original, W, H, heads,
                List.of(staffConstructor.newInstance(84f, 140f, 14f)));
    }
}
