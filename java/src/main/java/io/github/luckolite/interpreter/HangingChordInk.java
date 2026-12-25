// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Count ledger dashes below a chord before locating a filled head on the continued stem. */
final class HangingChordInk {
    private HangingChordInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] ink, int w, int h) {
        if (w < 6L * h || w > 4608 || ink == null || ink.length != (long) w * h) return score;
        var notes = score.notes();
        var indices = new ArrayList<Integer>();
        var extra = new ArrayList<ScoreNoteEvent>();
        int previous = -1;
        for (int i = 1; i < notes.size(); i++) {
            var upper = notes.get(i - 1);
            var base = notes.get(i);
            int m = base.measureIndex();
            if (m == previous || upper.measureIndex() != m || !quarter(upper) || !quarter(base)
                    || base.staffStep() < -1 || base.staffStep() > 0 || upper.staffStep() < 2) continue;
            var bar = score.measures().get(m);
            float gap = (bar.bottom() - bar.top()) * h / 8;
            float span = (bar.right() - bar.left()) * w;
            if (gap < 10 || gap > 30 || Math.abs(upper.positionInMeasure() - base.positionInMeasure()) * span > .61f * gap
                    || i + 1 < notes.size() && notes.get(i + 1).measureIndex() == m && (notes.get(i + 1)
                    .positionInMeasure() - base.positionInMeasure()) * span < 1.6f * gap) continue;
            int x = Math.round(bar.left() * w + base.positionInMeasure() * span);
            int y = Math.round(base.pageY() * h);
            int end = terminal(ink, w, h, x, y, gap);
            if (end < 0) continue;
            previous = m;
            indices.add(i);
            extra.add(new ScoreNoteEvent(m, base.positionInMeasure(), -5, 0, 1, (float) end / h,
                    false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                    .withClef(base.clefBottomDiatonic()).withStemDirection(base.stemDirection()));
        }
        if (indices.size() < 2) return score;
        var edited = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        int index = 0;
        for (int i = 0; i < notes.size(); i++) {
            edited.add(notes.get(i));
            owners.add(i);
            if (index < indices.size() && indices.get(index) == i) {
                edited.add(extra.get(index++));
                owners.add(-1);
            }
        }
        return score.withNotes(edited, owners)
                .withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
    }

    private static boolean quarter(ScoreNoteEvent n) {
        return n.staffCount() == 1 && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.beamCount() == 0
                && n.unbeamedDurationBeats() == 1 && n.augmentationDots() == 0 && n.tupletDivisor() == 1
                && !n.tiedFromPrevious() && n.boundaryTies() == 0;
    }

    static int terminal(byte[] ink, int w, int h, int x, int y, float g) {
        if (x < 2 * g || x + 2 * g >= w || y < 0 || y + 2.9f * g >= h) return -1;
        int start = -1, first = 0, second = 0, count = 0, body = 0, rows = 0;
        int[] shaft = new int[3];
        for (int j = Math.round(.47f * g); j < 4.25f * g && y + j < h; j++) {
            int p = (y + j) * w + x;
            int left = 0, right = 0, center = 0;
            for (int dx = -Math.round(g); dx <= 1.6f * g; dx++) {
                if ((ink[p + dx] & 255) >= 144) continue;
                if (dx < 0) left++;
                else right++;
                if (dx >= -.15f * g && dx < .54f * g) center++;
            }
            boolean dash = left + right >= 1.36f * g && left >= .36f * g && right >= .5f * g;
            if (dash) {
                if (start < 0) start = j;
                continue;
            }
            if (start >= 0) {
                if (j - start < .12f * g || j - start > .65f * g || ++count > 2) return -1;
                int middle = (start + j) / 2;
                if (count == 1) first = middle;
                else second = middle;
                start = -1;
            }
            if (center > 0 && left + right < .42f * g) shaft[count]++;
            if (second > 0 && j - second >= .48f * g && j - second < 1.6f * g && center >= .18f * g
                    && left < .26f * g && right >= .74f * g && right < 1.42f * g) {
                body += j;
                rows++;
            }
        }
        if (start >= 0 || count != 2 || first < .88f * g || first > 1.69f * g || second - first < .65f * g
                || second - first > 1.36f * g || shaft[0] < .17f * g
                || shaft[1] < .11f * g || shaft[2] < .11f * g || rows < .29f * g) return -1;
        return y + Math.round((float) body / rows);
    }
}
