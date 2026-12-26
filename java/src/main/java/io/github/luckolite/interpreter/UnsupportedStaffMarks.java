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
                || note.beamCount() != 0 || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0 || note.crossStaffBeam()
                || note.unbeamedDurationBeats() != 4 && note.unbeamedDurationBeats() != 2) return false;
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
}
