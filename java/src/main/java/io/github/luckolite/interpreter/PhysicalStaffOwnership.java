// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.PrintedStaffDiscovery.staffRuleAt;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;
import static io.github.luckolite.interpreter.UpperLedgerChains.completeContrastInterstaffLedgerSeries;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

final class PhysicalStaffOwnership {
    private PhysicalStaffOwnership() {}

    /** Recover a self-contained group when an unrelated system prevents page-wide reconciliation. */
    static void recoverLocalSingletonOwnership(
            List<Staff> decoded, List<List<SelectedMeasureOrigins.PhysicalMember>> systems,
            byte[] raw, byte[] prepared, int width, int height) {
        if (systems.isEmpty() || !RasterEvidence.sameRaster(raw, prepared) || raw == prepared) return;
        var aliases = new ArrayList<Staff>();
        for (int start = 0; start < decoded.size();) {
            int end = Math.min(decoded.size(), start + Math.max(1, decoded.get(start).count));
            var group = decoded.subList(start, end);
            start = end;
            if (group.size() < 2) continue;

            var owners = new java.util.LinkedHashMap<Staff, SelectedMeasureOrigins.PhysicalMember>();
            boolean disputed = false;
            for (var system : systems) {
                for (var frame : system) {
                    var matches = group.stream().filter(staff -> matchesPhysicalFrame(staff, frame, width)
                            || matchesCourtesySourceFrame(staff, frame)).toList();
                    if (matches.isEmpty()) continue;
                    if (system.size() != 1 || matches.size() != 1 || frame.resolvedRegions.isEmpty()
                            || owners.putIfAbsent(matches.get(0), frame) != null) disputed = true;
                }
            }
            if (disputed || owners.isEmpty()) continue;
            var unmatched = group.stream().filter(staff -> !owners.containsKey(staff)).toList();
            var claimed = new java.util.BitSet(raw.length);
            int left = width, right = -1;
            boolean proved = true;
            for (var frame : owners.values()) {
                if (!printedPhysicalFrame(frame, raw, prepared, width, height)
                        && (!unmatched.isEmpty() || owners.size() < 2
                            || frame.courtesyCancellation == null
                            && !printedSingletonWindows(frame, owners.values(), raw, prepared, width, height))) {
                    proved = false;
                    break;
                }
                left = Math.min(left, frame.left);
                right = Math.max(right, frame.right);
                PrintedStaffAdmission.Rules rule = (line, x) -> frame.physicalRows(x, width)[line];
                OmrMeasurePostProcessor.addOwnedStaffRails(claimed, width, height, frame.left, frame.right,
                        frame.gap, rule);
            }
            if (!proved) continue;
            for (var staff : unmatched) {
                PrintedStaffAdmission.Rules rule = (line, x) -> staffRuleAt(staff, line, x, width);
                if (!borrowsPrintedRules(raw, width, height, left, right, staff.pitchGap, rule, claimed)
                        || !borrowsPrintedRules(prepared, width, height, left, right, staff.pitchGap, rule, claimed)) {
                    proved = false;
                    break;
                }
            }
            if (!proved) continue;
            for (var entry : owners.entrySet()) {
                var owner = entry.getKey();
                var frame = entry.getValue();
                applyPhysicalFrame(owner,frame,0,1);
                if (frame.courtesyCancellation != null) owner.locallyResolvedFrame = frame;
            }
            aliases.addAll(unmatched);
        }
        recoverSourceClosingPitch(decoded, systems);
        if (aliases.isEmpty()) return;
        decoded.removeAll(aliases);
        for (var system : systems) {
            if (system.size() != 1) continue;
            var frame = system.get(0);
            if (frame.resolvedRegions.isEmpty()) continue;
            var matches = decoded.stream().filter(staff -> matchesPhysicalFrame(staff, frame, width)).toList();
            if (matches.size() == 1 && matches.get(0).count == 1
                    && printedPhysicalFrame(frame, raw, prepared, width, height))
                matches.get(0).locallyResolvedFrame = frame;
        }
    }

