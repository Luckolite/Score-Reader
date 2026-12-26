// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

/** Pure logical-measure mapping for PDFs that contain continuation or alternate-arrangement pages. */
public final class ScorePageTimeline {
    public record PageRange(int firstPage, int pageAfterLast) {}

    private ScorePageTimeline() {}

    /** A confirmed pickup owns written number zero even with a stored first number of one.
     * Physical adjacency, ownership and compatible musical evidence are separate requirements. */
    static boolean writtenSuccessor(ScorePageInterpretation previous, ScorePageInterpretation next,
            boolean requireNumbers) {
        // Match restart(): bar one starts another arrangement, even after a pickup-only page.
        if (previous.measures().isEmpty() || next.measures().isEmpty()
                || next.openingPickup() || next.firstMeasureNumber() == 1)
            return false;
        if (next.firstMeasureNumber() == 0 || !previous.openingPickup() && previous.firstMeasureNumber() == 0)
            return !requireNumbers;
        long first = previous.openingPickup() ? 0 : previous.firstMeasureNumber();
        return first + previous.writtenMeasureCount() == next.firstMeasureNumber();
    }

    /** Compacted selection ordinals never overrule contradictory source identity. */
    static boolean compatiblePageOrigins(ScoreClockContextSource before, ScoreClockContextSource after) {
        if (before == null || after == null) return true;
        var a = before.origin();
        var b = after.origin();
        return (a.documentSha256().isEmpty() || b.documentSha256().isEmpty()
                        || a.documentSha256().equals(b.documentSha256()))
                && (a.physicalPageCount() == 0 || b.physicalPageCount() == 0
                        || a.physicalPageCount() == b.physicalPageCount())
                && (a.physicalPageIndex() < 0 || b.physicalPageIndex() < 0
                        || a.physicalPageIndex() + 1 == b.physicalPageIndex());
    }

    /** The index refers to the later page of an adjacent pair in the input list. */
    static java.util.function.IntPredicate physicalAdjacency(
            java.util.List<ScorePageInterpretation> pages, java.util.List<Integer> physicalPages) {
        if (physicalPages != null && physicalPages.size() != pages.size())
            throw new IllegalArgumentException("Physical page roster does not match the score");
        return current -> {
            var earlier = pages.get(current - 1).clockContextSource();
            var later = pages.get(current).clockContextSource();
            if (!compatiblePageOrigins(earlier, later)) return false;
            int from = physicalPages == null ? earlier.origin().physicalPageIndex() : physicalPages.get(current - 1);
            int to = physicalPages == null ? later.origin().physicalPageIndex() : physicalPages.get(current);
            // Legacy callers with no page identity retain their input list's adjacency.
            return from == -1 && to == -1 || from >= 0 && to == from + 1;
        };
    }


    /**
     * Opening information retained by the page decoder. A title-page-like layout alone is
     * insufficient to restart a score, especially when empty staves are hidden.
     */
    public record OpeningEvidence(int measures, int staffCount, float top,
                                  ScoreTempoChange tempo, ScoreMeterChange meter) {}

    public static OpeningEvidence openingEvidence(
            java.util.List<MeasureRegion> measures,
            java.util.List<ScoreNoteEvent> notes,
            java.util.List<ScoreTempoChange> tempos,
            java.util.List<ScoreMeterChange> meters) {
        if (measures == null || measures.isEmpty())
            return new OpeningEvidence(0, 0, 0f, null, null);
        int staffCount = 0;
        if (notes != null) {
            for (var note : notes) staffCount = Math.max(staffCount, note.staffCount());
        }
        ScoreTempoChange tempo = null;
        if (tempos != null) {
            for (var change : tempos) {
                if (change.measureIndex() == 0 && change.positionInMeasure() <= .5f) {
                    tempo = change;
                    break;
                }
            }
        }
        ScoreMeterChange meter = null;
        if (meters != null) {
            for (var change : meters) {
                if (change.measureIndex() == 0) {
                    meter = change;
                    break;
                }
            }
        }
        return new OpeningEvidence(measures.size(), staffCount, measures.get(0).top(), tempo, meter);
    }

    public static int[] arrangementStarts(java.util.List<ScorePageInterpretation> pages) {
        int[] starts = new int[pages.size()];
        OpeningEvidence[] evidence = new OpeningEvidence[pages.size()];
        for (int i = 0; i < pages.size(); i++) {
            var page = pages.get(i);
            starts[i] = page.firstMeasureNumber();
            evidence[i] = openingEvidence(page.measures(), page.notes(), page.tempoChanges(),
                    page.meterChanges());
        }
        return arrangementStarts(starts, evidence);
    }

