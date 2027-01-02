// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.LedgerLineEvidence.printedLedgerLine;
import static io.github.luckolite.interpreter.PrintedStaffDiscovery.staffRuleAt;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;
import static io.github.luckolite.interpreter.UpperLedgerChains.attachedDyadLedgerWing;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;

final class RegionalPitchFrames {
    private RegionalPitchFrames() {}

    // Distinguish a first ledger through the oval from one just below it.
    // Recheck the final paired pitch, including heads admitted by paths
    // that bypass the initial staff-ledger estimate. Require both images
    // to show the same short ledgers followed by a continuous staff rule.
    static int pairedLedgerStep(byte[] labels, byte[] gray, byte[] raw, int w, int h, int x, int y,
            float gap, int step, int staffIndex, int accidental) {
        if (gray == raw || !sameRaster(gray, raw)
                || step != 12 && step != 13 && !(step == 15 && staffIndex == 0)) return step;
        boolean flat = staffIndex == 1 && step == 13 && accidental == ScoreNoteEvent.ACCIDENTAL_FLAT;
        if (step == 13 && staffIndex == 0 && StaffHeadAssignment.stackedUpperLedger(labels,gray,raw,w,h,x,y,gap)) return 12;
        boolean nominal = StaffHeadAssignment.spreadUpperLedgers(gray, w, h, x, y, gap, step, flat);
        if (!nominal && step != 15) return step;
        if (nominal && StaffHeadAssignment.spreadUpperLedgers(raw, w, h, x, y, gap, step, flat)) return step - 1;
        // A thick edge on the unprocessed image can encroach on a space.
        // Retain the nominal prepared proof for spaces. For the third ledger,
        // count all three short rails and the staff in both images at one scale.
        float inner = .92f * gap;
        if ((step == 12 || step == 15) && StaffHeadAssignment.spreadUpperLedgers(gray, w, h, x, y, inner, step)
                && StaffHeadAssignment.spreadUpperLedgers(raw, w, h, x, y, inner, step)) return step - 1;
        return step;
    }

