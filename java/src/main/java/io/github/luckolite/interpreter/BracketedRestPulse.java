// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Printed rest values and another part agreeing on a pulse can disprove stray flag counts. */
final class BracketedRestPulse {
    private BracketedRestPulse() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page,int w,List<PlayingTechniqueDetector.Staff> staffs) {
        return apply(page,w,staffs,null,0);
    }

    static ScorePageInterpretation apply(ScorePageInterpretation page,int w,List<PlayingTechniqueDetector.Staff> staffs,
            byte[] gray,int h) {
        var notes=page.notes();
        ArrayList<ScoreRestEvent> rests=null;
        if (staffs.size()<3 || staffs.size()>8 || page.openingPickup() || notes.size()>1024
                || page.measures().size()>32 || page.rests().size()<2 || w<1
                || page.meterChanges().stream().anyMatch(m -> m.numerator()!=4 || m.denominator()!=4)) return page;
        ArrayList<ScoreNoteEvent> fixed=null;
        for (int measure=0; measure<page.measures().size(); measure++) for (var staff:staffs) {
            var bar=page.measures().get(measure);
            float width=(bar.right()-bar.left())*w;
            float gap=staff.gap();
            if (!(gap>=10 && gap<=32 && width>6*gap)) continue;
            ScoreRestEvent first=null,last=null;
            for (var r:page.rests()) {
                if (r.measureIndex()!=measure || r.staffIndex()!=staff.index()) continue;
                if (last!=null || r.isFullMeasure()) {first=null; last=null; break;}
                if (first==null) first=r;
                else if (r.positionInMeasure()>first.positionInMeasure()) last=r;
                else {last=first;first=r;}
            }
            if (first==null) continue;
            boolean recover=last==null && gray!=null && h>0 && gray.length==(long)w*h;
            if (recover) last=first;
            if (last==null || last.durationBeats()!=1 || last.positionInMeasure()<.68f) continue;
            boolean chord=recover || first.durationBeats()==2 && first.positionInMeasure()<.3f;
            boolean tail=first.durationBeats()==.5 && first.positionInMeasure()>.58f;
            if (!chord && !tail) continue;
            var lane=new ArrayList<Integer>();
            for (int i=0; i<notes.size(); i++) {
                var n=notes.get(i);
                if (n.measureIndex()!=measure || n.staffIndex()!=staff.index()) continue;
                if (n.staffCount()!=staffs.size() || n.tiedFromPrevious() || n.augmentationDots()!=0
                        || n.tupletDivisor()!=1 || n.beamCount()<1 || n.stemDirection()==0
                        || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                        || page.clockContextSource().ownsNote(i)) { lane.clear(); break; }
                lane.add(i);
            }
            if (lane.size()<2) continue;
            var attack=notes.get(lane.get(lane.size()-1));
            float x=attack.positionInMeasure();
            if (x<.42f || x>.66f) continue;
            int peers=0;
            for (var n:notes) if (n.measureIndex()==measure && n.staffIndex()!=staff.index()
                    && n.stemDirection()!=0 && n.beamCount()==0 && n.unbeamedDurationBeats()==1
                    && Math.abs(n.positionInMeasure()-x)*width<.65f*gap) peers|=1<<n.staffIndex();
            if (peers==0) continue;
            if (chord) {
                if (lane.stream().anyMatch(i -> Math.abs(notes.get(i).positionInMeasure()-x)*width>.5f*gap
                        || notes.get(i).stemDirection()!=attack.stemDirection())) continue;
                if (recover) {
                    var rest=openingHalf(notes,measure,staff.index(),staffs.size(),peers,bar.left()*w,width,
                            Math.round(last.pageY()*h),gap,gray,w,h);
                    if (rest==null) continue;
                    if (rests==null) rests=new ArrayList<>(page.rests());
                    rests.add(rest);
                }
                if (fixed==null) fixed=new ArrayList<>(notes);
                for (int i:lane) {
                    var n=notes.get(i);
                    fixed.set(i,n.withBeamAndStem(0,n.stemDirection(),1).withLeadingRest(2).withFollowingRest(1));
                }
            } else {
                if (lane.size()!=5 || attack.beamCount()<2 || x>=first.positionInMeasure()
                        || notes.get(lane.get(0)).positionInMeasure()>.2f) continue;
                float spacing=(x-notes.get(lane.get(0)).positionInMeasure())/4;
                boolean regular=true;
                for (int j=0;j<4;j++) {
                    var n=notes.get(lane.get(j));
                    if (Math.abs(x-n.positionInMeasure()-spacing*(4-j))>.28f*spacing
                            || n.followingRestBeats()>0) regular=false;
                }
                if (!regular) continue;
                if (fixed==null) fixed=new ArrayList<>(notes);
                for (int i:lane) {
                    var n=notes.get(i);
                    fixed.set(i,n.withBeamCount(1).withFollowingRest(n==attack ? 1.5f : 0));
                }
            }
        }
        if (fixed==null) return page;
        var result=page.withNotes(fixed,IntStream.range(0,notes.size()).boxed().toList());
        if (rests==null) return result.withClockContextSource(page.clockContextSource());
        return result.withRests(rests).withClockContextSource(page.clockContextSource().withRestCount(rests.size()));
    }

    // Two other parts must agree on both chord columns. Use their opening column to locate the block.
    private static ScoreRestEvent openingHalf(List<ScoreNoteEvent> notes,int measure,int hand,int count,int peers,
            float left,float span,int y,float gap,byte[] g,int w,int h) {
        if (Integer.bitCount(peers)<2) return null;
        float opening=Float.NaN;
        int starts=0;
        for (var n:notes) if (n.measureIndex()==measure && (peers & 1<<n.staffIndex())!=0
                && n.unbeamedDurationBeats()==1 && n.positionInMeasure()*span>gap
                && n.positionInMeasure()*span<3*gap && n.positionInMeasure()<.3f) {
            if (Float.isNaN(opening)) opening=n.positionInMeasure();
            if (Math.abs(opening-n.positionInMeasure())*span<.45f*gap) starts|=1<<n.staffIndex();
        }
        if (Integer.bitCount(starts)<2) return null;
        for (int j=-1; j<=1; j++) if (HollowCadence.halfRest(g,w,h,Math.round(left),y+j,gap))
            return new ScoreRestEvent(measure,opening,(y+j-.3f*gap)/h,.6f*gap/h,hand,count,2);
        return null;
    }
}
