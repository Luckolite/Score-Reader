// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Final page-slot orchestration; physical page and written meter are explicit caller context. */
final class PrintedSlurRecognition {
    record Result(
            ScorePageInterpretation score,
            Map<PrintedSlurOwners.Status, Integer> statuses,
            Set<Integer> unboundOwners,
            int unprovedStaffs,
            boolean limitReached,
            boolean alreadyCaptured,
            PrintedPhraseEndpoints.Pending pending) {
        Result(
                ScorePageInterpretation score,
                Map<PrintedSlurOwners.Status, Integer> statuses,
                Set<Integer> unboundOwners,
                int unprovedStaffs,
                boolean limitReached,
                boolean alreadyCaptured) {
            this(
                    score,
                    statuses,
                    unboundOwners,
                    unprovedStaffs,
                    limitReached,
                    alreadyCaptured,
                    null);
        }

        Result withPending(PrintedPhraseEndpoints.Pending value) {
            return new Result(
                    score,
                    statuses,
                    unboundOwners,
                    unprovedStaffs,
                    limitReached,
                    alreadyCaptured,
                    value);
        }

        Result {
            Objects.requireNonNull(score);
            statuses = Map.copyOf(statuses);
            unboundOwners = Set.copyOf(unboundOwners);
        }
    }

    private PrintedSlurRecognition() {}

    private record TieEnd(int staffIndex, int staffCount, int pitch, long tick) {}

    /** Use only a page's actually retained opening meter; never invent a four-beat context. */
    static Optional<Result> captureObserved(
            ScorePageInterpretation score,
            int physicalPage,
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            List<PlayingTechniqueDetector.Staff> staffs) {
        return captureObserved(score, physicalPage, gray, labels, width, height, staffs, null);
    }

    static Optional<Result> captureObserved(
            ScorePageInterpretation score, int physicalPage, byte[] gray, byte[] labels,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs, byte[] originalInk) {
        Objects.requireNonNull(score);
        if (physicalPage < 0) throw new IllegalArgumentException("Missing physical source page");
        ScoreMeterChange opening = null;
        for (var change : score.meterChanges()) if (change.measureIndex() == 0) opening = change;
        if (opening == null) {
            if (!score.slurSource().spans().isEmpty() || !score.slurSource().candidates().isEmpty())
                return Optional.of(new Result(score, Map.of(), Set.of(), 0, false, true));
            var heads =
                    PrintedSlurContext.geometryHeads(
                            score.notes(), score.measures(), width, height);
            var prepared =
                    PrintedSlurFrames.prepare(gray, width, height, staffs, score.notes(), heads, originalInk, labels);
            labels =
                    CurvedStrokeExclusions.printedSlurLabels(
                            labels, gray, width, height, score.measures(), heads);
            var captured =
                    PrintedSlurPageCapture.captureGeometry(
                            physicalPage,
                            score.notes().size(),
                            gray,
                            labels,
                            width,
                            height,
                            prepared.frames(),
                            score.notes(), score.measures(), originalInk);
            var supplemented =
                    WholeStaffSlurRules.append(
                            physicalPage,
                            score,
                            gray,
                            labels,
                            width,
                            height,
                            staffs,
                            heads,
                            prepared,
                            captured,
                            Set.of(),
                            true, originalInk);
            captured = CompactClosingSlur.append(physicalPage, score, gray, width, height,
                    staffs, heads, supplemented.unboundOwners(), supplemented.captured(),
                    Set.of(), true);
            captured = appendDetached(captured, physicalPage, score, heads, prepared, staffs, originalInk, gray, width, height, labels);
            var source = captured.limitReached() ? captured.source()
                    : PairedBeamQuartetSlurs.append(captured.source(), score, physicalPage, heads, staffs,
                            prepared, originalInk, gray, width, height, Set.of(), true);
            if (!captured.limitReached())
                source = PairedBeamQuartetSlurs.appendAboveDoubleBeams(source, score, physicalPage, heads,
                        staffs, originalInk, gray, labels, width, height, Set.of(), true);
            if (!captured.limitReached())
                source = LongTerminalPhrase.appendFadedEntrance(source, score, physicalPage, heads, staffs,
                        originalInk, gray, width, height, Set.of());
            if (!captured.limitReached())
                source = BeamedPairSlurs.appendGroupedDescendingPairs(
                        source, score.notes(), physicalPage, prepared.frames(), originalInk, gray, width, height);
            if (!captured.limitReached())
                source = CalibratedGraceSlurs.appendSingleSlashedGrace(
                        source, score, physicalPage, prepared.frames(), originalInk, gray, width, height);
            if (!captured.limitReached())
                source = RisingCrossStaffSlurs.appendEighths(
                        source, score, physicalPage, originalInk, gray, width, height);
            var result = captured.limitReached() || source.candidates().isEmpty() && captured.pageEdges().isEmpty()
                    ? score : score.withSlurSource(source);
            return Optional.of(
                    new Result(
                                    withPageEdges(result, captured.pageEdges(), physicalPage),
                                    captured.statuses(),
                                    supplemented.unboundOwners(),
                                    supplemented.unprovedStaffs(),
                                    captured.limitReached(),
                                    false)
                            .withPending(
                                    PrintedPhraseEndpoints.retain(
                                            score, captured, gray, width, height, physicalPage)));
        }
        return Optional.of(
                capture(
                        score,
                        physicalPage,
                        gray,
                        labels,
                        width,
                        height,
                        staffs,
                        new ScoreMeterMap(opening.quarterBeats(), score.meterChanges()),
                        score.keyChanges(), originalInk));
    }

    static Result capture(
            ScorePageInterpretation score,
            int physicalPage,
            byte[] gray,
            byte[] labels,
            int width,
            int height,
            List<PlayingTechniqueDetector.Staff> staffs,
            ScoreMeterMap meter,
            List<ScoreKeyChange> keys) {
        return capture(score, physicalPage, gray, labels, width, height, staffs, meter, keys, null);
    }

    private static Result capture(
            ScorePageInterpretation score, int physicalPage, byte[] gray, byte[] labels,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs,
            ScoreMeterMap meter, List<ScoreKeyChange> keys, byte[] originalInk) {
        Objects.requireNonNull(score);
        Objects.requireNonNull(meter);
        Objects.requireNonNull(keys);
        if (physicalPage < 0
                || width <= 0
                || height <= 0
                || gray == null
                || gray.length != (long) width * height
                || labels != null && labels.length != gray.length)
            throw new IllegalArgumentException("Invalid explicit printed page source");
        // A retained or edited source already owns its immutable spans. Never replace it
        // by reinterpreting the same pixels with a new selection order or musical context.
        if (!score.slurSource().spans().isEmpty() || !score.slurSource().candidates().isEmpty())
            return new Result(score, Map.of(), Set.of(), 0, false, true);
        var written = ScorePlacementMap.resolveWritten(score.notes(), meter);
        var pitches = PrintedSlurContext.soundingPitches(score.notes(), keys);
        var heads =
                PrintedSlurContext.heads(
                        score.notes(),
                        score.measures(),
                        written,
                        meter,
                        Map.of(),
                        pitches,
                        width,
                        height);
        var prepared = PrintedSlurFrames.prepare(gray, width, height, staffs, score.notes(), heads, originalInk, labels);
        var ties = retainedTies(score.notes(), written, heads);
        labels =
                CurvedStrokeExclusions.printedSlurLabels(
                        labels, gray, width, height, score.measures(), heads);
        var captured =
                PrintedSlurPageCapture.capture(
                        physicalPage,
                        score.notes().size(),
                        gray,
                        labels,
                        width,
                        height,
                        prepared.frames(),
                        ties,
                        score.notes(), score.measures(), originalInk);
        // The bounded scanner discards all partial spans if its admission/run cap is reached.
        if (captured.limitReached())
            return new Result(
                    score,
                    captured.statuses(),
                    prepared.unboundOwners(),
                    prepared.unprovedStaffs(),
                    true,
                    false);
        var supplemented =
                WholeStaffSlurRules.append(
                        physicalPage,
                        score,
                        gray,
                        labels,
                        width,
                        height,
                        staffs,
                        heads,
                        prepared,
                        captured,
                        ties,
                        false, originalInk);
        captured = CompactClosingSlur.append(physicalPage, score, gray, width, height,
                staffs, heads, supplemented.unboundOwners(), supplemented.captured(), ties, false);
        var pairedFrames = captured.limitReached() ? prepared.frames()
                : detachedFrames(score, heads, prepared, staffs, originalInk, gray, width, height);
        captured = appendDetached(captured, physicalPage, score, pairedFrames, originalInk, gray, width, height, ties, labels);
        var heldOpeningPhrases = retainHeldOpeningPhrases(captured.source(), captured.declined(),
                score, physicalPage, written, originalInk, width, height, ties);
        var source = recoverShortRuleCrossings(heldOpeningPhrases, score.notes(), physicalPage,
                gray, originalInk, labels, width, height, prepared.frames());
        source = CalibratedGraceSlurs.appendBelowRailGrace(source, physicalPage, score.notes(), written,
                prepared.frames(), originalInk, gray, width, height);
        source = CalibratedGraceSlurs.appendChordGraces(source, physicalPage, score.notes(), heads,
                staffs, originalInk, gray, width, height, ties);
        source = ShortLowerSlurs.append(source, physicalPage, score, heads, originalInk,
                gray, labels, width, height);
        source = ShortLowerSlurs.appendChordTriosBelow(source, physicalPage, score.notes(), heads,
                originalInk, gray, width, height);
        source = ShortLowerSlurs.appendDetachedChordTrios(source, physicalPage, score.notes(), heads,
                originalInk, gray, width, height);
        source = CalibratedGraceSlurs.appendLowerGraceTrios(source, score, physicalPage, heads, staffs,
                originalInk, gray, labels, width, height, ties);
        source = DetachedLedgerSlurComponents.recoverSingleBeamedTrios(source, score.notes(), physicalPage,
                gray, originalInk, width, height, prepared.frames(), ties);
        source = DetachedLedgerSlurComponents.recoverLedgerPairs(source, score.notes(), physicalPage,
                gray, originalInk, width, height, prepared.frames(), ties);
        source = LocalBeamSlurs.append(source, physicalPage, score, heads, originalInk, gray, labels,
                width, height, ties);
        source = StaffCrossingPhraseSlurs.append(source, score, physicalPage, heads,
                originalInk, gray, labels, width, height, ties);
        source = OuterRuleSlurInk.append(source, score, physicalPage, originalInk, gray, labels,
                width, height, prepared.frames(), ties);
        source = InclinedStaffSlurs.append(source, score, physicalPage, heads, staffs,
                originalInk, gray, labels, width, height, ties);
        source = ShortInclinedStaffSlurs.append(source, score, physicalPage, heads, staffs,
                originalInk, gray, labels, width, height, ties);
        source = ShortRisingSlurs.append(source, score, physicalPage, heads, staffs,
                originalInk, gray, labels, width, height, ties);
        source = CalibratedGraceSlurs.appendUpperGraceTrios(source, score, physicalPage, heads, staffs,
                originalInk, gray, labels, width, height, ties);
        source = PairedBeamQuartetSlurs.append(source, score, physicalPage, heads, staffs, prepared,
                originalInk, gray, width, height, ties, false);
        source = PairedBeamQuartetSlurs.appendAboveDoubleBeams(source, score, physicalPage, heads,
                staffs, originalInk, gray, labels, width, height, ties, false);
        var ownedPhrases = promoteEqualPitchPhrases(
                source, score.notes(), physicalPage, written, pitches, ties);
        ownedPhrases = promoteCenteredChordPhrases(ownedPhrases, score.notes(), physicalPage, written,
                heads, staffs, ties, gray, width, height);
        ownedPhrases = BeamedPairSlurs.append(ownedPhrases, score, physicalPage, heads, prepared.frames(),
                originalInk, gray, labels, width, height, ties);
        if (!captured.limitReached())
            ownedPhrases = BeamedPairSlurs.appendBelowBeamRuns(ownedPhrases, score.notes(), physicalPage,
                    heads, staffs, originalInk, gray, width, height, ties);
        ownedPhrases = BeamedPairSlurs.appendGroupedDescendingPairs(
                ownedPhrases, score.notes(), physicalPage, prepared.frames(), originalInk, gray, width, height);
        ownedPhrases = CalibratedGraceSlurs.appendSingleSlashedGrace(
                ownedPhrases, score, physicalPage, prepared.frames(), originalInk, gray, width, height);
        ownedPhrases = ShortStaffCapSlurs.append(ownedPhrases, score, physicalPage, prepared.frames(),
                originalInk, gray, labels, width, height, ties);
        if (!captured.limitReached())
            ownedPhrases = ShortStaffCapSlurs.appendInner(ownedPhrases, score, physicalPage, pairedFrames,
                    originalInk, gray, labels, width, height, ties);
        if (!captured.limitReached())
            ownedPhrases = PrintedLiteralOctaveSlurs.appendBeamedOctaves(ownedPhrases, score.notes(),
                    physicalPage, pairedFrames, originalInk, gray, width, height, ties);
        ownedPhrases = LongTerminalPhrase.appendAcrossBars(ownedPhrases, score.notes(), score.measures(),
                physicalPage, heads, staffs, originalInk, gray, width, height, ties);
        ownedPhrases = LongTerminalPhrase.appendFadedEntrance(ownedPhrases, score, physicalPage,
                heads, staffs, originalInk, gray, width, height, ties);
        ownedPhrases = LongTerminalPhrase.append(ownedPhrases, score, physicalPage, prepared.frames(),
                originalInk, gray, width, height, ties);
        ownedPhrases = appendMovingLowerBows(ownedPhrases, score.notes(), physicalPage, heads,
                staffs, originalInk, gray, width, height, ties);
        ownedPhrases = OpposedChordSlurs.append(ownedPhrases, score, physicalPage, heads, staffs,
                originalInk, gray, width, height, ties);
        if (!captured.limitReached())
            ownedPhrases = PrintedSystemSlurJoins.appendSeparatedPortato(
                    ownedPhrases, score, physicalPage, staffs, gray, originalInk, width, height, ties);
        ownedPhrases = RisingCrossStaffSlurs.appendEighths(
                ownedPhrases, score, physicalPage, originalInk, gray, width, height);
        var result = recoverDynamicContact(score, ownedPhrases, physicalPage, gray,
                width, height, prepared.frames());
        return new Result(
                        withPageEdges(result, captured.pageEdges(), physicalPage),
                        captured.statuses(),
                        supplemented.unboundOwners(),
                        supplemented.unprovedStaffs(),
                        false,
                        false)
                .withPending(
                        PrintedPhraseEndpoints.retain(
                                score, captured, gray, width, height, physicalPage));
    }

