// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** A repeated quarter rest can split into spurious heads at each bend. */
final class RepeatedRestBlocks {
    private RepeatedRestBlocks() {}
    private record Mark(int m,int hand,int x,int y,float gap) {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staff) {
        int count=staff.size();
        if (count<3 || count>8 || page.measures().size()>32 || page.notes().size()>1024
                || w<1 || h<1 || g==null || g.length!=(long)w*h) return page;
        if (page.openingPickup() || page.meterChanges().stream().anyMatch(m -> m.numerator()!=4 || m.denominator()!=4))
            return page;
        int hint=0;
        for (var n:page.notes()) if (weak(n) && n.stemDirection()==0 && n.staffCount()==count) hint|=1<<n.staffIndex();
        if (Integer.bitCount(hint)<2) return page;
        var all=new ArrayList<Mark>();
        for (int m=0;m<page.measures().size();m++) {
            var b=page.measures().get(m);
            int left=Math.round(b.left()*w),right=Math.round(b.right()*w);
            if (left<0 || right>w) continue;
            for (var s:staff) {
                float gap=s.gap();
                if (!(gap>=12 && gap<=28 && right-left>6*gap) || s.count()!=count) continue;
                int r=Math.round(gap), y0=Math.round((s.top()+s.bottom())*.5f);
                if (y0<3*r || y0+3*r>=h) continue;
                int y=y0, peak=0;
                for (int v=y0-r*2/3;v<=y0+r*2/3;v++) {
                    int total=0;
                    for (int x=left;x<right;x+=2) total+=255-(g[v*w+x]&255);
                    if (total>peak) {peak=total;y=v;}
                }
                int prior=left-2*r, best=0;
                for (int x=left+r;x<right-r;x++) {
                    for (int v=y-r/7; v<=y+r/7; v++) {
                        int value=match(g,w,x,v,r);
                        if (value<13) continue;
                        if (x-prior<.7f*gap) {
                            if (value<=best) continue;
                            all.remove(all.size()-1);
                        }
                        all.add(new Mark(m,s.index(),x,y,gap));
                        best=value;
                        prior=x;
                    }
                }
            }
        }
        var drop=new BitSet();
        var rests=new ArrayList<>(page.rests());
        var proved=new ArrayList<Mark>();
        int aligned=0;
        for (var mark:all) {
            var bar=page.measures().get(mark.m);
            float width=(bar.right()-bar.left())*w;
            int hands=0;
            for (var other:all) if (other.m==mark.m && Math.abs(other.x-mark.x)<.75f*mark.gap)
                hands|=1<<other.hand;
            boolean consensus=Integer.bitCount(hands)>=2;

            boolean alias=false;
            for (var n:page.notes()) if (n.staffIndex()==mark.hand && n.measureIndex()==mark.m
                    && Math.abs(bar.left()*w+n.positionInMeasure()*width-mark.x)<.68f*mark.gap
                    && (weak(n) || shortBend(n,g,w,h,mark,Integer.bitCount(hands)>=3))) alias=true;
            if (!alias && !consensus) continue;
            boolean conflict=false;
            var found=new BitSet();
            for (int i=0;i<page.notes().size();i++) {
                var n=page.notes().get(i);
                if (n.staffIndex()!=mark.hand || n.measureIndex()!=mark.m
                        || Math.abs(bar.left()*w+n.positionInMeasure()*width-mark.x)>.68f*mark.gap) continue;
                if (alias && n.staffCount()==count && n.staffStep()>=1 && n.staffStep()<=6 && safe(n)
                        && !page.clockContextSource().ownsNote(i)) found.set(i);
                else conflict=true;
            }
            if (conflict) continue;
            int seen=-1;
            for (int i=0;i<rests.size();i++) {
                var r=rests.get(i);
                if (r.measureIndex()!=mark.m || r.staffIndex()!=mark.hand
                        || Math.abs(bar.left()*w+r.positionInMeasure()*width-mark.x)>.8f*mark.gap) continue;
                if (seen!=-1 || r.durationBeats()>1 || page.clockContextSource().ownsRest(i,mark.m)) conflict=true;
                seen=i;
            }
            if (conflict) continue;
            var rest=new ScoreRestEvent(mark.m,(mark.x-bar.left()*w)/width,mark.y/(float)h,
                    3f*mark.gap/h,mark.hand,count,1);
            if (seen>=0) rests.set(seen,rest);
            else rests.add(rest);
            drop.or(found);
            proved.add(mark);
            if (Integer.bitCount(hands)>=3) aligned++;
        }
        if (aligned<6 || drop.cardinality()<2) return page;
        // In a four-beat lane with alternating attacks and quarter rests, one
        // unopposed chord before each rest fixes its own duration. Do not move a
        // syncopation or replace an explicit multi-voice or dotted value.
        var resolved=new ArrayList<>(page.notes());
        var omit=new BitSet();
        for (var sign:proved) {
            var bar=page.measures().get(sign.m);
            float span=(bar.right()-bar.left())*w;
            float left=bar.left()*w;
            float slot=(sign.x-left)/span;
            if (!(slot>.18f && slot<.45f || slot>.68f && slot<.92f)) continue;
            boolean second=slot>.5f;
            if (second && proved.stream().noneMatch(p -> p.m==sign.m && p.hand==sign.hand && p.x<sign.x-.29f*span)) continue;
            float start=left+(second?.44f:0f)*span;
            float first=Float.NaN;
            boolean reject=false;
            var chord=new BitSet();
            for (int i=0;i<resolved.size();i++) {
                var n=resolved.get(i);
                if (drop.get(i) || n.measureIndex()!=sign.m || n.staffIndex()!=sign.hand) continue;
                float x=left+n.positionInMeasure()*span;
                if (x<start || x>sign.x) continue;
                if (Float.isNaN(first)) first=x;
                if (n.staffCount()!=count || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                        || Math.abs(first-x)>.5f*sign.gap || sign.x-x<1.7f*sign.gap || n.tupletDivisor()!=1
                         || n.augmentationDots()!=0 || n.unbeamedDurationBeats()>1 || n.tiedFromPrevious()
                         || n.leadingRestBeats()!=0 || page.clockContextSource().ownsNote(i)) reject=true;
                chord.set(i);
            }
            if (reject || chord.isEmpty()) continue;
            for (int i=chord.nextSetBit(0);i>=0;i=chord.nextSetBit(i+1)) {
                var n=resolved.get(i);
                resolved.set(i,n.withBeamAndStem(0,n.stemDirection(),1).withFollowingRest(1));
            }
            for (int i=0;i<page.rests().size();i++) {
                var r=page.rests().get(i);
                if (r.measureIndex()==sign.m && r.staffIndex()==sign.hand && r.durationBeats()<=.25
                        && Math.abs(r.pageY()*h-sign.y)>3*sign.gap
                        && Math.abs(left+r.positionInMeasure()*span-first)<1.25f*sign.gap
                        && !page.clockContextSource().ownsRest(i,sign.m)) omit.set(i);
            }
        }
        for (int i=omit.length()-1;i>=0;i=omit.previousSetBit(i-1)) rests.remove(i);
        var fixed=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        for (int i=0;i<page.notes().size();i++) if (!drop.get(i)) {
            fixed.add(resolved.get(i));
            owners.add(i);
        }
        return page.withNotes(fixed,owners).withRests(rests).withClockContextSource(
                page.clockContextSource().withoutUnownedNotes(drop).withoutRestAliases(omit).withRestCount(rests.size()));
    }