    /**
     * Recover an unnumbered alternate arrangement only when the document already contains
     * numbered restarts and the new opening repeats that part's printed tempo and meter.
     */
    public static int[] arrangementStarts(int[] printedStarts, OpeningEvidence[] evidence) {
        int[] starts = printedStarts.clone();
        if (evidence.length != starts.length) return starts;
        boolean addedOpening = false;
        int firstNumberedOpening = -1;
        int previousNumberedOpening = -1;
        for (int page = 0; page < starts.length - 1; page++) {
            var current = evidence[page];
            if (current == null || current.measures() == 0) continue;
            if (printedStarts[page] == 1) {
                if (firstNumberedOpening < 0) firstNumberedOpening = page;
                else previousNumberedOpening = page;
                continue;
            }
            if (printedStarts[page] != 0 || previousNumberedOpening < 0 || page == 0
                    || printedStarts[page - 1] < 16) continue;
            var previous = evidence[page - 1];
            var following = evidence[page + 1];
            var opening = evidence[previousNumberedOpening];
            if (previous == null || following == null || opening == null
                    || previous.staffCount() <= 0 || current.staffCount() <= 0
                    || following.measures() <= 0
                    || current.staffCount() != following.staffCount()
                    || Math.abs(current.staffCount() - previous.staffCount()) < 2
                    || current.top() - previous.top() < .035f
                    || current.top() - following.top() < .035f
                    || !sameOpening(current, opening)) continue;
            starts[page] = 1;
            addedOpening = true;
        }
        if (addedOpening) {
            int[] counts = java.util.Arrays.stream(evidence)
                    .mapToInt(page -> page == null ? 0 : page.measures()).toArray();
            // A newly inserted opening must preserve previously inferred restarts.
            for (var range : arrangements(counts, printedStarts)) {
                if (range.firstPage() > 0 && starts[range.firstPage()] == 0)
                    starts[range.firstPage()] = 1;
            }
        }
        return starts;
    }

    private static boolean sameOpening(OpeningEvidence a, OpeningEvidence b) {
        if (a.tempo() == null || b.tempo() == null || a.meter() == null || b.meter() == null)
            return false;
        return a.meter().numerator() == b.meter().numerator()
                && a.meter().denominator() == b.meter().denominator()
                && Math.abs(a.tempo().bpm() - b.tempo().bpm()) <= .1
                && Math.abs(a.tempo().beatUnit() - b.tempo().beatUnit()) < .001;
    }

    /** Physical trailing pages can be excluded without changing the arrangement's final bar. */
    public static int lastEnabledPage(int[] counts, PageRange range) {
        if (counts == null || range == null) return -1;
        for (int page = Math.min(counts.length, range.pageAfterLast()) - 1;
                page >= Math.max(0, range.firstPage());
                page--) if (counts[page] > 0) return page;
        return -1;
    }

    public static java.util.List<PageRange> arrangements(int[] counts, int[] starts) {
        java.util.List<PageRange> result = new java.util.ArrayList<>();
        if (counts == null) return result;
        int first = 0;
        while (first < counts.length) {
            while (first < counts.length && counts[first] <= 0) first++;
            if (first == counts.length) break;
            int end = first + 1;
            while (end < counts.length) {
                int boundary = arrangementRestartBoundary(end, counts, starts);
                if (boundary > first) {
                    end = boundary;
                    break;
                }
                end++;
            }
            result.add(new PageRange(first, end));
            first = end;
        }
        return java.util.List.copyOf(result);
    }

    /** Explicit choice stays stable when the viewport moves; unavailable choices fall back. */
    public static PageRange selectedArrangement(int[] counts, int[] starts, int preferredPage) {
        var ranges = arrangements(counts, starts);
        for (var range : ranges)
            if (preferredPage >= range.firstPage() && preferredPage < range.pageAfterLast())
                return range;
        return ranges.isEmpty() ? new PageRange(0, 0) : ranges.get(0);
    }

    public static int[] offsets(int[] measureCounts, int[] firstMeasureNumbers) {
        if (measureCounts == null) return new int[0];
        int[] result = new int[measureCounts.length];
        int previousEnd = 0;
        for (int page = 0; page < measureCounts.length; page++) {
            int printed =
                    firstMeasureNumbers != null && page < firstMeasureNumbers.length
                            ? firstMeasureNumbers[page]
                            : 0;
            int proposed = printed > 0 ? printed - 1 : previousEnd;
            // A slightly overlapping printed number usually reflects a split/extra detected
            // bar on the preceding page, not the start of another arrangement.
            result[page] =
                    page > 0 && !restart(page, measureCounts, firstMeasureNumbers)
                            ? Math.max(previousEnd, proposed)
                            : proposed;
            previousEnd = result[page] + Math.max(0, measureCounts[page]);
        }
        return result;
    }

    public static int measureCount(int[] measureCounts, int[] firstMeasureNumbers) {
        return measureCount(
                measureCounts,
                firstMeasureNumbers,
                new PageRange(0, measureCounts == null ? 0 : measureCounts.length));
    }

