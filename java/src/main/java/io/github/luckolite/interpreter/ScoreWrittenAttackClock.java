// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.ScoreNoteTiming.RhythmGroup;
import java.util.ArrayList;
import java.util.List;

import static io.github.luckolite.interpreter.ScoreNoteTiming.CROSS_STAFF_ONSET_POSITION;
import static io.github.luckolite.interpreter.ScoreNoteTiming.SAME_ONSET_POSITION;
import static io.github.luckolite.interpreter.ScoreNoteTiming.MAX_ORDINARY_MEASURE_INSET;

/** Places written attacks within an independently timed voice. */
final class ScoreWrittenAttackClock {
    private ScoreWrittenAttackClock() {}

    /** A complete written tuplet cannot acquire internal rests from stretched x positions. */
    private static boolean isolatedTuplet(ScoreNoteEvent target, List<ScoreNoteEvent> voice,
            List<RhythmGroup> groups, double beats) {
        int count = target.tupletDivisor();
        if (count < 3 || count > 7 || target.staffCount() != 1 || target.beamCount() != 2
                || target.stemDirection() == 0 || voice.size() != count || groups.size() != count
                || count * ScoreNoteTiming.writtenDurationBeats(target) > beats + 1e-7) return false;
        float start = voice.get(0).positionInMeasure(), last = voice.get(count - 1).positionInMeasure();
        if (start > MAX_ORDINARY_MEASURE_INSET && Math.abs(start + last - 1) > .1f) return false;
        float minimum = 1, maximum = 0;
        for (int i = 0; i < count; i++) {
            var n = voice.get(i);
            if (n.tupletDivisor() != count || n.tupletNormalNotes() != target.tupletNormalNotes()
                    || n.augmentationDots() != 0 || n.beamCount() != 2 || n.crossStaffBeam()
                    || n.stemDirection() != target.stemDirection() || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || ScoreNoteTiming.grace(n)
                    || ScoreNoteTiming.hasIndependentSustain(n) || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return false;
            if (i == 0) continue;
            float delta = n.positionInMeasure() - voice.get(i - 1).positionInMeasure();
            minimum = Math.min(minimum, delta);
            maximum = Math.max(maximum, delta);
        }
        return minimum > 0 && maximum <= minimum * 1.6f;
    }

    static double uncachedVoiceBeat(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes, double safeBeats) {
        List<ScoreNoteEvent> voice = ScoreNoteTiming.measureVoice(target, notes);
        double rail = ScoreNoteTiming.rapidRailOnset(target, voice, safeBeats);
        if (Double.isFinite(rail)) return rail;
        if (ScoreWrittenClockPolicy.KEEP_ANDROID_CLOCK_REPAIRS) {
            double unison = displacedUnisonOnset(target, voice, safeBeats);
            if (Double.isFinite(unison)) return unison;
        }
        double movingOnset = ScoreWrittenVoiceClocks.onsetUnderHeldTremolo(target, voice, safeBeats);
        if (Double.isFinite(movingOnset)) return movingOnset;
        double heldVoiceOnset = ScoreWrittenVoiceClocks.onsetBesideHold(target, voice, safeBeats);
        if (Double.isFinite(heldVoiceOnset)) return heldVoiceOnset;
        if (voice.size() >= 22 && target.beamCount() == 3) {
            double dense = denseRunOnset(target, voice, safeBeats);
            if (Double.isFinite(dense)) return dense;
        }
        List<RhythmGroup> groups = ScoreNoteTiming.attackRhythmGroups(voice);
        if (groups.isEmpty()) return ScoreNoteTiming.beatInMeasure(target, (float) safeBeats);
        double[] parallelClock = ScoreWrittenVoiceClocks.parallelWrittenClock(groups, safeBeats);
        if (parallelClock != null) {
            double onset = ScoreRhythmGeometry.leadingRest(groups);
            for (int i = 0; i < groups.size(); i++) {
                if (groups.get(i).contains(target)) return onset;
                onset += parallelClock[i] + ScoreRhythmGeometry.followingRest(groups.get(i));
            }
        }
        double pickupStart = openingPickupStart(target, notes, safeBeats);
        if (Double.isFinite(pickupStart)) {
            double onset = pickupStart;
            for (RhythmGroup group : groups) {
                if (group.contains(target)) return onset;
                onset += group.writtenDuration();
            }
        }
        // A half-note melody can overlap a short beamed tail in another voice on this same
        // staff. Its sounding length must not push that tail (or its tie) later in the bar.
        if (!ScoreNoteTiming.hasIndependentSustain(target)
                && groups.get(0).notes.stream().allMatch(ScoreNoteTiming::hasIndependentSustain)) {
            List<RhythmGroup> tail = ScoreWrittenClockPolicy.COLLECT_MUTABLE_TIMING_LISTS
                    ? groups.stream()
                            .filter(ScoreWrittenAttackClock::allNotesMove).collect(java.util.stream.Collectors.toList())
                    : groups.stream()
                            .filter(ScoreWrittenAttackClock::allNotesMove).toList();
            double[] written = tail.stream().mapToDouble(RhythmGroup::writtenDuration).toArray();
            boolean printedTail = ScoreRhythmGeometry.completePrintedRestRhythm(tail, safeBeats);
            double start =
                    printedTail
                            ? ScoreRhythmGeometry.leadingRest(tail)
                            : ScoreRhythmGeometry.contiguousTailRunStart(tail, written, safeBeats);
            if (Double.isFinite(start) && start < groups.get(0).writtenDuration() - .03125) {
                for (int i = 0; i < tail.size(); i++) {
                    if (tail.get(i).contains(target)) return start;
                    start += written[i] + (printedTail ? ScoreRhythmGeometry.followingRest(tail.get(i)) : 0);
                }
            }
        }
        double measuredLead = ScoreWrittenDurationRepair.measuredChordLead(groups, safeBeats);
        if (measuredLead > 0 || ScoreRhythmGeometry.completePrintedRestRhythm(groups, safeBeats)
                || ScoreWrittenVoiceClocks.sharedShortRestRhythm(target, notes, groups, safeBeats)
                || isolatedTuplet(target, voice, groups, safeBeats)
                || repeatedParallelChordClock(target, notes, groups, safeBeats)) {
            double onset = measuredLead > 0 ? measuredLead : ScoreRhythmGeometry.leadingRest(groups);
            for (RhythmGroup group : groups) {
                if (group.contains(target)) return onset;
                onset += group.writtenDuration() + ScoreRhythmGeometry.followingRest(group);
            }
        }
        double[] exactDotted = ScoreRhythmGeometry.implicitDottedTripletDurations(groups, safeBeats);
        if (exactDotted == null) exactDotted = ScoreRhythmGeometry.repeatedDottedSixteenths(groups, safeBeats);
        if (exactDotted != null) {
            double onset = 0;
            for (int i = 0; i < groups.size(); i++) {
                if (groups.get(i).contains(target)) return onset;
                onset += exactDotted[i];
            }
        }
        double[] durations = ScoreWrittenDurationRepair.stabilizedDurations(groups, safeBeats);
        double tailStart = ScoreRhythmGeometry.contiguousTailRunStart(groups, durations, safeBeats);
        if (Double.isFinite(tailStart)) {
            double onset = tailStart;
            for (int i = 0; i < groups.size(); i++) {
                if (groups.get(i).contains(target)) return onset;
                onset += durations[i];
            }
        }
        double grid = ScoreWrittenVoiceClocks.rhythmicGrid(voice);
        float systemHeaderShift = ScoreNoteTiming.systemHeaderShift(target, notes);
        float firstPosition = ScoreSystemGeometry.correctedSystemPosition(groups.get(0).position, systemHeaderShift);
        boolean startsAtBarline =
                ScoreWrittenVoiceClocks.startsAtBarline(target, notes, groups, durations, safeBeats, firstPosition);
        if (startsAtBarline || ScoreRhythmGeometry.leadingRest(groups) > 0) {
            double repaired = missingSlotOnset(target, groups, durations, safeBeats);
            if (Double.isFinite(repaired)) return repaired;
        }
        boolean overfillsMeasure = ScoreRhythmGeometry.overfillsMeasure(durations, safeBeats, target.staffCount() == 1);
        boolean fillsMeasure = !overfillsMeasure && ScoreRhythmGeometry.fillsMeasure(durations, safeBeats);
        double firstSpatial = ScoreRhythmGeometry.quantize(firstPosition * safeBeats, grid);
        boolean missingWrittenTime = ScoreRhythmGeometry.underDetectedMeasure(
                groups, durations, safeBeats, grid, systemHeaderShift, startsAtBarline, firstSpatial);
        double denseBeamPulse = missingWrittenTime && startsAtBarline
                ? ScoreRhythmGeometry.denseBeamPositionPerBeat(groups, durations) : Double.NaN;
        double positionPerBeat = Double.isFinite(denseBeamPulse) ? denseBeamPulse
                : ScoreRhythmGeometry.learnedPositionPerBeat(groups, durations, safeBeats);
        boolean underDetectedMeasure = missingWrittenTime && !Double.isFinite(denseBeamPulse);
        // The final note may sustain through the barline, but every remaining attack must
        // begin before it. Reserve the written intervals up to that final attack.
        double[] timeToLastAttack = new double[groups.size()];
        for (int index = groups.size() - 2; index >= 0; index--)
            timeToLastAttack[index] = durations[index] + timeToLastAttack[index + 1];
        // Keep the existing spacing when it fits. Otherwise subdivide the
        // written grid so a dense run does not create arbitrary fractional rests.
        double slot = Math.min(grid, safeBeats / groups.size());
        if (overfillsMeasure && slot > 0 && slot < grid) {
            for (int i = 0; i < groups.size(); i++) {
                double position = ScoreSystemGeometry.correctedSystemPosition(
                        groups.get(i).position, systemHeaderShift);
                if (startsAtBarline) position = Math.max(0, position - firstPosition);
                double at = ScoreRhythmGeometry.quantize(position * safeBeats, grid);
                if (at + (groups.size() - i - 1) * slot < safeBeats - 1e-8) continue;
                slot = grid;
                while (slot * groups.size() > safeBeats) slot *= .5;
                break;
            }
        }
        // A known opening rest has priority over empty space inferred from
        // engraving. Keep a finer reserve when the printed grid cannot fit.
        double reserveFloor = Math.min(slot, .0625);
        if (overfillsMeasure && slot == grid
                && ScoreRhythmGeometry.leadingRest(groups) + groups.size() * slot <= safeBeats)
            reserveFloor = slot;
        double previousOnset = 0, previousDuration = Double.NaN;
        double previousPosition = Double.NaN;
        for (int index = 0; index < groups.size(); index++) {
            RhythmGroup group = groups.get(index);
            double groupPosition = ScoreSystemGeometry.correctedSystemPosition(group.position, systemHeaderShift);
            double spatial = ScoreRhythmGeometry.quantize(groupPosition * safeBeats, grid);
            // Engraving padding shifts every note, not just the first one. Move the whole clock
            // to the barline so un-beamed notes do not begin late and then rush to catch up.
            // A genuine leading rest leaves startsAtBarline false and keeps its spatial onset.
            if (startsAtBarline) {
                // Remove the engraved left inset before quantizing. Quantizing the inset and
                // onset independently can erase one short-rest slot when both land on opposite
                // sides of a grid midpoint.
                spatial = ScoreRhythmGeometry.quantize(Math.max(0, groupPosition - firstPosition) * safeBeats, grid);
            }
            // An optically incomplete bar can still have a confidently read leading rest.
            double leading = ScoreRhythmGeometry.leadingRest(groups);
            double onset = index == 0 && leading < safeBeats ? Math.max(spatial, leading) : spatial;
            // A read leading rest already accounts for its silence. Small
            // engraving insets must not add a second, invented rest slot.
            if (index == 0
                    && leading > 0
                    && leading < safeBeats
                    && spatial - leading <= safeBeats * MAX_ORDINARY_MEASURE_INSET) onset = leading;
            if (index > 0 && Double.isFinite(previousDuration)) {
                double writtenRest = ScoreRhythmGeometry.followingRest(groups.get(index - 1));
                // A rest between attacks must leave room for the later written notes in this
                // measure. A misplaced whole-rest glyph cannot move them beyond the barline.
                if (writtenRest > 0
                        && previousOnset + previousDuration + writtenRest + timeToLastAttack[index]
                                >= safeBeats - .001) writtenRest = 0;
                double predicted = previousOnset + previousDuration + writtenRest;
                double positionGap =
                        Double.isFinite(previousPosition)
                                ? groupPosition - previousPosition
                                : Double.POSITIVE_INFINITY;
                double expectedPositionGap = previousDuration * positionPerBeat;
                double restBeats =
                        !fillsMeasure && writtenRest <= 0
                                ? ScoreRhythmGeometry.inferredShortRest(
                                        positionGap, previousDuration, positionPerBeat, grid)
                                : 0;
                boolean clearWrittenRest =
                        restBeats > 0 && predicted + restBeats <= safeBeats + grid * .5;
                // Once the symbols account for the complete measure, the horizontal engraving is
                // no longer timing evidence: every bar has the same beat count whether a publisher
                // draws it narrow, wide, or under a slur. In an incomplete optical measure, keep
                // geometry only for a conspicuously large gap that can represent a written rest.
                if (overfillsMeasure) {
                    // Corrupt values used to advance past beat four and then fall back to a
                    // smaller spatial onset. ActiveScoreNotes consequently treated distinct
                    // notes across the bar as one giant chord. In an overfull optical measure,
                    // symbol durations are self-contradictory, so geometry is the safer clock;
                    // retain strict reading order even when quantization lands twice on a slot.
                    onset = Math.max(spatial, previousOnset + slot);
                } else if (writtenRest > 0) onset = predicted;
                else if (underDetectedMeasure) onset = Math.max(predicted, spatial);
                else if (clearWrittenRest) onset = predicted + restBeats;
                else if (predicted < safeBeats
                        && (fillsMeasure
                                || spatial < predicted
                                || positionGap <= 0
                                || positionGap <= Math.max(.075, expectedPositionGap * 1.8)))
                    onset = predicted;

                // Every group is sorted in printed reading order. Conflicting dot/beam evidence
                // must never make a later group move backwards and merge several attacks into a
                // giant chord. If the clock is already at the bar's edge, share the remaining
                // fraction between this and the still-unvisited groups rather than crossing it.
                if (onset <= previousOnset) {
                    double remainingSlots = groups.size() - index + 1.0;
                    double separation =
                            Math.min(
                                    grid,
                                    Math.max(.001, (safeBeats - previousOnset) / remainingSlots));
                    onset = previousOnset + separation;
                }
            }
            // A sustained sound may cross a barline. A new attack belongs to
            // its printed bar. Use the coarsest available subdivision for a
            // late attack without moving it onto the preceding one.
            int remaining = groups.size() - index;
            double reserve = reserveFloor;
            if (reserveFloor < grid && onset >= safeBeats - 1e-8) {
                reserve = grid;
                while (reserve > reserveFloor && safeBeats - remaining * reserve <= previousOnset)
                    reserve *= .5;
            }
            onset = Math.min(onset, safeBeats - remaining * reserve);
            if (group.contains(target)) return onset;
            previousOnset = onset;
            previousDuration = durations[index];
            previousPosition = groupPosition;
        }
        return ScoreNoteTiming.beatInMeasure(target, (float) safeBeats);
    }

    /**
     * A short bar can be only one fast note shy of complete. Use the distance between
     * surviving attacks, excluding the engraving margins. Accept a gap only if every
     * interval agrees with the same subdivision and all the missing time is accounted
     * for inside the bar. A partial tail alone is not evidence for an interior rest.
     */
    private static double missingSlotOnset(
            ScoreNoteEvent target, List<RhythmGroup> groups, double[] durations, double beats) {
        int last = groups.size() - 1;
        if (last < 3) return Double.NaN;
        double leading = ScoreRhythmGeometry.leadingRest(groups);
        double written = leading;
        double unit = Double.POSITIVE_INFINITY;
        for (double duration : durations) {
            written += duration;
            unit = Math.min(unit, duration);
        }
        if (!(written < beats && unit > 0 && unit <= .5)) return Double.NaN;
        double span = beats - leading - durations[last]
                - ScoreRhythmGeometry.followingRest(groups.get(last));
        double width = groups.get(last).position - groups.get(0).position;
        if (!(span > 0 && width >= .8 * span / beats && width <= 1.2 * span / beats))
            return Double.NaN;

        double onset = leading;
        double result = Double.NaN;
        // Trust a local gap only when the cumulative clock also stays within half a
        // subdivision of the ink. This rejects a succession of small spacing errors.
        double unitsPerWidth = span / width;
        int intact = 0;
        int singleGaps = 0;
        boolean uncertain = false;
        double maxPhase = 0;
        double maxOrdinaryError = 0;
        for (int i = 0; i <= last; i++) {
            var group = groups.get(i);
            if (group.hasTuplet() || group.hasReliableLongDuration()
                    || durations[i] != group.writtenDuration()) return Double.NaN;
            if (group.contains(target)) result = onset;
            double step = durations[i] + ScoreRhythmGeometry.followingRest(group);
            if (i < last) {
                double distance = groups.get(i + 1).position - group.position;
                double extra = (distance * unitsPerWidth - step) / unit;
                double elapsed = (groups.get(i + 1).position - groups.get(0).position) * unitsPerWidth;
                long slots = Math.round(extra);
                // Opposite engraving offsets can exaggerate one gap. In that case
                // require a tighter fit to the beat grid across the entire voice.
                if (Math.abs(extra - slots) > .4) {
                    uncertain = true;
                    slots = Math.round((elapsed + leading - onset - step) / unit);
                    if (slots < 1) return Double.NaN;
                }
                if (slots < 0 || slots > 3 || Math.abs(extra - slots) > .6)
                    return Double.NaN;
                if (slots == 0) {
                    intact++;
                    maxOrdinaryError = Math.max(maxOrdinaryError, Math.abs(extra));
                }
                if (slots == 1) singleGaps++;
                step += slots * unit;
                maxPhase = Math.max(maxPhase, Math.abs(onset + step - leading - elapsed) / unit);
                if (maxPhase > (uncertain ? .38 : .5))
                    return Double.NaN;
            }
            onset += step;
        }
        // A stretched run ending in silence can resemble a single missing
        // attack. Require ordinary intervals to corroborate a borderline gap.
        if (uncertain && maxOrdinaryError > .30) return Double.NaN;
        // Two double intervals can corroborate a single intact interval.
        boolean supported = intact >= 2 || (intact == 1 && singleGaps >= 2);
        return supported && intact < last && Math.abs(onset - beats) < .001
                ? result : Double.NaN;
    }

    /** Opposed unison stems can put written simultaneous heads side by side. */
    static double displacedUnisonOnset(
            ScoreNoteEvent target, List<ScoreNoteEvent> voice, double beats) {
        if (beats != 4 || target.staffCount() != 2 || voice.size() != 10) return Double.NaN;
        var moving = new ArrayList<ScoreNoteEvent>(8);
        var held = new ArrayList<ScoreNoteEvent>(2);
        for (var note : voice) {
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(note) || note.crossStaffBeam() || note.tupletDivisor() != 1
                    || note.augmentationDots() != 0 || note.tiedFromPrevious() || note.boundaryTies() != 0
                    || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0) return Double.NaN;
            if (note.beamCount() == 1 && note.unbeamedDurationBeats() == 0 && note.stemDirection() == 1)
                moving.add(note);
            else if (note.beamCount() == 0 && note.unbeamedDurationBeats() == 2 && note.stemDirection() == -1)
                held.add(note);
            else return Double.NaN;
        }
        if (moving.size() != 8 || held.size() != 2) return Double.NaN;
        if (moving.get(0).positionInMeasure() > .18f || moving.get(7).positionInMeasure() < .8f)
            return Double.NaN;
        for (int i = 1; i < moving.size(); i++)
            if (moving.get(i).positionInMeasure() - moving.get(i - 1).positionInMeasure()
                    <= SAME_ONSET_POSITION) return Double.NaN;
        float half = moving.get(4).positionInMeasure() - moving.get(0).positionInMeasure();
        if (half < .35f || half > .65f) return Double.NaN;
        for (int i = 0; i < 2; i++) {
            var eighth = moving.get(i * 4);
            var sustain = held.get(i);
            float step = moving.get(i * 4 + 1).positionInMeasure() - eighth.positionInMeasure();
            float inset = sustain.positionInMeasure() - eighth.positionInMeasure();
            if (inset < step * .2f || inset > step * .7f
                    || sustain.staffStep() != eighth.staffStep()
                    || sustain.clefBottomDiatonic() != eighth.clefBottomDiatonic()
                    || sustain.writtenAccidental() != eighth.writtenAccidental()
                    || Math.abs(sustain.pageY() - eighth.pageY()) > .003f)
                return Double.NaN;
        }
        int index = moving.indexOf(target);
        if (index >= 0) return index * .5;
        index = held.indexOf(target);
        return index >= 0 ? index * 2 : Double.NaN;
    }

