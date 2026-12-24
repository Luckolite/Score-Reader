// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recover isolated quarter rests printed outside the staff in a second voice. */
final class OutsideQuarterRest {
    private OutsideQuarterRest() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() != 2 || score.notes().size() > 1024 || w < 2L*h || h < 100
                || g == null || g.length != (long) w*h) return score;
        var notes = score.notes();
        var owners = new ArrayList<Integer>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.staffStep() != 5 && (n.staffStep() > -2 || n.staffStep() < -4)
                    || n.stemDirection() != 0 || n.beamCount() != 0 || n.augmentationDots() > 1
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.articulations() != 0
                    || n.octaveShift() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL)
                continue;
            var bar = score.measures().get(n.measureIndex());
            float gap = staffs.get(n.staffIndex()).gap(), span = (bar.right()-bar.left())*w;
            if (!(gap >= 11 && gap <= 38)) continue;
            int x = Math.round(bar.left()*w + n.positionInMeasure()*span), y = Math.round(n.pageY()*h);
            if (n.staffStep() == 5) {
                if (score.clockContextSource().ownsNote(i) || !surrounded(score,n)
                        || !pairedHooks(g,w,h,x,y,gap)) continue;
                y += Math.round(.5f*gap);
            } else if (!silhouette(g,w,h,x,y,gap)) continue;
            if (score.rests().stream().anyMatch(r -> r.measureIndex() == n.measureIndex()
                    && r.staffIndex() == n.staffIndex()
                    && Math.abs(r.positionInMeasure()-n.positionInMeasure())*span < gap)) continue;
            owners.add(i);
            rests.add(new ScoreRestEvent(n.measureIndex(),n.positionInMeasure(),n.staffStep() == 5 ? (float)y/h : n.pageY(),
                    3*gap/h,n.staffIndex(),2,n.augmentationDots() == 1 ? 1.5 : 1));
        }
        if (rests.isEmpty()) return score;
        var keep = new ArrayList<Integer>();
        var fixed = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < notes.size(); i++) if (!owners.contains(i)) {
            keep.add(i);
            fixed.add(notes.get(i));
        }
        var result = new ArrayList<>(score.rests());
        result.addAll(rests);
        return score.withNotes(fixed,keep).withRests(result).withClockContextSource(
                score.clockContextSource().afterNoteInsertions(keep).withRestCount(result.size()));
    }

    // An old quarter rest can have two thin opposing hooks across the middle
    // rule. Require separately recognized rests on both sides.
    private static boolean surrounded(ScorePageInterpretation page, ScoreNoteEvent n) {
        if (n.augmentationDots() != 0 || n.unbeamedDurationBeats() != 1 || n.leadingRestBeats() != 0)
            return false;
        float first = n.positionInMeasure();
        int before = 0, after = 0;
        double tail = 0;
        for (var rest : page.rests()) {
            if (rest.staffIndex() != n.staffIndex() || rest.measureIndex() != n.measureIndex()) continue;
            if (rest.kind() != ScoreRestEvent.Kind.LITERAL) return false;
            if (rest.positionInMeasure() < n.positionInMeasure()) {
                before++;
                first = Math.min(first,rest.positionInMeasure());
            } else {
                after++;
                tail += rest.durationBeats();
            }
        }
        // Opening meter fragments may survive until the header pass.
        for (var other : page.notes()) if (other != n && other.measureIndex() == n.measureIndex()
                && other.staffIndex() == n.staffIndex()
                && (other.stemDirection() != 0 || other.positionInMeasure() >= first)) return false;
        return before > 0 && after > 0 && tail == n.followingRestBeats();
    }

    static boolean pairedHooks(byte[] g, int w, int h, int x, int y, float gap) {
        if (x < 2*gap || x+2*gap >= w || y < gap || y+2*gap >= h) return false;
        int r = Math.round(gap);
        for (int j = 0; j < 2; j++) {
            int peak = 0, rows = 0, dark = 0;
            float center = y + j*gap;
            for (int v = Math.round(center - .35f*gap); v <= center + .35f*gap; v++) {
                int hits = 0;
                for (int u = x-r; u <= x+r; u++) if ((g[v*w+u]&255) < 155) hits++;
                if (hits >= .25f*gap) rows++;
                peak = Math.max(peak,hits);
                dark += hits;
            }
            if (peak < .64f*gap || peak > 1.12f*gap || rows < .18f*gap || rows >= .5f*gap
                    || dark < .15f*gap*gap || dark > .42f*gap*gap) return false;
        }
        return true;
    }

    static boolean silhouette(byte[] g, int w, int h, int x, int y, float gap) {
        int r = Math.round(gap), pad = Math.round(2.1f*gap);
        if (x <= r || x+r >= w || y <= pad || y+pad >= h) return false;
        int stride = 2*r+1, size = stride*(2*pad+1), start = pad*stride+r;
        if ((g[y*w+x]&255) >= 155) return false;
        var seen = new boolean[size];
        var queue = new int[size];
        queue[0] = start;
        seen[start] = true;
        int tail = 1, left = r, right = r, top = pad, bottom = pad;
        for (int i = 0; i < tail; i++) {
            int at = queue[i], row = at/stride, col = at%stride;
            if (col == 0 || col == 2*r || row == 0 || row == 2*pad) return false;
            left = Math.min(left,col);
            right = Math.max(right,col);
            top = Math.min(top,row);
            bottom = Math.max(bottom,row);
            for (int j = -1; j <= 1; j++) for (int k = -1; k <= 1; k++) {
                int next = at+j*stride+k;
                if (seen[next] || (g[(y+row-pad+j)*w+x+col-r+k]&255) >= 155) continue;
                seen[next] = true;
                queue[tail++] = next;
            }
        }
        int width = right-left+1, height = bottom-top+1;
        if (height < 2.4f*gap || height > 3.5f*gap || width < .8f*gap || width > 1.55f*gap
                || tail < .2f*width*height || tail > .58f*width*height) return false;
        // The upper diagonal bends left before the lower hook doubles back.
        int[] min = {width,width,width,width}, max = {-1,-1,-1,-1};
        for (int i = 0; i < tail; i++) {
            int v = 100*(queue[i]/stride-top)/height;
            int band = v>=19 && v<=25 ? 0 : v>=43 && v<=49 ? 1 : v>=71 && v<=78 ? 2
                    : v>=88 && v<=94 ? 3 : -1;
            if (band < 0) continue;
            int u = queue[i]%stride-left;
            min[band] = Math.min(min[band],u);
            max[band] = Math.max(max[band],u);
        }
        return min[0] >= .27f*width && max[0] >= .72f*width
                && min[1] <= .25f*width && max[1] <= .67f*width
                && max[2]-min[2] >= .72f*width && min[3] <= .3f*width
                && max[3]-min[3] < .55f*width;
    }
}
