// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Parallel manuscript beam runs corroborate heads, rail depth and a full duple clock. */
final class ParallelManuscriptLanes {
    private ParallelManuscriptLanes() {}
    private record Lane(int staff, int count) {}
    private record Hit(ScriptRailGroups.Head head, int step) {}
    private record Edit(int owner, ScoreNoteEvent note) {}
    private record Run(Lane lane, List<Hit> hits, List<Edit> edits, float gap) {}
    private static final List<Integer> EIGHTHS=List.of(1,1,1,0,1,1,1);
    private static final List<Integer> BRIDGES=List.of(1,1,1,0,1,1,1,2);

    static ScorePageInterpretation apply(ScorePageInterpretation score,byte[] gray,byte[] raw,int w,int h,
            List<PlayingTechniqueDetector.Staff> rows,int page) {
        var notes=score.notes(); var context=score.clockContextSource();
        if (page<0 || raw==null || gray==null || raw==gray || gray.length!=(long)w*h || raw.length!=gray.length
                || rows.size()<3 || notes.size()>2048 || context.noteCount()!=notes.size()) return score;
        var bound=new BitSet();
        for (var group:score.beamSource().resolve().groups())
            for (var column:group.columns()) column.owners().forEach(bound::set);
        for (var column:score.beamSource().resolve().detachedColumns()) column.owners().forEach(bound::set);
        var byBar=new HashMap<Integer,Map<Lane,List<Integer>>>();
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.staffCount()<3) continue;
            byBar.computeIfAbsent(n.measureIndex(),m -> new HashMap<>())
                    .computeIfAbsent(new Lane(n.staffIndex(),n.staffCount()),lane -> new ArrayList<>()).add(i);
        }
        var changes=new HashMap<Integer,Edit>();
        var aliases=new BitSet();
        var insertions=new ArrayList<Edit>();
        var established=new ArrayList<List<Edit>>();
        for (var bar:byBar.entrySet()) {
            int measure=bar.getKey();
            if (measure<=0 || measure>=score.measures().size() || !duple(score,measure)) continue;
            var region=score.measures().get(measure);
            // A closed neighboring lane fixes the clock independently of both beam runs.
            List<Run> selected=List.of();
            for (var middle:bar.getValue().entrySet()) {
                if (!closed(middle.getValue(),notes)) continue;
                var runs=new HashMap<Lane,Run>();
                boolean registered=score.rests().stream().anyMatch(rest -> rest.measureIndex()==measure
                        && rest.staffCount()==middle.getKey().count() && Math.abs(rest.staffIndex()-middle.getKey().staff())==1);
                for (int delta:new int[]{-1,1}) {
                    var lane=new Lane(middle.getKey().staff()+delta,middle.getKey().count());
                    var ids=bar.getValue().get(lane);
                    if (ids==null || ids.size()<5 || ids.size()>9 || ids.stream().anyMatch(i -> bound.get(i)
                            || context.ownsNote(i) || !plain(registered?notes.get(i).withLeadingRest(0):notes.get(i)))) continue;
                    var found=read(region,rows,lane,ids,notes,raw,gray,w,h,false,registered);
                    if (found!=null) runs.put(lane,found);
                }
                var top=runs.get(new Lane(middle.getKey().staff()-1,middle.getKey().count()));
                var bottom=runs.get(new Lane(middle.getKey().staff()+1,middle.getKey().count()));
                if (top==null || bottom==null || !aligned(top,bottom,(region.right()-region.left())*w)) continue;
                selected=List.of(top,bottom);
                if (registered) {
                    var a=pulseRest(score,top,w,h);
                    var b=pulseRest(score,bottom,w,h);
                    if (a==null || b==null || a!=RestClaim.CLEAR && b!=RestClaim.CLEAR || !sameShape(top,bottom)) {
                        selected=List.of();
                        continue;
                    }
                    if (a.alias()>=0 || b.alias()>=0) aliases.set(Math.max(a.alias(),b.alias()));
                    if (a.preserve()) selected=List.of(bottom);
                    if (b.preserve()) selected=List.of(top);
                }
                break;
            }
            // In parallel parts without a separate pulse witness, require
            // matching contours and both complete groups on both planes.
            if (selected.isEmpty()) for (var lane:bar.getValue().keySet()) {
                var lower=new Lane(lane.staff()+1,lane.count());
                var a=bar.getValue().get(lane);
                var b=bar.getValue().get(lower);
                if (b==null || a.size()<5 || b.size()<5 || a.size()>8 || b.size()>8
                        || a.size()+b.size()==16 || !matchingColumns(notes,a,b,region,raw,w,h)) continue;
                var pair=new ArrayList<Run>();
                for (var key:List.of(lane,lower)) {
                    var ids=bar.getValue().get(key);
                    if (ids.stream().anyMatch(i -> bound.get(i) || context.ownsNote(i)
                            || !eligible(notes.get(i)) || notes.get(i).stemDirection()>0
                            || notes.get(i).beamCount()>2 || notes.get(i).augmentationDots()!=0
                            || notes.get(i).unbeamedDurationBeats()>1)) break;
                    var run=read(region,rows,key,ids,notes,raw,gray,w,h,true,false);
                    if (run==null) break;
                    pair.add(run);
                }
                if (pair.size()!=2 || !aligned(pair.get(0),pair.get(1),(region.right()-region.left())*w)
                        || !sameShape(pair.get(0),pair.get(1))) continue;
                int first=restAlias(score,pair.get(0),raw,gray,w,h);
                int second=restAlias(score,pair.get(1),raw,gray,w,h);
                if (first < -1 || second < -1 || first>=0 && second>=0) continue;
                if (first>=0 || second>=0) aliases.set(Math.max(first,second));
                selected=pair;
                break;
            }
            for (var run:selected) {
                for (var edit:run.edits()) {
                    if (edit.owner()<0) insertions.add(edit);
                    else changes.put(edit.owner(),edit);
                }
                established.add(run.edits());
            }
        }
        if (established.isEmpty()) return score;
        var entries=new ArrayList<Edit>();
        for (int i=0;i<notes.size();i++) entries.add(changes.getOrDefault(i,new Edit(i,notes.get(i))));
        entries.addAll(insertions);
        entries.sort(Comparator.comparingInt((Edit e) -> e.note().measureIndex())
                .thenComparingDouble(e -> e.note().positionInMeasure()));
        var anchors=new ArrayList<Optional<ScoreBeamSource.Anchor>>(entries.size());
        var editing=new java.util.IdentityHashMap<Edit,ScoreBeamSource.Anchor>();
        var existing=score.beamSource();
        int next=existing.noteOrigins().stream().flatMap(Optional::stream).filter(a -> a.pageIndex()==page)
                .mapToInt(ScoreBeamSource.Anchor::noteIndex).max().orElse(-1)+1;
        if (next+established.size()*9>=ScoreBeamSource.MAX_NOTES) return score;
        for (var e:entries) {
            var original=e.owner()<0 ? Optional.<ScoreBeamSource.Anchor>empty():existing.noteOrigins().get(e.owner());
            if (e.owner()<0 || changes.containsKey(e.owner())) {
                var anchor=original.orElse(new ScoreBeamSource.Anchor(page,next++));
                if (anchor.pageIndex()!=page) return score;
                anchors.add(Optional.of(anchor)); editing.put(e,anchor);
            } else anchors.add(original);
        }
        var groups=new ArrayList<>(existing.groups());
        for (var lane:established) {
            var key=lane.get(0).note();
            for (int start:new int[]{0,4}) {
                int end=start==0?4:lane.size();
                var columns=lane.subList(start,end).stream()
                        .map(e -> new ScoreBeamSource.Column(List.of(editing.get(e)))).toList();
                groups.add(new ScoreBeamSource.Group("parallel-rail-"+page+"-"+key.measureIndex()+"-"+key.staffIndex()+"-"+start,
                        columns,BRIDGES.subList(start,end-1).stream().map(depth -> (1 << depth)-1).toList(),List.of()));
            }
        }
        var owners=entries.stream().map(Edit::owner).toList();
        var result=score.withNotes(entries.stream().map(Edit::note).toList(),owners)
                .withBeamSource(new ScoreBeamSource(groups,existing.detachedColumns(),anchors));
        var revised=context;
        if (!aliases.isEmpty()) {
            var kept=new ArrayList<ScoreRestEvent>();
            for (int i=0;i<score.rests().size();i++) if (!aliases.get(i)) kept.add(score.rests().get(i));
            result=result.withRests(kept);
            revised=context.withoutRestAliases(aliases).withRestCount(kept.size());
        }
        return result.withClockContextSource(revised.withoutNoteObservations(changes.keySet()).afterNoteInsertions(owners));
    }

    private static boolean closed(List<Integer> ids,List<ScoreNoteEvent> notes) {
        if (ids.size()!=3) return false;
        var ordered=ids.stream().map(notes::get).sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).toList();
        return ScoreNoteTiming.writtenDurationBeats(ordered.get(0))==2
                && ScoreNoteTiming.writtenDurationBeats(ordered.get(1))==1.5
                && ScoreNoteTiming.writtenDurationBeats(ordered.get(2))==.5
                && ordered.stream().allMatch(n -> plain(n) && n.stemDirection()==-1);
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.kind()==ScoreNoteEvent.Kind.PITCHED && n.visualSize()==ScoreNoteEvent.VisualSize.FULL
                && n.tupletDivisor()==1 && !n.crossStaffBeam() && !n.tiedFromPrevious() && n.boundaryTies()==0
                && n.augmentationDots()<=1 && n.leadingRestBeats()==0 && n.followingRestBeats()==0
                && n.articulations()==0 && n.harmonicSemitones()==0 && n.openStringTouch()==null;
    }

    private static boolean duple(ScorePageInterpretation score,int m) {
        if (score.measures().get(m).cadenceQuarterBeats()!=0) return false;
        ScoreMeterChange meter=null;
        for (var mark:score.meterChanges()) if (mark.measureIndex()<=m) meter=mark;
        return meter==null || meter.quarterBeats()==4;
    }

    private static boolean eligible(ScoreNoteEvent n) {
        if (n.leadingRestBeats()==0) return plain(n);
        return n.leadingRestBeats()<=.5 && plain(n.withLeadingRest(0));
    }

    // A missing column can have been classified as a short rest. Only
    // reassign it when the first surviving note claims the matching rest
    // and the rest footprint contains a single stem on both planes.
    private static int restAlias(ScorePageInterpretation score,Run run,byte[] raw,byte[] gray,int w,int h) {
        int measure=run.edits().get(0).note().measureIndex();
        int claimed=-1,alias=-1;
        for (int i=0;i<run.edits().size();i++) {
            int owner=run.edits().get(i).owner();
            if (owner<0 || score.notes().get(owner).leadingRestBeats()==0) continue;
            if (claimed!=-1 || i==0 || run.edits().get(i-1).owner()>=0) return -2;
            claimed=i;
        }
        var region=score.measures().get(measure);
        for (int i=0;i<score.rests().size();i++) {
            var rest=score.rests().get(i);
            if (rest.measureIndex()!=measure || rest.staffIndex()!=run.lane().staff()) continue;
            if (claimed<0 || alias!=-1 || rest.staffCount()!=run.lane().count() || rest.isFullMeasure()
                    || rest.durationBeats()!=score.notes().get(run.edits().get(claimed).owner()).leadingRestBeats()
                    || i>=score.clockContextSource().restCount() || score.clockContextSource().ownsRest(i,measure)) return -2;
            var head=run.hits().get(claimed-1).head();
            float x=w*(region.left()+rest.positionInMeasure()*(region.right()-region.left()));
            float y=rest.pageY()*h;
            float gap=run.gap();
            if (Math.abs(x-head.x())>.35f*gap || y-head.y()<.6f*gap || y-head.y()>1.5f*gap
                    || !bareShaft(new LoopedDownFlags.Ink(raw,w,h,gap),head,false)
                    || !bareShaft(new LoopedDownFlags.Ink(gray,w,h,gap),head,true)) return -2;
            alias=i;
        }
        return claimed>=0 && alias<0?-2:alias;
    }

    private record RestClaim(int alias,boolean preserve) {
        static final RestClaim CLEAR=new RestClaim(-1,false);
        static final RestClaim PRESERVE=new RestClaim(-1,true);
    }

    // A head claimed as a rest can be recovered only on a fully registered
    // paired run. A separate mark before the first head remains untouched.
    private static RestClaim pulseRest(ScorePageInterpretation score,Run run,int w,int h) {
        var edits=run.edits();
        int measure=edits.get(0).note().measureIndex(),claimed=-1;
        for (int i=0;i<edits.size();i++) {
            int id=edits.get(i).owner();
            if (id<0 || score.notes().get(id).leadingRestBeats()==0) continue;
            if (claimed>=0 || i>1) return null;
            claimed=i;
        }
        var region=score.measures().get(measure);
        RestClaim choice=RestClaim.CLEAR;
        for (int i=0;i<score.rests().size();i++) {
            var rest=score.rests().get(i);
            if (rest.measureIndex()!=measure || rest.staffIndex()!=run.lane().staff()) continue;
            if (claimed<0 || choice!=RestClaim.CLEAR || rest.staffCount()!=run.lane().count() || rest.isFullMeasure()
                    || rest.durationBeats()!=score.notes().get(edits.get(claimed).owner()).leadingRestBeats()
                    || i>=score.clockContextSource().restCount() || score.clockContextSource().ownsRest(i,measure)) return null;
            var head=run.hits().get(0).head();
            float x=w*(region.left()+rest.positionInMeasure()*(region.right()-region.left()));
            float gap=run.gap();
            if (claimed==0 && x<head.x()-gap) choice=RestClaim.PRESERVE;
            else if (claimed==1 && edits.get(0).owner()<0 && rest.durationBeats()==.5
                    && rest.pageHeight()*h<1.75f*gap && Math.abs(x-head.x())<.35f*gap
                    && Math.abs(rest.pageY()*h-head.y())<.35f*gap) choice=new RestClaim(i,false);
            else return null;
        }
        return claimed>=0 && choice==RestClaim.CLEAR?null:choice;
    }

    private static boolean bareShaft(LoopedDownFlags.Ink ink,ScriptRailGroups.Head head,boolean prepared) {
        for (int j=ink.dx(.68);j<=ink.dx(1.8);j++) {
            int row=head.y()+j,left=head.x()-ink.dx(.6),right=head.x()+ink.dx(.65);
            if (ink.band(row,left,right,185)==0) return false;
            if (ink.band(row,left,right,130)>.38f*ink.gap()
                    && (!prepared || ink.band(row,head.x()-ink.dx(1.45),head.x()-ink.dx(.88),175)<.45f*ink.gap()
                    || ink.band(row,head.x()+ink.dx(.88),head.x()+ink.dx(1.45),175)<.45f*ink.gap())) return false;
        }
        return true;
    }

    private static boolean matchingColumns(List<ScoreNoteEvent> notes,List<Integer> a,List<Integer> b,
            MeasureRegion region,byte[] raw,int w,int h) {
        // Only inspect a pair of rows with actual dark head centers at
        // shared positions. Skip mask noise before scanning the whole staff.
        int matches=0;
        for (int i:a) {
            var p=notes.get(i);
            if (p.beamCount()==0 || !center(p,region,raw,w,h)) continue;
            for (int j:b) {
                var q=notes.get(j);
                if (q.beamCount()>0 && Math.abs(p.positionInMeasure()-q.positionInMeasure())<.04f
                        && center(q,region,raw,w,h)) {
                    if (++matches>=3) return true;
                    break;
                }
            }
        }
        return false;
    }

    private static boolean center(ScoreNoteEvent n,MeasureRegion region,byte[] raw,int w,int h) {
        int x=Math.round(w*(region.left()+n.positionInMeasure()*(region.right()-region.left())));
        int y=Math.round(h*n.pageY());
        return x>=0 && x<w && y>=0 && y<h && (raw[y*w+x]&255)<130;
    }

    private static boolean sameShape(Run a,Run b) {
        int delta=a.hits().get(0).step()-b.hits().get(0).step();
        for (int i=1;i<a.hits().size();i++)
            if (a.hits().get(i).step()-b.hits().get(i).step()!=delta) return false;
        return true;
    }

    private static List<Hit> sourceHits(byte[] raw,int w,int h,PlayingTechniqueDetector.Staff row,List<Hit> hits,
            float gap,List<Integer> pattern) {
        var ink=new LoopedDownFlags.Ink(raw,w,h,gap);
        var detector=new ScriptRailGroups.Reader(ink,row.top(),gap,true);
        var heads=hits.stream().map(Hit::head).toList();
        if (!bridges(detector,heads,pattern)) return List.of();
        var result=new ArrayList<Hit>();
        for (var head:heads) {
            int x=head.x(),y=head.y();
            if (ink.mass(x,y)<55) return List.of();
            int support=0;
            for (int j=ink.dx(.6);j<=ink.dx(1.85);j++)
                if (ink.band(y+j,x-ink.dx(.25),x+ink.dx(.55),165)>0) support++;
            if (support<(pattern==EIGHTHS?gap:Math.round(gap))) return List.of();
            result.add(new Hit(head,ink.localStep(x,y,row.top())));
        }
        return result;
    }

    private static Run read(MeasureRegion region,List<PlayingTechniqueDetector.Staff> rows,Lane lane,
            List<Integer> ids,List<ScoreNoteEvent> notes,byte[] raw,byte[] gray,int w,int h,boolean even,boolean registered) {
        int clef=notes.get(ids.get(0)).clefBottomDiatonic();
        if (ids.stream().anyMatch(i -> notes.get(i).clefBottomDiatonic()!=clef)) return null;
        float start=region.left()*w,span=(region.right()-region.left())*w;
        for (var row:rows) {
            if (row.index()!=lane.staff() || row.count()!=lane.count() || row.gap()<9 || row.gap()>25
                    || ids.stream().anyMatch(i -> Math.abs(notes.get(i).pageY()*h-(row.top()+2*row.gap()))>4.6f*row.gap())) continue;
            // Most incomplete rows are ordinary engraving. Reject those
            // cheaply before opening a multi-scale manuscript scan.
            if (even) {
                var ink=new LoopedDownFlags.Ink(raw,w,h,row.gap());
                int seen=0;
                for (int id:ids) {
                    var n=notes.get(id);
                    int x=Math.round(start+span*n.positionInMeasure()), y=Math.round(n.pageY()*h);
                    if (ink.mass(x,y)<50) continue;
                    int shaft=0;
                    for (int j=ink.dx(.65);j<ink.dx(1.9);j++)
                        if (ink.band(y+j,x-ink.dx(.15),x+ink.dx(.25),165)>0) shaft++;
                    if (shaft>=row.gap() && ++seen>=4) break;
                }
                if (seen<4) return null;
            }
            var pattern=even?EIGHTHS:BRIDGES;

            // In a rest dispute use the same physical gap for the two scans.
            // The raw raster must confirm every body, stem and bridge.
            var scan=readPlane(gray,w,h,row,start,span,true,pattern,registered);
            var corrected=scan.hits();
            if (corrected.isEmpty()) return null;
            var source=even || registered?sourceHits(raw,w,h,row,corrected,even?row.gap():scan.gap(),pattern)
                    :readPlane(raw,w,h,row,start,span,false,pattern,false).hits();
            if (source.size()!=corrected.size()) return null;
            var used=new BitSet(); var edits=new ArrayList<Edit>();
            for (int column=0;column<corrected.size();column++) {
                var original=source.get(column);var hit=corrected.get(column);var a=hit.head();var b=original.head();
                if (Math.abs(a.x()-b.x())>.28f*row.gap() || Math.abs(a.y()-b.y())>.28f*row.gap()
                        || original.step()>=0 && original.step()!=hit.step()) return null;
                int owner=-1;
                for (int id:ids) {
                    var n=notes.get(id);
                    if (Math.abs(start+span*n.positionInMeasure()-a.x())>.48f*row.gap()
                            || Math.abs(n.pageY()*h-a.y())>.44f*row.gap()) continue;
                    if (owner>=0 || used.get(id) || hit.step()>=0 && Math.abs(n.staffStep()-hit.step())>1) return null;
                    owner=id;
                }
                if (hit.step()<0) {
                    // Preserve a known pitch when local rules are obscured.
                    // Never infer a new pitch from the other part.
                    if (owner<0 || !registered) return null;
                    hit=new Hit(a,notes.get(owner).staffStep());
                    corrected.set(column,hit);
                }
                int beams=!even && column>=7?2:1;
                var n=owner<0?new ScoreNoteEvent(notes.get(ids.get(0)).measureIndex(),(a.x()-start)/span,hit.step(),
                        lane.staff(),lane.count(),a.y()/(float)h,false).withClef(clef)
                        :notes.get(owner).withStaffStep(hit.step());
                if (owner>=0) used.set(owner);
                if (n.leadingRestBeats()!=0) n=n.withLeadingRest(0);
                edits.add(new Edit(owner,n.withBeamDotsAndStem(beams,0,-1,0)));
            }
            return used.cardinality()==ids.size()?new Run(lane,corrected,edits,row.gap()):null;
        }
        return null;
    }

    private record Scan(List<Hit> hits,float gap) {}

    private static Scan readPlane(byte[] raster,int w,int h,PlayingTechniqueDetector.Staff row,
            float start,float span,boolean requirePitch,List<Integer> pattern,boolean registered) {
        for (float scale:new float[]{1,1.04f,.96f,1.08f}) {
            float gap=row.gap()*scale;
            var ink=new LoopedDownFlags.Ink(raster,w,h,gap);
            var detector=new ScriptRailGroups.Reader(ink,row.top(),gap,true);
            var heads=detector.read(Math.round(start+.7f*gap),Math.round(start+span-1.4f*gap)).stream()
                    .filter(n -> n.dir()==1 && n.y()<row.bottom()+.55f*gap).toList();
            if (!bridges(detector,heads,pattern)) continue;
            var hits=heads.stream().map(head -> new Hit(head,ink.localStep(head.x(),head.y(),row.top()))).toList();
            if (!requirePitch || hits.stream().allMatch(hit -> hit.step()>=0)) return new Scan(hits,gap);
            if (registered) return new Scan(new ArrayList<>(hits),gap);
        }
        return new Scan(List.of(),row.gap());
    }

    private static boolean bridges(ScriptRailGroups.Reader reader,List<ScriptRailGroups.Head> heads,List<Integer> pattern) {
        if (heads.size()!=pattern.size()+1) return false;
        for (int i=0;i<pattern.size();i++) if (reader.bridges(heads.get(i),heads.get(i+1))!=pattern.get(i)) return false;
        return true;
    }

    private static boolean aligned(Run a,Run b,float span) {
        for (int i=0;i<a.hits().size();i++) if (Math.abs(a.hits().get(i).head().x()-b.hits().get(i).head().x())>.048f*span) return false;
        return true;
    }

    static void place(ScorePageInterpretation score,Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> placements) {
        var lanes=new HashMap<String,List<ScoreBeamSource.ResolvedGroup>>();
        for (var group:score.beamSource().resolve().groups())
            if (group.source().id().startsWith("parallel-rail-")) {
                String id=group.source().id();
                lanes.computeIfAbsent(id.substring(0,id.lastIndexOf('-')),k -> new ArrayList<>()).add(group);
            }
        for (var lane:lanes.values()) {
            if (lane.size()!=2) continue;
            lane.sort(Comparator.comparing(group -> group.source().id()));
            boolean even=lane.get(1).source().bridges().equals(List.of(1,1,1));
            if (!lane.get(0).source().bridges().equals(List.of(1,1,1))
                    || !even && !lane.get(1).source().bridges().equals(List.of(1,1,1,3))) continue;
            var notes=lane.stream().flatMap(group -> group.columns().stream()).map(column ->
                    column.owners().size()==1?score.notes().get(column.owners().get(0)):null).toList();
            if (notes.size()!=(even?8:9) || notes.stream().anyMatch(n -> n==null || placements.containsKey(n))) continue;
            double onset=0;
            for (int i=0;i<notes.size();i++) {
                double duration=!even && i>=7?.25:.5;
                placements.put(notes.get(i),new GrandStaffPulseClock.Placement(onset,duration,4));
                onset+=duration;
            }
        }
    }
}
