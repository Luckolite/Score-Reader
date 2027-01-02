// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class BeamHeadRecovery {
    private BeamHeadRecovery() {}

    static void recoverSingleBeamHeads(byte[] labels, byte[] gray, int width, int height,
            List<Staff> staffs, Map<Staff, List<SymbolStemHeadRecovery.Head>> sparseHeadsByStaff,
            List<Component> heads, List<Component> recoveredFadedHeads, List<Component> recoveredFilledFragmentHeads,
            List<Component> recoveredOrphanHeads, List<Component> recoveredSingleBeamHeads,
            List<CorroboratedFaintBeam.Proof> recoveredFaintBeams) {
        for (Staff owner : staffs) {
            int bandTop = Math.round(owner.top - owner.gap * 2.5f),
                    bandBottom = Math.round(owner.bottom + owner.gap * 2.5f);
            var sparse = sparseHeadsByStaff.get(owner);
            var extensionSparse =
                    CorroboratedFaintBeam.outerSparse(
                            labels, gray, width, height, owner.gap, bandTop, bandBottom);
            var candidates =
                    new ArrayList<>(
                            SymbolStemHeadRecovery.find(
                                    labels, gray, width, height, owner.gap, bandTop, bandBottom));
            candidates.addAll(sparse);
            candidates.addAll(extensionSparse);
            for (var recovered : candidates) {
                // A complete owned beam can establish a faded head as filled even when
                // its surviving rim resembles a hollow note. Preserve ordinary head gates.
                boolean extensionOnly = extensionSparse.contains(recovered);
                if (extensionOnly && nearestHeadStaff(staffs, recovered.y()) != owner) continue;
                boolean sparseCandidate = sparse.contains(recovered) || extensionOnly;
                Component candidate =
                        new Component(
                                recovered.area(),
                                recovered.left(),
                                recovered.right(),
                                recovered.top(),
                                recovered.bottom(),
                                recovered.x(),
                                recovered.y());
                if (sparseCandidate && hasAccidentalMaskCore(labels, width, candidate)) continue;
                if (sparseCandidate && borrowedAccidentalRim(labels, width, candidate)) continue;
                Component observedCandidate = candidate;
                Component retained =
                        heads.stream()
                                .filter(
                                        existing ->
                                                Math.abs(
                                                                        existing.centerX()
                                                                                - observedCandidate
                                                                                        .centerX())
                                                                < owner.gap * .8f
                                                        && Math.abs(
                                                                        existing.centerY()
                                                                                - observedCandidate
                                                                                        .centerY())
                                                                < owner.gap * .65f)
                                .findFirst()
                                .orElse(null);
                // A complete sparse oval can revalidate a retained head's beam role.
                // Keep that head's identity and all ordinary duplicate rejection.
                boolean retainedOrphanExtension = extensionOnly && retained != null
                        && recoveredOrphanHeads.contains(retained) && !recoveredSingleBeamHeads.contains(retained);
                if (extensionOnly && retained != null && !retainedOrphanExtension) continue;
                if (retained != null && !retainedOrphanExtension
                        && (!sparseCandidate
                                || !FilledSparseBeamHead.matches(
                                        gray,
                                        width,
                                        height,
                                        recovered.x(),
                                        recovered.y(),
                                        owner.gap))) continue;
                int[] own =
                        attachedRawStem(
                                gray,
                                width,
                                height,
                                candidate,
                                owner.gap,
                                Math.max(1, Math.round(owner.gap * .16f)),
                                205);
                if (own == null && !sparseCandidate) continue;
                boolean proved = false;
                for (Component main : extensionOnly || own == null ? List.<Component>of() : heads) {
                    // A head beyond the staff's ledger range cannot reach the beam check.
                    if (retained != null
                            && ((main.centerY() < owner.top
                                            && owner.top - main.centerY() > owner.gap * UpperLedgerChains.MAX_HEAD_LEDGER_GAPS)
                                    || main.centerY() > owner.bottom + owner.gap * 6.75f
                                    || !FilledSparseBeamHead.matches(
                                            gray, width, height, main.centerX(), main.centerY(), owner.gap)))
                        continue;
                    if (nearestHeadStaff(staffs, main.centerY()) != owner
                            || !sparseCandidate
                                    && HollowHeadEvidence.hasOpenCenter(labels, gray, width, height, main, owner.gap)
                                    && !recoveredFilledFragmentHeads.contains(main)) continue;
                    int[] other =
                            attachedRawStem(
                                    gray,
                                    width,
                                    height,
                                    main,
                                    owner.gap,
                                    Math.max(1, Math.round(owner.gap * .16f)),
                                    205);
                    if (FilledSparseBeamHead.rootedEnds(
                                    labels, gray, width, height, own, other, owner.gap)
                            && (retained == null
                                    || !FilledSparseBeamHead.continuingRule(
                                            gray, width, height, own, other, owner.gap))
                            && (retained != null
                                    || !sparseCandidate
                                    || FilledSparseBeamHead.completeInterior(
                                            gray, width, height, recovered, owner.gap))) {
                        proved = true;
                        if (sparseCandidate) {
                            recoveredSingleBeamHeads.add(main);
                            recoveredFilledFragmentHeads.add(main);
                        }
                        break;
                    }
                }
                if (!proved && sparseCandidate && (retained == null || retainedOrphanExtension)) {
                    var refined =
                            CorroboratedFaintBeam.refine(gray, width, height, recovered, owner.gap);
                    if (refined != null) {
                        Component fitted =
                                new Component(
                                        refined.area(),
                                        refined.left(),
                                        refined.right(),
                                        refined.top(),
                                        refined.bottom(),
                                        refined.x(),
                                        refined.y());
                        int[] pale = FadedBeamEvidence.paleStemEndpoint(labels, gray, width, height, fitted, owner);
                        if (pale != null) {
                            for (Component first : heads) {
                                if (proved) break;
                                if (Math.abs(first.centerX() - fitted.centerX()) > owner.gap * 10
                                        || nearestHeadStaff(staffs, first.centerY()) != owner
                                        || !FilledSparseBeamHead.matches(
                                                gray,
                                                width,
                                                height,
                                                first.centerX(),
                                                first.centerY(),
                                                owner.gap)) continue;
                                int[] firstStem =
                                        attachedRawStem(
                                                gray,
                                                width,
                                                height,
                                                first,
                                                owner.gap,
                                                Math.max(1, Math.round(owner.gap * .16f)),
                                                205);
                                if (firstStem == null) continue;
                                for (Component second : heads) {
                                    if (first == second
                                            || Math.abs(second.centerX() - fitted.centerX())
                                                    > owner.gap * 10
                                            || nearestHeadStaff(staffs, second.centerY()) != owner
                                            || !FilledSparseBeamHead.matches(
                                                    gray,
                                                    width,
                                                    height,
                                                    second.centerX(),
                                                    second.centerY(),
                                                    owner.gap)) continue;
                                    int[] secondStem =
                                            attachedRawStem(
                                                    gray,
                                                    width,
                                                    height,
                                                    second,
                                                    owner.gap,
                                                    Math.max(1, Math.round(owner.gap * .16f)),
                                                    205);
                                    var proof =
                                            CorroboratedFaintBeam.prove(
                                                    labels,
                                                    gray,
                                                    width,
                                                    height,
                                                    pale,
                                                    firstStem,
                                                    secondStem,
                                                    owner.gap);
                                    if (proof == null) continue;
                                    candidate = fitted;
                                    recoveredFaintBeams.add(proof);
                                    recoveredSingleBeamHeads.add(first);
                                    recoveredSingleBeamHeads.add(second);
                                    recoveredFilledFragmentHeads.add(first);
                                    recoveredFilledFragmentHeads.add(second);
                                    proved = true;
                                    break;
                                }
                            }
                        }
                    }
                }
                if (proved) {
                    Component accepted = retained == null ? candidate : retained;
                    recoveredSingleBeamHeads.add(accepted);
                    recoveredFilledFragmentHeads.add(accepted);
                    if (retained == null) {
                        heads.add(candidate);
                        recoveredFadedHeads.add(candidate);
                    }
                }
            }
        }
    }

    /** Two full rails across three real shafts own the ink before a two-note tremolo can. */
    static boolean continuesPrintedBeam(
            byte[] gray, int width, List<PairedTremoloInk.Head> heads, Map<Integer, Component> components,
            PairedTremoloInk.Pair pair, java.util.Set<Component> provedBeamHeads) {
        var left = heads.get(pair.firstId());
        var right = heads.get(pair.secondId());
        float gap = (float) left.gap();
        if (left.shaftX() < 0 || right.shaftX() < 0 || right.shaftX() <= left.shaftX()
                || left.direction() == 0) return false;
        int[] first = {left.shaftX(), left.shaftEndY()};
        int[] last = {right.shaftX(), right.shaftEndY()};
        for (var next : heads) {
            if (next.measure() != left.measure() || next.staff() != left.staff()
                    || next.direction() != left.direction()
                    || Math.abs(next.gap() - gap) > gap * .1f || next.shaftX() < 0) continue;
            int x = next.shaftX();
            boolean before = x < first[0] && first[0] - x <= gap * 4;
            boolean after = x > last[0] && x - last[0] <= gap * 4;
            if (!before && !after) continue;
            int[] extension = {x, next.shaftEndY()};
            if (!InnerBeamShaftEnd.spansThreeShafts(gray, width, gap, left.direction(),
                    before ? extension : first, before ? first : last, before ? last : extension)) continue;
            for (int id : pair.firstIds()) provedBeamHeads.add(components.get(id));
            for (int id : pair.secondIds()) provedBeamHeads.add(components.get(id));
            provedBeamHeads.add(components.get(next.id()));
            return true;
        }
        return false;
    }

    static List<ScoreTremoloSource.Pair> retainedTremoloPairs(
            List<PairedTremoloInk.Pair> pairedProbe, Map<Integer, Component> pairedComponents,
            List<DetectedNote> joined, int width, int height, List<PairedTremoloInk.Pair> retainedPhysicalPairs) {
        List<ScoreTremoloSource.Pair> retainedPairs = new ArrayList<>();
        if (pairedProbe.isEmpty()) return retainedPairs;
        // A probe precedes note merging and rejection. Only a complete pair with
        // unique physical owners can supply either playback or clock evidence.
        var owners = new java.util.IdentityHashMap<Component, Integer>();
        for (int i = 0; i < joined.size(); i++)
            owners.merge(joined.get(i).head(), i, (a, b) -> -1);
        for (var pair : pairedProbe) {
            if (!pair.retained(id -> owners.getOrDefault(pairedComponents.get(id), -1))) continue;
            List<ScoreTremoloSource.Anchor> first = new ArrayList<>(), second = new ArrayList<>();
            for (int id : pair.firstIds())
                first.add(new ScoreTremoloSource.Anchor(0, owners.get(pairedComponents.get(id))));
            for (int id : pair.secondIds())
                second.add(new ScoreTremoloSource.Anchor(0, owners.get(pairedComponents.get(id))));
            var mark = pair.marks().get(0);
            double top = height, bottom = 0;
            for (var band : mark.bands()) {
                top =
                        Math.min(
                                top,
                                band.center()
                                        - band.thickness() * .5
                                        - Math.abs(mark.slope())
                                                * (mark.right() - mark.left())
                                                * .5);
                bottom =
                        Math.max(
                                bottom,
                                band.center()
                                        + band.thickness() * .5
                                        + Math.abs(mark.slope())
                                                * (mark.right() - mark.left())
                                                * .5);
            }
            var evidence =
                    new ScoreTremoloSource.Evidence(
                            0,
                            mark.left() / (float) width,
                            (float) Math.max(0, top / height),
                            mark.right() / (float) width,
                            (float) Math.min(1, bottom / height));
            retainedPhysicalPairs.add(pair);
            retainedPairs.add(
                    tremoloSourcePair(
                            "tremolo:" + first.get(0).noteIndex() + ":" + second.get(0).noteIndex(),
                            first,
                            second,
                            pair,
                            evidence));
        }
        return retainedPairs;
    }

    /** A narrow slanted half head can share a chord's duration without its own shaft. */
    static void retainStemlessOpeningHalfHeads(
            List<ScoreNoteEvent> notes, List<DetectedNote> printed, List<ScoreRestEvent> rests,
            byte[] gray, int width, int height) {
        if (gray == null) return;
        var opening = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++)
            if (notes.get(i).measureIndex() == 0) opening.add(i);
        if (opening.size() < 3 || opening.stream().anyMatch(i -> i >= printed.size())
                || rests.stream().anyMatch(r -> r.measureIndex() == 0)) return;
        int first = opening.get(0);
        float gap = printed.get(first).staffGap();
        if (gap < 7 || gap > 32) return;
        opening.sort(java.util.Comparator.comparingDouble(i -> printed.get(i).head().centerX()));
        float left = printed.get(opening.get(0)).head().centerX();
        int second = 0;
        while (second < opening.size()
                && printed.get(opening.get(second)).head().centerX() - left <= gap * .28f) second++;
        if (second < 2 || second == opening.size()) return;
        float right = printed.get(opening.get(second)).head().centerX();
        if (right - left < gap * 2) return;
        var lane = notes.get(first);
        boolean leftShaft = false, rightShaft = false;
        var revalue = new ArrayList<Integer>();
        for (int ordinal = 0; ordinal < opening.size(); ordinal++) {
            int index = opening.get(ordinal);
            var note = notes.get(index);
            var head = printed.get(index).head();
            if (note.staffIndex() != lane.staffIndex() || note.staffCount() != lane.staffCount()
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.beamCount() != 0
                    || note.augmentationDots() != 0 || note.tupletDivisor() != 1
                    || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || (note.articulations() & 32768) != 0
                    || ordinal >= second && head.centerX() - right > gap * .28f) return;
            boolean half = note.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_HALF;
            if (half) {
                if (StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap) != null) {
                    if (ordinal < second) leftShaft = true;
                    else rightShaft = true;
                }
            } else if (ordinal < second && note.stemDirection() == 0
                    && note.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE
                    && WholeHeadPocketEvidence.slantedHalf(
                            gray, width, height, head.minX(), head.minY(), head.maxX(), head.maxY(), gap)
                    && StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap) == null) {
                revalue.add(index);
            } else return;
        }
        if (!leftShaft || !rightShaft) return;
        for (int index : revalue) {
            var n = notes.get(index);
            notes.set(index, new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), n.staffStep(),
                    n.staffIndex(), n.staffCount(), n.pageY(), n.tiedFromPrevious(), n.augmentationDots(),
                    n.beamCount(), n.writtenAccidental(), ScoreNoteEvent.DURATION_HALF, n.tupletDivisor(),
                    n.followingRestBeats(), n.articulations(), n.clefBottomDiatonic(),
                    n.crossStaffBeam(), n.leadingRestBeats(), n.compactOpening(), n.octaveShift(),
                    n.boundaryTies(), n.tupletNormalNotes(), n.stemDirection(), n.kind(), n.visualSize(),
                    n.harmonicSemitones(), n.openStringTouch()));
        }
    }

    static ScoreTremoloSource.Pair tremoloSourcePair(
            String identity,
            List<ScoreTremoloSource.Anchor> first,
            List<ScoreTremoloSource.Anchor> second,
            PairedTremoloInk.Pair physical,
            ScoreTremoloSource.Evidence evidence) {
        if (physical == null || physical.marks().isEmpty() || first.isEmpty() || second.isEmpty())
            throw new IllegalArgumentException("Incomplete physical tremolo source");
        List<ScoreTremoloSource.Evidence> evidenceList = List.of(evidence);
        if (physical.unresolvedPhysicalSource())
            return new ScoreTremoloSource.Pair(
                    identity,
                    first,
                    second,
                    physical.strokeCount(),
                    evidenceList,
                    ScoreTremoloSource.ClockPolicy.UNRESOLVED);
        return new ScoreTremoloSource.Pair(
                identity, first, second, physical.strokeCount(), evidenceList);
    }

    // Segmentation can leave small islands in the rim of an otherwise
    // complete hollow head. Null protects a competing owner. Only merge
    // fragments after the independent contour and shaft checks pass.
    /** A thin counter can be formed by a nearby accidental and a borrowed
     * shaft. Keep it out of both sparse-oval recovery passes. */
    static boolean borrowedAccidentalRim(byte[] labels, int width, Component oval) {
        int boxWidth = oval.maxX() - oval.minX() + 1, boxHeight = oval.maxY() - oval.minY() + 1;
        int area = boxWidth * boxHeight;
        if (boxWidth < 12 || boxHeight < 9 || oval.minX() < 0 || oval.minY() < 0
                || oval.maxX() >= width || oval.maxY() >= labels.length / width) return false;
        int sign = 0, keySide = 0, notes = 0, crossing = 0;
        for (int y = oval.minY(); y <= oval.maxY(); y++) {
            for (int x = oval.minX(); x <= oval.maxX(); x++) {
                byte label = labels[y * width + x];
                if (label == OmrMeasurePostProcessor.NOTEHEAD) notes++;
                if (label == OmrMeasurePostProcessor.CLEF_OR_KEY) {
                    sign++;
                    if (Math.abs(x - oval.centerX()) < .16f * boxWidth) crossing++;
                    if (x > oval.centerX()) keySide++;
                }
            }
        }
        return sign > area * .09f && notes < area * .03f
                && (keySide > sign * .75f || notes == 0 && crossing >= sign * .25f);
    }

    private static boolean hasAccidentalMaskCore(byte[] labels, int width, Component candidate) {
        int note = 0, accidental = 0, staff = 0;
        for (int y = candidate.minY(); y <= candidate.maxY(); y++)
            for (int x = candidate.minX(); x <= candidate.maxX(); x++) {
                byte label = labels[y * width + x];
                if (label == OmrMeasurePostProcessor.NOTEHEAD) note++;
                if (label == OmrMeasurePostProcessor.CLEF_OR_KEY) accidental++;
                if (label == OmrMeasurePostProcessor.STAFF) staff++;
            }
        int box = (candidate.maxY() - candidate.minY() + 1) * (candidate.maxX() - candidate.minX() + 1);
        return note == 0 && accidental * 2 > box - staff;
    }
}
