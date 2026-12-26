// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Distinguish ensemble rests, flag gaps and off-staff script from pitched ink. */
final class UnsupportedStaffMarks {
    private UnsupportedStaffMarks() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page,byte[] labels,byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes=page.notes();
        if (staffs.size()<3 || notes.size()>1024 || labels==null || g==null
                || w<1 || h<1 || g.length!=(long)w*h || labels.length!=g.length) return page;
        var drop=new BitSet();
        var rests=new ArrayList<>(page.rests());
        var raster=new EnsembleRestInk.Raster(g,w,h);
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.tiedFromPrevious() || n.boundaryTies()!=0 || n.augmentationDots()!=0
                    || n.articulations()!=0 || n.tupletDivisor()!=1 || n.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || page.clockContextSource().ownsNote(i)) continue;
            var bar=page.measures().get(n.measureIndex());
            float width = (bar.right()-bar.left())*w;
            int x = Math.round(bar.left()*w + n.positionInMeasure()*width), y = Math.round(n.pageY()*h);
            if (descendingLoop(n, staffs, g, w, h, x, y)) {
                drop.set(i);
                continue;
            }
            if (staffs.size()>8 || n.staffCount()!=staffs.size()) continue;
            var staff=staffs.get(n.staffIndex());
            float gap=staff.gap();
            if (!(gap>=12 && gap<=30 && width>6*gap)) continue;
            if (n.stemDirection() == 0 && n.beamCount() == 0
                    && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && (n.unbeamedDurationBeats() == 1 || n.unbeamedDurationBeats() == 4)
                    && outsideRun(notes, n, g, w, h, x, y, gap, width)) {
                drop.set(i);
                continue;
            }
            if (x<gap || y<gap || x+gap>=w || y+gap>=h) continue;
            if (n.stemDirection() == 0 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                    && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && n.staffIndex() == 0 && n.staffStep() > 8 && n.staffStep() <= 11
                    && notes.stream().noneMatch(p -> p != n && p.staffIndex() == 0 && p.measureIndex() == n.measureIndex())
                    && rests.stream().noneMatch(p -> p.staffIndex() == 0 && p.measureIndex() == n.measureIndex())
                    && descender(labels, x, y, w, gap)) {
                int middle = Math.round(.5f * (staff.top() + staff.bottom()));
                for (var rest : page.rests()) {
                    if (!rest.isFullMeasure() || rest.measureIndex() != n.measureIndex() || rest.staffIndex() == 0)
                        continue;
                    int center = Math.round(bar.left() * w + rest.positionInMeasure() * width);
                    int block = raster.whole(center, middle, gap);
                    if (block < 0 || Math.abs(block - center) > .7f * gap
                            || block < bar.left()*w + gap || block > bar.right()*w - gap) continue;
                    rests.add(ScoreRestEvent.fullMeasure(n.measureIndex(), (block - bar.left()*w) / width,
                            (middle - .7f*gap) / h, .6f*gap / h, 0, n.staffCount()));
                    drop.set(i);
                    break;
                }
            }
            if (n.stemDirection()==0 && n.beamCount()==0 && n.unbeamedDurationBeats()==1
                    && n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY && n.staffStep()>=4 && n.staffStep()<=6
                    && Math.abs(n.positionInMeasure()-.5f)*width<gap
                    && notes.stream().noneMatch(p -> p!=n && p.staffIndex()==n.staffIndex() && p.measureIndex()==n.measureIndex())
                    && rests.stream().noneMatch(p -> p.staffIndex()==n.staffIndex() && p.measureIndex()==n.measureIndex())) {
                int center=Math.round(.5f*(bar.left()+bar.right())*w);
                int middle=Math.round(.5f*(staff.top()+staff.bottom()));
                int block=raster.whole(center,middle,gap);
                if (block>=0 && Math.abs(block-x)<=.8f*gap && Math.abs(block-center)<gap) {
                    rests.add(ScoreRestEvent.fullMeasure(n.measureIndex(),(block-bar.left()*w)/width,n.pageY(),
                            .6f*gap/h,n.staffIndex(),n.staffCount()));
                    drop.set(i);
                }
            }
            if (n.stemDirection()==-1 && n.beamCount()==1 && n.followingRestBeats()>0 && flag(labels,g,w,x,y,gap)
                    && notes.stream().anyMatch(p -> p.measureIndex()==n.measureIndex() && p.staffIndex()==n.staffIndex()
                            && p.stemDirection()==-1 && p.beamCount()==1 && p.staffStep()==n.staffStep()+2
                            && p.followingRestBeats()==n.followingRestBeats()
                            && Math.abs(n.positionInMeasure()-p.positionInMeasure())*width<.30f*gap)) drop.set(i);
        }
        if (drop.isEmpty()) return page;
        var fixed=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        for (int i=0;i<notes.size();i++) if (!drop.get(i)) {
            owners.add(i);
            fixed.add(notes.get(i));
        }
        return page.withNotes(fixed,owners).withRests(rests).withClockContextSource(
                page.clockContextSource().withoutUnownedNotes(drop).withRestCount(rests.size()));
    }

    // A word above the top part or a dynamic below the bass may resemble a
    // head. Require a missing ledger rule and a separate, continuous run of
    // regular beamed attacks spanning the entire bar.
    static boolean outsideRun(List<ScoreNoteEvent> notes, ScoreNoteEvent mark,
            byte[] g, int w, int h, int x, int y, float gap, float span) {
        int step = mark.staffStep();
        boolean above = mark.staffIndex() == 0 && step >= 10;
        boolean below = mark.staffIndex() == mark.staffCount()-1 && step <= -2;
        if (!above && !below || (step & 1) != 0 || y < 0 || y >= h
                || mark.leadingRestBeats() != 0 || mark.followingRestBeats() != 0) return false;
        int lines = (above ? step-8 : -step)/2;
        if (lines > 4) return false;
        int ledger = Math.round(y + (above ? 1 : -1)*(lines-1)*gap);
        int r = Math.round(.9f*gap), d = Math.round(.2f*gap);
        if (ledger < d || ledger+d >= h || x < r || x+r >= w) return false;
        for (int row = ledger-d; row <= ledger+d; row++) {
            int hits = 0;
            for (int u = x-r; u <= x+r; u++) if ((g[row*w+u]&255) < 165) hits++;
            if (hits >= 1.48f*gap) return false;
        }
        float last = -1, shortest = Float.MAX_VALUE, longest = 0;
        int count = 0;
        for (var p : notes) {
            if (p == mark || p.measureIndex() != mark.measureIndex() || p.staffIndex() != mark.staffIndex()) continue;
            if (p.staffCount() != mark.staffCount() || p.beamCount() < 1 || p.beamCount() > 2
                    || p.stemDirection() == 0 || p.augmentationDots() != 0 || p.crossStaffBeam()
                    || p.tupletDivisor() != 1 || p.kind() != ScoreNoteEvent.Kind.PITCHED
                    || p.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(p)) return false;
            float at = p.positionInMeasure();
            if (Math.abs(at-mark.positionInMeasure())*span < gap && Math.abs(p.staffStep()-step) < 3)
                return false;
            if (count == 0 && at > .18f) return false;
            if (count > 0) {
                float dx = (at-last)*span;
                shortest = Math.min(shortest,dx);
                longest = Math.max(longest,dx);
            }
            count++;
            last = at;
        }
        return count >= 6 && last >= .84f && shortest >= 1.5f*gap && longest <= shortest*1.65f;
    }

    // A hanging letter can touch the top staff. Require a row of
    // symbols on both sides above a small, incomplete notehead mask.
    private static boolean descender(byte[] labels, int x, int y, int w, float gap) {
        int r = Math.round(gap);
        if (x < 3*r || x + 3*r >= w || y < 3*r) return false;
        int core = 0, left = 0, right = 0;
        for (int v = y - r/2; v <= y + r/2; v++)
            for (int u = x - r/2; u <= x + r/2; u++)
                if (labels[v*w+u] == OmrMeasurePostProcessor.NOTEHEAD) core++;
        if (core >= .38f * r * r) return false;
        for (int v = y - 3*r; v <= y - r; v++) {
            for (int u = r/2; u <= 3*r; u++) {
                if (labels[v*w+x-u] == OmrMeasurePostProcessor.SYMBOL) left++;
                if (labels[v*w+x+u] == OmrMeasurePostProcessor.SYMBOL) right++;
            }
        }
        return left > 1.6f*r*r && right > 1.6f*r*r;
    }

    private static boolean flag(byte[] labels,byte[] g,int w,int x,int y,float gap) {
        int core=Math.round(.17f*gap), side=Math.round(.47f*gap);
        int ink=0, hits=0;
        for (int v=y-core;v<=y+core;v++) {
            if ((g[v*w+x-side]&255)<165 && (g[v*w+x+side]&255)<165) hits++;
            for (int u=x-core;u<=x+core;u++) {
                if (labels[v*w+u]==OmrMeasurePostProcessor.NOTEHEAD) return false;
                if ((g[v*w+u]&255)<165) ink++;
            }
        }
        return hits>=core && ink<.15f*(2*core+1)*(2*core+1);
    }

    // Some handwritten marks below an inner staff have an open arch over a
    // descending loop. The model can label the arch as a hollow head. A real
    // ledger stroke or a closed head at the proposed pitch vetoes removal.
    private static boolean descendingLoop(ScoreNoteEvent note, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] gray, int width, int height, int x, int y) {
        if (note.staffCount() < 3 || note.staffCount() > 8 || note.staffIndex() + 1 >= note.staffCount()
                || note.staffStep() > -2 || note.staffStep() < -3 || note.stemDirection() != 0
                || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0 || note.crossStaffBeam()) return false;
        // A detached curl can acquire one or two beams from the next staff
        // when resized. It still needs the same isolated loop and no ledger.
        if (note.beamCount() == 0) {
            if (note.unbeamedDurationBeats() != 4 && note.unbeamedDurationBeats() != 2) return false;
        } else if (note.beamCount() > 2 || note.unbeamedDurationBeats() != 0) return false;
        // Page-wide staff lists can include unrelated systems or spare rails.
        float gap = 0;
        for (var staff : staffs) {
            if (staff.index() != note.staffIndex() || staff.count() != note.staffCount()) continue;
            float g = staff.gap();
            if (!(g >= 10 && g <= 30) || Math.abs(staff.bottom() - note.staffStep() * g / 2 - y) > .45f*g)
                continue;
            if (gap != 0) return false;
            gap = g;
        }
        if (!(gap > 0)) return false;
        int left = x - Math.round(1.65f*gap), top = y - Math.round(1.3f*gap);
        int w = Math.round(4.8f*gap), h = Math.round(4*gap);
        if (left < 0 || top < 0 || left + w > width || top + h > height) return false;
        int ledger = Math.round(y + (note.staffStep()+2)*gap/2);
        for (int v = ledger - Math.round(.2f*gap); v <= ledger + Math.round(.2f*gap); v++) {
            int radius = Math.round(gap);
            for (int u = 0; u <= radius; u++) {
                if ((gray[v*width+x-u]&255) >= 165 || (gray[v*width+x+u]&255) >= 165) break;
                if (u == radius) return false;
            }
        }
        int seed = -1;
        for (int v = y; v >= y - gap && seed < 0; v--)
            if ((gray[v*width+x]&255) < 165) seed = (v-top)*w+x-left;
        if (seed < 0) return false;
        // Isolate this one piece of ink so adjacent noteheads and text cannot
        // supply the enclosed loop. A stem or staff connection exits the box.
        var seen = new BitSet(w*h);
        int[] queue = new int[w*h];
        queue[0] = seed;
        seen.set(seed);
        int size = 1, leftmost = w, highest = h;
        for (int i = 0; i < size; i++) {
            int u = queue[i]%w, v = queue[i]/w;
            if (u == 0 || v == 0 || u == w-1 || v == h-1) return false;
            leftmost = Math.min(leftmost,u);
            highest = Math.min(highest,v);
            for (int row = v-1; row <= v+1; row++)
                for (int col = u-1; col <= u+1; col++) {
                    int pixel = row*w+col;
                    if (seen.get(pixel) || (gray[(row+top)*width+col+left]&255) >= 165) continue;
                    seen.set(pixel);
                    queue[size++] = pixel;
                }
        }
        if (size < .9f*gap*gap || size > 3.5f*gap*gap) return false;
        if (left + leftmost > x - .45f*gap || top + highest > y - .3f*gap) return false;
        // Trace white regions within that contour. Its untouched outer border
        // belongs to the background. Only the lower, offset loop may be closed.
        int[] steps = {-1,1,-w,w};
        boolean found = false;
        for (int start = seen.nextClearBit(0); start < w*h; start = seen.nextClearBit(start+1)) {
            seen.set(start);
            queue[0] = start;
            size = 1;
            int minX = w, maxX = 0, minY = h, maxY = 0;
            for (int i = 0; i < size; i++) {
                int u = queue[i]%w, v = queue[i]/w;
                minX = Math.min(minX,u); maxX = Math.max(maxX,u);
                minY = Math.min(minY,v); maxY = Math.max(maxY,v);
                for (int step : steps) {
                    if (step == -1 && u == 0 || step == 1 && u == w-1) continue;
                    int next = queue[i]+step;
                    if (next < 0 || next >= w*h || seen.get(next)) continue;
                    seen.set(next);
                    queue[size++] = next;
                }
            }
            if (minX == 0 || size < .04f*gap*gap) continue;
            float dx = left + (minX+maxX)*.5f - x, dy = top + (minY+maxY)*.5f - y;
            if (found || dx < .5f*gap || dx > 2.2f*gap || dy < .65f*gap || dy > 1.85f*gap
                    || size < .09f*gap*gap || size > .5f*gap*gap || maxY-minY < .28f*gap) return false;
            found = true;
        }
        return found;
    }

    // A dense ring or a crossing can produce two adjacent head masks.
    // Never merge on model geometry alone. Require original ink evidence
    // identifying both the surviving body and the unsupported second mask.
    static ScorePageInterpretation neighboringMasks(ScorePageInterpretation page,byte[] labels,byte[] gray,byte[] raw,
            int w,int h,List<PlayingTechniqueDetector.Staff> staffs) {
        var notes=page.notes();
        if (staffs==null || staffs.size()<3 || notes.size()>1024 || raw==gray || labels==null
                || raw==null || gray==null || raw.length!=(long)w*h || labels.length!=raw.length
                || gray.length!=raw.length) return page;
        int[] prior=new int[72];
        var drop=new BitSet();
        var half=new BitSet();
        BitSet claimed=null;
        for (int i=0;i<notes.size();i++) {
            var b=notes.get(i);
            if (b.staffCount()<3 || b.staffCount()>8 || b.staffIndex()<0 || b.staffIndex()>=b.staffCount()) continue;
            int lane=8*b.staffCount()+b.staffIndex();
            int j=prior[lane]-1;
            prior[lane]=i+1;
            if (j<0 || drop.get(j) || half.get(j) || b.measureIndex()<0 || b.measureIndex()>=page.measures().size() || b.beamCount()!=0 || b.unbeamedDurationBeats()!=1 || b.stemDirection()>0) continue;
            var a=notes.get(j);
            if (a.measureIndex()!=b.measureIndex() || a.beamCount()!=0 || a.stemDirection()!=0
                    || b.staffStep()<a.staffStep() || b.staffStep()>a.staffStep()+1
                    || !unclaimed(a) || !unclaimed(b) || page.clockContextSource().ownsNote(j)
                    || page.clockContextSource().ownsNote(i)) continue;
            var bar=page.measures().get(b.measureIndex());
            float width=(bar.right()-bar.left())*w;
            int x=Math.round(bar.left()*w+a.positionInMeasure()*width),y=Math.round(a.pageY()*h);
            int u=Math.round(bar.left()*w+b.positionInMeasure()*width),v=Math.round(b.pageY()*h);
            if (u-x<6 || u-x>44) continue;
            float gap=0;
            for (var staff:staffs) {
                if (staff.index()!=a.staffIndex() || staff.count()!=a.staffCount()
                        || Math.abs(y+staff.gap()*a.staffStep()*.5f-staff.bottom())>.65f*staff.gap()) continue;
                if (gap!=0) { gap=0; break; }
                gap=staff.gap();
            }
            if (!(gap>=9 && gap<=30) || u-x<.8f*gap || u-x>1.4f*gap || x<2*gap || u+2*gap>=w
                    || Math.min(y,v)<3*gap || Math.max(y,v)+3*gap>=h) continue;
            if (claimed==null) {
                claimed=new BitSet();
                var bound=page.beamSource().resolve();
                for (var group:bound.groups()) for (var column:group.columns())
                    for (int id:column.owners()) claimed.set(id);
                for (var column:bound.detachedColumns()) for (int id:column.owners()) claimed.set(id);
            }
            if (claimed.get(i) || claimed.get(j)) continue;
            var source=new Mask(raw,w,gap);
            var clean=new Mask(gray,w,gap);
            float left=maskArea(labels,w,x,y,gap),right=maskArea(labels,w,u,v,gap);
            if (a.staffStep()==b.staffStep()) {
                if (a.unbeamedDurationBeats()!=4 || b.stemDirection()!=-1 || Math.abs(y-v)>.2f*gap
                        || right<.02f || right>.34f || left<.55f
                        || !source.ring(x,y,u) || !clean.ring(x,y,u)) continue;
                drop.set(i);
                half.set(j);
            } else if (a.unbeamedDurationBeats()==1 && b.stemDirection()==0
                    && y-v>.3f*gap && y-v<=gap && left>.12f && left<.49f && right>.55f
                    && source.shoulder(clean,x,y,u,v,a.staffStep())) drop.set(j);
        }
        if (drop.isEmpty()) return page;
        var fixed=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        for (int i=0;i<notes.size();i++) if (!drop.get(i)) {
            var note=notes.get(i);
            fixed.add(half.get(i)?note.withBeamAndStem(0,-1,2):note);
            owners.add(i);
        }
        return page.withNotes(fixed,owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(drop));
    }

    // A staff-line split can pull a small mask above its head where the top rule
    // cuts through the oval. Measure body and staff locally in both rasters.
    static ScorePageInterpretation centeredSteps(ScorePageInterpretation page,byte[] labels,byte[] gray,byte[] raw,
            int w,int h,List<PlayingTechniqueDetector.Staff> staffs) {
        var notes=page.notes();
        if (staffs==null || staffs.size()<3 || staffs.size()>64 || notes.size()>1024 || raw==gray || labels==null
                || raw==null || gray==null || raw.length!=(long)w*h || labels.length!=raw.length
                || gray.length!=raw.length) return page;
        ArrayList<ScoreNoteEvent> fixed=null;
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.staffStep()<8 || n.staffStep()>10 || n.stemDirection()>0 || n.beamCount()<1 || !unclaimed(n)
                    || n.staffCount()<3 || n.staffIndex()<0 || n.staffIndex()>=n.staffCount()
                    || n.measureIndex()<0 || n.measureIndex()>=page.measures().size()
                    || page.clockContextSource().ownsNote(i)) continue;
            var bar=page.measures().get(n.measureIndex());
            int x=Math.round((bar.left()+n.positionInMeasure()*(bar.right()-bar.left()))*w);
            int y=Math.round(n.pageY()*h);
            float gap=0,top=0;
            for (var staff:staffs) {
                if (staff.index()!=n.staffIndex() || staff.count()!=n.staffCount()
                        || Math.abs(y+staff.gap()*n.staffStep()*.5f-staff.bottom())>.65f*staff.gap()) continue;
                if (gap!=0) { gap=0; break; }
                gap=staff.gap();
                top=staff.top();
            }
            if (!(gap>=9 && gap<=30) || x<2*gap || x+2*gap>=w || y<gap || y+gap>=h
                    || !(top>=gap && top+2*gap<h)) continue;
            float mask=maskArea(labels,w,x,y,gap);
            if (n.staffStep()==10) {
                if (mask<.1f || !aboveRule(notes,n,bar,gray,raw,w,h,x,y,top,gap)) continue;
            } else if (n.staffStep()==9 && mask<.1f) {
                if (!crossesRule(notes,n,bar,labels,gray,raw,w,h,x,y,top,gap)) continue;
            } else {
                if (mask<.1f || mask>.4f) continue;
                float a=bodyCenter(raw,w,x,y,gap,95), b=bodyCenter(raw,w,x,y,gap,125);
                float c=bodyCenter(gray,w,x,y,gap,95), d=bodyCenter(gray,w,x,y,gap,125);
                float center=(a+b+c+d)*.25f;
                if (!(center-y>.1f*gap && center-y<.32f*gap)
                        || Math.max(Math.max(a,b),Math.max(c,d))-Math.min(Math.min(a,b),Math.min(c,d))>.15f*gap) continue;
                float first=ruleCenter(labels,gray,raw,w,x,Math.round(top),gap);
                float local=ruleCenter(labels,gray,raw,w,x,Math.round(top+gap),gap)-first;
                if (!(Math.abs(local-gap)<=.12f*gap && Math.abs(8-2*(center-first)/local-(n.staffStep()-1))<=.31f))
                    continue;
            }
            // Keep chord members and tightly packed seconds together.
            boolean crowded=false;
            float span=(bar.right()-bar.left())*w;
            for (var other:notes) {
                if (other==n || other.measureIndex()!=n.measureIndex() || other.staffIndex()!=n.staffIndex()) continue;
                if (Math.abs(other.positionInMeasure()-n.positionInMeasure())*span<1.4f*gap) {
                    crowded=true;
                    break;
                }
            }
            if (crowded) continue;
            if (fixed==null) fixed=new ArrayList<>(notes);
            fixed.set(i,n.withStaffStep(n.staffStep()-1));
        }
        if (fixed==null) return page;
        var owners=new ArrayList<Integer>(notes.size());
        for (int i=0;i<notes.size();i++) owners.add(i);
        return page.withNotes(fixed,owners).withClockContextSource(page.clockContextSource());
    }

    // A beamed owner can come from the shafts even when the head mask is
    // missing. Require its dark body to straddle a measured top rule, with
    // another aligned body on the same rule. A clipped first space is unsafe.
    private static boolean crossesRule(List<ScoreNoteEvent> notes, ScoreNoteEvent n,MeasureRegion bar,
            byte[] labels,byte[] gray,byte[] raw,int w,int h,int x,int y,float top,float gap) {
        if (Math.abs(top-y)>.4f*gap) return false;
        float line=ruleCenter(labels,gray,raw,w,x,Math.round(top),gap);
        float next=ruleCenter(labels,gray,raw,w,x,Math.round(top+gap),gap);
        if (!(Math.abs(next-line-gap)<.12f*gap && crosses(raw,w,x,y,line,gap)
                && crosses(gray,w,x,y,line,gap))) return false;
        for (var other:notes) {
            if (other==n || other.measureIndex()!=n.measureIndex() || other.staffIndex()!=n.staffIndex()
                    || other.staffCount()!=n.staffCount() || other.staffStep()<8 || other.staffStep()>9
                    || other.beamCount()==0 || other.stemDirection()>0 || !unclaimed(other)) continue;
            int u=Math.round((bar.left()+other.positionInMeasure()*(bar.right()-bar.left()))*w);
            int v=Math.round(other.pageY()*h);
            if (u<2*gap || u+2*gap>=w || Math.abs(x-u)>5*gap || Math.abs(y-v)>.17f*gap
                    || v<gap || v+gap>=h || maskArea(labels,w,u,v,gap)<.15f) continue;
            float rule=ruleCenter(labels,gray,raw,w,u,Math.round(top),gap);
            if (Math.abs(rule-line)<.16f*gap && crosses(raw,w,u,v,rule,gap)
                    && crosses(gray,w,u,v,rule,gap)) return true;
        }
        return false;
    }

    private static boolean crosses(byte[] image,int w,int x,int y,float line,float gap) {
        int r=Math.round(.38f*gap),row=Math.round(line+.10f*gap),count=0;
        for (int u=x-r;u<=x+r;u++) if ((image[row*w+u]&255)<120) count++;
        return count>=.39f*gap && Math.abs(bodyCenter(image,w,x,y,gap,95)-line)<.28f*gap
                && Math.abs(bodyCenter(image,w,x,y,gap,125)-line)<.28f*gap;
    }

    // Above the staff, an absent ledger alone cannot establish a pitch.
    // Compare the two printed levels on the same staff, requiring a clear
    // ledger on the higher example and a matching open space on the lower.
    private static boolean aboveRule(List<ScoreNoteEvent> notes, ScoreNoteEvent n,MeasureRegion bar,
            byte[] gray,byte[] raw,int w,int h,int x,int y,float top,float gap) {
        if (top<2*gap || y<top-.99f*gap || y>top-.54f*gap) return false;
        float a=bodyCenter(raw,w,x,y,gap,95),b=bodyCenter(gray,w,x,y,gap,95);
        if (!(Math.abs(a-b)<.15f*gap && Math.abs(top-.67f*gap-a)<.18f*gap)
                || !ledger(raw,w,x,y,gap,false) || !ledger(gray,w,x,y,gap,false)) return false;
        boolean higher=false,space=false;
        for (var other:notes) {
            if (other==n || other.measureIndex()!=n.measureIndex() || other.staffIndex()!=n.staffIndex()
                    || other.staffCount()!=n.staffCount() || other.staffStep()<9 || other.staffStep()>10
                    || other.stemDirection()>0 || !unclaimed(other)) continue;
            int u=Math.round((bar.left()+other.positionInMeasure()*(bar.right()-bar.left()))*w);
            int v=Math.round(other.pageY()*h);
            if (u<2*gap || u+2*gap>=w || v<gap || v+gap>=h || Math.abs(u-x)>22*gap) continue;
            if (other.staffStep()==10) {
                if (y-v>=.24f*gap && y-v<.8f*gap && Math.abs(top-gap-v)<.32f*gap
                        && ledger(raw,w,u,v,gap,true) && ledger(gray,w,u,v,gap,true)) higher=true;
            } else if (Math.abs(v-y)<=.28f*gap && Math.abs(top-.56f*gap-v)<.2f*gap
                    && Math.abs(bodyCenter(raw,w,u,v,gap,95)-a)<.23f*gap
                    && Math.abs(bodyCenter(gray,w,u,v,gap,95)-b)<.23f*gap
                    && ledger(raw,w,u,v,gap,false) && ledger(gray,w,u,v,gap,false)) space=true;
            if (space && higher) return true;
        }
        return false;
    }

    private static boolean ledger(byte[] image,int w,int x,int y,float gap,boolean present) {
        int rows=0,a=Math.round(.72f*gap),b=Math.round(1.23f*gap),d=Math.round(.32f*gap);
        for (int v=y-d;v<=y+d;v++) {
            int left=0,right=0;
            for (int u=a;u<=b;u++) {
                if ((image[v*w+x-u]&255)<177) left++;
                if ((image[v*w+x+u]&255)<177) right++;
            }
            if (present && Math.min(left,right)>=.7f*(b-a+1) && ++rows>=.10f*gap) return true;
            if (!present && Math.max(left,right)>.32f*(b-a+1)) return false;
        }
        return !present;
    }


    private static float bodyCenter(byte[] image,int w,int x,int y,float gap,int threshold) {
        int d=Math.round(.72f*gap),first=-1,last=-1;
        for (int v=y-d;v<=y+d;v++) {
            int count=0;
            for (int u=x-d;u<=x+d;u++) if ((image[v*w+u]&255)<threshold) count++;
            if (count<=.52f*gap) continue;
            if (first<0) first=v;
            else if (last!=v-1) return Float.NaN;
            last=v;
        }
        return last-first+1<.5f*gap || last-first+1>1.2f*gap ? Float.NaN : (first+last)*.5f;
    }

    private static float ruleCenter(byte[] labels,byte[] gray,byte[] raw,int w,int x,int y,float gap) {
        int d=Math.round(.36f*gap),start=Math.round(.8f*gap),end=Math.round(1.85f*gap);
        float left=0;
        for (int side=-1;side<=1;side+=2) {
            int first=-1,last=-1;
            for (int v=y-d;v<=y+d;v++) {
                int count=0;
                for (int u=start;u<=end;u++) {
                    int j=v*w+x+u*side;
                    if (labels[j]==OmrMeasurePostProcessor.STAFF && (raw[j]&255)<180 && (gray[j]&255)<180) count++;
                }
                if (count<=.56f*(end-start+1)) continue;
                if (first<0) first=v;
                else if (last!=v-1) return Float.NaN;
                last=v;
            }
            if (first<0 || last-first+1>.35f*gap) return Float.NaN;
            float center=(first+last)*.5f;
            if (side<0) left=center;
            else if (Math.abs(center-left)<=.15f*gap) return (center+left)*.5f;
        }
        return Float.NaN;
    }

    private static boolean unclaimed(ScoreNoteEvent n) {
        return !n.tiedFromPrevious() && n.boundaryTies()==0 && n.augmentationDots()==0 && n.articulations()==0
                && n.tupletDivisor()==1 && n.kind()==ScoreNoteEvent.Kind.PITCHED
                && n.visualSize()==ScoreNoteEvent.VisualSize.FULL && !n.crossStaffBeam()
                && n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY && n.leadingRestBeats()==0
                && n.followingRestBeats()==0 && n.harmonicSemitones()==0 && n.openStringTouch()==null;
    }

    private static float maskArea(byte[] labels,int w,int x,int y,float g) {
        int radius=Math.round(.62f*g),area=0;
        for (int v=y-radius;v<=y+radius;v++) for (int u=x-radius;u<=x+radius;u++)
            if (labels[v*w+u]==OmrMeasurePostProcessor.NOTEHEAD) area++;
        return area/(g*g);
    }

    private record Mask(byte[] image,int w,float gap) {
        int d(double value) { return (int)Math.round(value*gap); }
        float ink(int x,int y,double left,double right,double top,double bottom,int level) {
            int a=x+d(left),b=x+d(right),c=y+d(top),e=y+d(bottom),count=0;
            for (int v=c;v<=e;v++) for (int u=a;u<=b;u++) if ((image[v*w+u]&255)<level) count++;
            return count/(float)((b-a+1)*(e-c+1));
        }

        boolean ring(int x,int y,int edge) {
            if (ink(x,y,-.3,.3,-.15,.15,125)>.08f || ink(x,y,-.5,.5,-.7,-.35,125)<.52f
                    || ink(x,y,-.5,.5,.35,.7,125)<.52f || ink(x,y,-1.15,-.52,-.25,.25,125)<.26f
                    || ink(x,y,.77,1.4,-.25,.25,125)<.45f) return false;
            // A real second head can sit beside the rim. Both sides of the
            // same open body must continue to it with no intervening gap.
            for (int u=x-d(.52);u<=edge-d(.12);u++)
                if (ink(u,y,0,0,-.95,0,125)<.18f || ink(u,y,0,0,0,.95,125)<.18f) return false;
            int hits=0,opposed=0;
            for (int j=d(.65);j<=d(2);j++) {
                if (ink(edge,y+j,-.32,.48,0,0,170)>0) hits++;
                if (j>=d(.95) && (ink(edge,y-j,-.2,.5,0,0,130)>0 || ink(x,y+j,-.55,.42,0,0,130)>0)) opposed++;
            }
            return hits>=gap && opposed<.48f*gap;
        }

        boolean shoulder(Mask clean,int x,int y,int u,int v,int step) {
            if (ink(u,v,-.2,.2,-.2,.2,95)<.72f || clean.ink(u,v,-.2,.2,-.2,.2,95)<.72f
                    || ink(x,y,-.25,.25,.35,.68,125)>.06f || ink(x,y,-.25,.25,-.8,-.5,125)>.10f) return false;
            for (int sign:new int[]{-1,1}) {
                int vertical=0;
                for (int j=d(.65);j<=d(1.7);j++)
                    if (ink(x,y+sign*j,-.33,.33,0,0,132)>0) vertical++;
                if (vertical>.3f*gap) return false;
            }
            // Thick ledger ink extends across the stem. In a washed-out
            // crossing the dark center only appears after contrast cleanup.
            if (step>=10 && step%2==0)
                return ink(x,y,-.16,1.5,-.25,.15,125)>.72f
                        && clean.ink(x,y,-.16,1.5,-.25,.15,125)>.72f;
            return step>0 && step<8 && ink(x,y,-.28,.28,-.25,.25,95)<.05f
                    && clean.ink(x,y,-.28,.28,-.25,.25,95)>.7f
                    && clean.ink(x,y,-.16,1.5,-.25,.15,125)>.7f;
        }
    }
}
