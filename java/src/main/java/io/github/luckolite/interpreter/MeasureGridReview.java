// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Verifies interior measure boundaries against the visible rails before comparing two reads. */
final class MeasureGridReview {
    private MeasureGridReview() {}

    record Evidence(int supported, int unsupported, int empty, List<Head> omittedRules, boolean hasMultiRest,
                    List<Head> ownedShafts) {
        Evidence(int supported, int unsupported, int empty, List<Head> omittedRules, boolean hasMultiRest) {
            this(supported, unsupported, empty, omittedRules, hasMultiRest, List.of());
        }
        Evidence(int supported, int unsupported, int empty, List<Head> omittedRules) {
            this(supported, unsupported, empty, omittedRules, false);
        }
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
        if (ink == null || ink.length != (long) width * height || staffs.isEmpty()) return new Evidence(0, 0);
        var bars = score.measures();
        boolean[] occupied = new boolean[bars.size()];
        var internalRestBoundaries = new java.util.BitSet(bars.size());
        for (var group : score.multiRestGroups()) {
            int first = group.firstMeasureIndex();
            int end = Math.min(bars.size(), first + group.measureCount());
            for (int index = first + 1; index < end; index++)
                if (bars.get(index - 1).equals(bars.get(index))) internalRestBoundaries.set(index);
        }
        for (var note : score.notes()) {
            int index = note.measureIndex();
            if (index >= 0 && index < occupied.length) occupied[index] = true;
        }
        for (var rest : score.rests()) {
            int index = rest.measureIndex();
            if (index >= 0 && index < occupied.length) occupied[index] = true;
        }
        int supported = 0, unsupported = 0, empty = 0;
        Set<PlayingTechniqueDetector.Staff> disputedRows = new HashSet<>();
        for (boolean hasContent : occupied) if (!hasContent) empty++;
        for (int index = 1; index < bars.size(); index++) {
            if (internalRestBoundaries.get(index)) continue;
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
                if (verticalRule(ink, width, x, radius, y0, y1)
                        || registeredRule(ink, source, width, height, x, radius, staff, top, bottom)) proved++;
            }
            if (eligible == 0) continue;
            if (proved * 3 >= eligible * 2) supported++;
            else {
                unsupported++;
                for (var staff : staffs) {
                    float center = (staff.top() + staff.bottom()) * .5f;
                    if (center >= top && center <= bottom) disputedRows.add(staff);
                }
            }
        }
        var ownedShafts = new java.util.ArrayList<Head>();
        return new Evidence(supported, unsupported, empty,
                omittedRules(score, staffs, ink, source, width, height, disputedRows, internalRestBoundaries,
                        ownedShafts), !score.multiRestGroups().isEmpty(), List.copyOf(ownedShafts));
    }

    /** Search only inside written measure regions and use the original raster. */
    private static List<Head> omittedRules(ScorePageInterpretation score, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] ink, byte[] source, int width, int height, Set<PlayingTechniqueDetector.Staff> disputedRows,
            java.util.BitSet internalRestBoundaries, List<Head> ownedShafts) {
        if (source == null || source.length != (long) width * height) return List.of();
        var omitted = new java.util.ArrayList<Head>();
        var bars = score.measures();
        java.util.Map<Integer, List<ScoreNoteEvent>> stems = null;
        for (int index = 0; index < bars.size(); index++) {
            // A collapsed rest has only its two printed ends, not its internal logical bars.
            if (internalRestBoundaries.get(index) || internalRestBoundaries.get(index + 1)) continue;
            var bar = bars.get(index);
            var rows = staffs.stream().filter(staff -> {
                float center = (staff.top() + staff.bottom()) * .5f;
                return center >= bar.top() * height && center <= bar.bottom() * height;
            }).sorted(java.util.Comparator.comparingDouble(PlayingTechniqueDetector.Staff::top)).toList();
            if (rows.isEmpty()) continue;
            float gap = connectedStaffGap(rows);
            if (gap == 0) continue;
            if (rows.size() == 2 && rows.stream().anyMatch(disputedRows::contains)) {
                int near = Math.round(gap * 1.4f);
                int innerLeft = Math.max(near, Math.round(bar.left() * width) + near);
                int innerRight = Math.min(width - 1 - near, Math.round(bar.right() * width) - near);
                omitted.addAll(registeredPairOmissions(ink, source, width, height, rows, innerLeft, innerRight, gap));
            }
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
                double y = (top + bottom) / (2.0 * height);
                if (rows.size() == 1) {
                    if (stems == null) stems = score.notes().stream()
                            .filter(note -> note.kind() == ScoreNoteEvent.Kind.PITCHED && note.stemDirection() != 0)
                            .collect(java.util.stream.Collectors.groupingBy(ScoreNoteEvent::measureIndex));
                    if (ownsShaft(stems.getOrDefault(index, List.of()), bar, source, width, height, x, rails[0], gap)) {
                        ownedShafts.add(new Head(x / (double) width, y));
                        continue;
                    }
                }
                int candidate = x;
                if (omitted.stream().noneMatch(rule -> Math.abs(rule.x() * width - candidate) <= gap
                        && bar.top() <= rule.y() && rule.y() <= bar.bottom()))
                    omitted.add(new Head(x / (double) width, y));
                x += minimum;
            }
        }
        return List.copyOf(omitted);
    }

    private static List<Head> registeredPairOmissions(byte[] ink, byte[] source, int width, int height,
            List<PlayingTechniqueDetector.Staff> rows, int left, int right, float gap) {
        var omitted = new java.util.ArrayList<Head>();
        var upper = rows.get(0);
        var lower = rows.get(1);
        int gutter = Math.round((upper.bottom() + lower.top()) * .5f);
        int half = Math.round(gap);
        if (gutter - half < 0 || gutter + half >= height) return omitted;
        int lean = Math.max(2, Math.round(gap * .6f));
        for (int x = left; x <= right; x++) {
            boolean gutterInk = false;
            for (int dx = -lean; dx <= lean && !gutterInk; dx += 2)
                gutterInk = OmrMeasurePostProcessor.joinedStroke(
                        ink, source, width, x, x + dx, gutter - half, gutter + half, gap, .86f);
            if (!gutterInk) continue;
            var axis = CurvedSystemOpening.registeredPairAxis(upper, lower, ink, source, width, height, x, gap);
            if (axis == null || !isolatedJoinedRule(source, width, height, axis, gap)) continue;
            omitted.add(new Head(axis.center() / (double) width, (axis.top() + axis.bottom()) / (2.0 * height)));
            x += Math.round(gap * 3.25f);
        }
        return omitted;
    }

    private static boolean isolatedJoinedRule(byte[] source, int width, int height,
            CurvedSystemOpening.PairAxis axis, float gap) {
        // An adjoining mark can obscure one end of a joined rule. A stroke
        // that continues outside both outer rails can be a paper or scan edge.
        boolean finite = FiniteBarlineEvidence.axisEndsAt(source, width, height, axis.from(), axis.top(), -1, gap)
                || FiniteBarlineEvidence.axisEndsAt(source, width, height, axis.to(), axis.bottom(), 1, gap);
        return finite && !ClosedHeadBarlineGuard.attached(source, width, height,
                        axis.xAt((axis.top() + axis.upperBottom()) / 2), axis.top(), axis.upperBottom(), gap)
                && !ClosedHeadBarlineGuard.attached(source, width, height,
                        axis.xAt((axis.lowerTop() + axis.bottom()) / 2), axis.lowerTop(), axis.bottom(), gap);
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

    private static boolean registeredRule(byte[] ink, byte[] source, int width, int height,
            int x, int radius, PlayingTechniqueDetector.Staff staff, float regionTop, float regionBottom) {
        float gap = staff.gap(), nominal = staff.bottom();
        if (source == null || source.length != ink.length || gap < 6 || gap > 35) return false;
        if (registeredRuleAt(ink, source, width, height, x, radius, staff, nominal)) return true;

        // The measure boxes are fitted per segment. Their padded enclosure can locate
        // a curved outer staff even when the whole-row estimate is several spaces off.
        float fromBox = staff.count() == 1 ? (regionTop + regionBottom) * .5f + 2 * gap
                : staff.index() == 0 ? regionTop + 6.1f * gap
                : staff.index() == staff.count() - 1 ? regionBottom - 2.1f * gap : nominal;
        return Math.abs(fromBox - nominal) > gap * .6f && Math.abs(fromBox - nominal) <= 5 * gap
                && registeredRuleAt(ink, source, width, height, x, radius, staff, fromBox);
    }

    private static boolean registeredRuleAt(byte[] ink, byte[] source, int width, int height,
            int x, int radius, PlayingTechniqueDetector.Staff staff, float hint) {
        var rails = PrintedDirectionStaff.nearbyPrintedRules(source, width, height, x, hint, staff.gap());
        if (rails == null) return false;
        float gap = rails[1];
        int top = Math.round(rails[0] - 4 * gap), bottom = Math.round(rails[0]);
        if (top < 0 || bottom >= height) return false;
        int lean = Math.max(2, Math.round(gap * .6f));
        for (int from = x - radius; from <= x + radius; from++) {
            for (int to = Math.max(x - radius, from - lean); to <= Math.min(x + radius, from + lean); to++) {
                boolean narrow = OmrMeasurePostProcessor.joinedStroke(
                        ink, source, width, from, to, top, bottom, gap, .83f);
                // Wider shoulders can accommodate neighboring ink on a lone staff
                // when the original stroke ends at both outer rules.
                if (!narrow && (staff.count() != 1
                        || !OmrMeasurePostProcessor.joinedStroke(ink, source, width, from, to,
                                top, bottom, gap, .86f, Math.round(gap * .84f))
                        || !FiniteBarlineEvidence.axisEndsAt(source, width, height, from, top, -1, gap)
                        || !FiniteBarlineEvidence.axisEndsAt(source, width, height, to, bottom, 1, gap))) continue;
                if (!ClosedHeadBarlineGuard.attached(
                        source, width, height, (from + to) / 2, top, bottom, gap)) return true;
            }
        }
        return false;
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

    // One comparison only. Matching stops at the threshold or as soon as it
    // becomes unreachable, so matched is a witness count, not a maximum.
    static final class Observation {
        String reason;
        int required = -1, matched = -1;

        static boolean reject(Observation observation, String reason) {
            if (observation != null) observation.reason = reason;
            return false;
        }
    }

    static boolean prefers(ScorePageInterpretation primary, Evidence original,
            ScorePageInterpretation candidate, Evidence alternate) {
        return prefers(primary, original, candidate, alternate, null);
    }

    static boolean prefers(ScorePageInterpretation primary, Evidence original,
            ScorePageInterpretation candidate, Evidence alternate, Observation observation) {
        if (!stronger(original, alternate, candidate.measures()))
            return Observation.reject(observation, "boundaryEvidence");
        if (candidate.measures().isEmpty() || candidate.notes().size() < 12)
            return Observation.reject(observation, "sparseCandidate");
        if (!preservesMultiRests(primary, candidate)) return Observation.reject(observation, "multiRest");
        return comparable(heads(primary), heads(candidate), observation);
    }

    // Matching note heads cannot protect silent measures. Only compare printed rest
    // positions in the same frame, and keep their staff and logical span intact.
    private static boolean preservesMultiRests(ScorePageInterpretation primary, ScorePageInterpretation candidate) {
        if (!primary.multiRestGroups().equals(candidate.multiRestGroups())) return false;
        for (var group : primary.multiRestGroups()) {
            int end = group.firstMeasureIndex() + group.measureCount();
            for (int i = group.firstMeasureIndex(); i < end; i++) {
                var a = primary.measures().get(i);
                var b = candidate.measures().get(i);
                if (Math.abs(a.left() - b.left()) > RADIUS || Math.abs(a.right() - b.right()) > RADIUS
                        || Math.abs(a.top() - b.top()) > RADIUS || Math.abs(a.bottom() - b.bottom()) > RADIUS)
                    return false;
            }
        }
        return true;
    }

    static boolean strongerAcrossFrames(Evidence original, Evidence alternate, ScorePageInterpretation candidate) {
        return strongerAcrossFrames(original, alternate, candidate, null);
    }

    static boolean strongerAcrossFrames(Evidence original, Evidence alternate, ScorePageInterpretation candidate,
            Observation observation) {
        if (original.hasMultiRest() || !candidate.multiRestGroups().isEmpty())
            return Observation.reject(observation, "multiRest");
        if (candidate.measures().isEmpty() || candidate.notes().size() < 12)
            return Observation.reject(observation, "sparseCandidate");
        return stronger(original, alternate, candidate.measures()) || Observation.reject(observation, "boundaryEvidence");
    }

    static boolean stronger(Evidence original, Evidence alternate, List<MeasureRegion> candidate) {
        int removedUnsupported = original.unsupported() - alternate.unsupported();
        int removedEmpty = original.empty() - alternate.empty();
        int recovered = original.omitted() - alternate.omitted();
        int addedSupported = alternate.supported() - original.supported();
        if (!original.needsDetail() || removedUnsupported < 0 || removedEmpty < 0 || recovered < 0
                || addedSupported < 0) return false;
        boolean independentGain = removedUnsupported + removedEmpty >= 2;
        if (recovered == 0) return independentGain;
        if (!independentGain && addedSupported < recovered) return false;
        // Losing a rule on a weaker raster is not recovery. A proved stem can
        // explain the old mark but cannot by itself earn a structural win.
        return explainedRules(candidate, original.omittedRules(),
                independentGain ? alternate.ownedShafts() : List.of()) >= recovered;
    }

    private static int explainedRules(List<MeasureRegion> bars, List<Head> omitted, List<Head> ownedShafts) {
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
        for (var shaft : ownedShafts) {
            for (int j = 0; j < omitted.size(); j++) {
                if (!matched[j] && shaft.compatible(omitted.get(j))) {
                    matched[j] = true;
                    recovered++;
                    break;
                }
            }
        }
        return recovered;
    }

    // A retry may renumber systems. Use local row ownership only within one
    // read, and establish correspondence across reads with neighboring heads.
    record Lane(int row, int staff, int count) {}

    static int[] rows(List<?> bars) {
        int[] rows = new int[bars.size()];
        MeasureRegion previous = null;
        int row = 0;
        for (int i = 0; i < rows.length; i++) {
            if (!(bars.get(i) instanceof MeasureRegion bar)) return new int[0];
            if (previous != null && (bar.left() < previous.left() || bar.top() >= previous.bottom())) row++;
            rows[i] = row;
            previous = bar;
        }
        return rows;
    }

    static Head located(double x, double y, int[] rows, int measure, int staff, int count) {
        Lane lane = measure >= 0 && measure < rows.length && staff >= 0 && staff < count
                && x >= 0 && x <= 1 && y >= 0 && y <= 1 ? new Lane(rows[measure], staff, count) : null;
        return new Head(x, y, null, lane);
    }

    record Head(double x, double y, ScoreNoteEvent witness, Lane lane) {
        Head(double x, double y, ScoreNoteEvent witness) { this(x, y, witness, null); }
        Head(double x, double y) { this(x, y, null); }

        boolean compatible(Head other) {
            double dx = x - other.x, dy = y - other.y;
            if (!(dx * dx + dy * dy < RADIUS * RADIUS)) return false;
            var a = witness;
            var b = other.witness;
            if (a == null || b == null) return a == b;
            return a.kind() == b.kind() && a.staffCount() == b.staffCount() && a.staffIndex() == b.staffIndex()
                    && a.clefBottomDiatonic() == b.clefBottomDiatonic() && a.staffStep() == b.staffStep()
                    && a.writtenAccidental() == b.writtenAccidental() && a.octaveShift() == b.octaveShift();
        }
    }

    private static final double RADIUS = .008;

    private static List<Head> heads(ScorePageInterpretation score) {
        int[] owners = rows(score.measures());
        return score.notes().stream().filter(note -> note.kind() == ScoreNoteEvent.Kind.PITCHED)
                .map(note -> located(sourceX(score.measures(), note), note.pageY(), owners,
                        note.measureIndex(), note.staffIndex(), note.staffCount())).toList();
    }

    static boolean comparable(List<Head> first, List<Head> second) {
        return comparable(first, second, null);
    }

    static boolean comparable(List<Head> first, List<Head> second, Observation observation) {
        int smaller = Math.min(first.size(), second.size());
        int larger = Math.max(first.size(), second.size());
        int required = (larger * 9 + 9) / 10;
        if (observation != null) observation.required = required;
        if (smaller < 12 || smaller * 10 < larger * 9) return Observation.reject(observation, "headCount");
        return matches(first, second, required, true, observation);
    }

    // Guard against a whole run disappearing within the global ten-percent
    // tolerance. A wholly unmatched staff could be spurious. Require three
    // surviving columns on one corresponding lane next to four missing ones.
    private static boolean losesRun(List<Head> primary, Head[] candidates, boolean sorted) {
        var lanes = new java.util.HashMap<Lane, java.util.ArrayList<Head>>();
        for (var head : primary)
            if (head.lane != null) lanes.computeIfAbsent(head.lane, k -> new java.util.ArrayList<>()).add(head);
        record Pair(int sourceRow, int targetRow) {}
        var transfers = new java.util.HashMap<Pair, java.util.ArrayList<Head>>();
        var extensions = new java.util.HashMap<Pair, java.util.ArrayList<Head>>();
        for (var row : lanes.values()) {
            boolean paired = row.get(0).lane.count == 2;
            if (row.size() < (paired ? 2 : 7)) continue;
            row.sort(java.util.Comparator.comparingDouble(Head::x));
            var support = new Lane[row.size()];
            int missing = 0, lo = 0;
            double first = Double.POSITIVE_INFINITY, last = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < row.size(); i++) {
                var head = row.get(i);
                // Both sequences are x-ordered on dense pages.
                if (sorted) {
                    double left = head.x - NEIGHBOR_RADIUS;
                    while (lo < candidates.length && candidates[lo].x < left) lo++;
                }
                var match = neighbor(head, candidates, sorted, lo);
                if (match != null && match != UNCERTAIN && match.staff != head.lane.staff) {
                    if (head.x < first) first = head.x;
                    last = head.x;
                    if (paired) transfers.computeIfAbsent(new Pair(head.lane.row, match.row),
                            k -> new java.util.ArrayList<>()).add(head);
                } else support[i] = match;
                if (support[i] == null) missing++;
            }
            if (missing >= 4 && row.size() - missing >= 3
                    && (brokenRun(row, support, 1) || brokenRun(row, support, -1))) return true;
            // Check split chords only near an already established transfer.
            // Keep the original inversion and continuity proofs independent.
            if (!paired || first > last) continue;
            lo = 0;
            int before = missing;
            for (int i = 0; i < row.size(); i++) {
                if (support[i] == null || row.get(i).x < first - 10 * RADIUS) continue;
                if (row.get(i).x > last + 10 * RADIUS) break;
                var head = row.get(i);
                if (sorted) {
                    double left = head.x - NEIGHBOR_RADIUS;
                    while (lo < candidates.length && candidates[lo].x < left) lo++;
                }
                var owner = splitChord(row, i, candidates, sorted, lo);
                if (owner == null) continue;
                var key = new Pair(head.lane.row, owner.row);
                if (!transfers.containsKey(key)) continue;
                extensions.computeIfAbsent(key, k -> new java.util.ArrayList<>()).add(head);
                support[i] = null;
                missing++;
            }
            if (missing > before && missing >= 4 && row.size() - missing >= 3
                    && (brokenRun(row, support, 1) || brokenRun(row, support, -1))) return true;
        }
        for (var moves : transfers.values()) if (repeatedInversion(moves)) return true;
        for (var entry : extensions.entrySet()) {
            var moves = entry.getValue();
            moves.addAll(transfers.get(entry.getKey()));
            if (repeatedInversion(moves)) return true;
        }
        return false;
    }

    // Opposite transfers in two disjoint columns reverse a proved upper/lower
    // order. One contested chord or a different system cannot establish this.
    private static boolean repeatedInversion(java.util.ArrayList<Head> moves) {
        if (moves.size() < 4) return false;
        moves.sort(java.util.Comparator.comparingDouble(Head::x));
        double first = Double.NaN;
        for (int i = 0; i < moves.size(); i++) {
            var a = moves.get(i);
            for (int j = i + 1; j < moves.size(); j++) {
                var b = moves.get(j);
                if (b.x - a.x >= RADIUS) break;
                if ((b.y - a.y) * (b.lane.staff - a.lane.staff) <= 3 * RADIUS) continue;
                if (Double.isNaN(first)) first = a.x;
                if (a.x - first > 2 * RADIUS) return true;
                break;
            }
        }
        // Accompaniment and melody can alternate instead of attacking
        // together. Require two disjoint columns of horizontal overlap,
        // consistent vertical order and no break in the local phrase.
        double upperLeft = 1, lowerLeft = 1, upperRight = 0, lowerRight = 0;
        double upperBottom = 0, lowerTop = 1;
        for (var head : moves) {
            if (head.x - Math.max(upperRight, lowerRight) > 10 * RADIUS) {
                upperLeft = lowerLeft = lowerTop = 1;
                upperRight = lowerRight = upperBottom = 0;
            }
            if (head.lane.staff == 0) {
                upperLeft = Math.min(upperLeft, head.x);
                upperRight = head.x;
                upperBottom = Math.max(upperBottom, head.y);
            } else {
                lowerLeft = Math.min(lowerLeft, head.x);
                lowerRight = head.x;
                lowerTop = Math.min(lowerTop, head.y);
            }
            if (lowerTop - upperBottom > 3 * RADIUS
                    && Math.min(upperRight, lowerRight) - Math.max(upperLeft, lowerLeft) > 2 * RADIUS)
                return true;
        }
        return false;
    }

    private static int lowerBound(Head[] candidates, double x) {
        int lo = 0, hi = candidates.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (candidates[mid].x < x) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    private static final Lane UNCERTAIN = new Lane(-1, -1, 0);

    private static final double NEIGHBOR_RADIUS = RADIUS * 1.5;

    // A tone from a chord can appear to support its displaced neighbor. Accept
    // the transfer only if the retained tone has a separate registered center.
    private static Lane splitChord(List<Head> row, int index, Head[] candidates, boolean sorted, int lo) {
        var head = row.get(index);
        double radius = RADIUS / 4;
        Head transfer = null;
        int targetRow = -1;
        Head mate = null;
        for (int i = lo; i < candidates.length; i++) {
            var other = candidates[i];
            double dx = other.x - head.x, dy = other.y - head.y;
            if (sorted && dx > NEIGHBOR_RADIUS) break;
            double d = dx * dx + dy * dy;
            if (!(d < NEIGHBOR_RADIUS * NEIGHBOR_RADIUS)) continue;
            if (other.lane == null || other.lane.count != 2) return null;
            if (targetRow >= 0 && other.lane.row != targetRow) return null;
            targetRow = other.lane.row;
            if (head.lane.staff == other.lane.staff) {
                if (d <= 4 * radius * radius || mate != null) return null;
                mate = other;
            } else if (d < radius * radius) {
                if (transfer != null) return null;
                transfer = other;
            }
        }
        if (transfer == null || mate == null) return null;
        return registeredOwner(row, index, transfer, radius) == head
                && registeredOwner(row, index, mate, radius) != null ? transfer.lane : null;
    }

    private static Head registeredOwner(List<Head> row, int index, Head candidate, double radius) {
        int start = index;
        while (start > 0 && row.get(start - 1).x >= candidate.x - radius) start--;
        Head owner = null;
        for (int i = start; i < row.size(); i++) {
            var source = row.get(i);
            double dx = source.x - candidate.x, dy = source.y - candidate.y;
            if (dx > radius) break;
            if (dx * dx + dy * dy >= radius * radius) continue;
            if (owner != null) return null;
            owner = source;
        }
        return owner;
    }

    // A changed roster, competing systems or a marginal distance leave ownership unclear.
    private static Lane neighbor(Head head, Head[] candidates, boolean sorted, int lo) {
        double limit = NEIGHBOR_RADIUS;
        Lane found = null;
        boolean direct = false;
        for (int i = lo; i < candidates.length; i++) {
            var candidate = candidates[i];
            double dx = candidate.x - head.x, dy = candidate.y - head.y;
            if (sorted && dx > limit) break;
            double d = dx * dx + dy * dy;
            if (!(d < limit * limit)) continue;
            var other = candidate.lane;
            boolean close = d < RADIUS * RADIUS;
            if (other != null && head.lane.count == other.count) {
                if (head.lane.staff == other.staff) {
                    if (close) return other;
                } else if (close || head.lane.count == 2) {
                    // A second tone on the same displaced chord is not a
                    // competing owner. A marginal hit alone proves nothing.
                    direct |= close;
                    found = found == null || found.equals(other) ? other : UNCERTAIN;
                    continue;
                }
            }
            found = UNCERTAIN;
        }
        return found == null || direct ? found : UNCERTAIN;
    }

    private static boolean brokenRun(List<Head> row, Lane[] support, int direction) {
        int anchors = 0, missing = 0;
        double column = 0;
        Lane owner = null;
        Head last = null;
        for (int i = direction > 0 ? 0 : row.size() - 1; i >= 0 && i < row.size(); i += direction) {
            Head head = row.get(i);
            Lane lane = support[i];
            if (last != null && (Math.abs(head.x - last.x) > 10 * RADIUS
                    || Math.abs(head.y - last.y) > 3 * RADIUS)) anchors = missing = 0;
            last = head;
            if (lane == UNCERTAIN) {
                anchors = missing = 0;
            } else if (lane != null) {
                if (missing != 0 || !lane.equals(owner)) anchors = 0;
                owner = lane;
                missing = 0;
                // Disjoint match windows prevent one candidate from proving two anchors.
                if (anchors == 0 || Math.abs(head.x - column) > 2 * RADIUS) {
                    anchors++;
                    column = head.x;
                }
            } else if (anchors < 3) {
                anchors = 0;
            } else if (missing == 0 || Math.abs(head.x - column) > RADIUS) {
                column = head.x;
                if (++missing >= 4) return true;
            }
        }
        return false;
    }

    // A source head may have two plausible partners while its neighbor has
    // only one. Follow alternating assignments until a free partner is found.
    // The search is iterative so a dense run cannot exhaust the call stack.
    static boolean matches(List<Head> from, List<Head> target, int required) {
        return matches(from, target, required, false, null);
    }

    private static boolean matches(List<Head> from, List<Head> target, int required, boolean checkRows,
            Observation observation) {
        if (required == 0) return true;
        if (required > Math.min(from.size(), target.size())) return false;
        var candidates = target.toArray(new Head[0]);
        boolean sorted = candidates.length > 96;
        if (sorted) java.util.Arrays.sort(candidates, java.util.Comparator.comparingDouble(Head::x));
        int[] owner = new int[candidates.length], seen = new int[candidates.length];
        int[] queue = new int[from.size()], parent = new int[from.size()], edge = new int[from.size()];
        java.util.Arrays.fill(owner, -1);
        int count = 0;
        for (int root = 0; root < from.size(); root++) {
            if (count + from.size() - root < required) break;
            int tail = 1;
            queue[0] = root;
            search: for (int k = 0; k < tail; k++) {
                int row = queue[k];
                var head = from.get(row);
                if (!Double.isFinite(head.x) || !Double.isFinite(head.y)) continue;
                int lo = sorted ? lowerBound(candidates, head.x - RADIUS) : 0;
                for (int i = lo; i < candidates.length && (!sorted || candidates[i].x <= head.x + RADIUS); i++) {
                    if (seen[i] == root + 1 || !head.compatible(candidates[i])) continue;
                    seen[i] = root + 1;
                    int next = owner[i];
                    if (next >= 0) {
                        parent[next] = row;
                        edge[next] = i;
                        queue[tail++] = next;
                        continue;
                    }
                    owner[i] = row;
                    while (row != root) {
                        owner[edge[row]] = parent[row];
                        row = parent[row];
                    }
                    if (++count >= required) {
                        if (observation != null) observation.matched = count;
                        if (checkRows && losesRun(from, candidates, sorted))
                            return Observation.reject(observation, "lostRowRun");
                        return true;
                    }
                    break search;
                }
            }
        }
        if (observation != null) observation.matched = count;
        return Observation.reject(observation, "headOverlap");
    }

    private static float sourceX(List<MeasureRegion> bars, ScoreNoteEvent note) {
        int index = note.measureIndex();
        if (index < 0 || index >= bars.size()) return Float.NaN;
        var bar = bars.get(index);
        return bar.left() + note.positionInMeasure() * (bar.right() - bar.left());
    }
}
