// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class WholeLedgerEndingTest {
    private static final int WIDTH = 400, HEIGHT = 360, GAP = 16, X = 200;

    private static byte[] paper() {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        return gray;
    }

    private static void oval(byte[] gray, int x, int y, boolean open) {
        for (int dy = -8; dy <= 8; dy++)
            for (int dx = -13; dx <= 13; dx++) {
                double outside = Math.pow(dx / 13.0, 2) + Math.pow(dy / 8.0, 2);
                double aperture = Math.pow((dx - .26 * dy) / 4.2, 2) + Math.pow(dy / 6.4, 2);
                if (outside <= 1 && (!open || aperture >= 1)) gray[(y + dy) * WIDTH + x + dx] = 0;
            }
    }

    private static void rail(byte[] gray, int y, int halfLength) {
        for (int row = y; row <= y + 1; row++)
            for (int x = X - halfLength; x <= X + halfLength; x++) gray[row * WIDTH + x] = 0;
    }

    private static boolean upper(int missing, boolean open, int peerX) throws Exception {
        byte[] gray = paper();
        oval(gray, X, 100, open);
        oval(gray, peerX, 156, true);
        for (int line = 0; line <= 4; line++)
            if (line != missing) rail(gray, 100 + line * GAP, 18);
        byte[] labels = new byte[gray.length];
        byte headLabel = OmrMeasurePostProcessor.NOTEHEAD;
        for (int[] head : new int[][]{{X, 100}, {peerX, 156}})
            for (int y = head[1] - 8; y <= head[1] + 8; y++)
                for (int x = head[0] - 13; x <= head[0] + 13; x++)
                    if (Math.pow((x - head[0]) / 13.0, 2) + Math.pow((y - head[1]) / 8.0, 2) <= 1)
                        labels[y * WIDTH + x] = headLabel;
        Class<?> secret = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var component = secret.getDeclaredConstructors()[0];
        component.setAccessible(true);
        var head = component.newInstance(329, X - 13, X + 13, 92, 108, (float) X, 100f);
        var peer = component.newInstance(329, peerX - 13, peerX + 13, 148, 164, (float) peerX, 156f);
        Class<?> staffClass = Class.forName(OmrScoreInterpreter.class.getName() + "$Staff");
        var constructor = staffClass.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var staff = constructor.newInstance(180f, 244f, 16f);
        var count = staffClass.getDeclaredField("count");
        count.setAccessible(true);
        count.setInt(staff, 2);
        var proof = OmrScoreInterpreter.class.getDeclaredMethod("upperWholeOctaveOnLedger",
                byte[].class, byte[].class, int.class, int.class, secret, staffClass, staffClass,
                List.class, List.class);
        proof.setAccessible(true);
        return (boolean) proof.invoke(null, labels, gray, WIDTH, HEIGHT,
                head, staff, staff, List.of(staff), List.of(head, peer));
    }

    private static List<ScoreNoteEvent> bass(boolean open, int missing, int shift) {
        byte[] gray = paper();
        int y = 284;
        oval(gray, X, y, open);
        for (int line = 0; line < 2; line++)
            if (line != missing) rail(gray, y - GAP / 2 - line * GAP, 16);
        var note = new ScoreNoteEvent(0, .5f, -5, 1, 2, (float) y / HEIGHT,
                false, 0, 0, 2, 4f).withOctaveShift(shift);
        return FingeringAnnotationFilter.apply(
                List.of(new PlayingTechniqueDetector.Word("2", .45f, 248f / HEIGHT, .55f, .85f)),
                List.of(new PlayingTechniqueDetector.Staff(180, 244, GAP, 1, 2)),
                List.of(new MeasureRegion(0, 1, 0, 1)), List.of(note), gray, WIDTH, HEIGHT);
    }

    @Test
    public void upperSplitPocketNeedsEachLedgerAndAnAlignedHollowOctavePartner() throws Exception {
        assertTrue(upper(-1, true, X));
        for (int line = 1; line <= 4; line++) assertFalse(upper(line, true, X));
        assertFalse(upper(-1, false, X));
        assertFalse(upper(-1, true, X + 6));
    }

    @Test
    public void bassBelowTheStaffNeedsBothShortLedgersAndItsClosedOval() {
        assertEquals(1, bass(true, -1, -1).size());
        assertTrue(bass(false, -1, -1).isEmpty());
        assertTrue(bass(true, 0, -1).isEmpty());
        assertTrue(bass(true, 1, -1).isEmpty());
        // Octave transposition does not change the printed oval or ledger count.
        assertEquals(1, bass(true, -1, 0).size());
        assertTrue(bass(false, -1, 0).isEmpty());
        assertTrue(bass(true, 0, 0).isEmpty());
        assertTrue(bass(true, 1, 0).isEmpty());
    }
}
