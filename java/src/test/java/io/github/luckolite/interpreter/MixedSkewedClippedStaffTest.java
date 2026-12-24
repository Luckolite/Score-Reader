// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** The true scale and phase of four visible edge rules survive mixed staff sizes and skew. */
public final class MixedSkewedClippedStaffTest {
    private static final int WIDTH = 1280, HEIGHT = 600;
    private static final int[][] SCALES = {{12,16},{16,12},{12,20},{20,12},{16,20},{20,16},
            {8,8},{10,10},{8,10},{10,8},{8,12},{12,8},{8,16},{16,8},{16,10},{10,16}};
    private record Page(byte[] labels, byte[] gray, float edge, float other) {}

    private static void ink(byte[] labels, byte[] gray, int x, int y, int role) {
        if (x < 0 || y < 0 || x >= WIDTH || y >= HEIGHT) return;
        labels[y * WIDTH + x] = (byte) role;
        gray[y * WIDTH + x] = 0;
    }

    private static Page page(int gap, int adjacent, double crop, double slope, boolean upper,
            boolean partner, int physicalRules) {
        float edge=(float) (upper ? -gap * crop : HEIGHT - 4 * gap + gap * crop);
        float other=upper ? edge + 4 * gap + 9 * adjacent : edge - 13 * adjacent;
        byte[] labels=new byte[WIDTH * HEIGHT], gray=new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        for (int x=12; x < WIDTH - 12; x++) {
            for (int line=0; line < physicalRules; line++) {
                int y=Math.round(edge + line * gap + (float) slope * (x - WIDTH * .5f));
                for (int dy=-1; dy<=1; dy++) ink(labels, gray, x, y + dy, 4);
            }
            if (partner)
                for (int line=0; line<5; line++) {
                    int y=Math.round(other + line * adjacent + (float) slope * (x - WIDTH * .5f));
                    for (int dy=-1; dy<=1; dy++) ink(labels, gray, x, y + dy, 4);
                }
        }
        if (partner)
            for (int x : new int[]{12,420,840,1267})
                for (int y=Math.round(Math.min(edge,other)+(float)slope*(x-WIDTH*.5f));
                        y<=Math.round(Math.max(edge+4*gap,other+4*adjacent)+(float)slope*(x-WIDTH*.5f)); y++)
                    for (int dx=-1; dx<=1; dx++) ink(labels,gray,x+dx,y,1);
        return new Page(labels,gray,edge,other);
    }

    private static int visibleSectors(float edge, int gap, double slope) {
        int count = 0;
        for (int sector=1; sector<=11; sector++) {
            int x=sector*WIDTH/12, visible=0;
            for (int line=0; line<5; line++) {
                int y=Math.round(edge+line*gap+(float)slope*(x-WIDTH*.5f));
                if (y>=1 && y<HEIGHT-1) visible++;
            }
            if (visible==4) count++;
        }
        return count;
    }

    @Test public void mixedAndMiniatureScalesProveTheirOwnFourRulePitch() {
        for (int[] pair : SCALES)
            for (boolean upper : new boolean[]{true,false})
                for (double crop : new double[]{.25,.5}) {
                    var image=page(pair[0],pair[1],crop,0,upper,true,5);
                    var frame=ClippedStaffFrame.detectAdjacent(image.gray,WIDTH,HEIGHT,pair[1],upper);
                    assertNotNull(frame);
                    assertEquals(pair[0],frame.gap(),.4);
                    assertEquals(image.edge,frame.top(),1.0);
                    var measures=OmrMeasurePostProcessor.process(image.labels,image.gray,WIDTH,HEIGHT);
                    var staffs=OmrScoreInterpreter.techniqueStaffs(image.labels,image.gray,WIDTH,HEIGHT,measures);
                    assertEquals(List.of("0/2","1/2"),staffs.stream().map(s->s.index()+"/"+s.count()).toList());
                }
    }

