// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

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

final class BeamBandEvidence {
    private BeamBandEvidence() {}

    static int thickNonHeadBandsAtThreshold(
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            int x,
            int top,
            int bottom,
            Staff staff,
            int threshold,
            int stemwardX) {
        return thickNonHeadBandsAtThreshold(
                gray, labels, width, height, x, top, bottom, staff, threshold, stemwardX,
                threshold);
    }

    static int thickNonHeadBandsAtThreshold(
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            int x,
            int top,
            int bottom,
            Staff staff,
            int threshold,
            int stemwardX,
            int rootThreshold) {
        float gap = staff.gap, lineTop = staff.top;
        if (x < 1 || x >= width - 1) return 0;
        float[] track = staff.pitchTrack == null ? null : staff.pitchTrack.at(x);
        if (track != null) {
            gap = track[1];
            lineTop = track[0] - 4 * gap;
        }
        int span = Math.round(gap * 2), firstOffset = Math.round(gap);
        int[] leftShift = null, rightShift = null;
        int minimumBand = Math.max(3, Math.round(gap * .30f));
        int strongBand = Math.max(3, (int) Math.ceil(gap * .30f));
        int bands = 0, strongBands = 0, run = 0;
        int provedRuleBands = 0, numeralRuleBands = 0;
        for (int y = top; y <= bottom + 1; y++) {
            boolean ink =
                    y <= bottom
                            && (gray[y * width + x - 1] & 255) < threshold
                            && (gray[y * width + x] & 255) < threshold
                            && (gray[y * width + x + 1] & 255) < threshold
                            && labels[y * width + x] != OmrMeasurePostProcessor.NOTEHEAD;
            if (ink) {
                run++;
                continue;
            }
            int first = y - run;
            int length = run;
            run = 0;
            if (length < minimumBand
                    || !bandReachesInnerProbe(gray, width, height, x, stemwardX, first, y - 1, rootThreshold))
                continue;
            // Thick antialiased staff lines are not beams. Preserve thicker real beams
            // crossing a staff, where most of the band extends beyond the staff ink.
            float bandCenter = y - (length + 1) * .5f;
            boolean onStaff = false;
            for (int line = 0; line < 5; line++)
                if (Math.abs(bandCenter - (lineTop + line * gap)) <= gap * .3f) onStaff = true;
            int staffRows = 0;
            if (onStaff && length <= gap * .55f) {
                if (track != null && leftShift == null) {
                    leftShift = new int[span];
                    rightShift = new int[span];
                    for (int i = 0; i < span; i++) {
                        int dx = firstOffset + i;
                        leftShift[i] = Math.round(staff.pitchTrack.at(x - dx)[0] - track[0]);
                        rightShift[i] = Math.round(staff.pitchTrack.at(x + dx)[0] - track[0]);
                    }
                }
                for (int row = first; row < y; row++) {
                    int leftInk = 0, rightInk = 0;
                    for (int i = 0; i < span; i++) {
                        int dx = firstOffset + i;
                        if (x - dx >= 0
                                && bandRuleInk(
                                        gray,
                                        width,
                                        height,
                                        x - dx,
                                        leftShift == null ? row : row + leftShift[i],
                                        threshold,
                                        track != null)) leftInk++;
                        if (x + dx < width
                                && bandRuleInk(
                                        gray,
                                        width,
                                        height,
                                        x + dx,
                                        rightShift == null ? row : row + rightShift[i],
                                        threshold,
                                        track != null)) rightInk++;
                    }
                    if (leftInk >= span * .85f && rightInk >= span * .85f) staffRows++;
                }
            }
            // The middle of a long beam also has ink on both sides. Suppress it only
            // where an actual staff line runs; horizontal shape alone loses inner eighths.
            boolean onlyStaff =
                    onStaff
                            && (staffRows == length || (staffRows >= 3 && staffRows + 1 == length))
                            && length <= gap * .55f;
            if (!onlyStaff
                    && onStaff
                    && staffRows >= 3
                    && staffRows + 2 >= length
                    && length <= gap * .45f
                    && thinAtInnerProbe(
                            gray, width, height, stemwardX, y - length, y - 1, gap, threshold))
                onlyStaff = true;
            if (!onlyStaff
                    && onStaff
                    && staffRows >= 2
                    && staffRows + 3 >= length
                    && length <= gap * .45f
                    && ((length <= gap * .35f
                                    && thinAtInnerProbe(
                                            gray, width, height, stemwardX, y - length, y - 1, gap,
                                            threshold)
                                    && BeamRuleLocalSlope.find(
                                                    gray,
                                                    width,
                                                    height,
                                                    x,
                                                    lineTop,
                                                    gap,
                                                    threshold,
                                                    bandCenter)
                                            != null)
                            || LocalPrintedStaffBand.matches(
                                    gray, width, height, x, lineTop, gap, threshold, y - length,
                                    y - 1))
                    && !finiteBeamOverRule(
                            gray, width, height, x, y - length, y - 1, staff, threshold))
                onlyStaff = true;
            boolean locallyAlignedRule = false;
            if (!onlyStaff && onStaff && length <= gap * .55f) {
                Float slope =
                        BeamRuleLocalSlope.find(
                                gray, width, height, x, lineTop, gap, threshold, bandCenter);
                if (slope != null && Math.abs(slope) * span >= 1) {
                    int alignedRows = 0;
                    for (int row = y - length; row < y; row++) {
                        int leftInk = 0, rightInk = 0;
                        for (int i = 0; i < span; i++) {
                            int dx = firstOffset + i;
                            if (bandRuleInk(
                                    gray,
                                    width,
                                    height,
                                    x - dx,
                                    row - Math.round(slope * dx),
                                    threshold,
                                    true)) leftInk++;
                            if (bandRuleInk(
                                    gray,
                                    width,
                                    height,
                                    x + dx,
                                    row + Math.round(slope * dx),
                                    threshold,
                                    true)) rightInk++;
                        }
                        if (leftInk >= span * .85f && rightInk >= span * .85f) alignedRows++;
                    }
                    locallyAlignedRule =
                            alignedRows == length || (alignedRows >= 3 && alignedRows + 1 == length);
                    if (locallyAlignedRule) onlyStaff = true;
                }
            }
            if (onlyStaff
                    && (locallyAlignedRule || length >= Math.ceil(gap * .30f))
                    && finiteBeamOverRule(
                            gray, width, height, x, y - length, y - 1, staff, threshold))
                onlyStaff = false;
            // Partial occlusions can break continuous slope witnesses. Three independently
            // sampled rules still prove the fringe through phase and ink-mass agreement.
            if (!onlyStaff
                    && onStaff
                    && length >= 3
                    && length <= Math.ceil(gap * .35f)
                    && LocalPrintedStaffBand.matchesBeyondStem(
                            gray,
                            width,
                            height,
                            x,
                            lineTop,
                            gap,
                            threshold,
                            y - length,
                            y - 1,
                            0,
                            staff.pitchTrack)
                    && (length <= gap * .35f
                            || LocalPrintedStaffBand.matchesRoundedBeyondStem(
                                    gray,
                                    width,
                                    height,
                                    x,
                                    lineTop,
                                    gap,
                                    threshold,
                                    y - length,
                                    y - 1,
                                    0,
                                    staff.pitchTrack))
                    && !finiteBeamOverRule(
                            gray, width, height, x, y - length, y - 1, staff, threshold))
                onlyStaff = true;
            boolean provedRuleBand =
                    !onlyStaff
                            && onStaff
                            && length >= 3
                            && length <= gap * .55f
                            && PrintedRuleInkOwnership.matches(
                                    gray,
                                    width,
                                    height,
                                    x,
                                    y - length,
                                    y - 1,
                                    lineTop,
                                    gap,
                                    0,
                                    staff.pitchTrack)
                            && !finiteBeamOverRule(
                                    gray, width, height, x, y - length, y - 1, staff, threshold);
            provedRuleBand =
                    provedRuleBand
                            || (!onlyStaff
                                    && onStaff
                                    && length >= 3
                                    && length <= Math.ceil(gap * .35f)
                                    && CompleteStaffRuleBeamBand.matches(
                                            gray, width, height, x, lineTop, gap, threshold,
                                            y - length, y - 1)
                                    && !finiteBeamOverRule(
                                            gray, width, height, x, y - length, y - 1, staff,
                                            threshold));
            if (!onlyStaff) bands++;
            if (length >= strongBand && !onlyStaff)
                strongBands++;
            if (provedRuleBand && length >= strongBand)
                provedRuleBands++;
            if (!provedRuleBand
                    && !onlyStaff
                    && length >= strongBand
                    && TupletNumeralBeamBand.matches(
                            gray, width, height, x, y - length, y - 1, top, bottom, lineTop, gap,
                            threshold)) numeralRuleBands++;
        }
        // Preserve a single narrow flag. Adding a second beam needs the full
        // thickness threshold so a thinner slur terminal cannot shorten the note.
        int result = bands > 1 ? Math.max(1, strongBands) : bands;
        // Additional rule proof can remove an extra band, never the sole surviving beam.
        return result > 1 ? Math.max(1, result - provedRuleBands - numeralRuleBands) : result;
    }

