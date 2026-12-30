// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class SourceDisplacedSecondsTest {
    private static final int W = 250, H = 240;

    @Test public void sourceOvalsOnOneShaftRecoverTheAdjacentPitchPair() throws Exception {
        byte[] labels = labels(), raw = raster(true, true);
        List<?> heads = split(labels, raw, raw.clone());
        assertEquals(2, heads.size());
        Method center = heads.get(0).getClass().getDeclaredMethod("centerY");
        center.setAccessible(true);
        assertEquals(170, ((Float)center.invoke(heads.get(0))).floatValue(), 1.5);
        assertEquals(160, ((Float)center.invoke(heads.get(1))).floatValue(), 1.5);
    }

    @Test public void bothRawBodiesAndCommonShaftAreRequired() throws Exception {
        byte[] labels = labels(), raw = raster(true, true);
        assertTrue(split(labels, raw, raster(true, false)).isEmpty());
        byte[] noShaft = raster(false, true);
        assertTrue(split(labels, noShaft, noShaft.clone()).isEmpty());
    }

    private static List<?> split(byte[] labels, byte[] raw, byte[] prepared) throws Exception {
        return split(labels, raw, prepared, 18f, 19f);
    }

    @Test public void localStaffScaleRequiresBothFullLobesAndTheSharedShaft() throws Exception {
        byte[] labels = labels(), ink = raster(true, true);
        // Staff rules can flatten both edges of a pitch-clipped lobe.
        for (int y : new int[] {153, 154, 155, 165, 166, 167, 168, 169})
            for (int x = 113; x <= 138; x++) ink[y * W + x] = 0;
        for (int x = 91; x <= 109; x++) ink[161 * W + x] = ink[179 * W + x] = 0;
        assertEquals(2, split(labels, ink, ink.clone(), 19.25f, 19.5f).size());
        assertTrue(split(labels, ink, ink.clone(), 19.25f, 19.25f).isEmpty());
        assertTrue(split(labels, ink, ink.clone(), 18f, 19.5f).isEmpty());
        assertTrue(split(labels, ink, raster(true, false), 19.25f, 19.5f).isEmpty());
        assertTrue(split(labels, raster(true, false), ink, 19.25f, 19.5f).isEmpty());
        assertTrue(split(labels, ink, raster(false, true), 19.25f, 19.5f).isEmpty());
    }

    private static List<?> split(byte[] labels, byte[] raw, byte[] prepared,
            float gap, float pitchGap) throws Exception {
        Class<?> component = Arrays.stream(OmrScoreInterpreter.class.getDeclaredClasses())
                .filter(c -> c.getSimpleName().equals("Component")).findFirst().orElseThrow();
        Constructor<?> constructor = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        Object merged = constructor.newInstance(1508, 87, 138, 151, 187, 111f, 164f);
        Method recovery = OmrScoreInterpreter.class.getDeclaredMethod("sourceDisplacedSeconds", byte[].class,
                byte[].class, byte[].class, int.class, int.class, component, float.class, float.class, float.class);
        recovery.setAccessible(true);
        Object pair = recovery.invoke(null, labels, raw, prepared, W, H, merged, gap, 160f, pitchGap);
        if (pair == null) return List.of();
        Method heads = pair.getClass().getDeclaredMethod("heads");
        heads.setAccessible(true);
        return (List<?>)heads.invoke(pair);
    }

    @Test public void displacedFirstLedgerRequiresALocalRuleTwoBodiesAndSharedStem() throws Exception {
        assertEquals(2, ledgerPair(true, true, true, true, false));
        assertEquals(2, ledgerPair(false, true, true, true, false));
        assertEquals(0, ledgerPair(true, false, true, true, false));
        assertEquals(0, ledgerPair(true, true, false, true, false));
        assertEquals(0, ledgerPair(true, true, true, false, false));
        assertEquals(0, ledgerPair(true, true, true, true, true));
    }

    private static int ledgerPair(boolean up, boolean rule, boolean body, boolean stem,
            boolean longRule) throws Exception {
        var labels = new byte[W * H];
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte)255);
        int area = 0;
        for (int y = 99; y <= 128; y++)
            for (int x = 80; x <= 121; x++) {
                int dx = x < 101 ? x - 90 : x - 111;
                int dy = x < 101 ? y - 119 : y - 108;
                if (dx * dx * 81 + dy * dy * 100 > 8100) continue;
                labels[y * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
                gray[y * W + x] = 0;
                area++;
            }
        var raw = gray.clone();
        if (!body)
            for (int y = 99; y <= 128; y++)
                Arrays.fill(raw, y * W + 101, y * W + 122, (byte)255);
        for (int x = longRule ? 50 : 73; x < 102; x++) {
            gray[119 * W + x] = 0;
            if (rule) raw[119 * W + x] = 0;
        }
        for (int i = 1; i <= 32; i++) {
            int at = (up ? 99 - i : 128 + i) * W + 100;
            labels[at] = OmrMeasurePostProcessor.STEM_OR_REST;
            gray[at] = 0;
            if (stem) raw[at] = 0;
        }
        Class<?> component = Arrays.stream(OmrScoreInterpreter.class.getDeclaredClasses())
                .filter(c -> c.getSimpleName().equals("Component")).findFirst().orElseThrow();
        Constructor<?> constructor = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        Object merged = constructor.newInstance(area, 80, 121, 99, 128, 100.5f, 113.5f);
        Method recovery = OmrScoreInterpreter.class.getDeclaredMethod("firstLedgerSeconds", byte[].class,
                byte[].class, byte[].class, int.class, int.class, component, float.class, float.class);
        recovery.setAccessible(true);
        Object pair = recovery.invoke(null, labels, gray, raw, W, H, merged, 100f, 16f);
        if (pair == null) return 0;
        Method heads = pair.getClass().getDeclaredMethod("heads");
        heads.setAccessible(true);
        return ((List<?>)heads.invoke(pair)).size();
    }

    private static byte[] labels() {
        byte[] labels = new byte[W * H];
        for (int y = 151; y <= 187; y++)
            for (int x = 87; x <= 112; x++) labels[y * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
        for (int y = 151; y <= 171; y++)
            for (int x = 113; x <= 138; x++) labels[y * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
        return labels;
    }

    private static byte[] raster(boolean shaft, boolean right) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte)255);
        oval(gray, 100, 170);
        if (right) oval(gray, 125, 160);
        if (shaft) for (int y = 118; y <= 170; y++) gray[y * W + 112] = 0;
        return gray;
    }

    private static void oval(byte[] gray, int x, int y) {
        for (int dy = -11; dy <= 11; dy++)
            for (int dx = -13; dx <= 13; dx++)
                if (dx * dx / 169.0 + dy * dy / 121.0 <= 1)
                    gray[(y + dy) * W + x + dx] = 0;
    }
}
