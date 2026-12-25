// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Single-staff duets with repeated opposed quarter chords and subdivided eighths. */
final class OpposedDuplePhrases {
    private OpposedDuplePhrases() {}

    private record Column(float x, List<ScoreNoteEvent> notes) {
        boolean pair() {return notes.size()==2;}
        ScoreNoteEvent low() {return notes.get(0);}
        ScoreNoteEvent high() {return notes.get(notes.size()-1);}
        boolean divided() {return !pair() && high().beamCount()==2 && high().stemDirection()>=0;}
        boolean opposed() {return pair() && low().stemDirection()==-1 && high().stemDirection()==1;}
        boolean quarter() {return opposed() && low().beamCount()==0 && high().beamCount()==0;}
        boolean shortNotes() {return notes.stream().allMatch(n->n.beamCount()>0);}
    }

    private static List<List<Column>> rows(ScorePageInterpretation score) {
        var result=new ArrayList<List<Column>>();
        if (score.notes().size()<12 || score.notes().size()>256 || score.measures().size()>24
                || score.openingPickup() || !score.rests().isEmpty() || !score.multiRestGroups().isEmpty()
                || !score.beamSource().groups().isEmpty() || score.notes().stream().anyMatch(n ->
                n.staffCount()!=1 || n.augmentationDots()!=0 || n.tupletDivisor()!=1 || n.crossStaffBeam()
                        || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.tiedFromPrevious() || n.boundaryTies()!=0
                        || n.unbeamedDurationBeats()>1 || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0))
            return List.of();
        for (int m=0;m<score.measures().size();m++) {
            if (score.measures().get(m).cadenceQuarterBeats()!=0) return List.of();
            var row=new ArrayList<Column>();
            for (var n:score.notes()) {
                if (n.measureIndex()!=m || (n.articulations()&NoteOrnament.GRACE)!=0) continue;
                if (row.isEmpty() || n.positionInMeasure()-row.get(row.size()-1).x>.04)
                    row.add(new Column(n.positionInMeasure(),new ArrayList<>()));
                var col=row.get(row.size()-1);
                if (col.pair() || n.positionInMeasure()<col.x) return List.of();
                col.notes.add(n);
                col.notes.sort(Comparator.comparingInt(ScoreNoteEvent::staffStep));
            }
            result.add(row);
        }
        return result;
    }