    private static <T extends PrintedSlurOwners.Location> PrintedSlurPageCapture.Result appendDetached(
            PrintedSlurPageCapture.Result captured, int page, ScorePageInterpretation score,
            List<T> heads, PrintedSlurFrames.Result<T> prepared, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] raw, byte[] gray, int width, int height, byte[] labels) {
        if (captured.limitReached()) return captured;
        return appendDetached(captured, page, score,
                detachedFrames(score, heads, prepared, staffs, raw, gray, width, height), raw, gray, width, height, Set.of(), labels);
    }

    private static <T extends PrintedSlurOwners.Location> List<PrintedSlurPageCapture.Frame<T>> detachedFrames(
            ScorePageInterpretation score, List<T> heads, PrintedSlurFrames.Result<T> prepared,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] raw, byte[] gray, int width, int height) {
        if (raw == null || raw == gray || raw.length != gray.length || prepared.unboundOwners().isEmpty())
            return prepared.frames();
        var frames = new ArrayList<>(prepared.frames());
        var extra = PrintedSlurFrames.prepareSupplemental(gray, width, height, staffs,
                score.notes(), heads, prepared, score.measures());
        frames.addAll(extra.frames());
        frames.addAll(PrintedSlurFrames.proveDetachedStaffs(
                raw, gray, width, height, staffs, score.notes(), heads, prepared));
        return frames;
    }

    private static <T extends PrintedSlurOwners.Location> PrintedSlurPageCapture.Result appendDetached(
            PrintedSlurPageCapture.Result captured, int page, ScorePageInterpretation score,
            List<PrintedSlurPageCapture.Frame<T>> frames, byte[] raw, byte[] gray, int width, int height,
            Set<PrintedSlurOwners.Tie> ties, byte[] labels) {
        if (captured.limitReached() || raw == null || raw == gray || raw.length != gray.length) return captured;
        var withDetached = DetachedPhraseBows.add(
                captured, page, frames, score.notes(), raw, gray, width, height, score.measures(), ties, labels);
        var withReturningSlurs = recoverBottomRulePhrases(
                withDetached, page, score.notes(), frames, raw, gray, width, height);
        return PrintedTripletBracket.exclude(withReturningSlurs, page, frames, raw, gray, width, height);
    }

    /** Recover a short returning slur at the bottom rule from both raster planes. */
    static PrintedSlurPageCapture.Result recoverBottomRulePhrases(
            PrintedSlurPageCapture.Result captured, int page, List<ScoreNoteEvent> notes,
            List<? extends PrintedSlurPageCapture.Frame<?>> frames,
            byte[] raw, byte[] gray, int width, int height) {
        var source = captured.source();
        List<ScoreSlurPages.Span> spans = null, candidates = null;
        for (var frame : frames) {
            var heads = frame.heads().stream()
                    .sorted(Comparator.comparingDouble(PrintedSlurOwners.Location::x)).toList();
            for (int i = 1; i < heads.size(); i++) {
                var first = heads.get(i - 1);
                var last = heads.get(i);
                if (first.grace() || last.grace() || first.staffIndex() != last.staffIndex()
                        || first.staffCount() != last.staffCount() || first.owner() >= last.owner()) continue;
                var a = notes.get(first.owner());
                var b = notes.get(last.owner());
                if (a.kind() != ScoreNoteEvent.Kind.PITCHED || b.kind() != ScoreNoteEvent.Kind.PITCHED
                        || a.measureIndex() != b.measureIndex() || a.beamCount() != 2 || b.beamCount() != 2
                        || a.stemDirection() != 1 || b.stemDirection() != 1 || b.tiedFromPrevious()
                        || a.diatonicPitchIdentity() == b.diatonicPitchIdentity()
                        || a.crossStaffBeam() || b.crossStaffBeam()) continue;
                var track = frame.track();
                float[] center = track.at((first.x() + last.x()) * .5f);
                float gap = center[1], span = last.x() - first.x();
                if (gap < 8 || gap > 28 || span < gap * 3.0f || span > gap * 4.3f
                        || !track.verifiedAt(first.x()) || !track.verifiedAt(last.x())
                        || Math.abs(track.at(first.x())[0] - first.y() - a.staffStep() * gap * .5f) > gap * .24f
                        || Math.abs(track.at(last.x())[0] - last.y() - b.staffStep() * gap * .5f) > gap * .24f) continue;
                if (source.spans().stream().anyMatch(mark -> sameLowerPhrase(mark, page, first.owner(), last.owner())))
                    continue;
                PrintedStaffAdmission.Rules floor = (line, x) -> track.at(x)[0];
                int left = Math.round(first.x()), right = Math.round(last.x());
                var printed = DetachedPrintedBow.returningBelowRule(raw, width, height, left, right, gap, floor);
                if (printed == null || printed.first() - left > gap * .70f
                        || right - printed.last() > gap * .60f) continue;
                var prepared = DetachedPrintedBow.returningBelowRule(gray, width, height, left, right, gap, floor);
                if (prepared == null || Math.abs(prepared.first() - printed.first()) > gap * .20f
                        || Math.abs(prepared.last() - printed.last()) > gap * .20f
                        || Math.abs(prepared.peakX() - printed.peakX()) > gap * .35f) continue;
                if (spans == null) {
                    spans = new ArrayList<>(source.spans());
                    candidates = new ArrayList<>(source.candidates());
                }
                if (spans.stream().anyMatch(mark -> sameLowerPhrase(mark, page, first.owner(), last.owner())))
                    continue;
                candidates.removeIf(mark -> sameLowerPhrase(mark, page, first.owner(), last.owner()));
                var evidence = new ScoreSlurSpan.ArcEvidence(page,
                        printed.first() / (float) width, printed.firstY() / (float) height,
                        printed.last() / (float) width, printed.lastY() / (float) height);
                spans.add(new ScoreSlurPages.Span(
                        "printed-page-" + page + "-bottom-rule-" + first.owner() + "-" + last.owner(),
                        new ScoreSlurPages.Anchor(page, first.owner()), new ScoreSlurPages.Anchor(page, last.owner()),
                        ScoreSlurSpan.Placement.BELOW, ScoreSlurSpan.LineType.SOLID, List.of(evidence)));
            }
        }
        if (spans == null) return captured;
        return new PrintedSlurPageCapture.Result(
                ScoreSlurSource.capture(spans, candidates, List.of(new ScoreSlurPages.Page(page, notes.size()))),
                captured.statuses(), captured.limitReached(), captured.declined(), captured.pageEdges());
    }

    /** A lower voice may leave a held chord under a long bow crossing the bottom rules. */
    /** In a shared bass staff the moving upstems can carry a phrase over a held downstem. */
    private static void appendDottedBassPhrases(List<ScoreSlurPages.Span> spans,
            List<ScoreSlurPages.Span> candidates, int page, List<ScoreNoteEvent> notes,
            List<PrintedSlurOwners.Head> heads, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] raw, byte[] gray, int width, int height, Set<PrintedSlurOwners.Tie> ties) {
        var bars = new TreeMap<Integer, List<PrintedSlurOwners.Head>>();
        for (var h : heads)
            if (!h.grace() && h.staffCount() == 2 && h.staffIndex() == 1)
                bars.computeIfAbsent(notes.get(h.owner()).measureIndex(), k -> new ArrayList<>()).add(h);
        for (var e : bars.entrySet()) {
            var next = bars.get(e.getKey() + 1);
            if (next == null || e.getValue().size() < 3 || e.getValue().size() > 4
                    || next.size() < 3 || next.size() > 4) continue;
            var line = new ArrayList<PrintedSlurOwners.Head>();
            for (var bar : List.of(e.getValue(), next)) {
                for (var h : bar) {
                    var n = notes.get(h.owner());
                    if (n.stemDirection() > 0 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                            && n.augmentationDots() == 1 && !n.crossStaffBeam() && !n.tiedFromPrevious()
                            && n.tupletDivisor() == 1 && n.kind() == ScoreNoteEvent.Kind.PITCHED
                            && n.visualSize() == ScoreNoteEvent.VisualSize.FULL) line.add(h);
                }
            }
            if (line.size() != 4) continue;
            line.sort(Comparator.comparingInt(PrintedSlurOwners.Head::owner));
            var a = line.get(0);
            var b = line.get(3);
            if (!e.getValue().contains(line.get(1)) || !next.contains(line.get(2))
                    || a.soundingPitch() == b.soundingPitch() || a.soundingPitch() < 0 || b.soundingPitch() < 0
                    || ties.contains(new PrintedSlurOwners.Tie(a.owner(), b.owner()))
                    || spans.stream().anyMatch(s -> s.start().pageIndex() == page
                        && (s.start().noteIndex() == a.owner() || s.end().noteIndex() == b.owner()))) continue;
            for (var staff : staffs) {
                float g = staff.gap();
                if (staff.count() != 2 || staff.index() != 1 || g < 12 || g > 32
                        || b.x() - a.x() < 14 * g || b.x() - a.x() > 36 * g
                        || Math.abs(a.y() - staff.bottom()) > 4 * g
                        || Math.abs(b.y() - staff.bottom()) > 4 * g
                        || e.getValue().stream().noneMatch(h -> notes.get(h.owner()).stemDirection() < 0
                            && Math.abs(h.x() - a.x()) < .4f * g && h.y() - a.y() > .75f * g)) continue;
                boolean ordered = true;
                for (int i = 1; i < line.size(); i++) {
                    float dx = line.get(i).x() - line.get(i - 1).x();
                    if (dx < 3 * g || dx > 14 * g || line.get(i).voice() != a.voice()
                            || line.get(i).attack() - line.get(i - 1).attack() != lowerDurationTicks(notes.get(line.get(i - 1).owner())))
                        ordered = false;
                }
                if (!ordered) break;
                var arc = dottedBassBow(raw, gray, width, height, a.x(), b.x(), staff.top(), g);
                if (arc != null) addMovingBow(spans, candidates, page, a, b, arc,
                        width, height, ScoreSlurSpan.Placement.ABOVE);
                break;
            }
        }
    }

    private static VoiceBow dottedBassBow(byte[] raw, byte[] gray, int width, int height,
            float first, float last, float top, float gap) {
        // Sample just inside the shafts. A shallow curve may merge with a rule
        // near one end, so move the sample inwards before abandoning the bow.
        for (float inset : new float[]{.7f, 1.1f, 1.5f}) {
            int left = Math.round(first + gap * (.55f + inset));
            int right = Math.round(last + gap * (.55f - inset));
            for (float scale : new float[]{1.3f, 1.5f}) {
                var a = staffTopBow(raw, width, height, left, right, top, gap, scale);
                if (a != null && a.agrees(staffTopBow(gray, width, height, left, right, top, gap, scale), gap))
                    return a;
            }
        }
        return null;
    }

    private static VoiceBow staffTopBow(byte[] ink, int width, int height,
            int left, int right, float top, float gap, float scale) {
        float stroke = gap * scale;
        var starts = voiceBands(ink, width, height, left, top - 1.3f * gap, top + 1.2f * gap, stroke);
        var ends = voiceBands(ink, width, height, right, top - 1.3f * gap, top + 1.2f * gap, stroke);
        var centers = voiceBands(ink, width, height, (left + right) / 2,
                top - 2.5f * gap, top - .35f * gap, stroke);
        return fitVoiceBow(ink, width, height, stroke, left, right, starts, ends, centers, true, false);
    }

    static ScoreSlurSource appendMovingLowerBows(ScoreSlurSource source, List<ScoreNoteEvent> notes,
            int page, List<PrintedSlurOwners.Head> heads, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] raw, byte[] gray, int width, int height, Set<PrintedSlurOwners.Tie> ties) {
        if (raw == null || raw == gray || raw.length != (long) width * height
                || gray == null || gray.length != raw.length) return source;
        var bars = new TreeMap<Integer, List<PrintedSlurOwners.Head>>();
        for (var h : heads) {
            if (h.grace() || h.staffIndex() != 0 || h.staffCount() != 2) continue;
            bars.computeIfAbsent(notes.get(h.owner()).measureIndex(), k -> new ArrayList<>()).add(h);
        }
        var spans = new ArrayList<>(source.spans());
        var candidates = new ArrayList<>(source.candidates());
        appendDottedBassPhrases(spans, candidates, page, notes, heads, staffs, raw, gray, width, height, ties);
        for (var bar : bars.values()) {
            if (bar.size() < 4 || bar.size() > 10) continue;
            appendLedgerBow(spans, candidates, notes, page, bar, staffs, raw, gray, width, height, ties);
            var next = bars.get(notes.get(bar.get(0).owner()).measureIndex() + 1);
            if (next != null && next.size() >= 4 && next.size() <= 10)
                appendRisingRun(spans, candidates, notes, page, bar, next, staffs, raw, gray, width, height);
            var attacks = new TreeMap<Long, PrintedSlurOwners.Head>();
            for (var h : bar) attacks.merge(h.attack(), h, (a, b) -> a.y() > b.y() ? a : b);
            if (attacks.size() >= 2)
                appendOverTiedBass(spans, candidates, notes, page, bar, attacks.firstEntry().getValue(),
                        staffs, raw, gray, width, height, ties);
            if (attacks.size() < 3 || attacks.size() > 5) continue;
            var a = attacks.firstEntry().getValue();
            var b = attacks.lastEntry().getValue();
            var held = notes.get(a.owner());
            if (held.stemDirection() != -1 || held.beamCount() != 0 || held.tiedFromPrevious()
                    || held.unbeamedDurationBeats() < 1 || held.augmentationDots() > 1 || a.owner() >= b.owner()
                    || a.soundingPitch() < 0 || b.soundingPitch() < 0 || a.soundingPitch() == b.soundingPitch()
                    || ties.contains(new PrintedSlurOwners.Tie(a.owner(), b.owner()))
                    || spans.stream().anyMatch(s -> s.start().pageIndex() == page && s.end().pageIndex() == page
                            && s.start().noteIndex() == a.owner() && s.end().noteIndex() == b.owner())) continue;
            float gap = 0;
            for (var staff : staffs)
                if (staff.index() == 0 && staff.count() == 2 && a.y() >= staff.top() - staff.gap() * .4f
                        && a.y() <= staff.bottom() + staff.gap() * .4f) {
                    gap = staff.gap();
                    break;
                }
            if (!(gap >= 12 && gap <= 26) || b.x() - a.x() < gap * 6 || b.x() - a.x() > gap * 12) continue;
            boolean chord = false;
            for (var h : bar)
                if (h.attack() == a.attack() && Math.abs(h.x() - a.x()) <= gap * .35f
                        && a.y() - h.y() >= gap && notes.get(h.owner()).stemDirection() >= 0) chord = true;
            if (!chord || !lowerMotion(notes, attacks.values(), gap)) continue;
            appendHeldUpperBow(spans, candidates, notes, page, bar, bars.get(held.measureIndex() + 1),
                    a, raw, gray, width, height, gap, ties);
            boolean falling = attacks.size() == 3 && b.y() - a.y() >= 1.7f * gap
                    && b.y() - a.y() <= 3.2f * gap && notes.get(b.owner()).stemDirection() == -1;
            var arc = lowerBow(raw, width, height, a, b, gap, falling);
            if (arc == null) continue;
            var prepared = lowerBow(gray, width, height, a, b, gap, falling);
            if (arc.agrees(prepared, gap))
                addMovingBow(spans, candidates, page, a, b, arc, width, height, ScoreSlurSpan.Placement.BELOW);
        }
        return spans.size() == source.spans().size() ? source
                : ScoreSlurSource.capture(spans, candidates, List.of(new ScoreSlurPages.Page(page, notes.size())));
    }

    private static boolean lowerMotion(List<ScoreNoteEvent> notes, Collection<PrintedSlurOwners.Head> line,
            float gap) {
        PrintedSlurOwners.Head prior = null;
        int down = 0;
        for (var h : line) {
            var n = notes.get(h.owner());
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.tiedFromPrevious()) return false;
            if (prior != null) {
                if (n.beamCount() != 1 || n.augmentationDots() != 0 || n.stemDirection() > 0 || h.x() - prior.x() < gap
                        || prior.voice() != h.voice() || h.owner() <= prior.owner()
                        || h.attack() - prior.attack() != lowerDurationTicks(notes.get(prior.owner())))
                    return false;
                if (n.stemDirection() == -1) down++;
            }
            prior = h;
        }
        return down >= line.size() - 2;
    }

    private static long lowerDurationTicks(ScoreNoteEvent note) {
        return note.beamCount() == 1 ? 5040
                : Math.round(10080 * note.unbeamedDurationBeats() * (note.augmentationDots() == 1 ? 1.5f : 1));
    }

    private record VoiceBow(int left, float start, float middle, int right, float end) {
        boolean agrees(VoiceBow other, float gap) {
            return other != null && left == other.left && right == other.right
                    && Math.abs(start - other.start) <= gap * .14f
                    && Math.abs(end - other.end) <= gap * .14f
                    && Math.abs(middle - other.middle) <= gap * .14f;
        }
    }

    private static void addMovingBow(List<ScoreSlurPages.Span> spans, List<ScoreSlurPages.Span> candidates,
            int page, PrintedSlurOwners.Head a, PrintedSlurOwners.Head b, VoiceBow arc,
            int width, int height, ScoreSlurSpan.Placement placement) {
        var start = new ScoreSlurPages.Anchor(page, a.owner());
        var end = new ScoreSlurPages.Anchor(page, b.owner());
        var proof = new ScoreSlurSpan.ArcEvidence(page, arc.left / (float) width, arc.start / height,
                arc.right / (float) width, arc.end / height);
        candidates.removeIf(s -> s.start().equals(start) && s.end().equals(end) && s.placement() == placement);
        String prefix = placement == ScoreSlurSpan.Placement.ABOVE ? "printed-upper-motion:" : "printed-lower-motion:";
        spans.add(new ScoreSlurPages.Span(prefix + page + ":" + a.owner(), start, end,
                placement, ScoreSlurSpan.LineType.SOLID, List.of(proof)));
    }

    /** A rising run can leave the staff and crest over several ledger lines in the next bar. */
    private static void appendRisingRun(List<ScoreSlurPages.Span> spans, List<ScoreSlurPages.Span> candidates,
            List<ScoreNoteEvent> notes, int page, List<PrintedSlurOwners.Head> bar,
            List<PrintedSlurOwners.Head> next, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] raw, byte[] gray, int width, int height) {
        var first = bar.get(0);
        var last = next.get(next.size() - 1);
        var start = notes.get(first.owner());
        if (start.staffStep() > 4 || notes.get(last.owner()).staffStep() < 10
                || first.soundingPitch() < 0 || last.soundingPitch() <= first.soundingPitch()) return;
        for (var span : spans)
            if ((span.start().pageIndex() == page && span.start().noteIndex() == first.owner())
                    || (span.end().pageIndex() == page && span.end().noteIndex() == last.owner())) return;
        float gap = 0;
        for (var staff : staffs)
            if (staff.index() == 0 && staff.count() == 2 && staff.gap() >= 12 && staff.gap() <= 26
                    && Math.abs(first.y() + start.staffStep() * staff.gap() * .5f - staff.bottom()) < staff.gap()) {
                gap = staff.gap();
                break;
            }
        if (gap == 0 || last.x() - first.x() < 15 * gap || last.x() - first.x() > 30 * gap
                || first.y() - last.y() < 4 * gap || first.y() - last.y() > 9 * gap) return;
        var prior = first;
        float highest = first.y();
        for (var group : List.of(bar, next)) for (var h : group) {
            var n = notes.get(h.owner());
            if (n.beamCount() != 1 || n.stemDirection() != -1 || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || h.voice() != first.voice()) return;
            if (h != first && (h.owner() <= prior.owner() || h.attack() - prior.attack() != 5040
                    || h.x() - prior.x() < gap || h.x() - prior.x() > 5 * gap)) return;
            highest = Math.min(highest, h.y());
            prior = h;
        }
        if (last.y() - highest < 1.2f * gap) return;
        var bow = risingBow(raw, width, height, first, last, highest, gap);
        if (bow != null && bow.agrees(risingBow(gray, width, height, first, last, highest, gap), gap))
            addMovingBow(spans, candidates, page, first, last, bow, width, height, ScoreSlurSpan.Placement.ABOVE);
    }

    // Fit a piecewise curve: the steep entrance crosses staff rules while the long shoulder
    // above the ledger notes is nearly flat. Every segment needs continuous thin ink.
    private static VoiceBow risingBow(byte[] ink, int width, int height, PrintedSlurOwners.Head first,
            PrintedSlurOwners.Head last, float highest, float gap) {
        int left = Math.round(first.x() + .6f * gap), right = Math.round(last.x() - .55f * gap);
        int top = Math.round(highest - 3 * gap), bottom = Math.round(first.y() - gap);
        if (top < 0 || bottom >= height || left < 0 || right >= width) return null;
        float[] y = new float[11];
        int[] x = new int[y.length];
        for (int i = 0; i < y.length; i++) {
            x[i] = left + Math.round((right - left) * i / 10f);
            float low = i == 0 ? first.y() - 2.5f * gap : top;
            var runs = voiceBands(ink, width, height, x[i], low, i == 0 ? bottom : y[i - 1] + 1.65f * gap, gap);
            if (runs.isEmpty()) return null;
            y[i] = runs.get(0);
            if (i == 0) continue;
            float delta = y[i] - y[i - 1];
            if (i >= 2 && delta < y[i - 1] - y[i - 2] - .17f * gap) return null;
            if (i <= 6 && delta > -.28f * gap) return null;
            if (!risingSegment(ink, width, height, x[i - 1], x[i], y[i - 1], y[i], gap)) return null;
        }
        if (highest - y[8] < .6f * gap || y[10] - y[8] < .75f * gap
                || last.y() - y[10] < gap || last.y() - y[10] > 3.5f * gap
                || (y[0] + y[10]) * .5f - y[5] < 2 * gap) return null;
        return new VoiceBow(left, y[0], y[5], right, y[10]);
    }

    private static boolean risingSegment(byte[] ink, int width, int height, int left, int right,
            float start, float end, float gap) {
        int missed = 0, run = 0;
        float error = 0;
        for (int x = left; x <= right; x++) {
            float target = start + (end - start) * (x - left) / (right - left);
            float delta = voiceOffset(ink, width, height, x, target, gap);
            if (Math.abs(delta) > .23f * gap) {
                if (++run > .4f * gap || ++missed > (right - left) * (start - end > gap ? .36f : .24f)) return false;
            } else {
                error += Math.abs(delta);
                run = 0;
            }
        }
        return error <= (right - left + 1 - missed) * gap * .105f;
    }

    /** Upper ledger slurs above a rising beam or a pair of octave chords. */
    private static void appendLedgerBow(List<ScoreSlurPages.Span> spans, List<ScoreSlurPages.Span> candidates,
            List<ScoreNoteEvent> notes, int page, List<PrintedSlurOwners.Head> bar,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] raw, byte[] gray, int width, int height,
            Set<PrintedSlurOwners.Tie> ties) {
        var x = bar.get(0);
        var y = bar.get(1);
        if (x.attack() != y.attack() || bar.get(2).attack() == x.attack()) return;
        var top = x.y() < y.y() ? x : y;
        var lower = top == x ? y : x;
        var opening = notes.get(top.owner());
        var bass = notes.get(lower.owner());
        boolean rising = opening.tiedFromPrevious() && opening.stemDirection() == 1;
        PrintedSlurOwners.Head first, last;
        if (rising) {
            if (bar.size() < 6 || opening.beamCount() != 1 || bass.beamCount() != 1 || bass.stemDirection() != -1)
                return;
            first = bar.get(2);
            last = bar.get(bar.size() - 1);
            var prior = lower;
            for (int i = 2; i < bar.size(); i++) {
                var h = bar.get(i);
                var n = notes.get(h.owner());
                if (h.attack() - prior.attack() != 5040 || h.x() <= prior.x() || h.y() >= prior.y()
                        || h.voice() != lower.voice() || h.soundingPitch() <= prior.soundingPitch()
                        || n.stemDirection() != -1 || n.beamCount() != 1 || n.tiedFromPrevious()) return;
                prior = h;
            }
        } else {
            var u = bar.get(2);
            var v = bar.get(3);
            first = top;
            last = u.y() < v.y() ? u : v;
            var inner = last == u ? v : u;
            if (u.attack() != v.attack() || last.attack() - first.attack() != 10080
                    || bar.size() > 4 && bar.get(4).attack() == last.attack()
                    || lower.soundingPitch() < 0 || inner.soundingPitch() < 0 || top.soundingPitch() - lower.soundingPitch() != 12
                    || last.soundingPitch() - inner.soundingPitch() != 12) return;
            for (int i = 0; i < 4; i++) {
                var n = notes.get(bar.get(i).owner());
                if (n.stemDirection() != -1 || n.tiedFromPrevious()
                        || (i < 2 ? n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 : n.beamCount() != 1))
                    return;
            }
        }
        if (first.owner() >= last.owner() || first.soundingPitch() < 0 || last.soundingPitch() <= first.soundingPitch()
                || first.voice() != last.voice() || ties.contains(new PrintedSlurOwners.Tie(first.owner(), last.owner()))
                || notes.get(last.owner()).staffStep() < 10) return;
        for (int i = 0; i < (rising ? bar.size() : 4); i++) {
            var n = notes.get(bar.get(i).owner());
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.augmentationDots() != 0) return;
        }
        for (var s : spans)
            if (s.placement() == ScoreSlurSpan.Placement.ABOVE &&
                    ((s.start().pageIndex() == page && s.start().noteIndex() == first.owner())
                    || (s.end().pageIndex() == page && s.end().noteIndex() == last.owner()))) return;
        for (var staff : staffs) {
            float gap = staff.gap();
            if (staff.count() != 2 || staff.index() != 0 || !(gap >= 12 && gap <= 26)
                    || Math.abs(lower.y() + bass.staffStep() * gap * .5f - staff.bottom()) > 1.45f * gap
                    || Math.abs(top.x() - lower.x()) > gap * .4f) continue;
            float span = (last.x() - first.x()) / gap, climb = (first.y() - last.y()) / gap;
            if (rising ? span < 5 || span > 12 || climb < 2.5f || climb > 5.5f
                    : span < 3 || span > 7 || climb < .22f || climb > 1.3f) return;
            var arc = ledgerBow(raw, width, height, first, last, gap, rising);
            if (arc != null && arc.agrees(ledgerBow(gray, width, height, first, last, gap, rising), gap))
                addMovingBow(spans, candidates, page, first, last, arc, width, height, ScoreSlurSpan.Placement.ABOVE);
            return;
        }
    }

    private static VoiceBow ledgerBow(byte[] ink, int width, int height,
            PrintedSlurOwners.Head a, PrintedSlurOwners.Head b, float gap, boolean rising) {
        int left = Math.round(a.x() + .18f * gap), right = Math.round(b.x() - (rising ? .30f : .65f) * gap);
        var starts = voiceBands(ink, width, height, left, a.y() - (rising ? 1.32f : 1.8f) * gap,
                a.y() - .55f * gap, gap);
        var ends = voiceBands(ink, width, height, right, b.y() - 1.7f * gap, b.y() - .4f * gap, gap);
        var centers = voiceBands(ink, width, height, (left + right) / 2, b.y() - 2.1f * gap,
                b.y() + .55f * gap, gap);
        return fitVoiceBow(ink, width, height, gap, left, right, starts, ends, centers, true, rising);
    }

    /** An eighth tied into the bottom of a chord can also slur to its top note. */
    private static void appendOverTiedBass(List<ScoreSlurPages.Span> spans, List<ScoreSlurPages.Span> candidates,
            List<ScoreNoteEvent> notes, int page, List<PrintedSlurOwners.Head> bar, PrintedSlurOwners.Head a,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] raw, byte[] gray, int width, int height,
            Set<PrintedSlurOwners.Tie> ties) {
        var entry = notes.get(a.owner());
        if (entry.stemDirection() != 1 || entry.beamCount() != 1 || entry.tupletDivisor() != 1
                || entry.augmentationDots() != 0 || entry.crossStaffBeam() || a.soundingPitch() < 0) return;
        for (var span : spans)
            if (span.start().pageIndex() == page && span.start().noteIndex() == a.owner()) return;
        PrintedSlurOwners.Head top = null, tied = null;
        int count = 0;
        for (var h : bar) {
            if (h == a) continue;
            long delta = h.attack() - a.attack();
            if (delta < 5040) return;
            if (delta > 5040) continue;
            var n = notes.get(h.owner());
            if (n.stemDirection() == 0 || n.beamCount() != 0 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL)
                return;
            if (ties.contains(new PrintedSlurOwners.Tie(a.owner(), h.owner()))) tied = h;
            if (top == null || h.y() < top.y()) top = h;
            count++;
        }
        if (count < 2 || tied == null || top == tied || top.owner() <= a.owner()
                || top.soundingPitch() <= a.soundingPitch() || notes.get(top.owner()).tiedFromPrevious()) return;
        for (var staff : staffs) {
            float gap = staff.gap();
            if (staff.index() != 0 || staff.count() != 2 || gap < 12 || gap > 26
                    || Math.abs(staff.bottom() - a.y() - entry.staffStep() * gap * .5f) > gap
                    || Math.abs(a.y() - tied.y()) > .35f * gap || Math.abs(top.x() - tied.x()) > .35f * gap
                    || top.x() - a.x() < gap * 2.4f || top.x() - a.x() > gap * 4.5f
                    || a.y() - top.y() < 3 * gap || a.y() - top.y() > 4.6f * gap) continue;
            // Seek a common visible tip before the right edge fades into the chord.
            int left = Math.round(a.x() + .48f * gap);
            for (int right = Math.round(top.x() - .16f * gap); right >= top.x() - .7f * gap; right--) {
                var bow = compactBow(raw, width, height, left, right, top.y(), gap);
                if (bow != null && bow.agrees(compactBow(gray, width, height, left, right, top.y(), gap), gap)) {
                    addMovingBow(spans, candidates, page, a, top, bow, width, height, ScoreSlurSpan.Placement.ABOVE);
                    return;
                }
            }
            return;
        }
    }

    private static VoiceBow compactBow(byte[] ink, int width, int height, int left, int right, float y, float gap) {
        float high = y - 2.1f * gap;
        var starts = voiceBands(ink, width, height, left, high, y + .2f * gap, gap);
        var ends = voiceBands(ink, width, height, right, high, y - .55f * gap, gap);
        var centers = voiceBands(ink, width, height, (left + right) / 2, high, y - .7f * gap, gap);
        VoiceBow result = null;
        for (float start : starts) for (float end : ends) for (float center : centers) {
            float bend = (start + end) * .5f - center;
            if (bend < .23f * gap || bend > .8f * gap || start - center < .3f * gap
                    || end - center < 0 || Math.abs(start - end) > 2.3f * bend
                    || !voiceRibbon(ink, width, height, left, right, start, end, -bend, gap, false)) continue;
            if (result != null) return null;
            result = new VoiceBow(left, start, center, right, end);
        }
        return result;
    }

    /** A sustained upper voice can carry a separate slur over the barline to the next split chord. */
    private static void appendHeldUpperBow(List<ScoreSlurPages.Span> spans, List<ScoreSlurPages.Span> candidates,
            List<ScoreNoteEvent> notes, int page, List<PrintedSlurOwners.Head> bar,
            List<PrintedSlurOwners.Head> next, PrintedSlurOwners.Head lower, byte[] raw, byte[] gray,
            int width, int height, float gap, Set<PrintedSlurOwners.Tie> ties) {
        if (next == null || next.size() < 2) return;
        var a = lower;
        for (var h : bar)
            if (h.attack() == lower.attack() && h.y() < a.y()) a = h;
        var held = notes.get(a.owner());
        if (a.attack() != lower.attack() || a.y() > lower.y() - gap || Math.abs(a.x() - lower.x()) > .35f * gap
                || held.stemDirection() != 1 || held.beamCount() != 0 || held.tupletDivisor() != 1
                || held.unbeamedDurationBeats() < 2 || held.augmentationDots() > 1 || held.tiedFromPrevious()
                || held.kind() != ScoreNoteEvent.Kind.PITCHED || held.visualSize() != ScoreNoteEvent.VisualSize.FULL)
            return;
        long release = a.attack() + lowerDurationTicks(held);
        PrintedSlurOwners.Head b = null, bass = null;
        for (var h : next) {
            if (h.attack() < release) return;
            if (h.attack() != release) continue;
            if (notes.get(h.owner()).stemDirection() == -1 && bass == null) bass = h;
            else if (notes.get(h.owner()).stemDirection() >= 0 && b == null) b = h;
            else return;
        }
        if (b == null || bass == null || bass.y() - b.y() < gap || Math.abs(bass.x() - b.x()) > .4f * gap
                || a.owner() >= b.owner() || b.x() - a.x() < 7 * gap || b.x() - a.x() > 16 * gap
                || b.y() - a.y() < gap || b.y() - a.y() > 3 * gap || a.voice() != b.voice()
                || a.soundingPitch() < 0 || b.soundingPitch() < 0 || a.soundingPitch() == b.soundingPitch()
                || ties.contains(new PrintedSlurOwners.Tie(a.owner(), b.owner()))) return;
        var end = notes.get(b.owner());
        if (end.beamCount() != 1 || end.tiedFromPrevious() || end.crossStaffBeam() || held.crossStaffBeam()
                || end.kind() != ScoreNoteEvent.Kind.PITCHED || end.visualSize() != ScoreNoteEvent.VisualSize.FULL)
            return;
        for (var s : spans)
            if ((s.start().pageIndex() == page && s.start().noteIndex() == a.owner())
                    || (s.end().pageIndex() == page && s.end().noteIndex() == b.owner())) return;
        var arc = upperBow(raw, width, height, a, b, gap);
        if (arc != null && arc.agrees(upperBow(gray, width, height, a, b, gap), gap))
            addMovingBow(spans, candidates, page, a, b, arc, width, height, ScoreSlurSpan.Placement.ABOVE);
    }

    private static VoiceBow upperBow(byte[] ink, int width, int height, PrintedSlurOwners.Head a,
            PrintedSlurOwners.Head b, float gap) {
        int left = Math.round(a.x() + gap * .70f), right = Math.round(b.x() - gap * .78f);
        var starts = voiceBands(ink, width, height, left, a.y() - 1.5f * gap, a.y() - .4f * gap, gap);
        var ends = voiceBands(ink, width, height, right, b.y() - 2 * gap, b.y() - .8f * gap, gap);
        var centers = voiceBands(ink, width, height, (left + right) / 2, a.y() - 2 * gap, a.y() + gap, gap);
        return fitVoiceBow(ink, width, height, gap, left, right, starts, ends, centers, true, false);
    }

    /** Fit a unique thin parabola, allowing brief occlusion where it crosses a printed rule. */
    private static VoiceBow lowerBow(byte[] ink, int width, int height, PrintedSlurOwners.Head a,
            PrintedSlurOwners.Head b, float gap, boolean falling) {
        int left = Math.round(a.x() + gap * .73f), right = Math.round(b.x() - gap * .90f);
        int middle = (left + right) / 2;
        var starts = voiceBands(ink, width, height, left, a.y() + gap * .85f, a.y() + gap * 3.9f, gap);
        var ends = voiceBands(ink, width, height, right, b.y() + gap * 2.25f, b.y() + gap * 4.8f, gap);
        var centers = voiceBands(ink, width, height, middle, a.y() + gap * 1.5f, a.y() + gap * 5.25f, gap);
        var bow = fitVoiceBow(ink, width, height, gap, left, right, starts, ends, centers, false, false);
        if (bow != null || !falling) return bow;
        // For a steep descent the first crossing can hide in a rule. Sample closer to the stem.
        left = Math.round(a.x() + gap * .23f);
        starts = voiceBands(ink, width, height, left, a.y() + gap * 1.6f, a.y() + gap * 3.4f, gap);
        centers = voiceBands(ink, width, height, (left + right) / 2, a.y() + gap * 3, a.y() + gap * 5.5f, gap);
        return fitVoiceBow(ink, width, height, gap, left, right, starts, ends, centers, false, true);
    }

    private static VoiceBow fitVoiceBow(byte[] ink, int width, int height, float gap, int left, int right,
            List<Float> starts, List<Float> ends, List<Float> centers, boolean above, boolean flatTip) {
        VoiceBow result = null;
        for (float start : starts) for (float end : ends) for (float center : centers) {
            float depth = center - (start + end) * .5f;
            float bend = above ? -depth : depth;
            if (bend < gap * .50f || bend > gap * 1.55f) continue;
            // A quadratic ends horizontally when its endpoint drop equals four times its sag.
            if (flatTip ? Math.abs(end - start - 4 * depth) > .55f * bend
                    : Math.abs(end - start) > 2.5f * bend) continue;
            if (!voiceRibbon(ink, width, height, left, right, start, end, depth, gap, flatTip)) continue;
            if (result != null) return null;
            result = new VoiceBow(left, start, center, right, end);
        }
        return result;
    }

    private static List<Float> voiceBands(byte[] ink, int width, int height, int x,
            float low, float high, float gap) {
        int first = Math.round(low), last = Math.round(high);
        if (x < 0 || x >= width || first < 0 || last >= height) return List.of();
        var bands = new ArrayList<Float>();
        int start = first;
        for (int y = first; y <= last; y++) {
            if ((ink[y * width + x] & 255) < 167) continue;
            if (start != first && y > start && y - start <= gap * .32f) {
                if (bands.size() == 6) return List.of();
                bands.add((start + y - 1) * .5f);
            }
            start = y + 1;
        }
        return bands;
    }

    private static float voiceOffset(byte[] ink, int width, int height, int x, float target, float gap) {
        int top = Math.round(target - gap * .6f), bottom = Math.round(target + gap * .6f);
        if (top < 0 || bottom >= height) return Float.POSITIVE_INFINITY;
        int from = top;
        float best = Float.POSITIVE_INFINITY;
        for (int y = top; y <= bottom; y++) {
            if ((ink[y * width + x] & 255) < 167) continue;
            if (from != top && y > from && y - from <= gap * .32f) {
                float delta = (from + y - 1) * .5f - target;
                if (Math.abs(delta) < Math.abs(best)) best = delta;
            }
            from = y + 1;
        }
        return best;
    }

    private static boolean voiceRibbon(byte[] ink, int width, int height, int left, int right,
            float start, float end, float depth, float gap, boolean flatTip) {
        int missing = 0, run = 0, size = right - left + 1;
        float error = 0, deepest = Float.NEGATIVE_INFINITY, sign = depth < 0 ? -1 : 1;
        for (int x = left; x <= right; x++) {
            float t = (x - left) / (float) (right - left);
            float target = start + t * (end - start) + 4 * depth * t * (1 - t);
            float best = voiceOffset(ink, width, height, x, target, gap);
            if (Math.abs(best) > gap * .22f) {
                if (++missing > size * .14f || ++run > gap * .51f) return false;
            } else {
                // At the flattened tip require actual ink near the final height, not just a fitted tangent.
                if (flatTip && t > .90f && Math.abs(target + best - end) > gap * .15f) return false;
                run = 0;
                error += Math.abs(best);
                deepest = Math.max(deepest, sign * (target + best));
            }
        }
        return error <= (size - missing) * gap * .055f && (flatTip
                || deepest - Math.max(sign * start, sign * end) >= gap * (size < 4 * gap ? .045f : .12f));
    }

    private static boolean sameLowerPhrase(ScoreSlurPages.Span span, int page, int first, int last) {
        return span.placement() == ScoreSlurSpan.Placement.BELOW
                && span.start().pageIndex() == page && span.end().pageIndex() == page
                && span.start().noteIndex() == first && span.end().noteIndex() == last;
    }

    /** The upper opening sustain can own an outward cap beyond the ordinary head window. */
    private static ScoreSlurSource retainHeldOpeningPhrases(
            ScoreSlurSource source, List<PrintedSlurPageCapture.Declined> declined,
            ScorePageInterpretation score, int page, Map<Integer, ScoreNoteTiming.WrittenPlacement> written,
            byte[] original, int width, int height, Set<PrintedSlurOwners.Tie> ties) {
        if (original == null || original.length != (long) width * height || declined.isEmpty()) return source;
        var spans = new ArrayList<>(source.spans());
        var candidates = new ArrayList<>(source.candidates());
        for (var drop : declined) {
            var bow = drop.bow();
            float gap = drop.frame().track().at(bow.start().x())[1];
            int length = bow.end().x() - bow.start().x();
            if (drop.status() != PrintedSlurOwners.Status.NO_START_OWNER || !bow.above()
                    || length < gap * 6 || length > gap * 10 || bow.rmsInGaps() > .065f
                    || bow.bendInGaps() < .75f || bow.bendInGaps() > 1.45f
                    || bow.points().size() < length * .9f) continue;
            PrintedSlurOwners.Location first = null, last = null;
            for (var head : drop.frame().heads()) {
                if (head.staffCount() != 1 || head.grace()) continue;
                var note = score.notes().get(head.owner());
                var clock = written.get(head.owner());
                if (clock == null || clock.grace() || note.kind() != ScoreNoteEvent.Kind.PITCHED
                        || note.crossStaffBeam() || note.tiedFromPrevious()) continue;
                float startX = bow.start().x() - head.x(), startY = head.y() - bow.start().y();
                if (startX >= gap * .8f && startX <= gap * 1.12f
                        && startY >= gap * .55f && startY <= gap * 1.22f
                        && clock.onsetBeats() == 0 && note.stemDirection() == 1 && note.beamCount() == 0
                        && note.unbeamedDurationBeats() == 2 && note.augmentationDots() == 1) {
                    if (first != null) { first = null; break; }
                    first = head;
                }
                float endY = head.y() - bow.end().y();
                if (Math.abs(bow.end().x() - head.x()) <= gap * .22f
                        && endY >= gap * .58f && endY <= gap * 1.35f
                        && clock.onsetBeats() > 0 && note.stemDirection() == -1 && note.beamCount() >= 2) {
                    if (last != null) { last = null; break; }
                    last = head;
                }
            }
            if (first == null || last == null || first.owner() >= last.owner()) continue;
            int from = first.owner(), to = last.owner();
            var a = score.notes().get(from);
            var b = score.notes().get(to);
            if (a.measureIndex() != b.measureIndex() || a.diatonicPitchIdentity() == b.diatonicPitchIdentity()
                    || written.get(to).onsetBeats() >= written.get(from).durationBeats()
                    || ties.contains(new PrintedSlurOwners.Tie(from, to))
                    || spans.stream().anyMatch(s -> s.start().pageIndex() == page
                            && s.start().noteIndex() == from && s.end().noteIndex() == to)) continue;
            var column = first;
            boolean independentOpening = drop.frame().heads().stream().anyMatch(other ->
                    other.owner() != from && Math.abs(other.x() - column.x()) <= gap * .18f
                    && other.y() >= column.y() + gap && score.notes().get(other.owner()).stemDirection() == -1);
            if (!independentOpening) continue;
            int supported = 0;
            for (var point : bow.points()) {
                int y = Math.round(point.y()), x = point.x();
                if (y < 1 || y >= height - 1 || x < 0 || x >= width) continue;
                for (int row = y - 1; row <= y + 1; row++) {
                    if ((original[row * width + x] & 255) < 155) { supported++; break; }
                }
            }
            if (supported < bow.points().size() * .92f) continue;
            var recovery = PrintedSlurOwners.geometryBinding(
                    "printed-page-" + page + "-held-opening-" + from + "-" + to,
                    page, bow, first, last, width, height).span().orElseThrow();
            spans.add(recovery);
            candidates.removeIf(s -> s.start().pageIndex() == page
                    && s.start().noteIndex() == from && s.end().noteIndex() == to);
        }
        return spans.size() == source.spans().size() ? source : ScoreSlurSource.capture(
                spans, candidates, List.of(new ScoreSlurPages.Page(page, score.notes().size())));
    }

    /** Trace a short descending bow in the source when the prepared rail splits its contour. */
    private static ScoreSlurSource recoverShortRuleCrossings(
            ScoreSlurSource slurs, List<ScoreNoteEvent> notes, int page,
            byte[] preparedInk, byte[] originalInk, byte[] labels, int width, int height,
            List<PrintedSlurPageCapture.Frame<PrintedSlurOwners.Head>> frames) {
        if (originalInk == null || originalInk == preparedInk
                || originalInk.length != (long) width * height || labels == null) return slurs;
        var additions = new ArrayList<ScoreSlurPages.Span>();
        var recoveredStarts = new HashSet<Integer>();
        long remaining = 1_000_000L;
        for (var frame : frames) {
            var lane = frame.heads().stream().sorted(Comparator.comparingDouble(PrintedSlurOwners.Head::x)).toList();
            for (int i = 1; i < lane.size(); i++) {
                var a = lane.get(i - 1);
                var b = lane.get(i);
                var first = notes.get(a.owner());
                var last = notes.get(b.owner());
                if (recoveredStarts.contains(a.owner()) || a.grace() || b.grace() || a.staffCount() != 1 || b.staffCount() != 1
                        || a.soundingPitch() < 0 || b.soundingPitch() < 0 || a.soundingPitch() <= b.soundingPitch()
                        || first.measureIndex() != last.measureIndex() || last.tiedFromPrevious()
                        || first.stemDirection() != -1 || last.stemDirection() != 1
                        || first.beamCount() != 0 || last.beamCount() != 0
                        || first.unbeamedDurationBeats() != 2 || last.unbeamedDurationBeats() != 1
                        || first.augmentationDots() != 0 || last.augmentationDots() != 0
                        || first.staffStep() < 6 || first.staffStep() > 9
                        || last.staffStep() < 1 || last.staffStep() > 4) continue;
                float gap = frame.track().at((a.x() + b.x()) * .5f)[1];
                if (b.x() - a.x() < gap * 3 || b.x() - a.x() > gap * 5.75f
                        || b.y() - a.y() < gap * 1.4f || b.y() - a.y() > gap * 3.25f
                        || slurs.spans().stream().anyMatch(span -> span.start().pageIndex() == page
                                && span.start().noteIndex() == a.owner() && span.end().noteIndex() == b.owner()))
                    continue;
                int left = Math.max(frame.left(), Math.round(a.x() - gap * .45f));
                int right = Math.min(frame.right(), Math.round(b.x() + gap * .6f));
                int top = Math.max(frame.top(), Math.round(a.y() - gap * 2.8f));
                int bottom = Math.min(frame.bottom(), Math.round(b.y() - gap * 1.1f));
                if (left >= right || top >= bottom) continue;
                remaining -= (long) (right - left + 1) * (bottom - top + 1);
                if (remaining < 0) return slurs;
                remaining -= 7L * Math.round(49 * gap * gap);
                if (remaining < 0) return slurs;
                var samples = new ArrayList<float[]>();
                int stride = Math.max(1, (right - left) / 6);
                for (int x = left; x <= right; x += stride) {
                    var nominal = frame.track().at(x);
                    var rules = PrintedDirectionStaff.printedRules(
                            preparedInk, width, height, x, nominal[0], nominal[1]);
                    if (rules != null && Math.abs(rules[0] - nominal[0]) <= gap * .35f
                            && Math.abs(rules[1] - gap) <= gap * .095f)
                        samples.add(new float[] {x, rules[0], rules[1]});
                }
                if (samples.size() < 6) continue;
                var track = StaffPitchTrack.fromVerifiedSamples(samples);
                var heads = PrintedSlurOwners.headEvidence(lane, originalInk, width, height, track);
                var scan = PrintedSlurContours.findOuterRuleCrossing(
                        originalInk, labels, width, height, left, top, right, bottom, track, heads);
                if (scan.limitReached()) continue;
                ScoreSlurPages.Span confirmed = null;
                for (var bow : scan.bows()) {
                    if (!bow.above() || bow.asymmetric() || bow.rmsInGaps() > .065f || bow.bendInGaps() < .48f
                            || Math.abs(bow.start().x() - a.x()) > gap * .4f
                            || Math.abs(bow.end().x() - b.x()) > gap * .4f
                            || topRuleOffset(bow.start(), track) > -gap * .25f
                            || topRuleOffset(bow.end(), track) < gap * .25f
                            || !corroborateShortCrossing(bow, preparedInk, width, height, track))
                        continue;
                    var binding = PrintedSlurOwners.bind("printed-page-" + page + "-source-rail-" + a.owner(),
                            page, bow, lane, originalInk, width, height, track);
                    var span = binding.span().orElse(null);
                    if (span == null || span.start().noteIndex() != a.owner() || span.end().noteIndex() != b.owner())
                        continue;
                    if (confirmed != null) {
                        confirmed = null;
                        break;
                    }
                    confirmed = span;
                }
                if (confirmed != null) {
                    additions.add(confirmed);
                    recoveredStarts.add(a.owner());
                }
            }
        }
        if (additions.isEmpty()) return slurs;
        var spans = new ArrayList<>(slurs.spans());
        spans.addAll(additions);
        return ScoreSlurSource.capture(spans, slurs.candidates(),
                List.of(new ScoreSlurPages.Page(page, notes.size())));
    }

    private static float topRuleOffset(PrintedSlurContours.Point point, StaffPitchTrack track) {
        var rule = track.at(point.x());
        return point.y() - (rule[0] - 4 * rule[1]);
    }

    private static boolean corroborateShortCrossing(PrintedSlurContours.Bow bow,
            byte[] prepared, int width, int height, StaffPitchTrack track) {
        int[] count = new int[2], supported = new int[2];
        for (var point : bow.points()) {
            float offset = topRuleOffset(point, track);
            if (Math.abs(offset) < track.at(point.x())[1] * .16f) continue;
            int side = offset < 0 ? 0 : 1;
            count[side]++;
            int y = Math.round(point.y()), x = point.x();
            for (int yy = Math.max(0, y - 1); yy <= Math.min(height - 1, y + 1); yy++)
                if ((prepared[yy * width + x] & 255) <= 145) {
                    supported[side]++;
                    break;
                }
        }
        return count[0] >= 12 && count[1] >= 4
                && supported[0] >= count[0] * .88f && supported[1] >= count[1] * .88f;
    }

    /** Two distinct, intervening attacks in one proved lane distinguish an arc from a tie. */
    static ScoreSlurSource promoteEqualPitchPhrases(
            ScoreSlurSource source, List<ScoreNoteEvent> notes, int page,
            Map<Integer, ScoreNoteTiming.WrittenPlacement> written, Map<Integer, Integer> pitches,
            Set<PrintedSlurOwners.Tie> ties) {
        List<ScoreSlurPages.Span> promoted = null;
        Map<Integer, List<Integer>> measures = null;
        for (var span : source.candidates()) {
            if (span.start().pageIndex() != page || span.end().pageIndex() != page
                    || span.evidence().isEmpty()) continue;
            int a = span.start().noteIndex(), b = span.end().noteIndex();
            if (a >= notes.size() || b >= notes.size() || a == b
                    || ties.contains(new PrintedSlurOwners.Tie(a, b))) continue;
            int pitch = pitches.getOrDefault(a, -1);
            if (pitch < 0 || pitch != pitches.getOrDefault(b, -1)) continue;
            var first = notes.get(a);
            var last = notes.get(b);
            if (first.staffCount() != 1 || last.staffCount() != 1
                    || first.measureIndex() != last.measureIndex() || last.tiedFromPrevious()
                    || first.clefBottomDiatonic() != last.clefBottomDiatonic()
                    || first.staffStep() != last.staffStep()
                    || first.positionInMeasure() >= last.positionInMeasure()) continue;
            if (measures == null) {
                measures = new HashMap<>();
                for (int i = 0; i < notes.size(); i++)
                    measures.computeIfAbsent(notes.get(i).measureIndex(), ignored -> new ArrayList<>()).add(i);
                for (var indices : measures.values())
                    indices.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            }
            if (!provesSingleLanePhrase(
                    notes, measures.get(first.measureIndex()), written, pitches, a, b, pitch))
                continue;
            if (promoted == null) promoted = new ArrayList<>();
            promoted.add(span);
        }
        if (promoted == null) return source;
        var spans = new ArrayList<>(source.spans());
        spans.addAll(promoted);
        var candidates = new ArrayList<>(source.candidates());
        candidates.removeAll(promoted);
        return new ScoreSlurSource(spans, source.noteOrigins(), candidates);
    }

    /** A centered bow over two independently attacked chords can repeat their outer pitch. */
    static ScoreSlurSource promoteCenteredChordPhrases(ScoreSlurSource source,
            List<ScoreNoteEvent> notes, int page, Map<Integer, ScoreNoteTiming.WrittenPlacement> written,
            List<PrintedSlurOwners.Head> heads, List<PlayingTechniqueDetector.Staff> staffs,
            Set<PrintedSlurOwners.Tie> ties, byte[] gray, int width, int height) {
        if (source.candidates().isEmpty()) return source;
        var byOwner = new HashMap<Integer, PrintedSlurOwners.Head>();
        var byAttack = new HashMap<Long, List<PrintedSlurOwners.Head>>();
        for (var head : heads) {
            if (head.staffCount() != 1 || head.grace() || head.soundingPitch() < 0) continue;
            byOwner.put(head.owner(), head);
            byAttack.computeIfAbsent(head.attack(), key -> new ArrayList<>()).add(head);
        }
        var promoted = new ArrayList<ScoreSlurPages.Span>();
        for (var span : source.candidates()) {
            if (span.placement() != ScoreSlurSpan.Placement.ABOVE || span.start().pageIndex() != page
                    || span.end().pageIndex() != page || span.evidence().size() != 1) continue;
            var a = byOwner.get(span.start().noteIndex());
            var b = byOwner.get(span.end().noteIndex());
            if (a == null || b == null || a.soundingPitch() != b.soundingPitch()
                    || ties.contains(new PrintedSlurOwners.Tie(a.owner(), b.owner()))) continue;
            var first = notes.get(a.owner());
            var last = notes.get(b.owner());
            var from = written.get(a.owner());
            var to = written.get(b.owner());
            if (first.measureIndex() != last.measureIndex() || first.stemDirection() != -1
                    || last.stemDirection() != -1 || last.tiedFromPrevious() || from == null || to == null
                    || first.crossStaffBeam() || last.crossStaffBeam() || from.durationBeats() <= 0
                    || Math.abs(from.onsetBeats() + from.durationBeats() - to.onsetBeats()) > 1e-6)
                continue;
            var ink = span.evidence().get(0);
            for (var staff : staffs) {
                float gap = staff.gap(), run = b.x() - a.x();
                float leftDistance = a.y() - ink.startY() * height, rightDistance = b.y() - ink.endY() * height;
                if (staff.count() != 1 || a.y() < staff.top() - gap * 1.4f || a.y() > staff.bottom()
                        || run < gap * 3.3f || run > gap * 7.5f
                        || Math.abs(a.x() - ink.startX() * width) > gap * .28f
                        || Math.abs(b.x() - ink.endX() * width) > gap * .28f
                        || leftDistance < gap * .48f || rightDistance < gap * .48f
                        || leftDistance > gap * 1.45f || rightDistance > gap * 1.45f) continue;
                var lowerStart = chordCompanion(a, byAttack.get(a.attack()), notes, written,
                        gap, gray, width, height);
                var lowerEnd = chordCompanion(b, byAttack.get(b.attack()), notes, written,
                        gap, gray, width, height);
                if (lowerStart != null && lowerEnd != null && lowerStart.soundingPitch() != lowerEnd.soundingPitch())
                    promoted.add(span);
                break;
            }
        }
        if (promoted.isEmpty()) return source;
        var spans = new ArrayList<>(source.spans());
        var candidates = new ArrayList<>(source.candidates());
        spans.addAll(promoted);
        candidates.removeAll(promoted);
        return new ScoreSlurSource(spans, source.noteOrigins(), candidates);
    }

    private static PrintedSlurOwners.Head chordCompanion(PrintedSlurOwners.Head outer,
            List<PrintedSlurOwners.Head> attack, List<ScoreNoteEvent> notes,
            Map<Integer, ScoreNoteTiming.WrittenPlacement> written, float gap,
            byte[] gray, int width, int height) {
        var clock = written.get(outer.owner());
        if (attack.size() != 2) return null;
        var inner = attack.get(attack.get(0).owner() == outer.owner() ? 1 : 0);
        var note = notes.get(inner.owner());
        var innerClock = written.get(inner.owner());
        if (innerClock == null || innerClock.grace() || note.tiedFromPrevious() || note.crossStaffBeam()
                || note.stemDirection() != -1 || Math.abs(outer.x() - inner.x()) > gap * .18f
                || inner.y() - outer.y() < gap * .65f || inner.y() - outer.y() > gap * 3.5f
                || Math.abs(innerClock.durationBeats() - clock.durationBeats()) > 1e-6
                || !PrintedSlurOwners.sharedChordStem(gray, width, height, outer, inner, gap)) return null;
        return inner;
    }

    private static boolean provesSingleLanePhrase(
            List<ScoreNoteEvent> notes, List<Integer> lane,
            Map<Integer, ScoreNoteTiming.WrittenPlacement> written, Map<Integer, Integer> pitches,
            int a, int b, int pitch) {
        double previousEnd = Double.NEGATIVE_INFINITY;
        float previousX = Float.NEGATIVE_INFINITY;
        boolean within = false;
        int firstInterior = -1, secondInterior = -1;
        for (int i : lane) {
            var note = notes.get(i);
            var at = written.get(i);
            int sounding = pitches.getOrDefault(i, -1);
            if (at == null || at.grace() || sounding < 0 || note.crossStaffBeam()
                    || note.staffCount() != 1 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || !(at.durationBeats() > 0)
                    || at.onsetBeats() < previousEnd - 1e-6
                    || note.positionInMeasure() <= previousX) return false;
            if (within) {
                if (Math.abs(at.onsetBeats() - previousEnd) > 1e-6) return false;
                if (i == b) within = false;
                else if (sounding == pitch) return false;
                else if (firstInterior < 0) firstInterior = sounding;
                else if (sounding != firstInterior) secondInterior = sounding;
            } else if (i == a) within = true;
            else if (i == b) return false;
            previousEnd = at.onsetBeats() + at.durationBeats();
            previousX = note.positionInMeasure();
        }
        return !within && secondInterior >= 0;
    }

    private static ScorePageInterpretation withPageEdges(
            ScorePageInterpretation score, List<ScoreExpressiveEvent> edges, int page) {
        if (edges.isEmpty()) return score;
        var source = score.slurSource();
        if (source.noteOrigins().stream().allMatch(Optional::isEmpty)) {
            var origins = new ArrayList<Optional<ScoreSlurPages.Anchor>>();
            for (int i = 0; i < score.notes().size(); i++)
                origins.add(Optional.of(new ScoreSlurPages.Anchor(page, i)));
            score = score.withSlurSource(new ScoreSlurSource(source.spans(), origins, source.candidates()));
        }
        var events = new ArrayList<>(score.expressiveEvents());
        events.addAll(edges);
        return score.withExpressiveEvents(events);
    }
    private static ScorePageInterpretation recoverDynamicContact(
            ScorePageInterpretation score, ScoreSlurSource source, int page, byte[] gray,
            int width, int height, List<PrintedSlurPageCapture.Frame<PrintedSlurOwners.Head>> frames) {
        var dynamics = new ArrayList<>(score.dynamicChanges());
        var levels = new HashMap<ScoreTechniqueChange.Attack, Integer>();
        for (int i = 0; i < dynamics.size(); i++) {
            var d = dynamics.get(i);
            if (d.direction() == 0 && (d.decibels() == ScoreDynamicsDetector.level("mf")
                    || d.decibels() == ScoreDynamicsDetector.level("m"))
                    && !d.sharedStaffs())
                levels.merge(new ScoreTechniqueChange.Attack(d.measureIndex(),
                        Float.floatToIntBits(d.positionInMeasure()), d.staffIndex(), d.staffCount()),
                        i, (a, b) -> -1);
        }
        if (levels.isEmpty()) {
            return source.spans().isEmpty() && source.candidates().isEmpty()
                    ? score : score.withSlurSource(source);
        }
        var candidates = new ArrayList<>(source.candidates());
        for (var frame : frames) {
            var heads = frame.heads().stream()
                    .sorted(Comparator.comparingDouble(PrintedSlurOwners.Head::x)).toList();
            for (int i = 0; i + 2 < heads.size(); i++) {
                var a = heads.get(i);
                var b = heads.get(i + 1);
                var c = heads.get(i + 2);
                var first = score.notes().get(a.owner());
                Integer level = levels.get(ScoreTechniqueChange.attackOf(first));
                if (level == null || level < 0
                        || !eligibleDynamicHeads(score, a, b, c)) continue;
                var bow = dynamicRidge(gray, width, height, a, c, frame.track());
                if (bow == null || bow.above()) continue;
                var bound = PrintedSlurOwners.bind("printed-page-" + page + "-dynamic-arc-" + a.owner(),
                        page, bow, frame.heads(), gray, width, height, frame.track());
                if (bound.span().isEmpty()) continue;
                var span = bound.span().orElseThrow();
                if (span.start().noteIndex() != a.owner() || span.end().noteIndex() != c.owner()
                        || candidates.stream().anyMatch(old -> sameOwners(old, span))
                        || source.spans().stream().anyMatch(old -> sameOwners(old, span))) continue;
                candidates.add(span);
                var d = dynamics.get(level);
                if (d.decibels() == ScoreDynamicsDetector.level("m")
                        && joinedForte(gray, width, height, bow, frame.track()))
                    dynamics.set(level, new ScoreDynamicChange(d.measureIndex(), d.positionInMeasure(),
                            d.staffIndex(), d.staffCount(), d.endMeasureIndex(), d.endPosition(),
                            ScoreDynamicsDetector.level("mf"), 0, d.sharedStaffs(),
                            d.fixedTarget(), d.sharedTiming()));
            }
        }
        var slurs = new ScoreSlurSource(source.spans(), source.noteOrigins(), candidates);
        if (dynamics.equals(score.dynamicChanges()))
            return slurs.spans().isEmpty() && slurs.candidates().isEmpty()
                    ? score : score.withSlurSource(slurs);
        return new ScorePageInterpretation(score.measures(), score.notes(), score.firstMeasureNumber(),
                score.keyChanges(), score.tempoChanges(), score.meterChanges(), score.rests(),
                score.techniqueChanges(), dynamics, score.playbackDirections(), score.expressiveEvents(),
                slurs, score.openingPickup(), score.tremoloSource(), score.multiRestGroups(),
                score.beamSource(), score.clockContextSource());
    }

    /** The underside of an owned bow must retain a crossed shaft and a separate returning foot. */
    private static boolean joinedForte(
            byte[] gray, int width, int height, PrintedSlurContours.Bow bow, StaffPitchTrack track) {
        float gap = track.at(bow.start().x())[1];
        int deepest = 0, shaft = -1, top = -1;
        for (var point : bow.points()) {
            int x = point.x(), y = Math.round(point.y()), end = y;
            while (end < height && end - y < 2 * gap && (gray[end * width + x] & 255) < 140)
                end++;
            if (end - y > deepest) {
                deepest = end - y;
                shaft = x;
                top = y;
            }
        }
        if (deepest < gap * 1.35f || shaft - 2 * gap < 1 || shaft + gap >= width - 1) return false;
        int left = shaft - Math.round(gap * 1.25f), right = shaft + Math.round(gap * .85f);
        int y0 = top + Math.round(gap * .34f);
        int[] lows = new int[Math.round(gap * 2.6f)], highs = lows.clone();
        if (y0 + lows.length >= height) return false;
        int n = 0;
        for (int y = y0; n < lows.length; y++) {
            int row = y * width, x = shaft;
            while (x >= left && (gray[row + x] & 255) >= 140) x--;
            if (x < left || shaft - x > 2) break;
            int lo = x, hi = x;
            while (lo > left && (gray[row + lo - 1] & 255) < 140) lo--;
            while (hi < right && (gray[row + hi + 1] & 255) < 140) hi++;
            if (lo == left || hi == right) return false;
            lows[n] = lo;
            highs[n++] = hi;
            shaft = (lo + hi + 1) / 2;
        }
        if (n < gap * 1.8f || n > gap * 2.35f) return false;
        int mid = n / 2, stem = highs[mid] - lows[mid] + 1;
        if (stem < gap * .3f || stem > gap * .7f
                || highs[mid] - highs[n - 3] < gap * .35f) return false;
        int crossbars = 0, returnRows = 0;
        for (int i = 0; i < n; i++) {
            int w = highs[i] - lows[i] + 1;
            if (i >= gap * .15f && i < gap * .5f && w >= stem * 1.6f
                    && highs[i] >= highs[i + 4] + 1 && lows[i] <= lows[i + 4] - 1)
                crossbars++;
            if (i >= n * .68f && i < n - 3) {
                int row = (y0 + i) * width, x = lows[i] - 1;
                while (x > lows[i] - gap * .65f && (gray[row + x] & 255) >= 140) x--;
                if (x > lows[i] - gap * .65f && x <= lows[i] - 2
                        && (gray[row + x - 2] & 255) < 140) returnRows++;
            }
        }
        return crossbars >= 2 && returnRows >= 3
                && lows[n - 3] < lows[n - 7] - gap * .25f;
    }

    private static boolean sameOwners(ScoreSlurPages.Span a, ScoreSlurPages.Span b) {
        return a.start().equals(b.start()) && a.end().equals(b.end())
                && a.placement() == b.placement();
    }

    private static boolean eligibleDynamicHeads(
            ScorePageInterpretation score, PrintedSlurOwners.Head a, PrintedSlurOwners.Head b,
            PrintedSlurOwners.Head c) {
        var first = score.notes().get(a.owner());
        if (!(a.y() > b.y() && b.y() > c.y()) || !(a.x() < b.x() && b.x() < c.x())) return false;
        for (var h : List.of(a, b, c)) {
            var n = score.notes().get(h.owner());
            if (h.grace() || h.staffIndex() != a.staffIndex() || h.staffCount() != a.staffCount()
                    || n.measureIndex() != first.measureIndex() || n.stemDirection() != 1
                    || n.beamCount() != 1 || n.crossStaffBeam()) return false;
        }
        return true;
    }

    /** Keep a thin upper edge where one bounded letter branch joins its underside. */
    private static PrintedSlurContours.Bow dynamicRidge(
            byte[] gray, int width, int height, PrintedSlurOwners.Head a, PrintedSlurOwners.Head c,
            StaffPitchTrack track) {
        float gap = track.at((a.x() + c.x()) * .5f)[1];
        float span = c.x() - a.x();
        if (gap < 8 || gap > 32 || span < gap * 2.5f || span > gap * 5
                || a.y() - c.y() < gap * .65f || a.y() - c.y() > gap * 1.5f) return null;
        int left = Math.round(a.x() + gap * .35f), right = Math.round(c.x() - gap * .35f);
        if (left < 1 || right >= width - 1) return null;
        var columns = new ArrayList<PrintedSlurContours.ForeignRun>();
        int thick = 0, deep = 0, shaded = 0, previous = -1;
        for (int x = left; x <= right; x++) {
            float headLine = a.y() + (c.y() - a.y()) * (x - a.x()) / span;
            int floor = Math.round(headLine + gap * .68f);
            int limit = Math.round(headLine + gap * 1.6f);
            if (floor < 1 || limit + gap * 2 >= height) return null;
            int y = floor;
            while (y < limit && (gray[y * width + x] & 255) >= 140) y++;
            if (y == limit || previous >= 0 && Math.abs(y - previous) > 2) return null;
            previous = y;
            int tail = y;
            while (tail < y + gap * 2 && (gray[tail * width + x] & 255) < 140) tail++;
            if (tail - y > gap * .38f) {
                if (x <= left + gap * .5f || x >= right - gap * .5f) return null;
                thick++;
                if (tail - y >= gap) deep++;
            }
            int paper = gray[(y - 1) * width + x] & 255;
            if (paper >= 145 && paper <= 229) shaded++;
            columns.add(new PrintedSlurContours.ForeignRun(
                    x, List.of(new PrintedSlurContours.RawBand(y, y))));
        }
        if (deep < 2 || thick > columns.size() * .3f || shaded < columns.size() * .6f) return null;
        return PrintedSlurContours.fitPixelCells(columns, track);
    }

    private static Set<PrintedSlurOwners.Tie> retainedTies(
            List<ScoreNoteEvent> notes,
            Map<Integer, ScoreNoteTiming.WrittenPlacement> written,
            List<PrintedSlurOwners.Head> heads) {
        // Index exact ordinary endings once; a long page must not compare every pair.
        // A collision preserves ambiguity rather than choosing a voice or note owner.
        var endings = new HashMap<TieEnd, Integer>();
        for (var head : heads) {
            var placement = written.get(head.owner());
            if (head.soundingPitch() < 0 || placement.grace()) continue;
            long duration = Math.round(placement.durationBeats() * 10080);
            if (duration <= 0 || head.attack() > Long.MAX_VALUE - duration) continue;
            var key =
                    new TieEnd(
                            head.staffIndex(),
                            head.staffCount(),
                            head.soundingPitch(),
                            head.attack() + duration);
            endings.merge(key, head.owner(), (a, b) -> -1);
        }
        var ties = new HashSet<PrintedSlurOwners.Tie>();
        for (var current : heads) {
            if (!notes.get(current.owner()).tiedFromPrevious()
                    || current.soundingPitch() < 0
                    || written.get(current.owner()).grace()) continue;
            int prior =
                    endings.getOrDefault(
                            new TieEnd(
                                    current.staffIndex(),
                                    current.staffCount(),
                                    current.soundingPitch(),
                                    current.attack()),
                            -1);
            if (prior >= 0 && prior != current.owner())
                ties.add(new PrintedSlurOwners.Tie(prior, current.owner()));
        }
        return Set.copyOf(ties);
    }
}
