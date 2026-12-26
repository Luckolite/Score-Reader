// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Rank disagreements between independent optical readings. No score is changed here. */
final class PitchContextReview {
    private PitchContextReview() {}

    /** Positive favours the second reading. Zero retains the dispute for optical review. */
    record Flag(int measureIndex, int staffIndex, int sourceNoteIndex, int retryNoteIndex,
            int step, int retryStep, int preference) {}

    private record Lane(int bar, int staff) {}
    private record Head(int index, ScoreNoteEvent note) {}

    private static Map<Lane, List<Head>> lanes(ScorePageInterpretation page) {
        var result = new HashMap<Lane, List<Head>>();
        for (int i = 0; i < page.notes().size(); i++) {
            var n = page.notes().get(i);
            if (n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()
                    || n.staffIndex() < 0 || n.staffIndex() >= n.staffCount()) continue;
            result.computeIfAbsent(new Lane(n.measureIndex(), n.staffIndex()), k -> new ArrayList<>())
                    .add(new Head(i, n));
        }
        for (var line : result.values())
            line.sort(Comparator.comparingDouble(h -> h.note.positionInMeasure()));
        return result;
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.crossStaffBeam() && !n.tiedFromPrevious() && n.boundaryTies() == 0
                && n.harmonicSemitones() == 0 && n.openStringTouch() == null
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && !ScoreNoteTiming.grace(n) && Double.isFinite(ScoreNoteTiming.writtenDurationBeats(n));
    }

    // Ambiguous chords, shared heads and near unisons cannot identify a sole owner.
    private static int match(ScoreNoteEvent target, List<Head> line) {
        int result = -1;
        for (int i = 0; i < line.size(); i++) {
            var n = line.get(i).note;
            if (Math.abs(n.positionInMeasure() - target.positionInMeasure()) > .025f) continue;
            if (result >= 0) return -1;
            result = i;
        }
        return result;
    }

    private static boolean sameAttack(ScoreNoteEvent a, ScoreNoteEvent b) {
        return plain(a) && plain(b) && a.staffCount() == b.staffCount()
                && Math.abs(a.positionInMeasure() - b.positionInMeasure()) <= .025f
                && Math.abs(a.pageY() - b.pageY()) <= .003f
                && a.clefBottomDiatonic() == b.clefBottomDiatonic() && a.octaveShift() == b.octaveShift()
                && a.articulations() == b.articulations() && a.stemDirection() == b.stemDirection()
                && a.beamCount() == b.beamCount() && a.augmentationDots() == b.augmentationDots()
                && a.unbeamedDurationBeats() == b.unbeamedDurationBeats()
                && a.tupletDivisor() == b.tupletDivisor() && a.tupletNormalNotes() == b.tupletNormalNotes()
                && a.leadingRestBeats() == b.leadingRestBeats() && a.followingRestBeats() == b.followingRestBeats();
    }

    private static boolean freeOfCarry(List<Head> line, int i, int first, int second) {
        for (int j = 0; j < i; j++) {
            var prior = line.get(j).note;
            if (prior.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && (prior.staffStep() == first || prior.staffStep() == second)) return false;
        }
        return i + 1 >= line.size() || !line.get(i + 1).note.tiedFromPrevious();
    }

    // A changed staff, chord or competing voice can make melodic intervals meaningless.
    private static boolean stable(List<Head> a, List<Head> b, int dispute) {
        if (a == null || b == null || a.size() != b.size() || a.size() < 3 || a.size() > 128) return false;
        int stem = 0;
        for (int j = 0; j < a.size(); j++) {
            var x = a.get(j).note;
            var y = b.get(j).note;
            if (!sameAttack(x, y) || j != dispute && x.staffStep() != y.staffStep()
                    || x.clefBottomDiatonic() != a.get(0).note.clefBottomDiatonic()
                    || x.staffCount() != a.get(0).note.staffCount()
                    || x.octaveShift() != a.get(0).note.octaveShift()
                    || x.followingRestBeats() > 0 || x.leadingRestBeats() > 0
                    || j > 0 && (x.positionInMeasure() - a.get(j - 1).note.positionInMeasure() < .025f
                            || y.positionInMeasure() - b.get(j - 1).note.positionInMeasure() < .025f)) return false;
            if (x.stemDirection() != 0) {
                if (stem != 0 && x.stemDirection() != stem) return false;
                stem = x.stemDirection();
            }
        }
        return true;
    }

    // Only a stepwise bridge can corroborate a figure. Leaps and chromatic motion incur no penalty.
    private static boolean bridge(int before, int current, int after) {
        return Math.abs(current - before) == 1 && current - before == after - current;
    }

