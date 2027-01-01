// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.stream.IntStream;

/** Separated, vertically aligned augmentation dots can independently prove a shared open-note chord value. */
final class DottedOpenChordInk {
    private record Dot(float x, float y) {}
    private record Profile(int measure, int staff, int count, float distance) {}

    private DottedOpenChordInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] prepared, byte[] source, int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (prepared == null || source == null || prepared.length != (long) width * height
                || source.length != prepared.length) return score;
        score = releaseDotColumn(score, prepared, source, width, height, staffs);
        score = sharedDots(score, prepared, source, width, height, staffs);
        score = ensembleDot(score, prepared, source, width, height, staffs);
        var notes = score.notes();
        List<ScoreNoteEvent> changed = null;
        var measures = score.measures();
        var profiles = new ArrayList<Profile>();
        var meter = inherited;
        int next = 0;
        for (int bar = 0; bar < score.measures().size(); bar++) {
            while (next < score.meterChanges().size() && score.meterChanges().get(next).measureIndex() <= bar)
                meter = score.meterChanges().get(next++);
            if (bar == 0 && score.openingPickup()) continue;
            if (meter != null && meter.numerator() == 3 && meter.denominator() == 8) {
                int i = heldQuarter(score, bar, prepared, source, width, height, staffs);
                if (i >= 0) {
                    if (changed == null) changed = new ArrayList<>(notes);
                    changed.set(i, notes.get(i).withBeamDotsAndStem(0, 1, notes.get(i).stemDirection(), 1));
                }
                continue;
            }
            if ((score.meterChanges().isEmpty() || meter != null && meter.quarterBeats() == 3) && staffs.size() == 2
                    && staffs.get(1).count() == 2 && staffs.get(1).index() == 1
                    && measures.get(bar).cadenceQuarterBeats() == 0) {
                int index = heldBass(score, bar, prepared, source, width, height, staffs.get(1).gap());
                if (index >= 0) {
                    if (changed == null) changed = new ArrayList<>(notes);
                    changed.set(index, notes.get(index).withBeamDotsAndStem(0, 1, -1, 2));
                }
            }
            // A dotted half on the other voice establishes space for three beats
            // before the first printed change, even without an inherited meter.
            if (meter == null) {
                if (bar != 0 || score.meterChanges().isEmpty() || score.meterChanges().get(0).measureIndex() != 1
                        || notes.stream().noneMatch(n -> n.measureIndex() == 0 && n.staffCount() == 2
                                && n.positionInMeasure() <= .16 && n.unbeamedDurationBeats() == 2
                                && n.augmentationDots() == 1 && n.beamCount() == 0)) continue;
            } else if (meter.quarterBeats() < 3) continue;
            var region = score.measures().get(bar);
            for (var staff : staffs) {
                float g = staff.gap();
                if (g < 8 || g > 32 || (staff.top() + staff.bottom()) * .5f / height < region.top()
                        || (staff.top() + staff.bottom()) * .5f / height > region.bottom()) continue;
                var row = new ArrayList<Integer>();
                for (int i = 0; i < notes.size(); i++) {
                    var n = notes.get(i);
                    if (n.measureIndex() == bar && n.staffIndex() == staff.index() && n.staffCount() == staff.count()
                            && candidate(n)) row.add(i);
                }
                row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
                for (int start = 0; start < row.size();) {
                    var first = notes.get(row.get(start));
                    float x = x(region, first, width);
                    int end = start + 1;
                    while (end < row.size()) {
                        var n = notes.get(row.get(end));
                        if (n.stemDirection() != first.stemDirection() || x(region, n, width) - x > g * .38f) break;
                        end++;
                    }
                    var chord = row.subList(start, end);
                    if (chord.size() >= 2 && chord.size() <= 6) {
                        // A hollow head inside a chord can pick up a spurious flag from the adjacent voice.
                        var stack = extend(chord, notes, region, g, prepared, source, width, height);
                        float distance = prove(stack, notes, region, g, prepared, source, width, height);
                        if (stack != chord && !Float.isFinite(distance)) {
                            stack = chord;
                            distance = prove(stack, notes, region, g, prepared, source, width, height);
                        }
                        if (Float.isFinite(distance)) {
                            if (stack != chord || chord.stream().anyMatch(i -> notes.get(i).augmentationDots() == 0)) {
                                if (changed == null) changed = new ArrayList<>(notes);
                                for (int i : stack) changed.set(i, notes.get(i).withBeamDotsAndStem(0, 1, notes.get(i).stemDirection(), 2));
                            }
                            profiles.add(new Profile(bar, staff.index(), staff.count(), distance));
                        }
                    }
                    start = end;
                }
            }
        }
        if (profiles.isEmpty() && changed == null) return score;
        for (int i = 0; i < notes.size(); i++) {
            var note = changed == null ? notes.get(i) : changed.get(i);
            if (!candidate(note) || note.augmentationDots() != 0) continue;
            int bar = note.measureIndex();
            if (bar < 0 || bar >= score.measures().size()) continue;
            var region = score.measures().get(bar);
            var profile = profiles.stream().filter(e -> e.staff() == note.staffIndex() && e.count() == note.staffCount()
                    && Math.abs(e.measure() - bar) == 1
                    && Math.abs(measures.get(e.measure()).top() - region.top()) < .025f).findFirst().orElse(null);
            if (profile == null) continue;
            var staff = staffs.stream().filter(e -> e.index() == note.staffIndex() && e.count() == note.staffCount()
                    && (e.top() + e.bottom()) * .5f / height > region.top()
                    && (e.top() + e.bottom()) * .5f / height < region.bottom()).findFirst().orElse(null);
            if (staff == null || staff.gap() < 8 || staff.gap() > 32) continue;
            float g = staff.gap(), px = x(region, note, width), py = note.pageY() * height;
            if (notes.stream().anyMatch(other -> other != note && candidate(other)
                    && other.measureIndex() == bar && other.staffIndex() == note.staffIndex()
                    && other.stemDirection() == note.stemDirection()
                    && Math.abs(x(region, other, width) - px) <= g * .38f)) continue;
            var match = pairedDot(prepared, source, width, height, px, py, g, region.right() * width);
            if (match == null || Math.abs((match.x() - px) / g - profile.distance()) > .60f) continue;
            int dir = note.stemDirection();
            float top = dir > 0 ? py - g * 2.2f : py, bottom = dir > 0 ? py : py + g * 2.2f;
            int rawStem = stem(source, width, height, px, top, bottom, g, dir);
            int preparedStem = stem(prepared, width, height, px, top, bottom, g, dir);
            if (rawStem < 0 || preparedStem < 0 || Math.abs(rawStem - preparedStem) > g * .2f) continue;
            if (notes.stream().anyMatch(other -> other != note
                    && other.measureIndex() == bar && other.staffIndex() == note.staffIndex()
                    && Math.abs(x(region, other, width) - px) <= g * .7f
                    && Math.abs(other.pageY() * height - match.y()) < g * .65f)) continue;
            if (changed == null) changed = new ArrayList<>(notes);
            changed.set(i, note.withBeamDotsAndStem(0, 1, dir, 2));
        }
        return changed == null ? score : score.withNotes(changed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    // Repeated dots in successive spaces can form a false head when one
    // touches a rule. Require a mark for every head on the same shaft.
    private static ScorePageInterpretation releaseDotColumn(ScorePageInterpretation score,
            byte[] prepared, byte[] source, int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        if (notes.size() < 4 || notes.size() > 1024) return score;
        ArrayList<ScoreNoteEvent> changed = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.stemDirection() != 0 || n.beamCount() != 0
                    || n.unbeamedDurationBeats() != 1 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || ScoreNoteTiming.grace(n) || changed != null && changed.get(i) != n) continue;
            var bar = score.measures().get(n.measureIndex());
            float cx = x(bar, n, width), cy = n.pageY() * height;
            float gap = 0;
            for (var staff : staffs) {
                if (n.staffIndex() != staff.index() || n.staffCount() != staff.count()
                        || cy < staff.top() || cy > staff.bottom()) continue;
                gap = staff.gap();
                break;
            }
            if (!(gap >= 9 && gap <= 36)) continue;
            var chord = new ArrayList<Integer>();
            boolean samePitch = false;
            int quarters = 0, dir = 0;
            float firstX = 0, top = height, bottom = 0;
            for (int j = 0; j < notes.size(); j++) {
                var a = notes.get(j);
                if (i == j || a.measureIndex() != n.measureIndex() || a.staffIndex() != n.staffIndex()) continue;
                float px = x(bar, a, width), dx = cx - px;
                if (dx < -gap || dx > 3.65f * gap) continue;
                if (dx < 1.4f * gap || !chord.isEmpty() && Math.abs(firstX - px) > .32f * gap
                        || a.kind() != ScoreNoteEvent.Kind.PITCHED || a.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || a.crossStaffBeam() || a.tiedFromPrevious() || a.boundaryTies() != 0
                        || a.augmentationDots() != 0 || a.tupletDivisor() != 1 || a.leadingRestBeats() != 0
                        || a.followingRestBeats() != 0 || ScoreNoteTiming.grace(a)
                        || a.beamCount() > 1 || a.beamCount() == 0 && a.unbeamedDurationBeats() != 1
                        || a.stemDirection() != 0 && dir * a.stemDirection() < 0
                        || changed != null && changed.get(j) != a) {
                    chord.clear();
                    break;
                }
                if (chord.isEmpty()) firstX = px;
                if (a.stemDirection() != 0) dir = a.stemDirection();
                if (a.beamCount() == 0) quarters++;
                samePitch |= n.staffStep() == a.staffStep();
                top = Math.min(top, a.pageY() * height);
                bottom = Math.max(bottom, a.pageY() * height);
                chord.add(j);
            }
            if (!samePitch || chord.size() < 3 || quarters * 2 <= chord.size() || dir == 0) continue;
            int raw = stem(source, width, height, firstX, top, bottom, gap, dir);
            int clean = stem(prepared, width, height, firstX, top, bottom, gap, dir);
            if (raw < 0 || clean < 0 || Math.abs(raw - clean) > .2f * gap) continue;
            var steps = new HashSet<Integer>();
            for (int j : chord) {
                var a = notes.get(j);
                float y = a.pageY() * height;
                if ((a.staffStep() & 1) == 0 || !spaceDot(source, width, height, cx, y, gap)
                        || !spaceDot(prepared, width, height, cx, y, gap)) break;
                steps.add(a.staffStep());
            }
            if (steps.size() != chord.size()) continue;
            if (changed == null) changed = new ArrayList<>(notes);
            changed.set(i, null);
            for (int j : chord) changed.set(j, notes.get(j).withBeamDotsAndStem(0, 1, dir, 1));
        }
        if (changed == null) return score;
        var keep = new ArrayList<Integer>();
        for (int i = 0; i < changed.size(); i++) if (changed.get(i) != null) keep.add(i);
        changed.removeIf(java.util.Objects::isNull);
        return score.withNotes(changed, keep)
                .withClockContextSource(score.clockContextSource().afterNoteInsertions(keep));
    }

    // A stem through two dotted heads rules out an isolated flag on the lower head.
    // For open heads, also verify that each has its own dot in the same column.
    private static ScorePageInterpretation sharedDots(ScorePageInterpretation score,
            byte[] prepared, byte[] source, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        List<ScoreNoteEvent> changed = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2 || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) continue;
            boolean open = candidate(n) && n.augmentationDots() == 0 && n.positionInMeasure() < .2f;
            if (!open && !(n.beamCount() == 1 && n.stemDirection() == 0 && n.augmentationDots() == 1
                    && n.unbeamedDurationBeats() == 0 && regular(n))) continue;
            var bar = score.measures().get(n.measureIndex());
            float gap = 0;
            for (var staff : staffs) {
                float cy = (staff.top() + staff.bottom()) * .5f / h;
                if (staff.count() == n.staffCount() && staff.index() == n.staffIndex()
                        && cy >= bar.top() && cy <= bar.bottom()) { gap = staff.gap(); break; }
            }
            if (gap < 8 || gap > 32) continue;
            float px = x(bar, n, w), py = n.pageY() * h;
            for (var other : notes) {
                if (other.measureIndex() != n.measureIndex() || other.staffIndex() != n.staffIndex()
                        || other.staffCount() != n.staffCount() || other.augmentationDots() != 1) continue;
                int dir = other.stemDirection();
                if (open ? !candidate(other) || dir != n.stemDirection()
                        : dir != 1 || other.beamCount() != 0 || other.unbeamedDurationBeats() != 1
                        || other.staffStep() <= n.staffStep() || !regular(other)) continue;
                float qx = x(bar, other, w), qy = other.pageY() * h;
                float top = Math.min(py, qy), bottom = Math.max(py, qy);
                if (Math.abs(qx - px) > .22f * gap || bottom - top < .8f * gap || bottom - top > 5f * gap) continue;
                int shaft = stem(source, w, h, px, top, bottom, gap, dir);
                int clean = stem(prepared, w, h, px, top, bottom, gap, dir);
                if (shaft < 0 || clean < 0 || Math.abs(shaft - clean) > gap * .2f) continue;
                if (open && !separateDots(prepared, source, w, h, px, py, qy, n, other, gap)) continue;
                if (changed == null) changed = new ArrayList<>(notes);
                changed.set(i, n.withBeamDotsAndStem(0, 1, dir, other.unbeamedDurationBeats()));
                break;
            }
        }
        return changed == null ? score : score.withNotes(changed, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    private static boolean regular(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.tupletDivisor() == 1 && !n.crossStaffBeam() && !ScoreNoteTiming.grace(n);
    }

    // A flag touching the upper dot of a dotted dyad can look like a
    // quarter rest. Require two already dotted eighths on the same shaft
    // and the two separate space dots in both rasters.
    static boolean dottedFlagOwnsRest(ScoreRestEvent rest, List<ScoreNoteEvent> notes,
            MeasureRegion bar, byte[] prepared, byte[] source, int w, int h) {
        float rx = (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())) * w;
        float ry = rest.pageY() * h;
        ScoreNoteEvent a = null, b = null;
        for (var n : notes) {
            if (n.measureIndex() != rest.measureIndex() || n.staffIndex() != rest.staffIndex()
                    || n.staffCount() != rest.staffCount()) continue;
            float dx = rx - x(bar, n, w);
            if (dx <= 0 || dx >= .7f * rest.pageHeight() * h) continue;
            if (!regular(n) || n.beamCount() != 1 || n.augmentationDots() != 1
                    || n.stemDirection() < 0 || b != null) return false;
            if (a == null) a = n;
            else b = n;
        }
        if (b == null) return false;
        float top = Math.min(a.pageY(), b.pageY()) * h, bottom = Math.max(a.pageY(), b.pageY()) * h;
        int steps = Math.abs(a.staffStep() - b.staffStep());
        if (steps < 2 || steps > 8) return false;
        float gap = 2 * (bottom - top) / steps;
        float px = x(bar, a, w);
        if (!(gap >= 10 && gap <= 32 && Math.abs(px - x(bar, b, w)) < .18f * gap
                && rx - px >= .9f * gap && rx - px <= 1.55f * gap
                && Math.abs(ry - top) < .8f * gap
                && rest.pageHeight() * h >= 2 * gap && rest.pageHeight() * h <= 3 * gap)) return false;
        int shaft = stem(source, w, h, px, top - 1.5f * gap, bottom, gap, 1, 175);
        int clean = stem(prepared, w, h, px, top - 1.5f * gap, bottom, gap, 1);
        return shaft >= 0 && clean >= 0 && Math.abs(clean - shaft) < .2f * gap
                && (a.staffStep() & 1) == 0 && (b.staffStep() & 1) == 0
                && joinedFlagDots(prepared, source, w, h, px, top, bottom, gap);
    }

    // The upper dot can meet the returning flag on its right. Check its
    // vertical extent directly above an isolated lower dot in both images.
    private static boolean joinedFlagDots(byte[] prepared, byte[] source, int w, int h, float x,
            float top, float bottom, float gap) {
        for (int dx = Math.round(gap); dx <= 1.4f * gap; dx++) {
            float px = x + dx;
            if (spaceDot(prepared, w, h, px, bottom - .5f * gap, gap)
                    && spaceDot(source, w, h, px, bottom - .5f * gap, gap)
                    && verticalDot(prepared, w, h, px, top - .5f * gap, gap)
                    && verticalDot(source, w, h, px, top - .5f * gap, gap)) return true;
        }
        return false;
    }

    private static boolean verticalDot(byte[] ink, int w, int h, float x, float y, float gap) {
        int left = Math.round(x - .1f * gap), right = Math.round(x + .1f * gap);
        int top = Math.round(y - .36f * gap), bottom = Math.round(y + .36f * gap);
        if (left < 0 || right >= w || top < 0 || bottom >= h) return false;
        int good = 0;
        for (int col = left; col <= right; col++) {
            int start = top, end = bottom;
            while (start <= end && (ink[start*w+col] & 255) >= 160) start++;
            while (end >= start && (ink[end*w+col] & 255) >= 160) end--;
            if (start > top && end < bottom && end - start + 1 >= .22f * gap
                    && end - start + 1 <= .50f * gap && Math.abs((start + end) * .5f - y) <= .14f * gap
                    && (ink[Math.round(y) * w + col] & 255) < 160) good++;
        }
        return good >= .15f * gap;
    }

    private static boolean separateDots(byte[] prepared, byte[] source, int w, int h, float x, float py, float qy,
            ScoreNoteEvent n, ScoreNoteEvent other, float gap) {
        for (int side = -1; side <= 1; side += 2) {
            float a = py + (n.staffStep() % 2 == 0 ? side * .5f * gap : side * .15f * gap);
            float b = qy + (other.staffStep() % 2 == 0 ? side * .5f * gap : side * .15f * gap);
            if (Math.abs(a - b) < .65f * gap) continue;
            for (int dx = Math.round(gap); dx <= 2.2f * gap; dx++) {
                if (!spaceDot(prepared, w, h, x + dx, a, gap) || !spaceDot(source, w, h, x + dx, a, gap))
                    continue;
                int reach = Math.round(.24f * gap);
                for (int col = dx - reach; col <= dx + reach; col++)
                    if (spaceDot(prepared, w, h, x + col, b, gap) && spaceDot(source, w, h, x + col, b, gap))
                        return true;
            }
        }
        return false;
    }


    // A dot touching a rule may be absorbed by it. Only complete a quarter
    // when another part supplies the three adjacent eighth-note intervals.
    private static ScorePageInterpretation ensembleDot(ScorePageInterpretation page, byte[] prepared,
            byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (staffs.size() < 3 || notes.size() > 1024) return page;
        List<ScoreNoteEvent> edits = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size() || n.staffIndex() < 0 || n.staffIndex() >= staffs.size()
                    || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()
                    || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 || n.augmentationDots() != 0
                    || n.stemDirection() == 0 || n.positionInMeasure() > .22f || n.followingRestBeats() != 0
                    || n.tupletDivisor() != 1 || n.staffStep() % 2 == 0 || !regular(n)) continue;
            float g = staffs.get(n.staffIndex()).gap();
            if (g < 10 || g > 30) continue;
            var bar = page.measures().get(n.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            if (!threeIntervals(notes, n, span, g)) continue;
            float x = x(bar, n, w), y = n.pageY() * h;
            for (int dx = Math.round(g); dx <= 2.25f * g; dx++) {
                if (!spaceDot(raw, w, h, x + dx, y, g) || !spaceDot(prepared, w, h, x + dx, y, g)) continue;
                if (edits == null) edits = new ArrayList<>(notes);
                edits.set(i, n.withBeamDotsAndStem(0, 1, n.stemDirection(), 1));
                break;
            }
        }
        return edits == null ? page : page.withNotes(edits, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    static boolean threeIntervals(List<ScoreNoteEvent> notes, ScoreNoteEvent n, float span, float gap) {
        ScoreNoteEvent next = null;
        for (var peer : notes) {
            if (peer == n || peer.measureIndex() != n.measureIndex() || peer.staffIndex() != n.staffIndex()) continue;
            if (peer.positionInMeasure() <= n.positionInMeasure()) return false;
            if (next == null || peer.positionInMeasure() < next.positionInMeasure()) next = peer;
        }
        if (next == null || next.beamCount() != 1 || next.augmentationDots() != 0 || !regular(next)) return false;
        float stride = (next.positionInMeasure() - n.positionInMeasure()) * span / 3;
        if (stride < 1.5f * gap || stride > 5 * gap) return false;
        int[] mask = new int[n.staffCount()];
        for (var peer : notes) {
            int staff = peer.staffIndex();
            if (peer.measureIndex() != n.measureIndex() || staff < 0 || staff >= mask.length || staff == n.staffIndex()
                    || peer.beamCount() != 1 || peer.augmentationDots() != 0 || !regular(peer)) continue;
            float dx = (peer.positionInMeasure() - n.positionInMeasure()) * span;
            int pulse = Math.round(dx / stride);
            if (pulse < 0 || pulse > 4 || Math.abs(dx - pulse * stride) > .42f * gap) continue;
            mask[staff] |= 1 << pulse;
            if (mask[staff] == 31) return true;
        }
        return false;
    }

    private static boolean spaceDot(byte[] g, int w, int h, float x, float y, float gap) {
        int cx = Math.round(x), cy = Math.round(y), radius = Math.round(gap * .35f);
        if (cx < radius || cy < radius || cx + radius >= w || cy + radius >= h) return false;
        int good = 0;
        for (int dy = -radius; dy <= radius; dy++) {
            int left = 1, right = -1;
            for (int dx = 0; dx >= -radius && (g[(cy + dy) * w + cx + dx] & 255) < 160; dx--) left = dx;
            for (int dx = 0; dx <= radius && (g[(cy + dy) * w + cx + dx] & 255) < 160; dx++) right = dx;
            int length = right - left + 1;
            if (length >= .23f * gap && length <= .63f * gap && Math.abs(left + right) <= .30f * gap) good++;
        }
        return good >= .24f * gap;
    }

    // A down-stem bass below a moving line can lose both the aperture
    // and the dot when a ledger line crosses the middle of the head.
    private static int heldBass(ScorePageInterpretation score, int bar, byte[] prepared, byte[] source,
            int w, int h, float gap) {
        var notes = score.notes();
        if (!(gap >= 10 && gap <= 32)) return -1;
        int bass = -1, steps = 0;
        float last = -1;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != bar || n.staffIndex() != 1) continue;
            if (n.staffCount() != 2 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(n)) return -1;
            if (n.stemDirection() == -1) {
                if (bass >= 0 || n.positionInMeasure() > .18f || n.staffStep() > -2 || n.beamCount() != 0
                        || n.unbeamedDurationBeats() != 1 || n.augmentationDots() != 0 || n.tiedFromPrevious()
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.boundaryTies() != 0
                        || score.clockContextSource().ownsNote(i)) return -1;
                bass = i;
            } else {
                if (bass < 0 || n.staffStep() - notes.get(bass).staffStep() < 5
                        || n.positionInMeasure() <= notes.get(bass).positionInMeasure() + .06f) return -1;
                if (n.beamCount() == 1 && n.positionInMeasure() - last > .05f) {
                    steps++;
                    last = n.positionInMeasure();
                }
            }
        }
        if (bass < 0 || steps != 5 || last < .8f) return -1;
        var n = notes.get(bass);
        var region = score.measures().get(bar);
        int x = Math.round(x(region, n, w)), y = Math.round(n.pageY() * h);
        if (!ledgerPocket(source, w, h, x, y, gap)
                || !ledgerPocket(prepared, w, h, x, y, gap)
                || stem(source, w, h, x, y + .5f * gap, y + 1.9f * gap, gap, -1) < 0) return -1;
        var dot = pairedDot(prepared, source, w, h, x, y + gap * .4f, gap, region.right() * w,
                gap * .61f, 3.6f);
        return dot != null && dot.y() - y >= .20f * gap && dot.y() - y <= .90f * gap ? bass : -1;
    }

    private static boolean ledgerPocket(byte[] gray, int w, int h, int x, int y, float gap) {
        int radius = Math.round(gap);
        if (x < radius || y < radius || x + radius >= w || y + radius >= h) return false;
        int closed = 0;
        boolean line = false;
        for (int j = Math.round(-.25f * gap); j < .66f * gap; j++) {
            int center = (y + j) * w + x;
            if ((gray[center] & 255) < 150) {
                if (j < gap * .25f && (gray[center - radius] & 255) < 150
                        && (gray[center + radius] & 255) < 150) line = true;
                continue;
            }
            int a = 0, b = 0;
            while (a < radius && (gray[center - a] & 255) >= 150) a++;
            while (b < radius && (gray[center + b] & 255) >= 150) b++;
            if (a < radius && b < radius && a + b > .26f * gap && a + b <= gap) closed++;
        }
        return line && closed >= .18f * gap;
    }

    // A single held note in 3/8 can lose its dot when its staff is cropped.
    // Require a full independent rhythm and a detached dot on both rasters.
    private static int heldQuarter(ScorePageInterpretation score, int bar, byte[] prepared, byte[] source,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        var region = score.measures().get(bar);
        if (region.cadenceQuarterBeats() != 0) return -1;
        int index = -1;
        var line = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.measureIndex() != bar || n.staffIndex() < n.staffCount() - 2) continue;
            if (n.staffCount() < 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || ScoreNoteTiming.grace(n)
                    || n.followingRestBeats() != 0 || n.tiedFromPrevious() || n.boundaryTies() != 0) return -1;
            if (n.staffIndex() == n.staffCount() - 1) {
                if (index >= 0 || n.beamCount() != 0 || n.stemDirection() == 0 || n.unbeamedDurationBeats() != 1
                        || n.leadingRestBeats() != 0 || n.positionInMeasure() > .25) return -1;
                index = i;
            } else line.add(n);
        }
        if (index < 0 || line.size() < 3 || line.size() > 6) return -1;
        var held = score.notes().get(index);
        for (var r : score.rests())
            if (r.measureIndex() == bar && r.staffIndex() == held.staffIndex()) return -1;
        line.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        double end = line.get(0).leadingRestBeats();
        float previous = -1;
        for (var n : line) {
            if (n.staffCount() != held.staffCount() || n.beamCount() < 1 || n.beamCount() > 2
                    || n.positionInMeasure() - previous < .06 || previous >= 0 && n.leadingRestBeats() > 0)
                return -1;
            previous = n.positionInMeasure();
            end += ScoreNoteTiming.writtenDurationBeats(n);
        }
        if (end != 1.5) return -1;
        float px = x(region, held, width), py = held.pageY() * height;
        for (var staff : staffs) {
            float g = staff.gap();
            if (staff.index() != held.staffIndex() || staff.count() != held.staffCount() || g < 8 || g > 36
                    || py < staff.top() - 3 * g || py > staff.bottom() + 3 * g) continue;
            var dot = pairedDot(prepared, source, width, height, px, py, g,
                    region.right() * width, Math.round(.52f * g));
            if (dot != null && Math.abs(dot.y() - py) <= .25f * g && dot.x() - px <= 2.7f * g) return index;
        }
        return -1;
    }


    private static List<Integer> extend(List<Integer> chord, List<ScoreNoteEvent> notes, MeasureRegion bar,
            float gap, byte[] prepared, byte[] source, int width, int height) {
        if (chord.size() >= 6) return chord;
        var first = notes.get(chord.get(0));
        int extra = -1;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != first.measureIndex() || n.staffIndex() != first.staffIndex()
                    || n.staffCount() != first.staffCount() || n.stemDirection() != first.stemDirection()
                    || n.beamCount() != 1 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || Math.abs(x(bar, n, width) - x(bar, first, width)) > gap * .38f) continue;
            int px = Math.round(x(bar, n, width)), py = Math.round(n.pageY() * height);
            if (extra >= 0 || !hollow(prepared, width, height, px, py, gap)
                    || !hollow(source, width, height, px, py, gap)) return chord;
            extra = i;
        }
        if (extra < 0) return chord;
        var stack = new ArrayList<>(chord);
        stack.add(extra);
        return stack;
    }

    private static boolean hollow(byte[] image, int w, int h, int x, int y, float gap) {
        int side = Math.round(.7f * gap), radius = Math.round(.15f * gap);
        if (x < side || x + side >= w || y < radius || y + radius >= h) return false;
        int rows = 0;
        for (int row = y - radius; row <= y + radius; row++) {
            int center = row * w + x;
            boolean left = false, right = false, clear = true;
            for (int d = 0; d <= side; d++) {
                if (d <= radius) clear &= (image[center - d] & 255) >= 155 && (image[center + d] & 255) >= 155;
                else {
                    left |= (image[center - d] & 255) < 155;
                    right |= (image[center + d] & 255) < 155;
                }
            }
            if (clear && left && right) rows++;
        }
        return rows > radius;
    }

    private static boolean candidate(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.stemDirection() != 0 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 2
                && n.augmentationDots() <= 1 && n.tupletDivisor() == 1 && !n.crossStaffBeam() && !ScoreNoteTiming.grace(n);
    }

    private static float x(MeasureRegion bar, ScoreNoteEvent n, int width) {
        return (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * width;
    }

    static float prove(List<Integer> chord, List<ScoreNoteEvent> notes, MeasureRegion bar, float gap,
            byte[] prepared, byte[] source, int width, int height) {
        float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY, minY = minX, maxY = maxX;
        var distances = new HashSet<Integer>();
        for (int i : chord) {
            var n = notes.get(i); float px = x(bar, n, width), py = n.pageY() * height;
            minX = Math.min(minX, px); maxX = Math.max(maxX, px); minY = Math.min(minY, py); maxY = Math.max(maxY, py);
            if (!distances.add(n.staffStep())) return Float.NaN;
        }
        if (maxY - minY < gap * .7f || maxY - minY > gap * 5.5f) return Float.NaN;
        int direction = notes.get(chord.get(0)).stemDirection();
        float edge = direction > 0 ? maxX : minX;
        int rawStem = stem(source, width, height, edge, minY, maxY, gap, direction);
        int preparedStem = stem(prepared, width, height, edge, minY, maxY, gap, direction);
        if (rawStem < 0 || preparedStem < 0 || Math.abs(rawStem - preparedStem) > gap * .20f) return Float.NaN;
        var found = new ArrayList<Dot>();
        for (int i : chord) {
            var n = notes.get(i); float px = x(bar, n, width), py = n.pageY() * height;
            Dot match = pairedDot(prepared, source, width, height, px, py, gap, bar.right() * width,
                    .52f * gap, notes.get(chord.get(chord.size() - 1)).beamCount() == 1 ? 3.7f : 3.15f);
            if (match == null) return Float.NaN;
            final Dot owned = match;
            if (found.stream().anyMatch(d -> Math.abs(d.y() - owned.y()) < gap * .35f
                    || Math.abs(d.x() - owned.x()) > gap * .22f)) return Float.NaN;
            found.add(match);
        }
        float meanX = (float) chord.stream().mapToDouble(i -> x(bar, notes.get(i), width)).average().orElseThrow();
        return (float) found.stream().mapToDouble(d -> (d.x() - meanX) / gap).average().orElse(Double.NaN);
    }

    private static Dot pairedDot(byte[] prepared, byte[] source, int width, int height,
            float x, float y, float gap, float boundary) {
        return pairedDot(prepared, source, width, height, x, y, gap, boundary, .52f * gap);
    }

    private static Dot pairedDot(byte[] prepared, byte[] source, int width, int height,
            float x, float y, float gap, float boundary, float diameter) {
        return pairedDot(prepared, source, width, height, x, y, gap, boundary, diameter, 3.15f);
    }

    private static Dot pairedDot(byte[] prepared, byte[] source, int width, int height,
            float x, float y, float gap, float boundary, float diameter, float reach) {
        var original = dots(source, width, height, x, y, gap, boundary, diameter, reach);
        var other = dots(prepared, width, height, x, y, gap, boundary, diameter, reach);
        Dot match = null;
        for (var dot : original) if (other.stream().anyMatch(d -> Math.abs(d.x() - dot.x()) <= gap * .16f
                && Math.abs(d.y() - dot.y()) <= gap * .16f)) {
            if (match != null) return null;
            match = dot;
        }
        return match;
    }

    static int stem(byte[] gray, int width, int height, float x, float top, float bottom, float gap, int dir) {
        return stem(gray, width, height, x, top, bottom, gap, dir, 155);
    }

    private static int stem(byte[] gray, int width, int height, float x, float top, float bottom,
            float gap, int dir, int cutoff) {
        int a = Math.round(top), b = Math.round(bottom), best = -1, strongest = 0;
        if (a < 0 || b >= height || b <= a) return -1;
        for (int d = Math.round(gap * .25f); d <= Math.round(gap * .95f); d++) {
            int col = Math.round(x) + d * dir;
            if (col < 1 || col + 1 >= width) continue;
            int hits = 0;
            for (int y = a; y <= b; y++) if ((gray[y * width + col] & 255) < cutoff) hits++;
            if (hits > strongest) { strongest = hits; best = col; }
        }
        return strongest >= .72f * (b - a + 1) ? best : -1;
    }

    private static List<Dot> dots(byte[] gray, int width, int height, float x, float y,
            float gap, float boundary, float diameter, float reach) {
        int left = Math.max(0, Math.round(x + gap * 1.0f));
        int right = Math.min(width - 1, Math.min(Math.round(boundary - gap * .2f), Math.round(x + gap * reach)));
        int top = Math.max(0, Math.round(y - gap)), bottom = Math.min(height - 1, Math.round(y + gap));
        if (right <= left || bottom <= top) return List.of();
        var result = new ArrayList<Dot>();
        for (var c : RawNumeralComponents.captureLongWindow(gray, width, height, left, top, right, bottom, 160).components()) {
            int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
            if (w < gap * .12f || h < gap * .12f || w > diameter || h > diameter
                    || w < h * .65f || h < w * .65f || c.size() < w * h * .45f
                    || c.left <= left || c.right >= right || c.top <= top || c.bottom >= bottom
                    || Math.abs((c.top + c.bottom) * .5f - y) > gap * .72f) continue;
            result.add(new Dot((c.left + c.right) * .5f, (c.top + c.bottom) * .5f));
        }
        return result;
    }

    static boolean pairedSpaceDots(byte[] labels, byte[] gray, byte[] raw, int w, int h,
            float x, float top, float bottom, float g) {
        if (gray == null || raw == gray || raw == null || labels == null || gray.length != (long)w*h
                || labels.length != gray.length || raw.length != gray.length
                || !(g >= 9 && g <= 26 && x > 3*g && x+3*g < w && top > 3*g && bottom+3*g < h
                        && bottom-top >= .95f*g && bottom-top <= 3.05f*g)) return false;
        float first = spaceCore(labels,gray,raw,w,x,top,g);
        if (!Float.isFinite(first)) return false;
        float second = spaceCore(labels,gray,raw,w,x,bottom,g);
        if (!(Math.abs(first-second) <= .3f*g)) return false;
        int shaft = stem(gray,w,h,x,top,bottom+g,g,-1);
        int original = stem(raw,w,h,x,top,bottom+g,g,-1);
        if (shaft < 0 || original < 0 || Math.abs(shaft-original) > .2f*g
                || stem(gray,w,h,x,top-2.5f*g,top,g,1) >= 0
                || stem(gray,w,h,x,bottom+1.92f*g,bottom+2.8f*g,g,-1) >= 0) return false;
        // A printed downstem can end in a small ink pool. A real rail or
        // returning flag must extend to one side beyond the shaft.
        for (int side : new int[]{-1,1}) {
            for (int dx = Math.round(.57f*g); dx <= .86f*g; dx++) {
                int dark = 0;
                for (int row = Math.round(bottom+.75f*g); row <= bottom+2.45f*g; row++) {
                    int p = row*w+shaft+side*dx;
                    if ((gray[p]&255) < 135 && (raw[p]&255) < 130 && ++dark > .16f*g) return false;
                }
            }
        }
        return true;
    }

    // A dot can touch the oval or rule at its edge. Measure only the
    // symbol-labelled core inside the space against the adjacent paper.
    private static float spaceCore(byte[] labels, byte[] gray, byte[] raw, int w, float x, float y, float g) {
        int left = Math.round(x+.72f*g), right = Math.round(x+1.7f*g);
        int count = 0, sum = 0, rows = 0, min = right, max = left;
        for (int row = Math.round(y-.20f*g); row <= y+.20f*g; row++) {
            int start = row*w;
            int paper = Math.max(raw[start+right]&255, raw[start+right+2]&255);
            int before = count;
            for (int col = left; col < right; col++) {
                int p = start+col;
                if (labels[p] != OmrMeasurePostProcessor.SYMBOL || (gray[p]&255) >= 140
                        || (raw[p]&255) >= .8f*paper) continue;
                count++;
                sum += col-left;
                min = Math.min(min,col);
                max = Math.max(max,col);
            }
            if (count-before >= 2) rows++;
        }
        if (rows < .18f*g || count < .065f*g*g || count > .29f*g*g
                || max-min+1 < .25f*g || max-min+1 > .74f*g) return Float.NaN;
        return left + (float)sum/count;
    }

}
