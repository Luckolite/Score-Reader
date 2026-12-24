// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

/** Confirm ledger heads under a continuous closing beam by matching a printed rhythmic figure. */
final class LedgerTupletInk {
    private LedgerTupletInk() {}

    private record Head(float x, float y, int stem) {}

    static ScorePageInterpretation apply(ScorePageInterpretation s, byte[] labels, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (labels == null || ink == null || labels.length != (long) w * h || ink.length != labels.length
                || s.notes().size() < 10 || s.notes().size() > 512 || s.measures().size() < 2
                || s.meterChanges().stream().anyMatch(m -> m.quarterBeats() != 4)
                || s.notes().stream().noneMatch(n -> n.tupletDivisor() == 3 && n.augmentationDots() == 1))
            return s;
        var rows = new HashMap<Long, List<Integer>>();
        var notes = s.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            rows.computeIfAbsent((long) n.measureIndex() << 32 | n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        for (var r : s.rests()) rows.remove((long) r.measureIndex() << 32 | r.staffIndex());
        var examples = new ArrayList<List<Integer>>();
        var candidates = new ArrayList<List<Integer>>();
        lines: for (var row : rows.values()) {
            if (row.size() < 4 || row.size() > 12) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var last = notes.get(row.get(row.size() - 1));
            int m = last.measureIndex(), staff = last.staffIndex();
            if (staff < 0 || staff >= staffs.size() || m < 0 || m >= s.measures().size()
                    || s.measures().get(m).cadenceQuarterBeats() != 0 || m == 0 && s.openingPickup()
                    || last.positionInMeasure() < .80f || last.stemDirection() != 1) continue;
            for (int id : row) {
                var n = notes.get(id);
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.tupletDivisor() != 1 && n.tupletDivisor() != 3 || n.boundaryTies() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.crossStaffBeam() || ScoreNoteTiming.grace(n)) continue lines;
            }
            boolean sample = last.tupletDivisor() == 3 && last.beamCount() == 1;
            if (!sample && (last.tupletDivisor() != 1 || last.beamCount() != 2 || last.staffStep() != -1)) continue;
            int start = row.size() - (sample ? 3 : 1);
            if (start < 2 || notes.get(row.get(start - 1)).tupletDivisor() != 3
                    || notes.get(row.get(start - 2)).tupletDivisor() != 3) continue;
            double beats = 0;
            for (int j = 0; j < start; j++) beats += ScoreNoteTiming.writtenDurationBeats(notes.get(row.get(j)));
            if (Math.abs(beats - 3) > .001) continue;
            if (!sample) {
                candidates.add(row);
                continue;
            }
            var a = notes.get(row.get(start));
            var b = notes.get(row.get(start + 1));
            if (a.tupletDivisor() == 3 && b.tupletDivisor() == 3 && a.beamCount() == 1 && b.beamCount() == 2
                    && a.augmentationDots() == 1 && b.augmentationDots() == 0 && last.augmentationDots() == 0
                    && a.staffStep() == b.staffStep() && last.staffStep() == a.staffStep() + 1) examples.add(row);
        }
        for (var row : candidates) for (var sample : examples) {
            if (sample.size() != row.size() + 2) continue;
            int id = row.get(row.size() - 1);
            var end = notes.get(id);
            var other = notes.get(sample.get(sample.size() - 1));
            if (end.staffIndex() != other.staffIndex() || s.clockContextSource().ownsNote(id)) continue;
            boolean match = true;
            for (int j = 0; j < row.size() - 1; j++) {
                var a = notes.get(row.get(j));
                var b = notes.get(sample.get(j));
                if (a.staffStep() - end.staffStep() != b.staffStep() - other.staffStep()
                        || ScoreNoteTiming.writtenDurationBeats(a) != ScoreNoteTiming.writtenDurationBeats(b)
                        || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .07) match = false;
            }
            if (!match) continue;
            float gap = staffs.get(end.staffIndex()).gap();
            if (gap < 9 || gap > 30) continue;
            var bar = s.measures().get(end.measureIndex());
            float unit = (bar.right() - bar.left()) * w;
            float left = bar.left() * w;
            float x = left + unit * end.positionInMeasure(), y = end.pageY() * h;
            if (!(unit > 0) || x + 2 * gap >= w || y < 5 * gap || y + 2 * gap >= h) continue;
            float previous = left + unit * notes.get(row.get(row.size() - 2)).positionInMeasure();
            if (previous < gap || x - previous < 5 * gap || x - previous > 14 * gap) continue;
            var heads = read(labels, ink, w, h, gap, previous, x, y);
            if (heads.size() != 2 || !joined(labels, ink, w, gap, heads.get(0), heads.get(1), x)) continue;
            var added = new ArrayList<>(notes);
            var owners = new ArrayList<>(IntStream.range(0, notes.size()).boxed().toList());
            added.set(id, end.withBeamCount(1).withTupletRatio(3, 2));
            for (int j = 0; j < 2; j++) {
                var a = heads.get(j);
                added.add(id + j, new ScoreNoteEvent(end.measureIndex(), (a.x - left) / unit, -2,
                        end.staffIndex(), end.staffCount(), a.y / h, false, 1 - j, 1 + j,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withClef(end.clefBottomDiatonic())
                        .withStemDirection(1).withTupletRatio(3, 2));
                owners.add(id + j, -1);
            }
            return s.withNotes(added, owners).withClockContextSource(s.clockContextSource().afterNoteInsertions(owners));
        }
        return s;
    }

    private static boolean joined(byte[] labels, byte[] ink, int w, float gap, Head a, Head b, float end) {
        if (b.x - a.x < 2.6 * gap || b.x - a.x > 6 * gap || end - b.x < 1.6 * gap
                || end - b.x > 4 * gap) return false;
        int width = Math.round(end - a.stem);
        int supported = 0;
        for (int x = a.stem; x < a.stem + width; x++) {
            int dark = 0;
            for (int y = Math.round(a.y - gap * 4.7f); y <= a.y - gap * 2.4f; y++)
                if (labels[y * w + x] == 5 && (ink[y * w + x] & 255) < 160) dark++;
            if (dark >= gap * .24) supported++;
        }
        if (supported < .85 * width) return false;
        // A separate dot after the first ledger head distinguishes the
        // long-short rhythm from three equal beamed eighths.
        int clear = 0, dot = 0;
        for (int x = Math.round(a.x + .75f * gap); x < a.x + 2.1 * gap; x++) {
            int height = 0;
            for (int y = Math.round(a.y - .45f * gap); y < a.y + .4f * gap; y++)
                if ((ink[y * w + x] & 255) < 155) height++;
            if (height < gap * .12) {
                if (dot >= .22 * gap && dot <= .6 * gap) return true;
                dot = 0;
                clear++;
            } else if (clear > 0 && height <= .65 * gap) dot++;
            else if (dot > 0) return false;
        }
        return false;
    }

    private static List<Head> read(byte[] labels, byte[] ink, int w, int h, float gap, float previous, float x, float y) {
        var heads = new ArrayList<Head>();
        int from = -1;
        int stop = Math.round(x - .85f * gap);
        for (int col = Math.round(previous + .85f * gap); col <= stop; col++) {
            int support = 0;
            for (int row = Math.round(y - .2f * gap); row < y + gap * 1.15; row++)
                if (labels[row * w + col] == 2 && (ink[row * w + col] & 255) < 155) support++;
            if (col < stop && support >= .25 * gap) {
                if (from < 0) from = col;
            } else if (from >= 0) {
                float cx = (from + col - 1) * .5f, cy = y + gap * .5f;
                int stem = DottedOpenChordInk.stem(ink, w, h, cx, cy - gap * 2.5f, cy, gap, 1);
                if (col - from > .65 * gap && col - from < 1.6 * gap && stem >= 0)
                    heads.add(new Head(cx, cy, stem));
                from = -1;
            }
        }
        return heads;
    }
}
