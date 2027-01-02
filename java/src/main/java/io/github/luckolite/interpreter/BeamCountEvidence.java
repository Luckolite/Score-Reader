// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.CurvedFlagEvidence.hasCurvedFlag;
import static io.github.luckolite.interpreter.FadedBeamEvidence.paleStemToSupportedBeam;
import static io.github.luckolite.interpreter.RasterEvidence.countVertical;
import static io.github.luckolite.interpreter.RasterEvidence.grayInk;
import static io.github.luckolite.interpreter.SingleShaftChords.directionalVoiceShaft;
import static io.github.luckolite.interpreter.SingleShaftChords.thickNonHeadBands;
import static io.github.luckolite.interpreter.SingleShaftChords.thinShaftRun;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;

final class BeamCountEvidence {
    private BeamCountEvidence() {}

    static boolean ownsSlopedBeamFragment(
            byte[] gray, int width, int height, Component fragment, Component owner,
            int[] shaft, List<Component> heads, float gap, boolean interruptedShaft, boolean untraced) {
        for (Component peer : heads) {
            float separation = Math.abs(peer.centerX() - owner.centerX());
            if (separation < gap * 2 || separation > gap * 5
                    || Math.abs(peer.centerY() - owner.centerY()) > gap * 1.5f
                    || !OpposedBeamEvidence.filledBeamEndpointCore(gray, width, height, peer, gap)) continue;
            int[] other = attachedRawStem(gray, width, height, peer, gap, 2, 170);
            if (other == null || other[2] != shaft[2]
                    || Math.abs(other[1] - peer.centerY()) < gap * 3.4f) continue;
            if (fragment.centerX() < Math.min(shaft[0], other[0])
                    || fragment.centerX() > Math.max(shaft[0], other[0])) continue;
            float slope = (other[1] - shaft[1]) / (float) (other[0] - shaft[0]);
            float railY = shaft[1] + slope * (fragment.centerX() - shaft[0])
                    - shaft[2] * Math.round(gap * .25f);
            float offset = (railY - fragment.centerY()) * shaft[2];
            // A tiny mask can be attached along the filled seam near the shaft.
            // The same span still needs a separated seam farther along the beam.
            if (untraced && fragment.area() <= gap * gap * .18f
                    && fragment.maxY() - fragment.minY() + 1 <= gap * .45f
                    && Math.abs(shaft[0] - fragment.centerX()) <= gap * .85f
                    && offset >= gap * .28f && offset <= gap * .8f
                    && doubleRailFragment(gray, width, height, shaft, other, fragment, gap))
                return true;
            if (Math.abs(shaft[0] - fragment.centerX()) <= gap * (untraced ? .75f : .55f)
                    && offset >= (untraced ? gap * 1.45f : -gap * .2f) && offset <= gap * 2
                    && doubleRailFragment(gray, width, height, shaft, other, fragment, gap))
                return true;
            if (separation > gap * 4 || interruptedShaft || fragment.area() > gap * gap * .65f
                    || fragment.maxY() - fragment.minY() + 1 > gap * .8f
                    || Math.abs(owner.centerY() - fragment.centerY()) > gap * 5
                    || Math.abs(shaft[1] - fragment.centerY()) > gap * 1.25f
                    || !RawBeamShapeEvidence.completeSlopedBeam(gray, width, height, shaft, other, gap)) continue;
            if (Math.abs(offset) <= gap * .24f) return true;
            if (fragment.area() <= gap * gap * .28f && offset >= gap * .55f && offset <= gap
                    && Math.abs(shaft[0] - fragment.centerX()) <= gap * .85f) {
                int first = Math.round(fragment.centerX());
                boolean rooted = true;
                for (int x = Math.min(first, shaft[0]); x <= Math.max(first, shaft[0]); x++) {
                    int y = Math.round(fragment.centerY() + slope * (x - fragment.centerX()));
                    if (y < 1 || y >= height - 1
                            || (gray[(y - 1) * width + x] & 255) >= 165
                            || (gray[y * width + x] & 255) >= 165
                            || (gray[(y + 1) * width + x] & 255) >= 165) {
                        rooted = false;
                        break;
                    }
                }
                if (rooted) return true;
            }
        }
        return false;
    }

    /** Two separated primary rails and a raw connection from the mask to their shaft. */
    private static boolean doubleRailFragment(
            byte[] gray, int width, int height, int[] shaft, int[] other,
            Component fragment, float gap) {
        int span = Math.abs(other[0] - shaft[0]);
        if (span < gap * 1.7f || span > gap * 5) return false;
        float slope = (other[1] - shaft[1]) / (float) (other[0] - shaft[0]);
        if (Math.abs(slope) > .4f) return false;
        int direction = shaft[2];
        int start = Math.min(shaft[0], other[0]);
        int end = Math.max(shaft[0], other[0]);
        int margin = Math.round(gap * .28f);
        int innerDepth = Math.round(gap * .25f);
        if (!continuousBeamRail(gray, width, height, shaft, slope, start + margin, end - margin,
                innerDepth)) return false;
        // Engraving changes the gap between the rails independently of their slope.
        boolean separated = false;
        for (int depth = Math.round(gap); depth <= Math.round(gap * 1.3f); depth++) {
            if (!continuousBeamRail(gray, width, height, shaft, slope, start + margin, end - margin,
                    depth)) continue;
            int seam = (innerDepth + depth) / 2;
            int exposed = 0;
            for (int x = start + margin; x <= end - margin; x++) {
                int y = Math.round(shaft[1] + slope * (x - shaft[0])) - direction * seam;
                if (y < 1 || y >= height - 1) return false;
                if (!beamCore(gray, width, height, x, y, 1)) exposed++;
            }
            if (exposed >= span * .25f) {
                separated = true;
                break;
            }
        }
        if (!separated) return false;
        int center = Math.round(fragment.centerX());
        for (int x = Math.min(center, shaft[0]); x <= Math.max(center, shaft[0]); x++)
            if (!beamCore(gray, width, height, x,
                    Math.round(fragment.centerY() + slope * (x - fragment.centerX())), 1)) return false;
        return true;
    }

    static boolean continuousBeamRail(
            byte[] gray, int width, int height, int[] shaft, float slope,
            int start, int end, int depth) {
        int gaps = 0;
        for (int x = start; x <= end; x++) {
            int y = Math.round(shaft[1] + slope * (x - shaft[0])) - shaft[2] * depth;
            if (!beamCore(gray, width, height, x, y, 2) && ++gaps > 1) return false;
        }
        return true;
    }

    static boolean beamCore(
            byte[] gray, int width, int height, int x, int y, int radius) {
        if (y - radius < 0 || y + radius >= height) return false;
        for (int dy = -radius; dy <= radius; dy++)
            if ((gray[(y + dy) * width + x] & 255) >= 165) return false;
        return true;
    }

    static int transportedPairedBeamCount(
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads,
            int count) {
        if (staff.pitchTrack != null
                && staff.pitchTrack.verified()
                && head.maxX() - head.minX() + 1 > staff.gap * 1.05f
                && head.maxX() - head.minX() + 1 <= staff.gap * 2
                && head.maxY() - head.minY() + 1 > staff.gap * .7f
                && head.maxY() - head.minY() + 1 <= staff.gap * 1.3f
                && SingleShaftChords.opposingVoiceStem(gray, width, height, head, staff.gap, heads) == null) {
            int[] own =
                    TransportedBeamShaft.detect(
                            gray,
                            width,
                            height,
                            head.minX(),
                            head.maxX(),
                            head.minY(),
                            head.maxY(),
                            head.centerX(),
                            head.centerY(),
                            staff.gap,
                            staff.pitchTrack);
            if (own != null)
                for (Component other : heads) {
                    if (other == head
                            || Math.abs(other.centerX() - head.centerX()) < staff.gap * .95f
                            || Math.abs(other.centerX() - head.centerX()) > staff.gap * 3
                            || Math.abs(other.centerY() - head.centerY()) > staff.gap * 2
                            || other.maxX() - other.minX() + 1 <= staff.gap * 1.05f
                            || other.maxX() - other.minX() + 1 > staff.gap * 2
                            || other.maxY() - other.minY() + 1 <= staff.gap * .7f
                            || other.maxY() - other.minY() + 1 > staff.gap * 1.3f) continue;
                    int[] pair =
                            TransportedBeamShaft.detect(
                                    gray,
                                    width,
                                    height,
                                    other.minX(),
                                    other.maxX(),
                                    other.minY(),
                                    other.maxY(),
                                    other.centerX(),
                                    other.centerY(),
                                    staff.gap,
                                    staff.pitchTrack);
                    if (pair == null)
                        pair =
                                attachedRawStem(
                                        gray,
                                        width,
                                        height,
                                        other,
                                        staff.gap,
                                        Math.max(1, Math.round(staff.gap * .16f)),
                                        BeamInkThreshold.at(
                                                        gray,
                                                        width,
                                                        height,
                                                        Math.round(other.centerX()),
                                                        Math.round(other.centerY() - staff.gap * 5),
                                                        Math.round(other.centerY() + staff.gap * 5),
                                                        staff.gap)
                                                + 5);
                    if (pair == null || Math.abs(pair[1] - other.centerY()) >= staff.gap * 5.5f)
                        continue;
                    int candidate =
                            PairedGraceBeamInk.countTransported(
                                    gray,
                                    width,
                                    height,
                                    own,
                                    pair,
                                    staff.gap,
                                    staff.top,
                                    staff.pitchTrack);
                    if (candidate > count) return candidate;
                }
        }
        return count;
    }

    /** Reuse the proved local five-rule frame without changing the stored staff or pitch. */
    static Staff beamStaffFrame(Staff staff, float[] localPitch, int width, float x) {
        if (staff.count == 1 && staff.recoveredOpeningFrame != null) {
            var opening = staff.recoveredOpeningFrame.recoveredOpening.pitch();
            var phase = opening.at(x);
            if (phase != null && Math.abs(phase[0] - localPitch[0]) <= .30f * phase[1]
                    && Math.abs(phase[1] - localPitch[1]) < .08f * phase[1]) {
                var measured = new Staff(phase[0] - 4 * phase[1], phase[0], phase[1]);
                measured.pitchTrack = opening.track();
                return measured;
            }
        }
        // A projected lead can already have a nominal track. Use the measured rules
        // that supplied the rhythm phase when the nominal track follows another row.
        if (staff.count == 1 && staff.pitchTrack != null && staff.provedContinuation != null
                && staff.verifiedSuffix != null && x < staff.provedContinuation.continuationStart) {
            var phase = staff.verifiedSuffix.at(x);
            if (phase != null && phase[0] == localPitch[0] && phase[1] == localPitch[1]
                    && Math.abs(phase[0] - staff.pitchTrack.at(x)[0]) >= 1.5f * phase[1]) {
                var measured = new Staff(phase[0] - 4 * phase[1], phase[0], phase[1]);
                measured.pitchTrack = staff.verifiedSuffix.track();
                return measured;
            }
        }
        if (staff.pitchTrack == null
                && staff.printedPhase
                && Float.isFinite(localPitch[0])
                && Float.isFinite(localPitch[1])
                && Math.abs(localPitch[1] - staff.pitchGap) <= staff.pitchGap * .035f
                && Math.abs(staff.pitchGap - staff.gap) >= staff.gap * .25f) {
            Staff printed =
                    new Staff(
                            staff.pitchBottom - 4 * staff.pitchGap,
                            staff.pitchBottom,
                            staff.pitchGap);
            printed.pitchTrack =
                    StaffPitchTrack.linear(
                            width, staff.pitchBottom, staff.pitchGap, staff.pitchSlope);
            return printed;
        }
        if (staff.pitchTrack != null
                || !Float.isFinite(localPitch[0])
                || !Float.isFinite(localPitch[1])
                || Math.abs(localPitch[0] - staff.bottom) <= staff.gap * .25f
                || Math.abs(localPitch[1] - staff.gap) >= staff.gap * .25f) return staff;
        Staff local = new Staff(localPitch[0] - 4 * localPitch[1], localPitch[0], localPitch[1]);
        local.pitchTrack = StaffPitchTrack.linear(width, localPitch[0], localPitch[1], 0);
        return local;
    }

    /** Preserve the curve follower's bounds while separating independently proved rule ink. */
    static boolean crossesPrintedRuleSlurCap(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Staff staff,
            int[] strict,
            int[] pale,
            float gap,
            int threshold) {
        if (strict == null
                || pale == null
                || strict.length < 3
                || pale.length < 3
                || !Float.isFinite(gap)
                || gap < 8
                || Math.abs(strict[2]) != 1
                || pale[2] != strict[2]
                || Math.abs(pale[0] - strict[0]) > gap * .3f
                || (pale[1] - strict[1]) * strict[2] < gap * .5f
                || (pale[1] - strict[1]) * strict[2] > gap * 1.5f
                || threshold < 1
                || threshold > 220) return false;
        if (!staff.sharedRuleTrackChecked) {
            staff.sharedRuleTrackChecked = true;
            staff.sharedRuleTrack =
                    staff.pitchTrack != null && staff.pitchTrack.verified()
                            ? staff.pitchTrack
                            : StaffPitchTrack.forPrintedSlurs(
                                    gray, width, height, staff.top, staff.bottom, staff.gap);
        }
        return DetachedSlurStemCap.crossesPrintedRuleRecovery(
                labels, gray, width, height, strict, pale, gap, threshold, staff.sharedRuleTrack);
    }

    /** A blank-tolerant shaft cannot replace its own terminal beam with a proved slur. */
    private static int[] stemBeforeDetachedSlur(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            int[] attached,
            int threshold,
            boolean corroborate,
            boolean allowSinglePale) {
        if (attached == null) return null;
        float gap = staff.gap;
        int[] strict = attachedRawStem(gray, width, height, head, gap, 1, threshold);
        if (strict == null
                || strict[2] != attached[2]
                || Math.abs(strict[0] - attached[0]) > gap * .3f
                || (attached[1] - strict[1]) * strict[2] <= 0) return attached;
        int[] pale =
                paleStemToSupportedBeam(labels, gray, width, height, head, staff, allowSinglePale);
        if (pale == null
                || pale[2] != attached[2]
                || Math.abs(pale[0] - attached[0]) > gap * .3f
                || (pale[1] - attached[1]) * attached[2] < 0
                || !DetachedSlurStemCap.crossesRecovery(
                        gray, width, height, strict, pale, gap, threshold)) return attached;
        return detectBeamCount(
                                labels,
                                gray,
                                width,
                                height,
                                head,
                                staff,
                                corroborate,
                                allowSinglePale,
                                strict)
                        == 1
                ? strict
                : attached;
    }

    /** A complete curved stroke above an independently rooted terminal rail. */
    static boolean singleBlankTerminalSlurCap(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            int[] coarse,
            int threshold) {
        return singleBlankTerminalSlurCap(
                labels, gray, width, height, head, staff, coarse, threshold, 1);
    }

    private static boolean singleBlankTerminalSlurCap(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            int[] coarse,
            int threshold,
            int terminalRails) {
        if (coarse == null
                || coarse.length < 3
                || Math.abs(coarse[2]) != 1
                || head.maxX() - head.minX() + 1 <= staff.gap * 1.05f) return false;
        float gap = staff.gap;
        int[] strict = attachedRawStem(gray, width, height, head, gap, 0, threshold);
        if (strict == null || strict[2] != coarse[2] || Math.abs(strict[0] - coarse[0]) > gap * .3f)
            return false;
        int end = coarse[1];
        for (int step = 0; step <= Math.round(gap * .35f); step++) {
            int y = coarse[1] - coarse[2] * step;
            if (y < 1 || y >= height - 1) return false;
            if ((gray[y * width + strict[0]] & 255) < threshold) {
                end = y;
                break;
            }
        }
        boolean up = strict[2] < 0;
        if (hasCurvedFlag(labels, gray, width, height, head, gap, coarse[0], coarse[1], up)
                || StemAttachmentEvidence.rootedPaleFlag(labels, gray, width, height, head, gap, coarse[0], coarse[1], up)
                || !DetachedSlurStemCap.matchesSingleBlankCut(
                        gray, width, height, strict[0], end, strict[1], strict[2], gap, threshold))
            return false;
        int inside = Math.round(gap * 1.85f), i = 0;
        int[] railCounts = new int[4];
        for (float distance : new float[] {-.65f, -.4f, .4f, .65f}) {
            int x = strict[0] + Math.round(distance * gap);
            int near = Math.max(0, strict[1] - (up ? 0 : inside));
            int far = Math.min(height - 1, strict[1] + (up ? inside : 0));
            int inner = strict[0] + Math.round(Math.copySign(.4f, distance) * gap);
            railCounts[i++] =
                    thickNonHeadBands(
                            gray, labels, width, height, x, near, far, staff, inner, true);
        }
        return (railCounts[0] == terminalRails
                        && railCounts[1] == terminalRails
                        && railCounts[2] == 0
                        && railCounts[3] == 0)
                || (railCounts[0] == 0
                        && railCounts[1] == 0
                        && railCounts[2] == terminalRails
                        && railCounts[3] == terminalRails);
    }

