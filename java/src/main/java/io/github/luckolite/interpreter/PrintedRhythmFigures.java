// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Distinguishes reduced ornamental heads and repeated rhythm slashes from ordinary attacks. */
final class PrintedRhythmFigures {
    private static final float[] SLASH_ROWS = {-.75f, -.55f, -.35f, .35f, .55f, .75f};
    private final byte[] gray;
    private final int width;
    private final int height;
    private final float gap;
    private final float left;
    private final float span;
    private final float middle;

    private PrintedRhythmFigures(MeasureRegion bar, byte[] gray, int width, int height) {
        this.gray = gray;
        this.width = width;
        this.height = height;
        gap = (bar.bottom() - bar.top()) * height / 8.2f;
        left = bar.left() * width;
        span = (bar.right() - bar.left()) * width;
        middle = (bar.top() + bar.bottom()) * height * .5f;
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int width, int height) {
        if (gray == null || gray.length != (long) width * height) return score;
        var blocked = new BitSet();
        for (var r : score.rests()) if (r.measureIndex() >= 0) blocked.set(r.measureIndex());
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edited = null;
        ArrayList<Integer> owners = null;
        for (int end = notes.size(), start; end > 0; end = start) {
            start = end - 1;
            int index = notes.get(start).measureIndex();
            while (start > 0 && notes.get(start - 1).measureIndex() == index) start--;
            if (index < 0 || index >= score.measures().size() || blocked.get(index)) continue;
            int size = end - start;
            if (size != 3 && size != 7 && size != 8) continue;
            var group = notes.subList(start, end);
            if (group.stream().anyMatch(n -> n.staffCount() != 1 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.harmonicSemitones() != 0
                    || n.openStringTouch() != null || n.tupletDivisor() != 1
                    || (n.articulations() & NoteOrnament.GRACE) != 0)) continue;
            var frame = new PrintedRhythmFigures(score.measures().get(index), gray, width, height);
            if (frame.gap < 7 || frame.gap > 48 || frame.span < 9 * frame.gap) continue;
            int grace = size == 3 ? -1 : frame.graceIndex(group);
            var slashes = size == 3 ? frame.slashes(group) : null;
            if (grace < 0 && slashes == null) continue;
            if (edited == null) {
                edited = new ArrayList<>(notes);
                owners = new ArrayList<>(notes.size());
                for (int i = 0; i < notes.size(); i++) owners.add(i);
            }
            if (slashes != null) {
                for (int i = 0; i < slashes.length; i++) {
                    var n = group.get(i);
                    edited.set(start + i, new ScoreNoteEvent(index, slashes[i], 4, 0, 1,
                            frame.middle / height, false, 0, 0, 0, 1, 1, 0, 0,
                            n.clefBottomDiatonic(), false, 0, false, 0, 0, 1, 0,
                            ScoreNoteEvent.Kind.UNPITCHED));
                    owners.set(start + i, -1);
                }
            } else {
                boolean pair = group.get(grace).beamCount() == 2;
                for (int i = grace; i <= grace + (pair ? 1 : 0); i++) {
                    var n = group.get(i);
                    int marks = n.articulations() | NoteOrnament.GRACE;
                    if (size == 8) marks |= NoteOrnament.GRACE_SLASH;
                    edited.set(start + i, n.withArticulations(marks));
                }
                if (size == 8) {
                    edited.remove(start + grace + 1);
                    owners.remove(start + grace + 1);
                }
            }
        }
        return edited == null ? score : score.withNotes(edited, owners);
    }

