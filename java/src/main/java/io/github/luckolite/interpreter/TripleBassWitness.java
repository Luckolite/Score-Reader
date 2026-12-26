// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Independent quarter bass attacks can corroborate single beams in the treble. */
final class TripleBassWitness {
    private TripleBassWitness() {}

    private static final class Trace {
        int x, y, hits;
    }

    record Ink(byte[] gray, int w, int h, float gap) {
        // Track thick, possibly inclined strokes. Two distinct rails are a veto.
        int rails(int left, int right, int mid) {
            int margin = Math.round(.38f*gap), reach = Math.round(4*gap);
            int from = left+margin, to = right-margin;
            if (to-from < .46*gap || from < 0 || to > w || mid < reach || mid+reach >= h) return -1;
            List<Trace> tracks = new ArrayList<>();
            for (int x = from; x < to; x++) {
                int y = mid-reach;
                while (y <= mid+reach) {
                    int start = y;
                    while (y <= mid+reach && (gray[y*w+x]&255) < 116) y++;
                    if (y-start >= Math.round(.30f*gap)) {
                        Trace found = null;
                        for (Trace t : tracks) {
                            if (t.x < x && x-t.x <= 2 && start-2 <= t.y && t.y <= y+1) {
                                found = t;
                                break;
                            }
                        }
                        if (found == null) {
                            found = new Trace();
                            tracks.add(found);
                        }
                        found.x = x;
                        found.y = (start+y-1)/2;
                        found.hits++;
                    }
                    y++;
                }
            }
            int count = 0;
            for (Trace t : tracks) if (t.hits >= .65*(to-from)) count++;
            return count;
        }
    }

    private record Column(int x, int mid, List<Integer> members) {
        void assign(List<ScoreNoteEvent> notes, boolean joined) {
            for (int i : members) {
                var n = notes.get(i);
                notes.set(i, n.withBeamDotsAndStem(joined ? 1 : 0, 0, n.stemDirection(), joined ? 0 : 1));
            }
        }
    }

    private record Pattern(List<Column> high, List<Column> low, boolean[] joined) {}

