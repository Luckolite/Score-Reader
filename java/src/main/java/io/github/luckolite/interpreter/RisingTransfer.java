// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** A long shaft can share a bass onset with an independent falling stem. */
final class RisingTransfer {
    private RisingTransfer() {}

    private record Column(int x,List<Integer> owners) {}

    private static boolean shaft(TripleBassWitness.Ink ink, int x, int y, int top) {
        int reach = Math.round(.55f*ink.gap()), bottom = y-reach;
        if (top < 0 || bottom >= ink.h() || x-reach < 1 || x+reach+1 >= ink.w()
                || bottom-top < 4*ink.gap() || bottom-top > 10*ink.gap()) return false;
        for (int a=x-reach; a<=x+reach; a++) for (int b=x-reach; b<=x+reach; b++) {
            int hits=0, blank=0;
            for (int row=top; row<=bottom; row++) {
                int at = row*ink.w()+a+Math.round((b-a)*(row-top)/(float)(bottom-top));
                if ((ink.gray()[at]&255)<202 || (ink.gray()[at-1]&255)<202 || (ink.gray()[at+1]&255)<202) {
                    hits++;
                    blank=0;
                } else if (++blank > .4*ink.gap()) break;
            }
            if (hits >= .92*(bottom-top+1)) return true;
        }
        return false;
    }

    private static boolean simple(ScoreNoteEvent n) {
        return n.staffCount()==2 && n.augmentationDots()==0 && n.tupletDivisor()==1
                && !n.tiedFromPrevious() && n.boundaryTies()==0 && n.unbeamedDurationBeats()<=1
                && n.leadingRestBeats()==0 && n.followingRestBeats()==0 && !ScoreNoteTiming.grace(n)
                && n.kind()==ScoreNoteEvent.Kind.PITCHED;
    }

