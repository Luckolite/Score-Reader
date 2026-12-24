// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

/** Avoid assigning a sharp from each adjacent third to the intervening pitch as well. */
final class StackedSharpOwners {
    private StackedSharpOwners() {}
    private record Pitch(int bar, int hand, int step) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || raw == null || gray.length != (long) width * height || raw.length != gray.length
                || staffs.size() != 2 || width < 2L * height || score.notes().size() > 512) return score;
        var notes = score.notes();
        var groups = new HashMap<Pitch, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == 2 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && n.measureIndex() >= 0 && n.measureIndex() < score.measures().size()) {
                groups.computeIfAbsent(new Pitch(n.measureIndex(), n.staffIndex(), n.staffStep()),
                        unused -> new ArrayList<>()).add(i);
            }
        }
        ArrayList<ScoreNoteEvent> edited = null;
        for (var entry : groups.entrySet()) {
            var key = entry.getKey();
            if (entry.getValue().size() < 2 || !groups.containsKey(new Pitch(key.bar, key.hand, key.step - 2))
                    || !groups.containsKey(new Pitch(key.bar, key.hand, key.step + 2))) continue;
            for (var staff : staffs) {
                if (staff.index() != key.hand || staff.count() != 2 || staff.gap() < 10 || staff.gap() > 24) continue;
                if (!borrowed(score, key, entry.getValue(), gray, raw, width, height, staff.gap())) continue;
                if (edited == null) edited = new ArrayList<>(notes);
                for (int i : entry.getValue())
                    edited.set(i, notes.get(i).withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
            }
        }
        if (edited == null) return score;
        return score.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean borrowed(ScorePageInterpretation score, Pitch key, List<Integer> ids,
            byte[] gray, byte[] raw, int width, int height, float gap) {
        var bar = score.measures().get(key.bar);
        float span = width * (bar.right() - bar.left());
        boolean proved = false;
        for (int i : ids) {
            var note = score.notes().get(i);
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.tiedFromPrevious() || note.crossStaffBeam()
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(note)) return false;
            float x = width * bar.left() + note.positionInMeasure() * span;
            float y = note.pageY() * height;
            float left = width * bar.left();
            int neighbors = 0;
            float high = 0, low = 0;
            for (var n : score.notes()) {
                if (n.measureIndex() != key.bar || n.staffIndex() != key.hand) continue;
                if (n.staffStep() == key.step && n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP)
                    return false;
                float delta = (n.positionInMeasure() - note.positionInMeasure()) * span;
                if (delta < -gap * .5f) left = Math.max(left, x + delta + gap * .85f);
                if (n == note || Math.abs(delta) > .4f * gap) continue;
                neighbors++;
                if (n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP) continue;
                if (n.staffStep() == key.step + 2) high = n.pageY() * height;
                if (n.staffStep() == key.step - 2) low = n.pageY() * height;
            }
            if (neighbors < 2 || left > x - gap * 1.9f || left < x - gap * 6) return false;
            if (possibleSpine(gray, width, height, left, x, y, gap) || possibleSpine(raw, width, height, left, x, y, gap))
                return false;
            if (high != 0 && low != 0 && !proved)
                proved = sharp(raw, width, left, x, high, gap) && sharp(raw, width, left, x, low, gap)
                        && sharp(gray, width, left, x, high, gap) && sharp(gray, width, left, x, low, gap);
        }
        return proved;
    }

    private static boolean sharp(byte[] ink, int width, float left, float x, float y, float gap) {
        for (float offset : new float[]{0, 1.2f, 2.4f}) {
            var pair = AccidentalSlurSpines.proveInterruptedSharp(ink, width, left - gap, x - offset * gap, y, gap);
            if (pair.size() != 2 || pair.get(0).left() < left) continue;
            float center = 0;
            for (var p : pair) center += (p.top() + p.bottom()) * .25f;
            if (Math.abs(center - y) <= .25f * gap) return true;
        }
        return false;
    }

    private static boolean possibleSpine(byte[] ink, int width, int height,
            float left, float x, float y, float gap) {
        if (left < 0 || x >= width || y < gap || y + gap >= height) return true;
        int r = Math.round(.9f * gap);
        for (int col = Math.round(left); col < x - .8f * gap; col++) {
            int inkCount = 0;
            for (int j = -r; j <= r; j++)
                if ((ink[(Math.round(y) + j) * width + col] & 255) < 180) inkCount++;
            if (inkCount >= .88f * (2 * r + 1)) return true;
        }
        return false;
    }
}