    /** Groups are read-only after assembly; reuse them only for an unchanged session snapshot. */
    /** Nearby two-staff chord patterns can prove an opening when detection shifts the bar edge. */
    private static boolean repeatedParallelChordClock(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes, List<RhythmGroup> groups, double beats) {
        if (target.staffCount() != 2 || target.measureIndex() < 2 || groups.size() != 2
                || groups.get(0).position <= MAX_ORDINARY_MEASURE_INSET
                || groups.get(0).position > .21f) return false;
        double first = ScoreWrittenVoiceClocks.uniformLiteralDuration(groups.get(0));
        double last = ScoreWrittenVoiceClocks.uniformLiteralDuration(groups.get(1));
        if (!Double.isFinite(first + last) || first + last >= beats - .25) return false;
        ScoreNoteEvent opposite = null;
        for (var note : ScoreNoteTiming.measureNotes(target, notes)) {
            if (note.staffIndex() != target.staffIndex() && !ScoreNoteTiming.grace(note)) {
                opposite = note;
                break;
            }
        }
        if (opposite == null
                || !parallelChordPair(groups, ScoreNoteTiming.rhythmGroups(ScoreNoteTiming.measureVoice(opposite, notes)), first, last))
            return false;
        int anchors = 0;
        for (int bar = target.measureIndex() - 1; bar >= Math.max(0, target.measureIndex() - 3); bar--) {
            var near = ScoreNoteTiming.rhythmGroups(ScoreNoteTiming.measureVoice(bar, target, notes));
            var other = ScoreNoteTiming.rhythmGroups(ScoreNoteTiming.measureVoice(bar, opposite, notes));
            if (!parallelChordPair(near, other, first, last)) continue;
            if (near.get(0).position <= MAX_ORDINARY_MEASURE_INSET
                    && other.get(0).position <= MAX_ORDINARY_MEASURE_INSET && ++anchors == 2)
                return true;
        }
        return false;
    }