    private static int motif(List<Head> line, List<Head> peer, int i, ScoreNoteEvent retry, int fifths) {
        if (line.size() < 4 || peer.size() != line.size()) return 0;
        int anchor = i == 0 ? 1 : 0;
        var a = line.get(anchor).note;
        var p = peer.get(anchor).note;
        int shift = a.staffStep() - p.staffStep();
        boolean tonal = fifths != Integer.MIN_VALUE && a.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN;
        int semitones = tonal ? pitch(a, fifths) - pitch(p, fifths) : 0;
        for (int j = 0; j < line.size(); j++) {
            var n = line.get(j).note;
            var ref = peer.get(j).note;
            if (n.staffCount() != ref.staffCount() || n.clefBottomDiatonic() != ref.clefBottomDiatonic()
                    || n.octaveShift() != ref.octaveShift()
                    || Math.abs(n.positionInMeasure() - ref.positionInMeasure()) > .03f
                    || Math.abs(ScoreNoteTiming.writtenDurationBeats(n)
                            - ScoreNoteTiming.writtenDurationBeats(ref)) > .001) return 0;
            if (j == i) continue;
            if (n.staffStep() - ref.staffStep() != shift
                    || tonal && pitch(n, fifths) - pitch(ref, fifths) != semitones) return 0;
        }
        var ref = peer.get(i).note;
        for (var option : new ScoreNoteEvent[] {line.get(i).note, retry})
            if (option.staffStep() - ref.staffStep() == shift
                    && (!tonal || pitch(option, fifths) - pitch(ref, fifths) == semitones))
                return option == retry ? 1 : -1;
        return 0;
    }

    private static int pitch(ScoreNoteEvent n, int fifths) {
        return ScoreTiePitchGuard.writtenMidi(n.diatonicPitchIdentity(), n.writtenAccidental(), fifths);
    }

    static List<Flag> rank(ScorePageInterpretation primary, ScorePageInterpretation retry) {
        if (primary == null || retry == null || primary.measures().size() != retry.measures().size()
                || primary.firstMeasureNumber() != retry.firstMeasureNumber()
                || primary.openingPickup() != retry.openingPickup()
                || !primary.keyChanges().equals(retry.keyChanges())
                || !primary.meterChanges().equals(retry.meterChanges())) return List.of();
        var first = lanes(primary);
        var second = lanes(retry);
        var blocked = new java.util.HashSet<Lane>();
        for (var page : new ScorePageInterpretation[] {primary, retry})
            for (var rest : page.rests()) blocked.add(new Lane(rest.measureIndex(), rest.staffIndex()));
        int bars = primary.measures().size();
        boolean[] boundary = new boolean[bars];
        int[] key = new int[bars];
        java.util.Arrays.fill(key, Integer.MIN_VALUE);
        for (var change : primary.keyChanges()) {
            if (change.measureIndex() >= bars || boundary[change.measureIndex()]) return List.of();
            key[change.measureIndex()] = change.fifths();
            boundary[change.measureIndex()] = true;
        }
        for (int i = 1; i < bars; i++) if (!boundary[i]) key[i] = key[i - 1];
        for (var meter : primary.meterChanges())
            if (meter.measureIndex() < bars) boundary[meter.measureIndex()] = true;
        var result = new ArrayList<Flag>();
        for (var entry : first.entrySet()) {
            var lane = entry.getKey();
            int m = lane.bar;
            var line = entry.getValue();
            var other = second.get(lane);
            if (other == null || line.size() > 128 || other.size() > 128) continue;
            var region = primary.measures().get(m);
            var peerRegion = retry.measures().get(m);
            if (Math.abs(region.left() - peerRegion.left()) > .045f
                    || Math.abs(region.right() - peerRegion.right()) > .045f
                    || Math.abs(region.top() - peerRegion.top()) > .045f
                    || Math.abs(region.bottom() - peerRegion.bottom()) > .045f) continue;
            for (int i = 0; i < line.size(); i++) {
                var source = line.get(i);
                var n = source.note;
                int j = match(n, other);
                if (j < 0) continue;
                var replacement = other.get(j);
                var candidate = replacement.note;
                if (Math.abs(n.staffStep() - candidate.staffStep()) != 1 || !sameAttack(n, candidate)
                        || match(candidate, line) != i
                        || !freeOfCarry(line, i, n.staffStep(), candidate.staffStep())
                        || !freeOfCarry(other, j, n.staffStep(), candidate.staffStep())) continue;
                int preference = 0;
                if (i == j && !blocked.contains(lane) && stable(line, other, i)
                        && !(m == 0 && primary.openingPickup()) && region.cadenceQuarterBeats() == 0) {
                    for (int d : new int[] {-1, 1}) {
                        int bar = m + d;
                        if (bar < 0 || bar >= bars || boundary[Math.max(bar, m)]
                                || bar == 0 && primary.openingPickup()
                                || primary.measures().get(bar).cadenceQuarterBeats() != 0) continue;
                        var peer = new Lane(bar, lane.staff);
                        if (!blocked.contains(peer) && stable(first.get(peer), second.get(peer), -1))
                            preference += motif(line, first.get(peer), i, candidate, key[m]);
                    }
                    if (preference != 0 && i > 0 && i + 1 < line.size()) {
                        int before = line.get(i - 1).note.staffStep();
                        int after = line.get(i + 1).note.staffStep();
                        if (bridge(before, n.staffStep(), after)) preference = preference < 0 ? preference - 1 : 0;
                        if (bridge(before, candidate.staffStep(), after)) preference = preference > 0 ? preference + 1 : 0;
                    }
                }
                result.add(new Flag(m, lane.staff, source.index, replacement.index, n.staffStep(),
                        candidate.staffStep(), preference));
            }
        }
        result.sort(Comparator.comparingInt((Flag f) -> -Math.abs(f.preference))
                .thenComparingInt(Flag::sourceNoteIndex));
        return List.copyOf(result);
    }
}
