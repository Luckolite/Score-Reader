// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Stemless fragments of directions can create an attack on an otherwise blank staff. */
final class StaffDirectionInk {
    private StaffDirectionInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size()<2 || staffs.size()>8 || page.notes().size()>1024 || g==null
                || w<1 || h<1 || g.length!=(long)w*h) return page;
        var remove=new BitSet();
        var notes=page.notes();
        for (int i=0; i<notes.size(); i++) {
            var n=notes.get(i);
            if (n.staffCount()!=staffs.size() || n.stemDirection()!=0 || n.beamCount()!=0 || n.augmentationDots()!=0
                    || n.articulations()!=0 || n.tiedFromPrevious() || (n.boundaryTies()&3)!=0
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || n.positionInMeasure()>.35f || page.clockContextSource().ownsNote(i)) continue;
            var bar=page.measures().get(n.measureIndex());
            float span=(bar.right()-bar.left())*w;
            float gap=staffs.get(n.staffIndex()).gap();
            if (!(gap>=10 && gap<=36 && span>=8*gap) || (1-n.positionInMeasure())*span<5*gap) continue;
            if (notes.stream().anyMatch(p -> p.measureIndex()==n.measureIndex() && p.staffIndex()==n.staffIndex()
                    && (p.stemDirection()!=0 || p.beamCount()!=0 || p.positionInMeasure()>.35f))) continue;
            int x=Math.round(bar.left()*w+n.positionInMeasure()*span), y=Math.round(n.pageY()*h);
            // High boundary bits only indicate potential exits. At least five spaces of blank staff remain here.
            if (n.staffStep()>=9 && n.unbeamedDurationBeats()==1 && word(g,w,h,x,y,gap)) remove.set(i);
            if (n.staffStep()>=-1 && n.staffStep()<=1 && n.unbeamedDurationBeats()==4 && n.boundaryTies()==0
                    && page.dynamicChanges().stream().anyMatch(d -> d.measureIndex()==n.measureIndex()
                            && d.staffIndex()==n.staffIndex() && d.direction()==0 && d.decibels()<0
                            && Math.abs(n.positionInMeasure()-d.positionInMeasure())*span<3*gap)
                    && descender(g,w,h,x,y,gap)) remove.set(i);
        }
        if (remove.isEmpty()) return page;
        var fixed=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        for (int i=0; i<notes.size(); i++) if (!remove.get(i)) {
            fixed.add(notes.get(i));
            owners.add(i);
        }
        return page.withNotes(fixed,owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(remove));
    }

    static boolean word(byte[] g,int w,int h,int x,int y,float gap) {
        int left=Math.round(x-2.8f*gap), right=Math.round(x+5*gap);
        int top=Math.round(y-2*gap), bottom=Math.round(y+.8f*gap);
        if (left<0 || top<0 || right>=w || bottom>=h) return false;
        int[] letters={0,0,0};
        new PrintedInkComponents().scan(g,w,left,top,right,bottom,165,(l,t,r,b,n) -> {
            if (l<=left || t<=top || r>=right || b>=bottom || b-t<.65f*gap || b-t>1.9f*gap
                    || r-l<.30f*gap || r-l>1.9f*gap || b<y || b>y+.79f*gap) return true;
            if (l<=x && r>x && t<=y && b>y) letters[0]++;
            if (l>x) letters[1]++;
            if (r<x) letters[2]++;
            return true;
        });
        return letters[0]==1 && letters[1]+letters[2]>=3;
    }

    static boolean descender(byte[] g,int w,int h,int x,int y,float gap) {
        if (x<2*gap || x+gap>=w || y<0 || y+2.5f*gap>=h) return false;
        int first=-1, last=-1;
        for (int v=y+Math.round(1.4f*gap);v<=y+1.94f*gap;v++) {
            int lo=w, hi=-1;
            for (int u=x-Math.round(1.7f*gap);u<=x+.25f*gap;u++) {
                if ((g[v*w+u]&255)<165) {
                    lo=Math.min(lo,u);
                    hi=u;
                }
            }
            if (hi-lo<.18f*gap || hi-lo>.52f*gap || hi>x-.4f*gap) return false;
            if (first<0) first=lo;
            last=lo;
        }
        return first-last>=.09f*gap && first-last<.42f*gap;
    }
}
