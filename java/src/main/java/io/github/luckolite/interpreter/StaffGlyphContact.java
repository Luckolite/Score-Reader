// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Tiny head predictions can sit inside an inline sign or an opening meter numeral. */
final class StaffGlyphContact {
    private StaffGlyphContact() {}

    static boolean alias(byte[] labels,int w,int h,int area,float cx,float cy,MeasureRegion first,
            List<PlayingTechniqueDetector.Staff> rows) {
        if (rows.size()!=2 || area<1 || labels==null || w<=0 || h<=0 || labels.length!=(long)w*h) return false;
        for (var s:rows) {
            float g=s.gap();
            if (!(g>10 && g<32 && area<.6f*g*g && cy>s.top()-g && cy<s.bottom()+g)) continue;
            int x=Math.round(cx),y=Math.round(cy),r=Math.round(g);
            if (x<r || x+r>=w || y<r || y+r>=h) continue;
            int core=Math.round(.37f*g);
            // Ink assigned to the sign must cross the head itself. A full
            // neighboring accidental alone is insufficient.
            if (area<.29f*g*g && around(labels,w,x,y,core,OmrMeasurePostProcessor.CLEF_OR_KEY)>.12f*g*g
                    && around(labels,w,x,y,core,OmrMeasurePostProcessor.STEM_OR_REST)<.035f*g*g
                    && around(labels,w,x,y,r,OmrMeasurePostProcessor.CLEF_OR_KEY)>.53f*g*g
                    && !beforeChord(labels,w,h,x,y,r))
                return true;
            if (cx<first.left()*w || cx-first.left()*w>2*g || cy<s.top()+2.5f*g || cy>s.bottom()) continue;
            if (around(labels,w,x,y,core,OmrMeasurePostProcessor.SYMBOL)<.12f*g*g
                    || around(labels,w,x,y,core,OmrMeasurePostProcessor.STEM_OR_REST)>.035f*g*g) continue;
            // Require two matching rows of stacked header ink.
            boolean both=true;
            for (var other:rows) {
                int v=Math.round(other.top()+3*other.gap());
                if (v<3*r || v+r>=h || around(labels,w,x,v,r,OmrMeasurePostProcessor.SYMBOL)<.85f*g*g
                        || around(labels,w,x,v-2*r,r,OmrMeasurePostProcessor.SYMBOL)<.85f*g*g) both=false;
            }
            if(both)return true;
        }
        return false;
    }

    // In a packed chord, removing a fragment can give its sharp to the
    // wrong pitch. Keep those candidates for the chord resolver.
    private static boolean beforeChord(byte[] labels, int w, int h, int x, int y, int r) {
        int count = 0;
        int stop = Math.min(w, x + 3*r), bottom = Math.min(h, y + 2*r);
        for (int v = Math.max(0, y - 2*r); v < bottom; v++)
            for (int u = x + r; u < stop; u++)
                if (labels[v*w+u] == OmrMeasurePostProcessor.NOTEHEAD && ++count > 1.75f*r*r)
                    return true;
        return false;
    }

    private static int around(byte[] labels,int w,int x,int y,int r,byte key) {
        int count=0;
        for(int v=y-r;v<=y+r;v++)for(int u=x-r;u<=x+r;u++)if(labels[v*w+u]==key)count++;
        return count;
    }
}
