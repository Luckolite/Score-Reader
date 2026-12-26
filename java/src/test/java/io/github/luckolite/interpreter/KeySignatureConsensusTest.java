// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
public class KeySignatureConsensusTest {
    private static final int WIDTH = 560, HEIGHT = 470;

    private static void pixel(byte[] labels, int x, int y, int label) {
        labels[y * WIDTH + x] = (byte) label;
    }

    private static void flat(byte[] labels, int x, int top) {
        for (int y = top; y <= top + 20; y++) pixel(labels, x, y, 3);
        for (int y = top + 10; y <= top + 17; y++) {
            int reach = y <= top + 13 ? y - top - 9 : top + 18 - y;
            for (int col = x + 1; col <= x + Math.max(2, reach); col++) pixel(labels, col, y, 3);
        }
    }

    private static void staff(byte[] labels, int top, int[] counts) {
        for (int y = top; y <= top + 40; y += 10)
            for (int x = 20; x < 540; x++) pixel(labels, x, y, 4);
        int bar = 80;
        int[] flatTops = {-4, 3, -10, 0, 9};
        for (int count : counts) {
            for (int y = top; y <= top + 40; y++) pixel(labels, bar, y, 1);
            for (int i = 0; i < count; i++) flat(labels, bar + 22 + 16 * i, top + flatTops[i]);
            int head = bar + 135;
            for (int y = top + 28; y <= top + 32; y++)
                for (int x = head - 3; x <= head + 3; x++) pixel(labels, x, y, 2);
            for (int y = top; y <= top + 30; y++) pixel(labels, head + 3, y, 1);
            bar += 220;
        }
    }

    private static List<ScoreKeyChange> read(int[] upper, int[] lower, int[] third, boolean withGray) {
        byte[] labels = new byte[WIDTH * HEIGHT];
        staff(labels, 80, upper);
        if (lower != null) staff(labels, 196, lower);
        if (third != null) staff(labels, 312, third);
        byte[] gray = null;
        if (withGray) {
            gray = new byte[labels.length];
            for (int i = 0; i < labels.length; i++) gray[i] = labels[i] == 0 ? (byte) 255 : 0;
        }
        float bottom = third != null ? .79f : lower != null ? .53f : .27f;
        List<MeasureRegion> measures = upper.length == 1
                ? List.of(new MeasureRegion(80f / WIDTH, .90f, .14f, bottom))
                : List.of(new MeasureRegion(80f / WIDTH, 300f / WIDTH, .14f, bottom),
                        new MeasureRegion(300f / WIDTH, .94f, .14f, bottom));
        return OmrScoreInterpreter.analyze(labels, gray, WIDTH, HEIGHT, measures).keyChanges();
    }

    @Test
    public void opposingOpeningCountsDoNotEstablishGlobalKey() {
        for (boolean raw : new boolean[]{false, true}) {
            for (int upper = 2; upper <= 5; upper++) {
                for (int lower = 2; lower <= 5; lower++) {
                    if (upper == lower) continue;
                    assertTrue(upper + "/" + lower + " raw=" + raw,
                            read(new int[]{upper}, new int[]{lower}, null, raw).isEmpty());
                }
            }
        }
    }

    @Test
    public void conflictingLaterCountsLeaveEstablishedKeyInEffect() {
        for (boolean raw : new boolean[]{false, true}) {
            for (int upper = 3; upper <= 5; upper++) {
                for (int lower = 3; lower <= 5; lower++) {
                    if (upper == lower) continue;
                    assertEquals(upper + "/" + lower + " raw=" + raw, List.of(new ScoreKeyChange(0, -2)),
                            read(new int[]{2, upper}, new int[]{2, lower}, new int[]{2, 0}, raw));
                }
            }
        }
    }

    @Test
    public void matchingAndSingleStaffCountsStillEstablishKey() {
        for (boolean raw : new boolean[]{false, true}) {
            for (int count = 2; count <= 5; count++) {
                var key = List.of(new ScoreKeyChange(0, -count));
                assertEquals(key, read(new int[]{count}, new int[]{count}, null, raw));
                assertEquals(key, read(new int[]{count}, null, null, raw));
            }
        }
    }

    @Test
    public void corroboratedLaterCountStillChangesKey() {
        for (boolean raw : new boolean[]{false, true}) {
            var keys = List.of(new ScoreKeyChange(0, -2), new ScoreKeyChange(1, -3));
            assertEquals(keys, read(new int[]{2, 3}, new int[]{2, 3}, new int[]{2, 2}, raw));
        }
    }
}