    private static ScoreBeamSource.Group proof(ScorePageInterpretation score, int m, List<Integer> row,
                                               TripleBassWitness.Ink ink, List<ScoreNoteEvent> edited) {
        if (row.size()<7 || row.size()>20) return null;
        var notes=score.notes();
        var bar=score.measures().get(m);
        var grid=new ArrayList<Column>();
        var origins=score.beamSource().noteOrigins();
        for (int i:row) {
            var n=notes.get(i);
            if (!simple(n) || n.crossStaffBeam() || origins.get(i).isEmpty()) return null;
            int x=Math.round(ink.w()*(bar.left()+(bar.right()-bar.left())*n.positionInMeasure()));
            if (grid.isEmpty() || x-grid.get(grid.size()-1).x>.7*ink.gap())
                grid.add(new Column(x,new ArrayList<>()));
            grid.get(grid.size()-1).owners.add(i);
        }
        if (grid.size()!=4) return null;
        var start=grid.get(1);
        var end=grid.get(2);
        if (start.owners.size()!=2 || end.owners.size()>4 || end.x-start.x < 1.4*ink.gap()
                || end.x-start.x>5*ink.gap()) return null;
        var first=grid.get(0);
        var last=grid.get(3);
        for (var outside:List.of(first,last)) {
            int mask=0;
            for (int i:outside.owners) {
                var n=notes.get(i);
                if (n.beamCount()>1) return null;
                mask |= 1<<n.staffIndex();
            }
            if (mask!=3) return null;
        }
        int up=-1,down=-1;
        for (int i:start.owners) {
            var n=notes.get(i);
            if (n.staffIndex()!=1 || n.beamCount()>1) return null;
            if (n.stemDirection()>0) up=i;
            if (n.stemDirection()<0) down=i;
        }
        if (up<0 || down<0 || notes.get(up).staffStep()<=notes.get(down).staffStep()) return null;
        for (int i:end.owners) {
            var n=notes.get(i);
            if (n.staffIndex()!=0 || n.stemDirection()<0 || n.beamCount()==0) return null;
        }
        var upper=notes.get(end.owners.get(0));
        int mid=Math.round(ink.h()*upper.pageY()+(.5f*upper.staffStep()-2)*ink.gap());
        if (ink.rails(first.x,start.x,mid)!=0 || ink.rails(end.x,last.x,mid)!=0
                || ink.rails(start.x,end.x,mid)!=1
                || !shaft(ink,start.x,Math.round(notes.get(up).pageY()*ink.h()),mid-Math.round(.7f*ink.gap()))) return null;
        var a=origins.get(up).orElseThrow();
        var members=new ArrayList<ScoreBeamSource.Anchor>();
        for (int i:end.owners) {
            var b=origins.get(i).orElseThrow();
            if (b.pageIndex()!=a.pageIndex() || a.equals(b) || members.contains(b)) return null;
            members.add(b);
        }
        for (int i:row) {
            var n=notes.get(i);
            if (i==up || end.owners.contains(i)) edited.set(i,n.withBeamAndStem(1,1,0).withCrossStaffBeam());
            else edited.set(i,n.withBeamAndStem(0,n.stemDirection(),1));
        }
        return new ScoreBeamSource.Group("rising-transfer:"+a.pageIndex()+":"+a.noteIndex(),
                List.of(new ScoreBeamSource.Column(List.of(a)),new ScoreBeamSource.Column(members)),
                List.of(1),List.of());
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
                                         List<PlayingTechniqueDetector.Staff> staffs) {
        if (score==null || gray==null || w<1 || h<1 || (long)w*h!=gray.length || staffs==null || staffs.size()<2
                || !score.tremoloSource().pairs().isEmpty()
                || score.meterChanges().stream().noneMatch(t -> t.numerator()==3 && t.denominator()==4)) return score;
        var gaps=staffs.stream().mapToDouble(s -> s.gap()).sorted().toArray();
        float gap=(float)gaps[gaps.length/2];
        if (!(gap>=10 && gap<=32)) return score;
        var ink=new TripleBassWitness.Ink(gray,w,h,gap);
        int count=score.measures().size();
        var notes=score.notes();
        var src=score.beamSource();
        if (src.noteOrigins().size()!=notes.size()) return score;
        var bars=new ArrayList<List<Integer>>();
        for (int m=0;m<count;m++) bars.add(new ArrayList<>());
        for (int i=0;i<notes.size();i++) {
            int m=notes.get(i).measureIndex();
            if (m<0 || m>=count) return score;
            bars.get(m).add(i);
        }
        var blocked=new BitSet();
        for (var rest:score.rests()) blocked.set(rest.measureIndex());
        var beams=src.resolve();
        for (var group:beams.groups()) for (var col:group.columns())
            for (int i:col.owners()) blocked.set(notes.get(i).measureIndex());
        for (var col:beams.detachedColumns()) for (int i:col.owners()) blocked.set(notes.get(i).measureIndex());
        var edited=new ArrayList<>(notes);
        var groups=new ArrayList<>(src.groups());
        boolean triple=false;
        for (int m=0;m<count;m++) {
            for (var meter:score.meterChanges()) if (meter.measureIndex()==m)
                triple=meter.numerator()==3 && meter.denominator()==4;
            if (!triple || blocked.get(m) || m==0 && score.openingPickup()
                    || score.measures().get(m).cadenceQuarterBeats()!=0) continue;
            var group=proof(score,m,bars.get(m),ink,edited);
            if (group!=null) groups.add(group);
        }
        if (groups.size()==src.groups().size()) return score;
        // The same physical head may have survived in two logical voices.
        // Never attach a second owner or reuse a retained group identity.
        var unique = new java.util.HashSet<ScoreBeamSource.Anchor>();
        for (var origin : src.noteOrigins()) if (origin.isPresent() && !unique.add(origin.get())) return score;
        var ids = new java.util.HashSet<String>();
        long total = src.detachedColumns().size();
        for (var group : groups) {
            if (!ids.add(group.id())) return score;
            total += group.columns().size();
        }
        if (total > ScoreBeamSource.MAX_COLUMNS) return score;
        var accepted=new ScoreBeamSource(groups,src.detachedColumns(),src.noteOrigins());
        return score.withNotes(edited,IntStream.range(0,notes.size()).boxed().toList())
                .withBeamSource(accepted).withClockContextSource(score.clockContextSource());
    }

    static void place(List<ScoreNoteEvent> row, Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> out) {
        if (row.size()<7 || row.size()>20) return;
        double from=-1,to=-1;
        for (var n:row) {
            if (!simple(n) || n.beamCount()!=(n.crossStaffBeam()?1:0)) return;
            if (!n.crossStaffBeam()) continue;
            if (n.stemDirection()!=1) return;
            if (n.staffIndex()==1) {
                if (from>=0) return;
                from=n.positionInMeasure();
            } else if (to<0) to=n.positionInMeasure();
            else if (Math.abs(n.positionInMeasure()-to)>.06) return;
        }
        if (from<.24 || from>.52 || to-from<.10 || to>.78) return;
        boolean bass=false, before=false, after=false;
        for (var n:row) if (n.staffIndex()==1 && !n.crossStaffBeam() && n.stemDirection()<0
                && Math.abs(n.positionInMeasure()-from)<.07) bass=true;
        for (var n : row) if (!n.crossStaffBeam()) {
            double x=n.positionInMeasure();
            if (x<from-.08) before=true;
            else if (x>to+.08) after=true;
            else if (n.staffIndex()!=1 || Math.abs(x-from)>.07) return;
        }
        if (!bass || !before || !after) return;
        for (var n:row) {
            double x=n.positionInMeasure();
            double beat=n.crossStaffBeam() ? n.staffIndex()==1 ? 1 : 1.5 : x<from-.08 ? 0 : x>to+.08 ? 2 : 1;
            out.put(n,new GrandStaffPulseClock.Placement(beat,n.crossStaffBeam()?.5:1,3));
        }
    }
}