    private static boolean parallelChordPair(
            List<RhythmGroup> left, List<RhythmGroup> right, double first, double last) {
        if (left.size() != 2 || right.size() != 2
                || left.get(0).position > .21f || right.get(0).position > .21f
                || left.get(1).position < .55f || right.get(1).position < .55f
                || ScoreRhythmGeometry.leadingRest(left) != 0 || ScoreRhythmGeometry.leadingRest(right) != 0) return false;
        for (int i = 0; i < 2; i++) {
            var one = left.get(i);
            var two = right.get(i);
            double duration = i == 0 ? first : last;
            if (Math.abs(one.position - two.position) > CROSS_STAFF_ONSET_POSITION
                    || one.notes.size() + two.notes.size() < 3
                    || !(Math.abs(ScoreWrittenVoiceClocks.uniformLiteralDuration(one) - duration) < .001)
                    || !(Math.abs(ScoreWrittenVoiceClocks.uniformLiteralDuration(two) - duration) < .001)) return false;
        }
        return true;
    }

    // A sequence of mixed flags can close the bar even when the usual chord radius
    // spans several attacks. Demand a complete written clock and a coherent spacing
    // model. Never infer silence, split an opposing voice or absorb an isolated gap.
    record RapidRail(double beats, java.util.Map<ScoreNoteEvent, Double> onsets) {}

