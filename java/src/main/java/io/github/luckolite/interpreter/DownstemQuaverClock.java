// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

/** Compact monophonic printing with detached flags and separate two-note beams. */
final class DownstemQuaverClock {
    private DownstemQuaverClock() {}

    private record Head(int x, int y, int step, double confidence) {}
    private record Ink(byte[] gray, int w, int h, float gap, float bottom) {
        double mass(int x, int y, float left, float top, float right, float floor) {
            int x0=x+Math.round(left*gap), x1=x+Math.round(right*gap);
            int y0=y+Math.round(top*gap), y1=y+Math.round(floor*gap);
            int n=0;
            for (int v=y0; v<y1; v++) for (int u=x0; u<x1; u++) if ((gray[v*w+u]&255)<120) n++;
            return n/(double)((y1-y0)*(x1-x0));
        }

        // The head has solid ink on the right of a continuous shaft
        // and clear paper above. Rank nearby alternatives in the same slot.
        List<Head> scan(MeasureRegion bar) {
            var candidates = new ArrayList<Head>();
            for (int step=3; step<=14; step++) {
                int center=Math.round(bottom-step*.5f*gap);
                if (center<1.1*gap || center+2.2*gap>=h) continue;
                for (int sign=-1; sign<=1; sign++) {
                    int y=center+sign*Math.round(.13f*gap);
                    for (int u=Math.round(bar.left()*w); u<bar.right()*w-gap; u++) {
                        if (u<gap || u+1.4*gap>=w || (gray[y*w+u]&255)>=120) continue;
                        double shaft=mass(u,y,0,0,.1f,1.85f);
                        if (shaft<.72) continue;
                        double core=mass(u,y,.15f,-.25f,.9f,.3f);
                        if (core<.91) continue;
                        double above=mass(u,y,.05f,-.85f,.9f,-.45f);
                        if (above>.42) continue;
                        candidates.add(new Head(u+Math.round(.5f*gap),y,step,shaft+core-.55*above
                                -.25*mass(u,y,-.3f,.2f,-.1f,.85f)-.25*mass(u,y,.2f,.45f,.75f,.75f)
                                -.12*mass(u,y,1,-.3f,1.2f,.2f)));
                    }
                }
            }
            candidates.sort(Comparator.comparingDouble(Head::confidence).reversed());
            var result = new ArrayList<Head>();
            for (var n:candidates) {
                if (n.confidence<1.50) break;
                if (result.stream().noneMatch(a->Math.abs(n.x-a.x)<.6*gap)) result.add(n);
            }
            result.sort(Comparator.comparingInt(Head::x));
            return result;
        }

