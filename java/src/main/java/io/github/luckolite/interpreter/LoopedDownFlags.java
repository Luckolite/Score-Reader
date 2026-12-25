// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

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
