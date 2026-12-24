// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Repeated thirds can be pulled apart by the seam between two touching heads. */
final class RepeatedDenseThirds {
    private RepeatedDenseThirds() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] labels, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() != 2 || notes.size() > 512 || gray == null || labels == null
                || w <= 0 || h <= 0 || gray.length != (long)w*h || labels.length != gray.length) return page;
        ArrayList<ScoreNoteEvent> fixed = null;
        int start = 0;
        for (int i=0; i<notes.size(); i++) {
            var upper = notes.get(i);
            if (upper.staffCount()!=2 || !eligible(upper) || page.clockContextSource().ownsNote(i)) continue;
            var bar = page.measures().get(upper.measureIndex());
            float gap = staffs.get(upper.staffIndex()).gap();
            if (!(gap>=10 && gap<=36)) continue;
            if (sharedMiddle(page, upper, labels, gray, w, h, gap)) {
                if (fixed == null) fixed = new ArrayList<>(notes);
                fixed.set(i, upper.withStaffStep(upper.staffStep()+1).withArticulations(0).withBeamAndStem(0, 1, 1));
                continue;
            }
            float span = (bar.right()-bar.left())*w;
            while (start<i && notes.get(start).measureIndex()<upper.measureIndex()) start++;
            for (int j=start; j<notes.size(); j++) {
                var lower=notes.get(j);
                if (lower.measureIndex()>upper.measureIndex()) break;
                if (!same(upper,lower) || !eligible(lower)
                        || lower.measureIndex()!=upper.measureIndex() || Math.abs(upper.positionInMeasure()-lower.positionInMeasure())*span>.35f*gap
                        || page.clockContextSource().ownsNote(j)) continue;
                int diff=upper.staffStep()-lower.staffStep();
                float dy=(lower.pageY()-upper.pageY())*h;
                if (diff<3 || diff>4 || dy<1.12f*gap || dy>1.7f*gap) continue;
                int x=Math.round(bar.left()*w + (upper.positionInMeasure()+lower.positionInMeasure())*.5f*span);
                float center=(upper.pageY()+lower.pageY())*.5f*h;
                if (!solid(labels,gray,w,h,x,Math.round(center),gap)) continue;
                int anchor=Integer.MIN_VALUE;
                boolean conflict=false;
                for (var n:notes) {
                    if (!same(upper,n) || n.measureIndex()!=upper.measureIndex()
                            || Math.abs(n.positionInMeasure()-upper.positionInMeasure())*span>.4f*gap
                            || (n.pageY()-lower.pageY())*h<1.2f*gap) continue;
                    int target=Math.round(n.staffStep()+2*(n.pageY()*h-center)/gap);
                    if (anchor!=Integer.MIN_VALUE && target!=anchor) conflict=true;
                    anchor=target;
                }
                if (conflict || anchor<upper.staffStep()-2 || anchor>lower.staffStep()+2
                        || anchor>=upper.staffStep() || anchor<=lower.staffStep() || !peer(page,upper,anchor,gap,w)) continue;
                if (fixed == null) fixed = new ArrayList<>(notes);
                move(fixed,i,anchor+1);
                move(fixed,j,anchor-1);
                if (lower.staffStep()!=anchor-1 && lower.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FLAT)
                    BowlAccidental.carryRepeatedFlat(fixed,j,labels,w,h,bar,gap);
                break;
            }
        }
        if (fixed == null) return page;
        return page.withNotes(fixed,IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    // A shared ledger line through a full-size middle head can resemble a grace
    // slash. Require the same lower third in another written attack.
    private static boolean sharedMiddle(ScorePageInterpretation page, ScoreNoteEvent n,
            byte[] labels, byte[] gray, int w, int h, float gap) {
        if (n.articulations() != (NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH)
                || n.stemDirection() != 1 || n.beamCount() != 1 || n.staffStep() >= 0
                || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return false;
        var bar = page.measures().get(n.measureIndex());
        float span = (bar.right()-bar.left()) * w;
        int x = Math.round(bar.left()*w + n.positionInMeasure()*span), y = Math.round(n.pageY()*h);
        if (!solid(labels, gray, w, h, x, y, gap)) return false;
        boolean low = false, high = false;
        for (var a : page.notes()) {
            if (a == n || !same(a,n) || a.measureIndex() != n.measureIndex()
                    || Math.abs(n.positionInMeasure()-a.positionInMeasure())*span > .35f*gap) continue;
            if (!eligible(a) || a.beamCount() != 0 || a.unbeamedDurationBeats() != 1
                    || a.augmentationDots() != 0 || a.stemDirection() != 1 || a.crossStaffBeam()
                    || a.tupletDivisor() != 1) return false;
            float dy = (a.pageY()*h-y)/gap;
            if (a.staffStep() == n.staffStep()-1 && dy > .8f && dy < 1.6f) low = true;
            else if (a.staffStep() == n.staffStep()+3 && dy < -.8f && dy > -1.6f) high = true;
            else return false;
        }
        return low && high && peer(page, n, n.staffStep(), gap, w);
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return n.kind()==ScoreNoteEvent.Kind.PITCHED && n.visualSize()==ScoreNoteEvent.VisualSize.FULL
                && !n.tiedFromPrevious() && n.boundaryTies()==0;
    }

    private static boolean same(ScoreNoteEvent a, ScoreNoteEvent b) {
        return a.staffIndex()==b.staffIndex() && a.staffCount()==b.staffCount()
                && a.clefBottomDiatonic()==b.clefBottomDiatonic();
    }

    private static boolean peer(ScorePageInterpretation page, ScoreNoteEvent n, int center, float gap, int w) {
        for (var a:page.notes()) {
            if (!same(n,a) || a.staffStep()!=center+1) continue;
            var bar=page.measures().get(a.measureIndex());
            float span=(bar.right()-bar.left())*w;
            if (a.measureIndex()==n.measureIndex() && Math.abs(a.positionInMeasure()-n.positionInMeasure())*span<gap) continue;
            for (var b:page.notes()) if (same(a,b) && a.measureIndex()==b.measureIndex() && b.staffStep()==center-1
                    && Math.abs(a.positionInMeasure()-b.positionInMeasure())*span<.36f*gap) return true;
        }
        return false;
    }

    private static void move(List<ScoreNoteEvent> fixed, int i, int step) {
        var n=fixed.get(i);
        if (n.staffStep()==step) return;
        int accidental=n.writtenAccidental();
        if (accidental==ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
            for (int j=i-1;j>=0;j--) {
                var p=fixed.get(j);
                if (p.measureIndex()!=n.measureIndex()) break;
                if (same(n,p) && p.staffStep()==step) {
                    accidental=p.writtenAccidental();
                    break;
                }
            }
        }
        fixed.set(i,n.withStaffStep(step).withWrittenAccidental(accidental));
    }

    private static boolean solid(byte[] labels,byte[] gray,int w,int h,int x,int y,float gap) {
        int r=Math.round(.33f*gap);
        if (x<r || y<r || x+r>=w || y+r>=h) return false;
        // A dark seam alone can be a ledger line crossing two correctly spaced
        // heads. Require a competing symbol classification in the same pixels.
        int dark=0, symbol=0;
        for (int v=y-r; v<=y+r; v++) for (int u=x-r; u<=x+r; u++) {
            int index=v*w+u;
            if ((gray[index]&255)<155) dark++;
            if (labels[index]==OmrMeasurePostProcessor.CLEF_OR_KEY || labels[index]==OmrMeasurePostProcessor.SYMBOL)
                symbol++;
        }
        int area=(2*r+1)*(2*r+1);
        return dark>=.80f*area && symbol>=.45f*area;
    }
}
