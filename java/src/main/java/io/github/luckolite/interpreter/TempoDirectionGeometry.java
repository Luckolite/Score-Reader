// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Reuses the original page staff scan and normalized measure bounds for one tempo pass. */
final class TempoDirectionGeometry {
    private final byte[] gray;
    private final int width, height;
    private final List<MeasureRegion> original;
    private List<RawStaffLineDetector.StaffLines> staffs;
    private List<MeasureRegion> measures;

    TempoDirectionGeometry(byte[] gray, int width, int height, List<MeasureRegion> original) {
        this.gray = gray;
        this.width = width;
        this.height = height;
        this.original = original;
    }

    List<RawStaffLineDetector.StaffLines> staffs() {
        if (staffs == null) staffs = tempoStaffs(
                gray, width, height, RawStaffLineDetector.detectPrepared(gray, width, height));
        return staffs;
    }

    // An antialiased rule can fall below the ordinary staff threshold on short systems.
    // Supplement only the first header. Require the same long, high-contrast columns
    // on all five rules, with white gutters between them.
    static List<RawStaffLineDetector.StaffLines> tempoStaffs(
            byte[] gray, int width, int height, List<RawStaffLineDetector.StaffLines> found) {
        if (gray == null || width < 96 || (long) width * height != gray.length) return found;
        int limit = Math.min(height, 256);
        if (!found.isEmpty()) limit = Math.min(limit, found.get(0).top());
        if (limit < 36) return found;
        int minimum = width / 4;
        int strongRows = 0;
        int[] dark = new int[limit];
        int[] strength = new int[limit];
        for (int y = 2; y < limit - 2; y++) {
            int count = 0;
            for (int p = y * width; p < (y + 1) * width; p += 2) {
                if ((gray[p] & 255) < 206 && (gray[p - width * 2] & 255) > 228
                        && (gray[p + width * 2] & 255) > 228) {
                    count += 2;
                    if ((gray[p] & 255) < 196) dark[y] += 2;
                }
            }
            strength[y] = count;
            if (count >= minimum) strongRows++;
        }
        if (strongRows < 5) return found;
        // A pale fringe on a dark rule must not win a tie for the row centre.
        // Retain isolated pale rules on compact staffs.
        for (int y = 2; y < limit - 2; y++)
            if (strength[y] >= minimum && dark[y] < minimum
                    && (dark[y - 1] >= minimum || dark[y + 1] >= minimum))
                strength[y] = dark[y];
        for (var staff : RawStaffLineDetector.detectFromStrength(strength, minimum, limit)) {
            if (staff.gap() < 5 || staff.top() < staff.gap() * 2 || staff.bottom() >= limit - 2) continue;
            int steady = 0;
            for (int y : staff.rows()) if (dark[y] >= minimum) steady++;
            if (steady < (staff.gap() <= 7 ? 3 : 5)) continue;
            int shared = 0;
            for (int x = 0; x < width; x += 2) {
                int rules = 0;
                for (int y : staff.rows()) if ((gray[y * width + x] & 255) < (staff.gap() <= 7 ? 206 : 196)) rules++;
                if (rules == 5) shared += 2;
            }
            if (shared < width * 3 / 8) continue;
            var result = new ArrayList<>(found);
            result.add(0, staff);
            return result;
        }
        return found;
    }

    List<MeasureRegion> measures() {
        if (measures == null) measures = directionMeasures(original, staffs(), height);
        return measures;
    }
    private static List<MeasureRegion> directionMeasures(
            List<MeasureRegion> measures, List<RawStaffLineDetector.StaffLines> staffs, int height) {
        List<MeasureRegion> result = new ArrayList<>();
        for (var measure : measures) {
            float top = measure.top();
            for (var staff : staffs) {
                float delta = staff.top() - measure.top() * height;
                if (delta >= 0
                        && delta <= staff.gap() * 3
                        && staff.bottom() < measure.bottom() * height) {
                    top = staff.top() / (float) height;
                    break;
                }
            }
            result.add(new MeasureRegion(measure.left(), measure.right(), top, measure.bottom()));
        }
        return result;
    }

}
