// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** A dotted attack and its diagonal returning flag together span two beats. */
final class RepeatedDottedCadence {
    private RepeatedDottedCadence() {}

    private record Ink(byte[] g,int w,int h,float gap) {
        boolean flag(int x,int y) {
            return flag(x,y,false);
        }

        boolean flag(int x,int y,boolean single) {
            int first=-1,last=-1;
            if (x<gap || x+2*gap>=w || y<0 || y+4*gap>=h) return false;
            int left=x-Math.round(.5f*gap), r=Math.round(.1f*gap);
            for (int j=Math.round((single ? 1.72f:2.2f)*gap);j<=3.55*gap;j++) {
                int hits=0,total=0;
                for (int i=1;i<=1.2*gap;i++) {
                    int row=y+j-Math.round(1.22f*i);
                    for (int k=row-r;k<=row+r;k++) {
                        if ((g[k*w+left+i]&255)<135) hits++;
                        total++;
                    }
                }
                if (hits>.88*total) {
                    if (!single) return true;
                    if(first<0) first=j;
                    else if (j!=last+1) return false;
                    last=j;
                }
            }
            return first>=2.14*gap && last-first<.5*gap;
        }

        boolean dot(int x,int y) {
            if (x<gap || x+2*gap>=w || y<gap || y+gap>=h) return false;
            for (int j=y-Math.round(.42f*gap);j<=y+.42*gap;j++) {
                int run=0;
                for (int i=x+Math.round(.85f*gap);i<=x+1.75*gap;i++) {
                    int hits=0,r=Math.round(.17f*gap);
                    for (int v=j-r;v<=j+r;v++) if ((g[v*w+i]&255)<135) hits++;
                    run=hits==2*r+1?run+1:0;
                    if (run>=.35*gap) return true;
                }
            }
            return false;
        }

