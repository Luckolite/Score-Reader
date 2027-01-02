// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.LedgerSpaceOwnership.plausibleHead;
import static io.github.luckolite.interpreter.PrintedPitchSteps.verifiedContinuationPhase;
import static io.github.luckolite.interpreter.PrintedStaffDiscovery.staffRuleAt;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.RegionalPitchFrames.ownedHeadPitch;
import static io.github.luckolite.interpreter.StackedAccidentalEvidence.provedSharedUpstem;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;
import static io.github.luckolite.interpreter.UpperLedgerChains.attachedStemReach;
import static io.github.luckolite.interpreter.UpperLedgerChains.physicalInterstaffLedgerRules;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class StaffHeadAssignment {
    private StaffHeadAssignment() {}

    // A tilted single staff may put its outer rule closer to the previous
    // system in the page-wide frame. Verify this column before ledger tests.
    static float[] tiltedRuleOwner(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            float x, float y, int left, int right, Staff owner) {
        if (owner == null || owner.count != 1 || owner.pitchTrack == null
                || !(Math.abs(owner.pitchSlope) >= .055f && Math.abs(owner.pitchSlope) <= .35f)
                || !(y < owner.top - 1.8f * owner.gap || y > owner.bottom + 1.8f * owner.gap)
                || labels == null || gray == raw || !sameRaster(gray, raw)
                || labels.length != (long) width * height || labels.length != gray.length) return null;
        float[] local = owner.pitchTrack.at(x);
        float gap = local[1], line = y < owner.top ? 4 : 0;
        if (Math.abs(y - local[0] + line * gap) > .32f * gap || right-left < .8f * gap) return null;
        var a = StaffPitchTrack.localRulesWithSlope(labels, gray, width, height,
                x, left, right, local[0], gap, owner.pitchSlope);
        if (a == null || Math.abs(y - a[0] + line * a[1]) > .25f * gap) return null;
        var b = StaffPitchTrack.localRulesWithSlope(labels, raw, width, height,
                x, left, right, local[0], gap, owner.pitchSlope);
        return b != null && Math.abs(y - b[0] + line * b[1]) <= .25f * gap
                && Math.abs(a[0] - b[0]) <= .15f * gap && Math.abs(a[1] - b[1]) <= .07f * gap ? a : null;
    }

    static Staff physicalStaffForHead(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<Staff> staffs, Component head, Staff owner) {

        if (PhysicalStaffOwnership.locallyOwnsHead(owner, head, width, height)) return owner;
        float[] suffix=RegionalPitchFrames.sourceSuffixForHead(owner,head,width,height);
        if (suffix!=null) return new Staff(suffix[0]-4*suffix[1],suffix[0],suffix[1]);
        float[] phase = verifiedContinuationPhase(owner, head.centerX(), width);
        if (phase != null && head.centerY() >= phase[0] - 4 * phase[1] && head.centerY() <= phase[0])
            return owner;
        var frame = tiltedRuleOwner(labels, gray, raw, width, height,
                head.centerX(), head.centerY(), head.minX(), head.maxX(), owner);
        if (frame != null) return new Staff(frame[0] - 4 * frame[1], frame[0], frame[1]);
        return UpperLedgerChains.labeledLedgerOwner(labels, gray, width, height, staffs, head);
    }

    // A bowed staff can shift the local ledger ladder away from the page-wide
    // frame. Before falling back to proximity, check the assigned staff locally.
    static boolean supportedDistantOwner(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff owner, Staff nearer) {
        if (nearer == null || nearer == owner || owner.count < 2 || nearer.count != owner.count
                || owner.index + 1 != nearer.index || gray == raw || !sameRaster(gray, raw)
                || head.centerY() < owner.bottom + 3 * owner.gap
                || head.centerY() > owner.bottom + 4.6f * owner.gap
                || head.centerY() > nearer.top - 2 * nearer.gap || !plausibleHead(head, owner.gap))
            return false;
        float[] frame = ownedHeadPitch(labels, gray, width, height, owner, head);
        float[] other = ownedHeadPitch(labels, gray, width, height, nearer, head);
        return pairedInnerRules(gray, raw, width, height, head.minX(), head.maxX(),
                head.centerY(), frame[0], frame[1], other[0] - 4 * other[1], other[1]);
    }

    static boolean pairedInnerRules(byte[] gray, byte[] raw, int width, int height, int left, int right,
            float y, float bottom, float gap, float otherTop, float otherGap) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) width * height
                || !(gap >= 10 && gap <= 32 && Math.abs(gap - otherGap) <= gap * .2f)
                || !(y >= bottom + 3.3f * gap && y <= bottom + 4.1f * gap
                        && otherTop >= y + 2 * otherGap && otherTop < height && bottom > 0)
                || left < 0 || right >= width || right <= left) return false;
        var head = new Component(0, left, right, 0, 0, (left + right) * .5f, y);
        for (byte[] plane : new byte[][] {gray, raw}) {
            if (!physicalInterstaffLedgerRules(plane, width, height, head, bottom, gap, 1, 3, .23f, .14f)
                    || physicalInterstaffLedgerRules(plane, width, height, head, otherTop, otherGap,
                            -1, 1, .25f, .12f)) return false;
        }
        return true;
    }

    static boolean embeddedRestTurn(Component head, List<Staff> staffs,
            byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (head.maxX() - head.minX() >= 16 || head.maxY() - head.minY() >= 20) return false;
        var owner = nearestHeadStaff(staffs, head.centerY());
        return owner != null && owner.count == 1 && StaffRestSilhouette.embeddedTurn(
                labels, gray, raw, width, height, Math.round(head.centerX()), Math.round(head.centerY()),
                head.area(), head.maxX() - head.minX() + 1, head.maxY() - head.minY() + 1, owner.gap);
    }

    static Staff nearestHeadStaff(List<Staff> staffs, float y) {
        Staff staff = UpperLedgerChains.nearestStaff(staffs, y, UpperLedgerChains.MAX_HEAD_LEDGER_GAPS);
        // The extended range covers high piano tones, not footer/text islands below a staff.
        return staff != null && y > staff.bottom + staff.gap * 6.75f ? null : staff;
    }

    /** Staff ownership follows a locally verified printed frame when available. */

    static Staff retainContinuationChordOwner(byte[] labels,byte[] prepared,byte[] source,
            int width,int height,Component head,Staff proposed,List<Staff> staffs,List<Component> heads) {
        if(proposed==null || source==null || prepared==source || source.length!=prepared.length
                || proposed.count!=1) return proposed;
        Staff earlier=null;
        for(var staff:staffs) {
            if(staff==proposed)break;
            earlier=staff;
        }
        if (earlier == null || earlier.count != 1) return proposed;
        if (earlier.provedContinuation == null)
            return sharedSoloLedgerChord(labels, prepared, source, width, height, head,
                    earlier, proposed, staffs, heads) ? earlier : proposed;
        if (!earlier.provedContinuation.continuationOwnsStaff) return proposed;
        float[] phase=verifiedContinuationPhase(earlier,head.centerX(),width);
        if(phase==null)return proposed;
        float gap=phase[1];
        float distance=head.centerY()-phase[0];
        if(distance<gap*.7f || distance>gap*3.55f)return proposed;
        var competing=ownershipFrame(proposed,prepared,width,height,head);
        if(head.centerY()>=competing.top-gap*1.7f)return proposed;
        for(var peer:heads) {
            float span=head.centerY()-peer.centerY();
            if(span<gap*.9f || span>gap*3.45f || Math.abs(peer.centerX()-head.centerX())>gap*.5f
                    || peer.centerY()>phase[0]+gap*.75f || peer.centerY()<phase[0]-4*gap
                    || verifiedContinuationPhase(earlier,peer.centerX(),width)==null)continue;
            if(provedSharedUpstem(prepared,width,height,peer,head,gap)
                    && provedSharedUpstem(source,width,height,peer,head,gap)
                    || joinedContinuationChord(prepared,source,width,height,peer,head,gap)) return earlier;
        }
        return proposed;
    }

    // A global nearest-row fallback can undo the local assignment of a
    // ledger dyad near the midpoint of two solo systems. Preserve the owner
    // only when its local rules and the physical upstem agree.
    static boolean retainedSoloDyad(byte[] labels, byte[] ink, byte[] raw, int w, int h,
            Component head, Staff owner, Staff nearest, List<Staff> staffs, List<Component> heads) {
        if (owner == null || nearest == null || owner == nearest || owner.count != 1 || nearest.count != 1
                || owner.bottom >= head.centerY() || nearest.top <= head.centerY()
                || !sameRaster(ink, raw) || ink == raw) return false;
        float depth = head.centerY() - owner.bottom;
        if (Math.abs(nearest.top - head.centerY() - depth) > owner.gap * .3f) return false;
        float[] local = ownedHeadPitch(labels, ink, w, h, owner, head);
        if (nearest.top - head.centerY() < head.centerY() - local[0]) return false;
        return sharedSoloLedgerChord(labels, ink, raw, w, h, head, owner, nearest, staffs, heads, true);
    }

    // A fractional shift past the midpoint of adjacent solo systems can flip
    // the nearest row. Require an uninterrupted upstem into a staff-line
    // partner and two short ledger rules in both images before retaining it.
    static boolean midpointLedgerDyad(byte[] labels, byte[] ink, byte[] raw, int w, int h,
            Component head, float[] frame, List<Component> heads) {
        float bottom = frame[0], gap = frame[1];
        if (!(gap >= 10 && gap <= 24) || head.area() < .6f * gap * gap
                || Math.abs(head.centerY() - bottom - gap * 2.5f) > .38f * gap
                || attachedStemReach(labels, w, h, head, gap, false) >= .45f * gap) return false;
        Component partner = null;
        for (var peer : heads) {
            if (Math.abs(peer.centerX() - head.centerX()) > .24f * gap
                    || Math.abs(peer.centerY() - bottom) > .32f * gap
                    || peer.area() < .6f * gap * gap) continue;
            if (partner != null) return false;
            partner = peer;
        }
        if (partner == null || FlaggedDyadRails.fittedDyadShaft(ink, raw, w, h, partner, head, gap, 32, 2.5f) == null)
            return false;
        return lowerLedgerRules(ink, w, h, head, partner, gap, true)
                && lowerLedgerRules(raw, w, h, head, partner, gap, false);
    }

    private static boolean lowerLedgerRules(byte[] ink, int w, int h,
            Component head, Component partner, float gap, boolean prepared) {
        if (!FilledSparseBeamHead.completeInterior(ink, w, h, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(ink, w, h, partner.centerX(), partner.centerY(), gap)) return false;
        for (int i = 1; i <= 2; i++) {
            float row = LedgerLineEvidence.printedLedgerLine(ink, w, h, head, partner.centerY() + i * gap, gap, true);
            // Only the contrast-corrected image supports a fixed background threshold.
            if (!Float.isFinite(row) || prepared && !UpperLedgerChains.shortLedgerRule(ink, w, Math.round(row), head, gap)) return false;
            if (i == 2 && (head.centerY() - row < .35f * gap || head.centerY() - row > .85f * gap)) return false;
        }
        return !Float.isFinite(LedgerLineEvidence.printedLedgerLine(ink, w, h, head, head.centerY(), gap, true));
    }

    // A short line between solo systems can match the following system's
    // ledger phase even though this head shares an upstem into the nearer row.
    private static boolean sharedSoloLedgerChord(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, Component head, Staff upper, Staff lower,
            List<Staff> staffs, List<Component> heads) {
        return sharedSoloLedgerChord(labels, prepared, source, width, height, head,
                upper, lower, staffs, heads, false);
    }

    private static boolean sharedSoloLedgerChord(byte[] labels, byte[] prepared, byte[] source,
            int width, int height, Component head, Staff upper, Staff lower,
            List<Staff> staffs, List<Component> heads, boolean locallyNearer) {
        float gap = upper.gap, depth = head.centerY() - upper.bottom;
        if (gap < 7 || depth < gap * 1.65f || depth > gap * 3.5f
                || !locallyNearer && lower.top - head.centerY() < depth || Math.abs(gap - lower.gap) > gap * .18f
                || head.area() < gap * gap * .5f || !plausibleHead(head, gap)
                || attachedStemReach(labels, width, height, head, gap, true) < gap * .75f
                || attachedStemReach(labels, width, height, head, gap, false) >= gap * .45f
                || UpperLedgerChains.labeledLedgerOwner(labels, prepared, width, height, staffs, head) != null) return false;
        Component partner = null;
        for (var peer : heads) {
            float span = head.centerY() - peer.centerY();
            if (span < gap || span > gap * 3.5f || Math.abs(peer.centerX() - head.centerX()) > gap * .3f
                    || peer.area() < gap * gap * .5f || !plausibleHead(peer, gap)) continue;
            if (partner != null) return false;
            partner = peer;
        }
        if (partner == null) return false;
        float[] local = ownedHeadPitch(labels, prepared, width, height, upper, partner);
        if (partner.centerY() > local[0] + local[1] * .75f || partner.centerY() < local[0] - local[1] * 4
                || staffForHead(labels, prepared, width, height, staffs, partner) != upper) return false;
        boolean a = provedSharedUpstem(prepared, width, height, partner, head, gap);
        boolean b = provedSharedUpstem(source, width, height, partner, head, gap);
        return a && b || (a || b) && joinedContinuationChord(prepared, source, width, height, partner, head, gap);
    }

    private static boolean joinedContinuationChord(byte[] prepared,byte[] source,int width,int height,
            Component upper,Component lower,float gap) {
        int[] tip=StemAttachmentEvidence.attachedRawStem(prepared,width,height,upper,gap,2,170);
        int[] rawTip=StemAttachmentEvidence.attachedRawStem(source,width,height,upper,gap,2,170);
        if(tip==null||rawTip==null||tip[2]!=-1||rawTip[2]!=-1
                || Math.abs(tip[0]-rawTip[0])>gap*.16f || Math.abs(tip[1]-rawTip[1])>gap*.45f
                || upper.centerY()-Math.max(tip[1],rawTip[1])<gap*.8f) return false;
        int start=Math.round((tip[0]+rawTip[0])*.5f);
        if(Math.abs(start-upper.maxX())>gap*.42f || start<=upper.centerX())return false;
        int top=Math.round(upper.centerY()+gap*.38f),bottom=Math.round(lower.centerY()-gap*.35f);
        int reach=Math.round(gap*.3f);
        for(int x=start-reach;x<=start+reach;x++) {
            if(Math.abs(x-lower.maxX())>gap*.42f || x<=lower.centerX())continue;

            if(OmrMeasurePostProcessor.joinedStroke(prepared,source,width,start,x,top,bottom,gap,.63f)
                    || OmrMeasurePostProcessor.joinedStroke(prepared,source,width,start,x,top,bottom,
                            gap,.80f,Math.round(gap*.67f))) return true;

        }
        return false;
    }

    // Keep the physical roster and bar grid fixed. Linear regional seeds can miss
    // both staves by several spaces near a curled page edge.
    private static void continueEnsembleStaff(Staff staff, byte[] gray, byte[] raw, int width, int height) {
        if (staff.count < 3 || staff.index != staff.count - 1 || !staff.printedSlope || staff.printedPhase
                || staff.pitchTrack == null || staff.clipped != null || staff.gap < 9 || staff.gap > 30) return;
        var measured = followPrintedRows(staff, gray, width, height);
        if (measured == null || !confirmsPairEdge(raw, width, height, width*.5f, measured.at(width*.5f))) return;
        for (int station = 14; station >= 12; station--) {
            float x = width * station / 16f;
            if (!measured.verifiedAt(x) || staff.pitchTrack.verifiedAt(x)) continue;
            float[] point = measured.at(x);
            float inner = x - width / 16f;
            if (Math.abs(staff.pitchTrack.at(x)[0] - point[0]) < staff.gap * .32f
                    || !confirmsPairEdge(raw, width, height, x, point)
                    || !confirmsPairEdge(raw, width, height, inner, measured.at(inner))) continue;
            float edge = x + width / 32f;
            float[] expected = measured.at(edge);
            float[] fit = PrintedDirectionStaff.printedRules(gray, width, height, edge, expected[0], expected[1]);
            if (fit != null && Math.abs(fit[0] - expected[0]) <= .35f * staff.gap
                    && Math.abs(fit[1] - expected[1]) <= .08f * staff.gap
                    && confirmsPairEdge(raw, width, height, edge, fit)) {
                fit = new float[]{edge, fit[0], fit[1]};
            } else fit = null;
            staff.pitchTrack = staff.pitchTrack.continuePrintedTail(measured, width * .5f, x, fit);
            break;
        }
    }

    static void followCurvedEnsemble(List<Staff> staffs, List<MeasureRegion> measures,
            byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) width * height) return;
        followCurvedPairs(staffs, gray, raw, width, height);
        for (var staff : staffs) {
            if (staff.count == 1 && staff.pitchTrack != null)
                staff.pitchTrack = staff.pitchTrack.extendOpening(gray, raw, width, height);
        }
        for (var staff : staffs) {
            boolean shifted = staff.printedPhase && staff.pitchTrack == null
                    && Math.abs(staff.pitchBottom - staff.bottom) >= .3f * staff.gap
                    && Math.abs(staff.pitchBottom - staff.bottom) <= .65f * staff.gap;
            boolean straight = staff.printedSlope && !staff.printedPhase && staff.pitchTrack != null
                    && !staff.pitchTrack.verified();
            boolean projected = staff.count == 1 && staff.clipped == null && staff.provedContinuation == null
                    && (shifted || straight);
            if (!projected && (staff.count < 3 || !staff.printedSlope || staff.printedPhase || staff.clipped != null
                    || staff.pitchTrack == null || staff.pitchTrack.verified())) continue;
            float mid = (staff.top + staff.bottom) * .5f / height;
            int start = width, end = 0;
            for (var bar : measures)
                if (bar.top() < mid && bar.bottom() > mid) {
                    start = Math.min(start, Math.round(bar.left() * width));
                    end = Math.max(end, Math.round(bar.right() * width));
                }
            if (projected) {
                var tail = CurvedStaffTrack.projectedTail(gray, raw, width, height, end,
                        staff.pitchBottom, staff.pitchGap, staff.pitchSlope, staff.pitchTrack);
                if (tail != null) staff.pitchTrack = tail;
                continue;
            }
            staff.pitchTrack = staff.pitchTrack.ensembleOpening(gray, raw, width, height, start);
            staff.pitchTrack = CurvedStaffTrack.ensembleTail(gray, raw, width, height, end, staff.gap, staff.pitchTrack);
        }
    }

    private static void followCurvedPairs(List<Staff> staffs, byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) width * height) return;
        for (var staff : staffs) continueEnsembleStaff(staff, gray, raw, width, height);
        for (int i = 1; i < staffs.size(); i++) {
            Staff upper = staffs.get(i - 1), lower = staffs.get(i);
            if (!linearPairMember(upper, 0) || !linearPairMember(lower, 1)) continue;
            StaffPitchTrack a = followPrintedRows(upper, gray, width, height);
            if (a == null) continue;
            StaffPitchTrack b = followPrintedRows(lower, gray, width, height);
            if (b == null) continue;
            for (float x : new float[]{width * .8125f, width * .1875f}) {
                if (!a.verifiedAt(x) || !b.verifiedAt(x)) continue;
                float[] u = a.at(x), v = b.at(x);
                float du = u[0] - upper.bottom, dv = v[0] - lower.bottom;
                if (du * dv <= 0 || Math.abs(du) < upper.gap * 1.5f || Math.abs(dv) < lower.gap * 1.5f
                        || Math.abs(du - dv) > 3 * Math.max(u[1], v[1])
                        || v[0] - u[0] < 6 * v[1]) continue;
                float inner = x < width * .5f ? width * .25f : width * .75f;
                if (!confirmsPairEdge(raw, width, height, inner, a.at(inner))
                        || !confirmsPairEdge(raw, width, height, inner, b.at(inner))
                        || !confirmsPairEdge(raw, width, height, x, u)
                        || !confirmsPairEdge(raw, width, height, x, v)) continue;
                upper.bowedPair = a;
                lower.bowedPair = b;
                break;
            }
        }
    }

    private static boolean linearPairMember(Staff staff, int index) {
        return staff.count == 2 && staff.index == index && staff.printedSlope && !staff.printedPhase
                && staff.clipped == null && staff.gap >= 9 && staff.gap <= 32
                && staff.pitchTrack != null && !staff.pitchTrack.verified();
    }

    static boolean confirmsPairEdge(byte[] raw, int width, int height, float x, float[] local) {
        float[] check = PrintedDirectionStaff.printedRules(raw, width, height, x, local[0], local[1]);
        return check != null && Math.abs(check[0] - local[0]) <= local[1] * .25f
                && Math.abs(check[1] - local[1]) <= local[1] * .08f;
    }

    static StaffPitchTrack followPrintedRows(Staff staff, byte[] gray, int width, int height) {
        float gap = staff.gap, center = width * .5f;
        if (width < 60 * gap) return null;
        float[] anchor = null;
        for (int k = 0; k <= 10; k++) {
            int offset = (k + 1) / 2 * (k % 2 == 0 ? 1 : -1);
            float[] r = PrintedDirectionStaff.printedRules(gray, width, height, center,
                    staff.bottom + offset * gap * .36f, gap);
            if (r == null || Math.abs(r[1] - gap) > .1f * gap || Math.abs(r[0] - staff.bottom) > 1.8f * gap)
                continue;
            if (anchor != null && Math.abs(r[0] - anchor[0]) > .32f * gap) return null;
            anchor = r;
        }
        if (anchor == null) return null;
        var points = new ArrayList<float[]>();
        points.add(new float[]{center, anchor[0], anchor[1]});
        for (int direction : new int[]{-1, 1}) {
            float lastX = center, bottom = anchor[0], spacing = anchor[1], slope = 0;
            int count = 0;
            // If the outer station falls in the margin, try half a window inward.
            for (int station = 1; station <= 7; station++) {
                if (station == 7 && Math.abs(lastX - center) >= width * .375f) break;
                float x = center + direction * (station == 7 ? 5.5f : station) * width / 16;
                float prediction = bottom + slope * (x - lastX);
                for (int k = 0; k <= 10; k++) {
                    int offset = (k + 1) / 2 * (k % 2 == 0 ? 1 : -1);
                    float[] local = PrintedDirectionStaff.printedRules(gray, width, height, x,
                            prediction + offset * spacing * .34f, spacing);
                    if (local == null || Math.abs(local[1] - spacing) > .075f * spacing
                            || Math.abs(local[1] - gap) > .15f * gap) continue;
                    float incline = (local[0] - bottom) / (x - lastX);
                    if (Math.abs(incline) > .18f || count > 0 && Math.abs(incline - slope) > .075f) continue;
                    slope = incline;
                    lastX = x;
                    bottom = local[0];
                    spacing = local[1];
                    points.add(new float[]{x, bottom, spacing});
                    count++;
                    break;
                }
            }
            if (count < 3) return null;
        }
        if (points.size() < 8) return null;
        points.sort(Comparator.comparingDouble(p -> p[0]));
        return StaffPitchTrack.fromVerifiedSamples(points);
    }

    // A curved system can depart several spaces from its nominal pitch track.
    // Compare the rest to the same measured rules as pitch, at the rest's column.
    static boolean restSharesStemVoice(Staff owner, ScoreRestEvent rest, List<MeasureRegion> measures,
            int width, int height, float middle, float gap, int direction) {
        if (owner.bowedPair != null && owner.index == rest.staffIndex() && owner.count == rest.staffCount()) {
            var bar = measures.get(rest.measureIndex());
            float x = width * (bar.left() + (bar.right() - bar.left()) * rest.positionInMeasure());
            if (curvedPairAt(owner, x)) {
                float[] fit = owner.bowedPair.at(x);
                gap = fit[1];
                middle = fit[0] - 2 * gap;
            }
        }
        return WrittenRestAttackOwnership.restSharesStemVoice(rest.pageY() * height, middle, gap, direction);
    }

    // Each local fit uses both sides of its center. Stay inside its sampled ink.
    static boolean curvedPairAt(Staff staff, float x) {
        var track = staff.bowedPair;
        return track != null && (track.verifiedAt(x) || track.verifiedAt(x - 1.5f * staff.gap)
                || track.verifiedAt(x + 1.5f * staff.gap));
    }

    // A sloping short rule can disappear from a horizontal run test. On dark
    // paper check contrast on either side of the stroke and beyond both ends.
    static boolean curvedLedgerChain(byte[] prepared, byte[] raw, int width, int height,
            Component head, Staff owner, Staff local) {
        if (!curvedPairAt(owner, head.centerX()) || prepared == raw || !sameRaster(prepared, raw)) return false;
        float gap = local.gap, x = head.centerX();
        float distance = (local.top - head.centerY()) / gap;
        if (distance < 1.8f || distance > 4.22f || x < 2 * gap || x + 2 * gap >= width
                || head.centerY() < gap || local.top >= height) return false;
        int depth = (int) Math.floor(distance + .65f);
        if (depth < 3 && (attachedRawStem(prepared, width, height, head, gap, 1, 170, 3, null, 1.2f) == null
                || attachedRawStem(raw, width, height, head, gap, 1, 170, 3, null, 1.2f) == null)) return false;
        float slope = localIncline(owner.bowedPair, x, gap);
        for (int k = 1; k < depth; k++) {
            float expected = local.top - gap * k;
            boolean adjacent = depth >= 3 && k == depth - 1;
            if (!inclinedRule(prepared, width, Math.round(x), expected, gap, slope, adjacent)
                    || !inclinedRule(raw, width, Math.round(x), expected, gap, slope, adjacent)) return false;
        }
        return true;
    }

    static float localIncline(StaffPitchTrack track, float x, float gap) {
        return (track.at(x + gap)[0] - track.at(x - gap)[0]) / (2 * gap);
    }

    private static boolean inclinedRule(byte[] ink, int width, int x, float expected,
            float gap, float slope, boolean adjacent) {
        int flank = Math.round(.48f * gap), radius = Math.round(.61f * gap);
        for (int y = Math.round(expected - .3f * gap); y <= Math.round(expected + .3f * gap); y++) {
            int count = 0, contrast = 0, sum = 0;
            for (int dx = -radius; dx <= radius; dx++) {
                int p = (y + Math.round(slope * dx)) * width + x + dx;
                int tone = ink[p] & 255;
                if (tone >= 175) continue;
                count++;
                sum += tone;
                // The head can cover the upper flank of the nearest ledger.
                if ((adjacent || (ink[p - flank * width] & 255) > tone + 34)
                        && (ink[p + flank * width] & 255) > tone + 34) contrast++;
            }
            if (count < radius * 1.8f || contrast < radius) continue;
            int ends = 0;
            for (int dir : new int[]{-1, 1}) {
                for (int dx = radius + 1; dx <= Math.round(gap * 1.45f); dx++) {
                    int p = (y + Math.round(slope * dx * dir)) * width + x + dx * dir;
                    if ((ink[p] & 255) > sum / count + 40) {
                        ends++;
                        break;
                    }
                }
            }
            if (ends == 2) return true;
        }
        return false;
    }

    // Opposed voices can shorten both stems. Do not treat ledger wings,
    // a tie or a detached articulation as a flag at an isolated bare tip.
    static boolean shortOutsideVoices(byte[] gray, byte[] raw, int w, int h,
            Component head, List<Component> heads, float gap) {
        if (heads == null || gray == raw || !sameRaster(gray, raw) || gap < 10 || gap > 28
                || head.area() < .60f*gap*gap) return false;
        for (Component peer : heads) {
            if (peer == head || Math.abs(peer.centerX() - head.centerX()) > .35f*gap) continue;
            float dy = peer.centerY() - head.centerY();
            if (Math.abs(dy) < 3.3f*gap || Math.abs(dy) > 7*gap || peer.area() < .60f*gap*gap) continue;
            int dir = dy > 0 ? -1 : 1;
            if (bareOutsideTip(gray,raw,w,h,head,gap,dir)
                    && bareOutsideTip(gray,raw,w,h,peer,gap,-dir)) return true;
        }
        return false;
    }

    static boolean bareOutsideTip(byte[] gray, byte[] raw, int w, int h,
            Component head, float gap, int dir) {
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        if (x < 2*gap || x >= w-2*gap || y < 3*gap || y >= h-3*gap) return false;
        int reach = Math.round(1.45f*gap), count = 0, clear = 0, shared = 0, bare = 0;
        for (int d = Math.round(.94f*gap); d < 2.85f*gap; d++) {
            int p = (y+dir*d)*w+x, lo = reach, hi = -reach;
            boolean solid = false;
            for (int i = -reach; i <= reach; i++) {
                int q = p-dir*i;
                if ((gray[q]&255) >= 145 && (raw[q]&255) >= 113) continue;
                lo = Math.min(lo,i);
                hi = Math.max(hi,i);
                if (i >= .2f*gap && i <= .9f*gap && (gray[q]&255) < 145 && (raw[q]&255) < 135)
                    solid = true;
            }
            if (hi < lo) {
                if (bare < .38f*gap || count < .78f*gap || shared < .8f*count) return false;
                if (++clear >= .20f*gap) return true;
            } else {
                if (clear > 0 || hi < .2f*gap || hi > .95f*gap) return false;
                // A tie may enter from the left, below the upstem tip.
                if (hi-lo > .38f*gap && (dir > 0 || !solid)) return false;
                bare = hi-lo <= .38f*gap ? bare+1 : 0;
                if (solid) shared++;
                count++;
            }
        }
        return false;
    }

    // The lower head of a chord may leave too little shaft below it for
    // ordinary stem detection. Trace the full downstem from the upper head.
    private static boolean shortChordDownstem(byte[] gray, byte[] raw, int w, int h,
            Component head, List<Component> heads, float gap) {
        if (heads == null || gray == raw || !sameRaster(gray,raw) || gap < 10 || gap > 26
                || head.area() < .60f*gap*gap || !bareOutsideTip(gray,raw,w,h,head,gap,1)) return false;
        for (var upper : heads) {
            if (Math.abs(upper.centerX()-head.centerX()) > .28f*gap || upper.area() < .60f*gap*gap
                    || head.centerY()-upper.centerY() < 1.5f*gap || head.centerY()-upper.centerY() > 2.5f*gap)
                continue;
            int[] shaft = attachedRawStem(gray,w,h,upper,gap);
            if (shaft != null && shaft[2] == 1 && shaft[1]-head.centerY() >= 1.7f*gap
                    && shaft[1]-head.centerY() <= 2.7f*gap && head.centerX()-shaft[0] >= .25f*gap
                    && head.centerX()-shaft[0] <= .95f*gap
                    && StemAttachmentEvidence.shaftBetween(gray,w,h,upper,head,shaft[0],gap)
                    // Shaded paper can be darker than the fixed shaft threshold.
                    && ShadedLedgerRule.shaftBetween(raw,w,shaft[0],upper.centerY()+.52f*gap,
                            head.centerY()-.50f*gap,gap,.75f)) return true;
        }
        return false;
    }

    // Opposed voices a fourth apart can put a descending beam and the
    // start of a tie beside an independent, short, bare upward stem.
    private static boolean bareOpposedUpstem(byte[] gray, byte[] raw, int w, int h,
            Component head, List<Component> heads, float gap) {
        if (gray == raw || !sameRaster(gray,raw) || heads == null || !(gap >= 9 && gap <= 30)
                || head.area() < .65f*gap*gap) return false;
        Component lower = null;
        for (var peer : heads) {
            if (peer == head || Math.abs(peer.centerX()-head.centerX()) > .35f*gap
                    || peer.area() < .65f*gap*gap || peer.centerY() < head.centerY()+1.32f*gap
                    || peer.centerY() > head.centerY()+1.72f*gap) continue;
            if (lower != null) return false;
            lower = peer;
        }
        if (lower == null) return false;
        int[] a = bareOpposedTips(gray,w,h,head,lower,gap);
        if (a == null) return false;
        int[] b = bareOpposedTips(raw,w,h,head,lower,gap);
        return b != null && Math.abs(a[0]-b[0]) <= .18f*gap && Math.abs(a[1]-b[1]) <= .23f*gap;
    }

    private static int[] bareOpposedTips(byte[] ink, int w, int h, Component head, Component lower, float g) {
        int[] up = SingleShaftChords.directionalVoiceShaft(ink,w,h,head,g,-1,150,2f);
        if (up == null || head.centerY()-up[1] > 2.76f*g) return null;
        int x = up[0], y = up[1], radius = Math.round(.68f*g), hub = Math.round(.22f*g);
        if (x < radius || x+radius >= w || y < .25f*g) return null;
        for (int row=y-Math.round(.18f*g); row<=y+.82f*g; row++)
            for (int dx=-radius; dx<=radius; dx++)
                if (Math.abs(dx)>hub && (ink[row*w+x+dx]&255)<128) return null;
        int[] down = SingleShaftChords.directionalVoiceShaft(ink,w,h,lower,g,1,150,2.25f);
        return down != null && x-down[0] > .8f*g ? up : null;
    }

    static int refineStemBeams(int count, boolean unpitched, Staff staff, Staff rhythmStaff,
            int upperStep, boolean splitHalf, byte[] gray, byte[] raw, int w, int h,
            Component head, List<Component> heads, float gap) {
        if (unpitched || count == 0) return count;
        if (count <= 2 && !splitHalf && staff.count == 2 && staff.index == 0
                && Math.abs(head.centerY()-staff.top) < 1.15f*gap
                && bareOpposedUpstem(gray,raw,w,h,head,heads,gap)) return 0;
        if (count == 1 && staff.count <= 2 && staff.index == 0 && gray != raw
                && Math.abs(staff.top - head.centerY() - 3*gap) < .85f*gap) {
            // Quantize both planes together so a subpixel fit cannot move
            // one edge of the sampling band onto a neighboring rule.
            float pitch = Math.round(gap * 4) * .25f;
            if (PlainQuarterShaftInk.ledgerStem(gray,w,h,head.centerX(),head.centerY(),pitch,3)
                    && PlainQuarterShaftInk.ledgerStem(raw,w,h,head.centerX(),head.centerY(),pitch,3)) return 0;
        }
        if (staff.count == 1) {
            if (count <= 2 && (head.centerY() < staff.top+gap || head.centerY() > staff.bottom-gap)
                    && shortOutsideVoices(gray,raw,w,h,head,heads,gap)) return 0;
            if (count == 3 && hasThinThirdRail(gray, raw, w, h, head, heads, gap)) return 2;
            if (count == 1 && shortBareOpposedDownstem(gray, raw, w, h, head, rhythmStaff, heads)) return 0;
        }
        if (!splitHalf && count == 1 && staff.count == 2 && staff.index == 0
                && shortChordDownstem(gray,raw,w,h,head,heads,gap)) return 0;
        if (!splitHalf && staff.count == 2 && staff.index == 0 && upperStep == 12 && count > 0
                && StaffLocalRules.bareCompactUpstem(gray, raw, w, h,
                        Math.round(head.centerX()), Math.round(head.centerY()), gap)) return 0;
        return count;
    }

    // A projected tangent on a bowed system can land several spaces away.
    // Use the unprojected staff only as a seed and require the same five rules
    // in the source and prepared planes before accepting any ledger proof.
    static float[] unprojectedUpperRules(Staff owner, Component head,
            byte[] gray, byte[] raw, int w, int h, float projected) {
        float g = owner.pitchGap, x = head.centerX();
        float drift = projected-owner.pitchBottom;
        if (!(g >= 10 && g <= 29 && drift >= 1.5f*g && drift <= 4*g
                && head.centerY() < owner.pitchBottom-4.7f*g && head.centerY() > owner.pitchBottom-7*g)
                || owner.pitchTrack != null && owner.pitchTrack.verifiedAt(x)
                || gray == raw || !sameRaster(gray,raw)) return null;
        var a = PrintedDirectionStaff.printedRules(gray,w,h,x,owner.pitchBottom,g);
        if (a == null || Math.abs(a[0]-owner.pitchBottom) > .7f*g) return null;
        var b = PrintedDirectionStaff.printedRules(raw,w,h,x,owner.pitchBottom,g);
        return b != null && Math.abs(a[0]-b[0]) < .13f*g && Math.abs(a[1]-b[1]) < .045f*g ? a : null;
    }

    // When two systems are close, the nearest rule can belong to the
    // preceding staff. Verify three short ledgers and the downstem entering
    // the next staff before retaining a filled head over that staff.
    static boolean descendingThirdLedger(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float cx, float cy, float top, float gap) {
        float g = (top-cy)/3;
        if (labels == null || labels.length != (long)w*h || gray == raw || !sameRaster(gray,raw)
                || gray.length != labels.length || !(g >= 10 && g <= 26 && g > .88f*gap && g < 1.16f*gap
                && cx > 3*g && cx+3*g < w && cy > 2*g && top+2*g < h)
                || !FilledSparseBeamHead.completeInterior(gray,w,h,cx,cy,g)
                || !FilledSparseBeamHead.completeInterior(raw,w,h,cx,cy,g)) return false;
        int x = Math.round(cx), y = Math.round(cy), span = Math.round(.46f*g);
        for (int i = 0; i <= 3; i++) {
            float row = cy+i*g;
            float a = LedgerLineEvidence.ledgerLineInStaffFrame(gray,w,h,x,x-span,x+span,row,g,i<3,160,0);
            float b = LedgerLineEvidence.ledgerLineInStaffFrame(raw,w,h,x,x-span,x+span,row,g,i<3,160,0);
            if (!(Math.abs(a-row) < .24f*g && Math.abs(a-b) < .1f*g)) return false;
        }
        int end = Math.round(top+.55f*g);
        for (int col = x-Math.round(.8f*g); col <= x-.4f*g; col++) {
            int dark = 0, shaft = 0;
            for (int row = y; row <= end; row++) {
                int p = row*w+col;
                if ((gray[p]&255) < 155 && (raw[p]&255) < 155) {
                    dark++;
                    if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) shaft++;
                }
            }
            if (dark >= .92f*(end-y+1) && shaft >= .55f*(end-y+1)) return true;
        }
        return false;
    }

    // A small independent upper voice can sit farther from its companion
    // than the two heads of a shared-stem dyad. Establish its own shaft
    // and the short ledger stack before the outer-head admission filter.
    static int pairedTrebleLedger(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component upper, Staff physical, Staff owner, List<Component> heads) {
        int shared = upperLedgerStep(gray, raw, w, h, upper, physical, owner, heads);
        if (shared == 0 && owner.count == 2 && owner.index == 0
                && (physical.bottom < upper.centerY() || physical.top > upper.centerY())
                && upper.centerY() < owner.top - 2.4f*owner.pitchGap
                && upper.area() >= .85f*owner.pitchGap*owner.pitchGap
                && descendingThirdLedger(labels,gray,raw,w,h,upper.centerX(),upper.centerY(),
                        staffRuleAt(owner,0,Math.round(upper.centerX()),w),owner.pitchGap)) return 14;
        if (shared != 0 || owner.count != 2 || owner.index != 0
                || gray == raw || !sameRaster(gray,raw)) return shared;
        float g = owner.pitchGap;
        int x = Math.round(upper.centerX()), y = Math.round(upper.centerY());
        if (!(g >= 10 && g <= 29 && y >= 2*g && x >= 2*g && x < w-2*g
                && upper.area() >= .38f*g*g && upper.area() <= g*g)) return 0;
        float depth = staffRuleAt(owner,0,x,w) - upper.centerY();
        if (depth > 2.8f*g) {
            var fit = unprojectedUpperRules(owner,upper,gray,raw,w,h,depth+upper.centerY()+4*g);
            if (fit == null) return 0;
            depth = fit[0]-4*fit[1]-upper.centerY();
        }
        if (!(depth >= 1.8f*g && depth <= 2.8f*g
                && stackedUpperLedger(labels, gray, raw, w, h, x, y, g))) return 0;
        Component lower = null;
        for (var head : heads) {
            float dy = head.centerY()-upper.centerY();
            if (Math.abs(head.centerX()-upper.centerX()) > .3f*g || dy < 1.55f*g || dy > 2.1f*g
                    || head.area() < 1.2f*upper.area()) continue;
            if (lower != null) return 0;
            lower = head;
        }
        if (lower == null) return 0;
        int first = y-Math.round(1.62f*g), last = y-Math.round(.46f*g);
        for (int col = x+Math.round(.12f*g); col <= x+.58f*g; col++) {
            int hits = 0;
            for (int p = first*w+col; p <= last*w+col; p += w) {
                for (int i = p-1; i <= p+1; i++) {
                    if ((gray[i]&255) < 145 && (raw[i]&255) < 145) {
                        hits++;
                        break;
                    }
                }
            }
            if (hits >= .9f*(last-first+1)) return 12;
        }
        return 0;
    }

    static boolean stackedUpperLedger(byte[] labels, byte[] gray, byte[] raw,
            int w, int h, int x, int y, float gap) {
        return stackedLedgerHead(labels,w,h,x,y,gap)
                && spreadUpperLedgers(gray,w,h,x,y,gap,13,false,true)
                && spreadUpperLedgers(raw,w,h,x,y,gap,13,false,true);
    }

    // Small heads above a full-size simultaneous attack can use shorter
    // ledger lines. The lower head must be independently labelled.
    private static boolean stackedLedgerHead(byte[] labels, int w, int h, int x, int y, float gap) {
        if (labels == null || labels.length != (long)w*h || !(gap >= 10 && gap <= 29)
                || x < gap || x >= w-gap || y < 0 || y >= h-3*gap) return false;
        int half = Math.round(.42f*gap), first = y+Math.round(1.6f*gap), last = y+Math.round(2*gap);
        int n = 0;
        for (int row = first; row <= last; row++)
            for (int i = row*w+x-half; i <= row*w+x+half; i++)
                if (labels[i] == OmrMeasurePostProcessor.NOTEHEAD) n++;
        return n >= .78f*(2*half+1)*(last-first+1);
    }

    // Some engravings spread ledger lines beyond the staff spacing. Count
    // short lines inward to the top rule before rounding a borderline pitch.
    static boolean spreadUpperLedgers(byte[] ink, int w, int h, int x, int y, float gap, int step) {
        return spreadUpperLedgers(ink, w, h, x, y, gap, step, false);
    }

    static boolean spreadUpperLedgers(byte[] ink, int w, int h, int x, int y, float gap, int step,
            boolean adjacentFlat) {
        return spreadUpperLedgers(ink, w, h, x, y, gap, step, adjacentFlat, false);
    }

    private static boolean spreadUpperLedgers(byte[] ink, int w, int h, int x, int y, float gap, int step,
            boolean adjacentFlat, boolean compact) {
        if (ink == null || !(gap >= 10 && gap <= 29) || ink.length != (long) w * h || step < 11
                || step > 13 && step != 15 || x < 2 * gap || x + 2 * gap >= w || y < gap
                || y + (step == 15 ? 4.65f : 3.2f) * gap >= h) return false;
        int radius = Math.round((compact ? .64f : step == 15 ? .84f : .88f) * gap), wing = Math.round(.16f * gap);
        // A space cannot contain a full ledger passing through the oval.
        if (step == 12) {
            int span = Math.round(.96f * gap);
            for (int j = -Math.round(.23f * gap); j <= .23f * gap; j++) {
                int dark = 0;
                for (int d = -span; d <= span; d++)
                    if ((ink[(y + j) * w + x + d] & 255) < 145) dark++;
                if (dark >= .94f * (2 * span + 1)) return false;
            }
        }
        float previous = 0;
        int first = (step - 1) & ~1;
        for (int rail = first; rail >= 8; rail -= 2) {
            float target = rail == first ? (step == 12 ? .56f : 0) : previous + 1.18f;
            float margin = rail == first ? .18f : .23f;
            if (compact && rail != first) {
                target = rail == 10 ? .88f : 2.28f;
                margin = rail == 10 ? .15f : .16f;
            }
            int lo = h, hi = -1;
            for (int row = y + Math.round((target - margin) * gap);
                    row <= y + Math.round((target + margin) * gap); row++) {
                int center = row * w + x;
                int left = 0, right = 0;
                for (int d = radius - wing; d <= radius + wing; d++) {
                    if ((ink[center - d] & 255) < 145) left++;
                    if ((ink[center + d] & 255) < 145) right++;
                }
                if (Math.min(left, right) <= wing) continue;
                int dark = 0;
                for (int d = -radius; d <= radius; d++)
                    if ((ink[center + d] & 255) < 145) dark++;
                if (dark < .81f * (2 * radius + 1)) continue;
                left = right = 0;
                for (int d = Math.round(1.42f * gap); d <= Math.round(1.90f * gap); d++) {
                    if (ledgerFlankDark(ink, center - d, w)) left++;
                    if (ledgerFlankDark(ink, center + d, w)) right++;
                }
                // A printed flat can occupy the left flank of its own head.
                // Keep both flanks mandatory for the inner ledger and staff.
                if (adjacentFlat && step == 13 && rail == first) left = 0;
                // A nearby barline can enter the short ledger's outer sampling window.
                // Discount only an uninterrupted post separated from the ledger by paper.
                if (step == 12 && rail == first && left <= .21f * gap && right > .21f * gap
                        && detachedLedgerPost(ink, w, center, gap)) right = 0;
                if (rail == 8 ? Math.min(left, right) < .22f * gap : Math.max(left, right) > .21f * gap)
                    continue;
                if (hi >= 0 && row > hi + 2) return false;
                lo = Math.min(lo, row);
                hi = row;
            }
            if (hi < lo || hi - lo > (step == 15 ? .50f : .46f) * gap) return false;
            float measured = ((lo + hi) * .5f - y) / gap;
            if (Math.abs(measured - target) > margin) return false;
            previous = measured;
        }
        return previous >= (step - 9) * .5f + .14f && previous <= (step - 9) * .5f + (step == 15 ? .68f : .48f);
    }

    private static boolean detachedLedgerPost(byte[] ink, int w, int center, float gap) {
        int paper = 0, post = 0;
        int reach = Math.round(.80f * gap);
        for (int d = Math.round(1.90f * gap); d >= Math.round(1.06f * gap); d--) {
            if (!ledgerFlankDark(ink, center + d, w)) {
                if (post > 0) paper++;
                continue;
            }
            if (paper > 0) break;
            int dark = 0;
            for (int row = -reach; row <= reach; row++)
                if ((ink[center + d + row * w] & 255) < 145) dark++;
            if (dark < .90f * (2 * reach + 1)) return false;
            post++;
        }
        return paper >= .08f * gap && post >= .13f * gap && post <= .52f * gap;
    }

    private static boolean ledgerFlankDark(byte[] ink, int p, int width) {
        return (ink[p] & 255) < 132 || (ink[p - width] & 255) < 132 || (ink[p + width] & 255) < 132;
    }

    // A sliver of staff ink plus the unprinted space between two marks
    // can form a model head. A hollow head still needs a lower rim.
    private static boolean paperBelowRule(Component head, byte[] gray, byte[] raw, int w, int h) {
        int dx = head.maxX() - head.minX() + 1, dy = head.maxY() - head.minY() + 1;
        if (dx < 6 || dy < 7 || dy > 28 || dx > dy || dx < .6f * dy
                || head.area() < .45f * dx * dy || head.area() > .85f * dx * dy
                || head.maxY() + 3 >= h || raw == null || gray == null || raw.length != gray.length) return false;
        return paperBelowRule(gray, w, head.minX(), head.minY(), dx, dy)
                && paperBelowRule(raw, w, head.minX(), head.minY(), dx, dy);
    }

    static boolean paperBelowRule(byte[] ink, int w, int x, int y, int dx, int dy) {
        int start = Math.round(.40f * dy), min = 255, max = 0;
        for (int row = start; row < dy; row++) {
            int p = (y + row)*w + x;
            for (int col = dx/4; col < dx - dx/4; col++) {
                int value = ink[p + col] & 255;
                if (value < 165) return false;
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
        }
        if (max - min > 30) return false;
        for (int startRow = 0; startRow <= dy; startRow += dy) {
            boolean rule = false;
            for (int row = startRow; row < startRow + 3; row++) {
                int p = (y + row)*w + x;
                int count = 0;
                for (int col = 0; col < dx; col++) if ((ink[p+col]&255) <= min - 40) count++;
                if (count == dx) rule = true;
            }
            if (!rule) return false;
        }
        return true;
    }

    // On a curled staff, both tips of one quarter rest can be labelled as separate
    // ovals. Check the entire turn before chord splitting or stem association.
    // A tall mask over an eighth rest can split into two false chord heads.
    // Verify the bulb, tail and underlying staff on both planes before splitting.
    private static boolean maskedEighth(Component a, List<Staff> staffs, byte[] gray, byte[] raw, int w, int h) {
        int width = a.maxX() - a.minX() + 1, height = a.maxY() - a.minY() + 1;
        if (height < width * 1.25f || a.area() > width * height * .65f || gray == raw
                || !sameRaster(gray, raw)) return false;
        var staff = nearestHeadStaff(staffs, a.centerY());
        if (staff == null || staff.count != 1) return false;
        float gap = staff.pitchGap;
        if (gap < 9 || gap > 24 || height < gap * 1.55f || height > gap * 2.15f
                || width < gap || width > gap * 1.55f
                || Math.abs(a.centerY() - (staff.pitchBottom - 1.5f * gap)) > .82f * gap) return false;
        int y0 = Math.round(a.centerY() + .5f * gap), x0 = Math.round(a.centerX());
        if (x0 < 2 * gap || x0 + 2 * gap >= w || y0 < 3 * gap || y0 + 3 * gap >= h) return false;
        int radius = Math.round(.22f * gap);
        for (int x = x0 - radius; x <= x0 + radius; x++)
            for (int y = y0 - radius; y <= y0 + radius; y++)
                if (OmrMeasurePostProcessor.isolatedEighthInk(gray, w, x, y, gap)
                        && OmrMeasurePostProcessor.isolatedEighthInk(raw, w, x, y, gap)
                        && FlaggedDyadRests.threeRestRules(gray, raw, w, x, y, gap, staff.pitchSlope, 1))
                    return true;
        return false;
    }

    private static void removeSplitRestTips(List<Component> heads, List<Staff> staffs,
            byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw || !sameRaster(gray, raw)) return;
        List<RestCrossing> crossings = new ArrayList<>();
        heads.removeIf(head -> {
            if (head.area() < 10 || head.area() > 320 || head.maxX() - head.minX() >= 24) return false;
            var owner = nearestHeadStaff(staffs, head.centerY());
            if (owner == null || owner.count != 1) return false;
            float g = owner.pitchGap;
            if (g < 9 || g > 24 || head.area() > .56f * g * g || head.area() < .10f * g * g
                    || head.maxX() - head.minX() + 1 > 1.22f * g) return false;
            // When a spacing estimate rounds below the tip height, measure the
            // printed rules locally before checking the stem or the turn.
            if (head.maxY() - head.minY() + 1 > g) {
                int x = Math.round(head.centerX());
                float top = staffRuleAt(owner, 0, x, w);
                if (head.maxY() - head.minY() + 1 > 1.12f * g || head.maxX() - head.minX() + 1 > .9f * g
                        || head.centerY() < top || head.centerY() > top + 1.35f * g) return false;
                float hint = top + 4.4f * g;
                var p = PrintedDirectionStaff.printedRules(gray, w, h, x, hint, 1.1f * g);
                if (p == null || p[1] < head.maxY() - head.minY() + 1 || p[1] > 1.22f * g) return false;
                var q = PrintedDirectionStaff.printedRules(raw, w, h, x, hint, 1.1f * g);
                if (q == null || Math.abs(p[0] - q[0]) > .18f * g || Math.abs(p[1] - q[1]) > .07f * g)
                    return false;
                g = p[1];
            }
            // A raised quarter rest can split into two vertical tips across
            // the top rule. Require the complete turn on both rasters.
            if (head.area() >= .2f * g * g && head.maxX() - head.minX() + 1 <= .8f * g
                    && head.maxY() - head.minY() + 1 >= .65f * g) {
                int x = Math.round(head.centerX());
                float top = staffRuleAt(owner, 0, x, w);
                if (head.centerY() > top + .23f * g && head.centerY() < top + 1.1f * g) {
                    if (attachedRawStem(gray, w, h, head, g) != null) return false;
                    for (var tip : heads) {
                        float dy = head.centerY() - tip.centerY();
                        if (dy < .7f * g || dy > 1.2f * g || Math.abs(tip.centerX() - x) > .28f * g
                                || tip.area() < .05f * g * g || tip.area() > .16f * g * g
                                || tip.maxX() - tip.minX() + 1 > .52f * g || tip.maxY() - tip.minY() + 1 > .68f * g)
                            continue;
                        if (printedQuarterTurn(gray, raw, w, h, x, Math.round((head.centerY() + tip.centerY()) / 2), g))
                            return true;
                    }
                }
            }
            if (head.maxY() - head.minY() + 1 > owner.pitchGap) return false;
            float step = (owner.pitchBottom - head.centerY()) / g;
            if (step < -.3f || step > 1.85f) return false;
            var crossing = restAboveTail(gray, raw, w, h, Math.round(head.centerX()), Math.round(head.centerY()), g);
            if (crossing == null) return false;
            crossings.add(crossing);
            return true;
        });
        if (crossings.isEmpty()) return;
        heads.removeIf(head -> {
            for (var c : crossings) {
                if (head.maxX() - head.minX() + 1 <= 1.2f * c.gap() && head.maxY() - head.minY() + 1 <= c.gap()
                        && head.area() <= .56f * c.gap() * c.gap() && c.coversBulb(head.centerX(), head.centerY())) return true;
                if (companionRest(head, c, gray, raw, w, h)) return true;
            }
            return false;
        });
    }

    // A second rest on the same rule can have an intact mask in a shadow.
    // Require independent ink on both rasters at the spacing of the first rest.
    private static boolean companionRest(Component head, RestCrossing c,
            byte[] gray, byte[] raw, int w, int h) {
        float dx = head.centerX() - c.x();
        int gap = c.gap();
        if (dx < 3.2f * gap || dx > 5.4f * gap || head.maxX() - head.minX() + 1 > 1.24f * gap
                || head.maxY() - head.minY() + 1 > 1.65f * gap || head.area() > .86f * gap * gap
                || head.area() < .17f * gap * gap || head.centerY() < c.y() - .85f * gap
                || head.centerY() > c.y() + .24f * gap || head.centerX() + 2 * gap >= w
                || c.y() < 2.5f * gap || c.y() + 2.5f * gap >= h) return false;
        return companionBulb(gray, raw, w, h, head.centerX(), head.centerY(), c);
    }

    static boolean companionBulb(byte[] gray, byte[] raw, int w, int h, float cx, float cy, RestCrossing c) {
        int gap = c.gap();
        float paper = FlaggedDyadRails.restPaper(raw, w, h, cx - gap, cx + gap, c.y(), gap);
        for (int x = Math.round(cx - .24f * gap); x <= cx + .34f * gap; x++)
            for (int y = c.y() - Math.round(.25f * gap); y <= c.y() + .25f * gap; y++)
                for (int scale = gap - 1; scale <= gap + 1; scale++)
                    if (RestCrossing.coversBulb(cx, cy, x, y, scale)
                            && OmrMeasurePostProcessor.isolatedEighthInk(gray, w, x, y, scale, 1, 0, raw, false)
                            && OmrMeasurePostProcessor.isolatedEighthInk(raw, w, x, y, scale, paper, 0, null, false)
                            && FlaggedDyadRests.threeRestRules(gray, raw, w, x, y, scale, 0, paper)) return true;
        return false;
    }

    static RestCrossing restAboveTail(byte[] gray, byte[] raw, int w, int h, int cx, int cy, float g) {
        if (cx < 2 * g || cx + 2 * g >= w || cy < 3.25f * g || cy + 2 * g >= h) return null;
        int low = Math.round(.9f * g), high = Math.round(1.14f * g);
        int near = Math.round(.3f * g), far = Math.round(.75f * g);
        for (int x = Math.round(cx - .08f * g); x <= Math.round(cx + .58f * g); x++) {
            for (int y = cy - near; y >= cy - far; y--) {
                int at = (y + near) * w + x - Math.round(.66f * near);
                if ((gray[at] & 255) >= 115 && (gray[at - 1] & 255) >= 115 && (gray[at + 1] & 255) >= 115)
                    continue;
                for (int gap = low; gap <= high; gap++) {
                    if (OmrMeasurePostProcessor.isolatedEighthInk(gray, w, x, y, gap, 1, 0, raw, false)
                            && OmrMeasurePostProcessor.isolatedEighthInk(raw, w, x, y, gap, 1, 0, null, false)
                            && FlaggedDyadRests.threeRestRules(gray, raw, w, x, y, gap, 0, 1)) return new RestCrossing(x, y, gap);
                }
            }
        }
        return null;
    }

    private static boolean lowerQuarterHook(Component head, List<Staff> staffs, byte[] labels,
            byte[] gray, byte[] raw, int w, int h) {
        var staff = nearestHeadStaff(staffs, head.centerY());
        if (staff == null || staff.count != 2 || staff.index != 1) return false;
        float g = staff.pitchGap;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        if (!(g >= 10 && g <= 25 && head.area() >= .18f*g*g && head.area() <= .39f*g*g
                && head.maxX()-head.minX()+1 <= .84f*g && head.maxY()-head.minY()+1 <= .92f*g
                && Math.abs(y-staffRuleAt(staff, 3, x, w)) <= .52f*g)) return false;
        if (!StaffRestSilhouette.lowerHook(labels,gray,raw,w,h,x,y,g)) return false;
        // The turn itself can be misread as a vertical stem through the
        // middle of the hook. A lateral shaft still belongs to a real note.
        var stem = attachedRawStem(gray,w,h,head,g);
        return stem == null || stem[2] == -1 && Math.abs(stem[0]-x) <= .2f*g && y-stem[1] < 3*g;
    }

    static void removeRestHeadAliases(List<Component> heads, List<Staff> staffs,
            byte[] gray, byte[] raw, int w, int h, byte[] labels) {
        removeRestHeadAliases(heads, staffs, gray, raw, w, h);
        if (gray != raw && sameRaster(gray, raw) && sameRaster(gray, labels))
            heads.removeIf(a -> lowerQuarterHook(a, staffs, labels, gray, raw, w, h));
    }

    private static void removeRestHeadAliases(List<Component> heads, List<Staff> staffs,
            byte[] gray, byte[] raw, int w, int h) {
        heads.removeIf(head -> paperBelowRule(head, gray, raw, w, h)
                || maskedEighth(head, staffs, gray, raw, w, h));
        removeSplitRestTips(heads, staffs, gray, raw, w, h);
        for (Staff owner : staffs) {
            if (owner.bowedPair == null) continue;
            var rejected = new java.util.HashSet<Component>();
            for (Component a : heads) {
                if (!curvedPairAt(owner, a.centerX())) continue;
                float[] fit = owner.bowedPair.at(a.centerX());
                float gap = fit[1], middle = fit[0] - 2 * gap;
                if (middle - a.centerY() < .36f * gap || middle - a.centerY() > .94f * gap
                        || !restTipSize(a, gap)) continue;
                for (Component b : heads) {
                    if (Math.abs(a.centerX() - b.centerX()) > .36f * gap
                            || b.centerY() - middle < .46f * gap || b.centerY() - middle > 1.1f * gap
                            || !restTipSize(b, gap)) continue;
                    if (printedQuarterTurn(gray, raw, w, h, Math.round((a.centerX() + b.centerX()) / 2),
                            Math.round(middle), gap)) {
                        rejected.add(a);
                        rejected.add(b);
                        if (owner.curvedQuarters == null) owner.curvedQuarters = new ArrayList<>();
                        owner.curvedQuarters.add(new float[]{(a.centerX() + b.centerX()) / 2, middle, gap});
                        break;
                    }
                }
            }
            if (!rejected.isEmpty()) heads.removeAll(rejected);
        }
    }

    private static boolean restTipSize(Component c, float gap) {
        return c.maxX() - c.minX() + 1 <= 1.18f * gap && c.maxY() - c.minY() + 1 >= .95f * gap && c.maxY() - c.minY() + 1 <= 1.6f * gap
                && c.area() >= .35f * gap * gap && c.area() <= .86f * gap * gap;
    }

    static boolean printedQuarterTurn(byte[] gray, byte[] raw, int w, int h, int x, int y, float gap) {
        int r = (int) Math.ceil(2.6f * gap), size = 2 * r + 1;
        if (x < r || x + r >= w || y < r || y + r >= h) return false;
        byte[] patch = null;
        for (int dy = -Math.round(.24f * gap); dy <= .24f * gap; dy++) {
            for (float scale : new float[]{1f, .95f, .9f}) {
                float spacing = scale * gap;
                int found = RepeatedQuarterRests.find(gray, w, h, x, y + dy, spacing);
                if (found < 0) continue;
                if (patch == null) {
                    // Estimate the paper locally so shadow cannot fill the counters.
                    int paper = 0;
                    for (int i = -r; i <= r; i++)
                        paper = Math.max(paper, raw[(y + i) * w + x - r] & 255);
                    if (paper < 95) return false;
                    patch = new byte[size * size];
                    for (int j = 0; j < size; j++)
                        for (int i = 0; i < size; i++) {
                            int value = raw[(y - r + j) * w + x - r + i] & 255;
                            patch[j * size + i] = (byte) Math.min(255, value * 255 / paper);
                        }
                }
                int other = RepeatedQuarterRests.find(patch, size, size, r, r + dy, spacing);
                if (other >= 0 && Math.abs(other - r - (found - x)) <= .12f * gap) return true;
            }
        }
        return false;
    }

    static Staff ownershipFrame(Staff staff, byte[] gray, int width, int height, Component head) {
        float x = head.centerX();
        var inside = OpeningStaffRecovery.displacedInterior(staff, head);
        if (inside != null) return new Staff(inside[0] - 4 * inside[1], inside[0], inside[1]);
        // A measured opening can bend outside the nominal ledger window.
        // Use it during admission as well as later pitch arbitration.
        if (staff.recoveredOpeningFrame != null) {
            var opening = staff.recoveredOpeningFrame.recoveredOpening.pitch().at(x);
            if (opening != null) {
                var owned = new Staff(opening[0] - 4 * opening[1], opening[0], opening[1]);
                owned.index = staff.index;
                owned.count = staff.count;
                return owned;
            }
        }
        // A recovered ending extends only at its registered height. The old
        // straight frame can otherwise claim heads from the adjacent row.
        var closing = staff.recoveredClosingFrame;
        if (closing != null && closing.right - closing.recoveredClosing.formerRight() > staff.gap * 8) {
            var local = closing.recoveredClosing.pitch().at(x);
            if (local != null) {
                var owned = new Staff(local[0] - 4 * local[1], local[0], local[1]);
                owned.count = staff.count;
                owned.index = staff.index;
                return owned;
            }
        }
        float[] phase=verifiedContinuationPhase(staff,x,width);
        if(phase!=null && staff.provedContinuation.continuationOwnsStaff) {
            var owned=new Staff(phase[0]-4*phase[1],phase[0],phase[1]);
            owned.index=staff.index;
            owned.count=staff.count;
            return owned;
        }
        if (curvedPairAt(staff, x)) {
            var fit = staff.bowedPair.at(x);
            var local = new Staff(fit[0] - 4 * fit[1], fit[0], fit[1]);
            local.index = staff.index;
            local.count = staff.count;
            return local;
        }
        if (staff.clipped != null || staff.pitchTrack == null || !staff.pitchTrack.verifiedAt(x))
            return staff;
        Staff local = EnsembleKeySignatures.headerPrintedFrame(staff, x);
        if (local != staff) {
            float gap = staff.pitchGap;
            float reference = staff.pitchBottom + staff.pitchSlope * (x - width * .5f);
            // A verified track can still follow the wrong phase at a crowded edge.
            // Keep a complete independently printed group, as pitch recovery does.
            if (staff.printedPhase && (Math.abs(local.bottom - reference) >= gap * .20f
                            || Math.abs(local.gap - gap) >= gap * .08f)
                    && gray != null && head.centerY() >= Math.min(local.top, staff.top) - gap * 8
                    && head.centerY() <= Math.max(local.bottom, staff.bottom) + gap * 8) {
                float[] anchor = PrintedDirectionStaff.printedRules(gray, width, height, x, reference, gap);
                if (!PrintedPitchSteps.samePrintedPhase(anchor, reference, gap)) {
                    float[] before = PrintedPitchSteps.nearbyPrintedPhase(gray, width, height, head.minX(), reference, gap, -1);
                    float[] after = PrintedPitchSteps.nearbyPrintedPhase(gray, width, height, head.maxX(), reference, gap, 1);
                    if (before != null && after != null && Math.abs(before[0] - after[0]) <= gap * .14f)
                        anchor = new float[]{(before[0] + after[0]) * .5f, (before[1] + after[1]) * .5f};
                }
                if (PrintedPitchSteps.samePrintedPhase(anchor, reference, gap))
                    local = new Staff(anchor[0] - anchor[1] * 4, anchor[0], anchor[1]);
            }
            local.index = staff.index;
            local.count = staff.count;
        }
        return local;
    }

    private static Staff coveredContinuationStaff(List<Staff> staffs, int width,int height,Component head) {
        Staff owner=null;
        float x=head.centerX()/width,y=head.centerY()/height;
        for(var staff:staffs) {
            if(staff.producedRegions==null || staff.producedRegions.isEmpty())continue;
            var phase=verifiedContinuationPhase(staff,head.centerX(),width);
            if(phase==null || head.centerY() < phase[0]-4*phase[1] || head.centerY() > phase[0])continue;
            boolean physicalBar=false;
            for(var bar:staff.producedRegions.keySet()) {
                if(x>=bar.left()&&x<=bar.right()&&y>=bar.top()&&y<=bar.bottom()) {
                    physicalBar=true;
                    break;
                }
            }
            if(!physicalBar)continue;
            if(owner!=null)return null;
            owner=staff;
        }
        return owner;
    }

    private static Staff nearestHeadStaff(List<Staff> staffs, byte[] gray, int width, int height, Component head) {
        Staff provedOwner = coveredContinuationStaff(staffs, width, height, head);
        if (provedOwner != null) return provedOwner;
        Staff best = null, frame = null;
        float distance = Float.MAX_VALUE;
        for (Staff staff : staffs) {
            Staff local = ownershipFrame(staff, gray, width, height, head);
            float candidate = head.centerY() < local.top ? local.top - head.centerY()
                    : head.centerY() > local.bottom ? head.centerY() - local.bottom : 0;
            if (candidate < distance) {
                distance = candidate;
                frame = local;
                best = staff;
                if (distance == 0) break;
            }
        }
        if (frame == null || distance > frame.gap * UpperLedgerChains.MAX_HEAD_LEDGER_GAPS
                || head.centerY() > frame.bottom + frame.gap * 6.75f) return null;
        // A local phase adjustment may assign a nearby head, but cannot extend a
        // distant ledger admission into cropped systems, titles or footer ink.
        if (distance > frame.gap * 2 && nearestHeadStaff(staffs, head.centerY()) == null) return null;
        return best;
    }

    /**
     * Ledger notes between two adjacent staves can be a fraction of a pixel closer to the wrong
     * stave. Their attached stem normally points back toward the owning stave, so use that topology
     * only for genuinely ambiguous adjacent staves and retain nearest-staff everywhere else. This
     * prevents a high piano note from joining and lengthening a simultaneous violin note in mixed
     * violin/piano scores.
     */
    /** A short inset staff has no ownership outside its independently printed horizontal span.
     * A long ledger chain into a locally printed principal staff can cross that empty projection.
     */
    private static Staff insetStaffLedgerOwner(byte[] labels, byte[] gray, int width, int height,
            List<Staff> staffs, Component head) {
        if (gray == null || staffs.size() < 2) return null;
        Staff proved = null;
        int x = Math.round(head.centerX());
        for (Staff inset : staffs) {
            Staff cue = ownershipFrame(inset, gray, width, height, head);
            if (head.centerY() < cue.top || head.centerY() > cue.bottom) continue;
            float smallGap = cue.gap;
            if (smallGap < 6) continue;
            for (Staff candidate : staffs) {
                if (candidate == inset) continue;
                Staff principal = ownershipFrame(candidate, gray, width, height, head);
                float gap = principal.gap;
                if (smallGap < gap * .50f || smallGap > gap * 1.2f) continue;
                int direction = cue.bottom < principal.top ? -1 : cue.top > principal.bottom ? 1 : 0;
                if (direction == 0) continue;
                float separation = direction < 0 ? principal.top - cue.bottom : cue.top - principal.bottom;
                if (separation < gap || separation > gap * 12) continue;
                float edge = direction < 0 ? principal.top : principal.bottom;
                float depth = (head.centerY() - edge) * direction / gap;
                if (depth < 1.25f || depth > 6.75f || Math.abs(depth * 2 - Math.round(depth * 2)) > .24f
                        || !plausibleHead(head, gap) || !insetLedgerHeadEvidence(gray, width, height, head, gap, direction)) continue;
                if (!UpperLedgerChains.completePhysicalInterstaffLedgerSeries(gray, width, height, head, edge, gap, direction))
                    continue;
                int radius = Math.round(gap * 5);
                if (!PrintedStaffAdmission.railEvidence(gray, width, height, x - radius, x + radius, gap,
                        (line, column) -> staffRuleAt(candidate, line, column, width)).printed()) continue;
                if (!printedInsetOutsideHead(labels, gray, width, height, inset, head)) continue;
                if (proved != null && proved != candidate) return null;
                proved = candidate;
            }
        }
        return proved;
    }

    /** The absent inset cannot own a closed stemless oval or a short stem pointing away. */
    private static boolean insetLedgerHeadEvidence(byte[] gray, int width, int height, Component head,
            float gap, int direction) {
        if (FilledHeadContours.printedFilledOval(gray, width, head, gap)) {
            int[] shaft = attachedRawStem(gray, width, height, head, gap);
            if (shaft != null && shaft[2] == -direction) return true;
            shaft = attachedRawStem(gray, width, height, head, gap,
                    Math.max(1, Math.round(gap * .10f)), 170, 5, null, 1.5f);
            if (shaft != null && shaft[2] == direction
                    && Math.abs(shaft[1] - head.centerY()) <= gap * 2.4f) return true;
        }
        float w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (w < gap * .95f || w > gap * 1.9f || h < gap * .62f || h > gap * 1.25f
                || w < h * 1.12f || head.minX() < 0 || head.maxX() >= width
                || head.minY() < 0 || head.maxY() >= height) return false;
        int cx = Math.round(head.centerX()), cy = Math.round(head.centerY());
        int radius = Math.max(1, Math.round(w * .12f));
        for (int column = cx - radius; column <= cx + radius; column++) {
            boolean top = false, bottom = false;
            for (int y = head.minY(); y <= cy - Math.round(h * .2f); y++)
                top |= (gray[y * width + column] & 255) < 165;
            for (int y = cy + Math.round(h * .2f); y <= head.maxY(); y++)
                bottom |= (gray[y * width + column] & 255) < 165;
            if (!top || !bottom) return false;
        }
        return MergedHeadGroups.hasRawUnisonHollowCore(gray, width, height, head)
                && HollowChordRecovery.enclosedHollowInk(gray, width, head, true)
                && attachedRawStem(gray, width, height, head, gap,
                        Math.max(1, Math.round(gap * .10f)), 170, 5, null, 1.5f) == null;
    }

    private static boolean printedInsetOutsideHead(byte[] labels, byte[] gray, int width, int height,
            Staff staff, Component head) {
        float gap = staff.pitchGap;
        int x = Math.round(head.centerX()), radius = Math.round(gap * 4.5f);
        int left = Math.max(0, x - radius), right = Math.min(width - 1, x + radius);
        // An extrapolated pitch track can follow the neighboring staff outside a real inset.
        // For extent only, use observed track samples, otherwise the nominal printed phase.
        PrintedStaffAdmission.Rules rules = (line, column) -> {
            if (staff.pitchTrack != null && staff.pitchTrack.verifiedAt(column))
                return staffRuleAt(staff, line, column, width);
            return staff.pitchBottom - (4 - line) * staff.pitchGap
                    + staff.pitchSlope * (column - width * .5f);
        };
        if (PrintedStaffAdmission.railEvidence(gray, width, height, left, right, gap, rules).alignedColumns() != 0)
            return false;
        // An interrupted or faded line in the local staff mask does not establish an inset edge.
        if (labels != null) {
            for (int column = left; column <= right; column++) {
                if (column >= head.minX() - gap * 2 && column <= head.maxX() + gap * 2) continue;
                for (int line = 0; line < 5; line++) {
                    int y = Math.round(rules.y(line, column));
                    int margin = Math.max(1, Math.round(gap * .20f));
                    for (int row = Math.max(0, y - margin); row <= Math.min(height - 1, y + margin); row++)
                        if (labels[row * width + column] == OmrMeasurePostProcessor.STAFF) return false;
                }
            }
        }
        var before = PrintedStaffAdmission.railEvidence(gray, width, height, 0, left - 1, gap, rules);
        var after = PrintedStaffAdmission.railEvidence(gray, width, height, right + 1, width - 1, gap, rules);
        boolean leftInset = before.printed() && after.alignedColumns() == 0;
        boolean rightInset = after.printed() && before.alignedColumns() == 0;
        if (leftInset == rightInset) return false;
        var visible = leftInset ? before : after;
        return visible.alignedColumns() <= width * .55f && visible.longestRun() >= gap * 5;
    }

    // Near a skewed page edge, two untracked rows can look equidistant
    // at page center even when the head is inside one printed staff.
    // Before letting a stem decide, corroborate the nearer row locally.
    private static boolean insideSlopingRow(byte[] gray, int width, int height,
            Component head, Staff nearest, Staff other) {
        if (gray == null || nearest.count != 1 || other.count != 1
                || nearest.pitchGap < 6 || other.pitchGap < 6
                || Math.abs(nearest.pitchSlope) < .025f) return false;
        float dx = head.centerX() - width * .5f;
        float gap = nearest.pitchGap;
        float below = nearest.pitchBottom + dx * nearest.pitchSlope - head.centerY();
        if (below < 0 || below > 4 * gap) return false;
        float distance = other.pitchBottom + dx * other.pitchSlope - head.centerY();
        if (distance >= -6.75f * other.pitchGap && distance <= 10.75f * other.pitchGap) return false;
        int x = Math.round(head.centerX()), radius = Math.round(5 * gap);
        var ink = PrintedStaffAdmission.railEvidence(gray, width, height, x - radius, x + radius, gap,
                (line, col) -> nearest.pitchBottom + nearest.pitchSlope * (col - width * .5f) - (4 - line) * gap);
        // A note or barline can interrupt an otherwise continuous group.
        return ink.alignedColumns() >= .60f * ink.columns() && ink.longestRun() >= 1.5f * gap;
    }

    static Staff staffForHead(
            byte[] labels, byte[] gray, int width, int height, List<Staff> staffs, Component head) {
        Staff insetOwner = insetStaffLedgerOwner(labels, gray, width, height, staffs, head);
        if (insetOwner != null) return insetOwner;
        Staff ledgerOwner = UpperLedgerChains.labeledLedgerOwner(labels, gray, width, height, staffs, head);
        if (ledgerOwner != null) return ledgerOwner;
        Staff nearest = nearestHeadStaff(staffs, gray, width, height, head);
        if (nearest == null) return null;
        Staff upper = null, lower = null;
        Staff upperFrame = null, lowerFrame = null;
        for (Staff staff : staffs) {
            Staff frame = ownershipFrame(staff, gray, width, height, head);
            if (frame.bottom < head.centerY() && (upperFrame == null || frame.bottom > upperFrame.bottom)) {
                upper = staff;
                upperFrame = frame;
            }
            if (frame.top > head.centerY() && (lowerFrame == null || frame.top < lowerFrame.top)) {
                lower = staff;
                lowerFrame = frame;
            }
        }
        if (upper == null || lower == null) return nearest;
        // A head within a third staff is not between these two candidates.
        if (nearest != upper && nearest != lower) return nearest;
        if (UpperLedgerChains.highSoloLowerStaff(gray, width, height, head, upperFrame, lowerFrame)) return lower;
        boolean adjacentParts = upper.count == lower.count && upper.index + 1 == lower.index;
        boolean adjacentSoloRows = upper.count == 1 && lower.count == 1;
        if (!adjacentParts && !adjacentSoloRows) return nearest;
        float upperDistance = head.centerY() - upperFrame.bottom;
        float lowerDistance = lowerFrame.top - head.centerY();
        float smaller = Math.max(.001f, Math.min(upperDistance, lowerDistance));
        if (Math.max(upperDistance, lowerDistance) > smaller * 1.55f) return nearest;

        if (adjacentSoloRows && insideSlopingRow(gray, width, height, head, nearest,
                nearest == upper ? lower : upper)) return nearest;

        // Beamed voices may keep an upward stem even above the bass staff.
        // The ledger chain, when visible, identifies the printed pitch staff
        // more reliably than that stem direction.
        int upperLedgers = UpperLedgerChains.innerLedgerCount(gray, width, height, head, upperFrame);
        int lowerLedgers = UpperLedgerChains.innerLedgerCount(gray, width, height, head, lowerFrame);
        if (upperLedgers > 0 && lowerLedgers == 0) return upper;
        if (lowerLedgers > 0 && upperLedgers == 0) return lower;
        float gap = Math.min(upperFrame.gap, lowerFrame.gap);
        int upward = attachedStemReach(labels, width, height, head, gap, true);
        int downward = attachedStemReach(labels, width, height, head, gap, false);
        int minimum = Math.max(3, Math.round(gap * .72f));
        int advantage = Math.max(2, Math.round(gap * .24f));
        if (upperLedgers == 0 && lowerLedgers == 0) {
            if (nearest == upper && downward >= minimum && downward >= upward + advantage
                    && (UpperLedgerChains.shortAwayLedger(labels, gray, width, height, head, upperFrame, lowerFrame, 1)
                            || adjacentParts && localLedgerChain(gray, width, height, head, upperFrame, lowerFrame, 1))) return upper;
            if (nearest == lower && upward >= minimum && upward >= downward + advantage
                    && (UpperLedgerChains.shortAwayLedger(labels, gray, width, height, head, lowerFrame, upperFrame, -1)
                            || adjacentParts && localLedgerChain(gray, width, height, head, lowerFrame, upperFrame, -1))) return lower;
        }
        if (upward >= minimum && upward >= downward + advantage) return upper;
        if (downward >= minimum && downward >= upward + advantage) return lower;
        return nearest;
    }

    // A distorted page can shift the projected staff by enough to miss both ledgers.
    // Only overrule stem direction if the actual shaft stops in the space between parts.
    private static boolean localLedgerChain(byte[] gray, int width, int height, Component head,
            Staff own, Staff other, int direction) {
        float gap = own.gap;
        float edge = direction > 0 ? own.bottom : own.top;
        float depth = direction * (head.centerY() - edge) / gap;
        if (gray == null || gap < 6 || depth < 2 || depth > 3.8f) return false;
        float[] rules = PrintedDirectionStaff.printedRules(gray, width, height, head.centerX(), own.bottom, gap);
        if (rules == null || Math.abs(rules[0] - own.bottom) > gap * .45f
                || Math.abs(rules[1] - gap) > gap * .1f) return false;
        edge = direction > 0 ? rules[0] : rules[0] - 4 * rules[1];
        depth = direction * (head.centerY() - edge) / rules[1];
        if (depth < 2.3f || depth > 3.45f
                || !physicalInterstaffLedgerRules(gray, width, height, head, edge, rules[1],
                        direction, 2, .18f, .12f)) return false;
        float opposite = direction > 0 ? other.top : other.bottom;
        if (physicalInterstaffLedgerRules(gray, width, height, head, opposite, other.gap,
                -direction, 1, .25f, .12f)) return false;
        int[] shaft = attachedRawStem(gray, width, height, head, gap, 1, 170, 3, null, 1.2f);
        return shaft != null && shaft[2] == direction
                && (opposite - shaft[1]) * direction >= other.gap * .5f;
    }

    private static int expandedTrebleLedgerDyad(byte[] gray, byte[] original, int width, int height,
            Component upper, Staff physical, Staff owner, List<Component> heads) {
        if (owner.count == 1 && Math.abs(physical.top - owner.top) < owner.gap)
            return UpperLedgerEvidence.soloLedgerColumn(gray, original, width, height, upper, owner, heads);
        float gap = physical.pitchGap;
        float top = physical.pitchBottom - 4 * gap;
        if (owner.count != 2 || owner.index != 0 || gap < 14 || gap > 24
                || gray == original || !sameRaster(gray, original)
                || top - upper.centerY() < gap * 1.25f || top - upper.centerY() > gap * 2.46f) return 0;
        Component lower = null;
        for (var peer : heads) {
            if (Math.abs(peer.centerX() - upper.centerX()) > gap * .18f
                    || Math.abs(peer.maxX() - upper.maxX()) > gap * .20f
                    || peer.centerY() - upper.centerY() < gap * 1.18f
                    || peer.centerY() - upper.centerY() > gap * 1.63f) continue;
            if (lower != null) return 0;
            lower = peer;
        }
        if (lower == null) return 0;
        float a = UpperLedgerEvidence.expandedTrebleDyadLedger(gray, width, height, upper, lower, top, gap);
        float b = UpperLedgerEvidence.expandedTrebleDyadLedger(original, width, height, upper, lower, top, gap);
        if (!Float.isFinite(a) || !Float.isFinite(b) || Math.abs(a - b) > gap * .12f) return 0;
        float depth = ((a + b) * .5f - upper.centerY()) / gap;
        if (Math.abs(depth) <= .13f) {
            // A tie cap can sit on the oval's row but leave paper before the apparent ledger wing.
            return UpperLedgerChains.attachedDyadLedgerWing(gray, width, height, upper, a, gap)
                            && UpperLedgerChains.attachedDyadLedgerWing(original, width, height, upper, b, gap)
                    ? 10 : 0;
        }
        if (depth < .43f || depth > .77f) return 0;
        int preparedStem = UpperLedgerChains.expandedDyadStem(gray, width, height, upper, gap);
        int originalStem = UpperLedgerChains.expandedDyadStem(original, width, height, upper, gap);
        return preparedStem >= 0 && originalStem >= 0
                && Math.abs(preparedStem - originalStem) <= gap * .13f ? 11 : 0;
    }

    private static int upperLedgerStep(byte[] gray, byte[] raw, int w, int h, Component head,
            Staff physical, Staff staff, List<Component> heads) {
        int step = expandedTrebleLedgerDyad(gray, raw, w, h, head, physical, staff, heads);
        if (step != 0 || staff.count != 2 || staff.index != 0 || head.area() < physical.gap * physical.gap * .55f)
            return step;
        return StaffLocalRules.firstLedgerAbove(gray, raw, w, h, head.centerX(), head.centerY(),
                head.minX(), head.maxX(), physical.bottom, physical.gap) ? 10 : 0;
    }

    /** A separate short downstem can end bare underneath a neighboring chord. */
    private static boolean shortBareOpposedDownstem(
            byte[] gray, byte[] raw, int width, int height, Component head,
            Staff staff, List<Component> heads) {
        float gap = staff.gap;
        if (gray == null || raw == null || gap < 10
                || head.maxX() - head.minX() < gap * 1.15f
                || head.area() < gap * .8f * gap) return false;
        int[] shaft = SingleShaftChords.opposingVoiceStem(gray, width, height, head, gap, heads);
        if (shaft == null || shaft[2] != 1) return false;
        float length = shaft[1] - head.centerY();
        if (length < gap * 2.3f || length > gap * 2.85f) return false;
        int[] source = SingleShaftChords.directionalVoiceShaft(raw, width, height, head, gap, 1);
        return source != null && Math.abs(shaft[0] - source[0]) <= gap * .12f
                && Math.abs(shaft[1] - source[1]) <= gap * .15f
                && OpposedStemTips.bareShortTerminal(gray, width, height, shaft, gap)
                && OpposedStemTips.bareShortTerminal(raw, width, height, source, gap);
    }

    /** Distinguish a thin phrase curve beside two equal, joined beam rails. */
    private static boolean hasThinThirdRail(
            byte[] gray, byte[] raw, int width, int height, Component head,
            List<Component> heads, float gap) {
        if (gray == null || raw == null || gap < 12 || gap > 32) return false;
        int dir = PrintedStemDirection.detect(gray, width, height, head.centerX(), head.centerY(), gap);
        if (dir == 0) return false;
        int[] a = thinRailShaft(gray, raw, width, height, head, gap, -dir);
        if (a == null) return false;
        for (var peer : heads) {
            float dx = Math.abs(peer.centerX() - head.centerX());
            if (dx < gap * 1.6f || dx > gap * 3.6f
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 2) continue;
            int[] b = thinRailShaft(gray, raw, width, height, peer, gap, -dir);
            if (b == null || Math.abs(a[1] - b[1]) > gap * .9f) continue;
            if (thinBesideTwoFullRails(gray, width, height, a, b, gap)
                    && thinBesideTwoFullRails(raw, width, height, a, b, gap)) return true;
        }
        return false;
    }

    /** A nearby curve can interrupt the narrow-shaft test without disconnecting the printed stem. */
    private static int[] thinRailShaft(
            byte[] gray, byte[] raw, int width, int height, Component head, float gap, int direction) {
        int[] shaft = SingleShaftChords.directionalVoiceShaft(gray, width, height, head, gap, direction);
        if (shaft != null || direction != -1) return shaft;
        shaft = attachedRawStem(gray, width, height, head, gap);
        if (shaft == null || shaft[2] != direction || head.centerY() - shaft[1] < gap * 3
                || Math.abs(shaft[0] - head.maxX()) > gap * .24f) return null;
        int[] original = attachedRawStem(raw, width, height, head, gap);
        return original != null && original[2] == direction
                        && Math.abs(original[0] - shaft[0]) <= gap * .12f
                        && Math.abs(original[1] - shaft[1]) <= gap * .12f ? shaft : null;
    }

    private static final float[] THIN_RAIL_COLUMNS = {.20f, .38f, .62f, .80f};

    private static boolean thinBesideTwoFullRails(
            byte[] ink, int width, int height, int[] a, int[] b, float gap) {
        int dir = a[2], role = -1;
        float pairSpacing = -1;
        int[] widths = new int[3], centers = new int[3];
        int start = Math.round(gap * -.43f), end = Math.round(gap * 2.1f);
        for (float fraction : THIN_RAIL_COLUMNS) {
            int x = Math.round(a[0] + (b[0] - a[0]) * fraction);
            int tip = Math.round(a[1] + (b[1] - a[1]) * fraction);
            int count = 0, run = 0;
            for (int offset = start; offset <= end + 1; offset++) {
                int y = tip - dir * offset;
                if (x < 1 || x >= width - 1 || y < 0 || y >= height) return false;
                if (offset <= end && (ink[y * width + x] & 255) < 100) {
                    run++;
                } else if (run != 0) {
                    if (run >= Math.round(gap * .16f)) {
                        if (count == 3 || run > Math.round(gap * .72f)) return false;
                        widths[count] = run;
                        centers[count++] = 2 * offset - run - 1;
                    }
                    run = 0;
                }
            }
            if (count != 3) return false;
            int shortIndex = widths[0] < widths[2] ? 0 : 2;
            int shortWidth = widths[shortIndex], other = shortIndex == 0 ? 2 : 0;
            int wide = Math.min(widths[1], widths[other]);
            float spacing = Math.abs(centers[1] - centers[other]) * .5f;
            if (shortWidth > gap * .33f || wide < gap * .4f || shortWidth > wide * .64f
                    || Math.abs(widths[1] - widths[other]) > gap * .12f
                    || spacing < gap * .55f || spacing > gap * .90f
                    || role >= 0 && (shortIndex != role || Math.abs(pairSpacing - spacing) > gap * .14f))
                return false;
            pairSpacing = spacing;
            role = shortIndex;
        }
        return true;
    }
}