    /**
     * Corroborate an already registered singleton in separate windows when a
     * curved staff leaves a fixed whole-row phase between the windows.
     */
    private static boolean printedSingletonWindows(SelectedMeasureOrigins.PhysicalMember frame,
            java.util.Collection<SelectedMeasureOrigins.PhysicalMember> siblings,
            byte[] raw, byte[] prepared, int width, int height) {
        float gap = frame.gap;
        if (gap < 8 || gap > 26) return false;
        int radius = Math.round(gap * 3), stride = Math.round(gap * 5.5f);
        int previous = -1, earlierWindow = -1;
        float previousFloor = Float.NaN;
        for (int x = frame.left + radius; x <= frame.right - radius; x += stride) {
            float[] rows = frame.physicalRows(x, width);
            if (rows == null) continue;
            float[] fit = localSingletonWindowFit(raw, prepared, width, height, x, rows[4], gap, frame.slope);
            if (fit == null) continue;
            boolean overlaps = false;
            float top = fit[0] - 4 * fit[1];
            for (var sibling : siblings) {
                if (sibling == frame) continue;
                float[] other = sibling.physicalRows(x, width);
                if (other != null && top - gap < other[4] && fit[0] + gap > other[0]) {
                    overlaps = true;
                    break;
                }
            }
            if (overlaps) continue;
            if (previous == x - stride && Math.abs(fit[0] - previousFloor) <= stride * .42f) {
                if (earlierWindow >= 0 && previous - earlierWindow >= gap * 12) return true;
                if (earlierWindow < 0) earlierWindow = x;
            }
            previous = x;
            previousFloor = fit[0];
        }
        return false;
    }

    private static float[] localSingletonWindowFit(byte[] raw, byte[] prepared, int width, int height,
            int x, float floor, float gap, float slope) {
        for (float phase : new float[]{0, -.8f, .8f, -1.6f, 1.6f}) {
            for (float bend : new float[]{0, -.20f, .20f}) {
                var fit = OmrMeasurePostProcessor.localContrastFit(raw, prepared, width, height,
                        x, floor + gap * phase, gap, slope + bend);
                if (fit != null) return fit;
            }
        }
        return null;
    }

    private static boolean borrowsPrintedRules(byte[] raster, int width, int height, int left, int right,
            float gap, PrintedStaffAdmission.Rules rule, java.util.BitSet claimed) {
        var total = PrintedStaffAdmission.railEvidence(raster, width, height, left, right, gap, rule);
        if (total.alignedColumns() < gap * 1.5f) return false;
        var independent = PrintedStaffAdmission.railEvidence(raster, width, height, left, right, gap, rule, claimed);
        return independent.alignedColumns() <= total.alignedColumns() * .45f
                && independent.alignedColumns() < Math.max(12, Math.round(independent.columns() * .026f))
                && independent.longestRun() < gap * 2
                && !InteriorStaffScaleEvidence.printedFragments(raster, width, height, left, right, gap,
                        rule, Math.round(gap * 3), claimed);
    }

    private static boolean printedPhysicalFrame(SelectedMeasureOrigins.PhysicalMember frame,
            byte[] raw, byte[] prepared, int width, int height) {
        PrintedStaffAdmission.Rules rule = (line, x) -> frame.physicalRows(x, width)[line];
        return PrintedStaffAdmission.railEvidence(raw, width, height, frame.left, frame.right, frame.gap, rule).printed()
                && PrintedStaffAdmission.railEvidence(prepared, width, height, frame.left, frame.right, frame.gap, rule)
                        .printed();
    }

    private static void applyPhysicalFrame(
            Staff staff, SelectedMeasureOrigins.PhysicalMember frame, int index, int count) {
        staff.index = index;
        staff.count = count;
        if (frame.continuationStart >= 0) staff.provedContinuation = frame;
        staff.openingRepeat = frame.openingRepeat;
        staff.firstTrackedColumn = frame.left;
        staff.producedRegions = frame.resolvedRegions;
        staff.registeredPitch = frame.registeredPitch;
        staff.verifiedSuffix = frame.verifiedSuffix;
        if (frame.recoveredClosing != null) staff.recoveredClosingFrame = frame;
        if (frame.recoveredOpening != null) staff.recoveredOpeningFrame = frame;
        if (frame.measuredTail != null) staff.measuredTailFrame = frame;
    }

