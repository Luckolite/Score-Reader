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

    private record PrintedHead(int measure, int staff, int step) {}

    // Rejected reads can still disagree on which heads were printed. Never
    // substitute notes, infer an accidental or feed this into retry selection.
    static List<Integer> disputedHeads(ScorePageInterpretation primary, ScorePageInterpretation retry) {
        return disputedNotes(primary, retry, Integer.MIN_VALUE);
    }

    static List<Integer> disputedNotes(ScorePageInterpretation primary, ScorePageInterpretation retry, int openingKey) {
        if (primary == retry || primary == null || retry == null || primary.notes().isEmpty() || retry.notes().isEmpty()
                || primary.notes().size() > 1024 || retry.notes().size() > 1024
                || primary.measures().size() > 96 || primary.measures().size() != retry.measures().size()
                || primary.firstMeasureNumber() != retry.firstMeasureNumber()
                || primary.openingPickup() != retry.openingPickup()
                || !primary.meterChanges().equals(retry.meterChanges())) return List.of();
        int fifths = pageKey(primary, openingKey);
        boolean known = fifths >= -7 && fifths <= 7 && fifths == pageKey(retry, openingKey);
        if (!known && !primary.keyChanges().equals(retry.keyChanges())) return List.of();
        int count = primary.measures().size();
        for (int i = 0; i < count; i++) {
            var a = primary.measures().get(i);
            var b = retry.measures().get(i);
            if (a.cadenceQuarterBeats() != b.cadenceQuarterBeats()
                    || Math.abs(a.left() - b.left()) > .02f || Math.abs(a.right() - b.right()) > .02f
                    || Math.abs(a.top() - b.top()) > .03f || Math.abs(a.bottom() - b.bottom()) > .03f)
                return List.of();
        }
        var delta = new HashMap<PrintedHead, Integer>();
        for (var page : List.of(primary, retry)) {
            for (var n : page.notes()) {
                if (n.measureIndex() < 0 || n.measureIndex() >= count || n.staffIndex() < 0
                        || n.staffIndex() >= n.staffCount() || n.crossStaffBeam()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || ScoreNoteTiming.grace(n)) return List.of();
                if (page == retry && impossibleOpening(primary, retry, n)) continue;
                var key = new PrintedHead(n.measureIndex(), n.staffIndex(), n.staffStep());
                delta.merge(key, page == primary ? 1 : -1, Integer::sum);
            }
        }
        var measures = new java.util.TreeSet<Integer>();
        delta.forEach((key, balance) -> {
            if (balance != 0) measures.add(key.measure());
        });
        if (known) disputedMarks(primary, retry, fifths, measures);
        return List.copyOf(measures);
    }

    // A short meter can supply a false opening oval. A new untied whole
    // before the first attack cannot fit that bar, even as a separate voice.
    private static boolean impossibleOpening(ScorePageInterpretation first, ScorePageInterpretation retry,
            ScoreNoteEvent n) {
        if (n.measureIndex() != 0 || n.unbeamedDurationBeats() != 4 || n.beamCount() != 0
                || n.stemDirection() != 0 || n.tiedFromPrevious() || n.boundaryTies() != 0
                || retry.openingPickup() || retry.notes().size() != first.notes().size() + 1
                || retry.meterChanges().isEmpty() || retry.meterChanges().get(0).measureIndex() != 0
                || retry.meterChanges().get(0).quarterBeats() >= 4) return false;
        double x = n.positionInMeasure();
        return first.notes().stream().anyMatch(t -> t.measureIndex() == 0 && t.staffIndex() == n.staffIndex())
                && first.notes().stream().noneMatch(t -> t.measureIndex() == 0 && t.positionInMeasure() < x + .10)
                && retry.notes().stream().noneMatch(t -> t.measureIndex() == 0 && t != n
                        && t.positionInMeasure() < x + .10);
    }

    private record DotPair(ScoreNoteEvent first, ScoreNoteEvent second) {}

    // A restored clock can already have neutralized a weak dot. Only report
    // paired printed marks that still disagree musically after resolution.
    private static void disputedMarks(ScorePageInterpretation primary, ScorePageInterpretation retry,
            int key, java.util.Set<Integer> measures) {
        if (primary.meterChanges().size() != 1 || primary.meterChanges().get(0).measureIndex() != 0
                || primary.openingPickup() || primary.notes().size() > 384 || retry.notes().size() > 384) return;
        var first = lanes(primary);
        var second = lanes(retry);
        var dots = new ArrayList<DotPair>();
        for (var entry : first.entrySet()) {
            int m = entry.getKey().bar();
            if (measures.contains(m) || primary.measures().get(m).cadenceQuarterBeats() != 0) continue;
            var a = entry.getValue();
            var b = second.get(entry.getKey());
            if (!aligned(a, b)) continue;
            for (int i = 0; i < a.size(); i++) {
                var n = a.get(i).note();
                var t = b.get(i).note();
                if (n.writtenAccidental() != t.writtenAccidental()
                        && explicitOrClear(a, i, n) && explicitOrClear(b, i, t)
                        && pitch(n, key) != pitch(t, key)) {
                    measures.add(m);
                    break;
                }
                if (n.augmentationDots() != t.augmentationDots() && n.beamCount() == t.beamCount()
                        && n.beamCount() >= 2 && n.beamCount() <= 3 && dots.size() < 32)
                    dots.add(new DotPair(n, t));
            }
        }
        if (dots.isEmpty()) return;
        float span = primary.meterChanges().get(0).quarterBeats();
        double[] durations = new double[dots.size()];
        try (var session = ScoreNoteTiming.beginTimingSession(primary)) {
            for (int i = 0; i < dots.size(); i++)
                durations[i] = ScoreNoteTiming.resolvedWrittenDurationBeats(dots.get(i).first(), primary.notes(), span);
        }
        try (var session = ScoreNoteTiming.beginTimingSession(retry)) {
            for (int i = 0; i < dots.size(); i++) {
                var t = dots.get(i).second();
                double value = ScoreNoteTiming.resolvedWrittenDurationBeats(t, retry.notes(), span);
                if (value > 0 && durations[i] > 0 && Double.isFinite(value) && Double.isFinite(durations[i])
                        && Math.abs(value - durations[i]) > .001)
                    measures.add(t.measureIndex());
            }
        }
    }

    private static boolean explicitOrClear(List<Head> line, int i, ScoreNoteEvent n) {
        return n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || freeOfCarry(line, i, n.staffStep(), n.staffStep());
    }

    private static boolean aligned(List<Head> a, List<Head> b) {
        if (b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            var n = a.get(i).note();
            var t = b.get(i).note();
            if (n.staffStep() != t.staffStep() || n.staffCount() != t.staffCount()
                    || n.clefBottomDiatonic() != t.clefBottomDiatonic() || n.octaveShift() != t.octaveShift()
                    || n.tiedFromPrevious() || t.tiedFromPrevious() || n.boundaryTies() != 0 || t.boundaryTies() != 0
                    || n.tupletDivisor() != 1 || t.tupletDivisor() != 1
                    || Math.abs(n.positionInMeasure() - t.positionInMeasure()) > .018f
                    || Math.abs(n.pageY() - t.pageY()) > .009f) return false;
        }
        return true;
    }

    private static int pageKey(ScorePageInterpretation page, int openingKey) {
        var changes = page.keyChanges();
        if (changes.isEmpty()) return openingKey;
        return changes.size() == 1 && changes.get(0).measureIndex() == 0
                ? changes.get(0).fifths() : Integer.MIN_VALUE;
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
