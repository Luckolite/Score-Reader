// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.stream.IntStream;

/** Independent groups of three aligned to the other staff's quarter pulses.
 * A held note may take over from the moving voice before the end of the bar.
 */
final class AnchoredTripletRuns {
    private AnchoredTripletRuns() {}

    private record Lane(int measure, int staff) {}
    private record Run(int beat, List<Integer> owners, int held) {}

    static ScorePageInterpretation restore(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] labels, byte[] gray, byte[] raw, int w, int h) {
        if (gray == null || labels == null || w <= 0 || h <= 0 || gray.length != (long) w * h
                || labels.length != gray.length) return score;
        var runs = runs(score, inherited, false);
        if (runs.isEmpty()) return score;
        var notes = score.notes();
        var bars = score.measures();
        var beams = score.beamSource();
        var staffs = OmrScoreInterpreter.techniqueStaffs(labels, gray, w, h, bars);
        var changed = new ArrayList<>(notes);
        for (var run : runs) {
            var ids = run.owners;
            var n = notes.get(ids.get(0));
            var bar = bars.get(n.measureIndex());
            var line = staffs.stream().filter(s -> s.index() == n.staffIndex() && s.count() == 2
                            && (s.top() + s.bottom()) * .5f / h >= bar.top()
                            && (s.top() + s.bottom()) * .5f / h <= bar.bottom())
                    .min(Comparator.comparingDouble(s ->
                            Math.abs((s.top() + s.bottom()) * .5f / h - n.pageY()))).orElse(null);
            if (line == null) continue;
            float gap = line.gap();
            var rails = new ArrayList<List<Integer>>();
            for (int i = 0; i < ids.size(); i += 3) {
                var tips = new PairedTremoloInk.Stem[3];
                for (int j = 0; j < 3; j++) {
                    var note = notes.get(ids.get(i + j));
                    float x = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * w;
                    if (note.augmentationDots() > 0 && WrappedTripletDotInk.hasIndependentCore(
                            gray, w, h, x, note.pageY() * h, x + 2.5f * gap, gap)) {
                        // The next accidental can put a crossbar inside the dot window.
                        if (i + j + 1 >= ids.size()) break;
                        var next = notes.get(ids.get(i + j + 1));
                        float nx = (bar.left() + next.positionInMeasure() * (bar.right() - bar.left())) * w;
                        int center = PrintedNaturalStrokes.find(gray, raw, w, h, nx, next.pageY() * h, gap);
                        if (center < x + .8f * gap || center > x + 1.5f * gap
                                || Math.abs(note.pageY() - next.pageY()) * h > gap) break;
                    }
                    tips[j] = PairedTremoloInk.stem(gray, w, h, x, note.pageY() * h, gap, note.stemDirection());
                }
                if (!isolatedBeam(gray, w, h, gap, notes.get(ids.get(i)).stemDirection(), tips)) break;
                rails.add(List.of(1, 1));
            }
            if (rails.size() * 3 != ids.size()) continue;
            var next = ClosedArpeggioTriplets.replaceGroups(beams, ids, rails, rails.size());
            if (next == beams) continue;
            beams = next;
            for (int id : ids) {
                var owner = notes.get(id);
                changed.set(id, owner.withBeamDotsAndStem(1, 0, owner.stemDirection(), 0).withTupletRatio(3, 2));
            }
        }
        return beams == score.beamSource() ? score : score.withBeamSource(beams)
                .withNotes(changed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    // Rebuild timing only from retained beam owners. A detector's transient
    // note indices can change after layout, rest and grace-note corrections.
    static IdentityHashMap<ScoreNoteEvent, Double> onsets(ScorePageInterpretation score) {
        var times = new IdentityHashMap<ScoreNoteEvent, Double>();
        var beams = score.beamSource();
        var groups = new java.util.HashSet<List<ScoreBeamSource.Anchor>>();
        for (var group : beams.groups()) {
            if (group.tupletMark() != ScoreBeamSource.TupletMark.UNNUMBERED
                    || !group.bridges().equals(List.of(1, 1)) || !group.hooks().isEmpty()
                    || group.columns().stream().anyMatch(c -> c.members().size() != 1)) continue;
            groups.add(group.columns().stream().map(c -> c.members().get(0)).toList());
        }
        if (groups.size() < 2) return times;
        var notes = score.notes();
        for (var run : runs(score, null, true)) {
            var origins = run.owners.stream().map(i -> beams.noteOrigins().get(i).orElse(null)).toList();
            boolean complete = true;
            for (int i = 0; i < origins.size(); i += 3)
                if (!groups.contains(origins.subList(i, i + 3))) complete = false;
            if (!complete) continue;
            for (int i = 0; i < run.owners.size(); i++)
                times.put(notes.get(run.owners.get(i)), run.beat + i / 3.0);
            if (run.held >= 0) times.put(notes.get(run.held), run.beat + run.owners.size() / 3.0);
        }
        return times;
    }

    private static List<Run> runs(ScorePageInterpretation score, ScoreMeterChange inherited, boolean retained) {
        var notes = score.notes();
        var result = new ArrayList<Run>();
        var lanes = new HashMap<Lane, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == 2)
                lanes.computeIfAbsent(new Lane(n.measureIndex(), n.staffIndex()), k -> new ArrayList<>()).add(i);
        }
        for (var entry : lanes.entrySet()) {
            var lane = entry.getKey();
            var row = entry.getValue();
            var other = lanes.get(new Lane(lane.measure, 1 - lane.staff));
            if (row.size() < 7 || other == null || other.size() < 2
                    || lane.measure == 0 && score.openingPickup()
                    || score.measures().get(lane.measure).cadenceQuarterBeats() != 0) continue;
            var meter = inherited;
            for (var change : score.meterChanges()) if (change.measureIndex() <= lane.measure) meter = change;
            if (meter != null && (meter.numerator() != 4 || meter.denominator() != 4)) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            float start = notes.get(row.get(0)).positionInMeasure();
            if (start > .13f) continue;
            // A prefix must hand off to a sustain filling the unused beats.
            // A suffix needs a full beat of separation from the opening attack.
            for (int offset = 0; offset <= 1; offset++) {
                int at = offset;
                int beat = offset;
                while (beat < 4 && at + 2 < row.size()) {
                    var first = notes.get(row.get(at));
                    float x = first.positionInMeasure();
                    if (Math.abs(4 * (x - start) / (1 - start) - beat) > .16
                            || other.stream().noneMatch(i -> Math.abs(notes.get(i).positionInMeasure() - x) < .02f)
                            || !triple(notes, row, at, retained)) break;
                    at += 3;
                    beat++;
                }
                if (beat - offset < 2) continue;
                int held = -1;
                if (beat == 4) {
                    if (at != row.size() || offset == 0) continue;
                } else {
                    if (offset != 0 || at == row.size()) continue;
                    held = row.get(at);
                    var n = notes.get(held);
                    if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                            || n.crossStaffBeam() || n.leadingRestBeats() != 0
                            || n.unbeamedDurationBeats() != 4 - beat || n.augmentationDots() != 0
                            || n.beamCount() != 0 || n.tupletDivisor() != 1
                            || Math.abs(4 * (n.positionInMeasure() - start) / (1 - start) - beat) > .26) continue;
                }
                final int end = beat;
                if (score.rests().stream().anyMatch(r -> r.measureIndex() == lane.measure
                        && r.staffIndex() == lane.staff && r.positionInMeasure() < start + end * (1 - start) / 4))
                    continue;
                result.add(new Run(offset, List.copyOf(row.subList(offset, at)), held));
                break;
            }
        }
        return result;
    }

    private static boolean triple(List<ScoreNoteEvent> notes, List<Integer> row, int at, boolean retained) {
        var a = notes.get(row.get(at));
        var b = notes.get(row.get(at + 1));
        var c = notes.get(row.get(at + 2));
        float left = b.positionInMeasure() - a.positionInMeasure();
        float right = c.positionInMeasure() - b.positionInMeasure();
        if (Math.min(left, right) < .04f || Math.max(left, right) > .105f
                || Math.max(left, right) > 1.5f * Math.min(left, right)) return false;
        int beams = 0;
        for (var n : List.of(a, b, c)) {
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.stemDirection() == 0 || n.stemDirection() != a.stemDirection() || n.crossStaffBeam()
                    || n.beamCount() > 1 || n.unbeamedDurationBeats() > 1 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || n.tupletDivisor() != (retained ? 3 : 1)
                    || retained && (n.tupletNormalNotes() != 2 || n.augmentationDots() != 0)) return false;
            beams += n.beamCount();
        }
        return beams >= (retained ? 3 : 2);
    }

    // A stem can extend through a beam into a hairpin or stop at a staff
    // line. Fit each pair of tips, but require the strip across both gaps.
    static boolean isolatedBeam(byte[] gray, int w, int h, float gap, int dir, PairedTremoloInk.Stem[] tips) {
        if (!(gap >= 8 && gap <= 36)) return false;
        for (var tip : tips) if (tip == null) return false;
        int a = tips[0].x(), b = tips[1].x(), c = tips[2].x();
        if (b - a < gap || c - b < gap || c - a > 8 * gap || a < gap || c + gap >= w) return false;
        int pad = Math.round(.22f * gap), reach = Math.round(.82f * gap);
        for (int i = 0; i < 3; i++) {
            var x = tips[i];
            var y = tips[(i + 1) % 3];
            float slope = (float) (y.endY() - x.endY()) / (y.x() - x.x());
            if (Math.abs(slope) > .6f) continue;
            float intercept = x.endY() + dir * gap * .35f - slope * x.x();
            if (coverage(gray, w, h, gap, slope, intercept, a + pad, b - pad) >= .8f
                    && coverage(gray, w, h, gap, slope, intercept, b + pad, c - pad) >= .8f
                    && coverage(gray, w, h, gap, slope, intercept, a - reach, a - pad) < .3f
                    && coverage(gray, w, h, gap, slope, intercept, c + pad, c + reach) < .3f
                    && !secondBeam(gray, w, h, gap, slope, intercept, dir, a + pad, c - pad)) return true;
        }
        return false;
    }

    private static boolean secondBeam(byte[] ink, int w, int h, float gap, float slope,
            float intercept, int dir, int from, int to) {
        for (float delta : new float[] {.7f, .95f, 1.2f})
            if (coverage(ink, w, h, gap, slope, intercept + dir * delta * gap, from, to) >= .55f)
                return true;
        return false;
    }

    private static float coverage(byte[] ink, int w, int h, float gap, float slope,
            float intercept, int from, int to) {
        int hits = 0, limit = Math.round(gap);
        for (int x = from; x <= to; x++) {
            int y = Math.round(intercept + slope * x);
            if (y < limit || y + limit >= h || (ink[y * w + x] & 255) >= 165) continue;
            int top = y, bottom = y;
            while (top > y - limit && (ink[(top - 1) * w + x] & 255) < 165) top--;
            while (bottom < y + limit && (ink[(bottom + 1) * w + x] & 255) < 165) bottom++;
            int thickness = bottom - top + 1;
            if (thickness >= .42f * gap && thickness <= 1.03f * gap
                    && Math.abs(top + bottom - 2 * y) <= .34f * gap) hits++;
        }
        return (float) hits / (to - from + 1);
    }
}
