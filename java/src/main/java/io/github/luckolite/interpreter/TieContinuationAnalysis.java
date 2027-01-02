// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.GraceNoteOwnership.sameGraceVoice;
import static io.github.luckolite.interpreter.HollowHeadEvidence.hasOpenCenter;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;
import static io.github.luckolite.interpreter.StaffHeadAssignment.staffForHead;
import static io.github.luckolite.interpreter.SystemTieEvidence.samePrintedOnset;
import static io.github.luckolite.interpreter.SystemTieEvidence.verifiedTieFrame;
import static io.github.luckolite.interpreter.TieArcEvidence.hasTieArc;
import static io.github.luckolite.interpreter.TieArcEvidence.systemBreakTieCandidate;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class TieContinuationAnalysis {
    private TieContinuationAnalysis() {}

    /**
     * A printed slur may connect two heads at the same staff step while an explicit accidental
     * changes the sounding pitch. Such an arc is not a tie.
     */
    static List<ScoreNoteEvent> withoutPitchChangedTies(
            List<ScoreNoteEvent> notes, List<ScoreKeyChange> keys, boolean[] printedAccidental) {
        if (keys.isEmpty()) return notes;
        if (printedAccidental.length != notes.size())
            throw new IllegalArgumentException("Note evidence mismatch");
        List<ScoreNoteEvent> result = new ArrayList<>(notes);
        for (int i = 0; i < notes.size(); i++) {
            ScoreNoteEvent current = notes.get(i);
            if (current.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            if (!printedAccidental[i]
                    || !current.tiedFromPrevious()
                    || current.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            int currentAcc = resolvedTieAccidental(current, keys);
            if (currentAcc == Integer.MIN_VALUE) continue;
            boolean prior = false, matching = false;
            for (int j = i - 1; j >= 0; j--) {
                ScoreNoteEvent candidate = notes.get(j);
                if (current.measureIndex() - candidate.measureIndex() > 1) break;
                if (candidate.kind() != ScoreNoteEvent.Kind.PITCHED
                        || candidate.staffIndex() != current.staffIndex()
                        || candidate.staffCount() != current.staffCount()
                        || candidate.diatonicPitchIdentity() != current.diatonicPitchIdentity())
                    continue;
                prior = true;
                if (resolvedTieAccidental(candidate, keys) == currentAcc) {
                    matching = true;
                    break;
                }
            }
            if (!prior || matching) continue;
            result.set(i, current.withoutIncomingTie());
        }
        return result;
    }

    static int resolvedTieAccidental(ScoreNoteEvent note, List<ScoreKeyChange> keys) {

        if (note.kind() != ScoreNoteEvent.Kind.PITCHED) return Integer.MIN_VALUE;
        if (note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
            return ScoreNoteEvent.accidentalSemitones(note.writtenAccidental());
        Integer fifths = null;
        for (ScoreKeyChange key : keys)
            if (key.measureIndex() <= note.measureIndex()) fifths = key.fifths();
        if (fifths == null) return Integer.MIN_VALUE;
        int letter = Math.floorMod(note.diatonicPitchIdentity(), 7);
        int[] order = fifths >= 0 ? TieKeyOrder.SHARPS : TieKeyOrder.FLATS;
        for (int k = 0; k < Math.min(7, Math.abs(fifths)); k++)
            if (order[k] == letter) return fifths > 0 ? 1 : -1;
        return 0;
    }

    /** A high, detached bow above a repeated chord top can articulate two different harmonies. */
    private static boolean detachedSlurOverChangingChords(
            byte[] gray, byte[] raw, byte[] labels, int width, int height, List<Staff> staffs,
            List<DetectedNote> notes, int previousIndex, int currentIndex) {
        if (!sameRaster(gray, raw) || staffs.isEmpty()) return false;
        var a = notes.get(previousIndex);
        var b = notes.get(currentIndex);
        var before = a.event();
        var after = b.event();
        float gap = a.staffGap(), span = b.head().centerX() - a.head().centerX();
        if (!sameGraceVoice(a, b) || before.beamCount() != 1 || after.beamCount() != 1
                || before.augmentationDots() != 1 || after.augmentationDots() != 1
                || gap < 10 || gap > 26 || span < gap * 3.8f || span > gap * 5.8f
                || Math.abs(a.head().centerY() - b.head().centerY()) > gap * .12f) return false;
        int left = dottedLowerChordPitch(notes, previousIndex, gap);
        int right = dottedLowerChordPitch(notes, currentIndex, gap);
        if (left == Integer.MIN_VALUE || right == Integer.MIN_VALUE || left == right) return false;
        Staff staff = staffForHead(labels, gray, width, height, staffs, a.head());
        if (staff == null || staff != staffForHead(labels, gray, width, height, staffs, b.head())) return false;
        StaffPitchTrack track = staff.pitchTrack;
        if (track == null || !track.verifiedAt(a.head().centerX()) || !track.verifiedAt(b.head().centerX()))
            track = StaffPitchTrack.forPrintedSlurs(raw, width, height, staff.top, staff.bottom, gap);
        return highDetachedChordBow(gray, width, height, track, a, b, gap)
                && highDetachedChordBow(raw, width, height, track, a, b, gap);
    }

    private static int dottedLowerChordPitch(List<DetectedNote> notes, int index, float gap) {
        var a = notes.get(index);
        for (int i = Math.max(0, index - 3); i < Math.min(notes.size(), index + 4); i++) {
            var other = notes.get(i);
            var event = other.event();
            float y = other.head().centerY() - a.head().centerY();
            if (y >= gap * .75f && y <= gap * 2.35f
                    && Math.abs(other.head().centerX() - a.head().centerX()) <= gap * .22f
                    && sameGraceVoice(a, other) && event.kind() == ScoreNoteEvent.Kind.PITCHED
                    && event.beamCount() == 1 && event.augmentationDots() == 1)
                return event.diatonicPitchIdentity();
        }
        return Integer.MIN_VALUE;
    }

    private static boolean highDetachedChordBow(
            byte[] gray, int width, int height, StaffPitchTrack track,
            DetectedNote a, DetectedNote b, float gap) {
        var bow = DetachedPrintedBow.above(gray, width, height, track,
                a.head().centerX(), a.head().centerY(), b.head().centerX(), b.head().centerY(), gap);
        if (bow == null || bow.bendInGaps() < .66f
                || Math.abs(bow.start().x() - a.head().centerX()) > gap * .20f
                || Math.abs(bow.end().x() - b.head().centerX()) > gap * .20f
                || a.head().centerY() - bow.start().y() < gap * .77f
                || b.head().centerY() - bow.end().y() < gap * .77f) return false;
        return DetachedPrintedBow.phrase(gray, width, height, track,
                a.head().centerX(), a.head().centerY(), b.head().centerX(), b.head().centerY(), gap, 1, 130) == null;
    }

    private static boolean largerBowOwnsRepeatedSharp(byte[] gray, byte[] original,
            int width, int height, byte[] labels, List<Staff> staffs, List<DetectedNote> notes,
            int rightOfRepeat) {
        if (gray == original || staffs.isEmpty()) return false;
        var a = notes.get(rightOfRepeat - 1);
        var b = notes.get(rightOfRepeat);
        if (a.event().writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                || b.event().writtenAccidental() != a.event().writtenAccidental()
                || a.event().measureIndex() != b.event().measureIndex()
                || a.event().diatonicPitchIdentity() != b.event().diatonicPitchIdentity()
                || !sameGraceVoice(a, b)) return false;
        var staff = staffForHead(labels, gray, width, height, staffs, a.head());
        if (staff == null || staff != staffForHead(labels, gray, width, height, staffs, b.head())) return false;
        float gap = a.staffGap();
        var left = rightOfRepeat > 1 ? notes.get(rightOfRepeat - 2) : null;
        var right = rightOfRepeat + 1 < notes.size() ? notes.get(rightOfRepeat + 1) : null;
        boolean extendsLeft = phraseNeighbor(left, a, gap);
        boolean extendsRight = phraseNeighbor(right, b, gap);
        if (!extendsLeft && !extendsRight) return false;
        var track = staff.pitchTrack;
        if (track == null || !track.verifiedAt(a.head().centerX()) || !track.verifiedAt(b.head().centerX()))
            track = StaffPitchTrack.forPrintedSlurs(original, width, height, staff.top, staff.bottom, gap);
        if (track == null || bowAbove(original, width, height, track, a, b, gap)) return false;
        return extendsLeft && bowAbove(gray, width, height, track, left, b, gap)
                    && bowAbove(original, width, height, track, left, b, gap)
                || extendsRight && bowAbove(gray, width, height, track, a, right, gap)
                    && bowAbove(original, width, height, track, a, right, gap);
    }

    private static boolean phraseNeighbor(DetectedNote neighbor, DetectedNote repeat, float gap) {
        return neighbor != null && sameGraceVoice(neighbor, repeat)
                && neighbor.event().measureIndex() == repeat.event().measureIndex()
                && neighbor.event().kind() == ScoreNoteEvent.Kind.PITCHED
                && Math.abs(neighbor.head().centerX() - repeat.head().centerX()) >= 1.3f * gap
                && Math.abs(neighbor.head().centerX() - repeat.head().centerX()) <= 3.3f * gap
                && neighbor.event().diatonicPitchIdentity() != repeat.event().diatonicPitchIdentity();
    }

    private static boolean bowAbove(byte[] gray, int width, int height, StaffPitchTrack track,
            DetectedNote left, DetectedNote right, float gap) {
        return DetachedPrintedBow.above(gray, width, height, track, left.head().centerX(),
                left.head().centerY(), right.head().centerX(), right.head().centerY(), gap) != null;
    }

    private static boolean tieSurvivesOwnedFlatMask(byte[] labels, byte[] gray, int width, int height,
            List<Staff> staffs, DetectedNote previous, DetectedNote current, int[] flatInk) {
        byte[] isolated = gray.clone();
        for (int pixel : flatInk) isolated[pixel] = (byte) 255;
        var frame = verifiedTieFrame(labels, isolated, width, height, staffs, previous, current);
        return TieArcEvidence.hasTieArc(labels, isolated, width, height, previous, current, frame)
                || SystemTieEvidence.hasRuleCrossingTieArc(labels, isolated, width, height, staffs, previous, current)
                || retryWiderTieShoulders(labels, isolated, width, height, previous, current, frame);
    }

    private static int witnessedLedgerQuarterSource(List<DetectedNote> notes, int index, Component witness) {
        if (witness == null) return -1;
        var current = notes.get(index).event();
        for (int i = index - 1; i >= 0; i--) {
            var prior = notes.get(i);
            var event = prior.event();
            if (event.measureIndex() != current.measureIndex()) break;
            if (event.staffIndex() == current.staffIndex() && event.staffStep() == current.staffStep()
                    && event.kind() == ScoreNoteEvent.Kind.PITCHED)
                return prior.head() == witness && event.clefBottomDiatonic() == current.clefBottomDiatonic() ? i : -1;
        }
        return -1;
    }

    // A staff line can join two detached dots into an apparent tie.
    // Require isolated ink at both attacks and white space on both sides
    // of each dot, in the working image and the original exposure.
    static boolean detachedSpaceDot(byte[] prepared, byte[] original, int w, int h,
            float x, float y, float gap) {
        if (prepared == null || original == null || original == prepared || !(gap >= 8 && gap <= 24)
                || original.length != (long) w * h || prepared.length != original.length
                || x < gap || x + gap >= w || y < gap || y + 2 * gap >= h) return false;
        int rim = Math.round(.42f * gap), radius = Math.round(.18f * gap);
        int run = 0;
        for (int row = Math.round(y + .82f * gap); row <= y + 1.29f * gap; row++) {
            int p = row * w + Math.round(x);
            if ((prepared[p-rim] & 255) > 198 && (prepared[p+rim] & 255) > 198
                    && (original[p-rim] & 255) > 158 && (original[p+rim] & 255) > 158) {
                boolean ink = false;
                for (int k = -radius; k <= radius; k++) {
                    if ((prepared[p+k] & 255) < 130 && (original[p+k] & 255) < 130) {
                        ink = true;
                        break;
                    }
                }
                if (ink) {
                    if (++run >= Math.max(2, Math.round(.2f * gap))) return true;
                    continue;
                }
            }
            run = 0;
        }
        return false;
    }

    // A tie can have two dark, dot-like ends. Its bow crosses the space
    // between them, even when its lowest edge touches the staff rule.
    static boolean clearDotInterval(byte[] prepared, byte[] original, int width,
            float x1, float y1, float x2, float y2, float gap) {
        int left = Math.round(x1 + (x2 - x1) * .32f);
        int right = Math.round(x2 - (x2 - x1) * .32f);
        float center = (y1 + y2) * .5f;
        for (int row = Math.round(center + .78f * gap); row <= Math.round(center + 1.25f * gap); row++) {
            for (int x = left; x <= right; x++) {
                int p = row * width + x;
                if ((prepared[p] & 255) < 155 || (original[p] & 255) < 136) return false;
            }
        }
        return true;
    }

    private static List<DetectedNote> markTieContinuations(
            byte[] labels, byte[] gray, int width, int height, List<DetectedNote> source) {
        return markTieContinuations(labels, gray, width, height, source, List.of());
    }

    private static List<DetectedNote> markTieContinuations(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> source,
            List<Staff> staffs) {
        return markTieContinuations(labels, gray, width, height, source, staffs, gray, gray, Map.of());
    }

    private static List<DetectedNote> markTieContinuations(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> source,
            List<Staff> staffs,
            byte[] guideGray,
            byte[] annotationGray,
            Map<Component, Component> ledgerQuarterTies) {
        return markTieContinuations(labels, gray, width, height, source,
                staffs, guideGray, annotationGray, ledgerQuarterTies, null, Map.of(), null);
    }

    private static List<DetectedNote> markTieContinuations(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> source,
            List<Staff> staffs,
            byte[] guideGray,
            byte[] annotationGray,
            Map<Component, Component> ledgerQuarterTies,
            Map<Component, Component> tieSources,
            Map<Component, int[]> recoveredThirdFlatMasks,
            Map<Component, Component> changingStaffTieSources) {
        return markTieContinuations(labels, gray, width, height, source, staffs, guideGray, annotationGray,
                ledgerQuarterTies, tieSources, recoveredThirdFlatMasks, changingStaffTieSources, List.of());
    }

    static List<DetectedNote> markTieContinuations(
            byte[] labels, byte[] gray, int width, int height, List<DetectedNote> source,
            List<Staff> staffs, byte[] guideGray, byte[] annotationGray,
            Map<Component, Component> ledgerQuarterTies, Map<Component, Component> tieSources,
            Map<Component, int[]> recoveredThirdFlatMasks,
            Map<Component, Component> changingStaffTieSources, List<MixedStaffBrace.SystemPair> braces) {
        List<DetectedNote> result = new ArrayList<>(source);
        var accepted = new ArrayList<OwnedPrintedTie>();
        AccidentalState.isolatedOctaveFlags(result, guideGray, annotationGray, width, height);
        restoreDisplacedOpeningTiePitches(labels, gray, width, height, staffs, result);
        List<DetectedNote> printedGeometry = null;
        int[] detachedMarks = null;
        int[] systemPredecessors = new int[result.size()];
        java.util.Arrays.fill(systemPredecessors, -1);
        for (int currentIndex = 1; currentIndex < result.size(); currentIndex++) {
            DetectedNote current = result.get(currentIndex);
            if (current.event().kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            int previousIndex = witnessedLedgerQuarterSource(result, currentIndex, ledgerQuarterTies.get(current.head()));
            boolean printedLedgerTie = previousIndex >= 0;
            if (!printedLedgerTie)
                previousIndex = SystemTieEvidence.previousSamePitch(result, currentIndex, width, labels, gray, height, staffs, braces);
            boolean bracedSystemTie = false;
            if (!braces.isEmpty() && previousIndex >= 0
                    && MixedStaffBrace.continues(braces, result.get(previousIndex).event(), current.event())) {
                bracedSystemTie = hasTieArc(labels, gray, width, height, result.get(previousIndex), current);
                if (!bracedSystemTie) previousIndex = -1;
            }
            boolean repeatedSustainTie = false;
            if (previousIndex < 0) {
                previousIndex = tiedSustainBeforeOpposedRepeat(labels, gray, annotationGray,
                        width, height, result, currentIndex);
                repeatedSustainTie = previousIndex >= 0;
            }
            boolean tied = printedLedgerTie
                    || bracedSystemTie
                    || repeatedSustainTie
                    || previousIndex >= 0
                            && TieArcEvidence.hasTieArc(
                                    labels,
                                    gray,
                                    width,
                                    height,
                                    result.get(previousIndex),
                                    current,
                                    verifiedTieFrame(
                                            labels,
                                            gray,
                                            width,
                                            height,
                                            staffs,
                                            result.get(previousIndex),
                                            current));
            if (!tied && previousIndex >= 0)
                tied =
                        SystemTieEvidence.verifiedSystemTieContinuation(
                                labels,
                                gray,
                                width,
                                height,
                                staffs,
                                result.get(previousIndex),
                                current);
            if (!tied && previousIndex >= 0 && !staffs.isEmpty())
                tied =
                        SystemTieEvidence.hasRuleCrossingTieArc(
                                labels,
                                gray,
                                width,
                                height,
                                staffs,
                                result.get(previousIndex),
                                current);
            // Semantic staff fragments can compress one system's scale. A
            // separately proved local five-rule track may restore only a
            // two-ended system-break tie; ordinary candidates keep their frame.
            if (!tied && !staffs.isEmpty() && current.head().centerX() < width * .35f) {
                if (printedGeometry == null)
                    printedGeometry =
                            printedTieGeometry(labels, gray, width, height, source, staffs);
                int candidate =
                        SystemTieEvidence.previousSamePitch(
                                printedGeometry, currentIndex, width, labels, gray, height);
                if (candidate >= 0) {
                    DetectedNote before = printedGeometry.get(candidate),
                            after = printedGeometry.get(currentIndex);
                    tied =
                            systemBreakTieCandidate(before, after, width)
                                    // A system break ignores the local frame. Retry only when
                                    // printed geometry changed either endpoint of the failed proof.
                                    && (candidate != previousIndex
                                            || !before.equals(result.get(previousIndex))
                                            || !after.equals(current))
                                    && hasTieArc(labels, gray, width, height, before, after);
                    if (tied) previousIndex = candidate;
                }
            }
            // System-break proof ignores shoulder extension and already ran for this pair.
            if (!tied
                    && previousIndex >= 0
                    && !systemBreakTieCandidate(result.get(previousIndex), current, width)
                    && retryWiderTieShoulders(
                            labels,
                            gray,
                            width,
                            height,
                            result.get(previousIndex),
                            current,
                            verifiedTieFrame(
                                    labels,
                                    gray,
                                    width,
                                    height,
                                    staffs,
                                    result.get(previousIndex),
                                    current))) tied = true;
            if (!tied && previousIndex >= 0 && previousIndex + 1 < currentIndex
                    && currentIndex + 1 < result.size())
                tied = SystemTieEvidence.hasDisplacedLowerChordTie(labels, gray, width, height,
                        result.get(previousIndex), current, result.get(previousIndex + 1), result.get(currentIndex + 1))
                        || lowerSustainedDyadTie(labels, guideGray, annotationGray, width, height, staffs,
                                result.get(previousIndex), current,
                                result.get(previousIndex + 1), result.get(currentIndex + 1));
            if (!tied && previousIndex >= 0)
                tied = hasDetachedLowestChordTie(
                        guideGray, annotationGray, width, height, result, previousIndex, currentIndex);
            if (!tied && previousIndex >= 0)
                tied = detachedFirstSpaceChordTie(labels, guideGray, annotationGray, width, height,
                        result, previousIndex, currentIndex);
            if (!tied && previousIndex >= 0)
                tied = quarterToHollowChordTie(labels, guideGray, annotationGray, width, height,
                        result.get(previousIndex), current, result, currentIndex);
            if (!tied && previousIndex >= 0)
                tied = longReturningHeldTie(labels, guideGray, annotationGray, width, height,
                        result.get(previousIndex), current);
            if (!tied && previousIndex >= 0)
                tied = longHalfToBeamedTie(labels, guideGray, annotationGray, width, height,
                        result.get(previousIndex), current);
            if (!tied) {
                int proved = longWholeBarTie(guideGray, annotationGray, width, height, result, currentIndex);
                if (proved < 0)
                    proved = repeatedQuarterVoiceTie(
                            labels, guideGray, annotationGray, width, height, result, currentIndex);
                if (proved < 0)
                    proved = inclinedHeldTie(labels, guideGray, annotationGray, width, height, result, currentIndex);
                if (proved >= 0) {
                    previousIndex = proved;
                    tied = true;
                }
            }
            if (tied && previousIndex >= 0) {
                var previous = result.get(previousIndex);
                if (!printedLedgerTie && previous.event().measureIndex()==current.event().measureIndex()
                        && previous.event().beamCount()==1 && current.event().beamCount()==0
                        && current.event().staffCount()==2 && current.event().staffStep()==previous.event().staffStep()
                        && flatBreak(guideGray,annotationGray,width,height,previous.head().centerX(),
                                previous.head().centerY(),current.head().centerX(),current.staffGap())
                        && result.subList(Math.max(0,currentIndex-4),Math.min(result.size(),currentIndex+5))
                                .stream().anyMatch(n -> n.event().measureIndex()==current.event().measureIndex()
                                    && n.event().staffIndex()==current.event().staffIndex()
                                    && n.event().staffStep()==current.event().staffStep()-2
                                    && n.event().writtenAccidental()==-1
                                    && Math.abs(n.head().centerX()-current.head().centerX())<.22f*current.staffGap())) continue;
                var ownedFlat = recoveredThirdFlatMasks.get(current.head());
                if (ownedFlat != null && gray != null && !printedLedgerTie
                        && previous.event().measureIndex() == current.event().measureIndex()
                        && !tieSurvivesOwnedFlatMask(labels, gray, width, height, staffs, previous, current, ownedFlat))
                    continue;
                float gap = (previous.staffGap() + current.staffGap()) * .5f;

                if (!printedLedgerTie && current.event().measureIndex() == previous.event().measureIndex()
                        && Math.abs(previous.head().centerY() - current.head().centerY()) <= .18f * gap
                        && HairpinTieGuard.onlyHairpin(guideGray, annotationGray, width, height,
                                previous.head().centerX(), current.head().centerX(),
                                (previous.head().centerY() + current.head().centerY()) * .5f, gap)) continue;
                if (current.event().measureIndex() == previous.event().measureIndex() + 1
                        && current.event().staffStep() >= 14 && previous.event().staffStep() >= 14
                        && Math.abs(previous.head().centerY() - current.head().centerY()) <= .18f * gap) {
                    float center = (previous.head().centerY() + current.head().centerY()) * .5f;
                    float left = previous.head().centerX(), right = current.head().centerX();
                    if (PeakedTieGuide.isOnlyGuide(guideGray, width, height, left, right, center, gap)
                            && (annotationGray == null || annotationGray == guideGray
                                || PeakedTieGuide.isOnlyGuide(annotationGray, width, height, left, right, center, gap)))
                        continue;
                }
                if (!printedLedgerTie && current.event().measureIndex() == previous.event().measureIndex()
                        && previous.event().beamCount() == 1 && current.event().beamCount() > 0
                        && previous.event().augmentationDots() == 1 && current.event().augmentationDots() == 0
                        && Math.abs(current.head().centerY() - previous.head().centerY()) <= gap * .16f
                        && ShadedCompactTieRidge.separatedPair(guideGray, annotationGray, width, height,
                                previous.head().centerX(), previous.head().centerY(), current.head().centerX(),
                                previous.event().staffStep(), gap)
                        && result.stream().anyMatch(other -> other.event().staffIndex() == previous.event().staffIndex()
                                && other.event().measureIndex() == previous.event().measureIndex()
                                && other.event().staffStep() == previous.event().staffStep() + 1
                                && Math.abs(other.head().centerX() - previous.head().centerX()) < gap * 1.4f
                                && Math.abs(other.head().centerY() - previous.head().centerY() + .5f * gap) < .25f * gap))
                    continue;
                if (!printedLedgerTie && current.event().measureIndex() == previous.event().measureIndex()
                        && previous.event().beamCount() > 0
                        && previous.event().augmentationDots() == 1 && current.event().augmentationDots() == 0
                        && current.head().centerX() - previous.head().centerX() <= gap * 3.35f
                        && Math.abs(current.head().centerY() - previous.head().centerY()) <= gap * .16f) {
                    var frame = verifiedTieFrame(labels, gray, width, height, staffs, previous, current);
                    if (frame != null && ShadedCompactTieRidge.isSeparatedAugmentationDot(
                            guideGray, annotationGray, width, height, previous.head().centerX(),
                            previous.head().centerY(), current.head().centerX(), previous.head().maxX() + 1,
                            current.head().minX() - 1, gap, frame.track())) continue;
                }
                if (!printedLedgerTie && previous.event().measureIndex() == current.event().measureIndex()
                        && previous.event().beamCount() >= 2 && current.event().beamCount() >= 2
                        && previous.event().stemDirection() >= 0 && current.event().stemDirection() >= 0
                        && previous.event().staffStep() == current.event().staffStep()
                        && (current.event().staffStep() & 1) != 0
                        && current.head().centerX() - previous.head().centerX() >= 1.5f * gap
                        && current.head().centerX() - previous.head().centerX() <= 3.4f * gap
                        && Math.abs(previous.head().centerY() - current.head().centerY()) < .28f * gap
                        && detachedSpaceDot(guideGray, annotationGray, width, height,
                                previous.head().centerX(), previous.head().centerY(), gap)
                        && detachedSpaceDot(guideGray, annotationGray, width, height,
                                current.head().centerX(), current.head().centerY(), gap)
                        && clearDotInterval(guideGray, annotationGray, width,
                                previous.head().centerX(), previous.head().centerY(),
                                current.head().centerX(), current.head().centerY(), gap)) continue;
                // Both independently owned detached marks retain two attacks on every tie path.
                if (detachedMarks == null) {
                    List<NoteArticulationDetector.Anchor> tieAnchors = new ArrayList<>();
                    for (DetectedNote note : source) {
                        Staff owner = staffForHead(labels, gray, width, height, staffs, note.head());
                        tieAnchors.add(
                                new NoteArticulationDetector.Anchor(
                                        note.head().centerX(),
                                        note.head().centerY(),
                                        note.staffGap(),
                                        owner == null ? -1 : staffs.indexOf(owner),
                                        owner == null ? null : owner.pitchTrack));
                    }
                    detachedMarks =
                            NoteArticulationDetector.detect(
                                    labels, gray, width, height, tieAnchors);
                }
                int detached = NoteArticulation.STACCATO | NoteArticulation.STACCATISSIMO;
                if (!printedLedgerTie && previous.event().measureIndex() == current.event().measureIndex()
                        && previous.event().beamCount() == 1 && current.event().beamCount() > 0
                        && previous.event().staffStep() == current.event().staffStep()
                        && current.event().augmentationDots() == 0) {
                    if (previousIndex + 1 == currentIndex && previous.event().augmentationDots() == 1
                            && (detachedMarks[currentIndex] & detached) != 0
                            && current.head().centerX() - previous.head().centerX() <= 4.5f * gap) continue;
                    if (previousIndex + 1 < currentIndex && previous.event().augmentationDots() == 0
                            && ShadedCompactTieRidge.separatedChordHeads(guideGray, annotationGray,
                                    width, height, previous.head().centerX(), current.head().centerX(),
                                    previous.head().centerY(), current.head().centerY(), gap)
                            && result.subList(previousIndex + 1, currentIndex).stream().anyMatch(other ->
                                    other.event().staffIndex() == previous.event().staffIndex()
                                    && other.event().staffStep() == previous.event().staffStep() + 1
                                    && Math.abs(other.head().centerX() - previous.head().centerX()) < gap * 1.5f
                                    && Math.abs(other.head().centerY() - previous.head().centerY() + .5f * gap) < .24f * gap))
                        continue;
                }
                tied =
                        (detachedMarks[previousIndex] & detached) == 0
                                || (detachedMarks[currentIndex] & detached) == 0;
            }
            if (!tied) continue;
            if (!printedLedgerTie && previousIndex >= 0
                    && compactRestInterruptsTie(labels, guideGray, annotationGray, width, height,
                            staffs, result, previousIndex, currentIndex)) continue;
            if (!printedLedgerTie && previousIndex >= 0
                    && detachedSlurOverChangingChords(guideGray, annotationGray,
                            labels, width, height, staffs, result, previousIndex, currentIndex)) continue;
            if (previousIndex == currentIndex - 1
                    && largerBowOwnsRepeatedSharp(guideGray, annotationGray,
                            width, height, labels, staffs, result, currentIndex)) continue;
            if (previousIndex >= 0
                    && systemBreakTieCandidate(result.get(previousIndex), current, width))
                systemPredecessors[currentIndex] = previousIndex;
            if (previousIndex >= 0 && !current.event().tiedFromPrevious())
                accepted.add(new OwnedPrintedTie(result.get(previousIndex), current, currentIndex));
            ScoreNoteEvent event = current.event();
            result.set(
                    currentIndex,
                    new DetectedNote(
                            new ScoreNoteEvent(
                                            event.measureIndex(),
                                            event.positionInMeasure(),
                                            event.staffStep(),
                                            event.staffIndex(),
                                            event.staffCount(),
                                            event.pageY(),
                                            true,
                                            event.augmentationDots(),
                                            event.beamCount(),
                                            event.writtenAccidental(),
                                            event.unbeamedDurationBeats(),
                                            event.tupletDivisor(),
                                            event.followingRestBeats(),
                                            event.articulations(),
                                            event.clefBottomDiatonic(),
                                            event.crossStaffBeam(),
                                            event.leadingRestBeats(),
                                            event.compactOpening(),
                                            event.octaveShift(),
                                            event.boundaryTies(),
                                            event.tupletNormalNotes())
                                    .withStemDirection(event.stemDirection())
                                    .withTupletRatio(
                                            event.tupletDivisor(), event.tupletNormalNotes())
                                    .withKind(event.kind())
                                    .withVisualSize(event.visualSize())
                                    .withHarmonicSemitones(event.harmonicSemitones())
                                    .withOpenStringTouch(event.openStringTouch()),
                            current.head(),
                            current.staffGap()));
        }
        discardSharedSystemTieInk(labels, gray, width, height, source, result, systemPredecessors);
        discardBorrowedWideTieInk(labels, guideGray, annotationGray, width, height, result, accepted);
        if (tieSources != null) {
            for (var pair : accepted) {
                if (!result.get(pair.index).event().tiedFromPrevious()) continue;
                if (pair.start.event().measureIndex() == pair.end.event().measureIndex())
                {
                    tieSources.put(pair.end.head(), pair.start.head());
                    innerFlagTie(result,pair,tieSources,guideGray,annotationGray,width,height);
                    repeatedInnerTie(result,pair,tieSources,guideGray,annotationGray,width,height);
                }
                else if (changingStaffTieSources != null
                        && pair.start.event().staffCount() != pair.end.event().staffCount()
                        && (ScoreTiePitchGuard.sameContinuingStaff(pair.start.event(), pair.end.event())
                                || MixedStaffBrace.continues(braces, pair.start.event(), pair.end.event())))
                    changingStaffTieSources.put(pair.end.head(), pair.start.head());
            }
        }
        return result;
    }

    // Optical ties are detected before grace classification. A grace slur must not
    // borrow a previous bar's same-pitch note when the written clock skips the grace.
    static <H> List<ScoreNoteEvent> clearGraceSourceTies(
            List<ScoreNoteEvent> notes, List<H> heads, IdentityHashMap<H, H> sources) {
        if (sources.isEmpty() || notes.size() != heads.size()) return notes;
        IdentityHashMap<H, ScoreNoteEvent> graces = null;
        List<ScoreNoteEvent> result = notes;
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (ScoreNoteTiming.grace(note)) {
                if (graces == null) graces = new IdentityHashMap<>();
                graces.put(heads.get(i), note);
            } else if (graces != null && note.tiedFromPrevious() && note.boundaryTies() == 0) {
                var grace = graces.get(sources.get(heads.get(i)));
                if (grace == null || grace.measureIndex() != note.measureIndex()
                        || grace.staffIndex() != note.staffIndex() || grace.staffCount() != note.staffCount()
                        || grace.staffStep() != note.staffStep() || grace.crossStaffBeam() || note.crossStaffBeam())
                    continue;
                if (result == notes) result = new ArrayList<>(notes);
                result.set(i, note.withoutIncomingTie());
            }
        }
        return result;
    }

    // A flag may cross the crown of the upper tie. Both lateral shoulders
    // must be visible separately from the two staff rules on both planes.
    static boolean pairedFlagBow(byte[] ink, byte[] raw, int w, int h,
            float x, float y, float u, float v, float gap) {
        if (!(gap>=8 && gap<=28 && u-x>=2.4f*gap && u-x<=4.4f*gap
                && x>=1 && u<w-1 && Math.min(y,v)>2.3f*gap && Math.max(y,v)<h)
                || raw==ink || !sameRaster(ink,raw) || raw.length!=(long)w*h) return false;
        for (int side=-1; side<=1; side+=2) {
            int dark=0, clear=0;
            for (int i=0;i<7;i++) {
                float t=.55f + side*(.105f+.025f*i);
                float base=y+t*(v-y);
                int col=Math.round(x+t*(u-x));
                float depth=1.48f-3.5f*(t-.55f)*(t-.55f);
                int p=Math.round(base-gap*depth)*w+col;
                boolean found=false;
                for (int dy=-1;dy<=1;dy++)
                    if ((ink[p+w*dy]&255)<135 && (raw[p+w*dy]&255)<120) found=true;
                if (!found) continue;
                dark++;
                int above=p-w*Math.round(.27f*gap);
                if ((ink[above]&255)>=173 && (raw[above]&255)>=130) clear++;
            }
            if (dark<6 || clear<4) return false;
        }
        return true;
    }

    // Require a second bow inside a repeated chord, with lowered shoulders
    // on both sides of the staff rule. A straight rule alone cannot qualify.
    static boolean innerChordBow(byte[] a, byte[] b, int w, int h, float x, float y, float end, float gap) {
        if (a == b || !sameRaster(a,b) || a.length != (long) w*h || !(gap >= 10 && gap <= 26
                && end-x >= 3.4f*gap && end-x <= 6*gap && x > 0 && end < w-1
                && y >= 0 && y+1.4f*gap < h)) return false;
        int shoulders=0;
        for (var plane : List.of(a,b)) {
            int mid = Math.round((x+end)/2);
            int line = Math.round(y+gap);
            int reach = Math.round(.9f*gap);
            int ridge = 0;
            for (int dx=-reach; dx<=reach; dx++) {
                int p = line*w+mid+dx;
                if (Math.min(plane[p]&255, plane[p+w]&255)<135 || (plane[p-w]&255)<135) ridge++;
            }
            if (ridge < 1.5f*reach) return false;
            for (int sign : new int[]{-1,1}) {
                int bends=0;
                for (int dx=Math.round(.68f*gap); dx<=Math.round(1.14f*gap); dx++) {
                    int p = line*w+mid+sign*dx;
                    if ((plane[p]&255)<170 && (plane[p-2*w]&255)<170 && (plane[p-3*w]&255)<175) bends++;
                }
                if (bends == 0) return false;
                if (bends >= 2) shoulders++;
            }
            if ((plane[(line-3)*w+mid]&255)<180) return false;
        }
        return shoulders >= 2;
    }

    private static void repeatedInnerTie(List<DetectedNote> notes, OwnedPrintedTie pair,
            Map<Component,Component> owners, byte[] gray, byte[] raw, int w, int h) {
        var start = pair.start;
        var end = pair.end;
        if (start.event().beamCount()!=1 || end.event().beamCount()!=1 || start.event().staffCount()!=2
                || end.event().staffCount()!=2 || start.event().staffStep()!=end.event().staffStep()) return;
        float gap = end.staffGap();
        int first=-1, last=-1;
        for (int i=Math.max(0,pair.index-12); i<Math.min(pair.index+5,notes.size()); i++) {
            var n=notes.get(i);
            var e=n.event();
            if (e.measureIndex()!=end.event().measureIndex() || e.staffIndex()!=end.event().staffIndex()
                    || e.staffStep()!=end.event().staffStep()+3 || e.staffCount()!=2) continue;
            if (first>=0 && n.head().centerX()>start.head().centerX()+.2f*gap && n.head().centerX()<end.head().centerX()-.2f*gap) return;
            if (Math.abs(n.head().centerX()-start.head().centerX())<.2f*gap) first=i;
            if (Math.abs(n.head().centerX()-end.head().centerX())<.2f*gap) last=i;
        }
        if (first<0 || last<=first) return;
        var a=notes.get(first);
        var b=notes.get(last);
        if (a.event().kind()!=ScoreNoteEvent.Kind.PITCHED || b.event().kind()!=ScoreNoteEvent.Kind.PITCHED
                || a.event().beamCount()!=1 || b.event().beamCount()!=1 || b.event().tiedFromPrevious()
                || a.event().writtenAccidental()!=b.event().writtenAccidental()
                || Math.abs(a.head().centerY()-b.head().centerY())>.18f*gap
                || !innerChordBow(gray,raw,w,h,a.head().centerX(),a.head().centerY(),b.head().centerX(),gap)) return;
        notes.set(last,new DetectedNote(b.event().withIncomingTie(a.event().writtenAccidental()),b.head(),b.staffGap()));
        owners.put(b.head(),a.head());
    }

    // A lower flat can supply both the upright and the bowl of a false
    // arc. Check for an empty corridor between the preceding head and flat.
    static boolean flatBreak(byte[] a, byte[] b, int w, int h, float x, float y, float end, float gap) {
        if (a==b || !sameRaster(a,b) || a.length!=(long)w*h || !(gap>=10 && gap<=28 && x>0 && end<w
                && end-x>=3.3f*gap && end-x<=4.5f*gap && y>=1.6f*gap && y+1.6f*gap<h)) return false;
        for (var plane : List.of(a,b)) {
            int empty=0;
            for (int dx=Math.round(gap); dx<=Math.round(gap*1.48f); dx++) {
                int dark=0;
                for (int dy=-Math.round(gap*1.45f);dy<=Math.round(gap*1.45f);dy++)
                    if ((plane[(Math.round(y)+dy)*w+Math.round(x)+dx]&255)<145) dark++;
                if (dark<=1) empty++;
            }
            if (empty<gap*.25f) return false;
        }
        return true;
    }

    private static void innerFlagTie(List<DetectedNote> notes, OwnedPrintedTie pair,
            Map<Component,Component> owners, byte[] ink, byte[] raw, int w, int h) {
        var a=pair.start.event();
        var b=pair.end.event();
        if (a.staffCount()!=1 || a.beamCount()!=1 || b.beamCount()!=0 || b.staffCount()!=1
                || a.staffStep()!=b.staffStep() || NoteOrnament.tremoloBeams(b.articulations())!=2
                || a.stemDirection()!=1 || b.stemDirection()!=1) return;
        int first=-1, last=-1;
        for (int j=Math.max(0,pair.index-3); j<=Math.min(notes.size()-1,pair.index+1); j++) {
            var n=notes.get(j).event();
            if (n.measureIndex()!=a.measureIndex() || n.staffStep()<=a.staffStep()) continue;
            if (n.positionInMeasure()==a.positionInMeasure()) {
                if (first>=0) return;
                first=j;
            }
            if (n.positionInMeasure()==b.positionInMeasure()) {
                if (last>=0) return;
                last=j;
            }
        }
        if (first<0 || last<=first) return;
        var start=notes.get(first);
        var end=notes.get(last);
        var c=start.event();
        var d=end.event();
        if (c.staffStep()!=d.staffStep() || d.tiedFromPrevious() || c.beamCount()!=1 || d.beamCount()!=0
                || c.stemDirection()!=1 || d.stemDirection()!=1 || !StemAttachmentEvidence.plainStemMember(c) || !StemAttachmentEvidence.plainStemMember(d)
                || NoteOrnament.tremoloBeams(d.articulations())!=2
                || c.writtenAccidental()!=d.writtenAccidental()
                || !pairedFlagBow(ink,raw,w,h,start.head().centerX(),start.head().centerY(),
                        end.head().centerX(),end.head().centerY(),start.staffGap())) return;
        notes.set(last,new DetectedNote(d.withIncomingTie(c.writtenAccidental()),end.head(),end.staffGap()));
        owners.put(end.head(),start.head());
    }

    private record OwnedPrintedTie(DetectedNote start, DetectedNote end, int index) {}

    /** A short local arc needs independent ink when a longer held tie crosses it. */
    private static void discardBorrowedWideTieInk(byte[] labels, byte[] gray, byte[] raw, int width,
            int height, List<DetectedNote> notes, List<OwnedPrintedTie> accepted) {
        if (!sameRaster(gray, raw)) return;
        for (var wide : accepted) {
            var start = wide.start;
            var end = wide.end;
            var first = start.event();
            var last = end.event();
            float gap = (start.staffGap() + end.staffGap()) * .5f;
            float span = end.head().centerX() - start.head().centerX();
            if (gap < 10 || gap > 26 || span < gap * 11 || span > gap * 32
                    || first.beamCount() != 0 || last.beamCount() != 0
                    || first.augmentationDots() != 1 || last.augmentationDots() != 1
                    || first.unbeamedDurationBeats() < ScoreNoteEvent.DURATION_QUARTER
                    || last.unbeamedDurationBeats() < ScoreNoteEvent.DURATION_HALF
                    || last.measureIndex() != first.measureIndex() + 1
                    || Math.abs(start.head().centerY() - end.head().centerY()) > gap * .14f
                    || !notes.get(wide.index).event().tiedFromPrevious()) continue;
            DenseTieArcProof.LongBowProfile path = null;
            for (var local : accepted) {
                var a = local.start;
                var b = local.end;
                float localSpan = b.head().centerX() - a.head().centerX();
                if (localSpan < gap * 1.6f || localSpan > gap * 3.4f
                        || b.head().minX() - a.head().maxX() < gap * .55f
                        || a.event().beamCount() != 2 || b.event().beamCount() != 2
                        || a.event().augmentationDots() != 0 || b.event().augmentationDots() != 0
                        || a.event().measureIndex() != first.measureIndex()
                        || !sameGraceVoice(a, b)
                        || !ScoreTiePitchGuard.sameContinuingStaff(a.event(), first)
                        || a.event().diatonicPitchIdentity() == first.diatonicPitchIdentity()
                        || Math.abs(a.head().centerY() - b.head().centerY()) > gap * .13f
                        || Math.abs(a.head().centerY() - start.head().centerY()) > gap * 2.2f
                        || a.head().centerX() - start.head().centerX() < gap
                        || end.head().centerX() - b.head().centerX() < gap * 1.1f
                        || !notes.get(local.index).event().tiedFromPrevious()) continue;
                if (path == null) path = DenseTieArcProof.findLongReturningBow(labels, gray, raw,
                        width, height, start.head().centerX(), start.head().centerY(),
                        end.head().centerX(), end.head().centerY(), gap);
                if (path == null) break;
                int from = Math.round(a.head().centerX()), to = Math.round(b.head().centerX());
                int middle = path.row((from + to) / 2);
                if (Math.abs(middle - b.head().centerY()) > gap * 1.62f) continue;
                if (hasShortTieAfterRemovingWideInk(labels, gray, width, height, a, b,
                            from, to, path, gap)
                        || hasShortTieAfterRemovingWideInk(labels, raw, width, height, a, b,
                            from, to, path, gap)) continue;
                notes.set(local.index, b);
            }
        }
    }

    private static boolean hasShortTieAfterRemovingWideInk(byte[] labels, byte[] ink,
            int width, int height, DetectedNote a, DetectedNote b, int from, int to,
            DenseTieArcProof.LongBowProfile path, float gap) {
        byte[] isolated = ink.clone();
        return DenseTieArcProof.maskOwnedBow(ink, isolated, labels, width, from, to, path, gap)
                        < (to - from + 1) * .45f
                || DenseTieArcProof.detachedShortReturn(labels, isolated, width, height,
                        a.head().maxX(), b.head().minX(), (a.head().centerY() + b.head().centerY()) * .5f, gap);
    }

    /** An opposed attack can repeat a held pitch without replacing its across-bar tie. */
    private static int tiedSustainBeforeOpposedRepeat(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<DetectedNote> notes, int currentIndex) {
        DetectedNote current = notes.get(currentIndex);
        var after = current.event();
        if (gray == null || raw == null || after.beamCount() != 0
                || after.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER
                || after.augmentationDots() == 0 || after.positionInMeasure() >= .3f)
            return -1;
        DetectedNote repeat = null;
        for (int index = currentIndex - 1; index >= 0; index--) {
            DetectedNote candidate = notes.get(index);
            var before = candidate.event();
            int measureDistance = after.measureIndex() - before.measureIndex();
            if (measureDistance > 1) break;
            if (before.kind() != ScoreNoteEvent.Kind.PITCHED
                    || !ScoreTiePitchGuard.sameContinuingStaff(before, after)
                    || before.diatonicPitchIdentity() != after.diatonicPitchIdentity()) continue;
            if (measureDistance != 1) break;
            if (repeat == null && before.beamCount() > 0) {
                repeat = candidate;
                continue;
            }
            if (repeat == null || !ScoreNoteTiming.hasIndependentSustain(before)) break;
            float gap = candidate.staffGap();
            if (repeat.head().centerX() <= candidate.head().centerX()
                    || repeat.head().centerX() - candidate.head().centerX() > gap * 4
                    || Math.abs(candidate.head().centerY() - current.head().centerY()) > gap * .2f) break;
            int stem = PrintedStemDirection.detect(gray, width, height,
                    candidate.head().centerX(), candidate.head().centerY(), gap);
            int opposed = PrintedStemDirection.detect(gray, width, height,
                    repeat.head().centerX(), repeat.head().centerY(), repeat.staffGap());
            if (stem != 0 && stem == -opposed
                    && hasTieArc(labels, gray, width, height, candidate, current)
                    && hasTieArc(labels, raw, width, height, candidate, current)) return index;
            break;
        }
        return -1;
    }

    /** An owned rest can interrupt a repeated attack in a single stem lane. */
    static List<ScoreNoteEvent> clearTiesAcrossSharedRests(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        if (rests.isEmpty()) return notes;
        List<ScoreNoteEvent> result = null;
        for (int i = 0; i < notes.size(); i++) {
            var current = notes.get(i);
            if (!current.tiedFromPrevious() || current.stemDirection() == 0
                    || current.crossStaffBeam() || current.boundaryTies() != 0) continue;
            for (int j = i - 1; j >= 0; j--) {
                var prior = notes.get(j);
                if (prior.measureIndex() != current.measureIndex()) break;
                if (prior.staffIndex() != current.staffIndex() || prior.staffCount() != current.staffCount()
                        || prior.positionInMeasure() >= current.positionInMeasure() - .018f
                        || prior.staffStep() != current.staffStep()) continue;
                // On a lone staff, restrict the veto to offbeat eighths whose
                // first attack owns both rest slots. Other voices can sustain.
                if (current.staffCount() == 1 && (prior.leadingRestBeats() != .5f
                        || prior.followingRestBeats() != .5f || prior.beamCount() != 1
                        || current.beamCount() != 1)) break;
                if (prior.followingRestBeats() > 0 && !prior.crossStaffBeam()
                        && prior.stemDirection() == current.stemDirection()
                        && !ScoreNoteTiming.hasIndependentSustain(prior)
                        && rests.stream().anyMatch(rest -> sharesWrittenRestColumn(rest, prior, current, notes, rests))) {
                    if (result == null) result = new ArrayList<>(notes);
                    result.set(i, current.withoutIncomingTie());
                }
                break;
            }
        }
        return result == null ? notes : result;
    }

    // The first two attacks of a single beamed line can repeat the same pitch.
    // A separately owned rest in its own slot breaks the tie even when other
    // staves keep playing. Require the next subdivision to confirm the spacing.
    private static boolean interruptedSixteenths(ScoreRestEvent rest, ScoreNoteEvent prior,
            ScoreNoteEvent current, List<ScoreNoteEvent> notes) {
        if (rest.staffCount() < 2 || rest.durationBeats() != .25 || prior.stemDirection() != -1
                || prior.boundaryTies() != 0 || prior.tiedFromPrevious()
                || current.leadingRestBeats() != 0 || prior.leadingRestBeats() != 0) return false;
        float step = (current.positionInMeasure() - prior.positionInMeasure()) / 2;
        if (Math.abs(rest.positionInMeasure() - prior.positionInMeasure() - step) > step * .15f) return false;
        boolean next = false;
        for (var n : notes) {
            if (n.measureIndex() != prior.measureIndex() || n.staffIndex() != prior.staffIndex()
                    || n.staffCount() != prior.staffCount()) continue;
            float dx = n.positionInMeasure() - current.positionInMeasure();
            if (dx > step * 1.2f) continue;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.stemDirection() != -1 || n.beamCount() != 2 || n.tupletDivisor() != 1
                    || n.augmentationDots() != 0 || n.crossStaffBeam() || n.articulations() != 0) return false;
            if (n == prior || n == current) continue;
            if (next || dx < step * .8f) return false;
            next = true;
        }
        return next;
    }

    private static boolean sharesWrittenRestColumn(ScoreRestEvent rest, ScoreNoteEvent prior,
            ScoreNoteEvent current, List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.measureIndex() != current.measureIndex()
                || rest.staffIndex() != current.staffIndex() || rest.staffCount() != current.staffCount()
                || rest.durationBeats() != prior.followingRestBeats()
                || rest.positionInMeasure() <= prior.positionInMeasure() + .018f
                || rest.positionInMeasure() >= current.positionInMeasure() - .018f) return false;
        if (interruptedSixteenths(rest, prior, current, notes)) return true;
        for (int staff = 0; staff < rest.staffCount(); staff++) {
            if (staff == rest.staffIndex()) continue;
            int index = staff;
            if (rests.stream().noneMatch(other -> other.measureIndex() == rest.measureIndex()
                    && other.kind() == ScoreRestEvent.Kind.LITERAL && other.staffCount() == rest.staffCount()
                    && other.staffIndex() == index && other.durationBeats() == rest.durationBeats()
                    && Math.abs(other.positionInMeasure() - rest.positionInMeasure()) <= .018f)) return false;
        }
        for (var note : notes) {
            if (note.measureIndex() != rest.measureIndex() || note.staffIndex() != rest.staffIndex()
                    || note.staffCount() != rest.staffCount()
                    || note.positionInMeasure() < prior.positionInMeasure() - .018f
                    || note.positionInMeasure() > current.positionInMeasure() + .018f) continue;
            if (note.stemDirection() != current.stemDirection() || note.crossStaffBeam()
                    || ScoreNoteTiming.hasIndependentSustain(note)
                    || (note.positionInMeasure() > prior.positionInMeasure() + .018f
                            && note.positionInMeasure() < current.positionInMeasure() - .018f)) return false;
        }
        return true;
    }

    private static boolean compactRestInterruptsTie(
            byte[] labels, byte[] prepared, byte[] raw, int width, int height, List<Staff> staffs,
            List<DetectedNote> notes, int previousIndex, int currentIndex) {
        var previous = notes.get(previousIndex);
        var current = notes.get(currentIndex);
        var a = previous.event();
        var b = current.event();
        if (a.measureIndex() != b.measureIndex() || a.staffCount() != 2 || b.staffCount() != 2
                || a.staffIndex() != 0 || b.staffIndex() != 0 || a.staffStep() != b.staffStep()
                || !RawBeamedTwoBulbRests.compactBeamEndpoints(a, b)
                || prepared == raw || !sameRaster(prepared, raw)) return false;
        float x1 = previous.head().centerX(), x2 = current.head().centerX();
        float gap = (previous.staffGap() + current.staffGap()) * .5f;
        if (x2 - x1 < 2.8f * gap || x2 - x1 > 4.5f * gap) return false;
        for (int i = previousIndex + 1; i < currentIndex; i++) {
            var between = notes.get(i);
            if (between.event().measureIndex() == a.measureIndex() && between.event().staffIndex() == a.staffIndex()
                    && between.head().centerX() > x1 + .4f * gap && between.head().centerX() < x2 - .4f * gap) return false;
        }
        var staff = staffForHead(labels, prepared, width, height, staffs, previous.head());
        if (staff == null || staff.index != 0 || staff.count != 2
                || staff != staffForHead(labels, prepared, width, height, staffs, current.head())) return false;
        float middle = (x1 + x2) * .5f;
        var frame = staff.pitchTrack == null ? null : staff.pitchTrack.at(middle);
        float bottom = frame == null ? staff.pitchBottom + staff.pitchSlope * (middle - width * .5f) : frame[0];
        gap = frame == null ? staff.pitchGap : frame[1];
        return RawBeamedTwoBulbRests.compactRestBetweenBeamEndpoints(
                labels, prepared, raw, width, height, x1, previous.head().centerY(), x2,
                current.head().centerY(), a.staffStep(), bottom, gap) != null;
    }

    /** Read a displaced opening half note from neighboring pitch and both written tie spans. */
    private static void restoreDisplacedOpeningTiePitches(
            byte[] labels, byte[] gray, int width, int height, List<Staff> staffs,
            List<DetectedNote> notes) {
        if (gray == null || staffs.isEmpty()) return;
        for (int i = 1; i + 1 < notes.size(); i++) {
            var before = notes.get(i - 1);
            var opening = notes.get(i);
            var after = notes.get(i + 1);
            var a = before.event();
            var m = opening.event();
            var b = after.event();
            if (a.kind() != ScoreNoteEvent.Kind.PITCHED || m.kind() != ScoreNoteEvent.Kind.PITCHED
                    || b.kind() != ScoreNoteEvent.Kind.PITCHED
                    || m.measureIndex() != a.measureIndex() + 1 || b.measureIndex() != m.measureIndex()
                    || a.staffCount() != 1 || m.staffCount() != 1 || b.staffCount() != 1
                    || a.clefBottomDiatonic() != m.clefBottomDiatonic()
                    || b.clefBottomDiatonic() != m.clefBottomDiatonic()
                    || a.diatonicPitchIdentity() != b.diatonicPitchIdentity()
                    || m.staffStep() + 1 != b.staffStep()
                    || m.beamCount() != 0 || m.unbeamedDurationBeats() != 2 || m.augmentationDots() != 0
                    || a.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || m.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || b.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || m.leadingRestBeats() != 0 || a.followingRestBeats() != 0
                    || !ScoreNoteTiming.hasIndependentSustain(a)
                    || samePrintedOnset(opening, after)) continue;
            var shifted = new DetectedNote(m.withStaffStep(b.staffStep()), opening.head(), opening.staffGap());
            if (!systemBreakTieCandidate(before, shifted, width)) continue;
            var frame = staffForHead(labels, gray, width, height, staffs, opening.head());
            if (frame == null || frame != staffForHead(labels, gray, width, height, staffs, after.head()))
                continue;
            var rules = PrintedDirectionStaff.printedRules(
                    gray, width, height, opening.head().centerX(), frame.bottom, frame.gap);
            var nextRules = PrintedDirectionStaff.printedRules(
                    gray, width, height, after.head().centerX(), frame.bottom, frame.gap);
            if (rules == null || nextRules == null) continue;
            float offset = (opening.head().centerY() - rules[0]) / rules[1] + b.staffStep() * .5f;
            float nextOffset = (after.head().centerY() - nextRules[0]) / nextRules[1] + b.staffStep() * .5f;
            float difference = offset - nextOffset;
            if (offset < .2f || offset > .43f || Math.abs(nextOffset) > .18f
                    || difference < .18f || difference > .36f
                    || !HollowChordRecovery.enclosedHollowInk(gray, width, opening.head(), true)
                    || !hasTieArc(labels, gray, width, height, before, shifted)
                    || !TieArcEvidence.hasTieArc(labels, gray, width, height, shifted, after, null, true)) continue;
            notes.set(i, shifted);
        }
    }

    /** Two chord notes may not claim the same returning ink on both sides of a system break. */
    private static void discardSharedSystemTieInk(
            byte[] labels, byte[] gray, int width, int height,
            List<DetectedNote> source, List<DetectedNote> result, int[] predecessors) {
        if (gray == null) return;
        SystemTieInkCache ink = null;
        for (int i = 0; i < predecessors.length; i++) {
            if (predecessors[i] < 0) continue;
            var end = source.get(i);
            var start = source.get(predecessors[i]);
            for (int j = i + 1; j < predecessors.length; j++) {
                var otherEnd = source.get(j);
                if (!samePrintedOnset(end, otherEnd)) break;
                if (predecessors[j] < 0) continue;
                var otherStart = source.get(predecessors[j]);
                if (!samePrintedOnset(start, otherStart)) continue;
                if (ink == null) ink = new SystemTieInkCache(labels, gray, width, height);
                int startOwner = systemTieInkOwner(ink, start, otherStart, true);
                if (startOwner == 0 || startOwner != systemTieInkOwner(ink, end, otherEnd, false))
                    continue;
                // A chord can have a separate outer curve for each pitch on both systems.
                if (hasOpposedSystemTieInk(ink, start, otherStart, true)
                        && hasOpposedSystemTieInk(ink, end, otherEnd, false))
                    continue;
                int redundant = startOwner < 0 ? j : i;
                result.set(redundant, source.get(redundant));
                predecessors[redundant] = -1;
                if (redundant == i) break;
            }
        }
    }

    private static boolean hasOpposedSystemTieInk(
            SystemTieInkCache ink, DetectedNote first, DetectedNote second, boolean outgoing) {
        var upper = first.head().centerY() < second.head().centerY() ? first : second;
        var lower = upper == first ? second : first;
        var above = ink.proof(upper, outgoing, -1);
        if (above == null) return false;
        var below = ink.proof(lower, outgoing, 1);
        return below != null
                && above.nearY(outgoing) < upper.head().centerY()
                && below.nearY(outgoing) > lower.head().centerY()
                && !above.overlaps(below);
    }

    private static int systemTieInkOwner(
            SystemTieInkCache ink, DetectedNote first, DetectedNote second, boolean outgoing) {
        for (int side : new int[] {-1, 1}) {
            var a = ink.proof(first, outgoing, side);
            if (a == null) continue;
            var b = ink.proof(second, outgoing, side);
            if (b == null || !a.overlaps(b)) continue;
            float firstDistance = Math.abs(a.nearY(outgoing) - first.head().centerY());
            float secondDistance = Math.abs(b.nearY(outgoing) - second.head().centerY());
            if (Math.abs(firstDistance - secondDistance) >= Math.min(first.staffGap(), second.staffGap()) * .4f)
                return firstDistance < secondDistance ? -1 : 1;
        }
        return 0;
    }

    /** Retains the first witness for each queried note, direction and side on this raster. */
    private static final class SystemTieInkCache {
        private static final SystemTieInk NO_INK = new SystemTieInk();
        private final java.util.IdentityHashMap<DetectedNote, SystemTieInk[]> notes =
                new java.util.IdentityHashMap<>();
        private final byte[] labels;
        private final byte[] gray;
        private final int width;
        private final int height;

        SystemTieInkCache(byte[] labels, byte[] gray, int width, int height) {
            this.labels = labels;
            this.gray = gray;
            this.width = width;
            this.height = height;
        }

        SystemTieInk proof(DetectedNote note, boolean outgoing, int side) {
            int slot = (outgoing ? 2 : 0) + (side < 0 ? 0 : 1);
            SystemTieInk[] proofs = notes.get(note);
            if (proofs == null) {
                proofs = new SystemTieInk[4];
                notes.put(note, proofs);
            }
            SystemTieInk proof = proofs[slot];
            if (proof == null) {
                proof = new SystemTieInk();
                if (!TieArcEvidence.hasSystemEndTieArc(labels, gray, width, height, note, outgoing, side, proof))
                    proof = NO_INK;
                proofs[slot] = proof;
            }
            return proof == NO_INK ? null : proof;
        }
    }

    /** A wide returning bow may connect a held half to the next bar's beamed attack. */
    /** Connect long dotted values from the whole printed bow, even through other voices. */
    private static int longWholeBarTie(byte[] gray, byte[] raw, int width, int height,
            List<DetectedNote> notes, int current) {
        var after = notes.get(current);
        var last = after.event();
        if (!sameRaster(gray, raw) || gray == raw || last.positionInMeasure() > .12f
                || last.beamCount() != 0 || last.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER
                || last.augmentationDots() != 0 || last.tupletDivisor() != 1
                || last.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || last.visualSize() != ScoreNoteEvent.VisualSize.FULL || last.crossStaffBeam()) return -1;
        for (int index = current - 1; index >= 0; index--) {
            var before = notes.get(index);
            var first = before.event();
            int bars = last.measureIndex() - first.measureIndex();
            if (bars > 1) break;
            if (!ScoreTiePitchGuard.sameContinuingStaff(first, last) || first.staffCount() != last.staffCount())
                continue;
            // A moving attack on this staff or a chord member is a rival for the arc.
            if (bars != 1 || first.kind() != ScoreNoteEvent.Kind.PITCHED
                    || first.diatonicPitchIdentity() != last.diatonicPitchIdentity()
                    || first.octaveShift() != last.octaveShift() || first.positionInMeasure() > .12f
                    || first.beamCount() != 0 || first.augmentationDots() != 0 || first.tupletDivisor() != 1
                    || first.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || first.visualSize() != ScoreNoteEvent.VisualSize.FULL || first.crossStaffBeam()
                    || first.unbeamedDurationBeats() != 4) return -1;
            float gap = (before.staffGap() + after.staffGap()) * .5f;
            float span = after.head().centerX() - before.head().centerX();
            if (gap < 8 || gap > 33 || span < 32 * gap || span > 78 * gap
                    || Math.abs(after.head().centerY() - before.head().centerY()) > .22f * gap) return -1;
            return wideWholeBarTwice(gray, raw, width, height, before.head().centerX(), before.head().centerY(),
                    after.head().centerX(), after.head().centerY(), gap) ? index : -1;
        }
        return -1;
    }

    /** Prove a returning tie underneath an independently moving, upstem voice. */
    // A narrow voice stem can move between columns in a photo. Keep the
    // nearer attack and require a separate, oppositely stemmed inner voice.
    private static int inclinedHeldTie(byte[] labels, byte[] prepared, byte[] raw, int w, int h,
            List<DetectedNote> notes, int index) {
        var last = notes.get(index);
        var b = last.event();
        float gap = last.staffGap();
        if (prepared == raw || !sameRaster(prepared, raw) || !sameRaster(labels, prepared)
                || b.beamCount() != 1 || b.kind() != ScoreNoteEvent.Kind.PITCHED || b.leadingRestBeats() > 0
                || b.crossStaffBeam() || (b.articulations() & NoteOrnament.GRACE) != 0 || b.staffCount() < 2
                || gap < 9 || gap > 26) return -1;
        for (int i = index - 1; i >= 0; i--) {
            var first = notes.get(i);
            var a = first.event();
            float dx = last.head().centerX() - first.head().centerX();
            if (a.measureIndex() != b.measureIndex() || dx > 22*gap) break;
            if (a.kind() != ScoreNoteEvent.Kind.PITCHED || !ScoreTiePitchGuard.sameContinuingStaff(a, b)
                    || a.diatonicPitchIdentity() != b.diatonicPitchIdentity())
                continue;
            if (dx < 8*gap || !BassDyadRecovery.regularDenseBeamHead(a) || a.beamCount() > 1
                    || a.beamCount() == 0 && a.unbeamedDurationBeats() != 1
                    || Math.abs(first.head().centerY() - last.head().centerY()) > .10f*dx
                    || UpperLedgerChains.attachedStemReach(labels,w,h,first.head(),gap,true) < .65f*gap) break;
            boolean opposed = false;
            for (int j=i+1; j<index; j++) {
                var n=notes.get(j);
                if (!ScoreTiePitchGuard.sameContinuingStaff(a, n.event())
                        || samePrintedOnset(first,n) || samePrintedOnset(last,n)) continue;
                if (n.event().staffStep() >= a.staffStep() || opposed || n.event().beamCount() != 1
                        || UpperLedgerChains.attachedStemReach(labels,w,h,n.head(),gap,false) < gap) return -1;
                opposed = true;
            }
            boolean chord = false;
            for (int j = Math.max(0,index-5); j < Math.min(notes.size(),index+6); j++) {
                var n = notes.get(j);
                if (j != index && ScoreTiePitchGuard.sameContinuingStaff(n.event(), b)
                        && samePrintedOnset(last, n) && n.event().staffStep() < b.staffStep()
                        && Math.abs(n.head().centerX()-last.head().centerX()) < .4f*gap) chord = true;
            }
            if (chord ? UpperLedgerChains.attachedStemReach(labels,w,h,last.head(),gap,true) < .65f*gap
                    : opposed || a.beamCount() != 0) break;
            if (inclinedReturn(prepared, raw, w, h, first.head().centerX(), first.head().centerY(),
                    last.head().centerX(), last.head().centerY(), gap, chord ? -1 : 1)) return i;
            break;
        }
        return -1;
    }

    // Follow the bow relative to the two measured centers. Require a
    // separate ridge in both exposures at the crown and both shoulders.
    static boolean inclinedReturn(byte[] gray, byte[] raw, int w, int h, float left, float top,
            float right, float end, float gap, int side) {
        if (gray == raw || !sameRaster(gray,raw) || gray.length != (long)w*h
                || !(gap >= 9 && gap <= 26 && left >= 0 && right < w && right-left >= 8*gap
                    && right-left <= 22*gap && Math.min(top,end) >= 4*gap && Math.max(top,end)+4*gap < h)
                || Math.abs(side) != 1) return false;
        int flank = Math.round(.23f*gap), radius = Math.round(.11f*gap);
        for (int crown=34; crown<=49; crown++) {
            for (int rise=10; rise<=17; rise+=2) {
                for (int skew=-1; skew<=1; skew++) {
                    int missing = 0;
                    for (int i=-9; i<=9; i++) {
                        float u = i*.08f, t = (1+u)*.5f;
                        int x = Math.round(left + t*(right-left));
                        int y = Math.round(top + t*(end-top)
                                + side*gap*(crown*.05f - rise*.1f*u*u + skew*.18f*u));
                        boolean found = false;
                        for (int row=y-radius; row<=y+radius; row++) {
                            int p=row*w+x, d=flank*w;
                            if (Math.min(gray[p-d]&255,gray[p+d]&255) - (gray[p]&255) >= 24
                                    && Math.min(raw[p-d]&255,raw[p+d]&255) - (raw[p]&255) >= 20) {
                                found = true;
                                break;
                            }
                        }
                        if (!found && (Math.abs(i) <= 3 || Math.abs(i) == 9 || ++missing > 3)) break;
                        if (i==9) return true;
                    }
                }
            }
        }
        return false;
    }

    private static int repeatedQuarterVoiceTie(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, List<DetectedNote> notes, int currentIndex) {
        var last = notes.get(currentIndex);
        var after = last.event();
        float gap = last.staffGap();
        if (prepared == original || !sameRaster(prepared, original) || !sameRaster(labels, prepared)
                || after.staffCount() != 1 || after.beamCount() != 0 || after.augmentationDots() != 1
                || after.unbeamedDurationBeats() != 1 || after.staffStep() > -1 || gap < 9 || gap > 26)
            return -1;
        for (int i = currentIndex - 1; i >= 0; i--) {
            var first = notes.get(i);
            var before = first.event();
            float separation = last.head().centerX() - first.head().centerX();
            if (before.measureIndex() != after.measureIndex() || separation > gap * 16) break;
            if (before.diatonicPitchIdentity() != after.diatonicPitchIdentity()
                    || !ScoreTiePitchGuard.sameContinuingStaff(before, after)) continue;
            if (separation < gap * 9 || before.beamCount() != 0 || before.augmentationDots() != 0
                    || before.unbeamedDurationBeats() != 1
                    || before.kind() != ScoreNoteEvent.Kind.PITCHED
                    || Math.abs(last.head().centerY() - first.head().centerY()) > gap * .20f) break;
            if (PrintedStemDirection.detect(prepared, width, height, first.head().centerX(), first.head().centerY(), gap) != -1
                    || PrintedStemDirection.detect(prepared, width, height, last.head().centerX(), last.head().centerY(), gap) != -1)
                break;
            int otherAttacks = 0;
            float recent = first.head().centerX();
            for (int j = i + 1; j < currentIndex; j++) {
                var between = notes.get(j);
                if (between.event().beamCount() < 2 || between.head().centerX() <= recent + gap * .60f
                        || last.head().centerX() - between.head().centerX() <= gap * .60f
                        || PrintedStemDirection.detect(prepared, width, height,
                                between.head().centerX(), between.head().centerY(), gap) != 1) continue;
                recent = between.head().centerX();
                otherAttacks++;
            }
            if (otherAttacks < 2) break;
            var bow = DenseTieArcProof.findLongReturningBow(labels, prepared, original, width, height,
                    first.head().centerX(), first.head().centerY(), last.head().centerX(), last.head().centerY(), gap);
            if (bow != null && bow.bend() > gap * .7f && bow.start() > first.head().centerY()
                    && bow.end() > last.head().centerY()) return i;
            break;
        }
        return -1;
    }

    private static boolean wideWholeBarTwice(byte[] gray, byte[] raw, int width, int height,
            float left, float firstY, float right, float lastY, float gap) {
        if (left < gap || right >= width - gap
                || Math.min(firstY, lastY) < 5 * gap || Math.max(firstY, lastY) > height - 5 * gap)
            return false;
        for (int direction : new int[]{-1, 1})
            for (float shoulder : new float[]{.58f, .76f, .94f})
                for (float bow : new float[]{1.65f, 1.95f, 2.25f, 2.55f}) {
                    if (SystemTieEvidence.wideWholeBarRail(raw, width, left, firstY, right, lastY, gap, direction, shoulder, bow)
                            && SystemTieEvidence.wideWholeBarRail(gray, width, left, firstY, right, lastY,
                                    gap, direction, shoulder, bow)) return true;
                }
        return false;
    }

    private static boolean longReturningHeldTie(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, DetectedNote before, DetectedNote after) {
        var first = before.event();
        var last = after.event();
        float gap = (before.staffGap() + after.staffGap()) * .5f;
        float span = after.head().centerX() - before.head().centerX();
        int barDistance = last.measureIndex() - first.measureIndex();
        if (!sameRaster(gray, raw) || gap < 10 || gap > 26
                || first.staffCount() != 1 || last.staffCount() != 1
                || first.beamCount() != 0 || first.augmentationDots() != 1
                || first.unbeamedDurationBeats() < ScoreNoteEvent.DURATION_QUARTER
                || last.augmentationDots() != 1 || span < gap * 11 || span > gap * 32
                || Math.abs(before.head().centerY() - after.head().centerY()) > gap * .14f
                || !ScoreTiePitchGuard.sameContinuingStaff(first, last)) return false;
        if (barDistance == 0) {
            if (last.beamCount() != 1 || !first.tiedFromPrevious()) return false;
        } else if (barDistance != 1 || last.beamCount() != 0
                || last.unbeamedDurationBeats() < ScoreNoteEvent.DURATION_HALF
                || last.positionInMeasure() > .22f) return false;
        return DenseTieArcProof.findLongReturningBow(labels, gray, raw, width, height,
                before.head().centerX(), before.head().centerY(), after.head().centerX(), after.head().centerY(), gap) != null;
    }

    private static boolean longHalfToBeamedTie(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, DetectedNote previous, DetectedNote current) {
        if (!sameRaster(gray, raw) || gray == raw
                || previous.event().beamCount() != 0 || previous.event().augmentationDots() != 0
                || previous.event().unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF
                || current.event().beamCount() == 0 || current.event().tupletDivisor() != 1
                || previous.event().stemDirection() > 0 || current.event().stemDirection() > 0
                || current.event().measureIndex() != previous.event().measureIndex() + 1
                || current.event().diatonicPitchIdentity() != previous.event().diatonicPitchIdentity()
                || previous.event().positionInMeasure() > .35f || current.event().positionInMeasure() > .25f)
            return false;
        float gap = (previous.staffGap() + current.staffGap()) * .5f;
        int left = previous.head().maxX() + 1, right = current.head().minX() - 1;
        if (right - left < gap * 8 || right - left > gap * 14
                || Math.abs(previous.head().centerY() - current.head().centerY()) > gap * .45f) return false;
        float center = (previous.head().centerY() + current.head().centerY()) * .5f;
        int step = Math.max(1, Math.round(gap * .2f));
        for (int start = 0; start <= 3; start++) {
            for (int end = 0; end <= 3; end++) {
                int a = left + start * step, b = right - end * step;
                if (TieArcEvidence.hasContinuousTieArc(labels, gray, width, height, a, b, center, gap,
                            null, 205, -1, true, true)
                        && TieArcEvidence.hasContinuousTieArc(labels, raw, width, height, a, b, center, gap,
                            null, 205, -1, true, true)) return true;
            }
        }
        return false;
    }

    /** Reuses the complete curve proof after independently corroborated rule contrast removal. */
    private static boolean quarterToHollowChordTie(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            DetectedNote before, DetectedNote after, List<DetectedNote> notes, int afterIndex) {
        float gap = (before.staffGap() + after.staffGap()) * .5f;
        float span = after.head().centerX() - before.head().centerX();
        if (raw == gray || !sameRaster(gray, raw) || gap < 8
                || before.event().measureIndex() != after.event().measureIndex()
                || after.event().staffCount() != 2 || after.event().staffIndex() != 1
                || after.event().staffStep() < 8 || (after.event().staffStep() & 1) != 0
                || before.event().beamCount() != 0 || after.event().beamCount() != 0
                || before.event().unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER
                || after.event().unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF
                || after.event().stemDirection() != 1
                || span < gap * 1.7f || span > gap * 2.2f
                || Math.abs(after.head().centerY() - before.head().centerY()) > gap * .16f
                || !hasOpenCenter(labels, gray, width, height, after.head(), gap)
                || !hasOpenCenter(labels, raw, width, height, after.head(), gap)) return false;
        boolean companion = false;
        for (int i = Math.max(0, afterIndex - 4); i < Math.min(notes.size(), afterIndex + 5); i++) {
            var mate = notes.get(i);
            if (mate.event().staffIndex() == after.event().staffIndex()
                    && mate.event().staffStep() == after.event().staffStep() - 2
                    && mate.event().unbeamedDurationBeats() == ScoreNoteEvent.DURATION_HALF
                    && samePrintedOnset(mate, after)
                    && hasOpenCenter(labels, gray, width, height, mate.head(), gap)) {
                companion = true;
                break;
            }
        }
        if (!companion) return false;
        int left = before.head().maxX();
        int right = Math.round(after.head().centerX());
        float y = (before.head().centerY() + after.head().centerY()) * .5f;
        return ShadedCompactTieRidge.intoHollowShoulder(gray, width, height, left, right, y, gap)
                && ShadedCompactTieRidge.intoHollowShoulder(raw, width, height, left, right, y, gap);
    }

    /** Below the lowest space, a short bow can clear the staff entirely before
     * crossing the downstem of a sustained chord. Verify its ridge in both rasters. */
    private static boolean detachedFirstSpaceChordTie(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            List<DetectedNote> notes, int beforeIndex, int afterIndex) {
        var before = notes.get(beforeIndex);
        var after = notes.get(afterIndex);
        var a = before.event();
        var b = after.event();
        int gap = Math.round((before.staffGap() + after.staffGap()) * .5f);
        float span = after.head().centerX() - before.head().centerX();
        if (a.staffStep() != 1 || b.staffStep() != 1 || a.measureIndex() != b.measureIndex()
                || a.staffIndex() != b.staffIndex() || a.staffCount() != b.staffCount()
                || a.diatonicPitchIdentity() != b.diatonicPitchIdentity()
                || a.beamCount() != 1 || b.beamCount() != 0
                || b.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF
                || a.augmentationDots() != 0 || b.augmentationDots() != 0
                || a.crossStaffBeam() || b.crossStaffBeam() || a.tupletDivisor() != 1 || b.tupletDivisor() != 1
                || ((a.articulations() | b.articulations()) & NoteOrnament.GRACE) != 0
                || gap < 10 || gap > 28 || span < gap * 2.4f || span > gap * 3.3f
                || Math.abs(before.head().centerY() - after.head().centerY()) > gap * .12f
                || raw == gray || !sameRaster(gray, raw)) return false;
        boolean upper = false;
        for (int i = beforeIndex + 1; i < afterIndex; i++) {
            var other = notes.get(i);
            if (other.event().staffIndex() != b.staffIndex()) continue;
            if (!samePrintedOnset(other, after) || other.event().staffStep() <= b.staffStep()) return false;
            if (other.event().unbeamedDurationBeats() == ScoreNoteEvent.DURATION_HALF) upper = true;
        }
        if (!upper) return false;
        int rule = Math.round((before.head().maxY() + after.head().maxY()) * .5f);
        if (Math.abs(rule - gap * .5f - before.head().centerY()) > gap * .16f) return false;
        int left = Math.round(before.head().centerX() + gap * .35f);
        int right = after.head().minX();
        // The existing detector is centered one space above the bottom rule.
        for (byte[] plane : new byte[][] {gray, raw}) {
            if (!hasOpenCenter(labels, plane, width, height, after.head(), gap)
                    || !ShadedCompactTieRidge.detachedBelowBottomRule(
                            plane, width, height, left, right, rule - gap, gap))
                return false;
        }
        return true;
    }

    /** A sustained dyad can have a second tie low enough to cross two staff rules.
     * Require a matching pitched chord and two independently witnessed bows. */
    private static boolean lowerSustainedDyadTie(byte[] labels, byte[] gray, byte[] raw,
            int width, int height, List<Staff> staffs, DetectedNote first, DetectedNote last,
            DetectedNote firstUpper, DetectedNote lastUpper) {
        var a = first.event();
        var b = last.event();
        float gap = (first.staffGap() + last.staffGap()) * .5f;
        float span = last.head().centerX() - first.head().centerX();
        if (b.measureIndex() != a.measureIndex() + 1 || b.positionInMeasure() > .3f
                || a.staffStep() != b.staffStep() || a.diatonicPitchIdentity() != b.diatonicPitchIdentity()
                || a.unbeamedDurationBeats() < ScoreNoteEvent.DURATION_HALF
                || b.unbeamedDurationBeats() < ScoreNoteEvent.DURATION_QUARTER
                || gap < 10 || gap > 26 || span < 7 * gap || span > 24 * gap
                || Math.abs(first.head().centerY() - last.head().centerY()) > .35f * gap
                || labels == null || gray == raw || !sameRaster(gray, raw)
                || labels.length != gray.length || gray.length != (long) width * height
                || !sustainedDyad(first, firstUpper, gap) || !sustainedDyad(last, lastUpper, gap)
                || firstUpper.event().diatonicPitchIdentity() != lastUpper.event().diatonicPitchIdentity()
                || Math.abs(firstUpper.head().centerY() - lastUpper.head().centerY()) > .45f * gap) return false;
        if (!TieArcEvidence.hasTieArc(labels, gray, width, height, firstUpper, lastUpper,
                verifiedTieFrame(labels, gray, width, height, staffs, firstUpper, lastUpper))) return false;
        // Clear the lower stem and retain the native profile's two-plane continuity checks.
        for (int band = 0; band <= 1; band++) {
            float shift = band * .75f * gap;
            var bow = DenseTieArcProof.findLongReturningBow(labels, gray, raw, width, height,
                    first.head().centerX(), first.head().centerY() + shift, last.head().centerX(),
                    last.head().centerY() + shift, gap);
            if (bow != null && bow.bend() > 0) return true;
        }
        return false;
    }

    private static boolean sustainedDyad(DetectedNote low, DetectedNote high, float gap) {
        var a = low.event();
        var b = high.event();
        return b.kind() == ScoreNoteEvent.Kind.PITCHED && a.staffIndex() == b.staffIndex()
                && a.staffCount() == b.staffCount() && b.staffStep() >= a.staffStep() + 4
                && samePrintedOnset(low, high) && Math.abs(low.head().centerX() - high.head().centerX()) < .24f * gap
                && low.head().centerY() - high.head().centerY() >= 1.65f * gap
                && a.beamCount() == 0 && b.beamCount() == 0
                && a.augmentationDots() == b.augmentationDots()
                && a.unbeamedDurationBeats() == b.unbeamedDurationBeats()
                && a.stemDirection() <= 0 && b.stemDirection() <= 0;
    }

    private static boolean hasDetachedLowestChordTie(
            byte[] gray, byte[] raw, int width, int height, List<DetectedNote> notes,
            int beforeIndex, int afterIndex) {
        var before = notes.get(beforeIndex);
        var after = notes.get(afterIndex);
        if (raw == null || raw == gray
                || before.event().measureIndex() != after.event().measureIndex()
                || before.event().staffStep() != 2 || after.event().staffStep() != 2) return false;
        float gap = (before.staffGap() + after.staffGap()) * .5f;
        float span = after.head().centerX() - before.head().centerX();
        if (gap < 8 || span < gap * 2.8f || span > gap * 3.65f
                || Math.abs(after.head().centerY() - before.head().centerY()) > gap * .12f) return false;
        // The second arc must have a separate, already tied upper chord member.
        boolean upperTie = false;
        for (int i = afterIndex - 1; i > beforeIndex; i--) {
            var upper = notes.get(i);
            if (after.head().centerX() - upper.head().centerX() > gap * .3f) break;
            if (upper.event().tiedFromPrevious()
                    && upper.event().staffIndex() == after.event().staffIndex()
                    && upper.event().staffStep() > after.event().staffStep() + 3
                    && samePrintedOnset(upper, after)) {
                upperTie = true;
                break;
            }
        }
        if (!upperTie) return false;
        int left = Math.max(before.head().maxX() - Math.round(gap * .15f),
                Math.round(before.head().centerX() + gap * .34f));
        int right = Math.min(after.head().minX() - Math.round(gap * .18f),
                Math.round(after.head().centerX() - gap * .55f));
        float center = (before.head().centerY() + after.head().centerY()) * .5f;
        return ShadedCompactTieRidge.detachedBelowBottomRule(gray, width, height, left, right, center, gap)
                && ShadedCompactTieRidge.detachedBelowBottomRule(raw, width, height, left, right, center, gap);
    }

    /** Tie-only scale reference; never changes emitted pitch, rhythm or geometry. */
    private static List<DetectedNote> printedTieGeometry(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<DetectedNote> source,
            List<Staff> staffs) {
        List<DetectedNote> result = new ArrayList<>(source.size());
        for (DetectedNote note : source) {
            float gap = note.staffGap();
            Staff staff = staffForHead(labels, gray, width, height, staffs, note.head());
            if (staff != null
                    && (staff.pitchTrack != null || staff.printedPhase || staff.printedSlope)) {
                float[] local =
                        staff.pitchTrack != null
                                ? staff.pitchTrack.at(note.head().centerX())
                                : new float[] {
                                    staff.pitchBottom
                                            + staff.pitchSlope * (note.head().centerX() - width * .5f),
                                    staff.pitchGap
                                };
                if (Float.isFinite(local[0])
                        && Float.isFinite(local[1])
                        && local[1] >= 5
                        && local[1] >= gap * .65f
                        && local[1] <= gap * 1.55f
                        && Math.round((local[0] - note.head().centerY()) * 2 / local[1])
                                == note.event().staffStep()) gap = local[1];
            }
            result.add(new DetectedNote(note.event(), note.head(), gap));
        }
        return result;
    }

    /** The normal route already failed for this pair. Only the shoulder bounds change. */
    private static boolean retryWiderTieShoulders(
            byte[] labels, byte[] gray, int width, int height,
            DetectedNote previous, DetectedNote current, TieFrame frame) {
        if (gray == null || gray.length != labels.length
                || systemBreakTieCandidate(previous, current, width)) return false;
        int left = Math.max(0, previous.head().maxX() + 1);
        int right = Math.min(width - 1, current.head().minX() - 1);
        float gap = Math.max(2f, (previous.staffGap() + current.staffGap()) * .5f);
        if (right <= left
                || right - left + 1 < gap * 1.3f
                        && current.head().centerX() - previous.head().centerX() + 1 < gap * 1.8f) return false;
        int previousCenter = Math.round(previous.head().centerX());
        int currentCenter = Math.round(current.head().centerX());
        int normalOverlap = Math.round(gap * .6f);
        int widerOverlap = Math.round(gap * .85f);
        int arcLeft = Math.max(previousCenter, left - widerOverlap);
        int arcRight = Math.min(currentCenter, right + widerOverlap);
        int normalLeft = Math.max(previousCenter, left - normalOverlap);
        int normalRight = Math.min(currentCenter, right + normalOverlap);
        if (arcLeft == normalLeft && arcRight == normalRight) return false;
        float centerY = (previous.head().centerY() + current.head().centerY()) * .5f;
        return TieArcEvidence.hasPrintedTieArc(labels, gray, width, height, arcLeft, arcRight, centerY, gap,
                        false, frame, normalLeft, normalRight)
                || ScoreNoteTiming.hasIndependentSustain(previous.event())
                        && ScoreNoteTiming.hasIndependentSustain(current.event())
                        && TieArcEvidence.hasFlattenedTieArc(labels, gray, width, height, arcLeft, arcRight, centerY, gap);
    }
}
