// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Inserts one independently proved printed system while retaining original source identities. */
final class ScoreMeasureInsertion {
    private ScoreMeasureInsertion() {}

    record Span(int before, int count, int system) {
        Span {
            if (before < 0 || count < 1 || system < 0)
                throw new IllegalArgumentException("Invalid system insertion");
        }

        int measure(int index) {
            return index < before ? index : Math.addExact(index, count);
        }

        int afterLast(int index) {
            return index <= before ? index : measure(index);
        }

        int systemIndex(int index) {
            return index < system ? index : index + 1;
        }

        boolean crosses(int first, int afterLast) {
            return first < before && afterLast > before;
        }

        ScoreAnchor anchor(ScoreAnchor anchor) {
            return new ScoreAnchor(measure(anchor.measureIndex()), anchor.quarterBeatOffset());
        }
    }

    static ScorePageInterpretation insert(ScorePageInterpretation source, int before, int system,
            List<MeasureRegion> insertedBars, List<ScoreNoteEvent> insertedNotes) {
        if (insertedBars.isEmpty() || insertedNotes.isEmpty() || before < 0
                || before > source.measures().size() || insertedBars.size() > 10_000 - source.measures().size())
            return source;
        var span = new Span(before, insertedBars.size(), system);
        if (!safePlacement(source, span, insertedBars, insertedNotes)) return source;

        var measures = new ArrayList<>(source.measures());
        measures.addAll(before, insertedBars);
        var notes = new ArrayList<ScoreNoteEvent>(source.notes().size() + insertedNotes.size());
        var owners = new ArrayList<Integer>(source.notes().size() + insertedNotes.size());
        boolean inserted = false;
        for (int i = 0; i < source.notes().size(); i++) {
            var note = source.notes().get(i);
            if (!inserted && note.measureIndex() >= before) {
                addNotes(insertedNotes, notes, owners);
                inserted = true;
            }
            notes.add(note.withMeasureIndex(span.measure(note.measureIndex())));
            owners.add(i);
        }
        if (!inserted) addNotes(insertedNotes, notes, owners);
        var keys = source.keyChanges().stream()
                .map(k -> new ScoreKeyChange(span.measure(k.measureIndex()), k.fifths())).toList();
        var tempos = source.tempoChanges().stream()
                .map(t -> new ScoreTempoChange(span.measure(t.measureIndex()), t.positionInMeasure(),
                        t.bpm(), t.beatUnit())).toList();
        var meters = source.meterChanges().stream()
                .map(m -> new ScoreMeterChange(span.measure(m.measureIndex()),
                        m.numerator(), m.denominator())).toList();
        var rests = source.rests().stream().map(r -> r.withMeasureIndex(span.measure(r.measureIndex()))).toList();
        var techniques = source.techniqueChanges().stream()
                .map(t -> t.withMeasureIndex(span.measure(t.measureIndex()))).toList();
        var dynamics = source.dynamicChanges().stream()
                .map(d -> new ScoreDynamicChange(span.measure(d.measureIndex()), d.positionInMeasure(),
                        d.staffIndex(), d.staffCount(), span.measure(d.endMeasureIndex()), d.endPosition(),
                        d.decibels(), d.direction(), d.sharedStaffs(), d.fixedTarget(), d.sharedTiming(),
                        d.sectionReset())).toList();
        var directions = source.playbackDirections().stream()
                .map(d -> d.measureBoundary() < before ? d : d.offset(span.count())).toList();
        var expressions = source.expressiveEvents().stream()
                .map(e -> moveExpression(e, source.dynamicChanges(), dynamics, span)).toList();
        var restGroups = source.multiRestGroups().stream()
                .map(g -> new ScoreMultiRestGroup(span.measure(g.firstMeasureIndex()), g.measureCount(),
                        g.staffIndex(), g.staffCount())).toList();

        var context = source.clockContextSource().afterNoteInsertions(owners);
        return new ScorePageInterpretation(List.copyOf(measures), List.copyOf(notes), source.firstMeasureNumber(),
                keys, tempos, meters, rests, techniques, dynamics, directions, expressions,
                source.slurSource().edited(owners), source.openingPickup(), source.tremoloSource().edited(owners),
                restGroups, source.beamSource().edited(owners), ScoreInsertionSource.move(context, span));
    }

    private static void addNotes(List<ScoreNoteEvent> inserted, List<ScoreNoteEvent> notes, List<Integer> owners) {
        for (var note : inserted) {
            notes.add(note);
            owners.add(-1);
        }
    }

    private static boolean safePlacement(ScorePageInterpretation source, Span span,
            List<MeasureRegion> bars, List<ScoreNoteEvent> notes) {
        int before = span.before();
        if (before == 0 && (source.firstMeasureNumber() > 0 || source.openingPickup())) return false;
        if (before > 0 && before < source.measures().size()
                && source.measures().get(before - 1).bottom() >= source.measures().get(before).top()) return false;
        float top = before == 0 ? -1 : source.measures().get(before - 1).bottom();
        float bottom = before == source.measures().size() ? 2 : source.measures().get(before).top();
        for (var bar : bars)
            if (bar.top() <= top || bar.bottom() >= bottom || bar.bottom() <= bar.top()) return false;
        if (notes.stream().anyMatch(n -> n.measureIndex() < before || n.measureIndex() >= before + span.count()))
            return false;

        // A previously joined range, tie or decision at the shared boundary needs its own source proof.
        if (source.multiRestGroups().stream().anyMatch(g ->
                span.crosses(g.firstMeasureIndex(), g.firstMeasureIndex() + g.measureCount()))) return false;
        if (source.notes().stream().anyMatch(n -> n.measureIndex() == before && n.tiedFromPrevious())) return false;
        if (source.playbackDirections().stream().anyMatch(d -> d.measureBoundary() == before
                || d.details().end().filter(e -> e.measureIndex() >= before && d.measureBoundary() < before).isPresent()))
            return false;
        if (source.expressiveEvents().stream().anyMatch(e -> e.start().isEmpty()
                || e.start().get().measureIndex() < before
                        && e.end().filter(end -> end.measureIndex() >= before).isPresent())) return false;
        return ScoreInsertionSource.safe(source.clockContextSource(), span);
    }

    private static ScoreExpressiveEvent moveExpression(ScoreExpressiveEvent original,
            List<ScoreDynamicChange> before, List<ScoreDynamicChange> after, Span span) {
        var shifted = original.start().filter(a -> a.measureIndex() >= span.before()).isPresent()
                ? original.offset(span.count()) : original;
        var target = ScoreDynamicContinuation.ownsCompound(original)
                ? ScoreDynamicContinuation.remapCompound(original, span::measure)
                : ScoreFermataDetector.remapTargetMeasures(original, span::measure)
                        .or(() -> ScoreRestFermataDetector.remapTargetMeasures(original, span::measure))
                        .or(() -> ArpeggioEvidence.remapTargetMeasures(original, span::measure))
                        .or(() -> ExpressionColumns.remapTargetMeasures(original, span::measure))
                        .or(() -> ScorePedalDetector.remapTargetMeasures(original, span::measure))
                        .or(() -> shifted.targetEventId());
        return new ScoreExpressiveEvent(ScoreDynamicContinuation.remapLexicalId(original, before, after),
                original.kind(), original.start().map(span::anchor), original.end().map(span::anchor),
                original.scope(), original.staffIndex(), original.staffCount(), target, original.strength(),
                shifted.qualifierText(), original.evidence());
    }
}
