// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.HollowHeadEvidence.hasOpenCenter;
import static io.github.luckolite.interpreter.LedgerSpaceOwnership.smallGraceHead;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class StemSlashEvidence {
    private StemSlashEvidence() {}

    private static List<Component> stemSlashFragments(
            byte[] gray, byte[] raw, int width, int height, List<Component> heads,
            List<Staff> staffs) {
        return stemSlashFragments(gray, raw, width, height, heads, staffs, null, null, null);
    }

    static List<Component> stemSlashFragments(
            byte[] gray, byte[] raw, int width, int height, List<Component> heads,
            List<Staff> staffs, Map<Component,Integer> dyadCuts, byte[] labels,
            Map<Component,Component> parents) {
        List<Component> fragments = new ArrayList<>();
        if (gray == null) return fragments;
        var byHeight = heads.toArray(new Component[0]);
        Arrays.sort(byHeight, Comparator.comparingDouble(Component::centerY));
        for (int i = 0; i < byHeight.length; i++) {
            Component candidate = byHeight[i];
            Staff staff = nearestHeadStaff(staffs, candidate.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            int candidateWidth = candidate.maxX() - candidate.minX() + 1;
            int candidateHeight = candidate.maxY() - candidate.minY() + 1;
            boolean compact = candidate.area() <= Math.round(gap * gap * .65f)
                    && candidateWidth <= gap * 1.5f;
            boolean broad = candidate.area() <= gap * gap * .86f
                    && candidateWidth >= gap && candidateWidth <= gap * 1.52f
                    && candidateHeight >= gap * .66f && candidateHeight <= gap * 1.12f;
            boolean paired = gap >= 8 && candidateWidth <= gap * 1.5f
                    && candidateHeight <= gap * 2.1f && candidate.area() <= gap * gap * 1.3f;
            boolean down = gap >= 9 && gap <= 32 && candidateWidth <= Math.round(gap * 1.5f)
                    && candidateHeight <= gap * 2 && candidate.area() <= gap * gap * 1.8f;
            if (!compact && !broad && !paired && !down) continue;
            int firstOwner = i;
            while (firstOwner > 0 && candidate.centerY() - byHeight[firstOwner - 1].centerY() <= gap * 7)
                firstOwner--;
            for (int j = firstOwner; j < byHeight.length; j++) {
                Component main = byHeight[j];
                if (main.centerY() - candidate.centerY() > gap * 7) break;
                float distance = Math.abs(main.centerY() - candidate.centerY());
                if (down && staff.count == 1 && main.area() >= .8f*gap*gap && candidate.area() < .8f*gap*gap
                        && candidate.centerY() > main.centerY() && distance >= 2.4f*gap && distance <= 3.45f*gap
                        && Math.abs(main.minX() - candidate.centerX()) <= .2f*gap
                        && StemStrokeEvidence.printedDot(labels, gray, width, height,
                                Math.round(main.centerX()), Math.round(main.centerY()), gap)
                        && StemStrokeEvidence.singleDownCut(gray, width, height,
                                Math.round(main.centerX()), Math.round(main.centerY()), gap)) {
                    fragments.add(candidate);
                    break;
                }
                if (down && candidate.centerY() > main.centerY() && distance >= gap * 1.25f && distance < gap * 3
                        && Math.abs(main.minX() - candidate.centerX()) <= gap * .32f
                        && nearestHeadStaff(staffs, main.centerY()) == staff
                        && descendingStemSlashes(gray, raw, width, height, candidate, main, gap)) {
                    fragments.add(candidate);
                    if (dyadCuts != null) dyadCuts.put(main, -1);
                    break;
                }
                if (paired && main.centerY() > candidate.centerY()
                        && Math.abs(main.maxX() - candidate.centerX()) <= gap * .42f
                        && separateDyadCuts(gray, raw, width, height, candidate, main, byHeight, j, gap, dyadCuts)) {
                    fragments.add(candidate);
                    break;
                }
                if (paired && main.centerY() > candidate.centerY()
                        && Math.abs(main.maxX() - candidate.centerX()) <= gap * .28f
                        && chordStemSlashes(gray, raw, width, height, candidate, main, byHeight, j, gap, dyadCuts)) {
                    fragments.add(candidate);
                    break;
                }
                if (broad && main.area() >= candidate.area() * 1.3f
                        && (!compact || main.area() < candidate.area() * 1.7f)
                        && main.centerY() - candidate.centerY() >= gap * 2.3f
                        && main.centerY() - candidate.centerY() <= gap * 3.4f
                        && Math.abs(main.maxX() - candidate.centerX()) <= gap * .22f
                        && nearestHeadStaff(staffs, main.centerY()) == staff
                        && broadStemSlash(gray, raw, width, height, candidate, main, gap)) {
                    fragments.add(candidate);
                    break;
                }
                if (!compact || main == candidate
                        || main.area() < candidate.area() * 1.7f
                        || main.maxX() - main.minX() + 1 < gap
                        || distance < gap * 1.2f
                        || distance > gap * 7f
                        || Math.abs(main.centerX() - candidate.centerX()) > gap * 1.5f) continue;
                int[] stem = attachedRawStem(gray, width, height, main, gap);
                if (stem == null
                        || (candidate.centerY() - main.centerY()) * stem[2] <= 0
                        || (candidate.centerY() - stem[1]) * stem[2] > gap * .3f
                        || Math.abs(candidate.centerX() - stem[0]) > gap * .9f) continue;
                boolean expandedIsland =
                        candidate.area() > gap * gap * .65f
                                || candidate.maxX() - candidate.minX() + 1 > gap * 1.2f
                                || main.area() < candidate.area() * 2.2f;
                // Broader mask islands require balance around the proven shaft;
                // a side-attached chord head retains its independent veto.
                if (expandedIsland
                        && (Math.abs(candidate.centerX() - stem[0]) > gap * .2f
                                || candidate.minX() > stem[0] - gap * .35f
                                || candidate.maxX() < stem[0] + gap * .35f)) continue;
                int edge = stem[2] > 0 ? main.maxY() : main.minY();
                // A staff rule through the stroke can hide both of its far ends.
                // Follow only thick ink on either side of the stem in that case.
                boolean isolatedStroke = false;
                int radius = Math.max(2, Math.round(gap * .35f)),
                        wing = Math.max(2, Math.round(gap * .5f));
                for (int y = Math.max(0, Math.round(candidate.centerY()) - radius);
                        y <= Math.min(height - 1, Math.round(candidate.centerY()) + radius);
                        y++) {
                    if (stem[0] - Math.round(gap * 1.5f) < 0
                            || stem[0] + Math.round(gap * 1.5f) >= width) break;
                    if (StemStrokeEvidence.thickStrokeInk(gray, width, height, stem[0] - wing, y, gap)
                            && StemStrokeEvidence.thickStrokeInk(gray, width, height, stem[0] + wing, y, gap)
                            && StemStrokeEvidence.boundedStrokeWing(gray, width, height, stem[0], y, gap, -1)
                            && StemStrokeEvidence.boundedStrokeWing(gray, width, height, stem[0], y, gap, 1)) {
                        isolatedStroke = true;
                        break;
                    }
                }
                if (isolatedStroke || candidate.area() <= .62f * gap * gap
                        && candidateWidth <= 1.15f * gap && candidateHeight <= .8f * gap
                        && Math.abs(candidate.centerX() - stem[0]) <= .6f * gap
                        && StemStrokeEvidence.throughShaft(gray, raw, width, height, gap,
                                Math.round(candidate.centerX()), Math.round(candidate.centerY()))) {
                    fragments.add(candidate);
                    break;
                }
                int first = Math.max(1, Math.min(edge + stem[2] * Math.round(gap * .25f), stem[1]));
                int last =
                        Math.min(
                                height - 2,
                                Math.max(edge + stem[2] * Math.round(gap * .25f), stem[1]));
                int side = Math.max(2, Math.round(gap * .42f)), far = Math.round(gap * 2f);
                if (stem[0] - far < 0 || stem[0] + far >= width) continue;
                int run = 0, bands = 0;
                boolean touches = false, provenCrossStroke = false;
                for (int y = first; y <= last + 1; y++) {
                    boolean shortStroke =
                            y <= last
                                    && StemStrokeEvidence.rawColumnInk(gray, width, stem[0] - side, y)
                                    && StemStrokeEvidence.rawColumnInk(gray, width, stem[0] + side, y)
                                    && !(StemStrokeEvidence.rawColumnInk(gray, width, stem[0] - far, y)
                                            && StemStrokeEvidence.rawColumnInk(gray, width, stem[0] + far, y));
                    if (shortStroke) run++;
                    else {
                        if (run >= Math.max(2, Math.round(gap * .18f)) && run <= gap * .85f) {
                            bands++;
                            float center = y - (run + 1) * .5f;
                            if (Math.abs(center - candidate.centerY()) < gap * .75f) {
                                touches = true;
                                provenCrossStroke |=
                                        StemStrokeEvidence.boundedStrokeWing(
                                                        gray, width, height, stem[0], center, gap,
                                                        -1)
                                                && StemStrokeEvidence.boundedStrokeWing(
                                                        gray, width, height, stem[0], center, gap,
                                                        1);
                            }
                        }
                        run = 0;
                    }
                }
                if (touches && (bands >= 2 || provenCrossStroke)) {
                    fragments.add(candidate);
                    break;
                }
            }
        }
        if (dyadCuts != null && gray != raw && sameRaster(gray, raw)
                && gray.length == (long) width * height && byHeight.length <= 4096) {
            for (int i = 0; i < byHeight.length; i++) {
                Component u = byHeight[i];
                // A split stroke can claim the shaft through just one child.
                // Finish its sibling only with full mask and two-rail ink proof.
                boolean owned = dyadCuts.containsKey(u);
                if (owned && (dyadCuts.get(u) != 1 || labels == null || parents == null
                        || parents.isEmpty() || fragments.isEmpty())) continue;
                Staff staff = nearestHeadStaff(staffs, u.centerY());
                if (staff == null || !(staff.gap >= 8 && staff.gap <= 28)) continue;
                float g = staff.gap;
                if (u.area() < .55f*g*g || u.maxX()-u.minX()+1 < .9f*g
                        || u.maxY()-u.minY()+1 > 1.35f*g) continue;
                for (int j = i+1; j < byHeight.length; j++) {
                    Component v = byHeight[j];
                    float rise = v.centerY()-u.centerY();
                    if (rise > 3.1f*g) break;
                    if (rise < .9f*g || Math.abs(v.centerX()-u.centerX()) > .35f*g
                            || v.area() < .55f*g*g || v.maxX()-v.minX()+1 < .9f*g
                            || v.maxY()-v.minY()+1 > 1.35f*g
                            || (owned ? dyadCuts.getOrDefault(v,0) != 1 || rise < 1.35f*g
                                      : dyadCuts.containsKey(v))
                            || nearestHeadStaff(staffs, v.centerY()) != staff) continue;
                    if (rise < 1.35f*g) {
                        // A close third may have two tiny masks on the outer tips
                        // of its tremolo. Require both masks and both real cuts.
                        Component first = null, second = null;
                        boolean splitMask=false;
                        for (int k=i-1; k>=0; k--) {
                            Component part=byHeight[k];
                            if (u.centerY()-part.centerY() > 3.25f*g) break;
                            if (u.centerY()-part.centerY() < 1.12f*g
                                    || Math.abs(part.centerX()-u.maxX()) > .52f*g
                                    || dyadCuts.containsKey(part)) continue;
                            var parent=parents.get(part);
                            if (parent!=null) {
                                if (parent.maxY()<u.minY() && parent.maxY()-parent.minY()+1>=1.22f*g
                                        && parent.maxX()-parent.minX()+1<=1.3f*g) splitMask=true;
                                continue;
                            }
                            if (part.area() < .12f*g*g || part.area() > .41f*g*g
                                    || part.maxY()-part.minY()+1 > .8f*g || part.maxX()-part.minX()+1 > .8f*g) continue;
                            if (second == null) second=part;
                            else if (first == null) first=part;
                            else { first=null; break; }
                        }
                        if (!splitMask) {
                            if (first == null || second.minY() <= first.maxY()
                                    || Math.abs(first.centerX()-second.centerX()) > .2f*g
                                    || second.centerY()-first.centerY() < .67f*g
                                    || second.centerY()-first.centerY() > 1.05f*g) continue;
                            var stem = FlaggedDyadRails.fittedDyadShaft(gray, raw, width, height, u, v, g, 32);
                            if (stem == null || !obliqueDyadCuts(gray,raw,width,height,stem.x(),stem.lean(),
                                    Math.round(u.centerY()-3.25f*g),g,null,null,first,second)) continue;
                            if (!fragments.contains(first)) fragments.add(first);
                            if (!fragments.contains(second)) fragments.add(second);
                            dyadCuts.put(u,1);
                            dyadCuts.put(v,1);
                            break;
                        }
                    }
                    // A close head centered over this dyad can overlap the putative
                    // lower slash. An independent full mask needs its own owner.
                    if (rise >= 1.35f * g && !owned && centeredThirdAbove(byHeight, i, g)) continue;
                    var shaft = FlaggedDyadRails.fittedDyadShaft(gray, raw, width, height, u, v, g, 32);
                    if (shaft != null && obliqueDyadCuts(gray, raw, width, height,
                            shaft.x(), shaft.lean(), Math.round(u.centerY()-3.25f*g), g)) {
                        int prior = fragments.size();
                        // Splitting an inclined slash island can create two
                        // apparent notes. Claim only the complete, proved mask.
                        for (int k=i-1; k>=0; k--) {
                            Component part = byHeight[k];
                            if (u.centerY()-part.centerY() > 3.5f*g) break;
                            if (Math.abs(part.centerX()-u.centerX()) > 1.8f*g
                                    || dyadCuts.containsKey(part)) continue;
                            Component mask = parents.getOrDefault(part, part);
                            if (mask.maxY() >= u.minY() || mask.maxY()-mask.minY()+1 < g
                                    || Math.abs(mask.centerX()-u.centerX()) > 1.3f*g
                                    || mask.minY() < 0 || mask.minX() < 0 || mask.maxX() >= width
                                    || fragments.contains(part)) continue;
                            if (owned && (part == mask || !hasSlashSibling(fragments, parents, mask)))
                                continue;
                            if (obliqueDyadCuts(gray, raw, width, height, shaft.x(), shaft.lean(),
                                    Math.round(u.centerY()-3.25f*g), g, labels, mask, null, null)) fragments.add(part);
                        }
                        if (owned) {
                            if (fragments.size() != prior) break;
                            continue;
                        }
                        // For close thirds require visible mask ownership as well as both cuts.
                        if (rise < 1.35f*g && fragments.size()==prior) continue;
                        dyadCuts.put(u, 1);
                        dyadCuts.put(v, 1);
                        break;
                    }
                }
            }
            localDyadCuts(byHeight, dyadCuts, fragments, labels, gray, raw, width, height);
            // A shaft may first acquire both owners in the pass above. Only
            // now can a single compact tip safely be distinguished from a head.
            for (int i = 0; i < byHeight.length; i++) {
                Component upper = byHeight[i];
                if (dyadCuts.getOrDefault(upper, 0) != 1) continue;
                Staff staff = nearestHeadStaff(staffs, upper.centerY());
                if (staff == null) continue;
                float g = staff.gap;
                for (int j = i-1; j >= 0; j--) {
                    Component tip = byHeight[j];
                    if (upper.centerY()-tip.centerY() > 2.75f*g) break;
                    if (tip.area() > .72f*g*g || tip.minY() < 0 || tip.maxY() >= upper.minY()
                            || Math.abs(tip.centerX()-upper.maxX()) > .42f*g
                            || dyadCuts.containsKey(tip) || fragments.contains(tip)) continue;
                    if (separateDyadCuts(gray,raw,width,height,tip,upper,byHeight,i,g,dyadCuts,true))
                        fragments.add(tip);
                }
            }
        }
        return fragments;
    }

    // A tilted row can put the two ends of a ledger chord on opposite
    // sides of a nominal staff boundary. Estimate scale from both masks
    // and require one continuous shaft and both finite cuts in both planes.
    private static void localDyadCuts(Component[] heads, Map<Component,Integer> cuts,
            List<Component> fragments, byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (labels == null || labels.length != gray.length) return;
        for (int i = 0; i < heads.length; i++) {
            var u = heads[i];
            int width = u.maxX() - u.minX() + 1;
            if (width < 10 || width > 44 || cuts.containsKey(u) || fragments.contains(u)) continue;
            for (int j = i + 1; j < heads.length; j++) {
                var v = heads[j];
                float rise = v.centerY() - u.centerY();
                if (rise > 2 * width) break;
                if (rise < .56f * width || Math.abs(v.centerX() - u.centerX()) > .2f * width) continue;
                int lower = v.maxX() - v.minX() + 1;
                float g = (width + lower) / 2.8f;
                if (g < 8 || g > 28 || Math.abs(width - lower) > .24f*g
                        || rise < .92f*g || rise > 2.24f*g
                        || u.area() < .7f*g*g || v.area() < .7f*g*g
                        || u.maxY()-u.minY()+1 > Math.round(1.35f*g) || v.maxY()-v.minY()+1 > Math.round(1.35f*g)
                        || cuts.containsKey(v) || fragments.contains(v)) continue;
                var shaft = FlaggedDyadRails.fittedDyadShaft(gray, raw, w, h, u, v, g, 32, 3.25f, 155);
                int top = Math.round(u.centerY()-3.25f*g);
                if (shaft == null || !obliqueDyadCuts(gray,raw,w,h,shaft.x(),shaft.lean(),top,g)
                        || throughDyadBeam(gray,raw,w,shaft.x(),top,g)) continue;
                boolean mask = false;
                for (int k = i-1; k >= 0; k--) {
                    var p = heads[k];
                    if (u.centerY() - p.centerY() > 3.2f*g) break;
                    if (p.maxY() >= u.minY() || Math.abs(p.centerX()-u.centerX()) > 1.25f*g
                            || cuts.containsKey(p) || p.minX() < 0 || p.minY() < 0 || p.maxX() >= w) continue;
                    boolean full = obliqueDyadCuts(gray,raw,w,h,shaft.x(),shaft.lean(),top,g,labels,p,null,null);
                    if (full || rise >= 1.35f*g && p.area() < .33f*g*g && p.maxX() - p.minX() + 1 < .72f*g
                            && p.maxY()-p.minY()+1 < .9f*g
                            && obliqueDyadCuts(gray,raw,w,h,shaft.x(),shaft.lean(),top,g,null,null,p,null)) {
                        mask |= full;
                        if (!fragments.contains(p)) fragments.add(p);
                    }
                }
                if (rise < 1.35f*g && !mask) continue;
                cuts.put(u,1);
                cuts.put(v,1);
                break;
            }
        }
    }

    private static boolean centeredThirdAbove(Component[] heads, int index, float gap) {
        var head = heads[index];
        for (int j = index - 1; j >= 0; j--) {
            var next = heads[j];
            float dy = head.centerY() - next.centerY();
            if (dy > 1.3f * gap) break;
            if (dy >= .8f * gap && Math.abs(next.centerX() - head.centerX()) <= .2f * gap
                    && next.area() >= .7f * gap * gap && next.maxX() - next.minX() + 1 >= gap
                    && next.maxY() - next.minY() + 1 >= .75f * gap) return true;
        }
        return false;
    }

    // Beams can expose paper horizontally past the apparent tips but
    // continue along the incline through both sides of the stem.
    private static boolean throughDyadBeam(byte[] gray, byte[] raw, int w, int x, int top, float gap) {
        for (int y = top + Math.round(.8f*gap); y <= top + 2.6f*gap; y++) {
            for (int slope = 4; slope <= 8; slope++) {
                boolean solid = true;
                for (int dx = Math.round(1.3f*gap); dx >= .64f*gap; dx--) {
                    int stride = w * Math.round(dx*slope*.1f) - dx;
                    int a = y*w+x+stride, b = y*w+x-stride;
                    if (b < 0 || a >= gray.length || (gray[a]&255) >= 155 || (gray[b]&255) >= 155
                            || (raw[a]&255) >= 155 || (raw[b]&255) >= 155) {
                        solid = false;
                        break;
                    }
                }
                if (solid) return true;
            }
        }
        return false;
    }

    private static boolean hasSlashSibling(List<Component> fragments,
            Map<Component,Component> parents, Component mask) {
        for (var sibling : fragments) if (parents.get(sibling) == mask) return true;
        return false;
    }

    // The mask may contain only a tip. Verify two separate rising cuts
    // against both exposures, independently of any fragment classification.
    static boolean obliqueDyadCuts(byte[] a, byte[] b, int w, int h, int sx, float lean,
            int top, float g) {
        return obliqueDyadCuts(a,b,w,h,sx,lean,top,g,null,null,null,null);
    }

    private static boolean obliqueDyadCuts(byte[] a, byte[] b, int w, int h, int sx, float lean,
            int top, float g, byte[] labels, Component mask, Component first, Component second) {
        if (!(g >= 8 && g <= 28 && Math.abs(lean) <= .18f)
                || a == b || !sameRaster(a,b) || a.length != (long) w*h
                || sx < 2*g || sx+2*g >= w || top < 0 || top+4*g >= h) return false;
        int wing = Math.round(.46f*g), radius = Math.max(1,Math.round(.1f*g));
        for (int y = top + Math.round(.38f*g); y <= top + 1.65f*g; y++) {
            int x0 = sx - Math.round((y-top)*lean);
            for (int x = x0-1; x <= x0+1; x++) {
                for (int slope = 4; slope <= 8; slope++) {
                    if (!finiteCut(a,b,w,x,y,g,wing,radius,slope)) continue;
                    for (int d = Math.round(.68f*g); d <= Math.round(.97f*g); d++) {
                        int xx = x-Math.round(d*lean);
                        if (finiteCut(a,b,w,xx,y+d,g,wing,radius,slope)
                                && cutCorner(a,b,w,x,y,wing,1)
                                && cutCorner(a,b,w,xx,y+d,wing,-1)
                                && (first == null || (cutTip(first.centerX(),first.centerY(),x,y,slope,g)
                                        && (second == null || cutTip(second.centerX(),second.centerY(),xx,y+d,slope,g))))
                                && (mask == null || cutMask(labels,w,x,y,xx,y+d,slope,g,
                                        mask.minX(),mask.maxX(),mask.minY(),mask.maxY()))) return true;
                    }
                }
            }
        }
        return false;
    }

    static boolean cutTip(float cx, float cy, int x, int y, int slope, float gap) {
        float dx = cx - x;
        return dx >= .24f*gap && dx <= .68f*gap
                && Math.abs(cy - y + dx*slope*.1f) <= .36f*gap;
    }

    static boolean finiteCut(byte[] a, byte[] b, int w, int x, int y,
            float g, int wing, int radius, int slope) {
        for (int side = -1; side <= 1; side+=2) {
            for (int dx = wing; dx >= wing/2; dx--) {
                int row = y - side*Math.round(dx*slope*.1f);
                int p = row*w+x+side*dx;
                if ((a[p]&255)>=155 || (b[p]&255)>=155
                        || (a[p-w*radius]&255)>=155 || (b[p-w*radius]&255)>=155
                        || (a[p+w*radius]&255)>=155 || (b[p+w*radius]&255)>=155) return false;
            }
            int outside = x+side*Math.round(1.03f*g);
            int row = y - side*Math.round(wing*slope*.1f);
            boolean clear = false;
            for (int py = row-radius; py <= row+radius; py++) {
                int p = py*w+outside;
                if ((a[p]&255)>=135 && (b[p]&255)>=135) clear=true;
            }
            if (!clear) return false;
        }
        return true;
    }

    static boolean cutCorner(byte[] a, byte[] b, int w, int x, int y, int wing, int side) {
        int count = 0;
        for (int d = 1; d <= wing; d++) {
            int p = (y-side*d)*w + x + side*wing;
            int q = p-2*side*wing;
            if ((a[q]&255)-(a[p]&255)>=48 && (b[q]&255)-(b[p]&255)>=38)
                if (++count >= 2) return true;
        }
        return false;
    }

    // A mask split into two plausible heads must belong to both cuts as a
    // whole. Reject a single oval or a mask reaching beyond either tip.
    static boolean cutMask(byte[] labels, int w, int x, int y, int xx, int yy, int slope,
            float g, int left, int right, int top, int bottom) {
        if (bottom-top+1 < g || bottom-top+1 > 2.15f*g || bottom-top < right-left
                || right-left+1 < .45f*g || left < Math.min(x,xx)-.92f*g
                || right > Math.max(x,xx)+.92f*g || top < y-.9f*g || bottom > yy+.9f*g)
            return false;
        int count=0, near=0, upper=0, lower=0;
        long sumX=0, sumY=0, sumXY=0;
        for (int py=top; py<=bottom; py++) {
            for (int px=left; px<=right; px++) {
                if (labels[py*w+px] != OmrMeasurePostProcessor.NOTEHEAD) continue;
                int dx=px-left, dy=py-top;
                sumX+=dx;
                sumY+=dy;
                sumXY+=dx*dy;
                count++;
                float first=Math.abs(py-y+(px-x)*slope*.1f);
                float last=Math.abs(py-yy+(px-xx)*slope*.1f);
                if (Math.min(first,last) <= .5f*g) near++;
                if (first <= .3f*g) upper++;
                if (last <= .3f*g) lower++;
            }
        }
        if (count < .29f*g*g || near < .92f*count
                || upper < .12f*count || lower < .12f*count) return false;
        if (sumX*sumY-count*sumXY > .014f*g*g*count*count) return true;
        // A narrow label can join the outer ends of both cuts. Its
        // silhouette is upright, even though each underlying stroke rises.
        return left >= Math.min(x,xx) && right <= Math.max(x,xx)+.68f*g
                && right-left+1 <= .65f*g && bottom-top+1 <= 1.45f*g
                && upper >= .24f*count && lower >= .24f*count
                && sumX*sumY-count*sumXY > .004f*g*g*count*count;
    }

    // A pair of strokes crossing a downstem can be segmented together or separately.
    // Require a filled head, a shaft past both marks, and two staggered gaps on both planes.
    private static boolean descendingStemSlashes(byte[] ink, byte[] raw, int w, int h,
            Component fragment, Component head, float gap) {
        if (ink == raw || !sameRaster(ink, raw) || head.area() < gap * gap * .55f
                || head.maxX() - head.minX() < gap * .84f || head.maxY() - head.minY() > gap * 1.45f
                || fragment.maxX() - fragment.minX() < gap * .48f) return false;
        int[] stem = attachedRawStem(ink, w, h, head, gap, -1);
        if (stem == null || stem[2] != 1 || stem[1] - head.centerY() < gap * 3.05f
                || stem[1] - head.centerY() > gap * 4.4f
                || Math.abs(stem[0] - fragment.centerX()) > gap * .27f) return false;
        int[] other = attachedRawStem(raw, w, h, head, gap, -1);
        if (other == null || other[2] != 1 || Math.abs(other[0] - stem[0]) > gap * .20f
                || Math.abs(other[1] - stem[1]) > gap * .23f
                || hasOpenCenter(null, ink, w, h, head, gap) || hasOpenCenter(null, raw, w, h, head, gap))
            return false;
        int reach = Math.round(gap * .12f), wing = Math.round(gap * .42f);
        for (int x = stem[0] - reach; x <= stem[0] + reach; x++) {
            if (x < gap * 1.2f || x + gap * 1.2f >= w || Math.abs(fragment.centerX() - x) > gap * .23f
                    || x - fragment.minX() < gap * .22f || fragment.maxX() - x < gap * .22f) continue;
            for (int y = Math.round(head.centerY() + gap * 1.3f); y < head.centerY() + gap * 2.2f; y++) {
                if (!slashBreak(ink, w, h, x, y, wing, gap) || !slashBreak(raw, w, h, x, y, wing, gap)) continue;
                for (int shift = Math.round(gap * .24f); shift <= gap * .7f; shift++) {
                    if (Math.abs(y + shift * .5f - fragment.centerY()) > gap * .73f
                            || stem[1] - y - shift < gap * .78f) continue;
                    if (slashBreak(ink, w, h, x, y + shift, -wing, gap)
                            && slashBreak(raw, w, h, x, y + shift, -wing, gap)) return true;
                }
            }
        }
        return false;
    }

    // Two slashes on the shared stem of a chord can be segmented as extra heads.
    // Look for the same diagonal gap separating two short strokes on both planes.
    // On dark scans the two cuts can fill a single oval mask.
    // Require four articulation dots and two reversals on each edge
    // of the same shaft, with edge contrast in both exposures.
    static boolean denseDyadCuts(byte[] ink, byte[] raw, int w, int h,
            int cx, int cy, int bottom, int column, int size, float lean) {
        if (size < 11 || size > 48 || cx < size || cx + size >= w
                || cy < size || bottom < cy + size || bottom + 2 * size >= h
                || column < size + 1 || column + 2 * size >= w
                || !(Math.abs(lean) <= .35f) || ink == raw || !sameRaster(ink, raw) || ink.length != (long) w * h) return false;
        int start = bottom + Math.round(.30f * size);
        int end = bottom + Math.round(1.18f * size);
        if (!HeaderMeterInk.dotRows(ink, w, column, start, end, size, 0)
                && !HeaderMeterInk.dotRows(raw, w, column, start, end, size, 0)) return false;
        for (int axis = cx - 1; axis <= cx + 1; axis++) {
            int side = Math.round(.41f * size);
            int phase = 0, count = 0, last = 0;
            for (int y = cy - Math.round(.8f * size); y <= cy + Math.round(.56f * size); y++) {
                int mid = y * w + axis - Math.round(lean * (y - cy));
                if ((ink[mid] & 255) > 145 || (raw[mid] & 255) > 145) break;
                boolean inclined = false;
                for (int k = Math.round(.28f * size); k <= side; k++) {
                    int a = mid + ((phase & 1) == 0 ? k : -k);
                    int b = 2 * mid - a;
                    if ((ink[a] & 255) < 125 && (raw[a] & 255) < 125
                            && (ink[b] & 255) - (ink[a] & 255) >= 32
                            && (raw[b] & 255) - (raw[a] & 255) >= 25) {
                        inclined = true;
                        break;
                    }
                }
                if (!inclined) {
                    count = 0;
                    continue;
                }
                if (++count < Math.max(2, Math.round(.11f * size))) continue;
                if (phase > 0 && y - last > .55f * size) break;
                if (++phase == 4) return true;
                last = y;
                count = 0;
            }
        }
        return false;
    }

    // A divided chord and two independently segmented heads share the
    // same stroke evidence. Measure the two heads together but require
    // the suspected fragment to sit on the actual shaft, even under skew.
    private static boolean separateDyadCuts(byte[] ink, byte[] raw, int w, int h,
            Component mark, Component upper, Component[] heads, int index, float gap,
            Map<Component,Integer> owners) {
        return separateDyadCuts(ink,raw,w,h,mark,upper,heads,index,gap,owners,false);
    }

    private static boolean separateDyadCuts(byte[] ink, byte[] raw, int w, int h,
            Component mark, Component upper, Component[] heads, int index, float gap,
            Map<Component,Integer> owners, boolean tipOnly) {
        if (gap < 8 || gap > 32 || raw == ink || !sameRaster(ink,raw)
                || upper.area() < .6f*gap*gap || mark.area() > 1.45f*upper.area()
                || upper.centerY()-mark.centerY() < .95f*gap || upper.centerY()-mark.centerY() > 2.75f*gap
                || mark.centerX()-upper.centerX() < .25f*gap || mark.centerX()-upper.centerX() > .9f*gap)
            return false;
        boolean dense = mark.area() > .95f*upper.area();
        for (int i=index+1; i<heads.length; i++) {
            var lower = heads[i];
            float rise = lower.centerY()-upper.centerY();
            if (rise > 3.1f*gap) break;
            if (rise < 1.35f*gap || Math.abs(upper.centerX()-lower.centerX()) > (dense ? .38f : .28f)*gap
                    || lower.area() < .6f*gap*gap) continue;
            int width = (upper.maxX()-upper.minX()+lower.maxX()-lower.minX()+3)/2;
            int right = (upper.maxX()+lower.maxX()+1)/2;
            if (width < gap || width > 1.7f*gap || upper.minY()-mark.maxY() < .16f*width
                    || upper.minY()-mark.maxY() > 1.25f*width
                    || !dense && !HeaderMeterInk.dottedDyadCuts(ink,raw,w,h,right,upper.minY(),lower.maxY(),width)) continue;
            if (tipOnly && owners.getOrDefault(lower,0) != 1) continue;
            var shaft = FlaggedDyadRails.fittedDyadShaft(ink,raw,w,h,upper,lower,gap,32);
            if (shaft == null) continue;
            float at = shaft.x() - shaft.lean()*(mark.centerY()-Math.round(upper.centerY()-3.25f*gap));
            if (tipOnly || Math.abs(at-mark.centerX()) > .22f*gap || mark.centerX()-upper.centerX() > .85f*gap) {
                // A compact label may cover just the rising tip of the upper slash.
                // Require both heads to own this shaft and both cuts to cross it.
                if (!dense && owners != null && owners.getOrDefault(upper,0) == 1
                        && owners.getOrDefault(lower,0) == 1 && mark.area() <= .72f*gap*gap
                        && mark.maxX()-mark.minX()+1 <= 1.1f*gap && mark.maxY()-mark.minY()+1 <= gap
                        && obliqueDyadCuts(ink,raw,w,h,shaft.x(),shaft.lean(),
                                Math.round(upper.centerY()-3.25f*gap),gap,null,null,mark,null)) return true;
                continue;
            }
            if (dense && !denseDyadCuts(ink,raw,w,h,Math.round(at),
                    Math.round(mark.centerY()),lower.maxY(),Math.round(lower.centerX()),Math.min(width,mark.maxX()-mark.minX()+2),shaft.lean())) continue;
            if (owners != null) {
                owners.put(upper,1);
                owners.put(lower,1);
            }
            return true;
        }
        return false;
    }

    private static boolean chordStemSlashes(byte[] ink, byte[] raw, int w, int h,
            Component candidate, Component upper, Component[] heads, int index, float gap, Map<Component,Integer> dyadCuts) {
        if (!sameRaster(ink, raw) || upper.maxX() - upper.minX() + 1 < gap * .88f
                || upper.area() < gap * gap * .54f
                || upper.centerY() - candidate.centerY() < gap * .95f
                || upper.centerY() - candidate.centerY() > gap * 2.9f
                || candidate.centerX() - upper.centerX() < gap * .25f
                || candidate.centerX() - upper.centerX() > gap * .78f) return false;
        int[] stem = attachedRawStem(ink, w, h, upper, gap, 1);
        if (stem == null || stem[2] != -1 || upper.centerY() - stem[1] < gap * 2.85f
                || upper.centerY() - stem[1] > gap * 4.45f
                || Math.abs(stem[0] - candidate.centerX()) > gap * .3f) return false;
        for (int i = index + 1; i < heads.length; i++) {
            Component lower = heads[i];
            if (lower.centerY() - upper.centerY() > gap * 3.3f) break;
            if (lower.centerY() - upper.centerY() < gap * 1.25f
                    || Math.abs(lower.centerX() - upper.centerX()) > gap * .25f
                    || lower.area() < gap * gap * .55f) continue;
            int[] shaft = attachedRawStem(raw, w, h, lower, gap, 1);
            if (shaft == null || shaft[2] != -1 || Math.abs(shaft[0] - stem[0]) > gap * .22f
                    || Math.abs(shaft[1] - stem[1]) > gap * .25f) continue;
            int x0 = Math.min(stem[0], shaft[0]), x1 = Math.max(stem[0], shaft[0]);
            int reach = Math.round(gap * .12f);
            for (int x = x0 - reach; x <= x1 + reach; x++) {
                if (Math.abs(candidate.centerX() - x) > gap * .23f
                        || x < gap * 1.2f || x + gap * 1.2f >= w) continue;
                int wing = Math.round(gap * .42f);
                for (int y = Math.round(upper.centerY() - gap * 2.4f);
                        y <= upper.centerY() - gap * 1.7f; y++) {
                    for (int shift = Math.max(2, Math.round(gap * .24f)); shift <= gap * .62f; shift++) {
                        if (Math.abs(y + shift * .5f - candidate.centerY()) > gap * .69f) continue;
                        if (slashBreak(ink, w, h, x, y, wing, gap)
                                && slashBreak(ink, w, h, x, y + shift, -wing, gap)
                                && slashBreak(raw, w, h, x, y, wing, gap)
                                && slashBreak(raw, w, h, x, y + shift, -wing, gap)) {
                            if (dyadCuts != null) {
                                dyadCuts.put(upper, 1);
                                dyadCuts.put(lower, 1);
                            }
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean slashBreak(byte[] ink, int w, int h, int x, int y, int wing, float gap) {
        int offset = Math.round(gap * .42f);
        if (y - offset < 0 || y + offset >= h) return false;
        int i = y * w + x + wing;
        int mid = ink[i] & 255;
        if (mid < (ink[y * w + x - wing] & 255) + 10
                || mid < (ink[y * w + x] & 255) + 10 || mid < (ink[i - w] & 255)
                || mid < (ink[i + w] & 255)) return false;
        int far = Math.round(gap * 1.05f) * Integer.signum(wing);
        for (int row = y - offset; row <= y + offset; row += 2 * offset) {
            int core = ink[row * w + x + wing] & 255;
            if (core > 105 || core + 14 > mid || (ink[row * w + x + far] & 255) < core + 32
                    || (ink[row * w + x] & 255) > 120) return false;
        }
        return true;
    }

    /**
     * A thick single tremolo can occupy as much of the mask as a filled head.
     * Require two slanted wings centered on the continuous, capped shaft of a hollow head.
     */
    private static boolean broadStemSlash(
            byte[] gray, byte[] raw, int width, int height, Component slash, Component owner,
            float gap) {
        if (!sameRaster(gray, raw)) return false;
        int[] prepared = attachedRawStem(gray, width, height, owner, gap, 1);
        if (!broadStemSlashOnPlane(gray, width, height, slash, owner, gap, prepared)) return false;
        int[] original = attachedRawStem(raw, width, height, owner, gap, 1);
        return broadStemSlashOnPlane(raw, width, height, slash, owner, gap, original)
                && Math.abs(prepared[0] - original[0]) <= gap * .16f
                && Math.abs(prepared[1] - original[1]) <= gap * .18f;
    }

    private static boolean broadStemSlashOnPlane(
            byte[] ink, int width, int height, Component slash, Component owner, float gap,
            int[] shaft) {
        if (shaft == null || shaft[2] != -1) return false;
        int x = shaft[0];
        float cap = slash.centerY() - shaft[1];
        if (cap < gap * .45f || cap > gap * 1.1f
                || Math.abs(slash.centerX() - x) > gap * .16f
                || slash.minX() > x - gap * .49f || slash.maxX() < x + gap * .49f
                || hasOpenCenter(null, ink, width, height, slash, gap)
                || attachedRawStem(ink, width, height, slash, gap, 1) != null) return false;
        int inset = Math.round(gap * .42f), wing = Math.round(gap * .53f),
                outside = Math.round(gap * .88f), margin = Math.round(gap * .16f);
        int top = slash.minY() - margin, bottom = slash.maxY() + margin;
        if (x < outside || x + outside >= width || top < 1 || bottom >= height - 1) return false;
        int threshold = BeamInkThreshold.at(ink, width, height, x, top, bottom, gap);
        boolean open = hasOpenCenter(null, ink, width, height, owner, gap);
        if (open && slantedSlashEdge(ink, width, x, top, bottom, gap, threshold, inset, wing,
                        false, .86f)
                && broadSlashWingEdge(ink, width, x - outside, top, bottom, gap, threshold, false, .86f) < 0
                && broadSlashWingEdge(ink, width, x + outside, top, bottom, gap, threshold, false, .86f) < 0)
            return true;

        // A staff line can fuse with either edge of the slash, and the same blur can
        // fill the sustained head's center. Require an enclosed pocket on its stem.
        int middle = (slash.minX() + slash.maxX()) >>> 1;
        int center = Math.round(slash.centerY()), radius = Math.round(gap * .68f);
        if (middle < outside || middle + outside >= width
                || center - radius < 0 || center + radius >= height
                || !open && !ClosedWrittenHeadPocket.proved(ink, width, height, owner.minX(),
                        owner.minY(), owner.maxX(), owner.maxY(), owner.centerX(), owner.centerY(), gap, 0))
            return false;
        int first = -1, last = -1;
        boolean crosses = false;
        int reach = Math.round(gap * .5f);
        for (int y = center - reach; y <= center + reach; y++) {
            boolean left = (ink[y * width + middle - outside] & 255) < threshold;
            boolean right = (ink[y * width + middle + outside] & 255) < threshold;
            crosses |= left && right;
            if (left || right) {
                if (first < 0) first = y;
                last = y;
            }
        }
        if (!crosses || last - first + 1 > gap * .36f
                || Math.abs((first + last) * .5f - center) > gap * .42f) return false;
        // Probe the edge opposite the crossing rule in two columns of each wing.
        // Keep the columns inside the mask even when the stem hugs one side.
        int inner = Math.round(gap * .38f), outer = Math.round(gap * .45f);
        return inner < outer && slantedSlashEdge(ink, width, middle, center - radius,
                center + radius, gap, threshold, inner, outer, first + last > 2 * center, 1f);
    }

    private static boolean slantedSlashEdge(byte[] ink, int width, int x, int top, int bottom,
            float gap, int threshold, int inset, int wing, boolean topEdge, float maxThickness) {
        int nearLeft = broadSlashWingEdge(ink, width, x - inset, top, bottom, gap, threshold, topEdge, maxThickness),
                nearRight = broadSlashWingEdge(ink, width, x + inset, top, bottom, gap, threshold, topEdge, maxThickness),
                farLeft = broadSlashWingEdge(ink, width, x - wing, top, bottom, gap, threshold, topEdge, maxThickness),
                farRight = broadSlashWingEdge(ink, width, x + wing, top, bottom, gap, threshold, topEdge, maxThickness);
        return nearLeft >= 0 && nearRight >= 0 && farLeft >= 0 && farRight >= 0
                && slantedSlashWings(nearLeft, nearRight, gap)
                && slantedSlashWings(farLeft, farRight, gap)
                && Math.abs(nearLeft - farLeft) <= gap * .25f
                && Math.abs(nearRight - farRight) <= gap * .25f;
    }

    private static boolean slantedSlashWings(int leftEnd, int rightEnd, float gap) {
        float pitch = leftEnd - rightEnd;
        return pitch >= gap * .23f && pitch <= gap * .67f;
    }

    private static int broadSlashWingEdge(
            byte[] ink, int width, int x, int top, int bottom, float gap, int threshold,
            boolean topEdge, float maxThickness) {
        int start = -1, wingEnd = -1;
        for (int y = top; y <= bottom + 1; y++) {
            if (y <= bottom && (ink[y * width + x] & 255) < threshold) {
                if (start < 0) start = y;
            } else if (start >= 0) {
                int length = y - start;
                if (length >= gap * .37f) {
                    if (wingEnd >= 0 || start == top || y > bottom || length > gap * maxThickness)
                        return -1;
                    wingEnd = topEdge ? start : y - 1;
                }
                start = -1;
            }
        }
        return wingEnd;
    }

    /** Reduced heads in a close, stemmed prefix are ornaments, not extra metrical beats. */
    /** Existing compact-prefix heuristic; unchanged late-marking predicate. */
    static boolean compactGraceGroup(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> detected,
            List<Integer> prefix,
            DetectedNote next) {
        boolean compactGroup = prefix.size() >= 2;
        for (int k = 0; k < prefix.size() && compactGroup; k++) {
            DetectedNote member = detected.get(prefix.get(k));
            compactGroup =
                    GraceNoteOwnership.compactBeamedGraceHead(member, gray, width, height)
                            && next.head().area() > member.head().area() * 1.28f
                            && next.head().maxX() - next.head().minX() + 1
                                    > (member.head().maxX() - member.head().minX() + 1) * 1.10f
                            && (k == 0
                                    || UpperLedgerEvidence.graceStemsShareBeam(
                                            labels,
                                            gray,
                                            width,
                                            height,
                                            detected.get(prefix.get(k - 1)).head(),
                                            member.head(),
                                            member.staffGap()));
        }
        return compactGroup;
    }

    // Thick quarter rests can claim either or both bends as noteheads. Require
    // another independently proved rest in a different bar before committing.
    static List<ScoreRestEvent> repeatedHeavyTurns(List<DetectedNote> joined,
            List<ScoreNoteEvent> result, List<Component> heads, List<ScoreRestEvent> rests,
            CompactRestArbitration ownership, byte[] gray, byte[] raw, int w, int h) {
        if (joined.size() != result.size() || joined.size() > 1024 || gray == raw) return rests;
        var candidates = new ArrayList<RepeatedQuarterRestTurns.Pair>();
        for (int i = 0; i < joined.size(); i++) {
            var anchor = joined.get(i);
            var note = anchor.event();
            var mask = anchor.head();
            float gap = anchor.staffGap();
            boolean subdivision = note.articulations() == NoteOrnament.withTremolo(0, 1);
            if (note.stemDirection() != 0 || mask.area() > gap*gap || !ownership.mayRemove(mask)
                    || note != result.get(i) || !unmarkedTurn(subdivision ? note.withArticulations(0) : note))
                continue;
            boolean offset = !subdivision && opposedOpeningTurn(joined, anchor, gray, raw, w, h);
            if (!offset && (note.staffStep() < 1 || note.staffStep() > 3 || note.beamCount() > 2)) continue;
            float cy = offset ? mask.centerY() - .75f*gap
                    : RepeatedQuarterRestTurns.printedTurn(gray, raw, w, h, mask.centerX(), mask.centerY(), gap, true);
            if (!Float.isFinite(cy)) continue;
            boolean conflict = false;
            var lower = new RepeatedQuarterRestTurns.Turn(i, note, mask.centerX(), mask.centerY(), gap);
            var upper = lower;
            for (int j = 0; !offset && j < joined.size(); j++) {
                if (j == i) continue;
                var peer = joined.get(j);
                var event = peer.event();
                var body = peer.head();
                if (event.measureIndex() != note.measureIndex() || event.staffIndex() != note.staffIndex()
                        || Math.abs(body.centerX() - mask.centerX()) > 1.15f*gap) continue;
                float dx = (body.centerX() - mask.centerX()) / gap;
                if (upper != lower || dx < .08f || dx > .8f || body.centerY() >= cy
                        || cy - body.centerY() > 1.2f*gap || body.area() > gap*gap
                        || event.beamCount() > 2 || event.stemDirection() != 0 || !unmarkedTurn(event)
                        || !ownership.mayRemove(body) || result.get(j) != event) {
                    conflict = true;
                    break;
                }
                upper = new RepeatedQuarterRestTurns.Turn(j, event, body.centerX(), body.centerY(), gap);
            }
            if (conflict || subdivision && lower == upper || rests.stream().anyMatch(r ->
                    r.measureIndex() == note.measureIndex() && r.staffIndex() == note.staffIndex()
                            && (r.isFullMeasure() || Math.abs(r.positionInMeasure()-note.positionInMeasure()) < .06f)))
                continue;
            float position = (note.positionInMeasure() + upper.note().positionInMeasure()) / 2;
            candidates.add(new RepeatedQuarterRestTurns.Pair(lower, upper, new ScoreRestEvent(
                    note.measureIndex(), position, cy/h, 1.5f*gap/h, note.staffIndex(), note.staffCount(), 1)));
        }
        if (candidates.size() < 2) return rests;
        var removed = new java.util.BitSet();
        var all = new ArrayList<>(rests);
        for (var candidate : candidates) {
            if (candidates.stream().noneMatch(other -> other.rest().measureIndex() != candidate.rest().measureIndex()
                    && Math.abs(other.lower().gap() - candidate.lower().gap()) <= .18f*candidate.lower().gap()))
                continue;
            removed.set(candidate.lower().index());
            removed.set(candidate.upper().index());
            removePairedRuleSpecks(candidate, joined, result, ownership, gray, raw, w, h, removed);
            all.add(candidate.rest());
        }
        for (int i = removed.length()-1; i >= 0; i = removed.previousSetBit(i-1)) {
            heads.remove(joined.remove(i).head());
            result.remove(i);
        }
        return all;
    }

    private static boolean opposedOpeningTurn(List<DetectedNote> notes, DetectedNote anchor,
            byte[] gray, byte[] raw, int width, int height) {
        var note = anchor.event();
        int step = note.staffStep();
        if (note.staffCount() != 1 || note.beamCount() < 1 || note.beamCount() > 3
                || note.positionInMeasure() > .25f || step < -1 || step > 11 || step > 1 && step < 8)
            return false;
        var head = anchor.head();
        float gap = anchor.staffGap();
        if (!RepeatedQuarterRestTurns.offsetTurn(gray, raw, width, height, head.centerX(), head.centerY(), gap))
            return false;
        boolean opposite = false, follows = false;
        for (var peer : notes) {
            var event = peer.event();
            if (peer == anchor || event.measureIndex() != note.measureIndex()) continue;
            float dx = (peer.head().centerX() - head.centerX()) / gap;
            if (dx < -1.2f) continue;
            if (dx > 1.2f) {
                follows = true;
                continue;
            }
            float dy = (peer.head().centerY() - head.centerY()) / gap;
            if (opposite || Math.abs(dx) > .45f || Math.abs(event.positionInMeasure()
                    - note.positionInMeasure()) > ScoreNoteTiming.SAME_ONSET_POSITION
                    || event.staffCount() != 1 || event.kind() != ScoreNoteEvent.Kind.PITCHED
                    || event.visualSize() != ScoreNoteEvent.VisualSize.FULL || event.crossStaffBeam())
                return false;
            if (step <= 1) {
                if (dy > -3 || dy < -6 || event.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_WHOLE)
                    return false;
            } else if (dy < 3 || dy > 6 || event.beamCount() > 1
                    || attachedRawStem(gray, width, height, peer.head(), gap) == null) return false;
            opposite = true;
        }
        return opposite && follows;
    }

    // A shared printing defect can leave a shaftless fleck under the bottom
    // rule of both staves. Verify both before assigning the rest to its attack.
    private static void removePairedRuleSpecks(RepeatedQuarterRestTurns.Pair candidate,
            List<DetectedNote> joined, List<ScoreNoteEvent> result, CompactRestArbitration ownership,
            byte[] gray, byte[] raw, int w, int h, java.util.BitSet removed) {
        var rest = candidate.rest();
        if (rest.staffCount() != 2 || rest.staffIndex() != 1) return;
        int upper = -1, lower = -1;
        for (int i = 0; i < joined.size(); i++) {
            var note = joined.get(i);
            var event = note.event();
            var head = note.head();
            float gap = note.staffGap();
            float dx = (head.centerX() - candidate.lower().x()) / gap;
            if (event.measureIndex() != rest.measureIndex() || event.staffCount() != 2
                    || event.staffStep() != -1 || dx < .5f || dx > 2.25f || removed.get(i)
                    || !ownership.mayRemove(head) || result.get(i) != event || !unmarkedTurn(event)
                    || event.beamCount() != 0 || event.unbeamedDurationBeats() != 1
                    || event.stemDirection() != 0 || head.area() > .45f*gap*gap
                    || attachedRawStem(gray, w, h, head, gap) != null
                    || !RepeatedQuarterRestTurns.hangingSpeck(gray, raw, w, h,
                            head.centerX(), head.centerY(), gap)) continue;
            if (event.staffIndex() == 0 && upper == -1) upper = i;
            else if (event.staffIndex() == 1 && lower == -1) lower = i;
            else return;
        }
        if (upper < 0 || lower < 0 || Math.abs(joined.get(upper).head().centerX()
                - joined.get(lower).head().centerX()) > candidate.lower().gap()) return;
        removed.set(upper);
        removed.set(lower);
    }

    // A lower opening rest and two aligned rows provide a clock independent of
    // tiny masks on downstems. Reject any group with unsupported pulse geometry.
    static void registeredQuarterColumns(List<DetectedNote> joined, List<ScoreNoteEvent> result,
            List<Component> heads, List<ScoreRestEvent> rests, CompactRestArbitration ownership,
            byte[] gray, byte[] raw, int w, int h) {
        if (gray == null || raw == null || raw == gray || result.size() != joined.size()) return;
        for (var rest : rests) {
            if (rest.staffCount() != 2 || rest.staffIndex() != 1 || rest.durationBeats() != 1
                    || rest.positionInMeasure() > .32f || rest.kind() != ScoreRestEvent.Kind.LITERAL) continue;
            int fleck = openingRestFleck(joined, rest, gray, raw, w, h);
            if (fleck >= 0 && result.get(fleck) == joined.get(fleck).event()
                    && ownership.mayRemove(joined.get(fleck).head())) {
                heads.remove(joined.remove(fleck).head());
                result.remove(fleck);
                continue;
            }
            var upper = new ArrayList<Integer>();
            var lower = new ArrayList<Integer>();
            var chips = new java.util.BitSet();
            boolean valid = true;
            for (int i = 0; i < result.size(); i++) {
                var e = result.get(i);
                if (e.measureIndex() != rest.measureIndex()) continue;
                var n = joined.get(i);
                float gap = n.staffGap();
                var c = n.head();
                if (e != n.event() || e.staffCount() != 2 || e.tupletDivisor() != 1 || e.crossStaffBeam()
                        || e.kind() != ScoreNoteEvent.Kind.PITCHED || e.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || e.augmentationDots() != 0 || e.tiedFromPrevious() || e.boundaryTies() != 0
                        || e.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || e.unbeamedDurationBeats() > 1
                        || !(gap >= 10 && gap <= 26)) { valid = false; break; }
                if (c.area() >= gap * gap && c.maxX() - c.minX() >= 1.15f * gap && e.beamCount() <= 1
                        && e.stemDirection() <= 0) {
                    (e.staffIndex() == 0 ? upper : lower).add(i);
                } else if (c.area() < .88f * gap * gap && c.maxX() - c.minX() <= 1.16f * gap
                        && c.maxY() - c.minY() <= 1.08f * gap && unmarkedTurn(e) && ownership.mayRemove(c)) {
                    chips.set(i);
                } else { valid = false; break; }
            }
            if (!valid || upper.size() < 3 || upper.size() > 6 || lower.size() + 1 != upper.size()
                    || chips.isEmpty()) continue;
            float g = joined.get(upper.get(0)).staffGap();
            float start = joined.get(upper.get(0)).head().centerX();
            float spacing = (joined.get(upper.get(upper.size()-1)).head().centerX() - start) / (upper.size()-1);
            if (spacing < g * 4 || Math.abs(rest.positionInMeasure() - result.get(upper.get(0)).positionInMeasure()) > .08f)
                continue;
            var attacks = new ArrayList<Integer>(upper);
            attacks.addAll(lower);
            for (int j = 0; j < attacks.size(); j++) {
                var n = joined.get(attacks.get(j));
                int column = j < upper.size() ? j : j - upper.size() + 1;
                if (Math.abs(n.head().centerX() - start - column * spacing) > g
                        || !pairedPlainShaft(gray, raw, w, h, n)) { valid = false; break; }
            }
            if (!valid) continue;
            for (int j = chips.nextSetBit(0); j >= 0; j = chips.nextSetBit(j+1)) {
                var chip = joined.get(j);
                boolean shadow = false;
                for (int i : attacks) {
                    var n = joined.get(i);
                    if (chip.event().staffIndex() != n.event().staffIndex()) continue;
                    float dx = (n.head().centerX() - chip.head().centerX()) / n.staffGap();
                    float dy = (chip.head().centerY() - n.head().centerY()) / n.staffGap();
                    if (dx >= .20f && dx <= 1.22f && dy > .72f && dy < 6.8f) {
                        var shaft = attachedRawStem(gray, w, h, n.head(), n.staffGap());
                        if (shaft != null && Math.abs(shaft[0] - chip.head().centerX()) <= .43f * n.staffGap()
                                && chip.head().centerY() < shaft[1] + n.staffGap()) shadow = true;
                    }
                    if (chip.event().stemDirection() == 0 && chip.event().staffStep() == 0 && dx > 1.2f && dx < 2.3f
                            && dy > 1 && dy < 3 && attachedRawStem(gray,w,h,chip.head(),chip.staffGap()) == null
                            && attachedRawStem(raw,w,h,chip.head(),chip.staffGap()) == null) shadow = true;
                }
                if (!shadow) { valid = false; break; }
            }
            if (!valid) continue;
            for (int i : attacks) {
                var n = joined.get(i);
                if (n.event().beamCount() == 0) continue;
                var corrected = n.event().withBeamAndStem(0, -1, ScoreNoteEvent.DURATION_QUARTER);
                joined.set(i, new DetectedNote(corrected, n.head(), n.staffGap()));
                result.set(i, corrected);
            }
            for (int j = chips.length()-1; j >= 0; j = chips.previousSetBit(j-1)) {
                heads.remove(joined.remove(j).head());
                result.remove(j);
            }
        }
    }

    // A tiny mask on the outside of the bottom rule can be mistaken for a
    // pickup after a rest. Require two subsequent paired attacks and reject
    // any independent stem, full-sized body, or companion in its column.
    private static int openingRestFleck(List<DetectedNote> notes, ScoreRestEvent rest,
            byte[] gray, byte[] raw, int w, int h) {
        int candidate = -1, pairs = 0;
        float lastX = 0;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var e = n.event();
            if (e.measureIndex() != rest.measureIndex() || e.staffIndex() != 1) continue;
            var c = n.head();
            float g = n.staffGap();
            if (candidate < 0) {
                float delta = e.positionInMeasure() - rest.positionInMeasure();
                if (delta <= 0 || delta > .10f || e.staffCount() != 2 || e.staffStep() != -1
                        || e.stemDirection() != 0 || e.beamCount() != 0 || e.unbeamedDurationBeats() != 1
                        || !unmarkedTurn(e) || !(g >= 9 && g <= 28) || c.area() > .42f * g * g
                        || c.maxX() - c.minX() + 1 > .9f * g || c.maxY() - c.minY() + 1 > .9f * g
                        || attachedRawStem(gray, w, h, c, g) != null || attachedRawStem(raw, w, h, c, g) != null
                        || !taperedBelowRule(gray, w, h, c, g) || !taperedBelowRule(raw, w, h, c, g))
                    return -1;
                candidate = i;
                lastX = c.centerX();
                continue;
            }
            var fleck = notes.get(candidate);
            if (e.staffCount() != 2 || e.crossStaffBeam() || e.tupletDivisor() != 1
                    || c.centerX() - lastX < 2.5f * g || c.area() < g * g
                    || attachedRawStem(gray, w, h, c, g) == null || attachedRawStem(raw, w, h, c, g) == null)
                return -1;
            boolean aligned = false;
            for (var peer : notes) {
                if (peer.event().measureIndex() != rest.measureIndex() || peer.event().staffIndex() != 0) continue;
                if (Math.abs(peer.head().centerX() - fleck.head().centerX()) < 1.25f * g) return -1;
                if (Math.abs(peer.head().centerX() - c.centerX()) <= .55f * g && peer.head().area() >= g * g)
                    aligned = true;
            }
            if (!aligned) return -1;
            lastX = c.centerX();
            if (++pairs == 2) return candidate;
        }
        return -1;
    }

    // Do not count the horizontal rule as an oval's shoulder. The ink below
    // the mark must continue downwards while its right edge falls away.
    private static boolean taperedBelowRule(byte[] ink, int w, int h, Component c, float g) {
        int x = Math.round(c.centerX()), y = Math.round(c.centerY());
        if (x < g || y < g || x + g >= w || y + g >= h) return false;
        int span = Math.round(.45f * g), reach = Math.round(.75f * g);
        int dark = 0;
        for (int row = y; row <= y + span; row++)
            for (int col = x + span; col <= x + reach; col++)
                if ((ink[row * w + col] & 255) < 155) dark++;
        if (dark > .04f * g * g) return false;
        int tail = 0;
        for (int row = y + Math.round(.61f * g); row <= y + reach; row++)
            for (int col = x - span; col <= x + span; col++)
                if ((ink[row * w + col] & 255) < 155) tail++;
        return tail >= .055f * g * g;
    }

    private static boolean pairedPlainShaft(byte[] gray, byte[] raw, int width, int height, DetectedNote n) {
        var c = n.head();
        float gap = n.staffGap();
        for (var ink : List.of(gray, raw)) {
            int[] shaft = attachedRawStem(ink, width, height, c, gap);
            if (shaft == null || shaft[2] != 1 || shaft[1] < c.centerY() + 2.55f * gap
                    || shaft[0] < c.centerX() - gap || shaft[0] > c.centerX() - .27f * gap) return false;
            if (n.event().beamCount() == 0) continue;
            if (shaft[0] < 3.5f * gap || shaft[0] + 3.5f * gap >= width || shaft[1] + gap >= height) return false;
            // A downstem flag curls to the right. On the other side, probe
            // beyond the local annotation for a connecting beam.
            for (int side : new int[]{-1,1}) {
                int streak = 0;
                for (int y = Math.round(shaft[1] - 1.55f * gap); y < shaft[1] + .35f * gap; y++) {
                    int inkCount = 0;
                    int from = Math.round(.45f * gap);
                    int span = Math.round((side == 1 ? .4f : 2.25f) * gap);
                    for (int d = 0; d < span; d++)
                        if ((ink[y * width + shaft[0] + side * (from+d)] & 255) < 108) inkCount++;
                    streak = inkCount >= span * (side == 1 ? .63f : .90f) ? streak + 1 : 0;
                    if (streak > .39f * gap) return false;
                }
            }
        }
        return true;
    }

    static List<ScoreRestEvent> leadingRestTurns(List<DetectedNote> joined,
            List<ScoreNoteEvent> result, List<Component> heads, List<ScoreRestEvent> rests,
            CompactRestArbitration ownership, byte[] gray, byte[] raw, int w, int h) {
        if (joined.size() != result.size() || joined.size() > 1024) return rests;
        var removed = new java.util.BitSet();
        var added = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < joined.size(); i++) {
            var anchor = joined.get(i);
            var note = anchor.event();
            var mask = anchor.head();
            float gap = anchor.staffGap();
            if (note.staffCount() == 2 && note.staffIndex() == 1 && note.positionInMeasure() <= .25f
                    && note.staffStep() == 5 && note.stemDirection() == 0 && note.beamCount() > 0
                    && unmarkedTurn(note) && note == result.get(i) && ownership.mayRemove(mask)
                    && !removed.get(i)) {
                var rest = accentedLedgerEntrance(joined, result, rests, ownership, removed, i,
                        gray, raw, w, h);
                if (rest != null) added.add(rest);
                continue;
            }
            if (note.staffCount() != 2 || note.staffIndex() != 1 || note.positionInMeasure() > .25f
                    || note.staffStep() < 1 || note.staffStep() > 3
                    || note.beamCount() > 2 || !unmarkedTurn(note) || note != result.get(i)
                    || !ownership.mayRemove(mask) || removed.get(i)) continue;
            float x = mask.centerX();
            float cy = RepeatedQuarterRestTurns.openingTurn(gray, raw, w, h, x, mask.centerY(), gap);
            boolean registered = !Float.isFinite(cy);
            if (registered) cy = StaffRestSilhouette.registeredQuarter(gray, raw, w, h, x, mask.centerY(), gap);
            if (!Float.isFinite(cy)) continue;
            boolean split = false;
            boolean opposite = false, following = false, conflict = false;
            var local = new java.util.BitSet();
            local.set(i);
            for (int j = 0; j < joined.size(); j++) {
                if (j == i) continue;
                var peer = joined.get(j);
                var event = peer.event();
                if (event.measureIndex() != note.measureIndex()) continue;
                var body = peer.head();
                float dx = (body.centerX()-x)/gap;
                if (event.staffIndex() == 0 && Math.abs(dx) < (registered ? 1.45f : .8f) && attachedRawStem(gray, w, h, body, peer.staffGap()) != null)
                    opposite = true;
                if (event.staffIndex() == 1 && dx >= 3 && attachedRawStem(gray, w, h, body, peer.staffGap()) != null)
                    following = true;
                if (dx > 2.25f || dx < -.65f && event.staffIndex() == 0) continue;
                float g = peer.staffGap();
                if (event == result.get(j) && ownership.mayRemove(body) && unmarkedTurn(event)) {
                    if (event.staffIndex() == 1 && Math.abs(dx) < .5f
                            && body.centerY() < cy && cy-body.centerY() < .8f*gap && event.beamCount() <= 1) {
                        split = true;
                        local.set(j);
                        continue;
                    }
                    if (dx > .2f && event.beamCount() == 0
                            && event.unbeamedDurationBeats() == 1 && body.maxX()-body.minX()+1 <= .93f*g
                            && body.maxY()-body.minY()+1 <= .93f*g
                            && body.area() <= g*g*(event.staffIndex() == 0 ? .28f : .56f)
                            && attachedRawStem(gray, w, h, body, g) == null
                            && RepeatedQuarterRestTurns.hangingSpeck(gray,raw,w,h,body.centerX(),body.centerY(),g)) {
                        local.set(j);
                        continue;
                    }
                }
                if (event.staffIndex() == 1 && dx <= 1.05f) conflict = true;
            }
            if (registered && !split || !opposite || !following || conflict || rests.stream().anyMatch(r ->
                    r.measureIndex() == note.measureIndex() && r.staffIndex() == note.staffIndex()
                            && (r.isFullMeasure() || Math.abs(r.positionInMeasure()-note.positionInMeasure()) < .09f))) continue;
            removed.or(local);
            added.add(new ScoreRestEvent(note.measureIndex(),note.positionInMeasure(),cy/h,1.5f*gap/h,1,2,1));
        }
        if (removed.isEmpty()) return rests;
        for (int i = removed.length()-1; i >= 0; i = removed.previousSetBit(i-1)) {
            heads.remove(joined.remove(i).head());
            result.remove(i);
        }
        var all = new ArrayList<>(rests);
        all.addAll(added);
        return all;
    }

    private static ScoreRestEvent accentedLedgerEntrance(List<DetectedNote> joined,
            List<ScoreNoteEvent> result, List<ScoreRestEvent> rests, CompactRestArbitration ownership,
            java.util.BitSet removed, int first, byte[] gray, byte[] raw, int w, int h) {
        var anchor = joined.get(first);
        var note = anchor.event();
        int tip = -1, owner = -1;
        for (int j = 0; j < joined.size(); j++) {
            var event = joined.get(j).event();
            if (event.measureIndex() != note.measureIndex() || event.staffIndex() != 1) continue;
            if (j < first) return null;
            if (j == first) continue;
            if (tip < 0) tip = j;
            else { owner = j; break; }
        }
        if (owner < 0 || removed.get(tip) || removed.get(owner)) return null;
        var mark = joined.get(tip);
        var high = joined.get(owner);
        if (!ownership.mayRemove(mark.head()) || mark.event() != result.get(tip) || high.event() != result.get(owner)
                || mark.event().staffCount() != 2 || mark.event().staffStep() != 3 || mark.event().stemDirection() != 0
                || mark.event().beamCount() == 0 || !unmarkedTurn(mark.event()) || high.event().staffCount() != 2
                || high.event().staffStep() < 11 || high.event().stemDirection() > 0
                || high.event().beamCount() != 0 || high.event().unbeamedDurationBeats() != 1
                || !unmarkedTurn(high.event())) return null;
        for (var rest : rests)
            if (rest.measureIndex() == note.measureIndex() && rest.staffIndex() == 1
                    && (rest.isFullMeasure() || rest.positionInMeasure() <= high.event().positionInMeasure()))
                return null;
        float row = StaffRestSilhouette.accentedEntrance(gray, raw, w, h, anchor.staffGap(),
                anchor.head().centerX(), anchor.head().centerY(), mark.head().centerX(), mark.head().centerY(),
                high.head().centerX(), high.head().centerY());
        if (!Float.isFinite(row)) return null;
        var accented = high.event().withArticulations(NoteArticulation.ACCENT);
        result.set(owner, accented);
        joined.set(owner, new DetectedNote(accented, high.head(), high.staffGap()));
        removed.set(first);
        removed.set(tip);
        return new ScoreRestEvent(note.measureIndex(), note.positionInMeasure(), row/h, 2.5f*anchor.staffGap()/h, 1, 2, 1);
    }

    private static boolean unmarkedTurn(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !note.crossStaffBeam() && !note.tiedFromPrevious() && note.boundaryTies() == 0
                && note.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && note.augmentationDots() == 0 && note.articulations() == 0 && note.tupletDivisor() == 1;
    }

    /**
     * Invocation-local head identities, not early GRACE flags. This retains the existing sampled
     * beam heuristic; endpoint checks are not pixel closure.
     */
    static CompactRestArbitration compactPrefixRestOwnership(
            byte[] labels, byte[] gray, int width, int height, List<DetectedNote> detected) {
        List<Object> owned = new ArrayList<>();
        if (gray == null) return CompactRestArbitration.empty();
        for (int i = 0; i < detected.size(); i++) {
            DetectedNote first = detected.get(i);
            if (!(smallGraceHead(first)
                            || ChordAccidentalEvidence.roundedBeamedGraceHead(first, gray, width, height)
                            || GraceNoteOwnership.compactBeamedGraceHead(first, gray, width, height))
                    || attachedRawStem(gray, width, height, first.head(), first.staffGap() * .65f)
                            == null) continue;
            List<Integer> prefix = new ArrayList<>();
            prefix.add(i);
            DetectedNote previous = first;
            for (int j = i + 1; j < detected.size(); j++) {
                DetectedNote next = detected.get(j);
                if (next.event().measureIndex() != first.event().measureIndex()) break;
                if (next.event().staffIndex() != first.event().staffIndex()
                        || next.event().staffCount() != first.event().staffCount()) continue;
                float dx = next.head().centerX() - previous.head().centerX();
                if (dx < first.staffGap() * .65f
                        || dx > first.staffGap() * 2.8f
                        || Math.abs(next.head().centerY() - previous.head().centerY())
                                > first.staffGap() * 2.5f) break;
                if (smallGraceHead(next)
                        || ChordAccidentalEvidence.roundedBeamedGraceHead(next, gray, width, height)
                        || GraceNoteOwnership.compactBeamedGraceHead(next, gray, width, height)) {
                    if (attachedRawStem(gray, width, height, next.head(), next.staffGap() * .65f)
                            == null) break;
                    prefix.add(j);
                    previous = next;
                    continue;
                }
                if (GraceNoteOwnership.extendsMetricalBeam(labels, gray, width, height, detected, i)) break;
                boolean proved =
                        compactGraceGroup(labels, gray, width, height, detected, prefix, next);
                for (int k = 1; k < prefix.size() && proved; k++) {
                    DetectedNote a = detected.get(prefix.get(k - 1));
                    DetectedNote b = detected.get(prefix.get(k));
                    proved =
                            UpperLedgerEvidence.graceStemsShareBeam(
                                    labels, gray, width, height, a.head(), b.head(), b.staffGap(), true);
                }
                if (proved) for (int index : prefix) owned.add(detected.get(index).head());
                if (prefix.size() == 1
                        && smallGraceHead(first)
                        && first.event().beamCount() <= 1
                        && next.head().area() > first.head().area() * 1.65f
                        && next.head().maxX() - next.head().minX() + 1 > first.staffGap() * 1.05f
                        && CurvedFlagEvidence.openingGraceFlag(gray, width, height, first.head(), first.staffGap()))
                    owned.add(first.head());

                break;
            }
        }
        return CompactRestArbitration.proved(owned);
    }

    /** A short, independently flagged cue may be wider than the smallest grace-head envelope. */
    static boolean isolatedCompactSixteenth(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            DetectedNote cue, DetectedNote principal) {
        if (gray == null || !GraceNoteOwnership.compactDoubleBeamedGraceHead(cue)
                || principal.head().maxX() - principal.head().minX() + 1
                        < (cue.head().maxX() - cue.head().minX() + 1) * 1.35f
                || UpperLedgerEvidence.graceStemsShareBeam(labels, gray, width, height, cue.head(), principal.head(),
                        cue.staffGap(), true)) return false;
        int[] stem = attachedRawStem(gray, width, height, cue.head(), cue.staffGap() * .65f);
        if (stem == null || stem[2] >= 0 || cue.head().centerY() - stem[1] > cue.staffGap() * 2.65f)
            return false;
        return ShortDownstemGrace.upFlag(
                        gray, width, height, cue.head().centerX(), cue.head().centerY(), stem[0], cue.staffGap()) > 0
                && (source == null || source == gray || ShortDownstemGrace.upFlag(
                        source, width, height, cue.head().centerX(), cue.head().centerY(), stem[0], cue.staffGap()) > 0);
    }

    /** Two reduced notes with an independently printed three-rail cap form a grace pair. */
    static void markTriplyBeamedGracePairs(byte[] prepared, byte[] original, int width, int height,
            List<DetectedNote> notes, List<ScoreNoteEvent> events) {
        if (prepared == original || !sameRaster(prepared, original)) return;
        for (int i = 1; i + 2 < notes.size(); i++) {
            var a = notes.get(i);
            var e = events.get(i);
            float gap = a.staffGap();
            if (gap < 12 || gap > 27 || e.kind() != ScoreNoteEvent.Kind.PITCHED || e.beamCount() < 2
                    || e.tupletDivisor() != 1 || !reducedTripleGraceHead(a, gap)) continue;
            int j = GraceNoteOwnership.adjacentGraceVoiceIndex(notes, i, 1);
            int from = GraceNoteOwnership.adjacentGraceVoiceIndex(notes, i, -1);
            if (j < 0 || from < 0) continue;
            int after = GraceNoteOwnership.adjacentGraceVoiceIndex(notes, j, 1);
            if (after < 0) continue;
            var b = notes.get(j);
            var next = events.get(j);
            if (next.kind() != ScoreNoteEvent.Kind.PITCHED || next.beamCount() < 2
                    || next.tupletDivisor() != 1 || !reducedTripleGraceHead(b, gap)
                    || b.head().centerX() - a.head().centerX() < gap * 1.08f
                    || b.head().centerX() - a.head().centerX() > gap * 1.85f
                    || Math.abs(b.head().centerY() - a.head().centerY()) > gap * .90f) continue;
            var previous = notes.get(from);
            var principal = notes.get(after);
            float area = Math.max(a.head().area(), b.head().area());
            if (previous.head().area() < area * 1.85f || principal.head().area() < area * 1.85f
                    || !gapBetweenGraceOnsets(previous, a, gap) || !gapBetweenGraceOnsets(b, principal, gap))
                continue;
            var rails = pairedTripleGraceRails(prepared, original, width, height, a.head(), b.head(), gap);
            if (rails == null) continue;
            var grace = GraceNoteOwnership.asEngravedGrace(e, 3).withBeamDotsAndStem(3, 0, 1, 0);
            if (SlashedGraceFlagInk.crossesFirstPairedUpstem(prepared, original, width, height,
                    rails[0], rails[1], gap))
                grace = grace.withArticulations(grace.articulations() | NoteOrnament.GRACE_SLASH);
            events.set(i, grace);
            events.set(j, GraceNoteOwnership.asEngravedGrace(next, 3).withBeamDotsAndStem(3, 0, 1, 0));
        }
    }

    private static boolean reducedTripleGraceHead(DetectedNote head, float gap) {
        return head.head().area() <= gap * gap * .56f && head.head().maxX() - head.head().minX() + 1 <= gap * .80f
                && head.head().maxY() - head.head().minY() + 1 <= gap * .92f;
    }

    private static boolean gapBetweenGraceOnsets(DetectedNote a, DetectedNote b, float gap) {
        return b.head().centerX() - a.head().centerX() >= gap * .88f && b.head().centerX() - a.head().centerX() <= gap * 2.5f;
    }

    private static int[][] pairedTripleGraceRails(byte[] prepared, byte[] original, int width, int height,
            Component a, Component b, float gap) {
        int blank = Math.round(gap * .24f);
        var pa = attachedRawStem(prepared, width, height, a, gap * .65f, blank, 205);
        var pb = attachedRawStem(prepared, width, height, b, gap * .65f, blank, 205);
        var ra = attachedRawStem(original, width, height, a, gap * .65f, blank, 205);
        var rb = attachedRawStem(original, width, height, b, gap * .65f, blank, 205);
        if (pa == null || pb == null || ra == null || rb == null
                || pa[2] != -1 || pb[2] != -1 || ra[2] != -1 || rb[2] != -1
                || Math.abs(pa[0] - ra[0]) > gap * .15f || Math.abs(pb[0] - rb[0]) > gap * .15f
                || Math.abs(pa[1] - ra[1]) > gap * .18f || Math.abs(pb[1] - rb[1]) > gap * .18f
                || Math.abs(pa[1] - pb[1]) > gap * .52f) return null;
        int supported = 0;
        int radius = Math.max(1, Math.round(gap * .13f));
        for (float fraction : new float[] {.20f, .34f, .49f, .66f, .81f}) {
            int x = Math.round(pa[0] + (pb[0] - pa[0]) * fraction);
            float base = pa[1] + (pb[1] - pa[1]) * fraction;
            if (GraceNoteOwnership.tripleGraceRailColumn(prepared, width, height, x, base, gap, radius)
                    && GraceNoteOwnership.tripleGraceRailColumn(original, width, height, x, base, gap, radius))
                supported++;
        }
        return supported >= 4 ? new int[][] {pa, pb} : null;
    }

    /** A flag return and its own stem can divide a full-size head in the mask.
     * Require the full printed oval on that shaft and the two separated ribbons
     * in both planes before restoring the metrical sixteenth. */
    static int clippedMetricalFlag(DetectedNote note, byte[] gray, byte[] source,
            int width, int height) {
        var e = note.event();
        float gap = note.staffGap();
        if (!(gap >= 5 && gap <= 12) || gray == source || !sameRaster(gray, source)
                || gray.length != (long) width * height || !smallGraceHead(note)
                || note.head().area() > .5f * gap * gap || e.beamCount() != 0
                || e.kind() != ScoreNoteEvent.Kind.PITCHED || e.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || e.unbeamedDurationBeats() != 1 || e.articulations() != 0) return 0;
        for (int side = -1; side <= 1; side += 2) {
            if (e.stemDirection() == -side) continue;
            var shaft = PairedTremoloInk.stem(gray, width, height,
                    note.head().centerX(), note.head().centerY(), gap, side);
            if (shaft == null || side * (shaft.headY() - shaft.endY()) < 3f * gap
                    || side * (shaft.headY() - shaft.endY()) > 3.95f * gap) continue;
            float center = shaft.x() - side * .5f * gap;
            if (Math.abs(center - note.head().centerX()) > .32f * gap
                    || !LedgerSpaceOwnership.fullGraceCandidateInk(gray, width, height, center, note.head().centerY(), gap, 155)
                    || !LedgerSpaceOwnership.fullGraceCandidateInk(source, width, height, center, note.head().centerY(), gap, 155)) continue;
            var raw = PairedTremoloInk.stem(source, width, height,
                    note.head().centerX(), note.head().centerY(), gap, side);
            int minimum = Math.max(2, Math.round(.24f * gap));
            if (raw != null && Math.abs(shaft.x() - raw.x()) <= .15f * gap
                    && Math.abs(shaft.endY() - raw.endY()) <= .2f * gap
                    && PairedTremoloInk.doubleHook(gray, width, height, shaft, gap, side, minimum)
                    && PairedTremoloInk.doubleHook(source, width, height, raw, gap, side, minimum)) return side;
        }
        return 0;
    }
}
