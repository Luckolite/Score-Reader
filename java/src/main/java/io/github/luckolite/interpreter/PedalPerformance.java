// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Finite pedal release gates. Callers apply these only to a piano voice, after note/tie realization. */
public final class PedalPerformance {
    public static final String POLICY = "piano-pedal-preview-v1";

    private PedalPerformance() {}

    public record Span(
            String sourceId, double startBeat, double endBeat, int staffIndex, int staffCount,
            int pianoUpperStaff) {
        public Span(String sourceId, double startBeat, double endBeat, int staffIndex, int staffCount) {
            this(sourceId, startBeat, endBeat, staffIndex, staffCount, -1);
        }

        public Span {
            if (sourceId == null
                    || sourceId.isBlank()
                    || !Double.isFinite(startBeat)
                    || startBeat < 0
                    || !Double.isFinite(endBeat)
                    || endBeat <= startBeat
                    || staffIndex < 0
                    || staffCount <= staffIndex
                    || pianoUpperStaff < -1
                    || pianoUpperStaff >= 0 && (pianoUpperStaff >= staffCount - 1
                            || staffIndex < pianoUpperStaff || staffIndex > pianoUpperStaff + 1))
                throw new IllegalArgumentException("Invalid finite pedal span");
        }
    }

    public record Control(
            double beat, int value, int staffIndex, int staffCount, String sourceId) {}

    public record Result(List<Span> spans, List<String> diagnostics) {
        public Result {
            spans = List.copyOf(spans);
            diagnostics = List.copyOf(diagnostics);
        }
    }

    /**
     * Pedal anchors can only be resolved on the assembled clock. Keep the page cuts
     * in pedal order so a release printed at the very end of a page stays on its side.
     * Non-pedal expressions may be added or removed by navigation recovery.
     */
    public static List<ScoreExpressiveEvent> withinSections(
            List<ScoreExpressiveEvent> resolved, int pageCount,
            java.util.function.IntFunction<List<ScoreExpressiveEvent>> source,
            java.util.function.IntPredicate adjacent) {
        if (pageCount < 2 || resolved.stream().noneMatch(PedalPerformance::pedal)) return resolved;
        int lastCut = pageCount - 1;
        while (lastCut > 0 && adjacent.test(lastCut)) lastCut--;
        if (lastCut == 0) return resolved;
        int begin = 0, cursor = 0;
        List<ScoreExpressiveEvent> result = null;
        for (int p = 0; p < lastCut; p++) {
            for (var event : source.apply(p)) {
                if (!pedal(event)) continue;
                while (cursor < resolved.size() && !pedal(resolved.get(cursor))) cursor++;
                if (cursor >= resolved.size() || event.kind() != resolved.get(cursor).kind())
                    return resolved.stream().filter(e -> !pedal(e)).toList(); // no trustworthy source alignment
                cursor++;
            }
            if (adjacent.test(p + 1)) continue;
            var releases = new HashMap<Integer, ScoreAnchor>();
            for (int i = begin; i < cursor; i++) {
                var e = resolved.get(i);
                if (e.kind() == ScoreExpressiveEvent.Kind.PEDAL_UP && e.scope() == ScoreExpressiveEvent.Scope.PART && e.start().isPresent())
                    releases.merge(e.staffCount(), e.start().orElseThrow(), (a, b) -> a.compareTo(b) > 0 ? a : b);
            }
            for (int i = begin; i < cursor; i++) {
                var e = resolved.get(i);
                if (e.kind() != ScoreExpressiveEvent.Kind.PEDAL_DOWN
                        || e.scope() != ScoreExpressiveEvent.Scope.PART) continue;
                var release = releases.get(e.staffCount());
                if (release != null && e.start().isPresent() && release.compareTo(e.start().orElseThrow()) > 0) continue;
                if (result == null) result = new ArrayList<>(resolved);
                result.set(i, new ScoreExpressiveEvent(e.eventId(), e.kind(), e.start(), e.end(),
                        ScoreExpressiveEvent.Scope.UNRESOLVED, e.staffIndex(), e.staffCount(),
                        e.targetEventId(), e.strength(), e.qualifierText(), e.evidence()));
            }
            begin = cursor;
        }
        return result == null ? resolved : List.copyOf(result);
    }