    static java.util.Map<ScoreNoteEvent, Double> rapidRail(List<ScoreNoteEvent> voice, double beats) {
        double first = voice.get(0).positionInMeasure();
        if (first > ScoreNoteTiming.MAX_LEARNABLE_MEASURE_INSET
                || voice.get(voice.size() - 1).positionInMeasure() - first < .48)
            return java.util.Map.of();
        int rapid = 0;
        for (var n : voice) {
            if (n.tupletDivisor() != 1 || n.crossStaffBeam() || n.compactOpening()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || n.beamCount() != ScoreRhythmGeometry.rhythmicBeamCount(n))
                return java.util.Map.of();
            if (n.beamCount() >= 3) rapid++;
        }
        if (rapid < 6) return java.util.Map.of();
        double[] onsets = new double[voice.size()];
        double time = 0, previous = first;
        double displacedValue = 0, displacedWidth = 0;
        // Compare widest to narrowest normalized column, allowing proportional,
        // square-root (engraved), or equal spacing but no mixture within the bar.
        double min = Double.POSITIVE_INFINITY, minRoot = min, minEqual = min;
        double max = 0, maxRoot = 0, maxEqual = 0;
        for (int i = 0; i < voice.size();) {
            var attack = voice.get(i);
            double x = attack.positionInMeasure();
            double value = ScoreNoteTiming.writtenDurationBeats(attack);
            double lead = attack.leadingRestBeats(), rest = attack.followingRestBeats();
            int end = i + 1;
            while (end < voice.size()) {
                var next = voice.get(end);
                double dx = next.positionInMeasure() - x;
                if (dx > 0) {
                    double gap = end + 1 < voice.size()
                            ? voice.get(end + 1).positionInMeasure() - x : x - previous;
                    // A final second has no following column. An earlier second of
                    // the same value can confirm its offset after a shorter note.
                    boolean repeated = end + 1 == voice.size() && value == displacedValue
                            && Math.abs(dx - displacedWidth) <= .1 * displacedWidth;
                    if (value != ScoreNoteTiming.writtenDurationBeats(next)
                            || end != i + 1 || !repeated && dx > .28 * gap || dx > SAME_ONSET_POSITION
                            || Math.abs(next.staffStep() - attack.staffStep()) != 1) break;
                    displacedValue = value;
                    displacedWidth = dx;
                }
                if (attack.stemDirection() * next.stemDirection() != 1 || attack.staffStep() == next.staffStep()
                        || value != ScoreNoteTiming.writtenDurationBeats(next)
                        || lead != next.leadingRestBeats() && lead > 0 && next.leadingRestBeats() > 0
                        || rest != next.followingRestBeats() && rest > 0 && next.followingRestBeats() > 0)
                    return java.util.Map.of();
                lead = Math.max(lead, next.leadingRestBeats());
                rest = Math.max(rest, next.followingRestBeats());
                end++;
            }
            if (i > 0 && lead > 0 || !Double.isFinite(value)) return java.util.Map.of();
            time += lead;
            java.util.Arrays.fill(onsets, i, end, time);
            time += value + rest;
            if (end < voice.size()) {
                double width = voice.get(end).positionInMeasure() - x;
                double linear = width / (value + rest);
                double root = width / (Math.sqrt(value) + Math.sqrt(rest));
                double equal = rest == 0 ? width : width / 2;
                min = Math.min(min, linear);
                max = Math.max(max, linear);
                minRoot = Math.min(minRoot, root);
                maxRoot = Math.max(maxRoot, root);
                minEqual = Math.min(minEqual, equal);
                maxEqual = Math.max(maxEqual, equal);
            }
            previous = x;
            i = end;
        }
        if (time != beats || max > 1.9 * min && maxRoot > 1.9 * minRoot && maxEqual > 1.9 * minEqual)
            return java.util.Map.of();
        var clock = new java.util.IdentityHashMap<ScoreNoteEvent, Double>();
        for (int i = 0; i < voice.size(); i++) clock.put(voice.get(i), onsets[i]);
        return clock;
    }

