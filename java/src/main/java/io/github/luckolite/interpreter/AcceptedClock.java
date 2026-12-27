// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
// Scoped, page-local V11 clock recovered only for verified guides.
package io.github.luckolite.interpreter;

import java.io.*;
import java.util.*;

public final class AcceptedClock implements AutoCloseable {
    private static final ThreadLocal<AcceptedClock> CURRENT = new ThreadLocal<>();
    private final AcceptedClock previous = CURRENT.get();
    private final IdentityHashMap<ScoreNoteEvent, Entry> entries = new IdentityHashMap<>();

    private final List<ScoreNoteEvent> snapshot;

    record Entry(double span, double onset, double duration, ScoreNoteTiming.WrittenPlacement written) {}

    private AcceptedClock(List<ScoreNoteEvent> notes) {

        snapshot = List.copyOf(notes);
    }

    static Entry find(ScoreNoteEvent note, List<ScoreNoteEvent> notes, float beats) {
        var scope = CURRENT.get();
        if (scope == null || notes == null || notes.size()!=scope.snapshot.size()) return null;
        var e = scope.entries.get(note);
        if (e == null || !(Float.isNaN(beats) || closeTo(e.span(), beats))) return null;
        if (scope.snapshot != notes) {
            for (int i=0; i<notes.size(); i++) if (notes.get(i)!=scope.snapshot.get(i)) return null;
        }
        return e;
    }

