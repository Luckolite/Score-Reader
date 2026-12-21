// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** Retain explicit free-time directions and their independently written melodic clocks. */
final class FreeTimeCadenza {
    private static final String SOURCE = "printed-free-time:";
    private static final Pattern FREE_TIME = Pattern.compile(
            "\\b(a piacere|ad libitum|senza misura|free time|cadenza)\\b");

    private FreeTimeCadenza() {}

    static ScorePageInterpretation capture(ScorePageInterpretation score, List<PlayingTechniqueDetector.Word> words,
            int page, int width, int height) {
        if (score.measures().size() < 2 || words == null || words.isEmpty()) return score;
        var events = new ArrayList<>(score.expressiveEvents());
        for (var word : words) {
            String text = word.text().toLowerCase(Locale.ROOT);
            if (!FREE_TIME.matcher(text).find()) continue;
            float x = (word.left() + word.right()) * .5f, y = (word.top() + word.bottom()) * .5f;
            for (int bar = 0; bar < score.measures().size(); bar++) {
                var region = score.measures().get(bar);
                if (x < region.left() || x > region.right() || y < region.top() || y > region.bottom()
                        || writtenSpan(score, bar) <= 0) continue;
                int measure = bar;
                if (events.stream().anyMatch(e -> e.eventId().startsWith(SOURCE)
                        && e.start().map(v -> v.measureIndex() == measure).orElse(false))) continue;
                String id = SOURCE + Math.max(0, page) + ":" + bar;
                events.add(new ScoreExpressiveEvent(id, ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION,
                        Optional.of(new ScoreAnchor(bar, 0)), Optional.empty(), ScoreExpressiveEvent.Scope.UNRESOLVED,
                        0, 2, Optional.empty(), ScoreExpressiveEvent.Strength.UNSPECIFIED, word.text(),
                        List.of(new ScoreExpressiveEvent.Evidence(id, Math.max(0, page), x, 0, 2, word.text()))));
            }
        }
        if (events.size() == score.expressiveEvents().size()) return score;
        var captured = score.withExpressiveEvents(events);
        if (page > 0 || width < 2L * height || !score.meterChanges().isEmpty()) return captured;
        var free = spans(captured);
        if (free.size() != 1 || score.measures().size() < 3) return captured;
        int cadenza = free.keySet().iterator().next();
        if (cadenza == 0 || cadenza == score.measures().size() - 1) return captured;
        for (double candidate : new double[]{1.5, 2, 3}) {
            if (free.get(cadenza) <= candidate * 1.5
                    || !pairedClock(score, cadenza - 1, candidate) || !pairedClock(score, cadenza + 1, candidate))
                continue;
            boolean complete = true;
            for (int bar = 0; bar < score.measures().size(); bar++)
                if (bar != cadenza && !pairedClock(score, bar, candidate)) {
                    complete = false;
                    break;
                }
            if (complete) return captured.withMeterChanges(List.of(candidate == 1.5
                    ? new ScoreMeterChange(0, 3, 8) : new ScoreMeterChange(0, (int) candidate, 4)));
        }
        return captured;
    }

    private static boolean pairedClock(ScorePageInterpretation score, int bar, double duration) {
        for (int staff = 0; staff < 2; staff++) {
            int index = staff;
            var notes = new ArrayList<>(score.notes().stream().filter(n -> n.measureIndex() == bar
                    && n.staffCount() == 2 && n.staffIndex() == index).toList());
            if (notes.isEmpty() || !WrittenMeterLaneEvidence.closeDuration(
                    WrittenMeterLaneEvidence.completeClock(notes), duration)) return false;
        }
        return true;
    }

    static Map<Integer, Double> spans(ScorePageInterpretation score) {
        var spans = new HashMap<Integer, Double>();
        for (var event : score.expressiveEvents()) {
            if (!event.eventId().startsWith(SOURCE) || event.start().isEmpty()
                    || event.evidence().stream().noneMatch(e -> e.sourceId().startsWith(SOURCE))) continue;
            int bar = event.start().get().measureIndex();
            if (bar < 0 || bar >= score.measures().size()) continue;
            double duration = writtenSpan(score, bar);
            if (duration > 0) spans.put(bar, duration);
        }
        return Map.copyOf(spans);
    }

    private static double writtenSpan(ScorePageInterpretation score, int bar) {
        if (score.notes().stream().anyMatch(n -> n.measureIndex() == bar && n.staffCount() != 2)) return 0;
        boolean fermata = score.expressiveEvents().stream().anyMatch(event ->
                event.kind() == ScoreExpressiveEvent.Kind.FERMATA
                        && (ScoreFermataDetector.targetIndices(score, event).stream()
                                .anyMatch(i -> score.notes().get(i).measureIndex() == bar)
                        || ScoreRestFermataDetector.targetIndices(score, event).stream()
                                .anyMatch(i -> score.rests().get(i).measureIndex() == bar)));
        if (!fermata) return 0;
        double duration = 0;
        for (int staff = 0; staff < 2; staff++) {
            int lane = staff;
            var row = score.notes().stream().filter(n -> n.measureIndex() == bar && n.staffIndex() == lane)
                    .sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).toList();
            if (row.size() < 9 || row.get(0).positionInMeasure() > .25f
                    || row.get(row.size() - 1).positionInMeasure() < .75f
                    || score.rests().stream().anyMatch(r -> r.measureIndex() == bar && r.staffIndex() == lane))
                continue;
            boolean tripleRail = score.beamSource().resolve().groups().stream().anyMatch(group ->
                    group.columns().size() >= 6 && group.source().tupletMark() == null
                            && group.source().bridges().stream().allMatch(mask -> mask == 7)
                            && group.columns().stream().allMatch(c -> c.usable() && c.owners().size() == 1
                                    && score.notes().get(c.owners().get(0)).measureIndex() == bar
                                    && score.notes().get(c.owners().get(0)).staffIndex() == lane));
            if (!tripleRail) continue;
            double sum = 0;
            float last = -1;
            for (var note : row) {
                if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.crossStaffBeam()
                        || ScoreNoteTiming.grace(note) || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || last >= 0 && note.positionInMeasure() - last < .018f) {
                    sum = 0;
                    break;
                }
                double value = ScoreNoteTiming.writtenDurationBeats(note);
                if (!Double.isFinite(value) || value <= 0) {
                    sum = 0;
                    break;
                }
                sum += value + note.leadingRestBeats() + note.followingRestBeats();
                last = note.positionInMeasure();
            }
            if (sum >= 4.5 && sum <= 16) duration = Math.max(duration, sum);
        }
        return duration;
    }
}
