// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;

final class RestTailOwnership {
    private RestTailOwnership() {}

    /** A locally proved original rest and its closing rule own their contours before timing. */
    static List<ScoreRestEvent> ownClosedStaffRestTails(List<DetectedNote> joined,
            List<Component> heads, List<Staff> staffs, List<MeasureRegion> measures, byte[] labels,
            byte[] source, byte[] prepared, int width, int height) {
        if (source == null || source == prepared || prepared == null || source.length != prepared.length)
            return List.of();
        var used = new java.util.BitSet();
        var owned = new java.util.HashMap<Integer, StaffEndpointInk.ClosingRest>();
        var repairs = new ArrayList<ScoreRestEvent>();
        for (var note : joined) {
            int index = note.event().measureIndex();
            if (note.event().staffCount() != 1 || used.get(index)) continue;
            var bar = measures.get(index);
            if (index + 1 < measures.size() && measures.get(index + 1).left() > bar.left()) continue;
            float gap = note.staffGap();
            float right = bar.right() * width;
            if (note.head().centerX() < right - gap || note.head().centerX() > right + gap * .2f) continue;
            used.set(index);
            for (var staff : staffs) {
                if (staff.count != 1 || staff.top > note.head().centerY() || staff.bottom < note.head().centerY()) continue;
                float oldEdge = right - 2.5f * gap;
                var tracked = staff.pitchTrack == null ? null : staff.pitchTrack.at(oldEdge);
                float bottom = tracked == null ? staff.pitchBottom + staff.pitchSlope * (oldEdge - width * .5f) : tracked[0];
                float localGap = tracked == null ? gap : tracked[1];
                var rest = StaffEndpointInk.closingRest(source, prepared, width, height,
                        Math.round(oldEdge), bottom, localGap);
                if (rest == null || rest.cap().edge() < right || rest.cap().edge() - right > gap
                        || !rest.owns(note.head().centerX(), note.head().centerY())) continue;
                owned.put(index, rest);
                repairs.add(new ScoreRestEvent(index, (rest.x() / width - bar.left()) / (bar.right() - bar.left()),
                        rest.y() / height, rest.height() / height, 0, 1, .5));
                break;
            }
        }
        if (!owned.isEmpty()) joined.removeIf(candidate -> {
            var rest = owned.get(candidate.event().measureIndex());
            if (rest == null || candidate.event().staffCount() != 1
                    || !rest.owns(candidate.head().centerX(), candidate.head().centerY())) return false;
            heads.remove(candidate.head());
            return true;
        });
        ownDisplacedRestPairs(joined, heads, staffs, measures, labels, prepared, source, width, height, repairs);
        ownVerifiedContinuationQuarterRests(joined, heads, staffs, measures,
                source, prepared, width, height, repairs);
        return repairs;
    }

    static boolean displacedRestBar(SelectedMeasureOrigins.PhysicalMember row, MeasureRegion bar,
            float x, float y, int w, int h) {
        if (row == null || row.verifiedSuffix == null || row.track == null
                || x >= row.continuationStart || !row.resolvedRegions.containsKey(bar)) return false;
        var phase = row.verifiedSuffix.at(x);
        if (phase == null) return false;
        float gap = phase[1], left = bar.left() * w, right = bar.right() * w;
        return phase[0] - y >= .75f * gap && phase[0] - y <= 1.5f * gap
                && x - left >= 4 * gap && right - x >= gap && right - x <= 2.5f * gap
                && y >= bar.top() * h && y <= bar.bottom() * h
                && row.verifiedSuffix.at(left) != null && row.verifiedSuffix.at(right) != null;
    }

