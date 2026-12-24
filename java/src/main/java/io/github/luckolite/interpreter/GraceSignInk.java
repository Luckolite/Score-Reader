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
        if (staffs.size()<2 || staffs.size()>12 || page.notes().size()>1024 || labels==null || gray==null
                || w<1 || h<1 || labels.length!=(long)w*h || gray.length!=labels.length) return page;
        if (staffs.size()==2) page=ledgerTurns(page,gray,w,h,staffs.get(1).gap());
        var notes = page.notes();
        if (notes.stream().noneMatch(ScoreNoteTiming::grace)) return page;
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
        var restore = new BitSet();
        var partial = new ArrayList<List<Integer>>();
        if (!turns.isEmpty()) for (var row:rows.values()) {
            for (int i=2;i+5<row.size();i++) {
                var n=notes.get(row.get(i));
                if (ScoreNoteTiming.grace(n) || !ScoreNoteTiming.grace(notes.get(row.get(i+3)))
                        || !ScoreNoteTiming.grace(notes.get(row.get(i+4)))) continue;
                var bar=page.measures().get(n.measureIndex());
                if (!turn(notes,row,i,staffs.get(n.staffIndex()).gap(),w*(bar.right()-bar.left()))
                        || !repeatedTurn(page,row,i,turns)) continue;
                partial.add(row.subList(i,i+5));
                for (int j=i;j<i+5;j++) restore.set(row.get(j));
                break;
            }
        }
        turns.addAll(partial);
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
        if (removed.isEmpty() && sharp.isEmpty() && restore.isEmpty())
            return compact(page,gray,w,h,staffs,rows.values());
        var fixed=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        for (int i=0;i<notes.size();i++) if (!removed.get(i)) {
            var n=notes.get(i);
            if (restore.get(i)) n=n.withArticulations(n.articulations() | NoteOrnament.GRACE);
            fixed.add(sharp.get(i)?n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP):n);
            owners.add(i);
        }
        return page.withNotes(fixed,owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(removed));
    }

    // A clipped grace beam can leave only the final small heads marked.
    // Require a complete matching turn elsewhere and a full bar without the ornament.
    private static boolean repeatedTurn(ScorePageInterpretation page, List<Integer> row, int first,
            List<List<Integer>> examples) {
        if (first < 2 || examples.isEmpty() || examples.size() > 24 || page.meterChanges().size()!=1
                || page.meterChanges().get(0).measureIndex()!=0 || page.meterChanges().get(0).quarterBeats()!=4)
            return false;
        var notes=page.notes();
        var start=notes.get(row.get(first));
        var tie=notes.get(row.get(first-1));
        int m=start.measureIndex();
        var bar=page.measures().get(m);
        if (!tie.tiedFromPrevious() || tie.staffStep()!=start.staffStep() || m==0 && page.openingPickup()
                || bar.cadenceQuarterBeats()!=0) return false;
        for (var rest:page.rests()) if (rest.measureIndex()==m && rest.staffIndex()==start.staffIndex()) return false;
        double beats=0;
        for (int i=0;i<row.size();i++) {
            var n=notes.get(row.get(i));
            if (n.tupletDivisor()!=1 || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0
                    || n.crossStaffBeam() || n.kind()!=ScoreNoteEvent.Kind.PITCHED) return false;
            if (i<first || i>=first+5) {
                if (ScoreNoteTiming.grace(n)) return false;
                beats+=ScoreNoteTiming.writtenDurationBeats(n);
            } else if (n.augmentationDots()!=0 || n.stemDirection()<0 || page.clockContextSource().ownsNote(row.get(i))
                    || !ScoreNoteTiming.grace(n) && (n.stemDirection()==0 || n.articulations()!=0))
                return false;
        }
        if (beats!=4) return false;
        sources: for (var example:examples) {
            int other=notes.get(example.get(0)).measureIndex();
            if (other==m) continue;
            var ref=page.measures().get(other);
            for (int i=1;i<5;i++) {
                double dx=(notes.get(row.get(first+i)).positionInMeasure()
                        - notes.get(row.get(first+i-1)).positionInMeasure())*(bar.right()-bar.left());
                double gap=(notes.get(example.get(i)).positionInMeasure()
                        - notes.get(example.get(i-1)).positionInMeasure())*(ref.right()-ref.left());
                if (Math.abs(dx-gap)>.18*gap) continue sources;
            }
            return true;
        }
        return false;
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
    // A compact beam can keep its last grace mark when the preceding stems
    // lose theirs. Require every short shaft to reach the same isolated rail.
    private static ScorePageInterpretation compact(ScorePageInterpretation page,byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs,java.util.Collection<List<Integer>> rows) {
        if (staffs.size()<3 || page.meterChanges().size()!=1 || page.meterChanges().get(0).measureIndex()!=0
                || page.meterChanges().get(0).quarterBeats()!=4)
            return page;
        var notes = page.notes();
        lanes: for (var row:rows) {
            if (row.size()<7 || row.size()>24) continue;
            int tail = row.size()-1;
            var end = notes.get(row.get(tail));
            if (end.measureIndex()==0 && page.openingPickup() || end.crossStaffBeam() || end.tupletDivisor()!=1
                    || end.kind()!=ScoreNoteEvent.Kind.PITCHED || end.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                    || end.leadingRestBeats()!=0 || end.followingRestBeats()!=0 || end.stemDirection()!=0 || end.beamCount()!=2 || end.tiedFromPrevious()
                    || end.articulations()!=0 || end.boundaryTies()!=0 || end.augmentationDots()!=0
                    || end.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || page.clockContextSource().ownsNote(row.get(tail))) continue;
            var shortNote = notes.get(row.get(tail-1));
            var dotted = notes.get(row.get(tail-2));
            var grace = notes.get(row.get(tail-3));
            if (shortNote.tupletDivisor()!=1 || dotted.tupletDivisor()!=1 || shortNote.crossStaffBeam()
                    || dotted.crossStaffBeam() || ScoreNoteTiming.grace(shortNote) || ScoreNoteTiming.grace(dotted)
                    || shortNote.stemDirection()!=1 || shortNote.beamCount()!=2 || shortNote.augmentationDots()!=0
                    || dotted.stemDirection()!=1 || dotted.beamCount()!=1 || dotted.augmentationDots()!=1
                    || !ScoreNoteTiming.grace(grace) || grace.beamCount()!=1) continue;
            var bar = page.measures().get(end.measureIndex());
            if (bar.cadenceQuarterBeats()!=0) continue;
            int r = Math.round(staffs.get(end.staffIndex()).gap());
            float span = (bar.right()-bar.left())*w;
            if (r<10 || r>24 || Math.abs(end.positionInMeasure()-shortNote.positionInMeasure())*span>.7f*r)
                continue;
            int x = Math.round(bar.left()*w+end.positionInMeasure()*span);
            int y = Math.round(end.pageY()*h), sy = Math.round(shortNote.pageY()*h);
            if (sy-y<2.5f*r || sy-y>4.5f*r || y<2*r || sy+r>=h || x<2*r || x+2*r>=w
                    || !hook(g,w,x,y,sy,r)) continue;
            int first = tail-3;
            while (first>0 && notes.get(row.get(first-1)).beamCount()==1) first--;
            if (tail-3-first<2 || tail-3-first>7) continue;
            double beats=0;
            for (int k=0;k<first;k++) {
                var p=notes.get(row.get(k));
                if (p.tupletDivisor()!=1 || p.stemDirection()==0 || p.followingRestBeats()!=0
                        || p.leadingRestBeats()!=0 || ScoreNoteTiming.grace(p)) continue lanes;
                beats+=ScoreNoteTiming.writtenDurationBeats(p);
            }
            if (beats!=3) continue;
            int len=tail-2-first;
            int[] xs=new int[len], ys=new int[len];
            for (int j=0;j<len;j++) {
                int id=row.get(first+j);
                var n=notes.get(id);
                if (n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                        || n.stemDirection()<0 || n.tiedFromPrevious() || n.boundaryTies()!=0 || n.augmentationDots()!=0
                        || n.tupletDivisor()!=1 || n.crossStaffBeam() || page.clockContextSource().ownsNote(id)
                        || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0) continue lanes;
                xs[j]=Math.round(bar.left()*w+n.positionInMeasure()*span);
                ys[j]=Math.round(n.pageY()*h);
            }
            if (!rail(g,w,h,xs,ys,r)) continue;
            var fixed = new ArrayList<>(notes);
            for (int j=0;j<len;j++) {
                int id=row.get(first+j);
                var n=notes.get(id);
                fixed.set(id,n.withStemDirection(1).withArticulations(n.articulations()|NoteOrnament.GRACE));
            }
            var drop=new BitSet();
            drop.set(row.get(tail));
            fixed.remove((int)row.get(tail));
            return page.withNotes(fixed,java.util.stream.IntStream.range(0,notes.size()).filter(i->!drop.get(i)).boxed().toList())
                    .withClockContextSource(page.clockContextSource().withoutUnownedNotes(drop));
        }
        return page;
    }

    static boolean hook(byte[] g,int w,int x,int y,int end,int r) {
        for (int u=x-r/4;u<=x+r/4;u++) {
            int solid=0, arm=0, clear=0;
            for (int v=y;v<end;v++) if ((g[v*w+u]&255)<165) solid++;
            for (int v=y-r/2;v<=y+r/2;v++) {
                if ((g[v*w+u-r/2]&255)<165) arm++;
                if ((g[v*w+u+r/2]&255)>=165) clear++;
            }
            if (solid>=.95f*(end-y) && arm>=.45f*r && clear>=.65f*r) return true;
        }
        return false;
    }

    static boolean rail(byte[] g,int w,int h,int[] xs,int[] ys,int r) {
        int left=xs[0]+r/3, right=xs[xs.length-1]+r/3;
        if (left<2*r || right+2*r>=w || right-left<3*r || right-left>16*r) return false;
        for (int j=0;j<xs.length;j++)
            if (xs[j]<2*r || xs[j]+2*r>=w || ys[j]<4*r || ys[j]>=h || j>0 && xs[j]-xs[j-1]<r) return false;
        int rows=0;
        axes: for (int v=ys[0]-3*r;v<ys[0]-r;v++) {
            int count=0;
            for (int x=left;x<=right;x++) if ((g[v*w+x]&255)<165) count++;
            if (count<.96f*(right-left) || (g[v*w+left-r]&255)<165 || (g[v*w+right+r]&255)<165) continue;
            for (int j=0;j<xs.length;j++) {
                if (ys[j]-v<1.35f*r || ys[j]-v>3*r) continue axes;
                int best=0;
                for (int x=xs[j]+r/5;x<=xs[j]+r/2;x++) {
                    int hits=0;
                    for (int y=v;y<ys[j];y++) if ((g[y*w+x]&255)<165) hits++;
                    best=Math.max(hits,best);
                }
                if (best<.94f*(ys[j]-v)) continue axes;
            }
            if (++rows>=.19f*r) return true;
        }
        return false;
    }
    private record Turn(int index, ScoreNoteEvent first) {}

    private static ScorePageInterpretation ledgerTurns(ScorePageInterpretation page, byte[] gray,
            int width, int height, float gap) {
        var notes=page.notes();
        var turns=new ArrayList<Turn>();
        for(int i=0; i<notes.size(); i++) {
            var n=notes.get(i);
            if (n.staffCount()!=2 || n.staffIndex()!=1 || n.staffStep()<0 || n.staffStep()>3
                    || n.stemDirection()!=-1 || n.beamCount()!=2 || n.articulations()!=0
                    || n.tupletDivisor()!=1 || n.augmentationDots()!=0 || n.tiedFromPrevious()
                    || n.boundaryTies()!=0 || n.crossStaffBeam() || n.octaveShift()!=0
                    || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                    || n.measureIndex()<0 || n.measureIndex()>=page.measures().size()
                    || page.clockContextSource().ownsNote(i)) continue;
            var bar=page.measures().get(n.measureIndex());
            float span=(bar.right()-bar.left())*width;
            if (span<12*gap) continue;
            int x=Math.round(bar.left()*width+span*n.positionInMeasure());
            int y=Math.round(n.pageY()*height);
            int cx=smallOctave(gray,width,height,x,y,gap);
            if(cx<0 || cx<bar.left()*width) continue;
            boolean principal=false, conflict=false;
            for (var p:notes) {
                if (p==n || p.measureIndex()!=n.measureIndex() || p.staffIndex()!=1) continue;
                float dx=(p.positionInMeasure()-n.positionInMeasure())*span/gap;
                if (dx < (cx-x)/gap-.45f || dx>2.3f) continue;
                if (dx<1.25f) conflict=true;
                else if (p.staffStep()==n.staffStep()-7 && p.stemDirection()==-1
                        && p.beamCount()==1 && !ScoreNoteTiming.grace(p)
                        && p.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && Math.abs((p.pageY()-n.pageY())*height/gap-3.5f)<.3f) principal=true;
            }
            if (principal && !conflict)
                turns.add(new Turn(i,new ScoreNoteEvent(n.measureIndex(),(cx-bar.left()*width)/span,
                        n.staffStep()-7,1,2,(y+3.48f*gap)/height,false,0,2,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withClef(n.clefBottomDiatonic())
                        .withStemDirection(-1).withArticulations(NoteOrnament.GRACE)));
        }
        if(turns.size()<2) return page;
        var fixed=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        var changed=new java.util.HashSet<Integer>();
        for(int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            for (var turn:turns) if(turn.index()==i && turns.stream().anyMatch(t ->
                    t.first().measureIndex()!=turn.first().measureIndex()
                    && t.first().staffStep()==turn.first().staffStep()
                    && Math.abs(t.first().positionInMeasure()-turn.first().positionInMeasure())<.05f)) {
                fixed.add(turn.first());
                owners.add(-1);
                n=n.withArticulations(NoteOrnament.GRACE);
                changed.add(i);
            }
            fixed.add(n);
            owners.add(i);
        }
        if(changed.isEmpty())return page;
        var clock=page.clockContextSource().withoutNoteObservations(changed);
        return page.withNotes(fixed,owners).withClockContextSource(clock.afterNoteInsertions(owners));
    }
    // Reduced downstem octave turns have a short double beam below the
    // ledger lines. Locate its left stem and the small head attached to it.
    static int smallOctave(byte[] g, int w, int h, int x, int y, float gap) {
        if (!(gap >= 12 && gap <= 30) || x < 3*gap || x+gap >= w || y < gap || y+6.5f*gap >= h) return -1;
        int cy = Math.round(y+3.48f*gap);
        for (int u = x-Math.round(2.3f*gap); u <= x-1.5f*gap; u++) {
            int stem=0;
            for (int j=0; j<17; j++) {
                int p = Math.round(cy+(.3f+.08f*j)*gap)*w+u;
                if ((g[p]&255)<155 || (g[p+1]&255)<155) stem++;
            }
            if (stem < 14) {
                // A worn fine stem can survive only at the beam junction.
                int joined=0;
                for(int j=0; j<15; j++) {
                    int p=(cy+Math.round((1.45f+.06f*j)*gap))*w+u;
                    if ((g[p]&255)<155 || (g[p+1]&255)<155) joined++;
                }
                if (joined<13) continue;
            }
            int cx = u+Math.round(.29f*gap);
            int dark=0, rim=0;
            for (int j=-2; j<=2; j++) {
                int offset = Math.round(.07f*j*gap);
                if ((g[cy*w+cx+offset]&255)<155) dark++;
                if ((g[(cy+offset)*w+cx]&255)<155) dark++;
                if ((g[(cy+offset)*w+cx+Math.round(.47f*gap)]&255)<155) rim++;
                if ((g[(cy+offset)*w+cx-Math.round(.47f*gap)]&255)<155) rim++;
            }
            if (dark < 9 || rim > 2) continue;
            int paired=0;
            for (int j=0; j<7; j++) {
                int col=u+Math.round((.48f+.14f*j)*gap), first=0, second=0;
                boolean white=false;
                for(int v=cy+Math.round(.68f*gap);v<cy+2.8f*gap;v++) {
                    if ((g[v*w+col]&255) < 155) {
                        if (white) second++; else first++;
                    } else if (second>0) break;
                    else if (first>0) white=true;
                }
                if (first>=.24f*gap && first<=.56f*gap && second>=.24f*gap && second<=.56f*gap) paired++;
            }
            if (paired >= 6) return cx;
        }
        return -1;
    }
}
