// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** Captures instrument captions aligned beside the opening staff of each part. */
final class PrintedStaffLabels {
    private static final String SOURCE = "printed-staff-label";
    private static final String INSTRUMENT = "(?:(?:Solo )?(?:Violin|Viola|Violoncello|Cello|Double Bass|Bass"
            + "|Flute|Piccolo|Clarinet|Oboe|Bassoon|Horn|Trumpet|Trombone|Tuba|Harp|Piano|Organ|Guitar"
            + "|Percussion|Timpani|Voice|Soprano|Alto|Tenor|Baritone)(?: [1-9]| I{1,3})?)";
    private static final Pattern CAPTION = Pattern.compile(
            "^" + INSTRUMENT + "(?: */ *" + INSTRUMENT + ")? */?$", Pattern.CASE_INSENSITIVE);

    private PrintedStaffLabels() {}

    // OCR admission flags are not distinct sightings of the same printed box.
    private record Caption(String text, float left, float top, float right, float bottom) {}

    static List<ScoreExpressiveEvent> capture(ScorePageInterpretation score,
            List<PlayingTechniqueDetector.Word> words, List<PlayingTechniqueDetector.Staff> staffs,
            int width, int height) {
        if (score.measures().isEmpty() || score.firstMeasureNumber() > 1) return List.of();
        var opening = score.measures().get(0);
        var captions = words.stream()
                .filter(w -> w.text() != null && w.left() >= 0 && w.right() <= opening.left()
                        && w.left() < w.right() && w.top() < w.bottom())
                .map(w -> new Caption(w.text().strip(), w.left(), w.top(), w.right(), w.bottom()))
                .filter(w -> CAPTION.matcher(w.text()).matches())
                .distinct().sorted(Comparator.comparingDouble(Caption::top)).toList();
        if (captions.size() < 2) return List.of();
        var result = new ArrayList<ScoreExpressiveEvent>();
        for (var staff : staffs) {
            float gap = staff.gap();
            if (staff.count() < 3 || staff.top() < opening.top() * height - gap
                    || staff.bottom() > opening.bottom() * height + gap) continue;
            var labels = captions.stream().filter(word ->
                    word.right() <= opening.left() - gap * .3f / width
                    && (word.top() + word.bottom()) * height * .5f >= staff.top() - gap * .45f
                    && (word.top() + word.bottom()) * height * .5f <= staff.bottom() + gap * .45f)
                    .limit(3).toList();
            if (labels.isEmpty() || labels.size() > 2) continue;
            var first = labels.get(0);
            String name = first.text();
            if (labels.size() == 2) {
                var next = labels.get(1);
                // Each line's center must be outside the other box, regardless of OCR order.
                if (!name.endsWith("/") || (first.top() + first.bottom()) * .5f >= next.top()
                        || (next.top() + next.bottom()) * .5f <= first.bottom()) continue;
                name += " " + next.text();
                if (!CAPTION.matcher(name).matches()) continue;
            }
            if (name.endsWith("/")) continue;
            result.add(new ScoreExpressiveEvent(SOURCE + ":" + staff.index(),
                    ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION, Optional.of(new ScoreAnchor(0, 0)),
                    Optional.empty(), ScoreExpressiveEvent.Scope.PART, staff.index(), staff.count(),
                    Optional.empty(), ScoreExpressiveEvent.Strength.UNSPECIFIED, SOURCE,
                    List.of(new ScoreExpressiveEvent.Evidence(SOURCE, 0, first.left(),
                            staff.index(), staff.count(), name))));
        }
        return result.size() >= 2 ? List.copyOf(result) : List.of();
    }

    static boolean owns(ScoreExpressiveEvent event) {
        return event.kind() == ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                && SOURCE.equals(event.qualifierText()) && event.evidence().size() == 1
                && SOURCE.equals(event.evidence().get(0).sourceId());
    }

    static Map<Integer, String> openingNames(ScorePageInterpretation score) {
        var names = new HashMap<Integer, String>();
        for (var event : score.expressiveEvents())
            if (owns(event) && event.start().filter(a -> a.measureIndex() == 0).isPresent())
                names.putIfAbsent(event.staffIndex(), event.evidence().get(0).printedText());
        return Map.copyOf(names);
    }
}
