// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.EnsembleKeySignatures.headerPrintedFrame;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class HeaderMeterInk {
    private HeaderMeterInk() {}

    /** A note followed by an equals sign and text above the staff is a tempo beat unit. */
    static boolean isTempoUnitHead(
            byte[] gray, int width, int height, Component head, List<Staff> staffs) {
        if (gray == null) return false;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        if (OrnamentHeadExclusions.isDetachedTempoUnit(gray, width, height, head, staff)) return true;
        float gap = staff.pitchGap, top = staff.pitchBottom - gap * 4;
        float y = head.centerY(), x = head.maxX();
        if (head.maxY() > top + gap * .15f || y < top - gap * UpperLedgerChains.MAX_HEAD_LEDGER_GAPS) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap * .65f);
        if (stem == null || stem[1] > y - gap * 1.5f) return false;
        List<PrintedTempoInk> glyphs =
                PrintedTempoInk.scanCompleteComponents(
                        gray,
                        width,
                        height,
                        Math.round(x + gap * .1f),
                        Math.round(x + gap * 5.5f),
                        Math.round(y - gap * 2),
                        Math.round(y + gap));
        for (PrintedTempoInk upper : glyphs)
            for (PrintedTempoInk lower : glyphs) {
                if (upper.top >= lower.top
                        || upper.width() < gap * .5f
                        || upper.width() > gap * 1.6f
                        || lower.width() < gap * .5f
                        || lower.width() > gap * 1.6f
                        || upper.height() > Math.max(2, Math.round(gap * .25f))
                        || lower.height() > Math.max(2, Math.round(gap * .25f))
                        || upper.area < upper.width() * upper.height() * .7f
                        || lower.area < lower.width() * lower.height() * .7f
                        || Math.abs(upper.left - lower.left) > gap * .15f
                        || Math.abs(upper.right - lower.right) > gap * .2f
                        || lower.top - upper.bottom < gap * .08f
                        || lower.top - upper.bottom > gap * .5f
                        || lower.bottom - upper.top > gap * .8f
                        || upper.left - x > gap * 2.5f
                        || lower.bottom > y + gap * .1f) continue;
                // This is shape evidence for following text, not OCR of the BPM value.
                // Ordinary ledger rules are farther apart; connected beams are not two isolated
                // strokes.
                for (PrintedTempoInk text : glyphs) {
                    if (text.left > lower.right + gap * .15f
                            && text.left < lower.right + gap * 1.5f
                            && text.height() > gap * .75f
                            && text.height() < gap * 2
                            && text.area > gap * gap * .18f
                            && text.top < upper.top
                            && text.bottom > lower.bottom) return true;
                }
            }
        return false;
    }

    /** The closing curl of a printed C can resemble an eighth rest on just one stave. */
    static boolean commonTimeHeaderOwnsEighthRest(
            ScoreRestEvent rest, List<MeasureRegion> measures, List<Staff> staffs,
            List<DetectedNote> notes, byte[] labels, byte[] gray, byte[] source, int width, int height) {
        if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5
                || rest.staffCount() < 2 || rest.positionInMeasure() > .30f) return false;
        var region = measures.get(rest.measureIndex());
        float x = (region.left() + rest.positionInMeasure() * (region.right() - region.left())) * width;
        float y = rest.pageY() * height;
        var owner = nearestHeadStaff(staffs, y);
        if (rest.staffCount() > 2 && source != null && owner != null && owner.clipped != null
                && owner.index == rest.staffIndex() && rest.measureIndex() == 0
                && Math.abs(y - (owner.top + owner.bottom) * .5f) < owner.gap) {
            for (var upper : staffs) {
                if (upper == owner || upper.count != owner.count) continue;
                var mark = openingCommonTime(source, source, width, height, Math.round(region.left() * width), upper);
                if (mark == null) continue;
                var paired = openingCommonTimeAlongside(source, source, width, height, owner, mark);
                if (paired != null && x >= (paired.left() + paired.right()) * .5f && x <= paired.right()) return true;
            }
        }
        if (owner == null || owner.index != rest.staffIndex() || owner.count != 2
                || Math.abs(y - (owner.top + owner.bottom) * .5f) > owner.gap) return false;
        float center = (owner.top + owner.bottom) * .5f / height;
        for (var earlier : measures)
            if (earlier.left() < region.left() && center >= earlier.top() && center <= earlier.bottom())
                return false;
        int from = Math.max(0, Math.round(x - owner.gap * 3.1f));
        int to = Math.min(width, Math.round(x + owner.gap * 1.3f));
        var mark = commonTimeBeforeNotes(owner, rest.measureIndex(), notes, labels, gray, source,
                width, height, x, from, to, true);
        if (mark == null) return false;
        for (var other : staffs) {
            float otherCenter = (other.top + other.bottom) * .5f / height;
            if (other == owner || other.count != 2 || other.index == owner.index
                    || otherCenter < region.top() || otherCenter > region.bottom()) continue;
            var paired = commonTimeBeforeNotes(other, rest.measureIndex(), notes, labels, gray, source,
                    width, height, x, from, to, false);
            if (paired != null && Math.abs(mark.left() - paired.left()) < owner.gap * .7f
                    && Math.abs(mark.right() - paired.right()) < owner.gap * .7f) return true;
        }
        return false;
    }

    private static OpeningCommonTime commonTimeBeforeNotes(
            Staff staff, int measure, List<DetectedNote> notes, byte[] labels,
            byte[] gray, byte[] source, int width, int height, float x, int from, int to,
            boolean ownsRest) {
        var frame = headerPrintedFrame(staff, x);
        float gap = frame.gap, first = width;
        for (var note : notes)
            if (note.event().measureIndex() == measure && note.event().staffIndex() == staff.index
                    && note.event().staffCount() == staff.count) first = Math.min(first, note.head().minX());
        if (first == width || first < x || gap < 7) return null;
        int line = Math.round(frame.top), tolerance = Math.max(1, Math.round(gap * .20f));
        for (int offset = -tolerance; offset <= tolerance; offset++)
            for (var reading : CommonTimeMeter.candidates(
                    labels, gray, width, height, line + offset, gap, 0, from, to)) {
                var box = reading.crop();
                int pad = Math.max(2, Math.round(gap * .2f));
                int left = box.left() + pad, right = box.right() - pad - 1;
                if (reading.numerator() != 4 || right >= first
                        || (ownsRest && (x < left + (right - left) * .55f || x > right))) continue;
                // The far edge is sensitive to adjacent rule ink. Fit the same small
                // inset in both planes and keep the proposed rest inside the owned crop.
                int last = right - pad;
                if (ownsRest) last = Math.max(last, (int) Math.ceil(x));
                for (int end = right; end >= last; end--)
                    if (CommonTimeMeter.read(source, width, height, left, end,
                                    box.firstLine(), gap, 0) == 4
                            && (end == right || CommonTimeMeter.read(gray, width, height, left,
                                    end, box.firstLine(), gap, 0) == 4))
                        return new OpeningCommonTime(staff, left, right);
            }
        return null;
    }

    static boolean inlineCueClefOwnsClosingRest(ScoreRestEvent rest,
            List<MeasureRegion> measures, List<Staff> staffs, List<ScoreNoteEvent> notes,
            byte[] gray, byte[] source, int width, int height) {
        if (rest.staffCount() != 1 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                || rest.durationBeats() != 1 || rest.positionInMeasure() < .8f
                || rest.measureIndex() + 1 >= measures.size()) return false;
        int current = ScoreNoteEvent.CLEF_UNKNOWN, next = ScoreNoteEvent.CLEF_UNKNOWN;
        float last = -1, first = 2;
        for (var note : notes) {
            if (note.staffCount() != 1 || note.staffIndex() != rest.staffIndex()) continue;
            if (note.measureIndex() == rest.measureIndex() && note.positionInMeasure() > last
                    && note.positionInMeasure() < rest.positionInMeasure()) {
                last = note.positionInMeasure();
                current = note.clefBottomDiatonic();
            } else if (note.measureIndex() == rest.measureIndex() + 1 && note.positionInMeasure() < first) {
                first = note.positionInMeasure();
                next = note.clefBottomDiatonic();
            }
        }
        if (current == next || current == ScoreNoteEvent.CLEF_UNKNOWN
                || (next != ScoreNoteEvent.CLEF_TENOR && next != ScoreNoteEvent.CLEF_ALTO)) return false;
        var region = measures.get(rest.measureIndex());
        float x = (region.left() + rest.positionInMeasure() * (region.right() - region.left())) * width;
        float y = rest.pageY() * height;
        var staff = nearestHeadStaff(staffs, y);
        if (staff == null || staff.count != 1) return false;
        var local = headerPrintedFrame(staff, x);
        float gap = local.gap;
        int left = Math.round(x - .8f * gap), right = Math.round(x + .8f * gap);
        int top = Math.round(y - 1.1f * gap), bottom = Math.round(y + 1.2f * gap);
        return PrintedCClef.detectCueBeforeBar(gray, width, height, left, right, top, bottom,
                        local.bottom, gap) == next
                && PrintedCClef.detectCueBeforeBar(source, width, height, left, right, top, bottom,
                        local.bottom, gap) == next;
    }

    /** A shared printed C at the first measure belongs to its staffs, including split head paint. */
    static List<Component> alignedCommonTimeHeads(
            byte[] gray, byte[] source, int width, int height, List<Component> heads,
            List<Staff> staffs, List<MeasureRegion> measures) {
        if (gray == null || staffs.size() < 2 || measures.isEmpty()) return List.of();
        var staffsByOpening = new java.util.LinkedHashMap<MeasureRegion, List<Staff>>();
        var alignedByOpening = new java.util.LinkedHashMap<MeasureRegion, List<OpeningCommonTime>>();
        for (var staff : staffs) {
            if (staff.count < 2) continue;
            float center = (staff.top + staff.bottom) * .5f / height;
            var opening = measures.stream()
                    .filter(measure -> center >= measure.top() && center <= measure.bottom())
                    .min(Comparator.comparingDouble(MeasureRegion::left)).orElse(null);
            if (opening == null) continue;
            staffsByOpening.computeIfAbsent(opening, ignored -> new ArrayList<>()).add(staff);
            int reference = Math.round(opening.left() * width);
            var mark = openingCommonTime(gray, source, width, height, reference, staff);
            if (mark == null) {
                var frame = headerPrintedFrame(staff, reference);
                var local = openingCommonTime(gray, source, width, height, reference, frame);
                if (local == null && staff.count >= 3 && source != null) {
                    local = adjacentOpeningSign(gray, source, width, height, reference, frame);
                }
                if (local != null) mark = new OpeningCommonTime(staff, local.left(), local.right());
            }
            if (mark != null)
                alignedByOpening.computeIfAbsent(opening, ignored -> new ArrayList<>()).add(mark);
        }
        var rejected = new java.util.HashSet<Component>();
        for (var entry : alignedByOpening.entrySet()) {
            var staffsInOpening = staffsByOpening.get(entry.getKey());
            var marks = entry.getValue();
            // A nearby staff can supply the x bounds when a staff rule touches the head mask.
            for (var staff : staffsInOpening) {
                if (marks.stream().anyMatch(mark -> mark.staff() == staff)) continue;
                var paired = marks.stream().filter(mark -> mark.staff().count == staff.count).findFirst().orElse(null);
                if (paired == null) continue;
                var mark = openingCommonTimeAlongside(gray, source, width, height, staff, paired);
                if (mark != null) marks.add(mark);
            }
            for (var mark : marks) {
                float gap = mark.staff().gap;
                if (marks.stream().noneMatch(other -> other.staff() != mark.staff()
                        && other.staff().count == mark.staff().count
                        && Math.abs(other.left() - mark.left()) <= gap * .45f
                        && Math.abs(other.right() - mark.right()) <= gap * .45f)) continue;
                float middle = (mark.staff().top + mark.staff().bottom) * .5f;
                for (var head : heads)
                    if (head.centerX() >= mark.left() && head.centerX() <= mark.right()
                            && head.minX() >= mark.left() - gap * .35f && head.maxX() <= mark.right() + gap * .35f
                            && Math.abs(head.centerY() - middle) <= gap * 1.3f
                            // A stack of whole notes can outline a C across neighboring staves.
                            // Its individual closed ovals outrank the shared bounding box.
                            && !(WholeHeadPocketEvidence.proved(gray, width, height,
                                            head.minX(), head.minY(), head.maxX(), head.maxY(), gap)
                                    && (source == null || source == gray
                                            || WholeHeadPocketEvidence.proved(source, width, height,
                                                    head.minX(), head.minY(), head.maxX(), head.maxY(), gap)))
                            && !stemLeavesCommonTimeStaff(gray, width, height, head, mark.staff())
                            && (source == gray || !stemLeavesCommonTimeStaff(
                                    source, width, height, head, mark.staff()))) rejected.add(head);
            }
        }
        return List.copyOf(rejected);
    }

    /** Staff rules and nearby beam ink can imitate paired C marks at a system opening. */
    static boolean stemLeavesCommonTimeStaff(byte[] gray, int width, int height,
            Component head, Staff staff) {
        if (gray == null) return false;
        var local = headerPrintedFrame(staff, head.centerX());
        int[] stem = attachedRawStem(gray, width, height, head, local.gap);
        return stem != null && (stem[1] < local.top - local.gap * .25f
                || stem[1] > local.bottom + local.gap * .25f);
    }

    // A subpixel fit may put one printed rule just outside the exclusion band.
    // Keep the fitted spacing and require both rasters and the usual aligned companion.
    private static OpeningCommonTime adjacentOpeningSign(byte[] gray, byte[] source, int width,
            int height, int reference, Staff frame) {
        float low = (float) Math.floor(frame.top);
        if (low == frame.top) return null;
        for (int i = 0; i < 2; i++) {
            float top = low + i;
            var snapped = new Staff(top, top + 4 * frame.gap, frame.gap);
            var sign = openingCommonTime(gray, source, width, height, reference, snapped);
            if (sign != null) return sign;
        }
        return null;
    }

    private static OpeningCommonTime openingCommonTimeAlongside(byte[] gray, byte[] source, int width,
            int height, Staff staff, OpeningCommonTime paired) {
        float x = (paired.left() + paired.right()) * .5f;
        var frame = headerPrintedFrame(staff, x);
        if (staff.clipped != null) {
            float bottom = staff.clipped.localBottom(gray, width, height, x);
            frame = new Staff(bottom - 4 * staff.pitchGap, bottom, staff.pitchGap);
        }
        float gap = frame.gap;
        if (gap < 7 || !Float.isFinite(gap)) return null;
        int inset = Math.max(1, Math.round(gap * .20f));
        var initial = openingCommonTimeNear(
                gray, source, width, height, staff, paired, Math.round(frame.top), gap, inset);
        if (initial != null || source == null) return initial;

        // A global staff frame can run below both printed signs near a sloping left margin.
        // Refit the five printed rules locally before trying the companion sign's width again.
        var prepared = PrintedDirectionStaff.printedRules(gray, width, height, x, frame.bottom, gap);
        var original = source == gray ? prepared
                : PrintedDirectionStaff.printedRules(source, width, height, x, frame.bottom, gap);
        if (prepared == null || original == null
                || Math.abs(prepared[0] - original[0]) > gap * .14f
                || Math.abs(prepared[1] - original[1]) > gap * .035f
                || Math.abs(prepared[0] - frame.bottom) > gap * .65f
                || Math.abs(prepared[1] - gap) > gap * .10f) return null;
        float localGap = (prepared[1] + original[1]) * .5f;
        int top = Math.round((prepared[0] + original[0]) * .5f - localGap * 4);
        return openingCommonTimeNear(gray, source, width, height, staff, paired, top,
                localGap, Math.max(inset, Math.round(localGap * .32f)));
    }

    private static OpeningCommonTime openingCommonTimeNear(byte[] gray, byte[] source, int width,
            int height, Staff staff, OpeningCommonTime paired, int top, float gap, int inset) {
        int drift = Math.max(1, Math.round(gap * .20f));
        for (int dy = -drift; dy <= drift; dy++)
            for (int left = Math.max(0, paired.left() - inset); left <= paired.left() + inset; left++)
                // A curved system margin can shift both edges of the upper sign right.
                // Retain a common horizontal tolerance for both printed edges.
                for (int right = Math.min(width - 1, paired.right() + (staff.count >= 3 ? drift : 0));
                        right >= paired.right() - inset; right--)
                    if (CommonTimeMeter.read(gray, width, height, left, right, top + dy, gap, 0) == 4
                            && (source == null || source == gray || CommonTimeMeter.read(
                                    source, width, height, left, right, top + dy, gap, 0) == 4))
                        return new OpeningCommonTime(staff, left, right);
        return null;
    }

    private static OpeningCommonTime openingCommonTime(byte[] gray, byte[] source, int width,
            int height, int reference, Staff staff) {
        float gap = staff.gap, middle = staff.top + 2 * gap;
        if (gap < 7 || !Float.isFinite(gap)) return null;
        int left = Math.max(0, Math.round(reference - gap * .48f));
        int right = Math.min(width - 1, Math.round(reference + gap * 2.4f));
        int first = right, last = left;
        for (int y = Math.max(0, Math.round(middle - gap * 1.65f));
                y <= Math.min(height - 1, Math.round(middle + gap * 1.65f)); y++) {
            if (!offHeaderStaffLine(y, staff.top, gap)) continue;
            for (int x = left; x <= right; x++) {
                if ((gray[y * width + x] & 255) >= 155) continue;
                first = Math.min(first, x);
                last = Math.max(last, x);
            }
        }
        int span = last - first + 1;
        if (first <= left || last >= right || span < gap * 1.12f || span > gap * 2.25f) return null;
        int trim = Math.max(1, Math.round(gap * .19f));
        for (int dy = -trim; dy <= trim; dy++)
            for (int a = first; a <= first + trim; a++)
                for (int b = last; b >= last - trim; b--) {
                    int top = Math.round(staff.top) + dy;
                    if (CommonTimeMeter.read(gray, width, height, a, b, top, gap, 0) == 4
                            && (source == null || source == gray
                                    || CommonTimeMeter.read(source, width, height, a, b, top, gap, 0) == 4))
                        return new OpeningCommonTime(staff, first, last);
                }
        return null;
    }

    /** The tall open-right C can contribute tiny false heads at its curved terminals. */
    static int[] commonTimeGlyphBounds(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<Component> glyphs) {
        if (gray == null) return null;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return null;
        float gap = staff.pitchGap, bottom = staff.pitchBottom, top = bottom - gap * 4;
        float mid = (top + bottom) * .5f;
        boolean broadMask = head.area() > gap * gap * .5f
                || head.maxX() - head.minX() > gap * .8f
                || head.maxY() - head.minY() > gap * .8f;
        if (Math.abs(head.centerY() - mid) > gap * 1.15f
                || head.maxX() - head.minX() > gap * 1.5f
                || head.maxY() - head.minY() > gap * 1.2f) return null;
        boolean header = false;
        for (Component glyph : glyphs) {
            if (glyph.maxX() < head.minX()
                    && head.minX() - glyph.maxX() < gap * 9
                    && (glyph.maxY() - glyph.minY() > gap * 4.5f
                                    && glyph.maxX() - glyph.minX() > gap * 1.1f
                                    && Math.abs(glyph.centerY() - mid) < gap * 3
                            || BassClefHeaders.rawBassClef(glyph, gray, width, height, staff))) header = true;
        }
        if (!header) return null;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem != null && (stem[1] < top - gap * .25f || stem[1] > bottom + gap * .25f))
            return null;

        // Follow the printed glyph across narrow antialiasing gaps, ignoring the five staff rules.
        int searchLeft = Math.max(0, Math.round(head.minX() - gap * 2.5f));
        int searchRight = Math.min(width - 1, Math.round(head.maxX() + gap * 2.5f));
        int[] columns = new int[searchRight - searchLeft + 1];
        int scanTop = Math.max(0, Math.round(top)),
                scanBottom = Math.min(height - 1, Math.round(bottom));
        for (int x = searchLeft; x <= searchRight; x++)
            for (int y = scanTop; y <= scanBottom; y++) {
                if (offHeaderStaffLine(y, top, gap) && (gray[y * width + x] & 255) < 155)
                    columns[x - searchLeft]++;
            }
        int left = head.minX(), right = head.maxX(), blank = 0;
        int maxBlank = Math.max(1, Math.round(gap * .35f));
        for (int x = left - 1; x >= searchLeft; x--) {
            if (columns[x - searchLeft] > 0) {
                left = x;
                blank = 0;
            } else if (++blank > maxBlank) break;
        }
        blank = 0;
        for (int x = right + 1; x <= searchRight; x++) {
            if (columns[x - searchLeft] > 0) {
                right = x;
                blank = 0;
            } else if (++blank > maxBlank) break;
        }
        if (left == searchLeft
                || right == searchRight
                || right - left < gap * .9f
                || right - left > gap * 2.5f) return null;
        if (broadMask) {
            // A broad segmentation island can cover a C terminal and its surrounding paper.
            // Require the complete printed glyph within the same bounded header.
            int trim = Math.max(1, Math.round(gap * .35f));
            for (int first = left; first <= left + trim && first <= head.centerX(); first++)
                for (int last = right; last >= right - trim && last >= head.centerX(); last--) {
                    if (last - first < gap * .9f
                            || head.minX() < first - 1 || head.maxX() > last + 1) continue;
                    if (CommonTimeMeter.read(
                            gray, width, height, first, last, Math.round(top), gap, 0) != 0)
                        return new int[] {first, last, scanTop, scanBottom};
                }
            return null;
        }
        int noteInk = 0, minY = height, maxY = -1;
        for (int y = scanTop; y <= scanBottom; y++)
            for (int x = left; x <= right; x++) {
                if (labels[y * width + x] == OmrMeasurePostProcessor.NOTEHEAD) noteInk++;
                if (offHeaderStaffLine(y, top, gap) && (gray[y * width + x] & 255) < 155) {
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            }
        if (noteInk > gap * gap * .55f || maxY - minY < gap * 1.5f || maxY - minY > gap * 3.8f)
            return null;
        int span = right - left;
        int[] open =
                headerInkBand(
                        gray,
                        width,
                        height,
                        Math.round(left + span * .65f),
                        right,
                        Math.round(mid - gap * .25f),
                        Math.round(mid + gap * .25f),
                        top,
                        gap);
        int[] upper =
                headerInkBand(
                        gray,
                        width,
                        height,
                        Math.round(left + span * .60f),
                        right,
                        Math.round(mid - gap * 1.05f),
                        Math.round(mid - gap * .35f),
                        top,
                        gap);
        int[] lower =
                headerInkBand(
                        gray,
                        width,
                        height,
                        Math.round(left + span * .60f),
                        right,
                        Math.round(mid + gap * .35f),
                        Math.round(mid + gap * 1.05f),
                        top,
                        gap);
        int[] leftUp =
                headerInkBand(
                        gray,
                        width,
                        height,
                        left,
                        Math.round(left + span * .35f),
                        Math.round(mid - gap * .65f),
                        Math.round(mid - gap * .15f),
                        top,
                        gap);
        int[] leftDown =
                headerInkBand(
                        gray,
                        width,
                        height,
                        left,
                        Math.round(left + span * .35f),
                        Math.round(mid + gap * .15f),
                        Math.round(mid + gap * .65f),
                        top,
                        gap);
        // Require both curved terminals and the left arc, with a genuinely open middle at the
        // right.
        if (open[1] == 0
                || open[0] > open[1] * .2f
                || upper[0] < gap * .7f
                || lower[0] < gap * .7f
                || leftUp[0] < gap * .7f
                || leftDown[0] < gap * .7f) return null;
        return new int[] {left, right, scanTop, scanBottom};
    }

    static boolean offHeaderStaffLine(int y, float top, float gap) {
        return Math.abs((y - top) / gap - Math.round((y - top) / gap)) * gap
                > Math.max(1, gap * .15f);
    }

    private static int[] headerInkBand(
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            int top,
            int bottom,
            float staffTop,
            float gap) {
        int ink = 0, total = 0;
        for (int y = Math.max(0, top); y <= Math.min(height - 1, bottom); y++) {
            if (!offHeaderStaffLine(y, staffTop, gap)) continue;
            for (int x = Math.max(0, left); x <= Math.min(width - 1, right); x++) {
                total++;
                if ((gray[y * width + x] & 255) < 155) ink++;
            }
        }
        return new int[] {ink, total};
    }

    /**
     * Stacked rounded meter digits can arrive as one tall semantic head blob. Inspect their printed
     * counters before splitting that blob into chord tones.
     */
    static boolean isRoundedHeaderMeter(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<Component> glyphs) {
        if (gray == null) return false;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.gap;
        boolean whole =
                head.maxY() - head.minY() >= gap * 3
                        && head.maxY() - head.minY() <= gap * 4.3f
                        && head.maxX() - head.minX() <= gap * 1.9f
                        && head.maxX() - head.minX() >= gap * .65f
                        && head.minY() >= staff.top - gap * .2f
                        && head.maxY() <= staff.bottom + gap * .3f;
        boolean denominator =
                head.maxY() - head.minY() >= gap * 1.45f
                        && head.maxY() - head.minY() <= gap * 2.65f
                        && head.maxX() - head.minX() <= gap * 2.2f
                        && head.maxX() - head.minX() >= gap * .65f
                        && head.minY() + 1 >= Math.floor(staff.top + gap * 1.75f)
                        && head.centerY() >= staff.top + gap * 2.2f
                        && head.maxY() <= staff.bottom + gap * .3f;
        if (!whole && !denominator) return false;
        // Existing raw open-head and pitch-grid checks protect independently split
        // whole-note lobes from the whole-component rounded-meter veto.
        if (whole && hasIntactPitchAlignedWholeStack(labels, gray, width, height, head, staff))
            return false;
        boolean header = false;
        for (Component glyph : glyphs)
            if (glyph.maxX() < head.minX()
                    && head.minX() - glyph.maxX() < gap * 7
                    && glyph.maxY() - glyph.minY() > gap * 4.5f
                    && glyph.maxX() - glyph.minX() > gap * 1.1f
                    && glyph.centerY() > staff.top - gap
                    && glyph.centerY() < staff.bottom + gap) header = true;
        // Meter changes also occur after a barline within or at the end of a system.
        // Require a complete printed rule, not a short note stem or numeral stroke.
        if (!header)
            for (int x = Math.max(0, Math.round(head.minX() - gap * 3.8f));
                    x < Math.min(width, Math.round(head.minX() - gap * .3f));
                    x++) {
                int ink = 0, total = 0;
                for (int y = Math.max(0, Math.round(staff.top));
                        y <= Math.min(height - 1, Math.round(staff.bottom));
                        y++) {
                    total++;
                    if ((gray[y * width + x] & 255) < 155) ink++;
                }
                if (total >= gap * 3.8f && ink >= total * .93f) {
                    header = true;
                    break;
                }
            }
        if (!header) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem != null
                && (stem[1] < staff.top - gap * .25f || stem[1] > staff.bottom + gap * .25f))
            return false;
        int left = Math.max(0, Math.round(head.minX() - gap * .3f));
        int right = Math.min(width - 1, Math.round(head.maxX() + gap * .3f));
        int top = Math.max(0, Math.round(staff.top - gap * .2f));
        int bottom = Math.min(height - 1, Math.round(staff.bottom + gap * .2f));
        int w = right - left + 1, h = bottom - top + 1, upper = 0, lower = 0, tallLower = 0;
        boolean[] visited = new boolean[w * h];
        int[] queue = new int[w * h];
        for (int seed = 0; seed < w * h; seed++) {
            if (visited[seed] || (gray[(top + seed / w) * width + left + seed % w] & 255) <= 155)
                continue;
            int take = 0, size = 1, minX = w, maxX = -1, minY = h, maxY = -1;
            boolean edge = false;
            queue[0] = seed;
            visited[seed] = true;
            while (take < size) {
                int index = queue[take++], x = index % w, y = index / w;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                edge |= x == 0 || y == 0 || x == w - 1 || y == h - 1;
                for (int direction = 0; direction < 4; direction++) {
                    int nx = x + (direction == 0 ? -1 : direction == 1 ? 1 : 0);
                    int ny = y + (direction == 2 ? -1 : direction == 3 ? 1 : 0);
                    if (nx < 0 || nx >= w || ny < 0 || ny >= h) continue;
                    int next = ny * w + nx;
                    if (!visited[next] && (gray[(top + ny) * width + left + nx] & 255) > 155) {
                        visited[next] = true;
                        queue[size++] = next;
                    }
                }
            }
            int cw = maxX - minX + 1, ch = maxY - minY + 1;
            // Full stacked glyphs need upright counters. A separate denominator
            // can have wider bowls; it also requires printed numerator evidence.
            // Broad shallow hollow-note counters remain excluded.
            if (edge
                    || size < gap * gap * .07f
                    || cw < gap * .2f
                    || cw > gap * 1.1f
                    || ch < gap * .35f
                    || ch > gap * 1.1f
                    || ch < cw * (whole ? .75f : .5f)) continue;
            float cy = top + (minY + maxY) * .5f;
            if (cy < staff.top + gap * 2) upper++;
            else {
                lower++;
                if (ch >= cw * .6f) tallLower++;
            }
        }
        if (whole) return upper >= 1 && lower >= 2;
        if (lower < 2 || tallLower < 1) return false;
        // An 8 denominator may be the only part labelled as a head. Its printed
        // numerator must span the upper half, without an actual note/chord there.
        int ink = 0, heads = 0, minY = height, maxY = -1;
        for (int y = Math.max(0, Math.round(staff.top));
                y
                        <= Math.min(
                                head.minY() - 1,
                                Math.min(height - 1, Math.round(staff.top + gap * 1.85f)));
                y++)
            for (int x = Math.max(0, Math.round(head.minX() - gap * .8f));
                    x <= Math.min(width - 1, Math.round(head.maxX() + gap * .25f));
                    x++) {
                if (labels[y * width + x] == OmrMeasurePostProcessor.NOTEHEAD) heads++;
                float lineDistance =
                        Math.abs((y - staff.top) / gap - Math.round((y - staff.top) / gap)) * gap;
                if (lineDistance <= Math.max(1, gap * .15f)) continue;
                if ((gray[y * width + x] & 255) < 155) {
                    ink++;
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            }
        return heads < gap * gap * .15f && ink > gap * 3 && maxY - minY > gap * 1.1f;
    }

    private static boolean hasIntactPitchAlignedWholeStack(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        if (gray == null || staff == null) return false;
        List<Component> parts = StackedHeadSplitting.splitRegularStack(labels, width, head, staff);
        if (parts.size() < 3) return false;
        float step = staff.pitchGap * .5f;
        for (Component part : parts) {
            if (!FilledHeadContours.printedOpenOval(labels, gray, width, height, part, staff.pitchGap)) return false;
            float aligned =
                    staff.pitchBottom
                            - Math.round((staff.pitchBottom - part.centerY()) / step) * step;
            if (Math.abs(part.centerY() - aligned) > staff.gap * .15f) return false;
        }
        return true;
    }

    /** A tall, rounded lower meter digit can be painted as a hollow notehead. */
    /**
     * A staff-labelled bridge can join the clef to the first key accidental. Split only at a
     * printed gap containing no ink away from the five rules.
     */
    static List<Component> splitClefKeyBridges(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Component> source,
            List<Staff> staffs) {
        if (gray == null) return source;
        List<Component> result = new ArrayList<>();
        for (Component c : source) {
            Staff staff = nearestHeadStaff(staffs, c.centerY());
            Component left = null, right = null;
            if (staff != null
                    && c.maxY() - c.minY() > staff.gap * 4.5f
                    && c.maxX() - c.minX() > staff.gap * 3.4f) {
                int clear = 0;
                for (int x = Math.round(c.minX() + staff.gap * 2.4f);
                        x < c.maxX() - staff.gap * .6f;
                        x++) {
                    boolean empty = true;
                    for (int y = c.minY(); y <= c.maxY(); y++) {
                        boolean rule = false;
                        for (int line = 0; line < 5; line++)
                            if (Math.abs(y - (staff.pitchBottom - line * staff.pitchGap))
                                    <= staff.gap * .30f) rule = true;
                        if (!rule && (gray[y * width + x] & 255) < 170) {
                            empty = false;
                            break;
                        }
                    }
                    clear = empty ? clear + 1 : 0;
                    if (clear < Math.max(2, Math.round(staff.gap * .15f))) continue;
                    left = clefKeySlice(labels, width, c, c.minX(), x, staff);
                    right = clefKeySlice(labels, width, c, x + 1, c.maxX(), staff);
                    if (left != null
                            && right != null
                            && left.maxY() - left.minY() > staff.gap * 4.5f
                            && right.maxY() - right.minY() > staff.gap * 1.4f
                            && right.maxY() - right.minY() < staff.gap * 3.8f) break;
                    left = null;
                    right = null;
                }
            }
            if (left != null && right != null) {
                result.add(left);
                result.add(right);
            } else result.add(c);
        }
        return result;
    }

    static Component clefKeySlice(
            byte[] labels, int width, Component c, int left, int right, Staff staff) {
        int minX = right, maxX = left, minY = c.maxY(), maxY = c.minY(), area = 0;
        long sx = 0, sy = 0;
        for (int y = c.minY(); y <= c.maxY(); y++)
            for (int x = left; x <= right; x++) {
                if (labels[y * width + x] != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                boolean rule = false;
                for (int line = 0; staff != null && line < 5; line++)
                    if (Math.abs(y - (staff.pitchBottom - line * staff.pitchGap))
                            <= staff.gap * .30f) rule = true;
                if (rule) continue;
                area++;
                sx += x;
                sy += y;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
        return area < 3
                ? null
                : new Component(area, minX, maxX, minY, maxY, sx / (float) area, sy / (float) area);
    }

    static boolean inlineEightMeterCounters(
            byte[] gray, int width, int height, Component head, Staff staff, boolean wide) {
        float gap = staff.gap, top = staff.top, bottom = staff.bottom;
        if (wide) {
            // A wider counter aperture is admitted only under separate printed numerator ink.
            int numerator = 0, upperNumerator = 0, lowerNumerator = 0;
            for (int y = Math.max(0, Math.round(top));
                    y < Math.min(height, Math.round(top + gap * 1.8f));
                    y++) {
                boolean rail = false;
                for (int row = 0; row < 3; row++)
                    if (Math.abs(y - (top + row * gap)) <= Math.max(1, gap * .14f)) rail = true;
                if (rail) continue;
                for (int x = Math.max(0, Math.round(head.centerX() - gap * 1.5f));
                        x <= Math.min(width - 1, Math.round(head.centerX() + gap * 1.5f));
                        x++)
                    if ((gray[y * width + x] & 255) < 155) {
                        numerator++;
                        if (y < top + gap * .9f) upperNumerator++;
                        else lowerNumerator++;
                    }
            }
            if (numerator < gap * gap * .7f
                    || upperNumerator < gap * gap * .2f
                    || lowerNumerator < gap * gap * .2f) return false;
        }

        int left = Math.max(0, Math.round(head.centerX() - gap * (wide ? 1.45f : .95f)));
        int right = Math.min(width - 1, Math.round(head.centerX() + gap * (wide ? 1.45f : .95f)));
        int upper = Math.max(0, Math.round(top + gap * (wide ? 1.65f : 2f)));
        int lower = Math.min(height - 1, Math.round(bottom + gap * .2f));
        int w = right - left + 1, h = lower - upper + 1;
        if (w < 3 || h < 3) return false;
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        List<float[]> holes = new ArrayList<>();
        int[] steps = {-1, 1, -w, w};
        for (int seed = 0; seed < w * h; seed++) {
            if (seen[seed] || (gray[(upper + seed / w) * width + left + seed % w] & 255) < 200)
                continue;
            int read = 0, write = 0;
            queue[write++] = seed;
            seen[seed] = true;
            int minX = w, maxX = -1, minY = h, maxY = -1, area = 0;
            float sx = 0, sy = 0;
            while (read < write) {
                int point = queue[read++], px = point % w, py = point / w;
                area++;
                sx += px;
                sy += py;
                minX = Math.min(minX, px);
                maxX = Math.max(maxX, px);
                minY = Math.min(minY, py);
                maxY = Math.max(maxY, py);
                for (int step : steps) {
                    int next = point + step;
                    if (next < 0 || next >= w * h) continue;
                    if (step == -1 && px == 0 || step == 1 && px == w - 1) continue;
                    if (seen[next]
                            || (gray[(upper + next / w) * width + left + next % w] & 255) < 200)
                        continue;
                    seen[next] = true;
                    queue[write++] = next;
                }
            }
            if (minX == 0
                    || maxX == w - 1
                    || minY == 0
                    || maxY == h - 1
                    || area < gap * gap * .055f
                    || area > gap * gap * (wide ? .5f : .35f)
                    || maxX - minX + 1 > gap * (wide ? .95f : .7f)
                    || maxY - minY + 1 > gap * .8f) continue;
            float cx = left + sx / area, cy = upper + sy / area;
            if (Math.abs(cx - head.centerX()) < gap * .35f
                    && Math.abs(cy - head.centerY()) < gap * .35f) holes.add(0, new float[] {cx, cy});
            else holes.add(new float[] {cx, cy});
        }
        if (holes.size() < 2) return false;
        for (int i = 0; i < holes.size(); i++)
            for (int j = i + 1; j < holes.size(); j++) {
                float[] first = holes.get(i), other = holes.get(j);
                float dy = Math.abs(first[1] - other[1]);
                if (Math.abs(first[0] - other[0]) >= gap * .3f
                        || dy < gap * .55f
                        || dy > gap * (wide ? 1.3f : 1.1f)) continue;
                float midX = (first[0] + other[0]) * .5f, midY = (first[1] + other[1]) * .5f;
                if (Math.abs(midX - head.centerX()) < gap * .35f
                        && (Math.abs(first[1] - head.centerY()) < gap * .35f
                                || Math.abs(other[1] - head.centerY()) < gap * .35f
                                || Math.abs(midY - head.centerY()) < gap * .35f)) return true;
            }
        return false;
    }

    private static boolean isRepeatedMeterFragment(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff,
            int[] originalStem) {
        float gap = staff.gap;
        if (head.area() > gap * gap * .55f
                || head.maxX() - head.minX() > gap
                || head.maxY() - head.minY() > gap) return false;
        float[] pitch = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, head);
        gap = pitch[1];
        float staffBottom = pitch[0], staffTop = staffBottom - gap * 4;
        if (head.area() > gap * gap * .55f
                || head.maxX() - head.minX() > gap
                || head.maxY() - head.minY() > gap
                || head.centerY() < staffTop + gap * 2.25f
                || head.centerY() > staffBottom) return false;
        int boundaryTop = Math.max(0, Math.round(staffTop));
        int boundaryBottom = Math.min(height - 1, Math.round(staffBottom));
        int total = Math.max(0, boundaryBottom - boundaryTop + 1);
        if (total < gap * 3.8f) return false;
        float requiredInk = total * .94f;
        boolean boundary = false;
        for (int x = Math.max(0, Math.round(head.minX() - gap * 4)); x < head.minX() - gap * .7f; x++) {
            int ink = 0;
            for (int y = boundaryTop, at = y * width + x; y <= boundaryBottom; y++, at += width) {
                if ((gray[at] & 255) < 155) ink++;
                if (ink + boundaryBottom - y < requiredInk) break;
            }
            if (ink >= requiredInk) {
                boundary = true;
                break;
            }
        }
        if (!boundary) return false;
        int[] stem = gap == staff.gap ? originalStem : attachedRawStem(gray, width, height, head, gap);
        if (stem != null && (stem[1] < staffTop - gap * .25f || stem[1] > staffBottom + gap * .25f))
            return false;
        int left = Math.max(0, Math.round(head.centerX() - gap * 1.25f));
        int right = Math.min(width - 1, Math.round(head.centerX() + gap * 1.25f));
        int top = Math.max(0, Math.round(staffTop)),
                bottom = Math.min(height - 1, Math.round(staffTop + gap * 1.95f));
        int upperHeads = 0;
        float maximumUpperHeads = gap * gap * .08f;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            for (int x = left; x <= right; x++)
                if (labels[row + x] == OmrMeasurePostProcessor.NOTEHEAD
                        && ++upperHeads > maximumUpperHeads) return false;
        }
        int xReach = Math.round(gap * .2f);
        float margin = gap * .16f, lowerLimit = staffBottom + gap * .15f;
        int minShift = Math.round(gap * 1.75f), maxShift = Math.round(gap * 2.15f);
        int lastRow = Math.min(height - 1, bottom + maxShift);
        if (lastRow < top || bottom < top || right < left) return false;
        int rowSpan = lastRow - top + 1;
        boolean packStaffRows = rowSpan <= Long.SIZE && minShift >= 0 && maxShift < Long.SIZE;
        boolean[] excluded = packStaffRows ? null : new boolean[rowSpan];
        long included = 0, shiftedIncluded = 0;
        for (int y = top; y <= lastRow; y++) {
            float phase = (y - staffTop) / gap;
            boolean rule = Math.abs(phase - Math.round(phase)) * gap < margin;
            if (packStaffRows) {
                if (rule) continue;
                included |= 1L << (y - top);
                if (y <= lowerLimit) shiftedIncluded |= 1L << (y - top);
            } else {
                excluded[y - top] = rule;
            }
        }
        int packedLeft = Math.max(0, left - xReach);
        int packedRight = Math.min(width - 1, right + xReach);
        int packedWidth = packedRight - packedLeft + 1;
        boolean packInkRows = packedWidth <= Long.SIZE;
        long[] rowInk = null;
        int[] candidateRows = new int[bottom - top + 1];
        float minimumInk = gap * gap * .45f;
        for (int dy = minShift; dy <= maxShift; dy++) {
            int rowCount = 0;
            if (packStaffRows) {
                long source = -1L >>> (Long.SIZE - 1 - (bottom - top));
                for (long rows = source & included & (shiftedIncluded >>> dy); rows != 0; rows &= rows - 1)
                    candidateRows[rowCount++] = top + Long.numberOfTrailingZeros(rows);
            } else {
                for (int y = top; y <= bottom; y++) {
                    int yy = y + dy;
                    if (yy < 0 || yy >= height || yy > lowerLimit) continue;
                    if (!excluded[y - top] && !excluded[yy - top]) candidateRows[rowCount++] = y;
                }
            }
            // No horizontal displacement can restore missing vertical support.
            if (rowCount == 0 || candidateRows[rowCount - 1] - candidateRows[0] <= gap * 1.2f)
                continue;
            for (int dx = -xReach; dx <= xReach; dx++) {
                int intersection = 0,
                        inkA = 0,
                        inkB = 0,
                        minX = width,
                        maxX = -1,
                        minY = height,
                        maxY = -1;
                int firstX = Math.max(left, -dx), lastX = Math.min(right, width - 1 - dx);
                if ((long) rowCount * (lastX - firstX + 1) <= minimumInk) continue;
                if (packInkRows) {
                    if (rowInk == null) {
                        rowInk = new long[lastRow - top + 1];
                        for (int y = top, at = top * width + packedLeft; y <= lastRow; y++, at += width) {
                            long ink = 0;
                            for (int x = 0; x < packedWidth; x++)
                                if ((gray[at + x] & 255) < 155) ink |= 1L << x;
                            rowInk[y - top] = ink;
                        }
                    }
                    // Align the shifted row with the source columns before comparing the masks.
                    int firstBit = firstX - packedLeft, lastBit = lastX - packedLeft;
                    long columns = (-1L << firstBit) & (-1L >>> (Long.SIZE - 1 - lastBit));
                    for (int i = 0; i < rowCount; i++) {
                        int y = candidateRows[i];
                        long a = rowInk[y - top] & columns;
                        long shifted = rowInk[y + dy - top];
                        long b = (dx >= 0 ? shifted >>> dx : shifted << -dx) & columns;
                        inkA += Long.bitCount(a);
                        inkB += Long.bitCount(b);
                        intersection += Long.bitCount(a & b);
                        if (a != 0) {
                            minX = Math.min(minX, packedLeft + Long.numberOfTrailingZeros(a));
                            maxX = Math.max(maxX, packedLeft + Long.SIZE - 1 - Long.numberOfLeadingZeros(a));
                            minY = Math.min(minY, y);
                            maxY = y;
                        }
                    }
                } else {
                    for (int i = 0; i < rowCount; i++) {
                        int y = candidateRows[i];
                        int row = y * width, shifted = (y + dy) * width + dx;
                        int beforeRow = inkA;
                        for (int x = firstX; x <= lastX; x++) {
                            boolean a = (gray[row + x] & 255) < 155,
                                    b = (gray[shifted + x] & 255) < 155;
                            if (a) {
                                inkA++;
                                minX = Math.min(minX, x);
                                maxX = Math.max(maxX, x);
                            }
                            if (b) inkB++;
                            if (a && b) intersection++;
                        }
                        if (inkA != beforeRow) {
                            minY = Math.min(minY, y);
                            maxY = y;
                        }
                    }
                }
                if (inkA > minimumInk
                        && inkB > minimumInk
                        && maxX - minX > gap * .75f
                        && maxY - minY > gap * 1.2f
                        && intersection > (inkA + inkB - intersection) * .72f) return true;
            }
        }
        return false;
    }

    /** A small fragment of a printed numerator can look like a head to the semantic model. */
    static boolean isOpeningTwoOverFourFragment(
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<MeasureRegion> measures,
            List<Component> glyphs) {
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null || staff.count != 1) return false;
        float gap = staff.gap;
        if (gap < 6
                || head.area() > gap * gap * .24f
                || head.maxX() - head.minX() + 1 > gap * .75f
                || head.maxY() - head.minY() + 1 > gap * .65f
                || head.minY() < staff.top + gap * .32f
                || head.maxY() > staff.top + gap * 1.95f) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem != null
                && (stem[1] < staff.top - gap * .25f || stem[1] > staff.bottom + gap * .25f))
            return false;
        float firstBar = Float.POSITIVE_INFINITY;
        for (MeasureRegion measure : measures)
            if (staff.top >= measure.top() * height - gap
                    && staff.bottom <= measure.bottom() * height + gap)
                firstBar = Math.min(firstBar, measure.left() * width);
        if (head.centerX() < firstBar - gap * .7f || head.centerX() > firstBar + gap * 2.5f)
            return false;

        // A separate key glyph and clef establish the opening header before the numeric proof.
        boolean hasKey = false, hasClef = false;
        for (Component glyph : glyphs) {
            float distance = head.minX() - glyph.maxX();
            float span = glyph.maxY() - glyph.minY() + 1;
            if (distance < gap * .65f || glyph.centerY() < staff.top - gap
                    || glyph.centerY() > staff.bottom + gap) continue;
            if (distance <= gap * 2.5f && span >= gap * 1.7f && span <= gap * 3.8f)
                hasKey = true;
            if (distance <= gap * 5.25f && span >= gap * 4.5f
                    && glyph.maxX() - glyph.minX() + 1 >= gap * 1.1f)
                hasClef = true;
        }
        if (!hasKey || !hasClef) return false;
        int firstLine = Math.round(staff.top), lastLine = Math.round(staff.bottom);
        for (int column = Math.round(head.centerX() + gap * .23f);
                column <= Math.min(width - 1, Math.round(head.centerX() + gap * .85f));
                column++)
            if (StaffMeterCounterInk.twoOverFourCounters(
                    gray, width, height, column, firstLine, lastLine, gap)) return true;
        return false;
    }

    /**
     * A tiny semantic head can cover one corner of a stacked opening meter. Compare both complete
     * printed numerals away from staff rules, and only demote fragments in the first measure of a
     * system.
     */
    // A shaft through the middle of two rising strokes can acquire a solid
    // notehead mask. Recover the strokes only above an independently split dyad.
    static Map<Component,Integer> crossedDyadStrokes(List<Component> masks,
            Map<Component, List<Component>> splits, byte[] labels, byte[] gray, byte[] raw,
            int width, int height) {
        var owners = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        if (gray == null || raw == null || gray.length != (long) width * height
                || raw.length != gray.length || masks.size() > 4096) return new IdentityHashMap<>();
        var rejected = new ArrayList<Component>();
        for (Component mark : masks) {
            int mw = mark.maxX() - mark.minX() + 1, mh = mark.maxY() - mark.minY() + 1;
            if (mw < 10 || mw > 64 || mh < mw || mh > mw * 1.75f
                    || mark.area() < mw * mh * .32f || mark.area() > mw * mh * .74f) continue;
            List<Component> match = null;
            for (Component base : masks) {
                int w = base.maxX() - base.minX() + 1;
                float dx = mark.centerX() - base.centerX();
                if (w < 10 || w > 64 || dx < .28f * w || dx > .91f * w
                        || mw < w * .65f || mw > w * 1.35f || mh < w * .9f || mh > w * 1.65f
                        || base.minY() - mark.maxY() < .21f * w || base.minY() - mark.maxY() > w
                        || base.maxY() - base.minY() + 1 < w * 1.18f || base.maxY() - base.minY() + 1 > w * 2.2f) continue;
                var parts = splits.get(base);
                if (parts == null || parts.size() != 2
                        || Math.abs(parts.get(0).centerX() - parts.get(1).centerX()) > w * .28f
                        || !pairedStemCuts(labels, gray, raw, width, height, base.maxX(), base.minY(),
                                w, mark.minY(), mark.maxY())) continue;
                if (match != null) { match = null; break; }
                match = parts;
            }
            if (match != null) {
                owners.addAll(match);
                rejected.add(mark);
            }
        }
        // A rule through both slashes can leave only their right tips labelled
        // as two separate heads. Never infer a pair from a lone tiny fragment.
        for (Component base : masks) {
            int w = base.maxX() - base.minX() + 1;
            if (w < 10 || w > 64 || base.maxY() - base.minY() + 1 < w * 1.18f
                    || base.maxY() - base.minY() + 1 > w * 2.2f) continue;
            var parts = splits.get(base);
            if (parts == null || parts.size() != 2 || owners.contains(parts.get(0))
                    || Math.abs(parts.get(0).centerX() - parts.get(1).centerX()) > w * .28f) continue;
            Component upper = null, lower = null;
            for (Component tip : masks) {
                if (tip.maxY() >= base.minY() || tip.minY() < base.minY() - w * 2.3f
                        || Math.abs(tip.centerX() - base.maxX()) > w * .28f) continue;
                if (upper == null) upper = tip;
                else if (lower == null) {
                    lower = tip;
                    if (upper.minY() > lower.minY()) { lower = upper; upper = tip; }
                } else { upper = null; break; }
            }
            if (lower == null && (upper == null || upper.maxX() - upper.minX() + 1 <= .85f*w
                    && upper.maxY() - upper.minY() + 1 <= 1.2f*w
                    && base.minY() - upper.maxY() >= .21f*w && base.minY() - upper.maxY() <= w
                    && !rejected.contains(upper))
                    && dottedDyadCuts(gray, raw, width, height, base.maxX(), base.minY(), base.maxY(), w)) {
                if (upper != null) rejected.add(upper);
                owners.addAll(parts);
                continue;
            }
            if (upper == null || !rightCutTip(upper, w) || base.minY() - upper.maxY() < .21f * w) continue;
            int bottom = lower == null ? upper.maxY() : lower.maxY();
            if (lower == null) {
                if (upper.maxY() - upper.minY() + 1 < w || upper.maxX() - upper.minX() + 1 < .43f * w) continue;
            } else if (!rightCutTip(lower, w) || upper.maxY() >= lower.minY() || lower.minY() - upper.maxY() > w * .33f
                    || Math.abs(upper.centerX() - lower.centerX()) > .22f * w) continue;
            if (base.minY() - bottom < .21f * w || base.minY() - bottom > .85f * w
                    || bottom - upper.minY() + 1 < .95f * w || bottom - upper.minY() + 1 > 1.5f * w
                    || !pairedStemCuts(labels, gray, raw, width, height, base.maxX(), base.minY(),
                            w, upper.minY(), bottom)) continue;
            if (rejected.contains(upper) || lower != null && rejected.contains(lower)) continue;
            rejected.add(upper);
            if (lower != null) rejected.add(lower);
            owners.addAll(parts);
        }
        var directions = new IdentityHashMap<Component,Integer>();
        for (var owner : owners) directions.put(owner,1);
        downstemCuts(masks,rejected,directions,gray,raw,width,height);
        masks.removeAll(rejected);
        return directions;
    }

    // Four repeated articulation dots can distinguish two diagonal cuts on
    // a downstem from a second head. The dots alone never remove a head.
    private static void downstemCuts(List<Component> masks, List<Component> rejected,
            Map<Component,Integer> owners, byte[] gray, byte[] raw, int width, int height) {
        if (raw == gray) return;
        for (var mark : masks) {
            int mw = mark.maxX()-mark.minX()+1, mh = mark.maxY()-mark.minY()+1;
            if (mw < 8 || mw > 48 || mh < mw || mh > 2*mw
                    || mark.area() < .34f*mw*mh || mark.area() > .78f*mw*mh || rejected.contains(mark)) continue;
            Component owner = null;
            for (var head : masks) {
                int w = head.maxX()-head.minX()+1, h = head.maxY()-head.minY()+1;
                if (w < 11 || w > 48 || h < .58f*w || h > 1.02f*w
                        || head.area() < .5f*w*h || mw < .60f*w || mw > 1.10f*w
                        || mh < .90f*w || mh > 1.48f*w
                        || mark.minY()-head.maxY() < .25f*w || mark.minY()-head.maxY() > w
                        || Math.abs(mark.centerX()-head.minX()) > .25f*w
                        || !dottedStemCuts(gray,raw,width,height,Math.round(head.centerX()),
                                Math.round(head.centerY()),head.minX(),w,mark.maxY())) continue;
                if (owner != null) { owner = null; break; }
                owner = head;
            }
            if (owner == null || owners.containsKey(owner) || rejected.contains(owner)) continue;
            owners.put(owner,-1);
            rejected.add(mark);
        }
    }

    static boolean dottedStemCuts(byte[] gray, byte[] raw, int width, int height,
            int cx, int cy, int left, int w, int bottom) {
        if (gray == null || raw == null || gray == raw || gray.length != (long) width*height
                || raw.length != gray.length || w < 11 || w > 48 || cx < 2*w || cx >= width-2*w
                || left < cx-w || left > cx || cy < 2*w || bottom >= height-w
                || bottom-cy < 1.75f*w || bottom-cy > 2.45f*w) return false;
        if (!fourDots(gray,width,cx,cy,w) || !fourDots(raw,width,cx,cy,w)) return false;
        int end = bottom+Math.round(.30f*w);
        for (int x=left-1; x<=left+Math.round(.16f*w); x++) {
            int dark=0;
            for (int y=cy; y<=end; y++) {
                int i=y*width+x;
                if ((gray[i]&255)<145 && (raw[i]&255)<145) dark++;
            }
            if (dark < (end-cy+1)*.90f) continue;
            for (int i=0; i<=2; i++) {
                int mid=bottom-Math.round((.63f+.07f*i)*w);
                int top=mid-(bottom-mid)+1;
                if (top < cy+.48f*w) continue;
                boolean first=false, second=false;
                for (int wing=Math.round(.23f*w);wing<=Math.round(.39f*w);wing++) {
                    first |= risingStemCut(gray,raw,width,x,wing,top,mid);
                    second |= risingStemCut(gray,raw,width,x,wing,mid+1,bottom)
                            || risingStemCut(gray,raw,width,x-1,wing,mid+1,bottom);
                }
                if (first && second) return true;
            }
        }
        return false;
    }

    private static boolean fourDots(byte[] a, int width, int x, int y, int w) {
        return dotRows(a, width, x, y-Math.round(1.36f*w), y-Math.round(.78f*w), w, 0);
    }

    // Repeated articulation dots provide an independent check when just one
    // fragment of a pair of measured strokes survives the mask.
    static boolean dottedDyadCuts(byte[] gray, byte[] raw, int width, int height,
            int right, int top, int bottom, int w) {
        if (w < 11 || w > 48 || top < 3*w || bottom + 2*w >= height || right < 2*w
                || right + w >= width || raw == gray || !RasterEvidence.sameRaster(gray, raw)
                || gray.length != (long)width*height) return false;
        int cx = right - w/2;
        if (!dotRows(gray, width, cx, bottom + Math.round(.32f*w), bottom+w, w, 0)
                && !dotRows(gray, width, cx, bottom + Math.round(.32f*w), bottom+w, w, .18f)
                && !dotRows(gray, width, cx, bottom + Math.round(.32f*w), bottom+w, w, -.18f)) return false;
        for (int x = right - Math.round(.32f*w); x <= right+1; x++) {
            for (int shift = -Math.round(.2f*w); shift <= Math.round(.2f*w); shift++) {
                int run = Math.round(1.55f*w), dark = 0;
                for (int d = 1; d <= run; d++) {
                    int i = (top-d)*width + x + Math.round(shift*d/(float)run);
                    if ((gray[i]&255)<145 && (raw[i]&255)<145) dark++;
                }
                if (dark < .92f*run) continue;
                for (int band=Math.round(.53f*w); band<=Math.round(.73f*w); band++) {
                    for (int mid=top-Math.round(1.11f*w);mid<=top-Math.round(.74f*w);mid++) {
                        for (int wing=Math.round(.25f*w);wing<=Math.round(.4f*w);wing++) {
                            if (risingStemCut(gray,raw,width,x+Math.round(shift*.8f),wing,mid-band+1,mid)
                                    && risingStemCut(gray,raw,width,x+Math.round(shift*.4f),wing,mid+1,mid+band))
                                return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    static boolean dotRows(byte[] a, int width, int x, int first, int last, int w, float slope) {
        int rows=0;
        for (int row=first; row<=last; row++) {
            int run=0, count=0;
            float previous=0, pitch=0, start=0;
            for (int col=x-w; col<=x+Math.round(1.18f*w); col++) {
                if ((a[(row+Math.round((col-x)*slope))*width+col]&255) < 145) { run++; continue; }
                if (run==0) continue;
                if (run < .11f*w || run > .38f*w) { count=-1; break; }
                float center=col-(run+1)*.5f;
                float delta=center-previous;
                if (count>0 && (delta < .32f*w || delta > .58f*w
                        || count>1 && Math.abs(delta-pitch)>.14f*w)) { count=-1; break; }
                if (count==0) start=center;
                count++; pitch=delta; previous=center; run=0;
            }
            if (count==4 && run==0 && Math.abs(.5f*(start+previous)-x)<.32f*w) {
                if (++rows>=2) return true;
            } else rows=0;
        }
        return false;
    }

    private static boolean rightCutTip(Component tip, int w) {
        int width = tip.maxX() - tip.minX() + 1, height = tip.maxY() - tip.minY() + 1;
        return width >= .25f * w && width <= .6f * w && height >= .25f * w
                && tip.area() >= width * height * .38f;
    }

    static boolean pairedStemCuts(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            int right, int headTop, int w, int top, int bottom) {
        int first = top - Math.round(w * .38f);
        if (w < 10 || w > 64 || first < 0 || headTop >= height || right < w * 2
                || right + w >= width || top >= bottom || bottom >= headTop - 1) return false;
        int drift = Math.min(3, Math.round(.2f * w));
        for (int stem = right - Math.round(w * .24f); stem <= right + 1; stem++) {
            for (int shift = -drift; shift <= drift; shift++) {
                int dark = 0, shaft = 0, crown = 0;
                for (int y = first; y < headTop; y++) {
                    int i = y * width + stem + Math.round(shift * (headTop - y) / (float) (headTop - first));
                    if ((gray[i] & 255) < 135 && (raw[i] & 255) < 135) dark++;
                    if (y < top && labels[i] == OmrMeasurePostProcessor.SYMBOL) crown++;
                    if (y > bottom && (labels[i] == OmrMeasurePostProcessor.STEM_OR_REST
                            || labels[i] == OmrMeasurePostProcessor.SYMBOL)) shaft++;
                }
                if (dark < (headTop - first) * .94f || shaft < (headTop - bottom - 1) * .55f
                        || crown < (top - first) * .5f) continue;
                // A rule may hide the leading edge of the upper cut from the mask.
                for (int skip = 0; skip <= 1; skip++) {
                    int start = top - skip * Math.round(w * .17f);
                    int mid = (start + bottom) / 2;
                    for (int side = Math.round(.28f * w); side <= Math.round(.42f * w); side++) {
                        if (risingStemCut(gray, raw, width, stem + Math.round(shift * .72f), side, start, mid)
                                && risingStemCut(gray, raw, width, stem + Math.round(shift * .28f),
                                        side, mid + 1, bottom)) return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean risingStemCut(byte[] gray, byte[] raw, int width, int stem, int side,
            int first, int last) {
        int upper = 0, lower = 0, mid = (first + last) / 2;
        for (int y = first; y <= last; y++) {
            int center = y * width + stem;
            int dark = y <= mid ? center + side : center - side;
            int light = 2 * center - dark;
            int hits = 0;
            for (int x = -1; x <= 1; x++)
                if ((gray[dark + x] & 255) < 123 && (raw[dark + x] & 255) < 123
                        && (gray[light + x] & 255) - (gray[dark + x] & 255) >= 40
                        && (raw[light + x] & 255) - (raw[dark + x] & 255) >= 32) hits++;
            if (hits >= 2) {
                if (y <= mid) upper++;
                else lower++;
            }
        }
        int needed = Math.max(2, Math.round((last - first + 1) * .14f));
        return upper >= needed && lower >= needed;
    }

    static boolean isStackedOpeningMeterFragment(
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<MeasureRegion> measures,
            List<Component> headerGlyphs) {
        if (gray == null) return false;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.gap;
        float phase = (head.centerY() - staff.top) / gap;
        // A lower-staff denominator can be labelled as one tall head. Its
        // complete repeated digit must be visible above the shared middle rule.
        boolean denominator = staff.count == 2 && staff.index == 1
                && phase >= 2.75f && phase <= 3.4f
                && head.area() <= gap * gap * .75f
                && head.maxX() - head.minX() + 1 <= gap * .85f
                && head.maxY() - head.minY() + 1 >= gap * 1.05f
                && head.maxY() - head.minY() + 1 <= gap * 1.4f;
        if (!denominator && (head.area() > gap * gap * .5f
                || head.maxX() - head.minX() + 1 > gap * .85f
                || head.maxY() - head.minY() + 1 > gap
                || head.centerY() < staff.top + gap * .9f
                || head.centerY() > staff.top + gap * 2.2f)) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        // A numeral's vertical stroke stays inside the staff; an independent
        // note stem extending above or below it still protects the note.
        if (stem != null
                && (stem[1] < staff.top - gap * .25f || stem[1] > staff.bottom + gap * .25f))
            return false;
        boolean opening = false;
        boolean nearLeft = false;
        for (MeasureRegion measure : measures)
            if (head.centerY() >= measure.top() * height - gap
                    && head.centerY() <= measure.bottom() * height + gap
                    && head.centerX() >= measure.left() * width - gap * .5f
                    && head.centerX() <= measure.left() * width + gap * 4.25f) {
                boolean earlier = false;
                for (MeasureRegion other : measures)
                    if (other.left() < measure.left()
                            && Math.abs(other.top() - measure.top()) * height < gap * 2)
                        earlier = true;
                if (!earlier) {
                    opening = true;
                    nearLeft = head.centerX() <= measure.left() * width + gap * 2.6f;
                    break;
                }
            }
        if (!opening || denominator && !nearLeft) return false;
        boolean compact = nearLeft
                && head.area() <= gap * gap * .3f
                && head.maxX() - head.minX() + 1 <= gap * .65f
                && head.maxY() - head.minY() + 1 <= gap * .85f;
        // A larger corner can occur farther into a header after key-signature ink.
        // In that case require both complete, densely printed matching digits.
        if (!compact && headerGlyphs.stream().noneMatch(glyph ->
                head.minX() - glyph.maxX() >= gap * .9f
                        && head.minX() - glyph.maxX() <= gap * 6
                        && glyph.maxY() - glyph.minY() >= gap * 1.8f
                        && glyph.area() >= gap * gap * .4f
                        && glyph.centerY() >= staff.top - gap
                        && glyph.centerY() <= staff.bottom + gap)) return false;
        float proofTop = staff.top;
        float proofGap = gap;
        if (denominator) {
            var local = PrintedDirectionStaff.printedRules(gray, width, height,
                    head.centerX(), staff.bottom, gap);
            if (local == null || Math.abs(local[1] - gap) > gap * .12f) return false;
            proofTop = local[0] - 4 * local[1];
            proofGap = local[1];
        }
        int left = Math.max(0, Math.round(head.minX() - proofGap * 1.2f));
        int right = Math.min(width - 1, Math.round(head.maxX() + proofGap * .45f));
        int top = Math.max(0, Math.round(compact ? head.centerY() - proofGap * 1.45f : proofTop));
        int bottom = Math.min(height - 1, Math.round(
                compact ? head.centerY() + proofGap * .4f : proofTop + proofGap * 2) - (compact ? 0 : 1));
        if (right - left < proofGap * 1.1f || bottom - top < proofGap * 1.5f) return false;
        for (int shift = Math.round(proofGap * (compact ? 2.05f : 1.9f));
                shift <= Math.round(proofGap * (compact ? 2.4f : 2.15f)); shift++) {
            if (bottom + shift >= height || bottom + shift > staff.bottom + proofGap * .4f) continue;
            int overlap = 0,
                    union = 0,
                    upper = 0,
                    lower = 0,
                    minX = width,
                    maxX = -1,
                    minY = height,
                    maxY = -1;
            for (int y = top; y <= bottom; y++) {
                if (!offHeaderStaffLine(y, proofTop, proofGap)
                        || !offHeaderStaffLine(y + shift, proofTop, proofGap)) continue;
                for (int x = left; x <= right; x++) {
                    boolean a = (gray[y * width + x] & 255) < 155;
                    boolean b = (gray[(y + shift) * width + x] & 255) < 155;
                    if (a) {
                        upper++;
                        minX = Math.min(minX, x);
                        maxX = Math.max(maxX, x);
                        minY = Math.min(minY, y);
                        maxY = Math.max(maxY, y);
                    }
                    if (b) lower++;
                    if (a || b) union++;
                    if (a && b) overlap++;
                }
            }
            float density = proofGap * proofGap * (compact ? .55f : .75f);
            if (upper > density
                    && lower > density
                    && maxX - minX > proofGap * (compact ? 1.1f : 1.35f)
                    && maxY - minY > proofGap * (compact ? 1.2f : 1.4f)
                    && overlap > union * (denominator ? .88f : compact ? .77f : .8f)) return true;
        }
        return false;
    }

    static boolean matchingTallOpeningFours(
            byte[] gray, int width, int height, Component upper, Component lower, Staff staff) {
        float gap = staff.gap;
        int center = Math.round((upper.centerX() + lower.centerX()) * .5f);
        int left = center - Math.round(gap * 2.35f), right = center + Math.round(gap * .66f);
        int top = Math.round(staff.top - gap * 2.15f), bottom = Math.round(staff.top + gap);
        int shift = Math.round(lower.centerY() - upper.centerY());
        if (left < 0 || right >= width || top < 0 || bottom + shift >= height) return false;
        int overlap = 0, union = 0, crossbars = 0, shaftRows = 0;
        int upperArm = 0, lowerArm = 0;
        for (int y = top; y <= bottom; y++) {
            if (!offHeaderStaffLine(y, staff.top, gap)
                    || !offHeaderStaffLine(y + shift, staff.top, gap)) continue;
            int run = 0, longest = 0, common = 0, first = right + 1, last = -1;
            for (int x = left; x <= right; x++) {
                boolean a = (gray[y * width + x] & 255) < 155;
                boolean b = (gray[(y + shift) * width + x] & 255) < 155;
                if (a || b) union++;
                if (a && b) {
                    overlap++;
                    common++;
                    first = Math.min(first, x);
                    last = x;
                    longest = Math.max(longest, ++run);
                } else run = 0;
            }
            float phase = (y - staff.top) / gap;
            if (phase < -.95f && phase > -1.7f && common > gap * .15f
                    && first >= center - gap * 1.65f && last < center - gap * .60f) upperArm++;
            if (phase >= -.95f && phase < -.25f && common > gap * .30f
                    && first < center - gap * 1.65f && last >= center - gap * .65f) lowerArm++;
            if (phase > .12f && phase < .48f && longest >= gap * 1.7f) crossbars++;
            if (phase > .48f && common >= gap * .12f && common <= gap * .5f
                    && first >= center - gap * .62f && last < center + gap * .36f) shaftRows++;
        }
        return upperArm >= 2 && lowerArm >= 2 && crossbars >= 2 && shaftRows >= 2
                && overlap >= gap * gap * 1.15f && overlap >= union * .78f;
    }

    static boolean isHeaderMeterDigit(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Staff> staffs,
            List<Component> glyphs) {
        if (gray == null) return false;
        Staff staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null) return false;
        float gap = staff.gap;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        // Establish a real oval stack before a repeated-shape meter heuristic:
        // two identical filled heads are not repeated numerals.
        List<Component> chord = stem == null ? List.of() : StackedHeadSplitting.splitRegularStack(labels, width, head, staff);
        if (stem != null
                && chord.size() >= 2
                && chord.stream()
                        .allMatch(
                                part ->
                                        FilledHeadContours.printedOpenOval(labels, gray, width, height, part, gap)
                                                || FilledHeadContours.printedFilledOval(gray, width, part, gap)))
            return false;
        if (isRepeatedMeterFragment(labels, gray, width, height, head, staff, stem)) return true;
        if (head.centerY() < staff.top + gap * 2.2f
                || head.centerY() > staff.bottom + gap * .2f
                || head.maxX() - head.minX() > gap * 2.2f
                || head.maxY() - head.minY() < gap * 1.5f
                || head.maxY() - head.minY() > gap * 2.6f) return false;
        // The upper numeral can supply a vertical stroke inside the stave.
        // A stem extending beyond that numeral band still protects a real note.
        if (stem != null
                && (stem[1] < staff.top - gap * .25f || stem[1] > staff.bottom + gap * .25f))
            return false;
        boolean header = false;
        for (Component glyph : glyphs)
            if (glyph.maxX() < head.minX()
                    && head.minX() - glyph.maxX() < gap * 7
                    && glyph.maxY() - glyph.minY() > gap * 4.5f
                    && glyph.maxX() - glyph.minX() > gap * 1.1f
                    && glyph.centerY() > staff.top - gap
                    && glyph.centerY() < staff.bottom + gap) header = true;
        if (!header) return false;
        int left = Math.max(0, Math.round(head.minX() - gap * .55f)),
                right = Math.min(width - 1, Math.round(head.maxX() + gap * .25f));
        int top = Math.max(0, Math.round(staff.top));
        int bottom =
                Math.min(head.minY() - 1, Math.min(height - 1, Math.round(staff.top + gap * 1.85f)));
        int ink = 0, heads = 0, minY = height, maxY = -1;
        float lineMargin = Math.max(1, gap * .15f);
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            float phase = (y - staff.top) / gap;
            boolean offRule = !(Math.abs(phase - Math.round(phase)) * gap <= lineMargin);
            for (int x = left; x <= right; x++) {
                if (labels[row + x] == OmrMeasurePostProcessor.NOTEHEAD) heads++;
                if (offRule && (gray[row + x] & 255) <= 155) {
                    ink++;
                    minY = Math.min(minY, y);
                    maxY = y;
                }
            }
        }
        // Another genuine note above this head is a chord, not a stacked numeral pair.
        return heads < gap * gap * .15f && ink > gap * 3 && maxY - minY > gap * 1.1f;
    }
}
