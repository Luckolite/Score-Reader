// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Repeated, complete source-beamed voices can recover the omitted meter of a cropped system. */
final class BeamVoiceMeterEvidence {
    private BeamVoiceMeterEvidence() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, int page, int width, int height) {
        int bars = score.measures().size();
        if (page > 0 || height <= 0 || width < 2L * height || !score.meterChanges().isEmpty()
                || bars < 3 || bars > 24 || score.openingPickup() || !score.multiRestGroups().isEmpty()
                || score.notes().size() > 4096 || score.notes().isEmpty()
                || score.measures().stream().anyMatch(m -> m.cadenceQuarterBeats() != 0)) return score;
        float middle = (score.measures().get(0).top() + score.measures().get(0).bottom()) * .5f;
        if (score.measures().stream().anyMatch(m -> m.top() >= middle || m.bottom() <= middle)) return score;

        if (score.notes().get(0).staffCount() == 1) return singleStaff(score, bars);
        if (score.notes().stream().anyMatch(n -> n.staffCount() != 2)) return score;
        var trusted = new HashSet<Integer>();
        for (var group : score.beamSource().resolve().groups()) {
            if (group.source().tupletMark() != null || !group.source().hooks().isEmpty()
                    || group.source().bridges().stream().anyMatch(mask -> mask != 1)
                    || group.columns().stream().anyMatch(c -> !c.usable())) continue;
            for (var column : group.columns()) trusted.addAll(column.owners());
        }
        if (trusted.isEmpty()) return score;

        var clocks = new double[bars][2];
        int full = 0;
        for (int bar = 0; bar < bars; bar++) {
            for (int staff = 0; staff < 2; staff++) {
                double up = clock(score, trusted, bar, staff, 1), down = clock(score, trusted, bar, staff, -1);
                clocks[bar][staff] = up > 0 && down > 0 && !WrittenMeterLaneEvidence.closeDuration(up, down)
                        ? 0 : Math.max(up, down);
            }
            if (clocks[bar][0] == 4 || clocks[bar][1] == 4
                    || WrittenMeterLaneEvidence.reliableLaneTotals(score.notes(), bar).stream()
                            .anyMatch(n -> WrittenMeterLaneEvidence.closeDuration(n, 4))) full++;
        }
        if (full >= 2) return score;

        ScoreMeterChange suggestion = null;
        for (double candidate : new double[]{1.5, 2, 3}) {
            int upper = 0, lower = 0, covered = 0;
            for (var clock : clocks) {
                boolean a = WrittenMeterLaneEvidence.closeDuration(clock[0], candidate);
                boolean b = WrittenMeterLaneEvidence.closeDuration(clock[1], candidate);
                if (a) upper++;
                if (b) lower++;
                if (a || b) covered++;
            }
            if (covered < 3 || covered * 2 <= bars || upper == 0 || lower == 0) continue;
            if (suggestion != null) return score;
            suggestion = candidate == 1.5 ? new ScoreMeterChange(0, 3, 8)
                    : new ScoreMeterChange(0, (int) candidate, 4);
        }
        return suggestion == null ? score : score.withMeterChanges(List.of(suggestion));
    }

    /**
     * Follow one consistent stem-directed eighth-note voice. Opposed held voices and independently
     * stemless ink are not part of this particular clock. All but one attack needs a literal beam link.
     */
    private static double clock(ScorePageInterpretation score, Set<Integer> trusted,
            int bar, int staff, int stem) {
        var notes = score.notes();
        var lane = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.measureIndex() != bar || note.staffIndex() != staff || note.stemDirection() != stem) continue;
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.crossStaffBeam() || ScoreNoteTiming.grace(note) || note.beamCount() != 1
                    || note.tupletDivisor() != 1 || note.augmentationDots() != 0) return 0;
            lane.add(i);
        }
        if (lane.isEmpty()) return 0;

        lane.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
        var columns = new ArrayList<Float>();
        var supported = new ArrayList<Boolean>();
        for (int i : lane) {
            float position = notes.get(i).positionInMeasure();
            if (columns.isEmpty() || position - columns.get(columns.size() - 1) > .028f) {
                columns.add(position);
                supported.add(trusted.contains(i));
            } else if (trusted.contains(i)) {
                supported.set(supported.size() - 1, true);
            }
        }

        int count = columns.size(), owned = 0;
        for (boolean linked : supported) if (linked) owned++;
        if (count < 3 || count > 8 || owned < count - 1 || owned < 3) return 0;
        double total = count * .5, leading = 0, following = 0;
        float first = columns.get(0), last = columns.get(count - 1);
        for (var rest : score.rests()) {
            if (rest.measureIndex() != bar || rest.staffIndex() != staff) continue;
            float position = rest.positionInMeasure();
            if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() < .5 || rest.durationBeats() > 1
                    || position > columns.get(0) - .02f && position < columns.get(count - 1) + .02f)
                return 0;
            total += rest.durationBeats();
            if (position < columns.get(0)) {
                leading += rest.durationBeats();
                first = Math.min(first, position);
            } else {
                following += rest.durationBeats();
                last = Math.max(last, position);
            }
        }
        // An attached rest is the same printed rest, never an additional duration.
        for (int i : lane) {
            var note = notes.get(i);
            if (note.leadingRestBeats() > 0 && (note.positionInMeasure() - columns.get(0) > .028f
                    || !WrittenMeterLaneEvidence.closeDuration(note.leadingRestBeats(), leading))) return 0;
            if (note.followingRestBeats() > 0 && (columns.get(count - 1) - note.positionInMeasure() > .028f
                    || !WrittenMeterLaneEvidence.closeDuration(note.followingRestBeats(), following))) return 0;
        }
        if (first > .25f || last + .5 / total < .78 || last + .5 / total > 1.28) return 0;
        return total;
    }

    // A single extracted staff has no opposing lane to corroborate its
    // duration. Require every printed attack to belong to a complete beat.
    private static ScorePageInterpretation singleStaff(ScorePageInterpretation score, int bars) {
        var notes = score.notes();
        var source = score.beamSource();
        if (!score.rests().isEmpty() || !score.clockContextSource().meters().isEmpty()
                || source.groups().size() % bars != 0 || !source.detachedColumns().isEmpty()) return score;
        int beats = source.groups().size() / bars;
        if (beats != 2 && beats != 3) return score;
        var claimed = new java.util.BitSet(notes.size());
        var attacks = new ArrayList<List<double[]>>();
        for (int i = 0; i < bars; i++) attacks.add(new ArrayList<>());
        for (var group : source.resolve().groups()) {
            if (group.source().tupletMark() != null || !group.source().hooks().isEmpty()
                    || group.columns().size() != 4 || !group.source().bridges().equals(List.of(3, 3, 3))) return score;
            var x = new double[4];
            int bar = -1, direction = 0;
            for (int j = 0; j < x.length; j++) {
                var col = group.columns().get(j);
                if (!col.usable()) return score;
                double left = 1, right = 0;
                for (int id : col.owners()) {
                    var n = notes.get(id);
                    if (claimed.get(id) || n.staffCount() != 1 || n.staffIndex() != 0 || n.crossStaffBeam()
                            || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                            || ScoreNoteTiming.grace(n) || n.beamCount() != 2 || n.augmentationDots() != 0
                            || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                            || n.measureIndex() < 0 || n.measureIndex() >= bars
                            || bar >= 0 && n.measureIndex() != bar) return score;
                    if (n.stemDirection() != 0) {
                        if (direction != 0 && n.stemDirection() != direction) return score;
                        direction = n.stemDirection();
                    }
                    bar = n.measureIndex();
                    claimed.set(id);
                    left = Math.min(left, n.positionInMeasure());
                    right = Math.max(right, n.positionInMeasure());
                }
                if (right - left > .035) return score;
                x[j] = (left + right) / 2;
            }
            if (direction == 0 || bar < 0) return score;
            attacks.get(bar).add(x);
        }
        if (claimed.cardinality() != notes.size()) return score;
        for (var line : attacks) {
            if (line.size() != beats) return score;
            line.sort(Comparator.comparingDouble(xs -> xs[0]));
            double first = line.get(0)[0], last = line.get(beats - 1)[3];
            if (first > .2 || last < .8) return score;
            double unit = (last - first) / (4 * beats - 1);
            int index = 0;
            for (var beat : line) for (double x : beat)
                if (Math.abs(x - first - index++ * unit) > .35 * unit) return score;
        }
        return score.withMeterChanges(List.of(new ScoreMeterChange(0, beats, 4)));
    }
}
