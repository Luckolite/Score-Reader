// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.AccidentalPitchCenters.isNaturalGlyph;
import static io.github.luckolite.interpreter.NaturalSignEvidence.offsetNaturalWing;
import static io.github.luckolite.interpreter.NaturalSignEvidence.splitNaturalBar;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class AccidentalRailEvidence {
    private AccidentalRailEvidence() {}

    /** A finite secondary lane belongs to two independently recognized stem owners. */
    private static List<Component> partialBeamContourHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        // A chord's members often request the same stem at the same scale.
        // Reuse only identical measurements within this raster pass.
        var stems = new IdentityHashMap<Component, int[]>();
        float cachedGap = Float.NaN;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float[] frame = staff.pitchTrack == null ? null : staff.pitchTrack.at(head.centerX());
            float gap = frame == null ? staff.gap : frame[1];
            if (gap != cachedGap) {
                stems.clear();
                cachedGap = gap;
            }
            // A short beam crossing a rule can appear as a compact head.
            // Fit both shafts at the printed spacing before testing the tip.
            int dx = head.maxX() - head.minX() + 1, dy = head.maxY() - head.minY() + 1;
            if (gap >= 9 && gap <= 24 && Math.max(dx, dy) <= .85f * gap
                    && Math.min(dx, dy) >= .5f * gap && head.area() >= .24f * gap * gap) {
                float bottom = frame == null ? staff.bottom : frame[0];
                var rules = PrintedDirectionStaff.printedRules(gray, width, height, head.centerX(), bottom, gap);
                if (rules != null && rules[1] < gap && rules[1] >= .9f * gap) {
                    float line = (rules[0] - head.centerY()) / rules[1];
                    if (line >= -.2f && line <= 4.2f && Math.abs(line - Math.round(line)) <= .2f
                            && ownedPartialBeam(gray, width, height, heads, staffs, staff, head, rules[1], null)) {
                        rejected.add(head);
                        continue;
                    }
                }
            }
            if (ownedPartialBeam(gray, width, height, heads, staffs, staff, head, gap, stems))
                rejected.add(head);
        }
        return rejected;
    }

    private static boolean ownedPartialBeam(byte[] gray, int width, int height, List<Component> heads,
            List<Staff> staffs, Staff staff, Component head, float gap, IdentityHashMap<Component, int[]> stems) {
        if (head.maxX() - head.minX() + 1 > gap * 1.5f
                || head.maxY() - head.minY() + 1 > gap * 1.05f
                || head.area() > gap * gap * 1.2f) return false;
        List<int[]> owners = new ArrayList<>();
        owner: for (Component main : heads) {
            float verticalClearance = Math.max(head.minY() - main.maxY(), main.minY() - head.maxY());
            if (main == head
                    || main.area() < Math.max(gap * gap * .9f, head.area() * 1.25f)
                    || Math.abs(main.centerX() - head.centerX()) > gap * 6
                    || verticalClearance < gap * .45f
                    || Math.abs(main.centerY() - head.centerY()) > gap * 7
                    || nearestHeadStaff(staffs, main.centerY()) != staff) continue;
            int[] stem = stems == null ? null : stems.get(main);
            if (stem == null && (stems == null || !stems.containsKey(main))) {
                stem = attachedRawStem(gray, width, height, main, gap);
                if (stems != null) stems.put(main, stem);
            }
            if (stem == null || (head.centerY() - main.centerY()) * stem[2] <= 0
                    || Math.abs(stem[1] - head.centerY()) > gap * 1.8f) continue;
            // Chord members can return the same shaft. Avoid rescanning its rails.
            for (int[] prior : owners)
                if (prior[0] == stem[0] && prior[1] == stem[1] && prior[2] == stem[2]) continue owner;
            for (int[] prior : owners)
                if (PartialBeamHeadContour.proved(gray, width, height, prior, stem, head.centerX(),
                        head.centerY(), head.minX(), head.minY(), head.maxX(), head.maxY(), head.area(), gap)) return true;
            owners.add(stem);
        }
        return false;
    }

    /**
     * Two complete notes can bound a short pair of merged beams. A head-sized semantic island
     * inside that strip belongs to the beams even when one neighboring stem passes through the
     * island's raw-image column.
     */
    private static List<Component> shortPairedMergedBeamHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.area() > gap * gap * .55f
                    || head.maxX() - head.minX() + 1 > gap * 1.1f
                    || head.maxY() - head.minY() + 1 > gap * .9f) continue;
            List<int[]> left = new ArrayList<>(), right = new ArrayList<>();
            for (Component main : heads) {
                if (main == head
                        || main.area() < Math.max(head.area() * 2.2f, gap * gap * 1.05f)
                        || nearestHeadStaff(staffs, main.centerY()) != staff
                        || Math.abs(main.centerX() - head.centerX()) > gap * 3.5f
                        || Math.abs(main.centerY() - head.centerY()) < gap * 2
                        || Math.abs(main.centerY() - head.centerY()) > gap * 6) continue;
                int[] stem = attachedRawStem(gray, width, height, main, gap);
                if (stem == null || Math.abs(stem[1] - head.centerY()) > gap * 1.5f) continue;
                if (stem[0] < head.minX() - gap * .25f) left.add(stem);
                if (stem[0] > head.maxX() + gap * .25f) right.add(stem);
            }
            boolean found = false;
            for (int[] a : left)
                for (int[] b : right) {
                    if (a[2] != b[2] || b[0] - a[0] < gap * 2 || b[0] - a[0] > gap * 6) continue;
                    if (BeamJunctionOwnership.shortMergedBeamBetween(gray, width, height, a, b, head, staff)
                            || BeamJunctionOwnership.mergedStripBeforeClosedBeam(
                                    gray, width, height, a, b, head, staff, heads)) found = true;
                }
            if (found) rejected.add(head);
        }
        return rejected;
    }

    private static List<Component> narrowPairedBeamHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.area() > gap * gap * .4f
                    || head.maxX() - head.minX() + 1 > gap * .8f
                    || head.maxY() - head.minY() + 1 > gap * .8f) continue;
            List<int[]> left = new ArrayList<>(), right = new ArrayList<>();
            for (Component main : heads) {
                if (main == head
                        || main.area() < Math.max(head.area() * 2.5f, gap * gap * .9f)
                        || nearestHeadStaff(staffs, main.centerY()) != staff
                        || Math.abs(main.centerX() - head.centerX()) > gap * 2.5f
                        || Math.abs(main.centerY() - head.centerY()) < gap * 1.3f
                        || Math.abs(main.centerY() - head.centerY()) > gap * 5) continue;
                int[] stem = attachedRawStem(gray, width, height, main, gap);
                if (stem == null || Math.abs(stem[1] - head.centerY()) > gap * 2) continue;
                if (stem[0] < head.minX()) left.add(stem);
                if (stem[0] > head.maxX()) right.add(stem);
            }
            for (int[] a : left)
                for (int[] b : right)
                    if (RawBeamShapeEvidence.narrowParallelBeamInk(
                                    gray, width, height, a, b, head.centerX(), head.centerY(), gap)
                            && !rejected.contains(head)) rejected.add(head);
        }
        return rejected;
    }

    /**
     * A tiny mask island may sit on one core of a paired beam, close to its end. The seam between
     * the two cores is offset from the island itself.
     */
    private static List<Component> offsetParallelBeamIslandHeads(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> rejected = new ArrayList<>();
        if (gray == null) return rejected;
        for (Component head : heads) {
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (head.area() > gap * gap * .25f
                    || head.maxX() - head.minX() + 1 > gap * .75f
                    || head.maxY() - head.minY() + 1 > gap * .45f
                    || attachedRawStem(gray, width, height, head, gap) != null) continue;
            if (ParallelBeamTip.matches(
                            gray, width, height, head.centerX(), head.centerY() + gap * .5f, gap)
                    || ParallelBeamTip.matches(
                            gray, width, height, head.centerX(), head.centerY() - gap * .5f, gap))
                rejected.add(head);
        }
        return rejected;
    }

    /**
     * A natural's right upper connector can be mislabeled as a small head. Require the complete
     * natural from both its accidental seed and the joined candidate, with an independent
     * full-sized following note as crop anchor.
     */
    /** Suppress a notehead label on a right arm of a separately owned double sharp. */
    static List<Component> doubleSharpArmHeads(
            byte[] gray,
            byte[] source,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs,
            List<AccidentalCandidate> accidentals) {
        List<Component> result = new ArrayList<>();
        if (gray == null
                || source == null
                || gray.length != (long) width * height
                || source.length != gray.length) return result;
        for (var arm : heads) {
            var staff = nearestHeadStaff(staffs, arm.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (arm.area() > gap * gap * .38f
                    || arm.maxX() - arm.minX() + 1 > gap * .8f
                    || arm.maxY() - arm.minY() + 1 > gap * .8f) continue;
            for (var accidental : accidentals) {
                var shape = accidental.component();
                if (accidental.label() != 0
                        || arm.minX() < shape.minX()
                        || arm.maxX() > shape.maxX() + Math.round(gap * .10f)
                        || arm.minY() < shape.minY() - Math.round(gap * .10f)
                        || arm.maxY() > shape.maxY()
                        || arm.centerX() < shape.centerX() + gap * .14f
                        || Math.abs(arm.centerY() - shape.centerY()) < gap * .20f) continue;
                if (attachedRawStem(gray, width, height, arm, gap) != null
                        || attachedRawStem(source, width, height, arm, gap) != null) continue;
                Component owner = null;
                for (var head : heads) {
                    if (head == arm
                            || head.minX() <= arm.maxX()
                            || head.minX() - shape.maxX() > gap * .95f
                            || Math.abs(head.centerY() - shape.centerY()) > gap * .35f
                            || head.area() < gap * gap * .58f
                            || head.maxX() - head.minX() + 1 < gap * .88f
                            || nearestHeadStaff(staffs, head.centerY()) != staff
                            || !doubleSharpArmInPrintedCross(
                                    gray, source, width, height, shape, arm, head, gap)
                            || attachedRawStem(gray, width, height, head, gap) == null
                            || attachedRawStem(source, width, height, head, gap) == null) continue;
                    if (owner != null) {
                        owner = null;
                        break;
                    }
                    owner = head;
                }
                if (owner != null) {
                    result.add(arm);
                    break;
                }
            }
        }
        return result;
    }

    /** A semantic union can reach into the adjacent head's stem while the cross ends earlier. */
    private static boolean doubleSharpArmInPrintedCross(
            byte[] gray, byte[] source, int width, int height,
            Component shape, Component arm, Component owner, float gap) {
        int separation = Math.max(1, (int) Math.ceil(gap * .12f));
        if (owner.minX() - shape.maxX() >= separation
                && doubleSharpInBothPlanes(gray, source, width, height,
                        shape.minX(), shape.minY(), shape.maxX(), shape.maxY(), gap)) return true;
        if (shape.maxX() - shape.minX() + 1 <= gap * 1.15f) return false;
        int inset = Math.round(gap * .19f);
        int leftLimit = Math.min(arm.minX(), shape.minX() + inset);
        int rightLimit = Math.max(arm.maxX(), shape.maxX() - Math.round(gap * .25f));
        int topLimit = Math.min(arm.minY(), shape.minY() + 1);
        int bottomLimit = Math.max(arm.maxY(), shape.maxY() - inset);
        for (int right = Math.min(shape.maxX() - 1, owner.minX() - separation);
                right >= rightLimit; right--) {
            for (int left = shape.minX(); left <= leftLimit; left++) {
                if (arm.centerX() < (left + right) * .5f + gap * .14f) continue;
                for (int top = shape.minY(); top <= topLimit; top++) {
                    for (int bottom = shape.maxY(); bottom >= bottomLimit; bottom--) {
                        float centerY = (top + bottom) * .5f;
                        if (arm.centerY() > centerY - gap * .20f
                                || Math.abs(owner.centerY() - centerY) > gap * .35f) continue;
                        if (doubleSharpInBothPlanes(
                                gray, source, width, height, left, top, right, bottom, gap)) return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean doubleSharpInBothPlanes(
            byte[] gray, byte[] source, int width, int height,
            int left, int top, int right, int bottom, float gap) {
        return DoubleSharpGlyph.matchesRaw(gray, width, height, left, top, right, bottom, gap)
                && DoubleSharpGlyph.matchesRaw(source, width, height, left, top, right, bottom, gap);
    }

    /** A filled-looking island inside a natural can be one of its crossbars. */
    static List<Component> filterParallelBeams(byte[] labels, byte[] gray, byte[] annotationGray,
            int width, int height, List<Component> heads, List<Component> rawHeadComponents,
            List<Staff> staffs, List<MeasureRegion> measures, List<Component> rejectedBeamHeads) {
        rejectedBeamHeads.addAll(BeamJunctionOwnership.singleBeamInteriorHeads(gray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(shortPairedMergedBeamHeads(gray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(narrowPairedBeamHeads(gray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(
                BeamJunctionOwnership.splitDownBeamMasks(labels, gray, annotationGray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(offsetParallelBeamIslandHeads(gray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(BeamJunctionOwnership.reducedPairBeamIslands(gray, width, height, heads, staffs));
        List<Component> recoveredBeamCapGraces = new ArrayList<>();
        rejectedBeamHeads.addAll(
                BeamJunctionOwnership.reducedPairBorrowedShaftHeads(
                        gray, width, height, heads, staffs, recoveredBeamCapGraces));
        rejectedBeamHeads.addAll(ChordBeamSupport.ownedSlopedBeamFragments(labels, gray, annotationGray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(ChordBeamSupport.terminalSecondaryHookHeads(
                labels, gray, annotationGray, width, height, heads, staffs, measures));
        rejectedBeamHeads.addAll(
                ChordBeamSupport.borrowedInnerDoubleRailHeads(labels, gray, annotationGray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(
                locallyScaledDoubleRailFragments(gray, width, height, heads, staffs, measures));
        rejectedBeamHeads.addAll(OpposedBeamEvidence.enclosedDoubleRailIslands(labels, gray, annotationGray,
                width, height, heads, rawHeadComponents, staffs));
        rejectedBeamHeads.addAll(BeamMaskEvidence.staffRuleBeamMasks(
                labels, gray, annotationGray, width, height, heads, staffs));
        return recoveredBeamCapGraces;
    }

    static List<SixteenthBeamRailAlias.Tip> rejectBeamMasks(byte[] labels, byte[] gray, byte[] annotationGray, int width, int height,
            List<Component> heads, List<Staff> staffs, List<Component> rejectedBeamHeads) {
        rejectedBeamHeads.addAll(BeamJunctionOwnership.wideSingleBeamTipHeads(gray, annotationGray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(partialBeamContourHeads(gray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(LedgerHeadRecovery.mergedPartialBeamMaskHeads(gray, width, height, heads, staffs));
        rejectedBeamHeads.addAll(BassRailContinuity.mergedBeamInteriorHeads(gray, width, height, heads, staffs));
        var tips = new ArrayList<SixteenthBeamRailAlias.Tip>();
        for (var head : heads) {
            var local = nearestHeadStaff(staffs, head.centerY());
            if (local == null) continue;
            if (SoftPrintedGlyph.rails(gray, annotationGray, width, height,
                    head.centerX(), head.centerY(), local.pitchGap)) {
                rejectedBeamHeads.add(head);
            } else if (SoftPrintedGlyph.diagonalBeam(gray, annotationGray, labels, width, height,
                    head.centerX(), head.centerY(), local.gap)) {
                rejectedBeamHeads.add(head);
                if (local.count >= 3) tips.add(new SixteenthBeamRailAlias.Tip(
                        Math.round(head.centerX()), Math.round(head.centerY()), local.gap, local.index, local.count));
            }
            if (BeamStripEvidence.strip(gray, annotationGray, width, height,
                    head.centerX(), head.centerY(), local.pitchGap)) {
                rejectedBeamHeads.add(head);
            }
        }
        rejectedBeamHeads.addAll(BassRailContinuity.thickBassRailAliases(labels, gray, annotationGray, width, height, heads, staffs));
        return tips;
    }

    // Adjacent stemmed attacks may share a diagonal mask. Divide on the
    // printed shafts, then require three independently filled lobes in steps.
    // Inside a piano system the stem points away from the ledger lines.
    // Count the shorter printed rules instead of extrapolating staff pitch
    // through the extra white space between the two staves.
    static Staff innerLedgerStaff(Component head, List<Staff> staffs) {
        Staff best = null;
        for (var staff : staffs) {
            if (staff.count != 2 || staff.index != 0) continue;
            float d = (head.centerY() - staff.pitchBottom) / staff.pitchGap;
            if (d >= 2.35f && d <= 4.8f && (best == null || best.pitchBottom < staff.pitchBottom))
                best = staff;
        }
        return best;
    }

    static int innerSpaceStep(Component head, Staff staff, byte[] labels, byte[] gray, byte[] raw,
            int w, int h) {
        float g = staff.pitchGap;
        float distance = (head.centerY() - staff.pitchBottom) / g;
        if (staff.index != 0 || g < 12 || g > 28 || distance < 2.35f || distance > 4.8f
                || head.area() < .65f*g*g || head.area() > 1.65f*g*g || head.centerX() < 2*g
                || head.centerX() + 2*g >= w || staff.pitchBottom < g || head.centerY() + 3*g >= h) return 0;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        int votes = 0;
        for (int v = y + Math.round(.48f*g); v <= y+1.9f*g; v++) {
            for (int u = x - Math.round(.9f*g); u < x - .2f*g; u++) {
                if (labels[v*w+u] == OmrMeasurePostProcessor.STEM_OR_REST) {
                    votes++;
                    break;
                }
            }
        }
        if (votes < g) return 0;
        int last = Math.round(staff.pitchBottom), count = 0;
        for (int v = last + Math.round(.7f*g); v < y-.34f*g; v++) {
            int ink = 0;
            for (int u = x - Math.round(.58f*g); u <= x + .58f*g; u++) {
                if ((raw[v*w+u]&255) < 160 && (gray[v*w+u]&255) < 160) ink++;
            }
            if (ink < g*.78f || v - last < g*.68f) continue;
            if (v - last > g*(count == 0 ? 1.54f : 1.27f)) return 0;
            count++;
            last = v;
        }
        if (count < 2 || count > 4 || y-last < g*.41f || y-last > g*.97f) return 0;
        return -2*count - 1;
    }

    static List<Component> splitSteppedRun(byte[] labels, byte[] gray, int width, int height,
            Component parent, float gap, List<Integer> shafts, int direction) {
        if (shafts.size() < 3 || shafts.size() > 5 || gap < 10 || gap > 30) return List.of();
        // The down-stem of the next independent note can enter the
        // bounding rectangle through the final lobe's right margin.
        if (direction > 0 && parent.maxX() - shafts.get(shafts.size()-1) < .52f*gap)
            shafts = shafts.subList(0, shafts.size()-1);
        if (shafts.size() < 3) return List.of();
        var result = new ArrayList<Component>();
        int left = parent.minX(), total = 0;
        for (int i = 0; i < shafts.size(); i++) {
            int x = shafts.get(i);
            if (i > 0 && (x - shafts.get(i - 1) < gap * .94f || x - shafts.get(i - 1) > gap * 1.62f))
                return List.of();
            int votes = 0;
            for (int d = 1; d <= gap * 1.8f; d++) {
                int y = (direction < 0 ? parent.minY() : parent.maxY()) + direction * d;
                if (y < 0 || y >= height) break;
                for (int dx = -2; dx <= 2; dx++) {
                    if (x+dx >= 0 && x+dx < width && labels[y*width+x+dx] == OmrMeasurePostProcessor.STEM_OR_REST) {
                        votes++;
                        break;
                    }
                }
            }
            if (votes < gap * 1.28f) return List.of();
            int right = i + 1 == shafts.size() ? parent.maxX()
                    : direction == 1 ? shafts.get(i + 1) - 1 : x;
            var region = parent;
            if (i > 1) {
                // The next (separate) head can overlap the rectangle of
                // the last lobe. Keep only the expected continuation.
                float centre = result.get(i-1).centerY() * 2 - result.get(i-2).centerY();
                region = new Component(parent.area(), parent.minX(), parent.maxX(),
                        Math.max(parent.minY(), Math.round(centre - .8f*gap)),
                        Math.min(parent.maxY(), Math.round(centre + .8f*gap)), parent.centerX(), parent.centerY());
            }
            var part = CompactLedgerSteps.horizontalHeadSlice(labels, width, region, left, right);
            if (part == null || part.area() < .65f * gap * gap || part.area() > 1.55f * gap * gap
                    || part.maxY() - part.minY() > 1.42f * gap || part.maxY() - part.minY() < .74f * gap
                    || (part.centerX() - x) * direction < gap * .32f
                    || (part.centerX() - x) * direction > gap * .85f
                    || (gray[Math.round(part.centerY())*width+Math.round(part.centerX())] & 255) > 90) return List.of();
            if (i > 0) {
                float dy = result.get(i - 1).centerY() - part.centerY();
                if (Math.abs(dy) < .29f * gap || Math.abs(dy) > .73f * gap
                        || i > 1 && dy * (result.get(0).centerY() - result.get(1).centerY()) <= 0) return List.of();
            }
            total += part.area();
            result.add(part);
            left = right + 1;
        }
        return total == parent.area() ? result : List.of();
    }

    static List<ScoreNoteEvent> resolveRailHeads(List<ScoreNoteEvent> notes, List<Component> owners,
            List<MeasureRegion> measures, List<ScoreRestEvent> rests, List<SixteenthRestDetector.Staff> staffs,
            byte[] gray, byte[] raw, int w, int h, List<SixteenthBeamRailAlias.Tip> tips) {
        var resolved = SixteenthBeamRailAlias.removeInteriorRails(notes, owners, measures, gray, raw, w, h, tips);
        return ShortSixteenthMeasure.removeQuartetRailHeads(resolved, owners, measures, rests, staffs, gray, raw, w, h);
    }

    static boolean naturalOwner(Component sign, int writtenAccidental,
            WrittenAccidentalChoice writtenChoice, Staff staff) {
        return sign != null && (writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                        || writtenChoice.glyph() == sign
                        || writtenAccidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                                && writtenChoice.glyph() instanceof Component fragment
                                && Math.abs(fragment.centerX() - sign.centerX()) < staff.gap * .40f);
    }

    private static List<Component> brokenNaturalHeads(byte[] gray, byte[] raw, int width, int height,
            List<Component> heads, List<Staff> staffs, Map<Component, Component> owners) {
        var rejected = new ArrayList<Component>();
        if (gray == raw || !RasterEvidence.sameRaster(gray, raw)) return rejected;
        for (var chip : heads) {
            var staff = nearestHeadStaff(staffs, chip.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (chip.area() > gap * gap * .5f || chip.maxX() - chip.minX() > gap * .90f
                    || chip.maxY() - chip.minY() > gap * .75f) continue;
            Component owner = null;
            for (var next : heads) {
                float dx = next.centerX() - chip.centerX(), dy = Math.abs(next.centerY() - chip.centerY());
                if (dx < gap * 1.2f || dx > gap * 2.05f || next.minX() <= chip.maxX()
                        || next.area() < gap * gap * .6f || dy < gap * .15f || dy > gap * .8f
                        || !SoftPrintedGlyph.brokenNatural(gray, raw, width, height, chip.centerX(),
                                next.centerY(), gap)) continue;
                if (owner != null) {
                    owner = null;
                    break;
                }
                owner = next;
            }
            if (owner != null) {
                rejected.add(chip);
                owners.put(owner, chip);
            }
        }
        return rejected;
    }

    static List<Component> embeddedNaturalCrossbars(byte[] gray, byte[] original, int width, int height,
            List<Component> heads, List<Staff> staffs, List<AccidentalCandidate> candidates,
            Map<Component, Component> owners) {
        var aliases = new ArrayList<Component>();
        if (!RasterEvidence.sameRaster(gray, original) || gray == original) return aliases;
        aliases.addAll(brokenNaturalHeads(gray, original, width, height, heads, staffs, owners));
        for (var chip : heads) {
            var staff = nearestHeadStaff(staffs, chip.centerY());
            if (staff == null || staff.count != 2 || staff.index != 0) continue;
            float gap = staff.gap;
            if (gap < 14 || gap > 23 || chip.area() > gap * gap * .36f
                    || chip.maxX() - chip.minX() + 1 > gap * .72f || chip.maxY() - chip.minY() + 1 > gap * .66f) continue;
            for (var candidate : candidates) {
                if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                var seed = candidate.component();
                var splitOwner = splitNaturalLowerBarOwner(gray, original, width, height, chip, seed, heads, gap);
                if (splitOwner != null) {
                    owners.put(splitOwner, seed);
                    aliases.add(chip);
                    break;
                }
                if (seed.maxX() - seed.minX() + 1 <= gap * .30f
                        && seed.maxY() >= chip.minY() - gap * .16f
                        && seed.maxY() <= chip.minY() + gap * .16f) {
                    Component upperOwner = null, lower = null;
                    for (var below : candidates) {
                        if (below.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                        var owner = splitNaturalUpperBarOwner(
                                gray, original, width, height, chip, seed, below.component(), heads, gap);
                        if (owner == null) continue;
                        if (upperOwner != null) {
                            upperOwner = null;
                            break;
                        }
                        upperOwner = owner;
                        lower = below.component();
                    }
                    if (upperOwner != null) {
                        owners.put(upperOwner, lower);
                        aliases.add(chip);
                        break;
                    }
                }
                int inkWidth = seed.maxX() - seed.minX() + 1, inkHeight = seed.maxY() - seed.minY() + 1;
                if (seed.minX() >= chip.minX() || seed.maxX() <= chip.maxX()
                        || seed.minY() >= chip.minY() || seed.maxY() <= chip.maxY()
                        || inkWidth < gap * .63f || inkWidth > gap * 1.05f
                        || inkHeight < gap * 2.25f || inkHeight > gap * 3.30f
                        || chip.centerY() - seed.centerY() < gap * .40f) continue;
                Component owner = null;
                for (var following : heads) {
                    float clearance = following.minX() - seed.maxX();
                    if (following == chip || clearance < gap * .12f || clearance > gap * .50f
                            || chip.centerY() - following.centerY() < gap * .29f
                            || chip.centerY() - following.centerY() > gap * .82f
                            || following.area() < gap * gap * .64f) continue;
                    if (owner != null) {
                        owner = null;
                        break;
                    }
                    owner = following;
                }
                if (owner == null) continue;
                int right = seed.maxX() - Math.round(gap * .18f);
                var core = new Component(seed.area() - chip.area(), seed.minX(), right,
                        seed.minY(), seed.maxY(), (seed.minX() + right) * .5f, seed.centerY());
                if (rawNaturalAtSeed(gray, width, height, core, owner, gap, 0, 135)
                        && rawNaturalAtSeed(original, width, height, core, owner, gap, 0, 170)) {
                    owners.put(owner, seed);
                    aliases.add(chip);
                    break;
                }
            }
        }
        return aliases;
    }

    /** A staff-split natural can expose its upper crossbar as a false head. */
    private static Component splitNaturalUpperBarOwner(byte[] prepared, byte[] raw, int width, int height,
            Component chip, Component spine, Component lower, List<Component> heads, float gap) {
        int topDepth = spine.maxY() - spine.minY() + 1;
        if (spine.maxX() - spine.minX() + 1 > gap * .30f || topDepth < gap * .60f || topDepth > gap * .98f
                || spine.minX() < chip.minX() - gap * .12f || spine.maxX() > chip.centerX()
                || Math.abs(chip.minY() - spine.maxY()) > gap * .16f
                || lower.maxX() - lower.minX() + 1 < gap * .50f
                || lower.maxX() - lower.minX() + 1 > gap * .80f
                || lower.maxY() - lower.minY() + 1 < gap * 1.05f
                || lower.maxY() - lower.minY() + 1 > gap * 1.40f
                || Math.abs(lower.centerX() - chip.centerX()) > gap * .22f
                || lower.minY() - chip.maxY() < gap * .23f || lower.minY() - chip.maxY() > gap * .45f) return null;
        Component owner = null;
        int rightEdge = Math.max(chip.maxX(), lower.maxX());
        for (var following : heads) {
            float offset = following.centerY() - chip.centerY();
            float distance = following.centerX() - chip.centerX();
            int clearance = following.minX() - rightEdge;
            if (clearance < gap * .14f || clearance > gap * .47f
                    || offset < gap * .34f || offset > gap * .65f
                    || distance < gap * .90f || distance > gap * 1.28f
                    || following.area() < gap * gap * .60f
                    || following.maxX() - following.minX() + 1 < gap * .84f
                    || following.maxY() - following.minY() + 1 < gap * .80f) continue;
            if (owner != null) return null;
            owner = following;
        }
        if (owner == null) return null;
        int y = Math.round(owner.centerY()), flank = Math.max(3, Math.round(gap * .18f));
        if (spine.minX() < flank * 2 || rightEdge + flank + 1 >= width
                || spine.minY() < 0 || lower.maxY() >= height) return null;
        for (int left = spine.minX(); left <= spine.maxX(); left++) {
            for (int right = left + Math.max(5, Math.round(gap * .25f));
                    right <= Math.min(rightEdge, left + Math.round(gap * .43f)); right++) {
                if (offsetNaturalWing(prepared, raw, width, left, right, flank,
                                spine.minY() + 2, spine.maxY() - 3)
                        && offsetNaturalWing(prepared, raw, width, right, left, flank,
                                y + Math.round(gap * .65f), lower.maxY() - 3)
                        && splitNaturalBar(prepared, raw, width, left, right, flank,
                                chip.minY() + Math.round(gap * .12f), chip.maxY())
                        && splitNaturalBar(prepared, raw, width, left, right, flank,
                                lower.minY() + 2, y + Math.round(gap * .49f))
                        && NaturalSignEvidence.splitNaturalPaper(prepared, raw, width, left, right,
                                chip.maxY() + 2, lower.minY() - 1)) return owner;
            }
        }
        return null;
    }

    /** The detached lower crossbar can be labelled as a small filled head. */
    private static Component splitNaturalLowerBarOwner(byte[] prepared, byte[] raw, int width, int height,
            Component chip, Component upper, List<Component> heads, float gap) {
        int span = upper.maxX() - upper.minX() + 1, depth = upper.maxY() - upper.minY() + 1;
        if (span < gap * .45f || span > gap * .88f || depth < gap * .73f || depth > gap * 1.24f
                || chip.maxX() - chip.minX() + 1 < gap * .45f || chip.maxY() - chip.minY() + 1 > gap * .55f
                || chip.area() > gap * gap * .23f
                || chip.minY() - upper.maxY() < 0 || chip.minY() - upper.maxY() > gap * .40f
                || Math.abs(upper.centerX() - chip.centerX()) > gap * .29f) return null;
        Component owner = null;
        int rightEdge = Math.max(chip.maxX(), upper.maxX());
        for (var following : heads) {
            float offset = chip.centerY() - following.centerY();
            int clearance = following.minX() - rightEdge;
            if (following == chip || clearance < gap * .12f || clearance > gap * .45f
                    || offset < gap * .18f || offset > gap * .49f
                    || following.centerX() - chip.centerX() < gap * .90f
                    || following.centerX() - chip.centerX() > gap * 1.35f
                    || following.area() < gap * gap * .59f
                    || following.maxX() - following.minX() + 1 < gap * .85f
                    || following.maxY() - following.minY() + 1 < gap * .80f) continue;
            if (owner != null) return null;
            owner = following;
        }
        if (owner == null) return null;
        int y = Math.round(owner.centerY()), flank = Math.max(3, Math.round(gap * .18f));
        int top = y - Math.round(gap * 1.17f), bottom = y + Math.round(gap * 1.23f);
        if (top < 0 || bottom >= height || upper.minX() < flank * 2
                || rightEdge + flank + 1 >= width) return null;
        int firstBar = Math.max(chip.minY(), y + Math.round(gap * .13f));
        int lastBar = Math.min(chip.maxY(), y + Math.round(gap * .61f));
        for (int left = Math.max(upper.minX(), chip.minX()); left <= upper.minX() + Math.round(gap * .25f); left++) {
            for (int right = left + Math.round(gap * .26f);
                    right <= Math.min(chip.maxX(), left + Math.round(gap * .40f)); right++) {
                if (right > upper.maxX() || !offsetNaturalWing(prepared, raw, width, left, right, flank,
                                top, y - Math.round(gap * .79f))
                        || !offsetNaturalWing(prepared, raw, width, right, left, flank,
                                y + Math.round(gap * .64f), bottom)
                        || !splitNaturalBar(prepared, raw, width, left, right, flank,
                                y - Math.round(gap * .64f), y - Math.round(gap * .29f))
                        || !splitNaturalBar(prepared, raw, width, left, right, flank, firstBar, lastBar)
                        || !NaturalSignEvidence.splitNaturalPaper(prepared, raw, width, left, right,
                                y - Math.round(gap * .19f), y - Math.round(gap * .06f))) continue;
                return owner;
            }
        }
        return null;
    }

    static List<Component> naturalCrossbarHeads(
            byte[] gray,
            byte[] raw,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs,
            List<AccidentalCandidate> candidates) {
        List<Component> result = new ArrayList<>();
        if (gray == null) return result;
        for (Component candidate : heads) {
            Staff staff = nearestHeadStaff(staffs, candidate.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (candidate.area() > gap * gap * .5f
                    || candidate.maxX() - candidate.minX() + 1 > gap * .9f
                    || candidate.maxY() - candidate.minY() + 1 > gap * .9f) continue;
            boolean owned = false;
            for (AccidentalCandidate accidental : candidates) {
                Component seed = accidental.component();
                if (seed.minX() >= candidate.minX()
                        || candidate.centerX() - seed.centerX() > gap * 1.3f
                        || candidate.centerX() < seed.centerX()
                        || Math.abs(seed.centerY() - candidate.centerY()) > gap * 1.7f) continue;
                int left = Math.min(seed.minX(), candidate.minX()),
                        right = Math.max(seed.maxX(), candidate.maxX());
                int top = Math.min(seed.minY(), candidate.minY()),
                        bottom = Math.max(seed.maxY(), candidate.maxY());
                if (right - left + 1 > gap * 1.65f || bottom - top + 1 > gap * 3.1f) continue;
                Component joined =
                        new Component(
                                seed.area() + candidate.area(),
                                left,
                                right,
                                top,
                                bottom,
                                (left + right) * .5f,
                                (top + bottom) * .5f);
                for (Component following : heads) {
                    if (following == candidate
                            || nearestHeadStaff(staffs, following.centerY()) != staff
                            || following.minX() - right < gap * .1f
                            || following.centerX() - candidate.centerX() < gap * .8f
                            || following.centerX() - candidate.centerX() > gap * 4
                            || Math.abs(following.centerY() - candidate.centerY()) > gap * 1.5f
                            || following.maxX() - following.minX() + 1 < gap * .85f
                            || following.maxY() - following.minY() + 1 < gap * .5f) continue;
                    if (rawNaturalAtSeed(gray, width, height, seed, following, gap)
                            && rawNaturalAtSeed(gray, width, height, joined, following, gap)) {
                        owned = true;
                        break;
                    }
                }
                if (owned) break;
            }
            if (!owned) continue;
            // An independently flagged grace head can sit beside the natural.
            if (ShortDownstemGrace.unslashedDoubleUpFlags(
                            gray, width, height, candidate.centerX(), candidate.centerY(), gap)
                    && (raw == null || raw == gray || (raw.length == gray.length
                            && ShortDownstemGrace.unslashedDoubleUpFlags(
                                    raw, width, height, candidate.centerX(), candidate.centerY(), gap)))) continue;
            result.add(candidate);
        }
        return result;
    }

    /**
     * Two surviving crossbars can locate a faded natural whose thin spines were labelled as stems.
     * Confirm the offset endpoints in the original pixels.
     */
    static boolean rawNaturalFromCrossbars(
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap) {
        return rawNaturalFromCrossbars(gray, width, height, candidates, head, gap, -1);
    }

    private static int nearestFlatRightEdge(
            byte[] labels,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap) {
        int right = -1;
        for (AccidentalCandidate candidate : candidates)
            if (candidate.component().maxX() < head.minX()
                    && AccidentalPitchCenters.isFlatGlyph(labels, width, height, candidate, gap)
                    && Math.abs(AccidentalPitchCenters.flatPitchCenter(labels, width, candidate, gap) - head.centerY())
                            < gap * .45f) right = Math.max(right, candidate.component().maxX());
        return right;
    }

    /** A complete flat must not supply the replacement natural's own pixels. */
    static int naturalRecoveryEdge(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<AccidentalCandidate> candidates, Component head, float gap) {
        int edge = nearestFlatRightEdge(labels, width, height, candidates, head, gap);
        if (edge < 0) return edge;
        return PrintedFlatGlyph.matchesOwnedInk(labels, gray, width, height, head.centerX(), head.centerY(), gap)
                        && PrintedFlatGlyph.matchesOwnedInk(labels, source, width, height, head.centerX(), head.centerY(), gap)
                ? edge + 1
                : edge;
    }

    static boolean naturalBesidePriorNote(byte[] labels, byte[] gray, byte[] source,
            int width, int height, List<AccidentalCandidate> candidates, Component head,
            List<Component> heads, float gap) {
        for (var candidate : candidates) {
            var seed = candidate.component();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || seed.maxX() - seed.minX() + 1 > gap * .95f
                    || seed.maxY() - seed.minY() + 1 < gap * 1.45f
                    || head.minX() - seed.maxX() < gap * .16f || head.minX() - seed.maxX() > gap * .8f
                    || Math.abs(seed.centerY() - head.centerY()) > gap * .65f) continue;
            for (var prior : heads) {
                if (prior == head || head.centerX() - prior.centerX() < gap
                        || head.centerX() - prior.centerX() > gap * 2.8f
                        || prior.maxX() < seed.minX() - gap * .6f
                        || Math.abs(prior.centerY() - head.centerY()) > gap * 1.4f) continue;
                boolean headOverlap = prior.maxX() >= seed.minX()
                        && prior.minY() <= head.centerY() - gap * .45f
                        && prior.maxY() >= head.centerY() - gap * .8f;
                if (!headOverlap) {
                    int[] stem = attachedRawStem(gray, width, height, prior, gap);
                    if (stem == null || stem[2] != -1 || Math.abs(stem[0] - seed.minX()) > gap * .65f
                            || !CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, prior, gap,
                                    stem[0], stem[1], true)) continue;
                }
                if (BeamOccludedNatural.matchesBesidePriorNote(gray, width, height,
                            seed.minX(), seed.maxX(), head.centerY(), gap)
                        && BeamOccludedNatural.matchesBesidePriorNote(source, width, height,
                            seed.minX(), seed.maxX(), head.centerY(), gap)) return true;
            }
        }
        return false;
    }

    /** A cancellation natural printed before a new flat must not override that flat. */
    static boolean rawNaturalFromCrossbars(
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap,
            int minimumRightEdge) {
        if (gray == null) return false;
        for (AccidentalCandidate seed : candidates) {
            Component glyph = seed.component();
            if (glyph.maxX() < minimumRightEdge
                    || head.minX() - glyph.maxX() < 0
                    || head.minX() - glyph.maxX() > gap * 1.35f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .9f
                    || glyph.maxY() - glyph.minY() < gap * .55f
                    || glyph.maxX() - glyph.minX() < gap * .35f
                    || glyph.maxX() - glyph.minX() > gap * 1.5f) continue;
            if (rawNaturalAtSeed(gray, width, height, glyph, head, gap)) return true;
        }
        List<Component> bars = new ArrayList<>();
        for (var c : candidates) {
            Component g = c.component();
            if (g.maxX() < minimumRightEdge
                    || g.maxX() > head.minX() + gap * .1f
                    || head.minX() - g.maxX() > gap * 1.6f
                    || Math.abs(g.centerY() - head.centerY()) > gap * 1.3f
                    || g.maxY() - g.minY() > gap * .6f
                    || g.maxX() - g.minX() < gap * .35f
                    || g.maxX() - g.minX() > gap * 1.25f) continue;
            bars.add(g);
        }
        for (Component a : bars)
            for (Component b : bars) {
                float dy = b.centerY() - a.centerY();
                if (dy < gap * .65f
                        || dy > gap * 1.5f
                        || Math.abs(a.centerX() - b.centerX()) > gap * .5f) continue;
                int left = Math.max(0, Math.round(Math.min(a.minX(), b.minX()) - gap * .2f));
                int right =
                        Math.min(
                                Math.round(head.minX() - gap * .15f),
                                Math.round(Math.max(a.maxX(), b.maxX())));
                int top = Math.max(0, Math.round(a.minY() - gap * .8f)),
                        bottom = Math.min(height - 1, Math.round(b.maxY() + gap * .8f));
                int w = right - left + 1, h = bottom - top + 1;
                if (w <= 0 || h <= 0) continue;
                byte[] mask = new byte[w * h];
                int area = 0, minX = w, maxX = -1, minY = h, maxY = -1;
                long sx = 0, sy = 0;
                for (int y = top; y <= bottom; y++) {
                    int outside = 0, samples = 0;
                    for (int x = Math.max(0, left - Math.round(gap));
                            x <= Math.min(width - 1, right + Math.round(gap));
                            x++)
                        if (x < left || x > right) {
                            samples++;
                            if ((gray[y * width + x] & 255) < 225) outside++;
                        }
                    if (samples > 0 && outside > samples * .80f) continue;
                    for (int x = left; x <= right; x++)
                        if ((gray[y * width + x] & 255) < 225) {
                            int xx = x - left, yy = y - top;
                            mask[yy * w + xx] = OmrMeasurePostProcessor.SYMBOL;
                            area++;
                            sx += xx;
                            sy += yy;
                            minX = Math.min(minX, xx);
                            maxX = Math.max(maxX, xx);
                            minY = Math.min(minY, yy);
                            maxY = Math.max(maxY, yy);
                        }
                }
                if (area < 3
                        || ChordAccidentalEvidence.rawStrokeLeavesCrop(gray, width, height, mask, w, h, left, top, gap))
                    continue;
                Component g =
                        new Component(
                                area, minX, maxX, minY, maxY, sx / (float) area, sy / (float) area);
                if (isNaturalGlyph(
                        mask,
                        w,
                        h,
                        new AccidentalCandidate(g, OmrMeasurePostProcessor.SYMBOL),
                        gap)) return true;
            }
        return false;
    }

    /**
     * Extend only the missing upper-left spine of an otherwise semantic glyph. The printed
     * extension must end inside the crop and the completed mask must still prove both natural
     * endpoints and both separated connectors.
     */
    static boolean naturalFromUpperSpine(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap) {
        if (gray == null || gray.length != width * height) return false;
        for (AccidentalCandidate candidate : candidates) {
            Component c = candidate.component();
            int w = c.maxX() - c.minX() + 1, gh = c.maxY() - c.minY() + 1;
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || head.minX() - c.maxX() < gap * .1f
                    || head.minX() - c.maxX() > gap * 1.35f
                    || Math.abs(c.centerY() - head.centerY()) > gap * .9f
                    || w < gap * .48f
                    || w > gap * 1.55f
                    || gh < gap * 1.4f
                    || gh > gap * 3.2f
                    || AccidentalPitchCenters.isSharpGlyph(labels, width, height, candidate, gap)
                    || AccidentalPitchCenters.isFlatGlyph(labels, width, height, candidate, gap)) continue;
            int[] columns = new int[w];
            for (int y = c.minY(); y <= c.maxY(); y++)
                for (int x = c.minX(); x <= c.maxX(); x++)
                    if (candidate.matches(labels[y * width + x])) columns[x - c.minX()]++;
            for (int spine = 0; spine < w / 2; spine++) {
                if (columns[spine] < gh * .45f) continue;
                int top = Math.max(0, Math.round(c.minY() - gap * .85f)), h = c.maxY() - top + 1;
                byte[] ink = new byte[w * h];
                for (int y = c.minY(); y <= c.maxY(); y++)
                    for (int x = c.minX(); x <= c.maxX(); x++)
                        if (candidate.matches(labels[y * width + x]))
                            ink[(y - top) * w + x - c.minX()] = OmrMeasurePostProcessor.SYMBOL;
                for (int y = top; y < c.minY(); y++)
                    if ((gray[y * width + c.minX() + spine] & 255) <= 225)
                        ink[(y - top) * w + spine] = OmrMeasurePostProcessor.SYMBOL;
                Component connected = retainSeedConnectedInk(ink, w, h, c, c.minX(), top);
                if (connected == null
                        || connected.minY() == 0
                        || c.minY() - top - connected.minY() < gap * .3f) continue;
                if (isNaturalGlyph(
                        ink,
                        w,
                        h,
                        new AccidentalCandidate(connected, OmrMeasurePostProcessor.SYMBOL),
                        gap)) return true;
            }
        }
        return false;
    }

    /** The slur-touched natural may have just one uninterrupted column on its left spine. */
    static boolean thinNaturalAtUpperLedger(
            byte[] gray, byte[] raw, int width, int height, Component glyph, Component head,
            List<Component> heads, float gap, float bottom, int step) {
        if (!RasterEvidence.sameRaster(gray, raw) || gray.length != (long) width * height
                || gap < 10 || gap > 24 || step < 10 || (step & 1) != 0
                || Math.abs(head.centerY() - bottom + step * gap * .5f) > gap * .21f)
            return false;
        int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
        float advance = head.minX() - glyph.maxX();
        if (span < gap * .56f || span > gap * .87f || depth < gap * 2.2f || depth > gap * 3.1f
                || advance < gap * .24f || advance > gap * .78f) return false;
        for (Component peer : heads)
            if (peer != head && peer.minX() <= head.minX() + gap * .32f
                    && peer.maxX() >= glyph.minX() && Math.abs(peer.centerY() - head.centerY()) <= gap * .42f)
                return false;
        float searchStart = glyph.minX() - gap * .8f;
        var prepared = AccidentalSlurSpines.proveThinNaturalPrefix(
                gray, width, searchStart, head.centerX(), head.centerY(), gap);
        if (!spinesInsideNatural(prepared, glyph, gap)) return false;
        if (raw == gray) return true;
        var original = AccidentalSlurSpines.proveThinNaturalPrefix(
                raw, width, searchStart, head.centerX(), head.centerY(), gap);
        if (!spinesInsideNatural(original, glyph, gap)) return false;
        for (int i = 0; i < prepared.size(); i++) {
            var a = prepared.get(i);
            var b = original.get(i);
            if (Math.abs(a.left() - b.left()) > gap * .14f
                    || Math.abs(a.right() - b.right()) > gap * .14f
                    || Math.abs(a.top() - b.top()) > gap * .24f
                    || Math.abs(a.bottom() - b.bottom()) > gap * .24f) return false;
        }
        return true;
    }

    private static boolean spinesInsideNatural(
            List<AccidentalSlurSpines.Spine> spines, Component glyph, float gap) {
        return spines.size() == 2 && spines.get(0).left() >= glyph.minX()
                && spines.get(1).right() <= glyph.maxX()
                && spines.get(1).bottom() >= glyph.maxY() - gap * .32f
                && spines.get(1).bottom() <= glyph.maxY() + gap * .32f;
    }

    /**
     * Thin natural spines can be assigned the stem label while their two connectors retain the
     * accidental label. Reconstruct only that narrow printed column and require the natural's
     * asymmetric spine endpoints.
     */
    static boolean naturalAtStackedHead(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component glyph,
            Component head, List<Component> heads, List<AccidentalCandidate> candidates, float gap) {
        if (gray == null || raw == null || gray.length != raw.length
                || head.minX() - glyph.maxX() > gap * .12f || glyph.maxX() - head.minX() > gap * .18f
                || Math.abs(glyph.centerY() - head.centerY()) > gap * .32f
                || !rawNaturalAtSeed(gray, width, height, glyph, head, gap)
                || !rawNaturalAtSeed(raw, width, height, glyph, head, gap)) return false;
        for (Component upper : heads) {
            float separation = head.centerY() - upper.centerY();
            if (separation < gap * 3.25f || separation > gap * 3.8f
                    || Math.abs(upper.centerX() - head.centerX()) > gap * .28f) continue;
            for (AccidentalCandidate candidate : candidates) {
                Component other = candidate.component();
                if (Math.abs(other.centerX() - glyph.centerX()) <= gap * .26f
                        && Math.abs(other.centerY() - upper.centerY()) <= gap * .38f
                        && isNaturalGlyph(labels, width, height, candidate, gap)
                        && rawNaturalAtSeed(raw, width, height, other, upper, gap)) return true;
            }
        }
        return false;
    }

    /** A right spine can fade after its second connector and resume by the lower chord head. */
    static Component detachedFootNaturalInTrebleThird(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component selected, Component head, List<Component> heads,
            List<AccidentalCandidate> candidates, float gap) {
        boolean lower = heads.stream().anyMatch(other -> other.centerY() - head.centerY() >= gap * .82f
                && other.centerY() - head.centerY() <= gap * 1.17f
                && Math.abs(other.centerX() - head.centerX()) <= gap * .20f);
        if (!lower) return null;
        Component natural = null;
        for (var candidate : candidates) {
            var glyph = candidate.component();
            int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
            float clearance = head.minX() - glyph.maxX();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || Math.abs(selected.minX() - glyph.minX()) > gap * .16f
                    || span < gap * .52f || span > gap * .83f || depth < gap * 1.75f || depth > gap * 2.20f
                    || clearance < gap * .20f || clearance > gap * .60f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .19f
                    || !StackedNaturalColumn.naturalWithDetachedFoot(
                            labels, raw, gray, width, height, glyph.minX(), glyph.maxX(), head.centerY(), gap))
                continue;
            if (natural != null && !natural.equals(glyph)) return null;
            natural = glyph;
        }
        return natural;
    }

    /** A ledger wing can make an offset cancellation look like a sharp's overhanging bar. */
    static Component naturalJoinedToUpperLedger(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<AccidentalCandidate> candidates, Component head, float gap) {
        if (gray == null || raw == null || raw.length != gray.length || gap < 12 || gap > 27)
            return null;
        int y = Math.round(head.centerY());
        int half = Math.round(gap);
        if (y - half < 0 || y + half >= height) return null;
        Component natural = null;
        for (var candidate : candidates) {
            Component glyph = candidate.component();
            int clearance = head.minX() - glyph.maxX();
            int glyphWidth = glyph.maxX() - glyph.minX() + 1;
            int glyphHeight = glyph.maxY() - glyph.minY() + 1;
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || glyphWidth < gap * .48f || glyphWidth > gap * .82f
                    || glyphHeight < gap * 1.33f || glyphHeight > gap * 2.35f
                    || clearance < 1 || clearance > gap * .28f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .23f) continue;
            // Keep the natural's right spine and leave its ledger connection outside the crop.
            int right = Math.min(glyph.maxX(), head.minX() - Math.round(gap * .23f));
            if (right - glyph.minX() + 1 < gap * .47f) continue;
            int reach = Math.round(gap * .2f);
            int bridgeRows = 0;
            for (int row = y - reach; row <= y + reach; row++) {
                boolean connected = true;
                for (int x = right + 1; x <= head.minX(); x++) {
                    int at = row * width + x;
                    connected &= (gray[at] & 255) < 175 && (raw[at] & 255) < 190;
                }
                if (connected) bridgeRows++;
            }
            if (bridgeRows < Math.max(2, Math.round(gap * .12f))) continue;
            boolean headInk = false;
            for (int row = y - half; row <= y + half && !headInk; row++)
                for (int x = glyph.minX(); x <= right; x++)
                    if (labels[row * width + x] == OmrMeasurePostProcessor.NOTEHEAD) {
                        headInk = true;
                        break;
                    }
            if (headInk) continue;
            // The pale top of the left spine can be a separate semantic component.
            int top = Math.max(0, glyph.minY() - Math.round(gap * .65f));
            var crop = new Component(glyph.area(), glyph.minX(), right, top, glyph.maxY(),
                    glyph.centerX(), glyph.centerY());
            if (!rawNaturalAtSeed(gray, width, height, crop, head, gap, 0)
                    || !(rawNaturalAtSeed(raw, width, height, crop, head, gap, 0)
                            || rawNaturalAtSeed(raw, width, height, crop, head, gap, 0, 197))) continue;
            if (natural != null && natural != glyph) return null;
            natural = glyph;
        }
        return natural;
    }

    static boolean rawNaturalAtSeed(
            byte[] gray, int width, int height, Component seed, Component head, float gap) {
        return rawNaturalAtSeed(gray, width, height, seed, head, gap, 0)
                || rawNaturalAtSeed(
                        gray, width, height, seed, head, gap, Math.max(1, Math.round(gap * .16f)))
                || BeamOccludedNatural.matches(
                        gray, width, height, seed.minX(), seed.maxX(), head.centerY(), gap);
    }

    static boolean rawNaturalAtSeed(
            byte[] gray,
            int width,
            int height,
            Component seed,
            Component head,
            float gap,
            int margin) {
        // Gray antialiasing can fill the counter at the permissive threshold.
        // A darker core must still prove both offset spines and open crossbars.
        return rawNaturalAtSeed(gray, width, height, seed, head, gap, margin, 225)
                || rawNaturalAtSeed(gray, width, height, seed, head, gap, margin, 180);
    }

    static boolean rawNaturalAtSeed(
            byte[] gray,
            int width,
            int height,
            Component seed,
            Component head,
            float gap,
            int margin,
            int inkThreshold) {
        int left = Math.max(0, seed.minX() - margin);
        // When a natural touches the following head, its semantic box can
        // include that note's down-going stem. Leave a slightly wider paper
        // gap at this edge so the foreign stem cannot extend the natural crop.
        float headGap = head.minX() - seed.maxX() < gap * .10f ? .20f : .15f;
        int right =
                Math.min(
                        Math.min(width - 1, seed.maxX() + margin),
                        Math.round(head.minX() - gap * headGap));
        int top = Math.max(0, Math.round(head.centerY() - gap * 1.8f));
        int bottom = Math.min(height - 1, Math.round(head.centerY() + gap * 1.8f));
        if (right < left || bottom < top) return false;
        int w = right - left + 1, h = bottom - top + 1;
        byte[] ink = new byte[w * h];
        int area = 0, minX = w, maxX = -1, minY = h, maxY = -1;
        long sx = 0, sy = 0;
        int reach = Math.max(3, Math.round(gap * .6f));
        int verticalProbe = Math.max(2, Math.round(gap * .2f));
        for (int y = top; y <= bottom; y++) {
            int outside = 0, dark = 0;
            for (int x = Math.max(0, left - reach); x <= Math.min(width - 1, right + reach); x++)
                if (x < left || x > right) {
                    outside++;
                    if ((gray[y * width + x] & 255) <= inkThreshold) dark++;
                }
            boolean rule = outside > 0 && dark >= outside * .8f;
            for (int x = left; x <= right; x++) {
                if ((gray[y * width + x] & 255) > inkThreshold) continue;
                // Preserve a vertical spine where a rule crosses it.
                if (rule
                        && (y < verticalProbe
                                || y + verticalProbe >= height
                                || (gray[(y - verticalProbe) * width + x] & 255) > inkThreshold
                                || (gray[(y + verticalProbe) * width + x] & 255) > inkThreshold))
                    continue;
                int xx = x - left, yy = y - top;
                ink[yy * w + xx] = OmrMeasurePostProcessor.SYMBOL;
                area++;
                sx += xx;
                sy += yy;
                minX = Math.min(minX, xx);
                maxX = Math.max(maxX, xx);
                minY = Math.min(minY, yy);
                maxY = Math.max(maxY, yy);
            }
        }
        if (area == 0) return false;
        // Disconnected staff or slur ink cannot extend either natural spine.
        // Filter to the seeded accidental before checking its endpoint shape.
        for (Component part : ComponentExtraction.findComponents(ink, w, h, OmrMeasurePostProcessor.SYMBOL)) {
            if (part.area() < Math.max(gap * gap * .3f, seed.area() * .5f)
                    || Math.abs(top + (part.minY() + part.maxY()) * .5f - head.centerY()) > gap * .45f
                    || left + part.maxX() < seed.minX()
                    || left + part.minX() > seed.maxX()) continue;
            byte[] separate = AccidentalPitchCenters.retainExactComponent(ink, w, h, part, OmrMeasurePostProcessor.SYMBOL);
            if (!ChordAccidentalEvidence.rawStrokeLeavesCrop(gray, width, height, separate, w, h, left, top, gap)
                    && AccidentalPitchCenters.isNaturalGlyphCore(
                            separate,
                            w,
                            h,
                            new AccidentalCandidate(part, OmrMeasurePostProcessor.SYMBOL),
                            gap)) return true;
        }
        Component glyph = retainSeedConnectedInk(ink, w, h, seed, left, top);
        if (glyph == null) return false;
        // A crop through an annotation can give a flat a false lower-right spine.
        // Recovered natural endpoints must finish inside the inspected column.
        if (ChordAccidentalEvidence.rawStrokeLeavesCrop(gray, width, height, ink, w, h, left, top, gap)) return false;
        if (isNaturalGlyph(
                ink, w, h, new AccidentalCandidate(glyph, OmrMeasurePostProcessor.SYMBOL), gap))
            return true;
        // An interrupted staff rule can survive the raw crop at both spines,
        // giving them identical false endpoints. Recheck the same glyph with
        // long horizontal rows removed; the ink is never changed in place.
        byte[] trimmed = ink.clone();
        int radius = Math.max(3, Math.round(gap * .6f));
        for (int y = 0; y < h; y++) {
            int outside = 0, dark = 0;
            for (int x = Math.max(0, left - radius); x <= Math.min(width - 1, right + radius); x++)
                if (x < left || x > right) {
                    outside++;
                    if ((gray[(top + y) * width + x] & 255) <= inkThreshold) dark++;
                }
            if (outside > 0 && dark >= outside * .65f)
                for (int x = 0; x < w; x++) trimmed[y * w + x] = 0;
        }
        int ca = 0, cminX = w, cmaxX = -1, cminY = h, cmaxY = -1;
        long csx = 0, csy = 0;
        for (int at = 0; at < trimmed.length; at++)
            if (trimmed[at] != 0) {
                int x = at % w, y = at / w;
                ca++;
                csx += x;
                csy += y;
                cminX = Math.min(cminX, x);
                cmaxX = Math.max(cmaxX, x);
                cminY = Math.min(cminY, y);
                cmaxY = Math.max(cmaxY, y);
            }
        if (ca == 0) return false;
        Component clean =
                new Component(ca, cminX, cmaxX, cminY, cmaxY, csx / (float) ca, csy / (float) ca);
        return isNaturalGlyph(
                trimmed, w, h, new AccidentalCandidate(clean, OmrMeasurePostProcessor.SYMBOL), gap);
    }

    /** A nearby disconnected slur must not become an endpoint of the seeded accidental. */
    static Component retainSeedConnectedInk(
            byte[] ink, int width, int height, Component seed, int left, int top) {
        boolean[] kept = null;
        long[] pending = null;
        int size = 0;
        int firstX = Math.max(0, seed.minX() - left), lastX = Math.min(width - 1, seed.maxX() - left);
        int lastY = Math.min(height - 1, seed.maxY() - top);
        for (int y = Math.max(0, seed.minY() - top); y <= lastY; y++) {
            int row = y * width, end = row + lastX;
            for (int at = row + firstX; at <= end; at++) {
                if (ink[at] == 0) continue;
                if (kept == null) {
                    kept = new boolean[ink.length];
                    pending = new long[Math.min(ink.length, 32)];
                }
                if (kept[at]) continue;
                if (size == pending.length)
                    pending = java.util.Arrays.copyOf(pending, size + Math.min(size, ink.length - size));
                pending[size++] = retainInkRun(ink, kept, at, row, row + width - 1);
                at = (int) pending[size - 1];
            }
        }
        if (size == 0) {
            java.util.Arrays.fill(ink, (byte) 0);
            return null;
        }
        int minX = width, maxX = -1, minY = height, maxY = -1, area = 0;
        long sx = 0, sy = 0;
        for (int head = 0; head < size; head++) {
            long run = pending[head];
            int start = (int) (run >>> 32), finish = (int) run;
            int y = start / width, row = y * width;
            int x0 = start - row, x1 = finish - row, count = finish - start + 1;
            area += count;
            sx += ((long) x0 + x1) * count / 2;
            sy += (long) y * count;
            minX = Math.min(minX, x0);
            maxX = Math.max(maxX, x1);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            int from = Math.max(0, x0 - 1), to = Math.min(width - 1, x1 + 1);
            for (int step = -1; step <= 1; step += 2) {
                int yy = y + step;
                if (yy < 0 || yy >= height) continue;
                int neighbor = row + step * width;
                for (int at = neighbor + from, end = neighbor + to; at <= end; at++) {
                    if (kept[at] || ink[at] == 0) continue;
                    if (size == pending.length)
                        pending = java.util.Arrays.copyOf(pending, size + Math.min(size, ink.length - size));
                    pending[size++] = retainInkRun(ink, kept, at, neighbor, neighbor + width - 1);
                    at = (int) pending[size - 1];
                }
            }
        }
        if (area != ink.length)
            for (int at = 0; at < ink.length; at++)
                if (!kept[at] && ink[at] != 0) ink[at] = 0;
        return new Component(area, minX, maxX, minY, maxY, sx / (float) area, sy / (float) area);
    }

    private static long retainInkRun(byte[] ink, boolean[] kept, int at, int first, int last) {
        int start = at, finish = at;
        while (start > first && ink[start - 1] != 0) start--;
        while (finish < last && ink[finish + 1] != 0) finish++;
        java.util.Arrays.fill(kept, start, finish + 1, true);
        return ((long) start << 32) | finish;
    }

    /** Use the enclosing measure's staff scale when the page-wide estimate is too small. */
    private static List<Component> locallyScaledDoubleRailFragments(
            byte[] gray,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs,
            List<MeasureRegion> measures) {
        if (gray == null) return List.of();
        var rejected = new ArrayList<Component>();
        for (var fragment : heads) {
            var staff = nearestHeadStaff(staffs, fragment.centerY());
            if (staff == null || staff.count != 1 || staff.gap < 8) continue;
            float gap = staff.gap;
            int across = fragment.maxX() - fragment.minX() + 1;
            int depth = fragment.maxY() - fragment.minY() + 1;
            if (fragment.area() <= gap * gap * .8f
                    || fragment.area() > gap * gap * 1.0f
                    || across <= gap * 1.25f
                    || across > gap * 1.45f
                    || depth > gap * 1.10f) continue;
            int at = ScoreGeometry.containingMeasureForStaff(
                    measures, fragment.centerX() / width, fragment.centerY() / height, staff, height);
            if (at < 0) continue;
            var measure = measures.get(at);
            float measureGap = (measure.bottom() - measure.top()) * height / 8.2f;
            if (measureGap <= gap + .5f || measureGap > gap * 1.12f
                    || fragment.area() > measureGap * measureGap * .8f
                    || across > measureGap * 1.25f
                    || depth > measureGap * 1.05f
                    || StemAttachmentEvidence.attachedRawStem(gray, width, height, fragment, measureGap,
                            Math.round(measureGap * .7f), 170) != null) continue;
            if (ChordBeamSupport.coveredBeamMask(gray, width, height, fragment, heads, measureGap, null))
                rejected.add(fragment);
        }
        return rejected;
    }
}