        boolean linked(Head a, Head b) {
            int dx=b.x-a.x;
            if (dx<gap || dx>2.9*gap) return false;
            int r=Math.round(.15f*gap), offset=Math.round(.5f*gap);
            for (int sign=-1; sign<=1; sign++) {
                int tilt=Math.round((b.y-a.y)*.5f+sign*.25f*gap);
                for (int v=a.y+Math.round(1.45f*gap); v<a.y+4.1*gap; v++) {
                    if (v+tilt<b.y+1.45*gap || v+tilt>b.y+4.1*gap || Math.max(v,v+tilt)+r>=h) continue;
                    int hits=0, cells=0;
                    for (int i=r; i<=dx-r; i++) {
                        int center=v+Math.round((float)i*tilt/dx);
                        for (int y=center-r; y<=center+r; y++) {
                            if ((gray[y*w+a.x-offset+i]&255)<120) hits++;
                            cells++;
                        }
                    }
                    if (hits>.91*cells) return true;
                }
            }
            return false;
        }
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes=score.notes();
        if (staffs.size()!=1 || g==null || g.length!=(long)w*h || w<3L*h
                || notes.size()<12 || notes.size()>200 || !score.meterChanges().isEmpty()
                || !score.clockContextSource().meters().isEmpty() || score.openingPickup()
                || !score.multiRestGroups().isEmpty() || score.measures().size()>24
                || notes.stream().anyMatch(n->n.staffCount()!=1 || n.tupletDivisor()!=1
                        || n.crossStaffBeam() || n.kind()!=ScoreNoteEvent.Kind.PITCHED
                        || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL)) return score;
        var staff=staffs.get(0);
        if (!(staff.gap()>=15 && staff.gap()<=36)) return score;
        var ink=new Ink(g,w,h,staff.gap(),staff.bottom());
        var verified = new BitSet();
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.stemDirection()!=-1) continue;
            var b=score.measures().get(n.measureIndex());
            int x=Math.round((b.left()+(b.right()-b.left())*n.positionInMeasure())*w);
            if (ReturningDownFlags.count(g,w,h,x,Math.round(n.pageY()*h),staff.gap())==1)
                verified.set(n.measureIndex());
            if (verified.cardinality()>=3) break;
        }
        if (verified.cardinality()<3) return score;
        // A single marked pair or the right total duration is insufficient.
        // Both scans must agree at every retained principal, and the new
        // pulse must explain linked pairs, bare stems and a dotted beat.
        var protectedNotes=new BitSet();
        for (var group:score.beamSource().resolve().groups()) {
            if (group.source().bridges().stream().anyMatch(b -> b != 1)
                    || !group.source().hooks().isEmpty() || group.source().tupletMark()!=null) return score;
            for (var col:group.columns()) for (int id:col.owners()) protectedNotes.set(id);
        }
        var out=new ArrayList<ScoreNoteEvent>();
        var keep=new ArrayList<Integer>();
        var dropped=new BitSet();
        int bars=0, pulses=0, dotted=0;
        for (int m=0; m<score.measures().size(); m++) {
            var bar=score.measures().get(m);
            if (bar.cadenceQuarterBeats()!=0 || !(bar.left()>=0 && bar.right()<=1)) return score;
            float left=bar.left()*w, width=(bar.right()-bar.left())*w;
            var row=ink.scan(bar);
            int size=row.size();
            if (size<3) {
                if (size>1) return score;
                for (int i=0;i<notes.size();i++) if (notes.get(i).measureIndex()==m) {
                    out.add(notes.get(i));
                    keep.add(i);
                }
                continue;
            }
            if (size>6) return score;
            boolean[] linked=new boolean[size];
            for (int j=1;j<size;j++) if (ink.linked(row.get(j-1),row.get(j))) {
                if (linked[j-1]) return score;
                linked[j-1]=true;
                linked[j]=true;
                pulses++;
            }
            var claimed=new BitSet();
            int count=0;
            for (int j=0;j<size;j++) {
                var n=row.get(j);
                int id=-1;
                float distance=.5f*staff.gap();
                for (int i=0;i<notes.size();i++) {
                    var old=notes.get(i);
                    if (old.measureIndex()!=m || old.stemDirection()!=-1) continue;
                    float d=Math.abs(left+old.positionInMeasure()*width-n.x)+Math.abs(old.pageY()*h-n.y);
                    if (d<distance) {distance=d;id=i;}
                }
                int flags=linked[j]?1:ReturningDownFlags.count(g,w,h,n.x,n.y,staff.gap());
                if (flags>1 || id<0 && flags==0) return score;
                ScoreNoteEvent event;
                if (id<0) {
                    if (j==0 || !linked[j] && n.confidence<1.65) return score;
                    var prior=out.get(out.size()-1);
                    event=new ScoreNoteEvent(m,(n.x-left)/width,n.step,0,1,(float)n.y/h,
                            false,0,1,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0)
                            .withStemDirection(-1).withClef(prior.clefBottomDiatonic());
                } else {
                    var old=notes.get(id);
                    if (old.unbeamedDurationBeats()>1 || old.leadingRestBeats()!=0
                            || old.followingRestBeats()!=0 || old.augmentationDots()>1
                            || flags>0 && old.augmentationDots()>0
                            || protectedNotes.get(id) && !linked[j]
                            || claimed.get(id) || score.clockContextSource().ownsNote(id)) return score;
                    claimed.set(id);
                    event=old.withBeamAndStem(flags,-1,flags==0?1:0);
                    if (event.augmentationDots()>0) dotted++;
                }
                count+=flags==1?1:event.augmentationDots()>0?3:2;
                out.add(event);
                keep.add(id);
            }
            if (count!=6) return score;
            bars++;
            for (int i=0;i<notes.size();i++) {
                var n=notes.get(i);
                if (n.measureIndex()!=m || claimed.get(i)) continue;
                if (score.clockContextSource().ownsNote(i) || protectedNotes.get(i)
                        || n.tiedFromPrevious() || n.boundaryTies()!=0 || n.articulations()!=0
                        || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0
                        || n.unbeamedDurationBeats()>1 || n.augmentationDots()!=0) return score;
                float x=left+n.positionInMeasure()*width, y=n.pageY()*h;
                if (row.stream().noneMatch(a -> Math.abs(x-a.x)<.34*staff.gap()
                        && y>a.y+.2*staff.gap() && y<a.y+2.75*staff.gap())) return score;
            }
            for (int i=0;i<score.rests().size();i++) {
                var r=score.rests().get(i);
                if (r.measureIndex()!=m) continue;
                float x=left+r.positionInMeasure()*width;
                if (r.pageY()*h<staff.bottom()+.75*staff.gap() || r.durationBeats()!=.5
                        || score.clockContextSource().ownsRest(i,m)
                        || row.stream().noneMatch(a -> Math.abs(x-a.x)<.5*staff.gap())) return score;
                dropped.set(i);
            }
        }
        if (bars<3 || pulses<3 || dotted==0) return score;
        var rests=new ArrayList<ScoreRestEvent>();
        for (int i=0;i<score.rests().size();i++) if (!dropped.get(i)) rests.add(score.rests().get(i));
        return closingRests(score.withNotes(out,keep).withRests(rests).withClockContextSource(
                score.clockContextSource().afterNoteInsertions(keep).withoutRestAliases(dropped))
                .withMeterChanges(List.of(new ScoreMeterChange(0,6,8))),ink);
    }

    // Anchor repeated rests to a recognized glyph in the same bar. Compare
    // only at its vertical position, allowing for a small staff slope.
    private static boolean echo(Ink ink, int x, int y, int target) {
        int r=Math.round(ink.gap*.5f), t=Math.round(ink.gap*.7f);
        if (x<r || x+r>=ink.w || target<r || target+r>=ink.w || y<2*t || y+2*t>=ink.h) return false;
        for (int shift=-t/4; shift<=t/4; shift++) {
            int a=0,b=0,both=0;
            for (int i=-t;i<t;i++) for (int j=-r;j<r;j++) {
                boolean p=(ink.gray[(y+i)*ink.w+x+j]&255)<120;
                boolean q=(ink.gray[(y+i+shift)*ink.w+target+j]&255)<120;
                if (p) a++;
                if (q) b++;
                if (p && q) both++;
            }
            if (a>1.2*r*t && a<2.9*r*t && 2*both>.86*(a+b)) return true;
        }
        return false;
    }

    private static ScorePageInterpretation closingRests(ScorePageInterpretation score, Ink ink) {
        var notes=score.notes();
        for (var rest:score.rests()) {
            int m=rest.measureIndex();
            if (rest.durationBeats()!=.5 || rest.positionInMeasure()<.75
                    || score.rests().stream().filter(r->r.measureIndex()==m).count()!=1) continue;
            var bar=score.measures().get(m);
            float left=bar.left()*ink.w, span=(bar.right()-bar.left())*ink.w;
            int center=Math.round(ink.bottom-2*ink.gap);
            int curl=new ReturningDownFlags.Ink(ink.gray,ink.w,ink.h,ink.gap).find(bar,center);
            if (curl<0) continue;
            int x=Math.round(left+span*rest.positionInMeasure()), y=Math.round(ink.h*rest.pageY());
            if (Math.abs(y-center)>.35*ink.gap) continue;
            var sites=new ArrayList<Integer>();
            int lead=-1;
            var remove=new BitSet();
            for (int i=0;i<notes.size();i++) {
                var n=notes.get(i);
                if (n.measureIndex()!=m) continue;
                if (score.clockContextSource().ownsNote(i) || n.augmentationDots()!=0
                        || n.tiedFromPrevious() || n.boundaryTies()!=0) return score;
                if (lead<0 && n.stemDirection()==-1 && n.beamCount()==1 && n.positionInMeasure()<.25
                        && n.leadingRestBeats()==0 && n.followingRestBeats()==0) lead=i;
                else if (n.stemDirection()==0 && n.beamCount()==0 && n.articulations()==0
                        && n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        && Math.abs(n.pageY()*ink.h-center)<ink.gap) remove.set(i);
                else return score;
            }
            if (lead<0 || remove.isEmpty()) continue;
            int start=Math.round(left+span*notes.get(lead).positionInMeasure()+ink.gap);
            for (int u=start;u<x-ink.gap;u++) {
                if (!echo(ink,x,y,u)) continue;
                sites.add(u);
                u+=Math.round(.8f*ink.gap);
            }
            // One attack, a quarter curl and the anchored eighth are already accounted for.
            if (sites.size()+1+2+1!=6 || curl<=start || curl>=x-ink.gap
                    || sites.stream().anyMatch(p->Math.abs(curl-p)<ink.gap)) continue;
            for (int id=remove.nextSetBit(0);id>=0;id=remove.nextSetBit(id+1)) {
                float u=left+span*notes.get(id).positionInMeasure();
                if (Math.abs(u-curl)>.55*ink.gap && sites.stream().noneMatch(p->Math.abs(p-u)<.8*ink.gap))
                    return score;
            }
            var fixed=new ArrayList<ScoreNoteEvent>();
            var keep=new ArrayList<Integer>();
            for (int i=0;i<notes.size();i++) if (!remove.get(i)) {
                fixed.add(i==lead?notes.get(i).withFollowingRest(2.5f):notes.get(i));
                keep.add(i);
            }
            var rests=new ArrayList<>(score.rests());
            for (int u:sites) rests.add(new ScoreRestEvent(m,(u-left)/span,rest.pageY(),rest.pageHeight(),0,1,.5));
            rests.add(new ScoreRestEvent(m,(curl-left)/span,(float)center/ink.h,1.4f*ink.gap/ink.h,0,1,1));
            return score.withNotes(fixed,keep).withRests(rests).withClockContextSource(
                    score.clockContextSource().afterNoteInsertions(keep).withRestCount(rests.size()));
        }
        return score;
    }
}
