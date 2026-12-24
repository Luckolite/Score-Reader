// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Distinguish a central whole rest and the blank between a stem and its flag from pitched ink. */
final class UnsupportedStaffMarks {
    private UnsupportedStaffMarks() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page,byte[] labels,byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes=page.notes();
        if (staffs.size()<3 || staffs.size()>8 || notes.size()>1024 || labels==null || g==null
                || w<1 || h<1 || g.length!=(long)w*h || labels.length!=g.length) return page;
        var drop=new BitSet();
        var rests=new ArrayList<>(page.rests());
        var raster=new EnsembleRestInk.Raster(g,w,h);
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.staffCount()!=staffs.size() || n.tiedFromPrevious() || n.boundaryTies()!=0 || n.augmentationDots()!=0
                    || n.articulations()!=0 || n.tupletDivisor()!=1 || n.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || page.clockContextSource().ownsNote(i)) continue;
            var bar=page.measures().get(n.measureIndex());
            var staff=staffs.get(n.staffIndex());
            float width=(bar.right()-bar.left())*w, gap=staff.gap();
            if (!(gap>=12 && gap<=30 && width>6*gap)) continue;
            int x=Math.round(bar.left()*w+n.positionInMeasure()*width), y=Math.round(n.pageY()*h);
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
}
