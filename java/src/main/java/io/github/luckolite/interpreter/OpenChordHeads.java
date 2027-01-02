// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** Independently hollow heads attached to a single printed shaft share a half-note value. */
final class OpenChordHeads {
    private OpenChordHeads() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] prepared, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (prepared == null || source == null || prepared.length != (long) width * height
                || source.length != prepared.length) return score;
        score = splitSeconds(score, source, width, height, staffs);
        if (prepared == source) return score;
        score = recover(score, prepared, source, width, height, staffs, false, false);
        score = sharedEighths(score, prepared, source, width, height, staffs);
        return beamThroughHalf(score, prepared, source, width, height, staffs);
    }

    // A ledger line through a solid oval can give one head a spurious half value.
    // A true half cannot share an eighth's shaft, but opposing voices may overlap.
    private static ScorePageInterpretation sharedEighths(ScorePageInterpretation score, byte[] prepared,
            byte[] source, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() != 2 || score.notes().size() > 1024) return score;
        var notes = score.notes();
        List<ScoreNoteEvent> changes = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.unbeamedDurationBeats() != 2 || n.beamCount() != 0 || n.staffCount() != 2
                    || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()
                    || n.staffIndex() < 0 || n.staffIndex() >= staffs.size() || !ordinary(n)) continue;
            var region = score.measures().get(n.measureIndex());
            float gap = staffs.get(n.staffIndex()).gap();
            if (gap < 10 || gap > 30) continue;
            float px = x(region, n, w), py = n.pageY() * h;
            for (int j = Math.max(0, i - 6); j <= Math.min(notes.size() - 1, i + 6); j++) {
                var peer = notes.get(j);
                if (peer.measureIndex() != n.measureIndex() || peer.staffIndex() != n.staffIndex()
                        || peer.staffCount() != n.staffCount() || peer.beamCount() != 1
                        || peer.stemDirection() != n.stemDirection() || !ordinary(peer)
                        || Math.abs(x(region, peer, w) - px) > .2f * gap) continue;
                float other = peer.pageY() * h;
                if (!solidOnShaft(prepared, w, h, px, py, other, gap, n.stemDirection())
                        || !solidOnShaft(source, w, h, px, py, other, gap, n.stemDirection())) continue;
                if (changes == null) changes = new ArrayList<>(notes);
                changes.set(i, n.withBeamAndStem(1, n.stemDirection(), 0));
                break;
            }
        }
        return changes == null ? score : score.withNotes(changes, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    // A worn patch in a filled oval can mimic a half note. An unbroken beam
    // joined to both shafts fixes its value independently of the head fill.
    private static ScorePageInterpretation beamThroughHalf(ScorePageInterpretation page,
            byte[] prepared, byte[] source, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() < 3 || page.notes().size() > 1024) return page;
        var notes = page.notes();
        List<ScoreNoteEvent> changed = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size() || n.staffIndex() < 0 || n.staffIndex() >= staffs.size()
                    || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()
                    || n.unbeamedDurationBeats() != 2 || n.beamCount() != 0 || !ordinary(n)) continue;
            var bar = page.measures().get(n.measureIndex());
            float gap = staffs.get(n.staffIndex()).gap();
            if (!(gap >= 10 && gap <= 32)) continue;
            var line = new ArrayList<ScoreNoteEvent>();
            for (var peer : notes)
                if (peer.measureIndex() == n.measureIndex() && peer.staffIndex() == n.staffIndex()) line.add(peer);
            if (line.size() < 5 || line.size() > 16 || line.stream().anyMatch(p -> p != n
                    && (!ordinary(p) || p.beamCount() != 1 || p.stemDirection() != n.stemDirection()))) continue;
            line.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            int pos = line.indexOf(n);
            if (pos <= 0 || pos + 1 == line.size()) continue;
            float px = x(bar, n, w), py = n.pageY() * h;
            var left = line.get(pos - 1);
            var right = line.get(pos + 1);
            if (Math.abs(x(bar, left, w) + x(bar, right, w) - 2 * px) > gap * .45f) continue;
            for (var peer : List.of(left, right)) {
                float qx = x(bar, peer, w), qy = peer.pageY() * h;
                if (!joinedShafts(source, w, h, px, py, qx, qy, gap, n.stemDirection())
                        || !joinedShafts(prepared, w, h, px, py, qx, qy, gap, n.stemDirection())) continue;
                if (changed == null) changed = new ArrayList<>(notes);
                changed.set(i, n.withBeamAndStem(1, n.stemDirection(), 0));
                break;
            }
        }
        return changed == null ? page : page.withNotes(changed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    static boolean joinedShafts(byte[] ink, int w, int h, float x, float y, float qx, float qy, float gap, int dir) {
        if (Math.abs(x - qx) < 1.45f * gap || Math.abs(x - qx) > 4 * gap) return false;
        float level = dir > 0 ? Math.min(y, qy) : Math.max(y, qy);
        int rows = 0;
        for (int i = Math.round(2.4f * gap); i <= 4.3f * gap; i++) {
            int at = Math.round(level) - i * dir;
            if (at < 0 || at >= h) return false;
            int left = Math.round(Math.min(x, qx) + dir * gap * .55f), right = Math.round(Math.max(x, qx) + dir * gap * .55f);
            if (left < 0 || right >= w) return false;
            int dark = 0;
            for (int col = left; col <= right; col++) if ((ink[at * w + col] & 255) < 160) dark++;
            if (dark < .91f * (right - left + 1)) rows = 0;
            else if (++rows >= .36f * gap)
                return DottedOpenChordInk.stem(ink, w, h, x, Math.min(y, at), Math.max(y, at), gap, dir) >= 0
                        && DottedOpenChordInk.stem(ink, w, h, qx, Math.min(qy, at), Math.max(qy, at), gap, dir) >= 0;
        }
        return false;
    }

    private static boolean ordinary(ScoreNoteEvent n) {
        return n.stemDirection() != 0 && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.augmentationDots() == 0
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.tupletDivisor() == 1
                && !n.crossStaffBeam() && !ScoreNoteTiming.grace(n);
    }

    static boolean solidOnShaft(byte[] ink, int w, int h, float x, float y, float other, float gap, int dir) {
        float top = Math.min(y, other), bottom = Math.max(y, other);
        if (bottom - top < .8f * gap || bottom - top > 4.5f * gap
                || !FilledSparseBeamHead.completeInterior(ink, w, h, x, y, gap)) return false;
        if (dir > 0) top -= gap * 1.5f;
        else bottom += gap * 1.5f;
        return DottedOpenChordInk.stem(ink, w, h, x, top, bottom, gap, dir) >= 0;
    }

    // Revisit dyads after late head restorations in the opposite part.
    static ScorePageInterpretation pairedDyads(ScorePageInterpretation score, byte[] prepared, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs, int physicalPage) {
        if (staffs.size() != 2 || prepared == null || source == null || prepared == source
                || prepared.length != (long) width * height || source.length != prepared.length
                || score.notes().size() > 1024 || score.notes().stream().filter(n -> candidate(n)
                        && n.unbeamedDurationBeats() == 2).limit(2).count() < 2) return score;
        return recover(score, prepared, source, width, height, staffs, true, physicalPage == 0);
    }

    private static ScorePageInterpretation recover(ScorePageInterpretation score, byte[] prepared, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs, boolean paired, boolean firstPage) {
        var notes = score.notes();
        List<ScoreNoteEvent> changed = null;
        for (int bar = 0; bar < score.measures().size(); bar++) {
            var region = score.measures().get(bar);
            for (var staff : staffs) {
                float gap = staff.gap();
                if (gap < 12 || gap > 30 || (staff.top() + staff.bottom()) * .5f / height < region.top()
                        || (staff.top() + staff.bottom()) * .5f / height > region.bottom()) continue;
                var row = new ArrayList<Integer>();
                for (int i = 0; i < notes.size(); i++) {
                    var note = notes.get(i);
                    if (note.measureIndex() == bar && note.staffIndex() == staff.index()
                            && note.staffCount() == staff.count() && candidate(note)) row.add(i);
                }
                row.sort(Comparator.comparingDouble(i -> x(region, notes.get(i), width)));
                for (int first = 0; first < row.size();) {
                    float left = x(region, notes.get(row.get(first)), width);
                    int end = first + 1;
                    while (end < row.size() && x(region, notes.get(row.get(end)), width) - left <= gap * .75f) end++;
                    var chord = row.subList(first, end);
                    if (paired ? oppositeHalves(chord, notes, region, staff, prepared, source, width, height)
                            : chord.size() >= 2 && chord.size() <= 6
                            && chord.stream().anyMatch(i -> notes.get(i).unbeamedDurationBeats() == 2)
                            && chord.stream().anyMatch(i -> notes.get(i).unbeamedDurationBeats() != 2
                                    || notes.get(i).stemDirection() == 0)) {
                        var repaired = prove(chord, notes, region, staff, prepared, source, width, height, paired);
                        if (repaired != null) {
                            if (changed == null) changed = new ArrayList<>(notes);
                            for (int i = 0; i < chord.size(); i++) changed.set(chord.get(i), repaired.get(i));
                        }
                    }
                    first = end;
                }
            }
        }
        if (changed == null) return score;
        var recovered = score.withNotes(changed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
        if (paired) {
            if (firstPage) for (int i = 0; i < notes.size(); i++)
                if (notes.get(i).measureIndex() == 0 && notes.get(i) != changed.get(i)) return pairedOpening(recovered);
            return recovered;
        }
        return PrintedBarlineTies.apply(recovered, prepared, source, width, height, staffs);
    }

    private static boolean candidate(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() == 0 && note.tupletDivisor() == 1 && !note.crossStaffBeam()
                && !ScoreNoteTiming.grace(note) && note.augmentationDots() == 0
                && (note.unbeamedDurationBeats() == 1 || note.unbeamedDurationBeats() == 2
                        || note.unbeamedDurationBeats() == 4);
    }

    private static float x(MeasureRegion bar, ScoreNoteEvent note, int width) {
        return (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
    }

    // When a line bisects the hollow centers, verify the surviving pockets
    // independently on both rasters, with simultaneous halves in the other part.
    private static boolean oppositeHalves(List<Integer> chord, List<ScoreNoteEvent> notes, MeasureRegion region,
            PlayingTechniqueDetector.Staff staff, byte[] prepared, byte[] source, int width, int height) {
        if (staff.count() != 2 || chord.size() != 2) return false;
        var a = notes.get(chord.get(0));
        var b = notes.get(chord.get(1));
        float gap = staff.gap(), px = x(region, a, width);
        if (a.unbeamedDurationBeats() != 1 || b.unbeamedDurationBeats() != 1 || a.stemDirection() == 0
                || a.stemDirection() != b.stemDirection() || Math.abs(a.staffStep() - b.staffStep()) < 2
                || Math.abs(x(region, b, width) - px) > .5f * gap) return false;
        int halves = 0, stem = 0, other = 0;
        for (var n : notes) {
            if (n.measureIndex() != a.measureIndex() || n.staffCount() != 2 || n.staffIndex() == a.staffIndex()
                    || Math.abs(x(region, n, width) - px) > .5f * gap) continue;
            if (!candidate(n) || n.stemDirection() == 0) return false;
            if (n.unbeamedDurationBeats() == 1) {
                if (other != 0 && other != n.stemDirection()) return false;
                other = n.stemDirection();
                continue;
            }
            if (n.unbeamedDurationBeats() != 2 || stem != 0 && stem != n.stemDirection()) return false;
            stem = n.stemDirection();
            halves++;
        }
        if (halves < 2 || other == stem) return false;
        for (var n : List.of(a, b)) {
            int center = Math.round(x(region, n, width)), y = Math.round(n.pageY() * height);
            if (!splitPocket(prepared, width, height, center, y, gap)
                    || !splitPocket(source, width, height, center, y, gap)) return false;
        }
        return true;
    }

    static boolean splitPocket(byte[] gray, int width, int height, int x, int y, float gap) {
        int side = Math.round(.72f * gap), radius = Math.round(.35f * gap);
        if (x < side || x + side >= width || y < radius || y + radius >= height) return false;
        int lines = 0;
        for (int dy = -radius; dy <= radius; dy++) {
            int center = (y + dy) * width + x;
            int run = 0;
            for (int dx = -side; dx < side; dx++) {
                if ((gray[center + dx] & 255) >= 150) {
                    run++;
                    continue;
                }
                if (run >= gap * .15f && run <= gap * .55f && dx - run >= 2 - side
                        && Math.abs(dx - (run + 1) * .5f) <= gap * .38f
                        && (gray[center + dx - run - 2] & 255) < 150
                        && (gray[center + dx + 1] & 255) < 150) {
                    lines++;
                    break;
                }
                run = 0;
            }
        }
        return lines >= 2;
    }

    // An isolated mark between the staves at a recognized shared dynamic
    // cannot extend a short opening with a single half chord in each hand.
    private static ScorePageInterpretation pairedOpening(ScorePageInterpretation score) {
        if (score.measures().size() < 3 || score.firstMeasureNumber() > 1
                || score.meterChanges().stream().noneMatch(m -> m.measureIndex() == 0 && m.quarterBeats() == 4))
            return score;
        var first = score.measures().get(0);
        var next = score.measures().get(1);
        if (first.right() - first.left() > .7f * (next.right() - next.left())
                || !WrittenThreeBeatSpans.sameRow(first, next)) return score;
        var gaps = score.rests().stream().filter(r -> r.measureIndex() == 0).toList();
        if (gaps.size() != 1) return score;
        var gap = gaps.get(0);
        if (gap.staffCount() != 2 || gap.kind() != ScoreRestEvent.Kind.LITERAL || gap.durationBeats() != .5
                || score.dynamicChanges().stream().noneMatch(d -> d.measureIndex() == 0 && d.direction() == 0
                        && d.sharedStaffs() && Math.abs(d.positionInMeasure() - gap.positionInMeasure()) < .04))
            return score;
        int[] count = new int[2], direction = new int[2];
        float[] attack = new float[2];
        for (var n : score.notes()) {
            if (n.measureIndex() != 0) continue;
            int k = n.staffIndex();
            if (n.staffCount() != 2 || k < 0 || k > 1 || !candidate(n) || n.unbeamedDurationBeats() != 2
                    || n.stemDirection() == 0 || n.tiedFromPrevious() || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || n.positionInMeasure() < .35f
                    || Math.abs(n.positionInMeasure() - gap.positionInMeasure()) > .05
                    || (k == 0 ? gap.pageY() - n.pageY() : n.pageY() - gap.pageY()) < gap.pageHeight()) return score;
            if (count[k]++ > 0 && direction[k] != n.stemDirection()) return score;
            direction[k] = n.stemDirection();
            attack[k] += n.positionInMeasure();
        }
        if (count[0] < 2 || count[1] < 2) return score;
        var notes = new ArrayList<>(score.notes());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            int k = n.staffIndex();
            // An incoming shoulder has no predecessor before the opening pickup.
            if (n.measureIndex() == 0) notes.set(i, n.withPositionInMeasure(attack[k] / count[k])
                    .withBoundaryTies(n.boundaryTies() & ~3));
        }
        var removed = new java.util.BitSet();
        int index = score.rests().indexOf(gap);
        if (index >= score.clockContextSource().restCount() || score.clockContextSource().ownsRest(index, 0)) return score;
        removed.set(index);
        return score.withNotes(notes, IntStream.range(0, notes.size()).boxed().toList())
                .withRests(score.rests().stream().filter(r -> r != gap).toList()).withOpeningPickup(true)
                .withClockContextSource(score.clockContextSource().withoutRestAliases(removed));
    }



    private static List<ScoreNoteEvent> prove(List<Integer> chord, List<ScoreNoteEvent> notes, MeasureRegion region,
            PlayingTechniqueDetector.Staff staff, byte[] prepared, byte[] source, int width, int height, boolean paired) {
        float gap = staff.gap(), top = Float.POSITIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY;
        float mean = 0;
        int direction = 0, known = 0;
        var ys = new ArrayList<Float>();
        for (int index : chord) {
            var note = notes.get(index);
            float px = x(region, note, width), py = note.pageY() * height;
            top = Math.min(top, py);
            bottom = Math.max(bottom, py);
            mean += px;
            if (note.stemDirection() != 0) {
                if (direction != 0 && direction != note.stemDirection()) return null;
                direction = note.stemDirection();
                known++;
            }
            if (!paired && !FloatingTremoloPairs.pairedFloatingPocket(source, prepared, width, height,
                    Math.round(px), Math.round(py), gap)) return null;
            ys.add(py);
        }
        if (known < 2 || bottom - top < gap * .7f || bottom - top > gap * 6) return null;
        ys.sort(Float::compare);
        for (int i = 1; i < ys.size(); i++) if (ys.get(i) - ys.get(i - 1) < gap * .67f) return null;
        mean /= chord.size();
        float from = direction > 0 ? top - gap * 1.45f : top;
        float to = direction < 0 ? bottom + gap * 1.45f : bottom;
        int rawStem = DottedOpenChordInk.stem(source, width, height, mean, from, to, gap, direction);
        int preparedStem = DottedOpenChordInk.stem(prepared, width, height, mean, from, to, gap, direction);
        if (rawStem < 0 || preparedStem < 0 || Math.abs(rawStem - preparedStem) > gap * .18f) return null;
        var edits = new ArrayList<ScoreNoteEvent>();
        for (int index : chord) {
            var note = notes.get(index);
            float px = x(region, note, width), py = note.pageY() * height;
            if ((rawStem - px) * direction < gap * .12f || (rawStem - px) * direction > gap * 1.1f) return null;
            if (!paired && note.stemDirection() == 0 && note.unbeamedDurationBeats() == 4
                    && py == (direction < 0 ? top : bottom)
                    && detachedWhole(source, width, height, px, py, gap, rawStem, direction)
                    && detachedWhole(prepared, width, height, px, py, gap, preparedStem, direction))
                return null;
            var edited = note.withBeamDotsAndStem(0, 0, direction, 2);
            edits.add(edited);
        }
        return edits;
    }

    // A shared shaft may stop at the penultimate head. Require a broad hollow
    // rim on both sides away from the staff line and clear paper across the shaft.
    private static boolean detachedWhole(byte[] ink, int width, int height,
            float px, float py, float gap, int stem, int direction) {
        int x = Math.round(px), y = Math.round(py);
        int radius = Math.round(.83f * gap), reach = Math.round(.90f * gap);
        if (x < radius || x + radius >= width || y < reach || y + reach >= height
                || stem < 1 || stem + 1 >= width) return false;
        int left = 0, right = 0;
        for (int dy = Math.round(.12f * gap) + 1; dy <= Math.round(.40f * gap); dy++) {
            for (int row = y - dy; row <= y + dy; row += 2 * dy) {
                if ((ink[row * width + x - radius] & 255) < 155) left++;
                if ((ink[row * width + x + radius] & 255) < 155) right++;
            }
        }
        if (Math.min(left, right) < Math.round(.30f * gap)) return false;
        int clear = 0;
        for (int dy = Math.round(.33f * gap); dy <= reach; dy++) {
            int at = (y - direction * dy) * width + stem;
            if ((ink[at - 1] & 255) < 205 || (ink[at] & 255) < 205 || (ink[at + 1] & 255) < 205)
                clear = 0;
            else if (++clear >= Math.round(.20f * gap)) return true;
        }
        return false;
    }

    // Adjacent half notes are printed on opposite sides of their shaft.
    // Require a matching half in the other hand and an open counter on
    // both sides; never infer two attacks from a displaced second.
    private static ScorePageInterpretation splitSeconds(ScorePageInterpretation score, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs == null || staffs.size() != 2 || staffs.get(0).count() != 2 || staffs.get(1).count() != 2) return score;
        var notes = score.notes();
        List<ScoreNoteEvent> changed = null;
        for (int i = 0; i < notes.size(); i++) {
            var a = notes.get(i);
            if (a.staffCount() != 2 || a.staffIndex() < 0 || a.staffIndex() > 1
                    || a.measureIndex() < 0 || a.measureIndex() >= score.measures().size()
                    || a.positionInMeasure() > .25f || a.beamCount() < 1 || !simple(a)) continue;
            var bar = score.measures().get(a.measureIndex());
            float gap = staffs.get(a.staffIndex()).gap();
            if (!(gap >= 12 && gap <= 30)) continue;
            float ax = x(bar, a, width);
            var local = new ArrayList<Integer>();
            boolean anchor = false;
            for (int j = Math.max(0, i - 8); j < Math.min(notes.size(), i + 9); j++) {
                var n = notes.get(j);
                if (n.measureIndex() != a.measureIndex() || Math.abs(x(bar, n, width) - ax) > 2 * gap) continue;
                if (n.staffIndex() == a.staffIndex()) local.add(j);
                else if (n.unbeamedDurationBeats() == 2 && n.stemDirection() != 0 && simple(n)) anchor = true;
            }
            if (!anchor || local.size() < 2 || local.size() > 3 || local.get(0) != i) continue;
            var b = notes.get(local.get(1));
            if (!simple(b) || Math.abs(b.staffStep() - a.staffStep()) != 1) continue;
            float bx = x(bar, b, width);
            boolean shared = Math.abs(bx - ax) < .18f * gap;
            if (shared && (local.size() != 2 || a.stemDirection() * b.stemDirection() >= 0)
                    || !shared && (bx - ax < gap || bx - ax > 1.65 * gap)) continue;
            float stem = (ax + bx) * .5f;
            float ay = a.pageY() * height, by = b.pageY() * height;
            int direction = notes.get(local.get(local.size() - 1)).stemDirection();
            if (!shared && direction >= 0) continue;
            float low = Math.max(ay, by);
            float high = Math.min(ay, by);
            if (shared && DottedOpenChordInk.stem(source, width, height, stem - .65f * gap,
                    high - 2 * gap, high, gap, 1) < 0) continue;
            if (DottedOpenChordInk.stem(source, width, height, stem + .65f * gap, low, low + 2 * gap,
                    gap, -1) < 0 || !pocket(source, width, height, stem - .69f * gap, shared ? Math.min(ay, by) : ay, gap)
                    || !pocket(source, width, height, stem + .69f * gap, shared ? Math.max(ay, by) : by, gap)) continue;
            if (local.size() == 3) {
                var c = notes.get(local.get(2));
                if (!simple(c) || c.stemDirection() != direction || Math.abs(x(bar, c, width) - bx) > .35f * gap
                        || !pocket(source, width, height, x(bar, c, width), c.pageY() * height, gap)) continue;
            }
            if (changed == null) changed = new ArrayList<>(notes);
            for (int id : local) {
                var n = notes.get(id);
                changed.set(id, n.withBeamDotsAndStem(0, 0, shared ? n.stemDirection() : direction, 2));
            }
        }
        return changed == null ? score : score.withNotes(changed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean simple(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !ScoreNoteTiming.grace(n) && !n.crossStaffBeam() && n.augmentationDots() == 0
                && n.tupletDivisor() == 1 && !n.tiedFromPrevious() && n.articulations() == 0;
    }

    private static boolean pocket(byte[] ink, int w, int h, float cx, float cy, float gap) {
        int x = Math.round(cx), y = Math.round(cy), radius = Math.round(.33f * gap), flank = Math.round(.5f * gap);
        if (x < gap || x + gap >= w || y < gap || y + gap >= h) return false;
        int hits = 0, rows = 0;
        for (int dy = -radius; dy <= radius; dy++) {
            int count = 0;
            for (int dx = -radius; dx <= radius; dx++) {
                int index = (y + dy) * w + x + dx;
                if ((ink[index] & 255) > 160 && (ink[index - flank] & 255) < 150
                        && (ink[index + flank] & 255) < 150) count++;
            }
            hits += count;
            if (count >= 2) rows++;
        }
        return rows >= 2 && hits >= Math.max(5, gap * gap * .015f);
    }


}
