// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Disambiguate hollow spaces at barlines and short secondary beams at a cadence. */
final class EdgeHeadInk {
    private EdgeHeadInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        if (staffs.size()!=2 || notes.size()>1024 || g==null || g.length!=(long)w*h) return score;
        ArrayList<ScoreNoteEvent> fixed = null;
        var changed=new java.util.HashSet<Integer>();
        for (int i=0; i<notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount()!=2 || n.stemDirection()!=1 || n.augmentationDots()!=0
                    || n.tiedFromPrevious() || n.boundaryTies()!=0 || n.crossStaffBeam()
                    || n.tupletDivisor()!=1 || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            var bar = score.measures().get(n.measureIndex());
            float gap = staffs.get(n.staffIndex()).gap(), span = (bar.right()-bar.left())*w;
            if (!(gap>=12 && gap<=40)) continue;
            float offset = n.positionInMeasure()*span;
            boolean hollow = n.beamCount()==0 && n.unbeamedDurationBeats()==2
                    && n.measureIndex()>0 && offset<.4f*gap;
            if (!hollow && !(n.beamCount()==2 && span-offset<3.5f*gap)) continue;
            int x = Math.round(bar.left()*w+offset), y = Math.round(n.pageY()*h);
            if (x<gap || y<gap || x+gap>=w || y+gap>=h) continue;
            if (hollow ? !blank(g,w,x,y,gap) : !hook(g,w,x,y,gap)) continue;
            int target = -1, group = 0;
            boolean dotted = false;
            for (int j=0; j<notes.size(); j++) {
                var p = notes.get(j);
                if (p.measureIndex()!=n.measureIndex() || p.staffIndex()!=n.staffIndex()
                        || p.stemDirection()!=-1 || p.beamCount()!=n.beamCount()/2) continue;
                float dx = (p.positionInMeasure()-n.positionInMeasure())*span/gap;
                if (!hollow && dx<-.9f && dx>=-4 && p.augmentationDots()==1) dotted = true;
                if (dx<.85f || dx>1.7f || p.augmentationDots()!=0
                        || p.staffStep()<n.staffStep()+2 || p.crossStaffBeam()) continue;
                if (!hollow && (p.staffStep()-n.staffStep()<4 || p.staffStep()-n.staffStep()>7)) continue;
                target=j;
                group++;
            }
            if (hollow ? group<2 : group!=1 || !dotted) continue;
            if (fixed==null) fixed=new ArrayList<>(notes);
            fixed.set(i,null);
            if (!hollow) {
                changed.add(target);
                fixed.set(target,notes.get(target).withBeamCount(2));
            }
        }
        if (fixed==null) return score;
        var keep = new ArrayList<Integer>();
        for (int i=0; i<fixed.size(); i++) if (fixed.get(i)!=null) keep.add(i);
        fixed.removeIf(java.util.Objects::isNull);
        return score.withNotes(fixed,keep).withClockContextSource(score.clockContextSource().withoutNoteObservations(changed).afterNoteInsertions(keep));
    }

    private static boolean blank(byte[] g,int w,int x,int y,float gap) {
        // A genuine half head has ink above or below its centre even in a space.
        int r=Math.round(.35f*gap);
        for (int j=-r; j<=r; j++) for (int i=-r; i<=r; i++)
            if ((g[(y+j)*w+x+i]&255)<145) return false;
        int left=0,right=0;
        for (int i=r+1; i<.85f*gap; i++) {
            int a=0,b=0;
            for (int j=-r; j<=r; j++) {
                if ((g[(y+j)*w+x-i]&255)<145) a++;
                if ((g[(y+j)*w+x+i]&255)<145) b++;
            }
            left=Math.max(left,a);
            right=Math.max(right,b);
        }
        return Math.min(left,right)>=2*r;
    }

    private static boolean hook(byte[] g,int w,int x,int y,float gap) {
        // The second beam ends abruptly to the left. The first beam continues.
        for (int i=-6; i<=6; i++) {
            int col=x+Math.round(i*gap/10);
            int dark=0;
            for (int j=-3; j<=1; j++) if ((g[(y+Math.round(j*gap/10))*w+col]&255)<145) dark++;
            if (i<=-5 && dark>1 || i>=-2 && dark<3) return false;
            if ((g[(y+Math.round((.58f-i*.02f)*gap))*w+col]&255)>=145) return false;
        }
        return true;
    }
}
