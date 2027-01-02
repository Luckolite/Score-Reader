// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class LocalStaffOwnershipTest {
    private static final int WIDTH = 640, HEIGHT = 420;

    @Test public void preservesAProvedLocalOwnerDespiteAnUnresolvedSystem() throws Exception {
        var real = new OmrScoreInterpreter.Staff(100, 140, 10);
        var alias = new OmrScoreInterpreter.Staff(110, 150, 10);
        var unresolved = new OmrScoreInterpreter.Staff(300, 332, 8);
        real.count = 2;
        alias.count = 2;
        alias.index = 1;
        var staffs = new ArrayList<>(List.of(real, alias, unresolved));
        var raw = page(100, 300);
        PhysicalStaffOwnership.recoverLocalSingletonOwnership(staffs, systems(), raw, raw.clone(), WIDTH, HEIGHT);
        assertEquals(List.of(real, unresolved), staffs);
        assertEquals(1, real.count);
        assertEquals(0, real.index);
        assertEquals(8f, unresolved.gap, 0f);
        assertSame(real, owner(staffs, 240, 143, unresolved));
        assertSame(unresolved, owner(staffs, 20, 143, unresolved));
    }

    @Test public void leavesAnIndependentlyPrintedStaffAlone() {
        var real = new OmrScoreInterpreter.Staff(100, 140, 10);
        var second = new OmrScoreInterpreter.Staff(190, 230, 10);
        var unresolved = new OmrScoreInterpreter.Staff(300, 332, 8);
        real.count = 2;
        second.count = 2;
        second.index = 1;
        var staffs = new ArrayList<>(List.of(real, second, unresolved));
        var raw = page(100, 190, 300);
        PhysicalStaffOwnership.recoverLocalSingletonOwnership(staffs, systems(), raw, raw.clone(), WIDTH, HEIGHT);
        assertEquals(List.of(real, second, unresolved), staffs);
        assertEquals(2, real.count);
        assertEquals(1, second.index);
    }

    @Test public void splitsSeparateSystemsWhenTheCurvedStaffHasTwoPrintedWindows() {
        var raw = separateSystems();
        assertSingletonPair(raw, raw.clone(), true);
    }

    @Test public void keepsTheGroupIfTheSecondWindowIsMissingOnEitherPlane() {
        var raw = separateSystems();
        var prepared = raw.clone();
        for (int y = 220; y <= 260; y += 10)
            Arrays.fill(prepared, y * WIDTH + 400, y * WIDTH + 512, (byte) 240);
        assertSingletonPair(raw, prepared, false);
    }

    private static void assertSingletonPair(byte[] raw, byte[] prepared, boolean split) {
        var upper = new OmrScoreInterpreter.Staff(100, 140, 10);
        var lower = new OmrScoreInterpreter.Staff(205, 245, 10);
        upper.count = lower.count = 2;
        lower.index = 1;
        var decoded = new ArrayList<>(List.of(upper, lower));
        var systems = List.of(List.of(frame(100)), List.of(frame(205)));
        PhysicalStaffOwnership.recoverLocalSingletonOwnership(decoded, systems, raw, prepared, WIDTH, HEIGHT);
        assertEquals(List.of(upper, lower), decoded);
        assertEquals(split ? 1 : 2, upper.count);
        assertEquals(split ? 1 : 2, lower.count);
        assertEquals(split ? 0 : 1, lower.index);
    }

    private static byte[] separateSystems() {
        var raw = page(100);
        for (int y = 220; y <= 260; y += 10) {
            Arrays.fill(raw, y * WIDTH + 180, y * WIDTH + 292, (byte) 45);
            Arrays.fill(raw, y * WIDTH + 400, y * WIDTH + 512, (byte) 45);
        }
        return raw;
    }

    private static List<List<SelectedMeasureOrigins.PhysicalMember>> systems() {
        return List.of(List.of(frame(100)), List.of(frame(300)));
    }

    private static SelectedMeasureOrigins.PhysicalMember frame(int top) {
        int[] rows = {top, top + 10, top + 20, top + 30, top + 40};
        var frame = new SelectedMeasureOrigins.PhysicalMember(new Object(), rows, 10, 68, 560, 0, null);
        frame.resolvedRegions.put(new MeasureRegion(.11f, .87f, (top - 10f) / HEIGHT, (top + 49f) / HEIGHT), true);
        return frame;
    }

    private static byte[] page(int... tops) {
        var pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 240);
        for (int top : tops)
            for (int row = top; row <= top + 40; row += 10)
                Arrays.fill(pixels, row * WIDTH + 68, row * WIDTH + 561, (byte) 45);
        return pixels;
    }

    private static OmrScoreInterpreter.Staff owner(List<OmrScoreInterpreter.Staff> staffs, int x, int y,
            OmrScoreInterpreter.Staff fallback) throws Exception {
        var component = Arrays.stream(OmrScoreInterpreter.class.getDeclaredClasses())
                .filter(c -> c.getSimpleName().equals("Component")).findFirst().orElseThrow();
        var ctor = component.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        ctor.setAccessible(true);
        var head = ctor.newInstance(80, x - 5, x + 5, y - 4, y + 4, (float) x, (float) y);
        var method = PhysicalStaffOwnership.class.getDeclaredMethod("localRegionStaff", List.class, component,
                OmrScoreInterpreter.Staff.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        return (OmrScoreInterpreter.Staff)method.invoke(null, staffs, head, fallback, null, null, null, WIDTH, HEIGHT);
    }
}