    public static boolean pedal(ScoreExpressiveEvent event) {
        return event.kind() == ScoreExpressiveEvent.Kind.PEDAL_DOWN
                || event.kind() == ScoreExpressiveEvent.Kind.PEDAL_UP;
    }

    /** Only a complete, resolved pair realizes sound; contradictory pedal records stay diagnostic. */
    public static Result resolve(
            List<ScoreExpressiveEvent> events, ScoreMeterMap meter, int measures) {
        return resolve(events, meter, measures, null);
    }

    /** Supply physical counts only after proving a continuing lower piano pair.
     * A count alone cannot distinguish two independent parts from a piano. */
    public static Result resolve(List<ScoreExpressiveEvent> events, ScoreMeterMap meter,
            int measures, int[] pianoRoster) {
        Objects.requireNonNull(events);
        Objects.requireNonNull(meter);
        if (measures < 0) throw new IllegalArgumentException("Negative score extent");
        boolean piano = pianoRoster != null;
        if (piano && pianoRoster.length != measures) throw new IllegalArgumentException("Invalid piano roster");
        var valid = new ArrayList<ScoreExpressiveEvent>();
        var diagnostics = new ArrayList<String>();
        var unique = new HashSet<List<Object>>();
        for (var event : events) {
            if (event.kind() != ScoreExpressiveEvent.Kind.PEDAL_DOWN
                    && event.kind() != ScoreExpressiveEvent.Kind.PEDAL_UP) continue;
            try {
                if (event.scope() != ScoreExpressiveEvent.Scope.PART || event.start().isEmpty())
                    throw new IllegalArgumentException("Unresolved piano part ownership");
                var start = event.start().get().canonical(meter, measures);
                event.end().ifPresent(end -> end.canonical(meter, measures));
                if (event.kind() == ScoreExpressiveEvent.Kind.PEDAL_DOWN
                        && start.measureIndex() == measures)
                    throw new IllegalArgumentException("Pedal down at score end");
                if (piano && !ownsPianoPedal(event, start, pianoRoster)) {
                    // Never pair a down and an up across a contradictory resolved mark.
                    return new Result(List.of(), List.of(event.eventId() + ": conflicting piano ownership"));
                }
                if (unique.add(List.of(event.kind(), start, event.end(), piano ? 3 : event.staffCount())))
                    valid.add(event);
            } catch (IllegalArgumentException invalid) {
                diagnostics.add(event.eventId() + ": " + invalid.getMessage());
            }
        }
        valid.sort(
                Comparator.comparing((ScoreExpressiveEvent e) -> e.start().orElseThrow())
                        .thenComparingInt(
                                e -> e.kind() == ScoreExpressiveEvent.Kind.PEDAL_UP ? 0 : 1));
        var held = new HashMap<Integer, ScoreExpressiveEvent>();
        var conflicts = new HashSet<Integer>();
        var spans = new ArrayList<Span>();
        for (var event : valid) {
            int part = piano ? 3 : event.staffCount();
            if (event.kind() == ScoreExpressiveEvent.Kind.PEDAL_DOWN) {
                if (conflicts.contains(part)) continue;
                var old = held.get(part);
                if (old != null
                        && old.start()
                                .orElseThrow()
                                .canonical(meter, measures)
                                .equals(event.start().orElseThrow().canonical(meter, measures))
                        && (old.end().isEmpty() || event.end().isEmpty())) {
                    // A literal cue can corroborate a bracket at the same written onset.
                    // Keep its finite endpoint, but still require a separate release event.
                    if (old.end().isEmpty() && event.end().isPresent()) held.put(part, event);
                    continue;
                }
                held.put(part, event);
                if (old != null) {
                    held.remove(part);
                    conflicts.add(part);
                    diagnostics.add(old.eventId() + ": repeated pedal down without release");
                }
                continue;
            }
            if (conflicts.remove(part)) continue;
            var down = held.remove(part);
            if (down == null) {
                diagnostics.add(event.eventId() + ": pedal release without down");
                continue;
            }
            var from = down.start().orElseThrow().canonical(meter, measures);
            var to = event.start().orElseThrow().canonical(meter, measures);
            if (from.compareTo(to) >= 0
                    || down.end().isPresent()
                            && !down.end().get().canonical(meter, measures).equals(to)) {
                diagnostics.add(down.eventId() + ": contradictory pedal release");
                continue;
            }
            spans.add(
                    new Span(
                            down.eventId(),
                            from.absoluteBeat(meter),
                            to.absoluteBeat(meter),
                            down.staffIndex() + part - down.staffCount(),
                            part, piano ? 1 : -1));
        }
        for (var down : held.values()) diagnostics.add(down.eventId() + ": missing pedal release");
        spans.sort(Comparator.comparingDouble(Span::startBeat).thenComparingInt(Span::staffCount));
        return new Result(spans, diagnostics);
    }

