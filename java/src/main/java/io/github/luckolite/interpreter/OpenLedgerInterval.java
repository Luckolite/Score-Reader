// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Recover a missing lower-staff half chord when one counter lies on the
 * first upper ledger and the top staff rule splits the second counter. Each head, the
 * shared bare shaft and the simultaneous attack need independent evidence. */
final class OpenLedgerInterval {
    private OpenLedgerInterval() {}
    record Pair(int x,int upper,int lower) {}
    private record Pocket(int x,int y) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score,byte[] gray,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes=score.notes();
        if (staffs==null || staffs.size()<2 || gray==null || gray.length!=(long)w*h
                || notes.isEmpty() || notes.size()>2048 || score.measures().size()>256
                || score.clockContextSource().noteCount()!=notes.size() || !score.multiRestGroups().isEmpty()
                || notes.stream().anyMatch(n -> n.staffCount()!=2)) return score;
        var blocked=new BitSet();
        for (var n:notes) if (n.staffIndex()==1 && n.measureIndex()>=0 && n.measureIndex()<score.measures().size()) blocked.set(n.measureIndex());
        for (var rest:score.rests()) if (rest.staffIndex()==1 && rest.measureIndex()>=0 && rest.measureIndex()<score.measures().size()) blocked.set(rest.measureIndex());
        var edited=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        ScoreNoteEvent previous=null;
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            int m=n.measureIndex();
            edited.add(n);
            owners.add(i);
            if (n.staffIndex()==1) { previous=n; continue; }
            if (m<=0 || m>=score.measures().size() || previous==null || previous.measureIndex()!=m-1
                    || blocked.get(m) || i==0 || notes.get(i-1).measureIndex()==m
                    || i+1>=notes.size() || notes.get(i+1).measureIndex()!=m
                    || n.positionInMeasure()>.25f || n.leadingRestBeats()!=0 || ScoreNoteTiming.grace(n)) continue;
            var bar=score.measures().get(m);
            float left=bar.left()*w, span=(bar.right()-bar.left())*w;
            for (var row:staffs) {
                float g=row.gap();
                if(row.index()!=1 || row.count()!=2 || row.top()<bar.top()*h
                        || row.bottom()>bar.bottom()*h+g || previous.pageY()*h<row.top()-2*g
                        || previous.pageY()*h>row.bottom()+2*g || g<8 || g>32) continue;
                var p=read(gray,w,h,Math.round(left+span*n.positionInMeasure()),Math.round(row.top()),g);
                if (p==null || p.x-left<g || p.x-left>span-g) continue;
                for (int step:new int[]{10,8}) {
                    float y=(step==10?p.upper:p.lower)/(float)h;
                    edited.add(new ScoreNoteEvent(m,(p.x-left)/span,step,1,2,y,false)
                            .withClef(previous.clefBottomDiatonic()).withBeamAndStem(0,-1,2));
                    owners.add(-1);
                }
                break;
            }
        }
        if (edited.size()==notes.size()) return score;
        return score.withNotes(edited,owners).withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
    }

    static Pair read(byte[] gray,int w,int h,int x,int top,float g) {
        int pad=Math.round(2.35f*g), y0=top-Math.round(3.6f*g), y1=top+Math.round(3.1f*g);
        if (x-pad<0 || x+pad>=w || y0<0 || y1>=h) return null;
        var ink=new LoopedDownFlags.Ink(gray,w,h,g);
        int row=-1,best=0;
        for (int y=top-ink.dx(.55); y<=top+.55f*g; y++) {
            int mass=ink.band(y,x-pad,x+pad,146);
            if (mass>best && mass>3.4f*g) { best=mass; row=y; }
        }
        if (row<0) return null;
        int from=-1,to=-1;
        for (int y=row-ink.dx(2.15);y<row-.45f*g;y++) {
            if (ink.band(y,x-ink.dx(1.68),x+ink.dx(1.68),110)<1.9f*g) continue;
            if (from<0) from=y;
            if (to>=0 && y-to>2) return null;
            to=y;
        }
        if (from<0 || to-from<.19f*g || row-to<.71f*g || from<row-2.15f*g) return null;
        int upper=(from+to)/2;
        // Find enclosed white counters independently of the segmentation mask.
        int width=2*pad+1;
        var inverse=new byte[width*(y1-y0)];
        for(int y=y0;y<y1;y++) for(int i=0;i<width;i++)
            inverse[(y-y0)*width+i]=(byte)~gray[y*w+x-pad+i];
        var holes=new ArrayList<Pocket>();
        new PrintedInkComponents().scan(inverse,width,0,0,width,y1-y0,161,(l,t,r,b,c)->{
            if (l>0 && r<width && t>0 && b<y1-y0 && r-l>.28f*g && r-l<1.1f*g
                    && b-t>.16f*g && b-t<.66f*g && c>.067f*g*g && c<.48f*g*g)
                holes.add(new Pocket(x-pad+(l+r)/2,y0+(t+b)/2));
            return holes.size()<4;
        });
        if(holes.size()!=2) return null;
        var a=holes.get(0);
        var b=holes.get(1);
        if (Math.abs(a.x-x)>g || Math.abs(b.x-a.x)>.55f*g || a.y>=upper || upper-a.y>.7f*g
                || b.y<=row || b.y-row>.69f*g || b.y-a.y<1.7f*g || b.y-a.y>2.98f*g) return null;
        // Confirm that the upper rule cuts the lower opening. A bright
        // pocket lying wholly below it instead belongs to the first space.
        boolean[] split={false};
        final int line=row;
        new PrintedInkComponents().scan(inverse,width,0,0,width,y1-y0,120,(l,t,r,v,c)->{
            int cx=x-pad+(l+r)/2;
            if (y0+t>=line-.62f*g && y0+v<=line && y0+v>=line-.26f*g
                    && Math.abs(cx-b.x)<.42f*g && r-l>.24f*g && r-l<.94f*g
                    && c>.045f*g*g && c<.35f*g*g) split[0]=true;
            return true;
        });
        if(!split[0] || !lip(ink,a.x,upper+ink.dx(.4),upper+ink.dx(1.04))
                || !lip(ink,b.x,b.y+1,row+ink.dx(.85))) return null;
        for(int u=b.x+ink.dx(.42);u<=b.x+1.05f*g;u++) {
            int hits=0;
            for(int y=row+ink.dx(.67);y<=row+2.51f*g;y++)
                if(ink.dark(u,y,145) || ink.dark(u+1,y,145)) hits++;
            if(hits>1.54f*g) return new Pair((a.x+b.x)/2,upper,row);
        }
        return null;
    }

    private static boolean lip(LoopedDownFlags.Ink ink,int x,int from,int to) {
        for(int y=from;y<=to;y++)
            if(ink.band(y,x-ink.dx(.65),x+ink.dx(.65),110)>.7f*ink.gap()) return true;
        return false;
    }
}
