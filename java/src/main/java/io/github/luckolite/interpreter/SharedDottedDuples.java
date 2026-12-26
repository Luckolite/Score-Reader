// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Shared dotted quarter chords under a single stem in compact vocal notation. */
final class SharedDottedDuples {
    private SharedDottedDuples() {}

    private record Ink(byte[] g,int w,int h,float gap) {
        int mass(int x,int y,int r) {
            int n=0;
            if (x<r || y<r || x+r>=w || y+r>=h) return 0;
            for (int j=y-r;j<=y+r;j++) for (int i=x-r;i<=x+r;i++) if ((g[j*w+i]&255)<122) n++;
            return n;
        }

        boolean dot(int x,int y) {
            int r=Math.round(.08f*gap), outer=Math.round(.21f*gap);
            for (int u=x+Math.round(.62f*gap);u<x+1.04*gap;u++)
                for (int v=y-Math.round(.68f*gap);v<=y+.24*gap;v++)
                    if (mass(u,v,r)>.77*(2*r+1)*(2*r+1)
                            && mass(u,v,outer)<.4*(2*outer+1)*(2*outer+1)) return true;
            return false;
        }

        boolean cue(int x,int y) {
            int r=Math.round(.43f*gap);
            int hits=mass(x,y,r);
            if (hits<.15*gap*gap || hits>.42*gap*gap || x<gap || x+1.2*gap>=w
                    || y<2.2*gap || y+gap>=h) return false;
            int shaft=0;
            for (int u=x+Math.round(.12f*gap);u<x+.45*gap;u++) {
                int total=0;
                for (int v=y-Math.round(1.52f*gap);v<y;v++) if ((g[v*w+u]&255)<155) total++;
                shaft=Math.max(shaft,total);
            }
            return shaft>=1.05*gap && mass(x+Math.round(.52f*gap),y-Math.round(1.57f*gap),
                    Math.round(.31f*gap))>.055*gap*gap;
        }
    }

    // Don't move independently stemmed voices onto the same attack.
    private static boolean compatible(List<ScoreNoteEvent> notes, List<Integer> ids) {
        int stem=0;
        for (int i:ids) {
            var n=notes.get(i);
            if (n.tiedFromPrevious() || n.boundaryTies()!=0 || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                    || (n.articulations()&NoteOrnament.GRACE)!=0 || n.kind()!=ScoreNoteEvent.Kind.PITCHED) return false;
            if (n.stemDirection()==0) continue;
            if (stem!=0 && stem!=n.stemDirection()) return false;
            stem=n.stemDirection();
        }
        return true;
    }

