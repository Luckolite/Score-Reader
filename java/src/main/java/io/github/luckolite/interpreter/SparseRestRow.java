// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Sparse part rows with detached hand-drawn dashes and a single exposed entrance. */
final class SparseRestRow {
    private SparseRestRow() {}

    record Mark(int l, int r, int t, int b, int area) {
        int x() { return (l + r) / 2; }
        int y() { return (t + b) / 2; }
        int width() { return r - l + 1; }
        int height() { return b - t + 1; }

        boolean dash(float gap, float top) {
            return width() >= 1.55f * gap && width() <= 3.1f * gap
                    && height() >= .26f * gap && height() < .86f * gap
                    && width() > 2.5f * height() && area > .39f * gap * gap
                    && y() >= top + .68f * gap && y() <= top + 1.8f * gap;
        }
    }

    static List<Mark> ink(byte[] raw, int w, int left, int right, int top, int bottom, float g) {
        var marks = new ArrayList<Mark>();
        int first = -1, upper = bottom, lower = top, area = 0;
        for (int x = left; x <= right; x++) {
            int old = area;
            if (x < right) for (int y = top; y < bottom; y++) {
                if ((raw[y * w + x] & 255) >= 150) continue;
                upper = Math.min(upper, y);
                lower = Math.max(lower, y);
                area++;
            }
            if (area > old) {
                if (first < 0) first = x;
            } else if (first >= 0) {
                if (area >= .12f * g * g) marks.add(new Mark(first, x - 1, upper, lower, area));
                if (marks.size() > 2) return List.of();
                first = -1;
                area = 0;
                upper = bottom;
                lower = top;
            }
        }
        return marks;
    }

    static int localTop(byte[] labels, int w, int x, int top, float g) {
        int best = 0, at = -1;
        for (int y = top - Math.round(g); y <= top + g; y++) {
            int count = 0;
            for (int i = -Math.round(1.6f * g); i <= 1.6f * g; i++) {
                for (int line = 0; line < 5; line++)
                    if (labels[Math.round(y + line * g) * w + x + i] == 4) count++;
            }
            if (count > best) {
                best = count;
                at = y;
            }
        }
        return best >= 8 * g ? at : -1;
    }

    static int entrance(Mark p, byte[] gray, byte[] labels, int w, int top, float g) {
        if (p.height() < 2.85f * g || p.height() > 4.4f * g || p.width() < .75f * g
                || p.width() > 1.45f * g || p.area < .58f * g * g) return -1;
        int head = 0;
        for (int y = p.t; y <= p.b; y++) {
            int count = 0, shaft = 0;
            for (int x = p.l; x <= p.r; x++) {
                if ((gray[y * w + x] & 255) < 148) count++;
                if (labels[y * w + x] == 1) shaft++;
            }
            if (y < p.t + .75f * g) {
                if (count >= .65f * g && shaft >= .48f * g) head++;
            } else if (count == 0 || y < p.b - .65f * g && shaft > .52f * g) return -1;
        }
        if (head < .38f * g) return -1;
        float distance = (p.t + .25f * g - top) * 2 / g;
        int half = Math.round(distance);
        return half > 0 && half < 7 && Math.abs(half - distance) < .32f ? 8 - half : -1;
    }