    private static boolean ownsPianoPedal(ScoreExpressiveEvent event, ScoreAnchor start, int[] roster) {
        int count = event.staffCount(), staff = event.staffIndex();
        if ((count != 2 && count != 3) || staff < count - 2
                || event.evidence().stream().anyMatch(e -> e.staffCount() != count || e.staffIndex() != staff))
            return false;
        int m = start.measureIndex();
        if (m < roster.length && roster[m] == count) return true;
        // A terminal release belongs to the measure ending at this boundary.
        return event.kind() == ScoreExpressiveEvent.Kind.PEDAL_UP && start.quarterBeatOffset() == 0
                && m > 0 && roster[m - 1] == count;
    }

    /** A part caption over a piano pair leaves the immediately lower staff unnamed.
     * Require a complete, stable roster of independent instruments on all other staves. */
    public static List<Span> scopedSpans(
            List<Span> spans, List<ScoreExpressiveEvent> events, List<ScoreNoteEvent> notes) {
        if (spans.isEmpty() || spans.get(0).staffCount() < 3) return spans;
        int count = spans.get(0).staffCount();
        if (count > 16) return spans;
        var names = new HashMap<Integer, String>();
        for (var event : events) {
            if (!PrintedStaffLabels.owns(event)) continue;
            var ink = event.evidence().get(0);
            int staff = event.staffIndex();
            if (event.staffCount() != count || event.scope() != ScoreExpressiveEvent.Scope.PART
                    || ink.staffIndex() != staff || ink.staffCount() != count || event.start().isEmpty())
                return spans;
            String name = ink.printedText().trim().toLowerCase(Locale.ROOT);
            var anchor = event.start().get();
            if (anchor.measureIndex() == 0 && anchor.quarterBeatOffset() == 0) names.putIfAbsent(staff, name);
            if (!name.equals(names.get(staff))) return spans;
        }
        if (names.size() != count - 1) return spans;
        int upper = -1;
        for (var entry : names.entrySet()) {
            switch (entry.getValue()) {
                case "piano" -> {
                    if (upper != -1) return spans;
                    upper = entry.getKey();
                }
                case "violin", "viola", "violoncello", "cello", "double bass", "flute",
                        "piccolo", "clarinet", "oboe", "bassoon", "horn", "trumpet", "trombone", "tuba" -> {}
                default -> { return spans; }
            }
        }
        if (upper < 0 || upper >= count - 1 || names.containsKey(upper + 1)) return spans;
        int observed = 0;
        for (var note : notes) {
            if (note.staffCount() != count || note.staffIndex() < 0 || note.staffIndex() >= count) return spans;
            observed |= 1 << note.staffIndex();
        }
        if (observed != (1 << count) - 1) return spans;
        for (var event : events)
            if (pedal(event) && (event.staffCount() != count || event.staffIndex() < upper
                    || event.staffIndex() > upper + 1)) return spans;
        var result = new ArrayList<Span>(spans.size());
        for (var span : spans) {
            if (span.staffCount() != count || span.staffIndex() < upper
                    || span.staffIndex() > upper + 1) return spans;
            result.add(new Span(span.sourceId(), span.startBeat(), span.endBeat(), span.staffIndex(),
                    span.staffCount(), upper));
        }
        return List.copyOf(result);
    }