    /** Associate a separately verified closing segment with its unique nominal singleton. */
    private static void recoverSourceClosingPitch(List<Staff> staffs,
            List<List<SelectedMeasureOrigins.PhysicalMember>> systems) {
        var usedTails = new IdentityHashMap<Staff, SelectedMeasureOrigins.PhysicalMember>();
        var ambiguous = java.util.Collections.newSetFromMap(new IdentityHashMap<Staff, Boolean>());
        for (var system : systems) {
            if (system.size() != 1) continue;
            var frame = system.get(0);
            if (frame.sourceClosingPitch == null && frame.recoveredClosing == null && frame.recoveredOpening == null
                    && frame.measuredTail == null
                    || frame.resolvedRegions.isEmpty()) continue;
            float envelope = frame.recoveredClosing == null ? .85f : 1.48f;
            var matches = staffs.stream().filter(staff -> staff.count == 1
                    && Math.abs(staff.pitchGap - frame.gap) <= frame.gap * .17f
                    && Math.abs(staff.top - frame.rows[0]) <= frame.gap * envelope
                    && Math.abs(staff.bottom - frame.rows[4]) <= frame.gap * envelope).toList();
            if (matches.size() == 1) {
                var staff = matches.get(0);
                if (frame.sourceClosingPitch != null) staff.sourceClosingFrame = frame;
                if (frame.recoveredClosing != null) staff.recoveredClosingFrame = frame;
                if (frame.recoveredOpening != null) staff.recoveredOpeningFrame = frame;
            }
            if (frame.measuredTail == null) continue;
            float center = (frame.rows[0] + frame.rows[4]) * .5f;
            var rows = staffs.stream().filter(staff -> staff.count == 1
                    && Math.abs((staff.top + staff.bottom) * .5f - center) <= frame.gap * 1.85f
                    && Math.abs(staff.pitchGap - frame.gap) <= frame.gap * .40f).toList();
            if (rows.size() != 1) continue;
            var staff = rows.get(0);
            if (usedTails.putIfAbsent(staff, frame) != null) ambiguous.add(staff);
        }
        usedTails.forEach((staff, frame) -> {
            if (!ambiguous.contains(staff)) staff.measuredTailFrame = frame;
        });
    }

    /** A doubly traced source ending keeps its nominal pre-continuation staff identity. */
    private static boolean matchesCourtesySourceFrame(Staff staff, SelectedMeasureOrigins.PhysicalMember frame) {
        return frame.courtesyCancellation != null && frame.continuationOwnsStaff && frame.rows != null
                && Math.abs(staff.pitchGap-frame.gap) <= frame.gap*.17f
                && Math.abs(staff.top-frame.rows[0]) <= frame.gap*.66f
                && Math.abs(staff.bottom-frame.rows[4]) <= frame.gap*.66f;
    }

    private static boolean matchesPhysicalFrame(Staff staff, SelectedMeasureOrigins.PhysicalMember member, int width) {
        if (Math.abs(member.gap - staff.pitchGap) > member.gap * .20f) return false;
        int votes = 0;
        for (int i = 1; i < 8; i++) {
            int x = member.left + (member.right - member.left) * i / 8;
            var frame = member.physicalRows(x, width);
            if (frame == null) continue;
            if (Math.abs(frame[4] - staffRuleAt(staff, 4, x, width)) <= member.gap * .52f
                        && Math.abs(frame[0] - staffRuleAt(staff, 0, x, width)) <= member.gap * .52f
                    || Math.abs(member.rows[4] - staff.bottom) <= member.gap * .45f
                        && Math.abs(member.rows[0] - staff.top) <= member.gap * .45f) votes++;
        }
        return votes >= 4;
    }

    static boolean aboveSeparateRail(byte[] gray, int width, int height, float cx, float cy, float gap) {
        int x = Math.round(cx), half = Math.round(gap * 3), core = Math.round(gap * .66f);
        if (gray == null || gap < 9 || x < half || x + half >= width || cy < 0 || cy + gap * 4 >= height)
            return false;
        int start = Math.round(cy + gap), end = Math.round(cy + gap * 2.4f);
        int cut = BeamInkThreshold.at(gray, width, height, x, start, end, gap);
        int first = -1, last = -1;
        for (int y = start; y <= end; y++) {
            if (RasterEvidence.grayInk(gray, width, x-half, x+half, y, y, cut) < (2*half+1) * .87f) continue;
            if (first < 0) first = y;
            last = y;
        }
        if (first < 0 || last - first + 1 > gap * .38f) return false;
        int rail = (first + last) / 2;
        for (int y = rail + Math.round(gap * .35f); y <= rail + Math.round(gap * 1.36f); y++)
            if (RasterEvidence.grayInk(gray, width, x-core, x+core, y, y, cut) >= (2*core+1) * .73f) return false;
        return true;
    }

