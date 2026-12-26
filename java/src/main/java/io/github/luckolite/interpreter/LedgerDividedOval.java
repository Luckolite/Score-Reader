// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** A horizontal ledger can divide a large open oval into two false note bodies.
 * Look for enclosed paper on both sides and a single plain descending shaft. */
final class LedgerDividedOval {
    private LedgerDividedOval() {}

    static ScriptRailGroups.Head find(ScriptRailGroups.Reader source, ScriptRailGroups.Reader prepared,
            int left, int right) {
        var ink=source.ink();
        float gap=ink.gap();
        int min=right,max=left,first=ink.h(),last=-1;
        for (int y=Math.round(source.top()-1.32f*gap);y<=source.top()-.68f*gap;y++) {
            int x=left;
            while (x<right) {
                if (!ink.dark(x,y,135)) {x++;continue;}
                int start=x;
                while (x<right && ink.dark(x,y,135)) x++;
                if (x-start<2.5f*gap || x-start>5.5f*gap) continue;
                for (int at=start+ink.dx(.8);at<x-ink.dx(.8);at++) {
                    if (ink.stem(at,y)<gap || prepared.ink().stem(at,y)<gap
                            || !HollowLedgerCenter.straddlesShadedStaffRule(ink.gray(),ink.w(),ink.h(),at,y,gap)) continue;
                    min=Math.min(min,at);
                    max=Math.max(max,at);
                    first=Math.min(first,y);
                    last=Math.max(last,y);
                }
            }
        }
        if (last<0 || max-min>.85f*gap || last-first>.5f*gap) return null;
        int x=(min+max+1)/2,y=(first+last+1)/2;
        if (!HollowLedgerCenter.straddlesShadedStaffRule(ink.gray(),ink.w(),ink.h(),x,y,gap)
                || !singleOutline(ink,x,y) || !singleOutline(prepared.ink(),x,y)
                || !plainShaft(ink,x,y) || !exposedRule(prepared.ink(),x,y)) return null;
        return new ScriptRailGroups.Head(x,y,x+ink.dx(.65),1);
    }

    // A pair of stacked hollow notes narrows at the ledger, then
    // expands again. A single ellipse tapers away on both sides.
    private static boolean singleOutline(LoopedDownFlags.Ink ink,int x,int y) {
        int r=ink.dx(1.1);
        float separation=0;
        for (int sign:new int[]{-1,1}) {
            int narrowest=2*r+1;
            for (int d=ink.dx(.18);d<=ink.dx(.57);d++) {
                int row=y+sign*d,l=x-r,h=x+r;
                while (l<=h && !ink.dark(l,row,135)) l++;
                while (h>=l && !ink.dark(h,row,135)) h--;
                int width=h-l+1;
                if (width<1.22f*ink.gap() || width>narrowest+ink.dx(.1)) return false;
                narrowest=Math.min(narrowest,width);
            }
            // Adjacent spaces are a full gap apart. The two halves
            // of one opening lie closer even under a thick rule.
            int area=0,moment=0,half=ink.dx(.41);
            for (int d=1;d<=ink.dx(.72);d++) {
                int count=2*half+1-ink.band(y+sign*d,x-half,x+half,151);
                area+=count;
                moment+=d*count;
            }
            if (area<4) return false;
            separation+=moment/(float)area;
        }
        return separation<.88f*ink.gap();
    }

    static boolean exposedRule(LoopedDownFlags.Ink ink,int x,int y) {
        int d=ink.dx(1.05);
        for (int row=y-ink.dx(.21);row<=y+ink.dx(.21);row++)
            if (ink.band(row,x-d,x+d,135)>=1.7f*ink.gap()) return true;
        return false;
    }

    // A thin trace must continue through the staff without a returning flag,
    // a broad beam, or a second shaft on either side.
    static boolean plainShaft(LoopedDownFlags.Ink ink,int x,int y) {
        int support=0,broad=0;
        for (int v=y+ink.dx(1.24);v<=y+ink.dx(4.1);v++) {
            int n=ink.band(v,x-ink.dx(.17),x+ink.dx(1),171);
            if (n>0) support++;
            if (n>.5f*ink.gap() || ink.band(v,x-ink.dx(1.46),x-ink.dx(.22),134)>0
                    || ink.band(v,x+ink.dx(1.05),x+ink.dx(1.83),134)>0) broad++;
        }
        return support>=1.83f*ink.gap() && broad<.6f*ink.gap();
    }
    // The top line can cross an oversized open head. Match its two
    // enclosed paper regions, wider outline and single continuing stem.
    static boolean topHalf(LoopedDownFlags.Ink raw,LoopedDownFlags.Ink gray,int x,int line) {
        float g=raw.gap();
        for (int a=x-raw.dx(.3);a<=x+raw.dx(.3);a++) {
            if (!singleOutline(raw,a,line) || !singleOutline(gray,a,line)
                    || !plainShaft(raw,a,line) || gray.stem(a,line)<g) continue;
            if (HollowLedgerCenter.straddlesShadedStaffRule(raw.gray(),raw.w(),raw.h(),a,line,1.12f*g)
                    && HollowLedgerCenter.straddlesShadedStaffRule(gray.gray(),gray.w(),gray.h(),a,line,1.12f*g)) return true;
        }
        return false;
    }
}