    private static Pattern read(ScorePageInterpretation score, int m, Ink ink, List<Integer> indices) {
        var bar = score.measures().get(m);
        List<Column> high = new ArrayList<>(), low = new ArrayList<>();
        boolean dot=false;
        for (int i : indices) {
            var n = score.notes().get(i);
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || n.augmentationDots() > 1 || n.unbeamedDurationBeats() > 1
                    || n.leadingRestBeats() > 0 || n.followingRestBeats() > 0 || (n.articulations() & NoteOrnament.GRACE) != 0) return null;
            if(n.augmentationDots()>0) dot=true;
            var lane = n.staffIndex() == 0 ? high : low;
            int x = Math.round(ink.w*(bar.left()+(bar.right()-bar.left())*n.positionInMeasure()));
            int mid = Math.round(ink.h*n.pageY()+ink.gap*(.5f*n.staffStep()-2));
            if (lane.isEmpty() || x-lane.get(lane.size()-1).x > .65*ink.gap)
                lane.add(new Column(x, mid, new ArrayList<>()));
            var col = lane.get(lane.size()-1);
            if (x < col.x || Math.abs(col.mid-mid) > .55*ink.gap) return null;
            col.members.add(i);
        }
        if (dot) {
            boolean[] flags=new boolean[high.size()];
            return parallel(high,low,score.notes(),ink,flags) ? new Pattern(high,low,flags) : null;
        }
        if (low.size() != 3 || high.size() < 4 || high.size() > 6) return null;
        for (var col : low) if (col.members.size() != 1) return null;
        for (var col : high) {
            int direction = 0;
            for (int index : col.members) {
                int stem = score.notes().get(index).stemDirection();
                if (direction*stem < 0) return null;
                if (stem != 0) direction = stem;
            }
        }
        for (int i = 1; i < low.size(); i++) {
            var prior = low.get(i-1);
            if (ink.rails(prior.x, low.get(i).x, prior.mid) != 0) return null;
        }
        boolean[] joined = new boolean[high.size()];
        for (int i = 1; i < high.size(); i++) {
            var prior = high.get(i-1);
            int count = ink.rails(prior.x, high.get(i).x, prior.mid);
            if (count < 0 || count > 1) return null;
            if (count == 1) joined[i-1] = joined[i] = true;
        }
        int ticks = 0;
        for (int i = 0; i < high.size(); i++) {
            if (ticks >= 6 || (ticks % 2 == 1 && !joined[i])) return null;
            if (ticks % 2 == 0 && Math.abs(high.get(i).x-low.get(ticks/2).x) > 1.65*ink.gap) return null;
            ticks += joined[i] ? 1 : 2;
        }
        return ticks == 6 ? new Pattern(high,low,joined) : null;
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
                                         List<PlayingTechniqueDetector.Staff> staffs) {
        return apply(score,null,gray,w,h,staffs);
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] gray, int w, int h,
                                         List<PlayingTechniqueDetector.Staff> staffs) {
        if (score == null || w < 1 || h < 1 || gray == null || (long)w*h != gray.length
                || !score.tremoloSource().pairs().isEmpty() || !score.multiRestGroups().isEmpty()
                || staffs == null || staffs.size() < 2 || score.meterChanges().stream()
                .noneMatch(m -> m.numerator() == 3 && m.denominator() == 4)) return score;
        var gaps = staffs.stream().mapToDouble(s -> s.gap()).sorted().toArray();
        float gap = (float)gaps[gaps.length/2];
        if (!(gap >= 10 && gap <= 32) || gaps[0] < gap*.8 || gaps[gaps.length-1] > gap*1.2) return score;
        Ink ink = new Ink(gray,w,h,gap);
        int size = score.measures().size();
        var bars = new ArrayList<List<Integer>>();
        for (int i = 0; i < size; i++) bars.add(new ArrayList<>());
        var notes = score.notes();
        boolean[] held = new boolean[size];
        for (int i = 0; i < notes.size(); i++) {
            int m = notes.get(i).measureIndex();
            if (m < 0 || m >= size) return score;
            bars.get(m).add(i);
        }
        for (var rest : score.rests()) {
            if (rest.measureIndex() < 0 || rest.measureIndex() >= size) return score;
            held[rest.measureIndex()] = true;
        }
        var beams = score.beamSource().resolve();
        for (var group : beams.groups()) for (var col : group.columns())
            for (int i : col.owners()) held[notes.get(i).measureIndex()] = true;
        for (var col : beams.detachedColumns())
            for (int i : col.owners()) held[notes.get(i).measureIndex()] = true;
        Pattern[] patterns = new Pattern[size];
        boolean triple = false;
        for (int m = 0; m < size; m++) {
            for (var change : score.meterChanges()) if (change.measureIndex() == m)
                triple = change.numerator() == 3 && change.denominator() == 4;
            if (triple && !held[m] && (m > 0 || !score.openingPickup())
                    && score.measures().get(m).cadenceQuarterBeats() == 0 && bars.get(m).size() <= 24)
                patterns[m] = read(score,m,ink,bars.get(m));
        }
        var extra=new java.util.TreeMap<Integer,List<ScoreNoteEvent>>();
        var edited = new ArrayList<>(notes);
        for (int m = 0; m < size; m++) {
            var p = patterns[m];
            if (p == null) continue;
            boolean repeats = false;
            for (int j = Math.max(0,m-2); j <= Math.min(size-1,m+2); j++)
                if (j != m && patterns[j] != null) repeats = true;
            if (!repeats) continue;
            if (labels!=null && labels.length==gray.length && (p.high.size()==3 || p.high.size()==5)
                    && parallel(p.high,p.low,notes,ink,new boolean[p.high.size()]))
                shadows(p,ink,labels,edited,extra);
            for (var c : p.low) c.assign(edited,false);
            for (int j = 0; j < p.high.size(); j++) p.high.get(j).assign(edited,p.joined[j]);
        }
        if (!extra.isEmpty() && score.clockContextSource().noteCount()==notes.size()) {
            var expanded=new ArrayList<ScoreNoteEvent>();
            var owners=new ArrayList<Integer>();
            for(int i=0;i<edited.size();i++) {
                var additions=extra.get(i);
                if (additions!=null) for(var n:additions) {
                    owners.add(-1);
                    expanded.add(n);
                }
                expanded.add(edited.get(i));
                owners.add(i);
            }
            return score.withNotes(expanded,owners)
                    .withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
        }
        return notes.equals(edited) ? score : score.withNotes(edited, IntStream.range(0,notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }
    static boolean place(List<ScoreNoteEvent> row, java.util.Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> out) {
        if (row.size() < 7) return openingHalf(row,out);
        if (row.size() > 24) return false;
        if (placeParallel(row,out)) return true;
        var high = new ArrayList<ScoreNoteEvent>();
        var low = new ArrayList<ScoreNoteEvent>();
        for (var n : row) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.boundaryTies() != 0 || n.tiedFromPrevious() || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || n.unbeamedDurationBeats() > 1
                    || n.leadingRestBeats() > 0 || n.followingRestBeats() > 0 || ScoreNoteTiming.grace(n)
                    || n.beamCount() > 1 || (n.staffIndex() == 1 && n.beamCount() != 0)) return false;
            (n.staffIndex() == 0 ? high : low).add(n);
        }
        if (low.size() != 3 || high.size() < 4) return false;
        var order = java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure);
        low.sort(order);
        high.sort(order);
        double x = -1;
        int ticks = 0, beams = -1, direction = 0, columns = 0;
        var plan = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        for (var n : high) {
            double at = n.positionInMeasure();
            if (at-x > .055) {
                if (at-x < .093 || ticks >= 6 || (ticks%2 == 1 && n.beamCount() != 1)) return false;
                if (ticks%2 == 0) {
                    var bass = low.get(ticks/2);
                    if (Math.abs(at-bass.positionInMeasure()) > .117) return false;
                    plan.put(bass,new GrandStaffPulseClock.Placement(ticks/2,1,3));
                }
                columns++;
                x = at;
                direction = 0;
                beams = n.beamCount();
                ticks += 2-beams;
            }
            if (n.beamCount() != beams || direction*n.stemDirection() < 0) return false;
            if (n.stemDirection() != 0) direction = n.stemDirection();
            double duration = 1-.5*beams;
            plan.put(n,new GrandStaffPulseClock.Placement(ticks*.5-duration,duration,3));
        }
        if (ticks != 6 || columns < 4) return false;
        out.putAll(plan);
        return true;
    }
    // A weak contour in the paper cannot extend a complete quarter pulse.
    // Keep even small dark dot cores outside the horizontal rule bands.
    private static boolean darkDot(Ink ink, int x, int y) {
        int lo=x+Math.round(.74f*ink.gap), hi=x+Math.round(1.95f*ink.gap);
        int r=Math.round(.76f*ink.gap);
        if (lo<0 || hi>=ink.w || y-r<0 || y+r>=ink.h) return true;
        for(int v=y-r;v<y+r;v++) {
            int dark=0, top=0, bottom=0;
            for (int u=lo;u<hi;u++) {
                boolean a=(ink.gray[v*ink.w+u]&255)<96, b=(ink.gray[(v+1)*ink.w+u]&255)<96;
                if(a) top++;
                if(b) bottom++;
                if (a && b) {
                    dark++;
                }
            }
            if (dark>=2 && Math.max(top,bottom)<.8*ink.gap) return true;
        }
        return false;
    }

    private static boolean parallel(List<Column> high, List<Column> low, List<ScoreNoteEvent> notes,
                                    Ink ink, boolean[] joined) {
        if (low.size()!=3 || high.size()!=3 && high.size()!=5) return false;
        for(var lane:List.of(low, high)) for(var col:lane) {
            int direction=0;
            for(int j:col.members) {
                int stem=notes.get(j).stemDirection();
                if (direction*stem<0) return false;
                if (stem!=0) direction=stem;
            }
        }
        boolean moving=high.size()==5;
        for (int i=0;i<3;i++) {
            var c=low.get(i);
            if (i>0 && ink.rails(low.get(i-1).x,c.x,c.mid)!=0) return false;
            for (int j:c.members) {
                var n=notes.get(j);
                if (n.augmentationDots()>0 && darkDot(ink,c.x,Math.round(n.pageY()*ink.h))) return false;
            }
        }
        int a=low.get(1).x-low.get(0).x, b=low.get(2).x-low.get(1).x;
        if (Math.min(a,b)<3.4*ink.gap || Math.max(a,b)>1.28*Math.min(a,b)) return false;
        int previous=-1;
        for (int i=0;i<high.size();i++) {
            var c=high.get(i);
            for(int j:c.members) if(notes.get(j).augmentationDots()>0) return false;
            if (i>0 && ink.rails(high.get(i-1).x,c.x,c.mid)!=(moving?1:0)) return false;
            double slot=(c.x-low.get(0).x)*4.0/(a+b);
            int tick=(int)Math.round(slot);
            if (tick<0 || tick>5 || tick<=previous || Math.abs(slot-tick)>.34 || !moving && tick%2!=0)
                return false;
            previous=tick;
            joined[i]=moving;
        }
        return true;
    }

    private static boolean placeParallel(List<ScoreNoteEvent> row,
            java.util.Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> out) {
        float[] x={-1,-1,-1};
        boolean moving=false;
        int count=0;
        for(var n:row) {
            if (n.staffCount()!=2 || n.tupletDivisor()!=1 || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.boundaryTies()!=0 || n.leadingRestBeats()>0 || n.followingRestBeats()>0
                    || n.unbeamedDurationBeats()>1 || n.augmentationDots()!=0 || ScoreNoteTiming.grace(n)) return false;
            if (n.staffIndex()==0) {
                if(n.beamCount()==1) moving=true;
                continue;
            }
            if (n.beamCount()!=0) return false;
            if (count==0 || n.positionInMeasure()-x[count-1]>.055) {
                if(count==3) return false;
                x[count++]=n.positionInMeasure();
            }
        }
        if (count!=3 || x[0]>.22 || x[2]<.68 || Math.abs(x[0]+x[2]-2*x[1])>.10) return false;
        int mask=0;
        var plan=new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        for(var n:row) {
            double slot=(n.positionInMeasure()-x[0])*4.0/(x[2]-x[0]);
            int tick=(int)Math.round(slot);
            boolean eighth=moving && n.staffIndex()==0;
            if (tick<0 || tick>5 || Math.abs(slot-tick)>.36 || !eighth && tick%2!=0
                    || n.beamCount()!=(eighth?1:0)) return false;
            if (n.staffIndex()==0) mask|=1<<tick;
            plan.put(n,new GrandStaffPulseClock.Placement(tick*.5,eighth?.5:1,3));
        }
        if (moving ? Integer.bitCount(mask)<5 : Integer.bitCount(mask)!=3) return false;
        out.putAll(plan);
        return true;
    }

    // A single shaft-aligned half chord in both parts begins on the downbeat.
    // Side bearings before a double rule need not indicate an initial rest.
    private static boolean openingHalf(List<ScoreNoteEvent> row,
            java.util.Map<ScoreNoteEvent,GrandStaffPulseClock.Placement> out) {
        if (row.size()<3 || row.size()>5) return false;
        float x=row.get(0).positionInMeasure();
        if (!(x>0 && x<=.35)) return false;
        int bass=0;
        for(var n:row) {
            if(n.positionInMeasure()!=x || n.staffCount()!=2 || n.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || n.augmentationDots()!=0 || n.unbeamedDurationBeats()!=2 || n.beamCount()!=0
                    || n.stemDirection()!=1 || n.tupletDivisor()!=1 || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.boundaryTies()!=0 || n.leadingRestBeats()>0 || n.followingRestBeats()>0
                    || ScoreNoteTiming.grace(n)) return false;
            if(n.staffIndex()==1) bass++;
        }
        if (bass!=1) return false;
        for (var n:row) out.put(n,new GrandStaffPulseClock.Placement(0,2,3));
        return true;
    }
    // Require both a model symbol and a broad dark core before expanding
    // an ambiguous column. Staff rules and thin stems fail the area test.
    private static boolean head(Ink ink, byte[] labels, int x, int y) {
        int r=Math.round(.32f*ink.gap), h=Math.round(.38f*ink.gap), w=ink.w;
        if(x-r<0 || x+r>=w || y-h<0 || y+h>=ink.h) return false;
        int symbols=0,dark=0,area=(2*r+1)*(2*h+1);
        for(int v=y-h;v<=y+h;v++) for(int u=x-r;u<=x+r;u++) {
            int at=v*w+u;
            if (labels[at]==OmrMeasurePostProcessor.SYMBOL || labels[at]==OmrMeasurePostProcessor.CLEF_OR_KEY)
                symbols++;
            if ((ink.gray[at]&255)<100) dark++;
        }
        return symbols>=.48*area && dark>=.7*area;
    }

    private static ScoreNoteEvent addition(Ink ink, ScoreNoteEvent owner, int step, float x, int y, int beam) {
        return new ScoreNoteEvent(owner.measureIndex(),x,step,owner.staffIndex(),2,y/(float)ink.h,
                false,0,beam,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,1-beam)
                .withStemDirection(-1).withClef(owner.clefBottomDiatonic());
    }

    private static void shadows(Pattern p, Ink ink, byte[] labels, List<ScoreNoteEvent> notes,
                                java.util.Map<Integer,List<ScoreNoteEvent>> extra) {
        var hi=p.high;
        if (hi.size()==5) {
            for(int j=1;j<hi.size();j++) {
                var left=hi.get(j-1);
                var right=hi.get(j);
                double beat=.5*(p.low.get(2).x-p.low.get(0).x);
                if (Math.abs((right.x-left.x)/beat-1)>.14 || left.members.size()!=1 || right.members.size()!=1) continue;
                int x=(left.x+right.x+1)/2, mid=(left.mid+right.mid+1)/2;
                int y=ledger(ink,x,mid);
                if (y<0 || above(ink,labels,x,y)>=0) continue;
                if (!head(ink,labels,x,y) || ink.rails(left.x,x,mid)!=1 || ink.rails(x,right.x,mid)!=1) continue;
                boolean peer=false;
                for(var c:hi) for(int i:c.members) {
                    var n=notes.get(i);
                    if (n.staffStep()!=10 || n.stemDirection()>=0 || c.members.size()!=1
                            || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.articulations()!=0) continue;
                    int line=ledger(ink,c.x,c.mid);
                    if(line<0 || Math.abs(n.pageY()*ink.h-line)>.36*ink.gap) continue;
                    int center=above(ink,labels,c.x,line);
                    if(center<0) continue;
                    notes.set(i,addition(ink,n,11,n.positionInMeasure(),center,1));
                    peer=true;
                }
                if (!peer) continue;
                int index=right.members.get(0);
                var a=notes.get(left.members.get(0));
                float at=(a.positionInMeasure()+notes.get(index).positionInMeasure())*.5f;
                extra.put(index,List.of(addition(ink,a,10,at,y,1)));
            }
            return;
        }
        if (hi.size()!=3) return;
        for(var lane:List.of(hi,p.low)) for(var col:lane) {
            if(col.members.size()!=1) continue;
            int index=col.members.get(0);
            var owner=notes.get(index);
            if(owner.stemDirection()>0 || owner.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            var added=new ArrayList<ScoreNoteEvent>();
            for(int step=1;step<=7;step++) {
                if (Math.abs(owner.staffStep()-step)<2) continue;
                int y=col.mid+Math.round((2-step*.5f)*ink.gap);
                if (!head(ink,labels,col.x,y)) continue;
                boolean corroborated=false;
                for(var other:lane) if(other.members.size()>1) for(int i:other.members)
                    if(notes.get(i).staffStep()==step) corroborated=true;
                if (!corroborated && (step!=owner.staffStep()-2 || !tail(ink,col.x,y))) continue;
                added.add(addition(ink,owner,step,owner.positionInMeasure(),y,0));
            }
            if (!added.isEmpty() && added.size()<=2 && (added.size()==1 || added.get(1).staffStep()-added.get(0).staffStep()>1))
                extra.put(index,added);
        }
    }

    private static boolean tail(Ink ink,int x,int y) {
        for(int u=Math.max(x-Math.round(.55f*ink.gap),0);u<=x;u++) {
            int hits=0;
            for(int v=y;v<=y+Math.round(1.45f*ink.gap) && v<ink.h;v++) if ((ink.gray[v*ink.w+u]&255)<120) hits++;
            if(hits>1.18*ink.gap) return true;
        }
        return false;
    }
    // Resolve a broad first ledger separately from a head over its upper edge.
    // A shaft by itself does not have enough independent NOTEHEAD support.
    private static int ledger(Ink ink,int x,int mid) {
        int y=mid-Math.round(3*ink.gap), r=Math.round(.59f*ink.gap), span=Math.round(1.06f*ink.gap);
        if (x<span || x+span>=ink.w || y<r || y+r>=ink.h) return -1;
        int first=-1,last=-1;
        for(int v=y-r;v<=y+r;v++) {
            int count=0;
            for(int u=x-span;u<=x+span;u++) if ((ink.gray[v*ink.w+u]&255)<110) count++;
            if(count<1.34*ink.gap) continue;
            if (first<0) first=v;
            else if (v!=last+1) return -1;
            last=v;
        }
        return first<0 || last-first+1<.24*ink.gap || last-first+1>.66*ink.gap ? -1 : (first+last+1)/2;
    }

    private static int above(Ink ink,byte[] labels,int x,int line) {
        int start=line-Math.round(1.55f*ink.gap), end=line-Math.round(.44f*ink.gap), r=Math.round(.59f*ink.gap);
        if (start<0) return -1;
        int count=0,sum=0;
        for(int v=start;v<=end;v++) for(int u=x-r;u<=x+r;u++) {
            int at=v*ink.w+u;
            if (labels[at]==OmrMeasurePostProcessor.NOTEHEAD && (ink.gray[at]&255)<110) {
                count++;
                sum+=v;
            }
        }
        if(count<.36*ink.gap*ink.gap) return -1;
        int center=Math.round(sum/(float)count);
        return line-center>=.65*ink.gap && line-center<=1.22*ink.gap ? center : -1;
    }
}
