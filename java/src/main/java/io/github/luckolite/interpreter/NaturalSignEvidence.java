// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.AccidentalRailEvidence.rawNaturalAtSeed;
import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;
import java.util.Map;

final class NaturalSignEvidence {
    private NaturalSignEvidence() {}

    static int stackedAccidentalCrossbars(
            byte[] gray,
            byte[] source,
            int width,
            int height,
            Component glyph,
            float headY,
            float gap,
            boolean crossesStaff,
            SourceLocalAccidental.AccidentalStrips[] strips,
            int ownerIndex) {
        int center = Math.round(headY);
        int reach = Math.round(gap * .88f);
        int margin = Math.max(2, Math.round(gap * .18f));
        int tail = Math.max(3, Math.round(gap * .26f));
        int absentTail = Math.max(1, Math.round(gap * .12f));
        int slant = (glyph.maxX() - glyph.minX() + 3) / 4;
        if (glyph.minX() < 0
                || glyph.maxX() >= width
                || center - reach - slant - tail < 0
                || center + reach + slant + tail >= height)
            return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        boolean[] staffRows = crossesStaff ? new boolean[reach * 2 + 1] : null;
        if (staffRows != null) {
            int x = Math.round(glyph.centerX());
            for (int index = 0; index < staffRows.length; index++)
                staffRows[index] =
                        FlagRootStaffRule.matches(
                                source, width, height, center - reach + index, x, gap, 165);
        }
        int detected = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        for (int y = center - margin; y <= center + margin; y++) {
            int[] stems = new int[4];
            int count = 0;
            for (int x = glyph.minX(); x <= glyph.maxX(); x++) {
                if (!bothPlanesInk(gray, source, width, x, y)) continue;
                int start = x;
                while (x < glyph.maxX() && bothPlanesInk(gray, source, width, x + 1, y)) x++;
                if (x == start) continue;
                if (count == 4 || x - start + 1 > gap * .42f) {
                    count = 0;
                    break;
                }
                stems[count++] = start;
                stems[count++] = x;
            }
            if (count != 4 || stems[2] - stems[1] < gap * .18f || stems[2] - stems[1] > gap * .57f)
                continue;
            float midpoint = (stems[0] + stems[3]) * .5f;
            int xLeft = (stems[0] + stems[1]) / 2;
            int xRight = (stems[2] + stems[3]) / 2;
            for (int rise = 1; rise <= 5; rise++) {
                int[] first =
                        stackedAccidentalRisingBand(
                                gray,
                                source,
                                width,
                                stems[0],
                                stems[3],
                                center - reach,
                                center - margin,
                                rise,
                                staffRows,
                                center - reach);
                int[] second =
                        stackedAccidentalRisingBand(
                                gray,
                                source,
                                width,
                                stems[0],
                                stems[3],
                                center + margin,
                                center + reach,
                                rise,
                                staffRows,
                                center - reach);
                if (first == null || second == null) continue;
                int leftShift = Math.round(-rise * .1f * (xLeft - midpoint));
                int rightShift = Math.round(-rise * .1f * (xRight - midpoint));
                int upLeft =
                        stackedAccidentalTail(
                                gray, source, width, xLeft, first[0] + leftShift, -1, tail);
                int upRight =
                        stackedAccidentalTail(
                                gray, source, width, xRight, first[0] + rightShift, -1, tail);
                int downLeft =
                        stackedAccidentalTail(
                                gray, source, width, xLeft, second[1] + leftShift, 1, tail);
                int downRight =
                        stackedAccidentalTail(
                                gray, source, width, xRight, second[1] + rightShift, 1, tail);
                int next;
                if (upLeft == tail && upRight == tail && downLeft == tail && downRight == tail)
                    next = ScoreNoteEvent.ACCIDENTAL_SHARP;
                else if (upLeft == tail
                        && downRight == tail
                        && upRight <= absentTail
                        && downLeft <= absentTail) next = ScoreNoteEvent.ACCIDENTAL_NATURAL;
                else continue;
                if (detected != ScoreNoteEvent.ACCIDENTAL_FROM_KEY && detected != next)
                    return ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
                if (strips != null && strips[ownerIndex] == null)
                    strips[ownerIndex] =
                            new SourceLocalAccidental.AccidentalStrips(
                                    next, stems[0], stems[3], rise, first[0], first[1], second[0],
                                    second[1]);
                detected = next;
            }
        }
        return detected;
    }

    private static int[] stackedAccidentalRisingBand(
            byte[] gray,
            byte[] source,
            int width,
            int left,
            int right,
            int first,
            int last,
            int rise,
            boolean[] staffRows,
            int staffOrigin) {
        int start = -1;
        int[] band = null;
        float midpoint = (left + right) * .5f;
        for (int y = first; y <= last + 1; y++) {
            boolean bridge = y <= last && (staffRows == null || !staffRows[y - staffOrigin]);
            if (bridge)
                for (int x = left; x <= right; x++) {
                    int row = Math.round(y - rise * .1f * (x - midpoint));
                    if (!bothPlanesInk(gray, source, width, x, row)) {
                        bridge = false;
                        break;
                    }
                }
            if (bridge && start < 0) start = y;
            if (!bridge && start >= 0) {
                if (y - start >= 2) {
                    if (band != null) return null;
                    band = new int[] {start, y - 1};
                }
                start = -1;
            }
        }
        return band;
    }

    private static int stackedAccidentalTail(
            byte[] gray, byte[] source, int width, int x, int start, int direction, int length) {
        for (int distance = 1; distance <= length; distance++) {
            int row = start + distance * direction;
            if (!bothPlanesInk(gray, source, width, x - 1, row)
                    && !bothPlanesInk(gray, source, width, x, row)
                    && !bothPlanesInk(gray, source, width, x + 1, row)) return distance - 1;
        }
        return length;
    }

    static boolean bothPlanesInk(byte[] gray, byte[] source, int width, int x, int y) {
        int index = y * width + x;
        return (gray[index] & 255) <= 165 && (source[index] & 255) <= 165;
    }