    /**
     * A blurred rule may gain two fringe rows at the outer beam probe, while remaining only a thin
     * staff line beside the actual stem.
     */
    private static boolean thinAtInnerProbe(
            byte[] gray,
            int width,
            int height,
            int x,
            int first,
            int last,
            float gap,
            int threshold) {
        if (x < 0 || x >= width) return false;
        int best = 0;
        for (int shift = -2; shift <= 2; shift++) {
            int ink = 0;
            for (int y = Math.max(0, first + shift); y <= Math.min(height - 1, last + shift); y++)
                if ((gray[y * width + x] & 255) < threshold) ink++;
            best = Math.max(best, ink);
        }
        return best < Math.max(3, (int) Math.ceil(gap * .30f));
    }

    /**
     * Both local side probes can lie inside a beam printed over a staff rule. Keep that band only
     * when its thick body ends on both sides and a thinner printed rule continues beyond each end.
     * An unbroken thick rule fails.
     */
    static boolean finiteBeamOverRule(
            byte[] gray,
            int width,
            int height,
            int x,
            int first,
            int last,
            Staff staff,
            int threshold) {
        float gap = staff.gap;
        float[] origin = staff.pitchTrack == null ? null : staff.pitchTrack.at(x);
        if (origin != null) gap = origin[1];
        int thickMinimum = Math.max(3, Math.min(last - first + 1, (int) Math.ceil(gap * .3f)));
        int thinMaximum = Math.max(1, (int) Math.floor(gap * .24f));
        int witnessLength = Math.max(4, Math.round(gap * .75f));
        // Raster phase can add a threshold row without adding beam ink.
        // Narrow finite bodies must outweigh their continuing rule witnesses.
        boolean narrow = last - first + 1 <= gap * .35f;
        for (int direction : new int[] {-1, 1}) {
            double bodyMass = 0, tailMass = 0;
            int thickColumns = 0,
                    thinColumns = 0,
                    taperColumns = 0,
                    beamShift = 0,
                    tailInterruption = 0;
            boolean proven = false, tailStarted = false;
            // A written beam can span most of a system. Keep its two-end proof bounded
            // by actual page columns rather than truncating a long finite body.
            for (int distance = 1; distance < width; distance++) {
                int column = x + direction * distance;
                if (column < 1 || column >= width - 1) break;
                int shift =
                        origin == null ? 0 : Math.round(staff.pitchTrack.at(column)[0] - origin[0]);
                int ink = 0, bestShift = beamShift;
                for (int candidate : new int[] {beamShift, beamShift - 1, beamShift + 1}) {
                    if (Math.abs(candidate) > Math.round(gap * .3f)) continue;
                    int count = 0;
                    for (int y = first + shift + candidate; y <= last + shift + candidate; y++) {
                        if (y < 0 || y >= height) return false;
                        if ((gray[y * width + column] & 255) < threshold) count++;
                    }
                    if (count > ink) {
                        ink = count;
                        bestShift = candidate;
                    }
                }
                beamShift = bestShift;
                shift += beamShift;
                // The continuing rule can be lighter than the beam's dark core.
                // Require a narrow local core, never blank paper, beyond the body.
                if (ink == 0 && thickColumns >= Math.round(gap * 2)) {
                    // A beam's dark core can stop just before the lighter rule's center.
                    // Include its antialiased fringe, still requiring a narrow local core.
                    int fringe = Math.max(1, Math.round(gap * .15f));
                    int ruleFirst = first + shift - beamShift - fringe,
                            ruleLast = last + shift - beamShift + fringe;
                    if (ruleFirst < 0 || ruleLast >= height) return false;
                    int minimum = 255;
                    for (int y = ruleFirst; y <= ruleLast; y++)
                        minimum = Math.min(minimum, gray[y * width + column] & 255);
                    int paper = 255;
                    if (minimum >= 220) {
                        int[] histogram = new int[256];
                        int total = 0;
                        int margin = Math.max(3, Math.round(gap * .6f));
                        for (int y = Math.max(0, ruleFirst - margin);
                                y <= Math.min(height - 1, ruleLast + margin);
                                y++) {
                            histogram[gray[y * width + column] & 255]++;
                            total++;
                        }
                        int target = (total * 3 + 3) / 4, seen = 0;
                        for (int shade = 0; shade < 256; shade++) {
                            seen += histogram[shade];
                            if (seen >= target) {
                                paper = shade;
                                break;
                            }
                        }
                    }
                    if (minimum < 220 || minimum <= paper - 24) {
                        int cutoff =
                                minimum < 220
                                        ? Math.min(220, minimum + 6)
                                        : Math.min(paper - 20, minimum + 6);
                        for (int y = ruleFirst; y <= ruleLast; y++)
                            if ((gray[y * width + column] & 255) < cutoff) ink++;
                    }
                }
                int mass = 0;
                if (narrow) {
                    int margin = Math.max(3, Math.round(gap * .6f)), paper = 0;
                    for (int yy = Math.max(0, first + shift - margin);
                            yy <= Math.min(height - 1, last + shift + margin);
                            yy++) paper = Math.max(paper, gray[yy * width + column] & 255);
                    for (int yy = Math.max(0, first + shift - 2);
                            yy <= Math.min(height - 1, last + shift + 2);
                            yy++) mass += Math.max(0, paper - (gray[yy * width + column] & 255));
                }
                if (ink >= thickMinimum) {
                    // A small articulation can cross the continuing rule just beyond a
                    // beam end. Require a fresh uninterrupted thin witness after it;
                    // never bridge another long beam or accept an entirely thick rule.
                    if (tailStarted) {
                        thinColumns = 0;
                        tailMass = 0;
                        if (++tailInterruption > Math.round(gap * .85f)) break;
                        continue;
                    }
                    taperColumns = 0;
                    thickColumns++;
                    bodyMass += mass;
                } else if (ink > 0 && ink <= thinMaximum && thickColumns >= Math.round(gap * 2)) {
                    tailStarted = true;
                    tailInterruption = 0;
                    tailMass += mass;
                    if (++thinColumns >= witnessLength) {
                        proven = true;
                        break;
                    }
                } else if (tailStarted && ink > thinMaximum) {
                    thinColumns = 0;
                    tailMass = 0;
                    if (++tailInterruption > Math.round(gap * .85f)) break;
                } else if (ink > thinMaximum
                        && ink < thickMinimum
                        && thinColumns == 0
                        && thickColumns >= Math.round(gap * 2)
                        && ++taperColumns <= Math.max(1, Math.round(gap * .2f))) {
                    // Antialiasing can soften the last few columns of a finite beam.
                } else break;
            }
            if (!proven
                    || narrow
                            && bodyMass / Math.max(1, thickColumns)
                                    <= tailMass / Math.max(1, thinColumns) * 1.10) return false;
        }
        return true;
    }