    private static boolean closeTo(double a, double b) { return Math.abs(a-b)<1e-6; }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid or stale V11 timing evidence");
    }

    /** Only for a V11 guide explicitly accepted by a writer that verified all reconstructed rows.
     * The marker must be cleared on edits. A rejected marked guide must be regenerated. */
    public static AcceptedClock open(ScorePageInterpretation page, boolean acceptedV11) throws IOException {
        AcceptedClock scope = reconstruct(page, acceptedV11);
        CURRENT.set(scope);
        return scope;
    }

    static AcceptedClock reconstruct(ScorePageInterpretation page, boolean acceptedV11) throws IOException {
        require(acceptedV11 && page != null && page.notes() != null
                && page.notes().size() <= 100000 && !page.notes().isEmpty()
                && page.measures().size() >= 2 && page.measures().size() <= 10000
                && page.meterChanges().size() == 1 && page.multiRestGroups().isEmpty());
        var meter = page.meterChanges().get(0);
        require(meter.measureIndex()==0 && meter.numerator() >= 1 && meter.numerator()<=32
                && (meter.denominator()==2 || meter.denominator()==4 || meter.denominator()==8));
        double span=4.0*meter.numerator()/meter.denominator();
        var result=new AcceptedClock(page.notes());
        Map<Integer,List<Integer>> bars=new HashMap<>();
        int count=page.measures().size();
        for(int i=0;i<result.snapshot.size();i++) {
            var n=result.snapshot.get(i);
            require(n.measureIndex()>=0 && n.measureIndex()<count && n.staffCount()==2
                    && (n.staffIndex()==0 || n.staffIndex()==1)
                    && n.clefBottomDiatonic()==(n.staffIndex()==0 ? 30 : 18)
                    && n.kind()==ScoreNoteEvent.Kind.PITCHED && n.visualSize()==ScoreNoteEvent.VisualSize.FULL
                    && n.positionInMeasure()>=0 && n.positionInMeasure()<=1 && n.pageY()>=0 && n.pageY()<=1
                    && n.tupletDivisor()==1 && n.tupletNormalNotes()==1 && !n.tiedFromPrevious()
                    && n.boundaryTies()==0 && n.leadingRestBeats()==0 && n.followingRestBeats()==0
                    && (n.articulations() & ~(32768|31))==0);
            bars.computeIfAbsent(n.measureIndex(),ignored->new ArrayList<>()).add(i);
        }
        require(bars.size()==count && page.rests().size()<=1);
        var rest=page.rests().isEmpty()?null:page.rests().get(0);
        if(rest!=null) require(rest.measureIndex()==0 && rest.staffCount()==2 && rest.staffIndex()==1
                && rest.kind()==ScoreRestEvent.Kind.LITERAL);
        int runs=0;
        for(int bar=0;bar<count;bar++) {
            require(page.measures().get(bar).cadenceQuarterBeats()==0);
            var ids=bars.get(bar);
            if(bar==0 && rest!=null) {
                require(ids.size()==1);
                var n=result.snapshot.get(ids.get(0));
                double pickup=written(n);
                require(!marked(n) && n.staffIndex()==0 && pickup<span && closeTo(pickup,rest.durationBeats()));
                result.ordinary(n,pickup,0,pickup);
            } else {
                result.run(ids,span);
                runs++;
            }
        }
        require(runs>=2 && result.entries.size()==result.snapshot.size());
        result.validate();
        return result;
    }

    private static boolean marked(ScoreNoteEvent n) {
        return (n.articulations() & 32768)!=0;
    }

    private static double written(ScoreNoteEvent n) throws IOException {
        int beams=n.beamCount(), dots=n.augmentationDots();
        double base=n.unbeamedDurationBeats();
        require(beams>=0 && beams<=4 && dots>=0 && dots<=2);
        if(beams>0) {
            require(base==0);
            base=1.0/(1<<beams);
        } else require(base==1 || base==2 || base==4);
        return base*(dots==0?1:dots==1?1.5:1.75);
    }

    private void ordinary(ScoreNoteEvent n,double span,double t,double d) throws IOException {
        require(t>=0 && d>0 && t+d<=span);
        var w=new ScoreNoteTiming.WrittenPlacement(t,d,-1,-1,false,0);
        require(entries.put(n,new Entry(span,t,d,w))==null);
    }

    private double x(int i) { return snapshot.get(i).positionInMeasure(); }

    private List<List<Integer>> columns(List<Integer> ids) throws IOException {
        List<List<Integer>> out=new ArrayList<>();
        for(int i:ids) {
            var n=snapshot.get(i);
            int k=out.size()-1;
            // Keep only tight same-stem dyads. Reject the uncertain gap, never merge by rounding.
            if(k>=0 && x(i)-x(out.get(k).get(0))<=.008) {
                var col=out.get(k);
                var first=snapshot.get(col.get(0));
                require(col.size()==1 && n.staffStep()!=first.staffStep()
                        && n.stemDirection()==first.stemDirection()
                        && n.stemDirection()!=0 && written(first)==written(n));
                col.add(i);
            } else {
                if(k>=0) {
                    var previous=out.get(k);
                    require(x(i)-x(previous.get(previous.size()-1))>=.025);
                }
                var col=new ArrayList<Integer>();col.add(i);out.add(col);
            }
        }
        require(!out.isEmpty());
        return out;
    }

    private void run(List<Integer> ids,double span) throws IOException {
        ids.sort(Comparator.comparingDouble(this::x));
        List<Integer> graces=new ArrayList<>(),upper=new ArrayList<>(),lower=new ArrayList<>();
        for(int i:ids) {
            var n=snapshot.get(i);
            (marked(n)?graces:n.staffIndex()==0?upper:lower).add(i);
        }
        int size=graces.size();
        require(size>=6 && size<=64);
        int bottom=0;
        for(int k=0;k<size;k++) {
            int i=graces.get(k);
            var n=snapshot.get(i);
            require(n.beamCount()==1 && written(n)==.5 && n.stemDirection()==(n.staffIndex()==1?1:-1));
            if(n.staffIndex()==1) { require(bottom==k);bottom++; }
            if(k>0) {
                int prev=graces.get(k-1);
                require(x(i)>x(prev) && n.pageY()<snapshot.get(prev).pageY());
            }
        }
        require(bottom>=2 && size-bottom>=2);
        var top=columns(upper);var bass=columns(lower);
        int owner=top.get(0).get(0),last=graces.get(size-1);
        require(top.get(0).size()==1 && x(owner)>x(last)
                && snapshot.get(owner).pageY()<snapshot.get(last).pageY());
        double principal=written(snapshot.get(owner));
        for(var lane:List.of(top,bass)) {
            double remaining=span;
            for(var c:lane) remaining-=written(snapshot.get(c.get(0)));
            if(lane==top) require(remaining==0);
            else {
                require(remaining>=0 && remaining<=span/2);
                int first=lane.get(0).get(0);
                require(remaining==0 ? x(first)<x(graces.get(0)) : x(first)>x(owner));
            }
            for(var column:lane) {
                double d=written(snapshot.get(column.get(0)));
                for(int i:column) if(i!=owner) ordinary(snapshot.get(i),span,remaining,d);
                remaining+=d;
            }
            require(remaining==span);
        }
        double budget=principal*.2;
        require(budget/size>=1.0/32);
        var placement=new ScoreNoteTiming.WrittenPlacement(0,principal,-1,-1,false,0);
        require(entries.put(snapshot.get(owner),new Entry(span,budget,principal-budget,placement))==null);
        for(int k=0;k<size;k++) {
            var n=snapshot.get(graces.get(k));
            var w=new ScoreNoteTiming.WrittenPlacement(0,.5,owner,k,false,20.0/size);
            require(entries.put(n,new Entry(span,k*budget/size,budget/size,w))==null);
        }
    }

    /** Producer gate before persisting the V11 flag. All clocks are per retained note index.
     * The spans and sounding onsets are measure-local, as are the written placements. */
    public static boolean verifies(ScorePageInterpretation page, double[] spans,
            double[] onsets, double[] durations, List<ScoreNoteTiming.WrittenPlacement> written) {
        try {
            var result=reconstruct(page,true);
            int size=result.snapshot.size();
            if(spans==null || onsets==null || durations==null || written==null ||
                    spans.length!=size || onsets.length!=size || durations.length!=size || written.size()!=size)
                return false;
            for(int i=0;i<size;i++) {
                var e=result.entries.get(result.snapshot.get(i));
                var a=e.written();
                var b=written.get(i);
                if(b==null || !closeTo(spans[i],e.span()) || !closeTo(onsets[i],e.onset()) ||
                        !closeTo(durations[i],e.duration()) || !closeTo(a.onsetBeats(),b.onsetBeats()) ||
                        !closeTo(a.durationBeats(),b.durationBeats()) || a.principalIndex()!=b.principalIndex() ||
                        a.ordinal()!=b.ordinal() || a.afterGrace()!=b.afterGrace() ||
                        !closeTo(a.stealPercent(),b.stealPercent())) return false;
            }
            return true;
        } catch (IOException invalid) {
            return false;
        }
    }
    private void validate() throws IOException {
        var groups = new HashMap<Integer,List<Entry>>();
        var spans = new HashMap<Integer,Double>();
        for (var n : snapshot) {
            var e = entries.get(n);
            var w = e.written();
            var span = spans.putIfAbsent(n.measureIndex(),e.span());
            require(span==null || closeTo(span,e.span()));
            if (!w.grace()) {
                require(w.principalIndex()==-1 && w.ordinal()==-1 && w.stealPercent()==0);
                continue;
            }
            require(w.principalIndex()<snapshot.size());
            var owner=snapshot.get(w.principalIndex());
            require(!entries.get(owner).written().grace() && owner.measureIndex()==n.measureIndex());
            groups.computeIfAbsent(w.principalIndex(), k->new ArrayList<>()).add(e);
        }
        require(!groups.isEmpty());
        for (int i=0; i<snapshot.size(); i++) {
            var e=entries.get(snapshot.get(i));
            var w=e.written();
            if (w.grace()) continue;
            var group=groups.get(i);
            double cursor=w.onsetBeats();
            if (group!=null) {
                group.sort(Comparator.comparingInt(g->g.written().ordinal()));
                int ordinal=0;
                for (var g : group) {
                    var v=g.written();
                    require(v.ordinal()==ordinal++ && closeTo(g.onset(),cursor)
                        && closeTo(v.onsetBeats(),w.onsetBeats())
                        && closeTo(v.stealPercent(),20.0/group.size())
                        && closeTo(g.duration(),w.durationBeats()*v.stealPercent()/100));
                    cursor+=g.duration();
                }
            }
            require(closeTo(e.onset(),cursor) && closeTo(e.onset()+e.duration(),w.onsetBeats()+w.durationBeats()));
        }
    }

    @Override public void close() {
        if (CURRENT.get()!=this) throw new IllegalStateException("Incorrect timing scope");
        if (previous==null) CURRENT.remove(); else CURRENT.set(previous);
    }
    /** Freeze all accepted local clocks before handing work to an audio thread. */
    public Map<Integer,ScoreRhythmProjection.Placement> placements() {
        if (CURRENT.get()!=this) throw new IllegalStateException("Inactive timing scope");
        Map<Integer,ScoreRhythmProjection.Placement> result = new LinkedHashMap<>();
        for (int i=0; i<snapshot.size(); i++) {
            Entry e = entries.get(snapshot.get(i));
            result.put(i,new ScoreRhythmProjection.Placement(e.onset(),e.duration(),!e.written().grace()));
        }
        return Collections.unmodifiableMap(result);
    }


    static AcceptedClock forPage(ScorePageInterpretation page) {
        try {
            return open(page, true);
        } catch (IOException invalid) {
            throw new IllegalArgumentException("Invalid accepted cross-staff page",invalid);
        }
    }

    static AcceptedClock forNotes(List<ScoreNoteEvent> notes) {
        var scope = CURRENT.get();
        if (scope == null || notes == null || notes.size()!=scope.snapshot.size()) return null;
        if (scope.snapshot != notes) {
            for (int i=0; i<notes.size(); i++) if (notes.get(i)!=scope.snapshot.get(i)) return null;
        }
        return scope;
    }

    Map<Integer,ScoreNoteTiming.WrittenPlacement> writtenPlacements() {
        if (CURRENT.get()!=this) throw new IllegalStateException("Inactive timing scope");
        var result = new LinkedHashMap<Integer,ScoreNoteTiming.WrittenPlacement>();
        for (int i=0; i<snapshot.size(); i++)
            result.put(i,entries.get(snapshot.get(i)).written());
        return Collections.unmodifiableMap(result);
    }
}
