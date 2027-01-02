// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BassLedgerEvidence.hookStripe;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

final class FragmentedHeadRecovery {
    private FragmentedHeadRecovery() {}

    // A whole pair of touching noteheads may be labelled as a symbol.
    // Recover it only inside a repeated chord with the same two rows
    // on either side and two continuing beams across the shared stem.
    // A tie shoulder or a beam stem can swallow the upper oval into a symbol mask.
    // Recover only ink on a complete common stem, at the height of a neighbouring chord.
    // On a tilted shared downstem the lower oval may be split between the
    // stem and note masks. Verify the filled side and clear outer margins
    // before the remaining small fragment can be mistaken for a slash.
    private static Component tiltedChordCore(Component top, byte[] labels, byte[] gray, byte[] raw,
            int w, int h, float gap, List<Component> heads, java.util.Set<Component> remove) {
        int x = Math.round(top.centerX()), y = Math.round(top.centerY());
        int row = y + Math.round(1.5f * gap);
        if (gap < 9 || gap > 22 || y + 3.6f * gap >= h || labels[y*w+x] != OmrMeasurePostProcessor.NOTEHEAD
                || labels[row*w+x+Math.round(.36f*gap)] != OmrMeasurePostProcessor.NOTEHEAD) return null;
        int cx = x + Math.round(.17f * gap);
        int rx = Math.round(.43f*gap), ry = Math.round(.27f*gap);
        int notes = 0, shaft = 0, dark = 0, outside = 0;
        for (int j = row-ry; j <= row+ry; j++) {
            for (int i = cx-rx; i <= cx+rx; i++) {
                int p = j*w+i;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD) notes++;
                if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) shaft++;
                if ((gray[p]&255) < 105 && (raw[p]&255) < 105) dark++;
            }
            int dx = Math.round(.90f*gap);
            int l = j*w+cx-dx, r = j*w+cx+dx;
            if ((gray[l]&255)>155 && (gray[r]&255)>155 && (raw[l]&255)>100 && (raw[r]&255)>100) outside++;
        }
        int area = (2*rx+1)*(2*ry+1);
        if (notes < .24f*area || shaft < .24f*area || dark < .94f*area || outside < ry) return null;
        boolean attached = false;
        for (int dx = Math.round(.35f*gap); dx <= .62f*gap; dx++) {
            int hits = 0, stem = 0;
            for (int j = 0; j <= 3.2f*gap; j++) {
                int p = (y+j)*w+x-dx;
                if ((gray[p]&255) < 155 && (raw[p]&255) < 120) hits++;
                if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) stem++;
            }
            if (hits >= 2.9f*gap && stem >= 1.65f*gap) attached = true;
        }
        if (!attached) return null;
        Component fragment = null;
        for (var n : heads) {
            if (Math.abs(n.centerX()-cx) > .9f*gap || Math.abs(n.centerY()-row) > .64f*gap
                    || n.area() < .07f*gap*gap) continue;
            if (fragment != null || n.area() < .21f*gap*gap || n.area() > .58f*gap*gap
                    || n.centerX()-x < .32f*gap || n.centerX()-x > .6f*gap
                    || Math.abs(n.centerY()-row) > .28f*gap || remove.contains(n)) return null;
            fragment = n;
        }
        if (fragment == null) return null;
        remove.add(fragment);
        rx = Math.round(.58f*gap);
        ry = Math.round(.44f*gap);
        return new Component((2*rx+1)*(2*ry+1)*3/4,cx-rx,cx+rx,row-ry,row+ry,cx,row);
    }

    static void recoverFragmentedAndFadedHeads(
            byte[] labels, byte[] gray, byte[] annotationGray, int width, int height,
            List<Staff> staffs, List<Component> rawHeadComponents,
            List<Component> recoveredFadedHeads, List<Component> recoveredFilledFragmentHeads) {
        for (int first = 0; first < rawHeadComponents.size(); first++) {
            Component a = rawHeadComponents.get(first);
            Staff owner = nearestHeadStaff(staffs, a.centerY());
            if (owner == null) continue;
            for (int second = first + 1; second < rawHeadComponents.size(); second++) {
                Component b = rawHeadComponents.get(second);
                if (ClosedHeadFragmentJoiner.tooFar(
                        a.centerX() - b.centerX(), a.centerY() - b.centerY(), owner.gap)) continue;
                ClosedHeadFragmentJoiner.Box joined =
                        ClosedHeadFragmentJoiner.join(
                                gray,
                                annotationGray,
                                width,
                                height,
                                owner.gap,
                                new ClosedHeadFragmentJoiner.Box(
                                        a.minX(), a.minY(), a.maxX(), a.maxY(), a.centerX(), a.centerY()),
                                new ClosedHeadFragmentJoiner.Box(
                                        b.minX(), b.minY(), b.maxX(), b.maxY(), b.centerX(), b.centerY()));
                if (joined == null) continue;
                Component replacement =
                        new Component(
                                a.area() + b.area(),
                                joined.left(),
                                joined.right(),
                                joined.top(),
                                joined.bottom(),
                                joined.x(),
                                joined.y());
                recoveredFilledFragmentHeads.remove(a);
                recoveredFilledFragmentHeads.remove(b);
                if (joined.filled()) recoveredFilledFragmentHeads.add(replacement);
                rawHeadComponents.set(first, replacement);
                rawHeadComponents.remove(second);
                a = replacement;
                second--;
            }
        }
        for (Component seed : List.copyOf(rawHeadComponents)) {
            Staff owner = nearestHeadStaff(staffs, seed.centerY());
            if (owner == null
                    || seed.area() < 3
                    || seed.area() > owner.gap * owner.gap * .2f
                    || seed.maxX() - seed.minX() + 1 > owner.gap * .65f
                    || seed.maxY() - seed.minY() + 1 > owner.gap * .65f) continue;
            var recovered =
                    SeededWholeHeadRecovery.recover(
                            gray, width, height, owner.gap, seed.centerX(), seed.centerY());
            if (recovered == null) continue;
            if (rawHeadComponents.stream()
                    .anyMatch(
                            existing ->
                                    existing.area() >= owner.gap * owner.gap * .3f
                                            && Math.abs(existing.centerX() - recovered.x())
                                                    < owner.gap * .8f
                                            && Math.abs(existing.centerY() - recovered.y())
                                                    < owner.gap * .65f)) continue;
            rawHeadComponents.removeIf(
                    existing ->
                            existing.area() < owner.gap * owner.gap * .2f
                                    && existing.centerX() >= recovered.left()
                                    && existing.centerX() <= recovered.right()
                                    && existing.centerY() >= recovered.top()
                                    && existing.centerY() <= recovered.bottom());
            Component head =
                    new Component(
                            recovered.area(),
                            recovered.left(),
                            recovered.right(),
                            recovered.top(),
                            recovered.bottom(),
                            recovered.x(),
                            recovered.y());
            rawHeadComponents.add(head);
            recoveredFadedHeads.add(head);
        }
        for (Staff staff : staffs)
            for (FadedNoteheadRecovery.Head recovered :
                    FadedNoteheadRecovery.find(
                            labels,
                            gray,
                            width,
                            height,
                            staff.gap,
                            Math.round(staff.top - staff.gap),
                            Math.round(staff.bottom + staff.gap))) {
                float x = (recovered.left() + recovered.right()) * .5f,
                        y = (recovered.top() + recovered.bottom()) * .5f;
                if (rawHeadComponents.stream()
                        .anyMatch(
                                head ->
                                        Math.abs(head.centerX() - x) < staff.gap * .8f
                                                && Math.abs(head.centerY() - y) < staff.gap * .65f))
                    continue;
                Component head =
                        new Component(
                                (recovered.right() - recovered.left() + 1)
                                        * (recovered.bottom() - recovered.top() + 1),
                                recovered.left(),
                                recovered.right(),
                                recovered.top(),
                                recovered.bottom(),
                                x,
                                y);
                if (LedgerSpaceOwnership.recoveredHookPocket(labels, gray, annotationGray, width, height, head, rawHeadComponents, staff.gap))
                    continue;
                rawHeadComponents.add(head);
                recoveredFadedHeads.add(head);
                // The recovery requires contrasted gray fill, not a white hollow counter.
                recoveredFilledFragmentHeads.add(head);
            }
        restoreSymbolOvals(rawHeadComponents, recoveredFilledFragmentHeads, staffs, labels,
                gray, annotationGray, width, height);
        for (Staff staff : staffs)
            for (ShadedNoteheadRecovery.Head recovered :
                    ShadedNoteheadRecovery.find(
                            labels,
                            gray,
                            width,
                            height,
                            staff.gap,
                            Math.round(staff.top - staff.gap * 2),
                            Math.round(staff.bottom + staff.gap * 2))) {
                float x = recovered.centerX(), y = recovered.centerY();
                Component existing = null;
                for (Component head : rawHeadComponents)
                    if (Math.abs(head.centerX() - x) < staff.gap * .8f
                            && Math.abs(head.centerY() - y) < staff.gap * .65f) {
                        existing = head;
                        break;
                    }
                if (existing != null) {
                    if (existing.area() >= staff.gap * staff.gap * .55f
                            || existing.maxX() - existing.minX() + 1 >= staff.gap * .95f
                                    && existing.maxY() - existing.minY() + 1 >= staff.gap * .6f)
                        continue;
                    rawHeadComponents.remove(existing);
                    recoveredFadedHeads.remove(existing);
                    recoveredFilledFragmentHeads.remove(existing);
                }
                // One printed oval can have two disjoint, individually small mask
                // islands. Consume only fragments wholly enclosed by that proven
                // oval; a nearby separate note keeps its own noncontained bounds.
                List<Component> enclosedFragments = new ArrayList<>();
                for (Component fragment : rawHeadComponents)
                    if (fragment.area() < staff.gap * staff.gap * .55f
                            && fragment.minX() >= recovered.left() - 1
                            && fragment.maxX() <= recovered.right() + 1
                            && fragment.minY() >= recovered.top() - 1
                            && fragment.maxY() <= recovered.bottom() + 1
                            && Math.abs(fragment.centerX() - x) < staff.gap * .8f
                            && Math.abs(fragment.centerY() - y) < staff.gap * .65f)
                        enclosedFragments.add(fragment);
                rawHeadComponents.removeAll(enclosedFragments);
                recoveredFadedHeads.removeAll(enclosedFragments);
                recoveredFilledFragmentHeads.removeAll(enclosedFragments);
                Component head =
                        new Component(
                                (recovered.right() - recovered.left() + 1)
                                        * (recovered.bottom() - recovered.top() + 1),
                                recovered.left(),
                                recovered.right(),
                                recovered.top(),
                                recovered.bottom(),
                                x,
                                y);
                rawHeadComponents.add(head);
                recoveredFadedHeads.add(head);
                recoveredFilledFragmentHeads.add(head);
            }
    }

    private static void restoreSymbolOvals(List<Component> heads, List<Component> filled, List<Staff> staffs,
            byte[] labels, byte[] ink, byte[] raw, int w, int h) {
        if (ink == raw || !sameRaster(ink,raw) || !sameRaster(labels,ink)
                || ink.length != (long)w*h || heads.size()>4096) return;
        var add = new ArrayList<Component>();
        var remove = new java.util.HashSet<Component>();
        for (var low : heads) {
            Staff staff=nearestHeadStaff(staffs,low.centerY());
            if (staff==null || staff.count!=1 || !(staff.gap>=8 && staff.gap<=26)) continue;
            float g=staff.gap;
            if (onStackRail(low,heads,labels,ink,raw,w,h,g)) { remove.add(low); continue; }
            if (addSymbolThird(heads, add, remove, labels, ink, raw, w, h, low, g)) continue;
            if (markedUpper(heads, add, low, labels, ink, raw, w, h, g)) continue;
            if (low.area()<.65f*g*g || low.maxY()-low.minY()>1.32f*g || low.maxX()-low.minX()<.88f*g
                    || low.maxX()-low.minX()>1.61f*g || low.centerY()<5.8f*g || low.centerY()>=h-g
                    || low.centerX()<2*g || low.centerX()>=w-2*g) continue;
            int x=Math.round(low.centerX()), y=Math.round(low.centerY()-1.5f*g);
            var tilted = tiltedChordCore(low, labels, ink, raw, w, h, g, heads, remove);
            if (tilted != null) add.add(tilted);
            if (lowerSymbolHead(labels, ink, raw, w, h, x, Math.round(low.centerY()), g)) {
                int row = Math.round(low.centerY()) + Math.round(2*g);
                int rx = Math.round(.54f*g), ry = Math.round(.43f*g);
                var fragments = heads.stream().filter(n -> Math.abs(n.centerX()-x)<.75f*g
                        && Math.abs(n.centerY()-row)<.65f*g).toList();
                if ((fragments.isEmpty() || fragments.size() <= 2
                        && fragments.stream().allMatch(n -> n.area() < .12f*g*g && n.maxX()-n.minX() < .48f*g
                                && n.maxY()-n.minY() < .48f*g)
                        && signedSymbolOval(labels, ink, raw, w, x, Math.round(low.centerY()), row, g))
                        && add.stream().noneMatch(n -> Math.abs(n.centerX()-x)<.75f*g && Math.abs(n.centerY()-row)<.65f*g)) {
                    remove.addAll(fragments);
                    add.add(new Component((2*rx+1)*(2*ry+1)*3/4, x-rx, x+rx, row-ry, row+ry, x, row));
                }
            }
            if (labels[y*w+x]!=OmrMeasurePostProcessor.SYMBOL) continue;
            Component peer=null, tip=null;
            boolean occupied=false;
            for (var n:heads) {
                if (Math.abs(n.centerY()-y)>.55f*g) continue;
                float dx=Math.abs(n.centerX()-x);
                if (dx<.75f*g) {
                    if (tip!=null || n.area()>.2f*g*g || n.maxY()-n.minY()>.6f*g || n.maxX()-n.minX()>.68f*g) {
                        occupied=true;
                        break;
                    }
                    tip=n;
                } else if (dx>=1.55f*g && dx<=2.3f*g && n.area()>=.65f*g*g && Math.abs(n.centerY()-y)<.45f*g)
                    peer=n;
            }
            if (occupied || peer==null) continue;
            boolean chord=false;
            for (var n:heads)
                if (Math.abs(n.centerX()-peer.centerX())<.22f*g && Math.abs(n.centerY()-low.centerY())<.3f*g
                        && n.area()>=.65f*g*g) { chord=true; break; }
            if (!chord) continue;
            y=Math.round(peer.centerY());
            int rx=Math.round(.58f*g), ry=Math.round(.42f*g);
            if (tip!=null && (tip.minX()<x-rx-1 || tip.maxX()>x+rx+1 || tip.minY()<y-ry-1 || tip.maxY()>y+ry+1)) continue;
            if (!symbolOval(labels,ink,raw,w,x,y,rx,ry)) continue;
            var top=new Component((2*rx+1)*(2*ry+1)*3/4,x-rx,x+rx,y-ry,y+ry,x,y);
            if (FlaggedDyadRails.fittedDyadShaft(ink,raw,w,h,top,low,g,32)==null) continue;
            if (tip!=null) remove.add(tip);
            add.add(top);
        }
        if (!remove.isEmpty()) { heads.removeAll(remove); filled.removeAll(remove); }
        heads.addAll(add);
        filled.addAll(add);
    }

    // A third touching a tie shoulder can lose the entire top oval to
    // a SYMBOL component. Confirm a neighboring intact stack, two dark
    // bodies and the common right-hand shaft before restoring its mask.
    static boolean stackedSymbolThird(byte[] labels, byte[] ink, byte[] raw, int w, int h,
            int x, int y, float g) {
        if (g < 8 || g > 26 || x < g || x >= w-g || y < 4*g || y >= h-g
                || labels[y*w+x] != OmrMeasurePostProcessor.NOTEHEAD) return false;
        int top = y-Math.round(g);
        if (!symbolOval(labels,ink,raw,w,x,top,Math.round(.36f*g),Math.round(.24f*g))) return false;
        int shaft = 0, dark = 0;
        for (int j = y-Math.round(3*g); j <= y; j++) {
            for (int i = Math.round(.41f*g); i <= .78f*g; i++) {
                int at = j*w+x+i;
                if ((ink[at]&255)<140 && (raw[at]&255)<145) { shaft++; break; }
            }
        }
        if (shaft < 2.78f*g) return false;
        int radius = Math.round(.34f*g);
        for (int i = -radius; i <= radius; i++)
            for (int j = -radius; j <= radius; j++) {
                int at = (y+j)*w+x+i;
                if ((ink[at]&255)<145 && (raw[at]&255)<145) dark++;
            }
        return dark >= .78f*(2*radius+1)*(2*radius+1);
    }

    private static boolean addSymbolThird(List<Component> heads, List<Component> add,
            java.util.Set<Component> remove, byte[] labels, byte[] ink, byte[] raw,
            int w, int h, Component low, float g) {
        int x = Math.round(low.centerX()), y = Math.round(low.centerY());
        if (low.area() < .54f*g*g || low.maxY()-low.minY() > 1.25f*g || low.maxX()-low.minX() > 1.55f*g
                || !stackedSymbolThird(labels,ink,raw,w,h,x,y,g)) return false;
        Component tip = null;
        boolean stack = false;
        for (var n : heads) {
            float dx = Math.abs(x-n.centerX());
            if (dx < .75f*g && Math.abs(n.centerY()-y+g) < .6f*g) {
                if (tip != null || n.area() > .22f*g*g || n.maxY()-n.minY() > .7f*g) return false;
                tip = n;
            } else if (dx >= 1.55f*g && dx <= 4.25f*g && Math.abs(n.centerY()-y+.5f*g) < .38f*g
                    && n.area() >= 1.25f*g*g && n.maxY()-n.minY() >= 1.52f*g && n.maxY()-n.minY() <= 2.4f*g
                    && n.maxX()-n.minX() < 1.7f*g) stack = true;
        }
        if (!stack) return false;
        int rx = Math.round(.55f*g), ry = Math.round(.42f*g), top = y-Math.round(g);
        add.add(new Component((2*rx+1)*(2*ry+1)*3/4,x-rx,x+rx,top-ry,top+ry,x,top));
        if (tip != null) remove.add(tip);
        return true;
    }

    // A partial backward rail at the end of a beamed run may form
    // a compact head mask on a rule. Require a thick uninterrupted
    // primary rail, its end stem, and two intact third stacks below.
    static boolean backwardStackRail(byte[] labels, byte[] ink, byte[] raw, int w, int h,
            int x, int y, float g) {
        if (g < 9 || g > 24 || x < 3*g || x >= w-2*g || y < 2*g || y >= h-4*g) return false;
        int rail = 0, longest = 0;
        for (int j = y-Math.round(1.3f*g); j <= y-.45f*g; j++) {
            int count = 0, right = 0;
            for (int i = 0; i <= Math.round(1.8f*g); i++) {
                int at = j*w+x-i;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL && (ink[at]&255)<135 && (raw[at]&255)<145)
                    count++;
            }
            for (int i = Math.round(.65f*g); i <= 1.1f*g; i++)
                if ((ink[j*w+x+i]&255)<135) right++;
            rail = count >= 1.48f*g && right == 0 ? rail+1 : 0;
            longest = Math.max(longest,rail);
        }
        if (longest < .36f*g) return false;
        for (int i=Math.round(.21f*g); i<=.51f*g; i++) {
            int shaft=0, stem=0;
            for (int j=y-Math.round(.86f*g); j<=y+1.55f*g; j++) {
                int at=j*w+x+i;
                if ((ink[at]&255)<140 && (raw[at]&255)<145) shaft++;
                if (labels[at]==OmrMeasurePostProcessor.STEM_OR_REST) stem++;
            }
            if (shaft>=2.18f*g && stem>=.73f*g) return true;
        }
        return false;
    }

    private static boolean onStackRail(Component tip, List<Component> heads,
            byte[] labels, byte[] ink, byte[] raw, int w, int h, float g) {
        if (tip.area() < .16f*g*g || tip.area() > .46f*g*g || tip.maxX()-tip.minX() > .88f*g
                || tip.maxY()-tip.minY() > .75f*g || !backwardStackRail(labels,ink,raw,w,h,
                        Math.round(tip.centerX()),Math.round(tip.centerY()),g)) return false;
        boolean below=false, prior=false;
        for (var n:heads) {
            float dy = n.centerY()-tip.centerY(), dx = tip.centerX()-n.centerX();
            if (dy < 1.82f*g || dy > 2.54f*g || n.area() < 1.35f*g*g
                    || n.maxY()-n.minY() < 1.62f*g || n.maxY()-n.minY() > 2.45f*g || n.maxX()-n.minX() > 1.65f*g) continue;
            if (dx >= 0 && dx <= .48f*g) below=true;
            if (dx >= 1.7f*g && dx <= 2.8f*g) prior=true;
        }
        return below && prior;
    }

    // A marked repetition can absorb the upper head into the slash's
    // symbol mask. Use the adjacent dyad's spacing and require the
    // complete shaft, distinct body and paired staccatos on both views.
    private static boolean markedUpper(List<Component> heads, List<Component> add, Component low,
            byte[] labels, byte[] ink, byte[] raw, int w, int h, float gap) {
        int x = Math.round(low.centerX()), y = Math.round(low.centerY());
        if (y < 6*gap || y >= h-2*gap || x < 2*gap || x >= w-3*gap
                || low.area() < .7f*gap*gap || low.maxY()-low.minY() > 1.45f*gap
                || labels[(y-Math.round(2.5f*gap))*w+x] != OmrMeasurePostProcessor.SYMBOL
                || !FlaggedDyadRests.twinStaccatos(ink,w,h,x,y,gap) || !FlaggedDyadRests.twinStaccatos(raw,w,h,x,y,gap)) return false;
        Component next = null;
        for (var n:heads) {
            float dx = n.centerX()-x;
            if (Math.abs(dx)<.78f*gap && Math.abs(y-n.centerY()-2.5f*gap)<.6f*gap && n.area()>.10f*gap*gap) return false;
            if (dx < 3*gap || dx > 5*gap || Math.abs(n.centerY()-y)>.28f*gap || n.area()<.65f*gap*gap) continue;
            if (next != null) return false;
            next = n;
        }
        if (next == null) return false;
        for (var n:heads) {
            float g = (next.centerY()-n.centerY())/2.5f;
            if (Math.abs(n.centerX()-next.centerX())>.24f*gap || n.area()<.65f*gap*gap
                    || Math.abs(g-gap)>.09f*gap) continue;
            int top = y-Math.round(2.5f*g);
            if (!markedBody(labels,ink,raw,w,h,x,top,g)) return false;
            int rx = Math.round(.55f*g), ry = Math.round(.42f*g);
            add.add(new Component((2*rx+1)*(2*ry+1)*3/4,x-rx,x+rx,top-ry,top+ry,x,top));
            return true;
        }
        return false;
    }

    static boolean markedBody(byte[] labels, byte[] ink, byte[] raw, int w, int h, int x, int y, float g) {
        if (g<8 || g>26 || x<2*g || x>=w-2*g || y<4*g || y>=h-3*g
                || !symbolOval(labels,ink,raw,w,x,y,Math.round(.4f*g),Math.round(.29f*g))) return false;
        for (int i=Math.round(.4f*g);i<=.74f*g;i++) {
            int stem = 0;
            for (int j=y-Math.round(2.75f*g); j<=y+2.4f*g; j++) {
                int at = j*w+x+i;
                if ((ink[at]&255)<145 && (raw[at]&255)<145) stem++;
            }
            if (stem<4.72f*g) continue;
            for (int u=x+i-1; u<=x+i+1; u++)
                if (FlaggedDyadRests.slashedRepeat(ink,w,h,u,y,g) && FlaggedDyadRests.slashedRepeat(raw,w,h,u,y,g)) return true;
        }
        return false;
    }

    // In an unfolding dyad the lower oval may have a generic symbol
    // label. Require a separate dense body, a long shared shaft, and
    // independent notehead labels at the neighboring chord.
    // Two small note fragments can remain inside a full symbol oval. The
    // opposing signs independently establish both pitch rows on a common stem.
    private static boolean signedSymbolOval(byte[] labels, byte[] ink, byte[] raw,
            int w, int x, int y, int low, float g) {
        if (x < 3.2f * g) return false;
        int tips = 0;
        for (int j = -Math.round(.3f*g); j <= .3f*g; j++)
            for (int i = -Math.round(.42f*g); i <= .42f*g; i++)
                if (labels[(low+j)*w+x+i] == OmrMeasurePostProcessor.NOTEHEAD) tips++;
        if (tips < .055f*g*g) return false;
        for (int row : new int[] {y, low}) {
            int first = -1, last = -1;
            float offset = row == y ? 1 : 2;
            for (int dx = Math.round(offset*g); dx <= (offset+1)*g; dx++) {
                int hits = 0;
                for (int j = -Math.round(.95f*g); j <= .95f*g; j++) {
                    int at = (row+j)*w+x-dx;
                    if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY
                            && (ink[at]&255) < 155 && (raw[at]&255) < 155) hits++;
                }
                if (hits >= 1.54f*g) {
                    if (first < 0) first = dx;
                    last = dx;
                }
            }
            if (last - first < .4f*g) return false;
        }
        return true;
    }

    static boolean lowerSymbolHead(byte[] labels, byte[] ink, byte[] raw, int w, int h,
            int x, int y, float g) {
        int low = y + Math.round(2*g);
        if (x < 3*g || x >= w-g || y < g || y >= h-4*g || g < 8 || g > 26
                || labels[low*w+x] != OmrMeasurePostProcessor.SYMBOL
                || labels[y*w+x] != OmrMeasurePostProcessor.NOTEHEAD
                || !symbolOval(labels, ink, raw, w, x, low, Math.round(.4f*g), Math.round(.29f*g))) return false;
        boolean neighbor = false;
        for (int dx = Math.round(1.45f*g); dx < 2.5f*g; dx++) {
            int at = y*w+x-dx;
            if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD
                    && labels[at+Math.round(1.5f*g)*w] == OmrMeasurePostProcessor.NOTEHEAD) {
                neighbor = true;
                break;
            }
        }
        if (!neighbor && !signedSymbolOval(labels, ink, raw, w, x, y, low, g)) return false;
        for (int dx = Math.round(.37f*g); dx <= .77f*g; dx++) {
            int stem = 0, semantic = 0;
            for (int j = 0; j <= Math.round(3.3f*g); j++) {
                int at = (y+j)*w+x-dx;
                if ((ink[at]&255) < 155 && (raw[at]&255) < 155) stem++;
                if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST) semantic++;
            }
            if (stem >= 2.95f*g && semantic >= 1.15f*g) return true;
        }
        return false;
    }

    static boolean symbolOval(byte[] labels, byte[] ink, byte[] raw, int w, int x, int y, int rx, int ry) {
        int symbols=0, dark=0;
        for(int j=y-ry;j<=y+ry;j++)
            for(int i=x-rx;i<=x+rx;i++) {
                int p=j*w+i;
                if(labels[p]==OmrMeasurePostProcessor.SYMBOL) symbols++;
                if((ink[p]&255)<145 && (raw[p]&255)<145) dark++;
            }
        int area=(rx*2+1)*(ry*2+1);
        return symbols>=.65f*area && dark>=.86f*area;
    }

    private static void recoverInteriorDyad(Component mark, List<Component> heads, float gap,
            byte[] labels, byte[] gray, byte[] raw, int w, int h, List<Component> filled) {
        if (!(gap >= 8 && gap <= 25) || gray == raw || mark.minY() < 5 * gap
                || mark.minX() < 3 * gap || mark.maxX() + 3 * gap >= w
                || mark.maxY() - mark.minY() < gap * 1.65f || mark.maxY() - mark.minY() > gap * 2.45f
                || mark.maxX() - mark.minX() > gap * 1.7f || mark.area() < gap * gap * 1.4f) return;
        int mid = (mark.maxY() + mark.minY()) / 2;
        var top = ComponentExtraction.componentSlice(labels, w, mark, mark.minY(), mid, null, false, OmrMeasurePostProcessor.SYMBOL);
        var low = ComponentExtraction.componentSlice(labels, w, mark, mid + 1, mark.maxY(), null, false, OmrMeasurePostProcessor.SYMBOL);
        if (top == null || low == null || Math.abs(top.centerX() - low.centerX()) > .3f * gap
                || Math.abs(low.centerY() - top.centerY() - gap) > .22f * gap) return;
        float topLeft = Float.NEGATIVE_INFINITY, lowLeft = Float.NEGATIVE_INFINITY;
        float topRight = Float.POSITIVE_INFINITY, lowRight = Float.POSITIVE_INFINITY;
        for (var peer : heads) {
            float dx = peer.centerX() - mark.centerX();
            if (Math.abs(dx) > 3.6f * gap || Math.abs(peer.centerY() - mark.centerY()) > gap) continue;
            if (Math.abs(dx) < 1.55f * gap) return;
            if (Math.abs(peer.centerY() - top.centerY()) < .32f * gap) {
                if (dx < 0) topLeft = Math.max(topLeft, dx);
                else topRight = Math.min(topRight, dx);
            } else if (Math.abs(peer.centerY() - low.centerY()) < .32f * gap) {
                if (dx < 0) lowLeft = Math.max(lowLeft, dx);
                else lowRight = Math.min(lowRight, dx);
            }
        }
        if (!(Math.abs(topLeft - lowLeft) < .32f * gap && Math.abs(topRight - lowRight) < .32f * gap)
                || FlaggedDyadRails.fittedDyadShaft(gray, raw, w, h, top, low, gap, 32, 2.25f) == null) return;
        if (!FilledSparseBeamHead.completeInterior(gray, w, h, top.centerX(), top.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, w, h, top.centerX(), top.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(gray, w, h, low.centerX(), low.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, w, h, low.centerX(), low.centerY(), gap)) return;
        // Short stems can put the lower rail barely one space above the head.
        int stem = Math.round(top.centerX() + .5f * gap);
        for (int side = -1; side <= 1; side += 2) {
            int good = 0;
            for (int k = 8; k <= 15; k++) {
                int x = stem + side * Math.round(.1f * gap * k);
                if (FlaggedDyadRails.twoDyadBands(gray, raw, w, x, top.centerY(), gap, 100, 1.15f)) good++;
            }
            if (good < 5) return;
        }
        heads.add(top);
        heads.add(low);
        filled.add(top);
        filled.add(low);
    }

    static void recoverSymbolDyads(List<Component> symbols, List<Component> heads, List<Staff> staffs,
            byte[] labels, byte[] gray, byte[] raw, int w, int h, List<Component> filled) {
        if (!sameRaster(gray, raw) || labels == null) return;
        for (var lower : symbols) {
            if (lower.area() < 68 || lower.area() > 981 || lower.maxX()-lower.minX() < 9) continue;
            var staff = nearestHeadStaff(staffs, lower.centerY());
            if (staff != null && staff.count == 1)
                recoverInteriorDyad(lower, heads, staff.gap, labels, gray, raw, w, h, filled);
            if (staff == null || staff.count != 2 || staff.index != 1) continue;
            float gap = staff.pitchGap;
            if (symbolStackFoot(lower, heads, staffs, staff, labels, gray, raw, w, h)) {
                heads.add(lower);
                filled.add(lower);
                continue;
            }
            if (gap < 10 || gap > 26 || lower.area() < .68f*gap*gap || lower.area() > 1.45f*gap*gap
                    || lower.maxX()-lower.minX() < .95f*gap || lower.maxX()-lower.minX() > 1.55f*gap
                    || lower.maxY()-lower.minY() < .74f*gap || lower.maxY()-lower.minY() > 1.45f*gap
                    || lower.centerY() > staff.bottom || lower.centerY() < staff.top+gap*.75f
                    || !FilledSparseBeamHead.completeInterior(gray, w, h, lower.centerX(), lower.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, w, h, lower.centerX(), lower.centerY(), gap)) continue;
            Component upper = null;
            boolean occupied = false;
            for (var n : heads) {
                if (Math.abs(n.centerX()-lower.centerX()) > .35f*gap) continue;
                float delta = (lower.centerY()-n.centerY())/gap;
                if (Math.abs(delta) < .65f) occupied = true;
                if (delta > .83f && delta < 1.17f && Math.abs(n.centerX()-lower.centerX()) < .2f*gap) upper = n;
            }
            if (occupied || upper == null || !FilledSparseBeamHead.completeInterior(gray, w, h, upper.centerX(), upper.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, w, h, upper.centerX(), upper.centerY(), gap)
                    || !dyadShaft(labels, gray, raw, w, h, Math.round(lower.centerX()),
                            Math.round(lower.centerY()), gap)) continue;
            heads.add(lower);
            filled.add(lower);
        }
    }

    // In tightly written bass chords the lowest bulb can be absorbed by the
    // symbol mask. Require three independently spaced partners on this staff
    // and a narrow, labelled downstem continuing below the suspected head.
    private static boolean symbolStackFoot(Component mark, List<Component> heads, List<Staff> staffs,
            Staff staff, byte[] labels, byte[] ink, byte[] raw, int w, int h) {
        float gap = staff.pitchGap;
        int width = mark.maxX() - mark.minX() + 1, height = mark.maxY() - mark.minY() + 1;
        if (gap < 10 || gap > 26 || raw == ink || mark.area() < .4f * gap * gap
                || mark.area() > 1.05f * gap * gap || width < .68f * gap || width > 1.6f * gap
                || height < .78f * gap || height > 1.5f * gap
                || mark.centerY() < staff.bottom - 1.3f * gap || mark.centerY() > staff.bottom + .3f * gap)
            return false;
        if (!stackFootInk(labels, ink, raw, w, h, Math.round(mark.centerX()), Math.round(mark.centerY()), gap))
            return false;
        Component low = null, middle = null, high = null;
        for (var head : heads) {
            if (Math.abs(head.centerX() - mark.centerX()) > .4f * gap) continue;
            float distance = (mark.centerY() - head.centerY()) / gap;
            if (Math.abs(distance) < .7f) return false;
            if (distance < .75f || distance > 4.2f || nearestHeadStaff(staffs, head.centerY()) != staff)
                continue;
            if (low == null || head.centerY() > low.centerY()) {
                high = middle;
                middle = low;
                low = head;
            } else if (middle == null || head.centerY() > middle.centerY()) {
                high = middle;
                middle = head;
            } else if (high == null || head.centerY() > high.centerY()) high = head;
        }
        if (high == null || mark.centerY() - low.centerY() > 1.28f * gap) return false;
        float a = low.centerY() - middle.centerY(), b = middle.centerY() - high.centerY();
        return a >= .7f * gap && a <= 1.65f * gap && b >= .7f * gap && b <= 1.65f * gap;
    }

    static boolean stackFootInk(byte[] labels, byte[] ink, byte[] raw, int w, int h,
            int x, int y, float gap) {
        if (ink == null || raw == ink || raw == null || labels == null || w <= 0 || h <= 0
                || (long) w * h != labels.length || raw.length != labels.length || ink.length != labels.length
                || !(gap >= 10 && gap <= 26) || x < gap || x >= w - gap || y < gap || y >= h - 2 * gap)
            return false;
        int rx = Math.round(.35f * gap), ry = Math.round(.28f * gap);
        int area = (2 * rx + 1) * (2 * ry + 1), dark = 0, glyph = 0;
        for (int v = y - ry; v <= y + ry; v++) {
            for (int u = x - rx; u <= x + rx; u++) {
                int p = v * w + u;
                if ((ink[p] & 255) >= 175 || (raw[p] & 255) >= 190) continue;
                dark++;
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL) glyph++;
            }
        }
        if (dark < .8f * area || glyph < .68f * area) return false;
        int start = y + ry, end = y + Math.round(1.5f * gap);
        for (int u = x - rx; u < x; u++) {
            int shaft = 0, clear = 0, solid = 0;
            for (int v = start; v < end; v++) {
                int p = v * w + u;
                if ((ink[p] & 255) >= 175 || (raw[p] & 255) >= 190) continue;
                solid++;
                if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) shaft++;
                if ((ink[p - rx] & 255) > 180 && (raw[p - rx] & 255) > 170
                        && (ink[p + rx] & 255) > 180 && (raw[p + rx] & 255) > 170) clear++;
            }
            if (solid >= .74f * (end - start) && shaft >= .4f * (end - start)
                    && clear >= .46f * (end - start)) return true;
        }
        return false;
    }

    static boolean dyadShaft(byte[] labels, byte[] gray, byte[] raw, int w, int h, int x, int y, float gap) {
        if (x < gap || x+gap >= w || y+1.8f*gap >= h) return false;
        for (int u = Math.round(x-.78f*gap); u <= x-.32f*gap; u++) {
            int dark = 0, shaft = 0;
            for (int v = y; v < y + gap*1.55f; v++) {
                int p = v*w+u;
                if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) shaft++;
                if ((gray[p]&255)<175 && (raw[p]&255)<175) dark++;
            }
            if (shaft > gap && dark > gap*1.38f) return true;
        }
        return false;
    }

    static boolean measuredMarginWord(byte[] gray, byte[] raw, int w, int h,
            int x, int y, float floor, float gap) {
        if (!(gap >= 9 && gap <= 36) || gray == raw || !sameRaster(gray, raw)
                || gray.length != (long) w * h) return false;
        float above = (floor - y) / gap - 4;
        if (above < 1.8f || above > 4.5f) return false;
        float top = y - 1.65f * gap;
        return detachedWordInk(gray, w, h, x, y, top, gap * 1.1f)
                && detachedWordInk(raw, w, h, x, y, top, gap * 1.1f);
    }

    // Blur can fuse a short italic direction into a single patch. Require an isolated
    // source contour and an independently resolved ascender, dot and baseline letter.
    static boolean dottedDirection(byte[] gray, byte[] source, int width, int height,
            int x, int y, float gap) {
        if (gray == source || !sameRaster(gray, source)) return false;
        int radius = Math.round(2.75f * gap);
        for (var word : PrintedTempoInk.scanCompleteComponents(source, width, height,
                x - radius, x + radius, y - radius, y + radius)) {
            int w = word.width(), h = word.height();
            if (h < 1.5f * gap || h > 2.85f * gap || w < 1.3f * h || w > 1.9f * h
                    || x < word.left + .35f * w || x > word.left + .62f * w
                    || y < word.top + .4f * h || y > word.bottom
                    || word.area < .37f * w * h || word.area > .73f * w * h) continue;
            int margin = Math.round(.2f * gap);
            boolean body = false, dot = false, last = false;
            for (var glyph : PrintedTempoInk.scanCompleteComponents(gray, width, height,
                    word.left - margin, word.right + margin, word.top - margin, word.bottom + margin)) {
                float left = (glyph.left - word.left) / (float) w;
                float top = (glyph.top - word.top) / (float) h;
                float baseline = (word.bottom - glyph.bottom) / (float) h;
                if (left < .1f && top < .12f && baseline < .12f && glyph.width() >= .50f * w
                        && glyph.width() <= .7f * w && x <= glyph.right && y <= glyph.bottom) body = true;
                if (left > .48f && left < .65f && top < .18f && glyph.width() > .10f * h
                        && glyph.width() < .30f * h && glyph.height() > .1f * h
                        && glyph.height() < .30f * h && glyph.bottom < y) dot = true;
                if (left > .62f && top > .18f && top < .48f && baseline < .2f
                        && glyph.width() > .22f * w && glyph.right >= word.right - margin) last = true;
            }
            if (body && dot && last) return true;
        }
        return false;
    }

    static boolean unsupportedLedgerSurface(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physicalStaff) {
        float spacing = physicalStaff.gap;
        if (gray != null && (head.centerY() < physicalStaff.top - spacing
                || head.centerY() > physicalStaff.bottom + spacing)
                && SmoothLedgerBackground.matches(gray, width, height,
                        head.minX(), head.minY(), head.maxX(), head.maxY())
                && StemAttachmentEvidence.attachedRawStem(gray, width, height, head, spacing,
                        Math.max(1, Math.round(spacing * .16f)), 205) == null
                && !LedgerRuleContrast.proved(gray, width, height,
                        head.minX(), head.maxX(), head.centerY(), spacing)) return true;
        if (CompactLedgerContrast.unsupported(gray, width, height,
                head.minX(), head.minY(), head.maxX(), head.maxY(), head.area(), head.centerY(),
                physicalStaff.pitchBottom, physicalStaff.pitchGap)) return true;
        if (gray != null && (head.centerY() < physicalStaff.top - spacing * 1.8f
                || head.centerY() > physicalStaff.bottom + spacing * 1.8f)
                && StemAttachmentEvidence.attachedRawStem(gray, width, height, head, spacing,
                        Math.max(1, Math.round(spacing * .16f)), 205) == null
                && DiffuseLedgerSurface.matches(gray, width, height,
                        head.minX(), head.minY(), head.maxX(), head.maxY(), head.centerY(), spacing)) return true;
        float gap = physicalStaff.pitchGap;
        float above = physicalStaff.pitchBottom - head.centerY() - 4 * gap;
        return above > .95f * gap && above < 2.5f * gap && head.area() < .85f * gap * gap
                && detachedInkPair(gray, raw, width, height, Math.round(head.centerX()), Math.round(head.centerY()), gap)
                && attachedRawStem(gray, width, height, head, gap) == null
                && attachedRawStem(raw, width, height, head, gap) == null;
    }

    // Blurred specks can join at a narrow neck. A printed ledger, stem or
    // complete oval must survive even if the model labels only its right side.
    static boolean detachedInkPair(byte[] gray, byte[] raw, int w, int h, int x, int y, float gap) {
        if (!(gap >= 9 && gap <= 32) || gray == raw || !sameRaster(gray, raw)
                || gray.length != (long) w * h || x < 2 * gap || x + gap >= w
                || y < 2 * gap || y + gap >= h) return false;
        int start = -1, end = -1, left = 0, right = 0, neck = Integer.MAX_VALUE;
        int upper = y, lower = y;
        int top = y - Math.round(1.2f * gap), bottom = y + Math.round(.72f * gap);
        for (int col = x - Math.round(1.85f * gap); col <= x + Math.round(.8f * gap); col++) {
            int count = 0;
            for (int row = top; row <= bottom; row++) {
                int p = row * w + col;
                if ((gray[p] & 255) >= 155 || (raw[p] & 255) >= 155) continue;
                if (row == top || row == bottom) return false;
                count++;
                if (col < x - .72f * gap) upper = Math.min(upper, row);
                if (col >= x - .25f * gap) lower = Math.max(lower, row);
            }
            if (start < 0 && count == 1) continue;
            if (count == 0) {
                if (start >= 0 && end < 0) end = col;
                continue;
            }
            if (end >= 0) return false;
            if (start < 0) start = col;
            if (col < x - .8f * gap) left = Math.max(left, count);
            else if (col < x - .4f * gap) neck = Math.min(neck, count);
            else right = Math.max(right, count);
        }
        return start > x - 1.8f * gap && start < x - gap && end > x + .25f * gap
                && end < x + .7f * gap && upper < y - .55f * gap && lower > y + .2f * gap
                && left >= .76f * gap && right >= .66f * gap && neck < .48f * Math.min(left, right);
    }

    // Tiny head masks can be part of the lettering or the strokes next
    // to a caption. Require the same blank rows on both rasters to rule
    // out a stem, and exclude any ledger projecting beyond the mask.
    static boolean captionFragment(byte[] labels, byte[] ink, byte[] raw, int w, int h,
            int x, int y, float g) {
        if (g < 8 || g > 30 || x < 2*g || x >= w-6*g || y < 2*g || y >= h-2*g) return false;
        boolean above = false, below = false;
        int near = 0, next = 0, far = 0;
        for (int j = -Math.round(1.25f*g); j <= Math.round(1.25f*g); j++) {
            int base = (y+j)*w+x;
            boolean clear = true;
            int dark = 0;
            for (int i = -Math.round(.91f*g); i <= Math.round(.91f*g); i++) {
                int at = base + i;
                if ((ink[at]&255) < 145 || (raw[at]&255) < 125) clear = false;
                if ((ink[at]&255) < 150 && (raw[at]&255) < 150) {
                    dark++;
                    if (Math.abs(i) <= .62f*g && Math.abs(j) <= .68f*g
                            && labels[at] == OmrMeasurePostProcessor.SYMBOL) near++;
                }
            }
            if (dark > 1.51f*g && Math.abs(j) < .55f*g) return false;
            if (clear && j < -.35f*g) above = true;
            if (clear && j > .4f*g) below = true;
        }
        if (!above || !below || near < .085f*g*g) return false;
        for (int j = -Math.round(.6f*g); j <= Math.round(.68f*g); j++)
            for (int i = Math.round(g); i <= 5.5f*g; i++) {
                int at = (y+j)*w+x+i;
                if (labels[at] != OmrMeasurePostProcessor.SYMBOL
                        || (ink[at]&255) >= 150 || (raw[at]&255) >= 150) continue;
                if (i < 3*g) next++;
                else far++;
            }
        return next > .29f*g*g && far > .36f*g*g;
    }

    static boolean detachedWordHead(byte[] labels, byte[] gray, byte[] source, int width, int height,
            Component head, Staff staff) {
        if (staff.count == 1 && head.area() <= .72f*staff.gap*staff.gap
                && head.maxX()-head.minX() <= staff.gap && head.maxY()-head.minY() <= 1.15f*staff.gap
                && gray != source && sameRaster(gray, source) && sameRaster(labels, gray)) {
            var lane = EnsembleKeySignatures.headerPrintedFrame(staff, head.centerX());
            if (head.centerY() < lane.top-.65f*lane.gap && head.centerY() > lane.top-1.85f*lane.gap
                    && captionFragment(labels, gray, source, width, height,
                            Math.round(head.centerX()), Math.round(head.centerY()), lane.gap)) return true;
        }
        // A curled line can place words above the stave inside the
        // nominal staff. Require the measured margin and both printed views.
        if (staff.count == 1 && staff.measuredTailFrame != null) {
            var phase = staff.measuredTailFrame.measuredTail.at(head.centerX());
            if (phase != null && Math.abs(phase[0] - staff.bottom) > 2 * phase[1]
                    && head.area() < .8f * phase[1] * phase[1]
                    && measuredMarginWord(gray, source, width, height, Math.round(head.centerX()),
                            Math.round(head.centerY()), phase[0], phase[1])
                    && attachedRawStem(gray, width, height, head, phase[1]) == null
                    && attachedRawStem(source, width, height, head, phase[1]) == null) return true;
        }
        float gap = staff.pitchGap;
        if (gap >= 9 && gap <= 36 && head.centerY() < staff.top - 2 * gap
                && head.centerY() > staff.top - 4.5f * gap && head.area() < 1.9f * gap * gap
                && dottedDirection(gray, source, width, height, Math.round(head.centerX()),
                        Math.round(head.centerY()), gap)) return true;
        if (gap < 9 || gap > 36 || !sameRaster(gray, source)
                || head.area() > gap * gap * .8f || head.maxX() - head.minX() > gap * 1.25f
                || head.maxY() - head.minY() > gap) return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        float bottom = PrintedStaffDiscovery.staffRuleAt(staff, 4, x, width);
        if (staff.index == 0 && y < staff.top - 1.5f * gap && y > staff.top - 4.5f * gap)
            return joinedCaption(source, width, height, x, y, gap)
                    && joinedCaption(gray, width, height, x, y, gap)
                    && attachedRawStem(gray, width, height, head, gap) == null;
        if (y < bottom + .65f * gap || y > bottom + 2.7f * gap) return false;
        if (attachedRawStem(gray, width, height, head, gap) != null) return false;
        if (detachedWordInk(source, width, height, x, y, bottom, gap)) return true;
        return gray != source && y >= bottom + 1.5f * gap
                && attachedRawStem(source, width, height, head, gap) == null
                && joinedWordPair(source, gray, width, height, x, y, bottom, gap);
    }

    static boolean joinedWordPair(byte[] source, byte[] gray, int width, int height,
            int x, int y, float bottom, float gap) {
        // Page-level whitening can darken a narrow bridge between letters.
        // Retry only the corrected plane after independent original-ink proof.
        return joinedWordCore(source, width, height, x, y, bottom, gap)
                && (joinedWordCore(gray, width, height, x, y, bottom, gap)
                    || joinedWordCore(gray, width, height, x, y, bottom, gap, 85));
    }

    // Blur can join a lyric into one wide shape. Only split the dark
    // interior of a complete, detached shape, preserving any stem or
    // ledger that would otherwise disappear at the lower threshold.
    static boolean joinedWordCore(byte[] ink, int w, int h, int x, int y, float bottom, float gap) {
        return joinedWordCore(ink, w, h, x, y, bottom, gap, 95);
    }

    private static boolean joinedWordCore(byte[] ink, int w, int h, int x, int y, float bottom,
            float gap, int cutoff) {
        var shapes = PrintedTempoInk.scanCompleteComponents(ink, w, h,
                Math.round(x - 7 * gap), Math.round(x + 7 * gap),
                Math.round(bottom), Math.round(bottom + 4.5f * gap));
        for (var shape : shapes) {
            if (x < shape.left || x > shape.right || y < shape.top || y > shape.bottom
                    || shape.width() < 4.5f * gap || shape.width() > 9 * gap
                    || shape.height() < 1.35f * gap || shape.height() > 2.15f * gap
                    || shape.area < 2 * gap * gap || shape.top < bottom + .6f * gap) continue;
            int width = shape.width() + 2, height = shape.height() + 2;
            byte[] core = new byte[width * height];
            Arrays.fill(core, (byte) 255);
            for (int row = 1; row < height - 1; row++) {
                int base = (shape.top + row - 1) * w + shape.left - 1;
                for (int col = 1; col < width - 1; col++)
                    if ((ink[base + col] & 255) < cutoff) core[row * width + col] = 0;
            }
            var groups = PrintedTempoInk.scanCompleteComponents(core, width, height, 0, width - 1, 0, height - 1);
            groups.removeIf(c -> c.area < .18f * gap * gap);
            if (groups.size() < 3) continue;
            groups.sort(Comparator.comparingInt(c -> c.left));
            int right = 0, shortest = height, tallest = 0, top = groups.get(0).top;
            boolean owns = false;
            int px = x - shape.left + 1, py = y - shape.top + 1;
            for (var c : groups) {
                if (c.left <= right || c.left - right > .5f * gap
                        || c.width() > 2.8f * gap || c.width() < .4f * gap || c.height() < .65f * gap
                        || Math.abs(c.top - top) > .25f * gap) return false;
                if (px >= c.left && px <= c.right && py >= c.top && py <= c.bottom) owns = true;
                shortest = Math.min(shortest, c.height());
                tallest = Math.max(tallest, c.height());
                right = c.right;
            }
            return owns && width - right <= .5f * gap && tallest - shortest >= .38f * gap;
        }
        return false;
    }

    // The smaller letters of a caption can join into wide components.
    // A third component, aligned baseline and tight intervening spaces
    // distinguish them from individual ledger notes.
    static boolean joinedCaption(byte[] ink, int width, int height, int x, int y, float gap) {
        var glyphs = PrintedTempoInk.scanCompleteComponents(ink, width, height,
                Math.round(x - gap * 11), Math.round(x + gap * 11),
                Math.round(y - 2 * gap), Math.round(y + 1.8f * gap));
        glyphs.removeIf(c -> c.height() < .66f * gap || c.height() > 2.1f * gap
                || c.width() < .4f * gap || c.width() > 6f * gap || c.area < .20f * gap * gap);
        glyphs.sort(Comparator.comparingInt(c -> c.left));
        for (int i = 0; i < glyphs.size(); i++) {
            var first = glyphs.get(i);
            int joined = 0, right = first.left;
            boolean owns = false;
            for (int j = i; j < glyphs.size(); j++) {
                var c = glyphs.get(j);
                if (c.left - right > gap * .40f || Math.abs(c.bottom - first.bottom) > .30f * gap) break;
                if (c.width() > 2.3f * gap) joined++;
                owns |= x >= c.left && x <= c.right && y >= c.top && y <= c.bottom;
                right = c.right;
                if (owns && j - i >= 2 && joined >= 2 && right - first.left > gap * 7) return true;
            }
        }
        return false;
    }

    /** Joined italic letters can acquire several notehead labels. Require complete,
     * detached glyphs across a word, retaining stems and isolated ledger notes. */
    static boolean detachedWordInk(byte[] source, int width, int height,
            int x, int y, float bottom, float gap) {
        var letters = PrintedTempoInk.scanCompleteComponents(source, width, height,
                Math.round(x - 7 * gap), Math.round(x + 7 * gap), Math.round(bottom),
                Math.round(bottom + 3.4f * gap));
        letters.removeIf(c -> c.height() < gap * .42f || c.height() > gap * 1.65f
                || c.width() < gap * .22f || c.width() > gap * 2.8f || c.area < gap * gap * .08f);
        letters.sort(Comparator.comparingInt(c -> c.left));
        for (int i = 0; i < letters.size(); i++) {
            var first = letters.get(i);
            int right = first.left, count = 0, shortest = first.height(), tallest = shortest;
            boolean owns = false;
            for (int j = i; j < letters.size(); j++) {
                var c = letters.get(j);
                if (c.left - right > gap * 1.08f) break;
                if (Math.abs(c.bottom - first.bottom) > gap * .68f) continue;
                owns |= x >= c.left && x <= c.right && y >= c.top && y <= c.bottom;
                right = Math.max(right, c.right);
                shortest = Math.min(shortest, c.height());
                tallest = Math.max(tallest, c.height());
                if (++count >= 3 && owns && right - first.left > gap * 3.6f
                        && (tallest - shortest > gap * .32f && tallest > gap
                            || count >= 5 && shortest > .7f * gap && tallest < 1.4f * gap
                            && right - first.left > 6.2f * gap)) return true;
            }
        }
        return false;
    }

    /** A lower petal may carry both a false head and an apparent augmentation dot. */
    static boolean pedalPetalAlias(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff staff) {
        float gap = staff.gap;
        if (staff.count != 2 || staff.index != 1 || gap < 10 || gap > 26
                || head.area() > .47f * gap * gap || head.centerY() < staff.bottom + gap
                || head.centerY() > staff.bottom + 5 * gap || gray == raw || !sameRaster(gray, raw)) return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        return head.centerY() >= staff.bottom + 1.5f * gap
                && pedalPetalInk(gray, width, height, x, y, gap) && pedalPetalInk(raw, width, height, x, y, gap)
                || SoftPrintedGlyph.rosette(raw, width, height, x, y, gap);
    }

    static boolean pedalPetalInk(byte[] ink, int width, int height, int x, int y, float gap) {
        int radius = Math.round(2 * gap);
        int left = Math.max(0, x - radius), top = Math.max(0, y - radius);
        int right = Math.min(width, x + radius), bottom = Math.min(height, y + radius);
        return !new PrintedInkComponents().scan(ink, width, left, top, right, bottom, 165,
                (l, t, r, b, count) -> l <= left || r >= right || t <= top || b >= bottom
                        || x < l || x >= r || y < t || y >= b || b - t < gap * 1.55f || b - t > gap * 2.55f
                        || !PrintedPedalGlyphs.isPedalRosette(ink, width, l, t, r, b));
    }

    /** One dash touching a direction line can gain a tiny head mask. Check the
     * crossing line and the regular run of symbol dashes in both ink planes. */
    static boolean repeatedDirectionDash(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, int x, int y, float gap) {
        int radius = Math.round(gap), start = Math.round(.55f * gap);
        if (radius < 8 || !sameRaster(gray, raw) || labels == null || labels.length != gray.length
                || gray.length != (long) width * height || x < radius || x >= width - radius
                || y < radius || y >= height - radius) return false;
        // Keep independently stemmed notes and nearby unrecognized chords.
        for (int dy = Math.round(.8f * gap); dy <= radius; dy++) {
            int above = (y - dy) * width + x, below = (y + dy) * width + x;
            for (int dx = -radius; dx <= radius; dx++)
                if ((gray[above + dx] & 255) < 136 || (raw[above + dx] & 255) < 136
                        || (gray[below + dx] & 255) < 136 || (raw[below + dx] & 255) < 136)
                    return false;
        }
        int reach = Math.round(.32f * gap);
        for (int dy = -reach; dy <= reach; dy++) {
            int at = (y + dy) * width + x, hits = 0;
            for (int dx = start; dx <= radius; dx++) {
                int a = at - dx, b = at + dx;
                if (labels[a] == OmrMeasurePostProcessor.SYMBOL && labels[b] == OmrMeasurePostProcessor.SYMBOL
                        && (gray[a] & 255) < 136 && (gray[b] & 255) < 136
                        && (raw[a] & 255) < 136 && (raw[b] & 255) < 136) hits++;
            }
            if (hits < (radius - start + 1) * .8f) continue;
            for (int direction = -1; direction <= 1; direction += 2)
                if (regularDashes(labels, gray, width, x, y, gap, direction)
                        && regularDashes(labels, raw, width, x, y, gap, direction)) return true;
            break;
        }
        return false;
    }

    private static boolean regularDashes(byte[] labels, byte[] ink, int width, int x, int y,
            float gap, int direction) {
        int row = y * width, limit = direction > 0 ? width - x : x + 1;
        int first = 0, length = 0, previous = 0, interval = 0;
        if ((ink[row + x] & 255) >= 136) return false;
        while (first > -Math.round(gap)
                && (ink[row + x + direction * (first - 1)] & 255) < 136) first--;
        for (int dash = 0; dash < 4; dash++) {
            int end = first, symbols = 0;
            while (end < limit && end - first <= gap && (ink[row + x + direction * end] & 255) < 136) {
                if (labels[row + x + direction * end] == OmrMeasurePostProcessor.SYMBOL) symbols++;
                end++;
            }
            int span = end - first;
            if (end >= limit || span < .5f * gap || span > .95f * gap) return false;
            if (dash == 0) length = span;
            else {
                if (symbols < span * .75f || Math.abs(span - length) > .2f * gap) return false;
                int spacing = first - previous;
                if (spacing < 1.5f * gap || spacing > 4.5f * gap) return false;
                if (dash == 1) interval = spacing;
                else if (Math.abs(spacing - interval) > gap * .22f) return false;
            }
            if (dash == 3) return true;
            previous = first;
            first = end;
            while (first < limit && first - previous <= gap * 4.5f
                    && (ink[row + x + direction * first] & 255) >= 136) first++;
        }
        return false;
    }

    /** The end of a repeated letter can be labelled as a head. Require the same
     * isolated ink in the preceding symbol with clear bands above and below. */
    static boolean repeatedDirectionGlyph(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, int x, int y, float gap) {
        if (gap < 12 || gap > 26 || !sameRaster(gray, raw) || gray == raw
                || labels == null || labels.length != gray.length || gray.length != (long) width * height
                || x < 2 * gap || x + gap >= width || y < gap || y + 1.4f * gap >= height) return false;
        int margin = Math.round(.66f * gap);
        for (int dy = Math.round(.62f * gap); dy <= Math.round(.92f * gap); dy++) {
            int above = (y - dy) * width + x;
            int below = (y + dy + Math.round(.36f * gap)) * width + x;
            for (int dx = -margin; dx <= margin; dx++) {
                if ((gray[above + dx] & 255) < 136 || (raw[above + dx] & 255) < 136
                        || (gray[below + dx] & 255) < 136 || (raw[below + dx] & 255) < 136) return false;
            }
        }
        int first = Math.round(.8f * gap), last = Math.round(1.2f * gap);
        int[] matches = new int[last - first + 1];
        int ink = 0, heads = 0, symbols = 0;
        int half = Math.round(.4f * gap);
        for (int dy = -Math.round(.47f * gap); dy <= Math.round(.86f * gap); dy++) {
            int center = (y + dy) * width + x;
            for (int at = center - half; at <= center + half; at++) {
                if ((gray[at] & 255) >= 136 || (raw[at] & 255) >= 136) continue;
                ink++;
                if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD) heads++;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL) symbols++;
                for (int offset = first; offset <= last; offset++) {
                    int peer = at - offset;
                    if (labels[peer] == OmrMeasurePostProcessor.SYMBOL && (gray[peer] & 255) < 136 && (raw[peer] & 255) < 136)
                        matches[offset - first]++;
                }
            }
        }
        if (ink < .23f * gap * gap || ink > .64f * gap * gap
                || heads < ink * .25f || symbols < ink * .27f) return false;
        for (int count : matches) if (count >= .79f * ink) return true;
        return false;
    }

    /** A sloped bass beam can be segmented as a head against the lowest staff rule. */
    static boolean risingBassBeamAlias(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff staff, List<Component> heads) {
        float gap = staff.gap;
        if (staff.count != 2 || staff.index != 1 || gap < 12 || gap > 26 || raw == gray
                || !sameRaster(gray, raw) || head.area() > .62f * gap * gap
                || Math.abs(head.centerY() - staff.bottom) > .75f * gap
                || head.maxY() - head.minY() > .86f * gap || head.maxX() - head.minX() > 1.25f * gap) return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        if (!risingBassBeamInk(gray, width, height, x, y, gap)
                || !risingBassBeamInk(raw, width, height, x, y, gap)) return false;
        int owners = 0;
        for (var peer : heads) {
            float dx = (peer.centerX() - x) / gap;
            float dy = (y - peer.centerY()) / gap;
            if (peer.area() < .6f * gap * gap) continue;
            if (dx > -2.6f && dx < -1.45f && dy > 1.15f && dy < 2.5f) owners |= 1;
            if (dx > -.9f && dx < .1f && dy > 2.6f && dy < 4.8f) owners |= 2;
            if (dx > .62f && dx < 1.6f && dy > 4.5f && dy < 7.5f) owners |= 4;
        }
        return owners == 7;
    }

    static boolean risingBassBeamInk(byte[] ink, int width, int height, int x, int y, float gap) {
        if (x < 3 * gap || x + gap >= width || y < 2.25f * gap || y + 2.25f * gap >= height) return false;
        int radius = Math.round(.18f * gap), margin = Math.round(.60f * gap);
        int left = x - Math.round(2.42f * gap), right = x + Math.round(.27f * gap);
        for (float slope : new float[]{.43f, .34f, .52f}) {
            int core = 0, clear = 0;
            for (int col = left; col <= right; col++) {
                int row = y + Math.round((x - col) * slope);
                if ((ink[(row - radius) * width + col] & 255) < 165
                        && (ink[(row + radius) * width + col] & 255) < 165) core++;
                if ((ink[(row + margin) * width + col] & 255) > 177) clear++;
            }
            if (core < .95f * (right - left + 1) || clear < .85f * (right - left + 1)) continue;
            int shafts = 0;
            for (float offset : new float[]{-2.5f, -1f, .4f}) {
                int axis = x + Math.round(offset * gap);
                int search = Math.round(.23f * gap);
                for (int col = axis - search; col <= axis + search; col++) {
                    int depth = Math.round(1.1f * gap), hits = 0;
                    int end = y + Math.round((x - col) * slope - .44f * gap);
                    for (int row = end - depth; row < end; row++)
                        if ((ink[row * width + col] & 255) < 165) hits++;
                    if (hits >= .88f * depth) { shafts++; break; }
                }
            }
            if (shafts == 3) return true;
        }
        return false;
    }

    /** Both sides of a key flat can be fragmented into note masks at the end of a signature. */
    static boolean splitBassFlatTip(byte[] labels, byte[] gray, int width, int height,
            Component tip, Staff staff, List<Component> glyphs, List<MeasureRegion> bars) {
        float g = staff.pitchGap;
        if (staff.count != 2 || staff.index != 1 || g < 12 || g > 26 || tip.centerX() > width * .25f
                || tip.area() > .23f * g * g || tip.maxX() - tip.minX() > .55f * g
                || tip.maxY() - tip.minY() > .88f * g || Math.abs(tip.centerY() - staff.pitchBottom) > 1.5f * g)
            return false;
        float mid = (staff.top + staff.bottom) * .5f / height;
        float start = Float.POSITIVE_INFINITY;
        for (var bar : bars) if (bar.top() <= mid && bar.bottom() >= mid) start = Math.min(start, bar.left() * width);
        if (start - tip.centerX() < .6f * g || start - tip.centerX() > 2.6f * g) return false;
        for (var flat : glyphs) {
            float dx = tip.centerX() - flat.centerX(), dy = tip.centerY() - flat.maxY();
            if (dx < .74f * g || dx > 1.4f * g || dy < 1.24f * g || dy > 2.15f * g
                    || flat.maxY() - flat.minY() < 1.65f * g || flat.maxY() - flat.minY() > 3.1f * g
                    || flat.maxX() - flat.minX() > 1.15f * g || flat.area() < .49f * g * g) continue;
            return splitBassFlatInk(labels, gray, width, height, Math.round(tip.centerX()),
                    Math.round(tip.centerY()), g);
        }
        return false;
    }

    static boolean splitBassFlatInk(byte[] labels, byte[] ink, int width, int height, int x, int y, float g) {
        if (labels == null || ink == null || labels.length != (long) width * height || ink.length != labels.length
                || x < g || x + g >= width || y < 3 * g || y + g >= height) return false;
        int top = y - Math.round(2.2f * g), end = y - Math.round(.42f * g);
        int spine = 0, bowl = 0;
        for (int col = x - Math.round(.24f * g); col <= x; col++) {
            int count = 0;
            for (int row = top; row <= end; row++) {
                int p = row * width + col;
                if (labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY && (ink[p] & 255) < 175) count++;
            }
            if (count >= (end - top + 1) * .83f) spine++;
        }
        if (spine < 2) return false;
        for (int row = y - Math.round(.82f * g); row <= end; row++) {
            for (int col = x + Math.round(.32f * g); col <= x + Math.round(.65f * g); col++) {
                int p = row * width + col;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD && (ink[p] & 255) < 175) bowl++;
            }
        }
        return bowl >= .055f * g * g && RasterEvidence.grayInk(ink, width, x, x, y, y + Math.round(.65f * g), 160) < .39f * g;
    }

    /** An isolated third hook can acquire a false head mask above its own attack. */
    static boolean shortUpstemHookAlias(byte[] gray, byte[] raw, int width, int height,
            Component hook, Staff staff, List<Component> heads) {
        float g = staff.pitchGap;
        if (staff.count != 2 || staff.index != 0 || g < 12 || g > 26 || gray == null || raw == null
                || gray == raw || gray.length != (long) width * height || raw.length != gray.length
                || hook.area() > .55f * g * g || hook.maxX() - hook.minX() > g || hook.maxY() - hook.minY() > .82f * g
                || hook.centerY() > staff.top || hook.centerY() < staff.top - 3 * g) return false;
        float x = hook.centerX(), y = hook.centerY();
        if (!shortUpstemHookInk(gray, width, height, x, y, g)
                || !shortUpstemHookInk(raw, width, height, x, y, g)) return false;
        boolean owner = false, previous = false;
        for (var h : heads) {
            float dx = x - h.centerX(), dy = h.centerY() - y;
            if (h.area() < .68f * g * g || h.maxX() - h.minX() < .8f * g) continue;
            if (Math.abs(dx) < .25f * g && dy > 1.15f * g && dy < 2.05f * g) owner = true;
            if (dx > 2 * g && dx < 3.4f * g && dy > .65f * g && dy < 1.65f * g) previous = true;
        }
        return owner && previous;
    }

    static boolean shortUpstemHookInk(byte[] ink, int width, int height, float x, float y, float g) {
        if (x < 3 * g || x + 1.5f * g >= width || y < 3 * g || y + g >= height) return false;
        return hookStripe(ink, width, x, y, g, -1.85f, .38f, -1.9f, .29f)
                && hookStripe(ink, width, x, y, g, -1.85f, .38f, -.97f, .29f)
                && hookStripe(ink, width, x, y, g, -.25f, .35f, 0, .28f)
                && !hookStripe(ink, width, x, y, g, -.95f, -.54f, 0, .15f)
                && !hookStripe(ink, width, x, y, g, .62f, 1.05f, 0, .15f)
                && !hookStripe(ink, width, x, y, g, -.3f, .3f, -.49f, 0)
                && !hookStripe(ink, width, x, y, g, -.3f, .3f, -1.44f, 0);
    }

    private static void discardBarAndHeaderFragments(List<Component> notationHeads, List<Component> rawHeadComponents,
            List<Component> headerGlyphs, List<Staff> staffs, byte[] labels, byte[] gray, int width, int height) {
        notationHeads.removeIf(head -> OrnamentHeadExclusions.isHeavyRestBarFragment(gray, width, height, head, staffs));
        notationHeads.removeIf(head -> OrnamentHeadExclusions.isWholeMeasureRestHead(gray, width, height, head, staffs));
        notationHeads.removeIf(head -> OrnamentHeadExclusions.isThickBarlineHead(gray, width, height, head, staffs));
        notationHeads.removeIf(
                head ->
                        HeaderHeadExclusions.isHeaderFlatHead(
                                labels,
                                gray,
                                width,
                                height,
                                head,
                                staffs,
                                headerGlyphs,
                                rawHeadComponents));
    }

    static SplitHeader reservePrintedHeaders(List<Component> notationHeads,
            List<Component> rawHeadComponents, List<Component> headerGlyphs, List<Component> symbolComponents,
            List<Staff> staffs, List<MeasureRegion> measures, byte[] labels, byte[] gray,
            byte[] annotationGray, int width, int height) {
        notationHeads.removeIf(head -> HeaderMeterInk.isTempoUnitHead(gray, width, height, head, staffs));
        notationHeads.removeIf(
                head ->
                        OrnamentHeadExclusions.uprightTextBowlBounds(gray, width, height, head, staffs) != null
                                || OrnamentHeadExclusions.staffTextBounds(gray, width, height, head, staffs) != null);
        discardBarAndHeaderFragments(notationHeads, rawHeadComponents, headerGlyphs, staffs,
                labels, gray, width, height);
        notationHeads.removeIf(head -> HeaderHeadExclusions.denseFlatHeaderOwnsHead(labels, gray, annotationGray,
                width, height, head, staffs, measures, headerGlyphs, rawHeadComponents));
        var splitHeader = reserveSplitHeaderFlats(notationHeads, headerGlyphs, staffs, measures,
                gray, annotationGray, width, height);
        notationHeads.removeIf(
                head ->
                        DoubleBarAccidentals.isOwnedHeaderCrossbar(
                                labels,
                                gray,
                                width,
                                height,
                                head,
                                staffs,
                                rawHeadComponents,
                                headerGlyphs,
                                symbolComponents));
        notationHeads.removeIf(
                head -> HeaderHeadExclusions.isForteHookHead(gray, width, height, head, staffs, symbolComponents)
                        || upperForteFoot(labels,gray,annotationGray,width,height,head,staffs,symbolComponents));
        return splitHeader;
    }

    private static SplitHeader reserveSplitHeaderFlats(List<Component> heads, List<Component> glyphs,
            List<Staff> staffs, List<MeasureRegion> measures, byte[] prepared, byte[] source, int w, int h) {
        if (prepared == source || !sameRaster(prepared, source) || source.length != (long) w * h)
            return new SplitHeader(new ArrayList<>(), null);
        var owned = new ArrayList<Component>();
        var runs = new ArrayList<Component>();
        heads.removeIf(head -> {
            if (head.centerX() > w * .34f) return false;
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) return false;
            Component sign = splitThirdHeaderFlat(prepared, source, w, h, head, staff, measures, glyphs);
            if (sign == null) {
                sign = fragmentedFlatRun(prepared, source, w, h, head, staff, measures, glyphs);
                if (sign != null && staffs.size() == 1) runs.add(sign);
            }
            if (sign == null) return false;
            owned.add(sign);
            return true;
        });
        Component last = runs.size() == 1 ? runs.get(0) : null;
        if (last != null) {
            Staff st = staffs.get(0);
            if (st.pitchTrack == null) {
                var track = StaffHeadAssignment.followPrintedRows(st, prepared, w, h);
                if (track != null && StaffHeadAssignment.confirmsPairEdge(source, w, h, last.centerX(), track.at(last.centerX()))
                        && StaffHeadAssignment.confirmsPairEdge(source, w, h, w*.5f, track.at(w*.5f))
                        && StaffHeadAssignment.confirmsPairEdge(source, w, h, w*.75f, track.at(w*.75f)))
                    st.pitchTrack = track;
            }
            if (st.pitchTrack != null)
                heads.removeIf(c -> c.maxX() < last.minX() && bottomRuleChip(c, last, st.pitchTrack.at(c.centerX())));
        }
        return new SplitHeader(owned, last);
    }

    private static boolean bottomRuleChip(Component c, Component sign, float[] fit) {
        float g = fit[1];
        return c.centerX() > sign.minX() - 2.2f*g
                && Math.abs(c.centerY() - fit[0]) < .18f*g
                && c.maxX()-c.minX()+1 <= .55f*g && c.maxY()-c.minY()+1 <= .75f*g;
    }

    // Fragmented clef and flat spines can leave only the last bowl classified
    // as a note. Require all three B-E-A bowls in order, with separate uprights
    // and a clear right edge before accepting the final one as key ink.
    private static Component fragmentedFlatRun(byte[] prepared, byte[] raw, int w, int h, Component head,
            Staff staff, List<MeasureRegion> measures, List<Component> glyphs) {
        if (staff.index != 0 || head.centerX() > .25f * w) return null;
        float x = head.centerX(), y = head.centerY();
        var frame = EnsembleKeySignatures.headerPrintedFrame(staff, x);
        float g = frame.gap;
        if (!(g >= 10 && g <= 30) || Math.abs(y - frame.bottom + 1.5f * g) > .6f*g
                || head.area() < .15f*g*g || head.area() > .8f*g*g || (head.maxX() - head.minX() + 1) > 1.12f*g
                || (head.maxY() - head.minY() + 1) > 1.5f*g || (head.maxY() - head.minY() + 1) < .55f*g) return null;
        float middle = (staff.top + staff.bottom) * .5f / h, first = w;
        for (var bar : measures)
            if (bar.top() <= middle && bar.bottom() >= middle) first = Math.min(first, bar.left() * w);
        if (first > x || x - first > 2.7f*g) return null;
        Component low = null, high = null, spine = null;
        int top = h, bottom = 0, area = 0;
        for (var c : glyphs) {
            float dx = (x-c.centerX())/g, dy = (y-c.centerY())/g;
            if (dx > 3.6f && dx < 6.6f && Math.abs(dy) < 3.9f) {
                top = Math.min(top,c.minY());
                bottom = Math.max(bottom,c.maxY());
                area += c.area();
            }
            if (dx > .18f && dx < .85f && dy > .85f && dy < 2.1f && c.minX() <= head.minX()
                    && c.maxX() >= head.minX() - g*.3f && (c.maxX() - c.minX() + 1) <= .55f*g && (c.maxY() - c.minY() + 1) > .28f*g)
                spine = c;
            if ((c.maxX() - c.minX() + 1) < .58f*g || (c.maxX() - c.minX() + 1) > 1.3f*g || c.area() < .22f*g*g) continue;
            if (dx > 1.72f && dx < 2.82f && dy > .18f && dy < 1.05f && Math.abs(c.maxY()-y) < .52f*g)
                low = c;
            if (dx > .8f && dx < 1.65f && dy > 1.65f && dy < 2.75f && Math.abs(c.maxY()-y+1.65f*g) < .5f*g)
                high = c;
        }
        if (low == null || high == null || spine == null || top > frame.top + g*.32f
                || bottom < frame.bottom+.5f*g || area < 1.8f*g*g
                || low.maxX() >= high.minX() || high.maxX() >= spine.minX()
                || high.centerX() - low.centerX() < .72f*g || high.centerX() - low.centerX() > 1.45f*g) return null;
        if (!HeaderHeadExclusions.flatSpineAndBowl(prepared, raw, w, h, g, low.centerX(), low.centerY())
                || !HeaderHeadExclusions.flatSpineAndBowl(prepared, raw, w, h, g, high.centerX(), high.centerY())
                || !HeaderHeadExclusions.flatSpineAndBowl(prepared, raw, w, h, g, x, y)) return null;
        return new Component(head.area() + spine.area(), spine.minX(), head.maxX(), spine.minY(), head.maxY(),
                (spine.minX() + head.maxX())*.5f, y);
    }

    /** A third treble flat can straddle the left measure edge. One mask may
     * stop at its spine and another may give most of the bowl to a note. */
    private static Component splitThirdHeaderFlat(byte[] prepared, byte[] source, int w, int h,
            Component head, Staff staff, List<MeasureRegion> measures, List<Component> glyphs) {
        if (staff.index != 0) return null;
        float x = head.centerX(), y = head.centerY();
        var frame = EnsembleKeySignatures.headerPrintedFrame(staff, x);
        float gap = frame.gap;
        if (gap < 9 || gap > 26 || Math.abs(y - (frame.bottom - 1.5f * gap)) > .66f * gap
                || head.maxX() - head.minX() + 1 > .9f * gap || head.maxY() - head.minY() + 1 > 1.45f * gap
                || head.area() > .72f * gap * gap) return null;
        float middle = (staff.top + staff.bottom) * .5f / h, first = w;
        for (var bar : measures)
            if (bar.top() <= middle && bar.bottom() >= middle) first = Math.min(first, bar.left() * w);
        if (Math.abs(first - x) > .92f * gap) return null;
        Component high = null;
        boolean clef = false, lower = false;
        int left = head.minX(), right = head.maxX(), top = head.minY(), bottom = head.maxY();
        for (var g : glyphs) {
            float dx = (x - g.centerX()) / gap, dy = (y - g.centerY()) / gap;
            if (dx < -.3f || dx > 8 || Math.abs(dy) > 3.5f) continue;
            float height = (g.maxY() - g.minY() + 1) / gap, width = (g.maxX() - g.minX() + 1) / gap;
            if (dx > 4 && dx < 7.5f && height > 4.4f && width > 1.35f && width < 4
                    && g.maxY() > frame.bottom && g.area() > 1.6f * gap * gap) clef = true;
            if (dx > 2.25f && dx < 4.15f && dy > .12f && dy < 1.52f
                    && height >= 1.2f && height < 3.4f && width > .55f && width < 1.55f
                    && Math.abs(g.maxY() - y) < .64f * gap) lower = true;
            if (dx > 1.3f && dx < 2.35f && dy > 1.8f && dy < 3.45f
                    && height > 2 && height < 3.3f && width > .6f && width < 1.55f
                    && g.maxX() < head.minX() && Math.abs(g.maxY() - y + 1.3f * gap) < .55f * gap) {
                if (high != null) return null;
                high = g;
            }
            if (dx > .12f && dx < 1 && dy > -.9f && dy < 1.75f
                    && g.minX() < head.minX() && g.maxX() >= head.minX() - gap * .34f) {
                left = Math.min(left, g.minX());
                right = Math.max(right, g.maxX());
                top = Math.min(top, g.minY());
                bottom = Math.max(bottom, g.maxY());
            }
        }
        if (!clef || !lower || high == null || left <= high.maxX() || left >= head.minX()
                || right - left > 1.55f * gap || y - top < 1.22f * gap || bottom - y > 1.23f * gap)
            return null;
        var sign = new Component(head.area(), left, right, top, bottom, (left + right) * .5f, y);
        if (!HeaderHeadExclusions.corroboratedHeaderFlat(prepared, source, w, h, high, gap)
                || !HeaderHeadExclusions.corroboratedHeaderFlat(prepared, source, w, h, sign, gap)) return null;
        return sign;
    }

    /**
     * A tiny upper hook can belong to an italic forte rather than a note. Require the descending
     * symbol body, separate cross-stroke and lower hook.
     */
    // The descending foot of a printed f can cross the first rule.
    // Keep it with its modifier only when both planes show the full contour.
    private static boolean upperForteFoot(byte[] labels, byte[] prepared, byte[] raw, int w, int h,
            Component head, List<Staff> staffs, List<Component> symbols) {
        if (prepared == raw || !sameRaster(prepared,raw)) return false;
        var staff = nearestHeadStaff(staffs,head.centerY());
        if (staff == null || staff.index != 0) return false;
        float g = staff.pitchGap;
        if (g<9 || g>30 || head.area()>.25f*g*g || head.maxX()-head.minX()+1>.6f*g
                || head.maxY()-head.minY()+1>.65f*g || Math.abs(head.centerY()-staff.top)>1.1f*g) return false;
        for (var body : symbols) {
            if (body.minX()>head.minX()-g || body.maxX()<head.maxX()+.65f*g || body.maxX()>head.maxX()+1.85f*g
                    || body.maxY()<head.maxY() || body.maxY()>head.maxY()+.45f*g || body.minY()>head.minY()-1.5f*g
                    || body.minY()<head.minY()-3.3f*g || body.area()<1.45f*g*g) continue;
            int left = Math.max(body.minX(),body.maxX()-Math.round(g*2.8f)+1);
            if (forteContour(labels,prepared,w,left,body.maxX(),body.minY(),body.maxY(),g)
                    && forteContour(labels,raw,w,left,body.maxX(),body.minY(),body.maxY(),g)) return true;
        }
        return false;
    }

    static boolean forteContour(byte[] labels, byte[] plane, int w, int x0, int x1, int y0, int y1, float gap) {
        int width=x1-x0+1;
        byte[] mask=new byte[width*(y1-y0+1)];
        for (int y=y0;y<=y1;y++) for (int x=x0;x<=x1;x++) {
            int p=y*w+x;
            if ((labels[p]==OmrMeasurePostProcessor.SYMBOL || labels[p]==OmrMeasurePostProcessor.NOTEHEAD)
                    && (plane[p]&255)<135) mask[(y-y0)*width+x-x0]=1;
        }
        return ForteInkShape.rightContour(mask,width,0,width-1,0,y1-y0,gap);
    }
}