    /** Shared voices use the same positive rule ownership as ordinary beam counting. */
    private static boolean printedSharedRuleBand(
            byte[] gray, int width, int height, int x, int first, int last, Staff staff) {
        int size = last - first + 1;
        if (size < 3 || size > staff.gap * .55f) return false;
        boolean rule =
                LocalPrintedStaffBand.matchesBeyondStem(
                        gray,
                        width,
                        height,
                        x,
                        staff.top,
                        staff.gap,
                        165,
                        first,
                        last,
                        0,
                        staff.pitchTrack);
        if (!rule) {
            if (!staff.sharedRuleTrackChecked) {
                staff.sharedRuleTrackChecked = true;
                staff.sharedRuleTrack =
                        staff.pitchTrack != null && staff.pitchTrack.verified()
                                ? staff.pitchTrack
                                : StaffPitchTrack.forPrintedSlurs(
                                        gray, width, height, staff.top, staff.bottom, staff.gap);
            }
            rule =
                    staff.sharedRuleTrack != null
                            && staff.sharedRuleTrack.verifiedAt(x)
                            && PrintedRuleInkOwnership.matches(
                                    gray,
                                    width,
                                    height,
                                    x,
                                    first,
                                    last,
                                    staff.top,
                                    staff.gap,
                                    0,
                                    staff.sharedRuleTrack);
        }
        return rule && !BeamBandEvidence.finiteBeamOverRule(gray, width, height, x, first, last, staff, 165);
    }

    static int detectBeamCount(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff,
            List<Component> heads, int staffCount) {
        return detectBeamCount(labels, gray, width, height, head, staff, heads, staffCount, null);
    }

    // A lower member may own less than two spaces of exposed stem. Its own
    // stripes cannot establish a flag when the entire shared stem ends bare.
    private static boolean bareFifth(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float nominal) {
        return sharedDownstem(gray, raw, width, height, head, heads, nominal, false);
    }

    static boolean sharedDownstem(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float nominal, boolean single) {
        if (gray == raw || !RasterEvidence.sameRaster(gray, raw) || gray.length != (long) width * height
                || heads == null || !(nominal >= 8 && nominal <= 30)) return false;
        Component other = null;
        for (var peer : heads) {
            float dx = Math.abs(head.centerX() - peer.centerX());
            float dy = Math.abs(head.centerY() - peer.centerY());
            if (peer == head || dx > nominal * .36f || dy > nominal * 2.35f || dy < .15f * nominal) continue;
            if (other != null || dy < nominal * 1.68f
                    && !(single && dy >= nominal * .85f && dy <= nominal * 1.2f)) return false;
            other = peer;
        }
        if (other == null) return false;
        var top = head.centerY() < other.centerY() ? head : other;
        var bottom = top == head ? other : head;
        int x = Math.round(top.centerX()), y = Math.round(top.centerY());
        int u = Math.round(bottom.centerX()), z = Math.round(bottom.centerY());
        boolean third = z - y < nominal * 1.4f;
        float gap = third ? z - y : (z - y) * .5f;
        return sharedTailInk(gray, raw, width, height, x, y, u, z, gap, single && !third)
                && directionalVoiceShaft(gray, width, height, top, gap, -1) == null
                && directionalVoiceShaft(gray, width, height, bottom, gap, -1) == null;
    }

    private static boolean sharedTailInk(byte[] gray, byte[] raw, int width, int height,
            int x, int y, int u, int z, float gap, boolean needsArc) {
        int end = plainTail(gray, width, height, x, y, u, z, gap);
        if (end == -1 || needsArc && end >= 0) return false;
        int witness = plainTail(raw, width, height, x, y, u, z, gap);
        return witness != -1 && Math.abs(end - witness) < .18f * gap;
    }

    // Positive Y for a bare tip, negative Y for a proved crossing arc.
    // Both planes must independently agree on the tip and the kind of contact.
    static int plainTail(byte[] ink, int w, int h, int x, int y, int u, int z, float gap) {
        return plainTail(ink, w, h, x, y, u, z, gap, false);
    }

    static int plainTail(byte[] ink, int w, int h, int x, int y, int u, int z, float gap,
            boolean ledgerTriad) {
        if (gap < 9 || gap > 26 || x < 4 * gap || x + 4 * gap >= w
                || y < 3 * gap || z + (ledgerTriad ? 4.2f : 3) * gap >= h) return -1;
        // Every accepted shaft crosses this interval without two consecutive
        // blank rows. Check the full envelope of permitted inclines before
        // estimating paper tone or fitting each candidate stem.
        int near = Math.round(gap * .30f), far = Math.round(gap * .76f);
        int margin = Math.round(gap * .1f) + Math.round(gap * .2f);
        boolean previousBlank = false;
        for (int row = z + Math.round(.82f * gap); row <= z + Math.round(1.18f * gap); row++) {
            int lo = row * w + u - far - margin, hi = row * w + u - near + margin;
            while (lo <= hi && (ink[lo] & 255) >= 165) lo++;
            if (lo > hi && previousBlank) return -1;
            previousBlank = lo > hi;
        }
        int threshold = BeamInkThreshold.at(ink, w, h, u, y, z + Math.round(2 * gap), gap);
        int radius = Math.max(1, Math.round(.1f * gap)), flank = Math.round(.35f * gap);
        int best = 0, end = -1, bestX = 0;
        float lean = 0;
        // Trace through both heads, preferring a consistently narrow centerline.
        for (int t = -4; t <= 4; t++) {
            float slope = t * .04f;
            if (Math.abs(u - x - slope * (z - y)) > gap * .25f) continue;
            for (int i = u - Math.round(gap * .76f); i <= u - Math.round(gap * .30f); i++) {
                int score = 0, misses = 0;
                for (int row = y; row <= z + Math.round((ledgerTriad ? 3.85f : 2.55f) * gap); row++) {
                    int p = w * row + i + Math.round((row - z) * slope);
                    if (!stemInk(ink, p, radius, threshold)) {
                        if (++misses >= 2) break;
                        continue;
                    }
                    misses = 0;
                    score++;
                    if ((ink[p] & 255) < threshold) score++;
                    if ((ink[p - flank] & 255) > threshold && (ink[p + flank] & 255) > threshold)
                        score++;
                    if (row < z + gap * 1.30f || score <= best) continue;
                    best = score;
                    bestX = i;
                    lean = slope;
                    end = row;
                }
            }
        }
        if (end < 0 || best < gap * (z - y == gap ? 5.2f : 6.9f)) return -1;
        boolean bare = true;
        int dist = Math.round(gap * .32f);
        for (int row = z + Math.round((ledgerTriad ? 1.26f : .83f) * gap); row <= end + Math.round(.12f * gap); row++) {
            int p = w * row + bestX + Math.round((row - z) * lean);
            for (int k = dist; k <= gap * .85f; k++) {
                if ((ink[p - k] & 255) >= threshold && (ink[p + k] & 255) >= threshold) continue;
                if (row < end - .86f * gap) return -1;
                bare = false;
                break;
            }
            if (!bare) break;
        }
        if (ledgerTriad) return bare && end >= z + 2.5f * gap && end <= z + 3.6f * gap ? end : -1;
        if (bare) return end <= z + 2.38f * gap ? end : -1;
        if (end < z + 1.96f * gap || end > z + 2.48f * gap || best < 9 * gap) return -1;
        int tip = bestX + Math.round((end - z) * lean);
        return crossingBow(ink, w, h, tip, end, gap, threshold) ? -end : -1;
    }

    // A single broad arc can cross an otherwise bare stem. Follow both sides
    // continuously, requiring curvature and a tapered, unsupported free end.
    private static boolean crossingBow(byte[] ink, int w, int h, int x, int y, float gap, int threshold) {
        float bend = 0;
        boolean free = false;
        for (int direction = -1; direction <= 1; direction += 2) {
            int start = Math.round(.43f * gap), reach = Math.round(4 * gap);
            int middle = y - Math.round(.2f * gap);
            float first = 0;
            int weight = 0, last = 0;
            for (int dx = start; dx <= 10 * gap; dx++) {
                int col = x + direction * dx;
                if (col < 1 || col >= w - 1 || middle < gap || middle >= h - gap) {
                    if (dx <= reach) return false;
                    break;
                }
                if ((ink[middle * w + col] & 255) >= threshold) {
                    if (dx <= reach) return false;
                    if (dx >= 5 * gap && last <= .35f * gap && last * (reach - start) < .75f * weight) {
                        int border = Math.round(.35f * gap);
                        if (col < border || col + border >= w) return false;
                        for (int i = 1; i <= border; i++)
                            for (int dy = -border; dy <= border; dy++)
                                if ((ink[(middle + dy) * w + col + direction * i] & 255) < threshold)
                                    return false;
                        free = true;
                    }
                    break;
                }
                int top = middle, bottom = middle;
                while (middle - top < gap && (ink[(top - 1) * w + col] & 255) < threshold) top--;
                while (bottom - middle < gap && (ink[(bottom + 1) * w + col] & 255) < threshold) bottom++;
                last = bottom - top + 1;
                if (last > gap * .90f) return false;
                float center = .5f * (top + bottom);
                if (dx == start) first = center;
                if (dx < reach) weight += last;
                if (dx == reach) bend += center - first;
                middle = Math.round(center);
            }
        }
        return free && Math.abs(bend) > .28f * gap;
    }

    private static boolean stemInk(byte[] ink, int p, int radius, int threshold) {
        for (int k = -radius; k <= radius; k++) if ((ink[p + k] & 255) < threshold) return true;
        return false;
    }

    static int detectBeamCount(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads,
            int staffCount,
            byte[] original) {
        // Adjacent or shared stems in a multi-staff system can carry different beam voices.
        // Pass the original system count: a local beam frame may represent just one staff.
        if (staffCount > 1 && bareFifth(gray, original, width, height, head, heads, staff.gap))
            return 0;
        if (staffCount > 1) {
            int owned =
                    SharedStemBeamOwnership.count(
                            gray,
                            labels,
                            width,
                            height,
                            staff.gap,
                            head.minX(),
                            head.maxX(),
                            head.minY(),
                            head.maxY(),
                            head.centerX(),
                            head.centerY(),
                            (x, first, last) ->
                                    printedSharedRuleBand(
                                            gray, width, height, x, first, last, staff));
            if (owned >= 0) return owned;
        }
        return detectBeamCount(labels, gray, width, height, head, staff, heads, true, original);
    }

    static int detectBeamCount(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads) {
        return detectBeamCount(labels, gray, width, height, head, staff, heads, true);
    }

    private static int detectBeamCount(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads,
            boolean adjudicateRuleFringes) {
        return detectBeamCount(labels, gray, width, height, head, staff, heads, adjudicateRuleFringes, null);
    }

