// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** Binds printed chord names to the timed columns directly below them. */
final class PrintedChordSymbols {
    private static final String QUALIFIER = "printed-chord-symbol";
    private static final String WORD_SOURCE = "printed-expression-word";
    private static final Pattern TEXT = Pattern.compile(
            "^([A-G])([#b♯♭]?)(maj7|M7|m7|dim7|m7b5|sus2|sus4|add9|maj|min|dim|aug|sus|m|7|6|9|11|13)?"
                    + "(?:/([A-G])([#b♯♭]?))?$");
    private static final Map<String, String> KINDS = Map.ofEntries(
            Map.entry("", "major"), Map.entry("maj", "major"), Map.entry("m", "minor"),
            Map.entry("min", "minor"), Map.entry("dim", "diminished"), Map.entry("aug", "augmented"),
            Map.entry("7", "dominant"), Map.entry("maj7", "major-seventh"),
            Map.entry("M7", "major-seventh"), Map.entry("m7", "minor-seventh"),
            Map.entry("dim7", "diminished-seventh"), Map.entry("m7b5", "half-diminished"),
            Map.entry("sus", "suspended-fourth"), Map.entry("sus2", "suspended-second"),
            Map.entry("sus4", "suspended-fourth"), Map.entry("6", "major-sixth"),
            Map.entry("9", "dominant-ninth"), Map.entry("11", "dominant-11th"),
            Map.entry("13", "dominant-13th"), Map.entry("add9", "major"));

    record Name(String label, String root, int alteration, String quality, String kind,
            String bass, int bassAlteration) {}
    private record Match(Name name, ExpressionColumns.Column column, PlayingTechniqueDetector.Staff system, float x) {}

    private PrintedChordSymbols() {}

    static Optional<Name> read(ScoreExpressiveEvent event) {
        if (event.kind() != ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                || !QUALIFIER.equals(event.qualifierText()) || event.evidence().size() != 1)
            return Optional.empty();
        return Optional.ofNullable(parse(event.evidence().get(0).printedText()));
    }

    static List<ScoreExpressiveEvent> capture(ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Word> words, List<PlayingTechniqueDetector.Staff> staffs,
            int width, int height) {
        var candidates = new ArrayList<Match>();
        var systems = new HashMap<PlayingTechniqueDetector.Staff, HashSet<String>>();
        for (var word : words) {
            Name name = parse(word.text());
            if (name == null) continue;
            for (var top : staffs) {
                if (top.index() != 0 || top.count() > 2) continue;
                float gap = top.gap();
                float distance = top.top() - word.bottom() * height;
                float size = (word.bottom() - word.top()) * height;
                if (distance < gap * .25f || distance > gap * 4.5f
                        || size < gap * .7f || size > gap * 3.7f) continue;
                var target = timedColumn(score, top, word.left(), width, height);
                if (target == null) continue;
                if (target.rest() && word.right() > word.left()) {
                    float center = (word.left() + word.right()) * .5f;
                    var body = timedColumn(score, top, center, width, height);
                    if (body != null && !body.rest() && body.measure() == target.measure()) {
                        var bar = score.measures().get(body.measure());
                        float noteX = bar.left() + (bar.right() - bar.left()) * body.position();
                        float restX = bar.left() + (bar.right() - bar.left()) * target.position();
                        // A chord name can overhang a preceding rest while its body covers the attack.
                        if ((noteX - restX) * width >= gap * .75f && noteX <= word.right()
                                && Math.abs(noteX - center) * width <= gap * .6f) target = body;
                    }
                }
                candidates.add(new Match(name, target, top, word.left()));
                systems.computeIfAbsent(top, unused -> new HashSet<>()).add(targetKey(target));
            }
        }
        var seen = new HashSet<String>();
        var result = new ArrayList<ScoreExpressiveEvent>();
        for (var chord : candidates) {
            // An isolated bare letter can also be a rehearsal mark.
            if (chord.name().quality().isEmpty() && chord.name().bass() == null
                    && systems.get(chord.system()).size() < 2) continue;
            var column = chord.column();
            String key = targetKey(column);
            if (!seen.add(key)) continue;
            result.add(new ScoreExpressiveEvent(QUALIFIER + ":" + key,
                    ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION, Optional.empty(), Optional.empty(),
                    ScoreExpressiveEvent.Scope.UNRESOLVED, column.staff(), column.count(),
                    Optional.of(key), ScoreExpressiveEvent.Strength.UNSPECIFIED, QUALIFIER,
                    List.of(new ScoreExpressiveEvent.Evidence(WORD_SOURCE, 0, chord.x(),
                            column.staff(), column.count(), chord.name().label()))));
        }
        return List.copyOf(result);
    }

    private static ExpressionColumns.Column timedColumn(ScorePageInterpretation score,
            PlayingTechniqueDetector.Staff top, float x, int width, int height) {
        ExpressionColumns.Column winner = null;
        float tolerance = top.gap() * 2.8f / width;
        float distance = tolerance;
        for (int i = 0; i < score.measures().size(); i++) {
            var measure = score.measures().get(i);
            if (top.top() < measure.top() * height - .3f * top.gap()
                    || top.top() > measure.top() * height + 4.3f * top.gap()
                    || x < measure.left() - tolerance || x > measure.right() + tolerance) continue;
            float extent = measure.right() - measure.left();
            for (var note : score.notes()) {
                if (note.measureIndex() != i || note.kind() != ScoreNoteEvent.Kind.PITCHED
                        || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
                float d = Math.abs(measure.left() + extent * note.positionInMeasure() - x);
                if (d < distance) {
                    distance = d;
                    winner = new ExpressionColumns.Column(i, note.staffIndex(), note.staffCount(),
                            note.positionInMeasure(), false);
                }
            }
            for (var rest : score.rests()) {
                if (rest.measureIndex() != i || rest.isFullMeasure()) continue;
                float d = Math.abs(measure.left() + extent * rest.positionInMeasure() - x);
                if (d < distance) {
                    distance = d;
                    winner = new ExpressionColumns.Column(i, rest.staffIndex(), rest.staffCount(),
                            rest.positionInMeasure(), true);
                }
            }
        }
        return winner;
    }

    private static String targetKey(ExpressionColumns.Column column) {
        return ExpressionColumns.target(column.measure(), column.staff(), column.count(),
                column.position(), column.rest());
    }

    private static Name parse(String text) {
        if (text == null) return null;
        var m = TEXT.matcher(text.strip());
        if (!m.matches()) return null;
        String quality = m.group(3) == null ? "" : m.group(3);
        return new Name(text.strip(), m.group(1), alter(m.group(2)), quality, KINDS.get(quality),
                m.group(4), alter(m.group(5)));
    }

    private static int alter(String sign) {
        if ("b".equals(sign) || "♭".equals(sign)) return -1;
        return "#".equals(sign) || "♯".equals(sign) ? 1 : 0;
    }
}
