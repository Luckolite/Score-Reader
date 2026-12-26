// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;


/** Read two single-beam groups of three in a source-confirmed compound meter. */
final class CompoundEighthLanes {
    private CompoundEighthLanes() {}
    private record Head(int x, int y) {}
    private record Rail(int leftY, int rightY, double confidence) {}
    private record Pair(Rail corrected, Rail source, int stem) {}
    private record Lane(int measure, int staff, int count) {}
    private record Position(Head head, int owner, int step) {}
    private record Reading(List<Position> positions, Pair first, Pair second) {}
    private record Edit(int owner, ScoreNoteEvent note, Optional<ScoreBeamSource.Anchor> origin) {}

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
        var edited=new ArrayList<Edit>();
        for(int i=0;i<notes.size();i++) edited.add(new Edit(i,notes.get(i),beam.noteOrigins().get(i)));
        var inserted=new ArrayList<Edit>(); var editedOwners=new HashSet<Integer>();
        var proven=new HashSet<Lane>(); var readings=new LinkedHashMap<Lane,Reading>();
        var groups=new ArrayList<>(beam.groups()); var origins=beam.noteOrigins();
        int next=origins.stream().flatMap(Optional::stream).filter(a -> a.pageIndex()==page)
                .mapToInt(ScoreBeamSource.Anchor::noteIndex).max().orElse(-1)+1;
        for(var entry:lanes.entrySet()) {
            var lane=entry.getKey(); var ids=entry.getValue(); int m=lane.measure();
            if (ids.size()<4 || ids.size()>6 || m<0 || m>=score.measures().size() || m==0 && score.openingPickup()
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
            var columns=new ArrayList<Position>();
            float left=bar.left()*w, width=(bar.right()-bar.left())*w;
            for(int i:ids) {
                var n=notes.get(i);
                columns.add(new Position(new Head(Math.round(left+width*n.positionInMeasure()),Math.round(h*n.pageY())),
                        i,n.staffStep()));
            }
            var a=new LoopedDownFlags.Ink(gray,w,h,g); var b=new LoopedDownFlags.Ink(raw,w,h,g);
            if (ids.size()!=6) {
                var missing=missing(columns,a,b,row,Math.round(left),Math.round(left+width));
                if (missing.size()!=6-ids.size()) continue;
                columns.addAll(missing);
                columns.sort(Comparator.comparingInt(c -> c.head().x()));
            }
            var reading=readLane(a,b,columns);
            if (reading==null) continue;
            if(ids.size()==6) proven.add(lane);
            readings.put(lane,reading);
        }
        for(var entry:readings.entrySet()) {
            var lane=entry.getKey();var reading=entry.getValue();int m=lane.measure();
            if (!proven.contains(lane) && !proven.contains(new Lane(m-1,lane.staff(),lane.count()))
                    && !proven.contains(new Lane(m+1,lane.staff(),lane.count()))) continue;
            if (next+6>=ScoreBeamSource.MAX_NOTES) break;
            var bar=score.measures().get(m);
            for(int start:new int[]{0,3}) {
                var columns=new ArrayList<ScoreBeamSource.Column>();
                for(var pos:reading.positions().subList(start,start+3)) {
                    int i=pos.owner();
                    var original=i>=0?origins.get(i):Optional.<ScoreBeamSource.Anchor>empty();
                    var anchor=original.isPresent()?original.get():new ScoreBeamSource.Anchor(page,next++);
                    columns.add(new ScoreBeamSource.Column(List.of(anchor)));
                    var n=i>=0?notes.get(i):new ScoreNoteEvent(m,(pos.head().x()/(float)w-bar.left())/(bar.right()-bar.left()),
                            pos.step(),lane.staff(),lane.count(),pos.head().y()/(float)h,false).withClef(ScoreNoteEvent.CLEF_BASS);
                    var edit=new Edit(i,n.withBeamAndStem(1,start==0?reading.first().stem():reading.second().stem(),0),Optional.of(anchor));
                    if (i>=0) { edited.set(i,edit); editedOwners.add(i); }
                    else inserted.add(edit);
                }
                groups.add(new ScoreBeamSource.Group("compound-eighths-"+page+"-"+m+"-"+lane.staff()+"-"+start,
                        columns,List.of(1,1),List.of()));
            }
        }
        if (editedOwners.isEmpty()) return score;
        if (!inserted.isEmpty()) {
            edited.addAll(inserted);
            edited.sort(Comparator.comparingInt((Edit e) -> e.note().measureIndex())
                    .thenComparingDouble(e -> e.note().positionInMeasure()));
        }
        var owners=edited.stream().map(Edit::owner).toList();
        return score.withNotes(edited.stream().map(Edit::note).toList(),owners)
                .withBeamSource(new ScoreBeamSource(groups,beam.detachedColumns(),edited.stream().map(Edit::origin).toList()))
                .withClockContextSource(source.withoutNoteObservations(editedOwners).afterNoteInsertions(owners));
    }

    private static Reading readLane(LoopedDownFlags.Ink a,LoopedDownFlags.Ink b,List<Position> columns) {
        var heads=columns.stream().map(Position::head).toList();
        if (!regular(heads,a.gap())) return null;
        for(int start:new int[]{0,3})
            if(columns.subList(start,start+3).stream().filter(c -> c.owner()<0).count()>1) return null;
        var first=read(a,b,heads.subList(0,3));var second=read(a,b,heads.subList(3,6));
        if(first==null || second==null) return null;
        int right=heads.get(2).x(),left=heads.get(3).x();
        if(joined(a,right,left,first.corrected(),second.corrected())
                || joined(b,right,left,first.source(),second.source())) return null;
        return new Reading(columns,first,second);
    }

