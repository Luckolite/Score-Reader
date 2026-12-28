// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;

/** Verifies interior measure boundaries against the visible rails before comparing two reads. */
final class MeasureGridReview {
    private MeasureGridReview() {}

    record Evidence(int supported, int unsupported, int empty, List<Head> omittedRules) {
        Evidence(int supported, int unsupported) { this(supported, unsupported, 0); }
        Evidence(int supported, int unsupported, int empty) { this(supported, unsupported, empty, List.of()); }
        int omitted() { return omittedRules.size(); }

        boolean needsDetail() {
            return omitted() > 0 || empty >= 2 || unsupported >= 2 && unsupported * 5 >= supported + unsupported;
        }
    }

    static Evidence inspect(ScorePageInterpretation score, byte[] ink, int width, int height) {
        return inspect(score, ink, ink, width, height);
    }

    static Evidence inspect(ScorePageInterpretation score, byte[] ink, byte[] source, int width, int height) {
        if (score == null || score.notes().size() < 12 || score.measures().isEmpty()
                || ink == null || ink.length != (long) width * height)
            return new Evidence(0, 0);
        var rails = RawStaffLineDetector.detectDeskewed(ink, width, height).stream()
                .map(line -> new PlayingTechniqueDetector.Staff(line.top(), line.bottom(), line.gap(), 0, 1))
                .toList();
        return inspect(score, rails, ink, source, width, height);
    }

