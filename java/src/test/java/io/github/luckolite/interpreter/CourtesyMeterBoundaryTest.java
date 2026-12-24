// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CourtesyMeterBoundaryTest {
    private static final int W=800,H=300;
    private final byte[] labels=new byte[W*H], gray=new byte[W*H];
    private final List<MeasureRegion> bars=List.of(new MeasureRegion(0,.4f,0,1),
            new MeasureRegion(.4f,.9f,0,1),new MeasureRegion(.91f,.935f,0,1));

    private void line(int x) {
        for (int y=0;y<H;y++) gray[y*W+x]=0;
    }

    private void symbols(int count) {
        for (int i=0;i<count;i++) for (int y=20+80*i;y<50+80*i;y++)
            Arrays.fill(labels,y*W+730,y*W+744,OmrMeasurePostProcessor.SYMBOL);
    }

    public CourtesyMeterBoundaryTest() {
        Arrays.fill(gray,(byte)255);
        line(720);
        line(725);
    }

    @Test public void preserveClosingRuleOrUnconfirmedSymbols() {
        symbols(2);
        assertFalse(PrintedStaffExtent.courtesyOnly(bars,labels,gray,W,H));
        symbols(3);
        assertEquals(bars.subList(0,2),PrintedStaffExtent.restoreClippedClosing(bars,labels,gray,gray,W,H));
        line(747);
        assertFalse(PrintedStaffExtent.courtesyOnly(bars,labels,gray,W,H));
    }

    @Test public void preserveShortCadenceAndSingleDivider() {
        symbols(3);
        var cadence=List.of(bars.get(0),bars.get(1),new MeasureRegion(.91f,.935f,0,1,1));
        assertFalse(PrintedStaffExtent.courtesyOnly(cadence,labels,gray,W,H));
        Arrays.fill(gray,(byte)255);
        line(720);
        line(721);
        assertFalse(PrintedStaffExtent.courtesyOnly(bars,labels,gray,W,H));
    }
}
