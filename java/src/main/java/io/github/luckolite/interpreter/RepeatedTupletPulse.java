// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Repeated printed three-note runs with a legible numeral over the middle head. */
final class RepeatedTupletPulse {
    private RepeatedTupletPulse() {}
    private record Ink(byte[] g,int w,int h,float gap) {
        record Digit(int left,int top,int width,int height,boolean trusted) {}

        boolean alike(Digit a, Digit b) {
            int overlap=0,total=0;
            for (int y=0;y<a.height;y++) for (int x=0;x<a.width;x++) {
                boolean aInk=(g[(a.top+y)*w+a.left+x]&255)<140;
                int u=b.left+Math.min(b.width-1,Math.round((x+.5f)*b.width/a.width-.5f));
                int v=b.top+Math.min(b.height-1,Math.round((y+.5f)*b.height/a.height-.5f));
                boolean bInk=(g[v*w+u]&255)<140;
                if (aInk) total++;
                if (bInk) total++;
                if (aInk && bInk) overlap++;
            }
            return 2*overlap>.79*total;
        }

        Digit three(int x,int y) {
            int left=Math.round(x-1.1f*gap),right=Math.round(x+1.1f*gap);
            int top=Math.max(0,Math.round(y-3.1f*gap)),bottom=Math.round(y-.52f*gap);
            var scan=RawNumeralComponents.captureWindow(g,w,h,left,top,right,bottom,140);
            if (scan==null) return null;
            for (var c:scan.components()) {
                int width=c.right-c.left+1,height=c.bottom-c.top+1;
                if (width<.45*gap || width>1.15*gap || height<.76*gap || height>1.35*gap
                        || Math.abs((c.left+c.right)*.5-x)>.65*gap) continue;
                boolean yes=TupletNumeralShapes.looksLikeThree(g,w,c.left,c.top,width,height);
                return new Digit(c.left,c.top,width,height,yes);
            }
            return null;
        }

