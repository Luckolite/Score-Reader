// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

/** A full parallel bar can expose a lost entrance, but only the ink can establish its heads. */
final class RepeatedBarEntrance {
    private RepeatedBarEntrance() {}
    private record Column(float position, List<ScoreNoteEvent> heads) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int width, int height,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || gray.length != (long) width * height || width < 2L * height || staffs.size() != 2
                || score.openingPickup() || score.measures().size() < 2 || score.measures().size() > 16
                || score.notes().size() > 512 || score.meterChanges().size() > 1) return score;
        var meter = score.meterChanges().isEmpty() ? null : score.meterChanges().get(0);
        if (meter != null && meter.measureIndex() != 0) return score;
        for (var staff : staffs) {
            if (staff.count() != 2 || !(staff.gap() >= 10 && staff.gap() <= 36)) continue;
            int hand = staff.index();
            var opening = columns(score, 0, hand);
            int count = opening.size() + 1;
            if (count < 6 || count > 24 || opening.get(0).position < 1.25 / count) continue;
            int beams = opening.get(count - 2).heads.get(0).beamCount();
            if (beams < 1 || beams > 2) continue;
            // A complete run fixes the subdivision even before the meter retry.
            float duration = count / (float) (1 << beams);
            if (meter != null && duration != meter.quarterBeats()) continue;
            for (int m = 1; m < score.measures().size(); m++) {
                var full = columns(score, m, hand);
                if (full.size() != count || !aligned(opening, full, beams)) continue;
                float unit = (opening.get(count - 2).position - opening.get(0).position) / (count - 2);
                float start = opening.get(0).position - unit;
                var anchor = score.notes().stream().filter(n -> n.measureIndex() == 0 && n.staffIndex() != hand
                        && n.staffCount() == 2 && Math.abs(n.positionInMeasure() - start) <= unit * .16f)
                        .findFirst().orElse(null);
                if (anchor == null) continue;
                var target = score.measures().get(0);
                var source = score.measures().get(m);
                float x = (target.left() + (target.right() - target.left()) * anchor.positionInMeasure()) * width;
                float refX = (source.left() + (source.right() - source.left()) * full.get(0).position) * width;
                // Project the reference chord through the measured staff displacement.
                float delta = 0;
                for (int k = 0; k < count - 1; k++)
                    delta += opening.get(k).heads.get(0).pageY() - full.get(k + 1).heads.get(0).pageY();
                delta /= count - 1;
                float gap = staff.gap();
                var chord = full.get(0).heads;
                var restored = new ArrayList<ScoreNoteEvent>();
                for (var n : chord) {
                    float y = (n.pageY() + delta) * height;
                    if (!supported(gray, width, height, x, y, refX, n.pageY() * height, gap)) break;
                    restored.add(new ScoreNoteEvent(0, anchor.positionInMeasure(), n.staffStep(), hand, 2, y / height,
                            false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                            .withStemDirection(n.stemDirection()).withClef(n.clefBottomDiatonic()));
                }
                if (restored.size() != chord.size()) continue;
                var tip = restored.get(chord.get(0).stemDirection() == 1 ? chord.size() - 1 : 0);
                if (!shaft(gray, width, height, x, tip.pageY() * height, gap, tip.stemDirection())) continue;
                return insert(score, restored, hand, beams);
            }
        }
        return score;
    }

    private static List<Column> columns(ScorePageInterpretation score, int bar, int hand) {
        if (score.measures().get(bar).cadenceQuarterBeats() != 0
                || score.rests().stream().anyMatch(r -> r.measureIndex() == bar && r.staffIndex() == hand))
            return List.of();
        var notes = score.notes().stream().filter(n -> n.measureIndex() == bar && n.staffIndex() == hand)
                .sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).toList();
        var cols = new ArrayList<Column>();
        for (var n : notes) {
            if (n.staffCount() != 2 || n.beamCount() == 0 || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.octaveShift() != 0 || ScoreNoteTiming.grace(n)
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return List.of();
            if (cols.isEmpty() || n.positionInMeasure() - cols.get(cols.size() - 1).position > .018)
                cols.add(new Column(n.positionInMeasure(), new ArrayList<>()));
            cols.get(cols.size() - 1).heads.add(n);
        }
        for (var c : cols) c.heads.sort(Comparator.comparingInt(ScoreNoteEvent::staffStep));
        return cols;
    }

    // Compare every surviving chord. Only the first two columns may have lost a beam.
    private static boolean aligned(List<Column> opening, List<Column> full, int beams) {
        int count = full.size();
        var chord = full.get(0).heads;
        if (chord.size() < 2 || chord.size() > 4 || chord.get(0).stemDirection() == 0) return false;
        for (var n : chord) if (n.beamCount() != beams || n.articulations() != 0 || n.tiedFromPrevious()
                || n.boundaryTies() != 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || n.stemDirection() != chord.get(0).stemDirection()) return false;
        for (int i = 1; i < count; i++) {
            var a = full.get(i);
            var b = opening.get(i - 1);
            if (a.heads.size() != b.heads.size() || Math.abs(a.position - b.position) > .5 / count
                    || Math.abs(b.position * count - i - .5) > .32) return false;
            for (int j = 0; j < a.heads.size(); j++) {
                var n = a.heads.get(j);
                var original = b.heads.get(j);
                if (n.staffStep() != original.staffStep() || n.clefBottomDiatonic() != original.clefBottomDiatonic()
                        || n.beamCount() != beams || original.beamCount() != beams
                        && (i > 2 || original.beamCount() != beams - 1)) return false;
            }
        }
        return true;
    }

    private static boolean supported(byte[] gray, int width, int height, float x, float y,
            float refX, float refY, float gap) {
        if (Math.min(x, refX) < gap || Math.min(y, refY) < gap
                || Math.max(x, refX) + gap >= width || Math.max(y, refY) + gap >= height) return false;
        int ink = 0, mismatch = 0;
        for (int j = -5; j <= 5; j++) for (int i = -6; i <= 6; i++) {
            float dx = i * gap / 10, dy = j * gap / 10;
            boolean dark = (gray[Math.round(y + dy) * width + Math.round(x + dx)] & 255) < 155;
            if (dark) ink++;
            if (dark != ((gray[Math.round(refY + dy) * width + Math.round(refX + dx)] & 255) < 155)) mismatch++;
        }
        return ink >= 83 && mismatch <= 43;
    }

    private static boolean shaft(byte[] gray, int width, int height, float x, float y, float gap, int sign) {
        if (y < 2.5f * gap || y + 2.5f * gap >= height) return false;
        for (int offset = Math.round(.36f * gap); offset <= .82f * gap; offset++) {
            int hits = 0;
            for (int j = 4; j <= 24; j++)
                if ((gray[Math.round(y - sign * j * gap / 10) * width + Math.round(x) + sign * offset] & 255) < 155) hits++;
            if (hits >= 18) return true;
        }
        return false;
    }

    private static ScorePageInterpretation insert(ScorePageInterpretation score,
            List<ScoreNoteEvent> restored, int hand, int beams) {
        var edited = new ArrayList<>(restored);
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < restored.size(); i++) owners.add(-1);
        var changed = new HashSet<Integer>();
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.measureIndex() == 0 && n.staffIndex() == hand && n.beamCount() != beams) {
                n = n.withBeamCount(beams);
                changed.add(i);
            }
            edited.add(n);
            owners.add(i);
        }
        return score.withNotes(edited, owners).withClockContextSource(
                score.clockContextSource().withoutNoteObservations(changed).afterNoteInsertions(owners));
    }
}
