// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;


/** Refit merged open notes on a common shaft before a system-ending double rule. */
final class OpenStackAtRule {
    private OpenStackAtRule() {}

    record Ink(byte[] gray, int w, int h, float gap) {
        int d(float value) { return Math.round(gap*value); }
        boolean dark(int x,int y) { return (gray[y*w+x]&255)<145; }

        int line(int x,int y) {
            int sum=0, count=0;
            for (int v=y-d(.45f);v<=y+d(.45f);v++) {
                int dark=0;
                for (int u=x-d(2.25f);u<=x+d(2.25f);u++) if (dark(u,v)) dark++;
                if (dark>3.55*gap) { sum+=v;count++; }
            }
            return count>0 && count<=d(.36f) ? Math.round(sum/(float)count) : -1;
        }

        int vertical(int x,int top,int bottom) {
            int hits=0;
            for (int y=top;y<=bottom;y++) if (dark(x,y)) hits++;
            return hits;
        }

        boolean stem(int x,int top,int bottom) {
            for (int u=x+d(.50f);u<=x+d(1.05f);u++)
                if (vertical(u,top,bottom)>.86*(bottom-top+1)) return true;
            return false;
        }

        List<Integer> holes(int x,int low,int top) {
            float step=(low-top)/8f;
            var found=new ArrayList<Integer>();
            int hits=0, total=0, skipped=0;
            for (int y=top-d(.9f);y<=low+d(.95f);y++) {
                int l=0,r=0,paper=0;
                for (int u=d(.35f);u<=d(.86f);u++) {
                    if (dark(x-u,y)) l++;
                    if (dark(x+u,y)) r++;
                }
                for(int u=x-d(.31f);u<x+d(.31f);u++) if ((gray[y*w+u]&255)>=173) paper++;
                if (l>=.27*gap && r>=.27*gap && paper>=.22*gap) {
                    hits++;
                    total+=y;
                    skipped=0;
                } else if (hits>0 && skipped<d(.21f) && dark(x-d(1.3f),y) && dark(x+d(1.3f),y)) {
                    skipped++;
                } else {
                    if (hits>=.20*gap && hits<=.55*gap) {
                        float at=(low-total/(float)hits)/step;
                        int key=Math.round(at);
                        if (Math.abs(key-at)>.42 || !found.isEmpty() && found.get(found.size()-1)-key<2) return List.of();
                        found.add(key);
                    }
                    hits=0;
                    skipped=0;
                    total=0;
                }
            }
            return found;
        }
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score,byte[] gray,int w,int h,
                                         List<PlayingTechniqueDetector.Staff> staffs) {
        if (score==null || gray==null || w<1 || h<1 || gray.length!=(long)w*h || staffs==null || staffs.size()<2
                || score.notes().size()>4096 || score.meterChanges().isEmpty() || !score.tremoloSource().pairs().isEmpty())
            return score;
        var notes=score.notes();
        var facts=score.clockContextSource();
        if (facts.noteCount()!=notes.size()) return score;
        var gaps=staffs.stream().mapToDouble(s -> s.gap()).sorted().toArray();
        float gap=(float)gaps[gaps.length/2];
        if (!(gap>=10 && gap<=28)) return score;
        var ink=new Ink(gray,w,h,gap);
        boolean triple=false;
        for (int m=0;m<score.measures().size();m++) {
            for (var t:score.meterChanges()) if (t.measureIndex()==m)
                triple=t.numerator()==3 && t.denominator()==4;
            if (!triple || score.measures().get(m).cadenceQuarterBeats()!=0) continue;
            var bar=score.measures().get(m);
            int span=Math.round((bar.right()-bar.left())*w);
            if (span<6*gap || span>13*gap) continue;
            int upper=-1,lower=-1,alias=-1;
            boolean reject=false;
            for (var rest:score.rests()) if (rest.measureIndex()==m) reject=true;
            for(int i=0;i<notes.size() && !reject;i++) {
                var n=notes.get(i);
                if(n.measureIndex()!=m) continue;
                if (n.staffCount()!=2 || n.augmentationDots()!=0 || n.tupletDivisor()!=1 || n.tiedFromPrevious()
                        || n.boundaryTies()!=0 || n.crossStaffBeam() || n.articulations()!=0 || n.leadingRestBeats()!=0
                        || n.followingRestBeats()!=0 || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || facts.ownsNote(i)) reject=true;
                else if (n.positionInMeasure()>.79 && alias<0) alias=i;
                else if (n.unbeamedDurationBeats()<2 || n.stemDirection()!=0 || n.positionInMeasure()>.5) reject=true;
                else if (n.staffIndex()==0 && upper<0) upper=i;
                else if (n.staffIndex()==1 && lower<0) lower=i;
                else reject=true;
            }
            if (reject || upper<0 || lower<0 || alias<0) continue;
            var lead=notes.get(upper);
            var bass=notes.get(lower);
            int left=Math.round(bar.left()*w);
            int x=left+Math.round(span*lead.positionInMeasure());
            int bx=left+Math.round(span*bass.positionInMeasure());
            int ax=left+Math.round(span*notes.get(alias).positionInMeasure());
            int base=Math.round(h*lead.pageY()+.5f*gap*lead.staffStep());
            int by=Math.round(h*bass.pageY());
            if (Math.abs(x-bx)>gap || ax-bx<3*gap || x<3*gap || ax+2*gap>=w || base<7*gap
                    || by-base<4*gap || by+4*gap>=h) continue;
            int top=ink.line(x,base-ink.d(4)), low=ink.line(x,base);
            if (top<0 || low-top<3.65*gap || low-top>4.35*gap) continue;
            if (!ink.stem(x,top+ink.d(.9f),low+ink.d(.95f)) || !ink.stem(bx,by,by+ink.d(1.92f))) continue;
            int rules=0, prior=-1;
            for (int u=ax-ink.d(.5f);u<=ax+ink.d(1.9f);u++) if (ink.vertical(u,top,by)>.8*(by-top)) {
                if (prior<0 || u-prior>.32*gap) rules++;
                prior=u;
            }
            if (rules<2) continue;
            var holes=ink.holes(x,low,top);
            if (holes.size()<2 || holes.size()>4) continue;
            var edited=new ArrayList<ScoreNoteEvent>();
            var owners=new ArrayList<Integer>();
            for (int i=0;i<notes.size();i++) {
                if (i==alias) continue;
                if (i==upper) {
                    for (int step:holes) {
                        float y=(low-(low-top)*step/8f)/h;
                        edited.add(new ScoreNoteEvent(m,lead.positionInMeasure(),step,0,2,y,false,0,0,
                                ScoreNoteEvent.ACCIDENTAL_FROM_KEY,2).withStemDirection(1).withClef(lead.clefBottomDiatonic()));
                        owners.add(-1);
                    }
                } else {
                    edited.add(i==lower ? bass.withPositionInMeasure(lead.positionInMeasure()).withBeamAndStem(0,1,2) : notes.get(i));
                    owners.add(i);
                }
            }
            return score.withNotes(edited,owners).withClockContextSource(facts.afterNoteInsertions(owners));
        }
        return score;
    }
}
