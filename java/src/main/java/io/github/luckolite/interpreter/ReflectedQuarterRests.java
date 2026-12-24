// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Some engravings print a quarter rest as a reflected eighth rest. */
final class ReflectedQuarterRests {
    private ReflectedQuarterRests() {}

    static List<ScoreRestEvent> recover(List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes,
            List<MeasureRegion> bars, byte[] gray, byte[] raw, int width, int height) {
        if (rests.size() < 2 || rests.size() > 512 || gray == null || raw == null
                || gray.length != (long) width * height || raw.length != gray.length) return rests;
        var hits = new ArrayList<Integer>();
        for (int i = 0; i < rests.size(); i++) {
            var r = rests.get(i);
            if (r.staffCount() != 2 || r.durationBeats() != .5 || r.measureIndex() < 0
                    || r.measureIndex() >= bars.size()) continue;
            var bar = bars.get(r.measureIndex());
            int x = Math.round(width * (bar.left() + r.positionInMeasure() * (bar.right() - bar.left())));
            int y = Math.round(height * r.pageY()), h = Math.round(height * r.pageHeight());
            if (reflected(raw, width, height, x, y, h)
                    && (gray == raw || reflected(gray, width, height, x, y, h))) hits.add(i);
        }
        if (hits.size() < 2) return rests;
        ArrayList<ScoreRestEvent> result = null;
        for (int i : hits) for (int j : hits) {
            var a = rests.get(i);
            var b = rests.get(j);
            if (a.measureIndex() != b.measureIndex() || a.staffIndex() != b.staffIndex()
                    || b.positionInMeasure() - a.positionInMeasure() < .12
                    || !paired(notes, a, b)) continue;
            if (result == null) result = new ArrayList<>(rests);
            result.set(i, quarter(a));
            result.set(j, quarter(b));
        }
        return result == null ? rests : List.copyOf(result);
    }

    private static ScoreRestEvent quarter(ScoreRestEvent r) {
        return new ScoreRestEvent(r.measureIndex(), r.positionInMeasure(), r.pageY(), r.pageHeight(),
                r.staffIndex(), r.staffCount(), 1);
    }

    // A pair of beamed eighths must run exactly between the two candidate rests.
    private static boolean paired(List<ScoreNoteEvent> notes, ScoreRestEvent a, ScoreRestEvent b) {
        int pulses = 0;
        float step = (b.positionInMeasure() - a.positionInMeasure()) / 2;
        for (var n : notes) {
            if (n.measureIndex() != a.measureIndex()) continue;
            float dx = n.positionInMeasure() - a.positionInMeasure();
            if (dx < -.023 || dx > 2 * step + .023) continue;
            if (n.staffIndex() == a.staffIndex() || n.staffCount() != 2 || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || ScoreNoteTiming.grace(n)) return false;
            int slot = Math.round(dx / step);
            if (Math.abs(dx - slot * step) > (slot == 1 ? step * .28 : .023)
                    || slot < 2 && (n.beamCount() != 1 || n.augmentationDots() != 0)) return false;
            pulses |= 1 << slot;
        }
        return pulses == 7;
    }

    // Upper right bulb, narrow lower shaft sloping down and right. Ignore the central staff line.
    private static boolean reflected(byte[] ink, int w, int height, int x, int y, int h) {
        if (h < 14 || h > 128 || x < h || y < h || x + h >= w || y + h >= height) return false;
        int left = 0, right = 0, high = 0, low = 0, highX = 0, lowX = 0;
        for (int dy = Math.round(.14f * h); dy <= .4f * h; dy++) {
            for (int dx = -h / 2; dx <= h / 2; dx++) {
                if ((ink[(y - dy) * w + x + dx] & 255) < 140) {
                    if (dx > 0) right++; else left++;
                }
                if ((ink[(y + dy) * w + x + dx] & 255) >= 140) continue;
                if (dy < .27 * h) { high++; highX += dx; }
                else { low++; lowX += dx; }
            }
        }
        int area = h * h;
        return right > .044 * area && right > 1.25 * left
                && high > .004 * area && high < .03 * area && low > .004 * area && low < .03 * area
                && highX < -.045 * h * high && lowX / (float) low - highX / (float) high > .012 * h;
    }
}