    public static int measureCount(
            int[] measureCounts, int[] firstMeasureNumbers, PageRange range) {
        int[] offsets = offsets(measureCounts, firstMeasureNumbers);
        int firstPage =
                range == null ? 0 : Math.max(0, Math.min(offsets.length, range.firstPage()));
        int pageAfterLast =
                range == null
                        ? offsets.length
                        : Math.max(firstPage, Math.min(offsets.length, range.pageAfterLast()));
        int maximum = 0, played = 0;
        for (int page = firstPage; page < pageAfterLast; page++) {
            if (page > firstPage && restart(page, measureCounts, firstMeasureNumbers)) played = 0;
            played += Math.max(0, measureCounts[page]);
            maximum = Math.max(maximum, played);
        }
        return maximum;
    }

    public static int pageForMeasure(
            int logicalMeasure, int anchorPage, int[] measureCounts, int[] firstMeasureNumbers) {
        int[] offsets = offsets(measureCounts, firstMeasureNumbers);
        int best = -1, bestDistance = Integer.MAX_VALUE;
        for (int page = 0; page < offsets.length; page++) {
            int count = Math.max(0, measureCounts[page]);
            if (logicalMeasure < offsets[page] || logicalMeasure >= offsets[page] + count) continue;
            int distance = Math.abs(page - anchorPage);
            if (distance < bestDistance) {
                best = page;
                bestDistance = distance;
            }
        }
        return best;
    }

    public static int[] playbackOffsets(int[] counts, int[] starts, PageRange range) {
        int[] offsets = offsets(counts, starts);
        int origin = range.firstPage() < offsets.length ? offsets[range.firstPage()] : 0;
        for (int p = 0; p < offsets.length; p++) offsets[p] -= origin;
        // Printed numbers locate and separate arrangements. Only actual score measures
        // occupy playback time; a numbering typo or disabled page cannot invent silence.
        int played = 0;
        for (int p = range.firstPage(); p < Math.min(counts.length, range.pageAfterLast()); p++) {
            offsets[p] = played;
            played += Math.max(0, counts[p]);
        }
        return offsets;
    }

    public static int pageForMeasure(int measure, int[] counts, int[] starts, PageRange range) {
        int[] offsets = playbackOffsets(counts, starts, range);
        for (int p = range.firstPage(); p < range.pageAfterLast(); p++)
            if (measure >= offsets[p] && measure < offsets[p] + counts[p]) return p;
        return -1;
    }

    private static boolean restart(int page, int[] counts, int[] starts) {
        if (starts == null || page >= starts.length || starts[page] <= 0 || counts[page] <= 0)
            return false;
        int previous = page - 1;
        while (previous >= 0 && counts[previous] == 0) previous--;
        if (previous < 0) return false;
        int prior = previous < starts.length ? starts[previous] : 0;
        // Require a genuine backwards reset; a one-bar overlap at a page break is not one.
        return starts[page] == 1 || (prior > 0 && starts[page] < prior);
    }

    /** Keep the first enabled part. More piano notes later must not silently replace it. */
    public static PageRange primaryArrangement(
            int[] measureCounts, int[] firstMeasureNumbers, int[] noteCounts, int[] staffBreadths) {
        var ranges = arrangements(measureCounts, firstMeasureNumbers);
        return ranges.isEmpty() ? new PageRange(0, 0) : ranges.get(0);
    }

    /** A following printed number can place an unnumbered page at a part restart. */
    private static int arrangementRestartBoundary(int page, int[] counts, int[] starts) {
        if (restart(page, counts, starts)) return page;
        if (starts == null
                || page <= 1
                || page >= starts.length
                || page >= counts.length
                || starts[page] <= 1
                || counts[page - 1] <= 0
                || starts[page - 1] > 0) return -1;
        int boundary = page - 1;
        long expectedMeasures = starts[page] - 1L;
        long unnumberedMeasures = counts[boundary];
        long bestCount = unnumberedMeasures;
        int prior = boundary - 1;
        while (prior >= 0 && (counts[prior] <= 0 || starts[prior] <= 0)) {
            if (counts[prior] > 0) {
                unnumberedMeasures += counts[prior];
                if (Math.abs(unnumberedMeasures - expectedMeasures)
                        < Math.abs(bestCount - expectedMeasures)) {
                    boundary = prior;
                    bestCount = unnumberedMeasures;
                }
            }
            prior--;
        }
        if (prior < 0 || starts[page] >= starts[prior]) return -1;
        // Choose the unnumbered suffix whose measure count best fits the restart.
        // An unnumbered final page of the previous edition can precede that suffix.
        if (starts[page] > bestCount + 5
                || (unnumberedMeasures > counts[page - 1] && starts[page] < bestCount - 3)) return -1;
        return boundary;
    }
}
