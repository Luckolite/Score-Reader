// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BeamCountEvidence.detectBeamCount;
import static io.github.luckolite.interpreter.LedgerLineEvidence.printedLedgerLine;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.SingleShaftChords.directionalVoiceShaft;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;

final class SharedVoiceStems {
    private SharedVoiceStems() {}

    /** One printed oval can carry a sixteenth beam and an independently dotted eighth flag. */
    static boolean sharedDottedFlagAndDoubleBeam(ScoreNoteEvent note, DetectedNote printed,
            byte[] labels, byte[] gray, byte[] raw, int width, int height, List<Staff> staffs) {
        if (!sameRaster(gray, raw) || gray == raw || note.staffCount() != 2 || note.staffIndex() != 0
                || note.staffStep() < -5 || note.staffStep() > -3 || note.augmentationDots() != 1
                || note.beamCount() > 2 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.tupletDivisor() != 1
                || note.tiedFromPrevious() || note.boundaryTies() != 0 || note.articulations() != 0
                || note.crossStaffBeam() || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0) return false;
        var head = printed.head();
        var frame = StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, head);
        return pairedSharedFlagAndDoubleBeam(labels, gray, raw, width, height, head, printed.staffGap(), frame);
    }

    /** Preserve an opening unison when an upflag and a down-beamed voice share one head. */
    static boolean sharedOpeningFlagAndDoubleBeam(ScoreNoteEvent note, DetectedNote printed,
            List<DetectedNote> notes, byte[] gray, byte[] raw, int width, int height) {
        if (!sameRaster(gray, raw) || gray == raw || note.staffCount() != 2 || note.staffIndex() != 0
                || note.positionInMeasure() > .19f || note.staffStep() < -4 || note.staffStep() > 2
                || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.beamCount() > 2
                || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0) return false;
        var head = printed.head();
        float gap = printed.staffGap();
        if (gap < 13 || gap > 24
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap))
            return false;
        var up = directionalVoiceShaft(gray, width, height, head, gap, -1);
        var down = directionalVoiceShaft(gray, width, height, head, gap, 1);
        var rawUp = directionalVoiceShaft(raw, width, height, head, gap, -1);
        var rawDown = directionalVoiceShaft(raw, width, height, head, gap, 1);
        if (!pairedOpeningVoiceShaft(up, rawUp, gap) || !pairedOpeningVoiceShaft(down, rawDown, gap)
                || up[0] - down[0] < gap * .78f || rawUp[0] - rawDown[0] < gap * .73f
                || head.centerY() - rawUp[1] < gap * 3.3f || head.centerY() - rawUp[1] > gap * 4.8f
                || rawDown[1] - head.centerY() < gap * 3.1f || rawDown[1] - head.centerY() > gap * 5f
                || anotherHeadOwnsVoiceShaft(notes, printed, gap, rawUp, false)
                || anotherHeadOwnsVoiceShaft(notes, printed, gap, rawDown, true)
                || !sharedOpeningUpFlag(gray, width, height, head, up, gap)
                || !sharedOpeningUpFlag(raw, width, height, head, rawUp, gap)) return false;

        DetectedNote peer = null;
        for (var other : notes) {
            if (other == printed || other.event().measureIndex() != note.measureIndex()
                    || other.event().staffIndex() != note.staffIndex()) continue;
            float dx = other.head().centerX() - head.centerX();
            if (dx <= .3f * gap) return false;
            if (dx < .95f * gap || dx > 2.4f * gap
                    || other.head().centerY() < head.centerY() + .27f * gap
                    || other.head().centerY() > head.centerY() + 1.2f * gap
                    || other.event().kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            if (peer == null || other.head().centerX() < peer.head().centerX()) peer = other;
        }
        if (peer == null) return false;
        var peerDown = directionalVoiceShaft(gray, width, height, peer.head(), gap, 1);
        var rawPeerDown = directionalVoiceShaft(raw, width, height, peer.head(), gap, 1);
        if (peerDown == null && rawPeerDown != null)
            peerDown = fadedOpeningPeerShaft(gray, width, height, peer.head(), rawPeerDown, gap);
        return pairedOpeningVoiceShaft(peerDown, rawPeerDown, gap)
                && WrappedEighthTriplets.matchesBeamRails(gray, width, height,
                        openingDownShaft(head, down), openingDownShaft(peer.head(), peerDown), gap, 2)
                && WrappedEighthTriplets.matchesBeamRails(raw, width, height,
                        openingDownShaft(head, rawDown), openingDownShaft(peer.head(), rawPeerDown), gap, 2);
    }

    private static int[] fadedOpeningPeerShaft(
            byte[] gray, int width, int height, Component head, int[] raw, float gap) {
        // The prepared shaft can fade just before reaching the beam. Corroborate the upper
        // shaft independently and use the raw endpoint only for the subsequent prepared rail test.
        var stems = ClosedOctaveTripletBars.contrastShaft(gray, width, height, head.centerX(),
                head.centerY(), gap, new PrintedBeamShafts.Budget(65_000));
        if (stems.size() != 1) return null;
        var stem = stems.get(0);
        int x = (stem.left() + stem.right()) / 2;
        return stem.direction() == 1 && Math.abs(x - raw[0]) <= .15f * gap
                && stem.endY() - head.centerY() >= 2.35f * gap
                && raw[1] - stem.endY() >= 0 && raw[1] - stem.endY() <= .86f * gap
                ? new int[] {x, raw[1], 1} : null;
    }

    private static boolean pairedOpeningVoiceShaft(int[] prepared, int[] raw, float gap) {
        return prepared != null && raw != null && Math.abs(prepared[0] - raw[0]) <= .17f * gap
                && Math.abs(prepared[1] - raw[1]) <= .59f * gap;
    }

    private static boolean sharedOpeningUpFlag(
            byte[] ink, int width, int height, Component head, int[] stem, float gap) {
        // A nearby staff rule can lengthen the measured tip by a small fraction of the gap.
        int y = Math.round(head.centerY());
        return FloatingTremoloPairs.printedUpFlag(ink, width, height, new PairedTremoloInk.Stem(stem[0], y, stem[1]), gap)
                || FloatingTremoloPairs.printedUpFlag(ink, width, height,
                        new PairedTremoloInk.Stem(stem[0], y, stem[1] + Math.round(.23f * gap)), gap);
    }

    static PrintedBeamShafts.Shaft openingDownShaft(Component head, int[] stem) {
        return new PrintedBeamShafts.Shaft(stem[0], stem[0], Math.round(head.centerY()), stem[1], 1, List.of());
    }

    /** An opposing stem extending into the next staff is not evidence of lower-staff ownership. */
    static Staff sharedFlaggedUpperLedgerOwner(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff lower, List<Staff> staffs) {
        if (lower == null || lower.count != 2 || lower.index != 1 || head.centerY() >= lower.top
                || gray == raw || !sameRaster(gray, raw)) return null;
        int index = staffs.indexOf(lower);
        if (index <= 0) return null;
        Staff upper = staffs.get(index - 1);
        if (upper.count != 2 || upper.index != 0 || head.centerY() <= upper.bottom + upper.gap * 1.8f
                || head.centerY() >= upper.bottom + upper.gap * 3f) return null;
        float[] pitch = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, upper, head);
        float gap = pitch[1];
        float bottom = AccidentalPitchCenters.printedLedgerBottom(gray, width, height, head, pitch[0], gap);
        int step = PrintedPitchSteps.printedPitchStep(gray, width, height, head, bottom, gap);
        return LedgerPitchCorrection.expandedSecondLowerLedger(gray, raw, width, height, head, bottom, gap, step)
                && pairedSharedFlagAndDoubleBeam(labels, gray, raw, width, height, head, gap, upper)
                ? upper : null;
    }

    /** An attached flag and three finite ledgers keep the low note on its own treble staff. */
    static int flaggedThirdLedgerCount(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff staff) {
        if (staff.count != 2 || staff.index != 0 || gray == raw || !sameRaster(gray, raw)) return 0;
        float[] frame = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, head);
        float bottom = frame[0], gap = frame[1], depth = (head.centerY() - bottom) / gap;
        if (gap < 12 || gap > 25 || depth < 3.30f || depth > 3.82f) return 0;
        return flaggedThirdLedgerInkCount(labels, gray, raw, width, height,
                new int[]{head.minX(), head.maxX(), head.minY(), head.maxY()}, head.centerX(), head.centerY(), bottom, gap);
    }

    static int flaggedThirdLedgerInkCount(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            int[] box, float x, float y, float bottom, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || labels == null || labels.length != gray.length
                || gray.length != (long) width * height || !(gap >= 12 && gap <= 25)
                || x < 3 * gap || x + 3 * gap >= width || y < 7 * gap || y + 2 * gap >= height)
            return 0;
        var head = new Component(0, box[0], box[1], box[2], box[3], x, y);
        if (!FilledSparseBeamHead.completeInterior(gray, width, height, x, y, gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, x, y, gap)) return 0;
        float deepest = Float.NaN;
        for (int line = 1; line <= 3; line++) {
            float expected = bottom + line * gap;
            float a = printedLedgerLine(gray, width, height, head, expected, gap, true);
            float b = printedLedgerLine(raw, width, height, head, expected, gap, true);
            if (!(Math.abs(a - b) <= gap * .15f)) return 0;
            deepest = (a + b) * .5f;
        }
        if (y - deepest < gap * .32f || y - deepest > gap * .76f
                || Float.isFinite(printedLedgerLine(gray, width, height, head, bottom + 4 * gap, gap, true))
                || Float.isFinite(printedLedgerLine(raw, width, height, head, bottom + 4 * gap, gap, true)))
            return 0;
        int blank = Math.round(.20f * gap);
        var prepared = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap, blank, 195, 6, null, 2.5f);
        var source = StemAttachmentEvidence.attachedRawStem(raw, width, height, head, gap, blank, 195, 6, null, 2.5f);
        if (!FadedBeamEvidence.sameUpstem(prepared, source, gap)
                || y - source[1] < gap * 5.20f || y - source[1] > gap * 6.22f
                || source[0] - x < gap * .27f || source[0] - x > gap * .62f
                || !CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, head, gap, prepared[0], prepared[1], true)
                || !CurvedFlagEvidence.hasCurvedFlag(labels, raw, width, height, head, gap, source[0], source[1], true)) return 0;
        // Staff ownership has no implication for the number of attached flag roots.
        // An independently visible pair on both planes may retain its shorter value.
        var staff = new Staff(bottom - 4 * gap, bottom, gap);
        return adjacentUpFlagRoots(gray, labels, width, height, prepared, staff)
                        && adjacentUpFlagRoots(raw, labels, width, height, source, staff) ? 2 : 1;
    }

    private static boolean adjacentUpFlagRoots(
            byte[] gray, byte[] labels, int width, int height, int[] shaft, Staff staff) {
        int near = Math.max(0, shaft[1] - Math.round(staff.gap * .2f));
        int far = Math.min(height - 1, shaft[1] + Math.round(staff.gap * 2.1f));
        return OpposedStemTips.adjacentFlagRoots(gray, labels, width, height, shaft[0], near, far, staff, true);
    }

    static boolean sharedFlaggedLedgerFlat(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap) {
        int left = Math.round(head.centerX() - 2 * gap), right = Math.round(head.centerX() - 1.04f * gap);
        int top = Math.round(head.centerY() - 1.66f * gap), bottom = Math.round(head.centerY() + .76f * gap);
        return PrintedFlatGlyph.matches(gray, width, height, left, top, right, bottom, gap)
                && PrintedFlatGlyph.matches(raw, width, height, left, top, right, bottom, gap);
    }

    private static boolean pairedSharedFlagAndDoubleBeam(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, float gap, Staff frame) {
        if (frame == null || gap < 13 || gap > 24
                || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap)
                || !pairedSharedFlagDot(gray, raw, width, height, head, gap)) return false;
        var up = directionalVoiceShaft(gray, width, height, head, gap, -1);
        var rawUp = directionalVoiceShaft(raw, width, height, head, gap, -1);
        var down = directionalVoiceShaft(gray, width, height, head, gap, 1);
        var rawDown = directionalVoiceShaft(raw, width, height, head, gap, 1);
        if (up == null || rawUp == null || down == null || rawDown == null
                || up[0] - down[0] < gap * .86f
                || Math.abs(up[0] - rawUp[0]) > gap * .17f || Math.abs(down[0] - rawDown[0]) > gap * .17f
                || Math.abs(down[1] - rawDown[1]) > gap * .94f
                || head.centerY() - rawUp[1] < gap * 4.7f || head.centerY() - rawUp[1] > gap * 6.25f
                || down[1] - head.centerY() < gap * 2.65f || down[1] - head.centerY() > gap * 3.9f
                || !CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, head, gap, down[0], down[1], false, true)
                || !CurvedFlagEvidence.hasCurvedFlag(null, raw, width, height, head, gap, rawDown[0], rawDown[1], false, true))
            return false;
        if (detectBeamCount(labels, raw, width, height, head, frame, false, false, rawUp) != 2
                || detectBeamCount(labels, gray, width, height, head, frame, false, false, down) != 1
                || detectBeamCount(labels, raw, width, height, head, frame, false, false, rawDown) != 1)
            return false;
        if (corroboratesVoiceShaft(up, rawUp, gap))
            return detectBeamCount(labels, gray, width, height, head, frame, false, false, up) == 2;

        // The prepared stem may fade briefly at a rule while its raw stem reaches the beam.
        if (up[1] - rawUp[1] < gap * 1.45f || up[1] - rawUp[1] > gap * 2.4f
                || detectBeamCount(labels, gray, width, height, head, frame, false, false, rawUp) != 2)
            return false;
        int flank = Math.round(gap * .33f), x = rawUp[0];
        int first = rawUp[1] + Math.round(gap * 1.75f), last = head.minY() - Math.round(gap * .13f);
        return x - flank >= 0 && x + flank < width && first < last
                && BassDyadRecovery.bassShaftContrast(gray, raw, width, x, first, last, flank, true, .72f, gap * .55f);
    }

    private static boolean pairedSharedFlagDot(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap) {
        float reach = head.centerX() + gap * 2.4f;
        if (WrappedTripletDotInk.hasIndependentCore(gray, width, height, head.centerX(), head.centerY(), reach, gap)
                && WrappedTripletDotInk.hasIndependentCore(raw, width, height, head.centerX(), head.centerY(), reach, gap))
            return true;
        var prepared = WrappedTripletDotInk.offsetSharedFlagCore(
                gray, width, height, head.centerX(), head.centerY(), reach, gap);
        var original = WrappedTripletDotInk.offsetSharedFlagCore(
                raw, width, height, head.centerX(), head.centerY(), reach, gap);
        return prepared != null && original != null && Math.abs(prepared.x() - original.x()) <= gap * .14f
                && Math.abs(prepared.y() - original.y()) <= gap * .14f;
    }

    // Two voices may meet on a single quarter head at the edge of a chord.
    // Check the free tips from the outer heads, not through the whole chord.
    static boolean sharedChordQuarter(List<ScoreNoteEvent> notes, List<DetectedNote> printed, int i,
            byte[] gray, byte[] raw, int width, int height) {
        var n = notes.get(i);
        if (gray == raw || n.stemDirection() != 0 || n.staffCount() != 2 || n.unbeamedDurationBeats() != 1
                || n.leadingRestBeats() > 0 || n.followingRestBeats() > 0) return false;
        var h = printed.get(i).head();
        float gap = printed.get(i).staffGap();
        int[] up = directionalVoiceShaft(gray, width, height, h, gap, -1);
        int[] down = directionalVoiceShaft(gray, width, height, h, gap, 1);
        if (up == null || down == null || up[0] - down[0] < .7f * gap) return false;
        int[] a = directionalVoiceShaft(raw, width, height, h, gap, -1);
        int[] b = directionalVoiceShaft(raw, width, height, h, gap, 1);
        if (!corroboratesVoiceShaft(up, a, gap) || !corroboratesVoiceShaft(down, b, gap)) return false;
        var top = h;
        var bottom = h;
        int higher = 0, lower = 0;
        for (int j = 0; j < printed.size(); j++) {
            if (i == j) continue;
            var peer = notes.get(j);
            if (peer.measureIndex() != n.measureIndex() || peer.staffIndex() != n.staffIndex()) continue;
            var other = printed.get(j).head();
            if (Math.abs(other.centerX() - h.centerX()) > gap * .75f) {
                if (peer.stemDirection() > 0) higher++;
                if (peer.stemDirection() < 0) lower++;
                continue;
            }
            boolean above = other.centerY() < h.centerY();
            if (Math.abs(other.centerX() - h.centerX()) > .18f * gap || peer.beamCount() != 0
                    || peer.stemDirection() != (above ? 1 : -1) || peer.unbeamedDurationBeats() != 1
                    || Math.abs((above ? other.maxX() - up[0] : other.minX() - down[0])) > .3f * gap) return false;
            if (other.centerY() < top.centerY()) top = other;
            if (other.centerY() > bottom.centerY()) bottom = other;
        }
        return higher >= 2 && lower >= 2 && (top != h || bottom != h)
                && top.centerY() - up[1] > 2 * gap && down[1] - bottom.centerY() > 2 * gap
                && bareVoiceTip(gray, width, height, top, gap, up)
                && bareVoiceTip(raw, width, height, top, gap, a)
                && bareVoiceTip(gray, width, height, bottom, gap, down)
                && bareVoiceTip(raw, width, height, bottom, gap, b);
    }

    static boolean corroboratesVoiceShaft(int[] prepared, int[] original, float gap) {
        return prepared != null && original != null && prepared[2] == original[2]
                && Math.abs(prepared[0] - original[0]) <= gap * .16f
                && Math.abs(prepared[1] - original[1]) <= gap * .24f;
    }

    /** An intersecting slur may dirty a bare shaft below its independently clear tip. */
    static boolean bareVoiceTip(
            byte[] gray, int width, int height, Component head, float gap, int[] stem) {
        if (Math.abs(stem[1] - head.centerY()) > gap * 5) return false;
        if (sharedBareStemClear(gray, width, height, head, gap, stem)) return true;
        int x = stem[0], y = stem[1], direction = stem[2];
        int flank = Math.max(2, Math.round(gap * .24f)), reach = Math.round(gap * .8f);
        int length = Math.round(gap * .75f), cap = Math.round(gap * .22f);
        if (x - reach < 0 || x + reach >= width || y + direction * cap < 0
                || y + direction * cap >= height || y - direction * length < 0
                || y - direction * length >= height) return false;
        int narrow = 0;
        for (int i = 0; i < length; i++) {
            int at = (y - direction * i) * width + x;
            if ((gray[at] & 255) >= 170) continue;
            boolean branch = false;
            for (int dx = flank; dx <= reach; dx++)
                if ((gray[at - dx] & 255) < 175 || (gray[at + dx] & 255) < 175) branch = true;
            if (!branch) narrow++;
        }
        if (narrow < length - 1) return false;
        for (int i = 1; i <= cap; i++)
            if ((gray[(y + direction * i) * width + x] & 255) < 175) return false;
        return true;
    }

    /** A long upstem may move across columns before reaching the beam in prepared ink. */
    static boolean sharedUpstemReachesBeam(byte[] gray, int width, int height,
            Component head, Staff staff, float gap, int[] near, int[] attached) {
        if (near == null || attached == null || gap < 12 || gap > 28
                || near[2] != -1 || attached[2] != -1 || near[1] - attached[1] < gap * 1.4f
                || head.centerY() - attached[1] < gap * 4.6f || head.centerY() - attached[1] > gap * 7.3f
                || Math.abs(near[0] - attached[0]) > gap * .23f
                || !sharedBeamTouchesHead(gray, width, height, head, staff, gap, near))
            return false;
        int start = head.minY(), end = attached[1];
        if (start >= height || end < 0 || start <= end) return false;
        int blanks = 0, resolved = 0;
        for (int y = end; y <= start; y++) {
            float fraction = (start - y) / (float) (start - end);
            int x = Math.round(near[0] + fraction * (attached[0] - near[0]));
            if (x < 2 || x + 2 >= width) return false;
            int at = y * width + x;
            boolean ink = OpposedBeamEvidence.inclinedShaftPixel(gray, at)
                    || (gray[at - 2] & 255) < 155 || (gray[at + 2] & 255) < 155;
            if (!ink) {
                if (++blanks > 2) return false;
            } else {
                blanks = 0;
                resolved++;
            }
        }
        return resolved >= (start - end + 1) * .96f;
    }

    /** A bare stem can end just under an inclined bottom rule that obscures its taper. */
    static boolean bareVoiceTipBelowRule(byte[] gray, int width, int height,
            Staff staff, float gap, int[] shaft) {
        int x = shaft[0], tip = shaft[1];
        var rules = PrintedDirectionStaff.printedRules(gray, width, height, x, staff.bottom, gap);
        if (rules == null || tip - rules[0] < gap * .22f || tip - rules[0] > gap * .59f) return false;
        int first = Math.round(rules[0] + gap * .20f);
        int end = tip + Math.round(gap * .38f);
        int reach = Math.round(gap * .75f), outside = Math.max(3, Math.round(gap * .31f));
        if (first < 0 || end >= height || x - reach < 0 || x + reach >= width) return false;
        int narrow = 0, last = -1;
        for (int y = first; y <= end; y++) {
            int at = y * width + x;
            for (int dx = outside; dx <= reach; dx++)
                if ((gray[at - dx] & 255) < 150 || (gray[at + dx] & 255) < 150) return false;
            if (OpposedBeamEvidence.inclinedShaftPixel(gray, at)) {
                narrow++;
                last = y;
            }
        }
        return narrow >= Math.max(3, Math.round(gap * .18f)) && last >= tip - Math.round(gap * .13f)
                && last <= tip + Math.round(gap * .10f);
    }

    /** Prove a tapered free downstem where a staff rule or pale pixels obscure its last rows. */
    static boolean narrowFadingVoiceTip(
            byte[] ink, int width, int height, Component head, float gap, int[] shaft) {
        int x = shaft[0], tip = shaft[1];
        float length = tip - head.centerY();
        int reach = Math.round(gap * .86f), shoulder = Math.max(3, Math.round(gap * .33f));
        int top = tip - Math.round(gap * .90f), bottom = tip + Math.round(gap * .42f);
        if (shaft[2] != 1 || length < gap * 2.7f || length > gap * 4.25f
                || x - reach < 0 || x + reach >= width || top < 0 || bottom >= height) return false;
        int support = 0, last = -1;
        for (int y = top; y <= bottom; y++) {
            if (StemStrokeEvidence.rawRuleBeyondFlag(ink, width, y, x, gap, 160)) {
                if (y > tip) return false;
                continue;
            }
            int pixel = y * width + x;
            int core = Math.min(ink[pixel - 1] & 255, Math.min(ink[pixel] & 255, ink[pixel + 1] & 255));
            int left = 255, right = 255;
            for (int side = shoulder; side <= reach; side++) {
                left = Math.min(left, ink[pixel - side] & 255);
                right = Math.min(right, ink[pixel + side] & 255);
            }
            // A flag or smudged beam can carry dark ink to either flank of a stem.
            if (Math.min(left, right) < 150 && Math.max(left, right) - Math.min(left, right) > 25)
                return false;
            if (core < 155 && Math.min(left, right) - core >= 22) {
                if (y > tip + Math.round(gap * .14f)) return false;
                support++;
                last = y;
            }
        }
        return support >= Math.round(gap * .48f) && last >= tip - Math.round(gap * .29f);
    }

    /** Prove the near-side head shoulder touches this shaft away from staff rules. */
    static boolean sharedBeamTouchesHead(byte[] gray, int width, int height,
            Component head, Staff staff, float gap, int[] stem) {
        int direction = stem[2], x = stem[0];
        int inner = x + direction * Math.max(2, Math.round(gap * .35f));
        if (inner < 0 || inner >= width || head.minY() < 0 || head.maxY() >= height) return false;
        int first = Math.round(head.centerY() + direction * gap * .25f);
        int last = direction < 0 ? head.minY() : head.maxY();
        int contacts = 0;
        for (int y = first; direction < 0 ? y >= last : y <= last; y += direction) {
            float rule = (staff.pitchBottom - y) / staff.pitchGap;
            int line = Math.round(rule);
            if (line >= 0 && line <= 4 && Math.abs(rule - line) < .22f) continue;
            boolean touching = true;
            for (int col = Math.min(inner, x); col <= Math.max(inner, x); col++)
                if ((gray[y * width + col] & 255) >= 170) {
                    touching = false;
                    break;
                }
            if (touching && ++contacts >= 2) return true;
        }
        return false;
    }

    static boolean anotherHeadOwnsVoiceShaft(
            List<DetectedNote> notes, DetectedNote owner, float gap, int[] shaft, boolean limitToEndpoint) {
        for (var other : notes) {
            if (other == owner || Math.abs(other.head().centerX() - shaft[0]) >= gap * .9f) continue;
            float dy = (other.head().centerY() - owner.head().centerY()) * shaft[2];
            if (dy > gap * .4f && dy < Math.abs(shaft[1] - owner.head().centerY()) + gap * .5f
                    && (!limitToEndpoint || (shaft[1] - other.head().centerY()) * shaft[2] < gap * .9f)) return true;
        }
        return false;
    }

    /** A quarter shaft has no flag or beam branches outside staff crossings. */
    static boolean sharedBareStemClear(
            byte[] gray, int width, int height, Component head, float gap, int[] stem) {
        int dirty = 0, clear = 0;
        for (int distance = Math.round(gap * .95f);
                distance <= Math.abs(stem[1] - head.centerY());
                distance++) {
            int y = Math.round(head.centerY()) + stem[2] * distance;
            if (y < 0 || y >= height) return false;
            if (StemStrokeEvidence.rawRuleBeyondFlag(gray, width, y, stem[0], gap, 180)) continue;
            boolean ink = false;
            for (int side : new int[] {-1, 1}) {
                for (int dx = Math.max(3, Math.round(gap * .35f)); dx <= gap * .85f; dx++) {
                    int x = stem[0] + side * dx;
                    if (x < 0 || x >= width) return false;
                    if ((gray[y * width + x] & 255) < 180) ink = true;
                }
            }
            if (ink) dirty++;
            else clear++;
        }
        return dirty <= Math.max(1, Math.round(gap * .12f)) && clear >= gap;
    }
}
