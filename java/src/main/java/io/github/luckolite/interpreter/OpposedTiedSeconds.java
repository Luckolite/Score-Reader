// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** A tied second may return as two filled heads on opposite sides of one long shaft. */
final class OpposedTiedSeconds {
    private OpposedTiedSeconds() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] labels, byte[] gray,
            int w, int h, List<PlayingTechniqueDetector.Staff> lines) {
        if (lines.size() != 2 || labels == null || gray == null || labels.length != gray.length
                || w < 1 || h < 1 || gray.length != (long) w * h || page.notes().size() > 512) return page;
        var notes = page.notes();
        var ink = new Ink(labels, gray, w, h);
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.staffIndex() < 0 || n.staffIndex() > 1 || n.stemDirection() != 0
                    || n.beamCount() != 1 || !n.tiedFromPrevious() || !plain(n) || n.clefBottomDiatonic() < 0
                    || page.clockContextSource().ownsNote(i) || n.measureIndex() < 0
                    || n.measureIndex() >= page.measures().size()) continue;
            var line = lines.get(n.staffIndex());
            float gap = line.gap();
            if (line.count() != 2 || line.index() != n.staffIndex() || !(gap >= 10 && gap <= 32)) continue;
            var bar = page.measures().get(n.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            var row = new ArrayList<ScoreNoteEvent>();
            for (var p : notes)
                if (p.measureIndex() == n.measureIndex() && p.staffIndex() == n.staffIndex()) row.add(p);
            if (row.size() < 4 || row.get(2) != n) continue;
            var a = row.get(0);
            var b = row.get(1);
            var upper = a.staffStep() > b.staffStep() ? a : b;
            var lower = upper == a ? b : a;
            var next = row.get(3);
            if (!plain(a) || !plain(b) || !plain(next) || upper.staffStep() != n.staffStep()
                    || lower.staffStep() + 1 != n.staffStep() || lower.stemDirection() != -1
                    || upper.stemDirection() != 1 || lower.clefBottomDiatonic() != n.clefBottomDiatonic()
                    || upper.clefBottomDiatonic() != n.clefBottomDiatonic()
                    || a.beamCount() != 0 || b.beamCount() != 0 || a.unbeamedDurationBeats() != 2
                    || b.unbeamedDurationBeats() != 2 || next.stemDirection() != -1 || next.beamCount() != 1
                    || Math.abs(a.positionInMeasure() - b.positionInMeasure()) * span > .4f * gap) continue;
            float x = bar.left() * w + n.positionInMeasure() * span;
            float dx = (next.positionInMeasure() - n.positionInMeasure()) * span;
            float back = (n.positionInMeasure() - lower.positionInMeasure()) * span;
            if (!ink.split(x, n.pageY() * h, gap, dx, back)) continue;
            var edited = new ArrayList<>(notes);
            edited.set(i, upper.withPositionInMeasure(n.positionInMeasure())
                    .withBeamAndStem(0, 1, 1).withIncomingTie(n.writtenAccidental()));
            edited.add(i + 1, lower.withPositionInMeasure(n.positionInMeasure())
                    .withBeamAndStem(1, -1, 0).withIncomingTie(lower.writtenAccidental()));
            var owners = new ArrayList<Integer>();
            for (int j = 0; j < notes.size(); j++) owners.add(j);
            owners.add(i + 1, -1);
            return page.withNotes(edited, owners)
                    .withClockContextSource(page.clockContextSource().afterNoteInsertions(owners));
        }
        return page;
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.tupletDivisor() == 1 && n.augmentationDots() == 0 && n.articulations() == 0
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0 && n.boundaryTies() == 0
                && !n.crossStaffBeam() && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    private record Ink(byte[] labels, byte[] gray, int w, int h) {
        boolean split(float x, float y, float g, float dx, float back) {
            if (!(x - back > 0 && x + dx < w - 1 && y > 4*g && y + 5*g < h - 1
                    && dx >= 2*g && dx <= 7*g && back > 6*g)) return false;
            // Two distinct head interiors and a shaft extending in both directions.
            for (int sign : new int[]{-1, 1}) {
                int filled = 0;
                for (int u = 4; u <= 9; u++) for (int v = 1; v <= 4; v++) {
                    int k = Math.round(y + sign * v * .1f * g)*w + Math.round(x + sign * u * .1f * g);
                    if (labels[k] == OmrMeasurePostProcessor.NOTEHEAD && (gray[k] & 255) < 160) filled++;
                }
                if (filled < 16) return false;
            }
            int shaft = 0;
            for (int i = Math.round(x - .25f*g); i <= x + .25f*g; i++) {
                int hits = 0;
                for (int j = -25; j <= 30; j++)
                    if ((gray[Math.round(y + j * .1f*g)*w + i] & 255) < 160) hits++;
                shaft = Math.max(shaft, hits);
            }
            if (shaft < 49) return false;
            // Only the lower stem carries a beam to the next attack.
            if (!beam(x, y, g, dx, 1) || beam(x, y, g, dx, -1)) return false;
            // A curved incoming stroke has to descend below both shoulders.
            float left = stroke(x - .8f * back, y, g);
            float right = stroke(x - .2f * back, y, g);
            float center = stroke(x - .5f * back, y, g);
            return left > 0 && right > 0 && center - Math.max(left, right) > .20f
                    && Math.abs(left - right) < .5f;
        }

        private float stroke(float x, float y, float gap) {
            int run = 0, end = -1;
            for (int j = Math.round(1.45f * gap); j <= 3.25f * gap; j++) {
                if ((gray[(Math.round(y) + j) * w + Math.round(x)] & 255) < 150) run++;
                else {
                    if (run >= .15f * gap && run < .55f * gap) end = j - run / 2;
                    run = 0;
                }
            }
            return end / gap;
        }

        private boolean beam(float x, float y, float g, float dx, int side) {
            for (float t = 2.5f; t <= (side == -1 ? 3.5f : 4.4f); t += .1f) {
                int hits = 0;
                for (int i = 1; i <= 8; i++) {
                    int col = Math.round(x + dx * i / 10);
                    if ((gray[Math.round(y + side*t*g)*w + col] & 255) < 150
                            && (gray[Math.round(y + side*(t + .4f)*g)*w + col] & 255) < 150) hits++;
                }
                if (hits >= 7) return true;
            }
            return false;
        }
    }
}