    private int graceIndex(List<ScoreNoteEvent> group) {
        int size = group.size();
        if (size == 7 && group.get(0).unbeamedDurationBeats() == 1
                && group.get(1).beamCount() == 2 && group.get(2).beamCount() == 2
                && group.get(3).beamCount() == 1 && group.get(4).beamCount() == 1
                && group.get(5).beamCount() == 1 && group.get(6).beamCount() == 1
                && small(group.get(1)) && small(group.get(2))
                && head(group.get(3)) > .65f && head(group.get(0)) > .65f
                && distance(group, 1) < 1.9f && distance(group, 2) < 1.9f
                && distance(group, 3) > 2.5f) return 1;
        for (var n : group) if (n.beamCount() != 1 || n.augmentationDots() != 0) return -1;
        // A grace intrusion compresses a single interval in an otherwise even six-note figure.
        for (int i = 1; i <= 5; i++) {
            var n = group.get(i);
            if (!small(n) || density(n, .55f, 1.02f, -1.7f, -1) < .25f
                    || head(group.get(i - 1)) < .7f || head(group.get(i + size - 6)) < .7f)
                continue;
            float step = (x(group.get(size - 1)) - x(group.get(0))) / 5;
            if (step < gap * 2.5f || step > gap * 5) continue;
            boolean regular = true;
            for (int k = 0; k < 6; k++) {
                float current = x(group.get(k < i ? k : k + size - 6));
                if (Math.abs(current - x(group.get(0)) - step * k) > step * .34f) regular = false;
            }
            if (!regular || distance(group, i - 1) > 2.5f || distance(group, i) > 2.7f) continue;
            if (size == 8) {
                var arc = group.get(i + 1);
                if (distance(group, i) > 1.15f || distance(group, i + 1) > 1.65f
                        || arc.pageY() <= n.pageY() || head(arc) > .69f
                        || density(n, -.08f, .12f, -1.43f, -1.05f) < .15f) continue;
            }
            return i;
        }
        return -1;
    }

    private boolean small(ScoreNoteEvent n) {
        return head(n) < .64f && density(n, .24f, .47f, -1.52f, -.4f) > .26f
                && density(n, .27f, .5f, -2.35f, -1.65f) > .28f;
    }

    private float head(ScoreNoteEvent n) {
        return density(n, -.68f, .68f, -.43f, .43f);
    }

    private float distance(List<ScoreNoteEvent> group, int i) {
        return (x(group.get(i + 1)) - x(group.get(i))) / gap;
    }

    private float x(ScoreNoteEvent n) {
        return left + n.positionInMeasure() * span;
    }

    private float density(ScoreNoteEvent n, float l, float r, float t, float b) {
        float x = x(n), y = n.pageY() * height;
        int x0 = Math.round(x + gap * l), x1 = Math.round(x + gap * r);
        int y0 = Math.round(y + gap * t), y1 = Math.round(y + gap * b);
        if (x0 < 0 || x1 >= width || y0 < 0 || y1 >= height) return 0;
        int count = 0;
        for (int row = y0; row <= y1; row++)
            for (int col = x0; col <= x1; col++)
                if ((gray[row * width + col] & 255) < 155) count++;
        return (float) count / ((x1 - x0 + 1) * (y1 - y0 + 1));
    }

    private float[] slashes(List<ScoreNoteEvent> group) {
        if (span < 12 * gap || span > 40 * gap) return null;
        for (var n : group)
            if (Math.abs(n.pageY() * height - middle) > gap || n.tiedFromPrevious()) return null;
        float[] positions = new float[3];
        int count = 0;
        for (int col = Math.round(left + gap); col < left + span - gap; col++) {
            if (!diagonal(col)) continue;
            if (count == positions.length) return null;
            int start = col;
            while (col < left + span - gap && diagonal(col + 1)) col++;
            positions[count++] = ((start + col) * .5f - left) / span;
            col += Math.round(gap);
        }
        if (count != 3 || positions[1] - positions[0] < .24f
                || Math.abs(positions[2] - 2 * positions[1] + positions[0]) > .04f) return null;
        return positions;
    }

    private boolean diagonal(int col) {
        for (float dy : SLASH_ROWS) {
            int y = Math.round(middle + gap * dy);
            int x = Math.round(col - gap * dy * 1.05f);
            int offset = Math.round(gap * .62f);
            if (y < 0 || y >= height || x < offset || x + offset >= width) return false;
            int pos = y * width + x;
            if ((gray[pos] & 255) >= 155 || (gray[pos - offset] & 255) < 135
                    || (gray[pos + offset] & 255) < 135) return false;
        }
        return true;
    }
}
