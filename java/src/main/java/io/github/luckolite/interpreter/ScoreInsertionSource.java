// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.ScoreClockContextSource.*;

import java.util.ArrayList;

/** Reindexes observations and evidence without creating source authority for the recovered bars. */
final class ScoreInsertionSource {
    private ScoreInsertionSource() {}

    static boolean safe(ScoreClockContextSource source, ScoreMeasureInsertion.Span span) {
        return source.partWords().stream().noneMatch(p -> p.firstMeasure() >= 0
                        && span.crosses(p.firstMeasure(), p.measureAfterLast()))
                && source.numbers().stream().noneMatch(n -> n.system() >= span.system()
                        && (n.route() == NumberRoute.SINGLE_MEASURE_ONE_RETURN
                                || n.route() == NumberRoute.TRUSTED_ASSIGNED));
    }

    static ScoreClockContextSource move(ScoreClockContextSource source, ScoreMeasureInsertion.Span span) {
        var parts = source.partWords().stream().map(p ->
                new PartWord(p.ordinal(), span.systemIndex(p.system()), span.measure(p.firstMeasure()),
                        span.afterLast(p.measureAfterLast()), p.text(), p.textSha256(), p.canonicalPart(),
                        p.bounds(), p.role(), p.sampledMembers(), p.sampledSha256(), p.status())).toList();
        var numbers = source.numbers().stream().map(n ->
                new NumberRead(n.ordinal(), span.systemIndex(n.system()), n.text(), n.value(),
                        n.originCandidate(), n.bounds(), n.route(), n.status())).toList();
        var meters = source.meters().stream().map(m ->
                new MeterRead(m.ordinal(), span.measure(m.measure()), m.text(), m.numerator(), m.denominator(),
                        m.bounds(), m.firstLine(), m.gap(), m.votes(), m.sampledMembers(),
                        m.sampledSha256(), m.route(), m.originalProducerAccepted(), m.status())).toList();
        var values = source.printedValues().stream().map(v ->
                new PrintedValue(v.noteIndex(), span.measure(v.measure()), v.staff(), v.staffs(), v.kind(),
                        v.baseBeats(), v.dots(), v.beams(), v.route(), v.originalExit(), v.admissionFlags(),
                        v.selectedMembers(), v.parentMembers(), v.parentLeaves(), v.residualMembers(),
                        v.selectedSha256(), v.parentSha256(), v.model(), v.status())).toList();
        var ledgers = source.glyphLedgers().stream().map(g ->
                new GlyphLedger(span.measure(g.measure()), g.semanticLabel(), g.population(), g.coveredUnique(),
                        g.noteMembers(), g.nonRhythmicMembers(), g.restMembers(), g.unknownMembers(),
                        g.coverageSha256(), g.producerRoute(), g.status())).toList();
        var rests = source.restValues().stream().map(r ->
                new RestValue(r.restIndex(), span.measure(r.measure()), r.staff(), r.staffs(), r.kind(),
                        r.baseBeats(), r.dots(), r.membersSha256(), r.producerRoute(), r.status())).toList();
        var voices = source.voiceGroups().stream().map(g ->
                new VoiceGroup(span.measure(g.measure()), g.staff(), g.staffs(), g.voiceId(), g.ordinal(), g.kind(),
                        g.noteIndices(), g.restIndices(), g.membersSha256(), g.sourceRoute(), g.status())).toList();
        var synchronization = source.syncAnchors().stream().map(a ->
                new SyncAnchor(span.measure(a.measure()), a.firstVoice(), a.firstThroughOrdinal(), a.secondVoice(),
                        a.secondThroughOrdinal(), a.kind(), a.bounds(), a.membersSha256(), a.sourceRoute(),
                        a.status())).toList();
        var missing = new ArrayList<>(source.missing().stream().map(m ->
                new Missing(m.requirement(), span.measure(m.measure()))).toList());
        for (int bar = span.before(); bar < span.before() + span.count(); bar++) {
            missing.add(new Missing(Requirement.PRINTED_VALUES, bar));
            missing.add(new Missing(Requirement.RHYTHMIC_GLYPH_CLOSURE, bar));
            missing.add(new Missing(Requirement.VOICE_OWNERSHIP, bar));
        }
        return new ScoreClockContextSource(source.origin(), source.noteCount(), source.measureCount() + span.count(),
                source.restCount(), parts, numbers, meters, values, ledgers, rests, voices, synchronization, missing);
    }
}
