// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Recover repeated quarter rests between a released chord and a single attack. */
final class RepeatedQuarterRests {
    private RepeatedQuarterRests() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] labels, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() < 2 || notes.size() > 1024 || g == null || labels == null
                || g.length != (long) w * h || labels.length != g.length) return page;
        if (staffs.size()==2) {
            page=lowerHook(page,g,w,h,staffs.get(1).gap());
            return crossedHook(page,g,w,h,staffs.get(0).gap());
        }
        page = releasedQuarter(page,g,w,h,staffs);
        page = closing(page, g, w, h, staffs);
        page = leadingPair(page, g, w, h, staffs);
        page = sparseTriple(page, g, w, h, staffs);
        page = middleQuarters(page, g, w, h, staffs);
        notes = page.notes();
        for (int i = 0; i < notes.size(); i++) {
            var alias = notes.get(i);
            if (alias.staffCount() != staffs.size() || page.clockContextSource().ownsNote(i) || alias.beamCount() != 1 || alias.stemDirection() != 0
                    || alias.staffStep() < 3 || alias.staffStep() > 5 || alias.articulations() != 0
                    || alias.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || alias.tiedFromPrevious() || alias.boundaryTies() != 0 || alias.augmentationDots() != 0
                    || alias.tupletDivisor() != 1 || alias.kind() != ScoreNoteEvent.Kind.PITCHED
                    || alias.visualSize() != ScoreNoteEvent.VisualSize.FULL) continue;
            var staff = staffs.get(alias.staffIndex());
            var bar = page.measures().get(alias.measureIndex());
            float s = staff.gap(), left = bar.left() * w, width = (bar.right() - bar.left()) * w;
            if (!(s >= 12 && s <= 34 && width >= 20 * s)) continue;
            int x = Math.round(left + alias.positionInMeasure() * width);
            int y = Math.round((staff.top() + staff.bottom()) * .5f);
            int first = find(g, w, h, x, y, s);
            if (first < 0) continue;

            int high = -1, low = -1, last = -1;
            boolean conflict = false;
            for (int j = 0; j < notes.size(); j++) {
                var n = notes.get(j);
                if (i == j || n.staffIndex() != alias.staffIndex() || n.measureIndex() != alias.measureIndex()) continue;
                if (n.positionInMeasure() < alias.positionInMeasure() && n.beamCount() == 1
                        && n.stemDirection() != 0 && n.followingRestBeats() == .5f && n.augmentationDots() == 0
                        && n.tupletDivisor() == 1 && n.clefBottomDiatonic() == alias.clefBottomDiatonic()) {
                    if (n.staffStep() >= 6 && high < 0) high = j;
                    else if (n.staffStep() <= 2 && low < 0) low = j;
                    else conflict = true;
                } else if (last < 0 && n.positionInMeasure() > alias.positionInMeasure()
                        && n.unbeamedDurationBeats() == 1 && n.stemDirection() != 0) last = j;
                else conflict = true;
            }
            if (conflict || Math.min(Math.min(high, low), last) < 0) continue;
            var top = notes.get(high);
            var bottom = notes.get(low);
            if (top.stemDirection() != bottom.stemDirection()
                    || Math.abs(top.positionInMeasure() - bottom.positionInMeasure()) * width > .3f * s) continue;
            int start = Math.round(left + top.positionInMeasure() * width);
            int end = Math.round(left + notes.get(last).positionInMeasure() * width);
            if (first - start < 5 * s || Math.abs((first - start) * 3 - (end - start)) > 2 * s) continue;
            int second = find(g, w, h, (first + end) / 2, y, s);
            if (second < 0) continue;
            int half = 0;
            for (var r : page.rests()) {
                if (r.staffIndex() != alias.staffIndex() || r.measureIndex() != alias.measureIndex()) continue;
                if (r.durationBeats() == .5 && Math.abs(left + r.positionInMeasure() * width
                        - .5f * (start + first)) < s) half++;
                else conflict = true;
            }
            if (conflict || half != 1) continue;
            var rests = new ArrayList<>(page.rests());
            for (int u : new int[]{first, second})
                rests.add(new ScoreRestEvent(alias.measureIndex(), (u - left) / width, (float) y / h,
                        3.25f * s / h, alias.staffIndex(), alias.staffCount(), 1));
            var fixed = new ArrayList<ScoreNoteEvent>();
            var owners = new ArrayList<Integer>();
            int step = 0, middle = 0;
            for (int k = bottom.staffStep() + 3; k <= top.staffStep() - 3; k++) {
                int cy = Math.round(y + (4 - k) * .5f * s);
                if (head(labels, g, w, h, start, cy, s)) {
                    if (middle != 0) { middle = 0; break; }
                    middle = cy;
                    step = k;
                }
            }
            for (int j = 0; j < notes.size(); j++) if (j != i) {
                fixed.add(notes.get(j));
                owners.add(j);
                if (middle != 0 && j == Math.min(high, low)) {
                    fixed.add(new ScoreNoteEvent(top.measureIndex(), top.positionInMeasure(), step,
                            top.staffIndex(), top.staffCount(), (float) middle / h, false, 0, 1)
                            .withClef(top.clefBottomDiatonic()).withStemDirection(top.stemDirection())
                            .withFollowingRest(.5f));
                    owners.add(-1);
                }
            }
            return page.withNotes(fixed, owners).withRests(rests).withClockContextSource(
                    page.clockContextSource().afterNoteInsertions(owners).withRestCount(rests.size()));
        }
        return page;
    }

    // An old quarter rest can yield an apparent small beamed head at its upper bend.
    // Require two isolated copies before a final quarter, including a confirmed
    // quarter-rest sample from this same staff. Ignore full-width staff rules.
    private static ScorePageInterpretation leadingPair(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (page.meterChanges().size() != 1 || page.meterChanges().get(0).measureIndex() != 0
                || page.meterChanges().get(0).quarterBeats() != 3 || page.rests().size() > 512) return page;
        var notes = page.notes();
        var rests = new ArrayList<>(page.rests());
        var remove = new java.util.BitSet();
        int probes = 0;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size() || n.staffIndex() < 0 || n.staffIndex() >= staffs.size()
                    || n.stemDirection() != 0 || n.beamCount() < 1
                    || n.staffStep() < 4 || n.staffStep() > 6 || n.positionInMeasure() > .55f
                    || n.tupletDivisor() != 1 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.augmentationDots() != 0 || n.articulations() != 0 || n.boundaryTies() != 0
                    || n.tiedFromPrevious() || n.crossStaffBeam() || page.clockContextSource().ownsNote(i)
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL)
                continue;
            int m = n.measureIndex(), lane = n.staffIndex();
            var bar = page.measures().get(m);
            float gap = staffs.get(lane).gap(), width = w*(bar.right() - bar.left());
            if (!(gap >= 10 && gap <= 25 && width > 10*gap) || bar.cadenceQuarterBeats() != 0) continue;
            int attacks = 0;
            float last = -1;
            for (var p : notes) if (p.measureIndex() == m && p.staffIndex() == lane && p != n) {
                attacks++;
                if (p.stemDirection() != 0 && p.beamCount() == 0 && p.augmentationDots() == 0
                        && p.unbeamedDurationBeats() == 1 && p.tupletDivisor() == 1) last = p.positionInMeasure();
            }
            if (attacks != 1 || last < .59f || (last-n.positionInMeasure())*width < 2.5f*gap) continue;
            int mate = -1;
            for (int j = 0; j < page.rests().size(); j++) {
                var r = page.rests().get(j);
                if (r.measureIndex() != m || r.staffIndex() != lane || r.positionInMeasure() > last-.11f) continue;
                if (mate >= 0 || r.kind() != ScoreRestEvent.Kind.LITERAL
                        || r.pageHeight()*h < 2.4f*gap || Math.abs(r.positionInMeasure()-n.positionInMeasure())*width < 2.5f*gap
                        || page.clockContextSource().ownsRest(j, m)) { mate = -1; break; }
                mate = j;
            }
            if (mate < 0) continue;
            var neighbor = rests.get(mate);
            int x = Math.round(bar.left()*w+n.positionInMeasure()*width);
            int u = Math.round(bar.left()*w+neighbor.positionInMeasure()*width);
            int y = Math.round(n.pageY()*h), v = Math.round(neighbor.pageY()*h);
            int r = Math.round(gap);
            for (var sample : page.rests()) {
                if (sample.staffCount() != staffs.size() || sample.staffIndex() != lane || sample.durationBeats() != 1 || sample.pageHeight()*h < 2.5f*gap
                        || sample.kind() != ScoreRestEvent.Kind.LITERAL) continue;
                if (++probes > 12) break;
                var source = page.measures().get(sample.measureIndex());
                int cx = Math.round(w*(source.left()+sample.positionInMeasure()*(source.right()-source.left())));
                int cy = Math.round(sample.pageY()*h);
                if (!restCopy(g,w,h,cx,cy,x,y,r) || sample != neighbor && !restCopy(g,w,h,cx,cy,u,v,r)) continue;
                remove.set(i);
                rests.set(mate, new ScoreRestEvent(m, neighbor.positionInMeasure(), neighbor.pageY(),
                        neighbor.pageHeight(), lane, staffs.size(), 1));
                rests.add(new ScoreRestEvent(m,n.positionInMeasure(),neighbor.pageY(),neighbor.pageHeight(),lane,staffs.size(),1));
                break;
            }
        }
        if (remove.isEmpty()) return page;
        var owners = new ArrayList<Integer>();
        var kept = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < notes.size(); i++) if (!remove.get(i)) {
            owners.add(i);
            kept.add(notes.get(i));
        }
        return page.withNotes(kept,owners).withRests(rests).withClockContextSource(
                page.clockContextSource().withoutUnownedNotes(remove).withRestCount(rests.size()));
    }

    // A tall hooked rest can survive only as a tiny beamed head. Require the
    // same printed contour at independently detected rests on two staves.
    private static ScorePageInterpretation sparseTriple(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (page.meterChanges().size() != 1 || page.meterChanges().get(0).measureIndex() != 0
                || page.meterChanges().get(0).quarterBeats() != 3 || page.rests().size() > 256) return page;
        var notes = new ArrayList<>(page.notes());
        var rests = new ArrayList<>(page.rests());
        var drop = new java.util.BitSet();
        var clock = page.clockContextSource();
        var raster = new EnsembleRestInk.Raster(g, w, h);
        boolean changed = false;
        int budget = 128;
        rows: for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            int lane = n.staffIndex(), m = n.measureIndex();
            if (lane < 0 || lane >= staffs.size() || n.staffCount() != staffs.size() || clock.ownsNote(i)
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.articulations() != 0 || n.augmentationDots() != 0
                    || n.tupletDivisor() != 1 || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.leadingRestBeats() != 0) continue;
            boolean ledger = n.stemDirection() == -1 && n.staffStep() >= 12 && n.beamCount() == 2
                    && n.positionInMeasure() < .25f;
            if (!ledger && (n.stemDirection() != 0 || n.staffStep() < 4 || n.staffStep() > 6
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)) continue;
            var line = staffs.get(lane);
            var bar = page.measures().get(m);
            float gap = line.gap(), width = (bar.right()-bar.left())*w;
            if (!(gap >= 10 && gap <= 25 && width > 10*gap) || bar.cadenceQuarterBeats() != 0) continue;
            int x = Math.round(bar.left()*w + n.positionInMeasure()*width);
            int y = Math.round((line.top()+line.bottom())*.5f);
            ScoreNoteEvent peer = null;
            for (var p : notes) if (p != n && p.staffIndex() == lane && p.measureIndex() == m) {
                if (peer != null || p.stemDirection() == 0 || p.beamCount() != 0 || p.augmentationDots() != 0
                        || Math.abs(n.positionInMeasure()-p.positionInMeasure())*width < 2.5f*gap) continue rows;
                peer = p;
            }
            if (ledger) {
                if (peer != null || !bareLedger(g,w,h,x,Math.round(n.pageY()*h),y,Math.round(gap))) continue;
                int id = -1;
                for (int j = 0; j < page.rests().size(); j++) {
                    var z = page.rests().get(j);
                    if (z.measureIndex() != m || z.staffIndex() != lane) continue;
                    if (id >= 0 || clock.ownsRest(j,m) || z.positionInMeasure() < .6f
                            || z.kind() != ScoreRestEvent.Kind.LITERAL || z.pageHeight()*h < 2.5f*gap) continue rows;
                    id = j;
                }
                if (id < 0) continue;
                var z = rests.get(id);
                int end = Math.round(bar.left()*w+z.positionInMeasure()*width);
                int mid = quarterAt(g,w,h,(x+end)/2,y,gap);
                if (mid < 0 || end-x < 6*gap || quarterAt(g,w,h,end,y,gap) < 0
                        || !restCopy(g,w,h,mid,y,end,y,Math.round(gap))) continue;
                notes.set(i,n.withBeamAndStem(0,-1,1).withFollowingRest(2));
                rests.set(id,new ScoreRestEvent(m,z.positionInMeasure(),z.pageY(),z.pageHeight(),lane,staffs.size(),1));
                rests.add(new ScoreRestEvent(m,(mid-bar.left()*w)/width,z.pageY(),z.pageHeight(),lane,staffs.size(),1));
                changed = true;
                continue;
            }
            if (peer == null) {
                if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 || n.staffStep() < 5
                        || Math.abs(n.positionInMeasure()-.5f)*width > gap) continue;
                int block = raster.whole(Math.round((bar.left()+bar.right())*.5f*w),y,gap);
                if (block < 0 || Math.abs(x-block) > gap*.65f) continue;
                boolean match = false;
                for (var z : page.rests()) if (z.staffIndex() == lane) {
                    if (z.measureIndex() == m) continue rows;
                    if (z.durationBeats() != 4 || Math.abs(z.positionInMeasure()-.5f) > .1f) continue;
                    var b = page.measures().get(z.measureIndex());
                    int center = Math.round((b.left()+b.right())*.5f*w);
                    int other = raster.whole(center,y,gap);
                    if (other >= 0 && Math.abs(other-center) <= gap) match = true;
                }
                if (!match) continue;
                drop.set(i);
                rests.add(new ScoreRestEvent(m,(block-bar.left()*w)/width,(y-.75f*gap)/h,.5f*gap/h,lane,staffs.size(),4));
                continue;
            }
            if (n.beamCount() < 2 || n.positionInMeasure() > .55f
                    || peer.unbeamedDurationBeats() != 1 && peer.unbeamedDurationBeats() != 2) continue;
            var support = new java.util.BitSet();
            for (var z : page.rests()) {
                if (z.staffIndex() < 0 || z.staffIndex() >= staffs.size() || support.get(z.staffIndex())
                        || z.staffCount() != staffs.size() || z.kind() != ScoreRestEvent.Kind.LITERAL
                        || z.pageHeight()*h < 2.5f*gap || z.pageHeight()*h > 3.7f*gap) continue;
                var b = page.measures().get(z.measureIndex());
                int u = Math.round((b.left()+z.positionInMeasure()*(b.right()-b.left()))*w);
                int v = Math.round(z.pageY()*h);
                if (Math.abs(u-x) < 2*gap && Math.abs(v-y) < 2*gap) continue;
                if (--budget < 0) break rows;
                if (!restCopy(g,w,h,u,v,x,y,Math.round(gap)) || quarterAt(g,w,h,u,v,gap) < 0) continue;
                support.set(z.staffIndex());
                if (support.cardinality() >= 2) {
                    drop.set(i);
                    rests.add(new ScoreRestEvent(m,n.positionInMeasure(),(float)y/h,z.pageHeight(),lane,staffs.size(),1));
                    break;
                }
            }
        }
        if (!changed && drop.isEmpty()) return page;
        var keep = java.util.stream.IntStream.range(0,notes.size()).filter(i -> !drop.get(i)).boxed().toList();
        return page.withNotes(keep.stream().map(notes::get).toList(),keep).withRests(rests)
                .withClockContextSource(clock.withoutUnownedNotes(drop).withRestCount(rests.size()));
    }

    // Distinguish a bare ledger shaft from a shaft carrying flags. Skip the
    // printed horizontal staff rules, but require white on each side below.
    static boolean bareLedger(byte[] g, int w, int h, int x, int y, int middle, int r) {
        if (r < 10 || r > 25 || x < 2*r || x+2*r >= w || y < 0 || middle+2*r >= h
                || middle-y < 4*r || middle-y > 7*r) return false;
        for (int v = middle-2*r; v <= middle+r/2; v++) {
            int through = 0;
            for (int u = x-r; u <= x+r; u++) if ((g[v*w+u]&255) < 165) through++;
            if (through >= 1.8f*r) continue;
            if (through > .35f*r || v > middle+r/4 && through > 0) return false;
        }
        for (int u = x-3*r/4; u <= x-r/3; u++) {
            int solid = 0;
            for (int v = y+r; v < middle-r/4; v++) if ((g[v*w+u]&255) < 165) solid++;
            if (solid >= .93f*(middle-r/4-y-r)) return true;
        }
        return false;
    }


    static boolean restCopy(byte[] g,int w,int h,int x,int y,int u,int v,int r) {
        if (r < 10 || r > 25 || Math.min(x,u) < 2*r || Math.max(x,u)+2*r >= w
                || Math.min(y,v) < 3*r || Math.max(y,v)+3*r >= h) return false;
        int side = Math.round(.75f*r), half = Math.round(1.5f*r);
        // Each row, including the search margin, fits in one word at these staff sizes.
        int margin = r/2, rows = 2*half+1;
        long mask = (1L << (2*side+1)) - 1;
        long[] source = new long[rows], candidate = new long[rows + 2*margin];
        for (int j = 0; j < rows; j++) {
            long bits = inkRow(g, (j+y-half)*w+x, side);
            source[j] = Long.bitCount(bits) >= 1.3f*r ? -1 : bits;
        }
        for (int j = 0; j < candidate.length; j++)
            candidate[j] = inkRow(g, (j+v-half-margin)*w+u, side + margin);
        for (int dx = 0; dx <= 2*margin; dx++) for (int dy = 0; dy <= 2*margin; dy++) {
            int dark = 0, both = 0;
            for (int j = 0; j < rows; j++) {
                long a = source[j];
                if (a == -1) continue;
                long b = (candidate[j+dy] >>> dx) & mask;
                dark += Long.bitCount(a | b);
                both += Long.bitCount(a & b);
            }
            if (both >= .75f*r*r && both >= dark*.72f) return true;
        }
        return false;
    }

    private static long inkRow(byte[] g, int center, int side) {
        long bits = 0;
        for (int i = -side; i <= side; i++) if ((g[center+i]&255) < 155) bits |= 1L << (i + side);
        return bits;
    }

    static boolean head(byte[] labels, byte[] g, int w, int h, int x, int y, float s) {
        if (x < s || x + s >= w || y < s || y + s >= h) return false;
        int dark = 0, support = 0, total = 0;
        for (int v = -Math.round(.34f*s); v <= .34f*s; v++)
            for (int u = -Math.round(.49f*s); u <= .49f*s; u++) {
                int p = (y + v)*w + x + u;
                if ((g[p] & 255) < 150) dark++;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD) support++;
                total++;
            }
        return dark > .84f * total && support > .11f * total
                && !ink(g, w, x, y, s, 0, .75f) && !ink(g, w, x, y, s, 0, -.75f);
    }

    // A final quarter rest can disappear completely. Cross-check the missing
    // beat against an uninterrupted eighth-note line and a printed peer rest.
    private static ScorePageInterpretation releasedQuarter(ScorePageInterpretation page,byte[] g,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (page.meterChanges().size() != 1 || page.meterChanges().get(0).measureIndex() != 0
                || page.meterChanges().get(0).quarterBeats() != 4 || staffs.size() > 12
                || page.rests().size() > 512 || page.notes().size() > 512) return page;
        var notes = page.notes();
        var rows = new java.util.HashMap<Integer,List<ScoreNoteEvent>>();
        for (var n : notes) {
            if (n.staffCount() != staffs.size() || n.staffIndex() < 0 || n.staffIndex() >= staffs.size()
                    || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()) return page;
            rows.computeIfAbsent(n.measureIndex()*16+n.staffIndex(), k -> new ArrayList<>()).add(n);
        }
        for (int id = 0; id < notes.size(); id++) {
            var n = notes.get(id);
            if (n.staffCount() != staffs.size() || n.stemDirection() == 0 || n.unbeamedDurationBeats() != 1
                    || n.positionInMeasure() < .45f || n.positionInMeasure() > .7f
                    || n.beamCount() != 0 || page.clockContextSource().ownsNote(id)) continue;
            int m = n.measureIndex(), u = n.staffIndex();
            if (m == 0 && page.openingPickup()) continue;
            var bar = page.measures().get(m);
            if (bar.cadenceQuarterBeats() != 0) continue;
            var line = staffs.get(u);
            float gap = line.gap(), span = (bar.right()-bar.left())*w;
            if (!(gap >= 10 && gap <= 25 && span > 12*gap)) continue;
            var own = rows.get(m*16+u);
            if (own.size() != 5 || own.get(4) != n) continue;
            var peer = rows.get(m*16+u+1);
            if (!alignedRelease(own,peer,span,gap)) {
                peer = rows.get(m*16+u-1);
                if (!alignedRelease(own,peer,span,gap)) continue;
            }
            ScoreRestEvent sample = null;
            for (var r : page.rests()) if (r.measureIndex() == m) {
                if (r.staffIndex() == u) { sample = null; break; }
                if (r.durationBeats() == 1 && r.kind() == ScoreRestEvent.Kind.LITERAL
                        && r.pageHeight()*h >= 2*gap) sample = r;
            }
            if (sample == null) continue;
            int x = Math.round(bar.left()*w+span*peer.get(6).positionInMeasure());
            int y = Math.round((line.top()+line.bottom())*.5f);
            if (!restCopy(g,w,h,Math.round(bar.left()*w+span*sample.positionInMeasure()),
                    Math.round(sample.pageY()*h),x,y,Math.round(gap))) continue;
            var rests = new ArrayList<>(page.rests());
            rests.add(new ScoreRestEvent(m,peer.get(6).positionInMeasure(),(float)y/h,3*gap/h,u,staffs.size(),1));
            var fixed = new ArrayList<>(notes);
            fixed.set(id,n.withFollowingRest(1));
            return page.withNotes(fixed,java.util.stream.IntStream.range(0,notes.size()).boxed().toList())
                    .withRests(rests).withClockContextSource(page.clockContextSource().withRestCount(rests.size()));
        }
        return page;
    }

    static boolean alignedRelease(List<ScoreNoteEvent> own,List<ScoreNoteEvent> peer,float span,float gap) {
        if (peer == null || own.size() != 5 || peer.size() != 8) return false;
        for (var row : List.of(own,peer)) {
            float prior = -1;
            for (int i = 0; i < row.size(); i++) {
                var n = row.get(i);
                if (n.stemDirection() == 0 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.tupletDivisor() != 1 || n.crossStaffBeam() || n.augmentationDots() != 0
                        || ScoreNoteTiming.grace(n) || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || (n.positionInMeasure()-prior)*span < gap
                        || Math.abs(n.positionInMeasure()-peer.get(i).positionInMeasure())*span > .5f*gap
                        || ScoreNoteTiming.writtenDurationBeats(n) != (row == own && i == 4 ? 1 : .5))
                    return false;
                prior = n.positionInMeasure();
            }
        }
        return true;
    }

    // One isolated rest can be assigned a short flag value, shifting every
    // part to the right. Require matching releases and printed quarter signs
    // on all lines before extending a partial rest column.
    static ScorePageInterpretation closing(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int count = staffs.size();
        if (count < 3 || count > 8 || page.meterChanges().isEmpty()
                || page.meterChanges().stream().anyMatch(m -> m.quarterBeats() != 4)) return page;
        for (int i = 0; i < count; i++) {
            var line = staffs.get(i);
            if (line.index() != i || line.count() != count || !(line.gap() >= 10 && line.gap() <= 32)) return page;
        }
        var notes = new ArrayList<>(page.notes());
        var rests = new ArrayList<>(page.rests());
        var seen = new java.util.BitSet();
        var drop = new java.util.BitSet();
        var clock = page.clockContextSource();
        measures: for (var anchor : page.rests()) {
            int m = anchor.measureIndex();
            if (m < 0 || m >= page.measures().size() || seen.get(m) || m == 0 && page.openingPickup()
                    || anchor.positionInMeasure() < .72 || anchor.durationBeats() != .25
                    || page.measures().get(m).cadenceQuarterBeats() != 0) continue;
            seen.set(m);
            var bar = page.measures().get(m);
            float span = w * (bar.right() - bar.left());
            int x = Math.round(w * bar.left() + span * anchor.positionInMeasure());
            var slots = new int[count];
            java.util.Arrays.fill(slots, -1);
            for (int i = 0; i < page.rests().size(); i++) {
                var r = rests.get(i);
                if (r.measureIndex() != m) continue;
                int staff = r.staffIndex();
                if (staff < 0 || staff >= count || slots[staff] != -1 || r.staffCount() != count
                        || r.durationBeats() != .25 && r.durationBeats() != 1 || clock.ownsRest(i, m)
                        || span * Math.abs(r.positionInMeasure() - anchor.positionInMeasure()) > staffs.get(staff).gap() * .5)
                    continue measures;
                slots[staff] = i;
            }
            int fragment = -1, incomplete = -1;
            var releases = new int[count];
            var centers = new int[count];
            float first = -1, last = -1;
            for (int k = 0; k < count; k++) {
                var line = staffs.get(k);
                float gap = line.gap();
                int attacks = 0;
                for (int i = 0; i < notes.size(); i++) {
                    var n = notes.get(i);
                    if (n.measureIndex() != m || n.staffIndex() != k) continue;
                    if (fragment < 0 && attacks == 2 && slots[k] < 0 && n.stemDirection() == 0
                            && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.staffCount() == count && !n.crossStaffBeam()
                            && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.tupletDivisor() == 1
                            && n.augmentationDots() == 0 && n.beamCount() == 2 && n.staffStep() >= 3 && n.staffStep() <= 5
                            && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.articulations() == 0
                            && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            && Math.abs(n.positionInMeasure()-anchor.positionInMeasure())*span < .55f*gap
                            && !clock.ownsNote(i)) {
                        fragment = i;
                        continue;
                    }
                    if (n.staffCount() != count || n.kind() != ScoreNoteEvent.Kind.PITCHED
                            || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.beamCount() != 0
                            || n.leadingRestBeats() != 0 || n.augmentationDots() != 0 || n.tiedFromPrevious()
                            || n.boundaryTies() != 0 || ScoreNoteTiming.grace(n) || clock.ownsNote(i)) continue measures;
                    if (++attacks == 1) {
                        if (first < 0) first = n.positionInMeasure();
                        if (n.unbeamedDurationBeats() != 2
                                || span * Math.abs(n.positionInMeasure() - first) > .6 * gap) continue measures;
                        if (n.followingRestBeats() != 0) {
                            // One part may have lost its attack before a verified
                            // closing quarter rest. Preserve that part untouched
                            // and require three others to close independently.
                            if (incomplete >= 0 || count < 4 || slots[k] < 0
                                    || rests.get(slots[k]).durationBeats() != 1
                                    || n.followingRestBeats() != 1) continue measures;
                            incomplete = k;
                        }
                    } else {
                        if (incomplete == k) continue measures;
                        if (last < 0) last = n.positionInMeasure();
                        if (n.unbeamedDurationBeats() != 1 || span * Math.abs(n.positionInMeasure() - last) > .6 * gap
                                || n.followingRestBeats() != 0 && (slots[k] < 0
                                || n.followingRestBeats() != rests.get(slots[k]).durationBeats())) continue measures;
                        releases[k] = i;
                    }
                }
                if (incomplete != k && (attacks != 2 || (last - first) * span < 1.5f * gap
                        || (anchor.positionInMeasure() - last) * span < 1.3f * gap)) continue measures;
                centers[k] = quarterAt(g, w, h, x, Math.round((line.top() + line.bottom()) / 2), gap);
                if (centers[k] < 0) continue measures;
            }
            if (fragment >= 0) drop.set(fragment);
            for (int k = 0; k < count; k++) {
                var line = staffs.get(k);
                if (k == incomplete) continue;
                notes.set(releases[k], notes.get(releases[k]).withFollowingRest(1));
                var mark = new ScoreRestEvent(m, (centers[k] - bar.left() * w) / span,
                        (line.top() + line.bottom()) / (2 * h), 3 * line.gap() / h, k, count, 1);
                if (slots[k] < 0) rests.add(mark);
                else rests.set(slots[k], mark);
            }
        }
        if (!drop.isEmpty()) {
            var keep = java.util.stream.IntStream.range(0,notes.size()).filter(i -> !drop.get(i)).boxed().toList();
            return page.withNotes(keep.stream().map(notes::get).toList(),keep).withRests(rests)
                    .withClockContextSource(clock.withoutUnownedNotes(drop).withRestCount(rests.size()));
        }
        return rests.equals(page.rests()) ? page : page.withNotes(notes,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList()).withRests(rests)
                .withClockContextSource(clock.withRestCount(rests.size()));
    }

    private static int quarterAt(byte[] g, int w, int h, int x, int y, float gap) {
        for (float scale = .78f; scale <= 1.05f; scale += .04f)
            for (int dy = -Math.round(.64f * gap); dy <= .64f * gap; dy++) {
                int found = find(g, w, h, x, y + dy, gap * scale);
                if (found >= 0) return found;
            }
        return -1;
    }

    static int find(byte[] g, int w, int h, int x, int y, float s) {
        if (x < 2*s || x + 2*s >= w || y < 2*s || y + 2*s >= h) return -1;
        for (int u = x - Math.round(.45f*s); u <= x + .45f*s; u++) {
            if (ink(g, w, u, y, s, -.1f, -1.63f) && ink(g, w, u, y, s, .13f, -1.31f)
                    && ink(g, w, u, y, s, .26f, -.74f) && ink(g, w, u, y, s, -.2f, -.36f)
                    && ink(g, w, u, y, s, .05f, .29f) && ink(g, w, u, y, s, -.51f, .56f)
                    && ink(g, w, u, y, s, -.32f,1.31f) && !ink(g, w, u, y, s, .38f,1.31f)
                    && !ink(g, w, u, y, s, -.51f, -1.31f) && !ink(g, w, u, y, s, .52f, -.34f)
                    && !ink(g, w, u, y, s, -.79f, -.34f)) return u;
        }
        return -1;
    }

    private static boolean ink(byte[] g, int w, int u, int v, float s, float dx, float dy) {
        return (g[(v + Math.round(s * dy)) * w + u + Math.round(s * dx)] & 255) < 155;
    }

    // Two quarter-note columns in triple meter leave one middle beat. Read
    // every printed hook before promoting a lone, short rest to that beat.
    private static ScorePageInterpretation middleQuarters(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int count = staffs.size();
        if (count < 4 || count > 8 || page.meterChanges().size() != 1 || page.rests().size() > 256
                || page.meterChanges().get(0).measureIndex() != 0 || page.meterChanges().get(0).numerator() != 3
                || page.meterChanges().get(0).denominator() != 4) return page;
        var clock = page.clockContextSource();
        List<ScoreNoteEvent> notes = null;
        var rests = new ArrayList<>(page.rests());
        // A missed rest in every part leaves no anchor. Use the midpoint
        // of the two attack columns only as a search window. Every staff
        // must still show the complete hook in the same printed column.
        if (page.measures().size() > 256) return page;
        anchors: for (int m = page.openingPickup() ? 1 : 0; m < page.measures().size(); m++) {
            int id = -1;
            for (int j = 0; j < page.rests().size(); j++) {
                if (page.rests().get(j).measureIndex() != m) continue;
                if (id != -1) continue anchors;
                id = j;
            }
            var bar = page.measures().get(m);
            float width = (bar.right()-bar.left())*w, gap = staffs.get(0).gap();
            float position;
            double duration = 0;
            int owner = -1;
            if (id >= 0) {
                var z = page.rests().get(id);
                owner = z.staffIndex();
                duration = z.durationBeats();
                position = z.positionInMeasure();
                if (z.staffCount() != count || duration >= 1 || z.kind() != ScoreRestEvent.Kind.LITERAL
                        || clock.ownsRest(id,m)) continue;
                gap = staffs.get(owner).gap();
                if (z.pageHeight()*h < 2.3f*gap) continue;
            } else {
                float min = 1, max = 0;
                for (var n : page.notes()) if (n.measureIndex() == m) {
                    min = Math.min(min, n.positionInMeasure());
                    max = Math.max(max, n.positionInMeasure());
                }
                if (min >= max) continue;
                position = (min + max) * .5f;
            }
            if (position < .33f || position > .61f || bar.cadenceQuarterBeats() != 0 || width < 7*gap) continue;
            int x = Math.round(bar.left()*w+position*width);
            int before = 0, after = 0;
            float first = 0, last = 0;
            var released = new ArrayList<Integer>();
            for (int i = 0; i < page.notes().size(); i++) {
                var n = page.notes().get(i);
                if (n.measureIndex() != m) continue;
                if (n.staffCount() != count || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.stemDirection() == 0
                        || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 || n.tupletDivisor() != 1
                        || n.augmentationDots() != 0 || n.tiedFromPrevious() || n.boundaryTies() != 0
                        || n.leadingRestBeats() != 0 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                        || (n.followingRestBeats() != 0 && n.followingRestBeats() != duration) || clock.ownsNote(i)) continue anchors;
                float dx = (n.positionInMeasure()-position)*width;
                if (Math.abs(dx) < 2*gap) continue anchors;
                if (dx < 0) {
                    if (before != 0 && Math.abs(first-dx) > .55f*gap) continue anchors;
                    if (before == 0) first = dx;
                    before |= 1 << n.staffIndex();
                    released.add(i);
                } else {
                    if (after != 0 && Math.abs(last-dx) > .55f*gap) continue anchors;
                    if (after == 0) last = dx;
                    after |= 1 << n.staffIndex();
                }
            }
            if (before != (1<<count)-1 || after != before || Math.abs(first+last) > gap) continue;
            int[] centers = new int[count];
            for (int k = 0; k < count; k++) {
                var line = staffs.get(k);
                if (line.index() != k || line.count() != count || !(line.gap() >= 10 && line.gap() <= 28))
                    continue anchors;
                int y = Math.round((line.top()+line.bottom())*.5f);
                centers[k] = quarterAt(g,w,h,x,y,line.gap());
                if (id < 0) {
                    int shift = Math.round(.25f*gap);
                    if (centers[k] < 0) centers[k] = quarterAt(g,w,h,x+shift,y,line.gap());
                    if (centers[k] < 0) centers[k] = quarterAt(g,w,h,x-shift,y,line.gap());
                    if (Math.abs(centers[k]-centers[0]) > .35f*gap) continue anchors;
                }
                if (centers[k] < 0) continue anchors;
            }
            if (notes == null) notes = new ArrayList<>(page.notes());
            for (int i : released) notes.set(i,notes.get(i).withFollowingRest(1));
            for (int k = 0; k < count; k++) {
                var line = staffs.get(k);
                var mark = new ScoreRestEvent(m,(centers[k]-w*bar.left())/width,(line.top()+line.bottom())/(2*h),
                        3*line.gap()/h,k,count,1);
                if (k == owner) rests.set(id,mark);
                else rests.add(mark);
            }
        }
        return notes == null ? page : page.withNotes(notes,
                java.util.stream.IntStream.range(0,notes.size()).boxed().toList()).withRests(rests)
                .withClockContextSource(clock.withRestCount(rests.size()));
    }
    // A stemless cluster with several apparent flags can be the round tip
    // of a rest in the other voice. Compare the entire tail and bowl with
    // an independently recognized rest beneath another simultaneous chord.
    private static ScorePageInterpretation lowerHook(ScorePageInterpretation page, byte[] g,
            int w, int h, float gap) {
        if (!(gap >= 12 && gap <= 30) || page.rests().size() > 256 || page.rests().isEmpty()) return page;
        var notes = page.notes();
        var clock = page.clockContextSource();
        for (int i=0; i<notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount()!=2 || n.staffIndex()!=1 || n.beamCount()<3 || n.stemDirection()!=0
                    || n.staffStep()<0 || n.staffStep()>6 || n.tupletDivisor()!=1 || n.augmentationDots()!=0
                    || n.tiedFromPrevious() || n.boundaryTies()!=0 || n.articulations()!=0 || n.crossStaffBeam()
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.octaveShift()!=0
                    || n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                    || n.measureIndex()<0 || n.measureIndex()>=page.measures().size() || clock.ownsNote(i)) continue;
            var bar=page.measures().get(n.measureIndex());
            float span=(bar.right()-bar.left())*w;
            int x=Math.round(bar.left()*w+span*n.positionInMeasure()), y=Math.round(n.pageY()*h);
            if (!restTail(g,w,h,x,y,gap) || !above(notes,n.measureIndex(),n.positionInMeasure(),span,gap)
                    || page.rests().stream().anyMatch(r -> r.measureIndex()==n.measureIndex() && r.staffIndex()==1
                        && Math.abs(r.positionInMeasure()-n.positionInMeasure())*span<gap)) continue;
            for (var r:page.rests()) {
                if (r.measureIndex()==n.measureIndex() || r.measureIndex()<0 || r.measureIndex()>=page.measures().size()
                        || r.staffIndex()!=1 || r.staffCount()!=2 || r.durationBeats()!=.5 || r.isFullMeasure()
                        || Math.abs(r.positionInMeasure()-n.positionInMeasure())>.05f
                        || Math.abs(r.pageY()*h-y)>1.2f*gap || Math.abs(r.pageHeight()*h-2*gap)>.23f*gap) continue;
                var other=page.measures().get(r.measureIndex());
                float extent=(other.right()-other.left())*w;
                int u=Math.round(other.left()*w+extent*r.positionInMeasure());
                int v=Math.round(r.pageY()*h);
                if (!sameHook(g,w,h,x,y,u,v,gap)
                        || !above(notes,r.measureIndex(),r.positionInMeasure(),extent,gap)) continue;
                var keep=new ArrayList<Integer>();
                for(int j=0;j<notes.size();j++) if (j!=i) keep.add(j);
                var drop=new java.util.BitSet();
                drop.set(i);
                var rests=new ArrayList<>(page.rests());
                rests.add(new ScoreRestEvent(n.measureIndex(),n.positionInMeasure()-.2f*gap/span,
                        (y+.65f*gap)/h,r.pageHeight(),1,2,.5));
                return page.withNotes(keep.stream().map(notes::get).toList(),keep).withRests(rests)
                        .withClockContextSource(clock.withoutUnownedNotes(drop).withRestCount(rests.size()));
            }
        }
        return page;
    }

    private static boolean above(List<ScoreNoteEvent> notes,int m,float pos,float span,float gap) {
        if (span<6*gap || pos*span<gap) return false;
        int count=0;
        for (var n:notes) if (n.staffIndex()==1 && n.measureIndex()==m && n.staffCount()==2
                && Math.abs(n.positionInMeasure()-pos)*span<.5f*gap && n.stemDirection()==1
                && n.beamCount()==0 && !ScoreNoteTiming.grace(n)) count++;
        return count>=2;
    }

    static boolean restTail(byte[] g,int w,int h,int x,int y,float gap) {
        if (!(gap >= 12 && gap <= 30) || x<gap || x+gap>=w || y<gap || y+2*gap>=h) return false;
        int stem=0, clear=0;
        for (int j=0; j<10; j++) {
            float dy=.62f+.1f*j;
            int u=x+Math.round((-.68f+.11f*dy)*gap), v=y+Math.round(dy*gap);
            int p=v*w+u;
            if ((g[p]&255)<155 || (g[p+1]&255)<155 || (g[p-1]&255)<155) stem++;
            if ((g[v*w+x]&255)>175) clear++;
        }
        return stem>=9 && clear>=9;
    }

    static boolean sameHook(byte[] g,int w,int h,int x,int y,int u,int v,float gap) {
        if (!restTail(g,w,h,x,y,gap) || u<2*gap || u+2*gap>=w || v<2*gap || v+2*gap>=h) return false;
        for (int dx=-2;dx<=2;dx++) for (int dy=-2;dy<=2;dy++) {
            int cx=u+Math.round(.2f*gap)+dx, cy=v-Math.round(.65f*gap)+dy;
            if (!restTail(g,w,h,cx,cy,gap)) continue;
            int total=0, common=0;
            for (int j=-4;j<=17;j++) {
                int row=Math.round(.1f*j*gap);
                for(int k=-9;k<=5;k++) {
                    int col=Math.round(.1f*k*gap);
                    boolean a=(g[(y+row)*w+x+col]&255)<160;
                    boolean b=(g[(cy+row)*w+cx+col]&255)<160;
                    if (a) total++;
                    if (b) total++;
                    if (a && b) common++;
                }
            }
            if (total>0 && 2*common>=.80f*total) return true;
        }
        return false;
    }

    // Short engraved quarter rests can have opposing curls on either
    // side of a rule. Check for both curls and the narrow waist, then
    // require a simultaneous moving lower voice and a released upper note.
    private static ScorePageInterpretation crossedHook(ScorePageInterpretation page,
            byte[] g, int w, int h, float gap) {
        if (!(gap>=12 && gap<=28)) return page;
        var notes=page.notes();
        var clock=page.clockContextSource();
        for (int i=0; i<notes.size(); i++) {
            var n=notes.get(i);
            if (n.staffIndex()!=0 || n.staffCount()!=2 || n.stemDirection()!=0 || n.beamCount()!=2
                    || n.tupletDivisor()!=1 || n.augmentationDots()!=0 || n.tiedFromPrevious()
                    || n.boundaryTies()!=0 || n.articulations()!=0 || n.crossStaffBeam()
                    || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || n.kind()!=ScoreNoteEvent.Kind.PITCHED
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.octaveShift()!=0
                    || n.measureIndex()<0 || n.measureIndex()>=page.measures().size() || clock.ownsNote(i)) continue;
            var bar=page.measures().get(n.measureIndex());
            float span=(bar.right()-bar.left())*w;
            int x=Math.round(bar.left()*w+span*n.positionInMeasure()), y=Math.round(n.pageY()*h);
            if (span<8*gap || !crossed(g,w,h,x,y,gap)) continue;
            boolean lower=false, upper=false, conflict=false;
            for (var p:notes) {
                if (p==n || p.measureIndex()!=n.measureIndex() || p.staffIndex()!=0) continue;
                float dx=(n.positionInMeasure()-p.positionInMeasure())*span/gap;
                if (Math.abs(dx)<.8f) {
                    if (p.staffStep()<n.staffStep()-4 && p.stemDirection()==-1 && p.beamCount()>=1)
                        lower=true;
                    else conflict=true;
                }
                if (dx>2 && p.stemDirection()==1 && p.unbeamedDurationBeats()==1 && p.beamCount()==0)
                    upper=true;
            }
            if (!lower || !upper || conflict || page.rests().stream().anyMatch(r -> r.staffIndex()==0
                    && r.measureIndex()==n.measureIndex()
                    && Math.abs(r.positionInMeasure()-n.positionInMeasure())*span<gap)) continue;
            var keep=new ArrayList<Integer>();
            for (int j=0; j<notes.size(); j++) if (j!=i) keep.add(j);
            var rests=new ArrayList<>(page.rests());
            rests.add(new ScoreRestEvent(n.measureIndex(),n.positionInMeasure(),
                    (y+.3f*gap)/h,1.5f*gap/h,0,2,1));
            var drop=new java.util.BitSet();
            drop.set(i);
            return page.withNotes(keep.stream().map(notes::get).toList(),keep).withRests(rests)
                    .withClockContextSource(clock.withoutUnownedNotes(drop).withRestCount(rests.size()));
        }
        return page;
    }

    static boolean crossed(byte[] g,int w,int h,int x,int y,float gap) {
        if (x<2*gap || x+2*gap>=w || y<2*gap || y+2*gap>=h) return false;
        // In the upper curl the right lobe is heavy. The lower curl is
        // displaced to the left. Neither continues as a vertical shaft.
        for (int i=-1; i<=1; i+=2) {
            int row=Math.round(y+(i<0 ? -.85f : 1.24f)*gap)*w+x;
            for (int j=-Math.round(gap); j<=gap; j++) if ((g[row+j]&255)<155) return false;
        }
        int[] left=new int[5], right=new int[5];
        float[] rows={-.23f,.04f,.31f,.77f,.94f};
        int radius=Math.round(1.25f*gap);
        for (int i=0;i<rows.length;i++) {
            int at=Math.round(y+rows[i]*gap)*w+x;
            left[i]=radius; right[i]=-radius;
            for (int j=-radius; j<=radius; j++) if ((g[at+j]&255)<160) {
                left[i]=Math.min(left[i],j);
                right[i]=j;
            }
            if (right[i]-left[i]<.14f*gap || left[i]<=-radius || right[i]>=radius) return false;
        }
        if (right[1]-left[1]<.8f*gap || right[3]-left[3]<.8f*gap
                || right[2]-left[2]>.42f*gap || left[0]-left[1]<.33f*gap
                || right[3]-right[4]<.33f*gap || left[0]-left[4]<.42f*gap
                || right[0]-right[4]<.42f*gap) return false;
        int rule=0;
        for (int j=-radius;j<=radius;j++) {
            int p=Math.round(y+.56f*gap)*w+x+j;
            if ((g[p-w]&255)<160 || (g[p]&255)<160 || (g[p+w]&255)<160) rule++;
        }
        return rule>2.3f*gap;
    }

    // A small label island in the upper bend of a printed quarter rest is not
    // an attack when the same glyph appears in a second staff at this column.
    static boolean embeddedQuarter(byte[] labels, byte[] gray, int w, int h, int area, float cx, float cy,
            List<PlayingTechniqueDetector.Staff> rows) {
        if (rows.size() < 3 || rows.size() > 8 || gray == null || labels == null || gray.length != (long)w*h
                || labels.length != gray.length || area <= 0) return false;
        int x = Math.round(cx), y = Math.round(cy);
        for (var staff : rows) {
            float gap = staff.gap();
            int r = Math.round(gap), middle = Math.round((staff.top()+staff.bottom())*.5f);
            if (staff.count() != rows.size() || r < 10 || r > 25 || area > .22f*gap*gap
                    || middle-y < .2f*gap || middle-y > gap
                    || x < 2*r || x+2*r >= w || y < 2*r || y+2*r >= h) continue;
            int symbol = 0, heads = 0;
            for (int j=y-r; j<=y+r; j++) for (int i=x-r; i<=x+r; i++) {
                byte label = labels[j*w+i];
                if (label == OmrMeasurePostProcessor.SYMBOL) symbol++;
                if (label == OmrMeasurePostProcessor.NOTEHEAD) heads++;
            }
            if (symbol < .65f*gap*gap || heads > .25f*gap*gap
                    || !clearEnds(gray,w,h,x,middle,r)
                    || quarterAt(gray,w,h,x,middle,gap) < 0) continue;
            for (var peer : rows) {
                if (peer.index() == staff.index() || Math.abs(peer.gap()-gap) > .1f*gap) continue;
                int v = Math.round((peer.top()+peer.bottom())*.5f);
                if (restCopy(gray,w,h,x,middle,x,v,r)) return true;
            }
        }
        return false;
    }

    // A stem, a tall digit or a barline continues beyond either tip.
    private static boolean clearEnds(byte[] gray, int w, int h, int x, int middle, int r) {
        if (middle < 3*r || middle + 3*r >= h) return false;
        int radius = Math.round(.7f*r);
        for (int side = -1; side <= 1; side += 2) {
            int run = 0;
            for (int j = Math.round(1.35f*r); j <= 2*r; j++) {
                int p = (middle + side*j)*w + x, i = -radius;
                while (i <= radius && (gray[p+i]&255) >= 165) i++;
                run = i > radius ? run+1 : 0;
                if (run >= 2) break;
            }
            if (run < 2) return false;
        }
        return true;
    }
}
