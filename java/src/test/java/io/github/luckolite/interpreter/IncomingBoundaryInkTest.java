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
        var proof = FloatingTremoloPairs.class.getDeclaredMethod("markBoundaryTieEvidence",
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

    private static final int WIDTH = 900, HEIGHT = 480, X = 240, GAP = 24;
    private static byte[] largeMeter() {
        byte[] paper = new byte[WIDTH * HEIGHT];
        Arrays.fill(paper, (byte) 250);
        for (int top : new int[]{80, 320}) {
            for (int i = 0; i <= 4; i++) Arrays.fill(paper,
                    (top + GAP * i) * WIDTH, (top + GAP * i + 1) * WIDTH, (byte) 30);
            for (int row = -30; row < 138; row++) {
                for (int col = -28; col <= 28; col++) {
                    int distance = col * col + 3 * (row - 27) * (row - 27);
                    boolean cap = row >= -25 && row <= -17 && Math.abs(col) < 24;
                    boolean slant = row > -18 && row < 10 && Math.abs(col + row * .8 - 8) < 4;
                    boolean bowl = row > 26 || col >= -6;
                    bowl &= distance <= 722 && distance >= 192 || row >= 8 && row <= 15 && col >= -6 && col <= 21;
                    boolean four = row >= 49 && row <= 101 && Math.abs(col + (row - 60) * .57) <= 4
                            || row >= 75 && row <= 131 && col >= 11 && col <= 16
                            || row >= 96 && row <= 103;
                    if (cap || slant || bowl || four) paper[(top + row) * WIDTH + X + col] = 26;
                }
            }
        }
        return paper;
    }

    @Test public void pairedDigitsRequireBothStavesBothPlanesAndOnlySmallFragments() throws Exception {
        var top = new OmrScoreInterpreter.Staff(80, 176, GAP);
        var bottom = new OmrScoreInterpreter.Staff(320, 416, GAP);
        top.count = bottom.count = 2;
        bottom.index = 1;
        byte[] paper = largeMeter();
        var pieces = new java.util.ArrayList<>();
        for (int y : new int[]{80, 320}) {
            pieces.add(IncomingTieGridScenes.make("Component", 88, X-5, X+5, y+4, y+14, (float) X, y+10f));
            pieces.add(IncomingTieGridScenes.make("Component", 88, X+17, X+27, y+94, y+104, X+22f, y+99f));
        }
        var attack = IncomingTieGridScenes.make("Component", 550, 300, 329, 92, 116, 314f, 104f);
        pieces.add(attack);
        var fn = KeySignatureChanges.class.getDeclaredMethod("reserveTallMeterTips", List.class,
                List.class, float.class, byte[].class, byte[].class, int.class, int.class,
                top.getClass(), bottom.getClass());
        fn.setAccessible(true);
        var out = new java.util.ArrayList<>();
        fn.invoke(null, pieces, out, 214f, paper, paper.clone(), WIDTH, HEIGHT, top, bottom);
        assertEquals(pieces.subList(0, 4), out);
        out.clear();
        byte[] missing = paper.clone();
        Arrays.fill(missing, 286 * WIDTH, 320 * WIDTH, (byte) 250);
        fn.invoke(null, pieces, out, 214f, paper, missing, WIDTH, HEIGHT, top, bottom);
        assertTrue(out.isEmpty());
        pieces.add(IncomingTieGridScenes.make("Component", 510, 205, 232, 167, 190, 219f, 179f));
        fn.invoke(null, pieces, out, 214f, paper, paper.clone(), WIDTH, HEIGHT, top, bottom);
        assertTrue(out.isEmpty());
    }

    @Test public void aBowOutsideTheNumeralCanStillEnterTheFirstNote() throws Exception {
        byte[] paper = largeMeter();
        var event = new ScoreNoteEvent(0, .3f, 4, 0, 2, 128f / HEIGHT, false, 0, 0, 2, 1, 1, 0, 0, 30);
        Object note = IncomingTieGridScenes.make("DetectedNote", event,
                IncomingTieGridScenes.make("Component", 480, 308, 333, 118, 138, 320f, 128f), (float) GAP);
        Object proof = IncomingTieGridScenes.make("BoundaryShoulder", new byte[paper.length],
                paper, WIDTH, HEIGHT, note, List.of(note), false, null);
        var accept = proof.getClass().getDeclaredMethod("accept", int[].class, float[].class);
        accept.setAccessible(true);
        int[] cols = {219, 229, 240, 251, 261};
        float[] arc = {111, 117, 119, 117, 111};
        assertFalse((boolean) accept.invoke(proof, cols, arc));
        assertTrue((boolean) accept.invoke(proof, cols, new float[]{137, 143, 145, 143, 137}));
        Arrays.fill(paper, 52 * WIDTH, 65 * WIDTH, (byte) 250);
        assertTrue((boolean) accept.invoke(proof, cols, arc));
    }
}
