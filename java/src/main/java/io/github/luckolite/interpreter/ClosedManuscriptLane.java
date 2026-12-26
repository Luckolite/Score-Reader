// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Read a closed lane with an open half, a dotted quarter and a returning eighth flag. */
final class ClosedManuscriptLane {
    private ClosedManuscriptLane() {}

    private record Lane(int measure, int staff, int count) {}

    private static Map<Lane,List<Integer>> lanes(List<ScoreNoteEvent> notes) {
        var result = new HashMap<Lane,List<Integer>>();
        for (int i=0; i<notes.size(); i++) {
            var n=notes.get(i);
            if (n.staffCount() >= 3)
                result.computeIfAbsent(new Lane(n.measureIndex(),n.staffIndex(),n.staffCount()), key -> new ArrayList<>()).add(i);
        }
        return result;
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int width, int height, List<PlayingTechniqueDetector.Staff> rows) {
        var notes=score.notes();
        var context=score.clockContextSource();
        if (rows.size()<3 || gray==null || raw==null || gray==raw || gray.length!=(long)width*height
                || gray.length!=raw.length || notes.size()>2048 || context.noteCount()!=notes.size()) return score;
        var eligible=new BitSet();
        for (var value:context.printedValues())
            if ("OPAQUE_DEFAULT_QUARTER".equals(value.originalExit())) eligible.set(value.noteIndex());
        for (var group:score.beamSource().resolve().groups())
            for (var col:group.columns()) col.owners().forEach(eligible::clear);
        for (var col:score.beamSource().resolve().detachedColumns()) col.owners().forEach(eligible::clear);
        if (eligible.cardinality()<3) return score;
        var changed=new HashSet<Integer>();
        var out=new ArrayList<>(notes);
        var removedRests = new BitSet();
        for (var entry:lanes(notes).entrySet()) {
            var lane=entry.getKey();
            var ids=entry.getValue();
            if (ids.size()!=3 || ids.stream().anyMatch(i -> !eligible.get(i) || context.ownsNote(i)
                    || notes.get(i).stemDirection()!=0 || notes.get(i).beamCount()!=0
                    || notes.get(i).unbeamedDurationBeats()!=1) || !closedMeter(score,lane)) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var a=notes.get(ids.get(0)); var b=notes.get(ids.get(1)); var c=notes.get(ids.get(2));
            if (!geometry(a,b,c) || a.boundaryTies()!=0 || b.boundaryTies()!=0
                    || (c.boundaryTies() & ~4)!=0) continue;
            int restIndex = soleUnownedFlagRest(score, lane);
            if (restIndex == -2 || !plain(a) || !plain(b)
                    || c.followingRestBeats() != (restIndex < 0 ? 0 : .5f)
                    || !plain(c.withFollowingRest(0))) continue;
            var bar=score.measures().get(lane.measure());
            int ax=x(bar,a,width), ay=Math.round(a.pageY()*height);
            int bx=x(bar,b,width), by=Math.round(b.pageY()*height);
            int cx=x(bar,c,width), cy=Math.round(c.pageY()*height);
            for (var row:rows) {
                float gap=row.gap();
                if (row.index()!=lane.staff() || row.count()!=lane.count() || gap<8 || gap>26
                        || ay<row.top()-gap || ay>row.bottom()+gap || by<row.top()-gap || by>row.bottom()+gap
                        || cy<row.top()-gap || cy>row.bottom()+gap) continue;
                var corrected=new LoopedDownFlags.Ink(gray,width,height,gap);
                var source=new LoopedDownFlags.Ink(raw,width,height,gap);
                if (restIndex < 0) {
                    if (!proof(corrected,ax,ay,bx,by,cx,cy) || !proof(source,ax,ay,bx,by,cx,cy)) break;
                } else {
                    var rest = score.rests().get(restIndex);
                    int rx = Math.round(width * (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())));
                    int ry = Math.round(rest.pageY() * height);
                    if (!precedingValues(corrected,ax,ay,bx,by,cx) || !precedingValues(source,ax,ay,bx,by,cx)
                            || !flagOwnsRest(corrected,cx,cy,rx,ry) || !flagOwnsRest(source,cx,cy,rx,ry)
                            || !commonFlagPhase(corrected,source,cx,cy)) break;
                    removedRests.set(restIndex);
                }
                out.set(ids.get(0),a.withBeamAndStem(0,-1,2));
                out.set(ids.get(1),b.withBeamDotsAndStem(0,1,-1,1));
                out.set(ids.get(2),c.withBeamAndStem(1,-1,0).withBoundaryTies(0).withFollowingRest(0));
                changed.addAll(ids);
                break;
            }
        }
        if (changed.isEmpty()) return score;
        var updated = score.withNotes(out,IntStream.range(0,out.size()).boxed().toList());
        var revisedContext = context.withoutNoteObservations(changed);
        if (!removedRests.isEmpty()) {
            var rests = IntStream.range(0,score.rests().size()).filter(i -> !removedRests.get(i))
                    .mapToObj(score.rests()::get).toList();
            updated = updated.withRests(rests);
            revisedContext = revisedContext.withoutRestAliases(removedRests).withRestCount(rests.size());
        }
        return updated.withClockContextSource(revisedContext);
    }

    static void place(ScorePageInterpretation score, Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> placements) {
        var notes=score.notes();
        for (var entry:lanes(notes).entrySet()) {
            var ids=entry.getValue();
            if (ids.size()!=3 || !closedContext(score,entry.getKey())) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var a=notes.get(ids.get(0)); var b=notes.get(ids.get(1)); var c=notes.get(ids.get(2));
            if (!geometry(a,b,c) || !plain(a) || !plain(b) || !plain(c)
                    || a.stemDirection()!=-1 || b.stemDirection()!=-1 || c.stemDirection()!=-1
                    || ScoreNoteTiming.writtenDurationBeats(a)!=2 || ScoreNoteTiming.writtenDurationBeats(b)!=1.5
                    || ScoreNoteTiming.writtenDurationBeats(c)!=.5
                    || placements.containsKey(a) || placements.containsKey(b) || placements.containsKey(c)) continue;
            placements.put(a,new GrandStaffPulseClock.Placement(0,2,4));
            placements.put(b,new GrandStaffPulseClock.Placement(2,1.5,4));
            placements.put(c,new GrandStaffPulseClock.Placement(3.5,.5,4));
        }
    }

    private static boolean closedContext(ScorePageInterpretation score, Lane lane) {
        return closedMeter(score,lane) && score.rests().stream().noneMatch(r -> sameLane(r,lane));
    }

    private static boolean closedMeter(ScorePageInterpretation score,Lane lane) {
        int m=lane.measure();
        if (m<=0 || m>=score.measures().size() || score.measures().get(m).cadenceQuarterBeats()!=0) return false;
        ScoreMeterChange meter=null;
        for (var mark:score.meterChanges()) if (mark.measureIndex()<=m) meter=mark;
        return meter==null || meter.quarterBeats()==4;
    }

    private static boolean sameLane(ScoreRestEvent rest,Lane lane) {
        return rest.measureIndex()==lane.measure() && rest.staffIndex()==lane.staff() && rest.staffCount()==lane.count();
    }

    private static int soleUnownedFlagRest(ScorePageInterpretation score,Lane lane) {
        int candidate = -1;
        var clock = score.clockContextSource();
        for (int i = 0; i < score.rests().size(); i++) {
            var rest = score.rests().get(i);
            if (!sameLane(rest,lane)) continue;
            if (candidate >= 0 || rest.kind()!=ScoreRestEvent.Kind.LITERAL || rest.durationBeats()!=.5
                    || i>=clock.restCount() || clock.ownsRest(i,lane.measure())) return -2;
            candidate = i;
        }
        return candidate;
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.kind()==ScoreNoteEvent.Kind.PITCHED && n.tupletDivisor()==1 && n.articulations()==0
                && n.leadingRestBeats()==0 && n.followingRestBeats()==0 && !n.tiedFromPrevious()
                && n.harmonicSemitones()==0 && n.openStringTouch()==null
                && n.visualSize()==ScoreNoteEvent.VisualSize.FULL && !n.crossStaffBeam();
    }

    private static boolean geometry(ScoreNoteEvent a, ScoreNoteEvent b, ScoreNoteEvent c) {
        float x=a.positionInMeasure(), y=b.positionInMeasure(), z=c.positionInMeasure();
        return x>=.03f && x<=.25f && y>=.42f && y<=.69f && z>=.76f && z<=.92f
                && z-y>=.21f && y-x>=.24f;
    }

    private static int x(MeasureRegion bar,ScoreNoteEvent note,int w) {
        return Math.round(w*(bar.left()+(bar.right()-bar.left())*note.positionInMeasure()));
    }

    static boolean proof(LoopedDownFlags.Ink ink,int ax,int ay,int bx,int by,int cx,int cy) {
        return precedingValues(ink,ax,ay,bx,by,cx) && returningFlag(ink,cx,cy);
    }

    private static boolean precedingValues(LoopedDownFlags.Ink ink,int ax,int ay,int bx,int by,int cx) {
        return open(ink,ax,ay) && shaft(ink,bx,by) && distantDot(ink,bx,by,cx);
    }

    private static boolean commonFlagPhase(LoopedDownFlags.Ink corrected,LoopedDownFlags.Ink source,int x,int y) {
        for (int dx = -1; dx <= 1; dx++)
            if (returningFlag(corrected,x+dx,y) && returningFlag(source,x+dx,y)) return true;
        return false;
    }

    // The apparent rest lies on the returning arm of the flag, which must join its stem.
    static boolean flagOwnsRest(LoopedDownFlags.Ink ink,int x,int y,int rx,int ry) {
        double phase = (ry-y)/ink.gap();
        if (phase < .8 || phase > 1.65 || Math.abs(rx - x - ink.dx(2.70-.52*phase)) > ink.dx(.38)) return false;
        for (int third = 0; third < 3; third++) {
            int hits = 0;
            for (int v = ink.dx(.50 + .71*third); v < ink.dx(.50 + .71*(third+1)); v++) {
                int center = x + ink.dx(2.70-.52*v/ink.gap());
                int dark = ink.band(y+v,center-ink.dx(.16),center+ink.dx(.16),181);
                if (dark > 0 && dark <= ink.dx(.4)) hits++;
            }
            if (hits < ink.dx(.40)) return false;
        }
        int joins = 0;
        for (int v = ink.dx(2.60); v <= ink.dx(3.03); v++) {
            int first = x+ink.dx(.68), last = x+ink.dx(1.20);
            if (ink.band(y+v,first,last,181) == last-first+1) joins++;
        }
        return joins >= 2;
    }

    private static boolean open(LoopedDownFlags.Ink ink,int x,int y) {
        int left=x-ink.dx(.7), top=y-ink.dx(.83), width=ink.dx(3.1), height=ink.dx(1.66);
        if (left<0 || top<0 || left+width>ink.w() || top+height>ink.h()) return false;
        var inverse=new byte[width*height];
        for(int v=0;v<height;v++) for(int u=0;u<width;u++)
            inverse[v*width+u]=(byte)~ink.gray()[(top+v)*ink.w()+left+u];
        return !new PrintedInkComponents().scan(inverse,width,0,0,width,height,95,(l,t,r,b,mass) -> {
            if (l==0 || r==width || t==0 || b==height || r-l<1.16f*ink.gap() || r-l>2.05f*ink.gap()
                    || b-t<.28f*ink.gap() || b-t>.78f*ink.gap() || mass<.37f*ink.gap()*ink.gap()) return true;
            return !shaft(ink,left+r,y);
        });
    }

    private static boolean shaft(LoopedDownFlags.Ink ink,int x,int y) {
        int hits=0;
        for(int v=ink.dx(.65);v<=ink.dx(2.12);v++) {
            int mass=ink.band(y+v,x-ink.dx(.22),x+ink.dx(.81),145);
            if (mass>0 && mass<ink.dx(.6)) hits++;
        }
        return hits>=ink.dx(.95);
    }

    private static boolean distantDot(LoopedDownFlags.Ink ink,int x,int y,int next) {
        int distance=next-x;
        int left=x+Math.round(.39f*distance),right=x+Math.round(.68f*distance);
        int top=y-ink.dx(.22),bottom=y+ink.dx(.96);
        if (right>ink.w() || top<0 || bottom>ink.h()) return false;
        return !new PrintedInkComponents().scan(ink.gray(),ink.w(),left,top,right,bottom,116,(l,t,r,b,count) ->
                l==left || r==right || t==top || b==bottom || r-l<ink.dx(.27) || r-l>ink.dx(.56)
                || b-t<ink.dx(.22) || b-t>ink.dx(.51) || count<.07f*ink.gap()*ink.gap()
                || t<y+ink.dx(.17));
    }

    private static boolean returningFlag(LoopedDownFlags.Ink ink,int x,int y) {
        int between=0, returns=0, bend=0;
        for(int v=ink.dx(.65);v<=ink.dx(2.45);v++) {
            int t=y+v;
            if (ink.band(t,x+ink.dx(.32),x+ink.dx(.92),151)>0
                    && ink.band(t,x+ink.dx(1.15),x+ink.dx(1.68),151)<=ink.dx(.24)) between++;
            int outer=ink.band(t,x+ink.dx(1.65),x+ink.dx(2.55),180);
            if (outer>0 && outer<=ink.dx(.54)) returns++;
        }
        for(int v=ink.dx(2.33);v<=ink.dx(3.18);v++) {
            int t=y+v;
            if (ink.band(t,x+ink.dx(.55),x+ink.dx(1.68),145)>ink.dx(.48)
                    && ink.band(t,x-ink.dx(.62),x+ink.dx(.15),140)<=ink.dx(.27)) bend++;
        }
        return between>=ink.dx(.60) && returns>=ink.dx(.62) && bend>=ink.dx(.16);
    }
}
