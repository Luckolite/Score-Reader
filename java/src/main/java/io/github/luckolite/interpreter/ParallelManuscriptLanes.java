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
    private record Run(Lane lane, List<Hit> hits, List<Edit> edits) {}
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
        var insertions=new ArrayList<Edit>();
        var established=new ArrayList<List<Edit>>();
        for (var bar:byBar.entrySet()) {
            int measure=bar.getKey();
            if (measure<=0 || measure>=score.measures().size() || !duple(score,measure)) continue;
            var region=score.measures().get(measure);
            // A closed neighboring lane fixes the clock independently of both beam runs.
            var runs=new HashMap<Lane,Run>();
            for (var middle:bar.getValue().entrySet()) {
                if (!closed(middle.getValue(),notes)) continue;
                for (int delta:new int[]{-1,1}) {
                    var lane=new Lane(middle.getKey().staff()+delta,middle.getKey().count());
                    if (runs.containsKey(lane)) continue;
                    var ids=bar.getValue().get(lane);
                    if (ids==null || ids.size()<5 || ids.size()>9 || ids.stream().anyMatch(i -> bound.get(i)
                            || context.ownsNote(i) || !plain(notes.get(i)))
                            || score.rests().stream().anyMatch(r -> r.measureIndex()==measure
                                && r.staffIndex()==lane.staff() && r.staffCount()==lane.count())) continue;
                    var found=read(region,rows,lane,ids,notes,raw,gray,w,h);
                    if (found!=null) runs.put(lane,found);
                }
                var top=runs.get(new Lane(middle.getKey().staff()-1,middle.getKey().count()));
                var bottom=runs.get(new Lane(middle.getKey().staff()+1,middle.getKey().count()));
                if (top==null || bottom==null || !aligned(top,bottom,(region.right()-region.left())*w)) continue;
                for (var run:List.of(top,bottom)) {
                    for (var edit:run.edits()) {
                        if (edit.owner()<0) insertions.add(edit);
                        else changes.put(edit.owner(),edit);
                    }
                    established.add(run.edits());
                }
                break;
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
                int end=start==0?4:9;
                var columns=lane.subList(start,end).stream()
                        .map(e -> new ScoreBeamSource.Column(List.of(editing.get(e)))).toList();
                groups.add(new ScoreBeamSource.Group("parallel-rail-"+page+"-"+key.measureIndex()+"-"+key.staffIndex()+"-"+start,
                        columns,BRIDGES.subList(start,end-1).stream().map(depth -> (1 << depth)-1).toList(),List.of()));
            }
        }
        var owners=entries.stream().map(Edit::owner).toList();
        return score.withNotes(entries.stream().map(Edit::note).toList(),owners)
                .withBeamSource(new ScoreBeamSource(groups,existing.detachedColumns(),anchors))
                .withClockContextSource(context.withoutNoteObservations(changes.keySet()).afterNoteInsertions(owners));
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

    private static Run read(MeasureRegion region,List<PlayingTechniqueDetector.Staff> rows,Lane lane,
            List<Integer> ids,List<ScoreNoteEvent> notes,byte[] raw,byte[] gray,int w,int h) {
        int clef=notes.get(ids.get(0)).clefBottomDiatonic();
        if (ids.stream().anyMatch(i -> notes.get(i).clefBottomDiatonic()!=clef)) return null;
        float start=region.left()*w,span=(region.right()-region.left())*w;
        for (var row:rows) {
            if (row.index()!=lane.staff() || row.count()!=lane.count() || row.gap()<9 || row.gap()>25
                    || ids.stream().anyMatch(i -> Math.abs(notes.get(i).pageY()*h-(row.top()+2*row.gap()))>4.6f*row.gap())) continue;
            var source=readPlane(raw,w,h,row,start,span,false);
            var corrected=readPlane(gray,w,h,row,start,span,true);
            if (source.size()!=9 || corrected.size()!=9) return null;
            var used=new BitSet(); var edits=new ArrayList<Edit>();
            for (int column=0;column<9;column++) {
                var original=source.get(column);var hit=corrected.get(column);var a=hit.head();var b=original.head();
                if (Math.abs(a.x()-b.x())>.28f*row.gap() || Math.abs(a.y()-b.y())>.28f*row.gap()
                        || hit.step()<0 || original.step()>=0 && original.step()!=hit.step()) return null;
                int owner=-1;
                for (int id:ids) {
                    var n=notes.get(id);
                    if (Math.abs(start+span*n.positionInMeasure()-a.x())>.48f*row.gap()
                            || Math.abs(n.pageY()*h-a.y())>.44f*row.gap()) continue;
                    if (owner>=0 || used.get(id) || Math.abs(n.staffStep()-hit.step())>1) return null;
                    owner=id;
                }
                int beams=column>=7?2:1;
                var n=owner<0?new ScoreNoteEvent(notes.get(ids.get(0)).measureIndex(),(a.x()-start)/span,hit.step(),
                        lane.staff(),lane.count(),a.y()/(float)h,false).withClef(clef)
                        :notes.get(owner).withStaffStep(hit.step());
                if (owner>=0) used.set(owner);
                edits.add(new Edit(owner,n.withBeamDotsAndStem(beams,0,-1,0)));
            }
            return used.cardinality()==ids.size()?new Run(lane,corrected,edits):null;
        }
        return null;
    }

    private static List<Hit> readPlane(byte[] raster,int w,int h,PlayingTechniqueDetector.Staff row,
            float start,float span,boolean requirePitch) {
        for (float scale:new float[]{1,1.04f,.96f,1.08f}) {
            float gap=row.gap()*scale;
            var ink=new LoopedDownFlags.Ink(raster,w,h,gap);
            var detector=new ScriptRailGroups.Reader(ink,row.top(),gap,true);
            var heads=detector.read(Math.round(start+.7f*gap),Math.round(start+span-1.4f*gap)).stream()
                    .filter(n -> n.dir()==1 && n.y()<row.bottom()+.55f*gap).toList();
            if (!bridges(detector,heads)) continue;
            var hits=heads.stream().map(head -> new Hit(head,ink.localStep(head.x(),head.y(),row.top()))).toList();
            if (!requirePitch || hits.stream().allMatch(hit -> hit.step()>=0)) return hits;
        }
        return List.of();
    }

    private static boolean bridges(ScriptRailGroups.Reader reader,List<ScriptRailGroups.Head> heads) {
        if (heads.size()!=9) return false;
        for (int i=0;i<8;i++) if (reader.bridges(heads.get(i),heads.get(i+1))!=BRIDGES.get(i)) return false;
        return true;
    }

    private static boolean aligned(Run a,Run b,float span) {
        for (int i=0;i<9;i++) if (Math.abs(a.hits().get(i).head().x()-b.hits().get(i).head().x())>.048f*span) return false;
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
            if (!lane.get(0).source().bridges().equals(List.of(1,1,1))
                    || !lane.get(1).source().bridges().equals(List.of(1,1,1,3))) continue;
            var notes=lane.stream().flatMap(group -> group.columns().stream()).map(column ->
                    column.owners().size()==1?score.notes().get(column.owners().get(0)):null).toList();
            if (notes.size()!=9 || notes.stream().anyMatch(n -> n==null || placements.containsKey(n))) continue;
            double onset=0;
            for (int i=0;i<notes.size();i++) {
                double duration=i>=7?.25:.5;
                placements.put(notes.get(i),new GrandStaffPulseClock.Placement(onset,duration,4));
                onset+=duration;
            }
        }
    }
}
