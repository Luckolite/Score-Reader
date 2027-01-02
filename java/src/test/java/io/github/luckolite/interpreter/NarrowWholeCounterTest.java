// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class NarrowWholeCounterTest {
    private float value(boolean pocket, boolean peer, boolean rawFilled, boolean shaft)
            throws Exception {
        int w = 128, h = 192;
        byte[] labels = new byte[w * h], gray = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        for (int cy : new int[] {48, 112}) {
            if (cy == 48 && !peer) continue;
            for (int y = -8; y <= 8; y++) {
                for (int x = -16; x <= 16; x++) {
                    if (x * x + 4 * y * y > 256) continue;
                    int i = (cy + y) * w + 64 + x;
                    labels[i] = 2;
                    gray[i] = (byte) (cy == 48 && Math.abs(y) <= 6 && Math.abs(x) <= 6 ? 255 : 30);
                }
            }
        }
        for (int x = 0; x < w; x++) gray[112 * w + x] = 60;
        if (shaft) for (int y = 112; y <= 166; y++) {
            for (int x = 48; x <= 50; x++) {
                labels[y * w + x] = 3;
                gray[y * w + x] = 0;
            }
        }
        byte[] raw = gray.clone();
        if (pocket) for (int y = 107; y <= 110; y++) {
            for (int x = 61; x <= 64; x++) {
                gray[y * w + x] = (byte) 255;
                if (!rawFilled) raw[y * w + x] = (byte) 255;
            }
        }
        var interpreter = OmrScoreInterpreter.class;
        var component = Class.forName(interpreter.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(390, 48, 80, 104, 120, 64f, 112f);
        var upper = ctor.newInstance(390, 48, 80, 40, 56, 64f, 48f);
        var detect = PrintedNoteValues.class.getDeclaredMethod("detectPrintedValue", byte[].class, byte[].class,
                int.class, int.class, component, float.class, int.class, List.class, byte[].class);
        detect.setAccessible(true);
        var result = detect.invoke(null, labels, gray, w, h, head, 16f, 1,
                peer ? List.of(head, upper) : List.of(head), raw);
        var field = result.getClass().getDeclaredField("value");
        field.setAccessible(true);
        return field.getFloat(result);
    }

    @Test public void closedCounterWithWholePeerOverridesStrayBeam() throws Exception {
        assertEquals(4f, value(true, true, false, false), 0f);
    }

    @Test public void preserveFilledAndUnsupportedHeads() throws Exception {
        assertEquals(0f, value(false, true, false, false), 0f);
        assertEquals(0f, value(true, false, false, false), 0f);
        assertEquals(0f, value(true, true, true, false), 0f);
        assertEquals(0f, value(true, true, false, true), 0f);
    }

    @Test public void overlappingRuleAndHeadLabelsDoNotEraseAPrintedSharp() {
        byte[] labels = new byte[10000], gray = new byte[10000];
        Arrays.fill(gray,(byte)240);
        for (int y=-23; y<=23; y++) for (int x=-9; x<=9; x++) {
            int p=(50+y)*100+50+x;
            boolean bar=Math.abs(Math.abs(y+Math.round(.3f*x))-8)<=3;
            if (bar || Math.abs(Math.abs(x)-5)<=1) {
                gray[p]=40;
                labels[p]=bar && y<0 ? OmrMeasurePostProcessor.NOTEHEAD : OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
            if (y>=-19 && y<=-17) labels[p]=OmrMeasurePostProcessor.STAFF;
        }
        byte[] raw=gray.clone();
        assertEquals(50,AccidentalOwnership.dividedSharp(labels,gray,raw,100,100,41,59,27,73,16,50),.2f);
        assertEquals(Float.NaN,AccidentalOwnership.dividedSharp(labels,gray,raw,100,100,41,59,27,73,16,58),0);
        assertEquals(Float.NaN,AccidentalOwnership.dividedSharp(labels,gray,gray,100,100,41,59,27,73,16,50),0);
        Arrays.fill(raw,(byte)240);
        assertEquals(Float.NaN,AccidentalOwnership.dividedSharp(labels,gray,raw,100,100,41,59,27,73,16,50),0);
        Arrays.fill(labels,OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertEquals(Float.NaN,AccidentalOwnership.dividedSharp(labels,gray,gray.clone(),100,100,41,59,27,73,16,50),0);
    }
}
