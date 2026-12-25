// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LongLedgerStripTest {
    private static final int W=900,H=160,G=14,TOP=80;
    private record Fixture(byte[] labels,byte[] ink,List<LongLedgerStrip.Stem> stems) {}

    private static Fixture fixture(int count) {
        byte[] labels=new byte[W*H],ink=new byte[W*H];Arrays.fill(ink,(byte)255);
        for(int i=0;i<5;i++) {
            int y=TOP+i*G;
            for(int x=12;x<W-12;x++) {ink[y*W+x]=0;labels[y*W+x]=OmrMeasurePostProcessor.STAFF;}
        }
        List<LongLedgerStrip.Stem> stems=new ArrayList<>();
        for(int i=0;i<count;i++) {
            int x=100+i*150,y=22;
            for(int v=y-6;v<=y+6;v++)for(int u=x-6;u<=x+8;u++)
                if(Math.pow((u-x-1)/7d,2)+Math.pow((v-y)/6d,2)<=1)ink[v*W+u]=0;
            for(int v=y;v<126;v++)for(int u=x-1;u<=x+1;u++) {ink[v*W+u]=0;labels[v*W+u]=OmrMeasurePostProcessor.STEM_OR_REST;}
            for(int rail=38;rail<=66;rail+=14)for(int v=rail-2;v<=rail+2;v++)
                for(int u=x-11;u<=x+11;u++)ink[v*W+u]=0;
            stems.add(new LongLedgerStrip.Stem(x-1,x+1,y+4,125));
        }
        return new Fixture(labels,ink,stems);
    }

    @Test public void recoversThreeIndependentUpperSpacesAndExplainsSmallRailIsland() {
        var f=fixture(3);
        var found=LongLedgerStrip.find(f.labels,f.ink,f.ink,W,H,TOP,G,f.stems);
        assertEquals(3,found.size());
        for(var head:found)assertEquals(15,head.step());
        var first=found.get(0);
        assertTrue(LongLedgerStrip.railFragment(f.ink,f.ink,W,first,102,108,50,54,28,105,52,G));
        assertFalse(LongLedgerStrip.railFragment(f.ink,f.ink,W,first,97,109,45,58,130,104,52,G));
    }

    @Test public void incompleteIndependentRailChainDoesNotAdmitAnIsolatedPair() {
        var f=fixture(2);
        assertTrue(LongLedgerStrip.find(f.labels,f.ink,f.ink,W,H,TOP,G,f.stems).isEmpty());
        var three=fixture(3);byte[] raw=three.ink.clone();
        for(int y=50;y<=54;y++) for(int x=100-11;x<=100+11;x++)
            if(Math.abs(x-100)>1)raw[y*W+x]=(byte)255;
        assertTrue(LongLedgerStrip.find(three.labels,three.ink,raw,W,H,TOP,G,three.stems).isEmpty());
    }

    @Test public void nearStaffRailRequiresMatchingReachAndRejectsIndependentLargeHead() {
        var f=fixture(3);
        for(int x=100;x<=400;x+=150) {
            for(int y=50;y<=68;y++)for(int u=x-11;u<=x+11;u++)if(Math.abs(u-x)>1)f.ink[y*W+u]=(byte)255;
            for(int rail:new int[]{56,75})for(int y=rail-2;y<=rail+2;y++)for(int u=x-11;u<=x+11;u++)f.ink[y*W+u]=0;
        }
        var found=LongLedgerStrip.find(f.labels,f.ink,f.ink,W,H,TOP,G,f.stems);
        assertEquals(3,found.size());var first=found.get(0);
        assertTrue(LongLedgerStrip.railFragment(f.ink,f.ink,W,first,100,111,73,80,90,107,75,G));
        byte[] altered=f.ink.clone();
        for(int y=73;y<=76;y++)for(int x=100-15;x<=100+15;x++)altered[y*W+x]=0;
        assertFalse(LongLedgerStrip.railFragment(f.ink,altered,W,first,100,111,73,80,90,107,75,G));
        assertFalse(LongLedgerStrip.railFragment(f.ink,f.ink,W,first,98,111,69,82,135,104,75,G));
    }

    @Test public void touchingLedgerStrokesRequireIndependentPressureValleys() {
        var f=fixture(3);
        for(int x=100;x<=400;x+=150) {
            for(int y=35;y<=67;y++)for(int u=x-11;u<=x+11;u++)if(Math.abs(u-x)>1)f.ink[y*W+u]=(byte)255;
            for(int y=37;y<=67;y++) {
                int strength=(y>=44&&y<=47 || y>=55&&y<=58)?110:0;
                for(int u=x-11;u<=x+11;u++)if(Math.abs(u-x)>1)f.ink[y*W+u]=(byte)strength;
            }
        }
        var found=LongLedgerStrip.find(f.labels,f.ink,f.ink,W,H,TOP,G,f.stems);
        assertEquals(3,found.size());
        for(var head:found)assertEquals(15,head.step());
        byte[] solid=f.ink.clone();
        for(int x=100;x<=400;x+=150)for(int y=37;y<=67;y++)for(int u=x-11;u<=x+11;u++)solid[y*W+u]=0;
        assertTrue(LongLedgerStrip.find(f.labels,f.ink,solid,W,H,TOP,G,f.stems).isEmpty());
    }
}
