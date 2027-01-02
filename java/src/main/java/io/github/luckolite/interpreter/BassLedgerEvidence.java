// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BassDyadRecovery.bassShaftContrast;
import static io.github.luckolite.interpreter.CurvedFlagEvidence.hasCurvedFlag;
import static io.github.luckolite.interpreter.FilledHeadContours.printedFilledOval;
import static io.github.luckolite.interpreter.PairedPulseEvidence.diagonalBowl;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.RegionalPitchFrames.localStaffPitch;
import static io.github.luckolite.interpreter.RemoteLedgerEvidence.ledgerLineWithSingleWing;
import static io.github.luckolite.interpreter.RemoteLedgerEvidence.shaftPaperContrast;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BassLedgerEvidence {
    private BassLedgerEvidence() {}

    /** Two compact quarter rests can leave false notehead islands in their upper hooks. */
    static List<ScoreRestEvent> recoverOpposedHookQuarterRests(
            List<ScoreRestEvent> rests, List<DetectedNote> suspects, CompactRestArbitration ownership,
            List<DetectedNote> joined, List<ScoreNoteEvent> notes, List<Component> heads,
            List<MeasureRegion> measures, byte[] labels, byte[] ready, byte[] raw, int width, int height) {
        if (ready == raw || !sameRaster(ready, raw) || rests.isEmpty()) return rests;
        var recovered = new ArrayList<ScoreRestEvent>();
        var corrected = new HashMap<ScoreRestEvent, ScoreRestEvent>();
        var removed = new ArrayList<DetectedNote>();
        for (var suspect : suspects) {
            var note = suspect.event();
            var head = suspect.head();
            float gap = suspect.staffGap();
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.staffCount() != 2 || note.staffIndex() != 1
                    || note.stemDirection() != 0 || note.tiedFromPrevious() || note.crossStaffBeam()
                    || (note.articulations() & NoteOrnament.GRACE) != 0 || !joined.contains(suspect)
                    || removed.contains(suspect) || !ownership.mayRemove(head)
                    || gap < 12 || gap > 27 || head.maxX() - head.minX() + 1 > gap * .75f
                    || head.maxY() - head.minY() + 1 > gap * .72f
                    || attachedRawStem(ready, width, height, head, gap) != null
                    || attachedRawStem(raw, width, height, head, gap) != null) continue;
            int firstX = Math.round(head.centerX()), y = Math.round(head.centerY());
            var measure = measures.get(note.measureIndex());
            float left = measure.left() * width, measureWidth = (measure.right() - measure.left()) * width;
            for (var rest : rests) {
                if (rest.measureIndex() != note.measureIndex() || rest.staffIndex() != note.staffIndex()
                        || rest.staffCount() != note.staffCount() || rest.durationBeats() >= 1
                        || Math.abs(rest.pageY() * height - y) > gap * 1.2f) continue;
                float restX = left + measureWidth * rest.positionInMeasure();
                if (restX - firstX < gap * 3f || restX - firstX > gap * 12f
                        || !opposedHookRestInk(labels, ready, raw, width, height, firstX, y, gap)) continue;
                int from = Math.round(restX + gap * 3f);
                int to = Math.round(Math.min(measure.right() * width - gap, restX + gap * 8.5f));
                int secondX = -1, secondY = -1;
                boolean unique = true;
                for (int x = from; x <= to && unique; x += 2) {
                    for (int yy = y - 2; yy <= y + 2; yy += 2) {
                        if (!opposedHookRestInk(labels, ready, raw, width, height, x, yy, gap)) continue;
                        if (secondX < 0) {
                            secondX = x;
                            secondY = yy;
                        } else if (x - secondX > gap * .50f) unique = false;
                    }
                }
                if (!unique || secondX < 0) continue;
                boolean linked = false;
                for (var neighbor : joined) {
                    var event = neighbor.event();
                    if (event.measureIndex() == note.measureIndex() && event.staffIndex() == note.staffIndex()
                            && event.beamCount() > 0 && neighbor.head().centerX() > restX + gap * .5f
                            && neighbor.head().centerX() < secondX - gap * .65f) linked = true;
                }
                if (!linked) continue;
                removed.add(suspect);
                for (var neighbor : joined) {
                    var event = neighbor.event();
                    if (event.measureIndex() != note.measureIndex() || event.staffIndex() != note.staffIndex()
                            || Math.abs(neighbor.head().centerX() - secondX) > gap * .6f
                            || Math.abs(neighbor.head().centerY() - secondY) > gap * .45f
                            || neighbor.head().maxX() - neighbor.head().minX() + 1 > gap * .75f
                            || neighbor.head().maxY() - neighbor.head().minY() + 1 > gap * .72f
                            || event.stemDirection() != 0 || !ownership.mayRemove(neighbor.head())
                            || attachedRawStem(ready, width, height, neighbor.head(), gap * .75f) != null
                            || attachedRawStem(raw, width, height, neighbor.head(), gap * .75f) != null) continue;
                    removed.add(neighbor);
                }
                recovered.add(new ScoreRestEvent(note.measureIndex(), (firstX - left) / measureWidth,
                        (y + gap * .46f) / height, gap * 1.65f / height, note.staffIndex(), note.staffCount(), 1));
                recovered.add(new ScoreRestEvent(note.measureIndex(), (secondX - left) / measureWidth,
                        (secondY + gap * .46f) / height, gap * 1.65f / height, note.staffIndex(), note.staffCount(), 1));
                var middle = RawBeamedTwoBulbRests.compactTwoBulbRest(labels, ready, raw, width, height,
                        Math.round(restX - gap * 1.05f), Math.round(restX + gap * 1.12f),
                        rest.pageY() * height, gap);
                if (middle != null && rest.durationBeats() == .5
                        && rest.kind() == ScoreRestEvent.Kind.LITERAL)
                    corrected.put(rest, new ScoreRestEvent(rest.measureIndex(),
                            rest.positionInMeasure(), rest.pageY(), rest.pageHeight(),
                            rest.staffIndex(), rest.staffCount(), .25));
                float firstAttack = firstX;
                for (var peer : joined) {
                    if (peer.event().measureIndex() == note.measureIndex()
                            && peer.event().staffIndex() == note.staffIndex()
                            && peer.head().centerX() < firstAttack)
                        firstAttack = peer.head().centerX();
                }
                int start = Math.round(left + gap * .13f), end = Math.round(firstAttack - gap * .59f);
                var opening = RawBeamedTwoBulbRests.compactTwoBulbRest(labels, ready, raw, width, height,
                        start, end, rest.pageY() * height, gap);
                if (opening != null) {
                    float center = (opening.upper().x() + opening.lower().x()) * .5f;
                    recovered.add(new ScoreRestEvent(note.measureIndex(), (center - left) / measureWidth,
                            (opening.top() + opening.bottom()) * .5f / height,
                            (opening.bottom() - opening.top() + 1) / (float) height,
                            note.staffIndex(), note.staffCount(), .25));
                }
                break;
            }
        }
        return mergeQuarterTurns(joined, notes, heads, rests, recovered, corrected, removed);
    }

    static List<ScoreRestEvent> remainingQuarterTurns(List<DetectedNote> joined,
            List<ScoreNoteEvent> notes, List<Component> heads, List<ScoreRestEvent> rests,
            CompactRestArbitration ownership, byte[] ready, byte[] raw, int width, int height) {
        if (ready == raw || !sameRaster(ready, raw) || rests.isEmpty()) return rests;
        var recovered = new ArrayList<ScoreRestEvent>();
        var corrected = new HashMap<ScoreRestEvent, ScoreRestEvent>();
        var removed = new ArrayList<DetectedNote>();
        CrossedChordRecovery.openingQuarterTurns(joined, ownership, rests, recovered, corrected, removed, ready, raw, width, height);
        return mergeQuarterTurns(joined, notes, heads, rests, recovered, corrected, removed);
    }

    private static List<ScoreRestEvent> mergeQuarterTurns(List<DetectedNote> joined,
            List<ScoreNoteEvent> notes, List<Component> heads, List<ScoreRestEvent> rests,
            List<ScoreRestEvent> recovered, Map<ScoreRestEvent, ScoreRestEvent> corrected, List<DetectedNote> removed) {
        if (recovered.isEmpty()) return rests;
        joined.removeAll(removed);
        for (var rejected : removed) {
            notes.remove(rejected.event());
            heads.remove(rejected.head());
        }
        var merged = new ArrayList<>(rests);
        merged.replaceAll(rest -> corrected.getOrDefault(rest, rest));
        for (var rest : recovered) {
            if (merged.stream().noneMatch(old -> old.measureIndex() == rest.measureIndex()
                    && old.staffIndex() == rest.staffIndex() && old.staffCount() == rest.staffCount()
                    && Math.abs(old.positionInMeasure() - rest.positionInMeasure()) <= .025f))
                merged.add(rest);
        }
        return merged;
    }

    private static boolean opposedHookRestInk(byte[] labels, byte[] ready, byte[] raw,
            int width, int height, int x, int y, float gap) {
        int left = x - Math.round(gap * .82f), right = x + Math.round(gap * .38f);
        int top = y - Math.round(gap * .34f), upper = y + Math.round(gap * .18f);
        int bridge = y + Math.round(gap * .27f), lower = y + Math.round(gap * .80f);
        int bottom = y + Math.round(gap * 1.24f);
        if (left < 0 || right >= width || top < 0 || bottom >= height
                || labels[y * width + x] != OmrMeasurePostProcessor.NOTEHEAD) return false;
        int stemMask = 0;
        for (int yy = lower; yy <= bottom; yy++)
            for (int xx = left; xx <= right; xx++)
                if (labels[yy * width + xx] == OmrMeasurePostProcessor.STEM_OR_REST) stemMask++;
        return stemMask >= gap * gap * .15f
                && opposedHookRestContours(ready, width, left, right, top, upper, bridge, lower, bottom, x, gap, 135, .70f)
                && opposedHookRestContours(raw, width, left, right, top, upper, bridge, lower, bottom, x, gap, 145, .54f);
    }

    private static boolean opposedHookRestContours(byte[] ink, int width, int left, int right,
            int top, int upper, int bridge, int lower, int bottom, int x, float gap,
            int threshold, float bridgeCoverage) {
        int upperInk = 0, lowerInk = 0, upperMoment = 0, lowerMoment = 0, connectedRows = 0;
        int spineLeft = x - Math.round(gap * .62f), spineRight = x - Math.round(gap * .12f);
        for (int yy = top; yy <= upper; yy++) {
            for (int xx = left; xx <= right; xx++) {
                if ((ink[yy * width + xx] & 255) >= threshold) continue;
                upperInk++;
                upperMoment += xx - x;
            }
        }
        for (int yy = bridge; yy < lower; yy++) {
            for (int xx = spineLeft; xx <= spineRight; xx++) {
                if ((ink[yy * width + xx] & 255) >= threshold) continue;
                connectedRows++;
                break;
            }
        }
        for (int yy = lower; yy <= bottom; yy++) {
            for (int xx = left; xx <= right; xx++) {
                if ((ink[yy * width + xx] & 255) >= threshold) continue;
                lowerInk++;
                lowerMoment += xx - x;
            }
        }
        if (upperInk < gap * gap * .14f || lowerInk < gap * gap * .13f
                || lowerInk < upperInk * .48f || lowerInk > upperInk * 1.2f
                || connectedRows < (lower - bridge) * bridgeCoverage) return false;
        float a = upperMoment / (float) upperInk, b = lowerMoment / (float) lowerInk;
        return a >= -gap * .21f && a <= gap * .19f
                && b <= -gap * .29f && a - b >= gap * .18f;
    }

    static boolean pairedUpstem(int[] stem, int[] source, Component head, float gap) {
        return pairedUpstem(stem, source, head, gap, 3.25f);
    }

    static boolean pairedUpstem(int[] stem, int[] source, Component head, float gap, float maxLength) {
        return stem != null && source != null && stem[2] == -1 && source[2] == -1
                && Math.abs(stem[0] - source[0]) <= gap * .16f && Math.abs(stem[1] - source[1]) <= gap * .21f
                && Math.abs(stem[0] - head.maxX()) <= gap * .26f
                && head.centerY() - stem[1] >= gap * 2.15f && head.centerY() - stem[1] <= gap * maxLength;
    }

    static boolean hollowBelowBassRule(
            byte[] gray, byte[] raw, int width, int height, Component head, float[] frame) {
        float gap = frame[1];
        if (gray == raw || !sameRaster(gray, raw) || gap < 8 || gap > 48) return false;
        var prepared = PrintedDirectionStaff.printedRules(gray, width, height, head.centerX(), frame[0], gap);
        var original = PrintedDirectionStaff.printedRules(raw, width, height, head.centerX(), frame[0], gap);
        if (prepared == null || original == null
                || Math.abs(prepared[0] - original[0]) > gap * .10f
                || Math.abs(prepared[1] - original[1]) > gap * .10f) return false;
        float a = ShadedHollowPocket.belowRuleCenter(
                gray, width, height, head.centerX(), prepared[0], prepared[1]);
        float b = ShadedHollowPocket.belowRuleCenter(
                raw, width, height, head.centerX(), original[0], original[1]);
        return Math.abs(a - b) <= gap * .13f;
    }

    /** A low phrase arm beside a pale shaft cannot supply the flag at its bare tip. */
    static boolean paleUpstemUnderSlur(
            byte[] labels, byte[] gray, byte[] original, int width, int height,
            Component head, float gap, List<Component> heads) {
        if (!sameRaster(gray, original) || gray == original
                || !LedgerSpaceOwnership.hasAttachedStem(labels, width, height, head, gap)
                || !printedFilledOval(gray, width, head, gap)
                || !printedFilledOval(original, width, head, gap)) return false;
        int slack = Math.max(1, Math.round(gap * .16f));
        int[] prepared = attachedRawStem(gray, width, height, head, gap, slack, 245);
        int[] source = attachedRawStem(original, width, height, head, gap, slack, 225);
        if (!pairedUpstem(prepared, source, head, gap)
                || !PlainQuarterShaftInk.slurBelowTip(labels, gray, width, height,
                        prepared[0], prepared[1], head.centerY(), gap)
                || !PlainQuarterShaftInk.slurBelowTip(labels, original, width, height,
                        source[0], source[1], head.centerY(), gap)
                || hasCurvedFlag(labels, gray, width, height, head, gap, prepared[0], prepared[1], true)
                || hasCurvedFlag(labels, original, width, height, head, gap, source[0], source[1], true))
            return false;
        for (Component next : heads) {
            float right = (next.centerX() - head.centerX()) / gap;
            float above = (head.centerY() - next.centerY()) / gap;
            if (right >= 1.15f && right <= 2.25f && above >= 1.25f && above <= 2.15f
                    && HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, next, gap)
                    && HollowHeadEvidence.hasOpenCenter(labels, original, width, height, next, gap)) return true;
        }
        return false;
    }

    /** The thread of a slur can cross an upstem below the tip without supplying a beam or flag. */
    static boolean slurCrossesBareUpstem(byte[] gray, byte[] raw, int width, int height,
            Component head, float gap, List<Component> heads) {
        if (!sameRaster(gray, raw) || !printedFilledOval(gray, width, head, gap)
                || !printedFilledOval(raw, width, head, gap)) return false;
        boolean adjacentHollow = false;
        for (Component previous : heads) {
            float distance = head.centerX() - previous.centerX();
            if (distance < gap * .70f || distance > gap * 1.45f
                    || Math.abs(previous.centerY() - head.centerY()) > gap * .23f) continue;
            if (PrintedCadenceDurations.hollowPocket(raw, width, height, previous.centerX(), previous.centerY(), gap)) {
                adjacentHollow = true;
                break;
            }
        }
        if (!adjacentHollow) return false;
        int blank = Math.max(2, Math.round(gap * .16f));
        int[] stem = attachedRawStem(gray, width, height, head, gap, blank, 205);
        int[] source = attachedRawStem(raw, width, height, head, gap, blank, 205);
        if (!pairedUpstem(stem, source, head, gap)
                || stem[0] < gap * 2 || stem[0] >= width - gap * 2
                || stem[1] < gap * 2 || stem[1] >= height - gap * 2) return false;

        for (int y = stem[1] + Math.round(gap * .47f); y <= stem[1] + Math.round(gap * .97f); y++)
            if (risingSlurCrossing(gray, width, stem[0], stem[1], y, gap, 170, 17)
                    && risingSlurCrossing(raw, width, stem[0], stem[1], y, gap, 164, 9)) return true;
        return false;
    }

    static boolean risingSlurCrossing(byte[] gray, int width, int x, int tip, int crossing,
            float gap, int tone, int contrast) {
        int margin = Math.max(3, Math.round(gap * .22f));
        for (int y = tip - 1; y <= tip + 1; y++)
            for (int col = x + margin; col <= x + Math.round(gap * .52f); col++)
                if ((gray[y * width + col] & 255) < tone) return false;
        return slurArm(gray, width, x, crossing, margin, Math.round(gap * .54f), -1, 1.30f, contrast)
                && slurArm(gray, width, x, crossing, margin, Math.round(gap * 1.13f), 1, -.74f, contrast);
    }

    private static boolean slurArm(byte[] gray, int width, int x, int crossing, int start, int end,
            int direction, float slope, int contrast) {
        int hits = 0;
        for (int offset = start; offset <= end; offset++) {
            int col = x + direction * offset, row = crossing + Math.round(offset * slope);
            for (int y = row - 2; y <= row + 2; y++) {
                int at = y * width + col;
                int flank = 5 * width;
                int surrounding = Math.min(gray[at - flank] & 255, gray[at + flank] & 255);
                if (surrounding - (gray[at] & 255) < contrast) continue;
                hits++;
                break;
            }
        }
        return hits >= (end - start + 1) * .77f;
    }

    static Staff firstStaffBelow(List<Staff> staffs, float y) {
        Staff lower = null;
        for (var staff : staffs) {
            if (staff.top > y && (lower == null || staff.top < lower.top)) lower = staff;
        }
        return lower;
    }

    /** Occupied ledgers and the printed tip can own an upstem in the interstaff gap. */
    /** A closing quarter above two bass ledgers can sit nearer an unrelated treble ledger pattern. */
    static HighBassLedger closingUpperLedgerBassQuarter(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff lower, List<MeasureRegion> measures, List<Component> heads) {
        if (gray == raw || lower.top - head.centerY() < lower.gap * 2.1f
                || lower.top - head.centerY() > lower.gap * 2.75f) return null;
        int bar = ScoreGeometry.containingMeasureForStaff(measures, head.centerX() / width, head.centerY() / height, lower, height);
        if (bar < 0) return null;
        float gap = lower.pitchGap, toEnd = measures.get(bar).right() * width - head.centerX();
        if (toEnd < gap * 1.65f || toEnd > gap * 3.65f) return null;
        var ledgers = CrossedChordRecovery.twoUpperLedgerBassSpace(gray, raw, width, height, head, lower);
        if (ledgers == null) return null;

        int blank = Math.max(2, Math.round(gap * .16f));
        int[] stem = attachedRawStem(gray, width, height, head, gap, blank, 205);
        int[] source = attachedRawStem(raw, width, height, head, gap, blank, 205);
        if (!pairedUpstem(stem, source, head, gap)
                || !clearQuarterTip(gray, width, stem[0], stem[1], gap)
                || !clearQuarterTip(raw, width, source[0], source[1], gap)
                || hasCurvedFlag(labels, gray, width, height, head, gap, stem[0], stem[1], true)
                || hasCurvedFlag(labels, raw, width, height, head, gap, source[0], source[1], true))
            return null;

        var upper = heads.stream().filter(peer -> Math.abs(peer.centerX() - head.centerX()) <= gap * .22f
                && head.centerY() - peer.centerY() >= 5 * gap && head.centerY() - peer.centerY() <= 9.5f * gap
                && printedFilledOval(gray, width, peer, gap) && printedFilledOval(raw, width, peer, gap)).toList();
        if (upper.size() != 2) return null;
        float separation = Math.abs(upper.get(0).centerY() - upper.get(1).centerY()) / gap;
        return separation >= 1.8f && separation <= 3.0f ? new HighBassLedger(lower, 13, 1, ledgers) : null;
    }

    /** A close third above the second ledger can split or lose the top of a shared downstem. */
    private static HighBassLedger upperBassChordSpace(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff lower, List<Component> heads, float top, float gap) {
        Component middle = null, bottom = null;
        for (var peer : heads) {
            if (Math.abs(peer.centerX() - head.centerX()) > gap * .22f) continue;
            if (Math.abs(peer.centerY() - head.centerY() - gap) < gap * .18f) {
                if (middle != null) return null;
                middle = peer;
            } else if (Math.abs(peer.centerY() - top) < gap * .24f) {
                if (bottom != null) return null;
                bottom = peer;
            }
        }
        if (middle == null || bottom == null || Math.abs(middle.minX() - bottom.minX()) > gap * .16f
                || Math.abs(middle.centerX() - bottom.centerX()) > gap * .14f) return null;
        int[] stem = attachedRawStem(gray, width, height, bottom, gap);
        if (stem == null || stem[2] != 1 || Math.abs(stem[0] - bottom.minX()) > gap * .18f
                || Math.abs(stem[1] - bottom.centerY() - 3 * gap) > gap * .35f
                || stem[0] < gap || stem[0] + 2 * gap >= width || stem[1] + gap * .5f >= height
                || head.centerY() < gap || middle.centerX() + gap >= width) return null;
        int x = stem[0], tip = stem[1], flank = Math.round(gap * .34f);
        if (!bassShaftContrast(gray, raw, width, x, Math.round(head.centerY()), Math.round(bottom.centerY() - gap * .53f),
                    flank, false, .68f, gap * .34f)
                || !bassShaftContrast(gray, raw, width, x, Math.round(bottom.centerY() + gap * .55f), tip,
                    flank, true, .84f, gap * .19f)) return null;
        // The staff line may cross the tip. Reject a continuing shaft, beam or flag.
        for (byte[] ink : new byte[][] {gray, raw}) {
            if (!printedFilledOval(ink, width, bottom, gap) || !printedFilledOval(ink, width, middle, gap)
                    || hasCurvedFlag(labels, ink, width, height, bottom, gap, x, tip, false)) return null;
            for (int y = tip + Math.round(gap * .30f); y <= tip + gap * .47f; y++)
                if (BassDyadRecovery.bassShaftContrast(ink, y * width + x, flank, true)) return null;
            if (!printedFilledOval(ink, width, head, gap)) {
                // A faded mask must retain the upper arc and its right shoulder in both images.
                if (head.area() < gap * gap * .12f || head.area() > gap * gap * .42f) return null;
                int cx = Math.round(middle.centerX()), cy = Math.round(head.centerY());
                int crown = (cy - Math.round(gap * .39f)) * width + cx;
                int side = (cy - Math.round(gap * .17f)) * width + cx + Math.round(gap * .4f);
                if ((ink[crown] & 255) + 28 > (ink[crown - flank * width] & 255)
                        || (ink[side] & 255) + 22 > (ink[side + flank] & 255)) return null;
            }
        }
        // Locate ledger wings from the complete middle oval when the top mask is off-center.
        var axis = new Component(head.area(), middle.minX(), middle.maxX(), head.minY(), head.maxY(),
                middle.centerX(), head.centerY());
        var rows = pairedTwoLedgerBassSpace(gray, raw, width, height, axis, top, gap);
        return rows == null ? null : new HighBassLedger(lower, 13, -1, rows);
    }

    static HighBassLedger paleUpstemHighBass(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff lower, List<Component> heads) {
        float coarseDepth = (lower.top - head.centerY()) / lower.gap;
        if (!sameRaster(gray, raw) || gray == raw || coarseDepth < 1.78f || coarseDepth > 5.04f)
            return null;
        var frame = localStaffPitch(labels, gray, width, height, lower, head);
        float gap = frame[1], top = frame[0] - 4 * gap;
        if (gap >= 13 && gap <= 24 && Math.abs((top - head.centerY()) / gap - 2.5f) <= .30f) {
            var chord = upperBassChordSpace(labels, gray, raw, width, height, head, lower, heads, top, gap);
            if (chord != null) return chord;
        }
        if (gap < 13 || gap > 24 || !printedFilledOval(gray, width, head, gap)
                || !printedFilledOval(raw, width, head, gap)) return null;
        float depth = (top - head.centerY()) / gap;
        int count = depth >= 1.90f && depth <= 2.27f ? 2
                : depth >= 2.83f && depth <= 3.68f ? 3
                : depth >= 3.80f && depth <= 4.25f ? 4 : 0;
        if (count == 0) return null;
        float previous = top;
        float[] rows = new float[count];
        for (int i = 0; i < count; i++) {
            float a = ledgerLineWithSingleWing(gray, width, height, head, previous - gap, gap);
            float b = ledgerLineWithSingleWing(raw, width, height, head, previous - gap, gap);
            float row = (a + b) * .5f;
            if (!Float.isFinite(row) || Math.abs(a - b) > gap * .13f
                    || previous - row < gap * .86f || previous - row > gap * (i == 0 ? 1.24f : 1.15f)) return null;
            rows[i] = row;
            previous = row;
        }
        if (count == 3) {
            // The final short rule can pass through the head or support it in the next space.
            float offset = (previous - head.centerY()) / gap;
            int step = Math.abs(offset) <= .16f ? 14 : offset >= .34f && offset <= .65f ? 15 : 0;
            if (step == 0
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap)
                    || !BassVoiceRecovery.pairedFreeBassUpstem(gray, raw, width, height, head.maxX(), head.centerY(), gap)
                    || !isolatedPaleBassUpstem(labels, gray, raw, width, height, head, gap, 2.65f)) return null;
            return new HighBassLedger(lower, step, 1,
                    new NoteArticulationDetector.LedgerRows(rows[2], rows[1], rows[0], Float.NaN));
        }
        if (Math.abs(head.centerY() - previous) > gap * .16f) return null;
        var ledgers = count == 4
                ? new NoteArticulationDetector.LedgerRows(rows[3], rows[2], rows[1], rows[0])
                : new NoteArticulationDetector.LedgerRows(rows[1], rows[0]);
        if (count == 2) {
            if (paleDetachedQuarterBelowTreble(labels, gray, raw, width, height, head, heads, gap))
                return new HighBassLedger(lower, 12, 1, ledgers);
            if ((coarseDepth >= 2.05f && paleBassMiddleUpstem(gray, raw, width, height, head, heads, top, gap))
                    || secondLedgerBassChord(gray, raw, width, height, head, heads, gap))
                return new HighBassLedger(lower, 12, 0, ledgers);
        }
        if (count == 4 && coarseDepth >= 2.05f
                && isolatedPaleBassUpstem(labels, gray, raw, width, height, head, gap, 2.32f))
            return new HighBassLedger(lower, 16, 1, ledgers);
        return null;
    }

    /** A second-ledger chord tone can be closer to the treble staff than its own bass staff. */
    private static boolean secondLedgerBassChord(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float gap) {
        int[] stem = attachedRawStem(gray, width, height, head, gap);
        if (stem == null || stem[2] != 1 || Math.abs(stem[0] - head.minX()) > gap * .23f
                || stem[1] - head.centerY() < gap * 4.75f || stem[1] - head.centerY() > gap * 6.8f
                || stem[0] < gap || stem[0] + gap >= width || stem[1] >= height) return false;
        Component middle = null, bottom = null;
        for (var peer : heads) {
            if (Math.abs(peer.centerX() - head.centerX()) > gap * .20f) continue;
            float separation = (peer.centerY() - head.centerY()) / gap;
            if (separation >= .85f && separation <= 2.15f) {
                if (middle != null) return false;
                middle = peer;
            } else if (separation >= 2.35f && separation <= 3.2f) {
                if (bottom != null) return false;
                bottom = peer;
            }
        }
        if (middle == null || bottom == null || bottom.centerY() - middle.centerY() < gap * .8f
                || stem[1] - bottom.centerY() < gap * 2.1f) return false;
        for (var tone : List.of(head, middle, bottom)) {
            if (Math.abs(stem[0] - tone.minX()) > gap * .23f
                    || !FilledSparseBeamHead.completeInterior(gray, width, height, tone.centerX(), tone.centerY(), gap)
                    || !FilledSparseBeamHead.completeInterior(raw, width, height, tone.centerX(), tone.centerY(), gap))
                return false;
        }
        // Across a close third only the outside (left) flank may be clear of both ovals.
        if (!bassShaftContrast(gray, raw, width, stem[0], Math.round(head.centerY() + gap * .54f),
                Math.round(bottom.centerY() - gap * .54f), Math.round(gap * .32f), false, .67f, gap * .34f))
            return false;
        float first = bottom.centerY() + gap * .58f, last = bottom.centerY() + gap * 1.91f;
        return ShadedLedgerRule.shaftBetween(gray, width, stem[0], first, last, gap, .65f)
                && ShadedLedgerRule.shaftBetween(raw, width, stem[0], first, last, gap, .65f);
    }

    /** Distinguish a pale isolated quarter from the treble beam and slur above its ledger. */
    private static boolean paleDetachedQuarterBelowTreble(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, List<Component> heads, float gap) {
        int blank = Math.round(gap * .18f);
        int[] prepared = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap, blank, 215, 5, null, 1.8f);
        int[] original = StemAttachmentEvidence.attachedRawStem(raw, width, height, head, gap, blank, 195, 5, null, 1.8f);
        int margin = Math.round(gap * .35f);
        if (!FadedBeamEvidence.sameUpstem(prepared, original, gap) || head.centerY() - original[1] > gap * 2.35f
                || prepared[0] < margin || prepared[0] >= width - margin || prepared[1] < margin
                || original[0] < margin || original[0] >= width - margin || original[1] < margin
                || !clearQuarterTip(gray, width, prepared[0], prepared[1], gap)
                || !clearQuarterTip(raw, width, original[0], original[1], gap)
                || hasCurvedFlag(labels, gray, width, height, head, gap, prepared[0], prepared[1], true)
                || hasCurvedFlag(labels, raw, width, height, head, gap, original[0], original[1], true))
            return false;
        int first = Math.max(prepared[1], original[1]) + Math.round(gap * .12f);
        int last = first + Math.round(gap * .68f);
        int flank = Math.round(gap * .29f);
        if (!bassShaftContrast(gray, raw, width, prepared[0], first, last, flank, true, .80f, gap * .14f))
            return false;

        int upperChord = 0;
        for (var other : heads) {
            if (Math.abs(other.centerX() - head.centerX()) > gap * .26f) continue;
            float separation = (head.centerY() - other.centerY()) / gap;
            if (separation >= 6 && separation <= 10
                    && printedFilledOval(gray, width, other, gap) && printedFilledOval(raw, width, other, gap))
                upperChord++;
        }
        return upperChord == 2;
    }

    private static boolean paleBassMiddleUpstem(byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float top, float gap) {
        Component left = null, right = null;
        for (var peer : heads) {
            float dx = (peer.centerX() - head.centerX()) / gap, dy = (peer.centerY() - head.centerY()) / gap;
            if (dx >= -3.25f && dx <= -1.9f && Math.abs(peer.centerY() - top) <= gap * .65f
                    && (left == null || peer.centerX() > left.centerX())) left = peer;
            if (dx >= 1.2f && dx <= 2.25f && dy >= .23f && dy <= .76f
                    && (right == null || peer.centerX() < right.centerX())) right = peer;
        }
        if (left == null || right == null || !printedFilledOval(gray, width, left, gap)
                || !printedFilledOval(raw, width, left, gap) || !printedFilledOval(gray, width, right, gap)
                || !printedFilledOval(raw, width, right, gap)) return false;
        float prepared = paleBassUpstemRail(gray, width, height, left, head, right, gap);
        float source = paleBassUpstemRail(raw, width, height, left, head, right, gap);
        if (!Float.isFinite(prepared) || !Float.isFinite(source) || Math.abs(prepared - source) > gap * .17f)
            return false;
        int first = Math.round(Math.max(prepared, source) + gap * .44f);
        int last = Math.round(head.centerY() - gap * .48f);
        int radius = Math.round(gap * .20f), flank = Math.round(gap * .28f);
        if (last - first < gap * 1.3f) return false;
        for (int x = head.maxX() - radius; x <= head.maxX() + radius; x++)
            if (x - flank >= 0 && x + flank < width
                    && bassShaftContrast(gray, raw, width, x, first, last, flank, true, .71f, gap * .53f))
                return true;
        return false;
    }

    private static float paleBassUpstemRail(byte[] ink, int width, int height,
            Component left, Component center, Component right, float gap) {
        var a = PairedTremoloInk.stem(ink, width, height, left.centerX(), left.centerY(), gap, 1, 165);
        var b = PairedTremoloInk.stem(ink, width, height, right.centerX(), right.centerY(), gap, 1, 165);
        if (a == null || b == null || b.x() <= a.x() || a.x() >= center.maxX() || b.x() <= center.maxX())
            return Float.NaN;
        var l = new PrintedBeamShafts.Shaft(a.x(), a.x(), a.headY(), a.endY(), -1, List.of());
        var r = new PrintedBeamShafts.Shaft(b.x(), b.x(), b.headY(), b.endY(), -1, List.of());
        var rail = WrappedTripletRailInk.bestRibbon(ink, width, height, l, r, gap);
        if (rail.coverage() < .94f || Math.abs(rail.leftY() - a.endY()) > gap * .33f
                || Math.abs(rail.rightY() - b.endY()) > gap * .33f
                || Math.abs(rail.leftY() - rail.rightY()) > gap * .53f) return Float.NaN;
        return rail.leftY() + (rail.rightY() - rail.leftY()) * (center.maxX() - a.x()) / (float) (b.x() - a.x());
    }

    private static boolean isolatedPaleBassUpstem(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, float gap, float maximumLength) {
        int start = Math.round(head.centerY() - gap * .54f), limit = Math.round(head.centerY() - gap * 2.75f);
        int radius = Math.round(gap * .16f), flank = Math.round(gap * .33f);
        if (limit - flank < 0 || start >= height || head.maxX() - radius - flank < 0
                || head.maxX() + radius + flank >= width) return false;
        for (int x = head.maxX() - radius; x <= head.maxX() + radius; x++) {
            int tip = start, hits = 0;
            for (int y = start; y >= limit; y--) {
                int pixel = y * width + x;
                if (shaftPaperContrast(gray, pixel, flank) >= 20 && shaftPaperContrast(raw, pixel, flank) >= 13) {
                    tip = y;
                    hits++;
                } else if (tip - y >= Math.round(gap * .23f)) break;
            }
            float length = (head.centerY() - tip) / gap;
            if (length < 1.84f || length > maximumLength || hits < (start - tip + 1) * .72f) continue;
            if (clearQuarterTip( gray, width, x, tip, gap) && clearQuarterTip(raw, width, x, tip, gap)
                    && !hasCurvedFlag(labels, gray, width, height, head, gap, x, tip, true)
                    && !hasCurvedFlag(labels, raw, width, height, head, gap, x, tip, true)) return true;
        }
        return false;
    }

    static boolean clearQuarterTip(byte[] ink, int width, int x, int y, float gap) {
        int behind = Math.round(gap * .26f), across = Math.round(gap * .31f);
        for (int row = y - behind; row < y - 1; row++) {
            for (int col = x - across; col <= x + across; col++)
                if ((ink[row * width + col] & 255) < 150) return false;
        }
        return true;
    }

    /** A shared downstem can start above the midpoint between staves. Follow it
     * through both short rules to the displaced second on the lower staff. */
    static boolean bassLedgerSecond(byte[] labels,byte[] gray,byte[] raw,int w,int h,
            float centerX,float centerY,float top,float gap) {
        if (gray==raw || !sameRaster(gray,raw) || gap<12 || gap>20 || labels==null
                || labels.length!=gray.length || top-centerY<gap*2.23f || top-centerY>gap*3.06f) return false;
        int x=Math.round(centerX),y=Math.round(centerY);
        if (x<gap*2 || x+gap*2>=w || y<gap || y+gap*5.2f>=h) return false;
        for (int k=0;k<3;k++) {
            int cx=x-(k==2?Math.round(gap*1.25f):0);
            int cy=y+Math.round(gap*(k==0?0:k==1?2.35f:2.90f));
            int r=Math.round(.34f*gap),dark=0;
            for (int j=cy-r;j<=cy+r;j++) for (int i=cx-r;i<=cx+r;i++) {
                int at=j*w+i;
                if (labels[at]==OmrMeasurePostProcessor.NOTEHEAD && (gray[at]&255)<154 && (raw[at]&255)<154) dark++;
            }
            if (dark<.79f*(2*r+1)*(2*r+1)) return false;
        }
        if (!continuousLeftShaft(gray,raw,w,x,y,gap,4.65f)) return false;
        for (float expected:new float[]{.69f,1.67f}) {
            int rows=0;
            for (int j=Math.round(y+(expected-.29f)*gap);j<=y+(expected+.29f)*gap;j++) {
                int right=0,left=0;
                for (int i=Math.round(.5f*gap);i<=gap;i++) {
                    int a=j*w+x-i,b=j*w+x+i;
                    if ((gray[a]&255)<164 && (raw[a]&255)<164) left++;
                    if ((gray[b]&255)<164 && (raw[b]&255)<164) right++;
                }
                if (Math.min(left,right)>.19f*gap) rows++;
            }
            if (rows<2) return false;
        }
        return true;
    }

    private static boolean continuousLeftShaft(byte[] gray,byte[] raw,int w,int x,int y,float gap,float extent) {
        for (int i=x-Math.round(.85f*gap);i<x-.43f*gap;i++) {
            int dark=0;
            for (int j=y;j<y+extent*gap;j++)
                if ((gray[j*w+i]&255)<172 && (raw[j*w+i]&255)<172) dark++;
            if (dark>extent*gap*.9f) return true;
        }
        return false;
    }

    /** Read a stack of open ledger heads as a single chord. Each space between
     * the short rules must retain the diagonal counter of its own printed head. */
    static void restoreLedgerColumns(List<DetectedNote> notes,List<Component> heads,
            List<Staff> staffs,List<MeasureRegion> bars,byte[] labels,byte[] gray,byte[] raw,int w,int h) {
        if (gray==raw || !sameRaster(gray,raw) || notes.size()>6400 || heads.size()>12000) return;
        var lanes=new HashMap<Integer,List<DetectedNote>>();
        for (var d:notes) if (d.event().staffCount()==2)
            lanes.computeIfAbsent(d.event().measureIndex()*2+d.event().staffIndex(),k->new ArrayList<>()).add(d);
        for (var e:lanes.entrySet()) {
            int m=e.getKey()/2;
            if (m<0 || m>=bars.size()) continue;
            var bar=bars.get(m);
            var row=e.getValue();
            if (row.size()>32) continue;
            for (var d:row) {
                float gap=d.staffGap();
                int x=Math.round(d.head().centerX()),y=Math.round(d.head().centerY());
                var n=d.event();
                if (gap<12 || gap>16 || x<gap*2 || x+gap*2>=w || y<gap*6 || y+gap*3>=h) continue;
                if (n.staffIndex()==1 && n.staffStep()==9 && d.head().maxX()-d.head().minX()>gap*2
                        && d.head().maxY()-d.head().minY()>gap*1.45f) {
                    var high=row.stream().filter(t->t.event().staffStep()==13
                            && Math.abs(t.head().centerX()-x-gap*.63f)<gap*.3f
                            && Math.abs(t.head().centerY()-y+gap*2.45f)<gap*.38f).findFirst().orElse(null);
                    if (high==null || row.stream().anyMatch(t->t.event().staffStep()==8 && Math.abs(t.head().centerX()-x)<gap))
                        continue;
                    var staff=StaffHeadAssignment.nearestHeadStaff(staffs,y);
                    if (staff==null || !bassLedgerSecond(labels,gray,raw,w,h,high.head().centerX(),high.head().centerY(),
                            staff.top,staff.pitchGap)) continue;
                    int owner=notes.indexOf(high);
                    if (owner<0) continue;
                    notes.set(owner,new DetectedNote(high.event().withPositionInMeasure(n.positionInMeasure()),
                            high.head(),high.staffGap()));
                    PairedPulseEvidence.addPrintedAttack(notes,m,bar,w,h,8,1,gap,Math.round(x-.63f*gap),Math.round(y+.33f*gap),0,1,-1);
                    var low=notes.get(notes.size()-1);
                    var event=low.event().withPositionInMeasure(n.positionInMeasure());
                    if (n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FLAT
                            && displacedBassFlat(labels,gray,raw,w,h,Math.round(low.head().centerX()),Math.round(low.head().centerY()),gap)) {
                        int index=notes.indexOf(d);
                        if (index>=0) {
                            notes.set(index,new DetectedNote(n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY),d.head(),gap));
                            event=event.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FLAT);
                        }
                    }
                    notes.set(notes.size()-1,new DetectedNote(event,low.head(),low.staffGap()));
                }
                if (n.staffIndex()!=0 || n.staffStep()!=11 || n.unbeamedDurationBeats()!=2
                        || n.positionInMeasure()>.23f || row.size()<2 || row.size()>7) continue;
                var staff=StaffHeadAssignment.nearestHeadStaff(staffs,y);
                if (staff==null || staff.index!=0 || Math.abs(staff.top-y-1.5f*gap)>.35f*gap) continue;
                for (var high:heads) {
                    if (Math.abs(high.centerX()-x)>gap*.2f || Math.abs(y-high.centerY()-gap*3.74f)>.31f*gap
                            || high.area()<gap*gap*.75f || high.area()>gap*gap*1.66f) continue;
                    int cx=Math.round(high.centerX()),cy=Math.round(high.centerY());
                    if (cy<gap || cy+gap*6>=h || cx<gap*2 || cx+gap*2>=w) continue;
                    if (!continuousLeftShaft(gray,raw,w,cx,cy,gap,5.8f)
                            || row.stream().anyMatch(t->t!=d && Math.abs(t.head().centerX()-cx)<.86f*gap)) continue;
                    var rules=new int[5];
                    int count=0;
                    float step=(y-cy)/3.5f;
                    for (int k=0;k<5;k++) {
                        int first=-1,last=-1;
                        for (int j=Math.round(cy+(k-.28f)*step);j<=cy+(k+.28f)*step;j++) {
                            int dark=0;
                            for (int i=cx-Math.round(gap);i<=cx+gap;i++)
                                if ((gray[j*w+i]&255)<157 && (raw[j*w+i]&255)<157) dark++;
                            if (dark<1.67f*gap) continue;
                            if (first<0) first=j;
                            last=j;
                        }
                        if (first<0 || last<=first || last-first>gap*.46f) break;
                        rules[count++]=(first+last)/2;
                    }
                    if (count!=5) continue;
                    int[] centers={cy,(rules[1]+rules[2])/2,(rules[2]+rules[3])/2,y};
                    boolean valid=true;
                    for (int j:centers)
                        if (!diagonalBowl(gray,w,h,cx,j,gap,j!=cy) || !diagonalBowl(raw,w,h,cx,j,gap,j!=cy)) valid=false;
                    if (!valid) continue;
                    resolveHollowOctave(notes,row,staffs,bar,gray,raw,w,h,gap);
                    for (int i=0;i<3;i++)
                        PairedPulseEvidence.addPrintedAttack(notes,m,bar,w,h,i==0?18:17-2*i,0,gap,cx,centers[i],2,0,-1);
                    break;
                }
            }
        }
    }

    private static void resolveHollowOctave(List<DetectedNote> notes,List<DetectedNote> row,
            List<Staff> staffs,MeasureRegion bar,byte[] gray,byte[] raw,int w,int h,float gap) {
        // A second chord sharing the register can have its middle member fused
        // with a staff rule. Check both rims and the single ledger above the top.
        for (var high:row) {
            var n=high.event();
            if (n.staffStep()<11 || n.staffStep()>12 || n.unbeamedDurationBeats()!=2
                    || n.positionInMeasure()<.38f || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            int x=Math.round(high.head().centerX()),y=Math.round(high.head().centerY());
            var staff=StaffHeadAssignment.nearestHeadStaff(staffs,y);
            if (staff==null || staff.index!=0 || x<2*gap || x+2*gap>w || y<gap || y+6*gap>=h
                    || Math.abs(staff.top-y-gap*1.6f)>gap*.23f || !continuousLeftShaft(gray,raw,w,x,y,gap,5.5f)) continue;
            var low=row.stream().filter(a->a.event().staffStep()==4 && a.event().unbeamedDurationBeats()==2
                    && Math.abs(a.head().centerX()-x)<gap*.23f && Math.abs(a.head().centerY()-y-gap*3.6f)<gap*.3f).findFirst().orElse(null);
            if (low==null) continue;
            var inner=row.stream().filter(a->a!=low && a!=high && Math.abs(a.head().centerX()-x)<gap*.4f).toList();
            if (inner.size()>1 || inner.stream().anyMatch(a->a.event().staffStep()!=7 || a.event().beamCount()!=0
                    || a.event().writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY)) continue;
            int bottom=Math.round(low.head().centerY()),mid=Math.round(low.head().centerY()-gap*1.06f);
            int rules=0;
            for (int j=y+Math.round(gap*.45f);j<y+gap;j++) {
                int ink=0;
                for (int i=x-Math.round(gap);i<=x+gap;i++)
                    if ((gray[j*w+i]&255)<155 && (raw[j*w+i]&255)<155) ink++;
                if (ink>gap*1.58f) rules++;
            }
            if (rules<2 || !diagonalBowl(gray,w,h,x,mid,gap,false) || !diagonalBowl(raw,w,h,x,mid,gap,false)
                    || !diagonalBowl(gray,w,h,x,bottom,gap,false) || !diagonalBowl(raw,w,h,x,bottom,gap,false)
                    || !diagonalBowl(gray,w,h,x,y,gap,true) || !diagonalBowl(raw,w,h,x,y,gap,true)) continue;
            if (!notes.contains(high)) continue;
            notes.removeAll(inner);
            int i=notes.indexOf(high);
            notes.set(i,new DetectedNote(n.withStaffStep(11),high.head(),high.staffGap()));
            PairedPulseEvidence.addPrintedAttack(notes,n.measureIndex(),bar,w,h,6,0,gap,x,mid,2,0,-1);
        }
    }

    /** When the lower pair is one wide mask, only the low (left) member can
     * own a flat printed immediately beside it. Check the foot of the spine
     * and the empty space above the bowl to distinguish a flat from a natural. */
    static boolean displacedBassFlat(byte[] labels,byte[] gray,byte[] raw,int w,int h,int x,int y,float gap) {
        if (gap<12 || gap>16 || x<3*gap || x+gap>=w || y<3*gap || y+2*gap>=h) return false;
        for (int i=x-Math.round(1.92f*gap);i<=x-gap*1.45f;i++) {
            int ink=0;
            for (int j=y-Math.round(1.7f*gap);j<=y+gap*.72f;j++) {
                int at=j*w+i;
                if (labels[at]==OmrMeasurePostProcessor.CLEF_OR_KEY && (gray[at]&255)<172 && (raw[at]&255)<172)
                    ink++;
            }
            if (ink<gap*2.2f) continue;
            int bowl=0,above=0;
            for (int k=i+Math.round(.4f*gap);k<=i+gap*.84f;k++) {
                for (int j=y-Math.round(1.52f*gap);j<=y+gap*.1f;j++) {
                    int at=j*w+k;
                    if (labels[at]!=OmrMeasurePostProcessor.CLEF_OR_KEY
                            || (gray[at]&255)>=172 || (raw[at]&255)>=172) continue;
                    if (j<y-gap*.73f) above++; else bowl++;
                }
            }
            if (bowl>=gap*gap*.18f && above<gap*gap*.05f) return true;
        }
        return false;
    }

    // An inter-staff head can be closer to the upper row while its short
    // downstem enters the lower one. Require all three ledger lines and
    // independently register their pitch to the lower staff in both images.
    private static boolean shortThirdLedger(byte[] gray, byte[] raw, int w, int h,
            Component head, Staff lower) {
        float gap = lower.pitchGap, x = head.centerX(), y = head.centerY();
        float depth = (lower.top - y) / gap;
        if (gray == raw || gap < 12 || gap > 24 || depth < 2.5f || depth > 4
                || head.area() < .72f * gap * gap || head.area() > 1.9f * gap * gap
                || !FilledSparseBeamHead.completeInterior(gray, w, h, x, y, gap)
                || !FilledSparseBeamHead.completeInterior(raw, w, h, x, y, gap)) return false;
        int[] a = attachedRawStem(gray, w, h, head, gap);
        int[] b = attachedRawStem(raw, w, h, head, gap);
        if (a == null || b == null || a[2] != 1 || b[2] != 1
                || Math.abs(a[0] - b[0]) > .15f * gap || Math.abs(a[1] - b[1]) > .25f * gap
                || x - a[0] < .3f * gap || x - a[0] > .85f * gap
                || Math.min(a[1], b[1]) < y + 3.5f * gap
                || Math.max(a[1], b[1]) >= y + 5 * gap) return false;
        for (int i = 0; i < 3; i++) {
            float expected = y + i * gap;
            float prepared = ledgerLineWithSingleWing(gray, w, h, head, expected, gap);
            float original = ledgerLineWithSingleWing(raw, w, h, head, expected, gap);
            if (!Float.isFinite(prepared) || !Float.isFinite(original)
                    || Math.abs(prepared - original) > .12f * gap
                    || Math.abs((prepared + original) * .5f - expected) > .18f * gap) return false;
        }
        return bareLedgerTail(gray, w, a, gap) && bareLedgerTail(raw, w, b, gap)
                && PrintedDirectionStaff.ledgerFrame(gray, raw, w, h, x, y, 14, gap);
    }

    // A thin staff rule can pass through this shaft. A thicker run or
    // several short wings at the tip leave the rhythmic value unresolved.
    private static boolean bareLedgerTail(byte[] ink, int w, int[] stem, float gap) {
        int flank = Math.round(.42f * gap);
        if (stem[0] < flank || stem[0] + flank >= w) return false;
        int dark = 0, run = 0;
        for (int y = stem[1]; y >= stem[1] - 1.35f * gap; y--) {
            int at = y * w + stem[0];
            if ((ink[at - flank] & 255) < 145 || (ink[at + flank] & 255) < 145) {
                if (++run > .40f * gap || ++dark > .68f * gap) return false;
            } else run = 0;
        }
        return true;
    }

    // A ledger note may lie exactly between the staves. Bind it to the
    // note on the staff only when the same stem and short rules survive
    // independently in the prepared and original images.
    static boolean alignedLedgerOctave(Component head, Staff bass, List<Component> heads,
            byte[] gray, byte[] raw, int width, int height, int step) {
        if (bass == null || bass.index != 1 || bass.count != 2 || gray == raw
                || heads.size() > 4096 || heads.isEmpty()) return false;
        int x = Math.round(head.centerX());
        float top = PrintedStaffDiscovery.staffRuleAt(bass, 0, x, width), bottom = PrintedStaffDiscovery.staffRuleAt(bass, 4, x, width);
        float gap = (bottom - top) / 4;
        if (!(gap >= 11 && gap <= 30) || Math.abs((bottom - head.centerY()) * 2 / gap - step) > .52f
                || head.area() < .59f * gap * gap || head.area() > 1.6f * gap * gap) return false;
        int direction = step > 8 ? 1 : -1;
        Component other = null;
        for (var peer : heads) {
            if (peer == head || Math.abs(peer.centerX() - head.centerX()) > .21f * gap) continue;
            float distance = direction * (peer.centerY() - head.centerY()) / gap;
            if (distance < .4f || distance > 3.8f) continue;
            if (distance < 3.29f || distance > 3.71f || other != null) return false;
            other = peer;
        }
        return other != null && LedgerOctaveHeads.joinedLedger(gray, raw, width, height, gap,
                x, Math.round(head.centerY()), Math.round(other.centerX()), Math.round(other.centerY()), step);
    }

    /** Read a high bass note whose own shaft and short ledgers reach the lower piano staff. */
    static HighBassLedger highBassLedger(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head,
            Staff closest, List<Staff> staffs, List<Component> heads) {
        return highBassLedger(labels, gray, raw, width, height, head, closest, staffs, heads, null);
    }

    static HighBassLedger highBassLedger(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head,
            Staff closest, List<Staff> staffs, List<Component> heads, Map<Component, Staff> retainedOwners) {
        if (!sameRaster(gray, raw) || closest == null || closest.count != 2) return null;
        var bass=closest.index==1?closest:firstStaffBelow(staffs,head.centerY());
        if (alignedLedgerOctave(head, bass, heads, gray, raw, width, height, 14)) {
            // Clef and articulation lookup later runs without the other
            // noteheads, so the shared-shaft proof cannot be repeated there.
            if (retainedOwners != null) retainedOwners.put(head, bass);
            return new HighBassLedger(bass, 14);
        }
        if (bass != null && bass.index == 1 && bass.count == 2 && head.area() > .75f*bass.gap*bass.gap
                && head.area() < 2.55f*bass.gap*bass.gap && (Math.abs(head.centerY()-bass.top) < 6*bass.gap
                        || Math.abs(head.centerY()-PrintedStaffDiscovery.staffRuleAt(bass, 0, Math.round(head.centerX()), width)) < 5*bass.gap)) {
            int space = highLedgerSpace(labels, gray, raw, width, height,
                    Math.round(head.centerX()), Math.round(head.centerY()), bass.gap);
            if (space != 0) return new HighBassLedger(bass, space, -1);
        }
        if (bass!=null && bass.index==1 && bass.count==2 && head.area()>=.74f*bass.pitchGap*bass.pitchGap
                && bassLedgerSecond(labels,gray,raw,width,height,head.centerX(),head.centerY(),bass.top,bass.pitchGap))
            return new HighBassLedger(bass,13);
        if (closest.index == 1) {
            // A global upper-staff ledger estimate can override this nearer bass staff.
            // Require the oval on the third ledger and its own shaft in both rasters.
            float approximateDepth = (closest.top - head.centerY()) / closest.gap;
            if (approximateDepth < 2.30f || approximateDepth > 3.75f) return null;
            float[] pitch = localStaffPitch(labels, gray, width, height, closest, head);
            float top = pitch[0] - 4 * pitch[1];
            int step = highBassLedgerStep(gray, raw, width, height, head, top, pitch[1]);
            if (step == 14 && approximateDepth >= 2.65f && approximateDepth <= 3.70f)
                return new HighBassLedger(closest, step);
            if (isolatedHighBassQuarter(labels, gray, raw, width, height, head, top, pitch[1]))
                return new HighBassLedger(closest, 14, -1);
            if (StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, head) != closest) {
                if (downstemTwoLedgerBassSpace(gray, raw, width, height, head, top, pitch[1]))
                    return new HighBassLedger(closest, 13);
                if (upstemTwoLedgerBassQuarter(labels, gray, raw, width, height, head, top, pitch[1], heads))
                    return new HighBassLedger(closest, 13, 1);
            }
            return null;
        }
        float distanceBelowUpper = head.centerY() - closest.bottom;
        if (closest.index != 0 || distanceBelowUpper < closest.gap * 1.8f) return null;
        Staff lower = null;
        for (Staff staff : staffs)
            if (staff.top > head.centerY() && (lower == null || staff.top < lower.top)) lower = staff;
        if (lower == null || lower.count != 2 || lower.index != 1) return null;
        boolean betweenWidelySpacedStaffs = distanceBelowUpper > closest.gap * 3.1f;
        if (betweenWidelySpacedStaffs && shortThirdLedger(gray, raw, width, height, head, lower))
            return new HighBassLedger(lower, 14, -1);
        if (betweenWidelySpacedStaffs) {
            float approximateDepth = (lower.top - head.centerY()) / lower.gap;
            if (gray == raw || approximateDepth < 3.55f || approximateDepth > 4.65f) return null;
        }
        float[] pitch = localStaffPitch(labels, gray, width, height, lower, head);
        int step = highBassLedgerStep(gray, raw, width, height, head,
                pitch[0] - 4 * pitch[1], pitch[1]);
        // At this clearance only a fully proved fourth ledger owns the bass note.
        return step != 0 && (!betweenWidelySpacedStaffs || step == 16)
                ? new HighBassLedger(lower, step) : null;
    }

    /** The third ledger can own an isolated quarter with a short, faint downstem. */
    private static boolean isolatedHighBassQuarter(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, float top, float gap) {
        float position = (top - head.centerY()) / gap;
        if (gray == raw || gap < 12 || gap > 26 || Math.abs(position - 3) > .24f
                || head.area() < gap * gap * .64f || head.area() > gap * gap * 1.12f
                || !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap))
            return false;
        for (int row = 1; row <= 3; row++)
            if (!LedgerHeadRecovery.pairedOpeningLedgerContrast(gray, raw, width, height, head, gap,
                    top - row * gap, row == 3)) return false;
        int first = Math.round(head.centerY() + gap * .32f);
        int inner = Math.round(top - gap);
        int axis = remoteBassLedgerAxis(labels, gray, raw, width, height, head.minX(), first, inner, gap);
        return axis >= 0 && isolatedHighBassShaftEnd(gray, raw, width, height, axis, inner, top, gap);
    }

    private static boolean isolatedHighBassShaftEnd(
            byte[] gray, byte[] raw, int width, int height, int axis, int inner, float top, float gap) {
        int flank = Math.round(gap * .24f);
        int last = Math.round(top - gap * .20f);
        int left = axis - Math.round(gap * .88f), right = axis + Math.round(gap * 1.22f);
        if (left < 0 || right >= width || inner < 0 || last >= height) return false;
        int end = inner;
        for (int row = inner; row <= last; row++) {
            int at = row * width + axis;
            if (shaftPaperContrast(gray, at, flank) >= 19 && shaftPaperContrast(raw, at, flank) >= 13)
                end = row;
        }
        if (end - inner > gap * .44f || last - end < gap * .30f) return false;
        int grayPaper = 0, rawPaper = 0, total = 0;
        for (int row = inner + Math.round(gap * .15f); row <= last; row++)
            for (int x = left; x <= right; x++) {
                if (Math.abs(x - axis) < gap * .28f) continue;
                int at = row * width + x;
                if ((gray[at] & 255) >= 177) grayPaper++;
                if ((raw[at] & 255) >= 181) rawPaper++;
                total++;
            }
        return total > 0 && grayPaper >= total * .86f && rawPaper >= total * .86f;
    }

    /** Recover the space above two compressed ledger rules when the shaft owns the lower staff. */
    private static boolean downstemTwoLedgerBassSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, float top, float gap) {
        float depth = (top - head.centerY()) / gap;
        if (gray == raw || gap < 12 || gap > 26 || depth < 2.30f || depth > 3.05f
                || !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap))
            return false;
        int[] a = attachedRawStem(gray, width, height, head, gap);
        int[] b = attachedRawStem(raw, width, height, head, gap);
        if (a == null || b == null || a[2] != 1 || b[2] != 1
                || Math.abs(a[0] - b[0]) > gap * .15f || Math.abs(b[0] - head.minX()) > gap * .23f
                || Math.min(a[1], b[1]) < top + 1.30f * gap
                || Math.max(a[1], b[1]) < top + 2.65f * gap) return false;
        return pairedTwoLedgerBassSpace(gray, raw, width, height, head, top, gap) != null;
    }

    /** The two ledgers below an upstem can own a high bass note even when its stem points away. */
    static boolean upstemTwoLedgerBassQuarter(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, float top, float gap, List<Component> heads) {
        float depth = (top - head.centerY()) / gap;
        if (gray == raw || gap < 12 || gap > 26 || depth < 2.38f || depth > 2.84f
                || !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap))
            return false;
        int[] a = attachedRawStem(gray, width, height, head, gap);
        int[] b = attachedRawStem(raw, width, height, head, gap);
        // The local axes must agree. Expression text can hide the tip in one plane.
        if (a == null || b == null || a[2] != -1 || b[2] != -1
                || Math.abs(a[0] - b[0]) > gap * .15f || Math.abs(b[0] - head.maxX()) > gap * .23f
                || head.centerY() - a[1] < gap * 2.1f || head.centerY() - b[1] > gap * 3.26f
                || a[1] - b[1] < gap * .34f || a[1] - b[1] > gap * .68f
                || pairedTwoLedgerBassSpace(gray, raw, width, height, head, top, gap) == null
                || hasCurvedFlag(labels, raw, width, height, head, gap, b[0], b[1], true)
                || !hasCurvedFlag(labels, gray, width, height, head, gap, a[0], a[1], true))
            return false;
        // A nearby stemmed attack could own a beam in the obscured region.
        for (var peer : heads) {
            float dx = Math.abs(peer.centerX() - head.centerX());
            if (dx >= gap * 1.05f && dx <= gap * 4.8f
                    && Math.abs(peer.centerY() - head.centerY()) <= gap * 1.3f
                    && printedFilledOval(gray, width, peer, gap)
                    && printedFilledOval(raw, width, peer, gap)
                    && !HollowHeadEvidence.hasOpenCenter(labels, raw, width, height, peer, gap)
                    && !PrintedCadenceDurations.hollowPocket(raw, width, height,
                            peer.centerX(), peer.centerY(), gap)) return false;
        }
        return true;
    }

    static NoteArticulationDetector.LedgerRows pairedTwoLedgerBassSpace(byte[] gray, byte[] raw, int width, int height,
            Component head, float top, float gap) {
        float near = head.centerY() + .72f * gap, far = near + gap;
        float ga = ledgerLineWithSingleWing(gray, width, height, head, near, gap);
        float gb = ledgerLineWithSingleWing(gray, width, height, head, far, gap);
        float ra = ledgerLineWithSingleWing(raw, width, height, head, near, gap);
        float rb = ledgerLineWithSingleWing(raw, width, height, head, far, gap);
        return Math.abs(ga - ra) <= .14f * gap && Math.abs(gb - rb) <= .14f * gap
                && ra - head.centerY() >= .37f * gap && ra - head.centerY() <= .94f * gap
                && rb - ra >= .76f * gap && rb - ra <= 1.15f * gap
                && top - rb >= .82f * gap && top - rb <= 1.40f * gap
                && !Float.isFinite(ledgerLineWithSingleWing(gray, width, height, head, head.centerY(), gap))
                && !Float.isFinite(ledgerLineWithSingleWing(raw, width, height, head, head.centerY(), gap))
                ? new NoteArticulationDetector.LedgerRows(ra, rb) : null;
    }

    /** Third-ledger bass notes can stay connected to their beams through a faded staff crossing. */
    static HighBassLedger interruptedTripleBassLedger(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, Component head, Staff upper, List<Staff> staffs, List<Component> heads) {
        if (!sameRaster(gray, raw) || gray == raw || upper == null || upper.count != 2
                || upper.index != 0 || head.centerY() - upper.bottom < upper.gap * 1.8f
                || head.centerY() - upper.bottom > upper.gap * 3.2f) return null;
        Staff bass = null;
        for (Staff staff : staffs)
            if (staff.top > head.centerY() && (bass == null || staff.top < bass.top)) bass = staff;
        if (bass == null || bass.count != 2 || bass.index != 1) return null;

        float[] frame = localStaffPitch(labels, gray, width, height, bass, head);
        float gap = frame[1], top = frame[0] - 4 * gap;
        if (gap < 12 || gap > 24 || (top - head.centerY()) / gap < 2.8f
                || (top - head.centerY()) / gap > 3.5f
                || !printedFilledOval(gray, width, head, gap)
                || !printedFilledOval(raw, width, head, gap)) return null;
        float prior = top;
        for (int i = 0; i < 3; i++) {
            float expected = i == 2 ? head.centerY() : prior - gap;
            float fromGray = ledgerLineWithSingleWing(gray, width, height, head, expected, gap);
            float fromRaw = ledgerLineWithSingleWing(raw, width, height, head, expected, gap);
            if (!Float.isFinite(fromGray) || !Float.isFinite(fromRaw)
                    || Math.abs(fromGray - fromRaw) > gap * .16f) return null;
            float y = (fromGray + fromRaw) * .5f;
            float interval = prior - y;
            if (interval < gap * .83f || interval > gap * 1.28f) return null;
            prior = y;
        }
        if (Math.abs(prior - head.centerY()) > gap * .16f) return null;

        Component left = null, right = null;
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX();
            if (Math.abs(dx) < gap * 1.25f || Math.abs(dx) > gap * 2.45f
                    || peer.centerY() < head.centerY() + gap * 1.6f || peer.centerY() > top + gap * 2.35f
                    || !OpposedBeamEvidence.filledBeamEndpointCore(gray, width, height, peer, gap)
                    || !OpposedBeamEvidence.filledBeamEndpointCore(raw, width, height, peer, gap)) continue;
            if (dx < 0 && (left == null || peer.centerX() > left.centerX())) left = peer;
            if (dx > 0 && (right == null || peer.centerX() < right.centerX())) right = peer;
        }
        if (left == null || right == null) return null;
        return RepeatedTripleRailBass.provesInterruptedLedgerBracket(gray, raw, width, height,
                left.centerX(), left.centerY(), head.centerX(), head.centerY(), head.minX(),
                right.centerX(), right.centerY(), frame[0], gap) ? new HighBassLedger(bass, 14) : null;
    }

    private static int highBassLedgerStep(
            byte[] gray, byte[] raw, int width, int height, Component head, float top, float gap) {
        float depth = (top - head.centerY()) / gap;
        boolean thirdLedger = depth >= 2.65f && depth <= 3.55f;
        if (gap < 12 || gap > 24 || (!thirdLedger && depth < 3.60f) || depth > 4.42f) return 0;
        boolean regularOval = printedFilledOval(gray, width, head, gap)
                && printedFilledOval(raw, width, head, gap);
        // The third ledger and its downstem may extend a filled head's model bounds.
        // Require the actual filled core and let that occupied ledger locate its own row.
        int maskHeight = head.maxY() - head.minY() + 1;
        boolean occupiedThird = !regularOval && thirdLedger && gray != raw && depth >= 3.1f
                && maskHeight > gap * 1.3f && maskHeight <= gap * 1.48f
                && FilledSparseBeamHead.completeInterior(gray, width, height, head.centerX(), head.centerY(), gap)
                && FilledSparseBeamHead.completeInterior(raw, width, height, head.centerX(), head.centerY(), gap);
        if (!regularOval && !occupiedThird) return 0;
        int[] preparedStem = attachedRawStem(gray, width, height, head, gap);
        int[] originalStem = attachedRawStem(raw, width, height, head, gap);
        if (preparedStem == null || originalStem == null
                || preparedStem[2] != 1 || originalStem[2] != 1
                || Math.abs(preparedStem[0] - originalStem[0]) > gap * .13f
                || Math.abs(originalStem[0] - head.minX()) > gap * .24f
                || Math.min(preparedStem[1], originalStem[1]) < top + gap * 2) return 0;
        float previous = top;
        for (int i = 0; i < 3; i++) {
            boolean occupied = occupiedThird && i == 2;
            float expected = occupied ? head.centerY() : previous - gap;
            float a = ledgerLineWithSingleWing(gray, width, height, head, expected, gap);
            float b = ledgerLineWithSingleWing(raw, width, height, head, expected, gap);
            if (!Float.isFinite(a) || !Float.isFinite(b) || Math.abs(a - b) > gap * .12f)
                return 0;
            float row = (a + b) * .5f;
            // A third-ledger chain can spread between its short rules. Keep the staff-to-first
            // interval tighter and require paired wings and a long, independently owned shaft.
            float maxSpacing = occupied ? 1.42f : thirdLedger && i > 0 ? 1.24f : 1.19f;
            if (previous - row < gap * .88f || previous - row > gap * maxSpacing) return 0;
            previous = row;
        }
        if (thirdLedger) return Math.abs(head.centerY() - previous) <= gap * .20f ? 14 : 0;
        float a = ledgerLineWithSingleWing(gray, width, height, head, previous - gap, gap);
        float b = ledgerLineWithSingleWing(raw, width, height, head, previous - gap, gap);
        if (Float.isFinite(a) || Float.isFinite(b))
            return Float.isFinite(a) && Float.isFinite(b) && Math.abs(a - b) <= gap * .12f
                    && Math.abs(head.centerY() - (a + b) * .5f) <= gap * .20f ? 16 : 0;
        float space = (previous - head.centerY()) / gap;
        return space >= .47f && space <= .76f ? 15 : 0;
    }

    /** A three-ledger bass note at the end of a steep downstem pair needs both printed rails. */
    static int remoteBassClosingDoubleStep(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff owner, List<Component> heads) {
        if (gray == null || raw == null || gray == raw || owner.index != 1 || owner.count != 2
                || owner.pitchGap < 12 || owner.pitchGap > 28) return 0;
        float[] frame = localStaffPitch(labels, gray, width, height, owner, head);
        float bottom = frame[0], gap = frame[1];
        float position = (bottom - head.centerY()) * 2 / gap;
        if (gap < 12 || gap > 28 || Math.abs(position - 14) > .46f
                || head.area() < gap * gap * .59f || head.area() > gap * gap * 1.12f
                || !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap))
            return 0;
        for (int row = 1; row <= 3; row++)
            if (!LedgerHeadRecovery.pairedOpeningLedgerContrast(gray, raw, width, height, head, gap,
                    bottom - (4 + row) * gap, row == 3)) return 0;
        int[] closingStem = attachedRawStem(gray, width, height, head, gap);
        if (closingStem == null || closingStem[2] != 1 || Math.abs(closingStem[0] - head.minX()) > gap * .18f
                || closingStem[1] - head.centerY() < gap * 5 || closingStem[1] - head.centerY() > gap * 10)
            return 0;
        Component previous = null;
        for (var peer : heads) {
            float x = head.centerX() - peer.centerX(), y = peer.centerY() - head.centerY();
            if (x < gap * 1.25f || x > gap * 2.2f || y < gap * 1.1f || y > gap * 1.88f
                    || peer.area() < gap * gap * .60f) continue;
            if (previous == null || peer.centerX() > previous.centerX()) previous = peer;
        }
        if (previous == null || !printedFilledOval(gray, width, previous, gap)
                || !printedFilledOval(raw, width, previous, gap)) return 0;
        return remoteBassClosingDouble(
                labels, gray, raw, width, height, previous, head, closingStem, gap) ? 14 : 0;
    }

    private static boolean remoteBassClosingDouble(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component previous, Component head, int[] stem, float gap) {
        int right = stem[0], left = previous.minX() + 1;
        int margin = Math.round(gap * .23f), edge = Math.round(gap * .46f);
        if (left < 1 || right >= width || right - left < gap * 1.28f
                || right - left > gap * 2.22f) return false;
        int from = left + margin, to = right - margin, cols = to - from + 1;
        int center = stem[1] - Math.round(gap * .86f), search = Math.round(gap * .20f);
        int radius = Math.max(1, Math.round(gap * .10f));
        for (float slope : new float[]{-.56f, -.51f, -.46f, -.41f, -.36f}) {
            for (int y = center - search; y <= center + search; y++) {
                int first = Math.round(y + (left - right) * slope);
                if (y - edge - radius < 0 || first + edge + radius >= height) continue;
                int votes = 0, misses = 0;
                for (int x = from; x <= to; x++) {
                    int expected = Math.round(y + (x - right) * slope);
                    if (remoteBassDoubleRailGap(gray, raw, width, x, expected, radius, gap)) {
                        votes++;
                        misses = 0;
                    } else if (++misses > 2) break;
                }
                if (misses <= 2 && votes >= cols * .88f
                        && remoteBassLedgerAxis(labels, gray, raw, width, height, right,
                            Math.round(head.centerY() + gap * .32f), y - Math.round(gap * .88f), gap) >= 0
                        && remoteBassLedgerAxis(labels, gray, raw, width, height, left,
                            Math.round(previous.centerY() + gap * .32f), first - Math.round(gap * .88f), gap) >= 0)
                    return true;
            }
        }
        return false;
    }

    private static boolean remoteBassDoubleRailGap(
            byte[] gray, byte[] raw, int width, int x, int y, int radius, float gap) {
        int inner = Math.round(gap * .28f), outer = Math.round(gap * .46f);
        int step = Math.max(1, (outer - inner) / 2);
        for (int row = y - radius; row <= y + radius; row++) {
            int at = row * width + x;
            int grayCore = 0, rawCore = 0;
            for (int d = inner; d <= outer; d += step) {
                grayCore = Math.max(grayCore, Math.max(gray[at - d * width] & 255, gray[at + d * width] & 255));
                rawCore = Math.max(rawCore, Math.max(raw[at - d * width] & 255, raw[at + d * width] & 255));
            }
            if (grayCore <= 130 && rawCore <= 155
                    && (gray[at] & 255) - grayCore >= 28 && (raw[at] & 255) - rawCore >= 27)
                return true;
        }
        return false;
    }

    /** A remote bass head needs the whole ledger chain and its own printed shaft. */
    static int remoteBassLedgerStep(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head, Staff owner) {
        if (gray == null || raw == null || gray == raw || owner.index != 1 || owner.count != 2
                || owner.pitchGap < 12 || owner.pitchGap > 28) return 0;
        float[] frame = localStaffPitch(labels, gray, width, height, owner, head);
        float bottom = frame[0], gap = frame[1];
        float position = (bottom - head.centerY()) * 2 / gap;
        if (gap < 12 || gap > 28 || Math.abs(position + 9) > .46f
                || head.area() < gap * gap * .58f || head.area() > gap * gap * 1.12f
                || !printedFilledOval(gray, width, head, gap) || !printedFilledOval(raw, width, head, gap))
            return 0;
        for (int row = 1; row <= 4; row++)
            if (!LedgerHeadRecovery.pairedOpeningLedgerContrast(gray, raw, width, height, head, gap,
                    bottom + row * gap, row == 4)) return 0;
        float top = bottom - gap * 4;
        int first = Math.round(top + gap * .53f);
        int axis = remoteBassLedgerAxis(labels, gray, raw, width, height, head.maxX(), first, head.minY(), gap);
        return axis >= 0 && remoteBassSingleBeam(gray, raw, width, height, axis, top, gap) ? -9 : 0;
    }

    private static int remoteBassLedgerAxis(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, int rim, int first, int last, float gap) {
        int radius = Math.round(gap * .17f), flank = Math.round(gap * .24f), span = last - first + 1;
        if (first < 0 || last >= height || span < gap * 1.4f
                || rim - radius - flank <= 0 || rim + radius + flank + 1 >= width) return -1;
        int best = -1, strongest = 0;
        for (int x = rim - radius; x <= rim + radius; x++) {
            int ink = 0, semantic = 0, blank = 0;
            for (int y = first; y <= last; y++) {
                int at = y * width + x;
                if (shaftPaperContrast(gray, at, flank) >= 20 && shaftPaperContrast(raw, at, flank) >= 13) {
                    ink++;
                    blank = 0;
                } else if (++blank > gap * .39f) break;
                if (labels[at - 1] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at] == OmrMeasurePostProcessor.STEM_OR_REST
                        || labels[at + 1] == OmrMeasurePostProcessor.STEM_OR_REST) semantic++;
            }
            if (blank <= gap * .26f && ink >= span * .86f
                    && semantic >= span * .60f && ink + semantic > strongest) {
                strongest = ink + semantic;
                best = x;
            }
        }
        return best;
    }

    private static boolean remoteBassSingleBeam(
            byte[] gray, byte[] raw, int width, int height, int shaft, float staffTop, float gap) {
        int span = Math.round(gap * 1.56f), reach = Math.round(gap * 1.45f);
        if (shaft < 0 || shaft + span >= width || staffTop - gap - reach < 0
                || staffTop + gap + reach >= height) return false;
        for (float slope : new float[]{-.60f, -.52f, -.44f, -.36f, -.28f})
            for (float offset : new float[]{-.02f, .10f, .22f, .34f}) {
                float origin = staffTop + offset * gap;
                if (!RailJunctionHeads.compactBeamBodyInk(gray, raw, Math.round(origin) * width + shaft)) continue;
                int supported = 0;
                for (int sample = 1; sample <= 8; sample++) {
                    int dx = Math.round(span * sample / 8f);
                    int x = shaft + dx, y = Math.round(origin + slope * dx);
                    int rails = 0, run = 0;
                    boolean center = false;
                    for (int row = -reach; row <= reach + 1; row++) {
                        if (row <= reach && RailJunctionHeads.compactBeamBodyInk(gray, raw, (y + row) * width + x)) {
                            run++;
                        } else if (run > 0) {
                            if (run >= gap * .28f) rails++;
                            if (row > 0 && row - run <= 0 && run >= gap * .65f && run <= gap * 1.16f)
                                center = true;
                            run = 0;
                        }
                    }
                    if (rails == 1 && center) supported++;
                }
                if (supported == 8) return true;
            }
        return false;
    }

    /** Keep a hooked pair on the short subdivision even when its inner stem was lost. */
    static void restoreHookedSubdivision(List<ScoreNoteEvent> notes, List<Component> heads,
            List<ScoreRestEvent> rests, java.util.Map<Component, Float> hooks,
            byte[] gray, byte[] raw, int width, int height) {
        if (heads.size() != notes.size()) return;
        for (int i = 0; i + 1 < notes.size(); i++) {
            var high = heads.get(i);
            if (high == null || !hooks.containsKey(high)) continue;
            float gap = hooks.get(high);
            var note = notes.get(i);
            int measure = note.measureIndex();
            if (note.staffIndex() != 0 || note.staffStep() != 12) continue;
            var upper = new ArrayList<Integer>();
            var lower = new ArrayList<List<Integer>>();
            boolean supported = true;
            for (int k = 0; k < notes.size(); k++) {
                var n = notes.get(k);
                if (n.measureIndex() != measure) continue;
                var h = heads.get(k);
                if (h == null || n.staffCount() != 2 || n.tupletDivisor() != 1
                        || n.augmentationDots() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED) {
                    supported = false;
                    break;
                }
                if (n.staffIndex() == 0 && n.staffStep() >= 5) upper.add(k);
                else {
                    if (lower.isEmpty() || h.centerX() - heads.get(lower.get(lower.size() - 1).get(0)).centerX() > gap * .45f)
                        lower.add(new ArrayList<>());
                    lower.get(lower.size() - 1).add(k);
                }
            }
            if (!supported) continue;
            int start = upper.indexOf(i);
            if (start < 1 || start + 1 >= upper.size()) continue;
            int next = upper.get(start + 1);
            float separation = heads.get(next).centerX() - high.centerX();
            if (notes.get(next).staffStep() != 11 || separation < gap * 1.25f || separation > gap * 1.85f
                    || notes.get(upper.get(start - 1)).beamCount() != 2) continue;
            notes.set(i, note.withBeamDotsAndStem(3, 0, 1, 0));
            notes.set(next, notes.get(next).withBeamDotsAndStem(3, 0, 1, 0));
            if (start + 5 >= upper.size()) continue;
            var first = heads.get(upper.get(start + 2));
            var last = heads.get(upper.get(start + 5));
            float x = first.centerX() + .52f * gap;
            float span = (last.centerX() - first.centerX()) / gap;
            if (span < 3.4f || span > 7 || x + span * gap >= width || high.centerY() < 4 * gap
                    || !threeHookRails(gray, width, x, high.centerY(), span, gap)
                    || !threeHookRails(raw, width, x, high.centerY(), span, gap)) continue;
            for (int k = start + 2; k <= start + 5; k++) {
                int index = upper.get(k);
                notes.set(index, notes.get(index).withBeamDotsAndStem(3, 0, 1, 0));
            }
            // A split beat above a chain of downward beams can make the chord heads
            // steal the melody's clock. Only transfer a complete alternating voice.
            if (start != 1 || upper.size() != 9 || lower.size() != 6
                    || rests.stream().anyMatch(r -> r.measureIndex() == measure)
                    || notes.get(upper.get(7)).beamCount() != 0 || notes.get(upper.get(8)).beamCount() != 1)
                continue;
            for (int k = 0; k < lower.size(); k++) {
                var group = lower.get(k);
                boolean bass = k == 3 || k == 5;
                if (bass ? group.size() != 1 : group.size() < 2) supported = false;
                boolean down = false;
                for (int index : group) {
                    var n = notes.get(index);
                    if (n.staffIndex() != (bass ? 1 : 0) || n.beamCount() != 1) supported = false;
                    down |= n.stemDirection() < 0;
                }
                if (bass ? notes.get(group.get(0)).stemDirection() != 1 : !down) supported = false;
                if (k % 2 == 0) {
                    var h = heads.get(group.get(0));
                    var end = heads.get(lower.get(k + 1).get(0));
                    if (!fallingBassRail(gray, raw, width, height, h.centerX() - .5f * gap,
                            end.centerX() + (k == 0 ? -.5f : .5f) * gap, h.centerY(), gap)) supported = false;
                }
            }
            if (!supported) continue;
            var rest = heads.get(lower.get(4).get(0));
            float restY = rest.centerY() - 2.1f * gap;
            int offset = -Math.round(.25f * gap);
            for (; offset <= .25f * gap; offset++) {
                if (raisedHookRest(gray, width, height, rest.centerX(), restY + offset, gap)
                        && raisedHookRest(raw, width, height, rest.centerX(), restY + offset, gap)) break;
            }
            if (offset > .25f * gap) continue;
            restY += offset;
            var bass = notes.get(lower.get(3).get(0));
            for (var group : lower) for (int index : group) {
                var n = notes.get(index);
                if (n.staffIndex() == 0) notes.set(index, n.withCrossedBassDyad(bass));
            }
            int before = upper.get(7);
            notes.set(before, notes.get(before).withFollowingRest(.5f));
            rests.add(new ScoreRestEvent(measure, notes.get(lower.get(4).get(0)).positionInMeasure(),
                    restY / height, gap * 2 / height, 0, 2, .5));
        }
    }

    private static boolean threeHookRails(byte[] ink, int width, float x, float y, float span, float gap) {
        for (int k = 0; k < 3; k++)
            if (!hookStripe(ink, width, x, y, gap, .15f, span - .15f, -2.4f + k * .94f, .35f)) return false;
        return true;
    }

    static boolean fallingBassRail(byte[] gray, byte[] raw, int width, int height,
            float x, float end, float y, float gap) {
        int left = Math.round(x), right = Math.round(end);
        if (left < 0 || right >= width || end - x < 2.5f * gap || end - x > 7 * gap || y < 0) return false;
        for (int row = Math.round(y + 2 * gap); row <= y + 5 * gap; row++) {
            int hits = 0;
            for (int col = left; col <= right; col++) {
                int top = row + Math.round(.28f * (col - left));
                int bottom = top + Math.round(.28f * gap);
                if (bottom >= height) return false;
                int a = top * width + col, b = bottom * width + col;
                if ((gray[a] & 255) < 150 && (gray[b] & 255) < 150
                        && (raw[a] & 255) < 150 && (raw[b] & 255) < 150) hits++;
            }
            if (hits >= .9f * (right - left + 1)) return true;
        }
        return false;
    }

    static boolean raisedHookRest(byte[] ink, int width, int height, float x, float y, float gap) {
        if (x < gap || x + gap >= width || y < gap || y + 1.2f * gap >= height) return false;
        return hookStripe(ink, width, x, y, gap, -.5f, .2f, -.18f, .2f)
                && hookStripe(ink, width, x, y, gap, -.1f, .09f, .56f, .12f)
                && !hookStripe(ink, width, x, y, gap, -.7f, -.3f, .56f, .12f);
    }

    // Compressed engravings can lose the middle shaft. Require the two projecting
    // ledger rows, the descending neighbour and the extra beam under the pair.
    static int hookedLedgerPair(byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff staff, List<Component> heads) {
        float gap = physical.pitchGap;
        if (staff.count != 2 || staff.index != 0 || physical.index != 0 || gap < 10
                || gray == null || raw == null || gray == raw || raw.length != gray.length) return 0;
        float phase = 2 * (physical.pitchBottom - head.centerY()) / gap;
        if (phase < 10.7f || phase > 13.1f) return 0;
        for (var peer : heads) {
            float dx = (peer.centerX() - head.centerX()) / gap;
            if (Math.abs(dx) < 1.25f || Math.abs(dx) > 1.85f) continue;
            var high = dx > 0 ? head : peer;
            var low = dx > 0 ? peer : head;
            float step = (physical.pitchBottom - high.centerY()) * 2 / gap;
            float drop = (low.centerY() - high.centerY()) / gap;
            if (step < 11.8f || step > 13.1f || drop < .35f || drop > .76f
                    || !compactHookHead(high, gap) || !compactHookHead(low, gap)) continue;
            if (printedLedgerHook(gray, width, height, high.centerX(), high.centerY(), gap)
                    && printedLedgerHook(raw, width, height, high.centerX(), high.centerY(), gap))
                return high == head ? 12 : 11;
        }
        return 0;
    }

    private static boolean compactHookHead(Component h, float gap) {
        return h.area() >= .47f * gap * gap && h.maxX() - h.minX() < 1.45f * gap
                && h.maxY() - h.minY() < 1.45f * gap;
    }

    static boolean printedLedgerHook(byte[] ink, int width, int height, float x, float y, float gap) {
        if (x < gap || x + 2 * gap >= width || y < 4 * gap || y + 1.5f * gap >= height) return false;
        return hookStripe(ink, width, x, y, gap, -.8f, -.35f, 0, .07f)
                && hookStripe(ink, width, x, y, gap, -.71f, .6f, .96f, .08f)
                && hookStripe(ink, width, x, y, gap, -.85f, 1.8f, -3.05f, .35f)
                && hookStripe(ink, width, x, y, gap, -.85f, 1.8f, -2.14f, .35f)
                && hookStripe(ink, width, x, y, gap, .62f, 1.8f, -1.16f, .32f)
                && !hookStripe(ink, width, x, y, gap, -.85f, -.2f, -1.16f, .12f);
    }

    static boolean hookStripe(byte[] ink, int width, float x, float y, float gap,
            float left, float right, float offset, float radius) {
        int start = Math.round(x + left * gap), end = Math.round(x + right * gap);
        int r = Math.round(radius * gap), center = Math.round(y + offset * gap);
        int consecutive = 0;
        int thickness = radius < .2f ? 1 : Math.max(2, Math.round(.18f * gap));
        for (int row = center - r; row <= center + r; row++) {
            int hits = 0;
            for (int col = start; col <= end; col++)
                if ((ink[row * width + col] & 255) < 155) hits++;
            consecutive = hits >= .88f * (end - start + 1) ? consecutive + 1 : 0;
            if (consecutive >= thickness) return true;
        }
        return false;
    }

    /** A filled high ledger head can share a complete four-rail run with its two neighbors. */
    static int denseUpperLedgerRun(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, Staff physical, Staff owner, List<Component> heads) {
        float gap = physical.pitchGap, bottom = physical.pitchBottom;
        float phase = (bottom - head.centerY()) * 2 / gap;
        int step = Math.round(phase);
        if (owner.count != 2 || owner.index != 0 || raw == null || raw == gray
                || gap < 12 || gap > 30 || step < 12 || step > 16 || Math.abs(phase - step) > .32f
                || head.maxX() - head.minX() + 1 < gap * .60f || head.maxX() - head.minX() + 1 > gap * 1.2f
                || head.maxY() - head.minY() + 1 < gap * .55f || head.maxY() - head.minY() + 1 > gap * 1.2f)
            return 0;
        var core = new SymbolStemHeadRecovery.Head(
                head.minX(), head.minY(), head.maxX(), head.maxY(), head.area(), head.centerX(), head.centerY());
        if (!FilledSparseBeamHead.completeInterior(gray, width, height, core, gap)
                || !FilledSparseBeamHead.completeInterior(raw, width, height, core, gap)) return 0;
        for (int rail = 10; rail <= (step & ~1); rail += 2)
            if (!RemoteLedgerEvidence.denseRunLedgerWing(gray, raw, width, height, head.centerX(),
                    bottom - rail * gap * .5f, gap)) return 0;
        int stem = RemoteLedgerEvidence.denseRunShaft(labels, gray, raw, width, height, head, bottom, gap);
        if (stem < 0) return 0;
        Component left = null, right = null;
        for (var peer : heads) {
            float dx = peer.centerX() - head.centerX();
            if (Math.abs(dx) < gap * .78f || Math.abs(dx) > gap * 1.9f
                    || Math.abs(peer.centerY() - head.centerY()) > gap * 1.3f
                    || peer.maxX() - peer.minX() + 1 < gap * .58f) continue;
            if (dx < 0 && (left == null || peer.centerX() > left.centerX())) left = peer;
            if (dx > 0 && (right == null || peer.centerX() < right.centerX())) right = peer;
        }
        if (left == null || right == null) return 0;
        int leftStem = RemoteLedgerEvidence.denseRunShaft(labels, gray, raw, width, height, left, bottom, gap);
        int rightStem = RemoteLedgerEvidence.denseRunShaft(labels, gray, raw, width, height, right, bottom, gap);
        return leftStem >= 0 && rightStem >= 0
                && RemoteLedgerEvidence.denseRunFourRails(gray, raw, width, height, leftStem, stem, bottom, gap)
                && RemoteLedgerEvidence.denseRunFourRails(gray, raw, width, height, stem, rightStem, bottom, gap) ? step : 0;
    }

    // A stemmed note in a high space can look one step higher when
    // the gaps between its ledger lines are wider than the staff spaces.
    // Count the detached rules below the head and check the lowest edge
    // of its oval for a short rule rather than rounding the total height.
    static int highLedgerSpace(byte[] labels, byte[] a, byte[] b, int w, int h, int x, int y, float nominal) {
        if (!(nominal >= 10 && nominal <= 24) || !sameRaster(labels, a) || !sameRaster(a,b)
                || a == b || a.length != (long)w*h || x < 3*nominal || x+3*nominal >= w
                || y < nominal || y+7*nominal >= h || labels[y*w+x] != OmrMeasurePostProcessor.NOTEHEAD)
            return 0;
        int offset = Math.round(1.59f*nominal);
        var left = RemoteLedgerEvidence.parallelStaffRows(a,b,w,x-offset,y,nominal,3);
        if (left == null) return 0;
        var right = RemoteLedgerEvidence.parallelStaffRows(a,b,w,x+offset,y,nominal,3);
        if (right == null || Math.abs(left.gap()-right.gap()) > .16f*nominal) return 0;
        float gap = (left.gap() + right.gap())*.5f, top = (left.top() + right.top())*.5f;
        float slope = (right.top()-left.top())/(2*offset), depth = (top-y)/gap;
        int lines = depth >= 2.26f && depth <= 2.84f ? 2 : depth >= 3.32f && depth <= 4.05f ? 3 : 0;
        if (lines == 0 || Math.abs(slope) > .40f) return 0;
        int width = Math.round(1.18f*gap);
        int core = 0;
        for (int i = -1; i <= 1; i++) core = Math.max(core, tiltedInk(a,b,w,x,y+i,width,slope));
        for (int i = 0; i < lines; i++) {
            int best = 0;
            for (int row = Math.round(y+(i+.28f)*gap); row <= y+(i+.81f)*gap; row++) {
                int ink = tiltedInk(a,b,w,x,row,width,slope);
                best = Math.max(best,ink);
            }
            if (best < 1.56f*gap || i == 0 && best < core + .14f*gap) return 0;
        }
        int start = y+Math.round(.38f*gap), end = Math.round(top+.55f*gap);
        for (int col = x-Math.round(.99f*gap); col <= x-.35f*gap; col++) {
            int ink = 0, marked = 0;
            for (int j = start; j <= end; j++) {
                boolean dark = false;
                for (int k = col-2; k <= col+2; k++) {
                    int p = j*w+k;
                    if ((a[p]&255) >= 170 || (b[p]&255) >= 170) continue;
                    dark = true;
                    if (labels[p] == OmrMeasurePostProcessor.STEM_OR_REST) {
                        marked++;
                        break;
                    }
                }
                if (dark) ink++;
            }
            if (ink >= .95f*(end-start+1) && marked >= .46f*(end-start+1)
                    && RemoteLedgerEvidence.bareLowerTail(a,b,w,h,col,x,top,gap,slope)) return 9 + 2*lines;
        }
        return 0;
    }

    private static int tiltedInk(byte[] a, byte[] b, int w, int x, int y, int reach, float slope) {
        int ink = 0;
        for (int dx = -reach; dx <= reach; dx++) {
            int i = (y+Math.round(dx*slope))*w+x+dx;
            if ((a[i]&255) < 170 && (b[i]&255) < 170) ink++;
        }
        return ink;
    }
}