    /** Navigation closes outgoing resonance and restores the target's printed pedal state. */
    public static List<Span> project(
            List<Span> source, ScoreNavigationPlan plan, ScoreMeterMap meter) {
        Objects.requireNonNull(source);
        Objects.requireNonNull(plan);
        Objects.requireNonNull(meter);
        plan.traversal().requirePerformanceQualified();
        var result = new ArrayList<Span>();
        var occurrences = plan.traversal().occurrences();
        double extent = meter.startBeat(plan.sourceMeasureCount());
        for (var span : source) {
            if (span.endBeat() > extent)
                throw new IllegalArgumentException("Pedal beyond source extent");
            Span previous = null;
            ScoreNavigationTraversal.Occurrence prior = null;
            for (var occurrence : occurrences) {
                double from = occurrence.start().absoluteBeat(meter),
                        to = occurrence.end().absoluteBeat(meter);
                double left = Math.max(from, span.startBeat()),
                        right = Math.min(to, span.endBeat());
                if (right <= left) {
                    previous = null;
                    prior = null;
                    continue;
                }
                double begin = occurrence.performanceStartBeat() + left - from;
                double end = occurrence.performanceStartBeat() + right - from;
                if (end > occurrence.performanceEndBeat() + .000001 || end <= begin)
                    throw new IllegalArgumentException("Invalid navigation pedal clock");
                if (previous != null
                        && prior.end().equals(occurrence.start())
                        && previous.endBeat() == begin
                        && prior.performanceEndBeat() == occurrence.performanceStartBeat()) {
                    var joined =
                            new Span(
                                    previous.sourceId(),
                                    previous.startBeat(),
                                    end,
                                    span.staffIndex(),
                                    span.staffCount(),
                                    span.pianoUpperStaff());
                    result.set(result.size() - 1, joined);
                    previous = joined;
                } else {
                    previous =
                            new Span(
                                    span.sourceId() + "@" + occurrence.occurrenceId(),
                                    begin,
                                    end,
                                    span.staffIndex(),
                                    span.staffCount(),
                                    span.pianoUpperStaff());
                    result.add(previous);
                }
                prior = occurrence;
            }
        }
        result.sort(Comparator.comparingDouble(Span::startBeat).thenComparingInt(Span::staffCount));
        return List.copyOf(result);
    }

    /** No onset/clock changes. A key held beyond pedal-up keeps its ordinary release. */
    public static double releaseBeat(double writtenEnd, int staffCount, List<Span> spans) {
        if (!Double.isFinite(writtenEnd) || writtenEnd < 0 || staffCount < 1)
            throw new IllegalArgumentException("Invalid piano release");
        double end = writtenEnd;
        for (var span : spans)
            if (span.staffCount() == staffCount
                    && writtenEnd > span.startBeat()
                    && writtenEnd < span.endBeat()) end = Math.max(end, span.endBeat());
        return end;
    }

    /** Preserve release/redepress at a shared beat; do not union touching spans. */
    public static List<Control> controls(List<Span> spans) {
        var result = new ArrayList<Control>();
        for (var span : spans) {
            result.add(
                    new Control(
                            span.startBeat(),
                            127,
                            span.staffIndex(),
                            span.staffCount(),
                            span.sourceId()));
            result.add(
                    new Control(
                            span.endBeat(),
                            0,
                            span.staffIndex(),
                            span.staffCount(),
                            span.sourceId()));
        }
        result.sort(Comparator.comparingDouble(Control::beat).thenComparingInt(Control::value));
        return List.copyOf(result);
    }
}
