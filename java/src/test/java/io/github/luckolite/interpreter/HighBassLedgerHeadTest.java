// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class HighBassLedgerHeadTest {
    private static final int WIDTH = 214, HEIGHT = 205, X = 90, TOP = 130, GAP = 17;

    @Test
    public void aShortStemEnteringTheLowerStaffNeedsThreeLinesAndAnIndependentFrame() throws Exception {
        int y = TOP - 3 * GAP;
        byte[] page = ovalAndLedgers(y, false);
        for (int row = y; row <= TOP + GAP; row++)
            Arrays.fill(page, row * WIDTH + X - 9, row * WIDTH + X - 6, (byte) 0);
        for (int row = TOP; row <= TOP + 4 * GAP; row += GAP)
            Arrays.fill(page, row * WIDTH + 3, row * WIDTH + WIDTH - 3, (byte) 0);
        assertEquals(14, betweenRows(page, page.clone(), y));
        assertEquals(0, betweenRows(page, page, y));
        var beamed = page.clone();
        for (int j = TOP + GAP - 7; j <= TOP + GAP; j++)
            Arrays.fill(beamed, j * WIDTH + X - 9, j * WIDTH + X + 32, (byte) 0);
        assertEquals(0, betweenRows(beamed, page, y));
        assertEquals(0, betweenRows(page, beamed, y));
        for (int row : new int[]{TOP - 2 * GAP, TOP - GAP, TOP + 3 * GAP}) {
            var missing = page.clone();
            for (int j = row - 2; j <= row + 2; j++) {
                Arrays.fill(missing, j * WIDTH, (j + 1) * WIDTH, (byte) 255);
                if (row < TOP) Arrays.fill(missing, j * WIDTH + X - 9, j * WIDTH + X - 6, (byte) 0);
            }
            assertEquals(0, betweenRows(page, missing, y));
            assertEquals(0, betweenRows(missing, page, y));
        }
    }

    private static int betweenRows(byte[] gray, byte[] raw, int y) throws Exception {
        int offset = 6 * GAP, height = HEIGHT + offset + 2 * GAP;
        var plane = new byte[WIDTH * height];
        Arrays.fill(plane, (byte) 255);
        var original = gray == raw ? plane : plane.clone();
        System.arraycopy(gray, 0, plane, WIDTH * offset, gray.length);
        System.arraycopy(raw, 0, original, WIDTH * offset, raw.length);
        y += offset;
        var upper = new OmrScoreInterpreter.Staff(y - 7.25f * GAP, y - 3.25f * GAP, GAP);
        var lower = new OmrScoreInterpreter.Staff(TOP + offset, TOP + offset + 4 * GAP, GAP);
        upper.count = lower.count = 2;
        lower.index = 1;
        var h = head(y);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("highBassLedger", byte[].class, byte[].class,
                byte[].class, int.class, int.class, h.getClass(), upper.getClass(),
                java.util.List.class, java.util.List.class);
        method.setAccessible(true);
        var result = method.invoke(null, new byte[plane.length], plane, original, WIDTH, height, h,
                upper, java.util.List.of(upper, lower), java.util.List.of(h));
        if (result == null) return 0;
        var step = result.getClass().getDeclaredMethod("step");
        step.setAccessible(true);
        return (int) step.invoke(result);
    }

    @Test
    public void fourthLedgerThroughTheOvalReadsAsTheLine() throws Exception {
        byte[] ink = page(62, true, true);
        assertEquals(16, pitch(ink, ink.clone(), 62));
    }

    @Test
    public void intactTrioAndNoFourthLedgerReadAsTheSpace() throws Exception {
        byte[] ink = page(68, false, true);
        assertEquals(15, pitch(ink, ink.clone(), 68));
    }

    @Test
    public void missingOriginalThirdLedgerCannotBeFilledFromThePreparedPlane() throws Exception {
        byte[] prepared = page(68, false, true);
        byte[] original = prepared.clone();
        for (int y = 78; y <= 80; y++)
            Arrays.fill(original, y * WIDTH + X - 18, y * WIDTH + X + 19, (byte) 255);
        assertEquals(0, pitch(prepared, original, 68));
    }

    @Test
    public void onePlaneFourthLedgerDoesNotAuthorizeTheSpace() throws Exception {
        assertEquals(0, pitch(page(68, false, true), page(68, true, true), 68));
    }

    @Test
    public void printedShaftMustReachTheBassStaff() throws Exception {
        assertEquals(0, pitch(page(68, false, true), page(68, false, false), 68));
    }

    @Test
    public void thirdLedgerThroughTheOvalReadsAsTheBassLine() throws Exception {
        byte[] ink = page(79, false, true);
        assertEquals(14, pitch(ink, ink.clone(), 79));
        assertEquals(0, pitch(page(84, false, true), page(84, false, true), 84));
    }

    @Test
    public void thirdBassLedgerRequiresItsOwnShaftAndPrintedWing() throws Exception {
        byte[] prepared = page(79, false, true);
        byte[] original = prepared.clone();
        for (int y = 78; y <= 80; y++) {
            Arrays.fill(original, y * WIDTH + X - 17, y * WIDTH + X - 10, (byte) 255);
            Arrays.fill(original, y * WIDTH + X + 11, y * WIDTH + X + 18, (byte) 255);
        }
        assertEquals(0, pitch(prepared, original, 79));
        assertEquals(0, pitch(prepared, page(79, false, false), 79));
    }

    private static byte[] page(int centerY, boolean fourth, boolean fullShaft) {
        byte[] ink = ovalAndLedgers(centerY, fourth);
        for (int y = centerY; y <= (fullShaft ? 181 : 116); y++)
            Arrays.fill(ink, y * WIDTH + X - 10, y * WIDTH + X - 7, (byte) 0);
        return ink;
    }

    private static byte[] ovalAndLedgers(int centerY, boolean fourth) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        oval(ink, centerY);
        for (int lane = 1; lane <= (fourth ? 4 : 3); lane++) ledger(ink, lane);
        return ink;
    }

    private static void ledger(byte[] ink, int lane) {
        int row = TOP - lane * GAP;
        for (int y = row - 1; y <= row + 1; y++)
            Arrays.fill(ink, y * WIDTH + X - 16, y * WIDTH + X + 17, (byte) 0);
    }

    private static void oval(byte[] ink, int centerY) {
        for (int y = centerY - 8; y <= centerY + 8; y++)
            for (int x = X - 10; x <= X + 10; x++)
                if ((y - centerY) * (y - centerY) * 100 + (x - X) * (x - X) * 64 <= 6400)
                    ink[y * WIDTH + x] = 0;
    }

    @Test
    public void upperSpaceRequiresBothLedgersAndABareSharedStem() throws Exception {
        int top = TOP - 45;
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        ledger(ink, 1);
        ledger(ink, 2);
        for (int center : new int[] {top, top + 18, TOP}) oval(ink, center);
        for (int y = top; y <= TOP + 3 * GAP; y++)
            Arrays.fill(ink, y * WIDTH + X - 10, y * WIDTH + X - 7, (byte) 0);
        var peers = java.util.List.of(head(top), head(top + 18), head(TOP));
        assertEquals(13, ledgerPitch(ink, ink.clone(), peers));
        assertEquals(0, ledgerPitch(ink, ink.clone(), peers.subList(0, 2)));
        var ctor = peers.get(0).getClass().getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        ctor.setAccessible(true);
        Object partial = ctor.newInstance(49, X - 5, X + 3, top - 4, top + 4, X - 2f, (float) top);
        var faded = java.util.List.of(partial, peers.get(1), peers.get(2));
        byte[] arc = ink.clone();
        for (int y = top - 4; y <= top + 5; y++)
            Arrays.fill(arc, y * WIDTH + X - 5, y * WIDTH + X + 6, (byte) 255);
        assertEquals(13, ledgerPitch(arc, arc.clone(), faded));
        byte[] missing = arc.clone();
        for (int y = top - 9; y <= top + 4; y++)
            Arrays.fill(missing, y * WIDTH + X - 5, y * WIDTH + X + 12, (byte) 255);
        assertEquals(0, ledgerPitch(arc, missing, faded));
        assertEquals(0, ledgerPitch(missing, arc, faded));
        for (int y : new int[] {TOP - GAP, TOP + GAP, TOP + 3 * GAP}) {
            byte[] cut = ink.clone();
            for (int row = y - 4; row <= y + 4; row++)
                Arrays.fill(cut, row * WIDTH + X - 18, row * WIDTH + X + 19, (byte) (y > TOP + GAP ? 0 : 255));
            assertEquals(0, ledgerPitch(ink, cut, peers));
            assertEquals(0, ledgerPitch(cut, ink, peers));
        }
    }

    @Test
    public void secondLedgerHeadSharesTheLowerChordShaft() throws Exception {
        int top = TOP - 2 * GAP;
        for (int middle : new int[] {TOP - GAP, TOP - 8, TOP}) {
            int bottom = middle == TOP - 8 ? TOP + 8 : TOP + GAP;
            byte[] ink = new byte[WIDTH * HEIGHT];
            Arrays.fill(ink, (byte) 255);
            ledger(ink, 1);
            ledger(ink, 2);
            for (int center : new int[] {top, middle, bottom}) oval(ink, center);
            for (int y = top; y <= bottom + 42; y++)
                Arrays.fill(ink, y * WIDTH + X - 10, y * WIDTH + X - 7, (byte) 0);
            var peers = java.util.List.of(head(top), head(middle), head(bottom));
            assertEquals(12, ledgerPitch(ink, ink.clone(), peers));
            assertEquals(0, ledgerPitch(ink, ink.clone(), peers.subList(0, 2)));
            for (int y : new int[] {top + 13, bottom + 18}) {
                byte[] cut = ink.clone();
                for (int row = y - 5; row <= y + 5; row++)
                    Arrays.fill(cut, row * WIDTH + X - 13, row * WIDTH + X - 6, (byte) 255);
                assertEquals(0, ledgerPitch(ink, cut, peers));
                assertEquals(0, ledgerPitch(cut, ink, peers));
            }
        }
    }

    @Test
    public void shortUpstemOwnsTheThirdLedgerLineOrSpace() throws Exception {
        for (int center : new int[] {79, 71}) {
            byte[] ink = upstemPage(center);
            assertEquals(center == 79 ? 14 : 15, upstemPitch(ink, ink.clone(), center));
            for (int y : new int[] {center - 23, TOP - GAP, TOP - 2 * GAP, TOP - 3 * GAP}) {
                byte[] cut = ink.clone();
                for (int row = y - 4; row <= y + 4; row++)
                    Arrays.fill(cut, row * WIDTH + X - 18, row * WIDTH + X + 19, (byte) 255);
                assertEquals(0, upstemPitch(ink, cut, center));
                assertEquals(0, upstemPitch(cut, ink, center));
            }
        }
    }

    @Test
    public void aBeamAtTheUpstemTipCannotProveAQuarter() throws Exception {
        byte[] bare = upstemPage(79);
        byte[] beamed = bare.clone();
        for (int row = 39; row <= 46; row++)
            Arrays.fill(beamed, row * WIDTH + X + 9, row * WIDTH + X + 60, (byte) 0);
        assertEquals(0, upstemPitch(bare, beamed, 79));
        assertEquals(0, upstemPitch(beamed, bare, 79));
    }

    private static byte[] upstemPage(int center) {
        byte[] ink = ovalAndLedgers(center, false);
        for (int y = center - 40; y <= center; y++)
            Arrays.fill(ink, y * WIDTH + X + 8, y * WIDTH + X + 11, (byte) 128);
        return ink;
    }

    private static int upstemPitch(byte[] gray, byte[] original, int center) throws Exception {
        return ledgerPitch(gray, original, java.util.List.of(head(center)));
    }

    private static int ledgerPitch(byte[] gray, byte[] original, java.util.List<Object> heads) throws Exception {
        var staff = new OmrScoreInterpreter.Staff(TOP, TOP + 4 * GAP, GAP);
        staff.index = 1;
        staff.count = 2;
        Object head = heads.get(0);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("paleUpstemHighBass",
                byte[].class, byte[].class, byte[].class, int.class, int.class,
                head.getClass(), OmrScoreInterpreter.Staff.class, java.util.List.class);
        method.setAccessible(true);
        Object result = method.invoke(null, new byte[gray.length], gray, original, WIDTH, HEIGHT,
                head, staff, heads);
        if (result == null) return 0;
        var step = result.getClass().getDeclaredMethod("step");
        step.setAccessible(true);
        return (int) step.invoke(result);
    }

    private static Object head(int centerY) throws Exception {
        Class<?> component = Arrays.stream(OmrScoreInterpreter.class.getDeclaredClasses())
                .filter(type -> type.getSimpleName().equals("Component")).findFirst().orElseThrow();
        var bounds = component.getDeclaredConstructor(
                int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        bounds.setAccessible(true);
        return bounds.newInstance(275, X - 10, X + 10, centerY - 8, centerY + 8,
                (float) X, (float) centerY);
    }

    private static int pitch(byte[] gray, byte[] original, int centerY) throws Exception {
        Object head = head(centerY);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("highBassLedgerStep", byte[].class,
                byte[].class, int.class, int.class, head.getClass(), float.class, float.class);
        method.setAccessible(true);
        return (int) method.invoke(null, gray, original, WIDTH, HEIGHT, head, (float) TOP, (float) GAP);
    }
}
