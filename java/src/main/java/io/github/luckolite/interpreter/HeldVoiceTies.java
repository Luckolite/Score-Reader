// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** A sustained piano tone can tie over an entire moving triplet voice. */
final class HeldVoiceTies {
    private HeldVoiceTies() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int width, int height) {
        if (gray == raw || raw == null || gray == null || width <= 0 || height <= 0
                || raw.length != (long) width * height || gray.length != raw.length) return score;
        score = splitQuarterTies(score, gray, raw, width, height);
        var notes = score.notes();
        var bars = score.measures();
        var groups = new ArrayList<List<Integer>>(bars.size());
        for (int i = 0; i < bars.size(); i++) groups.add(new ArrayList<>());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() >= 0 && n.measureIndex() < bars.size() && n.staffIndex() == 0)
                groups.get(n.measureIndex()).add(i);
        }
        ArrayList<ScoreNoteEvent> edits = null;
        for (int m = 0; m < bars.size(); m++) {
            var bar = bars.get(m);
            float gap = (bar.bottom() - bar.top()) * height / 20;
            if (!(gap >= 10 && gap <= 40)) continue;
            for (int id : groups.get(m)) {
                var from = notes.get(id);
                boolean across = from.unbeamedDurationBeats() == 2 && from.stemDirection() == 1;
                if (!ordinary(from) || from.tupletDivisor() != 1 || from.beamCount() != 0 || from.followingRestBeats() != 0
                        || !(across || from.unbeamedDurationBeats() == 1 && from.stemDirection() == -1)) continue;
                int next = across ? m + 1 : m;
                if (next >= bars.size() || across && (from.positionInMeasure() < .35f
                        || !WrittenThreeBeatSpans.sameRow(bar, bars.get(next)))) continue;
                int target = -1;
                for (int j : groups.get(next)) {
                    var n = notes.get(j);
                    if (n.staffStep() != from.staffStep() || (across ? n.positionInMeasure() > .18f
                            : n.positionInMeasure() <= from.positionInMeasure() + .02f)) continue;
                    if (target < 0 || n.positionInMeasure() < notes.get(target).positionInMeasure()) target = j;
                }
                if (target < 0) continue;
                var to = notes.get(target);
                if (across && groups.get(next).stream().map(notes::get)
                        .anyMatch(n -> n.positionInMeasure() < to.positionInMeasure() - .02f)) continue;
                if (!ordinary(to) || to.tupletDivisor() != 1 || to.stemDirection() != 1 || to.tiedFromPrevious() || to.leadingRestBeats() != 0
                        || to.clefBottomDiatonic() != from.clefBottomDiatonic()
                        || to.writtenAccidental() != from.writtenAccidental()
                        || (across ? to.beamCount() != 0 || to.unbeamedDurationBeats() != 1 : to.beamCount() != 1)
                        || ScoreTiePitchGuard.midi(from, score.keyChanges()) != ScoreTiePitchGuard.midi(to, score.keyChanges()))
                    continue;
                float a = x(bar, from, width), b = x(bars.get(next), to, width);
                if (!(a >= 0 && b < width && b - a >= 5 * gap && b - a <= 13 * gap)
                        || !movingVoice(notes, groups.get(m), id, target, across, bar, width, gap, a, b)
                        || !arch(gray, raw, width, height, a, b, from.pageY() * height,
                                to.pageY() * height, gap, across)) continue;
                if (edits == null) edits = new ArrayList<>(notes);
                edits.set(target, to.withIncomingTie(to.writtenAccidental()));
            }
        }
        return edits == null ? score : score.withNotes(edits, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean ordinary(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.staffCount() == 2 && !n.crossStaffBeam()
                && n.boundaryTies() == 0 && n.octaveShift() == 0 && n.augmentationDots() == 0
                && n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.harmonicSemitones() == 0
                && n.openStringTouch() == null;
    }

    private static float x(MeasureRegion bar, ScoreNoteEvent n, int width) {
        return (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * width;
    }

    private static boolean movingVoice(List<ScoreNoteEvent> notes, List<Integer> group, int id, int target,
            boolean across, MeasureRegion bar, int width, float gap, float a, float b) {
        var held = notes.get(id);
        int count = 0;
        boolean low = false, high = false;
        int columns = 0;
        float previous = -gap;
        for (int j : group) {
            if (j == id || j == target) continue;
            var n = notes.get(j);
            float dx = x(bar, n, width) - a;
            if (dx < -.7f * gap || dx > b - a - .7f * gap) continue;
            if (!ordinary(n) || n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2
                    || n.stemDirection() != -held.stemDirection() || n.beamCount() != 1
                    || n.staffStep() == held.staffStep() || n.clefBottomDiatonic() != held.clefBottomDiatonic())
                return false;
            if (dx < .7f * gap) {
                low |= n.staffStep() < held.staffStep();
                high |= n.staffStep() > held.staffStep();
            }
            if (dx > previous + gap * .7f) {
                columns++;
                previous = dx;
            }
            count++;
        }
        return count == 6 && columns == (across ? 6 : 3) && low && (across || high);
    }

    // Two-sided contrast follows the curve through a staff line. Require both
    // shoulders and the crown so horizontal rules alone cannot establish a tie.
    private static boolean arch(byte[] gray, byte[] raw, int w, int h, float a, float b,
            float y0, float y1, float gap, boolean across) {
        if (!(Math.min(y0, y1) >= 3 * gap && Math.max(y0, y1) < h - gap
                && Math.abs(y0 - y1) < gap * .45f)) return false;
        int wing = Math.round(gap * .28f) * w, radius = Math.round(gap * .12f);
        for (int offset = across ? 12 : 2; offset <= (across ? 16 : 6); offset += 2) {
            for (int rise = 14; rise <= 24; rise += 2) {
                int hits = 0, run = 0;
                for (int i = 3; i <= 29; i++) {
                    float t = i / 32f;
                    int x = Math.round(a + t * (b - a));
                    int y = Math.round(y0 + t * (y1 - y0) - gap * (offset + rise * 4 * t * (1 - t)) / 20);
                    boolean ink = false;
                    for (int dy = -radius; dy <= radius; dy++) {
                        int p = (y + dy) * w + x;
                        // The outer contrast sample can land on a parallel staff rule.
                        if (ridge(raw, p, wing) && ridge(gray, p, wing)
                                || ridge(raw, p, wing - w) && ridge(gray, p, wing - w)) {
                            ink = true;
                            break;
                        }
                    }
                    if (ink) {
                        hits++;
                        run = 0;
                    } else if (++run > 4) break;
                    if (i == 29 && hits >= 20) return true;
                }
            }
        }
        return false;
    }

    private static boolean ridge(byte[] data, int p, int wing) {
        int v = data[p] & 255;
        return v < 160 && (data[p - wing] & 255) > v + 25 && (data[p + wing] & 255) > v + 25;
    }

    /** A sustained quarter under the last beamed figure can continue into the opening
     * chord of the next system. Both halves must curve below the same written pitch. */
    private static ScorePageInterpretation splitQuarterTies(ScorePageInterpretation score,
            byte[] gray, byte[] raw, int width, int height) {
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> result = null;
        for (int m = 1; m < score.measures().size(); m++) {
            var left = score.measures().get(m - 1);
            var right = score.measures().get(m);
            if (right.top() <= left.bottom() || right.left() >= left.right()
                    || left.cadenceQuarterBeats() != 0 || right.cadenceQuarterBeats() != 0) continue;
            float gap = (left.bottom() - left.top() + right.bottom() - right.top()) * height / 40;
            if (!(gap >= 12 && gap <= 32)) continue;
            int bar = m;
            if (score.keyChanges().stream().anyMatch(k -> k.measureIndex() == bar)) continue;
            int release = -1, attack = -1;
            float opening = 1;
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.staffIndex() != 0) continue;
                if (n.measureIndex() == m) opening = Math.min(opening, n.positionInMeasure());
                if (n.measureIndex() != m - 1 || n.positionInMeasure() < .55f || !ordinary(n)
                        || n.beamCount() != 0 || n.stemDirection() != -1 || n.unbeamedDurationBeats() != 1
                        || n.followingRestBeats() != 0 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                        || ScoreNoteTiming.grace(n)) continue;
                if (release >= 0) { release = -1; break; }
                release = i;
            }
            if (release < 0 || opening > .22f) continue;
            var from = notes.get(release);
            boolean blocked = false;
            int chord = 0, columns = 0;
            float last = -1;
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.staffIndex() != 0 || i == release) continue;
                if (n.measureIndex() == m - 1 && n.positionInMeasure() >= from.positionInMeasure() - .02f) {
                    if (!ordinary(n) || n.stemDirection() != 1 || n.beamCount() != 1
                            || n.diatonicPitchIdentity() == from.diatonicPitchIdentity()
                            || n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2) blocked = true;
                    if (n.positionInMeasure() - last > .02f) {
                        if (columns == 0 && n.positionInMeasure() - from.positionInMeasure() > .025f) blocked = true;
                        columns++;
                        last = n.positionInMeasure();
                    }
                }
                if (n.measureIndex() != m || n.positionInMeasure() > opening + .02f) continue;
                if (!ordinary(n) || n.beamCount() != 1 || n.stemDirection() != -1
                        || n.leadingRestBeats() != 0 || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)) {
                    blocked = true;
                    break;
                }
                chord++;
                if (n.diatonicPitchIdentity() == from.diatonicPitchIdentity()) {
                    if (attack >= 0 || n.tiedFromPrevious() || n.staffStep() != from.staffStep()
                            || n.writtenAccidental() != from.writtenAccidental()) blocked = true;
                    attack = i;
                }
            }
            for (var rest : score.rests()) {
                if (rest.staffIndex() != 0) continue;
                if (rest.measureIndex() == m - 1 && rest.positionInMeasure() > from.positionInMeasure() + .02f
                        || rest.measureIndex() == m && rest.positionInMeasure() < opening - .02f) blocked = true;
            }
            if (blocked || columns != 3 || chord < 2 || attack < 0) continue;
            var to = notes.get(attack);
            float x = (left.left() + from.positionInMeasure() * (left.right() - left.left())) * width;
            float end = left.right() * width;
            float next = (right.left() + to.positionInMeasure() * (right.right() - right.left())) * width;
            if (end - x < 5 * gap || end - x > 12 * gap
                    || !splitBow(gray, raw, width, height, x + .8f * gap, end - 1.25f * gap, from.pageY() * height, gap, false)
                    || !splitBow(gray, raw, width, height, next - 2.7f * gap, next - .75f * gap, to.pageY() * height, gap, true))
                continue;
            if (result == null) result = new ArrayList<>(notes);
            result.set(attack, to.withIncomingTie(to.writtenAccidental()));
        }
        return result == null ? score : score.withNotes(result, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean splitBow(byte[] gray, byte[] raw, int width, int height,
            float left, float right, float y, float gap, boolean opening) {
        if (!(left >= 0 && right < width - 1 && y >= gap && y + 2 * gap < height)) return false;
        int wing = Math.round(.27f * gap) * width, tolerance = Math.round(.1f * gap);
        int hits = 0, early = 0, late = 0, core = 0;
        for (int k = 0; k <= 16; k++) {
            float t = k / 16f;
            int x = Math.round(left + t * (right - left));
            int cy = Math.round(y + gap * ((opening ? .43f : 0) + .32f * 4 * t * (1 - t)));
            for (int dy = -tolerance; dy <= tolerance; dy++) {
                int p = (cy + dy) * width + x;
                if (!splitRidge(gray, p, wing) || !splitRidge(raw, p, wing)) continue;
                hits++;
                if (k <= 3) early++;
                if (k >= 12) late++;
                if (k >= 5 && k <= 10) core++;
                break;
            }
        }
        return hits >= 12 && early >= 2 && late >= 2 && core >= 4;
    }

    private static boolean splitRidge(byte[] ink, int p, int wing) {
        int value = ink[p] & 255;
        return value < 182 && Math.min(ink[p - wing] & 255, ink[p + wing] & 255) > value + 18;
    }
}