    // A nominal tangent can send the lower turn of a quarter rest to the row
    // above. Require both literal rest contours on a single measured owner.
    private static void ownDisplacedRestPairs(List<DetectedNote> joined, List<Component> heads,
            List<Staff> staffs, List<MeasureRegion> measures, byte[] labels, byte[] prepared, byte[] source,
            int w, int h, List<ScoreRestEvent> repairs) {
        if (staffs.stream().noneMatch(s -> s.provedContinuation != null && s.verifiedSuffix != null)) return;
        for (var it = joined.iterator(); it.hasNext();) {
            var candidate = it.next();
            var n = candidate.event();
            var from = measures.get(n.measureIndex());
            var head = candidate.head();
            float x = head.centerX(), y = head.centerY();
            if (n.staffCount() != 1 || n.staffStep() > -4 || n.beamCount() != 1 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.augmentationDots() != 0 || n.articulations() != 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || y < from.bottom() * h + 2 * candidate.staffGap()) continue;
            List<ScoreRestEvent> claim = null;
            boolean ambiguous = false;
            for (var staff : staffs) {
                var row = staff.provedContinuation;
                if (staff.count != 1 || row == null || row.verifiedSuffix == null) continue;
                for (var bar : row.resolvedRegions.keySet()) {
                    if (!displacedRestBar(row, bar, x, y, w, h)) continue;
                    var phase = row.verifiedSuffix.at(x);
                    float gap = phase[1], left = bar.left() * w, right = bar.right() * w;
                    int index = measures.indexOf(bar);
                    if (index <= n.measureIndex() || measures.get(index) != bar) continue;
                    if (claim != null) { ambiguous = true; break; }
                    var notes = joined.stream().map(e -> e.event()).filter(e -> e.measureIndex() == index).toList();
                    if (notes.isEmpty() || notes.stream().anyMatch(e -> e.positionInMeasure() > .35f)) continue;
                    float slope = (row.track.at(x + gap)[0] - row.track.at(x - gap)[0]) / (2 * gap);
                    var fit = FloatingTremoloPairs.projectedQuarterFrame(labels, prepared, source, w, h,
                            Math.round(x), phase[0], gap, slope);
                    if (fit == null || !continuationQuarterContour(prepared, w, h, row, x, gap)
                            || !continuationQuarterContour(source, w, h, row, x, gap)) continue;
                    var pair = new ArrayList<ScoreRestEvent>();
                    FloatingTremoloPairs.addPrintedTailRests(pair, prepared, source, w, h, staff, row, bar, index, notes);
                    if (pair.size() != 1 || x - left - pair.get(0).positionInMeasure() * (right - left) < 1.5f * gap)
                        continue;
                    pair.add(new ScoreRestEvent(index, (x - left) / (right - left), fit[0] / h, 3 * fit[1] / h, 0, 1, 1));
                    claim = pair;
                }
            }
            if (claim != null && !ambiguous) {
                repairs.addAll(claim);
                heads.remove(head);
                it.remove();
            }
        }
    }

