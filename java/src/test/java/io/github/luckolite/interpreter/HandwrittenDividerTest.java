// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HandwrittenDividerTest {
    @Test public void requireRepeatedSlopeAndIndependentAnchors() {
        var marks = new ArrayList<RuledStripDividers.Rule>();
        for (int x = 120; x <= 840; x += 120) marks.add(new RuledStripDividers.Rule(x,.06f,false,false));
        var candidate = new RuledStripDividers.Rule(430,.13f,false,false);
        var bars = List.of(20,120,240,480,600,850);
        assertTrue(RuledStripDividers.repeatedTilt(marks,bars,candidate,14));
        assertFalse(RuledStripDividers.repeatedTilt(marks,List.of(20,120,240,850),candidate,14));
        assertFalse(RuledStripDividers.repeatedTilt(marks,bars,
                new RuledStripDividers.Rule(430,-.13f,false,false),14));
    }

    @Test public void unevenAndUnanchoredRunsDoNotDivideBars() {
        var original = List.of(10,600,1010);
        assertSame(original, RuledStripDividers.regularColumns(List.of(200,400,600,880,1000),original,12));
        assertSame(original, RuledStripDividers.regularColumns(List.of(200,465,735,1000),original,12));
        assertSame(original, RuledStripDividers.regularColumns(List.of(200,400,600,800),original,12));
    }

    @Test public void requireMarginInkAndDoNotExtendThroughNoteheads() {
        int w=1120,h=142;
        var original = List.of(30,650,1050);
        byte[] gray = new byte[w*h], labels = new byte[gray.length];
        Arrays.fill(gray,(byte)249);
        for (int y=31;y<79;y++) for (int x=250;x<=1050;x+=200) gray[y*w+x]=(byte)225;
        assertSame(original,RuledStripDividers.repair(labels,gray,w,h,31,12,0,original));
        for (int y=79;y<115;y++) for (int x=250;x<=1050;x+=200) gray[y*w+x]=(byte)225;
        assertEquals(List.of(30,249,449,650,849,1050),RuledStripDividers.repair(labels,gray,w,h,31,12,0,original));
        for(int y=50;y<64;y++)labels[y*w+250]=2;
        assertSame(original,RuledStripDividers.repair(labels,gray,w,h,31,12,0,original));
    }

    @Test public void measuredTiltAllowsOnePixelOfDisplacementOnly() {
        var rules = new ArrayList<RuledStripDividers.Rule>();
        for (int x = 100; x <= 600; x += 100)
            rules.add(new RuledStripDividers.Rule(x, .04f, false, false));
        var bars = List.of(20,100,200,500,750);
        var rounded = new RuledStripDividers.Rule(310,.15f,false,false);
        assertTrue(RuledStripDividers.repeatedTilt(rules,bars,rounded,15));
        assertFalse(RuledStripDividers.repeatedTilt(rules,List.of(20,100,200,750),rounded,15));
        assertFalse(RuledStripDividers.repeatedTilt(rules,bars,
                new RuledStripDividers.Rule(310,.16f,false,false),25));
    }
}
