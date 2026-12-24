// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import static io.github.luckolite.interpreter.ScoreNoteEvent.*;

/** Read two staggered accidentals on repeated chords when their crossbars touch. */
final class StaggeredChordSigns {
    private StaggeredChordSigns() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() != 2 || gray == null || gray.length != (long) w * h
                || notes.size() > 512) return page;
        ArrayList<ScoreNoteEvent> fixed = null;
        for (int i = 0; i < notes.size(); i++) {
            var upper = notes.get(i);
            if (upper.staffCount() != 2 || upper.kind() != Kind.PITCHED
                    || upper.visualSize() != VisualSize.FULL || upper.tiedFromPrevious()
                    || upper.boundaryTies() != 0 || (upper.writtenAccidental() != ACCIDENTAL_FROM_KEY
                        && upper.writtenAccidental() != ACCIDENTAL_NATURAL)) continue;
            float gap = staffs.get(upper.staffIndex()).gap();
            if (!(gap >= 14 && gap <= 32)) continue;
            var bar = page.measures().get(upper.measureIndex());
            float scale = (bar.right() - bar.left()) * w / gap;
            int lower = -1, count = 0, repeat = -1;
            float next = 14;
            for (int j = 0; j < notes.size(); j++) {
                var p = notes.get(j);
                if (!sameRow(upper, p)) continue;
                float dx = (p.positionInMeasure() - upper.positionInMeasure()) * scale;
                int steps = upper.staffStep() - p.staffStep();
                if (Math.abs(dx) < .83f) {
                    if (steps < 0 || steps == 1 || (steps == 0 && i != j)) { lower = -1; break; }
                    if (steps == 2 || (lower < 0 && steps == 3)) lower = j;
                    count++;
                } else if (dx > 0 && steps == 0 && dx < next) {
                    repeat = j;
                    next = dx;
                }
            }
            if (count < 3 || lower < 0 || repeat < 0 || next < 4) continue;
            var low = notes.get(lower);
            int prev = low.writtenAccidental();
            if (prev != ACCIDENTAL_FROM_KEY && !(prev == ACCIDENTAL_SHARP && low.tiedFromPrevious())) continue;
            float x = bar.left() * w + upper.positionInMeasure() * scale * gap;
            int alt = detect(gray, w, h, x, upper.pageY() * h, low.pageY() * h, gap);
            if (alt == ACCIDENTAL_FROM_KEY || (low.tiedFromPrevious() && alt != ACCIDENTAL_NATURAL)) continue;
            int again = -1;
            for (int j = 0; j < notes.size(); j++) {
                var p = notes.get(j);
                if (!sameRow(upper, p) || p.staffStep() != low.staffStep()) continue;
                float dx = (p.positionInMeasure() - upper.positionInMeasure()) * scale;
                if (dx > .83f && dx < next - .83f) { again = -1; break; }
                if (Math.abs(dx - next) < .83f) again = j;
            }
            if (again < 0 || !carry(notes.get(again), low) || !carry(notes.get(repeat), upper)) continue;
            if (low.tiedFromPrevious() && !notes.get(again).tiedFromPrevious()) continue;
            var repeated = notes.get(repeat);
            if (notes.stream().noneMatch(n -> sameRow(upper, n) && n.staffStep() < low.staffStep()
                    && Math.abs(n.positionInMeasure() - repeated.positionInMeasure()) * scale < .83f)) continue;
            if (fixed == null) fixed = new ArrayList<>(notes);
            fixed.set(i, upper.withWrittenAccidental(ACCIDENTAL_NATURAL));
            fixed.set(lower, low.withoutIncomingTie().withWrittenAccidental(alt));
            fixed.set(repeat, notes.get(repeat).withWrittenAccidental(ACCIDENTAL_NATURAL));
            fixed.set(again, notes.get(again).withWrittenAccidental(alt));
        }
        return fixed == null ? page : page.withNotes(fixed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    private static boolean sameRow(ScoreNoteEvent a, ScoreNoteEvent b) {
        return a.measureIndex() == b.measureIndex() && a.staffIndex() == b.staffIndex()
                && a.staffCount() == b.staffCount() && b.kind() == Kind.PITCHED
                && b.visualSize() == VisualSize.FULL && b.boundaryTies() == 0;
    }

    private static boolean carry(ScoreNoteEvent n, ScoreNoteEvent before) {
        return n.writtenAccidental() == ACCIDENTAL_FROM_KEY ||
                (n.writtenAccidental() == before.writtenAccidental()
                        && (n.tiedFromPrevious() || n.writtenAccidental() == ACCIDENTAL_NATURAL));
    }

    static int detect(byte[] gray, int w, int h, float x, float high, float low, float gap) {
        if (x < gap * 4 || x >= w || high < gap * 2 || low + gap * 2 >= h
                || low - high < .8f * gap || low - high > 1.95f * gap) return ACCIDENTAL_FROM_KEY;
        for (int u = Math.round(x - 1.05f * gap); u >= x - 1.94f * gap; u--)
            for (int v = Math.round(high - .18f * gap); v <= high + .42f * gap; v++) {
                if (!natural(gray, w, u, v, gap)) continue;
                for (int a = u - Math.round(.78f * gap); a >= u - 1.26f * gap; a--)
                    for (int b = Math.round(low - .2f * gap); b <= low + .24f * gap; b++) {
                        if (natural(gray, w, a, b, gap)) return ACCIDENTAL_NATURAL;
                        if (sharp(gray, w, a, b, gap)) return ACCIDENTAL_SHARP;
                    }
            }
        return ACCIDENTAL_FROM_KEY;
    }

    private static boolean natural(byte[] g, int w, int u, int v, float s) {
        int evidence = 0;
        for (int sign = 1; sign >= -1; sign -= 2) {
            float a = sign * s;
            if (!ink(g, w, u, v, a, 0, .46f) || !ink(g, w, u, v, a, .21f, .38f)
                    || !ink(g, w, u, v, a, -.21f, .54f) || !ink(g, w, u, v, a, .26f, .89f)
                    || !ink(g, w, u, v, a, .25f, .16f)) return false;
            if (!ink(g, w, u, v, a, -.25f, .95f)) evidence |= 1;
            if (!ink(g, w, u, v, a, 0, .2f)) evidence |= 2;
        }
        return evidence == 3;
    }

    private static boolean sharp(byte[] g, int w, int u, int v, float s) {
        int evidence = 0;
        for (int sign = 1; sign >= -1; sign -= 2) {
            float a = sign * s;
            if (!ink(g, w, u, v, a, 0, .46f) || !ink(g, w, u, v, a, .34f, .33f)
                    || !ink(g, w, u, v, a, -.36f, .56f)
                    || ink(g, w, u, v, a, 0, .18f) || ink(g, w, u, v, a, -.34f, .18f)) return false;
            if (ink(g, w, u, v, a, .26f, .81f)) evidence++;
        }
        return evidence > 0;
    }

    private static boolean ink(byte[] g, int w, int u, int v, float s, float dx, float dy) {
        return (g[(v + Math.round(s * dy)) * w + u + Math.round(s * dx)] & 255) < 174;
    }
}
