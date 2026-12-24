// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Distinguish the two strokes of a thick sloping beam from chord heads. */
final class SlopingBeamHeads {
    private SlopingBeamHeads() {}

    static List<ScoreNoteEvent> apply(List<ScoreNoteEvent> notes,List<MeasureRegion> bars,
            List<PlayingTechniqueDetector.Staff> rows,byte[] ink,int w,int h) {
        if (rows.size()!=2 || ink==null || w<1 || h<1 || ink.length!=(long)w*h
                || notes.size()<3 || notes.size()>512) return notes;
        float gap=rows.get(1).gap();
        if (!(gap>=12 && gap<=28)) return notes;
        var drop=new BitSet();
        var fixed=new ArrayList<>(notes);
        for (int i=0;i<notes.size();i++) {
            var a=notes.get(i);
            if (drop.get(i) || !plain(a) || a.stemDirection()!=1 || a.measureIndex()<0 || a.measureIndex()>=bars.size()) continue;
            var bar=bars.get(a.measureIndex());
            float span=(bar.right()-bar.left())*w;
            int ax=Math.round(bar.left()*w+a.positionInMeasure()*span), ay=Math.round(a.pageY()*h);
            for (int j=i+1;j<notes.size();j++) {
                var b=notes.get(j);
                float delta=(b.positionInMeasure()-a.positionInMeasure())*span/gap;
                if (b.measureIndex()!=a.measureIndex() || delta>3.25f) break;
                if (drop.get(j) || !plain(b) || b.stemDirection()!=1 || delta<2 || b.staffStep()-a.staffStep()<4
                        || b.staffStep()-a.staffStep()>11) continue;
                int bx=Math.round(bar.left()*w+b.positionInMeasure()*span), by=Math.round(b.pageY()*h);
                if (ax<gap || bx+gap>=w || by<6*gap || ay>=h || ay-by<1.7f*gap) continue;
                Rail line=rail(ink,w,ax,bx,by,gap);
                if(line==null || !stem(ink,w,ax,line.at(ax+.55f*gap),ay,gap)
                        || !stem(ink,w,bx,line.at(bx+.55f*gap),by,gap)) continue;
                for(int k=i+1;k<notes.size();k++){
                    var n=notes.get(k);
                    if (n.measureIndex()!=a.measureIndex() || (n.positionInMeasure()-b.positionInMeasure())*span>gap*.35f) break;
                    if (drop.get(k) || k==j || !plain(n) || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            || n.articulations()!=0 && n.articulations()!=b.articulations()
                            || n.harmonicSemitones()!=0 || n.openStringTouch()!=null || n.octaveShift()!=0
                            || n.boundaryTies()!=0 || n.followingRestBeats()!=0 && n.followingRestBeats()!=b.followingRestBeats()) continue;
                    float x=bar.left()*w+n.positionInMeasure()*span;
                    if (x<ax+.8f*gap || Math.abs(n.pageY()*h-line.at(x))>.95f*gap) continue;
                    drop.set(k);
                    fixed.set(i,a.withBeamCount(2));
                    fixed.set(j,b.withBeamCount(2));
                }
            }
        }
        for(int i=drop.length()-1;i>=0;i--) if(drop.get(i)) fixed.remove(i);
        return drop.isEmpty()?notes:List.copyOf(fixed);
    }

    static boolean plain(ScoreNoteEvent n) {
        return n.staffCount()==2 && n.staffIndex()==1 && n.kind()==ScoreNoteEvent.Kind.PITCHED
                && n.visualSize()==ScoreNoteEvent.VisualSize.FULL && !n.tiedFromPrevious() && !n.crossStaffBeam()
                && n.augmentationDots()==0 && n.tupletDivisor()==1 && n.leadingRestBeats()==0;
    }

    private static boolean stem(byte[] g,int w,int x,int y0,int y1,float gap){
        for(int u=x+Math.round(.34f*gap);u<x+.78f*gap;u++){
            int paper=0;
            for(int v=y0;v<y1;v++)if((g[v*w+u]&255)>155)paper++;
            if(paper<=Math.max(.19f*gap,.08f*(y1-y0)))return true;
        }
        return false;
    }

    private record Rail(int x, float y, float slope) {
        int at(float u) { return Math.round(y+slope*(u-x)); }
    }

    // Follow the narrow strip of paper between two dense bands. Estimate
    // its slope from all supported columns and reject bends or crossings.
    private static Rail rail(byte[] g,int w,int x1,int x2,int y2,float gap){
        int start=x1+Math.round(.9f*gap),end=x2+Math.round(.24f*gap);
        int top=y2-Math.round(4.2f*gap),bottom=y2-Math.round(.85f*gap);
        int maxWhite=Math.round(.32f*gap),depth=Math.round(.69f*gap);
        int[] track=new int[end-start];
        int count=0,first=-1,last=-1;
        double sx=0,sy=0,sxx=0,sxy=0;
        for(int x=start;x<end;x++){
            int i=x-start;
            for(int v=top;v<bottom;v++){
                if ((g[v*w+x]&255)<160 || (g[(v-1)*w+x]&255)>=160) continue;
                int t=v+1;
                while(t-v<=maxWhite && (g[t*w+x]&255)>=160)t++;
                if(t-v>maxWhite)continue;
                int dark=0;
                for(int j=0;j<depth;j++){
                    if((g[(v-1-j)*w+x]&255)<155)dark++;
                    if((g[(t+j)*w+x]&255)<155)dark++;
                }
                if(dark<1.85f*depth)continue;
                if(track[i]!=0)return null;
                track[i]=(v+t)/2;
                if(first<0)first=i;
                if(last>=0 && (i-last>.55f*gap || Math.abs(track[i]-track[last])>i-last+1))return null;
                last=i;
                count++;
                sx+=i; sy+=track[i]; sxx+=i*i; sxy+=i*track[i];
            }
        }
        if(count<.68f*track.length || first>.35f*gap || last<track.length-1-.35f*gap)return null;
        float slope=(float)((count*sxy-sx*sy)/(count*sxx-sx*sx));
        if(!(slope<-.11f && slope>-.9f))return null;
        var line=new Rail(start,(float)((sy-slope*sx)/count),slope);
        for(int i=first;i<=last;i++)
            if(track[i]!=0 && Math.abs(line.at(start+i)-track[i])>.14f*gap)return null;
        return line;
    }
}