    /** A borrowed beam cannot turn a small unstemmed fragment on a recovered tail into an attack. */
    static boolean unsupportedContinuationBeamHead(Component head, Staff owner, float gap, int beams,
            byte[] prepared, byte[] original, int width, int height) {
        // A tight crop can leave the previous system's last heads above
        // an ending line. A real high note needs intervening ledgers.
        if (owner.count == 1 && gap >= 9 && head.minY() <= gap * .25f && head.centerY() <= gap
                && staffRuleAt(owner, 0, Math.round(head.centerX()), width) - head.centerY() >= gap * 3.3f
                && aboveSeparateRail(prepared, width, height, head.centerX(), head.centerY(), gap)
                && aboveSeparateRail(original, width, height, head.centerX(), head.centerY(), gap)) return true;
        var continuation = owner.provedContinuation;
        if (continuation == null || !continuation.continuationOwnsStaff
                || head.centerX() <= continuation.continuationStart || head.centerX() > continuation.continuationEnd
                || original == null || prepared == null || original == prepared || original.length != prepared.length)
            return false;
        if (beams == 0) {
            if (continuation.courtesyCancellation == null) return false;
            var phase = continuation.track.at(head.centerX());
            if (head.centerY() - phase[0] < phase[1]*1.8f) return false;
            return attachedRawStem(original,width,height,head,phase[1]) == null
                    && attachedRawStem(prepared,width,height,head,phase[1]) == null
                    && !completeContrastInterstaffLedgerSeries(null,original,width,height,head,phase[0],phase[1],1)
                    && !completeContrastInterstaffLedgerSeries(null,prepared,width,height,head,phase[0],phase[1],1);
        }
        if (head.area() > gap * gap * .40f || head.maxY() - head.minY() + 1 > gap * .59f
                || head.maxX() - head.minX() + 1 > gap * .94f) return false;
        return !FilledHeadContours.printedFilledOval(original,width,head,gap) && !FilledHeadContours.printedFilledOval(prepared,width,head,gap)
                && attachedRawStem(original,width,height,head,gap) == null
                && attachedRawStem(prepared,width,height,head,gap) == null;
    }

    static Staff localRegionStaff(List<Staff> resolved, Component head, Staff ordinary,
            byte[] labels, byte[] raw, byte[] prepared, int width, int height) {
        var sourceOwner = sourceTailOwner(resolved, ordinary, head, labels, raw, prepared, width, height);
        if (sourceOwner != ordinary) return sourceOwner;
        if (ordinary != null && locallyOwnsHead(ordinary, head, width, height)) return ordinary;
        Staff owner = null;
        for (Staff staff : resolved) {
            if (!locallyOwnsHead(staff, head, width, height)) continue;
            if (owner != null) return ordinary;
            owner = staff;
        }
        return owner == null || unsupportedLocalLedgerTransfer(ordinary, owner, head, labels, raw, prepared, width, height)
                ? ordinary : owner;
    }

    /** A measure's ledger padding cannot prove a transfer across an independently spaced staff. */
    private static boolean unsupportedLocalLedgerTransfer(Staff ordinary, Staff incoming, Component head,
            byte[] labels, byte[] raw, byte[] prepared, int width, int height) {
        if (ordinary == null || ordinary.count != 1 || incoming.count != 1
                || raw == null || prepared == null || raw == prepared) return false;
        int x = Math.round(head.centerX());
        var target = incoming.locallyResolvedFrame.physicalRows(x, width);
        if (target == null) return false;
        float y = head.centerY(), targetGap = (target[4] - target[0]) * .25f;
        if (y >= target[0] && y <= target[4]) return false;
        var previous = RegionalPitchFrames.ownedHeadPitch(labels, prepared, width, height, ordinary, head);
        float bottom = previous[0], top = bottom - 4 * previous[1];
        int direction = y < target[0] && y > bottom ? -1 : y > target[4] && y < top ? 1 : 0;
        if (direction == 0) return false;
        float priorEdge = direction < 0 ? bottom : top;
        float targetEdge = direction < 0 ? target[0] : target[4];
        float spacing = Math.min(previous[1], targetGap);
        float priorDistance = Math.abs(y - priorEdge), candidateDistance = Math.abs(y - targetEdge);
        if (Math.abs(priorEdge - targetEdge) < spacing * 3 || priorDistance > previous[1] * 2.85f
                || candidateDistance < targetGap * 1.4f
                || priorDistance > candidateDistance * 1.22f) return false;
        return !completeContrastInterstaffLedgerSeries(labels,raw,width,height,head,targetEdge,targetGap,direction)
                || !completeContrastInterstaffLedgerSeries(labels,prepared,width,height,head,targetEdge,targetGap,direction);
    }

