// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Read a complete compound bar of independently flagged, opposed vocal attacks. */
final class OpposedCompoundAttacks {
    private OpposedCompoundAttacks() {}
    private record Lane(int bar, int staff, int count) {}
    private record Column(int high, int low) {}
    private record Position(int x, int y) {}
    private static final double[] FLAG_SLOPES = {.55, .75, .95, 1.15};

    private static Map<Lane,List<Integer>> lanes(List<ScoreNoteEvent> notes) {
        var result=new LinkedHashMap<Lane,List<Integer>>();
        for(int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if(n.staffCount()>=3)
                result.computeIfAbsent(new Lane(n.measureIndex(),n.staffIndex(),n.staffCount()), k -> new ArrayList<>()).add(i);
        }
        return result;
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score,ScoreMeterChange inherited,
            byte[] gray,byte[] raw,int width,int height,List<PlayingTechniqueDetector.Staff> rows) {
        var notes=score.notes();var source=score.clockContextSource();
        if (raw==null || gray==null || raw==gray || gray.length!=(long)width*height || raw.length!=gray.length
                || notes.size()>2048 || rows.size()<3 || source.noteCount()!=notes.size()) return score;
        var blocked=new BitSet();var beams=score.beamSource().resolve();
        for(var group:beams.groups()) for(var col:group.columns()) col.owners().forEach(blocked::set);
        for(var col:beams.detachedColumns()) col.owners().forEach(blocked::set);
        var revisions=new ArrayList<>(notes);var revised=new HashSet<Integer>();
        for(var entry:lanes(notes).entrySet()) {
            var lane=entry.getKey();var ids=entry.getValue();
            if(ids.size()!=8 || !compound(score,inherited,lane) || ids.stream().anyMatch(i ->
                    blocked.get(i) || source.ownsNote(i) || !plain(notes.get(i)))) continue;
            var columns=columns(notes,ids);
            if(columns.isEmpty()) continue;
            var row=rows.stream().filter(r -> r.index()==lane.staff() && r.count()==lane.count()
                    && ids.stream().allMatch(i -> notes.get(i).pageY()*height>=r.top()-2*r.gap()
                        && notes.get(i).pageY()*height<=r.bottom()+2*r.gap())).findFirst().orElse(null);
            if(row==null || row.gap()<9 || row.gap()>24) continue;
            var bar=score.measures().get(lane.bar());
            var a=new LoopedDownFlags.Ink(gray,width,height,row.gap());
            var b=new LoopedDownFlags.Ink(raw,width,height,row.gap());
            var flagsByColumn = new ArrayList<Integer>(columns.size());
            int flaggedColumns = 0;
            for (var col : columns) {
                var upper = position(notes.get(col.high()), bar, width, height);
                var lower = position(notes.get(col.low()), bar, width, height);
                if (Math.abs(upper.x() - lower.x()) > .86f * row.gap()
                        || upper.y() >= lower.y() - 1.1f * row.gap()) break;
                int flags = flag(a, upper, -1);
                if (flags < 0 || flag(b, upper, -1) != flags
                        || flag(a, lower, 1) != flags || flag(b, lower, 1) != flags) break;
                flagsByColumn.add(flags);
                flaggedColumns += flags;
            }
            // Four independent attacks fill 6/8 only with two quarters and two eighths.
            if (flagsByColumn.size() != columns.size() || flaggedColumns != 2) continue;
            for (int i = 0; i < columns.size(); i++) {
                var col = columns.get(i);
                int flags = flagsByColumn.get(i);
                revisions.set(col.high(),notes.get(col.high()).withBeamAndStem(flags,1,1-flags));
                revisions.set(col.low(),notes.get(col.low()).withBeamAndStem(flags,-1,1-flags));
                revised.add(col.high());revised.add(col.low());
            }
        }
        return revised.isEmpty()?score:score.withNotes(revisions,IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(source.withoutNoteObservations(revised));
    }

    private static List<Column> columns(List<ScoreNoteEvent> notes,List<Integer> ids) {
        ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var columns=new ArrayList<Column>(4);float previous=-1;
        for(int i=0;i<8;i+=2) {
            int x=ids.get(i),y=ids.get(i+1);var a=notes.get(x);var b=notes.get(y);
            float position=a.positionInMeasure();
            if(b.positionInMeasure()-position>.028f || position-previous<.095f
                    || Math.abs(a.staffStep()-b.staffStep())<3) return List.of();
            columns.add(a.staffStep()>b.staffStep()?new Column(x,y):new Column(y,x));
            previous=position;
        }
        return notes.get(ids.get(0)).positionInMeasure()<=.23f && previous>=.75f?columns:List.of();
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.kind()==ScoreNoteEvent.Kind.PITCHED && n.clefBottomDiatonic()!=ScoreNoteEvent.CLEF_BASS
                && n.visualSize()==ScoreNoteEvent.VisualSize.FULL && n.tupletDivisor()==1 && n.augmentationDots()==0
                && !n.crossStaffBeam() && !n.tiedFromPrevious() && n.boundaryTies()==0 && n.articulations()==0
                && n.leadingRestBeats()==0 && n.followingRestBeats()==0 && !ScoreNoteTiming.grace(n)
                && n.unbeamedDurationBeats()<=1;
    }

    private static boolean compound(ScorePageInterpretation score,ScoreMeterChange inherited,Lane lane) {
        int bar=lane.bar();var meter=inherited;
        if(bar<0 || bar>=score.measures().size() || bar==0 && score.openingPickup()
                || score.measures().get(bar).cadenceQuarterBeats()!=0) return false;
        for(var change:score.meterChanges()) if(change.measureIndex()<=bar) meter=change;
        return meter!=null && meter.numerator()==6 && meter.denominator()==8 && score.rests().stream()
                .noneMatch(r -> r.measureIndex()==bar && r.staffIndex()==lane.staff() && r.staffCount()==lane.count());
    }

    private static Position position(ScoreNoteEvent n,MeasureRegion bar,int w,int h) {
        return new Position(Math.round(w*(bar.left()+(bar.right()-bar.left())*n.positionInMeasure())),Math.round(h*n.pageY()));
    }

    static boolean quarterStroke(LoopedDownFlags.Ink ink, int x, int y, int outward) {
        return attachedFlags(ink, x, y, outward) == 0;
    }

    static int attachedFlags(LoopedDownFlags.Ink ink, int x, int y, int outward) {
        return flag(ink, new Position(x, y), outward);
    }

    private static int flag(LoopedDownFlags.Ink ink,Position p,int dir) {
        int x=p.x(),y=p.y(),from=ink.dx(.48),to=ink.dx(2.06);
        if(x-ink.dx(.7)<0 || x+ink.dx(2.5)>=ink.w() || y-ink.dx(3.2)<0 || y+ink.dx(3.2)>=ink.h()) return -1;
        boolean shaft=false;
        for(int u=x-ink.dx(.42);u<=x+ink.dx(.92);u++) {
            int hits=0;
            for(int v=from;v<to;v++) if(ink.band(y+dir*v,u-1,u+1,160)>0) hits++;
            if(hits<.82*(to-from)) continue;
            shaft=true;
            for(int depth=ink.dx(1.58);depth<=ink.dx(2.87);depth++) {
                if(ink.band(y+dir*(depth-ink.dx(.16)),u-2,u+2,160)==0) continue;
                for(double slope:FLAG_SLOPES) {
                    int marks=0,left=ink.dx(.25),right=ink.dx(1.30);
                    for(int i=left;i<=right;i++) {
                        int v=y+dir*(depth-(int)Math.round(i*slope));
                        if(ink.dark(u+i,v-1,150)||ink.dark(u+i,v,150)||ink.dark(u+i,v+1,150)) marks++;
                    }
                    if(marks>=.83*(right-left+1)) return 1;
                }
            }
        }
        return shaft?0:-1;
    }

    static void place(ScorePageInterpretation score,Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> out) {
        var notes=score.notes();
        for(var entry:lanes(notes).entrySet()) {
            var ids=entry.getValue();
            if(ids.size()!=8 || !compound(score,null,entry.getKey()) || ids.stream().anyMatch(i -> !plain(notes.get(i)))) continue;
            var columns=columns(notes,ids);
            if(columns.isEmpty()) continue;
            var durations = new ArrayList<Float>(columns.size());
            float length = 0;
            for (var col : columns) {
                var upper = notes.get(col.high());
                var lower = notes.get(col.low());
                float duration = (float) ScoreNoteTiming.writtenDurationBeats(upper);
                if (upper.stemDirection() != 1 || lower.stemDirection() != -1
                        || (duration != 1 && duration != .5)
                        || ScoreNoteTiming.writtenDurationBeats(lower) != duration) break;
                durations.add(duration);
                length += duration;
            }
            if (durations.size() != columns.size() || length != 3) continue;
            double beat = 0;
            for (int i = 0; i < columns.size(); i++) {
                var col = columns.get(i);
                double duration = durations.get(i);
                var placement = new GrandStaffPulseClock.Placement(beat, duration, length, true);
                out.put(notes.get(col.high()), placement);
                out.put(notes.get(col.low()), placement);
                beat += duration;
            }
        }
    }
}
