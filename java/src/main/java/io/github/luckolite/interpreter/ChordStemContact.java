// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** A slur touching a through-stem can look like a downstem second on its right. */
final class ChordStemContact {
    private ChordStemContact() {}

    static List<ScoreNoteEvent> apply(List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            List<PlayingTechniqueDetector.Staff> rows, byte[] labels, byte[] ink, int w, int h) {
        if (rows == null || rows.size() != 2 || notes.size() > 512 || labels == null || ink == null
                || w <= 0 || h <= 0 || ink.length != (long) w * h || labels.length != ink.length) return notes;
        ArrayList<ScoreNoteEvent> retained = null;
        for (int i = notes.size() - 1; i >= 0; i--) {
            var n = notes.get(i);
            if (n.stemDirection() != -1 || !plain(n) || n.measureIndex() < 0 || n.measureIndex() >= bars.size()
                    || n.staffIndex() < 0 || n.staffIndex() > 1) continue;
            var bar = bars.get(n.measureIndex());
            float gap = rows.get(n.staffIndex()).gap(), span = (bar.right() - bar.left()) * w;
            if (!(gap >= 10 && gap <= 32 && span > 6 * gap)) continue;
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span), y = Math.round(n.pageY() * h);
            if (x < gap || x + gap >= w || y < 2 * gap || y + 2 * gap >= h) continue;
            boolean above = false, below = false, second = false;
            for (var a : notes) {
                if (a.measureIndex() != n.measureIndex() || a.staffIndex() != n.staffIndex() || a == n) continue;
                float dx = (n.positionInMeasure() - a.positionInMeasure()) * span / gap;
                if (dx < .36f || dx > .91f || !plain(a) || a.stemDirection() < 0) continue;
                int delta = a.staffStep() - n.staffStep();
                if (delta >= 2) above = true;
                if (delta <= -3 && a.stemDirection() == 1) below = true;
                if (delta == -1 && a.stemDirection() == 1 && a.writtenAccidental() == n.writtenAccidental()
                        && Math.abs((a.pageY() - n.pageY()) * h / gap - .5f) < .21f) second = true;
            }
            if (!above || !below || !second || !throughStem(labels, ink, w, x, y, gap)) continue;
            if (retained == null) retained = new ArrayList<>(notes);
            retained.remove(i);
        }
        return retained == null ? notes : List.copyOf(retained);
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.kind() == ScoreNoteEvent.Kind.PITCHED
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.beamCount() == 0
                && n.unbeamedDurationBeats() == 1 && n.augmentationDots() == 0 && !n.crossStaffBeam()
                && n.tupletDivisor() == 1 && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && n.articulations() == 0 && n.boundaryTies() == 0 && !n.tiedFromPrevious() && n.octaveShift() == 0
                && !n.compactOpening() && n.harmonicSemitones() == 0 && n.openStringTouch() == null;
    }

    private static boolean throughStem(byte[] labels, byte[] ink, int w, int x, int y, float gap) {
        int half = Math.round(1.6f * gap);
        for (int col = x - Math.round(.16f * gap); col <= x + Math.round(.16f * gap); col++) {
            int dark = 0;
            for (int row = y - half; row <= y + half; row++)
                if ((ink[row * w + col] & 255) < 150) dark++;
            if (dark < 1.9f * half) continue;
            // An independent left stem supports a real opposing voice.
            for (int left = x - Math.round(.82f * gap); left <= x - Math.round(.34f * gap); left++) {
                int spine = 0;
                for (int row = y; row <= y + half; row++)
                    if ((ink[row * w + left] & 255) < 150) spine++;
                if (spine >= .9f * half) return false;
            }
            int right = 0, heads = 0;
            for (int u = 3; u <= 5; u++) for (int v = -3; v <= 3; v++) {
                int pos = Math.round(y + v * .1f * gap) * w + Math.round(x + u * .1f * gap);
                if ((ink[pos] & 255) < 150) right++;
                if (labels[pos] == OmrMeasurePostProcessor.NOTEHEAD) heads++;
            }
            return right <= 10 && heads <= 2;
        }
        return false;
    }
}
