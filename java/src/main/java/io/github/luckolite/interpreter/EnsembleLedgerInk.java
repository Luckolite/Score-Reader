// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.stream.IntStream;

/** A thick ledger rule shifts the centroid of an adjacent head toward the staff. */
final class EnsembleLedgerInk {
    private EnsembleLedgerInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page,byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staff) {

        if (staff.size()<3 || staff.size()>8 || page.notes().size()>1024 || g==null || w<1 || h<1
                || g.length!=(long)w*h) return page;
        page = crossedThirds(page, g, w, h, staff);
        page = rim(page, g, w, h, staff);
        var notes=page.notes();
        var candidates=new BitSet();
        var inside=new BitSet();
        int[] count=new int[staff.size()];
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            int step=n.staffStep();
            int distance=step>8 ? step-8 : -step;
            boolean deep = step <= -6 && (step & 1) == 0 && n.stemDirection() == 1
                    && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && n.augmentationDots() == 0
                    && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL;
            if (distance<2 || distance>4 && !deep || n.staffCount()!=staff.size() || n.stemDirection()==0
                    || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                    || !deep && n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.boundaryTies()!=0
                    || n.tiedFromPrevious() || n.crossStaffBeam() || page.clockContextSource().ownsNote(i)) continue;
            var bar=page.measures().get(n.measureIndex());
            int r=Math.round(staff.get(n.staffIndex()).gap());
            int x=Math.round(w*(bar.left()+n.positionInMeasure()*(bar.right()-bar.left())));
            int y=Math.round(n.pageY()*h);
            if (r<12 || r>30 || x<r || x+r>=w || y<1.3f*r || y+1.3f*r>=h) continue;
            int inward=step>8 ? 1 : -1;
            int center=rows(g,w,x,y,r,inward,-.25f,.25f);
            if (deep) {
                if (center == 0 && y >= 2.2f*r && ledgerPair(g,w,x,y,r)) {
                    inside.set(i);
                    candidates.set(i);
                }
                continue;
            }
            boolean shift=distance==3
                    ? center>=.18f*r && rows(g,w,x,y,r,inward,.63f,1.18f)>=.18f*r
                    : center==0 && rows(g,w,x,y,r,inward,.35f,.75f)>=.18f*r;
            if (!shift) continue;
            candidates.set(i);
            count[n.staffIndex()]++;
        }
        ArrayList<ScoreNoteEvent> fixed=null;
        for (int i=candidates.nextSetBit(0);i>=0;i=candidates.nextSetBit(i+1)) {
            var n=notes.get(i);
            if (!inside.get(i) && count[n.staffIndex()]<2) continue;
            if (fixed==null) fixed=new ArrayList<>(notes);
            fixed.set(i,n.withStaffStep(n.staffStep()+(inside.get(i) || n.staffStep()>8 ? 1 : -1)));
        }
        if (fixed==null) return page;
        return page.withNotes(fixed,IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    // A dyad printed over the bass staff can be part of the chord above.
    // Preserve its pitch and image location. The shared stem must run from
    // the lower dyad all the way through the gap to the upper chord.
    private static ScorePageInterpretation crossedThirds(ScorePageInterpretation page, byte[] g,
            int w, int h, List<PlayingTechniqueDetector.Staff> lines) {
        int bottom = lines.size()-1;
        var staff = lines.get(bottom);
        float gap = staff.gap();
        if (staff.index() != bottom || staff.count() != lines.size() || !(gap >= 12 && gap <= 32)
                || staff.bottom() < h-gap || Math.abs(lines.get(bottom-1).gap()-gap) > .22f*gap) return page;
        var notes = page.notes();
        ArrayList<ScoreNoteEvent> fixed = null;
        for (int i = 0; i < notes.size(); i++) {
            var a = notes.get(i);
            if (a.staffIndex() != bottom || a.staffCount() != lines.size() || !quarter(a)
                    || a.stemDirection() == 0 || a.staffStep() < 4 || a.staffStep() > 10
                    || a.measureIndex() < 0 || a.measureIndex() >= page.measures().size()
                    || page.clockContextSource().ownsNote(i)) continue;
            var bar = page.measures().get(a.measureIndex());
            float span = (bar.right()-bar.left())*w;
            int mate = -1, count = 0;
            ScoreNoteEvent owner = null;
            boolean reject = false;
            for (int j = 0; j < notes.size(); j++) {
                var b = notes.get(j);
                if (j == i || b.measureIndex() != a.measureIndex() || b.staffIndex() < bottom-1
                        || Math.abs(b.positionInMeasure()-a.positionInMeasure())*span > .8f*gap) continue;
                if (!quarter(b) || page.clockContextSource().ownsNote(j)) { reject = true; break; }
                if (b.staffIndex() == bottom) {
                    if (mate >= 0 || j < i || Math.abs(a.staffStep()-b.staffStep()) != 2
                            || b.stemDirection() != a.stemDirection()) { reject = true; break; }
                    mate = j;
                } else {
                    if (b.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE) { reject = true; break; }
                    if (owner == null || owner.pageY() < b.pageY()) owner = b;
                    count++;
                }
            }
            if (reject || mate < 0 || count < 2) continue;
            var b = notes.get(mate);
            if (Math.abs(a.positionInMeasure()-b.positionInMeasure())*span > .35f*gap
                    || Math.abs(Math.abs(a.pageY()-b.pageY())*h-gap) > .35f*gap
                    || a.clefBottomDiatonic() != b.clefBottomDiatonic() || a.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                    && a.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS) continue;
            float x = bar.left()*w + a.positionInMeasure()*span;
            int from = Math.round(owner.pageY()*h), to = Math.round(Math.min(a.pageY(), b.pageY())*h);
            if (!connected(g, w, h, x, from, to, gap, a.stemDirection(), 0)) {
                // Follow only the tilt predicted by the two heads, never search for a nearby diagonal.
                float drift = (owner.positionInMeasure()-a.positionInMeasure())*span;
                if (Math.abs(drift) < 1 || Math.abs(drift) > .35f*gap || Math.abs(drift) > .05f*(to-from)
                        || !connected(g, w, h, x, from, to, gap, a.stemDirection(), drift)) continue;
            }
            if (fixed == null) fixed = new ArrayList<>(notes);
            fixed.set(i, a.withClef(ScoreNoteEvent.CLEF_BASS).withCrossedUpperDyad(owner));
            fixed.set(mate, b.withClef(ScoreNoteEvent.CLEF_BASS).withCrossedUpperDyad(owner));
        }
        return fixed == null ? page : page.withNotes(fixed, IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    private static boolean quarter(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && n.augmentationDots() == 0
                && n.tupletDivisor() == 1 && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && !n.crossStaffBeam()
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && !ScoreNoteTiming.grace(n);
    }

    private static boolean connected(byte[] g, int w, int h, float x, int first, int last,
            float gap, int sign, float drift) {
        if (first < 0 || last >= h || last-first < 4*gap || x < gap || x+gap >= w
                || x+drift < gap || x+drift+gap >= w) return false;
        float slope = drift/(last-first);
        for (int dx = Math.round(.4f*gap); dx <= .75f*gap; dx++) {
            int hits = 0, clear = 0, missed = 0, start = Math.round(x)+sign*dx;
            int side = Math.round(.2f*gap);
            for (int y = first; y <= last; y++) {
                int u = drift == 0 ? start : Math.round(x+slope*(last-y))+sign*dx;
                int offset = y*w+u;
                if ((g[offset]&255) < 185) {
                    hits++;
                    missed = 0;
                    if ((g[offset-side]&255) > 185 && (g[offset+side]&255) > 185) clear++;
                } else if (++missed > .33f*gap) break;
            }
            if (hits >= .93f*(last-first+1) && clear >= .6f*(last-first)) return true;
        }
        return false;
    }

    // Two ledger rules above a low head locate the space below the second.
    // Neither a single rule nor a slur touching one side is sufficient.
    static boolean ledgerPair(byte[] g,int w,int x,int y,int r) {
        return rows(g,w,x,y,r,-1,.38f,.85f) >= .16f*r
                && rows(g,w,x,y,r,-1,1.38f,1.97f) >= .16f*r
                && rows(g,w,x,y,r,-1,.92f,1.25f) == 0;
    }

    private static int rows(byte[] g,int w,int x,int y,int r,int inward,float from,float to) {
        int hits=0;
        for (int v=Math.round(from*r);v<=Math.round(to*r);v++) {
            int dark=0;
            int row=(y+inward*v)*w;
            for (int u=x-r;u<=x+r;u++) if ((g[row+u]&255)<160) dark++;
            if (dark>=1.75f*r) hits++;
        }
        return hits;
    }

    // At the staff edge the right edge of an open head can join a ledger
    // line via the stem. A filled note would extend to either side of that
    // stem. Require an empty channel and both physical rules.
    private static ScorePageInterpretation rim(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> lines) {
        var notes = page.notes();
        var clock = page.clockContextSource();
        for (int i=0; i<notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffStep() != -1 || n.staffCount() != lines.size() || n.stemDirection() != 1
                    || n.beamCount() != 0 || n.augmentationDots() != 0 || n.unbeamedDurationBeats() != 1
                    || n.tupletDivisor() != 1 || n.articulations() != 0 || n.crossStaffBeam() || n.boundaryTies() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tiedFromPrevious()
                    || n.followingRestBeats() != 0 || n.leadingRestBeats() != 0 || clock.ownsNote(i)) continue;
            int r = Math.round(lines.get(n.staffIndex()).gap());
            if (r < 10 || r > 25) continue;
            var bar = page.measures().get(n.measureIndex());
            float width = (bar.right()-bar.left())*w;
            int x = Math.round(bar.left()*w+n.positionInMeasure()*width), y = Math.round(n.pageY()*h);
            int upper = -1, lower = -1;
            for (int j=0; j<notes.size(); j++) {
                var p = notes.get(j);
                if (j == i || p.staffIndex() != n.staffIndex() || p.measureIndex() != n.measureIndex()) continue;
                float dx = (n.positionInMeasure()-p.positionInMeasure())*width;
                if (Math.abs(dx) > r) continue;
                if (dx < .3f*r || dx > .75f*r || p.stemDirection() != 1 || p.augmentationDots() != 1
                        || p.unbeamedDurationBeats() != 2 || p.beamCount() != 0 || p.tupletDivisor() != 1
                        || p.tiedFromPrevious() || p.boundaryTies() != 0 || p.crossStaffBeam() || clock.ownsNote(j)) {
                    upper = -1;
                    break;
                }
                if (p.staffStep() == 1 && upper < 0) upper = j;
                else if (p.staffStep() == -3 && lower < 0) lower = j;
                else { upper = -1; break; }
            }
            if (upper < 0 || lower < 0) continue;
            var a = notes.get(upper);
            var b = notes.get(lower);
            if (Math.abs(a.positionInMeasure()-b.positionInMeasure())*width > .2f*r
                    || !bareBetween(g,w,h,x,y,r,a.pageY()*h,b.pageY()*h)) continue;
            var fixed = new ArrayList<>(notes);
            fixed.set(upper,a.withStaffStep(0));
            fixed.remove(i);
            var drop = new BitSet();
            drop.set(i);
            return page.withNotes(fixed,IntStream.range(0,notes.size()).filter(j -> !drop.get(j)).boxed().toList())
                    .withClockContextSource(clock.withoutUnownedNotes(drop));
        }
        return page;
    }

    static boolean bareBetween(byte[] g,int w,int h,int x,int y,int r,float top,float bottom) {
        if (x < 2*r || x+3*r >= w || y < 2*r || y+2*r >= h) return false;
        int staff = -1, ledger = -1;
        for (int v=y-r; v<=y+r; v++) {
            int left=0, right=0, far=0;
            for (int u=1; u<=r; u++) {
                if ((g[v*w+x-u]&255) < 165) left++;
                if ((g[v*w+x+u]&255) < 165) right++;
                if ((g[v*w+x+r+u]&255) < 165) far++;
            }
            if (v < y-r/4 && left+right+far >= 2.8f*r) staff = v;
            if (v > y+r/4 && left >= .9f*r && right >= .5f*r && far < .2f*r && ledger < 0) ledger = v;
        }
        if (staff < 0 || ledger-staff < .7f*r || ledger-staff > 1.25f*r
                || Math.abs(staff-top) > .47f*r || bottom-ledger < .45f*r || bottom-ledger > 1.1f*r) return false;
        int bare = 0;
        for (int v=staff+1; v<ledger; v++) {
            int spread = 0;
            for (int u=x+r/3; u<=x+r; u++) if ((g[v*w+u]&255) < 165) spread++;
            if (spread == 0 && (g[v*w+x]&255) < 165) bare++;
        }
        return bare >= .55f*r;
    }
}