    /** A witnessed tail must use its own registered note region and local printed staff phase. */
    private static Staff sourceTailOwner(List<Staff> resolved, Staff ordinary, Component head,
            byte[] labels, byte[] raw, byte[] prepared, int width, int height) {
        if (ordinary == null || ordinary.producedRegions == null || ordinary.producedRegions.isEmpty()
                || raw == null || prepared == null || raw == prepared) return ordinary;
        float x = head.centerX() / width, y = head.centerY() / height;
        for (var bar : ordinary.producedRegions.keySet())
            if (x >= bar.left() && x <= bar.right()) return ordinary;
        for (Staff supplied : resolved) {
            var frame = supplied.locallyResolvedFrame;
            if (supplied == ordinary || frame == null || frame.courtesyCancellation == null
                    || frame.verifiedSuffix == null) continue;
            float[] phase = frame.verifiedSuffix.at(head.centerX());
            if (phase == null) continue;
            boolean covers = false;
            for (var bar : frame.resolvedRegions.keySet())
                if (x >= bar.left() && x <= bar.right() && y >= bar.top() && y <= bar.bottom()) {
                    covers=true;
                    break;
                }
            if (!covers) continue;
            float gap = phase[1];
            float top = phase[0] - 4 * gap;
            float bottom = phase[0];
            if (head.centerY() >= top - gap * .65f && head.centerY() <= bottom + gap * .65f)
                return supplied;
            int outward = head.centerY() > bottom ? 1 : -1;
            float edge = outward > 0 ? bottom : top;
            if (completeContrastInterstaffLedgerSeries(labels, raw, width, height, head, edge, gap, outward)
                    && completeContrastInterstaffLedgerSeries(labels, prepared, width, height, head, edge, gap, outward))
                return supplied;
            // The event is outside the original owner's printed measures; do not borrow a
            // pitch frame from either neighbor for an unsupported head in the disputed gutter.
            if (attachedRawStem(raw, width, height, head, gap) == null
                    || attachedRawStem(prepared, width, height, head, gap) == null)
                return null;
        }
        return ordinary;
    }

    static boolean locallyOwnsHead(Staff staff, Component head, int width, int height) {
        var frame = staff.locallyResolvedFrame;
        if (frame == null || frame.courtesyCancellation != null
                || frame.continuationSuffixOnly && head.centerX() < frame.continuationStart) return false;
        float x = head.centerX() / width, y = head.centerY() / height;
        for (var bar : frame.resolvedRegions.keySet()) {
            if (x < bar.left() || x > bar.right() || y < bar.top() || y > bar.bottom()) continue;
            var rails = frame.physicalRows(Math.round(head.centerX()), width);
            return rails != null && head.centerY() >= rails[0] - frame.gap * 3 && head.centerY() <= rails[4] + frame.gap * 3;
        }
        return false;
    }

    // Strongly printed paired pages can still have a slur or a hairpin mistaken
    // for another staff by the independent note pass. Keep the two matched rows.
    static void rejectUnprintedPairAliases(List<Staff> decoded,
            List<List<SelectedMeasureOrigins.PhysicalMember>> systems,
            byte[] source, byte[] prepared, int width, int height) {
        if (systems.size() < 3 || systems.size() > 24 || systems.stream().anyMatch(s -> s.size() != 2)
                || source == null || prepared == null || source == prepared
                || source.length != (long) width * height || source.length != prepared.length) return;
        for (int i = 0; i < decoded.size(); i++) {
            Staff first = decoded.get(i);
            if (first.index != 0 || first.count < 3 || first.count > 4 || i + first.count > decoded.size()) continue;
            var group = decoded.subList(i, i + first.count);
            for (var pair : systems) {
                var upper = pair.get(0);
                var lower = pair.get(1);
                if (Math.abs(first.top - upper.rows[0]) > upper.gap || !matchesPhysicalFrame(first, upper, width)) continue;
                Staff bass = null;
                boolean valid = true;
                for (var row : group) {
                    boolean matched = row == first;
                    if (matchesPhysicalFrame(row, lower, width)) {
                        if (bass != null || matched) { valid = false; break; }
                        bass = row;
                        matched = true;
                    }
                    if (!matched && (row.gap >= .88f * Math.max(upper.gap, lower.gap)
                            || row.bottom > lower.rows[4] + 4 * lower.gap)) { valid = false; break; }
                    PrintedStaffAdmission.Rules rules = (line, x) -> staffRuleAt(row, line, x, width);
                    for (byte[] image : List.of(source, prepared)) {
                        var ink = PrintedStaffAdmission.railEvidence(image, width, height, 0, width - 1, row.pitchGap, rules);
                        if (matched ? ink.alignedColumns() < width * .65f || ink.longestRun() < row.gap * 6
                                : ink.alignedColumns() > width * .01f || ink.longestRun() >= row.gap) {
                            valid = false;
                            break;
                        }
                    }
                    if (!valid) break;
                }
                if (!valid || bass == null) continue;
                group.clear();
                decoded.add(i, first);
                decoded.add(i + 1, bass);
                applyPhysicalFrame(first, upper, 0, 2);
                applyPhysicalFrame(bass, lower, 1, 2);
                break;
            }
        }
    }

