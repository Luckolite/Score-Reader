// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;

/** Detached, upward returning flags in manuscript. Both arms and the bend must be visible. */
final class LoopedDownFlags {
    private LoopedDownFlags() {}

    record Ink(byte[] gray, int w, int h, float gap) {
        boolean dark(int x, int y, int limit) {
            return x >= 0 && x < w && y >= 0 && y < h && (gray[y*w+x]&255) < limit;
        }
        int dx(double n) { return (int)Math.round(n*gap); }
        int mass(int x, int y) {
            int r = dx(.32), count = 0;
            for (int i = x-r; i <= x+r; i++)
                for (int j = y-r; j <= y+r; j++) if (dark(i,j,82)) count++;
            return 100 * count / ((2*r+1)*(2*r+1));
        }
        int band(int y, int first, int last, int limit) {
            int pixels = 0;
            for (int u = first; u <= last; u++) if (dark(u,y,limit)) pixels++;
            return pixels;
        }
        int stem(int x, int y) {
            int count = 0;
            for (int v = y+dx(.55); v <= y+dx(2); v++)
                if (band(v, x+dx(.23), x+dx(.95), 154) != 0) count++;
            return count;
        }
        boolean loop(int x, int y) {
            if (mass(x,y) < 55 || stem(x,y) < 1.15*gap) return false;
            int parallel = 0, open = 0;
            for (int v = y+dx(.46); v <= y+dx(1.72); v++) {
                if (band(v, x+dx(1.34), x+dx(2.14), 145) > 0) parallel++;
                if (band(v, x+dx(.95), x+dx(1.28), 140) == 0) open++;
            }
            if (parallel < gap || open < .72*gap) return false;
            int turn = 0;
            for (int v = y+dx(1.96); v <= y+dx(3.36); v++) {
                if (band(v,x+dx(.69),x+dx(1.48),120) >= .41*gap
                        && band(v,x+dx(1),x+dx(1.2),120) > 0) turn++;
            }
            return turn >= .12*gap;
        }
        int localStep(int x, int y, float top) {
            int best = 0, row = -1;
            int radius = dx(2.7);
            for (int v = Math.round(top-.65f*gap); v <= top+.65*gap; v++) {
                int total = 0, rules = 0;
                for (int k = 0; k < 5; k++) {
                    int count = band(v+dx(k),x-radius,x+radius,171);
                    if (count > 1.1*radius) rules++;
                    total += count;
                }
                if (rules >= 3 && total > best) { best = total; row = v; }
            }
            if (row < 0) return -1;
            float delta = 2*(y-row)/gap;
            return Math.abs(delta-Math.round(delta)) > .4 ? -1 : 8-Math.round(delta);
        }
        boolean sharp(int x, int y) {
            int first = -1, last = -1;
            for (int u = x-dx(.82); u <= x+dx(.42); u++) {
                int height = 0;
                for (int v = y-dx(1.24); v <= y+dx(1.66); v++)
                    if (dark(u,v,160) || dark(u+1,v,160)) height++;
                if (height < 2.14*gap) continue;
                if (first < 0) first = u;
                last = u;
            }
            if (first < 0 || last-first < .34*gap || last-first > .94*gap) return false;
            int bars = 0, previous = -100;
            for (int v = y-dx(.7); v <= y+dx(.92); v++) {
                if (band(v,first-dx(.14),last+dx(.23),115) < .82*gap) continue;
                if (v-previous > .18*gap) bars++;
                previous = v;
            }
            return bars == 2;
        }
    }

    // A centered manuscript shaft may have a thin returning flag well
    // outside a printed flag box. Require an open interior, outer arm and
    // bottom turn on both rasters. A straight quarter has neither arm.
    static int centered(Ink z,int x,int y,boolean raw) {
        return centered(z,x,y,raw,false);
    }