        boolean linked(int x,int y,int x2,int y2,int sign) {
            int dx=x2-x;
            if (dx<gap || dx>5*gap) return false;
            int r=Math.round(gap*.14f),offset=sign*Math.round(.48f*gap);
            if (x+offset<0 || x2+offset>=w) return false;
            double best=0;
            for (int j=-2;j<=2;j++) {
                int tilt=Math.round((y2-y)*.48f+j*.16f*gap);
                for (int d=Math.round(1.45f*gap);d<4.2*gap;d++) {
                    int start=y-sign*d,end=start+tilt;
                    if (sign*(y2-end)<1.4*gap || Math.min(start,end)<r || Math.max(start,end)+r>=h) continue;
                    int hits=0,total=0;
                    for (int u=r;u<=dx-r;u++) {
                        int cy=start+Math.round((float)u*tilt/dx);
                        for (int v=cy-r;v<=cy+r;v++) {
                            if ((g[v*w+x+offset+u]&255)<135) hits++;
                            total++;
                        }
                    }
                    best=Math.max(best,(double)hits/total);
                }
            }
            return best>.85;
        }
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (score.meterChanges().stream().anyMatch(m->m.numerator()!=4 || m.denominator()!=4)
                || staffs.size()!=1 || g==null || g.length!=(long)w*h || score.notes().size()<6
                || score.notes().size()>256 || score.measures().size()>24
                || score.openingPickup() || score.notes().stream().anyMatch(n->n.staffCount()!=1
                    || n.crossStaffBeam() || n.tupletDivisor()!=1 || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL)) return score;
        float gap=staffs.get(0).gap();
        if (!(gap>=10 && gap<=32)) return score;
        var ink=new Ink(g,w,h,gap);
        var notes=score.notes();
        int[] x=new int[notes.size()],y=new int[notes.size()];
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            var bar=score.measures().get(n.measureIndex());
            x[i]=Math.round((bar.left()+(bar.right()-bar.left())*n.positionInMeasure())*w);
            y[i]=Math.round(n.pageY()*h);
        }
        var marked=new BitSet();
        var digits=new Ink.Digit[notes.size()];
        for (int i=0;i+2<notes.size();i++) {
            var a=notes.get(i);
            var b=notes.get(i+1);
            var c=notes.get(i+2);
            if (a.measureIndex()!=c.measureIndex() || a.measureIndex()!=b.measureIndex()
                    || a.augmentationDots()!=0 || b.augmentationDots()!=0 || c.augmentationDots()!=0
                    || Math.max(a.beamCount(),Math.max(b.beamCount(),c.beamCount()))<2
                    || a.measureIndex()<0 || a.staffStep()-b.staffStep()!=b.staffStep()-c.staffStep()
                    || Math.abs(a.staffStep()-b.staffStep())!=1 || a.stemDirection()>0 || b.stemDirection()>0 || c.stemDirection()>0
                    || x[i+1]-x[i]<.6*gap || x[i+2]-x[i+1]<.6*gap || x[i+2]-x[i]>3.5*gap) continue;
            int cx=(x[i]+x[i+2])/2;
            digits[i]=ink.three(cx,y[i+1]);
        }
        var trusted=new ArrayList<Ink.Digit>();
        for (var digit:digits) if (digit!=null && digit.trusted()) trusted.add(digit);
        if (trusted.size()<2) return score;
        for (int i=0;i<digits.length;i++) {
            var digit=digits[i];
            if (digit==null || !digit.trusted() && trusted.stream().noneMatch(t->ink.alike(digit,t))) continue;
            if (marked.get(i)) return score;
            marked.set(i,i+3);
        }
        var edited=new ArrayList<>(notes);
        var keep=new ArrayList<Integer>();
        for (int i=0;i<notes.size();i++) keep.add(i);
        // Treat a clear single-rail pair as two eighths only if the
        // entire bar closes, with no rests, unresolved values or overlap.
        int changed=0;
        for (int m=0;m<score.measures().size();m++) {
            int first=-1,last=-1;
            for (int i=0;i<notes.size();i++) if (notes.get(i).measureIndex()==m) {
                if (first<0) first=i;
                last=i;
            }
            if (first<0 || score.measures().get(m).cadenceQuarterBeats()!=0) continue;
            boolean rest=false;
            for (var r:score.rests()) if (r.measureIndex()==m) rest=true;
            if (rest) continue;
            int triplet=marked.get(first,last+1).cardinality();
            if (triplet<6) continue;
            int units=0;
            boolean valid=true;
            for (int i=first;i<=last;i++) {
                var n=notes.get(i);
                if (n.leadingRestBeats()!=0 || n.followingRestBeats()!=0 || n.unbeamedDurationBeats()>1
                        || score.clockContextSource().ownsNote(i)) { valid=false; break; }
                if (marked.get(i)) {
                    edited.set(i,n.withBeamDotsAndStem(2,0,-1,0).withTupletRatio(3,2));
                    units++;
                } else if (i<last && !marked.get(i+1) && (n.beamCount()>0 || notes.get(i+1).beamCount()>0)) {
                    int sign=n.stemDirection()==0?notes.get(i+1).stemDirection():n.stemDirection();
                    var other=notes.get(i+1);
                    if (other.stemDirection()*sign<0 || other.leadingRestBeats()!=0 || other.followingRestBeats()!=0
                            || other.unbeamedDurationBeats()>1 || score.clockContextSource().ownsNote(i+1)
                            || sign==0 || !ink.linked(x[i],y[i],x[i+1],y[i+1],sign)) {valid=false;break;}
                    edited.set(i,n.withBeamDotsAndStem(1,0,sign,0));
                    edited.set(i+1,notes.get(i+1).withBeamDotsAndStem(1,0,sign,0));
                    units+=6;
                    i++;
                } else if (n.beamCount()==0 && n.unbeamedDurationBeats()==1 && n.augmentationDots()==0) units+=6;
                else {valid=false;break;}
            }
            if (!valid || units!=24) for (int i=first;i<=last;i++) edited.set(i,notes.get(i));
            else changed++;
        }
        if (changed<2) return score;
        return score.withNotes(edited,keep).withClockContextSource(score.clockContextSource());
    }
}
