// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Stacked open heads sharing a shaft, including a ledger note whose mask vanished. */
final class OpenThirds {
    private OpenThirds() {}
    // Across a bar line a repeated chord can expose an open head split by
    // a staff rule. Require the printed natural and verify the lower tie separately.
    private static ScorePageInterpretation continuedThird(ScorePageInterpretation page, byte[] gray,
            int w, int h, PlayingTechniqueDetector.Staff line) {
        float gap = line.gap();
        if (!(gap >= 12 && gap <= 28)) return page;
        var notes = page.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffIndex() != 0 || n.staffCount() != 2 || n.stemDirection() != 1 || n.beamCount() != 0
                    || n.unbeamedDurationBeats() != 2 || n.augmentationDots() != 0 || n.tiedFromPrevious()
                    || n.positionInMeasure() < .3f || n.measureIndex() < 0 || n.measureIndex()+1 >= page.measures().size()) continue;
            var bar = page.measures().get(n.measureIndex());
            float span = (bar.right()-bar.left()) * w;
            int x = Math.round(bar.left()*w + span*n.positionInMeasure()), y = Math.round(n.pageY()*h);
            int low = -1, next = -1, high = -1, continued = -1;
            boolean conflict = false;
            for (int j = 0; j < notes.size(); j++) {
                var a = notes.get(j);
                if (a.staffIndex() != 0 || i == j) continue;
                int step = a.staffStep()-n.staffStep();
                if (a.measureIndex() == n.measureIndex() && (a.positionInMeasure()-n.positionInMeasure())*span > -.6f*gap) {
                    if (step == -4 && Math.abs(a.positionInMeasure()-n.positionInMeasure())*span < .5f*gap) low = j;
                    else conflict = true;
                }
                if (a.measureIndex() == n.measureIndex()+1 && a.positionInMeasure() < .22f) {
                    if (step == 0) next = j;
                    else if (step == 2) high = j;
                    else if (step == -4) continued = j;
                    else conflict = true;
                }
            }
            if (conflict || low < 0 || next < 0 || high < 0 || continued < 0) continue;
            var root = notes.get(low);
            var target = notes.get(continued);
            var above = notes.get(high);
            var start = page.measures().get(target.measureIndex());
            float nextSpan = (start.right()-start.left())*w;
            if (page.clockContextSource().ownsNote(i) || page.clockContextSource().ownsNote(continued)
                    || n.boundaryTies() != 0 || target.boundaryTies() != 0
                    || Math.abs(above.pageY()*h-y+gap) > .42f*gap
                    || root.tupletDivisor() != n.tupletDivisor() || target.tiedFromPrevious()
                    || target.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || root.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                    || Math.abs(root.pageY()-target.pageY())*h > .35f*gap
                    || Math.abs(target.positionInMeasure()-above.positionInMeasure())*nextSpan > .45f*gap
                    || Math.abs(target.positionInMeasure()-notes.get(next).positionInMeasure())*nextSpan > .45f*gap)
                continue;
            for (var a : List.of(n, root, target, above, notes.get(next)))
                if (a.unbeamedDurationBeats() != 2 || a.stemDirection() != 1 || a.beamCount() != 0
                        || a.clefBottomDiatonic() != n.clefBottomDiatonic() || a.boundaryTies() != 0
                        || a.kind() != ScoreNoteEvent.Kind.PITCHED || a.crossStaffBeam()
                        || a.visualSize() != ScoreNoteEvent.VisualSize.FULL || a.tiedFromPrevious()) conflict = true;
            if (conflict || !splitOpening(gray, w, h, x, Math.round(y-gap), gap)) continue;
            int end = Math.round(start.left()*w + target.positionInMeasure()*nextSpan);
            boolean arc = lowerArc(gray, w, h, x, end, Math.round(root.pageY()*h), gap);

