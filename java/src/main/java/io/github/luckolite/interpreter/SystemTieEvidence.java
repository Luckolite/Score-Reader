// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.StaffHeadAssignment.staffForHead;
import static io.github.luckolite.interpreter.TieArcEvidence.systemBreakTieCandidate;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.List;

final class SystemTieEvidence {
    private SystemTieEvidence() {}

    static boolean wideWholeBarRail(byte[] gray, int width, float left, float firstY,
            float right, float lastY, float gap, int direction, float shoulder, float bow) {
        int radius = Math.round(gap * .27f);
        int step = Math.max(1, Math.round(gap * .18f));
        int end = Math.round(right - gap * .7f), samples = 0, contact = 0, dry = 0;
        for (int x = Math.round(left + gap * .7f); x <= end; x += step) {
            float t = (x - left) / (right - left);
            float index = t * FLAT_TIE_PROFILE.length - .5f;
            int at = Math.max(0, Math.min(FLAT_TIE_PROFILE.length - 2, (int) index));
            float shape = FLAT_TIE_PROFILE[at] + (index - at)
                    * (FLAT_TIE_PROFILE[at + 1] - FLAT_TIE_PROFILE[at]);
            int y = Math.round(firstY + t * (lastY - firstY) + direction * gap * (shoulder + bow * shape));
            int ink = 0;
            for (int dy = -radius; dy <= radius; dy++)
                if ((gray[(y + dy) * width + x] & 255) < 160) ink++;
            samples++;
            if (ink > 0 && ink <= Math.round(gap * .43f)) {
                contact++;
                dry = 0;
            } else if (++dry * step > .9f * gap) return false;
        }
        return samples >= 80 && contact >= samples * .955;
    }

    /** A displaced down-stem second can cap a low bow just above the upper staff rule. */
    static boolean hasDisplacedLowerChordTie(
            byte[] labels, byte[] gray, int width, int height,
            DetectedNote before, DetectedNote after, DetectedNote beforeMate, DetectedNote afterMate) {
        if (gray == null || labels == null || gray.length != labels.length
                || before.event().measureIndex() != after.event().measureIndex()
                || before.event().staffStep() != 9 || after.event().staffStep() != 9) return false;
        float gap = (before.staffGap() + after.staffGap()) * .5f;
        float span = after.head().centerX() - before.head().centerX();
        if (gap < 8 || span < gap * 3.3f || span > gap * 5.2f
                || Math.abs(after.head().centerY() - before.head().centerY()) > gap * .15f
                || !displacedUpperChordMember(before, beforeMate, gap)
                || !displacedUpperChordMember(after, afterMate, gap)) return false;
        int left = Math.max(before.head().maxX() + 1, Math.round(before.head().centerX() + gap));
        int right = Math.min(after.head().minX() - 1, Math.round(after.head().centerX() - gap));
        if (left < 0 || right >= width || right - left < gap * 1.5f) return false;
        float y = (before.head().centerY() + after.head().centerY()) * .5f;
        int top = Math.round(y);
        int upperRule = Math.round(y + gap * .5f);
        int minRule = upperRule - Math.round(gap * .12f);
        int maxRule = upperRule + Math.round(gap * .12f);
        if (top < 0 || maxRule >= height) return false;
        int darkest = 0;
        for (int row = minRule; row <= maxRule; row++) {
            int hits = 0;
            for (int x = left; x <= right; x++)
                if ((gray[row * width + x] & 255) <= 125) hits++;
            if (hits > darkest) {
                darkest = hits;
                upperRule = row;
            }
        }
        int count = right - left + 1;
        if (darkest < count * .9f || upperRule - top < 4) return false;
        int shoulder = count / 5, paper = 0;
        float[] sum = new float[3];
        int[] samples = new int[3];
        float priorY = Float.NaN;
        for (int x = left; x <= right; x++) {
            if ((gray[(upperRule - 1) * width + x] & 255) >= 205) paper++;
            int weight = 0, moment = 0, ink = 0;
            for (int row = top; row <= upperRule - 2; row++) {
                int dark = Math.max(0, 175 - (gray[row * width + x] & 255));
                if (dark > 0) ink++;
                weight += dark;
                moment += dark * row;
            }
            if (weight == 0 && (x == left || x == right)) continue;
            if (weight == 0 || ink > Math.ceil(gap * .3f)) return false;
            float ridgeY = moment / (float) weight;
            if (Float.isFinite(priorY) && Math.abs(ridgeY - priorY) > 1.6f) return false;
            priorY = ridgeY;
            int zone = x < left + shoulder ? 0 : x > right - shoulder ? 2 : 1;
            sum[zone] += ridgeY;
            samples[zone]++;
        }
        if (paper < count * .85f || samples[0] < 3 || samples[1] < 3 || samples[2] < 3) return false;
        float crest = sum[1] / samples[1];
        return crest - sum[0] / samples[0] >= gap * .10f
                && crest - sum[2] / samples[2] >= gap * .10f
                && hasDisplacedChordMateArc(labels, gray, width, height, beforeMate, afterMate, gap);
    }

