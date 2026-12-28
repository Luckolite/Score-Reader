// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** An invocation-local witness that the bottom two staves share a printed brace in each system. */
final class MixedStaffBrace {
    private static final float[] OPENING_SHEARS = {0, .04f, -.04f, .08f, -.08f, .12f, -.12f, .16f, -.16f};

    record SystemPair(int firstMeasureIndex, int measureCount, int staffCount,
                  List<Float> openingBounds, List<Float> closingBounds) {
        SystemPair {
            openingBounds = List.copyOf(openingBounds);
            closingBounds = List.copyOf(closingBounds);
        }
    }

    private MixedStaffBrace() {}

    static List<SystemPair> prove(List<SelectedMeasureOrigins.PhysicalMember> tracks,
            List<PlayingTechniqueDetector.Staff> staffs, List<MeasureRegion> measures,
            byte[] source, byte[] prepared, int width, int height) {
        if (tracks.size() < 2 || staffs.size() != tracks.size() || measures.isEmpty() || source == null
                || prepared == null || source.length != (long) width * height || prepared.length != source.length)
            return List.of();
        var systems = new ArrayList<SystemPair>();
        int start = 0, first = 0;
        while (start < measures.size()) {
            int end = start + 1;
            while (end < measures.size() && measures.get(end - 1).bottom() >= measures.get(end).top()) end++;
            if (first >= staffs.size()) return List.of();
            int count = staffs.get(first).count();
            if ((count != 2 && count != 3) || first + count > staffs.size()) return List.of();
            for (int lane = 0; lane < count; lane++) {
                var staff = staffs.get(first + lane);
                var track = tracks.get(first + lane);
                if (staff.index() != lane || staff.count() != count || track.rows == null
                        || !sameStaffFrame(track, staff)) return List.of();
            }
            var upper = tracks.get(first + count - 2);
            var lower = tracks.get(first + count - 1);
            if (!braced(upper, lower, source, prepared, width, height)
                    || count == 3 && braced(tracks.get(first), upper, source, prepared, width, height))
                return List.of();
            var opening = measures.get(start);
            var closing = measures.get(end - 1);
            var openingRails = tracks.get(first).track.at(opening.left() * width);
            var closingRails = lower.track.at(closing.right() * width);
            if (Math.abs(opening.top() * height - (openingRails[0] - 4 * openingRails[1])) > openingRails[1] * 9
                    || Math.abs(closing.bottom() * height - closingRails[0]) > closingRails[1] * 9) return List.of();
            systems.add(new SystemPair(start, end - start, count, bounds(opening), bounds(closing)));
            first += count;
            start = end;
        }
        return first == staffs.size() ? List.copyOf(systems) : List.of();
    }

    private static boolean sameStaffFrame(SelectedMeasureOrigins.PhysicalMember track,
            PlayingTechniqueDetector.Staff staff) {
        if (Math.abs(track.rows[0] - staff.top()) <= track.gap * .55f) return true;
        if (track.track == null) return false;
        // On a warped page the two passes can anchor the same staff at different columns.
        for (int i = 3; i <= 7; i++) {
            int x = track.left + (track.right - track.left) * i / 10;
            var rails = track.track.at(x);
            if (Math.abs(rails[0] - 4 * rails[1] - staff.top()) <= track.gap * .55f
                    && Math.abs(rails[0] - staff.bottom()) <= track.gap * .55f
                    && Math.abs(rails[1] - staff.gap()) <= track.gap * .2f) return true;
        }
        return false;
    }

    private static List<Float> bounds(MeasureRegion measure) {
        return List.of(measure.left(), measure.right(), measure.top(), measure.bottom());
    }

    private static boolean braced(SelectedMeasureOrigins.PhysicalMember upper,
            SelectedMeasureOrigins.PhysicalMember lower, byte[] source, byte[] prepared, int width, int height) {
        if (upper.track == null || lower.track == null) return false;
        float gap = (upper.gap + lower.gap) * .5f;
        if (gap < 6 || gap > 36 || Math.abs(upper.left - lower.left) > gap * 5) return false;
        int first = Math.min(upper.left, lower.left), last = first + Math.round(gap * 3);
        int step = Math.max(2, Math.round(gap * .2f));
        for (int x = first; x <= last; x += step) {
            var upperRails = upper.track.at(x);
            var lowerRails = lower.track.at(x);
            float top = upperRails[0] - 4 * upperRails[1], bottom = lowerRails[0];
            if (bottom - top < gap * 8 || bottom - top > gap * 27) continue;
            for (float shear : OPENING_SHEARS) {
                if (projectedBrace(source, width, height, x, top, bottom, gap, shear)
                        && (source == prepared || projectedBrace(prepared, width, height, x, top, bottom, gap, shear)))
                    return true;
            }
        }
        return false;
    }

    private static boolean projectedBrace(byte[] ink, int width, int height, int x,
            float top, float bottom, float gap, float shear) {
        int left = Math.max(0, x - Math.round(gap * 8)), right = Math.min(width, x + Math.round(gap * 4));
        int y0 = Math.max(0, Math.round(top - gap * 2)), y1 = Math.min(height, Math.round(bottom + gap * 2) + 1);
        if (right <= left || y1 <= y0) return false;
        int stride = right - left, rows = y1 - y0;
        byte[] projected = new byte[stride * rows];
        float middle = (top + bottom) * .5f;
        for (int y = y0; y < y1; y++) {
            int shift = Math.round((y - middle) * shear);
            for (int col = left; col < right; col++) {
                int sourceX = col + shift;
                projected[(y-y0)*stride+col-left] = sourceX >= 0 && sourceX < width
                        ? ink[y*width+sourceX] : (byte) 255;
            }
        }
        return GrandStaffDynamics.braceBesideOpeningRule(projected, stride, rows,
                x-left, top-y0, bottom-y0, gap, true);
    }
}
