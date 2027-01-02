// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Review evidence only. Horizontal order must never, by itself, move a note. */
final class RecognitionReview {
    private RecognitionReview() {}

    private record Attack(ScoreNoteEvent note, double beat) {
        float x() { return note.positionInMeasure(); }

        boolean sameColumn(ScoreNoteEvent n, double onset) {
            return x() == n.positionInMeasure() && beat == onset && note.staffIndex() == n.staffIndex()
                    && ScoreNoteTiming.writtenDurationBeats(note) == ScoreNoteTiming.writtenDurationBeats(n);
        }
    }

    private record Offset(Attack a, Attack b) {
        boolean repeats(Attack other, ScoreNoteEvent n, double onset) {
            return a.sameColumn(other.note(), other.beat()) && b.sameColumn(n, onset)
                    || b.sameColumn(other.note(), other.beat()) && a.sameColumn(n, onset);
        }
    }


    private record StemLane(int measure, int staff, int direction) {}
    private record StemAttack(float position, double onset, double duration, int beams) {}

    // Same-direction dense attacks often survive a mistaken subdivision guess.
    // Require an overfull written line as well as repeated sounding overlaps.
    private static boolean crowdedStemClock(List<StemAttack> notes, double span, boolean requireOverlap) {
        if (notes.size() < 12 || !Double.isFinite(span) || span <= 0) return false;
        notes.sort(Comparator.comparingDouble(StemAttack::position));
        int columns = 0, overlaps = 0, beamKinds = 0;
        double duration = 0;
        StemAttack last = null;
        for (var note : notes) {
            if (last != null) {
                if (note.position() - last.position() < .009f) continue;
                double release = note.onset() - last.onset();
                if (release > .01 && release < last.duration() - .05) overlaps++;
            }
            columns++;
            beamKinds |= 1 << note.beams();
            duration += note.duration();
            last = note;
        }
        return columns >= 12 && (!requireOverlap || overlaps >= 3) && Integer.bitCount(beamKinds) >= 2
                && duration > span + .24;
    }

    private static boolean supportedStemLane(ScoreNoteEvent note) {
        return note.stemDirection() != 0 && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && NoteOrnament.tremoloBeams(note.articulations()) == 0
                && !note.crossStaffBeam() && !note.tiedFromPrevious()
                && note.boundaryTies() == 0 && note.tupletDivisor() == 1
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0;
    }

    private static final class Conflicts {
        private final ScorePageInterpretation score;
        private Map<ScoreNoteEvent, GrandStaffPulseClock.Placement> cropped;
        private final List<List<Attack>> bars;
        private final int[] pairs;
        private final Offset[] offsets;
        private final boolean[] repeated;
        private final Map<StemLane, List<StemAttack>> stemLanes = new HashMap<>();

        private final List<ScoreNoteEvent> notes;
        private final java.util.function.IntToDoubleFunction span;

        Conflicts(ScorePageInterpretation score, java.util.function.IntToDoubleFunction span) {
            this.score = score;
            this.notes = score.notes();
            this.span = span;
            int count = score.measures().size();
            bars = new ArrayList<>(count);
            for (int i = 0; i < count; i++) bars.add(new ArrayList<>());
            pairs = new int[count];
            offsets = new Offset[count];
            repeated = new boolean[count];
        }

        void add(ScoreNoteEvent note, double onset) {
            int m = note.measureIndex();
            if (m < 0 || m >= pairs.length || pairs[m] >= 2 || !Double.isFinite(onset)
                    || !Double.isFinite(note.positionInMeasure()) || !metrical(note)) return;
            if (supportedStemLane(note)) {
                double value = ScoreNoteTiming.writtenDurationBeats(note);
                if (value > 0 && value <= 1) {
                    var lane = new StemLane(m, note.staffIndex(), note.stemDirection());
                    stemLanes.computeIfAbsent(lane, unused -> new ArrayList<>())
                            .add(new StemAttack(note.positionInMeasure(), onset, value, note.beamCount()));
                }
            }
            double x = note.positionInMeasure();
            var bar = bars.get(m);
            for (var other : bar) {
                double dx = x - other.x(), dt = onset - other.beat();
                boolean backwards = Math.abs(dx) > .05 && Math.abs(dt) > .124 && dx * dt < 0;
                boolean split = Math.abs(dx) <= .012 && Math.abs(dt) > .124;
                boolean collapsed = Math.abs(dx) >= .10 && Math.abs(dt) < .002;
                if (!backwards && !split && !collapsed) continue;
                if (collapsed && dt == 0 && m == pairs.length - 1 && span.applyAsDouble(m) == 4) {
                    // A displaced head can span a large fraction of a clipped bar.
                    // Require both voices to prove this exact simultaneous attack.
                    if (cropped == null) cropped = GrandStaffPulseClock.croppedAttacks(score);
                    var a = cropped.get(note);
                    var b = cropped.get(other.note());
                    if (a != null && b != null && a.onset() == onset && b.onset() == onset) continue;
                }
                if (collapsed && onset == 0 && other.beat() == 0
                        && provedDisplacedOpening(note, other.note())) continue;
                // One horizontal offset between simultaneous chords is one
                // disagreement, however many pairs of heads it generates.
                if (collapsed && dt == 0 && bar.size() <= 128 && note.staffIndex() != other.note().staffIndex()) {
                    if (pairs[m] == 0) offsets[m] = new Offset(other, new Attack(note, onset));
                    else if (offsets[m] != null && offsets[m].repeats(other, note, onset)) {
                        repeated[m] = true;
                        continue;
                    }
                }
                if (++pairs[m] == 2) return;
            }
            bar.add(new Attack(note, onset));
        }

        // A staff still sounding an earlier value at the disputed attack
        // supplies independent clock evidence. Never hide that warning.
        private boolean overlaps(int m) {
            var offset = offsets[m];
            for (var prior : bars.get(m)) {
                var n = prior.note();
                double dt = offset.a().beat() - prior.beat();
                if ((n.staffIndex() == offset.a().note().staffIndex() || n.staffIndex() == offset.b().note().staffIndex())
                        && dt > .01 && dt < ScoreNoteTiming.writtenDurationBeats(n) - .05) return true;
            }
            return false;
        }

        // Only exempt the specific downbeat pair proved by the written clock. A
        // later collapse or a disagreement on another staff still needs review.
        private boolean provedDisplacedOpening(ScoreNoteEvent a, ScoreNoteEvent b) {
            if (a.staffIndex() != b.staffIndex() || a.staffCount() != b.staffCount()
                    || (a.stemDirection() == 0) == (b.stemDirection() == 0)) return false;
            var held = a.stemDirection() == 0 ? a : b;
            if (held.unbeamedDurationBeats() != 4) return false;
            var moving = held == a ? b : a;
            double beats = span.applyAsDouble(held.measureIndex());
            if (beats != 4) return false;
            var voice = ScoreNoteTiming.measureVoice(held, notes);
            return ScoreWrittenVoiceClocks.onsetBesideFullBarHold(held, voice, beats) == 0
                    && ScoreWrittenVoiceClocks.onsetBesideFullBarHold(moving, voice, beats) == 0;
        }

        int[] indices() {
            stemLanes.forEach((lane, notes) -> {
                int measure = lane.measure();
                if (pairs[measure] < 2 && crowdedStemClock(notes, span.applyAsDouble(measure), true))
                    pairs[measure] = 2;
            });
            int[] result = new int[pairs.length];
            int size = 0;
            for (int m = 0; m < pairs.length; m++)
                if (pairs[m] >= 2 || repeated[m] && overlaps(m)) result[size++] = m;
            return Arrays.copyOf(result, size);
        }
    }

    private static boolean metrical(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() != ScoreNoteEvent.VisualSize.CUE && !ScoreNoteTiming.grace(note);
    }

    /** Reuse the final written clock when the adapter already owns the emitted events. */
    static int[] suspectMeasures(ScorePageInterpretation score, List<Map<String, Object>> events, double[] starts) {
        var conflicts = new Conflicts(score, m -> m + 1 < starts.length ? starts[m + 1] - starts[m] : 0);
        for (var e : events) {
            if (!(e.get("sourceNoteIndex") instanceof Number owner)) continue;
            int i = owner.intValue();
            if (i < 0 || i >= score.notes().size()) continue;
            var note = score.notes().get(i);
            int m = note.measureIndex();
            if (m < 0 || m >= starts.length || !(e.get("measureIndex") instanceof Number bar)
                    || bar.intValue() != m) continue;
            if (e.get("writtenPlacement") instanceof ScoreNoteTiming.WrittenPlacement placement) {
                if (placement.ordinal() < 0) conflicts.add(note, placement.onsetBeats());
            } else if (e.get("startBeat") instanceof Number start)
                conflicts.add(note, start.doubleValue() - starts[m]);
        }
        return conflicts.indices();
    }

    static int[] suspectMeasures(ScorePageInterpretation score, ScoreMeterChange initial) {
        float[] beats = measureSpans(score, initial);
        var conflicts = new Conflicts(score, m -> m < beats.length ? beats[m] : 0);
        try (var session = ScoreNoteTiming.beginTimingSession(score)) {
            boolean grace = score.notes().stream().anyMatch(ScoreNoteTiming::grace);
            for (var note : score.notes()) {
                int m = note.measureIndex();
                if (m < 0 || m >= beats.length || !metrical(note)) continue;
                if (grace) {
                    ScoreNoteTiming.writtenPlacement(note, score.notes(), beats[m])
                            .ifPresent(p -> conflicts.add(note, p.onsetBeats()));
                } else conflicts.add(note, ScoreNoteTiming.beatInMeasure(note, score.notes(), beats[m]));
            }
        }
        return conflicts.indices();
    }

    private static float[] measureSpans(ScorePageInterpretation score, ScoreMeterChange initial) {
        float[] beats = new float[score.measures().size()];
        for (var meter : score.meterChanges())
            if (meter.measureIndex() >= 0 && meter.measureIndex() < beats.length) beats[meter.measureIndex()] = meter.quarterBeats();
        float span = initial == null ? 4 : initial.quarterBeats();
        for (int m = 0; m < beats.length; m++) {
            if (beats[m] > 0) span = beats[m];
            int shortBar = score.measures().get(m).cadenceQuarterBeats();
            beats[m] = shortBar > 0 ? shortBar : span;
        }
        return beats;
    }

    // A second reading can be useful outside the opening piano system. Time and
    // horizontal spacing alone are never authority to rewrite a printed value.
    private record Lane(int bar, int staff) {}

    private static final class Line {
        final List<ScoreNoteEvent> attacks = new ArrayList<>();
        double beats;
        float last = -1;
        boolean ambiguous;

        void add(ScoreNoteEvent n) {
            double value = ScoreNoteTiming.writtenDurationBeats(n);
            if (!metrical(n) || !Double.isFinite(value) || value <= 0 || n.crossStaffBeam()
                    || n.leadingRestBeats() > 0 || n.followingRestBeats() > 0
                    || n.positionInMeasure() - last < .018f) ambiguous = true;
            last = n.positionInMeasure();
            attacks.add(n);
            beats += value;
        }
    }

    // Exclude chords, concurrent rests and unmeasured values. An overfull line
    // is a reason to inspect its original marks, never a reason to trim a note.
    private record Review(Map<Lane, Double> excess, boolean alignedConflict) {}

    private static Review inspect(ScorePageInterpretation score, ScoreMeterChange initial) {
        var lines = new HashMap<Lane, Line>();
        for (var n : score.notes()) {
            if (n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()
                    || n.staffIndex() < 0 || n.staffIndex() >= n.staffCount()) return new Review(Map.of(), false);
            var lane = new Lane(n.measureIndex(), n.staffIndex());
            lines.computeIfAbsent(lane, k -> new Line()).add(n);
        }
        for (var rest : score.rests()) lines.remove(new Lane(rest.measureIndex(), rest.staffIndex()));
        float[] spans = measureSpans(score, initial);
        var result = new HashMap<Lane, Double>();
        lines.forEach((lane, line) -> {
            int m = lane.bar();
            if (!line.ambiguous && line.attacks.size() >= 3 && !(m == 0 && score.openingPickup())
                    && score.measures().get(m).cadenceQuarterBeats() == 0
                    && line.beats > spans[m] + .001) result.put(lane, line.beats - spans[m]);
        });
        for (var lane : result.keySet()) {
            var target = lines.get(lane);
            if (target.attacks.get(0).staffCount() < 3) continue;
            int peers = 0;
            for (int direction : new int[] {-1, 1}) {
                for (int offset = 1; offset <= 2; offset++) {
                    var peer = lines.get(new Lane(lane.bar(), lane.staff() + direction * offset));
                    if (peer == null || peer.ambiguous || Math.abs(peer.beats - spans[lane.bar()]) > .001)
                        continue;
                    if (aligned(target.attacks, peer.attacks) && ++peers == 2)
                        return new Review(result, true);
                }
            }
        }
        return new Review(result, false);
    }

    static boolean needsDeepReview(ScorePageInterpretation score, ScoreMeterChange initial, int[] flags) {
        if (score == null || score.notes().size() < 6 || score.measures().size() < 2
                || !score.multiRestGroups().isEmpty()) return false;
        var review = inspect(score, initial);
        if (review.alignedConflict() || crowdedChords(score, initial)) return true;
        if ((flags == null || flags.length != 0) && flaggedDenseClock(score, initial, flags)) return true;
        var over = review.excess();
        if (over.isEmpty()) return false;
        int[] suspect = flags == null ? suspectMeasures(score, initial) : flags;
        for (var lane : over.keySet())
            if (Arrays.binarySearch(suspect, lane.bar()) >= 0) return true;
        return false;
    }

    private static boolean flaggedDenseClock(ScorePageInterpretation score,
            ScoreMeterChange initial, int[] flags) {
        float[] spans = measureSpans(score, initial);
        var lines = new HashMap<StemLane, List<StemAttack>>();
        for (var note : score.notes()) {
            int bar = note.measureIndex();
            if (bar < 0 || bar >= spans.length || flags != null && Arrays.binarySearch(flags, bar) < 0
                    || !metrical(note) || !supportedStemLane(note)) continue;
            double value = ScoreNoteTiming.writtenDurationBeats(note);
            if (!(value > 0 && value <= 1)) continue;
            var lane = new StemLane(bar, note.staffIndex(), note.stemDirection());
            lines.computeIfAbsent(lane, unused -> new ArrayList<>())
                    .add(new StemAttack(note.positionInMeasure(), Double.NaN, value, note.beamCount()));
        }
        for (var entry : lines.entrySet())
            if (crowdedStemClock(entry.getValue(), spans[entry.getKey().measure()], false)) return true;
        return false;
    }

    // A shared clock can hide a bad value by squeezing it into the bar.
    private static boolean aligned(List<ScoreNoteEvent> target, List<ScoreNoteEvent> peer) {
        if (target.size() != peer.size()) return false;
        for (int i = 0; i < target.size(); i++)
            if (target.get(i).staffCount() != peer.get(i).staffCount()
                    || Math.abs(target.get(i).positionInMeasure() - peer.get(i).positionInMeasure()) > .012f)
                return false;
        return true;
    }

    static boolean requestReview(ScorePageInterpretation score, ScoreMeterChange initial,
            int width, int pageIndex, int[] flags) {
        if (pageIndex <= 0 && width != 2048)
            return shouldRetry(score, initial, flags);
        return needsDeepReview(score, initial, flags);
    }

    // These readings come from the original pixels. A missing fit is not a clear pitch.
    record ReviewRequest(boolean rhythm, boolean denseRhythm, List<StaffGeometryReview.Flag> geometry,
            StaffGeometryReview.Pair pair, StaffGeometryReview.Pair single) {
        ReviewRequest(boolean rhythm, List<StaffGeometryReview.Flag> geometry, StaffGeometryReview.Pair pair) {
            this(rhythm, false, geometry, pair, null);
        }
        boolean partialRhythm() { return rhythm || denseRhythm; }
        boolean needed() { return partialRhythm() || !geometry.isEmpty() || pair != null || single != null; }
    }