    private static List<Position> missing(List<Position> known,LoopedDownFlags.Ink a,LoopedDownFlags.Ink b,
            PlayingTechniqueDetector.Staff row,int left,int right) {
        float gap=a.gap();
        int first=left+a.dx(1.6),last=right-a.dx(1.4);
        int top=Math.round(row.top()-2.2f*gap),bottom=Math.round(row.bottom()+1.5f*gap);
        if(first<0 || last>a.w() || top<0 || bottom>a.h() || last-first<4*gap || last-first>55*gap) return List.of();
        var raw=bodies(b,known,first,last,top,bottom);var clean=bodies(a,known,first,last,top,bottom);
        if(raw.size()>8 || clean.size()>8) return List.of();
        var result=new ArrayList<Position>();
        for(var x:raw) {
            var matches=clean.stream().filter(y -> Math.abs(x.x()-y.x())<=.32f*gap && Math.abs(x.y()-y.y())<=.28f*gap).toList();
            if(matches.size()!=1) continue;
            var y=matches.get(0);
            int step=staffStep(known,x,y,a,b);
            if(step<0) continue;
            int cy=Math.round((x.y()+y.y())*.5f),cx=Math.round((x.x()+y.x())*.5f);
            result.add(new Position(new Head(cx,cy),-1,step));
        }
        return result;
    }

    /** Retain compact horizontally supported ink after subtracting long staff runs and narrow shafts. */
    private static List<Head> bodies(LoopedDownFlags.Ink ink,List<Position> known,int left,int right,int top,int bottom) {
        int width=right-left,height=bottom-top;
        byte[] mask=new byte[width*height];Arrays.fill(mask,(byte)255);
        int shortest=ink.dx(.24),longest=ink.dx(2.5);
        for(int y=top;y<bottom;y++) {
            int start=left;
            while(start<right) {
                if(!ink.dark(start,y,130)){start++;continue;}
                int end=start+1;
                while(end<right && ink.dark(end,y,130)) end++;
                if(end-start>=shortest && end-start<longest)
                    Arrays.fill(mask,(y-top)*width+start-left,(y-top)*width+end-left,(byte)0);
                start=end;
            }
        }
        var hits=new ArrayList<Head>();float g=ink.gap();
        new PrintedInkComponents().scan(mask,width,0,0,width,height,0,(l,t,r,b,mass)->{
            if(l==0 || t==0 || r==width || b==height || r-l<.57f*g || r-l>1.6f*g || b-t<.4f*g
                    || b-t>1.25f*g || mass<.19f*g*g || mass>1.15f*g*g) return true;
            int sx=0,sy=0,count=0;
            for(int j=t;j<b;j++) for(int i=l;i<r;i++) if(mask[j*width+i]==0){sx+=i;sy+=j;count++;}
            int x=left+Math.round(sx/(float)count), y=top+Math.round(sy/(float)count);
            if(known.stream().allMatch(n -> Math.abs(n.head().x()-x)>=2.75f*g)) hits.add(new Head(x,y));
            return hits.size()<=8;
        });
        return hits;
    }

    private static int staffStep(List<Position> known,Head raw,Head corrected,LoopedDownFlags.Ink a,LoopedDownFlags.Ink b) {
        float gap=a.gap();
        double ax=0,ay=0;
        for(var k:known){ax+=k.head().x();ay+=k.head().y()+k.step()*gap/2;}
        ax/=known.size();ay/=known.size();
        double xx=0,xy=0;
        for(var k:known) {
            double dx=k.head().x()-ax;
            xx+=dx*dx;xy+=dx*(k.head().y()+k.step()*gap/2-ay);
        }
        if(xx<=0) return -1;
        double slope=xy/xx;
        if(Math.abs(slope)>.065) return -1;
        for(var k:known) if(Math.abs(k.head().y()+k.step()*gap/2-(ay+slope*(k.head().x()-ax)))>.31*gap) return -1;
        double x=.5*(raw.x()+corrected.x()),y=.5*(raw.y()+corrected.y());
        double bottom=ay+slope*(x-ax),value=(bottom-y)*2/gap;
        int step=(int)Math.round(value),cx=(int)Math.round(x);
        if(step<0 || step>12) return -1;
        int firstLedger=(int)Math.round(bottom-5*gap);
        boolean ledgerA=ledger(a,cx,firstLedger),ledgerB=ledger(b,cx,firstLedger);
        if(Math.abs(value-9.5)<=.13 && !ledgerA && !ledgerB) return 9;
        if(Math.abs(value-step)>.48 || step>=10 && (!ledgerA || !ledgerB)) return -1;
        if(step>=12 && (!ledger(a,cx,(int)Math.round(bottom-6*gap))
                || !ledger(b,cx,(int)Math.round(bottom-6*gap)))) return -1;
        return step;
    }

    private static boolean ledger(LoopedDownFlags.Ink ink,int x,int at) {
        for(int j=at-ink.dx(.35);j<=at+ink.dx(.35);j++)
            if(ink.band(j,x-ink.dx(.9),x+ink.dx(.9),145)>=ink.dx(1.15)
                    && ink.band(j,x-ink.dx(.95),x-ink.dx(.48),145)>0
                    && ink.band(j,x+ink.dx(.48),x+ink.dx(.95),145)>0) return true;
        return false;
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
