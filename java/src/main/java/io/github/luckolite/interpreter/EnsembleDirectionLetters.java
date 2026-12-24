// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Large italic dynamics and repeated technique text can supply misleading head shapes. */
final class EnsembleDirectionLetters {
    private EnsembleDirectionLetters() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page,byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes=page.notes();
        int count=staffs.size();
        if (count<2 || count==2 && page.dynamicChanges().isEmpty() || count>8 || notes.size()>1024 || g==null || w<1 || h<1 || g.length!=(long)w*h) return page;
        var remove=new BitSet();
        var dynamics=new BitSet();
        int hands=0;
        for (int i=0; i<notes.size(); i++) {
            var n=notes.get(i);
            if (n.staffCount()!=count || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || n.tiedFromPrevious() || n.boundaryTies()!=0
                    || n.augmentationDots()!=0 || n.articulations()!=0 || n.tupletDivisor()!=1
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.stemDirection()>0 || page.clockContextSource().ownsNote(i)) continue;
            var bar=page.measures().get(n.measureIndex());
            var s=staffs.get(n.staffIndex());
            float gap=s.gap();
            if (!(gap>=12 && gap<=30)) continue;
            int x=Math.round(w*(bar.left()+n.positionInMeasure()*(bar.right()-bar.left())));
            int y=Math.round(n.pageY()*h);
            if (count == 2) {
                if (n.staffIndex() == 0 && n.staffStep() <= 1 && n.stemDirection() == 0
                        && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && !n.crossStaffBeam()
                        && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0 && n.harmonicSemitones() == 0
                        && n.openStringTouch() == null && n.octaveShift() == 0 && !n.compactOpening()
                        && italicPiano(g, w, h, x, y, gap)
                        && notes.stream().noneMatch(p -> p != n && p.staffIndex() == n.staffIndex()
                            && p.measureIndex() == n.measureIndex())
                        && page.dynamicChanges().stream().anyMatch(d -> d.staffCount() == 2
                            && d.staffIndex() == n.staffIndex() && d.measureIndex() == n.measureIndex()
                            && d.direction() == 0 && d.decibels() == -8
                            && Math.abs(d.positionInMeasure() - n.positionInMeasure()) * (bar.right() - bar.left()) * w < 3 * gap))
                    remove.set(i);
                continue;
            }
            // A detached low fragment can borrow both beams of the real head above.
            // Require the complete slanted pair and an independent upstem in its column.
            if (n.staffStep() <= -2 && n.staffStep() >= -5 && n.stemDirection() == 0
                    && n.beamCount() == 2 && !n.crossStaffBeam() && n.harmonicSemitones() == 0
                    && n.openStringTouch() == null && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                    && doubleF(g,w,h,x,y,gap) && notes.stream().anyMatch(a ->
                        a.measureIndex() == n.measureIndex() && a.staffIndex() == n.staffIndex()
                        && a.staffStep() >= n.staffStep() + 3 && a.stemDirection() == 1
                        && (a.beamCount() == n.beamCount() || a.beamCount() == 1 && detached(g,w,x,y,gap))
                        && a.kind() == ScoreNoteEvent.Kind.PITCHED
                        && Math.abs(a.positionInMeasure()-n.positionInMeasure()) * (bar.right()-bar.left()) * w < .3f*gap))
                remove.set(i);
            if (n.staffStep()<=-2 && n.staffStep()>=-5 && n.beamCount()<=1
                    && doubleF(g,w,h,x,y,gap)) {
                dynamics.set(i);
                hands|=1<<n.staffIndex();
            }
            if (n.staffStep()>=9 && n.stemDirection()==0 && n.beamCount()==0 && n.unbeamedDurationBeats()==1
                    && n.positionInMeasure()<=.3f && word(g,w,h,x,y,gap,true)) {
                int peers=0;
                for (var p:staffs) if (p.index()!=s.index()
                        && word(g,w,h,x,Math.round(p.top()-1.1f*p.gap()),p.gap(),false)) peers++;
                if (peers>=2) remove.set(i);
            }
        }
        if (Integer.bitCount(hands)>=2) remove.or(dynamics);
        else if (dynamics.cardinality() >= 2) {
            // Both hooks of one italic pair can be read as heads. Require
            // the stemless hook to borrow an independently beamed upstem.
            for (int i = dynamics.nextSetBit(0); i >= 0; i = dynamics.nextSetBit(i+1)) {
                var a = notes.get(i);
                if (a.stemDirection() != -1 || a.beamCount() != 0 || a.unbeamedDurationBeats() != 1
                        || !unmarked(a)) continue;
                var bar = page.measures().get(a.measureIndex());
                float width = (bar.right() - bar.left()) * w;
                float gap = staffs.get(a.staffIndex()).gap();
                for (int j = dynamics.nextSetBit(i+1); j >= 0; j = dynamics.nextSetBit(j+1)) {
                    var b = notes.get(j);
                    float dx = (b.positionInMeasure() - a.positionInMeasure()) * width;
                    if (b.measureIndex() != a.measureIndex() || b.staffIndex() != a.staffIndex()
                            || b.staffStep() != a.staffStep() || b.stemDirection() != 0 || b.beamCount() != 1
                            || !unmarked(b) || dx < .85f*gap || dx > 1.75f*gap
                            || Math.abs(b.pageY()-a.pageY())*h > .3f*gap) continue;
                    if (notes.stream().anyMatch(n -> n.measureIndex() == b.measureIndex()
                            && n.staffIndex() == b.staffIndex() && n.staffCount() == count
                            && n.stemDirection() == 1 && n.beamCount() > 0 && n.staffStep() >= b.staffStep()+3
                            && Math.abs(n.positionInMeasure()-b.positionInMeasure())*width < .3f*gap)) {
                        remove.set(i);
                        remove.set(j);
                        break;
                    }
                }
            }
        }
        if (remove.isEmpty()) return page;
        var fixed=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        for (int i=0;i<notes.size();i++) if (!remove.get(i)) {
            fixed.add(notes.get(i));
            owners.add(i);
        }
        return page.withNotes(fixed,owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(remove));
    }

    private static boolean unmarked(ScoreNoteEvent n) {
        return n.leadingRestBeats() == 0 && n.followingRestBeats() == 0 && !n.crossStaffBeam()
                && n.harmonicSemitones() == 0 && n.openStringTouch() == null;
    }

    // A staff rule can cut through the bowl. Follow both italic edges,
    // then require just the descending left stroke below the baseline.
    private static boolean italicPiano(byte[] ink, int w, int h, int x, int y, float gap) {
        if (x < 2 * gap || x + gap >= w || y < gap || y + 2.5f * gap >= h) return false;
        int bowl = 0, tail = 0;
        for (int j = 1; j <= 19; j++) {
            int start = Math.round(y + j * .1f * gap) * w + Math.round(x - j * .036f * gap);
            if ((ink[start - Math.round(.65f * gap)] & 255) > 155) continue;
            boolean right = (ink[start + Math.round(.2f * gap)] & 255) < 155;
            boolean center = (ink[start - Math.round(.25f * gap)] & 255) < 155;
            if (j <= 9 && right && !center) bowl++;
            if (j >= 14 && !right && !center) tail++;
        }
        if (bowl < 5 || tail < 5) return false;
        for (int edge : new int[]{-2, 12}) {
            boolean closed = false;
            for (int j = edge - 2; j <= edge + 2; j++) {
                int u = Math.round(x - (j * .036f + .25f) * gap);
                if ((ink[Math.round(y + j * .1f * gap) * w + u] & 255) < 155) closed = true;
            }
            if (!closed) return false;
        }
        return true;
    }

    static boolean word(byte[] g,int w,int h,int x,int y,float gap,boolean strict) {
        int l=Math.round(x-5.5f*gap),r=Math.round(x+2*gap);
        int t=Math.round(y-2.1f*gap),b=Math.round(y+.83f*gap);
        if (l<0 || r>=w || t<0 || b>=h) return false;
        int[] hits=new int[3];
        new PrintedInkComponents().scan(g,w,l,t,r,b,165,(left,top,right,bottom,n)-> {
            if (left<=l || top<=t || right>=r || bottom>=b || bottom-top<.75f*gap || bottom-top>2*gap
                    || right-left<.45f*gap || right-left>3.2f*gap || bottom<y-.15f*gap) return true;
            hits[0]++;
            hits[1]+=right-left;
            if (left<=x && right>x && top<=y && bottom>y) hits[2]++;
            return true;
        });
        return hits[0]>=2 && hits[1]>(strict ? 3.3f : 2.05f)*gap && (!strict || hits[2]>0);
    }

    // Ink borrowed from an upper beam may have confused the flag count.
    // Require a blank horizontal band separating the double forte from the chord.
    private static boolean detached(byte[] g, int w, int x, int y, float gap) {
        int half = Math.round(.7f*gap);
        if (x < half || x+half >= w || y < gap || y >= g.length/w) return false;
        int empty = 0;
        rows: for (int v = y-Math.round(.85f*gap); v <= y-.35f*gap; v++) {
            for (int u=x-half; u<=x+half; u++) if ((g[v*w+u]&255)<165) {
                empty = 0;
                continue rows;
            }
            if (++empty >= .1f*gap) return true;
        }
        return false;
    }



    static boolean doubleF(byte[] g,int w,int h,int x,int y,float gap) {
        int l=Math.round(x-4.5f*gap),r=Math.round(x+3*gap);
        int t=Math.round(y-1.5f*gap),b=Math.min(h,Math.round(y+3*gap));
        if (l<0 || r>=w || t<0 || b<=t) return false;
        return !new PrintedInkComponents().scan(g,w,l,t,r,b,165,(left,top,right,bottom,n)-> {
            if (left<=l || top<=t || right>=r || x<left || x>=right || y<top || y>=bottom
                    || bottom-top<2.25f*gap || bottom-top>3.5f*gap || right-left<3*gap || right-left>4.4f*gap) return true;
            int first=-1,last=-1,hits=0;
            for (int v=top+Math.round(1.2f*gap); v<top+2*gap && v<bottom; v++) {
                int a=-1,d=-1;
                for (int u=left;u<right;u++) {
                    int start=u;
                    while (u<right && (g[v*w+u]&255)<165) u++;
                    if (u-start<.30f*gap || u-start>.95f*gap) continue;
                    if (a<0) a=start;
                    else d=start;
                }
                if (a<0 || d-a<.86f*gap || d-a>1.75f*gap) continue;
                if (first<0) first=a;
                last=a;
                hits++;
            }
            return hits<.45f*gap || first-last<.13f*gap;
        });
    }
}
