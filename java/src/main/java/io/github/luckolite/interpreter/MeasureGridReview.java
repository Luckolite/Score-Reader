// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Verifies interior measure boundaries against the visible rails before comparing two reads. */
final class MeasureGridReview {
    private MeasureGridReview() {}

    record Evidence(int supported, int unsupported, int empty) {
        Evidence(int supported, int unsupported) { this(supported, unsupported, 0); }

        boolean needsDetail() {
            return empty >= 2 || unsupported >= 2 && unsupported * 5 >= supported + unsupported;
        }
    }

    static Evidence inspect(ScorePageInterpretation score, byte[] ink, int width, int height) {
        if (score == null || score.notes().size() < 12 || score.measures().size() < 2)
            return new Evidence(0, 0);
        var rails = RawStaffLineDetector.detectDeskewed(ink, width, height).stream()
                .map(line -> new PlayingTechniqueDetector.Staff(line.top(), line.bottom(), line.gap(), 0, 1))
                .toList();
        return inspect(score, rails, ink, width, height);
    }

    static Evidence inspect(ScorePageInterpretation score, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] ink, int width, int height) {
        if (ink == null || ink.length != (long) width * height || staffs.isEmpty()
                || !score.multiRestGroups().isEmpty()) return new Evidence(0, 0);
        var bars = score.measures();
        boolean[] occupied = new boolean[bars.size()];
        for (var note : score.notes()) {
            int index = note.measureIndex();
            if (index >= 0 && index < occupied.length) occupied[index] = true;
        }
        for (var rest : score.rests()) {
            int index = rest.measureIndex();
            if (index >= 0 && index < occupied.length) occupied[index] = true;
        }
        int supported = 0, unsupported = 0, empty = 0;
        for (boolean hasContent : occupied) if (!hasContent) empty++;
        for (int index = 1; index < bars.size(); index++) {
            var before = bars.get(index - 1);
            var after = bars.get(index);
            float top = Math.max(before.top(), after.top()) * height;
            float bottom = Math.min(before.bottom(), after.bottom()) * height;
            if (!(bottom > top) || before.left() >= after.left()) continue;
            int left = Math.round(before.right() * width);
            int right = Math.round(after.left() * width);
            int eligible = 0, proved = 0;
            for (var staff : staffs) {
                float gap = staff.gap();
                float center = (staff.top() + staff.bottom()) * .5f;
                if (!(gap >= 5) || center < top || center > bottom
                        || Math.abs(left - right) > 1.8f * gap) continue;
                int radius = Math.max(2, Math.round(.5f * gap));
                int y0 = Math.round(staff.top()), y1 = Math.round(staff.bottom());
                int x = (left + right) / 2;
                if (x < radius || x + radius >= width || y0 < 0 || y1 >= height
                        || y1 - y0 < 3 * gap) continue;
                eligible++;
                if (verticalRule(ink, width, x, radius, y0, y1)) proved++;
            }
            if (eligible == 0) continue;
            if (proved * 3 >= eligible * 2) supported++;
            else unsupported++;
        }
        return new Evidence(supported, unsupported, empty);
    }

    private static boolean verticalRule(byte[] ink, int width, int center, int radius, int top, int bottom) {
        for (int x = center - radius; x <= center + radius; x++) {
            int dark = 0;
            for (int y = top; y <= bottom; y++) {
                if ((ink[y * width + x] & 255) < RawStaffLineDetector.DARK) dark++;
            }
            if (dark >= .83 * (bottom - top + 1)) return true;
        }
        return false;
    }

    static boolean prefers(ScorePageInterpretation primary, Evidence original,
            ScorePageInterpretation candidate, Evidence alternate) {
        return stronger(original, alternate) && !candidate.measures().isEmpty()
                && candidate.notes().size() >= 12 && candidate.multiRestGroups().isEmpty()
                && comparable(heads(primary), heads(candidate));
    }

    static boolean stronger(Evidence original, Evidence alternate) {
        int removedUnsupported = original.unsupported() - alternate.unsupported();
        int removedEmpty = original.empty() - alternate.empty();
        return original.needsDetail() && removedUnsupported >= 0 && removedEmpty >= 0
                && removedUnsupported + removedEmpty >= 2 && alternate.supported() >= original.supported();
    }

    record Head(double x, double y) {}

    private static List<Head> heads(ScorePageInterpretation score) {
        return score.notes().stream().filter(note -> note.kind() == ScoreNoteEvent.Kind.PITCHED)
                .map(note -> new Head(sourceX(score.measures(), note), note.pageY())).toList();
    }

    static boolean comparable(List<Head> first, List<Head> second) {
        return retainsHeadCoverage(first, second) && retainsHeadCoverage(second, first);
    }

    private static boolean retainsHeadCoverage(List<Head> from, List<Head> target) {
        var available = new boolean[target.size()];
        int matched = 0;
        for (var note : from) {
            if (!Double.isFinite(note.x()) || !Double.isFinite(note.y())) continue;
            int nearest = -1;
            double distance = .008 * .008;
            for (int i = 0; i < target.size(); i++) {
                var other = target.get(i);
                if (available[i]) continue;
                double dx = other.x() - note.x();
                double dy = other.y() - note.y();
                double squared = dx * dx + dy * dy;
                if (squared < distance) {
                    distance = squared;
                    nearest = i;
                }
            }
            if (nearest >= 0) {
                available[nearest] = true;
                matched++;
            }
        }
        return from.size() >= 12 && matched * 10 >= from.size() * 9;
    }

    private static float sourceX(List<MeasureRegion> bars, ScoreNoteEvent note) {
        int index = note.measureIndex();
        if (index < 0 || index >= bars.size()) return Float.NaN;
        var bar = bars.get(index);
        return bar.left() + note.positionInMeasure() * (bar.right() - bar.left());
    }
}
