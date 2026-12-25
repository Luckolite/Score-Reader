// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** A displaced ledger dash can merge with an augmentation dot, or look like a beam. */
final class LedgerDotInk {
    private LedgerDotInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] gray, byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (w < 6L * h || w > 4608 || gray == null || raw == null || gray.length != (long) w * h
                || raw.length != gray.length || staffs == null || staffs.size() != 1 || staffs.get(0).count() != 1
                || score.notes().stream().noneMatch(n -> n.staffStep() < 0 && n.beamCount() == 1)
                || !score.beamSource().groups().isEmpty() || !score.beamSource().detachedColumns().isEmpty()) return score;
        float g = staffs.get(0).gap();
        if (g < 12 || g > 32) return score;
        var notes = new ArrayList<>(score.notes());
        var changed = new HashSet<Integer>();
        int start = 0, next = 0;
        var meter = inherited;
        for (int m = 0; m < score.measures().size(); m++) {
            while (next < score.meterChanges().size() && score.meterChanges().get(next).measureIndex() <= m)
                meter = score.meterChanges().get(next++);
            int end = start;
            while (end < notes.size() && notes.get(end).measureIndex() == m) end++;
            int index = m;
            if (end - start >= 3 && end - start <= 4 && (meter == null || meter.quarterBeats() == 4)
                    && score.rests().stream().noneMatch(r -> r.measureIndex() == index)) {
                var bar = score.measures().get(m);
                var row = notes.subList(start, end);
                if (row.stream().allMatch(n -> n.augmentationDots() == 0 && n.tupletDivisor() == 1
                        && n.stemDirection() >= 0 && !n.tiedFromPrevious() && n.leadingRestBeats() == 0
                        && n.followingRestBeats() == 0 && !n.crossStaffBeam())) {
                    if (row.size() == 3 && dotted(row, bar, gray, raw, w, h, g)) {
                        for (int i = 0; i < 2; i++) {
                            var n = row.get(i);
                            row.set(i, n.withBeamDotsAndStem(n.beamCount(), 1, n.stemDirection()));
                            changed.add(start + i);
                        }
                    } else if (row.size() == 4 && bare(row, bar, gray, raw, w, h, g)) {
                        for (int i = 0; i < 4; i++) {
                            row.set(i, row.get(i).withBeamAndStem(0, 1, 1));
                            changed.add(start + i);
                        }
                    }
                }
            }
            start = end;
        }
        if (changed.isEmpty()) return score;
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        return score.withNotes(notes, owners).withClockContextSource(
                score.clockContextSource().withoutNoteObservations(changed));
    }

    private static boolean dotted(List<ScoreNoteEvent> row, MeasureRegion bar, byte[] gray, byte[] raw,
            int w, int h, float g) {
        var first = row.get(0);
        if (first.unbeamedDurationBeats() != 2 || first.beamCount() != 0 || first.staffStep() >= 0
                || first.staffStep() % 2 != 0 || row.get(1).beamCount() != 1 || row.get(2).beamCount() != 2
                || row.stream().anyMatch(n -> n.staffStep() != first.staffStep() || n.stemDirection() != 1))
            return false;
        float span = (bar.right() - bar.left()) * w;
        for (int i = 0; i < 2; i++) {
            var n = row.get(i);
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span);
            int y = Math.round(n.pageY() * h);
            if ((row.get(i + 1).positionInMeasure() - n.positionInMeasure()) * span < 2.6f * g
                    || !dot(gray, w, h, x, y, g) || !dot(raw, w, h, x, y, g)) return false;
        }
        return true;
    }

    static boolean dot(byte[] ink, int w, int h, int x, int y, float g) {
        if (x < 0 || x + 2.75f * g >= w || y < g || y + g >= h) return false;
        int rows = 0, first = 0, last = 0;
        for (int j = -Math.round(.61f * g); j <= .61f * g; j++) {
            int p = (y + j) * w + x;
            for (int i = Math.round(1.18f * g); i <= 1.98f * g; i++) {
                if ((ink[p + i] & 255) >= 150 || (ink[p + i - 1] & 255) < 150) continue;
                int right = i;
                while (right < 2.67f * g && (ink[p + right] & 255) < 150) right++;
                if (right - i < .30f * g || right - i > .86f * g
                        || (ink[p + right + 1] & 255) < 150 || (ink[p + i - 2] & 255) < 150) continue;
                if (rows == 0) first = j;
                last = j;
                rows++;
                break;
            }
        }
        return rows >= .22f * g && last - first < .81f * g;
    }

    private static boolean bare(List<ScoreNoteEvent> row, MeasureRegion bar, byte[] gray, byte[] raw,
            int w, int h, float g) {
        int count = 0;
        float span = (bar.right() - bar.left()) * w;
        float spacing = (row.get(3).positionInMeasure() - row.get(0).positionInMeasure()) * span / 3;
        if (spacing < 2.5f * g) return false;
        for (int i = 0; i < 4; i++) {
            var n = row.get(i);
            if (n.beamCount() == 1 && n.staffStep() < 0 && n.staffStep() % 2 == 0) count++;
            else if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1) return false;
            if (Math.abs((n.positionInMeasure() - row.get(0).positionInMeasure()) * span - i * spacing) > .53f * g)
                return false;
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span);
            int y = Math.round(n.pageY() * h);
            if (!shaft(gray, w, h, x, y, g) || !shaft(raw, w, h, x, y, g)) return false;
        }
        return count == 1;
    }

    static boolean shaft(byte[] ink, int w, int h, int x, int y, float g) {
        if (x < g || x + 1.5f * g >= w || y < 4.8f * g || y >= h) return false;
        int clear = 0, thin = 0;
        for (int j = Math.round(.62f * g); j < 4.72f * g; j++) {
            int left = 0, right = 0;
            for (int i = -Math.round(.91f * g); i <= 1.48f * g; i++) {
                if ((ink[(y - j) * w + x + i] & 255) >= 150) continue;
                if (i < 0) left++;
                else right++;
            }
            if (j < 2.9f * g && left == 0 && right >= .10f * g && right < .42f * g) thin++;
            if (j > 3 * g && left + right == 0) clear++;
            if (j > 1.5f * g && (left + right) > .72f * g && (left + right) < 1.8f * g
                    && Math.abs(j / g - Math.round(j / g)) > .30f) return false;
        }
        return thin > 1.6f * g && clear > .09f * g;
    }
}
