// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;

/** Check small accidentals against the same interval pattern in another printed turn. */
final class GraceSignInk {
    private GraceSignInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] labels, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size()<2 || staffs.size()>12 || notes.size()>1024 || labels==null || gray==null
                || w<1 || h<1 || labels.length!=(long)w*h || gray.length!=labels.length
                || notes.stream().noneMatch(ScoreNoteTiming::grace)) return page;
        record Part(int measure,int staff) {}
        var rows = new HashMap<Part,List<Integer>>();
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.staffCount()!=staffs.size() || n.staffIndex()<0 || n.staffIndex()>=staffs.size()
                    || n.measureIndex()<0 || n.measureIndex()>=page.measures().size()) return page;
            rows.computeIfAbsent(new Part(n.measureIndex(),n.staffIndex()), k->new ArrayList<>()).add(i);
        }
        var removed=new BitSet();
        var sharp=new BitSet();
        var turns=new ArrayList<List<Integer>>();
        for (var row:rows.values()) {
            row.sort(java.util.Comparator.comparingDouble(i->notes.get(i).positionInMeasure()));
            for (int i=0;i<row.size();) {
                if (!ScoreNoteTiming.grace(notes.get(row.get(i)))) {i++; continue;}
                int start=i;
                while (i<row.size() && ScoreNoteTiming.grace(notes.get(row.get(i)))) i++;
                if (i==row.size()) break;
                int id=row.get(start);
                var n=notes.get(id);
                var p=notes.get(row.get(i));
                var bar=page.measures().get(n.measureIndex());
                float gap=staffs.get(n.staffIndex()).gap(), span=w*(bar.right()-bar.left());
                if (!(gap>=10 && gap<=32 && span>6*gap)) continue;
                if (i-start==5 && turn(notes,row,start,gap,span)) turns.add(row.subList(start,i));
                if (i-start!=1 || n.stemDirection()!=0 || n.beamCount()!=1 || n.tiedFromPrevious()
                        || n.boundaryTies()!=0 || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || page.clockContextSource().ownsNote(id) || p.stemDirection()==0
                        || p.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_SHARP
                        || Math.abs(n.staffStep()-p.staffStep())>1) continue;
                float distance=(p.positionInMeasure()-n.positionInMeasure())*span;
                if (distance>=gap && distance<=1.8f*gap && sign(labels,gray,w,h,
                        Math.round(bar.left()*w+n.positionInMeasure()*span),Math.round(p.pageY()*h),gap,true))
                    removed.set(id);
            }
        }
        if (turns.size() <= 24) for (var run:turns) {
            int id=run.get(3);
            var n=notes.get(id);
            if (page.clockContextSource().ownsNote(id) || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FLAT) continue;
            var bar=page.measures().get(n.measureIndex());
            float gap=staffs.get(n.staffIndex()).gap();
            int x=Math.round(w*(bar.left()+(bar.right()-bar.left())*n.positionInMeasure()));
            int y=Math.round(h*n.pageY());
            for (var other:turns) {
                var exemplar=notes.get(other.get(3));
                if (exemplar.measureIndex()==n.measureIndex()
                        || exemplar.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_SHARP) continue;
                float size=staffs.get(exemplar.staffIndex()).gap();
                var source=page.measures().get(exemplar.measureIndex());
                int sx=Math.round(w*(source.left()+(source.right()-source.left())*exemplar.positionInMeasure())-size);
                int sy=Math.round(h*exemplar.pageY());
                int cx=x-Math.round(gap);
                if (Math.abs(gap-size)>.1f*gap || !sign(labels,gray,w,h,cx,y,gap,false)
                        || !sign(labels,gray,w,h,sx,sy,size,false)
                        || new EnsembleRestInk.Raster(gray,w,h).flat(cx,y,gap)) continue;
                // An explicit flat needs stronger evidence than an unassigned sign.
                if (n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FLAT
                        && !solidCore(gray,w,cx,y,gap)) continue;
                if (sameGlyph(gray,w,h,cx,y,sx,sy,gap)) {
                    sharp.set(id);
                    break;
                }
            }
        }
        if (removed.isEmpty() && sharp.isEmpty()) return page;
        var fixed=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        for (int i=0;i<notes.size();i++) if (!removed.get(i)) {
            var n=notes.get(i);
            fixed.add(sharp.get(i)?n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP):n);
            owners.add(i);
        }
        return page.withNotes(fixed,owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(removed));
    }

    private static boolean turn(List<ScoreNoteEvent> notes,List<Integer> row,int start,float gap,float span) {
        var first=notes.get(row.get(start));
        float prev=0;
        for (int j=0;j<5;j++) {
            var n=notes.get(row.get(start+j));
            if (n.staffStep()-first.staffStep()!=(j==1?1:j==3?-1:0) || n.beamCount()!=1
                    || n.tiedFromPrevious() || n.boundaryTies()!=0 || n.crossStaffBeam()
                    || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.clefBottomDiatonic()!=first.clefBottomDiatonic())
                return false;
            float dx=(n.positionInMeasure()-prev)*span;
            if (j>0 && (dx<gap || dx>3*gap) || j==3 && dx<1.9f*gap) return false;
            prev=n.positionInMeasure();
        }
        return true;
    }

    private static boolean solidCore(byte[] g,int w,int x,int y,float gap) {
        int r=Math.round(.14f*gap);
        for (int v=y-r;v<=y+r;v++) for (int u=x-r;u<=x+r;u++)
            if ((g[v*w+u]&255)>=155) return false;
        return true;
    }

    private static boolean sameGlyph(byte[] g,int w,int h,int x,int y,int u,int v,float gap) {
        int r=Math.round(.5f*gap), t=Math.round(.75f*gap), d=Math.round(.2f*gap);
        if (Math.min(x,u)<r+d || Math.max(x,u)+r+d>=w
                || Math.min(y,v)<t+d || Math.max(y,v)+t+d>=h) return false;
        int limit=(int)(.22f*(2*r+1)*(2*t+1));
        for (int dx=-d;dx<=d;dx++) for (int dy=-d;dy<=d;dy++) {
            int errors=0;
            for (int j=-t;j<=t && errors<=limit;j++) for (int i=-r;i<=r;i++)
                if (((g[(y+j+dy)*w+x+i+dx]&255)<155)!=((g[(v+j)*w+u+i]&255)<155)) errors++;
            if (errors<=limit) return true;
        }
        return false;
    }

    static boolean sign(byte[] labels,byte[] gray,int w,int h,int x,int y,float gap,boolean full) {
        int r=Math.round(.54f*gap), height=Math.round((full?1.25f:.72f)*gap);
        if (x-r<0 || x+r>=w || y-height<0 || y+height>=h) return false;
        int signs=0, uprights=0;
        for (int u=x-r;u<=x+r;u++) {
            int hits=0;
            for (int v=y-height;v<=y+height;v++) {
                int p=v*w+u;
                if (labels[p]==OmrMeasurePostProcessor.CLEF_OR_KEY) signs++;
                if ((gray[p]&255)<155) hits++;
            }
            if (hits>=1.5f*height) uprights++;
        }
        return signs>=(full?.5f:.14f)*gap*gap && uprights>=.32f*gap;
    }
}