    /**
     * Follow a thick ink path toward the stem. Two beams can merge at the inner probe; a nearby
     * slur cannot supply another unattached outer band.
     */
    static boolean bandReachesInnerProbe(
            byte[] gray,
            int width,
            int height,
            int fromX,
            int toX,
            int firstY,
            int lastY,
            int threshold) {
        if (fromX == toX) return true;
        int distance = Math.abs(toX - fromX), direction = Integer.signum(toX - fromX);
        int top = Math.max(1, firstY - distance), bottom = Math.min(height - 2, lastY + distance);
        int low = Math.max(top, firstY + 1), high = Math.min(bottom, lastY - 1);
        if (low > high) return false;
        boolean[] reachable = new boolean[bottom - top + 1];
        java.util.Arrays.fill(reachable, low - top, high - top + 1, true);
        for (int step = 1; step <= distance; step++) {
            int x = fromX + direction * step;
            if (x < 1 || x >= width - 1) return false;
            int first = Math.max(top, low - 1), last = Math.min(bottom, high + 1);
            low = last + 1;
            high = first - 1;
            // A path moves by at most one row. Save the old upper neighbor before
            // overwriting it so gaps in the reachable set survive each step.
            boolean upper = false;
            for (int y = first; y <= last; y++) {
                int i = y - top;
                boolean current = reachable[i];
                boolean connected = upper || current || (y < last && reachable[i + 1]);
                upper = current;
                for (int dy = -1; connected && dy <= 1; dy++) {
                    int p = (y + dy) * width + x;
                    connected = (gray[p - 1] & 255) < threshold
                            && (gray[p] & 255) < threshold && (gray[p + 1] & 255) < threshold;
                }
                reachable[i] = connected;
                if (connected) {
                    low = Math.min(low, y);
                    high = y;
                }
            }
            if (low > high) return false;
        }
        return true;
    }

    /** Follow a printed staff's slope when testing whether a short band is only rule ink. */
    private static boolean bandRuleInk(
            byte[] gray, int width, int height, int x, int y, int threshold, boolean curved) {
        for (int yy = Math.max(0, y - (curved ? 1 : 0));
                yy <= Math.min(height - 1, y + (curved ? 1 : 0));
                yy++) if ((gray[yy * width + x] & 255) < threshold) return true;
        return false;
    }

    private record QuartetLane(Staff staff, int measure) {}

    private record ProvedQuartet(
            PairedGraceBeamInk.ClosedDoubleBeam beam, List<Component> owners, float from, float to) {}

