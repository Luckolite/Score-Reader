// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Confirm dotted half-note dyads from recurring open outlines and aligned stems. */
final class DottedHalfDyads {
    private DottedHalfDyads() {}
    private record Pair(List<Integer> ids, List<ScoreNoteEvent> heads, float dots, int x, float gap) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (width < 2L * height || height < 100 || gray == null || source == null
                || gray.length != (long) width * height || gray.length != source.length
                || staffs.size() != 2 || staffs.get(1).index() != 1 || staffs.get(1).count() != 2
                || score.openingPickup() || score.measures().size() < 2 || score.notes().size() > 1024
                || score.meterChanges().size() != 1) return score;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.denominator() != 8 || meter.numerator() % 3 != 0
                || meter.numerator() < 6 || meter.numerator() > 12) return score;
        if (!WrittenThreeBeatSpans.sameRow(score.measures().get(0), score.measures().get(1))) return score;
        var a = read(score, gray, source, width, height, staffs.get(1), 0);
        var b = read(score, gray, source, width, height, staffs.get(1), 1);
        if (a != null && b != null && intact(score, a) && intact(score, b)) return score;
        if (a == null || b == null || (Float.isNaN(a.dots) && Float.isNaN(b.dots))) return score;
        for (int i = 0; i < 2; i++) if (a.heads.get(i).staffStep() != b.heads.get(i).staffStep()) return score;
        if (!dots(a, b, source, width, height) || !dots(b, a, source, width, height)) return score;
        var removed = new BitSet();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < score.rests().size(); i++) {
            var rest = score.rests().get(i);
            if (rest.measureIndex() < 2 && rest.staffIndex() == 1) {
                // Only a staff-height symbol inside the printed meter can be a false rest.
                if (rest.staffCount() != 2 || rest.measureIndex() != 0 || rest.positionInMeasure() > .08f || rest.pageHeight() * height < 3 * a.gap
                        || rest.kind() != ScoreRestEvent.Kind.LITERAL) return score;
                removed.set(i);
            } else rests.add(rest);
        }
        if (score.clockContextSource().voiceGroups().stream().anyMatch(
                group -> group.restIndices().stream().anyMatch(removed::get))) return score;
        var edited = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < score.notes().size(); i++) {
            var pair = a.ids.contains(i) ? a : b.ids.contains(i) ? b : null;
            if (pair == null) {
                edited.add(score.notes().get(i));
                owners.add(i);
            } else if (pair.ids.get(0) == i) {
                edited.addAll(pair.heads);
                owners.add(-1);
                owners.add(-1);
            }
        }
        return score.withNotes(edited, owners).withRests(rests).withClockContextSource(
                score.clockContextSource().afterNoteInsertions(owners).withoutRestAliases(removed));
    }

    private static boolean intact(ScorePageInterpretation score, Pair pair) {
        if (pair.ids.size() != 2) return false;
        for (int id : pair.ids) {
            var n = score.notes().get(id);
            if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 2 || n.augmentationDots() != 1) return false;
        }
        return true;
    }

    private static Pair read(ScorePageInterpretation score, byte[] gray, byte[] source, int width, int height,
            PlayingTechniqueDetector.Staff staff, int measure) {
        var bar = score.measures().get(measure);
        float gap = staff.gap();
        if (!(gap >= 10 && gap <= 32) || bar.cadenceQuarterBeats() != 0) return null;
        var notes = score.notes();
        var ids = new ArrayList<Integer>();
        float pos = 1;
        float tail = score.meterChanges().get(0).quarterBeats() - 3;
        float end = -1;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != measure || n.staffIndex() != 1) continue;
            if (n.positionInMeasure() > .4f) {
                if (n.positionInMeasure() < .55f || n.augmentationDots() != 1 || n.beamCount() != 0
                        || n.unbeamedDurationBeats() * 1.5f != tail
                        || end >= 0 && Math.abs(end - n.positionInMeasure()) * (bar.right() - bar.left()) * width > gap * .5f)
                    return null;
                end = n.positionInMeasure();
                continue;
            }
            if (n.staffCount() != 2 || (n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS && n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN)
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.tupletDivisor() != 1 || n.octaveShift() != 0
                    || n.articulations() != 0 || n.stemDirection() < 0 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL)
                return null;
            ids.add(i);
            pos = Math.min(pos, n.positionInMeasure());
        }
        if (ids.isEmpty() || ids.size() > 2 || tail > 0 && end < 0) return null;
        float span = (bar.right() - bar.left()) * width;
        int x = Math.round(bar.left() * width + span * pos);
        if (x < 5 * gap || x + 5 * gap >= width) return null;
        for (int i : ids) if ((notes.get(i).positionInMeasure() - pos) * span > .5f * gap) return null;
        var grid = HollowStemPairs.locate(source, width, height, x, staff, 1.8f);
        if (grid == null) return null;
        gap = grid.gap();
        var pair = new ArrayList<ScoreNoteEvent>();
        for (int step = 10; step >= -6; step--) {
            int y = Math.round(grid.bottom() - step * gap / 2);
            if (y < 2 * gap || y + 2 * gap >= height || HollowStemPairs.open(source, width, x, y, gap) == 0) continue;
            pair.add(new ScoreNoteEvent(measure, pos, step, 1, 2, (float)y / height, false,
                    1, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2)
                    .withClef(notes.get(ids.get(0)).clefBottomDiatonic()).withStemDirection(1));
        }
        if (pair.size() != 2) return null;
        for (int id : ids) {
            var original = notes.get(id);
            if (pair.stream().noneMatch(n -> n.clefBottomDiatonic() == original.clefBottomDiatonic()
                    && Math.abs(original.staffStep() - n.staffStep()) <= 1)) return null;
        }
        if (!HollowStemPairs.shaft(source, width, x, gap, 1,
                Math.round(pair.get(0).pageY() * height - 2 * gap), Math.round(pair.get(1).pageY() * height))) return null;
        float dots = DottedOpenChordInk.prove(List.of(0, 1), pair, bar, gap, gray, source, width, height);
        return new Pair(ids, pair, dots, x, gap);
    }

    private static boolean dots(Pair a, Pair b, byte[] source, int width, int height) {
        if (Float.isFinite(a.dots)) return true;
        // A dot touching a staff rule can lose its component. Check the same
        // column as the two isolated dots in the adjacent impression.
        for (int i = -4; i <= 4; i++) {
            int x = Math.round(a.x + (b.dots + .1f * i) * a.gap);
            int count = 0;
            for (var head : a.heads) {
                int y = Math.round(head.pageY() * height - .4f * a.gap);
                int ink = 0, size = 0;
                int r = Math.round(.21f * a.gap);
                if (x < r || x + r >= width || y < r || y + r >= height) return false;
                for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) {
                    size++;
                    if ((source[(y + dy) * width + x + dx] & 255) < 155) ink++;
                }
                if (ink > .45f * size) count++;
            }
            if (count == 2) return true;
        }
        return false;
    }
}
