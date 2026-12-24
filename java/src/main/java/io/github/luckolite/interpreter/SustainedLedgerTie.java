// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Two isolated ledger halves linked by a long tie underneath the last staff. */
final class SustainedLedgerTie {
    private SustainedLedgerTie() {}

    static List<ScoreNoteEvent> restore(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs, List<ScoreKeyChange> keys,
            byte[] gray, byte[] raw, int w, int h) {
        if (gray == null || raw == null || gray.length != (long)w*h || raw.length != gray.length
                || notes.size() > 2048) return notes;
        ArrayList<ScoreNoteEvent> result = null;
        for (int i=0; i<notes.size(); i++) {
            var a = notes.get(i);
            if (!half(a) || a.augmentationDots() != 0 || a.measureIndex()+1 >= bars.size()) continue;
            int m = a.measureIndex(), j = -1;
            for (int k=0; k<notes.size(); k++) {
                var n = notes.get(k);
                if (i == k || n.staffIndex() != a.staffIndex() || n.measureIndex() < m || n.measureIndex() > m+1) continue;
                if (j >= 0 || n.measureIndex() == m) { j = -1; break; }
                j = k;
            }
            if (j < 0) continue;
            var b = notes.get(j);
            if (!half(b) || b.augmentationDots() != 1 || b.staffStep() != a.staffStep()
                    || a.clefBottomDiatonic() != b.clefBottomDiatonic()
                    || keys.stream().anyMatch(k -> k.measureIndex() == m+1)
                    || rests.stream().anyMatch(r -> r.staffIndex() == a.staffIndex()
                            && (r.measureIndex() == m || r.measureIndex() == m+1))) continue;
            int x = x(a,bars.get(m),w), end = x(b,bars.get(m+1),w);
            int y = Math.round(a.pageY()*h);
            for (var staff:staffs) {
                float gap = staff.gap();
                if (staff.count()!=a.staffCount() || staff.index()!=a.staffIndex() || !(gap>=10 && gap<=32)
                        || Math.abs(staff.bottom() - a.staffStep()*.5f*gap - y) > gap
                        || Math.abs(y-b.pageY()*h) > .4f*gap || end-x < 12*gap || end-x > 48*gap
                        || x < gap || end+gap >= w || y < gap || y+3*gap >= h) continue;
                if (!evidence(gray,w,x,end,y,gap) || !evidence(raw,w,x,end,y,gap)) continue;
                if (result == null) result = new ArrayList<>(notes);
                result.set(i, a.withBeamDotsAndStem(0,1,1));
                result.set(j, b.withIncomingTie(b.writtenAccidental()));
                break;
            }
        }
        return result == null ? notes : result;
    }

    private static int x(ScoreNoteEvent n, MeasureRegion bar, int width) {
        return Math.round(width*(bar.left()+n.positionInMeasure()*(bar.right()-bar.left())));
    }

    private static boolean half(ScoreNoteEvent n) {
        return n.staffCount() >= 2 && n.staffIndex() == n.staffCount()-1 && n.staffStep() <= -3
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.positionInMeasure() < .2f && n.stemDirection() == 1 && n.beamCount() == 0
                && n.unbeamedDurationBeats() == 2 && n.tupletDivisor() == 1
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && n.boundaryTies() == 0
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0 && !n.crossStaffBeam()
                && n.octaveShift() == 0 && n.harmonicSemitones() == 0 && n.openStringTouch() == null;
    }

    private static boolean evidence(byte[] g, int w, int x, int end, int y, float gap) {
        int r = Math.round(gap);
        int area = 0, l = w, right = 0, top = y+r, bottom = 0;
        for (int j = y-r/3; j<=y+r/3; j++) for (int i=x+r; i<x+2.7f*gap; i++) {
            if ((g[j*w+i]&255)>=155) continue;
            area++;
            l = Math.min(l,i); right = Math.max(right,i);
            top = Math.min(top,j); bottom = Math.max(bottom,j);
        }
        if (area < .055f*gap*gap || area > .26f*gap*gap || right-l > .55f*gap || bottom-top > .55f*gap
                || right-l < .16f*gap || bottom-top < .16f*gap) return false;
        int previous = -1, first = -1, center = -1, blanks = 0, missing = 0;
        for (int col=x+r; col<=end-r; col++) {
            int near=0, far=0;
            for (int dy=Math.round(.43f*gap); dy<=2.25f*gap; dy++) {
                if ((g[(y+dy)*w+col]&255)>=170) continue;
                if (near==0) near=dy;
                far=dy;
                if (dy-near > .38f*gap) break;
            }
            if (near == 0) {
                if (++blanks > .2f*gap || ++missing > .04f*(end-x)) return false;
                continue;
            }
            blanks = 0;
            int point = near + (far-near > .38f*gap ? 0 : (far-near)/2);
            if (previous>=0 && Math.abs(point-previous)>.21f*gap) return false;
            if (first<0) first=point;
            if (Math.abs(col-(x+end)/2)<gap) center=Math.max(center,point);
            previous=point;
        }
        return center > Math.max(first,previous)+.3f*gap && Math.max(first,previous)<1.4f*gap;
    }
}
