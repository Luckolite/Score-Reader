// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.ScoreGeometry.median;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class PrintedStaffDiscovery {
    private PrintedStaffDiscovery() {}

    /** Two staves in one grand staff are close; consecutive compact violin systems are not. */
    private static final float MAX_STAFFS_IN_SYSTEM_SEPARATION_GAPS = 6.75f;

    // A local line fit can follow a bend correctly and still miss by a whole
    // rule at the far end. Only override it when independent strips spanning
    // the page confirm the original five-line group and its spacing.
    static StaffPitchTrack verifyDisplacedPitchFrame(
            byte[] labels, byte[] gray, int width, int height, Staff staff) {
        float offset = Math.abs(staff.pitchBottom - staff.bottom);
        if (offset < .3f * staff.gap || offset > .65f * staff.gap
                || Math.abs(staff.pitchSlope) * width < .75f * staff.gap
                || Math.abs(staff.pitchGap - staff.gap) > .1f * staff.gap) return null;
        var seed = new RegionalStaffSeeds.Seed(staff.top, staff.bottom, staff.gap, 0);
        var track = RegionalStaffSeeds.track(labels, gray, width, height, seed);
        if (track == null || !track.verifiedAt(.3f * width) || !track.verifiedAt(.7f * width)) return null;
        float[] center = track.at(.5f * width);
        if (Math.abs(center[0] - staff.bottom) > .24f * staff.gap
                || Math.abs(center[1] - staff.gap) > .08f * staff.gap) return null;
        float error = 0;
        for (float x : new float[] {.3f * width, .7f * width}) {
            float[] local = track.at(x);
            if (Math.abs(local[1] - staff.gap) > .1f * staff.gap) return null;
            float projected = staff.pitchBottom + staff.pitchSlope * (x - .5f * width);
            error = Math.max(error, Math.abs(projected - local[0]));
        }
        return error >= .55f * staff.gap ? track : null;
    }

    static StaffPitchTrack regionalPitchTrack(
            byte[] labels, byte[] gray, int width, int height, RegionalStaffSeeds.Seed seed) {
        var original = RegionalStaffSeeds.track(labels, gray, width, height, seed);
        if (original != null || Math.abs(seed.slope()) * width <= 1.5f * seed.gap()) return original;
        // A short sloping strip can overstate the tilt of a curved system.
        // Retry with less shear only if the five printed lines verify the track.
        var flatter = new RegionalStaffSeeds.Seed(
                seed.top(), seed.bottom(), seed.gap(), seed.slope() * .5f);
        var track = RegionalStaffSeeds.track(labels, gray, width, height, flatter);
        if (track == null || !track.verified()
                || Math.abs(track.at(width * .5f)[0] - seed.bottom()) >= .8f * seed.gap()) return null;
        return track;
    }

    static List<Staff> findStaffs(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures) {
        int[] projection = new int[height];
        StaffLabelProjection.projectStaffLabels(labels, 0, width, height, 0f, projection);
        int threshold = Math.max(8, Math.round(width * 0.055f));
        List<Staff> staffs = new ArrayList<>();
        for (RawStaffLineDetector.StaffLines semantic :
                RawStaffLineDetector.detectFromStrength(projection, threshold, height, gray, width))
            staffs.add(new Staff(semantic.top(), semantic.bottom(), semantic.gap()));

        // The peak detector is deliberately selective so a slur/beam cannot masquerade as a
        // second staff. On a faded scan that selectivity can omit a complete, otherwise clean
        // system (Phantom of the Opera pages 4/5 exposed this). Recover only legacy five-band
        // candidates that line up with an already accepted measure row and the page's staff
        // scale. This forms a union on real score rows without restoring the old stray-text
        // candidates that made Hedwig's Theme unreadable.
        for (Staff legacy : legacySemanticStaffs(projection, threshold, height)) {
            if (!alignedWithMeasureRow(legacy, measures, height)
                    || !compatibleStaffScale(legacy, staffs)
                    || !isolatedMissingSystem(legacy, staffs)
                    || representedStaff(legacy, staffs, height)) continue;
            staffs.add(legacy);
        }
        // Dense notes can interrupt one semantic stripe enough to miss the
        // pitch reader's stronger threshold even though the measure pass has
        // already established the row. Recover only a separate, correctly
        // spaced system inside those existing measure bounds.
        for (RawStaffLineDetector.StaffLines weak :
                RawStaffLineDetector.detectFromStrength(
                        projection, Math.max(10, width / 80), height, gray, width)) {
            Staff recovered = new Staff(weak.top(), weak.bottom(), weak.gap());
            if (alignedWithMeasureRow(recovered, measures, height)
                    && compatibleStaffScale(recovered, staffs)
                    && isolatedMissingSystem(recovered, staffs)
                    && !representedStaff(recovered, staffs, height)) staffs.add(recovered);
        }
        // The measure reader already deskews semantic rules. Use that same
        // evidence for missing pitch staffs so an accepted row cannot go silent.
        float semanticSlope = StaffLabelProjection.estimateStaffSlope(labels, width, height);
        if (Math.abs(semanticSlope) > .001f) {
            int[] deskewed = new int[height];
            StaffLabelProjection.projectStaffLabels(labels, 0, width, height, semanticSlope, deskewed);
            for (var lines :
                    RawStaffLineDetector.detectFromStrength(
                            deskewed, Math.max(10, width / 80), height)) {
                Staff recovered = new Staff(lines.top(), lines.bottom(), lines.gap());
                recovered.pitchSlope = semanticSlope;
                // A tilted rule can produce two peaks in the uncorrected row
                // projection, inventing a half-spacing staff. A complete,
                // strong deskewed five-rule group with no intervening rules
                // resolves that alias before the page-scale gate can reject it.
                boolean printed =
                        PrintedStaffRuleEvidence.completePrintedDeskewedStaff(gray, width, height, lines, semanticSlope);
                boolean replaced = false;
                if (alignedWithMeasureRow(recovered, measures, height)
                        && (printed || PrintedStaffRuleEvidence.unambiguousDeskewedRules(deskewed, lines, width))) {
                    for (int i = staffs.size() - 1; i >= 0; i--) {
                        Staff prior = staffs.get(i);
                        float center = (prior.top + prior.bottom) * .5f;
                        if (recovered.gap >= prior.gap * (printed ? 1.18f : 1.8f)
                                && recovered.gap <= prior.gap * (printed ? 2.4f : 2.2f)
                                && Math.abs(center - (recovered.top + recovered.bottom) * .5f)
                                        <= recovered.gap * (printed ? 1.75f : 1f)
                                && prior.top
                                        >= recovered.top - recovered.gap * (printed ? .8f : .25f)
                                && prior.bottom
                                        <= recovered.bottom
                                                + recovered.gap * (printed ? .8f : .25f)) {
                            staffs.remove(i);
                            replaced = true;
                        }
                    }
                }
                if (replaced
                        || alignedWithMeasureRow(recovered, measures, height)
                                && (printed || compatibleStaffScale(recovered, staffs))
                                && (printed && staffs.isEmpty()
                                        || isolatedMissingSystem(recovered, staffs))
                                && !representedStaff(recovered, staffs, height))
                    staffs.add(recovered);
            }
        }
        for (RawStaffLineDetector.StaffLines raw :
                RawStaffLineDetector.detectPrepared(gray, width, height)) {
            Staff recovered = new Staff(raw.top(), raw.bottom(), raw.gap());
            float[] pitch = printedStaffPitch(gray, width, height, raw);
            // Semantic paint can shorten the outer-line spacing by several pixels. That
            // error accumulates on ledger notes and moves them to a different printed pitch.
            // Keep semantic geometry for symbol ownership, but calibrate pitch to a matching
            // complete five-line staff measured directly from the page.
            // A missing semantic outer rule can admit a ledger line and shift the
            // entire five-line group by one gap. A complete printed staff also
            // calibrates that case; the nearby group must still overlap four rules.
            for (Staff staff : staffs)
                if (pitch != null
                        && Math.abs(staff.top - raw.top()) <= staff.gap * 1.2f
                        && Math.abs(staff.bottom - raw.bottom()) <= staff.gap * 1.2f
                        && raw.gap() >= staff.gap * .85f
                        && raw.gap() <= staff.gap * 1.18f) {
                    staff.pitchGap = pitch[1];
                    staff.pitchBottom = pitch[0];
                }
            if (pitch != null) {
                recovered.pitchGap = pitch[1];
                recovered.pitchBottom = pitch[0];
            }
            if (!representedStaff(recovered, staffs, height)) staffs.add(recovered);
        }
        if (staffs.size() <= 1 && !measures.isEmpty()) {
            var pair = RegionalStaffSeeds.compactPair(labels, gray, width, height);
            if (pair != null) {
                var upper = new Staff(pair.upper().top(), pair.upper().bottom(), pair.upper().gap());
                var lower = new Staff(pair.lower().top(), pair.lower().bottom(), pair.lower().gap());
                float first = (upper.top + upper.bottom) * .5f / height;
                float last = (lower.top + lower.bottom) * .5f / height;
                if (measures.stream().anyMatch(row -> row.top() <= first && row.bottom() >= last)) {
                    if (!representedStaff(upper, staffs, height)) staffs.add(upper);
                    if (!representedStaff(lower, staffs, height)) staffs.add(lower);
                }
            }
        }
        staffs.sort(Comparator.comparingDouble(staff -> staff.top));
        float[] pageGaps = new float[staffs.size()];
        for (int i = 0; i < staffs.size(); i++) pageGaps[i] = staffs.get(i).pitchGap;
        float pageGap = pageGaps.length == 0 ? 0 : median(pageGaps);
        for (Staff staff : staffs) {
            float[] pitch = PrintedStaffRuleEvidence.regionalStaffPitch(gray, width, height, staff);
            if (pitch != null
                    && (pitch[2] >= 3
                            || (staffs.size() >= 3
                                    && Math.abs(pitch[1] - pageGap) <= pageGap * .08f))) {
                if (LedgerStaffAlias.retainsBodyPhase(gray, width, height,
                        staff.bottom, staff.gap, pitch[0], pitch[1], pitch[3])) {
                    staff.pitchBottom = staff.bottom;
                    staff.pitchGap = staff.gap;
                    staff.pitchSlope = 0;
                    staff.printedPhase = true;
                    continue;
                }
                // One unobscured strip may be at the sloping page edge. When other
                // staffs corroborate its spacing, keep the central vertical anchor.
                if (pitch[2] >= 3 || Math.abs(pitch[0] - staff.pitchBottom) > pitch[1] * .5f)
                    staff.pitchBottom = pitch[0];
                staff.pitchGap = pitch[1];
                staff.pitchSlope = pitch[3];
            }
        }
        // Recover staff geometry from five continuous printed rules on a tilted page.
        // Match nearby groups and require page-scale support for compressed aliases.
        if (gray != null && Math.abs(semanticSlope) > .001f) {
            int[] printedRows = StaffLabelProjection.projectPrintedRows(gray, width, height, semanticSlope);
            int[] interruptedRows = printedRows.clone();
            StaffLabelProjection.filterBrokenRows(gray, width, height, semanticSlope, printedRows);
            for (var raw :
                    RawStaffLineDetector.detectFromStrength(
                            printedRows, Math.max(24, Math.round(width * .25f)), height)) {
                if (!PrintedStaffRuleEvidence.completePrintedDeskewedStaff(gray, width, height, raw, semanticSlope))
                    continue;
                for (int i = 0; i < staffs.size(); i++) {
                    Staff staff = staffs.get(i);
                    Staff printed = new Staff(raw.top(), raw.bottom(), raw.gap());
                    // Multiple peaks within each tilted rule can invent a tiny staff.
                    // Five continuous printed rules, clear spaces, measure alignment and
                    // the other staffs' scale resolve it without a fixed alias ratio.
                    if (raw.gap() > staff.gap * 1.18f
                            && staff.top >= raw.top() - raw.gap() * .8f
                            && staff.bottom <= raw.bottom() + raw.gap() * .8f
                            && Math.abs((staff.top + staff.bottom - raw.top() - raw.bottom()) * .5f)
                                    <= raw.gap() * 1.75f
                            && alignedWithMeasureRow(printed, measures, height)) {
                        List<Staff> others = new ArrayList<>(staffs);
                        others.remove(i);
                        if (compatibleStaffScale(printed, others)) {
                            printed.pitchSlope = semanticSlope;
                            printed.printedPhase = true;
                            staffs.set(i, printed);
                            continue;
                        }
                    }
                    if (raw.gap() < staff.gap * .85f
                            || raw.gap() > staff.gap * 1.18f
                            || Math.abs(staff.top - raw.top()) > raw.gap() * 1.2f
                            || Math.abs(staff.bottom - raw.bottom()) > raw.gap() * 1.2f) continue;
                    // A close bottom rule does not guarantee the correct scale on ledger notes.
                    float error =
                            Math.max(
                                    Math.abs(staff.pitchBottom - raw.bottom()),
                                    Math.abs(staff.bottom - raw.bottom()));
                    error = Math.max(error, Math.abs(staff.pitchGap - raw.gap()) * 6);
                    if (error < raw.gap() * .45f) {
                        // A quarter-gap edge displacement reaches half a diatonic step:
                        // even a centered seed can then round an edge note to the next pitch.
                        // Correct that seed without locking the local reader to a new staff phase.
                        if (!staff.printedPhase
                                && Math.abs(staff.pitchSlope - semanticSlope) * width * .5f
                                        >= raw.gap() * .25f) {
                            staff.pitchBottom = raw.bottom();
                            staff.pitchGap = raw.gap();
                            staff.pitchSlope = semanticSlope;
                            staff.printedSlope = true;
                        }
                        continue;
                    }
                    staff.pitchBottom = raw.bottom();
                    staff.pitchGap = raw.gap();
                    staff.pitchSlope = semanticSlope;
                    staff.printedPhase = true;
                }
                Staff missing = new Staff(raw.top(), raw.bottom(), raw.gap());
                if (alignedWithMeasureRow(missing, measures, height)
                        && compatibleStaffScale(missing, staffs)
                        && !representedStaff(missing, staffs, height)) {
                    missing.pitchSlope = semanticSlope;
                    missing.printedPhase = true;
                    staffs.add(missing);
                }
            }
            calibrateInterruptedStaffs(gray, width, height, staffs, interruptedRows, semanticSlope);
        }
        recoverFadedStaffAliases(gray, width, height, staffs, measures, semanticSlope);
        calibrateContrastedFadedStaffs(gray, width, height, staffs, semanticSlope);
        removeCompressedOverlappingStaffAliases(staffs, null, width, height);
        staffs.sort(Comparator.comparingDouble(staff -> staff.top));
        for (Staff staff : staffs) {
            if (!staff.printedPhase && !staff.printedSlope) {
                float[] straight =
                        StaffPitchRasterEvidence.straightPitch(
                                labels, gray, width, height, staff.pitchBottom, staff.pitchGap);
                if (straight != null) {
                    staff.pitchBottom = straight[0];
                    staff.pitchGap = straight[1];
                    staff.pitchSlope = 0;
                    staff.printedPhase = true;
                }
            }
            staff.pitchTrack =
                    StaffPitchTrack.detect(
                            gray,
                            width,
                            height,
                            staff.printedPhase || staff.printedSlope
                                    ? staff.pitchBottom - staff.pitchGap * 4
                                    : staff.top,
                            staff.printedPhase || staff.printedSlope
                                    ? staff.pitchBottom
                                    : staff.bottom,
                            staff.pitchGap);
            if (staff.printedPhase
                    && staff.pitchTrack != null
                    && Math.abs(staff.pitchTrack.at(width * .5f)[0] - staff.pitchBottom)
                            > staff.pitchGap * .5f) staff.pitchTrack = null;
            if (staff.pitchTrack == null && staff.printedPhase)
                staff.pitchTrack = verifyDisplacedPitchFrame(labels, gray, width, height, staff);
            if (staff.pitchTrack == null && !staff.printedPhase && !staff.printedSlope)
                staff.pitchTrack =
                        StaffPitchTrack.closedTail(
                                gray, width, height, staff.pitchBottom, staff.pitchGap);
        }
        var admission = new java.util.IdentityHashMap<Staff, PrintedStaffAdmission.Evidence>();
        float firstPrinted = Float.POSITIVE_INFINITY, lastPrinted = Float.NEGATIVE_INFINITY;
        for (Staff staff : staffs) {
            var evidence =
                    PrintedStaffAdmission.evidence(
                            gray,
                            width,
                            height,
                            0,
                            width - 1,
                            staff.pitchGap,
                            (line, x) -> {
                                if (staff.pitchTrack != null) {
                                    float[] at = staff.pitchTrack.at(x);
                                    return at[0] - (4 - line) * at[1];
                                }
                                return staff.pitchBottom
                                        - (4 - line) * staff.pitchGap
                                        + staff.pitchSlope * (x - width * .5f);
                            });
            admission.put(staff, evidence);
            if (evidence.printed()) {
                float center = (staff.top + staff.bottom) * .5f;
                firstPrinted = Math.min(firstPrinted, center);
                lastPrinted = Math.max(lastPrinted, center);
            }
        }
        var printedGaps = new ArrayList<Float>();
        for (Staff staff : staffs)
            if (admission.get(staff).printed()) printedGaps.add(staff.pitchGap);
        float[] printedScale = new float[printedGaps.size()];
        for (int i = 0; i < printedScale.length; i++) printedScale[i] = printedGaps.get(i);
        float printedMedian = printedScale.length == 0 ? 0 : median(printedScale);
        int sameScale = 0;
        for (float g : printedScale)
            if (Math.abs(g - printedMedian) <= printedMedian * .08f) sameScale++;
        final float referenceGap =
                sameScale >= 3 && sameScale >= printedScale.length * .75f ? printedMedian : 0;
        final float first = firstPrinted, last = lastPrinted;
        staffs.removeIf(
                staff ->
                        !PrintedStaffAdmission.admitted(
                                        admission.get(staff),
                                        (staff.top + staff.bottom) * .5f,
                                        first,
                                        last)
                                || !admission.get(staff).admitted()
                                        && referenceGap > 0
                                        && staff.pitchGap > referenceGap * 1.25f
                                        && !InteriorStaffScaleEvidence.printedFragments(
                                                gray,
                                                width,
                                                height,
                                                0,
                                                width - 1,
                                                staff.pitchGap,
                                                (line, x) -> {
                                                    if (staff.pitchTrack != null) {
                                                        float[] at = staff.pitchTrack.at(x);
                                                        return at[0] - (4 - line) * at[1];
                                                    }
                                                    return staff.pitchBottom
                                                            - (4 - line) * staff.pitchGap
                                                            + staff.pitchSlope * (x - width * .5f);
                                                }));
        for (var regionalEvidence :
                RegionalStaffSeeds.detectEvidence(labels, gray, width, height)) {
            var seed = regionalEvidence.seed();
            Staff recovered = new Staff(seed.top(), seed.bottom(), seed.gap());
            recovered.pitchSlope = seed.slope();
            recovered.printedSlope = true;
            recovered.pitchTrack = regionalPitchTrack(labels, gray, width, height, seed);
            if (recovered.pitchTrack == null)
                recovered.pitchTrack =
                        StaffPitchTrack.linear(width, seed.bottom(), seed.gap(), seed.slope());
            boolean established = false;
            float[] proposed = recovered.pitchTrack.at(width * .5f);
            for (Staff existing : staffs) {
                // A selected pitch frame can match all printed rails without a phase correction.
                // A regional overlap must still prove independent five-rule ownership.
                if (!existing.printedPhase) {
                    var evidence = admission.get(existing);
                    float overlap = Math.min(existing.bottom, seed.bottom())
                            - Math.max(existing.top, seed.top());
                    if (evidence == null || !evidence.printed()
                            || overlap < Math.min(existing.pitchGap, seed.gap())) continue;
                }
                if (RegionalStaffConflict.unsupportedAlias(
                        gray,
                        width,
                        height,
                        regionalEvidence,
                        existing.pitchGap,
                        (line, x) -> {
                            if (existing.pitchTrack != null) {
                                float[] at = existing.pitchTrack.at(x);
                                return at[0] - (4 - line) * at[1];
                            }
                            return existing.pitchBottom
                                    - (4 - line) * existing.pitchGap
                                    + existing.pitchSlope * (x - width * .5f);
                        })) {
                    established = true;
                    break;
                }
                if (!existing.printedPhase) continue;
                float[] prior =
                        existing.pitchTrack == null
                                ? new float[] {existing.pitchBottom, existing.pitchGap}
                                : existing.pitchTrack.at(width * .5f);
                if (proposed[1] < prior[1] * .8f || proposed[1] > prior[1] * 1.25f) continue;
                if (Math.abs(proposed[0] - prior[0]) > prior[1] * 1.5f) continue;
                // An established physical phase outranks a semantic group whose
                // missing outer rule may have been replaced by ledger fragments.
                established = true;
                break;
            }
            if (established) continue;
            staffs.removeIf(
                    existing ->
                            Math.abs(
                                            (existing.top
                                                            + existing.bottom
                                                            - seed.top()
                                                            - seed.bottom())
                                                    * .5f)
                                    <= seed.gap() * 1.5f);
            staffs.add(recovered);
        }
        // Regional recovery can establish the real staff after the earlier alias cleanup.
        removeCompressedOverlappingStaffAliases(staffs, gray, width, height);
        staffs.sort(Comparator.comparingDouble(staff -> staff.top));
        mergeCoincidentStaffs(staffs, width);
        for (int i = staffs.size() - 2; i >= 0; i--) {
            Staff upper = staffs.get(i), lower = staffs.get(i + 1);
            float separation = lower.top - upper.bottom;
            PrintedStaffAdmission.Rules upperRules = (line, x) -> staffRuleAt(upper, line, x, width);
            PrintedStaffAdmission.Rules lowerRules = (line, x) -> staffRuleAt(lower, line, x, width);
            if (separation >= -lower.gap * 2.6f && separation <= -lower.gap * 1.2f) {
                if (LedgerStaffAlias.weakerPhase(gray, width, height,
                        upper.pitchGap, upperRules, lower.pitchGap, lowerRules, -2, -1, -1))
                    staffs.remove(i);
                continue;
            }
            if (separation < lower.gap * .75f || separation > lower.gap * 1.25f) continue;
            if (LedgerStaffAlias.unsupported(gray, width, height,
                    upper.pitchGap, upperRules, lower.pitchGap, lowerRules)) {
                staffs.remove(i);
                continue;
            }
            float lowerCenter = (lower.top + lower.bottom) * .5f / height;
            int localLeft = width, localRight = -1;
            for (var bar : measures) {
                if (bar.top() > lowerCenter || bar.bottom() < lowerCenter) continue;
                localLeft = Math.min(localLeft, Math.max(0, Math.round(bar.left() * width)));
                localRight = Math.max(localRight, Math.min(width, Math.round(bar.right() * width)));
            }
            if (LedgerStaffAlias.weakerPhase(gray, width, height,
                    lower.pitchGap, lowerRules, upper.pitchGap, upperRules, 5, localLeft, localRight))
                lower.ledgerStepOffset = -10;
        }
        if (staffs.isEmpty() && !measures.isEmpty()) {
            var frame = IsolatedStaffFrame.find(labels, gray, width, height);
            if (frame != null && frame.enclosed(width)) {
                Staff recovered = new Staff(frame.top(), frame.bottom(), frame.gap());
                if (alignedWithMeasureRow(recovered, measures, height)) {
                    recovered.pitchSlope = frame.slope();
                    recovered.pitchTrack = StaffPitchTrack.linear(width, frame.bottom(), frame.gap(), frame.slope());
                    recovered.printedPhase = true;
                    staffs.add(recovered);
                }
            }
        }
        // A semantic header fragment rejected by the measure pass must not own ledger heads.
        if (staffs.size() >= 3 && !measures.isEmpty() && gray != null) {
            var row = staffs.get(0);
            var below = staffs.get(1);
            float center = (row.top + row.bottom) * .5f / height;
            if (row.bottom < below.top && below.top - row.bottom <= 3 * below.gap
                    && row.gap < .9f * below.gap && measures.stream().allMatch(m -> m.top() > center)
                    && PrintedStaffAdmission.railEvidence(gray, width, height, 0, width - 1, row.pitchGap,
                            (line, x) -> staffRuleAt(row, line, x, width)).alignedColumns() < row.pitchGap
                    && PrintedStaffAdmission.railEvidence(gray, width, height, 0, width - 1, below.pitchGap,
                            (line, x) -> staffRuleAt(below, line, x, width)).printed()) staffs.remove(0);
        }
        addClippedStaff(staffs, labels, gray, width, height, measures);
        assignSystemPositions(staffs, measures, height);
        return staffs;
    }

    /** A tilted four-rule edge can seed several compressed groups before the complete frame wins. */
    private static boolean replaceClippedAliasStack(List<Staff> staffs, byte[] labels, byte[] gray,
            int width, int height, List<MeasureRegion> measures, boolean upper) {
        if (staffs.size() < 2) return false;
        Staff edge = staffs.get(upper ? 0 : staffs.size() - 1);
        if ((upper ? edge.top : height - edge.bottom) > 4 * edge.gap) return false;
        for (int skip = 1; skip < staffs.size(); skip++) {
            int index = upper ? skip : staffs.size() - 1 - skip;
            Staff prior = staffs.get(index);
            float distance = upper ? prior.top : height - prior.bottom;
            if (distance < 5 * Math.max(8, prior.gap * .5f)) continue;
            var frame = ClippedStaffFrame.detectAdjacent(gray, width, height, prior.gap, upper);
            if (frame == null || (upper ? prior.top - frame.bottom() : frame.top() - prior.bottom)
                    < 1.5f * frame.gap()) continue;
            boolean aliases = true;
            for (int offset = 0; offset < skip; offset++) {
                Staff s = staffs.get(upper ? offset : staffs.size() - 1 - offset);
                if (s.gap >= frame.gap() * .80f
                        || s.top < frame.top() - .65f * frame.gap()
                        || s.bottom > frame.bottom() + .65f * frame.gap()) {
                    aliases = false;
                    break;
                }
            }
            // Every displaced row lies within the same independently printed edge frame.
            if (!aliases) continue;
            Staff clipped = new Staff(Math.max(0, frame.top()), Math.min(height - 1, frame.bottom()), frame.gap());
            if (!shareMeasureSystem(prior, clipped, measures, height)
                    && (!alignedWithMeasureRow(clipped, measures, height)
                    || ClippedStaffFrame.independent(labels, gray, width, height, frame, upper) == null)) continue;
            clipped.pitchBottom = frame.bottom();
            clipped.pitchSlope = frame.slope();
            clipped.printedPhase = true;
            clipped.clipped = frame;
            for (int offset = 0; offset < skip; offset++) staffs.remove(upper ? 0 : staffs.size() - 1);
            staffs.add(upper ? 0 : staffs.size(), clipped);
            return true;
        }
        return false;
    }

    private static void addClippedStaff(List<Staff> staffs, byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures) {
        if (staffs.isEmpty()) return;
        if (!replaceClippedAliasStack(staffs, labels, gray, width, height, measures, true))
            addClippedStaff(staffs, labels, gray, width, height, measures, true);
        if (!replaceClippedAliasStack(staffs, labels, gray, width, height, measures, false))
            addClippedStaff(staffs, labels, gray, width, height, measures, false);
    }

    private static void addClippedStaff(List<Staff> staffs, byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures, boolean upper) {
        int index = upper ? 0 : staffs.size() - 1;
        var edge = staffs.get(index);
        int adjacent = upper ? index + 1 : index - 1;
        float edgeDistance = upper ? edge.top : height - edge.bottom;
        boolean truncated = staffs.size() > 1 && ((upper ? edge.top <= 0 : edge.bottom >= height - 1)
                || edgeDistance <= edge.gap && edge.gap < .8f * staffs.get(adjacent).gap);
        var prior = truncated ? staffs.get(adjacent) : edge;
        float priorDistance = upper ? prior.top : height - prior.bottom;
        if (priorDistance < 5 * Math.max(8, prior.gap * .5f)) return;
        var frame = ClippedStaffFrame.detectAdjacent(gray, width, height, prior.gap, upper);
        boolean three = frame == null;
        if (three) frame = ClippedStaffFrame.detectThreeVisible(labels, gray, width, height, prior.gap, upper);
        if (frame == null || priorDistance < 5 * Math.min(prior.gap, frame.gap())
                || (upper ? prior.top - frame.bottom() : frame.top() - prior.bottom)
                < 1.5f * frame.gap()) return;
        var clipped = new Staff(Math.max(0, frame.top()), Math.min(height - 1, frame.bottom()), frame.gap());
        if (!shareMeasureSystem(prior, clipped, measures, height)
                && (three || !alignedWithMeasureRow(clipped, measures, height)
                        || ClippedStaffFrame.independent(labels, gray, width, height, frame, upper) == null)) return;
        clipped.pitchBottom = frame.bottom();
        clipped.pitchSlope = frame.slope();
        clipped.printedPhase = true;
        clipped.clipped = frame;
        if (!truncated) staffs.add(upper ? 0 : staffs.size(), clipped);
        else {
            float visibleChange = upper ? Math.abs(edge.bottom - frame.bottom()) : Math.abs(edge.top - frame.top());
            float clippedChange = upper ? edge.pitchBottom - 4 * edge.pitchGap - frame.top()
                    : frame.bottom() - edge.pitchBottom;
            if (visibleChange < .7f * frame.gap() && clippedChange > .45f * frame.gap()) staffs.set(index, clipped);
        }
    }

    static void removeRejectedLedgerStaffs(
            List<Staff> staffs, List<MeasureRegion> rejected,
            List<MeasureRegion> measures, int height) {
        if (rejected.isEmpty()) return;
        boolean changed = false;
        for (int i = staffs.size() - 2; i >= 0; i--) {
            var upper = staffs.get(i);
            var lower = staffs.get(i + 1);
            float gap = upper.gap;
            float separation = lower.bottom - upper.bottom;
            if (upper.bottom - lower.top < gap * .7f
                    || separation < gap * 1.2f || separation > gap * 3.9f) continue;
            for (var removed : rejected) {
                if (Math.abs(removed.top() * height - (upper.top - gap * 2.1f)) <= gap * .4f
                        && Math.abs(removed.bottom() * height - (upper.bottom + gap * 2.1f))
                                <= gap * .4f) {
                    staffs.remove(i);
                    changed = true;
                    break;
                }
            }
        }
        if (changed) assignSystemPositions(staffs, measures, height);
    }

    static boolean dashedOpeningStaffHead(byte[] raw, int width, int height, Component head,
            Staff staff, List<MeasureRegion> measures) {
        if (measures.isEmpty() || staff.index != 0 || staff.count != 2
                || staff.gap < 20 || staff.gap > 42) return false;
        var opening = measures.get(0);
        float x = head.centerX(), y = head.centerY(), gap = staff.gap;
        if (x < opening.left() * width + gap * 2
                || x > opening.right() * width - gap * 1.6f
                || y < opening.top() * height || y > opening.bottom() * height) return false;
        for (int i = 0; i < 5; i++) {
            float rule = staffRuleAt(staff, i, Math.round(x), width);
            if (Math.abs(y - rule) <= gap * .13f)
                return PairedOpeningFourInk.staffRuleOnly(raw, width, height, x, y, gap);
        }
        return false;
    }

    // Deskew and regional recovery can independently reconstruct the same five rules.
    // Compare both outer rules across the page so neighboring or crossing staves survive.
    static void mergeCoincidentStaffs(List<Staff> staffs, int width) {
        for (int i = staffs.size() - 2; i >= 0; i--) {
            Staff a = staffs.get(i), b = staffs.get(i + 1);
            float tolerance = Math.min(a.pitchGap, b.pitchGap) * .25f;
            // A tilted stripe can split into separate projection peaks.
            // Allow a half-gap seed offset only when calibrated outer
            // lines agree to a tighter bound at every sampled position.
            float offset = Math.max(Math.abs(a.top - b.top), Math.abs(a.bottom - b.bottom));
            if (offset > tolerance * 2) continue;
            if (offset > tolerance) tolerance *= .6f;
            boolean same = true;
            for (int sample = 0; sample <= 4; sample++) {
                int x = (width - 1) * sample / 4;
                if (Math.abs(staffRuleAt(a, 0, x, width) - staffRuleAt(b, 0, x, width)) > tolerance
                        || Math.abs(staffRuleAt(a, 4, x, width) - staffRuleAt(b, 4, x, width)) > tolerance) {
                    same = false;
                    break;
                }
            }
            if (same) staffs.remove(b.printedPhase && !a.printedPhase ? i : i + 1);
        }
    }

    static float staffRuleAt(Staff staff, int line, int x, int width) {
        if (staff.pitchTrack != null) {
            float[] at = staff.pitchTrack.at(x);
            return at[0] - (4 - line) * at[1];
        }
        return staff.pitchBottom - (4 - line) * staff.pitchGap
                + staff.pitchSlope * (x - width * .5f);
    }

    /** A compressed semantic alias can overlap a complete page-scale staff and steal its notes. */
    private static void removeCompressedOverlappingStaffAliases(
            List<Staff> staffs, byte[] gray, int width, int height) {
        if (staffs.size() < 2) return;
        float[] gaps = new float[staffs.size()];
        for (int i = 0; i < staffs.size(); i++) gaps[i] = staffs.get(i).gap;
        float pageGap = median(gaps);
        var evidence = gray == null ? null : new java.util.IdentityHashMap<Staff, PrintedStaffAdmission.Evidence>();
        boolean canCheckLocalScale = evidence != null && staffs.size() >= 4;
        staffs.removeIf(alias -> {
            if (canCheckLocalScale && unsupportedStaffAtPrintedEdge(alias, staffs, evidence, gray, width, height))
                return true;
            if (alias.gap >= pageGap * .6f) return false;
            float center = (alias.top + alias.bottom) * .5f;
            for (Staff printed : staffs) {
                if (printed == alias || printed.gap < pageGap * .85f
                        || printed.gap < alias.gap * 1.6f) continue;
                float overlap = Math.min(printed.bottom, alias.bottom) - Math.max(printed.top, alias.top);
                if (overlap <= 0) continue;
                float centerDistance = Math.abs(center - (printed.top + printed.bottom) * .5f);
                if (overlap >= alias.gap * 2f && centerDistance <= printed.gap * 2.5f) return true;
                float edgeDistance = Math.min(Math.abs(center - printed.top), Math.abs(center - printed.bottom));
                if (evidence == null || alias.gap >= pageGap * .5f || alias.pitchGap >= pageGap * .5f
                        || edgeDistance > printed.gap * .5f) continue;
                // Partial contact at an outer rule needs optical ownership on both sides.
                var narrow = evidence.computeIfAbsent(alias, staff -> staffRailEvidence(staff, gray, width, height));
                if (narrow.longestRun() >= Math.max(4, Math.round(alias.pitchGap))
                        || narrow.alignedColumns() >= Math.max(4, Math.min(Math.round(alias.pitchGap * 2),
                                Math.round(width * .02f)))) continue;
                if (evidence.computeIfAbsent(printed, staff -> staffRailEvidence(staff, gray, width, height))
                        .printed()) return true;
            }
            return false;
        });
    }

    /** Local printed rules resolve small aliases even when they dominate a cropped row's median. */
    private static boolean unsupportedStaffAtPrintedEdge(Staff alias, List<Staff> staffs,
            java.util.IdentityHashMap<Staff, PrintedStaffAdmission.Evidence> evidence,
            byte[] gray, int width, int height) {
        float center = (alias.top + alias.bottom) * .5f;
        for (Staff printed : staffs) {
            if (alias.gap >= printed.gap * .5f || alias.pitchGap >= printed.pitchGap * .5f
                    || Math.abs(center - (printed.top + printed.bottom) * .5f) > printed.gap * 2.85f
                    || !staffBandsOverlap(alias, printed, width)) continue;
            var narrow = evidence.computeIfAbsent(alias, staff -> staffRailEvidence(staff, gray, width, height));
            if (narrow.alignedColumns() != 0) return false;
            if (evidence.computeIfAbsent(printed, staff -> staffRailEvidence(staff, gray, width, height))
                    .printed()) return true;
        }
        return false;
    }

    private static boolean staffBandsOverlap(Staff narrower, Staff wider, int width) {
        for (int quarter = 1; quarter <= 3; quarter++) {
            int x = width * quarter / 4;
            float top = Math.max(staffRuleAt(narrower, 0, x, width), staffRuleAt(wider, 0, x, width));
            float bottom = Math.min(staffRuleAt(narrower, 4, x, width), staffRuleAt(wider, 4, x, width));
            if (bottom - top >= narrower.pitchGap * .6f) return true;
        }
        return false;
    }

    private static PrintedStaffAdmission.Evidence staffRailEvidence(
            Staff staff, byte[] gray, int width, int height) {
        return PrintedStaffAdmission.railEvidence(gray, width, height, 0, width - 1,
                staff.pitchGap, (line, x) -> staffRuleAt(staff, line, x, width));
    }

    /**
     * Short breaks in otherwise broad rules must not leave an admitted staff on the wrong pitch
     * phase. This never admits or removes a staff.
     */
    private static void calibrateInterruptedStaffs(
            byte[] gray, int width, int height, List<Staff> staffs, int[] rows, float slope) {
        if (staffs.size() < 4) return;
        for (var raw :
                RawStaffLineDetector.detectFromStrength(
                        rows, Math.max(24, Math.round(width * .25f)), height)) {
            if (!PrintedStaffRuleEvidence.completeInterruptedStaff(gray, width, height, raw, slope)) continue;
            for (Staff staff : staffs) {
                if (staff.printedPhase
                        || staff.printedSlope
                        || raw.gap() < staff.pitchGap * .85f
                        || raw.gap() > staff.pitchGap * 1.18f
                        || Math.abs(staff.top - raw.top()) > raw.gap() * 1.2f
                        || Math.abs(staff.bottom - raw.bottom()) > raw.gap() * 1.2f) continue;
                int corroboration = 0;
                for (Staff other : staffs)
                    if (other != staff && Math.abs(other.pitchGap - raw.gap()) <= raw.gap() * .08f)
                        corroboration++;
                if (corroboration < 3) continue;
                float error =
                        Math.max(
                                Math.abs(staff.pitchBottom - raw.bottom()),
                                Math.abs(staff.pitchGap - raw.gap()) * 6);
                error = Math.max(error, Math.abs(staff.pitchSlope - slope) * width * .5f);
                if (error < raw.gap() * .45f) continue;
                staff.pitchBottom = raw.bottom();
                staff.pitchGap = raw.gap();
                staff.pitchSlope = slope;
                staff.printedPhase = true;
            }
        }
    }

    /**
     * Pale rules can leave a compressed semantic group. Require three other systems to confirm its
     * true scale and broad printed support for every rule.
     */
    private static void recoverFadedStaffAliases(
            byte[] gray,
            int width,
            int height,
            List<Staff> staffs,
            List<MeasureRegion> measures,
            float slope) {
        if (gray == null || staffs.size() < 4) return;
        List<Float> gaps = new ArrayList<>();
        for (Staff s : staffs) gaps.add(s.pitchGap);
        gaps.sort(Float::compare);
        float typical = gaps.get(gaps.size() / 2);
        if (staffs.stream().noneMatch(s -> s.pitchGap < typical * .8f)) return;
        int[] rows = new int[height];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                if ((gray[y * width + x] & 255) < 205) {
                    int row = Math.round(y - slope * (x - width * .5f));
                    if (row >= 0 && row < height) rows[row]++;
                }
        for (var raw :
                RawStaffLineDetector.detectFromStrength(
                        rows, Math.max(24, Math.round(width * .25f)), height)) {
            if (Math.abs(raw.gap() - typical) > typical * .08f) continue;
            int corroboration = 0;
            for (Staff s : staffs)
                if (Math.abs(s.pitchGap - raw.gap()) <= raw.gap() * .08f) corroboration++;
            if (corroboration < 3 || !PrintedStaffRuleEvidence.completeFadedStaff(gray, width, height, raw, slope)) continue;
            for (int i = 0; i < staffs.size(); i++) {
                Staff prior = staffs.get(i);
                if (prior.pitchGap >= raw.gap() * .8f
                        || prior.pitchGap < raw.gap() * .45f
                        || prior.top < raw.top() - raw.gap() * .8f
                        || prior.bottom > raw.bottom() + raw.gap() * .8f
                        || Math.abs((prior.top + prior.bottom - raw.top() - raw.bottom()) * .5f)
                                > raw.gap() * 1.75f) continue;
                Staff recovered = new Staff(raw.top(), raw.bottom(), raw.gap());
                if (!alignedWithMeasureRow(recovered, measures, height)) continue;
                recovered.pitchSlope = slope;
                recovered.printedPhase = true;
                staffs.set(i, recovered);
            }
        }
    }

    /**
     * Thin pale rules can establish scale despite a moderately compressed mask. Three independent
     * systems must corroborate the complete printed group.
     */
    private static void calibrateContrastedFadedStaffs(
            byte[] gray, int width, int height, List<Staff> staffs, float slope) {
        if (gray == null || staffs.size() < 4) return;
        List<Float> gaps = new ArrayList<>();
        for (Staff staff : staffs) gaps.add(staff.pitchGap);
        gaps.sort(Float::compare);
        float typical = gaps.get(gaps.size() / 2);
        int flank = Math.max(2, Math.round(typical * .22f));
        int[] rows = new int[height];
        int flankOffset = flank * width;
        // Float rounding is significant for oblique staff rows.
        boolean flat = slope == 0 && height <= (1 << 24);
        float[] shifts = flat ? null : new float[width];
        if (shifts != null) {
            float middle = width * .5f;
            for (int x = 0; x < width; x++) shifts[x] = slope * (x - middle);
        }
        for (int y = flank; y < height - flank; y++) {
            int start = y * width, end = start + width, aligned = 0;
            for (int at = start; at < end; at++) {
                int ink = gray[at] & 255;
                if (ink > 225
                        || (gray[at - flankOffset] & 255) < ink + 12
                        || (gray[at + flankOffset] & 255) < ink + 12) continue;
                if (flat) {
                    aligned++;
                } else {
                    int row = Math.round(y - shifts[at - start]);
                    if (row >= 0 && row < height) rows[row]++;
                }
            }
            if (flat) rows[y] = aligned;
        }
        for (var raw :
                RawStaffLineDetector.detectFromStrength(
                        rows, Math.max(24, Math.round(width * .25f)), height)) {
            if (Math.abs(raw.gap() - typical) > typical * .08f) continue;
            int corroboration = 0;
            for (float originalGap : gaps)
                if (Math.abs(originalGap - raw.gap()) <= raw.gap() * .08f) corroboration++;
            if (corroboration < 3 || !PrintedStaffRuleEvidence.completeContrastedFadedStaff(gray, width, height, raw, slope))
                continue;
            for (Staff staff : staffs) {
                int independent =
                        corroboration
                                - (Math.abs(staff.pitchGap - raw.gap()) <= raw.gap() * .08f
                                        ? 1
                                        : 0);
                if (independent < 3) continue;
                boolean compressed = staff.pitchGap < raw.gap() * .8f;
                if (staff.printedPhase
                        || staff.printedSlope
                        || staff.pitchTrack != null
                        || staff.pitchGap < raw.gap() * .6f
                        || staff.pitchGap > raw.gap() * 1.2f
                        || Math.abs(staff.pitchBottom - raw.bottom())
                                > raw.gap() * (compressed ? 1.5f : .45f)) continue;
                // A compressed seed must still belong to this complete printed group.
                if (compressed
                        && (Math.abs(staff.top - raw.top()) > raw.gap() * .5f
                                || Math.abs(
                                                (staff.top
                                                                + staff.bottom
                                                                - raw.top()
                                                                - raw.bottom())
                                                        * .5f)
                                        > raw.gap())) continue;
                staff.pitchBottom = raw.bottom();
                staff.pitchGap = raw.gap();
                staff.pitchSlope = slope;
                staff.printedPhase = true;
            }
        }
    }

    /** Center complete printed rule bands instead of using whichever edge pixel wins a peak. */
    private static float[] printedStaffPitch(
            byte[] gray, int width, int height, RawStaffLineDetector.StaffLines raw) {
        return printedStaffPitch(gray, 0, width, width, height, raw, .25f);
    }

    static float[] printedStaffPitch(
            byte[] gray,
            int offset,
            int stride,
            int width,
            int height,
            RawStaffLineDetector.StaffLines raw,
            float support) {
        float[] centers = new float[5];
        int radius = Math.max(2, Math.round(raw.gap() * .28f));
        int strongRules = 0;
        float requiredSupport = width * support;
        int[] strength = new int[(int) Math.min(height, 2L * radius + 1)];
        for (int line = 0; line < 5; line++) {
            int first = Math.max(0, raw.rows()[line] - radius),
                    last = Math.min(height - 1, raw.rows()[line] + radius);
            int rows = last - first + 1;
            int strongest = 0, peak = 0;
            for (int y = first; y <= last; y++) {
                int n = RawStaffLineDetector.countDarkRow(gray, offset + y * stride, width);
                strength[y - first] = n;
                if (n > strongest) {
                    strongest = n;
                    peak = y - first;
                }
            }
            if (strongest < requiredSupport) return null;
            if (strongest >= width * .9f) strongRules++;
            int start = peak, end = peak;
            while (start > 0 && strength[start - 1] >= strongest * .85f) start--;
            while (end + 1 < rows && strength[end + 1] >= strongest * .85f) end++;
            if (end - start + 1 > Math.max(3, raw.gap() * .4f)) return null;
            centers[line] = first + (start + end) * .5f;
            // A dense row of beams can outscore an outer staff rule in the
            // page projection. A printed rule stays thin in individual columns,
            // even on a skewed scan; beams do not. Do not let such a candidate
            // move the pitch reference by an entire staff gap.
            int before = first + start - 1, after = first + end + 1;
            if (RawStaffRasterSupport.peakHasThinSupport(gray, width, offset + (first + peak) * stride,
                    before < 0 ? -1 : offset + before * stride,
                    after >= height ? -1 : offset + after * stride, requiredSupport)) continue;
            int thinColumns = 0, maxThickness = Math.max(3, Math.round(raw.gap() * .4f));
            for (int x = 0; x < width && thinColumns < requiredSupport; x++) {
                if (thinColumns + (width - x) < requiredSupport) return null;
                for (int y = first; y <= last; y++) {
                    if ((gray[offset + y * stride + x] & 255) > 170) continue;
                    int a = y, b = y;
                    while (a > 0
                            && y - a <= maxThickness
                            && (gray[offset + (a - 1) * stride + x] & 255) <= 170) a--;
                    while (b + 1 < height
                            && b - a < maxThickness
                            && (gray[offset + (b + 1) * stride + x] & 255) <= 170) b++;
                    if (b - a + 1 <= maxThickness) {
                        thinColumns++;
                        break;
                    }
                    y = b;
                }
            }
            if (thinColumns < requiredSupport) return null;
        }
        // Regional recovery is deliberately stricter than the page-wide fallback. One
        // interrupted rule is common under a note or dynamic; two make the vertical phase
        // ambiguous enough that semantic staff geometry is safer than re-anchoring it.
        if (support > .5f && strongRules < 4) return null;
        float gap = (centers[4] - centers[0]) / 4;
        for (int line = 1; line < 5; line++)
            if (Math.abs(centers[line] - centers[line - 1] - gap)
                    > Math.max(.75f, gap * (support > .5f ? .20f : .12f))) return null;
        return new float[] {centers[4], gap};
    }

    /** Original contiguous-band reader retained as a conservative fallback on known score rows. */
    private static List<Staff> legacySemanticStaffs(int[] projection, int threshold, int height) {
        List<Float> lines = new ArrayList<>();
        for (int row = 0; row < height; ) {
            if (projection[row] < threshold) {
                row++;
                continue;
            }
            long weighted = 0, strength = 0;
            int end = row;
            while (end < height && projection[end] >= threshold) {
                weighted += (long) end * projection[end];
                strength += projection[end++];
            }
            lines.add(strength == 0 ? (float) row : weighted / (float) strength);
            row = end;
        }
        List<Staff> result = new ArrayList<>();
        for (int start = 0; start + 4 < lines.size(); ) {
            float[] gaps = new float[4];
            for (int index = 0; index < gaps.length; index++)
                gaps[index] = lines.get(start + index + 1) - lines.get(start + index);
            float gap = median(gaps);
            boolean regular = gap >= 2f && gap <= height * .045f;
            for (float candidate : gaps)
                regular &= Math.abs(candidate - gap) <= Math.max(1.5f, gap * .34f);
            if (!regular) {
                start++;
                continue;
            }
            result.add(new Staff(lines.get(start), lines.get(start + 4), gap));
            start += 5;
        }
        return result;
    }

    private static boolean alignedWithMeasureRow(
            Staff staff, List<MeasureRegion> measures, int pageHeight) {
        if (measures == null || measures.isEmpty()) return false;
        float center = (staff.top + staff.bottom) * .5f / pageHeight;
        float tolerance = staff.gap * .75f / pageHeight;
        for (MeasureRegion measure : measures)
            if (center >= measure.top() - tolerance && center <= measure.bottom() + tolerance)
                return true;
        return false;
    }

    private static boolean compatibleStaffScale(Staff candidate, List<Staff> accepted) {
        if (accepted == null || accepted.isEmpty()) return true;
        List<Float> gaps = new ArrayList<>();
        for (Staff staff : accepted) gaps.add(staff.gap);
        gaps.sort(Float::compare);
        float median = gaps.get(gaps.size() / 2);
        return candidate.gap >= median * .68f && candidate.gap <= median * 1.47f;
    }

    private static boolean isolatedMissingSystem(Staff candidate, List<Staff> accepted) {
        if (accepted == null || accepted.isEmpty()) return false;
        float center = (candidate.top + candidate.bottom) * .5f;
        for (Staff staff : accepted) {
            float other = (staff.top + staff.bottom) * .5f;
            // assignSystemPositions uses the same separation boundary. A candidate inside that
            // radius belongs to an already represented grand/orchestral system, not a missing
            // line of music, and admitting it can perturb the selected melody staff.
            if (Math.abs(other - center)
                    <= Math.max(candidate.gap, staff.gap) * MAX_STAFFS_IN_SYSTEM_SEPARATION_GAPS)
                return false;
        }
        return true;
    }

    private static boolean representedStaff(Staff candidate, List<Staff> accepted, int height) {
        float center = (candidate.top + candidate.bottom) * .5f;
        for (Staff staff : accepted) {
            float other = (staff.top + staff.bottom) * .5f;
            if (Math.abs(other - center) <= Math.max(candidate.gap * 2.2f, height * .008f))
                return true;
        }
        return false;
    }

    /** A projection survives until the original page proves another staff owns its rails. */
    static void resolveCurvedStaffAliases(List<Staff> staffs, List<MeasureRegion> measures,
            byte[] source, int width, int height) {
        if (source == null || source.length != (long) width * height) return;
        boolean changed = false;
        for (int i = staffs.size() - 1; i >= 0; i--) {
            var projection = staffs.get(i);
            if (projection.count < 2 || projection.pitchTrack != null
                    || projection.printedPhase || projection.printedSlope) continue;
            for (int direction : new int[]{-1, 1}) {
                int at = i + direction;
                if (at < 0 || at >= staffs.size()) continue;
                var owner = staffs.get(at);
                if (owner.pitchTrack == null || owner.pitchTrack.verified()
                        || Math.abs(owner.pitchGap - projection.pitchGap) > projection.pitchGap * .2f
                        || Math.min(owner.bottom, projection.bottom) - Math.max(owner.top, projection.top)
                                < projection.pitchGap) continue;
                int left = width, right = -1;
                float a = (owner.top + owner.bottom) * .5f / height;
                float b = (projection.top + projection.bottom) * .5f / height;
                for (var bar : measures) {
                    if (bar.top() > Math.min(a, b) || bar.bottom() < Math.max(a, b)) continue;
                    left = Math.min(left, Math.max(2, Math.round(bar.left() * width)));
                    right = Math.max(right, Math.min(width - 3, Math.round(bar.right() * width)));
                }
                if (right <= left) continue;
                var projectionRules = (PrintedStaffAdmission.Rules) (line, x) ->
                        staffRuleAt(projection, line, x, width);
                if (!PrintedStaffAdmission.railEvidence(source, width, height, left, right,
                        projection.pitchGap, projectionRules).printed()) continue;
                var continued = CurvedStaffTrack.continueRight(
                        source, width, height, left, right, owner.pitchGap, owner.pitchTrack);
                if (continued == null || !reusesCurvedStaffInk(
                        source, width, height, left, right, projection.pitchGap, projectionRules, continued)) continue;
                staffs.remove(i);
                changed = true;
                break;
            }
        }
        if (changed) assignSystemPositions(staffs, measures, height);
    }

    private static boolean reusesCurvedStaffInk(byte[] source, int width, int height, int left, int right,
            float gap, PrintedStaffAdmission.Rules projection, StaffPitchTrack owner) {
        var owned = new java.util.BitSet(source.length);
        for (int x = left; x <= right && owner.verifiedAt(x); x++) {
            var frame = owner.at(x);
            int radius = Math.max(1, Math.round(frame[1] * .32f));
            for (int line = 0; line < 5; line++) {
                int center = Math.round(frame[0] - line * frame[1]);
                for (int y = Math.max(0, center - radius); y <= Math.min(height - 1, center + radius); y++)
                    owned.set(y * width + x);
            }
        }
        var independent = PrintedStaffAdmission.railEvidence(source, width, height, left, right, gap, projection, owned);
        return independent.alignedColumns() < 12
                && !InteriorStaffScaleEvidence.printedFragments(source, width, height, left, right,
                        gap, projection, Math.round(gap * 3), owned);
    }

    /**
     * Uses the measure rectangles already resolved by the barline/bracket pass as the authority for
     * system membership. This permits a page to switch between solo rows and connected duet rows
     * without a global spacing guess joining the wrong pair or serializing the duet.
     */
    // Only opt into the shared track frame when every pitch candidate can be explained.
    static List<Staff> reconcilePhysicalTracks(List<Staff> candidates,
            List<SelectedMeasureOrigins.PhysicalMember> tracks, List<MeasureRegion> measures,
            byte[] original, int width, int height) {
        if (tracks.isEmpty() || original == null || original.length != (long) width * height
                || candidates.size() <= tracks.size() || candidates.size() > tracks.size() * 2) return candidates;
        var owners = new java.util.IdentityHashMap<SelectedMeasureOrigins.PhysicalMember, Staff>();
        var unmatched = new ArrayList<Staff>();
        for (var candidate : candidates) {
            SelectedMeasureOrigins.PhysicalMember matched = null;
            for (var track : tracks) {
                if (Math.abs(candidate.pitchGap - track.gap) > track.gap * .22f) continue;
                int votes = 0;
                for (int i = 1; i < 8; i++) {
                    int x = track.left + (track.right - track.left) * i / 8;
                    var local = track.track.at(x);
                    float candidateBottom = staffRuleAt(candidate, 4, x, width);
                    float candidateTop = staffRuleAt(candidate, 0, x, width);
                    float seedBottom = track.rows[4] + track.slope * (x - width * .5f);
                    float seedTop = track.rows[0] + track.slope * (x - width * .5f);
                    if (Math.abs(candidateBottom - local[0]) <= track.gap * .4f
                            && Math.abs(candidateTop - local[0] + 4 * local[1]) <= track.gap * .5f
                            || Math.abs(candidateBottom - seedBottom) <= track.gap * .4f
                            && Math.abs(candidateTop - seedTop) <= track.gap * .5f) votes++;
                }
                if (votes < 4) continue;
                if (matched != null || owners.containsKey(track)) return candidates;
                matched = track;
            }
            if (matched == null) unmatched.add(candidate);
            else owners.put(matched, candidate);
        }
        if (owners.size() != tracks.size()) return candidates;
        var ownedRails = new java.util.BitSet(original.length);
        for (var track : tracks) for (int x = track.left; x <= track.right; x++) {
            var local = track.track.at(x);
            int radius = Math.max(1, Math.round(local[1] * .32f));
            for (int line = 0; line < 5; line++) {
                int center = Math.round(local[0] - line * local[1]);
                if (center < radius + 2 || center + radius + 2 >= height) continue;
                for (int y = center-radius; y <= center+radius; y++)
                    ownedRails.set(y*width+x);
            }
        }
        for (var candidate : unmatched) {
            var independentRules = (PrintedStaffAdmission.Rules) (line, x) ->
                    staffRuleAt(candidate, line, x, width);
            var evidence = PrintedStaffAdmission.railEvidence(original, width, height, 0, width - 1,
                    candidate.pitchGap, independentRules, ownedRails);
            boolean fragments = InteriorStaffScaleEvidence.printedFragments(original, width, height,
                    0, width - 1, candidate.pitchGap, independentRules,
                    Math.max(12, Math.round(candidate.pitchGap * 3)), ownedRails);
            if (evidence.alignedColumns() >= Math.max(12, width * .018f) || fragments) return candidates;
        }
        var resolved = new ArrayList<Staff>();
        for (var track : tracks) {
            var staff = owners.get(track);
            staff.pitchTrack = track.track;
            resolved.add(staff);
        }
        resolved.sort(Comparator.comparingDouble(staff -> staff.top));
        assignSystemPositions(resolved, measures, height);
        return resolved;
    }

    private static void assignSystemPositions(
            List<Staff> staffs, List<MeasureRegion> measures, int pageHeight) {
        int start = 0;
        while (start < staffs.size()) {
            int end = start + 1;
            while (end < staffs.size()) {
                Staff previous = staffs.get(end - 1), next = staffs.get(end);
                if (!shareMeasureSystem(previous, next, measures, pageHeight)) break;
                end++;
            }
            int count = end - start;
            for (int index = start; index < end; index++) {
                Staff staff = staffs.get(index);
                staff.index = index - start;
                staff.count = count;
            }
            start = end;
        }
    }

    private static boolean shareMeasureSystem(
            Staff first, Staff second, List<MeasureRegion> measures, int pageHeight) {
        if (measures == null || pageHeight <= 0) return false;
        float firstCenter = (first.top + first.bottom) * .5f / pageHeight;
        float secondCenter = (second.top + second.bottom) * .5f / pageHeight;
        float tolerance = Math.max(first.gap, second.gap) * .45f / pageHeight;
        for (MeasureRegion measure : measures)
            if (firstCenter >= measure.top() - tolerance
                    && firstCenter <= measure.bottom() + tolerance
                    && secondCenter >= measure.top() - tolerance
                    && secondCenter <= measure.bottom() + tolerance) return true;
        return false;
    }

    /** A detached early downstem below the treble rules can continue as rests on the bass stave. */
    static List<ScoreNoteEvent> crossedClosingBassQuarters(List<DetectedNote> notes,
            List<MeasureRegion> bars, byte[] prepared, byte[] original, int width, int height) {
        if (prepared == null || original == null || prepared == original
                || prepared.length != (long) width * height || original.length != prepared.length
                || bars.isEmpty()) return List.of();
        var result = new ArrayList<ScoreNoteEvent>();
        for (var note : notes) {
            var event = note.event();
            if (event.measureIndex() != bars.size() - 1 || event.staffIndex() != 0 || event.staffCount() != 2
                    || event.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE
                    || event.staffStep() < -2 || event.staffStep() > -1 || event.positionInMeasure() > .17f
                    || event.kind() != ScoreNoteEvent.Kind.PITCHED || event.beamCount() != 0
                    || event.unbeamedDurationBeats() != 1 || event.augmentationDots() != 0
                    || event.tupletDivisor() != 1 || event.tiedFromPrevious() || event.crossStaffBeam()
                    || (event.articulations() & NoteOrnament.GRACE) != 0) continue;
            float gap = note.staffGap();
            if (gap < 10 || gap > 25) continue;
            boolean opposed = false;
            int beamed = 0;
            for (var peer : notes) {
                var other = peer.event();
                if (other.measureIndex() != event.measureIndex() || other.staffIndex() != 0
                        || other.kind() != ScoreNoteEvent.Kind.PITCHED || other.beamCount() == 0
                        || (other.articulations() & NoteOrnament.GRACE) != 0
                        || note.head().centerY() - peer.head().centerY() < gap * 2.2f) continue;
                beamed++;
                if (Math.abs(peer.head().centerX() - note.head().centerX()) < gap * .33f) opposed = true;
            }
            if (!opposed || beamed < 7) continue;
            var a = StemAttachmentEvidence.attachedRawStem(prepared, width, height, note.head(), gap, 2, 170);
            var b = StemAttachmentEvidence.attachedRawStem(original, width, height, note.head(), gap, 2, 170);
            if (a == null || b == null || a[2] <= 0 || b[2] <= 0
                    || Math.abs(a[0] - b[0]) > gap * .14f || Math.abs(a[1] - b[1]) > gap * .32f
                    || note.head().centerX() - a[0] < gap * .22f
                    || a[1] - note.head().centerY() < gap * 2.2f || a[1] - note.head().centerY() > gap * 3.4f) continue;
            result.add(event);
        }
        return result;
    }
}
