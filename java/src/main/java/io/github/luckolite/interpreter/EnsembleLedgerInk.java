// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.stream.IntStream;

/** A thick ledger rule shifts the centroid of an adjacent head toward the staff. */
final class EnsembleLedgerInk {
    private EnsembleLedgerInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page,byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staff) {
        var notes=page.notes();
        if (staff.size()<3 || staff.size()>8 || notes.size()>1024 || g==null || w<1 || h<1
                || g.length!=(long)w*h) return page;
        var candidates=new BitSet();
        int[] count=new int[staff.size()];
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            int step=n.staffStep();
            int distance=step>8 ? step-8 : -step;
            if (distance<2 || distance>4 || n.staffCount()!=staff.size() || n.stemDirection()==0
                    || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.boundaryTies()!=0
                    || n.tiedFromPrevious() || n.crossStaffBeam() || page.clockContextSource().ownsNote(i)) continue;
            var bar=page.measures().get(n.measureIndex());
            int r=Math.round(staff.get(n.staffIndex()).gap());
            int x=Math.round(w*(bar.left()+n.positionInMeasure()*(bar.right()-bar.left())));
            int y=Math.round(n.pageY()*h);
            if (r<12 || r>30 || x<r || x+r>=w || y<1.3f*r || y+1.3f*r>=h) continue;
            int inward=step>8 ? 1 : -1;
            int center=rows(g,w,x,y,r,inward,-.25f,.25f);
            boolean shift=distance==3
                    ? center>=.18f*r && rows(g,w,x,y,r,inward,.63f,1.18f)>=.18f*r
                    : center==0 && rows(g,w,x,y,r,inward,.35f,.75f)>=.18f*r;
            if (!shift) continue;
            candidates.set(i);
            count[n.staffIndex()]++;
        }
        ArrayList<ScoreNoteEvent> fixed=null;
        for (int i=candidates.nextSetBit(0);i>=0;i=candidates.nextSetBit(i+1)) {
            var n=notes.get(i);
            if (count[n.staffIndex()]<2) continue;
            if (fixed==null) fixed=new ArrayList<>(notes);
            fixed.set(i,n.withStaffStep(n.staffStep()+(n.staffStep()>8 ? 1 : -1)));
        }
        if (fixed==null) return page;
        return page.withNotes(fixed,IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    private static int rows(byte[] g,int w,int x,int y,int r,int inward,float from,float to) {
        int hits=0;
        for (int v=Math.round(from*r);v<=Math.round(to*r);v++) {
            int dark=0;
            int row=(y+inward*v)*w;
            for (int u=x-r;u<=x+r;u++) if ((g[row+u]&255)<160) dark++;
            if (dark>=1.75f*r) hits++;
        }
        return hits;
    }
}
