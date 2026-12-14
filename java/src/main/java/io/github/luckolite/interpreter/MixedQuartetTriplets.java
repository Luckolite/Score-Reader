// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

/** Preserve printed subdivisions where a sustained countervoice overlaps the moving notes. */
final class MixedQuartetTriplets {
    private MixedQuartetTriplets() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] source,
            int width, int height) {
        if (gray == null || source == null || gray == source || width <= 0 || height <= 0
                || gray.length != (long) width * height || gray.length != source.length) return score;
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> result = null;
        var revised = new java.util.HashSet<Integer>();
        var quartets = score.beamSource().groups().stream().anyMatch(MixedQuartetTriplets::doubleRail)
                ? score.beamSource().resolve().groups().stream().filter(g -> doubleRail(g.source())).toList()
                : List.<ScoreBeamSource.ResolvedGroup>of();
        if (!quartets.isEmpty()) {
            for (var group : quartets) {
                int owner = missingSixteenth(group, notes);
                if (owner < 0 || score.clockContextSource().ownsNote(owner)) continue;
                revised.add(owner);
                if (result == null) result = new ArrayList<>(notes);
                result.set(owner, notes.get(owner).withBeamCount(2));
            }
        }
        var tails = new HashMap<Integer, ArrayList<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffIndex() == 0 && n.staffCount() == 2 && n.positionInMeasure() > .60f)
                tails.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        for (var entry : tails.entrySet()) {
            var ids = entry.getValue();
            int m = entry.getKey();
            if (m < 0 || m >= score.measures().size() || ids.size() < 7) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var tail = ids.subList(ids.size() - 7, ids.size());
            if (ids.size() > 7 && notes.get(tail.get(0)).positionInMeasure()
                    - notes.get(ids.get(ids.size() - 8)).positionInMeasure() < .03f) continue;
            int owner = sharedStem(tail, notes, score.measures().get(m), gray, source, width, height);
            if (owner < 0 || score.clockContextSource().ownsNote(owner)) continue;
            revised.add(owner);
            if (result == null) result = new ArrayList<>(notes);
            result.set(owner, notes.get(owner).withBeamAndStem(1, 1, 0).withTupletRatio(3, 2));
        }
        if (result != null) score = score.withNotes(result, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource().withoutNoteObservations(revised));
        return quartets.isEmpty() ? score : openingTriplet(score, gray, source, width, height, quartets);
    }

    private static boolean doubleRail(ScoreBeamSource.Group group) {
        return group.tupletMark() == null && group.hooks().isEmpty() && group.bridges().equals(List.of(3, 3, 3));
    }

    private static boolean ordinary(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.staffCount() == 2 && !n.crossStaffBeam()
                && !ScoreNoteTiming.grace(n) && n.stemDirection() != 0 && n.augmentationDots() == 0 && n.leadingRestBeats() == 0
                && n.followingRestBeats() == 0 && n.visualSize() == ScoreNoteEvent.VisualSize.FULL;
    }

    /** Both adjoining bridges contain the secondary rail. Reject mixed, dotted and ambiguous owners. */
    private static int missingSixteenth(ScoreBeamSource.ResolvedGroup group, List<ScoreNoteEvent> notes) {
        int owner = -1;
        ScoreNoteEvent prior = null;
        for (int j = 0; j < 4; j++) {
            var col = group.columns().get(j);
            if (!col.usable() || col.owners().size() != 1 || col.source().members().size() != 1) return -1;
            int i = col.owners().get(0);
            var n = notes.get(i);
            if (!ordinary(n) || n.tupletDivisor() != 1 || n.unbeamedDurationBeats() != 0
                    || prior != null && (prior.measureIndex() != n.measureIndex() || prior.staffIndex() != n.staffIndex()
                    || prior.stemDirection() != n.stemDirection() || prior.positionInMeasure() >= n.positionInMeasure()))
                return -1;
            if (n.beamCount() != 2) {
                if (j == 0 || j == 3 || owner >= 0 || n.beamCount() != 1) return -1;
                owner = i;
            }
            prior = n;
        }
        return owner;
    }

    /** A downstem quarter is surrounded by a moving octave. The lower head must share the upstem. */
    private static int sharedStem(List<Integer> ids, List<ScoreNoteEvent> notes, MeasureRegion bar,
            byte[] gray, byte[] source, int w, int h) {
        int low = -1, high = -1, held = -1;
        for (int j = 0; j < 7; j++) {
            int id = ids.get(j);
            var n = notes.get(id);
            if (!ordinary(n)) return -1;
            if (n.beamCount() == 1 && n.tupletDivisor() == 3 && n.tupletNormalNotes() == 2
                    && n.stemDirection() == 1) {
                if (j < 3) high = id;
            } else if (j < 3 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && n.tupletDivisor() == 1) {
                if (n.stemDirection() == 1) low = id;
                else held = id;
            } else return -1;
        }
        if (low < 0 || high < 0 || held < 0) return -1;
        var a = notes.get(low);
        var b = notes.get(high);
        if (b.staffStep() - a.staffStep() != 7 || notes.get(held).staffStep() <= a.staffStep()
                || notes.get(held).staffStep() >= b.staffStep()
                || notes.get(ids.get(2)).positionInMeasure() - notes.get(ids.get(0)).positionInMeasure() > .018f)
            return -1;
        float last = b.positionInMeasure(), delta = 0;
        for (int j = 3; j < 7; j += 2) {
            var first = notes.get(ids.get(j));
            var second = notes.get(ids.get(j + 1));
            float step = first.positionInMeasure() - last;
            if (Math.abs(first.staffStep() - second.staffStep()) != 7
                    || second.positionInMeasure() - first.positionInMeasure() > .018f
                    || step < .035f || step > .13f || j == 5 && Math.abs(step - delta) > .025f) return -1;
            last = first.positionInMeasure();
            delta = step;
        }
        float gap = (a.pageY() - b.pageY()) * h / 3.5f;
        float x = (bar.left() + (bar.right() - bar.left()) * a.positionInMeasure()) * w;
        if (!Float.isFinite(gap + x) || gap < 10 || gap > 36 || x < gap || x + 2 * gap >= w) return -1;
        int start = Math.round(b.pageY() * h + .55f * gap), end = Math.round(a.pageY() * h - .55f * gap);
        if (start < 0 || end >= h || end <= start) return -1;
        int wing = Math.round(.2f * gap);
        for (int cx = Math.round(x + .28f * gap); cx <= x + .7f * gap; cx++) {
            int count = 0;
            for (int y = start; y <= end; y++) {
                int p = y * w + cx;
                if (shaft(gray, p, wing) && shaft(source, p, wing)) count++;
            }
            if (count >= .65f * (end - start + 1)) return low;
        }
        return -1;
    }

    private static boolean shaft(byte[] plane, int p, int wing) {
        int v = plane[p] & 255;
        return v < 175 && (plane[p - wing] & 255) >= v + 18 && (plane[p + wing] & 255) >= v + 18;
    }

    /** The first upper chord and its flagged rest share the single beat measured by four bass attacks.
     * A complete secondary rail and its held countervoice independently locate the next beat. */
    private static ScorePageInterpretation openingTriplet(ScorePageInterpretation score, byte[] gray, byte[] source,
            int width, int height, List<ScoreBeamSource.ResolvedGroup> quartets) {
        var notes = score.notes();
        var prefixes = new HashMap<Integer, ArrayList<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.positionInMeasure() <= .42f)
                prefixes.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        var occupied = new java.util.HashSet<Integer>();
        for (var rest : score.rests()) if (rest.staffIndex() == 0) occupied.add(rest.measureIndex());
        var additions = new ArrayList<ScoreRestEvent>();
        ArrayList<ScoreNoteEvent> result = null;
        for (var group : quartets) {
            int m = -1;
            float next = -1;
            boolean complete = true;
            for (var col : group.columns()) {
                if (!col.usable() || col.owners().size() != 1) { complete = false; break; }
                var n = notes.get(col.owners().get(0));
                if (!ordinary(n) || n.staffIndex() != 0 || n.beamCount() != 2 || n.stemDirection() >= 0
                        || n.tupletDivisor() != 1 || m >= 0 && m != n.measureIndex()) { complete = false; break; }
                if (m < 0) { m = n.measureIndex(); next = n.positionInMeasure(); }
            }
            if (!complete || m < 0 || m >= score.measures().size() || occupied.contains(m)
                    || next < .16f || next > .40f) continue;
            var chord = new ArrayList<Integer>();
            var bass = new ArrayList<Float>();
            boolean upperAnchor = false, lowerAnchor = false;
            int down = 0;
            for (int i : prefixes.get(m)) {
                var n = notes.get(i);
                if (n.positionInMeasure() > next + .018f) continue;
                if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                        || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0
                        || n.followingRestBeats() != 0 || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) {
                    complete = false;
                    break;
                }
                if (n.positionInMeasure() >= next - .018f) {
                    if (n.staffIndex() == 1) lowerAnchor = true;
                    else if (n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && n.stemDirection() == 1)
                        upperAnchor = true;
                } else if (n.staffIndex() == 0) {
                    if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 || n.stemDirection() > 0
                            || n.tiedFromPrevious() || n.boundaryTies() != 0) { complete = false; break; }
                    chord.add(i);
                    if (n.stemDirection() < 0) down++;
                } else if (n.beamCount() == 2) bass.add(n.positionInMeasure());
                else { complete = false; break; }
            }
            if (!complete || !upperAnchor || !lowerAnchor || down < 2 || chord.size() < 2 || chord.size() > 5
                    || bass.size() < 4) continue;
            bass.sort(Float::compare);
            float first = bass.get(0), unit = (next - first) / 4;
            int attack = -1;
            for (float x : bass) {
                int slot = Math.round((x - first) / unit);
                if (slot > 3 || slot > attack + 1 || Math.abs(x - first - slot * unit) > .36f * unit)
                    complete = false;
                attack = slot;
            }
            if (!complete || first > .12f || attack != 3 || unit < .035f) continue;
            var bar = score.measures().get(m);
            float span = width * (bar.right() - bar.left());
            float gap = height * (bar.bottom() - bar.top()) / 20;
            float line = 0;
            for (int i : chord) {
                var n = notes.get(i);
                float row = n.pageY() * height + (n.staffStep() - 5) * gap / 2;
                if (n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_TREBLE || Math.abs(n.positionInMeasure() - first) > .018f
                        || line != 0 && Math.abs(line - row) > .25f * gap) complete = false;
                line = row;
            }
            float x0 = width * bar.left() + span * first, dx = span * (next - first);
            if (!complete || !Float.isFinite(x0 + dx + gap + line) || gap < 12 || gap > 28
                    || dx < 5 * gap || dx > 12 * gap || x0 < gap || x0 + dx >= width
                    || line < gap || line + 2 * gap >= height) continue;
            int hook = openingHook(gray, source, width, x0, dx, line, gap);
            if (hook < 0 || chord.stream().anyMatch(score.clockContextSource()::ownsNote)) continue;
            if (result == null) result = new ArrayList<>(notes);
            for (int i : chord) result.set(i, notes.get(i).withTupletRatio(3, 2).withFollowingRest(1f / 3));
            additions.add(new ScoreRestEvent(m, (hook + .28f * gap - width * bar.left()) / span,
                    (line + .55f * gap) / height, 1.8f * gap / height, 0, 2, 1.0 / 3));
            occupied.add(m);
        }
        if (result == null) return score;
        var rests = new ArrayList<>(score.rests());
        rests.addAll(additions);
        return score.withNotes(result, IntStream.range(0, notes.size()).boxed().toList()).withRests(rests)
                .withClockContextSource(score.clockContextSource().withRestCount(rests.size()));
    }

    private static int openingHook(byte[] gray, byte[] source, int width, float x0, float dx, float line, float gap) {
        for (int x = Math.round(x0 + .30f * dx); x <= x0 + .67f * dx; x++)
            for (int y = Math.round(line - .18f * gap); y <= line + .18f * gap; y++)
                if (eighthFlag(gray, width, x, y, gap) && eighthFlag(source, width, x, y, gap)) return x;
        return -1;
    }

    private static boolean eighthFlag(byte[] plane, int w, int x, int y, float gap) {
        int r = Math.round(.12f * gap), wing = Math.round(.37f * gap), p = y * w + x;
        if ((plane[p - wing] & 255) < 165 || (plane[p + wing] & 255) < 165
                || (plane[p + Math.round(.65f * gap)] & 255) > 150) return false;
        for (int i = -r; i <= r; i++)
            for (int j = -r; j <= r; j++) if ((plane[p + i * w + j] & 255) > 145) return false;
        for (int i = r; i <= .60f * gap; i++) {
            int at = p + i + Math.round(.22f * gap) * w;
            if (Math.min(plane[at] & 255, plane[at + w] & 255) > 145) return false;
        }
        // A single sloped tail with a clear left edge excludes the lower bulb of a sixteenth rest.
        int hits = 0, clear = 0;
        for (int i = 0; i <= Math.round(1.2f * gap); i++) {
            int at = p + i * w + Math.round(.66f * gap - .20f * i);
            if (Math.min(plane[at] & 255, plane[at - 1] & 255) < 155) hits++;
            if (i > .7f * gap && (plane[p + i * w] & 255) > 175) clear++;
        }
        return hits >= .97f * gap && clear >= .33f * gap;
    }

    /** A sustained inner note at the beginning of three downstem octaves can inherit their triplet. */
    static ScorePageInterpretation heldInnerQuarter(ScorePageInterpretation score,
            byte[] gray, byte[] raw, int width, int height) {
        if (gray == raw || gray == null || raw == null || width <= 0 || height <= 0
                || gray.length != (long) width * height || raw.length != gray.length) return score;
        var notes = score.notes();
        var tails = new HashMap<Integer, ArrayList<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == 2 && n.staffIndex() == 0 && n.positionInMeasure() > .7f
                    && n.measureIndex() >= 0 && n.measureIndex() < score.measures().size())
                tails.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        ArrayList<ScoreNoteEvent> revised = null;
        var changed = new java.util.HashSet<Integer>();
        for (var row : tails.entrySet()) {
            int m = row.getKey();
            var ids = row.getValue();
            if (ids.size() < 7 || ids.stream().noneMatch(i -> notes.get(i).tupletDivisor() == 3)) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var last = ids.subList(ids.size() - 7, ids.size());
            if (last.stream().map(notes::get).anyMatch(n -> !ordinary(n) || n.stemDirection() != -1
                    || n.beamCount() != 1 || n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.octaveShift() != 0)) continue;
            var chord = new ArrayList<>(last.subList(0, 3));
            chord.sort(Comparator.comparingInt(i -> notes.get(i).staffStep()));
            int owner = chord.get(1);
            var n = notes.get(owner);
            var high = notes.get(chord.get(2));
            var low = notes.get(chord.get(0));
            if (high.staffStep() - low.staffStep() != 7 || n.staffStep() <= low.staffStep()
                    || n.staffStep() >= high.staffStep() || score.clockContextSource().ownsNote(owner)
                    || notes.get(last.get(2)).positionInMeasure() - notes.get(last.get(0)).positionInMeasure() > .018f
                    || n.positionInMeasure() < .74f || notes.get(last.get(6)).positionInMeasure() < .90f) continue;
            boolean octaves = true;
            for (int k = 3; k < 7; k += 2) {
                var a = notes.get(last.get(k));
                var b = notes.get(last.get(k + 1));
                if (Math.abs(a.staffStep() - b.staffStep()) != 7
                        || b.positionInMeasure() - a.positionInMeasure() > .018f
                        || a.positionInMeasure() - notes.get(last.get(k - 1)).positionInMeasure() < .035f) octaves = false;
            }
            float gap = (low.pageY() - high.pageY()) * height / 3.5f;
            var bar = score.measures().get(m);
            float x = (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * width;
            float y = n.pageY() * height;
            if (!octaves || !Float.isFinite(x + y + gap) || gap < 12 || gap > 28
                    || x < gap || x + 2 * gap >= width || y < 5 * gap || y + gap >= height) continue;
            var a = PairedTremoloInk.stem(gray, width, height, x, y, gap, 1);
            var b = PairedTremoloInk.stem(raw, width, height, x, y, gap, 1);
            if (a == null || b == null || Math.abs(a.x() - b.x()) > .18f * gap
                    || Math.abs(a.endY() - b.endY()) > .3f * gap
                    || a.endY() > high.pageY() * height - 1.45f * gap || y - a.endY() > 4.4f * gap) continue;
            if (revised == null) revised = new ArrayList<>(notes);
            revised.set(owner, n.withBeamAndStem(0, 1, 1).withTupletRatio(1, 1));
            changed.add(owner);
            int continuation = heldContinuation(score, n, x, y, gap, gray, raw, width, height);
            if (continuation >= 0) {
                var target = notes.get(continuation);
                revised.set(continuation, target.withIncomingTie(n.writtenAccidental()));
                changed.add(continuation);
            }
        }
        return revised == null ? score : score.withNotes(revised, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource().withoutNoteObservations(changed));
    }

    private static int heldContinuation(ScorePageInterpretation score, ScoreNoteEvent source, float x,
            float y, float gap, byte[] gray, byte[] raw, int width, int height) {
        int m = source.measureIndex() + 1;
        if (m >= score.measures().size() || source.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || score.keyChanges().stream().anyMatch(k -> k.measureIndex() == m)) return -1;
        var bar = score.measures().get(m);
        int match = -1;
        float start = 1;
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.measureIndex() != m || n.staffIndex() != 0) continue;
            start = Math.min(start, n.positionInMeasure());
            if (n.positionInMeasure() > .12f || n.diatonicPitchIdentity() != source.diatonicPitchIdentity()) continue;
            if (match >= 0 || n.tiedFromPrevious() || n.leadingRestBeats() != 0 || n.octaveShift() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && n.writtenAccidental() != source.writtenAccidental() || score.clockContextSource().ownsNote(i))
                return -1;
            match = i;
        }
        if (match < 0) return -1;
        var n = score.notes().get(match);
        float dy = n.pageY() * height - y;
        float dx = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * width - x;
        if (n.positionInMeasure() - start > .018f || !Float.isFinite(dx + dy)
                || dx < 5 * gap || dx > 11 * gap || Math.abs(dy) > .35f * gap
                || x + dx >= width || y + 2 * gap >= height) return -1;
        // Both flanks and the middle must curve below the note, not along a staff rule.
        int hits = 0, returning = 0;
        for (int k = 3; k <= 17; k++) {
            float t = k / 20f;
            int px = Math.round(x + dx * t);
            int py = Math.round(y + t * dy + gap * 3.2f * t * (1 - t));
            int wing = Math.round(gap * .2f) * width;
            for (int offset = -2; offset <= 2; offset++) {
                int p = (py + offset) * width + px;
                if ((raw[p] & 255) < 160 && (gray[p] & 255) < 160
                        && (raw[p - wing] & 255) > 160 && (gray[p - wing] & 255) > 160) {
                    hits++;
                    if (k >= 14) returning++;
                    break;
                }
            }
            if (k == 6 && hits < 2 || k == 13 && hits < 7) return -1;
        }
        return hits >= 11 && returning >= 2 ? match : -1;
    }
}
