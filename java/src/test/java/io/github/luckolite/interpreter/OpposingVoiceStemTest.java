// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original touching ovals with independent, unequal-length outer shafts. */
public class OpposingVoiceStemTest {
    final int w = 240, h = 220;
    final byte[] gray = new byte[w * h];
    final Class<?> type;
    final Object upper, lower;

    public OpposingVoiceStemTest() throws Exception {
        Arrays.fill(gray, (byte) 255);
        type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var c = type.getDeclaredConstructors()[0];
        c.setAccessible(true);
        upper = c.newInstance(200, 90, 110, 83, 97, 100f, 90f);
        lower = c.newInstance(200, 90, 110, 99, 113, 100f, 106f);
        for (int cy : new int[] {90, 106})
            for (int y = cy - 7; y <= cy + 7; y++)
                for (int x = 90; x <= 110; x++)
                    if (Math.pow((x - 100) / 10d, 2) + Math.pow((y - cy) / 7d, 2) <= 1)
                        gray[y * w + x] = 0;
        shaft(109, 30, 106);
        shaft(91, 90, 155);
    }

    void shaft(int x, int top, int bottom) {
        for (int y = top; y <= bottom; y++) gray[y * w + x] = 0;
    }

    int[] stem(Object head) throws Exception {
        var m =
                OmrScoreInterpreter.class.getDeclaredMethod(
                        "opposingVoiceStem",
                        byte[].class,
                        int.class,
                        int.class,
                        type,
                        float.class,
                        List.class);
        m.setAccessible(true);
        return (int[]) m.invoke(null, gray, w, h, head, 16f, List.of(upper, lower));
    }

