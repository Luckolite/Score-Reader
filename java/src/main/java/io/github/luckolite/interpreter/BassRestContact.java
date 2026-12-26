// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Test an ambiguous bass rest against a filled head, a stem and three independent beat groups. */
final class BassRestContact {
    private BassRestContact() {}

    private static boolean supported(TripleBassWitness.Ink ink, byte[] labels, int x, int y) {
        int r=Math.round(.4f*ink.gap()), h=Math.round(1.7f*ink.gap());
        if(x<r || x+r>=ink.w() || y<r || y+h>=ink.h()) return false;
        int core=0, stems=0;
        for(int u=x-r;u<=x+r;u++) {
            int hits=0;
            for(int v=y-r;v<=y+h;v++) {
                int i=v*ink.w()+u;
                if ((ink.gray()[i]&255)>=155) continue;
                if(v<=y+r && labels[i]==OmrMeasurePostProcessor.NOTEHEAD) core++;
                if(v>y+r) hits++;
            }
            if (hits>=.79*(h-r)) stems++;
        }
        return core>=.49*(2*r+1)*(2*r+1) && stems>=1 && stems<=.30*ink.gap();
    }

    private static boolean contact(TripleBassWitness.Ink ink,int x,int y) {
        int r=Math.round(.46f*ink.gap()), reach=Math.round(.91f*ink.gap());
        if (x-reach<0 || x+reach>=ink.w() || y-r<0 || y+r>=ink.h()) return false;
        int broad=0;
        for(int v=y-r;v<=y+r;v++) {
            int count=0;
            for(int u=x-r;u<=x+reach;u++) if ((ink.gray()[v*ink.w()+u]&255)<120) count++;
            if (count>1.16*ink.gap() && (ink.gray()[v*ink.w()+x-reach]&255)>150) broad++;
        }
        return broad>=.19*ink.gap();
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score,byte[] labels,byte[] gray,int w,int h,
                                         List<PlayingTechniqueDetector.Staff> staffs) {
        if (score==null || labels==null || gray==null || labels.length!=gray.length || (long)w*h!=gray.length
                || w<1 || h<1 || staffs==null || staffs.size()<2 || score.rests().isEmpty()
                || score.notes().size()>4096 || !score.tremoloSource().pairs().isEmpty()) return score;
        var gaps=staffs.stream().mapToDouble(s->s.gap()).sorted().toArray();
        float gap=(float)gaps[gaps.length/2];
        if (!(gap>=10 && gap<=32) || gaps[0]<gap*.8 || gaps[gaps.length-1]>gap*1.2) return score;
        var ink=new TripleBassWitness.Ink(gray,w,h,gap);
        var notes=score.notes();
        var facts=score.clockContextSource();
        if (facts.noteCount()!=notes.size()) return score;
        for(var rest:score.rests()) {
            int m=rest.measureIndex();
            if(m<0 || m>=score.measures().size() || rest.staffCount()!=2 || rest.staffIndex()!=1
                    || rest.durationBeats()!=.5 || rest.positionInMeasure()<.31 || rest.positionInMeasure()>.57
                    || rest.kind()!=ScoreRestEvent.Kind.LITERAL) continue;
            boolean triple=false;
            for(var c:score.meterChanges()) if(c.measureIndex()<=m) triple=c.numerator()==3 && c.denominator()==4;
            if(!triple || score.rests().stream().anyMatch(r->r!=rest && r.measureIndex()==m)) continue;
            var bar=score.measures().get(m);
            float span=(bar.right()-bar.left())*w;
            int x=Math.round(w*bar.left()+span*rest.positionInMeasure()), y=Math.round(rest.pageY()*h);
            int restIndex=score.rests().indexOf(rest);
            if (facts.ownsRest(restIndex,m)) continue;
            var high=new ArrayList<Integer>();
            var low=new ArrayList<Integer>();
            int mid=0, bass=0, alias=-1, insert=-1;
            boolean reject=false;
            for(int i=0;i<notes.size();i++) {
                var n=notes.get(i);
                if(n.measureIndex()!=m) continue;
                if(n.staffCount()!=2 || n.augmentationDots()!=0 || n.tupletDivisor()!=1 || n.tiedFromPrevious()
                        || n.boundaryTies()!=0 || n.crossStaffBeam() || n.articulations()!=0 || n.leadingRestBeats()!=0
                        || n.unbeamedDurationBeats()>1 || n.kind()!=ScoreNoteEvent.Kind.PITCHED || facts.ownsNote(i)
                        || n.followingRestBeats()!=0 && !(n.staffIndex()==1 && low.isEmpty() && n.followingRestBeats()==.5)) {
                    reject=true;break;
                }
                int u=Math.round(w*bar.left()+span*n.positionInMeasure());
                if(u>=x && insert<0) insert=i;
                int center=Math.round(n.pageY()*h+gap*(n.staffStep()*.5f-2));
                if(n.staffIndex()==1) {
                    if(n.beamCount()!=0 || bass!=0 && Math.abs(center-bass)>.42*gap) { reject=true;break; }
                    low.add(u);bass=center;
                    continue;
                }
                if(mid!=0 && Math.abs(center-mid)>.53*gap) { reject=true;break; }
                mid=center;
                if(high.isEmpty() || u-high.get(high.size()-1)>.65*gap) high.add(u);
                else if(high.size()==1 && n.beamCount()==2 && n.stemDirection()<0
                        && n.staffStep()-notes.get(i-1).staffStep()>=6 && notes.get(i-1).staffIndex()==0
                        && n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && contact(ink,u,Math.round(n.pageY()*h))) alias=i;
            }
            if(reject || alias<0 || insert<0 || high.size()!=6 || low.size()!=2 || bass-mid<6*gap
                    || Math.abs(high.get(0)-low.get(0))>gap || Math.abs(high.get(2)-x)>gap || Math.abs(high.get(4)-low.get(1))>gap
                    || Math.abs(low.get(0)+low.get(1)-2*x)>1.5*gap) continue;
            for(int i=1;i<6;i++) if(ink.rails(high.get(i-1),high.get(i),mid)!=i%2) reject=true;
            int step=-1;
            for(int k=0;k<=8;k++) {
                int v=bass+Math.round((2-k*.5f)*gap);
                if (Math.abs(v-y)>.82*gap || !supported(ink,labels,x,v)) continue;
                if(step!=-1) {reject=true;break;}
                step=k;
            }
            if(reject || step<0) continue;
            var added=new ScoreNoteEvent(m,rest.positionInMeasure(),step,1,2,(bass+(2-step*.5f)*gap)/h,false,0,0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1).withStemDirection(-1);
            var out=new ArrayList<ScoreNoteEvent>();
            var owners=new ArrayList<Integer>();
            for(int i=0;i<notes.size();i++) {
                if(i==insert) {out.add(added);owners.add(-1);}
                if(i==alias) continue;
                var n=notes.get(i);
                out.add(n.measureIndex()==m ? n.withFollowingRest(0) : n);
                owners.add(i);
            }
            var rests=new ArrayList<>(score.rests());
            rests.remove(rest);
            var removed=new java.util.BitSet();
            removed.set(restIndex);
            return score.withNotes(out,owners).withRests(rests).withClockContextSource(facts.withoutRestAliases(removed).afterNoteInsertions(owners));
        }
        return score;
    }
}
