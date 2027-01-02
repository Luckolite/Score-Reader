// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class OpeningStaffRecovery {
    private OpeningStaffRecovery() {}

    // Near-horizontal ledger strokes can outvote an outer staff rule under a
    // beam. Require five narrow printed rules both before and across the beam,
    // and a missing top rule in the opening stretch, before shifting by a gap.
    static boolean lowerPrintedPitchFrame(Staff staff, byte[] raw, int width, int height) {
        float gap = staff.pitchGap, bottom = staff.pitchBottom;
        if (raw == null || raw.length != (long) width * height || staff.index != 0 || staff.count != 2
                || !staff.printedSlope || staff.printedPhase || staff.ledgerStepOffset != 0
                || gap < 12 || gap > 36 || width < 42 * gap || Math.abs(staff.pitchSlope) * width > gap * .2f
                || Math.abs(bottom - staff.bottom) > .2f * gap || bottom < 5 * gap || bottom + 2 * gap >= height)
            return false;
        if (staff.pitchTrack != null)
            for (int i = 1; i < 8; i++)
                if (Math.abs(staff.pitchTrack.at(width * i / 8f)[0] - bottom) > .2f * gap) return false;
        int flank = Math.round(.32f * gap), radius = Math.round(.15f * gap);
        int stride = Math.max(1, width / 650);
        // Row zero belongs only to the old frame, row five only to the proposed frame.
        int[] seen = new int[6];
        for (int region = 0; region < 2; region++) {
            java.util.Arrays.fill(seen, 0);
            int count = 0, all = 0, old = 0;
            int left = region == 0 ? width / 10 : width * 3 / 8;
            int right = region == 0 ? width * 3 / 8 : width * 9 / 10;
            for (int x = left; x < right; x += stride) {
                int bits = 0;
                for (int i = 0; i < 6; i++) {
                    int mid = Math.round(bottom + (i - 4) * gap);
                    for (int y = mid - radius; y <= mid + radius; y++) {
                        int pos = y * width + x, ink = raw[pos] & 255;
                        if (ink < 222 && (raw[pos - flank * width] & 255) > ink + 15
                                && (raw[pos + flank * width] & 255) > ink + 15) {
                            seen[i]++;
                            bits |= 1 << i;
                            break;
                        }
                    }
                }
                if ((bits & 0b111110) == 0b111110) all++;
                if ((bits & 0b011111) == 0b011111) old++;
                count++;
            }
            if (seen[0] > count * (region == 0 ? .15f : .42f) || all < count * (region == 0 ? .25f : .18f)
                    || all < old * (region == 0 ? 3f : 1.25f)) return false;
            for (int i = 1; i <= 5; i++) if (seen[i] < .5f * count) return false;
        }
        staff.pitchBottom += gap;
        staff.pitchTrack = StaffPitchTrack.linear(width, staff.pitchBottom, gap, staff.pitchSlope);
        staff.printedPhase = true;
        return true;
    }

    // The measured bar supplies the local spacing. Require a displaced
    // continuation on the same staff and a center inside all five lines.
    static float[] displacedInterior(Staff staff, Component head) {
        if (staff.count != 1 || staff.measuredTailFrame == null || staff.verifiedSuffix == null) return null;
        var fit = staff.measuredTailFrame.measuredTail.at(head.centerX());
        if (fit == null || Math.abs(fit[0] - staff.bottom) <= 2 * fit[1]
                || head.centerY() < fit[0] - 4 * fit[1] || head.centerY() > fit[0]) return null;
        return fit;
    }

    static void recoverWholeColumn(
            Component seed, Staff owner, float gap, List<Component> rawHeadComponents,
            List<Component> wholeColumnEnds,
            java.util.IdentityHashMap<Component, RestFigureOrigins.HeadOrigin> restHeadOrigins,
            byte[] labels, byte[] gray, byte[] annotationGray, int width, int height) {
        if (Math.abs(seed.centerY() - owner.top + gap * .5f) < gap * .52f
                && seed.maxX() - seed.minX() + 1 >= gap && seed.maxY() - seed.minY() + 1 >= gap * .8f) {
            float columnGap = SeededWholeHeadRecovery.dottedColumnGap(
                    gray, annotationGray, width, height, gap, seed.centerX(), seed.centerY());
            if (columnGap > 0) {
                for (int level = 1; level <= 2; level++) {
                    float cy = seed.centerY() + (level + .5f) * columnGap;
                    int found = -1;
                    for (int index = 0; index < rawHeadComponents.size(); index++) {
                        var part = rawHeadComponents.get(index);
                        if (Math.abs(part.centerX() - seed.centerX()) > columnGap * .31f
                                || Math.abs(part.centerY() - cy) > columnGap * .48f) continue;
                        if (found >= 0) { found = -1; break; }
                        found = index;
                    }
                    if (found < 0) continue;
                    var part = rawHeadComponents.get(found);
                    int w = part.maxX() - part.minX() + 1, h = part.maxY() - part.minY() + 1;
                    if (w < columnGap * .48f || w > columnGap * 1.2f || h < columnGap * .32f || h > columnGap * .67f) continue;
                    float cx = seed.centerX();
                    int l = Math.round(cx - columnGap * .55f), r = Math.round(cx + columnGap * .55f);
                    int t = Math.round(cy - columnGap * .52f), b = Math.round(cy + columnGap * .52f);
                    int area = 0;
                    for (int row = t; row <= b; row++)
                        for (int col = l; col <= r; col++)
                            if ((annotationGray[row * width + col] & 255) < 165) area++;
                    var restored = new Component(area, l, r, t, b, cx, cy);
                    rawHeadComponents.set(found, restored);
                    var origin = restHeadOrigins.get(part);
                    if (origin != null) restHeadOrigins.put(restored, origin);
                }
            }
        }
        if (seed.maxX() - seed.minX() + 1 < gap * 1.05f
                || seed.maxX() - seed.minX() + 1 > gap * 2.1f
                || seed.maxY() - seed.minY() + 1 < gap * .65f
                || seed.maxY() - seed.minY() + 1 > gap * 1.25f
                || LedgerSpaceOwnership.hasAttachedStem(labels, width, height, seed, gap)) return;
        for (var oval : SeededWholeHeadRecovery.ledgerSpacePair(labels, gray, annotationGray,
                width, height, gap, owner.top, seed.centerX(), seed.centerY())) {
            var recovered = new Component(oval.area(), oval.left(), oval.right(),
                    oval.top(), oval.bottom(), oval.x(), oval.y());
            if (StemAttachmentEvidence.attachedRawStem(gray, width, height, recovered, gap) != null
                    || StemAttachmentEvidence.attachedRawStem(annotationGray, width, height, recovered, gap) != null
                    || wholeColumnEnds.stream().anyMatch(prior ->
                            Math.abs(prior.centerX() - oval.x()) <= gap * .25f
                                    && Math.abs(prior.centerY() - oval.y()) <= gap * .25f)) continue;
            wholeColumnEnds.add(recovered);
        }
        for (int direction = -1; direction <= 1; direction += 2) {
            var end = SeededWholeHeadRecovery.wholeColumnEnd(labels, gray, annotationGray,
                    width, height, gap, owner.top, owner.bottom, seed.centerX(), seed.centerY(), direction);
            if (end == null) continue;
            var recovered = new Component(end.area(), end.left(), end.right(),
                    end.top(), end.bottom(), end.x(), end.y());
            if (LedgerSpaceOwnership.hasAttachedStem(labels, width, height, recovered, gap)
                    || wholeColumnEnds.stream().anyMatch(prior ->
                            Math.abs(prior.centerX() - end.x()) <= gap * .25f
                                    && Math.abs(prior.centerY() - end.y()) <= gap * .25f)) continue;
            wholeColumnEnds.add(recovered);
        }
    }

    static void removeDividerMasks(List<Component> heads, List<MeasureRegion> measures,
            List<Staff> staffs, byte[] gray, byte[] annotationGray, int width, int height) {
        if (!measures.isEmpty()) {
            var finalRegion = measures.get(measures.size() - 1);
            var original = annotationGray == null ? gray : annotationGray;
            var terminalStaffs = new ArrayList<PlayingTechniqueDetector.Staff>();
            for (var staff : staffs) {
                var local = EnsembleKeySignatures.headerPrintedFrame(staff, finalRegion.right() * width - staff.gap);
                terminalStaffs.add(new PlayingTechniqueDetector.Staff(
                        local.top, local.bottom, local.gap, staff.index, staff.count));
            }
            // A repeat can abut either side of the gutter between two measures.
            for (int i = 1; i < measures.size(); i++) {
                var prev = measures.get(i - 1);
                var next = measures.get(i);
                int left = Math.round(prev.right() * width);
                int right = Math.round(next.left() * width);
                // A system break has no same-row gutter. Inspect its closing rule
                // before treating a mask straddling that rule as a notehead.
                if (right < left && next.top() > prev.top()) {
                    heads.removeIf(head -> head.centerY() >= prev.top() * height && head.centerY() <= prev.bottom() * height
                            && RepeatBarlineNoteAliases.terminalRuleHead(terminalStaffs, prev,
                                    gray, original, width, height, head.minX(), head.maxX(), head.centerX(), head.centerY()));
                    continue;
                }
                int separation = right - left;
                if (separation < 5 || separation > 64) continue;
                heads.removeIf(head -> {
                    if (head.centerX() < left - 40 || head.centerX() > right
                            || head.centerY() < prev.top() * height || head.centerY() > prev.bottom() * height) return false;
                    var owner = nearestHeadStaff(staffs, head.centerY());
                    if (owner == null || owner.count < 3 || head.centerX() < left - 1.3f * owner.gap) return false;
                    var local = EnsembleKeySignatures.headerPrintedFrame(owner, head.centerX());
                    return RepeatBarlineNoteAliases.forwardPost(gray, original, width, height,
                            new PlayingTechniqueDetector.Staff(local.top, local.bottom, local.gap, owner.index, owner.count),
                            head.minX(), head.maxX(), head.centerX(), head.centerY());
                });
                heads.removeIf(head -> head.centerX() >= left && head.centerX() <= right + separation
                        && (RepeatBarlineNoteAliases.pairedRuleHead(
                                terminalStaffs, next, gray, original, width, height,
                                head.minX(), head.maxX(), head.centerX(), head.centerY(), right)
                        || RepeatBarlineNoteAliases.pairedRuleHead(
                                terminalStaffs, prev, gray, original, width, height,
                                head.minX(), head.maxX(), head.centerX(), head.centerY(), left)));
            }
            heads.removeIf(head -> RepeatBarlineNoteAliases.terminalRuleHead(
                    terminalStaffs, finalRegion, gray, original, width, height,
                    head.minX(), head.maxX(), head.centerX(), head.centerY()));
        }
    }

    static Map<Component, Integer> recoverDetachedArticulations(
            byte[] gray, int width, int height, List<Component> heads, List<Staff> staffs) {
        List<Component> bowMarks = new ArrayList<>();
        for (Component candidate : heads) {
            Staff staff = nearestHeadStaff(staffs, candidate.centerY());
            if (staff == null || candidate.area() > staff.gap * staff.gap * 1.1f) continue;
            for (Component other : heads) {
                float dy = other.centerY() - candidate.centerY();
                if (other == candidate
                        || other.area() < candidate.area() * 1.35f
                        || other.maxX() - other.minX() + 1 < staff.gap * .9f
                        || Math.abs(other.centerX() - candidate.centerX()) > staff.gap * .7f
                        || dy < staff.gap * 1.2f
                        || dy > staff.gap * 4f
                        || nearestHeadStaff(staffs, other.centerY()) != staff) continue;
                if (NoteArticulationDetector.upBowAtHead(
                                gray,
                                width,
                                height,
                                candidate.minX(),
                                candidate.minY(),
                                candidate.maxX(),
                                candidate.maxY(),
                                staff.gap)
                        || DetachedAnnotationInk.downBow(
                                gray,
                                width,
                                height,
                                candidate.minX(),
                                candidate.minY(),
                                candidate.maxX(),
                                candidate.maxY(),
                                staff.gap)) {
                    bowMarks.add(candidate);
                }
                break; // Ink depends only on the candidate, not which note qualified it.
            }
        }
        // Bow direction changes technique, not the pitch or accent of the following note.
        heads.removeAll(bowMarks);
        Map<Component, Integer> recoveredArticulations = new HashMap<>();
        List<Component> angularMarks = new ArrayList<>();
        for (Component candidate : heads) {
            Staff staff = nearestHeadStaff(staffs, candidate.centerY());
            if (staff == null || candidate.area() > staff.gap * staff.gap * .65f) continue;
            Component owner = null;
            float distance = Float.MAX_VALUE;
            // A chord may supply several owners, but only two orientations of the same mark.
            int tested = 0, matched = 0;
            for (Component other : heads) {
                float dy = Math.abs(other.centerY() - candidate.centerY());
                if (other == candidate
                        || other.area() < candidate.area() * 2
                        || other.maxX() - other.minX() + 1 < staff.gap * .9f
                        || Math.abs(other.centerX() - candidate.centerX()) > staff.gap * .7f
                        || dy < staff.gap * 1.2f
                        || dy > staff.gap * 6f
                        || dy >= distance) continue;
                boolean above = candidate.centerY() < other.centerY();
                int orientation = above ? 1 : 2;
                if ((tested & orientation) == 0) {
                    tested |= orientation;
                    if (NoteArticulationDetector.marcatoAtHead(
                            gray, width, height, candidate.minX(), candidate.minY(),
                            candidate.maxX(), candidate.maxY(), staff.gap, above)) matched |= orientation;
                }
                if ((matched & orientation) != 0) {
                    owner = other;
                    distance = dy;
                }
            }
            if (owner != null) {
                angularMarks.add(candidate);
                Staff ownerStaff = nearestHeadStaff(staffs, owner.centerY());
                for (Component chord : heads)
                    if (Math.abs(chord.centerX() - owner.centerX()) < staff.gap * .45f
                            && nearestHeadStaff(staffs, chord.centerY()) == ownerStaff)
                        recoveredArticulations.merge(
                                chord, NoteArticulation.MARCATO, (a, b) -> a | b);
            }
        }
        heads.removeAll(angularMarks);
        List<Component> accentMarks = new ArrayList<>();
        for (Component candidate : heads) {
            Staff staff = nearestHeadStaff(staffs, candidate.centerY());
            if (staff == null
                    || candidate.area() > staff.gap * staff.gap * .65f
                    || StemAttachmentEvidence.attachedRawStem(gray, width, height, candidate, staff.gap * .65f) != null)
                continue;
            Component owner = null;
            float distance = Float.MAX_VALUE;
            for (Component main : heads) {
                float dy = Math.abs(main.centerY() - candidate.centerY());
                if (main == candidate
                        || main.area() < candidate.area() * 2
                        || main.maxX() - main.minX() + 1 < staff.gap * .9f
                        || Math.abs(main.centerX() - candidate.centerX()) > staff.gap * .7f
                        || dy < staff.gap * 1.2f
                        || dy > staff.gap * 6f
                        || dy >= distance) continue;
                if (owner == null && !DetachedAnnotationInk.accent(
                        gray, width, height, candidate.minX(), candidate.minY(),
                        candidate.maxX(), candidate.maxY(), staff.gap)) break;
                owner = main;
                distance = dy;
            }
            if (owner != null) {
                accentMarks.add(candidate);
                recoveredArticulations.merge(owner, NoteArticulation.ACCENT, (a, b) -> a | b);
            }
        }
        heads.removeAll(accentMarks);
        return recoveredArticulations;
    }
}
