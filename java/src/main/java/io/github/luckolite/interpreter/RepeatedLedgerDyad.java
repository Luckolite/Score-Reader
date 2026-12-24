// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recover a missing inner dyad obscured by ledger lines at the end of a repeating figure. */
final class RepeatedLedgerDyad {
    private RepeatedLedgerDyad() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] labels, byte[] g,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size()!=2 || notes.size()>512 || g==null || labels==null || w<1 || h<1
                || g.length!=(long)w*h || g.length!=labels.length) return page;
        page = repeatedTop(page,g,w,h,staffs);
        page = flatUnderSecond(page, labels, g, w, h, staffs);
        notes = page.notes();
        var additions = new ArrayList<ScoreNoteEvent>();
        for (int i=0; i<notes.size(); i++) {
            var end=notes.get(i);
            if (end.staffCount()!=2 || end.staffStep()>-3 || end.stemDirection()!=1 || end.beamCount()!=1
                    || !eligible(end) || page.clockContextSource().ownsNote(i)) continue;
            var bar=page.measures().get(end.measureIndex());
            float gap=staffs.get(end.staffIndex()).gap(), span=(bar.right()-bar.left())*w;
            if (!(gap>=10 && gap<=36 && span>6*gap)) continue;
            int before=-1;
            boolean busy=false;
            for (int j=0; j<notes.size(); j++) {
                var n=notes.get(j);
                if (i==j || !same(n,end)) continue;
                float dx=(end.positionInMeasure()-n.positionInMeasure())*span;
                if (Math.abs(dx)<.9f*gap) busy=true;
                if (dx>0 && (before<0 || notes.get(before).positionInMeasure()<n.positionInMeasure()
                        || (Math.abs(notes.get(before).positionInMeasure()-n.positionInMeasure())*span<.35f*gap
                            && n.staffStep()==end.staffStep()))) before=j;
            }
            if (busy || before<0 || page.clockContextSource().ownsNote(before)) continue;
            var first=notes.get(before);
            float spacing=(end.positionInMeasure()-first.positionInMeasure())*span;
            if (first.staffStep()!=end.staffStep() || first.stemDirection()!=1 || first.beamCount()!=0
                    || first.unbeamedDurationBeats()!=1 || spacing<3*gap || spacing>9*gap || !eligible(first)) continue;
            int x=Math.round(bar.left()*w+end.positionInMeasure()*span);
            int y=Math.round(end.pageY()*h);
            int px=Math.round(bar.left()*w+first.positionInMeasure()*span);
            int py=Math.round(first.pageY()*h);
            int priorCount=additions.size();
            for (var lower:notes) {
                if (!same(lower,first) || lower.beamCount()!=end.beamCount() || lower.stemDirection()!=1
                        || lower.staffStep()<=first.staffStep()+1 || lower.staffStep()>=0
                        || (first.positionInMeasure()-lower.positionInMeasure())*span<gap || !eligible(lower)) continue;
                for (var upper:notes) {
                    if (!same(upper,lower) || !eligible(upper) || upper.staffStep()!=lower.staffStep()+2
                            || upper.stemDirection()!=1 || upper.beamCount()!=lower.beamCount()
                            || Math.abs(upper.positionInMeasure()-lower.positionInMeasure())*span>.4f*gap) continue;
                    int dy=Math.round(.5f*(upper.staffStep()-first.staffStep())*gap);
                    int nextY=y-dy, priorY=py-dy, lowY=Math.round(nextY+gap);
                    if (!clearPrefix(labels,w,h,x,nextY,lowY,gap)
                            || !head(labels,g,w,h,x,nextY,gap) || !head(labels,g,w,h,x,lowY,gap)
                            || !head(labels,g,w,h,px,priorY,gap)) continue;
                    boolean clear=true, neighbor=false;
                    for (var p:notes) {
                        if (!same(first,p) || p.positionInMeasure()<=lower.positionInMeasure()) continue;
                        if (p.staffStep()==upper.staffStep() || p.staffStep()==lower.staffStep()) clear=false;
                        if (p.staffStep()==upper.staffStep()+2 && Math.abs(p.positionInMeasure()-first.positionInMeasure())*span<.5f*gap)
                            neighbor=true;
                    }
                    if (!clear || !neighbor) continue;
                    additions.add(note(first,upper,priorY,h));
                    additions.add(note(end,upper,nextY,h));
                    additions.add(note(end,lower,lowY,h));
                    break;
                }
                if (additions.size()>priorCount) break;
            }
        }
        lowerBeamHeads(page, labels, g, w, h, staffs, additions);
        maskedThird(page, labels, g, w, h, staffs, additions);
        displacedTop(page, labels, g, w, h, staffs, additions);
        if (additions.isEmpty()) return page;
        var fixed=new ArrayList<>(notes);
        var owners=new ArrayList<Integer>();
        for (int i=0; i<notes.size(); i++) owners.add(i);
        for (var n:additions) {
            int i=0;
            while (i<fixed.size() && (fixed.get(i).measureIndex()<n.measureIndex()
                    || fixed.get(i).measureIndex()==n.measureIndex() && fixed.get(i).positionInMeasure()<=n.positionInMeasure())) i++;
            owners.add(i,-1);
            fixed.add(i,n);
        }
        return page.withNotes(fixed,owners).withClockContextSource(page.clockContextSource().afterNoteInsertions(owners));
    }

    // A lower head can merge with the displaced second above it. Require
    // the complete chord on the next stem and a printed flat on this one.
    private static ScorePageInterpretation flatUnderSecond(ScorePageInterpretation page, byte[] labels, byte[] ink,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        var raster = new EnsembleRestInk.Raster(ink, w, h);
        candidates: for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (!eligible(n) || n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1
                    || n.stemDirection() != 1 || n.beamCount() != 1 || n.measureIndex() < 0
                    || n.measureIndex() >= page.measures().size()) continue;
            var bar = page.measures().get(n.measureIndex());
            float gap = staffs.get(n.staffIndex()).gap(), span = (bar.right() - bar.left()) * w;
            if (!(gap >= 12 && gap <= 30 && span >= 6 * gap)) continue;
            float next = 0;
            int low = -1, mask = 0;
            for (int j = 0; j < notes.size(); j++) {
                var p = notes.get(j);
                if (!same(n, p)) continue;
                float dx = span * (p.positionInMeasure() - n.positionInMeasure());
                if (dx < -.35f * gap) continue;
                boolean second = dx > .35f * gap;
                if (second && next == 0) next = dx;
                if (second && dx > next + .35f * gap) break;
                if (!eligible(p) || p.beamCount() != 1 || p.tiedFromPrevious() || p.crossStaffBeam() || p.harmonicSemitones() != 0 || p.openStringTouch() != null
                        || p.leadingRestBeats() != 0 || p.followingRestBeats() != 0 || p.articulations() != 0
                        || p.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || page.clockContextSource().ownsNote(j)) continue candidates;
                int step = p.staffStep() - n.staffStep();
                int bit;
                if (step == 0 && p.stemDirection() != 1) continue candidates;
                if (step == 0 || step == 1) bit = 1 << (step + (second ? 2 : 0));
                else if (second && step == -2 && p.stemDirection() == 1) {
                    bit = 16;
                    low = j;
                } else continue candidates;
                if ((mask & bit) != 0) continue candidates;
                mask |= bit;
            }
            if (mask != 31 || next < 1.9f * gap || next > 5 * gap) continue;
            var lower = notes.get(low);
            int y = Math.round(n.pageY() * h + gap);
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span - .57f * gap);
            int repeat = Math.round(x + next + .57f * gap);
            if (x < 3 * gap || y < 2 * gap || y + gap >= h || x + next + gap >= w
                    || Math.abs(y - lower.pageY() * h) > .32f * gap
                    || !head(labels, ink, w, h, x, y, gap)
                    || !head(labels, ink, w, h, repeat, y, gap)
                    || !clearPrefix(labels, w, h, repeat, y, y, gap)) continue;
            int signs = 0;
            for (int v = y - Math.round(.6f * gap); v <= y + .45f * gap; v++)
                for (int u = x - Math.round(1.65f * gap); u <= x - .82f * gap; u++)
                    if (labels[v*w + u] == OmrMeasurePostProcessor.CLEF_OR_KEY) signs++;
            int center = x - Math.round(1.35f * gap);
            if (signs < .11f * gap * gap || !(raster.flat(center, y, gap)
                    || raster.flat(center, y, 1.14f * gap))) continue;
            var fixed = new ArrayList<>(notes);
            var owners = new ArrayList<Integer>();
            for (int j = 0; j < notes.size(); j++) owners.add(j);
            // Earlier bar accidental resolution has already run. Carry the flat to the repeated head.
            fixed.set(low, lower.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT));
            fixed.add(i, fixed.get(low).withPositionInMeasure(n.positionInMeasure()));
            owners.add(i, -1);
            return page.withNotes(fixed, owners).withClockContextSource(
                    page.clockContextSource().afterNoteInsertions(owners));
        }
        return page;
    }

    // A downstem between two touching heads can leave just the left
    // member above a stack of thirds. Confirm both lobes and the shaft.
    private static void displacedTop(ScorePageInterpretation page, byte[] labels, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs, List<ScoreNoteEvent> additions) {
        var notes = page.notes();
        for (int i = 1; i + 1 < notes.size(); i++) {
            var middle = notes.get(i);
            var left = notes.get(i - 1);
            var base = notes.get(i + 1);
            if (middle.staffCount() != 2 || middle.staffIndex() < 0 || middle.staffIndex() > 1
                    || middle.measureIndex() < 0 || middle.measureIndex() >= page.measures().size()
                    || middle.stemDirection() != 0 || base.stemDirection() != -1 || left.stemDirection() != 0
                    || left.staffStep() != middle.staffStep() + 2 || base.staffStep() != middle.staffStep() - 2
                    || !same(base, middle) || !same(left, middle)) continue;
            var bar = page.measures().get(middle.measureIndex());
            float gap = staffs.get(middle.staffIndex()).gap(), span = (bar.right() - bar.left()) * w;
            float offset = (middle.positionInMeasure() - left.positionInMeasure()) * span;
            if (!(gap >= 12 && gap <= 32 && span >= 6 * gap && offset >= .92f * gap && offset <= 1.35f * gap)
                    || Math.abs(base.positionInMeasure() - middle.positionInMeasure()) * span > .2f * gap) continue;
            int x = Math.round(bar.left() * w + middle.positionInMeasure() * span);
            int y = Math.round(left.pageY() * h - .5f * gap);
            if (x < 4 * gap || x + gap >= w || y < gap || y + 4 * gap >= h
                    || !head(labels, ink, w, h, x, y, gap)
                    || !head(labels, ink, w, h, Math.round(x - offset), Math.round(left.pageY() * h), gap)
                    || !clearPrefix(labels, w, h, Math.round(x - offset), y, y, gap)) continue;
            int repetitions = 0;
            boolean conflict = false;
            for (int j = 0; j < notes.size(); j++) {
                var n = notes.get(j);
                if (!same(n, middle)) continue;
                float dx = (n.positionInMeasure() - middle.positionInMeasure()) * span;
                if (Math.abs(dx) < 1.6f * gap) {
                    if (Math.abs(j - i) > 1 || !eligible(n) || n.tiedFromPrevious() || n.crossStaffBeam()
                            || n.articulations() != 0 || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                            || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            || page.clockContextSource().ownsNote(j)) conflict = true;
                } else if (n.staffStep() == left.staffStep() + 1) {
                    if (!eligible(n) || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) conflict = true;
                    else if (Math.abs(n.pageY() * h - y) < .3f * gap && notes.stream().anyMatch(p ->
                            same(n, p) && p.staffStep() == left.staffStep()
                            && Math.abs(p.positionInMeasure() - n.positionInMeasure()) * span < .3f * gap)) repetitions++;
                }
            }
            if (conflict || repetitions < 2) continue;
            int shaft = 0;
            for (int u = x - Math.round(.7f * gap); u < x - .35f * gap; u++) {
                int hits = 0, dark = 0;
                for (int v = y + Math.round(gap); v < y + 4 * gap; v++) {
                    if (labels[v*w + u] == OmrMeasurePostProcessor.STEM_OR_REST) hits++;
                    if ((ink[v*w + u] & 255) < 165) dark++;
                }
                shaft = Math.max(Math.min(hits, dark), shaft);
            }
            if (shaft > 1.25f * gap) additions.add(new ScoreNoteEvent(middle.measureIndex(), middle.positionInMeasure(),
                    left.staffStep() + 1, middle.staffIndex(), 2, y / (float) h, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withClef(middle.clefBottomDiatonic()));
        }
    }

    // Between the staves an otherwise sound mask can be rejected as
    // belonging to neither hand. Count actual ledger lines down the shaft.
    private static void lowerBeamHeads(ScorePageInterpretation page, byte[] labels, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs, List<ScoreNoteEvent> additions) {
        float baseGap = staffs.get(0).gap();
        if (!(baseGap >= 12 && baseGap <= 28)) return;
        var notes = page.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.staffIndex() != 0 || n.staffStep() >= 0 || n.staffStep() < -5
                    || n.staffStep() % 2 == 0 || n.stemDirection() != 1 || n.beamCount() < 1 || n.beamCount() > 2
                    || n.augmentationDots() > 1 || n.tupletDivisor() != 1 || n.tiedFromPrevious() || n.crossStaffBeam()
                    || n.articulations() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.harmonicSemitones() != 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.octaveShift() != 0
                    || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()
                    || page.clockContextSource().ownsNote(i)) continue;
            var bar = page.measures().get(n.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            float local = baseGap;
            for (int j = i - 1; j <= i + 1; j += 2) {
                if (j < 0 || j >= notes.size()) continue;
                var upper = notes.get(j);
                int steps = upper.staffStep() - n.staffStep();
                if (steps < 3 || !same(n, upper) || upper.stemDirection() != n.stemDirection()
                        || upper.beamCount() != n.beamCount()
                        || Math.abs(upper.positionInMeasure() - n.positionInMeasure()) * span > .25f * baseGap) continue;
                float estimate = 2 * (n.pageY() - upper.pageY()) * h / steps;
                if (Math.abs(estimate - baseGap) < .2f * baseGap) local = estimate;
            }
            float gap = local;
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span), y = Math.round(n.pageY() * h);
            if (x < 3 * gap || x + 3 * gap >= w || y < gap || y + 3 * gap >= h
                    || y + 3 * gap >= staffs.get(1).top()) continue;
            boolean line = rail(g, w, x, y + 1.5f * gap, gap);
            int cy = Math.round(y + (line ? 1.55f : 1.3f) * gap);
            if (labels[cy*w + x] != OmrMeasurePostProcessor.NOTEHEAD
                    || !head(labels, g, w, h, x, cy, gap) || !rail(g, w, x, y + .58f * gap, gap)
                    || !clearPrefix(labels, w, h, x, cy, cy, gap)) continue;
            if (notes.stream().anyMatch(p -> p != n && p.measureIndex() == n.measureIndex()
                    && Math.abs(p.positionInMeasure() - n.positionInMeasure()) * span < gap
                    && p.pageY() > n.pageY() && p.pageY() * h < cy + gap)) continue;
            int shaft = 0;
            for (int u = x + Math.round(.45f * gap); u <= x + .78f * gap; u++) {
                int dark = 0;
                for (int v = y; v < cy; v++) if ((g[v*w + u]&255) < 165 || (g[v*w + u+1]&255) < 165) dark++;
                shaft = Math.max(shaft, dark);
            }
            if (shaft < .8f * (cy - y)) continue;
            if (n.augmentationDots() > 0) {
                int marks = 0;
                for (int v = cy - Math.round(.23f * gap); v <= cy + .23f * gap; v++)
                    for (int u = x + Math.round(1.2f * gap); u <= x + 1.85f * gap; u++)
                        if ((g[v*w + u] & 255) < 145) marks++;
                if (marks < .025f * gap * gap || marks > .17f * gap * gap) continue;
                boolean dot = false;
                for (int u = x + Math.round(1.2f * gap); u <= x + 1.85f * gap && !dot; u++)
                    dot = PortatoEndpointDots.detached(g, w, h, u, cy, gap);
                if (!dot) continue;
            }
            additions.add(new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), n.staffStep() - (line ? 3 : 2),
                    0, 2, cy/(float)h, false, n.augmentationDots(), n.beamCount(), ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                    0).withClef(n.clefBottomDiatonic()).withStemDirection(1));
        }
    }

    private static boolean rail(byte[] g, int w, int x, float y, float gap) {
        int r = Math.round(.82f * gap);
        for (int v = Math.round(y - .17f * gap); v <= y + .17f * gap; v++) {
            int ink = 0;
            for (int u = x - r; u <= x + r; u++) if ((g[v*w + u]&255) < 165) ink++;
            if (ink >= 1.52f * gap) return true;
        }
        return false;
    }

    // A full-height symbol mask can replace the center of a close triad.
    // Require a printed head and a matching pitch already established in the bar.
    private static void maskedThird(ScorePageInterpretation page, byte[] labels, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs, List<ScoreNoteEvent> additions) {
        var notes = page.notes();
        for (int i = 1; i < notes.size(); i++) {
            var a = notes.get(i - 1);
            var b = notes.get(i);
            if (a.staffCount() != 2 || a.staffIndex() < 0 || a.staffIndex() > 1
                    || a.measureIndex() < 0 || a.measureIndex() >= page.measures().size()
                    || !same(a, b) || Math.abs(a.staffStep() - b.staffStep()) != 4
                    || !plainQuarter(a) || !plainQuarter(b) || a.stemDirection() != b.stemDirection()
                    || page.clockContextSource().ownsNote(i) || page.clockContextSource().ownsNote(i - 1)) continue;
            var bar = page.measures().get(a.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            float gap = .5f * Math.abs(a.pageY() - b.pageY()) * h;
            if (!(gap >= 12 && gap <= 30) || Math.abs(gap - staffs.get(a.staffIndex()).gap()) > .15f * gap
                    || Math.abs(a.positionInMeasure() - b.positionInMeasure()) * span > .2f * gap) continue;
            int step = (a.staffStep() + b.staffStep()) / 2;
            int x = Math.round(bar.left() * w + .5f * (a.positionInMeasure() + b.positionInMeasure()) * span);
            int y = Math.round(.5f * (a.pageY() + b.pageY()) * h);
            if (!head(labels, g, w, h, x, y, gap) || !clearPrefix(labels, w, h, x, y, y, gap)) continue;
            int r = Math.round(.32f * gap), symbol = 0;
            for (int v = y - r; v <= y + r; v++) for (int u = x - r; u <= x + r; u++)
                if (labels[v*w + u] == OmrMeasurePostProcessor.SYMBOL) symbol++;
            if (symbol < .55f * (2*r + 1) * (2*r + 1)) continue;
            boolean reference = false, conflict = false;
            for (var n : notes) {
                if (n == a || n == b || !same(n, a)) continue;
                float dx = (a.positionInMeasure() - n.positionInMeasure()) * span;
                if (Math.abs(dx) < gap) conflict = true;
                if (n.staffStep() != step || dx < gap) continue;
                if (!plainQuarter(n)) conflict = true;
                else if (Math.abs(n.pageY() * h - y) < .25f * gap) reference = true;
            }
            if (!reference || conflict) continue;
            additions.add(new ScoreNoteEvent(a.measureIndex(), a.positionInMeasure(), step, a.staffIndex(), 2,
                    y / (float) h, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                    .withStemDirection(a.stemDirection()).withClef(a.clefBottomDiatonic()));
        }
    }

    private static boolean plainQuarter(ScoreNoteEvent n) {
        return eligible(n) && n.unbeamedDurationBeats() == 1 && n.beamCount() == 0 && n.stemDirection() != 0
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && n.articulations() == 0
                && !n.tiedFromPrevious() && !n.crossStaffBeam() && n.octaveShift() == 0
                && n.harmonicSemitones() == 0 && n.openStringTouch() == null;
    }

    private static boolean same(ScoreNoteEvent n,ScoreNoteEvent p) {
        return n.measureIndex()==p.measureIndex() && n.staffIndex()==p.staffIndex() && n.staffCount()==p.staffCount()
                && n.clefBottomDiatonic()==p.clefBottomDiatonic();
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return n.kind()==ScoreNoteEvent.Kind.PITCHED && n.visualSize()==ScoreNoteEvent.VisualSize.FULL
                && n.augmentationDots()==0 && n.tupletDivisor()==1 && n.boundaryTies()==0;
    }

    private static ScoreNoteEvent note(ScoreNoteEvent source,ScoreNoteEvent pitch,int y,int h) {
        return new ScoreNoteEvent(source.measureIndex(),source.positionInMeasure(),pitch.staffStep(),
                source.staffIndex(),source.staffCount(),y/(float)h,false,0,source.beamCount(),
                pitch.writtenAccidental(),source.unbeamedDurationBeats()).withStemDirection(1).withClef(source.clefBottomDiatonic());
    }

    private static boolean clearPrefix(byte[] labels,int w,int h,int x,int y1,int y2,float gap) {
        if (x<3*gap || x>=w || y1<gap || y2+gap>=h) return false;
        int marks=0;
        for (int v=y1-Math.round(gap);v<=y2+.7f*gap;v++)
            for (int u=x-Math.round(2.4f*gap);u<x-.8f*gap;u++)
                if (labels[v*w+u]==OmrMeasurePostProcessor.CLEF_OR_KEY) marks++;
        return marks<.12f*gap*gap;
    }

    private static boolean head(byte[] labels,byte[] g,int w,int h,int x,int y,float gap) {
        int r=Math.round(gap*.35f);
        if (x<r || y<r || x+r>=w || y+r>=h) return false;
        int dark=0, support=0;
        for (int v=y-r;v<=y+r;v++) for (int u=x-r;u<=x+r;u++) {
            int k=v*w+u;
            if ((g[k]&255)<155) dark++;
            if (labels[k]==OmrMeasurePostProcessor.NOTEHEAD || labels[k]==OmrMeasurePostProcessor.SYMBOL) support++;
        }
        int area=(2*r+1)*(2*r+1);
        return dark>.89f*area && support>.60f*area;
    }

    // Where engraving stretches the spacing beyond the staff, compare a
    // repeated chord in the same bar. The lower heads must match, and the
    // upper heads must agree in height relative to each of those anchors.
    private static ScorePageInterpretation repeatedTop(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        List<ScoreNoteEvent> changes = null;
        int budget = 16;
        for (int i=0; i<notes.size(); i++) {
            var n=notes.get(i);
            if (n.staffCount()!=2 || n.staffStep()<12 || (n.staffStep()&1)!=0 || n.stemDirection()!=-1
                    || n.beamCount()!=1 || !eligible(n) || n.tiedFromPrevious() || n.crossStaffBeam()
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || page.clockContextSource().ownsNote(i))
                continue;
            float gap=staffs.get(n.staffIndex()).gap();
            var bar=page.measures().get(n.measureIndex());
            float span=w*(bar.right()-bar.left());
            if (!(gap>=10 && gap<=32 && span>=6*gap)) continue;
            int x = Math.round(bar.left()*w + n.positionInMeasure()*span);
            int y = Math.round(n.pageY()*h);
            if (!spaceAbove(g,w,h,x,y,Math.round(gap))) continue;
            for (var p : notes) {
                if (p.staffIndex()!=n.staffIndex() || p.measureIndex()!=n.measureIndex() || !eligible(p)
                        || p.staffStep()!=n.staffStep()-1 || p.stemDirection()!=-1 || p.beamCount()!=n.beamCount()
                        || p.clefBottomDiatonic()!=n.clefBottomDiatonic() || p.tiedFromPrevious() || p.crossStaffBeam()
                        || p.writtenAccidental()!=n.writtenAccidental() || p.positionInMeasure()>=n.positionInMeasure()
                        || (n.positionInMeasure()-p.positionInMeasure())*span < 3*gap
                        || Math.abs(n.pageY()-p.pageY())*h > .18f*gap) continue;
                if (--budget < 0) return page;
                if (!sameColumn(notes,n,p,h,span,gap)) continue;
                if (changes==null) changes=new ArrayList<>(notes);
                changes.set(i,n.withStaffStep(p.staffStep()));
                break;
            }
        }
        return changes==null ? page : page.withNotes(changes,
                java.util.stream.IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    static boolean sameColumn(List<ScoreNoteEvent> notes, ScoreNoteEvent target, ScoreNoteEvent model,
            int h, float span, float gap) {
        int distinct=0, count=0, matches=0;
        for (var a : notes) {
            if (a.staffIndex()!=target.staffIndex() || a.measureIndex()!=target.measureIndex()) continue;
            if (a!=model && Math.abs(a.positionInMeasure()-model.positionInMeasure())*span < .35f*gap) count++;
            if (a==target || Math.abs(a.positionInMeasure()-target.positionInMeasure())*span >= .35f*gap) continue;
            if (a.staffStep()>=model.staffStep() || a.stemDirection()!=-1 || !eligible(a)
                    || a.beamCount()!=target.beamCount() || a.crossStaffBeam()) return false;
            int interval=model.staffStep()-a.staffStep();
            if (interval>12 || (distinct & (1<<interval))!=0) return false;
            float dy=(a.pageY()-target.pageY())*h;
            if (dy<gap*(interval*.5f-.15f) || dy>gap*(interval*.65f+.1f)) return false;
            distinct |= 1<<interval;
            for (var b : notes) {
                if (b.staffIndex()!=model.staffIndex() || b.measureIndex()!=model.measureIndex()
                        || b.staffStep()!=a.staffStep() || b.beamCount()!=a.beamCount() || b.stemDirection()!=-1
                        || Math.abs(b.positionInMeasure()-model.positionInMeasure())*span >= .35f*gap) continue;
                if (Math.abs((b.pageY()-model.pageY())*h-dy)>.16f*gap || !eligible(b)) return false;
                matches++;
                break;
            }
        }
        return count>=2 && matches==count && matches==Integer.bitCount(distinct);
    }

    static boolean spaceAbove(byte[] g,int w,int h,int x,int y,int r) {
        if (x<r || x+r>=w || y<r || y+r>=h) return false;
        int rows=0;
        for (int v=y-r/4; v<=y+.8f*r; v++) {
            int hits=0;
            for (int u=x-r; u<=x+r; u++) if ((g[v*w+u]&255)<160) hits++;
            if (hits<1.65f*r) continue;
            if (v<=y+.28f*r) return false;
            rows++;
        }
        return rows>=2;
    }
}
