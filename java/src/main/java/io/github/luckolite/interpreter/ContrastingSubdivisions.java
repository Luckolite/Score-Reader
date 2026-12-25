// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** A printed triplet of sixteenths and four thirty-seconds both occupy an eighth. */
final class ContrastingSubdivisions {
    private ContrastingSubdivisions() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes=score.notes();
        if (staffs.size()!=1 || gray==null || gray.length!=(long)w*h || w<2L*h
                || notes.size()<9 || notes.size()>100 || !score.meterChanges().isEmpty()
                || !score.clockContextSource().meters().isEmpty() || score.openingPickup()
                || !score.multiRestGroups().isEmpty() || !score.rests().isEmpty()
                || notes.stream().anyMatch(n -> n.staffCount()!=1 || n.tupletDivisor()!=1
                        || n.augmentationDots()!=0 || n.crossStaffBeam() || n.leadingRestBeats()!=0
                        || n.followingRestBeats()!=0 || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL)) return score;
        float gap=staffs.get(0).gap();
        if (!(gap>=12 && gap<=40)) return score;
        var edited=new ArrayList<>(notes);
        var keep=new ArrayList<Integer>();
        for (var group : score.beamSource().resolve().groups()) {
            if (group.source().tupletMark()!=null || !group.source().hooks().isEmpty()) return score;
            int bar=-1;
            for (var col : group.columns()) {
                if (!col.usable() || col.owners().size()!=1) return score;
                for (int id : col.owners()) {
                    var n=notes.get(id);
                    if (bar>=0 && n.measureIndex()!=bar || n.beamCount()<1) return score;
                    bar=n.measureIndex();
                }
            }
        }
        int groups=0;
        for (int m=0;m<score.measures().size();m++) {
            var bar=score.measures().get(m);
            var ids=new ArrayList<Integer>();
            for (int i=0;i<notes.size();i++) if (notes.get(i).measureIndex()==m) ids.add(i);
            if (bar.cadenceQuarterBeats()!=0) return score;
            if (ids.size()==1 && m==score.measures().size()-1 && quarter(notes.get(ids.get(0)))) continue;
            if (ids.size()!=4 && ids.size()!=5) return score;
            if (quarter(notes.get(ids.get(0)))) ids.remove(0);
            else if (quarter(notes.get(ids.get(ids.size()-1)))) ids.remove(ids.size()-1);
            else return score;
            int size=ids.size();
            int[] x=new int[size],y=new int[size];
            for (int j=0;j<size;j++) {
                int i=ids.get(j);
                var n=notes.get(i);
                if (n.beamCount()==0 || n.beamCount()>3 || n.stemDirection()>0 || score.clockContextSource().ownsNote(i))
                    return score;
                x[j]=Math.round((bar.left()+(bar.right()-bar.left())*n.positionInMeasure())*w);
                y[j]=Math.round(n.pageY()*h);
                if (j>0 && (x[j]-x[j-1]<gap || x[j]-x[j-1]>3.5*gap)) return score;
                if (j>=2 && Math.abs(x[j]-2*x[j-1]+x[j-2])>.25*gap) return score;
            }
            if (size==3 && !three(gray,w,h,x[1],y[1],gap)) return score;
            if (!rails(gray,w,h,x,y,gap)) return score;
            groups|=size==3?1:2;
            for (int i:ids) {
                var n=notes.get(i).withBeamAndStem(size-1,-1,0);
                edited.set(i,size==3?n.withTupletRatio(3,2):n);
            }
        }
        if (groups!=3) return score;
        for (int i=0;i<notes.size();i++) keep.add(i);
        return score.withNotes(edited,keep).withClockContextSource(score.clockContextSource())
                .withMeterChanges(List.of(new ScoreMeterChange(0,3,8)));
    }

    private static boolean quarter(ScoreNoteEvent n) {
        return n.beamCount()==0 && n.unbeamedDurationBeats()==1;
    }

    private static boolean three(byte[] g,int w,int h,int cx,int cy,float gap) {
        int left=Math.round(cx-gap),right=Math.round(cx+gap);
        int top=Math.round(cy-2.85f*gap),bottom=Math.round(cy-1.25f*gap);
        if (left<0 || right>=w || top<0 || bottom>=h) return false;
        int l=right,r=left,t=bottom,b=top;
        for (int y=top;y<=bottom;y++) for (int x=left;x<=right;x++) if ((g[y*w+x]&255)<130) {
            l=Math.min(l,x);t=Math.min(t,y);r=Math.max(r,x);b=Math.max(b,y);
        }
        return l>left && r<right && t>top && b<bottom && b-t>.7*gap && r-l>.4*gap
                && TupletNumeralShapes.looksLikeThree(g,w,l,t,r-l+1,b-t+1);
    }

    // Average the rail profile away from the shafts. Count broad strokes
    // at one staff space intervals with clear channels between them.
    private static boolean rails(byte[] g,int w,int h,int[] x,int[] y,float gap) {
        int last=x.length-1, left=x[0]-Math.round(.45f*gap), dx=x[last]-x[0];
        if (left<0 || x[last]>=w) return false;
        int r=Math.round(gap*.3f);
        for (int tilt=-Math.round(.6f*dx);tilt<=.6*dx;tilt+=Math.max(1,Math.round(gap*.12f))) {
            int first=-1,previous=-1,run=0,bands=0;
            for (int v=y[0]+r;v<=y[0]+5*gap;v++) {
                int hits=0,total=0;
                if (v+tilt>=0 && v+tilt<h && v<h && v>=0 && v+tilt>y[last]+r) {
                    for (int j=0;j<last;j++) for (int u=x[j]-x[0]+r;u<=x[j+1]-x[0]-r;u+=2) {
                        int row=v+Math.round((float)u*tilt/dx);
                        if ((g[row*w+left+u]&255)<130) hits++;
                        total++;
                    }
                }
                if (hits>.86*total) run++;
                else {
                    if (run>=.25*gap) {
                        if (run>.73*gap || bands>0 && (v-previous<.78*gap || v-previous>1.22*gap)) {
                            bands=-1;
                            break;
                        }
                        if (bands==0) first=v-run;
                        previous=v;
                        bands++;
                    }
                    run=0;
                }
            }
            if (bands==last && first>y[0]+.8*gap && first+tilt>y[last]+.8*gap) return true;
        }
        return false;
    }
}
