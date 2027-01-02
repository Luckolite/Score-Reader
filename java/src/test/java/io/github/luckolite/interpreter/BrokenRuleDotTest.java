// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class BrokenRuleDotTest {
    private static final int W = 200, H = 150;

    private static byte[] page(float slope, int dotY, int tone, boolean omitRule) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 240);
        for (int x = 0; x < W; x++) {
            if (Math.abs(x - 109) < 8) continue;
            for (int k = -2; k <= 2; k++) {
                if (k == 0 && omitRule) continue;
                int y = 70 + k * 16 + Math.round((x - 109) * slope);
                ink[y * W + x] = (byte) 116;
                ink[(y + 1) * W + x] = (byte) 126;
            }
        }
        for (int y = 74; y <= 82; y++) Arrays.fill(ink, y * W + 81, y * W + 97, (byte) 18);
        for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++)
            if (x * x + y * y <= 5) ink[(dotY + y) * W + 109 + x] = (byte) tone;
        return ink;
    }

    private static int count(byte[] ink, byte[] raw) throws Exception {
        return count(ink, raw, new byte[W * H], false);
    }

    private static int count(byte[] ink, byte[] raw, byte[] labels, boolean sixteenth) throws Exception {
        var owner = OmrScoreInterpreter.class;
        var component = Class.forName(owner.getName() + "$Component").getDeclaredConstructors()[0];
        component.setAccessible(true);
        Object head = component.newInstance(144, 81, 96, 74, 82, 89f, 78f);
        var source = Class.forName(owner.getName() + "$DotAccidentalSource").getDeclaredConstructors()[0];
        source.setAccessible(true);
        Object original = source.newInstance(labels, raw, List.of());
        var method = Arrays.stream(ScoreMethodLookup.in(
                AugmentationDotCount.class,
                DetachedDotEvidence.class,
                LedgerHeadRecovery.class).getDeclaredMethods())
                .filter(m -> m.getName().equals("countAugmentationDots") && m.getParameterCount() == 15)
                .findFirst().orElseThrow();
        method.setAccessible(true);
        return (int) method.invoke(null, List.of(), head, 16f, ink, W, H, false, List.of(),
                List.of(head), Float.NaN, null, null, sixteenth ? null : original, sixteenth ? original : null, null);
    }

    @Test public void faintIslandMustContinueAcrossBothRasters() throws Exception {
        for (float lean : new float[] {-.08f, .12f}) {
            var a = page(lean, 70, 104, false);
            assertEquals(0, count(a, a.clone()));
            assertEquals(1, count(a, page(lean, 70, 104, true)));
            assertEquals(1, count(a, page(-lean, 70, 104, false)));
        }
    }

    @Test public void preservesIndependentDarkAndDisplacedDots() throws Exception {
        var dark = page(.08f, 70, 25, false);
        assertEquals(1, count(dark, dark.clone()));
        var near = page(.08f, 74, 104, false);
        assertEquals(1, count(near, near.clone()));
    }

    private static boolean joined(byte[] gray, byte[] raw, int y, boolean dot) throws Exception {
        var component = IncomingTieGridScenes.make("Component", 18, 107, 111, y - 2, y + 2, 109f, (float) y);
        var method = LedgerHeadRecovery.class.getDeclaredMethod("joinedRuleFleck", byte[].class,
                byte[].class, int.class, int.class, component.getClass(), float.class, boolean.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, gray, raw, W, H, component, 16f, dot);
    }

    @Test public void anEmbeddedCoreNeedsBothPrintedShoulders() throws Exception {
        byte[] ink = page(0, 70, 20, false);
        for (int y = 74; y <= 82; y++) Arrays.fill(ink, y * W + 81, y * W + 97, (byte) 240);
        ink[73 * W + 109] = 30;
        for (int y = 70; y <= 71; y++) Arrays.fill(ink, y * W + 101, y * W + 118, (byte) 95);
        assertEquals(true, joined(ink, ink.clone(), 70, true));
        assertEquals(true, joined(ink, ink.clone(), 73, false));
        assertEquals(false, joined(ink, ink, 70, true));
        assertEquals(false, joined(ink, page(0, 70, 20, false), 70, true));
        assertEquals(false, joined(ink, ink.clone(), 76, true));
        for (int y = 63; y <= 77; y++) Arrays.fill(ink, y * W + 102, y * W + 116, (byte) 15);
        assertEquals(false, joined(ink, ink.clone(), 70, false));
    }

    @Test public void marginalRuleIslandRequiresASecondUnstemmedFleck() throws Exception {
        var mark = IncomingTieGridScenes.make("Component", 118, 103, 114, 65, 76, 109f, 70f);
        var peer = IncomingTieGridScenes.make("Component", 74, 105, 113, 82, 90, 109f, 86f);
        var staff = new OmrScoreInterpreter.Staff(38, 102, 16);
        var method = LedgerHeadRecovery.class.getDeclaredMethod("unsupportedCompactLowerHead",
                byte[].class, byte[].class, int.class, int.class, mark.getClass(), staff.getClass(), List.class);
        method.setAccessible(true);
        byte[] ink = page(0, 70, 20, false);
        for (int y = 74; y <= 82; y++) Arrays.fill(ink, y * W + 81, y * W + 97, (byte) 240);
        for (int y : new int[]{70, 86}) Arrays.fill(ink, y * W + 101, y * W + 118, (byte) 95);
        assertEquals(false, method.invoke(null, ink, ink.clone(), W, H, mark, staff, List.of(mark)));
        assertEquals(true, method.invoke(null, ink, ink.clone(), W, H, mark, staff, List.of(mark, peer)));
        for (int y = 78; y <= 94; y++) Arrays.fill(ink, y * W + 103, y * W + 116, (byte) 15);
        assertEquals(false, method.invoke(null, ink, ink.clone(), W, H, mark, staff, List.of(mark, peer)));
    }

    @Test public void interiorBarlineCrossingsNeedAllFiveRulesAndACompleteShaft() throws Exception {
        var component = OmrScoreInterpreter.Component.class;
        var box = component.getDeclaredConstructors()[0];
        box.setAccessible(true);
        var method = DetachedDotEvidence.class.getDeclaredMethod("dotOnPrintedRuleEnd",
                byte[].class, int.class, int.class, component, float.class, List.class);
        method.setAccessible(true);
        for (int y : new int[]{55, 65, 75}) {
            var dot = box.newInstance(17, 97, 102, y-3, y+2, 100f, (float)y);
            for (int mode = 0; mode <= 3; mode++) {
                byte[] gray = new byte[W*H];
                Arrays.fill(gray, (byte)245);
                for (int line = 45; line <= 85; line += 10)
                    if (mode != 1 || line != 65) Arrays.fill(gray, W*line+90, W*line+111, (byte)36);
                for (int row = 45; row <= 85; row++)
                    if (mode != 2 || Math.abs(row-y) < 3) gray[W*row+100] = 28;
                var owners = mode == 3 ? List.of(dot) : List.of();
                assertEquals(mode == 0, method.invoke(null, gray,W,H,dot,10f,owners));
            }
        }
    }

    @Test public void followingRestFootIsNotAnAugmentationOnEitherBeamValue() throws Exception {
        var ink = page(0, 70, 18, true);
        var labels = new byte[W * H];
        for (int dy = 5; dy <= 25; dy++) {
            int at = (72 - dy) * W + 109 + Math.round(.4f * (dy - 3));
            ink[at] = 98;
            if (dy >= 20) {
                Arrays.fill(ink, at - 12, at + 2, (byte)20);
                Arrays.fill(labels, at - 12, at + 2, OmrMeasurePostProcessor.SYMBOL);
            }
        }
        var raw = ink.clone();
        for (int i = 0; i < raw.length; i++)
            if ((raw[i] & 255) > 140) raw[i] = (byte)140;
            else if (raw[i] == 98) raw[i] = 38;
        for (boolean shorter : new boolean[]{false, true}) {
            assertEquals(0, count(ink, raw, labels, shorter));
            assertEquals(1, count(ink, raw, new byte[W * H], shorter));
            var detached = raw.clone();
            Arrays.fill(detached, 63 * W, 64 * W, (byte)140);
            assertEquals(1, count(ink, detached, labels, shorter));
        }
    }
}
