// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.CurvedFlagEvidence.hasCurvedFlag;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class SplitBeamRecovery {
    private SplitBeamRecovery() {}

    // Neither a partial semantic mask nor a dark band is enough to
    // restore a note. Require a staff line through the filled body and
    // the middle shaft of an independently traced mixed beam group.
    private static boolean recoverMixedCap(Component part, Staff staff, List<Component> heads,
            List<Component> filled, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        float g = staff.pitchGap;
        if (part.area() < .07f * g * g || part.maxX() - part.minX() + 1 < .38f * g) return false;
        int x = Math.round(part.centerX());
        int cy = EnsembleBeamThickness.bodyBelowCap(gray, raw, w, h, x, Math.round(part.centerY()), g);
        if (cy < 0) return false;
        float line = (staff.pitchBottom + (x - w * .5f) * staff.pitchSlope - cy) / g;
        if (line < -.2f || line > 4.2f || Math.abs(line - Math.round(line)) > .2f) return false;
        Component left = null, right = null;
        for (Component other : heads) {
            if (other == part || Math.abs(other.centerY() - cy) > g * 1.2f) continue;
            float distance = other.centerX() - x;
            if (Math.abs(distance) < g * 1.65f) return false;
            if (distance < 0 && (left == null || other.centerX() > left.centerX())) left = other;
            if (distance > 0 && (right == null || other.centerX() < right.centerX())) right = other;
        }
        if (left == null || right == null || !EnsembleBeamThickness.mixedEnding(labels, gray, raw, w, h,
                Math.round(left.centerX()), Math.round(left.centerY()), x, cy,
                Math.round(right.centerX()), Math.round(right.centerY()), g)) return false;
        int radius = Math.round(g * .42f);
        var restored = new Component(Math.round(g * g * .56f), x - radius, x + radius,
                cy - radius, cy + radius, x, cy);
        heads.remove(part);
        heads.add(restored);
        filled.add(restored);
        return true;
    }

    // Start with a narrowly missed filled end. A large page can have many
    // weak beam tips but only a few split bodies near the admission boundary.
    private static boolean recoverSplitBeamEnd(Component right, Staff staff, List<Component> heads,
            List<Component> fragments, List<Component> filled, java.util.Set<Component> downstems,
            java.util.Set<Component> eighths, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        float g = staff.pitchGap;
        int width = right.maxX()-right.minX()+1;
        if (staff.count < 3 || !(g >= 9 && g <= 30)
                || width >= .38f*g || width < .3f*g || width+1 <= .38f*g
                || right.maxY()-right.minY()+1 < .52f*g || right.area() < .11f*g*g || right.area() > .22f*g*g
                || !EnsembleBeamThickness.splitEnd(gray, raw, w, h,
                        Math.round(right.centerX()), Math.round(right.centerY()), g)
                || heads.contains(right)) return false;
        Component left = null;
        for (var a : heads) {
            float dx = right.centerX()-a.centerX(), rise = a.centerY()-right.centerY();
            if (dx < 2.45f*g || dx > 4.6f*g || rise < .22f*g || rise > 1.1f*g || a.area() < .46f*g*g)
                continue;
            if (left != null) return false;
            left = a;
        }
        if (left == null) return false;
        int x = Math.round(left.centerX()), y = Math.round(left.centerY());
        Component tip = null;
        for (var other : heads) {
            if (other == left || other.centerX() <= x-g || other.centerX() >= right.centerX()+g
                    || Math.abs(other.centerY()-y) >= 3.4f*g) continue;
            float dx = other.centerX()-left.centerX(), dy = other.centerY()-left.centerY();
            if (tip != null || dx < 0 || dx > g || dy < 2*g || dy > 3.4f*g
                    || other.area() < .18f*g*g || other.area() > .38f*g*g
                    || other.maxX()-other.minX()+1 > g || other.maxY()-other.minY()+1 > .95f*g) return false;
            tip = other;
        }
        if (tip == null || !EnsembleBeamThickness.risingCorner(labels, gray, raw, w, h, x, y,
                Math.round(right.centerX()), Math.round(right.centerY()),
                Math.round(tip.centerX()), Math.round(tip.centerY()), g)) return false;
        for (var b : fragments) {
            if (b == right) continue;
            float dx = b.centerX()-x, rise = y-b.centerY();
            if (dx >= 2.45f*g && dx <= 4.6f*g && rise >= .22f*g && rise <= 1.1f*g && b.area() >= .11f*g*g
                    && b.maxY()-b.minY()+1 >= .52f*g && b.maxX()-b.minX()+1 >= .3f*g) return false;
        }
        heads.remove(tip);
        filled.remove(tip);
        downstems.remove(tip);
        eighths.remove(tip);
        heads.add(right);
        filled.add(right);
        downstems.add(left);
        downstems.add(right);
        eighths.add(left);
        eighths.add(right);
        return true;
    }

    private static boolean recoverTerminalMask(Component part, Staff staff, List<Component> heads,
            List<Component> filled, java.util.Set<Component> eighths,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        float g = staff.pitchGap;
        if (staff.count < 3 || !(g >= 9 && g <= 30) || part.area() < .045f*g*g || part.area() > .18f*g*g
                || part.maxX()-part.minX()+1 < .2f*g || part.maxY()-part.minY()+1 < .25f*g
                || part.maxX()-part.minX()+1 >= .38f*g || part.maxY()-part.minY()+1 > .8f*g) return false;
        int x = Math.round(part.centerX()), y = Math.round(part.centerY());
        int cy = EnsembleBeamThickness.bodyBelowCap(gray, raw, w, h, x, y, g);
        if (cy < 0 || heads.contains(part)) return false;
        Component end = new Component(part.area(), part.minX(), part.maxX(), part.minY(),
                Math.max(part.maxY(),2*cy-part.minY()), part.centerX(), cy);
        Component first = null, middle = null;
        for (var other : heads) {
            float dx = part.centerX()-other.centerX();
            if (Math.abs(other.centerY()-part.centerY()) > 2.4f*g || dx < -g || dx > 8*g) continue;
            if (dx < 1.6f*g) return false;
            if (middle == null || other.centerX() > middle.centerX()) {
                first = middle;
                middle = other;
            } else if (first == null || other.centerX() > first.centerX()) first = other;
        }
        if (first == null || first.area() < .36f*g*g || middle.area() < .36f*g*g
                || !compactEnding(first, middle, end, labels, gray, raw, w, h, g)) return false;
        heads.add(end);
        filled.add(end);
        eighths.add(first);
        return true;
    }

    static boolean compactEnding(Component a, Component b, Component c,
            byte[] labels, byte[] gray, byte[] raw, int w, int h, float g) {
        return EnsembleBeamThickness.compactEnding(labels, gray, raw, w, h,
                Math.round(a.centerX()),Math.round(a.centerY()),Math.round(b.centerX()),Math.round(b.centerY()),
                Math.round(c.centerX()),Math.round(c.centerY()),g);
    }

    static void recoverCrossedCrowns(List<Staff> staffs, List<Component> heads, List<Component> filled,
            List<Component> fragments, java.util.Set<Component> downstems, java.util.Set<Component> eighths,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        for (var part : fragments) {
            Staff staff = StaffHeadAssignment.nearestHeadStaff(staffs, part.centerY());
            if (staff == null) continue;
            if (recoverTerminalMask(part, staff, heads, filled, eighths, labels, gray, raw, w, h)) continue;
            if (recoverSplitBeamEnd(part, staff, heads, fragments, filled, downstems, eighths,
                    labels, gray, raw, w, h)) continue;
            float g = staff.pitchGap;
            if (part.area() < g * g * .03f || part.area() > g * g * .28f
                    || part.maxX() - part.minX() + 1 > g || part.maxY() - part.minY() + 1 > .65f * g) continue;
            int x = Math.round(part.centerX()), y = Math.round(part.centerY());
            if (recoverMixedCap(part, staff, heads, filled, labels, gray, raw, w, h)) continue;
            float expected = staff.pitchBottom + (x - w * .5f) * staff.pitchSlope - g * 5;
            if (Math.abs(expected - y) > g) continue;
            int cy = ClosedLedgerHeadBody.crossedCrown(labels, gray, raw, w, h, x, y, g);
            if (cy < 0 || Math.abs(cy - expected) > .24f * g) continue;
            boolean occupied = false;
            for (var other : heads)
                if (Math.abs(other.centerX() - x) < g && Math.abs(other.centerY() - cy) < 3 * g) {
                    occupied = true;
                    break;
                }
            if (occupied) continue;
            int radius = Math.round(.42f * g);
            var head = new Component(Math.round(g * g * .56f), x - radius, x + radius, cy - radius, cy + radius, x, cy);
            downstems.add(head);
            if (ClosedLedgerHeadBody.singleRail(labels, gray, raw, w, x, cy, g)) eighths.add(head);
            heads.add(head);
            filled.add(head);
        }
    }

    /** A first ledger below the staff can merge into a filled head and be classified as a symbol.
     * Only consider a gap between two first-line notes with a corroborated shaft and broad crossbar. */
    static void recoverLedgerCrossings(List<Staff> staffs, List<Component> heads, List<Component> filled,
            List<MeasureRegion> measures, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || !sameRaster(gray, raw) || !sameRaster(gray, labels)) return;
        for (var staff : staffs) {
            float g = staff.pitchGap;
            if (staff.count < 3 || !(g >= 10 && g <= 24)) continue;
            var line = new ArrayList<Component>();
            for (var c : heads) {
                float bottom = staff.pitchBottom + staff.pitchSlope*(c.centerX() - w*.5f);
                if (Math.abs(c.centerY() - bottom) < .36f*g) line.add(c);
            }
            line.sort(Comparator.comparingDouble(c -> c.centerX()));
            for (int i = 1; i < line.size(); i++) {
                var left = line.get(i-1);
                var right = line.get(i);
                float space = right.centerX() - left.centerX();
                if (space < 4*g || space > 7*g || Math.abs(left.centerY()-right.centerY()) > .35f*g) continue;
                int x = Math.round(.5f*(left.centerX()+right.centerX()));
                int y = Math.round(.5f*(left.centerY()+right.centerY())+g);
                if (x < 2*g || x+2*g >= w || y < 4*g || y+g >= h) continue;
                boolean within = false;
                for (var bar : measures) {
                    if (bar.left()*w < left.centerX() && bar.right()*w > right.centerX()
                            && bar.top()*h < left.centerY() && bar.bottom()*h > left.centerY()) {
                        within = true;
                        break;
                    }
                }
                if (!within) continue;
                boolean occupied = false;
                for (var c : heads) {
                    if (Math.abs(x-c.centerX()) < g && Math.abs(y-c.centerY()) < 5*g) {
                        occupied = true;
                        break;
                    }
                }
                if (occupied) continue;
                int shaft = horizontalLedgerShaft(gray, labels, w, x, y, g);
                if (shaft < 0) continue;
                int original = horizontalLedgerShaft(raw, labels, w, x, y, g);
                if (original < 0 || Math.abs(shaft-original) > .26f*g) continue;
                int r = Math.round(g*.44f);
                int u = shaft - Math.round(g*.17f);
                var c = new Component(Math.round(.62f*g*g), u-r, u+r, y-r, y+r, u, y);
                heads.add(c);
                filled.add(c);
            }
        }
    }

    private static int horizontalLedgerShaft(byte[] gray, byte[] labels, int w, int x, int y, float g) {
        int d = Math.round(.75f*g), best = 0, shaft = -1;
        int low = Math.round(.72f*g), high = Math.round(2.7f*g);
        for (int i = x-d; i <= x+d; i++) {
            int dark = 0;
            for (int j = low; j <= high; j++) {
                int p = (y-j)*w+i;
                if ((gray[p]&255) < 155 || (gray[p-1]&255) < 155 || (gray[p+1]&255) < 155) dark++;
            }
            if (dark > best) {
                best = dark;
                shaft = i;
            }
        }
        if (best < .84f*(high-low+1)) return -1;
        int core = Math.round(.45f*g), wide = Math.round(.87f*g);
        int marked = 0, rows = 0, ink = 0;
        for (int j = y-core; j <= y+core; j++) {
            int count = 0;
            for (int i = shaft-wide; i <= shaft+wide; i++) {
                int p = j*w+i;
                if ((gray[p]&255) >= 125) continue;
                count++;
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL) marked++;
                if (Math.abs(i-shaft) < core) ink++;
            }
            if (count > 1.16f*g) rows++;
        }
        if (marked < .32f*g*g || rows < 2 || ink < .35f*g*g) return -1;
        return shaft;
    }

    /** A single rest cannot supply a note shaft continuing through two broad beam bands. */
    static boolean throughDoubleBeam(byte[] paper, int w, int height, int x, int y, float g) {
        if (paper == null || !(g >= 10 && g <= 32) || x < 2*g || x+2*g >= w || y < 5*g || y >= height) return false;
        int low = Math.round(.33f*g), high = Math.round(2.22f*g);
        int reach = Math.round(g);
        for (int i = Math.round(x+.23f*g); i <= x+.57f*g; i++) {
            int shaft = 0;
            for (int j = low; j <= high; j++) {
                int p = (y-j)*w+i;
                if ((paper[p]&255) < 163 || (paper[p+1]&255) < 163) shaft++;
            }
            if (shaft < .96f*(high-low+1)) continue;
            int band = 0, first = 0;
            for (int j = high; j < 4.5f*g; j++) {
                int dark = 0;
                for (int k = -reach; k <= reach; k++)
                    if ((paper[(y-j)*w+i+k]&255) < 120) dark++;
                if (dark < 1.61f*g) { band = 0; continue; }
                if (++band < .18f*g) continue;
                if (first == 0) first = j;
                else if (j-first >= .55f*g && j-first <= 1.15f*g && band <= j-first) return true;
            }
        }
        return false;
    }

    /** First-ledger strokes in heavy pen can hide a head, or be labelled as the head above them.
     * Require several crossings in the same upper row and a single beam from each shaft. */
    static void recoverHighLedgerBeams(Map<Component, Integer> steps, List<Component> heads,
            List<Staff> staffs, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || !sameRaster(gray, raw) || !sameRaster(gray, labels)) return;
        for (var staff : staffs) {
            float g = staff.pitchGap;
            if (staff.count != 2 || staff.index != 0 || !(g >= 10 && g <= 30)) continue;
            int y = Math.round(staff.pitchBottom - 5*g);
            if (y < 3*g || y+6*g >= h) continue;
            var crossings = new ArrayList<int[]>();
            for (int x = Math.round(2*g); x < w-2*g; x++) {
                int p = y*w+x;
                if ((gray[p]&255) > 155 && (gray[p+w*Math.round(.4f*g)]&255) > 155) continue;
                int cy = firstLedgerCenter(gray, raw, labels, w, x, y, g);
                if (cy < 0 || !singleLedgerBeam(gray, w, h, x, cy, g)
                        || !singleLedgerBeam(raw, w, h, x, cy, g)) continue;
                crossings.add(new int[]{x,cy});
                x += Math.round(g);
            }
            if (crossings.size() < 2) continue;
            for (var proof : crossings) {
                int x = proof[0], cy = proof[1];
                Component near = null;
                boolean occupied = false;
                float before = 4*g, after = 4*g;
                for (var c : heads) {
                    float dx = c.centerX()-x;
                    if (Math.abs(cy-c.centerY()) >= 4.4f*g) continue;
                    if (Math.abs(dx) >= .84f*g) {
                        if (dx < 0) before = Math.min(before, -dx);
                        else after = Math.min(after, dx);
                    } else if (Math.abs(cy-c.centerY()) > .55f*g || near != null) {
                        occupied = true;
                        break;
                    } else near = c;
                }
                if (occupied || (near == null && (Math.max(before, after) >= 4*g
                        || Math.abs(before-after) > .85f*g))) continue;
                int crown = 0, total = 0;
                for (int j = cy-Math.round(1.87f*g); j <= cy-.7f*g; j++) {
                    int dark = 0;
                    for (int i = x-Math.round(.52f*g); i <= x+.52f*g; i++)
                        if ((gray[j*w+i]&255) < 110 && (raw[j*w+i]&255) < 125) dark++;
                    if (dark >= .4f*g) {
                        crown++;
                        total += j;
                    }
                }
                boolean upper = crown >= .54f*g;
                // A pre-existing space note can share an off-centre ledger stem.
                if (!upper && near != null && near.centerY() < cy-.32f*g) continue;
                if (upper) cy = Math.round((float)total/crown);
                if (near == null || upper) {
                    if (near != null) heads.remove(near);
                    int r = Math.round(.45f*g);
                    near = new Component(Math.round(.63f*g*g), x-r, x+r, cy-r, cy+r, x, cy);
                    heads.add(near);
                }
                steps.put(near, upper ? 11 : 10);
            }
        }
    }

    static int firstLedgerCenter(byte[] gray, byte[] raw, byte[] labels, int w, int x, int y, float g) {
        int at = 0, count = 0;
        for (int j = y-Math.round(.6f*g); j <= y+Math.round(.78f*g); j++) {
            int left = x, right = x;
            while (left > x-1.45f*g && (gray[j*w+left]&255) < 117) left--;
            while (right < x+1.45f*g && (gray[j*w+right]&255) < 117) right++;
            if (right-left-1 < 1.45f*g || right-left-1 > 2.36f*g || Math.abs(left+right-2*x) > .24f*g) continue;
            int confirmed = 0;
            for (int u = left+1; u < right; u++)
                if ((raw[j*w+u]&255) < 140) confirmed++;
            if (confirmed < 1.36f*g) continue;
            at += j;
            count++;
        }
        if (count < .27f*g) return -1;
        int cy = Math.round((float)at/count), shaft = 0;
        for (int j = cy+Math.round(.6f*g); j < cy+3.34f*g; j++) {
            for (int i = x-Math.round(.19f*g); i <= x+Math.round(.19f*g); i++) {
                if (labels[j*w+i] != OmrMeasurePostProcessor.STEM_OR_REST) continue;
                shaft++;
                break;
            }
        }
        return shaft < 1.58f*g ? -1 : cy;
    }

    /** Find one and only one beam where the shaft reaches the lower half of the staff.
     * Compare darkness above and below the rail to rule out slurs, double beams and staff lines. */
    static boolean singleLedgerBeam(byte[] gray, int w, int h, int x, int y, float g) {
        if (gray == null || !(g >= 10 && g <= 30) || x < 4*g || x+4*g >= w
                || y < g || y+9*g >= h) return false;
        int lo = Math.round(3.5f*g), hi = Math.round(6.4f*g);
        int thickness = Math.max(1, Math.round(.14f*g)), flank = Math.round(.82f*g);
        for (int k = lo; k <= hi; k++) {
            int center = (y+k)*w+x;
            if ((gray[center]&255) > 113 || (gray[center-thickness*w]&255) > 125
                    || (gray[center+thickness*w]&255) > 125) continue;
            for (int dir = -1; dir <= 1; dir += 2) {
                for (int slope = -4; slope <= 4; slope++) {
                    int seen = 0, above = 0, below = 0;
                    for (int i = 1; i <= 2.55f*g; i++) {
                        int p = center + dir*(i+w*Math.round(i*slope*.08f));
                        if ((gray[p]&255) < 138 && (gray[p-w*thickness]&255) < 138
                                && (gray[p+w*thickness]&255) < 138) seen++;
                        if ((gray[p-w*flank]&255) < 115) above++;
                        if ((gray[p+w*flank]&255) < 115) below++;
                    }
                    if (seen > 1.95f*g && above < 1.3f*g && below < 1.3f*g) return true;
                }
            }
        }
        return false;
    }

    /** Independently stamped chord bodies can all land in the symbol layer on one beamed figure. */
    static void recoverChordBand(List<Staff> staffs, List<Component> heads, List<Component> filled,
            List<Component> symbols, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || gray == null || raw == null || labels == null ||
                gray.length != raw.length || gray.length != labels.length) return;
        for (var staff : staffs) {
            float g = staff.pitchGap;
            if (staff.count != 2 || staff.index != 0 || !(g >= 10 && g <= 30)) continue;
            int bottom = Math.round(staff.pitchBottom);
            if (bottom < 9*g || bottom+2*g >= h) continue;
            for (var band : symbols) {
                int width = band.maxX()-band.minX()+1;
                if (width < 6*g || width > 19*g || band.area() < .33f*g*width || band.area() > g*width
                        || band.maxY() > bottom-2*g || band.minY() < bottom-7*g
                        || band.minX() < 3*g || band.maxX()+3*g >= w) continue;
                var shafts = new ArrayList<Integer>();
                int peak = 0;
                for (int x = band.minX(); x <= band.maxX(); x++) {
                    int count = 0;
                    for (int j = band.maxY(); j <= bottom; j++)
                        if (labels[j*w+x] == OmrMeasurePostProcessor.STEM_OR_REST) count++;
                    if (count < .8f*g) continue;
                    if (shafts.isEmpty() || x-shafts.get(shafts.size()-1) > .73f*g) {
                        shafts.add(x);
                        peak = count;
                    } else if (count > peak) {
                        shafts.set(shafts.size()-1,x);
                        peak = count;
                    }
                }
                if (shafts.size() < 4 || shafts.size() > 8) continue;
                int first = shafts.get(0), last = shafts.get(shafts.size()-1);
                if (first-band.minX() > g || band.maxX()-last > g) continue;
                float stride = (last-first)/(float)(shafts.size()-1);
                if (stride < 1.75f*g || stride > 5*g) continue;
                boolean complete = true;
                for (int i = 1; i < shafts.size(); i++)
                    if (Math.abs(shafts.get(i)-shafts.get(i-1)-stride) > .29f*stride) complete = false;
                if (!complete || !continuousChordRail(band, gray, w, first, last, g)
                        || !continuousChordRail(band, raw, w, first, last, g)) continue;
                int anchors = 0, low = 0;
                var proposed = new ArrayList<Component>();
                for (int x : shafts) {
                    int from = 0;
                    for (int y = band.maxY()+1; y <= bottom+1.44f*g; y++) {
                        int ink = 0;
                        for (int u = x-Math.round(.6f*g); u <= x+.38f*g; u++)
                            if ((gray[y*w+u]&255) < 124 && (raw[y*w+u]&255) < 150) ink++;
                        if (ink >= .51f*g) {
                            if (from == 0) from = y;
                            continue;
                        }
                        if (from == 0) continue;
                        int start = from;
                        from = 0;
                        if (y-start < .46f*g || y-start > 1.12f*g) continue;
                        int cy = (start+y-1)/2, u = x-Math.round(.16f*g);
                        boolean known = false;
                        for (var c : heads)
                            if (Math.abs(c.centerX()-u) < .6f*g && Math.abs(c.centerY()-cy) < .59f*g) {
                                known = true;
                                break;
                            }
                        if (known) {
                            anchors++;
                            continue;
                        }
                        int marked = 0;
                        int radius = Math.round(.4f*g);
                        for (int j = cy-radius; j <= cy+radius; j++)
                            for (int i = u-radius; i <= u+radius; i++)
                                if (labels[j*w+i] == OmrMeasurePostProcessor.SYMBOL) marked++;
                        if (marked < .25f*g*g) continue;
                        if (cy > bottom-.24f*g) low++;
                        proposed.add(new Component(Math.round(.58f*g*g), u-radius, u+radius, cy-radius, cy+radius,u,cy));
                    }
                }
                if (anchors < 2 || low < 2 || proposed.size() < 4) continue;
                // A small isolated label at a square rail cap can be mistaken for another pitch.
                heads.removeIf(c -> c.area() < .34f*g*g && Math.abs(c.centerX()-last) < .55f*g
                        && c.centerY() >= band.minY() && c.centerY() <= band.maxY()
                        && flatRailCap(gray, w, c, g) && flatRailCap(raw, w, c, g));
                heads.addAll(proposed);
                filled.addAll(proposed);
            }
        }
    }

    static boolean continuousChordRail(Component band, byte[] paper, int w, int first, int last, float gap) {
        int supported = 0;
        for (int i = first; i <= last; i++) {
            int run = 0;
            for (int j = band.minY(); j <= band.maxY(); j++) {
                if ((paper[j*w+i]&255) < 142) run++;
                else run = 0;
                if (run >= .28f*gap) {
                    supported++;
                    break;
                }
            }
        }
        return supported >= .94f*(last-first+1);
    }

    private static boolean flatRailCap(byte[] paper, int w, Component c, float gap) {
        int x = Math.round(c.centerX()), y = Math.round(c.centerY());
        int left = x-Math.round(1.4f*gap), side = Math.round(.55f*gap);
        int broad = 0;
        for (int j = y-Math.round(.28f*gap); j <= y+.28f*gap; j++) {
            int ink = 0;
            for (int i = left; i <= x; i++) if ((paper[j*w+i]&255) < 134) ink++;
            if (ink >= 1.27f*gap) broad++;
        }
        if (broad < .19f*gap) return false;
        for (int dir = -1; dir <= 1; dir += 2) {
            int ink = 0;
            for (int i = x-side; i <= x+side; i++) if ((paper[(y+dir*side)*w+i]&255) < 130) ink++;
            if (ink > .3f*gap) return false;
        }
        return true;
    }

    /** Resolve a previously unassigned accidental from thick, rising cuts between two stems.
     * Keep ambiguous chord and adjacent-second ownership with the original classifier. */
    static boolean isolatedRisingSharp(List<Component> heads, Component head, float g,
            byte[] labels, byte[] gray, byte[] original, int w, int h) {
        if (!sameRaster(gray, original) || !sameRaster(labels, gray)
                || !risingInkSharp(labels, gray, original, w, h,
                        Math.round(head.centerX()), Math.round(head.centerY()), g)) return false;
        for (var c : heads)
            if (c != head && Math.abs(c.centerX()-head.centerX()) < .76f*g
                    && Math.abs(c.centerY()-head.centerY()) < 1.75f*g) return false;
        return true;
    }

    static boolean risingInkSharp(byte[] labels, byte[] gray, byte[] original,
            int w, int h, int x, int y, float g) {
        if (gray == null || original == null || labels == null || gray == original || !(g >= 10 && g <= 28)
                || x < 3*g || x >= w || y < 2*g || y+2*g >= h) return false;
        int low = Math.round(x-1.9f*g), high = Math.round(x-1.03f*g);
        int marks = 0;
        for (int j = y-Math.round(g); j <= y+g; j += 2)
            for (int i = low; i <= high; i += 2)
                if (labels[j*w+i] == OmrMeasurePostProcessor.CLEF_OR_KEY) marks++;
        if (marks < .18f*g*g) return false;
        int extent = Math.round(.3f*g);
        for (int i = low; i <= high; i++) for (int j = y-extent; j <= y+extent; j++) {
            if (!diagonalCuts(gray,w,i,j,g) || !diagonalCuts(original,w,i,j,g)) continue;
            int left = 0, right = 0;
            int radius = Math.round(g);
            for (int dx = -extent; dx <= extent; dx++) {
                int shaft = 0;
                for (int t = -radius; t <= radius; t++) {
                    int at = (j+t)*w+i+dx;
                    if ((gray[at]&255)<165 || (gray[at+1]&255)<165) shaft++;
                }
                if (shaft < 1.63f*g) continue;
                if (dx <= 0) left = Math.max(left,-dx);
                else right = Math.max(right,dx);
            }
            if (left > 0 && right > 0 && left+right >= .31f*g) {
                int fall = 0, rise = 0;
                for (int k = Math.round(.76f*g); k <= 1.1f*g; k++) {
                    int p = (j+k)*w+i-left, q = (j-k)*w+i+right;
                    if (sharpFoot(labels, gray, p, 1)) fall++;
                    if (sharpFoot(labels, gray, q, -1)) rise++;
                }
                if (fall >= .23f*g && rise >= .23f*g) return true;
            }
        }
        return false;
    }

    // Compare the two rising cuts with both the space between and the reflected diagonals.
    private static boolean diagonalCuts(byte[] image, int w, int x, int y, float g) {
        int dx = Math.round(.37f*g), dy = Math.round(.39f*g), r = Math.round(.08f*g);
        int max = (2*dx+1)*(2*r+1);
        for (float slope = .65f; slope <= 1.06f; slope += .2f) {
            int up = 0, down = 0, mid = 0, descending = 0;
            for (int i = -dx; i <= dx; i++) {
                int p = (y-Math.round(slope*i))*w+x+i;
                for (int j = -r; j <= r; j++) {
                    up += image[p+(j-dy)*w]&255;
                    down += image[p+(j+dy)*w]&255;
                    mid += image[p+j*w]&255;
                    int backwards = p + 2*w*Math.round(slope*i);
                    descending += (image[backwards+(j-dy)*w]&255)+(image[backwards+(j+dy)*w]&255);
                }
            }
            if (Math.max(up,down) < 78*max && mid-Math.max(up,down) > 44*max && descending-up-down > 64*max) return true;
        }
        return false;
    }

    private static boolean sharpFoot(byte[] labels, byte[] gray, int at, int direction) {
        for (int k = 0; k <= 2; k++, at += direction)
            if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY && (gray[at]&255) < 164) return true;
        return false;
    }

    // A short semantic oval beside a ledger chord can sit in the same
    // pocket as a flag. Require an opposing second and another head on
    // that side, both straddling the same shaft as the small oval.
    private static boolean displacedLedgerMember(Component head, Staff staff, List<Component> heads) {
        float gap = staff.pitchGap;
        if (staff.count != 2 || gap < 12 || gap > 30 || head.area() < gap * gap * .30f
                || head.maxY() - head.minY() < gap * .6f || head.maxX() - head.minX() < gap * .65f) return false;
        int sign = staff.index == 0 ? -1 : 1;
        float edge = staff.pitchBottom - (sign < 0 ? 4 * gap : 0);
        if ((head.centerY() - edge) * sign < gap * 1.8f) return false;
        boolean second = false, chord = false;
        for (var peer : heads) {
            float dx = (head.centerX() - peer.centerX()) * sign / gap;
            float dy = (head.centerY() - peer.centerY()) * sign / gap;
            if (dx < .49f || dx > .96f || peer.area() < .44f * gap * gap
                    || peer.maxY() - peer.minY() > gap * 1.25f) continue;
            if (dy >= .32f && dy <= .8f) second = true;
            if (dy <= -1.3f && dy >= -3) chord = true;
        }
        return second && chord;
    }

    static boolean semanticFlagPocketHead(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads) {
        return FadedNoteheadRecovery.flagPocketOnOwnedStem(
                labels,
                gray,
                width,
                height,
                head.minX(),
                head.minY(),
                head.maxX(),
                head.maxY(),
                staff.gap,
                (stemX, headY, direction) -> {
                    for (Component other : heads) {
                        if (other == head
                                || Math.abs(other.centerY() - headY) > staff.gap * .9f
                                || (other.centerY() - head.centerY()) * direction < staff.gap * .75f
                                || Math.abs(other.centerX() - stemX) > staff.gap * 2) continue;
                        int[] own = StemAttachmentEvidence.attachedRawStem(gray, width, height, other, staff.gap);
                        if (own != null
                                && own[2] == -direction
                                && Math.abs(own[0] - stemX)
                                        <= Math.max(1, Math.round(staff.gap * .08f))) return true;
                    }
                    return false;
                }) && !displacedLedgerMember(head, staff, heads);
    }

    /** Detached print beside a proven hollow head cannot supply the shaft's flag. */
    static boolean ownsFlagBesideSustainedHead(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            float slope,
            float writtenValue,
            int[] shaft) {
        if (!hasCurvedFlag(
                labels, gray, width, height, head, gap, shaft[0], shaft[1], shaft[2] < 0))
            return false;
        return writtenValue != ScoreNoteEvent.DURATION_HALF
                || shaft[2] != 1
                || !(StemStrokeEvidence.sideInkSeparatedFromDownstem(gray, width, height, shaft[0], shaft[1], gap)
                        || detachedOneBesideDownstem(gray, width, height, shaft[0], shaft[1], gap))
                || !ClosedWrittenHeadPocket.proved(
                        gray,
                        width,
                        height,
                        head.minX(),
                        head.minY(),
                        head.maxX(),
                        head.maxY(),
                        head.centerX(),
                        head.centerY(),
                        gap,
                        slope);
    }

    /** A complete fingering below the staff cannot also be a flag rooted at the shaft tip. */
    private static boolean detachedOneBesideDownstem(
            byte[] gray, int width, int height, int shaftX, int end, float gap) {
        if (!Float.isFinite(gap) || gap < 10 || gap > 28) return false;
        int left = shaftX + Math.round(gap * .20f);
        int right = shaftX + Math.round(gap * 1.30f);
        int top = end - Math.round(gap * .73f);
        int bottom = end + Math.round(gap);
        int flagTop = end - Math.round(gap * 2.3f);
        if (left < 0 || right >= width || flagTop < 0 || bottom >= height) return false;
        var glyphs =
                RawNumeralComponents.capture(
                                gray, width, height, left, top, right, bottom, () -> {}, () -> {})
                        .components()
                        .stream()
                        .filter(c -> c.size() >= 8)
                        .toList();
        if (glyphs.size() != 1) return false;
        var one = glyphs.get(0);
        int inkHeight = one.bottom - one.top + 1;
        if (one.left <= left
                || one.right >= right
                || one.top <= top
                || one.bottom >= bottom
                || one.top >= end - gap * .12f
                || one.bottom <= end + gap * .48f
                || inkHeight < gap * .81f
                || inkHeight > gap * 1.24f
                || !TripletRhythmDetector.fingerOne(gray, width, one)) return false;
        // Confirm an uninterrupted paper seam wherever a root could join the shaft.
        // Only rows of a long staff rule, not a neck or a loose edge, can occlude it.
        int seam = 0;
        for (int x = left; x < one.left; x++) {
            boolean open = true;
            for (int y = flagTop; y <= one.bottom; y++) {
                if ((gray[y * width + x] & 255) >= 215) continue;
                if (y < top
                        && (StemStrokeEvidence.rawRuleBeyondFlag(gray, width, y, shaftX, gap, 230)
                                || (y > 0
                                        && (gray[(y - 1) * width + x] & 255) >= 215
                                        && (gray[(y + 1) * width + x] & 255) <= 165
                                        && StemStrokeEvidence.rawRuleBeyondFlag(
                                                gray, width, y + 1, shaftX, gap, 230)))) continue;
                open = false;
                break;
            }
            seam = open ? seam + 1 : 0;
            if (seam >= Math.max(2, Math.round(gap * .13f))) return true;
        }
        return false;
    }

    /** A long upper-ledger downstem can carry its curved flag inside the staff. */
    static boolean extendedLedgerFlag(
            byte[] labels, byte[] gray, byte[] original, int width, int height, Component head,
            float staffTop, float gap) {
        if (gray == null || original == null || head.centerY() > staffTop - gap * 2.6f
                || !OpposedBeamEvidence.filledBeamEndpointCore(gray, width, height, head, gap)) return false;
        int[] stem = SingleShaftChords.directionalVoiceShaft(gray, width, height, head, gap, 1);
        if (stem == null || stem[1] - head.centerY() <= gap * 4.8f
                || stem[1] - head.centerY() > gap * 7.5f
                || stem[1] < staffTop || stem[1] > staffTop + gap * 4.1f
                || !hasCurvedFlag(labels, gray, width, height, head, gap, stem[0], stem[1], false))
            return false;
        if (original == gray) return true;
        int[] source = SingleShaftChords.directionalVoiceShaft(original, width, height, head, gap, 1);
        return source != null && Math.abs(stem[0] - source[0]) <= gap * .15f
                && Math.abs(stem[1] - source[1]) <= gap * .20f
                && hasCurvedFlag(labels, original, width, height, head, gap, source[0], source[1], false);
    }

    /** A short paper gap can make a nearby staff rule the apparent tip of a true upstem. */
    static boolean upFlagBelowBorrowedStaffRule(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, float gap) {
        if (!sameRaster(gray, raw) || gap < 12 || gap > 24
                || !FilledHeadContours.printedFilledOval(gray, width, head, gap)
                || !FilledHeadContours.printedFilledOval(raw, width, head, gap)) return false;
        int[] prepared = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap);
        int[] original = StemAttachmentEvidence.attachedRawStem(raw, width, height, head, gap);
        if (prepared == null || original == null || prepared[2] != -1 || original[2] != -1
                || Math.abs(prepared[0] - original[0]) > .16f * gap
                || Math.abs(prepared[1] - original[1]) > .21f * gap
                || Math.abs(prepared[0] - head.maxX()) > .26f * gap) return false;
        int first = upFlagTipBelowStaffRule(labels, gray, width, height, head, gap, prepared[0], prepared[1]);
        if (first < 0) return false;
        int second = upFlagTipBelowStaffRule(labels, raw, width, height, head, gap, original[0], original[1]);
        return second >= 0 && Math.abs(first - second) <= .14f * gap;
    }

    private static int upFlagTipBelowStaffRule(byte[] labels, byte[] ink, int width, int height,
            Component head, float gap, int x, int tip) {
        float length = head.centerY() - tip;
        if (x <= 0 || x + 1 >= width || tip < 1 || tip + gap >= height
                || length < 3.55f * gap || length > 4.60f * gap) return -1;
        int lastRule = -1;
        for (int y = tip - 1; y <= tip + Math.round(.33f * gap); y++)
            if (StemStrokeEvidence.rawRuleBeyondFlag(ink, width, y, x, gap)) lastRule = y;
        if (lastRule < 0 || darkShaftColumns(ink, width, x, lastRule + 1) >= 2) return -1;
        for (int y = lastRule + 2; y <= tip + Math.round(.56f * gap); y++) {
            if (darkShaftColumns(ink, width, x, y) < 2) continue;
            return darkShaftColumns(ink, width, x, y + 1) >= 2
                            && darkShaftColumns(ink, width, x, y + 2) >= 2
                            && hasCurvedFlag(labels, ink, width, height, head, gap, x, y, true)
                    ? y : -1;
        }
        return -1;
    }

    private static int darkShaftColumns(byte[] ink, int width, int x, int y) {
        int dark = 0;
        for (int xx = x - 1; xx <= x + 1; xx++)
            if ((ink[y * width + xx] & 255) < 165) dark++;
        return dark;
    }
}
