// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.OmrScoreInterpreter.TIE_PROBE_SLOTS;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;

final class TieArcEvidence {
    private TieArcEvidence() {}

    static boolean hasTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            DetectedNote previous,
            DetectedNote current) {
        return hasTieArc(labels, gray, width, height, previous, current, null);
    }

    static boolean hasTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            DetectedNote previous,
            DetectedNote current,
            TieFrame frame) {
        return hasTieArc(labels, gray, width, height, previous, current, frame, false);
    }

    static boolean hasTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            DetectedNote previous,
            DetectedNote current,
            TieFrame frame,
            boolean extendedShoulders) {
        if (!systemBreakTieCandidate(previous, current, width)
                && wideSystemTieCandidate(gray, width, height, previous, current)) {
            var incoming = wideTieEndpoint(current);
            boolean sustained = ScoreNoteTiming.hasIndependentSustain(previous.event())
                    && (ScoreNoteTiming.hasIndependentSustain(current.event())
                            || current.event().beamCount() == 0
                                    && current.event().unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER
                                    && current.event().augmentationDots() == 0
                                    && current.event().tupletDivisor() == 1
                                    && OpposedBeamEvidence.filledBeamEndpointCore(gray, width, height, current.head(), current.staffGap())
                                    && !WholeHeadPocketEvidence.hasEnclosedOpening(gray, width, height,
                                            current.head().minX(), current.head().minY(), current.head().maxX(), current.head().maxY(),
                                            current.head().centerX(), current.head().centerY(), current.staffGap()));
            for (int side : new int[] {-1, 1}) {
                if (!hasSystemEndTieArc(labels, gray, width, height, previous, true, side)) continue;
                // The adjacent physical staff proof also admits a complete returning shoulder
                // on a held note, even when the printed system spacing is wide.
                if (WideSystemIncomingTieProof.incoming(gray, width, height, incoming, side) != null
                        || sustained && hasSystemEndTieArc(labels, gray, width, height, current, false, side))
                    return true;
            }
        }
        if (systemBreakTieCandidate(previous, current, width)) {
            if (gray == null || gray.length != labels.length) return false;
            for (int side : new int[] {-1, 1})
                if (hasSystemEndTieArc(labels, gray, width, height, previous, true, side)
                        && hasSystemEndTieArc(labels, gray, width, height, current, false, side))
                    return true;
            if (previous.event().beamCount() == 1
                    && VerifiedStaffTieRidge.overFinalBar(gray, width, height, previous.head().centerX(),
                            previous.head().centerY(), previous.staffGap(), previous.event().staffStep())
                    && hasSystemEndTieArc(labels, gray, width, height, current, false, -1))
                return true;
            // A ledger whole note can start its outgoing arc far inside a wide terminal bar.
            // Extend only the long arc search, after the independent short incoming end.
            return previous.event().staffStep() >= 10
                    && previous.event().unbeamedDurationBeats() >= 4
                    && current.event().unbeamedDurationBeats() >= 4
                    && WideSystemIncomingTieProof.adjacentSystems(
                            gray, width, height, wideTieEndpoint(previous), wideTieEndpoint(current))
                    && hasSystemEndTieArc(labels, gray, width, height, current, false, 1)
                    && hasSystemEndTieArc(labels, gray, width, height, previous, true, 1, null, true);
        }
        int left = Math.max(0, previous.head().maxX() + 1);
        int right = Math.min(width - 1, current.head().minX() - 1);
        float gap = Math.max(2f, (previous.staffGap() + current.staffGap()) * .5f);
        if (right <= left) return false;
        float centerY = (previous.head().centerY() + current.head().centerY()) * .5f;
        if (right - left + 1 < gap * 1.3f
                && current.head().centerX() - previous.head().centerX() + 1 < gap * 1.8f)
            return gray != null && labels != null && gray.length == labels.length
                    && SystemTieEvidence.shortBeamedTieCandidate(previous, current, gap, gray, width, height)
                    && hasPrintedTieArc(labels, gray, width, height,
                            Math.round(previous.head().centerX()), Math.round(current.head().centerX()),
                            centerY, gap, false, frame);
        if (current.event().measureIndex() == previous.event().measureIndex()
                && current.head().centerX() - previous.head().centerX() <= gap * 2.5f
                && Math.abs(current.head().centerY() - previous.head().centerY()) <= gap * .15f
                && ShadedCompactTieRidge.shortInterheadArc(
                        gray, width, height, left, right, centerY, gap)) return true;
        if (current.event().staffStep() == 1 && previous.event().staffStep() == 1
                && current.event().measureIndex() == previous.event().measureIndex()
                && Math.abs(current.head().centerY() - previous.head().centerY()) <= gap * .15f
                && current.head().centerX() - previous.head().centerX() <= gap * 3.2f
                && ShadedCompactTieRidge.belowVerifiedLocalBottomRule(gray, width, height,
                        left, right, centerY, gap)) return true;
        if (frame != null && right - left <= gap * 6) {
            for (float overlap : new float[] {0, .3f, .6f}) {
                int a =
                        Math.max(
                                Math.round(previous.head().centerX()),
                                left - Math.round(gap * overlap));
                int b =
                        Math.min(
                                Math.round(current.head().centerX()),
                                right + Math.round(gap * overlap));
                if (VerifiedStaffTieRidge.proved(
                        labels,
                        gray,
                        width,
                        height,
                        a,
                        b,
                        previous.head().centerX(),
                        previous.head().centerY(),
                        current.head().centerX(),
                        current.head().centerY(),
                        current.event().staffStep(),
                        frame.track())) return true;
            }
            if (VerifiedStaffTieRidge.provedAtHeadBounds(
                    labels,
                    gray,
                    width,
                    height,
                    previous.head().minX(),
                    current.head().maxX(),
                    previous.head().centerX(),
                    previous.head().centerY(),
                    current.head().centerX(),
                    current.head().centerY(),
                    current.event().staffStep(),
                    frame.track())) return true;
        }
        if (gray != null && gray.length == labels.length) {
            // One clear staff space can contain a complete miniature tie.
            if (right - left + 1 >= gap
                    && hasPrintedTieArc(
                            labels, gray, width, height, left, right, centerY, gap, true, frame))
                return true;
            // A shaded compact tie can have one shoulder under a head and the other
            // close to the opposing rim. Sample each asymmetry without spanning both heads.
            if (previous.event().measureIndex() == current.event().measureIndex()
                    && right - left + 1 < gap
                    && current.head().centerX() - previous.head().centerX() <= gap * 2.5f
                    && Math.abs(current.head().centerY() - previous.head().centerY()) <= gap * .25f) {
                int rim = Math.max(1, Math.round(gap * .25f));
                if (ShadedCompactTieRidge.proved(
                                labels, gray, width, height,
                                Math.round(previous.head().centerX()), right + rim, centerY, gap)
                        || ShadedCompactTieRidge.proved(
                                labels, gray, width, height,
                                left - rim, Math.round(current.head().centerX()), centerY, gap))
                    return true;
            }
            // Engraved ties may begin below the heads, before their horizontal edges.
            // Recover the returning shoulders instead of testing only the flattened middle.
            int overlap = Math.round(gap * (extendedShoulders ? .85f : .6f));
            int arcLeft = Math.max(Math.round(previous.head().centerX()), left - overlap);
            int arcRight = Math.min(Math.round(current.head().centerX()), right + overlap);
            if (hasPrintedTieArc(
                    labels, gray, width, height, arcLeft, arcRight, centerY, gap, false, frame))
                return true;
            // A returning arc can clear the upper rim of a whole-note destination.
            // Recheck that small clearance only between adjacent bars, with raw curve proof.
            if (current.event().unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE
                    && current.event().measureIndex() == previous.event().measureIndex() + 1
                    && current.head().centerX() - previous.head().centerX() <= gap * 5
                    && hasPrintedTieArc(
                            labels, gray, width, height,
                            Math.round(previous.head().centerX()), Math.round(current.head().centerX()),
                            centerY - gap * .125f, gap, true, frame)) return true;
            // A held destination can put the returning curve above the normal shaft window.
            // Keep the two head rims as endpoints and require an adjacent bar and level pitch.
            if (previous.event().beamCount() > 0 && ScoreNoteTiming.hasIndependentSustain(current.event())
                    && current.event().measureIndex() == previous.event().measureIndex() + 1
                    && Math.abs(current.head().centerY() - previous.head().centerY()) <= gap * .12f
                    && current.head().centerX() - previous.head().centerX() <= gap * 7
                    && right - left >= gap * 3
                    && hasPrintedTieArc(labels, gray, width, height, left, right,
                            centerY - gap * .5f, gap, true, null)) return true;
            // Compact returning shoulders can end slightly inside the head bounds.
            // Keep the full dark-curve proof and a staff-scaled overlap limit.
            if (current.head().centerX() - previous.head().centerX() <= gap * 4) {
                int a = Math.max(previous.head().minX(), Math.round(previous.head().centerX() - gap * .2f));
                int b = Math.min(current.head().maxX(), Math.round(current.head().centerX() + gap * .2f));
                if (hasPrintedTieArc(labels, gray, width, height, a, b, centerY, gap, false, frame))
                    return true;
            }
            if (ScoreNoteTiming.hasIndependentSustain(previous.event())
                    && ScoreNoteTiming.hasIndependentSustain(current.event())
                    && hasFlattenedTieArc(
                            labels, gray, width, height, arcLeft, arcRight, centerY, gap))
                return true;
            // Raw pixels must prove a continuous arc; aggregates of staff/beam
            // fragments cannot establish a tie, even after a sustained note.
            return false;
        }
        if (right - left + 1 < gap * 1.3f) return false;
        ArcStats above =
                arcStats(
                        labels,
                        gray,
                        width,
                        height,
                        left,
                        right,
                        Math.round(centerY - gap * 3f),
                        Math.round(centerY - gap * .12f));
        ArcStats below =
                arcStats(
                        labels,
                        gray,
                        width,
                        height,
                        left,
                        right,
                        Math.round(centerY + gap * .12f),
                        Math.round(centerY + gap * 3f));
        return plausibleArc(above, left, right, gap) || plausibleArc(below, left, right, gap);
    }

    /** A complete homologous physical system frame owns a wide returning endpoint. */
    static boolean wideSystemTieCandidate(
            byte[] gray, int width, int height, DetectedNote previous, DetectedNote current) {
        float gap = (previous.staffGap() + current.staffGap()) * .5f;
        if (gray == null
                || gray.length != (long) width * height
                || gap < 5
                || current.event().measureIndex() != previous.event().measureIndex() + 1
                || previous.event().diatonicPitchIdentity() != current.event().diatonicPitchIdentity()
                || current.head().centerY() - previous.head().centerY() <= gap * 6
                || previous.head().centerX() <= width * .5f
                || current.head().centerX() >= width * .35f) return false;
        WideSystemIncomingTieProof.Proof proof =
                WideSystemIncomingTieProof.prove(
                        gray,
                        width,
                        height,
                        wideTieEndpoint(previous),
                        wideTieEndpoint(current),
                        false,
                        1);
        return proof.sameWrittenPitch() && proof.adjacentPhysicalSystems();
    }

    private static WideSystemIncomingTieProof.Endpoint wideTieEndpoint(DetectedNote note) {
        return new WideSystemIncomingTieProof.Endpoint(
                note.event(),
                note.head().minX(),
                note.head().maxX(),
                note.head().minY(),
                note.head().maxY(),
                note.head().centerX(),
                note.head().centerY(),
                note.staffGap());
    }

    static boolean systemBreakTieCandidate(
            DetectedNote previous, DetectedNote current, int width) {
        float gap = (previous.staffGap() + current.staffGap()) * .5f;
        return previous.event().kind() == ScoreNoteEvent.Kind.PITCHED
                && current.event().kind() == ScoreNoteEvent.Kind.PITCHED
                && current.event().measureIndex() == previous.event().measureIndex() + 1
                && current.event().diatonicPitchIdentity() == previous.event().diatonicPitchIdentity()
                && previous.head().centerX()
                        > width
                                * (ScoreNoteTiming.hasIndependentSustain(previous.event())
                                                && ScoreNoteTiming.hasIndependentSustain(
                                                        current.event())
                                        ? .5f
                                        : .65f)
                && current.head().centerX() < width * .35f
                // At opposite page margins a sloped system can compress
                // the visible separation of its lower ledger notes.
                && (current.head().centerY() - previous.head().centerY() > gap * 6
                    || previous.event().staffCount() == 1 && current.event().staffCount() == 1
                            && previous.event().staffStep() < 0 && current.event().staffStep() < 0
                            && previous.head().centerX() - current.head().centerX() > width * .65f
                            && current.head().centerY() - previous.head().centerY() > gap * 5.5f)
                && current.head().centerY() - previous.head().centerY() < gap * 40
                && Math.abs(previous.staffGap() - current.staffGap()) < gap * .2f;
    }

    /**
     * System-end ties retain a returning curve at both printed endpoints. Short strokes and a lone
     * outgoing slur cannot establish continuation.
     */
    private static boolean hasSystemEndTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            DetectedNote note,
            boolean outgoing,
            int side) {
        return hasSystemEndTieArc(labels, gray, width, height, note, outgoing, side, null);
    }

    static boolean hasSystemEndTieArc(
            byte[] labels, byte[] gray, int width, int height, DetectedNote note,
            boolean outgoing, int side, ArcWitness witness) {
        return hasSystemEndTieArc(labels, gray, width, height, note, outgoing, side, witness, false);
    }

    private static boolean hasSystemEndTieArc(
            byte[] labels, byte[] gray, int width, int height, DetectedNote note,
            boolean outgoing, int side, ArcWitness witness, boolean wideLedgerRelease) {
        if (gray == null || gray.length != (long) width * height) return false;
        float gap = note.staffGap();
        int step = Math.max(2, Math.round(gap * .2f));
        int maximumSpan =
                outgoing && ScoreNoteTiming.hasIndependentSustain(note.event())
                        ? (wideLedgerRelease ? 56 : 48)
                        : outgoing ? 14 : 7;
        // Returning shoulders may start underneath a head, as with in-system ties.
        // Keep the complete two-ended raw-curve proof on both systems.
        int inner = -Math.round(gap * .65f), deepest = -Math.round(gap * 1.3f);
        boolean sharedClearances = deepest <= inner && ((long) inner - deepest) % step == 0;
        float maximumCoarseSpan = gap * maximumSpan;
        int firstCoarseSpan = Math.round(gap * (wideLedgerRelease ? 48f : 1.6f));
        int reach = (int) Math.ceil(maximumCoarseSpan + gap * 2 + 4);
        int inward = Math.round(gap * 1.4f);
        int minX = Math.max(0, note.head().minX() - (outgoing ? inward : reach));
        int maxX = Math.min(width - 1, note.head().maxX() + (outgoing ? reach : inward));
        var window = TieShoulderWindow.create(labels, gray, width, height, note.head().centerY(), gap, side, minX, maxX);
        var strokeCache = new DenseTieArcContinuity.StrokeCache();
        for (int band = 0; band < 3; band++) {
            int initial = band == 0 ? step : band == 1 ? inner : deepest;
            float lastClearance = initial == step ? gap * 1.8f : 0;
            if (band == 2 && sharedClearances) lastClearance = Math.min(lastClearance, (long) inner - 1);
            for (int clearance = initial;
                    clearance <= lastClearance;
                    clearance += step) {
                int near = outgoing ? note.head().maxX() + clearance : note.head().minX() - clearance;
                int room = outgoing ? width - 1 - near : near;
                if (near < 0 || near >= width) continue;
                if (window != null && window.excludesShorterSpans(near,
                        Math.min(room, (int) maximumCoarseSpan), outgoing)) continue;
                for (int span = firstCoarseSpan;
                        span <= maximumCoarseSpan && span <= room; span += step) {
                    int left = outgoing ? near : near - span;
                    int right = outgoing ? near + span : near;
                    if (left < 0 || right >= width) continue;
                    if (window != null && window.excludes(left, right)) continue;
                    if (hasContinuousTieArc(
                            labels,
                            gray,
                            width,
                            height,
                            left,
                            right,
                            note.head().centerY(),
                            gap,
                            null,
                            205,
                            side, false, false, null, witness, strokeCache)) return true;
                }
            }
        }
        if (wideLedgerRelease) return false;
        // Preserve the coarse search, then resolve detached miniature outgoing bows.
        // The existing ink, continuity and paired-endpoint requirements still apply.
        int miniatureFirst = Math.max(6, Math.round(gap * .35f));
        int clearanceEnd = Math.round(gap * 1.8f);
        int spanEnd = Math.round(gap * 3f);
        for (int clearance = 0; clearance <= clearanceEnd; clearance++) {
            int near = outgoing ? note.head().maxX() + clearance : note.head().minX() - clearance;
            if (near < 0 || near >= width) continue;
            int maximum = Math.min(spanEnd, outgoing ? width - 1 - near : near);
            if (window != null && window.excludesShorterSpans(near, maximum, outgoing)) continue;
            for (int span = miniatureFirst; span <= maximum; span++) {
                int left = outgoing ? near : near - span;
                int right = outgoing ? near + span : near;
                if (window != null && window.excludes(left, right)) continue;
                if (hasContinuousTieArc(
                        labels, gray, width, height, left, right, note.head().centerY(), gap,
                        null, outgoing ? 205 : 225, side, true, false, null, witness, strokeCache)) return true;
            }
        }
        // A short outgoing bow can start above the head before crossing its outer edge.
        // Require the same complete raw arc and a separately proved matching incoming end.
        if (outgoing) {
            for (int left = Math.round(note.head().centerX()); left < note.head().maxX(); left++) {
                if (left < 0 || left >= width) continue;
                int maximum = Math.min(firstCoarseSpan - 1, width - 1 - left);
                if (window != null && window.excludesShorterSpans(left, maximum, true)) continue;
                for (int span = miniatureFirst; span <= maximum; span++) {
                    int right = left + span;
                    if (right < note.head().maxX() + gap * .35f) continue;
                    if (window != null && window.excludes(left, right)) continue;
                    if (hasContinuousTieArc(
                            labels,
                            gray,
                            width,
                            height,
                            left,
                            right,
                            note.head().centerY(),
                            gap,
                            null,
                            205,
                            side,
                            true,
                            false,
                            null, witness, strokeCache)) return true;
                }
            }
        }
        return false;
    }

    /** Small blank clearances can separate an engraved tie from either head. */
    private static boolean hasPrintedTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float centerY,
            float gap) {
        return hasPrintedTieArc(labels, gray, width, height, left, right, centerY, gap, true);
    }

    private static boolean hasPrintedTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float centerY,
            float gap,
            boolean faintShoulders) {
        return hasPrintedTieArc(
                labels, gray, width, height, left, right, centerY, gap, faintShoulders, null);
    }

    static boolean hasPrintedTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float centerY,
            float gap,
            boolean faintShoulders,
            TieFrame frame) {
        return hasPrintedTieArc(labels, gray, width, height, left, right, centerY, gap,
                faintShoulders, frame, left, right);
    }

    static boolean hasPrintedTieArc(
            byte[] labels, byte[] gray, int width, int height, int left, int right,
            float centerY, float gap, boolean faintShoulders, TieFrame frame,
            int normalLeft, int normalRight) {
        if (faintShoulders
                && ShadedCompactTieRidge.proved(
                        labels, gray, width, height, left, right, centerY, gap)) return true;
        var window = TieShoulderWindow.create(labels, gray, width, height, centerY, gap, 0, left, right);
        int step = Math.max(1, Math.round(gap * .1f));
        int shoulderCount = faintShoulders ? 4 : (int) Math.ceil(gap * .75f / step);
        int clearanceStep = right - left < gap * 2.5f ? 1 : Math.max(1, Math.round(gap * .1f));
        int clearanceCount = Math.round(gap * 1.4f / clearanceStep);
        int longStep = Math.max(1, Math.round(gap * .2f));
        if (window != null) {
            int maxInset = shoulderCount * step;
            if (faintShoulders && right - left < gap * 5)
                maxInset = Math.max(maxInset, clearanceCount * clearanceStep);
            if (right - left >= gap * 5) maxInset = Math.max(maxInset, 5 * longStep);
            if (window.excludesInsets(maxInset)) return false;
        }
        if ((window == null || !window.excludes(left, right)) && hasContinuousTieArc(
                labels, gray, width, height, left, right, centerY, gap, null, 165, 0, false, false,
                frame)) return true;
        // Compact ties leave small gaps beside the heads. Sample both shoulders
        // finely enough to retain the whole returning curve, even at small sizes.
        // Faint ink is allowed only between heads: under a head it can belong
        // to the tail of an unrelated slur. The faint path still requires a dark core.
        // Under-head shoulders can be asymmetric. Keep the raw, dark curve
        // proof while allowing either end to return before the head center.
        // The wider retry only expands the endpoints. When both shifts are whole
        // steps, its interior is a subset of the failed grid on the same frame.
        boolean wider = normalLeft > left || normalRight < right;
        boolean aligned = wider && (normalLeft - left) % step == 0 && (right - normalRight) % step == 0;
        for (int first = 0; first <= shoulderCount; first++)
            for (int last = 0; last <= shoulderCount; last++) {
                if (first == 0 && last == 0) continue;
                int a = left + first * step, b = right - last * step;
                if (b - a < gap) continue;
                if (aligned && a >= normalLeft && b <= normalRight) continue;
                if (window != null && window.excludes(a, b)) continue;
                if (hasContinuousTieArc(
                                labels, gray, width, height, a, b, centerY, gap, null, 165, 0,
                                false, false, frame)
                        || faintShoulders
                                && hasContinuousTieArc(
                                        labels, gray, width, height, a, b, centerY, gap, null, 205,
                                        0, false, false, frame)) return true;
            }
        // Long ties may leave a full staff-space of clearance beside a dot and fade near the heads.
        // Compact dotted notes also leave that clearance. Keep the whole returning
        // curve inside the head edges and require a substantial remaining span.
        if (faintShoulders && right - left < gap * 5) {
            // Retain the original ink proof before accepting faint tapered endpoints.
            // Insets can hide dark shoulders; faded ends need the same complete dark-core proof.
            for (int faintInk : new int[] {165, 205, 225})
                for (int first = 0; first <= clearanceCount; first++)
                    for (int last = 0; last <= clearanceCount; last++) {
                        int a = left + first * clearanceStep, b = right - last * clearanceStep;
                        // Narrow ties retain both a relative span and an absolute staff-scale
                        // floor.
                        if (b - a
                                < Math.max(
                                        gap * (right - left < gap * 2.5f ? .6f : .9f),
                                        (right - left) * .45f)) continue;
                        if (window != null && window.excludes(a, b)) continue;
                        if (hasContinuousTieArc(
                                labels, gray, width, height, a, b, centerY, gap, null, faintInk, 0,
                                true, false, frame)) return true;
                    }
        }
        // Keep short-arc limits and require a dark core within the complete curve.
        boolean longAligned = wider && normalRight - normalLeft >= gap * 5
                && (normalLeft - left) % longStep == 0 && (right - normalRight) % longStep == 0;
        if (right - left >= gap * 5)
            for (int first = 0; first <= 5; first++)
                for (int last = 0; last <= 5; last++) {
                    int a = left + first * longStep, b = right - last * longStep;
                    if (longAligned && a >= normalLeft && b <= normalRight) continue;
                    if (window != null && window.excludes(a, b)) continue;
                    if (hasContinuousTieArc(
                            labels, gray, width, height, a, b, centerY, gap, null, 205, 0, false,
                            false, frame)) return true;
                }
        return false;
    }

    /**
     * Follow one returning curve; averaging nearby slurs, stems and ledger lines loses short ties.
     */
    static boolean hasFlattenedTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float centerY,
            float gap) {
        // Sustained ties can have flattened crests at ordinary long-span spacing.
        if (right - left < gap * 5 || right - left > gap * 48) return false;
        int step = Math.max(1, Math.round(gap * .2f));
        for (int first = 0; first <= 5; first++)
            for (int last = 0; last <= 5; last++)
                if (hasContinuousTieArc(
                        labels,
                        gray,
                        width,
                        height,
                        left + first * step,
                        right - last * step,
                        centerY,
                        gap,
                        null,
                        205,
                        0,
                        true,
                        true)) return true;
        return false;
    }

    /**
     * Follow one returning curve; averaging nearby slurs, stems and ledger lines loses short ties.
     */
    private static boolean hasContinuousTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float centerY,
            float gap) {
        return hasContinuousTieArc(labels, gray, width, height, left, right, centerY, gap, null);
    }

    static boolean hasContinuousTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float centerY,
            float gap,
            Component target) {
        return hasContinuousTieArc(
                labels, gray, width, height, left, right, centerY, gap, target, 165);
    }

    private static boolean hasContinuousTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float centerY,
            float gap,
            Component target,
            int inkLimit) {
        return hasContinuousTieArc(
                labels, gray, width, height, left, right, centerY, gap, target, inkLimit, 0);
    }

    private static boolean hasContinuousTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float centerY,
            float gap,
            Component target,
            int inkLimit,
            int requiredSide) {
        return hasContinuousTieArc(
                labels,
                gray,
                width,
                height,
                left,
                right,
                centerY,
                gap,
                target,
                inkLimit,
                requiredSide,
                false);
    }

    static boolean hasContinuousTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float centerY,
            float gap,
            Component target,
            int inkLimit,
            int requiredSide,
            boolean strictContrast) {
        return hasContinuousTieArc(
                labels,
                gray,
                width,
                height,
                left,
                right,
                centerY,
                gap,
                target,
                inkLimit,
                requiredSide,
                strictContrast,
                false);
    }

    static boolean hasContinuousTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float centerY,
            float gap,
            Component target,
            int inkLimit,
            int requiredSide,
            boolean strictContrast,
            boolean flatProfile) {
        return hasContinuousTieArc(
                labels,
                gray,
                width,
                height,
                left,
                right,
                centerY,
                gap,
                target,
                inkLimit,
                requiredSide,
                strictContrast,
                flatProfile,
                null);
    }

    private static boolean hasContinuousTieArc(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            float centerY,
            float gap,
            Component target,
            int inkLimit,
            int requiredSide,
            boolean strictContrast,
            boolean flatProfile,
            TieFrame frame) {
        return hasContinuousTieArc(labels, gray, width, height, left, right, centerY, gap,
                target, inkLimit, requiredSide, strictContrast, flatProfile, frame, null);
    }

    private static final int[] BOTH_TIE_SIDES = {-1, 1};

    private static final ThreadLocal<TieArcScratch> TIE_ARC_SCRATCH =
            ThreadLocal.withInitial(TieArcScratch::new);

    // A regular arc can synchronously retry at strict contrast before using its witness.
    private static final ThreadLocal<TieArcScratch> STRICT_TIE_ARC_SCRATCH =
            ThreadLocal.withInitial(TieArcScratch::new);

    private static final int[][] COMMON_TIE_OFFSETS = commonTieOffsets();

    private static int[][] commonTieOffsets() {
        int[][] offsets = new int[9][];
        for (int radius = 1; radius < offsets.length; radius++)
            offsets[radius] = tieOffsets(radius);
        return offsets;
    }

    private static int[] tieOffsets(int radius) {
        int[] offsets = new int[2 * radius + 1];
        for (int distance = 1; distance <= radius; distance++) {
            offsets[2 * distance - 1] = -distance;
            offsets[2 * distance] = distance;
        }
        return offsets;
    }

    private record TieShape(float offset, float bend, float tip, boolean compact,
            float[] parabolic, float[] flat) {}

    private static TieShape[][] tieShapes(float offsetStep, float bendStep) {
        var groups = new ArrayList<TieShape[]>();
        // Use the original float increments. Replacing them with an integer product
        // can shift a rounded raster sample by one pixel.
        for (float offset = .2f; offset <= 1.15f; offset += offsetStep) {
            var shapes = new ArrayList<TieShape>();
            for (float bend = -.75f; bend <= 1.8f; bend += bendStep) {
                float tip = offset + bend;
                if (Math.abs(bend) < .24f || tip < .12f) continue;
                float[] parabolic = new float[PARABOLIC_TIE_PROFILE.length];
                float[] flat = new float[SystemTieEvidence.FLAT_TIE_PROFILE.length];
                for (int sample = 0; sample < parabolic.length; sample++) {
                    parabolic[sample] = offset + bend * PARABOLIC_TIE_PROFILE[sample];
                    flat[sample] = offset + bend * SystemTieEvidence.FLAT_TIE_PROFILE[sample];
                }
                shapes.add(new TieShape(offset, bend, tip, offset + Math.max(0, bend) <= 1.6f,
                        parabolic, flat));
            }
            groups.add(shapes.toArray(TieShape[]::new));
        }
        return groups.toArray(TieShape[][]::new);
    }

    private static final class CoarseTieGrid {
        static final TieShape[][] SHAPES = tieShapes(.15f, .1f);
    }

    private static final class FineTieGrid {
        static final TieShape[][] SHAPES = tieShapes(.075f, .05f);
    }

    private static final int[] TIE_BIN_ORDER = {0, 4, 1, 2, 3};

    private static final class TieArcScratch {
        final int[] sampleColumns = new int[50], paper = new int[63];
        final int[] sampleBases = new int[sampleColumns.length];
        final int[] bins = new int[5], coveredBins = new int[5];
        final int[] contrastOffsets = new int[3], oneSide = new int[1];
        final float[] supportedCenters = new float[50], strokeCenters = new float[50];
        final float[] residuals = new float[50];
        final long[] probeKeys = new long[50 * TIE_PROBE_SLOTS];
        final int[] probeRows = new int[probeKeys.length];
        final float[] probeStrokeCenters = new float[probeKeys.length];
        final boolean[] probeStrong = new boolean[probeKeys.length];
    }

    private static boolean hasContinuousTieArc(
            byte[] labels, byte[] gray, int width, int height, int left, int right,
            float centerY, float gap, Component target, int inkLimit, int requiredSide,
            boolean strictContrast, boolean flatProfile, TieFrame frame, ArcWitness witness) {
        return hasContinuousTieArc(labels, gray, width, height, left, right, centerY, gap,
                target, inkLimit, requiredSide, strictContrast, flatProfile, frame, witness, null);
    }

    private static boolean hasContinuousTieArc(
            byte[] labels, byte[] gray, int width, int height, int left, int right,
            float centerY, float gap, Component target, int inkLimit, int requiredSide,
            boolean strictContrast, boolean flatProfile, TieFrame frame, ArcWitness witness,
            DenseTieArcContinuity.StrokeCache strokeCache) {
        // Boundary arc evidence needs raw pixels; semantic-only decoding remains supported.
        if (gray == null || gray.length != (long) width * height) return false;
        TieArcScratch scratch = (strictContrast ? STRICT_TIE_ARC_SCRATCH : TIE_ARC_SCRATCH).get();
        int[] sampleColumns = scratch.sampleColumns;
        int span = right - left;
        if (inkLimit > 80) {
            for (int col = 0; col < 9; col++)
                sampleColumns[col] = Math.max(0, Math.min(width - 1, left + span * col / 8));
            // The 48th of 63 tones is at least the cutoff once 16 tones reach it.
            int upperCutoff = (int) Math.min(strictContrast ? 256L : 210L, (long) inkLimit + 20);
            int[] paper = scratch.paper;
            int count = 0, high = 0, dark = 0;
            paperSamples:
            for (int row = -3; row <= 3; row++) {
                int y = Math.max(0, Math.min(height - 1, Math.round(centerY + (row + .37f) * gap)));
                int rowStart = y * width;
                for (int col = 0; col < 9; col++) {
                    int tone = gray[rowStart + sampleColumns[col]] & 255;
                    paper[count++] = tone;
                    if (tone >= upperCutoff && ++high == 16) break paperSamples;
                    if (tone <= 100 && ++dark == 48) {
                        inkLimit = 80;
                        break paperSamples;
                    }
                }
            }
            if (high < 16 && dark < 48) {
                java.util.Arrays.sort(paper);
                inkLimit = Math.min(inkLimit, Math.max(80, paper[47] - 20));
            }
        }
        int radius = Math.max(1, Math.round(gap * .1f));
        int[] searchOffsets = radius < COMMON_TIE_OFFSETS.length
                ? COMMON_TIE_OFFSETS[radius] : tieOffsets(radius);
        int[] contrastOffsets = scratch.contrastOffsets;
        contrastOffsets[0] = Math.max(1, Math.round(gap * .18f));
        contrastOffsets[1] = Math.max(2, Math.round(gap * .35f));
        contrastOffsets[2] = Math.max(3, Math.round(gap * .65f));
        var straightRows = new DenseTieArcContinuity.StraightRows(gray, width, left, right, inkLimit,
                Math.max(0, Math.round(centerY - gap * 3.2f)),
                Math.min(height - 1, Math.round(centerY + gap * 3.2f)), strokeCache);
        int[] bins = scratch.bins, coveredBins = scratch.coveredBins;
        float[] supportedCenters = scratch.supportedCenters, strokeCenters = scratch.strokeCenters;
        float[] residuals = scratch.residuals;
        int reach = Math.max(2, Math.round(gap * .4f));
        boolean compact = span < gap * 2.6f;
        float maximumThickness = gap * .6f;
        float centerTolerance = radius + Math.max(1f, gap * .06f);
        // Pixel columns are identical for every candidate curve in this call.
        int[] sampleBases = scratch.sampleBases;
        int distinctColumns = 0;
        for (int sample = 0; sample < sampleColumns.length; sample++) {
            float t = (sample + .5f) / 50f;
            int x = Math.round(left + t * span);
            sampleColumns[sample] = x;
            if (sample == 0 || x != sampleColumns[sample - 1]) distinctColumns++;
            sampleBases[sample] = (distinctColumns - 1) * TIE_PROBE_SLOTS;
        }
        int searchSide = requiredSide;
        if (!flatProfile && requiredSide >= -1 && requiredSide <= 1
                && gap > 0 && gap <= 64 && centerY >= 0 && centerY < height
                && left >= 0 && left < right && right < width && sampleColumns[49] < width
                && labels != null && labels.length == gray.length) {
            // Include the entire parabolic grid on each requested side and its ink-probe radius.
            float depth = gap * (compact ? 1.61f : 3f);
            // The parabolic grid interpolates between offset >= .2 and tip >= .12.
            // Leave rounding slack and include the complete vertical probe radius.
            float inset = gap * .119f;
            int[] contrast = strictContrast ? contrastOffsets : null;
            boolean above = requiredSide <= 0 && straightRows.canSupplyVisibleVotes(labels, sampleColumns,
                    Math.max(0, Math.round(centerY - depth) - radius - 1),
                    Math.min(height - 1, Math.round(centerY - inset) + radius + 1), gap, contrast);
            boolean below = requiredSide >= 0 && straightRows.canSupplyVisibleVotes(labels, sampleColumns,
                    Math.max(0, Math.round(centerY + inset) - radius - 1),
                    Math.min(height - 1, Math.round(centerY + depth) + radius + 1), gap, contrast);
            if (!above && !below) return false;
            // Keep the original side constraint for any independent strict-contrast retry.
            if (!above) searchSide = 1;
            else if (!below) searchSide = -1;
        }
        // Only compact spans use the side when accepting a stroke. Share the
        // full table across directions and tag compact rows with their side.
        long[] probeKeys = scratch.probeKeys;
        java.util.Arrays.fill(probeKeys, 0, distinctColumns * TIE_PROBE_SLOTS, 0L);
        int[] probeRows = scratch.probeRows;
        float[] probeStrokeCenters = scratch.probeStrokeCenters;
        boolean[] probeStrong = scratch.probeStrong;
        boolean requireStrongInk = inkLimit > 165;
        boolean longArc = span >= gap * 8 && span <= gap * (flatProfile ? 48 : 24);
        boolean countNonStrong = requireStrongInk || longArc;
        // Keep the original grid: fractional sampling can move across rasterized ink.
        // Short arcs get an additional finer pass after those candidates fail.
        scratch.oneSide[0] = searchSide;
        int[] sides = searchSide == 0 ? BOTH_TIE_SIDES : scratch.oneSide;
        Boolean strictProof = strictContrast ? Boolean.TRUE : null;
        int gridCount = span < gap * 2 ? 2 : 1;
        for (int grid = 0; grid < gridCount; grid++)
            for (int side : sides)
                for (TieShape[] shapes : grid == 0 ? CoarseTieGrid.SHAPES : FineTieGrid.SHAPES)
                    candidate:
                    for (TieShape shape : shapes) {
                        float sideGap = side * gap;
                        long sideKey = compact ? side & 0xffffffffL : 1L;
                        // A compact span cannot own a deep bowl under the heads.
                        if (compact && !shape.compact) continue;
                        if (target != null
                                && Math.abs(centerY + sideGap * shape.tip - target.centerY())
                                        > gap * .25f) continue;
                        float[] ordinates = flatProfile ? shape.flat : shape.parabolic;
                        float offset = shape.offset, bend = shape.bend;
                        int hits = 0, obscured = 0, nonStrong = 0, missing = 0;
                        for (int bin : TIE_BIN_ORDER) {
                            int sample = bin * 10;
                            int binHits = 0, binMissing = 0;
                            for (int end = sample + 10; sample < end; sample++) {
                                int y = Math.round(centerY + sideGap * ordinates[sample]);
                                int probeSlot = sampleBases[sample] + (y & (TIE_PROBE_SLOTS - 1));
                                long probeKey = ((long) y << 32) | sideKey;
                                int supportedRow;
                                float stroke;
                                boolean strongProbe;
                                if (probeKeys[probeSlot] == probeKey) {
                                    supportedRow = probeRows[probeSlot];
                                    stroke = probeStrokeCenters[probeSlot];
                                    strongProbe = probeStrong[probeSlot];
                                } else {
                                    int x = sampleColumns[sample];
                                    supportedRow = -1;
                                    stroke = Float.NaN;
                                    strongProbe = false;
                                    int obscuredY = -1;
                                    for (int dy : searchOffsets) {
                                        int yy = y + dy;
                                        if (yy < 0 || yy >= height) continue;
                                        int at = yy * width + x;
                                        int shade = gray[at] & 255;
                                        if (shade > inkLimit
                                                || labels[at] == OmrMeasurePostProcessor.NOTEHEAD) continue;
                                        if (strictContrast && !DenseTieArcContinuity.contrasted(
                                                gray, width, height, at, yy, shade, contrastOffsets)) continue;
                                        // Semantic staff bands can cover a curved tie crest. Raw
                                        // straight rules stay occluded; the remaining thin stroke
                                        // must independently pass the returning-curve checks.
                                        if (straightRows.contains(yy)) {
                                            if (obscuredY < 0) obscuredY = yy;
                                        } else {
                                            // Measure the printed stroke center, not whichever edge
                                            // best fits the requested curve. Alternating between the
                                            // top and bottom edges can bend a thick straight rule.
                                            float strokeCenter = straightRows.strokeCenter(
                                                    at, yy, height, reach, maximumThickness);
                                            if (Float.isNaN(strokeCenter)) continue;
                                            if (compact && side * (strokeCenter - centerY) > gap * 1.6f)
                                                continue;
                                            if (Math.abs(strokeCenter - y) > centerTolerance) continue;
                                            stroke = strokeCenter;
                                            supportedRow = yy;
                                            strongProbe = shade <= 165;
                                            break;
                                        }
                                    }
                                    if (supportedRow < 0) supportedRow = obscuredY;
                                    probeKeys[probeSlot] = probeKey;
                                    probeRows[probeSlot] = supportedRow;
                                    probeStrokeCenters[probeSlot] = stroke;
                                    probeStrong[probeSlot] = strongProbe;
                                }
                                // Abandoned candidates never read the unwritten tail of these java.util.Arrays.
                                strokeCenters[sample] = stroke;
                                supportedCenters[sample] = supportedRow < 0 ? Float.NaN : supportedRow;
                                // At most 20 of the 50 votes may lack strong ink when it is required.
                                if (countNonStrong && !strongProbe && ++nonStrong > 20 && requireStrongInk)
                                    continue candidate;
                                if (!Float.isNaN(stroke)) {
                                    hits++;
                                    binHits++;
                                } else {
                                    // All acceptance paths require at least 34 visible votes.
                                    if (supportedRow >= 0) {
                                        obscured++;
                                    } else if (++missing > 7 || ++binMissing > 3) {
                                        continue candidate;
                                    }
                                    if (obscured + missing > 16) continue candidate;
                                }
                            }
                            // Every accepted curve has at least three visible votes at each end.
                            if ((bin == 0 || bin == 4) && binHits < 3) continue candidate;
                            bins[bin] = binHits;
                            coveredBins[bin] = 10 - binMissing;
                        }
                        // A changing stroke width can supply two curved boundaries while
                        // its printed center remains straight. Do not let the search
                        // switch boundaries to manufacture a returning arc.
                        if (hits >= 34 && hasFlatTieStrokeCenter(strokeCenters, gap, residuals)) continue;
                        if (TieArcBranchInk.changesStroke(gray, width, left, right, strokeCenters, gap)
                                || TieArcBranchInk.hollowRim(gray, width, left, right, strokeCenters, gap, side)) continue;
                        // Curvature follows the smaller of staff scale and the short arc span.
                        boolean shapeSupported = hits >= 43
                                && bins[0] >= 7
                                && bins[1] >= 7
                                && bins[2] >= 7
                                && bins[3] >= 7
                                && bins[4] >= 7
                                && arcCurvature(strokeCenters, 0, 0, 49)
                                        >= Math.max(
                                                .8f, Math.min(gap * .12f, (right - left) * .15f));
                        // A short returning arc can cross a staff rule at one end. Treat a
                        // few such pixels as occluded only when the remaining curve and
                        // both endpoints are independently visible away from the rule.
                        if (!shapeSupported)
                            shapeSupported = hits >= 40
                                    && obscured > 0
                                    && obscured <= 6
                                    && hits + obscured >= 43
                                    && bins[0] >= 5
                                    && bins[4] >= 5
                                    && coveredBins[0] >= 7
                                    && coveredBins[1] >= 7
                                    && coveredBins[2] >= 7
                                    && coveredBins[3] >= 7
                                    && coveredBins[4] >= 7
                                    && arcCurvature(supportedCenters, 0, 0, 49)
                                            >= Math.max(1.2f, gap * .15f);
                        // Both ends of a short tie can merge into the same thick staff rule.
                        // Require an almost complete curve and an independently visible middle
                        // and returning shoulders; a straight rule or one-sided beam cannot pass.
                        if (!shapeSupported)
                            shapeSupported = hits >= 36
                                    && obscured > 0
                                    && obscured <= 14
                                    && hits + obscured >= 48
                                    && bins[0] >= 3
                                    && bins[4] >= 3
                                    && bins[1] >= 9
                                    && bins[2] >= 9
                                    && bins[3] >= 9
                                    && coveredBins[0] >= 9
                                    && coveredBins[4] >= 9
                                    && arcCurvature(strokeCenters, 0, 0, 49)
                                            >= Math.max(1.2f, gap * .15f);
                        // A long, deeply bowed tie can cross several distinct staff rules.
                        // Require every sampled bin to be fully covered, both returning
                        // shoulders and a dark core; unrelated straight fragments cannot qualify.
                        boolean corroboratedShape = !shapeSupported && longArc
                                && hits >= 36
                                && nonStrong <= 14
                                && obscured > 0
                                && obscured <= 14
                                && hits + obscured == 50
                                && bins[0] >= 5
                                && bins[4] >= 5
                                && bins[1] >= 8
                                && bins[2] >= 8
                                && bins[3] >= 8
                                && arcCurvature(supportedCenters, 0, 0, 49) >= gap * .45f;
                        // Antialiased shoulders can reduce the dark count while staff rules
                        // obscure a returning curve. Require nearly complete coverage in
                        // every bin, both shoulders, an independently dark core and contrast.
                        if (!corroboratedShape)
                            corroboratedShape = !shapeSupported && longArc
                                    && hits >= 36
                                    && nonStrong <= 20
                                    && obscured > 0
                                    && obscured <= 14
                                    && hits + obscured >= 48
                                    && bins[0] >= 4
                                    && bins[4] >= 4
                                    && bins[0] + bins[4] >= 10
                                    && bins[1] >= 8
                                    && bins[2] >= 8
                                    && bins[3] >= 8
                                    && coveredBins[0] >= 8
                                    && coveredBins[1] >= 8
                                    && coveredBins[2] >= 8
                                    && coveredBins[3] >= 8
                                    && coveredBins[4] >= 8
                                    && arcCurvature(supportedCenters, 0, 0, 49) >= gap * .45f;
                        // A compact tie can touch a staff rule at its crest instead of
                        // at the endpoints. Both returning shoulders must remain visible;
                        // the rule only supplies the small occluded central section.
                        if (!corroboratedShape)
                            corroboratedShape = !shapeSupported && right - left <= gap * 5
                                    && hits >= 34
                                    && obscured > 0
                                    && obscured <= 16
                                    && hits + obscured >= 48
                                    && bins[0] >= 8
                                    && bins[1] >= 7
                                    && bins[3] >= 7
                                    && bins[4] >= 8
                                    && coveredBins[0] >= 9
                                    && coveredBins[1] >= 9
                                    && coveredBins[2] >= 9
                                    && coveredBins[3] >= 9
                                    && coveredBins[4] >= 9
                                    && arcCurvature(supportedCenters, 0, 0, 49)
                                            >= Math.max(1.5f, gap * .20f);

                        if (!shapeSupported) {
                            if (!corroboratedShape) continue;
                            // Every corroboration retry scans the same page span and side constraint.
                            if (strictProof == null)
                                strictProof = hasContinuousTieArc(
                                        labels, gray, width, height, left, right, centerY, gap,
                                        target, inkLimit, requiredSide, true, false, frame, null, strokeCache);
                            if (!strictProof) continue;
                        }
                        if (!TieArcBranchInk.outwardStems(
                                        gray,
                                        width,
                                        height,
                                        left,
                                        right,
                                        strokeCenters,
                                        side,
                                        gap,
                                        inkLimit)
                                && !VerifiedStaffTieRidge.followsRule(
                                        frame == null ? null : frame.track(),
                                        left,
                                        right,
                                        strokeCenters)
                                && DenseTieArcProof.proved(
                                        labels,
                                        gray,
                                        width,
                                        height,
                                        left,
                                        right,
                                        centerY,
                                        gap,
                                        side,
                                        offset,
                                        bend,
                                        flatProfile,
                                        inkLimit,
                                        strictContrast,
                                        straightRows,
                                        contrastOffsets))
                            return witness == null || witness.accept(sampleColumns, strokeCenters);
                    }
        return false;
    }

    private static boolean hasFlatTieStrokeCenter(float[] centers, float gap) {
        return hasFlatTieStrokeCenter(centers, gap, new float[centers.length]);
    }

    private static boolean hasFlatTieStrokeCenter(float[] centers, float gap, float[] finite) {
        int count = 0;
        double sumX = 0, sumY = 0, sumXX = 0, sumXY = 0;
        for (int i = 0; i < centers.length; i++)
            if (Float.isFinite(centers[i])) {
                count++;
                sumX += i;
                sumY += centers[i];
                sumXX += (double) i * i;
                sumXY += (double) i * centers[i];
            }
        if (count < 34) return false;
        // A photographed straight rule can incline. Compare its actual stroke
        // center with a fitted line so changing edges cannot manufacture a bow.
        double divisor = count * sumXX - sumX * sumX;
        if (divisor <= 0) return false;
        double slope = (count * sumXY - sumX * sumY) / divisor,
                intercept = (sumY - slope * sumX) / count;
        int at = 0;
        float minimum = Float.POSITIVE_INFINITY, maximum = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < centers.length; i++) {
            if (!Float.isFinite(centers[i])) continue;
            float residual = (float) (centers[i] - intercept - slope * i);
            finite[at++] = residual;
            minimum = Math.min(minimum, residual);
            maximum = Math.max(maximum, residual);
        }
        float limit = Math.max(1.5f, gap * .13f);
        if (maximum - minimum <= limit) return true;
        java.util.Arrays.sort(finite, 0, count);
        return finite[count - 1 - count / 10] - finite[count / 10] <= limit;
    }

    private static final float[] PARABOLIC_TIE_PROFILE = parabolicTieProfile();

    private static float[] parabolicTieProfile() {
        float[] result = new float[50];
        for (int sample = 0; sample < result.length; sample++) {
            float t = (sample + .5f) / 50f;
            result[sample] = 4 * t * (1 - t);
        }
        return result;
    }

    /** Long engraved ties have steep shoulders and a broad crest, rather than a parabola. */
    static float[] flatTieProfile() {
        float[] result = new float[50];
        for (int i = 0; i < result.length; i++) {
            double t = (i + .5) / result.length, low = 0, high = 1;
            for (int step = 0; step < 16; step++) {
                double u = (low + high) * .5,
                        v = 1 - u,
                        x = 3 * .05 * v * v * u + 3 * .95 * v * u * u + u * u * u;
                if (x < t) low = u;
                else high = u;
            }
            double u = (low + high) * .5;
            result[i] = (float) (4 * u * (1 - u));
        }
        return result;
    }

    private static ArcStats arcStats(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            int left,
            int right,
            int top,
            int bottom) {
        int safeTop = Math.max(0, top), safeBottom = Math.min(height - 1, bottom);
        int pixels = 0, columns = 0, minX = right + 1, maxX = left - 1;
        int minY = safeBottom + 1, maxY = safeTop - 1;
        boolean rawAvailable = gray != null && gray.length == labels.length;
        int span = right - left + 1;
        boolean[] horizontalRows = rawAvailable
                ? new boolean[Math.max(0, safeBottom - safeTop + 1)] : null;
        if (rawAvailable) {
            int minimumDark = (int) Math.ceil(span * .85f);
            for (int y = safeTop; y <= safeBottom; y++) {
                int dark = 0;
                for (int at = y * width + left, end = at + span; at < end; at++) {
                    if ((gray[at] & 255) <= 165 && ++dark >= minimumDark) break;
                    if (dark + end - at - 1 < minimumDark) break;
                }
                horizontalRows[y - safeTop] = dark >= minimumDark;
            }
        }
        float[] columnCenters = new float[span];
        java.util.Arrays.fill(columnCenters, Float.NaN);
        for (int x = left; x <= right; x++) {
            int columnPixels = 0, columnY = 0;
            for (int y = safeTop, at = safeTop * width + x; y <= safeBottom; y++, at += width) {
                byte label = labels[at];
                if (rawAvailable) {
                    if (horizontalRows[y - safeTop] || label == OmrMeasurePostProcessor.STAFF
                            || label == OmrMeasurePostProcessor.NOTEHEAD || (gray[at] & 255) > 165)
                        continue;
                } else if (label != OmrMeasurePostProcessor.SYMBOL
                        && label != OmrMeasurePostProcessor.STEM_OR_REST
                        && label != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                columnPixels++;
                columnY += y;
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
            if (columnPixels > 0) {
                pixels += columnPixels;
                columns++;
                minX = Math.min(minX, x);
                maxX = x;
                columnCenters[x - left] = columnY / (float) columnPixels;
            }
        }
        float curvature = arcCurvature(columnCenters, left, minX, maxX);
        return new ArcStats(pixels, columns, minX, maxX, minY, maxY, curvature);
    }

    private static float arcCurvature(float[] centers, int left, int minX, int maxX) {
        if (maxX <= minX) return 0f;
        float span = maxX - minX;
        float leftSum = 0f, rightSum = 0f, middleSum = 0f;
        int leftCount = 0, rightCount = 0, middleCount = 0;
        for (int x = minX; x <= maxX; x++) {
            float y = centers[x - left];
            if (!Float.isFinite(y)) continue;
            float position = (x - minX) / span;
            if (position <= .28f) {
                leftSum += y;
                leftCount++;
            } else if (position >= .72f) {
                rightSum += y;
                rightCount++;
            } else if (position >= .38f && position <= .62f) {
                middleSum += y;
                middleCount++;
            }
        }
        if (leftCount == 0 || rightCount == 0 || middleCount == 0) return 0f;
        float middle = middleSum / middleCount;
        float fromLeft = middle - leftSum / leftCount;
        float fromRight = middle - rightSum / rightCount;
        // A real tie bows away from BOTH ends, then returns. Averaging the two endpoints
        // accepted a one-sided step where a sixteenth's extra beam begins halfway across
        // an eighth/sixteenth pair. Straight/sloped beams and steps are not arcs.
        if (fromLeft * fromRight <= 0f) return 0f;
        return Math.min(Math.abs(fromLeft), Math.abs(fromRight));
    }

    private static boolean plausibleArc(ArcStats arc, int left, int right, float gap) {
        if (arc.pixels < Math.max(6, Math.round(gap * .8f)) || arc.columns <= 0) return false;
        int span = right - left + 1;
        int inkSpan = arc.maxX - arc.minX + 1;
        int verticalSpan = arc.maxY - arc.minY + 1;
        int endpointTolerance = Math.max(Math.round(gap * 2.2f), Math.round(span * .28f));
        return inkSpan >= Math.max(gap * 1.8f, span * .48f)
                && arc.columns >= Math.max(gap * 1.3f, span * .24f)
                && arc.minX - left <= endpointTolerance
                && right - arc.maxX <= endpointTolerance
                && verticalSpan >= Math.max(2, Math.round(gap * .12f))
                && verticalSpan <= gap * 3f
                && arc.curvature >= Math.max(.65f, gap * .07f);
    }

    private record ArcStats(
            int pixels, int columns, int minX, int maxX, int minY, int maxY, float curvature) {}
}