    static boolean arches(Mark mark, byte[] raw, int w, int top, float g) {
        if (mark.width() < 2.5f * g || mark.width() > 4.2f * g
                || mark.height() < 1.3f * g || mark.height() > 2.4f * g
                || Math.abs(mark.y() - top - 2 * g) > .65f * g) return false;
        int start = mark.b, end = mark.b, valley = mark.t, left = mark.b, right = mark.b;
        for (int x = mark.l; x <= mark.r; x++) {
            float along = (float) (x - mark.l) / mark.width();
            for (int y = mark.t; y <= mark.b; y++) {
                if ((raw[y * w + x] & 255) >= 150) continue;
                if (along <= .08f) start = Math.min(start, y);
                if (along >= .9f) end = Math.min(end, y);
                if (along < .29f) left = Math.min(left, y);
                else if (along < .63f) valley = Math.max(valley, y);
                else right = Math.min(right, y);
                break;
            }
        }
        return start > left && end > right + .4f * g
                && valley - Math.max(left, right) >= .34f * g;
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] gray,
            byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        int count = score.measures().size();
        if (staffs == null || staffs.size() != 1 || staffs.get(0).count() != 1 || w < 6L * h || w > 4608
                || count < 4 || count > 20 || score.notes().size() >= count - 1
                || !score.multiRestGroups().isEmpty() || score.openingPickup()
                || !score.beamSource().groups().isEmpty() || !score.beamSource().detachedColumns().isEmpty()
                || raw == null || gray == null || labels == null || raw.length != (long) w * h
                || labels.length != raw.length || gray.length != raw.length) return score;
        var context = score.clockContextSource();
        if (context.noteCount() != score.notes().size() || context.restCount() != score.rests().size()
                || !context.voiceGroups().isEmpty() || score.rests().size() >= count) return score;
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (context.ownsNote(i) || n.measureIndex() <= 0 || n.measureIndex() >= count
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.stemDirection() != 0 || n.tupletDivisor() != 1
                    || n.staffCount() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.beamCount() != 0 || n.augmentationDots() != 0 || n.unbeamedDurationBeats() != 1
                    || n.articulations() != 0 || n.boundaryTies() != 0 || n.tiedFromPrevious()
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return score;
        }
        var staff = staffs.get(0);
        float g = staff.gap();
        int top = Math.round(staff.top());
        if (!(g >= 9 && g <= 28) || top < 2 * g || top + 6 * g >= h) return score;
        // Preserve existing rest indices for retained clock observations.
        var rests = new ArrayList<>(score.rests());
        ScoreNoteEvent attack = null;
        for (int m = 0; m < count; m++) {
            var box = score.measures().get(m);
            int left = Math.round(w * box.left()), right = Math.round(w * box.right());
            float span = right - left;
            if (left < 2 * g || right > w - 2 * g || span < 14 * g || span > 46 * g) return score;
            var marks = ink(raw, w, left + Math.round(.62f * g), right - Math.round(.62f * g),
                    Math.round(top - 1.45f * g), Math.round(top + 5.8f * g), g);
            if (marks.size() != (m == 0 ? 2 : 1)) return score;
            var p = marks.get(0);
            int y = localTop(labels, w, p.x(), top, g);
            if (y < 0) return score;
            float x = (p.x() - left) / span;
            if (m == 0) {
                var rest = marks.get(1);
                float rx = (rest.x() - left) / span;
                if (x < .045f || x > .28f || rx < .4f || rx > .76f || !arches(rest, raw, w, y, g)) return score;
                int step = entrance(p, gray, labels, w, y, g);
                if (step < 0) return score;
                attack = new ScoreNoteEvent(0, x, step, 0, 1, (p.t + .25f * g) / h, false,
                        0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1);
                rests.add(new ScoreRestEvent(0, rx, (float) rest.y() / h, (float) rest.height() / h, 0, 1, 1));
            } else {
                if (x < .34f || x > .66f || !p.dash(g, y)) return score;
                for (var n : score.notes()) if (n.measureIndex() == m
                        && (Math.abs(n.positionInMeasure() - x) * span > .8f * g
                        || Math.abs(n.pageY() * h - p.y()) > .7f * g)) return score;
                boolean existing = false;
                for (var r : score.rests()) {
                    if (r.measureIndex() <= 0 || r.measureIndex() >= count || r.staffCount() != 1 || !r.isFullMeasure()) return score;
                    if (r.measureIndex() == m) {
                        if (existing || Math.abs(r.positionInMeasure() - x) * span > g) return score;
                        existing = true;
                    }
                }
                if (!existing) rests.add(ScoreRestEvent.fullMeasure(m, x, (float) p.y() / h,
                        (float) p.height() / h, 0, 1));
            }
        }
        var owners = List.of(-1);
        return score.withNotes(List.of(attack), owners).withRests(rests)
                .withClockContextSource(context.afterNoteInsertions(owners).withRestCount(rests.size()));
    }
}
