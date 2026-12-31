// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Shared rhythmic clock for synthesized playback and its on-page note highlight. */
public final class ScoreNoteTiming {
    private static final ThreadLocal<TimingSession> SESSION = new ThreadLocal<>();

    private record TimingKey(ScoreNoteEvent note, double beats, double onset, boolean candidate) {}

    private record StaffKey(int staffIndex, int staffCount) {}

    private record MeasureKey(int measureIndex, int staffCount) {}

    private record MeasureStaffKey(int measureIndex, int staffIndex, int staffCount) {}

    record SystemProfile(float shift, java.util.Set<Integer> openingMeasures) {}

    private static final class ScoreIndex {
        final java.util.Map<MeasureKey, List<ScoreNoteEvent>> measures = new java.util.HashMap<>();
        final java.util.Map<MeasureStaffKey, List<ScoreNoteEvent>> voices =
                new java.util.HashMap<>();
        final java.util.Map<StaffKey, List<ScoreNoteEvent>> staves = new java.util.HashMap<>();

        ScoreIndex(List<ScoreNoteEvent> notes) {
            for (ScoreNoteEvent note : notes)
                if (note != null) {
                    measures.computeIfAbsent(
                                    new MeasureKey(note.measureIndex(), note.staffCount()),
                                    ignored -> new ArrayList<>())
                            .add(note);
                    voices.computeIfAbsent(
                                    new MeasureStaffKey(
                                            note.measureIndex(),
                                            note.staffIndex(),
                                            note.staffCount()),
                                    ignored -> new ArrayList<>())
                            .add(note);
                    if (Float.isFinite(note.positionInMeasure()))
                        staves.computeIfAbsent(
                                        new StaffKey(note.staffIndex(), note.staffCount()),
                                        ignored -> new ArrayList<>())
                                .add(note);
                }
            Comparator<ScoreNoteEvent> order =
                    Comparator.comparingInt(ScoreNoteEvent::measureIndex)
                            .thenComparingDouble(ScoreNoteEvent::positionInMeasure)
                            .thenComparingInt(ScoreNoteEvent::staffStep);
            voices.values().forEach(value -> value.sort(order));
            staves.values().forEach(value -> value.sort(order));
        }
    }

    record OpeningBassClock(java.util.Map<ScoreNoteEvent, Double> beats, double length) {}

    record OpeningDupleClock(java.util.Map<ScoreNoteEvent, Double> beats, double pickup) {}