    private static int detectBeamCount(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads,
            boolean adjudicateRuleFringes,
            byte[] original) {
        int[] voiceStem = SingleShaftChords.opposingVoiceStem(gray, width, height, head, staff.gap, heads);
        if (voiceStem != null)
            return detectBeamCount(
                    labels, gray, width, height, head, staff, false, false, voiceStem);
        ObservedStaffRuleFringe.Observation observation =
                adjudicateRuleFringes ? new ObservedStaffRuleFringe.Observation() : null;
        int count =
                detectBeamCount(
                        labels, gray, width, height, head, staff, false, false, null, observation);
        if (count == 1 && displacedDyadHasBareStem(
                gray, original, width, height, head, staff.gap, heads)) return 0;
        if (adjudicateRuleFringes
                && count > 1
                && gray != null
                && heads != null
                && attachedRawStem(gray, width, height, head, staff.gap) == null) {
            int[] shortShaft = attachedRawStem(gray, width, height, head, staff.gap * .65f);
            StaffPitchTrack rules =
                    shortShaft == null
                            ? null
                            : StaffPitchTrack.forPrintedSlurs(
                                    gray, width, height, staff.top, staff.bottom, staff.gap);
            if (rules != null
                    && observation.valid
                    && observation.bands.size() == count
                    && !observation.attached)
                for (Component peer : heads) {
                    if (peer == head
                            || Math.abs(peer.centerX() - head.centerX()) < staff.gap * 2
                            || Math.abs(peer.centerX() - head.centerX()) > staff.gap * 5
                            || Math.abs(peer.centerY() - head.centerY()) > staff.gap * 2) continue;
                    int[] fullPeer = attachedRawStem(gray, width, height, peer, staff.gap);
                    if (fullPeer == null) continue;
                    ObservedStaffRuleFringe.Evidence observed =
                            ObservedStaffRuleFringe.adjudicate(
                                    labels,
                                    gray,
                                    width,
                                    height,
                                    new ShortStemSingleBeamSupport.Head(
                                            head.minX(),
                                            head.minY(),
                                            head.maxX(),
                                            head.maxY(),
                                            head.centerY()),
                                    shortShaft,
                                    new ShortStemSingleBeamSupport.Head(
                                            peer.minX(),
                                            peer.minY(),
                                            peer.maxX(),
                                            peer.maxY(),
                                            peer.centerY()),
                                    fullPeer,
                                    staff.gap,
                                    rules,
                                    observation);
                    if (observed != null) {
                        int revised =
                                detectBeamCount(
                                        observed.labels(), gray, width, height, head, staff);
                        revised = Math.max(revised, observed.protectedRails());
                        if (revised > 0 && revised < count) {
                            int released =
                                    detectBeamCount(
                                            labels, gray, width, height, head, staff, heads, false);
                            return Math.min(revised, released);
                        }
                    }
                }
        }
        if (count > 1) {
            for (Component other : heads) {
                if (other == head) continue;
                int owned =
                        InwardVoiceBeamOwnership.count(
                                gray,
                                labels,
                                width,
                                height,
                                staff.gap,
                                staff.top,
                                staff.bottom,
                                head.minX(),
                                head.maxX(),
                                head.minY(),
                                head.maxY(),
                                head.centerY(),
                                other.minX(),
                                other.maxX(),
                                other.minY(),
                                other.maxY(),
                                other.centerY());
                if (owned >= 0 && owned < count) return owned;
            }
        }
        if (count == 0)
            count =
                    CreaseBeamAttachment.count(
                            gray,
                            width,
                            height,
                            staff.gap,
                            staff.top,
                            staff.bottom,
                            head.minX(),
                            head.maxX(),
                            head.minY(),
                            head.maxY(),
                            head.centerY());
        if (count == 0 && gray != null && head.maxX() - head.minX() + 1 > staff.gap * 1.05f)
            count = detectBeamCount(labels, gray, width, height, head, staff, false, true);
        if (count < 2 && gray != null && head.maxX() - head.minX() + 1 > staff.gap * 1.05f) {
            int[] pale = FadedBeamEvidence.paleStemToDoubleBeam(labels, gray, width, height, head, staff);
            if (pale != null
                    && SingleShaftChords.fadedDoubleBeamJunction(labels, gray, width, height, head, staff, pale))
                count = 2;
            else if (count == 0
                    && pale != null
                    && StemAttachmentEvidence.rootedPaleFlag(
                            labels,
                            gray,
                            width,
                            height,
                            head,
                            staff.gap,
                            pale[0],
                            pale[1],
                            pale[2] < 0)) count = 1;
        }
        // Existing primary-beam evidence plus two independently connected pale shafts
        // can establish three full printed rails without weakening ordinary beam ink.
        if (count > 0
                && count < 3
                && palePairedTripleRails(gray, width, height, head, staff, heads)) return 3;
        // A reduced neighboring mask does not invalidate three complete printed rails.
        if (count == 2 && pairedPrintedRails(gray, width, height, head, staff, heads, 3)) return 3;
        if (count == 2
                && gray != null
                && head.maxX() - head.minX() + 1 > staff.gap * 1.05f
                && singleBeamAtPaleEndpoint(labels, gray, width, height, head, staff)) count = 1;
        if (count > 0
                && gray != null
                && head.maxX() - head.minX() + 1 > staff.gap * 1.05f
                && FadedBeamEvidence.barePaleStemEndpoint(labels, gray, width, height, head, staff)) count = 0;
        if (gray != null && count < 4 && head.maxX() - head.minX() + 1 > staff.gap * 1.05f) {
            int threshold =
                    BeamInkThreshold.at(
                                    gray,
                                    width,
                                    height,
                                    Math.round(head.centerX()),
                                    Math.round(head.centerY() - staff.gap * 5),
                                    Math.round(head.centerY() + staff.gap * 5),
                                    staff.gap)
                            + 5;
            int[] own =
                    attachedRawStem(
                            gray,
                            width,
                            height,
                            head,
                            staff.gap,
                            Math.max(1, Math.round(staff.gap * .16f)),
                            threshold);
            if (own != null && Math.abs(own[1] - head.centerY()) >= staff.gap * 5.5f) {
                int[] compact =
                        attachedRawStem(
                                gray,
                                width,
                                height,
                                head,
                                staff.gap,
                                Math.max(1, Math.round(staff.gap * .16f)),
                                Math.max(60, Math.round(threshold * .8f)));
                if (compact != null
                        && compact[2] == own[2]
                        && Math.abs(compact[1] - head.centerY()) < staff.gap * 5.5f
                        && (own[1] - compact[1]) * own[2] >= staff.gap * .65f) own = compact;
            }
            if (count > 0
                    && OutlinedBeamInk.count(gray, width, height, own, head.centerY(), staff.gap) > 0)
                return count;
            if (own != null && Math.abs(own[1] - head.centerY()) < staff.gap * 8.5f)
                for (Component other : heads) {
                    float distance = Math.abs(other.centerX() - head.centerX());
                    if (other == head
                            || distance < staff.gap * .95f
                            || distance > staff.gap * WideTripleBeamInk.MAX_FOUR_RAIL_SPAN_GAPS
                            || (distance > staff.gap * 4 && count != 3)
                            || Math.abs(other.centerY() - head.centerY()) > staff.gap * 2
                            || other.maxX() - other.minX() + 1 <= staff.gap * 1.05f) continue;
                    int[] pair =
                            attachedRawStem(
                                    gray,
                                    width,
                                    height,
                                    other,
                                    staff.gap,
                                    Math.max(1, Math.round(staff.gap * .16f)),
                                    threshold);
                    if (pair == null || Math.abs(pair[1] - other.centerY()) > staff.gap * 8.5f)
                        continue;
                    if (WideTripleBeamInk.countFour(gray, width, height, own, pair, staff.gap) == 4)
                        return 4;
                    if (distance > staff.gap * 4 || (count < 2 && distance > staff.gap * 3))
                        continue;
                    int paired =
                            distance > staff.gap * 3
                                    ? WideTripleBeamInk.count(
                                            gray, width, height, own, pair, staff.gap)
                                    : PairedGraceBeamInk.countFullSize(
                                            gray,
                                            width,
                                            height,
                                            own,
                                            pair,
                                            staff.gap,
                                            staff.top,
                                            staff.pitchTrack);
                    // Longer shafts need all three independently aligned beam cores.
                    // Keep the ordinary two-beam recovery within its original stem bound.
                    boolean longShaft =
                            Math.abs(own[1] - head.centerY()) >= staff.gap * 5.5f
                                    || Math.abs(pair[1] - other.centerY()) > staff.gap * 5.5f;
                    if (paired > count && (!longShaft || paired == 3)) return paired;
                }
        }
        if (gray != null
                && head.maxX() - head.minX() + 1 <= staff.gap * 1.05f
                && head.maxY() - head.minY() + 1 <= staff.gap * 1.2f) {
            int threshold =
                    BeamInkThreshold.at(
                                    gray,
                                    width,
                                    height,
                                    Math.round(head.centerX()),
                                    Math.round(head.centerY() - staff.gap * 5),
                                    Math.round(head.centerY() + staff.gap * 5),
                                    staff.gap)
                            + 5;
            int[] own =
                    attachedRawStem(
                            gray,
                            width,
                            height,
                            head,
                            staff.gap * .75f,
                            Math.max(1, Math.round(staff.gap * .16f)),
                            threshold);
            if (count != 1 && (own == null || head.centerY() - own[1] >= staff.gap * 3.3f)) {
                int localThreshold =
                        BeamInkThreshold.at(
                                        gray,
                                        width,
                                        height,
                                        Math.round(head.centerX()),
                                        Math.round(head.centerY() - staff.gap * 2.8f),
                                        Math.round(head.centerY() - staff.gap * .45f),
                                        staff.gap)
                                + 5;
                if (localThreshold < threshold) {
                    int[] local =
                            attachedRawStem(
                                    gray,
                                    width,
                                    height,
                                    head,
                                    staff.gap * .75f,
                                    Math.max(1, Math.round(staff.gap * .16f)),
                                    localThreshold);
                    if (local != null && local[2] < 0 && head.centerY() - local[1] < staff.gap * 3.3f)
                        own = local;
                }
            }
            // Reduced segmentation ovals also occur on long metrical shafts.
            // Recover a third rail only from two attached, complete shafts and
            // the existing five-column proof of three continuous beam cores.
            if (count == 2) {
                int ownLimit =
                        head.centerY() < staff.top - staff.gap * 2.5f
                                        || head.centerY() > staff.bottom + staff.gap * 2.5f
                                ? 12
                                : 9;
                int[] fullOwn =
                        attachedRawStem(
                                gray,
                                width,
                                height,
                                head,
                                staff.gap,
                                Math.max(1, Math.round(staff.gap * .16f)),
                                threshold,
                                ownLimit);
                if (fullOwn != null && Math.abs(fullOwn[1] - head.centerY()) >= staff.gap * 4.8f)
                    for (Component other : heads) {
                        if (other == head
                                || Math.abs(other.centerX() - head.centerX()) < staff.gap * .95f
                                || Math.abs(other.centerX() - head.centerX()) > staff.gap * 3
                                || Math.abs(other.centerY() - head.centerY()) > staff.gap * 2.5f)
                            continue;
                        int pairLimit =
                                other.centerY() < staff.top - staff.gap * 2.5f
                                                || other.centerY() > staff.bottom + staff.gap * 2.5f
                                        ? 12
                                        : 9;
                        int[] fullPair =
                                attachedRawStem(
                                        gray,
                                        width,
                                        height,
                                        other,
                                        staff.gap,
                                        Math.max(1, Math.round(staff.gap * .16f)),
                                        threshold,
                                        pairLimit);
                        if (PairedGraceBeamInk.countFullSize(
                                        gray, width, height, fullOwn, fullPair, staff.gap)
                                == 3) return 3;
                    }
            }
            boolean pairedGrace = false;
            if (own != null && Math.abs(own[1] - head.centerY()) < staff.gap * 4.8f)
                for (Component other : heads) {
                    if (other == head
                            || Math.abs(other.centerX() - head.centerX()) < staff.gap * .95f
                            || Math.abs(other.centerX() - head.centerX()) > staff.gap * 3
                            || Math.abs(other.centerY() - head.centerY()) > staff.gap * 1.3f
                            || other.maxX() - other.minX() + 1 > staff.gap * 1.05f
                            || other.maxY() - other.minY() + 1 > staff.gap * 1.2f) continue;
                    // A faint companion stem may fail tracing. Its small oval still
                    // rules out treating a shared beam corner as a solitary slash.
                    pairedGrace = true;
                    int[] pair =
                            attachedRawStem(
                                    gray,
                                    width,
                                    height,
                                    other,
                                    staff.gap * .75f,
                                    Math.max(1, Math.round(staff.gap * .16f)),
                                    threshold);
                    if (pair == null || Math.abs(pair[1] - other.centerY()) > staff.gap * 4.8f)
                        continue;
                    int paired =
                            PairedGraceBeamInk.count(gray, width, height, own, pair, staff.gap);
                    // A compact head mask can belong to an ordinary long-stemmed run.
                    // Three full-size cores at five columns outrank a compact two-core fit.
                    if (paired > 0 && count >= 2) {
                        int ownLimit =
                                head.centerY() < staff.top - staff.gap * 2.5f
                                                || head.centerY() > staff.bottom + staff.gap * 2.5f
                                        ? 12
                                        : 9;
                        int pairLimit =
                                other.centerY() < staff.top - staff.gap * 2.5f
                                                || other.centerY() > staff.bottom + staff.gap * 2.5f
                                        ? 12
                                        : 9;
                        int[] fullOwn =
                                attachedRawStem(
                                        gray,
                                        width,
                                        height,
                                        head,
                                        staff.gap,
                                        Math.max(1, Math.round(staff.gap * .16f)),
                                        threshold,
                                        ownLimit);
                        int[] fullPair =
                                attachedRawStem(
                                        gray,
                                        width,
                                        height,
                                        other,
                                        staff.gap,
                                        Math.max(1, Math.round(staff.gap * .16f)),
                                        threshold,
                                        pairLimit);
                        if (PairedGraceBeamInk.countFullSize(
                                        gray, width, height, fullOwn, fullPair, staff.gap)
                                == 3) return 3;
                    }
                    if (paired > 0) return paired;
                }
            if (!pairedGrace
                    && own != null
                    && own[2] < 0
                    && head.centerY() - own[1] < staff.gap * 3.3f
                    && SlashedGraceFlagInk.count(
                                    gray,
                                    width,
                                    height,
                                    head.centerX(),
                                    head.centerY(),
                                    own[0],
                                    staff.gap)
                            == 1) {
                // A thick straight rail can imitate both miniature flag diagonals.
                // Preserve an established double beam only with the existing complete
                // attached-rail proof and its independent curved-flag rejection.
                int[] doubleBeam =
                        count >= 2
                                ? FadedBeamEvidence.paleStemToDoubleBeam(labels, gray, width, height, head, staff)
                                : null;
                boolean straightPair =
                        count == 2
                                && doubleBeam == null
                                && pairedPrintedRails(gray, width, height, head, staff, heads, 2);
                if (!straightPair
                        && (doubleBeam == null
                                || StemAttachmentEvidence.rootedPaleFlag(
                                        labels,
                                        gray,
                                        width,
                                        height,
                                        head,
                                        staff.gap,
                                        doubleBeam[0],
                                        doubleBeam[1],
                                        doubleBeam[2] < 0))) return 1;
            }
        }
        if (gray != null && !HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, head, staff.gap)) {
            int[] own = attachedRawStem(gray, width, height, head, staff.gap);
            if (own != null
                    && !thinShaftRun(
                            gray, width, height, head, own[0], own[1], own[2], staff.gap, 170))
                for (Component other : heads) {
                    if (other == head
                            || Math.abs(other.centerX() - head.centerX()) > staff.gap * .35f
                            || Math.abs(other.centerY() - head.centerY()) < staff.gap * .7f
                            || Math.abs(other.centerY() - head.centerY()) > staff.gap * 2.5f
                            || HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, other, staff.gap))
                        continue;
                    int[] shared = attachedRawStem(gray, width, height, other, staff.gap);
                    if (shared == null
                            || shared[2] == own[2]
                            || shared[0] < head.minX() - staff.gap * .2f
                            || shared[0] > head.maxX() + staff.gap * .2f
                            || (shared[1] - head.centerY()) * shared[2] < staff.gap * 2.3f
                            || !thinShaftRun(
                                    gray, width, height, head, shared[0], shared[1], shared[2],
                                    staff.gap, 170)) continue;
                    int common = detectBeamCount(labels, gray, width, height, other, staff);
                    if (common != count) return common;
                }
        }
        // Uneven paper may hide one flank of a faint shaft. Established
        // counts and complete paired rails take priority over this recovery.
        if (count == 0 && gray != null && head.maxX() - head.minX() + 1 > staff.gap * 1.05f) {
            int[] gradient =
                    StemAttachmentEvidence.paleStemToSupportedBeamAtThreshold(
                            labels, gray, width, height, head, staff, false, 245, true);
            if (gradient != null
                    && SingleShaftChords.fadedDoubleBeamJunction(labels, gray, width, height, head, staff, gradient))
                return 2;
        }
        if (count == 0 && palePairedSingleRail(gray, width, height, head, staff, heads)) return 1;
        if (count == 0 && validatedPaleDoubleRails(labels, gray, width, height, head, staff, heads))
            return 2;
        if (count == 0
                && semanticOppositeDoubleRails(labels, gray, width, height, head, staff, heads))
            return 2;
        if (count == 1 && staff.count == 1 && StemOwnedBeamlet.terminalPair(
                gray, original, width, height, observation, head.centerX(), head.centerY(), staff.gap)) return 2;
        if (count == 1 && observation != null && observation.valid && observation.upward
                && observation.attached && PairedTremoloInk.doubleFlagReturn(gray, original, width, height,
                        observation.stemX, observation.stemEnd, head.centerX(), head.centerY(), staff.gap)) return 2;
        count = ObservedStaffRuleFringe.withoutPreparationFringes(
                labels, gray, original, width, height, staff.gap, observation, count);
        if (count == 1 && staff.count == 2 && head.area() >= 1.20f*staff.gap*staff.gap
                && observation != null && observation.valid
                && observation.attached && !observation.upward && observation.stemEnd-head.centerY() >= 2.8f*staff.gap
                && bareCrossingEnd(labels,gray,original,width,height,observation.stemX,observation.stemEnd,staff.gap))
            return 0;
        if (count < 2 || gray == null) return count;
        int[] stem = attachedRawStem(gray, width, height, head, staff.gap);
        if (stem == null) {
            if (count == 2 && staff.count == 1 && original != null && original != gray
                    && staff.gap >= 11 && head.area() >= staff.gap * staff.gap * .67f
                    && head.centerY() > staff.bottom - staff.gap * 2
                    && head.centerY() < staff.bottom - staff.gap * .7f
                    && bareStaccatoStem(gray, original, width, height, head, staff)) return 0;
            return count;
        }
        if (count==2 && stem[2]==-1 && staff.count==1 && head.area()>=.6f*staff.gap*staff.gap
                && ruledFlagReturn(gray,original,width,height,stem[0],stem[1],head.centerY(),staff.gap)) return 1;
        if (count == 2 && stem[2] == -1 && staff.count == 1 && head.area() >= .55f * staff.gap * staff.gap
                && ObservedStaffRuleFringe.singleUpstemEnd(labels, gray, original, width, height,
                        head.centerX(), head.centerY(), stem[0], staff.gap)) {
            boolean preceding = false;
            for (var peer : heads) {
                float distance = head.centerX() - peer.centerX();
                if (peer != head && Math.abs(distance) < .55f * staff.gap
                        && Math.abs(head.centerY() - peer.centerY()) < 3.0f * staff.gap) {
                    preceding = false;
                    break;
                }
                if (distance > 1.6f * staff.gap && distance < 4.5f * staff.gap
                        && Math.abs(head.centerY() - peer.centerY()) < 2.8f * staff.gap) preceding = true;
            }
            if (preceding) return 1;
        }
        for (var other : heads) {
            float distance = (head.centerY() - other.centerY()) * stem[2];
            if (other == head
                    || distance < staff.gap
                    || distance > staff.gap * 6
                    || Math.abs(other.centerX() - head.centerX()) > staff.gap * .5f) continue;
            int[] anchor = attachedRawStem(gray, width, height, other, staff.gap);
            if (anchor == null
                    || anchor[2] != stem[2]
                    || Math.abs(anchor[0] - stem[0]) > staff.gap * .2f
                    || Math.abs(anchor[1] - stem[1]) > staff.gap * .3f) continue;
            int common = detectBeamCount(labels, gray, width, height, other, staff);
            if (common == count - 1
                    && detectBeamCount(labels, gray, width, height, head, staff, true) == common)
                return common;
        }
        return count;
    }

    // A long flag can leave three stripes where it crosses successive staff
    // rules. Check for just one displaced return and a clear second-root lane.
    static boolean ruledFlagReturn(byte[] a, byte[] b, int w, int h,
            int stem, int top, float y, float nominal) {
        if (a==b || a==null || b==null || a.length!=(long)w*h || b.length!=a.length
                || !(nominal>=10 && nominal<=26 && y-top>=2.97f*nominal && y-top<=3.55f*nominal)
                || stem<2*nominal || stem+2*nominal>=w || top<nominal || y>=h) return false;
        float g=(y-top)*.31f;
        int clear=0, lower=0, middle=0, shoulders=0, cross=0;
        int near=Math.round(.43f*g), far=Math.round(.58f*g);
        for (int dy=0;dy<=2.85f*g;dy++) {
            int at=(top+dy)*w+stem;
            boolean rule=true;
            for(int dx=near;dx<=far;dx++) {
                if (Math.max(a[at-dx]&255,b[at-dx]&255)>=150
                        || Math.max(a[at+dx]&255,b[at+dx]&255)>=150) rule=false;
            }
            if (dy<=.34f*g) {
                if (rule) cross++;
                continue;
            }
            if (dy<1.36f*g) {
                if (!rule && Math.max(a[at+near]&255,b[at+near]&255)<150) shoulders++;
                continue;
            }
            if (rule && Math.abs(dy-2.1f*g)<.29f*g) { middle++; continue; }
            for (int dx=near;dx<=far;dx++) {
                if ((dy>=1.56f*g && dy<=1.80f*g || dy>=2.34f*g && dy<=2.78f*g) && Math.min(a[at+dx]&255,b[at+dx]&255)<150) return false;
            }
            int start=-1,end=-1;
            for(int dx=far+1;dx<1.25f*g;dx++) {
                if (Math.max(a[at+dx]&255,b[at+dx]&255)>=150) continue;
                if (start<0) start=dx;
                end=dx;
            }
            if (start<0 || end-start+1>.39f*g) continue;
            clear++;
            if (dy>=2.37f*g && start<1.01f*g) lower++;
        }
        return cross>=.13f*g && shoulders>=1 && middle>=.12f*g && middle<=.46f*g
                && clear>=.73f*g && lower>=.22f*g;
    }

    static boolean detachedSecondaryHook(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float gap) {
        if (gray == null || raw == null || gap < 10 || gap > 36) return false;
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem == null) return false;
        for (var other : heads) {
            float dx = Math.abs(other.centerX() - head.centerX());
            if (dx < gap * 1.25f || dx > gap * 2.6f || Math.abs(other.centerY() - head.centerY()) > gap * 2) continue;
            int[] peer = attachedRawStem(gray, width, height, other, gap);
            if (peer == null || peer[2] != stem[2]) continue;
            if (OutlinedHookHead.detached(labels, gray, width, height, stem, peer, gap)
                    && (raw == gray || OutlinedHookHead.detached(labels, raw, width, height, stem, peer, gap)))
                return true;
        }
        return false;
    }

    /** Five-column full-size rail evidence between two independently attached shafts. */
    private static boolean palePairedSingleRail(
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads) {
        if (gray == null || heads == null) return false;
        float gap = staff.gap;
        int threshold = 205;
        int ownLimit =
                head.centerY() < staff.top - gap * 2.5f || head.centerY() > staff.bottom + gap * 2.5f
                        ? 12
                        : 9;
        int[] own =
                attachedRawStem(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        Math.max(1, Math.round(gap * .16f)),
                        threshold,
                        ownLimit);
        if (own == null) return false;
        for (Component other : heads) {
            if (other == head
                    || Math.abs(other.centerX() - head.centerX()) < gap * .95f
                    || Math.abs(other.centerX() - head.centerX()) > gap * 5
                    || Math.abs(other.centerY() - head.centerY()) > gap * 5) continue;
            int pairLimit =
                    other.centerY() < staff.top - gap * 2.5f
                                    || other.centerY() > staff.bottom + gap * 2.5f
                            ? 12
                            : 9;
            int[] pair =
                    attachedRawStem(
                            gray,
                            width,
                            height,
                            other,
                            gap,
                            Math.max(1, Math.round(gap * .16f)),
                            threshold,
                            pairLimit);
            if (PairedGraceBeamInk.countSinglePrinted(
                            gray, width, height, own, pair, gap, staff.top, staff.pitchTrack)
                    == 1) return true;
            if (PrintedSingleBeamPath.connectsAfterRuleContact(
                    gray, width, height, own, pair, head.centerY(), other.centerY(),
                    gap, staff.top, staff.pitchTrack)) return true;
        }
        return false;
    }

    private static boolean validatedPaleDoubleRails(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads) {
        if (gray == null || heads == null) return false;
        float gap = staff.gap;
        int threshold = 245;
        int ownLimit =
                head.centerY() < staff.top - gap * 2.5f || head.centerY() > staff.bottom + gap * 2.5f
                        ? 12
                        : 9;
        int[] own =
                attachedRawStem(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        Math.max(1, Math.round(gap * .16f)),
                        threshold,
                        ownLimit);
        if (own == null || Math.abs(own[1] - head.centerY()) > gap * 5.5f) return false;
        for (Component other : heads) {
            if (other == head
                    || Math.abs(other.centerX() - head.centerX()) < gap * .95f
                    || Math.abs(other.centerX() - head.centerX()) > gap * 5
                    || Math.abs(other.centerY() - head.centerY()) > gap * 5) continue;
            int pairLimit =
                    other.centerY() < staff.top - gap * 2.5f
                                    || other.centerY() > staff.bottom + gap * 2.5f
                            ? 12
                            : 9;
            int[] pair = FadedBeamEvidence.paleStemEndpoint(labels, gray, width, height, other, staff);
            if (pair == null || detectBeamCount(labels, gray, width, height, other, staff) < 1)
                continue;
            if (PairedGraceBeamInk.countPrintedSize(
                            gray, width, height, own, pair, gap, staff.top, staff.pitchTrack)
                    == 2) {
                int[] proved = FadedBeamEvidence.paleDoubleRailBodyEndpoint(labels, gray, width, height, head, staff);
                if (proved != null) return true;
            }
        }
        return false;
    }

    /** A longer artwork trace cannot erase a strongly owned opposing beam shaft. */
    private static boolean semanticOppositeDoubleRails(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads) {
        if (labels == null || gray == null || heads == null) return false;
        float gap = staff.gap;
        int direction = strongSemanticShaftDirection(labels, width, height, head, gap);
        if (direction == 0) return false;
        int threshold =
                BeamInkThreshold.at(
                                gray,
                                width,
                                height,
                                Math.round(head.centerX()),
                                Math.round(head.centerY() - gap * 5),
                                Math.round(head.centerY() + gap * 5),
                                gap)
                        + 5;
        int[] competing =
                attachedRawStem(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        Math.max(1, Math.round(gap * .16f)),
                        threshold,
                        9);
        if (competing == null
                || competing[2] == direction
                || Math.abs(competing[1] - head.centerY()) <= gap * 5.5f) return false;
        int[] own = directionalVoiceShaft(gray, width, height, head, gap, direction);
        if (own == null || Math.abs(own[1] - head.centerY()) > gap * 5.5f) return false;
        for (Component other : heads) {
            if (other == head
                    || Math.abs(other.centerX() - head.centerX()) < gap * .95f
                    || Math.abs(other.centerX() - head.centerX()) > gap * 5
                    || Math.abs(other.centerY() - head.centerY()) > gap * 5
                    || strongSemanticShaftDirection(labels, width, height, other, gap) != direction
                    || detectBeamCount(labels, gray, width, height, other, staff) != 2) continue;
            int ink =
                    BeamInkThreshold.at(
                                    gray,
                                    width,
                                    height,
                                    Math.round(other.centerX()),
                                    Math.round(other.centerY() - gap * 5),
                                    Math.round(other.centerY() + gap * 5),
                                    gap)
                            + 5;
            int[] pair =
                    attachedRawStem(
                            gray,
                            width,
                            height,
                            other,
                            gap,
                            Math.max(1, Math.round(gap * .16f)),
                            ink,
                            9);
            if (pair == null
                    || pair[2] != direction
                    || Math.abs(pair[1] - other.centerY()) > gap * 5.5f
                    || !thinShaftRun(
                            gray, width, height, other, pair[0], pair[1], direction, gap, 170))
                continue;
            if (PairedGraceBeamInk.countPrintedSize(
                            gray, width, height, own, pair, gap, staff.top, staff.pitchTrack)
                    == 2) return true;
        }
        return false;
    }

    private static int strongSemanticShaftDirection(
            byte[] labels, int width, int height, Component head, float gap) {
        int above = 0, below = 0;
        int top = Math.max(0, Math.round(head.centerY() - gap * 4.8f)),
                bottom = Math.min(height - 1, Math.round(head.centerY() + gap * 4.8f)),
                nearTop = Math.max(0, Math.round(head.centerY() - gap * .15f)),
                nearBottom = Math.min(height - 1, Math.round(head.centerY() + gap * .15f));
        for (int x = Math.max(0, Math.round(head.minX() - gap * .28f));
                x <= Math.min(width - 1, Math.round(head.maxX() + gap * .28f));
                x++) {
            above = Math.max(above, countVertical(labels, width, x, top, nearTop));
            below = Math.max(below, countVertical(labels, width, x, nearBottom, bottom));
        }
        int maximum = Math.max(above, below), minimum = Math.min(above, below);
        if (maximum < gap * 2.3f || minimum > maximum * .2f) return 0;
        return above > below ? -1 : 1;
    }

    private static boolean palePairedTripleRails(
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads) {
        if (gray == null || heads == null) return false;
        float gap = staff.gap;
        int threshold = 205;
        int ownLimit =
                head.centerY() < staff.top - gap * 2.5f || head.centerY() > staff.bottom + gap * 2.5f
                        ? 12
                        : 9;
        int[] own =
                attachedRawStem(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        Math.max(1, Math.round(gap * .16f)),
                        threshold,
                        ownLimit);
        if (own == null) return false;
        for (Component other : heads) {
            if (other == head
                    || Math.abs(other.centerX() - head.centerX()) < gap * .95f
                    || Math.abs(other.centerX() - head.centerX()) > gap * 5
                    || Math.abs(other.centerY() - head.centerY()) > gap * 5) continue;
            int pairLimit =
                    other.centerY() < staff.top - gap * 2.5f
                                    || other.centerY() > staff.bottom + gap * 2.5f
                            ? 12
                            : 9;
            int[] pair =
                    attachedRawStem(
                            gray,
                            width,
                            height,
                            other,
                            gap,
                            Math.max(1, Math.round(gap * .16f)),
                            threshold,
                            pairLimit);
            if (PairedGraceBeamInk.countPrintedSize(
                            gray, width, height, own, pair, gap, staff.top, staff.pitchTrack)
                    == 3) return true;
        }
        return false;
    }

    /** A shaded core needs a complete owned single rail before displacing a false counter. */
    static boolean filledSinglePrintedRail(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads) {
        float gap = staff.gap;
        if (!PrintedSingleRailCore.proved(
                gray,
                width,
                height,
                head.minX(),
                head.minY(),
                head.maxX(),
                head.maxY(),
                head.centerX(),
                head.centerY(),
                gap)) return false;
        int[] own =
                attachedRawStem(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        Math.max(1, Math.round(gap * .16f)),
                        205,
                        9);
        if (own == null
                || Math.abs(own[1] - head.centerY()) < gap * 2.3f
                || Math.abs(own[1] - head.centerY()) > gap * 5.5f
                || !thinShaftRun(gray, width, height, head, own[0], own[1], own[2], gap, 170))
            return false;
        for (Component other : heads) {
            if (other == head
                    || Math.abs(other.centerX() - head.centerX()) < gap * 2
                    || Math.abs(other.centerX() - head.centerX()) > gap * 5
                    || Math.abs(other.centerY() - head.centerY()) > gap * 2) continue;
            int beams = detectBeamCount(labels, gray, width, height, other, staff);
            if (beams == 0
                    || PrintedNoteValues.detectUnbeamedDuration(labels, gray, width, height, other, gap, beams, heads)
                            >= ScoreNoteEvent.DURATION_HALF) continue;
            int[] pair =
                    attachedRawStem(
                            gray,
                            width,
                            height,
                            other,
                            gap,
                            Math.max(1, Math.round(gap * .16f)),
                            205,
                            9);
            if (pair == null
                    || pair[2] != own[2]
                    || Math.abs(pair[1] - other.centerY()) < gap * 2.3f
                    || Math.abs(pair[1] - other.centerY()) > gap * 5.5f
                    || !thinShaftRun(
                            gray, width, height, other, pair[0], pair[1], pair[2], gap, 170))
                continue;
            int side = Integer.signum(pair[0] - own[0]);
            int top = Math.max(0, own[1] - Math.round(gap * (own[2] < 0 ? .2f : 2.2f)));
            int bottom = Math.min(height - 1, own[1] + Math.round(gap * (own[2] < 0 ? 2.2f : .2f)));
            boolean one = true;
            for (float distance : new float[] {.35f, .65f, 1f})
                for (int threshold : new int[] {165, 175, 185, 205}) {
                    int x = own[0] + side * Math.round(gap * distance);
                    if (BeamBandEvidence.thickNonHeadBandsAtThreshold(
                                    gray,
                                    labels,
                                    width,
                                    height,
                                    x,
                                    top,
                                    bottom,
                                    staff,
                                    threshold,
                                    own[0] + side * Math.round(gap * .4f))
                            != 1) one = false;
                }
            if (one
                    && PrintedRuleCrossingBeamPath.connects(
                            labels,
                            gray,
                            width,
                            height,
                            own,
                            pair,
                            gap,
                            staff.top,
                            staff.pitchTrack)) return true;
        }
        return false;
    }

    static boolean completeJunctionOwnedDoubleRails(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component target,
            Staff frame,
            List<Component> heads,
            List<Staff> staffs,
            List<MeasureRegion> measures,
            int measureIndex,
            java.util.Set<Component> pairedRailHeads,
            java.util.Map<?, ?> attached,
            java.util.Map<?, ?> detached,
            java.util.Map<?, ?> endpoints,
            java.util.List<PairedTremoloInk.Pair> paired,
            java.util.Map<Integer, Component> pairedComponents,
            java.util.List<Component> roster) {
        if (gray == null || frame == null || measureIndex < 0 || measureIndex >= measures.size())
            return false;
        Staff physical = StaffHeadAssignment.nearestHeadStaff(staffs, target.centerY());
        if (physical == null) return false;
        MeasureRegion measure = measures.get(measureIndex);
        if (measureIndex > 0 && measure.equals(measures.get(measureIndex - 1))
                || measureIndex + 1 < measures.size()
                        && measure.equals(measures.get(measureIndex + 1))) return false;
        int left = (int) Math.ceil(measure.left() * width),
                right = (int) Math.floor(measure.right() * width),
                top = (int) Math.ceil(measure.top() * height),
                bottom = (int) Math.floor(measure.bottom() * height);
        float gap = frame.gap;
        int[] raw = attachedRawStem(gray, width, height, target, gap),
                up = directionalVoiceShaft(gray, width, height, target, gap, -1),
                down = directionalVoiceShaft(gray, width, height, target, gap, 1);
        int[] sole = up == null ? down : down == null ? up : null;
        if (raw == null || sole == null || !java.util.Arrays.equals(raw, sole)) return false;
        var owners = new java.util.ArrayList<Component>();
        var stems = new java.util.IdentityHashMap<Component, int[]>();
        var peers = new java.util.ArrayList<Component>();
        for (Component other : heads) {
            if (StaffHeadAssignment.nearestHeadStaff(staffs, other.centerY()) != physical) continue;
            if (ScoreGeometry.containingMeasureForStaff(
                            measures,
                            other.centerX() / width,
                            other.centerY() / height,
                            physical,
                            height)
                    != measureIndex) continue;
            peers.add(other);
            int[] r = attachedRawStem(gray, width, height, other, gap),
                    u = directionalVoiceShaft(gray, width, height, other, gap, -1),
                    d = directionalVoiceShaft(gray, width, height, other, gap, 1);
            int[] s = u == null ? d : d == null ? u : null;
            if (r == null || s == null || !java.util.Arrays.equals(r, s) || r[2] != raw[2])
                continue;
            if (pairedRailHeads.contains(other)
                    || attached.containsKey(other)
                    || detached.containsKey(other)
                    || endpoints.containsKey(other)) return false;
            if (other.minX() < left
                    || other.maxX() > right
                    || other.minY() < top
                    || other.maxY() > bottom
                    || r[0] < left
                    || r[0] > right
                    || r[1] < top
                    || r[1] > bottom) return false;
            for (var pair : paired)
                for (var ids : java.util.List.of(pair.firstIds(), pair.secondIds()))
                    for (int id : ids) if (pairedComponents.get(id) == other) return false;
            owners.add(other);
            stems.put(other, r);
        }
        owners.sort(java.util.Comparator.comparingDouble(c -> c.centerX()));
        if (owners.size() < 3 || owners.size() > 32 || !owners.contains(target)) return false;
        Component first = owners.get(0), last = owners.get(owners.size() - 1);
        if (stems.get(first)[0] - gap < left || stems.get(last)[0] + gap > right) return false;
        for (Component peer : peers)
            if (peer.centerX() >= first.centerX()
                    && peer.centerX() <= last.centerX()
                    && !owners.contains(peer)) return false;
        for (Component peer : roster)
            if (!owners.contains(peer)
                    && StaffHeadAssignment.nearestHeadStaff(staffs, peer.centerY()) == physical
                    && ScoreGeometry.containingMeasureForStaff(
                                    measures,
                                    peer.centerX() / width,
                                    peer.centerY() / height,
                                    physical,
                                    height)
                            == measureIndex
                    && peer.maxX() >= stems.get(first)[0]
                    && peer.minX() <= stems.get(last)[0]) return false;
        float[] xs = new float[owners.size()], ys = new float[owners.size()];
        var used = new java.util.HashSet<Integer>();
        int previousRaw = -1, previousTrace = -1, previousBridgeRight = -1;
        for (int i = 0; i < owners.size(); i++) {
            Component c = owners.get(i);
            int[] r = stems.get(c);
            if (!used.add(r[0])) return false;
            var traced =
                    PairedTremoloInk.stem(gray, width, height, c.centerX(), c.centerY(), gap, -r[2]);
            if (traced == null || traced.endY() != r[1] || traced.headY() != Math.round(c.centerY()))
                return false;
            int lo = Math.min(r[0], traced.x()), hi = Math.max(r[0], traced.x());
            if (i > 0
                    && (r[0] <= previousRaw
                            || traced.x() <= previousTrace
                            || lo <= previousBridgeRight)) return false;
            if (traced.x() < left
                    || traced.x() > right
                    || i == 0 && traced.x() - gap < left
                    || i == owners.size() - 1 && traced.x() + gap > right) {
                return false;
            }
            if (traced.x() != r[0]
                    && !PairedTremoloInk.sameShaftInk(
                            gray,
                            width,
                            height,
                            c.centerX(),
                            c.centerY(),
                            gap,
                            -r[2],
                            r[0],
                            Math.round(c.centerY()),
                            r[1],
                            traced,
                            left,
                            right,
                            top,
                            bottom)) return false;
            previousRaw = r[0];
            previousTrace = traced.x();
            previousBridgeRight = hi;
            xs[i] = c.centerX();
            ys[i] = c.centerY();
        }
        if (!CompleteBeamGroupInk.proves(gray, width, height, xs, ys, gap, -raw[2])) return false;
        int index = owners.indexOf(target);
        for (int adjacent : new int[] {index - 1, index + 1}) {
            if (adjacent < 0 || adjacent >= owners.size()) continue;
            Component a = owners.get(Math.min(index, adjacent)),
                    b = owners.get(Math.max(index, adjacent));
            int[] as = stems.get(a), bs = stems.get(b);
            for (var observed :
                    PairedGraceBeamInk.observeDoubleBands(
                            gray, width, height, as, bs, gap, frame.top, frame.pitchTrack))
                if (InclusiveRailBandOwnership.proves(
                        observed,
                        labels,
                        gray,
                        width,
                        height,
                        owners.size(),
                        as,
                        bs,
                        Math.round(a.centerY()),
                        Math.round(b.centerY()),
                        left,
                        right,
                        top,
                        bottom,
                        gap,
                        frame.top,
                        frame.pitchTrack)) {
                    return true;
                }
        }
        return false;
    }

    static boolean pairedPrintedRails(
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads,
            int expected) {
        if (gray == null || heads == null) return false;
        float gap = staff.gap;
        int threshold =
                BeamInkThreshold.at(
                                gray,
                                width,
                                height,
                                Math.round(head.centerX()),
                                Math.round(head.centerY() - gap * 5),
                                Math.round(head.centerY() + gap * 5),
                                gap)
                        + 5;
        int ownLimit =
                head.centerY() < staff.top - gap * 2.5f || head.centerY() > staff.bottom + gap * 2.5f
                        ? 12
                        : 9;
        int[] own =
                attachedRawStem(
                        gray,
                        width,
                        height,
                        head,
                        gap,
                        Math.max(1, Math.round(gap * .16f)),
                        threshold,
                        ownLimit);
        if (own == null) return false;
        for (Component other : heads) {
            if (other == head
                    || Math.abs(other.centerX() - head.centerX()) < gap * .95f
                    || Math.abs(other.centerX() - head.centerX()) > gap * 5
                    || Math.abs(other.centerY() - head.centerY()) > gap * 5
                    || expected == 2 && other.maxX() - other.minX() + 1 <= gap * 1.05f) continue;
            int pairLimit =
                    other.centerY() < staff.top - gap * 2.5f
                                    || other.centerY() > staff.bottom + gap * 2.5f
                            ? 12
                            : 9;
            int[] pair =
                    attachedRawStem(
                            gray,
                            width,
                            height,
                            other,
                            gap,
                            Math.max(1, Math.round(gap * .16f)),
                            threshold,
                            pairLimit);
            if (PairedGraceBeamInk.countPrintedSize(
                            gray, width, height, own, pair, gap, staff.top, staff.pitchTrack)
                    == expected) return true;
        }
        return false;
    }

    static int detectBeamCount(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        return detectBeamCount(labels, gray, width, height, head, staff, false);
    }

    private static int detectBeamCount(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            boolean corroborate) {
        return detectBeamCount(labels, gray, width, height, head, staff, corroborate, false);
    }

    private static int detectBeamCount(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            boolean corroborate,
            boolean allowSinglePale) {
        return detectBeamCount(
                labels, gray, width, height, head, staff, corroborate, allowSinglePale, null);
    }

    static int detectBeamCount(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            boolean corroborate,
            boolean allowSinglePale,
            int[] voiceStem) {
        return detectBeamCount(
                labels,
                gray,
                width,
                height,
                head,
                staff,
                corroborate,
                allowSinglePale,
                voiceStem,
                null);
    }

    private static int detectBeamCount(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            boolean corroborate,
            boolean allowSinglePale,
            int[] voiceStem,
            ObservedStaffRuleFringe.Observation observation) {
        float gap = staff.gap;
        // A stem attaches to this oval's edge. A wider window can borrow the preceding
        // triplet's stem and assign its beams to the following ordinary quarter note.
        boolean smallHead =
                head.maxX() - head.minX() + 1 < gap * .95f || head.maxY() - head.minY() + 1 < gap * .70f;
        float stemSearchPadding = smallHead ? .8f : .28f;
        int searchLeft = Math.max(0, Math.round(head.minX() - gap * stemSearchPadding));
        int searchRight = Math.min(width - 1, Math.round(head.maxX() + gap * stemSearchPadding));
        int aboveTop = Math.max(0, Math.round(head.centerY() - gap * 4.8f));
        int aboveBottom = Math.max(0, Math.round(head.centerY() - gap * .15f));
        int belowTop = Math.min(height - 1, Math.round(head.centerY() + gap * .15f));
        int belowBottom = Math.min(height - 1, Math.round(head.centerY() + gap * 4.8f));
        int bestX = Math.round(head.centerX()), bestAbove = 0, bestBelow = 0;
        for (int x = searchLeft; x <= searchRight; x++) {
            int above = countVertical(labels, width, x, aboveTop, aboveBottom);
            int below = countVertical(labels, width, x, belowTop, belowBottom);
            if (Math.max(above, below) > Math.max(bestAbove, bestBelow)) {
                bestX = x;
                bestAbove = above;
                bestBelow = below;
            }
        }
        boolean upward = bestAbove >= bestBelow;
        int[] faintStem = null;
        if (Math.max(bestAbove, bestBelow) < Math.max(3, Math.round(gap * .75f))) {
            if (!smallHead)
                faintStem = fadedStemToDarkBeam(labels, gray, width, height, head, staff);
            if (!smallHead && faintStem == null)
                faintStem =
                        paleStemToSupportedBeam(
                                labels, gray, width, height, head, staff, allowSinglePale);
            if (faintStem == null) return 0;
        }
        int stemEnd =
                StemStrokeEvidence.findStemEnd(
                        labels,
                        width,
                        bestX,
                        upward,
                        upward ? aboveTop : belowTop,
                        upward ? aboveBottom : belowBottom);
        // Trace the attached ink, not a fixed-height semantic window. In a wide chord the
        // upper head lies inside that window and used to masquerade as the lower head's beam.
        int stemThreshold =
                smallHead
                        ? 170
                        : BeamInkThreshold.at(
                                        gray,
                                        width,
                                        height,
                                        Math.round(head.centerX()),
                                        Math.round(head.centerY() - gap * 5),
                                        Math.round(head.centerY() + gap * 5),
                                        gap)
                                + 5;
        int[] attached =
                faintStem != null
                        ? faintStem
                        : attachedRawStem(
                                gray,
                                width,
                                height,
                                head,
                                gap,
                                Math.max(1, Math.round(gap * .16f)),
                                stemThreshold,
                                head.centerY() < staff.top - gap * 2.5f
                                                || head.centerY() > staff.bottom + gap * 2.5f
                                        ? 12
                                        : 9);
        if (attached == null && !smallHead)
            attached = fadedStemToDarkBeam(labels, gray, width, height, head, staff);
        if (attached == null && !smallHead)
            attached =
                    paleStemToSupportedBeam(
                            labels, gray, width, height, head, staff, allowSinglePale);
        // A complete source-proved shaft can be paler than the ordinary stem threshold.
        // Preserve that threshold and all existing hook/root guards; a semantic trace alone
        // cannot lend a neighbouring curve or acquire an extra returning flag.
        if (attached == null
                && gray != null
                && hasCurvedFlag(labels, gray, width, height, head, gap, bestX, stemEnd, upward)
                && FadedFlagShaft.matches(
                        gray,
                        labels,
                        width,
                        height,
                        head.minX(),
                        head.maxX(),
                        head.minY(),
                        head.maxY(),
                        head.centerY(),
                        gap,
                        bestX,
                        stemEnd,
                        upward)) attached = new int[] {bestX, stemEnd, upward ? -1 : 1};
        if (!smallHead)
            attached =
                    CappedStemBeam.extend(
                            gray, width, height, attached, head.centerY(), gap, stemThreshold);
        attached = OpposedStemTips.stemBelowDetachedBow(gray, width, height, head, gap, attached);
        int[] beforeTail = attached;
        attached = OpposedStemTips.stemBeforePaperTail(labels, gray, width, height, head, gap, attached);
        // Only constrain the window when this exact beam endpoint survives
        // later shaft arbitration, including the opposing voice override.
        int[] clipped = beforeTail != attached && attached[2] == 1
                && beforeTail[1] - head.centerY() <= 7 * gap
                && (gray[(attached[1] + 1) * width + attached[0]] & 255) < 205 ? attached : null;
        attached = flagBeforeLettering(labels, gray, width, height, head, staff, attached);
        attached = StemAttachmentEvidence.stemToReturningFlag(labels, gray, width, height, head, gap, attached);
        if (voiceStem == null && faintStem == null && !smallHead)
            attached =
                    stemBeforeDetachedSlur(
                            labels,
                            gray,
                            width,
                            height,
                            head,
                            staff,
                            attached,
                            stemThreshold,
                            corroborate,
                            allowSinglePale);
        if (voiceStem != null) attached = voiceStem;
        if (attached != null) {
            bestX = attached[0];
            stemEnd = attached[1];
            upward = attached[2] < 0;
        }
        if (attached == null && !smallHead)
            stemEnd = StemStrokeEvidence.nearerBareTip(
                    labels, gray, width, height, bestX, stemEnd, head.centerX(), head.centerY(), upward, gap);
        // Secondary beams sit just inside the stem endpoint. Searching symmetrically toward
        // the notehead reaches ordinary staff lines and makes every note look beamed.
        int outside = clipped != null && clipped == attached ? 0 : Math.max(2, Math.round(gap * .50f));
        int inside = Math.max(4, Math.round(gap * 1.85f));
        int top = Math.max(0, stemEnd - (upward ? outside : inside));
        int bottom = Math.min(height - 1, stemEnd + (upward ? inside : outside));
        int horizontalLeft = Math.max(0, Math.round(bestX - gap * 4.2f));
        int horizontalRight = Math.min(width - 1, Math.round(bestX + gap * 4.2f));
        // A beam or flag must extend far enough away from its stem to establish horizontal
        // topology. Short dark corners left where one thick beam crosses a semantic staff row
        // otherwise look like an extra beam after that staff row is suppressed.
        int minimumHorizontal = Math.max(4, (int) Math.ceil(gap * .85f));
        // The mask can leave a narrow background seam where a beam meets its stem. Allow that
        // local seam, but stay well below the roughly 3-4 staff-gap distance to the next stem.
        int stemTolerance = Math.max(2, Math.round(gap * 1.10f));
        int allowedRunGap = Math.max(1, Math.round(gap * .22f));
        if (observation != null)
            observation.frame(
                    bestX,
                    stemEnd,
                    upward,
                    top,
                    bottom,
                    horizontalLeft,
                    horizontalRight,
                    minimumHorizontal,
                    attached != null);
        int beams = 0;
        boolean inBand = false;
        boolean ownRuleObserved = false;
        boolean[] ownRuleRows = null;
        for (int y = top; y <= bottom; y++) {
            // A beam belongs to this note only when its horizontal run reaches this note's
            // own stem. Counting all ink in a wide window assigns a neighbour's partial
            // 16th/32nd beams to the wrong note (the Boulevard regression).
            boolean staffLine =
                    gray != null
                            && StemStrokeEvidence.rowLabelCount(
                                            labels,
                                            width,
                                            y,
                                            horizontalLeft,
                                            horizontalRight,
                                            OmrMeasurePostProcessor.STAFF)
                                    >= minimumHorizontal;
            int run =
                    gray == null
                            ? StemStrokeEvidence.horizontalRunAtStem(
                                    labels,
                                    width,
                                    y,
                                    horizontalLeft,
                                    horizontalRight,
                                    bestX,
                                    stemTolerance,
                                    allowedRunGap)
                            : StemStrokeEvidence.darkRunAtStem(
                                    gray,
                                    width,
                                    y,
                                    horizontalLeft,
                                    horizontalRight,
                                    bestX,
                                    Math.max(2, Math.round(gap * .28f)),
                                    1);
            // A staff-labelled row can still be white between two genuine beams. Only bridge
            // the semantic occlusion when raw ink really spans it; otherwise end the band.
            if (staffLine && !smallHead && run >= minimumHorizontal) continue;
            if (staffLine) run = 0;
            if ((!smallHead || attached == null)
                    && gray != null
                    && run >= minimumHorizontal
                    && HeadInkBeamExclusion.onlyHead(
                            gray,
                            width,
                            height,
                            y,
                            horizontalLeft,
                            horizontalRight,
                            bestX,
                            Math.max(2, Math.round(gap * .28f)),
                            head.minX(),
                            head.maxX(),
                            head.minY(),
                            head.maxY(),
                            gap)) continue;
            if (!smallHead
                    && attached == null
                    && gray != null
                    && run >= minimumHorizontal
                    && y >= head.minY()
                    && y <= head.maxY()) {
                if (!ownRuleObserved) {
                    ownRuleObserved = true;
                    ownRuleRows =
                            OwnHeadPrintedRuleRows.observe(
                                    labels,
                                    gray,
                                    width,
                                    height,
                                    head.minX(),
                                    head.maxX(),
                                    head.minY(),
                                    head.maxY(),
                                    staff.top,
                                    staff.bottom,
                                    gap,
                                    attachedRawStem(gray, width, height, head, gap * .65f));
                }
                if (ownRuleRows != null && ownRuleRows[y - head.minY()]) continue;
            }
            if (!smallHead
                    && gray != null
                    && run >= minimumHorizontal
                    && DetachedStemInkBand.beyondWhiteGap(
                            gray, width, height, bestX, stemEnd, y, upward, gap, stemThreshold))
                run = 0;
            boolean band = run >= minimumHorizontal;
            if (observation != null && band) observation.row(y, !inBand);
            if (band && !inBand) {
                beams++;
                inBand = true;
            } else if (!band) inBand = false;
        }
        // At this render resolution a thick 32nd beam can be segmented into four dark bands.
        // Four-band optical results are therefore not safe evidence of a true 64th note.
        if (beams == 0
                && !smallHead
                && gray != null
                && hasCurvedFlag(labels, gray, width, height, head, gap, bestX, stemEnd, upward))
            beams = 1;
        if (beams == 0
                && smallHead
                && gray != null
                && cueHeadFlag(labels, gray, width, height, head, gap)) beams = 1;
        // A thin staff line through the white gap can fuse two sloped beams at the stem.
        // Recover only when thick ink bands on BOTH sides independently prove two beams;
        // this cannot borrow a neighbour's one-sided partial beam.
        if (beams == 1 && gray != null && !smallHead) {
            boolean leftProof = false, rightProof = false;
            for (float distance : new float[] {.65f, 1f, 1.35f}) {
                int offset = Math.max(3, Math.round(gap * distance));
                leftProof |=
                        thickBeamBands(gray, width, height, bestX - offset, top, bottom, gap, head)
                                == 2;
                rightProof |=
                        thickBeamBands(gray, width, height, bestX + offset, top, bottom, gap, head)
                                == 2;
            }
            if (leftProof && rightProof) beams = 2;
        }
        if (attached != null && gray != null) {
            int thick = 0, innerThick = 0, outerLeft = 0, outerRight = 0;
            for (float distance : new float[] {-.65f, -.4f, .4f, .65f}) {
                int x = bestX + Math.round(distance * gap);
                int near = Math.max(0, stemEnd - (upward ? Math.round(gap * .2f) : inside));
                int far = Math.min(height - 1, stemEnd + (upward ? inside : Math.round(gap * .2f)));
                // Complete a clipped body only when its thick ink continues farther
                // from this shaft; a broken companion rail cannot supply that proof.
                if (beams >= 3 && !smallHead) {
                    int outerX = bestX + Math.round(Math.copySign(gap * 1.1f, distance));
                    if (upward) {
                        int edge =
                                completeBeamEdge(
                                        gray,
                                        width,
                                        height,
                                        x,
                                        far,
                                        1,
                                        Math.min(height - 1, far + Math.round(gap * .6f)));
                        if (edge > far
                                && BeamBandEvidence.bandReachesInnerProbe(
                                        gray, width, height, x, outerX, far, edge, 165)) far = edge;
                    } else {
                        int edge =
                                completeBeamEdge(
                                        gray,
                                        width,
                                        height,
                                        x,
                                        near,
                                        -1,
                                        Math.max(0, near - Math.round(gap * .6f)));
                        if (edge < near
                                && BeamBandEvidence.bandReachesInnerProbe(
                                        gray, width, height, x, outerX, edge, near, 165))
                            near = edge;
                    }
                }
                // Very long stems can stop at the inner beam edge. Complete that
                // clipped band, but never reach across
                // white space into a separate slur or flag return.
                if (Math.abs(stemEnd - head.centerY()) > gap * 7) {
                    if (upward)
                        near =
                                completeBeamEdge(
                                        gray,
                                        width,
                                        height,
                                        x,
                                        near,
                                        -1,
                                        Math.max(0, stemEnd - outside));
                    else
                        far =
                                completeBeamEdge(
                                        gray,
                                        width,
                                        height,
                                        x,
                                        far,
                                        1,
                                        Math.min(height - 1, stemEnd + outside));
                }
                // Do not count any head on the chord's attached stem as a beam.
                int innerX =
                        bestX
                                + Math.round(
                                        Math.copySign(
                                                        Math.abs(distance) < .5f ? .2f : .4f,
                                                        distance)
                                                * gap);
                int count =
                        corroborate
                                ? supportedBeamBands(
                                        gray,
                                        labels,
                                        width,
                                        height,
                                        x,
                                        near,
                                        far,
                                        staff,
                                        innerX,
                                        !smallHead)
                                : thickNonHeadBands(
                                        gray,
                                        labels,
                                        width,
                                        height,
                                        x,
                                        near,
                                        far,
                                        staff,
                                        innerX,
                                        !smallHead);
                if (count > 1
                        && Math.abs(stemEnd - head.centerY()) < gap * 7
                        && !hasCurvedFlag(
                                labels, gray, width, height, head, gap, bestX, stemEnd, upward))
                    count =
                            Math.min(
                                    count,
                                    thickNonHeadBands(
                                            gray,
                                            labels,
                                            width,
                                            height,
                                            x,
                                            near,
                                            far,
                                            staff,
                                            bestX + (distance < 0 ? -2 : 2),
                                            !smallHead));
                thick = Math.max(thick, count);
                if (Math.abs(distance) < .5f) innerThick = Math.max(innerThick, count);
                else if (distance < 0) outerLeft = count;
                else outerRight = count;
            }
            if (voiceStem == null
                    && !smallHead
                    && thick == 2
                    && innerThick == 2
                    && outerLeft == 1
                    && outerRight == 1
                    && singleBlankTerminalSlurCap(
                            labels,
                            gray,
                            width,
                            height,
                            head,
                            staff,
                            new int[] {bestX, stemEnd, upward ? -1 : 1},
                            stemThreshold)) return 1;
            // A curved cap can enter just one outer probe while its own terminal rail
            // is independently complete on the opposite two probes.
            if (voiceStem == null
                    && !smallHead
                    && thick == 2
                    && innerThick == 2
                    && (outerLeft == 2 && outerRight == 1 || outerLeft == 1 && outerRight == 2)
                    && singleBlankTerminalSlurCap(
                            labels,
                            gray,
                            width,
                            height,
                            head,
                            staff,
                            new int[] {bestX, stemEnd, upward ? -1 : 1},
                            stemThreshold)) return 1;
            // A single white shaft cut may separate a slur from two complete terminal rails.
            // Both near probes on one side must independently retain the pair; the other side
            // must have no rail. Recount only the zero-gap owned shaft and preserve real flags.
            if (voiceStem == null
                    && !smallHead
                    && thick == 3
                    && singleBlankTerminalSlurCap(
                            labels,
                            gray,
                            width,
                            height,
                            head,
                            staff,
                            new int[] {bestX, stemEnd, upward ? -1 : 1},
                            stemThreshold,
                            2)) {
                int[] strict = attachedRawStem(gray, width, height, head, gap, 0, stemThreshold);
                if (strict != null
                        && detectBeamCount(
                                        labels,
                                        gray,
                                        width,
                                        height,
                                        head,
                                        staff,
                                        corroborate,
                                        allowSinglePale,
                                        strict)
                                == 2) return 2;
            }
            // A detached curved cap cannot supply a lone beam or a third beam.
            if ((thick == 1 || thick >= 3)
                    && voiceStem == null
                    && !smallHead
                    && !hasCurvedFlag(
                            labels, gray, width, height, head, gap, bestX, stemEnd, upward)) {
                int[] continuous =
                        attachedRawStem(gray, width, height, head, gap, 1, stemThreshold);
                int side = upward ? -1 : 1;
                if (continuous != null
                        && continuous[0] == bestX
                        && continuous[2] == side
                        && DetachedSlurStemCap.matches(
                                gray,
                                width,
                                height,
                                bestX,
                                stemEnd,
                                continuous[1],
                                side,
                                gap,
                                stemThreshold)
                        && detectBeamCount(
                                        labels,
                                        gray,
                                        width,
                                        height,
                                        head,
                                        staff,
                                        corroborate,
                                        allowSinglePale,
                                        continuous)
                                == (thick == 1 ? 0 : 2)) return thick == 1 ? 0 : 2;
            }
            if (thick >= 3 && voiceStem == null && !smallHead) {
                int refined =
                        DetachedBeamTailCap.endpoint(
                                gray,
                                width,
                                height,
                                bestX,
                                head.centerY(),
                                stemEnd,
                                upward ? -1 : 1,
                                gap,
                                stemThreshold);
                if (refined == stemEnd && innerThick == 3
                        && (outerLeft == 3 && outerRight <= 1 || outerRight == 3 && outerLeft <= 1)) {
                    int toward = outerLeft == 3 ? -1 : 1;
                    int cap = terminalPaperEdge(gray, labels, width, height, bestX, head.centerY(),
                            stemEnd, upward ? -1 : 1, toward, gap, stemThreshold);
                    if (cap != stemEnd) {
                        int near = Math.max(0, upward ? cap : cap - inside);
                        int far = Math.min(height - 1, upward ? cap + inside : cap);
                        boolean supported = true;
                        for (float distance : new float[]{-.65f, -.4f, .4f, .65f}) {
                            int x = bestX + Math.round(distance * gap);
                            int innerX = bestX + Math.round(Math.copySign(Math.abs(distance) < .5f ? .2f : .4f,
                                    distance) * gap);
                            int count = thickNonHeadBands(gray, labels, width, height, x, near, far, staff, innerX, true);
                            if (distance * toward > 0 ? count != 2 : count > 1) {
                                supported = false;
                                break;
                            }
                        }
                        if (supported) return 2;
                    }
                }
                if (refined != stemEnd) {
                    boolean paired = true;
                    for (float distance : new float[] {-.65f, -.4f, .4f, .65f}) {
                        int x = bestX + Math.round(distance * gap);
                        int innerX =
                                bestX
                                        + Math.round(
                                                Math.copySign(
                                                                Math.abs(distance) < .5f
                                                                        ? .2f
                                                                        : .4f,
                                                                distance)
                                                        * gap);
                        int near = Math.max(0, refined - (upward ? Math.round(gap * .2f) : inside));
                        int far =
                                Math.min(
                                        height - 1,
                                        refined + (upward ? inside : Math.round(gap * .2f)));
                        if (thickNonHeadBands(
                                        gray, labels, width, height, x, near, far, staff, innerX,
                                        true)
                                != 2) paired = false;
                    }
                    if (paired) return 2;
                }
            }
            // A shaded blank cap can separate a coarse stem trace from detached ink.
            // Recount at the independently supported endpoint; ordinary faint shafts,
            // genuine second beams and independently curved flags retain their evidence.
            if (voiceStem == null
                    && thick == 2
                    && innerThick == 1
                    && (outerLeft == 2 && outerRight == 1 || outerRight == 2 && outerLeft == 1)
                    && !hasCurvedFlag(
                            labels, gray, width, height, head, gap, bestX, stemEnd, upward)) {
                int side = upward ? -1 : 1;
                int refined =
                        ShadedStemBlankCap.endpoint(
                                gray,
                                width,
                                height,
                                bestX,
                                head.centerY(),
                                stemEnd,
                                side,
                                gap,
                                stemThreshold);
                if (refined == stemEnd && !smallHead) {
                    int[] continuous =
                            attachedRawStem(gray, width, height, head, gap, 1, stemThreshold);
                    if (continuous != null
                            && continuous[0] == bestX
                            && continuous[2] == side
                            && DetachedSlurStemCap.matches(
                                    gray,
                                    width,
                                    height,
                                    bestX,
                                    stemEnd,
                                    continuous[1],
                                    side,
                                    gap,
                                    stemThreshold)) refined = continuous[1];
                }
                if (refined != stemEnd
                        && detectBeamCount(
                                        labels,
                                        gray,
                                        width,
                                        height,
                                        head,
                                        staff,
                                        corroborate,
                                        allowSinglePale,
                                        new int[] {bestX, refined, side})
                                == 1) return 1;
            }
            // A detached accent is not an additional beam; retain independently curved flags.
            if (upward
                    && outerLeft == 1
                    && outerRight == 1
                    && thick > 1
                    && caretAboveBeam(gray, width, height, head.centerX(), stemEnd, gap)
                    && !hasCurvedFlag(
                            labels, gray, width, height, head, gap, bestX, stemEnd, upward))
                thick = 1;
            if (thick == 1 && innerThick == 0) thick = 0;
            if (thick == 0
                    && hasCurvedFlag(
                            labels, gray, width, height, head, gap, bestX, stemEnd, upward))
                thick = 1;
            // The returning edge of one curved flag can intersect an outer column twice.
            // Multiple flags also need separate thick roots close to their shared stem.
            // Very long traces can follow dark paper beyond the actual stem.
            // They do not establish a trustworthy endpoint for counting flag roots.
            if (thick > 1
                    && Math.abs(stemEnd - head.centerY()) < gap * 7
                    && hasCurvedFlag(
                            labels, gray, width, height, head, gap, bestX, stemEnd, upward)) {
                int near = Math.max(0, stemEnd - (upward ? Math.round(gap * .2f) : inside));
                int far = Math.min(height - 1, stemEnd + (upward ? inside : Math.round(gap * .2f)));
                int roots =
                        thickNonHeadBands(
                                gray,
                                labels,
                                width,
                                height,
                                bestX + Math.round(gap * .4f),
                                near,
                                far,
                                staff,
                                bestX + Math.round(gap * .4f),
                                !smallHead);
                if (roots == 1) thick = 1;
            }
            if (thick == 1
                    && Math.abs(stemEnd - head.centerY()) < gap * 7
                    && hasCurvedFlag(
                            labels, gray, width, height, head, gap, bestX, stemEnd, upward)) {
                int rootSpan = Math.max(inside, Math.round(gap * 2.1f));
                int near = Math.max(0, stemEnd - (upward ? Math.round(gap * .2f) : rootSpan));
                int far =
                        Math.min(height - 1, stemEnd + (upward ? rootSpan : Math.round(gap * .2f)));
                // Narrow curved flags can return before the usual outer sample.
                // Two distinct thick roots at both inner columns prove a pair;
                // one returning flag has only one root next to the shaft.
                if (OpposedStemTips.adjacentFlagRoots(
                        gray, labels, width, height, bestX, near, far, staff, !smallHead))
                    thick = 2;
                else if (!smallHead
                        && recenteredFlagRoots(
                                gray, labels, width, height, head, staff, bestX, stemEnd, upward,
                                near, far)) thick = 2;
            }
            // Three curved flags extend farther toward the head than the two-beam
            // window. Require three thick roots beside the shaft in adjacent columns;
            // a returning eighth flag or a detached curve cannot establish this count.
            if (thick <= 2
                    && Math.abs(stemEnd - head.centerY()) < gap * 7
                    && hasCurvedFlag(
                            labels, gray, width, height, head, gap, bestX, stemEnd, upward)) {
                int span = Math.round(gap * 3.2f);
                int near = Math.max(0, stemEnd - (upward ? Math.round(gap * .2f) : span));
                int far = Math.min(height - 1, stemEnd + (upward ? span : Math.round(gap * .2f)));
                if (adjacentTripleFlagRoots(
                        gray, labels, width, height, bestX, near, far, staff, !smallHead, upward))
                    thick = 3;
            }
            if (thick == 1
                    && ParallelBeamTip.matches(
                            gray,
                            width,
                            height,
                            head.centerX(),
                            stemEnd + (upward ? 1 : -1) * gap * .55f,
                            gap,
                            staff.pitchTrack)) thick = 2;
            if (thick <= 1 && !smallHead) {
                int[] pale =
                        thick == 0
                                ? fadedStemToDarkBeam(labels, gray, width, height, head, staff)
                                : null;
                if (pale == null)
                    pale =
                            paleStemToSupportedBeam(
                                    labels, gray, width, height, head, staff, allowSinglePale);
                if (pale != null
                        && !DetachedMordentBeamCap.crosses(
                                gray,
                                width,
                                height,
                                head.centerY(),
                                attached,
                                pale,
                                gap,
                                stemThreshold)
                        && !DetachedSlurStemCap.crossesRecovery(
                                gray, width, height, attached, pale, gap, stemThreshold)
                        && !crossesPrintedRuleSlurCap(
                                labels,
                                gray,
                                width,
                                height,
                                staff,
                                attached,
                                pale,
                                gap,
                                stemThreshold)
                        && !PaleBeamRecovery.crossesBlankCap(
                                gray, width, height, attached, pale, gap)
                        && pale[2] == attached[2]
                        && (pale[1] - attached[1]) * pale[2] >= -gap * .2f
                        && (thick == 0
                                || Math.abs(pale[0] - attached[0]) <= gap * .3f
                                        && (pale[1] - attached[1]) * pale[2] > gap * .2f
                                        && (pale[1] - attached[1]) * pale[2] <= gap * 1.2f
                                        && !hasCurvedFlag(
                                                labels, gray, width, height, head, gap, bestX,
                                                stemEnd, upward))) {
                    boolean paleUp = pale[2] < 0;
                    int a = Math.max(0, pale[1] - Math.round(gap * (paleUp ? .2f : 1.85f)));
                    int b =
                            Math.min(
                                    height - 1, pale[1] + Math.round(gap * (paleUp ? 1.85f : .2f)));
                    for (int side : new int[] {-1, 1}) {
                        int inner = pale[0] + side * Math.round(gap * .4f),
                                outer = pale[0] + side * Math.round(gap * .65f);
                        thick =
                                Math.max(
                                        thick,
                                        Math.min(
                                                SingleShaftChords.thickNonHeadBands(
                                                        gray, labels, width, height, inner, a, b,
                                                        staff),
                                                SingleShaftChords.thickNonHeadBands(
                                                        gray, labels, width, height, outer, a, b,
                                                        staff, inner)));
                    }
                    if (thick == 0
                            && hasCurvedFlag(
                                    labels, gray, width, height, head, gap, pale[0], pale[1],
                                    paleUp)) thick = 1;
                }
            }
            if (!smallHead) {
                int outlined =
                        OutlinedBeamInk.count(gray, width, height, attached, head.centerY(), gap);
                if (outlined > 0) return outlined;
                if (thick == 1
                        && StemOwnedBeamlet.proves(gray, width, height, attached, gap)) return 2;
            }
            return Math.min(3, thick);
        }
        return Math.min(3, beams);
    }

    /** A shallow phrase arc can pass just above a bare stem without touching its tip. */
    static boolean detachedBowAboveTip(byte[] ink, int width, int height, int[] shaft, float gap) {
        int x = shaft[0], tip = shaft[1];
        if (tip < gap || attachedFlagShoulder(ink, width, height, x, tip, gap)) return false;
        for (int y = tip - Math.round(gap * .36f); y >= tip - Math.round(gap); y--) {
            if ((ink[y * width + x] & 255) >= 170) continue;
            return DetachedSlurStemCap.matches(ink, width, height, x, y, tip, -1, gap, 170);
        }
        return false;
    }

    static boolean slurOwnsBeamLayer(
            byte[] labels, byte[] gray, byte[] original, int width, int height, Component head, float gap,
            int staffCount, int count) {
        var shaft = attachedRawStem(gray, width, height, head, gap);
        if (shaft == null) return false;
        float length = Math.abs(shaft[1] - head.centerY());
        boolean up = shaft[2] < 0;
        if (staffCount >= 2 && (count == 1 || up) && gray != original && original != null
                && length >= 2.55f * gap && length <= 4.6f * gap
                && DetachedRisingSlur.bowedAcrossTip(gray, width, height, shaft[0], shaft[1], gap, count)) {
            boolean originalBow = DetachedRisingSlur.bowedAcrossTip(
                    original, width, height, shaft[0], shaft[1], gap, count);
            boolean preparedFlag = hasCurvedFlag(labels, gray, width, height, head, gap, shaft[0], shaft[1], up);
            boolean rawFlag = hasCurvedFlag(labels, original, width, height, head, gap, shaft[0], shaft[1], up);
            if (originalBow && !preparedFlag && !rawFlag) return true;
            if (!(preparedFlag && rawFlag) && DetachedRisingSlur.shadedCrossing(
                    gray, original, width, height, shaft[0], shaft[1], gap, count)) return true;
        }
        if (count != 1) return false;
        if (up && length >= gap * 2.8f && length <= gap * 4.5f
                && head.maxX() - head.minX() + 1 >= gap * .95f
                && head.maxY() - head.minY() + 1 >= gap * .70f
                && DetachedRisingSlur.proves(gray, width, height, shaft[0], shaft[1], gap)
                && (original == null || original == gray
                        || DetachedRisingSlur.proves(original, width, height, shaft[0], shaft[1], gap)
                        || shadedDetachedSlur(labels, original, width, height, head, shaft, gap))
                // A detached arc and a flag can both be printed beside the same stem.
                && !(hasCurvedFlag(labels, gray, width, height, head, gap, shaft[0], shaft[1], true)
                        && attachedFlagShoulder(gray, width, height, shaft[0], shaft[1], gap)))
            return true;
        if (up && length >= gap * 2.8f && length <= gap * 4.5f && gray != original
                && RasterEvidence.sameRaster(gray, original) && gap >= 10
                && head.area() >= gap * gap * .60f
                && detachedBowAboveTip(gray, width, height, shaft, gap)) {
            int[] source = attachedRawStem(original, width, height, head, gap);
            if (BassLedgerEvidence.pairedUpstem(shaft, source, head, gap, 4.5f)
                    && detachedBowAboveTip(original, width, height, source, gap)
                    && FloatingTremoloPairs.sharedBareStemClear(gray, width, height, head, gap, shaft)
                    && FloatingTremoloPairs.sharedBareStemClear(original, width, height, head, gap, source)
                    && !hasCurvedFlag(labels, gray, width, height, head, gap, shaft[0], shaft[1], true)
                    && !hasCurvedFlag(labels, original, width, height, head, gap, source[0], source[1], true))
                return true;
        }
        return length >= gap * 2.7f
                && length <= gap * 4.6f
                && slurApexAtStem(gray, width, height, shaft[0], shaft[1], up, gap)
                && !hasCurvedFlag(labels, gray, width, height, head, gap, shaft[0], shaft[1], up);
    }

    private static boolean shadedDetachedSlur(byte[] labels, byte[] original, int width, int height,
            Component head, int[] prepared, float gap) {
        int blank = Math.max(1, Math.round(gap * .16f));
        int[] stem = attachedRawStem(original, width, height, head, gap, blank, 205);
        return stem != null && stem[2] < 0
                && Math.abs(stem[0] - prepared[0]) <= gap * .19f
                && Math.abs(stem[1] - prepared[1]) <= gap * .21f
                && DetachedRisingSlur.provesInShadow(original, width, height, stem[0], stem[1], gap)
                && !hasCurvedFlag(labels, original, width, height, head, gap, stem[0], stem[1], true);
    }

    static boolean attachedFlagShoulder(
            byte[] gray, int width, int height, int x, int tip, float gap) {
        int right = x + Math.round(gap * .32f);
        int bottom = tip + Math.round(gap * 1.1f);
        if (right >= width || bottom >= height) return false;
        int attachedRows = 0;
        for (int y = tip + Math.round(gap * .32f); y <= bottom; y++) {
            int column = x;
            if (!StemStrokeEvidence.rawRuleBeyondFlag(gray, width, y, x, gap, 170)) {
                while (column <= right && (gray[y * width + column] & 255) < 170) column++;
            }
            if (column <= right) {
                attachedRows = 0;
            } else if (++attachedRows >= Math.max(3, Math.round(gap * .22f))) {
                return true;
            }
        }
        return false;
    }

    /** A slur touching a shaft tip has two thin arms bending toward the head. */
    static boolean slurApexAtStem(
            byte[] gray, int width, int height, int stemX, int stemEnd, boolean up, float gap) {
        int armStart = Math.max(2, Math.round(gap * .42f));
        int armMiddle = Math.round(gap * 1.6f);
        int armEnd = Math.round(gap * 3.2f);
        int towardHead = up ? 1 : -1;
        int thickness = Math.max(2, Math.round(gap * .46f));
        int leftStart = 0;
        for (int side : new int[] {-1, 1}) {
            int start = 0, middle = 0, previous = 0;
            for (int distance = armStart; distance <= armEnd; distance++) {
                int x = stemX + side * distance;
                if (x < 0 || x >= width) return false;
                boolean first = distance == armStart;
                int low = first ? -Math.round(gap * .65f) : previous - Math.round(gap * .15f);
                int high = first ? Math.round(gap * .5f) : previous + Math.round(gap * .32f);
                int found = Integer.MAX_VALUE;
                for (int offset = low; offset <= high; offset++) {
                    int row = stemEnd + towardHead * offset;
                    if (row <= thickness || row >= height - thickness - 1
                            || (gray[row * width + x] & 255) >= 180) continue;
                    int a = offset, b = offset;
                    while (offset - a <= thickness
                            && (gray[(stemEnd + towardHead * (a - 1)) * width + x] & 255) < 180) a--;
                    while (b - offset <= thickness
                            && (gray[(stemEnd + towardHead * (b + 1)) * width + x] & 255) < 180) b++;
                    if (b - a + 1 <= thickness) {
                        found = (a + b) / 2;
                        break;
                    }
                }
                if (found == Integer.MAX_VALUE) return false;
                if (first) start = found;
                if (distance == armMiddle) middle = found;
                previous = found;
            }
            if (previous - start < gap * .58f
                    || Math.abs(middle - start) > gap * .42f
                    || previous - middle < middle - start + gap * .24f) return false;
            if (side < 0) leftStart = start;
            else if (Math.abs(leftStart - start) > gap * .3f) return false;
        }
        return true;
    }

    /** A displaced second chord may attach its upstem between the two filled heads. */
    static boolean detachedFollowingSharp(byte[] labels, byte[] ink, byte[] raw, int w, int h,
            Component head, Staff staff, List<AccidentalCandidate> marks, List<Component> heads) {
        float g = staff.gap;
        if (marks.isEmpty() || ink == null || raw == null || labels == null
                || ink.length != (long) w * h || raw.length != ink.length || labels.length != ink.length
                || !(g >= 10 && g <= 28 && head.centerY() > 3 * g && head.centerY() + g < h)
                || head.maxX() - head.minX() < 1.75f * g) return false;
        for (var mark : marks) {
            var sign = mark.component();
            if (sign.minX() < head.centerX() + .36f * g || sign.centerX() > head.centerX() + 1.8f * g
                    || head.centerY() - sign.centerY() < 1.5f * g || head.centerY() - sign.centerY() > 3.6f * g
                    || !AccidentalPitchCenters.isSharpGlyph(labels, w, h, mark, g)) continue;
            for (var next : heads) {
                if (next.centerX() < sign.centerX() + g || next.centerX() > sign.centerX() + 2.65f * g
                        || Math.abs(next.centerY() - sign.centerY()) > .4f * g) continue;
                int radius = Math.round(.2f * g);
                for (int x = Math.round(head.centerX()) - radius; x <= Math.round(head.centerX()) + radius; x++) {
                    if (x < g || x + g >= w || sign.minX() - x < .38f * g) continue;
                    int[] shaft = OpposedStemTips.centeredUpShaft(ink, w, h, head, g, x);
                    if (shaft == null) continue;
                    int[] original = OpposedStemTips.centeredUpShaft(raw, w, h, head, g, x);
                    if (original != null && Math.abs(original[1] - shaft[1]) <= .15f * g
                            && clearFlagChannel(ink, w, x, shaft[1], staff)
                            && clearFlagChannel(raw, w, x, original[1], staff)) return true;
                }
            }
        }
        return false;
    }

    private static boolean clearFlagChannel(byte[] image, int width, int x, int tip, Staff staff) {
        float g = staff.gap;
        int inner = Math.round(.21f * g), outer = Math.round(.34f * g);
        for (int y = tip; y <= tip + Math.round(2.2f * g); y++) {
            float step = (staff.bottom - y) / g;
            int line = Math.round(step);
            if (line >= 0 && line <= 4 && Math.abs(step - line) < .14f) continue;
            // An incoming beam can attach from the left even when the flag side is clear.
            for (int j = inner; j <= outer; j++)
                if ((image[y * width + x + j] & 255) < 175
                        || (image[y * width + x - j] & 255) < 175) return false;
        }
        return true;
    }

    // A short shaft below the last rule can fall below the full stem length gate.
    // A detached dot beyond its bare tip must not turn rule crossings into beams.
    private static boolean bareStaccatoStem(
            byte[] gray, byte[] raw, int width, int height, Component head, Staff staff) {
        float gap = staff.gap;
        int[] shaft = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap, 2, 175, 5, null, 1.65f);
        if (shaft == null || shaft[2] != 1 || shaft[1] - staff.bottom < gap * .40f
                || shaft[1] - staff.bottom > gap * 1.55f) return false;
        boolean axial = shaft[1] - staff.bottom <= gap * 1.15f
                && bareStaccatoTip(gray, width, height, shaft[0], shaft[1], gap, 145);
        if (!axial && !headCenteredTip(gray, width, height, shaft[0], shaft[1], head.centerX(), gap, 145)) return false;
        int threshold = BeamInkThreshold.at(raw, width, height, shaft[0], head.minY(), shaft[1], gap);
        int[] source = StemAttachmentEvidence.attachedRawStem(raw, width, height, head, gap, 2, threshold, 5, null, 1.65f);
        return source != null && source[2] == 1 && Math.abs(source[0] - shaft[0]) <= gap * .17f
                && Math.abs(source[1] - shaft[1]) <= gap * .15f
                && (axial ? bareStaccatoTip(raw, width, height, source[0], source[1], gap, threshold)
                        : headCenteredTip(raw, width, height, source[0], source[1], head.centerX(), gap, threshold));
    }

    // A short stem may stop just above a detached dot centered under the head rather than the shaft.
    static boolean headCenteredTip(
            byte[] ink, int w, int h, int x, int tip, float headX, float gap, int threshold) {
        if (headX - x < gap * .27f || headX - x > gap * .65f) return false;
        int edge = Math.round(.76f * gap), hub = (int) Math.ceil(.27f * gap);
        int top = tip - Math.round(.48f * gap), loose = tip + 1;
        if (x - edge < 0 || x + edge >= w || top < 0 || loose >= h
                || grayInk(ink, w, x - edge, x - hub, top, tip, threshold) > 0
                || grayInk(ink, w, x + hub, x + edge, top, tip, threshold) > 0) return false;
        return grayInk(ink, w, x - edge, x + edge, loose, loose, threshold) == 0
                && DetachedDotEvidence.centerOwnedLowerStaccato(ink, w, h, headX, tip, gap, .33f, .72f, .62, .42f);
    }

    static boolean bareStaccatoTip(
            byte[] ink, int width, int height, int x, int tip, float gap, int threshold) {
        int reach = Math.round(gap * .72f), hub = Math.round(gap * .24f);
        int start = tip - Math.round(gap * .30f), end = tip + Math.round(gap * .26f);
        if (x - reach < 0 || x + reach >= width || start < 0 || end >= height) return false;
        return grayInk(ink, width, x - reach, x - hub, start, end, threshold) == 0
                && grayInk(ink, width, x + hub, x + reach, start, end, threshold) == 0
                && DetachedDotEvidence.centerOwnedLowerStaccato(ink, width, height, x, tip, gap, .53f, 1.05f, .62);
    }

    private static boolean recenteredFlagRoots(
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            Component head,
            Staff staff,
            int stemX,
            int end,
            boolean upward,
            int near,
            int far) {
        float gap = staff.gap;
        if (thinShaftRun(gray, width, height, head, stemX, end, upward ? -1 : 1, gap, 170))
            return false;
        for (int shift = 1; shift <= Math.max(1, Math.round(gap * .22f)); shift++)
            for (int side : new int[] {-1, 1}) {
                int axis = stemX + shift * side, edge = upward ? head.maxX() : head.minX();
                if (Math.abs(axis - edge) > gap * .25f
                        || !thinShaftRun(
                                gray, width, height, head, axis, end, upward ? -1 : 1, gap, 170)
                        || !hasCurvedFlag(
                                labels, gray, width, height, head, gap, axis, end, upward))
                    continue;
                if (OpposedStemTips.adjacentFlagRoots(gray, labels, width, height, axis, near, far, staff, true))
                    return true;
            }
        return false;
    }

    private static boolean adjacentTripleFlagRoots(
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            int stemX,
            int near,
            int far,
            Staff staff,
            boolean adaptive,
            boolean upward) {
        int a = stemX + Math.max(2, Math.round(staff.gap * .12f));
        // Down-stem flag lobes can merge at the shaft before separating to its right.
        int b = stemX + Math.max(3, Math.round(staff.gap * (upward ? .28f : .48f)));
        int consecutive = 0;
        for (int column = a; column <= b; column++) {
            if (thickNonHeadBands(
                            gray, labels, width, height, column, near, far, staff, column, adaptive)
                    == 3) consecutive++;
            else consecutive = 0;
            if (consecutive >= 2) return true;
        }
        return false;
    }

    private static boolean caretAboveBeam(
            byte[] gray, int width, int height, float center, int end, float gap) {
        for (int dx = -2; dx <= 2; dx++)
            for (float rise : new float[] {.6f, .8f, 1f})
                for (float slope : new float[] {.45f, .6f, .75f}) {
                    int cx = Math.round(center) + dx,
                            top = Math.round(end - gap * rise),
                            hits = 0,
                            open = 0;
                    for (int step = 2; step <= 8; step++) {
                        int y = top + Math.round(gap * rise * step / 8f),
                                offset = Math.max(2, Math.round((y - top) * slope));
                        if (y < 0 || y >= height || cx - offset < 1 || cx + offset >= width - 1)
                            continue;
                        int left = 255, right = 255;
                        for (int pad = -1; pad <= 1; pad++) {
                            left = Math.min(left, gray[y * width + cx - offset + pad] & 255);
                            right = Math.min(right, gray[y * width + cx + offset + pad] & 255);
                        }
                        if (left < 165 && right < 165) {
                            hits++;
                            if (offset >= 3
                                    && (gray[y * width + cx] & 255) > Math.max(left, right) + 35)
                                open++;
                        }
                    }
                    if (hits >= 6 && open >= 3) return true;
                }
        return false;
    }

    private static int completeBeamEdge(
            byte[] gray, int width, int height, int x, int y, int direction, int limit) {
        if (x < 1 || x >= width - 1) return y;
        int edge = y;
        for (int row = y; direction * (limit - row) >= 0; row += direction) {
            if (row < 0
                    || row >= height
                    || (gray[row * width + x - 1] & 255) >= 165
                    || (gray[row * width + x] & 255) >= 165
                    || (gray[row * width + x + 1] & 255) >= 165) break;
            edge = row;
        }
        return edge;
    }

    /**
     * A tolerant stem trace can bridge a white gap into lettering or page artwork. Shorten only at
     * a printed beam, with no semantic stem continuing through the supposed tail. Shorter traces
     * also exclude a genuine outer beam.
     */
    // At a beam endpoint a short mark outside the shaft can supply a false
    // third band. Require paper through the shaft and toward that band on
    // both the image and the label plane, then recount inside the paper.
    static int terminalPaperEdge(byte[] gray, byte[] labels, int width, int height, int x,
            float headY, int tip, int direction, int toward, float gap, int threshold) {
        if (labels == null || gray == null || labels.length != gray.length || gray.length != (long) width * height
                || gap < 9 || gap > 32 || (tip - headY) * direction < gap * 2.7f
                || (tip - headY) * direction > gap * 6.5f || tip < 0 || tip >= height) return tip;
        int reach = Math.round(gap * .25f);
        if (x < reach || x + reach >= width) return tip;
        int bright = Math.max(200, threshold + 30);
        for (int distance = reach; distance <= Math.round(gap * .60f); distance++) {
            int y = tip - direction * distance;
            int cap = y - direction * 2;
            if (cap < 0 || cap >= height) break;
            boolean clear = true;
            for (int dx = -1; dx <= reach; dx++) {
                int i = y * width + x + dx * toward;
                int j = i - direction * width;
                if (labels[i] != 0 || labels[j] != 0 || (gray[i] & 255) < bright || (gray[j] & 255) < bright) {
                    clear = false;
                    break;
                }
            }
            if (clear) return cap;
        }
        return tip;
    }

    // A printed letter below a down flag can continue its shaft through a
    // blurred gap. Only shorten the trace when the earlier tip owns two hooks.
    private static int[] flagBeforeLettering(byte[] labels, byte[] gray, int width, int height,
            Component head, Staff staff, int[] stem) {
        float gap = staff.gap;
        if (stem == null || stem[2] != 1 || gap < 9 || gray == null || labels == null
                || stem[1] - head.centerY() < gap * 4.5f || stem[1] - head.centerY() > gap * 7
                || stem[0] < 1 || stem[0] + gap * 2 >= width
                || Math.abs(stem[0] - head.minX()) > gap * .28f) return stem;
        int x = stem[0], tail = stem[1];
        int tip = StemStrokeEvidence.findStemEnd(labels, width, x, false,
                Math.round(head.centerY() + gap * 2), tail);
        if (tip - head.centerY() < gap * 2.75f || tip - head.centerY() > gap * 4.25f
                || tail - tip < gap * 1.15f) return stem;
        int symbols = 0;
        for (int y = tip + 1; y <= tail; y++)
            if (labels[y * width + x] == OmrMeasurePostProcessor.SYMBOL) symbols++;
        if (symbols < (tail - tip) * .8f) return stem;
        int drift = Math.round(gap * .2f);
        for (int y = tip - drift; y <= tip + drift; y++) {
            int at = y * width + x;
            if ((gray[at] & 255) < 150 || (gray[at - 1] & 255) < 150
                    || (gray[at + 1] & 255) < 150) continue;
            int end = y - 1;
            while (end >= tip - drift && (gray[end * width + x] & 255) >= 145) end--;
            if (end < tip - drift || !hasCurvedFlag(labels, gray, width, height, head, gap, x, end, false))
                continue;
            if (OpposedStemTips.adjacentFlagRoots(gray, labels, width, height, x,
                    Math.max(0, end - Math.round(gap * 2.1f)), end + drift, staff, true))
                return new int[] {x, end, 1};
        }
        return stem;
    }

    /**
     * A faded stem can still connect its head to an independently dark beam. Require narrow printed
     * contrast along the stem and thick connected beam ink at two distances on the same side before
     * trusting the lighter trace.
     */
    private static int[] fadedStemToDarkBeam(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        float gap = staff.gap;
        int[] stem =
                attachedRawStem(
                        gray, width, height, head, gap, Math.max(1, Math.round(gap * .16f)), 235);
        if (stem == null || Math.abs(stem[1] - head.centerY()) > gap * 5.5f) return null;
        int flank = Math.max(3, Math.round(gap * .45f)), x = stem[0];
        if (x - flank < 0 || x + flank >= width) return null;
        int first = Math.round(head.centerY()) + stem[2] * Math.round(gap * .85f);
        int last = stem[1] - stem[2] * Math.round(gap * .8f), samples = 0, support = 0;
        for (int y = first; (last - y) * stem[2] >= 0; y += stem[2]) {
            if (y < 0 || y >= height) return null;
            int ink = gray[y * width + x] & 255;
            samples++;
            if (ink < 235
                    && (gray[y * width + x - flank] & 255) >= ink + 12
                    && (gray[y * width + x + flank] & 255) >= ink + 12) support++;
        }
        if (samples < gap || support < samples * .75f) return null;
        boolean up = stem[2] < 0;
        if (hasCurvedFlag(labels, gray, width, height, head, gap, stem[0], stem[1], up)) {
            int[] connected =
                    attachedRawStem(
                            gray,
                            width,
                            height,
                            head,
                            gap,
                            Math.max(1, (int) Math.floor(gap * .16f)),
                            235);
            return connected != null
                            && connected[2] == stem[2]
                            && (connected[1] - stem[1]) * stem[2] >= -gap * .15f
                    ? connected
                    : null;
        }
        int top = Math.max(0, stem[1] - Math.round(gap * (up ? .2f : 1.85f)));
        int bottom = Math.min(height - 1, stem[1] + Math.round(gap * (up ? 1.85f : .2f)));
        for (int side : new int[] {-1, 1}) {
            int inner = x + side * Math.round(gap * .4f), outer = x + side * Math.round(gap * .65f);
            if (SingleShaftChords.thickNonHeadBands(gray, labels, width, height, inner, top, bottom, staff) > 0
                    && SingleShaftChords.thickNonHeadBands(
                                    gray, labels, width, height, outer, top, bottom, staff, inner)
                            > 0) return stem;
        }
        return null;
    }

    /** Correct a semantic two-band endpoint only with stable, complete single-beam evidence. */
    private static boolean singleBeamAtPaleEndpoint(
            byte[] labels, byte[] gray, int width, int height, Component head, Staff staff) {
        float gap = staff.gap;
        int adaptive =
                BeamInkThreshold.at(
                        gray,
                        width,
                        height,
                        Math.round(head.centerX()),
                        Math.round(head.centerY() - gap * 5),
                        Math.round(head.centerY() + gap * 5),
                        gap);
        if (adaptive != 165
                || attachedRawStem(
                                gray,
                                width,
                                height,
                                head,
                                gap,
                                Math.max(1, Math.round(gap * .16f)),
                                adaptive + 5)
                        != null) return false;
        int[] pale = paleStemToSupportedBeam(labels, gray, width, height, head, staff, true);
        int[] mid =
                attachedRawStem(
                        gray, width, height, head, gap, Math.max(1, Math.round(gap * .16f)), 205);
        if (pale == null
                || mid == null
                || pale[2] != mid[2]
                || Math.abs(pale[0] - mid[0]) > gap * .3f
                || Math.abs(pale[1] - mid[1]) > gap * .25f
                || !PaleSingleBeamInk.supports(gray, width, height, pale, gap)) return false;
        boolean up = pale[2] < 0;
        int top = Math.max(0, pale[1] - Math.round(gap * (up ? .2f : 1.85f)));
        int bottom = Math.min(height - 1, pale[1] + Math.round(gap * (up ? 1.85f : .2f)));
        for (float distance : new float[] {-.65f, -.4f, .4f, .65f}) {
            int x = pale[0] + Math.round(gap * distance),
                    inner = pale[0] + Math.round(Math.copySign(.4f, distance) * gap);
            if (thickNonHeadBands(gray, labels, width, height, x, top, bottom, staff, inner, true)
                    != 1) return false;
            // A lighter second rooted band makes the single-beam override ambiguous.
            for (int threshold : new int[] {175, 185})
                if (BeamBandEvidence.thickNonHeadBandsAtThreshold(
                                gray, labels, width, height, x, top, bottom, staff, threshold,
                                inner)
                        > 1) return false;
        }
        return true;
    }

    /**
     * Aligned close heads can belong to independent voices. Prove both outer shafts before
     * assigning the upper head upward and the lower downward.
     */
    // A second displaced to the left puts the upstem almost on top of the downstem
    // of a third. The longer upward trace can borrow a flag for just the lower oval.
    private static boolean displacedDyadHasBareStem(byte[] gray, byte[] raw, int width, int height,
            Component lower, float gap, List<Component> heads) {
        if (gray == null || raw == null || heads == null || gap < 6) return false;
        for (Component upper : heads) {
            if (Math.abs(upper.centerX() - lower.centerX()) > gap * .24f
                    || Math.abs(lower.centerY() - upper.centerY() - gap) > gap * .22f) continue;
            for (Component other : heads) {
                if (Math.abs(upper.centerY() - other.centerY() - gap * .5f) > gap * .2f
                        || other.centerX() > upper.centerX() - gap * .8f
                        || Math.abs(other.maxX() - upper.minX()) > gap * .35f) continue;
                int[] down = directionalVoiceShaft(gray, width, height, upper, gap, 1);
                int[] up = directionalVoiceShaft(gray, width, height, other, gap, -1);
                if (down == null || up == null || Math.abs(down[0] - lower.minX()) > gap * .24f
                        || Math.abs(down[0] - up[0]) > gap * .45f
                        || down[1] - lower.centerY() < gap * 1.6f
                        || !FloatingTremoloPairs.bareVoiceTip(gray, width, height, lower, gap, down)) continue;
                int threshold = BeamInkThreshold.at(raw, width, height, down[0], upper.minY(), down[1], gap);
                int[] original = SingleShaftChords.directionalVoiceShaft(raw, width, height, upper, gap, 1, threshold, 2.3f);
                if (FloatingTremoloPairs.corroboratesVoiceShaft(down, original, gap)
                        && OpposedStemTips.bareShortTerminal(raw, width, height, original, gap, threshold)) return true;
            }
        }
        return false;
    }

    /** An extra beam needs support beyond a single raster column. */
    private static int supportedBeamBands(
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            int x,
            int top,
            int bottom,
            Staff staff,
            int stemwardX,
            boolean adaptive) {
        int count =
                thickNonHeadBands(
                        gray, labels, width, height, x, top, bottom, staff, stemwardX, adaptive);
        if (count < 2) return count;
        int left =
                thickNonHeadBands(
                        gray, labels, width, height, x - 1, top, bottom, staff, stemwardX,
                        adaptive);
        if (left >= count) return count;
        int right =
                thickNonHeadBands(
                        gray, labels, width, height, x + 1, top, bottom, staff, stemwardX,
                        adaptive);
        return right >= count ? count : Math.max(1, Math.max(left, right));
    }

    private static int thickBeamBands(
            byte[] gray, int width, int height, int x, int top, int bottom, float gap) {
        return thickBeamBands(gray, width, height, x, top, bottom, gap, null);
    }

    private static int thickBeamBands(
            byte[] gray,
            int width,
            int height,
            int x,
            int top,
            int bottom,
            float gap,
            Component owner) {
        if (x < 1 || x >= width - 1) return 0;
        int bands = 0, run = 0;
        for (int y = top; y <= Math.min(height, bottom + 1); y++) {
            boolean ink =
                    y <= bottom
                            && (gray[y * width + x - 1] & 255) < 165
                            && (gray[y * width + x] & 255) < 165
                            && (gray[y * width + x + 1] & 255) < 165;
            // A side probe can cross this same oval above the real rail. Its bounded
            // body cannot supply the independent second beam required by promotion.
            if (ink
                    && owner != null
                    && HeadInkBeamExclusion.onlyHead(
                            gray,
                            width,
                            height,
                            y,
                            Math.max(0, x - Math.round(gap * 2)),
                            Math.min(width - 1, x + Math.round(gap * 2)),
                            x,
                            1,
                            owner.minX(),
                            owner.maxX(),
                            owner.minY(),
                            owner.maxY(),
                            gap)) ink = false;
            if (ink) run++;
            else {
                if (run >= Math.max(3, Math.round(gap * .30f))) bands++;
                run = 0;
            }
        }
        return bands;
    }

    /** Cue glyphs have shorter shafts than the surrounding staff's full-size notation. */
    private static boolean cueHeadFlag(
            byte[] labels, byte[] gray, int width, int height, Component head, float staffGap) {
        float cueGap = Math.max((head.maxX() - head.minX() + 1) * .8f, head.maxY() - head.minY() + 1);
        if (cueGap < 6 || cueGap < staffGap * .5f || cueGap >= staffGap * .95f) return false;
        int threshold =
                BeamInkThreshold.at(
                                gray,
                                width,
                                height,
                                Math.round(head.centerX()),
                                Math.round(head.centerY() - cueGap * 5),
                                Math.round(head.centerY() + cueGap * 5),
                                cueGap)
                        + 5;
        int[] stem =
                attachedRawStem(
                        gray,
                        width,
                        height,
                        head,
                        cueGap,
                        Math.max(1, Math.round(cueGap * .16f)),
                        threshold,
                        9);
        return stem != null
                && hasCurvedFlag(
                        labels, gray, width, height, head, cueGap, stem[0], stem[1], stem[2] < 0);
    }

    // The inner beam sample can hit a swollen staff crossing or a neighboring
    // glyph. A downstroke that ends bare has no rail continuing past the root.
    static boolean bareCrossingEnd(byte[] labels, byte[] gray, byte[] raw, int w, int h, int x, int y, float g) {
        if (g<9 || g>25 || x<2*g || x+2*g>=w || y<2*g || y+g>=h || gray==raw || !RasterEvidence.sameRaster(gray,raw))
            return false;
        int left=x-Math.round(.70f*g), right=x+Math.round(.70f*g);
        int shaft=0, rules=0, neighboring=0, lastRule=-1;
        for (int v=y-Math.round(1.35f*g); v<=y; v++) {
            boolean rule=labels[v*w+right]==OmrMeasurePostProcessor.STAFF
                    && (gray[v*w+right]&255)<140 && (gray[v*w+left]&255)<140;
            if (rule) {
                rules++;
                lastRule=v;
                continue;
            }
            if (labels[v*w+left]==OmrMeasurePostProcessor.CLEF_OR_KEY) neighboring++;
            if (grayInk(gray,w,x-2,x+2,v,v,130)>=1 && grayInk(raw,w,x-2,x+2,v,v,130)>=1) shaft++;
        }
        if (shaft<.6f*g || rules<2 || neighboring<=.25f*g && y-lastRule>.36f*g) return false;
        return bareCrossingPlane(gray,w,x,y,g,neighboring>.25f*g)
                && bareCrossingPlane(raw,w,x,y,g,neighboring>.25f*g);
    }

    private static boolean bareCrossingPlane(byte[] a,int w,int x,int y,float g,boolean neighboring) {
        int d=Math.round(.75f*g), reach=Math.round(1.3f*g);
        int clear=0, bare=0;
        for(int v=y-Math.round(.85f*g);v<=y+.35f*g;v++) {
            if (v>=y && grayInk(a,w,x-2,x+d,v,v,120)==0) clear++;
            if (v<y && grayInk(a,w,x+d,x+reach,v,v,120)==0
                    && (neighboring || grayInk(a,w,x-reach,x-d,v,v,120)==0)) bare++;
        }
        return clear>=.18f*g && bare>=.48f*g;
    }
}
