// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class HeaderMeterExclusions {
    private HeaderMeterExclusions() {}

    // Test the visible end of the staff, which can precede the estimated crop edge.
    // A double bar may have a light seam or widen at its intersections with the rules.
    static boolean terminatedStaffRule(byte[] ink, int w, int h, int x, int y,
            int left, int right, int top, int bottom, float gap) {
        if (ink == null || ink.length != (long)w*h || !(gap >= 8 && gap <= 26)
                || right-left+1 > .95f*gap || bottom-top+1 > 1.4f*gap
                || x < 2*gap || x+2*gap >= w || y < gap || y+gap >= h) return false;
        int radius = Math.round(.25f*gap);
        if (grayInk(ink,w,x-radius,x+radius,y,y,145) <= radius) return false;
        int roof=y, floor=y;
        while (roof>0 && y-roof<5*gap
                && grayInk(ink,w,x-radius,x+radius,roof-1,roof-1,145)>radius) roof--;
        while (floor+1<h && floor-roof<5*gap
                && grayInk(ink,w,x-radius,x+radius,floor+1,floor+1,145)>radius) floor++;
        float pitch=(floor-roof)*.25f;
        if (pitch < .82f*gap || pitch > 1.18f*gap || roof < gap || floor+gap >= h
                || top < roof-.27f*pitch || bottom > floor+.27f*pitch) return false;
        int beyond=x+Math.round(.71f*pitch), end=x+Math.round(1.26f*pitch);
        if (grayInk(ink,w,beyond,end,roof,floor,150) > .01f*(floor-roof+1)*(end-beyond+1)) return false;
        int start=x-Math.round(1.45f*pitch), stop=x-Math.round(.76f*pitch);
        int half=Math.round(.34f*pitch), pad=Math.round(.18f*pitch);
        for (int line=0; line<=4; line++) {
            int at=Math.round(roof+line*pitch);
            boolean connected=false;
            for (int row=at-pad; row<=at+pad; row++) {
                if (grayInk(ink,w,start,stop,row,row,150) >= .70f*(stop-start+1)) {
                    connected=true;
                    break;
                }
            }
            if (!connected) return false;
            if (line==4) break;
            int mid=Math.round(roof+(line+.5f)*pitch);
            if (grayInk(ink,w,start,stop,mid-1,mid+1,150) > .30f*(stop-start+1)
                    || grayInk(ink,w,x-half,x+half,mid-1,mid+1,150) < 1.62f*(2*half+1)) return false;
        }
        return true;
    }

    /** Single-staff headers lack a paired C glyph, so both rasters must prove the opening shape. */
    private static List<Component> soloOpeningCommonTimeHeads(
            byte[] gray, byte[] source, int width, int height, List<Component> heads,
            List<Staff> staffs, List<MeasureRegion> measures) {
        if (!sameRaster(gray, source) || gray == source || measures.isEmpty()) return List.of();
        MeasureRegion opening = measures.get(0);
        float edge = opening.left() * width;
        var owned = new ArrayList<Component>(1);
        for (Staff staff : staffs) {
            float middle = (staff.top + staff.bottom) * .5f;
            if (staff.count != 1 || middle / height < opening.top() || middle / height > opening.bottom())
                continue;
            for (Component head : heads) {
                Staff local = EnsembleKeySignatures.headerPrintedFrame(staff, head.centerX());
                float gap = local.gap;
                // A C may place its small terminal near the far edge of a two-space sign.
                // Keep full-size heads in the original window and verify both printed rasters.
                boolean smallTip = head.maxX() - head.minX() + 1 <= gap * .75f
                        && head.maxY() - head.minY() + 1 <= gap * .75f;
                if (head.centerX() < edge || head.centerX() > edge + gap * (smallTip ? 2f : 1.25f)
                        || Math.abs(head.centerY() - (local.top + local.bottom) * .5f) > gap * 1.15f
                        || head.maxX() - head.minX() > gap * 1.2f || head.maxY() - head.minY() > gap
                        || HeaderMeterInk.stemLeavesCommonTimeStaff(gray, width, height, head, staff)
                        || HeaderMeterInk.stemLeavesCommonTimeStaff(source, width, height, head, staff)) continue;
                if (soloCommonTimeOwnsHead(gray, source, width, height, edge, head, local)) owned.add(head);
            }
        }
        return owned;
    }

    private static boolean soloCommonTimeOwnsHead(byte[] gray, byte[] source, int width, int height,
            float edge, Component head, Staff local) {
        float gap = local.gap;
        int start = Math.max(0, Math.round(edge - gap * .18f));
        int finalLeft = Math.min(head.minX(), Math.round(edge + gap * .32f));
        int end = Math.min(width - 1, Math.round(head.maxX() + gap * .18f));
        int firstRight = Math.round(head.maxX() - gap * .14f);
        // Shifting the fit beyond the rule mask can make bare staff lines look like a wide C.
        float fit = head.centerX() > edge + gap * 1.25f ? .12f : .36f;
        int top = Math.round(local.top), tolerance = Math.max(1, Math.round(gap * fit));
        for (int y = top - tolerance; y <= top + tolerance; y++)
            for (int left = start; left <= finalLeft; left++)
                for (int right = firstRight; right <= end; right++) {
                    if (right <= head.centerX() || right - left < gap * 1.04f
                            || CommonTimeMeter.read(source, width, height, left, right, y, gap, 0) != 4) continue;
                    // A pale tip can extend the prepared glyph one or two columns beyond the raw fit.
                    for (int pad = 0; pad <= 2 && right + pad < width; pad++)
                        if (CommonTimeMeter.read(gray, width, height, left, right + pad, y, gap, 0) == 4)
                            return true;
                }
        return false;
    }

    private static boolean inlineEightMeterFragment(
            byte[] gray, int width, int height, Component head, List<Staff> staffs) {
        if (gray == null) return false;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.gap, top = staff.top, bottom = staff.bottom;
        if (head.area() > gap * gap * .8f
                || head.maxX() - head.minX() + 1 > gap * 1.1f
                || head.maxY() - head.minY() + 1 > gap * 1.65f
                || head.centerY() < top + gap * 2.2f
                || head.centerY() > bottom + gap * .1f) return false;
        int[] stem = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap);
        if (stem != null && (stem[1] < top - gap * .25f || stem[1] > bottom + gap * .25f))
            return false;
        int firstY = Math.max(0, Math.round(top));
        int lastY = Math.min(height - 1, Math.round(bottom));
        int total = Math.max(0, lastY - firstY + 1);
        if (!(total >= gap * 3.8f)) return false;
        float required = total * .94f;
        for (int x = Math.max(0, Math.round(head.minX() - gap * 4f));
                x < head.minX() - gap * .7f;
                x++) {
            int ink = 0;
            for (int y = firstY, at = y * width + x;
                    y <= lastY && ink + (lastY - y + 1) >= required;
                    y++, at += width) {
                if ((gray[at] & 255) < 155 && ++ink >= required)
                    return HeaderMeterInk.inlineEightMeterCounters(gray, width, height, head, staff, false)
                            || HeaderMeterInk.inlineEightMeterCounters(gray, width, height, head, staff, true);
            }
        }
        return false;
    }

    static void removeMeterFragments(List<Component> notationHeads, List<Staff> staffs,
            List<MeasureRegion> measures, List<Component> headerGlyphs,
            Map<Component, Component> crossingMeterHeads,
            java.util.Map<Component, List<Component>> physicalSplitCache, byte[] labels, byte[] gray,
            byte[] annotationGray, int width, int height) {
        notationHeads.removeIf(
                head ->
                        HeaderMeterInk.isRoundedHeaderMeter(
                                labels, gray, width, height, head, staffs, headerGlyphs));
        notationHeads.removeIf(
                head ->
                        HeaderMeterInk.isHeaderMeterDigit(
                                labels, gray, width, height, head, staffs, headerGlyphs)
                                && !opposedStemMeterStack(gray, annotationGray, width, height,
                                        head, physicalSplitCache.get(head), staffs, crossingMeterHeads)
                                && !flaggedSecond(labels, gray, annotationGray, width, height, head, staffs));
        notationHeads.removeIf(head -> inlineEightMeterFragment(gray, width, height, head, staffs));
        notationHeads.removeAll(tallOpeningFourFragments(gray, width, height, notationHeads, staffs, measures));
        notationHeads.removeIf(
                head -> HeaderMeterInk.isStackedOpeningMeterFragment(
                        gray, width, height, head, staffs, measures, headerGlyphs));
        notationHeads.removeIf(
                head ->
                        HeaderMeterInk.commonTimeGlyphBounds(
                                        labels, gray, width, height, head, staffs, headerGlyphs)
                                != null);
        notationHeads.removeAll(soloOpeningCommonTimeHeads(gray, annotationGray, width, height,
                notationHeads, staffs, measures));
        notationHeads.removeAll(HeaderMeterInk.alignedCommonTimeHeads(gray, annotationGray, width, height,
                notationHeads, staffs, measures));
        if (annotationGray != null && annotationGray != gray && staffs.stream().anyMatch(t -> t.clipped != null))
            notationHeads.removeAll(HeaderMeterInk.alignedCommonTimeHeads(annotationGray, annotationGray, width, height,
                    notationHeads, staffs, measures));
    }

    static boolean flaggedSecond(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, List<Staff> staffs) {
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        return staff != null && HollowHeadEvidence.filledSecondCores(labels, gray, width, head, staff.gap)
                && PairedTremoloInk.flagSlot(labels, gray, raw, width, height,
                        head.centerX(), head.centerY() + .25f * staff.gap, staff.gap, 1);
    }

    // A stemless filled spot below a sustained attack can be a letter or ink fleck on
    // the bottom rule. Never use an isolated duration conflict as proof.
    static void removeSustainedRuleAliases(List<DetectedNote> notes, byte[] gray, byte[] source,
            int width, int height) {
        if (gray == source || !sameRaster(gray, source)) return;
        var aliases = new ArrayList<DetectedNote>();
        for (var z : notes) {
            var e = z.event();
            if (!unmarkedSpot(e) || e.staffStep() < -1 || e.staffStep() > 0) continue;
            float x = z.head().centerX(), y = z.head().centerY(), g = z.staffGap();
            boolean letter = PrintedForzando.acrossRule(gray, width, height, x, y, g)
                    && PrintedForzando.acrossRule(source, width, height, x, y, g);
            if (!letter && (e.staffStep() != -1
                    || !RepeatedQuarterRestTurns.pairedRuleFlecks(gray, source, width, height, x, y, g)))
                continue;
            DetectedNote whole = null, foot = null;
            boolean conflict = false;
            for (var n : notes) {
                if (n == z || n.event().measureIndex() != e.measureIndex()) continue;
                float dx = x - n.head().centerX(), dy = n.head().centerY() - y;
                if (whole == null && n.event().staffCount() == 1
                        && n.event().kind() == ScoreNoteEvent.Kind.PITCHED
                        && n.event().stemDirection() == 0 && n.event().beamCount() == 0
                        && n.event().unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE
                        && Math.abs(dx) < g && dy < -3 * g) whole = n;
                else if (letter && foot == null && unmarkedSpot(n.event())
                        && dx > 1.25f * g && dx < 2.3f * g && dy > .45f * g && dy < 1.35f * g)
                    foot = n;
                else {
                    conflict = true;
                    break;
                }
            }
            if (whole != null && !conflict) {
                aliases.add(z);
                if (foot != null) aliases.add(foot);
            }
        }
        if (!aliases.isEmpty()) notes.removeAll(aliases);
    }

    private static boolean unmarkedSpot(ScoreNoteEvent e) {
        return e.staffCount() == 1 && e.kind() == ScoreNoteEvent.Kind.PITCHED
                && e.stemDirection() == 0 && e.beamCount() == 0
                && e.unbeamedDurationBeats() == 1 && !e.tiedFromPrevious()
                && e.articulations() == 0 && e.augmentationDots() == 0 && e.tupletDivisor() == 1
                && e.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    static void removeOpeningHeaderFragments(List<DetectedNote> detected, List<MeasureRegion> measures,
            List<Staff> staffs, byte[] ink, int width, int height) {
        if (measures.isEmpty()) return;
        float opening = measures.get(0).left() * width;
        for (int i = detected.size() - 1; i >= 0; i--) {
            var candidate = detected.get(i);
            var event = candidate.event();
            if (event.measureIndex() != 0 || event.stemDirection() != 0
                    || event.augmentationDots() != 0 || event.kind() != ScoreNoteEvent.Kind.PITCHED
                    || event.visualSize() != ScoreNoteEvent.VisualSize.FULL || event.articulations() != 0)
                continue;
            var h = candidate.head();
            var frame = nearestHeadStaff(staffs, h.centerY());
            if (event.beamCount() != 0 && (event.beamCount() > 1 || h.maxX() >= opening)) continue;
            if (frame != null && OpeningHeaderInk.owns(ink,
                    width, height, frame.top, frame.gap, opening, h.minX(), h.maxX(), h.minY(), h.maxY(), h.area()))
                detected.remove(i);
        }
    }

    /** Stacked oversized fours can put both crossbars on the outer staff rules. */
    private static List<Component> tallOpeningFourFragments(
            byte[] gray, int width, int height, List<Component> heads,
            List<Staff> staffs, List<MeasureRegion> measures) {
        if (gray == null || heads.size() < 3) return List.of();
        var fragments = new ArrayList<Component>();
        for (Component upper : heads) {
            Staff staff = nearestHeadStaff(staffs, upper.centerY());
            if (staff == null || staff.gap < 8) continue;
            float gap = staff.gap;
            if (Math.abs(upper.centerY() - staff.top) > gap * .6f
                    || upper.area() > gap * gap * .40f
                    || upper.maxX() - upper.minX() + 1 > gap * .90f
                    || upper.maxY() - upper.minY() + 1 > gap * .85f) continue;
            boolean opening = measures.stream().anyMatch(measure ->
                    upper.centerY() >= measure.top() * height - gap
                            && upper.centerY() <= measure.bottom() * height + gap
                            && upper.centerX() >= measure.left() * width - gap * .6f
                            && upper.centerX() <= measure.left() * width + gap * 1.45f
                            && measures.stream().noneMatch(earlier -> earlier.left() < measure.left()
                                    && Math.abs(earlier.top() - measure.top()) * height < gap * 2));
            if (!opening) continue;
            for (Component lower : heads) {
                if (Math.abs(lower.centerY() - staff.bottom) > gap * .6f
                        || Math.abs(upper.centerX() - lower.centerX()) > gap * .22f
                        || lower.area() > gap * gap * .40f
                        || lower.maxX() - lower.minX() + 1 > gap * .90f
                        || lower.maxY() - lower.minY() + 1 > gap * .85f
                        || lower.centerY() - upper.centerY() < gap * 3.7f) continue;
                if (!HeaderMeterInk.matchingTallOpeningFours(gray, width, height, upper, lower, staff)) continue;
                fragments.add(upper);
                fragments.add(lower);
                break;
            }
        }
        return fragments;
    }

    /** A pair of touching heads with opposed shafts can resemble stacked meter digits. */
    private static boolean opposedStemMeterStack(byte[] gray, byte[] raw, int width, int height,
            Component blob, List<Component> parts, List<Staff> staffs, Map<Component, Component> crossingMeterHeads) {
        if (gray == raw || !sameRaster(gray, raw) || parts == null || parts.size() != 2) return false;
        Staff staff = nearestHeadStaff(staffs, blob.centerY());
        if (staff == null) return false;
        var a = parts.get(0);
        var b = parts.get(1);
        Component upper = a.centerY() < b.centerY() ? a : b, lower = upper == a ? b : a;
        float gap = staff.pitchGap, spacing = lower.centerY() - upper.centerY();
        if (spacing < .82f * gap || spacing > 1.17f * gap
                || Math.abs(upper.centerX() - lower.centerX()) > .30f * gap
                || !printedFilledOval(gray, width, upper, gap) || !printedFilledOval(raw, width, upper, gap)
                || !printedFilledOval(gray, width, lower, gap) || !printedFilledOval(raw, width, lower, gap))
            return false;
        if (matchingOpposedMeterShaft(gray, raw, width, height, upper, gap, -1)
                && matchingOpposedMeterShaft(gray, raw, width, height, lower, gap, 1)) return true;
        // In crossing voices the upper note owns a left downstem and
        // the displaced lower note owns the right upstem.
        if (lower.centerX() - upper.centerX() < gap * .15f
                || !matchingOpposedMeterShaft(gray, raw, width, height, upper, gap, 1)
                || !matchingOpposedMeterShaft(gray, raw, width, height, lower, gap, -1)) return false;
        crossingMeterHeads.put(upper, lower);
        return true;
    }

    private static boolean matchingOpposedMeterShaft(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap, int side) {
        int edge = side < 0 ? head.maxX() : head.minX();
        int center = Math.round(head.centerY());
        int radius = Math.max(1, Math.round(gap * .18f));
        int blank = Math.max(1, Math.round(gap * .16f));
        int rows = Math.min(Math.round(4.25f * gap), side < 0 ? center + 1 : height - center);
        int preparedInk = Math.min(170, BeamInkThreshold.at(gray, width,
                height, Math.round(head.centerX()), head.minY(), head.maxY(), gap) + 15);
        int originalInk = Math.min(170, BeamInkThreshold.at(raw, width,
                height, Math.round(head.centerX()), head.minY(), head.maxY(), gap) + 15);
        for (int x = Math.max(1, edge - radius); x <= Math.min(width - 2, edge + radius); x++) {
            int a = opposedMeterShaftEnd(gray, width, x, center, side, rows, blank, preparedInk);
            if (Math.abs(a - center) < gap * 2.25f) continue;
            for (int dx = -1; dx <= 1; dx++) {
                if (x + dx < 1 || x + dx >= width - 1) continue;
                int b = opposedMeterShaftEnd(raw, width, x + dx, center, side, rows, blank, originalInk);
                if (Math.abs(b - center) >= gap * 2.25f && Math.abs(a - b) <= gap * .36f) return true;
            }
        }
        return false;
    }

    private static int opposedMeterShaftEnd(byte[] gray, int width, int x, int center,
            int side, int rows, int blankLimit, int threshold) {
        int end = center;
        for (int distance = 0, blank = 0; distance < rows; distance++) {
            int row = center + side * distance;
            if ((gray[row * width + x] & 255) < threshold) {
                end = row;
                blank = 0;
            } else if (++blank > blankLimit) break;
        }
        return end;
    }
}
