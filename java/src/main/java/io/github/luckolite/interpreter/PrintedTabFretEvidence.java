// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Retains a paired tablature fret only with a unique written pitch in its attack column. */
final class PrintedTabFretEvidence {
    private static final String HEADER = "paired-tab-tuning";
    private static final String FRET = "paired-tab-fret";

    record Fret(int string, int number) {}
    record Layout(List<Integer> tuning, Map<Integer, Fret> frets) {
        boolean present() { return !tuning.isEmpty() && !frets.isEmpty(); }
    }
    private record Attack(int measure, int staff, int step, int position) {}

    private PrintedTabFretEvidence() {}

    static ScorePageInterpretation capture(ScorePageInterpretation score, List<TablatureDecoder.Staff> tabs,
            List<TablatureDecoder.Word> words, List<TablatureDecoder.Word> pdfWords,
            int width, int height, int physicalPage) {
        if (physicalPage < 0 || tabs.isEmpty() || score.notes().isEmpty()) return score;
        var first = tabs.get(0);
        if (first.standardTop() < 0 || (first.stringCount() != 6 && first.stringCount() != 7)) return score;
        int[] tuning = TablatureDecoder.tabTuning(first, null);
        if (tabs.stream().anyMatch(tab -> tab.standardTop() < 0
                || !Arrays.equals(tuning, TablatureDecoder.tabTuning(tab, null)))) return score;
        float top = (first.standardTop() - first.gap()) / height;
        int capo = PrintedTabCapo.parse(TabTuning.headerText(
                words.stream().filter(word -> word.bottom() < top).toList())).orElse(0);
        if (capo != 0) return score;
        var matched = match(score, tabs, tuning, width, height);
        if (!pdfWords.isEmpty()) {
            // Keep the PDF text layer separate from OCR so a broad OCR box cannot
            // hide its individual digit boxes before comparison with the paired staff.
            var pdfTabs = TablatureDecoder.withWords(tabs, pdfWords, width, height);
            match(score, pdfTabs, tuning, width, height).forEach(matched::putIfAbsent);
        }
        if (matched.isEmpty()) return score;
        var events = new ArrayList<>(score.expressiveEvents());
        String values = String.join(",", Arrays.stream(tuning).mapToObj(Integer::toString).toList());
        events.add(mark(HEADER, physicalPage, 0, 0, "tuning", values));
        for (var row : matched.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            var note = score.notes().get(row.getKey());
            var fret = row.getValue();
            String payload = Float.floatToIntBits(note.positionInMeasure()) + ":" + note.staffStep()
                    + ":" + (fret.string() + 1) + ":" + fret.fret();
            events.add(mark(FRET, physicalPage, note.measureIndex(), fret.x() / width,
                    Integer.toString(row.getKey()), payload));
        }
        return score.withExpressiveEvents(events);
    }

    private static Map<Integer, TablatureDecoder.Fret> match(
            ScorePageInterpretation score, List<TablatureDecoder.Staff> tabs,
            int[] tuning, int width, int height) {
        var matched = new HashMap<Integer, TablatureDecoder.Fret>();
        var ambiguous = new java.util.HashSet<Integer>();
        for (var tab : tabs) {
            var indices = new ArrayList<Integer>();
            for (int i = 0; i < score.notes().size(); i++) {
                var note = score.notes().get(i);
                var bar = score.measures().get(note.measureIndex());
                if (note.kind() == ScoreNoteEvent.Kind.PITCHED && note.staffCount() == 1
                        && tab.standardTop() / height >= bar.top() - 2 * tab.gap() / height
                        && tab.standardTop() / height <= bar.bottom()
                        && bar.bottom() * height < tab.top() + tab.gap())
                    indices.add(i);
            }
            for (var fret : tab.frets()) {
                if (fret.fret() < 0 || TabEffect.kind(fret.marks()) == TabEffect.HARMONIC) continue;
                int pitch = TablatureDecoder.midi(fret.string(), fret.fret(), tuning, 0);
                int winner = -1;
                for (int index : indices) {
                    var note = score.notes().get(index);
                    var bar = score.measures().get(note.measureIndex());
                    float x = (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
                    if (Math.abs(x - fret.x()) > tab.gap() * .65f
                            || TablatureDecoder.printedMidi(note, score) != pitch) continue;
                    if (winner >= 0) { winner = -2; break; }
                    winner = index;
                }
                if (winner >= 0 && matched.putIfAbsent(winner, fret) != null) ambiguous.add(winner);
            }
        }
        ambiguous.forEach(matched::remove);
        return matched;
    }

    static boolean owns(ScoreExpressiveEvent event) {
        return event.kind() == ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION
                && (HEADER.equals(event.qualifierText()) || FRET.equals(event.qualifierText()))
                && event.start().isPresent() && event.targetEventId().isPresent()
                && event.evidence().size() == 1
                && event.qualifierText().equals(event.evidence().get(0).sourceId());
    }

    static Layout read(ScorePageInterpretation score) {
        List<Integer> tuning = List.of();
        var lane = new HashMap<Attack, Fret>();
        for (var event : score.expressiveEvents()) {
            if (!owns(event)) continue;
            String contents = event.targetEventId().orElseThrow();
            try {
                if (HEADER.equals(event.qualifierText())) {
                    List<Integer> value = Arrays.stream(contents.split(",")).map(Integer::parseInt).toList();
                    if ((value.size() != 6 && value.size() != 7)
                            || value.stream().anyMatch(pitch -> pitch < 21 || pitch > 88)
                            || !tuning.isEmpty() && !tuning.equals(value))
                        return new Layout(List.of(), Map.of());
                    tuning = value;
                    continue;
                }
                var parts = contents.split(":");
                if (parts.length != 4) continue;
                int measure = event.start().orElseThrow().measureIndex();
                var key = new Attack(measure, event.staffIndex(),
                        Integer.parseInt(parts[1]), Integer.parseInt(parts[0]));
                var value = new Fret(Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
                if (value.string() > 0 && value.string() <= 7 && value.number() >= 0 && value.number() <= 36)
                    lane.put(key, value);
            } catch (NumberFormatException malformed) {
                continue;
            }
        }
        if (tuning.isEmpty()) return new Layout(List.of(), Map.of());
        var result = new HashMap<Integer, Fret>();
        for (int i = 0; i < score.notes().size(); i++) {
            var note = score.notes().get(i);
            var key = new Attack(note.measureIndex(), note.staffIndex(), note.staffStep(),
                    Float.floatToIntBits(note.positionInMeasure()));
            var fret = lane.get(key);
            if (fret != null && fret.string() <= tuning.size()) result.put(i, fret);
        }
        return new Layout(tuning, Map.copyOf(result));
    }

    private static ScoreExpressiveEvent mark(String type, int page, int measure, float x, String id, String payload) {
        return new ScoreExpressiveEvent(type + ":" + page + ":" + id,
                ScoreExpressiveEvent.Kind.UNRESOLVED_DIRECTION, Optional.of(new ScoreAnchor(measure, 0)),
                Optional.empty(), ScoreExpressiveEvent.Scope.PART, 0, 1, Optional.of(payload),
                ScoreExpressiveEvent.Strength.UNSPECIFIED, type,
                List.of(new ScoreExpressiveEvent.Evidence(type, page, x, 0, 1, "")));
    }
}