    @Test public void intactFiveRuleSectorsNeverSeedTheWrongPhaseForSkewedEdge() {
        for (int[] pair : new int[][]{{12,16},{16,12},{16,20},{20,12},{20,20},{8,12}})
            for (boolean upper : new boolean[]{true,false})
                for (double slope : new double[]{-.018,-.010,-.005,0,.005,.010,.018})
                    for (double crop : new double[]{.25,.5,.75}) {
                        var image=page(pair[0],pair[1],crop,slope,upper,false,5);
                        if (visibleSectors(image.edge,pair[0],slope)<6) continue;
                        var frame=ClippedStaffFrame.detectAdjacent(image.gray,WIDTH,HEIGHT,pair[1],upper);
                        assertNotNull(frame);
                        assertEquals(image.edge,frame.top(),1.0);
                        assertEquals(pair[0],frame.gap(),.4);
                        assertEquals(slope,frame.slope(),.003);
                    }
    }

    @Test public void skewedEdgeAliasesAreReplacedByTheSingleConnectedPhysicalStaff() {
        // These particular phases previously split a visible 16-pixel row into
        // two compressed candidates of gap 8 and 5 before the full scale won.
        for (int adjacent : new int[]{12,20}) {
            var image=page(16,adjacent,.25,-.010,true,true,5);
            var measures=OmrMeasurePostProcessor.process(image.labels,image.gray,WIDTH,HEIGHT);
            var staffs=OmrScoreInterpreter.techniqueStaffs(image.labels,image.gray,WIDTH,HEIGHT,measures);
            assertEquals(List.of("0/2","1/2"),staffs.stream().map(s->s.index()+"/"+s.count()).toList());
            assertEquals(16,staffs.get(0).gap(),.4);
        }
    }

    @Test public void nearMarginSpacesUseReconstructedPhaseInsteadOfCompressedAlias() {
        for (int[] pair : new int[][]{{12,20},{20,12},{8,16},{16,8}})
            for (double slope : new double[]{-.010,.010})
                for (boolean upper : new boolean[]{true,false}) {
                    int gap=pair[0];
                    var image=page(gap,pair[1],.5,slope,upper,true,5);
                    int x=320, y=Math.round(image.edge+(upper?1.5f:2.5f)*gap+(float)slope*(x-WIDTH*.5f));
                    int rx=Math.round(gap*.625f), ry=Math.round(gap*.375f);
                    for (int dy=-ry;dy<=ry;dy++) for(int dx=-rx;dx<=rx;dx++)
                        if(dx*dx/(double)(rx*rx)+dy*dy/(double)(ry*ry)<=1)
                            ink(image.labels,image.gray,x+dx,y+dy,2);
                    int direction=upper?1:-1, shaft=x-direction*(rx-1), tip=y+direction*Math.round(gap*2.5f);
                    for(int row=Math.min(y,tip);row<=Math.max(y,tip);row++) {
                        ink(image.labels,image.gray,shaft,row,1);
                        ink(image.labels,image.gray,shaft+1,row,1);
                    }
                    var measures=OmrMeasurePostProcessor.process(image.labels,image.gray,WIDTH,HEIGHT);
                    var notes=OmrScoreInterpreter.analyze(image.labels,image.gray,WIDTH,HEIGHT,measures).notes();
                    var heads=notes.stream().filter(n->Math.abs(n.pageY()*HEIGHT-y)<5).toList();
                    assertEquals(1,heads.size());
                    assertEquals(upper?0:1,heads.get(0).staffIndex());
                    assertEquals(2,heads.get(0).staffCount());
                    assertEquals(upper?5:3,heads.get(0).staffStep());
                }
    }

    @Test public void incompleteOrIntactUncroppedRowsDoNotSupplyAnEdgeFrame() {
        for (boolean upper : new boolean[]{true,false}) {
            // Three visible rules and an entire uncut row away from the edge.
            byte[] a = new byte[WIDTH*HEIGHT], b = new byte[WIDTH*HEIGHT];
            Arrays.fill(a,(byte)255);Arrays.fill(b,(byte)255);
            for(int line=0;line<3;line++){
                int y=upper?8+line*16:HEIGHT-9-(2-line)*16;
                Arrays.fill(a,y*WIDTH,(y+1)*WIDTH,(byte)0);
            }
            for(int line=0;line<5;line++){
                int y=upper?32+line*16:HEIGHT-33-(4-line)*16;
                Arrays.fill(b,y*WIDTH,(y+1)*WIDTH,(byte)0);
            }
            assertNull(ClippedStaffFrame.detectAdjacent(a,WIDTH,HEIGHT,16,upper));
            assertNull(ClippedStaffFrame.detectAdjacent(b,WIDTH,HEIGHT,16,upper));
        }
    }
}
