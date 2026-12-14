// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Rejoin a lost, chromatically raised lower neighbor in an opposed sixteenth run. */
final class InnerSixteenthRecovery {
    private InnerSixteenthRecovery() {}

    static ScoreNoteEvent find(List<ScoreNoteEvent> upper, MeasureRegion bar,
            byte[] gray, byte[] source, int width, int height) {
        if (upper.size() < 8 || upper.size() > 10 || gray == null || source == null || gray == source
                || width <= 0 || height <= 0 || gray.length != (long) width * height
                || gray.length != source.length) return null;
        float gap = (bar.bottom() - bar.top()) * height / 18;
        if (!Float.isFinite(gap) || gap < 10 || gap > 40) return null;
        var lane = new ArrayList<ScoreNoteEvent>(8);
        for (var n : upper) {
            if (n.staffIndex() != 0 || n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.augmentationDots() != 0 || n.octaveShift() != 0
                    || n.measureIndex() != upper.get(0).measureIndex()) return null;
            if (n.stemDirection() <= 0 || n.beamCount() == 2) lane.add(n);
        }
        if (lane.size() != 7) return null;
        var left = lane.get(4);
        var right = lane.get(5);
        if (left.staffStep() != right.staffStep() || left.staffStep() <= -35
                || left.clefBottomDiatonic() != right.clefBottomDiatonic()
                || left.beamCount() != 2 || right.beamCount() < 1 || right.beamCount() > 2
                || Math.abs(left.pageY() - right.pageY()) * height > .22f * gap) return null;
        float span = (bar.right() - bar.left()) * width;
        float a = bar.left() * width + left.positionInMeasure() * span;
        float b = bar.left() * width + right.positionInMeasure() * span;
        float y = (left.pageY() + right.pageY()) * height * .5f + .62f * gap;
        if (!Float.isFinite(a + b + y) || span <= 0 || b - a < 3.2f * gap || b - a > 5 * gap
                || a < 2 * gap || b >= width - gap || y < 2 * gap || y >= height - 3 * gap) return null;
        // Accidental spacing can push the missed attack well past the midpoint.
        int lo = Math.round(a + 1.85f * gap), hi = Math.round(b - 1.18f * gap);
        int x = center(gray, width, lo, hi, Math.round(y), gap);
        if (x < 0 || Math.abs(x - center(source, width, lo, hi, Math.round(y), gap)) > .16f * gap) return null;
        float position = (x - bar.left() * width) / span;
        for (var n : upper)
            if (Math.abs(n.positionInMeasure() - position) * span < .65f * gap) return null;
        int sign = accidental(gray, width, height, x, y, gap);
        if (sign == 0 || sign != accidental(source, width, height, x, y, gap)) return null;
        var head = new ScoreNoteEvent(left.measureIndex(), position, left.staffStep() - 1, 0, 2,
                y / height, false, 0, 2, sign, 0, 1, 0, 0, left.clefBottomDiatonic(), false,
                0, false, 0, 0, 1).withStemDirection(-1);
        lane.add(5, head);
        return ShortSixteenthMeasure.downwardOverRest(lane, bar, gray, width, height, gap) > 0
                && ShortSixteenthMeasure.downwardOverRest(lane, bar, source, width, height, gap) > 0
                ? head : null;
    }

    /** A tilted second ledger may survive only to the left of the stemless head.
     * The next two matching attacks bracket the recovered lower neighbor. */
    static boolean repeatsOnLedger(List<ScoreNoteEvent> moving, MeasureRegion bar,
            byte[] gray, byte[] source, int width, int height) {
        var n = moving.get(3);
        var repeat = moving.get(4);
        if (n.staffStep() != -5 || n.stemDirection() != 0 || n.beamCount() != 2
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP || moving.get(2).staffStep() != -2
                || repeat.staffStep() != -4 || repeat.clefBottomDiatonic() != n.clefBottomDiatonic()
                || repeat.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return false;
        float gap = (bar.bottom() - bar.top()) * height / 18;
        float x = (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * width;
        float y = n.pageY() * height;
        if (Math.abs(y - repeat.pageY() * height) > .28f * gap || x < 2 * gap || x + gap >= width
                || y < 2 * gap || y + gap >= height) return false;
        for (var plane : List.of(gray, source)) {
            int cx = Math.round(x), flank = Math.round(.28f * gap) * width;
            boolean proved = false;
            for (int dy = -Math.round(.22f * gap); dy <= 0; dy++) {
                int at = (Math.round(y) + dy) * width + cx;
                if ((plane[at] & 255) > 125) continue;
                int wing = at - Math.round(.69f * gap);
                int paper = Math.min(plane[wing - flank] & 255, plane[wing + flank] & 255);
                if ((plane[wing] & 255) + 55 < paper && (plane[wing + 1] & 255) + 40 < paper
                        && (plane[wing - Math.round(.27f * gap)] & 255) > 150) {
                    proved = true;
                    break;
                }
            }
            if (!proved) return false;
        }
        return true;
    }

    private static int center(byte[] plane, int width, int lo, int hi, int y, float gap) {
        // A filled head has a broad core of dark columns with clear paper above and below.
        int r = Math.round(.31f * gap), dy = Math.round(.72f * gap);
        int start = -1, last = -1;
        for (int x = lo; x <= hi; x++) {
            int paper = ((plane[(y - dy) * width + x] & 255) + (plane[(y + dy) * width + x] & 255)) / 2;
            int sum = 0;
            for (int row = y - r; row <= y + r; row++) sum += plane[row * width + x] & 255;
            if (sum / (2 * r + 1) >= Math.min(135, paper - 45)) continue;
            if (start < 0) start = x;
            if (last >= 0 && x - last > 2) return -1;
            last = x;
        }
        int extent = last - start + 1;
        return extent >= .5f * gap && extent <= 1.15f * gap ? (start + last + 1) / 2 : -1;
    }

    private static int accidental(byte[] ink, int width, int height, int x, float y, float gap) {
        int cx = Math.round(x - 1.4f * gap), cy = Math.round(y - .08f * gap);
        int r = Math.round(.5f * gap);
        // A downstem can shift the measured head center one pixel toward the sign.
        for (int i = cx; i <= cx + 1; i++)
            if (DoubleSharpGlyph.matchesRaw(ink, width, height, i - r, cy - r, i + r, cy + r, gap))
                return ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP;
        return OmrScoreInterpreter.provesBoundedSharpInk(ink, width, height, x, y, gap,
                Math.round(x - 1.66f * gap), Math.round(x - .62f * gap)) ? ScoreNoteEvent.ACCIDENTAL_SHARP : 0;
    }
}
