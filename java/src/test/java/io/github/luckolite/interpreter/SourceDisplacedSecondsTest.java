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
        Class<?> component = Arrays.stream(OmrScoreInterpreter.class.getDeclaredClasses())
                .filter(c -> c.getSimpleName().equals("Component")).findFirst().orElseThrow();
        Constructor<?> constructor = component.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        constructor.setAccessible(true);
        Object merged = constructor.newInstance(1508, 87, 138, 151, 187, 111f, 164f);
        Method recovery = OmrScoreInterpreter.class.getDeclaredMethod("sourceDisplacedSeconds", byte[].class,
                byte[].class, byte[].class, int.class, int.class, component, float.class, float.class, float.class);
        recovery.setAccessible(true);
        Object pair = recovery.invoke(null, labels, raw, prepared, W, H, merged, 18f, 160f, 19f);
        if (pair == null) return List.of();
        Method heads = pair.getClass().getDeclaredMethod("heads");
        heads.setAccessible(true);
        return (List<?>)heads.invoke(pair);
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