    private static int centered(Ink z,int x,int y,boolean raw,boolean shortArm) {
        int stem=0,open=0,outer=0,turn=0,upper=0;
        for (int d=z.dx(.65);d<=z.dx(2.35);d++) {
            int row=y+d;
            if (z.band(row,x-z.dx(.28),x+z.dx(.84),156)>0) stem++;
            if (z.band(row,x+z.dx(.98),x+z.dx(1.42),145)==0) open++;
            int right=z.band(row,x+z.dx(1.48),x+z.dx(2.68),185);
            if (right>0 && right<=z.dx(.56)) outer++;
        }
        if (stem<1.3f*z.gap || open<(shortArm?.82f:1.1f)*z.gap) return -1;
        for (int d=z.dx(2.18);d<=z.dx(3.25);d++) {
            int row=y+d;
            if (z.band(row,x+z.dx(.42),x+z.dx(1.8),raw?171:145)>=z.dx(.4)
                    && z.band(row,x-z.dx(.5),x+z.dx(.07),135)<z.dx(.22)) turn++;
        }
        if (outer<.35f*z.gap && (turn==0 || raw && LedgerDividedOval.plainShaft(z,x,y))) return 0;
        if (outer<z.gap || turn<(raw?1:z.dx(.16))) return -1;
        for (int d=-z.dx(1.2);d<z.dx(shortArm?.85:.55);d++)
            if (z.band(y+d,x+z.dx(1.62),x+z.dx(2.77),151)>0) upper++;
        return upper>=(shortArm?.28f:.75f)*z.gap?1:-1;
    }

    // Ordinary quarters have no narrow returning arm away from the
    // shaft. Sample at the existing owners before scanning the full lane.
    private static boolean possibleTurns(Ink source,List<Integer> ids,List<ScoreNoteEvent> notes,
            float left,float width) {
        int turns=0;
        for (int k=0;k<ids.size();k++) {
            var n=notes.get(ids.get(k));
            int x=Math.round(left+n.positionInMeasure()*width),y=Math.round(source.h*n.pageY());
            if (!source.dark(x,y,145)) return false;
            int right=x+source.dx(3.15);
            if (k+1<ids.size()) right=Math.min(right,Math.round(left+notes.get(ids.get(k+1)).positionInMeasure()*width)-source.dx(.8));
            int samples=0;
            for (int j=0;j<8;j++) {
                int band=source.band(y+source.dx(.63+j*.22),x+source.dx(1.05),right,185);
                if (band>0 && band<source.gap*.75f) samples++;
            }
            if (samples>=4 && ++turns==3) return true;
        }
        return false;
    }

