// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Resolve contradictory values on adjacent copies of a printed unison phrase. */
final class UnisonPhraseInk {
    private UnisonPhraseInk() {}
    private record Row(int measure, int staff) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange initial,
            byte[] gray, int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || gray.length != (long) width * height || staffs.size() < 3
                || score.openingPickup() || score.notes().size() > 4096) return score;
        var notes = score.notes();
        var rows = new HashMap<Row, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size()) return score;
            rows.computeIfAbsent(new Row(n.measureIndex(), n.staffIndex()), k -> new ArrayList<>()).add(i);
        }
        for (var r : score.rests()) rows.remove(new Row(r.measureIndex(), r.staffIndex()));
        var edits = new HashMap<Integer, ScoreNoteEvent>();
        for (var entry : rows.entrySet()) {
            var row = entry.getKey();
            var a = entry.getValue();
            var b = rows.get(new Row(row.measure, row.staff + 1));
            if (b == null || a.size() < 4 || a.size() > 12 || a.size() != b.size()) continue;
            var region = score.measures().get(row.measure);
            if (region.cadenceQuarterBeats() != 0) continue;
            var meter = initial;
            for (var m : score.meterChanges()) if (m.measureIndex() <= row.measure) meter = m;
            if (meter != null && meter.denominator() != 4) continue;
            int beats = meter == null ? 4 : meter.numerator();
            int last = a.size() - 1;
            int shortNotes = 2 * last - 4 * (beats - 2);
            if (shortNotes != 2 || !unison(notes, a, b)) continue;
            float gap = staffs.get(row.staff).gap();
            float other = staffs.get(row.staff + 1).gap();
            if (Math.abs(gap - other) > gap * .15f) continue;
            if (!half(notes.get(a.get(last)), region, gray, width, height, gap)
                    || !half(notes.get(b.get(last)), region, gray, width, height, other)) continue;
            for (var ids : List.of(a, b)) {
                for (int j = 0; j < last; j++) {
                    int i = ids.get(j);
                    int beams = j >= last - shortNotes ? 2 : 1;
                    if (notes.get(i).beamCount() != beams) edits.put(i, notes.get(i).withBeamCount(beams));
                }
                int i = ids.get(last);
                edits.put(i, notes.get(i).withBeamAndStem(0, 1, 2));
            }
        }
        if (edits.isEmpty()) return score;
        var clock = score.clockContextSource();
        for (var value : clock.printedValues())
            if (edits.containsKey(value.noteIndex()) && value.status() == ScoreClockContextSource.Status.SOURCE_PREMISE)
                return score;
        var changed = new ArrayList<>(notes);
        edits.forEach(changed::set);
        return new ScorePageInterpretation(score.measures(), changed, score.firstMeasureNumber(), score.keyChanges(),
                score.tempoChanges(), score.meterChanges(), score.rests(), score.techniqueChanges(), score.dynamicChanges(),
                score.playbackDirections(), score.expressiveEvents(), score.slurSource(), score.openingPickup(),
                score.tremoloSource(), score.multiRestGroups(), score.beamSource(), clock.withoutNoteObservations(edits.keySet()));
    }

    private static boolean unison(List<ScoreNoteEvent> notes, List<Integer> a, List<Integer> b) {
        int last = a.size() - 1;
        boolean paired = false;
        for (int i = 0; i <= last; i++) {
            var x = notes.get(a.get(i));
            var y = notes.get(b.get(i));
            if (Math.abs(x.positionInMeasure() - y.positionInMeasure()) > .035f
                    || x.staffStep() != y.staffStep() || x.clefBottomDiatonic() != y.clefBottomDiatonic()
                    || x.writtenAccidental() != y.writtenAccidental()) return false;
            if (i > 0 && (x.positionInMeasure() - notes.get(a.get(i-1)).positionInMeasure() < .04f
                    || y.positionInMeasure() - notes.get(b.get(i-1)).positionInMeasure() < .04f)) return false;
            for (var n : List.of(x, y))
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || n.tiedFromPrevious() || n.tupletDivisor() != 1
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.augmentationDots() != 0)
                    return false;
            if (i == last) return paired && x.beamCount() == 0 && y.beamCount() == 0
                    && ((x.unbeamedDurationBeats() == 4 && y.unbeamedDurationBeats() == 1)
                            || (x.unbeamedDurationBeats() == 1 && y.unbeamedDurationBeats() == 4))
                    && x.stemDirection() + y.stemDirection() == 1;
            if (x.stemDirection() != 1 || y.stemDirection() != 1 || x.beamCount() < 1 || y.beamCount() < 1
                    || x.beamCount() > 2 || y.beamCount() > 2) return false;
            if (i < last - 2 && Math.min(x.beamCount(), y.beamCount()) != 1) return false;
            if (i == last - 2 && Math.min(x.beamCount(), y.beamCount()) != 2) return false;
            if (i == last - 1) paired = Math.max(x.beamCount(), y.beamCount()) == 2;
        }
        return false;
    }

    private static boolean half(ScoreNoteEvent n, MeasureRegion region, byte[] gray, int w, int h, float g) {
        int x = Math.round((region.left() + n.positionInMeasure() * (region.right() - region.left())) * w);
        return openStem(gray, w, h, x, Math.round(n.pageY() * h), g);
    }

    static boolean openStem(byte[] gray, int w, int h, int x, int y, float g) {
        if (!(g >= 8 && g <= 40) || x < g || x + g >= w || y < 3*g || y + g >= h) return false;
        int span = Math.round(2.3f * g);
        boolean stem = false;
        for (int dx = Math.round(.35f*g); dx <= .85f*g && !stem; dx++) {
            int dark = 0;
            for (int j = 0; j < span; j++)
                if ((gray[(y - Math.round(.5f*g) - j)*w + x + dx] & 255) < 175) dark++;
            stem = dark >= .88f * span;
        }
        if (!stem) return false;
        int radius = Math.round(.15f*g);
        for (int dy = -Math.round(.32f*g); dy <= .25f*g; dy++) {
            int light = 0, p = (y + dy)*w + x;
            for (int dx = -radius; dx <= radius; dx++) if ((gray[p+dx] & 255) > 180) light++;
            if (light < .75f * (2*radius + 1)) continue;
            boolean left = false, right = false;
            for (int dx = radius+1; dx <= .8f*g; dx++) {
                left |= (gray[p-dx] & 255) < 150;
                right |= (gray[p+dx] & 255) < 150;
            }
            if (left && right) return true;
        }
        return false;
    }
}
