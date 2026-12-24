// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;

/** Distinguish the open pedal head from a separate stemmed voice at a bar opening. */
final class DividedPedalInk {
    private DividedPedalInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || gray.length != (long) w*h || staffs.size() < 3
                || score.measures().size() < 3 || score.notes().size() > 2048
                || score.meterChanges().stream().anyMatch(m -> m.quarterBeats() != 4)) return score;
        var notes = score.notes();
        var edits = new HashMap<Integer, ScoreNoteEvent>();
        var inserts = new HashMap<Integer, ScoreNoteEvent>();
        var removed = new BitSet();
        var clock = score.clockContextSource();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            int m = n.measureIndex(), staff = n.staffIndex();
            if (m == 0 || n.staffCount() != staffs.size() || staff + 1 >= staffs.size()
                    || !opening(n) || n.stemDirection() != 0 || n.beamCount() != 0
                    || n.unbeamedDurationBeats() < 2 || clock.ownsNote(i)) continue;
            var bar = score.measures().get(m);
            if (bar.cadenceQuarterBeats() != 0) continue;
            float gap = staffs.get(staff).gap(), left = bar.left()*w, span = (bar.right()-bar.left())*w;
            if (!(gap >= 9 && gap <= 32) || span < 12*gap) continue;
            int x = Math.round(left+n.positionInMeasure()*span), y = Math.round(n.pageY()*h);
            ScoreNoteEvent prior = null, peer = null;
            int stem = -1, fragment = -1, count = 0;
            for (int j = 0; j < notes.size(); j++) {
                var q = notes.get(j);
                if (q.staffCount() != n.staffCount() || q.clefBottomDiatonic() != n.clefBottomDiatonic()
                        && !(q.staffIndex() == staff+1 && q.staffIndex() == staffs.size()-1
                        && q.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                        && n.clefBottomDiatonic() == ScoreNoteEvent.CLEF_BASS)
                        || !opening(q) || j == i) continue;
                if (q.measureIndex() == m-1 && q.staffIndex() == staff && whole(q)) prior = q;
                if (q.measureIndex() != m) continue;
                if (q.staffIndex() == staff+1 && whole(q)
                        && Math.abs(q.positionInMeasure()-n.positionInMeasure())*span < gap) peer = q;
                if (q.staffIndex() != staff) continue;
                count++;
                if (q.beamCount() != 1 || clock.ownsNote(j)
                        || Math.abs(q.positionInMeasure()-n.positionInMeasure())*span > 1.2f*gap) continue;
                if (q.stemDirection() == 1) stem = j;
                if (q.stemDirection() == 0) fragment = j;
            }
            if (prior == null || peer == null || prior.staffStep() != peer.staffStep()) continue;
            if (count == 0 && n.staffStep() == peer.staffStep() && n.unbeamedDurationBeats() == 2
                    && hollow(gray,w,h,x,y,gap)) {
                int head = adjacentHalf(gray,w,h,x,y,gap,Math.round(left));
                if (head < 0) continue;
                inserts.put(i,n.withPositionInMeasure((head-left)/span).withStemDirection(1));
                edits.put(i,n.withBeamAndStem(0,0,4));
            } else if (count == 2 && fragment >= 0 && stem >= 0 && whole(n)
                    && n.staffStep()+1 == peer.staffStep()) {
                var q = notes.get(stem);
                var sliver = notes.get(fragment);
                if (sliver.staffStep() != peer.staffStep()+1 || q.staffStep() != peer.staffStep()+2
                        || Math.abs(sliver.positionInMeasure()-q.positionInMeasure())*span > .35f*gap) continue;
                int sx = Math.round(left+q.positionInMeasure()*span), sy = Math.round(q.pageY()*h);
                if (Math.abs(y-sy-1.3f*gap) > .35f*gap || !shaft(gray,w,h,sx,sy,gap)
                        || !hollow(gray,w,h,x,sy+Math.round(gap),gap)) continue;
                edits.put(i,n.withStaffStep(peer.staffStep()));
                edits.put(stem,q.withBeamAndStem(0,1,1));
                removed.set(fragment);
            }
        }
        if (edits.isEmpty()) return score;
        var output = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            if (removed.get(i)) continue;
            if (inserts.containsKey(i)) {
                output.add(inserts.get(i));
                owners.add(-1);
            }
            output.add(edits.getOrDefault(i,notes.get(i)));
            owners.add(i);
        }
        return score.withNotes(output,owners).withClockContextSource(
                clock.withoutNoteObservations(edits.keySet()).afterNoteInsertions(owners));
    }

    private static boolean opening(ScoreNoteEvent n) {
        return n.positionInMeasure() < .22f && n.kind() == ScoreNoteEvent.Kind.PITCHED
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.augmentationDots() == 0
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.tupletDivisor() == 1 && !n.crossStaffBeam() && n.leadingRestBeats() == 0
                && n.followingRestBeats() == 0 && !n.tiedFromPrevious() && n.boundaryTies() == 0;
    }

    private static boolean whole(ScoreNoteEvent n) {
        return n.unbeamedDurationBeats() == 4 && n.stemDirection() == 0 && n.beamCount() == 0;
    }

    static int adjacentHalf(byte[] g,int w,int h,int x,int y,float gap,int left) {
        for (int dx = Math.round(1.65f*gap); dx <= 2.55f*gap && x-dx > left; dx++)
            if (shaft(g,w,h,x-dx,y,gap) && hollow(g,w,h,x-dx,y,gap)) return x-dx;
        return -1;
    }

    private static boolean shaft(byte[] g,int w,int h,int x,int y,float gap) {
        if (x < gap || x+gap >= w || y < gap*3 || y+gap >= h) return false;
        for (int dx = Math.round(.45f*gap); dx <= .82f*gap; dx++) {
            int ink = 0;
            for (int dy = Math.round(.5f*gap); dy <= 2.9f*gap; dy++)
                if ((g[(y-dy)*w+x+dx]&255) < 175) ink++;
            if (ink > 2.1f*gap) return true;
        }
        return false;
    }

    static boolean hollow(byte[] g,int w,int h,int x,int y,float gap) {
        if (x < gap*1.3f || x+gap*1.3f >= w || y < gap || y+gap >= h) return false;
        int hits = 0;
        for (int dy = -Math.round(.42f*gap); dy <= .42f*gap; dy++) {
            int p=(y+dy)*w+x;
            if ((g[p]&255) < 175) continue;
            int l=0,r=0;
            for (int dx = 1; dx <= 1.15f*gap; dx++) {
                if ((g[p-dx]&255) < 150) l++;
                if ((g[p+dx]&255) < 150) r++;
            }
            if (Math.min(l,r) > .2f*gap) hits++;
        }
        return hits >= .2f*gap;
    }
}
