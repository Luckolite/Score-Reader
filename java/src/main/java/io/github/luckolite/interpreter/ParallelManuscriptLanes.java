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
        var bound=beamOwners(score);
        var byBar=new HashMap<Integer,Map<Lane,List<Integer>>>();
        var mixed=new BitSet();
        var unresolved=new BitSet();
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.staffCount()<3) continue;
            int m=n.measureIndex();
            if (m>=0 && m<score.measures().size()) {
                if (n.stemDirection()>0 && n.beamCount()>0) mixed.set(m);
                if (n.stemDirection()==0 && (n.beamCount()>1 || n.unbeamedDurationBeats()>=2)) unresolved.set(m);
            }
            byBar.computeIfAbsent(m,key -> new HashMap<>())
                    .computeIfAbsent(new Lane(n.staffIndex(),n.staffCount()),lane -> new ArrayList<>()).add(i);
        }
        // Only short rests can participate in the disputed quarter columns.
        var shortRests=new BitSet();
        for (var r:score.rests()) {
            if (r.measureIndex()>0 && r.measureIndex()<score.measures().size() && r.staffCount()>=3
                    && (r.durationBeats()==.25 || r.durationBeats()==.5)) shortRests.set(r.measureIndex());
        }
        var changes=new HashMap<Integer,Edit>();
        var aliases=new BitSet();
        var additions=new ArrayList<ScoreRestEvent>();
        var insertions=new ArrayList<Edit>();
        var established=new ArrayList<Plan>();
        var dropped=new BitSet();
        for (var bar:byBar.entrySet()) {
            int measure=bar.getKey();
            if (measure<=0 || measure>=score.measures().size() || !duple(score,measure)) continue;
            var region=score.measures().get(measure);
            if (shortRests.get(measure) && bar.getValue().size()>=3
                    && bar.getValue().values().stream().anyMatch(ids -> quarterPulse(notes,ids))) {
                for (var ids:bar.getValue().values()) {
                    var plan=quarters(score,rows,ids,bound,dropped,aliases,additions,raw,gray,w,h);
                    if (plan==null) continue;
                    for (var edit:plan.edits()) {
                        if (edit.owner()<0) insertions.add(edit);
                        else changes.put(edit.owner(),edit);
                    }
                    established.add(plan);
                }
            }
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
                    var a=pulseRest(score,top,raw,gray,w,h);
                    var b=pulseRest(score,bottom,raw,gray,w,h);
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
                established.add(new Plan(run.edits(),run.edits().size()==8?EIGHTHS:BRIDGES));
            }
            for (var lane:bar.getValue().keySet()) {
                var ids=bar.getValue().get(lane);
                if (ids.size()<8 || changes.containsKey(ids.get(0)) || dropped.get(ids.get(0))) continue;
                for (int delta:new int[]{1,-1}) {
                    var other=bar.getValue().get(new Lane(lane.staff()+delta,lane.count()));
                    if (other==null || changes.containsKey(other.get(0)) || dropped.get(other.get(0))) continue;
                    var plan=paired(score,rows,ids,other,bound,dropped,aliases,raw,gray,w,h);
                    if (plan==null) continue;
                    for (var edit:plan.edits()) {
                        if (edit.owner()<0) insertions.add(edit);
                        else changes.put(edit.owner(),edit);
                    }
                    established.add(plan);
                }
            }
            for (var ids:bar.getValue().values()) {
                if (ids.size()<2 || ids.size()>9 || changes.containsKey(ids.get(0)) || dropped.get(ids.get(0))) continue;
                var plan=ids.size()>=4?dotted(score,rows,ids,bound,aliases,raw,gray,w,h):null;
                if (plan==null && ids.size()<=7) plan=ledger(score,rows,ids,bound,dropped,raw,gray,w,h);
                if (plan==null) continue;
                for (var edit:plan.edits()) {
                    if (edit.owner()<0) insertions.add(edit);
                    else changes.put(edit.owner(),edit);
                }
                established.add(plan);
            }
        }
        // A direction change and detached flags need complete evidence in
        // each part. Try them only on rows left unresolved by the first pass.
        for (var bar:byBar.entrySet()) {
            int m=bar.getKey();
            if (m<0 || !mixed.get(m) && !unresolved.get(m) || m==0 && (page!=0 || score.openingPickup()) || !duple(score,m)) continue;
            var lanes=bar.getValue();
            if (!changes.isEmpty() || !dropped.isEmpty())
                lanes.values().removeIf(ids -> changes.containsKey(ids.get(0)) || dropped.get(ids.get(0)));
            var plans=new ArrayList<Plan>();
            if (mixed.get(m)) plans.addAll(turning(score,lanes,rows,bound,raw,gray,w,h));
            if (unresolved.get(m)) for (var ids:lanes.values()) {
                var tail=wideTail(score,rows,ids,bound,aliases,raw,gray,w,h);
                if (tail==null) tail=openPulse(score,rows,ids,bound,dropped,raw,gray,w,h);
                if (tail!=null) plans.add(tail);
            }
            for (var plan:plans) {
                for (var edit:plan.edits()) {
                    if (edit.owner()<0) insertions.add(edit);
                    else changes.put(edit.owner(),edit);
                }
                established.add(plan);
            }
        }
        return replace(score,page,changes,dropped,aliases,additions,insertions,established);
    }

    // When an established manuscript system loses an entire line of
    // halves, enumerate its actual marks. Two large hollow heads, or a
    // literal half rest followed by one such head, must fill the bar.
    private record Body(int l,int t,int r,int b,int area) {
        int x(){return (l+r)/2;}
        int y(){return (t+b)/2;}
    }

    private static ScorePageInterpretation sparseHalves(ScorePageInterpretation score,byte[] gray,byte[] raw,
            int w,int h,List<PlayingTechniqueDetector.Staff> rows,int page) {
        if (score.openingPickup() || !score.multiRestGroups().isEmpty()
                || score.clockContextSource().restCount()!=score.rests().size()
                || score.beamSource().groups().size()<2
                || score.beamSource().groups().stream().filter(g->g.id().startsWith("parallel-rail-")).limit(2).count()<2)
            return score;
        var notes=score.notes();
        var windows=new HashMap<Integer,Map<Lane,List<Integer>>>();
        var system=new HashMap<Lane,Integer>();
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.staffCount()<3) continue;
            var lane=new Lane(n.staffIndex(),n.staffCount());
            windows.computeIfAbsent(n.measureIndex(),k->new HashMap<>()).computeIfAbsent(lane,k->new ArrayList<>()).add(i);
            system.putIfAbsent(lane,i);
        }
        var changes=new HashMap<Integer,Edit>();
        var insertions=new ArrayList<Edit>();
        var additions=new ArrayList<ScoreRestEvent>();
        var established=new ArrayList<Plan>();
        var components=new PrintedInkComponents();
        var bound=beamOwners(score);
        for (var entry:windows.entrySet()) {
            int m=entry.getKey();
            if (m<0 || m>=score.measures().size() || m==0 && page!=0 || !duple(score,m)) continue;
            var region=score.measures().get(m);
            float left=region.left()*w,width=(region.right()-region.left())*w;
            for (var row:rows) {
                float g=row.gap();
                var lane=new Lane(row.index(),row.count());
                if (row.count()<3 || g<10 || g>26 || width<19*g || width>44*g
                        || entry.getValue().size()<row.count()-1 || !system.containsKey(lane)
                        || row.top()<region.top()*h || row.bottom()>region.bottom()*h) continue;
                var ids=entry.getValue().getOrDefault(lane,List.of());
                if (ids.size()==3) {
                    var plan=interiorHalf(score,row,ids,entry.getValue(),bound,components,raw,gray,w,h,left,width);
                    if (plan!=null) {
                        for (var edit:plan.edits()) {
                            if (edit.owner()<0) insertions.add(edit);
                            else changes.put(edit.owner(),edit);
                        }
                        established.add(plan);
                    }
                    continue;
                }
                if (ids.size()>1 || score.rests().stream().anyMatch(r->r.measureIndex()==m && r.staffIndex()==row.index())) continue;
                int id=ids.isEmpty()?-1:ids.get(0);
                var anchor=notes.get(id<0?system.get(lane):id);
                if (Math.abs(anchor.pageY()*h-row.top()-(8-anchor.staffStep())*.5f*g)>g
                        || anchor.clefBottomDiatonic()!=ScoreNoteEvent.CLEF_UNKNOWN || !plain(anchor)
                        || anchor.octaveShift()!=0 || anchor.compactOpening()) continue;
                if (id>=0 && (bound.get(id) || score.clockContextSource().ownsNote(id) || !freeEndpoint(score,id)
                        || anchor.augmentationDots()!=0 || anchor.beamCount()!=0 || anchor.stemDirection()!=0
                        || anchor.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || anchor.unbeamedDurationBeats()!=1 || anchor.positionInMeasure()<.38f)) continue;
                int l=Math.round(left+g),r=Math.round(left+width-g);
                int t=Math.round(row.top()-.72f*g),b=Math.round(row.bottom()+.08f*g);
                if (l<0 || t<0 || r>w || b>h) continue;
                var bodies=new ArrayList<Body>();
                var fragments=new ArrayList<Body>();
                if (!components.scan(raw,w,l,t,r,b,125,(x,y,right,bottom,n)->{
                    if (n<.04*g*g) return true;
                    var body=new Body(x,y,right,bottom,n);
                    if (n<.18*g*g) {fragments.add(body); return fragments.size()<=5;}
                    bodies.add(body);
                    return bodies.size()<=2;
                }) || bodies.size()!=2) continue;
                bodies.sort(Comparator.comparingInt(Body::l));
                var first=bodies.get(0); var last=bodies.get(1);
                if ((first.x()-left)/width>.34f || (last.x()-left)/width<.38f || (last.x()-left)/width>.8f
                        || last.x()-first.x()<.3f*width || last.x()-first.x()>.65f*width) continue;
                var source=new LoopedDownFlags.Ink(raw,w,h,g);
                var ink=new LoopedDownFlags.Ink(gray,w,h,g);
                var second=sparseHalf(last,row,source,ink,m,left,width);
                if (second==null || fragments.stream().anyMatch(f->!stemTip(f,last,g)
                        && (id>=0 || !stemTip(f,first,g)))) continue;
                if (id<0) {
                    var start=sparseHalf(first,row,source,ink,m,left,width);
                    if (start==null) continue;
                    var pair=List.of(new Edit(-1,start),new Edit(-1,second));
                    insertions.addAll(pair);
                    established.add(new Plan(pair,List.of(0)));
                } else {
                    if (anchor.staffStep()!=second.staffStep()
                            || Math.abs(anchor.pageY()-second.pageY())*h>.45f*g
                            || Math.abs(anchor.positionInMeasure()-second.positionInMeasure())*width>1.35f*g
                            || first.r-first.l<1.15f*g || first.r-first.l>2.05f*g
                            || first.b-first.t<.28f*g || first.b-first.t>.7f*g
                            || first.area<.54f*(first.r-first.l)*(first.b-first.t)
                            || Math.abs(first.b-row.top()-2*g)>.24f*g
                            || ink.band(first.y(),first.l,first.r,140)<.8f*g) continue;
                    var edit=new Edit(id,second.withLeadingRest(2));
                    changes.put(id,edit);
                    established.add(new Plan(List.of(edit),List.of()));
                    additions.add(new ScoreRestEvent(m,(first.x()-left)/width,first.y()/(float)h,
                            (first.b-first.t)/(float)h,row.index(),row.count(),2));
                }
            }
        }
        return replace(score,page,changes,new BitSet(),new BitSet(),additions,insertions,established);
    }

    // An interior open head may survive only as the outside rim of its
    // stem. Keep the two neighbors separate unless their own ink shows
    // every turn and another part independently closes the same pulse.
    private static Plan interiorHalf(ScorePageInterpretation score,PlayingTechniqueDetector.Staff row,
            List<Integer> ids,Map<Lane,List<Integer>> lanes,BitSet bound,PrintedInkComponents components,
            byte[] raw,byte[] gray,int w,int h,float left,float width) {
        var notes=score.notes();
        var first=notes.get(ids.get(0));
        int m=first.measureIndex();
        float g=row.gap();
        if (first.positionInMeasure()>.26f || notes.get(ids.get(2)).positionInMeasure()<.72f
                || score.rests().stream().anyMatch(r->r.measureIndex()==m && r.staffIndex()==row.index())) return null;
        int previous=-1,slot=-1,lo=-1,hi=-1;
        for (int i=0;i<ids.size();i++) {
            int id=ids.get(i);
            var n=notes.get(id);
            if (n.stemDirection()!=0 || n.beamCount()!=0 || n.unbeamedDurationBeats()!=1 || n.augmentationDots()!=0
                    || n.clefBottomDiatonic()!=first.clefBottomDiatonic() || n.octaveShift()!=0 || n.compactOpening()
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || !plain(n)
                    || bound.get(id) || score.clockContextSource().ownsNote(id) || !freeEndpoint(score,id)) return null;
            int x=Math.round(left+n.positionInMeasure()*width);
            if (previous>=0 && x-previous>7*g) {
                if (slot>=0) return null;
                slot=i;
                lo=Math.round(previous+2.65f*g); hi=Math.round(x-1.2f*g);
            }
            previous=x;
        }
        int top=Math.round(row.top()-2.3f*g),bottom=Math.round(row.bottom()+.08f*g);
        if (slot<0 || top<0 || bottom>h || lo<0 || hi>w) return null;
        var bodies=new ArrayList<Body>();
        var fragments=new ArrayList<Body>();
        if (!components.scan(raw,w,lo,top,hi,bottom,125,(l,t,r,b,n)->{
            if (n<.07f*g*g) return true;
            var body=new Body(l,t,r,b,n);
            if (n<.24f*g*g) {fragments.add(body); return fragments.size()<=3;}
            bodies.add(body);
            return bodies.size()==1;
        }) || bodies.size()!=1 || fragments.stream().anyMatch(f->!stemTip(f,bodies.get(0),g))) return null;
        var source=new LoopedDownFlags.Ink(raw,w,h,g);
        var ink=new LoopedDownFlags.Ink(gray,w,h,g);
        var half=sparseHalf(bodies.get(0),row,source,ink,m,left,width);
        if (half==null) return null;
        var a=new ScriptRailGroups.Reader(source,row.top(),g,true);
        var b=new ScriptRailGroups.Reader(ink,row.top(),g,true);
        var edits=new ArrayList<Edit>();
        ScriptRailGroups.Head prior=null;
        int turns=0;
        for (int i=0;i<=ids.size();i++) {
            int id=i==slot?-1:ids.get(i<slot?i:i-1);
            var n=id<0?half.withClef(first.clefBottomDiatonic()):notes.get(id);
            int x=Math.round(left+n.positionInMeasure()*width),y=Math.round(n.pageY()*h);
            var head=new ScriptRailGroups.Head(x,y,x,1);
            if (prior!=null && (x-prior.x()<2.7f*g || a.singleRail(prior,head) || b.singleRail(prior,head)
                    || b.sourceDot(prior,head,a) || crowdedDot(source,prior,head))) return null;
            prior=head;
            if (id>=0) {
                if (source.mass(x,y)<54 || ink.mass(x,y)<60 || ink.localStep(x,y,row.top())!=n.staffStep()) return null;
                boolean loop=longReturn(source,x,y,true,false) && longReturn(ink,x,y,false,false);
                boolean straight=longReturn(source,x,y,true,true) && longReturn(ink,x,y,false,true);
                if (loop==straight) return null;
                if (loop) turns++;
                n=n.withBeamAndStem(loop?1:0,-1,loop?0:1);
            }
            edits.add(new Edit(id,n));
        }
        if (turns!=2) return null;
        for (var peer:lanes.values()) {
            if (peer.size()!=edits.size()) continue;
            int shift=notes.get(peer.get(0)).staffStep()-first.staffStep();
            boolean agreed=true;
            for (int i=0;i<edits.size();i++) {
                var n=edits.get(i).note(); var anchor=notes.get(peer.get(i));
                if (anchor.staffCount()!=row.count() || !plain(anchor) || anchor.augmentationDots()!=0
                        || anchor.staffStep()!=n.staffStep()+shift || anchor.beamCount()!=n.beamCount()
                        || anchor.unbeamedDurationBeats()!=n.unbeamedDurationBeats()
                        || Math.abs(anchor.positionInMeasure()-n.positionInMeasure())*width>1.6f*g) {
                    agreed=false;
                    break;
                }
            }
            if (agreed) return new Plan(edits,List.of(0,0,0));
        }
        return null;
    }

    private static boolean stemTip(Body fragment,Body head,float g) {
        return Math.abs(fragment.x()-head.r)<.5f*g && fragment.t>=head.t+1.6f*g
                && fragment.r-fragment.l<.45f*g;
    }

    private static ScoreNoteEvent sparseHalf(Body body,PlayingTechniqueDetector.Staff row,
            LoopedDownFlags.Ink source,LoopedDownFlags.Ink ink,int m,float left,float width) {
        float g=row.gap();
        if (body.r-body.l<2*g || body.r-body.l>3.1*g || body.b-body.t<1.8*g || body.b-body.t>5*g
                || body.area<1.55f*g*g || body.area>3.6f*g*g) return null;
        int lo=-1,hi=-1,seed=body.t+ink.dx(.68);
        for (int x=body.x()-ink.dx(.42);x<=body.x()+ink.dx(.42);x++) {
            int y=aperture(source,ink,x,seed);
            if (y<0 || !wideOval(source,x,y) || !wideOval(ink,x,y)) continue;
            if (lo<0) lo=x;
            else if (hi+2<x) return null;
            hi=x;
        }
        if (lo<0 || hi-lo<.15*g) return null;
        int x=(lo+hi)/2,y=aperture(source,ink,x,seed);
        if (y<0 || !wideOval(source,x,y) || !wideOval(ink,x,y)) {
            if (++x>hi) return null;
            y=aperture(source,ink,x,seed);
        }
        int step=ink.localStep(x,y,row.top());
        if (step<4 || step>9 || !wideOval(source,x,y) || !wideOval(ink,x,y)) return null;
        int shaft=0;
        for (int d=ink.dx(.85);d<=ink.dx(3.15);d++) {
            int u=x+ink.dx(.72),v=x+ink.dx(1.42);
            if (source.band(y+d,u,v,178)>0 && ink.band(y+d,u,v,178)>0) shaft++;
        }
        if (shaft<1.7f*g) return null;
        return new ScoreNoteEvent(m,(x-left)/width,step,row.index(),row.count(),y/(float)source.h(),false)
                .withBeamAndStem(0,-1,2);
    }


    // Wait until the accidental and open-head passes have resolved the
    // companion voice. Inspect only bars with a prospective witness.
    static ScorePageInterpretation openings(ScorePageInterpretation score,byte[] gray,byte[] raw,int w,int h,
            List<PlayingTechniqueDetector.Staff> rows,int page) {
        var notes=score.notes();
        if (page<0 || raw==null || gray==null || raw==gray || gray.length!=(long)w*h || raw.length!=gray.length
                || rows.size()<3 || notes.size()>2048 || score.clockContextSource().noteCount()!=notes.size()) return score;
        score=sparseHalves(score,gray,raw,w,h,rows,page);
        notes=score.notes();
        var candidates=new BitSet();
        var unresolved=new BitSet();
        for (var n:notes) {
            if (n.staffCount()<3 || n.measureIndex()<=0 || n.measureIndex()>=score.measures().size()) continue;
            if (n.beamCount()==1 && n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_NATURAL)
                candidates.set(n.measureIndex());
            else if (n.beamCount()==2 && n.stemDirection()==0) unresolved.set(n.measureIndex());
        }
        // A dotted partner is irrelevant without an unresolved double flag.
        if (!unresolved.isEmpty()) for (var n:notes) {
            if (n.staffCount()>=3 && n.beamCount()==0 && n.augmentationDots()==1 && n.unbeamedDurationBeats()==1
                    && n.measureIndex()>0 && unresolved.get(n.measureIndex())) candidates.set(n.measureIndex());
        }
        if (candidates.isEmpty()) return score;
        var records=new HashMap<Integer,Map<Lane,List<Integer>>>();
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.measureIndex()>=0 && candidates.get(n.measureIndex()) && n.staffCount()>=3)
                records.computeIfAbsent(n.measureIndex(),key -> new HashMap<>())
                        .computeIfAbsent(new Lane(n.staffIndex(),n.staffCount()),lane -> new ArrayList<>()).add(i);
        }
        var bound=beamOwners(score);
        var changes=new HashMap<Integer,Edit>();
        var aliases=new BitSet();
        var insertions=new ArrayList<Edit>();
        var established=new ArrayList<Plan>();
        for (var bar:records.entrySet()) {
            if (bar.getValue().size()<3 || !duple(score,bar.getKey())) continue;
            var pickups=new HashMap<Integer,Plan>();
            if (unresolved.get(bar.getKey())) for (var ids:bar.getValue().values()) {
                var pickup=ledgerPickup(score,rows,ids,bar.getValue(),bound,raw,gray,w,h);
                if (pickup!=null) pickups.put(ids.get(0),pickup);
            }
            for (var ids:bar.getValue().values()) {
                var plan=ids.size()!=2 ? pickups.get(ids.get(0)) : notes.get(ids.get(1)).beamCount()==0
                        ? opening(score,rows,ids,bar.getValue(),bound,aliases,raw,gray,w,h)
                        : openHold(score,rows,ids,bar.getValue(),bound,aliases,raw,gray,w,h,pickups);
                if (plan==null) continue;
                for (var edit:plan.edits()) {
                    if (edit.owner()<0) insertions.add(edit);
                    else changes.put(edit.owner(),edit);
                }
                established.add(plan);
            }
        }
        return replace(score,page,changes,new BitSet(),aliases,List.of(),insertions,established);
    }

    private static ScorePageInterpretation replace(ScorePageInterpretation score,int page,Map<Integer,Edit> changes,
            BitSet dropped,BitSet aliases,List<ScoreRestEvent> additions,List<Edit> insertions,List<Plan> established) {
        var notes=score.notes(); var context=score.clockContextSource();
        if (established.isEmpty()) return score;
        var entries=new ArrayList<Edit>();
        for (int i=0;i<notes.size();i++) if (!dropped.get(i)) entries.add(changes.getOrDefault(i,new Edit(i,notes.get(i))));
        entries.addAll(insertions);
        entries.sort(Comparator.comparingInt((Edit e) -> e.note().measureIndex())
                .thenComparingDouble(e -> e.note().positionInMeasure()));
        var anchors=new ArrayList<Optional<ScoreBeamSource.Anchor>>(entries.size());
        var editing=new java.util.IdentityHashMap<Edit,ScoreBeamSource.Anchor>();
        var existing=score.beamSource();
        int next=existing.noteOrigins().stream().flatMap(Optional::stream).filter(a -> a.pageIndex()==page)
                .mapToInt(ScoreBeamSource.Anchor::noteIndex).max().orElse(-1)+1;
        if (next+established.stream().mapToInt(p -> p.edits().size()).sum()>=ScoreBeamSource.MAX_NOTES) return score;
        for (var e:entries) {
            var original=e.owner()<0 ? Optional.<ScoreBeamSource.Anchor>empty():existing.noteOrigins().get(e.owner());
            if (e.owner()<0 || changes.containsKey(e.owner())) {
                var anchor=original.orElse(new ScoreBeamSource.Anchor(page,next++));
                if (anchor.pageIndex()!=page) return score;
                anchors.add(Optional.of(anchor)); editing.put(e,anchor);
            } else anchors.add(original);
        }
        var groups=new ArrayList<>(existing.groups());
        var detached=new ArrayList<>(existing.detachedColumns());
        for (var plan:established) {
            var lane=plan.edits();
            var key=lane.get(0).note();
            for (int start=0;start<lane.size();) {
                if (lane.get(start).note().beamCount()==0) {start++;continue;}
                int end=start+1;
                while (end<lane.size() && plan.links().get(end-1)>0) end++;
                var columns=lane.subList(start,end).stream()
                        .map(e -> new ScoreBeamSource.Column(List.of(editing.get(e)))).toList();
                if (columns.size()==1) detached.add(columns.get(0));
                else groups.add(new ScoreBeamSource.Group("parallel-rail-"+page+"-"+key.measureIndex()+"-"+key.staffIndex()+"-"+start,
                        columns,plan.links().subList(start,end-1).stream().map(depth -> (1 << depth)-1).toList(),List.of()));
                start=end;
            }
        }
        var owners=entries.stream().map(Edit::owner).toList();
        var result=score.withNotes(entries.stream().map(Edit::note).toList(),owners)
                .withBeamSource(new ScoreBeamSource(groups,detached,anchors));
        var revised=context;
        if (!aliases.isEmpty() || !additions.isEmpty()) {
            var kept=new ArrayList<ScoreRestEvent>();
            for (int i=0;i<score.rests().size();i++) if (!aliases.get(i)) kept.add(score.rests().get(i));
            kept.addAll(additions);
            result=result.withRests(kept);
            revised=context.withoutRestAliases(aliases).withRestCount(kept.size());
        }
        return result.withClockContextSource(revised.withoutNoteObservations(changes.keySet()).afterNoteInsertions(owners));
    }

    // Parallel parts may share a rhythm while changing stem direction in
    // only one part. Read both independently, including any detached flag.
    private record Phrase(List<Edit> edits,List<Integer> links,float gap) {}

    private static List<Plan> turning(ScorePageInterpretation score,Map<Lane,List<Integer>> parts,
            List<PlayingTechniqueDetector.Staff> rows,BitSet bound,byte[] raw,byte[] gray,int w,int h) {
        var notes=score.notes();
        var candidates=new ArrayList<List<Integer>>();
        for (var ids:parts.values()) {
            if (ids.size()<8 || ids.size()>16) continue;
            var first=notes.get(ids.get(0));
            int rising=0,falling=0;
            for (int id:ids) {
                var n=notes.get(id);
                if (bound.get(id) || score.clockContextSource().ownsNote(id) || !plain(n)
                        || n.augmentationDots()!=0 || n.unbeamedDurationBeats()>1 || n.compactOpening()
                        || n.clefBottomDiatonic()!=first.clefBottomDiatonic() || n.octaveShift()!=0) {
                    falling=0;break;
                }
                if (n.stemDirection()<0) falling++;
                if (n.stemDirection()>0) rising++;
            }
            if (falling<2 || rising==1 || score.rests().stream().anyMatch(r -> r.measureIndex()==first.measureIndex()
                    && r.staffIndex()==first.staffIndex())) continue;
            candidates.add(ids);
        }
        for (var a:candidates) {
            var first=notes.get(a.get(0));
            if (a.stream().noneMatch(i -> notes.get(i).stemDirection()>0)) continue;
            var region=score.measures().get(first.measureIndex());
            Phrase source=null;
            for (var b:candidates) {
                var other=notes.get(b.get(0));
                if (a==b || Math.abs(a.size()-b.size())>1 || first.staffCount()!=other.staffCount()
                        || b.stream().anyMatch(i -> notes.get(i).stemDirection()>0)
                        || !matchingColumns(notes,a,b,region,raw,w,h)) continue;
                if (source==null) source=phrase(rows,region,a,notes,raw,gray,w,h,true);
                if (source==null) break;
                var answer=phrase(rows,region,b,notes,raw,gray,w,h,false);
                if (answer==null || !agree(source,answer,(region.right()-region.left())*w)) continue;
                return List.of(new Plan(source.edits(),source.links()),new Plan(answer.edits(),answer.links()));
            }
        }
        return List.of();
    }

    private static boolean agree(Phrase a,Phrase b,float width) {
        if (a.edits().size()!=b.edits().size()) return false;
        int delta=0;
        for (int j=0;j<a.edits().size();j++) {
            var p=a.edits().get(j).note();var q=b.edits().get(j).note();
            if (j==0) delta=p.staffStep()-q.staffStep();
            if (p.staffStep()-q.staffStep()!=delta || p.beamCount()!=q.beamCount()
                    || j>1 && !a.links().get(j-1).equals(b.links().get(j-1))
                    || Math.abs(p.positionInMeasure()-q.positionInMeasure())*width>1.3f*Math.max(a.gap(),b.gap())) return false;
        }
        return true;
    }

    private static Phrase phrase(List<PlayingTechniqueDetector.Staff> rows,MeasureRegion region,List<Integer> ids,
            List<ScoreNoteEvent> notes,byte[] raw,byte[] gray,int w,int h,boolean mixed) {
        float left=region.left()*w,width=(region.right()-region.left())*w;
        var first=notes.get(ids.get(0));
        for (var row:rows) {
            if (row.count()!=first.staffCount() || row.index()!=first.staffIndex() || row.gap()<9 || row.gap()>25
                    || Math.abs(first.pageY()*h-row.top()-2*row.gap())>3*row.gap()) continue;
            var pitch=new ScriptRailGroups.Reader(new LoopedDownFlags.Ink(gray,w,h,row.gap()),row.top(),row.gap(),true);
            scan: for (float scale:new float[]{1,.96f,1.04f,.92f}) {
                float gap=row.gap()*scale;
                var ink=new LoopedDownFlags.Ink(gray,w,h,gap);
                var source=new LoopedDownFlags.Ink(raw,w,h,gap);
                var reader=new ScriptRailGroups.Reader(ink,row.top(),gap,true);
                var original=new ScriptRailGroups.Reader(source,row.top(),gap,true);
                var heads=reader.read(Math.round(left+.7f*gap),Math.round(left+width-1.4f*gap));
                if (heads.size()<ids.size() || heads.size()>ids.size()+2) continue;
                // The far cap of a stem can appear as another oval on
                // that same shaft. It must be inside the horizontal beam.
                for (int j=1;j+1<heads.size();j++) {
                    var cap=heads.get(j);var a=heads.get(j-1);var b=heads.get(j+1);
                    if (a.shaft()!=cap.shaft() || a.dir()!=cap.dir() || (cap.y()-a.y())*a.dir()<2*gap
                            || reader.bridges(a,b,true)!=1 || original.bridges(a,b,true)!=1) continue;
                    int v=cap.y();
                    if (source.band(v,cap.x(),cap.x()+ink.dx(1.3),130)>gap
                            && ink.band(v,cap.x(),cap.x()+ink.dx(1.3),130)>gap) heads.remove(j);
                }
                if (heads.size()<ids.size() || heads.size()>ids.size()+1) continue;
                var links=new ArrayList<Integer>();
                for (int j=1;j<heads.size();j++) {
                    var a=heads.get(j-1);var b=heads.get(j);
                    int depth=original.bridges(a,b,true);
                    if (depth>2 || reader.bridges(a,b)!=depth || depth>0 && a.dir()!=b.dir()) continue scan;
                    links.add(depth);
                }
                var edits=new ArrayList<Edit>();
                int ticks=0,pos=0;
                for (int j=0;j<heads.size();j++) {
                    var head=heads.get(j);
                    int x=head.x(),y=head.y(),step=pitch.step(head),level=ScriptRailGroups.level(links,j);
                    if (step<0) step=reader.step(head);
                    if (step<0 || step>11 || source.mass(x,y)<55 || !mixed && head.dir()!=1) continue scan;
                    int support=0;
                    for (int d=source.dx(.64);d<=source.dx(1.85);d++)
                        if (source.band(y+head.dir()*d,x-source.dx(.25),x+source.dx(.55),191)>0) support++;
                    if (support<.86f*gap) continue scan;
                    if (level==0) {
                        if (j!=0 || head.dir()!=1 || !bend(source,ink,x,y)) continue scan;
                        level=1;
                    }
                    int owner=pos==ids.size()?-1:ids.get(pos);
                    var old=owner<0?null:notes.get(owner);
                    if (old==null || Math.abs(left+width*old.positionInMeasure()-x)>.56f*gap) {
                        if (j==0 || j==heads.size()-1 || links.get(j-1)+links.get(j)==0) continue scan;
                        old=new ScoreNoteEvent(first.measureIndex(),(x-left)/width,step,first.staffIndex(),
                                first.staffCount(),y/(float)h,false).withClef(first.clefBottomDiatonic());
                        owner=-1;
                    } else {
                        if (Math.abs(old.pageY()*h-y)>.48f*gap
                                || old.stemDirection()!=0 && old.stemDirection()!=-head.dir()
                                && (j==0 || j==heads.size()-1 || links.get(j-1)==0 || links.get(j)==0
                                || original.stem(x,y,-head.dir())>=0 || reader.stem(x,y,-head.dir())>=0)) continue scan;
                        if (old.staffStep()!=step && original.step(head)!=old.staffStep()
                                && source.localStep(x,Math.round(old.pageY()*h),row.top())!=old.staffStep()) {
                            if (edits.isEmpty() || !duplicateFlat(edits.get(edits.size()-1).note(),old,head,
                                    step,source,ink,left,width,h)) continue scan;
                            old=old.withStaffStep(step).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
                        }
                        pos++;
                    }
                    edits.add(new Edit(owner,old.withBeamAndStem(level,-head.dir(),0)));
                    ticks+=level==1?2:1;
                    if (j<links.size() && links.get(j)==0 && j>0 && ticks%4!=0) continue scan;
                }
                if (ticks==16 && pos==ids.size()) return new Phrase(edits,links,gap);
            }
        }
        return null;
    }

    private static boolean bend(LoopedDownFlags.Ink raw,LoopedDownFlags.Ink gray,int x,int y) {
        for (int dx=-1;dx<=1;dx++) for (int dy=-1;dy<=1;dy++)
            if (LoopedDownFlags.centered(raw,x+dx,y+dy,true)==1
                    && LoopedDownFlags.centered(gray,x+dx,y+dy,false)==1) return true;
        return false;
    }

    // A cancellation mistaken for a flat may have been carried to the
    // following note on a neighboring step. Require a visible natural at
    // its true owner, clear paper at the next head and the paired contour.
    private static boolean duplicateFlat(ScoreNoteEvent before,ScoreNoteEvent n,ScriptRailGroups.Head head,int step,
            LoopedDownFlags.Ink raw,LoopedDownFlags.Ink gray,float left,float width,int h) {
        if (n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FLAT || before.writtenAccidental()!=n.writtenAccidental()
                || n.staffStep()!=before.staffStep() || Math.abs(step-n.staffStep())!=1 || n.stemDirection()!=0) return false;
        int x=Math.round(left+width*before.positionInMeasure()),y=Math.round(before.pageY()*h);
        if (head.x()-x<1.58f*raw.gap() || head.x()-x>2.25f*raw.gap() || !ScriptNatural.staggered(raw,gray,x,y)) return false;
        for (var ink:List.of(raw,gray)) {
            int blank=0;
            for (int v=head.y()-ink.dx(.72);v<=head.y()+ink.dx(.72);v++)
                if (ink.band(v,x+ink.dx(.68),head.x()-ink.dx(.6),138)==0) blank++;
            if (blank<ink.dx(.92)) return false;
        }
        return true;
    }

    // A long isolated dot can separate a quarter from a widely spaced
    // beam. Require the full width of every rail on both images and
    // an independent dot. The following printed note can own a false
    // rest only when its footprint lies on the inserted dotted stem.
    private static Plan wideTail(ScorePageInterpretation score,List<PlayingTechniqueDetector.Staff> rows,
            List<Integer> ids,BitSet bound,BitSet aliases,byte[] raw,byte[] gray,int w,int h) {
        if (ids.size()<3 || ids.size()>6) return null;
        var notes=score.notes();
        var first=notes.get(ids.get(0));
        int m=first.measureIndex(),unresolved=0;
        var context=score.clockContextSource();
        for (int id:ids) {
            var n=notes.get(id);
            if (bound.get(id) || context.ownsNote(id) || n.clefBottomDiatonic()!=first.clefBottomDiatonic()
                    || n.stemDirection()>0 || n.unbeamedDurationBeats()>1 || n.octaveShift()!=0
                    || n.augmentationDots()!=0 || n!=first && n.leadingRestBeats()!=0
                    || !plain(n==first && n.boundaryTies()<=2?n.withBoundaryTies(0).withLeadingRest(0):n)) return null;
            if (n.beamCount()>1 && n.stemDirection()==0) unresolved++;
        }
        if (unresolved==0 || first.leadingRestBeats()==0 && first.beamCount()>1
                || first.leadingRestBeats()!=0 && first.leadingRestBeats()!=.25f) return null;
        int rest=-1;
        for (int i=0;i<score.rests().size();i++) {
            var r=score.rests().get(i);
            if (r.measureIndex()!=m || r.staffIndex()!=first.staffIndex()) continue;
            if (rest>=0 || r.staffCount()!=first.staffCount() || r.durationBeats()!=first.leadingRestBeats()
                    || r.isFullMeasure() || i>=context.restCount() || context.ownsRest(i,m)) return null;
            rest=i;
        }
        if (rest<0 && first.leadingRestBeats()!=0) return null;
        var region=score.measures().get(m);
        float left=region.left()*w,width=(region.right()-region.left())*w;
        for (var row:rows) {
            if (row.index()!=first.staffIndex() || row.count()!=first.staffCount() || row.gap()<9 || row.gap()>25
                    || Math.abs(first.pageY()*h-row.top()-2*row.gap())>3*row.gap()) continue;
            var pitch=new LoopedDownFlags.Ink(gray,w,h,row.gap());
            scan: for (float factor:new float[]{1,.96f,1.04f}) {
                float gap=row.gap()*factor;
                var source=new LoopedDownFlags.Ink(raw,w,h,gap);
                var ink=new LoopedDownFlags.Ink(gray,w,h,gap);
                var reader=new ScriptRailGroups.Reader(ink,row.top(),gap,true);
                var original=new ScriptRailGroups.Reader(source,row.top(),gap,true);
                var heads=reader.read(Math.round(left+.7f*gap),Math.round(left+width-1.4f*gap));
                // In eighth units q plain/dotted quarters, e eighths and
                // one dot satisfy 2q+e+1=8. Check the dot at that boundary.
                int quarters=7-heads.size();
                if (quarters<1 || quarters>2 || Math.abs(heads.size()-ids.size())>2
                        || !reader.dot(heads.get(quarters-1),heads.get(quarters),original)
                        || quarters>1 && reader.dot(heads.get(0),heads.get(1),original)) continue;
                if (rest>=0) {
                    var r=score.rests().get(rest);
                    var head=heads.get(quarters-1);
                    if (ids.size()!=heads.size()-quarters || Math.abs(left+width*r.positionInMeasure()-head.x())>.4f*gap
                            || Math.abs(r.pageY()*h-head.y())>gap || r.pageHeight()*h>3.5f*gap) continue;
                    for (var plane:List.of(source,ink)) {
                        int thin=0;
                        for (int d=plane.dx(.7);d<=plane.dx(1.96);d++) {
                            int count=plane.band(head.y()+d,head.x()-plane.dx(.77),head.x()+plane.dx(.84),145);
                            if (count>0 && count<.38f*gap) thin++;
                        }
                        if (thin<.74f*gap) continue scan;
                    }
                }
                int pos=0;
                var edits=new ArrayList<Edit>();
                for (int j=0;j<heads.size();j++) {
                    var head=heads.get(j);
                    int x=head.x(),y=head.y();
                    if (head.dir()!=1 || source.mass(x,y)<55 || ink.mass(x,y)<75) continue scan;
                    int step=pitch.localStep(x,y,row.top()),support=0;
                    if ((step<0 || step==9) && Math.abs(y-row.top())<=.28f*row.gap()
                            && (step<0 || ScriptNatural.staggered(source,ink,x,y))) step=8;
                    if (step<0 || step>8) continue scan;
                    for (int d=source.dx(.6);d<=source.dx(1.85);d++)
                        if (source.band(y+d,x-source.dx(.25),x+source.dx(.55),165)>0) support++;
                    if (support<gap) continue scan;
                    if (j<quarters && LoopedDownFlags.centered(source,x,y,true)!=0) continue scan;
                    if (j>quarters && (!reader.singleRail(heads.get(j-1),head)
                            || !original.singleRail(heads.get(j-1),head))) continue scan;
                    int owner=pos<ids.size()?ids.get(pos):-1;
                    var n=owner<0?null:notes.get(owner);
                    if (n!=null && Math.abs(left+width*n.positionInMeasure()-x)<.56f*gap) {
                        if (Math.abs(n.pageY()*h-y)>.46f*gap || Math.abs(step-n.staffStep())>1
                                || n.staffStep()!=step && (n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                || n.stemDirection()!=0 || j<quarters)) continue scan;
                        n=n.withStaffStep(step);
                        pos++;
                    } else {
                        if (rest>=0 ? j>=quarters : j!=heads.size()-1
                                && (j!=0 || quarters!=2 || first.beamCount()!=1)) continue scan;
                        owner=-1;
                        n=new ScoreNoteEvent(m,(x-left)/width,step,first.staffIndex(),first.staffCount(),
                                y/(float)h,false).withClef(first.clefBottomDiatonic());
                    }
                    edits.add(new Edit(owner,n.withLeadingRest(0).withBeamDotsAndStem(j<quarters?0:1,j==quarters-1?1:0,-1,j<quarters?1:0)));
                }
                if (pos!=ids.size()) continue;
                if (rest>=0) aliases.set(rest);
                var links=new ArrayList<Integer>();
                for (int j=1;j<heads.size();j++) links.add(j<=quarters?0:1);
                return new Plan(edits,links);
            }
        }
        return null;
    }

    // A small fragment at the left bar edge can be a clef shoulder.
    // Drop it only if it lacks a dark body on both planes, is not a
    // source endpoint and the three real owners close a measured bar.
    private static Plan openPulse(ScorePageInterpretation score,List<PlayingTechniqueDetector.Staff> rows,
            List<Integer> ids,BitSet bound,BitSet dropped,byte[] raw,byte[] gray,int w,int h) {
        if (ids.size()!=3 && ids.size()!=4) return null;
        int first=ids.size()-3;
        var notes=score.notes();
        var a=notes.get(ids.get(first));
        var b=notes.get(ids.get(first+1));
        var c=notes.get(ids.get(first+2));
        if (a.unbeamedDurationBeats()!=1 || c.unbeamedDurationBeats()!=1 || a.stemDirection()!=1
                || b.stemDirection()!=0 || Math.abs(b.staffStep()-8)>1 || c.stemDirection()>0
                || b.unbeamedDurationBeats()!=2 && b.unbeamedDurationBeats()!=4
                || b.unbeamedDurationBeats()==2 && first==0) return null;
        if (score.rests().stream().anyMatch(r -> r.measureIndex()==b.measureIndex() && r.staffIndex()==b.staffIndex()))
            return null;
        for (int id:ids) {
            var n=notes.get(id);
            if (bound.get(id) || score.clockContextSource().ownsNote(id) || !plain(n) || n.compactOpening()
                    || n.clefBottomDiatonic()!=b.clefBottomDiatonic() || n.beamCount()!=0 || n.augmentationDots()!=0
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.octaveShift()!=0) return null;
        }
        var region=score.measures().get(b.measureIndex());
        float left=region.left()*w,width=(region.right()-region.left())*w;
        int x=Math.round(left+b.positionInMeasure()*width);
        for (var row:rows) {
            float g=row.gap();
            if (row.index()!=b.staffIndex() || row.count()!=b.staffCount() || g<9 || g>25
                    || Math.abs(b.pageY()*h-row.top())>.37f*g) continue;
            var source=new LoopedDownFlags.Ink(raw,w,h,g);
            var ink=new LoopedDownFlags.Ink(gray,w,h,g);
            int x1=Math.round(left+width*a.positionInMeasure()),y1=Math.round(a.pageY()*h);
            int x2=Math.round(left+width*c.positionInMeasure()),y2=Math.round(c.pageY()*h);
            if (x-x1<5*g || x2-x<5*g || source.mass(x1,y1)<60 || source.mass(x2,y2)<60
                    || !LedgerDividedOval.plainShaft(source,x2,y2)
                    || !LedgerDividedOval.topHalf(source,ink,x,Math.round(row.top()))) continue;
            if (first!=0) {
                var ghost=notes.get(ids.get(0));
                int gx=Math.round(left+width*ghost.positionInMeasure()),gy=Math.round(ghost.pageY()*h);
                if (ghost.measureIndex()!=0 || gx-left>.6f*g || ghost.stemDirection()!=0
                        || ghost.unbeamedDurationBeats()!=1 || Math.abs(gy-row.top())>.35f*g
                        || source.mass(gx,gy)>25 || ink.mass(gx,gy)>55 || !freeEndpoint(score,ids.get(0))) continue;
                // An actual leading stem stays near the head. Require a
                // second, long side of the large loop outside the bar.
                int returnStroke=0;
                for (int d=source.dx(.3);d<=source.dx(2.8);d++)
                    if (source.band(gy+d,gx-source.dx(2.6),gx-source.dx(.7),146)>0
                            && ink.band(gy+d,gx-source.dx(2.6),gx-source.dx(.7),146)>0) returnStroke++;
                if (returnStroke<2*g) continue;
                dropped.set(ids.get(0));
            }
            return new Plan(List.of(new Edit(ids.get(first),a),
                    new Edit(ids.get(first+1),b.withStaffStep(8).withBeamAndStem(0,-1,2)),
                    new Edit(ids.get(first+2),c.withBeamAndStem(0,-1,1))),List.of(0,0));
        }
        return null;
    }

    // A detached dot can be many spaces from its stem in a stretched
    // ensemble column. Require both rasters and a whole measured tail.
    private static Plan dotted(ScorePageInterpretation page,List<PlayingTechniqueDetector.Staff> rows,
            List<Integer> ids,BitSet bound,BitSet aliases,byte[] raw,byte[] gray,int w,int h) {
        var notes=page.notes();
        var first=notes.get(ids.get(0));
        var second=notes.get(ids.get(1));
        if (first.beamCount()!=0 || first.unbeamedDurationBeats()!=1 || first.positionInMeasure()>.2f
                || second.beamCount()<2 || first.followingRestBeats()!=0 || second.positionInMeasure()>.53f) return null;
        var region=page.measures().get(first.measureIndex());
        float start=region.left()*w,width=(region.right()-region.left())*w;
        int unknown=0,restOwner=-1;
        for (int id:ids) {
            var n=notes.get(id);
            if (bound.get(id) || page.clockContextSource().ownsNote(id) || n.clefBottomDiatonic()!=first.clefBottomDiatonic()
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.octaveShift()!=0
                    || n.beamCount()>3 || n.stemDirection()>0 || n.unbeamedDurationBeats()>1
                    || n!=first && n.augmentationDots()!=0 || !plain(n.followingRestBeats()==0?n:n.withFollowingRest(0))) return null;
            if (n.stemDirection()==0) unknown++;
            if (n.followingRestBeats()!=0) {
                if (restOwner>=0 || n.followingRestBeats()!=.5f) return null;
                restOwner=id;
            }
        }
        if (unknown<2) return null;
        int rest=-1;
        for (int i=0;i<page.rests().size();i++) {
            var r=page.rests().get(i);
            if (r.measureIndex()!=first.measureIndex() || r.staffIndex()!=first.staffIndex()) continue;
            if (rest>=0 || r.staffCount()!=first.staffCount() || r.durationBeats()!=.5f || restOwner<0
                    || i>=page.clockContextSource().restCount()
                    || page.clockContextSource().ownsRest(i,first.measureIndex())) return null;
            rest=i;
        }
        if (rest<0 && restOwner>=0) return null;
        scan: for (var row:rows) {
            float gap=row.gap();
            if (row.index()!=first.staffIndex() || row.count()!=first.staffCount() || gap<9 || gap>25
                    || Math.abs(first.pageY()*h-(row.top()+2*gap))>2.5f*gap
                    || (second.positionInMeasure()-first.positionInMeasure())*width<3.5f*gap) continue;
            var ink=new LoopedDownFlags.Ink(gray,w,h,gap);
            var source=new LoopedDownFlags.Ink(raw,w,h,gap);
            var reader=new ScriptRailGroups.Reader(ink,row.top(),gap,true);
            var original=new ScriptRailGroups.Reader(source,row.top(),gap,true);
            var heads=reader.read(Math.round(start+.7f*gap),Math.round(start+width-1.4f*gap));
            if (heads.size()<ids.size() || heads.size()>ids.size()+2
                    || !reader.dot(heads.get(0),heads.get(1),original)
                    || !register(heads,ids,notes,reader,original,start,width,h)
                    || heads.size()<=ids.size() || heads.size()>ids.size()+2) continue;
            var links=new ArrayList<Integer>();
            var hits=new ArrayList<Hit>();
            for (int j=0;j<heads.size();j++) {
                var head=heads.get(j);
                int step=ink.localStep(head.x(),head.y(),row.top());
                if (step<0 || head.dir()!=1 || ink.mass(head.x(),head.y())<75) continue scan;
                hits.add(new Hit(head,step));
                if (j==0) continue;
                var prior=heads.get(j-1);
                int depth=reader.bridges(prior,head,true);
                if (depth>2 || depth!=original.bridges(prior,head,true)) continue scan;
                links.add(depth);
            }
            if (links.get(0)!=0 || links.get(1)!=2) continue;
            var confirmed=sourceHits(raw,w,h,row,hits,gap,links);
            if (confirmed.size()!=hits.size()) continue;
            var edits=new ArrayList<Edit>();
            int ticks=6,k=0;
            boolean matched=rest<0;
            for (int j=0;j<heads.size();j++) {
                var head=heads.get(j);
                int x=head.x(),y=head.y(),step=hits.get(j).step();
                if (confirmed.get(j).step()>=0 && confirmed.get(j).step()!=step) continue scan;
                int depth=ScriptRailGroups.level(links,j);
                if (j>0) {
                    if (depth==0 || links.get(j-1)==0 && j>1 && ticks%4!=0) continue scan;
                    ticks+=depth==2?1:2;
                }
                int owner=k<ids.size()?ids.get(k):-1;
                var n=owner<0?null:notes.get(owner);
                if (n!=null && Math.abs(start+width*n.positionInMeasure()-x)<.58f*gap) {
                    if (Math.abs(n.pageY()*h-y)>.44f*gap || n.staffStep()!=step) continue scan;
                    k++;
                } else {
                    if (j<2) continue scan;
                    if (!matched && ids.get(k-1)==restOwner) {
                        var r=page.rests().get(rest);
                        matched=Math.abs(start+width*r.positionInMeasure()-x)<.4f*gap && Math.abs(r.pageY()*h-y)<.43f*gap;
                    }
                    owner=-1;
                    n=new ScoreNoteEvent(first.measureIndex(),(x-start)/width,step,first.staffIndex(),
                            first.staffCount(),y/(float)h,false).withClef(first.clefBottomDiatonic());
                }
                edits.add(new Edit(owner,n.withFollowingRest(0).withBeamDotsAndStem(depth,j==0?1:0,-1,j==0?1:0)));
            }
            if (ticks!=16 || k!=ids.size() || !matched) continue;
            if (rest>=0) aliases.set(rest);
            return new Plan(edits,links);
        }
        return null;
    }

    // A pen stroke may continue above a down-stem head. Keep an existing
    // owner only when both independent rasters link it on both sides.
    private static boolean register(List<ScriptRailGroups.Head> heads,List<Integer> ids,List<ScoreNoteEvent> notes,
            ScriptRailGroups.Reader reader,ScriptRailGroups.Reader original,float left,float width,int h) {
        float gap=reader.gap();
        boolean inserted=false;
        for (int id:ids) {
            var n=notes.get(id);
            int x=Math.round(left+width*n.positionInMeasure()),y=Math.round(n.pageY()*h);
            int k=0;
            while (k<heads.size() && heads.get(k).x()<x-.58f*gap) k++;
            if (k<heads.size() && Math.abs(heads.get(k).x()-x)<.58f*gap) continue;
            if (inserted || k==0 || k==heads.size() || n.beamCount()==0 || n.stemDirection()!=0
                    || original.ink().mass(x,y)<55 || reader.ink().mass(x,y)<75) return false;
            int shaft=reader.stem(x,y,1);
            if (shaft<0 || Math.abs(original.stem(x,y,1)-shaft)>.22f*gap) return false;
            var head=new ScriptRailGroups.Head(x,y,shaft,1);
            for (var scan:List.of(reader,original)) {
                if (scan.bridges(heads.get(k-1),head,true)<1 || scan.bridges(head,heads.get(k),true)<1) return false;
                int up=0;
                for (int d=scan.d(2);d<=scan.d(3.35);d++)
                    if (scan.ink().band(y-d,x-scan.d(.59),x+scan.d(.6),134)>0) up++;
                if (up>.65f*gap) return false;
            }
            heads.add(k,head);
            inserted=true;
        }
        if (!inserted) return true;
        // A false center on a broad beam has no note owner and lies
        // inside a continuous strip joining the two surrounding stems.
        for (int j=1;j+1<heads.size();j++) {
            var a=heads.get(j-1);var b=heads.get(j+1);var candidate=heads.get(j);
            if (candidate.y()<Math.max(a.y(),b.y())+gap) continue;
            int depth=reader.bridges(a,b,true);
            if (depth<1 || depth>2 || original.bridges(a,b,true)!=depth) continue;
            if (ids.stream().anyMatch(id -> Math.abs(notes.get(id).pageY()*h-candidate.y())<.44f*gap
                    && Math.abs(left+width*notes.get(id).positionInMeasure()-candidate.x())<.58f*gap))
                continue;
            var trace=new Trace(List.of(a,b),List.of(depth),original.ink(),reader.ink(),reader.top());
            if (onBeam(trace,candidate.x(),candidate.y())) {
                heads.remove(j);
                break;
            }
        }
        return true;
    }

    private static Plan ledger(ScorePageInterpretation page,List<PlayingTechniqueDetector.Staff> rows,
            List<Integer> ids,BitSet bound,BitSet dropped,byte[] raw,byte[] gray,int w,int h) {
        var notes=page.notes();
        var first=notes.get(ids.get(0));
        if (first.positionInMeasure()>.2f || first.beamCount()==0 || first.staffStep()<8) return null;
        var region=page.measures().get(first.measureIndex());
        if (!center(first,region,raw,w,h) || !center(first,region,gray,w,h)) return null;
        int beams=0;
        for (int id:ids) {
            var n=notes.get(id);
            if (!plain(n) || n.compactOpening() || n.augmentationDots()!=0 || n.octaveShift()!=0 || n.stemDirection()>0
                    || n.beamCount()>2 || n.clefBottomDiatonic()!=first.clefBottomDiatonic()
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || bound.get(id) || page.clockContextSource().ownsNote(id)) return null;
            if (n.beamCount()>0) beams++;
        }
        // One of the solid heads must be missing and no more than six
        // survive the physical scan below. Reject dense rows before scanning.
        if (beams<2 || beams>=6 || page.rests().stream().anyMatch(r -> r.measureIndex()==first.measureIndex()
                && r.staffIndex()==first.staffIndex())) return null;
        float start=region.left()*w,width=(region.right()-region.left())*w;
        scan: for (var row:rows) {
            float gap=row.gap();
            if (row.index()!=first.staffIndex() || row.count()!=first.staffCount() || gap<9 || gap>25
                    || Math.abs(first.pageY()*h-row.top())>2.5f*gap) continue;
            var ink=new LoopedDownFlags.Ink(gray,w,h,gap);
            var source=new LoopedDownFlags.Ink(raw,w,h,gap);
            var reader=new ScriptRailGroups.Reader(ink,row.top(),gap,true);
            var original=new ScriptRailGroups.Reader(source,row.top(),gap,true);
            int left=Math.round(start+.7f*gap),right=Math.round(start+width-1.4f*gap);
            var oval=LedgerDividedOval.find(original,reader,left,right);
            if (oval==null) continue;
            var heads=reader.read(left,right);
            for (int i=heads.size()-1;i>=0;i--) {
                var a=heads.get(i);
                if (a.dir()!=1) continue scan;
                if (Math.abs(a.x()-oval.x())<.75f*gap) {
                    if (Math.abs(a.y()-oval.y())>.6f*gap || Math.abs(a.shaft()-oval.shaft())>.35f*gap) continue scan;
                    heads.remove(i);
                } else if (source.mass(a.x(),a.y())<55) continue scan;
            }
            if (heads.size()<3 || heads.size()>6) continue;
            heads.add(oval);
            heads.sort(Comparator.comparingInt(ScriptRailGroups.Head::x));
            var links=new ArrayList<Integer>();
            for (int j=1;j<heads.size();j++) {
                var a=heads.get(j-1);var b=heads.get(j);
                int depth=reader.bridges(a,b,true);
                if (depth>2 || original.bridges(a,b,true)!=depth || depth!=0 && (a==oval || b==oval)) continue scan;
                links.add(depth);
            }
            var edits=new ArrayList<Edit>();
            int ticks=0,k=0,extra=-1,missing=0;
            for (int j=0;j<heads.size();j++) {
                var a=heads.get(j);
                int x=a.x(),y=a.y(),depth=ScriptRailGroups.level(links,j);
                if (depth==0 && a!=oval && !LedgerDividedOval.plainShaft(source,x,y)) continue scan;
                if (j>0 && links.get(j-1)==0 && ticks%4!=0) continue scan;
                ticks+=a==oval?8:depth==0?4:depth==1?2:1;
                int owner=k<ids.size()?ids.get(k):-1;
                var n=owner<0?null:notes.get(owner);
                if (n!=null && Math.abs(start+width*n.positionInMeasure()-x)<.55f*gap) {
                    if (Math.abs(n.pageY()*h-y)>.53f*gap) continue scan;
                    k++;
                    if (a==oval) {
                        if (n.beamCount()!=0) continue scan;
                        if (n.staffStep()!=10) {
                            if (k>=ids.size() || Math.abs(n.staffStep()-10)!=1) continue scan;
                            extra=ids.get(k++);
                            var q=notes.get(extra);
                            if (q.beamCount()!=0 || q.staffStep()+n.staffStep()!=20
                                    || Math.abs(q.positionInMeasure()-n.positionInMeasure())*width>.22f*gap
                                    || Math.abs(q.pageY()*h-y)>.53f*gap || n.stemDirection()!=0 || q.stemDirection()!=0
                                    || Math.max(q.unbeamedDurationBeats(),n.unbeamedDurationBeats())!=4
                                    || Math.min(q.unbeamedDurationBeats(),n.unbeamedDurationBeats())!=1
                                    || !freeEndpoint(page,extra) || !freeEndpoint(page,owner)) continue scan;
                        }
                    } else if (n.unbeamedDurationBeats()>1 || n.beamCount()==0 && depth>0
                            || n.beamCount()!=depth && n.stemDirection()!=0) continue scan;
                } else {
                    owner=-1;
                    if (a!=oval && (depth==0 || ++missing>1 || Math.abs(y-row.top()+gap)>.26f*gap
                            || !LedgerDividedOval.exposedRule(source,x,y)
                            || !LedgerDividedOval.exposedRule(ink,x,y))) continue scan;
                }
                if (a==oval || owner<0) n=new ScoreNoteEvent(first.measureIndex(),(x-start)/width,10,first.staffIndex(),
                        first.staffCount(),y/(float)h,false).withClef(first.clefBottomDiatonic());
                edits.add(new Edit(owner,n.withBeamAndStem(depth,-1,a==oval?2:depth==0?1:0)));
            }
            if (missing!=1 || k!=ids.size() || ticks!=16) continue;
            if (extra>=0) dropped.set(extra);
            return new Plan(edits,links);
        }
        return null;
    }

    private static boolean freeEndpoint(ScorePageInterpretation page,int id) {
        if (page.tremoloSource().noteOrigins().get(id).isPresent()) return false;
        var slur=page.slurSource().noteOrigins().get(id);
        return slur.isEmpty() || java.util.stream.Stream.concat(page.slurSource().spans().stream(),
                page.slurSource().candidates().stream()).noneMatch(s -> slur.get().equals(s.start())
                        || slur.get().equals(s.end()));
    }

    private record Plan(List<Edit> edits,List<Integer> links) {}
    private record Trace(List<ScriptRailGroups.Head> heads,List<Integer> links,LoopedDownFlags.Ink raw,
                         LoopedDownFlags.Ink gray,float top) {}

    // Both parts must close independently. Use the complete part to test the
    // other scan's registration, never as a source for unread pitches.
    private static Plan paired(ScorePageInterpretation page,List<PlayingTechniqueDetector.Staff> rows,
            List<Integer> full,List<Integer> partial,BitSet bound,BitSet dropped,BitSet aliases,
            byte[] raw,byte[] gray,int w,int h) {
        if (full.size()<8 || full.size()>16 || partial.size()<full.size()-2 || partial.size()>full.size()+1)
            return null;
        var notes=page.notes();
        int ticks=0;
        for (int id:full) {
            var n=notes.get(id);
            if (n.beamCount()<1 || n.beamCount()>2 || n.stemDirection()!=-1 || !plain(n)
                    || n.augmentationDots()!=0 || bound.get(id) || page.clockContextSource().ownsNote(id)) return null;
            ticks+=n.beamCount()==1?2:1;
        }
        if (ticks!=16) return null;
        var first=notes.get(partial.get(0));
        int damaged=0;
        for (var id:partial) {
            var n=notes.get(id);
            if (bound.get(id) || page.clockContextSource().ownsNote(id) || n.clefBottomDiatonic()!=first.clefBottomDiatonic()
                    || n.stemDirection()>0 || n.beamCount()>2 || n.augmentationDots()!=0 || n.octaveShift()!=0
                    || n.followingRestBeats()!=0 && id.intValue()!=partial.get(partial.size()-1)
                    || n.beamCount()==0 && n.unbeamedDurationBeats()!=1
                    || !plain(n.followingRestBeats()>0?n.withFollowingRest(0):n)) return null;
            if (n.stemDirection()==0) damaged++;
        }
        if (damaged<2) return null;
        var region=page.measures().get(first.measureIndex());
        if (!matchingColumns(notes,full,partial,region,raw,w,h)) return null;
        var proof=trace(rows,region,notes,full,notes.get(full.get(0)),null,raw,gray,w,h);
        if (proof==null) return null;
        var lane=trace(rows,region,notes,full,first,proof,raw,gray,w,h);
        if (lane==null) return null;
        float start=region.left()*w,width=(region.right()-region.left())*w,g=lane.gray().gap();
        int terminal=partial.get(partial.size()-1),rest=trailing(page,terminal,start,width,lane);
        if (rest < -1) return null;
        var edits=new ArrayList<Edit>();
        var used=new BitSet();
        int interval=Integer.MIN_VALUE,retained=0;
        for (int j=0;j<full.size();j++) {
            var head=lane.heads().get(j);
            int x=head.x(),y=head.y(),owner=-1;
            for (int id:partial) {
                var n=notes.get(id);
                if (Math.abs(start+width*n.positionInMeasure()-x)>.6f*g || Math.abs(n.pageY()*h-y)>.45f*g) continue;
                if (owner>=0 || used.get(id)) return null;
                owner=id;
            }
            int a=lane.gray().localStep(x,y,lane.top()),b=lane.raw().localStep(x,y,lane.top());
            var old=owner<0?null:notes.get(owner);
            if (a<0 && old==null || a>=0 && b>=0 && a!=b) return null;
            int step=a<0?old.staffStep():a;
            int delta=step-notes.get(full.get(j)).staffStep();
            if (j==0) interval=delta;
            if (delta!=interval) return null;
            if (old!=null) {
                if (Math.abs(old.staffStep()-step)>1 || old.staffStep()!=step
                        && old.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return null;
                used.set(owner);
                if (step==old.staffStep()) retained++;
            }
            var n=old==null?new ScoreNoteEvent(first.measureIndex(),(x-start)/width,step,first.staffIndex(),
                    first.staffCount(),y/(float)h,false).withClef(first.clefBottomDiatonic()):old.withStaffStep(step);
            edits.add(new Edit(owner,n.withFollowingRest(0).withBeamAndStem(ScriptRailGroups.level(lane.links(),j),-1,0)));
        }
        if (retained<full.size()-2 || used.cardinality()<partial.size()-2 || rest>=0 && !used.get(terminal)) return null;
        for (int id:partial) if (!used.get(id)) {
            var n=notes.get(id);
            if (n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.stemDirection()!=0
                    || !freeEndpoint(page,id)) return null;
            int x=Math.round(start+width*n.positionInMeasure()),y=Math.round(n.pageY()*h);
            if (n.beamCount()>0? !onBeam(lane,x,y):!faint(lane,x,y)) return null;
        }
        for (int id:partial) if (!used.get(id)) dropped.set(id);
        if (rest>=0) aliases.set(rest);
        return new Plan(edits,lane.links());
    }

    private static boolean faint(Trace lane,int x,int y) {
        int d=lane.raw().dx(.85),dark=0;
        if (x<d || y<d || x+d>=lane.raw().w() || y+d>=lane.raw().h()) return false;
        for (int j=y-d;j<=y+d;j++) {
            if (lane.raw().band(j,x-d,x+d,100)!=0) return false;
            dark+=lane.gray().band(j,x-d,x+d,95);
        }
        return dark<.3f*lane.raw().gap()*lane.raw().gap();
    }

    private static int trailing(ScorePageInterpretation page,int terminal,float start,float width,Trace lane) {
        var n=page.notes().get(terminal);
        int alias=-1;
        for (int i=0;i<page.rests().size();i++) {
            var r=page.rests().get(i);
            if (r.measureIndex()!=n.measureIndex() || r.staffIndex()!=n.staffIndex()) continue;
            var a=lane.raw(); int d=a.dx(.55);
            int x=Math.round(start+width*r.positionInMeasure()), y=Math.round(r.pageY()*a.h());
            int half=Math.round(.5f*r.pageHeight()*a.h());
            if (r.staffCount()!=n.staffCount() || x<d || y<half || x+d>=a.w() || y+half>=a.h()
                    || alias>=0 || r.isFullMeasure() || r.durationBeats()!=n.followingRestBeats()
                    || i>=page.clockContextSource().restCount() || page.clockContextSource().ownsRest(i,n.measureIndex())
                    || x<start+width-2*a.gap() || half<d || half>2*a.gap()) return -2;
            int ink=0;
            for (int row=y-half;row<=y+half;row++) {
                if (a.band(row,x-d,x+d,130)!=0) return -2;
                ink+=lane.gray().band(row,x-d,x+d,82);
            }
            if (ink>.04f*a.gap()*a.gap()) return -2;
            alias=i;
        }
        return alias<0 && n.followingRestBeats()>0?-2:alias;
    }

    private static boolean onBeam(Trace lane,int x,int y) {
        var ink=lane.raw();
        for (int j=0;j<lane.links().size();j++) {
            if (lane.links().get(j)==0) continue;
            var a=lane.heads().get(j); var b=lane.heads().get(j+1);
            if (x<a.shaft() || x>b.shaft() || y<Math.max(a.y(),b.y())+ink.gap()) continue;
            int lo=Math.max(x-ink.dx(1.2),a.shaft()),hi=Math.min(x+ink.dx(1.2),b.shaft());
            for (int v=y-ink.dx(.45);v<=y+ink.dx(.45);v++)
                if (ink.band(v,lo,hi,115)>ink.gap() && lane.gray().band(v,lo,hi,115)>ink.gap()) return true;
        }
        return false;
    }

    private static Trace trace(List<PlayingTechniqueDetector.Staff> rows,MeasureRegion region,
            List<ScoreNoteEvent> notes,List<Integer> full,ScoreNoteEvent first,Trace proof,
            byte[] raw,byte[] gray,int w,int h) {
        float start=region.left()*w,width=(region.right()-region.left())*w;
        for (var row:rows) {
            if (row.index()!=first.staffIndex() || row.count()!=first.staffCount() || row.gap()<9 || row.gap()>25
                    || Math.abs(first.pageY()*h-(row.top()+2*row.gap()))>4.5f*row.gap()) continue;
            scale: for (float scale:new float[]{1,1.04f,.96f,1.08f}) {
                float gap=row.gap()*scale;
                var ink=new LoopedDownFlags.Ink(gray,w,h,gap);
                var source=new LoopedDownFlags.Ink(raw,w,h,gap);
                var reader=new ScriptRailGroups.Reader(ink,row.top(),gap,true);
                var detected=reader.read(Math.round(start+.7f*gap),Math.round(start+width-1.4f*gap)).stream()
                        .filter(n -> n.dir()==1 && n.y()<row.bottom()+.55f*gap).toList();
                if (detected.size()<full.size() || detected.size()>full.size()+1) continue;
                var heads=new ArrayList<ScriptRailGroups.Head>();
                var assigned=new BitSet();
                var hits=new ArrayList<Hit>();
                var links=new ArrayList<Integer>();
                for (int j=0;j<full.size();j++) {
                    var n=notes.get(full.get(j)); float x=start+n.positionInMeasure()*width;
                    ScriptRailGroups.Head best=null;
                    for (var head:detected) if (Math.abs(head.x()-x)<.65f*gap
                            && (best==null || Math.abs(head.x()-x)<Math.abs(best.x()-x))) best=head;
                    if (best==null || !heads.isEmpty() && best.x()<=heads.get(heads.size()-1).x() || proof==null && Math.abs(n.pageY()*h-best.y())>.5f*gap) continue scale;
                    assigned.set(detected.indexOf(best));
                    // Antialiasing may move the darkest prepared center a
                    // pixel off the raw oval. Recheck stems and bridges at
                    // the strongest common center before accepting a shift.
                    if (source.mass(best.x(),best.y())<55) {
                        int x0=best.x(),y0=best.y(),strength=0;
                        for (int y=y0-1;y<=y0+1;y++) {
                            int m=source.mass(x0,y);
                            if (m<55 || m<=strength || ink.mass(x0,y)<76 || reader.stem(x0,y,1)!=best.shaft()) continue;
                            best=new ScriptRailGroups.Head(x0,y,best.shaft(),1);
                            strength=m;
                        }
                    }
                    if (j>0) links.add(reader.bridges(heads.get(j-1),best));
                    heads.add(best);
                    hits.add(new Hit(best,n.staffStep()));
                }
                if (proof!=null && !links.equals(proof.links())) continue;
                int ticks=0;
                for (int i=0;i<heads.size();i++) {
                    int level=ScriptRailGroups.level(links,i);
                    if (level!=notes.get(full.get(i)).beamCount()) continue scale;
                    ticks+=level==1?2:1;
                    if (i<links.size() && links.get(i)==0 && ticks%4!=0) continue scale;
                }
                if (sourceHits(raw,w,h,row,hits,gap,links).size()!=hits.size()) continue;
                var result=new Trace(heads,links,source,ink,row.top());
                for (int j=0;j<detected.size();j++) if (!assigned.get(j)) {
                    var extra=detected.get(j);
                    if (!onBeam(result,extra.x(),extra.y())) continue scale;
                }
                return result;
            }
        }
        return null;
    }

    // A bent rest may inherit the head label while a curved downstem
    // receives a short rest. Require a separate complete pulse as well
    // as a head, pitch and unbranched shaft on both images at each beat.
    private static boolean quarterPulse(List<ScoreNoteEvent> notes,List<Integer> ids) {
        if (ids.size()!=4) return false;
        int occupied=0;
        for (int id:ids) {
            var n=notes.get(id);
            if (!plain(n) || n.beamCount()!=0 || n.unbeamedDurationBeats()!=1 || n.augmentationDots()!=0)
                return false;
            int beat=(int)(4*n.positionInMeasure());
            if (beat<0 || beat>=4 || Math.abs(4*n.positionInMeasure()-beat-.5f)>.36f) return false;
            occupied|=1<<beat;
        }
        return occupied==15;
    }

    private record QuarterScan(LoopedDownFlags.Ink ink,int top) {
        float stroke(int x,double offset,double low,double high) {
            int y=top+ink.dx(offset),r=ink.dx(1.46),sum=0,n=0,last=-1;
            for (int u=x-r;u<=x+r;u++) if (ink.dark(u,y,132)) {
                if (n>0 && u>last+2) return Float.NaN;
                n++;
                sum+=u-x;
                last=u;
            }
            return n>=low*ink.gap() && n<=high*ink.gap()?(float)sum/n:Float.NaN;
        }
        boolean bend(int x) {
            float g=ink.gap();
            float a=stroke(x,1.3,.37,1.32),b=stroke(x,2.24,.28,.95),c=stroke(x,3.56,.1,.57);
            return a-b>.55f*g && a-b<1.6f*g && c-b>.46f*g && c-b<1.35f*g;
        }
        // A thresholded detector can miss a competing note or accidental
        // between two columns. Veto dense independent strokes on either plane.
        boolean clear(int left,int right) {
            int span=ink.dx(1),end=top+ink.dx(4.6);
            for (int x=left;x<=right;x++) {
                int count=0,start=top-ink.dx(.5);
                for (int y=start;y<=end;y++) {
                    if (ink.dark(x,y,110)) count++;
                    if (y-start>=span && ink.dark(x,y-span,110)) count--;
                    if (count>=.5f*ink.gap()) return false;
                }
            }
            return true;
        }
        boolean solid(int x,int y) {
            if (ink.mass(x,y)<55) return false;
            int shaft=0,opposite=0,branches=0;
            for (int i=ink.dx(.72);i<ink.dx(2.68);i++) {
                if (ink.band(y+i,x-ink.dx(.25),x+ink.dx(.75),174)>0) shaft++;
                if (ink.band(y-i,x-ink.dx(.25),x+ink.dx(.75),174)>0) opposite++;
                if (ink.band(y+i,x-ink.dx(.5),x+ink.dx(.95),135)>ink.dx(.38)) branches++;
            }
            return shaft>=1.52*ink.gap() && opposite<.74*ink.gap() && branches<.56*ink.gap();
        }
    }

    private static Plan quarters(ScorePageInterpretation score,List<PlayingTechniqueDetector.Staff> rows,
            List<Integer> ids,BitSet bound,BitSet dropped,BitSet aliases,List<ScoreRestEvent> additions,
            byte[] raw,byte[] gray,int w,int h) {
        if (ids.isEmpty() || ids.size()>2) return null;
        int last=-1,first=-1,mid=-1;
        var notes=score.notes();
        var n=notes.get(ids.get(0));
        int m=n.measureIndex();
        var region=score.measures().get(m);
        float left=region.left()*w,width=(region.right()-region.left())*w;
        for (int id:ids) {
            var a=notes.get(id);
            if (a.beamCount()!=0 || a.unbeamedDurationBeats()!=1 || a.augmentationDots()!=0
                    || a.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || a.clefBottomDiatonic()!=n.clefBottomDiatonic() || a.stemDirection()>0
                    || !plain(a.withLeadingRest(0).withFollowingRest(0))
                    || bound.get(id) || score.clockContextSource().ownsNote(id)) return null;
            float pos=a.positionInMeasure();
            if (pos>.76f && pos<.95f && a.stemDirection()<0 && last<0) last=id;
            else if (pos>.07f && pos<.23f && a.stemDirection()==0 && freeEndpoint(score,id)) first=id;
            else if (pos>.53f && pos<.7f) mid=id;
            else return null;
        }
        if (last<0) return null;
        int leading=-1,inner=-1;
        for (int i=0;i<score.rests().size();i++) {
            var r=score.rests().get(i);
            if (r.measureIndex()!=m || r.staffIndex()!=n.staffIndex()) continue;
            if (r.staffCount()!=n.staffCount() || aliases.get(i)
                    || i>=score.clockContextSource().restCount() || score.clockContextSource().ownsRest(i,m)) return null;
            if (r.positionInMeasure()>.07f && r.positionInMeasure()<.23f && r.durationBeats()==.25 && leading<0) leading=i;
            else if (r.positionInMeasure()>.53f && r.positionInMeasure()<.7f && r.durationBeats()==.5 && inner<0) inner=i;
            else return null;
        }
        if ((first<0)==(leading<0) || (mid<0)==(inner<0)) return null;
        double claimed=0,printed=0;
        for (int id:ids) claimed+=notes.get(id).leadingRestBeats()+notes.get(id).followingRestBeats();
        if (leading>=0) printed+=score.rests().get(leading).durationBeats();
        if (inner>=0) printed+=score.rests().get(inner).durationBeats();
        if (claimed!=printed) return null;
        float restPos=first>=0?notes.get(first).positionInMeasure():score.rests().get(leading).positionInMeasure();
        float thirdPos=mid>=0?notes.get(mid).positionInMeasure():score.rests().get(inner).positionInMeasure();
        int rx=Math.round(left+width*restPos);
        for (var row:rows) {
            if (row.count()!=n.staffCount() || row.index()!=n.staffIndex()) continue;
            float gap=row.gap();
            if (!(gap>=10 && gap<=24 && width>18*gap && width<42*gap)) continue;
            int top=Math.round(row.top());
            float restY=h*(first>=0?notes.get(first).pageY():score.rests().get(leading).pageY());
            if (Math.abs(restY-top-2.25f*gap)>gap) continue;
            var source=new QuarterScan(new LoopedDownFlags.Ink(raw,w,h,gap),top);
            var prepared=new QuarterScan(new LoopedDownFlags.Ink(gray,w,h,gap),top);
            if (!source.bend(rx) || !prepared.bend(rx)) continue;
            var reader=new ScriptRailGroups.Reader(prepared.ink(),row.top(),gap,true);
            var heads=reader.read(rx+Math.round(2*gap),Math.round(left+width-gap));
            if (heads.size()!=3) continue;
            int margin=Math.round(gap),from=rx+Math.round(1.32f*gap);
            for (var head:heads) {
                if (!source.clear(from,head.x()-margin) || !prepared.clear(from,head.x()-margin)) return null;
                from=head.x()+margin;
            }
            int end=Math.round(left+width)-margin;
            if (!source.clear(from,end) || !prepared.clear(from,end)) return null;
            var edits=new ArrayList<Edit>();
            float beat=(left+width*notes.get(last).positionInMeasure()-rx)/3;
            for (int j=0;j<3;j++) {
                var head=heads.get(j);
                int x=head.x(),y=head.y(),id=j==0?-1:j==1?mid:last;
                float pos=(x-left)/width;
                if (head.dir()!=1 || Math.abs(x-rx-(j+1)*beat)>gap
                        || j==1 && Math.abs(pos-thirdPos)*width>.5f*gap
                        || j==1 && inner>=0 && Math.abs(score.rests().get(inner).pageY()*h-y)>.55f*gap
                        || !source.solid(x,y) || !prepared.solid(x,y)) return null;
                int step=prepared.ink().localStep(x,y,row.top());
                float offset=(row.top()-y)/gap*2+8;
                if (step<2 || step>8 || Math.abs(offset-step)>(id<0?.4f:.5f)) return null;
                var owner=id<0?new ScoreNoteEvent(m,pos,step,n.staffIndex(),n.staffCount(),y/(float)h,false)
                        .withClef(n.clefBottomDiatonic()):notes.get(id);
                if (owner.staffStep()!=step || Math.abs(owner.pageY()*h-y)>.32f*gap) return null;
                var event=owner.withBeamDotsAndStem(0,0,-1,1).withLeadingRest(j==0?1:0).withFollowingRest(0);
                edits.add(new Edit(id,event));
            }
            if (leading>=0) aliases.set(leading);
            if (inner>=0) aliases.set(inner);
            if (first>=0) dropped.set(first);
            additions.add(new ScoreRestEvent(m,restPos,(top+2.5f*gap)/h,3*gap/h,n.staffIndex(),n.staffCount(),1));
            return new Plan(edits,List.of(0,0));
        }
        return null;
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
    private static RestClaim pulseRest(ScorePageInterpretation score,Run run,byte[] raw,byte[] gray,int w,int h) {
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
            if (claimed==0 && x<head.x()-gap) {
                choice=naturalTail(rest,edits.get(0).note(),head,x,gap,raw,gray,w,h)
                        ?new RestClaim(i,false):RestClaim.PRESERVE;
            }
            else if (claimed==1 && edits.get(0).owner()<0 && rest.durationBeats()==.5
                    && rest.pageHeight()*h<1.75f*gap && Math.abs(x-head.x())<.35f*gap
                    && Math.abs(rest.pageY()*h-head.y())<.35f*gap) choice=new RestClaim(i,false);
            else return null;
        }
        return claimed>=0 && choice==RestClaim.CLEAR?null:choice;
    }

    private static BitSet beamOwners(ScorePageInterpretation score) {
        var bound=new BitSet();
        var source=score.beamSource().resolve();
        for (var group:source.groups())
            for (var column:group.columns()) column.owners().forEach(bound::set);
        for (var column:source.detachedColumns()) column.owners().forEach(bound::set);
        return bound;
    }

    // A downstem pair may be read as rests on the accidental and second
    // head. Require an independently complete parallel part, a real beam
    // and the closed space inside the long note on both rasters.
    private static Plan opening(ScorePageInterpretation score,List<PlayingTechniqueDetector.Staff> rows,
            List<Integer> ids,Map<Lane,List<Integer>> lanes,BitSet bound,BitSet aliases,
            byte[] raw,byte[] gray,int w,int h) {
        var notes=score.notes();
        var first=notes.get(ids.get(0));
        var last=notes.get(ids.get(1));
        if (first.clefBottomDiatonic()!=last.clefBottomDiatonic() || last.leadingRestBeats()!=0) return null;
        for (int id:ids) {
            var n=notes.get(id);
            if (bound.get(id) || score.clockContextSource().ownsNote(id) || !plain(n.withLeadingRest(0))
                    || n.augmentationDots()!=0 || n.beamCount()!=0 || n.unbeamedDurationBeats()!=1
                    || n.octaveShift()!=0 || n.compactOpening() || n.stemDirection()>0
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return null;
        }
        int m=first.measureIndex();
        var region=score.measures().get(m);
        float left=region.left()*w,width=(region.right()-region.left())*w;
        int alias=-1;
        for (int i=0;i<score.rests().size();i++) {
            var r=score.rests().get(i);
            if (r.measureIndex()!=m || r.staffIndex()!=first.staffIndex()) continue;
            if (r.staffCount()!=first.staffCount() || alias!=-1 || r.isFullMeasure()
                    || r.durationBeats()!=first.leadingRestBeats() || i>=score.clockContextSource().restCount()
                    || score.clockContextSource().ownsRest(i,m)) return null;
            alias=i;
        }
        if (alias<0 && first.leadingRestBeats()!=0) return null;
        for (var part:lanes.values()) {
            if (part.size()!=4) continue;
            var a=notes.get(part.get(0)); var b=notes.get(part.get(1));
            var c=notes.get(part.get(2)); var d=notes.get(part.get(3));
            if (a.staffCount()!=first.staffCount() || a.beamCount()!=1 || b.beamCount()!=1
                    || c.beamCount()!=0 || c.unbeamedDurationBeats()!=2 || d.beamCount()!=0
                    || d.unbeamedDurationBeats()!=1 || a.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_NATURAL
                    || part.stream().anyMatch(id -> !plain(notes.get(id)) || notes.get(id).augmentationDots()!=0)) continue;
            int delta=last.staffStep()-d.staffStep(),step=c.staffStep()+delta;
            if (Math.abs(first.staffStep()-step)!=1 || step<1 || step>7 || step%2==0) continue;
            for (var row:rows) {
                float g=row.gap();
                if (row.index()!=first.staffIndex() || row.count()!=first.staffCount() || g<10 || g>26
                        || Math.abs(first.pageY()*h-row.top()-(8-first.staffStep())*.5f*g)>.35f*g
                        || Math.abs(c.positionInMeasure()-first.positionInMeasure())*width>.68f*g
                        || Math.abs(d.positionInMeasure()-last.positionInMeasure())*width>.68f*g) continue;
                var source=new LoopedDownFlags.Ink(raw,w,h,g);
                var ink=new LoopedDownFlags.Ink(gray,w,h,g);
                int x=Math.round(left+c.positionInMeasure()*width),y=Math.round(row.top()+(8-step)*.5f*g);
                if (!wideOval(source,x,y) || !wideOval(ink,x,y) || ink.localStep(x,y,row.top())!=step) continue;
                var reader=new ScriptRailGroups.Reader(ink,row.top(),g,true);
                var original=new ScriptRailGroups.Reader(source,row.top(),g,true);
                var heads=reader.read(Math.round(left+.7f*g),Math.round(left+width-g));
                int skip=heads.size()-3;
                if (skip<0 || skip>1) continue;
                var one=heads.get(skip); var two=heads.get(skip+1); var end=heads.get(skip+2);
                if (skip==1 && (Math.abs(heads.get(0).y()-one.y())>.35f*g
                        || one.x()-heads.get(0).x()>1.75f*g || reader.bridges(heads.get(0),one)!=0)
                        || reader.bridges(one,two)!=1 || original.bridges(one,two)!=1 || reader.bridges(two,end)!=0
                        || Math.abs(end.x()-left-last.positionInMeasure()*width)>.45f*g
                        || Math.abs(end.y()-last.pageY()*h)>.3f*g || ink.localStep(end.x(),end.y(),row.top())!=last.staffStep()
                        || source.mass(end.x(),end.y())<45 || one.x()<left+2.3f*g
                        || !openingHead(one,a,source,ink,row.top(),delta,left,width)
                        || !openingHead(two,b,source,ink,row.top(),delta,left,width)
                        // Contrast correction can close the tiny eye. Read the
                        // original sign, with the parallel written natural as witness.
                        || !ScriptNatural.staggered(source,source,one.x(),one.y())
                        || ScriptNatural.sharp(source,ink,one.x(),one.y())) continue;
                if (alias>=0) {
                    var r=score.rests().get(alias);
                    float rx=left+r.positionInMeasure()*width,ry=r.pageY()*h;
                    boolean sign=r.durationBeats()==1 && one.x()-rx>=.9f*g && one.x()-rx<=1.6f*g
                            && ry-one.y()>.6f*g && ry-one.y()<1.5f*g && r.pageHeight()*h>=2*g;
                    boolean head=r.durationBeats()==.5 && Math.abs(rx-two.x())<.35f*g
                            && Math.abs(ry-two.y())<.45f*g && r.pageHeight()*h<=2*g;
                    if (!sign && !head) continue;
                    aliases.set(alias);
                }
                var edits=new ArrayList<Edit>();
                for (var head:List.of(one,two)) {
                    var n=new ScoreNoteEvent(m,(head.x()-left)/width,ink.localStep(head.x(),head.y(),row.top()),
                            row.index(),row.count(),head.y()/(float)h,false).withClef(first.clefBottomDiatonic());
                    if (head==one) n=n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                    edits.add(new Edit(-1,n.withBeamAndStem(1,-1,0)));
                }
                edits.add(new Edit(ids.get(0),new ScoreNoteEvent(m,(x-left)/width,step,row.index(),row.count(),
                        y/(float)h,false).withClef(first.clefBottomDiatonic()).withBeamAndStem(0,-1,2)));
                edits.add(new Edit(ids.get(1),last));
                return new Plan(edits,List.of(1,0,0));
            }
        }
        return null;
    }

    // Ledger strokes can hide adjacent heads in a run of returning flags.
    // Read the missing columns from their own stems before comparing any
    // other part. A matching part alone never supplies a pitch or duration.
    private static Plan ledgerPickup(ScorePageInterpretation score,List<PlayingTechniqueDetector.Staff> rows,
            List<Integer> ids,Map<Lane,List<Integer>> lanes,BitSet bound,byte[] raw,byte[] gray,int w,int h) {
        if (ids.size()<3 || ids.size()>6) return null;
        var notes=score.notes();
        var first=notes.get(ids.get(0)); var last=notes.get(ids.get(ids.size()-1));
        int m=first.measureIndex();
        if (first.positionInMeasure()<.08f || first.positionInMeasure()>.26f || first.beamCount()!=0
                || last.beamCount()!=0 || first.staffStep()<8 || last.staffStep()<8
                || last.positionInMeasure()<.72f || score.rests().stream().anyMatch(r ->
                        r.measureIndex()==m && r.staffIndex()==first.staffIndex())) return null;
        for (int id:ids) {
            var n=notes.get(id);
            if (!plain(n) || bound.get(id) || score.clockContextSource().ownsNote(id) || n.augmentationDots()!=0
                    || n.stemDirection()>0 || n.beamCount()>2 || n.unbeamedDurationBeats()>1
                    || n.octaveShift()!=0 || n.compactOpening() || n.clefBottomDiatonic()!=first.clefBottomDiatonic()
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return null;
        }
        var region=score.measures().get(m);
        float left=region.left()*w,width=(region.right()-region.left())*w;
        for (var row:rows) {
            float g=row.gap();
            if (row.index()!=first.staffIndex() || row.count()!=first.staffCount() || g<10 || g>26
                    || Math.abs(first.pageY()*h-row.top()-(8-first.staffStep())*.5f*g)>.5f*g) continue;
            var source=new LoopedDownFlags.Ink(raw,w,h,g);
            var ink=new LoopedDownFlags.Ink(gray,w,h,g);
            if (!pickupMark(source,ink,left,row.top())) return null;
            var edits=new ArrayList<Edit>();
            int previous=-1,weak=-1,added=0,sign=-1;
            for (int id:ids) {
                var n=notes.get(id);
                int x=Math.round(left+width*n.positionInMeasure()),y=Math.round(h*n.pageY());
                if (source.mass(x,y)<52) {
                    if (weak>=0 || n==first || n==last || n.beamCount()!=0) return null;
                    weak=id;
                    continue;
                }
                if (previous>=0 && x-previous>5.6f*g) {
                    // A filled note crossing a ledger has a dark vertical
                    // expansion on both sides of it and a separate shaft.
                    int center=Math.round(row.top()-g);
                    for (int u=previous+ink.dx(2.5);u<=x-ink.dx(2.5);u++) {
                        int bx=0,by=0,best=0;
                        if (source.mass(u,center)<54) continue;
                        for (int a=u;a<=Math.min(u+ink.dx(1.65),x-ink.dx(2.5));a++)
                            for (int b=center-ink.dx(.26);b<=center+ink.dx(.26);b++) {
                                int mass=source.mass(a,b)+ink.mass(a,b);
                                if (mass>best) { best=mass; bx=a; by=b; }
                            }
                        if (best<135 || source.mass(bx,by)<56 || ink.localStep(bx,by,row.top())!=10
                                || !longReturn(source,bx,by,true,false) || !longReturn(ink,bx,by,false,false)) continue;
                        if (bx-previous>5.6f*g || edits.size()>6) return null;
                        var found=new ScoreNoteEvent(m,(bx-left)/width,10,row.index(),row.count(),by/(float)h,false)
                                .withClef(first.clefBottomDiatonic()).withBeamAndStem(1,-1,0);
                        if (ScriptNatural.sharp(source,ink,bx,by)) return null;
                        if (ScriptNatural.staggered(source,ink,bx,by,2.8f*g)) {
                            if (sign>=0) return null;
                            sign=edits.size();
                            found=found.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                        }
                        if (weak>=0 && (Math.abs(left+width*notes.get(weak).positionInMeasure()-bx)>.75f*g
                                || Math.abs(h*notes.get(weak).pageY()-by)>.75f*g)) return null;
                        edits.add(new Edit(weak,found));
                        weak=-1;
                        previous=bx;
                        added++;
                        u=bx+ink.dx(2.5)-1;
                    }
                }
                if (weak>=0 || previous>=0 && (x-previous<2.45f*g || x-previous>5.6f*g)) return null;
                boolean end=n==last;
                if ((end || LoopedDownFlags.centered(source,x,y,true)!=1 || LoopedDownFlags.centered(ink,x,y,false)!=1)
                        && (!longReturn(source,x,y,true,end) || !longReturn(ink,x,y,false,end))) return null;
                var note=n.withBeamAndStem(end?0:1,-1,end?1:0);
                if (n==first) note=note.withLeadingRest(.5f);
                edits.add(new Edit(id,note));
                previous=x;
            }
            // The initial short rest, every return, and the unflagged tail
            // must close the meter without borrowing time from another lane.
            if (added<1 || sign<0 || .5+(edits.size()-1)*.5+1!=4) return null;
            var original=new ScriptRailGroups.Reader(source,row.top(),g,true);
            var prepared=new ScriptRailGroups.Reader(ink,row.top(),g,true);
            ScriptRailGroups.Head prior=null;
            for (var edit:edits) {
                var n=edit.note();
                int x=Math.round(left+n.positionInMeasure()*width);
                var head=new ScriptRailGroups.Head(x,Math.round(n.pageY()*h),x,1);
                if (prior!=null && (original.singleRail(prior,head) || prepared.singleRail(prior,head)
                        || original.bridges(prior,head)>1 || prepared.bridges(prior,head)>1
                        || crowdedDot(source,prior,head) || prepared.sourceDot(prior,head,original))) return null;
                prior=head;
            }
            for (var peer:lanes.values()) {
                if (peer==ids || peer.size()<3 || peer.size()>edits.size()) continue;
                int delta=Integer.MIN_VALUE,matches=0,previousMatch=-1;
                boolean confirmed=false;
                for (int id:peer) {
                    var n=notes.get(id);
                    if (n.staffCount()!=row.count()) break;
                    for (int i=previousMatch+1;i<edits.size();i++) {
                        var local=edits.get(i).note();
                        if (Math.abs(local.positionInMeasure()-n.positionInMeasure())*width>1.25f*g) continue;
                        int d=n.staffStep()-local.staffStep();
                        if (delta!=Integer.MIN_VALUE && delta!=d) break;
                        delta=d;
                        previousMatch=i;
                        matches++;
                        if (i==sign) {
                            for (var r:rows) if (r.index()==n.staffIndex() && r.count()==n.staffCount()
                                    && Math.abs(r.gap()-g)<.2f*g && Math.abs(n.pageY()*h-r.top()-(8-n.staffStep())*.5*g)<.6f*g
                                    && pickupMark(source,ink,left,r.top())) confirmed=true;
                        }
                        break;
                    }
                }
                if (confirmed && matches==peer.size()) return new Plan(edits,java.util.Collections.nCopies(edits.size()-1,0));
            }
            return null;
        }
        return null;
    }

    private static boolean pickupMark(LoopedDownFlags.Ink source,LoopedDownFlags.Ink ink,float left,float top) {
        float g=source.gap();
        var a=new ScriptRailGroups.Reader(ink,top,g,true);
        var b=new ScriptRailGroups.Reader(source,top,g,true);
        return a.sourceDot(Math.round(left+.6f*g),Math.round(left+3*g),Math.round(top-.7f*g),b);
    }

    private static boolean longReturn(LoopedDownFlags.Ink z,int x,int y,boolean raw,boolean end) {
        float g=z.gap();
        int shaft=0,open=0,arm=0,turn=0;
        for (int d=z.dx(.85);d<=z.dx(2.48);d++) {
            int j=y+d;
            if (z.band(j,x-z.dx(.32),x+z.dx(.59),175)>0) shaft++;
            if (z.band(j,x+z.dx(.65),x+z.dx(1),148)==0) open++;
            int r=z.band(j,x+z.dx(1.06),x+z.dx(2.5),175);
            if (r>0 && r<=z.dx(.54)) arm++;
        }
        if (shaft<1.3f*g || open<1.05f*g) return false;
        if (end) {
            if (arm>.8f*g) return false;
            int tail=0;
            for (int d=z.dx(2.5);d<=z.dx(4);d++)
                if (z.band(y+d,x-z.dx(.23),x+z.dx(.72),172)>0) tail++;
            return tail>1.1f*g;
        }
        if (arm<1.1f*g) return false;
        for (int d=z.dx(2.48);d<=z.dx(3.85);d++) {
            int j=y+d;
            if (z.band(j,x+z.dx(.48),x+z.dx(1.55),raw?179:145)>=z.dx(.49)
                    && z.band(j,x-z.dx(.66),x-z.dx(.12),raw?140:90)<z.dx(.22)
                    && z.band(j,x+z.dx(2.2),x+z.dx(2.85),raw?140:90)<z.dx(.22)) turn++;
        }
        return turn>=1;
    }

    // A compact dot near an arm may not fit the ordinary dot reader's
    // clearance window. Even a narrow white margin vetoes an equal pulse.
    private static boolean crowdedDot(LoopedDownFlags.Ink z,ScriptRailGroups.Head a,ScriptRailGroups.Head b) {
        int right=b.x()-z.dx(.82);
        for (int x=a.x()+z.dx(.9);x<=right;x++) {
            for (int y=a.y()-z.dx(.86);y<=a.y()+z.dx(.6);y++) {
                if (!z.dark(x,y,116) || z.dark(x-1,y,116)) continue;
                int end=x;
                while (end<=right && z.dark(end,y,116)) end++;
                if (end-x<z.dx(.2) || end-x>z.dx(.55)) continue;
                int lo=y,hi=y,mid=(x+end-1)/2;
                while (y-lo<=z.dx(.6) && z.dark(mid,lo-1,116)) lo--;
                while (hi-y<=z.dx(.6) && z.dark(mid,hi+1,116)) hi++;
                if (hi-lo+1<z.dx(.2) || hi-lo+1>z.dx(.55)
                        || z.band(lo-1,x,end-1,116)>0 || z.band(hi+1,x,end-1,116)>0) continue;
                int area=0;
                for (int row=lo;row<=hi;row++) {
                    if (z.dark(x-1,row,116) || z.dark(end,row,116)) { area=0; break; }
                    area+=z.band(row,x,end-1,116);
                }
                if (area>=.05f*z.gap()*z.gap()) return true;
            }
        }
        return false;
    }

    // A wide hollow head, dotted stem and detached loop span a complete
    // measure. The parallel rhythm can nominate the row, but every attack,
    // dot and turn must be present and separated in the manuscript.
    private static Plan openHold(ScorePageInterpretation score,List<PlayingTechniqueDetector.Staff> rows,
            List<Integer> ids,Map<Lane,List<Integer>> lanes,BitSet bound,BitSet aliases,
            byte[] raw,byte[] gray,int w,int h,Map<Integer,Plan> pickups) {
        var notes=score.notes();
        var first=notes.get(ids.get(0)); var last=notes.get(ids.get(1));
        int m=first.measureIndex();
        if (first.positionInMeasure()<.35f || first.beamCount()!=0 || first.unbeamedDurationBeats()!=1
                || last.beamCount()!=2 || first.clefBottomDiatonic()!=last.clefBottomDiatonic()
                || first.leadingRestBeats()>.5f || last.leadingRestBeats()!=0) return null;
        for (int id:ids) {
            var n=notes.get(id);
            if (bound.get(id) || score.clockContextSource().ownsNote(id) || !eligible(n) || n.augmentationDots()!=0
                    || n.octaveShift()!=0 || n.compactOpening() || n.stemDirection()!=0
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return null;
        }
        var region=score.measures().get(m);
        float left=region.left()*w,width=(region.right()-region.left())*w;
        for (var part:lanes.values()) {
            if (part.size()!=3) continue;
            var a=notes.get(part.get(0)); var b=notes.get(part.get(1)); var c=notes.get(part.get(2));
            int delta=first.staffStep()-b.staffStep();
            if (a.staffCount()!=first.staffCount() || a.beamCount()!=0 || a.unbeamedDurationBeats()!=2
                    || a.augmentationDots()!=0 || b.beamCount()!=0 || b.unbeamedDurationBeats()!=1
                    || b.augmentationDots()!=1 || c.beamCount()!=1 || c.augmentationDots()!=0
                    || c.staffStep()+delta!=last.staffStep() || part.stream().anyMatch(i -> !plain(notes.get(i)))) continue;
            for (var row:rows) {
                float g=row.gap();
                if (row.index()!=first.staffIndex() || row.count()!=first.staffCount() || g<10 || g>26
                        || Math.abs(first.pageY()*h-row.top()-(8-first.staffStep())*.5f*g)>.5f*g
                        || Math.abs(first.positionInMeasure()-b.positionInMeasure())*width>.8f*g
                        || Math.abs(last.positionInMeasure()-c.positionInMeasure())*width>.8f*g) continue;
                var source=new LoopedDownFlags.Ink(raw,w,h,g);
                var ink=new LoopedDownFlags.Ink(gray,w,h,g);
                var reader=new ScriptRailGroups.Reader(ink,row.top(),g,true);
                var original=new ScriptRailGroups.Reader(source,row.top(),g,true);
                var heads=reader.read(Math.round(left+.7f*g),Math.round(left+width-g));
                if (heads.size()!=3) continue;
                var rim=heads.get(0); var stem=heads.get(1); var end=heads.get(2);
                int lo=-1,hi=-1;
                for (int u=rim.shaft()-ink.dx(1.22);u<=rim.shaft()-ink.dx(.65);u++) {
                    int v=aperture(source,ink,u,rim.y());
                    if (v<0 || !wideOval(source,u,v) || !wideOval(ink,u,v)) continue;
                    if (lo<0) lo=u;
                    else if (hi+1!=u) { lo=-1; break; }
                    hi=u;
                }
                if (lo<0) continue;
                int x=(lo+hi)/2,y=aperture(source,ink,x,rim.y());
                int step=ink.localStep(x,y,row.top());
                if (step<0 || step!=a.staffStep()+delta || Math.abs(x-left-a.positionInMeasure()*width)>1.5f*g
                        || !openingHead(stem,first,source,ink,row.top(),0,left,width)
                        || !openingHead(end,last,source,ink,row.top(),0,left,width)
                        || Math.abs(stem.y()-first.pageY()*h)>.35f*g || Math.abs(end.y()-last.pageY()*h)>.35f*g
                        || reader.bridges(rim,stem)!=0 || reader.bridges(stem,end)!=0
                        || original.bridges(rim,stem)!=0 || original.bridges(stem,end)!=0
                        || LoopedDownFlags.centered(source,stem.x(),stem.y(),true)!=0
                        || LoopedDownFlags.centered(ink,stem.x(),stem.y(),false)!=0
                        || LoopedDownFlags.centered(source,end.x(),end.y(),true)!=1
                        || LoopedDownFlags.centered(ink,end.x(),end.y(),false)!=1
                        || !reader.sourceDot(stem,end,original)) continue;
                int alias=-1;
                for (int i=0;i<score.rests().size();i++) {
                    var rest=score.rests().get(i);
                    if (rest.measureIndex()!=m || rest.staffIndex()!=first.staffIndex()) continue;
                    int rx=Math.round(left+width*rest.positionInMeasure()),ry=Math.round(rest.pageY()*h);
                    if (alias>=0 || rest.staffCount()!=first.staffCount() || rest.durationBeats()!=.5
                            || i>=score.clockContextSource().restCount() || score.clockContextSource().ownsRest(i,m)
                            || rx<x+g || rx>=end.x() || Math.abs(ry-row.top()-2*g)>2*g
                            || !fadedRule(source,rx,ry,rest.pageHeight()*h)) return null;
                    alias=i;
                }
                if (alias<0 && first.leadingRestBeats()!=0) return null;
                // A new opening can realign an unresolved neighboring entrance.
                // Require that entrance to have its own verified clock first.
                float position=(x-left)/width;
                for (var voice:lanes.values()) {
                    if (voice==ids || voice==part || pickups.containsKey(voice.get(0))) continue;
                    var entrance=notes.get(voice.get(0));
                    if (entrance.staffCount()==first.staffCount()
                            && Math.abs(entrance.positionInMeasure()-position)<=ScoreNoteTiming.CROSS_STAFF_ONSET_POSITION)
                        return null;
                }
                if (alias>=0) aliases.set(alias);
                var half=new ScoreNoteEvent(m,(x-left)/width,step,row.index(),row.count(),y/(float)h,false)
                        .withClef(first.clefBottomDiatonic()).withBeamAndStem(0,-1,2);
                var dotted=first.withLeadingRest(0).withBeamDotsAndStem(0,1,-1,1);
                return new Plan(List.of(new Edit(-1,half),new Edit(ids.get(0),dotted),
                        new Edit(ids.get(1),last.withBeamAndStem(1,-1,0))),List.of(0,0));
            }
        }
        return null;
    }

    // The stem detector can land on either rim of an open head. Fit
    // the enclosed white run before reading the local staff step.
    private static int aperture(LoopedDownFlags.Ink source,LoopedDownFlags.Ink ink,int x,int rim) {
        int first=-1,center=-1,r=ink.dx(.35),span=ink.dx(1.2);
        for (int y=rim-span;y<=rim+span;y++) {
            if (ink.band(y,x-r,x+r,162)==0 && source.band(y,x-r,x+r,162)==0) {
                if (first<0) first=y;
                continue;
            }
            int length=y-first;
            if (first>rim-span && length>=.14f*ink.gap() && length<=.6f*ink.gap()) {
                int middle=(first+y-1)/2;
                if (Math.abs(middle-rim)<=.6f*ink.gap()) {
                    if (center>=0) return -1;
                    center=middle;
                }
            }
            first=-1;
        }
        return center;
    }

    // Paper correction can enlarge a short horizontal fleck. A distinct
    // source bulb or downward trail vetoes any attempt to retire a rest.
    private static boolean fadedRule(LoopedDownFlags.Ink source,int x,int y,float height) {
        float gap=source.gap();
        if (height<gap || height>1.8f*gap) return false;
        int left=x-source.dx(.5),right=x+source.dx(.5),reach=Math.round(.5f*height);
        int first=-1,last=-1,wide=0,trail=0;
        for (int row=y-reach;row<=y+reach;row++) {
            if (source.band(row,left,right,100)>0) return false;
            if (source.band(row,left,right,165)>0 && ++trail>.85f*gap) return false;
            int n=source.band(row,left,right,132);
            if (n==0) continue;
            if (first<0) first=row;
            if (n>=.35f*gap) wide++;
            last=row;
        }
        return wide>0 && last-first<.35f*gap;
    }

    private static boolean openingHead(ScriptRailGroups.Head head,ScoreNoteEvent partner,
            LoopedDownFlags.Ink source,LoopedDownFlags.Ink ink,float top,int delta,float left,float width) {
        int x=head.x(),y=head.y(),step=ink.localStep(x,y,top);
        return step>=0 && step==partner.staffStep()+delta && source.mass(x,y)>=50 && ink.mass(x,y)>=60
                && Math.abs(x-left-partner.positionInMeasure()*width)<.65f*ink.gap();
    }

    private static boolean wideOval(LoopedDownFlags.Ink ink,int x,int y) {
        float gap=ink.gap();
        int open=0,shaft=0;
        for (int i=-ink.dx(.22);i<=ink.dx(.22);i++)
            if (ink.band(y+i,x-ink.dx(.43),x+ink.dx(.43),165)==0
                    && ink.band(y+i,x-ink.dx(1.3),x-ink.dx(.6),165)>0
                    && ink.band(y+i,x+ink.dx(.6),x+ink.dx(1.3),165)>0) open++;
        for (int sign:new int[]{-1,1}) {
            int arc=0;
            for (int i=ink.dx(.23);i<=ink.dx(.68);i++)
                if (ink.band(y+sign*i,x-ink.dx(.55),x+ink.dx(.55),145)>.65f*gap) arc++;
            if (arc<.12f*gap) return false;
        }
        for (int i=ink.dx(.65);i<=ink.dx(2.1);i++)
            if (ink.band(y+i,x+ink.dx(.72),x+ink.dx(1.34),183)>0) shaft++;
        return open>=.15f*gap && shaft>=1.1f*gap;
    }

    // A long natural can be read twice, once at the head and again as a
    // quarter rest on its lower tail. Require both offset shafts and the
    // hollow joint on the two rasters, at the actual rest column.
    private static boolean naturalTail(ScoreRestEvent rest,ScoreNoteEvent owner,
            ScriptRailGroups.Head head,float x,float gap,byte[] raw,byte[] gray,int w,int h) {
        float dy=rest.pageY()*h-head.y(),dx=head.x()-x;
        if (rest.durationBeats()!=1 || dx<1.25f*gap || dx>1.95f*gap
                || dy<.6f*gap || dy>1.4f*gap || rest.pageHeight()*h<2*gap || rest.pageHeight()*h>3.6f*gap
                || owner.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && owner.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_NATURAL) return false;
        var source=new LoopedDownFlags.Ink(raw,w,h,gap);
        var prepared=new LoopedDownFlags.Ink(gray,w,h,gap);
        return ScriptNatural.staggered(source,prepared,head.x(),head.y(),dx+.18f*gap);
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
        var resolved=score.beamSource().resolve();
        for (var group:resolved.groups())
            if (group.source().id().startsWith("parallel-rail-")) {
                String id=group.source().id();
                lanes.computeIfAbsent(id.substring(0,id.lastIndexOf('-')),k -> new ArrayList<>()).add(group);
            }
        next: for (var lane:lanes.values()) {
            var notes=new ArrayList<ScoreNoteEvent>();
            int ticks=0;
            lane.sort(Comparator.comparingDouble(group -> {
                var column=group.columns().get(0);
                return column.owners().size()==1?score.notes().get(column.owners().get(0)).positionInMeasure():-1;
            }));
            for (var group:lane) {
                if (!group.source().hooks().isEmpty() || group.source().tupletMark()!=null) continue next;
                var links=group.source().bridges();
                if (links.stream().anyMatch(mask -> mask!=1 && mask!=3)) continue next;
                for (int j=0;j<group.columns().size();j++) {
                    var column=group.columns().get(j);
                    if (!column.usable() || column.owners().size()!=1) continue next;
                    var n=score.notes().get(column.owners().get(0));
                    if (notes.isEmpty() && group.source().id().endsWith("-1")) {
                        ScoreNoteEvent lead=null;
                        for (var detached:resolved.detachedColumns()) {
                            if (!detached.usable() || detached.owners().size()!=1) continue;
                            var candidate=score.notes().get(detached.owners().get(0));
                            if (candidate.measureIndex()!=n.measureIndex() || candidate.staffIndex()!=n.staffIndex()
                                    || candidate.positionInMeasure()>=n.positionInMeasure()) continue;
                            if (lead!=null || candidate.beamCount()!=1 || !plain(candidate)
                                    || placements.containsKey(candidate)) continue next;
                            lead=candidate;
                        }
                        if (lead==null) continue next;
                        notes.add(lead);
                        ticks+=2;
                    }
                    int mask=ScriptRailGroups.level(links,j);
                    if (mask!=1 && mask!=3 || n.beamCount()!=Integer.bitCount(mask) || placements.containsKey(n)) continue next;
                    if (!notes.isEmpty()) {
                        var previous=notes.get(notes.size()-1);
                        if (previous.staffIndex()!=n.staffIndex() || previous.measureIndex()!=n.measureIndex()
                                || previous.positionInMeasure()>=n.positionInMeasure()) continue next;
                    }
                    notes.add(n);
                    ticks+=mask==1?2:1;
                }
                if (ticks%4!=0) continue next;
            }
            if (ticks!=16) continue;
            double onset=0;
            for (var n:notes) {
                double duration=n.beamCount()==1?.5:.25;
                placements.put(n,new GrandStaffPulseClock.Placement(onset,duration,4));
                onset+=duration;
            }
        }
    }
}
