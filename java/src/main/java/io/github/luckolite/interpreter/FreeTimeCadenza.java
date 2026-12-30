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

    // A full-width double-beam study can precede the first printed meter.
    // Require independent agreement in both hands at every attack, including
    // any chord whose secondary rail was lost. Never divide by a nominal bar.
    static ScorePageInterpretation alignOpeningChords(ScorePageInterpretation score) {
        var spans = openingChords(score, true);
        if (spans.isEmpty()) return score;
        var notes = new ArrayList<>(score.notes());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (spans.containsKey(n.measureIndex()) && n.beamCount() != 2)
                notes.set(i, n.withBeamDotsAndStem(2, 0, n.stemDirection()));
        }
        if (notes.equals(score.notes())) return score;
        return score.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList());
    }

    private static Map<Integer, Double> openingChords(ScorePageInterpretation score, boolean repair) {
        if (score.openingPickup() || score.firstMeasureNumber() > 1 || score.meterChanges().isEmpty()
                || score.notes().size() < 160) return Map.of();
        int stop = score.meterChanges().stream().mapToInt(ScoreMeterChange::measureIndex).min().orElse(0);
        var regions = score.measures();
        if (stop < 2 || stop >= regions.size() || stop > score.notes().size() / 80
                || score.rests().stream().anyMatch(r -> r.measureIndex() < stop)) return Map.of();
        var rows = new ArrayList<List<ScoreNoteEvent>>();
        for (int i = 0; i < stop; i++) rows.add(new ArrayList<>());
        for (var note : score.notes())
            if (note.measureIndex() >= 0 && note.measureIndex() < stop) rows.get(note.measureIndex()).add(note);
        var spans = new HashMap<Integer, Double>();
        for (int i = 0; i < stop; i++) {
            var bar = regions.get(i);
            if (bar.cadenceQuarterBeats() != 0 || regions.get(i + 1).top() <= bar.bottom()
                    || Math.abs(bar.left() - regions.get(0).left()) > .035
                    || Math.abs(bar.right() - regions.get(0).right()) > .035) return Map.of();
            int count = parallelColumns(rows.get(i), repair);
            if (count < 20) return Map.of();
            spans.put(i, count * .25);
        }
        return spans;
    }

    private static int parallelColumns(List<ScoreNoteEvent> notes, boolean repair) {
        if (notes.size() < 80) return 0;
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float previous = -1, min = 1, max = 0;
        int count = 0, lost = 0;
        for (int i = 0; i < notes.size();) {
            float x = notes.get(i).positionInMeasure();
            if (i == 0 && x > .10f) return 0;
            if (i > 0) {
                min = Math.min(min, x - previous);
                max = Math.max(max, x - previous);
                if (min < .016f || max > min * 2.1f) return 0;
            }
            int upper = 0, lower = 0, complete = 3;
            while (i < notes.size() && notes.get(i).positionInMeasure() - x <= .007f) {
                var n = notes.get(i++);
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffCount() != 2
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                        || n.tupletDivisor() != 1 || n.unbeamedDurationBeats() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || (n.articulations() & NoteOrnament.GRACE) != 0) return 0;
                if (n.staffIndex() == 0) upper++; else lower++;
                if (n.beamCount() != 2 || n.augmentationDots() != 0) {
                    if (!repair || n.beamCount() != 1 || n.augmentationDots() > 1) return 0;
                    complete &= ~(1 << n.staffIndex());
                }
            }
            if (upper < 2 || lower < 2 || upper > 4 || lower > 4 || complete == 0) return 0;
            if (complete != 3) lost++;
            previous = x;
            count++;
        }
        return previous >= .90f && lost * 5 <= count ? count : 0;
    }

    static Map<Integer, Double> spans(ScorePageInterpretation score) {
        var spans = new HashMap<Integer, Double>(openingChords(score, false));
        PairedCadenza.clocks(score, spans, null);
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
