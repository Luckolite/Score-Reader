// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Check the ink between unique matching pitches in consecutive bar-edge chords. */
final class PrintedBarlineTies {
    private PrintedBarlineTies() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || raw == null || gray == raw || width < 1 || height < 1
                || gray.length != (long) width * height || raw.length != gray.length
                || staffs == null || staffs.isEmpty() || staffs.size() > 256) return score;
        var bars = score.measures();
        var notes = score.notes();
        if (bars.size() < 2 || bars.size() > 1024 || notes.size() > 4096 || score.rests().size() > 4096)
            return score;
        var lanes = new ArrayList<List<Integer>>(2 * bars.size());
        for (int i = 0; i < 2 * bars.size(); i++) lanes.add(new ArrayList<>());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() >= 0 && n.measureIndex() < bars.size() && n.staffCount() <= 2
                    && n.staffIndex() >= 0 && n.staffIndex() < n.staffCount())
                lanes.get(2 * n.measureIndex() + n.staffIndex()).add(i);
        }
        List<ScoreNoteEvent> out = null;
        for (int m = 1; m < bars.size(); m++) {
            var left = bars.get(m - 1);
            var right = bars.get(m);
            if (!WrittenThreeBeatSpans.sameRow(left, right)) continue;
            int measure = m;
            if (score.keyChanges().stream().anyMatch(k -> k.measureIndex() == measure)) continue;
            for (int lane = 2 * m; lane < 2 * m + 2; lane++) {
                var before = lanes.get(lane - 2);
                var after = lanes.get(lane);
                if (before.isEmpty() || after.isEmpty() || before.size() > 96 || after.size() > 96) continue;
                float end = 0, start = 1;
                for (int i : before) end = Math.max(end, notes.get(i).positionInMeasure());
                for (int i : after) start = Math.min(start, notes.get(i).positionInMeasure());
                if (restBetween(score, m, lane % 2, end, start)) continue;
                for (int j : after) {
                    var to = notes.get(j);
                    if (to.positionInMeasure() - start > .02f || !eligible(to) || to.tiedFromPrevious()
                            || to.leadingRestBeats() != 0) continue;
                    ScoreNoteEvent from = null;
                    boolean conflict = false;
                    for (int i : before) {
                        var n = notes.get(i);
                        if (n.staffStep() != to.staffStep()) continue;
                        if (n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) conflict = true;
                        if (end - n.positionInMeasure() > .02f) continue;
                        if (from != null) conflict = true;
                        from = n;
                    }
                    if (conflict || from == null || !eligible(from) || from.followingRestBeats() != 0
                            || from.clefBottomDiatonic() != to.clefBottomDiatonic()
                            || from.staffCount() != to.staffCount()) continue;
                    for (int k : after) {
                        var n = notes.get(k);
                        if (j != k && n.positionInMeasure() - start <= .02f && n.staffStep() == to.staffStep())
                            conflict = true;
                    }
                    if (conflict || from.stemDirection() != to.stemDirection()) continue;
                    float x1 = (left.left() + from.positionInMeasure() * (left.right() - left.left())) * width;
                    float x2 = (right.left() + to.positionInMeasure() * (right.right() - right.left())) * width;
                    float y1 = from.pageY() * height, y2 = to.pageY() * height;
                    float gap = 0;
                    for (var f : staffs)
                        if (f.count() == to.staffCount() && f.index() == to.staffIndex()
                                && Math.abs(y2 + to.staffStep() * .5f * f.gap() - f.bottom()) < 1.5f * f.gap()) {
                            gap = f.gap();
                            break;
                        }
                    if (!(gap >= 6 && gap <= 45 && x1 >= 0 && x2 < width - 1
                            && x2 - x1 >= 3 * gap && x2 - x1 <= 13 * gap
                            && Math.abs(y2 - y1) <= .55f * gap
                            && Math.min(y1, y2) >= 4 * gap && Math.max(y1, y2) < height - 4 * gap))
                        continue;
                    if (!trace(x1, y1, x2, y2, gap, 1, raw, gray, width)
                            && !trace(x1, y1, x2, y2, gap, -1, raw, gray, width)) continue;
                    if (out == null) out = new ArrayList<>(notes);
                    out.set(j, to.withIncomingTie(to.writtenAccidental()));
                }
            }
        }
        return out == null ? score : score.withNotes(out, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean restBetween(ScorePageInterpretation score, int m, int staff, float end, float start) {
        for (var rest : score.rests()) {
            if (rest.staffIndex() == staff && (rest.measureIndex() == m - 1 && rest.positionInMeasure() > end
                    || rest.measureIndex() == m && rest.positionInMeasure() < start)) return true;
        }
        return false;
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.crossStaffBeam() && n.boundaryTies() == 0 && n.octaveShift() == 0
                && n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.tupletDivisor() == 1 && n.stemDirection() != 0
                && n.harmonicSemitones() == 0 && n.articulations() == 0;
    }

    // Sample both images along the same arc. The apex must return to clear paper
    // at both shoulders, so a staff rule alone cannot establish a tie.
    private static boolean trace(float x1, float y1, float x2, float y2, float gap, int side,
            byte[] raw, byte[] gray, int width) {
        int radius = Math.max(1, Math.round(.097f * gap));
        int edge = Math.round(.27f * gap) * width;
        for (int height = 0; height <= 9; height++) {
            float bend = .92f + .12f * height;
            for (int base = 0; base <= 10; base++) {
                float offset = -.25f + .12f * base;
                if (offset + bend < .8f) continue;
                int misses = 0, isolated = 0, clearLeft = 0, clearRight = 0;
                for (int i = 0; i < 31; i++) {
                    float t = .1f + .8f * i / 30;
                    int x = Math.round(x1 + (x2 - x1) * t);
                    float y = y1 + (y2 - y1) * t;
                    if (i < 6 || i >= 25) {
                        int peak = Math.round(y + side * gap * (offset + bend)) * width + x;
                        if ((gray[peak] & 255) > 180 && (raw[peak] & 255) > 180) {
                            if (i < 6) clearLeft++;
                            else clearRight++;
                        }
                        if (i == 5 && clearLeft < 4) break;
                    }
                    int center = Math.round(y + side * gap * (offset + bend * 4 * t * (1 - t))) * width + x;
                    int tone = 255;
                    for (int j = -radius; j <= radius; j++) {
                        int p = center + j * width;
                        tone = Math.min(tone, Math.max(raw[p] & 255, gray[p] & 255));
                    }
                    if (tone >= 175) {
                        if (++misses > 2) break;
                    } else if ((gray[center - edge] & 255) > tone + 40
                            && (gray[center + edge] & 255) > tone + 40) isolated++;
                }
                if (misses <= 2 && isolated >= 21 && clearLeft >= 4 && clearRight >= 4) return true;
            }
        }
        return false;
    }
}
