// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import io.github.luckolite.interpreter.PrintedNoteValues.PrintedValueDecision;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class PrintedTremoloOwnership {
    private PrintedTremoloOwnership() {}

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

    static ScoreNoteEvent applyPrintedTremolo(ScoreNoteEvent event, Component head, int strokes,
            int beams, java.util.Set<Component> rules, Map<Component, AttachedTremoloInk.Mark> attached,
            Map<Component, AttachedTremoloInk.Mark> flagged, Map<Component, int[]> detached,
            Map<Component,Integer> dyadCuts) {
        int total = 0;
        if (flagged.containsKey(head)) total = flagged.get(head).beams();
        else if (attached.containsKey(head)) total = attached.get(head).beams();
        else if (detached.containsKey(head)) total = 3;
        else if (dyadCuts.containsKey(head)) {
            total = 2;
            event = event.withBeamAndStem(0, dyadCuts.get(head), ScoreNoteEvent.DURATION_QUARTER);
        } else if (strokes > 0 && !rules.contains(head)) total = beams + strokes;
        return total == 0 ? event
                : event.withArticulations(NoteOrnament.withTremolo(event.articulations(), total));
    }

    static boolean wholeSlashFragment(Component mask, List<Component> masks,
            List<Staff> staffs, byte[] gray, byte[] raw, int w, int h) {
        var staff = nearestHeadStaff(staffs, mask.centerY());
        if (staff == null) return false;
        float gap = staff.gap;
        if (gap < 10 || mask.area() > .33f * gap * gap || mask.area() < .10f * gap * gap
                || mask.maxX() - mask.minX() > .85f * gap || mask.maxY() - mask.minY() > .55f * gap) return false;
        for (var whole : masks) {
            float dy = whole.centerY() - mask.centerY();
            if (dy < 2.25f * gap || dy > 3.1f * gap || Math.abs(whole.centerX()-mask.centerX()) > .36f * gap
                    || whole.maxX()-whole.minX() < 1.6f * gap || whole.maxX()-whole.minX() > 2.2f * gap
                    || whole.maxY()-whole.minY() < .8f * gap || whole.maxY()-whole.minY() > 1.25f * gap) continue;
            int x = Math.round(whole.centerX()), y = Math.round(whole.centerY());
            int mark = Math.round(mask.centerY() - .17f * gap);
            if (isolatedWholeSlash(gray,w,h,x,y,mark,gap)
                    && isolatedWholeSlash(raw,w,h,x,y,mark,gap)) return true;
        }
        return false;
    }

    // A narrow rising stroke over an open whole can shed a small head mask at its foot.
    static boolean isolatedWholeSlash(byte[] ink, int w, int h, int x, int y, int mark, float gap) {
        if (x < gap || x + gap >= w || mark < 1.2f * gap || y + gap >= h) return false;
        int mid = (y + Math.round(.14f * gap)) * w + x, wing = Math.round(.55f * gap);
        if ((ink[mid] & 255) < 175 || (ink[mid-wing] & 255) >= 120 || (ink[mid+wing] & 255) >= 120)
            return false;
        int side = Math.round(.37f * gap), limit = Math.round(.7f * gap);
        int last = 0;
        for (int j = -1; j <= 1; j++) {
            int lo = limit, hi = -limit;
            for (int dy = -limit; dy <= limit; dy++) {
                if ((ink[(mark+dy)*w+x+j*side] & 255) >= 120) continue;
                lo = Math.min(lo, dy);
                hi = dy;
            }
            if (hi-lo+1 < gap*.23f || hi-lo+1 > gap*.61f
                    || j != -1 && last - (lo+hi) < .13f*gap) return false;
            last = lo+hi;
        }
        for (int sign : new int[]{-1,1}) {
            int count = 0;
            for (int dy = -limit; dy <= limit; dy++)
                if ((ink[(mark+dy)*w+x+sign*wing] & 255) < 120) count++;
            if (count > .65f * gap) return false;
        }
        return true;
    }

    static boolean compactDotFill(int area, float w, float h) {
        float minimum = .44f * w * h;
        return area >= minimum || area >= 24 && area >= Math.round(minimum);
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

    /** Resolve a final upstem whose two printed rails converge at the bound tip. */
    /** Restore a closed terminal four-note downstem group when preparation has narrowed its seam. */
    static List<Component> recoverNarrowedSeamTerminalQuartets(List<DetectedNote> printed,
            List<ScoreNoteEvent> voiced, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw) return List.of();
        var upper = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < voiced.size(); i++) {
            var note = voiced.get(i);
            var head = printed.get(i);
            if (note.staffCount() != 2 || note.staffIndex() != 0 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (note.articulations() & NoteOrnament.GRACE) != 0
                    || head.head().area() < head.staffGap() * head.staffGap() * .64f) continue;
            upper.computeIfAbsent(note.measureIndex(), key -> new ArrayList<>()).add(i);
        }
        var repaired = new ArrayList<Component>();
        for (var measure : upper.values()) {
            int size = measure.size();
            if (size < 5) continue;
            measure.sort(Comparator.comparingDouble(i -> printed.get(i).head().centerX()));
            if (size == 8) recoverOpeningQuartetWithClosedMiddle(
                    measure, printed, voiced, gray, raw, width, height, repaired);
            var group = measure.subList(size - 4, size);
            var first = printed.get(group.get(0));
            float gap = first.staffGap();
            if (gap < 14 || gap > 26 || first.event().positionInMeasure() < .51f
                    || voiced.get(group.get(3)).positionInMeasure() < .87f
                    || first.head().centerX() - printed.get(measure.get(size - 5)).head().centerX() < gap * 1.34f)
                continue;
            float[] xs = new float[4], ys = new float[4];
            boolean eligible = true, mixed = false;
            for (int i = 0; i < 4; i++) {
                int index = group.get(i);
                var note = voiced.get(index);
                var head = printed.get(index).head();
                if (note.beamCount() < 1 || note.beamCount() > 2 || note.tupletDivisor() != 1
                        || note.stemDirection() > 0 || note.crossStaffBeam() || note.unbeamedDurationBeats() != 0
                        || note.augmentationDots() > 1
                        || !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap)) {
                    eligible = false;
                    break;
                }
                xs[i] = head.centerX();
                ys[i] = head.centerY();
                mixed |= note.beamCount() == 1;
                if (i > 0 && (ys[i] - ys[i - 1] < gap * .30f || ys[i] - ys[i - 1] > gap * .75f)) {
                    eligible = false;
                    break;
                }
            }
            if (!eligible || !mixed) continue;
            var rails = PairedGraceBeamInk.closedDownstemQuartet(raw, raw, width, height, xs, ys, gap);
            if (!PairedGraceBeamInk.corroboratesNarrowedQuartetSeam(gray, width, height, xs, ys, gap, rails))
                continue;
            for (int i = 0; i < 4; i++) {
                int index = group.get(i);
                var note = voiced.get(index);
                int dots = note.augmentationDots();
                if (dots == 1 && i < 3 && quartetFollowingGlyphOwnsDot(gray, raw, width, height,
                        xs[i], ys[i], xs[i + 1], gap)) dots = 0;
                if (note.beamCount() == 2 && note.stemDirection() == -1 && dots == note.augmentationDots()) continue;
                voiced.set(index, note.withBeamDotsAndStem(2, dots, -1, 0));
                repaired.add(printed.get(index).head());
            }
        }
        return repaired;
    }

    /** Preparation may close only the middle seam within one of two separately printed quartets. */
    private static void recoverOpeningQuartetWithClosedMiddle(List<Integer> measure,
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced, byte[] gray, byte[] raw,
            int width, int height, List<Component> repaired) {
        float gap = printed.get(measure.get(0)).staffGap();
        if (gap < 15 || gap > 26
                || voiced.get(measure.get(0)).positionInMeasure() > .23f
                || voiced.get(measure.get(4)).positionInMeasure() < .48f) return;
        float[][] xs = new float[2][4], ys = new float[2][4];
        int missing = -1;
        for (int i = 0; i < measure.size(); i++) {
            int index = measure.get(i);
            var note = voiced.get(index);
            var head = printed.get(index).head();
            if (!BassDyadRecovery.regularDenseBeamHead(note) || note.unbeamedDurationBeats() != 0
                    || note.stemDirection() > 0 || note.beamCount() < 1 || note.beamCount() > 2)
                return;
            if (note.beamCount() == 1) {
                if (i < 1 || i > 2 || missing >= 0) return;
                missing = index;
            }
            xs[i / 4][i % 4] = head.centerX();
            ys[i / 4][i % 4] = head.centerY();
        }
        if (missing < 0 || xs[1][0] - xs[0][3] < gap * 1.7f
                || PairedGraceBeamInk.closedDownstemQuartet(gray, raw, width, height, xs[1], ys[1], gap) == null)
            return;
        if (!PairedGraceBeamInk.closedMiddleSeamQuartet(gray, raw, width, height, xs[0], ys[0], gap))
            return;
        voiced.set(missing, voiced.get(missing).withBeamAndStem(2, -1, 0));
        repaired.add(printed.get(missing).head());
    }

    /** The normalized round cap is part of a taller inter-note glyph in both source planes. */
    private static boolean quartetFollowingGlyphOwnsDot(byte[] gray, byte[] raw, int width, int height,
            float headX, float headY, float nextX, float gap) {
        var dot = WrappedTripletDotInk.singleAugmentationCore(gray, width, height, headX, headY, nextX, gap);
        if (dot == null || WrappedTripletDotInk.singleAugmentationCore(raw, width, height, headX, headY, nextX, gap) != null)
            return false;
        int left = dot.x() - Math.round(gap * .40f), right = dot.x() + Math.round(gap * .31f);
        int top = dot.y() + Math.round(gap * .16f), bottom = dot.y() + Math.round(gap * .92f);
        if (left < 0 || right >= width || bottom >= height) return false;
        int dense = 0;
        for (int y = top; y <= bottom; y++) {
            int rawHits = grayInk(raw, width, left, right, y, y, 166);
            int readyHits = grayInk(gray, width, left, right, y, y, 166);
            if (rawHits >= gap * .30f && readyHits >= gap * .30f) dense++;
        }
        return dense >= (bottom - top + 1) * .86f
                && grayInk(raw, width, left, right, bottom, bottom, 166) >= gap * .30f;
    }

    static List<Component> recoverConvergingTerminalUpstemBeams(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced,
            byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || raw == gray) return List.of();
        var recovered = new ArrayList<Component>();
        for (int i = 2; i < voiced.size(); i++) {
            var terminal = voiced.get(i);
            if (!regularTerminalBeamHead(terminal) || terminal.staffIndex() != 0 || terminal.staffCount() != 2
                    || terminal.beamCount() != 1 || terminal.stemDirection() != 1
                    || terminal.positionInMeasure() < .84f
                    || NoteOrnament.tremoloBeams(terminal.articulations()) != 0) continue;
            var end = printed.get(i);
            float gap = end.staffGap();
            if (gap < 11 || gap > 28) continue;
            int before = previousTerminalUpstem(printed, voiced, i, gap, 2);
            if (before < 0) continue;
            boolean startsSecondary = previousTerminalUpstem(printed, voiced, before, gap, 1) >= 0;
            if (!startsSecondary && previousTerminalUpstem(printed, voiced, before, gap, 2) < 0)
                continue;
            var start = printed.get(before).head();
            float distance = end.head().centerX() - start.centerX();
            if (distance < gap * 2.05f || distance > gap * 3.4f
                    || Math.abs(start.centerY() - end.head().centerY()) > gap * .75f) continue;
            if (startsSecondary) {
                if (!StemOwnedBeamTip.pairedConvergingUpstemShaft(
                        gray, raw, width, height,
                        start.maxX(), start.centerY(), end.head().maxX(), end.head().centerY(), gap)) continue;
            } else {
                int a = StemOwnedBeamTip.convergingUpstemShaft(gray, width, height,
                        start.maxX(), start.centerY(), end.head().maxX(), end.head().centerY(), gap);
                int b = StemOwnedBeamTip.convergingUpstemShaft(raw, width, height,
                        start.maxX(), start.centerY(), end.head().maxX(), end.head().centerY(), gap);
                if (a < 0 || b < 0 || Math.abs(a - b) > gap * .18f) continue;
            }
            voiced.set(i, terminal.withBeamAndStem(2, 1));
            recovered.add(end.head());
        }
        return recovered;
    }

    private static int previousTerminalUpstem(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced, int i, float gap, int beams) {
        var owner = voiced.get(i);
        float x = printed.get(i).head().centerX();
        for (int j = i - 1; j >= Math.max(0, i - 8); j--) {
            var other = voiced.get(j);
            if (other.measureIndex() != owner.measureIndex()) return -1;
            if (other.staffIndex() != owner.staffIndex() || other.staffCount() != owner.staffCount()) continue;
            float distance = x - printed.get(j).head().centerX();
            if (distance < gap * .28f) continue;
            return distance >= gap * 1.12f && distance <= gap * 3.4f
                    && regularTerminalBeamHead(other) && other.beamCount() == beams
                    && other.stemDirection() == 1 ? j : -1;
        }
        return -1;
    }

    /** A short print dropout can obscure the terminal downstem without adding a beam rail. */
    // A nearby marking can extend a shaft past the beam on a blurred scan.
    // Use the clean tip as the anchor and require two separate ribbons across the pair.
    private static boolean closedDownstemRibbon(byte[] page, int w, int h, int left, int right,
            int tip, float gap, int contrast) {
        int depth = Math.round(.4f * gap), spacing = Math.round(.82f * gap);
        int outer = tip - depth, inner = outer - spacing;
        int flank = Math.round(.56f * gap), radius = Math.max(1, Math.round(.11f * gap));
        if (inner <= radius || tip >= h || left < flank || right + flank >= w
                || right - left < gap * 1.9f || right - left > gap * 2.85f) return false;
        for (int x : new int[]{left - flank, right + flank})
            if ((page[outer * w + x] & 255) < 105) return false;
        int bright = 0, checked = 0;
        for (int x = left + depth; x <= right - depth; x++) {
            int dark = 0, light = 0;
            for (int d = -radius; d <= radius; d++) {
                dark = Math.max(dark, page[(inner + d) * w + x] & 255);
                dark = Math.max(dark, page[(outer + d) * w + x] & 255);
            }
            if (dark > 100) return false;
            for (int y = inner + radius + 1; y < outer - radius; y++)
                light = Math.max(light, page[y * w + x] & 255);
            if (light >= dark + contrast) bright++;
            checked++;
        }
        return bright >= .80f * checked;
    }

    private static boolean overextendedDoubleBeam(byte[] gray, byte[] raw, int w, int h,
            Component a, Component b, float gap) {
        if (gap < 9 || gap > 26 || b.centerX() - a.centerX() < gap * 1.9f || b.centerX() - a.centerX() > gap * 2.85f
                || Math.abs(b.centerY() - a.centerY()) > gap * .36f) return false;
        int[] left = attachedRawStem(gray, w, h, a, gap, -1);
        int[] right = attachedRawStem(gray, w, h, b, gap, -1);
        if (left == null || right == null || left[2] != 1 || right[2] != 1
                || left[1] - right[1] < gap * .5f || left[1] - right[1] > gap * 1.4f
                || right[1] - b.centerY() < gap * 3.1f || right[1] - b.centerY() > gap * 4.4f) return false;
        int[] x = attachedRawStem(raw, w, h, a, gap, -1);
        int[] y = attachedRawStem(raw, w, h, b, gap, -1);
        return x != null && y != null && x[2] == 1 && y[2] == 1
                && Math.abs(x[0] - left[0]) <= .2f * gap && Math.abs(y[0] - right[0]) <= .2f * gap
                && x[1] >= right[1] && y[1] >= right[1] - .2f * gap
                && closedDownstemRibbon(gray, w, h, left[0], right[0], right[1], gap, 45)
                && closedDownstemRibbon(raw, w, h, left[0], right[0], right[1], gap, 30);
    }

    static List<Component> recoverInterruptedTerminalDoubleBeams(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced, List<Staff> staffs,
            byte[] labels, byte[] gray, byte[] original, int w, int h) {
        if (gray == null || original == null || original.length != gray.length || original == gray)
            return List.of();
        var recovered = new ArrayList<Component>();
        for (int i = 0; i < voiced.size(); i++) {
            var note = voiced.get(i);
            if (i > 0 && note.staffCount() == 1 && note.beamCount() == 1 && note.stemDirection() == -1
                    && regularTerminalBeamHead(note) && NoteOrnament.tremoloBeams(note.articulations()) == 0) {
                var prev = voiced.get(i - 1);
                var a = printed.get(i - 1);
                var b = printed.get(i);
                if (prev.measureIndex() == note.measureIndex() && prev.staffCount() == 1
                        && prev.staffStep() == note.staffStep() && prev.stemDirection() == -1
                        && prev.beamCount() == 1 && regularTerminalBeamHead(prev)
                        && NoteOrnament.tremoloBeams(prev.articulations()) == 0
                        && overextendedDoubleBeam(gray, original, w, h, a.head(), b.head(), b.staffGap())) {
                    voiced.set(i - 1, prev.withBeamAndStem(2, -1));
                    voiced.set(i, note.withBeamAndStem(2, -1));
                    recovered.add(a.head());
                    recovered.add(b.head());
                }
                continue;
            }
            if (!regularTerminalBeamHead(note) || note.staffCount() != 2 || note.staffIndex() != 0
                    || note.beamCount() != 3 || note.stemDirection() != 0) continue;
            var terminal = printed.get(i);
            float gap = terminal.staffGap();
            if (gap < 10 || gap > 30) continue;
            int middle = precedingDoubleBeamHead(printed, voiced, i, gap);
            int first = middle < 0 ? -1 : precedingDoubleBeamHead(printed, voiced, middle, gap);
            if (first < 0) continue;
            var staff = StaffHeadAssignment.staffForHead(labels, gray, w, h, staffs, terminal.head());
            if (staff == null) continue;
            var track = staff.pitchTrack == null
                    ? StaffPitchTrack.linear(w, staff.pitchBottom, gap, 0) : staff.pitchTrack;
            var prepared = interruptedTerminalDoubleBeam(
                    gray, w, h, printed.get(first).head(), printed.get(middle).head(), terminal.head(), gap, track);
            if (prepared == null) continue;
            var raw = interruptedTerminalDoubleBeam(
                    original, w, h, printed.get(first).head(), printed.get(middle).head(), terminal.head(), gap, track);
            if (raw == null || Math.abs(prepared.left() - raw.left()) > gap * .20f
                    || Math.abs(prepared.endY() - raw.endY()) > gap * .24f) continue;
            voiced.set(i, note.withBeamAndStem(2, -1));
            recovered.add(terminal.head());
        }
        return recovered;
    }

    private static boolean regularTerminalBeamHead(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.augmentationDots() == 0 && note.unbeamedDurationBeats() == 0
                && note.tupletDivisor() == 1 && !note.crossStaffBeam()
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static int precedingDoubleBeamHead(
            List<DetectedNote> printed, List<ScoreNoteEvent> voiced, int index, float gap) {
        var owner = voiced.get(index);
        float center = printed.get(index).head().centerX();
        for (int i = index - 1; i >= Math.max(0, index - 10); i--) {
            var note = voiced.get(i);
            if (note.measureIndex() != owner.measureIndex() || note.staffIndex() != owner.staffIndex()
                    || note.staffCount() != owner.staffCount()) continue;
            float distance = center - printed.get(i).head().centerX();
            if (distance < gap * .25f) continue;
            return distance >= gap * 1.75f && distance <= gap * 4.4f && regularTerminalBeamHead(note)
                    && note.beamCount() == 2 && note.stemDirection() == -1 ? i : -1;
        }
        return -1;
    }

    private static PrintedBeamShafts.Shaft interruptedTerminalDoubleBeam(
            byte[] ink, int w, int h, Component first, Component middle, Component terminal,
            float gap, StaffPitchTrack track) {
        if (!OpposedBeamEvidence.filledBeamEndpointCore(ink, w, h, terminal, gap)) return null;
        int[] a = SingleShaftChords.directionalVoiceShaft(ink, w, h, first, gap, 1);
        int[] b = SingleShaftChords.directionalVoiceShaft(ink, w, h, middle, gap, 1);
        if (a == null || b == null || b[0] - a[0] < gap * 1.55f) return null;
        float slope = (b[1] - a[1]) / (float) (b[0] - a[0]);
        if (Math.abs(slope) > .18f) return null;
        var firstShaft = new PrintedBeamShafts.Shaft(a[0], a[0], Math.round(first.centerY()), a[1], 1, List.of());
        var middleShaft = new PrintedBeamShafts.Shaft(b[0], b[0], Math.round(middle.centerY()), b[1], 1, List.of());
        if (!WrappedTripletRailInk.matchesExactlyTwoBeamRails(ink, w, h, firstShaft, middleShaft, gap, track))
            return null;
        int reach = Math.round(gap * .18f);
        int start = terminal.maxY() - 1, span = Math.round(gap * .60f);
        for (int x = terminal.minX() - reach; x <= terminal.minX() + reach; x++) {
            int projected = Math.round(b[1] + slope * (x - b[0]));
            if (x - span < 0 || x + gap * 1.2f >= w || start < 0 || projected + 2 >= h
                    || projected - terminal.centerY() < gap * 2.4f
                    || projected - terminal.centerY() > gap * 4.6f) continue;
            int upper = start;
            while (upper < projected && (ink[upper * w + x] & 255) < 170) upper++;
            if (upper - start < gap * .38f || upper >= projected) continue;
            int lower = upper;
            int maxGap = Math.min(projected - upper, Math.round(gap * .62f));
            while (lower < upper + maxGap && (ink[lower * w + x] & 255) >= 170) lower++;
            if (lower - upper < 2 || lower - upper >= maxGap) continue;
            int foot = lower;
            while (foot < projected && (ink[foot * w + x] & 255) < 170) foot++;
            if (foot - lower < gap * .48f || projected - lower < gap * 1.65f) continue;
            int end = projected;
            while (end >= projected - Math.round(gap * .28f)
                    && !terminalBeamCapRow(ink, w, x, end, span)) end--;
            if (end < projected - Math.round(gap * .28f)) continue;
            var shaft = new PrintedBeamShafts.Shaft(x, x, Math.round(terminal.centerY()), end, 1, List.of());
            if (WrappedTripletRailInk.matchesExactlyTwoBeamRails(ink, w, h, middleShaft, shaft, gap, track)
                    && closedTerminalDoubleBeam(ink, w, x, end, slope, gap)) return shaft;
        }
        return null;
    }

    private static boolean terminalBeamCapRow(byte[] ink, int width, int x, int y, int span) {
        if ((ink[y * width + x] & 255) >= 170) return false;
        int dark = 0;
        for (int i = 1; i <= span; i++)
            if ((ink[y * width + x - i] & 255) < 165) dark++;
        return dark >= span * .8f;
    }

    private static boolean closedTerminalDoubleBeam(
            byte[] ink, int width, int x, int end, float slope, float gap) {
        int first = Math.round(gap * .34f), last = Math.round(gap * .94f), paper = 0;
        for (int d = first; d <= last; d++) {
            int y = Math.round(end + slope * d);
            int outer = y - Math.round(gap * .34f), inner = y - Math.round(gap * 1.02f);
            if ((ink[outer * width + x + d] & 255) >= 175
                    && (ink[inner * width + x + d] & 255) >= 175) paper++;
        }
        return paper >= (last - first + 1) * .78f;
    }

    static void recordBeamRepair(IdentityHashMap<Component, List<String>> admissions,
            IdentityHashMap<Component, PrintedValueDecision> routes, Component repaired, String reason, int beams) {
        var facts = new ArrayList<>(admissions.getOrDefault(repaired, List.of()));
        facts.add(reason);
        admissions.put(repaired, List.copyOf(facts));
        routes.computeIfPresent(repaired, (head, route) -> route.withCallerState(0, beams, facts));
    }

    static boolean upperChordHook(byte[] ink, int w, int h, float ax, float ay, float lowX, float lowY,
            float bx, float gap) {
        if (gap < 9 || gap > 24 || ax < gap || bx + gap >= w || ay < 4 * gap || lowY + 1 >= h
                || bx-ax < 2.8f*gap || bx-ax > 4.5f*gap || lowY-ay < 2*gap
                || Math.abs(lowX-ax) > .14f*(lowY-ay)) return false;
        int threshold = BeamInkThreshold.at(ink, w, h, Math.round((ax+bx)*.5f),
                Math.round(ay-3.2f*gap), Math.round(ay), gap) - 20;
        int hits = 0, pad = Math.round(.18f*gap);
        for (int y = Math.round(ay); y <= lowY; y++) {
            int x = Math.round(ax + .51f*gap + (lowX-ax)*(y-ay)/(lowY-ay));
            if (grayInk(ink, w, x-pad, x+pad, y, y, threshold) > 0) hits++;
        }
        if (hits < .86f*(lowY-ay)) return false;
        int left = Math.round(ax+.88f*gap), right = Math.round(bx);
        int shortLeft = Math.round(bx-.20f*gap), control = Math.round(bx-.95f*gap);
        int rail = 0, hook = 0;
        boolean white = false;
        for (int y = Math.round(ay-3.35f*gap); y <= ay-1.35f*gap; y++) {
            if (grayInk(ink, w, left, right, y, y, threshold) >= .86f*(right-left+1)) {
                if (white) break;
                rail++;
            } else if (rail >= gap*.38f) {
                int dark = grayInk(ink, w, shortLeft, right, y, y, threshold);
                if (dark <= .34f*(right-shortLeft+1)) white = true;
                if (white && dark >= .8f*(right-shortLeft+1)
                        && grayInk(ink, w, left, control, y, y, threshold) <= .12f*(control-left+1)) hook++;
            }
        }
        return rail <= gap*.85f && hook >= gap*.24f;
    }
}
