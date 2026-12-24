// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

/** Optical confirmation for matching phrases on separate ensemble staves. */
final class ParallelClosingInk {
    private ParallelClosingInk() {}

    static ScorePageInterpretation apply(ScorePageInterpretation s, byte[] labels, byte[] raw, byte[] ink,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() < 3 || staffs.size() > 12 || labels == null || raw == null || ink == null
                || labels.length != (long) w * h || raw.length != labels.length || ink.length != labels.length
                || s.notes().size() < 5 || s.notes().size() > 512
                || s.meterChanges().stream().anyMatch(m -> m.quarterBeats() != 4)) return s;
        var notes = new ArrayList<>(s.notes());
        var owners = new ArrayList<>(IntStream.range(0, notes.size()).boxed().toList());
        var rows = new HashMap<Integer, HashMap<Integer, List<Integer>>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size() || n.staffIndex() < 0 || n.staffIndex() >= staffs.size()) return s;
            rows.computeIfAbsent(n.measureIndex(), k -> new HashMap<>())
                    .computeIfAbsent(n.staffIndex(), k -> new ArrayList<>()).add(i);
        }
        boolean changed = false;
        var add = new HashMap<Integer, ScoreNoteEvent>();
        var restAdditions = new ArrayList<ScoreRestEvent>();
        for (var entry : rows.entrySet()) {
            int m = entry.getKey();
            if (m < 0 || m >= s.measures().size() || m == 0 && s.openingPickup()) continue;
            var bar = s.measures().get(m);
            if (bar.cadenceQuarterBeats() != 0) continue;
            var parts = entry.getValue();
            for (var line : parts.values()) line.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            for (var line : parts.values()) {
                if (line.size() == 6) {
                    int id = line.get(3);
                    var n = notes.get(id);
                    var before = notes.get(line.get(1));
                    if (n.tupletDivisor() != 3 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                            && n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                            || n.staffStep() != before.staffStep()
                            || before.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP) continue;
                    float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w;
                    float gap = staffs.get(n.staffIndex()).gap();
                    boolean doubled = false;
                    for (var other : parts.values()) if (other.size() == line.size() && other != line) {
                        var parallel = notes.get(other.get(3));
                        var altered = notes.get(other.get(1));
                        if (parallel.tupletDivisor() == 3 && parallel.staffStep() == altered.staffStep()
                                && Math.abs(n.positionInMeasure() - parallel.positionInMeasure()) < .03
                                && Math.abs(before.positionInMeasure() - altered.positionInMeasure()) < .03
                                && altered.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                                && (parallel.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL
                                || natural(labels,raw,ink,w,h,(bar.left()+parallel.positionInMeasure()
                                        *(bar.right()-bar.left()))*w,parallel.pageY()*h,staffs.get(parallel.staffIndex()).gap())))
                            doubled = true;
                    }
                    if (doubled && natural(labels, raw, ink, w, h, x, n.pageY() * h, gap)) {
                        notes.set(id, n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL));
                        changed = true;
                    }
                    continue;
                }
                if (line.size() != 2 || !steps(notes, line)) continue;
                var a = notes.get(line.get(0));
                var b = notes.get(line.get(1));
                int direction = (b.staffStep() - a.staffStep()) / 2;
                float gap = staffs.get(a.staffIndex()).gap();
                if (gap < 8 || gap > 26 || Math.abs((a.pageY() - b.pageY()) * h - gap * direction) > .35f * gap)
                    continue;
                int literal = 0;
                for (var r : s.rests()) if (r.measureIndex() == m && r.staffIndex() == a.staffIndex()) {
                    if (r.positionInMeasure() < a.positionInMeasure() && r.durationBeats() == 1) literal++;
                    else { literal = -1; break; }
                }
                boolean missing = literal == 0 && a.leadingRestBeats() == 0;
                if (!missing && (literal != 1 || a.leadingRestBeats() != 1)) continue;
                for (var other : parts.values()) {
                    if (other.size() != 3 || !steps(notes, other)) continue;
                    var start = notes.get(other.get(0));
                    var mid = notes.get(other.get(1));
                    var end = notes.get(other.get(2));
                    if (Math.abs(start.positionInMeasure() - a.positionInMeasure()) > .03
                            || Math.abs(end.positionInMeasure() - b.positionInMeasure()) > .03
                            || mid.staffStep() - start.staffStep() != direction
                            || end.staffStep() - mid.staffStep() != direction) continue;
                    if (mid.positionInMeasure() - a.positionInMeasure() < .07
                            || b.positionInMeasure() - mid.positionInMeasure() < .07) continue;
                    float x = (bar.left() + mid.positionInMeasure() * (bar.right() - bar.left())) * w;
                    float y = (a.pageY() + b.pageY()) * h / 2;
                    int stem = DottedOpenChordInk.stem(ink, w, h, x, y - 2.6f * gap, y, gap, 1);
                    if (stem < 0 || x < gap || x + gap >= w || y < 3 * gap || y + gap >= h) continue;
                    int support = 0, dark = 0;
                    for (int cy = Math.round(y - gap * .45f); cy <= y + gap * .45f; cy++)
                        for (int cx = Math.round(x - gap * .55f); cx <= x + gap * .55f; cx++) {
                            if (labels[cy * w + cx] == 2) support++;
                            if ((ink[cy * w + cx] & 255) < 145) dark++;
                        }
                    if (support < .25 * gap * gap || dark < .28 * gap * gap) continue;
                    if (missing) {
                        var rest = alignedRest(s, a, start, bar, staffs.get(a.staffIndex()), ink, w, h);
                        if (rest == null || add.containsKey(line.get(1))) continue;
                        restAdditions.add(rest);
                        notes.set(line.get(0), a.withLeadingRest(1));
                    }
                    add.put(line.get(1), new ScoreNoteEvent(m, mid.positionInMeasure(), a.staffStep() + direction,
                            a.staffIndex(), a.staffCount(), y / h, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                            .withClef(a.clefBottomDiatonic()).withStemDirection(1));
                }
            }
        }
        if (!changed && add.isEmpty()) return s;
        for (int i = notes.size() - 1; i >= 0; i--) if (add.containsKey(i)) {
            notes.add(i, add.get(i));
            owners.add(i, -1);
        }
        var result = s.withNotes(notes, owners);
        var clock = s.clockContextSource().afterNoteInsertions(owners);
        if (restAdditions.isEmpty()) return result.withClockContextSource(clock);
        var rests = new ArrayList<>(s.rests());
        rests.addAll(restAdditions);
        return result.withRests(rests).withClockContextSource(clock.withRestCount(rests.size()));
    }


    // Distinct verticals with opposite exposed tips and two dense crossbars
    // separate a narrow natural from the flat suggested by the detector.
    static boolean natural(byte[] labels, byte[] raw, byte[] ink, int w, int h, float x, float y, float gap) {
        if (gap < 9 || gap > 26 || x < gap * 2 || x >= w || y < gap * 2 || y + gap * 2 >= h) return false;
        for (int l = Math.round(x - 1.6f * gap); l <= x - 1.2f * gap; l++) {
            for (int r = Math.round(l + gap * .4f); r <= l + gap * .65f && r < x - gap * .7f; r++) {
                int left = 0, right = 0, shafts = 0, top = 0, bottom = 0, open = 0;
                for (int j = Math.round(y - 1.45f * gap); j <= y + 1.45f * gap; j++) {
                    int a = j * w + l, b = j * w + r;
                    boolean first = (ink[a] & 255) < 160 && (raw[a] & 255) < 180;
                    boolean second = (ink[b] & 255) < 160 && (raw[b] & 255) < 180;
                    if (j < y - gap) {
                        if (first && !second) left++;
                    } else if (j > y + gap) {
                        if (second && !first) right++;
                    } else if (first && second) {
                        if (labels[a] == 3 || labels[b] == 3) shafts++;
                        int count = 0;
                        for (int i = a + 1; i < b; i++) if ((ink[i] & 255) < 160) count++;
                        if (count == r - l - 1) {
                            if (j < y - gap * .25f) top++;
                            if (j > y + gap * .20f) bottom++;
                        } else if (Math.abs(j - y) < .4 * gap && count <= (r - l) / 2) open++;
                    }
                }
                if (left >= .19 * gap && right >= .19 * gap && shafts >= 1.1 * gap
                        && top >= .18 * gap && bottom >= .18 * gap && open >= .15 * gap) return true;
            }
        }
        return false;
    }

    // The two parallel lines can share a quarter rest even when one glyph
    // was not segmented. Require the same rest body at the same column.
    private static ScoreRestEvent alignedRest(ScorePageInterpretation page, ScoreNoteEvent first,
            ScoreNoteEvent peer, MeasureRegion bar, PlayingTechniqueDetector.Staff staff, byte[] gray, int w, int h) {
        int r = Math.round(staff.gap());
        if (r < 8 || r > 26 || peer.leadingRestBeats() != 1 || page.rests().size() > 512) return null;
        ScoreRestEvent sample = null;
        for (var rest : page.rests()) {
            if (rest.measureIndex() != peer.measureIndex() || rest.staffIndex() != peer.staffIndex()) continue;
            if (sample != null || rest.durationBeats() != 1 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                    || rest.positionInMeasure() >= first.positionInMeasure()
                    || rest.pageHeight()*h < 2.45f*r || rest.pageHeight()*h > 3.75f*r) return null;
            sample = rest;
        }
        if (sample == null) return null;
        int x = Math.round(w*(bar.left()+sample.positionInMeasure()*(bar.right()-bar.left())));
        int y = Math.round(sample.pageY()*h), v = Math.round((staff.top()+staff.bottom())*.5f);
        if (!matchingRest(gray, w, h, x, y, v, r)) return null;
        return new ScoreRestEvent(first.measureIndex(), sample.positionInMeasure(), (float)v/h,
                sample.pageHeight(), first.staffIndex(), first.staffCount(), 1);
    }

    static boolean matchingRest(byte[] g, int w, int h, int x, int y, int v, int r) {
        if (r < 8 || r > 26 || x < 2*r || x + 2*r >= w || Math.min(y,v) < 2*r
                || Math.max(y,v)+2*r >= h || Math.abs(y-v) < 4*r) return false;
        int side = Math.round(.75f*r), half = Math.round(1.5f*r);
        for (int dx = -r/4; dx <= r/4; dx++) for (int dy = -r/3; dy <= r/3; dy++) {
            int both = 0, total = 0;
            for (int j = -half; j <= half; j++) {
                int a = (y+j)*w+x, b = (v+j+dy)*w+x+dx;
                int source = 0, target = 0, overlap = 0;
                for (int i = -side; i <= side; i++) {
                    boolean p = (g[a+i]&255) < 155, q = (g[b+i]&255) < 155;
                    if (p) source++;
                    if (q) target++;
                    if (p && q) overlap++;
                }
                if (Math.max(source, target) > 1.3f*r) continue;
                both += overlap;
                total += source + target - overlap;
            }
            if (both >= .72f*r*r && both >= total*.66f) return true;
        }
        return false;
    }

    private static boolean steps(List<ScoreNoteEvent> notes, List<Integer> line) {
        var start = notes.get(line.get(0));
        var end = notes.get(line.get(line.size() - 1));
        if (Math.abs(end.staffStep() - start.staffStep()) != 2 || end.positionInMeasure() - start.positionInMeasure() < .24
                || start.leadingRestBeats() != 1 && (line.size() != 2 || start.leadingRestBeats() != 0)) return false;
        for (int id : line) {
            var n = notes.get(id);
            if (n.unbeamedDurationBeats() != 1 || n.beamCount() != 0 || n.augmentationDots() != 0
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.clefBottomDiatonic() != start.clefBottomDiatonic() || n.followingRestBeats() != 0
                    || n != start && n.leadingRestBeats() != 0 || ScoreNoteTiming.grace(n)) return false;
        }
        return true;
    }
}