        int rest(int left,int right,int y) {
            if (y<gap || y+gap>=h || left<0 || right>=w) return -1;
            int run=0;
            for (int i=left;i<right;i++) {
                int hits=0;
                for (int j=y-Math.round(.5f*gap);j<=y;j++) if ((g[j*w+i]&255)<140) hits++;
                if (hits>=.45*gap) run++;
                else {
                    if (run>1.25*gap && run<2.5*gap) return i-run/2;
                    run=0;
                }
            }
            return -1;
        }
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score,byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size()>1 && score.meterChanges().size()>1 && g!=null && g.length==(long)w*h && w>0 && h>0) {
            float gap=staffs.get(0).gap();
            if (gap>=10 && gap<=28) return section(score,new Ink(g,w,h,gap),null);
        }
        if (staffs.size()!=1 || g==null || g.length!=(long)w*h || w<3L*h || score.notes().size()>128
                || score.measures().size()>24 || !score.beamSource().groups().isEmpty() || score.openingPickup()
                || score.meterChanges().stream().anyMatch(m->m.quarterBeats()!=4)
                || score.notes().stream().anyMatch(n->n.staffCount()!=1 || n.tupletDivisor()!=1
                        || n.crossStaffBeam() || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL)) return score;
        float gap=staffs.get(0).gap();
        if (!(gap>=10 && gap<=28)) return score;
        var ink=new Ink(g,w,h,gap);
        var edited=new ArrayList<>(score.notes());
        var rests=new ArrayList<>(score.rests());
        var keep=new ArrayList<Integer>();
        int pairs=0,printedDot=0,printedFlag=0;
        for (int i=0;i<edited.size();i++) {
            keep.add(i);
            if (i==0) continue;
            var a=edited.get(i-1);
            var b=edited.get(i);
            int m=a.measureIndex();
            if (b.measureIndex()!=m || i+1<edited.size() && edited.get(i+1).measureIndex()==m
                    || a.positionInMeasure()<.36 || b.positionInMeasure()<.72
                    || a.stemDirection()!=-1 || b.stemDirection()!=-1 || a.staffStep()!=b.staffStep()
                    || a.unbeamedDurationBeats()>1 || b.unbeamedDurationBeats()>1
                    || a.beamCount()>1 || b.beamCount()>1 || b.augmentationDots()!=0 || a.augmentationDots()>1
                    || a.tiedFromPrevious() || b.tiedFromPrevious() || a.followingRestBeats()!=0
                    || a.kind()!=ScoreNoteEvent.Kind.PITCHED || b.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || a.boundaryTies()!=0 || b.boundaryTies()!=0
                    || b.leadingRestBeats()!=0 || b.followingRestBeats()!=0
                    || score.clockContextSource().ownsNote(i-1) || score.clockContextSource().ownsNote(i)) continue;
            var bar=score.measures().get(m);
            float left=bar.left()*w,span=(bar.right()-bar.left())*w;
            int x=Math.round(left+a.positionInMeasure()*span), y=Math.round(a.pageY()*h);
            int z=Math.round(left+b.positionInMeasure()*span);
            // A lone obscured dot or a coincident diagonal is not enough.
            if (z-x<3.8*gap || ink.flag(x,y) || !ink.flag(z,Math.round(b.pageY()*h))) continue;
            if (a.augmentationDots()==0 && !ink.dot(x,y)) continue;
            if (rests.stream().anyMatch(r->r.measureIndex()==m) || bar.cadenceQuarterBeats()!=0) continue;
            if (i==1 || edited.get(i-2).measureIndex()!=m) {
                int r=ink.rest(Math.round(left+gap),x-Math.round(2*gap),y);
                if (r<0 || (r-left)/span<.1 || (r-left)/span>.5 || a.leadingRestBeats()!=0
                        || Math.abs(y-staffs.get(0).top()-2*gap)>.5*gap) continue;
                rests.add(new ScoreRestEvent(m,(r-left)/span,(y-.25f*gap)/h,.5f*gap/h,0,1,2));
                a=a.withLeadingRest(2);
            } else {
                double before=0;
                for (int j=i-2;j>=0 && edited.get(j).measureIndex()==m;j--) {
                    var n=edited.get(j);
                    if (n.beamCount()>1 || n.augmentationDots()>1 || n.leadingRestBeats()!=0
                            || n.followingRestBeats()!=0 || n.unbeamedDurationBeats()>2) return score;
                    before+=(n.beamCount()==1?.5:n.unbeamedDurationBeats())*(n.augmentationDots()==1?1.5:1);
                }
                if (before!=2 || a.leadingRestBeats()!=0) continue;
            }
            pairs++;
            if (a.augmentationDots()==1) printedDot++;
            if (b.beamCount()==1) printedFlag++;
            edited.set(i-1,a.withBeamDotsAndStem(0,1,-1,1));
            edited.set(i,b.withBeamAndStem(1,-1,0));
        }
        if (pairs<2 || printedDot==0 || printedFlag==0) return score;
        return score.withNotes(edited,keep).withRests(rests)
                .withClockContextSource(score.clockContextSource().withRestCount(rests.size()));
    }
    // A new system can open a section with a short pickup after a meter change.
    // The other staff must print the same short value at the same horizontal point.
    static ScorePageInterpretation section(ScorePageInterpretation score,Ink ink,
            java.util.Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> plan) {
        if (score.meterChanges().size()<2 || score.meterChanges().size()>64 || score.rests().isEmpty() || !score.tremoloSource().pairs().isEmpty())
            return score;
        var notes=score.notes();
        ArrayList<ScoreNoteEvent> edited=null;
        for (var c:score.meterChanges()) {
            int m=c.measureIndex();
            if (m<1 || m+1>=score.measures().size() || c.numerator()!=2 || c.denominator()!=4) continue;
            var bar=score.measures().get(m);
            var prior=score.measures().get(m-1);
            if (bar.left()>=prior.left() || bar.top()<=prior.top() || bar.cadenceQuarterBeats()!=0
                    || score.measures().get(m+1).left()<bar.right()) continue;
            int i=-1;
            for (int j=0;j<notes.size();j++) if (notes.get(j).measureIndex()==m) {
                if (i>=0) { i=-1;break; }
                i=j;
            }
            if(i<0 || score.clockContextSource().ownsNote(i)) continue;
            var n=notes.get(i);
            if(n.staffCount()!=2 || n.staffIndex()!=0 || n.positionInMeasure()<.67 || n.stemDirection()!=-1
                    || n.augmentationDots()!=0 || n.tupletDivisor()!=1 || n.tiedFromPrevious() || n.boundaryTies()!=0
                    || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0 || n.crossStaffBeam()
                    || n.articulations()!=0 || n.kind()!=ScoreNoteEvent.Kind.PITCHED) continue;
            var rests=score.rests().stream().filter(r->r.measureIndex()==m).toList();
            if(rests.size()!=1) continue;
            var rest=rests.get(0);
            if(rest.staffCount()!=2 || rest.staffIndex()!=1 || rest.kind()!=ScoreRestEvent.Kind.LITERAL
                    || rest.durationBeats()!=.5 || Math.abs(rest.positionInMeasure()-n.positionInMeasure())>.05) continue;
            if(ink==null) {
                if(n.beamCount()==1) plan.putIfAbsent(n,new GrandStaffPulseClock.Placement(0,.5,2));
                continue;
            }
            int x=Math.round((bar.left()+(bar.right()-bar.left())*n.positionInMeasure())*ink.w);
            int y=Math.round(n.pageY()*ink.h);
            if(n.beamCount()!=2 || !(ink.flag(x,y,true) || ink.flag(x+1,y,true))) continue;
            if(edited==null) edited=new ArrayList<>(notes);
            edited.set(i,n.withBeamAndStem(1,-1,0));
        }
        return edited==null ? score : score.withNotes(edited,java.util.stream.IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }
}