    /** Keep the upper proof inside its own pitch band, away from the disputed lower arc. */
    private static boolean hasDisplacedChordMateArc(
            byte[] labels, byte[] gray, int width, int height,
            DetectedNote before, DetectedNote after, float gap) {
        float y = (before.head().centerY() + after.head().centerY()) * .5f;
        int x0 = Math.max(0, Math.round(before.head().centerX() + gap * .45f));
        int x1 = Math.min(width - 1, Math.round(after.head().centerX() - gap * .15f));
        int y0 = Math.max(0, (int) Math.floor(y - gap));
        int y1 = Math.min(height - 1, (int) Math.ceil(y + gap * .35f));
        int w = x1 - x0 + 1, h = y1 - y0 + 1;
        int left = Math.max(0, before.head().maxX() + 1 - x0);
        int right = Math.min(w - 1, after.head().minX() - 1 - x0);
        if (right - left < gap * 1.4f || h < 3) return false;
        byte[] ink = new byte[w * h], mask = new byte[w * h];
        for (int row = 0; row < h; row++) {
            int at = (y0 + row) * width + x0;
            System.arraycopy(gray, at, ink, row * w, w);
            System.arraycopy(labels, at, mask, row * w, w);
        }
        int inset = Math.round(gap * .35f);
        for (int a = left; a <= left + inset; a++)
            for (int b = right; b >= right - inset && b - a >= gap * 1.4f; b--)
                if (TieArcEvidence.hasContinuousTieArc(mask, ink, w, h, a, b, y - y0, gap,
                        null, 205, -1, true)) return true;
        return false;
    }

    private static boolean displacedUpperChordMember(DetectedNote lower, DetectedNote upper, float gap) {
        float displacement = upper.head().centerX() - lower.head().centerX();
        return upper.event().kind() == ScoreNoteEvent.Kind.PITCHED
                && upper.event().staffIndex() == lower.event().staffIndex()
                && upper.event().staffCount() == lower.event().staffCount()
                && upper.event().staffStep() == lower.event().staffStep() + 1
                && sameOnset(lower.event(), upper.event())
                && displacement >= gap * .7f && displacement <= gap * 1.6f
                && Math.abs(lower.head().centerY() - upper.head().centerY() - gap * .5f) <= gap * .22f;
    }