    /** Retain a closing ledger pitch when the curled row has dropped below the tracked phase. */
    private static float[] displacedClosingLedgerPhase(
            byte[] gray, byte[] source, int width, int height, Component head, float closingX,
            float[] nominal) {
        if (gray == source || !sameRaster(gray, source)) return null;
        float gap = nominal[1], distance = closingX - head.centerX();
        int priorStep = Math.round((nominal[0] - head.centerY()) * 2 / gap);
        if (gap < 10 || gap > 26 || distance < gap * 1.8f || distance > gap * 6.7f)
            return null;
        if (priorStep == 12)
            return closingSecondLedgerSpacePhase(gray, source, width, height, head, nominal);
        if (priorStep < 7 || priorStep > 9) return null;
        float hint = nominal[0] + gap * 1.6f;
        var prepared = PrintedDirectionStaff.printedRules(gray, width, height, head.centerX(), hint, gap);
        var original = PrintedDirectionStaff.printedRules(source, width, height, head.centerX(), hint, gap);
        if (prepared == null || original == null
                || prepared[0] - nominal[0] < gap * 1.3f || prepared[0] - nominal[0] > gap * 2.25f
                || Math.abs(prepared[0] - original[0]) > gap * .14f
                || Math.abs(prepared[1] - original[1]) > gap * .08f) return null;
        float phase = (prepared[0] - head.centerY()) * 2 / prepared[1];
        int step = Math.round(phase);
        if (step < 11 || step > 13 || Math.abs(phase - step) > .28f
                || Math.abs((original[0] - head.centerY()) * 2 / original[1] - step) > .28f
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(source, width, height, head.centerX(), head.centerY(), gap))
            return null;
        int[] stem = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap, 2, 170);
        int[] rawStem = StemAttachmentEvidence.attachedRawStem(source, width, height, head, gap, 2, 170);
        if (!OpposedBeamEvidence.matchingDownshaft(stem, rawStem, gap) || stem[2] != 1 || rawStem[2] != 1
                || stem[1] < prepared[0] - prepared[1] * 2.7f
                || rawStem[1] < original[0] - original[1] * 2.7f) return null;
        for (int line = 5; line <= step / 2; line++) {
            float preparedY = prepared[0] - line * prepared[1];
            float originalY = original[0] - line * original[1];
            // The one ledger below the first space can meet nearby accidental ink on one flank.
            float p = step == 11 ? RemoteLedgerEvidence.ledgerLineWithSingleWing(gray, width, height, head, preparedY, prepared[1])
                    : printedLedgerLine(gray, width, height, head, preparedY, prepared[1], true);
            float q = step == 11 ? RemoteLedgerEvidence.ledgerLineWithSingleWing(source, width, height, head, originalY, original[1])
                    : printedLedgerLine(source, width, height, head, originalY, original[1], true);
            if (!Float.isFinite(p) || !Float.isFinite(q) || Math.abs(p - q) > gap * .15f)
                return null;
        }
        return prepared;
    }

    /** A small closing-phase shift can put a space head on the second ledger. */
    private static float[] closingSecondLedgerSpacePhase(
            byte[] gray, byte[] source, int width, int height, Component head, float[] nominal) {
        float gap = nominal[1];
        float[] prepared = PrintedDirectionStaff.printedRules(gray, width, height, head.centerX(), nominal[0], gap);
        if (prepared == null || prepared[0] - nominal[0] < gap * .22f
                || prepared[0] - nominal[0] > gap * .65f
                || Math.abs((prepared[0] - head.centerY()) * 2 / prepared[1] - 13) > .24f)
            return null;
        float[] original = PrintedDirectionStaff.printedRules(source, width, height, head.centerX(), nominal[0], gap);
        if (original == null || Math.abs(prepared[0] - original[0]) > gap * .12f
                || Math.abs(prepared[1] - original[1]) > gap * .065f
                || Math.abs((original[0] - head.centerY()) * 2 / original[1] - 13) > .24f)
            return null;
        var preparedRows = PrintedPitchSteps.closingSecondLedgerSpaceRows(gray, width, height, head, prepared);
        var originalRows = PrintedPitchSteps.closingSecondLedgerSpaceRows(source, width, height, head, original);
        if (preparedRows == null || originalRows == null || Math.abs(preparedRows[0] - originalRows[0]) > gap * .14f
                || Math.abs(preparedRows[1] - originalRows[1]) > gap * .14f)
            return null;
        var preparedStem = OpposedBeamEvidence.slightlyInclinedDownshaft(gray, width, height, head, gap);
        var originalStem = OpposedBeamEvidence.slightlyInclinedDownshaft(source, width, height, head, gap);
        return OpposedBeamEvidence.matchingDownshaft(preparedStem, originalStem, gap)
                        && preparedStem[1] >= prepared[0] - prepared[1] * 2.7f
                        && originalStem[1] >= original[0] - original[1] * 2.7f
                ? prepared : null;
    }

    /** A staff can be tracked one rule off where the closing beam overlaps its lower rules. */
    /** In a curled ending the physical staff can sit below a prematurely flattened track. */
    private static float[] displacedClosingInnerPhase(
            byte[] gray, byte[] source, int width, int height, Component head, float closingX, float[] nominal) {
        if (gray == source || !sameRaster(gray, source)) return null;
        float gap = nominal[1], distance = closingX - head.centerX();
        int prior = Math.round((nominal[0] - head.centerY()) * 2 / gap);
        if (gap < 10 || gap > 26 || distance < gap * 1.4f || distance > gap * 7.7f
                || prior < -3 || prior >= 0) return null;
        int[] preparedStem = attachedRawStem(gray, width, height, head, gap);
        int[] originalStem = attachedRawStem(source, width, height, head, gap);
        if (!FadedBeamEvidence.sameUpstem(preparedStem, originalStem, gap)
                || Math.abs(preparedStem[0] - head.maxX()) > gap * .26f
                || head.centerY() - preparedStem[1] < gap * 2.2f
                || head.centerY() - preparedStem[1] > gap * 4.0f) return null;
        float hint = nominal[0] + gap * 1.55f;
        var prepared = PrintedDirectionStaff.printedRules(gray, width, height, head.centerX(), hint, gap);
        if (prepared == null)
            prepared = ClosedStaffBarPhase.resolve(gray, width, height, head.centerX(),
                    head.centerY(), head.minX(), head.maxX(), hint, gap);
        if (prepared == null || prepared[0] - nominal[0] < gap * 1.18f
                || prepared[0] - nominal[0] > gap * 2.1f) return null;
        var original = PrintedDirectionStaff.printedRules(source, width, height, head.centerX(), hint, gap);
        if (original == null)
            original = ClosedStaffBarPhase.resolve(source, width, height, head.centerX(),
                    head.centerY(), head.minX(), head.maxX(), hint, gap);
        if (original == null || Math.abs(original[0] - prepared[0]) > gap * .14f
                || Math.abs(original[1] - prepared[1]) > gap * .065f) return null;
        float phase = (prepared[0] - head.centerY()) * 2 / prepared[1];
        int step = Math.round(phase);
        if (step < 0 || step > 4 || Math.abs(step - phase) > .30f
                || Math.abs(step - (original[0] - head.centerY()) * 2 / original[1]) > .30f) return null;
        return prepared;
    }

    private static float[] verifiedRefitPitch(Staff staff,float x,int width) {
        if(staff.registeredPitch==null)return null;
        var proved=staff.registeredPitch.at(x);
        if(proved==null)return null;
        float candidate=staff.pitchTrack==null
                ? staff.pitchBottom+staff.pitchSlope*(x-width*.5f) : staff.pitchTrack.at(x)[0];
        return Math.abs(candidate-proved[0])>=proved[1]*1.5f?proved:null;
    }

    // A partial staff detection may compress five rules into the height of four.
    // Use the physical grid only as a hint when both mappings are unambiguous.
    static SelectedMeasureOrigins.PhysicalMember compressedOrigin(Staff staff, List<Staff> staffs,
            List<List<SelectedMeasureOrigins.PhysicalMember>> systems, int width) {
        if (staff.count != 1 || staff.clipped != null) return null;
        SelectedMeasureOrigins.PhysicalMember result = null;
        for (var system : systems) {
            if (system.size() != 1) continue;
            var frame = system.get(0);
            if (frame.gap < 9 || frame.gap > 26 || frame.resolvedRegions.isEmpty()
                    || staff.pitchGap >= .80f * frame.gap || staff.pitchGap < .62f * frame.gap) continue;
            int x = (frame.left + frame.right) / 2;
            var rows = frame.physicalRows(x, width);
            if (rows == null || Math.abs(rows[4] - staffRuleAt(staff, 4, x, width)) > frame.gap) continue;
            if (result != null) return null;
            for (var other : staffs) {
                if (other != staff && Math.abs(rows[4] - staffRuleAt(other, 4, x, width)) <= frame.gap)
                    return null;
            }
            result = frame;
        }
        return result;
    }

    private static float[] compressedStaffPitch(Staff staff, Component head, byte[] prepared, byte[] raw,
            int width, int height, float[] rows) {
        var frame = staff.regionalPitchFrame.physical;
        var fit = StaffLocalRules.confirmedCurvedPhase(prepared, raw, width, height, head.centerX(), head.centerY(),
                head.minX(), head.maxX(), rows[4], frame.gap, frame.slope);
        if (fit == null) {
            var ledger = StaffLocalRules.bracketLedger(prepared, raw, width, height, head.centerX(),
                    head.centerY(), rows[4], frame.gap, frame.slope);
            if (ledger == null || !provedMeasuredLedgerStep(raw, prepared, width, height,
                    head, ledger.bottom(), ledger.gap(), -2)) return null;
            return new float[]{ledger.bottom(), ledger.gap()};
        }
        if (!Float.isFinite(fit.slope()) || Math.abs(fit.bottom() - rows[4]) > .45f * frame.gap
                || Math.abs(fit.gap() - frame.gap) > .10f * frame.gap) return null;
        int step = Math.round(2 * (fit.bottom() - head.centerY()) / fit.gap());
        // A compressed frame can predict the right step but shrink the accidental beside it.
        // Retain the measured scale even when the pitch itself does not move.
        if (step < -2 || step > 8
                || !provedMeasuredLedgerStep(raw, prepared, width, height, head, fit.bottom(), fit.gap(), step)) return null;
        return new float[]{fit.bottom(), fit.gap()};
    }

    // Without a complete page roster the symbol reader rebuilds regional
    // tracks. Retain the selected two-plane curve only for its unique seed.
    static void bindBowedOpening(List<Staff> staffs, List<SelectedMeasureOrigins.PhysicalMember> tracks) {
        for (var frame : tracks) {
            if (!(frame.owner instanceof OmrMeasurePostProcessor.StaffRun row) || !row.bowedOpening()
                    || row.track() == null || !row.track().verifiedAt(row.left())) continue;
            Staff match = null;
            for (var staff : staffs) {
                if (staff.count != 1 || staff.pitchTrack == null || staff.pitchTrack.verified()
                        || staff.top != row.top() || staff.bottom != row.bottom()
                        || staff.pitchGap != row.gap() || staff.pitchSlope != row.slope()) continue;
                if (match != null) {
                    match = null;
                    break;
                }
                match = staff;
            }
            if (match != null) match.pitchTrack = row.track();
        }
    }

    static void bindRegionalPitchFrames(List<Staff> staffs,
            List<List<SelectedMeasureOrigins.PhysicalMember>> systems, int width, byte[] raw, byte[] prepared) {
        if (!sameRaster(raw, prepared) || raw == prepared) return;
        var assigned = new IdentityHashMap<Staff, SelectedMeasureOrigins.PhysicalMember>();
        var ambiguous = java.util.Collections.newSetFromMap(new IdentityHashMap<Staff, Boolean>());
        for (var system : systems) {
            if (system.size() != 1) continue;
            var frame = system.get(0);
            if (frame.gap < 9 || frame.gap > 26 || frame.rows == null || frame.rows.length != 5
                    || frame.resolvedRegions.isEmpty()) continue;
            int x = (frame.left + frame.right) / 2;
            var rows = frame.physicalRows(x, width);
            if (rows == null) continue;
            float center = (rows[0] + rows[4]) / 2;
            var choices = staffs.stream().filter(staff -> staff.count == 1 && staff.clipped == null
                    && Math.abs(staff.pitchGap - frame.gap) <= frame.gap * .20f
                    && Math.abs(center - (staffRuleAt(staff, 0, x, width) + staffRuleAt(staff, 4, x, width)) / 2)
                            <= frame.gap * 1.85f).toList();
            if (choices.size() != 1) continue;
            if (assigned.putIfAbsent(choices.get(0), frame) != null) ambiguous.add(choices.get(0));
        }
        for (var staff : staffs) {
            if (assigned.containsKey(staff)) continue;
            var candidate = compressedOrigin(staff, staffs, systems, width);
            if (candidate != null && !assigned.containsValue(candidate)) assigned.put(staff, candidate);
        }
        var budget = new RegionalPitchBudget();
        assigned.forEach((staff, frame) -> {
            if (!ambiguous.contains(staff)) staff.regionalPitchFrame = new RegionalPitchFrame(frame, budget);
        });
    }

    private static float[] regionalPhysicalPitch(Staff staff, Component head, byte[] prepared, byte[] raw,
            int width, int height, MeasureRegion measure, float[] nominal) {
        var region = staff.regionalPitchFrame;
        if (region == null || !region.physical.resolvedRegions.containsKey(measure)
                || staff.pitchTrack != null && staff.pitchTrack.verifiedAt(head.centerX())) return null;
        var frame = region.physical;
        var seed = frame.physicalRows(Math.round(head.centerX()), width);
        boolean compressed = staff.pitchGap < frame.gap * .80f && nominal[1] <= frame.gap * .80f;
        if (seed == null || !compressed && Math.abs(seed[4] - nominal[0]) < frame.gap * .68f) return null;
        if (compressed) {
            if (head.area() < frame.gap * frame.gap * .23f) return null;
            var fit = compressedStaffPitch(staff, head, prepared, raw, width, height, seed);
            if (fit != null) return fit;
        }
        int stride = Math.round(frame.gap * 1.50f);
        int base = frame.left + Math.floorDiv(Math.round(head.centerX()) - frame.left, stride) * stride;
        var samples = new ArrayList<RegionalRail>();
        for (int x = base - 4 * stride; x <= base + 4 * stride; x += stride) {
            var found = region.samples.get(x);
            if (found == null) {
                if (!region.budget.claim(region.samples.size())) continue;
                found = regionalRails(frame, raw, prepared, width, height, x);
                region.samples.put(x, found);
            }
            samples.addAll(found);
        }
        float[] selected = null;
        float shortest = Float.POSITIVE_INFINITY;
        for (var a : samples) for (var b : samples) {
            float span = b.x() - a.x();
            if (a.x() > head.centerX() || b.x() < head.centerX() || !compatibleRegionalRails(a, b)) continue;
            boolean supportedByNeighbors = false;
            for (var before : samples) {
                if (!compatibleRegionalRails(before, a)) continue;
                if (samples.stream().anyMatch(after -> compatibleRegionalRails(b, after))) {
                    supportedByNeighbors = true;
                    break;
                }
            }
            if (!supportedByNeighbors) continue;
            float delta = (head.centerX() - a.x()) / span;
            float floor = a.floor() + delta * (b.floor() - a.floor());
            float gap = a.gap() + delta * (b.gap() - a.gap());
            float fractional = (floor - head.centerY()) * 2 / gap;
            if (selected != null && Math.abs(fractional - selected[2]) > .40f) return null;
            if (span < shortest) {
                selected = new float[]{floor, gap, fractional};
                shortest = span;
            }
        }
        if (selected == null)
            selected = supportedRegionalAnchor(samples, head.centerX(), head.centerY());
        if (selected == null && !compressed && samples.size() >= 3
                && Math.abs(seed[4]-nominal[0]) >= 1.5f*frame.gap
                && head.area() >= .30f*frame.gap*frame.gap
                && edgeOfRegionalRun(samples, head.centerX(), frame.gap)
                && StaffLocalRules.bracketedFrame(prepared, raw, width, height,
                        head.centerX(), seed[4], frame.gap, frame.slope)) {
            selected = new float[]{seed[4], frame.gap, 2*(seed[4]-head.centerY())/frame.gap};
        }
        if (selected == null && !compressed && samples.size() <= 2
                && head.minY() <= measure.bottom() * height && head.maxY() >= measure.top() * height
                && head.area() >= frame.gap * frame.gap * .23f && region.budget.sparseProbes > 0) {
            region.budget.sparseProbes--;
            // A curved staff can clip the center of a boundary head. Only
            // independent fits on both sides can move such a head inward.
            if (head.centerY() < measure.top() * height || head.centerY() > measure.bottom() * height)
                return StaffLocalRules.flankPitch(prepared, raw, width, height, head.centerX(), head.centerY(),
                        nominal[0], nominal[1]);
            return StaffLocalRules.sparseCurvedPitch(prepared, raw, width, height, head.centerX(), head.centerY(),
                    head.minX(), head.maxX(), nominal[0], nominal[1]);
        }
        if (selected == null) return null;
        if (compressed && (Math.abs(selected[0] - seed[4]) > frame.gap * .45f
                || Math.abs(selected[1] - frame.gap) > frame.gap * .10f)) return null;
        int step = Math.round(selected[2]);
        int before = Math.round((nominal[0] - head.centerY()) * 2 / nominal[1]);
        // The space below the first ledger uses the same one-ledger proof as the line.
        if (step < -3 || step > 8 || Math.abs(step - selected[2]) > .30f || !compressed && Math.abs(step - before) < 2
                || !provedMeasuredLedgerStep(raw, prepared, width, height, head, selected[0], selected[1], step))
            return null;
        if (!compressed) frame.rememberNotePhase(head.centerX(), head.centerY(), selected[0], selected[1]);
        return new float[]{selected[0], selected[1]};
    }

    // A dense chord can terminate the run of sampled lines immediately before
    // the heads. Require a consistent run up to this column on just one side.
    private static boolean edgeOfRegionalRun(List<RegionalRail> samples, float x, float gap) {
        var first = samples.get(0);
        var last = samples.get(samples.size()-1);
        if (!(x > last.x() && x-last.x() < gap || x < first.x() && first.x()-x < gap))
            return false;
        for (int i=1; i<samples.size(); i++)
            if (!compatibleRegionalRails(samples.get(i-1), samples.get(i))) return false;
        return true;
    }

    private static float[] supportedRegionalAnchor(List<RegionalRail> samples, float x, float y) {
        float[] selected = null;
        for (var center : samples) {
            if (Math.abs(center.x() - x) > center.gap() * .22f) continue;
            for (var before : samples) for (var after : samples) {
                if (!compatibleRegionalRails(before, center) || !compatibleRegionalRails(center, after)) continue;
                boolean fourth = samples.stream().anyMatch(q ->
                        compatibleRegionalRails(q, before) || compatibleRegionalRails(after, q));
                if (!fourth) continue;
                float slope = (after.floor() - before.floor()) / (after.x() - before.x());
                float floor = center.floor() + (x - center.x()) * slope;
                float phase = (floor - y) * 2 / center.gap();
                if (selected != null && Math.abs(phase - selected[2]) > .40f) return null;
                selected = new float[]{floor, center.gap(), phase};
            }
        }
        return selected;
    }

    private static boolean compatibleRegionalRails(RegionalRail a, RegionalRail b) {
        float dx = b.x() - a.x();
        return dx >= .68f * a.gap() && dx <= 3.35f * a.gap()
                && Math.abs(a.gap() - b.gap()) <= .10f * a.gap()
                && Math.abs((a.floor() - a.nominal()) - (b.floor() - b.nominal())) <= .17f * dx + .15f * a.gap();
    }

    private static List<RegionalRail> regionalRails(SelectedMeasureOrigins.PhysicalMember frame,
            byte[] raw, byte[] prepared, int width, int height, int x) {
        var rows = frame.physicalRows(x, width);
        if (rows == null) return List.of();
        float gap = (rows[4] - rows[0]) / 4;
        var rails = new ArrayList<RegionalRail>();
        for (int offset = -3; offset <= 3; offset++) {
            var fit = OmrMeasurePostProcessor.samplePhysicalStaff(raw, prepared, width, height,
                    x, rows[4] + offset * gap * .65f, gap, frame.slope);
            if (fit != null && rails.stream().noneMatch(rail -> Math.abs(fit[0] - rail.floor()) <= gap * .22f
                    && Math.abs(fit[1] - rail.gap()) <= gap * .07f))
                rails.add(new RegionalRail(x, fit[0], fit[1], rows[4]));
        }
        return List.copyOf(rails);
    }

    // The page-wide fit may lose several rules on a curved pair. Anchor a
    // new local search to an independently located shaft, never to another staff.
    private static float[] pairedShaftPitch(Component head, byte[] prepared, byte[] raw,
            int width, int height, float[] nominal) {
        float gap = nominal[1], old = 2*(nominal[0]-head.centerY())/gap;
        if (old < 7 || old > 22 || gap < 10 || gap > 28 || raw == prepared
                || !sameRaster(prepared,raw) || head.maxX()-head.minX() < .86f*gap
                || head.maxX()-head.minX() > 1.85f*gap || head.area() < .40f*gap*gap) return null;
        int[] shaft = attachedRawStem(prepared,width,height,head,gap);
        if (shaft == null || shaft[2] != 1 || shaft[0] > head.centerX()-.25f*gap
                || shaft[0] < head.centerX()-gap || shaft[1]-head.centerY() < 3*gap
                || shaft[1]-head.centerY() > 5.8f*gap) return null;
        int[] other = attachedRawStem(raw,width,height,head,gap);
        if (other == null || other[2] != 1 || Math.abs(shaft[0]-other[0]) > .17f*gap
                || Math.abs(shaft[1]-other[1]) > .2f*gap) return null;
        var phase = StaffLocalRules.shaftPhase(prepared,raw,width,height,head.centerX(),head.centerY(),
                head.minX(),head.maxX(),nominal[0],gap,shaft[1]);
        if (phase == null) return null;
        int slot = Math.round(2*(phase.bottom()-head.centerY())/phase.gap());
        if (!provedMeasuredLedgerStep(raw,prepared,width,height,head,phase.bottom(),phase.gap(),slot))
            return null;
        return new float[]{phase.bottom(),phase.gap()};
    }

    static HeadFrames resolvedHeadFrames(Staff staff, Component head, byte[] labels, byte[] prepared, byte[] raw,
            int width, int height, MeasureRegion measure, float[] nominal, RecoveredStaffHead recovered,
            boolean unpitched, List<Component> heads) {
        if (recovered != null) return new HeadFrames(recovered.phase(), recovered.phase(), false);
        if (!unpitched && staff.index == 0 && staff.count <= 2 && staff.clipped == null
                && staff.ledgerStepOffset == 0 && Math.abs(staff.pitchSlope) >= .03f
                && staff.pitchTrack != null && !staff.pitchTrack.verifiedAt(head.centerX())
                && head.centerX() >= measure.left()*width && head.centerX() <= measure.right()*width
                && Math.abs(nominal[1] - staff.pitchGap) < .04f*staff.pitchGap
                && Math.abs(nominal[0] - (staff.pitchBottom + staff.pitchSlope*(head.centerX()-width*.5f))) < .04f*staff.pitchGap) {
            if (staff.inclinedMeasure != measure) {
                staff.inclinedMeasure = measure;
                staff.incline = StaffLocalRules.inclinedMeasure(prepared, raw, width, height,
                        staff.pitchBottom, staff.pitchGap, staff.pitchSlope, measure.left()*width, measure.right()*width);
            }
            var local = StaffLocalRules.inclinedHead(staff.incline, prepared, raw, width, height,
                    head.centerX(), head.centerY(), nominal[0], nominal[1]);
            if (local != null) return new HeadFrames(local, local, false);
        }
        if (!unpitched && staff.index > 0 && staff.index + 1 < staff.count
                && staff.pitchTrack != null && !staff.pitchTrack.verifiedAt(head.centerX())
                && staff.clipped == null && staff.ledgerStepOffset == 0
                && (head.centerX() < width / 3f || head.centerX() > width * 2f / 3)
                && head.area() >= .55f * staff.gap * staff.gap) {
            var local = StaffLocalRules.curvedInteriorEdge(prepared, raw, width, height, head.centerX(),
                    head.centerY(), head.minX(), head.maxX(), nominal[0], nominal[1], staff.pitchSlope);
            if (local != null) return new HeadFrames(local, local, false);
        }
        if (!unpitched && staff.count >= 3 && staff.index + 1 == staff.count
                && staff.clipped == null && staff.ledgerStepOffset == 0
                && head.centerX() < width / 3f && head.area() >= .4f * staff.gap * staff.gap) {
            var local = StaffLocalRules.recedingOpening(prepared, raw, width, height, head.centerX(),
                    head.centerY(), head.minX(), head.maxX(), nominal[0], staff.gap);
            if (local != null) return new HeadFrames(local, local, false);
        }
        if (!unpitched && staff.count > 1 && staff.index == 0 && staff.clipped == null
                && staff.ledgerStepOffset == 0 && head.centerX() > width * .65f
                && measure.right() * width - head.centerX() < 10 * staff.gap
                && head.area() >= .6f * staff.gap * staff.gap) {
            var local = StaffLocalRules.closingUpperTrack(prepared, raw, width, height,
                    head.centerX(), head.centerY(), head.minX(), head.maxX(), nominal[0], nominal[1], staff.pitchSlope);
            if (local != null) return new HeadFrames(local, local, false);
        }
        if (!unpitched && staff.count == 2 && staff.pitchSlope < -.025f
                && head.centerX() < staff.firstTrackedColumn && staff.producedRegions != null
                && staff.producedRegions.containsKey(measure) && head.area() >= .6f * staff.gap * staff.gap
                && head.centerX() - measure.left() * width < 14 * staff.gap
                && head.centerY() < nominal[0] - 2 * nominal[1]) {
            var local = StaffLocalRules.insetPhase(prepared, raw, width, height, head.centerX(), head.centerY(),
                    head.minX(), head.maxX(), nominal[0], nominal[1]);
            if (local != null) return new HeadFrames(local, local, false);
        }
        if (!unpitched && staff.count == 1 && !staff.printedPhase && staff.registeredPitch != null
                && staff.pitchTrack != null && !staff.pitchTrack.verifiedAt(head.centerX())
                && head.centerX() > width*.5f + 5*staff.pitchGap && staff.verifiedSuffix == null
                && staff.clipped == null && head.area() >= .25f * staff.pitchGap * staff.pitchGap) {
            if (staff.curl == null) staff.curl = new StaffLocalRules.Curl(prepared, raw, width, height,
                    staff.pitchBottom, staff.pitchGap, staff.pitchSlope);
            var local = staff.curl.approach(staff.registeredPitch, measure.right() * width,
                    head.centerX(), head.centerY(), nominal[0], nominal[1]);
            if (local != null) return new HeadFrames(local, local, false);
        }
        if (!unpitched && (staff.count == 1 || staff.count == 2) && !staff.printedPhase
                && staff.pitchTrack != null && !staff.pitchTrack.verifiedAt(head.centerX())
                && head.centerX() > width*.5f+5*staff.pitchGap && staff.registeredPitch == null
                && staff.verifiedSuffix == null && staff.clipped == null) {
            if (staff.curl == null) staff.curl = new StaffLocalRules.Curl(prepared, raw, width, height,
                    staff.pitchBottom, staff.pitchGap, staff.pitchSlope);
            var local = staff.curl.at(head.centerX(), head.centerY(), nominal[0], nominal[1]);
            if (local != null && head.area() >= .25f*local[1]*local[1]
                    && provedMeasuredLedgerStep(raw, prepared, width, height, head, local[0], local[1],
                            Math.round(2*(local[0]-head.centerY())/local[1])))
                return new HeadFrames(local, nominal, false);
            // A right-hand ledger can extend past the ordinary staff walk's pitch
            // range. Follow a sustained measured bend and count all inclined rules.
            if (staff.count == 2 && staff.index == 0 && staff.ledgerStepOffset == 0
                    && head.area() >= .50f * staff.pitchGap * staff.pitchGap
                    && head.area() <= 1.65f * staff.pitchGap * staff.pitchGap) {
                var fit = staff.curl.shifted(head.centerX(), nominal[0], nominal[1]);
                if (fit != null && fit[0] - nominal[0] > 1.4f * nominal[1]) {
                    int counted = staff.curl.upperLedgerStep(prepared, raw, width, height,
                            head.centerX(), head.centerY(), fit);
                    if (counted != 0) return new HeadFrames(fit, nominal, false, counted);
                }
            }

            // The ordinary walk can follow the broad edge of a beam instead
            // of the outer rule. Only revisit an unverified lower staff.
            if (staff.count == 2 && staff.index == 1 && staff.ledgerStepOffset == 0
                    && head.area() >= .45f * staff.pitchGap * staff.pitchGap
                    && head.maxX() - head.minX() >= .85f * staff.pitchGap
                    && head.maxX() - head.minX() <= 2.2f * staff.pitchGap
                    && head.maxY() - head.minY() >= .62f * staff.pitchGap
                    && head.maxY() - head.minY() <= 1.55f * staff.pitchGap) {
                if (staff.lowerCurl == null)
                    staff.lowerCurl = new StaffLocalRules.Curl(prepared, raw, width, height,
                            staff.pitchBottom, staff.pitchGap, staff.pitchSlope, .25f);
                var bend = staff.lowerCurl.lowerPitch(prepared, raw, width, height,
                        head.centerX(), head.centerY(), nominal[0], nominal[1]);
                if (bend != null)
                    return new HeadFrames(new float[]{bend.bottom(), bend.gap()}, nominal, false, bend.step());
            }
        }
        if (!unpitched && staff.count == 2) {
            var phase = pairedShaftPitch(head,prepared,raw,width,height,nominal);
            if (phase == null && staff.index == 0 && staff.ledgerStepOffset == 0
                    && head.centerY() < nominal[0] - 6.75f*nominal[1]) {
                var local = StaffHeadAssignment.unprojectedUpperRules(staff,head,prepared,raw,width,height,nominal[0]);
                if (local != null && Math.round(2*(local[0]-head.centerY())/local[1]) == 12
                        && pairedLedgerStep(labels,prepared,raw,width,height,Math.round(head.centerX()),
                                Math.round(head.centerY()),local[1],12,0,ScoreNoteEvent.ACCIDENTAL_FROM_KEY) == 11)
                    return new HeadFrames(local,local,false,11);
            }
            return new HeadFrames(phase,nominal,false);
        }
        if (unpitched || staff.count != 1) return new HeadFrames(null, nominal, false);
        var selected = selectedPhysicalPitch(staff, head, prepared, raw, width, height, measure, nominal);
        if (selected != null) return new HeadFrames(selected, selected, false);
        var lead = projectedLeadPitch(staff.provedContinuation, measure, head.centerX(), head.centerY(), nominal[0]);
        if (lead != null && provedMeasuredLedgerStep(raw, prepared, width, height, head, lead[0], lead[1],
                Math.round(2 * (lead[0] - head.centerY()) / lead[1]))) return new HeadFrames(lead, lead, false);
        var regional = regionalPhysicalPitch(staff, head, prepared, raw, width, height, measure, nominal);
        if (regional != null) return new HeadFrames(regional, nominal, false);
        var prefix = curvedPrefixPitch(staff.provedContinuation, measure, labels, prepared, raw, width, height,
                head.centerX(), head.centerY(), head.minX(), head.maxX(), nominal);
        if (prefix != null) return new HeadFrames(prefix, nominal, false);
        if (!staff.printedPhase && staff.clipped == null && staff.pitchTrack != null
                && !staff.pitchTrack.verifiedAt(head.centerX()) && staff.verifiedSuffix == null
                && head.area() >= .25f * staff.pitchGap * staff.pitchGap) {
            float mid = (measure.top() + measure.bottom()) * height * .5f;
            var fit = StaffLocalRules.displacedMeasurePhase(prepared, raw, width, height,
                    head.centerX(), head.centerY(), head.minX(), head.maxX(), mid, staff.pitchGap,
                    nominal[0], nominal[1]);
            if (fit != null && provedMeasuredLedgerStep(raw, prepared, width, height, head,
                    fit.bottom(), fit.gap(), Math.round(2 * (fit.bottom() - head.centerY()) / fit.gap()))) {
                return new HeadFrames(new float[]{fit.bottom(), fit.gap()}, nominal, false);
            }
            if (!unpitched && staff.count == 1) {
                if (staff.bendMeasure != measure) {
                    staff.bendMeasure = measure;
                    staff.bend = StaffLocalRules.Bend.confirmed(prepared, raw, width, height,
                            measure, staff.pitchGap, staff.pitchSlope);
                }
                if (staff.bend != null) {
                    var frame = staff.bend.pitch(head.centerX(), head.centerY());
                    if (frame != null) return new HeadFrames(new float[]{frame.bottom(), frame.gap()}, nominal, false);
                }
            }
        }
        var closing = displacedClosingInnerPhase(prepared, raw, width, height, head,
                measure.right() * width, nominal);
        if (closing == null) {
            var ledger = lowerHeadOnPrintedLedger(staff, head, heads, prepared, raw, width, height, measure, nominal);
            return new HeadFrames(ledger, nominal, false);
        }
        return new HeadFrames(closing, closing, true);
    }

    // A lower head on the first ledger can lose the physical grid used by the
    // head on the same shaft. Only a verified ledger and one owner may restore it.
    static float[] lowerHeadOnPrintedLedger(Staff staff, Component head, List<Component> heads,
            byte[] prepared, byte[] raw, int w, int h, MeasureRegion measure, float[] nominal) {
        var region = staff.regionalPitchFrame;
        if (region == null || !region.physical.resolvedRegions.containsKey(measure)
                || staff.pitchTrack != null && staff.pitchTrack.verifiedAt(head.centerX())
                || !sameRaster(prepared,raw) || prepared == raw) return null;
        var physical = region.physical;
        float g = physical.gap;
        int old = Math.round(2*(nominal[0]-head.centerY())/nominal[1]);
        if (old > 0) {
            var rows = physical.physicalRows(Math.round(head.centerX()),w);
            if (rows == null || head.centerY() - rows[4] < .75f*g || head.centerY() - rows[4] > 2*g
                    || head.area() < .55f*g*g || head.maxX()-head.minX() < .92f*g) return null;
            Component anchor = null;
            for (var other : heads) {
                if (other == head || Math.abs(other.centerX()-head.centerX()) > .32f*g
                        || Math.abs(other.centerY()-rows[4]+.5f*g) > .30f*g
                        || other.area() < .55f*g*g || other.maxX()-other.minX() < .92f*g) continue;
                if (anchor != null) return null;
                anchor = other;
            }
            if (anchor == null) return null;
            var phase = physical.notePhase(anchor.centerX(),anchor.centerY());
            if (phase == null && old >= 12 && staff.count == 1)
                phase = verifiedRefitPitch(staff,anchor.centerX(),w);
            if (phase == null) phase = regionalPhysicalPitch(staff,anchor,prepared,raw,w,h,measure,nominal);
            if (phase == null || Math.abs(phase[0]-rows[4]) > .24f*g) return null;
            var pair = anchoredLedgerPitch(anchor.centerX(),anchor.centerY(),head.centerX(),head.centerY(),phase[0],phase[1]);
            if (pair == null || !PrintedPitchSteps.slopedUpstem(raw,prepared,w,h,anchor.centerX(),anchor.centerY(),
                    head.centerX(),head.centerY(),phase[1],(anchor.centerX()-head.centerX())/(head.centerY()-anchor.centerY()))
                    || !provedMeasuredLedgerStep(raw,prepared,w,h,head,pair[0],pair[1],-2)) return null;
            return pair;
        }
        if ((old != -1 || nominal[1] < 1.08f*g) && (old > -5 || old < -10)) return null;
        var rows = physical.physicalRows(Math.round(head.centerX()),w);
        if (rows == null || Math.abs(head.centerY()-rows[4]-g) > .42f*g
                || head.area() < .55f*g*g || head.maxX()-head.minX() < .92f*g) return null;
        Component upper = null;
        for (var other : heads) {
            if (other == head || Math.abs(head.centerX()-other.centerX()) > .32f*g
                    || Math.abs(head.centerY()-other.centerY()-1.5f*g) > .21f*g
                    || other.area() < .55f*g*g || other.maxX()-other.minX() < .92f*g) continue;
            if (upper != null) return null;
            upper = other;
        }
        if (upper == null) return null;
        float floor = rows[4], gap = g;
        if (old < -1) {
            var selected = selectedPhysicalPitch(staff,upper,prepared,raw,w,h,measure,nominal);
            if (selected == null || Math.abs(selected[0]-floor) > .36f*g
                    || Math.abs(selected[1]-gap) > .10f*g) return null;
            floor = selected[0];
            gap = selected[1];
        }
        if (Math.abs(2*(floor-upper.centerY())/gap-1) > .30f
                || Math.abs(2*(floor-head.centerY())/gap+2) > .24f
                || !PrintedPitchSteps.slopedUpstem(raw,prepared,w,h,upper.centerX(),upper.centerY(),
                        head.centerX(),head.centerY(),gap,physical.slope)
                || !provedMeasuredLedgerStep(raw,prepared,w,h,head,floor,gap,-2)) return null;
        return new float[]{floor,gap};
    }

    // A curved page can displace the extrapolated grid back inside the staff.
    // Retain the measured spacing but center its bottom space on the proved upper head.
    static float[] anchoredLedgerPitch(float x, float y, float lowerX, float lowerY, float floor, float gap) {
        if (!(gap >= 7) || Math.abs(x-lowerX) > .30f*gap || Math.abs(2*(floor-y)/gap-1) > .30f) return null;
        float steps = 2*(lowerY-y)/gap;
        int distance = Math.round(steps);
        if ((distance != 3 && distance != 4) || Math.abs(distance-steps) > .36f) return null;
        return new float[]{y+.5f*gap,gap};
    }

    // A traced staff may start before the final divider that extended the bar grid.
    // Preserve its measured lead-in only on the same selected physical row.
    static float[] projectedLeadPitch(SelectedMeasureOrigins.PhysicalMember frame, MeasureRegion bar,
            float x, float y, float nominalFloor) {
        if (frame == null || frame.continuationEnd <= frame.continuationStart || frame.verifiedSuffix == null
                || x >= frame.continuationStart || !frame.resolvedRegions.containsKey(bar)) return null;
        float[] phase = frame.verifiedSuffix.at(x);
        if (phase == null || !(phase[1] > 0) || Math.abs(phase[0] - nominalFloor) < 1.5f * phase[1]) return null;
        float slot = 2 * (phase[0] - y) / phase[1];
        int step = Math.round(slot);
        return step >= -2 && step <= 8 && Math.abs(slot - step) < .4f ? phase : null;
    }

    // Near the bend a nominal tangent can put adjacent chord tones on different
    // staffs. Outside the traced span, accept only a fresh five-line fit.
    static float[] curvedPrefixPitch(SelectedMeasureOrigins.PhysicalMember row, MeasureRegion bar,
            byte[] labels, byte[] prepared, byte[] raw, int w, int h, float x, float y,
            int left, int right, float[] nominal) {
        if (row == null || row.verifiedSuffix == null || row.verifiedSuffix.spans().isEmpty()
                || !row.resolvedRegions.containsKey(bar)) return null;
        float gap = row.gap, distance = row.verifiedSuffix.spans().get(0).left() - x;
        float mid = (bar.top() + bar.bottom()) * h * .5f;
        if (!(gap >= 9 && gap <= 26 && distance > 0 && distance < 18 * gap
                && Math.abs(y - mid) < 2.5f * gap && Math.abs(row.slope) < .3f
                && Math.abs(nominal[0] - 2 * nominal[1] - mid) > .5f * gap)
                || prepared == null || raw == null || raw == prepared || labels == null
                || labels.length != (long) w * h || prepared.length != labels.length || raw.length != labels.length)
            return null;
        float floor = mid + 2 * gap;
        var fit = StaffLocalRules.confirmedCurvedPhase(prepared, raw, w, h, x, y,
                left, right, floor, gap, row.slope);
        float bottom, spacing;
        if (fit != null) {
            bottom = fit.bottom();
            spacing = fit.gap();
        } else {
            var a = StaffPitchTrack.localRulesWithSlope(labels, prepared, w, h, x, left, right, floor, gap, row.slope);
            var b = StaffPitchTrack.localRulesWithSlope(labels, raw, w, h, x, left, right, floor, gap, row.slope);
            if (a == null || b == null || Math.abs(a[0] - b[0]) > .15f * gap
                    || Math.abs(a[1] - b[1]) > .08f * gap) return null;
            bottom = (a[0] + b[0]) * .5f;
            spacing = (a[1] + b[1]) * .5f;
        }
        float slot = (bottom - y) * 2 / spacing;
        int step = Math.round(slot), old = Math.round((nominal[0] - y) * 2 / nominal[1]);
        return step >= 0 && step <= 8 && Math.abs(step - slot) < .26f && Math.abs(step - old) == 2
                && Math.abs(bottom - 2 * spacing - mid) < .4f * gap
                ? new float[]{bottom, spacing} : null;
    }

    private static float[] selectedPhysicalPitch(Staff staff, Component head,
            byte[] prepared, byte[] raw, int width, int height, MeasureRegion measure, float[] nominalPitch) {
        var frame = staff.measuredTailFrame;
        if (frame != null && frame.resolvedRegions.containsKey(measure)) {
            var phase = frame.measuredTail.at(head.centerX());
            if (phase == null)
                phase = refitMeasuredTailGap(frame, head, prepared, raw, width, height);
            if (phase != null) {
                float gap = phase[1], step = 2 * (phase[0] - head.centerY()) / gap;
                int slot = Math.round(step);
                // The first space above a curved staff needs no ledger line.
                // Confirm the extrapolated position against the printed rules.
                if (slot == 9 && Math.abs(phase[0] - staff.bottom) > 2 * gap
                        && head.area() >= .5f * gap * gap) {
                    var refined = trackedLowerRules(frame.measuredTail.track(), prepared, raw,
                            width, height, head.centerX(), phase);
                    if (refined != null && Math.abs(2 * (refined[0] - head.centerY()) / refined[1] - 9) < .40f)
                        return refined;
                }
                if (measuredInterior(head.centerY(), head.area(), phase[0], gap)) return phase;
                if (frame.track == frame.measuredTail.track() && slot >= -3 && slot <= 8
                        && head.area() >= gap * gap * .25f && frame.measuredTail.at(head.centerX()) != null) {
                    var refined = trackedLowerRules(frame.track, prepared, raw, width, height, head.centerX(), phase);
                    if (refined == null) return null;
                    float actual = 2 * (refined[0] - head.centerY()) / refined[1];
                    int written = Math.round(actual);
                    if (written == -2 && Math.abs(actual + 2) > .34f) {
                        // At a bend the fitted spacing extrapolates below the last rule.
                        // Recenter only on a visible first ledger through the head itself.
                        int row = Math.round(head.centerY()), margin = Math.round(.14f * refined[1]);
                        for (int y = row - margin; y <= row + margin; y++) {
                            if (Math.abs(y - refined[0] - refined[1]) > refined[1] * .24f
                                    || !attachedDyadLedgerWing(raw, width, height, head, y, refined[1])
                                    || !attachedDyadLedgerWing(prepared, width, height, head, y, refined[1])) continue;
                            if (provedMeasuredLedgerStep(raw, prepared, width, height, head,
                                    refined[0], refined[1], written)) return new float[]{y - refined[1], refined[1]};
                        }
                    }
                    if (written >= -2 && written <= 8 && Math.abs(written - actual) <= .34f
                            && provedMeasuredLedgerStep(raw, prepared, width, height, head,
                                    refined[0], refined[1], written)) return refined;
                }
            }
        }
        return displacedClosingLedgerPhase(prepared, raw, width, height, head, measure.right() * width,
                nominalPitch);
    }

    // A fitted track can be a few pixels off at a bend. Refine only against
    // three consecutive, contrast-supported rules on both exposures.
    static float[] trackedLowerRules(StaffPitchTrack track, byte[] prepared, byte[] raw,
            int w, int h, float center, float[] phase) {
        int x = Math.round(center);
        float gap = phase[1];
        int reach = Math.round(2.5f * gap), flank = Math.round(.37f * gap), radius = Math.round(.22f * gap);
        if (x < reach || x + reach >= w || gap < 9 || gap > 26) return null;
        int step = Math.round(1.5f * gap);
        float slope = (track.at(x + step)[0] - track.at(x - step)[0]) / (2 * step);
        if (Math.abs(slope) > .34f) return null;
        float[] offset = new float[3];
        int[] votes = new int[2 * radius + 1];
        for (int line = 0; line < 3; line++) {
            Arrays.fill(votes, 0);
            int peak = 0;
            for (int dx = -reach; dx <= reach; dx++) {
                int y = Math.round(phase[0] - line * gap + dx * slope);
                if (y < radius + flank || y + radius + flank >= h) return null;
                for (int dy = -radius; dy <= radius; dy++) {
                    int i = (y + dy) * w + x + dx;
                    if (Math.min(prepared[i - flank*w] & 255, prepared[i + flank*w] & 255) - (prepared[i] & 255) > 25
                            && Math.min(raw[i - flank*w] & 255, raw[i + flank*w] & 255) - (raw[i] & 255) > 25)
                        peak = Math.max(peak, ++votes[dy + radius]);
                }
            }
            if (peak < (2 * reach + 1) * .22f) return null;
            int hits = 0;
            for (int dy = -radius; dy <= radius; dy++)
                if (votes[dy + radius] >= peak * .86f) {
                    offset[line] += dy;
                    hits++;
                }
            offset[line] /= hits;
        }
        float delta = (offset[0] - offset[2]) * .5f;
        if (Math.abs(delta) > .10f * gap || Math.abs(offset[1] - offset[0] + delta) > .10f * gap) return null;
        return new float[]{phase[0] + offset[0], gap + delta};
    }

    static float[] refitMeasuredTailGap(SelectedMeasureOrigins.PhysicalMember frame,
            Component head, byte[] prepared, byte[] raw, int width, int height) {
        var tail = frame.measuredTail;
        var spans = tail.spans();
        float x = head.centerX();
        if (!spans.isEmpty() && x > spans.get(spans.size() - 1).right())
            return frame.verifiedSuffix != null && frame.verifiedSuffix.at(x) != null ? null
                    : confirmedTailEdge(tail, prepared, raw, width, height, x, head.minX(), head.maxX());
        for (int i=1; i<spans.size(); i++) {
            int left = spans.get(i-1).right(), right = spans.get(i).left();
            if (x <= left || x >= right) continue;
            var a = tail.at(left);
            var b = tail.at(right);
            float gap = (a[1] + b[1]) * .5f;
            if (right - left > gap * 3.65f || Math.abs(a[1]-b[1]) > gap*.12f) return null;
            float slope = (b[0]-a[0]) / (right-left);
            float floor = a[0]+(x-left)*slope;
            var fit = StaffLocalRules.confirmedCurvedPhase(prepared,raw,width,height,x,head.centerY(),
                    head.minX(),head.maxX(),floor,gap,slope);
            if (fit == null || !Float.isFinite(fit.slope()) || Math.abs(floor-fit.bottom()) > gap*.43f
                    || Math.abs(fit.gap()-gap) > gap*.15f) return null;
            return new float[]{fit.bottom(),fit.gap()};
        }
        return null;
    }

    // A divider ends a measured interval, not necessarily the printed staff.
    // The last tangent only seeds the search. Require both images to confirm
    // the same five rules locally before the ordinary head and ledger checks.
    static float[] confirmedTailEdge(SelectedMeasureOrigins.RegisteredPitch tail,
            byte[] prepared, byte[] raw, int width, int height, float x, int left, int right) {
        var span = tail.spans().get(tail.spans().size() - 1);
        int edge = span.right();
        if (x <= edge || x - edge > 24 * 2.5f) return null;
        var anchor = tail.at(edge);
        float gap = anchor[1];
        if (gap < 9 || gap > 24 || x - edge > gap * 2.5f || edge - span.left() < gap * 6)
            return null;
        int reach = Math.round(2 * gap);
        var prior = tail.at(edge - reach);
        float slope = (anchor[0] - prior[0]) / reach;
        if (Math.abs(slope) < .09f || Math.abs(slope) > .25f || Math.abs(prior[1] - gap) > gap * .08f)
            return null;
        float floor = anchor[0] + slope * (x - edge);
        var fit = StaffLocalRules.confirmedCurvedPhase(prepared, raw, width, height,
                x, floor, left, right, floor, gap, slope);
        if (fit == null || !Float.isFinite(fit.slope()) || Math.abs(fit.slope() - slope) > .055f
                || Math.abs(fit.bottom() - floor) > gap * .13f || Math.abs(fit.gap() - gap) > gap * .08f)
            return null;
        // Recenter on the nearby rules before extrapolating ledger steps.
        return trackedLowerRules(tail.track(), prepared, raw, width, height, x,
                new float[]{fit.bottom(), fit.gap()});
    }

    static boolean slopedLedgerContrast(byte[] plane, int width, int x, int y, int dx,
            float gap, int flank, float slope, int direction, boolean atHead) {
        int pos = Math.round(y + slope * dx) * width + x + dx;
        int inner = 0, outer = 0;
        for (int d = flank; d <= flank + 2; d++) {
            inner = Math.max(inner, plane[pos - direction * d * width] & 255);
            outer = Math.max(outer, plane[pos + direction * d * width] & 255);
        }
        int paper = atHead && Math.abs(dx) < gap * .76f ? inner : Math.min(inner, outer);
        return paper - (plane[pos] & 255) >= 22;
    }

    static boolean provedMeasuredLedgerStep(byte[] raw, byte[] prepared, int width, int height,
            Component head, float floor, float gap, int step) {
        if (step >= -1 && step <= 9) return true;
        int direction = step < 0 ? 1 : -1;
        int rules = (direction == 1 ? -step : step - 8) / 2;
        if (rules > 2) return false;
        float edge = direction == 1 ? floor : floor - 4 * gap;
        if (UpperLedgerChains.physicalInterstaffLedgerRules(raw, width, height, head, edge, gap, direction, rules, .24f, .14f)
                && UpperLedgerChains.physicalInterstaffLedgerRules(prepared, width, height, head, edge, gap, direction, rules, .24f, .14f))
            return true;
        int center = Math.round(head.centerX());
        for (int rule = 1; rule <= rules; rule++) {
            int y = Math.round(edge + direction * rule * gap);
            boolean linked = false;
            for (int dy = -Math.round(gap * .24f); dy <= Math.round(gap * .24f); dy++) {
                int line = y + dy;
                if (line < gap || line + gap >= height) continue;
                // A dark paper shadow can fill the raw run beyond a short rule.
                // Require the same connected wing in both planes and use the corrected extent.
                if ((raw[line * width + center] & 255) < 165
                        && UpperLedgerChains.shortLedgerRule(prepared, width, line, head, gap)
                        && attachedDyadLedgerWing(raw, width, height, head, line, gap)
                        && attachedDyadLedgerWing(prepared, width, height, head, line, gap)) {
                    linked = true;
                    break;
                }
            }
            if (!linked) return false;
        }
        return true;
    }

    /** Refit heads that fall on or immediately beside the verified closing staff. */
    private static float[] sourceClosingPitch(Staff staff, Component head, int width) {
        var frame = staff.sourceClosingFrame;
        if (frame == null) return null;
        var phase = frame.sourceClosingPitch.at(head.centerX());
        if (phase == null) return null;
        float step = 2 * (phase[0] - head.centerY()) / phase[1];
        if (step < -1.40f || step > 9.40f || Math.abs(step - Math.round(step)) > .40f) return null;
        float x = head.centerX() / width;
        for (var box : frame.resolvedRegions.keySet())
            if (x >= box.left() && x <= box.right()) return phase;
        return null;
    }

    /** A retained staff tail can rule out a distant nominal ledger assignment. */
    static float[] sourceSuffixForHead(Staff staff,Component head,int width,int height) {
        var inside = OpeningStaffRecovery.displacedInterior(staff, head);
        if (inside != null && staff.producedRegions != null) {
            float step = (inside[0] - head.centerY()) * 2 / inside[1];
            if (Math.abs(step - Math.round(step)) < .45f) {
                for (var bar : staff.producedRegions.keySet())
                    if (head.centerX() >= bar.left() * width && head.centerX() <= bar.right() * width
                            && head.centerY() >= bar.top() * height && head.centerY() <= bar.bottom() * height) return inside;
            }
        }
        if(staff.verifiedSuffix==null || staff.producedRegions==null || staff.count!=1
                || head.centerY()>=staff.top-staff.gap*2.5f && head.centerY()<=staff.bottom+staff.gap*2.5f) return null;
        var local=staff.verifiedSuffix.at(head.centerX());
        if(local==null)return null;
        float step=2*(local[0]-head.centerY())/local[1];
        if(step<0 || step>8 || Math.abs(step-Math.round(step))>.4f)return null;
        float x=head.centerX()/width,y=head.centerY()/height;
        for(var bar:staff.producedRegions.keySet())
            if(x>=bar.left()&&x<=bar.right()&&y>=bar.top()&&y<=bar.bottom())return local;
        return null;
    }

    // A beam can obscure one outer rule and pull the fitted gap inward.
    // Trust the opposite four rules only when they bracket the same head on both planes.
    static float[] exposedStaffEdge(byte[] ink, int w, int h, float x, float y,
            float bottom, float gap) {
        float step = 2 * (bottom-y) / gap;
        boolean low = step >= .33f && step <= .67f;
        if (!low && !(step >= 7.33f && step <= 7.67f)) return null;
        int near = Math.round(gap*1.15f), far = Math.round(gap*1.9f), cx = Math.round(x);
        if (gap < 10 || gap > 28 || cx < far || cx+far >= w || bottom < 4.6f*gap
                || bottom+.6f*gap >= h || ink == null || ink.length != w*h) return null;
        float outer = 0, previous = 0;
        int direction = low ? -1 : 1;
        for (int r=0; r<4; r++) {
            int at = Math.round(r == 0 ? bottom - (low ? 0 : 4*gap)
                    : previous + direction*gap);
            int radius = Math.round((r == 0 ? .38f : .24f)*gap);
            float line = 0;
            for (int side=-1; side<=1; side+=2) {
                int n = 0, sum = 0;
                for (int offset=near; offset<=far; offset++) {
                    int column = cx + side*offset;
                    int first = at-radius, last = at+radius;
                    while (first <= last && (ink[first*w+column]&255) >= 140) first++;
                    while (last >= first && (ink[last*w+column]&255) >= 140) last--;
                    if (last < first || last-first+1 > .3f*gap
                            || (ink[(first-1)*w+column]&255) < 140
                            || (ink[(last+1)*w+column]&255) < 140) continue;
                    sum += first+last;
                    n++;
                }
                if (n < .7f*(far-near+1)) return null;
                float center = .5f*sum/n;
                if (side == 1 && Math.abs(center - 2*line) > .14f*gap) return null;
                line += center*.5f;
            }
            if (r==0) outer=line;
            else if (Math.abs((line-previous)*direction - gap) > .16f*gap
                    || Math.abs((line-outer)/r - (line-previous)) > .075f*gap) return null;
            previous=line;
        }
        float spacing = direction*(previous-outer)/3;
        float height = direction*(y-outer)/spacing;
        if (spacing < 1.04f*gap || height < .35f || height > .65f) return null;
        return new float[]{low ? outer : outer+4*spacing, spacing};
    }

    static float[] refitUnverifiedHeadPitch(byte[] labels, byte[] gray, byte[] source,
            int width, int height, Staff staff, Component head, boolean unpitched) {

        if (!unpitched) {
            var measured = sourceClosingPitch(staff, head, width);
            if (measured != null) return measured;
            float[] suffix=sourceSuffixForHead(staff,head,width,height);
            if (suffix!=null) return suffix;
        }
        var ordinary = ownedHeadPitch(labels, gray, width, height, staff, head);
        if (!unpitched && staff.printedPhase && staff.pitchTrack == null && staff.clipped == null
                && staff.ledgerStepOffset == 0 && staff.bowedPair == null && ordinary[1] == staff.pitchGap
                && ordinary[0] == staff.pitchBottom + staff.pitchSlope * (head.centerX() - width * .5f)) {
            var edge = StaffLocalRules.confirmedOuterSpace(labels, gray, source, width, height,
                    head.centerX(), head.centerY(), head.minX(), head.maxX(), ordinary[0], ordinary[1]);
            if (edge != null) return edge;
        }
        if (!unpitched && staff.count == 1 && staff.clipped == null && staff.ledgerStepOffset == 0
                && ordinary[1] < .965f*staff.gap && head.maxX()-head.minX() >= ordinary[1]
                && (staff.pitchTrack == null || !staff.pitchTrack.verifiedAt(head.centerX()))) {
            var edge = exposedStaffEdge(gray,width,height,head.centerX(),head.centerY(),ordinary[0],ordinary[1]);
            if (edge != null) {
                var check = exposedStaffEdge(source,width,height,head.centerX(),head.centerY(),ordinary[0],ordinary[1]);
                if (check != null && Math.abs(check[0]-edge[0]) <= ordinary[1]*.1f
                        && Math.abs(check[1]-edge[1]) <= ordinary[1]*.05f) return edge;
            }
        }
        if (unpitched || staff.count != 2 || staff.index != 1 || staff.clipped != null || staff.printedPhase
                || staff.ledgerStepOffset != 0 || staff.pitchTrack == null
                || staff.pitchTrack.verifiedAt(head.centerX()) || verifiedRefitPitch(staff, head.centerX(), width) != null
                || PrintedPitchSteps.verifiedContinuationPhase(staff, head.centerX(), width) != null) return ordinary;
        float gap = ordinary[1];
        float slope = (staff.pitchTrack.at(head.centerX() + gap)[0] - staff.pitchTrack.at(head.centerX() - gap)[0])
                / (2 * gap);
        var local = StaffLocalRules.confirmedCurvedPhase(gray, source, width, height, head.centerX(),
                head.centerY(), head.minX(), head.maxX(), ordinary[0], gap, slope);
        if (local == null) return ordinary;
        int step = Math.round((local.bottom() - head.centerY()) * 2 / local.gap());
        int prior = Math.round((ordinary[0] - head.centerY()) * 2 / ordinary[1]);
        if (step == prior) return ordinary;
        if (step < -1 || step > 9) {
            float rail = local.bottom() - (step < -1 ? -2 : 10) * local.gap() * .5f;
            float rawRail = printedLedgerLine(source, width, height, head, rail, local.gap(), false);
            float preparedRail = printedLedgerLine(gray, width, height, head, rail, local.gap(), false);
            if ((!Float.isFinite(rawRail) || !Float.isFinite(preparedRail)
                    || Math.abs(rawRail - preparedRail) > local.gap() * .12f)
                    && !confirmedSlopedLedger(gray, source, width, height, head.centerX(), head.minX(),
                            head.maxX(), rail, local.gap(), local.slope())) return ordinary;
        }
        return new float[] {local.bottom(), local.gap()};
    }

    /** Recheck the same bounded ledger on both planes within one local staff tilt increment. */
    static boolean confirmedSlopedLedger(byte[] prepared, byte[] source, int width, int height,
            float centerX, int headLeft, int headRight, float rail, float gap, float slope) {
        if (!Float.isFinite(slope)) return false;
        for (int offset : new int[] {0, -1, 1}) {
            float local = slope + offset * StaffLocalRules.CURVED_TILT_STEP;
            float raw = LedgerLineEvidence.ledgerLineInStaffFrame(source, width, height, centerX, headLeft, headRight,
                    rail, gap, true, 180, local);
            float normalized = LedgerLineEvidence.ledgerLineInStaffFrame(prepared, width, height, centerX, headLeft,
                    headRight, rail, gap, true, 180, local);
            if (Float.isFinite(raw) && Float.isFinite(normalized)
                    && Math.abs(raw - normalized) <= gap * .12f) return true;
        }
        return false;
    }

    // A sloping end of a line can be nearer the following system's ledger
    // frame. Consult the selected bar before rejecting a head as a stray
    // ledger. Do not extrapolate across a break in the measured track.
    static float[] admissionPitch(byte[] labels, byte[] gray, int width, int height,
            Staff physical, Staff assigned, Component head, byte[] raw) {
        float[] ordinary = ownedHeadPitch(labels, gray, width, height, physical, head);
        // An inclined system can put a lower staff under the nominal upper
        // staff. Check both projected tracks before applying ledger limits.
        if (physical != assigned && physical.index + 1 == assigned.index
                && physical.count == assigned.count && assigned.count > 1 && ordinary != null
                && physical.pitchTrack != null && physical.pitchTrack.activeAt(head.centerX())
                && assigned.pitchTrack != null && assigned.pitchTrack.activeAt(head.centerX())
                && head.centerY() > ordinary[0] + 6 * ordinary[1] && LedgerSpaceOwnership.plausibleHead(head, assigned.gap)) {
            float[] local = ownedHeadPitch(labels, gray, width, height, assigned, head);
            if (local != null && supportedProjectedInterior(gray, raw, width, height, head.centerX(),
                    head.centerY(), head.minX(), head.maxX(), local[0], local[1], assigned.pitchSlope)) return local;
        }
        // Near a bowed system end, vertical proximity to an unprojected
        // lower staff can contradict the tracked owner. Keep normal ledger
        // validation, but measure it against the locally verified rules.
        if (physical != assigned && assigned.count > 1 && physical.count == assigned.count
                && physical.index == assigned.index + 1 && assigned.pitchTrack != null
                && assigned.pitchTrack.activeAt(head.centerX()) && ordinary != null
                && ordinary[0] - head.centerY() > 8 * ordinary[1] && raw != gray) {
            float[] local = assigned.pitchTrack.at(head.centerX());
            if (projectedFirstLedger(gray, width, height, head.centerX(), head.centerY(), local[0], local[1])
                    && projectedFirstLedger(raw, width, height, head.centerX(), head.centerY(), local[0], local[1]))
                return local;
        }
        if (physical == assigned || assigned.count != 1 || assigned.measuredTailFrame == null
                || ordinary == null || head.centerY() >= ordinary[0] - 5.8f * ordinary[1]
                && head.centerY() <= ordinary[0] + 1.8f * ordinary[1]) return ordinary;
        var frame = assigned.measuredTailFrame;
        float[] phase = frame.measuredTail.at(head.centerX());
        if (phase == null || !measuredInterior(head.centerY(), head.area(), phase[0], phase[1])) return ordinary;
        float x = head.centerX() / width;
        for (var bar : frame.resolvedRegions.keySet())
            if (x >= bar.left() && x <= bar.right()) return phase;
        return ordinary;
    }

    static boolean supportedProjectedInterior(byte[] gray, byte[] raw, int width, int height,
            float x, float y, int left, int right, float bottom, float gap, float slope) {
        float slot = 2 * (bottom - y) / gap;
        int step = Math.round(slot);
        if (step < -1 || step > 9 || Math.abs(step - slot) > .3f) return false;
        var phase = StaffLocalRules.confirmedCurvedPhase(gray, raw, width, height, x, y,
                left, right, bottom, gap, slope);
        return phase != null && Math.round(2 * (phase.bottom() - y) / phase.gap()) == step;
    }

    static boolean projectedFirstLedger(byte[] ink, int w, int h, float x, float y, float bottom, float gap) {
        float depth = y - bottom;
        if (ink == null || ink.length != (long) w * h || !(gap >= 9 && gap <= 26)
                || !(x >= 2 * gap && x + 2 * gap < w && bottom >= 6 * gap && y + gap < h)
                || Math.abs(depth - gap) > .16f * gap) return false;
        float[] rules = PrintedDirectionStaff.printedRules(ink, w, h, x, bottom, depth);
        if (rules == null || Math.abs(rules[0] - bottom) > .12f * gap
                || Math.abs(rules[1] - gap) > .1f * gap
                || Math.abs(rules[0] + rules[1] - y) > .14f * gap) return false;
        int cx = Math.round(x), cy = Math.round(y), radius = Math.round(.18f * gap);
        int wing = Math.round(1.05f * gap), flank = Math.round(1.55f * gap);
        int threshold = BeamInkThreshold.at(ink, w, h, cx, cy - radius, cy + radius, gap);
        int rows = 0;
        for (int row = cy - radius; row <= cy + radius; row++) {
            int at = row * w + cx;
            if ((ink[at - flank] & 255) < threshold || (ink[at + flank] & 255) < threshold) continue;
            int dx = -wing;
            while (dx <= wing && (ink[at + dx] & 255) < threshold) dx++;
            if (dx > wing && ++rows >= 2) return true;
        }
        return false;
    }

    static boolean measuredInterior(float y, int area, float bottom, float gap) {
        float step = 2 * (bottom - y) / gap;
        int slot = Math.round(step);
        return slot >= 0 && slot <= 8 && Math.abs(step - slot) <= .34f && area >= gap * gap * .25f;
    }

    static float[] ownedHeadPitch(byte[] labels,byte[] gray,int width,int height,Staff staff,Component head) {

        float[] ordinary=localStaffPitch(labels,gray,width,height,staff,head);
        float[] fitted=verifiedRefitPitch(staff,head.centerX(),width);
        if(fitted==null)return ordinary;
        float y=head.centerY();
        // A refit may rescue a head that otherwise appears many staff spaces
        // away. Keep the ordinary phase for existing in-staff or ledger reads.
        float ordinaryStep=(ordinary[0]-y)*2/ordinary[1];
        float fittedStep=(fitted[0]-y)*2/fitted[1];
        if((ordinaryStep>=-5&&ordinaryStep<=13)||fittedStep< -2.5f||fittedStep>10.5f
                || Math.abs(fittedStep-Math.round(fittedStep))>.39f)return ordinary;
        return fitted;

    }

    static float[] localStaffPitch(
            byte[] labels, byte[] gray, int width, int height, Staff staff, Component head) {
        float[] owned=PrintedPitchSteps.verifiedContinuationPhase(staff,head.centerX(),width);
        if(owned!=null)return owned;
        float gap = staff.pitchGap,
                referenceBottom =
                        staff.pitchBottom + staff.pitchSlope * (head.centerX() - width * .5f);
        if (staff.clipped != null) return new float[]{staff.clipped.localBottom(gray, width, height, head.centerX()), gap};
        if (StaffHeadAssignment.curvedPairAt(staff, head.centerX())) return staff.bowedPair.at(head.centerX());
        boolean curved = staff.pitchTrack != null && staff.pitchTrack.activeAt(head.centerX());
        if (curved) {
            float[] local = staff.pitchTrack.at(head.centerX());
            if (staff.printedPhase && Math.abs(local[0] - referenceBottom) >= gap * .72f) {
                // A track can follow beams near a system edge. Preserve the established phase
                // when all five printed rules independently survive at the note's column.
                float[] anchored = StaffLocalRules.localPrintedRules(
                        labels, gray, width, height, head.centerX(), head.minX(), head.maxX(),
                        referenceBottom, gap);
                if (PrintedPitchSteps.samePrintedPhase(anchored, referenceBottom, gap)) return anchored;
                float[] before = PrintedPitchSteps.nearbyPrintedPhase(gray, width, height, head.minX(), referenceBottom, gap, -1);
                float[] after = PrintedPitchSteps.nearbyPrintedPhase(gray, width, height, head.maxX(), referenceBottom, gap, 1);
                if (before != null && after != null
                        && Math.abs(before[0] - after[0]) <= gap * .14f)
                    return new float[] {(before[0] + after[0]) * .5f, (before[1] + after[1]) * .5f};
            }
            referenceBottom = local[0];
            gap = local[1];
        }
        // All five physical rules were independently established within this sampled range.
        // A small glyph crop cannot rephase that frame using a beam or slur edge.
        if (curved && staff.pitchTrack.verifiedAt(head.centerX()))
            return new float[] {referenceBottom, gap};
        boolean shaded =
                StaffPitchTrack.needsContrast(
                        gray, width, height, head.centerX(), referenceBottom, gap);
        float[] complete =
                shaded
                        ? StaffLocalRules.localRules(
                                labels,
                                gray,
                                width,
                                height,
                                head.centerX(),
                                head.minX(),
                                head.maxX(),
                                referenceBottom,
                                gap,
                                curved)
                        : StaffLocalRules.localPrintedRules(
                                labels,
                                gray,
                                width,
                                height,
                                head.centerX(),
                                head.minX(),
                                head.maxX(),
                                referenceBottom,
                                gap);
        // A complete faded five-rule group is stronger evidence than a fit
        // whose obscured rule is inferred from neighboring observations.
        if (complete == null)
            complete =
                    StaffLocalRules.localFadedRules(
                            labels,
                            gray,
                            width,
                            height,
                            head.centerX(),
                            head.minX(),
                            head.maxX(),
                            referenceBottom,
                            gap);
        if (complete == null) {
            complete =
                    StaffLocalRules.localOccludedRules(
                            labels,
                            gray,
                            width,
                            height,
                            head.centerX(),
                            head.minX(),
                            head.maxX(),
                            referenceBottom,
                            gap);
            // A partial/occluded local group cannot change a pitch already established
            // by the printed frame. Complete local five-rule evidence was tried above.
            if (complete != null
                    && staff.printedPhase
                    && !curved
                    && (Math.abs(complete[1] - gap) > gap * .035f
                            || Math.round((complete[0] - head.centerY()) / (complete[1] * .5f))
                                    != Math.round((referenceBottom - head.centerY()) / (gap * .5f))))
                return new float[] {referenceBottom, gap};
        }
        if (complete == null)
            complete =
                    NeighboringStaffPhase.resolve(
                            labels, gray, width, height, head.centerX(), referenceBottom, gap);
        if (complete == null && shaded)
            complete =
                    StaffPitchTrack.localCurledEdgeRules(
                            gray,
                            width,
                            height,
                            head.centerX(),
                            head.minX(),
                            head.maxX(),
                            referenceBottom,
                            gap);
        if (complete == null && shaded)
            complete =
                    NeighboringStaffPhase.rawBracket(
                            gray, width, height, head.centerX(), referenceBottom, gap);
        if (complete == null && shaded)
            complete =
                    BeamOccludedStaffPhase.resolve(
                            labels,
                            gray,
                            width,
                            height,
                            head.centerX(),
                            head.minX(),
                            head.maxX(),
                            referenceBottom,
                            gap);
        if (complete == null && shaded)
            complete =
                    ClosedStaffBarPhase.resolve(
                            gray,
                            width,
                            height,
                            head.centerX(),
                            head.centerY(),
                            head.minX(),
                            head.maxX(),
                            referenceBottom,
                            gap);
        if (complete != null && !curved) {
            boolean shiftedRule = Math.abs(Math.abs(complete[0] - referenceBottom) - gap) < gap * .2f;
            boolean shiftedGap = Math.abs(complete[1] - gap) > gap * .04f;
            if (shiftedRule || shiftedGap) {
                // Verify the five original rules once when either the phase or spacing changed.
                float[] broad = StaffPitchRasterEvidence.broadStraightPitch(
                        gray, width, height, referenceBottom, gap, false);
                if (broad != null && (shiftedRule || Math.abs(complete[1] - broad[1]) > gap * .035f))
                    return broad;
            }
        }
        if (complete != null
                && (!staff.printedPhase || Math.abs(complete[0] - referenceBottom) < gap * .5f))
            return complete;
        int radius = Math.max(4, Math.round(gap * 3.5f));
        int left = Math.max(0, Math.round(head.centerX()) - radius);
        int right = Math.min(width - 1, Math.round(head.centerX()) + radius);
        int top = Math.max(0, Math.round(referenceBottom - gap * .58f));
        int bottom = Math.min(height - 1, Math.round(referenceBottom + gap * .58f));
        int exclusion = Math.max(1, Math.round(gap * .45f));
        if (gray != null) {
            // A beam can merge with one rule and leave another thin edge half a
            // space away. Require agreement from several of the five printed
            // rules before using that edge as a local pitch reference.
            // If dark ink is too sparse, require four matching light-ink rules.
            int leftEnd = Math.min(right, head.minX() - exclusion - 1);
            int rightStart = Math.max(left, head.maxX() + exclusion + 1);
            int samples = Math.max(0, leftEnd - left + 1) + Math.max(0, right - rightStart + 1);
            if (samples < 8) return new float[] {referenceBottom, gap};
            int flank = Math.max(2, Math.round(gap * .32f));
            int flankOffset = flank * width;
            for (float support : new float[] {.70f, .40f}) {
                int threshold = support < .7f ? 205 : 165;
                List<Float> offsets = new ArrayList<>();
                boolean enclosedRule = false;
                List<float[]> rules = new ArrayList<>();
                for (int line = 0; line < 5; line++) {
                    float reference = referenceBottom - line * gap;
                    int first = Math.max(0, Math.round(reference - gap * .58f));
                    int last = Math.min(height - 1, Math.round(reference + gap * .58f));
                    float closest = Float.NaN, distance = Float.MAX_VALUE;
                    boolean enclosed = false;
                    int start = -1;
                    for (int y = first; y <= last + 1; y++) {
                        int dark = 0;
                        if (y <= last && (!shaded || y >= flank && y + flank < height)) {
                            int row = y * width;
                            dark = staffPitchInk(gray, row + left, row + leftEnd, threshold, shaded, flankOffset)
                                    + staffPitchInk(gray, row + rightStart, row + right, threshold, shaded, flankOffset);
                        }
                        boolean rule = dark >= samples * support;
                        if (rule && start < 0) start = y;
                        if (!rule && start >= 0) {
                            float offset = (start + y - 1) * .5f - reference;
                            if (y - start <= Math.max(3, gap * .38f)
                                    && Math.abs(offset) < distance) {
                                closest = offset;
                                enclosed = start > first && y <= last;
                                distance = Math.abs(offset);
                            }
                            start = -1;
                        }
                    }
                    if (Float.isFinite(closest)) {
                        enclosedRule |= enclosed;
                        offsets.add(closest);
                        rules.add(new float[] {line, reference + closest});
                    }
                }
                // A broad band cut by the same search limit on every line
                // mimics several agreeing thin rules. Require at least one
                // observed pair of edges before trusting the local fit.
                if (!enclosedRule) continue;
                // Derive spacing locally as well as the bottom rule. Semantic
                // stripes can contract on a skewed scan; using that contracted gap
                // still moves ledger pitches even after the bottom rule is corrected.
                if (rules.size() >= 4) {
                    List<Float> slopes = new ArrayList<>();
                    for (float[] a : rules)
                        for (float[] b : rules)
                            if (b[0] > a[0]) slopes.add((a[1] - b[1]) / (b[0] - a[0]));
                    slopes.sort(Float::compare);
                    float localGap = slopes.get(slopes.size() / 2);
                    List<Float> bottoms = new ArrayList<>();
                    for (float[] rule : rules) bottoms.add(rule[1] + rule[0] * localGap);
                    bottoms.sort(Float::compare);
                    float localBottom = bottoms.get(bottoms.size() / 2);
                    int consistent = 0;
                    for (float value : bottoms)
                        if (Math.abs(value - localBottom) <= gap * .12f) consistent++;
                    if (consistent >= 4 && localGap >= gap * .88f && localGap <= gap * 1.12f)
                        return new float[] {localBottom, localGap};
                }
                List<Float> agreed = List.of();
                float bestDistance = Float.MAX_VALUE;
                for (float candidate : offsets) {
                    List<Float> cluster = new ArrayList<>();
                    for (float offset : offsets)
                        if (Math.abs(offset - candidate) <= gap * .18f) cluster.add(offset);
                    float distance = Math.abs(candidate);
                    if (cluster.size() > agreed.size()
                            || cluster.size() == agreed.size() && distance < bestDistance) {
                        agreed = cluster;
                        bestDistance = distance;
                    }
                }
                if (agreed.size() >= (support < .7f ? 4 : 3)) {
                    agreed.sort(Float::compare);
                    return new float[] {referenceBottom + agreed.get(agreed.size() / 2), gap};
                }
            }
            // Faded rules may not support a local correction. A single beam
            // edge or semantic smear is weaker evidence than the page's five-
            // rule reference, especially for ledger notes. Keep that reference.
            return new float[] {referenceBottom, gap};
        }
        long weightedY = 0;
        int pixels = 0;
        for (int x = left; x <= right; x++) {
            if (x >= head.minX() - exclusion && x <= head.maxX() + exclusion) continue;
            for (int y = top; y <= bottom; y++) {
                if (labels[y * width + x] != OmrMeasurePostProcessor.STAFF) continue;
                weightedY += y;
                pixels++;
            }
        }
        return new float[] {
            pixels >= Math.max(4, radius / 3) ? weightedY / (float) pixels : referenceBottom, gap
        };
    }

    private static int staffPitchInk(
            byte[] gray, int first, int last, int threshold, boolean shaded, int flankOffset) {
        int count = 0;
        for (int at = first; at <= last; at++) {
            int ink = gray[at] & 255;
            if (ink <= threshold && (!shaded
                    || (gray[at - flankOffset] & 255) >= ink + 12
                            && (gray[at + flankOffset] & 255) >= ink + 12)) count++;
        }
        return count;
    }

    private record RegionalRail(float x, float floor, float gap, float nominal) {}

    static final class RegionalPitchFrame {
        final SelectedMeasureOrigins.PhysicalMember physical;
        final RegionalPitchBudget budget;
        final java.util.Map<Integer, List<RegionalRail>> samples = new java.util.HashMap<>();

        RegionalPitchFrame(SelectedMeasureOrigins.PhysicalMember physical, RegionalPitchBudget budget) {
            this.physical = physical;
            this.budget = budget;
        }
    }
}
