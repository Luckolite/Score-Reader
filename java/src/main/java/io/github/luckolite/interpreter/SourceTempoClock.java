// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Written tempo clocks supplied by the same proved source column as an inline caption. */
public final class SourceTempoClock {
    private SourceTempoClock() {}

    // BEGIN generated timing rules (scripts/generate_source_tempo_clock.py)
    private static double visualX(double left, double right, double fraction) {
        return (float) (left + (float) (fraction * (float) (right - left)));
    }

    private static double tolerance(double x) {
        return Math.ulp((float) x) * 4;
    }

    private static boolean sameColumn(double x, double other, double tolerance) {
        return Math.abs(x - other) <= tolerance;
    }

    private static boolean atAnchor(double anchor, double beats, double fraction) {
        return Double.isFinite(anchor) && Math.abs(anchor - (float) (beats * fraction)) <= 0.03125;
    }

    private static boolean ownerAgrees(Double previous, double onset, double beats) {
        return Double.isFinite(onset)
                && onset >= 0
                && onset < beats
                && (previous == null || previous == onset);
    }

    private static double project(double onset, double beats) {
        return (float) (onset / beats);
    }

    // END generated timing rules

    public static OptionalDouble onset(
            ScorePageInterpretation score,
            ScoreTempoChange tempo,
            Map<Integer, ScoreNoteTiming.WrittenPlacement> retained,
            float beats) {
        Objects.requireNonNull(score);
        Objects.requireNonNull(tempo);
        if (!score.tempoChanges().contains(tempo)) return OptionalDouble.empty();
        return resolve(
                score, tempo, ScorePlacementMap.validatedWritten(retained, score.notes()), beats);
    }

    private static OptionalDouble resolve(
            ScorePageInterpretation score,
            ScoreTempoChange tempo,
            Map<Integer, ScoreNoteTiming.WrittenPlacement> checked,
            float beats) {
        if (score.expressiveEvents().isEmpty()) return OptionalDouble.empty();
        int m = tempo.measureIndex();
        if (m < 0 || m >= score.measures().size() || !Float.isFinite(beats) || beats <= 0)
            return OptionalDouble.empty();
        var region = score.measures().get(m);
        double x = visualX(region.left(), region.right(), tempo.positionInMeasure());
        if (!Double.isFinite(x) || x < 0 || x > 1) return OptionalDouble.empty();
        double tolerance = tolerance(x);
        int matches = 0;
        for (var other : score.tempoChanges()) {
            if (other.measureIndex() != m) continue;
            double y = visualX(region.left(), region.right(), other.positionInMeasure());
            if (sameColumn(x, y, tolerance) && ++matches > 1) return OptionalDouble.empty();
        }
        // Complete retained clocks and anchored captions need no rhythm reconstruction.
        boolean reconstruct =
                checked.size() != score.notes().size()
                        || score.expressiveEvents().stream().anyMatch(e -> e.start().isEmpty());
        List<ScoreNoteEvent> local =
                reconstruct
                        ? score.notes().stream().filter(n -> n.measureIndex() == m).toList()
                        : List.of();
        Double result = null;
        try (var session = reconstruct ? ScoreNoteTiming.beginTimingSession(score) : null) {
            for (var event : score.expressiveEvents()) {
                if (event.kind() != ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                        || event.scope() != ScoreExpressiveEvent.Scope.SCORE
                                && event.scope() != ScoreExpressiveEvent.Scope.UNRESOLVED) continue;
                var column = ExpressionColumns.column(event).orElse(null);
                if (column == null || column.rest() || column.measure() != m) continue;
                var word = uniqueWord(event);
                if (word == null
                        || word.staffIndex() != event.staffIndex()
                        || word.staffCount() != event.staffCount()
                        || !sameColumn(x, word.visualX(), tolerance)
                        || word.printedText().isBlank()) continue;
                var owners = ExpressionColumns.targetIndicesForColumn(score, column);
                if (owners.isEmpty()) continue;
                // Preserve the existing inline-caption eligibility guard. It identifies
                // the same printed instruction; it never supplies the resulting clock.
                double anchor = Double.NaN;
                if (event.start().isPresent()) {
                    if (event.start().get().measureIndex() != m) continue;
                    anchor = event.start().get().quarterBeatOffset();
                } else {
                    for (int index : owners) {
                        var original =
                                ScoreNoteTiming.writtenPlacement(
                                                score.notes().get(index), local, beats)
                                        .orElse(null);
                        if (original == null
                                || original.grace()
                                || Double.isFinite(anchor) && anchor != original.onsetBeats()) {
                            anchor = Double.NaN;
                            break;
                        }
                        anchor = original.onsetBeats();
                    }
                }
                if (!atAnchor(anchor, beats, tempo.positionInMeasure())) continue;
                Double at = null;
                for (int index : owners) {
                    var note = score.notes().get(index);
                    if (note.measureIndex() != m
                            || note.staffIndex() != event.staffIndex()
                            || note.staffCount() != event.staffCount())
                        return OptionalDouble.empty();
                    var p = checked.get(index);
                    if (p == null)
                        p = ScoreNoteTiming.writtenPlacement(note, local, beats).orElse(null);
                    if (p == null || p.grace() || !ownerAgrees(at, p.onsetBeats(), beats))
                        return OptionalDouble.empty();
                    at = p.onsetBeats();
                }
                if (result != null) return OptionalDouble.empty();
                result = at;
            }
        }
        return result == null ? OptionalDouble.empty() : OptionalDouble.of(result);
    }

