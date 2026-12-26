// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;

/** Keep lettering beyond the final multi-rule bar out of the closing pulse. */
final class TerminalRuleTail {
    private TerminalRuleTail() {}

    private static boolean rules(TripleBassWitness.Ink ink, int from, int to, int top, int bottom) {
        if (bottom-top < 8*ink.gap() || top<0 || bottom>=ink.h() || from<1 || to>=ink.w()) return false;
        int last=-1, count=0;
        for (int x=from;x<=to;x++) {
            int hits=0;
            for (int y=top;y<=bottom;y++) if ((ink.gray()[y*ink.w()+x]&255)<160) hits++;
            if (hits < .71*(bottom-top+1)) continue;
            if (last<0 || x-last>.35*ink.gap()) {
                if (last>=0 && x-last>1.5*ink.gap()) count=0;
                count++;
            }
            last=x;
        }
        return count>=2;
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score,byte[] gray,int w,int h,
                                         List<PlayingTechniqueDetector.Staff> staffs) {
        if (score==null || w<1 || h<1 || gray==null || gray.length!=(long)w*h || staffs==null || staffs.size()<2
                || score.measures().isEmpty() || score.notes().size()<5 || score.meterChanges().isEmpty()
                || !score.tremoloSource().pairs().isEmpty()) return score;
        if(score.meterChanges().stream().anyMatch(c -> c.numerator()==3 && c.denominator()==4)) {
            var gs=staffs.stream().mapToDouble(s -> s.gap()).sorted().toArray();
            float g=(float)gs[gs.length/2];
            if (g>=10 && g<=32) score=closingBass(score,new TripleBassWitness.Ink(gray,w,h,g));
        }
        var meter=score.meterChanges().get(score.meterChanges().size()-1);
        if (meter.numerator()!=2 || meter.denominator()!=4) return score;
        int m=score.measures().size()-1;
        var bar=score.measures().get(m);
        if (bar.cadenceQuarterBeats()!=0 || score.rests().stream().anyMatch(r -> r.measureIndex()==m)) return score;
        var notes=score.notes();
        var facts=score.clockContextSource();
        if (facts.noteCount()!=notes.size()) return score;
        var gaps=staffs.stream().mapToDouble(s -> s.gap()).sorted().toArray();
        float gap=(float)gaps[gaps.length/2];
        if (!(gap>=10 && gap<=32)) return score;
        var ink=new TripleBassWitness.Ink(gray,w,h,gap);
        var drop=new BitSet();
        var upper=new ArrayList<Integer>();
        var lower=new ArrayList<Integer>();
        int tail=w, rightmost=0, top=-1, bottom=-1, last=0, first=w;
        boolean dot=false;
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.measureIndex()!=m) continue;
            if (n.staffCount()!=2 || n.tiedFromPrevious() || n.crossStaffBeam() || n.tupletDivisor()!=1
                    || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0 || ScoreNoteTiming.grace(n)) return score;
            int x=Math.round(w*(bar.left()+(bar.right()-bar.left())*n.positionInMeasure()));
            int low=Math.round(n.pageY()*h+.5f*gap*n.staffStep());
            if (n.unbeamedDurationBeats()==4 && n.beamCount()==0 && n.stemDirection()==0
                    && n.positionInMeasure()>.5 && n.boundaryTies()==0 && !facts.ownsNote(i)) {
                tail=Math.min(tail,x);
                rightmost=Math.max(rightmost,x);
                drop.set(i);
                continue;
            }
            if (n.stemDirection()>0 || n.unbeamedDurationBeats()>1) return score;
            first=Math.min(first,x);
            last=Math.max(last,x);
            if (n.staffIndex()==0) {
                upper.add(i);
                top=low-Math.round(4*gap);
                if (n.augmentationDots()==1) dot=true;
            } else {
                if (n.augmentationDots()!=0) return score;
                lower.add(i);
                bottom=low;
            }
        }
        if (drop.cardinality()<2 || rightmost-tail<1.5*gap || upper.isEmpty() || lower.size()<3 || tail-last<3*gap
                || !rules(ink,last+Math.round(gap),tail-Math.round(gap),top,bottom)) return score;
        var edited=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        var kept=new ArrayList<>(notes);
        int[] xs=new int[3];
        int slots=0;
        for (int i:lower) {
            var n=notes.get(i);
            int x=Math.round(w*(bar.left()+(bar.right()-bar.left())*n.positionInMeasure()));
            if (slots==0 || x-xs[slots-1]>.7*gap) {
                if (slots==3) {slots=4;break;}
                xs[slots++]=x;
            }
        }
        boolean single=dot && slots==3 && xs[0]-first<gap
                && ink.rails(xs[0],xs[1],bottom)==1 && ink.rails(xs[1],xs[2],bottom)==1;
        for (int i:upper) {
            var n=notes.get(i);
            int x=Math.round(w*(bar.left()+(bar.right()-bar.left())*n.positionInMeasure()));
            if (x-first>gap) single=false;
        }
        if (!single) return score;
        for (int i:upper) kept.set(i,notes.get(i).withBeamDotsAndStem(0,1,-1,1));
        for (int i:lower) kept.set(i,notes.get(i).withBeamAndStem(1,-1,0));
        for (int i=0;i<notes.size();i++) if (!drop.get(i)) {
            edited.add(kept.get(i));
            owners.add(i);
        }
        return score.withNotes(edited,owners).withClockContextSource(facts.withoutUnownedNotes(drop));
    }

    static void place(List<ScoreNoteEvent> row, Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> out) {
        if (row.size()<4 || row.size()>16) return;
        double at=-1, upper=-1, first=-1;
        int slot=-1;
        var plan=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        for (var n:row) {
            if (n.staffCount()!=2 || n.stemDirection()!=-1 || n.crossStaffBeam() || n.tupletDivisor()!=1
                    || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0 || ScoreNoteTiming.grace(n)) return;
            double x=n.positionInMeasure();
            if (n.staffIndex()==0) {
                if (n.beamCount()!=0 || n.unbeamedDurationBeats()!=1 || n.augmentationDots()!=1) return;
                if (upper<0) upper=x;
                if (Math.abs(x-upper)>.05) return;
                plan.put(n,new GrandStaffPulseClock.Placement(0,1.5,2));
            } else {
                if (n.beamCount()!=1 || n.augmentationDots()!=0) return;
                if (x-at>.05) {
                    at=x;
                    if (++slot==0) first=x;
                }
                plan.put(n,new GrandStaffPulseClock.Placement(slot*.5,.5,2));
            }
        }
        if (slot==2 && upper>=0 && Math.abs(first-upper)<.05) out.putAll(plan);
    }
    // A thick handwritten ledger can attract a duplicate pitched event.
    // The three quarter attacks must be equally spaced and the displaced
    // mark must sit on a broad rule above an independently filled head.
    private static boolean lowerLedger(TripleBassWitness.Ink ink,int x,int y,int ax,int ay) {
        float gap=ink.gap();
        int r=Math.round(1.16f*gap), h=Math.round(.44f*gap);
        if(x-r<0 || x+r>=ink.w() || ay-h<0 || y+h>=ink.h() || Math.abs(ax-x)>gap
                || y-ay<.7*gap || y-ay>1.55*gap) return false;
        int wide=0, filled=0;
        for(int v=ay-h;v<=ay+h;v++) {
            int dark=0;
            for(int u=x-r;u<=x+r;u++) if((ink.gray()[v*ink.w()+u]&255)<120) dark++;
            if(dark>=1.61*gap && (ink.gray()[v*ink.w()+ax]&255)<120) wide++;
        }
        for(int v=y-h;v<=y+h;v++) for(int u=x-h;u<=x+h;u++)
            if ((ink.gray()[v*ink.w()+u]&255)<120) filled++;
        return wide>=.28*gap && filled>=.49*(2*h+1)*(2*h+1);
    }

    private static ScorePageInterpretation closingBass(ScorePageInterpretation score,TripleBassWitness.Ink ink) {
        int size=score.measures().size();
        var rows=new ArrayList<List<Integer>>();
        for(int m=0;m<size;m++) rows.add(new ArrayList<>());
        var notes=score.notes();
        var facts=score.clockContextSource();
        for(int i=0;i<notes.size();i++) {
            int m=notes.get(i).measureIndex();
            if (m<0 || m>=size) return score;
            rows.get(m).add(i);
        }
        var drop=new BitSet();
        var fixed=new ArrayList<>(notes);
        boolean triple=false;
        for(int m=0;m<size;m++) {
            for(var c:score.meterChanges()) if(c.measureIndex()==m) triple=c.numerator()==3 && c.denominator()==4;
            if (!triple || rows.get(m).size()!=5) continue;
            var bar=score.measures().get(m);
            float gap=ink.gap();
            var bass=new ArrayList<Integer>();
            int upper=-1;
            boolean reject=bar.cadenceQuarterBeats()!=0;
            for(var rest:score.rests()) if(rest.measureIndex()==m) reject=true;
            for(int i:rows.get(m)) {
                var n=notes.get(i);
                if(n.staffCount()!=2 || n.augmentationDots()!=0 || n.tupletDivisor()!=1 || n.tiedFromPrevious()
                        || n.boundaryTies()!=0 || n.crossStaffBeam() || n.articulations()!=0 || n.leadingRestBeats()!=0
                        || n.unbeamedDurationBeats()>1 || n.kind()!=ScoreNoteEvent.Kind.PITCHED || facts.ownsNote(i)
                        || n.followingRestBeats()!=0) reject=true;
                if(n.staffIndex()==0) upper=i; else bass.add(i);
            }
            if(reject || upper<0 || bass.size()!=4) continue;
            var lead=notes.get(upper);
            var first=notes.get(bass.get(0));
            var last=notes.get(bass.get(2));
            var alias=notes.get(bass.get(3));
            if (lead.beamCount()!=0 || first.beamCount()==0 || notes.get(bass.get(1)).beamCount()!=0
                    || last.beamCount()!=0 || last.staffStep()>-3 || alias.staffStep()!=last.staffStep()+2
                    || alias.stemDirection()!=0 || alias.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            int[] x=new int[4];
            float span=ink.w()*(bar.right()-bar.left());
            for(int i=0;i<4;i++) x[i]=Math.round(ink.w()*bar.left()+span*notes.get(bass.get(i)).positionInMeasure());
            int top=Math.round(lead.pageY()*ink.h()+gap*(lead.staffStep()*.5f-4));
            int mid=Math.round(first.pageY()*ink.h()+gap*(first.staffStep()*.5f-2));
            if (Math.abs(lead.positionInMeasure()-first.positionInMeasure())*span>gap || x[1]-x[0]<1.8*gap
                    || Math.abs(x[2]+x[0]-2*x[1])>.50*gap || ink.rails(x[0],x[1],mid)!=0 || ink.rails(x[1],x[2],mid)!=0
                    || !rules(ink,x[3]+Math.round(gap),Math.round(bar.right()*ink.w())-1,top,mid+Math.round(2*gap))
                    || !lowerLedger(ink,x[2],Math.round(last.pageY()*ink.h()),x[3],Math.round(alias.pageY()*ink.h()))) continue;
            drop.set(bass.get(3));
            fixed.set(bass.get(0),first.withBeamAndStem(0,first.stemDirection(),1));
        }
        if(drop.isEmpty()) return score;
        var owners=new ArrayList<Integer>();
        var edited=new ArrayList<ScoreNoteEvent>();
        for(int i=0;i<notes.size();i++) if(!drop.get(i)) {owners.add(i);edited.add(fixed.get(i));}
        return score.withNotes(edited,owners).withClockContextSource(facts.afterNoteInsertions(owners));
    }
}
