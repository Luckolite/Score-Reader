// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class OpenCornerNaturalTest {
    private static final int WIDTH = 24;
    private final byte[] labels = new byte[WIDTH * 40];
    private final byte[] pixels = new byte[labels.length];

    private void mark(int x, int y, int label) {
        labels[y * WIDTH + x] = (byte) label;
        pixels[y * WIDTH + x] = 0;
    }

    private void draw() {
        Arrays.fill(pixels, (byte) 255);
        for (int y = 4; y <= 28; y++) mark(8, y, y < 10 ? 5 : 3);
        for (int y = 10; y <= 34; y++) mark(14, y, 3);
        for (int y = 10; y <= 28; y++)
            if (y <= 15 || y >= 23)
                for (int x = 8; x <= 14; x++) mark(x, y, 3);
    }

    private boolean accepted() {
        return AccidentalOwnership.naturalCorners(labels, pixels, WIDTH, 4, 11, 18, 2, 36, 95) != null;
    }

    @Test public void requiresInkForTheSplitUpperTip() {
        draw();
        assertTrue(accepted());
        for (int y = 4; y < 10; y++) pixels[y * WIDTH + 8] = (byte) 255;
        assertFalse(accepted());
    }

    @Test public void rejectsUprightAndInclinedSharpsEvenWithLostLabels() {
        for (int shift = 0; shift <= 2; shift++) {
            draw();
            for (int y = 4; y < 10; y++) mark(14 + shift, y, 0);
            assertFalse(accepted());
            draw();
            for (int y = 29; y <= 34; y++) mark(8 - shift, y, 0);
            assertFalse(accepted());
        }
    }

    @Test public void requiresTwoSeparateBridges() {
        draw();
        for (int y = 16; y < 23; y++)
            for (int x = 8; x <= 14; x++) mark(x, y, 3);
        assertFalse(accepted());
        draw();
        for (int y = 10; y <= 15; y++)
            for (int x = 9; x < 14; x++) pixels[y * WIDTH + x] = (byte) 255;
        assertFalse(accepted());
    }

    @Test public void clippedStemMustRecoverOnTheSameSpine() {
        draw();
        byte[] raw = pixels.clone();
        for (int y=33; y<=34; y++) raw[y*WIDTH+14]=112;
        var a=AccidentalOwnership.naturalCorners(labels,pixels,WIDTH,5,11,15,3,34,90);
        var b=AccidentalOwnership.naturalCorners(labels,raw,WIDTH,5,11,15,3,34,90);
        var stronger=AccidentalOwnership.naturalCorners(labels,raw,WIDTH,5,11,15,3,34,128);
        assertNotNull(b);
        assertNotEquals(a,b);
        assertEquals(19,WrittenAccidentalSelection.pairedCornerPitch(a,b,a,stronger,10,19),.5f);
        assertTrue(Float.isNaN(WrittenAccidentalSelection.pairedCornerPitch(a,b,a,b,10,19)));
    }

    @Test public void signFragmentsMayEncloseAMisclassifiedCrossbar() {
        byte[] mask = new byte[10000], gray = new byte[10000];
        Arrays.fill(gray,(byte)240);
        for (int y=-23; y<=23; y++) for (int x=-9; x<=9; x++) {
            int p=(50+y)*100+50+x;
            boolean bar=Math.abs(Math.abs(y+Math.round(.3f*x))-8)<=3;
            if (bar || Math.abs(Math.abs(x)-5)<=1) {
                gray[p]=40;
                mask[p]=bar && y<0 ? OmrMeasurePostProcessor.NOTEHEAD : OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
        }
        byte[] raw=gray.clone();
        assertEquals(50,AccidentalOwnership.dividedSharp(mask,gray,raw,100,100,41,59,27,73,16,50,true),.2f);
        assertTrue(Float.isNaN(AccidentalOwnership.dividedSharp(mask,gray,raw,100,100,41,59,27,73,16,50,false)));
        Arrays.fill(raw,(byte)240);
        assertTrue(Float.isNaN(AccidentalOwnership.dividedSharp(mask,gray,raw,100,100,41,59,27,73,16,50,true)));
    }

    @Test public void bothSharpBarsMayCarryShortHeadFragments() {
        byte[] mask = new byte[10000], gray = new byte[10000];
        Arrays.fill(gray,(byte)240);
        for (int y=-23; y<=23; y++) for (int x=-9; x<=9; x++) {
            int p=(50+y)*100+50+x;
            boolean bar=Math.abs(Math.abs(y+Math.round(.3f*x))-8)<=3;
            if (bar || Math.abs(Math.abs(x)-5)<=1) {
                gray[p]=40;
                mask[p]=bar && (y<0 || Math.abs(x)<4)
                        ? OmrMeasurePostProcessor.NOTEHEAD : OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
            if (y==-18) mask[p]=OmrMeasurePostProcessor.STAFF;
        }
        byte[] raw=gray.clone();
        assertEquals(50,AccidentalOwnership.dividedSharp(mask,gray,raw,100,100,41,59,27,73,16,50),.3f);
        Arrays.fill(raw,54*100,64*100,(byte)240);
        assertTrue(Float.isNaN(AccidentalOwnership.dividedSharp(mask,gray,raw,100,100,41,59,27,73,16,50)));
        mask[67*100+47]=OmrMeasurePostProcessor.NOTEHEAD;
        assertTrue(Float.isNaN(AccidentalOwnership.dividedSharp(mask,gray,gray.clone(),100,100,41,59,27,73,16,50)));
    }

    @Test public void expandedNaturalStillNeedsBothOpenCornersAndBothBridges() {
        draw();
        assertTrue(Float.isFinite(AccidentalOwnership.innerNaturalPitch(
                labels,pixels,pixels.clone(),WIDTH,4,11,18,18,14,95,95)));
        var sharp = pixels.clone();
        for (int y=4;y<=10;y++) {
            labels[y*WIDTH+14] = 3;
            sharp[y*WIDTH+14] = 0;
        }
        assertFalse(Float.isFinite(AccidentalOwnership.innerNaturalPitch(
                labels,pixels,sharp,WIDTH,4,11,18,18,14,95,95)));
    }

    @Test public void softenedBridgesStillNeedTwoPolesAndOpenCornersOnTheSource() throws Exception {
        draw();
        for (int y : new int[]{10, 11, 15, 23, 24, 28})
            for (int x = 9; x < 14; x++) pixels[y * WIDTH + x] = 110;
        var glyph = IncomingTieGridScenes.make("Component", 112, 6, 16, 4, 34, 11f, 19f);
        var head = IncomingTieGridScenes.make("Component", 65, 16, 23, 15, 23, 20f, 19f);
        var method = AccidentalOwnership.class.getDeclaredMethod("openCornerNatural",
                byte[].class, byte[].class, byte[].class, int.class, int.class, glyph.getClass(),
                head.getClass(), float.class);
        method.setAccessible(true);
        byte[] raw = pixels.clone();
        assertEquals(19f, (float) method.invoke(null, labels, pixels, raw, WIDTH, 40, glyph, head, 10f), .5f);
        for (int y = 4; y < 10; y++) raw[y * WIDTH + 14] = 0;
        assertTrue(Float.isNaN((float) method.invoke(null, labels, pixels, raw, WIDTH, 40, glyph, head, 10f)));
    }
}