    // The fixed chord tolerance can exceed a whole pulse in a rapid passage.
    // Require a complete column grid before treating nearby attacks as distinct.
    static double completeRapidOnset(
            ScoreNoteEvent target, List<ScoreNoteEvent> voice, double beats) {
        int beams = target.beamCount();
        int pulse = 1 << beams;
        int slots = (int) (beats * pulse);
        if (slots < 16 || slots != beats * pulse || voice.size() < slots) return Double.NaN;
        double first = voice.get(0).positionInMeasure();
        if (first > .07) return Double.NaN;
        double width = .34 / slots;
        double column = first;
        int index = -1, selected = -1, quarters = 0;
        ScoreNoteEvent attack = null, held = null;
        for (var note : voice) {
            if (note.tupletDivisor() != 1 || note.crossStaffBeam() || note.compactOpening()
                    || note.leadingRestBeats() > 0 || note.followingRestBeats() > 0)
                return Double.NaN;
            double x = note.positionInMeasure();
            if (index < 0 || x - column > width) {
                if (index >= 0 && attack == null) return Double.NaN;
                column = x;
                index++;
                attack = held = null;
            }
            if (note.beamCount() == beams && ScoreNoteTiming.writtenDurationBeats(note) == 1. / pulse) {
                if (attack != null && x - column > .25 / slots
                        && (Math.abs(attack.staffStep() - note.staffStep()) != 1
                                || attack.stemDirection() * note.stemDirection() != 1)) return Double.NaN;
                if (attack == null) attack = note;
            } else if (note.beamCount() == 0 && index % pulse == 0 && held == null
                    && x == column && ScoreNoteTiming.writtenDurationBeats(note) == 1.) {
                held = note;
                quarters++;
            } else return Double.NaN;
            if (held != null && attack != null && held.stemDirection() * attack.stemDirection() != -1)
                return Double.NaN;
            if (note == target) selected = index;
        }
        if (selected < 0 || index != slots - 1 || attack == null || column - first < .78 * index / slots
                || quarters != 0 && quarters != beats) return Double.NaN;
        double scale = index / (column - first);
        index = -1;
        for (var note : voice) {
            double x = note.positionInMeasure();
            if (index >= 0 && x - column <= width) continue;
            index++;
            if (Math.abs((x - first) * scale - index) > .28) return Double.NaN;
            column = x;
        }
        return (double) selected / pulse;
    }

