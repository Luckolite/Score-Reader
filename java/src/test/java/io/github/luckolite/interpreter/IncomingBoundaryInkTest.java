// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class IncomingBoundaryInkTest {
    private static final int W = IncomingTieGridScenes.W, H = IncomingTieGridScenes.H;

    private static int evidence(byte[] labels, byte[] gray, int step) throws Exception {
        var note = IncomingTieGridScenes.note(0, 180, 247 - step * 7, 0, 2, step);
        var event = note.getClass().getDeclaredMethod("event");
        event.setAccessible(true);
        var proof = OmrScoreInterpreter.class.getDeclaredMethod("markBoundaryTieEvidence",
                byte[].class, byte[].class, int.class, int.class, List.class, List.class, int.class);
        proof.setAccessible(true);
        var result = (List<?>) proof.invoke(null, labels, gray, W, H,
                List.of(note), List.of(event.invoke(note)), 2);
        return ((ScoreNoteEvent) result.get(0)).boundaryTies();
    }

    private static int printed(int step, int span, int shift) throws Exception {
        byte[] labels = new byte[W * H], gray = new byte[W * H];
        Arrays.fill(gray, (byte) 245);
        for (int y = 191; y <= 247; y += 14) {
            Arrays.fill(gray, y * W, (y + 1) * W, (byte) 0);
            Arrays.fill(labels, y * W, (y + 1) * W, (byte) 4);
        }
        int left = 167 - span;
        IncomingTieGridScenes.curve(gray, labels, left, span, 247 - step * 7, 7, 5);
        if (shift != 0) {
            // Two vertical strokes and a curved foot occupy the same columns.
            for (int y = 193; y < 232; y++) {
                int at = y * W + left + shift - 1;
                for (int dx : new int[]{0, span - 6}) {
                    Arrays.fill(gray, at + dx, at + dx + 7, (byte) 0);
                    Arrays.fill(labels, at + dx, at + dx + 7, (byte) 5);
                }
            }
        }
        return evidence(labels, gray, step);
    }


    @Test public void curvedFootInsideATallGlyphIsNotAPageTie() throws Exception {
        assertEquals(2, printed(3, 22, 0));
        assertEquals(0, printed(3, 22, 1));
        assertEquals(2, printed(3, 22, -36));
        assertEquals(2, printed(1, 22, 1));
    }

    @Test public void genuineArcsWithAThinMaskFringeStillReachThePageBoundary() throws Exception {
        for (int clearance = 1; clearance <= 5; clearance++) {
            var p = IncomingTieGridScenes.pixels(clearance, 35, 5);
            assertEquals(2, evidence(p[0], p[1], 1));
        }
    }

    @Test public void theSharedRimOfAHollowSecondCannotSupplyTwoTies() throws Exception {
        var lower = IncomingTieGridScenes.note(1, 180, 240, 0, 2, 1);
        var upper = IncomingTieGridScenes.note(1, 195, 233, 0, 2, 2);
        var notes = List.of(lower, upper);
        var rows = new float[]{245, 247, 248, 247, 245};
        for (var owner : notes) {
            Object proof = IncomingTieGridScenes.make("BoundaryShoulder", new byte[W * H],
                    new byte[W * H], W, H, owner, notes, false, null);
            var accept = proof.getClass().getDeclaredMethod("accept", int[].class, float[].class);
            accept.setAccessible(true);
            assertFalse((boolean) accept.invoke(proof, new int[]{170, 173, 177, 183, 188}, rows));
            assertTrue((boolean) accept.invoke(proof, new int[]{157, 160, 167, 170, 175}, rows));
        }
    }

    @Test public void outgoingCurvesMustClearTheRightHandHollowHead() throws Exception {
        var lower = IncomingTieGridScenes.note(1, 180, 240, 0, 2, 1);
        var upper = IncomingTieGridScenes.note(1, 195, 233, 0, 2, 2);
        var notes = List.of(lower, upper);
        var rows = new float[]{228, 226, 225, 226, 228};
        for (var owner : notes) {
            Object proof = IncomingTieGridScenes.make("BoundaryShoulder", new byte[W * H],
                    new byte[W * H], W, H, owner, notes, true, null);
            var accept = proof.getClass().getDeclaredMethod("accept", int[].class, float[].class);
            accept.setAccessible(true);
            assertFalse((boolean) accept.invoke(proof, new int[]{186, 189, 192, 198, 205}, rows));
            assertTrue((boolean) accept.invoke(proof, new int[]{199, 203, 208, 212, 217}, rows));
        }
    }

    private static Object arc(Object note, int index, int bit, int x, float y) throws Exception {
        Object ink = IncomingTieGridScenes.make("SystemTieInk");
        var accept = ink.getClass().getDeclaredMethod("accept", int[].class, float[].class);
        accept.setAccessible(true);
        int[] columns = new int[16];
        float[] rows = new float[16];
        for (int i = 0; i < 16; i++) {
            columns[i] = x + i;
            rows[i] = y - .04f * i * (15 - i);
        }
        accept.invoke(ink, columns, rows);
        return IncomingTieGridScenes.make("BoundaryArc", index, bit, note, ink);
    }

    @Test public void onlyAProvenSharedShoulderCanBeReassignedToTheCloserPitch() throws Exception {
        var lower = IncomingTieGridScenes.note(1, 180, 240, 0, 2, 1);
        var upper = IncomingTieGridScenes.note(1, 195, 233, 0, 2, 2);
        for (int bit : new int[]{1, 4}) {
            int x = bit == 1 ? 148 : 209;
            Object near = arc(upper, 1, bit, x, 229);
            Object far = arc(lower, 0, bit, x, 229);
            var owns = near.getClass().getDeclaredMethod("ownsSharedInk", near.getClass());
            owns.setAccessible(true);
            assertTrue((boolean) owns.invoke(near, far));
            assertFalse((boolean) owns.invoke(far, near));
            assertFalse((boolean) owns.invoke(near, arc(lower, 0, bit * 2, x, 229)));
            assertFalse((boolean) owns.invoke(near, arc(lower, 0, bit, x + 12, 229)));
            assertFalse((boolean) owns.invoke(near, arc(lower, 0, bit, x, 227)));
            assertFalse((boolean) owns.invoke(arc(upper, 1, bit, x, 236), arc(lower, 0, bit, x, 236)));
        }
    }

    @Test public void detachedClefLoopCannotBecomeAnIncomingTie() throws Exception {
        var owner = IncomingTieGridScenes.note(0, 180, 226, 0, 2, 3);
        byte[] labels = new byte[W * H], gray = new byte[W * H];
        Object proof = IncomingTieGridScenes.make("BoundaryShoulder", labels,
                gray, W, H, owner, List.of(owner), false, null);
        var accept = proof.getClass().getDeclaredMethod("accept", int[].class, float[].class);
        accept.setAccessible(true);
        var rows = new float[]{221, 217, 216, 217, 221};
        var left = new int[]{108, 117, 126, 135, 144};
        var near = new int[]{136, 145, 154, 163, 172};
        for (int i = 0; i < rows.length; i++) {
            labels[(int) rows[i] * W + left[i]] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            labels[(int) rows[i] * W + near[i]] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        }
        assertFalse((boolean) accept.invoke(proof, left, rows));
        assertTrue((boolean) accept.invoke(proof, near, rows));
        for (int i = 0; i < 3; i++) labels[(int) rows[i] * W + left[i]] = OmrMeasurePostProcessor.SYMBOL;
        assertTrue((boolean) accept.invoke(proof, left, rows));
    }

    @Test public void touchingHollowsDoNotProjectAcrossTheSystemBreak() throws Exception {
        for (float duration : new float[]{1f, 2f}) {
            var owner = IncomingTieGridScenes.note(1, 180, 226, 0, duration, 3);
            byte[] labels = new byte[W * H], gray = new byte[W * H];
            Arrays.fill(gray, (byte) 245);
            Object proof = IncomingTieGridScenes.make("BoundaryShoulder", labels,
                    gray, W, H, owner, List.of(owner), true, null);
            var accept = proof.getClass().getDeclaredMethod("accept", int[].class, float[].class);
            accept.setAccessible(true);
            var rows = new float[]{212, 207, 206, 207, 212};
            var columns = new int[]{171, 175, 180, 185, 189};
            for (int y : new int[]{206, 220})
                Arrays.fill(gray, y * W + 176, y * W + 185, (byte) 0);
            assertTrue((boolean) accept.invoke(proof, columns, rows));
            Arrays.fill(gray, 234 * W + 176, 234 * W + 185, (byte) 0);
            assertFalse((boolean) accept.invoke(proof, columns, rows));
            assertTrue((boolean) accept.invoke(proof, new int[]{180, 186, 191, 197, 202}, rows));
        }
    }
}
