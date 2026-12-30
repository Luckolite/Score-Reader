// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

/** Check thick, partly merged double beams against the complete row of attacks. */
final class EnsembleBeamThickness {
    private EnsembleBeamThickness() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() < 3 || staffs.size() > 8 || notes.size() > 1024 || page.meterChanges().isEmpty()
                || g == null || g.length != (long) w * h) return page;
        var rows = new TreeMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == staffs.size())
                rows.computeIfAbsent(n.measureIndex()*8+n.staffIndex(), unused -> new ArrayList<>()).add(i);
        }
        var removed = new BitSet();
        var corrected = new BitSet();
        for (var row : rows.values()) {
            if (row.size() < 4 || row.size() > 17) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var first = notes.get(row.get(0));
            int m = first.measureIndex();
            var bar = page.measures().get(m);
            float s = staffs.get(first.staffIndex()).gap(), width = (bar.right() - bar.left()) * w;
            if (!(s >= 11 && s <= 30) || bar.cadenceQuarterBeats() != 0
                    || page.rests().stream().anyMatch(r -> r.measureIndex() == m
                        && r.staffIndex() == first.staffIndex())) continue;
            int units = 0;
            for (var change : page.meterChanges())
                if (change.measureIndex() <= m) units = Math.round(4 * change.quarterBeats());
            if (units < 8 || units > 16) continue;
            int sum = 0, ghost = -1;
            boolean valid = true;
            for (int i : row) {
                var p = notes.get(i);
                if (p.beamCount() < 1 || p.beamCount() > 2 || p.augmentationDots() != 0
                        || p.tupletDivisor() != 1 || p.followingRestBeats() != 0 || p.leadingRestBeats() != 0
                        || p.crossStaffBeam() || p.kind() != ScoreNoteEvent.Kind.PITCHED
                        || p.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(p)) {
                    valid = false;
                    break;
                }
                if (p.stemDirection() == 0) {
                    if (ghost >= 0 || p.tiedFromPrevious() || p.boundaryTies() != 0
                            || p.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            || p.articulations() != 0 || page.clockContextSource().ownsNote(i)) valid = false;
                    ghost = i;
                }
                sum += 3 - p.beamCount();
            }
            // A patch inside a thick beam can read as either an eighth or
            // a sixteenth. The rest of the line must close without it.
            int excess = ghost < 0 ? 1 : 3 - notes.get(ghost).beamCount();
            if (!valid || sum != units + excess) continue;
            // Either one head is inside the beam or one shared beam was overlooked.
            // Require a single melody after excluding the possible alias.
            int prev = -1;
            for (int index : row) {
                if (index == ghost) continue;
                if (prev >= 0 && (notes.get(index).positionInMeasure() - notes.get(prev).positionInMeasure())
                        * width < .9f * s) valid = false;
                prev = index;
            }
            if (!valid) continue;
            if (ghost >= 0) {
                var p = notes.get(ghost);
                if (p.beamCount() == 1 && page.beamSource().noteOrigins().get(ghost).isPresent()) {
                    var owner = page.beamSource().noteOrigins().get(ghost).get();
                    var source = page.beamSource();
                    if (source.detachedColumns().stream().anyMatch(c -> c.members().contains(owner))
                            || source.groups().stream().anyMatch(group ->
                                    group.columns().stream().anyMatch(c -> c.members().contains(owner)))) continue;
                }
                row.remove(Integer.valueOf(ghost));
                for (int j = 0; j+1 < row.size(); j++) {
                    var a = notes.get(row.get(j));
                    var b = notes.get(row.get(j+1));
                    if (a.beamCount() != 2 || b.beamCount() != 2 || a.stemDirection() != b.stemDirection()
                            || Math.abs(p.positionInMeasure()-a.positionInMeasure())*width > .24f*s
                            || (p.staffStep()-a.staffStep())*a.stemDirection() != 7) continue;
                    float distance = (a.pageY()-p.pageY())*h*a.stemDirection()/s;
                    if (distance < 3 || distance > 4) continue;
                    int x = Math.round(bar.left()*w+a.positionInMeasure()*width);
                    int end = Math.round(bar.left()*w+b.positionInMeasure()*width);
                    if (doubleBeam(g, w, h, x, end, Math.round(a.pageY()*h), s, a.stemDirection())) removed.set(ghost);
                }
            } else {
                for (int j = 1; j+1 < row.size(); j++) {
                    var a = notes.get(row.get(j-1));
                    var b = notes.get(row.get(j));
                    var c = notes.get(row.get(j+1));
                    if (a.beamCount() != 2 || b.beamCount() != 1 || c.beamCount() != 1
                            || a.stemDirection() != b.stemDirection() || b.stemDirection() != c.stemDirection()
                            || a.staffStep() != b.staffStep() || page.clockContextSource().ownsNote(row.get(j))) continue;
                    int x = Math.round(bar.left()*w+a.positionInMeasure()*width);
                    int mid = Math.round(bar.left()*w+b.positionInMeasure()*width);
                    int end = Math.round(bar.left()*w+c.positionInMeasure()*width);
                    int y = Math.round(b.pageY()*h);
                    if (Math.abs((mid-x)-(end-mid)) > .4f*s) continue;
                    if (doubleBeam(g, w, h, x, mid, y, s, b.stemDirection())
                            && !doubleBeam(g, w, h, mid, end, y, s, b.stemDirection())) {
                        corrected.set(row.get(j));
                        break;
                    }
                }
            }
        }
        if (removed.isEmpty() && corrected.isEmpty()) return parallelDurations(page, rows, g, w, h, staffs);
        var fixed = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (!removed.get(i)) {
            var n = notes.get(i);
            fixed.add(corrected.get(i) ? n.withBeamCount(2) : n);
            owners.add(i);
        }
        return page.withNotes(fixed, owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(removed));
    }

    // A single broken shaft or missing dot may shorten an otherwise identical
    // row. Require full-bar agreement from two independent parts and local ink.
    private static ScorePageInterpretation parallelDurations(ScorePageInterpretation page,
            TreeMap<Integer, List<Integer>> rows, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        ArrayList<ScoreNoteEvent> fixed = null;
        for (var row : rows.values()) {
            if (row.size() < 3 || row.size() > 12) continue;
            var first = notes.get(row.get(0));
            int m = first.measureIndex();
            if (m < 0 || m >= page.measures().size()) continue;
            var bar = page.measures().get(m);
            float gap = staffs.get(first.staffIndex()).gap(), span = (bar.right()-bar.left())*w;
            if (!(gap >= 10 && gap <= 30) || bar.cadenceQuarterBeats() != 0) continue;
            double meter = 0;
            for (var change : page.meterChanges())
                if (change.measureIndex() <= m) meter = change.quarterBeats();
            if (meter < 2 || meter > 6 || rowBeats(page,row,span,gap) != meter-.5) continue;
            int support = 0, target = -1;
            for (int staff = 0; staff < staffs.size(); staff++) {
                if (staff == first.staffIndex()) continue;
                var other = rows.get(m*8 + staff);
                if (other == null || other.size() != row.size() || rowBeats(page,other,span,gap) != meter)
                    continue;
                int diff = -1;
                for (int j = 0; j < row.size(); j++) {
                    var a = notes.get(row.get(j));
                    var b = notes.get(other.get(j));
                    if (Math.abs(a.positionInMeasure()-b.positionInMeasure())*span > gap*.48f) {
                        diff = -1;
                        break;
                    }
                    if (ScoreNoteTiming.writtenDurationBeats(a) == ScoreNoteTiming.writtenDurationBeats(b)) continue;
                    if (diff >= 0 || a.augmentationDots() != 0 || b.beamCount() != 0 || b.unbeamedDurationBeats() != 1
                            || !(a.beamCount() == 1 && b.augmentationDots() == 0
                            || a.beamCount() == 0 && a.unbeamedDurationBeats() == 1 && b.augmentationDots() == 1)) {
                        diff = -1;
                        break;
                    }
                    diff = row.get(j);
                }
                if (diff < 0) continue;
                if (target >= 0 && target != diff) {
                    support = 0;
                    break;
                }
                support++;
                target = diff;
            }
            if (support < 2 || page.clockContextSource().ownsNote(target)) continue;
            var n = notes.get(target);
            int x = Math.round(bar.left()*w+n.positionInMeasure()*span), y = Math.round(n.pageY()*h);
            boolean dot = n.beamCount() == 0;
            if (dot ? !raisedDot(g,w,h,x,y,gap) : n.stemDirection() == 1
                    ? !bareUpstem(g,w,h,x,y,gap) : n.stemDirection() != -1 || !bareStem(g,w,h,x,y,gap)) continue;
            if (fixed == null) fixed = new ArrayList<>(notes);
            fixed.set(target, n.withBeamDotsAndStem(0, dot ? 1 : 0, n.stemDirection(), 1));
        }
        return fixed == null ? page : page.withNotes(fixed, java.util.stream.IntStream.range(0,notes.size())
                .boxed().toList()).withClockContextSource(page.clockContextSource());
    }

    private static double rowBeats(ScorePageInterpretation page, List<Integer> row, float span, float gap) {
        var first = page.notes().get(row.get(0));
        for (var r : page.rests())
            if (r.measureIndex() == first.measureIndex() && r.staffIndex() == first.staffIndex()) return -1;
        float last = -1;
        double total = 0;
        for (int i : row) {
            var n = page.notes().get(i);
            if (n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || (n.positionInMeasure()-last)*span < gap) return -1;
            last = n.positionInMeasure();
            total += ScoreNoteTiming.writtenDurationBeats(n);
        }
        return total;
    }

    // A rising slur may brush the middle of an upstem. A flag starts at its tip.
    // Follow the shaft from the head and require a bare, narrow upper segment.
    static boolean bareUpstem(byte[] ink, int w, int h, int x, int y, float gap) {
        if (x < gap || x+2*gap >= w || y < 5*gap || y >= h) return false;
        int reach = 0;
        for (int j = Math.round(.6f*gap); j <= 4.5f*gap; j++) {
            int row = (y-j)*w+x;
            int hits = 0;
            for (int dx = Math.round(.3f*gap); dx <= .84f*gap; dx++)
                if ((ink[row+dx]&255) < 160) hits++;
            if (hits == 0) break;
            reach = j;
        }
        if (reach < 3.25f*gap || reach >= 4.4f*gap) return false;
        int thin = 0;
        for (int j = reach; j >= reach-.78f*gap; j--) {
            int row = (y-j)*w+x;
            if ((ink[row-Math.round(gap)]&255)<160 && (ink[row+Math.round(1.7f*gap)]&255)<160) continue;
            int hits = 0;
            for (int dx = 0; dx <= 1.55f*gap; dx++) if ((ink[row+dx]&255) < 160) hits++;
            if (hits > .29f*gap) return false;
            thin++;
        }
        return thin >= .45f*gap;
    }

    static boolean bareStem(byte[] ink, int w, int h, int x, int y, float gap) {
        if (x < 2*gap || x+2*gap >= w || y < 0 || y+5*gap >= h) return false;
        int stem = 0, side = 0;
        for (int j = Math.round(gap*1.4f); j <= gap*4; j++) {
            int row = (y+j)*w+x;
            if ((ink[row-Math.round(gap)]&255)<160 && (ink[row+Math.round(gap)]&255)<160) continue;
            int left = 0, right = 0;
            for (int dx = -Math.round(gap*.8f); dx <= -.3f*gap; dx++) if ((ink[row+dx]&255)<160) left++;
            for (int dx = 0; dx <= gap; dx++) if ((ink[row+dx]&255)<160) right++;
            if (left > 0 && left <= .32f*gap) stem++;
            if (right > 0) side++;
        }
        return stem >= .95f*gap && side <= .15f*gap;
    }

    static boolean raisedDot(byte[] ink, int w, int h, int x, int y, float gap) {
        if (x < 0 || x+2*gap >= w || y < gap || y >= h) return false;
        int rows = 0, area = 0;
        for (int j = -Math.round(.78f*gap); j <= -.23f*gap; j++) {
            int dark = 0;
            for (int i = Math.round(.92f*gap); i <= 1.65f*gap; i++)
                if ((ink[(y+j)*w+x+i]&255)<160) dark++;
            if (dark > .55f*gap) return false;
            if (dark > 0) rows++;
            area += dark;
        }
        return rows >= .24f*gap && rows <= .5f*gap && area >= .06f*gap*gap;
    }

    private static boolean shaft(byte[] g, int w, int x, int y, float gap, int dir) {
        for (int offset = Math.round(.32f * gap); offset <= .75f * gap; offset++) {
            int ink = 0;
            for (int j = 6; j <= 25; j++) {
                int p = (y - dir * Math.round(j * .1f * gap)) * w + x + dir * offset;
                if ((g[p] & 255) < 155 || (g[p+1] & 255) < 155) ink++;
            }
            if (ink >= 17) return true;
        }
        return false;
    }

    static boolean doubleBeam(byte[] g, int w, int h, int x, int end, int y, float gap, int dir) {
        if (x < gap || end + gap >= w || y < 6*gap || y + 6*gap >= h
                || end-x < 1.4f*gap || end-x > 3.4f*gap) return false;
        if (!shaft(g, w, x, y, gap, dir) || !shaft(g, w, end, y, gap, dir)) return false;
        int radius = Math.round(.76f*gap);
        for (int i = 1; i <= 5; i++) {
            int u = Math.round(x + i*(end-x)/6f + dir*.52f*gap);
            boolean covered = false;
            for (int j = 28; j <= 43; j++) {
                int v = y - dir*Math.round(.1f*j*gap);
                int hits = 0;
                for (int k = -radius; k <= radius; k++) if ((g[(v+k)*w+u] & 255) < 155) hits++;
                if (hits >= 2*radius - 1) { covered = true; break; }
            }
            if (!covered) return false;
        }
        return true;
    }

    static ScorePageInterpretation singleBridges(ScorePageInterpretation page, byte[] g, byte[] raw, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs == null || staffs.size() < 3 || staffs.size() > 8 || page.notes().size() > 1024
                || page.meterChanges().size() != 1 || g == null || g.length != (long) w*h || raw == null || raw.length != g.length) return page;
        var meter = page.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.numerator() != 3 || meter.denominator() != 8) return page;
        var notes = page.notes();
        var rows = new TreeMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size()) return page;
            if (!ScoreNoteTiming.grace(n))
                rows.computeIfAbsent(n.measureIndex()*8 + n.staffIndex(), unused -> new ArrayList<>()).add(i);
        }
        for (var r : page.rests()) rows.remove(r.measureIndex()*8 + r.staffIndex());
        var claimed = new BitSet();
        var links = page.beamSource().resolve();
        for (var group : links.groups()) for (var col : group.columns()) for (int i : col.owners()) claimed.set(i);
        for (var col : links.detachedColumns()) for (int i : col.owners()) claimed.set(i);
        ArrayList<ScoreNoteEvent> fixed = null;
        outer: for (var row : rows.values()) {
            if (row.size() != 3) continue;
            var a = notes.get(row.get(0));
            int m = a.measureIndex(), dir = a.stemDirection();
            if (m == 0 && page.openingPickup() || m < 0 || m >= page.measures().size() || Math.abs(dir) != 1) continue;
            var bar = page.measures().get(m);
            if (bar.cadenceQuarterBeats() != 0) continue;
            float gap = staffs.get(a.staffIndex()).gap();
            if (!(gap >= 12 && gap <= 28)) continue;
            int[] x = new int[3], y = new int[3];
            boolean extra = false;
            for (int k = 0; k < 3; k++) {
                int i = row.get(k);
                var n = notes.get(i);
                if (claimed.get(i) || page.clockContextSource().ownsNote(i) || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.stemDirection() != dir || n.beamCount() < 1 || n.beamCount() > 3
                        || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.tupletDivisor() != 1
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.crossStaffBeam() || n.augmentationDots() != 0
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) continue outer;
                x[k] = Math.round((bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * w);
                y[k] = Math.round(n.pageY()*h);
                extra |= n.beamCount() > 1;
            }
            if (!extra || !singleRail(g,w,h,x,y,gap,dir) || raw != g && !singleRail(raw,w,h,x,y,gap,dir)) continue;
            if (fixed == null) fixed = new ArrayList<>(notes);
            for (int i : row) fixed.set(i, notes.get(i).withBeamCount(1));
        }
        return fixed == null ? page : page.withNotes(fixed, java.util.stream.IntStream.range(0,notes.size()).boxed().toList());
    }

    // Read the thickness between stems. A second substantial band, a broken
    // primary beam or a wide merged pair vetoes the entire change.
    private static boolean singleRail(byte[] g, int w, int h, int[] x, int[] y, float gap, int dir) {
        if (Math.abs(2*x[1] - x[0] - x[2]) > .45f*gap) return false;
        int near = y[0];
        for (int k=0; k<3; k++) {
            if (x[k] < gap || x[k] + gap >= w || y[k] < gap || y[k] + gap >= h
                    || y[k]-dir*5*gap < 0 || y[k]-dir*5*gap >= h
                    || k>0 && (x[k]-x[k-1] < 2*gap || x[k]-x[k-1] > 3.6f*gap)
                    || !shaft(g,w,x[k],y[k],gap,dir)) return false;
            if (dir*y[k] < dir*near) near = y[k];
        }
        int thin = 0;
        float prior = -1;
        for (int k=0; k<2; k++) for (int j=1; j<=5; j++) {
            int u = Math.round(x[k] + (x[k+1]-x[k])*j/6f + dir*.59f*gap);
            int run = 0, thickness = 0;
            float center = -1;
            for (int r=Math.round(.95f*gap); r<=4.9f*gap; r++) {
                if ((g[(near-dir*r)*w+u]&255) < 158) {
                    run++;
                    continue;
                }
                if (run > .435f*gap) {
                    if (thickness > 0 || run > 1.4f*gap) return false;
                    thickness = run;
                    center = r-run*.5f;
                }
                run=0;
            }
            if (run > .435f*gap || thickness < .54f*gap || center < 2.5f*gap || center > 4.5f*gap
                    || prior > 0 && Math.abs(center-prior) > .48f*gap) return false;
            if (thickness < 1.02f*gap) thin++;
            prior = center;
        }
        return thin >= 7;
    }

    // A rule may absorb the lower part of a filled head's mask. Only
    // propose a new center for a dense, contiguous body on both planes.
    static int bodyBelowCap(byte[] gray, byte[] raw, int w, int h, int x, int y, float gap) {
        if (gray == null || raw == null || gray == raw || !(gap >= 9 && gap <= 36)
                || gray.length != (long) w * h || raw.length != gray.length
                || x < gap || x + gap >= w || y < gap || y + gap * 1.3f >= h) return -1;
        int left = x - Math.round(.55f * gap), right = x + Math.round(.55f * gap);
        int first = -1, last = -1;
        for (int row = y - Math.round(.7f * gap); row <= y + Math.round(1.1f * gap); row++) {
            int ink = 0;
            for (int i = row * w + left; i <= row * w + right; i++)
                if ((raw[i] & 255) < 120 && (gray[i] & 255) < 145) ink++;
            if (ink < gap * .53f) continue;
            if (first < 0) first = row;
            else if (last + 1 != row) return -1;
            last = row;
        }
        int center = (first + last + 1) / 2;
        if (first < 0 || last - first + 1 < gap * .65f || last - first + 1 > gap * 1.15f
                || center - y < gap * .18f || center - y > gap * .47f) return -1;
        int r = Math.round(gap * .15f);
        for (int row = center - r; row <= center + r; row++)
            for (int col = x - r; col <= x + r; col++)
                if ((raw[row * w + col] & 255) >= 140 || (gray[row * w + col] & 255) >= 155) return -1;
        return center;
    }

    /** A primary continues across three shafts while the secondary starts on
     * the middle shaft. Trace each connection even when stems incline. */
    static boolean mixedEnding(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int ax, int ay, int bx, int by, int cx, int cy, float g) {
        return readEnding(labels,gray,raw,w,h,ax,ay,bx,by,cx,cy,g,false);
    }

    // A low-confidence terminal mask must have three independent filled
    // bodies. Bound the scan to the immediate stems so other rows of ink
    // below the occupied beam cannot be interpreted as a third rail.
    static boolean compactEnding(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int ax, int ay, int bx, int by, int cx, int cy, float g) {
        return readEnding(labels,gray,raw,w,h,ax,ay,bx,by,cx,cy,g,true);
    }

    private static boolean readEnding(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int ax, int ay, int bx, int by, int cx, int cy, float g, boolean compact) {
        if (labels == null || gray == null || raw == null || gray == raw || labels.length != (long) w * h
                || gray.length != labels.length || raw.length != labels.length || !(g >= 9 && g <= 36)
                || ax < 1.5f * g || cx + 1.5f * g >= w || Math.min(ay, Math.min(by, cy)) < 0
                || Math.max(ay, Math.max(by, cy)) + 5 * g >= h
                || bx - ax < 1.65f * g || bx - ax > 4 * g || cx - bx < 1.65f * g || cx - bx > 4 * g
                || Math.abs(by - ay) > 1.2f * g || Math.abs(cy - by) > 1.2f * g) return false;
        int radius = Math.round(.7f * g);
        int reach = Math.round((compact ? 1f : 1.12f) * g);
        if (compact && (Math.min(ay,Math.min(by,cy)) < g
                || !filledEnd(gray,raw,w,ax,ay,g) || !filledEnd(gray,raw,w,bx,by,g)
                || !filledEnd(gray,raw,w,cx,cy,g))) return false;
        float depth = (compact ? 3.95f : 4.8f)*g;

        var incoming = corridor(labels, gray, raw, w, ax + radius, bx - radius, (ay + by) / 2, g, false, depth);
        if (incoming == null) return false;
        var closing = corridor(labels, gray, raw, w, bx + radius, cx - radius, (by + cy) / 2, g, true, depth);
        if (closing == null || Math.abs(incoming.end.lower - closing.start.lower) > .55f * g) return false;
        // The first shaft can start a group or continue a single rail.
        // A second rail entering it or a branch leaving the last vetoes the repair.
        Section prior = null;
        var tail = new Section(0, closing.end.lower);
        for (int dx = radius; dx <= reach; dx++) {
            Section left = railSection(labels, gray, raw, w, ax - dx, ay, g, depth);
            if (left == null || left.upper != 0
                    || prior != null && Math.abs(left.lower - prior.lower) > .22f * g
                    || left != EMPTY && Math.abs(incoming.start.lower - left.lower) > .65f * g
                    || railSection(labels, gray, raw, w, cx + dx, cy, g, depth) != EMPTY
                    || competingStroke(labels, raw, w, ax - dx, ay, g, incoming.start, depth)
                    || competingStroke(labels, raw, w, cx + dx, cy, g, tail, depth)) return false;
            prior = left;
        }
        return joins(labels, gray, raw, w, ax, ay, g, EMPTY, incoming.start)
                && joins(labels, gray, raw, w, bx, by, g, incoming.end, closing.start)
                && joins(labels, gray, raw, w, cx, cy, g, closing.end, EMPTY, false, compact);
    }

    private record Section(int upper, int lower) {}
    private record Span(Section start, Section end) {}
    private static final Section EMPTY = new Section(0, 0);

    private static Span corridor(byte[] labels, byte[] gray, byte[] raw, int w,
            int start, int end, int y, float g, boolean pair, float depth) {
        Section first = null, previous = null;
        for (int x = start; x <= end; x++) {
            Section cut = railSection(labels, gray, raw, w, x, y, g, depth);
            if (cut == null || cut == EMPTY || (cut.upper != 0) != pair
                    || previous != null && (Math.abs(cut.lower - previous.lower) > .22f * g
                            || Math.abs(cut.upper - previous.upper) > .22f * g)) return null;
            if (competingStroke(labels, raw, w, x, y, g, cut, depth)) return null;
            if (first == null) first = cut;
            previous = cut;
        }
        return first == null ? null : new Span(first, previous);
    }

    private static boolean competingStroke(byte[] labels, byte[] raw, int w, int x, int y, float g,
            Section accepted, float depth) {
        int count = 0;
        for (int row = y + Math.round(1.25f * g); row <= y + depth; row++) {
            int at = row * w + x;
            if ((raw[at] & 255) < 165 && labels[at] == OmrMeasurePostProcessor.SYMBOL
                    && Math.abs(row - accepted.upper) > .58f * g && Math.abs(row - accepted.lower) > .58f * g) {
                if (++count > .15f * g) return true;
            } else count = 0;
        }
        return false;
    }

    private static Section railSection(byte[] labels, byte[] gray, byte[] raw, int w, int x, int y, float g, float window) {
        int end = y + Math.round(window);
        int first = -1, marks = 0, upper = 0, lower = 0, paper = 0;
        for (int row = y + Math.round(1.25f * g); row <= end; row++) {
            int at = row * w + x;
            int level = raw[at] & 255;
            if (level < 120) {
                if ((gray[at] & 255) > 145 || labels[at] == OmrMeasurePostProcessor.NOTEHEAD) return null;
                if (first < 0) first = row;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL) marks++;
                continue;
            }
            if (first >= 0) {
                int depth = row - first;
                if (depth < .24f * g || depth > .9f * g || marks < .7f * depth || upper != 0) return null;
                int center = (first + row - 1) / 2;
                if (lower != 0 && (center - lower < .6f * g || center - lower > 1.35f * g
                        || paper < 155)) return null;
                upper = lower;
                lower = center;
                first = -1;
                marks = paper = 0;
            }
            paper = Math.max(paper, level);
        }
        if (first >= 0) return null;
        return lower == 0 ? EMPTY : new Section(upper, lower);
    }

    private static boolean joins(byte[] labels, byte[] gray, byte[] raw, int w, int x, int y,
            float g, Section left, Section right) {
        return joins(labels, gray, raw, w, x, y, g, left, right, false);
    }

    private static boolean joins(byte[] labels, byte[] gray, byte[] raw, int w, int x, int y,
            float g, Section left, Section right, boolean corner) {
        return joins(labels, gray, raw, w, x, y, g, left, right, corner, false);
    }

    private static boolean joins(byte[] labels, byte[] gray, byte[] raw, int w, int x, int y,
            float g, Section left, Section right, boolean corner, boolean inclined) {
        int radius = Math.round(.7f * g), end = Math.max(left.lower, right.lower);
        int dir=labels==null && end<y?-1:1;
        if (dir*(end-y) < (corner ? 1.75f : 2.2f) * g || dir*(end-y) > 4.5f * g || (raw[y * w + x] & 255) > 120) return false;
        long current = 1L << radius;
        int reached = 0;
        for (int row = y; row != end+dir; row+=dir) {
            long ink = 0, dark = 0;
            for (int k = 0; k <= 2 * radius; k++) {
                int at = row * w + x - radius + k;
                if ((gray[at] & 255) > 165 || (raw[at] & 255) > 190) continue;
                if (labels!=null && row - y > g && labels[at] == OmrMeasurePostProcessor.NOTEHEAD
                        && !(corner && right != EMPTY && row >= end - .5f*g)) return false;
                ink |= 1L << k;
                if ((raw[at] & 255) < 135 && (gray[at] & 255) < 145) dark |= 1L << k;
            }
            current = ink & (current | current << 1 | current >>> 1);
            if (current == 0) return false;
            // Move along the beam toward each side of the shaft. Restrict
            // horizontal travel to the dark core so staff rules cannot bridge.
            long previous;
            do {
                previous = current;
                current |= dark & (current << 1 | current >>> 1);
            } while (current != previous);
            if ((current & 1L) != 0) {
                if (row == left.lower) reached |= 1;
                // The upper rail can meet a leaning terminal shaft below
                // the center sampled at the approach to the head.
                if (row == left.upper || inclined && row > left.upper && row-left.upper <= .30f*g)
                    reached |= 2;
            }
            if ((current & (1L << (2 * radius))) != 0) {
                if (row == right.lower) reached |= 4;
                if (row == right.upper) reached |= 8;
            }
        }
        int required = (left == EMPTY ? 0 : left.upper == 0 ? 1 : 3)
                | (right == EMPTY ? 0 : right.upper == 0 ? 4 : 12);
        return (reached & required) == required;
    }

    static boolean splitEnd(byte[] gray, byte[] raw, int w, int h, int x, int y, float g) {
        return gray != null && raw != null && gray != raw && gray.length == (long)w*h && raw.length == gray.length
                && x >= g && y >= g && x+g < w && y+g < h && filledEnd(gray,raw,w,x,y,g);
    }

    private static boolean filledEnd(byte[] gray, byte[] raw, int w, int x, int y, float g) {
        int rx = Math.round(.7f*g), ry = Math.round(.48f*g), count = 0, wide = 0;
        for (int v = y-ry; v <= y+ry; v++) {
            int row = 0;
            for (int i = v*w+x-rx; i <= v*w+x+rx; i++)
                if ((gray[i]&255) < 145 && (raw[i]&255) < 125) row++;
            if (row > .48f*g) wide++;
            count += row;
        }
        return count >= .44f*g*g && count <= 1.1f*g*g && wide >= .5f*g;
    }

    // A slanted shaft can end in a small, head-shaped mask on its beam.
    // Follow the solid rail to a second shaft before reassigning that mask.
    static boolean risingCorner(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int ax, int ay, int bx, int by, int cx, int cy, float g) {
        if (labels == null || gray == null || raw == null || gray == raw || labels.length != (long) w*h
                || gray.length != labels.length || raw.length != labels.length || !(g >= 9 && g <= 30)
                || ax < g || bx + g >= w || by < g || ay + 4*g >= h
                || bx - ax < 2.55f*g || bx - ax > 4.5f*g || ay - by < .25f*g || ay - by > g
                || cx < ax || cx - ax > .95f*g || cy - ay < 2.15f*g || cy - ay > 3.2f*g) return false;
        if (!filledEnd(gray, raw, w, ax, ay, g) || !filledEnd(gray, raw, w, bx, by, g)) return false;
        int radius = Math.round(.7f*g);
        int start = ax + radius, end = bx - radius, first = 0, last = 0;
        for (int x = start; x <= end; x++) {
            int upper = 0, lower = 0, symbols = 0;
            for (int y = ay + Math.round(.65f*g); y < ay + 3.15f*g; y++) {
                int at = y*w+x;
                if ((gray[at]&255) >= 145 || (raw[at]&255) >= 140) continue;
                if (upper == 0) upper = y;
                if (lower != 0 && y != lower+1) return false;
                lower = y;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL) symbols++;
            }
            int depth = lower-upper+1, center = (upper+lower)/2;
            if (depth < .42f*g || depth > 1.06f*g || last > 0 && Math.abs(center-last) > .23f*g
                    || x > cx + .5f*g && symbols < .52f*depth) return false;
            if (first == 0) first = center;
            last = center;
        }
        if (Math.abs(first-cy) > .58f*g || first-last < .22f*g || first-last > 1.3f*g) return false;
        return joins(labels, gray, raw, w, ax, ay, g, EMPTY, new Section(0,first), true)
                && joins(labels, gray, raw, w, bx, by, g, new Section(0,last), EMPTY, true);
    }

    // A handwritten flag can turn upward at the end of a slanted shaft.
    // Trace its narrow unbroken base and require a rise on both sides.
    static boolean returnedFlag(byte[] labels, byte[] gray, byte[] raw, int w, int h, int x, int y, float g) {
        if (!(g >= 9 && g <= 30) || labels == null || gray == null || raw == null || gray == raw
                || labels.length != (long) w*h || gray.length != labels.length || raw.length != labels.length
                || x < g || x + 2.5f*g >= w || y < g || y + 4*g >= h || !filledEnd(gray,raw,w,x,y,g))
            return false;
        int first = -1, last = -1, base = -1, turn = -1, previous = -1, stop = -1;
        int limit = x + Math.round(2.3f*g);
        for (int u = x; u <= limit; u++) {
            int top = -1, bottom = -1;
            for (int v = y + Math.round(1.7f*g); v <= y + Math.round(3.5f*g); v++) {
                int i = v*w+u;
                if ((raw[i]&255) >= 165 || (gray[i]&255) >= 160) continue;
                if (labels[i] == OmrMeasurePostProcessor.NOTEHEAD) return false;
                if (labels[i] != OmrMeasurePostProcessor.SYMBOL) continue;
                if (top == -1) top = v;
                if (bottom > 0 && v != bottom+1) return false;
                bottom = v;
            }
            if (bottom < 0) break;
            if (bottom - top > .5f*g || previous > 0 && (top > last+1 || bottom < previous-1)) return false;
            if (u == x) first = top;
            if (bottom > base) {
                base = bottom;
                turn = u;
            }
            last = bottom;
            stop = u;
            previous = top;
            if (u == limit) return false;
        }
        if (base-y < 2.5f*g || base-y > 3.25f*g || turn-x < .3f*g || turn-x > 1.5f*g
                || base-first < .6f*g || base-last < .2f*g || base-previous < .28f*g
                || stop-turn < .42f*g || stop-x < 1.1f*g) return false;
        return joins(labels, gray, raw, w, x, y, g, EMPTY, new Section(0,base), true);
    }

    static boolean singleSpan(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int ax, int ay, int bx, int by, float g) {
        if (labels == null || gray == null || raw == null || gray == raw || labels.length != (long)w*h
                || gray.length != labels.length || raw.length != labels.length || !(g >= 9 && g <= 30)
                || ax < g || bx+g >= w || Math.min(ay,by) < g || Math.max(ay,by)+4*g >= h
                || bx-ax < 1.8f*g || bx-ax > 4.4f*g || Math.abs(ay-by) > 1.8f*g
                || !filledEnd(gray, raw, w, ax, ay, g) || !filledEnd(gray, raw, w, bx, by, g)) return false;
        return oneBand(labels,gray,raw,w,ax,ay,bx,by,g,ay+Math.round(.95f*g),ay+Math.round(3.25f*g));
    }

    private static boolean oneBand(byte[] labels,byte[] gray,byte[] raw,int w,int ax,int ay,int bx,int by,
            float g,int lo,int end) {
        int radius = Math.round(.7f*g);
        int first = 0, last = 0;
        for (int u = ax+radius; u <= bx-radius; u++) {
            int top = -1, center = 0, marks = 0;
            for (int v = lo; v <= end; v++) {
                int at = v*w+u;
                if ((gray[at]&255) < 145 && (raw[at]&255) < 135) {
                    if (top < 0) top = v;
                    if (labels!=null && labels[at] == OmrMeasurePostProcessor.SYMBOL) marks++;
                    continue;
                }
                if (top < 0) continue;
                int thickness = v-top;
                if (thickness > .22f*g) {
                    if (center > 0 || thickness < .36f*g || thickness > (labels==null?.9f:1.03f)*g || labels!=null && marks < .5f*thickness) return false;
                    center = (v+top-1)/2;
                }
                top = -1;
                marks = 0;
            }
            if (top >= 0 || center == 0 || last != 0 && Math.abs(center-last) > .22f*g) return false;
            if (labels==null) {
                int run=0;
                for (int j=lo;j<=end;j++) {
                    if (Math.abs(j-center)>.58f*g && (raw[j*w+u]&255)<155 && (gray[j*w+u]&255)<165) {
                        if (++run>.28f*g) return false;
                    } else run=0;
                }
            } else if (competingStroke(labels, raw, w, u, ay, g, new Section(0, center), 3.25f*g)) return false;
            if (first == 0) first = center;
            last = center;
        }
        return joins(labels,gray,raw,w,ax,ay,g,EMPTY,new Section(0,first),true)
                && joins(labels,gray,raw,w,bx,by,g,new Section(0,last),EMPTY,true);
    }


    // Recheck a single uninterrupted manuscript run after open durations
    // have settled. Every shortened attack must be contradicted by visible
    // single beams and restoring the run must close the written bar.
    static ScorePageInterpretation completeSingleRun(ScorePageInterpretation page,byte[] gray,byte[] raw,int w,int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes=page.notes();
        if (staffs==null || staffs.size()<3 || notes.size()>1024 || gray==null || raw==null || gray==raw
                || gray.length!=(long)w*h || raw.length!=gray.length || w<1 || h<1) return page;
        record Lane(int measure,int staff,int count) {}
        var rows=new java.util.HashMap<Lane,List<Integer>>();
        for (var n:notes) if (n.measureIndex()>0 && n.staffCount()>=3 && n.beamCount()>=2)
            rows.computeIfAbsent(new Lane(n.measureIndex(),n.staffIndex(),n.staffCount()),ignored -> new ArrayList<>());
        if (rows.isEmpty()) return page;
        for (var r:page.rests()) rows.remove(new Lane(r.measureIndex(),r.staffIndex(),r.staffCount()));
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            var row=rows.get(new Lane(n.measureIndex(),n.staffIndex(),n.staffCount()));
            if (row!=null) row.add(i);
        }
        var changed=new BitSet();
        BitSet claimed=null;
        outer: for (var row:rows.values()) {
            if (row.size()<3 || row.size()>7) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var anchor=notes.get(row.get(0));
            int measure=anchor.measureIndex();
            if (anchor.positionInMeasure()>.15f || measure>=page.measures().size() || page.measures().get(measure).cadenceQuarterBeats()!=0) continue;
            double span=4;
            for (var meter:page.meterChanges()) if (meter.measureIndex()<=measure) span=meter.quarterBeats();
            if (span!=4) continue;
            double total=0;
            int start=-1,end=-1;
            for (int i=0;i<row.size();i++) {
                var n=notes.get(row.get(i));
                if (n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || n.tupletDivisor()!=1 || n.augmentationDots()!=0
                        || n.beamCount()>3 || n.articulations()!=0 || n.tiedFromPrevious() || n.boundaryTies()!=0
                        || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0
                        || Math.abs((n.positionInMeasure()-anchor.positionInMeasure())*span-total)>.58) continue outer;
                if (n.beamCount()==0) {
                    if (n.unbeamedDurationBeats()!=1 && n.unbeamedDurationBeats()!=2) continue outer;
                    total+=n.unbeamedDurationBeats();
                } else {
                    if (start<0) start=i;
                    else if (end+1!=i) continue outer;
                    end=i;
                    total+=.5;
                }
            }
            if (total!=span || start<0 || end<=start || (end-start)%2==0) continue;
            var first=notes.get(row.get(start));
            float gap=0;
            for (var staff:staffs) {
                if (staff.index()!=first.staffIndex() || staff.count()!=first.staffCount()
                        || Math.abs(first.pageY()*h+first.staffStep()*.5f*staff.gap()-staff.bottom())>.75f*staff.gap()) continue;
                if (gap!=0) continue outer;
                gap=staff.gap();
            }
            if (!(gap>=9 && gap<=30)) continue;
            if (claimed==null) {
                claimed=new BitSet();
                var links=page.beamSource().resolve();
                for (var group:links.groups()) for (var col:group.columns()) for (int i:col.owners()) claimed.set(i);
                for (var col:links.detachedColumns()) for (int i:col.owners()) claimed.set(i);
            }
            var bar=page.measures().get(measure);
            int x=0,y=0;
            for (int j=start;j<=end;j++) {
                int id=row.get(j);
                var n=notes.get(id);
                if (claimed.get(id) || page.clockContextSource().ownsNote(id) || j<end && n.stemDirection()>0) continue outer;
                int u=Math.round((bar.left()+n.positionInMeasure()*(bar.right()-bar.left()))*w);
                int v=Math.round(n.pageY()*h);
                if (j>start && !longSpan(gray,raw,w,h,x,y,u,v,gap,n.stemDirection()>0)) continue outer;
                x=u;
                y=v;
            }
            for (int j=start;j<=end;j++) changed.set(row.get(j));
        }
        if (changed.isEmpty()) return page;
        var fixed=new ArrayList<>(notes);
        for (int i=changed.nextSetBit(0);i>=0;i=changed.nextSetBit(i+1)) {
            var n=notes.get(i);
            fixed.set(i,n.withBeamAndStem(1,n.stemDirection()>0?1:-1,0));
        }
        return page.withNotes(fixed,java.util.stream.IntStream.range(0,notes.size()).boxed().toList());
    }

    static boolean longSpan(byte[] gray,byte[] raw,int w,int h,int ax,int ay,int bx,int by,float g,boolean opposed) {
        if (!(g>=9 && g<=30) || gray==null || raw==null || gray==raw || gray.length!=(long)w*h
                || raw.length!=gray.length || ax<g || bx+g>=w || Math.min(ay,by)<g || Math.max(ay,by)+5*g>=h
                || bx-ax<1.9f*g || bx-ax>4.2f*g || (opposed?by-ay<3.5f*g || by-ay>5*g:Math.abs(by-ay)>1.6f*g)
                || !filledEnd(gray,raw,w,ax,ay,g) || !filledEnd(gray,raw,w,bx,by,g)) return false;
        int lo=opposed?ay+Math.round(.6f*g):Math.max(ay,by)+Math.round(.5f*g);
        int hi=opposed?by-Math.round(.6f*g):Math.min(ay,by)+Math.round(4.8f*g);
        return oneBand(null,gray,raw,w,ax,ay,bx,by,g,lo,hi);
    }

    // Two adjacent groups can exchange an endpoint when the tip of one
    // beam touches a staff rule. Require independent, opposite corrections
    // at two closed ends, preserving the lane's total written duration.
    private static boolean shiftedBeamEnds(ScorePageInterpretation page, byte[] labels, byte[] gray, byte[] raw,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs, List<Integer> lane, BitSet shifts) {
        var notes = page.notes();
        var a = notes.get(lane.get(0));
        if (a.measureIndex() < 0 || a.measureIndex() >= page.measures().size()) return false;
        var bar = page.measures().get(a.measureIndex());
        float gap = 0;
        for (var staff : staffs)
            if (staff.index() == a.staffIndex() && staff.count() == a.staffCount()
                    && staff.bottom() >= bar.top()*h && staff.top() <= bar.bottom()*h) {
                gap = staff.gap();
                break;
            }
        if (!(gap >= 8 && gap <= 22)) return false;
        float span = (bar.right()-bar.left()) * w;
        for (int i = 2; i + 4 < lane.size(); i++) {
            int u = lane.get(i);
            var first = notes.get(u);
            if (first.beamCount() != 2 || notes.get(lane.get(i-1)).beamCount() != 1
                    || notes.get(lane.get(i-2)).beamCount() != 1) continue;
            int j = i + 1;
            while (j < lane.size() && notes.get(lane.get(j)).beamCount() == 2) j++;
            if (j - i < 3 || j - i > 6 || j + 1 >= lane.size()) continue;
            int v = lane.get(j);
            var last = notes.get(v);
            if (last.beamCount() != 1 || notes.get(lane.get(j+1)).beamCount() != 1
                    || first.stemDirection() != 1 || last.stemDirection() != 1) continue;
            boolean regular = true;
            for (int k = i-1; k <= j+1; k++) {
                int id = lane.get(k);
                var n = notes.get(id);
                if (n.staffCount() != a.staffCount() || n.stemDirection() < 0 || n.augmentationDots() != 0
                        || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.tupletDivisor() != 1 || n.articulations() != 0 || n.crossStaffBeam()
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || page.clockContextSource().ownsNote(id)
                        || k >= i && (n.positionInMeasure()-notes.get(lane.get(k-1)).positionInMeasure())*span < 3.25f*gap) {
                    regular = false;
                    break;
                }
            }
            if (!regular || !closedUpstem(labels, gray, raw, w, h, Math.round(bar.left()*w+first.positionInMeasure()*span),
                    Math.round(first.pageY()*h), gap, false)
                    || !closedUpstem(labels, gray, raw, w, h, Math.round(bar.left()*w+last.positionInMeasure()*span),
                            Math.round(last.pageY()*h), gap, true)) continue;
            shifts.set(u);
            shifts.set(v);
            return true;
        }
        return false;
    }

    private static boolean closedUpstem(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            int x, int y, float gap, boolean paired) {
        if (x < 3*gap || x >= w-3*gap || y < 6*gap || y >= h) return false;
        int top = y-Math.round(5.5f*gap), bottom = y-Math.round(1.65f*gap);
        int cap = 0;
        for (int dx = -Math.round(1.8f*gap); dx <= Math.round(.25f*gap); dx++) {
            int low = 0, high = 0, hits = 0;
            for (int row = top; row <= bottom; row++) {
                int at = row*w + x + dx;
                if (labels[at] != OmrMeasurePostProcessor.SYMBOL || (gray[at]&255) >= 145 || (raw[at]&255) >= 135) continue;
                if (labels[at-w] != OmrMeasurePostProcessor.SYMBOL && labels[at+w] != OmrMeasurePostProcessor.SYMBOL) continue;
                if (low == 0) low = row;
                high = row;
                hits++;
            }
            int depth = high-low+1;
            if (depth < gap*(paired ? 1.32f : .45f) || depth > gap*(paired ? 1.95f : .95f)
                    || hits < depth - (paired ? 2 : 1) || cap != 0 && Math.abs(high-cap) > .26f*gap) return false;
            if (paired) {
                int center = (low+high)/2, wing = Math.round(.42f*gap)*w;
                boolean slit = false;
                for (int r = center - 1; r <= center + 1; r++) {
                    int at = r*w+x+dx;
                    if ((gray[at]&255) >= Math.max(gray[at-wing]&255,gray[at+wing]&255)+25
                            && (raw[at]&255) >= Math.max(raw[at-wing]&255,raw[at+wing]&255)+15) slit = true;
                }
                if (!slit) return false;
            }
            cap = high;
        }
        for (int dx = Math.round(1.4f*gap); dx <= 2.5f*gap; dx++)
            for (int r = top; r <= bottom; r++) {
                int at = r*w+x+dx;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL && (gray[at]&255) < 120) return false;
            }
        for (int dx = Math.round(.4f*gap); dx <= 1.15f*gap; dx++) {
            int shaft = 0;
            for (int r = cap; r <= y-.4f*gap; r++) {
                int at = r*w+x+dx;
                if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        && (gray[at]&255) < 190 && (raw[at]&255) < 145) shaft++;
            }
            if (shaft >= 1.45f*gap) return true;
        }
        return false;
    }

    // Separate printed attacks from shaft tips before computing an ensemble
    // clock. Each accepted row must have a closed first pulse and each later
    // pulse must have its own pair of connected shafts on both image planes.
    static ScorePageInterpretation closedGroups(ScorePageInterpretation page, byte[] labels,
            byte[] gray, byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs == null || staffs.size() < 3 || notes.size() > 1024 || labels == null
                || labels.length != (long) w*h || raw == null || gray == null || raw == gray
                || raw.length != labels.length || gray.length != labels.length) return page;
        boolean mixed = false, early = false;
        for (var n : notes) if (n.staffCount() >= 3 && n.beamCount() == 2) {
            mixed = true;
            if (n.positionInMeasure() < .32f) { early = true; break; }
        }
        if (!mixed) return page;
        record Lane(int measure, int staff, int count) {}
        var rows = new java.util.HashMap<Lane,List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() >= 3 && n.staffCount() <= 8)
                rows.computeIfAbsent(new Lane(n.measureIndex(),n.staffIndex(),n.staffCount()),
                        ignored -> new ArrayList<>()).add(i);
        }
        for (var r : page.rests()) rows.remove(new Lane(r.measureIndex(),r.staffIndex(),r.staffCount()));
        var shifts = new BitSet();
        var removed = new BitSet();
        var corrected = new BitSet();
        outer: for (var row : rows.values()) {
            if (row.size() < 5 || row.size() > 18) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            if (row.size() >= 7 && shiftedBeamEnds(page, labels, gray, raw, w, h, staffs, row, shifts)) continue;
            if (!early) continue;
            var first = notes.get(row.get(0));
            if (first.positionInMeasure() > .13f || first.beamCount() != 1
                    || notes.get(row.get(1)).beamCount() != 2 || notes.get(row.get(2)).beamCount() != 2)
                continue;
            float g = 0;
            for (var staff : staffs) {
                if (staff.count() != first.staffCount() || staff.index() != first.staffIndex()
                        || Math.abs(first.pageY()*h - staff.bottom() + first.staffStep()*.5f*staff.gap()) > .65f*staff.gap())
                    continue;
                if (g != 0) continue outer;
                g = staff.gap();
            }
            if (!(g >= 9 && g <= 30)) continue;
            var bar = page.measures().get(first.measureIndex());
            int[] x = new int[row.size()], y = new int[row.size()];
            int count = 0, tip = -1;
            for (int index : row) {
                var n = notes.get(index);
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || n.stemDirection() > 0 || n.tupletDivisor() != 1
                        || n.augmentationDots() > 1 || n.beamCount() > 2 || n.unbeamedDurationBeats() > 1
                        || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.leadingRestBeats() != 0
                        || n.followingRestBeats() != 0 || page.clockContextSource().ownsNote(index)) continue outer;
                int u = Math.round((bar.left()+(bar.right()-bar.left())*n.positionInMeasure())*w);
                int v = Math.round(n.pageY()*h);
                if (count >= 3 && u-x[count-1] < g) {
                    if (tip >= 0 || !weakMask(labels,w,h,u,v,g) || n.staffStep() > -2 || n.beamCount() != 0 || n.stemDirection() != 0
                            || n.augmentationDots() != 0 || n.articulations() != 0
                            || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue outer;
                    tip = count;
                    x[x.length-1] = u;
                    y[y.length-1] = v;
                    continue;
                }
                if (n.augmentationDots() != 0 && (count < 3 || strongDot(labels, gray, raw, w, h, u, v, g))) continue outer;
                x[count] = u;
                y[count++] = v;
            }
            if (count < 5 || count%2 == 0 || !compactEnding(labels,gray,raw,w,h,
                    x[0],y[0],x[1],y[1],x[2],y[2],g)) continue;
            int span = 1+(count-3)/2;
            ScoreMeterChange active = null;
            for (var meter : page.meterChanges())
                if (meter.measureIndex() <= first.measureIndex()) active = meter;
            if (active != null && active.quarterBeats() != span) continue;
            if (tip >= 0 && (tip < 4 || tip%2 != 0 || tip >= count || !risingCorner(labels,gray,raw,w,h,x[tip-1],y[tip-1],
                    x[tip],y[tip],x[count],y[count],g))) continue;
            for (int i = 3; i < count; i += 2) {
                double position = (x[i]/(double)w-bar.left())/(bar.right()-bar.left());
                if (Math.abs(position*span - (i-1)*.5) > .32
                        || !singleSpan(labels,gray,raw,w,h,x[i],y[i],x[i+1],y[i+1],g)) continue outer;
            }
            for (int i = 3; i < row.size(); i++)
                if (i == tip) removed.set(row.get(i));
                else corrected.set(row.get(i));
        }
        if (corrected.isEmpty() && shifts.isEmpty()) return page;
        var fixed = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i=0;i<notes.size();i++) if (!removed.get(i)) {
            var n = notes.get(i);
            if (shifts.get(i)) n = n.withBeamCount(3 - n.beamCount());
            fixed.add(corrected.get(i) ? n.withBeamDotsAndStem(1,0,-1,0) : n);
            owners.add(i);
        }
        return page.withNotes(fixed, owners).withClockContextSource(page.clockContextSource().withoutUnownedNotes(removed));
    }

    static boolean weakMask(byte[] labels, int w, int h, int x, int y, float g) {
        if (x < g || y < g || x+g >= w || y+g >= h) return false;
        int radius = Math.round(.65f*g), ink = 0;
        for (int v = y-radius; v <= y+radius; v++)
            for (int u = x-radius; u <= x+radius; u++)
                if (labels[v*w+u] == OmrMeasurePostProcessor.NOTEHEAD) ink++;
        return ink > .16f*g*g && ink < .38f*g*g;
    }

    static boolean strongDot(byte[] labels, byte[] gray, byte[] raw, int w, int h, int x, int y, float g) {
        if (x < 0 || x+2.25f*g >= w || y < g || y+g >= h) return true;
        int ink = 0, columns = 0;
        int dy = Math.round(.8f*g);
        for (int u = x+Math.round(.66f*g); u <= x+2.25f*g; u++) {
            int run = 0;
            boolean tall = false;
            for (int v = y-dy; v <= y+dy; v++) {
                int i = v*w+u;
                if ((gray[i]&255) < 130 && (raw[i]&255) < 115) ink++;
                // Even pale ink can be a dot. Require vertical extent so a
                // single horizontal staff rule cannot preserve a false dot.
                if (labels[i] == OmrMeasurePostProcessor.SYMBOL
                        && (gray[i]&255) < 175 && (raw[i]&255) < 165) {
                    if (++run > .26f*g) tall = true;
                } else run = 0;
            }
            if (tall && ++columns >= .14f*g) return true;
        }
        return ink > .02f*g*g;
    }
}
