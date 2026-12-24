// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Stacked open heads sharing a shaft, including a ledger note whose mask vanished. */
final class OpenThirds {
    private OpenThirds() {}
    private record Pocket(float x, float y) {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || gray.length != (long) w*h || staffs.size() != 2 || page.notes().size() > 1024)
            return page;
        var notes = page.notes();
        ArrayList<ScoreNoteEvent> result = null;
        ArrayList<Integer> owners = null;
        for (int i = 0; i < notes.size(); i++) {
            var anchor = notes.get(i);
            if (result != null) {
                result.add(anchor);
                owners.add(i);
            }
            if (anchor.staffCount() != 2 || anchor.staffIndex() != 0 || anchor.stemDirection() == 0
                    || anchor.beamCount() != 0 || anchor.unbeamedDurationBeats() != 2
                    || anchor.kind() != ScoreNoteEvent.Kind.PITCHED || anchor.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || anchor.staffStep() > 4 || anchor.staffStep() < -3 || anchor.tupletDivisor() != 1
                    || anchor.tiedFromPrevious() || anchor.crossStaffBeam() || anchor.octaveShift() != 0
                    || anchor.boundaryTies() != 0 || anchor.augmentationDots() > 1) continue;
            var staff = staffs.get(0);
            float gap = staff.gap();
            var bar = page.measures().get(anchor.measureIndex());
            float span = (bar.right()-bar.left()) * w;
            int x = Math.round(bar.left()*w + anchor.positionInMeasure()*span), y = Math.round(anchor.pageY()*h);
            if (gap < 12 || gap > 28 || staff.index() != 0 || staff.count() != 2
                    || Math.abs((staff.bottom()-y)*2/gap-anchor.staffStep()) > 1.5f) continue;
            int mask = 1;
            boolean middle = anchor.stemDirection() == 1;
            int peers = 0;
            for (var peer : notes) {
                if (peer == anchor || peer.measureIndex() != anchor.measureIndex() || peer.staffIndex() != 0
                        || Math.abs(peer.positionInMeasure()-anchor.positionInMeasure())*span > .85f*gap
                        || peer.pageY()*h < y-1.3f*gap || peer.pageY()*h > y+4.1f*gap) continue;
                int delta = anchor.staffStep()-peer.staffStep();
                peers++;
                if (delta != 2 || peer.beamCount() != 0 || peer.unbeamedDurationBeats() != 2
                        || peer.stemDirection() < 0 || peer.augmentationDots() != anchor.augmentationDots()
                        || peer.tiedFromPrevious() || peer.boundaryTies() != 0 || peer.octaveShift() != 0
                        || peer.crossStaffBeam() || peer.tupletDivisor() != 1
                        || Math.abs(peer.pageY()*h-y-gap) > .48f*gap) middle = false;
                if (delta < 2 || delta > 6 || delta%2 != 0 || peer.unbeamedDurationBeats() != 2
                        || peer.stemDirection() != anchor.stemDirection() || peer.augmentationDots() != anchor.augmentationDots()
                        || Math.abs(peer.pageY()*h-y-.5f*delta*gap) > .65f*gap) {
                    mask = 15;
                    continue;
                }
                mask |= 1 << (delta / 2);
            }
            var row = middle && peers == 1
                    ? counters(gray, w, h, x, y-Math.round(gap), gap, 1, 3) : List.<Pocket>of();
            if (row.isEmpty()) {
                if (mask == 15 || anchor.staffStep() < 0) continue;
                row = counters(gray, w, h, x, y, gap, anchor.stemDirection());
            }
            if (row.isEmpty()) continue;
            if (result == null) {
                result = new ArrayList<>(notes.subList(0, i + 1));
                owners = new ArrayList<>(notes.size() + 3);
                for (int j = 0; j <= i; j++) owners.add(j);
            }
            if (row.size() == 3) {
                result.add(new ScoreNoteEvent(anchor.measureIndex(), anchor.positionInMeasure(),
                        anchor.staffStep()+2, 0, 2, row.get(0).y/h, false, anchor.augmentationDots(), 0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withClef(anchor.clefBottomDiatonic())
                        .withStemDirection(anchor.stemDirection()));
                owners.add(-1);
                continue;
            }
            for (int j=1; j<4; j++) if ((mask & (1 << j)) == 0) {
                result.add(new ScoreNoteEvent(anchor.measureIndex(), anchor.positionInMeasure(),
                        anchor.staffStep()-2*j, 0, 2, row.get(j).y/h, false, anchor.augmentationDots(), 0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withClef(anchor.clefBottomDiatonic())
                        .withStemDirection(anchor.stemDirection()));
                owners.add(-1);
            }
        }
        if (result == null) return page;
        return page.withNotes(result, owners).withClockContextSource(page.clockContextSource().afterNoteInsertions(owners));
    }

    // Count enclosed white regions after verifying a continuous shaft on the expected side.
    static List<Pocket> counters(byte[] gray, int w, int h, int x, int y, float gap, int direction) {
        return counters(gray, w, h, x, y, gap, direction, 4);
    }

    private static List<Pocket> counters(byte[] gray, int w, int h, int x, int y, float gap,
            int direction, int count) {
        int r = Math.round(gap);
        if (x < 2*r || x+2*r >= w || y < r || y+5*r >= h) return List.of();
        boolean shaft = false;
        for (int dx=r/2; dx<=.84f*gap; dx++) {
            int ink = 0;
            for (int i=0; i<(count-1)*r; i++) {
                int p = (y+i)*w+x+direction*dx;
                if ((gray[p-1]&255)<165 || (gray[p]&255)<165 || (gray[p+1]&255)<165) ink++;
            }
            if (ink > (count-1.25f)*r) shaft = true;
        }
        if (!shaft) return List.of();
        int left=x-2*r, top=y-r, cols=4*r, rows=6*r;
        boolean[] visited = new boolean[rows*cols];
        int[] queue = new int[rows*cols];
        var pockets = new ArrayList<Pocket>();
        int[] steps = {-1, 1, -cols, cols};
        for (int start=0; start<visited.length; start++) {
            if (visited[start] || (gray[(top+start/cols)*w+left+start%cols]&255)<=180) continue;
            int n=1, x1=cols,x2=0,y1=rows,y2=0,sx=0,sy=0;
            visited[start]=true;
            queue[0]=start;
            for (int i=0; i<n; i++) {
                int p=queue[i], dx=p%cols, dy=p/cols;
                x1=Math.min(x1,dx); x2=Math.max(x2,dx);
                y1=Math.min(y1,dy); y2=Math.max(y2,dy);
                sx+=dx; sy+=dy;
                for (int step : steps) {
                    int next=p+step;
                    if (next<0 || next>=visited.length || visited[next] || Math.abs(next%cols-dx)>1
                            || (gray[(top+next/cols)*w+left+next%cols]&255)<=180) continue;
                    visited[next]=true;
                    queue[n++]=next;
                }
            }
            if (x1==0 || x2==cols-1 || y1==0 || y2==rows-1 || n<.12f*gap*gap || n>.66f*gap*gap
                    || x2-x1+1<.68f*gap || x2-x1+1>1.42f*gap || y2-y1+1<.30f*gap || y2-y1+1>1.2f*gap)
                continue;
            float cx=left+(float)sx/n;
            if (Math.abs(cx-x)<.42f*gap) pockets.add(new Pocket(cx,top+(float)sy/n));
        }
        if (pockets.size()!=count) return List.of();
        pockets.sort(Comparator.comparingDouble(Pocket::y));
        if (Math.abs(pockets.get(0).y-y)>.4f*gap) return List.of();
        for (int i=1; i<count; i++) {
            float distance = pockets.get(i).y-pockets.get(i-1).y;
            if (distance<.72f*gap || distance>1.42f*gap
                    || Math.abs(pockets.get(i).x-pockets.get(i-1).x)>.32f*gap) return List.of();
        }
        return pockets;
    }
}