    static boolean useResolvedSystems(List<Staff> decoded,List<List<SelectedMeasureOrigins.PhysicalMember>> systems,
            byte[] raw,byte[] prepared,int width,int height) {
        if (systems.isEmpty()) {
            return false;
        }
        var available=new ArrayList<>(decoded);
        var matches=new ArrayList<List<Staff>>();
        for (var system:systems) {
            var lanes=new ArrayList<Staff>();
            for (var member:system) {
                Staff match=null;
                for(var candidate:available) {
                    if (!matchesPhysicalFrame(candidate, member, width)) continue;
                    if (match!=null) {
                        return false;
                    }
                    match=candidate;
                }
                if (match==null) {
                    return false;
                }
                lanes.add(match);
                available.remove(match);
            }
            matches.add(lanes);
        }
        if (!available.isEmpty()) {
            if(raw == null || prepared == null || raw == prepared || raw.length != prepared.length) return false;
            var occupied = new java.util.BitSet(raw.length);
            var proven = new java.util.ArrayList<SelectedMeasureOrigins.PhysicalMember>();
            for(var system:systems) for(var member:system) {
                if(member.track==null) continue;
                PrintedStaffAdmission.Rules local=(line,x)->member.physicalRows(x,width)[line];
                var verified=PrintedStaffAdmission.railEvidence(raw,width,height,member.left,member.right,member.gap,local);
                if(verified.alignedColumns()<verified.columns()*.20f || verified.longestRun()<member.gap*1.5f) continue;
                OmrMeasurePostProcessor.addOwnedStaffRails(occupied,width,height,member.left,member.right,member.gap,local);
                proven.add(member);
            }
            for(var unowned:available) {
                boolean above=false,below=false;
                for(var member:proven) {
                    float delta=member.rows[0]-unowned.top;
                    if(delta<0 && delta>=-unowned.pitchGap*14) above=true;
                    if(delta>0 && delta<=unowned.pitchGap*14) below=true;
                }
                if(!above || !below) {
                    return false;
                }
                PrintedStaffAdmission.Rules rules=(line,x)->staffRuleAt(unowned,line,x,width);
                var total=PrintedStaffAdmission.railEvidence(raw,width,height,0,width-1,unowned.pitchGap,rules);
                var a=PrintedStaffAdmission.railEvidence(raw,width,height,0,width-1,unowned.pitchGap,rules,occupied);
                var b=PrintedStaffAdmission.railEvidence(prepared,width,height,0,width-1,unowned.pitchGap,rules,occupied);
                boolean borrowed=total.alignedColumns()>=unowned.pitchGap*1.5f
                        && a.alignedColumns()<=total.alignedColumns()*.45f;
                int residual = Math.max(a.alignedColumns(),b.alignedColumns());
                borrowed |= total.alignedColumns() >= 12 && residual <= unowned.pitchGap*.16f
                        && residual <= total.alignedColumns()*.15f;
                boolean fragments=InteriorStaffScaleEvidence.printedFragments(raw,width,height,0,width-1,
                        unowned.pitchGap,rules,Math.round(unowned.pitchGap*3),occupied)
                        || InteriorStaffScaleEvidence.printedFragments(prepared,width,height,0,width-1,
                        unowned.pitchGap,rules,Math.round(unowned.pitchGap*3),occupied);
                int coherent=0;
                int stride=Math.round(unowned.pitchGap*4.5f);
                for(int x=stride;x<width-stride;x+=stride) {
                    float floor=rules.y(4,x);
                    var r=PrintedDirectionStaff.nearbyPrintedRules(raw,width,height,x,floor,unowned.pitchGap);
                    var p=PrintedDirectionStaff.nearbyPrintedRules(prepared,width,height,x,floor,unowned.pitchGap);
                    if(r==null||p==null || Math.abs(r[0]-p[0])>unowned.pitchGap*.32f
                            || Math.abs(r[0]-floor)>unowned.pitchGap*.45f) continue;
                    int independentRailCount=0;
                    for(int line=0;line<5;line++) {
                        int py=Math.round(r[0]-line*r[1]);
                        if(!occupied.get(py*width+x)) independentRailCount++;
                    }
                    if(independentRailCount>=4) coherent++;
                }
                if(!borrowed || a.printed() || b.printed() || fragments || coherent>=2) {
                    return false;
                }
            }
            decoded.removeAll(available);
        }
        for (int k=0;k<matches.size();k++) {
            var system=matches.get(k);
            for (int i=0;i<system.size();i++) {
                applyPhysicalFrame(system.get(i), systems.get(k).get(i), i, system.size());
            }
        }
        return true;
    }