    private static ScoreExpressiveEvent.Evidence uniqueWord(ScoreExpressiveEvent event) {
        ScoreExpressiveEvent.Evidence word = null;
        for (var evidence : event.evidence()) {
            if (!evidence.sourceId().equals("printed-expression-word")) continue;
            if (word != null) return null;
            word = evidence;
        }
        return word;
    }

    /** Project source geometry once, at a source boundary; numeric timeline APIs stay rhythmic. */
    public static List<ScoreTempoChange> rhythmicChanges(
            ScorePageInterpretation score,
            Map<Integer, ScoreNoteTiming.WrittenPlacement> retained,
            ScoreMeterMap meter) {
        if (score.tempoChanges().isEmpty()) return List.of();
        var checked = ScorePlacementMap.validatedWritten(retained, score.notes());
        var result = new ArrayList<ScoreTempoChange>(score.tempoChanges().size());
        for (var tempo : score.tempoChanges()) {
            float beats = meter.beatsInMeasure(tempo.measureIndex());
            var onset = resolve(score, tempo, checked, beats);
            result.add(
                    onset.isEmpty()
                            ? tempo
                            : new ScoreTempoChange(
                                    tempo.measureIndex(),
                                    (float) project(onset.getAsDouble(), beats),
                                    tempo.bpm(),
                                    tempo.beatUnit()));
        }
        // The preceding bar end and the next downbeat can share one tick.
        // Preserve source order inside a bar but apply the earlier measure first.
        if (result.size() > 1) result.sort(Comparator.comparingInt(ScoreTempoChange::measureIndex));
        return List.copyOf(result);
    }

    /**
     * Keep printed restatements on the arrangement clock. A later mark may reset a ramp
     * or change the written pulse even when the quarter-note rate stays the same.
     */
    public static void appendPage(
            List<ScoreTempoChange> result, List<ScoreTempoChange> changes, int offset) {
        for (var change : changes) {
            var global =
                    new ScoreTempoChange(
                            Math.addExact(offset, change.measureIndex()),
                            change.positionInMeasure(),
                            change.bpm(),
                            change.beatUnit());
            if (result.isEmpty() || !global.equals(result.get(result.size() - 1)))
                result.add(global);
        }
    }

    /** Only arrangement boundaries may shorten a page's printed first/last bar clock. */
    public static ScoreMeterMap sourceMeter(
            ScorePageInterpretation score, float nominal, boolean firstPage, boolean lastPage) {
        var meter = new ScoreMeterMap(nominal, score.meterChanges());
        if (score.measures().isEmpty()) return meter;
        var boundaries = ScoreBoundaryClock.resolve(score, nominal);
        return meter.withBoundaryQuarterBeats(
                firstPage ? boundaries.openingQuarterBeats() : 0,
                lastPage ? boundaries.closingQuarterBeats() : 0,
                score.measures().size());
    }
}
