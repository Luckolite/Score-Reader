// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Objects;

/** Compare rhythm alternatives only after optical and page correspondence checks. */
final class MusicalContextReview {
    private MusicalContextReview() {}

    record Evidence(int support, int conflicts) {
        boolean safe() { return conflicts == 0; }
        boolean favoursRetry() { return safe() && support > 0; }
    }

    private static final Evidence REJECT = new Evidence(0, 1);

    private record Lane(int bar, int staff) {}

    private static final class Phrase {
        final ArrayList<ScoreNoteEvent> first = new ArrayList<>();
        final ArrayList<ScoreNoteEvent> next = new ArrayList<>();
        boolean changed;
        boolean ambiguous;

        void add(ScoreNoteEvent a, ScoreNoteEvent b) {
            if (!first.isEmpty()) {
                int last = first.size() - 1;
                if (a.positionInMeasure() - first.get(last).positionInMeasure() < .018f
                        || b.positionInMeasure() - next.get(last).positionInMeasure() < .018f
                        || a.staffCount() != first.get(last).staffCount()
                        || a.clefBottomDiatonic() != first.get(last).clefBottomDiatonic()) ambiguous = true;
            }
            if (a.tiedFromPrevious() || a.boundaryTies() != 0 || a.crossStaffBeam()
                    || a.leadingRestBeats() > 0 || a.followingRestBeats() > 0
                    || a.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(a)
                    || a.visualSize() == ScoreNoteEvent.VisualSize.CUE
                    || !Double.isFinite(duration(a)) || !Double.isFinite(duration(b))) ambiguous = true;
            changed |= a.beamCount() != b.beamCount() || a.augmentationDots() != b.augmentationDots()
                    || a.unbeamedDurationBeats() != b.unbeamedDurationBeats();
            first.add(a);
            next.add(b);
        }
    }

    private static double duration(ScoreNoteEvent n) {
        return ScoreNoteTiming.writtenDurationBeats(n);
    }

    // Chromatic notes, dissonance and leaps are never reasons to change pitch or staff.
    private static boolean sameOwner(ScoreNoteEvent a, ScoreNoteEvent b) {
        return a.measureIndex() == b.measureIndex() && a.staffIndex() == b.staffIndex()
                && a.staffCount() == b.staffCount() && a.kind() == b.kind()
                && a.staffStep() == b.staffStep() && a.clefBottomDiatonic() == b.clefBottomDiatonic()
                && a.writtenAccidental() == b.writtenAccidental() && a.octaveShift() == b.octaveShift()
                && a.harmonicSemitones() == b.harmonicSemitones() && a.visualSize() == b.visualSize()
                && Objects.equals(a.openStringTouch(), b.openStringTouch())
                && a.tiedFromPrevious() == b.tiedFromPrevious() && a.boundaryTies() == b.boundaryTies()
                && a.crossStaffBeam() == b.crossStaffBeam() && a.stemDirection() == b.stemDirection()
                && a.articulations() == b.articulations() && a.compactOpening() == b.compactOpening()
                && a.leadingRestBeats() == b.leadingRestBeats() && a.followingRestBeats() == b.followingRestBeats()
                && a.tupletDivisor() == b.tupletDivisor() && a.tupletNormalNotes() == b.tupletNormalNotes()
                && Math.abs(a.pageY() - b.pageY()) <= .012f
                && Math.abs(a.positionInMeasure() - b.positionInMeasure()) <= .04f;
    }

