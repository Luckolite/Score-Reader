// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Separate a flat bowl from a neighboring head or from the second upright of a natural. */
final class EnsembleAccidentalShapes {
    private EnsembleAccidentalShapes() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page,byte[] labels,byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes=page.notes();
        if (staffs.size()<3 || staffs.size()>8 || notes.size()>1024 || labels==null || g==null
                || w<1 || h<1 || g.length!=(long)w*h || labels.length!=g.length) return page;
        var fixed=new ArrayList<>(notes);
        var drop=new BitSet();
        boolean changed=false;
        var pending=new BitSet();
        int matchingHands=0;
        for (int i=0; i<notes.size(); i++) {
            var n=notes.get(i);
            if (n.staffCount()!=staffs.size() || n.stemDirection()==0 || n.tiedFromPrevious() || n.boundaryTies()!=0
                    || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                    || n.writtenAccidental()!=-1 && n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY && n.writtenAccidental()!=1
                    || page.clockContextSource().ownsNote(i)) continue;
            var bar=page.measures().get(n.measureIndex());
            int r=Math.round(staffs.get(n.staffIndex()).gap());
            float width=(bar.right()-bar.left())*w;
            int x=Math.round(bar.left()*w+n.positionInMeasure()*width), y=Math.round(n.pageY()*h);
            if (r<12 || r>30 || x<3*r || x>=w || y<2*r || y+2*r>=h) continue;
            int sign=shape(labels,g,w,x,y,r);
            if (n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_SHARP
                    || sign==ScoreNoteEvent.ACCIDENTAL_FROM_KEY && n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                int target=n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_SHARP
                        ? ScoreNoteEvent.ACCIDENTAL_NATURAL : ScoreNoteEvent.ACCIDENTAL_FLAT;
                if (shape(labels,g,w,x,y,r,true)==target) pending.set(i);
                continue;
            }
            if (sign==ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            if (sign==ScoreNoteEvent.ACCIDENTAL_FLAT && sign==n.writtenAccidental())
                matchingHands |= 1<<n.staffIndex();
            if (sign!=n.writtenAccidental()) {
                fixed.set(i,n.withWrittenAccidental(sign));
                changed=true;
            }
            if (sign!=ScoreNoteEvent.ACCIDENTAL_FLAT) continue;
            for (int j=0;j<notes.size();j++) {
                var p=notes.get(j);
                if (i==j || p.staffIndex()!=n.staffIndex() || p.measureIndex()!=n.measureIndex()
                        || p.tiedFromPrevious() || p.staffCount()!=n.staffCount() || page.clockContextSource().ownsNote(j)) continue;
                float dx=(n.positionInMeasure()-p.positionInMeasure())*width;
                if (p.staffStep()==n.staffStep() && p.stemDirection()==0 && dx>.94f*r && dx<1.6f*r
                        && p.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY && p.boundaryTies()==0
                        && p.augmentationDots()==0 && p.articulations()==0) drop.set(j);
                if (p.staffStep()==n.staffStep()+2 && p.stemDirection()==n.stemDirection() && Math.abs(dx)<.2f*r
                        && p.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FLAT && p.pageY()*h>=2*r && p.pageY()*h+2*r<h
                        && shape(labels,g,w,x,Math.round(p.pageY()*h),r)==ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                    fixed.set(j,p.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
                    changed=true;
                }
            }
        }
        // Validate against independent flat readings in the same print before
        // trusting partial bowls or correcting a natural.
        if (Integer.bitCount(matchingHands)<2) return page;
        // Consult only independent readings, including those made later in this pass.
        for (int i=pending.nextSetBit(0); i>=0; i=pending.nextSetBit(i+1)) {
            var n=notes.get(i);
            var bar=page.measures().get(n.measureIndex());
            float width=(bar.right()-bar.left())*w;
            int target=n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_SHARP
                    ? ScoreNoteEvent.ACCIDENTAL_NATURAL : ScoreNoteEvent.ACCIDENTAL_FLAT;
            for (int j=0;j<fixed.size();j++) {
                var p=fixed.get(j);
                if (pending.get(j) || drop.get(j) || p.measureIndex()!=n.measureIndex()
                        || p.staffIndex()==n.staffIndex() || p.kind()!=ScoreNoteEvent.Kind.PITCHED
                        || p.writtenAccidental()!=target || Math.abs(p.positionInMeasure()-n.positionInMeasure())*width
                        >= .45f*staffs.get(n.staffIndex()).gap()) continue;
                fixed.set(i,n.withWrittenAccidental(target));
                changed=true;
                break;
            }
        }
        if (!changed && drop.isEmpty()) return page;
        var owners=new ArrayList<Integer>();
        var result=new ArrayList<ScoreNoteEvent>();
        for (int i=0;i<fixed.size();i++) if (!drop.get(i)) {
            owners.add(i);
            result.add(fixed.get(i));
        }
        return page.withNotes(result,owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(drop));
    }

    private static int shape(byte[] labels,byte[] g,int w,int x,int y,int r) {
        return shape(labels,g,w,x,y,r,false);
    }

    // A shorter left stroke is credible only with an aligned sign on another staff.
    private static int shape(byte[] labels,byte[] g,int w,int x,int y,int r,boolean clipped) {
        int from=x-Math.round(2.4f*r),to=x-Math.round(.85f*r),support=0;
        for (int v=y-r;v<=y+.75f*r;v++)
            for (int u=from;u<to;u++) if (labels[v*w+u]==OmrMeasurePostProcessor.CLEF_OR_KEY) support++;
        if (support<.28f*r*r) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        int total=0,members=0;
        for (int u=from;u<=x-1.4f*r;u++) {
            int gaps=0;
            for (int v=y-Math.round((clipped && support>.95f*r*r ? .56f : 1.55f)*r);v<y+r/2;v++) if ((g[v*w+u]&255)>=165) gaps++;
            if (gaps<=(clipped ? Math.round(.25f*r) : 1)) {total+=u; members++;}
        }
        if (members<2 || members>.65f*r) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        int spine=Math.round(total/(float)members),solid=0,bowl=0,vertical=0;
        for (int u=spine+Math.round(.32f*r);u<=spine+.76f*r;u++) {
            int gaps=0;
            for (int v=y-Math.round(.38f*r);v<=y+1.25f*r;v++) {
                if ((g[v*w+u]&255)>=165) gaps++;
                else if (v<=y+.1f*r) solid++;
                if (v<=y+.5f*r && labels[v*w+u]==OmrMeasurePostProcessor.CLEF_OR_KEY) bowl++;
            }
            if (gaps==0) vertical++;
        }
        if (solid<(clipped && vertical>=2 ? .10f : .15f)*r*r || bowl<.05f*r*r) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        if (clipped && support>.95f*r*r && (density(g,w,spine,spine,y,r,.9f,1.4f)>.4f
                || density(g,w,spine,spine,y,r,-1.4f,-1.0f)>.25f || vertical<2)) return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        if (vertical>=2 && support>.95f*r*r) return ScoreNoteEvent.ACCIDENTAL_NATURAL;
        return vertical==0 ? ScoreNoteEvent.ACCIDENTAL_FLAT : ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    // A natural has a second upright extending below the head. A flat has
    // an open space below the bowl. Check the printed tails independently
    // of the symbol mask when this print contains several explicit signs.
    static ScorePageInterpretation recheck(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() < 3 || staffs.size() > 8 || notes.size() > 1024 || g == null
                || w < 1 || h < 1 || g.length != (long)w*h) return page;
        int signed = 0, naturalHands = 0, flatHands = 0;
        for (var n : notes) {
            if (n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT) flatHands |= 1 << n.staffIndex();
            else if (n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL) naturalHands |= 1 << n.staffIndex();
            else continue;
            signed++;
        }
        if (signed < 3 || Integer.bitCount(flatHands | naturalHands) < 2) return page;
        var naturals = Integer.bitCount(naturalHands) < 3 || staffs.size() < 4 ? List.<ScoreNoteEvent>of()
                : notes.stream().filter(n -> n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL).toList();
        List<ScoreNoteEvent> changes = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size() || n.stemDirection() == 0 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || page.clockContextSource().ownsNote(i))
                continue;
            int a = n.writtenAccidental();
            if (a != -1 && a != 0 && a != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            var bar = page.measures().get(n.measureIndex());
            int r = Math.round(staffs.get(n.staffIndex()).gap());
            float width = w*(bar.right()-bar.left());
            if (a == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                if (naturals.isEmpty()) continue;
                int hands = 0;
                for (var p : naturals) {
                    if (p.measureIndex() == n.measureIndex() && p.staffIndex() != n.staffIndex()
                            && Math.abs(n.positionInMeasure()-p.positionInMeasure())*width < .55f*r)
                        hands |= 1 << p.staffIndex();
                }
                if (Integer.bitCount(hands) < 3) continue;
            }
            int x = Math.round(bar.left()*w + width*n.positionInMeasure()), y = Math.round(n.pageY()*h);
            int sign = signed >= 4 ? upright(g,w,h,x,y,r) : ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
            if (a == ScoreNoteEvent.ACCIDENTAL_FLAT && sign == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && n.staffStep() < 0 && n.beamCount() >= 2 && n.stemDirection() > 0
                    && upright(g,w,h,x,y,r+1) == 0 && upright(g,w,h,x,y,r+2) == 0)
                sign = ScoreNoteEvent.ACCIDENTAL_NATURAL;
            if (sign == a || sign == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || a == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && sign != ScoreNoteEvent.ACCIDENTAL_NATURAL) continue;
            if (changes == null) changes = new ArrayList<>(notes);
            changes.set(i,n.withWrittenAccidental(sign));
        }
        return changes == null ? page : page.withNotes(changes,
                java.util.stream.IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    static int upright(byte[] g, int w, int h, int x, int y, int r) {
        int sign = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        if (r < 10 || r > 28 || x < 3*r || x >= w || y < 2*r || y+2*r >= h) return sign;
        for (int l = x-Math.round(2.05f*r); l < x-Math.round(1.4f*r); l++) {
            if (density(g,w,l,l,y,r,-1.5f,-.45f) < .82f) continue;
            for (int t = l+Math.round(.4f*r); t < Math.min(l+Math.round(.72f*r), x-Math.round(.8f*r)); t++) {
                if (density(g,w,t,t,y,r,.55f,1.58f) > .86f && density(g,w,l,l,y,r,.85f,1.48f) < .5f
                        && density(g,w,t,t,y,r,-1.5f,-1) < .51f && density(g,w,l,t,y,r,.3f,.78f) > .5f
                        && density(g,w,l,t,y,r,-.8f,-.3f) > .5f) return ScoreNoteEvent.ACCIDENTAL_NATURAL;
                if (density(g,w,l,l,y,r,-1.6f,.13f) < .9f || density(g,w,t,t,y,r,-.38f,.02f) < .6f
                        || density(g,w,l+2,t,y,r,-.53f,.25f) <= .4f || density(g,w,l+2,t,y,r,-1.28f,-.62f) >= .47f
                        || density(g,w,l+2,t,y,r,.24f,.73f) <= .26f) continue;
                int u = l;
                while (u <= t && density(g,w,u,u,y,r,.78f,1.66f) < .5f) u++;
                if (u > t) sign = ScoreNoteEvent.ACCIDENTAL_FLAT;
            }
        }
        return sign;
    }

    private static float density(byte[] g,int w,int l,int t,int y,int r,float start,float stop) {
        int hits = 0, from = y + Math.round(start*r), to = y + Math.round(stop*r);
        for (int v = from; v < to; v++)
            for (int u = l; u <= t; u++) if ((g[v*w+u]&255) < 165) hits++;
        return (float)hits/((to-from)*(t-l+1));
    }
}