    @Test public void shadedOpposedShaftNeedsBareFootAndOneUpperBeam() {
        byte[] map=new byte[w*h], a=new byte[w*h], b=new byte[w*h];
        Arrays.fill(a,(byte) 240);
        Arrays.fill(b,(byte) 141);
        for (int y=47; y<=108; y++) {
            int p=y*w+108;
            a[p]=b[p]=35;
            map[p]=OmrMeasurePostProcessor.STEM_OR_REST;
        }
        for (int y=108;y<=147;y++) {
            int p=y*w+92;
            a[p]=b[p]=35;
            map[p]=OmrMeasurePostProcessor.STEM_OR_REST;
        }
        for (int x=108;x<=169;x++) for (int y=45;y<53;y++) {
            int p=y*w+x;
            a[p]=b[p]=35;
            map[p]=OmrMeasurePostProcessor.SYMBOL;
        }
        assertTrue(OmrScoreInterpreter.opposedBassInk(map,a,b,w,h,100,108,12));
        assertFalse(OmrScoreInterpreter.opposedBassInk(map,a,a,w,h,100,108,12));
        // A narrower head puts its upper shaft inside the nominal axis.
        byte[] prepared = a.clone(), source = b.clone(), marked = map.clone();
        for (int y=53; y<108; y++) {
            for (int x=102; x<=108; x++) {
                int p=y*w+x;
                boolean stem=x<=106;
                prepared[p] = stem ? (byte)35 : (byte)240;
                source[p] = stem ? (byte)35 : (byte)141;
                marked[p] = stem ? OmrMeasurePostProcessor.STEM_OR_REST : 0;
            }
        }
        assertTrue(OmrScoreInterpreter.opposedBassInk(marked,prepared,source,w,h,100,108,12));
        // A broad bar in just one exposure cannot corroborate that narrow shaft.
        for (int y=53; y<108; y++) Arrays.fill(source,y*w+96,y*w+116,(byte)35);
        assertFalse(OmrScoreInterpreter.opposedBassInk(marked,prepared,source,w,h,100,108,12));
        // A detached rail in the staff above should not count as a second beam.
        byte[] first = a.clone(), second = b.clone(), mask = map.clone();
        for (int y=24; y<74; y++) for (int x=108; x<=169; x++) {
            int p=y*w+x;
            boolean strip = y<30 || y>=66;
            first[p]=second[p]=strip ? (byte)35 : (byte)210;
            mask[p]=strip ? OmrMeasurePostProcessor.SYMBOL : (byte)0;
        }
        assertTrue(OmrScoreInterpreter.opposedBassInk(mask,first,second,w,h,100,108,12));
        for (int y=54; y<60; y++) for (int x=108; x<=169; x++) {
            int p=y*w+x;
            first[p]=second[p]=35;
            mask[p]=OmrMeasurePostProcessor.SYMBOL;
        }
        assertFalse(OmrScoreInterpreter.opposedBassInk(mask,first,second,w,h,100,108,12));
        byte[] missing=b.clone();
        Arrays.fill(missing,124*w,145*w,(byte) 141);
        assertFalse(OmrScoreInterpreter.opposedBassInk(map,a,missing,w,h,100,108,12));
        // Three separated staff intersections can be labelled as short beam strips.
        for (int y : new int[]{119,131,143}) for (int row=y; row<y+3; row++) {
            for (int x=88; x<=110; x++) {
                int pixel = row*w+x;
                a[pixel] = b[pixel] = 35;
                map[pixel] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        assertTrue(OmrScoreInterpreter.opposedBassInk(map,a,b,w,h,100,108,12));
        for (int x=92;x<=120;x++) for(int y=140;y<=147;y++) {
            int p=y*w+x;
            a[p]=b[p]=35;
            map[p]=OmrMeasurePostProcessor.SYMBOL;
        }
        assertFalse(OmrScoreInterpreter.opposedBassInk(map,a,b,w,h,100,108,12));
    }

    @Test
    public void upperVoiceOwnsUpwardShaft() throws Exception {
        assertEquals(-1, stem(upper)[2]);
    }

    @Test
    public void lowerVoiceOwnsDownwardShaftEvenWhenOtherIsLonger() throws Exception {
        assertEquals(1, stem(lower)[2]);
    }

    @Test
    public void oneShaftDoesNotInventAnIndependentVoice() throws Exception {
        for (int y = 114; y <= 155; y++) gray[y * w + 91] = (byte) 255;
        assertNull(stem(upper));
        assertNull(stem(lower));
    }

    @Test
    public void analysisDoesNotChangePixels() throws Exception {
        var before = gray.clone();
        stem(lower);
        assertArrayEquals(before, gray);
    }

    @Test public void outsideShaftsMustBothEndInBareTips() throws Exception {
        Arrays.fill(gray, (byte)255);
        var make = type.getDeclaredConstructors()[0];
        make.setAccessible(true);
        var top = make.newInstance(260, 90, 110, 68, 84, 100f, 76f);
        var bottom = make.newInstance(260, 90, 110, 148, 164, 100f, 156f);
        var staff = new OmrScoreInterpreter.Staff(100,164,16);
        staff.count = 1;
        shaft(109,40,76);
        shaft(91,156,189);
        var refine = OmrScoreInterpreter.class.getDeclaredMethod("refineStemBeams",
                int.class, boolean.class, staff.getClass(), staff.getClass(), int.class, boolean.class,
                byte[].class, byte[].class, int.class, int.class, type, List.class, float.class);
        refine.setAccessible(true);
        var pair = List.of(top,bottom);
        for (var target : pair) {
            int beams = target == top ? 2 : 1;
            assertEquals(0,refine.invoke(null,beams,false,staff,staff,0,false,gray,gray.clone(),
                    w,h,target,pair,16f));
            assertEquals(beams,refine.invoke(null,beams,false,staff,staff,0,false,gray,gray.clone(),
                    w,h,target,List.of(target),16f));
            for (int tip : new int[]{40,189}) {
                byte[] flagged = gray.clone();
                for (int y = tip-1; y <= tip+1; y++)
                    Arrays.fill(flagged,y*w+88,y*w+122,(byte)20);
                assertEquals(beams,refine.invoke(null,beams,false,staff,staff,0,false,gray,flagged,
                        w,h,target,pair,16f));
                assertEquals(beams,refine.invoke(null,beams,false,staff,staff,0,false,flagged,gray,
                        w,h,target,pair,16f));
            }
        }
    }

    @Test public void aTieEndNeedsASeparateBareShaftAndContinuousIncomingArc() throws Exception {
        Arrays.fill(gray,(byte)255);
        var make = type.getDeclaredConstructors()[0];
        make.setAccessible(true);
        var cap = make.newInstance(106,89,102,53,66,96f,60f);
        var body = make.newInstance(304,89,111,68,84,100f,76f);
        var staff = new OmrScoreInterpreter.Staff(100,164,16);
        staff.count = 1;
        shaft(109,40,76);
        var check = OmrScoreInterpreter.class.getDeclaredMethod("tieEndAboveOval",
                byte[].class, byte[].class, int.class, int.class, List.class, staff.getClass());
        check.setAccessible(true);
        var parts = List.of(cap,body);
        byte[] noTie = gray.clone();
        for (int x = 56; x <= 95; x++) {
            int y = 60-Math.round(.24f*(83-x));
            for (int r = y-1; r <= y+1; r++) gray[r*w+x] = 20;
        }
        assertEquals(true,check.invoke(null,gray,gray.clone(),w,h,parts,staff));
        assertEquals(false,check.invoke(null,gray,noTie,w,h,parts,staff));
        assertEquals(false,check.invoke(null,noTie,gray,w,h,parts,staff));
        var chord = make.newInstance(248,89,111,53,67,100f,60f);
        assertEquals(false,check.invoke(null,gray,gray.clone(),w,h,List.of(chord,body),staff));
        Arrays.fill(gray,40*w+95,40*w+122,(byte)20);
        assertEquals(false,check.invoke(null,gray,gray.clone(),w,h,parts,staff));
    }

    @Test public void aShortChordTailNeedsOneContinuousDownstemAndAFreeTip() throws Exception {
        Arrays.fill(gray, (byte)255);
        var make = type.getDeclaredConstructors()[0];
        make.setAccessible(true);
        var bottom = make.newInstance(220,90,110,115,129,100f,122f);
        var staff = new OmrScoreInterpreter.Staff(66,130,16);
        staff.count = 2;
        staff.index = 0;
        for (int y : new int[]{90,122})
            for (int j = y-7; j <= y+7; j++) Arrays.fill(gray,j*w+90,j*w+111,(byte)10);
        shaft(91,90,154);
        var refine = OmrScoreInterpreter.class.getDeclaredMethod("refineStemBeams",
                int.class, boolean.class, staff.getClass(), staff.getClass(), int.class, boolean.class,
                byte[].class, byte[].class, int.class, int.class, type, List.class, float.class);
        refine.setAccessible(true);
        var pair = List.of(upper,bottom);
        assertEquals(0,refine.invoke(null,1,false,staff,staff,0,false,gray,gray.clone(),
                w,h,bottom,pair,16f));
        assertEquals(1,refine.invoke(null,1,false,staff,staff,0,false,gray,gray.clone(),
                w,h,bottom,List.of(bottom),16f));
        var broken = gray.clone();
        for (int j = 101; j <= 109; j++) broken[j*w+91] = (byte)255;
        assertEquals(1,refine.invoke(null,1,false,staff,staff,0,false,gray,broken,
                w,h,bottom,pair,16f));
        for (int j = 148; j <= 154; j++) Arrays.fill(gray,j*w+91,j*w+110,(byte)18);
        assertEquals(1,refine.invoke(null,1,false,staff,staff,0,false,gray,gray.clone(),
                w,h,bottom,pair,16f));
    }

    @Test public void widenedShaftMustStayNarrowThroughTheSuspectedHead() {
        for (int y=32;y<63;y++) Arrays.fill(gray,y*w+38,y*w+42,(byte)40);
        assertTrue(OmrScoreInterpreter.continuousShaftSpot(gray,w,h,40,40,12));
        for (int y=36;y<47;y++) Arrays.fill(gray,y*w+31,y*w+48,(byte)40);
        assertFalse(OmrScoreInterpreter.continuousShaftSpot(gray,w,h,40,40,12));
    }

    @Test public void shortRuleMarkMustBeDetachedAboveAndBelow() {
        for (int y=36;y<=44;y++) Arrays.fill(gray,y*w+34,y*w+46,(byte)40);
        assertTrue(OmrScoreInterpreter.detachedSpotInk(gray,w,40,40,12));
        for (int y=24;y<=39;y++) gray[y*w+44]=20;
        assertFalse(OmrScoreInterpreter.detachedSpotInk(gray,w,40,40,12));
    }

    @Test public void bareDownstrokeCannotHaveAnOuterRail() {
        byte[] labels = new byte[w*h];
        for (int y=20;y<50;y++) Arrays.fill(gray,y*w+39,y*w+42,(byte)40);
        for (int y=47;y<=49;y++) {
            Arrays.fill(gray,y*w+14,y*w+66,(byte)40);
            Arrays.fill(labels,y*w+14,y*w+66,OmrMeasurePostProcessor.STAFF);
        }
        byte[] raw=gray.clone();
        assertTrue(OmrScoreInterpreter.bareCrossingEnd(labels,gray,raw,w,h,40,50,12));
        for (int y=42;y<50;y++) Arrays.fill(raw,y*w+40,y*w+64,(byte)40);
        assertFalse(OmrScoreInterpreter.bareCrossingEnd(labels,gray,raw,w,h,40,50,12));
    }

    @Test public void opposedFourthNeedsTheLowerStemAndBothBareUpperTips() throws Exception {
        Arrays.fill(gray,(byte)255);
        var make = type.getDeclaredConstructors()[0];
        make.setAccessible(true);
        var top = make.newInstance(260,90,110,68,84,100f,76f);
        var bottom = make.newInstance(260,90,110,92,108,100f,100f);
        var probe = OmrScoreInterpreter.class.getDeclaredMethod("bareOpposedUpstem",
                byte[].class,byte[].class,int.class,int.class,type,List.class,float.class);
        probe.setAccessible(true);
        var pair = List.of(top,bottom);
        shaft(109,38,76);
        assertFalse((boolean)probe.invoke(null,gray,gray.clone(),w,h,top,pair,16f));
        shaft(91,100,152);
        assertTrue((boolean)probe.invoke(null,gray,gray.clone(),w,h,top,pair,16f));
        assertFalse((boolean)probe.invoke(null,gray,gray,w,h,top,pair,16f));
        byte[] flagged=gray.clone();
        for (int y=38;y<=51;y++) flagged[y*w+109+(y-38)/2]=0;
        assertFalse((boolean)probe.invoke(null,gray,flagged,w,h,top,pair,16f));
        assertFalse((boolean)probe.invoke(null,flagged,gray,w,h,top,pair,16f));
    }
}