            var edited = new ArrayList<>(notes);
            if (arc) edited.set(continued, target.withIncomingTie(root.writtenAccidental()));
            edited.add(i+1, new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), n.staffStep()+2,
                    0, 2, (y-gap)/h, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_NATURAL, 2)
                    .withClef(n.clefBottomDiatonic()).withStemDirection(1).withTupletRatio(n.tupletDivisor(),n.tupletNormalNotes()));
            var owners = new ArrayList<Integer>();
            for (int k = 0; k < notes.size(); k++) owners.add(k);
            owners.add(i+1, -1);
            return page.withNotes(edited, owners)
                    .withClockContextSource(page.clockContextSource().afterNoteInsertions(owners));
        }
        return page;
    }

    // The staff rule can split the hollow head. Its bright lobes should
    // sit on opposite sides of the center, between dark outer walls.
    private static boolean splitOpening(byte[] g, int w, int h, int x, int y, float gap) {
        if (x < 3*gap || y < 2*gap || x+gap >= w || y+3*gap >= h) return false;
        for (int u = x-Math.round(.4f*gap); u <= x+.4f*gap; u++)
            if ((g[y*w+u]&255) > 165) return false;
        for (int sign : new int[]{-1, 1}) {
            int hits = 0;
            for (int j = Math.round(.13f*gap); j <= .36f*gap; j++) {
                int a = (y - sign*j)*w + x;
                if ((g[a+sign*Math.round(.2f*gap)]&255) > 180
                        && (g[a-sign*Math.round(.45f*gap)]&255) < 160
                        && (g[a+sign*Math.round(.63f*gap)]&255) < 160) hits++;
            }
            if (hits < 2) return false;
        }
        for (int u = Math.round(x - 1.5f*gap); u <= x-gap; u++)
            for (int v = y; v <= y + .36f*gap; v++)
                if (SoftPrintedGlyph.natural(g, w, h, u, v, gap*1.3f)) return true;
        return false;
    }

    private static boolean lowerArc(byte[] g, int w, int h, int x, int end, int y, float gap) {
        if (x < 0 || end >= w || end-x < 5*gap || y < gap || y+3*gap >= h) return false;
        for (float rise = .85f; rise <= 1.5f; rise += .1f) {
            int hits = 0;
            for (int j = 1; j < 20; j++) {
                float t = j / 20f;
                int u = Math.round(x + t*(end-x));
                int v = Math.round(y + (.65f + rise*4*t*(1-t))*gap);
                int d = Math.round(.38f*gap);
                if ((g[(v-d)*w+u]&255) < 175 || (g[(v+d)*w+u]&255) < 175) continue;
                for (int k = -2; k <= 2; k++) if ((g[(v+k)*w+u]&255) < 145) {
                    hits++;
                    break;
                }
            }
            if (hits >= 15) return true;
        }
        return false;
    }

    private record Pocket(float x, float y) {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || gray.length != (long) w*h || staffs.size() != 2 || page.notes().size() > 1024)
            return page;
        page = continuedThird(page, gray, w, h, staffs.get(0));
        page = filledThird(page, gray, w, h, staffs);
        var notes = page.notes();
        ArrayList<ScoreNoteEvent> result = null;
        ArrayList<Integer> owners = null;
        for (int i = 0; i < notes.size(); i++) {
            var anchor = notes.get(i);
            if (result != null) {
                result.add(anchor);
                owners.add(i);
            }
            if (anchor.unbeamedDurationBeats() == 4) {
                var third = wholeThird(page,anchor,gray,w,h,staffs.get(0));
                if (third == null) continue;
                if (result == null) {
                    result = new ArrayList<>(notes.subList(0,i+1));
                    owners = new ArrayList<>(notes.size()+1);
                    for (int j=0; j<=i; j++) owners.add(j);
                }
                result.add(third);
                owners.add(-1);
                continue;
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
            if (!page.clockContextSource().ownsNote(i) && displacedSecond(notes, anchor, gray, w, h, x, y, gap, span)) {
                if (result == null) {
                    result = new ArrayList<>(notes.subList(0, i + 1));
                    owners = new ArrayList<>(notes.size() + 1);
                    for (int j = 0; j <= i; j++) owners.add(j);
                }
                result.add(new ScoreNoteEvent(anchor.measureIndex(), anchor.positionInMeasure(),
                        anchor.staffStep() + 1, 0, 2, (y - gap * .5f) / h, false, 0, 0,
                        ScoreNoteEvent.ACCIDENTAL_SHARP, 2).withClef(anchor.clefBottomDiatonic()).withStemDirection(1));
                owners.add(-1);
                continue;
            }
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

    // A second above the bottom of an open chord sits across the upstem.
    // Require its own slanted opening and an unclaimed sharp at its height.
    private static boolean displacedSecond(List<ScoreNoteEvent> notes, ScoreNoteEvent low,
            byte[] gray, int w, int h, int x, int y, float gap, float span) {
        if (low.staffStep() >= 0 || low.stemDirection() != 1 || low.augmentationDots() != 0
                || low.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || x < 4 * gap || x + 2 * gap >= w || y < 3 * gap || y >= h) return false;
        boolean chord = false;
        for (var n : notes) {
            if (n == low || n.measureIndex() != low.measureIndex() || n.staffIndex() != low.staffIndex()) continue;
            float dx = (n.positionInMeasure() - low.positionInMeasure()) * span;
            if (Math.abs(dx) > 2.2f * gap) continue;
            if (Math.abs(dx) > .7f * gap || n.staffStep() < low.staffStep() + 3
                    || n.beamCount() != 0 || n.unbeamedDurationBeats() != 2 || n.stemDirection() != 1
                    || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()) return false;
            chord = true;
        }
        int cy = Math.round(y - .5f * gap);
        if (!chord || !ScaleAccidental.sharp(gray, w, h, Math.round(x - 1.6f * gap), cy, gap)) return false;
        int r = Math.round(.6f * gap);
        for (int u = Math.round(x + .5f * gap); u < x + .9f * gap; u++) {
            int ink = 0;
            for (int j = cy - Math.round(1.6f * gap); j <= cy; j++)
                if ((gray[j * w + u] & 255) < 160) ink++;
            if (ink < 1.4f * gap) continue;
            int cx = Math.round(u + .65f * gap);
            if (WholeHeadPocketEvidence.slantedHalf(gray, w, h, cx-r, cy-r, cx+r, cy+r, gap)) return true;
        }
        return false;
    }

    // Tied whole-note thirds can lose one segmentation mask at the shared rule.
    // Require the following dyad and two *visible* upright enclosed openings.
    private static ScoreNoteEvent wholeThird(ScorePageInterpretation page, ScoreNoteEvent n,
            byte[] gray, int w, int h, PlayingTechniqueDetector.Staff staff) {
        if (n.staffCount() != 2 || n.staffIndex() != 0 || n.staffStep() < 3 || n.staffStep() > 7
                || (n.staffStep() & 1) == 0 || n.tiedFromPrevious() || n.boundaryTies() != 0
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || n.articulations() != 0 || !plainWhole(n)) return null;
        ScoreNoteEvent repeated = null, lower = null;
        for (var p : page.notes()) {
            if (p == n || p.staffIndex() != n.staffIndex()) continue;
            if (p.measureIndex() == n.measureIndex()) return null;
            if (p.measureIndex() != n.measureIndex()+1) continue;
            if (!plainWhole(p) || p.clefBottomDiatonic() != n.clefBottomDiatonic()
                    || p.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return null;
            if (p.staffStep() == n.staffStep() && p.tiedFromPrevious() && repeated == null) repeated = p;
            else if (p.staffStep() == n.staffStep()-2 && lower == null) lower = p;
            else return null;
        }
        if (repeated == null || lower == null || Math.abs(repeated.positionInMeasure()-lower.positionInMeasure()) > .02f)
            return null;
        float gap = staff.gap();
        var bar = page.measures().get(n.measureIndex());
        int x = Math.round((bar.left()+n.positionInMeasure()*(bar.right()-bar.left()))*w);
        int y = Math.round(n.pageY()*h);
        if (staff.index() != 0 || staff.count() != 2 || !(gap >= 12 && gap <= 28)
                || !wholePair(gray,w,h,x,y,gap)) return null;
        return new ScoreNoteEvent(n.measureIndex(),n.positionInMeasure(),n.staffStep()-2,0,2,
                (y+gap)/h,false,0,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,4).withClef(n.clefBottomDiatonic());
    }

    private static boolean plainWhole(ScoreNoteEvent n) {
        return n.unbeamedDurationBeats() == 4 && n.stemDirection() == 0 && n.beamCount() == 0
                && n.augmentationDots() == 0 && n.tupletDivisor() == 1 && n.octaveShift() == 0
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL;
    }

    static boolean wholePair(byte[] gray, int w, int h, int x, int y, float gap) {
        int dx = Math.round(.85f*gap), dy = Math.round(.6f*gap), below = Math.round(y+gap);
        if (x < dx || x+dx >= w || y < dy || below+dy >= h) return false;
        int area = Math.round(.075f*gap*gap), rows = Math.round(.39f*gap);
        return WholeHeadPocketEvidence.hasEnclosedOpening(gray,w,h,x-dx,y-dy,x+dx,y+dy,x,y,gap,area,rows)
                && WholeHeadPocketEvidence.hasEnclosedOpening(gray,w,h,x-dx,below-dy,x+dx,below+dy,
                        x,below,gap,area,rows);
    }

    // Count enclosed white regions after verifying a continuous shaft on the expected side.
    // A ledger rule between two filled heads can pull one pitch onto
    // the line and turn it into a half. Check the next stack for the same third.
    private static ScorePageInterpretation filledThird(ScorePageInterpretation page, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        var replaced = new java.util.HashSet<Integer>();
        ArrayList<ScoreNoteEvent> fixed = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffStep() != -2 || n.unbeamedDurationBeats() != 2 || !upright(n)
                    || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()
                    || page.clockContextSource().ownsNote(i)) continue;
            float gap = staffs.get(n.staffIndex()).gap();
            var bar = page.measures().get(n.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            if (!(gap >= 12 && gap <= 32 && span >= 5 * gap)) continue;
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span), y = Math.round(n.pageY() * h);
            if (x < gap || x + gap >= w || y < gap || y + 2 * gap >= h
                    || !filled(gray, w, x, y, gap) || !filled(gray, w, x, Math.round(y + gap), gap)) continue;
            int radius = Math.round(.76f * gap);
            boolean ledger = false;
            for (int v = y + Math.round(.35f * gap); v <= y + .65f * gap; v++) {
                int dark = 0;
                for (int u = x - radius; u <= x + radius; u++) if ((gray[v*w + u] & 255) < 160) dark++;
                if (dark >= 1.45f * gap) ledger = true;
            }
            if (!ledger) continue;
            int mask = 0;
            float next = 0;
            boolean conflict = false;
            for (int j = 0; j < notes.size(); j++) {
                var p = notes.get(j);
                if (i == j || p.staffIndex() != n.staffIndex() || p.measureIndex() != n.measureIndex()) continue;
                float dx = (p.positionInMeasure() - n.positionInMeasure()) * span / gap;
                if (dx < -.35f || dx > 6) continue;
                boolean repeat = dx > .35f;
                if (repeat && next == 0) next = dx;
                if (repeat && dx > next + .35f) break;
                if (!upright(p) || p.clefBottomDiatonic() != n.clefBottomDiatonic()
                        || p.unbeamedDurationBeats() != 1 || page.clockContextSource().ownsNote(j)) {
                    conflict = true;
                    break;
                }
                float dy = (p.pageY() * h - y) / gap;
                if (p.staffStep() == -3 && Math.abs(dy - 1) < .22f) mask |= repeat ? 4 : 1;
                else if (repeat && p.staffStep() == -1 && Math.abs(dy) < .25f) mask |= 8;
                else if (p.staffStep() > 0) mask |= repeat ? 16 : 2;
                else conflict = true;
            }
            if (conflict || mask != 31 || next < 2) continue;
            if (fixed == null) fixed = new ArrayList<>(notes);
            replaced.add(i);
            fixed.set(i, n.withStaffStep(-1).withBeamAndStem(0, 1, 1));
        }
        if (fixed == null) return page;
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return page.withNotes(fixed, owners)
                .withClockContextSource(page.clockContextSource().withoutNoteObservations(replaced));
    }

    private static boolean upright(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.staffIndex() >= 0 && n.staffIndex() < 2 && n.stemDirection() == 1
                && n.beamCount() == 0 && n.augmentationDots() == 0 && n.tupletDivisor() == 1
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.kind() == ScoreNoteEvent.Kind.PITCHED
                && !n.crossStaffBeam() && !n.tiedFromPrevious() && n.boundaryTies() == 0
                && n.harmonicSemitones() == 0 && n.openStringTouch() == null && n.articulations() == 0
                && (n.staffStep() > 0 || n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
    }

    private static boolean filled(byte[] gray, int w, int x, int y, float gap) {
        int r = Math.round(.31f * gap), dark = 0;
        for (int v = y - r; v <= y + r; v++) for (int u = x - r; u <= x + r; u++)
            if ((gray[v*w + u] & 255) < 160) dark++;
        return dark > .90f * (2*r + 1) * (2*r + 1);
    }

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
