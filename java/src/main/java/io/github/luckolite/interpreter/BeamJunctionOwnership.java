// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.OpposedBeamEvidence.filledBeamEndpointCore;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class BeamJunctionOwnership {
    private BeamJunctionOwnership() {}

    /** A complete single beam can own a wider partial mask at its tip. */
    // A line or a heavy beam can cut the lower edge of a filled mask.
    // Require a full oval-sized raster run and both shafts of the printed beam.
    static void registerBeamHeads(byte[] labels, byte[] gray, int w, int h, List<Component> heads, List<Staff> staffs) {
        if (gray == null || gray.length != (long) w * h || labels == null || labels.length != gray.length
                || heads.size() > 512 || staffs.size() != 2) return;
        // Bound the search when a noisy mask breaks into many partial heads.
        int probes = 0;
        var add = new ArrayList<Component>();
        var aliases = new ArrayList<Component>();
        nextHead: for (int i = 0; i < heads.size(); i++) {
            var head = heads.get(i);
            var staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            int width = head.maxX() - head.minX() + 1, height = head.maxY() - head.minY() + 1;
            if (!(gap >= 12 && gap <= 32) || width < .65f * gap || width > 1.5f * gap
                    || height < .52f * gap || height > .87f * gap || head.area() > .72f * gap * gap) continue;
            int x = Math.round(head.centerX()), y = Math.round(head.centerY());
            if (x < gap || x + gap >= w || y < gap || y + 2 * gap >= h) continue;
            float center = fullHeadRow(gray, w, h, x, y, gap);
            if (center > head.centerY() + .15f * gap && center < head.centerY() + .45f * gap) {
                for (var other : heads) {
                    float dx = head.centerX() - other.centerX();
                    // A larger interval can hide a third head classified as a sign.
                    // Require both class remnants, a centered ink mass and a shaft
                    // reaching each of the two independently registered beam spans.
                    if (dx < -3.5f * gap && dx > -5.8f * gap && other.area() > .8f * gap * gap
                            && Math.abs(other.centerY() - center) < 1.2f * gap) {
                        if (++probes > 64) break nextHead;
                        int mx = Math.round((head.centerX() + other.centerX()) / 2);
                        int my = Math.round((center + other.centerY() - gap) / 2);
                        if (heads.stream().anyMatch(c -> Math.abs(c.centerX() - mx) < .8f * gap
                                && Math.abs(c.centerY() - my) < 2.5f * gap)) continue;
                        float mid = fullHeadRow(gray, w, h, mx, my, gap);
                        if (mid < 0 || Math.abs(mid - my) > .6f * gap) continue;
                        int radius = Math.round(.55f * gap), midY = Math.round(mid);
                        if (midY < radius || midY + radius >= h || mx < radius || mx + radius >= w) continue;
                        int key = 0, mask = 0, ink = 0, moment = 0;
                        for (int row = midY - radius; row <= midY + radius; row++) {
                            for (int col = mx - radius; col <= mx + radius; col++) {
                                int at = row*w+col;
                                if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD) mask++;
                                if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY) key++;
                                if ((gray[at] & 255) < 165) { ink++; moment += col - mx; }
                            }
                        }
                        if (mask < .03f * gap * gap || key < .2f * gap * gap || ink < .85f * gap * gap) continue;
                        float centerX = mx + (float) moment / ink;
                        if (Math.abs(centerX - mx) > .12f * gap
                                || add.stream().anyMatch(c -> Math.abs(c.centerX() - centerX) < gap)) continue;
                        int l = downBeamLine(gray, w, h, x, Math.round(center), mx, midY, gap);
                        int r = downBeamLine(gray, w, h, mx, midY, Math.round(other.centerX()),
                                Math.round(other.centerY()), gap);
                        if (l < 0 || r < 0 || Math.abs(l-r) > .45f * gap) continue;
                        add.add(new Component(ink, mx - radius, mx + radius, midY - radius, midY + radius, centerX, mid));
                        heads.set(i, new Component(head.area(), head.minX(), head.maxX(), head.minY(),
                                Math.round(2 * center - head.minY()), head.centerX(), center));
                        break;
                    }
                    if (dx < 1.7f * gap || dx > 3.1f * gap || other.area() < .75f * gap * gap
                            || Math.abs(other.centerY() - center) > 1.4f * gap) continue;
                    if (++probes > 64) break nextHead;
                    int line = downBeamLine(gray, w, h, Math.round(other.centerX()), Math.round(other.centerY()),
                            x, Math.round(center), gap);
                    if (line < 0) continue;
                    heads.set(i, new Component(head.area(), head.minX(), head.maxX(), head.minY(),
                            Math.round(2 * center - head.minY()), head.centerX(), center));
                    break;
                }
            } else if (width >= 1.6f * height && center < 0) {
                for (var a : heads) {
                    if (x - a.centerX() < .75f * gap || x - a.centerX() > 2 * gap
                            || y - a.centerY() < 2.3f * gap || y - a.centerY() > 4.6f * gap
                            || a.area() < .85f * gap * gap) continue;
                    for (var b : heads) {
                        if (b.centerX() - x < .85f * gap || b.centerX() - x > 2 * gap
                                || Math.abs(a.centerY() - b.centerY()) > 1.1f * gap || b.area() < .85f * gap * gap)
                            continue;
                        if (++probes > 64) break nextHead;
                        int line = downBeamLine(gray, w, h, Math.round(a.centerX()), Math.round(a.centerY()),
                                Math.round(b.centerX()), Math.round(b.centerY()), gap);
                        if (line >= 0 && Math.abs(y - line) < .3f * gap) {
                            aliases.add(head);
                            continue nextHead;
                        }
                    }
                }
            }
        }
        if (!aliases.isEmpty()) heads.removeAll(aliases);
        heads.addAll(add);
    }

    static float fullHeadRow(byte[] gray, int w, int h, int x, int y, float gap) {
        int half = Math.round(.52f * gap), first = y - Math.round(gap), last = y + Math.round(1.2f * gap);
        if (first < 0 || last >= h || x < half || x + half >= w) return -1;
        int start = first;
        float center = -1;
        for (int row = first; row <= last; row++) {
            int ink = 0;
            for (int col = x - half; col < x + half; col++) if ((gray[row*w+col] & 255) < 150) ink++;
            if (ink >= .68f * gap) continue;
            if (row - start >= .72f * gap) {
                if (center >= 0 || row - start > 1.24f * gap || start == first) return -1;
                center = (start + row - 1) * .5f;
            }
            start = row + 1;
        }
        return last - start >= .5f * gap ? -1 : center;
    }

    static int downBeamLine(byte[] gray, int w, int h, int ax, int ay, int bx, int by, float gap) {
        int left = ax - Math.round(.55f * gap), right = bx - Math.round(.55f * gap);
        if (left < gap || right + gap >= w || right - left < 1.65f * gap || right - left > 3.3f * gap
                || Math.min(ay,by) < 0 || Math.max(ay,by) + 5 * gap >= h) return -1;
        int inset = Math.round(.33f * gap), half = Math.round(.17f * gap), edge = Math.round(.68f * gap);
        int start = left + inset, end = right - inset, mid = (left + right) / 2;
        for (int y = Math.max(ay, by) + Math.round(2.25f * gap); y < Math.min(ay, by) + 4.8f * gap; y++) {
            if ((gray[y*w+mid] & 255) >= 160) continue;
            for (int slope = -4; slope <= 4; slope++) {
                int dark = 0, top = 0, bottom = 0;
                for (int x = start; x <= end; x++) {
                    int p = (y + Math.round((x - mid) * slope * .1f)) * w + x;
                    if ((gray[p] & 255) < 165 && (gray[p-half*w] & 255) < 165
                            && (gray[p+half*w] & 255) < 165) dark++;
                    if ((gray[p-edge*w] & 255) > 185) top++;
                    if ((gray[p+edge*w] & 255) > 185) bottom++;
                }
                int length = end - start + 1;
                if (dark >= .9f * length && Math.min(top, bottom) >= .53f * length
                        && downPost(gray, w, left, ay, y + Math.round((left - mid) * slope * .1f), gap)
                        && downPost(gray, w, right, by, y + Math.round((right - mid) * slope * .1f), gap))
                    return y;
            }
        }
        return -1;
    }

    private static boolean downPost(byte[] gray, int w, int x, int start, int end, float gap) {
        for (int col = x - Math.round(.2f * gap); col <= x + .2f * gap; col++) {
            int paper = 0;
            for (int y = start; y <= end; y++) {
                int i = y * w + col;
                if ((gray[i] & 255) > 165 && (gray[i-1] & 255) > 165 && (gray[i+1] & 255) > 165) paper++;
            }
            if (paper <= .11f * (end - start + 1)) return true;
        }
        return false;
    }

    static List<Component> wideSingleBeamTipHeads(
            byte[] gray, byte[] raw, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.pitchTrack == null ? staff.gap : staff.pitchTrack.at(head.centerX())[1];
            if (head.maxX() - head.minX() + 1 > gap * 1.2f
                    || head.maxY() - head.minY() + 1 > gap * .85f
                    || head.area() > gap * gap * .6f) continue;
            List<int[]> owners = new ArrayList<>();
            for (Component main : heads) {
                if (main == head
                        || main.area() < Math.max(gap * gap, head.area() * 2f)
                        || Math.abs(main.centerX() - head.centerX()) > gap * 6
                        || Math.abs(main.centerY() - head.centerY()) < gap * 2
                        || Math.abs(main.centerY() - head.centerY()) > gap * 6
                        || nearestHeadStaff(staffs, main.centerY()) != staff) continue;
                int[] stem = attachedRawStem(gray, width, height, main, gap);
                // A taller shaft of the next attack may sit just outside the oval.
                // Probe its own downstroke before discarding this owner.
                if (stem != null && stem[2] < 0 && stem[0] > main.maxX()
                        && main.centerY() < head.centerY() && Math.abs(main.centerX()-head.centerX()) < gap)
                    stem = SingleShaftChords.directionalVoiceShaft(gray,width,height,main,gap,1,170,2f);
                if (stem != null && Math.abs(stem[1] - head.centerY()) < gap * 1.8f) owners.add(stem);
            }
            if (owners.size() < 2) continue;
            int[] reverse = raw == gray || raw == null ? null : attachedRawStem(gray, width, height, head, gap);
            boolean found = false;
            for (int[] a : owners)
                for (int[] b : owners) {
                    if (a == b || found) continue;
                    if (reverse != null && StemOwnedBeamTip.crossedSingle(gray, width, height,
                            a, b, reverse, head.centerX(), head.centerY(), gap)
                            && StemOwnedBeamTip.crossedSingle(raw, width, height,
                                    a, b, reverse, head.centerX(), head.centerY(), gap)) {
                        found = true;
                        continue;
                    }
                    if (Math.abs(a[1] - head.centerY()) >= gap * 1.1f
                            || Math.abs(b[1] - head.centerY()) >= gap * 1.1f) continue;
                    if (StemOwnedBeamTip.compactSingleBeam(gray,raw,width,height,a,b,
                            head.centerX(),head.centerY(),head.maxX()-head.minX()+1,head.maxY()-head.minY()+1,
                            head.area(),gap)) {
                        found = true;
                        continue;
                    }
                    if (StemOwnedBeamTip.wideSingleBeam(
                            gray,
                            width,
                            height,
                            a,
                            b,
                            head.centerX(),
                            head.centerY(),
                            head.maxX() - head.minX() + 1,
                            head.maxY() - head.minY() + 1,
                            head.area(),
                            gap)) found = true;
                }
            if (found) rejected.add(head);
        }
        return rejected;
    }

    /**
     * Small semantic islands at a beam endpoint can borrow the actual note's stem. Reject only a
     * thin beam tip on a stem already attached to a larger head.
     */
    static List<Component> beamJunctionHeads(
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        long literalBeamWorkRemaining = 64_000_000L;
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.pitchTrack == null ? staff.gap : staff.pitchTrack.at(head.centerX())[1];
            boolean pairedCorner =
                    head.maxX() - head.minX() + 1 <= gap * .65f
                            && head.maxY() - head.minY() + 1 <= gap * 1.1f
                            && head.area() <= gap * gap * .36f;
            boolean thinCorner =
                    head.maxX() - head.minX() + 1 <= gap * .85f
                            && head.maxY() - head.minY() + 1 <= gap * .85f
                            && head.area() <= gap * gap * .50f;
            boolean mergedStrip =
                    head.maxX() - head.minX() + 1 <= gap * 2.05f
                            && head.maxY() - head.minY() + 1 >= gap * 1.05f
                            && head.maxY() - head.minY() + 1 <= gap * 1.6f
                            && head.area() <= gap * gap * 1.8f;
            if (!thinCorner && !pairedCorner && !mergedStrip) continue;
            for (Component main : heads) {
                boolean originalMainSize =
                        main.area() >= (mergedStrip ? gap * gap * .8f : head.area() * 3f);
                boolean reducedPairSize =
                        !originalMainSize
                                && thinCorner
                                && main.area() >= Math.max(gap * gap, head.area() * 2.5f);
                if (main == head
                        || !originalMainSize && !reducedPairSize
                        || Math.abs(main.centerX() - head.centerX()) > gap * 1.5f
                        || Math.abs(main.centerY() - head.centerY()) < gap * 2
                        || Math.abs(main.centerY() - head.centerY()) > gap * 6
                        || nearestHeadStaff(staffs, main.centerY()) != staff) continue;
                int stemInk =
                        BeamInkThreshold.at(
                                gray,
                                width,
                                height,
                                Math.round(main.centerX()),
                                Math.round(Math.min(main.centerY(), head.centerY())),
                                Math.round(Math.max(main.centerY(), head.centerY())),
                                gap);
                // at() uses paper minus 32. Keep the original pale-stem fallback on
                // paper at or above 185; shaded paper must not extend the shaft.
                if (stemInk >= 185 - 32) stemInk = 205;
                else stemInk += 15;
                int[] stem =
                        StemAttachmentEvidence.attachedRawStem(
                                gray,
                                width,
                                height,
                                main,
                                gap,
                                Math.max(1, Math.round(gap * .16f)),
                                Math.min(170, stemInk));
                // The default probe uses the same blank allowance and threshold 170.
                if (stem == null && stemInk < 170) stem = attachedRawStem(gray, width, height, main, gap);
                if (stem == null)
                    stem =
                            StemAttachmentEvidence.attachedRawStem(
                                    gray,
                                    width,
                                    height,
                                    main,
                                    gap,
                                    Math.max(1, Math.round(gap * .3f)),
                                    Math.min(205, stemInk));
                if (stem == null
                        || stem[0] < head.minX() - gap * .2f
                        || stem[0] > head.maxX() + gap * .2f
                        || Math.abs(stem[1] - head.centerY()) > gap * (mergedStrip ? 1.5f : 1.1f))
                    continue;
                boolean owned = false;
                for (Component other : heads) {
                    if (other == head
                            || other == main
                            || other.area()
                                    < Math.max(
                                            mergedStrip
                                                    ? gap * gap * .8f
                                                    : head.area() * (reducedPairSize ? 2.5f : 3f),
                                            gap * gap)
                            || Math.abs(other.centerX() - main.centerX())
                                    > gap * (pairedCorner ? 16 : 6)
                            || nearestHeadStaff(staffs, other.centerY()) != staff) continue;
                    int[] partner =
                            StemAttachmentEvidence.attachedRawStem(
                                    gray,
                                    width,
                                    height,
                                    other,
                                    gap,
                                    Math.max(1, Math.round(gap * .16f)),
                                    Math.min(170, stemInk));
                    if (partner == null && stemInk < 170)
                        partner = attachedRawStem(gray, width, height, other, gap);
                    if (originalMainSize
                            && (mergedStrip || pairedCorner)
                            && StemOwnedBeamTip.mergedCorner(
                                    gray,
                                    width,
                                    height,
                                    stem,
                                    partner,
                                    head.centerX(),
                                    head.centerY(),
                                    head.maxX() - head.minX() + 1,
                                    head.maxY() - head.minY() + 1,
                                    head.area(),
                                    gap)) {
                        owned = true;
                        break;
                    }
                    if ((pairedCorner || thinCorner)
                            && StemOwnedBeamTip.pairedCorner(
                                    gray,
                                    width,
                                    height,
                                    stem,
                                    partner,
                                    head.centerX(),
                                    head.centerY(),
                                    head.maxX() - head.minX() + 1,
                                    head.maxY() - head.minY() + 1,
                                    head.area(),
                                    gap,
                                    reducedPairSize)) {
                        owned = true;
                        break;
                    }
                    if (originalMainSize
                            && StemOwnedBeamTip.matches(
                                    gray,
                                    width,
                                    height,
                                    stem,
                                    partner,
                                    head.centerX(),
                                    head.centerY(),
                                    head.maxX() - head.minX() + 1,
                                    head.maxY() - head.minY() + 1,
                                    head.area(),
                                    gap)) {
                        owned = true;
                        break;
                    }
                    if (originalMainSize
                            && thinCorner
                            && partner != null
                            && partner[2] == stem[2]
                            && literalBeamWorkRemaining > 0) {
                        long memberBoxPixels =
                                ((long) head.maxX() - head.minX() + 1)
                                        * ((long) head.maxY() - head.minY() + 1);
                        if (memberBoxPixels < 1 || memberBoxPixels > 65536) continue;
                        // Bound the exact semantic flood before its arrays or traversal.
                        // Peak local arrays are <=9*65536 bytes plus array headers;
                        // no component data is retained across attempts.
                        long memberWork = 64L * memberBoxPixels + 4096;
                        if (memberWork > literalBeamWorkRemaining) {
                            literalBeamWorkRemaining = 0;
                            continue;
                        }
                        literalBeamWorkRemaining -= memberWork;
                        int[] members = PrintedNoteValues.completeHeadMembers(labels, width, height, head);
                        if (members != null) {
                            int[] left = stem[0] < partner[0] ? stem : partner;
                            int[] right = stem[0] < partner[0] ? partner : stem;
                            long allowance = Math.min(32_000_000L, literalBeamWorkRemaining);
                            var result =
                                    LiteralStaffCompleteBeamJoint.observe(
                                            gray,
                                            width,
                                            height,
                                            left[0],
                                            right[0],
                                            staff.top,
                                            gap,
                                            head.centerX(),
                                            head.centerY(),
                                            head.minX(),
                                            head.minY(),
                                            head.maxX(),
                                            head.maxY(),
                                            (right[1] - left[1]) / (float) (right[0] - left[0]),
                                            new LiteralStaffCompleteBeamJoint.Budget(allowance),
                                            new LiteralStaffCompleteBeamJoint.Ownership(
                                                    labels, members, left[1], right[1], left[2]));
                            literalBeamWorkRemaining -= allowance - result.workRemaining();
                            if (result.complete()) {
                                owned = true;
                                break;
                            }
                        }
                    }
                }
                if (owned
                        || originalMainSize
                                && thinCorner
                                && RawBeamShapeEvidence.narrowBeamTip(gray, width, height, stem[0], head.centerY(), gap)) {

                    rejected.add(head);
                    break;
                }
            }
        }
        for (Component cap : crossStaffSingleBeamCaps(gray, width, height, heads, staffs, 64_000_000L))
            if (!rejected.contains(cap)) rejected.add(cap);
        return rejected;
    }

    private static final class CrossStaffBeamBudget {
        long remaining;
        boolean exhausted;
        CrossStaffBeamBudget(long work) { remaining = Math.max(0, work); }
        boolean take(long work) {
            if (work < 0 || work > remaining) { exhausted = true; remaining = 0; return false; }
            remaining -= work;
            return true;
        }
    }

    private record CrossStaffBeamOwner(Staff staff, float gap, int[] stem) {}

    /** A long source-staff shaft can terminate in the other admitted grand-staff member. */
    private static List<Component> crossStaffSingleBeamCaps(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs,
            long workLimit) {
        if (gray == null || width < 1 || height < 1 || gray.length != (long) width * height
                || heads == null || staffs == null) return List.of();
        var budget = new CrossStaffBeamBudget(workLimit);
        var proofs = new java.util.IdentityHashMap<Component, CrossStaffBeamOwner>();
        List<Component> result = new ArrayList<>();
        for (Component cap : heads) {
            if (!budget.take(1L + staffs.size())) return List.of();
            Staff capStaff = nearestHeadStaff(staffs, cap.centerY());
            if (capStaff == null || capStaff.count != 2) continue;
            if (!budget.take(staffs.size())) return List.of();
            int capIndex = staffs.indexOf(capStaff);
            int sourceIndex = capStaff.index == 0 ? capIndex + 1 : capIndex - 1;
            if (sourceIndex < 0 || sourceIndex >= staffs.size()) continue;
            Staff source = staffs.get(sourceIndex);
            if (source.count != 2 || source.index + capStaff.index != 1) continue;
            float gap = capStaff.pitchTrack == null ? capStaff.gap : capStaff.pitchTrack.at(cap.centerX())[1];
            if (!Float.isFinite(gap) || gap * .7f < 8 || gap > Math.min(width, height) / 8f
                    || cap.maxX() - cap.minX() + 1 > gap * .65f
                    || cap.maxY() - cap.minY() + 1 > gap * .65f
                    || cap.area() > gap * gap * .25f) continue;
            if (!budget.take((long) Math.ceil(16 * gap * gap + 64))) return List.of();
            // A genuine raw oval survives even when the model retained only its tiny cap.
            if (FilledSparseBeamHead.matches(gray, width, height, cap.centerX(), cap.centerY(), gap)
                    || FilledSparseBeamHead.matches(gray, width, height,
                            cap.centerX(), cap.centerY(), gap * .7f)) continue;
            boolean found = false;
            for (Component main : heads) {
                if (!budget.take(1)) return List.of();
                if (main == cap || main.area() < Math.max(gap * gap * .8f, cap.area() * 3f)
                        || Math.abs(main.centerX() - cap.centerX()) > gap * 1.5f
                        || Math.abs(main.centerY() - cap.centerY()) <= gap * 6
                        || Math.abs(main.centerY() - cap.centerY()) > gap * 12) continue;
                CrossStaffBeamOwner mainProof = crossStaffBeamOwner(
                        gray, width, height, main, staffs, proofs, budget);
                if (budget.exhausted) return List.of();
                if (mainProof == null || mainProof.staff != source
                        || Math.abs(mainProof.gap - gap) > gap * .2f) continue;
                int[] stem = mainProof.stem;
                if (stem[0] < cap.minX() - gap * .2f || stem[0] > cap.maxX() + gap * .2f
                        || Math.abs(stem[1] - cap.centerY()) > gap * 1.1f
                        || (cap.centerY() - main.centerY()) * stem[2] <= gap * 6) continue;
                for (Component peer : heads) {
                    if (!budget.take(1)) return List.of();
                    if (peer == cap || peer == main
                            || peer.area() < Math.max(gap * gap * .8f, cap.area() * 3f)
                            || Math.abs(peer.centerX() - main.centerX()) < gap * 2
                            || Math.abs(peer.centerX() - main.centerX()) > gap * 6
                            || Math.abs(peer.centerY() - cap.centerY()) <= gap * 6
                            || Math.abs(peer.centerY() - cap.centerY()) > gap * 12) continue;
                    CrossStaffBeamOwner peerProof = crossStaffBeamOwner(
                            gray, width, height, peer, staffs, proofs, budget);
                    if (budget.exhausted) return List.of();
                    if (peerProof == null || peerProof.staff != source
                            || Math.abs(peerProof.gap - gap) > gap * .2f
                            || peerProof.stem[2] != stem[2]) continue;
                    if (!budget.take((long) Math.ceil(128 * gap * gap * gap + 4096))) return List.of();
                    if (StemOwnedBeamTip.matches(gray, width, height, stem, peerProof.stem,
                            cap.centerX(), cap.centerY(), cap.maxX() - cap.minX() + 1,
                            cap.maxY() - cap.minY() + 1, cap.area(), gap)) {
                        found = true;
                        break;
                    }
                }
                if (found) break;
            }
            if (found) result.add(cap);
        }
        return List.copyOf(result);
    }

    /** Invocation-local ownership cache; no unproved or foreign staff can lend a shaft. */
    private static CrossStaffBeamOwner crossStaffBeamOwner(
            byte[] gray, int width, int height, Component head, List<Staff> staffs,
            java.util.IdentityHashMap<Component, CrossStaffBeamOwner> proofs,
            CrossStaffBeamBudget budget) {
        if (!budget.take(1)) return null;
        if (proofs.containsKey(head)) return proofs.get(head);
        if (!budget.take(1L + staffs.size())) return null;
        Staff owner = nearestHeadStaff(staffs, head.centerY());
        CrossStaffBeamOwner result = null;
        if (owner != null && owner.count == 2) {
            float gap = owner.pitchTrack == null ? owner.gap : owner.pitchTrack.at(head.centerX())[1];
            if (Float.isFinite(gap) && gap >= 8 && gap <= Math.min(width, height) / 8f) {
                if (!budget.take((long) Math.ceil(128 * gap * gap + 64 * gap + 1024))) return null;
                if (head.area() >= gap * gap * .8f && FilledHeadContours.printedFilledOval(gray, width, head, gap)) {
                    int[] stem = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap,
                            Math.max(1, Math.round(gap * .16f)), 205, 12);
                    if (stem != null && Math.abs(stem[1] - head.centerY()) >= gap * 6
                            && Math.abs(stem[1] - head.centerY()) <= gap * 12)
                        result = new CrossStaffBeamOwner(owner, gap, stem);
                }
            }
        }
        proofs.put(head, result);
        return result;
    }

    static List<Component> outlinedHookHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.maxX() - head.minX() + 1 > gap * .65f
                    || head.maxY() - head.minY() + 1 > gap * .6f
                    || head.area() > gap * gap * .25f
                    || attachedRawStem(gray, width, height, head, gap) != null) continue;
            for (Component main : heads) {
                if (main == head
                        || nearestHeadStaff(staffs, main.centerY()) != staff
                        || main.area() < head.area() * 3
                        || Math.abs(main.centerX() - head.centerX()) > gap * 1.5f) continue;
                int[] stem = attachedRawStem(gray, width, height, main, gap);
                if (OutlinedHookHead.matches(
                        gray,
                        width,
                        height,
                        head.centerX(),
                        head.centerY(),
                        head.maxX() - head.minX() + 1,
                        head.maxY() - head.minY() + 1,
                        head.area(),
                        main.centerX(),
                        main.centerY(),
                        main.area(),
                        stem,
                        gap)) {
                    rejected.add(head);
                    break;
                }
            }
        }
        return rejected;
    }

    /**
     * Reject a tiny beam-tip island only when its own attached shaft leads to a sustained narrow
     * beam with no oval bulge. An independent head thickens it.
     */
    static List<Component> isolatedBeamTipHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.maxX() - head.minX() + 1 > gap * .85f
                    || head.maxY() - head.minY() + 1 > gap * .6f
                    || head.area() > gap * gap * .36f) continue;
            boolean anchored = false;
            for (Component other : heads)
                if (other != head
                        && nearestHeadStaff(staffs, other.centerY()) == staff
                        && Math.abs(other.centerX() - head.centerX()) > gap * .6f
                        && Math.abs(other.centerX() - head.centerX()) < gap * 4f
                        && Math.abs(other.centerY() - head.centerY()) < gap * 4f
                        && other.area() >= head.area() * .8f) anchored = true;
            if (!anchored) continue;
            int[] stem = attachedRawStem(gray, width, height, head, gap);
            if (stem != null
                    && (stem[1] < staff.top - gap * .3f || stem[1] > staff.bottom + gap * .3f)
                    && RawBeamShapeEvidence.narrowBeamTip(gray, width, height, stem[0], head.centerY(), gap * .9f))
                rejected.add(head);
        }
        return rejected;
    }

    /**
     * A small curved flag below an upper grace head can be labelled as a second notehead where the
     * staff begins. Require a larger aligned head.
     */
    static List<Component> trailingGraceFlagHeads(
            List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.centerY() < staff.top - gap * .1f
                    || head.centerY() > staff.top + gap * .6f
                    || head.area() > gap * gap * .35f
                    || head.maxX() - head.minX() + 1 > gap * .75f
                    || head.maxY() - head.minY() + 1 > gap * .95f) continue;
            for (Component upper : heads) {
                if (upper == head
                        || nearestHeadStaff(staffs, upper.centerY()) != staff
                        || upper.centerY() > staff.top - gap * .75f
                        || upper.centerY() < staff.top - gap * 2.1f
                        || head.centerY() - upper.centerY() < gap * 1.55f
                        || head.centerY() - upper.centerY() > gap * 2.1f
                        || Math.abs(head.centerX() - upper.centerX()) > gap * .2f
                        || upper.area() < head.area() * 1.2f
                        || upper.maxX() - upper.minX() + 1 < (head.maxX() - head.minX() + 1) * 1.1f
                        || upper.maxY() - upper.minY() + 1 > gap * .8f) continue;
                rejected.add(head);
                break;
            }
        }
        return rejected;
    }

    static List<Component> returningFlagHeadFragments(byte[] gray, byte[] original, int width,
            int height, List<Component> heads, List<Staff> staffs) {
        if (gray == null || original == null || gray.length != (long) width * height
                || original.length != gray.length) return List.of();
        var rejected = new ArrayList<Component>();
        for (var head : heads) {
            var staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (gap < 7 || gap > 28 || head.area() > gap * gap * .5f
                    || head.maxX() - head.minX() + 1 > gap * .8f
                    || head.maxY() - head.minY() + 1 > gap * .9f
                    || attachedRawStem(gray, width, height, head, gap) != null
                    || original != gray && attachedRawStem(original, width, height, head, gap) != null)
                continue;
            for (var parent : heads) {
                float dy = head.centerY() - parent.centerY();
                if (dy < gap * 1.6f || dy > gap * 3.5f || Math.abs(head.centerX() - parent.centerX()) > gap * .5f
                        || parent.area() < head.area() * 2 || nearestHeadStaff(staffs, parent.centerY()) != staff)
                    continue;
                var anchor = new NoteSlideDetector.Head(parent.centerX(), parent.centerY(), gap, staff.index, 0);
                if (DownFlagBranchOwnership.ownsReturningFragment(gray, width, height, anchor,
                            head.minX(), head.minY(), head.maxX(), head.maxY())
                        && (original == gray || DownFlagBranchOwnership.ownsReturningFragment(
                                original, width, height, anchor, head.minX(), head.minY(), head.maxX(), head.maxY()))) {
                    rejected.add(head);
                    break;
                }
            }
        }
        return rejected;
    }

    /**
     * A stemless semantic island inside a diagonal flag is not a notehead. Require a long
     * uninterrupted sloping print instead of an oval core.
     */
    static List<Component> inclinedFlagTipHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.area() < gap * gap * .35f
                    || head.area() > gap * gap * .55f
                    || head.maxX() - head.minX() + 1 < gap * .9f
                    || head.maxX() - head.minX() + 1 > gap * 1.15f
                    || head.maxY() - head.minY() + 1 < gap * .6f
                    || head.maxY() - head.minY() + 1 > gap * .9f
                    || head.centerY() < staff.top + gap * 1.2f
                    || head.centerY() > staff.top + gap * 2.3f
                    || attachedRawStem(gray, width, height, head, gap) != null) continue;
            int first = Math.round(gap * .4f), last = Math.round(gap * 1.8f);
            boolean diagonal = false;
            for (int side : new int[] {-1, 1})
                for (int vertical : new int[] {-1, 1})
                    for (float slope : new float[] {.35f, .4f, .45f, .5f, .55f, .6f}) {
                        int supported = 0, total = 0;
                        for (int d = first; d <= last; d++) {
                            int x = Math.round(head.centerX()) + side * d;
                            int y = Math.round(head.centerY()) + vertical * Math.round(slope * d);
                            if (x < 0 || x >= width || y < 0 || y >= height) break;
                            total++;
                            if ((gray[y * width + x] & 255) < 155) supported++;
                        }
                        if (total >= gap * 1.3f && supported >= total * .94f) diagonal = true;
                    }
            if (diagonal) rejected.add(head);
        }
        return rejected;
    }

    /**
     * A small stemless mask fragment can sit inside a single printed beam. Two larger heads must
     * independently anchor both ends of a thin beam.
     */
    static List<Component> singleBeamInteriorHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.area() > gap * gap * .36f
                    || head.maxX() - head.minX() + 1 > gap * .85f
                    || head.maxY() - head.minY() + 1 > gap * .65f
                    || attachedRawStem(gray, width, height, head, gap) != null) continue;
            List<int[]> stems = new ArrayList<>();
            for (Component main : heads) {
                if (main == head
                        || main.area() < head.area() * 3
                        || nearestHeadStaff(staffs, main.centerY()) != staff
                        || Math.abs(main.centerX() - head.centerX()) > gap * 6
                        || Math.abs(main.centerY() - head.centerY()) < gap * 1.5f
                        || Math.abs(main.centerY() - head.centerY()) > gap * 6) continue;
                int[] stem = attachedRawStem(gray, width, height, main, gap);
                if (stem != null && Math.abs(stem[1] - head.centerY()) < gap * 3) stems.add(stem);
            }
            boolean found = false;
            for (int[] left : stems)
                for (int[] right : stems) {
                    if (found
                            || left[2] != right[2]
                            || left[0] >= head.minX() - gap * .2f
                            || right[0] <= head.maxX() + gap * .2f
                            || right[0] - left[0] < gap * 2
                            || right[0] - left[0] > gap * 6) continue;
                    if (RawBeamShapeEvidence.thinBeamBetween(
                                    gray,
                                    width,
                                    height,
                                    left[0],
                                    left[1],
                                    right[0],
                                    right[1],
                                    head.centerX(),
                                    head.centerY(),
                                    gap)
                            || shortParallelBeam(gray, width, height, left, right, head, gap)) {
                        rejected.add(head);
                        found = true;
                    }
                }
        }
        return rejected;
    }

    /** A secondary beam can end between the two stems of its complete primary beam. */
    private static boolean shortParallelBeam(
            byte[] gray,
            int width,
            int height,
            int[] left,
            int[] right,
            Component head,
            float gap) {
        float slope = (right[1] - left[1]) / (float) (right[0] - left[0]);
        float primaryY = left[1] + slope * (head.centerX() - left[0]);
        int px = Math.round(head.centerX()), py = Math.round(primaryY), radius = Math.round(gap);
        if (px < 0 || px >= width || py - radius < 0 || py + radius >= height) return false;
        int search = Math.max(2, Math.round(gap * .45f));
        for (int step = 0;
                step < search && py >= 0 && py < height && (gray[py * width + px] & 255) >= 165;
                step++) py -= left[2];
        if (py - radius < 0 || py + radius >= height || (gray[py * width + px] & 255) >= 165)
            return false;
        int inkTop = py, inkBottom = py;
        while (inkTop > py - radius && (gray[(inkTop - 1) * width + px] & 255) < 165) inkTop--;
        while (inkBottom < py + radius && (gray[(inkBottom + 1) * width + px] & 255) < 165)
            inkBottom++;
        if (inkBottom - inkTop + 1 < gap * .25f || inkBottom - inkTop + 1 > gap * .8f) return false;
        primaryY = (inkTop + inkBottom) * .5f;

        float separation = (primaryY - head.centerY()) * left[2];
        if (separation < gap * .5f
                || separation > gap * 1.35f
                || !RawBeamShapeEvidence.thinBeamBetween(
                        gray,
                        width,
                        height,
                        left[0],
                        left[1],
                        right[0],
                        right[1],
                        head.centerX(),
                        primaryY,
                        gap)) return false;
        int margin = Math.max(2, Math.round(gap * .18f));
        for (int[] end : new int[][] {left, right}) {
            float distance = Math.abs(end[0] - head.centerX());
            if (distance < gap * .65f || distance > gap * 2.3f) continue;
            int direction = end[0] > head.centerX() ? 1 : -1;
            int start = Math.round(head.centerX()), finish = end[0] - direction * margin;
            int low = Integer.MAX_VALUE, high = 0, columns = 0;
            boolean valid = true;
            for (int x = start; direction * (finish - x) >= 0; x += direction) {
                int y = Math.round(head.centerY() + slope * (x - head.centerX()));
                if (x < 0
                        || x >= width
                        || y - radius < 0
                        || y + radius >= height
                        || (gray[y * width + x] & 255) >= 165) {
                    valid = false;
                    break;
                }
                int top = y, bottom = y;
                while (top > y - radius && (gray[(top - 1) * width + x] & 255) < 165) top--;
                while (bottom < y + radius && (gray[(bottom + 1) * width + x] & 255) < 165)
                    bottom++;
                int span = bottom - top + 1;
                if (span < gap * .35f || span > gap * .8f) {
                    valid = false;
                    break;
                }
                low = Math.min(low, span);
                high = Math.max(high, span);
                columns++;
            }
            if (!valid || columns < gap * .65f || high - low > Math.ceil(gap * .2f)) continue;
            // The short stroke must actually reach the already established stem.
            for (int x = finish; direction * (end[0] - x) >= 0; x += direction) {
                int y = Math.round(head.centerY() + slope * (x - head.centerX()));
                if ((gray[y * width + x] & 255) >= 165) {
                    valid = false;
                    break;
                }
            }
            if (valid) return true;
        }
        return false;
    }

    static byte[] withoutBeamHeadIslands(
            byte[] labels, int width, List<Component> rejected) {
        if (rejected.isEmpty()) return labels;
        byte[] result = labels.clone();
        for (Component head : rejected)
            for (int y = head.minY(); y <= head.maxY(); y++)
                for (int x = head.minX(); x <= head.maxX(); x++)
                    if (result[y * width + x] == OmrMeasurePostProcessor.NOTEHEAD)
                        result[y * width + x] = 0;
        return result;
    }

    /**
     * A small finger numeral can sit directly beneath its beamed note. It has no stem of its own,
     * while the aligned full-sized note has an upward stem. Requiring that ownership protects
     * independently stemmed low notes.
     */
    static List<Component> detachedFingeringHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.centerY() < staff.bottom + gap * .3f
                    || head.centerY() > staff.bottom + gap * 1.1f
                    || head.area() > gap * gap * .6f
                    || head.maxX() - head.minX() + 1 > gap * 1.05f
                    || head.maxY() - head.minY() + 1 > gap * .85f
                    || attachedRawStem(gray, width, height, head, gap) != null) continue;
            for (Component main : heads) {
                if (main == head
                        || nearestHeadStaff(staffs, main.centerY()) != staff
                        || Math.abs(main.centerX() - head.centerX()) > gap * .3f
                        || head.centerY() - main.centerY() < gap * 2.2f
                        || head.centerY() - main.centerY() > gap * 3.4f
                        || main.area() < Math.max(head.area() * 2f, gap * gap)) continue;
                int[] stem = attachedRawStem(gray, width, height, main, gap);
                if (stem != null && stem[2] < 0) {
                    rejected.add(head);
                    break;
                }
            }
        }
        return rejected;
    }

    static Map<Component, Component> highLedgerHookFragments(
            byte[] gray, byte[] original, int width, int height, List<Component> heads, List<Staff> staffs) {
        Map<Component, Component> owned = new java.util.IdentityHashMap<>();
        if (gray == null || original == null) return owned;
        for (var fragment : heads) {
            var staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null || staff.count != 1) continue;
            float gap = staff.gap, offset = fragment.centerY() - staff.top;
            if (gap < 10 || gap > 27 || offset < gap * .16f || offset > gap * .63f
                    || fragment.area() > gap * gap * .38f
                    || fragment.maxX() - fragment.minX() + 1 > gap * .97f
                    || fragment.maxY() - fragment.minY() + 1 > gap * .76f) continue;
            var following = new ArrayList<Component>();
            var previous = new ArrayList<Component>();
            for (var note : heads) {
                if (note.area() < gap * gap * .80f || note.maxX() - note.minX() + 1 < gap) continue;
                float advance = note.centerX() - fragment.centerX(), depth = fragment.centerY() - note.centerY();
                if (depth < gap * 3.1f || depth > gap * 4.15f) continue;
                if (advance >= gap * .98f && advance <= gap * 1.22f) following.add(note);
                if (advance >= -gap * 4.35f && advance <= -gap * 3.9f) previous.add(note);
            }
            if (following.size() != 1 || previous.size() != 1) continue;
            var owner = following.get(0);
            var peer = previous.get(0);
            if (Math.abs(owner.centerY() - peer.centerY()) > gap * .22f) continue;
            if (OwnedTertiaryBeamlets.ownsHighLedgerHookOnStaffLine(
                            gray, width, height, fragment.centerX(), fragment.centerY(),
                            owner.centerX(), owner.centerY(), peer.centerX(), peer.centerY(), gap, staff.top)
                    && OwnedTertiaryBeamlets.ownsHighLedgerHookOnStaffLine(
                            original, width, height, fragment.centerX(), fragment.centerY(),
                            owner.centerX(), owner.centerY(), peer.centerX(), peer.centerY(), gap, staff.top))
                owned.put(fragment, owner);
        }
        return owned;
    }

    static Map<Component, Component> compactBackwardHookFragments(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        Map<Component, Component> owned = new java.util.IdentityHashMap<>();
        if (gray == null) return owned;
        for (Component fragment : heads) {
            var staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (fragment.area() > gap * gap * .50f
                    || fragment.maxX() - fragment.minX() + 1 > gap * .93f
                    || fragment.maxY() - fragment.minY() + 1 > gap * .81f) continue;
            var previous = new ArrayList<Component>();
            var following = new ArrayList<Component>();
            for (Component head : heads) {
                if (head.area() < gap * gap * 1.02f
                        || head.maxX() - head.minX() + 1 < gap
                        || nearestHeadStaff(staffs, head.centerY()) != staff) continue;
                float advance = head.centerX() - fragment.centerX();
                float below = fragment.centerY() - head.centerY();
                if (advance >= -gap * 2.15f
                        && advance <= -gap * 1.05f
                        && below >= gap * .75f
                        && below <= gap * 1.63f) previous.add(head);
                if (advance >= gap * .81f
                        && advance <= gap * 1.32f
                        && below >= gap * 2.21f
                        && below <= gap * 2.61f) following.add(head);
            }
            if (previous.size() != 1 || following.size() != 1) continue;
            var peer = previous.get(0);
            var owner = following.get(0);
            if (OwnedTertiaryBeamlets.ownsCompactBackwardHookAlias(
                    gray,
                    width,
                    height,
                    fragment.centerX(),
                    fragment.centerY(),
                    owner.centerX(),
                    owner.centerY(),
                    peer.centerX(),
                    peer.centerY(),
                    gap)) owned.put(fragment, owner);
        }
        return owned;
    }

    /** A tall detached handwritten loop can lend only its top lobe to the notehead mask. */
    static List<Component> detachedTallFingeringHeads(
            byte[] gray, byte[] original, int width, int height,
            List<Component> heads, List<Staff> staffs) {
        if (gray == null || original == null || original.length != gray.length) return List.of();
        var rejected = new ArrayList<Component>();
        for (Component lobe : heads) {
            Staff staff = nearestHeadStaff(staffs, lobe.centerY());
            if (staff == null || staff.count != 1 || staff.gap < 10 || staff.gap > 26) continue;
            float gap = staff.gap;
            float below = (lobe.centerY() - staff.bottom) / gap;
            if (below < 1.32f || below > 1.9f || lobe.area() > gap * gap * .60f
                    || lobe.maxX() - lobe.minX() + 1 > gap * 1.04f
                    || lobe.maxY() - lobe.minY() + 1 > gap * .92f
                    || attachedRawStem(gray, width, height, lobe, gap * .65f) != null
                    || attachedRawStem(original, width, height, lobe, gap * .65f) != null
                    || Float.isFinite(LedgerLineEvidence.printedLedgerLine(gray, width, height, lobe, staff.bottom + gap, gap, true))
                    || Float.isFinite(LedgerLineEvidence.printedLedgerLine(original, width, height, lobe, staff.bottom + gap, gap, true)))
                continue;
            for (Component note : heads) {
                float above = (lobe.centerY() - note.centerY()) / gap;
                if (above < 4.0f || above > 5.1f
                        || Math.abs(note.centerX() - lobe.centerX()) > gap * .25f
                        || nearestHeadStaff(staffs, note.centerY()) != staff
                        || note.area() < gap * gap || note.area() < lobe.area() * 2f) continue;
                int[] shaft = attachedRawStem(gray, width, height, note, gap);
                int[] rawShaft = attachedRawStem(original, width, height, note, gap);
                if (shaft == null || shaft[2] != 1 || !java.util.Arrays.equals(shaft, rawShaft)
                        || lobe.minY() - shaft[1] < gap * .50f || lobe.minY() - shaft[1] > gap * 1.45f)
                    continue;
                if (detachedFingeringBowl(gray, width, height, lobe, gap)
                        && detachedFingeringBowl(original, width, height, lobe, gap)) {
                    rejected.add(lobe);
                    break;
                }
            }
        }
        return rejected;
    }

    private static boolean detachedFingeringBowl(
            byte[] gray, int width, int height, Component lobe, float gap) {
        int left = Math.max(0, Math.round(lobe.centerX() - gap * .70f));
        int right = Math.min(width - 1, Math.round(lobe.centerX() + gap * 2.25f));
        int top = Math.max(0, Math.round(lobe.centerY() - gap * .70f));
        int bottom = Math.min(height - 1, Math.round(lobe.centerY() + gap * 3));
        var ink = RawNumeralComponents.capture(gray, width, height, left, top, right, bottom,
                165, () -> {}, () -> {});
        for (var glyph : ink.components()) {
            int w = glyph.right - glyph.left + 1, h = glyph.bottom - glyph.top + 1;
            if (glyph.left <= left || glyph.right >= right || glyph.top <= top || glyph.bottom >= bottom
                    || h < gap * 2.35f || h > gap * 3.15f || w < gap * 1.42f || w > gap * 2.15f
                    || lobe.centerY() - glyph.top < 0 || lobe.centerY() - glyph.top > gap * .49f
                    || glyph.right - lobe.centerX() < gap * 1.1f
                    || glyph.left > lobe.minX() + 1 || glyph.top > lobe.minY() + 1
                    || glyph.right < lobe.maxX() - 1 || glyph.bottom < lobe.maxY())
                continue;
            int overlap = 0;
            for (int i = 0; i < glyph.size(); i++) {
                int pixel = glyph.pixel(i);
                int x = pixel % width, y = pixel / width;
                if (x >= lobe.minX() && x <= lobe.maxX() && y >= lobe.minY() && y <= lobe.maxY()) overlap++;
            }
            if (overlap < lobe.area() * .8f) continue;
            int innerLeft = glyph.left + Math.round(w * .37f);
            int innerRight = glyph.left + Math.round(w * .78f);
            int center = glyph.left + Math.round(w * .56f);
            int opened = 0;
            for (int y = glyph.top + Math.round(h * .55f); y <= glyph.top + Math.round(h * .78f); y++) {
                if (RasterEvidence.grayInk(gray, width, glyph.left, innerLeft, y, y, 165) > 0
                        && (gray[y * width + center] & 255) >= 210
                        && RasterEvidence.grayInk(gray, width, innerRight, glyph.right, y, y, 165) > 0) opened++;
            }
            if (opened < h * .14f) continue;
            for (int y = glyph.top + Math.round(h * .83f); y <= glyph.top + Math.round(h * .95f); y++) {
                if (RasterEvidence.grayInk(gray, width, innerLeft, innerRight, y, y, 165)
                        >= (innerRight - innerLeft + 1) * .92f) return true;
            }
        }
        return false;
    }

    /**
     * A thick merged strip can retain the same two rails that visibly separate in the next span.
     * Require a tiny, stemless island and stable raw thickness on both sides of its entire box.
     */
    static boolean mergedStripBeforeClosedBeam(
            byte[] gray,
            int width,
            int height,
            int[] left,
            int[] right,
            Component island,
            Staff staff,
            List<Component> heads) {
        float gap = staff.gap;
        if (left[2] != 1
                || right[2] != 1
                || island.area() > gap * gap * .15f
                || island.maxX() - island.minX() + 1 > gap * .52f
                || island.maxY() - island.minY() + 1 > gap * .38f
                || attachedRawStem(gray, width, height, island, gap) != null) return false;
        float slope = (right[1] - left[1]) / (float) (right[0] - left[0]);
        if (Math.abs(slope) > .10f) return false;
        int margin = Math.max(4, Math.round(gap * .6f));
        int start = island.minX() - margin, end = island.maxX() + margin;
        if (start <= left[0] + gap * .34f || end >= right[0] - gap * .34f) return false;
        int minTop = height, maxTop = -height, minBottom = height, maxBottom = -height;
        for (int x = start; x <= end; x++) {
            int shaftEnd = Math.round(left[1] + (x - left[0]) * slope);
            int first = shaftEnd - Math.round(gap * 1.76f),
                    last = shaftEnd - Math.round(gap * .23f);
            if (first < 0 || last >= height) return false;
            int top = height, bottom = -1, ink = 0;
            for (int y = first; y <= last; y++) {
                if ((gray[y * width + x] & 255) >= 165) continue;
                top = Math.min(top, y);
                bottom = y;
                ink++;
            }
            if (ink < gap * 1.25f
                    || bottom - top + 1 > ink + 1
                    || x >= island.minX()
                            && x <= island.maxX()
                            && (island.minY() < top || island.maxY() > bottom)) return false;
            minTop = Math.min(minTop, top - shaftEnd);
            maxTop = Math.max(maxTop, top - shaftEnd);
            minBottom = Math.min(minBottom, bottom - shaftEnd);
            maxBottom = Math.max(maxBottom, bottom - shaftEnd);
        }
        if (maxTop - minTop > gap * .16f || maxBottom - minBottom > gap * .16f) return false;
        for (Component head : heads) {
            float advance = head.centerX() - right[0], separation = island.centerY() - head.centerY();
            if (advance < gap * 2
                    || advance > gap * 5.4f
                    || separation < gap * 1.65f
                    || separation > gap * 3.6f
                    || head.area() < gap * gap * 1.05f) continue;
            int[] next = attachedRawStem(gray, width, height, head, gap);
            if (next != null
                    && Math.abs(next[1] - right[1]) <= gap * .6f
                    && BeamedFlatBarline.closedDownstemPair(gray, width, height, right, next, gap))
                return true;
        }
        return false;
    }

    /** A short rising beam can lend its right shaft to a spurious upward note. */
    private static boolean risingBeamCap(byte[] gray, byte[] raw, int width, int height,
            Component cap, List<Component> heads, float gap) {
        if (gap < 12 || cap.area() > gap * gap * .85f
                || cap.maxX() - cap.minX() + 1 > gap * 1.5f || cap.maxY() - cap.minY() + 1 > gap * 1.1f)
            return false;
        int[] borrowed = attachedRawStem(gray, width, height, cap, gap);
        if (borrowed == null || borrowed[2] != -1) return false;
        for (var right : heads) {
            if (right.centerX() <= cap.centerX() || right.centerX() - cap.centerX() > gap * 1.4f
                    || Math.abs(right.centerY() - borrowed[1]) > gap * .6f
                    || cap.centerY() - right.centerY() < gap * 2.9f
                    || right.area() < gap * gap * .75f) continue;
            int[] b = attachedRawStem(gray, width, height, right, gap);
            if (b == null || b[2] != 1 || Math.abs(b[0] - borrowed[0]) > gap * .14f
                    || !filledBeamEndpointCore(gray, width, height, right, gap)) continue;
            for (var left : heads) {
                if (left.centerX() >= cap.centerX() || cap.centerX() - left.centerX() > gap * 1.5f
                        || left.area() < gap * gap * .75f || cap.centerY() - left.centerY() < gap * 2.2f
                        || left.centerY() - right.centerY() < gap * .3f
                        || left.centerY() - right.centerY() > gap * 1.3f) continue;
                int[] a = attachedRawStem(gray, width, height, left, gap);
                if (a == null || a[2] != 1 || b[0] - a[0] < gap * 1.8f || b[0] - a[0] > gap * 2.7f
                        || a[1] - b[1] < gap * .35f || a[1] - b[1] > gap * .9f
                        || cap.minX() < a[0] + gap * .3f || cap.maxX() > b[0] + gap * .2f
                        || !DotRestOwnership.dotNeighborBody(gray, width, height, left, gap)
                        || !DotRestOwnership.dotNeighborBody(raw, width, height, left, gap)) continue;
                float y = a[1] + (b[1] - a[1]) * (cap.centerX() - a[0]) / (b[0] - a[0]);
                if (y - cap.centerY() >= gap * .1f && y - cap.centerY() <= gap * .56f
                        && risingBeamInk(gray, width, height, a, b, gap)
                        && risingBeamInk(raw, width, height, a, b, gap)) return true;
            }
        }
        return false;
    }

    static boolean risingBeamInk(byte[] ink, int width, int height, int[] a, int[] b, float gap) {
        int margin = Math.round(gap * .2f), first = a[0] + margin, last = b[0] - margin;
        float slope = (b[1] - a[1]) / (float) (b[0] - a[0]);
        if (!BeamCountEvidence.continuousBeamRail(ink, width, height, a, slope, first, last, Math.round(gap * .31f)))
            return false;
        // A real opposing head would bulge beyond the straight edges of the rail.
        int above = 0, below = 0;
        for (int x = first; x <= last; x++) {
            int y = Math.round(a[1] + slope * (x - a[0]));
            int top = y - Math.round(gap * .86f), bottom = y + Math.round(gap * .24f);
            if (top < 0 || bottom >= height) return false;
            if ((ink[top * width + x] & 255) < 165) above++;
            if ((ink[bottom * width + x] & 255) < 165) below++;
        }
        return Math.max(above, below) <= (last - first + 1) * .38f;
    }

    /** Staff ink can fuse a narrow down-beam pair through its center and leave two mask caps. */
    static List<Component> splitDownBeamMasks(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<Component> heads, List<Staff> staffs) {
        if (gray == null || source == null) return List.of();
        List<Component> rejected = new ArrayList<>();
        for (var cap : heads) {
            var staff = nearestHeadStaff(staffs, cap.centerY());
            if (staff == null || staff.count < 2) continue;
            float gap = staff.gap;
            if (staff.count == 2 && staff.index == 0 && source != gray
                    && risingBeamCap(gray, source, width, height, cap, heads, gap)) {
                rejected.add(cap);
                continue;
            }
            if (cap.area() < gap * gap * .18f || cap.area() > gap * gap * .38f
                    || cap.maxX() - cap.minX() + 1 > gap * 1.1f || cap.maxY() - cap.minY() + 1 > gap * 1.05f
                    || filledBeamEndpointCore(gray, width, height, cap, gap)) continue;
            var borrowed = attachedRawStem(gray, width, height, cap, gap);
            if (borrowed == null || borrowed[2] != -1) continue;
            for (var right : heads) {
                if (right == cap || right.area() < gap * gap || right.centerX() <= cap.centerX()
                        || right.centerX() - cap.centerX() > gap * 1.4f
                        || Math.abs(right.centerY() - borrowed[1]) > gap
                        || cap.centerY() - right.centerY() < gap * 2.5f
                        || nearestHeadStaff(staffs, right.centerY()) != staff) continue;
                var end = attachedRawStem(gray, width, height, right, gap);
                if (end == null || end[2] != 1 || Math.abs(end[0] - borrowed[0]) > gap * .14f
                        || !filledBeamEndpointCore(gray, width, height, right, gap)) continue;
                for (var left : heads) {
                    if (left == cap || left.area() < gap * gap || left.centerX() >= cap.centerX()
                            || cap.centerX() - left.centerX() > gap * 1.55f
                            || cap.centerY() - left.centerY() < gap * 1.5f
                            || nearestHeadStaff(staffs, left.centerY()) != staff) continue;
                    var start = attachedRawStem(gray, width, height, left, gap);
                    if (start == null || start[2] != 1 || start[0] >= cap.minX()
                            || end[0] - start[0] < gap * 1.6f || end[0] - start[0] > gap * 2.2f
                            || start[1] - end[1] < gap * .3f || start[1] - end[1] > gap * .8f
                            || !filledBeamEndpointCore(gray, width, height, left, gap)
                            || !splitDownBeamInk(gray, width, height, start, end, gap)
                            || !splitDownBeamInk(source, width, height, start, end, gap)) continue;
                    for (var island : heads) {
                        if (island == cap || nearestHeadStaff(staffs, island.centerY()) != staff
                                || island.area() > gap * gap * .18f
                                || island.maxX() - island.minX() + 1 > gap * .65f
                                || island.maxY() - island.minY() + 1 > gap * .55f
                                || island.centerX() < start[0] || island.maxX() >= start[0] + gap * .7f
                                || attachedRawStem(gray, width, height, island, gap) != null
                                || !containedBySplitDownBeam(labels, width, height, island, start, end, gap)
                                || !containedBySplitDownBeam(labels, width, height, cap, start, end, gap))
                            continue;
                        if (!rejected.contains(island)) rejected.add(island);
                        if (!rejected.contains(cap)) rejected.add(cap);
                    }
                }
            }
        }
        return rejected;
    }

    static boolean splitDownBeamInk(
            byte[] gray, int width, int height, int[] start, int[] end, float gap) {
        int span = end[0] - start[0];
        float slope = (end[1] - start[1]) / (float) span;
        int margin = Math.round(gap * .18f), low = Math.round(gap * .27f);
        int high = Math.round(gap * 1.03f), seam = Math.round(gap * .76f);
        int first = start[0] + margin, last = end[0] - margin;
        if (!BeamCountEvidence.continuousBeamRail(gray, width, height, start, slope, first, last, low)
                || !BeamCountEvidence.continuousBeamRail(gray, width, height, start, slope, first, last, high)) return false;
        int leftOpen = 0, rightOpen = 0;
        for (int x = first; x <= last; x++) {
            int y = Math.round(start[1] + slope * (x - start[0])) - seam;
            if (y < 0 || y >= height || (gray[y * width + x] & 255) < 175) continue;
            if (x - start[0] <= span / 3) leftOpen++;
            if (end[0] - x <= span / 3) rightOpen++;
        }
        return leftOpen >= gap * .21f && rightOpen >= gap * .21f;
    }

    private static boolean containedBySplitDownBeam(
            byte[] labels, int width, int height, Component fragment, int[] start, int[] end, float gap) {
        var members = PrintedNoteValues.completeHeadMembers(labels, width, height, fragment);
        if (members == null) return false;
        float slope = (end[1] - start[1]) / (float) (end[0] - start[0]);
        for (int pixel : members) {
            int x = pixel % width, y = pixel / width;
            float offset = start[1] + slope * (x - start[0]) - y;
            if (x < start[0] || x > end[0] + 2 || offset < gap * .4f || offset > gap * 1.55f)
                return false;
        }
        return true;
    }

    /** Tiny stemless mask islands inside a proven reduced two-beam pair are beam ink. */
    static List<Component> reducedPairBeamIslands(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component island : heads) {
            Staff owner = nearestHeadStaff(staffs, island.centerY());
            if (owner == null) continue;
            float gap = owner.gap;
            if (island.area() > gap * gap * .25f
                    || island.maxX() - island.minX() + 1 > gap * .6f
                    || island.maxY() - island.minY() + 1 > gap * .6f
                    || attachedRawStem(gray, width, height, island, gap * .65f) != null) continue;
            for (Component a : heads) {
                if (a == island
                        || nearestHeadStaff(staffs, a.centerY()) != owner
                        || a.area() < island.area() * 2
                        || a.area() > gap * gap * .65f
                        || a.maxX() - a.minX() + 1 > gap
                        || a.maxY() - a.minY() + 1 > gap * .85f
                        || a.centerX() >= island.centerX()
                        || a.centerY() - island.centerY() < gap * 1.1f
                        || a.centerY() - island.centerY() > gap * 3.5f) continue;
                int[] first = attachedRawStem(gray, width, height, a, gap * .65f);
                if (first == null || first[2] != -1 || first[0] >= island.minX()) continue;
                for (Component b : heads) {
                    if (b == island
                            || b == a
                            || nearestHeadStaff(staffs, b.centerY()) != owner
                            || b.area() < island.area() * 2
                            || b.area() > gap * gap * .65f
                            || b.maxX() - b.minX() + 1 > gap
                            || b.maxY() - b.minY() + 1 > gap * .85f
                            || b.centerX() <= island.centerX()
                            || b.centerY() - island.centerY() < gap * 1.1f
                            || b.centerY() - island.centerY() > gap * 3.5f) continue;
                    int[] last = attachedRawStem(gray, width, height, b, gap * .65f);
                    if (last == null
                            || last[2] != -1
                            || last[0] <= island.maxX()
                            || last[0] - first[0] < gap
                            || last[0] - first[0] > gap * 2.5f) continue;
                    float expected =
                            first[1]
                                    + (last[1] - first[1])
                                            * (island.centerX() - first[0])
                                            / (last[0] - first[0]);
                    if (island.minY() < expected - gap * .2f
                            || island.maxY() > expected + gap * 1.1f
                            || PairedGraceBeamInk.count(gray, width, height, first, last, gap) != 2)
                        continue;
                    if (!rejected.contains(island)) rejected.add(island);
                }
            }
        }
        return rejected;
    }

    /** A semantic beam cap can borrow the downward continuation of its real grace shaft. */
    private static List<Component> reducedPairBorrowedShaftHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        return reducedPairBorrowedShaftHeads(gray, width, height, heads, staffs, new ArrayList<>());
    }

    static List<Component> reducedPairBorrowedShaftHeads(
            byte[] gray,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs,
            List<Component> graces) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component cap : heads) {
            Staff owner = nearestHeadStaff(staffs, cap.centerY());
            if (owner == null) continue;
            float gap = owner.gap;
            if (cap.area() > gap * gap * .8f
                    || cap.maxX() - cap.minX() + 1 > gap * 1.5f
                    || cap.maxY() - cap.minY() + 1 > gap) continue;
            int[] borrowed = attachedRawStem(gray, width, height, cap, gap * .65f);
            if (borrowed == null || borrowed[2] != 1) continue;
            for (Component a : heads) {
                if (a == cap
                        || nearestHeadStaff(staffs, a.centerY()) != owner
                        || a.area() < gap * gap * .25f
                        || a.area() > gap * gap * .65f
                        || a.maxX() - a.minX() + 1 > gap
                        || a.maxY() - a.minY() + 1 > gap * .85f
                        || a.centerX() >= cap.centerX()
                        || a.centerY() - cap.centerY() < gap * 1.1f
                        || a.centerY() - cap.centerY() > gap * 3.5f) continue;
                int[] first = attachedRawStem(gray, width, height, a, gap * .65f);
                if (first == null
                        || first[2] != -1
                        || Math.abs(first[0] - borrowed[0]) > gap * .2f
                        || Math.abs(borrowed[1] - a.centerY()) > gap * .6f) continue;
                for (Component b : heads) {
                    if (b == cap
                            || b == a
                            || nearestHeadStaff(staffs, b.centerY()) != owner
                            || b.area() < gap * gap * .25f
                            || b.area() > gap * gap * .65f
                            || b.maxX() - b.minX() + 1 > gap
                            || b.maxY() - b.minY() + 1 > gap * .85f
                            || b.centerX() <= cap.centerX()
                            || b.centerY() - cap.centerY() < gap * 1.1f
                            || b.centerY() - cap.centerY() > gap * 3.5f) continue;
                    int[] last = attachedRawStem(gray, width, height, b, gap * .65f);
                    if (last == null
                            || last[2] != -1
                            || last[0] - first[0] < gap * .95f
                            || last[0] - first[0] > gap * 2.5f
                            || cap.minX() < first[0] - gap * .2f
                            || cap.maxX() > last[0] + gap * .2f) continue;
                    float expected =
                            first[1]
                                    + (last[1] - first[1])
                                            * (cap.centerX() - first[0])
                                            / (last[0] - first[0]);
                    if (cap.minY() < expected - gap * .3f
                            || cap.maxY() > expected + gap * 1.1f
                            || (PairedGraceBeamInk.count(gray, width, height, first, last, gap) != 2
                                    && !RawBeamShapeEvidence.compactInnerBeamChannel(
                                            gray, width, height, first, last, gap))) continue;
                    if (!rejected.contains(cap)) rejected.add(cap);
                    if (!graces.contains(a)) graces.add(a);
                    if (!graces.contains(b)) graces.add(b);
                }
            }
        }
        return rejected;
    }

    static boolean shortMergedBeamBetween(
            byte[] gray,
            int width,
            int height,
            int[] left,
            int[] right,
            Component head,
            Staff staff) {
        float gap = staff.gap;
        int first = left[0] + Math.round(gap * .4f), last = right[0] - Math.round(gap * .65f);
        if (last - first < gap * 1.7f) return false;
        float slope = (right[1] - left[1]) / (float) (right[0] - left[0]);
        if (Math.abs(slope) > .4f) return false;
        int valid = 0,
                total = 0,
                leftValid = 0,
                rightValid = 0,
                paired = 0,
                radius = Math.round(gap * 1.35f);
        for (int x = first; x <= last; x++) {
            int predicted = Math.round(head.centerY() + slope * (x - head.centerX()));
            if (x < 0 || x >= width || predicted - radius < 0 || predicted + radius >= height)
                return false;
            total++;
            int top = height, bottom = -1, runStart = -1, previousEnd = -1, previousSize = 0;
            boolean twoCores = false;
            for (int y = predicted - radius; y <= predicted + radius + 1; y++) {
                boolean ink =
                        y <= predicted + radius
                                && (Math.abs(y - predicted) <= gap * .65f
                                        || HeaderMeterInk.offHeaderStaffLine(y, staff.top, gap))
                                && (gray[y * width + x] & 255) < 165;
                if (ink) {
                    top = Math.min(top, y);
                    bottom = Math.max(bottom, y);
                    if (runStart < 0) runStart = y;
                } else if (runStart >= 0) {
                    int size = y - runStart;
                    if (previousSize >= gap * .3f
                            && size >= gap * .3f
                            && runStart - previousEnd - 1 <= gap * .3f) twoCores = true;
                    previousEnd = y - 1;
                    previousSize = size;
                    runStart = -1;
                }
            }
            if (bottom < top) continue;
            int span = bottom - top + 1;
            if (span < gap * .85f
                    || span > gap * 1.8f
                    || Math.abs((top + bottom) * .5f - predicted) > gap * .35f) continue;
            valid++;
            if (x < head.centerX()) leftValid++;
            else rightValid++;
            if (twoCores) paired++;
        }
        return total >= gap * 1.7f
                && valid >= total * .75f
                && paired >= gap * .45f
                && leftValid >= gap * .35f
                && rightValid >= gap * .55f;
    }
}