    // Fast runs can have neighboring columns inside the normal chord tolerance.
    // Test complete and trailing-silence interpretations before inferring any gaps.
    private static double denseRunOnset(
            ScoreNoteEvent target, List<ScoreNoteEvent> voice, double beats) {
        int slots = (int) (beats * 8);
        if (slots < 24 || slots != beats * 8 || voice.size() < slots - 2) return Double.NaN;
        float first = voice.get(0).positionInMeasure();
        if (first > .05f) return Double.NaN;
        double chordWidth = .25 / slots;
        double column = first;
        int count = 0;
        double targetColumn = Double.NaN;
        for (ScoreNoteEvent note : voice) {
            if (note.beamCount() != 3 || note.tupletDivisor() != 1
                    || note.crossStaffBeam() || note.compactOpening()
                    || note.leadingRestBeats() > 0 || note.followingRestBeats() > 0
                    || ScoreNoteTiming.writtenDurationBeats(note) != .125) return Double.NaN;
            double x = note.positionInMeasure();
            if (count == 0 || x - column > chordWidth) {
                column = x;
                count++;
            }
            if (note == target) targetColumn = column;
        }
        if (count < slots - 2 || count > slots || column - first < .78) return Double.NaN;
        for (int span = count - 1; span < slots; span++) {
            double scale = span / (column - first);
            int previous = -1;
            double start = first;
            boolean valid = true;
            for (ScoreNoteEvent note : voice) {
                double x = note.positionInMeasure();
                if (previous >= 0 && x - start <= chordWidth) continue;
                double position = (x - first) * scale;
                int index = (int) Math.round(position);
                if (index <= previous || Math.abs(position - index) > .46
                        || (previous >= 0 && Math.round((x - start) * scale) != index - previous)) {
                    valid = false;
                    break;
                }
                start = x;
                previous = index;
            }
            if (valid && Double.isFinite(targetColumn))
                return Math.rint((targetColumn - first) * scale) / 8;
        }
        return Double.NaN;
    }

