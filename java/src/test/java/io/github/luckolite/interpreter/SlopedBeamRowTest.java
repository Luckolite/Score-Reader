// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SlopedBeamRowTest {
    private static final int W = 600, H = 220;
    private static byte[] paper() {
        byte[] ink = new byte[W*H];
        Arrays.fill(ink,(byte)255);
        for (int y=60;y<=140;y+=20) for (int x=40;x<560;x++) ink[y*W+x]=0;
        return ink;
    }
    private static void rect(byte[] ink,int left,int top,int right,int bottom){
        for(int y=top;y<=bottom;y++)Arrays.fill(ink,y*W+left,y*W+right+1,(byte)0);
    }
    private static SlopedBeamRow.Ink plane(byte[] ink){
        return new SlopedBeamRow.Ink(ink,W,H,new IsolatedStaffFrame.Frame(60,140,0,List.of(40,560)));
    }
    @Test public void twoIndependentlyVisibleLedgerStrokesCountBelowTheHead(){
        byte[] ink=paper();
        rect(ink,285,157,315,160);
        rect(ink,285,171,315,174);
        rect(ink,292,183,308,195);
        var p=plane(ink);
        assertEquals(-5,p.step(new SlopedBeamRow.Head(300,189,310,1)));
        assertEquals(-1,p.step(new SlopedBeamRow.Head(400,151,410,1)));
    }
    @Test public void narrowStaffRulesAreNotBeamRails(){
        byte[] ink=paper();
        var a=new SlopedBeamRow.Head(220,140,230,1);
        var b=new SlopedBeamRow.Head(270,140,280,1);
        assertEquals(0,plane(ink).bridge(a,b));
        rect(ink,230,69,280,74);
        assertEquals(1,plane(ink).bridge(a,b));
        rect(ink,230,84,280,89);
        assertEquals(2,plane(ink).bridge(a,b));
    }
    @Test public void compactDotRequiresClearSideAndUpperSpace(){
        byte[] ink=paper();
        var head=new SlopedBeamRow.Head(200,140,210,1);
        assertFalse(plane(ink).dotted(head));
        rect(ink,222,127,227,132);
        assertTrue(plane(ink).dotted(head));
        rect(ink,214,120,236,133);
        assertFalse(plane(ink).dotted(head));
    }
}
