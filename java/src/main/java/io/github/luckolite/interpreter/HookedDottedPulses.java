// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Alternate backward thirty-second hooks with dotted sixteenths under two full beams. */
final class HookedDottedPulses {
    private HookedDottedPulses() {}

    private record Point(int x,int y,int stem) {}
    private record Ink(byte[] g,int w,int h,float gap) {
        double stroke(int x,int y,int dx,int dy,int start,int stop,int offset) {
            int hits=0,cells=0,r=Math.max(1,Math.round(.12f*gap));
            if (x+start<0 || x+stop>=w) return 0;
            for (int i=start;i<=stop;i++) {
                int center=y+Math.round((float)i*dy/dx)+offset;
                if (center<r || center+r>=h) return 0;
                for (int v=center-r;v<=center+r;v++) {
                    if ((g[v*w+x+i]&255)<130) hits++;
                    cells++;
                }
            }
            return cells==0?0:(double)hits/cells;
        }

        // Two stacked return strokes with a separate printed dot.
        boolean dottedRest(int x,int y) {
            if (x<gap || x+2*gap>=w || y<2*gap || y+gap>=h) return false;
            int broad=0;
            for (int j=y-Math.round(gap);j<y;j++) {
                int hits=0;
                for (int i=x-Math.round(.47f*gap);i<=x+.47*gap;i++) if ((g[w*j+i]&255)<130) hits++;
                if (hits>.50*gap) broad++;
            }
            if (broad<.64*gap) return false;
            int r=Math.round(.11f*gap);
            for (int i=x+Math.round(.68f*gap);i<x+1.25*gap;i++) {
                for (int j=y-Math.round(.9f*gap);j<y-.45*gap;j++) {
                    int hits=0,outside=0;
                    for (int v=j-2*r;v<=j+2*r;v++) for (int u=i-2*r;u<=i+2*r;u++)
                        if ((g[v*w+u]&255)<130) {
                            if (Math.abs(v-j)<=r && Math.abs(u-i)<=r) hits++;
                            else outside++;
                        }
                    if (hits>.71*(2*r+1)*(2*r+1) && outside<2*hits) return true;
                }
            }
            return false;
        }