    // A line of returning eighth flags may resolve to a plain up-stem
    // quarter. Every missing owner needs its own bent flag on both planes.
    private static List<ScoreNoteEvent> returns(List<ScoreNoteEvent> notes,List<Integer> ids,
            PlayingTechniqueDetector.Staff row,Ink raw,Ink gray,float left,float width) {
        var first=notes.get(ids.get(0));
        var pitch=new ScriptRailGroups.Reader(gray,row.top(),row.gap(),true);
        scan: for (float factor:new float[]{1,.96f,1.04f}) {
            float gap=row.gap()*factor;
            var source=new Ink(raw.gray,raw.w,raw.h,gap);
            var ink=new Ink(gray.gray,gray.w,gray.h,gap);
            var reader=new ScriptRailGroups.Reader(ink,row.top(),gap,true);
            var original=new ScriptRailGroups.Reader(source,row.top(),gap,true);
            var heads=reader.read(Math.round(left+.7f*gap),Math.round(left+width-1.4f*gap)).stream()
                    .filter(n -> n.y()>=row.top()-gap && n.y()<=row.bottom()+.5f*gap).toList();
            if (heads.size()!=7) continue;
            var result=new ArrayList<ScoreNoteEvent>();
            int pos=0,normal=0;
            for (int i=0;i<heads.size();i++) {
                var head=heads.get(i);
                int x=head.x(),y=head.y(),step=pitch.step(head);
                if (head.dir()!=(i==6?-1:1) || source.mass(x,y)<48) continue scan;
                if (i>0) {
                    var before=heads.get(i-1);
                    if (x-before.x()<3*gap || x-before.x()>6.3f*gap
                            || original.bridges(before,head,true)!=0) continue scan;
                }
                if (i<6) {
                    int confidence=bent(source,ink,x,y);
                    if (confidence==0) continue scan;
                    if (confidence==2) normal++;
                } else {
                    int support=0;
                    for (int j=source.dx(.6);j<=source.dx(2.65);j++)
                        if (source.band(y-j,x-source.dx(.35),x+source.dx(.65),183)>0) support++;
                    if (support<1.25f*gap) continue scan;
                }
                if (pos>=ids.size()) continue scan;
                var n=notes.get(ids.get(pos));
                if (Math.abs(left+n.positionInMeasure()*width-x)<=.56f*gap) {
                    if (Math.abs(n.pageY()*ink.h-y)>.6f*gap || n.clefBottomDiatonic()!=first.clefBottomDiatonic()
                            || step>=0 && Math.abs(step-n.staffStep())>1 || n.augmentationDots()!=0 && (i==6 || n.stemDirection()!=0 || n.beamCount()!=0
                            || reader.dot(head,heads.get(i+1),original))) continue scan;
                    if (i==0 && step>=0 && step!=n.staffStep() && n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            && source.mass(x,y)>source.mass(Math.round(left+n.positionInMeasure()*width),
                            Math.round(n.pageY()*ink.h))+20) n=n.withStaffStep(step);
                    if (n.boundaryTies()!=0 && (result.isEmpty() || result.get(result.size()-1).staffStep()==n.staffStep()))
                        continue scan;
                    pos++;
                } else {
                    if (i==6 || step<0 || step>8 || Math.abs(row.top()+row.gap()*(8-step)/2-y)>.42f*gap
                            || left+n.positionInMeasure()*width<x) continue scan;
                    n=new ScoreNoteEvent(first.measureIndex(),(x-left)/width,step,first.staffIndex(),first.staffCount(),
                            y/(float)ink.h,false).withClef(first.clefBottomDiatonic());
                }
                result.add(i==6?n:n.withBeamDotsAndStem(1,0,-1,0));
            }
            if (pos==ids.size() && normal>=5) return result;
        }
        return null;
    }

    private static int bent(Ink raw,Ink gray,int x,int y) {
        boolean shortArm=false;
        for (int dx=-2;dx<=2;dx++) for (int dy=-2;dy<=2;dy++) {
            if (centered(raw,x+dx,y+dy,true)==1 && centered(gray,x+dx,y+dy,false)==1) return 2;
            if (!shortArm && centered(raw,x+dx,y+dy,true,true)==1
                    && centered(gray,x+dx,y+dy,false,true)==1) shortArm=true;
        }
        return shortArm?1:0;
    }

    private record Lane(int measure,int index,int count) {}