    /** A long, single line of rapid attacks can be narrower than the chord tolerance. */
    private static float groupingTolerance(List<ScoreNoteEvent> voice) {
        if (voice.size() < 32) return SAME_ONSET_POSITION;
        double average = (voice.get(voice.size() - 1).positionInMeasure()
                - voice.get(0).positionInMeasure()) / (voice.size() - 1);
        if (!(average > 0 && average < 1.3 * SAME_ONSET_POSITION)) return SAME_ONSET_POSITION;
        // Exclude apparent gaps when estimating the ordinary spacing. Otherwise the
        // very omissions being repaired can make adjacent short attacks look coincident.
        double sum = 0;
        int count = 0;
        for (int i = 1; i < voice.size(); i++) {
            double gap = voice.get(i).positionInMeasure() - voice.get(i - 1).positionInMeasure();
            if (gap < 1.5 * average) {
                sum += gap;
                count++;
            }
        }
        if (count < voice.size() * .75) return SAME_ONSET_POSITION;
        average = sum / count;
        int exceptions = 0;
        for (int i = 0; i < voice.size(); i++) {
            var note = voice.get(i);
            if (note.beamCount() != 3) exceptions++;
            if (note.tupletDivisor() != 1 || note.crossStaffBeam()
                    || note.beamCount() < 2 || exceptions > 1)
                return SAME_ONSET_POSITION;
            if (i == 0) continue;
            double gap = (note.positionInMeasure() - voice.get(i - 1).positionInMeasure()) / average;
            // A wider gap can span two or three slots. Either way the heads
            // are separate. Leave the slot count to the whole-bar timing check.
            if (!(gap >= .68 && gap <= 3.5 && (gap <= 1.4 || gap >= 1.55)))
                return SAME_ONSET_POSITION;
        }
        return (float) (average * .5);
    }