        boolean line(Point[] heads,int start,int end,int sign,int other,boolean doubled,boolean[] hooks) {
            var a=heads[start];
            var b=heads[end];
            int x=a.x+Math.round(.49f*sign*gap);
            int dx=b.x+Math.round(.49f*other*gap)-x;
            if (dx<gap || dx>9*gap || a.stem*sign<0 || b.stem*other<0) return false;
            double best=0;
            int y=0,tilt=0,pitch=0;
            for (int dy=-Math.round(.7f*dx);dy<=.7*dx; dy+=2) {
                int space=Math.round(gap*(float)Math.hypot(1,(double)dy/dx))*sign;
                for (int p=Math.round(1.55f*gap); p<4.75*gap; p+=2) {
                    int top=a.y-sign*p;
                    int right=(b.y-top-dy)*other;
                    if (right<1.45*gap || right>4.75*gap) continue;
                    double dark=stroke(x,top,dx,dy,2,dx-2,0);
                    if (dark<.79) continue;
                    double second=stroke(x,top,dx,dy,2,dx-2,space);
                    if (doubled?second<.8:second>.4) continue;
                    double quality=dark+(doubled?second:0);
                    if (quality>best) {best=quality;y=top;tilt=dy;pitch=space;}
                }
            }
            if (best==0) return false;
            if (!doubled) return true;
            for (int i=start;i<=end;i++) {
                int u=heads[i].x-a.x;
                double peak=0;
                for (int k=-3;k<=3;k++) peak=Math.max(peak,
                        stroke(x,y,dx,tilt,u-Math.round(.72f*gap),u-3,2*pitch+k));
                if (peak>.73) hooks[i]=true;
                else if (peak>.6) return false;
            }
            return true;
        }
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size()!=1 || score.rests().isEmpty() || score.notes().size()>256 || g==null
                || g.length!=(long)w*h || score.measures().size()>24 || score.openingPickup()
                || score.meterChanges().stream().anyMatch(m->m.numerator()!=4 || m.denominator()!=4)) return score;
        var ink=new Ink(g,w,h,staffs.get(0).gap());
        if (!(ink.gap>=12 && ink.gap<=32)) return score;
        var notes=new ArrayList<>(score.notes());
        var rests=new ArrayList<>(score.rests());
        for (int id=0;id<rests.size();id++) {
            var rest=rests.get(id);
            if (rest.durationBeats()!=.75 || rest.staffCount()!=1 || rest.isFullMeasure()) continue;
            int m=rest.measureIndex();
            var bar=score.measures().get(m);
            if (bar.cadenceQuarterBeats()!=0 || score.clockContextSource().ownsRest(id,m)
                    || rests.stream().filter(r->r.measureIndex()==m).count()!=1
                    || !ink.dottedRest(Math.round((bar.left()+(bar.right()-bar.left())*rest.positionInMeasure())*w),
                            Math.round(rest.pageY()*h))) continue;
            var cells=new ArrayList<Point>();
            int first=-1;
            for (int i=0;i<notes.size();i++) {
                var n=notes.get(i);
                if (n.measureIndex()!=m) continue;
                if (n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.tiedFromPrevious() || n.boundaryTies()!=0
                        || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || n.unbeamedDurationBeats()>1) return score;
                if (first<0) first=i;
                if (i!=first+cells.size() || n.staffCount()!=1 || n.tupletDivisor()!=1 || n.crossStaffBeam()
                        || n.unbeamedDurationBeats()>1 || n.augmentationDots()>1 || n.leadingRestBeats()!=0
                        || score.clockContextSource().ownsNote(i)) return score;
                int x=Math.round((bar.left()+(bar.right()-bar.left())*n.positionInMeasure())*w);
                if (!cells.isEmpty() && x-cells.get(cells.size()-1).x<ink.gap) return score;
                cells.add(new Point(x,Math.round(n.pageY()*h),n.stemDirection()));
            }
            Point[] heads=cells.toArray(new Point[0]);
            if (heads.length<8 || heads.length>32 || !score.beamSource().detachedColumns().isEmpty()) continue;
            boolean[] hooks=new boolean[heads.length];
            int opening=0,tail=0;
            while (opening<heads.length && notes.get(first+opening).beamCount()>=2) opening++;
            while (tail<heads.length && notes.get(first+heads.length-1-tail).positionInMeasure()>rest.positionInMeasure()) tail++;
            int stop=heads.length-tail;
            if (opening<3 || tail<3 || opening>stop || (stop-opening)%2!=0) continue;
            if (!ink.line(heads,0,opening-1,-1,-1,true,hooks)
                    || !ink.line(heads,stop,heads.length-1,1,1,true,hooks)) continue;
            int slots=3;
            int[] direction=new int[heads.length];
            for (int i=0;i<heads.length;i++) {
                if (i>=opening && i<stop) {
                    int sign=heads[i].stem;
                    if (sign==0) return score;
                    direction[i]=sign;
                    if (ink.line(heads,i,i+1,sign,sign,false,hooks)) direction[i+1]=sign;
                    else if (ink.line(heads,i,i+1,sign,-sign,false,hooks)) direction[i+1]=-sign;
                    else return score;
                    slots+=8;
                    i++;
                } else {
                    if (i>0 && i!=stop && hooks[i]==hooks[i-1]) return score;
                    if (!hooks[i] && notes.get(first+i).augmentationDots()!=1) return score;
                    slots+=hooks[i]?1:3;
                    direction[i]=i<opening?-1:1;
                }
            }
            if (slots!=32) continue;
            var source=score.beamSource();
            var groups=new ArrayList<>(source.groups());
            boolean matched=false;
            for (var resolved:source.resolve().groups()) {
                var group=resolved.source();
                boolean overlap=false;
                for (var col:resolved.columns()) for (int owner:col.owners())
                    if (owner>=first && owner<first+heads.length) overlap=true;
                if (!overlap) continue;
                if (group.columns().size()!=opening || !group.hooks().isEmpty()
                        || group.bridges().stream().anyMatch(b->b!=3)) return score;
                var levels=new ArrayList<ScoreBeamSource.Hook>();
                boolean same=true;
                for (int i=0;i<opening;i++) {
                    var col=resolved.columns().get(i);
                    if (!col.usable() || col.owners().size()!=1 || !col.owners().contains(first+i)) same=false;
                    if (hooks[i]) levels.add(new ScoreBeamSource.Hook(i,3,ScoreBeamSource.Direction.BACKWARD));
                }
                if (!same || matched) return score;
                groups.set(groups.indexOf(group),new ScoreBeamSource.Group(group.id(),group.columns(),group.bridges(),levels));
                matched=true;
            }
            if (!matched) continue;
            for (int i=0;i<heads.length;i++) {
                int flags=i>=opening && i<stop?1:hooks[i]?3:2;
                var n=notes.get(first+i);
                if (n.followingRestBeats()!=(i==stop-1?.75f:0)) return score;
                notes.set(first+i,n.withBeamDotsAndStem(flags,flags==2?1:0,direction[i],0)
                        .withFollowingRest(i==stop-1?.375f:0));
            }
            rests.set(id,new ScoreRestEvent(m,rest.positionInMeasure(),rest.pageY(),rest.pageHeight(),0,1,.375));
            var keep=new ArrayList<Integer>();
            for (int i=0;i<notes.size();i++) keep.add(i);
            return score.withNotes(notes,keep).withRests(rests).withClockContextSource(score.clockContextSource())
                    .withBeamSource(new ScoreBeamSource(groups,source.detachedColumns(),source.noteOrigins()));
        }
        return score;
    }
}
