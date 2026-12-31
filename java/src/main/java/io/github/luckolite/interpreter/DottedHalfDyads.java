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

    // On a single staff a blurred open chord can inherit the duration of
    // its filled neighbour. Require independent inner and outer contrast
    // in both planes, before changing either member of the pair.
    private static ScorePageInterpretation sustainedPairs(ScorePageInterpretation score,
            byte[] gray, byte[] raw, int w, int h) {
        if (gray == null || raw == null || raw == gray || gray.length != (long) w * h
                || raw.length != gray.length || score.meterChanges().size() != 1) return score;
        var meter = score.meterChanges().get(0);
        if (meter.measureIndex() != 0 || meter.numerator() != 12 || meter.denominator() != 8) return score;
        var notes = score.notes();
        List<ScoreNoteEvent> changed = null;
        var rows = new ArrayList<List<Integer>>(score.measures().size());
        for (int m = 0; m < score.measures().size(); m++) rows.add(new ArrayList<>());
        for (int i = 0; i < notes.size(); i++) rows.get(notes.get(i).measureIndex()).add(i);
        for (int i = 0; i < notes.size(); i++) {
            var a = notes.get(i);
            if (a.staffCount() != 1 || a.augmentationDots() > 1 || a.tupletDivisor() != 1
                    || a.visualSize() != ScoreNoteEvent.VisualSize.FULL || a.kind() != ScoreNoteEvent.Kind.PITCHED
                    || a.crossStaffBeam() || (a.articulations() & NoteOrnament.GRACE) != 0) continue;
            boolean whole = a.stemDirection() == 0 && a.positionInMeasure() < .3f
                    && a.unbeamedDurationBeats() == 4 && a.augmentationDots() == 0;
            if (!whole && (a.stemDirection() == 0 || a.beamCount() != 0 || a.augmentationDots() != 1
                    || a.positionInMeasure() < .5f || a.unbeamedDurationBeats() != 1
                    || NoteOrnament.tremoloBeams(a.articulations()) != 1)) continue;
            var bar = score.measures().get(a.measureIndex());
            float gap = (bar.bottom() - bar.top()) * h / 8.2f;
            if (gap < 12 || gap > 28 || bar.cadenceQuarterBeats() != 0) continue;
            float span = (bar.right() - bar.left()) * w;
            int x = Math.round(bar.left() * w + a.positionInMeasure() * span);
            int y = Math.round(a.pageY() * h);
            var row = rows.get(a.measureIndex());
            if (row.size() > 24) continue;
            for (int j : row) {
                var b = notes.get(j);
                if (b.staffCount() != 1
                        || b.kind() != ScoreNoteEvent.Kind.PITCHED || b.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || b.crossStaffBeam() || b.tupletDivisor() != 1 || b.stemDirection() != a.stemDirection()
                        || b.augmentationDots() != a.augmentationDots() || b.articulations() != a.articulations()
                        || b.clefBottomDiatonic() != a.clefBottomDiatonic()) continue;
                float dx = (a.positionInMeasure() - b.positionInMeasure()) * span;
                int bx = Math.round(bar.left() * w + b.positionInMeasure() * span);
                int by = Math.round(b.pageY() * h);
                if (whole) {
                    if (dx < 1.4f * gap || dx > 2.05f * gap || a.staffStep() - b.staffStep() != 1
                            || by - y < .32f * gap || by - y > .67f * gap || b.beamCount() != 1
                            || b.unbeamedDurationBeats() != 0
                            || !wholePair(gray, w, h, x, y, bx, by, gap)
                            || !wholePair(raw, w, h, x, y, bx, by, gap)) continue;
                } else if (Math.abs(dx) > .18f * gap || a.staffStep() - b.staffStep() != 7
                        || Math.abs(by - y - 3.5f * gap) > .25f * gap
                        || b.unbeamedDurationBeats() != 1 || b.beamCount() != 0
                        || !openHalf(gray, w, h, x, y, gap) || !openHalf(raw, w, h, x, y, gap)
                        || !openHalf(gray, w, h, bx, by, gap) || !openHalf(raw, w, h, bx, by, gap)) continue;
                if (changed == null) changed = new ArrayList<>(notes);
                int duration = whole ? 4 : 2;
                float onset = b.positionInMeasure();
                if (whole) {
                    // The second is engraved to the right of a simultaneous
                    // lower attack. Keep its existing onset when tightly aligned.
                    for (int k : row) {
                        var bass = notes.get(k);
                        if (bass.staffCount() == 1 && bass.stemDirection() < 0 && bass.staffStep() < b.staffStep()
                                && bass.leadingRestBeats() == 0 && bass.beamCount() == 1
                                && Math.abs(bass.positionInMeasure() - onset) * span < .25f * gap)
                            onset = Math.min(onset, bass.positionInMeasure());
                    }
                }
                changed.set(i, a.withBeamDotsAndStem(0, 1, a.stemDirection(), duration)
                        .withPositionInMeasure(whole ? onset : a.positionInMeasure()));
                changed.set(j, b.withBeamDotsAndStem(0, 1, b.stemDirection(), duration)
                        .withPositionInMeasure(onset));
                break;
            }
        }
        return changed == null ? score : score.withRestTiming(changed, score.rests());
    }

    static boolean openHalf(byte[] ink, int w, int h, int x, int y, float gap) {
        if (x < gap || x + gap >= w || y < gap || y + gap >= h) return false;
        int radius = Math.round(.3f * gap), rim = Math.round(.31f * gap);
        int light = 0, above = 0, below = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            int p = (y - Math.round(.63f * dx)) * w + x + dx;
            light += ink[p] & 255;
            above += ink[p - rim*w] & 255;
            below += ink[p + rim*w] & 255;
        }
        int n = 2 * radius + 1;
        return light >= 120 * n && light - Math.max(above, below) >= 24 * n
                && Math.max(above, below) <= 140 * n;
    }

    static boolean wholePair(byte[] ink, int w, int h, int x, int y, int bx, int by, float gap) {
        if (bx < 2 * gap || x + 2 * gap >= w || y < 2 * gap || by + 2 * gap >= h) return false;
        int rim = Math.round(.6f * gap), radius = Math.round(.18f * gap);
        for (int head = 0; head < 2; head++) {
            boolean open = false;
            for (int dx = -radius; dx <= radius; dx++) {
                int light = 0, left = 0, right = 0;
                for (int dy = -radius; dy <= radius; dy++) {
                    int p = ((head == 0 ? y : by) + dy) * w + (head == 0 ? x : bx) + dx;
                    light += ink[p] & 255;
                    left += ink[p-rim] & 255;
                    right += ink[p+rim] & 255;
                }
                if (light - Math.max(left, right) >= 90 * (radius * 2 + 1)) open = true;
            }
            if (!open) return false;
        }
        // Two distinct dots in adjacent spaces share one clear column.
        for (int dx = Math.round(1.2f * gap); dx <= 1.65f * gap; dx++) {
            int count = 0;
            for (int i = 0; i < 2; i++) {
                int p = (y + Math.round(i*gap))*w + x + dx;
                int pad = Math.round(.4f * gap);
                if ((ink[p] & 255) < 120 && (ink[p-pad] & 255) > 165 && (ink[p+pad] & 255) > 165
                        && (ink[p-pad*w] & 255) > 140 && (ink[p+pad*w] & 255) > 140) count++;
            }
            if (count == 2) return true;
        }
        return false;
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (!staffs.isEmpty() && staffs.get(0).count() == 1)
            return sustainedPairs(score, gray, source, width, height);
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
