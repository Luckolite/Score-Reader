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
}
