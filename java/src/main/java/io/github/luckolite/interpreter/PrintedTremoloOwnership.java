// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;
import java.util.Map;

final class PrintedTremoloOwnership {
    private PrintedTremoloOwnership() {}

    static ScoreNoteEvent applyPrintedTremolo(ScoreNoteEvent event, Component head, int strokes,
            int beams, java.util.Set<Component> rules, Map<Component, AttachedTremoloInk.Mark> attached,
            Map<Component, AttachedTremoloInk.Mark> flagged, Map<Component, int[]> detached,
            Map<Component,Integer> dyadCuts) {
        int total = 0;
        if (flagged.containsKey(head)) total = flagged.get(head).beams();
        else if (attached.containsKey(head)) total = attached.get(head).beams();
        else if (detached.containsKey(head)) total = 3;
        else if (dyadCuts.containsKey(head)) {
            total = 2;
            event = event.withBeamAndStem(0, dyadCuts.get(head), ScoreNoteEvent.DURATION_QUARTER);
        } else if (strokes > 0 && !rules.contains(head)) total = beams + strokes;
        return total == 0 ? event
                : event.withArticulations(NoteOrnament.withTremolo(event.articulations(), total));
    }

    static boolean wholeSlashFragment(Component mask, List<Component> masks,
            List<Staff> staffs, byte[] gray, byte[] raw, int w, int h) {
        var staff = nearestHeadStaff(staffs, mask.centerY());
        if (staff == null) return false;
        float gap = staff.gap;
        if (gap < 10 || mask.area() > .33f * gap * gap || mask.area() < .10f * gap * gap
                || mask.maxX() - mask.minX() > .85f * gap || mask.maxY() - mask.minY() > .55f * gap) return false;
        for (var whole : masks) {
            float dy = whole.centerY() - mask.centerY();
            if (dy < 2.25f * gap || dy > 3.1f * gap || Math.abs(whole.centerX()-mask.centerX()) > .36f * gap
                    || whole.maxX()-whole.minX() < 1.6f * gap || whole.maxX()-whole.minX() > 2.2f * gap
                    || whole.maxY()-whole.minY() < .8f * gap || whole.maxY()-whole.minY() > 1.25f * gap) continue;
            int x = Math.round(whole.centerX()), y = Math.round(whole.centerY());
            int mark = Math.round(mask.centerY() - .17f * gap);
            if (isolatedWholeSlash(gray,w,h,x,y,mark,gap)
                    && isolatedWholeSlash(raw,w,h,x,y,mark,gap)) return true;
        }
        return false;
    }

    // A narrow rising stroke over an open whole can shed a small head mask at its foot.
    static boolean isolatedWholeSlash(byte[] ink, int w, int h, int x, int y, int mark, float gap) {
        if (x < gap || x + gap >= w || mark < 1.2f * gap || y + gap >= h) return false;
        int mid = (y + Math.round(.14f * gap)) * w + x, wing = Math.round(.55f * gap);
        if ((ink[mid] & 255) < 175 || (ink[mid-wing] & 255) >= 120 || (ink[mid+wing] & 255) >= 120)
            return false;
        int side = Math.round(.37f * gap), limit = Math.round(.7f * gap);
        int last = 0;
        for (int j = -1; j <= 1; j++) {
            int lo = limit, hi = -limit;
            for (int dy = -limit; dy <= limit; dy++) {
                if ((ink[(mark+dy)*w+x+j*side] & 255) >= 120) continue;
                lo = Math.min(lo, dy);
                hi = dy;
            }
            if (hi-lo+1 < gap*.23f || hi-lo+1 > gap*.61f
                    || j != -1 && last - (lo+hi) < .13f*gap) return false;
            last = lo+hi;
        }
        for (int sign : new int[]{-1,1}) {
            int count = 0;
            for (int dy = -limit; dy <= limit; dy++)
                if ((ink[(mark+dy)*w+x+sign*wing] & 255) < 120) count++;
            if (count > .65f * gap) return false;
        }
        return true;
    }

    static boolean compactDotFill(int area, float w, float h) {
        float minimum = .44f * w * h;
        return area >= minimum || area >= 24 && area >= Math.round(minimum);
    }
}
