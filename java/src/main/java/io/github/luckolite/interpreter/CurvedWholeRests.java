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
        // Zero marks a single rest on an otherwise silent lane. A mixed or
        // duplicated lane can neither supply an alias nor corroborate one.
        for (var r:score.rests())
            counts.merge(new Lane(r.measureIndex(),r.staffIndex(),r.staffCount()), 0, (a,b) -> -1);
        var removed=new BitSet();
        var strokes=new BitSet();
        var occupied=new HashMap<Integer,BitSet>();
        var rests=new ArrayList<>(score.rests());
        var scan=new PrintedInkComponents();
        for (int i=0;i<ns.size();i++) {
            var n=ns.get(i);
            if (n.staffCount()<3 || n.measureIndex()<0 || n.measureIndex()>=score.measures().size()
                    || n.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || n.beamCount()!=0 || n.stemDirection()!=0 || n.augmentationDots()!=0
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.tupletDivisor()!=1 || n.boundaryTies()!=0 || n.tiedFromPrevious() || n.articulations()!=0
                    || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0 || n.crossStaffBeam()
                    || counts.getOrDefault(new Lane(n.measureIndex(),n.staffIndex(),n.staffCount()),0)!=1
                    || source.ownsNote(i) || retained(score,i)) continue;
            boolean slash=n.unbeamedDurationBeats()==4 && n.positionInMeasure()<=.3f
                    && n.staffStep()>=1 && n.staffStep()<=7;
            if (!slash && (n.unbeamedDurationBeats()!=1 || n.positionInMeasure()<.22f
                    || n.positionInMeasure()>.72f || n.staffStep()<5 || n.staffStep()>6)) continue;
            var bar=score.measures().get(n.measureIndex());
            int y=Math.round(n.pageY()*h);
            for (int k=0;k<staffs.size();k++) {
                var row=staffs.get(k);
                float g=row.gap();
                if (row.index()!=n.staffIndex() || row.count()!=n.staffCount() || g<6
                        || row.top()<bar.top()*h-g || row.bottom()>bar.bottom()*h+g)
                    continue;
                if (slash) {
                    int x=Math.round((bar.left()+(bar.right()-bar.left())*n.positionInMeasure())*w);
                    if (y>=row.top() && y<=row.bottom() && x-bar.left()*w<4*g
                            && pairedStrokes(ink,w,h,x,y,g)) strokes.set(i);
                    break;
                }
                if (Math.abs(y-row.top()-g)>.85f*g) continue;
                var rest=read(scan,n,bar,ink,w,h,y,g);
                if (rest!=null) {
                    removed.set(i);
                    rests.add(rest);
                    occupied.computeIfAbsent(k,z->new BitSet()).set(n.measureIndex());
                }
                break;
            }
        }
        // Three consecutive marks on one row and an independent candidate
        // on a second row guarantee at least four distinct observations.
        if (occupied.size() < 2 || (occupied.values().stream().noneMatch(CurvedWholeRests::repeated)
                && !corroborate(score, counts, occupied, staffs, scan, ink, w, h))) {
            removed.clear();
            rests.clear();
            rests.addAll(score.rests());
        }
        if (removed.isEmpty() && strokes.isEmpty()) return score;
        removed.or(strokes);
        var notes=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        for (int i=0;i<ns.size();i++) if (!removed.get(i)) {
            notes.add(ns.get(i));
            owners.add(i);
        }
        return score.withNotes(notes,owners).withRests(rests).withClockContextSource(
                source.withoutUnownedNotes(removed).withRestCount(rests.size()));
    }

    // Two open slashes can leave a stemless whole-head candidate near the tip.
    // Require both thin strokes and daylight along the full overlap. Do not
    // expand the mark as a repeat or assign any rest duration to it.
    static boolean pairedStrokes(byte[] ink,int w,int h,int x,int y,float gap) {
        int left=x-Math.round(2.1f*gap), top=y-Math.round(1.6f*gap), bottom=y+Math.round(3.25f*gap);
        if (left<0 || top<0 || x>=w || bottom>=h || gap<6) return false;
        int first=0,prev=0;
        for (int col=left;col<=x;col++) {
            int upper=-1,lower=-1;
            for (int j=top;j<=bottom;j++) {
                if ((ink[j*w+col]&255)>136) continue;
                int start=j;
                while (j<bottom && (ink[(j+1)*w+col]&255)<=136) j++;
                if (j-start+1>.44f*gap || lower>=0) return false;
                if (upper<0) upper=(j+start)/2;
                else lower=(j+start)/2;
            }
            if (upper<0 || lower-upper<.8f*gap || lower-upper>1.5f*gap
                    || col>left && (upper>prev+1 || upper<prev-2)) return false;
            if (col==left) first=upper;
            prev=upper;
        }
        return Math.abs(prev-y)<.53f*gap && first-prev>.85f*gap && first-prev<1.8f*gap;
    }

    // Earlier stages may already have claimed one end of a run. Count
    // only adjacent dashes re-read from the same staff and original ink.
    private static boolean corroborate(ScorePageInterpretation score, HashMap<Lane,Integer> counts,
            HashMap<Integer,BitSet> occupied, List<PlayingTechniqueDetector.Staff> staffs,
            PrintedInkComponents scan, byte[] ink, int w, int h) {
        var supported = new HashMap<Integer,BitSet>();
        for (int i = 0; i < score.rests().size(); i++) {
            var rest = score.rests().get(i);
            int m = rest.measureIndex();
            if (!rest.isFullMeasure() || m < 0 || m >= score.measures().size()
                    || rest.staffCount() < 3 || rest.positionInMeasure() < .22f || rest.positionInMeasure() > .72f
                    || counts.getOrDefault(new Lane(m, rest.staffIndex(), rest.staffCount()), -1) != 0
                    || score.clockContextSource().ownsRest(i, m)) continue;
            var bar = score.measures().get(m);
            int y = Math.round(rest.pageY() * h);
            for (var entry : occupied.entrySet()) {
                var row = staffs.get(entry.getKey());
                float gap = row.gap();
                if (row.index() != rest.staffIndex() || row.count() != rest.staffCount()
                        || row.top() < bar.top() * h - gap || row.bottom() > bar.bottom() * h + gap
                        || Math.abs(y - row.top() - gap) > .85f * gap) continue;
                var bars = entry.getValue();
                int near = bars.nextSetBit(Math.max(0, m - 2));
                if (near < 0 || near > m + 2 || bars.get(m)) continue;
                if (dash(scan, rest.positionInMeasure(), bar, ink, w, h, y, gap) == null) break;
                var all = supported.computeIfAbsent(entry.getKey(), ignored -> (BitSet) bars.clone());
                all.set(m);
                // A previously silent passage alone cannot authorize a transfer.
                for (int first = Math.max(0, m - 2); first <= m; first++) {
                    int candidate = bars.nextSetBit(first);
                    if (candidate >= 0 && candidate <= first + 2 && all.nextClearBit(first) > first + 2)
                        return true;
                }
                break;
            }
        }
        return false;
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
        var box = dash(scan, n.positionInMeasure(), bar, ink, w, h, y, g);
        if (box == null) return null;
        return ScoreRestEvent.fullMeasure(n.measureIndex(),((box[0]+box[2])*.5f-left)/span,
                (box[1]+box[3])*.5f/h,(box[3]-box[1])/(float)h,n.staffIndex(),n.staffCount());
    }

    private static int[] dash(PrintedInkComponents scan, float position, MeasureRegion bar,
            byte[] ink, int w, int h, int y, float g) {
        float left=bar.left()*w,span=(bar.right()-bar.left())*w;
        int x=Math.round(left+span*position);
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
        return box;
    }
}
