// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** A single filled head can receive two pitch labels near an intervening staff rule. */
final class SplitDyadHeads {
    private SplitDyadHeads() {}

    static List<ScoreNoteEvent> apply(List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            List<PlayingTechniqueDetector.Staff> rows, byte[] labels, byte[] ink, int w, int h) {
        if (rows == null || rows.size()!=2 || notes.size()>512 || notes.size()<7 || labels==null || ink==null
                || w<1 || h<1 || labels.length!=(long)w*h || ink.length!=labels.length) return notes;
        for (int i=0; i<notes.size(); i++) {
            var a=notes.get(i);
            if (!eligible(a) || a.stemDirection()!=1 || a.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || a.measureIndex()<0 || a.measureIndex()>=bars.size()) continue;
            var bar=bars.get(a.measureIndex());
            float gap=rows.get(a.staffIndex()).gap(), span=(bar.right()-bar.left())*w;
            if (!(gap>=10 && gap<=32 && span>8*gap)) continue;
            for (int j=i+1; j<notes.size(); j++) {
                var b=notes.get(j);
                if (b.measureIndex()!=a.measureIndex() || (b.positionInMeasure()-a.positionInMeasure())*span>gap*.35f) break;
                if (!eligible(b) || b.staffIndex()!=a.staffIndex() || b.clefBottomDiatonic()!=a.clefBottomDiatonic()
                        || b.stemDirection()!=1 || b.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || Math.abs(b.staffStep()-a.staffStep())!=2) continue;
                float dy=Math.abs(a.pageY()-b.pageY())*h;
                if (dy<.45f*gap || dy>.78f*gap) continue;
                int step=(a.staffStep()+b.staffStep())/2;
                float x=(a.positionInMeasure()+b.positionInMeasure())*.5f;
                float y=(a.pageY()+b.pageY())*.5f;
                ScoreNoteEvent left=null,right=null;
                for (var peer:notes) {
                    if (peer.measureIndex()!=a.measureIndex() || peer.staffIndex()!=a.staffIndex()
                            || !eligible(peer) || peer.stemDirection()!=1 || peer.staffStep()!=step) continue;
                    float d=(peer.positionInMeasure()-x)*span/gap;
                    if (d>-3.5f && d<-1.6f) left=peer;
                    if (d>1.6f && d<3.5f) right=peer;
                }
                if (left==null || right==null || left.writtenAccidental()!=right.writtenAccidental()
                        || Math.abs(left.positionInMeasure()+right.positionInMeasure()-2*x)*span>.45f*gap
                        || Math.abs(left.pageY()+right.pageY()-2*y)*h>.35f*gap) continue;
                int anchor=lower(notes, a, step, x, gap, span);
                if (anchor==Integer.MIN_VALUE || anchor!=lower(notes,a,step,left.positionInMeasure(),gap,span)
                        || anchor!=lower(notes,a,step,right.positionInMeasure(),gap,span)) continue;
                int xx=Math.round(bar.left()*w+x*span), yy=Math.round(y*h);
                if (xx<gap || xx+gap>=w || yy<gap || yy+gap>=h) continue;
                int core=0, outer=0;
                for (int u=-4;u<=4;u++) for (int v=-4;v<=4;v++) {
                    int k=Math.round(yy+v*gap*.1f)*w+Math.round(xx+u*gap*.1f);
                    if (labels[k]==OmrMeasurePostProcessor.NOTEHEAD && (ink[k]&255)<150) core++;

                }
                for(int sign:new int[]{-1,1}) for(int u=-4;u<=4;u++)
                    if (labels[Math.round(yy+sign*.82f*gap)*w+Math.round(xx+u*gap*.1f)]==OmrMeasurePostProcessor.NOTEHEAD) outer++;
                if (core<69 || outer>4) continue;
                var result=new ArrayList<>(notes);
                var head=new ScoreNoteEvent(a.measureIndex(),x,step,a.staffIndex(),2,y,false,0,2,left.writtenAccidental(),0)
                        .withClef(a.clefBottomDiatonic()).withStemDirection(1);
                result.set(i,head);
                result.remove(j);
                return List.copyOf(result);
            }
        }
        return notes;
    }

    private static int lower(List<ScoreNoteEvent> notes, ScoreNoteEvent a, int step,float pos,float gap,float span) {
        int value=Integer.MIN_VALUE;
        for(var p:notes) {
            if (p.measureIndex()!=a.measureIndex() || p.staffIndex()!=a.staffIndex()
                    || p.staffStep()>step-3 || Math.abs(p.positionInMeasure()-pos)*span>.35f*gap) continue;
            if (value!=Integer.MIN_VALUE || !eligible(p) || p.stemDirection()<0) return Integer.MIN_VALUE;
            value=p.staffStep();
        }
        return value;
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return n.staffCount()==2 && n.staffIndex()>=0 && n.staffIndex()<=1
                && n.kind()==ScoreNoteEvent.Kind.PITCHED && n.visualSize()==ScoreNoteEvent.VisualSize.FULL
                && n.beamCount()==2 && n.augmentationDots()==0 && !n.crossStaffBeam() && n.tupletDivisor()==1
                && n.leadingRestBeats()==0 && n.followingRestBeats()==0 && n.articulations()==0
                && !n.compactOpening() && n.harmonicSemitones()==0 && n.openStringTouch()==null && n.boundaryTies()==0 && !n.tiedFromPrevious() && n.octaveShift()==0;
    }
}
