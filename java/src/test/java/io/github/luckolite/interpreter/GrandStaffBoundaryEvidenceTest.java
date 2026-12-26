// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class GrandStaffBoundaryEvidenceTest {
    private static final int W=800,H=360;

    @Test public void continuousIndependentGrandStaffLineSplitsWideMeasure() {
        var page = new Page();
        page.staffs();
        page.vertical(430, 60, 284, OmrMeasurePostProcessor.STEM_OR_REST);
        page.head(220, 105); page.head(220, 260);
        page.head(600, 105); page.head(600, 260);
        var input = List.of(region(105,700),region(715,780));
        var result=GrandStaffBoundaryEvidence.reconcile(input,page.labels,page.gray,page.gray,W,H);
        assertEquals(3,result.size());
        assertTrue(result.get(0).right()<430f/W && result.get(1).left()>430f/W);
        assertEquals(input.get(1),result.get(2));
    }

    @Test public void noteAttachedLowerStemCannotSeparateGrandStaff() {
        var page=new Page();
        page.staffs();
        page.vertical(170,174,271,OmrMeasurePostProcessor.STEM_OR_REST);
        page.head(163,270);
        for(int x=170;x<238;x++) {
            int y=174-(x-170)/3;
            for(int t=0;t<6;t++) page.ink(x,y+t,OmrMeasurePostProcessor.SYMBOL);
        }
        page.head(235,244);page.head(360,93);
        var input=List.of(region(110,164),region(180,700));
        var result=GrandStaffBoundaryEvidence.reconcile(input,page.labels,page.gray,page.gray,W,H);
        assertEquals(1,result.size());
        assertEquals(input.get(0).left(),result.get(0).left(),0);
        assertEquals(input.get(1).right(),result.get(0).right(),0);
    }

    @Test public void genuineNarrowPickupDividerIsRetained() {
        var page=new Page();
        page.staffs();page.vertical(170,60,284,OmrMeasurePostProcessor.STEM_OR_REST);
        page.head(135,270);page.head(230,103);
        var input=List.of(region(110,164),region(180,700));
        assertSame(input,GrandStaffBoundaryEvidence.reconcile(input,page.labels,page.gray,page.gray,W,H));
    }

    @Test public void continuousWavyArpeggioIsNotAnIndependentBarline() {
        var page = new Page();
        page.staffs();
        for (int y = 60; y <= 284; y++)
            page.ink(430 + ((y / 3) % 2 == 0 ? -1 : 1), y, OmrMeasurePostProcessor.SYMBOL);
        page.head(220, 105); page.head(220, 260);
        page.head(600, 105); page.head(600, 260);
        var input = List.of(region(105,700),region(715,780));
        assertSame(input, GrandStaffBoundaryEvidence.reconcile(input,page.labels,page.gray,page.gray,W,H));
    }
    @Test public void alignedHollowSecondsNeedTwoClosedPairsAndNoConnector() {
        var input = List.of(region(105, 180), region(196, 640));
        var page = new Page();
        page.staffs();
        page.vertical(188, 60, 124, OmrMeasurePostProcessor.STEM_OR_REST);
        page.vertical(188, 244, 308, OmrMeasurePostProcessor.STEM_OR_REST);
        page.second(188, 124);
        byte[] upperOnly = page.gray.clone();
        assertSame(input, GrandStaffBoundaryEvidence.reconcile(
                input, page.labels, page.gray, upperOnly, W, H));
        page.second(188, 308);
        assertSame(input, GrandStaffBoundaryEvidence.reconcile(
                input, page.labels, page.gray, upperOnly, W, H));
        var result = GrandStaffBoundaryEvidence.reconcile(
                input, page.labels, page.gray, page.gray.clone(), W, H);
        assertEquals(List.of(region(105, 640)), result);
        page.vertical(188, 60, 284, OmrMeasurePostProcessor.STEM_OR_REST);
        assertSame(input, GrandStaffBoundaryEvidence.reconcile(
                input, page.labels, page.gray, page.gray.clone(), W, H));
    }

    private static MeasureRegion region(int left,int right) {
        return new MeasureRegion((float)left/W,(float)right/W,31f/H,311f/H);
    }

    private static final class Page {
        final byte[] gray=new byte[W*H], labels=new byte[W*H];
        Page(){Arrays.fill(gray,(byte)255);}
        void ink(int x,int y,byte label) {gray[y*W+x]=0;labels[y*W+x]=label;}
        void staffs() {
            for(int top:new int[]{60,220}) for(int k=0;k<5;k++)
                for(int x=80;x<780;x++)for(int t=0;t<2;t++) ink(x,top+16*k+t,OmrMeasurePostProcessor.STAFF);
            vertical(80,60,284,OmrMeasurePostProcessor.STEM_OR_REST);
        }
        void vertical(int x,int a,int b,byte label) {
            for(int y=a;y<=b;y++)for(int dx=0;dx<2;dx++)ink(x+dx,y,label);
        }
        void second(int seam, int lower) {
            for (int sign : new int[]{-1, 1})
                for (int x = -9; x <= 9; x++)
                    for (int y = -8; y <= 8; y++) {
                        if (x * x / 81f + y * y / 64f > 1
                                || x * x / 45f + Math.pow(y + .54f * x, 2) / 9f < 1) continue;
                        ink(seam + sign * 9 + x, lower - 4 - sign * 4 + y, OmrMeasurePostProcessor.SYMBOL);
                    }
        }
        void head(int x,int y) {
            for(int dy=-5;dy<=5;dy++)for(int dx=-8;dx<=8;dx++)
                if(dx*dx/64.0+dy*dy/25.0<=1)ink(x+dx,y+dy,OmrMeasurePostProcessor.NOTEHEAD);
        }
    }
}