    /** Recover complete upper-staff quartets before the note clock sees their beam fragments. */
    static java.util.Set<Component> closedDoubleBeamQuartets(
            byte[] labels, byte[] gray, byte[] source, int width, int height, List<Component> heads,
            List<Staff> staffs, List<MeasureRegion> measures, List<Component> rejected,
            java.util.Set<Component> closedEighthOwners) {
        var owners = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        if (gray == null || source == null || gray.length != source.length) return owners;
        for (var head : heads) {
            var staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (CrossedChordRecovery.slopingBeamPair(labels, gray, source, width, height, head.centerX(), head.centerY(), gap, false)) {
                rejected.add(head);
            } else if (head.area() >= gap * gap * .6f
                    && CrossedChordRecovery.slopingBeamPair(labels, gray, source, width, height, head.centerX(), head.centerY(), gap, true)) {
                owners.add(head);
                closedEighthOwners.remove(head);
            }
        }
        var lanes = new HashMap<QuartetLane, List<Component>>();
        var knownRejected = new java.util.HashSet<>(rejected);
        for (var head : heads) {
            if (knownRejected.contains(head)) continue;
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null || staff.count != 2 || staff.index != 0) continue;
            int bar = ScoreGeometry.containingMeasureForStaff(
                    measures, head.centerX() / width, head.centerY() / height, staff, height);
            if (bar >= 0) lanes.computeIfAbsent(new QuartetLane(staff, bar), unused -> new ArrayList<>()).add(head);
        }
        for (var lane : lanes.entrySet()) {
            float gap = lane.getKey().staff.gap;
            if (gap < 11 || gap > 29 || lane.getValue().size() > 40) continue;
            var attacks = new ArrayList<List<Component>>();
            lane.getValue().sort(Comparator.comparingDouble(h -> h.centerX()));
            for (var head : lane.getValue()) {
                if (head.area() < gap * gap * .58f || head.maxX() - head.minX() + 1 > gap * 1.48f
                        || !BeamMaskEvidence.printedPairedEndpointCore(gray, width, height, head, gap * .95f)
                        || !BeamMaskEvidence.printedPairedEndpointCore(source, width, height, head, gap * .95f)) continue;
                if (attacks.isEmpty() || head.centerX() - attacks.get(attacks.size() - 1).get(0).centerX() > gap * .35f)
                    attacks.add(new ArrayList<>());
                attacks.get(attacks.size() - 1).add(head);
            }
            boolean openingChord = attacks.size() == 5 && attacks.get(0).size() >= 2;
            boolean twoQuartets = attacks.size() == 8 && attacks.stream().allMatch(a -> a.size() == 1);
            var first = openingChord || twoQuartets
                    ? proveQuartet(gray, source, width, height, attacks.subList(0, 4), gap) : null;
            var next = first != null && twoQuartets
                    ? proveQuartet(gray, source, width, height, attacks.subList(4, 8), gap) : null;
            if (first == null || twoQuartets && next == null) {
                first = proveOpeningQuartetBesideOtherRhythm(labels, gray, source, width, height, attacks, gap);
                next = null;
            }
            if (first == null && gray != source)
                first = proveSpacedOpeningQuartet(gray, source, width, height, attacks, gap);
            var proofs = first == null ? List.<ProvedQuartet>of()
                    : next == null ? List.of(first) : List.of(first, next);
            if (proofs.size() < 2) {
                var high = proveHighQuartets(gray, source, width, height, lane.getKey().staff, attacks);
                if (!high.isEmpty()) {
                    var joined = new ArrayList<>(proofs);
                    for (var proof : high)
                        if (joined.stream().noneMatch(known -> known.owners.equals(proof.owners)))
                            joined.add(proof);
                    proofs = joined;
                }
            }
            if (gray != source)
                closeSingleBeamAfterQuartet(labels, gray, source, width, height, attacks, lane.getValue(),
                        first, gap, closedEighthOwners, rejected);
            for (var proof : proofs) {
                owners.addAll(proof.owners);
                for (var head : lane.getValue())
                    if (!owners.contains(head) && beamOwnsQuartetIsland(
                            labels, gray, source, width, head, proof, gap))
                        rejected.add(head);
            }
        }
        return owners;
    }

    /** Extra room for an opening accidental does not split a physically continuous double beam. */
    private static ProvedQuartet proveSpacedOpeningQuartet(byte[] prepared, byte[] original, int width, int height,
            List<List<Component>> attacks, float gap) {
        if (attacks.size() != 6 || attacks.stream().anyMatch(a -> a.size() != 1)
                || Math.abs(attacks.get(4).get(0).centerY() - attacks.get(5).get(0).centerY()) > gap * .24f)
            return null;
        float[] xs = new float[4], ys = new float[4];
        var owners = new ArrayList<Component>(4);
        for (int i = 0; i < 4; i++) {
            var head = attacks.get(i).get(0);
            xs[i] = head.centerX();
            ys[i] = head.centerY();
            owners.add(head);
        }
        var beam = PairedGraceBeamInk.closedDownstemQuartet(prepared, original, width, height, xs, ys, gap, true);
        if (beam == null) return null;
        return new ProvedQuartet(beam, owners, xs[0] - gap * .8f, xs[3] - gap * .25f);
    }

    /** Prove a closing pair from each plane before treating a small interior head as beam ink. */
    private static void closeSingleBeamAfterQuartet(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, List<List<Component>> attacks, List<Component> laneHeads,
            ProvedQuartet opening, float gap, java.util.Set<Component> eighthOwners, List<Component> rejected) {
        if (opening == null || attacks.size() != 6 || attacks.stream().anyMatch(a -> a.size() != 1)) return;
        var first = attacks.get(4).get(0);
        var last = attacks.get(5).get(0);
        if (Math.abs(first.centerY() - last.centerY()) > gap * .24f) return;

        float[] xs = new float[4], ys = new float[4];
        for (int i = 0; i < 4; i++) {
            xs[i] = attacks.get(i).get(0).centerX();
            ys[i] = attacks.get(i).get(0).centerY();
        }
        boolean spaced = xs[1] - xs[0] > gap * 2.75f;
        var rawOpening = PairedGraceBeamInk.closedDownstemQuartet(original, original, width, height,
                xs, ys, gap, spaced);
        if (rawOpening == null) return;
        var pairXs = new float[] {first.centerX(), last.centerX()};
        var pairYs = new float[] {first.centerY(), last.centerY()};
        var raw = PairedGraceBeamInk.closedDownstemPair(original, width, height, pairXs, pairYs, gap,
                rawOpening, xs[3], 1);
        var ready = PairedGraceBeamInk.closedDownstemPair(prepared, width, height, pairXs, pairYs, gap,
                opening.beam(), xs[3], 2);
        if (raw == null || ready == null || Math.abs(raw.at(raw.left()) - ready.at(ready.left())) > gap * .17f
                || Math.abs(raw.at(raw.right()) - ready.at(ready.right())) > gap * .17f) return;
        eighthOwners.add(first);
        eighthOwners.add(last);
        for (var h : laneHeads) {
            if (h != first && h != last && closingBeamOwnsIsland(labels, prepared, original, width, h, ready, raw, gap))
                rejected.add(h);
        }
    }

    private static boolean closingBeamOwnsIsland(byte[] labels, byte[] gray, byte[] raw, int width,
            Component head, PairedGraceBeamInk.ClosedSingleBeam a, PairedGraceBeamInk.ClosedSingleBeam b, float gap) {
        if (head.area() > gap * gap * .56f || head.maxX() - head.minX() + 1 > gap * 1.13f
                || head.maxY() - head.minY() + 1 > gap * .85f
                || head.minX() < a.left() + gap * .40f || head.maxX() > a.right()) return false;
        int ink = 0, owned = 0;
        for (int row = head.minY(); row <= head.maxY(); row++) {
            for (int x = head.minX(); x <= head.maxX(); x++) {
                int at = row * width + x;
                if (labels[at] != OmrMeasurePostProcessor.NOTEHEAD
                        || (gray[at] & 255) >= 170 || (raw[at] & 255) >= 170) continue;
                ink++;
                if (Math.abs(row - a.at(x)) <= gap * .46f && Math.abs(row - b.at(x)) <= gap * .46f) owned++;
            }
        }
        return ink >= head.area() * .72f && owned >= ink * .93f;
    }

    /** Low semantic islands can split the attack list before a high quartet owns its rails. */
    private static List<ProvedQuartet> proveHighQuartets(byte[] gray, byte[] raw, int width, int height,
            Staff staff, List<List<Component>> attacks) {
        if (gray == raw || staff.gap < 15 || staff.gap > 25) return List.of();
        float top = staff.top, gap = staff.gap;
        var high = new ArrayList<List<Component>>();
        for (var attack : attacks) {
            var candidates = attack.stream().filter(h -> h.centerY() >= top - gap * 2.15f
                    && h.centerY() <= top + gap * 1.43f).toList();
            if (candidates.size() > 1) return List.of();
            if (!candidates.isEmpty()) high.add(candidates);
        }
        if (high.size() == attacks.size() && attacks.stream().allMatch(group -> group.size() == 1))
            return List.of();
        if (high.size() == 5) {
            var beam = proveQuartet(raw, gray, width, height, high.subList(0, 4), gap);
            return beam == null ? List.of() : List.of(beam);
        }
        if (high.size() != 8) return List.of();
        var result = new ArrayList<ProvedQuartet>(2);
        for (int start : new int[] {0, 4}) {
            var beam = proveQuartet(raw, gray, width, height, high.subList(start, start + 4), gap);
            if (beam != null) result.add(beam);
        }
        return result;
    }

    /** A complete opening beam owns its own heads even when the bar ends with a different rhythm. */
    private static ProvedQuartet proveOpeningQuartetBesideOtherRhythm(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<List<Component>> attacks, float gap) {
        if (source == gray || attacks.size() < 5) return null;
        var heads = new ArrayList<List<Component>>(4);
        for (int i = 0; i < 4; i++) {
            var highest = attacks.get(i).stream().min(Comparator.comparingDouble(h -> h.centerY())).orElseThrow();
            heads.add(List.of(highest));
        }
        if (attacks.get(4).get(0).centerX() - heads.get(3).get(0).centerX() < gap * 1.4f) return null;
        var proof = proveQuartet(gray, source, width, height, heads, gap);
        if (proof == null) return null;
        // A second real chord head is outside the proved rails and vetoes this single-owner path.
        for (int i = 0; i < heads.size(); i++)
            for (var candidate : attacks.get(i))
                if (candidate != heads.get(i).get(0)
                        && !beamOwnsQuartetIsland(labels, gray, source, width, candidate, proof, gap)) return null;
        return proof;
    }

    private static ProvedQuartet proveQuartet(byte[] gray, byte[] source, int width, int height,
            List<List<Component>> attacks, float gap) {
        float[] xs = new float[4], ys = new float[4];
        var owners = new ArrayList<Component>();
        for (int i = 0; i < xs.length; i++) {
            var attack = attacks.get(i);
            var bottom = attack.stream().max(Comparator.comparingDouble(h -> h.centerY())).orElseThrow();
            xs[i] = bottom.centerX();
            ys[i] = bottom.centerY();
            owners.addAll(attack);
        }
        var beam = PairedGraceBeamInk.closedDownstemQuartet(gray, source, width, height, xs, ys, gap);
        return beam == null ? null : new ProvedQuartet(
                beam, owners, xs[0] - gap * .8f, xs[xs.length - 1] - gap * .25f);
    }

    private static boolean beamOwnsQuartetIsland(byte[] labels, byte[] gray, byte[] source,
            int width, Component head, ProvedQuartet proof, float gap) {
        var beam = proof.beam;
        float y = head.centerY() - beam.offset(head.centerX());
        if (head.minX() < proof.from || head.maxX() > proof.to
                || head.maxY() - head.minY() + 1 > gap * 1.32f
                || y < beam.top() || y > beam.bottom()) return false;
        // Some surviving islands are split pieces of a larger semantic component. Inspect all
        // visible ink in their bounds, so a neighboring oval outside the rails vetoes removal.
        int labeled = 0, owned = 0, outside = 0;
        int limit = Math.max(120, beam.ink());
        for (int row = head.minY(); row <= head.maxY(); row++)
            for (int x = head.minX(); x <= head.maxX(); x++) {
                int p = row * width + x;
                if ((gray[p] & 255) >= limit || (source[p] & 255) >= 163) continue;
                float phase = row - beam.offset(x);
                if (phase < beam.top() - gap * .14f || phase > beam.bottom() + gap * .14f) outside++;
                else owned++;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD) labeled++;
            }
        return labeled >= head.area() * .38f && outside <= (owned + outside) * .07f;
    }

    /** Near a beam end, the head mask may have no rail ink on its outer side. */
    /** Restore a beamed-in rest and the terminal sixteenth under the same downstem rails. */
    static List<ScoreRestEvent> restoreDownstemDoubleBeamRests(List<ScoreNoteEvent> notes,
            List<Component> heads, List<ScoreRestEvent> rests, List<MeasureRegion> bars,
            List<SixteenthRestDetector.Staff> staffs, byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Map<Component, List<String>> admissions,
            Map<Component, PrintedValueDecision> routes) {
        if (!RasterEvidence.sameRaster(gray, raw) || gray == raw || notes.size() != heads.size()) return rests;
        var restored = new ArrayList<>(rests);
        for (int i = 0; i < notes.size(); i++) {
            var c = notes.get(i);
            if (!terminalDoubleBeamRestHead(c) || c.beamCount() != 1 || c.tiedFromPrevious()
                    || c.positionInMeasure() < .86f) continue;
            int repeated = -1, first = -1;
            boolean terminal = true;
            for (int j = i - 1; j >= 0 && notes.get(j).measureIndex() == c.measureIndex(); j--) {
                var candidate = notes.get(j);
                if (candidate.staffIndex() != 0 || candidate.staffCount() != 2) continue;
                if (repeated < 0) repeated = j;
                else { first = j; break; }
            }
            for (int j = i + 1; j < notes.size() && notes.get(j).measureIndex() == c.measureIndex(); j++) {
                if (notes.get(j).staffIndex() == 0 && notes.get(j).staffCount() == 2) {
                    terminal = false;
                    break;
                }
            }
            if (first < 0 || !terminal) continue;
            var a = notes.get(first);
            var b = notes.get(repeated);
            if (!terminalDoubleBeamRestHead(a) || !terminalDoubleBeamRestHead(b)
                    || a.beamCount() != 2 || b.beamCount() != 2 || a.tiedFromPrevious()
                    || a.staffStep() != b.staffStep() || b.staffStep() - c.staffStep() != 1
                    || a.clefBottomDiatonic() != c.clefBottomDiatonic()) continue;
            int barIndex = c.measureIndex();
            if (restored.stream().anyMatch(r -> r.measureIndex() == barIndex && r.staffIndex() == 0
                    && r.positionInMeasure() > a.positionInMeasure()
                    && r.positionInMeasure() < c.positionInMeasure())) continue;
            var bar = bars.get(barIndex);
            var before = heads.get(first);
            var after = heads.get(repeated);
            var last = heads.get(i);
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.index() != 0 || staff.count() != 2 || gap < 14 || gap > 27
                        || before.centerY() < staff.top() || before.centerY() >= staff.bottom()
                        || staff.top() > bar.bottom() * height || staff.bottom() < bar.top() * height) continue;
                float[] xs = {before.centerX(), after.centerX(), last.centerX()};
                float[] ys = {before.centerY(), after.centerY(), last.centerY()};
                var glyph = RawBeamedTwoBulbRests.restAboveClosedDownstemTrio(
                        labels, gray, raw, width, height, xs, ys, gap);
                if (glyph == null) continue;
                float center = (glyph.upper().x() + glyph.lower().x()) * .5f;
                float position = (center / width - bar.left()) / (bar.right() - bar.left());
                restored.add(new ScoreRestEvent(barIndex, position, (glyph.top() + glyph.bottom()) * .5f / height,
                        (glyph.bottom() - glyph.top() + 1f) / height, 0, 2, .25));
                notes.set(first, a.withFollowingRest(.25f));
                notes.set(repeated, b.withoutIncomingTie());
                notes.set(i, c.withBeamAndStem(2, -1, 0));
                var facts = new ArrayList<>(admissions.getOrDefault(last, List.of()));
                facts.add("OWNED_DOWNSTEM_DOUBLE_BEAM_REST");
                admissions.put(last, List.copyOf(facts));
                routes.computeIfPresent(last, (head, route) -> route.withCallerState(0, 2, facts));
                break;
            }
        }
        if (restored.size() == rests.size()) return rests;
        restored.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return restored;
    }

    private static boolean terminalDoubleBeamRestHead(ScoreNoteEvent note) {
        return note.staffIndex() == 0 && note.staffCount() == 2 && note.stemDirection() == -1
                && note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !note.crossStaffBeam() && note.tupletDivisor() == 1 && note.augmentationDots() == 0
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    /** A literal sixteenth rest may hang below a continuous upstem double beam. */
    static List<ScoreRestEvent> restoreUpstemDoubleBeamRests(List<ScoreNoteEvent> notes,
            List<Component> heads, List<ScoreRestEvent> rests, List<MeasureRegion> bars,
            List<SixteenthRestDetector.Staff> staffs, byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Map<Component, List<String>> admissions,
            Map<Component, PrintedValueDecision> routes) {
        if (!RasterEvidence.sameRaster(gray, raw) || gray == raw || notes.size() != heads.size()) return rests;
        var byBar = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffIndex() == 0 && n.staffCount() == 2)
                byBar.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        var restored = new ArrayList<ScoreRestEvent>();
        int budget = 16;
        for (var entry : byBar.entrySet()) {
            int measure = entry.getKey();
            var attacks = entry.getValue();
            if (attacks.size() < 3) continue;
            attacks.sort(Comparator.comparingDouble(i -> heads.get(i).centerX()));
            int first = attacks.get(attacks.size() - 3), repeated = attacks.get(attacks.size() - 2);
            int last = attacks.get(attacks.size() - 1);
            var a = notes.get(first);
            var b = notes.get(repeated);
            var c = notes.get(last);
            if (!raisedBeamedRestHead(a) || !raisedBeamedRestHead(b) || !raisedBeamedRestHead(c)
                    || a.staffStep() != b.staffStep() || a.clefBottomDiatonic() != b.clefBottomDiatonic()
                    || b.beamCount() != 2 || a.tiedFromPrevious() || c.tiedFromPrevious()) continue;
            var before = heads.get(first);
            var after = heads.get(repeated);
            var terminal = heads.get(last);
            var bar = bars.get(measure);
            if (rests.stream().anyMatch(r -> r.measureIndex() == measure && r.staffIndex() == 0
                    && r.positionInMeasure() > a.positionInMeasure()
                    && r.positionInMeasure() < c.positionInMeasure())) continue;
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.index() != 0 || staff.count() != 2 || gap < 13 || gap > 27
                        || staff.bottom() < bar.top() * height || staff.top() > bar.bottom() * height
                        || before.centerY() < staff.top() || before.centerY() > staff.bottom() + 2.35f * gap
                        || after.centerX() - before.centerX() < gap * 2.9f
                        || after.centerX() - before.centerX() > gap * 4.0f
                        || terminal.centerX() - after.centerX() < gap * 1.38f
                        || terminal.centerX() - after.centerX() > gap * 2.18f
                        || Math.abs(after.centerY() - before.centerY()) > gap * .25f
                        || terminal.centerY() - after.centerY() < gap * .45f
                        || terminal.centerY() - after.centerY() > gap * 1.10f
                        || bar.right() * width - terminal.centerX() > 1.65f * gap
                        || bar.right() * width < terminal.maxX()) continue;
                if (--budget < 0) break;
                float center = (before.centerX() + after.centerX()) * .5f;
                var glyph = RawBeamedTwoBulbRests.compactTwoBulbRest(labels, gray, raw, width, height,
                        Math.round(center - gap * .84f), Math.round(center + gap * .70f),
                        before.centerY() - gap * 1.10f, gap);
                if (glyph == null || glyph.bottom() < before.centerY() - gap * .22f
                        || glyph.bottom() > before.centerY() + gap * .44f
                        || glyph.upper().y() > before.centerY() - gap * 1.0f
                        || !raisedRestSharedBeams(gray, raw, width, height, before, after, terminal,
                                glyph.upper().y(), gap)) continue;
                float position = (((glyph.upper().x() + glyph.lower().x()) * .5f / width) - bar.left())
                        / (bar.right() - bar.left());
                restored.add(new ScoreRestEvent(measure, position, (glyph.top() + glyph.bottom()) * .5f / height,
                        (glyph.bottom() - glyph.top() + 1f) / height, 0, 2, .25));
                notes.set(first, a.withBeamAndStem(2, 1, 0).withFollowingRest(.25f));
                notes.set(repeated, b.withoutIncomingTie());
                notes.set(last, c.withBeamAndStem(2, 1, 0));
                for (var owner : List.of(before, terminal)) {
                    var facts = new ArrayList<>(admissions.getOrDefault(owner, List.of()));
                    facts.add("OWNED_UPSTEM_DOUBLE_BEAM_REST");
                    admissions.put(owner, List.copyOf(facts));
                    routes.computeIfPresent(owner, (head, route) -> route.withCallerState(0, 2, facts));
                }
                break;
            }
            if (budget < 0) break;
        }
        if (restored.isEmpty()) return rests;
        restored.addAll(rests);
        restored.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return restored;
    }

    private static boolean raisedBeamedRestHead(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.stemDirection() >= 0 && n.beamCount() >= 1 && n.beamCount() <= 2
                && !n.crossStaffBeam() && n.augmentationDots() == 0 && n.tupletDivisor() == 1
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && (n.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static boolean raisedRestSharedBeams(byte[] gray, byte[] raw, int width, int height,
            Component before, Component after, Component last, float upperBulbY, float gap) {
        int lowerHint = Math.round(upperBulbY - gap * 1.56f);
        int left = pairedUpperBeamShaft(gray, raw, width, height, before, lowerHint, gap);
        int middle = pairedUpperBeamShaft(gray, raw, width, height, after, lowerHint, gap);
        int right = pairedUpperBeamShaft(gray, raw, width, height, last, lowerHint, gap);
        if (left < 3 || middle <= left || right <= middle || right + 2 >= width
                || upperBulbY < gap * 4.4f || upperBulbY >= height - gap
                || right - left < gap * 4.2f || right - left > gap * 6.2f) return false;
        int capReach = Math.round(gap * .30f);
        int first = left + capReach, end = right - capReach, span = end - first + 1;
        float center = (first + end) * .5f;
        for (float slope : new float[] {0, .05f, -.05f, .10f, -.10f}) {
            for (int lower = lowerHint - 7; lower <= lowerHint + 7; lower++) {
                for (int separation = Math.round(gap * .77f); separation <= Math.round(gap * 1.18f); separation++) {
                    int graySlit = 0, rawSlit = 0, rails = 0;
                    for (int x = first; x <= end; x++) {
                        int y = Math.round(lower + slope * (x - center)), at = y * width + x;
                        int top = at - separation * width;
                        if (!topAndBottomRailPixels(gray, width, at, top)
                                || !topAndBottomRailPixels(raw, width, at, top)) {
                            continue;
                        }
                        rails++;
                        if (hasBeamSlit(gray, width, at, top, separation)) graySlit++;
                        if (hasBeamSlit(raw, width, at, top, separation)) rawSlit++;
                    }
                    if (rails >= .91f * span && Math.min(graySlit, rawSlit) >= .68f * span
                            && hasAttachedDoubleBeamCap(gray, raw, width, left, 1, capReach,
                                    lower, slope, center, separation)
                            && hasAttachedDoubleBeamCap(gray, raw, width, right, -1, capReach,
                                    lower, slope, center, separation))
                        return true;
                }
            }
        }
        return false;
    }

    private static boolean hasAttachedDoubleBeamCap(byte[] gray, byte[] raw, int width,
            int shaft, int intoBeam, int capReach, int lower, float slope, float center, int spacing) {
        for (int inset = 0; inset <= capReach; inset++) {
            int x = shaft + intoBeam * inset;
            int bottom = Math.round(lower + slope * (x - center)) * width + x;
            int top = bottom - spacing * width;
            if (topAndBottomRailPixels(gray, width, bottom, top)
                    && topAndBottomRailPixels(raw, width, bottom, top)) return true;
        }
        return false;
    }

    private static boolean topAndBottomRailPixels(byte[] ink, int width, int lower, int upper) {
        int reach = 2 * width;
        return (ink[lower - reach] & 255) < 155 && (ink[lower + reach] & 255) < 155
                && (ink[upper - reach] & 255) < 155 && (ink[upper + reach] & 255) < 155;
    }

    private static boolean hasBeamSlit(byte[] ink, int width, int lower, int upper, int spacing) {
        int lowerTone = 255, upperTone = 255;
        for (int offset = -2; offset <= 2; offset++) {
            lowerTone = Math.min(lowerTone, ink[lower + offset * width] & 255);
            upperTone = Math.min(upperTone, ink[upper + offset * width] & 255);
        }
        int threshold = Math.max(lowerTone, upperTone) + 22;
        for (int offset = Math.round(spacing * .32f); offset <= Math.round(spacing * .67f); offset++)
            if ((ink[upper + offset * width] & 255) >= threshold) return true;
        return false;
    }

    private static List<Component> terminalTrebleBeamBodyAliases(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Component> heads, List<Staff> staffs, List<Component> rejected) {
        if (!RasterEvidence.sameRaster(gray, raw) || gray == raw || heads.size() > 2400) return List.of();
        var alreadyRejected = new java.util.HashSet<>(rejected);
        var aliases = new ArrayList<Component>();
        int trials = 256;
        for (var mask : heads) {
            if (alreadyRejected.contains(mask)) continue;
            var staff = nearestHeadStaff(staffs, mask.centerY());
            if (staff == null || staff.index != 0 || staff.count != 2) continue;
            float gap = staff.gap;
            int across = mask.maxX() - mask.minX() + 1, depth = mask.maxY() - mask.minY() + 1;
            if (gap < 14 || gap > 27 || mask.centerY() < staff.top - .64f * gap
                    || mask.centerY() > staff.top + gap * 3.03f
                    || depth < gap * .25f || across < gap * .36f) continue;
            boolean compact = across <= gap * 1.48f && depth <= gap * .86f && mask.area() <= gap * gap * .78f;
            // A joined high classifier island can span more than one intervening note column.
            boolean joinedRail = across >= gap * 2.4f && across <= gap * 3.55f
                    && across >= 2.40f * depth && depth <= gap * 1.27f && mask.area() <= gap * gap * 1.86f;
            if (!compact && !joinedRail) continue;
            int[] members = PrintedNoteValues.completeHeadMembers(labels, width, height, mask, false);
            if (members == null) continue;
            int both = 0;
            for (int pixel : members)
                if ((gray[pixel] & 255) < 166 && (raw[pixel] & 255) < 166) both++;
            if (both < members.length * .94f) continue;
            var aStem = StemAttachmentEvidence.attachedRawStem(gray, width, height, mask, gap, 4, 187);
            var bStem = StemAttachmentEvidence.attachedRawStem(raw, width, height, mask, gap, 4, 187);
            if (aStem != null && aStem[2] < 0 || bStem != null && bStem[2] < 0) continue;
            var owners = new ArrayList<Component>();
            for (var note : heads)
                if (note.centerY() - mask.centerY() >= gap * 2.17f
                        && note.centerY() - mask.centerY() <= gap * 5.4f
                        && Math.abs(note.centerX() - mask.centerX()) <= gap * 5.25f
                        && nearestHeadStaff(staffs, note.centerY()) == staff
                        && BassRailContinuity.bassDyadRailHead(gray, width, height, note, gap)
                        && BassRailContinuity.bassDyadRailHead(raw, width, height, note, gap))
                    owners.add(note);
            var shafts = new ArrayList<Integer>();
            for (var owner : owners) {
                int x = pairedUpperBeamShaft(gray, raw, width, height, owner, mask.centerY(), gap);
                if (x >= 0) shafts.add(x);
            }
            if (!trebleBeamBorrowsOnly(aStem, shafts, gap) || !trebleBeamBorrowsOnly(bStem, shafts, gap))
                continue;
            boolean owned = false;
            for (int left : shafts) {
                if (mask.minX() < left - gap * .22f) continue;
                for (int right : shafts) {
                    float minimum = Math.abs(mask.centerX() - right) < gap * .36f ? 1.60f : 1.95f;
                    if (right - left < gap * minimum || right - left > gap * 5.8f
                            || mask.maxX() > right + gap * .33f) continue;
                    if (--trials < 0) return aliases;
                    if (finiteTrebleBeamOwns(gray, raw, width, height, mask, members, left, right, gap)) {
                        owned = true;
                        break;
                    }
                }
                if (owned) break;
            }
            if (owned) aliases.add(mask);
        }
        return aliases;
    }

    private static boolean trebleBeamBorrowsOnly(int[] stem, List<Integer> shafts, float gap) {
        if (stem == null) return true;
        return shafts.stream().anyMatch(x -> Math.abs(x - stem[0]) <= gap * .23f);
    }

    private static int pairedUpperBeamShaft(byte[] prepared, byte[] original, int width, int height,
            Component note, float railY, float gap) {
        int top = Math.round(railY + gap * .48f), bottom = Math.round(note.centerY() - gap * .60f);
        int start = Math.round(note.centerX() + gap * .25f), end = Math.round(note.centerX() + gap * .78f);
        int flank = Math.round(gap * .28f);
        if (top < 0 || bottom >= height || start - flank < 0 || end + flank >= width
                || bottom - top < gap) return -1;
        int best = 0, result = -1;
        for (int x = start; x <= end; x++) {
            int support = 0, miss = 0;
            for (int y = top; y <= bottom; y++) {
                int at = y * width + x;
                if (thinUpperShaftInk(prepared, at, flank) && thinUpperShaftInk(original, at, flank)) {
                    support++;
                    miss = 0;
                } else if (++miss > gap * .74f) break;
            }
            if (miss <= gap * .74f && support > best && support >= (bottom - top + 1) * .72f) {
                best = support;
                result = x;
            }
        }
        return result;
    }

    private static boolean thinUpperShaftInk(byte[] ink, int at, int flank) {
        int core = Math.min(ink[at] & 255, Math.min(ink[at - 1] & 255, ink[at + 1] & 255));
        return core < 214 && ((ink[at - flank] & 255) + (ink[at + flank] & 255)) / 2 - core >= 12;
    }

    private static boolean finiteTrebleBeamOwns(byte[] prepared, byte[] original, int width, int height,
            Component mask, int[] members, int left, int right, float gap) {
        int first = left + Math.round(gap * .16f), last = right - Math.round(gap * .16f);
        int core = Math.max(2, Math.round(gap * .14f));
        if (first < 0 || last >= width || mask.centerY() < gap * 1.5f
                || mask.centerY() + gap * 1.5f >= height) return false;
        for (float slope : SOLID_BEAM_SLOPES) {
            for (int shift = -3; shift <= 3; shift++) {
                float center = mask.centerY() + shift;
                int covered = 0, missing = 0;
                for (int x = first; x <= last; x++) {
                    int y = Math.round(center + slope * (x - mask.centerX()));
                    int at = y * width + x;
                    if ((prepared[at - core * width] & 255) < 166 && (prepared[at + core * width] & 255) < 166
                            && (original[at - core * width] & 255) < 166
                            && (original[at + core * width] & 255) < 166) {
                        covered++;
                        missing = 0;
                    } else if (++missing > gap * .39f) break;
                }
                if (missing > gap * .39f || covered < (last - first + 1) * .93f) continue;
                int inside = 0;
                for (int pixel : members) {
                    int x = pixel % width, y = pixel / width;
                    if (Math.abs(y - center - slope * (x - mask.centerX())) <= gap * .54f) inside++;
                }
                if (inside >= members.length * .96f) return true;
            }
        }
        return false;
    }

    private static final float[] SOLID_BEAM_SLOPES = {0, -.06f, .06f, -.12f, .12f, -.18f, .18f};

    static List<Component> rejectBeamBodyMasks(byte[] labels, byte[] gray, byte[] annotationGray,
            int width, int height, List<Component> heads, List<Staff> staffs, List<Component> rejectedBeamHeads) {
        rejectedBeamHeads.addAll(RailJunctionHeads.thickGrandStaffRailHeads(
                labels, gray, annotationGray, width, height, heads, staffs));
        var verifiedRails = new ArrayList<Component>();
        rejectedBeamHeads.addAll(solidBeamBodyAliases(
                gray, annotationGray, width, height, heads, staffs, rejectedBeamHeads, verifiedRails));
        rejectedBeamHeads.addAll(terminalTrebleBeamBodyAliases(
                labels, gray, annotationGray, width, height, heads, staffs, rejectedBeamHeads));
        return verifiedRails;
    }

    /** A dense beam can contain note-sized semantic islands without containing a notehead. */
    private static List<Component> solidBeamBodyAliases(
            byte[] gray, byte[] raw, int width, int height, List<Component> heads,
            List<Staff> staffs, List<Component> rejected, List<Component> verifiedRails) {
        if (gray == null || raw == null || gray.length != raw.length) return List.of();
        var known = new java.util.HashSet<>(rejected);
        var aliases = new ArrayList<Component>();
        var columns = new java.util.TreeMap<Integer, List<Component>>();
        for (Component item : heads) if (!known.contains(item))
            columns.computeIfAbsent(Math.round(item.centerX()), k -> new ArrayList<>()).add(item);
        for (Component head : heads) {
            if (known.contains(head)) continue;
            Staff staff = nearestHeadStaff(staffs, head.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            if (broadBeamMask(gray, raw, width, height, head, staff, columns, verifiedRails)) {
                aliases.add(head);
                continue;
            }
            if (gap >= 10 && head.maxX() - head.minX() >= .65f * gap
                    && head.maxX() - head.minX() <= 1.25f * gap && head.area() >= .3f * gap * gap) {
                for (var bucket : columns.subMap(Math.round(head.centerX() - .15f * gap), true,
                        Math.round(head.centerX() + .15f * gap), true).values()) for (var lower : bucket) {
                    if (Math.abs(lower.centerX() - head.centerX()) > .15f * gap
                            || Math.abs(lower.centerY() - head.centerY() - gap) > .26f * gap
                            || lower.area() < .28f * gap * gap) continue;
                    for (var owners : columns.subMap(Math.round(head.centerX() + .74f * gap), true,
                            Math.round(head.centerX() + 1.26f * gap), true).values()) for (var owner : owners) {
                        if (ContinuousBeamInk.hooks(gray, width, height, head.centerX(), head.centerY(),
                                gap, lower.centerX(), lower.centerY(), owner.centerX(), owner.centerY())) {
                            aliases.add(head);
                            aliases.add(lower);                            break;
                        }
                    }
                }
            }
            if (gap < 10 || head.area() > gap * gap * .76f
                    || head.maxX() - head.minX() + 1 > gap * 1.25f
                    || head.maxY() - head.minY() + 1 > gap * .80f) continue;
            if (solidBeamBodyOwns(gray, raw, width, height,
                    head.minX(), head.maxX(), head.minY(), head.maxY(), head.centerX(), head.centerY(), gap)
                    && attachedRawStem(gray, width, height, head, gap) == null
                    && (raw == gray || attachedRawStem(raw, width, height, head, gap) == null)) aliases.add(head);
        }
        return aliases;
    }

    // A merged mask may be wider than a normal oval and even borrow the
    // downstroke of an up-stemmed note. Require three independently printed
    // shafts before treating the entire island as part of their beam.
    private static boolean broadBeamMask(byte[] gray, byte[] raw, int w, int h, Component mark, Staff staff,
            java.util.NavigableMap<Integer, List<Component>> columns, List<Component> verifiedRails) {
        float g = staff.pitchGap;
        if (staff.count != 1 || raw == null || raw == gray || !(g >= 10 && g <= 26)
                || mark.maxX() - mark.minX() + 1 < 1.75f * g || mark.maxX() - mark.minX() + 1 > 3f * g
                || mark.maxY() - mark.minY() + 1 > 2 * g || mark.area() < 1.2f * g * g) return false;
        int[][] shafts = new int[3][];
        int[][] down = null;
        for (var bucket : columns.subMap(Math.round(mark.centerX() - 5*g), true,
                Math.round(mark.centerX() + 4*g), true).values()) {
            for (var note : bucket) {
                float rise = (note.centerY() - mark.centerY()) / g;
                if (Math.abs(rise) < 2 || Math.abs(rise) > 5.2f || note.area() < .65f * g*g
                        || note.maxX() - note.minX() + 1 > 1.65f*g) continue;
                int[] a = attachedRawStem(gray, w, h, note, g);
                if (rise < 0) {
                    // Thick rails can stop the two shaft traces on different edges.
                    if (a == null || a[2] != 1) continue;
                    int[] source = attachedRawStem(raw, w, h, note, g);
                    if (!ContinuousBeamInk.descendingPair(a, source, note.centerX(), mark.centerY(), g))
                        continue;
                    if (down == null) down = new int[3][];
                    keepNearestShaft(down, a, mark.centerX(), g);
                    continue;
                }
                if (a == null || a[2] != -1 || a[0] < note.centerX() + .25f * g
                        || a[1] > mark.centerY() || a[1] < mark.centerY() - 1.5f * g) continue;
                int[] b = attachedRawStem(raw, w, h, note, g);
                if (b == null || b[2] != -1 || Math.abs(a[0] - b[0]) > .2f*g
                        || Math.abs(a[1] - b[1]) > .6f*g) continue;
                keepNearestShaft(shafts, a, mark.centerX(), g);
            }
        }
        if (broadSpan(gray, raw, w, h, mark, g, shafts)) return true;
        if (down == null || !broadSpan(gray, raw, w, h, mark, g, down)) return false;
        // Reject the attack but retain the connected ink used to count its owner's beams.
        verifiedRails.add(mark);
        return true;
    }

    private static void keepNearestShaft(int[][] shafts, int[] a, float x, float g) {
        float dx = a[0] - x;
        int side = dx < -g ? 0 : dx > g ? 2 : 1;
        if (shafts[side] == null || Math.abs(dx) < Math.abs(shafts[side][0] - x))
            shafts[side] = a;
    }

    private static boolean broadSpan(byte[] gray, byte[] raw, int w, int h, Component mark,
            float g, int[][] shafts) {
        if (shafts[0] == null || shafts[1] == null || shafts[2] == null) return false;
        return ContinuousBeamInk.spansThree(gray, raw, w, h, mark.centerX(), mark.centerY(), g,
                shafts[0], shafts[1], shafts[2]);
    }

    static boolean solidBeamBodyOwns(byte[] gray, byte[] raw, int width, int height,
            int left, int right, int top, int bottom, float centerX, float centerY, float gap) {
        int reach = Math.round(gap * 1.12f), cap = Math.round(gap);
        int middle = Math.round(centerY);
        int from = left - reach, to = right + reach;
        int slopeMargin = Math.round((reach + right - left) * .18f) + 1;
        if (from < 0 || to >= width || middle - cap - slopeMargin < 0
                || middle + cap + slopeMargin >= height) return false;
        BeamBodyInk nominal = new BeamBodyInk(gray, raw, width, 165, 165);
        BeamBodyInk contrast = null;
        for (float slope : SOLID_BEAM_SLOPES) {
            if (contrast == null) {
                if (!continuousBeamBodyRow(nominal, from, left, right, to, centerX, middle, slope))
                    continue;
                // The edge of the rail search can still land inside another stacked beam.
                // Sample farther out for paper without widening the rail ownership proof.
                int paperReach = cap + slopeMargin + Math.round(gap * .4f);
                int above = Math.max(0, middle - paperReach);
                int below = Math.min(height - 1, middle + paperReach);
                int grayLimit = beamBodyInkLimit(gray, width, height, from, above, to, below);
                int rawLimit = raw == gray ? grayLimit
                        : beamBodyInkLimit(raw, width, height, from, above, to, below);
                contrast = new BeamBodyInk(gray, raw, width, grayLimit, rawLimit);
            }
            if (!continuousBeamBodyRow(contrast, from, left, right, to, centerX, middle, slope))
                continue;
            int first = middle, last = middle;
            while (first > middle - cap && continuousBeamBodyRow(
                    contrast, from, left, right, to, centerX, first - 1, slope)) first--;
            while (last < middle + cap && continuousBeamBodyRow(
                    contrast, from, left, right, to, centerX, last + 1, slope)) last++;
            if (last - first + 1 < gap * .65f) continue;
            int ink = 0, owned = 0;
            for (int x = left; x <= right; x++) {
                int offset = Math.round((x - centerX) * slope);
                for (int y = top; y <= bottom; y++) {
                    if (!contrast.dark(x, y)) continue;
                    ink++;
                    if (y - offset >= first - 1 && y - offset <= last + 1) owned++;
                }
            }
            if (ink >= (right - left + 1) * (bottom - top + 1) * .45f
                    && owned >= ink * .95f) return true;
        }
        return false;
    }

    /** Blank shaded paper must stay above the ink limit even without a reliable dark histogram bin. */
    private static int beamBodyInkLimit(byte[] gray, int width, int height,
            int left, int top, int right, int bottom) {
        int lightest = 0;
        int stride = Math.max(1, (right - left) / 8), inset = Math.max(2, (bottom - top) / 12);
        for (int x = left; x <= right; x += stride)
            for (int offset = 0; offset <= inset; offset += inset)
                lightest = Math.max(lightest, Math.max(gray[(top + offset) * width + x] & 255,
                        gray[(bottom - offset) * width + x] & 255));
        int limit = ShadedInkWindow.limit(gray, width, height, left, top, right, bottom, 165);
        return Math.min(limit, Math.max(0, lightest - 20));
    }

    private static boolean continuousBeamBodyRow(BeamBodyInk ink,
            int from, int left, int right, int to, float centerX, int row, float slope) {
        return continuousBeamBodySegment(ink, from, left - 1, centerX, row, slope)
                && continuousBeamBodySegment(ink, right + 1, to, centerX, row, slope)
                && continuousBeamBodySegment(ink, left, right, centerX, row, slope);
    }

    static boolean continuousBeamBodySegment(BeamBodyInk ink,
            int from, int to, float centerX, int row, float slope) {
        int allowedGaps = (to - from + 1) / 8;
        for (int x = from; x <= to; x++) {
            int y = row + Math.round((x - centerX) * slope);
            if (!ink.dark(x, y) && --allowedGaps < 0) return false;
        }
        return true;
    }
}