    static void removeRepeatRuleFragments(List<Component> masks, List<MeasureRegion> bars,
            List<Staff> staffs, byte[] prepared, byte[] original, int width, int height) {
        if (bars.size() > 512 || masks.size() > 4096 || staffs.isEmpty()) return;
        if (prepared != null && original != null)
            masks.removeIf(mask -> PrintedTremoloOwnership.wholeSlashFragment(mask, masks, staffs, prepared, original, width, height));
        if (staffs.stream().anyMatch(staff -> staff.count == 2)) {
            for (var ink : PrintedRepeatGlyphs.openingInk(prepared, original, width, height,
                    OmrScoreInterpreter.techniqueGeometry(staffs), bars)) {
                if (!masks.removeIf(mask -> ink.owns(mask.minX(), mask.maxX(), mask.centerY()))) continue;
                for (var staff : staffs) {
                    float middle = (staff.top + staff.bottom) * .5f;
                    if (staff.openingRepeat == null && staff.count == 2 && middle > ink.top() && middle < ink.bottom())
                        staff.openingRepeat = new OmrMeasurePostProcessor.RepeatInk(
                                Math.round(ink.left()), Math.round(ink.right()), Math.round(ink.top()), Math.round(ink.bottom()));
                }
            }
        }
        if (prepared != original && original != null) {
            masks.removeIf(mask -> {
                var staff = StaffHeadAssignment.nearestHeadStaff(staffs, mask.centerY());
                if (staff == null || staff.count != 1 || mask.maxX() - mask.minX() > 1.2f * staff.gap) return false;
                int cx=Math.round(mask.centerX()), cy=Math.round(mask.centerY());
                if (PrintedTremoloOwnership.terminatedStaffRule(prepared, width, height, cx, cy, mask.minX(), mask.maxX(),
                            mask.minY(), mask.maxY(), staff.gap)
                        && PrintedTremoloOwnership.terminatedStaffRule(original, width, height, cx, cy, mask.minX(), mask.maxX(),
                            mask.minY(), mask.maxY(), staff.gap)) return true;
                for (var bar : bars) {
                    if (mask.minX() <= bar.right()*width && mask.maxX() >= bar.right()*width
                            && mask.centerY() >= bar.top()*height && mask.centerY() <= bar.bottom()*height) {
                        var end = EnsembleKeySignatures.headerPrintedFrame(staff, mask.centerX());
                        if (CaptionedRepeatEdge.closingMask(prepared, original, width, height, bar.right()*width,
                                (end.top+end.bottom)*.5f, end.gap, mask.minX(), mask.maxX(), mask.minY(), mask.maxY()))
                            return true;
                    }
                    if (Math.abs(mask.centerX() - bar.left() * width) > 1.75f * staff.gap
                            || mask.centerY() < bar.top() * height || mask.centerY() > bar.bottom() * height) continue;
                    var lane = EnsembleKeySignatures.headerPrintedFrame(staff, mask.centerX());
                    if (CaptionedRepeatEdge.heavyOpening(prepared, original, width, height,
                            bar.left() * width, (lane.top + lane.bottom) * .5f, lane.gap,
                            mask.minX(), mask.maxX(), mask.minY(), mask.maxY())) return true;
                    if (mask.centerX() <= width*.5f || staff.printedPhase || staff.clipped != null
                            || staff.verifiedSuffix != null || staff.pitchTrack != null && staff.pitchTrack.verified())
                        continue;
                    if (staff.curl == null) staff.curl = new StaffLocalRules.Curl(prepared, original, width, height,
                            staff.pitchBottom, staff.pitchGap, staff.pitchSlope);
                    var bend = staff.curl.displaced(mask.centerX(), staff.pitchBottom, staff.pitchGap, staff.pitchSlope);
                    if (bend != null && CaptionedRepeatEdge.heavyOpening(prepared, original, width, height,
                            bar.left() * width, bend[0]-2*bend[1], bend[1],
                            mask.minX(), mask.maxX(), mask.minY(), mask.maxY())) return true;
                }
                return false;
            });
        }
        var possible = new ArrayList<Component>();
        for (var mask : masks) {
            int w = mask.maxX() - mask.minX() + 1, h = mask.maxY() - mask.minY() + 1;
            if (w > 22 || h > 32 || mask.area() < w * h * .48f) continue;
            var owner = StaffHeadAssignment.nearestHeadStaff(staffs, mask.centerY());
            if (owner == null) continue;
            float gap = owner.gap;
            if (w > .77f * gap || h > 1.08f * gap || mask.centerY() < owner.top - 3.5f * gap
                    || mask.centerY() > owner.bottom + 3.5f * gap) continue;
            for (var bar : bars) {
                if (mask.centerY() >= bar.top() * height - gap && mask.centerY() <= bar.bottom() * height + gap
                        && Math.min(Math.abs(bar.left() * width - mask.centerX()),
                                Math.abs(bar.right() * width - mask.centerX())) <= gap * .86f) {
                    possible.add(mask);
                    break;
                }
            }
            if (possible.size() > 128) return;
        }
        var rejected = java.util.Collections.newSetFromMap(new IdentityHashMap<Component, Boolean>());
        for (var a : possible) {
            var owner = StaffHeadAssignment.nearestHeadStaff(staffs, a.centerY());
            float gap = owner.gap;
            var lane = EnsembleKeySignatures.headerPrintedFrame(owner, a.centerX());
            var printed = new PlayingTechniqueDetector.Staff(lane.top, lane.bottom, lane.gap, owner.index, owner.count);
            if (RepeatBarlineNoteAliases.openingMask(prepared, original, width, height, printed,
                    a.minX(), a.maxX(), a.minY(), a.maxY())) rejected.add(a);
            for (var b : possible) {
                float dy = b.centerY() - a.centerY();
                if (dy < .55f * gap || dy > 1.35f * gap || Math.abs(a.centerX() - b.centerX()) > .26f * gap
                        || a.maxY() >= b.minY()) continue;
                if (RepeatBarlineNoteAliases.heavyDividerPair(prepared, original, width, height, printed,
                            a.minX(), a.maxX(), a.minY(), a.maxY(), b.minX(), b.maxX(), b.minY(), b.maxY())
                        || RepeatBarlineNoteAliases.slopingRule(prepared, original, width, height, gap,
                            a.minX(), a.maxX(), a.minY(), a.maxY())
                        && RepeatBarlineNoteAliases.slopingRule(prepared, original, width, height, gap,
                            b.minX(), b.maxX(), b.minY(), b.maxY())) {
                    rejected.add(a);
                    rejected.add(b);
                }
            }
        }
        masks.removeAll(rejected);
        if (prepared == null || original == null || prepared == original) return;
        for (var staff : staffs) {
            if (staff.count != 2 || staff.index != 0) continue;
            float gap = staff.gap;
            for (int i = 1; i < bars.size(); i++) {
                var bar = bars.get(i - 1);
                var next = bars.get(i);
                float edge = bar.right() * width, gutter = next.left() * width - edge;
                if (staff.bottom < bar.top() * height || staff.bottom > bar.bottom() * height
                        || gutter < .25f * gap || gutter > 1.8f * gap
                        || Math.abs(next.top() - bar.top()) * height > gap) continue;
                masks.removeIf(mask -> Math.abs(mask.centerX() - edge) < gap
                        && Math.abs(mask.centerY() - staff.bottom - gap) < 1.4f * gap
                        && RepeatBarlineNoteAliases.dividerBurr(prepared, original, width, height, gap,
                                mask.minX(), mask.maxX(), mask.minY(), mask.maxY()));
            }
        }
    }
}