    static void pickup(ScorePageInterpretation score,java.util.Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> plan) {
        RepeatedDottedCadence.section(score,null,plan);
        if (!score.openingPickup() || !score.meterChanges().equals(List.of(new ScoreMeterChange(0,2,4)))
                || score.notes().size()<2 || score.notes().get(1).measureIndex()==0
                || score.rests().stream().anyMatch(r->r.measureIndex()==0)) return;
        var note=score.notes().get(0);
        if (note.staffCount()==1 && note.measureIndex()==0 && note.positionInMeasure()>.65
                && note.beamCount()==1 && note.augmentationDots()==0 && note.tupletDivisor()==1
                && note.leadingRestBeats()==0 && note.followingRestBeats()==0)
            plan.putIfAbsent(note,new GrandStaffPulseClock.Placement(0,.5,2));
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score,byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size()!=1 || g==null || g.length!=(long)w*h || w<3L*h || score.notes().size()>256
                || score.notes().size()<8 || score.measures().size()>24 || !score.meterChanges().isEmpty()
                || !score.clockContextSource().meters().isEmpty() || !score.multiRestGroups().isEmpty()
                || !score.beamSource().groups().isEmpty() || score.notes().stream().anyMatch(n->
                    n.staffCount()!=1 || n.tupletDivisor()!=1 || n.crossStaffBeam() || n.unbeamedDurationBeats()>1))
            return score;
        var staff=staffs.get(0);
        float gap=staff.gap();
        if (!(gap>=12 && gap<=36)) return score;
        var ink=new Ink(g,w,h,gap);
        var edited=new ArrayList<>(score.notes());
        var remove=new BitSet();
        var keep=new ArrayList<Integer>();
        for (int i=0;i<edited.size();i++) keep.add(i);
        int witnesses=0;
        var cues=new ArrayList<ScoreNoteEvent>();
        for (int m=0;m<score.measures().size();m++) {
            var bar=score.measures().get(m);
            if (bar.cadenceQuarterBeats()!=0) return score;
            float left=bar.left()*w, span=(bar.right()-bar.left())*w;
            var first=new ArrayList<Integer>();
            var second=new ArrayList<Integer>();
            int rest=-1;
            for (int j=0;j<score.rests().size();j++) if (score.rests().get(j).measureIndex()==m) {
                if (rest>=0 || score.clockContextSource().ownsRest(j,m)) return score;
                rest=j;
            }
            for (int i=0;i<edited.size();i++) {
                var n=edited.get(i);
                if (n.measureIndex()!=m) continue;
                if (score.clockContextSource().ownsNote(i)) return score;
                int x=Math.round(left+span*n.positionInMeasure()), y=Math.round(h*n.pageY());
                if (first.isEmpty() && n.positionInMeasure()<.25 && n.stemDirection()==1 && n.beamCount()==1
                        && n.articulations()==0 && ink.cue(x,y)) {
                    edited.set(i,n.withArticulations(NoteOrnament.GRACE));
                    continue;
                }
                if (first.isEmpty() || (n.positionInMeasure()-edited.get(first.get(0)).positionInMeasure())*span<.35*gap)
                    first.add(i);
                else second.add(i);
            }
            if (first.isEmpty() || second.isEmpty()) continue;
            if (!compatible(edited,first) || !compatible(edited,second)) continue;
            var a=edited.get(first.get(0));
            var b=edited.get(second.get(0));
            if (a.positionInMeasure()>.47 || b.positionInMeasure()<.48
                    || (edited.get(second.get(second.size()-1)).positionInMeasure()-b.positionInMeasure())*span>.35*gap) continue;
            if (rest>=0 && score.rests().get(rest).durationBeats()==1) {
                var r=score.rests().get(rest);
                int x=Math.round(left+r.positionInMeasure()*span-.23f*gap);
                int y=Math.round(h*r.pageY()+gap);
                if (first.size()==1 && second.size()==1 && a.leadingRestBeats()==1 && a.stemDirection()==-1
                        && b.stemDirection()==-1 && b.unbeamedDurationBeats()==1
                        && r.positionInMeasure()<a.positionInMeasure() && ink.cue(x,y)) {
                    int step=a.staffStep()-Math.round(2*(y-a.pageY()*h)/gap);
                    if (step < -4 || step > 12 || x<=left || x>=left+span) continue;
                    cues.add(new ScoreNoteEvent(m,(x-left)/span,step,0,1,(float)y/h,false,0,1,
                            ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withStemDirection(1)
                            .withClef(a.clefBottomDiatonic()).withArticulations(NoteOrnament.GRACE));
                    remove.set(rest);
                    edited.set(first.get(0),a.withLeadingRest(0).withBeamAndStem(0,-1,1));
                }
                continue;
            }
            boolean separate=rest>=0;
            if (separate) {
                var r=score.rests().get(rest);
                if (r.durationBeats()!=.5 || r.positionInMeasure()<=a.positionInMeasure()
                        || r.positionInMeasure()>=b.positionInMeasure() || first.size()<2) continue;
            }
            int dots=0;
            for (int id:first) {
                var n=edited.get(id);
                if (ink.dot(Math.round(left+span*n.positionInMeasure()),Math.round(h*n.pageY()))) dots++;
            }
            if (!separate && dots==0 || separate && dots!=0) continue;
            if (first.stream().noneMatch(i->edited.get(i).beamCount()==0)
                    || second.stream().noneMatch(i->edited.get(i).beamCount()>0)) continue;
            if (dots>=2 && first.stream().filter(i->edited.get(i).augmentationDots()>0).count()>=2) witnesses++;
            for (int i:first) {
                var n=edited.get(i);
                edited.set(i,n.withPositionInMeasure(a.positionInMeasure()).withBeamDotsAndStem(0,separate?0:1,n.stemDirection(),1));
            }
            for (int i:second) {
                var n=edited.get(i);
                edited.set(i,n.withPositionInMeasure(b.positionInMeasure()).withBeamDotsAndStem(1,0,n.stemDirection(),0));
            }
        }
        if (witnesses<2) return score;
        var opening=FlatTrebleHeader.read(g,w,h,staff.bottom(),gap);
        if (opening!=null && opening.fraction() && edited.get(0).measureIndex()==0
                && edited.get(0).positionInMeasure()>.65 && edited.get(0).beamCount()==1) {
            var bar=score.measures().get(0);
            for (int i=0;i<score.rests().size();i++) {
                var r=score.rests().get(i);
                float x=(bar.left()+r.positionInMeasure()*(bar.right()-bar.left()))*w;
                if (r.measureIndex()==0 && r.durationBeats()==.25 && opening.owns(x,r.pageY()*h)) {
                    remove.set(i);
                    edited.set(0,edited.get(0).withLeadingRest(0));
                    score=score.withOpeningPickup(true);
                }
            }
        }
        var rests=new ArrayList<ScoreRestEvent>();
        for (int i=0;i<score.rests().size();i++) if (!remove.get(i)) rests.add(score.rests().get(i));
        for (var cue:cues) {
            int index=0;
            while (index<edited.size() && edited.get(index).measureIndex()<cue.measureIndex()) index++;
            edited.add(index,cue);
            keep.add(index,-1);
        }
        return score.withNotes(edited,keep).withRests(rests).withClockContextSource(
                score.clockContextSource().afterNoteInsertions(keep).withoutRestAliases(remove)).withMeterChanges(List.of(new ScoreMeterChange(0,2,4)));
    }
}
