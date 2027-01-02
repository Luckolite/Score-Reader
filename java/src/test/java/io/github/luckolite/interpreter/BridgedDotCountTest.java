// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class BridgedDotCountTest {
    private static final int WIDTH = 160, HEIGHT = 132;
    private static final float GAP = 10;
    private static final Class<?> COMPONENT =
            Arrays.stream(OmrScoreInterpreter.class.getDeclaredClasses())
                    .filter(type -> type.getSimpleName().equals("Component")).findFirst().orElseThrow();
    @Test
    public void roundInkBetweenTwoStaffRulesCanOwnOneDot() throws Exception {
        byte[] ink = blank();
        rect(ink,10,150,60,60);
        rect(ink,10,150,69,69);
        rect(ink,40,54,65,73);
        rect(ink,40,40,70,105);
        rect(ink,62,62,61,68);
        rect(ink,61,63,62,67);
        rect(ink,60,64,63,66);
        var head = component(117,40,54,65,74,47,70);
        Method test = method("countAugmentationDots", List.class, COMPONENT, float.class,
                byte[].class, int.class, int.class, boolean.class, List.class);
        assertEquals(1, test.invoke(null, List.of(), head, GAP, ink, WIDTH, HEIGHT, false, List.of()));
        assertEquals(0, test.invoke(null, List.of(), head, GAP, ink, WIDTH, HEIGHT, true, List.of()));
        var alreadyOwned = component(24,60,64,62,67,62,64);
        assertEquals(0, test.invoke(null, List.of(), head, GAP, ink, WIDTH, HEIGHT, false, List.of(alreadyOwned)));
        var straight = ink.clone();
        rect(straight,60,64,62,67);
        assertEquals(0, test.invoke(null, List.of(), head, GAP, straight, WIDTH, HEIGHT, false, List.of()));
        var disconnected = ink.clone();
        Arrays.fill(disconnected, 61 * WIDTH + 60, 61 * WIDTH + 65, (byte) 255);
        Arrays.fill(disconnected, 68 * WIDTH + 60, 68 * WIDTH + 65, (byte) 255);
        assertEquals(1, test.invoke(null, List.of(), head, GAP, disconnected, WIDTH, HEIGHT, false, List.of()));
    }

    private static Method method(String name, Class<?>... parameters) throws Exception {
        var method = AugmentationDotCount.class.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private static Object component(int area, int minX, int maxX, int minY, int maxY,
            float centerX, float centerY) throws Exception {
        var ctor = COMPONENT.getDeclaredConstructor(int.class,int.class,int.class,int.class,int.class,
                float.class,float.class);
        ctor.setAccessible(true);
        return ctor.newInstance(area,minX,maxX,minY,maxY,centerX,centerY);
    }

    private static byte[] blank() {
        byte[] ink = new byte[WIDTH*HEIGHT];
        Arrays.fill(ink,(byte)255);
        return ink;
    }

    private static void rect(byte[] ink, int left, int right, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(ink,y*WIDTH+left,y*WIDTH+right+1,(byte)32);
    }
}