    static boolean pairedCompactChordSharps(
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            List<Component> heads,
            float gap) {
        if (gray == null || gap < 9 || gap > 25) return false;
        for (AccidentalCandidate candidate : candidates) {
            var box = candidate.component();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || box.maxX() - box.minX() < gap * 1.68f
                    || box.maxX() - box.minX() > gap * 2.04f
                    || box.maxY() - box.minY() < gap * 2.85f
                    || box.maxY() - box.minY() > gap * 3.30f
                    || box.maxX() > head.minX()
                    || head.minX() - box.maxX() > gap * .22f
                    || Math.abs(box.centerY() - head.centerY()) > gap * .75f) continue;
            Component peer = null;
            for (var other : heads) {
                float separation = Math.abs(other.centerY() - head.centerY());
                if (Math.abs(other.centerX() - head.centerX()) > gap * .17f
                        || separation < gap * .92f
                        || separation > gap * 1.22f) continue;
                if (peer != null) return false;
                peer = other;
            }
            if (peer == null) continue;
            var lower = head.centerY() > peer.centerY() ? head : peer;
            var upper = lower == head ? peer : head;
            int left = box.minX() + Math.round(gap * .18f);
            int divider = (box.minX() + box.maxX() + 2) / 2;
            int right = Math.min(box.maxX(), Math.round(upper.minX() - gap * .12f));
            int upperTop = Math.round(upper.centerY() - gap * 1.37f);
            int upperBottom = Math.round(upper.centerY() + gap * 1.61f);
            int lowerTop = Math.round(lower.centerY() - gap * 1.51f);
            int lowerBottom = Math.round(lower.centerY() + gap * 1.02f);
            int tipTop = Math.round(lower.centerY() + gap * .66f);
            if (upperTop < 0
                    || upperBottom >= height
                    || lowerTop < 0
                    || lowerBottom >= height
                    || left >= divider
                    || divider >= right
                    || !separateSharpTails(gray, width, left, divider, tipTop, lowerBottom, gap))
                continue;
            var budget = new PrintedBeamShafts.Budget(35_000);
            var a =
                    PrintedBeamShafts.at(
                            gray, width, height, upper.centerX(), upper.centerY(), gap, budget);
            var b =
                    PrintedBeamShafts.at(
                            gray, width, height, lower.centerX(), lower.centerY(), gap, budget);
            if (a.size() != 1
                    || b.size() != 1
                    || a.get(0).direction() != -1
                    || b.get(0).direction() != -1
                    || Math.max(a.get(0).left(), b.get(0).left())
                            > Math.min(a.get(0).right(), b.get(0).right())
                    || Math.abs(a.get(0).endY() - b.get(0).endY()) > gap * .18f) continue;
            // The lower crossbars touch the preceding stem. Verify their two free tails
            // before allowing that connected crop. The upper sign must pass the full proof.
            if (DoubleSharpEvidence.rawSharpInBounds(
                            gray,
                            width,
                            height,
                            upper,
                            gap,
                            divider + 1,
                            right,
                            upperTop,
                            upperBottom,
                            true,
                            true)
                    && DoubleSharpEvidence.rawSharpInBounds(
                            gray,
                            width,
                            height,
                            lower,
                            gap,
                            left,
                            divider,
                            lowerTop,
                            lowerBottom,
                            false)) return true;
        }
        return false;
    }

    private static boolean separateSharpTails(
            byte[] gray, int width, int left, int right, int top, int bottom, float gap) {
        int previousEnd = -1;
        int stems = 0;
        for (int x = left; x <= right; x++) {
            if (!StackedHeadSplitting.darkColumn(gray, width, x, top, bottom, .84f)) continue;
            int start = x;
            while (x < right && StackedHeadSplitting.darkColumn(gray, width, x + 1, top, bottom, .84f)) x++;
            if (x - start + 1 < 2 || x - start + 1 > gap * .29f) return false;
            if (++stems == 2
                    && (start - previousEnd < gap * .17f || start - previousEnd > gap * .46f))
                return false;
            previousEnd = x;
        }
        return stems == 2;
    }

    /** A detached digit over a neighboring beamed attack has its own non-accidental owner. */
    static boolean detachedPriorFingeringLooksLikeFlat(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component digit, Component head, float gap, Staff owner,
            List<Staff> staffs, List<Component> heads) {
        if (gray == null || raw == null || gray.length != raw.length || owner.count != 1
                || gap < 11 || gap > 24) return false;
        int glyphWidth = digit.maxX() - digit.minX() + 1, glyphHeight = digit.maxY() - digit.minY() + 1;
        float clearance = head.minX() - digit.maxX();
        if (glyphWidth < gap * .48f || glyphWidth > gap * .84f
                || glyphHeight < gap * .95f || glyphHeight > gap * 1.36f
                || clearance < gap * .94f || clearance > gap * 1.65f
                || Math.abs(head.centerY() - digit.maxY()) > gap * .33f) return false;
        Component previous = null;
        for (var peer : heads) {
            float dx = head.centerX() - peer.centerX(), dy = peer.centerY() - digit.maxY();
            if (dx < gap * 1.85f || dx > gap * 2.8f || dy < gap * .76f || dy > gap * 1.40f
                    || Math.abs(peer.centerX() - digit.centerX()) > gap * .22f
                    || StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, peer) != owner
                    || !OpposedBeamEvidence.filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !OpposedBeamEvidence.filledBeamEndpointCore(raw, width, height, peer, gap)) continue;
            if (previous != null) return false;
            previous = peer;
        }
        return previous != null
                && detachedOneOverOwnedBeam(gray, width, height, digit, previous, head, gap)
                && detachedOneOverOwnedBeam(raw, width, height, digit, previous, head, gap);
    }

    private static boolean detachedOneOverOwnedBeam(
            byte[] gray, int width, int height, Component sign, Component previous, Component head, float gap) {
        int margin = 2;
        int left = Math.max(0, sign.minX() - margin), right = Math.min(width - 1, sign.maxX() + margin);
        int top = Math.max(0, sign.minY() - margin), bottom = Math.min(height - 1, sign.maxY() + margin);
        var digits = RawNumeralComponents.capture(gray, width, height, left, top, right, bottom,
                () -> {}, () -> {});
        if (digits.components().size() != 1) return false;
        var one = digits.components().get(0);
        if (one.left <= left || one.right >= right || one.top <= top || one.bottom >= bottom
                || !TripletRhythmDetector.fingerOne(gray, width, one)) return false;
        int h = one.bottom - one.top + 1, w = one.right - one.left + 1;
        // A flat's bowl expands before the foot; the numeral has a slender lower middle.
        for (int y = one.top + Math.round(h * .47f); y <= one.top + Math.round(h * .72f); y++) {
            int ink = 0;
            for (int x = one.left; x <= one.right; x++)
                if ((gray[y * width + x] & 255) <= 165) ink++;
            if (ink > w * .67f) return false;
        }
        var budget = new PrintedBeamShafts.Budget(28_000);
        var a = UpperLedgerEvidence.downShaft(gray, width, height, previous, gap, budget);
        var b = UpperLedgerEvidence.downShaft(gray, width, height, head, gap, budget);
        return a != null && b != null
                && WrappedEighthTriplets.matchesRailBridge(gray, width, height, a, b, gap, true);
    }

    /** A clipped union can reuse the same printed natural at the next step of a run. */
    static boolean priorHeadOwnsFusedNatural(
            byte[] gray, byte[] raw, int width, int height, Component union, Component head,
            List<Component> heads, List<AccidentalCandidate> glyphs, float gap) {
        if (raw == null || raw.length != gray.length
                || head.minX() - union.maxX() < gap * 1.05f
                || head.minX() - union.maxX() > gap * 1.75f) return false;
        for (Component prior : heads) {
            float advance = head.centerX() - prior.centerX();
            float heightChange = Math.abs(head.centerY() - prior.centerY());
            if (advance < gap * 1.35f || advance > gap * 1.95f
                    || heightChange < .40f * gap || heightChange > .64f * gap
                    || union.maxX() < prior.minX() || union.maxX() > prior.centerX()) continue;
            for (AccidentalCandidate candidate : glyphs) {
                var core = candidate.component();
                float clearance = prior.minX() - core.maxX();
                if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || core.minX() != union.minX() || core.minY() != union.minY() || core.maxY() != union.maxY()
                        || union.maxX() - core.maxX() < .22f * gap || clearance < 0 || clearance > .50f * gap
                        || Math.abs(core.centerY() - prior.centerY()) > .18f * gap) continue;
                if (naturalBetweenContinuedRules(gray, raw, width, height, core, prior, gap)
                        && AccidentalRailEvidence.rawNaturalAtSeed(gray, width, height, core, prior, gap)
                        && AccidentalRailEvidence.rawNaturalAtSeed(raw, width, height, core, prior, gap)) return true;
                // An ascending neighbor can absorb the upper staff ink and widen the mask.
                // The entire natural must fit in the earlier owner's original sign box.
                if (head.centerY() < prior.centerY()
                        && rawNaturalAtSeed(gray, width, height, core, prior, gap, 0)
                        && rawNaturalAtSeed(raw, width, height, core, prior, gap, 0)) return true;
            }
        }
        return false;
    }

    /** Prove a narrow accidental whose slur or staff joins can make its mask ambiguous. */
    static boolean ownedContinuedNatural(
            byte[] gray, byte[] raw, int width, int height, Component glyph, Component head,
            List<Component> heads, float gap) {
        if (head.minX() - glyph.maxX() < .12f * gap
                || Math.abs(glyph.centerY() - head.centerY()) > .16f * gap
                || !naturalBetweenContinuedRules(gray, raw, width, height, glyph, head, gap))
            return false;
        return heads.stream().noneMatch(peer -> peer != head && peer.maxX() >= glyph.minX()
                && peer.minX() <= head.minX() + gap * .55f
                && Math.abs(peer.centerY() - head.centerY()) <= gap * .48f
                && Math.abs(peer.centerY() - glyph.centerY()) <= gap * .38f);
    }

    /** A printed natural in a vertical chord can retain only a pale lower-right spine. */
    static boolean paleNaturalInUnbeamedChord(
            byte[] gray, byte[] raw, int width, int height, Component glyph, Component head,
            List<Component> heads, float gap) {
        if (!sameRaster(gray, raw) || gap < 14 || gap > 24) return false;
        int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
        float advance = head.minX() - glyph.maxX();
        if (span < gap * .55f || span > gap * .81f || depth < gap * 1.35f || depth > gap * 2.18f
                || advance < gap * .20f || advance > gap * .60f) return false;
        boolean above = false, below = false;
        for (Component peer : heads) {
            if (peer == head || Math.abs(peer.centerX() - head.centerX()) > gap * .20f) continue;
            float offset = (peer.centerY() - head.centerY()) / gap;
            if (Math.abs(offset) < .82f || Math.abs(offset) > 1.18f
                    || !printedFilledOval(gray, width, peer, gap)
                    || !printedFilledOval(raw, width, peer, gap)) continue;
            if (offset < 0) above = true;
            else below = true;
        }
        return above && below && paleNaturalStroke(gray, raw, width, height, glyph, head.centerY(), gap);
    }

    private static boolean paleNaturalStroke(
            byte[] gray, byte[] raw, int width, int height, Component glyph, float pitch, float gap) {
        int y = Math.round(pitch), flank = Math.max(3, Math.round(gap * .19f));
        if (glyph.minX() - flank * 2 < 0 || glyph.maxX() + flank >= width
                || y - Math.round(gap * 1.16f) < 0 || y + Math.round(gap * 1.23f) >= height) return false;
        for (int left = glyph.minX(); left < glyph.minX() + flank; left++)
            for (int right = glyph.minX() + Math.round(gap * .38f); right <= glyph.maxX(); right++) {
                int center = (left + right) / 2;
                if (right - left < gap * .31f || !accidentalWing(gray, raw, width, left, center, right,
                                y - Math.round(gap * 1.15f), y - Math.round(gap * .72f))
                        || !distinctNaturalBar(gray, raw, width, left, right, flank,
                                y - Math.round(gap * .76f), y - Math.round(gap * .29f))
                        || !distinctNaturalBar(gray, raw, width, left, right, flank,
                                y + 1, y + Math.round(gap * .58f))
                        || !paleNaturalCounter(gray, raw, width, left, right,
                                y - Math.round(gap * .24f), y)) continue;
                if (faintNaturalTail(gray, raw, width, right, flank,
                        y + Math.round(gap * .67f), y + Math.round(gap * 1.22f))) return true;
            }
        return false;
    }

    private static boolean paleNaturalCounter(byte[] gray, byte[] raw, int width,
            int left, int right, int top, int bottom) {
        int hits = 0;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            if (inkMean(gray, row, left + 2, right - 2) >= 175
                    && inkMean(raw, row, left + 2, right - 2) >= 184) hits++;
        }
        return hits >= (bottom - top + 1) * .64f;
    }

    private static boolean faintNaturalTail(
            byte[] gray, byte[] raw, int width, int spine, int flank, int top, int bottom) {
        int hits = 0;
        for (int y = top; y <= bottom; y++) {
            int at = y * width + spine;
            if (Math.min(gray[at - flank] & 255, gray[at + flank] & 255) - (gray[at] & 255) >= 25
                    && Math.min(raw[at - flank] & 255, raw[at + flank] & 255) - (raw[at] & 255) >= 13)
                hits++;
        }
        return hits >= (bottom - top + 1) * .58f;
    }

    /** A staff crossing can leave the natural's lower-right foot in a detached model component. */
    static boolean topChordNaturalWithDetachedFoot(byte[] gray, byte[] raw, int width, int height,
            Component glyph, Component head, List<Component> heads, List<AccidentalCandidate> candidates, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 15 || gap > 25) return false;
        int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
        float clearance = head.minX() - glyph.maxX();
        if (span < gap * .59f || span > gap * .82f || depth < gap * 1.85f || depth > gap * 2.38f
                || clearance < gap * .10f || clearance > gap * .44f
                || Math.abs(glyph.centerY() - head.centerY()) > gap * .32f) return false;
        boolean chord = false;
        for (var peer : heads) {
            float dy = peer.centerY() - head.centerY();
            if (Math.abs(peer.centerX() - head.centerX()) <= gap * .18f
                    && dy >= gap * .85f && dy <= gap * 1.20f
                    && printedFilledOval(gray, width, peer, gap)
                    && printedFilledOval(raw, width, peer, gap)) {
                chord = true;
                break;
            }
        }
        if (!chord) return false;
        Component foot = null;
        for (var candidate : candidates) {
            var part = candidate.component();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || part.minY() - glyph.maxY() < gap * .23f || part.minY() - glyph.maxY() > gap * .70f
                    || part.centerY() - head.centerY() < gap * 1.0f || part.centerY() - head.centerY() > gap * 1.54f
                    || part.maxX() - part.minX() + 1 > gap * .29f
                    || part.maxY() - part.minY() + 1 > gap * .47f
                    || part.centerX() < glyph.centerX() || part.centerX() > glyph.maxX()) continue;
            if (foot != null) return false;
            foot = part;
        }
        return foot != null && detachedFootNaturalInk(gray, raw, width, height, glyph, head, foot, gap);
    }

    private static boolean detachedFootNaturalInk(byte[] gray, byte[] raw, int width, int height,
            Component glyph, Component head, Component foot, float gap) {
        int y = Math.round(head.centerY()), flank = Math.max(3, Math.round(gap * .19f));
        int footAxis = Math.round(foot.centerX());
        if (glyph.minX() - 2 * flank < 0 || glyph.maxX() + flank >= width
                || y - Math.round(gap * 1.47f) < 0 || foot.maxY() >= height) return false;
        for (int left = glyph.minX(); left <= glyph.minX() + flank; left++) {
            if (footAxis - left < gap * .20f
                    || !offsetNaturalWing(gray, raw, width, left, footAxis, flank,
                            y - Math.round(gap * 1.47f), y - Math.round(gap))
                    || !offsetNaturalWing(gray, raw, width, footAxis, left, flank, foot.minY(), foot.maxY())) continue;
            for (int right = glyph.maxX() - flank; right <= glyph.maxX(); right++) {
                if (right - left < gap * .32f || right - left > gap * .62f
                        || Math.abs(footAxis - right) > gap * .16f) continue;
                if (distinctNaturalBar(gray, raw, width, left, right, flank,
                            y - Math.round(gap * .62f), y - Math.round(gap * .23f))
                        && distinctNaturalBar(gray, raw, width, left, right, flank,
                            y + Math.round(gap * .17f), y + Math.round(gap * .56f))
                        && splitNaturalPaper(gray, raw, width, left, right, y - Math.round(gap * .15f), y - 1))
                    return true;
            }
        }
        return false;
    }

    /** Refit a split cancellation to the upper head of a shared-stem ledger third. */
    static boolean splitNaturalBeforeBassThird(byte[] gray, byte[] raw, int width, int height,
            Component glyph, Component upper, List<Component> heads, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 14 || gap > 22) return false;
        int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
        float clearance = upper.minX() - glyph.maxX();
        if (span < gap * .54f || span > gap * .83f || depth < gap * 1.92f || depth > gap * 2.43f
                || clearance < gap * .30f || clearance > gap * .63f
                || Math.abs(glyph.centerY() - upper.centerY()) > gap * .28f) return false;
        Component lower = null;
        for (var peer : heads) {
            if (peer == upper || peer.maxX() < glyph.minX()
                    || peer.minX() > upper.minX() + gap * .24f) continue;
            float dy = peer.centerY() - upper.centerY();
            if (Math.abs(dy) < gap * .48f) return false;
            if (dy < gap * .93f || dy > gap * 1.27f
                    || Math.abs(peer.centerX() - upper.centerX()) > gap * .16f) continue;
            if (lower != null) return false;
            lower = peer;
        }
        return lower != null
                && sharedMixedOctaveShaft(gray, width, height, upper, lower, gap, 170)
                && sharedMixedOctaveShaft(raw, width, height, upper, lower, gap, 170)
                && splitNaturalWings(gray, raw, width, height, glyph,
                        Math.round(upper.centerY() + gap * .16f), gap);
    }

    /** A semantic cut can retain only the upper bar of a faint printed natural. */
    static boolean splitPaleNatural(byte[] gray, byte[] raw, int width, int height,
            Component glyph, Component head, List<Component> heads, float gap) {
        if (!sameRaster(gray, raw) || gap < 14 || gap > 22) return false;
        int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
        float clearance = head.minX() - glyph.maxX(), end = head.centerY() - glyph.maxY();
        if (span < .49f * gap || span > .78f * gap || depth < 1.05f * gap || depth > 1.72f * gap
                || clearance < .10f * gap || clearance > .64f * gap
                || end < 0 || end > .30f * gap) return false;
        for (var peer : heads)
            if (peer != head && peer.maxX() >= glyph.minX() && peer.minX() <= head.minX() + gap * .35f
                    && Math.abs(peer.centerY() - head.centerY()) <= gap * .44f) return false;
        return splitNaturalWings(gray, raw, width, height, glyph, Math.round(head.centerY()), gap);
    }

    private static boolean splitNaturalWings(byte[] gray, byte[] raw, int width, int height,
            Component glyph, int y, float gap) {
        int leftStart = glyph.minX() - 1, rightEnd = glyph.maxX() + 1;
        int flank = Math.round(.19f * gap);
        if (leftStart - 2 * flank < 0 || rightEnd + flank + 1 >= width
                || y - Math.round(1.43f * gap) < 0 || y + Math.round(1.30f * gap) >= height)
            return false;
        for (int left = leftStart; left <= glyph.minX() + flank; left++)
            for (int right = left + Math.round(.37f * gap);
                    right <= Math.min(rightEnd, left + Math.round(.68f * gap)); right++) {
                if (offsetNaturalWing(gray, raw, width, left, right, flank,
                                y - Math.round(1.43f * gap), y - Math.round(.83f * gap))
                        && offsetNaturalWing(gray, raw, width, right, left, flank,
                                y + Math.round(.70f * gap), y + Math.round(1.30f * gap))
                        && splitNaturalBar(gray, raw, width, left, right, flank,
                                y - Math.round(.83f * gap), y - Math.round(.24f * gap))
                        && splitNaturalBar(gray, raw, width, left, right, flank,
                                y + Math.round(.06f * gap), y + Math.round(.67f * gap))
                        && splitNaturalPaper(gray, raw, width, left, right,
                                y - Math.round(.28f * gap), y + Math.round(.10f * gap))) return true;
            }
        return false;
    }

    /** Keep the leaning sign anchored to a single detached upper-ledger owner. */
    static Component tiltedLedgerSharp(byte[] gray, byte[] source, int width, int height,
            List<AccidentalCandidate> candidates, List<Component> heads, Component head, float gap) {
        if (!sameRaster(gray, source) || source == gray || gap < 13 || gap > 20) return null;
        float previousX = Float.NEGATIVE_INFINITY;
        for (var other : heads) {
            float separation = head.centerX() - other.centerX();
            if (Math.abs(other.centerY() - head.centerY()) > gap * 2.7f || separation > gap * 3.3f) continue;
            if (other != head && Math.abs(separation) < gap * .27f) return null;
            if (separation > gap * .27f) previousX = Math.max(previousX, other.centerX());
        }
        if (head.centerX() - previousX < gap * 2.1f || head.centerX() - previousX > gap * 3.3f) return null;
        Component sign = null;
        for (var candidate : candidates) {
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            var glyph = candidate.component();
            float clear = head.minX() - glyph.maxX();
            float span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
            if (clear < gap * .12f || clear > gap * .44f || span < gap * .88f || span > gap * 1.35f
                    || depth < gap * 2.65f || depth > gap * 3.35f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .20f
                    || glyph.minX() < previousX + gap * .54f) continue;
            if (sign != null) return null;
            sign = glyph;
        }
        return sign != null && AccidentalSlurSpines.confirmsTiltedPrintedSharp(
                gray, source, width, height, previousX, head.centerX(), head.centerY(), gap) ? sign : null;
    }

    /** A thin upper natural and a lower sharp can share the same printed octave shaft. */
    static MixedOctaveSign mixedAccidentalsOnDownstemOctave(
            byte[] gray, byte[] source, int width, int height, Component head, List<Component> heads,
            List<AccidentalCandidate> candidates, float gap, float staffTop) {
        if (!sameRaster(gray, source) || gray == source || gap < 14 || gap > 22
                || !(head.centerY() > staffTop + .24f * gap && head.centerY() < staffTop + .86f * gap
                        || head.centerY() > staffTop - 3.24f * gap && head.centerY() < staffTop - 2.55f * gap))
            return null;
        Component peer = null;
        for (var other : heads) {
            float separation = Math.abs(other.centerY() - head.centerY());
            if (Math.abs(other.centerX() - head.centerX()) > gap * .15f
                    || separation < gap * 3.18f || separation > gap * 3.61f
                    || (other.centerY() < staffTop) == (head.centerY() < staffTop)) continue;
            if (peer != null) return null;
            peer = other;
        }
        if (peer == null) return null;
        var upper = head.centerY() < peer.centerY() ? head : peer;
        var lower = upper == head ? peer : head;
        if (lower.centerY() < staffTop + .24f * gap || lower.centerY() > staffTop + .86f * gap
                || upper.centerY() < staffTop - 3.24f * gap || upper.centerY() > staffTop - 2.55f * gap)
            return null;
        Component natural = null, sharp = null;
        for (var candidate : candidates) {
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            var glyph = candidate.component();
            if (glyph.maxX() <= upper.minX() - gap * .10f && glyph.maxX() >= upper.minX() - gap * .64f
                    && glyph.maxY() <= upper.centerY() && glyph.maxY() >= upper.centerY() - gap * .30f
                    && splitPaleNatural(gray, source, width, height, glyph, upper, heads, gap)) {
                if (natural != null) return null;
                natural = glyph;
            }
            float clear = lower.minX() - glyph.maxX();
            int depth = glyph.maxY() - glyph.minY() + 1, span = glyph.maxX() - glyph.minX() + 1;
            if (clear >= 0 && clear <= gap * .25f && span >= gap * .85f && span <= gap * 1.14f
                    && depth >= gap * 4.45f && depth <= gap * 5.05f
                    && Math.abs(glyph.minY() - upper.centerY()) <= gap * .22f
                    && glyph.maxY() - lower.centerY() >= gap * 1.08f && glyph.maxY() - lower.centerY() <= gap * 1.58f) {
                if (sharp != null) return null;
                sharp = glyph;
            }
        }
        if (natural == null || sharp == null || Math.abs(natural.minX() - sharp.minX()) > gap * .17f
                || sharp.minY() - natural.maxY() < 1 || sharp.minY() - natural.maxY() > gap * .23f
                || !sharedMixedOctaveShaft(source, width, height, upper, lower, gap, 170)
                || !sharedMixedOctaveShaft(gray, width, height, upper, lower, gap, 205)
                || !AccidentalSlurSpines.confirmsPrintedSharp(gray, source, width, height,
                        sharp.minX() - gap * .68f, lower.centerX(), lower.centerY(), gap)) return null;
        return upper == head
                ? new MixedOctaveSign(ScoreNoteEvent.ACCIDENTAL_NATURAL, natural)
                : new MixedOctaveSign(ScoreNoteEvent.ACCIDENTAL_SHARP, sharp);
    }

    private static boolean sharedMixedOctaveShaft(
            byte[] ink, int width, int height, Component upper, Component lower, float gap, int threshold) {
        var a = StemAttachmentEvidence.attachedRawStem(ink, width, height, upper, gap, 2, threshold);
        var b = StemAttachmentEvidence.attachedRawStem(ink, width, height, lower, gap, 2, threshold);
        return a != null && b != null && a[2] == 1 && b[2] == 1
                && Math.abs(a[0] - b[0]) <= 2 && Math.abs(a[1] - b[1]) <= 2;
    }

    /** A long natural can retain an offset spine past a staff or ledger attachment. */
    static Component longNaturalOwner(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, List<Component> candidates, float gap) {
        return longNaturalOwner(gray, raw, width, height, head, heads, candidates, gap, false);
    }

    static Component longNaturalOwner(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, List<Component> candidates, float gap, boolean staffRule) {
        Component owner = null;
        for (var glyph : candidates) {
            float clearance = head.minX() - glyph.maxX();
            if (clearance < gap * .16f || clearance > gap * .56f
                    || !provesLongNaturalInk(gray, raw, width, height, glyph.minX(), glyph.maxX(),
                            glyph.minY(), glyph.maxY(), head.centerY(), gap, staffRule)
                    || heads.stream().anyMatch(peer -> peer != head && peer.maxX() >= glyph.minX()
                        && peer.minX() < head.minX() + gap * .2f
                        && Math.abs(peer.centerY() - head.centerY()) <= gap * .42f)) continue;
            if (owner != null) return null;
            owner = glyph;
        }
        return owner;
    }

    static boolean provesLongNaturalInk(byte[] gray, byte[] raw, int width, int height,
            int first, int last, int top, int bottom, float noteY, float gap) {
        return provesLongNaturalInk(gray, raw, width, height, first, last, top, bottom, noteY, gap, false);
    }

    static boolean provesLongNaturalInk(byte[] gray, byte[] raw, int width, int height,
            int first, int last, int top, int bottom, float noteY, float gap, boolean staffRule) {
        if (gray == raw || !sameRaster(gray, raw) || gray.length != (long) width * height
                || !Float.isFinite(gap) || gap < 15 || gap > 25 || !Float.isFinite(noteY)) return false;
        int span = last - first + 1, depth = bottom - top + 1;
        int flank = Math.round(gap * .19f), edge = Math.round(gap * .25f);
        int y = Math.round(noteY);
        if (span < gap * .61f || span > gap * .89f || depth < gap * 2.83f || depth > gap * 3.44f
                || noteY - top < gap * 1.38f || noteY - top > gap * 1.82f
                || bottom - noteY < gap * 1.28f || bottom - noteY > gap * 1.78f
                || first < 2 * flank || last + flank + 1 >= width
                || y - Math.round(gap * 1.52f) < 0 || y + Math.round(gap * 1.29f) >= height)
            return false;
        for (int left = first; left <= first + edge; left++) {
            for (int right = last - edge; right <= last; right++) {
                if (right - left < gap * .31f || right - left > gap * .65f) continue;
                if (offsetNaturalWing(gray, raw, width, left, right, flank,
                            y - Math.round(gap * 1.52f), y - Math.round(gap * 1.05f))
                        && offsetNaturalWing(gray, raw, width, right, left, flank,
                            y + Math.round(gap * .91f), y + Math.round(gap * 1.29f))
                        && splitNaturalBar(gray, raw, width, left, right, flank,
                            y - Math.round(gap * .74f), y - Math.round(gap * .31f))
                        && splitNaturalBar(gray, raw, width, left, right, flank,
                            y + Math.round(gap * .16f), y + Math.round(gap * .61f))
                        && (staffRule ? naturalCounterAroundStaffRule(gray, raw, width, left, right, flank, y, gap)
                            : splitNaturalPaper(gray, raw, width, left, right,
                                    y - Math.round(gap * .24f), y + Math.round(gap * .06f))
                                || splitNaturalPaper(gray, raw, width, left, right,
                                    y - Math.round(gap * .16f), y + Math.round(gap * .12f)))) return true;
            }
        }
        return false;
    }

    private static boolean naturalCounterAroundStaffRule(byte[] gray, byte[] raw, int width,
            int left, int right, int flank, int centerY, float gap) {
        int near = Math.round(gap * .14f), reach = Math.round(gap * .33f);
        for (int y = centerY - near; y <= centerY + near; y++) {
            int row = y * width;
            int preparedRule = inkMean(gray, row, left + 2, right - 2);
            int originalRule = inkMean(raw, row, left + 2, right - 2);
            if (preparedRule > 145 || originalRule > 150
                    || inkMean(gray, row, left - 2 * flank, left - flank) > 145
                    || inkMean(raw, row, left - 2 * flank, left - flank) > 150
                    || inkMean(gray, row, right + 2, right + flank + 1) > 145
                    || inkMean(raw, row, right + 2, right + flank + 1) > 150) continue;
            if (naturalCounterOpening(gray, raw, width, left, right, centerY - reach, y - 1,
                        preparedRule, originalRule)
                    && naturalCounterOpening(gray, raw, width, left, right, y + 1, centerY + reach,
                        preparedRule, originalRule)) return true;
        }
        return false;
    }

    private static boolean naturalCounterOpening(byte[] gray, byte[] raw, int width,
            int left, int right, int top, int bottom, int preparedRule, int originalRule) {
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            if (inkMean(gray, row, left + 2, right - 2) >= preparedRule + 45
                    && inkMean(raw, row, left + 2, right - 2) >= originalRule + 32) return true;
        }
        return false;
    }

    /** A staff or ledger line can cross a tall natural on or above the top rule. */
    static Component tallLedgerCancellation(byte[] gray, byte[] raw, int width, int height,
            List<Component> glyphs, Component head, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || gap < 14 || gap > 26) return null;
        int y = Math.round(head.centerY()), flank = Math.round(gap * .19f);
        int reach = Math.round(gap * 1.4f);
        if (y < reach || y + reach >= height) return null;
        for (var glyph : glyphs) {
            float advance = head.centerX() - glyph.centerX();
            int span = glyph.maxX() - glyph.minX() + 1, length = glyph.maxY() - glyph.minY() + 1;
            if (advance < gap * 1.03f || advance > gap * 1.65f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .36f
                    || span < gap * .55f || span > gap * .94f
                    || length < gap * 2.55f || length > gap * 3.65f
                    || glyph.maxX() >= head.minX() || glyph.minX() < 2 * flank
                    || glyph.maxX() + flank + 1 >= width) continue;
            int inset = Math.round(gap * .14f);
            for (int left = glyph.minX(); left <= glyph.minX() + inset; left++)
                for (int right = glyph.maxX(); right >= glyph.maxX() - inset; right--) {
                    if (right - left < Math.max(6, gap * .32f) || right - left > gap * .58f
                            || !offsetNaturalWing(gray, raw, width, left, right, flank,
                                    y - reach, y - Math.round(gap * .9f), .70f)
                            || !offsetNaturalWing(gray, raw, width, right, left, flank,
                                    y + Math.round(gap * .85f), y + Math.round(gap * 1.37f), .70f)
                            || !splitNaturalBar(gray, raw, width, left, right, flank,
                                    y - Math.round(gap * .83f), y - Math.round(gap * .20f))
                            || !splitNaturalBar(gray, raw, width, left, right, flank,
                                    y + Math.round(gap * .12f), y + Math.round(gap * .8f))) continue;
                    int half = Math.round(gap * .10f);
                    for (int middle = y - 2 * half; middle <= y; middle++)
                        if (splitNaturalPaper(gray, raw, width, left, right,
                                middle - half, middle + half)) return glyph;
                }
        }
        return null;
    }

    static boolean offsetNaturalWing(byte[] gray, byte[] raw, int width,
            int spine, int opposite, int flank, int top, int bottom) {
        return offsetNaturalWing(gray, raw, width, spine, opposite, flank, top, bottom, .60f);
    }

    private static boolean offsetNaturalWing(byte[] gray, byte[] raw, int width,
            int spine, int opposite, int flank, int top, int bottom, float minimumSupport) {
        int hits = 0;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            if (naturalSpineContrast(gray, row, spine, opposite, flank) >= 23
                    && naturalSpineContrast(raw, row, spine, opposite, flank) >= 10) hits++;
        }
        return hits >= (bottom - top + 1) * minimumSupport;
    }

    private static int naturalSpineContrast(byte[] ink, int row, int x, int other, int flank) {
        int left = ink[row + x - flank] & 255, right = ink[row + x + flank] & 255;
        return Math.min(Math.min(left, right), ink[row + other] & 255) - (ink[row + x] & 255);
    }

    static boolean splitNaturalBar(byte[] gray, byte[] raw, int width, int left, int right,
            int flank, int top, int bottom) {
        int run = 0;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            if (localNaturalBar(gray, row, left, right, flank, 30)
                    && localNaturalBar(raw, row, left, right, flank, 17)) {
                if (++run >= 2) return true;
            } else run = 0;
        }
        return false;
    }

    private static boolean localNaturalBar(byte[] ink, int row, int left, int right,
            int flank, int contrast) {
        int center = inkMean(ink, row, left + 1, right - 1);
        int margin = Math.min(inkMean(ink, row, left - 2 * flank, left - flank),
                inkMean(ink, row, right + 1, right + flank + 1));
        return center < 175 && margin - center >= contrast;
    }

    static boolean splitNaturalPaper(byte[] gray, byte[] raw, int width, int left, int right,
            int top, int bottom) {
        int paper = 0;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            if (inkMean(gray, row, left + 2, right - 2) >= 205
                    && inkMean(raw, row, left + 2, right - 2) >= 165) paper++;
        }
        return paper >= (bottom - top + 1) * .60f;
    }

    /** Two detached, offset spine tips can belong to a short natural cut by the staff rules. */
    static Component naturalWithDetachedSpines(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, List<AccidentalCandidate> candidates, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 15 || gap > 25) return null;
        int middle = Math.round(head.centerY());
        int flank = Math.max(3, Math.round(gap * .18f));
        Component result = null;
        for (var candidate : candidates) {
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            var body = candidate.component();
            int span = body.maxX() - body.minX() + 1, depth = body.maxY() - body.minY() + 1;
            int clearance = head.minX() - body.maxX();
            if (span < gap * .59f || span > gap * .84f || depth < gap * 1.20f || depth > gap * 1.53f
                    || clearance < gap * .09f || clearance > gap * .32f
                    || Math.abs(body.centerY() - head.centerY()) > gap * .16f
                    || head.centerX() - body.centerX() < gap * .79f || head.centerX() - body.centerX() > gap * 1.12f
                    || body.minX() < flank * 2 || body.maxX() + flank + 1 >= width
                    || middle - 2 * gap < 0 || middle + 2 * gap >= height) continue;
            if (heads.stream().anyMatch(peer -> peer != head && peer.centerX() < head.centerX() + gap * .24f
                    && peer.maxX() >= body.minX() && Math.abs(peer.centerY() - head.centerY()) <= gap * .53f)) continue;
            if (!detachedNaturalSpines(gray, raw, width, body, candidates, middle, flank, gap)) continue;
            if (result != null) return null;
            result = body;
        }
        return result;
    }

    private static boolean detachedNaturalSpines(byte[] gray, byte[] raw, int width, Component body,
            List<AccidentalCandidate> candidates, int middle, int flank, float gap) {
        for (var topSeed : candidates) {
            var top = topSeed.component();
            if (topSeed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || !naturalSpineTip(top, body, body.minY() - top.maxY(), gap)
                    || middle - top.minY() < gap * 1.25f || middle - top.minY() > gap * 1.7f) continue;
            for (var bottomSeed : candidates) {
                var bottom = bottomSeed.component();
                if (bottomSeed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || !naturalSpineTip(bottom, body, bottom.minY() - body.maxY(), gap)
                        || bottom.maxY() - middle < gap * 1.22f || bottom.maxY() - middle > gap * 1.6f) continue;
                for (int left = top.minX(); left <= top.maxX(); left++) {
                    for (int right = bottom.minX(); right <= bottom.maxX(); right++) {
                        if (right - left < Math.max(4, gap * .18f) || right - left > gap * .36f
                                || !offsetNaturalWing(gray, raw, width, left, right, flank, top.minY(), top.maxY())
                                || !offsetNaturalWing(gray, raw, width, right, left, flank, bottom.minY(), bottom.maxY())
                                || !splitNaturalBar(gray, raw, width, left, right, flank,
                                        middle - Math.round(gap * .68f), middle - Math.round(gap * .27f))
                                || !splitNaturalBar(gray, raw, width, left, right, flank,
                                        middle + Math.round(gap * .17f), middle + Math.round(gap * .59f))) continue;
                        // A ruled line darkens the nominal hole. Read the paper just beyond it.
                        int first = middle + Math.round(gap * .05f), last = middle + Math.round(gap * .19f);
                        int paper = 0;
                        for (int y = first; y <= last; y++) {
                            int row = y * width;
                            if (inkMean(gray, row, left + 2, right - 2) >= 151
                                    && inkMean(raw, row, left + 2, right - 2) >= 173) {
                                if (++paper >= 2) return true;
                            } else paper = 0;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean naturalSpineTip(Component tip, Component body, int separation, float gap) {
        int w = tip.maxX() - tip.minX() + 1, h = tip.maxY() - tip.minY() + 1;
        return separation >= gap * .095f && separation <= gap * .32f
                && w >= gap * .11f && w <= gap * .29f && h >= gap * .48f && h <= gap * .79f
                && tip.minX() >= body.minX() && tip.maxX() <= body.maxX()
                && Math.abs(tip.centerX() - body.centerX()) <= gap * .23f;
    }

    /** The accidental mask can stop at a natural's bottom crossbar and leave its lower stem to the staff. */
    static boolean naturalWithClippedLowerStem(byte[] gray, byte[] raw, int width, int height,
            Component glyph, Component head, List<Component> heads, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 15 || gap > 24) return false;
        int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
        int clearance = head.minX() - glyph.maxX();
        int y = Math.round(head.centerY());
        if (span < .59f * gap || span > .83f * gap || depth < 2.00f * gap || depth > 2.34f * gap
                || clearance < .18f * gap || clearance > .46f * gap
                || Math.abs(glyph.centerY() - head.centerY()) > .23f * gap
                || y - glyph.minY() < 1.27f * gap || y - glyph.minY() > 1.60f * gap
                || glyph.maxY() - y < .55f * gap || glyph.maxY() - y > .78f * gap
                || heads.stream().anyMatch(peer -> peer != head
                        && peer.maxX() >= glyph.minX() && peer.minX() < head.minX() + gap * .26f
                        && Math.abs(peer.centerY() - head.centerY()) <= gap * .49f)) return false;
        int flank = Math.max(3, Math.round(gap * .19f));
        int from = glyph.minX() + Math.round(.10f * gap), to = glyph.minX() + Math.round(.28f * gap);
        int freeBelow = glyph.maxY() + Math.round(gap * .26f);
        if (from - 2 * flank < 0 || glyph.maxX() + flank + 1 >= width || glyph.minY() < 0 || freeBelow >= height)
            return false;
        for (int left = from; left <= to; left++) {
            int firstRight = left + Math.round(.30f * gap), lastRight = left + Math.round(.49f * gap);
            for (int right = firstRight; right <= Math.min(glyph.maxX(), lastRight); right++) {
                if (!offsetNaturalWing(gray, raw, width, left, right, flank,
                                glyph.minY(), glyph.minY() + Math.round(gap * .43f))
                        || !offsetNaturalWing(gray, raw, width, right, left, flank, glyph.maxY() + 1, freeBelow)
                        || !splitNaturalBar(gray, raw, width, left, right, flank,
                                y - Math.round(gap * .65f), y - Math.round(gap * .17f))
                        || !splitNaturalBar(gray, raw, width, left, right, flank,
                                y + Math.round(gap * .19f), y + Math.round(gap * .56f))) continue;
                int paper = 0;
                for (int row = y + 1; row <= y + Math.round(gap * .20f); row++) {
                    int at = row * width;
                    if (inkMean(gray, at, left + 2, right - 2) >= 151
                            && inkMean(raw, at, left + 2, right - 2) >= 173) {
                        if (++paper >= 2) return true;
                    } else paper = 0;
                }
            }
        }
        return false;
    }

    /** Recover a natural whose two bars and lower stem are separated by staff-rule masks. */
    static Component naturalWithSplitBars(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, List<AccidentalCandidate> candidates, float gap) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 15 || gap > 25) return null;
        int y = Math.round(head.centerY());
        int flank = Math.max(3, Math.round(gap * .18f));
        if (y - gap * 1.2f < 0 || y + gap * 1.7f >= height) return null;
        Component match = null;
        for (var upperSeed : candidates) {
            var upper = upperSeed.component();
            int span = upper.maxX() - upper.minX() + 1, depth = upper.maxY() - upper.minY() + 1;
            int clear = head.minX() - upper.maxX();
            if (upperSeed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || span < gap * .53f || span > gap * .75f || depth < gap * .83f || depth > gap * 1.16f
                    || clear < gap * .12f || clear > gap * .36f
                    || head.centerY() - upper.centerY() < gap * .27f || head.centerY() - upper.centerY() > gap * .48f
                    || upper.minX() < 2 * flank || upper.maxX() + flank + 1 >= width) continue;
            if (heads.stream().anyMatch(peer -> peer != head && peer.maxX() >= upper.minX()
                    && peer.minX() <= head.minX() + .19f * gap
                    && Math.abs(peer.centerY() - head.centerY()) <= .47f * gap)) continue;
            if (!splitBarsNaturalInk(gray, raw, width, upper, candidates, y, flank, gap)) continue;
            if (match != null) return null;
            match = upper;
        }
        return match;
    }

    private static boolean splitBarsNaturalInk(byte[] gray, byte[] raw, int width, Component upper,
            List<AccidentalCandidate> candidates, int y, int flank, float gap) {
        for (var lowerSeed : candidates) {
            var lower = lowerSeed.component();
            int span = lower.maxX() - lower.minX() + 1, depth = lower.maxY() - lower.minY() + 1;
            int split = lower.minY() - upper.maxY();
            if (lowerSeed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || span < gap * .50f || span > gap * .70f || depth < gap * .37f || depth > gap * .65f
                    || split < gap * .095f || split > gap * .28f
                    || lower.centerY() - y < gap * .28f || lower.centerY() - y > gap * .48f
                    || Math.abs(lower.minX() - upper.minX()) > gap * .14f
                    || lower.maxX() > upper.maxX() + gap * .06f) continue;
            for (var footSeed : candidates) {
                var foot = footSeed.component();
                int footGap = foot.minY() - lower.maxY();
                if (footSeed.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                        || foot.maxX() - foot.minX() + 1 < gap * .10f || foot.maxX() - foot.minX() + 1 > gap * .28f
                        || foot.maxY() - foot.minY() + 1 < gap * .46f || foot.maxY() - foot.minY() + 1 > gap * .79f
                        || footGap < gap * .11f || footGap > gap * .28f
                        || foot.minX() < lower.centerX() || foot.maxX() > lower.maxX()
                        || foot.maxY() - y < gap * 1.19f || foot.maxY() - y > gap * 1.53f) continue;
                for (int left = upper.minX(); left <= upper.minX() + Math.round(gap * .22f); left++) {
                    for (int right = foot.minX(); right <= foot.maxX(); right++) {
                        if (right - left < Math.max(5, gap * .22f) || right - left > gap * .48f) continue;
                        if (offsetNaturalWing(gray, raw, width, left, right, flank,
                                        upper.minY() + 1, upper.minY() + Math.round(gap * .27f))
                                && offsetNaturalWing(gray, raw, width, right, left, flank,
                                        foot.minY() + Math.round(gap * .14f), foot.maxY())
                                && splitNaturalBar(gray, raw, width, left, right, flank,
                                        y - Math.round(gap * .54f), y - Math.round(gap * .19f))
                                && splitNaturalBar(gray, raw, width, left, right, flank,
                                        y + Math.round(gap * .24f), y + Math.round(gap * .56f))
                                && splitNaturalPaper(gray, raw, width, left, right,
                                        y + 1, y + Math.round(gap * .12f))) return true;
                    }
                }
            }
        }
        return false;
    }

    /** Read a narrow natural whose short bars leave only a flat or split mask component. */
    static Component naturalInBeamedStaffPair(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, List<AccidentalCandidate> candidates,
            Component prior, float gap, boolean raisedCounter) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 14 || gap > 24) return null;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        int first = x - Math.round(gap * 1.35f), last = x - Math.round(gap * .89f);
        int counter = raisedCounter ? y - Math.round(gap * .20f) : y;
        int flank = Math.max(3, Math.round(gap * .18f));
        int top = y - Math.round(gap * 1.36f), bottom = y + Math.round(gap * 1.18f);
        if (first < 2 * flank || head.minX() + flank >= width || top < 0 || bottom >= height) return null;
        for (var peer : heads)
            if (peer != head && peer.minX() <= head.minX() + gap * .20f && peer.maxX() >= first
                    && Math.abs(peer.centerY() - head.centerY()) <= gap * .45f) return null;
        int slender = Math.max(5, Math.round(gap * .23f)), wide = Math.round(gap * .41f);
        for (int left = first; left <= last; left++) {
            for (int right = left + slender; right <= left + wide; right++) {
                int clear = head.minX() - right;
                if (clear < gap * .17f || clear > gap * .60f) continue;
                Component seed = naturalPairSeed(candidates, prior, left, right, y, gap);
                if (seed == null
                        || !offsetNaturalWing(gray, raw, width, left, right, flank,
                                top, y - Math.round(gap * .72f), .48f)
                        || !offsetNaturalWing(gray, raw, width, right, left, flank,
                                y + Math.round(gap * .65f), bottom)
                        || !splitNaturalBar(gray, raw, width, left, right, flank,
                                y - Math.round(gap * .65f), y - Math.round(gap * .28f))
                        || !splitNaturalBar(gray, raw, width, left, right, flank,
                                y + Math.round(gap * .16f), y + Math.round(gap * .58f))
                        || !splitNaturalPaper(gray, raw, width, left, right,
                                counter - Math.round(gap * .10f), counter + Math.round(gap * .10f))) continue;
                return seed;
            }
        }
        return null;
    }

    private static Component naturalPairSeed(List<AccidentalCandidate> candidates, Component prior,
            int left, int right, int y, float gap) {
        Component best = null;
        for (var candidate : candidates) {
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            var glyph = candidate.component();
            if (prior != null && glyph != prior || glyph.minX() > left + gap * .14f
                    || glyph.maxX() < right - gap * .14f || glyph.maxX() - glyph.minX() + 1 > gap * .91f
                    || glyph.maxY() < y - gap * .6f || glyph.minY() > y + gap * .63f
                    || glyph.maxY() - glyph.minY() + 1 < gap * .6f
                    || Math.abs(glyph.centerX() - (left + right) * .5f) > gap * .17f) continue;
            if (best == null || glyph.area() > best.area()) best = glyph;
        }
        return best;
    }

    /** Read the offset spines and two detached bars when staff rules cross a narrow natural. */
    static Component naturalCrossedByStaffLines(
            byte[] gray, byte[] raw, int width, int height, Component head, List<Component> heads,
            List<AccidentalCandidate> candidates, float gap, boolean compact) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 23) return null;
        Component choice = null;
        for (var candidate : candidates) {
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            var glyph = candidate.component();
            if (!staffCrossedNaturalInk(gray, raw, width, height, glyph, head, gap, compact)) continue;
            if (choice != null || heads.stream().anyMatch(peer -> peer != head
                    && peer.minX() <= head.minX() + gap * .3f && peer.maxX() >= glyph.minX()
                    && Math.abs(peer.centerY() - head.centerY()) <= gap * .45f)) return null;
            choice = glyph;
        }
        return choice;
    }

    private static boolean staffCrossedNaturalInk(byte[] gray, byte[] raw, int width, int height,
            Component glyph, Component head, float gap, boolean compact) {
        float span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
        float clearance = head.minX() - glyph.maxX();
        if (span < .58f * gap || span > .87f * gap || depth < 2.6f * gap || depth > 3.55f * gap
                || (compact ? clearance < 1 || clearance >= .16f * gap
                        : clearance < .16f * gap || clearance > .55f * gap)
                || Math.abs(head.centerY() - glyph.centerY()) > .32f * gap) return false;
        int flank = Math.max(3, Math.round(.22f * gap));
        int y = Math.round(head.centerY());
        if (glyph.minX() - 2 * flank < 0 || glyph.maxX() + flank + 1 >= width
                || y - Math.round(1.54f * gap) < 0 || y + Math.round(1.72f * gap) >= height)
            return false;
        for (int left = glyph.minX(); left <= glyph.minX() + flank - 1; left++)
            for (int right = glyph.maxX() - (compact ? flank * 2 : flank - 1); right <= glyph.maxX(); right++) {
                if (right - left < .35f * gap || right - left > .69f * gap) continue;
                if (offsetNaturalWing(gray, raw, width, left, right, flank,
                                y - Math.round(1.51f * gap), y - Math.round(.81f * gap))
                        && offsetNaturalWing(gray, raw, width, right, left, flank,
                                y + Math.round(1.04f * gap), y + Math.round(1.69f * gap))
                        && (compact ? adjoiningNaturalBars(gray, raw, width, left, right, flank, y, gap)
                                : splitNaturalBar(gray, raw, width, left, right, flank,
                                        y - Math.round(.62f * gap), y - Math.round(.19f * gap))
                                        && splitNaturalBar(gray, raw, width, left, right, flank,
                                                y + Math.round(.31f * gap), y + Math.round(.83f * gap)))
                        && splitNaturalPaper(gray, raw, width, left, right,
                                y + Math.round(.10f * gap), y + Math.round(.26f * gap))) return true;
            }
        return false;
    }

    /** Read a tall natural aligned to the lower head when mask bounds clip its outer paper. */
    static Component tallNaturalForLowerColumnHead(
            byte[] gray, byte[] raw, int width, int height, Component head, List<Component> heads,
            List<AccidentalCandidate> candidates, float gap, float measureLeft) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 12 || gap > 26
                || heads.stream().noneMatch(peer -> peer != head
                        && Math.abs(peer.centerX() - head.centerX()) <= gap * .25f
                        && head.centerY() - peer.centerY() >= gap * .78f
                        && head.centerY() - peer.centerY() <= gap * 1.19f)) return null;
        Component choice = null;
        for (var candidate : candidates) {
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            var glyph = candidate.component();
            int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
            int clearance = head.minX() - glyph.maxX();
            if (span < gap * .60f || span > gap * .89f || depth < gap * 3.28f || depth > gap * 3.88f
                    || clearance < gap * .48f || clearance > gap * .76f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .18f) continue;
            int left = glyph.minX() - Math.round(gap * .17f);
            int right = glyph.maxX() - Math.round(gap * .11f);
            if (left < 0 || left < measureLeft || right <= left) continue;
            var silhouette = new Component(glyph.area(), left, right, glyph.minY(), glyph.maxY(),
                    glyph.centerX(), glyph.centerY());
            if (!rawNaturalAtSeed(gray, width, height, silhouette, head, gap, 0)
                    || !rawNaturalAtSeed(raw, width, height, silhouette, head, gap, 0)) continue;
            if (choice != null || heads.stream().anyMatch(peer -> peer != head
                    && peer.centerX() < head.centerX() - gap * .32f
                    && peer.maxX() >= left && Math.abs(peer.centerY() - head.centerY()) <= gap * .41f))
                return null;
            choice = glyph;
        }
        return choice;
    }

    /** The top bass rule can bisect the white counter of an opening natural. */
    static Component openingBassRuleNatural(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, List<AccidentalCandidate> candidates, float gap, float leftEdge) {
        if (!sameRaster(gray, raw) || gray == raw || gap < 14 || gap > 24
                || head.centerX() - leftEdge > gap * 2.25f) return null;
        int y = Math.round(head.centerY());
        int flank = Math.max(3, Math.round(gap * .22f));
        if (y - Math.round(gap * 1.55f) < 0 || y + Math.round(gap * 1.75f) >= height) return null;
        Component found = null;
        for (var candidate : candidates) {
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            var glyph = candidate.component();
            int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
            int clearance = head.minX() - glyph.maxX();
            if (glyph.minX() < leftEdge || glyph.minX() - 2 * flank < 0 || glyph.maxX() + flank + 1 >= width
                    || span < gap * .58f || span > gap * .87f || depth < gap * 2.6f || depth > gap * 3.2f
                    || clearance < gap * .22f || clearance > gap * .57f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .27f
                    || !openingBassRuleNaturalInk(gray, raw, width, glyph, gap, y, flank)) continue;
            if (found != null || heads.stream().anyMatch(peer -> peer != head
                    && peer.centerX() > leftEdge && peer.minX() <= head.minX() + gap * .28f
                    && Math.abs(peer.centerY() - head.centerY()) <= gap * .37f)) return null;
            found = glyph;
        }
        return found;
    }

    private static boolean openingBassRuleNaturalInk(byte[] gray, byte[] raw, int width,
            Component glyph, float gap, int y, int flank) {
        for (int left = glyph.minX(); left < glyph.minX() + flank; left++) {
            for (int right = glyph.maxX() - flank; right <= glyph.maxX(); right++) {
                if (right - left < gap * .37f || right - left > gap * .66f) continue;
                if (offsetNaturalWing(gray, raw, width, left, right, flank,
                                y - Math.round(gap * 1.55f), y - Math.round(gap * .91f))
                        && offsetNaturalWing(gray, raw, width, right, left, flank,
                                y + Math.round(gap * 1.15f), y + Math.round(gap * 1.75f))
                        && splitNaturalBar(gray, raw, width, left, right, flank,
                                y - Math.round(gap * .82f), y - Math.round(gap * .37f))
                        && splitNaturalBar(gray, raw, width, left, right, flank,
                                y + Math.round(gap * .32f), y + Math.round(gap * .76f))
                        && splitNaturalPaper(gray, raw, width, left, right,
                                y - Math.round(gap * .06f), y + Math.round(gap * .10f)))
                    return true;
            }
        }
        return false;
    }

    /** The adjoining notehead is too close to serve as the natural's right paper flank. */
    private static boolean adjoiningNaturalBars(byte[] gray, byte[] raw, int width, int left, int right,
            int flank, int y, float gap) {
        return adjoiningNaturalBar(gray, raw, width, left, right, flank,
                        y - Math.round(.60f * gap), y - Math.round(.16f * gap))
                && adjoiningNaturalBar(gray, raw, width, left, right, flank,
                        y + Math.round(.31f * gap), y + Math.round(.84f * gap));
    }

    private static boolean adjoiningNaturalBar(byte[] gray, byte[] raw, int width, int left, int right,
            int flank, int first, int last) {
        int run = 0;
        for (int y = first; y <= last; y++) {
            int row = y * width;
            int a = inkMean(gray, row, left + 1, right - 1);
            int b = inkMean(raw, row, left + 1, right - 1);
            if (a < 175 && b < 175
                    && inkMean(gray, row, left - 2 * flank, left - flank) - a >= 30
                    && inkMean(raw, row, left - 2 * flank, left - flank) - b >= 17) {
                if (++run == 2) return true;
            } else run = 0;
        }
        return false;
    }

    /** A faint natural can retain only its central body in the accidental mask. */
    static Component shortStaffSpaceNatural(
            byte[] gray, byte[] raw, int width, int height, Component head,
            List<Component> heads, List<AccidentalCandidate> candidates, float gap) {
        if (gray == raw || !sameRaster(gray, raw) || gap < 14 || gap > 28) return null;
        int y = Math.round(head.centerY());
        if (y - Math.round(.99f * gap) < 0 || y + Math.round(1.04f * gap) >= height) return null;
        Component choice = null;
        for (var candidate : candidates) {
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            Component glyph = candidate.component();
            int span = glyph.maxX() - glyph.minX() + 1, depth = glyph.maxY() - glyph.minY() + 1;
            int clearance = head.minX() - glyph.maxX();
            float offset = glyph.centerY() - head.centerY();
            if (span < .30f * gap || span > .55f * gap
                    || depth < 1.2f * gap || depth > 1.85f * gap
                    || clearance < .20f * gap || clearance > .47f * gap
                    || offset < .12f * gap || offset > .52f * gap
                    || glyph.minX() < 1 || glyph.maxX() >= width - 1) continue;
            if (heads.stream().anyMatch(peer -> peer != head
                    && peer.centerX() > glyph.centerX() && peer.centerX() < head.centerX()
                    && Math.abs(peer.centerY() - head.centerY()) <= .62f * gap)) continue;
            if (!shortNaturalWingsAndBars(gray, raw, width, glyph, y, gap)) continue;
            if (choice != null) return null;
            choice = glyph;
        }
        return choice;
    }

    private static boolean shortNaturalWingsAndBars(
            byte[] gray, byte[] raw, int width, Component seed, int y, float gap) {
        int bodyCenter = (seed.minX() + seed.maxX()) / 2;
        int topFirst = y - Math.round(.99f * gap), topLast = y - Math.round(.70f * gap);
        int bottomFirst = y + Math.round(.65f * gap), bottomLast = y + Math.round(1.04f * gap);
        int upperBar = y - Math.round(.30f * gap), lowerBar = y + Math.round(.28f * gap);
        int counter = y - Math.round(.04f * gap);
        int minWingRows = Math.max(3, Math.round(.18f * gap));
        for (int left = seed.minX(); left <= bodyCenter; left++) {
            for (int right = bodyCenter + 1; right <= seed.maxX(); right++) {
                if (right - left < .16f * gap || right - left > .34f * gap) continue;
                if (!shortNaturalWing(gray, raw, width, left, right, topFirst, topLast, minWingRows)
                        || !shortNaturalWing(gray, raw, width, right, left,
                                bottomFirst, bottomLast, minWingRows)) continue;
                int x = (left + right) / 2;
                if (shortNaturalCounter(gray, width, x, upperBar, counter, lowerBar, 102, 43)
                        && shortNaturalCounter(raw, width, x, upperBar, counter, lowerBar, 158, 28))
                    return true;
            }
        }
        return false;
    }

    private static boolean shortNaturalWing(
            byte[] gray, byte[] raw, int width, int spine, int other, int top, int bottom, int minRows) {
        int rows = 0;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            if (inkMean(gray, row, other - 1, other + 1) - inkMean(gray, row, spine - 1, spine + 1) >= 32
                    && inkMean(raw, row, other - 1, other + 1) - inkMean(raw, row, spine - 1, spine + 1) >= 18
                    && ++rows >= minRows) return true;
        }
        return false;
    }

    private static boolean shortNaturalCounter(
            byte[] ink, int width, int x, int upper, int counter, int lower, int minTone, int minContrast) {
        int interior = squareInkMean(ink, width, x, counter);
        return interior >= minTone && interior - Math.max(squareInkMean(ink, width, x, upper),
                squareInkMean(ink, width, x, lower)) >= minContrast;
    }

    private static int squareInkMean(byte[] ink, int width, int x, int y) {
        int sum = 0;
        for (int row = y - 1; row <= y + 1; row++)
            sum += inkMean(ink, row * width, x - 1, x + 1);
        return sum / 3;
    }

    /** A tight natural can look like a flat when staff ink clips its central spines. */
    static boolean narrowNaturalInStaffSpace(
            byte[] gray, byte[] raw, int width, int height, Component seed, Component head,
            List<Component> heads, float gap) {
        if (gray == null || raw == null || raw.length != gray.length || gap < 12 || gap > 22)
            return false;
        int span = seed.maxX() - seed.minX() + 1, seedHeight = seed.maxY() - seed.minY() + 1;
        float pad = head.minX() - seed.maxX();
        if (span < gap * .49f || span > gap * .72f || seedHeight < gap * 1.2f
                || seedHeight > gap * 3.3f || pad < gap * .10f || pad > gap * .48f
                || head.centerY() < seed.minY() + gap * .85f || head.centerY() > seed.maxY() + gap * .12f)
            return false;
        for (Component peer : heads)
            if (peer != head && peer.minX() <= head.minX() + gap * .35f
                    && peer.maxX() >= seed.minX() - gap * .1f
                    && Math.abs(peer.centerY() - head.centerY()) <= gap * .42f) return false;
        int flank = Math.max(2, Math.round(gap * .19f));
        int y = Math.round(head.centerY());
        int reach = Math.round(gap * 1.48f);
        if (y - reach < 0 || y + reach >= height
                || seed.minX() - flank * 2 < 0 || seed.maxX() + flank >= width) return false;
        for (int left = seed.minX(); left <= seed.minX() + flank - 1; left++)
            for (int right = seed.maxX() - flank + 1; right <= seed.maxX(); right++) {
                if (right - left < gap * .35f) continue;
                int center = (left + right) / 2;
                if (accidentalWing(gray, raw, width, left, center, right,
                                y - Math.round(gap * 1.42f), y - Math.round(gap * .84f))
                        && accidentalWing(gray, raw, width, right, center, -1,
                                y + Math.round(gap * .64f), y + Math.round(gap * 1.10f))
                        && distinctNaturalBar(gray, raw, width, left, right, flank,
                                y - Math.round(gap * .74f), y - Math.round(gap * .30f))
                        && distinctNaturalBar(gray, raw, width, left, right, flank,
                                y + Math.round(gap * .06f), y + Math.round(gap * .55f))
                        && openNaturalCounter(gray, raw, width, left, right,
                                y - Math.round(gap * .23f), y + Math.round(gap * .02f))) return true;
            }
        return false;
    }

    private static boolean accidentalWing(byte[] gray, byte[] raw, int width,
            int spine, int center, int absentSpine, int top, int bottom) {
        int rows = 0;
        for (int y = top; y <= bottom; y++) {
            int at = y * width;
            int prepared = gray[at + spine] & 255, original = raw[at + spine] & 255;
            if (prepared < 174 && original < 174
                    && (gray[at + center] & 255) - prepared >= 34
                    && (raw[at + center] & 255) - original >= 16
                    && (absentSpine < 0 || (gray[at + absentSpine] & 255) - prepared >= 32
                            && (raw[at + absentSpine] & 255) - original >= 14)) rows++;
        }
        return rows >= Math.max(4, (bottom - top + 1) * .62f);
    }

    /** Staff rules can cross both bars, but only the accidental darkens their shared center. */
    private static boolean distinctNaturalBar(byte[] gray, byte[] raw, int width,
            int left, int right, int flank, int top, int bottom) {
        int run = 0;
        for (int y = top; y <= bottom; y++) {
            int row = y * width;
            int preparedInk = inkMean(gray, row, left + 2, right - 2);
            int originalInk = inkMean(raw, row, left + 2, right - 2);
            int preparedMargin = Math.min(inkMean(gray, row, left - 2 * flank, left - flank),
                    inkMean(gray, row, right + 1, right + flank));
            int originalMargin = Math.min(inkMean(raw, row, left - 2 * flank, left - flank),
                    inkMean(raw, row, right + 1, right + flank));
            if (preparedInk < 165 && originalInk < 155
                    && preparedMargin - preparedInk >= 36 && originalMargin - originalInk >= 24) {
                if (++run == 2) return true;
            } else run = 0;
        }
        return false;
    }

    private static boolean openNaturalCounter(byte[] gray, byte[] raw, int width,
            int left, int right, int top, int bottom) {
        int openRows = 0;
        for (int y = top; y <= bottom; y++) {
            int at = y * width;
            if (inkMean(gray, at, left + 2, right - 2) >= 210
                    && inkMean(raw, at, left + 2, right - 2) >= 165) openRows++;
        }
        return openRows >= Math.max(2, (bottom - top + 1) * .65f);
    }

    private static int inkMean(byte[] ink, int row, int left, int right) {
        int sum = 0;
        for (int x = left; x <= right; x++) sum += ink[row + x] & 255;
        return sum / (right - left + 1);
    }

    /** A staff cut can leave the upper half of a natural shaped like a flat. */
    static Component splitNaturalOnContinuedStaff(byte[] gray, byte[] raw, int width, int height,
            Component upper, Component head, List<Component> heads,
            List<AccidentalCandidate> candidates, float gap) {
        if (gray == null || raw == null || raw.length != gray.length || gap < 10 || gap > 25
                || head.minX() - upper.maxX() < .12f * gap || head.minX() - upper.maxX() > .55f * gap
                || upper.maxY() - upper.minY() + 1 < 1.15f * gap
                || upper.maxY() - upper.minY() + 1 > 1.80f * gap
                || upper.area() < .34f * gap * gap) return null;
        Component accepted = null;
        for (var candidate : candidates) {
            Component lower = candidate.component();
            int separation = lower.minY() - upper.maxY();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || separation < 1 || separation > .36f * gap
                    || Math.abs(lower.minX() - upper.minX()) > .17f * gap
                    || Math.abs(lower.maxX() - upper.maxX()) > .15f * gap
                    || lower.maxY() - lower.minY() + 1 < 1.10f * gap
                    || lower.maxY() - lower.minY() + 1 > 1.80f * gap
                    || lower.area() < .34f * gap * gap) continue;
            int left = Math.min(upper.minX(), lower.minX()), right = Math.max(upper.maxX(), lower.maxX());
            int area = upper.area() + lower.area();
            float centerX = (upper.centerX() * upper.area() + lower.centerX() * lower.area()) / area;
            float centerY = (upper.centerY() * upper.area() + lower.centerY() * lower.area()) / area;
            for (int trim = 0; trim <= Math.round(.17f * gap); trim++) {
                var joined = new Component(area, left, right, upper.minY(), lower.maxY() - trim, centerX, centerY);
                if (!ownedContinuedNatural(gray, raw, width, height, joined, head, heads, gap)) continue;
                if (accepted != null) return null;
                accepted = joined;
                break;
            }
        }
        return accepted;
    }

    /** Retain the actual accidental component inside an optically proved stem union. */
    static Component exactInnerNaturalCore(List<Component> glyphs, Component union, float gap) {
        Component match = null;
        for (var component : glyphs) {
            int span = component.maxX() - component.minX() + 1;
            if (component.minX() != union.minX() || component.minY() != union.minY()
                    || component.maxY() != union.maxY() || span < .72f * gap || span > 1.12f * gap
                    || union.maxX() - component.maxX() < .26f * gap
                    || component.area() < union.area() * .64f) continue;
            if (match != null) return null;
            match = component;
        }
        return match;
    }

    private record NaturalSpine(int x, int top, int bottom) {}

    /** Read staggered spine ends before a fused downstem can make them resemble a sharp. */
    static boolean staffJoinedNatural(
            byte[] gray, byte[] raw, int width, int height, Component glyph, Component head,
            List<Component> heads, float gap) {
        if (raw == null || raw.length != gray.length || gap < 12 || gap > 23
                || glyph.maxX() - glyph.minX() + 1 < 1.35f * gap
                || glyph.maxX() - glyph.minX() + 1 > 1.75f * gap
                || Math.abs(glyph.centerY() - head.centerY()) > .18f * gap
                || glyph.maxX() < head.minX() - .18f * gap || glyph.maxX() > head.minX() + .35f * gap)
            return false;
        if (heads.stream().anyMatch(peer -> peer != head && peer.centerX() >= glyph.minX()
                && peer.centerX() <= head.centerX() + .38f * gap
                && Math.abs(peer.centerY() - glyph.centerY()) <= .48f * gap)) return false;
        return staggeredNaturalSpines(gray, width, height, glyph.minX(), head.centerY(), gap)
                && staggeredNaturalSpines(raw, width, height, glyph.minX(), head.centerY(), gap);
    }

    private static boolean staggeredNaturalSpines(byte[] ink, int width, int height, int start,
            float headY, float gap) {
        int y = Math.round(headY), radius = Math.round(1.85f * gap);
        if (start < 0 || start + Math.round(1.05f * gap) >= width
                || y - radius < 0 || y + radius >= height) return false;
        int witnesses = 0;
        for (int x = start; x <= start + Math.round(.30f * gap); x++) {
            var left = naturalSpine(ink, width, x, y, radius);
            if (left.bottom() - left.top() < 2.25f * gap) continue;
            for (int xx = start + Math.round(.60f * gap); xx <= start + Math.round(1.02f * gap); xx++) {
                var right = naturalSpine(ink, width, xx, y, radius);
                if (right.bottom() - right.top() < 2.20f * gap
                        || xx - x < .48f * gap || xx - x > .89f * gap
                        || right.top() - left.top() < .52f * gap || right.top() - left.top() > .97f * gap
                        || right.bottom() - left.bottom() < .46f * gap
                        || right.bottom() - left.bottom() > .86f * gap) continue;
                if (twoNaturalConnectors(ink, width, left, right, gap)) {
                    if (++witnesses >= 3) return true;
                    break;
                }
            }
        }
        return false;
    }

    private static NaturalSpine naturalSpine(byte[] ink, int width, int x, int y, int radius) {
        if ((ink[y * width + x] & 255) >= 155) return new NaturalSpine(x, y, y);
        int top = y, bottom = y;
        while (top > y - radius && (ink[(top - 1) * width + x] & 255) < 155) top--;
        while (bottom < y + radius && (ink[(bottom + 1) * width + x] & 255) < 155) bottom++;
        return new NaturalSpine(x, top, bottom);
    }

    private static boolean twoNaturalConnectors(byte[] ink, int width,
            NaturalSpine left, NaturalSpine right, float gap) {
        int center = (left.x() + right.x()) / 2;
        for (int x = center - 1; x <= center + 1; x++) {
            int runs = 0, inkLength = 0, firstEnd = 0;
            for (int y = right.top(); y <= left.bottom() + 1; y++) {
                if (y <= left.bottom() && (ink[y * width + x] & 255) < 155) {
                    inkLength++;
                } else if (inkLength != 0) {
                    if (inkLength < .22f * gap || inkLength > .78f * gap) return false;
                    if (runs == 1 && y - inkLength - firstEnd < .35f * gap) return false;
                    if (++runs == 1) firstEnd = y - 1;
                    inkLength = 0;
                }
            }
            if (runs != 2) return false;
        }
        return true;
    }

    /** Separate an offset natural from staff rules that continue on both sides of its sign. */
    static boolean naturalBetweenContinuedRules(
            byte[] gray, byte[] raw, int width, int height, Component seed, Component head, float gap) {
        if (gray == null || raw == null || raw.length != gray.length || gap < 10 || gap > 25)
            return false;
        int glyphWidth = seed.maxX() - seed.minX() + 1, glyphHeight = seed.maxY() - seed.minY() + 1;
        float clearance = head.minX() - seed.maxX();
        if (glyphWidth < gap * .72f || glyphWidth > gap * 1.20f
                || glyphHeight < gap * 2.35f || glyphHeight > gap * 3.25f
                || clearance < 0 || clearance > gap * .65f
                || Math.abs(seed.centerY() - head.centerY()) > gap * .35f) return false;
        for (int lowerExtension : new int[] {0, Math.round(gap * .36f)}) {
            if (offsetNaturalBetweenContinuedRules(gray, width, height, seed, head, gap, lowerExtension)
                    && offsetNaturalBetweenContinuedRules(raw, width, height, seed, head, gap, lowerExtension))
                return true;
        }
        return false;
    }

    /** A slur touching the left stem can leave its tip above the labeled natural. */
    static boolean naturalClippedAboveRule(
            byte[] gray, byte[] raw, int width, int height, Component seed, Component head, float gap) {
        int span = seed.maxX() - seed.minX() + 1;
        float above = head.centerY() - seed.minY(), below = seed.maxY() - head.centerY();
        if (!sameRaster(gray, raw) || gap < 10 || gap > 25
                || span < gap * .70f || span > gap * 1.02f
                || above < gap * .74f || above > gap * 1.08f
                || below < gap * 1.22f || below > gap * 1.72f
                || head.minX() - seed.maxX() < gap * .12f || head.minX() - seed.maxX() > gap * .60f)
            return false;
        int top = seed.minY() - Math.round(gap * .40f);
        if (top < 0) return false;
        var expanded = new Component(seed.area(), seed.minX(), seed.maxX(), top, seed.maxY(),
                seed.centerX(), seed.centerY());
        return offsetNaturalBetweenContinuedRules(gray, width, height, expanded, head, gap, 0)
                && offsetNaturalBetweenContinuedRules(raw, width, height, expanded, head, gap, 0);
    }

    static boolean offsetNaturalBetweenContinuedRules(
            byte[] gray, int width, int height, Component seed, Component head, float gap, int lowerExtension) {
        int reach = Math.round(gap * .75f);
        if (seed.minX() < reach || seed.maxX() + reach >= width) return false;
        int w = seed.maxX() - seed.minX() + 1;
        // A labeled sign can end on the lower rule while its right spine continues below it.
        int bottom = Math.min(height - 1, seed.maxY() + lowerExtension);
        int h = bottom - seed.minY() + 1;
        byte[] isolated = new byte[w * h];
        int separatedRules = 0;
        boolean continuing = false;
        int area = 0, minX = w, maxX = -1, minY = h, maxY = -1;
        int[] columnInk = new int[w];
        for (int row = 0; row < h; row++) {
            int y = seed.minY() + row;
            int leftInk = 0, rightInk = 0;
            for (int n = 1; n <= reach; n++) {
                if ((gray[y * width + seed.minX() - n] & 255) < 155) leftInk++;
                if ((gray[y * width + seed.maxX() + n] & 255) < 155) rightInk++;
            }
            boolean rule = leftInk >= reach * .82f && rightInk >= reach * .82f;
            if (rule && !continuing) separatedRules++;
            continuing = rule;
            if (rule) continue;
            for (int col = 0; col < w; col++) {
                if ((gray[y * width + seed.minX() + col] & 255) >= 155) continue;
                isolated[row * w + col] = OmrMeasurePostProcessor.SYMBOL;
                area++;
                columnInk[col]++;
                minX = Math.min(minX, col);
                maxX = Math.max(maxX, col);
                minY = Math.min(minY, row);
                maxY = Math.max(maxY, row);
            }
        }
        if (separatedRules < 2 || area == 0) return false;
        // One pale edge column can include a few short staff/spine antialias fragments.
        for (int fringe : new int[] {-1, minX, maxX}) {
            if (fringe >= 0 && columnInk[fringe] > gap * .55f) continue;
            int left = minX + (fringe == minX ? 1 : 0), right = maxX - (fringe == maxX ? 1 : 0);
            int size = area - (fringe < 0 ? 0 : columnInk[fringe]);
            if (right < left) continue;
            var glyph = new Component(size, left, right, minY, maxY, 0, 0);
            float pitch = AccidentalPitchCenters.naturalGlyphPitchCore(isolated, w, h,
                    new AccidentalCandidate(glyph, OmrMeasurePostProcessor.SYMBOL), gap, true);
            if (Float.isFinite(pitch) && Math.abs(seed.minY() + pitch - head.centerY()) <= gap * .34f)
                return true;
        }
        return false;
    }

    /**
     * A natural can absorb a staff island and the edge of the next head. The resulting wider
     * candidate resembles a sharp and sits closer to the head than the intact sign.
     */
    static boolean joinsNaturalToHeadAndStaff(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            Component head,
            float gap,
            Component joined,
            List<Object> parents) {
        if (gray == null
                || parents == null
                || parents.size() < 3
                || joined.maxX() < head.minX()
                || joined.maxX() > head.minX() + gap * .25f) return false;
        AccidentalCandidate natural = null;
        for (var candidate : candidates) {
            var glyph = candidate.component();
            float clearance = head.minX() - glyph.maxX();
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || glyph.minX() != joined.minX()
                    || glyph.minY() != joined.minY()
                    || glyph.maxY() != joined.maxY()
                    || clearance <= 0
                    || clearance > gap * .65f
                    || Math.abs(glyph.centerY() - head.centerY()) > gap * .35f
                    || parents.stream().noneMatch(parent -> parent == glyph)
                    || !AccidentalPitchCenters.isNaturalGlyph(labels, width, height, candidate, gap)
                    || !naturalInOriginalInk(labels, gray, width, candidate, gap)) continue;
            if (natural != null) return false;
            natural = candidate;
        }
        if (natural == null) return false;

        boolean foundHead = false, foundStaff = false;
        for (Object parent : parents) {
            var piece = (Component) parent;
            if (piece == natural.component()) continue;
            if (piece.area() * 8 > natural.component().area()
                    || piece.maxX() - piece.minX() + 1 > gap * .45f
                    || piece.maxY() - piece.minY() + 1 > gap * .26f) return false;
            if (noteheadTouchesFragment(labels, gray, width, piece, head, gap)) {
                foundHead = true;
            } else if (staffOwnsAccidentalFragment(labels, gray, width, piece, joined, gap)) {
                foundStaff = true;
            } else {
                return false;
            }
        }
        return foundHead && foundStaff;
    }

    static boolean naturalInOriginalInk(
            byte[] labels, byte[] gray, int width, AccidentalCandidate source, float gap) {
        Component glyph = source.component();
        int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
        if (w > gap * 1.8f || h > gap * 3.7f) return false;
        byte[] ink = new byte[w * h];
        int count = 0;
        for (int y = 0; y < h; y++) {
            int row = (glyph.minY() + y) * width + glyph.minX();
            for (int x = 0; x < w; x++) {
                if (labels[row + x] == source.label() && (gray[row + x] & 255) < 225) {
                    ink[y * w + x] = source.label();
                    count++;
                }
            }
        }
        var local = new Component(
                count, 0, w - 1, 0, h - 1, glyph.centerX() - glyph.minX(), glyph.centerY() - glyph.minY());
        return count * 5 >= glyph.area() * 4
                && AccidentalPitchCenters.isNaturalGlyphCore(ink, w, h, new AccidentalCandidate(local, source.label()), gap);
    }

    private static boolean noteheadTouchesFragment(
            byte[] labels, byte[] gray, int width, Component piece, Component head, float gap) {
        int reach = Math.max(1, Math.round(gap * .20f));
        if (piece.minX() >= head.minX()
                || piece.maxX() < head.minX() - reach
                || Math.abs(piece.centerY() - head.centerY()) > gap * .35f) return false;
        int joinedRows = 0;
        for (int y = Math.max(piece.minY(), head.minY()); y <= Math.min(piece.maxY(), head.maxY()); y++) {
            int row = y * width;
            for (int x = Math.max(piece.minX(), piece.maxX() - 1); x <= piece.maxX(); x++) {
                if (labels[row + x] != OmrMeasurePostProcessor.SYMBOL
                        || (gray[row + x] & 255) >= 225) continue;
                for (int right = x + 1; right <= Math.min(head.maxX(), piece.maxX() + reach); right++) {
                    if ((gray[row + right] & 255) >= 225) break;
                    if (right >= head.minX()
                            && labels[row + right] == OmrMeasurePostProcessor.NOTEHEAD) {
                        joinedRows++;
                        break;
                    }
                }
                break;
            }
        }
        return joinedRows >= 2;
    }

    static boolean staffOwnsAccidentalFragment(
            byte[] labels, byte[] gray, int width, Component piece, Component joined, float gap) {
        int radius = Math.round(gap);
        int left = Math.max(0, joined.minX() - radius), right = Math.min(width - 1, joined.maxX() + radius);
        if (joined.minX() - left < radius || right - joined.maxX() < radius) return false;
        for (int y = piece.minY(); y <= piece.maxY(); y++) {
            int dark = 0, leftStaff = 0, rightStaff = 0;
            for (int x = left; x <= right; x++) {
                int pixel = y * width + x;
                if ((gray[pixel] & 255) >= 225) continue;
                dark++;
                if (labels[pixel] != OmrMeasurePostProcessor.STAFF) continue;
                if (x < joined.minX()) leftStaff++;
                if (x > joined.maxX()) rightStaff++;
            }
            if (dark * 10 >= (right - left + 1) * 9
                    && leftStaff * 2 >= radius
                    && rightStaff * 2 >= radius) return true;
        }
        return false;
    }

    static int displacedPitchStep(
            byte[] gray, int width, int height, Component part, float localBottom, float localGap,
            Staff staff, boolean partUnpitched, List<Component> seconds) {
        int partStep =
                PrintedPitchSteps.printedPitchStep(gray, width, height, part, localBottom, localGap);
        // A displaced pair separated by one space step cannot span a third.
        if (staff.clipped != null && !partUnpitched && seconds.size() == 2 && partStep >= 12) {
            var lower = seconds.get(0) == part ? seconds.get(1) : seconds.get(0);
            float dy = lower.centerY() - part.centerY();
            float dx = Math.abs(lower.centerX() - part.centerX());
            if (dy >= .35f * localGap && dy <= .72f * localGap
                    && dx > .78f * localGap && dx < 1.4f * localGap
                    && PrintedPitchSteps.printedPitchStep(gray, width, height, lower, localBottom, localGap) == partStep - 2)
                partStep--;
        }
        return partStep;
    }

    // A clipped part of a sharp can mimic a flat. Verify the assembled
    // crossbar pitch against a constituent's own source and prepared crops.
    static boolean assembledSharp(
            byte[] labels, byte[] gray, byte[] source, int width, int height, float gap,
            Component head, Component owner, AccidentalCandidate sign, AccidentalCandidate clipped,
            Map<Object, List<Object>> fragments) {
        if (sign.label() != 0 || fragments == null || !sameRaster(gray, source) || gray == source
                || gap < 9 || gap > 30) return false;
        Component c = sign.component();
        var parts = fragments.get(c);
        if (parts == null || parts.size() < 2 || parts.size() > 16
                || c.maxY() - c.minY() + 1 < gap * 2.55f || c.maxY() - c.minY() + 1 > gap * 3.55f
                || c.maxX() - c.minX() + 1 < gap * .80f || c.maxX() - c.minX() + 1 > gap * 1.50f
                || c.maxX() >= head.minX() || head.minX() - c.maxX() > gap * 2.75f
                || Math.abs(c.centerY() - owner.centerY()) > gap * .32f) return false;
        if (clipped != null) {
            var pieces = fragments.get(clipped.component());
            if (clipped.label() != OmrMeasurePostProcessor.SYMBOL
                    || clipped.component().minX() != c.minX() || clipped.component().maxX() != c.maxX()
                    || clipped.component().minY() - c.minY() < gap * .25f
                    || c.maxY() - clipped.component().maxY() < gap * .25f
                    || pieces == null || pieces.isEmpty() || !parts.containsAll(pieces)) return false;
        }
        float center = AccidentalPitchCenters.sharpPitchCenter(labels, width, height, sign, gap);
        if (!Float.isFinite(center) || Math.abs(center - owner.centerY()) > .22f * gap) return false;
        for (var piece : parts) {
            Component p = (Component) piece;
            if (p.area() < gap * gap * .30f || p.maxX() - p.minX() + 1 < .65f * gap) continue;
            var seed = new AccidentalCandidate(p, (byte) 0);
            float a = AccidentalPitchCenters.displacedAccidentalPitch(gray, width, height, seed, head, gap, ScoreNoteEvent.ACCIDENTAL_SHARP);
            if (!Float.isFinite(a) || Math.abs(a - owner.centerY()) > .20f * gap) continue;
            float b = AccidentalPitchCenters.displacedAccidentalPitch(source, width, height, seed, head, gap, ScoreNoteEvent.ACCIDENTAL_SHARP);
            if (Math.abs(a - b) <= .10f * gap && Math.abs(b - owner.centerY()) <= .20f * gap) return true;
        }
        return false;
    }

    record MixedOctaveSign(int accidental, Component glyph) {}
}
