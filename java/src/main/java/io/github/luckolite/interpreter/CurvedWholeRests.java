// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;

/** Curved full-bar dashes in ensemble parts. A narrow tail can leave a false
 * filled head at either end. Require repeated isolated dashes on the upper rule. */
final class CurvedWholeRests {
    private CurvedWholeRests() {}
    private record Lane(int measure,int staff,int count) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score,byte[] ink,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var ns=score.notes();
        var source=score.clockContextSource();
        if (ink==null || ink.length!=(long)w*h || staffs==null || staffs.size()<3
                || source.noteCount()!=ns.size() || source.restCount()!=score.rests().size()
                || ns.size()<3 || ns.size()>2048 || ns.stream().noneMatch(n->n.staffCount()>=3)) return score;
        var counts=new HashMap<Lane,Integer>();
        for (var n:ns) counts.merge(new Lane(n.measureIndex(),n.staffIndex(),n.staffCount()),1,Integer::sum);
        for (var r:score.rests()) counts.remove(new Lane(r.measureIndex(),r.staffIndex(),r.staffCount()));
        var removed=new BitSet();
        var occupied=new HashMap<Integer,BitSet>();
        var rests=new ArrayList<>(score.rests());
        var scan=new PrintedInkComponents();
        for (int i=0;i<ns.size();i++) {
            var n=ns.get(i);
            if (n.staffCount()<3 || n.measureIndex()<0 || n.measureIndex()>=score.measures().size()
                    || n.staffStep()<5 || n.staffStep()>6 || n.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || n.positionInMeasure()<.22f || n.positionInMeasure()>.72f
                    || n.beamCount()!=0 || n.stemDirection()!=0 || n.augmentationDots()!=0
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.unbeamedDurationBeats()!=1
                    || n.tupletDivisor()!=1 || n.boundaryTies()!=0 || n.tiedFromPrevious() || n.articulations()!=0
                    || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0 || n.crossStaffBeam()
                    || counts.getOrDefault(new Lane(n.measureIndex(),n.staffIndex(),n.staffCount()),0)!=1
                    || source.ownsNote(i) || retained(score,i)) continue;
            var bar=score.measures().get(n.measureIndex());
            int y=Math.round(n.pageY()*h);
            for (int k=0;k<staffs.size();k++) {
                var row=staffs.get(k);
                float g=row.gap();
                if (row.index()!=n.staffIndex() || row.count()!=n.staffCount() || g<6
                        || Math.abs(y-row.top()-g)>.85f*g || row.top()<bar.top()*h-g || row.bottom()>bar.bottom()*h+g)
                    continue;
                var rest=read(scan,n,bar,ink,w,h,y,g);
                if (rest!=null) {
                    removed.set(i);
                    rests.add(rest);
                    occupied.computeIfAbsent(k,z->new BitSet()).set(n.measureIndex());
                }
                break;
            }
        }
        if (occupied.size()<2 || removed.cardinality()<4 || occupied.values().stream().noneMatch(CurvedWholeRests::repeated))
            return score;
        var notes=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        for (int i=0;i<ns.size();i++) if (!removed.get(i)) {
            notes.add(ns.get(i));
            owners.add(i);
        }
        return score.withNotes(notes,owners).withRests(rests).withClockContextSource(
                source.withoutUnownedNotes(removed).withRestCount(rests.size()));
    }

    private static boolean repeated(BitSet bars) {
        for (int m=bars.nextSetBit(0);m>=0;m=bars.nextSetBit(m+1))
            if (bars.get(m+1) && bars.get(m+2)) return true;
        return false;
    }

    private static boolean retained(ScorePageInterpretation score,int i) {
        var arc=score.slurSource().noteOrigins().get(i);
        if (arc.isPresent() && java.util.stream.Stream.concat(score.slurSource().spans().stream(),
                score.slurSource().candidates().stream()).anyMatch(a->arc.get().equals(a.start()) || arc.get().equals(a.end())))
            return true;
        var beam=score.beamSource().noteOrigins().get(i);
        return score.tremoloSource().noteOrigins().get(i).isPresent() || beam.isPresent()
                && java.util.stream.Stream.concat(score.beamSource().groups().stream().flatMap(b->b.columns().stream()),
                score.beamSource().detachedColumns().stream()).anyMatch(c->c.members().contains(beam.get()));
    }

    private static ScoreRestEvent read(PrintedInkComponents scan,ScoreNoteEvent n,MeasureRegion bar,
            byte[] ink,int w,int h,int y,float g) {
        float left=bar.left()*w,span=(bar.right()-bar.left())*w;
        int x=Math.round(left+span*n.positionInMeasure());
        int pad=Math.round(3*g), dy=Math.round(2.2f*g);
        if (x-pad<left || x+pad>=left+span || x-pad<0 || x+pad+1>=w || y-dy<0 || y+dy>=h) return null;
        int[] box=new int[5];
        boolean isolated=scan.scan(ink,w,x-pad,y-dy,x+pad,y+dy,124,(l,t,r,b,c)->{
            if (c<.11f*g*g) return true;
            if (box[4]!=0 || x<l || x>=r || y<t || y>=b) return false;
            box[0]=l; box[1]=t; box[2]=r; box[3]=b; box[4]=c;
            return true;
        });
        int width=box[2]-box[0],height=box[3]-box[1];
        if (!isolated || width<1.68f*g || width>2.85f*g || height<.33f*g || height>.86f*g
                || width<2.5f*height || box[4]<.53f*g*g || box[4]>1.35f*g*g
                || Math.min(x-box[0],box[2]-x)>.39f*width) return null;
        // Include faint shafts invisible at the darker component threshold.
        for (int u=box[0]-1;u<=box[2];u++) {
            int hits=0;
            for (int v=y-dy;v<y+dy;v++)
                if ((ink[v*w+u]&255)<166 || (ink[v*w+u+1]&255)<166) hits++;
            if (hits>1.72f*g) return null;
        }
        return ScoreRestEvent.fullMeasure(n.measureIndex(),((box[0]+box[2])*.5f-left)/span,
                (box[1]+box[3])*.5f/h,height/(float)h,n.staffIndex(),n.staffCount());
    }
}