    static List<RhythmGroup> buildRhythmGroups(List<ScoreNoteEvent> voice) {
        return buildRhythmGroups(voice, java.util.Map.of());
    }

    static List<RhythmGroup> buildRhythmGroups(List<ScoreNoteEvent> voice,
            java.util.Map<ScoreNoteEvent, ScoreNoteEvent> printedChordColumns) {
        List<RhythmGroup> groups = new ArrayList<>();
        ScoreNoteEvent previous = null;
        float ordinary = groupingTolerance(voice);
        for (ScoreNoteEvent note : voice) {
            RhythmGroup group = groups.isEmpty() ? null : groups.get(groups.size() - 1);
            float tolerance = ScoreWrittenClockPolicy.KEEP_ANDROID_CLOCK_REPAIRS
                    && note.isDensePrintedTuplet() ? .002f : ordinary;
            // A resolved physical column joins adjacent members even when the
            // photo has displaced one head beyond the ordinary x tolerance.
            var column = printedChordColumns.get(note);
            boolean samePrintedAttack = column != null && previous != null
                    && column == printedChordColumns.get(previous);
            if (group == null || note.positionInMeasure() - group.position > tolerance && !samePrintedAttack) {
                group = new RhythmGroup(note.positionInMeasure());
                groups.add(group);
            }
            group.add(note);
            previous = note;
        }
        return groups;
    }

    private static double openingPickupStart(
            ScoreNoteEvent target, List<ScoreNoteEvent> notes, double beats) {
        if (!target.compactOpening()) return Double.NaN;
        List<ScoreNoteEvent> opening = ScoreWrittenClockPolicy.COLLECT_MUTABLE_TIMING_LISTS
                    ? ScoreNoteTiming.measureNotes(target, notes).stream()
                        .filter(ScoreWrittenAttackClock::isMetrical).collect(java.util.stream.Collectors.toList())
                    : ScoreNoteTiming.measureNotes(target, notes).stream()
                        .filter(ScoreWrittenAttackClock::isMetrical).toList();
        if (opening.isEmpty()
                || opening.stream()
                        .anyMatch(
                                n ->
                                        !n.compactOpening()
                                                || n.leadingRestBeats() > 0
                                                || n.followingRestBeats() > 0
                                                || n.tiedFromPrevious())) return Double.NaN;
        double span = 0;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (ScoreNoteEvent note : opening) {
            if (!seen.add(note.staffIndex() + ":" + note.staffCount())) continue;
            double voice = 0;
            for (RhythmGroup group : ScoreNoteTiming.rhythmGroups(ScoreNoteTiming.measureVoice(note, opening))) {
                double duration = group.writtenDuration();
                if (!Double.isFinite(duration) || duration <= 0) return Double.NaN;
                voice += duration;
            }
            // Every printed part must account for the same pickup span. Otherwise an omitted
            // rest or a separate voice still needs resolving before changing the shared clock.
            if (span > 0 && Math.abs(span - voice) > .0001) return Double.NaN;
            span = voice;
        }
        return span > 0 && span < beats - .0001 ? beats - span : Double.NaN;
    }

    private static boolean allNotesMove(RhythmGroup group) {
        return group.notes.stream().noneMatch(ScoreNoteTiming::hasIndependentSustain);
    }

    private static boolean isMetrical(ScoreNoteEvent note) {
        return !ScoreNoteTiming.grace(note);
    }
}
