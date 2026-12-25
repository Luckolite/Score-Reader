// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Wide open heads in older engravings can have nearly vertical end strokes. */
final class WideHalfHeads {
    private WideHalfHeads() {}

    record Head(int x,int y,int sign) {}
    private record Ink(byte[] g,int w,int h,float gap) {
        int shaft(int x,int y,int sign) {
            int length=Math.round(1.75f*gap);
            if (x<2 || x+2>=w || y<2.65*gap || y+2.65*gap>=h) return 0;
            int hits=0;
            for (int j=0;j<length;j++) {
                int v=y-sign*(j+Math.round(.55f*gap)), k=v*w+x;
                if ((g[k]&255)<140 || (g[k+1]&255)<140 || (g[k-1]&255)<140) hits++;
            }
            return hits;
        }

        boolean bare(int x,int y) {
            if (x<gap || x+2*gap>=w || y<4*gap || y+3*gap>=h) return false;
            int strength=0;
            for (int u=x+Math.round(.2f*gap); u<x+.67*gap; u++) strength=Math.max(strength,shaft(u,y,1));
            if (strength<1.38*gap) return false;
            // Thin staff rules may cross the shaft, but no substantial
            // flag branch may leave it anywhere above the head.
            int run=0;
            for (int v=y-Math.round(3.9f*gap);v<y-gap;v++) {
                int hits=0;
                for (int u=x+Math.round(.72f*gap);u<x+1.68*gap;u++) if ((g[v*w+u]&255)<145) hits++;
                run=hits>.27*gap?run+1:0;
                if (run>=.25*gap) return false;
            }
            return true;
        }

        Head half(int x,int y) {
            if (x<3*gap || x+3*gap>=w || y<2.65*gap || y+2.65*gap>=h) return null;
            Head best=null;
            int max=0;
            for (int sign:new int[]{-1,1}) for (int u=Math.round(x-1.7f*gap);u<=x+1.7*gap;u++) {
                int hits=shaft(u,y,sign);
                if (hits<1.34*gap) continue;
                int cx=u-sign*Math.round(.92f*gap);
                if (Math.abs(cx-x)>.96*gap) continue;
                for (int cy=y-Math.round(.55f*gap);cy<=y+.5*gap;cy++) {
                    int wide=Math.round(.56f*gap), stripe=Math.round(.11f*gap);
                    int top=0,bottom=0,center=0;
                    for (int i=-wide;i<=wide;i++) for (int k=-stripe;k<=stripe;k++) {
                        int pos=(cy+k)*w+cx+i;
                        int offset=Math.round(.53f*gap)*w;
                        if ((g[pos-offset]&255)<130) top++;
                        if ((g[pos+offset]&255)<130) bottom++;
                        if ((g[pos]&255)<130) center++;
                    }
                    int area=(2*stripe+1)*(2*wide+1);
                    if (top<.46*area || bottom<.46*area || center>.56*area) continue;
                    int quality=top+bottom-center+hits;
                    if (quality>max) {
                        best=new Head(cx,cy,sign);
                        max=quality;
                    }
                }
            }
            return best;
        }
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score,byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size()!=1 || g==null || g.length!=(long)w*h || w<2L*h || score.notes().size()>128
                || score.measures().size()>24 || score.openingPickup() || !score.beamSource().groups().isEmpty()
                || score.meterChanges().stream().anyMatch(m->m.quarterBeats()!=4)
                || score.notes().stream().anyMatch(n->n.staffCount()!=1 || n.tupletDivisor()!=1 || n.augmentationDots()!=0))
            return score;
        float gap=staffs.get(0).gap();
        if (!(gap>=11 && gap<=32)) return score;
        var ink=new Ink(g,w,h,gap);
        var notes=score.notes();
        if (notes.stream().filter(n->n.unbeamedDurationBeats()==4).count()<2) return score;
        var edited=new ArrayList<>(notes);
        var drop=new BitSet();
        int pairs=0;
        for (int m=0;m<score.measures().size();m++) {
            var bar=score.measures().get(m);
            if (bar.cadenceQuarterBeats()!=0) return score;
            var ids=new ArrayList<Integer>();
            for (int i=0;i<notes.size();i++) if (notes.get(i).measureIndex()==m) ids.add(i);
            if (ids.isEmpty()) continue;
            for (var r:score.rests()) if (r.measureIndex()==m) return score;
            var shapes=new ArrayList<Head>();
            var unique=new ArrayList<Integer>();
            int anchor=-1, beam=-1;
            float prev=-1;
            for (int i:ids) {
                var n=notes.get(i);
                if (n.tiedFromPrevious() || n.boundaryTies()!=0 || n.articulations()!=0 || n.crossStaffBeam()
                        || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0 || score.clockContextSource().ownsNote(i))
                    return score;
                int x=Math.round(w*(bar.left()+(bar.right()-bar.left())*n.positionInMeasure()));
                int y=Math.round(h*n.pageY());
                if (ids.size()==4) {
                    if (n.stemDirection()!=1 || n.beamCount()>1 || n.unbeamedDurationBeats()>1
                            || n.staffStep()!=notes.get(ids.get(0)).staffStep() || !ink.bare(x,y)) return score;
                    if (prev>=0 && Math.abs(n.positionInMeasure()-prev-.25)>.07) return score;
                    if (n.beamCount()==1) {
                        if (beam>=0) return score;
                        beam=i;
                    }
                    prev=n.positionInMeasure();
                    continue;
                }
                if (ids.size()<2 || ids.size()>3 || n.unbeamedDurationBeats()<2) return score;
                var head=ink.half(x,y);
                if (head==null) return score;
                if (n.unbeamedDurationBeats()==2 && n.stemDirection()==head.sign) anchor=i;
                if (!shapes.isEmpty()) {
                    var prior=shapes.get(shapes.size()-1);
                    if (head.sign==prior.sign && Math.abs(head.x-prior.x)<.25*gap && Math.abs(head.y-prior.y)<.25*gap) {
                        if (n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.unbeamedDurationBeats()!=4)
                            return score;
                        drop.set(i);
                        continue;
                    }
                }
                shapes.add(head);
                unique.add(i);
            }
            if (ids.size()==4) {
                if (beam>=0) edited.set(beam,notes.get(beam).withBeamAndStem(0,1,1));
                continue;
            }
            if (shapes.size()!=2 || anchor<0 || shapes.get(1).x-shapes.get(0).x<3*gap) return score;
            int pivot=unique.indexOf(anchor);
            if (pivot<0) return score;
            var signed=shapes.get(pivot);
            var other=shapes.get(1-pivot);
            int index=unique.get(1-pivot);
            var n=notes.get(index);
            float distance=2*(signed.y-other.y)/gap;
            int step=notes.get(anchor).staffStep()+Math.round(distance);
            if (Math.abs(distance-Math.round(distance))>.26 || Math.abs(step-n.staffStep())>1
                    || step < -35 || step > 35 || n.unbeamedDurationBeats()!=4 || n.stemDirection()!=0) return score;
            edited.set(index,n.withStaffStep(step).withBeamAndStem(0,other.sign,2));
            pairs++;
        }
        if (pairs<2) return score;
        var keep=new ArrayList<Integer>();
        var result=new ArrayList<ScoreNoteEvent>();
        for (int i=0;i<notes.size();i++) if (!drop.get(i)) {
            keep.add(i);
            result.add(edited.get(i));
        }
        return score.withNotes(result,keep).withClockContextSource(score.clockContextSource().afterNoteInsertions(keep));
    }
}
