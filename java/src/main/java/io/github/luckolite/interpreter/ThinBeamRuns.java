// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Resolve fast downward-stem runs by counting separated rails between adjacent shafts.
 * A standalone flag or visible rest must account for any uncovered column or gap. */
final class ThinBeamRuns {
    private ThinBeamRuns() {}
    private record Head(int owner, int x, int y) {}
    private record Rest(int x, int y, int height, int flags) {}
    private record Run(List<Head> heads, int[] depth, List<ScoreBeamSource.Group> groups, Rest rest, int after) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        var src = score.clockContextSource();
        if (ink == null || staffs == null || staffs.size() != 1 || staffs.get(0).count() != 1
                || notes.size() < 6 || notes.size() > 128 || score.meterChanges().size() != 1
                || score.meterChanges().get(0).measureIndex() != 0 || score.meterChanges().get(0).quarterBeats() != 2
                || src.noteCount() != notes.size() || !score.rests().isEmpty() || !score.tremoloSource().pairs().isEmpty()
                || !score.beamSource().detachedColumns().isEmpty()) return score;
        float g = staffs.get(0).gap();
        if (g < 10 || h > 22*g) return score;
        var groups = new ArrayList<>(score.beamSource().groups());
        var source = score.beamSource().resolve().groups();
        var rests = new ArrayList<ScoreRestEvent>();
        var changed = new ArrayList<>(notes);
        var drop = new BitSet();
        int matched = 0;
        for (int start=0, end; start<notes.size(); start=end) {
            int m = notes.get(start).measureIndex();
            end = start+1;
            while (end < notes.size() && notes.get(end).measureIndex() == m) end++;
            if (end-start < 3 || end-start > 12 || m < 0 || m >= score.measures().size()) continue;
            var bar = score.measures().get(m);
            float l = bar.left()*w, width = (bar.right()-bar.left())*w;
            var run = read(score,ink,w,h,g,m,start,end,l,width);
            if (run == null) continue;
            var retained = new ArrayList<>(run.groups);
            boolean conflict = false;
            for (var current : source) {
                boolean intersects = false;
                for (var col : current.columns()) for (int i : col.owners())
                    if (i >= start && i < end) intersects = true;
                if (!intersects) continue;
                if (!retained.removeIf(candidate -> candidate.columns().equals(current.source().columns())
                        && candidate.bridges().equals(current.source().bridges())
                        && current.source().hooks().isEmpty() && current.source().tupletMark() == null)) conflict=true;
            }
            if (conflict) continue;
            matched++;
            groups.addAll(retained);
            drop.set(start,end);
            for (int i=0; i<run.heads.size(); i++) {
                int id = run.heads.get(i).owner;
                drop.clear(id);
                var n = notes.get(id).withBeamAndStem(run.depth[i],-1,0);
                if (i == run.after && run.rest != null) {
                    var r = run.rest;
                    float beats = r.flags==1 ? .5f : .25f;
                    rests.add(new ScoreRestEvent(m,(r.x-l)/width,r.y/(float)h,r.height/(float)h,0,1,beats));
                    n = n.withFollowingRest(beats);
                }
                changed.set(id,n);
            }
        }
        if (matched < 2 || groups.size()>ScoreBeamSource.MAX_COLUMNS) return score;
        var owners = new ArrayList<Integer>();
        var keep = new ArrayList<ScoreNoteEvent>();
        for (int i=0; i<notes.size(); i++) if (!drop.get(i)) {
            owners.add(i);
            keep.add(changed.get(i));
        }
        var result = score.withNotes(keep,owners);
        return result.withBeamSource(new ScoreBeamSource(groups,List.of(),result.beamSource().noteOrigins()))
                .withRests(rests).withClockContextSource(src.withoutUnownedNotes(drop).withRestCount(rests.size()));
    }

    private static Run read(ScorePageInterpretation score, byte[] ink, int w, int h, float g,
            int m, int start, int end, float l, float width) {
        var ns = score.notes();
        var heads = new ArrayList<Head>();
        for (int i=start; i<end; i++) {
            var n=ns.get(i);
            if (n.staffCount()!=1 || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor()!=1
                    || n.articulations()!=0 || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0
                    || n.unbeamedDurationBeats()>1 || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.boundaryTies()!=0 || score.clockContextSource().ownsNote(i)) return null;
            int x=Math.round(l+width*n.positionInMeasure()), y=Math.round(n.pageY()*h);
            if (x < g || x+g >= w || y < g || y+g >= h) return null;
            heads.add(new Head(i,x,y));
        }
        // The dot between the two heads and the end of the same primary
        // beam can both be promoted to noteheads in a dotted run.
        if (heads.size() >= 5 && ns.get(start+1).augmentationDots()==1) {
            var tip=heads.get(0);
            var head=heads.get(1);
            var dot=heads.get(2);
            if (Math.abs(tip.x-head.x+.55f*g)<.24f*g && tip.y-head.y>2*g && tip.y-head.y<3.5f*g
                    && dot.x-head.x>.75f*g && dot.x-head.x<1.4f*g && Math.abs(dot.y-head.y)<.25f*g
                    && connectedTip(ink,w,tip,head,g)
                    && roundDot(ink,w,dot,g) && clear(score,tip.owner) && clear(score,dot.owner)) {
                heads.remove(2);
                heads.remove(0);
            }
        }
        int count=heads.size();
        int[] links=new int[count], depth=new int[count];
        var groups=new ArrayList<ScoreBeamSource.Group>();
        Rest rest=null;
        int after=-1, first=0, strong=0;
        for (int i=0; i<count; i++) {
            var a=heads.get(i);
            if (ns.get(a.owner).stemDirection()>0 || !descending(ink,w,h,a,g)) return null;
            var b=i+1<count ? heads.get(i+1) : null;
            if (b!=null) {
                if (b.x-a.x<1.35f*g || b.x-a.x>6*g) return null;
                if (b.x-a.x<3.2f*g) links[i]=crossings(ink,w,h,a,b,g);
            }
            if (links[i]>0) {
                depth[i]=Math.max(depth[i],links[i]);
                depth[i+1]=links[i];
                if (links[i]>1) strong++;
                continue;
            }
            if (first<i) {
                var columns=new ArrayList<ScoreBeamSource.Column>();
                var bridges=new ArrayList<Integer>();
                for (int j=first; j<=i; j++) {
                    var origin=score.beamSource().noteOrigins().get(heads.get(j).owner);
                    if (origin.isEmpty() || !columns.isEmpty()
                            && origin.get().pageIndex()!=columns.get(0).members().get(0).pageIndex()) return null;
                    var column = new ScoreBeamSource.Column(List.of(origin.get()));
                    if (columns.contains(column)) return null;
                    columns.add(column);
                    if (j<i) bridges.add((1<<links[j])-1);
                }
                groups.add(new ScoreBeamSource.Group("scanned-rails-"+m+"-"+first,columns,bridges,List.of()));
            } else {
                if (ns.get(a.owner).beamCount()!=1 || !flag(ink,w,h,a,g)) return null;
                depth[i]=1;
            }
            first=i+1;
            int right=b==null ? Math.round(l+width) : b.x;
            if (right-a.x>3.1f*g) {
                if (rest!=null) return null;
                rest=rest(ink,w,h,a.x+Math.round(.87f*g),right-(b==null ? 0 : Math.round(g)),g);
                if (rest==null) return null;
                after=i;
            }
        }
        if (strong==0 || heads.size()!=end-start && (links[0]!=1 || links[1]!=3)) return null;
        double span=rest==null ? 0 : rest.flags==1 ? .5 : .25;
        for (int i=0; i<count; i++) {
            var n=ns.get(heads.get(i).owner);
            span+=ScoreNoteTiming.writtenDurationBeats(n.withBeamAndStem(depth[i],-1,0));
        }
        return span==2 ? new Run(heads,depth,groups,rest,after) : null;
    }

    private static boolean clear(ScorePageInterpretation score,int i) {
        return score.slurSource().noteOrigins().get(i).isEmpty()
                && score.notes().get(i).writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    private static boolean descending(byte[] ink,int w,int h,Head a,float g) {
        int d=Math.round(.18f*g), dark=0;
        for (int y=a.y-d; y<=a.y+d; y++)
            for (int x=a.x-d; x<=a.x+d; x++) if ((ink[y*w+x]&255)<136) dark++;
        if (dark<=.65f*(2*d+1)*(2*d+1) || a.y+1.42f*g>=h) return false;
        int hits=0;
        for (int j=Math.round(.2f*g); j<=1.4f*g; j++)
            for (int x=a.x-Math.round(.9f*g); x<=a.x-.22f*g; x++)
                if ((ink[(a.y+j)*w+x]&255)<174) { hits++; break; }
        return hits>1.03f*g;
    }

    private static boolean connectedTip(byte[] ink,int w,Head tip,Head head,float g) {
        int count=0, pad=Math.round(.32f*g);
        for (int y=head.y; y<=tip.y; y++)
            for (int x=tip.x-pad; x<=tip.x+pad; x++)
                if ((ink[y*w+x]&255)<174) { count++; break; }
        return count>.86f*(tip.y-head.y);
    }

    private static boolean roundDot(byte[] ink,int w,Head p,float g) {
        int d=Math.round(.65f*g);
        boolean[] seen={false};
        new PrintedInkComponents().scan(ink,w,p.x-d,p.y-d,p.x+d,p.y+d,135,(l,t,r,b,c)->{
            if (l<=p.x && p.x<r && t<=p.y && p.y<b && r-l<.8f*g && b-t<.78f*g
                    && c>.14f*g*g && c>.56f*(b-t)*(r-l)) seen[0]=true;
            return true;
        });
        return seen[0];
    }

    private static int crossings(byte[] ink,int w,int h,Head a,Head b,float g) {
        int[] votes=new int[4];
        for (int j=0; j<5; j++) {
            float fraction=.28f+j*.1f;
            int x=Math.round(a.x+fraction*(b.x-a.x)-.56f*g);
            int y=Math.round(a.y+fraction*(b.y-a.y));
            int start=0, bands=0;
            for (int row=y; row<=y+3.8f*g && row<h; row++) {
                if ((ink[row*w+x]&255)<135) {
                    if (start==0) start=row;
                } else if (start!=0) {
                    if (start-y>.39f*g && start-y<3.46f*g && row-start>.27f*g && row-start<.89f*g)
                        bands++;
                    start=0;
                }
            }
            if (bands<=3) votes[bands]++;
        }
        for (int i=1; i<=3; i++) if (votes[i]>=3) return i;
        return 0;
    }

    private static boolean flag(byte[] ink,int w,int h,Head p,float g) {
        if (p.y+2*g>=h) return false;
        int hits=0;
        for (int j=0; j<g; j++) {
            int y=Math.round(p.y+1.67f*g-j*.71f), x=Math.round(p.x-.5f*g+j);
            if ((ink[y*w+x]&255)<145) hits++;
        }
        return hits>.55f*g;
    }

    private static Rest rest(byte[] ink,int w,int h,int left,int right,float g) {
        if (right>w || left<0 || right-left<1.4f*g) return null;
        var list=new ArrayList<Rest>();
        new PrintedInkComponents().scan(ink,w,left,0,right,h,135,(l,t,r,b,c)->{
            if (r-l<1.3f*g || r-l>2.4f*g || b-t<1.9f*g || b-t>3.6f*g || c<.95f*g*g) return true;
            int x=Math.round(l+.33f*(r-l)), bands=0, run=0;
            for (int y=t; y<b; y++) {
                if ((ink[y*w+x]&255)<136) run++;
                else {
                    if (run>.25f*g && run<.8f*g) bands++;
                    run=0;
                }
            }
            if (bands==1 || bands==2) list.add(new Rest((l+r)/2,(t+b)/2,b-t,bands));
            return true;
        });
        return list.size()==1 ? list.get(0) : null;
    }
}