    // A rest bend can carry a spurious flag. A real stem extends past the
    // corresponding tip of the glyph, on the opposite side for a downstem.
    private static boolean shortBend(ScoreNoteEvent n, byte[] g, int w, int h, Mark mark, boolean aligned) {
        boolean down = n.staffStep()==5 && n.stemDirection()==-1 && (n.beamCount()==1 || n.beamCount()==2);
        boolean low = aligned && n.staffStep()==1 && n.stemDirection()==1 && n.beamCount()==1;
        boolean mid = aligned && n.staffStep()==3 && n.stemDirection()==0
                && (n.beamCount()==2 || n.beamCount()==3);
        if (!down && !mid && !low && (n.staffStep()!=2 || n.stemDirection()!=1 || n.beamCount()!=1)) return false;
        if (!safe(n) || n.crossStaffBeam() || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0) return false;
        int from=Math.round(mark.y+(down ? 1.25f : -2)*mark.gap);
        int to=Math.round(mark.y+(down ? 2.55f : -.6f)*mark.gap);
        if (from<0 || to>=h) return false;
        for (int i=0; i<=mark.gap; i++) {
            int x=down ? mark.x-i : mark.x+i;
            if (x<0 || x>=w) return false;
            int dark=0;
            for (int y=from; y<to; y++) if ((g[y*w+x]&255)<165) dark++;
            if (dark>.8f*(to-from)) return false;
        }
        return true;
    }
    private static boolean weak(ScoreNoteEvent n) {
        return n.staffStep()==2 && n.beamCount()>0 && (n.stemDirection()==0 || (n.stemDirection()>0 && n.beamCount()>=2)) && safe(n);
    }

    private static boolean safe(ScoreNoteEvent n) {
        return n.kind()==ScoreNoteEvent.Kind.PITCHED && n.visualSize()==ScoreNoteEvent.VisualSize.FULL
                && n.tupletDivisor()==1 && !n.tiedFromPrevious() && n.boundaryTies()==0 && n.augmentationDots()==0
                && n.articulations()==0 && n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    private static final float[][] SOLID={{.06f,-.62f},{.19f,-.43f},{0,-.4f},{0,.35f},{-.09f,.71f},{0,.65f},{-.1f,1.3f}};
    private static final float[][] EDGE={{.4f,-.52f},{.45f,-.41f},{-.3f,.7f},{-.4f,.72f},{-.22f,1.23f},{.03f,1.23f},{-.15f,-.40f}};
    private static final float[][] WHITE={{-.67f,-.56f},{-.8f,.4f},{.85f,-.51f},{.8f,.45f},{.65f,1.43f},{-.76f,1.43f},{0,-1.71f},{0,1.76f}};

    private static int match(byte[] g,int w,int x,int y,int r) {
        if ((g[(y+r/3)*w+x]&255)>165 && (g[(y-r/3)*w+x]&255)>165) return 0;
        int solid=hits(SOLID,g,w,x,y,r);
        if (solid<6) return 0;
        int noise=hits(WHITE,g,w,x,y,r);
        if (noise>1) return 0;
        return solid+hits(EDGE,g,w,x,y,r)-noise;
    }

    private static int hits(float[][] points,byte[] g,int w,int x,int y,int r) {
        int count=0;
        for (float[] p:points) if ((g[(y+Math.round(r*p[1]))*w+x+Math.round(r*p[0])]&255)<165) count++;
        return count;
    }
}
