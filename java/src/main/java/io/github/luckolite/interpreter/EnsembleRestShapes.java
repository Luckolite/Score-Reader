// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import io.github.luckolite.interpreter.SixteenthRestDetector.Staff;

/** Recover complete quarter glyphs and eighth rests aligned to independent peers. */
final class EnsembleRestShapes {
    private EnsembleRestShapes() {}

    static List<ScoreRestEvent> recover(List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes,
            List<MeasureRegion> bars, List<Staff> staffs, byte[] labels, byte[] gray, int w, int h) {
        if (staffs.size() < 3 || w <= 0 || h <= 0 || bars.isEmpty() || labels == null || gray == null
                || labels.length != (long) w * h || gray.length != labels.length) return rests;
        var revised = new ArrayList<>(rests);
        var scan = new PrintedInkComponents();
        byte[] mask = new byte[0];
        for (var staff : staffs) {
            float gap = staff.gap();
            if (staff.count() < 3 || !(gap >= 10 && gap <= 32)) continue;
            int start = Math.max(0, Math.round(staff.top() - gap));
            int end = Math.min(h, Math.round(staff.bottom() + gap));
            if (start >= end) continue;
            int size = (end - start) * w;
            if (mask.length < size) mask = new byte[size];
            for (int i = 0; i < size; i++)
                mask[i] = (byte) (labels[start * w + i] == OmrMeasurePostProcessor.STEM_OR_REST ? 0 : 1);
            scan.scan(mask, w, 0, 0, w, end - start, 0, (left, top, right, bottom, area) -> {
                int height = bottom - top, width = right - left;
                boolean shortBody = height < 2.25f * gap;
                if (height < 1.5f * gap || height > 3.35f * gap || width < .74f * gap || width > 1.35f * gap
                        || area < .5f * gap * gap || area > 1.85f * gap * gap) return true;
                float x = (left + right) * .5f, y = start + (top + bottom) * .5f;
                if (Math.abs(y - (staff.top() + staff.bottom()) * .5f) > .75f * gap) return true;
                // Eighth rests carry most ink above the midpoint. A quarter
                // has a narrow waist above a second broad stroke.
                int[] bands = new int[6];
                int ink = 0;
                for (int dy = 0; dy < height; dy++) for (int col = left; col < right; col++) {
                    int at = (start + top + dy) * w + col;
                    if (labels[at] != OmrMeasurePostProcessor.STEM_OR_REST) continue;
                    bands[dy * 6 / height]++;
                    if ((gray[at] & 255) < 165) ink++;
                }
                if (ink < .45f * area) return true;
                boolean clipped = false;
                if (shortBody) {
                    if (bands[0] + bands[1] + bands[2] < .64f * area || bands[5] > .16f * area
                            || bands[4] + bands[5] < .12f * area) return true;
                } else if (area < .86f * gap * gap || bands[0] > .14f * area || bands[4] < .22f * area
                        || bands[2] < .16f * area || bands[3] >= bands[4] * .78f
                        || bands[5] > .2f * area) {
                    if (!clippedQuarter(bands, area, gap)) return true;
                    clipped = true;
                }
                for (int m = 0; m < bars.size(); m++) {
                    var bar = bars.get(m);
                    if (x <= bar.left() * w || x >= bar.right() * w || y <= bar.top() * h || y >= bar.bottom() * h) continue;
                    float span = (bar.right() - bar.left()) * w;
                    float pos = (x - bar.left() * w) / span;
                    if (clipped && !alignedQuarters(revised, m, staff, pos, span, gap)) return true;
                    for (var n : notes)
                        if (n.measureIndex() == m && n.staffIndex() == staff.index()
                                && Math.abs(n.positionInMeasure() - pos) * span < .8f * gap) return true;
                    int old = -1;
                    for (int i = 0; i < revised.size(); i++) {
                        var r = revised.get(i);
                        if (r.measureIndex() != m || r.staffIndex() != staff.index()) continue;
                        if (r.isFullMeasure()) return true;
                        if (Math.abs(r.positionInMeasure() - pos) * span < .85f * gap) {
                            if (shortBody || r.durationBeats() >= 1 || old >= 0) return true;
                            old = i;
                        }
                    }
                    if (shortBody) {
                        boolean paired = false;
                        for (var r : rests)
                            if (r.measureIndex() == m && r.staffCount() == staff.count()
                                    && r.staffIndex() != staff.index() && r.durationBeats() == .5
                                    && Math.abs(r.positionInMeasure() - pos) * span <= .55f * gap
                                    && r.pageHeight() * h >= 1.4f * gap) paired = true;
                        if (!paired) return true;
                    }
                    boolean dot = !shortBody && dotted(gray, w, h, x, y, gap);
                    var rest = new ScoreRestEvent(m, pos, y / h, height / (float) h, staff.index(), staff.count(),
                            shortBody ? .5 : dot ? 1.5 : 1);
                    if (old < 0) revised.add(rest);
                    else revised.set(old, rest);
                    break;
                }
                return true;
            });
        }
        if (revised.equals(rests)) return rests;
        revised.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex).thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return List.copyOf(revised);
    }

    // A clipped tip shifts the six height bands. Two distinct matching rests
    // in the same column still corroborate a broad upper and lower turn.
    static boolean clippedQuarter(int[] bands, int area, float gap) {
        return area >= .86f * gap * gap && bands[0] <= .21f * area && bands[1] >= .19f * area
                && bands[2] <= .16f * area && bands[3] + bands[4] >= .37f * area
                && bands[5] <= .14f * area;
    }

    private static boolean alignedQuarters(List<ScoreRestEvent> rests, int bar, Staff staff,
            float pos, float span, float gap) {
        int first = -1;
        for (var r : rests) {
            if (r.measureIndex() != bar || r.staffCount() != staff.count() || r.staffIndex() == staff.index()
                    || r.durationBeats() != 1 || Math.abs(r.positionInMeasure() - pos) * span > .68f * gap) continue;
            if (first >= 0 && first != r.staffIndex()) return true;
            first = r.staffIndex();
        }
        return false;
    }

    private static boolean dotted(byte[] gray, int w, int h, float x, float y, float gap) {
        int left = Math.round(x + .66f * gap), right = Math.round(x + 1.75f * gap);
        int start = Math.round(y - .72f * gap), end = Math.round(y + .22f * gap);
        if (left < 0 || right >= w || start < 0 || end >= h) return false;
        int rows = 0;
        for (int row = start; row <= end; row++) {
            int n = 0;
            for (int i = left; i <= right; i++) if ((gray[row * w + i] & 255) < 160) n++;
            if (n >= .19f * gap && n <= .58f * gap && (gray[row * w + left] & 255) > 170 && (gray[row * w + right] & 255) > 170) {
                if (++rows >= .2f * gap) return true;
            } else rows = 0;
        }
        return false;
    }
}
