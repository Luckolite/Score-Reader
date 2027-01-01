// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class AttachedFlagRestTest {
    private static byte[] draw(int gap, boolean shoulder, boolean shaft, boolean curl) {
        int w = gap * 10;
        byte[] ink = new byte[w * w];
        Arrays.fill(ink, (byte) 245);
        for (int y = 3 * gap; y < 7 * gap; y++) {
            int x = y * w + 4 * gap;
            double v = (y - 5 * gap) / (double) gap;
            if (shaft) ink[x] = 50;
            if (shoulder && v >= -1.35 && v < -.9)
                Arrays.fill(ink, x, x + (int) (.77 * gap), (byte) 60);
            if (v >= -1 && v <= .9) {
                int dx = (int) Math.round(gap * (.92 - (curl ? .5 : 0) * Math.abs(v + .12)));
                Arrays.fill(ink, x + dx, x + dx + 2, (byte) 55);
            }
            if (y % gap == 0) Arrays.fill(ink, y * w, y * w + w, (byte) 90);
        }
        return ink;
    }

    private static int retained(int gap, byte[] gray, byte[] raw, int beams, int staff) {
        var n = new ScoreNoteEvent(0, .34f, 0, 0, 2, .67f, false, 0, beams, 2);
        var r = new ScoreRestEvent(0, .47f, .50f, .22f, staff, 2, .5);
        var frame = new SixteenthRestDetector.Staff(3 * gap, 7 * gap, gap, 0, 2);
        return PrintedEighthRestRecovery.withoutAttachedFlags(List.of(r), List.of(n),
                List.of(new MeasureRegion(0, 1, 0, 1)), List.of(frame),
                gray, raw, gap * 10, gap * 10).size();
    }

    @Test public void unresolvedLeadStemNeedsMatchingPrintedReturns() {
        int gap = 14;
        var ink = draw(gap, true, true, true);
        var n = new ScoreNoteEvent(0, .34f, 0, 0, 3, .67f, false, 0, 1, 2);
        var line = List.of(n, n.withPositionInMeasure(.1f), n.withPositionInMeasure(.76f),
                n.withPositionInMeasure(.98f));
        var rest = new ScoreRestEvent(0, .51f, .50f, .2f, 0, 3, .5);
        var frame = new SixteenthRestDetector.Staff(3 * gap, 7 * gap, gap, 0, 3);
        var bars = List.of(new MeasureRegion(0, 1, 0, 1));
        assertEquals(0, PrintedEighthRestRecovery.withoutAttachedFlags(List.of(rest), line, bars,
                List.of(frame), ink, ink.clone(), gap*10, gap*10).size());
        assertEquals(1, PrintedEighthRestRecovery.withoutAttachedFlags(List.of(rest), line, bars,
                List.of(frame), ink, draw(gap, true, false, true), gap*10, gap*10).size());
    }

    @Test public void returningStrokeAttachedToPrintedShaft() {
        for (int gap : new int[]{6, 7, 8, 10, 12, 15, 20, 26}) {
            var ink = draw(gap, true, true, true);
            assertEquals("gap " + gap, 0, retained(gap, ink, ink.clone(), 1, 0));
        }
    }

    @Test public void detachedRestAndConflictingOriginalStay() {
        for (int gap : new int[]{6, 7, 8, 20}) {
            var ink = draw(gap, true, true, true);
            for (var control : List.of(draw(gap, false, true, true),
                    draw(gap, true, false, true), draw(gap, true, true, false))) {
                assertEquals(1, retained(gap, ink, control, 1, 0));
                assertEquals(1, retained(gap, control, ink, 1, 0));
            }
            assertEquals(1, retained(gap, ink, ink, 0, 0));
            assertEquals(1, retained(gap, ink, ink, 1, 1));
        }
    }

    @Test public void compactReturnCanFallOnTheLastRoundedRow() {
        var paper = draw(6, true, true, false);
        assertEquals(1, retained(6, paper, paper.clone(), 1, 0));
        Arrays.fill(paper, 36 * 60 + 25, 36 * 60 + 33, (byte) 245);
        paper[36 * 60 + 28] = 65;
        assertEquals(0, retained(6, paper, paper.clone(), 1, 0));
        // One joining row can be an intersecting staff line.
        for (int y : new int[]{22, 23}) Arrays.fill(paper, y * 60 + 25, y * 60 + 30, (byte) 245);
        assertEquals(1, retained(6, paper, paper.clone(), 1, 0));
    }
    private static byte[] ribbon(int g, boolean up, boolean head, boolean bulb) {
        int w = 10 * g;
        byte[] paper = new byte[w * w];
        Arrays.fill(paper, (byte)245);
        int sign = up ? 1 : -1, sx = 4 * g;
        int cx = Math.round(sx - sign * .6f * g);
        int cy = Math.round((up ? 6.7f : 4.2f) * g);
        int tip = cy - Math.round(sign * 3.5f * g);
        for (int y = 0; y < w; y++) {
            double v = sign * (y - tip) / (double)g;
            if (v >= 0 && v <= 3.5) paper[y * w + sx] = 25;
            for (int x = 2*g; x < 6*g; x++) {
                double u = (x - sx) / (double)g;
                double a = (x - cx) / (double)g, b = (y - cy) / (double)g;
                if (head && a*a + 1.6*b*b <= .42
                        || v >= 0 && v < 1.45 && u >= Math.max(0, .9*v-.65) && u < Math.min(.99,.95*v+.12)
                        || v >= 1.35 && v <= 2.82 && Math.abs(u - .95) < .14
                        || bulb && u >= .1 && u < .96 && Math.abs(y - 5*g) < .52*g) paper[y*w+x] = 25;
            }
        }
        return paper;
    }

    private static int rests(int g, byte[] gray, byte[] raw, boolean up, boolean right) {
        var a = new ScoreNoteEvent(0, up ? .34f : .25f, 0, 0, 2, up ? .67f : .48f, false, 0, 1, 2);
        var b = new ScoreNoteEvent(0, .68f, 0, 0, 2, .45f, false, 0, 1, 2);
        var r = new ScoreRestEvent(0, .46f, .5f, .21f, 0, 2, .5);
        var frame = new SixteenthRestDetector.Staff(3*g, 7*g, g, 0, 2);
        return PrintedEighthRestRecovery.withoutAttachedFlags(List.of(r), right ? List.of(a, b) : List.of(a),
                List.of(new MeasureRegion(0, 1, 0, 1)), List.of(frame), gray, raw, g*10, g*10).size();
    }

    @Test public void openRibbonNeedsItsHeadAndBothImages() {
        for (boolean up : new boolean[]{true, false}) {
            for (int g : new int[]{6, 8, 10, 12, 16, 20}) {
                var paper = ribbon(g, up, true, false);
                assertEquals("g " + g + " up " + up, 0, rests(g, paper, paper.clone(), up, true));
                if (!up) assertEquals(1, rests(g, paper, paper.clone(), false, false));
                for (var control : List.of(ribbon(g, up, false, false), ribbon(g, up, true, true))) {
                    assertEquals("g " + g + " up " + up, 1, rests(g, paper, control, up, true));
                    assertEquals(1, rests(g, control, paper, up, true));
                }
            }
        }
    }

    private static byte[] bowedStem(int g,int variant) {
        int w=10*g, tip=3*g, x=4*g, cy=tip+Math.round(3.55f*g);
        int cx=x-Math.round(.5f*g);
        byte[] data=new byte[w*w];
        Arrays.fill(data,(byte)245);
        for (int v=0;v<w;v++) for(int u=2*g;u<6*g;u++) {
            double a=(u-cx)/(double)g,b=(v-cy)/(double)g;
            double dx=(u-x)/(double)g,dy=(v-tip)/(double)g;
            if (variant!=1 && a*a+1.4*b*b<.4 || Math.abs(dx)<.075 && dy>=0 && dy<=3.54)
                data[v*w+u]=35;
            if (dy<0 || dy>3.32) continue;
            if (variant==2) {
                // A separated rest bulb with a diagonal stroke beside a true stem.
                if (Math.pow(dx-.56,2)+Math.pow(dy-1.65,2)<.085
                        || dy>=1.5 && Math.abs(dx-.94+.29*(dy-1.5))<.08) data[v*w+u]=45;
                continue;
            }
            double edge=dy<1.55?.63*dy+.11:dy<2.6?1.06:1.06-.45*(dy-2.6);
            if (variant==3 && dy>=2.6) edge=1.06;
            if (variant==4 && dy<1.15) continue;
            if (dx<=edge && dx>=Math.max(0,edge-(dy<1?.55:dy<1.5?.36:.18))) data[v*w+u]=35;
            if (variant==5 && Math.pow(dx-.7,2)+Math.pow(dy-2.24,2)<.16) data[v*w+u]=35;
        }
        return data;
    }
    private static int countNearBow(int g,byte[] paper,byte[] raw) {
        var n=new ScoreNoteEvent(0,.35f,0,0,1,.655f,false).withBeamAndStem(1,0,0);
        var r=new ScoreRestEvent(0,.466f,.52f,.21f,0,1,.5);
        var frame=new SixteenthRestDetector.Staff(3*g,7*g,g,0,1);
        return PrintedEighthRestRecovery.withoutAttachedFlags(List.of(r),List.of(n),
                List.of(new MeasureRegion(0,1,0,1)),List.of(frame),paper,raw,g*10,g*10).size();
    }

    @Test public void longReturnsNeedAHeadShoulderOpenBendAndBothPlanes() {
        for (int g:new int[]{12,15,18,21}) {
            var bow=bowedStem(g,0);
            assertEquals("gap "+g,0,countNearBow(g,bow,bow.clone()));
            for (int i=1;i<=5;i++) {
                var control=bowedStem(g,i);
                assertEquals("gap "+g+" variant "+i,1,countNearBow(g,control,control.clone()));
                assertEquals("gap "+g+" raw "+i,1,countNearBow(g,bow,control));
            }
        }
    }

    @Test public void faintHeadKeepsAnExistingShallowMatch() {
        int g=15,w=g*10;
        var faint=bowedStem(g,1);
        int cx=Math.round(.35f*w),cy=Math.round(.655f*w);
        for (int j=cy-4;j<=cy+4;j++) Arrays.fill(faint,j*w+cx-5,j*w+cx+5,(byte)155);
        assertEquals(0,countNearBow(g,faint,faint.clone()));
    }

    @Test public void lowFlagRequiresBothShaftsAndAReturnOnShadedPaper() {
        int g=13;
        var frame=new SixteenthRestDetector.Staff(3*g,7*g,g,0,1);
        var n=new ScoreNoteEvent(0,.35f,0,0,1,.655f,false).withBeamAndStem(1,1,0);
        var r=new ScoreRestEvent(0,.475f,.53f,.21f,0,1,.5);
        for (int i=0;i<=5;i++) {
            var gray=bowedStem(g,0);
            var raw=bowedStem(g,i);
            for (int j=0;j<raw.length;j++) if ((raw[j]&255)>220) raw[j]=(byte)200;
            // Shading fills the aperture at an uncorrected ink threshold.
            int w=10*g;
            for (int y=4*g+g/2;y<6*g;y++) for (int x=4*g+g/3;x<5*g;x++) {
                if ((gray[y*w+x]&255)>220) gray[y*w+x]=(byte)145;
                if ((raw[y*w+x]&255)>185) raw[y*w+x]=(byte)145;
            }
            var kept=PrintedEighthRestRecovery.withoutAttachedFlags(List.of(r),List.of(n),
                    List.of(new MeasureRegion(0,1,0,1)),List.of(frame),gray,raw,g*10,g*10);
            assertEquals("variant "+i,i==0?0:1,kept.size());
        }
    }

    @Test public void faintShaftNeedsPreparedFlagAndVisibleOriginalHead() {
        int gap = 16, width = gap * 10;
        var ink = draw(gap, true, true, true);
        var raw = ink.clone();
        for (int y = 4 * gap; y < 7 * gap; y++)
            for (int x = 4 * gap; x < 5 * gap; x++)
                if ((raw[y * width + x] & 255) < 100) raw[y * width + x] = (byte) 184;
        assertEquals(1, retained(gap, ink, raw, 1, 0));
        raw[Math.round(.67f * width) * width + Math.round(.34f * width)] = 55;
        assertEquals(0, retained(gap, ink, raw, 1, 0));
        assertEquals(1, retained(gap, draw(gap, false, true, true), raw, 1, 0));
    }
}
