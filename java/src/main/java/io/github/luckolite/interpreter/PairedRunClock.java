// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** A sustained half over a rising quintuplet, followed by a tied five and
 * three four-column groups on the same primary beam. */
final class PairedRunClock {
    private PairedRunClock() {}

    private record Lanes(List<Integer> upper, List<Integer> lower) {}

    private static Map<Integer, Lanes> candidates(ScorePageInterpretation score) {
        var bars = new java.util.HashMap<Integer, Lanes>();
        for (var n : score.notes()) {
            if (n.staffCount() == 2 && n.staffIndex() == 0 && n.unbeamedDurationBeats() == 2
                    && n.beamCount() == 0 && n.positionInMeasure() < .16f
                    && n.measureIndex() >= 0 && n.measureIndex() < score.measures().size()
                    && !(n.measureIndex() == 0 && score.openingPickup()))
                bars.put(n.measureIndex(), new Lanes(new ArrayList<>(), new ArrayList<>()));
        }
        if (bars.isEmpty()) return bars;
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            var b = bars.get(n.measureIndex());
            if (b == null) continue;
            if (n.staffCount() != 2 || n.crossStaffBeam() || n.augmentationDots() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || ScoreNoteTiming.grace(n) || !(n.positionInMeasure() >= 0 && n.positionInMeasure() <= 1)) {
                bars.remove(n.measureIndex());
                continue;
            }
            (n.staffIndex() == 0 ? b.upper : b.lower).add(i);
        }
        for (var rest : score.rests())
            if (rest.staffIndex() != 1 || rest.durationBeats() != 1 || rest.positionInMeasure() < .46f)
                bars.remove(rest.measureIndex());
        var order = Comparator.comparingDouble((Integer i) -> score.notes().get(i).positionInMeasure());
        bars.values().removeIf(b -> b.upper.size() != 18 || b.lower.size() != 5);
        bars.keySet().removeIf(index -> {
            int start = -1;
            float beats = 4;
            for (var meter : score.meterChanges()) {
                if (meter.measureIndex() <= index && meter.measureIndex() > start) {
                    start = meter.measureIndex();
                    beats = meter.quarterBeats();
                }
            }
            return beats != 4;
        });
        for (var b : bars.values()) {
            b.upper.sort(order);
            b.lower.sort(order);
        }
        return bars;
    }

    static ScorePageInterpretation recover(ScorePageInterpretation score, byte[] labels, byte[] gray,
            byte[] raw, int width, int height) {
        if (labels == null || gray == null || raw == null || gray == raw || width < 1 || height < 1
                || labels.length != (long) width * height || gray.length != labels.length
                || raw.length != labels.length) return score;
        List<ScoreNoteEvent> result = null;
        for (var entry : candidates(score).entrySet()) {
            var bar = score.measures().get(entry.getKey());
            var lanes = entry.getValue();
            var u = lanes.upper.stream().map(score.notes()::get).toList();
            var l = lanes.lower.stream().map(score.notes()::get).toList();
            float gap = (bar.bottom() - bar.top()) * height / 20;
            if (!(gap >= 10 && gap <= 32 && bar.right() > bar.left() && bar.left() * width >= 2 * gap && bar.right() * width + gap < width)
                    || bar.cadenceQuarterBeats() != 0 || u.get(0).unbeamedDurationBeats() != 2
                    || !u.get(1).tiedFromPrevious() || l.get(4).unbeamedDurationBeats() != 1
                    || Math.abs(l.get(4).positionInMeasure() - u.get(1).positionInMeasure()) > .015f)
                continue;
            float[] x = new float[18];
            boolean valid = true;
            for (int i = 0; i < 18; i++) {
                var n = u.get(i);
                x[i] = (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * width;
                if (n.stemDirection() < 0 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.tiedFromPrevious() != (i == 1) || i < 6 && n.staffStep() != u.get(0).staffStep()
                        || i >= 2 && (x[i] - x[i-1] < .85f * gap || x[i] - x[i-1] > 1.8f * gap)
                        || n.tupletDivisor() != 1 && !(i >= 6 && n.tupletDivisor() == 6)) valid = false;
            }
            for (int i = 0; i < 5; i++) {
                var n = l.get(i);
                if (n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.tiedFromPrevious()
                        || i < 4 && (n.stemDirection() < 0 || n.followingRestBeats() != 0)
                        || i > 0 && n.staffStep() <= l.get(i - 1).staffStep()) valid = false;
            }
            int y = Math.round(u.get(1).pageY() * height);
            if (!valid || y < 8 * gap || y + 10 * gap >= height || x[1] - x[0] < gap * 4) continue;
            var ink = new Ink(labels, gray, raw, width, gap);
            if (!ink.proves(x, y, (bar.left() + l.get(0).positionInMeasure() * (bar.right() - bar.left())) * width,
                    (bar.left() + l.get(3).positionInMeasure() * (bar.right() - bar.left())) * width)) continue;
            if (result == null) result = new ArrayList<>(score.notes());
            for (int i = 1; i < 18; i++) result.set(lanes.upper.get(i), i <= 5
                    ? u.get(i).withBeamAndStem(2, 1, 0).withTupletRatio(5, 4)
                    : u.get(i).withBeamAndStem(3, 1, 0).withTupletRatio(3, 2));
            for (int i = 0; i < 4; i++) result.set(lanes.lower.get(i),
                    l.get(i).withBeamAndStem(1, 1, 0).withTupletRatio(5, 4).withLeadingRest(i == 0 ? .4f : 0));
        }
        if (result == null) return score;
        return score.withNotes(result, IntStream.range(0, result.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    static Map<ScoreNoteEvent, DottedPianoClock.Slot> addSlots(ScorePageInterpretation score,
            Map<ScoreNoteEvent, DottedPianoClock.Slot> result) {
        for (var lanes : candidates(score).values()) {
            var u = lanes.upper.stream().map(score.notes()::get).toList();
            var l = lanes.lower.stream().map(score.notes()::get).toList();
            if (u.get(0).unbeamedDurationBeats() != 2 || !u.get(1).tiedFromPrevious()
                    || l.get(0).leadingRestBeats() != .4f || l.get(4).unbeamedDurationBeats() != 1) continue;
            boolean matches = true;
            for (int i = 1; i < 18; i++)
                if (u.get(i).beamCount() != (i <= 5 ? 2 : 3) || u.get(i).tupletDivisor() != (i <= 5 ? 5 : 3)
                        || u.get(i).tupletNormalNotes() != (i <= 5 ? 4 : 2)) matches = false;
            for (int i = 0; i < 4; i++)
                if (l.get(i).beamCount() != 1 || l.get(i).tupletDivisor() != 5
                        || l.get(i).tupletNormalNotes() != 4) matches = false;
            if (!matches) continue;
            if (result == null) result = new IdentityHashMap<>();
            result.put(u.get(0), new DottedPianoClock.Slot(0, 2));
            for (int i = 1; i <= 5; i++) result.put(u.get(i), new DottedPianoClock.Slot(2 + (i - 1) / 5., .2));
            for (int i = 6; i < 18; i++) result.put(u.get(i), new DottedPianoClock.Slot(3 + (i - 6) / 12., 1. / 12));
            for (int i = 0; i < 4; i++) result.put(l.get(i), new DottedPianoClock.Slot((i + 1) * .4, .4));
            result.put(l.get(4), new DottedPianoClock.Slot(2, 1));
        }
        return result;
    }

    private record Ink(byte[] mask, byte[] gray, byte[] raw, int w, float gap) {
        private boolean dark(int x, int y) {
            int p = y * w + x;
            return (gray[p] & 255) < 155 && (raw[p] & 255) < 185;
        }

        private boolean proves(float[] x, int y, float first, float last) {
            int cx = Math.round(x[3] + gap * .45f);
            // The repeated five has a numeral above a double beam.
            int number = 0;
            for (int j = Math.round(y - 5.9f * gap); j < y - 4.65f * gap; j++)
                for (int i = Math.round(cx - gap * .45f); i <= cx + gap * .45f; i++)
                    if (mask[j * w + i] == OmrMeasurePostProcessor.SYMBOL && dark(i, j)) number++;
            if (number < gap * gap * .08f) return false;
            for (int i = 1; i < 5; i++)
                if (!band(Math.round((x[i] + x[i+1]) * .5f + gap * .4f), y, -4, -2.1f, 1.3f)) return false;
            for (int i = 6; i < 17; i++) {
                int at = Math.round((x[i] + x[i+1]) * .5f + gap * .4f);
                if (!band(at, y, -5.45f, -4.45f, .56f)) return false;
                boolean breakHere = i == 9 || i == 13;
                if (breakHere ? band(at, y, -4.3f, -2.8f, .45f) : !band(at, y, -4.3f, -2.8f, 1.1f))
                    return false;
            }
            // Check the lower numeral, leading rest and rising bass beam independently.
            if (last - first < gap * 4 || last - first > gap * 9) return false;
            int lowerNumber = 0, rest = 0;
            int digitX = Math.round((first + last) * .5f), restX = Math.round(first - gap);
            for (int i = Math.round(-gap * .45f); i <= gap * .45f; i++) {
                for (int j = Math.round(-gap * .45f); j <= gap * .45f; j++) {
                    int digitY = Math.round(y + gap * 4.2f) + j;
                    if (mask[digitY * w + digitX + i] == OmrMeasurePostProcessor.SYMBOL
                            && dark(digitX + i, digitY)) lowerNumber++;
                    if (dark(restX + i, Math.round(y + gap * 8.2f) + j)) rest++;
                }
            }
            if (lowerNumber < .055f * gap * gap || rest < .25f * gap * gap) return false;
            for (int angle = 3; angle <= 7; angle++) {
                int hits = 0;
                for (int i = 0; i <= 12; i++) {
                    float dx = (last - first) * i / 12;
                    int at = Math.round(first + gap * .52f + dx);
                    int mid = Math.round(y + 6.65f * gap - dx * angle / 10);
                    if (band(at, mid, -.65f, .65f, .63f)) hits++;
                }
                if (hits >= 11) return true;
            }
            return false;
        }

        private boolean band(int x, int y, float start, float stop, float need) {
            int count = 0;
            for (int j = Math.round(y + gap * start); j < y + gap * stop; j++)
                if (dark(x, j)) count++;
            return count >= gap * need;
        }
    }
}