    /** The first two literal bass quarter columns pin the tied upper quarter to beat zero. */
    static ScoreNoteEvent openingTiedQuarter(ScorePageInterpretation score) {
        if (score.firstMeasureNumber() > 1 || score.openingPickup()) return null;
        var rests = score.rests().stream().filter(rest -> rest.measureIndex() == 0).toList();
        if (rests.size() != 1) return null;
        var rest = rests.get(0);
        if (rest.staffIndex() != 1 || rest.staffCount() != 2 || rest.isFullMeasure() || rest.durationBeats() != .5)
            return null;
        var order = Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure);
        var upper = score.notes().stream().filter(note -> note.measureIndex() == 0
                        && note.staffIndex() == 0 && !ScoreNoteTiming.grace(note)).sorted(order).limit(2).toList();
        if (upper.size() != 2) return null;
        var quarter = upper.get(0);
        var next = upper.get(1);
        if (!quarterColumn(quarter) || quarter.tiedFromPrevious()
                || quarter.followingRestBeats() != 0 || !next.tiedFromPrevious() || next.beamCount() != 4
                || next.kind() != ScoreNoteEvent.Kind.PITCHED || next.staffCount() != 2 || next.crossStaffBeam()
                || next.diatonicPitchIdentity() != quarter.diatonicPitchIdentity()
                || next.positionInMeasure() <= quarter.positionInMeasure()
                || next.positionInMeasure() >= rest.positionInMeasure()) return null;
        var bass = score.notes().stream().filter(note -> note.measureIndex() == 0 && note.staffIndex() == 1
                        && !ScoreNoteTiming.grace(note) && note.positionInMeasure() < rest.positionInMeasure()).toList();
        int atOpening = 0, atContinuation = 0;
        for (var note : bass) {
            if (!quarterColumn(note)) return null;
            if (Math.abs(note.positionInMeasure() - quarter.positionInMeasure()) <= .007
                    && note.followingRestBeats() == 0) atOpening++;
            else if (Math.abs(note.positionInMeasure() - next.positionInMeasure()) <= .007
                    && note.followingRestBeats() == .5) atContinuation++;
            else return null;
        }
        return atOpening >= 2 && atContinuation >= 2 ? quarter : null;
    }

    private static boolean quarterColumn(ScoreNoteEvent note) {
        return note.staffCount() == 2 && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL && !note.crossStaffBeam()
                && note.beamCount() == 0 && note.unbeamedDurationBeats() == 1
                && note.augmentationDots() == 0 && note.tupletDivisor() == 1 && note.leadingRestBeats() == 0;
    }

    /** The printed value and the proportion of its independently bounded span stay distinct. */
    record BoundedBeamPulse(double onset, double duration, int beamCount, int actual, int normal) {}

    // In an extended flourish the last repeated pitch can slow by one
    // subdivision even when two rails stop together. Require a steady lead-in,
    // a modest widening and the same pitch through the next anchored attack.
    private static boolean repeatedLanding(List<ScoreNoteEvent> run, int split, ScoreNoteEvent end) {
        if (split < 32 || run.size() - split < 2 || 2 * run.size() - split > 64) return false;
        var landing = run.get(split - 1);
        float step = (landing.positionInMeasure() - run.get(split - 7).positionInMeasure()) / 6;
        for (int i = split - 6; i < split; i++) {
            float dx = run.get(i).positionInMeasure() - run.get(i - 1).positionInMeasure();
            if (dx < .7f * step || dx > 1.3f * step) return false;
        }
        for (int i = split; i <= run.size(); i++) {
            var note = i == run.size() ? end : run.get(i);
            float dx = note.positionInMeasure() - run.get(i - 1).positionInMeasure();
            if (note.diatonicPitchIdentity() != landing.diatonicPitchIdentity()
                    || dx < 1.1f * step || dx > 1.9f * step) return false;
        }
        return true;
    }

    static java.util.Map<ScoreNoteEvent, BoundedBeamPulse> openingBeamPulse(
            ScorePageInterpretation score, ScoreNoteEvent quarter, java.util.Map<ScoreNoteEvent, Double> terminal) {
        if (quarter == null) return java.util.Map.of();
        var end = terminal.entrySet().stream()
                .filter(entry -> entry.getKey().measureIndex() == 0 && entry.getValue() == 2)
                .map(java.util.Map.Entry::getKey).findFirst().orElse(null);
        if (end == null) return java.util.Map.of();

        var run = score.notes().stream().filter(note -> note.measureIndex() == 0
                        && note.staffIndex() == 0 && note.positionInMeasure() > quarter.positionInMeasure()
                        && note.positionInMeasure() < end.positionInMeasure())
                .sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).toList();
        if (run.size() < 16) return java.util.Map.of();
        int total = 0, fourRails = 0;
        boolean taper = false;
        float prior = quarter.positionInMeasure();
        for (var note : run) {
            int beams = note.beamCount();
            float step = note.positionInMeasure() - prior;
            if (note.staffCount() != 2 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || grace(note)
                    || note.tupletDivisor() != 1 || note.augmentationDots() != 0
                    || note.crossStaffBeam() || note.stemDirection() > 0
                    || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0
                    || NoteOrnament.tremoloBeams(note.articulations()) != 0
                    || step < .005f || step > .075f
                    || !(beams == 2 || beams == 4 && !taper)) return java.util.Map.of();
            if (beams == 4) fourRails++;
            else taper = true;
            prior = note.positionInMeasure();
            total += 1 << (4 - beams);
        }
        if (!taper || fourRails < 16 || run.size() - fourRails > 4
                || end.positionInMeasure() - prior > .056f) return java.util.Map.of();

        // Only the relative values inside this independently bounded beat change.
        // Keep the observed rails and express their durations as exact ratios.
        boolean doubled = repeatedLanding(run, fourRails, end);
        if (doubled) total = fourRails + 2 * (run.size() - fourRails);
        if (10080 % total != 0 && !doubled) return java.util.Map.of();
        var clock = new java.util.IdentityHashMap<ScoreNoteEvent, BoundedBeamPulse>();
        int elapsed = 0;
        for (var note : run) {
            int weight = note.beamCount() == 4 ? 1 : doubled ? 2 : 4;
            int units = weight << note.beamCount();
            int divisor = Integer.lowestOneBit(total | units);
            clock.put(note, new BoundedBeamPulse(1 + elapsed / (double) total,
                    weight / (double) total, note.beamCount(), total / divisor, units / divisor));
            elapsed += weight;
        }
        return clock;
    }

    private static GrandStaffPulseClock.Placement grandStaffPulsePlacement(ScoreNoteEvent note, float beats) {
        var session = SESSION.get();
        if (session == null || note == null || session.grandStaffPulse.isEmpty()
                || session.tremoloAdvances.containsKey(note)) return null;
        var placement = session.grandStaffPulse.get(note);
        return placement != null && placement.span() == beats ? placement : null;
    }

    static GrandStaffPulseClock.Placement confirmedCompoundPeer(ScoreNoteEvent note, double span) {
        if (span != 3 || note.staffCount() < 3) return null;
        var pulse = grandStaffPulsePlacement(note, (float) span);
        return pulse != null && pulse.confirmsPeerOnset() ? pulse : null;
    }

    private static AlternatingRestLedTriplets.RestPulse restPulse(ScoreNoteEvent note, float beats) {
        var session = SESSION.get();
        if (session == null || note == null || session.restPulses.isEmpty()) return null;
        var pulse = session.restPulses.get(note);
        return pulse != null && pulse.accepts(beats) && !session.tremoloAdvances.containsKey(note) ? pulse : null;
    }

    private static ShortSixteenthMeasure.OpposedPulse opposedPulse(ScoreNoteEvent note, float beats) {
        var session = SESSION.get();
        return session == null || note == null || beats != 2 && beats != 4
                || session.tremoloAdvances.containsKey(note) ? null : session.opposedPulses.get(note);
    }

    static BoundedBeamPulse boundedBeamPulse(ScoreNoteEvent note, float meter) {
        var session = SESSION.get();
        return session == null || note == null || meter != 4 || session.tremoloAdvances.containsKey(note)
                ? null : session.boundedBeamPulses.get(note);
    }

    /** Bounded, thread-confined reuse while the caller resolves an unchanged score snapshot. */
    public static final class TimingSession implements AutoCloseable {
        private ScorePageInterpretation meteredScore;
        private List<ScoreNoteEvent> bracedSource;
        private java.util.Map<ScoreNoteEvent, ClosingAttack.BracedOnset> bracedOnsets = java.util.Map.of();

        /** Bind the closing clock of an already authenticated mixed roster. */
        void bindBracedTieClock(List<ScoreNoteEvent> notes,
                java.util.function.IntToDoubleFunction spans,
                java.util.function.BiPredicate<ScoreNoteEvent, ScoreNoteEvent> ownership) {
            bracedOnsets = ClosingAttack.bracedOnsets(notes, spans, ownership);
            bracedSource = notes;
        }
        private final java.util.IdentityHashMap<List<ScoreNoteEvent>, ScoreWrittenAttackClock.RapidRail>
                rapidRails = new java.util.IdentityHashMap<>();
        private final TimingSession previous = SESSION.get();
        private final java.util.IdentityHashMap<
                        List<ScoreNoteEvent>, java.util.Map<TimingKey, Double>>
                values = new java.util.IdentityHashMap<>();
        private final java.util.IdentityHashMap<
                        List<ScoreNoteEvent>, java.util.Map<StaffKey, Float>>
                leadingInsets = new java.util.IdentityHashMap<>();
        private final java.util.IdentityHashMap<List<ScoreNoteEvent>, List<ScoreNoteEvent>>
                metricalNotes = new java.util.IdentityHashMap<>();
        private final java.util.IdentityHashMap<List<ScoreNoteEvent>, ScoreIndex> indexes =
                new java.util.IdentityHashMap<>();
        private final java.util.IdentityHashMap<List<ScoreNoteEvent>, List<RhythmGroup>>
                rhythmGroups = new java.util.IdentityHashMap<>();
        private final java.util.IdentityHashMap<
                        List<ScoreNoteEvent>, java.util.IdentityHashMap<ScoreNoteEvent, Boolean>>
                independentDurations = new java.util.IdentityHashMap<>();
        private final java.util.IdentityHashMap<
                        List<ScoreNoteEvent>, java.util.Map<StaffKey, SystemProfile>>
                systemProfiles = new java.util.IdentityHashMap<>();
        private final java.util.IdentityHashMap<List<ScoreNoteEvent>,
                        java.util.Map<ScoreNoteEvent, OpposedSixteenthVoice.Placement>> opposedSixteenths =
                new java.util.IdentityHashMap<>();
        private final java.util.IdentityHashMap<List<ScoreNoteEvent>,
                java.util.Map<ScoreNoteEvent, OpposedSixteenthVoice.Placement>> restLedSixteenths =
                new java.util.IdentityHashMap<>();
        private int leadingInsetCalculations;
        private int metricalListCalculations;
        private int scoreIndexCalculations;
        private int rhythmGroupCalculations;
        private int independentDurationCalculations;
        private int independentDurationCount;
        private int size;
        private boolean closed;

        private final java.util.IdentityHashMap<ScoreNoteEvent, Double> tremoloAdvances;
        private final java.util.Map<ScoreNoteEvent, JoinedTremoloStrokes.Pulse> joinedPulses;
        private final java.util.Map<ScoreNoteEvent, ScoreNoteEvent> tremoloPredecessors;
        private OpeningDupleClock openingDuple;
        private java.util.Map<ScoreNoteEvent, Double> opposedThirtySecondOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> nonupletOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, ScoreNoteEvent> printedChordColumns = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, ScoreNoteEvent> attackChordColumns = java.util.Map.of();
        private final java.util.IdentityHashMap<List<ScoreNoteEvent>, List<RhythmGroup>> attackGroups =
                new java.util.IdentityHashMap<>();
        private java.util.Map<ScoreNoteEvent, Double> railChordOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> repeatedTripleRailOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> opposedDottedEighthOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> opposedOpeningChordOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> restLedMixedBeamOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> restLedEighthChordOnsets = java.util.Map.of();
        private DottedOpeningLedgerRun.Clock dottedLedgerClock = DottedOpeningLedgerRun.Clock.empty();
        private OpeningBassClock openingBass;
        private java.util.Set<ScoreNoteEvent> opposedPrintedDurations = java.util.Set.of();
        private java.util.Set<ScoreNoteEvent> restWitnessedBeamDurations = java.util.Set.of();
        private java.util.Map<ScoreNoteEvent, Double> commonTimeOpeningOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, BoundedBeamPulse> boundedBeamPulses = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, DottedPianoClock.Slot> dottedPickups = java.util.Map.of();
        private ScoreNoteEvent anchoredOpeningQuarter;
        private java.util.Map<ScoreNoteEvent, Double> terminalQuintupletOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> counterStaffOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> terminalTuplets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, ShortSixteenthMeasure.OpposedPulse> opposedPulses = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> shortSixteenthOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> openingDyadQuartetOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> restClosedTripletOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> grandStaffPulse = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> eighthRelayOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> restLedEighthBassOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> mixedDupleOnsets = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, AlternatingRestLedTriplets.RestPulse> restPulses = java.util.Map.of();
        private java.util.Map<ScoreNoteEvent, Double> alternatingTripletOnsets = java.util.Map.of();

        double provedOpeningDuplePickup() {
            return openingDuple == null ? Double.NaN : openingDuple.pickup();
        }

        private TimingSession() {
            openingDuple = previous == null ? null : previous.openingDuple;
            openingBass = previous == null ? null : previous.openingBass;
            if (previous != null) opposedPrintedDurations = previous.opposedPrintedDurations;
            if (previous != null) restWitnessedBeamDurations = previous.restWitnessedBeamDurations;
            if (previous != null) {
                commonTimeOpeningOnsets = previous.commonTimeOpeningOnsets;
                opposedThirtySecondOnsets = previous.opposedThirtySecondOnsets;
                nonupletOnsets = previous.nonupletOnsets;
                railChordOnsets = previous.railChordOnsets;
                printedChordColumns = previous.printedChordColumns;
                attackChordColumns = previous.attackChordColumns;
                repeatedTripleRailOnsets = previous.repeatedTripleRailOnsets;
                opposedDottedEighthOnsets = previous.opposedDottedEighthOnsets;
                opposedOpeningChordOnsets = previous.opposedOpeningChordOnsets;
                restLedMixedBeamOnsets = previous.restLedMixedBeamOnsets;
                restLedEighthChordOnsets = previous.restLedEighthChordOnsets;
                grandStaffPulse = previous.grandStaffPulse;
                dottedLedgerClock = previous.dottedLedgerClock;
                boundedBeamPulses = previous.boundedBeamPulses;
                dottedPickups = previous.dottedPickups;
                anchoredOpeningQuarter = previous.anchoredOpeningQuarter;
                terminalQuintupletOnsets = previous.terminalQuintupletOnsets;
                counterStaffOnsets = previous.counterStaffOnsets;
                terminalTuplets = previous.terminalTuplets;
                opposedPulses = previous.opposedPulses;
                shortSixteenthOnsets = previous.shortSixteenthOnsets;
                openingDyadQuartetOnsets = previous.openingDyadQuartetOnsets;
                restPulses = previous.restPulses;
                alternatingTripletOnsets = previous.alternatingTripletOnsets;
                restClosedTripletOnsets = previous.restClosedTripletOnsets;
            }
            tremoloAdvances =
                    previous == null ? new java.util.IdentityHashMap<>() : previous.tremoloAdvances;
            tremoloPredecessors = previous == null ? java.util.Map.of() : previous.tremoloPredecessors;
            joinedPulses = previous == null ? java.util.Map.of() : previous.joinedPulses;
            SESSION.set(this);
        }

        private TimingSession(List<ScoreNoteEvent> notes, ScoreTremoloSource source) {
            tremoloAdvances = ScoreTremoloTiming.advances(notes, source);
            var predecessors = new java.util.IdentityHashMap<ScoreNoteEvent, ScoreNoteEvent>();
            if (!tremoloAdvances.isEmpty()) {
                for (var pair : source.performanceResolution().resolved()) {
                    var first = notes.get(pair.first().get(0));
                    for (int index : pair.second()) predecessors.put(notes.get(index), first);
                }
            }
            tremoloPredecessors = predecessors;
            joinedPulses = JoinedTremoloStrokes.pulses(notes, source, tremoloAdvances);
            SESSION.set(this);
        }

        private TimingSession(ScorePageInterpretation score) {
            this(score.notes(), score.tremoloSource());
            printedChordColumns = printedChordColumns(score);
            attackChordColumns = attackChordColumns(score, printedChordColumns);
            opposedPrintedDurations = opposedPrintedDurations(score);
            restWitnessedBeamDurations = restWitnessedBeamDurations(score);
            openingDuple = ScoreWrittenVoiceClocks.openingDupleClock(score);
            openingBass = openingDuple == null && tremoloAdvances.isEmpty()
                    ? ScoreWrittenVoiceClocks.openingBassClock(score) : null;
            commonTimeOpeningOnsets = ScoreWrittenVoiceClocks.openingCommonTimeClock(score);
            opposedThirtySecondOnsets = OpposedThirtySecondClock.onsets(score);
            nonupletOnsets = PrintedNonuplets.onsets(score);
            railChordOnsets = new java.util.IdentityHashMap<>();
            repeatedTripleRailOnsets = RepeatedTripleRailBass.onsets(score, railChordOnsets);
            opposedDottedEighthOnsets = OpposedDottedEighthVoices.onsets(score, repeatedTripleRailOnsets);
            opposedOpeningChordOnsets = OpposedOpeningChordVoices.onsets(score);
            restLedMixedBeamOnsets = RestLedMixedBeamRun.onsets(score);
            restLedEighthChordOnsets = RestLedEighthChords.onsets(score);
            dottedLedgerClock = DottedOpeningLedgerRun.clock(score, repeatedTripleRailOnsets);
            terminalQuintupletOnsets = TerminalQuintuplet.clock(score);
            dottedPickups = DottedPianoClock.clock(score);
            anchoredOpeningQuarter = openingTiedQuarter(score);
            boundedBeamPulses = openingBeamPulse(score, anchoredOpeningQuarter, terminalQuintupletOnsets);
            counterStaffOnsets = RepeatedBeamedTriplets.counterStaffOnsets(score);
            terminalTuplets = RepeatedBeamedTriplets.terminalTuplets(score);
            opposedPulses = ShortSixteenthMeasure.opposedPulses(score);
            shortSixteenthOnsets = ShortSixteenthMeasure.onsets(score);
            openingDyadQuartetOnsets = OpeningDyadQuartets.onsets(score);
            grandStaffPulse = GrandStaffPulseClock.resolve(score);
            eighthRelayOnsets = WrittenThreeBeatSpans.eighthRelayOnsets(score);
            restClosedTripletOnsets = WrittenThreeBeatSpans.restClosedTripletOnsets(score);
            var pairedWritten = PairedWrittenTriplets.onsets(score);
            if (!pairedWritten.isEmpty()) {
                var combined = new java.util.IdentityHashMap<>(restClosedTripletOnsets);
                combined.putAll(pairedWritten);
                restClosedTripletOnsets = combined;
            }
            restLedEighthBassOnsets = WrittenThreeBeatSpans.restLedEighthBassOnsets(score);
            mixedDupleOnsets = ShortSixteenthMeasure.mixedDupleOnsets(score);
            restPulses = AlternatingRestLedTriplets.restPulses(score);
            alternatingTripletOnsets = AlternatingRestLedTriplets.onsets(score);
            meteredScore = score;
        }

        private Double get(List<ScoreNoteEvent> notes, TimingKey key) {
            var map = values.get(notes);
            return map == null ? null : map.get(key);
        }

        private double put(List<ScoreNoteEvent> notes, TimingKey key, double value) {
            if (size >= 8192) {
                values.clear();
                size = 0;
            }
            var map = values.computeIfAbsent(notes, ignored -> new java.util.HashMap<>());
            if (map.put(key, value) == null) size++;
            return value;
        }

        private Float leadingInset(List<ScoreNoteEvent> notes, StaffKey key) {
            var map = leadingInsets.get(notes);
            return map == null ? null : map.get(key);
        }

        private float putLeadingInset(List<ScoreNoteEvent> notes, StaffKey key, float value) {
            leadingInsets
                    .computeIfAbsent(notes, ignored -> new java.util.HashMap<>())
                    .put(key, value);
            return value;
        }

        int leadingInsetCalculationCount() {
            return leadingInsetCalculations;
        }

        private ScoreIndex index(List<ScoreNoteEvent> notes) {
            ScoreIndex found = indexes.get(notes);
            if (found != null) return found;
            scoreIndexCalculations++;
            ScoreIndex result = new ScoreIndex(notes);
            indexes.put(notes, result);
            return result;
        }

        private List<ScoreNoteEvent> metrical(List<ScoreNoteEvent> notes) {
            List<ScoreNoteEvent> found = metricalNotes.get(notes);
            if (found != null) return found;
            metricalListCalculations++;
            boolean hasGrace = false;
            for (ScoreNoteEvent note : notes)
                if (grace(note)) {
                    hasGrace = true;
                    break;
                }
            if (!hasGrace) {
                metricalNotes.put(notes, notes);
                return notes;
            }
            List<ScoreNoteEvent> result = new ArrayList<>(notes.size());
            for (ScoreNoteEvent note : notes) if (metricalNote(note)) result.add(note);
            metricalNotes.put(notes, result);
            metricalNotes.put(result, result);
            return result;
        }

        int metricalListCalculationCount() {
            return metricalListCalculations;
        }

        int scoreIndexCalculationCount() {
            return scoreIndexCalculations;
        }

        private List<RhythmGroup> groups(List<ScoreNoteEvent> voice) {
            List<RhythmGroup> found = rhythmGroups.get(voice);
            if (found != null) return found;
            rhythmGroupCalculations++;
            List<RhythmGroup> result = ScoreWrittenAttackClock.buildRhythmGroups(voice, printedChordColumns);
            if (rhythmGroups.size() >= 8192) rhythmGroups.clear();
            rhythmGroups.put(voice, result);
            return result;
        }

        int rhythmGroupCalculationCount() {
            return rhythmGroupCalculations;
        }

        private boolean independentDuration(ScoreNoteEvent note, List<ScoreNoteEvent> notes) {
            var map = independentDurations.get(notes);
            Boolean found = map == null ? null : map.get(note);
            if (found != null) return found;
            independentDurationCalculations++;
            boolean result = ScoreWrittenVoiceClocks.uncachedIndependentDuration(note, measureVoice(note, notes));
            if (independentDurationCount >= 8192) {
                independentDurations.clear();
                independentDurationCount = 0;
            }
            independentDurations
                    .computeIfAbsent(notes, ignored -> new java.util.IdentityHashMap<>())
                    .put(note, result);
            independentDurationCount++;
            return result;
        }

        int independentDurationCalculationCount() {
            return independentDurationCalculations;
        }

        @Override
        public void close() {
            if (closed) return;
            if (SESSION.get() != this)
                throw new IllegalStateException("Timing sessions must close in nesting order");
            closed = true;
            values.clear();
            leadingInsets.clear();
            metricalNotes.clear();
            indexes.clear();
            rapidRails.clear();
            rhythmGroups.clear();
            independentDurations.clear();
            systemProfiles.clear();
            if (previous == null) SESSION.remove();
            else SESSION.set(previous);
        }
    }

    public static TimingSession beginTimingSession() {
        return new TimingSession();
    }

    /** Bind proved pair ownership to this snapshot without changing printed note metadata. */
    public static TimingSession beginTimingSession(ScorePageInterpretation score) {
        return new TimingSession(java.util.Objects.requireNonNull(score));
    }

    public static TimingSession beginTimingSession(
            List<ScoreNoteEvent> notes, ScoreTremoloSource source) {
        if (source.noteOrigins().size() != notes.size())
            throw new IllegalArgumentException("Timing source ownership mismatch");
        return new TimingSession(notes, source);
    }

    static double advanceDurationBeats(ScoreNoteEvent note) {
        var session = SESSION.get();
        Double advance = session == null ? null : session.tremoloAdvances.get(note);
        return advance == null ? writtenDurationBeats(note) : advance;
    }

    static final float SAME_ONSET_POSITION = .018f;
    static final float CROSS_STAFF_ONSET_POSITION = .022f;
    static final float MAX_ORDINARY_MEASURE_INSET = .14f;
    static final float LEARNED_INSET_TOLERANCE = .045f;
    static final float MAX_LEARNABLE_MEASURE_INSET = .22f;

    static final class RhythmGroup {
        final float position;
        final List<ScoreNoteEvent> notes = new ArrayList<>();

        RhythmGroup(float position) {
            this.position = position;
        }

        private List<ScoreNoteEvent> attackNotes;
        // Group membership is fixed during timing queries. Reuse symbol evidence,
        // including unknown durations, and invalidate every property if a note is added.
        private int cachedBeams = -1, cachedDots = -1;
        private double cachedWritten;
        private boolean writtenReady, longReady, tupletReady, cachedLong, cachedTuplet;

        void add(ScoreNoteEvent note) {
            notes.add(note);
            attackNotes = null;
            cachedBeams = cachedDots = -1;
            writtenReady = longReady = tupletReady = false;
        }

        List<ScoreNoteEvent> attacks() {
            if (attackNotes == null) {
                List<ScoreNoteEvent> moving = null;
                for (ScoreNoteEvent note : notes)
                    if (!hasIndependentSustain(note)) {
                        if (moving == null) moving = new ArrayList<>(notes.size());
                        moving.add(note);
                    }
                attackNotes = moving == null ? notes : moving;
            }
            return attackNotes;
        }

        int beamCount() {
            if (cachedBeams < 0) cachedBeams = calculateBeamCount();
            return cachedBeams;
        }

        private int calculateBeamCount() {
            int result = 0;
            for (ScoreNoteEvent note : attacks())
                result = Math.max(result, ScoreRhythmGeometry.rhythmicBeamCount(note));
            return result;
        }

        int augmentationDots() {
            if (cachedDots < 0) cachedDots = calculateAugmentationDots();
            return cachedDots;
        }

        private int calculateAugmentationDots() {
            int result = 0;
            for (ScoreNoteEvent note : attacks())
                result = Math.max(result, note.augmentationDots());
            if (result == 0 || attacks().size() < 2 || beamCount() == 0) return result;

            // A dotted quarter can coincide with an undotted run in the opposing voice.
            // Only separate the dots when the whole beamed chord agrees on its stem.
            int stem = 0;
            for (ScoreNoteEvent note : attacks()) {
                if (note.crossStaffBeam() || note.staffIndex() != notes.get(0).staffIndex()) return result;
                if (note.beamCount() == 0) continue;
                if (note.stemDirection() == 0 || (stem != 0 && stem != note.stemDirection())) return result;
                stem = note.stemDirection();
            }
            int movingDots = 0;
            for (ScoreNoteEvent note : attacks()) {
                if (note.beamCount() == 0 && note.unbeamedDurationBeats() == 1
                        && note.stemDirection() == -stem) continue;
                movingDots = Math.max(movingDots, note.augmentationDots());
            }
            return movingDots;
        }

        double writtenDuration() {
            if (!writtenReady) {
                cachedWritten = calculateWrittenDuration();
                writtenReady = true;
            }
            return cachedWritten;
        }

        private double calculateWrittenDuration() {
            var timing = SESSION.get();
            if (timing != null
                    && attacks().stream().anyMatch(timing.tremoloAdvances::containsKey)) {
                double explicit = 0;
                for (var note : attacks())
                    explicit = Math.max(explicit, advanceDurationBeats(note));
                return explicit;
            }
            int beams = beamCount();
            if (beams > 0 && hasTuplet()) {
                double shortest = Double.POSITIVE_INFINITY;
                for (ScoreNoteEvent note : attacks())
                    if (ScoreRhythmGeometry.rhythmicBeamCount(note) == beams)
                        shortest =
                                Math.min(
                                        shortest,
                                        ScoreRhythmGeometry.durationForBeam(beams, note.augmentationDots())
                                                * note.durationScale());
                return shortest;
            }
            if (beams > 0)
                return ScoreRhythmGeometry.durationForBeam(beams, augmentationDots()) * notes.get(0).durationScale();
            double result = Double.NaN;
            for (ScoreNoteEvent note : attacks()) {
                double written = advanceDurationBeats(note);
                if (Double.isFinite(written))
                    result = Double.isFinite(result) ? Math.max(result, written) : written;
            }
            return result;
        }

        boolean hasReliableLongDuration() {
            if (!longReady) {
                cachedLong = calculateReliableLongDuration();
                longReady = true;
            }
            return cachedLong;
        }

        private boolean calculateReliableLongDuration() {
            for (ScoreNoteEvent note : notes) {
                // The white center of a half/whole head is direct symbol evidence. Horizontal
                // spacing and neighbouring beams must not turn that sustained note into part of
                // a rapid run merely because the engraving happens to leave similar gaps.
                if (note.beamCount() == 0
                        && note.unbeamedDurationBeats() >= ScoreNoteEvent.DURATION_HALF)
                    return true;
            }
            return false;
        }

        boolean hasTuplet() {
            if (!tupletReady) {
                cachedTuplet = calculateHasTuplet();
                tupletReady = true;
            }
            return cachedTuplet;
        }

        private boolean calculateHasTuplet() {
            for (ScoreNoteEvent note : notes) if (note.tupletDivisor() > 1) return true;
            return false;
        }

        boolean contains(ScoreNoteEvent target) {
            return notes.contains(target);
        }
    }

    record MeasureLayout(int measureIndex, float firstPosition, float centerY) {}

    private ScoreNoteTiming() {}

    public static double beatInMeasure(ScoreNoteEvent note, float beatsPerMeasure) {
        if (note == null || !Float.isFinite(note.positionInMeasure())) return 0;
        double safeBeats = Math.max(.125, Math.min(128, beatsPerMeasure));
        double spatialBeat = Math.max(0, Math.min(1, note.positionInMeasure())) * safeBeats;
        return ScoreRhythmGeometry.quantize(spatialBeat, .25);
    }

    public static double absoluteBeat(ScoreNoteEvent note, float beatsPerMeasure) {
        if (note == null) return 0;
        double safeBeats = Math.max(.125, Math.min(128, beatsPerMeasure));
        return Math.max(0, note.measureIndex()) * safeBeats + beatInMeasure(note, beatsPerMeasure);
    }

    static boolean grace(ScoreNoteEvent note) {
        return note != null && (note.articulations() & NoteOrnament.GRACE) != 0;
    }

    private static boolean metricalNote(ScoreNoteEvent note) {
        boolean marked = grace(note);
        if (marked && note.kind() == ScoreNoteEvent.Kind.UNPITCHED)
            throw new IllegalArgumentException(
                    "Unpitched grace ownership requires an explicit realization");
        return !marked;
    }

    private record GracePlayback(
            List<ScoreNoteEvent> metrical,
            ScoreNoteEvent principal,
            int index,
            int attack,
            int count,
            int members,
            boolean trailing,
            boolean bothSides, boolean octaveTurn) {
        private GracePlayback {
            if (count > 0 && principal != null && principal.kind() == ScoreNoteEvent.Kind.UNPITCHED)
                throw new IllegalArgumentException(
                        "Unpitched grace ownership requires an explicit realization");
        }
    }

    // In a chord with opposed stems a small octave turn belongs to the
    // voice it returns to. Optical x ordering can put the other voice first.
    static ScoreNoteEvent turnOwner(ScoreNoteEvent first, List<ScoreNoteEvent> prefix,
            List<ScoreNoteEvent> voice) {
        // When the left hand crosses into the right staff, pitch sorting
        // presents its low note first. Match a single grace to the beam
        // with the same stem, leaving ambiguous same-stem chords alone.
        if (prefix.size()==1 && first.staffCount()==2 && first.crossStaffBeam()
                && first.stemDirection()*prefix.get(0).stemDirection()<0) {
            ScoreNoteEvent principal=null;
            for (var n:voice) {
                if (grace(n) || n.stemDirection()!=prefix.get(0).stemDirection()
                        || n.positionInMeasure()!=first.positionInMeasure()) continue;
                if (principal!=null) return first;
                principal=n;
            }
            if (principal!=null) return principal;
        }
        if (prefix.size()!=2 || first.staffCount()!=2) return first;
        var a=prefix.get(0);
        var b=prefix.get(1);
        if (a.stemDirection()==0 || a.stemDirection()!=b.stemDirection()
                || Math.abs(a.staffStep()-b.staffStep())!=7 || a.positionInMeasure()>=b.positionInMeasure())
            return first;
        ScoreNoteEvent owner=null;
        for (var n:voice) {
            if (grace(n) || n.staffStep()!=a.staffStep() || n.stemDirection()!=a.stemDirection()
                    || Math.abs(n.positionInMeasure()-first.positionInMeasure())>SAME_ONSET_POSITION) continue;
            if (owner!=null) return first;
            owner=n;
        }
        return owner==null ? first : owner;
    }

    private static double turnDelay(ScoreNoteEvent target, List<ScoreNoteEvent> notes,
            GrandStaffPulseClock.Placement pulse) {
        if (target.staffCount()!=2 || target.stemDirection()==0 || notes==null) return 0;
        var session=SESSION.get();
        if (session==null || session.metrical(notes)==notes) return 0;
        var context=gracePlayback(target,notes);
        if (context == null || context.principal != target) return 0;
        if (!context.octaveTurn && !(pulse.span() > 8 && context.count == 1 && !context.trailing
                && target.staffIndex() == 0 && target.stemDirection() > 0 && target.beamCount() == 1)) return 0;
        return Math.min(.25,pulse.duration()*.25);
    }

    private static GracePlayback gracePlayback(ScoreNoteEvent target, List<ScoreNoteEvent> notes) {
        if (target == null || notes == null) return null;
        TimingSession session = SESSION.get();
        if (session == null && notes.stream().noneMatch(ScoreNoteTiming::grace)) return null;
        List<ScoreNoteEvent> metrical =
                session == null
                        ? notes.stream().filter(ScoreNoteTiming::metricalNote).toList()
                        : session.metrical(notes);
        if (metrical == notes) return null;
        List<ScoreNoteEvent> prefix = new ArrayList<>();
        ScoreNoteEvent prior = null;
        GracePlayback prefixContext = null;
        var voice = measureVoice(target, notes);
        for (ScoreNoteEvent note : voice) {
            if (grace(note)) {
                prefix.add(note);
                continue;
            }
            if (!prefix.isEmpty()
                    && (Math.abs(note.positionInMeasure() - target.positionInMeasure())
                                            <= SAME_ONSET_POSITION
                                    && !grace(target)
                            || prefix.contains(target)))
                prefixContext =
                        graceGroup(metrical, turnOwner(note, prefix, voice), prefix, target, false);
            prefix.clear();
            prior = note;
        }
        if (!prefix.isEmpty()
                && prior != null
                && (prefix.contains(target) || prior.equals(target))) {
            if (prefixContext != null && prior.equals(target))
                return new GracePlayback(metrical, prior, -1, -1, prefixContext.count, 1, false, true, false);
            return graceGroup(metrical, prior, prefix, target, true);
        }
        return prefixContext != null
                ? prefixContext
                : new GracePlayback(metrical, null, -1, -1, 0, 1, false, false, false);
    }

    /** Chord members share a grace attack while retaining distinct source ordinals. */
    private static GracePlayback graceGroup(List<ScoreNoteEvent> metrical, ScoreNoteEvent principal,
            List<ScoreNoteEvent> prefix, ScoreNoteEvent target, boolean trailing) {
        int index = prefix.indexOf(target), attack = -1, count = 0, members = 1;
        for (int first = 0; first < prefix.size(); count++) {
            int end = first + 1;
            while (end < prefix.size() && sameGraceColumn(prefix.get(end - 1), prefix.get(end))) end++;
            if (first <= index && index < end) {
                attack = count;
                members = end - first;
            }
            first = end;
        }
        boolean octave = !trailing && prefix.size() == 2 && count == 2
                && prefix.get(0).staffStep() == principal.staffStep()
                && Math.abs(prefix.get(1).staffStep() - principal.staffStep()) == 7
                && prefix.get(0).stemDirection() == principal.stemDirection()
                && prefix.get(1).stemDirection() == principal.stemDirection();
        return new GracePlayback(metrical, principal, index, attack, count, members, trailing, false, octave);
    }

    static boolean sameGraceColumn(ScoreNoteEvent a, ScoreNoteEvent b) {
        return grace(a) && grace(b) && a.measureIndex() == b.measureIndex()
                && a.staffIndex() == b.staffIndex() && a.staffCount() == b.staffCount()
                && a.positionInMeasure() == b.positionInMeasure() && a.staffStep() != b.staffStep()
                && a.beamCount() == b.beamCount() && a.augmentationDots() == b.augmentationDots()
                && a.unbeamedDurationBeats() == b.unbeamedDurationBeats()
                && a.tupletDivisor() == b.tupletDivisor()
                && a.tupletNormalNotes() == b.tupletNormalNotes();
    }

    private static double graceBudget(GracePlayback context, float beats) {
        double principal = resolvedWrittenDurationBeats(context.principal, context.metrical, beats);
        return Double.isFinite(principal) && principal > 0 ? Math.min(.25, principal * .25) : .125;
    }

    /** Written engraving clock; grace values do not consume the principal's metric duration. */
    public record WrittenPlacement(
            double onsetBeats,
            double durationBeats,
            int principalIndex,
            int ordinal,
            boolean afterGrace,
            double stealPercent) {
        public boolean grace() {
            return principalIndex >= 0;
        }
    }

    /** Unknown grace ownership stays unresolved rather than acquiring a geometric beat. */
    public static java.util.Optional<WrittenPlacement> writtenPlacement(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes, float beats) {
        var accepted = AcceptedClock.find(target, notes, beats);
        if (accepted != null) return java.util.Optional.of(accepted.written());
        if (target == null || notes == null || !Float.isFinite(beats) || beats <= 0)
            return java.util.Optional.empty();
        if (notes.stream().noneMatch(n -> n == target)) return java.util.Optional.empty();
        TimingSession session = SESSION.get();
        var metrical =
                session == null
                        ? notes.stream().filter(ScoreNoteTiming::metricalNote).toList()
                        : session.metrical(notes);
        GracePlayback context = grace(target) ? gracePlayback(target, notes) : null;
        int principal = -1, ordinal = -1;
        boolean after = false;
        double onset, duration, steal = 0;
        if (grace(target)) {
            if (context == null || context.principal == null || context.index < 0)
                return java.util.Optional.empty();
            for (int i = 0; i < notes.size(); i++)
                if (notes.get(i) == context.principal) {
                    principal = i;
                    break;
                }
            if (principal < 0) return java.util.Optional.empty();
            onset = metricalBeatAfterGrace(context.principal, notes, metrical, beats);
            double principalDuration =
                    resolvedWrittenDurationBeats(context.principal, metrical, beats);
            if (!Double.isFinite(principalDuration) || principalDuration <= 0)
                return java.util.Optional.empty();
            after = context.trailing;
            ordinal = context.index;
            if (after) onset += principalDuration;
            duration = advanceDurationBeats(target);
            steal = 100 * graceBudget(context, beats) / context.count / context.members / principalDuration;
        } else {
            onset = metricalBeatAfterGrace(target, notes, metrical, beats);
            duration = resolvedWrittenDurationBeats(target, metrical, beats);
        }
        if (!Double.isFinite(onset) || onset < 0 || !Double.isFinite(duration) || duration <= 0)
            return java.util.Optional.empty();
        return java.util.Optional.of(
                new WrittenPlacement(onset, duration, principal, ordinal, after, steal));
    }

    private static double metricalBeatAfterGrace(ScoreNoteEvent target,
            List<ScoreNoteEvent> notes, List<ScoreNoteEvent> metrical, float beats) {
        if (notes != metrical && beats == 4.5f) {
            double placed = RepeatedGraceFigure.dottedBeat(target, notes, beats);
            if (Double.isFinite(placed)) return placed;
        }
        if (target.staffCount() == 1 && notes != metrical) {
            var voice = measureVoice(target, notes);
            if (!voice.isEmpty() && grace(voice.get(0)) && voice.get(0).leadingRestBeats() > 0) {
                double placed = closedGracePrefixBeat(target, voice, measureVoice(target, metrical), beats);
                if (Double.isFinite(placed)) return placed;
                // An incomplete grace-led bar has no verified closing clock.
                return beatInMeasure(target, metrical, beats, false);
            }
        }
        return beatInMeasure(target, metrical, beats);
    }

    /** A printed rest belongs to the entire opening grace group and precedes its principal. */
    private static double closedGracePrefixBeat(ScoreNoteEvent target,
            List<ScoreNoteEvent> voice, List<ScoreNoteEvent> metricVoice, float beats) {
        double time = voice.get(0).leadingRestBeats();
        if (time >= beats || metricVoice.size() < 2) return Double.NaN;
        var first = metricVoice.get(0);
        if (first.leadingRestBeats() != 0 || Math.abs(first.positionInMeasure() - time / beats) > .20f)
            return Double.NaN;
        for (int i = 0; i < voice.size(); i++) {
            var note = voice.get(i);
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.crossStaffBeam()
                    || i > 0 && note.leadingRestBeats() != 0
                    || grace(note) && (note.positionInMeasure() >= first.positionInMeasure()
                            || note.followingRestBeats() != 0)) return Double.NaN;
        }
        var groups = rhythmGroups(metricVoice);
        double onset = Double.NaN;
        for (var group : groups) {
            double written = group.writtenDuration();
            if (!Double.isFinite(written) || written <= 0) return Double.NaN;
            if (group.contains(target)) onset = time;
            time += written + ScoreRhythmGeometry.followingRest(group);
        }
        return Math.abs(time - beats) < .001 ? onset : Double.NaN;
    }

    private static Double nonupletOnset(TimingSession timing, ScoreNoteEvent target, float beatsPerMeasure) {
        if (timing == null || timing.tremoloAdvances.containsKey(target)) return null;
        Double onset = timing.nonupletOnsets.get(target);
        return onset != null && onset + writtenDurationBeats(target) <= beatsPerMeasure + .0001 ? onset : null;
    }

    private static Double sourceThirtySecondOnset(TimingSession timing, ScoreNoteEvent target,
            float beatsPerMeasure) {
        if (timing == null || timing.tremoloAdvances.containsKey(target)) return null;
        if (beatsPerMeasure >= RepeatedTripleRailBass.WRITTEN_SPAN) {
            Double onset = timing.repeatedTripleRailOnsets.get(target);
            if (onset != null) return onset;
        }
        Double onset = timing.opposedThirtySecondOnsets.get(target);
        return onset != null && onset + .125 <= beatsPerMeasure ? onset : null;
    }


    /** A single column of full-bar values has no temporal room for staggered attacks.
     * Printed arpeggios and horizontally offset chord heads share a written onset. */
    private static boolean completeBarChord(ScoreNoteEvent target, List<ScoreNoteEvent> notes,
            float beats) {
        if (!fullBarValue(target, beats)) return false;
        var bar = measureNotes(target, notes);
        if (bar.size() < 2) return false;
        float first = Float.POSITIVE_INFINITY, last = Float.NEGATIVE_INFINITY;
        for (var note : bar) {
            if (!fullBarValue(note, beats) || !Float.isFinite(note.positionInMeasure()))
                return false;
            first = Math.min(first, note.positionInMeasure());
            last = Math.max(last, note.positionInMeasure());
        }
        return last - first <= .08f;
    }

    private static boolean fullBarValue(ScoreNoteEvent note, float beats) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && !grace(note)
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() == 0 && !note.crossStaffBeam()
                && note.tupletDivisor() == 1 && note.tupletNormalNotes() == 1
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0
                && Math.abs(writtenDurationBeats(note) - beats) < .001;
    }

    /** Uses written beam/dot values to correct close onsets that spatial spacing compresses. */
    public static double beatInMeasure(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes, float beatsPerMeasure) {
        var accepted = AcceptedClock.find(target, notes, beatsPerMeasure);
        if (accepted != null) return accepted.onset();
        var timing = SESSION.get();
        if (timing != null && timing.bracedSource == notes) {
            var anchor = timing.bracedOnsets.get(target);
            if (anchor != null && anchor.span() == beatsPerMeasure) return anchor.onset();
        }
        return beatInMeasure(target, notes, beatsPerMeasure, true);
    }

    private static double beatInMeasure(ScoreNoteEvent target, List<ScoreNoteEvent> notes,
            float beatsPerMeasure, boolean allowTerminalEighth) {
        var sharedFlag = sharedClosingFlagClock(target, notes, beatsPerMeasure);
        if (sharedFlag != null) return sharedFlag.onset();
        if (target == null || notes == null || notes.isEmpty())
            return beatInMeasure(target, beatsPerMeasure);
        if (beatsPerMeasure == .5f && SystemEntrance.entranceEighth(target)
                && !grace(target) && measureNotes(target, notes).size() == 1) return 0;
        if (completeBarChord(target, notes, beatsPerMeasure)) return 0;
        if (beatsPerMeasure == .5f || beatsPerMeasure == 1.5f
                || beatsPerMeasure == 2 && target.staffCount() == 3 && target.beamCount() == 1
                && SESSION.get() != null && SystemEntrance.closingColumn(SESSION.get().meteredScore, target.measureIndex())) {
            if (SystemEntrance.synchronizedAttack(measureNotes(target, notes), beatsPerMeasure)) return 0;
        }
        TimingSession timing = SESSION.get();
        if (timing != null && beatsPerMeasure == 4 && !timing.dottedPickups.isEmpty()) {
            var pickup = timing.dottedPickups.get(target);
            if (pickup != null) return pickup.onset();
        }
        var joinedPulse = timing == null ? null : timing.joinedPulses.get(target);
        if (joinedPulse != null && joinedPulse.span() == beatsPerMeasure) return joinedPulse.onset();
        var grandStaffPulse = grandStaffPulsePlacement(target, beatsPerMeasure);
        if (grandStaffPulse != null) return grandStaffPulse.onset()+turnDelay(target,notes,grandStaffPulse);
        var restLed = restPulse(target, beatsPerMeasure);
        if (restLed != null) return restLed.onset();
        var pulse = opposedPulse(target, beatsPerMeasure);
        if (pulse != null) return pulse.onset();
        var bounded = boundedBeamPulse(target, beatsPerMeasure);
        if (bounded != null) return bounded.onset();
        if (timing != null && beatsPerMeasure == 4) {
            if (target == timing.anchoredOpeningQuarter && !timing.tremoloAdvances.containsKey(target)) return 0;
            Double anchored = timing.terminalQuintupletOnsets.get(target);
            if (anchored != null && !timing.tremoloAdvances.containsKey(target)) return anchored;
        }
        if (timing != null && timing.openingDuple != null) {
            Double anchored = timing.openingDuple.beats().get(target);
            if (anchored != null && anchored < beatsPerMeasure) return anchored;
        }
        if (timing != null && beatsPerMeasure == 4 && !timing.tremoloAdvances.containsKey(target)) {
            Double anchored = timing.commonTimeOpeningOnsets.get(target);
            if (anchored != null) return anchored;
        }
        if (timing != null && timing.openingBass != null
                && timing.openingBass.length() <= .78 * beatsPerMeasure) {
            Double anchored = timing.openingBass.beats().get(target);
            if (anchored != null) return anchored;
        }
        Double nonuplet = nonupletOnset(timing, target, beatsPerMeasure);
        if (nonuplet != null) return nonuplet;
        Double thirtySecond = sourceThirtySecondOnset(timing, target, beatsPerMeasure);
        if (thirtySecond != null) return thirtySecond;
        if (timing != null && beatsPerMeasure >= RepeatedTripleRailBass.WRITTEN_SPAN) {
            Double chord = timing.railChordOnsets.get(target);
            if (chord != null) return chord;
            Double anchored = timing.dottedLedgerClock.onsets().get(target);
            if (anchored != null) return anchored;
        }
        if (timing != null && beatsPerMeasure >= RestLedEighthChords.SPAN) {
            Double anchored = timing.restLedEighthChordOnsets.get(target);
            if (anchored != null) return anchored;
        }
        if (timing != null && beatsPerMeasure >= RestLedMixedBeamRun.SPAN) {
            Double anchored = timing.restLedMixedBeamOnsets.get(target);
            if (anchored != null) return anchored;
        }
        if (timing != null && beatsPerMeasure >= 1.25f) {
            Double anchored = timing.opposedOpeningChordOnsets.get(target);
            if (anchored != null) return anchored;
        }
        if (timing != null && beatsPerMeasure >= RepeatedTripleRailBass.WRITTEN_SPAN) {
            Double anchored = timing.opposedDottedEighthOnsets.get(target);
            if (anchored != null) return anchored;
        }
        if (timing != null && beatsPerMeasure >= 3) {
            Double anchored = beatsPerMeasure == 4 ? timing.terminalTuplets.get(target) : null;
            if (anchored == null) anchored = timing.counterStaffOnsets.get(target);
            if (anchored != null && !timing.tremoloAdvances.containsKey(target)) return anchored;
        }
        if (timing != null && beatsPerMeasure >= 2) {
            Double anchored = timing.shortSixteenthOnsets.get(target);
            if (anchored == null) anchored = timing.mixedDupleOnsets.get(target);
            if (anchored == null && beatsPerMeasure == 2) anchored = timing.openingDyadQuartetOnsets.get(target);
            if (anchored != null && !timing.tremoloAdvances.containsKey(target)) return anchored;
        }
        if (timing != null && beatsPerMeasure == 3) {
            Double anchored = timing.alternatingTripletOnsets.get(target);
            if (anchored == null) anchored = timing.restClosedTripletOnsets.get(target);
            if (anchored == null) anchored = timing.eighthRelayOnsets.get(target);
            if (anchored == null) anchored = timing.restLedEighthBassOnsets.get(target);
            if (anchored != null && !timing.tremoloAdvances.containsKey(target)) return anchored;
        }
        var earlierEndpoint = timing == null ? null : timing.tremoloPredecessors.get(target);
        if (earlierEndpoint != null && !timing.tremoloPredecessors.containsKey(earlierEndpoint)
                && measureVoice(target, notes).contains(earlierEndpoint)) {
            // A validated pair shares one span. Engraved spacing alone cannot insert silence
            // between its two endpoints.
            double onset = beatInMeasure(earlierEndpoint, notes, beatsPerMeasure)
                    + advanceDurationBeats(earlierEndpoint);
            if (onset + advanceDurationBeats(target) <= beatsPerMeasure + 1e-7) return onset;
        }
        GracePlayback grace = gracePlayback(target, notes);
        if (grace != null) {
            if (grace.principal == null)
                return metricalBeatAfterGrace(target, notes, grace.metrical, beatsPerMeasure);
            double onset = metricalBeatAfterGrace(grace.principal, notes, grace.metrical, beatsPerMeasure);
            double budget = graceBudget(grace, beatsPerMeasure);
            if (grace.trailing) {
                if (grace.index < 0) return onset;
                double duration =
                        resolvedWrittenDurationBeats(
                                grace.principal, grace.metrical, beatsPerMeasure);
                return onset + duration - budget + budget * grace.attack / grace.count;
            }
            return onset + (grace.index < 0 ? budget : budget * grace.attack / grace.count);
        }
        double safeBeats = Math.max(.125, Math.min(128, beatsPerMeasure));
        if (safeBeats == 6 && target.staffCount() == 1 && target.stemDirection() < 0) {
            double onset = CompoundClosingVoices.lowerOnset(target, measureNotes(target, notes));
            if (Double.isFinite(onset)) return onset;
        }
        if (safeBeats == 4 && target.staffCount() == 1 && target.stemDirection() != 0
                && target.beamCount() == 0 && target.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER
                && !(target.measureIndex() == 0 && timing != null && timing.meteredScore != null
                        && timing.meteredScore.openingPickup())) {
            int heldPulse = quarterVoiceUnderHold(target, measureNotes(target, notes));
            if (heldPulse >= 0) return heldPulse;
        }
        if (writtenFullMeasureDownbeat(target, notes, safeBeats)) return 0;
        if (safeBeats == 6 && target.staffCount() == 1 && target.stemDirection() != 0) {
            var bar = measureNotes(target, notes);
            if (target.stemDirection() > 0) {
                double upper = CompoundClosingVoices.upperOnset(target, bar);
                if (Double.isFinite(upper)) return upper;
            }
            double onset = SlashedStemMarks.opposedOnset(target, bar);
            if (Double.isFinite(onset)) return onset;
        }
        if (safeBeats == 4 && target.staffCount() == 2 && target.staffIndex() == 0
                && target.stemDirection() == 1 && target.beamCount() == 2) {
            double alternating = PianoHookAndBeamAliases.alternatingOnset(target, measureNotes(target, notes));
            if (Double.isFinite(alternating)) return alternating;
        }
        if (safeBeats == 2 && target.staffCount() == 3 && target.staffIndex() == 0
                && target.beamCount() == 2 && target.positionInMeasure() >= .45f) {
            double onset = opposedPickup(target, notes);
            if (Double.isFinite(onset)) return onset;
        }
        var sixteenths = opposedSixteenthPlacement(target, notes, safeBeats);
        if (sixteenths != null) return sixteenths.onset();
        var opposedGrid = restLedSixteenthPlacement(target, notes, safeBeats);
        if (opposedGrid != null) return opposedGrid.onset();
        var repeated = repeatedRhythm(target, notes, safeBeats);
        if (repeated != null) return repeated.onset();
        if (hasIndependentSustain(target)
                && target.leadingRestBeats() == 0
                && (target.positionInMeasure() <= MAX_LEARNABLE_MEASURE_INSET
                        || measureVoice(target, notes).stream()
                                .noneMatch(
                                        n ->
                                                n.positionInMeasure()
                                                        < target.positionInMeasure()
                                                                - SAME_ONSET_POSITION))
                && Math.abs(advanceDurationBeats(target) - safeBeats) < .001) return 0;
        if (safeBeats == 3 && target.staffCount() == 2) {
            var measure = measureNotes(target, notes);
            var opposedBass = WrittenThreeBeatSpans.opposedBassBar(measure);
            if (opposedBass != null) {
                double onset = opposedBass.onset(target);
                if (Double.isFinite(onset)) return onset;
            }
            if (target.staffIndex() == 1) {
                var dottedDyadBass = WrittenThreeBeatSpans.dottedDyadBassBar(measure);
                if (dottedDyadBass != null) {
                    double onset = dottedDyadBass.onset(target);
                    if (Double.isFinite(onset)) return onset;
                }
                var quarterBass = WrittenThreeBeatSpans.opposedQuarterBass(measure);
                if (quarterBass != null) {
                    double onset = quarterBass.onset(target);
                    if (Double.isFinite(onset)) return onset;
                }
            }
            var halfChord = WrittenThreeBeatSpans.splitHalfChordBar(measure);
            if (halfChord != null) {
                double onset = halfChord.onset(target);
                if (Double.isFinite(onset)) return onset;
            }
        }
        var parallelTriplets =
                ParallelTripletClock.find(target, measureNotes(target, notes), safeBeats);
        if (parallelTriplets != null) {
            double onset = parallelTriplets.onset(target, measureNotes(target, notes));
            if (Double.isFinite(onset)) return onset;
        }
        List<ScoreNoteEvent> crossStaff = ScoreCrossStaffClock.crossStaffPhrase(target, notes, safeBeats);
        if (!crossStaff.isEmpty()) {
            double onset = 0;
            float tolerance = crossStaffOnsetTolerance(crossStaff, safeBeats);
            for (int i = 0; i < crossStaff.size(); ) {
                ScoreNoteEvent first = crossStaff.get(i);
                int next = i;
                double advance = Double.POSITIVE_INFINITY;
                while (next < crossStaff.size()
                        && Math.abs(
                                        crossStaff.get(next).positionInMeasure()
                                                - first.positionInMeasure())
                                <= tolerance) {
                    ScoreNoteEvent note = crossStaff.get(next++);
                    if (note.equals(target)
                            || hasIndependentSustain(target)
                                    && Math.abs(
                                                    note.positionInMeasure()
                                                            - target.positionInMeasure())
                                            <= tolerance) return onset;
                    advance = Math.min(advance, ScoreCrossStaffClock.crossStaffDuration(note, crossStaff, safeBeats));
                }
                onset += advance;
                i = next;
            }
        }
        // A complete rapid pulse must not snap onto an adjacent staff's slower beat.
        if (target.beamCount() >= 3 && notes.size() >= 16) {
            double rapid = ScoreWrittenAttackClock.completeRapidOnset(
                    target, measureVoice(target, notes), safeBeats);
            if (Double.isFinite(rapid)) return rapid;
        }
        if (notes.size() >= 10) {
            double rail = rapidRailOnset(target, measureVoice(target, notes), safeBeats);
            if (Double.isFinite(rail)) return rail;
        }
        double opening = ScoreWrittenVoiceClocks.mixedOpeningOnset(target, notes, safeBeats);
        if (Double.isFinite(opening)) return opening;
        double voiceOnset = voiceBeatInMeasure(target, notes, safeBeats);
        double aligned = ScoreCrossStaffAttackClock.alignedCrossStaffOnset(target, notes, safeBeats, voiceOnset);
        if (!allowTerminalEighth) return aligned;
        double terminal = terminalEighth(target, notes, safeBeats, aligned);
        if (terminal != aligned || timing == null || timing.tremoloAdvances.containsKey(target)) return terminal;
        return ClosingAttack.align(timing.meteredScore, target, notes, safeBeats, terminal);
    }

    // A full-bar hold beside a complete, separately stemmed quarter voice
    // fixes the clock even when the engraver displaces the first two heads.
    static int quarterVoiceUnderHold(ScoreNoteEvent target, List<ScoreNoteEvent> bar) {
        if (bar.size() != 5) return -1;
        ScoreNoteEvent hold = null;
        int beat = 0, direction = target.stemDirection();
        float first = 1, last = 0;
        for (var n : bar) {
            if (n.stemDirection() == 0) {
                if (hold != null || !fullBarValue(n, 4) || n.augmentationDots() != 0
                        || n.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_WHOLE) return -1;
                hold = n;
                continue;
            }
            if (n.stemDirection() != direction || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || !fullBarValue(n, 1) || n.augmentationDots() != 0
                    || n.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return -1;
            float x = n.positionInMeasure();
            if (x < target.positionInMeasure()) beat++;
            first = Math.min(first, x);
            last = Math.max(last, x);
        }
        if (hold == null || first > .25f || last < .68f || Math.abs(first - hold.positionInMeasure()) > .055f
                || hold.leadingRestBeats() != 0 || NoteOrnament.tremoloBeams(hold.articulations()) != 0) return -1;
        int occupied = 0;
        for (var n : bar) {
            if (n == hold) continue;
            if ((n.staffStep() - hold.staffStep()) * direction < 2) return -1;
            float column = 3 * (n.positionInMeasure() - first) / (last - first);
            int slot = Math.round(column);
            if (Math.abs(column - slot) > .36f || (occupied & (1 << slot)) != 0) return -1;
            occupied |= 1 << slot;
        }
        return occupied == 15 ? beat : -1;
    }

    // A stemless full-bar note anchors any independent attack in its own
    // column. A page-wide estimate for the header cannot introduce a rest here.
    private static boolean writtenFullMeasureDownbeat(ScoreNoteEvent target,
            List<ScoreNoteEvent> notes, double span) {
        boolean dottedWhole = span == 6 && target.staffCount() == 1;
        if (!(dottedWhole || span == 4 && target.staffCount() >= 2) || target.stemDirection() == 0
                || target.positionInMeasure() > .25f || !metricalNote(target)
                || target.leadingRestBeats() != 0 || target.tupletDivisor() != 1
                || target.tiedFromPrevious()) return false;
        var session = SESSION.get();
        if (target.measureIndex() == 0 && session != null && session.meteredScore != null
                && session.meteredScore.openingPickup()) return false;
        boolean hold = false;
        for (var note : measureNotes(target, notes)) {
            if (note.staffCount() != target.staffCount() || note.staffIndex() != target.staffIndex()) continue;
            float distance = note.positionInMeasure() - target.positionInMeasure();
            if (distance < -SAME_ONSET_POSITION) return false;
            if (distance > SAME_ONSET_POSITION) continue;
            if (note.leadingRestBeats() != 0 || grace(note)) return false;
            hold |= note.stemDirection() == 0 && note.beamCount() == 0
                    && note.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_WHOLE
                    && note.tupletDivisor() == 1 && note.augmentationDots() == (dottedWhole ? 1 : 0)
                    && (!dottedWhole || distance == 0)
                    && note.followingRestBeats() == 0 && metricalNote(note);
        }
        return hold;
    }

    // Spatial quantization can put the last eighth on the final sixteenth.
    // Only reconsider this fallback when a preceding eighth confirms the grid.
    static double terminalEighth(ScoreNoteEvent target, List<ScoreNoteEvent> notes, double span, double onset) {
        if (span < 2 || span > 6 || span != Math.rint(span) || onset != span - .25
                || target.positionInMeasure() < .80f || target.tiedFromPrevious() || target.boundaryTies() != 0 || !plainEighth(target)) return onset;
        boolean previous = false;
        for (var n : measureVoice(target, notes)) {
            float gap = target.positionInMeasure() - n.positionInMeasure();
            if (gap < -.026f) return onset;
            if (gap <= .026f) {
                if (!plainEighth(n) || target.stemDirection() * n.stemDirection() < 0) return onset;
            } else if (gap * span >= .32 && gap * span <= .92 && plainEighth(n)) {
                if (voiceBeatInMeasure(n, notes, span) >= span - .5) return onset;
                previous = true;
            } else if (gap * span < .32) {
                // A missing stem does not free a beat already occupied by a separate attack.
                if (n.stemDirection() != 0 || voiceBeatInMeasure(n, notes, span) >= span - .5) return onset;
            }
        }
        return previous ? span - .5 : onset;
    }

    private static boolean plainEighth(ScoreNoteEvent n) {
        return n.beamCount() == 1 && n.tupletDivisor() == 1 && n.augmentationDots() == 0
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.followingRestBeats() == 0 && !n.crossStaffBeam() && !grace(n)
                && NoteOrnament.tremoloBeams(n.articulations()) == 0;
    }


    /** A printed sixteenth rest and opposed stems can prove the complete four-beat attack grid. */
    private static OpposedSixteenthVoice.Placement restLedSixteenthPlacement(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes, double beats) {
        if (target == null || notes == null || beats != 4) return null;
        var voice = measureVoice(target, notes);
        var session = SESSION.get();
        var placements = session == null ? OpposedSixteenthVoice.restLedSixteenthClock(voice)
                : session.restLedSixteenths.computeIfAbsent(voice, OpposedSixteenthVoice::restLedSixteenthClock);
        return placements.get(target);
    }

    private static OpposedSixteenthVoice.Placement opposedSixteenthPlacement(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes, double beats) {
        if (target == null || notes == null || beats != 2 || target.staffCount() != 2)
            return null;
        var voice = measureVoice(target, notes);
        var session = SESSION.get();
        return session == null ? opposedSixteenthClock(voice).get(target)
                : session.opposedSixteenths.computeIfAbsent(voice, ScoreNoteTiming::opposedSixteenthClock).get(target);
    }

    private static java.util.Map<ScoreNoteEvent, OpposedSixteenthVoice.Placement> opposedSixteenthClock(
            List<ScoreNoteEvent> voice) {
        if (voice.isEmpty()) return java.util.Map.of();
        if (voice.get(0).staffIndex() == 1) {
            var clock = OpposedSixteenthVoice.find(voice);
            return clock == null ? OpposedRestLedDuple.bassPlacements(voice) : clock.placements();
        }
        var quarters = OpposedSixteenthVoice.sharedQuarters(voice);
        if (!quarters.isEmpty()) return quarters;
        var flagged = OpposedSixteenthVoice.eighthQuarterOverQuartets(voice, false);
        if (flagged != null) return flagged.placements();
        var clock = OpposedSixteenthVoice.eighthsOverSixteenths(voice);
        if (clock == null) {
            var ending = OpposedSixteenthVoice.eighthAroundQuarter(voice, -1);
            return ending == null ? java.util.Map.of() : ending.downstemPlacements();
        }
        var placements = new java.util.IdentityHashMap<ScoreNoteEvent, OpposedSixteenthVoice.Placement>();
        for (var note : voice) placements.put(note, clock.placement(note));
        return placements;
    }


    static double rapidRailOnset(ScoreNoteEvent target, List<ScoreNoteEvent> voice, double beats) {
        if (voice.size() < 10 || !Double.isFinite(beats)) return Double.NaN;
        var session = SESSION.get();
        var rail = session == null ? null : session.rapidRails.get(voice);
        if (rail == null || rail.beats() != beats) {
            rail = new ScoreWrittenAttackClock.RapidRail(beats, ScoreWrittenAttackClock.rapidRail(voice, beats));
            if (session != null) {
                if (session.rapidRails.size() >= 8192) session.rapidRails.clear();
                session.rapidRails.put(voice, rail);
            }
        }
        return rail.onsets().getOrDefault(target, Double.NaN);
    }

    /** Builds the rhythmic clock for one staff without recursively applying cross-staff anchors. */
    static double voiceBeatInMeasure(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes, double safeBeats) {
        var session = SESSION.get();
        if (session == null) return ScoreWrittenAttackClock.uncachedVoiceBeat(target, notes, safeBeats);
        var key = new TimingKey(target, safeBeats, 0, false);
        Double found = session.get(notes, key);
        return found != null
                ? found
                : session.put(notes, key, ScoreWrittenAttackClock.uncachedVoiceBeat(target, notes, safeBeats));
    }

    static double candidateCrossStaffOnset(
            ScoreNoteEvent target,
            List<ScoreNoteEvent> allNotes,
            double beatsPerMeasure,
            double voiceOnset) {
        var session = SESSION.get();
        if (session == null)
            return ScoreCrossStaffAttackClock.uncachedCrossStaffCandidate(target, allNotes, beatsPerMeasure, voiceOnset);
        var key = new TimingKey(target, beatsPerMeasure, voiceOnset, true);
        Double found = session.get(allNotes, key);
        return found != null
                ? found
                : session.put(
                        allNotes,
                        key,
                        ScoreCrossStaffAttackClock.uncachedCrossStaffCandidate(target, allNotes, beatsPerMeasure, voiceOnset));
    }

    /** Corrects one missing or over-counted beam inside an otherwise even written run. */
    public static double resolvedWrittenDurationBeats(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes) {
        return resolvedWrittenDurationBeats(target, notes, Float.NaN);
    }

    public static double resolvedWrittenDurationBeats(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes, float beatsPerMeasure) {
        var accepted = AcceptedClock.find(target, notes, beatsPerMeasure);
        if (accepted != null) return accepted.duration();
        if (notes != null && ScoreWrittenVoiceClocks.sharedOpeningFlagCandidate(target)
                && ScoreWrittenVoiceClocks.sharedOpeningFlagDuration(target, measureVoice(target, notes)))
            return advanceDurationBeats(target);
        var sharedFlag = sharedClosingFlagClock(target, notes, beatsPerMeasure);
        var session = SESSION.get();
        if (session != null && beatsPerMeasure == 4 && target != null && !session.dottedPickups.isEmpty()) {
            var pickup = session.dottedPickups.get(target);
            if (pickup != null) return pickup.duration();
        }
        if (sharedFlag != null) return sharedFlag.duration();
        if (session != null && session.restWitnessedBeamDurations.contains(target))
            return advanceDurationBeats(target);
        var grandStaffPulse = grandStaffPulsePlacement(target, beatsPerMeasure);
        if (grandStaffPulse != null) return grandStaffPulse.duration()-turnDelay(target,notes,grandStaffPulse);
        if (restPulse(target, beatsPerMeasure) != null) return writtenDurationBeats(target);
        var pulse = opposedPulse(target, beatsPerMeasure);
        if (pulse != null) return pulse.duration();
        var bounded = boundedBeamPulse(target, beatsPerMeasure);
        if (bounded != null) return bounded.duration();
        var pairedSession = SESSION.get();
        if (pairedSession != null && beatsPerMeasure == 4 && target != null && target == pairedSession.anchoredOpeningQuarter
                && !pairedSession.tremoloAdvances.containsKey(target)) return 1;
        if (pairedSession != null && beatsPerMeasure == 4
                && pairedSession.terminalQuintupletOnsets.containsKey(target)
                && !pairedSession.tremoloAdvances.containsKey(target)) return TerminalQuintuplet.WRITTEN_DURATION;
        if (pairedSession != null && pairedSession.openingDuple != null
                && Double.isFinite(pairedSession.openingDuple.pickup())
                && pairedSession.openingDuple.beats().containsKey(target))
            return pairedSession.openingDuple.pickup();
        if (pairedSession != null && beatsPerMeasure >= RestLedEighthChords.SPAN
                && pairedSession.restLedEighthChordOnsets.containsKey(target)) return .5;
        if (nonupletOnset(pairedSession, target, beatsPerMeasure) != null) return writtenDurationBeats(target);
        if (sourceThirtySecondOnset(pairedSession, target, beatsPerMeasure) != null)
            return target.crossStaffBeam() ? writtenDurationBeats(target) : .125;
        if (pairedSession != null && beatsPerMeasure >= RepeatedTripleRailBass.WRITTEN_SPAN) {
            if (pairedSession.railChordOnsets.containsKey(target)) return writtenDurationBeats(target);
            Double duration = pairedSession.dottedLedgerClock.sharedDurations().get(target);
            if (duration != null) return duration;
        }
        if (pairedSession != null && beatsPerMeasure >= 3
                && (pairedSession.counterStaffOnsets.containsKey(target)
                    || beatsPerMeasure == 4 && pairedSession.terminalTuplets.containsKey(target))
                && !pairedSession.tremoloAdvances.containsKey(target)) return writtenDurationBeats(target);
        if (pairedSession != null && beatsPerMeasure == 2 && pairedSession.openingDyadQuartetOnsets.containsKey(target)
                && !pairedSession.tremoloAdvances.containsKey(target)) return writtenDurationBeats(target);
        if (pairedSession != null && beatsPerMeasure >= 2 && pairedSession.mixedDupleOnsets.containsKey(target)
                && !pairedSession.tremoloAdvances.containsKey(target)) return writtenDurationBeats(target);
        if (pairedSession != null && beatsPerMeasure == 3
                && pairedSession.restClosedTripletOnsets.containsKey(target)
                && !pairedSession.tremoloAdvances.containsKey(target)) return writtenDurationBeats(target);
        if (pairedSession != null && beatsPerMeasure == 3 && pairedSession.eighthRelayOnsets.containsKey(target)
                && !pairedSession.tremoloAdvances.containsKey(target)) return .5;
        if (pairedSession != null && beatsPerMeasure == 3
                && pairedSession.alternatingTripletOnsets.containsKey(target)
                && !pairedSession.tremoloAdvances.containsKey(target)) return writtenDurationBeats(target);
        if (pairedSession != null && pairedSession.tremoloAdvances.containsKey(target))
            return pairedSession.tremoloAdvances.get(target);
        GracePlayback grace = gracePlayback(target, notes);
        if (grace != null) {
            if (grace.principal == null)
                return resolvedWrittenDurationBeats(target, grace.metrical, beatsPerMeasure);
            double budget = graceBudget(grace, beatsPerMeasure);
            return grace.index < 0
                    ? resolvedWrittenDurationBeats(target, grace.metrical, beatsPerMeasure)
                            - budget * (grace.bothSides ? 2 : 1)
                    : budget / grace.count;
        }
        var sixteenths = opposedSixteenthPlacement(target, notes, beatsPerMeasure);
        if (sixteenths != null) return sixteenths.duration();
        var opposedGrid = restLedSixteenthPlacement(target, notes, beatsPerMeasure);
        if (opposedGrid != null) return opposedGrid.duration();
        if (beatsPerMeasure == 2 && target != null && notes != null && target.staffCount() == 2
                && target.staffIndex() == 0 && target.beamCount() == 1 && target.positionInMeasure() <= .20f) {
            var rhythm = OpposedSixteenthVoice.eighthAroundQuarter(measureVoice(target, notes));
            if (rhythm != null && rhythm.opening().equals(target)) return .5;
        }
        var repeated = repeatedRhythm(target, notes, beatsPerMeasure);
        if (repeated != null) return repeated.duration();
        if (target != null && notes != null && Float.isFinite(beatsPerMeasure)) {
            var parallelTriplets =
                    ParallelTripletClock.find(target, measureNotes(target, notes), beatsPerMeasure);
            if (parallelTriplets != null) return parallelTriplets.duration(target);
        }
        // A hollow notehead may share an onset/staff with a faster independent voice.
        // Group rhythm repairs describe the attack clock, not that note's sounding length.
        if (target != null && notes != null && Float.isFinite(beatsPerMeasure)) {
            var voice = measureVoice(target, notes);
            if (Double.isFinite(rapidRailOnset(target, voice, beatsPerMeasure)))
                return writtenDurationBeats(target);
            if (Double.isFinite(ScoreWrittenVoiceClocks.onsetBesideHold(target, voice, beatsPerMeasure)))
                return advanceDurationBeats(target);
            var groups = rhythmGroups(voice);
            double[] dotted = ScoreRhythmGeometry.repeatedDottedSixteenths(groups, beatsPerMeasure);
            if (dotted != null)
                for (int i = 0; i < groups.size(); i++)
                    if (groups.get(i).contains(target)) return dotted[i];
        }
        if (beatsPerMeasure == 3 && target != null && target.staffCount() == 2 && notes != null) {
            var halfChord = WrittenThreeBeatSpans.splitHalfChordBar(measureNotes(target, notes));
            if (halfChord != null && Double.isFinite(halfChord.onset(target))) return writtenDurationBeats(target);
        }
        if (pairedSession != null && pairedSession.opposedPrintedDurations.contains(target))
            return advanceDurationBeats(target);
        if (hasIndependentDuration(target, notes)) return advanceDurationBeats(target);
        if (target == null || notes == null || notes.isEmpty()) return advanceDurationBeats(target);
        List<ScoreNoteEvent> phrase = ScoreCrossStaffClock.crossStaffPhrase(target, notes, beatsPerMeasure);
        if (!phrase.isEmpty()) return ScoreCrossStaffClock.crossStaffDuration(target, phrase, beatsPerMeasure);
        List<RhythmGroup> groups = rhythmGroups(measureVoice(target, notes));
        double safeBeats =
                Float.isFinite(beatsPerMeasure)
                        ? Math.max(.125, Math.min(128, beatsPerMeasure))
                        : Double.NaN;
        if (ScoreWrittenVoiceClocks.parallelWrittenClock(groups, safeBeats) != null) return advanceDurationBeats(target);
        if (ScoreRhythmGeometry.completePrintedRestRhythm(groups, safeBeats)
                || ScoreWrittenVoiceClocks.sharedShortRestRhythm(target, notes, groups, safeBeats))
            return advanceDurationBeats(target);
        // A displaced chord can split in the proximity groups even though its
        // shaft is proved. Contact alone never implies a shared duration.
        if (pairedSession != null && target.staffCount() == 1 && !pairedSession.attackChordColumns.isEmpty()
                && ScoreRhythmGeometry.leadingRest(groups) > 0
                && closedShaftRhythm(attackRhythmGroups(measureVoice(target, notes)), groups.size(),
                        pairedSession.attackChordColumns, safeBeats))
            return advanceDurationBeats(target);
        double[] durations = ScoreRhythmGeometry.implicitDottedTripletDurations(groups, safeBeats);
        if (durations == null && Double.isFinite(ScoreWrittenVoiceClocks.mixedOpeningOnset(target, notes, safeBeats)))
            return writtenDurationBeats(target);
        if (durations == null) durations = ScoreWrittenDurationRepair.stabilizedDurations(groups, safeBeats);
        for (int index = 0; index < groups.size(); index++)
            if (groups.get(index).contains(target))
                return memberDuration(target, notes, groups, index, durations[index], beatsPerMeasure);
        return advanceDurationBeats(target);
    }

    private static boolean closedShaftRhythm(List<RhythmGroup> attacks, int ordinaryCount,
            java.util.Map<ScoreNoteEvent, ScoreNoteEvent> columns, double beats) {
        if (attacks.size() >= ordinaryCount || !ScoreRhythmGeometry.completePrintedRestRhythm(attacks, beats))
            return false;
        // An explicit closing value can be halved when proximity splits an
        // earlier shaft. Keep the attack clock if the remaining chords are
        // already aligned and every head independently agrees on its value.
        var last = attacks.get(attacks.size() - 1);
        var tail = last.notes.get(0);
        boolean explicitClose = tail.beamCount() == 0 && tail.unbeamedDurationBeats() > 0;
        for (var chord : attacks) {
            var first = chord.notes.get(0);
            var owner = columns.get(first);
            if (chord.notes.size() < 2 || owner == null && !explicitClose) return false;
            int direction = first.stemDirection();
            for (var n : chord.notes) {
                if (owner == null && Math.abs(n.positionInMeasure() - chord.position) > SAME_ONSET_POSITION)
                    return false;
                if (direction == 0 && owner == null) direction = n.stemDirection();
                if (columns.get(n) != owner || n.beamCount() != first.beamCount()
                        || n.beamCount() == 0 && (chord != last || n.unbeamedDurationBeats() != tail.unbeamedDurationBeats())
                        || n.stemDirection() != direction && (owner != null || n.stemDirection() != 0)
                        || n.tupletDivisor() != 1 || n.augmentationDots() != first.augmentationDots()
                        || n.leadingRestBeats() != first.leadingRestBeats()
                        || n.followingRestBeats() != first.followingRestBeats()) return false;
            }
            if (direction == 0) return false;
        }
        return true;
    }


    /** A literal rest in the opposite voice can corroborate a complete secondary-beam run.
     * Retiming the shared staff's attacks must not lengthen these independently printed heads. */
    static java.util.Set<ScoreNoteEvent> restWitnessedBeamDurations(ScorePageInterpretation score) {
        if (score.rests().isEmpty() || score.beamSource().groups().isEmpty()) return java.util.Set.of();
        var notes = score.notes();
        var confirmed = java.util.Collections.<ScoreNoteEvent>newSetFromMap(new java.util.IdentityHashMap<>());
        for (var group : BracedCrossStaffBeamSource.physicalBeamRuns(score.beamSource().resolve(), notes)) {
            int mask = group.source().bridges().get(0);
            if ((mask != 3 && mask != 7) || !group.source().hooks().isEmpty()
                    || group.source().bridges().stream().anyMatch(bridge -> bridge != mask)
                    || group.columns().stream().anyMatch(column -> !column.usable()
                            || column.owners().size() != column.source().members().size())) continue;
            int beams = Integer.bitCount(mask);
            var owners = group.columns().stream().flatMap(column -> column.owners().stream()).toList();
            var first = notes.get(owners.get(0));
            if (first.stemDirection() == 0 || owners.stream().map(notes::get).anyMatch(n ->
                    n.measureIndex() != first.measureIndex() || n.staffIndex() != first.staffIndex()
                            || n.staffCount() != first.staffCount() || n.stemDirection() != first.stemDirection()
                            || !ordinaryOpposedValue(n, beams))) continue;
            double written = group.columns().size() * writtenDurationBeats(first);
            boolean witnessed = score.rests().stream().anyMatch(rest -> !rest.isFullMeasure()
                    && rest.measureIndex() == first.measureIndex() && rest.staffIndex() == first.staffIndex()
                    && rest.staffCount() == first.staffCount()
                    && Math.abs(rest.durationBeats() - written) < 1e-7
                    && Math.abs(rest.positionInMeasure() - first.positionInMeasure()) <= .025f
                    && (rest.pageY() - first.pageY()) * first.stemDirection() > Math.max(.01f,rest.pageHeight() * .5f));
            if (witnessed) for (int owner : owners) confirmed.add(notes.get(owner));
        }
        return confirmed;
    }

    /** Independently printed beam rails and flags retain their value over an opposed attack. */
    private static java.util.Set<ScoreNoteEvent> opposedPrintedDurations(ScorePageInterpretation score) {
        if (score.beamSource().groups().isEmpty()) return java.util.Set.of();
        var notes = score.notes();
        var source = score.beamSource().resolve();
        var longer = new java.util.ArrayList<Integer>();
        var shortest = new java.util.HashMap<java.util.List<Integer>, java.util.List<Integer>>();
        for (var group : BracedCrossStaffBeamSource.physicalBeamRuns(source, notes)) {
            if (group.columns().stream().anyMatch(c -> !c.usable()
                    || c.owners().size() != c.source().members().size())) continue;
            int bridges = group.source().bridges().get(0);
            if ((bridges != 1 && bridges != 3) || group.source().hooks().stream().anyMatch(h -> h.level() != 2)
                    || group.source().bridges().stream().anyMatch(b -> b != bridges)) continue;
            int beams = Integer.bitCount(bridges);
            var owners = group.columns().stream().flatMap(c -> c.owners().stream()).toList();
            var opening = notes.get(owners.get(0));
            if (opening.stemDirection() == 0 || owners.stream().map(notes::get).anyMatch(n ->
                    n.measureIndex() != opening.measureIndex() || n.staffIndex() != opening.staffIndex()
                    || n.staffCount() != opening.staffCount() || n.stemDirection() != opening.stemDirection()
                    || !(opposedRailMember(n, beams) || beams == 1 && opposedRailMember(n, 2)))) continue;
            if (beams == 1) {
                for (int owner : owners)
                    if (ordinaryOpposedValue(notes.get(owner), 1)) longer.add(owner);
            }
            else {
                var key = java.util.List.of(opening.measureIndex(), opening.staffIndex(), opening.staffCount());
                shortest.computeIfAbsent(key, unused -> new java.util.ArrayList<>()).addAll(owners);
            }
        }
        if (shortest.isEmpty()) return java.util.Set.of();

        var detached = new java.util.HashSet<Integer>();
        for (var column : source.detachedColumns()) {
            if (!column.usable() || column.owners().size() != 1 || column.source().members().size() != 1)
                continue;
            int owner = column.owners().get(0);
            if (ordinaryOpposedValue(notes.get(owner), 1)) {
                longer.add(owner);
                detached.add(owner);
            }
        }
        var confirmed = java.util.Collections.<ScoreNoteEvent>newSetFromMap(new java.util.IdentityHashMap<>());
        for (int owner : longer) {
            var note = notes.get(owner);
            if (note.stemDirection() == 0) continue;
            var key = java.util.List.of(note.measureIndex(), note.staffIndex(), note.staffCount());
            var parallel = shortest.getOrDefault(key, java.util.List.of());
            boolean independent = parallel.stream().map(notes::get).anyMatch(other ->
                    other.stemDirection() == -note.stemDirection()
                            && Math.abs(other.positionInMeasure() - note.positionInMeasure()) < .007f);
            if (!independent) continue;
            if (detached.contains(owner)) {
                // A detached eighth is corroborated by its physically retained quarter tie.
                var tail = notes.stream().filter(other -> other.measureIndex() == note.measureIndex()
                        && other.staffIndex() == note.staffIndex() && other.staffCount() == note.staffCount()
                        && other.stemDirection() == note.stemDirection() && ordinaryOpposedValue(other, 0)
                        && other.unbeamedDurationBeats() == 1 && other.tiedFromPrevious()
                        && other.staffStep() == note.staffStep() && other.clefBottomDiatonic() == note.clefBottomDiatonic()
                        && other.octaveShift() == note.octaveShift()
                        && other.positionInMeasure() - note.positionInMeasure() > .015f
                        && other.positionInMeasure() - note.positionInMeasure() < .20f).toList();
                if (tail.size() != 1) continue;
                confirmed.add(tail.get(0));
            }
            confirmed.add(note);
        }
        return confirmed;
    }

    // The moving voice controls spacing. Its next attack need not end a
    // simultaneous note on a distinct stem.
    private static double memberDuration(ScoreNoteEvent note, List<ScoreNoteEvent> notes,
            List<RhythmGroup> groups, int index, double repaired, float beats) {
        if (note.beamCount() < 1 || note.stemDirection() == 0 || !Float.isFinite(beats)
                || !ordinaryOpposedValue(note, note.beamCount())) return repaired;
        double written = writtenDurationBeats(note);
        if (written == repaired) return repaired;
        var group = groups.get(index);
        if (index + 1 == groups.size()) {
            // A regular spacing vote cannot lengthen a closing hook beyond
            // the bar when the printed chord already ends on the boundary.
            if (written < repaired && note.followingRestBeats() == 0
                    && group.writtenDuration() == written && group.notes.size() > 1
                    && group.notes.stream().allMatch(n -> ordinaryOpposedValue(n, note.beamCount())
                            && n.stemDirection() == note.stemDirection())
                    && Math.abs(beatInMeasure(note, notes, beats) + written - beats) < 1e-6)
                return written;
            return repaired;
        }
        if (written != 2 * repaired || group.notes.size() < 2 || note.followingRestBeats() != 0)
            return repaired;
        int moving = -note.stemDirection();
        int beams = note.beamCount() + 1;
        boolean paired = false;
        for (var other : group.notes) {
            if (other.stemDirection() == moving && ordinaryOpposedValue(other, beams)
                    && other.followingRestBeats() == 0 && other.staffStep() != note.staffStep())
                paired = true;
            else if (other.stemDirection() != note.stemDirection()
                    || !ordinaryOpposedValue(other, note.beamCount())) return repaired;
        }
        if (!paired) return repaired;
        for (var next : groups.get(index + 1).notes)
            if (next.stemDirection() != moving || !ordinaryOpposedValue(next, beams)
                    || next.leadingRestBeats() != 0) return repaired;
        return written;
    }

    private static boolean ordinaryOpposedValue(ScoreNoteEvent note, int beams) {
        return note.augmentationDots() == 0 && opposedRailMember(note, beams);
    }

    private static boolean opposedRailMember(ScoreNoteEvent note, int beams) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !grace(note) && !note.crossStaffBeam() && note.beamCount() == beams
                && note.tupletDivisor() == 1
                && NoteOrnament.tremoloBeams(note.articulations()) == 0;
    }

    public static boolean hasIndependentSustain(ScoreNoteEvent note) {
        return note != null
                && note.beamCount() == 0
                && note.unbeamedDurationBeats() >= ScoreNoteEvent.DURATION_HALF;
    }

    /** Mixed written values at one chord onset prove parallel voices on this stave.
     * Their quarter notes may overlap the other voice's eighth-note attacks too. */
    public static boolean hasIndependentDuration(
            ScoreNoteEvent note, List<ScoreNoteEvent> notes, float beats) {
        var accepted = AcceptedClock.find(note, notes, beats);
        if (accepted != null) return !accepted.written().grace();
        if (grandStaffPulsePlacement(note, beats) != null) return true;
        if (restPulse(note, beats) != null) return true;
        if (opposedPulse(note, beats) != null) return true;
        return hasIndependentDuration(note, notes)
                || note != null && notes != null && note.staffCount() == 2 && Float.isFinite(beats)
                        && ParallelTripletClock.provesIndependentCrossedVoices(
                                note, measureNotes(note, notes), beats);
    }

    public static boolean hasIndependentDuration(ScoreNoteEvent note, List<ScoreNoteEvent> notes) {
        if (hasIndependentSustain(note)) return true;
        if (note == null || notes == null) return false;
        // A physical opposed-stem beam carries one voice between staves. Faster
        // attacks on the destination stave do not shorten its written duration.
        if (note.crossStaffBeam() && CrossStaffBeamDetector.opposedSingleBeamValue(note))
            for (ScoreNoteEvent other : notes)
                if (other != note
                        && other.crossStaffBeam()
                        && CrossStaffBeamDetector.opposedSingleBeamPair(note, other)) return true;
        // Every check below is confined to this bar/staff. Reuse the session index
        // instead of rescanning the whole piece (including a nested all-note scan).
        TimingSession session = SESSION.get();
        return session == null
                ? ScoreWrittenVoiceClocks.uncachedIndependentDuration(note, measureVoice(note, notes))
                : session.independentDuration(note, notes);
    }

    /** Opposed head sides can place a printed pair farther apart than ordinary chord heads. */
    static final float CROSS_STAFF_SIXTEENTH_PAIR = .043f;

    private static float crossStaffOnsetTolerance(List<ScoreNoteEvent> phrase, double beats) {
        if (beats != 2 || phrase.size() != 16) return SAME_ONSET_POSITION;
        for (int i = 0; i < 8; i++) {
            var a = phrase.get(i * 2);
            var b = phrase.get(i * 2 + 1);
            var high = a.pageY() < b.pageY() ? a : b;
            var low = high == a ? b : a;
            boolean crossed = i % 4 == 1;
            if (high.crossStaffBeam() != crossed || low.crossStaffBeam()
                    || high.staffIndex() != (crossed ? 1 : 0) || low.staffIndex() != 1
                    || high.stemDirection() != 1 || low.stemDirection() != -1
                    || advanceDurationBeats(high) != .25 || advanceDurationBeats(low) != .25
                    || b.positionInMeasure() - a.positionInMeasure() > CROSS_STAFF_SIXTEENTH_PAIR
                    || i > 0 && a.positionInMeasure() - phrase.get(i * 2 - 2).positionInMeasure() < .065f)
                return SAME_ONSET_POSITION;
        }
        return CROSS_STAFF_SIXTEENTH_PAIR;
    }

    public static double absoluteBeat(
            ScoreNoteEvent note, List<ScoreNoteEvent> notes, float beatsPerMeasure) {
        if (note == null) return 0;
        double safeBeats = Math.max(.125, Math.min(128, beatsPerMeasure));
        return Math.max(0, note.measureIndex()) * safeBeats
                + beatInMeasure(note, notes, beatsPerMeasure);
    }

    /** Quarter-note beats encoded by flags/beams and one or two augmentation dots. */
    public static double writtenDurationBeats(ScoreNoteEvent note) {
        if (note == null) return Double.NaN;
        double base =
                ScoreRhythmGeometry.rhythmicBeamCount(note) > 0
                        ? 1.0 / (1 << ScoreRhythmGeometry.rhythmicBeamCount(note))
                        : note.unbeamedDurationBeats() > 0
                                ? note.unbeamedDurationBeats()
                                : note.augmentationDots() > 0 ? 1.0 : Double.NaN;
        if (!Double.isFinite(base)) return Double.NaN;
        return base * ScoreRhythmGeometry.dotMultiplier(note.augmentationDots()) * note.durationScale();
    }

    private record RepeatedRhythm(double onset, double duration) {}

    /** Two adjacent complete readings can repair a clipped secondary beam and opening rest. */
    private static RepeatedRhythm repeatedRhythm(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes, double beats) {
        if (target == null || notes == null || beats != 4 || target.staffCount() != 1) return null;
        var bar = measureVoice(target, notes);
        if (bar.size() < 5 || bar.size() > 16 || bar.get(0).leadingRestBeats() != 0
                || !bar.get(bar.size() - 1).tiedFromPrevious()) return null;
        int repairedIndex = -1;
        for (int offset = 1; offset <= 2; offset++) {
            var reference = measureVoice(target.measureIndex() + offset, target, notes);
            if (reference.size() != bar.size() || reference.get(0).leadingRestBeats() != .25f
                    || Math.abs(reference.get(0).positionInMeasure()
                            - bar.get(0).positionInMeasure()) > .035f) return null;
            double total = .25;
            int missingBeam = -1;
            for (int i = 0; i < bar.size(); i++) {
                var actual = bar.get(i);
                var model = reference.get(i);
                if (!metricalNote(actual) || !metricalNote(model)
                        || actual.tupletDivisor() != 1 || model.tupletDivisor() != 1
                        || actual.augmentationDots() != model.augmentationDots()
                        || actual.tiedFromPrevious() != model.tiedFromPrevious()
                        || actual.followingRestBeats() != 0 || model.followingRestBeats() != 0
                        || (i != 0 && (actual.leadingRestBeats() != 0 || model.leadingRestBeats() != 0)))
                    return null;
                double value = writtenDurationBeats(model);
                if (actual.beamCount() != model.beamCount() || writtenDurationBeats(actual) != value) {
                    if (missingBeam >= 0 || actual.beamCount() != 1 || model.beamCount() != 2
                            || writtenDurationBeats(actual) != .5 || value != .25) return null;
                    missingBeam = i;
                }
                if (i > 0) {
                    float gap = actual.positionInMeasure() - bar.get(i - 1).positionInMeasure();
                    float referenceGap = model.positionInMeasure() - reference.get(i - 1).positionInMeasure();
                    if (gap < .04f || Math.abs(gap - referenceGap) > .015f) return null;
                }
                total += value;
            }
            if (missingBeam < 0 || Math.abs(total - beats) > .001
                    || offset == 2 && repairedIndex != missingBeam) return null;
            repairedIndex = missingBeam;
        }
        double onset = .25;
        for (int i = 0; i < bar.size(); i++) {
            var note = bar.get(i);
            double duration = i == repairedIndex ? .25 : writtenDurationBeats(note);
            if (note.equals(target)) return new RepeatedRhythm(onset, duration);
            onset += duration;
        }
        return null;
    }

    // A vocal pickup may enter against the last sixteenth of a tied hold. The
    // independent accompaniment must double the held pitch and both closing
    // attacks, leaving the opposed stem as the only unshared attack.
    static double opposedPickup(ScoreNoteEvent target, List<ScoreNoteEvent> notes) {
        var voice = measureVoice(target, notes);
        if (voice.size() != 4) return Double.NaN;
        var hold = voice.get(0);
        var pickup = voice.get(1);
        var first = voice.get(2);
        var last = voice.get(3);
        if (!plainHeldQuarter(hold) || hold.stemDirection() != -1
                || !pickupSixteenth(pickup, 1) || !pickupSixteenth(first, -1) || !pickupSixteenth(last, -1)
                || pickup.positionInMeasure() < .45f || last.positionInMeasure() < .72f
                || hold.positionInMeasure() > .20f || first.staffStep() == last.staffStep())
            return Double.NaN;
        float lead = first.positionInMeasure() - pickup.positionInMeasure();
        float tail = last.positionInMeasure() - first.positionInMeasure();
        if (!(lead > .06f && tail > .06f && lead > .65f * tail && tail > .65f * lead))
            return Double.NaN;
        boolean held = false, doubledFirst = false, doubledLast = false;
        for (var n : measureNotes(target, notes)) {
            if (n.staffCount() != 3) return Double.NaN;
            if (n.staffIndex() != 1) continue;
            if (n.stemDirection() < 0 && n.positionInMeasure() < pickup.positionInMeasure() - .04f)
                continue;
            if (n.stemDirection() != 1) return Double.NaN;
            if (Math.abs(n.positionInMeasure() - hold.positionInMeasure()) <= .025f
                    && plainHeldQuarter(n)) {
                if (sameWrittenPitch(n, hold)) {
                    if (held) return Double.NaN;
                    held = true;
                }
            } else if (pickupSixteenth(n, 1)) {
                if (!doubledFirst && Math.abs(n.positionInMeasure() - first.positionInMeasure()) <= .025f
                        && sameWrittenPitch(n, first)) doubledFirst = true;
                else if (!doubledLast && Math.abs(n.positionInMeasure() - last.positionInMeasure()) <= .025f
                        && sameWrittenPitch(n, last)) doubledLast = true;
                else return Double.NaN;
            } else return Double.NaN;
        }
        if (!held || !doubledFirst || !doubledLast) return Double.NaN;
        return target == pickup ? 1.25 : target == first ? 1.5 : target == last ? 1.75 : Double.NaN;
    }

    private static boolean sameWrittenPitch(ScoreNoteEvent a, ScoreNoteEvent b) {
        return a.clefBottomDiatonic() == b.clefBottomDiatonic() && a.staffStep() == b.staffStep()
                && a.writtenAccidental() == b.writtenAccidental() && a.octaveShift() == b.octaveShift();
    }

    private static boolean plainHeldQuarter(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.tiedFromPrevious() && n.beamCount() == 0 && n.augmentationDots() == 1
                && n.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0 && n.tupletDivisor() == 1
                && n.tupletNormalNotes() == 1 && n.boundaryTies() == 0 && n.articulations() == 0
                && n.harmonicSemitones() == 0 && n.openStringTouch() == null && !n.crossStaffBeam();
    }

    private static boolean pickupSixteenth(ScoreNoteEvent n, int stem) {
        return ordinarySharedVoiceValue(n) && n.beamCount() == 2 && n.augmentationDots() == 0
                && n.stemDirection() == stem && n.tupletNormalNotes() == 1
                && n.harmonicSemitones() == 0 && n.openStringTouch() == null;
    }


    private record SharedFlagPlacement(double onset, double duration) {}

    /** The dotted eighth closes grandStaffPulse triple time while its shared sixteenth begins the last pulse. */
    private static SharedFlagPlacement sharedClosingFlagClock(ScoreNoteEvent target,
            List<ScoreNoteEvent> notes, double beats) {
        if (target == null || notes == null || beats != 2.25 || target.staffCount() != 2
                || target.staffIndex() != 0 || target.positionInMeasure() < .60f
                || !ordinarySharedVoiceValue(target)) return null;
        var voice = measureVoice(target, notes);
        for (var flag : voice) {
            float position = flag.positionInMeasure();
            if (position < .60f || position > .74f || flag.beamCount() != 1 || flag.stemDirection() != -1
                    || flag.augmentationDots() != 1 || flag.staffStep() < -5 || flag.staffStep() > -3
                    || !ordinarySharedVoiceValue(flag)) continue;
            ScoreNoteEvent shared = null, following = null;
            for (var beam : voice) {
                if (beam.beamCount() != 2 || beam.stemDirection() != 1 || beam.augmentationDots() != 0
                        || !ordinarySharedVoiceValue(beam)) continue;
                float spacing = beam.positionInMeasure() - position;
                if (spacing == 0 && beam.pageY() == flag.pageY() && beam.staffStep() == flag.staffStep()
                        && beam.clefBottomDiatonic() == flag.clefBottomDiatonic()
                        && beam.writtenAccidental() == flag.writtenAccidental()
                        && beam.octaveShift() == flag.octaveShift()) shared = beam;
                if (spacing >= .07f && spacing <= .16f
                        && (following == null || beam.positionInMeasure() < following.positionInMeasure()))
                    following = beam;
            }
            if (shared == null || following == null) continue;
            double start = beats - advanceDurationBeats(flag);
            if (target == flag || target == shared) return new SharedFlagPlacement(start, advanceDurationBeats(target));
            if (target == following) return new SharedFlagPlacement(start + advanceDurationBeats(shared), .25);
        }
        return null;
    }

    private static boolean ordinarySharedVoiceValue(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() > 0 && note.unbeamedDurationBeats() == 0 && note.tupletDivisor() == 1
                && !note.crossStaffBeam() && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0
                && !note.tiedFromPrevious() && note.boundaryTies() == 0 && note.articulations() == 0;
    }

    static List<ScoreNoteEvent> measureVoice(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes) {
        return measureVoice(target.measureIndex(), target, notes);
    }

    static List<ScoreNoteEvent> measureVoice(
            int measureIndex, ScoreNoteEvent target, List<ScoreNoteEvent> notes) {
        TimingSession session = SESSION.get();
        if (session != null)
            return session.index(notes)
                    .voices
                    .getOrDefault(
                            new MeasureStaffKey(
                                    measureIndex,
                                    target.staffIndex(),
                                    target.staffCount()),
                            List.of());
        List<ScoreNoteEvent> voice = new ArrayList<>();
        for (ScoreNoteEvent note : notes)
            if (note != null
                    && note.measureIndex() == measureIndex
                    && note.staffIndex() == target.staffIndex()
                    && note.staffCount() == target.staffCount()) voice.add(note);
        voice.sort(
                Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)
                        .thenComparingInt(ScoreNoteEvent::staffStep));
        return voice;
    }

    static List<ScoreNoteEvent> measureNotes(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes) {
        TimingSession session = SESSION.get();
        if (session != null)
            return session.index(notes)
                    .measures
                    .getOrDefault(
                            new MeasureKey(target.measureIndex(), target.staffCount()), List.of());
        List<ScoreNoteEvent> result = new ArrayList<>();
        for (ScoreNoteEvent note : notes)
            if (note != null
                    && note.measureIndex() == target.measureIndex()
                    && note.staffCount() == target.staffCount()) result.add(note);
        return result;
    }

    private static java.util.Map<ScoreNoteEvent, ScoreNoteEvent> printedChordColumns(
            ScorePageInterpretation score) {
        if (score.beamSource().groups().isEmpty() && score.clockContextSource().voiceGroups().isEmpty()) return java.util.Map.of();
        var result = new java.util.IdentityHashMap<ScoreNoteEvent, ScoreNoteEvent>();
        var notes = score.notes();
        for (var group : score.beamSource().resolve().groups()) {
            for (var column : group.columns()) {
                if (!column.usable() || column.owners().size() < 2
                        || column.owners().size() != column.source().members().size()) continue;
                var first = notes.get(column.owners().get(0));
                if (first.kind() != ScoreNoteEvent.Kind.PITCHED || first.beamCount() < 1
                        || grace(first) || first.crossStaffBeam()) continue;
                boolean compatible = true;
                // One shared shaft may be detected on only one head. Unknown
                // directions cannot override a conflict between known stems.
                int direction = first.stemDirection();
                for (int i : column.owners()) {
                    var member = notes.get(i);
                    if (member.measureIndex() != first.measureIndex()
                            || member.staffIndex() != first.staffIndex()
                            || member.staffCount() != first.staffCount()
                            || member.kind() != first.kind()
                            || member.stemDirection() != direction && (first.staffCount() != 1
                                    || direction != 0 && member.stemDirection() != 0)
                            || member.leadingRestBeats() != first.leadingRestBeats()
                            || member.followingRestBeats() != first.followingRestBeats()
                            || writtenDurationBeats(member) != writtenDurationBeats(first)
                            || grace(member) || member.crossStaffBeam()) {
                        compatible = false;
                        break;
                    }
                    if (direction == 0) direction = member.stemDirection();
                }
                if (compatible)
                    for (int i : column.owners()) result.put(notes.get(i), first);
            }
        }
        return result;
    }

    private static java.util.Map<ScoreNoteEvent, ScoreNoteEvent> attackChordColumns(
            ScorePageInterpretation score, java.util.Map<ScoreNoteEvent, ScoreNoteEvent> printed) {
        if (score.clockContextSource().voiceGroups().isEmpty()) return printed;
        var result = new java.util.IdentityHashMap<ScoreNoteEvent, ScoreNoteEvent>(printed);
        var notes = score.notes();
        for (var chord : score.clockContextSource().voiceGroups()) {
            if (chord.kind() != ScoreClockContextSource.GroupKind.ATTACK_CHORD
                    || chord.status() != ScoreClockContextSource.Status.SOURCE_PREMISE
                    || !PrintedBeamSource.CHORD_CONTACT_ROUTE.equals(chord.sourceRoute())
                    || chord.noteIndices().size() < 2) continue;
            var members = chord.noteIndices().stream().map(notes::get).toList();
            if (members.stream().anyMatch(n -> result.containsKey(n) || grace(n)
                    || n.measureIndex() != chord.measure() || n.staffIndex() != chord.staff()
                    || n.staffCount() != chord.staffs())) continue;
            for (var n : members) result.put(n, members.get(0));
        }
        return result;
    }

    static List<RhythmGroup> attackRhythmGroups(List<ScoreNoteEvent> voice) {
        var session = SESSION.get();
        if (session == null || session.attackChordColumns == session.printedChordColumns)
            return rhythmGroups(voice);
        var cached = session.attackGroups.get(voice);
        if (cached != null) return cached;
        var groups = ScoreWrittenAttackClock.buildRhythmGroups(voice, session.attackChordColumns);
        if (session.attackGroups.size() >= 8192) session.attackGroups.clear();
        session.attackGroups.put(voice, groups);
        return groups;
    }

    static List<RhythmGroup> rhythmGroups(List<ScoreNoteEvent> voice) {
        TimingSession session = SESSION.get();
        return session == null ? ScoreWrittenAttackClock.buildRhythmGroups(voice) : session.groups(voice);
    }

    static boolean hasImplicitDottedTriplet(
            ScoreNoteEvent note, List<ScoreNoteEvent> notes, float beats) {
        if (grace(note) || note.beamCount() == 0 || note.tupletDivisor() != 1) return false;
        List<RhythmGroup> groups = rhythmGroups(measureVoice(note, notes));
        return ScoreRhythmGeometry.implicitDottedTripletDurations(groups, beats) != null;
    }

    /**
     * The first measure on a new printed system can retain clef/key/time-signature width.
     * Learn that shared horizontal shift from the page's systems and remove only the header;
     * extra distance beyond it remains available for a real leading rest.
     */
    static float systemHeaderShift(ScoreNoteEvent target, List<ScoreNoteEvent> allNotes) {
        TimingSession session = SESSION.get();
        StaffKey staffKey = new StaffKey(target.staffIndex(), target.staffCount());
        if (session != null) {
            var profiles =
                    session.systemProfiles.computeIfAbsent(
                            allNotes, ignored -> new java.util.HashMap<>());
            SystemProfile profile = profiles.get(staffKey);
            if (profile == null) {
                profile =
                        ScoreSystemGeometry.systemProfile(
                                session.index(allNotes).staves.getOrDefault(staffKey, List.of()), allNotes);
                profiles.put(staffKey, profile);
            }
            return profile.openingMeasures().contains(target.measureIndex()) ? profile.shift() : 0;
        }
        List<ScoreNoteEvent> sameStaff = new ArrayList<>();
        for (ScoreNoteEvent note : allNotes)
            if (note != null
                    && note.staffIndex() == target.staffIndex()
                    && note.staffCount() == target.staffCount()
                    && Float.isFinite(note.positionInMeasure())
                    && Float.isFinite(note.pageY())) sameStaff.add(note);
        sameStaff.sort(
                Comparator.comparingInt(ScoreNoteEvent::measureIndex)
                        .thenComparingDouble(ScoreNoteEvent::positionInMeasure));
        SystemProfile profile = ScoreSystemGeometry.systemProfile(sameStaff, allNotes);
        return profile.openingMeasures().contains(target.measureIndex()) ? profile.shift() : 0;
    }

    /** Lower-quartile first-note position estimates normal barline padding without allowing
     * measures that genuinely begin with rests to pull the learned inset to the right. */
    static float learnedLeadingInset(ScoreNoteEvent target, List<ScoreNoteEvent> allNotes) {
        TimingSession session = SESSION.get();
        StaffKey key = new StaffKey(target.staffIndex(), target.staffCount());
        if (session != null) {
            Float cached = session.leadingInset(allNotes, key);
            if (cached != null) return cached;
            session.leadingInsetCalculations++;
        }
        List<ScoreNoteEvent> sameStaff;
        if (session == null) {
            sameStaff = new ArrayList<>();
            for (ScoreNoteEvent note : allNotes)
                if (note != null
                        && note.staffIndex() == target.staffIndex()
                        && note.staffCount() == target.staffCount()
                        && Float.isFinite(note.positionInMeasure())) sameStaff.add(note);
            sameStaff.sort(
                    Comparator.comparingInt(ScoreNoteEvent::measureIndex)
                            .thenComparingDouble(ScoreNoteEvent::positionInMeasure));
        } else sameStaff = session.index(allNotes).staves.getOrDefault(key, List.of());
        List<Float> firstPositions = new ArrayList<>();
        int previousMeasure = Integer.MIN_VALUE;
        for (ScoreNoteEvent note : sameStaff) {
            if (note.measureIndex() == previousMeasure) continue;
            firstPositions.add(note.positionInMeasure());
            previousMeasure = note.measureIndex();
        }
        if (firstPositions.isEmpty())
            return session == null ? Float.NaN : session.putLeadingInset(allNotes, key, Float.NaN);
        firstPositions.sort(Float::compare);
        float result = firstPositions.get((firstPositions.size() - 1) / 4);
        return session == null ? result : session.putLeadingInset(allNotes, key, result);
    }
}
