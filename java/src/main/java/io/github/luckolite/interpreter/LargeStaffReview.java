// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** One bounded retry for a complete, oversized single staff with no initial bars. */
final class LargeStaffReview {
    private LargeStaffReview() {}

    static int width(ScorePageInterpretation primary, byte[] gray, int w, int h) {
        if (primary == null || !primary.measures().isEmpty() || !primary.notes().isEmpty()
                || !primary.rests().isEmpty() || gray == null || w < 1024 || h <= 160
                || w > 4096 || h * .035f >= 64 || gray.length != (long) w * h) return 0;
        int[] strength = new int[h];
        for (int y = 0; y < h; y++) strength[y] = RawStaffLineDetector.countDarkRow(gray, y * w, w);
        // Exactly five strong bands, with near-equal gaps and internal ink.
        int[] rows = new int[5];
        int count = 0, thickness = 0;
        for (int y = 0; y < h; y++) {
            if (strength[y] < w / 2) continue;
            if (count == 5) return 0;
            int first = y;
            while (y + 1 < h && strength[y + 1] >= w / 2) y++;
            thickness = Math.max(thickness, y - first + 1);
            rows[count++] = (first + y + 1) / 2;
        }
        if (count != 5) return 0;
        float gap = (rows[4] - rows[0]) / 4f;
        if (gap <= Math.max(40f, h * .035f) || gap > 64 || w < 22 * gap || thickness > .18f * gap) return 0;
        int music = 0;
        for (int i = 1; i < 5; i++) {
            if (Math.abs(rows[i] - rows[0] - i * gap) > .07f * gap) return 0;
            // Thin strokes and wider bodies must coexist between the rails.
            // Empty ruling or the vertical dividers of a grid are insufficient.
            int offset = ((rows[i - 1] + rows[i]) / 2) * w;
            int strokes = 0, bodies = 0;
            for (int x = 0; x < w; x++) {
                if ((gray[offset + x] & 255) > RawStaffLineDetector.DARK) continue;
                int left = x;
                while (x + 1 < w && (gray[offset + x + 1] & 255) <= RawStaffLineDetector.DARK) x++;
                int length = x - left + 1;
                if (length >= .04f * gap && length <= .2f * gap) strokes++;
                else if (length >= .45f * gap && length <= 1.6f * gap) bodies++;
            }
            if (strokes >= 2 && bodies >= 2) music++;
        }
        if (music < 3) return 0;
        // Re-segment the source near the middle of the well-supported spacing range.
        int target = Math.min(2048, Math.round(w * 22f / gap));
        return target >= 512 ? target : 0;
    }

    // No earlier notes can validate the retry. Require a coherent, complete
    // single line with explicit meter, resolved clef and independently closed bars.
    static boolean accepts(ScorePageInterpretation score) {
        if (score == null || score.notes().size() < 6 || score.measures().size() < 2
                || score.openingPickup() || !score.rests().isEmpty() || score.meterChanges().size() != 1)
            return false;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.numerator() <= 0 || meter.denominator() <= 0) return false;
        double expected = 4.0 * meter.numerator() / meter.denominator();
        int clef = score.notes().get(0).clefBottomDiatonic();
        if (clef != ScoreNoteEvent.CLEF_BASS && clef != ScoreNoteEvent.CLEF_TREBLE
                && clef != ScoreNoteEvent.CLEF_ALTO && clef != ScoreNoteEvent.CLEF_TENOR) return false;
        int measure = 0;
        double beats = 0, last = -1;
        for (var n : score.notes()) {
            if (n.measureIndex() != measure) {
                if (n.measureIndex() != measure + 1 || Math.abs(beats - expected) > .001) return false;
                measure++;
                beats = 0;
                last = -1;
            }
            double duration = ScoreNoteTiming.writtenDurationBeats(n);
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.clefBottomDiatonic() != clef
                    || n.staffCount() != 1 || n.stemDirection() == 0 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || !Double.isFinite(duration) || duration <= 0
                    || !(n.positionInMeasure() > last + .01 && n.positionInMeasure() <= 1)) return false;
            last = n.positionInMeasure();
            beats += duration;
        }
        return measure + 1 == score.measures().size() && Math.abs(beats - expected) < .001;
    }
}
