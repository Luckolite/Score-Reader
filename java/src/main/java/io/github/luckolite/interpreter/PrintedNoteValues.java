// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.HollowHeadEvidence.hasOpenCenter;
import static io.github.luckolite.interpreter.LedgerSpaceOwnership.hasAttachedStem;
import static io.github.luckolite.interpreter.StaffHeadAssignment.nearestHeadStaff;
import static io.github.luckolite.interpreter.StemAttachmentEvidence.attachedRawStem;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class PrintedNoteValues {
    private PrintedNoteValues() {}

    enum PrintedValueExit {
        OPEN_WITH_STEM_HALF,
        OPEN_WITHOUT_STEM_WHOLE,
        BEAMED_INPUT,
        OPAQUE_DEFAULT_QUARTER
    }

    /** A passive receipt of the actual detector path. No branch here grants complete glyph or clock authority. */
    static final class PrintedValueDecision {
        private final byte[] labels, gray;
        private final int width, height, beamCount;
        private final Object head;
        private final float value;
        private final PrintedValueExit exit;
        private final List<String> observations;

        private final CallerValueState caller;

        private PrintedValueDecision(
                byte[] labels,
                byte[] gray,
                int width,
                int height,
                Object head,
                float value,
                int beams,
                PrintedValueExit exit,
                List<String> observations) {
            this(labels, gray, width, height, head, value, beams, exit, observations, null);
        }

        private PrintedValueDecision(
                byte[] labels,
                byte[] gray,
                int width,
                int height,
                Object head,
                float value,
                int beams,
                PrintedValueExit exit,
                List<String> observations,
                CallerValueState caller) {

            this.labels = labels;
            this.gray = gray;
            this.width = width;
            this.height = height;
            this.head = head;
            this.value = value;
            beamCount = beams;
            this.exit = exit;
            this.observations = List.copyOf(observations);

            this.caller = caller;
        }

        PrintedValueDecision withCallerState(
                float value, int beams, List<String> admissions) {
            return new PrintedValueDecision(
                    labels,
                    gray,
                    width,
                    height,
                    head,
                    this.value,
                    beamCount,
                    exit,
                    observations,
                    new CallerValueState(value, beams, admissions));
        }

        boolean unchangedUnrecoveredQuarterCaller() {
            return caller != null
                    && caller.value == 1f
                    && caller.beams == 0
                    && value == 1f
                    && beamCount == 0
                    && reachedOpaqueDefaultQuarter()
                    && !observations.contains("OPEN_CENTER_OBSERVED")
                    && caller.admissions.stream()
                            .allMatch(
                                    value ->
                                            value.equals("TRANSPORTED_PAIRED_BEAM_PATH_CONSULTED"));
        }

        private static final class CallerValueState {
            final float value;
            final int beams;
            final List<String> admissions;

            private CallerValueState(float value, int beams, List<String> admissions) {
                this.value = value;
                this.beams = beams;
                this.admissions = List.copyOf(admissions);
            }
        }

        float value() {
            return value;
        }

        int inputBeamCount() {
            return beamCount;
        }

        PrintedValueExit exit() {
            return exit;
        }

        boolean reachedOpaqueDefaultQuarter() {
            return exit == PrintedValueExit.OPAQUE_DEFAULT_QUARTER;
        }

        List<String> observations() {
            return observations;
        }

        boolean matches(ExactComponentMembers.Collector source, Object owner) {
            return owner == head && source.sameInputFrame(labels, gray, width, height);
        }
    }

    /** The second member of a unison owns its own duration even though the attack is shared. */
    static PrintedValueDecision unisonPart(
            byte[] labels, byte[] gray, int width, int height, Component head,
            float duration, int beams, boolean second, boolean stemlessWhole, List<String> facts) {
        PrintedValueExit exit = second
                ? (stemlessWhole ? PrintedValueExit.OPEN_WITHOUT_STEM_WHOLE : PrintedValueExit.OPEN_WITH_STEM_HALF)
                : (beams > 0 ? PrintedValueExit.BEAMED_INPUT : PrintedValueExit.OPAQUE_DEFAULT_QUARTER);
        return new PrintedValueDecision(labels, gray, width, height, head, duration, beams, exit, facts);
    }

    /**
     * A nearby bow/rest is not a duration stem unless it reaches the head. Raw ink can
     * independently bridge a model-label gap; do not require every stem pixel to be labelled.
     */
    private static boolean hasStemAtHead(
            byte[] labels, int width, int height, Component head, float gap) {
        int pad = Math.max(1, Math.round(gap * .3f));
        for (int y = Math.max(0, head.minY() - pad); y <= Math.min(height - 1, head.maxY() + pad); y++)
            for (int x = Math.max(0, head.minX() - pad);
                    x <= Math.min(width - 1, head.maxX() + pad);
                    x++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.STEM_OR_REST) return true;
        return false;
    }

    /** A detached dot can be centered on the end of a long downstem far from its notehead. */
    static Map<Component, Component> shaftEndStaccatoHeads(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            List<Component> heads, List<Staff> staffs, List<MeasureRegion> measures) {
        if (gray == null || source == null || gray.length != source.length) return Map.of();
        var result = new java.util.IdentityHashMap<Component, Component>();
        var budget = new PrintedBeamShafts.Budget(650_000);
        for (Component dot : heads) {
            Staff staff = nearestHeadStaff(staffs, dot.centerY());
            if (staff == null || staff.count != 1 || staff.gap < 10 || staff.gap > 25) continue;
            float gap = staff.gap;
            int horizontal = dot.maxX() - dot.minX() + 1, vertical = dot.maxY() - dot.minY() + 1;
            if (horizontal < gap * .32f || horizontal > gap * .66f
                    || vertical < gap * .32f || vertical > gap * .66f
                    || dot.area() > gap * gap * .27f
                    || !LedgerSpaceOwnership.rawRoundArticulationDot(labels, gray, width, height, dot, gap)
                    || !LedgerSpaceOwnership.rawRoundArticulationDot(labels, source, width, height, dot, gap)) continue;
            int region = ScoreGeometry.containingMeasureForStaff(
                    measures, dot.centerX() / width, dot.centerY() / height, staff, height);
            if (region < 0) continue;
            Component winner = null;
            for (Component head : heads) {
                float distance = dot.centerY() - head.centerY();
                if (head == dot || distance < gap * 4.35f || distance > gap * 5.55f
                        || Math.abs(dot.centerX() - head.centerX()) > gap * .9f
                        || nearestHeadStaff(staffs, head.centerY()) != staff
                        || ScoreGeometry.containingMeasureForStaff(
                                measures, head.centerX() / width, head.centerY() / height, staff, height) != region
                        || !OpposedBeamEvidence.filledBeamEndpointCore(source, width, height, head, gap)) continue;
                int[] tip = matchingStaccatoShaft(gray, source, width, height, head, gap, budget);
                if (tip == null || Math.abs(tip[0] - dot.centerX()) > gap * .2f
                        || dot.centerY() - tip[1] < gap * .55f || dot.centerY() - tip[1] > gap * .94f)
                    continue;
                if (!staccatoAfterOwnedBeam(
                        gray, source, width, height, heads, staff, head, tip, gap, budget)) continue;
                if (winner != null) {
                    winner = null;
                    break;
                }
                winner = head;
            }
            if (winner != null) result.put(dot, winner);
        }
        return budget.refused() ? Map.of() : result;
    }

    private static int[] matchingStaccatoShaft(
            byte[] gray, byte[] source, int width, int height, Component head,
            float gap, PrintedBeamShafts.Budget budget) {
        var corrected = PrintedBeamShafts.at(gray, width, height, head.centerX(), head.centerY(), gap, budget);
        if (corrected.size() != 1 || corrected.get(0).direction() != 1) return null;
        var raw = PrintedBeamShafts.at(source, width, height, head.centerX(), head.centerY(), gap, budget);
        if (raw.size() != 1 || !corrected.get(0).equals(raw.get(0))) return null;
        var shaft = raw.get(0);
        return new int[] {(shaft.left() + shaft.right()) / 2, shaft.endY(), 1};
    }

    private static boolean staccatoAfterOwnedBeam(
            byte[] gray, byte[] source, int width, int height, List<Component> heads,
            Staff staff, Component owner, int[] end, float gap, PrintedBeamShafts.Budget budget) {
        int connected = 0;
        for (var previous : heads) {
            float separation = owner.centerX() - previous.centerX();
            if (separation < gap * 1.55f || separation > gap * 2.55f
                    || Math.abs(previous.centerY() - owner.centerY()) > gap * 1.45f
                    || previous.centerY() < staff.top - gap * 2.2f
                    || previous.centerY() > staff.bottom
                    || !OpposedBeamEvidence.filledBeamEndpointCore(source, width, height, previous, gap)) continue;
            int[] start = matchingStaccatoShaft(gray, source, width, height, previous, gap, budget);
            if (start == null) continue;
            int span = end[0] - start[0];
            if (span < gap * 1.55f || span > gap * 2.6f) continue;
            float slope = (end[1] - start[1]) / (float) span;
            if (Math.abs(slope) < .10f || Math.abs(slope) > .45f) continue;
            for (int depth = Math.round(gap * .2f); depth <= Math.round(gap * .42f); depth++) {
                int margin = Math.max(2, Math.round(gap * .22f));
                int left = start[0] + margin, right = end[0] - margin;
                if (BeamCountEvidence.continuousBeamRail(gray, width, height, start, slope, left, right, depth)
                        && BeamCountEvidence.continuousBeamRail(source, width, height, start, slope, left, right, depth)
                        && beamEndsOnPaper(gray, source, width, height, end, gap, slope, depth)) {
                    connected++;
                    break;
                }
            }
        }
        return connected == 1;
    }

    private static boolean beamEndsOnPaper(
            byte[] gray, byte[] source, int width, int height,
            int[] tip, float gap, float slope, int depth) {
        int clear = 0;
        for (int offset = Math.round(gap * .25f); offset <= Math.round(gap * .8f); offset++) {
            int x = tip[0] + offset;
            int y = Math.round(tip[1] + slope * offset) - depth;
            if (x >= width || y < 1 || y >= height - 1) return false;
            boolean blank = true;
            for (int d = -1; d <= 1; d++) {
                int pixel = (y + d) * width + x;
                if ((gray[pixel] & 255) < 185 || (source[pixel] & 255) < 185) blank = false;
            }
            clear = blank ? clear + 1 : 0;
            if (clear >= Math.max(3, Math.round(gap * .25f))) return true;
        }
        return false;
    }

    /** A small isolated dot above/below a full head is an articulation, not another pitch. */
    static List<Component> articulationDotHeads(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<Component> heads,
            List<Staff> staffs) {
        List<Component> dots = new ArrayList<>();
        for (Component candidate : heads) {
            Staff staff = nearestHeadStaff(staffs, candidate.centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            float w = candidate.maxX() - candidate.minX() + 1f;
            float h = candidate.maxY() - candidate.minY() + 1f;
            if (w > gap * .75f || h > gap * .75f || candidate.area() > gap * gap * .36f) continue;
            if (Math.max(w, h) > Math.min(w, h) * 1.6f
                    && !LedgerSpaceOwnership.rawRoundArticulationDot(labels, gray, width, height, candidate, gap))
                continue;
            // The broad semantic stem window can borrow the main note's stem.
            // Trace contiguous raw ink from this component when pixels exist.
            if (gray != null
                    ? attachedRawStem(gray, width, height, candidate, gap) != null
                    : hasAttachedStem(labels, width, height, candidate, gap)) continue;
            for (Component main : heads) {
                if (main == candidate
                        || nearestHeadStaff(staffs, main.centerY()) != staff
                        || main.area() < candidate.area() * 2.5f) continue;
                float distance = Math.abs(main.centerY() - candidate.centerY());
                if (Math.abs(main.centerX() - candidate.centerX()) <= gap * .90f
                        && distance >= gap * .78f
                        && distance <= gap * 2.5f
                        && main.maxX() - main.minX() + 1 >= gap * .85f) {
                    dots.add(candidate);
                    break;
                }
            }
        }
        return dots;
    }

    /**
     * Beams already encode eighth notes and shorter values. For otherwise identical un-beamed
     * notes, read the two features that spacing cannot provide: a stem distinguishes whole notes,
     * and an open notehead distinguishes half/whole notes from quarters. Keeping this written value
     * on the event prevents engraving spacing from randomly changing playback speed.
     */
    /** Fail closed: every absent source, unexplained member or independently
     * supported head/stem/subset/other-shape alternative retains the proposal. */
    static boolean completeDefaultQuarterSlur(
            ExactComponentMembers.Collector source,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            Staff staff,
            List<Component> heads,
            PrintedValueDecision value,
            List<String> admissions) {
        if (gray == null
                || source == null
                || !value.reachedOpaqueDefaultQuarter()
                || value.inputBeamCount() != 0) return false;
        try {
            var nearby = new ArrayList<Component>();
            float margin = staff.gap * 4;
            for (Component other : heads) {
                if (other.maxX() >= head.minX() - margin
                        && other.minX() <= head.maxX() + margin
                        && other.maxY() >= head.minY() - margin
                        && other.minY() <= head.maxY() + margin) nearby.add(other);
            }
            var proof =
                    UnverifiedDefaultQuarterGate.prove(
                            source,
                            head,
                            value,
                            admissions,
                            labels,
                            gray,
                            width,
                            height,
                            nearby,
                            staff.top,
                            staff.gap,
                            (region, members) -> {
                                Component part =
                                        new Component(
                                                region.area(),
                                                region.left(),
                                                region.right(),
                                                region.top(),
                                                region.bottom(),
                                                region.centerX(),
                                                region.centerY());
                                if (hasOpenCenter(labels, gray, width, height, part, staff.gap)
                                        || hasAttachedStem(labels, width, height, part, staff.gap)
                                        || attachedRawStem(gray, width, height, part, staff.gap)
                                                != null
                                        || LedgerSpaceOwnership.unpitchedCrossHead(gray, width, height, part, staff)
                                                != null
                                        || CompactFilledHeadCore.isFilled(
                                                labels,
                                                gray,
                                                width,
                                                height,
                                                part.minX(),
                                                part.minY(),
                                                part.maxX(),
                                                part.maxY(),
                                                part.centerX(),
                                                part.centerY(),
                                                staff.gap)
                                        || PaleFilledHeadCore.isFilled(
                                                gray,
                                                width,
                                                height,
                                                part.minX(),
                                                part.minY(),
                                                part.maxX(),
                                                part.maxY(),
                                                part.centerX(),
                                                part.centerY(),
                                                staff.gap)
                                        || WholeHeadPocketEvidence.proved(
                                                gray, width, height, part.minX(), part.minY(),
                                                part.maxX(), part.maxY(), staff.gap)) return true;
                                var body =
                                        ProposedFilledBodyCaller.inspect(
                                                labels, gray, width, height, members, staff.gap);
                                return body.core() != null
                                        || !CompactLedgerSteps.sideBySideSeconds(labels, width, part, staff.gap)
                                                .isEmpty();
                            },
                            new SlurEvidenceBudget(180_000_000, 30_000_000));
            return proof != null && proof.matches(source, head);
        } catch (SlurEvidenceBudget.Unknown unknown) {
            return false;
        }
    }

    static float detectUnbeamedDuration(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int beamCount) {
        return detectUnbeamedDuration(labels, gray, width, height, head, gap, beamCount, List.of());
    }

    static float detectUnbeamedDuration(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int beamCount,
            List<Component> heads) {
        return detectPrintedValue(
                labels, gray, width, height, head, gap, beamCount, heads, null).value();
    }

    /** A small semantic fragment inside a diamond does not supply a whole-note counter. */
    static int openDiamondPairShaft(
            byte[] labels, byte[] gray, int width, int height, Component fragment,
            List<Component> symbols, float gap) {
        if (gray == null || gap < 8
                || fragment.area() > gap * gap * .21f
                || fragment.maxX() - fragment.minX() + 1 > gap * .65f
                || fragment.maxY() - fragment.minY() + 1 > gap * .65f) return 0;
        Component lower = null;
        for (Component s : symbols) {
            if (!diamondSized(s, gap)
                    || fragment.minX() < s.minX() || fragment.maxX() > s.maxX()
                    || fragment.minY() < s.minY() || fragment.maxY() > s.maxY()
                    || Math.abs(s.centerX() - fragment.centerX()) > gap * .26f
                    || Math.abs(s.centerY() - fragment.centerY()) > gap * .26f) continue;
            if (lower != null) return 0;
            lower = s;
        }
        if (lower == null) return 0;
        int[] shaft = attachedRawStem(gray, width, height, lower, gap);
        if (shaft == null || shaft[2] != -1 || Math.abs(lower.maxX() - shaft[0]) > 2
                || CurvedFlagEvidence.hasCurvedFlag(labels, gray, width, height, lower, gap, shaft[0], shaft[1], true)
                || WholeHeadPocketEvidence.proved(gray, width, height,
                        fragment.minX(), fragment.minY(), fragment.maxX(), fragment.maxY(), gap)) return 0;
        if (!ArtificialHarmonics.shaftCrossedDiamond(
                gray, width, height, lower.centerX(), lower.centerY(), gap, shaft[0], 1, true)) return 0;
        for (Component s : symbols) {
            float distance = lower.centerY() - s.centerY();
            if (!diamondSized(s, gap) || distance < gap * 1.32f || distance > gap * 1.7f
                    || Math.abs(s.centerX() - lower.centerX()) > gap * .2f
                    || Math.abs(s.maxX() - shaft[0]) > 2) continue;
            int[] other = attachedRawStem(gray, width, height, s, gap);
            if (other == null || !java.util.Arrays.equals(shaft, other)) continue;
            int start = Math.round(s.centerY()), end = Math.round(lower.centerY());
            boolean joined = true;
            for (int y = start; y <= end; y++)
                if ((gray[y * width + shaft[0]] & 255) >= 170) {
                    joined = false;
                    break;
                }
            if (joined && ArtificialHarmonics.shaftCrossedDiamond(
                    gray, width, height, s.centerX(), s.centerY(), gap, shaft[0], 1, true)
                    && FloatingTremoloPairs.sharedBareStemClear(gray, width, height, s, gap, shaft)) return 1;
        }
        return 0;
    }

    private static boolean diamondSized(Component shape, float gap) {
        int w = shape.maxX() - shape.minX() + 1, h = shape.maxY() - shape.minY() + 1;
        return w >= gap * .9f && w <= gap * 1.4f
                && h >= gap * .9f && h <= gap * 1.4f
                && shape.area() >= gap * gap * .46f;
    }

    static boolean hasTallOpenGlyphFragment(byte[] gray, int width, int height,
            Component head, float gap) {
        return WholeHeadPocketEvidence.tallOpenGlyphFragment(gray, width, height,
                head.minX(), head.minY(), head.maxX(), head.maxY(), head.centerX(), head.centerY(), head.area(), gap)
                && attachedRawStem(gray, width, height, head, gap) == null;
    }

    // A bright wedge between stacked filled thirds can look like a hollow counter.
    // The shaft must continue across both filled centers to the same beam.
    private static boolean beamedFilledThird(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            Component head, List<Component> heads, float gap) {
        if (labels == null || gray == null || gray == raw || gap < 10 || gap > 36
                || !FilledHeadContours.filledThirdCore(labels, gray, w, head, gap)
                || !FilledSparseBeamHead.completeInterior(raw, w, h, head.centerX(), head.centerY(), gap)) return false;
        int[] shaft = attachedRawStem(raw, w, h, head, gap, 2, 170);
        if (shaft == null) return false;
        for (var peer : heads) {
            if (Math.abs(head.centerX() - peer.centerX()) > .16f * gap
                    || Math.abs((head.centerY() - peer.centerY()) * shaft[2] - gap) > .17f * gap
                    || !FilledHeadContours.filledThirdCore(labels, gray, w, peer, gap)
                    || !FilledSparseBeamHead.completeInterior(raw, w, h, peer.centerX(), peer.centerY(), gap)) continue;
            int[] other = attachedRawStem(raw, w, h, peer, gap, 2, 170);
            if (other != null && other[2] == shaft[2] && Math.abs(other[0] - shaft[0]) <= .15f * gap
                    && Math.abs(other[1] - shaft[1]) <= .25f * gap) return true;
        }
        return false;
    }

    static PrintedValueDecision detectPrintedValue(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            float gap,
            int beamCount,
            List<Component> heads,
            byte[] annotationGray) {
        var facts = new ArrayList<String>();
        if (gray == null || gray.length != (long) width * height)
            facts.add("SEMANTIC_FILL_ONLY_NO_VALID_RAW_PLANE");
        boolean stem = hasAttachedStem(labels, width, height, head, gap);
        boolean open = hasOpenCenter(labels, gray, width, height, head, gap);
        if (!open && beamCount > 0 && !stem
                && narrowWholeCounter(labels, gray, annotationGray, width, height, head, heads, gap)) {
            open = true;
            facts.add("NARROW_WHOLE_COUNTER_IN_CHORD");
        }
        facts.add(open ? "OPEN_CENTER_OBSERVED" : "NO_OPEN_CENTER_OBSERVED_NOT_A_FILLED_PROOF");
        if (open
                && beamCount > 0
                && (PaleFilledHeadCore.isFilled(
                                gray,
                                width,
                                height,
                                head.minX(),
                                head.minY(),
                                head.maxX(),
                                head.maxY(),
                                head.centerX(),
                                head.centerY(),
                                gap)
                        || CompactFilledHeadCore.isFilled(
                                labels,
                                gray,
                                width,
                                height,
                                head.minX(),
                                head.minY(),
                                head.maxX(),
                                head.maxY(),
                                head.centerX(),
                                head.centerY(),
                                gap))) {
            open = false;
            facts.add("PALE_OR_COMPACT_FILLED_PRESERVATION_VETO");
        }
        if (open && stem && beamCount == 2
                && beamedFilledThird(labels, gray, annotationGray, width, height, head, heads, gap)) {
            open = false;
            facts.add("STACKED_FILLED_THIRD_ON_SHARED_SHAFT");
        }
        boolean opaque = !open;
        if (open && gray != null && beamCount == 0) {
            int[] completeMembers = completeHeadMembers(labels, width, height, head);
            if (completeMembers != null) {
                ProposedFilledBodyCaller.Result body =
                        ProposedFilledBodyCaller.inspect(
                                labels, gray, width, height, completeMembers, gap);
                if (ProposedFilledBodyCaller.retainedComponentExactly(completeMembers, body)
                        && !ProposedFilledBodyCaller.retainPriorOpenEvidence(true, body)) {
                    open = false;
                    facts.add("PROPOSED_FILLED_BODY_ONLY_VETO");
                }
            }
        }
        facts.add(stem ? "SEMANTIC_STEM_OBSERVED" : "NO_SEMANTIC_STEM_OBSERVED");
        if (opaque && stem && beamCount == 0
                && blurredHalfPocket(gray, annotationGray, width, height, head, gap)) {
            open = true;
            facts.add("BLURRED_DIAGONAL_HALF_POCKET");
        }
        boolean divided = opaque && stem && beamCount == 0 && gray != null
                && head.maxX() - head.minX() + 1 >= gap * 1.1f
                && head.maxX() - head.minX() + 1 <= gap * 1.8f
                && head.maxY() - head.minY() + 1 >= gap * .8f
                && head.maxY() - head.minY() + 1 <= gap * 1.5f
                && ShadedHollowPocket.dividedCounter(labels, gray, width, height, head.centerX(), head.centerY(), gap)
                && completeHeadMembers(labels, width, height, head) != null
                && attachedRawStem(gray, width, height, head, gap) != null;
        // A single counter cannot certify the length of a stacked attack.
        if (divided) {
            for (var other : heads) {
                if (other != head && Math.abs(other.centerX() - head.centerX()) < gap * .45f
                        && Math.abs(other.centerY() - head.centerY()) < gap * 4.5f) {
                    divided = false;
                    break;
                }
            }
        }
        if (divided) {
            open = true;
            facts.add("DIVIDED_HOLLOW_COUNTER");
        }
        boolean needsShaft = open && !stem && beamCount == 0;
        if (!open && !stem && beamCount == 0
                && WholeHeadPocketEvidence.shortLedgerPocket(
                        gray, width, height, head.minX(), head.minY(), head.maxX(), head.maxY(),
                        head.centerX(), head.centerY(), gap)
                && attachedRawStem(gray, width, height, head, gap) == null) {
            open = true;
            facts.add("SHORT_LEDGER_SPLIT_OPENING");
        }
        // A horizontal whole oval can sit immediately below a separate melody
        // head. Nearby semantic stem pixels do not establish physical attachment.
        if (open
                && stem
                && gray != null
                && head.maxX() - head.minX() + 1 >= gap * 1.7f
                && head.maxY() - head.minY() + 1 <= gap * 1.25f
                && attachedRawStem(
                                gray,
                                width,
                                height,
                                head,
                                gap,
                                Math.max(1, Math.round(gap * .16f)),
                                205)
                        == null) {
            stem = false;
            facts.add("WIDE_OVAL_NO_RAW_SHAFT_VETO");
        }
        if (open
                && stem
                && gray != null
                && wideOpenChordHasNoExteriorShaft(labels, gray, width, height, head, heads, gap)) {
            stem = false;
            facts.add("WIDE_CHORD_NO_EXTERIOR_SHAFT_VETO");
        }
        if (open
                && stem
                && gray != null
                && !hasStemAtHead(labels, width, height, head, gap)
                && attachedRawStem(gray, width, height, head, gap) == null) {
            stem = false;
            facts.add("NO_LOCAL_OR_RAW_SHAFT_VETO");
        }
        if (open
                && stem
                && WholeHeadPocketEvidence.proved(
                        gray, width, height, head.minX(), head.minY(), head.maxX(), head.maxY(), gap)) {
            stem = false;
            facts.add("WHOLE_HEAD_POCKET_STEM_VETO");
        }
        if (needsShaft && mislabelledHollowHeadShaft(
                labels, gray, annotationGray, width, height, head, gap)) {
            stem = true;
            facts.add("HOLLOW_SHAFT_LABELLED_SYMBOL");
        }
        if (open && stem && beamCount == 0
                && displacedStemOwner(labels, gray, width, height, head, heads, gap)) {
            stem = false;
            facts.add("OFFSET_HALF_OWNS_SHAFT");
        }
        if (open)
            return new PrintedValueDecision(
                    labels,
                    gray,
                    width,
                    height,
                    head,
                    stem ? ScoreNoteEvent.DURATION_HALF : ScoreNoteEvent.DURATION_WHOLE,
                    beamCount,
                    stem
                            ? PrintedValueExit.OPEN_WITH_STEM_HALF
                            : PrintedValueExit.OPEN_WITHOUT_STEM_WHOLE,
                    facts);
        if (beamCount > 0)
            return new PrintedValueDecision(
                    labels,
                    gray,
                    width,
                    height,
                    head,
                    ScoreNoteEvent.DURATION_UNKNOWN,
                    beamCount,
                    PrintedValueExit.BEAMED_INPUT,
                    facts);
        // A filled head is a quarter even when a thin stem was missed by segmentation. Treating it
        // as unknown would send the renderer back to noisy horizontal spacing.
        return new PrintedValueDecision(
                labels,
                gray,
                width,
                height,
                head,
                ScoreNoteEvent.DURATION_QUARTER,
                beamCount,
                PrintedValueExit.OPAQUE_DEFAULT_QUARTER,
                facts);
    }

    /** An aligned open chord needs a shaft beyond its outer ovals, not just their walls. */
    private static boolean wideOpenChordHasNoExteriorShaft(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            Component head,
            List<Component> heads,
            float gap) {
        List<Component> chord = new ArrayList<>();
        int wideHeads = 0;
        int top = Integer.MAX_VALUE, bottom = Integer.MIN_VALUE;
        for (var other : heads) {
            if (Math.abs(other.centerX() - head.centerX()) > gap * .45f
                    || Math.abs(other.centerY() - head.centerY()) > gap * 3.5f
                    || other.maxX() - other.minX() + 1 < gap * 1.4f
                    || other.maxY() - other.minY() + 1 > gap * 1.25f
                    || other.maxX() - other.minX() + 1 < gap * 1.7f
                            && other.maxY() - other.minY() + 1 > gap * 1.1f
                    || !hasOpenCenter(labels, gray, width, height, other, gap)) continue;
            chord.add(other);
            if (other.maxX() - other.minX() + 1 >= gap * 1.7f) wideHeads++;
            top = Math.min(top, other.minY());
            bottom = Math.max(bottom, other.maxY());
        }
        if (chord.size() < 2 || !chord.contains(head)) return false;
        if (wideHeads == 0 && (chord.size() < 3 || chord.stream()
                .filter(other -> WholeHeadPocketEvidence.proved(
                        gray, width, height, other.minX(), other.minY(),
                        other.maxX(), other.maxY(), gap))
                .limit(2).count() < 2)) return false;
        for (var other : chord) {
            int[] shaft =
                    attachedRawStem(
                            gray,
                            width,
                            height,
                            other,
                            gap,
                            Math.max(1, Math.round(gap * .16f)),
                            205);
            if (shaft != null
                    && (shaft[2] < 0 ? shaft[1] < top - gap * .4f : shaft[1] > bottom + gap * .4f))
                return false;
        }
        return true;
    }

    /** Returns exact 8-connected class-2 head members, or refuses incomplete ownership. */
    static int[] completeHeadMembers(byte[] labels, int width, int height, Component head) {
        return completeHeadMembers(labels, width, height, head, true);
    }

    static int[] completeHeadMembers(byte[] labels, int width, int height, Component head,
            boolean requireEmptyFrame) {
        if (labels == null
                || head == null
                || width < 1
                || height < 1
                || (long) width * height != labels.length
                || head.minX() < 0
                || head.minY() < 0
                || head.maxX() >= width
                || head.maxY() >= height
                || head.maxX() < head.minX()
                || head.maxY() < head.minY()
                || head.area() < 1) return null;
        long boxPixels = (long) (head.maxX() - head.minX() + 1) * (head.maxY() - head.minY() + 1);
        if (boxPixels < head.area() || boxPixels > 65536 || head.area() > boxPixels) return null;
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        boolean[] seen = new boolean[(int) boxPixels];
        int[] queue = new int[(int) boxPixels];
        int seed = -1, total = 0, allMinX = width, allMinY = height, allMaxX = -1, allMaxY = -1;
        long sumX = 0, sumY = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if ((labels[(head.minY() + y) * width + head.minX() + x] & 255) != 2) continue;
                if (seed < 0) seed = i;
                total++;
                int ax = head.minX() + x, ay = head.minY() + y;
                allMinX = Math.min(allMinX, ax);
                allMaxX = Math.max(allMaxX, ax);
                allMinY = Math.min(allMinY, ay);
                allMaxY = Math.max(allMaxY, ay);
                sumX += ax;
                sumY += ay;
            }
        }
        if (seed < 0
                || total != head.area()
                || allMinX != head.minX()
                || allMaxX != head.maxX()
                || allMinY != head.minY()
                || allMaxY != head.maxY()
                || Float.floatToIntBits(sumX / (float) total) != Float.floatToIntBits(head.centerX())
                || Float.floatToIntBits(sumY / (float) total) != Float.floatToIntBits(head.centerY()))
            return null;
        int read = 0, end = 1;
        queue[0] = seed;
        seen[seed] = true;
        while (read < end) {
            int p = queue[read++], x = p % w, y = p / w;
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dy == 0) continue;
                    int xx = x + dx, yy = y + dy;
                    if (xx < 0 || xx >= w || yy < 0 || yy >= h) continue;
                    int n = yy * w + xx;
                    if (seen[n] || (labels[(head.minY() + yy) * width + head.minX() + xx] & 255) != 2)
                        continue;
                    seen[n] = true;
                    queue[end++] = n;
                }
        }
        if (end != head.area()) return null;
        // A class-2 neighbor just outside the reported bounds means the captured component was
        // incomplete.
        for (int y = -1; y <= h; y++)
            for (int x = -1; x <= w; x++) {
                if (x >= 0 && x < w && y >= 0 && y < h) continue;
                int ax = head.minX() + x, ay = head.minY() + y;
                if (ax >= 0
                        && ax < width
                        && ay >= 0
                        && ay < height
                        && (labels[ay * width + ax] & 255) == 2) {
                    if (requireEmptyFrame) return null;
                    for (int yy = Math.max(0, y - 1); yy <= Math.min(h - 1, y + 1); yy++)
                        for (int xx = Math.max(0, x - 1); xx <= Math.min(w - 1, x + 1); xx++)
                            if (seen[yy * w + xx]) return null;
                }
            }
        int[] members = new int[end];
        for (int i = 0; i < end; i++) {
            int p = queue[i];
            members[i] = (head.minY() + p / w) * width + head.minX() + p % w;
        }
        return members;
    }

    static boolean hollowSecondLedger(Map<Component,Integer> open, Component head, Staff staff,
            byte[] gray, byte[] raw, int w, int h) {
        if (staff.count != 2 || staff.index != 0 || open.getOrDefault(head, 0) != 1 || !RasterEvidence.sameRaster(gray, raw))
            return false;
        float gap = staff.pitchGap;
        if (gap < 9 || gap > 28 || Math.abs(head.centerY() - staff.pitchBottom - 2 * gap) > .24f * gap)
            return false;
        for (var partner : open.entrySet()) {
            var b = partner.getKey();
            if (partner.getValue() != 1 || b.centerX() - head.centerX() < gap || b.centerX() - head.centerX() > 1.6f * gap
                    || head.centerY() - b.centerY() < .34f * gap || head.centerY() - b.centerY() > .68f * gap) continue;
            return secondRails(gray, raw, w, h, Math.round(head.centerX()), Math.round(head.centerY()), gap);
        }
        return false;
    }

    static boolean secondRails(byte[] gray, byte[] raw, int w, int h, int x, int y, float gap) {
        int span = Math.round(.93f * gap), d = Math.round(.16f * gap);
        if (x < span || x + span >= w || y - Math.round(gap) < d || y + d >= h) return false;
        for (int k = 0; k < 2; k++) {
            int center = y - k * Math.round(gap), best = 0;
            for (int j = center - d; j <= center + d; j++) {
                int hits = 0;
                for (int i = j * w + x - span; i <= j * w + x + span; i++)
                    if ((gray[i] & 255) < 192 && (raw[i] & 255) < 192) hits++;
                best = Math.max(best, hits);
            }
            if (best < .85f * (2 * span + 1)) return false;
        }
        return true;
    }

    // The narrow mask below a black head can hide two open heads sharing
    // an opposite shaft. Require separate closed counters in both exposures.
    static boolean stackedOpenPockets(byte[] gray, int w, int x, int cy, float gap) {
        if (gray == null || w <= 0 || gap < 8 || gap > 36) return false;
        int radius = Math.round(gap * .79f), dy = Math.round(gap * .23f);
        if (x < radius || x + radius >= w || cy < dy
                || cy + Math.round(gap * 1.6f) >= gray.length / w) return false;
        for (int center : new int[]{cy, cy + Math.round(gap)}) {
            int open = 0, floor = 0;
            for (int y = center - dy; y <= center + dy; y++) {
                int left = 0, right = 0, white = 0;
                for (int i = -radius; i <= radius; i++) {
                    int px = gray[y*w+x+i] & 255;
                    if (Math.abs(i) <= gap * .2f && px >= 198) white++;
                    if (i <= -gap * .28f && px < 170) left++;
                    if (i >= gap * .28f && px < 170) right++;
                }
                if (white >= gap * .28f && left >= 2 && right >= 2) open++;
            }
            for (int y = center + dy; y <= center + Math.round(gap*.57f); y++) {
                int ink = 0;
                for (int i = -dy; i <= dy; i++) if ((gray[y*w+x+i] & 255) < 145) ink++;
                floor = Math.max(floor, ink);
            }
            if (open < gap * .19f || floor < gap * .25f) return false;
        }
        return true;
    }

    // A rule can leave only a narrow island of paper in a whole note. A remote flag
    // is weaker evidence than a closed counter and a matching stemless chord member.
    private static boolean narrowWholeCounter(
            byte[] labels, byte[] gray, byte[] raw, int width, int height,
            Component head, List<Component> heads, float gap) {
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (gray == null || gray.length != (long) width * height || gap < 8
                || head.minX() < 0 || head.maxX() >= width || head.minY() < 0 || head.maxY() >= height
                || w < 1.7f * gap || w > 2.2f * gap || h < .8f * gap || h > 1.22f * gap
                || w < 1.55f * h || (long) w * h > 32768
                || attachedRawStem(gray, width, height, head, gap) != null
                || HollowHeadEvidence.filledSecondCores(labels, gray, width, head, gap)) return false;
        int area = Math.max(6, Math.round(gap * gap * .04f));
        int rows = Math.max(3, Math.round(gap * .20f));
        if (!WholeHeadPocketEvidence.hasEnclosedOpening(gray, width, height, head.minX(), head.minY(),
                head.maxX(), head.maxY(), head.centerX(), head.centerY(), gap, area, rows)) return false;
        if (raw != null && raw != gray && raw.length == gray.length
                && !WholeHeadPocketEvidence.hasEnclosedOpening(raw, width, height, head.minX(), head.minY(),
                        head.maxX(), head.maxY(), head.centerX(), head.centerY(), gap, area, rows)) return false;
        for (var peer : heads) {
            float dy = Math.abs(peer.centerY() - head.centerY());
            if (dy < gap || dy > 5 * gap || Math.abs(peer.centerX() - head.centerX()) > gap * .28f
                    || Math.abs(peer.maxX() - peer.minX() + 1 - w) > .25f * gap
                    || Math.abs(peer.maxY() - peer.minY() + 1 - h) > .25f * gap) continue;
            if (!hasAttachedStem(labels, width, height, peer, gap)
                    && attachedRawStem(gray, width, height, peer, gap) == null
                    && hasOpenCenter(labels, gray, width, height, peer, gap)) return true;
        }
        return false;
    }

    // Blur closes the white counter of a half note before it erases its two
    // parallel rims. Verify the inclined channel on both images and require
    // a real shaft at the expected edge, including a shared chord shaft.
    private static boolean blurredHalfPocket(byte[] gray, byte[] raw,
            int width, int height, Component head, float gap) {
        int w = head.maxX() - head.minX() + 1, h = head.maxY() - head.minY() + 1;
        if (gray == null || raw == null || gray == raw || gray.length != (long) width * height
                || raw.length != gray.length || !(gap >= 10 && gap <= 28)
                || w < 1.05f * gap || w > 1.65f * gap || h < .83f * gap || h > 1.55f * gap || h > w
                || head.centerX() < gap || head.centerY() < gap
                || head.centerX() + gap >= width || head.centerY() + gap >= height) return false;
        int x = Math.round(head.centerX()), y = Math.round(head.centerY());
        if (!slantedChannel(gray, width, x, y, gap)
                || !slantedChannel(raw, width, x, y, gap)) return false;
        int[] shaft = attachedRawStem(gray, width, height, head, gap);
        if (shaft == null) return false;
        float side = (head.centerX() - shaft[0]) * shaft[2];
        return side >= gap * .36f && side <= gap * .86f
                && (shaft[1] - head.centerY()) * shaft[2] >= gap * 1.85f;
    }

    private static boolean slantedChannel(byte[] ink, int width, int x, int y, float gap) {
        int r = Math.round(.25f * gap), offset = r * width + Math.round(.65f * r);
        int channel = 0, upper = 0, lower = 0;
        for (int i = -r; i <= r; i++) {
            int at = (y - Math.round(.54f * i)) * width + x + i;
            int v = ink[at] & 255;
            if (v < 76) return false;
            channel += v;
            upper += ink[at - offset] & 255;
            lower += ink[at + offset] & 255;
        }
        int n = 2 * r + 1;
        return channel >= n * 108 && channel <= n * 210 && Math.max(upper, lower) <= n * 125
                && channel - Math.max(upper, lower) >= n * 36;
    }

    /** A hollow raw recovery needs turning oval walls, not a wedge closed by staff rules. */
    /** A projected half-note shaft can retain its physical ink under a generic symbol label. */
    private static boolean mislabelledHollowHeadShaft(
            byte[] labels, byte[] gray, byte[] raw, int width, int height, Component head, float gap) {
        int ovalWidth = head.maxX() - head.minX() + 1, ovalHeight = head.maxY() - head.minY() + 1;
        if (gray == null || raw == null || gap < 8 || gap > 40
                || ovalWidth < gap || ovalWidth > gap * 1.5f
                || ovalHeight < gap * .7f || ovalHeight > gap * 1.3f) return false;

        int[] shaft = attachedRawStem(gray, width, height, head, gap);
        if (shaft == null) return false;
        int[] original = raw == gray ? shaft : attachedRawStem(raw, width, height, head, gap);
        if (original == null || original[2] != shaft[2]
                || Math.abs(shaft[0] - original[0]) > gap * .16f
                || Math.abs(shaft[1] - original[1]) > gap * .2f) return false;
        int direction = shaft[2], edge = direction < 0 ? head.maxX() : head.minX();
        int centerY = Math.round(head.centerY());
        int length = (shaft[1] - centerY) * direction;
        if (length < gap * 2.75f || length > gap * 4.5f
                || Math.abs(shaft[0] - edge) > gap * .27f) return false;

        int radius = Math.max(1, Math.round(gap * .1f));
        int start = Math.round(gap * .42f), end = length - Math.round(gap * .16f);
        int symbolRows = 0;
        for (int d = start; d <= end; d++) {
            int y = centerY + d * direction;
            for (int x = Math.max(0, shaft[0] - radius); x <= Math.min(width - 1, shaft[0] + radius); x++) {
                int at = y * width + x;
                if (labels[at] == OmrMeasurePostProcessor.SYMBOL && (gray[at] & 255) < 185) {
                    symbolRows++;
                    break;
                }
            }
        }
        return symbolRows * 5 >= (end - start + 1) * 4
                && ownsHollowShaftInk(gray, width, height, head, gap, direction)
                && (raw == gray || ownsHollowShaftInk(raw, width, height, head, gap, direction));
    }

    private static boolean ownsHollowShaftInk(
            byte[] gray, int width, int height, Component head, float gap, int direction) {
        return PrintedStemMetadata.detect(gray, width, height, head.minX(), head.maxX(),
                        head.minY(), head.maxY(), head.centerX(), head.centerY(), gap, 0) == -direction
                && HollowChordRecovery.enclosedHollowInk(gray, width, head, true)
                && HollowChordRecovery.independentHollowContours(gray, width, height, head, gap)
                && !WholeHeadPocketEvidence.proved(
                        gray, width, height, head.minX(), head.minY(), head.maxX(), head.maxY(), gap);
    }

    private static boolean displacedStemOwner(byte[] labels, byte[] gray, int width, int height,
            Component low, List<Component> heads, float gap) {
        if (gray == null || heads == null || low.maxX() - low.minX() + 1 < gap * 1.4f
                || attachedRawStem(gray, width, height, low, gap) != null) return false;
        for (var outer : heads) {
            float dy = outer.centerY() - low.centerY();
            if (dy < gap * .32f || dy > gap * .72f
                    || outer.centerX() - low.centerX() < gap * 1.30f
                    || outer.centerX() - low.centerX() > gap * 1.85f) continue;
            for (var high : heads)
                if (Math.abs(high.centerX() - low.centerX()) <= gap * .24f
                        && Math.abs(low.centerY() - high.centerY() - gap) <= gap * .18f
                        && OpposedStemTips.mixedHollows(labels, gray, width, height, high, low, outer, gap)) return true;
        }
        return false;
    }
}