    static ReviewRequest plan(ScorePageInterpretation score, ScoreMeterChange initial,
            int width, int pageIndex, int[] flags, byte[] labels, byte[] source, int height) {
        boolean rhythm = requestReview(score, initial, width, pageIndex, flags);
        var pair = pairReview(score, initial, pageIndex, labels, source, width, height, rhythm);
        if (score == null || score.notes().size() < 8 || score.measures().size() < 2)
            return new ReviewRequest(rhythm, List.of(), pair);
        boolean denseRhythm = width < 2048 && DenseFlagClosure.needsDetail(score);
        var single = pair == null ? singleReview(score, source, width, height, pageIndex) : null;
        var positions = StaffGeometryReview.inspect(score, labels, source, width, height);
        // Isolated borderline centres are common even on clean pages. A locally
        // fitted staff that independently points across the midpoint is stronger.
        for (var point : positions)
            if (Math.abs(point.opticalPosition() - point.step()) >= .65f)
                return new ReviewRequest(rhythm, denseRhythm, positions, pair, single);
        return new ReviewRequest(rhythm, denseRhythm, List.of(), pair, single);
    }

    static boolean preferPitch(ScorePageInterpretation primary, ScorePageInterpretation retry,
            ReviewRequest request, byte[] labels, byte[] source, int width, int height) {
        if (request != null && restoresSingle(primary, retry, request.single(), labels, source, width, height)) return true;
        if (request != null && restoresPair(primary, retry, request.pair(), labels, source, width, height)) return true;
        if (request == null || request.geometry().isEmpty() || retry == null
                || primary.notes().size() != retry.notes().size()
                || primary.measures().size() != retry.measures().size()
                || primary.openingPickup() != retry.openingPickup() || !sameContext(primary, retry)
                || !primary.meterChanges().equals(retry.meterChanges())
                || !primary.keyChanges().equals(retry.keyChanges())) return false;
        var disputes = PitchContextReview.rank(primary, retry);
        if (disputes.size() != 1 || !stableMeterOwners(primary, retry)) return false;
        var f = disputes.get(0);
        int index = f.sourceNoteIndex();
        if (index != f.retryNoteIndex() || f.preference() < 2) return false;
        var before = primary.notes().get(index);
        if (before.clefBottomDiatonic() == ScoreNoteEvent.CLEF_UNKNOWN
                || before.articulations() != 0 || before.compactOpening()) return false;
        var normalized = new ArrayList<>(primary.notes());
        normalized.set(index, before.withStaffStep(f.retryStep()));
        if (!sameWrittenNotes(normalized, retry.notes())) return false;
        for (int i = 0; i < normalized.size(); i++) {
            var a = normalized.get(i);
            var b = retry.notes().get(i);
            if (a.beamCount() != b.beamCount() || a.augmentationDots() != b.augmentationDots()
                    || a.unbeamedDurationBeats() != b.unbeamedDurationBeats()
                    || a.compactOpening() != b.compactOpening() || a.stemDirection() != b.stemDirection())
                return false;
        }
        for (int i = 0; i < primary.measures().size(); i++) {
            var a = primary.measures().get(i);
            var b = retry.measures().get(i);
            if (a.cadenceQuarterBeats() != b.cadenceQuarterBeats()
                    || Math.abs(a.left() - b.left()) > .005f || Math.abs(a.right() - b.right()) > .005f
                    || Math.abs(a.top() - b.top()) > .005f || Math.abs(a.bottom() - b.bottom()) > .005f)
                return false;
        }
        // Both independent fits must favour the same visible position. Never
        // promote a phrase match when either raster leaves the step undecided.
        for (var first : request.geometry()) {
            if (first.sourceNoteIndex() != index || first.step() != f.step()
                    || Math.abs(first.opticalPosition() - f.retryStep()) > .35f) continue;
            for (var next : StaffGeometryReview.measure(retry, labels, source, width, height, index))
                if (next.sourceNoteIndex() == index && Math.abs(next.opticalPosition() - f.retryStep()) <= .20f)
                    return true;
        }
        return false;
    }

    static int retryWidth(int width) {
        return width == 2048 ? 1792 : 2048;
    }

    // Cropping and recovering a neighboring chord member can move a level
    // within its measure. Keep the same opening attack on the same staff.
    private static boolean sameLevelOwners(ScorePageInterpretation a, ScorePageInterpretation b) {
        var left = a.dynamicChanges();
        var right = b.dynamicChanges();
        if (left.size() != right.size() || left.size() > 128 || a.measures().size() != b.measures().size())
            return false;
        for (int i = 0; i < left.size(); i++) {
            var x = left.get(i);
            var y = right.get(i);
            if (x.equals(y)) continue;
            int m = x.measureIndex();
            if (m < 0 || m >= a.measures().size() || m != y.measureIndex()
                    || x.direction() != 0 || y.direction() != 0 || x.decibels() != y.decibels()
                    || x.staffCount() != y.staffCount() || x.staffIndex() != y.staffIndex()
                    || x.sharedTiming() != y.sharedTiming() || x.sharedStaffs() != y.sharedStaffs()
                    || x.fixedTarget() != y.fixedTarget() || x.endMeasureIndex() != m || y.endMeasureIndex() != m
                    || x.endPosition() != x.positionInMeasure() || y.endPosition() != y.positionInMeasure())
                return false;
            var p = firstLevelOwner(a, x);
            var q = firstLevelOwner(b, y);
            if (p == null || q == null || p.staffStep() != q.staffStep()
                    || p.clefBottomDiatonic() != q.clefBottomDiatonic()
                    || p.writtenAccidental() != q.writtenAccidental()) return false;
            var before = a.measures().get(m);
            var after = b.measures().get(m);
            float oldX = before.left() + (before.right() - before.left()) * x.positionInMeasure();
            float newX = after.left() + (after.right() - after.left()) * y.positionInMeasure();
            if (!(Math.abs(oldX - newX) <= .004f)) return false;
        }
        return true;
    }

    private static ScoreNoteEvent firstLevelOwner(ScorePageInterpretation page, ScoreDynamicChange mark) {
        ScoreNoteEvent lowest = null;
        for (var n : page.notes()) {
            if (n.measureIndex() != mark.measureIndex() || n.staffIndex() != mark.staffIndex()
                    || n.staffCount() != mark.staffCount()) continue;
            float distance = n.positionInMeasure() - mark.positionInMeasure();
            if (distance < -.006f) return null;
            if (Math.abs(distance) > .006f) continue;
            if (!metrical(n) || n.tiedFromPrevious() || n.leadingRestBeats() != 0) return null;
            if (lowest == null || n.staffStep() < lowest.staffStep()) lowest = n;
        }
        return lowest;
    }


    private static boolean sameContext(ScorePageInterpretation a, ScorePageInterpretation b) {
        return sameContext(a, b, false);
    }

    private static boolean sameContext(ScorePageInterpretation a, ScorePageInterpretation b, boolean paired) {
        if (a.firstMeasureNumber() != b.firstMeasureNumber() || !a.tempoChanges().equals(b.tempoChanges())
                || !a.dynamicChanges().equals(b.dynamicChanges()) && !(paired && sameLevelOwners(a, b))
                || !a.techniqueChanges().equals(b.techniqueChanges())
                || !a.expressiveEvents().equals(b.expressiveEvents())
                || !a.playbackDirections().equals(b.playbackDirections())
                || !a.multiRestGroups().equals(b.multiRestGroups()) || a.rests().size() != b.rests().size())
            return false;
        for (int i = 0; i < a.rests().size(); i++) {
            var x = a.rests().get(i);
            var y = b.rests().get(i);
            if (x.measureIndex() != y.measureIndex() || x.staffIndex() != y.staffIndex()
                    || x.staffCount() != y.staffCount() || x.kind() != y.kind()
                    || x.durationBeats() != y.durationBeats()
                    || Math.abs(x.positionInMeasure() - y.positionInMeasure()) > .04) return false;
        }
        return true;
    }

    // A chord consumes one duration. Keep independent voices out of this test:
    // opposing stems, different values at one position, rests and grace marks
    // all prevent an unambiguous sum.
    private static final class ChordLine {
        final List<ScoreNoteEvent> starts = new ArrayList<>();
        double sum, previous;
        float last = -1;
        int stem, columns;
        boolean chord, ambiguous;
        void add(ScoreNoteEvent n) {
            double value = ScoreNoteTiming.writtenDurationBeats(n);
            float x = n.positionInMeasure();
            if (!metrical(n) || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || !Float.isFinite(x) || x < 0 || x > 1
                    || !Double.isFinite(value) || value <= 0 || x < last - .006f) ambiguous = true;
            if (Math.abs(x - last) <= .006f) {
                if (previous != value || stem * n.stemDirection() < 0) ambiguous = true;
                if (stem == 0) stem = n.stemDirection();
                chord = true;
            } else {
                if (x - last < .025f) ambiguous = true;
                sum += value;
                stem = n.stemDirection();
                previous = value;
                last = x;
                starts.add(n);
                columns++;
            }
        }
    }

    private static boolean samePulse(ChordLine a, ChordLine b) {
        if (a == null || b == null || a.columns < 3 || a.columns != b.columns) return false;
        for (int i = 0; i < a.columns; i++) {
            var x = a.starts.get(i);
            var y = b.starts.get(i);
            if (Math.abs(x.positionInMeasure() - y.positionInMeasure()) > .06f
                    || ScoreNoteTiming.writtenDurationBeats(x) != ScoreNoteTiming.writtenDurationBeats(y))
                return false;
        }
        return true;
    }