    static Evidence inspect(ScorePageInterpretation score, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] ink, int width, int height) {
        return inspect(score, staffs, ink, ink, width, height);
    }

    static Evidence inspect(ScorePageInterpretation score, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] ink, byte[] source, int width, int height) {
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
        return new Evidence(supported, unsupported, empty, omittedRules(score, staffs, source, width, height));
    }

    /** Search only inside written measure regions and use the original raster. */
    private static List<Head> omittedRules(ScorePageInterpretation score, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] source, int width, int height) {
        if (source == null || source.length != (long) width * height) return List.of();
        var omitted = new java.util.ArrayList<Head>();
        var bars = score.measures();
        java.util.Map<Integer, List<ScoreNoteEvent>> stems = null;
        for (int index = 0; index < bars.size(); index++) {
            var bar = bars.get(index);
            var rows = staffs.stream().filter(staff -> {
                float center = (staff.top() + staff.bottom()) * .5f;
                return center >= bar.top() * height && center <= bar.bottom() * height;
            }).sorted(java.util.Comparator.comparingDouble(PlayingTechniqueDetector.Staff::top)).toList();
            if (rows.isEmpty()) continue;
            float gap = connectedStaffGap(rows);
            if (gap == 0) continue;
            int minimum = Math.max(22, Math.round(gap * 3.25f));
            int left = Math.max(minimum, Math.round(bar.left() * width) + minimum);
            int right = Math.min(width - 1 - minimum, Math.round(bar.right() * width) - minimum);
            if (right - left < minimum) continue;
            int top = Math.round(rows.get(0).top()), bottom = Math.round(rows.get(rows.size() - 1).bottom());
            if (top < gap || bottom + gap >= height) continue;
            var nominal = rows.stream().map(MeasureGridReview::nominalRows).toArray(int[][]::new);
            var rails = new float[rows.size()][];
            for (int x = left; x <= right; x++) {
                if (!sampledAxis(source, width, x, top, bottom)) continue;
                if (!fitRails(source, width, height, x, rows, nominal, rails)
                        || !provedAxis(source, width, height, x, rails, gap)) continue;
                if (rows.size() == 1) {
                    if (stems == null) stems = score.notes().stream()
                            .filter(note -> note.kind() == ScoreNoteEvent.Kind.PITCHED && note.stemDirection() != 0)
                            .collect(java.util.stream.Collectors.groupingBy(ScoreNoteEvent::measureIndex));
                    if (ownsShaft(stems.getOrDefault(index, List.of()), bar, source, width, height, x, rails[0], gap))
                        continue;
                }
                omitted.add(new Head(x / (double) width, (top + bottom) / (2.0 * height)));
                x += minimum;
            }
        }
        return List.copyOf(omitted);
    }

    private static float connectedStaffGap(List<PlayingTechniqueDetector.Staff> rows) {
        float smallest = Float.POSITIVE_INFINITY, largest = 0;
        for (int i = 0; i < rows.size(); i++) {
            var staff = rows.get(i);
            float gap = staff.gap();
            if (!(gap >= 6) || !Float.isFinite(gap)) return 0;
            smallest = Math.min(smallest, gap);
            largest = Math.max(largest, gap);
            if (i > 0) {
                var prior = rows.get(i - 1);
                float space = staff.top() - prior.bottom();
                float local = Math.min(gap, prior.gap());
                if (!(space >= local && space <= local * 9)) return 0;
            }
        }
        return smallest <= 35 && largest <= smallest * 1.22 ? smallest : 0;
    }

    private static boolean fitRails(byte[] source, int width, int height, int x,
            List<PlayingTechniqueDetector.Staff> rows, int[][] nominal, float[][] rails) {
        for (int i = 0; i < rows.size(); i++) {
            rails[i] = FiniteBarlineEvidence.connectionStaffRows(
                    source, width, height, x, nominal[i], rows.get(i).gap(), 0);
            if (rails[i] == null || i > 0 && rails[i][0] <= rails[i - 1][4]) return false;
        }
        return true;
    }

    private static boolean ownsShaft(List<ScoreNoteEvent> notes, MeasureRegion bar, byte[] source,
            int width, int height, int shaft, float[] rails, float gap) {
        for (var note : notes) {
            int direction = note.stemDirection();
            float x = (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
            float y = note.pageY() * height;
            float distance = (shaft - x) * direction;
            float end = direction < 0 ? rails[0] : rails[4];
            if (!(distance >= gap * .25f && distance <= gap * 1.15f
                    && Math.abs(y - end) <= gap * .8f)) continue;
            int center = Math.round(x);
            int row = Math.round(y);
            int tolerance = Math.max(1, Math.round(gap * .18f));
            // An adjacent head in a dense measure cannot veto a real rule. Require
            // a dark connection at the stem's notehead end in the original raster.
            for (int dy = -tolerance; dy <= tolerance; dy++) {
                int at = row + dy;
                if (at < 0 || at >= height || center < 0 || center >= width
                        || Math.abs(at - end) < gap * .18f) continue;
                int dark = 0;
                for (int column = Math.min(center, shaft); column <= Math.max(center, shaft); column++)
                    if ((source[at * width + column] & 255) < 150) dark++;
                if (dark == Math.abs(center - shaft) + 1) return true;
            }
        }
        return false;
    }

    private static int[] nominalRows(PlayingTechniqueDetector.Staff staff) {
        var rows = new int[5];
        for (int i = 0; i < rows.length; i++) rows[i] = Math.round(staff.top() + i * staff.gap());
        return rows;
    }

    private static boolean sampledAxis(byte[] source, int width, int x, int top, int bottom) {
        for (int i = 1; i <= 7; i++) {
            int y = top + i * (bottom - top) / 8;
            if ((source[y * width + x] & 255) >= RawStaffLineDetector.DARK) return false;
        }
        return true;
    }

    private static boolean provedAxis(byte[] source, int width, int height, int x, float[][] rails, float gap) {
        float[] upper = rails[0], lower = rails[rails.length - 1];
        int top = Math.round(upper[0]), bottom = Math.round(lower[4]);
        if (upper == lower) {
            int[] rows = new int[5];
            for (int i = 0; i < rows.length; i++) rows[i] = Math.round(upper[i]);
            return FiniteBarlineEvidence.isolatedFullHeightRule(source, width, height, x, rows, gap, 0)
                    && !ClosedHeadBarlineGuard.attached(source, width, height, x, top, bottom, gap);
        }
        int dark = 0, blank = 0, maxBlank = Math.max(1, Math.round(gap * .2f));
        for (int y = top; y <= bottom; y++) {
            if ((source[y * width + x] & 255) < RawStaffLineDetector.DARK) {
                dark++;
                blank = 0;
            } else if (rails.length > 2 && ++blank > maxBlank) return false;
        }
        if (dark < (bottom - top + 1) * .97f) return false;
        boolean thin = rails.length == 2
                ? GrandStaffBarlineInk.grandThinAxis(source, width, x, top, bottom, gap, upper, lower)
                : GrandStaffBarlineInk.ensembleThinAxis(source, width, x, gap, rails);
        if (!thin) return false;
        for (float[] row : rails)
            if (ClosedHeadBarlineGuard.attached(source, width, height, x,
                    Math.round(row[0]), Math.round(row[4]), gap)) return false;
        return true;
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
        return stronger(original, alternate, candidate.measures()) && !candidate.measures().isEmpty()
                && candidate.notes().size() >= 12 && candidate.multiRestGroups().isEmpty()
                && comparable(heads(primary), heads(candidate));
    }

    static boolean stronger(Evidence original, Evidence alternate, List<MeasureRegion> candidate) {
        int removedUnsupported = original.unsupported() - alternate.unsupported();
        int removedEmpty = original.empty() - alternate.empty();
        int recovered = original.omitted() - alternate.omitted();
        int addedSupported = alternate.supported() - original.supported();
        return original.needsDetail() && removedUnsupported >= 0 && removedEmpty >= 0 && recovered >= 0
                && addedSupported >= 0 && (removedUnsupported + removedEmpty >= 2
                        || recovered > 0 && addedSupported >= recovered
                            && recoveredRules(candidate, original.omittedRules()) >= recovered);
    }

    private static int recoveredRules(List<MeasureRegion> bars, List<Head> omitted) {
        boolean[] matched = new boolean[omitted.size()];
        int recovered = 0;
        for (int i = 1; i < bars.size(); i++) {
            var left = bars.get(i - 1);
            var right = bars.get(i);
            if (left.left() >= right.left()) continue;
            double top = Math.max(left.top(), right.top()), bottom = Math.min(left.bottom(), right.bottom());
            for (int j = 0; j < omitted.size(); j++) {
                var point = omitted.get(j);
                if (!matched[j] && top <= point.y() && point.y() <= bottom
                        && Math.abs(left.right() - point.x()) <= .012 && Math.abs(right.left() - point.x()) <= .012) {
                    matched[j] = true;
                    recovered++;
                    break;
                }
            }
        }
        return recovered;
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