    private static boolean supported(List<List<Column>> rows) {
        int repeated=0, busy=0;
        for (var row:rows) {
            if (row.size()==3 && row.get(0).quarter() && row.get(1).shortNotes() && row.get(2).shortNotes()
                    && row.get(2).opposed() && row.get(0).x<.3 && row.get(1).x>.43
                    && row.get(1).x<.72 && row.get(2).x>.74
                    && row.stream().noneMatch(c->c.high().beamCount()>1 || c.low().beamCount()>1)) repeated++;
            if (row.size()>=4 && row.size()<=7 && row.stream().allMatch(Column::shortNotes)
                    && row.stream().filter(Column::pair).count()>=2 && row.stream().anyMatch(Column::divided)) busy++;
        }
        return repeated>=2 && busy>=2;
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size()!=1 || g==null || g.length!=(long)w*h || w<3L*h
                || !score.meterChanges().isEmpty() || !score.clockContextSource().meters().isEmpty()
                || !supported(rows(score))) return score;
        for (int i=0;i<score.notes().size();i++) if (score.clockContextSource().ownsNote(i)) return score;
        var shifted=new ArrayList<>(score.notes());
        var keep=new ArrayList<Integer>();
        for (int i=0;i<shifted.size();i++) keep.add(i);
        for (int i=0;i+2<shifted.size();i++) {
            var n=shifted.get(i);
            var a=shifted.get(i+1);
            var b=shifted.get(i+2);
            if (n.measureIndex()!=b.measureIndex() || n.measureIndex()!=a.measureIndex()
                    || n.positionInMeasure()>.10 || n.beamCount()==0 || a.stemDirection()*b.stemDirection()!=-1
                    || Math.abs(a.positionInMeasure()-b.positionInMeasure())>.03
                    || n.articulations()!=0 || n.tiedFromPrevious() || n.boundaryTies()!=0
                    || Math.abs(n.staffStep()-a.staffStep())>4 || a.positionInMeasure()-n.positionInMeasure()<.08
                    || a.positionInMeasure()-n.positionInMeasure()>.23) continue;
            var bar=score.measures().get(n.measureIndex());
            float gap=staffs.get(0).gap();
            int x=Math.round((bar.left()+(bar.right()-bar.left())*n.positionInMeasure())*w);
            int y=Math.round(h*n.pageY());
            if (small(g,w,h,x,y,gap)) shifted.set(i,n.withArticulations(NoteOrnament.GRACE));
        }
        float gap=staffs.get(0).gap();
        for (int i=shifted.size()-1;i>=0;i--) {
            var n=shifted.get(i);
            if (n.stemDirection()==0 || n.beamCount()>1 || n.articulations()!=0 || n.tiedFromPrevious()
                    || n.boundaryTies()!=0 || score.clockContextSource().ownsNote(i)) continue;
            var bar=score.measures().get(n.measureIndex());
            int x=Math.round((bar.left()+(bar.right()-bar.left())*n.positionInMeasure())*w);
            int y=Math.round(h*n.pageY());
            boolean single=true;
            for (int j=Math.max(0,i-1);j<=Math.min(shifted.size()-1,i+1);j++)
                if (i!=j && shifted.get(j).measureIndex()==n.measureIndex()
                        && Math.abs(n.positionInMeasure()-shifted.get(j).positionInMeasure())<.05) single=false;
            if (!single || !unison(g,w,h,x,y,gap)) continue;
            shifted.set(i,n.withBeamAndStem(0,-1,1));
            shifted.add(i+1,n.withBeamAndStem(1,1,0));
            keep.set(i,n.stemDirection()==-1?i:-1);
            keep.add(i+1,n.stemDirection()==1?i:-1);

        }
        // Ambiguous subdivisions do not establish the meter on their own.
        if (shifted.size()-score.notes().size()<2) return score;
        score=score.withNotes(shifted,keep)
                .withClockContextSource(score.clockContextSource().afterNoteInsertions(keep));
        return score.withMeterChanges(List.of(new ScoreMeterChange(0,2,4)));
    }

    // One ink head can carry a downstem quarter and a detached upstem flag.
    private static boolean unison(byte[] g,int w,int h,int x,int y,float gap) {
        if (!(gap>=10 && gap<=40) || x<gap || x+2*gap>=w || y<3*gap || y+3*gap>=h) return false;
        int up=0,down=0;
        int from=Math.round(.36f*gap),to=Math.round(2.05f*gap);
        for (int d=Math.round(.32f*gap);d<=.64*gap;d++) {
            int top=0,bottom=0;
            for (int v=from;v<to;v++) {
                int a=(y-v)*w+x+d, b=(y+v)*w+x-d;
                if ((g[a]&255)<165 || (g[a+1]&255)<165 || (g[a-1]&255)<165) top++;
                if ((g[b]&255)<165 || (g[b+1]&255)<165 || (g[b-1]&255)<165) bottom++;
            }
            up=Math.max(up,top);
            down=Math.max(down,bottom);
        }
        if (up<.67*(to-from) || down<.85*(to-from)) return false;
        int streak=0;
        for (int v=Math.round(1.8f*gap);v<=2.75*gap;v++) {
            int hits=0,total=0;
            for (int u=Math.round(.55f*gap);u<1.45*gap;u++) {
                int yy=y-v+Math.round(.82f*(u-.5f*gap));
                for (int j=-2;j<=2;j++) {
                    total++;
                    if ((g[(yy+j)*w+x+u]&255)<135) hits++;
                }
            }
            if (hits>.7*total) streak++; else streak=0;
            if (streak>=.14*gap) return true;
        }
        return false;
    }

    private static boolean small(byte[] g,int w,int h,int x,int y,float gap) {
        if (!(gap>=10 && gap<=40) || x<gap || x+gap>=w || y<gap || y+gap>=h) return false;
        int r=Math.round(gap*.4f), ink=0;
        for (int v=y-r;v<=y+r;v++) for (int u=x-r;u<=x+r;u++) if ((g[v*w+u]&255)<115) ink++;
        return ink<.53*gap*gap && ink>.17*gap*gap;
    }

    static void place(ScorePageInterpretation score, Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> out) {
        if (score.meterChanges().size()!=1 || score.meterChanges().get(0).measureIndex()!=0
                || score.meterChanges().get(0).numerator()!=2
                || score.meterChanges().get(0).denominator()!=4) return;
        var rows=rows(score);
        if (!supported(rows) || rows.stream().flatMap(List::stream)
                .filter(OpposedDuplePhrases::unison).count()<2) return;
        for (var row:rows) {
            if (row.isEmpty()) continue;
            if (row.stream().flatMap(c->c.notes.stream()).anyMatch(out::containsKey)) continue;
            if (row.size()>=3 && row.size()<=4 && row.stream().anyMatch(OpposedDuplePhrases::unison)
                    && row.stream().allMatch(c->unison(c) || c.shortNotes())) {
                placeUnisons(row,out);
            } else if (row.get(0).opposed() && row.get(0).low().beamCount()==0 && (row.size()==3 || row.size()==5)) {
                double step=1d/(row.size()-1);
                if (!row.subList(1,row.size()).stream().allMatch(Column::shortNotes)
                        || row.get(1).x<.4 || row.get(row.size()-1).x<.7) continue;
                if (row.size()==5 && (row.subList(1,row.size()).stream().anyMatch(Column::pair)
                        || row.stream().filter(c->c.high().beamCount()==2).count()<3)) continue;
                put(out,row.get(0),0,1);
                for (int j=1;j<row.size();j++) put(out,row.get(j),1+(j-1)*step,step);
            } else if (row.size()>=4 && row.size()<=7 && row.stream().allMatch(c->c.shortNotes()||unison(c))) {
                var plan=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
                int beats=0;
                for (int i=0;i<row.size();i++) {
                    var c=row.get(i);
                    double time=.5*beats++;
                    if (i+1<row.size() && row.get(i+1).divided()
                            && (c.pair() || c.low().stemDirection()==-1)
                            && row.get(i+1).x-c.x<.17) {
                        plan.put(c.low(),new GrandStaffPulseClock.Placement(time,.5,2));
                        if (c.pair()) plan.put(c.high(),new GrandStaffPulseClock.Placement(time,.25,2));
                        put(plan,row.get(++i),time+.25,.25);
                    } else {
                        put(plan,c,time,.5);
                        if (unison(c)) {
                            if (time!=0 && time!=1 || i+1>=row.size() || row.get(i+1).pair()) {
                                plan.clear();
                                break;
                            }
                            plan.put(c.low(),new GrandStaffPulseClock.Placement(time,1,2));
                        }
                    }
                }
                if (beats==4 && !plan.isEmpty()) out.putAll(plan);
            }
        }
    }

    // A missing column must not stretch its neighbors into the gap. Fit
    // both edge attacks and leave unsupported interior slots unoccupied.
    private static void placeUnisons(List<Column> row,Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> out) {
        float start=row.get(0).x, end=row.get(row.size()-1).x;
        if (start>.29 || end<.72) return;
        int previous=-1;
        var plan=new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        for (int i=0;i<row.size();i++) {
            var c=row.get(i);
            float t=3*(c.x-start)/(end-start);
            int slot=Math.round(t);
            if (slot<=previous || Math.abs(slot-t)>.22) return;
            previous=slot;
            put(plan,c,.5*slot,.5);
            if (unison(c)) {
                if (slot%2!=0 || i+1>=row.size() || row.get(i+1).pair()) return;
                plan.put(c.low(),new GrandStaffPulseClock.Placement(.5*slot,1,2));
            }
        }
        out.putAll(plan);
    }

    private static boolean unison(Column c) {
        return c.opposed() && c.low().staffStep()==c.high().staffStep()
                && c.low().beamCount()==0 && c.high().beamCount()==1;
    }

    private static void put(Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> map, Column col, double t,double d) {
        for (var n:col.notes) map.put(n,new GrandStaffPulseClock.Placement(t,d,2));
    }
}