    private static Map<Lane, ChordLine> chordLines(ScorePageInterpretation score) {
        var lines = new HashMap<Lane, ChordLine>();
        for (var n : score.notes()) {
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() >= 2
                    || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) return Map.of();
            lines.computeIfAbsent(new Lane(n.measureIndex(), n.staffIndex()), k -> new ChordLine()).add(n);
        }
        for (var r : score.rests()) lines.remove(new Lane(r.measureIndex(), r.staffIndex()));
        return lines;
    }

    // A displaced second can be mistaken for two consecutive half notes,
    // or a small closed head can be read as an augmentation dot. Only
    // request more detail when the opposing staff independently closes.
    private static boolean disputedSubdivision(ScorePageInterpretation score, ScoreMeterChange initial) {
        if (score == null || score.meterChanges().size() > 1 || !score.rests().isEmpty()
                || score.openingPickup() || score.notes().size() > 1024) return false;
        var lines = chordLines(score);
        if (lines.size() != score.measures().size() * 2) return false;
        var spans = measureSpans(score, initial);
        int crowded = 0;
        for (var entry : lines.entrySet()) {
            var k = entry.getKey();
            var line = entry.getValue();
            var peer = lines.get(new Lane(k.bar(), 1 - k.staff()));
            // Missing a return stroke repeatedly stretches dotted figures
            // by a sixteenth, sometimes in both hands at once.
            double over = line.sum - spans[k.bar()];
            if (!line.ambiguous && line.columns >= 4 && (over >= .125 && over <= line.columns * .5 && over % .125 == 0)
                    && line.starts.stream().anyMatch(n -> (n.beamCount() == 1 || n.beamCount() == 2) && n.augmentationDots() == 1)
                    && ++crowded >= 2) return true;
            if (score.meterChanges().isEmpty() || line.ambiguous || peer == null || peer.ambiguous
                    || peer.sum != spans[k.bar()] || line.columns < 3) continue;
            double excess = line.sum - peer.sum;
            // A spurious dot on a sixteenth only adds an eighth of a beat.
            // Trigger review when the other hand prints the same attack unaugmented.
            if (excess == .125) {
                // A tight sixteenth run leaves the next head in the dot window.
                // This requests a closer look only. The reread must still show
                // both flags and account for the ink beside the head.
                for (int i = 1; i + 1 < line.columns; i++) {
                    var n = line.starts.get(i);
                    if (n.beamCount() != 2 || n.augmentationDots() != 1
                            || n.stemDirection() == 0 || n.tiedFromPrevious() || n.boundaryTies() != 0) continue;
                    var left = line.starts.get(i - 1);
                    var right = line.starts.get(i + 1);
                    if (left.beamCount() == 2 && right.beamCount() == 2
                            && left.augmentationDots() == 0 && right.augmentationDots() == 0
                            && left.stemDirection() == n.stemDirection() && right.stemDirection() == n.stemDirection()
                            && right.positionInMeasure() - n.positionInMeasure()
                                    <= n.positionInMeasure() - left.positionInMeasure()) return true;
                }
                var last = line.starts.get(line.columns - 1);
                if (last.beamCount() == 2 && last.augmentationDots() == 1
                        && last.positionInMeasure() > .85f && !last.tiedFromPrevious()
                        && last.boundaryTies() == 0) return true;
            }
            if (excess == .125 && line.columns == peer.columns) {
                for (int i = 0; i < line.columns; i++) {
                    var x = line.starts.get(i);
                    var y = peer.starts.get(i);
                    if (x.beamCount() == 2 && x.augmentationDots() == 1 && y.beamCount() == 2
                            && y.augmentationDots() == 0
                            && Math.abs(x.positionInMeasure() - y.positionInMeasure()) <= .025f) return true;
                }
            }
            if (excess == .25 && line.chord && line.starts.stream()
                    .anyMatch(n -> n.beamCount() == 1 && n.augmentationDots() == 1)) return true;
            if (excess != 2) continue;
            for (int i = 1; i < line.columns; i++) {
                var a = line.starts.get(i - 1);
                var b = line.starts.get(i);
                if (b.positionInMeasure() - a.positionInMeasure() <= .13f
                        && Math.abs(a.staffStep() - b.staffStep()) == 1
                        && a.unbeamedDurationBeats() == 2 && b.unbeamedDurationBeats() == 2
                        && a.stemDirection() * b.stemDirection() >= 0) return true;
            }
        }
        return false;
    }

    private static boolean quarterSecond(ScoreNoteEvent upper, ScoreNoteEvent lower,
            StaffGeometryReview.Pair frame, int axis) {
        int sign = upper.stemDirection() != 0 ? upper.stemDirection() : lower.stemDirection();
        if (sign == 0 || upper.stemDirection() * lower.stemDirection() < 0) return false;
        byte[] source = frame.source();
        int w = frame.width(), h = source.length / w;
        float gap = w * frame.unitX();
        int end = Math.round(axis + 3 * gap);
        // Check both adjacent spaces for a line note, whichever way the second is displaced.
        int high = Math.round(upper.pageY() * h - (upper.staffStep() % 2 == 0 ? .5f * gap : 0));
        int low = Math.round(lower.pageY() * h + (lower.staffStep() % 2 == 0 ? .5f * gap : 0));
        int band = Math.round(.31f * gap);
        int reach = Math.round(.95f * gap);
        if (end >= w || high - band - reach < 0 || low + band + reach >= h) return false;
        for (int s : new int[]{sign, -sign}) {
            var printed = PairedTremoloInk.stem(source, w, h, axis - s * .55f * gap,
                    (s > 0 ? lower : upper).pageY() * h, gap, s, 176);
            boolean joined = printed != null && Math.abs(printed.x() - axis) <= .17f * gap;
            if (joined != (s == sign)) return false;
        }
        // Any ink in the space beyond the displaced head must continue as a shaft.
        for (int x = axis + (int) Math.ceil(1.18 * gap); x <= end; x++) {
            for (int y = high - band; y <= low + band; y++) {
                if (y > high + band && y < low - band) continue;
                int at = y * w + x;
                if ((source[at] & 255) >= 200) continue;
                boolean up = true, down = true;
                for (int i = 1; i <= reach && (up || down); i++) {
                    up &= (source[at - i * w] & 255) < 205;
                    down &= (source[at + i * w] & 255) < 205;
                }
                if (!up && !down) return false;
            }
        }
        return true;
    }

    // A small detached dot can fall near either edge of the expected space.
    // Inspect isolated runs of ink so the tip of a neighboring flag does not count.
    private static boolean detachedDot(StaffGeometryReview.Pair frame, int axis, int center) {
        int w = frame.width(), h = frame.source().length / w;
        float g = w * frame.unitX();
        int left = axis + Math.round(.75f * g), right = axis + Math.round(3.25f * g);
        int band = Math.round(.405f * g);
        if (right >= w || center < band || center + band >= h) return true;
        int start = left, top = band, bottom = -band, ink = 0;
        for (int x = left; x <= right; x++) {
            int prev = ink;
            for (int y = -band; y <= band; y++) {
                if ((frame.source()[(center + y) * w + x] & 255) >= 190) continue;
                top = Math.min(y, top);
                bottom = Math.max(y, bottom);
                ink++;
            }
            if (prev != ink) continue;
            int dx = x - start, dy = bottom - top + 1;
            if (dx >= 2 && dy >= 2 && start > left && top > -band && bottom < band
                    && dx <= .6f * g && dy <= .6f * g && Math.abs(dx - dy) <= .19f * g
                    && ink >= .57f * dx * dy && ink >= .012f * g * g
                    && (start + x - 1) * .5f > axis + g && Math.abs(top + bottom) <= .56f * g)
                return true;
            start = x + 1;
            top = band;
            bottom = -band;
            ink = 0;
        }
        return false;
    }

    private static boolean secondEvidence(List<ScoreNoteEvent> notes, ScoreNoteEvent note,
            double x, StaffGeometryReview.Pair frame, boolean hollow) {
        ScoreNoteEvent partner = null;
        for (var other : notes) {
            if (other == note || other.measureIndex() != note.measureIndex()
                    || other.staffIndex() != note.staffIndex()
                    || Math.abs(other.positionInMeasure() - note.positionInMeasure()) > .006f) continue;
            if (Math.abs(note.staffStep() - other.staffStep()) != 1 || other.tiedFromPrevious()
                    || other.boundaryTies() != 0 || other.beamCount() != note.beamCount()
                    || other.unbeamedDurationBeats() != note.unbeamedDurationBeats()
                    || other.augmentationDots() != 0) return false;
            if (partner != null) return false;
            partner = other;
        }
        if (note.tiedFromPrevious() || note.boundaryTies() != 0) return false;
        // A single eighth can lose a spurious dot only with a visible
        // flag and a clear dot window. Chords still need both ovals.
        if (partner == null)
            return !hollow && note.beamCount() == 1 && visibleFlag(frame, x, note)
                    && clearDotSpace(frame, x, note);
        int w = frame.width(), h = frame.source().length / w;
        double g = w * frame.unitX();
        if (g < 9 || g > 22) return false;
        int u = (int) Math.round(x * w);
        int v = Math.round(note.pageY() * h);
        double margin = (hollow ? 4 : 1.5) * g;
        if (u < 2*g || u + 3*g >= w || v < margin || v + margin >= h) return false;
        var upper = note.staffStep() > partner.staffStep() ? note : partner;
        var lower = upper == note ? partner : note;
        if (Math.abs((lower.pageY() - upper.pageY()) * h - .5*g) > .2*g) return false;
        // The two ovals must be on opposite sides of the proposed stem.
        for (int sign : new int[]{-1, 1}) {
            int y = Math.round((sign < 0 ? lower : upper).pageY() * h);
            int xHead = u + (int) Math.round((hollow ? .55 + sign*.61 : sign*.55) * g);
            int dark = 0;
            for (int i = -(int)(.4*g); i <= .4*g; i++)
                for (int j = -(int)(.4*g); j <= .4*g; j++)
                    if ((frame.source()[(y + i)*w + xHead + j] & 255) < 165) dark++;
            if (dark < (hollow ? .14 : .41)*g*g) return false;
        }
        if (hollow) {
            // The upper head moved left to the lower head's attack.
            // Verify a central shaft in exactly one direction.
            boolean up = false, down = false;
            for (int j = (int)(.39*g); j <= .81*g; j++) {
                int above = 0, below = 0;
                for (int i = (int) g; i <= 3*g; i++) {
                    if ((frame.source()[(v - i)*w + u + j] & 255) < 170) above++;
                    if ((frame.source()[(v + i)*w + u + j] & 255) < 170) below++;
                }
                up |= above > 1.8*g;
                down |= below > 1.8*g;
            }
            return up != down && note.stemDirection() * (up ? 1 : -1) >= 0;
        }
        // Inspect the space after the displaced head. A barline or
        // neighboring shaft continues through the space. A dot does not.
        int center = v - (note.staffStep() % 2 == 0 ? (int) Math.round(.5*g) : 0);
        if (note.beamCount() == 0 && !quarterSecond(upper, lower, frame, u)) return false;
        int run = 0, middle = 0;
        boolean tall = false;
        for (int j = (int) g; j <= 2.8*g; j++) {
            int dark = 0, core = 0;
            for (int i = -(int)(.39*g); i <= .39*g; i++) {
                if ((frame.source()[(center + i)*w + u + j] & 255) >= 200) continue;
                dark++;
                if (Math.abs(i) <= .22*g) core++;
            }
            if (core > 0) {
                run++;
                if (j >= 1.25*g && j <= 2.35*g) middle += core;
                if (dark > .64*g) tall = true;
            }
            if (core == 0 || j + 1 > 2.8*g) {
                if (!tall && run <= .65*g && middle >= .026*g*g) return false;
                run = middle = 0;
                tall = false;
            }
        }
        return note.beamCount() != 1 || !detachedDot(frame, u, center)
                && (note != lower || note.staffStep() % 2 != 0
                        || !detachedDot(frame, u, v + (int) Math.round(.5*g)));
    }

    private static boolean crowdedChords(ScorePageInterpretation score, ScoreMeterChange initial) {
        if (score.openingPickup() || score.meterChanges().isEmpty()
                || !score.multiRestGroups().isEmpty() || score.notes().size() < 12) return false;
        var lines = chordLines(score);
        var spans = measureSpans(score, initial);
        for (var entry : lines.entrySet()) {
            var k = entry.getKey();
            var line = entry.getValue();
            if (!line.chord || line.ambiguous || line.columns < 3 || line.sum < spans[k.bar()] + .49) continue;
            var peer = lines.get(new Lane(k.bar(), 1 - k.staff()));
            if (peer != null && !peer.ambiguous && Math.abs(peer.sum - spans[k.bar()]) < .001) return true;
        }
        return false;
    }

    private static final Comparator<ScoreNoteEvent> WRITTEN_ORDER = Comparator
            .comparingInt(ScoreNoteEvent::measureIndex).thenComparingInt(ScoreNoteEvent::staffIndex)
            .thenComparingInt(ScoreNoteEvent::staffStep).thenComparingDouble(ScoreNoteEvent::positionInMeasure);

    // Two separate reads must preserve the physical owner of every pitch.
    // Accept new eighths only where the peer staff or a printed flag confirms them and the
    // entire alternate closes both hands and retains every other written value.
    private static boolean closesChords(ScorePageInterpretation a, ScorePageInterpretation b,
            ScoreMeterChange initial) {
        return closesChords(a, b, initial, null);
    }

    private static boolean closesChords(ScorePageInterpretation a, ScorePageInterpretation b,
            ScoreMeterChange initial, StaffGeometryReview.Pair detail) {
        if (a.notes().size() != b.notes().size() || !a.meterChanges().equals(b.meterChanges())
                || !a.rests().isEmpty() || detail == null && !crowdedChords(a, initial)) return false;
        var first = new ArrayList<>(a.notes());
        var second = new ArrayList<>(b.notes());
        first.sort(WRITTEN_ORDER);
        second.sort(WRITTEN_ORDER);
        if (!sameWrittenNotes(first, second)) return false;
        var before = chordLines(a);
        var after = chordLines(b);
        var spans = measureSpans(a, initial);
        if (!before.keySet().equals(after.keySet())
                || detail != null && before.size() != 2 * a.measures().size()) return false;
        boolean changed = false;
        for (var entry : after.entrySet()) {
            var key = entry.getKey();
            var old = before.get(key);
            var next = entry.getValue();
            if (old.sum > next.sum) {
                var peer = new Lane(key.bar(), 1 - key.staff());
                if (detail == null && (!samePulse(next, after.get(peer))
                        || !samePulse(after.get(peer), before.get(peer)))
                        || a.measures().get(key.bar()).cadenceQuarterBeats() != 0) return false;
            }
            boolean displaced = detail != null && old.columns == next.columns + 1
                    && old.sum - next.sum == 2 && next.chord;
            if (old.ambiguous || next.ambiguous || old.columns != next.columns && !displaced
                    || Math.abs(next.sum - spans[key.bar()]) > .001 || old.sum < next.sum
                    || !after.containsKey(new Lane(key.bar(), 1 - key.staff()))) return false;
        }
        for (int i = 0; i < first.size(); i++) {
            var x = first.get(i);
            var y = second.get(i);
            var left = a.measures().get(x.measureIndex());
            var right = b.measures().get(y.measureIndex());
            double xa = left.left() + (left.right() - left.left()) * x.positionInMeasure();
            double xb = right.left() + (right.right() - right.left()) * y.positionInMeasure();
            if (detail != null && Math.abs(x.pageY() - y.pageY()) < .26 * detail.step()
                    && x.stemDirection() * y.stemDirection() >= 0 && y.augmentationDots() == 0) {
                var lane = new Lane(x.measureIndex(), x.staffIndex());
                double excess = before.get(lane).sum - after.get(lane).sum;
                boolean shifted = excess == 2 && xa - xb > .85 * detail.unitX()
                        && xa - xb < 1.5 * detail.unitX() && x.unbeamedDurationBeats() == 2
                        && y.unbeamedDurationBeats() == 2 && x.augmentationDots() == 0;
                boolean dotted = excess >= .25 && Math.abs(xa - xb) < .25 * detail.unitX()
                        && x.augmentationDots() == 1 && x.beamCount() == 1 && y.beamCount() == 1
                        && !x.tiedFromPrevious() && x.boundaryTies() == 0;
                // A spurious dot on the final thirty-second adds exactly
                // 1/16 beat. Require a full dotted pair and three return strokes.
                if (excess == .0625 && x.beamCount() == 3 && x.augmentationDots() == 1
                        && y.beamCount() == 3 && Math.abs(xa - xb) < .25 * detail.unitX()
                        && !x.tiedFromPrevious() && x.boundaryTies() == 0
                        && thirdReturn(detail, xb, y, after.get(lane))
                        && clearDotSpace(detail, xb, y)) {
                    changed = true;
                    continue;
                }
                if (excess >= (x.beamCount() == 1 ? .625 : .25) && x.augmentationDots() == 1
                        && (x.beamCount() == 1 || x.beamCount() == 2) && y.beamCount() == 3
                        && Math.abs(xa - xb) < .25 * detail.unitX() && !x.tiedFromPrevious()
                        && x.boundaryTies() == 0 && thirdReturn(detail, xb, y, after.get(lane))
                        && clearDotSpace(detail, xb, y)) {
                    changed = true;
                    continue;
                }
                if (excess >= (x.beamCount() == 1 ? .5 : .125) && x.augmentationDots() == 1
                        && (x.beamCount() == 1 || x.beamCount() == 2) && y.beamCount() == 2
                        && Math.abs(xa - xb) < .25 * detail.unitX() && !x.tiedFromPrevious()
                        && x.boundaryTies() == 0 && twinFlag(detail, xb, y)
                        && clearDotSpace(detail, xb, y)) {
                    changed = true;
                    continue;
                }
                if (dotted && samePulse(after.get(lane), before.get(new Lane(lane.bar(), 1 - lane.staff())))
                        && visibleFlag(detail, xb, y) && clearDotSpace(detail, xb, y)) {
                    changed = true;
                    continue;
                }
                boolean quarter = excess == .5 && Math.abs(xa - xb) < .25 * detail.unitX()
                        && x.augmentationDots() == 1 && x.beamCount() == 0 && y.beamCount() == 0
                        && x.unbeamedDurationBeats() == 1 && y.unbeamedDurationBeats() == 1
                        && !x.tiedFromPrevious() && x.boundaryTies() == 0;
                if ((shifted || dotted || quarter) && secondEvidence(second, y, xb, detail, shifted)) {
                    changed = true;
                    continue;
                }
            }
            if (detail != null && x.beamCount() == 2 && y.beamCount() == 2
                    && x.augmentationDots() == 1 && y.augmentationDots() == 0
                    && x.positionInMeasure() > .85f && y.positionInMeasure() > .85f
                    && !x.tiedFromPrevious() && x.boundaryTies() == 0
                    && Math.abs(xa - xb) < .25 * detail.unitX()
                    && Math.abs(x.pageY() - y.pageY()) < .26 * detail.step()
                    && x.stemDirection() * y.stemDirection() >= 0
                    && before.get(new Lane(x.measureIndex(), x.staffIndex())).sum
                            - after.get(new Lane(x.measureIndex(), x.staffIndex())).sum == .125
                    && (twinFlag(detail, xb, y) || sharedFlag(second, y, detail, xb))
                    && clearDotSpace(detail, xb, y)) {
                changed = true;
                continue;
            }
            if (Math.abs(xa - xb) > .004 || Math.abs(x.pageY() - y.pageY()) > .012
                    || x.stemDirection() * y.stemDirection() < 0 || x.augmentationDots() != y.augmentationDots())
                return false;
            if (x.beamCount() == y.beamCount() && x.unbeamedDurationBeats() == y.unbeamedDurationBeats()) continue;
            var key = new Lane(x.measureIndex(), x.staffIndex());
            if (detail != null && before.get(key).sum > after.get(key).sum
                    && (x.beamCount() == 1 && y.beamCount() == 2 && y.augmentationDots() <= 1
                        || x.beamCount() == 0 && y.beamCount() == 2 && x.unbeamedDurationBeats() == 1
                            && y.augmentationDots() <= 1 && before.get(key).sum - after.get(key).sum
                                    >= (y.augmentationDots() == 0 ? .75 : 1.125)
                        || x.beamCount() >= 1 && x.beamCount() < 3 && y.beamCount() == 3 && y.augmentationDots() == 0)
                    && (x.beamCount() == 0 || x.unbeamedDurationBeats() == 0) && y.unbeamedDurationBeats() == 0
                    && !x.tiedFromPrevious() && x.boundaryTies() == 0
                    && ((y.beamCount() == 3 ? visibleReturns(detail, xb, y, true)
                            : twinFlag(detail, xb, y)) || sharedFlag(second, y, detail, xb))) {
                changed = true;
                continue;
            }
            if (before.get(key).sum <= after.get(key).sum || x.beamCount() != 0 || y.beamCount() != 1
                    || x.unbeamedDurationBeats() != 1 || y.unbeamedDurationBeats() != 0
                    || x.tiedFromPrevious() || x.boundaryTies() != 0) return false;
            if (y.augmentationDots() != 0) {
                if (detail == null || y.augmentationDots() != 1 || !sharedFlag(second, y, detail, xb))
                    return false;
            } else if (detail != null && !visibleFlag(detail, xb, y)
                    && !sharedFlag(second, y, detail, xb)) return false;
            changed = true;
        }
        return changed && suspectMeasures(b, initial).length == 0;
    }


    // A missing beam changes an entire lane. Require a printed third
    // return and a dotted predecessor that finishes the same half-beat.
    private static boolean thirdReturn(StaffGeometryReview.Pair frame, double x,
            ScoreNoteEvent note, ChordLine lane) {
        int i = lane.starts.indexOf(note);
        if (i <= 0 || Math.abs(note.stemDirection()) != 1 || frame.source() == null || frame.width() <= 0)
            return false;
        var previous = lane.starts.get(i - 1);
        if (previous.beamCount() != 2 || previous.augmentationDots() != 1) return false;
        double time = 0;
        for (int k = 0; k < i; k++) time += ScoreNoteTiming.writtenDurationBeats(lane.starts.get(k));
        return time % .5 == .375 && visibleReturns(frame, x, note, true);
    }

    // A flag can curve back into the dot space. Accept only clear paper or
    // a narrow flag return or the continuous rim of the following head.
    static boolean clearDotSpace(StaffGeometryReview.Pair frame, double x, ScoreNoteEvent note) {
        if (frame == null || frame.source() == null || frame.width() <= 0) return false;
        int w = frame.width(), h = frame.source().length / w;
        float gap = w * frame.unitX();
        if (!(gap >= 9 && gap <= 24) || !Double.isFinite(x) || !Float.isFinite(note.pageY())) return false;
        int left = (int) Math.round(x * w + .8 * gap);
        int right = (int) Math.round(x * w + 1.90 * gap);
        int center = Math.round(note.pageY() * h), band = Math.round(.24f * gap);
        if (left < 0 || right >= w || center - gap < 0 || center + gap >= h) return false;
        int direction = note.stemDirection();
        if (Math.abs(direction) != 1) return false;
        if (note.staffStep() % 2 != 0)
            return noSeparateDot(frame.source(), w, left, right, center, band, direction, gap);
        int half = Math.round(gap * .5f);
        return noSeparateDot(frame.source(), w, left, right, center - half, band, direction, gap)
                && noSeparateDot(frame.source(), w, left, right, center + half, band, direction, gap);
    }

    private static boolean noSeparateDot(byte[] paper, int w, int left, int right, int center,
            int band, int direction, float gap) {
        int last = -1, connected = 0, extent = right + Math.round(.55f * gap);
        boolean thin = true, rim = extent < w, atEdge = false;
        for (int d = -band; d <= band; d++) {
            int at = (center + d * direction) * w;
            int first = -1, end = -1;
            for (int col = left; col <= right; col++) {
                if ((paper[at + col] & 255) >= 209) continue;
                if (end >= 0 && col > end + 1) return false;
                if (first < 0) first = col;
                end = col;
            }
            // A following head can clip a corner of the window. Its
            // ink must continue outwards in one uninterrupted run.
            if (rim && first >= 0) {
                // Measure the dark body, allowing one pale antialiased edge
                // only where it touches a solid run continuing outside the slot.
                int edge = first;
                if (first < right && (paper[at + first] & 255) >= 160
                        && (paper[at + first + 1] & 255) < 90) edge++;
                rim = (connected == 0 || last >= 0) && end == right && right - edge <= .3f * gap;
                atEdge |= d == -band || d == band;
                connected++;
                for (int col = right + 1; rim && col <= extent; col++)
                    rim = (paper[at + col] & 255) < 140;
            }
            // Two pale antialiasing fringes can straddle one dark return.
            boolean fringed = last >= 0 && end - first == 2 && (paper[at + first] & 255) >= 190
                    && (paper[at + end] & 255) >= 190 && (paper[at + first + 1] & 255) < 130;
            if (first >= 0 && (end - first + 1 > .23f * gap && !fringed
                    || d > -band && (last < 0 || Math.abs(last - end) > 1))) thin = false;
            if (!rim && !thin) return false;
            last = end;
        }
        return thin || rim && atEdge && connected >= .2f * gap;
    }


    // Read two separate sloping ribbons from the same stem tip. A staff
    // rule can cross one column, but cannot follow both diagonal runs.
    static boolean twinFlag(StaffGeometryReview.Pair detail, double x, ScoreNoteEvent note) {
        return visibleReturns(detail, x, note, false);
    }

    static boolean visibleReturns(StaffGeometryReview.Pair detail, double x, ScoreNoteEvent note, boolean third) {
        if (detail == null || detail.source() == null || detail.width() <= 0) return false;
        int w = detail.width(), h = detail.source().length / w;
        float gap = w * detail.unitX();
        int sign = note.stemDirection();
        if (!(gap >= 9 && gap <= 24) || Math.abs(sign) != 1) return false;
        var ink = detail.source();
        var stem = PairedTremoloInk.stem(ink, w, h, x * w, note.pageY() * h, gap, sign);
        if (stem == null || Math.abs(stem.x() - x * w - sign * .55 * gap) > .22 * gap
                || Math.abs(stem.endY() - stem.headY()) > 4.8 * gap
                || stem.x() + gap >= w || stem.endY() < .25 * gap || stem.endY() + .25 * gap >= h)
            return false;
        return third ? PairedTremoloInk.flagRibbons(ink, w, h, stem, gap, sign, .23 * gap, true)
                : PairedTremoloInk.doubleHook(ink, w, h, stem, gap, sign, .31 * gap);
    }

    // For a second, the head at the opposite end of the chord from
    // the flag owns the central shaft. Trace that shaft once per origin.
    private static boolean sharedFlag(List<ScoreNoteEvent> notes, ScoreNoteEvent n,
            StaffGeometryReview.Pair detail, double x) {
        if (n.beamCount() < 1 || n.beamCount() > 3) return false;
        ScoreNoteEvent partner = null;
        for (var other : notes) {
            if (other == n || other.measureIndex() != n.measureIndex() || other.staffIndex() != n.staffIndex()
                    || Math.abs(other.positionInMeasure() - n.positionInMeasure()) > .006f) continue;
            if (partner != null || Math.abs(other.staffStep() - n.staffStep()) != 1 || other.beamCount() != n.beamCount()
                    || other.tiedFromPrevious() || other.boundaryTies() != 0 || other.augmentationDots() != n.augmentationDots()
                    || n.stemDirection() * other.stemDirection() < 0) return false;
            partner = other;
        }
        if (partner == null) return false;
        int direction = n.stemDirection() == 0 ? partner.stemDirection() : n.stemDirection();
        if (direction == 0) return false;
        int w = detail.width(), h = detail.source().length / w;
        float gap = w * detail.unitX();
        double y = direction > 0 ? Math.max(n.pageY(), partner.pageY()) : Math.min(n.pageY(), partner.pageY());
        var stem = PairedTremoloInk.stem(detail.source(), w, h, x * w - direction * .6 * gap, y * h, gap, direction);
        return stem != null && Math.abs(stem.x() - x * w) <= .24 * gap
                && (n.beamCount() == 1
                        ? FloatingTremoloPairs.printedFlag(detail.source(), w, h, stem, gap, direction > 0)
                        : PairedTremoloInk.flagRibbons(detail.source(), w, h, stem, gap, direction,
                                Math.max(2, Math.round(.24f * gap)), n.beamCount() == 3));
    }

    // The reported attack can be the centre of a single oval or the shared
    // shaft between two displaced heads. Trace the shaft before testing its hook.
    static boolean visibleFlag(StaffGeometryReview.Pair detail, double x, ScoreNoteEvent n) {
        int w = detail.width(), h = detail.source().length / w;
        float gap = w * detail.unitX();
        if (n.stemDirection() < 0) {
            var down = PairedTremoloInk.stem(detail.source(), w, h, x * w, n.pageY() * h, gap, -1);
            return down != null && Math.abs(down.x() - x * w + .55 * gap) < .22 * gap
                    && FloatingTremoloPairs.printedFlag(detail.source(), w, h, down, gap, false);
        }
        for (int offset = 0; offset <= 1; offset++) {
            var stem = PairedTremoloInk.stem(detail.source(), w, h, x * w - offset * .6 * gap,
                    n.pageY() * h, gap, 1);
            if (stem != null && FloatingTremoloPairs.printedUpFlag(detail.source(), w, h, stem, gap))
                return true;
            // A staff line can extend a shaft by one row. Move to the first
            // dark shaft pixel only when the preceding row is a thin rule.
            if (stem != null && stem.endY() >= 0 && stem.endY() + 1 < h
                    && stem.x() >= 0 && stem.x() < w && gap >= 9
                    && (detail.source()[stem.endY() * w + stem.x()] & 255) > 120
                    && (detail.source()[(stem.endY() + 1) * w + stem.x()] & 255) < 100
                    && ruleAtTip(detail.source(), w, stem.endY(), stem.x(), gap)
                    && FloatingTremoloPairs.printedUpFlag(detail.source(), w, h,
                            new PairedTremoloInk.Stem(stem.x(), stem.headY(), stem.endY() + 1), gap))
                return true;
        }
        return false;
    }

    private static boolean ruleAtTip(byte[] source, int width, int row, int x, float gap) {
        int reach = Math.round(1.4f * gap);
        if (x < reach || x + reach >= width) return false;
        for (int u = Math.round(.6f * gap); u <= reach; u++)
            if ((source[row * width + x - u] & 255) > 175 || (source[row * width + x + u] & 255) > 175)
                return false;
        return true;
    }

    private static boolean improvesRhythm(ScorePageInterpretation a, ScorePageInterpretation b,
            ScoreMeterChange initial) {
        if (!a.meterChanges().equals(b.meterChanges()) || !sameWrittenNotes(a.notes(), b.notes())) return false;
        var before = inspect(a, initial).excess();
        if (before.isEmpty()) return false;
        var after = inspect(b, initial).excess();
        if (!before.entrySet().containsAll(after.entrySet()) || after.size() >= before.size()) return false;
        var musical = MusicalContextReview.compare(a, b);
        if (!musical.safe()) return false;
        int[] old = suspectMeasures(a, initial), next = suspectMeasures(b, initial);
        if (next.length >= old.length && !musical.favoursRetry()) return false;
        for (int m : next) if (Arrays.binarySearch(old, m) < 0) return false;
        var changes = new HashMap<Lane, Double>();
        for (int i = 0; i < a.notes().size(); i++) {
            var x = a.notes().get(i);
            var y = b.notes().get(i);
            if (Math.abs(x.positionInMeasure() - y.positionInMeasure()) > .04
                    || Math.abs(x.pageY() - y.pageY()) > .012 || x.stemDirection() != y.stemDirection())
                return false;
            if (x.beamCount() == y.beamCount() && x.unbeamedDurationBeats() == y.unbeamedDurationBeats()
                    && x.augmentationDots() == y.augmentationDots()) continue;
            var lane = new Lane(x.measureIndex(), x.staffIndex());
            if (!before.containsKey(lane) || after.containsKey(lane)
                    || !musical.favoursRetry() && (Arrays.binarySearch(old, lane.bar()) < 0
                            || Arrays.binarySearch(next, lane.bar()) >= 0))
                return false;
            changes.merge(lane, ScoreNoteTiming.writtenDurationBeats(x)
                    - ScoreNoteTiming.writtenDurationBeats(y), Double::sum);
        }
        if (changes.size() != before.size() - after.size()) return false;
        for (var entry : changes.entrySet())
            if (!Double.isFinite(entry.getValue())
                    || Math.abs(before.get(entry.getKey()) - entry.getValue()) > .001) return false;
        return true;
    }

    // The adapter checks source width and any explicitly supplied or inherited 4/4.
    static boolean shouldRetry(ScorePageInterpretation score, ScoreMeterChange initial) {
        return shouldRetry(score, initial, null);
    }

    // Pass an empty array when the adapter has already checked the clock and found no conflicts.
    static boolean shouldRetry(ScorePageInterpretation score, ScoreMeterChange initial, int[] flags) {
        if (!eligible(score, initial)) return needsDeepReview(score, initial, flags);
        if (flags != null && flags.length != 0) return true;
        var votes = meterVotes(score);
        for (int span : votes.keySet())
            if (supports(votes, span)) return true;
        return flags == null && suspectMeasures(score, initial).length != 0;
    }

    private static boolean eligible(ScorePageInterpretation score, ScoreMeterChange initial) {
        if (score == null || score.openingPickup() || !score.meterChanges().isEmpty()
                || score.measures().size() < 3 || score.notes().size() < 12
                || initial != null && (initial.numerator() != 4 || initial.denominator() != 4)) return false;
        return grandStaff(score);
    }

    private static boolean grandStaff(ScorePageInterpretation score) {
        int hands = 0;
        for (var note : score.notes()) {
            if (note.staffCount() != 2 || note.staffIndex() < 0 || note.staffIndex() > 1
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED) return false;
            hands |= 1 << note.staffIndex();
        }
        return hands == 3;
    }

    // A cleaner clock must not cost a pitch, cue, grace or tie.
    private static boolean sameWrittenNotes(List<ScoreNoteEvent> first, List<ScoreNoteEvent> second) {
        if (first.size() != second.size()) return false;
        for (int i = 0; i < first.size(); i++) {
            var a = first.get(i);
            var b = second.get(i);
            if (a.measureIndex() != b.measureIndex() || a.staffIndex() != b.staffIndex()
                    || a.staffCount() != b.staffCount() || a.kind() != b.kind()
                    || a.articulations() != b.articulations() || a.crossStaffBeam() != b.crossStaffBeam()
                    || a.tupletDivisor() != b.tupletDivisor() || a.tupletNormalNotes() != b.tupletNormalNotes()
                    || a.leadingRestBeats() != b.leadingRestBeats() || a.followingRestBeats() != b.followingRestBeats()
                    || !java.util.Objects.equals(a.openStringTouch(), b.openStringTouch())
                    || a.staffStep() != b.staffStep() || a.clefBottomDiatonic() != b.clefBottomDiatonic()
                    || a.writtenAccidental() != b.writtenAccidental() || a.octaveShift() != b.octaveShift()
                    || a.harmonicSemitones() != b.harmonicSemitones() || a.visualSize() != b.visualSize()
                    || a.tiedFromPrevious() != b.tiedFromPrevious() || a.boundaryTies() != b.boundaryTies()
                    || ScoreNoteTiming.grace(a) != ScoreNoteTiming.grace(b)) return false;
        }
        return true;
    }

    private record Site(float x, float y) {
        boolean near(Site other) {
            return Math.abs(x - other.x) <= .002f && Math.abs(y - other.y) <= .002f;
        }
    }

    private record Owner(Site primary, Site retry) {}

    private static Site site(ScorePageInterpretation page, int i) {
        var n = page.notes().get(i);
        var region = page.measures().get(n.measureIndex());
        return new Site(region.left() + (region.right() - region.left()) * n.positionInMeasure(),
                n.pageY());
    }

    // A meter change should not move any attack. After sameWrittenNotes has
    // established a shared lane and order, require reciprocal, unambiguous
    // ownership in full-page coordinates, allowing small raster rounding.
    private static boolean stableMeterOwners(ScorePageInterpretation primary, ScorePageInterpretation retry) {
        var lanes = new HashMap<Lane, List<Owner>>();
        for (int i = 0; i < primary.notes().size(); i++) {
            var note = primary.notes().get(i);
            if (note.measureIndex() < 0 || note.measureIndex() >= primary.measures().size()) return false;
            var first = site(primary, i);
            var second = site(retry, i);
            if (!first.near(second)) return false;
            var lane = new Lane(note.measureIndex(), note.staffIndex());
            var earlier = lanes.computeIfAbsent(lane, k -> new ArrayList<>());
            for (var owner : earlier)
                if (owner.primary.near(second) || owner.retry.near(first)) return false;
            earlier.add(new Owner(first, second));
        }
        return true;
    }

    /** Only compare whole, corresponding systems. Do not splice individual timed events. */
    static boolean preferRetry(ScorePageInterpretation primary, ScorePageInterpretation retry,
            ScoreMeterChange initial) {
        return preferRetry(primary, retry, initial, true);
    }

    static boolean preferRetry(ScorePageInterpretation primary, ScorePageInterpretation retry,
            ScoreMeterChange initial, boolean openingReview) {
        if (primary == null || retry == null || primary.openingPickup() != retry.openingPickup()
                || !sameContext(primary, retry)
                || primary.measures().size() != retry.measures().size()
                || !primary.keyChanges().equals(retry.keyChanges())) return false;
        for (int m = 0; m < primary.measures().size(); m++) {
            var p = primary.measures().get(m);
            var q = retry.measures().get(m);
            if (p.cadenceQuarterBeats() != q.cadenceQuarterBeats()
                    || Math.abs(p.left() - q.left()) > .045 || Math.abs(p.right() - q.right()) > .045
                    || Math.abs(p.top() - q.top()) > .045 || Math.abs(p.bottom() - q.bottom()) > .045) return false;
        }
        if (!openingReview || !eligible(primary, initial)) return improvesRhythm(primary, retry, initial) || closesChords(primary, retry, initial);
        if (!grandStaff(retry)) return false;
        if (retry.meterChanges().isEmpty()) {
            if (!sameWrittenNotes(primary.notes(), retry.notes())) return false;
            int[] old = suspectMeasures(primary, initial);
            if (old.length == 0) return false;
            int[] changed = suspectMeasures(retry, initial);
            if (changed.length >= old.length) return false;
            for (int m : changed) if (Arrays.binarySearch(old, m) < 0) return false;
            return true;
        }
        if (retry.meterChanges().size() != 1 || !sameWrittenNotes(primary.notes(), retry.notes()))
            return false;
        var meter = retry.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.quarterBeats() == 4) return false;
        // Require enough ordinary attacks for a meaningful meter comparison.
        int attacks = 0;
        for (var note : primary.notes()) if (metrical(note)) attacks++;
        if (attacks < .8 * primary.notes().size()) return false;
        int span = Math.round(8 * meter.quarterBeats());
        return supports(meterVotes(primary), span) && supports(meterVotes(retry), span)
                && stableMeterOwners(primary, retry);
    }

    // Units are 32nd notes, the shortest denominator supported by ScoreMeterChange.
    private static boolean supports(Map<Integer, Integer> votes, int span) {
        int count = votes.getOrDefault(span, 0);
        return count >= 2 && count > votes.getOrDefault(32, 0);
    }

    // Count distinct printed attacks once per hand. Do this before using the meter
    // to resolve the clock, which would otherwise make the evidence circular.
    private static Map<Integer, Integer> meterVotes(ScorePageInterpretation score) {
        int lanes = 2 * score.measures().size();
        double[] sums = new double[lanes];
        int[] attacks = new int[lanes];
        float[] previous = new float[lanes];
        var sorted = new ArrayList<>(score.notes());
        sorted.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (var n : sorted) {
            if (!metrical(n)) continue;
            int lane = 2 * n.measureIndex() + n.staffIndex();
            if (lane < 0 || lane >= lanes) return Map.of();
            if (attacks[lane] > 0 && n.positionInMeasure() - previous[lane] < .018) continue;
            previous[lane] = n.positionInMeasure();
            attacks[lane]++;
            sums[lane] += ScoreNoteTiming.writtenDurationBeats(n);
        }
        for (var r : score.rests()) {
            int lane = 2 * r.measureIndex() + r.staffIndex();
            if (lane < 0 || lane >= lanes || r.staffCount() != 2) return Map.of();
            if (!r.isFullMeasure()) sums[lane] += r.durationBeats();
        }
        var votes = new HashMap<Integer, Integer>();
        for (int lane = 0; lane < lanes; lane += 2) {
            int prior = 0;
            for (int hand = lane; hand < lane + 2; hand++) {
                if (attacks[hand] < 2) continue;
                int span = (int) Math.round(8 * sums[hand]);
                if (span > 0 && span != prior && Math.abs(sums[hand] - span / 8.0) < .001) {
                    votes.merge(span, 1, Integer::sum);
                    prior = span;
                }
            }
        }
        return votes;
    }

    // Check single systems separately. A lone bass or treble line cannot
    // borrow a second clock, so require a closed reading of every bar.
    private static ChordLine[] singleLines(ScorePageInterpretation score) {
        if (score == null || score.measures().size() < 3 || score.measures().size() > 24
                || score.notes().size() < 10 || score.notes().size() > 256
                || !score.rests().isEmpty() || score.openingPickup() || score.meterChanges().size() > 1
                || !score.multiRestGroups().isEmpty()) return null;
        var lines = new ChordLine[score.measures().size()];
        for (var bar : score.measures())
            if (bar.cadenceQuarterBeats() != 0 || !(bar.left() >= 0 && bar.left() < bar.right()
                    && bar.right() <= 1)) return null;
        for (var n : score.notes()) {
            int m = n.measureIndex();
            if (n.staffCount() != 1 || n.staffIndex() != 0 || m < 0 || m >= lines.length
                    || !plainOwner(n) || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return null;
            if (lines[m] == null) lines[m] = new ChordLine();
            lines[m].add(n);
        }
        for (var line : lines) if (line == null) return null;
        return lines;
    }

    private static StaffGeometryReview.Pair singleReview(ScorePageInterpretation score,
            byte[] source, int width, int height, int page) {
        if (page > 0 || width < 1024 || width > 1365 || height > 270
                || score == null || score.notes().isEmpty() || score.notes().get(0).staffCount() != 1) return null;
        var lines = singleLines(score);
        if (lines == null) return null;
        boolean header = score.meterChanges().isEmpty();
        double beats = header ? 0 : score.meterChanges().get(0).quarterBeats();
        int complete = 0, uncertain = 0;
        for (var line : lines) {
            if (!line.ambiguous && line.sum == beats) complete++;
            else if (line.columns > 1) uncertain++;
        }
        if (uncertain == 0 || !header && complete < 2) return null;
        if (header && score.measures().get(0).left() < .18f) {
            var first = score.notes().get(0);
            if (first.staffStep() != 1 || first.stemDirection() != 0 || first.positionInMeasure() > .1f) return null;
        }
        var fit = StaffGeometryReview.single(source, width, height);
        return fit != null && fit.unitX() * width <= 11 ? fit : null;
    }

    private static boolean restoresSingle(ScorePageInterpretation a, ScorePageInterpretation b,
            StaffGeometryReview.Pair preview, byte[] labels, byte[] gray, int w, int h) {
        if (preview == null || a == null || b == null || w < 1.5 * preview.width()
                || labels == null || labels.length != (long)w*h || !sameContext(a,b)
                || !a.keyChanges().equals(b.keyChanges()) || b.meterChanges().size() != 1
                || b.meterChanges().get(0).measureIndex() != 0 || a.measures().size() > b.measures().size()) return false;
        var lines = singleLines(b);
        if (lines == null || singleLines(a) == null) return false;
        var meter = b.meterChanges().get(0);
        boolean header = a.meterChanges().isEmpty();
        if (header ? meter.denominator() != 8 : !b.meterChanges().equals(a.meterChanges())) return false;
        for (var line : lines)
            if (line.ambiguous || line.sum != meter.quarterBeats()) return false;
        var fit = StaffGeometryReview.single(gray, w, h);
        if (fit == null || fit.unitX() * w < 9 || fit.contrast() < 3
                || Math.abs(preview.upper() - fit.upper()) > .28f * fit.step()
                || Math.abs(preview.step() - fit.step()) > .12f * fit.step()) return false;

        // Retain each printed attack in source coordinates, independent
        // of where the preview placed its internal barlines.
        boolean lostStart = header && a.measures().get(0).left() - b.measures().get(0).left() > .1f;
        boolean counter = header && !lostStart;
        var used = new boolean[b.notes().size()];
        if (!lostStart && a.measures().size() != b.measures().size()) return false;
        if (lostStart && (b.measures().size() <= a.measures().size()
                || site(b, 0).x() >= a.measures().get(0).left())) return false;
        if (header && (!printedCuts(b, fit) || !printedCuts(b, preview))) return false;
        int improvements = 0;
        for (int i = 0; i < a.notes().size(); i++) {
            var n = a.notes().get(i);
            var from = site(a, i);
            if (counter && i == 0) {
                if (n.staffStep() != 1 || n.stemDirection() != 0 || n.beamCount() != 0
                        || n.positionInMeasure() > .1f || from.x() + 2*fit.unitX() >= site(b,0).x()
                        || a.clockContextSource().ownsNote(i)) return false;
                improvements++;
                continue;
            }
            int match = -1;
            for (int j = 0; j < b.notes().size(); j++) {
                var next = b.notes().get(j);
                if (used[j] || !lostStart && n.measureIndex() != next.measureIndex()
                        || n.stemDirection() * next.stemDirection() < 0 || n.staffStep() != next.staffStep()
                        || n.clefBottomDiatonic() != next.clefBottomDiatonic()
                        || Math.abs(n.pageY() - next.pageY()) > .37f * fit.step()
                        || Math.abs(from.x() - site(b,j).x()) > 1.5f * fit.unitX()) continue;
                if (match >= 0) return false;
                match = j;
            }
            if (match < 0) return false;
            used[match] = true;
            var next = b.notes().get(match);
            float x = site(b, match).x();
            double old = ScoreNoteTiming.writtenDurationBeats(n);
            double value = ScoreNoteTiming.writtenDurationBeats(next);
            if (n.augmentationDots() != next.augmentationDots()) return false;
            if (old == value && Math.abs(from.x() - x) <= .72f * fit.unitX()) continue;
            if (old == 2 && value == 2 && secondEvidence(b.notes(), next, x, fit, true)) {
                improvements++;
                continue;
            }
            if (a.clockContextSource().ownsNote(i) || old != 1 || value != .5 && value != 2
                    || !StaffGeometryReview.supported(preview, fit, gray, labels, w, h, x, next)) return false;
            improvements++;
        }
        for (int i = 0; i < used.length; i++) {
            if (used[i]) continue;
            var n = b.notes().get(i);
            float x = site(b,i).x();
            if (!StaffGeometryReview.supported(preview, fit, gray, labels, w, h, x, n)) return false;
            if (!(lostStart && x < a.measures().get(0).left())
                    && !printedAttack(b, i, fit, labels, gray, w, h, x, true)
                    && !(n.unbeamedDurationBeats() == 2 && secondEvidence(b.notes(), n, x, fit, true))) return false;
            improvements++;
        }
        return improvements > 0;
    }


    // Require the new boundaries to cross the entire staff on both
    // exposures. Two evenly spaced attacks alone do not identify a bar.
    private static boolean printedCuts(ScorePageInterpretation page, StaffGeometryReview.Pair frame) {
        int w = frame.width(), h = frame.source().length / w;
        float gap = frame.unitX() * w;
        int bottom = Math.round(frame.upper() * h);
        int top = Math.round(bottom - 4 * gap);
        if (top < 0 || bottom >= h) return false;
        for (int i = 1; i < page.measures().size(); i++) {
            float edge = .5f * (page.measures().get(i - 1).right() + page.measures().get(i).left()) * w;
            boolean found = false;
            for (int x = Math.max(0, Math.round(edge - .75f * gap)); x <= edge + .75f * gap && x < w; x++) {
                int dark = 0;
                for (int y = top; y <= bottom; y++)
                    if ((frame.source()[y*w+x] & 255) < 215) dark++;
                if (dark >= .94f * (bottom - top)) { found = true; break; }
            }
            if (!found) return false;
        }
        return true;
    }

    // A detached quarter label can sit entirely on a curved flag. Only inspect
    // an unassigned label. A real rest allocated to any voice stays authoritative.
    private static boolean strayQuarter(ScorePageInterpretation page) {
        if (page.rests().size() != 1 || page.meterChanges().size() != 1 || page.notes().size() > 1024)
            return false;
        var rest = page.rests().get(0);
        if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != 1 || rest.staffCount() != 2
                || rest.measureIndex() < 0 || rest.measureIndex() >= page.measures().size()) return false;
        var line = new ChordLine();
        for (var n : page.notes()) {
            if (n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return false;
            if (n.measureIndex() == rest.measureIndex() && n.staffIndex() == rest.staffIndex()) line.add(n);
        }
        return !line.ambiguous && line.columns >= 4 && line.sum == measureSpans(page, null)[rest.measureIndex()];
    }

    private static int flagOwner(ScorePageInterpretation page, ScoreRestEvent rest, float x,
            StaffGeometryReview.Pair frame) {
        if (frame == null) return -1;
        float scale = frame.step();
        if (rest.pageHeight() < 3 * scale || rest.pageHeight() > 4.2f * scale) return -1;
        int owner = -1;
        for (int i = 0; i < page.notes().size(); i++) {
            var note = page.notes().get(i);
            if (note.staffIndex() != rest.staffIndex() || note.measureIndex() != rest.measureIndex()) continue;
            float axis = site(page, i).x();
            if (Math.abs(axis - x) > .7f * frame.unitX()) continue;
            float distance = (rest.pageY() - note.pageY()) / scale;
            if (owner >= 0 || !plainOwner(note) || note.beamCount() != 1 || note.augmentationDots() != 0
                    || note.stemDirection() != -1 || note.staffStep() < 1 || note.staffStep() > 7
                    || distance < 1 || distance > 1.8f || !singleCurve(frame, axis, note.pageY(), note.staffIndex())) return -1;
            owner = i;
        }
        return owner;
    }

    // Outside the staff rules there must be exactly one thin return, bending
    // back to the shaft without an intervening gap or a second body.
    static boolean singleCurve(StaffGeometryReview.Pair frame, float axis, float y, int staff) {
        if (frame == null || frame.width() <= 0 || frame.source() == null) return false;
        int w = frame.width(), h = frame.source().length / w;
        var raw = frame.source();
        float gap = frame.unitX() * w;
        if (!(gap >= 6 && gap <= 18)) return false;
        var stem = PairedTremoloInk.stem(raw, w, h, axis * w, y * h, gap, -1);
        if (stem == null || stem.endY() - stem.headY() < 2.85 * gap
                || stem.endY() - stem.headY() > 3.95 * gap) return false;
        int left = stem.x() - Math.round(.33f * gap), right = stem.x() + Math.round(1.7f * gap);
        if (left < 0 || right >= w) return false;
        float bottom = (staff == 0 ? frame.upper() : frame.lower()) * h;
        int first = -1, prior = -1, rows = 0;
        for (int d = Math.round(.7f * gap); d <= Math.round(2.6f * gap); d++) {
            int row = (stem.headY() + d) * w;
            if ((raw[row + left] & 255) < 205 && (raw[row + right] & 255) < 205) {
                float phase = (bottom - stem.headY() - d) / gap;
                int rule = Math.round(phase);
                if (rule < 0 || rule > 4 || Math.abs(phase - rule) > .17f) return false;
                continue;
            }
            int lo = -1, hi = -1;
            for (int col = stem.x() + Math.round(.24f * gap); col <= right; col++) {
                if ((raw[row + col] & 255) >= 170) continue;
                if (lo < 0) lo = col;
                hi = col;
            }
            if (lo < 0 || hi - lo > .46f * gap || prior >= 0 && lo > prior + 1) return false;
            if (first < 0) first = lo;
            prior = lo;
            rows++;
        }
        return rows >= 1.35f * gap && first - stem.x() >= .9f * gap && prior - stem.x() <= .45f * gap;
    }

    // A recovered rest can be the only surviving label on the shaft
    // of a missing chord. Permit inspection without changing the preview.
    static boolean loneEighth(ScorePageInterpretation page) {
        if (page.rests().size() != 1 || page.notes().size() > 1024 || page.meterChanges().size() != 1) return false;
        var rest = page.rests().get(0);
        if (rest.staffCount() != 2 || rest.durationBeats() != .5 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                || rest.measureIndex() < 0 || rest.measureIndex() >= page.measures().size()) return false;
        int count = 0;
        double pulse = 0;
        float previous = -1;
        for (var n : page.notes()) {
            if (n.measureIndex() == rest.measureIndex() && n.staffIndex() == rest.staffIndex()
                    && n.positionInMeasure() > previous + .025f) {
                pulse += ScoreNoteTiming.writtenDurationBeats(n);
                previous = n.positionInMeasure();
            }
            if (n.followingRestBeats() == 0) continue;
            if (n.measureIndex() != rest.measureIndex() || n.staffIndex() != rest.staffIndex()
                    || n.staffCount() != 2 || n.followingRestBeats() != .5
                    || n.positionInMeasure() >= rest.positionInMeasure() || ++count > 1) return false;
        }
        // A legitimate rest on a complete line must not trigger a scan.
        return count == 1 && pulse > measureSpans(page, null)[rest.measureIndex()];
    }

    private static ScorePageInterpretation previewWithoutRest(ScorePageInterpretation page) {
        var notes = new ArrayList<>(page.notes());
        for (int i = 0; i < notes.size(); i++)
            if (notes.get(i).followingRestBeats() != 0) notes.set(i, notes.get(i).withFollowingRest(0));
        return page.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withRests(List.of());
    }

    private static boolean restOnFlag(ScorePageInterpretation a, ScorePageInterpretation b,
            byte[] labels, byte[] gray, int w, int h) {
        if (!b.rests().isEmpty() || b.measures().size() != a.measures().size()
                || b.notes().size() < a.notes().size() + 2 || b.notes().size() > 1024
                || labels == null || labels.length != (long) w * h) return false;
        var frame = StaffGeometryReview.frame(gray, w, h, b.measures().get(0).left(),
                b.measures().get(b.measures().size() - 1).right());
        if (frame == null) return false;
        var rest = a.rests().get(0);
        var region = a.measures().get(rest.measureIndex());
        float x = region.left() + (region.right() - region.left()) * rest.positionInMeasure();
        for (int i = 0; i < b.notes().size(); i++) {
            var n = b.notes().get(i);
            if (n.staffIndex() != rest.staffIndex() || n.measureIndex() != rest.measureIndex()
                    || n.beamCount() != 1 || n.stemDirection() == 0 || n.augmentationDots() != 0) continue;
            float axis = site(b, i).x;
            float distance = n.stemDirection() * (n.pageY() - rest.pageY()) / frame.step();
            if (Math.abs(axis - x) < .4f * frame.unitX() && distance > 1.5f && distance < 3
                    && printedAttack(b, i, frame, labels, gray, w, h, axis, true)
                    && sharedFlag(b.notes(), n, frame, axis)) return true;
        }
        return false;
    }


    // Two flag returns on a shared dyad stem can enclose a false whole.
    // Require an impossible value for this bar and two real sixteenth heads
    // sharing its exact column before considering an extra optical check.
    private static int disputedHook(ScorePageInterpretation page) {
        if (page == null || page.notes().size() > 1024 || page.openingPickup() || !page.rests().isEmpty()
                || page.meterChanges().size() != 1 || page.meterChanges().get(0).measureIndex() != 0
                || page.meterChanges().get(0).quarterBeats() >= 4 || !page.beamSource().groups().isEmpty()
                || !page.slurSource().spans().isEmpty() || !page.tremoloSource().pairs().isEmpty()) return -1;
        var notes = page.notes();
        int suspect = -1;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.unbeamedDurationBeats() != 4) continue;
            if (suspect >= 0 || n.staffCount() != 2 || n.stemDirection() != 0 || n.beamCount() != 0
                    || n.augmentationDots() != 0 || !plainOwner(n)
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()
                    || page.measures().get(n.measureIndex()).cadenceQuarterBeats() != 0) return -1;
            suspect = i;
        }
        if (suspect < 0) return -1;
        var n = notes.get(suspect);
        int heads = 0;
        for (var owner : notes) {
            if (owner == n || owner.measureIndex() != n.measureIndex() || owner.staffIndex() != n.staffIndex()
                    || Math.abs(owner.positionInMeasure() - n.positionInMeasure()) > .006f) continue;
            int steps = n.staffStep() - owner.staffStep();
            if (!plainOwner(owner) || owner.stemDirection() != 1 || owner.beamCount() != 2
                    || owner.augmentationDots() != 0 || steps < 4 || steps > 5 || (heads & 1 << steps) != 0) return -1;
            heads |= 1 << steps;
        }
        return heads == ((1 << 4) | (1 << 5)) ? suspect : -1;
    }

    // At both resolutions the supposed centre must lie on a continuous
    // shaft, with two returns on its right and blank paper on its left.
    private static boolean onDoubleHook(StaffGeometryReview.Pair frame, ScorePageInterpretation page, int i) {
        if (frame == null || frame.source() == null || frame.width() < 1 || i < 0) return false;
        var n = page.notes().get(i);
        var bar = page.measures().get(n.measureIndex());
        int w = frame.width(), h = frame.source().length / w;
        float gap = frame.unitX() * w;
        int x = Math.round((bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w);
        int y = Math.round(n.pageY() * h);
        if (!(gap >= 7 && gap <= 24 && x > gap && x + gap < w && y > 2 * gap && y + 3 * gap < h)) return false;
        byte[] raw = frame.source();
        int bottom = y + Math.round(1.75f * gap);
        for (int row = y - Math.round(gap); row <= bottom; row++)
            if ((raw[row * w + x] & 255) >= 160) return false;
        for (int dy = Math.round(.2f * gap); dy <= Math.round(.35f * gap); dy++)
            for (int col = x - Math.round(.68f * gap); col <= x - Math.round(.2f * gap); col++)
                if (Math.min(raw[(y - dy) * w + col] & 255, raw[(y + dy) * w + col] & 255) < 200) return false;
        var stem = new PairedTremoloInk.Stem(x, bottom, y - Math.round(1.35f * gap));
        return PairedTremoloInk.doubleHook(raw, w, h, stem, gap, 1, Math.max(2, Math.round(.24f * gap)));
    }

    private static StaffGeometryReview.Pair pairReview(ScorePageInterpretation score, ScoreMeterChange initial,
            int pageIndex,
            byte[] labels, byte[] source, int width, int height, boolean rhythm) {
        if (width >= 2048 || width < 1024 || score == null
                || pageIndex > 0 && score.keyChanges().isEmpty()
                || score.meterChanges().isEmpty() && (pageIndex > 0
                        || initial != null && (initial.numerator() != 4 || initial.denominator() != 4))) return null;
        boolean disputedRest = loneEighth(score);
        if (!disputedRest && strayQuarter(score)) {
            var rest = score.rests().get(0);
            var bar = score.measures().get(rest.measureIndex());
            var frame = StaffGeometryReview.frame(source, width, height, score.measures().get(0).left(),
                    score.measures().get(score.measures().size() - 1).right());
            float x = bar.left() + (bar.right() - bar.left()) * rest.positionInMeasure();
            if (flagOwner(score, rest, x, frame) < 0) return null;
            disputedRest = true;
        }
        if (disputedRest) score = previewWithoutRest(score);
        boolean timing = rhythm || disputedRest || disputedSubdivision(score, initial);
        int hook = timing ? -1 : disputedHook(score);
        for (var n : score.notes()) {
            if (!previewOwner(n, score.meterChanges().size() == 2) || !timing && (n.articulations() & NoteArticulation.ARTICULATIONS) != 0)
                return null;
        }
        var pair = StaffGeometryReview.undersampled(score, labels, source, width, height, timing || hook >= 0);
        if (hook >= 0 && pair != null && pair.unitX() * width > 7.5f && !onDoubleHook(pair, score, hook)) return null;
        return pair;
    }

    // Re-reading a small, dense system must resolve the clocks on both
    // staves without dropping a visible attack or a performance marking.
    static boolean restoresPair(ScorePageInterpretation a, ScorePageInterpretation b,
            StaffGeometryReview.Pair original, byte[] labels, byte[] gray, int width, int height) {
        if (original != null && a != null && b != null && strayQuarter(a)) {
            if (!b.rests().isEmpty() || b.measures().size() != a.measures().size()
                    || gray == null || labels == null || labels.length != (long)width * height) return false;
            var rest = a.rests().get(0);
            var region = a.measures().get(rest.measureIndex());
            float x = region.left() + (region.right() - region.left()) * rest.positionInMeasure();
            var detail = StaffGeometryReview.frame(gray, width, height, b.measures().get(0).left(),
                    b.measures().get(b.measures().size() - 1).right());
            int low = flagOwner(a, rest, x, original);
            int high = flagOwner(b, rest, x, detail);
            if (low < 0 || high < 0 || a.notes().get(low).staffStep() != b.notes().get(high).staffStep()
                    || !fullFlag(b, high, detail, labels, gray, width, height, site(b, high).x())) return false;
            a = a.withRests(List.of());
            var lane = new Lane(rest.measureIndex(), rest.staffIndex());
            var recovered = chordLines(b).get(lane);
            if (recovered == null || recovered.ambiguous || !samePulse(chordLines(a).get(lane), recovered))
                return false;
        } else if (original != null && a != null && b != null && loneEighth(a)) {
            if (!restOnFlag(a, b, labels, gray, width, height)) return false;
            a = previewWithoutRest(a);
        }
        if (original == null || a == null || labels == null || labels.length != (long) width * height
                || b == null || b.openingPickup() || !sameContext(a, b, true)
                || b.measures().size() < 3 || b.notes().size() < a.notes().size() - 1
                || a.notes().isEmpty() || !a.rests().isEmpty() || !sameClock(a, b)) return false;
        if (!a.keyChanges().equals(b.keyChanges()) && !(a.keyChanges().isEmpty()
                && b.keyChanges().size() == 1 && b.keyChanges().get(0).measureIndex() == 0
                && b.keyChanges().get(0).fifths() == 0 && a.firstMeasureNumber() <= 1)) return false;
        var first = b.measures().get(0);
        var last = b.measures().get(b.measures().size() - 1);
        var frame = StaffGeometryReview.frame(gray, width, height, first.left(), last.right());
        if (frame == null
                || Math.abs(frame.upper() - original.upper()) > .3f * original.step()
                || Math.abs(frame.lower() - original.lower()) > .3f * original.step()
                || Math.abs(frame.step() - original.step()) > .12f * original.step()
                || !StaffGeometryReview.joined(b, frame, gray, width, height)) return false;
        if (b.notes().size() < a.notes().size()) {
            int hook = disputedHook(a);
            if (!onDoubleHook(original, a, hook) || !onDoubleHook(frame, a, hook)
                    || a.measures().size() != b.measures().size()) return false;
            var owners = java.util.stream.IntStream.range(0, a.notes().size()).filter(i -> i != hook).boxed().toList();
            // The projected preview is only a comparator. The normal detailed
            // checks must explain every other changed flag and close all clocks.
            var projected = a.withNotes(owners.stream().map(a.notes()::get).toList(), owners);
            return closesChords(projected, b, null, frame);
        }
        // pairReview permits an absent meter only at the opening with a
        // common-time default. Require the same clock, now explicitly read.
        if (a.meterChanges().isEmpty() && a.measures().size() == b.measures().size())
            return closesChords(a.withMeterChanges(b.meterChanges()), b, null, frame);
        if (b.notes().size() == a.notes().size()) {
            int bars = b.measures().size();
            if (a.measures().size() == bars)
                return closesChords(a, b, null, frame)
                        || closesWithPitch(a, b, original, frame, labels, gray, width, height);
            if (a.notes().get(0).staffCount() == 2) {
                if (!StaffGeometryReview.unsupportedCut(a, b, original, frame)) return false;
            } else {
                // Two separately read hands can preserve every note but
                // double the clock. Require two rows and a return to the left.
                if (a.measures().size() != 2 * bars || a.notes().get(0).staffCount() != 1) return false;
                var upperEnd = a.measures().get(bars - 1);
                var lowerStart = a.measures().get(bars);
                if (!(upperEnd.right() - lowerStart.left() > .5f && upperEnd.bottom() <= lowerStart.top()))
                    return false;
            }
        }
        if (original.unitX() * original.width() > 7.501f) return false;
        var lines = chordLines(b);
        var spans = measureSpans(b, null);
        if (lines.size() != 2 * spans.length) return false;
        for (var entry : lines.entrySet()) {
            var line = entry.getValue();
            if (line.ambiguous || Math.abs(line.sum - spans[entry.getKey().bar()]) > .001) return false;
        }
        int remainingMarks = 0;
        for (var n : b.notes()) {
            if (n.articulations() != 0) remainingMarks++;
            float bottom = n.staffIndex() == 0 ? frame.upper() : frame.lower();
            if (Math.abs(n.pageY() + n.staffStep() * .5f * frame.step() - bottom) > .4f * frame.step()
                    // Incoming page-edge ink is only a hint. Keep the new hint for document assembly.
                    || !(markedOwner(n) || n.measureIndex() == 0 && (n.boundaryTies() & ~3) == 0
                            && markedOwner(n.withBoundaryTies(0)))) return false;
        }
        // Index by horizontal position so a long system need not compare every pair.
        boolean enlarged = frame.contrast() < Math.max(36, original.contrast() + 5);
        int[] heads = new int[width], links = new int[b.notes().size()];
        float[] xs = new float[links.length];
        for (int i = 0; i < links.length; i++) {
            float x = site(b, i).x;
            if (!(x >= 0 && x < 1)) return false;
            if (enlarged && !StaffGeometryReview.supported(original, frame, gray, labels,
                    width, height, x, b.notes().get(i))) return false;
            xs[i] = x;
            int column = (int) (x * width);
            links[i] = heads[column];
            heads[column] = i + 1;
        }
        float radius = 1.65f * original.unitX();
        int[] used = new int[b.notes().size()];
        for (int i = 0; i < a.notes().size(); i++) {
            var old = a.notes().get(i);
            if (!previewOwner(old, a.meterChanges().size() == 2)) return false;
            boolean grace = old.articulations() == NoteOrnament.GRACE;
            var before = site(a, i);
            int match = -1, adjacent = -1;
            float nearest = Float.POSITIVE_INFINITY;
            float runnerUp = Float.POSITIVE_INFINITY;
            if (!(before.x >= 0 && before.x < 1)) return false;
            int left = Math.max(0, (int) ((before.x - radius) * width));
            int right = Math.min(width - 1, (int) ((before.x + radius) * width));
            for (int x = left; x <= right; x++) {
                for (int j = heads[x] - 1; j >= 0; j = links[j] - 1) {
                    var n = b.notes().get(j);
                    if (old.staffCount() == 2 && n.staffIndex() != old.staffIndex()
                            || old.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                                    && n.clefBottomDiatonic() != old.clefBottomDiatonic()
                            || Math.abs(before.x - xs[j]) > radius
                            || Math.abs(before.y - n.pageY()) > .48f * original.step()) continue;
                    if (n.staffStep() != old.staffStep()) {
                        if (Math.abs(n.staffStep() - old.staffStep()) == 1
                                && (Math.abs(before.x - xs[j]) < .85f * original.unitX()
                                        || displacedPartner(a, i, b, j, original, frame, labels, gray, width, height) >= 0)
                                && Math.abs(before.y - n.pageY()) < .4f * original.step())
                            adjacent = adjacent == -1 ? j : -2;
                        continue;
                    }
                    float dx = Math.abs(before.x - xs[j]);
                    if (dx < nearest) {
                        runnerUp = nearest;
                        nearest = dx;
                        match = j;
                    } else runnerUp = Math.min(runnerUp, dx);
                }
            }
            // Repeated pitches can share the search window. Only an almost
            // coincident head can outrank a separate, well-spaced attack.
            if (Float.isFinite(runnerUp) && (nearest > .25f * original.unitX()
                    || runnerUp < 1.2f * original.unitX()
                    || old.measureIndex() != b.notes().get(match).measureIndex()
                    || Math.abs(before.y - b.notes().get(match).pageY()) > .18f * original.step()))
                return false;
            if (match < 0) {
                if (adjacent < 0 || grace
                        || a.measures().size() < b.measures().size()
                        || a.measures().size() == b.measures().size()
                                && (old.staffCount() != 2
                                        || old.measureIndex() != b.notes().get(adjacent).measureIndex()
                                        || !StaffGeometryReview.supported(original, frame, gray, labels, width,
                                                height, xs[adjacent], b.notes().get(adjacent)))
                        || old.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || old.writtenAccidental() != b.notes().get(adjacent).writtenAccidental()
                        || !(printedAttack(b, adjacent, frame, labels, gray, width, height, xs[adjacent], false)
                                || printedThird(b, adjacent, frame, labels, gray, width, height, xs[adjacent])))
                    return false;
                match = adjacent;
            }
            if (grace && !printedAttack(b, match, frame, labels, gray, width, height, xs[match], true)
                    && !(old.staffCount() == 2 && old.measureIndex() == b.notes().get(match).measureIndex()
                            && old.stemDirection() * b.notes().get(match).stemDirection() >= 0
                            && closesPulse(lines.get(new Lane(old.measureIndex(), old.staffIndex())), b.notes().get(match))
                            && fullFlag(b, match, frame, labels, gray, width, height, xs[match])))
                return false;
            var next = b.notes().get(match);
            if (old.articulations() == (NoteOrnament.SLIDE | NoteOrnament.STRAIGHT_APPROACH)
                    && (next.beamCount() != 2
                            || old.staffStep() != next.staffStep() || old.stemDirection() != next.stemDirection()
                            || !twinFlag(frame, xs[match], next)
                            || !StaffGeometryReview.clearApproach(frame, next, xs[match]))) return false;
            if ((old.articulations() & NoteArticulation.ARTICULATIONS) != next.articulations()) return false;
            if (next.articulations() != 0) {
                if (used[match] != 0 || old.staffCount() != next.staffCount()
                        || old.staffStep() != next.staffStep() || old.measureIndex() != next.measureIndex()
                        || old.writtenAccidental() != next.writtenAccidental()
                        || Math.abs(before.x - xs[match]) > .8f * original.unitX()) return false;
                remainingMarks--;
            }
            if (used[match] != 0) {
                int prior = used[match] - 1;
                if (prior < 0) return false;
                if (reunitedHead(a, prior, i, b, match, frame, labels, gray, width, height, xs[match])
                        || splitOval(a.notes().get(prior), old, b.notes().get(match),
                        Math.abs(site(a, prior).x - before.x), frame, labels, gray, width, height, xs[match])
                        || splitFlag(a.notes().get(prior), old, next, Math.abs(site(a, prior).x - before.x),
                                frame, labels, gray, width, height, b, match, xs[match])
                        || splitChordRim(a.notes().get(prior), old, next, original, before.x)
                                && printedAttack(b, match, frame, labels, gray, width, height, xs[match], true)) {
                    used[match] = -1;
                    continue;
                }
                int partner = displacedPartner(a, prior, i, b, match, original);
                if (partner < 0 || used[partner] != 0) return false;
                used[partner] = i + 1;
                continue;
            }
            used[match] = i + 1;
            if (old.writtenAccidental() != b.notes().get(match).writtenAccidental()
                    && !recoveredSign(old, b, match, frame, labels, xs[match])
                    && !(cancelledCarry(a, i, b, match) && StaffGeometryReview.sign(frame, gray, labels,
                            width, height, xs[match], b.notes().get(match).pageY()))) return false;
        }
        return remainingMarks == 0 || remainingMarks == 1 && b.notes().size() > a.notes().size()
                && sharedChordAccent(b.notes(), used, xs, frame, gray, width, height);
    }

    static boolean sharedChordAccent(List<ScoreNoteEvent> notes, int[] used, float[] xs,
            StaffGeometryReview.Pair frame, byte[] gray, int width, int height) {
        int extra = -1;
        for (int i = 0; i < notes.size(); i++) {
            if (used[i] != 0 || notes.get(i).articulations() == 0) continue;
            if (extra >= 0 || notes.get(i).articulations() != NoteArticulation.ACCENT) return false;
            extra = i;
        }
        if (extra < 0) return false;
        var n = notes.get(extra);
        if (n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.boundaryTies() != 0) return false;
        int owner = -1;
        for (int j = 0; j < notes.size(); j++) {
            var other = notes.get(j);
            if (extra == j || other.staffIndex() != n.staffIndex()
                    || Math.abs(xs[j] - xs[extra]) > .55f * frame.unitX()) continue;
            if (owner >= 0 || used[j] <= 0 || other.measureIndex() != n.measureIndex()
                    || other.articulations() != NoteArticulation.ACCENT || other.boundaryTies() != 0) return false;
            owner = j;
        }
        if (owner < 0) return false;
        var kept = notes.get(owner);
        float bottom = height * (n.staffIndex() == 0 ? frame.upper() : frame.lower());
        float gap = width * frame.unitX();
        var a = new NoteArticulationDetector.Anchor(xs[owner] * width, kept.pageY() * height, gap,
                n.staffIndex(), null, bottom - 4 * gap, bottom, n.staffIndex(), 2);
        var b = new NoteArticulationDetector.Anchor(xs[extra] * width, n.pageY() * height, gap,
                n.staffIndex(), null, bottom - 4 * gap, bottom, n.staffIndex(), 2);
        return DetachedArticulation.sharedAccent(kept, n, a, b, gray, width, height);
    }


    // A small raster can split a second into two successive attacks, with the
    // outer rim one step out. Require both printed heads and their common flag.
    private static int displacedPartner(ScorePageInterpretation a, int i, ScorePageInterpretation b, int j,
            StaffGeometryReview.Pair original, StaffGeometryReview.Pair frame,
            byte[] labels, byte[] gray, int width, int height) {
        var x = a.notes().get(i);
        var y = b.notes().get(j);
        if (!plainOwner(x) || !plainOwner(y) || x.staffCount() != 2 || x.staffIndex() != y.staffIndex()
                || x.measureIndex() != y.measureIndex() || x.clefBottomDiatonic() != y.clefBottomDiatonic()
                || x.stemDirection() * y.stemDirection() < 0 || x.beamCount() != 0 || x.unbeamedDurationBeats() != 1 || x.augmentationDots() > 1
                || y.beamCount() != 1 || y.augmentationDots() > 1 || x.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || x.writtenAccidental() != y.writtenAccidental() || Math.abs(x.staffStep() - y.staffStep()) != 1
                || Math.abs(x.pageY() - y.pageY()) >= .4f * original.step()) return -1;
        int sign = y.staffStep() - x.staffStep();
        float center = site(b, j).x;
        float offset = sign * (center - site(a, i).x) / original.unitX();
        if (x.augmentationDots() == 1 && (x.stemDirection() != 0 || sign != 1
                || y.augmentationDots() != 0 || !emptyRimSpace(frame, x, center))) return -1;
        if (offset < .55f || offset > 1.12f
                || !StaffGeometryReview.supported(original, frame, gray, labels, width, height, center, y)
                || !printedAttack(b, j, frame, labels, gray, width, height, center, true)
                || !sharedFlag(b.notes(), y, frame, center)) return -1;
        int partner = -1;
        for (int k = 0; k < a.notes().size(); k++) {
            var n = a.notes().get(k);
            if (n.staffIndex() != x.staffIndex() || n.measureIndex() != x.measureIndex()
                    || k == i || Math.abs(site(a, k).x - center) > .55f * original.unitX()) continue;
            if (partner >= 0 || n.staffStep() != y.staffStep() + sign || !plainOwner(n)
                    || n.writtenAccidental() != x.writtenAccidental() || n.augmentationDots() != y.augmentationDots()
                    || n.clefBottomDiatonic() != x.clefBottomDiatonic()
                    || n.beamCount() > 1 || n.stemDirection() != -sign) return -1;
            partner = k;
        }
        return partner;
    }

    // A sorted pitch mismatch can point to a different repetition of the target.
    // Reject competing owners within the same registration window.
    static int uniqueNeighbor(ScorePageInterpretation page, ScoreNoteEvent old,
            int step, float x, float radius) {
        int found = -1;
        for (int k = 0; k < page.notes().size(); k++) {
            var candidate = page.notes().get(k);
            if (candidate.measureIndex() != old.measureIndex() || candidate.staffIndex() != old.staffIndex()
                    || candidate.staffStep() != step || Math.abs(x - site(page, k).x) > radius) continue;
            if (found >= 0) return -1;
            found = k;
        }
        return found;
    }


    // A flag repair may coexist with one uncertain step. Recheck the clocks
    // only when both images support the same registered, unmarked head.
    private static boolean closesWithPitch(ScorePageInterpretation a, ScorePageInterpretation b,
            StaffGeometryReview.Pair original, StaffGeometryReview.Pair frame,
            byte[] labels, byte[] gray, int width, int height) {
        if (original.unitX() * original.width() > 7.501f) return false;
        var old = new ArrayList<>(a.notes());
        var next = new ArrayList<>(b.notes());
        old.sort(WRITTEN_ORDER);
        next.sort(WRITTEN_ORDER);
        int at = -1;
        for (int i = 0; i < old.size(); i++) {
            if (old.get(i).staffStep() == next.get(i).staffStep()) continue;
            if (at >= 0) return false;
            at = i;
        }
        if (at < 0) return false;
        var x = old.get(at);
        var y = next.get(at);
        int index = a.notes().indexOf(x);
        int target = uniqueNeighbor(b, x, y.staffStep(), site(a, index).x, 1.12f * original.unitX());
        int partner = target < 0 ? -1
                : displacedPartner(a, index, b, target, original, frame, labels, gray, width, height);
        if (partner >= 0) {
            var peer = a.notes().get(partner);
            var adjusted = new ArrayList<>(a.notes());
            adjusted.set(index, x.withStaffStep(y.staffStep()).withPositionInMeasure(peer.positionInMeasure())
                    .withBeamDotsAndStem(1, b.notes().get(target).augmentationDots(), x.stemDirection(), 0));
            adjusted.set(partner, peer.withBeamAndStem(1, peer.stemDirection(), 0));
            return recheckChords(a, adjusted, b, frame);
        }
        if (x.staffCount() != 2 || x.measureIndex() != y.measureIndex() || x.staffIndex() != y.staffIndex()
                || Math.abs(x.staffStep() - y.staffStep()) != 1 || !plainOwner(x) || !plainOwner(y)
                || x.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || x.writtenAccidental() != y.writtenAccidental() || x.beamCount() != y.beamCount()
                || x.stemDirection() != y.stemDirection() || x.unbeamedDurationBeats() != y.unbeamedDurationBeats()
                || Math.abs(x.pageY() - y.pageY()) > .35f * original.step()) return false;
        int i = a.notes().indexOf(x), j = b.notes().indexOf(y);
        float center = site(b, j).x;
        if (Math.abs(site(a, i).x - center) > .6f * original.unitX()
                || !StaffGeometryReview.supported(original, frame, gray, labels, width, height, center, y)
                || !printedAttack(b, j, frame, labels, gray, width, height, center, false)) return false;
        var copy = new ArrayList<>(a.notes());
        copy.set(i, x.withStaffStep(y.staffStep()));
        return recheckChords(a, copy, b, frame);
    }

    private static boolean recheckChords(ScorePageInterpretation a, List<ScoreNoteEvent> copy,
            ScorePageInterpretation b, StaffGeometryReview.Pair frame) {
        var ids = new ArrayList<Integer>(copy.size());
        for (int id = 0; id < copy.size(); id++) ids.add(id);
        return closesChords(a.withNotes(copy, ids), b, null, frame);
    }

    // Two touching heads can quantize to one step. Keep both only when
    // their vertical order agrees with a separately read adjacent dyad.
    private static int displacedPartner(ScorePageInterpretation a, int i, int j, ScorePageInterpretation b,
            int match, StaffGeometryReview.Pair frame) {
        var first = a.notes().get(i);
        var second = a.notes().get(j);
        var owner = b.notes().get(match);
        float dy = first.pageY() - second.pageY();
        if (first.measureIndex() != second.measureIndex() || first.stemDirection() == 0
                || first.stemDirection() != second.stemDirection()
                || first.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || second.writtenAccidental() != first.writtenAccidental()
                || owner.writtenAccidental() != first.writtenAccidental()
                || Math.abs(site(a, i).x - site(a, j).x) > .82f * frame.unitX()
                || Math.abs(dy) < .3f * frame.step() || Math.abs(dy) > .65f * frame.step()) return -1;
        int result = -1;
        for (int k = 0; k < b.notes().size(); k++) {
            var peer = b.notes().get(k);
            if (k == match || peer.measureIndex() != owner.measureIndex()
                    || peer.staffIndex() != owner.staffIndex()
                    || Math.abs(peer.positionInMeasure() - owner.positionInMeasure()) > .006f) continue;
            if (result >= 0 || Math.abs(owner.staffStep() - peer.staffStep()) != 1
                    || peer.writtenAccidental() != owner.writtenAccidental()
                    || peer.clefBottomDiatonic() != owner.clefBottomDiatonic()
                    || (peer.pageY() - owner.pageY()) * dy <= 0
                    || Math.abs(peer.pageY() - first.pageY()) > .36f * frame.step()
                    || Math.abs(owner.pageY() - second.pageY()) > .36f * frame.step()) return -1;
            result = k;
        }
        return result;
    }

    private static boolean plainOwner(ScoreNoteEvent n) {
        return metrical(n) && n.articulations() == 0 && !n.tiedFromPrevious() && n.boundaryTies() == 0
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.harmonicSemitones() == 0
                && n.octaveShift() == 0 && n.openStringTouch() == null && !n.crossStaffBeam()
                && n.tupletDivisor() == 1 && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && Float.isFinite(n.positionInMeasure() + n.pageY());
    }

    // The miniature preview can merge a sign with the barline or a chord.
    // Only recover a new sign where the detail labels, printed strokes and
    // registered pitch agree. A natural must cancel an earlier sharp.
    static boolean recoveredSign(ScoreNoteEvent old, ScorePageInterpretation page, int index,
            StaffGeometryReview.Pair frame, byte[] labels, float x) {
        var n = page.notes().get(index);
        if (old.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || old.staffCount() != 2 || n.staffCount() != 2
                || old.measureIndex() != n.measureIndex() || old.staffIndex() != n.staffIndex()
                || old.staffStep() != n.staffStep() || old.clefBottomDiatonic() != n.clefBottomDiatonic()
                || n.staffStep() % 2 == 0 || !plainOwner(n) || !plainOwner(old)) return false;
        int w = frame.width(), h = frame.source().length / w;
        float gap = frame.unitX() * w, cx = x * w;
        float y = ((n.staffIndex() == 0 ? frame.upper() : frame.lower()) - n.staffStep() * .5f * frame.step()) * h;
        if (!(gap >= 9 && gap <= 11 && cx >= 3 * gap && cx < w && y >= 2 * gap && y < h - 2 * gap)
                || Math.abs(y - old.pageY() * h) > .2f * gap || Math.abs(y - n.pageY() * h) > .2f * gap
                || !StaffGeometryReview.sign(frame, frame.source(), labels, w, h, x, n.pageY())) return false;
        if (n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP)
            return PrintedLocalAccidentalInk.compactSharp(frame.source(), frame.source(),
                    w, h, cx - 1.3f * gap, y, gap);
        return n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                && earlierMark(page, n, ScoreNoteEvent.ACCIDENTAL_SHARP)
                && PrintedNaturalStrokes.labeled(frame.source(), w, cx, y, (int) gap);
    }

    // A second split into separate attacks can place a stem fragment where a
    // dot would be. Preserve even a faint dot in the original space.
    static boolean emptyRimSpace(StaffGeometryReview.Pair frame, ScoreNoteEvent rim, float center) {
        int w = frame.width(), h = frame.source().length / w;
        float gap = w * frame.unitX(), cy = (rim.staffIndex() == 0 ? frame.upper() : frame.lower()) * h
                - rim.staffStep() * .5f * gap;
        if (rim.staffStep() % 2 == 0 || !(gap >= 9 && cy > gap && cy + gap < h)) return false;
        int left = Math.round(center * w + .16f * gap), right = Math.round(center * w + 1.9f * gap);
        if (left < 0 || right >= w) return false;
        for (int y = Math.round(cy - .14f * gap); y <= cy + .14f * gap; y++)
            for (int col = left; col <= right; col++)
                if ((frame.source()[y * w + col] & 255) < 204) return false;
        return true;
    }


    private static boolean cancelledCarry(ScorePageInterpretation a, int i, ScorePageInterpretation b, int j) {
        var old = a.notes().get(i);
        var next = b.notes().get(j);
        if (next.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                || Math.abs(old.writtenAccidental()) != 1) return false;
        return earlierMark(a, old, old.writtenAccidental()) && earlierMark(b, next, old.writtenAccidental());
    }

    private static boolean earlierMark(ScorePageInterpretation page, ScoreNoteEvent note, int mark) {
        for (var n : page.notes())
            if (n.measureIndex() == note.measureIndex() && n.staffIndex() == note.staffIndex()
                    && n.staffStep() == note.staffStep() && n.positionInMeasure() < note.positionInMeasure()
                    && n.writtenAccidental() == mark) return true;
        return false;
    }


    // A preview may split two hands into consecutive systems. Only collapse
    // identical signatures at a return to the left margin.
    private static boolean sameClock(ScorePageInterpretation a, ScorePageInterpretation b) {
        if (b.meterChanges().size() != 1 || b.meterChanges().get(0).measureIndex() != 0) return false;
        if (a.meterChanges().equals(b.meterChanges())) return true;
        var meter = b.meterChanges().get(0);
        if (a.meterChanges().isEmpty()) return a.measures().size() >= b.measures().size()
                && meter.numerator() == 4 && meter.denominator() == 4;
        if (a.measures().size() <= b.measures().size()) return false;
        if (a.meterChanges().size() != 2 || !a.meterChanges().get(0).equals(meter)
                || a.notes().get(0).staffCount() != 1) return false;
        var again = a.meterChanges().get(1);
        int i = again.measureIndex();
        return i > 0 && i < a.measures().size() && again.numerator() == meter.numerator()
                && again.denominator() == meter.denominator()
                && a.measures().get(i - 1).right() - a.measures().get(i).left() > .5f;
    }

    // A detached performance mark may survive a reread only on the same written attack.
    private static boolean markedOwner(ScoreNoteEvent n) {
        if (n.articulations() == 0) return plainOwner(n);
        return n.staffCount() == 2 && (n.articulations() & ~NoteArticulation.ARTICULATIONS) == 0
                && plainOwner(n.withArticulations(0));
    }

    // In a split reading a full-sized dyad can be labeled as grace notes.
    // Only the complete outline of the same chord may overrule that label.
    private static boolean previewOwner(ScoreNoteEvent n, boolean repeatedMeter) {
        if (markedOwner(n)) return true;
        if (n.staffCount() == 2 && n.articulations() == NoteOrnament.GRACE)
            return plainOwner(n.withArticulations(0));
        if (n.staffCount() != 1 || !repeatedMeter || n.visualSize() != ScoreNoteEvent.VisualSize.FULL)
            return false;
        return (n.articulations() == NoteOrnament.GRACE || n.beamCount() == 1
                && n.articulations() == (NoteOrnament.SLIDE | NoteOrnament.STRAIGHT_APPROACH))
                && plainOwner(n.withArticulations(0));
    }

    private static boolean printedAttack(ScorePageInterpretation page, int index, StaffGeometryReview.Pair frame,
            byte[] labels, byte[] gray, int width, int height, float x, boolean requireChord) {
        var n = page.notes().get(index);
        int offset = 0;
        for (var peer : page.notes()) {
            if (peer == n || peer.measureIndex() != n.measureIndex() || peer.staffIndex() != n.staffIndex()
                    || Math.abs(peer.positionInMeasure() - n.positionInMeasure()) > .006f) continue;
            if (offset != 0 || Math.abs(peer.staffStep() - n.staffStep()) != 1) return false;
            offset = peer.staffStep() - n.staffStep();
        }
        return (!requireChord || offset != 0) && StaffGeometryReview.outline(frame, labels, gray, width, height,
                x, n.pageY(), n.staffStep(), n.staffIndex(), offset);
    }


    // Two full heads a line apart produce two wide lobes and a narrow
    // waist. Unlike a second, neither head should project sideways.
    static boolean printedThird(ScorePageInterpretation page, int index,
            StaffGeometryReview.Pair frame, byte[] labels, byte[] gray, int w, int h, float x) {
        var n = page.notes().get(index);
        ScoreNoteEvent peer = null;
        for (var other : page.notes()) {
            if (other == n || n.measureIndex() != other.measureIndex() || n.staffIndex() != other.staffIndex()
                    || Math.abs(n.positionInMeasure() - other.positionInMeasure()) > .006f) continue;
            if (peer != null || Math.abs(other.staffStep() - n.staffStep()) != 2
                    || n.stemDirection() == 0 || other.stemDirection() != n.stemDirection()
                    || n.beamCount() != other.beamCount() || n.articulations() != 0 || other.articulations() != 0
                    || other.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return false;
            peer = other;
        }
        if (peer == null) return false;
        float gap = frame.step() * h;
        float base = (n.staffIndex() == 0 ? frame.upper() : frame.lower()) * h;
        float upper = base - .5f * gap * Math.max(n.staffStep(), peer.staffStep());
        if (gap < 9 || Math.abs(Math.min(n.pageY(), peer.pageY()) * h - upper) > .14f * gap
                || Math.abs(Math.max(n.pageY(), peer.pageY()) * h - upper - gap) > .14f * gap) return false;
        int cx = Math.round(x * w), radius = Math.round(1.3f * gap);
        int lo = Math.round(upper - .8f * gap), hi = Math.round(upper + 1.8f * gap);
        if (lo < 0 || hi >= h || cx < radius || cx + radius >= w) return false;
        int top = 0, bottom = 0, waist = Integer.MAX_VALUE;
        for (int row = lo; row <= hi; row++) {
            int ink = 0;
            for (int col = cx - radius; col <= cx + radius; col++) {
                int at = row * w + col;
                if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD && (gray[at] & 255) < 170) ink++;
            }
            float dy = (row - upper) / gap;
            if (ink > 1.45f * gap || (dy < -.65f || dy > 1.65f) && ink >= .35f * gap) return false;
            if (dy > -.25f && dy < .25f && ink >= .85f * gap) top++;
            if (dy > .75f && dy < 1.25f && ink >= .85f * gap) bottom++;
            if (dy > .35f && dy < .65f) waist = Math.min(waist, ink);
        }
        return top >= .28f * gap && bottom >= .28f * gap && waist < .75f * gap;
    }

    // A label on the outer rim of a beamed second can suggest a third pitch.
    // Require the original paper to be clear where that outer lobe would extend.
    static boolean splitChordRim(ScoreNoteEvent a, ScoreNoteEvent b, ScoreNoteEvent owner,
            StaffGeometryReview.Pair frame, float x) {
        if (a.staffCount() != 2 || a.staffIndex() != b.staffIndex()
                || a.measureIndex() != b.measureIndex() || a.measureIndex() != owner.measureIndex()
                || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .006f
                || a.stemDirection() != b.stemDirection() || owner.stemDirection() != 0
                || a.articulations() != 0 || b.articulations() != 0
                || a.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || b.writtenAccidental() != a.writtenAccidental() || owner.writtenAccidental() != a.writtenAccidental()
                || Math.abs(a.staffStep() - b.staffStep()) != 1 || a.beamCount() <= 0
                || a.beamCount() != b.beamCount() || a.beamCount() != owner.beamCount()
                || Math.abs(a.pageY() - b.pageY()) >= .4f * frame.step()) return false;
        var rim = owner.staffStep() == a.staffStep() ? b : a;
        int sign = owner.staffStep() - rim.staffStep();
        // One shaft may have been assigned to both fragments of the displaced
        // head. The extra rim must lie on the stem side, much closer than a
        // real second, and the reread must retain the unstemmed chord member.
        if (a.stemDirection() != 0 && (sign * a.stemDirection() != -1
                || Math.abs(a.pageY() - b.pageY()) >= .25f * frame.step()
                || Math.abs(a.pageY() - owner.pageY()) >= .3f * frame.step()
                || Math.abs(b.pageY() - owner.pageY()) >= .3f * frame.step()
                || a.augmentationDots() != 0 || b.augmentationDots() != 0 || owner.augmentationDots() != 0))
            return false;
        float bottom = owner.staffIndex() == 0 ? frame.upper() : frame.lower();
        int w = frame.width(), h = frame.source().length / w;
        float gap = frame.step() * h;
        int y = Math.round((bottom - .5f * rim.staffStep() * frame.step()) * h + sign * gap * .22f);
        int left = Math.round(x * w - gap * 1.5f), right = Math.round(x * w + gap * 1.5f);
        if (Math.abs(sign) != 1 || y <= 0 || y >= h - 1 || left < 0 || right >= w) return false;
        for (int row : new int[] {y, y + sign}) {
            int ink = 0;
            for (int col = left; col <= right; col++) if ((frame.source()[row * w + col] & 255) < 145) ink++;
            if (ink > .65f * gap) return false;
        }
        return true;
    }

    // An oval cut in two by a rule may be counted twice. Require a single
    // full-size silhouette on the same shaft at the registered pitch.
    // A single oval can split into two pieces after the staves separate.
    // Require the same shaft, a complete head and an independently read
    // flag in the connected system. Never discard a written pitch change.
    // An isolated grace candidate must have the size and flag of a
    // regular note and finish the beat started by its printed partner.
    private static boolean closesPulse(ChordLine line, ScoreNoteEvent note) {
        if (line == null || line.ambiguous) return false;
        double time = 0;
        ScoreNoteEvent previous = null;
        for (var n : line.starts) {
            time += ScoreNoteTiming.writtenDurationBeats(n);
            if (n == note)
                return time % 1 == 0 && previous != null && previous.beamCount() == 1
                        && (note.beamCount() == 2 && previous.augmentationDots() == 1
                                || note.beamCount() == 1 && previous.augmentationDots() == 0);
            previous = n;
        }
        return false;
    }

    // A rule through a note can separate the upper and lower lobes.
    // Verify their centre against a single outline on the same shaft.
    static boolean sameShaft(ScoreNoteEvent a, ScoreNoteEvent b, ScoreNoteEvent owner) {
        return a.staffCount() == 2 && b.staffCount() == 2 && owner.staffCount() == 2
                && a.staffIndex() == b.staffIndex() && b.staffIndex() == owner.staffIndex()
                && a.measureIndex() == b.measureIndex() && b.measureIndex() == owner.measureIndex()
                && plainOwner(a) && plainOwner(b) && plainOwner(owner)
                && a.stemDirection() != 0 && a.stemDirection() == b.stemDirection()
                && b.stemDirection() == owner.stemDirection() && b.staffStep() == owner.staffStep()
                && Math.abs(a.staffStep() - b.staffStep()) <= 1 && a.beamCount() == b.beamCount()
                && a.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && b.writtenAccidental() == a.writtenAccidental() && owner.writtenAccidental() == a.writtenAccidental();
    }

    private static boolean reunitedHead(ScorePageInterpretation preview, int first, int second,
            ScorePageInterpretation detail, int index, StaffGeometryReview.Pair frame,
            byte[] labels, byte[] gray, int w, int h, float x) {
        var a = preview.notes().get(first);
        var b = preview.notes().get(second);
        var owner = detail.notes().get(index);
        if (!sameShaft(a, b, owner) || a.augmentationDots() != 0
                || Math.abs(a.pageY() - b.pageY()) > .66f * frame.step()) return false;
        if (b.augmentationDots() == 1 && owner.augmentationDots() == 1)
            return a.positionInMeasure() == b.positionInMeasure() && a.staffStep() != b.staffStep()
                    && a.beamCount() == 1 && owner.beamCount() == 1
                    && printedAttack(detail, index, frame, labels, gray, w, h, x, true)
                    && sharedFlag(detail.notes(), owner, frame, x);
        return b.augmentationDots() == 0 && a.beamCount() < owner.beamCount()
                && Math.abs(site(preview, first).x - site(preview, second).x) < .8f * frame.unitX()
                && Math.abs(.5f * (a.pageY() + b.pageY()) - owner.pageY()) < .25f * frame.step()
                && fullFlag(detail, index, frame, labels, gray, w, h, x);
    }

    private static boolean fullFlag(ScorePageInterpretation page, int index,
            StaffGeometryReview.Pair frame, byte[] labels, byte[] gray, int w, int h, float x) {
        var next = page.notes().get(index);
        if (next.augmentationDots() != 0 || !plainOwner(next)
                || !StaffGeometryReview.outline(frame, labels, gray, w, h,
                        x, next.pageY(), next.staffStep(), next.staffIndex(), 0)) return false;
        if (next.beamCount() == 2) return twinFlag(frame, x, next);
        if (next.beamCount() != 1 || next.stemDirection() == 0) return false;
        float gap = frame.unitX() * w;
        var stem = PairedTremoloInk.stem(gray, w, h, x * w, next.pageY() * h, gap, next.stemDirection());
        return stem != null && FloatingTremoloPairs.printedFlag(gray, w, h, stem, gap, next.stemDirection() > 0);
    }

    private static boolean splitFlag(ScoreNoteEvent a, ScoreNoteEvent b, ScoreNoteEvent owner, float dx,
            StaffGeometryReview.Pair frame, byte[] labels, byte[] gray, int w, int h,
            ScorePageInterpretation page, int j, float x) {
        if (a.staffCount() != 1 || b.staffCount() != 1 || owner.staffCount() != 2
                || a.measureIndex() != b.measureIndex() || Math.abs(a.staffStep() - b.staffStep()) != 1
                || owner.staffStep() != b.staffStep() || owner.articulations() != 0
                || a.articulations() != 0 || b.articulations() != 0
                || a.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || a.writtenAccidental() != b.writtenAccidental() || a.writtenAccidental() != owner.writtenAccidental()
                || a.stemDirection() == 0 || a.stemDirection() != b.stemDirection()
                || b.stemDirection() != owner.stemDirection() || a.beamCount() != 0
                || dx > .8f * frame.unitX() || Math.abs(a.pageY() - b.pageY()) > .66f * frame.step()
                || Math.abs(.5f * (a.pageY() + b.pageY()) - owner.pageY()) > .25f * frame.step()
                || !printedAttack(page, j, frame, labels, gray, w, h, x, false)) return false;
        if (b.beamCount() == 1 && owner.beamCount() == 1 && dx < .1f * frame.unitX())
            return sharedFlag(page.notes(), owner, frame, x);
        if (b.beamCount() != 0) return false;
        if (owner.beamCount() == 2) return twinFlag(frame, x, owner);
        if (owner.beamCount() != 1) return false;
        float g = frame.unitX() * w;
        var stem = PairedTremoloInk.stem(gray, w, h, x * w, owner.pageY() * h, g, owner.stemDirection());
        return stem != null && FloatingTremoloPairs.printedFlag(gray, w, h, stem, g, owner.stemDirection() > 0);
    }

    private static boolean splitOval(ScoreNoteEvent a, ScoreNoteEvent b,
            ScoreNoteEvent owner, float dx, StaffGeometryReview.Pair frame,
            byte[] labels, byte[] gray, int width, int height, float x) {
        return a.measureIndex() == b.measureIndex() && a.staffIndex() == b.staffIndex()
                && a.stemDirection() != 0 && a.stemDirection() == b.stemDirection()
                && a.stemDirection() == owner.stemDirection()
                && a.articulations() == 0 && b.articulations() == 0
                && a.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && b.writtenAccidental() == a.writtenAccidental()
                && owner.writtenAccidental() == a.writtenAccidental()
                && Math.abs(a.staffStep() - b.staffStep()) == 1
                && dx < .8f * frame.unitX() && Math.abs(a.pageY() - b.pageY()) < .55f * frame.step()
                && a.beamCount() == b.beamCount() && a.beamCount() == owner.beamCount()
                && a.beamCount() > 0 && StaffGeometryReview.outline(frame, labels, gray,
                        width, height, x, owner.pageY(), owner.staffStep(), owner.staffIndex(), 0);
    }

    // A retry can lose the explicit neutral signature near a blurred clef.
    // Keep that opening only when it agrees with the caller's starting key.
    static ScorePageInterpretation keepOpeningKey(ScorePageInterpretation primary,
            ScorePageInterpretation retry, ReviewRequest request, int initialKey) {
        if (request == null || request.pair() == null || initialKey != 0 || retry == null
                || !retry.keyChanges().isEmpty() || primary.keyChanges().size() != 1) return retry;
        var key = primary.keyChanges().get(0);
        return key.measureIndex() == 0 && key.fifths() == initialKey
                ? retry.withKeyChanges(primary.keyChanges()) : retry;
    }
}
