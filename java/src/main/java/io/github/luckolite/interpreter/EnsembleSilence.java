// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Cross-check isolated head candidates against hanging rest blocks on silent staves. */
final class EnsembleSilence {
    private EnsembleSilence() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> lines) {
        int count = lines.size();
        if (count < 3 || count > 12 || page.notes().size() > 1024 || gray == null
                || w < 1 || h < 1 || gray.length != (long)w*h || page.meterChanges().size() != 1) return page;
        var meter = page.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.numerator() != 6 || meter.denominator() != 8) return page;
        for (int i=0; i<count; i++) {
            var line=lines.get(i);
            if (line.index()!=i || line.count()!=count || !(line.gap()>=9 && line.gap()<=30)) return page;
        }
        var notes = new ArrayList<>(page.notes());
        var rests = new ArrayList<>(page.rests());
        var remove = new BitSet();
        boolean changed = false;
        for (int i=0; i<notes.size(); i++) {
            var n = notes.get(i);
            int m=n.measureIndex(), s=n.staffIndex();
            if (s<0 || s>=count || n.staffCount()!=count || m<0 || m>=page.measures().size()
                    || n.beamCount()!=0 || n.augmentationDots()!=0 || n.tiedFromPrevious()
                    || n.boundaryTies()!=0 || n.articulations()!=0 || n.unbeamedDurationBeats()!=1
                    || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor()!=1
                    || n.kind()!=ScoreNoteEvent.Kind.PITCHED || page.clockContextSource().ownsNote(i)) continue;
            var line = lines.get(s);
            float gap=line.gap();
            var bar=page.measures().get(m);
            float span=w*(bar.right()-bar.left());
            float x=bar.left()*w+span*n.positionInMeasure();
            if (bar.cadenceQuarterBeats()!=0 || span<10*gap || m==0 && page.openingPickup()) continue;
            if (n.stemDirection()==0 && Math.abs(n.positionInMeasure()-.5f)<.18f
                    && Math.abs(n.pageY()*h-line.top()-1.25f*gap)<.35f*gap
                    && plate(gray,w,h,x,line.top(),gap)
                    && notes.stream().noneMatch(v->v!=n && v.measureIndex()==m && v.staffIndex()==s)
                    && rests.stream().noneMatch(v->v.measureIndex()==m && v.staffIndex()==s)) {
                int copies=0;
                for (var other:lines)
                    if (plate(gray,w,h,x,other.top(),other.gap())) copies++;
                if (copies>=3) {
                    remove.set(i);
                    rests.add(ScoreRestEvent.fullMeasure(m,n.positionInMeasure(),n.pageY(),gap*.5f/h,s,count));
                }
            }
            if (n.stemDirection()==0 || n.positionInMeasure()>.22 || n.staffStep()%2==0
                    || i+1>=notes.size() || !dot(gray,w,h,x,n.pageY()*h,gap)) continue;
            var last=notes.get(i+1);
            if (last.measureIndex()!=m || last.staffIndex()!=s || last.beamCount()!=1
                    || last.augmentationDots()!=0 || last.tupletDivisor()!=1
                    || last.positionInMeasure()<.32 || last.positionInMeasure()>.55
                    || notes.stream().filter(v->v.measureIndex()==m && v.staffIndex()==s).count()!=2
                    || !compatibleTail(rests, m, s, last.positionInMeasure())) continue;
            float base=bar.left()*w;
            int marks=0;
            for (float cx=base+span*last.positionInMeasure()+2*gap; cx<base+span-gap; cx++) {
                if (tail(gray,w,h,cx,line.top(),gap)) {
                    marks++;
                    cx+=2*gap;
                }
            }
            if (marks==2) {
                notes.set(i,n.withBeamDotsAndStem(0,1,n.stemDirection(),1));
                changed=true;
            }
        }
        if (remove.isEmpty() && !changed) return page;
        var owners = new ArrayList<Integer>();
        var kept = new ArrayList<ScoreNoteEvent>();
        for (int i=0; i<notes.size(); i++) if (!remove.get(i)) {
            owners.add(i);
            kept.add(notes.get(i));
        }
        return page.withNotes(kept,owners).withRests(rests).withClockContextSource(
                page.clockContextSource().withoutUnownedNotes(remove).withRestCount(rests.size()));
    }

    static boolean compatibleTail(List<ScoreRestEvent> rests, int measure, int staff, float last) {
        int count = 0;
        for (var rest : rests) {
            if (rest.measureIndex() != measure || rest.staffIndex() != staff) continue;
            if (rest.positionInMeasure() <= last || rest.durationBeats() != .5 || ++count > 2)
                return false;
        }
        return true;
    }

    static boolean plate(byte[] gray,int w,int h,float x,float top,float g) {
        int l=Math.round(x-g), r=Math.round(x+.85f*g);
        if (l<0 || r>w || top<0 || top+2*g>=h) return false;
        int ink=0, clear=0;
        for (int y=Math.round(top+1.15f*g); y<=Math.round(top+1.8f*g); y++) {
            int dark=0;
            for (int j=l; j<r; j++) if ((gray[y*w+j]&255)<140) dark++;
            if (dark>=g*.85f && clear==0) ink++;
            if (dark<=g*.25f) clear++;
        }
        return ink>=g*.18f && clear>=2;
    }

    private static boolean dark(byte[] gray,int w,int h,float x,float y) {
        int i=Math.round(x), j=Math.round(y);
        if (i<1 || i>=w-1 || j<1 || j>=h-1) return false;
        int sum=0;
        for (int a=j-1;a<=j+1;a++) for (int b=i-1;b<=i+1;b++) sum+=gray[a*w+b]&255;
        return sum<9*150;
    }

    static boolean dot(byte[] gray,int w,int h,float x,float y,float g) {
        for (float at=x+g;at<x+1.55f*g;at++)
            if (dark(gray,w,h,at,y) && !dark(gray,w,h,at-.5f*g,y) && !dark(gray,w,h,at+.5f*g,y))
                return true;
        return false;
    }

    static boolean tail(byte[] gray,int w,int h,float x,float top,float g) {
        return dark(gray,w,h,x,top+2.45f*g) && dark(gray,w,h,x+.18f*g,top+1.65f*g)
                && dark(gray,w,h,x-.35f*g,top+1.3f*g)
                && !dark(gray,w,h,x-.55f*g,top+2.5f*g) && !dark(gray,w,h,x+.55f*g,top+2.5f*g)
                && !dark(gray,w,h,x,top+.5f*g) && !dark(gray,w,h,x,top+3.5f*g);
    }
}