    // A peer must itself survive both reads. Neighboring voices vote only when
    // all attack columns align, and a repeated phrase must preserve each interval.
    private static int vote(Phrase target, Phrase peer, boolean repeated) {
        int size = target.first.size();
        if (peer == null || peer.changed || peer.ambiguous || peer.first.size() != size
                || size < (repeated ? 4 : 3)) return 0;
        boolean prior = true, alternate = true, innerChange = false;
        int shift = target.first.get(0).staffStep() - peer.first.get(0).staffStep();
        for (int i = 0; i < size; i++) {
            var a = target.first.get(i);
            var b = target.next.get(i);
            var ref = peer.first.get(i);
            float tolerance = repeated ? .03f : .012f;
            if (a.staffCount() != ref.staffCount()
                    || Math.abs(a.positionInMeasure() - ref.positionInMeasure()) > tolerance
                    || Math.abs(b.positionInMeasure() - peer.next.get(i).positionInMeasure()) > tolerance)
                return 0;
            if (repeated && (a.staffStep() - ref.staffStep() != shift
                    || a.clefBottomDiatonic() != ref.clefBottomDiatonic()
                    || a.octaveShift() != ref.octaveShift()
                    || a.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || ref.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)) return 0;
            prior &= Math.abs(duration(a) - duration(ref)) < .001;
            alternate &= Math.abs(duration(b) - duration(ref)) < .001;
            if (i + 1 < size && Math.abs(duration(a) - duration(b)) >= .001) innerChange = true;
        }
        return !innerChange || prior == alternate ? 0 : alternate ? 1 : -1;
    }

    static Evidence compare(ScorePageInterpretation primary, ScorePageInterpretation alternate) {
        if (primary == null || alternate == null || primary.notes().size() != alternate.notes().size()
                || primary.measures().size() != alternate.measures().size()
                || primary.openingPickup() != alternate.openingPickup()
                || !primary.keyChanges().equals(alternate.keyChanges())
                || !primary.meterChanges().equals(alternate.meterChanges())) return REJECT;
        var phrases = new HashMap<Lane, Phrase>();
        for (int i = 0; i < primary.notes().size(); i++) {
            var a = primary.notes().get(i);
            var b = alternate.notes().get(i);
            if (!sameOwner(a, b) || a.measureIndex() < 0 || a.measureIndex() >= primary.measures().size())
                return REJECT;
            var lane = new Lane(a.measureIndex(), a.staffIndex());
            phrases.computeIfAbsent(lane, ignored -> new Phrase()).add(a, b);
        }
        for (var score : new ScorePageInterpretation[] {primary, alternate}) {
            for (var rest : score.rests()) {
                var phrase = phrases.get(new Lane(rest.measureIndex(), rest.staffIndex()));
                if (phrase != null) phrase.ambiguous = true;
            }
        }
        boolean[] boundary = new boolean[primary.measures().size()];
        for (var key : primary.keyChanges())
            if (key.measureIndex() < boundary.length) boundary[key.measureIndex()] = true;
        for (var meter : primary.meterChanges())
            if (meter.measureIndex() < boundary.length) boundary[meter.measureIndex()] = true;
        int support = 0;
        boolean allAligned = true;
        for (var entry : phrases.entrySet()) {
            var phrase = entry.getValue();
            if (!phrase.changed) continue;
            var lane = entry.getKey();
            int bar = lane.bar();
            if (phrase.ambiguous || bar == 0 && primary.openingPickup()
                    || primary.measures().get(bar).cadenceQuarterBeats() != 0) return REJECT;
            boolean aligned = false;
            for (int delta : new int[] {-1, 1}) {
                int peer = vote(phrase, phrases.get(new Lane(bar, lane.staff() + delta)), false);
                if (peer < 0) return REJECT;
                if (peer > 0) aligned = true;
                int other = bar + delta;
                if (other < 0 || other >= boundary.length || boundary[Math.max(bar, other)]
                        || other == 0 && primary.openingPickup()
                        || primary.measures().get(other).cadenceQuarterBeats() != 0) continue;
                int motif = vote(phrase, phrases.get(new Lane(other, lane.staff())), true);
                if (motif < 0) return REJECT;
                support += motif;
            }
            if (aligned) support++;
            else allAligned = false;
        }
        return new Evidence(allAligned ? support : 0, 0);
    }
}
