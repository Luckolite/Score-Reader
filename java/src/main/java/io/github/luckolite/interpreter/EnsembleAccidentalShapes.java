// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Separate a flat bowl from a neighboring head or from the second upright of a natural. */
final class EnsembleAccidentalShapes {
    private EnsembleAccidentalShapes() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page,byte[] labels,byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes=page.notes();
        if (staffs.size()<3 || staffs.size()>8 || notes.size()>1024 || labels==null || g==null
                || w<1 || h<1 || g.length!=(long)w*h || labels.length!=g.length) return page;
        var fixed=new ArrayList<>(notes);
        var drop=new BitSet();
        boolean changed=false;
        int matchingHands=0;
        for (int i=0; i<notes.size(); i++) {
            var n=notes.get(i);
            if (n.staffCount()!=staffs.size() || n.stemDirection()==0 || n.tiedFromPrevious() || n.boundaryTies()!=0
                    || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                    || n.writtenAccidental()!=-1 && n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || page.clockContextSource().ownsNote(i)) continue;
            var bar=page.measures().get(n.measureIndex());
            int r=Math.round(staffs.get(n.staffIndex()).gap());
            float width=(bar.right()-bar.left())*w;
            int x=Math.round(bar.left()*w+n.positionInMeasure()*width), y=Math.round(n.pageY()*h);
            if (r<12 || r>30 || x<3*r || x>=w || y<2*r || y+2*r>=h) continue;
            int sign=shape(labels,g,w,x,y,r);
            if (sign==ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            if (sign==ScoreNoteEvent.ACCIDENTAL_FLAT && sign==n.writtenAccidental())
                matchingHands |= 1<<n.staffIndex();
            if (sign!=n.writtenAccidental()) {
                fixed.set(i,n.withWrittenAccidental(sign));
                changed=true;
            }
            if (sign!=ScoreNoteEvent.ACCIDENTAL_FLAT) continue;
            for (int j=0;j<notes.size();j++) {
                var p=notes.get(j);
                if (i==j || p.staffIndex()!=n.staffIndex() || p.measureIndex()!=n.measureIndex()
                        || p.tiedFromPrevious() || p.staffCount()!=n.staffCount() || page.clockContextSource().ownsNote(j)) continue;
                float dx=(n.positionInMeasure()-p.positionInMeasure())*width;
                if (p.staffStep()==n.staffStep() && p.stemDirection()==0 && dx>.94f*r && dx<1.6f*r
                        && p.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY && p.boundaryTies()==0
                        && p.augmentationDots()==0 && p.articulations()==0) drop.set(j);
                if (p.staffStep()==n.staffStep()+2 && p.stemDirection()==n.stemDirection() && Math.abs(dx)<.2f*r
                        && p.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FLAT && p.pageY()*h>=2*r && p.pageY()*h+2*r<h
                        && shape(labels,g,w,x,Math.round(p.pageY()*h),r)==ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                    fixed.set(j,p.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
                    changed=true;
                }
            }
        }
        // Validate against independent flat readings in the same print before
        // trusting partial bowls or correcting a natural.
        if (Integer.bitCount(matchingHands)<2 || (!changed && drop.isEmpty())) return page;
        var owners=new ArrayList<Integer>();
        var result=new ArrayList<ScoreNoteEvent>();
        for (int i=0;i<fixed.size();i++) if (!drop.get(i)) {
            owners.add(i);
            result.add(fixed.get(i));
        }
        return page.withNotes(result,owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(drop));
    }

    private static int shape(byte[] labels,byte[] g,int w,int x,int y,int r) {
        int from=x-Math.round(2.4f*r),to=x-Math.round(.85f*r),support=0;
        for (int v=y-r;v<=y+.75f*r;v++)
            for (int u=from;u<to;u++) if (labels[v*w+u]==OmrMeasurePostProcessor.CLEF_OR_KEY) support++;
        if (support<.28f*r*r) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        int total=0,members=0;
        for (int u=from;u<=x-1.4f*r;u++) {
            int gaps=0;
            for (int v=y-Math.round(1.55f*r);v<y+r/2;v++) if ((g[v*w+u]&255)>=165) gaps++;
            if (gaps<=1) {total+=u; members++;}
        }
        if (members<2 || members>.65f*r) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        int spine=Math.round(total/(float)members),solid=0,bowl=0,vertical=0;
        for (int u=spine+Math.round(.32f*r);u<=spine+.76f*r;u++) {
            int gaps=0;
            for (int v=y-Math.round(.38f*r);v<=y+1.25f*r;v++) {
                if ((g[v*w+u]&255)>=165) gaps++;
                else if (v<=y+.1f*r) solid++;
                if (v<=y+.5f*r && labels[v*w+u]==OmrMeasurePostProcessor.CLEF_OR_KEY) bowl++;
            }
            if (gaps==0) vertical++;
        }
        if (solid<.15f*r*r || bowl<.05f*r*r) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        if (vertical>=2 && support>.95f*r*r) return ScoreNoteEvent.ACCIDENTAL_NATURAL;
        return vertical==0 ? ScoreNoteEvent.ACCIDENTAL_FLAT : ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }
}