    /** Resolve a split-ink note/rest conflict with the entire printed contour. */
    private static void ownVerifiedContinuationQuarterRests(List<DetectedNote> joined,
            List<Component> heads, List<Staff> staffs, List<MeasureRegion> measures,
            byte[] source, byte[] prepared, int width, int height, List<ScoreRestEvent> repairs) {
        if (staffs.stream().noneMatch(staff -> staff.verifiedSuffix != null)) return;
        for (var it = joined.iterator(); it.hasNext();) {
            var note = it.next();
            var event = note.event();
            var head = note.head();
            if (event.staffCount() != 1 || event.beamCount() < 2
                    || event.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || event.tiedFromPrevious() || event.boundaryTies() != 0) continue;
            var bar = measures.get(event.measureIndex());
            var staff = StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY());
            var frame = staff == null ? null : staff.provedContinuation;
            if (frame == null || frame.verifiedSuffix == null || !frame.resolvedRegions.containsKey(bar))
                continue;
            var local = frame.verifiedSuffix.at(head.centerX());
            if (local == null) continue;
            float gap = local[1], y = (local[0] - head.centerY()) / gap;
            if (gap < 9 || gap > 25 || y < .8f || y > 1.55f || head.area() > gap * gap * .70f
                    || head.maxX() - head.minX() + 1 > gap * 1.35f
                    || head.centerX() - bar.left() * width < gap * 1.25f
                    || bar.right() * width - head.centerX() < gap * 1.25f) continue;
            if (FilledHeadContours.printedFilledOval(source, width, head, gap) && FilledHeadContours.printedFilledOval(prepared, width, head, gap))
                continue;
            if (joined.stream().anyMatch(other -> other != note
                    && other.event().measureIndex() == event.measureIndex()
                    && Math.abs(other.head().centerX() - head.centerX()) <= gap * 1.2f)) continue;
            int[] rawStem = StemAttachmentEvidence.attachedRawStem(source, width, height, head, gap);
            int[] preparedStem = StemAttachmentEvidence.attachedRawStem(prepared, width, height, head, gap);
            if (rawStem != null && preparedStem != null && rawStem[2] == preparedStem[2]
                    && Math.abs(rawStem[0] - preparedStem[0]) <= gap * .26f) continue;
            if (!continuationQuarterContour(source, width, height, frame, head.centerX(), gap)
                    || !continuationQuarterContour(prepared, width, height, frame, head.centerX(), gap)) continue;
            float middle = local[0] - gap * 2.05f;
            repairs.add(new ScoreRestEvent(event.measureIndex(), event.positionInMeasure(), middle / height,
                    gap * 2.95f / height, staff.index, staff.count, 1));
            it.remove();
            heads.remove(head);
        }
    }

    /** The complete quarter rest has an upper tip, two broad turns and a narrower hooked foot. */
    private static boolean continuationQuarterContour(byte[] plane, int width, int height,
            SelectedMeasureOrigins.PhysicalMember frame, float center, float gap) {
        int[][] bands = {{4, 9}, {15, 22}, {26, 31}, {32, 34}, {39, 44}};
        int[] rows = new int[5], widest = new int[5];
        float[] centers = new float[5];
        for (int b = 0; b < bands.length; b++) {
            for (int p = bands[b][0]; p <= bands[b][1]; p++) {
                int tones = 0;
                for (int dx = 17; dx <= 23; dx++) {
                    int left = continuationRestTone(plane, width, height, frame, center, gap, -dx, p);
                    int right = continuationRestTone(plane, width, height, frame, center, gap, dx, p);
                    if (left < 0 || right < 0) return false;
                    tones += left + right;
                }
                int cutoff = Math.min(156, tones / 14 - 31);
                int ink = 0, sum = 0;
                for (int dx = -12; dx <= 12; dx++) {
                    int tone = continuationRestTone(plane, width, height, frame, center, gap, dx, p);
                    if (tone < 0) return false;
                    if (tone < cutoff) {
                        ink++;
                        sum += dx;
                    }
                }
                if (ink < 2) continue;
                widest[b] = Math.max(widest[b], ink);
                centers[b] += (float) sum / ink;
                rows[b]++;
            }
            if (rows[b] < 2) return false;
            centers[b] /= rows[b];
        }
        return widest[0] <= 7 && widest[1] >= Math.max(7, widest[0] + 2)
                && widest[3] >= 9 && widest[4] <= Math.min(7, widest[3] - 3)
                && centers[1] - centers[4] >= 3 && centers[1] - centers[3] >= 1.4f;
    }

    private static int continuationRestTone(byte[] plane, int width, int height,
            SelectedMeasureOrigins.PhysicalMember frame, float center, float gap, int dx, int phase) {
        float x = center + dx * gap / 12;
        var part = frame.track.at(x);
        float y = part[0] + (phase / 12f - 4) * part[1];
        int column = (int) x, row = (int) y;
        if (column < 0 || row < 0 || column + 1 >= width || row + 1 >= height) return -1;
        float a = x - column, b = y - row;
        int i = row * width + column;
        return Math.round((1 - b) * ((1 - a) * (plane[i] & 255) + a * (plane[i + 1] & 255))
                + b * ((1 - a) * (plane[i + width] & 255) + a * (plane[i + width + 1] & 255)));
    }

    static ExactComponentMembers.Collector tremoloMemberCollector(
            byte[] gray, byte[] labels, int width, int height) {
        long planeBytes = labels == null ? 0 : labels.length;
        return new ExactComponentMembers.Collector(
                gray,
                labels,
                width,
                height,
                ComponentExtraction.componentAuthenticationBudget(planeBytes),
                ComponentExtraction.componentMembershipBudget());
    }

    static List<Integer> tremoloExactFootprint(
            ExactComponentMembers.Collector collector,
            Object exactHead,
            int measure,
            int staff,
            ExactComponentMembers.Budget budget) {
        if (!(exactHead instanceof Component component)) return List.of();
        ExactComponentMembers.AcceptedProbeHead token =
                collector.acceptedProbeHead(component, measure, staff);
        if (token == null
                || token.stats().area() <= 0
                || token.stats().area() > 4096
                || !budget.take(2L * token.stats().area(), 40L * token.stats().area() + 256))
            return List.of();
        int[] pixels = token.pixels(budget);
        if (pixels == null || pixels.length != token.stats().area()) return List.of();
        List<Integer> copy = new ArrayList<>(pixels.length);
        for (int pixel : pixels) copy.add(pixel);
        return List.copyOf(copy);
    }
}
