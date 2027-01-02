// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.AccidentalPitchCenters.flatPitchCenter;
import static io.github.luckolite.interpreter.AccidentalPitchCenters.isSharpGlyph;
import static io.github.luckolite.interpreter.AccidentalPitchCenters.sharpPitchCenter;
import static io.github.luckolite.interpreter.BassClefHeaders.rawBassClef;
import static io.github.luckolite.interpreter.BassClefHeaders.sharpWing;
import static io.github.luckolite.interpreter.BassClefHeaders.tallThreeFour;
import static io.github.luckolite.interpreter.BassClefHeaders.wideSharp;
import static io.github.luckolite.interpreter.CourtesyCancellation.cancellationEvidence;
import static io.github.luckolite.interpreter.CourtesyCancellation.rawCourtesyNaturalBody;
import static io.github.luckolite.interpreter.EnsembleKeySignatures.completeHeaderTreble;
import static io.github.luckolite.interpreter.EnsembleKeySignatures.firstPrintedHeaderSharp;
import static io.github.luckolite.interpreter.EnsembleKeySignatures.headerPrintedFrame;
import static io.github.luckolite.interpreter.EnsembleKeySignatures.orderedPrintedSharpPitches;
import static io.github.luckolite.interpreter.EnsembleKeySignatures.orderedSignaturePitches;
import static io.github.luckolite.interpreter.OpeningSignatureRuns.completeHeaderClef;
import static io.github.luckolite.interpreter.OpeningSignatureRuns.printedHeaderSymbols;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.SignatureCancellationInk.singleBarCancellationRun;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class KeySignatureChanges {
    private KeySignatureChanges() {}

    // A sloping system can move the header by a full space from the nominal
    // staff. Require the local F-clef dots and descending tail on both planes.
    private static boolean trackedBassHeader(Component body, byte[] labels, byte[] gray, byte[] source,
            int width, int height, Staff staff, float boundary) {
        return staff.count == 1 && staff.pitchTrack != null && gray != source && sameRaster(gray, source)
                && ClefFrameEvidence.provesLocalBassHeader(body, labels, gray, source, width, height,
                        headerPrintedFrame(staff, body.centerX()), boundary);
    }

    // Two bass clefs put B, E and A on the same steps in both staves. In a tilted
    // scan the header can be a full rule away from the center-of-system frame.
    private static boolean pairedBassFlatHeader(byte[] gray, byte[] raw, int width, int height,
            MeasureRegion measure, List<Staff> staffs, List<AccidentalCandidate> candidates) {
        if (gray == raw || !sameRaster(gray, raw)) return false;
        float edge = measure.left() * width;
        int[] upper = null;
        for (Staff staff : staffs) {
            float center = (staff.top + staff.bottom) * .5f / height;
            if (staff.count != 2 || center < measure.top() || center > measure.bottom()) continue;
            if (staff.index != (upper == null ? 0 : 1)) return false;
            float gap = staff.gap;
            if (gap < 10 || gap > 32) return false;
            int[] copy = null;
            for (var candidate : candidates) {
                var c = candidate.component();
                if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || Math.abs(c.minY() - staff.top) > 1.5f * gap
                        || edge - c.maxX() < 3.2f * gap || edge - c.maxX() > 6.5f * gap
                        || c.maxY() - c.minY() < 2.3f * gap || c.maxX() - c.minX() < gap) continue;
                float[] rules = PrintedDirectionStaff.printedRules(gray, width, height,
                        c.maxX() + 3 * gap, c.minY() + 4 * gap, gap);
                if (rules == null || Math.abs(rules[1] - gap) > .12f * gap) continue;
                Staff local = new Staff(rules[0] - 4 * rules[1], rules[0], rules[1]);
                if (!rawBassClef(c, gray, width, height, local, true)
                        || !rawBassClef(c, raw, width, height, local, true)) continue;
                copy = bassFlatSpines(gray, raw, width, height, local, c.maxX(), edge);
                if (copy != null) break;
            }
            if (copy == null) return false;
            if (upper != null) {
                for (int i = 0; i < copy.length; i++)
                    if (Math.abs(copy[i] - upper[i]) > .5f * gap) return false;
                return true;
            }
            upper = copy;
        }
        return false;
    }

    static int[] bassFlatSpines(byte[] gray, byte[] raw, int width, int height,
            Staff local, int clefEnd, float edge) {
        float gap = local.gap;
        int[] steps = {2, 5, 1}, shafts = new int[3];
        for (int i = 0; i < steps.length; i++) {
            float pitch = local.bottom - steps[i] * .5f * gap;
            int left = i == 0 ? clefEnd : shafts[i - 1];
            int start = left + Math.round(gap * (i == 0 ? 1.15f : .72f));
            int end = left + Math.round(gap * (i == 0 ? 2.25f : 1.16f));
            for (int x = start; x <= end; x++) {
                if (!ClefFrameEvidence.denseFlatShaft(gray, raw, width, height, x, pitch, gap)) continue;
                if (i == 2 && !ClefFrameEvidence.orderedTerminalFlat(gray, raw, width, height, x,
                        x + Math.round(.97f * gap), pitch, gap)) continue;
                shafts[i] = x;
                break;
            }
            if (shafts[i] == 0) return null;
        }
        float tail = edge - shafts[2];
        return tail >= gap && tail <= 1.85f * gap ? shafts : null;
    }

    /** Packed four-flat headers can merge the two inner flat bowls in the semantic mask. */
    private static boolean pairedDenseOpeningFlats(byte[] labels, byte[] gray, byte[] source,
            int width, int height, MeasureRegion measure, List<Staff> staffs,
            List<AccidentalCandidate> candidates) {
        if (gray == null || source == null || gray.length != source.length) return false;
        float boundary = measure.left() * width;
        int[] upper = null;
        for (Staff staff : staffs) {
            float center = (staff.top + staff.bottom) * .5f / height;
            if (center < measure.top() || center > measure.bottom() || staff.count != 2) continue;
            Component clef = null;
            for (var candidate : candidates) {
                Component c = candidate.component();
                if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || c.maxX() < boundary - staff.gap * 6
                        || c.maxX() > boundary - staff.gap * 1.5f
                        || c.centerY() < staff.top - staff.gap || c.centerY() > staff.bottom + staff.gap) continue;
                var frame = headerPrintedFrame(staff, c.centerX());
                boolean verified = staff.index == 0 ? completeHeaderTreble(c, staff)
                        : rawBassClef(c, gray, width, height, frame, true)
                                && rawBassClef(c, source, width, height, frame, true);
                if (!verified) continue;
                if (clef != null) return false;
                clef = c;
            }
            if (clef == null) return false;
            int[] shafts = denseFlatSequence(gray, source, width, height, staff, clef, boundary);
            if (shafts == null) return false;
            if (staff.index == 0) {
                var frame = headerPrintedFrame(staff, (shafts[0] + shafts[3]) * .5f);
                float left = shafts[0] - frame.gap * .12f, right = boundary - frame.gap * .45f;
                if (SignatureCancellationInk.countHeaderFlatSpines(labels, gray, width, height, left, right, frame, false, true) != 4
                        || SignatureCancellationInk.countHeaderFlatSpines(labels, source, width, height, left, right, frame, false, true) != 4)
                    return false;
                upper = shafts;
            } else {
                if (upper == null) return false;
                for (int i = 0; i < shafts.length; i++)
                    if (Math.abs(upper[i] - shafts[i]) > staff.gap * .52f) return false;
                return true;
            }
        }
        return false;
    }

    private static int[] denseFlatSequence(byte[] gray, byte[] source, int width, int height,
            Staff staff, Component clef, float boundary) {
        int[] steps = staff.index == 0 ? new int[] {4, 7, 3, 6} : new int[] {2, 5, 1, 4};
        int[] shafts = new int[steps.length];
        float gap = staff.gap;
        int lower = Math.max(clef.maxX() + Math.round(gap * .35f), Math.round(boundary - gap * 2.65f));
        int upper = Math.min(width - 1, Math.round(boundary - gap * 1.26f));
        int[] matched = null;
        for (int x = lower; x <= upper; x++) {
            Staff frame = headerPrintedFrame(staff, x);
            float pitch = frame.bottom - steps[3] * frame.gap * .5f;
            int end = x + Math.round(gap * .93f);
            if (end >= boundary - gap * .32f
                    || !ClefFrameEvidence.denseFlatShaft(gray, source, width, height, x, pitch, gap)
                    || !ClefFrameEvidence.orderedTerminalFlat(gray, source, width, height, x, end, pitch, gap)) continue;
            shafts[3] = x;
            boolean complete = true;
            for (int i = 2; i >= 0; i--) {
                int from = shafts[i + 1] - Math.round(gap * .78f);
                int to = shafts[i + 1] - Math.round(gap * .49f);
                int shaft = -1;
                for (int prior = from; prior <= to; prior++) {
                    Staff local = headerPrintedFrame(staff, prior);
                    float y = local.bottom - steps[i] * local.gap * .5f;
                    if (ClefFrameEvidence.denseFlatShaft(gray, source, width, height, prior, y, gap)) {
                        if (shaft < 0) shaft = prior;
                        else if (prior - shaft > gap * .20f) {
                            shaft = -1;
                            break;
                        }
                    }
                }
                if (shaft < 0) {
                    complete = false;
                    break;
                }
                shafts[i] = shaft;
            }
            if (!complete || shafts[0] <= clef.maxX() + gap * .2f) continue;
            if (matched == null) matched = shafts.clone();
            else for (int i = 0; i < shafts.length; i++)
                if (Math.abs(matched[i] - shafts[i]) > gap * .22f) return null;
        }
        return matched;
    }

    /** Find duplicated key ink even if the playable rectangle starts after the header. */
    private static boolean reframedOpeningFiveSharps(
            byte[] gray, byte[] source, int width, int height, MeasureRegion opening,
            List<Staff> staffs, List<AccidentalCandidate> candidates) {
        Staff upper = staffs.get(0), lower = staffs.get(1);
        if (upper.count != 2 || lower.count != 2 || upper.index != 0 || lower.index != 1
                || (upper.top + upper.bottom) * .5f < opening.top() * height
                || (lower.top + lower.bottom) * .5f > opening.bottom() * height
                || Math.abs(upper.gap - lower.gap) > upper.gap * .10f) return false;
        var symbols = new ArrayList<ReframedOpeningFiveSharps.Glyph>();
        float edge = opening.left() * width;
        for (AccidentalCandidate candidate : candidates) {
            var g = candidate.component();
            if (candidate.label() == OmrMeasurePostProcessor.SYMBOL
                    && g.maxX() > edge - upper.gap && g.minX() < edge + upper.gap * 2.4f
                    && g.minY() >= upper.top - upper.gap * 2 && g.maxY() <= lower.bottom)
                symbols.add(new ReframedOpeningFiveSharps.Glyph(g.minX(), g.minY(), g.maxX(), g.maxY(), g.area()));
        }
        return ReframedOpeningFiveSharps.proves(gray, source, width, height, edge,
                upper.bottom, lower.bottom, (upper.gap + lower.gap) * .5f, symbols);
    }

    // An upper crop can cut off the high sharps, leaving the C sharp as the only
    // complete symbol. Resolve split votes only against the intact lower copy.
    private static boolean clippedSharpCopies(byte[] gray, byte[] source, int width, int height,
            MeasureRegion opening, List<Staff> staffs, List<AccidentalCandidate> candidates, int count) {
        if (gray == null || source == null || staffs.size() < 2 || opening.top() != 0
                || count < 3 || count > 7) return false;
        var upper = staffs.get(0);
        var lower = staffs.get(1);
        float gap = upper.gap;
        if (upper.index != 0 || lower.index != 1 || upper.count != lower.count
                || gap < 8 || gap > 36 || Math.abs(gap - lower.gap) > gap * .12f
                || upper.top > gap || lower.bottom > opening.bottom() * height) return false;
        int[] steps = {8, 5, 9, 6, 3, 7, 4};
        float last = -1;
        int clipped = 0;
        for (int i = 0; i < count; i++) {
            Component full = null;
            for (var candidate : candidates) {
                var c = candidate.component();
                if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || c.centerX() > opening.left() * width || c.centerX() > width * .2f
                        || c.maxX() - c.minX() > 1.5f * gap || c.maxX() - c.minX() < .6f * gap
                        || c.maxY() - c.minY() < gap * 1.75f || c.maxY() - c.minY() > gap * 3.8f) continue;
                var frame = headerPrintedFrame(lower, c.centerX());
                float y = frame.bottom - steps[i] * frame.gap * .5f;
                if (!BassClefHeaders.sharpSlot(last, c.centerX(), y - c.centerY(), gap)) continue;
                if (BassClefHeaders.openingSharpCenter(gray, source, width, height, lower, steps[i],
                        c.centerX() - .12f * gap, c.centerX() + .12f * gap) < 0) continue;
                if (full != null) return false;
                full = c;
            }
            if (full == null) return false;
            last = full.centerX();
            Component copy = null;
            for (var candidate : candidates) {
                var c = candidate.component();
                if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || Math.abs(c.centerX() - last) > gap * .3f
                        || Math.abs(c.maxX() - c.minX() - (full.maxX() - full.minX())) > gap * .45f
                        || Math.abs(upper.bottom - steps[i] * gap * .5f - c.centerY()) > gap
                        || c.maxY() - c.minY() < .5f * gap) continue;
                if (copy != null) return false;
                copy = c;
            }
            if (copy == null) return false;
            if (copy.minY() <= 1) clipped++;
        }
        return clipped >= 2;
    }

    private static int recoverOpeningSharpFifths(byte[] gray, byte[] source, int width, int height,
            MeasureRegion opening, List<Staff> staffs, List<AccidentalCandidate> candidates,
            Map<Integer, Integer> votes) {
        if (votes.size() == 2 && votes.getOrDefault(1, 0) == 1) {
            int count = java.util.Collections.max(votes.keySet());
            if (votes.get(count) == 1 && clippedSharpCopies(gray, source, width, height,
                    opening, staffs, candidates, count)) return count;
        }
        boolean partial = !votes.isEmpty();
        if (partial && (votes.keySet().stream().anyMatch(v -> v < 1 || v >= 4)
                || votes.values().stream().mapToInt(Integer::intValue).sum() > 2)) return 0;
        int sharps = BassClefHeaders.pairedLeftOpeningSharps(gray, source, width, height, opening, staffs, candidates, partial);
        if (sharps == 0 && partial && staffs.size() > 2 && votes.size() == 1 && votes.containsKey(3)
                && reframedOpeningFiveSharps(gray, source, width, height, opening, staffs, candidates)) return 5;
        return sharps;
    }

    // The measure can start at the meter, after the key. Recover a single F sharp
    // only when the alto clef, the label and the sharp on both images agree.
    private static Component insetAltoSharp(byte[] labels, byte[] gray, byte[] source, int w, int h,
            Staff staff, List<AccidentalCandidate> candidates, float boundary, float firstHead) {
        float gap = staff.gap;
        Component found = null;
        for (var c : candidates) {
            var sign = c.component();
            float x = sign.centerX();
            if (c.label() != OmrMeasurePostProcessor.CLEF_OR_KEY || x < boundary - 2 * gap
                    || x >= firstHead || sign.centerY() < staff.top - gap || sign.centerY() > staff.bottom + gap
                    || !isSharpGlyph(labels, w, h, c, gap)) continue;
            if (found != null || sign.maxX() >= boundary || firstHead - x < 3 * gap
                    || Math.abs(sign.centerY() - (staff.bottom - 3.5f * gap)) > .3f * gap
                    || !SquareAltoClef.besideAlto(gray, source, w, h, x, staff.bottom, gap)
                    || BassClefHeaders.openingSharpCenter(gray, source, w, h, staff, 7, x - .3f * gap, x + .3f * gap) < 0)
                return null;
            found = sign;
        }
        return found;
    }

    /** Blurred stems can split a sharp into two sloping bars. Require the same
     * F-sharp on both staves, directly between paired clefs and a printed meter. */
    private static boolean pairedOpeningSharpBars(byte[] labels, byte[] gray, byte[] source,
            int width, int height, MeasureRegion bar, List<Staff> staffs, List<AccidentalCandidate> candidates) {
        if (staffs.size() < 2 || !sameRaster(gray, source) || labels == null || labels.length != gray.length)
            return false;
        Staff upper = staffs.get(0), lower = staffs.get(1);
        float gap = (upper.gap + lower.gap) * .5f;
        if (upper.count != 2 || lower.count != 2 || upper.index != 0 || lower.index != 1
                || gap < 10 || gap > 30 || Math.abs(upper.gap - lower.gap) > gap * .15f
                || upper.top + gap * 2 < bar.top() * height || lower.top + gap * 2 > bar.bottom() * height)
            return false;
        for (var c : candidates) {
            var clef = c.component();
            float distance = bar.left() * width - clef.maxX();
            if (c.label() != OmrMeasurePostProcessor.CLEF_OR_KEY || distance < gap * 3
                    || distance > gap * 6 || !completeHeaderTreble(clef, upper)) continue;
            // A sloped system can be a full staff space higher at the clefs.
            var trebleFrame = headerPrintedFrame(upper, clef.maxX());
            var bassFrame = headerPrintedFrame(lower, clef.maxX());
            boolean bass = false;
            for (var mate : candidates) {
                var body = mate.component();
                if (mate.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                        && Math.abs(body.minX() - clef.minX()) < gap * .55f
                        && Math.abs(body.minY() - bassFrame.top) < gap * .7f
                        && body.maxY() - body.minY() >= gap * 2.6f && body.maxY() - body.minY() <= gap * 4.1f
                        && body.maxX() - body.minX() >= gap * 1.8f && body.maxX() - body.minX() <= gap * 3.1f) {
                    bass = true;
                    break;
                }
            }
            if (bass && pairedSharpMeterInk(labels, gray, source, width, height, trebleFrame, bassFrame, clef.maxX()))
                return true;
        }
        return false;
    }

    static boolean pairedSharpMeterInk(byte[] labels, byte[] gray, byte[] source, int width, int height,
            Staff upper, Staff lower, int clefRight) {
        float gap = (upper.gap + lower.gap) * .5f;
        int center = clefRight + Math.round(1.25f * gap);
        // The clef mask can stop just short of its right outline.
        int radius = Math.round(gap * .14f);
        for (int step = 0; step <= 2 * radius; step++) {
            int x = center + ((step & 1) == 0 ? -step / 2 : step / 2 + 1);
            if (BassClefHeaders.pairedSharpMeterAt(labels, gray, source, width, height, upper, lower, gap, x)) return true;
        }
        return false;
    }

    // Wide two-sharp signatures can fragment into flat or notehead masks.
    // Require both complete columns, clear edges and the same meter below.
    static boolean wideOpeningSharps(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            MeasureRegion measure, List<Staff> staffs, List<Component> heads, List<Component> aliases) {
        if (staffs.size() != 2 || gray == raw || !sameRaster(gray, raw)
                || gray.length != (long) width * height || labels == null || labels.length != gray.length)
            return false;
        Staff upper = staffs.get(0), lower = staffs.get(1);
        float gap = lower.gap, edge = measure.left() * width;
        if (upper.count != 2 || lower.count != 2 || upper.index != 0 || lower.index != 1
                || !(gap >= 9 && gap <= 32 && Math.abs(upper.gap - gap) <= gap * .05f)
                || !(upper.top >= gap * 2 && lower.bottom + 2 * gap < height
                        && lower.top > upper.bottom + 2 * gap)
                || !(edge >= gap * 7 && edge < width * .3f && edge + gap * 6 < width)) return false;
        for (int first = Math.round(edge - 5 * gap); first < edge - 1.75f * gap; first++) {
            if (!wideSharp(labels, gray, raw, width, first, lower.top + gap, gap)
                    || !BassClefHeaders.clearSignatureEdge(gray, raw, width, first, -1, upper, lower)) continue;
            for (int step = 8; step >= 7; step--) {
                float y = upper.bottom - step * upper.gap * .5f;
                if (!wideSharp(labels, gray, raw, width, first, y, upper.gap)) continue;
                for (int last = first + Math.round(gap * 1.42f);
                        last < first + 1.93f * gap && last < edge - .4f * gap; last++) {
                    if (!wideSharp(labels, gray, raw, width, last, lower.top + 2.5f * gap, gap)
                            || !wideSharp(labels, gray, raw, width, last, y + 1.5f * upper.gap, upper.gap)) continue;
                    if (!BassClefHeaders.clearSignatureEdge(gray, raw, width, last, 1, upper, lower)) continue;
                    int anchor = last + Math.round(gap * 1.35f);
                    if (!BassClefHeaders.pairedMeterAfterSharps(gray, raw, width, height, upper, lower, anchor, anchor)
                            && !BassClefHeaders.tallMeter(gray, raw, width, height, upper, lower, anchor)) continue;
                    if (aliases != null) for (var head : heads) {
                        if (head.area() > gap * gap * .4f || head.maxX() - head.minX() > .8f * gap
                                || head.maxY() - head.minY() > .8f * gap) continue;
                        if (sharpWing(head, first, y, upper.gap)
                                || sharpWing(head, first, lower.top + gap, gap)
                                || sharpWing(head, last, y + upper.gap * 1.5f, upper.gap)
                                || sharpWing(head, last, lower.top + gap * 2.5f, gap)) aliases.add(head);
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private static void reserveTallMeterTips(List<Component> heads, List<Component> aliases, float edge,
            byte[] gray, byte[] raw, int width, int height, Staff upper, Staff lower) {
        float end = edge + 4 * lower.gap;
        if (upper.count == 2 && lower.count == 2 && upper.index == 0 && lower.index == 1
                && upper.gap >= 12 && upper.gap <= 32 && Math.abs(lower.gap - upper.gap) <= .05f * upper.gap
                && edge >= 7 * upper.gap && edge < width * .3f && lower.top - upper.top >= 8 * upper.gap) {
            for (var head : heads) {
                float x = head.centerX();
                if (x < edge || x >= end || Math.abs(head.centerY() - upper.top - .4f * upper.gap) > .2f * upper.gap
                        || head.area() > .38f * upper.gap * upper.gap) continue;
                if (tallThreeFour(gray, width, height, upper, x) && tallThreeFour(gray, width, height, lower, x)
                        && tallThreeFour(raw, width, height, upper, x) && tallThreeFour(raw, width, height, lower, x)) {
                    reserveDigitPieces(heads, aliases, upper, lower, x);
                    break;
                }
            }
        }
        for (var head : heads) {
            if (head.centerX() <= end && tallMeterWing(head.centerX(), head.centerY(), head.area(),
                    head.maxX() - head.minX(), head.maxY() - head.minY(), edge, gray, raw, width, height,
                    upper, lower)) aliases.add(head);
        }
    }

    // A large 3 over 4 can break into a head on the waist and one or two on
    // the crossbar. Require both digits on both staves and veto any full head.
    private static void reserveDigitPieces(List<Component> heads, List<Component> aliases,
            Staff upper, Staff lower, float x) {
        int occupied = 0;
        var pieces = new ArrayList<Component>();
        for (var head : heads) {
            Staff staff = head.centerY() < (upper.bottom + lower.top) * .5f ? upper : lower;
            float gap = staff.gap;
            float dx = (head.centerX() - x) / gap, dy = (head.centerY() - staff.top) / gap;
            if (Math.abs(dx) > 1.6f || dy < -1.8f || dy > 5.8f) continue;
            boolean waist = Math.abs(dx) <= .2f && Math.abs(dy - .4f) <= .2f;
            boolean tip = Math.abs(Math.abs(dx) - .95f) <= .22f && Math.abs(dy - 4.1f) <= .22f;
            if ((!waist && !tip) || head.area() > .38f * gap * gap
                    || head.maxX() - head.minX() > .8f * gap || head.maxY() - head.minY() > .8f * gap) return;
            occupied |= (waist ? 1 : 2) << (2 * staff.index);
            pieces.add(head);
        }
        if (occupied == 15) aliases.addAll(pieces);
    }

    // A large stacked meter can extend two spaces past each outside rule.
    // Only a small fragment at the same crossbar tip in all four copies is owned.
    static boolean tallMeterWing(float x, float y, int area, int dx, int dy, float edge,
            byte[] gray, byte[] raw, int width, int height, Staff upper, Staff lower) {
        float gap = lower.gap;
        if (x > edge + 4 * gap || x < edge - gap || edge >= .3f * width || edge < gap * 7
                || upper.count != 2 || lower.count != 2 || upper.index != 0 || lower.index != 1
                || gap < 9 || gap > 32 || Math.abs(gap - upper.gap) > gap * .05f
                || area > gap * gap * .25f || dx > .7f * gap || dy > .65f * gap) return false;
        Staff nearest = y < (upper.bottom + lower.top) * .5f ? upper : lower;
        float row = (y - nearest.top) / nearest.gap;
        return (Math.abs(row - .25f) < .2f || Math.abs(row - 4.25f) < .2f)
                && x + 2 * gap < width
                && BassClefHeaders.tallMeter(gray, raw, width, height, upper, lower, Math.round(x - 2.5f * gap))
                // Inspect the gap to the next attack from the inside of the tip.
                && BassClefHeaders.clearSignatureEdge(gray, raw, width, Math.round(x - .25f * gap), 1, upper, lower);
    }

    // A clipped lower stem leaves a flat-shaped mask. The complete sharp-key
    // cancellation still has to resolve against the actual clef and prior key.
    static int cancellationNaturalCenter(byte[] gray, byte[] raw, int width, int height,
            float x, float y, float bottom, float gap) {
        int match = -1;
        for (int step = -1; step <= 9; step++) {
            int row = Math.round(bottom - step * gap * .5f);
            if (Math.abs(row - y) > gap * .58f) continue;
            int center = PrintedNaturalStrokes.find(gray, raw, width, height, x + 1.55f * gap, row, gap);
            if (center < 0 || Math.abs(center - x) > gap * .14f) continue;
            if (match >= 0) return -1;
            match = row;
        }
        return match;
    }

    /** A clipped playable rectangle can leave both printed bass signatures on its left. */
    private static boolean pairedOpeningBassSharps(
            byte[] gray, byte[] source, int width, int height, MeasureRegion measure,
            List<Staff> staffs, List<AccidentalCandidate> candidates, List<Component> heads) {
        if (gray == null || source == null || staffs.size() < 2) return false;
        float boundary = measure.left() * width;
        BassHeaderSharps upper = null, lower = null;
        for (Staff staff : staffs) {
            float center = (staff.top + staff.bottom) * .5f / height;
            float tolerance = staff.gap * .75f / height;
            if (center < measure.top() - tolerance || center > measure.bottom() + tolerance) continue;
            if (lower != null) return false;
            float firstHead = Float.POSITIVE_INFINITY;
            for (Component head : heads)
                if (head.centerX() >= boundary && head.centerX() <= measure.right() * width
                        && nearestHeadStaff(staffs, head.centerY()) == staff)
                    firstHead = Math.min(firstHead, head.minX());
            if (!Float.isFinite(firstHead) || firstHead < boundary + staff.gap * .55f) return false;
            BassHeaderSharps run = openingBassSharps(
                    gray, source, width, height, boundary, firstHead, staff, candidates);
            if (run == null) return false;
            if (upper == null) upper = run;
            else lower = run;
        }
        if (lower == null) return false;
        float tolerance = Math.min(upper.gap(), lower.gap()) * .45f;
        return Math.abs(upper.firstX() - lower.firstX()) <= tolerance
                && Math.abs(upper.secondX() - lower.secondX()) <= tolerance
                && Math.abs(upper.clefX() - lower.clefX()) <= tolerance;
    }

    private static BassHeaderSharps openingBassSharps(
            byte[] gray, byte[] source, int width, int height, float boundary, float firstHead,
            Staff staff, List<AccidentalCandidate> candidates) {
        BassHeaderSharps result = null;
        float gap = staff.gap;
        for (AccidentalCandidate candidate : candidates) {
            Component body = candidate.component();
            float lead = boundary - body.maxX();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || lead < gap * 3 || lead > gap * 6
                    || Math.abs(body.minY() - staff.top) > gap * 1.4f
                    || body.maxY() - body.minY() < gap * 1.5f
                    || body.maxX() - body.minX() < gap) continue;
            float sample = boundary + gap * 1.4f;
            float bottom = body.minY() + gap * 4;
            var first = PrintedDirectionStaff.printedRules(gray, width, height, sample, bottom, gap);
            var second = PrintedDirectionStaff.printedRules(gray, width, height,
                    sample + gap * 1.1f, bottom, gap);
            if (first == null || second == null || Math.abs(first[0] - second[0]) > gap * .22f
                    || Math.abs(first[1] - second[1]) > gap * .08f) continue;
            Staff printed = new Staff(first[0] - 4 * first[1], first[0], first[1]);
            if (!rawBassClef(body, gray, width, height, printed, true)) continue;
            float left = boundary - gap * 5, right = Math.min(boundary + gap * .5f, firstHead - gap * .35f);
            var corrected = BassClefHeaders.bassSharpPair(gray, width, height, left, right, staff, printed, body);
            var original = BassClefHeaders.bassSharpPair(source, width, height, left, right, staff, printed, body);
            if (corrected == null || original == null
                    || Math.abs(corrected.firstX() - original.firstX()) > gap * .27f
                    || Math.abs(corrected.secondX() - original.secondX()) > gap * .27f) continue;
            if (result != null) return null;
            result = corrected;
        }
        return result;
    }

    private static boolean inlineBassClefOwnsFlat(
            byte[] gray, int width, int height, Component glyph, float boundary, float limit, Staff staff) {
        if (gray == null) return false;
        float gap = staff.pitchGap, top = staff.pitchBottom - 4 * gap;
        int x = Math.round(glyph.centerX());
        int l = Math.max(0, Math.round(boundary + gap * .48f));
        int r = Math.min(width - 1, Math.round(limit));
        int t = Math.max(0, Math.round(top - gap * .25f));
        int b = Math.min(height - 1, Math.round(top + gap * 3.65f));
        if (x <= l || x >= r) return false;
        int[] columns = new int[r - l + 1];
        for (int row = t; row <= b; row++) {
            if (!HeaderMeterInk.offHeaderStaffLine(row, top, gap)) continue;
            for (int col = l; col <= r; col++)
                if ((gray[row * width + col] & 255) < 165) columns[col - l]++;
        }
        int first = x, last = x;
        if (columns[x - l] == 0) return false;
        while (first > l && columns[first - l - 1] > 0) first--;
        while (last < r && columns[last - l + 1] > 0) last++;
        if (first == l || last == r || last - first < gap || last - first > gap * 2.8f)
            return false;
        int minY = height, maxY = -1, area = 0;
        for (int row = t; row <= b; row++) {
            if (!HeaderMeterInk.offHeaderStaffLine(row, top, gap)) continue;
            for (int col = first; col <= last; col++) {
                if ((gray[row * width + col] & 255) >= 165) continue;
                minY = Math.min(minY, row);
                maxY = Math.max(maxY, row);
                area++;
            }
        }
        if (PrintedFlatGlyph.matches(gray, width, height, first, minY, last, maxY, gap))
            return false;
        // An actual flat keeps a straight left shaft, even beside unrelated round dots.
        for (int col = first; col <= first + (last - first) / 3; col++) {
            int ink = 0;
            for (int row = minY; row <= maxY; row++)
                if ((gray[row * width + col] & 255) < 165) ink++;
            if (ink >= (maxY - minY + 1) * .78f) return false;
        }
        var body = new Component(area, first, last, minY, maxY,
                (first + last) * .5f, (minY + maxY) * .5f);
        return BassClefHeaders.rawBassClef(body, gray, width, height, staff);
    }

    /**
     * Finds a compact run of signature accidentals immediately after a measure boundary and before
     * that stave's first note. Requiring at least two same-kind glyphs deliberately avoids treating
     * an ordinary local accidental as a modulation; one-flat/one-sharp changes remain eligible only
     * when the raw score also shows a double bar at the boundary.
     */
    /** Resolve a flat/sharp conflict only from a complete ordered printed sharp header. */
    private static java.util.Set<AccidentalCandidate> orderedRawHeaderSharps(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component clef,
            Staff staff,
            List<Staff> staffs,
            boolean firstInRow,
            float left,
            float right) {
        if (!firstInRow || clef == null || !completeHeaderTreble(clef, staff))
            return java.util.Set.of();
        var owners = new ArrayList<AccidentalCandidate>();
        var raw = new ArrayList<SignatureGlyph>();
        for (var candidate : candidates) {
            var c = candidate.component();
            if (c.centerX() < left - staff.gap * .12f
                    || c.centerX() > right
                    || c.centerY() < staff.top - staff.gap * 2.25f
                    || c.centerY() > staff.bottom + staff.gap * 2.25f) continue;
            if (AccidentalPitchCenters.isNaturalGlyph(labels, width, height, candidate, staff.gap))
                return java.util.Set.of();
            if (!isSharpGlyph(labels, width, height, candidate, staff.gap)) {
                if (AccidentalPitchCenters.isFlatGlyph(labels, width, height, candidate, staff.gap)
                        || PrintedFlatGlyph.matches(
                                gray, width, height, c.minX(), c.minY(), c.maxX(), c.maxY(), staff.gap))
                    return java.util.Set.of();
                continue;
            }
            SignatureGlyph printed =
                    observedSignatureSharp(gray, width, height, candidate, staff.gap);
            if (printed == null || !sharpHeaderStaffOwns(c, printed, staff, staffs))
                return java.util.Set.of();
            owners.add(candidate);
            raw.add(printed);
        }
        raw.sort(Comparator.comparingDouble(SignatureGlyph::x));
        if (!orderedPrintedSharpPitches(raw, staff)
                || !firstPrintedHeaderSharp(raw.get(0), clef, staff)) return java.util.Set.of();
        return java.util.Set.copyOf(owners);
    }

    /** Semantic and printed pitch must independently belong to the same admitted local staff. */
    private static boolean sharpHeaderStaffOwns(
            Component semantic, SignatureGlyph printed, Staff owner, List<Staff> staffs) {
        return BassClefHeaders.uniqueHeaderStaff(staffs, owner, semantic.centerX(), semantic.centerY())
                && BassClefHeaders.uniqueHeaderStaff(staffs, owner, printed.x(), printed.pitchY());
    }

    /** Carry both coordinates and bounds from one successful complete raw component. */
    /** Verify a dense signature whose staff stripe cuts through the sharp crossbars. */
    private static java.util.Set<AccidentalCandidate> orderedStaffOverlaidHeaderSharps(
            byte[] labels, byte[] gray, int width, int height, List<AccidentalCandidate> candidates,
            Component clef, Staff staff, float boundary, float right) {
        int referenceX = Math.round(boundary + staff.gap * .8f);
        if (gray == null || staff.pitchTrack == null || referenceX + 2 >= right
                || referenceX + 2 >= width) return java.util.Set.of();
        var reference = headerPrintedFrame(staff, referenceX);
        var rules = PrintedDirectionStaff.printedRules(
                gray, width, height, referenceX, reference.bottom, reference.gap);
        if (rules == null || Math.abs(rules[0] - reference.bottom) > staff.gap * .26f
                || Math.abs(rules[1] - reference.gap) > staff.gap * .08f) return java.util.Set.of();
        var owners = new ArrayList<AccidentalCandidate>();
        for (var candidate : candidates) {
            var c = candidate.component();
            if (c.minX() <= clef.maxX() || c.maxX() >= boundary
                    || Math.abs(c.centerY() - (staff.top + staff.bottom) * .5f) > staff.gap * 2.75f)
                continue;
            if (AccidentalPitchCenters.isNaturalGlyph(labels, width, height, candidate, staff.gap)
                    || AccidentalPitchCenters.isFlatGlyph(labels, width, height, candidate, staff.gap)) return java.util.Set.of();
            if (isSharpGlyph(labels, width, height, candidate, staff.gap)) owners.add(candidate);
        }
        int size = owners.size();
        if (size < 5 || size > TREBLE_SHARP_STEPS.length) return java.util.Set.of();
        owners.sort(Comparator.comparingDouble(c -> c.component().centerX()));
        if (owners.get(0).component().centerX() - clef.maxX() > staff.gap * 2.2f) return java.util.Set.of();
        var printed = new ArrayList<SignatureGlyph>();
        int conflicts = 0;
        for (var owner : owners) {
            var c = owner.component();
            var local = headerPrintedFrame(staff, c.centerX());
            float y = staffOverlaidSharpPitch(gray, width, height, c, local, reference, referenceX);
            if (!Float.isFinite(y)) return java.util.Set.of();
            printed.add(new SignatureGlyph(c.centerX(), ScoreNoteEvent.ACCIDENTAL_SHARP, y, c));
            if (PrintedFlatGlyph.matches(gray, width, height, c.minX(), c.minY(), c.maxX(), c.maxY(), staff.gap))
                conflicts++;
        }
        return conflicts == 1 && orderedPrintedSharpPitches(printed, staff)
                ? java.util.Set.copyOf(owners) : java.util.Set.of();
    }

    private static float staffOverlaidSharpPitch(
            byte[] gray, int width, int height, Component c, Staff local, Staff reference,
            int referenceX) {
        int w = c.maxX() - c.minX() + 1, h = c.maxY() - c.minY() + 1;
        byte[] ink = new byte[w * h];
        // Print strokes survive only where darker than the corresponding staff stripe
        // in the uncovered gap between the header and the first note.
        for (int y = 0; y < h; y++) {
            int row = c.minY() + y;
            int step = Math.round((local.bottom - row) / local.gap);
            int limit = 205;
            if (step >= 0 && step <= 4
                    && Math.abs(local.bottom - row - step * local.gap) <= local.gap * .18f) {
                int sampleY = Math.round(reference.bottom + (row - local.bottom) / local.gap * reference.gap);
                if (sampleY <= 0 || sampleY >= height - 1) return Float.NaN;
                int darkest = 255;
                for (int dy = -1; dy <= 1; dy++)
                    for (int x = referenceX - 2; x <= referenceX + 2; x++)
                        darkest = Math.min(darkest, gray[(sampleY + dy) * width + x] & 255);
                limit = Math.min(limit, darkest - 16);
            }
            for (int x = 0; x < w; x++)
                if ((gray[row * width + c.minX() + x] & 255) <= limit)
                    ink[y * w + x] = OmrMeasurePostProcessor.SYMBOL;
        }
        var bounds = new Component(c.area(), 0, w - 1, 0, h - 1, c.centerX() - c.minX(), c.centerY() - c.minY());
        return c.minY() + AccidentalPitchCenters.uprightSharpPitchCenter(
                ink, w, h, new AccidentalCandidate(bounds, OmrMeasurePostProcessor.SYMBOL), local.gap);
    }

    private static SignatureGlyph observedSignatureSharp(
            byte[] gray, int width, int height, AccidentalCandidate candidate, float gap) {
        for (float margin : new float[] {.3f, .45f, .6f}) {
            SignatureGlyph[] observed = new SignatureGlyph[1];
            float pitch =
                    AccidentalPitchCenters.printedSignatureSharpInCrop(
                            gray, width, height, candidate, gap, true, margin, observed);
            if (Float.isFinite(pitch) && observed[0] != null) return observed[0];
        }
        return null;
    }

    private static List<ScoreKeyChange> detectKeyChanges(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<AccidentalCandidate> candidates,
            List<Component> heads) {
        return detectKeyChanges(
                labels,
                gray,
                width,
                height,
                measures,
                staffs,
                candidates,
                heads,
                RawCourtesyBudget.unavailable());
    }

    private static List<ScoreKeyChange> detectKeyChanges(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<AccidentalCandidate> candidates,
            List<Component> heads,
            RawCourtesyBudget rawCourtesy) {
        return detectKeyChangesWithHeaders(
                labels,
                gray,
                width,
                height,
                measures,
                staffs,
                candidates,
                heads,
                null,
                rawCourtesy);
    }

    private static List<ScoreKeyChange> detectKeyChangesWithHeaders(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<AccidentalCandidate> candidates,
            List<Component> heads,
            List<Component> headerAccidentals) {
        return detectKeyChangesWithHeaders(
                labels,
                gray,
                width,
                height,
                measures,
                staffs,
                candidates,
                heads,
                headerAccidentals,
                RawCourtesyBudget.unavailable());
    }

    private static List<ScoreKeyChange> detectKeyChangesWithHeaders(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<AccidentalCandidate> candidates,
            List<Component> heads,
            List<Component> headerAccidentals,
            RawCourtesyBudget rawCourtesy) {
        return detectKeyChangesWithHeaders(labels, gray, gray, width, height, measures, staffs,
                candidates, heads, headerAccidentals, rawCourtesy);
    }

    private static List<ScoreKeyChange> detectKeyChangesWithHeaders(
            byte[] labels,
            byte[] gray,
            byte[] annotationRaw,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<AccidentalCandidate> candidates,
            List<Component> heads,
            List<Component> headerAccidentals,
            RawCourtesyBudget rawCourtesy) {
        return detectKeyChangesWithHeaders(labels, gray, annotationRaw, width, height, measures,
                staffs, candidates, heads, headerAccidentals, rawCourtesy, annotationRaw, null);
    }

    private static List<ScoreKeyChange> detectKeyChangesWithHeaders(
            byte[] labels, byte[] gray, byte[] annotationRaw, int width, int height,
            List<MeasureRegion> measures, List<Staff> staffs, List<AccidentalCandidate> candidates,
            List<Component> heads, List<Component> headerAccidentals, RawCourtesyBudget rawCourtesy,
            byte[] repeatedSharpSource, List<Component> inlineSharpAliases) {
        return detectKeyChangesWithHeaders(labels, gray, annotationRaw, width, height, measures,
                staffs, candidates, heads, headerAccidentals, rawCourtesy, repeatedSharpSource,
                inlineSharpAliases, null, List.of());
    }

    static List<ScoreKeyChange> detectKeyChangesWithHeaders(
            byte[] labels, byte[] gray, byte[] annotationRaw, int width, int height,
            List<MeasureRegion> measures, List<Staff> staffs, List<AccidentalCandidate> candidates,
            List<Component> heads, List<Component> headerAccidentals, RawCourtesyBudget rawCourtesy,
            byte[] repeatedSharpSource, List<Component> inlineSharpAliases,
            Map<Component, Component> openingChordFlats, List<ScoreRestEvent> verifiedRests) {
        List<ScoreKeyChange> result = new ArrayList<>();
        List<RepeatedSharp> repeatedSharps = new ArrayList<>();
        Staff openingHigh = null, openingLow = null;
        int secondSystem = -1;
        ScoreKeyChange pendingInline = null;
        var sharpHeaders = OpeningSignatureRuns.repeatedTrebleSharps(staffs, labels, gray, width, height);
        var altoHeaders = EnsembleKeySignatures.repeatedAltoHeaders(staffs, candidates.stream()
                .filter(c -> c.label() == OmrMeasurePostProcessor.CLEF_OR_KEY)
                .map(c -> c.component()).toList(), gray, width, height);
        var headerCandidates = candidates;
        candidates = EnsembleKeySignatures.joinSignatureFragments(labels, width, candidates, staffs);
        candidates = splitSignatureSharps(labels, width, height, candidates, staffs);
        List<CourtesyEnding> courtesyEnds = courtesyEndings(measures, staffs, height);
        for (int measureIndex = 0; measureIndex < measures.size(); measureIndex++) {
            MeasureRegion measure = measures.get(measureIndex);
            Map<Integer, Integer> votes = new HashMap<>();
            SingleReplacement pendingReplacement = null;
            Staff highHeader = null, lowHeader = null;
            int pairedInlineFlats = 0;
            AccidentalCandidate pendingSourceFlat = null;
            LocalFlatColumn localFlats = null, singleStaffChordFlats = null;
            NoteFlat leadFlat = null;
            LocalFlatColumn cancelledChord = null;
            float cancellationX = Float.NaN;
            LocalFlatColumn pairedChord = null;
            boolean incompatibleFlats = false, interlockedFlats = false;
            var inlineSharpVotes = new ArrayList<InlineSharpVote>(2);
            var unprovedSharpAliases = new IdentityHashMap<InlineSharpVote, Component>();
            var completeInlineSharpOwners = new ArrayList<InlineSharpVote>(3);
            int repeatedFifths = 0;
            boolean fullOpeningSharps = false;
            int emptyWideMeterCopies = 0;
            Integer prior = result.isEmpty() ? null : result.get(result.size() - 1).fifths();
            SignatureGlyph loneNatural = null;
            Staff naturalStaff = null, flatStaff = null;
            float flatEnd = Float.NaN;
            float upperHead = Float.NaN, lowerHead = Float.NaN;
            Integer courtesy =
                    resolveCourtesy(
                            CourtesyCancellation.courtesyVotesAt(
                                    labels,
                                    gray,
                                    repeatedSharpSource,
                                    width,
                                    height,
                                    courtesyEnds,
                                    candidates,
                                    heads,
                                    measureIndex,
                                    prior,
                                    rawCourtesy),
                            prior);
            if (courtesy != null) votes.put(courtesy, staffs.size() + 1);
            for (Staff staff : staffs) {
                float staffCenter = (staff.top + staff.bottom) * .5f / height;
                float tolerance = staff.gap * .75f / height;
                var ownedRegions = staff.producedRegions;
                boolean physicallyOwned = ownedRegions != null && ownedRegions.containsKey(measure);
                if (!physicallyOwned && (staffCenter < measure.top() - tolerance
                        || staffCenter > measure.bottom() + tolerance)) continue;
                float left = measure.left() * width;
                float boundary = left;
                // A sloping staff can leave the early measure's rectangular band while still
                // owning that region. Only its earliest physical measure owns the row header.
                boolean firstInRow = true;
                if (physicallyOwned) {
                    for (MeasureRegion other : ownedRegions.keySet())
                        if (other.left() < measure.left()) firstInRow = false;
                } else {
                    for (MeasureRegion other : measures)
                        if (other.left() < measure.left()
                                && staffCenter >= other.top() - tolerance
                                && staffCenter <= other.bottom() + tolerance) firstInRow = false;
                }
                if (firstInRow && staff.count <= 2) {
                    if (staff.index == 0) highHeader = staff;
                    if (staff.index == 1) lowHeader = staff;
                }
                if (firstInRow && staff.count == 2 && staff.index == 0 && headerAccidentals != null
                        && sameRaster(gray, annotationRaw) && gray != annotationRaw && (prior == null || prior == -2))
                    ClefFrameEvidence.reservePairedFlatGlyphs(labels, gray, annotationRaw, width, height, measure, staffs,
                            candidates, heads, 2, headerAccidentals);
                var headerRun = sharpHeaders.get(staff);
                if (firstInRow && headerRun != null
                        && boundary >= headerRun.start() - staff.gap
                        && boundary < headerRun.end() + staff.gap * 6)
                    repeatedFifths = headerRun.fifths();
                if (measureIndex == 0 && firstInRow && staff.count == 1 && sameRaster(gray, annotationRaw)) {
                    var frame = headerPrintedFrame(staff, boundary);
                    var proof = PairedStaffHeader.openingClefSignature(labels, gray, annotationRaw,
                            width, height, boundary, frame.pitchBottom - 4 * frame.pitchGap, frame.pitchGap);
                    if (proof != null) {
                        if (headerAccidentals != null) for (var c : headerCandidates)
                            if (c.component().centerX() >= proof.sharpLeft() && c.component().centerX() <= proof.sharpRight())
                                headerAccidentals.add(c.component());
                        votes.merge(proof.fifths(), 1, Integer::sum);
                        continue;
                    }
                }
                if (firstInRow && staff.count == 1) {
                    var provedFlats = measureIndex == 0
                            ? OpeningSignatureRuns.openingHeaderFlats(labels, gray, repeatedSharpSource, width, height,
                                    headerCandidates, heads, staff, boundary)
                            : List.<AccidentalCandidate>of();
                    if (provedFlats.isEmpty() && (prior == null || prior == -3))
                        provedFlats = OpeningSignatureRuns.compressedAltoThreeFlatHeader(labels, gray, repeatedSharpSource, width,
                                height, headerCandidates, heads, staff, boundary);
                    if (!provedFlats.isEmpty()) {
                        if (headerAccidentals != null)
                            for (var flat : provedFlats) headerAccidentals.add(flat.component());
                        votes.merge(-provedFlats.size(), 1, Integer::sum);
                        continue;
                    }
                }
                Component clef = null;
                for (AccidentalCandidate candidate : candidates) {
                    Component c = candidate.component();
                    // An overlapping earlier rectangle can precede the real system header.
                    // A clef immediately beside this boundary still owns its full signature.
                    // Dense signatures and their meter can place the playable edge farther
                    // away. Unlike joined flats, a treble clef extends beyond both outer rules.
                    if ((firstInRow || boundary - c.maxX() <= staff.gap * 2.2f)
                            && (candidate.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                                    || firstInRow
                                            && candidate.label() == OmrMeasurePostProcessor.SYMBOL
                                            && completeHeaderTreble(c, staff))
                            && (c.maxX() < boundary
                                    || firstInRow
                                            && candidate.label()
                                                    == OmrMeasurePostProcessor.CLEF_OR_KEY
                                            && c.minX() - boundary <= staff.gap * 4
                                            && c.maxX() - boundary <= staff.gap * 7
                                            && completeHeaderTreble(c, staff))
                            && c.maxX() > boundary - staff.gap * (firstInRow ? 16 : 10)
                            && (c.maxY() - c.minY() > staff.gap * 4.5f
                                            && c.maxX() - c.minX() > staff.gap * 1.1f
                                    || firstInRow
                                            && (BassClefHeaders.rawBassClef(c, labels, gray, width, height, staff)
                                                || trackedBassHeader(c, labels, gray, repeatedSharpSource,
                                                        width, height, staff, boundary)))
                            && (completeHeaderTreble(c, staff)
                                    || c.centerY() > staff.top - staff.gap
                                            && c.centerY() < staff.bottom + staff.gap)
                            && (clef == null
                                    || completeHeaderClef(c, staff)
                                            && !completeHeaderClef(clef, staff)
                                    || completeHeaderClef(c, staff)
                                                    == completeHeaderClef(clef, staff)
                                            && c.maxX() > clef.maxX())) clef = c;
                }
                if (firstInRow && (clef == null || !completeHeaderClef(clef, staff))) {
                    Component joined =
                            OpeningSignatureRuns.fragmentedHeaderClef(candidates, gray, width, height, staff, boundary);
                    if (joined == null && measureIndex == 0 && clef != null)
                        joined = OpeningSignatureRuns.openingTrebleWithSplitWaist(candidates, gray, width, height, staff, boundary, clef);
                    if (joined != null) clef = joined;
                }
                if (measureIndex == 0 && firstInRow) {
                    var slopingSharps = slopingLeftTrebleSharps(labels, gray, repeatedSharpSource,
                            width, height, headerCandidates, staff, clef, boundary);
                    if (!slopingSharps.isEmpty()) {
                        if (headerAccidentals != null)
                            for (var sharp : slopingSharps) headerAccidentals.add(sharp.component());
                        votes.merge(slopingSharps.size(), 1, Integer::sum);
                        continue;
                    }
                }
                if (firstInRow && clef == null && altoHeaders.containsKey(staff)
                        && altoHeaders.get(staff).maxX() < boundary)
                    clef = altoHeaders.get(staff);
                if (firstInRow && staff.count == 1 && clef != null
                        && (prior == null || prior == 0 || prior == -1)) {
                    pendingSourceFlat = verifiedTrebleFlatPrefix(labels, gray, repeatedSharpSource,
                            width, height, staff, measure, clef, headerCandidates, heads, Integer.valueOf(-1).equals(prior));
                }
                if (clef != null) left = clef.maxX() + staff.gap * .2f;
                float right = Math.min(measure.right() * width, left + staff.gap * 10.5f);
                var rawHeader =
                        firstInRow && clef != null && completeHeaderTreble(clef, staff)
                                ? printedHeaderSymbols(gray, width, height, left, right, staff)
                                : List.<SignatureGlyph>of();
                float firstHead = Float.MAX_VALUE;
                Component possibleSharpAlias = null;
                for (Component head : heads) {
                    if (head.centerX() < left - staff.gap * .2f || head.centerX() > right) continue;
                    // Ledger notes from the neighboring system cannot truncate this header.
                    if (head.centerX() < boundary
                            && (head.centerY() < measure.top() * height
                                    || head.centerY() > measure.bottom() * height)) continue;
                    if (EnsembleKeySignatures.headerSharpOwnsFragment(rawHeader, head, clef, staff)) continue;
                    Staff owner = nearestHeadStaff(staffs, head.centerY());
                    if (owner != staff) continue;
                    if (inlineSharpAliases != null && !firstInRow && clef == null && possibleSharpAlias == null
                            && possibleInlineSharpAlias(labels, width, staff, boundary, head)) {
                        possibleSharpAlias = head;
                    } else firstHead = Math.min(firstHead, head.minX());
                }
                if (Float.isFinite(firstHead))
                    right = Math.min(right, firstHead - staff.gap * .28f);
                if (!firstInRow && clef == null && staff.count == 2 && staffs.size() == 2) {
                    if (staff.index == 0) upperHead = firstHead;
                    if (staff.index == 1) lowerHead = firstHead;
                }
                if (measureIndex == 0 && firstInRow && staff.count == 1 && clef == null
                        && firstHead < width && firstHead - boundary >= 2 * staff.gap) {
                    var sharp = insetAltoSharp(labels, gray, repeatedSharpSource, width, height,
                            staff, candidates, boundary, firstHead);
                    if (sharp != null) {
                        if (headerAccidentals != null) headerAccidentals.add(sharp);
                        votes.merge(1, 1, Integer::sum);
                        continue;
                    }
                }
                if (right <= left) continue;
                if (measureIndex == 0 && firstInRow && staff.count == 2 && staff.index == 0
                        && clef != null && completeHeaderTreble(clef, staff) && rawHeader.size() == 3
                        && firstHead >= boundary + staff.gap * 2f)
                    fullOpeningSharps = recoveredOpeningSharpRun(gray, repeatedSharpSource,
                            width, height, staff, clef, left, boundary);


                if (headerAccidentals != null && firstInRow && clef == null && prior != null)
                    retainRepeatedHeaderAcrossBarEdge(labels, gray, annotationRaw, width, height, headerAccidentals,
                            candidates, staff, prior, boundary, firstHead);

                if (headerAccidentals != null && firstInRow && prior != null
                        && prior >= 5 && prior <= 7 && clef != null && completeHeaderTreble(clef, staff)
                        && firstHead - boundary >= staff.gap && firstHead - boundary <= staff.gap * 3) {
                    // Sample the uncovered staff between the repeated signature and its first head.
                    var rules = PrintedDirectionStaff.printedRules(
                            gray, width, height, (boundary + firstHead) * .5f, staff.bottom, staff.gap);
                    if (rules != null && Math.abs(rules[0] - staff.bottom) <= staff.gap * .26f
                            && Math.abs(rules[1] - staff.gap) <= staff.gap * .08f) {
                        var printedStaff = new Staff(rules[0] - 4 * rules[1], rules[0], rules[1]);
                        var printedHeader = printedHeaderSymbols(gray, width, height, left, right, printedStaff);
                        retainRepeatedSharpHeaderOwners(
                                headerAccidentals, candidates, printedHeader, clef, printedStaff,
                                prior, boundary, firstHead);
                    }
                }

                java.util.Set<AccidentalCandidate> corroboratedSharps =
                        orderedRawHeaderSharps(
                                labels,
                                gray,
                                width,
                                height,
                                candidates,
                                clef,
                                staff,
                                staffs,
                                firstInRow,
                                left,
                                right);
                if (corroboratedSharps.isEmpty() && firstInRow && clef != null
                        && completeHeaderTreble(clef, staff))
                    corroboratedSharps = orderedStaffOverlaidHeaderSharps(
                            labels, gray, width, height, candidates, clef, staff, boundary, right);
                List<SignatureGlyph> glyphs = new ArrayList<>();
                Map<AccidentalCandidate, Float> recognized = new HashMap<>();
                float repeatLeft = right;
                for (AccidentalCandidate candidate : candidates) {
                    Component glyph = candidate.component();
                    if (glyph.centerX() < left - staff.gap * .12f
                            || glyph.centerX() > right
                            || glyph.centerY() < staff.top - staff.gap * 2.25f
                            || glyph.centerY() > staff.bottom + staff.gap * 2.25f) continue;
                    // A fragmented semantic double bar may resemble a flat bowl.
                    // Its source column still crosses the complete staff.
                    if (glyph.maxX() - glyph.minX() + 1 <= Math.round(staff.gap * .65f)
                            && SignatureCancellationInk.fullStaffRule(gray, width, height, Math.round(glyph.centerX()), staff))
                        continue;
                    if (headerRepeatRule(gray, width, height, Math.round(glyph.centerX()),
                            glyph.maxX() - glyph.minX() + 1, glyph.maxY() - glyph.minY() + 1, staff)) {
                        repeatLeft = Math.min(repeatLeft, glyph.minX());
                        continue;
                    }
                    int accidental =
                            AccidentalPitchCenters.isNaturalGlyph(labels, width, height, candidate, staff.gap)
                                    ? ScoreNoteEvent.ACCIDENTAL_NATURAL
                                    : isSharpGlyph(labels, width, height, candidate, staff.gap)
                                            ? ScoreNoteEvent.ACCIDENTAL_SHARP
                                            : AccidentalPitchCenters.isFlatGlyph(
                                                            labels, width, height, candidate,
                                                            staff.gap)
                                                    ? ScoreNoteEvent.ACCIDENTAL_FLAT
                                                    : ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
                    // Recover a substantial fragment in a verified header from the printed
                    // sharp. Tiny semantic specks can also occur on nearby meter digits.
                    if (!firstInRow && glyph.centerX() - boundary <= staff.gap * 3.1f
                            && (accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                                    || accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                            && inlineBassClefOwnsFlat(gray, width, height, glyph, boundary, right, staff))
                        continue;
                    float signatureX = glyph.centerX();
                    boolean printedFlat =
                            !corroboratedSharps.contains(candidate)
                                    && (clef != null
                                            || accidental == ScoreNoteEvent.ACCIDENTAL_FLAT)
                                    && PrintedFlatGlyph.matches(
                                            gray,
                                            width,
                                            height,
                                            glyph.minX(),
                                            glyph.minY(),
                                            glyph.maxX(),
                                            glyph.maxY(),
                                            staff.gap);
                    if (printedFlat) accidental = ScoreNoteEvent.ACCIDENTAL_FLAT;
                    if (!firstInRow && prior != null && prior > 1 && prior <= 7 && !printedFlat
                            && accidental == ScoreNoteEvent.ACCIDENTAL_FLAT && glyphs.size() == prior - 1
                            && glyphs.stream().allMatch(g -> g.accidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL)
                            && firstHead - signatureX > 2 * staff.gap
                            && sameRaster(gray, repeatedSharpSource) && gray != repeatedSharpSource
                            && !PrintedFlatGlyph.matches(repeatedSharpSource, width, height, glyph.minX(),
                                    glyph.minY(), glyph.maxX(), glyph.maxY(), staff.gap)) {
                        int row = cancellationNaturalCenter(gray, repeatedSharpSource, width, height,
                                signatureX, glyph.centerY(), staff.bottom, staff.gap);
                        if (row >= 0) {
                            glyphs.add(new SignatureGlyph(signatureX, ScoreNoteEvent.ACCIDENTAL_NATURAL, row, glyph));
                            recognized.put(candidate, signatureX);
                            continue;
                        }
                    }
                    // A detached clef bowl can resemble a flat in the semantic mask.
                    // Require source evidence before rejecting an overlapping symbol.
                    if (gray != null
                            && clef != null
                            && accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                            && glyph.minX() <= clef.maxX()
                            && !printedFlat) continue;

                    if (!printedFlat
                            && (accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                                    || accidental == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                            && clef != null
                                            && glyph.area() >= staff.gap * staff.gap * .18f)) {
                        float printedX =
                                EnsembleKeySignatures.printedSignatureSharpCenter(
                                        gray, width, height, candidate, staff.gap);
                        if (Float.isFinite(printedX)) {
                            accidental = ScoreNoteEvent.ACCIDENTAL_SHARP;
                            // A nearby rule fragment may recover the same printed sharp.
                            // Position it at that glyph so it cannot count as a second sharp.
                            signatureX = printedX;
                        }
                    }
                    // Flats lie in the staff's signature pitch band; text above it does not.
                    if (accidental == ScoreNoteEvent.ACCIDENTAL_FLAT
                            && (glyph.centerY() < staff.top - staff.gap * .8f
                                    || glyph.centerY() > staff.bottom + staff.gap * .8f)) continue;
                    // A cut-time C can leave two apparent spines in its classified shoulder.
                    if (clef != null && accidental == ScoreNoteEvent.ACCIDENTAL_SHARP) {
                        float[] local = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, glyph);
                        Staff localStaff = new Staff(local[0] - 4 * local[1], local[0], local[1]);
                        int cx = Math.round(glyph.centerX()),
                                cy = Math.round(local[0] - 2 * local[1]);
                        Component seed = new Component(4, cx - 1, cx + 1, cy - 1, cy + 1, cx, cy);
                        if (HeaderMeterInk.commonTimeGlyphBounds(
                                        labels,
                                        gray,
                                        width,
                                        height,
                                        seed,
                                        List.of(localStaff),
                                        List.of(clef))
                                != null) continue;
                    }
                    if (accidental != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                        glyphs.add(
                                accidental == ScoreNoteEvent.ACCIDENTAL_NATURAL
                                        ? new SignatureGlyph(
                                                signatureX,
                                                accidental,
                                                AccidentalPitchCenters.naturalGlyphPitch(
                                                        labels, width, height, candidate,
                                                        staff.gap),
                                                glyph)
                                        : new SignatureGlyph(signatureX, accidental));
                        recognized.put(candidate, signatureX);
                    }
                }
                if (clef != null
                        && (!glyphs.isEmpty() || firstInRow && completeHeaderTreble(clef, staff))) {
                    var printed =
                            new ArrayList<>(
                                    printedHeaderSymbols(gray, width, height, left, right, staff));
                    // Keep a full raw body already proved before first-note clipping.
                    // Recomputing contrast on a shorter window can discard pale tips.
                    for (var raw : rawHeader)
                        if (raw.printedBody() != null
                                && raw.printedBody().minX() >= left
                                && raw.printedBody().maxX() <= right
                                && printed.stream()
                                        .noneMatch(g -> Math.abs(g.x() - raw.x()) < staff.gap * .45f))
                            printed.add(raw);
                    if (glyphs.isEmpty())
                        for (var raw : printed)
                            if (firstPrintedHeaderSharp(raw, clef, staff)) {
                                glyphs.add(raw);
                                break;
                            }
                    for (int pass = 0; pass < 7; pass++) {
                        boolean added = false;
                        for (var raw : printed)
                            if (glyphs.stream()
                                            .anyMatch(
                                                    g ->
                                                            g.accidental() == raw.accidental()
                                                                    && Math.abs(g.x() - raw.x())
                                                                            < staff.gap * 1.85f)
                                    && glyphs.stream()
                                            .noneMatch(
                                                    g ->
                                                            Math.abs(g.x() - raw.x())
                                                                    < staff.gap * .45f)) {
                                glyphs.add(raw);
                                added = true;
                            }
                        if (!added) break;
                    }
                }
                if (rawHeader.size() == 1 && glyphs.size() == 1) {
                    var printed = rawHeader.get(0);
                    var classified = glyphs.get(0);
                    var body = printed.printedBody();
                    // A complete F-sharp can leave only a flat-shaped fragment in the mask.
                    if (classified.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                            && body != null && body.minX() >= left && body.maxX() <= right
                            && classified.x() >= body.minX() && classified.x() <= body.maxX()
                            && Math.abs(printed.x() - classified.x()) < staff.gap * .45f
                            && firstPrintedHeaderSharp(printed, clef, staff)) {
                        glyphs.set(0, printed);
                    }
                }
                boolean completeSharpBodies = corroboratePrintedSharpHeader(
                        glyphs, rawHeader, clef, staff, firstInRow, left, right);
                glyphs.sort(Comparator.comparingDouble(SignatureGlyph::x));

                if (!firstInRow && clef == null && courtesy == null)
                    corroborateInlineCancellation(glyphs, recognized, candidates, labels, gray,
                            repeatedSharpSource, width, height, staff, boundary, firstHead, prior, rawCourtesy);
                if (!firstInRow && clef == null && courtesy == null && staff.count == 2
                        && (prior == null || prior == 0)
                        && glyphs.size() == 1 && glyphs.get(0).accidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                        && Float.isFinite(glyphs.get(0).pitchY()) && firstHead - glyphs.get(0).x() > 1.5f * staff.gap) {
                    naturalStaff = staff;
                    loneNatural = glyphs.get(0);
                }
                List<SignatureGlyph> singleBarRun =
                        singleBarCancellationRun(
                                labels,
                                gray,
                                width,
                                height,
                                glyphs,
                                recognized,
                                staff,
                                boundary,
                                firstHead);
                if (singleBarRun.isEmpty() && !firstInRow && clef == null && courtesy == null)
                    singleBarRun = tallLeadingCancellation(glyphs, recognized, candidates, labels,
                            gray, repeatedSharpSource, width, height, staff, boundary, firstHead, prior, rawCourtesy);
                boolean singleBarCancellation = !singleBarRun.isEmpty();
                List<SignatureGlyph> run =
                        singleBarCancellation
                                ? singleBarRun
                                : densestSignatureRun(glyphs, staff.gap);
                if (!singleBarCancellation && !firstInRow && clef == null && courtesy == null
                        && staff.count == 2 && prior != null && Math.abs(prior) == 1 && glyphs.size() == 3) {
                    var chord = cancellationBeforeChord(labels, gray, repeatedSharpSource, width, height,
                            staff, boundary, firstHead, heads, glyphs, recognized, candidates, prior, rawCourtesy);
                    if (chord != null) {
                        float x = glyphs.get(0).x();
                        if (chord.aligns(cancelledChord) && Math.abs(x - cancellationX) <= .25f * staff.gap)
                            pairedChord = chord;
                        else {
                            cancellationX = x;
                            cancelledChord = chord;
                        }
                    }
                }
                boolean needsPair = false;
                if (pendingReplacement != null && !singleBarCancellation && !firstInRow
                        && staff.count == 2 && clef == null && courtesy == null && prior != null
                        && !SignatureCancellationInk.hasDoubleBar(labels, gray, width, height, boundary, staff)
                        && sameRaster(gray, repeatedSharpSource)
                        && pendingReplacement.recover(glyphs, recognized, candidates, labels, gray,
                                repeatedSharpSource, width, height, staff, boundary, firstHead, prior, rawCourtesy)) {
                    run = glyphs.subList(0, 2);
                    needsPair = singleBarCancellation = true;
                }
                // The first chord's accidentals can follow a complete change.
                // Keep them out of the header only when the isolated prefix
                // cancels the actual key and passes the same printed-bar proof.
                if (!singleBarCancellation && !firstInRow && prior != null && prior != 0
                        && SignatureCancellationInk.separatedReplacement(glyphs, run, prior, staff.gap, firstHead)
                        && cancellationEvidence(labels, gray, width, height,
                                run.subList(0, Math.abs(prior)), staff, candidates).cancels(prior)) {
                    needsPair = run.size() == 2;
                    if (!needsPair || staff.count == 2 && clef == null && courtesy == null
                            && glyphs.size() == 4 && sameRaster(gray, repeatedSharpSource)
                            && !SignatureCancellationInk.hasDoubleBar(labels, gray, width, height, boundary, staff))
                        singleBarCancellation = !singleBarCancellationRun(labels, gray, width, height,
                                run, recognized, staff, boundary, firstHead).isEmpty();
                    needsPair &= singleBarCancellation;
                }
                if (measureIndex == 0 && firstInRow && clef != null
                        && completeHeaderClef(clef, staff)
                        && ExplicitEmptySignature.matchesWideMeter(
                                labels, annotationRaw == null ? gray : annotationRaw, width, height,
                                clef.maxX(), firstHead, staff.pitchBottom, staff.pitchGap))
                    emptyWideMeterCopies++;
                if (run.isEmpty()) {
                    if (measureIndex == 0
                            && firstInRow
                            && clef != null
                            && completeHeaderClef(clef, staff)) {
                        int sx = Math.round(clef.maxX() + staff.gap * 2),
                                sy = Math.round(staff.bottom - staff.gap * 2);
                        Component seed = new Component(4, sx - 1, sx + 1, sy - 1, sy + 1, sx, sy);
                        float[] local = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, seed);
                        if (ExplicitEmptySignature.matches(
                                gray, width, height, clef.maxX(), firstHead, local[0], local[1]))
                            votes.put(0, votes.getOrDefault(0, 0) + 1);
                    }
                    continue;
                }
                if (measureIndex == 0 && firstInRow && clef != null
                        && completeHeaderTreble(clef, staff) && !singleBarCancellation) {
                    run = EnsembleKeySignatures.recoverSplitOpeningFlat(
                            labels, gray, width, height, candidates, staff, clef,
                            run, recognized, rawHeader, corroboratedSharps, firstHead);
                }
                // The independent split-flat recovery scans source columns. Keep
                // it from reclaiming a proved repeat after the signature.
                float flatSearchRight = repeatLeft > run.get(run.size() - 1).x() ? repeatLeft : right;
                if (firstInRow && clef != null && !singleBarCancellation && repeatedSharpSource != null
                        && repeatedSharpSource != gray && run.size() >= 3
                        && run.stream().allMatch(glyph -> glyph.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT)) {
                    var terminal = run.get(run.size() - 1);
                    var prefix = run.subList(0, run.size() - 1);
                    float lastFlat = prefix.get(prefix.size() - 1).x();
                    // Keep the crop on the suspected terminal glyph, short of a separate following meter.
                    if (terminal.x() - lastFlat >= staff.gap * 1.5f
                            && orderedSignaturePitches(labels, width, height, prefix, recognized, staff)
                            && !orderedSignaturePitches(labels, width, height, run, recognized, staff)) {
                        float stop = numericMeterAfterFlats(gray, repeatedSharpSource, width, height,
                                lastFlat, Math.min(right, terminal.x() + staff.gap * 1.35f), staff);
                        if (Float.isFinite(stop)) {
                            run = prefix;
                            flatSearchRight = stop;
                        }
                    }
                }
                int flats = 0, sharps = 0, naturals = 0;
                for (SignatureGlyph glyph : run) {
                    if (glyph.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT) flats++;
                    else if (glyph.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP) sharps++;
                    else if (glyph.accidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL) naturals++;
                }
                int rail = SignatureCancellationInk.doubleBarRightRail(labels, gray, width, height, boundary, staff);
                // The shaft of a flat immediately after a single bar can look like a second rail.
                // A lone accidental cannot establish its own double-bar evidence.
                boolean doubleBar = rail >= 0 && (firstInRow || clef != null || run.size() != 1
                        || flats != 1 || Math.abs(rail - run.get(0).x()) > .45f * staff.gap);
                boolean cancelledSignature = false;
                List<SignatureGlyph> completeRun = run;
                // Cancellation naturals precede, rather than replace, the new signature.
                // Require boundary evidence and a single ordered sharp/flat suffix.
                if (naturals > 0
                        && (flats > 0 || sharps > 0)
                        && (doubleBar || singleBarCancellation)) {
                    int split = 0;
                    while (split < run.size()
                            && run.get(split).accidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL)
                        split++;
                    List<SignatureGlyph> suffix = run.subList(split, run.size());
                    if (split == naturals
                            && !suffix.isEmpty()
                            && (flats == 0 || sharps == 0)
                            && (suffix.size() == 1
                                    || orderedSignaturePitches(
                                            labels, width, height, suffix, recognized, staff))) {
                        run = suffix;
                        naturals = 0;
                        cancelledSignature = true;
                    }
                }
                boolean signatureHeader =
                        clef != null
                                && run.get(0).x() < clef.maxX() + staff.gap * 2.2f
                                && firstHead - run.get(run.size() - 1).x() >= staff.gap * 1.35f;
                // Staff lines can cut a flat's bowl away from its spine, producing two semantic
                // components that are individually too incomplete for the local-accidental
                // classifier. Once at least one flat establishes the run's glyph family, count
                // the repeated tall left spines in the same pre-note slot.
                if (flats > 0 && sharps == 0 && naturals == 0 && !cancelledSignature) {
                    int spines =
                            SignatureCancellationInk.countHeaderFlatSpines(
                                    labels,
                                    gray,
                                    width,
                                    height,
                                    left,
                                    flatSearchRight,
                                    staff,
                                    doubleBar && clef == null,
                                    signatureHeader, repeatedSharpSource);
                    // countFlatSpines verifies the alternating fourth/fifth heights;
                    // parallel spines of one sharp cannot establish that ordered run.
                    if (signatureHeader && spines > flats) {
                        float stop = numericMeterAfterFlats(gray, annotationRaw, width, height,
                                run.get(run.size() - 1).x(), right, staff);
                        if (!Float.isFinite(stop) && measureIndex == 0 && firstInRow)
                            stop = pairedNumericMeterAfterFlats(labels, gray, width, height,
                                    run.get(run.size() - 1).x(), boundary, staff, staffs);
                        if (Float.isFinite(stop))
                            spines = SignatureCancellationInk.countHeaderFlatSpines(
                                    labels, gray, width, height, left, stop, staff, false, true, repeatedSharpSource);
                    }
                    if (!firstInRow && clef == null && run.size() == 1
                            && RepeatBarlineNoteAliases.ownsSignatureStem(gray, annotationRaw,
                                    width, height, boundary, run.get(0).x(), staff.top, staff.gap,
                                    staff.index, staff.count)) continue;
                    flats = Math.max(flats, spines);
                    float headerPrefixLimit = left + staff.gap * 2.0f;
                    if (!signatureHeader && firstInRow && clef != null
                            && prior != null && prior <= -4 && flats < -prior
                            && completeHeaderTreble(clef, staff)
                            && firstHead - run.get(run.size() - 1).x() >= staff.gap * 1.65f
                            && rawHeader.stream().anyMatch(glyph -> glyph.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                                    && glyph.printedBody() != null && glyph.x() < headerPrefixLimit)) {
                        // Joined components can hide inner flats and leave only the suffix in the
                        // densest run. The separate shaft endpoints still describe the complete key.
                        int full = SignatureCancellationInk.countHeaderFlatSpines(labels, gray, width, height, left, right,
                                staff, false, true);
                        if (full == -prior) flats = full;
                    }
                }
                if (staff.count == 2 && !firstInRow && clef == null && !doubleBar && !cancelledSignature
                        && flats == 2 && run.size() == 2 && courtesy == null && (prior == null || prior == 0)) {
                    // A rest verified in place of a false head still precedes these signs.
                    // Test compact dyad ownership only for conflicting copies, never to
                    // dismiss a late key just because music has already begun.
                    var pair = EnsembleKeySignatures.localFlatColumn(labels, gray, repeatedSharpSource, width, heads, staff, firstHead,
                            run, recognized, false);
                    if (pair == null) {
                        for (var rest : verifiedRests) {
                            if (rest.measureIndex() != measureIndex || rest.staffIndex() != staff.index
                                    || rest.staffCount() != 2 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                                    || rest.durationBeats() != 1.0) continue;
                            float x = width * (measure.left() + (measure.right() - measure.left())
                                    * rest.positionInMeasure());
                            if (x + staff.gap < run.get(0).x()) {
                                pair = EnsembleKeySignatures.localFlatColumn(labels, gray, repeatedSharpSource, width, heads,
                                        staff, firstHead, run, recognized, true);
                                break;
                            }
                        }
                    }
                    var close = pair != null ? pair : EnsembleKeySignatures.localFlatColumn(labels, gray, repeatedSharpSource,
                            width, heads, staff, firstHead, run, recognized, false, 1.16f);
                    if (close != null && staffs.stream().anyMatch(other -> other != staff
                            && other.index != staff.index && other.count == staff.count
                            && (other.top + other.bottom) * .5f >= measure.top() * height
                            && (other.top + other.bottom) * .5f <= measure.bottom() * height
                            && heads.stream().anyMatch(head -> Math.abs(head.centerX() - close.head()) <= staff.gap * .4f
                                && head.centerY() >= other.top - other.gap
                                && head.centerY() <= other.bottom + other.gap)))
                        singleStaffChordFlats = close;
                    if (pair != null) {
                        incompatibleFlats |= pair.contradicts(localFlats);
                        interlockedFlats |= pair.sharedChord(localFlats);
                        localFlats = pair;
                    }
                }
                // A cut-time fragment before the repeat may be farther from
                // the clef than a key signature. Check it at its printed position.
                if (measureIndex == 0 && firstInRow && staff.count >= 2 && clef != null
                        && doubleBar && flats == 1 && run.size() == 1 && run.get(0).x() < boundary
                        && repeatedCutAtFlat(gray, repeatedSharpSource, width, height, measure,
                                staffs, staff, run.get(0).x())) continue;
                LocalFlatColumn attackFlats = null;
                // A lead note and a chord can share the upper flat on the same
                // attack. Require all three owners, then veto only a lone vote.
                if (staff.count >= 3 && !signatureHeader && courtesy == null && !cancelledSignature
                        && (firstInRow || !doubleBar && clef == null) && flats == run.size()
                        && sameRaster(gray, repeatedSharpSource) && repeatedSharpSource != gray) {
                    if (flats == 1 && staff.index == 0) {
                        leadFlat = flatOnLeadNote(labels, gray, repeatedSharpSource, width, heads, staff,
                                firstHead, run.get(0).x(), recognized);
                    } else if (flats == 2 && staff.index == 1 && leadFlat != null) {
                        var column = EnsembleKeySignatures.localFlatColumn(labels, gray, repeatedSharpSource, width, heads, staff,
                                firstHead, run, recognized, false, 1.16f, .5f);
                        if (leadFlat.sharesAttack(column)) attackFlats = column;
                    }
                }
                int strongest = Math.max(naturals, Math.max(flats, sharps));
                if (strongest > 7
                        || (flats > 0 ? sharps + naturals > 0 : sharps > 0 ? naturals > 0 : false))
                    continue;
                if (strongest < 2 && !doubleBar && !signatureHeader && !singleBarCancellation)
                    continue;
                if (strongest > 1
                        && !doubleBar
                        && firstHead - run.get(run.size() - 1).x() < staff.gap * 1.65f
                        && !orderedSignaturePitches(labels, width, height, run, recognized, staff))
                    continue;
                // A lone signature follows its bar closely; a distant clef fragment does not.
                if (strongest == 1
                        && clef == null
                        && !cancelledSignature
                        && run.get(0).x() - boundary > staff.gap * 3
                        && !(measureIndex == 0 && firstInRow && doubleBar && sharps == 1
                            && run.size() == 1 && staff.count >= 3 && staff.index > 0
                            && staff.index + 1 < staff.count
                            && SquareAltoClef.openingSharp(repeatedSharpSource == null ? annotationRaw : repeatedSharpSource,
                                    width, height, boundary,
                                    staff.bottom, staff.gap, run.get(0).x(), firstHead))) continue;
                // A close flat on a ledger note is a chord accidental. Pairwise
                // intervals alone cannot distinguish it from a signature.
                if (!firstInRow && clef == null && !doubleBar && !cancelledSignature
                        && flats == 2 && run.size() == 2 && firstHead - run.get(1).x() < staff.gap * 1.35f
                        && ledgerFlatAtChord(labels, width, heads, staff, run.get(0).x(), firstHead, recognized))
                    continue;
                if (!firstInRow && staff.count == 2 && clef == null && !doubleBar && !cancelledSignature
                        && naturals == 0 && run.size() == 2 && sharps == 2
                        && EnsembleKeySignatures.ascendingChordSharps(labels, gray, annotationRaw, width, height, boundary,
                                firstHead, staff, heads, run, recognized, inlineSharpAliases)) continue;
                // Close accidentals on a chord are not a new key. Multiple glyphs
                // need a boundary or the ordered fourth/fifth signature pattern.
                if (!signatureHeader
                        && !singleBarCancellation
                        && firstHead - run.get(run.size() - 1).x() < staff.gap * 1.35f
                        && (strongest == 1
                                || !doubleBar
                                        && !orderedSignaturePitches(
                                                labels, width, height, run, recognized, staff)))
                    continue;
                if (measureIndex == 0 && firstInRow && staff.count == 2 && staff.index == 0
                        && clef != null && doubleBar && flats == 2 && sharps == 0 && naturals == 0
                        && run.size() == 2 && EnsembleKeySignatures.openingChordOwnsFlatPair(labels, gray, repeatedSharpSource,
                                width, height, heads, staffs, staff, firstHead, run, recognized, openingChordFlats))
                    continue;
                // Octave chord accidentals can share one column while a third sharp
                // supplies the apparent F/C key order. A signature never repeats
                // two complete sharp glyphs an octave apart in the same column.
                if (!signatureHeader
                        && sharps > 1
                        && stackedSignatureSharpColumn(
                                labels, width, height, run, recognized, staff)) continue;
                Integer resolved =
                        naturals > 0
                                ? KeyVote.cancellation(
                                                cancellationEvidence(
                                                        labels,
                                                        gray,
                                                        width,
                                                        height,
                                                        run,
                                                        staff,
                                                        candidates))
                                        .resolve(prior)
                                : Integer.valueOf(flats > 0 ? -flats : sharps);
                if (resolved == null) continue;
                int fifths = resolved;
                if (firstInRow && prior != null && prior < 0 && fifths == 1 && run.size() == 1
                        && clef != null && completeHeaderTreble(clef, staff)
                        && offPitchLoneHeaderSharp(labels, width, height, staff, run.get(0).x(),
                                recognized, rawHeader, clef))
                    continue;
                if (clef != null
                        && !result.isEmpty()
                        && fifths > 0
                        && result.get(result.size() - 1).fifths() > fifths
                        && run.get(0).x() - clef.maxX() > staff.gap * 2.2f) continue;
                if (signatureHeader
                        && !result.isEmpty()
                        && fifths > 0
                        && result.get(result.size() - 1).fifths() > fifths
                        && EnsembleKeySignatures.unfinishedSharpTail(
                                labels,
                                gray,
                                width,
                                height,
                                candidates,
                                run,
                                staff,
                                firstHead,
                                !cancelledSignature)) continue;
                // A complete ordered repetition retains its header role even when the
                // first note follows closely; its established key is independent evidence.
                boolean repeatedHeader =
                        firstInRow
                                && clef != null
                                && prior != null
                                && prior != 0
                                && fifths == prior
                                && run.size() == Math.abs(prior)
                                && completeRun.size() == run.size()
                                && recognized.size() == run.size()
                                && orderedSignaturePitches(
                                        labels, width, height, run, recognized, staff);
                // One replacement by itself can be local. Wait for both printed
                // copies before voting or removing either prefix from note ownership.
                if (needsPair) {
                    if (!cancelledSignature || fifths != -prior) continue;
                    var copy = new SingleReplacement(staff.index, staff.gap, completeRun.get(0).x(),
                            completeRun.get(1).x(), firstHead, new ArrayList<>(2));
                    if (!copy.printed(recognized, labels, gray, repeatedSharpSource, width)) continue;
                    if (pendingReplacement == null) {
                        pendingReplacement = copy;
                        continue;
                    }
                    if (!copy.matches(pendingReplacement)) continue;
                    if (headerAccidentals != null) headerAccidentals.addAll(pendingReplacement.owners);
                    votes.merge(fifths, 1, Integer::sum);
                }
                if (headerAccidentals != null
                        && (cancelledSignature
                                || repeatedHeader
                                || signatureHeader
                                        && (completeSharpBodies && run.size() == rawHeader.size()
                                                || orderedSignaturePitches(
                                                        labels, width, height, run, recognized, staff))))
                    for (var entry : recognized.entrySet())
                        if (completeRun.stream()
                                .anyMatch(
                                        glyph ->
                                                Math.abs(glyph.x() - entry.getValue())
                                                        < staff.gap * .1f))
                            headerAccidentals.add(entry.getKey().component());
                if (firstInRow && clef != null && completeHeaderTreble(clef, staff)
                        && fifths == 1 && run.size() == 1
                        && run.get(0).accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP) {
                    float x = run.get(0).x();
                    Staff frame = headerPrintedFrame(staff, x);
                    if (recognized.entrySet().stream().anyMatch(entry -> Math.abs(entry.getValue() - x) < 1
                            && Math.abs(entry.getKey().component().centerY() - frame.top) < frame.gap * .33f))
                        repeatedSharps.add(new RepeatedSharp(measureIndex, staff, x));
                }
                if (!firstInRow && clef == null && staff.count == 2 && !cancelledSignature
                        && fifths >= 3 && fifths == run.size() && sharps == fifths) {
                    var vote = new InlineSharpVote(staff, boundary, firstHead, run, recognized);
                    inlineSharpVotes.add(vote);
                    if (possibleSharpAlias != null) unprovedSharpAliases.put(vote, possibleSharpAlias);
                }
                if (possibleSharpAlias != null) continue;
                if (physicallyOwned && firstInRow && staff.count == 1 && clef != null
                        && (prior == null || prior != -1) && fifths == -1 && run.size() == 1
                        && !Float.isFinite(run.get(0).pitchY())
                        && unprovedSoloFlat(labels, gray, repeatedSharpSource, width, height,
                                staff, clef, run.get(0), recognized)) continue;
                if (headerAccidentals != null && !firstInRow && clef == null && doubleBar
                        && !cancelledSignature && fifths >= 3 && fifths == run.size() && sharps == fifths
                        && run.get(0).x() - boundary <= staff.gap * 1.35f
                        && firstHead - run.get(run.size() - 1).x() >= staff.gap * 2.15f
                        && orderedSignaturePitches(labels, width, height, run, recognized, staff))
                    completeInlineSharpOwners.add(new InlineSharpVote(staff, boundary, firstHead, run, recognized));
                if (!firstInRow && clef == null && staff.count == 2 && fifths == -2
                        && (prior == null || prior == 0)
                        && firstHead - run.get(run.size() - 1).x() > 1.5f * staff.gap) {
                    flatStaff = staff;
                    flatEnd = run.get(run.size() - 1).x();
                }
                if (!firstInRow && staff.count == 2 && doubleBar && clef == null && fifths <= -2)
                    pairedInlineFlats |= 1 << staff.index;
                if (fifths == -2 && attackFlats != null) singleStaffChordFlats = attackFlats;
                votes.put(fifths, votes.getOrDefault(fifths, 0) + 1);
            }
            if (measureIndex == 0 && votes.isEmpty()
                    && pairedOpeningSharpBars(labels, gray, annotationRaw, width, height, measure, staffs, headerCandidates))
                votes.put(1, 2);
            if (measureIndex == 0 && votes.isEmpty()
                    && pairedDenseOpeningFlats(labels, gray, repeatedSharpSource, width, height,
                            measure, staffs, headerCandidates))
                votes.put(-4, 2);
            if (measureIndex == 0 && votes.isEmpty()
                    && pairedBassFlatHeader(gray, repeatedSharpSource, width, height, measure, staffs, headerCandidates))
                votes.put(-3, 2);
            if (measureIndex > 0 && votes.isEmpty() && courtesy == null) {
                int paired = BassClefHeaders.pairedSharpChange(labels, gray, repeatedSharpSource, width, height,
                        measure, staffs, heads, inlineSharpAliases, candidates, headerAccidentals,
                        prior == null ? 0 : prior);
                if (paired > 0) votes.put(paired, 2);
            }
            if (emptyWideMeterCopies >= 2 && votes.isEmpty())
                votes.put(0, emptyWideMeterCopies);
            if (measureIndex == 0 && inlineSharpAliases != null && staffs.size() == 2
                    && sameRaster(gray, repeatedSharpSource))
                reserveTallMeterTips(heads, inlineSharpAliases, measure.left() * width, gray,
                        repeatedSharpSource, width, height, staffs.get(0), staffs.get(1));
            if (measureIndex == 0 && votes.isEmpty()
                    && wideOpeningSharps(labels, gray, repeatedSharpSource, width, height,
                            measure, staffs, heads, inlineSharpAliases))
                votes.put(2, 2);
            if (measureIndex == 0 && votes.isEmpty()
                    && pairedOpeningBassSharps(gray, repeatedSharpSource, width, height, measure,
                            staffs, candidates, heads))
                votes.put(2, 2);
            if (measureIndex == 0) {
                int sharps = recoverOpeningSharpFifths(gray, repeatedSharpSource, width, height,
                        measure, staffs, headerCandidates, votes);
                if (sharps > 0) {
                    votes.clear();
                    votes.put(sharps, 2);
                }
            }
            if (fullOpeningSharps && votes.size() == 1 && votes.containsKey(2)) {
                votes.remove(2);
                votes.put(4, 1);
            }
            if (votes.isEmpty() && pairedChord != null) {
                votes.put(0, 2);
                if (openingChordFlats != null) {
                    pairedChord.assignTo(openingChordFlats);
                    cancelledChord.assignTo(openingChordFlats);
                }
            }
            if (votes.isEmpty() && prior != null && (Math.abs(prior) == 2 || Math.abs(prior) == 3)
                    && upperHead < width && lowerHead < width && staffs.get(0).index == 0) {
                float boundary = measure.left() * width;
                var upper = SignatureCancellationInk.printedCancellation(labels, gray, repeatedSharpSource, width, height,
                        staffs.get(0), boundary, upperHead, prior, candidates, rawCourtesy);
                if (!upper.isEmpty()) {
                    var lower = SignatureCancellationInk.printedCancellation(labels, gray, repeatedSharpSource, width, height,
                            staffs.get(1), boundary, lowerHead, prior, candidates, rawCourtesy);
                    boolean aligned = lower.size() == upper.size();
                    for (int i = 0; aligned && i < lower.size(); i++)
                        aligned = Math.abs(upper.get(i).x() - lower.get(i).x()) <= .25f * staffs.get(0).gap;
                    if (aligned) votes.put(0, 2);
                }
            }
            if (naturalStaff != null && flatStaff != null && naturalStaff.index != flatStaff.index
                    && votes.size() == 1 && votes.getOrDefault(-2, 0) == 1
                    && Math.abs(loneNatural.x() - flatEnd) <= .25f * naturalStaff.gap) {
                float boundary = measure.left() * width;
                var a = disputedCancellation(gray, repeatedSharpSource, width, height, naturalStaff,
                        boundary, loneNatural.x(), candidates, rawCourtesy);
                var b = a.isEmpty() ? List.<SignatureGlyph>of()
                        : disputedCancellation(gray, repeatedSharpSource, width, height, flatStaff,
                                boundary, flatEnd, candidates, rawCourtesy);
                if (!b.isEmpty() && Math.abs(a.get(0).x() - b.get(0).x()) <= .25f * naturalStaff.gap) {
                    var first = cancellationEvidence(labels, gray, width, height, a, naturalStaff, candidates);
                    var second = cancellationEvidence(labels, gray, width, height, b, flatStaff, candidates);
                    // The prior is unknown or already neutral. Withdraw the
                    // contradicted vote without creating a new signature.
                    if (first.cancels(2) || first.cancels(-2) || second.cancels(2) || second.cancels(-2))
                        votes.clear();
                }
            }
            // The two aligned dyads have different written intervals, so the flats
            // cannot be copies of one signature. Preserve all independent votes.
            if (votes.size() == 1 && votes.getOrDefault(-2, 0) == 1) {
                if (singleStaffChordFlats != null) {
                    if (openingChordFlats != null) singleStaffChordFlats.assignTo(openingChordFlats);
                    votes.clear();
                } else if (incompatibleFlats) votes.clear();
            }
            // The same fourth can appear on both staves. Require four proved
            // chord owners and horizontally interlocked glyphs on each staff.
            if (interlockedFlats && votes.size() == 1 && votes.getOrDefault(-2, 0) == 2) votes.clear();
            if (courtesy == null && inlineSharpVotes.size() == 2
                    && (votes.size() == 2 || unprovedSharpAliases.size() == 1)) {
                var provisional = inlineSharpVotes.stream().filter(unprovedSharpAliases::containsKey)
                        .findFirst().orElse(null);
                var other = provisional == inlineSharpVotes.get(0) ? inlineSharpVotes.get(1) : inlineSharpVotes.get(0);
                var alias = unprovedSharpAliases.get(provisional);
                if (alias == null || aliasIsFirstInlineSharp(provisional, other, alias)) {
                    int pairedFifths = InlineSharpEvidence.pairedInlineSharpFifths(labels, gray, repeatedSharpSource,
                            width, height, inlineSharpVotes, candidates, headerAccidentals);
                    if (pairedFifths > 0) {
                        votes.put(pairedFifths, 2);
                        if (alias != null) inlineSharpAliases.add(alias);
                    }
                }
            }
            // Complete a partial count only for this row. Keep cancellations and stronger votes.
            if (repeatedFifths > 0 && !votes.isEmpty() && !votes.containsKey(0)
                    && java.util.Collections.min(votes.keySet()) > 0
                    && java.util.Collections.max(votes.keySet()) <= repeatedFifths)
                votes.merge(repeatedFifths, 3, Integer::sum);
            if (measureIndex == 0 && sharpHeaders.isEmpty() && votes.size() == 1
                    && votes.containsKey(1) && courtesy == null) {
                var pair = OpeningSignatureRuns.pairedOpeningSharps(staffs, candidates, labels, gray, width, height);
                float edge = measure.left() * width;
                if (pair != null && edge >= pair.end() - staffs.get(0).gap * .5f
                        && edge <= pair.end() + staffs.get(0).gap * 5)
                    votes.merge(2, 3, Integer::sum);
            }
            if (measureIndex == 0 && votes.isEmpty() && staffs.size() >= 3
                    && staffs.get(0).count == staffs.size() && gray != null) {
                int start = Math.round(measure.left() * width);
                int witnesses = 0, first = -1;
                for (var line : staffs) {
                    var local = headerPrintedFrame(line, start - 3 * line.gap);
                    int center = PairedSharpHeader.ensembleSingle(gray, width, height, start,
                            local.top, local.gap, line.index == 0 ? 0 : line.index+1 == line.count ? 1 : .5f);
                    if (line.index == 0) first = center;
                    if (first < 0) break;
                    if (center >= 0 && Math.abs(center-first) < .45f*line.gap) witnesses++;
                }
                if (witnesses >= 3 && witnesses*4 >= 3*staffs.size()) votes.put(1, witnesses);
            }
            if (votes.isEmpty() && courtesy == null && pendingSourceFlat != null) {
                votes.put(-1, 1);
                if (headerAccidentals != null) headerAccidentals.add(pendingSourceFlat.component());
            }
            int bestFifths = 0, bestVotes = 0;
            boolean tiedBest = false;
            for (Map.Entry<Integer, Integer> vote : votes.entrySet()) {
                if (vote.getValue() > bestVotes) {
                    bestFifths = vote.getKey();
                    bestVotes = vote.getValue();
                    tiedBest = false;
                } else if (vote.getValue() == bestVotes) {
                    tiedBest = true;
                }
            }
            if (tiedBest && measureIndex == 0 && staffs.size() >= 4 && votes.size() == 2
                    && votes.getOrDefault(1, 0) == bestVotes && votes.getOrDefault(2, 0) == bestVotes
                    && staffs.get(0).count == staffs.size() && courtesy == null) {
                int start = Math.round(measure.left() * width);
                int witnesses = 0, first = -1;
                for (var line : staffs) {
                    var local = headerPrintedFrame(line, start - 3 * line.gap);
                    int center = ChoralTreble.pair(labels, gray, width, height, start, local.top, local.gap);
                    if (center < 0) continue;
                    if (first < 0) first = center;
                    if (Math.abs(center - first) < .5f * line.gap) witnesses++;
                }
                if (witnesses >= 3 && witnesses * 4 >= 3 * staffs.size()) {
                    bestFifths = 2;
                    tiedBest = false;
                }
            }
            if (!tiedBest && bestFifths == 2 && measureIndex == 0 && staffs.size() >= 4
                    && staffs.get(0).count == staffs.size() && courtesy == null) {
                int start = Math.round(measure.left()*width);
                int witnesses = 0, first = -1;
                for (var line : staffs) {
                    var local = headerPrintedFrame(line, start - 3*line.gap);
                    int center = PairedSharpHeader.ensembleThird(labels, gray, width, height, start,
                            local.top, local.gap, line.index == 0);
                    if (line.index == 0) first = center;
                    if (first < 0) break;
                    if (center >= 0 && Math.abs(center-first) < .4f*line.gap) witnesses++;
                }
                if (witnesses >= 3 && witnesses*4 >= 3*staffs.size()) bestFifths = 3;
            }
            if (measureIndex == 0 && bestVotes == 1 && courtesy == null && staffs.size() == 2
                    && staffs.get(0).count == 2 && staffs.get(1).count == 2) {
                int edge = Math.round(measure.left() * width);
                var top = headerPrintedFrame(staffs.get(0), edge - 3 * staffs.get(0).gap);
                var bottom = headerPrintedFrame(staffs.get(1), edge - 3 * staffs.get(1).gap);
                int paired = PairedFlatHeader.count(labels, gray, width, height, edge,
                        top.top, top.gap, bottom.top, bottom.gap);
                if (paired > 0) {
                    bestFifths = -paired;
                    tiedBest = false;
                }
            }

            if (highHeader != null && lowHeader != null && highHeader.count == 2) {
                if (measureIndex == 0) {
                    openingHigh = highHeader;
                    openingLow = lowHeader;
                } else if (secondSystem < 0) secondSystem = measureIndex;
                // A complete pair of clef-relative runs can recover truncated header votes.
                // Require a second system witness before shortening or backdating a key.
                if (courtesy == null && !tiedBest && bestVotes > 0 && Math.abs(bestFifths) >= 2
                        && (measureIndex == 0 || measureIndex == secondSystem
                                || prior != null && prior * bestFifths > 0 && Math.abs(prior) > Math.abs(bestFifths))) {
                    int full = PairedStaffHeader.pairedFifths(labels, gray, width, height,
                            Math.round(measure.left() * width), highHeader.top, highHeader.gap,
                            lowHeader.top, lowHeader.gap, bestFifths < 0);
                    if (measureIndex == 0 && Math.abs(full) > Math.abs(bestFifths)) bestFifths = full;
                    if (prior != null && full == prior) bestFifths = full;
                    if (measureIndex == secondSystem && openingHigh != null && full != 0
                            && (prior == null || result.size() == 1 && result.get(0).measureIndex() == 0
                                    && prior * bestFifths > 0 && Math.abs(prior) > Math.abs(bestFifths))) {
                        int opening = PairedStaffHeader.pairedFifths(labels, gray, width, height,
                                Math.round(measures.get(0).left() * width), openingHigh.top, openingHigh.gap,
                                openingLow.top, openingLow.gap, bestFifths < 0);
                        if ((opening == full && Math.abs(full) >= Math.abs(bestFifths))
                                || (opening == bestFifths && prior == null)) {
                            bestFifths = opening;
                            if (prior == null) result.add(new ScoreKeyChange(0, opening));
                            else result.set(0, new ScoreKeyChange(0, opening));
                        }
                    }
                }
            }
            if (highHeader != null && prior != null && courtesy == null && !tiedBest && bestVotes == 1
                    && prior * bestFifths > 0 && Math.abs(prior) > Math.abs(bestFifths) && Math.abs(bestFifths) >= 2) {
                int edge = Math.round(measure.left() * width);
                if (PairedStaffHeader.confirmsFifths(labels, gray, width, height, edge,
                                highHeader.top, highHeader.gap, ScoreNoteEvent.CLEF_TREBLE, prior)
                        || lowHeader != null && PairedStaffHeader.confirmsFifths(labels, gray, width, height, edge,
                                lowHeader.top, lowHeader.gap, ScoreNoteEvent.CLEF_BASS, prior))
                    bestFifths = prior;
            }

            // The outer pair of staves may disagree on a dense replacement signature.
            // Keep the longer vote provisional until the next full header and the
            // cancelling naturals independently support the transition.
            if (pairedInlineFlats == 3 && tiedBest && bestVotes == 1 && votes.size() == 2
                    && result.isEmpty() && secondSystem < 0 && measureIndex > 0 && courtesy == null)
                pendingInline = new ScoreKeyChange(measureIndex, java.util.Collections.min(votes.keySet()));

            // An unresolved disagreement cannot establish a score-wide key.
            if (!tiedBest && bestVotes > 0
                    && (result.isEmpty() || result.get(result.size() - 1).fifths() != bestFifths)) {
                retainAlignedInlineSharpOwners(completeInlineSharpOwners, bestFifths, headerAccidentals);
                result.add(new ScoreKeyChange(measureIndex, bestFifths));
            }
        }
        if (!result.isEmpty() && result.get(0).measureIndex() > 0 && result.get(0).fifths() == 1
                && sameOpeningSharps(staffs, measures.get(0), measures.get(result.get(0).measureIndex()),
                        repeatedSharpSource == null ? gray : repeatedSharpSource, width, height))
            result.set(0, new ScoreKeyChange(0, 1));
        if (pendingInline != null && !result.isEmpty() && result.get(0).measureIndex() == secondSystem
                && result.get(0).fifths() == pendingInline.fifths()
                && openingHigh != null && openingLow != null) {
            int edge = Math.round(measures.get(0).left() * width);
            int change = Math.round(measures.get(pendingInline.measureIndex()).left() * width);
            var opening = PairedSharpHeader.cancelledOpening(labels, gray, width, height, edge, change,
                    openingHigh.top, openingHigh.gap, openingLow.top, openingLow.gap);
            if (opening != null) {
                result.set(0, pendingInline);
                result.add(0, new ScoreKeyChange(0, opening.fifths()));
                // Retain the bar's first actual notes, excluding only crossbars in the signature.
                if (inlineSharpAliases != null) for (var head : heads) {
                    if (head.centerX() < opening.start() || head.centerX() > opening.end()
                            || head.maxX() - head.minX() > 1.55f*openingHigh.gap || head.maxY() - head.minY() > 1.7f*openingHigh.gap) continue;
                    if (head.centerY() >= openingHigh.top - 1.5f*openingHigh.gap
                            && head.centerY() <= openingHigh.bottom + .5f*openingHigh.gap
                            || head.centerY() >= openingLow.top - .5f*openingLow.gap
                            && head.centerY() <= openingLow.bottom + 1.5f*openingLow.gap)
                        inlineSharpAliases.add(head);
                }
            }
        }
        var ownedHeads = InlineSharpEvidence.recoverRepeatedInlineSharp(result, repeatedSharps, measures, staffs, candidates, heads,
                labels, repeatedSharpSource == null ? gray : repeatedSharpSource, width, height);
        if (inlineSharpAliases != null) inlineSharpAliases.addAll(ownedHeads);
        return List.copyOf(result);
    }

    /** A signature sharp can have the vertical extent of a quarter rest. */
    static boolean printedHeaderOwnsQuarterRest(
            ScoreRestEvent rest, List<MeasureRegion> measures, List<Staff> staffs, List<Component> signature,
            byte[] gray, byte[] source, int width, int height) {
        int m = rest.measureIndex();
        if (m < 0 || m >= measures.size() || rest.staffIndex() != 0 || rest.staffCount() != 1
                || rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != 1
                || rest.positionInMeasure() > .065f) return false;
        var measure = measures.get(m);
        if (m > 0 && measure.top() <= measures.get(m - 1).bottom()) return false;
        float gap = (measure.bottom() - measure.top()) * height / 8.2f;
        if (gap < 10 || gap > 25) return false;
        float x = (measure.left() + rest.positionInMeasure() * (measure.right() - measure.left())) * width;
        float y = rest.pageY() * height;
        float halfHeight = rest.pageHeight() * height * .5f;
        for (var glyph : signature) {
            if (Math.abs(glyph.centerX() - x) > gap * .24f
                    || Math.abs(glyph.centerY() - y) > gap * .43f
                    || Math.abs(glyph.minY() - (y - halfHeight)) > gap * .42f
                    || Math.abs(glyph.maxY() - (y + halfHeight)) > gap * .42f
                    || glyph.maxX() - glyph.minX() > gap * 1.4f) continue;
            int margin = Math.round(gap * .22f);
            int left = Math.max(0, glyph.minX() - margin);
            int top = Math.max(0, glyph.minY() - margin);
            int right = Math.min(width - 1, glyph.maxX() + margin);
            int bottom = Math.min(height - 1, glyph.maxY() + margin);
            var owner = WrittenAccidentalSelection.accidentalReferenceHead(x, y, gap);
            if (DoubleSharpEvidence.rawSharpInBounds(gray,width,height,owner,gap,left,right,top,bottom,true)
                    && DoubleSharpEvidence.rawSharpInBounds(source,width,height,owner,gap,left,right,top,bottom,true))
                return true;
        }
        // Some repeated key signatures have one printed body missing from the semantic
        // owner list. Require the rest's entire body and an independent preceding sharp.
        var staff = nearestHeadStaff(staffs,y);
        if (staff == null || Math.abs(staff.gap-gap) > gap * .16f
                || halfHeight < gap * 1.35f || halfHeight > gap * 1.7f) return false;
        int left = Math.round(x-gap*.55f), right = Math.round(x+gap*.87f);
        int top = Math.round(y-halfHeight-gap*.12f), bottom = Math.round(y+halfHeight+gap*.16f);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return false;
        var owner = WrittenAccidentalSelection.accidentalReferenceHead(x,y,gap);
        for (var plane : List.of(gray,source)) {
            if (!DoubleSharpEvidence.rawSharpInBounds(plane,width,height,owner,gap,left,right,top,bottom,true))
                return false;
            var symbols = printedHeaderSymbols(plane,width,height,
                    x-gap*6.4f,x-gap*.42f,staff);
            if (symbols.stream().noneMatch(glyph -> glyph.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && glyph.printedBody() != null && x-glyph.x() >= gap*.75f && x-glyph.x() <= gap*4.25f))
                return false;
        }
        return true;
    }

    /** Complete matching runs after a double bar own their exact source glyphs. */
    private static void retainAlignedInlineSharpOwners(
            List<InlineSharpVote> votes, int fifths, List<Component> headerAccidentals) {
        if (headerAccidentals == null || votes.size() < 2) return;
        for (var vote : votes) {
            if (vote.run().size() != fifths) continue;
            boolean matched = votes.stream().anyMatch(other -> sameInlineSharpColumns(vote, other));
            if (matched)
                for (var entry : vote.owners().entrySet())
                    if (vote.run().stream().anyMatch(glyph ->
                            Math.abs(glyph.x() - entry.getValue()) < vote.staff().gap * .1f))
                        headerAccidentals.add(entry.getKey().component());
        }
    }

    private static boolean sameInlineSharpColumns(InlineSharpVote a, InlineSharpVote b) {
        float gap = a.staff().gap;
        if (a.staff().index == b.staff().index || a.staff().count != b.staff().count
                || Math.abs(a.boundary() - b.boundary()) > 1
                || Math.abs(gap - b.staff().gap) > gap * .12f
                || a.run().size() != b.run().size()) return false;
        for (int i = 0; i < a.run().size(); i++)
            if (Math.abs(a.run().get(i).x() - b.run().get(i).x()) > gap * .24f) return false;
        return true;
    }

    private static boolean possibleInlineSharpAlias(byte[] labels, int width, Staff staff,
            float boundary, Component head) {
        if (staff.count != 2 || head.minX() > boundary + staff.gap * .28f
                || head.centerX() < boundary - staff.gap * .18f
                || head.centerX() > boundary + staff.gap * .60f
                || head.area() != (head.maxX() - head.minX() + 1) * (head.maxY() - head.minY() + 1)) return false;
        if (!InlineSharpEvidence.inlineSharpContains(head, staff, head.centerX())) return false;
        for (int y = head.minY(); y <= head.maxY(); y++)
            for (int x = head.minX(); x <= head.maxX(); x++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.NOTEHEAD) return false;
        return true;
    }

    private static boolean aliasIsFirstInlineSharp(InlineSharpVote partial, InlineSharpVote complete,
            Component alias) {
        if (partial.run().size() + 1 != complete.run().size()) return false;
        float x = complete.run().get(0).x();
        return Math.abs(x - alias.centerX()) <= partial.staff().gap * .40f
                && InlineSharpEvidence.inlineSharpContains(alias, partial.staff(), x);
    }

    /** Same original ending selection, prepared once without querying raw ink. */
    private static List<CourtesyEnding> courtesyEndings(
            List<MeasureRegion> measures, List<Staff> staffs, int height) {
        var endings = new ArrayList<CourtesyEnding>();
        for (Staff staff : staffs) {
            float center = (staff.top + staff.bottom) * .5f / height, gap = staff.gap;
            int last = -1;
            for (int i = 0; i < measures.size(); i++) {
                var m = measures.get(i);
                if (staff.producedRegions != null && !staff.producedRegions.isEmpty()) {
                    if (!staff.producedRegions.containsKey(m)) continue;
                } else if (center < m.top() - gap / height || center > m.bottom() + gap / height) {
                    continue;
                }
                if (last < 0 || m.right() >= measures.get(last).right()) last = i;
            }
            if (last < 0 || last + 1 >= measures.size()) continue;
            var measure = measures.get(last);
            var next = measures.get(last + 1);
            if (next.top() <= measure.top() + gap * 3 / height
                    && !hasIndependentCourtesySuccessor(staff, next, staffs)) continue;
            endings.add(new CourtesyEnding(staff, last, measure.right()));
        }
        return List.copyOf(endings);
    }

    /** Curved measure boxes can overlap even though their proved staff owners are separate. */
    private static boolean hasIndependentCourtesySuccessor(Staff ending, MeasureRegion next, List<Staff> staffs) {
        var source = ending.provedContinuation;
        if (ending.count != 1 || source == null || source.courtesyCancellation == null) return false;
        Staff successor = null;
        for (var staff : staffs) {
            if (staff == ending || staff.producedRegions == null || !staff.producedRegions.containsKey(next))
                continue;
            if (successor != null || staff.count != 1
                    || staff.top - ending.bottom < Math.min(ending.gap, staff.gap)*2) return false;
            successor = staff;
        }
        return successor != null;
    }

    private static Integer resolveCourtesy(List<KeyVote> evidence, Integer prior) {
        if (evidence == null || evidence.isEmpty()) return null;
        Integer resolved = null;
        for (KeyVote vote : evidence) {
            Integer value = vote.resolve(prior);
            if (value == null || resolved != null && !resolved.equals(value)) return null;
            resolved = value;
        }
        return resolved;
    }

    /** A displaced staff frame can merge neighboring sharps in a dense opening run. */
    private static boolean recoveredOpeningSharpRun(byte[] gray, byte[] source, int width, int height,
            Staff staff, Component clef, float left, float boundary) {
        if (gray == null || source == null || boundary - left < staff.gap * 4
                || boundary - left > staff.gap * 6) return false;
        float gap = staff.gap;
        float hint = staff.bottom - gap * .85f;
        float sample = boundary + gap * 1.4f;
        var first = PrintedDirectionStaff.printedRules(gray, width, height, sample, hint, gap);
        var second = PrintedDirectionStaff.printedRules(gray, width, height, sample + gap * 1.1f, hint, gap);
        if (first == null || second == null || Math.abs(first[0] - second[0]) > gap * .24f
                || Math.abs(first[1] - second[1]) > gap * .08f
                || staff.bottom - first[0] < gap * .63f || staff.bottom - first[0] > gap * 1.15f)
            return false;
        var printed = new Staff(first[0] - 4 * first[1], first[0], first[1]);
        float right = boundary - gap * .15f;
        var a = completeOpeningSharpRun(gray, width, height, printed, clef, left, right);
        var b = completeOpeningSharpRun(source, width, height, printed, clef, left, right);
        if (a.size() != 4 || b.size() != 4) return false;
        for (int i = 0; i < a.size(); i++)
            if (Math.abs(a.get(i).x() - b.get(i).x()) > gap * .22f
                    || Math.abs(a.get(i).pitchY() - b.get(i).pitchY()) > gap * .22f) return false;
        return true;
    }

    private static List<SignatureGlyph> completeOpeningSharpRun(byte[] gray, int width, int height,
            Staff staff, Component clef, float left, float right) {
        var glyphs = new ArrayList<>(printedHeaderSymbols(gray, width, height, left, right, staff));
        glyphs.sort(Comparator.comparingDouble(SignatureGlyph::x));
        if (glyphs.size() != 3 || glyphs.stream().anyMatch(g ->
                g.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP || g.printedBody() == null)) return List.of();
        float gap = staff.gap;
        if (glyphs.get(1).x() - glyphs.get(0).x() < gap * .75f
                || glyphs.get(1).x() - glyphs.get(0).x() > gap * 1.35f) return List.of();
        float slot = glyphs.get(2).x() - glyphs.get(1).x();
        if (slot < gap * 1.76f || slot > gap * 2.42f) return List.of();
        float center = (glyphs.get(1).x() + glyphs.get(2).x()) * .5f;
        float slotLeft = Math.max(center - gap * .64f, glyphs.get(1).printedBody().maxX() + 1);
        float slotRight = Math.min(center + gap * .72f, glyphs.get(2).printedBody().minX() + 1);
        if (slotRight - slotLeft < gap * .85f) return List.of();
        var missing = printedHeaderSymbols(gray, width, height, slotLeft, slotRight, staff);
        if (missing.size() != 1 || missing.get(0).accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                || Math.abs(missing.get(0).x() - center) > gap * .26f) return List.of();
        glyphs.add(2, missing.get(0));
        if (!firstPrintedHeaderSharp(glyphs.get(0), clef, staff)
                || !orderedPrintedSharpPitches(glyphs, staff)) return List.of();
        return glyphs;
    }

    /** Refit a displaced treble header before reading the key in front of the opening bar. */
    private static List<AccidentalCandidate> slopingLeftTrebleSharps(byte[] labels, byte[] gray, byte[] original,
            int width, int height, List<AccidentalCandidate> candidates, Staff nominal, Component clef,
            float boundary) {
        if (clef == null || original == null || gray == null || original == gray
                || original.length != gray.length || nominal.count != 1) return List.of();
        float gap = nominal.gap;
        float start = clef.maxX() + gap * .7f, hint = clef.centerY() + gap * 2;
        var prepared = PrintedDirectionStaff.printedRules(gray, width, height, start, hint, gap);
        var raw = PrintedDirectionStaff.printedRules(original, width, height, start, hint, gap);
        if (prepared == null || raw == null || Math.abs(prepared[0] - raw[0]) > gap * .2f
                || Math.abs(prepared[1] - raw[1]) > gap * .1f
                || Math.abs(prepared[0] - nominal.bottom) < gap * .75f) return List.of();
        var local = new Staff(prepared[0] - 4 * prepared[1], prepared[0], prepared[1]);
        if (!completeHeaderTreble(clef, local)) return List.of();
        var run = candidates.stream().filter(candidate -> {
            var glyph = candidate.component();
            return candidate.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                    && glyph.minX() > clef.maxX() && glyph.maxX() < boundary
                    && glyph.centerY() >= local.top - gap * .75f && glyph.centerY() <= local.bottom
                    && glyph.maxY() - glyph.minY() + 1 >= gap * 1.55f
                    && glyph.maxY() - glyph.minY() + 1 <= gap * 3.65f
                    && glyph.maxX() - glyph.minX() + 1 >= gap * .6f
                    && glyph.maxX() - glyph.minX() + 1 <= gap * 1.8f;
        }).sorted(Comparator.comparingDouble(c -> c.component().centerX())).toList();
        if (run.size() < 2 || run.size() > TREBLE_SHARP_STEPS.length
                || run.get(0).component().centerX() - clef.maxX() > gap * 2.65f
                || boundary - run.get(run.size() - 1).component().maxX() > gap * 1.05f) return List.of();
        for (int i = 0; i < run.size(); i++) {
            var glyph = run.get(i).component();
            if (i > 0) {
                float advance = glyph.centerX() - run.get(i - 1).component().centerX();
                if (advance < gap * .65f || advance > gap * 1.8f) return List.of();
            }
            if (!slopingSharpMatches(labels, gray, width, height, glyph, prepared, TREBLE_SHARP_STEPS[i])
                    || !slopingSharpMatches(labels, original, width, height, glyph, raw, TREBLE_SHARP_STEPS[i]))
                return List.of();
        }
        return run;
    }

    private static boolean slopingSharpMatches(byte[] labels, byte[] gray, int width, int height,
            Component glyph, float[] referenceRules, int step) {
        float gap = referenceRules[1];
        var rules = PrintedDirectionStaff.printedRules(gray, width, height,
                glyph.centerX(), referenceRules[0], gap);
        if (rules == null || Math.abs(rules[0] - referenceRules[0]) > gap * 1.25f
                || Math.abs(rules[1] - gap) > gap * .13f) return false;
        int left = glyph.minX() - 1, top = glyph.minY() - 1;
        int w = glyph.maxX() - left + 2, h = glyph.maxY() - top + 2;
        byte[] ink = new byte[w * h];
        int limit = ShadedInkWindow.limit(gray, width, height, glyph.minX(), glyph.minY(), glyph.maxX(), glyph.maxY(), 145);
        int minX = w, maxX = -1, minY = h, maxY = -1, area = 0, sumX = 0, sumY = 0;
        for (int y = 1; y < h - 1; y++) {
            int source = (top + y) * width + left;
            for (int x = 1; x < w - 1; x++) {
                if (labels[source + x] != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || (gray[source + x] & 255) >= limit) continue;
                ink[y * w + x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                area++;
                sumX += x;
                sumY += y;
            }
        }
        if (area == 0) return false;
        var body = new Component(area, minX, maxX, minY, maxY, sumX / (float) area, sumY / (float) area);
        float pitch = sharpPitchCenter(ink, w, h,
                new AccidentalCandidate(body, OmrMeasurePostProcessor.CLEF_OR_KEY), rules[1]);
        float predicted = rules[0] - (4 + step * .5f) * rules[1];
        return Math.abs(top + pitch - predicted) <= rules[1] * .29f;
    }

    /**
     * A symbol outside the clef/key class is weak evidence for a new, one-flat
     * key. Require the physical B line and complete matching flat ink before
     * elevating that symbol from local notation or page text to score state.
     */
    private static boolean unprovedSoloFlat(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, Staff staff, Component clef, SignatureGlyph flat,
            Map<AccidentalCandidate, Float> recognized) {
        if (!sameRaster(prepared, source) || prepared == source || !completeHeaderTreble(clef, staff))
            return false;
        AccidentalCandidate candidate = null;
        for (var found : recognized.entrySet()) {
            if (found.getKey().label() != OmrMeasurePostProcessor.SYMBOL
                    || Math.abs(found.getValue() - flat.x()) > 1) continue;
            candidate = found.getKey();
            break;
        }
        if (candidate == null) return false;
        var glyph = candidate.component();
        Staff seed = headerPrintedFrame(staff, glyph.centerX());
        for (float offset : new float[] {.6f, 1.05f, 1.5f}) {
            int x = glyph.maxX() + Math.round(seed.gap * offset);
            for (int shift : new int[] {0, -1, 1, -2, 2, -3, 3, -4, 4}) {
                float floor = seed.bottom + shift * seed.gap;
                var raw = PrintedDirectionStaff.printedRules(source, width, height, x, floor, seed.gap);
                var fixed = PrintedDirectionStaff.printedRules(prepared, width, height, x, floor, seed.gap);
                if (raw == null || fixed == null || Math.abs(raw[0] - fixed[0]) > seed.gap * .22f
                        || Math.abs(raw[1] - fixed[1]) > seed.gap * .09f) continue;
                float bottom = (raw[0] + fixed[0]) * .5f;
                float gap = (raw[1] + fixed[1]) * .5f;
                if (Math.abs(flatPitchCenter(labels, width, candidate, gap) - (bottom - 2 * gap)) <= gap * .42f
                        && OpeningSignatureRuns.pairedHeaderFlatShape(source, prepared, width, height, glyph, gap)) return false;
            }
        }
        return true;
    }

    /** Prove a treble B-flat before a staff-owned first playable measure. */
    private static AccidentalCandidate verifiedTrebleFlatPrefix(byte[] labels,byte[] prepared,byte[] source,
            int width,int height,Staff staff,MeasureRegion measure,Component clef,List<AccidentalCandidate> candidates,
            List<Component> heads, boolean repeatedFlat) {
        if(!sameRaster(prepared,source)||prepared==source||staff.producedRegions==null
                || !staff.producedRegions.containsKey(measure) || !completeHeaderTreble(clef,staff))return null;
        for(var region:staff.producedRegions.keySet())
            if(region.left()<measure.left())return null;
        var header=headerPrintedFrame(staff,clef.centerX());
        float gap=header.gap,edge=measure.left()*width;
        if(gap<9 || gap>25 || clef.maxX()>=edge || edge-clef.maxX()>gap*5)return null;
        AccidentalCandidate accepted=null;
        for(var candidate:candidates) {
            var glyph=candidate.component();
            if(candidate.label()!=OmrMeasurePostProcessor.CLEF_OR_KEY || glyph.minX()<clef.maxX()
                    || glyph.minX()-clef.maxX()>gap*1.4f || glyph.maxX()>edge-gap*.16f
                    || glyph.maxX()-glyph.minX()<gap*.42f || glyph.maxX()-glyph.minX()>gap*1.45f
                    || glyph.maxY()-glyph.minY()<gap*1.75f || glyph.maxY()-glyph.minY()>gap*3.4f
                    || Math.abs(glyph.centerY()-(header.bottom-2*gap))>gap*1.35f)continue;
            float leftPhase=Float.NaN,localGap=gap;
            int from=glyph.maxX()+Math.round(gap*.45f);
            int end=Math.min(width-3,Math.round(Math.min(edge+gap,from+gap*2)));
            for(int x=from;x<=end;x+=Math.max(2,Math.round(gap*.25f))) {
                var a=PrintedDirectionStaff.printedRules(source,width,height,x,header.bottom,gap);
                var b=PrintedDirectionStaff.printedRules(prepared,width,height,x,header.bottom,gap);
                if(a==null||b==null||Math.abs(a[0]-b[0])>gap*.23f || Math.abs(a[1]-b[1])>gap*.09f)continue;
                leftPhase=(a[0]+b[0])*.5f;localGap=(a[1]+b[1])*.5f;
                break;
            }

            if(!Float.isFinite(leftPhase))continue;
            if(Math.abs(flatPitchCenter(labels,width,candidate,localGap)-(leftPhase-2*localGap))>localGap*.36f)
                continue;

            if(!OpeningSignatureRuns.pairedHeaderFlatShape(source,prepared,width,height,glyph,localGap)
                    && !(repeatedFlat && repeatedFlatCorners(source, prepared, width, height,
                            glyph.minX(), glyph.minY(), glyph.maxX(), glyph.maxY(), localGap)))continue;

            var flat=glyph;
            float spacing=localGap;
            if(heads.stream().anyMatch(h->h.centerX()>clef.maxX() && h.minX()<flat.maxX()+spacing*.19f
                    && h.centerY()>header.top-spacing*.65f && h.centerY()<header.bottom+spacing*.65f))
                continue;
            if(accepted!=null)return null;
            accepted=candidate;
        }
        return accepted;
    }

    // At a one-pixel search radius, following the bowl right and down already
    // consumes both moves. For an inherited flat require that exact paired hit
    // plus support at the same corner with a shifted top or spine.
    static boolean repeatedFlatCorners(byte[] source, byte[] prepared, int width, int height,
            int left, int top, int right, int bottom, float gap) {
        if (Math.round(gap * .13f) != 1 || !sameRaster(source, prepared) || source == prepared
                || (long) width * height != source.length || left < 1 || top < 1
                || right >= width - 1 || bottom >= height - 1) return false;
        int hits = 0;
        for (int i = 0; i <= 4; i++) {
            int x = left + (i == 1 ? -1 : i == 2 ? 1 : 0);
            int y = top + (i == 3 ? -1 : i == 4 ? 1 : 0);
            if (PrintedFlatGlyph.matches(source, width, height, x, y, right + 1, bottom + 1, gap)
                    && PrintedFlatGlyph.matches(prepared, width, height, x, y, right + 1, bottom + 1, gap)) {
                if (++hits == 3) return true;
            } else if (i == 0) return false;
        }
        return false;
    }

    // Only carry a later one-sharp reading back when two corresponding
    // upper parts show the same isolated mark at the opening F position.
    private static boolean sameOpeningSharps(List<Staff> staffs, MeasureRegion first, MeasureRegion next,
            byte[] gray, int width, int height) {
        if (gray == null || first.bottom() >= next.top())
            return false;
        int matches = 0;
        for (Staff a : staffs) {
            if (a.count < 3 || a.index > 1 || a.gap < 8 || a.gap > 32
                    || a.top < first.top() * height || a.bottom > first.bottom() * height) continue;
            for (Staff b : staffs) {
                if (b.count != a.count || b.index != a.index || Math.abs(a.gap - b.gap) > a.gap * .12f
                        || b.top < next.top() * height || b.bottom > next.bottom() * height) continue;
                // A lost first head shifts the playable edge, not the signature.
                if (Math.abs(first.left() - next.left()) * width > 1.5f * a.gap) continue;
                int x = Math.round(next.left() * width - 1.45f * b.gap);
                if (sameHeaderMark(gray, width, height, x, Math.round(a.top), Math.round(b.top),
                        Math.round(a.gap))) matches++;
                break;
            }
        }
        return matches >= 2;
    }

    static boolean sameHeaderMark(byte[] gray, int w, int h, int x, int a, int b, int g) {
        if (g < 8 || x < g || x + g >= w || a < 2*g || b < 2*g || Math.max(a,b) + 2*g >= h) return false;
        for (int shift = -g / 3; shift <= g / 3; shift++) {
            long error = 0, contrast = 0;
            for (int y = -g; y <= g; y++) {
                int row = (a+y)*w+x, ref = (b+y+shift)*w+x;
                contrast += (gray[row-g] & 255) + (gray[row+g] & 255) - 2 * (gray[row] & 255);
                for (int i = -g; i <= g; i++)
                    error += Math.abs((gray[row+i] & 255) - (gray[ref+i] & 255));
            }
            if (contrast > 100L * (2*g+1) && error < 30L * (2*g+1) * (2*g+1)) return true;
        }
        return false;
    }

    /** Seed an otherwise empty raw header only with the first treble signature sharp. */
    /**
     * A repeated signature may preserve its source owners even when one interior
     * sharp cannot be extracted. Its surviving ordered ink must predate the first attack.
     */
    /** An established, complete sharp sequence can cross the inferred first bar edge. */
    private static void retainRepeatedHeaderAcrossBarEdge(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<Component> headers, List<AccidentalCandidate> candidates, Staff staff,
            int fifths, float boundary, float firstHead) {
        float gap = staff.gap;
        if (gray == null || raw == null || gray.length != raw.length || fifths < 3 || fifths > 7
                || !Float.isFinite(firstHead) || firstHead - boundary < gap * 2.6f
                || firstHead - boundary > gap * 4f) return;
        float left = boundary - (fifths + .75f) * gap;
        float right = firstHead - gap * 1.65f;
        if (left < 0 || right >= width) return;
        var run = candidates.stream()
                .filter(c -> c.label() == OmrMeasurePostProcessor.CLEF_OR_KEY
                        && c.component().centerX() >= left && c.component().maxX() <= right
                        && Math.abs(c.component().centerY() - staff.top) <= gap * 2.7f)
                .filter(c -> isSharpGlyph(labels, width, height, c, gap))
                .sorted(Comparator.comparingDouble(c -> c.component().centerX())).toList();
        if (run.size() != fifths || run.get(fifths - 1).component().maxX() <= boundary) return;
        for (int i = 0; i < fifths; i++) {
            var c = run.get(i).component();
            float expected = staff.top - TREBLE_SHARP_STEPS[i] * gap * .5f;
            if (Math.abs(c.centerY() - expected) > gap * .44f) return;
            if (i > 0) {
                float dx = c.centerX() - run.get(i - 1).component().centerX();
                if (dx < gap * .92f || dx > gap * 1.54f) return;
            }
        }
        if (!printedRepeatedSharps(gray, width, height, run, staff, left, right)
                || !printedRepeatedSharps(raw, width, height, run, staff, left, right)) return;
        for (var candidate : run) headers.add(candidate.component());
    }

    private static boolean printedRepeatedSharps(byte[] plane, int width, int height,
            List<AccidentalCandidate> run, Staff staff, float left, float right) {
        List<SignatureGlyph> wideRead = null;
        for (int i = 0; i < run.size(); i++) {
            var candidate = run.get(i);
            float center = EnsembleKeySignatures.printedSignatureSharpCenter(plane, width, height, candidate, staff.gap);
            if (Float.isFinite(center) && Math.abs(center - candidate.component().centerX()) <= staff.gap * .24f)
                continue;
            if (wideRead == null)
                wideRead = printedHeaderSymbols(plane, width, height, left, right, staff);
            float expected = staff.top - TREBLE_SHARP_STEPS[i] * staff.gap * .5f;
            if (wideRead.stream().noneMatch(glyph -> glyph.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && Math.abs(glyph.x() - candidate.component().centerX()) <= staff.gap * .24f
                    && Math.abs(glyph.pitchY() - expected) <= staff.gap * .43f)) return false;
        }
        return true;
    }

    private static void retainRepeatedSharpHeaderOwners(
            List<Component> headers,
            List<AccidentalCandidate> candidates,
            List<SignatureGlyph> raw,
            Component clef,
            Staff staff,
            int priorFifths,
            float boundary,
            float firstHead) {
        if (clef == null || priorFifths < 5 || priorFifths > 7
                || raw.size() < priorFifths - 1 || raw.size() > priorFifths
                || !Float.isFinite(firstHead)) return;
        var run = raw.stream().sorted(Comparator.comparingDouble(SignatureGlyph::x)).toList();
        if (!firstPrintedHeaderSharp(run.get(0), clef, staff)) return;
        float gap = staff.gap;
        if (run.stream().anyMatch(glyph -> glyph.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                || glyph.printedBody() == null || glyph.printedBody().minX() <= clef.maxX()
                || glyph.printedBody().maxX() > Math.min(boundary, firstHead - gap * 1.4f))) return;
        if (run.size() == priorFifths) {
            if (!EnsembleKeySignatures.orderedPrintedSharpSubset(run, staff, priorFifths)) return;
        } else {
            int matchedOmission = -1;
            for (int omitted = 1; omitted < priorFifths - 1; omitted++) {
                if (!EnsembleKeySignatures.orderedPrintedSharpSubset(run, staff, omitted)) continue;
                if (matchedOmission >= 0) return;
                matchedOmission = omitted;
            }
            if (matchedOmission < 0) return;
        }

        // Both neighboring printed sharps bind each interior owner to the signature.
        for (int i = 1; i < run.size() - 1; i++) {
            var glyph = run.get(i);
            var body = glyph.printedBody();
            for (var candidate : candidates) {
                var part = candidate.component();
                if (Math.abs(part.centerX() - glyph.x()) > gap * .22f
                        || part.minX() < body.minX() - gap * .15f
                        || part.maxX() > body.maxX() + gap * .15f
                        || part.minY() < body.minY() - gap * .46f
                        || part.maxY() > body.maxY() + gap * .46f) continue;
                int overlap = Math.min(part.maxY(), body.maxY()) - Math.max(part.minY(), body.minY()) + 1;
                if (overlap >= (part.maxY() - part.minY() + 1) * .77f) headers.add(part);
            }
        }
    }

    static final int[] TREBLE_SHARP_STEPS = {0, -3, 1, -2, -5, -1, -4};

    private static boolean corroboratePrintedSharpHeader(
            List<SignatureGlyph> glyphs,
            List<SignatureGlyph> rawHeader,
            Component clef,
            Staff staff,
            boolean firstInRow,
            float left,
            float right) {
        if (firstInRow && clef != null && rawHeader.size() >= 2 && rawHeader.size() <= 7) {
            var orderedRaw = new ArrayList<>(rawHeader);
            orderedRaw.sort(Comparator.comparingDouble(SignatureGlyph::x));
            if (orderedRaw.stream()
                            .allMatch(
                                    g ->
                                            g.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                                                    && g.printedBody() != null
                                                    && g.printedBody().minX() >= left
                                                    && g.printedBody().maxX() <= right)
                    && firstPrintedHeaderSharp(orderedRaw.get(0), clef, staff)) {
                boolean orderedCrossbars = orderedPrintedSharpPitches(orderedRaw, staff);
                boolean completeBodies = !orderedCrossbars
                        && orderedCompleteSharpBodies(orderedRaw, glyphs, staff);
                if (!orderedCrossbars && !completeBodies) return false;
                for (int i = 0; i < glyphs.size(); i++) {
                    var semantic = glyphs.get(i);
                    if (semantic.accidental() != ScoreNoteEvent.ACCIDENTAL_FLAT) continue;
                    for (var raw : orderedRaw)
                        if (Math.abs(raw.x() - semantic.x()) < staff.gap * .45f) {
                            glyphs.set(i, raw);
                            break;
                        }
                }
                return completeBodies;
            }
        }
        return false;
    }

    /**
     * On a dense signature a staff stripe can shift the selected crossbar band. When
     * every full two-spined sharp body is visible, its center independently proves the
     * order. Apply this fallback only to one conflicting semantic glyph in that run.
     */
    private static boolean orderedCompleteSharpBodies(
            List<SignatureGlyph> raw, List<SignatureGlyph> semantic, Staff staff) {
        if (raw.size() < 5 || raw.size() != semantic.size()) return false;
        var ordered = semantic.stream().sorted(Comparator.comparingDouble(SignatureGlyph::x)).toList();
        var centered = new ArrayList<SignatureGlyph>();
        int conflicts = 0;
        for (int i = 0; i < raw.size(); i++) {
            var printed = raw.get(i);
            var candidate = ordered.get(i);
            var body = printed.printedBody();
            float gap = headerPrintedFrame(staff, printed.x()).gap;
            float middle = (body.minY() + body.maxY()) * .5f;
            if (Math.abs(printed.x() - candidate.x()) >= gap * .45f
                    || Math.abs(body.centerY() - middle) > gap * .19f
                    || Math.abs(printed.pitchY() - middle) > gap * .47f)
                return false;
            if (candidate.accidental() == ScoreNoteEvent.ACCIDENTAL_FLAT) conflicts++;
            else if (candidate.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP) return false;
            centered.add(new SignatureGlyph(printed.x(), printed.accidental(), middle, body));
        }
        return conflicts == 1 && EnsembleKeySignatures.orderedPrintedSharpSubset(centered, staff, centered.size());
    }

    /** A one-sharp treble signature requires F-sharp, even after a damaged flat header. */
    private static boolean offPitchLoneHeaderSharp(byte[] labels, int width, int height, Staff staff,
            float x, Map<AccidentalCandidate, Float> recognized, List<SignatureGlyph> printed,
            Component clef) {
        for (var glyph : printed)
            if (firstPrintedHeaderSharp(glyph, clef, staff)) return false;
        var frame = headerPrintedFrame(staff, x);
        boolean outside = false;
        for (var entry : recognized.entrySet()) {
            if (Math.abs(entry.getValue() - x) >= frame.gap * .1f) continue;
            var glyph = entry.getKey();
            float pitch = sharpPitchCenter(labels, width, height, glyph, frame.gap);
            // An incomplete glyph can still exclude F if its entire body lies outside the line.
            boolean offLine = Float.isFinite(pitch) ? Math.abs(pitch - frame.top) > frame.gap * .55f
                    : glyph.component().minY() > frame.top + frame.gap * .55f
                            || glyph.component().maxY() < frame.top - frame.gap * .55f;
            if (!offLine) return false;
            outside = true;
        }
        return outside;
    }

    private static boolean stackedSignatureSharpColumn(
            byte[] labels,
            int width,
            int height,
            List<SignatureGlyph> run,
            Map<AccidentalCandidate, Float> recognized,
            Staff staff) {
        var entries = new ArrayList<>(recognized.entrySet());
        for (int i = 0; i < entries.size(); i++) {
            var a = entries.get(i);
            if (run.stream()
                    .noneMatch(
                            g ->
                                    g.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                                            && Math.abs(g.x() - a.getValue()) < staff.gap * .45f))
                continue;
            for (int j = i + 1; j < entries.size(); j++) {
                var b = entries.get(j);
                if (Math.abs(a.getValue() - b.getValue()) >= staff.gap * .45f) continue;
                if (!isSharpGlyph(labels, width, height, a.getKey(), staff.gap)
                        || !isSharpGlyph(labels, width, height, b.getKey(), staff.gap)) continue;
                float ay = sharpPitchCenter(labels, width, height, a.getKey(), staff.pitchGap);
                float by = sharpPitchCenter(labels, width, height, b.getKey(), staff.pitchGap);
                if (Float.isFinite(ay)
                        && Float.isFinite(by)
                        && Math.abs(ay - by) > staff.pitchGap * 2.75f) return true;
            }
        }
        return false;
    }

    private static boolean printedCutCopy(byte[] gray, byte[] source, int width, int height,
            Staff staff, float x) {
        var frame = headerPrintedFrame(staff, x);
        float gap = frame.gap;
        for (float phase : new float[]{0, .5f, -.5f}) {
            float hint = frame.bottom + phase * gap;
            var a = PrintedDirectionStaff.printedRules(gray, width, height, x, hint, gap);
            if (a == null) continue;
            var b = PrintedDirectionStaff.printedRules(source, width, height, x, hint, gap);
            if (b == null || Math.abs(a[0] - b[0]) > gap * .2f || Math.abs(a[1] - b[1]) > gap * .08f)
                return false;
            return EnsembleKeySignatures.cutAtFlat(gray, source, width, height, x, a[0] - 4 * a[1], a[1]);
        }
        return false;
    }

    private static boolean repeatedCutAtFlat(byte[] gray, byte[] source, int width, int height,
            MeasureRegion measure, List<Staff> staffs, Staff staff, float x) {
        if (!sameRaster(gray, source) || gray == source
                || !printedCutCopy(gray, source, width, height, staff, x)) return false;
        for (var other : staffs) {
            if (other.count != staff.count || other.index == staff.index) continue;
            float center = (other.top + other.bottom) * .5f / height;
            if (center >= measure.top() && center <= measure.bottom()
                    && printedCutCopy(gray, source, width, height, other, x)) return true;
        }
        return false;
    }

    private record NoteFlat(int staff, float x, float head, float gap) {
        boolean sharesAttack(LocalFlatColumn column) {
            return column != null && staff != column.staff() && Math.abs(gap - column.gap()) <= gap * .15f
                    && Math.abs(column.head() - head) <= .55f * gap
                    && Math.abs(x - column.second()) <= .5f * gap;
        }
    }

    private static NoteFlat flatOnLeadNote(byte[] labels, byte[] gray, byte[] raw, int width,
            List<Component> heads, Staff staff, float firstHead, float x,
            Map<AccidentalCandidate, Float> recognized) {
        float gap = staff.pitchGap;
        if (firstHead - x < gap * .35f || firstHead - x > gap * 1.25f) return null;
        for (var entry : recognized.entrySet()) {
            var sign = entry.getKey();
            if (Math.abs(x - entry.getValue()) > gap * .1f || sign.component().maxX() >= firstHead
                    || firstHead - sign.component().maxX() > gap * .75f
                    || !EnsembleKeySignatures.chordAccidentalInk(labels, gray, raw, width, sign, gap, false)) continue;
            float pitch = flatPitchCenter(labels, width, sign, gap);
            for (var head : heads)
                if (Math.abs(head.minX() - firstHead) <= gap * .17f && Math.abs(head.centerY() - pitch) <= gap * .34f
                        && head.maxX() - head.minX() >= .8f * gap && head.maxY() - head.minY() >= .7f * gap)
                    return new NoteFlat(staff.index, x, head.centerX(), gap);
        }
        return null;
    }

    // A cancellation can precede two flats attached to the first chord.
    // Require both local owners and the printed natural at the active key pitch.
    private static LocalFlatColumn cancellationBeforeChord(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Staff staff,
            float boundary, float firstHead, List<Component> heads, List<SignatureGlyph> glyphs,
            Map<AccidentalCandidate, Float> recognized, List<AccidentalCandidate> candidates,
            int prior, RawCourtesyBudget budget) {
        var natural = glyphs.get(0);
        float gap = staff.gap;
        if (natural.accidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL || natural.printedBody() == null
                || !Float.isFinite(natural.pitchY()) || natural.x() < boundary - .12f * gap
                || natural.x() > boundary + gap || glyphs.get(1).x() - natural.x() < gap * 1.35f
                || glyphs.get(1).accidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                || glyphs.get(2).accidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                || glyphs.get(2).x() - glyphs.get(1).x() >= .65f * gap) return null;
        var pair = EnsembleKeySignatures.localFlatColumn(labels, gray, raw, width, heads, staff, firstHead,
                glyphs.subList(1, 3), recognized, false);
        if (pair == null || !pair.interlocked() || !SignatureCancellationInk.cancellationBar(gray, width, height, staff, boundary)
                || !cancellationEvidence(labels, gray, width, height, glyphs.subList(0, 1),
                        staff, candidates).cancels(prior)) return null;
        var body = rawCourtesyNaturalBody(gray, width, height, natural.printedBody(), gap, budget);
        if (body == null || Math.abs(body.pitchY() - natural.pitchY()) > .3f * gap) return null;
        if (gray != raw) {
            var original = rawCourtesyNaturalBody(raw, width, height, natural.printedBody(), gap, budget);
            if (original == null || Math.abs(body.pitchY() - original.pitchY()) > .2f * gap) return null;
        }
        return pair;
    }

    private static boolean ledgerFlatAtChord(byte[] labels, int width, List<Component> heads,
            Staff staff, float x, float firstHead, Map<AccidentalCandidate, Float> recognized) {
        var frame = headerPrintedFrame(staff, x);
        for (var glyph : recognized.entrySet()) {
            if (Math.abs(glyph.getValue() - x) > .1f * frame.gap) continue;
            float center = flatPitchCenter(labels, width, glyph.getKey(), frame.gap);
            for (var head : heads)
                if (PairedFlatHeader.ledgerOwner(frame.bottom, frame.gap, center,
                        glyph.getKey().component().maxX(), firstHead, head.minX(), head.centerY())) return true;
        }
        return false;
    }

    /** Resolve joined signature sharps only when each slice has a complete sharp shape. */
    private static List<AccidentalCandidate> splitSignatureSharps(
            byte[] labels,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            List<Staff> staffs) {
        List<AccidentalCandidate> result = new ArrayList<>();
        for (AccidentalCandidate candidate : candidates) {
            Staff staff = nearestHeadStaff(staffs, candidate.component().centerY());
            List<AccidentalCandidate> parts =
                    candidate.label() == OmrMeasurePostProcessor.CLEF_OR_KEY && staff != null
                            ? EnsembleKeySignatures.splitSignatureSharpRun(labels, width, height, candidate, staff.gap, 7)
                            : List.of();
            if (parts.size() >= 2) result.addAll(parts);
            else result.add(candidate);
        }
        return result;
    }

    /** A proved numeric meter terminates the raw flat-spine recovery window. */
    private static float numericMeterAfterFlats(
            byte[] gray, byte[] source, int width, int height, float lastFlat, float right, Staff staff) {
        if (gray == null) return Float.NaN;
        float gap = staff.gap;
        int first = Math.round(staff.top), left = Math.round(lastFlat + gap * .8f);
        int top = Math.round(staff.top - gap * .22f);
        int bottom = Math.round(staff.bottom + gap * .32f);
        for (float span : new float[] {2.4f, 3.2f}) {
            int end = Math.round(Math.min(right, left + gap * span));
            if (end - left < gap * 1.25f) continue;
            var crop = new MeterChangeDetector.Crop(left, top, end, bottom, first, gap);
            var reading = MeterFontMatcher.readCrop(gray, width, height, crop);
            if (reading.text().isBlank() || Math.min(reading.topScore(), reading.bottomScore()) < .84f)
                continue;
            if (source != null && source != gray) {
                var original = MeterFontMatcher.readCrop(source, width, height, crop);
                if (!reading.text().equals(original.text())
                        || Math.min(original.topScore(), original.bottomScore()) < .84f) continue;
            }
            return left - 1;
        }
        return Float.NaN;
    }

    // The digits can be too soft to name. Matching stacked numeral ink can
    // still delimit the flat run without making a new meter declaration.
    static boolean repeatedMeterInk(byte[] labels, byte[] gray, int width, int height,
            MeterChangeDetector.Crop crop, int dy) {
        float gap = crop.gap();
        int span = crop.right() - crop.left(), top = crop.firstLine();
        int half = Math.round(2 * gap);
        if (labels == null || gray == null || labels.length != (long) width * height || labels.length != gray.length
                || gap < 8 || gap > 40 || span < 1.3f * gap || span > 2.6f * gap || Math.abs(dy) < 6 * gap
                || crop.left() < 0 || crop.right() > width || top < 0 || top + 2 * half > height
                || top + dy < 0 || top + dy + 2 * half > height) return false;
        for (int part = 0; part < 2; part++) {
            int ink = 0, paired = 0, symbols = 0, peerSymbols = 0;
            for (int y = top + part * half; y < top + (part + 1) * half; y++) {
                for (int x = crop.left(); x < crop.right(); x++) {
                    int p = y * width + x, q = p + dy * width;
                    if (labels[p] == OmrMeasurePostProcessor.SYMBOL) symbols++;
                    if (labels[q] == OmrMeasurePostProcessor.SYMBOL) peerSymbols++;
                    boolean first = (gray[p] & 255) < 155, second = (gray[q] & 255) < 155;
                    if (first || second) ink++;
                    if (first && second) paired++;
                }
            }
            int area = span * half;
            if (Math.min(symbols, peerSymbols) < area * .23f || ink > area * .78f
                    || paired < area * .25f || paired < ink * .72f) return false;
        }
        return true;
    }

    /** A clipped crop can miss the meter even though the two printed copies agree. */
    private static float pairedNumericMeterAfterFlats(byte[] labels, byte[] gray, int width, int height,
            float lastFlat, float boundary, Staff staff, List<Staff> staffs) {
        if (gray == null || staff.count != 2) return Float.NaN;
        float gap = staff.gap;
        Staff peer = null;
        for (Staff other : staffs) {
            float dy = (other.top - staff.top) * (staff.index == 0 ? 1 : -1);
            if (other.count != 2 || other.index == staff.index || dy < gap * 6 || dy > gap * 22
                    || Math.abs(other.gap - gap) > gap * .16f) continue;
            if (peer != null) return Float.NaN;
            peer = other;
        }
        if (peer == null) return Float.NaN;
        for (var crop : MeterChangeDetector.candidates(labels, gray, width, height)) {
            float center = (crop.left() + crop.right()) * .5f;
            if (crop.left() < lastFlat + gap * .82f || center > boundary + gap * .45f
                    || crop.right() > boundary + gap * .9f
                    || Math.abs(crop.gap() - gap) > gap * .15f) continue;
            var frame = headerPrintedFrame(staff, center);
            if (Math.abs(crop.firstLine() - frame.top) > gap * .65f) continue;
            var other = headerPrintedFrame(peer, center);
            int dy = Math.round(other.top - frame.top);
            if (OmrMeasurePostProcessor.pairedOpeningMeter(gray, width, height, crop, dy) != null
                    || repeatedMeterInk(labels, gray, width, height, crop, dy))
                return crop.left() - 1;
        }
        return Float.NaN;
    }

    static boolean headerRepeatRule(byte[] gray, int width, int height, int x,
            int glyphWidth, int glyphHeight, Staff staff) {
        // A tilted or broad stroke may also be a real accidental. Require the printed
        // repeat's paired dots and unequal rules before excluding it.
        if (gray == null || glyphWidth > staff.gap || glyphHeight < staff.gap * 2.5f)
            return false;
        // Avoid a staff-wide dot search for glyphs without a solid central stroke.
        int center = Math.round((staff.top + staff.bottom) * .5f);
        int radius = Math.round(staff.gap);
        if (center < radius || center + radius >= height) return false;
        for (int y = center - radius; y <= center + radius; y++)
            if ((gray[y * width + x] & 255) > 205) return false;
        return PrintedRepeatGlyphs.provedColumns(
                gray, width, height, staff.top, staff.bottom, staff.gap).get(x);
    }

    // Do not count the shaft of a tall cancellation natural
    // as another flat. Keep the normal barline and interval checks.
    private static List<SignatureGlyph> tallLeadingCancellation(List<SignatureGlyph> glyphs,
            Map<AccidentalCandidate, Float> recognized, List<AccidentalCandidate> candidates,
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Staff staff,
            float boundary, float firstHead, Integer prior, RawCourtesyBudget budget) {
        if (glyphs.isEmpty() || glyphs.size() > 13 || staff.count != 2
                || !sameRaster(gray, raw) || budget == null || budget.exhausted
                || glyphs.get(glyphs.size() - 1).accidental() != ScoreNoteEvent.ACCIDENTAL_FLAT) return List.of();
        float gap = staff.gap, x = glyphs.get(0).x();
        if (x - boundary < gap || x - boundary > 2.2f * gap
                || firstHead - glyphs.get(glyphs.size() - 1).x() < 1.6f * gap || firstHead >= width) return List.of();
        int naturalCount = 1;
        for (var glyph : glyphs) {
            if (glyph.accidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL) break;
            naturalCount++;
        }
        // Without a known prior, both families must independently show
        // their interval order. A single mark cannot establish either.
        if (prior == null ? naturalCount < 2 || glyphs.size() - naturalCount + 1 < 2
                : prior != naturalCount) return List.of();
        for (var seed : candidates) {
            var c = seed.component();
            if (recognized.containsKey(seed) || Math.abs(c.minX() - boundary) > .3f * gap
                    || c.centerX() > x - .7f * gap || c.centerY() < staff.top - gap
                    || c.centerY() > staff.bottom + gap || c.maxY() - c.minY() + 1 <= 3.7f * gap) continue;
            float pitch = AccidentalPitchCenters.naturalGlyphPitchCore(labels, width, height, seed, gap, true, 5.65f, 3.90f);
            if (!Float.isFinite(pitch)) continue;
            float scale = (c.maxY() - c.minY() + 1) / 3.2f;
            var body = rawCourtesyNaturalBody(gray, width, height, c, scale, budget);
            if (body == null || Math.abs(body.pitchY() - pitch) > .3f * gap) continue;
            if (gray != raw) {
                var original = rawCourtesyNaturalBody(raw, width, height, c, scale, budget);
                if (original == null || Math.abs(body.pitchY() - original.pitchY()) > .2f * gap) continue;
            }
            glyphs.add(0, new SignatureGlyph(c.centerX(), ScoreNoteEvent.ACCIDENTAL_NATURAL, pitch, c));
            recognized.put(seed, c.centerX());
            var run = singleBarCancellationRun(labels, gray, width, height, glyphs, recognized, staff,
                    boundary, firstHead);
            if (!run.isEmpty()) return run;
            recognized.remove(seed);
            glyphs.remove(0);
        }
        return List.of();
    }

    // Re-read the two printed bodies only when the two staves disagree
    // about the same final sign. Pad the contour window for clipped tips,
    // but keep pitch and alignment in the original staff frame.
    private static List<SignatureGlyph> disputedCancellation(byte[] gray, byte[] raw,
            int width, int height, Staff staff, float boundary, float end,
            List<AccidentalCandidate> candidates, RawCourtesyBudget budget) {
        float gap = staff.gap;
        if (!sameRaster(gray, raw) || budget == null || budget.exhausted
                || !SignatureCancellationInk.cancellationBar(gray, width, height, staff, boundary)) return List.of();
        var run = new ArrayList<SignatureGlyph>(2);
        for (var candidate : candidates) {
            var c = candidate.component();
            if (c.centerY() < staff.top - gap || c.centerY() > staff.bottom + gap
                    || c.minX() < boundary - .35f * gap || c.centerX() > end + .25f * gap
                    || c.maxY() - c.minY() + 1 < 2 * gap || c.maxY() - c.minY() + 1 > 4 * gap) continue;
            if (run.size() >= 2) return List.of();
            var body = rawCourtesyNaturalBody(gray, width, height, c, gap, budget);
            if (body == null) body = rawCourtesyNaturalBody(gray, width, height, c, gap * 1.25f, budget);
            if (body == null) return List.of();
            if (raw != gray) {
                var other = rawCourtesyNaturalBody(raw, width, height, c, gap, budget);
                if (other == null) other = rawCourtesyNaturalBody(raw, width, height, c, gap * 1.25f, budget);
                if (other == null || Math.abs(body.pitchY() - other.pitchY()) > .2f * gap) return List.of();
            }
            run.add(new SignatureGlyph(body.component().centerX(), ScoreNoteEvent.ACCIDENTAL_NATURAL,
                    body.pitchY(), body.component()));
        }
        if (run.size() != 2) return List.of();
        run.sort(Comparator.comparingDouble(SignatureGlyph::x));
        float dx = run.get(1).x() - run.get(0).x();
        float dy = Math.abs(run.get(1).pitchY() - run.get(0).pitchY());
        if (dx < .75f * gap || dx > 1.5f * gap || dy < 1.15f * gap || dy > 2.25f * gap
                || Math.abs(run.get(1).x() - end) > .3f * gap) return List.of();
        return run;
    }

    // A cropped natural can acquire a flat or sharp label. Reconsider just
    // one sign among the other explicit naturals of a complete cancellation.
    private static void corroborateInlineCancellation(List<SignatureGlyph> glyphs,
            Map<AccidentalCandidate, Float> recognized, List<AccidentalCandidate> candidates,
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Staff staff,
            float boundary, float firstHead, Integer prior, RawCourtesyBudget budget) {
        int count = glyphs.size();
        float gap = staff.gap;
        if (prior == null || count < 2 || count > 7 || count != Math.abs(prior)
                || budget == null || budget.exhausted || !sameRaster(gray, raw)
                || staff.count != 2 || !Float.isFinite(firstHead) || firstHead >= width
                || glyphs.get(0).x() < boundary || glyphs.get(0).x() - boundary > 2 * gap
                || firstHead - glyphs.get(count - 1).x() < 1.35f * gap) return;
        int disputed = -1;
        for (int i = 0; i < count; i++) {
            SignatureGlyph sign = glyphs.get(i);
            if (i > 0) {
                float dx = sign.x() - glyphs.get(i - 1).x();
                if (dx < gap * .65f || dx > gap * 1.85f) return;
            }
            if (sign.accidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL) {
                if (!Float.isFinite(sign.pitchY())) return;
            } else {
                if (disputed >= 0) return;
                disputed = i;
            }
        }
        if (disputed < 0 || !SignatureCancellationInk.cancellationBar(gray, width, height, staff, boundary)) return;
        var original = glyphs.get(disputed);
        Component seed = null;
        for (var entry : recognized.entrySet()) {
            if (Math.abs(entry.getValue() - original.x()) > .1f * gap) continue;
            if (seed != null) return;
            seed = entry.getKey().component();
        }
        if (seed == null) return;
        var body = rawCourtesyNaturalBody(gray, width, height, seed, gap, budget);
        if (body == null) return;
        if (raw != gray) {
            var source = rawCourtesyNaturalBody(raw, width, height, seed, gap, budget);
            if (source == null || Math.abs(source.pitchY() - body.pitchY()) > .2f * gap) return;
        }
        glyphs.set(disputed, new SignatureGlyph(original.x(), ScoreNoteEvent.ACCIDENTAL_NATURAL,
                body.pitchY(), seed));
        if (!cancellationEvidence(labels, gray, width, height, glyphs, staff, candidates).cancels(prior))
            glyphs.set(disputed, original);
    }

    private record SingleReplacement(int staff, float gap, float natural, float replacement,
            float firstHead, List<Component> owners) {
        // Labels can outlive the printed strokes in a corrected or clipped
        // input. Both sign bodies must retain ink on both raster planes.
        boolean printed(Map<AccidentalCandidate, Float> recognized, byte[] labels, byte[] gray,
                byte[] raw, int width) {
            int seen = 0;
            for (var entry : recognized.entrySet()) {
                float x = entry.getValue();
                int sign = Math.abs(x - natural) < gap * .1f ? 1
                        : Math.abs(x - replacement) < gap * .1f ? 2 : 0;
                if (sign == 0) continue;
                if ((seen & sign) != 0) return false;
                var candidate = entry.getKey();
                var c = candidate.component();
                if (c.maxX() - c.minX() > gap * 2 || c.maxY() - c.minY() > gap * 4) return false;
                int ink = 0;
                for (int y = c.minY(); y <= c.maxY(); y++)
                    for (int col = c.minX(); col <= c.maxX(); col++) {
                        int at = y * width + col;
                        if (candidate.matches(labels[at]) && (gray[at] & 255) < 205
                                && (raw[at] & 255) < 205) ink++;
                    }
                if (ink * 2 < c.area()) return false;
                owners.add(c);
                seen |= sign;
            }
            return seen == 3;
        }

        // A complete printed natural can lose the upper or lower end of its
        // label. Search just the matching column of a proved opposite copy.
        boolean recover(List<SignatureGlyph> glyphs, Map<AccidentalCandidate, Float> recognized,
                List<AccidentalCandidate> candidates, byte[] labels, byte[] gray, byte[] raw,
                int width, int height, Staff row, float boundary, float head, int prior, RawCourtesyBudget budget) {
            int prefix = glyphs.size() - 3;
            if (prefix < 0 || prefix > 1 || budget == null || budget.exhausted || staff == row.index
                    || prefix == 1 && (glyphs.get(0).accidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                            || Math.abs(glyphs.get(0).x() - natural) > .2f * gap)
                    || glyphs.get(prefix).accidental() != -prior
                    || Math.abs(glyphs.get(prefix).x() - replacement) > .2f * gap
                    || Math.abs(head - firstHead) > .25f * gap) return false;
            AccidentalCandidate seed = null;
            for (var candidate : candidates) {
                var c = candidate.component();
                if (Math.abs(c.centerX() - natural) > .20f * gap || c.centerY() < row.top - gap
                        || c.centerY() > row.bottom + gap || c.area() < .4f * gap * gap) continue;
                if (seed != null) return false;
                seed = candidate;
            }
            if (seed == null) return false;
            var c = seed.component();
            var body = rawCourtesyNaturalBody(gray, width, height, c, row.gap, budget);
            if (body == null || !matches(row.index, row.gap, c.centerX(), glyphs.get(prefix).x(), head)) return false;
            if (gray != raw) {
                var source = rawCourtesyNaturalBody(raw, width, height, c, row.gap, budget);
                if (source == null || Math.abs(source.pitchY() - body.pitchY()) > .2f * gap) return false;
            }
            var mark = new SignatureGlyph(c.centerX(), ScoreNoteEvent.ACCIDENTAL_NATURAL, body.pitchY(), c);
            var run = List.of(mark, glyphs.get(prefix));
            var trial = new ArrayList<>(glyphs);
            if (prefix == 0) trial.add(0, mark);
            else trial.set(0, mark);
            if (!SignatureCancellationInk.separatedReplacement(trial, run, prior, row.gap, head)
                    || !cancellationEvidence(labels, gray, width, height, List.of(mark), row, candidates)
                            .cancels(prior)) return false;
            var before = recognized.put(seed, c.centerX());
            if (singleBarCancellationRun(labels, gray, width, height, run, recognized, row, boundary, head).isEmpty()) {
                if (before == null) recognized.remove(seed);
                else recognized.put(seed, before);
                return false;
            }
            glyphs.clear();
            glyphs.addAll(trial);
            return true;
        }

        boolean matches(SingleReplacement other) {
            return matches(other.staff, other.gap, other.natural, other.replacement, other.firstHead);
        }

        private boolean matches(int index, float size, float cancel, float sign, float head) {
            float unit = Math.min(gap, size);
            return staff != index && Math.abs(gap - size) <= unit * .10f
                    && Math.abs(natural - cancel) <= unit * .20f
                    && Math.abs(replacement - sign) <= unit * .20f
                    && Math.abs(firstHead - head) <= unit * .25f;
        }
    }

    private static List<SignatureGlyph> densestSignatureRun(
            List<SignatureGlyph> glyphs, float gap) {
        List<SignatureGlyph> best = List.of();
        for (int start = 0; start < glyphs.size(); start++) {
            List<SignatureGlyph> current = new ArrayList<>();
            current.add(glyphs.get(start));
            for (int index = start + 1; index < glyphs.size(); index++) {
                SignatureGlyph previous = current.get(current.size() - 1);
                SignatureGlyph next = glyphs.get(index);
                // Stacked local accidentals belong to chord pitches, not to a
                // horizontally ordered key signature.
                if (next.x() - previous.x() < gap * .5f) continue;
                if (next.x() - previous.x() > gap * 1.85f || next.x() - current.get(0).x() > gap * 7.8f)
                    break;
                current.add(next);
            }
            if (current.size() > best.size()) best = current;
        }
        return best;
    }
}