    static boolean hasRuleCrossingTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Staff> staffs,
            DetectedNote before,
            DetectedNote after) {
        if (gray == null
                || gray.length != labels.length
                || systemBreakTieCandidate(before, after, width)
                || before.event().staffIndex() != after.event().staffIndex()
                || before.event().staffCount() != after.event().staffCount()) return false;
        Staff first = staffForHead(labels, gray, width, height, staffs, before.head());
        if (first == null || first != staffForHead(labels, gray, width, height, staffs, after.head()))
            return false;
        float gap = (before.staffGap() + after.staffGap()) * .5f;
        int left = before.head().maxX() + 1, right = after.head().minX() - 1;
        if (gap < 8 || right - left > gap * 6) return false;
        float cy = (before.head().centerY() + after.head().centerY()) * .5f;
        int x0 = Math.max(0, (int) Math.floor(before.head().centerX() - gap * 2));
        int x1 = Math.min(width - 1, (int) Math.ceil(after.head().centerX() + gap * 2));
        int y0 = Math.max(0, (int) Math.floor(Math.min(first.top - gap, cy - gap * 3.2f)));
        int y1 =
                Math.min(
                        height - 1, (int) Math.ceil(Math.max(first.bottom + gap, cy + gap * 3.2f)));
        int w = x1 - x0 + 1, h = y1 - y0 + 1;
        if (w > gap * 11 || h > gap * 12) return false;
        byte[] raw = new byte[w * h], mask = new byte[w * h];
        for (int y = 0; y < h; y++) {
            System.arraycopy(gray, (y + y0) * width + x0, raw, y * w, w);
            System.arraycopy(labels, (y + y0) * width + x0, mask, y * w, w);
        }
        StaffPitchTrack track =
                StaffPitchTrack.forPrintedSlurs(
                        raw, w, h, first.top - y0, first.bottom - y0, first.gap);
        if (track == null
                || !track.verifiedAt(before.head().centerX() - x0)
                || !track.verifiedAt(after.head().centerX() - x0)
                || !LocalTieStaffAlignment.same(
                        track,
                        before.head().centerX() - x0,
                        before.head().centerY() - y0,
                        after.head().centerX() - x0,
                        after.head().centerY() - y0,
                        after.event().staffStep())) return false;
        // The complete outside contour has its own tapered, rounded component proof.
        if (((before.event().articulations() | after.event().articulations()) & NoteOrnament.GRACE) == 0
                && DetachedCompactTieRidge.proved(
                        mask,
                        raw,
                        w,
                        h,
                        new DetachedCompactTieRidge.Head(
                                before.head().minX() - x0,
                                before.head().maxX() - x0,
                                before.head().centerX() - x0,
                                before.head().centerY() - y0),
                        new DetachedCompactTieRidge.Head(
                                after.head().minX() - x0,
                                after.head().maxX() - x0,
                                after.head().centerX() - x0,
                                after.head().centerY() - y0),
                        after.event().staffStep(),
                        track)) return true;
        if (right - left < gap * 1.3f) return false;
        PrintedCurveRuleInk rule = new PrintedCurveRuleInk(mask, raw, w, h, 205, track);
        byte[] view = null;
        for (int x = left - x0; x <= right - x0; x++)
            for (int y = 0; y < h; y++) {
                int value = rule.sample(x, y), at = y * w + x;
                if (value != (raw[at] & 255)) {
                    if (view == null) view = raw.clone();
                    view[at] = (byte) value;
                }
            }
        return view != null
                && rule.corroboratedCrossing()
                && TieArcEvidence.hasPrintedTieArc(
                        mask,
                        view,
                        w,
                        h,
                        left - x0,
                        right - x0,
                        cy - y0,
                        gap,
                        true,
                        new TieFrame(track));
    }

    private static int previousSamePitch(List<DetectedNote> notes, int currentIndex, int width) {
        return previousSamePitch(notes, currentIndex, width, null, null, 0);
    }

    static int previousSamePitch(
            List<DetectedNote> notes,
            int currentIndex,
            int width,
            byte[] labels,
            byte[] gray,
            int height) {
        return previousSamePitch(notes, currentIndex, width, labels, gray, height, List.of());
    }

    private static int previousSamePitch(
            List<DetectedNote> notes,
            int currentIndex,
            int width,
            byte[] labels,
            byte[] gray,
            int height,
            List<Staff> staffs) {
        return previousSamePitch(notes, currentIndex, width, labels, gray, height, staffs, List.of());
    }

    static int previousSamePitch(
            List<DetectedNote> notes, int currentIndex, int width, byte[] labels, byte[] gray,
            int height, List<Staff> staffs, List<MixedStaffBrace.SystemPair> braces) {
        DetectedNote current = notes.get(currentIndex);

        if (current.event().kind() != ScoreNoteEvent.Kind.PITCHED) return -1;
        DetectedNote previousOnset = null;
        for (int index = currentIndex - 1; index >= 0; index--) {
            DetectedNote previous = notes.get(index);
            if (!ScoreTiePitchGuard.sameContinuingStaff(previous.event(), current.event())
                    && !MixedStaffBrace.continues(braces, previous.event(), current.event())) continue;
            if (previous.event().staffCount() != current.event().staffCount()
                    && !systemBreakTieCandidate(previous, current, width)) continue;
            if (current.event().measureIndex() - previous.event().measureIndex() > 1) break;
            if (samePrintedOnset(previous, current)) continue;

            boolean firstOnset = previousOnset == null;
            if (firstOnset) previousOnset = previous;
            // A held voice can bridge a barline while another voice keeps moving. Sustained
            // endpoints or opposing printed shafts prove that independent voice.

            if (previous.event().kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            // A held voice can bridge a barline while another voice keeps moving. Sustained
            // endpoints or opposing printed shafts prove that independent voice.
            if (!firstOnset
                    && !samePrintedOnset(previous, previousOnset)
                    && !(ScoreNoteTiming.hasIndependentSustain(previous.event())
                            && (previous.event().measureIndex() == current.event().measureIndex()
                                    || ScoreNoteTiming.hasIndependentSustain(current.event())))
                    && !independentTieVoice(notes, index, currentIndex, gray, width, height)) {
                // A closer attack of this pitch supersedes the older held note.
                // Do not stretch that old endpoint across a later melodic slur.
                if (previous.event().diatonicPitchIdentity() == current.event().diatonicPitchIdentity())
                    return -1;
                continue;
            }
            int measureDistance = current.event().measureIndex() - previous.event().measureIndex();
            if (measureDistance > 1) break;
            // An arc is only a tie when its endpoints are the same written pitch. Slurs can have
            // the identical curved shape, so never use the arc itself to bridge staff positions.
            if (previous.event().diatonicPitchIdentity() != current.event().diatonicPitchIdentity())
                continue;
            if (!firstOnset
                    && !samePrintedOnset(previous, previousOnset)
                    && !independentTieVoice(notes, index, currentIndex, gray, width, height)
                    && adjacentPrintedBeamVoice(
                            notes, previous, previousOnset, current, gray, width, height))
                return -1;
            if (measureDistance == 0
                    && current.event().positionInMeasure() - previous.event().positionInMeasure() > .68f
                    && !ScoreNoteTiming.hasIndependentSustain(previous.event())) continue;
            // A short meter can fill the preceding bar with a quarter or dotted quarter.
            // Its left-edge position does not rule out a tie: the returning printed arc
            // must still connect matching pitches at consecutive voice onsets.
            if (measureDistance == 1 && current.event().positionInMeasure() > .58f) continue;
            float gap = (previous.staffGap() + current.staffGap()) * .5f;
            if ((samePrintedOnset(previous, previousOnset)
                            || ScoreNoteTiming.hasIndependentSustain(previous.event())
                                    && ScoreNoteTiming.hasIndependentSustain(current.event()))
                    && (systemBreakTieCandidate(previous, current, width)
                            || TieArcEvidence.wideSystemTieCandidate(gray, width, height, previous, current)))
                return index;
            int horizontal = current.head().minX() - previous.head().maxX();
            // Compact engraved ties can start inside the head shoulders. Keep
            // those candidates for the raw returning-arc test, but never relax
            // semantic-only matching or merge overlapping/same-onset heads.
            // The two raster head centers can differ by one pixel after quantization.
            boolean compactPrintedCandidate =
                    gray != null
                            && labels != null
                            && gray.length == labels.length
                            && horizontal > 2
                            && (current.head().centerX() - previous.head().centerX() + 1 >= gap * 1.8f
                                    || shortBeamedTieCandidate(previous, current, gap, gray, width, height));
            boolean heldAcrossBar =
                    gray != null
                            && labels != null
                            && gray.length == labels.length
                            && measureDistance == 1
                            && ScoreNoteTiming.hasIndependentSustain(previous.event())
                            && ScoreNoteTiming.hasIndependentSustain(current.event())
                            && current.head().centerX() > previous.head().centerX();
            if (horizontal < gap * 1.3f && !compactPrintedCandidate
                    || horizontal > width * .34f && !heldAcrossBar) continue;
            // Quantization alone can occasionally put two heads near a step boundary in the same
            // bucket. A real repeated pitch remains within less than half a staff-space vertically.
            if (Math.abs(current.head().centerY() - previous.head().centerY()) > gap * .45f
                    && !verifiedTieStaffAlignment(
                            labels, gray, width, height, staffs, previous, current)
                    && !verifiedPrintedTieStaffAlignment(
                            labels, gray, width, height, staffs, previous, current)
                    && !LocalTieStaffAlignment.same(
                            labels,
                            gray,
                            width,
                            height,
                            previous.head().centerX(),
                            previous.head().centerY(),
                            previous.head().minX(),
                            previous.head().maxX(),
                            previous.staffGap(),
                            current.head().centerX(),
                            current.head().centerY(),
                            current.head().minX(),
                            current.head().maxX(),
                            current.staffGap(),
                            current.event().staffStep())) continue;
            return index;
        }
        return -1;
    }

    /** A complete shared beam fixes the current voice's immediately preceding attack. */
    private static boolean adjacentPrintedBeamVoice(
            List<DetectedNote> notes,
            DetectedNote older,
            DetectedNote before,
            DetectedNote after,
            byte[] gray,
            int width,
            int height) {
        if (gray == null
                || width < 3
                || height < 3
                || gray.length != (long) width * height
                || before.event().kind() != ScoreNoteEvent.Kind.PITCHED
                || after.event().kind() != ScoreNoteEvent.Kind.PITCHED
                || before.event().diatonicPitchIdentity() == after.event().diatonicPitchIdentity()
                || before.event().measureIndex() != after.event().measureIndex()
                || before.event().staffIndex() != after.event().staffIndex()
                || before.event().staffCount() != after.event().staffCount()
                || samePrintedOnset(before, after)) return false;
        int first = tieVoiceStemDirections(gray, width, height, before.head(), before.staffGap());
        int last = tieVoiceStemDirections(gray, width, height, after.head(), after.staffGap());
        if ((first != 1 && first != 2)
                || first != last
                || tieVoiceStemDirections(gray, width, height, older.head(), older.staffGap()) != first)
            return false;
        for (DetectedNote other : notes) {
            if (other == before || other == after) continue;
            if (other.event().staffIndex() == before.event().staffIndex()
                    && other.event().staffCount() == before.event().staffCount()
                    && (samePrintedOnset(other, before) || samePrintedOnset(other, after)))
                return false;
        }
        int[] a = StemAttachmentEvidence.attachedRawStem(gray, width, height, before.head(), before.staffGap());
        int[] b = StemAttachmentEvidence.attachedRawStem(gray, width, height, after.head(), after.staffGap());
        if (a == null || b == null || a[2] != (first == 1 ? -1 : 1) || b[2] != a[2]) return false;
        return PrintedSingleBeamPath.connects(
                gray, width, height, a, b, (before.staffGap() + after.staffGap()) * .5f);
    }

    /** Regional rules may align endpoints; the raw returning arc still owns the tie. */
    private static boolean verifiedTieStaffAlignment(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Staff> staffs,
            DetectedNote before,
            DetectedNote after) {
        if (staffs.isEmpty()
                || !ScoreNoteTiming.hasIndependentSustain(before.event())
                || !ScoreNoteTiming.hasIndependentSustain(after.event())) return false;
        Staff first = staffForHead(labels, gray, width, height, staffs, before.head());
        Staff last = staffForHead(labels, gray, width, height, staffs, after.head());
        return first != null
                && first == last
                && LocalTieStaffAlignment.same(
                        first.pitchTrack,
                        before.head().centerX(),
                        before.head().centerY(),
                        after.head().centerX(),
                        after.head().centerY(),
                        after.event().staffStep());
    }

    /** Opposing printed shafts keep a tied voice independent of other attacks. */
    private static boolean independentTieVoice(
            List<DetectedNote> notes,
            int previousIndex,
            int currentIndex,
            byte[] gray,
            int width,
            int height) {
        if (gray == null || gray.length != (long) width * height) return false;
        DetectedNote before = notes.get(previousIndex), after = notes.get(currentIndex);
        if (before.event().kind() != ScoreNoteEvent.Kind.PITCHED
                || after.event().kind() != ScoreNoteEvent.Kind.PITCHED
                || before.event().diatonicPitchIdentity() != after.event().diatonicPitchIdentity()
                || before.event().followingRestBeats() > 0
                || after.event().leadingRestBeats() > 0) return false;
        int directions =
                tieVoiceEndpointDirections(notes, previousIndex, gray, width, height)
                        & tieVoiceEndpointDirections(notes, currentIndex, gray, width, height);
        if (directions == 0) return false;
        boolean opposing = false;
        for (int i = previousIndex + 1; i < currentIndex; i++) {
            DetectedNote between = notes.get(i);
            if (!ScoreTiePitchGuard.sameContinuingStaff(before.event(), between.event())
                    || samePrintedOnset(before, between)
                    || samePrintedOnset(after, between)) continue;
            if (between.event().kind() == ScoreNoteEvent.Kind.PITCHED
                    && between.event().diatonicPitchIdentity()
                            == before.event().diatonicPitchIdentity()) return false;
            int shafts =
                    tieVoiceStemDirections(gray, width, height, between.head(), between.staffGap());
            if (shafts != 1 && shafts != 2) return false;
            directions &= ~shafts;
            if (directions == 0) return false;
            opposing = true;
        }
        return opposing;
    }

    private static int tieVoiceEndpointDirections(
            List<DetectedNote> notes, int index, byte[] gray, int width, int height) {
        var note = notes.get(index);
        var head = note.head();
        float gap = note.staffGap();
        int directions = tieVoiceStemDirections(gray, width, height, head, gap);
        for (int i = Math.max(0, index - 7); i < Math.min(notes.size(), index + 8); i++) {
            if (i == index) continue;
            var sibling = notes.get(i);
            var other = sibling.head();
            float separation = head.centerY() - other.centerY();
            if (Math.abs(separation) < gap * .6f || Math.abs(separation) > gap * 3
                    || sibling.event().staffIndex() != note.event().staffIndex()
                    || sibling.event().staffCount() != note.event().staffCount()
                    || sibling.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || sibling.event().beamCount() != note.event().beamCount()
                    || sibling.event().unbeamedDurationBeats() != note.event().unbeamedDurationBeats()
                    || sibling.event().augmentationDots() != note.event().augmentationDots()
                    || !samePrintedOnset(note, sibling)) continue;
            int direction = separation > 0 ? 1 : -1;
            int bit = direction < 0 ? 1 : 2;
            if ((directions & bit) != 0) continue;
            int a = direction < 0 ? head.maxX() : head.minX();
            int b = direction < 0 ? other.maxX() : other.minX();
            int margin = Math.round(gap * .25f);
            int start = Math.round(other.centerY());
            int through = Math.round(Math.abs(separation) + gap * .55f);
            for (int x = Math.max(1, Math.max(a, b) - margin);
                    x <= Math.min(width - 2, Math.min(a, b) + margin); x++) {
                int distance = tieVoiceShaftDistance(gray, width, height, x, start, direction, gap);
                if (distance >= Math.max(through, Math.round(gap * 2.3f))) {
                    directions |= bit;
                    break;
                }
            }
        }
        return directions;
    }

    /** A shared chord column can have two shafts; the longest one does not own both voices. */
    private static int tieVoiceStemDirections(
            byte[] gray, int width, int height, Component head, float gap) {
        int directions = 0;
        for (int direction : new int[] {-1, 1}) {
            int edge = direction < 0 ? head.maxX() : head.minX();
            for (int x = Math.max(1, edge - Math.round(gap * .3f));
                    x <= Math.min(width - 2, edge + Math.round(gap * .3f));
                    x++) {
                if (tieVoiceShaftDistance(gray, width, height, x, Math.round(head.centerY()),
                                direction, gap) >= Math.round(gap * 2.3f))
                    directions |= direction < 0 ? 1 : 2;
            }
        }
        return directions;
    }

    private static int tieVoiceShaftDistance(
            byte[] gray, int width, int height, int x, int start, int direction, float gap) {
        int blank = 0, end = 0, maxBlank = Math.max(1, Math.round(gap * .16f));
        for (int d = 0; d < Math.round(gap * 4); d++) {
            int y = start + direction * d;
            if (y < 0 || y >= height) break;
            if ((gray[y * width + x] & 255) < 170) {
                end = d;
                blank = 0;
            } else if (++blank > maxBlank) break;
        }
        return end;
    }

    static boolean samePrintedOnset(DetectedNote first, DetectedNote second) {
        if (sameOnset(first.event(), second.event())) return true;
        float gap = (first.staffGap() + second.staffGap()) * .5f;
        return first.event().measureIndex() == second.event().measureIndex()
                && first.event().staffIndex() == second.event().staffIndex()
                && first.event().staffCount() == second.event().staffCount()
                && (first.event().kind() == ScoreNoteEvent.Kind.PITCHED
                                && second.event().kind() == ScoreNoteEvent.Kind.PITCHED
                        ? first.event().diatonicPitchIdentity()
                                != second.event().diatonicPitchIdentity()
                        : first.event().staffStep() != second.event().staffStep())
                && (first.head().maxX() - first.head().minX() + 1 >= gap * .7f
                                && second.head().maxX() - second.head().minX() + 1 >= gap * .7f
                        || Math.max(
                                                first.head().maxX() - first.head().minX() + 1,
                                                second.head().maxX() - second.head().minX() + 1)
                                        >= gap * .7f
                                && Math.min(first.head().maxX(), second.head().maxX())
                                                - Math.max(first.head().minX(), second.head().minX())
                                                + 1
                                        >= gap * .3f)
                && Math.abs(first.head().centerX() - second.head().centerX()) <= gap * .7f;
    }

    private static boolean sameOnset(ScoreNoteEvent first, ScoreNoteEvent second) {
        return first.measureIndex() == second.measureIndex()
                && Math.abs(first.positionInMeasure() - second.positionInMeasure()) <= .018f;
    }

    static TieFrame verifiedTieFrame(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Staff> staffs,
            DetectedNote before,
            DetectedNote after) {
        if (staffs.isEmpty()) return null;
        Staff first = staffForHead(labels, gray, width, height, staffs, before.head());
        Staff last = staffForHead(labels, gray, width, height, staffs, after.head());
        if (first == null
                || first != last
                || !LocalTieStaffAlignment.same(
                        first.pitchTrack,
                        before.head().centerX(),
                        before.head().centerY(),
                        after.head().centerX(),
                        after.head().centerY(),
                        after.event().staffStep())) return null;
        return new TieFrame(first.pitchTrack);
    }

    /** Complementary complete bows, owned by independently proved physical rows. */
    static boolean verifiedSystemTieContinuation(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Staff> staffs,
            DetectedNote before,
            DetectedNote after) {
        if (!systemBreakTieCandidate(before, after, width) || staffs.isEmpty()) return false;
        Staff first = staffForHead(labels, gray, width, height, staffs, before.head());
        Staff last = staffForHead(labels, gray, width, height, staffs, after.head());
        if (first == null
                || last == null
                || first == last
                || !LocalTieStaffAlignment.same(
                        first.pitchTrack,
                        before.head().centerX(),
                        before.head().centerY(),
                        before.head().centerX(),
                        before.head().centerY(),
                        before.event().staffStep())
                || !LocalTieStaffAlignment.same(
                        last.pitchTrack,
                        after.head().centerX(),
                        after.head().centerY(),
                        after.head().centerX(),
                        after.head().centerY(),
                        after.event().staffStep())) return false;
        for (int side : new int[] {-1, 1})
            if (VerifiedStaffTieRidge.provedSystemEnd(
                            labels,
                            gray,
                            width,
                            height,
                            before.head().minX(),
                            before.head().maxX(),
                            before.head().centerX(),
                            before.head().centerY(),
                            before.staffGap(),
                            before.event().staffStep(),
                            first.pitchTrack,
                            true,
                            side)
                    && VerifiedStaffTieRidge.provedSystemEnd(
                            labels,
                            gray,
                            width,
                            height,
                            after.head().minX(),
                            after.head().maxX(),
                            after.head().centerX(),
                            after.head().centerY(),
                            after.staffGap(),
                            after.event().staffStep(),
                            last.pitchTrack,
                            false,
                            side)) return true;
        return false;
    }

    /**
     * Sloped short endpoints require both proved rule phase and the complete original-pixel arc.
     */
    private static boolean verifiedPrintedTieStaffAlignment(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Staff> staffs,
            DetectedNote before,
            DetectedNote after) {
        TieFrame frame = verifiedTieFrame(labels, gray, width, height, staffs, before, after);
        return frame != null && TieArcEvidence.hasTieArc(labels, gray, width, height, before, after, frame);
    }

    static boolean shortBeamedTieCandidate(DetectedNote first, DetectedNote last, float gap,
            byte[] gray, int width, int height) {
        var a = first.event();
        var b = last.event();
        if (a.measureIndex() != b.measureIndex()
                || a.staffIndex() != b.staffIndex()
                || a.staffCount() != b.staffCount()
                || a.diatonicPitchIdentity() != b.diatonicPitchIdentity()
                || a.beamCount() != 2 || b.beamCount() != 2
                || last.head().minX() <= first.head().maxX() + 2
                || last.head().centerX() - first.head().centerX() + 1 < gap * 1.65f
                || Math.abs(last.head().centerY() - first.head().centerY()) > gap * .15f) return false;
        int direction = tieVoiceStemDirections(gray, width, height, first.head(), gap);
        return (direction == 1 || direction == 2)
                && direction == tieVoiceStemDirections(gray, width, height, last.head(), gap);
    }

    static final float[] FLAT_TIE_PROFILE = TieArcEvidence.flatTieProfile();
}
