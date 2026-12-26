// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import java.util.stream.IntStream;

/** Read two single-beam groups of three in a source-confirmed compound meter. */
final class CompoundEighthLanes {
    private CompoundEighthLanes() {}
    private record Head(int x, int y) {}
    private record Rail(int leftY, int rightY, double confidence) {}
    private record Pair(Rail corrected, Rail source, int stem) {}
    private record Lane(int measure, int staff, int count) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] gray, byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> rows, int page) {
        var notes=score.notes(); var source=score.clockContextSource();
        if (page<0 || rows.size()<3 || notes.size()>2048 || raw==null || gray==null || raw==gray
                || gray.length!=(long)w*h || raw.length!=gray.length || source.noteCount()!=notes.size()) return score;
        var lanes=new LinkedHashMap<Lane,List<Integer>>();
        for(int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.staffCount()<3) continue;
            lanes.computeIfAbsent(new Lane(n.measureIndex(),n.staffIndex(),n.staffCount()),key -> new ArrayList<>()).add(i);
        }
        var blocked=new BitSet();
        var beam=score.beamSource(); var resolved=beam.resolve();
        for(var g:resolved.groups()) for(var col:g.columns()) col.owners().forEach(blocked::set);
        for(var col:resolved.detachedColumns()) col.owners().forEach(blocked::set);
        var edited=new ArrayList<>(notes); var editedOwners=new HashSet<Integer>();
        var groups=new ArrayList<>(beam.groups()); var origins=new ArrayList<>(beam.noteOrigins());
        int next=origins.stream().flatMap(Optional::stream).filter(a -> a.pageIndex()==page)
                .mapToInt(ScoreBeamSource.Anchor::noteIndex).max().orElse(-1)+1;
        for(var entry:lanes.entrySet()) {
            var lane=entry.getKey(); var ids=entry.getValue(); int m=lane.measure();
            if (ids.size()!=6 || m<0 || m>=score.measures().size() || m==0 && score.openingPickup()
                    || !compound(score,inherited,m) || ids.stream().anyMatch(i -> blocked.get(i) || source.ownsNote(i)
                        || !plain(notes.get(i)) || origins.get(i).isPresent() && origins.get(i).get().pageIndex()!=page)
                    || score.rests().stream().anyMatch(r -> r.measureIndex()==m && r.staffIndex()==lane.staff()
                        && r.staffCount()==lane.count()) || next+6>=ScoreBeamSource.MAX_NOTES) continue;
            var bar=score.measures().get(m);
            if (bar.cadenceQuarterBeats()!=0) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var row=rows.stream().filter(r -> r.index()==lane.staff() && r.count()==lane.count()
                    && ids.stream().allMatch(i -> notes.get(i).pageY()*h >= r.top()-2*r.gap()
                        && notes.get(i).pageY()*h <= r.bottom()+2*r.gap())).findFirst().orElse(null);
            if (row==null || row.gap()<9 || row.gap()>26) continue;
            float g=row.gap();
            var heads=ids.stream().map(notes::get).map(n -> new Head(
                    Math.round(w*(bar.left()+(bar.right()-bar.left())*n.positionInMeasure())),Math.round(h*n.pageY()))).toList();
            if (!regular(heads,g)) continue;
            var a=new LoopedDownFlags.Ink(gray,w,h,g); var b=new LoopedDownFlags.Ink(raw,w,h,g);
            var first=read(a,b,heads.subList(0,3)); var second=read(a,b,heads.subList(3,6));
            int right=heads.get(2).x(),left=heads.get(3).x();
            if (first==null || second==null || joined(a,right,left,first.corrected(),second.corrected())
                    || joined(b,right,left,first.source(),second.source())) continue;
            for(int start:new int[]{0,3}) {
                var columns=new ArrayList<ScoreBeamSource.Column>();
                for(int i:ids.subList(start,start+3)) {
                    var original=origins.get(i);
                    var anchor=original.isPresent()?original.get():new ScoreBeamSource.Anchor(page,next++);
                    origins.set(i,Optional.of(anchor));
                    columns.add(new ScoreBeamSource.Column(List.of(anchor)));
                    edited.set(i,notes.get(i).withBeamAndStem(1,start==0?first.stem():second.stem(),0));
                    editedOwners.add(i);
                }
                groups.add(new ScoreBeamSource.Group("compound-eighths-"+page+"-"+m+"-"+lane.staff()+"-"+start,
                        columns,List.of(1,1),List.of()));
            }
        }
        return editedOwners.isEmpty()?score:score.withNotes(edited,IntStream.range(0,notes.size()).boxed().toList())
                .withBeamSource(new ScoreBeamSource(groups,beam.detachedColumns(),origins))
                .withClockContextSource(source.withoutNoteObservations(editedOwners));
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.kind()==ScoreNoteEvent.Kind.PITCHED && n.clefBottomDiatonic()==ScoreNoteEvent.CLEF_BASS
                && n.visualSize()==ScoreNoteEvent.VisualSize.FULL && n.tupletDivisor()==1 && n.augmentationDots()==0
                && !n.crossStaffBeam() && !n.tiedFromPrevious() && n.boundaryTies()==0
                && n.leadingRestBeats()==0 && n.followingRestBeats()==0 && !ScoreNoteTiming.grace(n)
                && n.harmonicSemitones()==0 && n.unbeamedDurationBeats()<=1;
    }

    private static boolean compound(ScorePageInterpretation score,ScoreMeterChange initial,int bar) {
        var meter=initial;
        for(var change:score.meterChanges()) if(change.measureIndex()<=bar) meter=change;
        return meter!=null && meter.numerator()==6 && meter.denominator()==8;
    }

    private static boolean regular(List<Head> h,float g) {
        for(int i=1;i<h.size();i++) {
            int dx=h.get(i).x()-h.get(i-1).x();
            if(dx<2.75f*g || dx>9*g) return false;
        }
        return true;
    }

    private static Pair read(LoopedDownFlags.Ink a,LoopedDownFlags.Ink b,List<Head> heads) {
        Pair result=null;
        for(int d:new int[]{-1,1}) {
            var x=rail(a,heads,d); var y=rail(b,heads,d);
            if(x==null || y==null || Math.abs(x.leftY()-y.leftY())>.5f*a.gap()
                    || Math.abs(x.rightY()-y.rightY())>.5f*a.gap()) continue;
            if(result!=null) return null;
            result=new Pair(x,y,-d);
        }
        return result;
    }

    private static boolean joined(LoopedDownFlags.Ink ink,int right,int left,Rail a,Rail b) {
        double slope=(b.leftY()-a.rightY())/(double)(left-right);
        return Math.abs(slope)<=.53 && coverage(ink,right,left,a.rightY(),slope)>=.72;
    }

    private static Rail rail(LoopedDownFlags.Ink ink,List<Head> heads,int d) {
        var a=heads.get(0);var b=heads.get(1);var c=heads.get(2);int span=c.x()-a.x();
        int step=Math.max(1,ink.dx(.16));
        Rail best=null;
        for(int depth=ink.dx(1.95);depth<=ink.dx(4.7);depth+=step) {
            int ay=a.y()+d*depth;
            for(int end=ink.dx(1.95);end<=ink.dx(4.7);end+=step) {
                int cy=c.y()+d*end;
                double slope=(cy-ay)/(double)span;
                if(Math.abs(slope)<.09 || Math.abs(slope)>.50) continue;
                double rail=coverage(ink,a.x(),c.x(),ay,slope);
                if(rail<.87) continue;
                double u=shaft(ink,a,ay,d),v=shaft(ink,b,ay+(int)Math.round(slope*(b.x()-a.x())),d),t=shaft(ink,c,cy,d);
                double value=rail+u+v+t;
                if(Math.min(u,Math.min(v,t))<.66 || best!=null && best.confidence()>=value) continue;
                best=new Rail(ay,cy,value);
            }
        }
        if(best==null) return null;
        double slope=(best.rightY()-best.leftY())/(double)span;
        for(int offset=ink.dx(.57);offset<=ink.dx(1.25);offset+=step)
            if(secondRail(ink,a.x(),c.x(),best.leftY(),slope,offset)
                    || secondRail(ink,a.x(),c.x(),best.leftY(),slope,-offset)) return null;
        return best;
    }

    private static boolean secondRail(LoopedDownFlags.Ink ink,int x,int right,int y,double slope,int offset) {
        int hits=0, samples=0;
        // A thick single rail can cover both samples; require a light valley between them.
        for(int u=x+ink.dx(.8);u<right-ink.dx(.8);u+=Math.max(1,ink.dx(.32))) {
            int v=y+(int)Math.round(slope*(u-x));
            samples++;
            if (ink.dark(u,v,150) && ink.dark(u,v+offset,150)
                    && !ink.dark(u,v+offset/2,190)) hits++;
        }
        return hits >= .65 * samples;
    }

    private static double coverage(LoopedDownFlags.Ink ink,int x,int right,int y,double slope) {
        int points=0, hits=0;
        for(int u=x+ink.dx(.60);u<=right-ink.dx(.60);u+=Math.max(1,ink.dx(.32))) {
            int v=y+(int)Math.round(slope*(u-x));points++;
            for(int k=-ink.dx(.16);k<=ink.dx(.16);k++) if(ink.dark(u,v+k,150)) { hits++; break; }
        }
        return hits/(double)points;
    }

    private static double shaft(LoopedDownFlags.Ink ink,Head head,int beamY,int direction) {
        int from=head.y()+direction*ink.dx(.40);
        int min=Math.min(from,beamY), max=Math.max(from,beamY), best=0;
        for(int x=head.x()-ink.dx(.50);x<=head.x()+ink.dx(.90);x++) {
            int hits=0;
            for(int y=min;y<=max;y++) if(ink.band(y,x-1,x+1,165)>0) hits++;
            best=Math.max(hits,best);
        }
        return best/(double)(max-min+1);
    }

    static void place(ScorePageInterpretation score,Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> placements) {
        var lanes=new HashMap<String,List<ScoreBeamSource.ResolvedGroup>>();
        for(var group:score.beamSource().resolve().groups()) {
            String id=group.source().id();
            if(id.startsWith("compound-eighths-") && group.source().bridges().equals(List.of(1,1)))
                lanes.computeIfAbsent(id.substring(0,id.lastIndexOf('-')),key -> new ArrayList<>()).add(group);
        }
        for(var groups:lanes.values()) {
            if(groups.size()!=2) continue;
            groups.sort(Comparator.comparing(g -> g.source().id()));
            var owners=groups.stream().flatMap(g -> g.columns().stream()).toList();
            if(owners.size()!=6 || owners.stream().anyMatch(c -> !c.usable() || c.owners().size()!=1)) continue;
            for(int i=0;i<owners.size();i++) placements.put(score.notes().get(owners.get(i).owners().get(0)),
                    new GrandStaffPulseClock.Placement(i*.5,.5,3));
        }
    }
}
