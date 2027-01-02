// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;

final class RestPlacement {
    private RestPlacement() {}

    /**
     * Pixel-derived temporary ownership notes; leaves original events and legacy inference
     * unchanged.
     */
    static List<ScoreRestEvent> detectOwnedRests(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, List<MeasureRegion> measures, List<Staff> staffs,
            List<SixteenthRestDetector.Staff> restStaffs, List<ScoreNoteEvent> notes,
            List<DetectedNote> joined, IdentityHashMap<Component, RestFigureOrigins.HeadOrigin> origins) {
        var detected = SixteenthRestDetector.detect(prepared, width, height, measures, restStaffs,
                restOriginNotes(notes, joined, origins),
                rawWholeRestDirections(notes, joined, staffs, restStaffs, measures, labels, prepared, width, height));
        if (!sameRaster(source, prepared) || source == prepared) return detected;
        List<ScoreRestEvent> recovered = new ArrayList<>(detected.size());
        for (var rest : detected) {
            if (rest.durationBeats() == .125 && rest.kind() == ScoreRestEvent.Kind.LITERAL
                    && rest.measureIndex() >= 0 && rest.measureIndex() < measures.size()) {
                var bar = measures.get(rest.measureIndex());
                float edge = bar.right()*width;
                float x = edge-(1-rest.positionInMeasure())*(bar.right()-bar.left())*width;
                float y = rest.pageY()*height, span = rest.pageHeight()*height;
                if (SixteenthRestDetector.closingRuleStack(prepared,width,height,edge,x,y,span)
                        && SixteenthRestDetector.closingRuleStack(source,width,height,edge,x,y,span)) continue;
            }
            if (rest.kind() == ScoreRestEvent.Kind.LITERAL
                    && (rest.durationBeats() == 1 || rest.durationBeats() == .25 || rest.durationBeats() == .5)
                    && rest.staffCount() == 1 && rest.measureIndex() >= 0 && rest.measureIndex() < measures.size()) {
                var bar = measures.get(rest.measureIndex());
                float x = (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())) * width;
                float y = rest.pageY() * height;
                var staff = StaffHeadAssignment.nearestHeadStaff(staffs, y);
                if (staff != null && staff.count == 1) {
                    var frame = EnsembleKeySignatures.headerPrintedFrame(staff, x);
                    float span = rest.pageHeight() * height;
                    if (rest.durationBeats() == .5 && FlaggedRestContourEvidence.annotationEighth(
                            labels, prepared, source, width, height, x, y, span, frame.pitchBottom,
                            frame.gap, notes, bar, rest.measureIndex())) continue;
                    if (rest.durationBeats() != .5 && CaptionedRepeatEdge.ownsQuarterRest(prepared, source, width, height,
                            bar.left() * width, x, y, span, frame.gap)) continue;
                    if (rest.durationBeats() == 1 && RepeatBarlineNoteAliases.ownsWingRest(
                            prepared, source, width, height, bar.right() * width,
                            frame.pitchBottom - 2 * frame.pitchGap, frame.gap, x, y, span)) continue;
                }
            }
            recovered.add(RepeatedQuarterRestTurns.printedDuration(
                    rest, measures, restStaffs, prepared, source, width, height));
        }
        for (var staff : staffs) {
            addCurvedQuarters(recovered, staff, measures, width, height);
            var frame = staff.provedContinuation;
            if (staff.count != 1 || frame == null || frame.track == null) continue;
            for (int index = 0; index < measures.size(); index++) {
                var bar = measures.get(index);
                if (!frame.resolvedRegions.containsKey(bar) || bar.left() * width < frame.continuationStart
                        || bar.left() * width > frame.continuationEnd) continue;
                projectedOpeningQuarter(recovered, labels, prepared, source, width, height, frame.track,
                        bar, index, notes);
                if (frame.continuationSuffixOnly && frame.verifiedSuffix != null)
                    addPrintedTailRests(recovered, prepared, source, width, height, staff, frame, bar, index, notes);
            }
        }
        int count = recovered.size();
        StaffRestSilhouette.lowerEntrances(recovered, notes, measures, restStaffs,
                labels, prepared, source, width, height);
        if (count == recovered.size() && count == detected.size()) return recovered;
        recovered.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return recovered;
    }

    // The nominal staff can miss a strongly curled continuation by several
    // spaces. Anchor the rest on the same projected rules as the chord.
    private static void projectedOpeningQuarter(List<ScoreRestEvent> rests, byte[] labels,
            byte[] prepared, byte[] source, int width, int height, StaffPitchTrack track,
            MeasureRegion bar, int index, List<ScoreNoteEvent> notes) {
        float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
        var seed = track.at(left);
        if (seed == null || !(seed[1] >= 8 && seed[1] <= 24 && span >= 5 * seed[1])) return;
        int x = Math.round(left + 1.5f * seed[1]);
        float[] phase = track.at(x);
        float gap = phase[1];
        float slope = (track.at(x + gap)[0] - track.at(x - gap)[0]) / (2 * gap);
        if (!(Math.abs(slope) >= .16f && Math.abs(slope) <= .45f)) return;
        for (var r : rests)
            if (r.measureIndex() == index && r.positionInMeasure() * span < 3 * gap) return;
        float first = Float.MAX_VALUE;
        for (var n : notes)
            if (n.measureIndex() == index) first = Math.min(first, n.positionInMeasure() * span);
        if (!(first >= 3 * gap && first <= 5.5f * gap)) return;
        int attacks = 0;
        for (var n : notes) {
            if (n.measureIndex() != index || n.positionInMeasure() * span - first > .4f * gap) continue;
            if (n.staffCount() != 1 || n.staffIndex() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.leadingRestBeats() > 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tiedFromPrevious()) return;
            attacks++;
        }
        if (attacks < 2) return;
        float[] fit = projectedQuarterFrame(labels, prepared, source, width, height, x, phase[0], gap, slope);
        if (fit != null) rests.add(new ScoreRestEvent(index, (x - left) / span, fit[0] / height,
                3 * fit[1] / height, 0, 1, 1));
    }

    static float[] projectedQuarterFrame(byte[] labels, byte[] prepared, byte[] source, int w, int h,
            int x, float floor, float gap, float slope) {
        if (prepared == null || source == null || prepared == source || labels == null
                || labels.length != (long) w * h || prepared.length != labels.length || source.length != labels.length
                || !(gap >= 8 && gap <= 24 && x > 4 * gap && x + 4 * gap < w
                && floor > 7 * gap && floor + 3 * gap < h && Math.abs(slope) >= .16f && Math.abs(slope) <= .45f))
            return null;
        int radius = Math.round(.45f * gap);
        var a = StaffPitchTrack.localRulesWithSlope(labels, prepared, w, h, x, x - radius, x + radius, floor, gap, slope);
        var b = StaffPitchTrack.localRulesWithSlope(labels, source, w, h, x, x - radius, x + radius, floor, gap, slope);
        if (a == null || b == null || Math.abs(a[0] - b[0]) > .15f * gap
                || Math.abs(a[1] - b[1]) > .08f * gap || Math.abs(a[0] - floor) > .35f * gap
                || Math.abs(a[1] - gap) > .12f * gap) return null;
        float center = (a[0] + b[0]) * .5f - (a[1] + b[1]);
        float local = (a[1] + b[1]) * .5f;
        // Register the two exposures at twice the original sampling density.
        // In a camera view vertical strokes may remain upright even as the
        // staff tilts, or share some of its rotation.
        int r = (int) Math.ceil(5.4f * local), size = 2 * r + 1;
        byte[] flat = new byte[size * size], raw = new byte[flat.length];
        for (int pass = 0; pass < 2; pass++) {
            for (int j = -r; j <= r; j++)
                for (int i = -r; i <= r; i++) {
                    int sy = Math.round(center + .5f * (j + slope * i));
                    int sx = x + Math.round(.5f * (i - pass * slope * j / 3));
                    if (sx < 0 || sx >= w || sy < 0 || sy >= h) return null;
                    int target = (j + r) * size + i + r;
                    flat[target] = prepared[sy * w + sx];
                    raw[target] = source[sy * w + sx];
                }
            if (StaffHeadAssignment.printedQuarterTurn(flat, raw, size, size, r, r, 2 * local)) return new float[]{center, local};
        }
        return null;
    }

    static void addPrintedTailRests(List<ScoreRestEvent> rests, byte[] prepared, byte[] source,
            int width, int height, Staff staff, SelectedMeasureOrigins.PhysicalMember frame,
            MeasureRegion bar, int index, List<ScoreNoteEvent> notes) {
        float left = bar.left() * width, right = bar.right() * width;
        var middle = frame.verifiedSuffix.at((left + right) * .5f);
        if (middle == null) return;
        int gap = Math.round(middle[1]), localFloor = Math.round(5.8f * gap);
        if (gap < 8 || gap > 27 || right - left > 30 * gap) return;
        int x0 = Math.max(0, Math.round(left - gap * 3)), x1 = Math.min(width, Math.round(right + gap * 3));
        int w = x1 - x0, h = gap * 8;
        if (w <= gap * 7 || w * h > 100000) return;
        byte[] rawCrop = new byte[w * h], preparedCrop = new byte[w * h];
        for (int x = 0; x < w; x++) {
            float[] phase = frame.track.at(x + x0);
            if (phase[0] - localFloor * phase[1] / gap < 0
                    || phase[0] + (h - localFloor) * phase[1] / gap >= height - 1) return;
            for (int y = 0; y < h; y++) {
                int sy = Math.round(phase[0] + (y - localFloor) * phase[1] / gap);
                rawCrop[y * w + x] = source[sy * width + x + x0];
                preparedCrop[y * w + x] = prepared[sy * width + x + x0];
            }
        }
        var local = new MeasureRegion((left - x0) / w, (right - x0) / w, 0, 1);
        var localStaff = new SixteenthRestDetector.Staff(localFloor - 4 * gap, localFloor, gap, 0, 1);
        for (var rest : SixteenthRestDetector.detect(rawCrop, w, h, List.of(local), List.of(localStaff), List.of())) {
            if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .5f) continue;
            float x = left + rest.positionInMeasure() * (right - left);
            float[] phase = frame.verifiedSuffix.at(x);
            if (phase == null || x - left < gap * .75f || right - x < gap * .75f) continue;
            float localY = rest.pageY() * h;
            float y = phase[0] + (localY - localFloor) * phase[1] / gap;
            int cx = Math.round(x - x0), cy = Math.round(localY);
            if (!sharedRectifiedRestInk(rawCrop, preparedCrop, w, h, cx, cy, localFloor, gap)) continue;
            if (notes.stream().anyMatch(n -> n.measureIndex() == index && n.staffIndex() == staff.index
                    && Math.abs(n.positionInMeasure() - rest.positionInMeasure()) * (right - left) <= gap
                    && Math.abs(n.pageY() * height - y) <= gap * 1.75f)
                    || rests.stream().anyMatch(n -> n.measureIndex() == index && n.staffIndex() == staff.index
                    && Math.abs(n.positionInMeasure() - rest.positionInMeasure()) * (right - left) <= gap))
                continue;
            rests.add(new ScoreRestEvent(index, rest.positionInMeasure(), y / height,
                    rest.pageHeight() * h * phase[1] / (height * gap), staff.index, staff.count,
                    rest.durationBeats(), rest.kind()));
        }
    }

    private static boolean sharedRectifiedRestInk(byte[] source, byte[] prepared, int width, int height,
            int x, int y, int floor, int gap) {
        int halfWidth = Math.round(gap * .67f), halfHeight = gap;
        if (x - halfWidth < 0 || x + halfWidth >= width || y - halfHeight - 4 < 0
                || y + halfHeight + 4 >= height) return false;
        int rawMarks = 0, matchingMarks = 0;
        for (int line = y - halfHeight; line <= y + halfHeight; line++) {
            int railPhase = Math.floorMod(line - floor, gap);
            if (Math.min(railPhase, gap - railPhase) <= 1) continue;
            for (int column = x - halfWidth; column <= x + halfWidth; column++) {
                int at = line * width + column, tone = source[at] & 255;
                int flank = Math.max(source[at - 4 * width] & 255, source[at + 4 * width] & 255);
                if (tone >= 160 || flank - tone < 20) continue;
                rawMarks++;
                if ((prepared[at] & 255) < 175) matchingMarks++;
            }
        }
        return rawMarks >= gap * gap * .35f && matchingMarks >= rawMarks * .72f;
    }

    static List<ScoreNoteEvent> rawWholeRestDirections(
            List<ScoreNoteEvent> owners,
            List<DetectedNote> joined,
            List<Staff> staffs,
            List<SixteenthRestDetector.Staff> restStaffs,
            List<MeasureRegion> measures,
            byte[] labels,
            byte[] gray,
            int width,
            int height) {
        var proofHeads = new ArrayList<RawWholeRestVoiceEvidence.Head>();
        for (var owner : owners) {
            DetectedNote printed = null;
            for (var item : joined)
                if (item.event() == owner) {
                    printed = item;
                    break;
                }
            if (printed == null) {
                proofHeads.add(null);
                continue;
            }
            Staff frame = StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, printed.head());
            float localGap = printed.staffGap(), slope = 0;
            if (frame != null && frame.pitchTrack != null) {
                float[] local = frame.pitchTrack.at(printed.head().centerX());
                localGap = local[1];
                slope =
                        (frame.pitchTrack.at(printed.head().centerX() + localGap)[0] - local[0])
                                / localGap;
            }
            if ((owner.articulations() & 32768) != 0) localGap *= .65f;
            proofHeads.add(
                    new RawWholeRestVoiceEvidence.Head(
                            printed.head().minX(),
                            printed.head().maxX(),
                            printed.head().minY(),
                            printed.head().maxY(),
                            printed.head().centerX(),
                            printed.head().centerY(),
                            printed.staffGap(),
                            localGap,
                            slope));
        }
        var directions =
                RawWholeRestVoiceEvidence.directions(gray, width, height, owners, proofHeads);
        return directions;
    }

    static List<ScoreNoteEvent> restOriginNotes(
            List<ScoreNoteEvent> notes,
            List<DetectedNote> joined,
            java.util.IdentityHashMap<Component, RestFigureOrigins.HeadOrigin> origins) {
        var byEvent = new java.util.IdentityHashMap<ScoreNoteEvent, RestFigureOrigins.HeadOrigin>();
        for (DetectedNote joinedNote : joined) {
            RestFigureOrigins.HeadOrigin origin = origins.get(joinedNote.head());
            if (origin != null) byEvent.put(joinedNote.event(), origin);
        }
        return RestFigureOrigins.bind(notes, byEvent);
    }

    private static void addCurvedQuarters(List<ScoreRestEvent> rests, Staff staff,
            List<MeasureRegion> measures, int width, int height) {
        if (staff.curvedQuarters == null) return;
        for (var turn : staff.curvedQuarters) {
            float x = turn[0] / width, y = turn[1] / height;
            for (int i = 0; i < measures.size(); i++) {
                var bar = measures.get(i);
                if (x < bar.left() || x >= bar.right() || y < bar.top() || y > bar.bottom()) continue;
                float pos = (x - bar.left()) / (bar.right() - bar.left());
                boolean occupied = false;
                for (var rest : rests)
                    if (rest.measureIndex() == i && rest.staffIndex() == staff.index
                            && Math.abs(rest.positionInMeasure() - pos) * (bar.right() - bar.left()) * width < turn[2]) {
                        occupied = true;
                        break;
                    }
                if (!occupied) rests.add(new ScoreRestEvent(i, pos, y, 3 * turn[2] / height, staff.index, staff.count, 1));
                break;
            }
        }
    }
}
