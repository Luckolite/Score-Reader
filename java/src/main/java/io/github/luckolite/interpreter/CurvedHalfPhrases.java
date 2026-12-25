// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Optional;

/** Historical half heads can have two separate curved lips. Recover their
 * written length only alongside independent, complete short-beam phrases. */
final class CurvedHalfPhrases {
    private CurvedHalfPhrases() {}

    private record Hit(int owner, ScoreNoteEvent n, ScriptRailGroups.Head p, boolean half) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs, int page) {
        if (page<0 || staffs==null || staffs.size()!=1 || staffs.get(0).count()!=1 || gray==null
                || w<5L*h || w>4608 || score.measures().size()<4 || score.measures().size()>24
                || score.notes().size()<10 || score.notes().size()>128 || score.openingPickup()
                || !score.beamSource().groups().isEmpty() || !score.beamSource().detachedColumns().isEmpty()
                || !score.tremoloSource().pairs().isEmpty() || !score.multiRestGroups().isEmpty()
                || !score.meterChanges().isEmpty() || !score.clockContextSource().meters().isEmpty()
                || !score.clockContextSource().voiceGroups().isEmpty()
                || score.clockContextSource().noteCount()!=score.notes().size()
                || score.clockContextSource().restCount()!=score.rests().size()) return score;
        var staff=staffs.get(0);
        float g=staff.gap();
        if (g<10 || g>30) return score;
        var ink=new LoopedDownFlags.Ink(gray,w,h,g);
        var reader=new ScriptRailGroups.Reader(ink,staff.top(),g,true);
        var notes=new ArrayList<ScoreNoteEvent>();
        var owners=new ArrayList<Integer>();
        var groups=new ArrayList<ScoreBeamSource.Group>();
        var origins=new ArrayList<Optional<ScoreBeamSource.Anchor>>();
        int next=score.beamSource().noteOrigins().stream().flatMap(Optional::stream)
                .filter(a -> a.pageIndex()==page).mapToInt(ScoreBeamSource.Anchor::noteIndex).max().orElse(-1)+1;
        if ((long)next+256>=ScoreBeamSource.MAX_NOTES) return score;
        int halves=0, paired=0;
        var aliases=new BitSet();
        for (int i=0,end; i<score.notes().size(); i=end) {
            int m=score.notes().get(i).measureIndex();
            end=i+1;
            while (end<score.notes().size() && score.notes().get(end).measureIndex()==m) end++;
            var run=read(score,reader,i,end,m);
            if (run.isEmpty() && end-i==2) run=restAlias(score,reader,i,m,aliases);
            if (run.isEmpty()) {
                for (int j=i; j<end; j++) {
                    notes.add(score.notes().get(j));
                    owners.add(j);
                    origins.add(score.beamSource().noteOrigins().get(j));
                }
                continue;
            }
            boolean pair=false;
            for (var hit:run) {
                int id=hit.owner;
                var origin=id>=0 ? score.beamSource().noteOrigins().get(id) : Optional.<ScoreBeamSource.Anchor>empty();
                if (origin.isEmpty() && (id<0 || hit.n.beamCount()==1))
                    origin=Optional.of(new ScoreBeamSource.Anchor(page,next++));
                if (origin.isPresent() && origin.get().pageIndex()!=page) return score;
                origins.add(origin);
                owners.add(id);
                notes.add(hit.n);
            }
            for (int j=0; j<run.size(); j++) {
                if (run.get(j).half) halves++;
                if (j+1<run.size() && run.get(j).n.beamCount()==1 && run.get(j+1).n.beamCount()==1) {
                    int index=notes.size()-run.size()+j;
                    var a=origins.get(index).get();
                    var b=origins.get(index+1).get();
                    if (a.equals(b)) return score;
                    groups.add(new ScoreBeamSource.Group("short-rail-"+page+"-"+m+"-"+j,
                            List.of(new ScoreBeamSource.Column(List.of(a)),new ScoreBeamSource.Column(List.of(b))),
                            List.of(1),List.of()));
                    pair=true;
                    j++;
                }
            }
            if (pair) paired++;
        }
        if (paired<2 || halves<2 || paired+halves<5) return score;
        var rests=new ArrayList<ScoreRestEvent>();
        for (int i=0;i<score.rests().size();i++) if (!aliases.get(i)) rests.add(score.rests().get(i));
        return score.withNotes(notes,owners).withRests(rests).withBeamSource(new ScoreBeamSource(groups,List.of(),origins))
                .withClockContextSource(score.clockContextSource().afterNoteInsertions(owners).withoutRestAliases(aliases));
    }

    private static List<Hit> read(ScorePageInterpretation score, ScriptRailGroups.Reader r, int start,int end,int m) {
        if (m<0 || m>=score.measures().size() || end-start>7 || score.rests().stream().anyMatch(a -> a.measureIndex()==m))
            return List.of();
        var ink=r.ink();
        float g=r.gap();
        var bar=score.measures().get(m);
        float left=bar.left()*ink.w(), span=(bar.right()-bar.left())*ink.w();
        if (span<4*g || span>18*g || bar.cadenceQuarterBeats()!=0) return List.of();
        var run=new ArrayList<Hit>();
        for (int i=start; i<end; i++) {
            var n=score.notes().get(i);
            if (n.staffCount()!=1 || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor()!=1
                    || n.articulations()!=0 || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0
                    || n.crossStaffBeam() || score.clockContextSource().ownsNote(i)) return List.of();
            int x=Math.round(left+span*n.positionInMeasure()), y=Math.round(n.pageY()*ink.h());
            if (n.staffStep()<-3 && y>.85f*ink.h() && y>r.top()+6.3f*g && !n.tiedFromPrevious() && n.boundaryTies()==0
                    && score.slurSource().noteOrigins().get(i).isEmpty() && clipped(ink,x,y)) continue;
            if (n.staffStep() < -1 || n.staffStep()>10) return List.of();
            int middle=lips(ink,x,y);
            if (middle>=0 && (n.unbeamedDurationBeats()>=2 || r.stem(x+r.d(.43),y,-1)>=0)) {
                int step=ink.localStep(x,middle,r.top());
                if (step>=0 && step!=n.staffStep() && n.augmentationDots()==1
                        && ink.mass(x,middle)<44 && Math.abs(step-n.staffStep())==1) n=n.withStaffStep(step);
                run.add(new Hit(i,n,new ScriptRailGroups.Head(x,y,x,-1),true));
                continue;
            }
            if (n.unbeamedDurationBeats()>=2) return List.of();
            if (ink.mass(x,y)<44) {
                var point=peak(r,x-r.d(.5),x+r.d(.5),y-r.d(.65),y+r.d(.65));
                if (point==null || Math.abs(ink.localStep(point.x(),point.y(),r.top())-n.staffStep())>1) return List.of();
                x=point.x();
                y=point.y();
                int step=ink.localStep(x,y,r.top());
                n=n.withStaffStep(step).withPositionInMeasure((x-left)/span);
            }
            int shaft=r.stem(x,y,-1);
            if (shaft<0 && n.staffStep()!=-1) return List.of();
            run.add(new Hit(i,n,new ScriptRailGroups.Head(x,y,shaft<0?x:shaft,-1),false));
        }
        if (run.isEmpty()) return List.of();
        var first=run.get(0);
        if (run.size()>=2 && !first.half && run.get(1).p.x()-first.p.x()>3.35f*g) {
            var p=peak(r,first.p.x()+r.d(1.45),run.get(1).p.x()-r.d(1.45),
                    Math.round(r.top()),Math.round(r.top()+4*g));
            if (p!=null && r.bridges(first.p,p)==1) {
                int step=ink.localStep(p.x(),p.y(),r.top());
                if (step>=0 && step<=8)
                    run.add(1,new Hit(-1,new ScoreNoteEvent(m,(p.x()-left)/span,step,0,1,p.y()/(float)ink.h(),false)
                            .withClef(first.n.clefBottomDiatonic()),p,false));
            }
        }
        if (run.size()==2 && !first.half && !run.get(1).half && r.bridges(first.p,run.get(1).p)==1) {
            var last=run.get(1);
            var p=findHalf(r,last.p.x()+r.d(1.6),Math.round(left+span)-r.d(.75));
            if (p!=null) {
                int step=ink.localStep(p.x(),p.y(),r.top());
                if (step>=0 && step<=8)
                    run.add(new Hit(-1,new ScoreNoteEvent(m,(p.x()-left)/span,step,0,1,p.y()/(float)ink.h(),false)
                            .withClef(first.n.clefBottomDiatonic()),p,true));
            }
        }
        var result=new ArrayList<Hit>();
        double sum=0;
        boolean right=false;
        for (int i=0; i<run.size(); i++) {
            var a=run.get(i);
            var z=i+1<run.size()?run.get(i+1):null;
            if (z!=null && z.p.x()-a.p.x()<g) return List.of();
            boolean link=!a.half && z!=null && !z.half && r.bridges(a.p,z.p)==1;
            if (link && right) return List.of();
            int beams=right||link ? 1 : 0;
            int dots=a.n.augmentationDots();
            if (!a.half && beams==0 && z!=null && !z.half && dot(ink,a.p.x(),a.p.y())
                    && flag(ink,z.p.x(),z.p.y())) dots=1;
            if (i>0 && !a.half && result.get(i-1).n.augmentationDots()==1 && beams==0
                    && flag(ink,a.p.x(),a.p.y())) beams=1;
            var n=a.n.withBeamDotsAndStem(beams,dots,a.half && dots>0 ? -1 : 1,a.half?2:beams==1?0:1);
            result.add(new Hit(a.owner,n,a.p,a.half));
            right=link;
            sum+=ScoreNoteTiming.writtenDurationBeats(n);
        }
        return sum==3 ? result : List.of();
    }

    // A detached head can be mistaken for a rest. Require two intact
    // descending stems, a separate augmentation dot and a terminal flag.
    private static List<Hit> restAlias(ScorePageInterpretation score, ScriptRailGroups.Reader r,
            int start, int m, BitSet aliases) {
        if (m<0 || m>=score.measures().size() || score.clockContextSource().restCount()!=score.rests().size())
            return List.of();
        int id=-1;
        for (int i=0;i<score.rests().size();i++) if(score.rests().get(i).measureIndex()==m) {
            if(id>=0) return List.of();
            id=i;
        }
        if(id<0 || score.clockContextSource().ownsRest(id,m)) return List.of();
        var rest=score.rests().get(id);
        if (rest.isFullMeasure() || rest.staffCount()!=1 || rest.durationBeats()>.5) return List.of();
        var ink=r.ink();
        var bar=score.measures().get(m);
        float left=bar.left()*ink.w(), span=(bar.right()-bar.left())*ink.w(), g=r.gap();
        var run=new ArrayList<Hit>();
        for (int i=start;i<start+2;i++) {
            var n=score.notes().get(i);
            if (n.staffCount()!=1 || n.tupletDivisor()!=1 || n.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || n.articulations()!=0 || n.crossStaffBeam() || n.unbeamedDurationBeats()>1
                    || score.clockContextSource().ownsNote(i)) return List.of();
            boolean leading = n.leadingRestBeats()!=0;
            if (leading || n.followingRestBeats()!=0) {
                if (leading && (i!=start || n.leadingRestBeats()!=rest.durationBeats()
                            || rest.positionInMeasure()>=n.positionInMeasure() || n.followingRestBeats()!=0)
                        || !leading && (i!=start+1 || n.followingRestBeats()!=rest.durationBeats()
                            || rest.positionInMeasure()<=n.positionInMeasure())) return List.of();
                n = n.withLeadingRest(0).withFollowingRest(0);
            }
            int x=Math.round(left+span*n.positionInMeasure()),y=Math.round(n.pageY()*ink.h());
            if (ink.mass(x,y)<59) return List.of();
            run.add(new Hit(i,n,new ScriptRailGroups.Head(x,y,x,1),false));
        }
        int x=Math.round(left+span*rest.positionInMeasure()),y=Math.round(rest.pageY()*ink.h());
        int best=65,bx=0,by=0;
        for(int u=x-r.d(.54);u<=x+r.d(.54);u++) for(int v=y-r.d(.54);v<=y+r.d(.54);v++) {
            int density=ink.mass(u,v);
            if (density>best) { best=density;bx=u;by=v; }
        }
        if(bx<=left || bx>=left+span) return List.of();
        int step=ink.localStep(bx,by,r.top());
        if(step<0 || step>8) return List.of();
        var added=new ScoreNoteEvent(m,(bx-left)/span,step,0,1,by/(float)ink.h(),false)
                .withClef(run.get(0).n.clefBottomDiatonic());
        run.add(new Hit(-1,added,new ScriptRailGroups.Head(bx,by,bx,1),false));
        run.sort(java.util.Comparator.comparingInt(a->a.p.x()));
        var a=run.get(0).p;
        var b=run.get(1).p;
        var c=run.get(2).p;
        if (b.x()-a.x()<1.5f*g || c.x()-b.x()<1.5f*g || !dot(ink,b.x(),b.y())
                || !shaft(ink,a,1) || !shaft(ink,b,1)) return List.of();
        int dir=shaft(ink,c,-1) && flag(ink,c.x(),c.y()) ? 1 : -1;
        if (dir==-1 && (!shaft(ink,c,1) || !downFlag(ink,c))) return List.of();
        for (int i=0;i<3;i++) {
            var old=run.get(i);
            var n=old.n.withBeamDotsAndStem(i==2?1:0,i==1?1:0,i==2?dir:-1,i==2?0:1);
            run.set(i,new Hit(old.owner,n,old.p,false));
        }
        aliases.set(id);
        return run;
    }

    private static boolean shaft(LoopedDownFlags.Ink ink,ScriptRailGroups.Head p,int direction) {
        for (int x=p.x()-ink.dx(.45);x<=p.x()+ink.dx(.45);x++) {
            int hits=0;
            for(int i=ink.dx(.38);i<=ink.dx(1.63);i++)
                if(ink.band(p.y()+direction*i,x,x+2,158)>0) hits++;
            if(hits>=.94f*ink.gap()) return true;
        }
        return false;
    }

    private static boolean downFlag(LoopedDownFlags.Ink ink,ScriptRailGroups.Head p) {
        int count=0;
        for (int i=0;i<ink.dx(.86);i++) {
            int y=p.y()+ink.dx(1.05)-Math.round(.8f*i);
            if(ink.band(y,p.x()-ink.dx(.28)+i,p.x()-ink.dx(.12)+i,110)>0) count++;
        }
        return count>.47f*ink.gap();
    }

    private static boolean clipped(LoopedDownFlags.Ink ink,int x,int y) {
        // A pair of dashes touching a clipped lower row has no shaft leading
        // back toward the active staff. Keep any actual attached ledger head.
        for(int u=x-ink.dx(.6);u<=x+ink.dx(.6);u++) {
            int hits=0;
            for(int v=y-ink.dx(2);v<y-ink.dx(.6);v++)
                if(ink.band(v,u,u+1,155)>0) hits++;
            if(hits>.72f*ink.gap()) return false;
        }
        int bands=0, last=-100;
        for(int v=y-ink.dx(.9);v<=y+ink.dx(.9);v++) {
            if (ink.band(v,x-ink.dx(.8),x+ink.dx(.8),96)<1.22f*ink.gap()) continue;
            if (v-last>.3f*ink.gap()) bands++;
            last=v;
        }
        return bands>=2;
    }

    private static boolean dot(LoopedDownFlags.Ink ink,int x,int y) {
        int rows=0;
        for (int j=y-ink.dx(.33);j<=y+ink.dx(.33);j++) {
            int amount=ink.band(j,x+ink.dx(.69),x+ink.dx(1.5),100);
            if (amount>=.26f*ink.gap() && amount<.69f*ink.gap()
                    && ink.band(j,x-ink.dx(1.75),x-ink.dx(.7),124)<.5f*ink.gap()) rows++;
        }
        return rows>=.16f*ink.gap();
    }

    private static boolean flag(LoopedDownFlags.Ink ink,int x,int y) {
        int hits=0;
        for (int u=x+ink.dx(.4); u<=x+ink.dx(1.1); u++)
            for (int v=y-ink.dx(2.2); v<y-ink.dx(.85); v++) {
                if (ink.dark(u,v,93) && ink.dark(u,v+ink.dx(.19),93)) { hits++; break; }
            }
        return hits>.46f*ink.gap();
    }

    private static ScriptRailGroups.Head peak(ScriptRailGroups.Reader r,int left,int right,int top,int bottom) {
        int max=55;
        ScriptRailGroups.Head hit=null;
        for (int x=left;x<=right;x++) for (int y=top;y<=bottom;y++) {
            int mass=r.ink().mass(x,y);
            if (mass<=max) continue;
            int shaft=r.stem(x,y,-1);
            if (shaft<0) continue;
            hit=new ScriptRailGroups.Head(x,y,shaft,-1);
            max=mass;
        }
        return hit;
    }

    private static ScriptRailGroups.Head findHalf(ScriptRailGroups.Reader r,int left,int right) {
        ScriptRailGroups.Head result=null;
        int best=0;
        for (int x=left;x<=right;x++) for (int y=Math.round(r.top());y<=r.top()+4*r.gap();y++) {
            if (lips(r.ink(),x,y)<0) continue;
            int stem=r.stem(x+r.d(.43),y,-1);
            if (stem<0 || stem-x<.4f*r.gap()) continue;
            int value=r.ink().mass(x,y+r.d(.29))+r.ink().mass(x,y-r.d(.29));
            if (value<=best) continue;
            result=new ScriptRailGroups.Head(x,y,stem,-1);
            best=value;
        }
        return result;
    }

    private static int lips(LoopedDownFlags.Ink ink,int x,int y) {
        int maxUpper=0,maxLower=0,uy=0,ly=0;
        float g=ink.gap();
        for(int v=y-ink.dx(.94);v<=y+ink.dx(.94);v++) {
            if (Math.abs(v-y)<2 || ink.band(v,x-ink.dx(2),x-ink.dx(.88),125)>.68f*g) continue;
            int amount=ink.band(v,x-ink.dx(.75),x+ink.dx(.75),110);
            if(v<y && amount>maxUpper){maxUpper=amount;uy=v;}
            if(v>y && amount>maxLower){maxLower=amount;ly=v;}
        }
        return maxUpper>=.88f*g && maxLower>=.9f*g && ly-uy>.39f*g && ly-uy<1.3f*g ? (uy+ly)/2 : -1;
    }

    static void place(ScorePageInterpretation score,java.util.Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> out) {
        if (score.openingPickup() || !score.meterChanges().isEmpty() || score.beamSource().groups().size()<2
                || !score.clockContextSource().meters().isEmpty() || !score.clockContextSource().voiceGroups().isEmpty()
                || score.measures().size()<4 || score.measures().size()>24 || score.notes().size()>128
                || !score.beamSource().detachedColumns().isEmpty()
                || score.notes().stream().anyMatch(n -> n.staffCount()!=1)) return;
        var bars=new BitSet();
        var beam=new BitSet();
        for (var group:score.beamSource().resolve().groups()) {
            if (group.columns().size()!=2 || group.bridgeMask(0)!=1 || !group.engravingHooks().isEmpty()
                    || group.columns().get(0).owners().size()!=1 || group.columns().get(1).owners().size()!=1)
                return;
            int first=group.columns().get(0).owners().get(0);
            int m=score.notes().get(first).measureIndex();
            if (group.columns().get(1).owners().get(0)!=first+1 || m<0 || m>=score.measures().size()
                    || score.notes().get(first+1).measureIndex()!=m) return;
            bars.set(m);
            beam.set(first,first+2);
        }
        if(bars.cardinality()<2 || score.notes().stream().filter(n -> n.unbeamedDurationBeats()==2).count()<2) return;
        var plan=new java.util.IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        int matches=0;
        for (int start=0,end; start<score.notes().size(); start=end) {
            int m=score.notes().get(start).measureIndex();
            end=start+1;
            while(end<score.notes().size() && score.notes().get(end).measureIndex()==m) end++;
            if(score.rests().stream().anyMatch(a -> a.measureIndex()==m)) continue;
            double span=0;
            var row=score.notes().subList(start,end);
            float previous=-1;
            for(int j=start;j<end;j++) {
                var n=score.notes().get(j);
                if(n.leadingRestBeats()!=0 || n.followingRestBeats()!=0 || n.tupletDivisor()!=1
                        || n.staffCount()!=1 || n.articulations()!=0 || n.crossStaffBeam()
                        || n.positionInMeasure()<=previous || ScoreNoteTiming.grace(n)
                        || n.beamCount()>1 || n.stemDirection()==0 || n.augmentationDots()>1
                        || beam.get(j) && n.beamCount()!=1
                        || n.beamCount()==1 && !beam.get(j) && (j==start || j+1!=end
                            || score.notes().get(j-1).augmentationDots()!=1)) {
                    span=-1;
                    break;
                }
                previous=n.positionInMeasure();
                span+=ScoreNoteTiming.writtenDurationBeats(n);
            }
            if(span!=3) continue;
            matches++;
            double t=0;
            for(var n:row) {
                double len=ScoreNoteTiming.writtenDurationBeats(n);
                plan.put(n,new GrandStaffPulseClock.Placement(t,len,4));
                t+=len;
            }
        }
        if(matches>=4) plan.forEach(out::putIfAbsent);
    }
}
