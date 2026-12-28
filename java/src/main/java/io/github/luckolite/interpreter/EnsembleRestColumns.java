// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Suppress unsupported note fragments on repeated rest blocks and dynamic letters. */
final class EnsembleRestColumns {
    private EnsembleRestColumns() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int count = staffs.size();
        if (count < 4 || count > 8 || page.notes().size() > 1024 || page.measures().isEmpty()
                || g == null || w < 1 || h < 1 || g.length != (long) w*h) return page;
        for (int i = 0; i < count; i++) {
            var s = staffs.get(i);
            if (s.index() != i || s.count() != count || !(s.gap() >= 10 && s.gap() <= 26)) return page;
        }
        var remove = new BitSet();
        var rests = new ArrayList<>(page.rests());
        var raster = new EnsembleRestInk.Raster(g,w,h);
        var notes = page.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != count || n.stemDirection() != 0 || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.articulations() != 0 || n.augmentationDots() != 0 || page.clockContextSource().ownsNote(i)) continue;
            var bar = page.measures().get(n.measureIndex());
            var s = staffs.get(n.staffIndex());
            int x = Math.round((bar.left() + n.positionInMeasure()*(bar.right()-bar.left()))*w);
            int y = Math.round(n.pageY()*h);
            int r = Math.round(s.gap());
            if ((n.beamCount() == 1 || n.beamCount() == 2) && n.staffStep() < 0 && n.staffStep() >= -4
                    && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && repeatedP(raster,x,y,r,Math.round(bar.left()*w))) {
                remove.set(i);
                continue;
            }
            if (n.staffStep() < 3 || n.staffStep() > 6 || n.beamCount() != 0
                    || n.unbeamedDurationBeats() != 1 || n.positionInMeasure() < .25f
                    || n.positionInMeasure() > .85f) continue;
            for (int side = -1; side <= 1; side+=2) {
                int block = rest(raster,x,y,r,side);
                if (block < 0 && side < 0) block = rest(raster,x,y,r+1,side);
                if (block < 0 || bar.right() <= bar.left()) continue;
                int peers = 0;
                for (var other : staffs) {
                    if (other.index() == n.staffIndex()) continue;
                    int yy = Math.round((other.top()+other.bottom())*.5f - .5f*other.gap());
                    int found = rest(raster,block,yy,Math.round(other.gap()),side);
                    if (found >= 0 && Math.abs(found-block) < .65f*r) peers++;
                }
                float pos = (block/(float)w-bar.left())/(bar.right()-bar.left());
                int confirmed = 0;
                boolean existing = false;
                for (var rest : rests) if (rest.measureIndex()==n.measureIndex()
                        && Math.abs(rest.positionInMeasure()-pos)*(bar.right()-bar.left())*w < r) {
                    if (rest.staffIndex()==n.staffIndex()) existing=true;
                    else if (side<0 && rest.durationBeats()==2 && rest.staffCount()==count
                            && !rest.isFullMeasure()) confirmed |= 1 << rest.staffIndex();
                }
                if (peers >= 2 || (peers == 1 && confirmed != 0) || Integer.bitCount(confirmed) >= 2) {
                    if (!existing && pos>0 && pos<1) rests.add(side<0
                            ? new ScoreRestEvent(n.measureIndex(),pos,n.pageY(),.6f*r/h,n.staffIndex(),count,2)
                            : ScoreRestEvent.fullMeasure(n.measureIndex(),pos,n.pageY(),.6f*r/h,n.staffIndex(),count));
                    remove.set(i);
                    break;
                }
            }
        }
        if (remove.isEmpty()) return page;
        // Timing consumes both the preceding rest hint and the printed mark.
        var following = new BitSet();
        for (int j = page.rests().size(); j < rests.size(); j++) {
            var rest = rests.get(j);
            int last = -1;
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (remove.get(i) || n.measureIndex() != rest.measureIndex() || n.staffIndex() != rest.staffIndex()) continue;
                if (rest.isFullMeasure() || n.positionInMeasure() >= rest.positionInMeasure()) {
                    last = -2;
                    break;
                }
                if (last < 0 || notes.get(last).positionInMeasure() < n.positionInMeasure()) last = i;
            }
            if (last == -2 && rest.isFullMeasure()) {
                rests.remove(j--);
            } else if (last >= 0 && notes.get(last).followingRestBeats() == 0 && !page.clockContextSource().ownsNote(last)) {
                following.set(last);
            }
        }
        var fixed = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (!remove.get(i)) {
            fixed.add(following.get(i) ? notes.get(i).withFollowingRest(2) : notes.get(i));
            owners.add(i);
        }
        return page.withNotes(fixed,owners).withRests(rests).withClockContextSource(
                page.clockContextSource().withoutUnownedNotes(remove).withRestCount(rests.size()));
    }

    // Half and whole rests are mirror images about their supporting staff line.
    static int rest(EnsembleRestInk.Raster a, int cx, int cy, int r, int dir) {
        int outer = Math.round(r*.91f), inner = Math.round(r*.53f);
        int row = dir*Math.round(.36f*r);
        for (int y=cy-r; y<=cy+r; y++) {
            for (int x=cx-r*2/3; x<=cx+r*2/3; x++) {
                if (!a.ink(x,y) || !a.ink(x,y+row) || !a.ink(x-inner,y+row) || !a.ink(x+inner,y+row)
                        || a.ink(x-outer,y+row) || a.ink(x+outer,y+row)
                        || !a.ink(x-outer,y) || !a.ink(x+outer,y)) continue;
                int hit=0;
                for (int j=-inner; j<=inner; j++) {
                    if (a.ink(x+j,y+dir*r/4) && a.ink(x+j,y+dir*r/2) && !a.ink(x+j,y-dir*r/3)
                            && !a.ink(x+j,y+dir*Math.round(.8f*r))) hit++;
                }
                if (hit >= .85f*r) return x;
            }
        }
        return -1;
    }

    static boolean repeatedP(EnsembleRestInk.Raster a, int x, int y, int r, int start) {
        int l=Math.max(x-4*r,start-r/4), t=y-r, b=y+2*r, right=x+4*r;
        if (l<0 || t<0 || right>=a.w() || b>=a.h()) return false;
        return !new PrintedInkComponents().scan(a.g(),a.w(),l,t,right,b,165,(x0,y0,x1,y1,n) -> {
            if (x1>=right || y0<=t || y1>=b || x<x0 || x>=x1 || y<y0 || y>=y1
                    || y1-y0<1.25f*r || y1-y0>2*r || x1-x0<2.5f*r || x1-x0>4*r) return true;
            int tails=0;
            for (int j=x0; j<x1; j++) {
                int length=0;
                while (j<x1 && a.ink(j,y1-r/4)) { j++; length++; }
                if (length>=.42f*r && length<=.85f*r) tails++;
            }
            return tails!=2 || n<(x1-x0)*(y1-y0)*.45f;
        });
    }
    /** A raised eighth rest can be closer to the upper edge of the lower staff. */
    static ScorePageInterpretation retainRaisedEighth(ScorePageInterpretation page,
            List<PlayingTechniqueDetector.Staff> staffs, int height) {
        if (staffs.stream().noneMatch(s -> s.count() >= 3)) return page;
        List<ScoreNoteEvent> notes = new ArrayList<>(page.notes());
        List<ScoreRestEvent> rests = new ArrayList<>(page.rests());
        var byBar = new java.util.HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() >= 3 && n.kind() == ScoreNoteEvent.Kind.PITCHED && !ScoreNoteTiming.grace(n))
                byBar.computeIfAbsent(n.measureIndex(), key -> new ArrayList<>()).add(i);
        }
        for (int index = 0; index < rests.size(); index++) {
            var rest = rests.get(index);
            if (rest.staffCount() < 3 || rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5
                    || rest.measureIndex() < 0 || rest.measureIndex() >= page.measures().size()) continue;
            int measure = rest.measureIndex();
            var bar = page.measures().get(measure);
            float y = rest.pageY() * height;
            var candidate = staffs.stream().filter(s -> s.index() == rest.staffIndex() + 1
                    && s.count() == rest.staffCount() && s.top() >= bar.top() * height
                    && s.bottom() <= bar.bottom() * height
                    && y >= s.top() - s.gap() && y <= s.top() + s.gap() * .45f).toList();
            if (candidate.size() != 1) continue;
            var staff = candidate.get(0);
            if (staffs.stream().noneMatch(s -> s.index() == rest.staffIndex() && s.count() == rest.staffCount()
                    && s.top() >= bar.top() * height && s.bottom() <= bar.bottom() * height
                    && y - s.bottom() > s.gap() * 2)) continue;
            var lane = byBar.getOrDefault(measure, List.of()).stream()
                    .filter(i -> notes.get(i).staffIndex() == staff.index())
                    .sorted(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure())).toList();
            for (int k = 1; k < lane.size(); k++) {
                int preceding = lane.get(k - 1);
                var before = notes.get(preceding);
                var after = notes.get(lane.get(k));
                if (rest.positionInMeasure() <= before.positionInMeasure()
                        || rest.positionInMeasure() >= after.positionInMeasure()
                        || before.beamCount() != 0 || before.unbeamedDurationBeats() < 2
                        || before.followingRestBeats() != 0 || after.beamCount() != 1
                        || after.leadingRestBeats() != 0 || before.crossStaffBeam() || after.crossStaffBeam()
                        || rests.stream().anyMatch(other -> other.measureIndex() == measure
                                && other.staffIndex() == staff.index()
                                && Math.abs(other.positionInMeasure() - rest.positionInMeasure()) < .025f)) continue;
                notes.set(preceding, before.withFollowingRest(.5f));
                rests.set(index, new ScoreRestEvent(measure, rest.positionInMeasure(), rest.pageY(), rest.pageHeight(),
                        staff.index(), rest.staffCount(), .5));
                break;
            }
        }
        if (notes.equals(page.notes())) return page;
        return page.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList()).withRests(rests);
    }


}