    static ScorePageInterpretation ensemble(ScorePageInterpretation score,ScoreMeterChange inherited,
            byte[] gray,byte[] raw,int w,int h,List<PlayingTechniqueDetector.Staff> rows) {
        if (rows==null || rows.size()<3 || gray==null || raw==null || raw==gray || gray.length!=(long)w*h
                || raw.length!=gray.length || score.notes().size()>2048 || !score.multiRestGroups().isEmpty()) return score;
        var notes=score.notes();
        var context=score.clockContextSource();
        if (context.noteCount()!=notes.size() || !context.meters().isEmpty()) return score;
        int defaults=0;
        for (var n:notes) if (n.staffCount()>=3 && n.stemDirection()==0 && n.beamCount()==0 && ++defaults==3) break;
        if (defaults<3) return score;
        var lanes=new HashMap<Lane,List<Integer>>();
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.staffCount()<3) continue;
            lanes.computeIfAbsent(new Lane(n.measureIndex(),n.staffIndex(),n.staffCount()),k -> new ArrayList<>()).add(i);
        }
        var changed=new HashSet<Integer>();
        ArrayList<ScoreNoteEvent> out=null;
        var additions=new ArrayList<ScoreNoteEvent>();
        BitSet bound=null;
        for (var entry:lanes.entrySet()) {
            var lane=entry.getKey();var ids=entry.getValue();
            int m=lane.measure();
            if (ids.size()<4 || ids.size()>7 || m<0 || m>=score.measures().size() || m==0 && score.openingPickup()
                    || score.measures().get(m).cadenceQuarterBeats()!=0) continue;
            var meter=inherited;
            for (var change:score.meterChanges()) if (change.measureIndex()<=m) meter=change;
            if (meter!=null && (meter.numerator()!=4 || meter.denominator()!=4)) continue;
            var last=notes.get(ids.get(ids.size()-1));
            boolean rising=last.stemDirection()==1 && last.beamCount()==0 && last.unbeamedDurationBeats()==1;
            if (!rising && ids.size()>6) continue;
            int opaque=0;
            for (int id:ids) {
                var n=notes.get(id);
                if (n.beamCount()>1 || n.stemDirection()>0 && (!rising || n!=last) || n.unbeamedDurationBeats()>1 || n.tupletDivisor()!=1
                        || n.tiedFromPrevious() || n.boundaryTies()!=0 && (!rising || n.boundaryTies()>2 || n!=notes.get(ids.get(0))) || n.augmentationDots()>1 || n.crossStaffBeam()
                        || (n.articulations() & ~NoteArticulation.STACCATO)!=0 || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || n.compactOpening()
                        || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0
                        || n.harmonicSemitones()!=0 || n.openStringTouch()!=null) {opaque=0;break;}
                if (n.stemDirection()==0 && n.beamCount()==0) opaque++;
            }
            if (opaque<3 || score.rests().stream().anyMatch(r -> r.measureIndex()==m && r.staffIndex()==lane.index())) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var region=score.measures().get(m);
            float left=region.left()*w,width=(region.right()-region.left())*w;
            var first=notes.get(ids.get(0));
            scan: for (var row:rows) {
                float gap=row.gap();
                if (row.index()!=lane.index() || row.count()!=lane.count() || gap<9 || gap>26
                        || Math.abs(first.pageY()*h-row.top()-2*gap)>3*gap || width<17*gap) continue;
                var ink=new Ink(gray,w,h,gap);
                var source=new Ink(raw,w,h,gap);
                float span=notes.get(ids.get(ids.size()-1)).positionInMeasure()-first.positionInMeasure();
                if (span*width<(3*(ids.size()-1)-1.06f)*gap || !possibleTurns(source,ids,notes,left,width)) continue;
                if (bound==null) {
                    bound=new BitSet();
                    var resolved=score.beamSource().resolve();
                    for (var group:resolved.groups()) for (var col:group.columns()) col.owners().forEach(bound::set);
                    for (var col:resolved.detachedColumns()) col.owners().forEach(bound::set);
                }
                if (ids.stream().anyMatch(bound::get) || ids.stream().anyMatch(context::ownsNote)) continue;
                if (rising) {
                    var result=returns(notes,ids,row,source,ink,left,width);
                    if (result==null) continue;
                    if (out==null) out=new ArrayList<>(notes);
                    int pos=0;
                    for (var n:result) {
                        if (pos<ids.size() && n.positionInMeasure()==notes.get(ids.get(pos)).positionInMeasure())
                            out.set(ids.get(pos++),n);
                        else additions.add(n);
                    }
                    changed.addAll(ids);
                    break;
                }
                var reader=new ScriptRailGroups.Reader(ink,row.top(),gap,true);
                var original=new ScriptRailGroups.Reader(source,row.top(),gap,true);
                var heads=reader.read(Math.round(left+.7f*gap),Math.round(left+width-1.4f*gap));
                if (heads.size()<5 || heads.size()>6 || heads.size()<ids.size() || heads.size()>ids.size()+1) continue;
                int added=-1;
                int flags=0,dots=0;
                var result=new ArrayList<ScoreNoteEvent>();
                for (int j=0;j<heads.size();j++) {
                    var head=heads.get(j);
                    int x=head.x(),y=head.y();
                    int step=ink.localStep(x,y,row.top());
                    if (head.dir()!=1 || source.mass(x,y)<55 || step<0 || step>8) continue scan;
                    var next=j+1<heads.size()?heads.get(j+1):null;
                    if (next!=null && (next.x()-x<3*gap || original.bridges(head,next,true)!=0)) continue scan;
                    int beam=centered(ink,x,y,false);
                    if (beam<0 || beam!=centered(source,x,y,true)) continue scan;
                    int dot=beam==0 && next!=null && reader.dot(head,next,original)?1:0;
                    int k=added<0?j:j-1;
                    if (k>=ids.size()) continue scan;
                    var n=notes.get(ids.get(k));
                    if (Math.abs(left+n.positionInMeasure()*width-x)>.53f*gap) {
                        // Admit a missing interior quarter only with its own
                        // dot and an independently registered staff position.
                        if (added>=0 || j==0 || dot==0 || heads.size()==ids.size()
                                || Math.abs(row.top()+gap*(8-step)/2-y)>.38f*gap
                                || n.clefBottomDiatonic()!=first.clefBottomDiatonic()) continue scan;
                        added=j;
                        n=new ScoreNoteEvent(m,(x-left)/width,step,lane.index(),lane.count(),y/(float)h,false)
                                .withClef(first.clefBottomDiatonic());
                    } else if (Math.abs(n.pageY()*h-y)>.43f*gap || n.staffStep()!=step) continue scan;
                    if (n.augmentationDots()>dot || beam==0 && n.beamCount()!=0 && dot==0) continue scan;
                    flags+=beam;
                    dots+=dot;
                    result.add(n.withBeamDotsAndStem(beam,dot,-1,beam==0?1:0));
                }
                if (flags<3 || dots!=1 || 2*heads.size()-flags+dots!=8) continue;
                if (added>=0) additions.add(result.remove(added));
                if (out==null) out=new ArrayList<>(notes);
                for (int j=0;j<ids.size();j++) out.set(ids.get(j),result.get(j));
                changed.addAll(ids);
                break;
            }
        }
        if (out==null) return score;
        var owners=new ArrayList<Integer>(out.size()+additions.size());
        for (int i=0;i<out.size();i++) owners.add(i);
        for (var n:additions) {
            int i=0;
            while (i<out.size() && (out.get(i).measureIndex()<n.measureIndex()
                    || out.get(i).measureIndex()==n.measureIndex() && out.get(i).positionInMeasure()<n.positionInMeasure())) i++;
            out.add(i,n);
            owners.add(i,-1);
        }
        var revised=context.withoutNoteObservations(changed);
        return score.withNotes(out,owners).withClockContextSource(additions.isEmpty()?revised:revised.afterNoteInsertions(owners));
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || gray.length != (long)w*h || w <= 0 || h <= 0 || w < 4L*h || w > 4608
                || staffs.size() != 1 || !score.meterChanges().isEmpty() || score.openingPickup()
                || !score.clockContextSource().meters().isEmpty() || !score.multiRestGroups().isEmpty()
                || score.notes().size() > 512 || !score.beamSource().groups().isEmpty()) return score;
        if (score.notes().size() != score.clockContextSource().noteCount()) return score;
        var staff = staffs.get(0);
        if (!(staff.gap() >= 10 && staff.gap() <= 32)) return score;
        var ink = new Ink(gray,w,h,staff.gap());
        var notes = score.notes();
        var updated = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        boolean changed = false;
        for (int i = 0, end; i < notes.size(); i = end) {
            int m = notes.get(i).measureIndex();
            if (m < 0 || m >= score.measures().size()) return score;
            end = i+1;
            while (end < notes.size() && notes.get(end).measureIndex() == m) end++;
            if (end-i >= 4 && end-i <= 9 && score.measures().get(m).cadenceQuarterBeats() == 0
                    && score.rests().stream().noneMatch(r -> r.measureIndex() == m)
                    && restore(score, i, end, ink, staff.top(), updated, owners)) changed = true;
            else for (int j = i; j < end; j++) {
                updated.add(notes.get(j));
                owners.add(j);
            }
        }
        return changed ? score.withNotes(updated, owners)
                .withClockContextSource(score.clockContextSource().afterNoteInsertions(owners)) : score;
    }

    private static boolean restore(ScorePageInterpretation score, int from, int end, Ink ink, float top,
            List<ScoreNoteEvent> updated, List<Integer> owners) {
        int m = score.notes().get(from).measureIndex();
        var bar = score.measures().get(m);
        int left = Math.round(bar.left()*ink.w), right = Math.round(bar.right()*ink.w);
        if (left < 0 || right > ink.w || right-left < 14*ink.gap) return false;
        var row = new ArrayList<ScoreNoteEvent>();
        var ids = new ArrayList<Integer>();
        int sharpOwner = -1, flags = 0, previous = left;
        for (int j = from; j < end; j++) {
            var n = score.notes().get(j);
            if (n.staffCount() != 1 || n.staffIndex() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.boundaryTies() != 0 || n.tiedFromPrevious() || n.augmentationDots() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.articulations() != 0
                    || n.beamCount() > 1 || n.stemDirection() > 0 || n.unbeamedDurationBeats() > 1) return false;
            int x = left + Math.round((right-left)*n.positionInMeasure()), y = Math.round(n.pageY()*ink.h);
            int step = n.staffStep();
            boolean loop = ink.loop(x,y);
            if (!loop && j+1 < end && ink.sharp(x,y) && !score.clockContextSource().ownsNote(j)) {
                var next = score.notes().get(j+1);
                double distance = (next.positionInMeasure()-n.positionInMeasure())*(right-left);
                if (step != next.staffStep() || distance < 1.2*ink.gap || distance > 2.4*ink.gap
                        || next.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return false;
                sharpOwner = j+1;
                continue;
            }
            if (!loop && (ink.mass(x,y) < 55 || ink.stem(x,y) < 1.12*ink.gap || n.beamCount() > 0)) return false;
            if (j > from && x-previous < 2.6*ink.gap) return false;
            if (loop) flags++;
            if (step == 11 && ink.localStep(x,y,top) > 9) {
                for (int v = y-ink.dx(.35); v <= y+ink.dx(.25); v++)
                    if (ink.band(v,x-ink.dx(1),x+ink.dx(1),105) >= 1.57*ink.gap) step = 10;
            }
            if (sharpOwner == j) n = n.withWrittenAccidental(1);
            row.add(n.withStaffStep(step).withBeamAndStem(loop?1:0,-1,loop?0:1));
            ids.add(j);
            previous = x;
        }
        if (flags < 3 || flags >= row.size()) return false;
        int ticks = 2*row.size()-flags;
        if (ticks == 7) {
            int y0 = Math.max(0,Math.round(top-ink.gap*1.5f)), y1 = Math.min(ink.h,Math.round(top+4*ink.gap));
            int best = 0, bx = -1, by = -1, at = -1;
            for (int i = 1; i < row.size(); i++) {
                int lo = left+Math.round((right-left)*row.get(i-1).positionInMeasure())+ink.dx(2.7);
                int hi = left+Math.round((right-left)*row.get(i).positionInMeasure())-ink.dx(2.7);
                for (int x = lo; x <= hi; x++) for (int y = y0; y <= y1; y++) {
                    if (!ink.dark(x,y,85)) continue;
                    int quality=ink.mass(x,y);
                    if (quality < 80 || !ink.loop(x,y)) continue;
                    if (best > 0 && (Math.abs(x-bx) > ink.gap || Math.abs(y-by) > ink.gap)) return false;
                    if (quality > best) {best=quality;bx=x;by=y;at=i;}
                }
            }
            if (at < 0) return false;
            int step = ink.localStep(bx,by,top);
            if (step < 0 || step > 8) return false;
            row.add(at,new ScoreNoteEvent(m,(float)(bx-left)/(right-left),step,0,1,(float)by/ink.h,
                    false,0,1,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,0).withClef(row.get(0).clefBottomDiatonic()).withStemDirection(-1));
            ids.add(at,-1);
        } else if (ticks != 8) return false;
        updated.addAll(row);
        owners.addAll(ids);
        return true;
    }
}
