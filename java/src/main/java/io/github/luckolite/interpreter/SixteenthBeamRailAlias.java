// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Discard false heads whose ink belongs to an independently witnessed beam or shaft. */
final class SixteenthBeamRailAlias {
    private SixteenthBeamRailAlias() {}

    /** A stemless reading inside a sloping double beam must have paper on both sides
     * of the rail and a separate shaft at each neighboring attack. */
    static List<ScoreNoteEvent> removeInteriorRails(List<ScoreNoteEvent> input, List<?> owners,
            List<MeasureRegion> bars, byte[] gray, byte[] raw, int width, int height) {
        return removeInteriorRails(input, owners, bars, gray, raw, width, height, List.of());
    }

    record Tip(int x, int y, float gap, int staff, int count) {}

    static List<ScoreNoteEvent> removeInteriorRails(List<ScoreNoteEvent> input, List<?> owners,
            List<MeasureRegion> bars, byte[] gray, byte[] raw, int width, int height, List<Tip> rejected) {
        if (input.size() != owners.size() || gray == null || raw == null || width <= 0 || height <= 0
                || gray.length != (long) width * height || raw.length != gray.length) return input;
        var tips = removeSlopingTips(input, owners, bars, raw, width, height, rejected);
        var notes = removeBackwardHooks(tips, owners, bars, gray, raw, width, height);
        var rows = new HashMap<Integer, List<Integer>>();
        for (var n : notes) {
            if (interiorCandidate(n) && n.measureIndex() >= 0 && n.measureIndex() < bars.size())
                rows.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>());
        }
        if (rows.isEmpty()) return notes;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var row = rows.get(n.measureIndex());
            if (row != null && n.staffCount() == 2 && n.staffIndex() == 1) row.add(i);
        }
        var removed = new java.util.BitSet();
        for (var entry : rows.entrySet()) {
            var row = entry.getValue();
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var bar = bars.get(entry.getKey());
            float span = width * (bar.right() - bar.left());
            for (int k = 1; k + 1 < row.size(); k++) {
                var n = notes.get(row.get(k));
                if (!interiorCandidate(n)) continue;
                var a = notes.get(row.get(k - 1));
                var b = notes.get(row.get(k + 1));
                if (a.stemDirection() != -1 || b.stemDirection() != -1 || a.beamCount() != 2
                        || b.beamCount() != 2 || a.crossStaffBeam() || b.crossStaffBeam()
                        || a.followingRestBeats() != 0 || b.leadingRestBeats() != 0
                        || a.clefBottomDiatonic() != n.clefBottomDiatonic()
                        || b.clefBottomDiatonic() != n.clefBottomDiatonic()) continue;
                int da = a.staffStep() - n.staffStep(), db = b.staffStep() - n.staffStep();
                if (da < 5 || db < 5 || da > 14 || db > 14) continue;
                float gap = 2 * height * (n.pageY() - a.pageY()) / da;
                float other = 2 * height * (n.pageY() - b.pageY()) / db;
                float x = width * bar.left() + span * n.positionInMeasure(), y = n.pageY() * height;
                float ax = x - span * (n.positionInMeasure() - a.positionInMeasure());
                float bx = x + span * (b.positionInMeasure() - n.positionInMeasure());
                if (!(gap >= 11 && gap <= 42 && Math.abs(gap - other) < .11f * gap
                        && x - ax > 1.3f * gap && bx - x > 1.4f * gap && bx - ax < 5 * gap
                        && ax > gap && bx < width - 1 && y > 2 * gap && y + 3 * gap < height)) continue;
                if (betweenShafts(gray, width, ax, bx, x, y, gap)
                        && (raw == gray || betweenShafts(raw, width, ax, bx, x, y, gap)))
                    removed.set(row.get(k));
            }
        }
        if (removed.isEmpty()) return notes;
        var result = new ArrayList<>(notes);
        for (int i = removed.length() - 1; i >= 0; i = removed.previousSetBit(i - 1)) {
            result.remove(i);
            owners.remove(i);
        }
        return result;
    }

    // A short backward beamlet can be labeled as a head against the stem of
    // the final attack. Require established downstems and the extra beam level.
    private static List<ScoreNoteEvent> removeBackwardHooks(List<ScoreNoteEvent> notes, List<?> owners,
            List<MeasureRegion> bars, byte[] gray, byte[] raw, int w, int h) {
        List<ScoreNoteEvent> result = null;
        for (int i = notes.size()-2; i >= 1; i--) {
            var n = notes.get(i);
            if (n.staffCount() < 3 || n.stemDirection() <= 0 || n.augmentationDots() != 0
                    || n.articulations() != 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.measureIndex() < 0 || n.measureIndex() >= bars.size() || !plainHook(n)) continue;
            int j = i-1, k = i+1;
            while (j >= 0 && notes.get(j).measureIndex() == n.measureIndex() && notes.get(j).staffIndex() != n.staffIndex()) j--;
            while (k < notes.size() && notes.get(k).measureIndex() == n.measureIndex() && notes.get(k).staffIndex() != n.staffIndex()) k++;
            if (j < 0 || k >= notes.size()) continue;
            var a = notes.get(j);
            var b = notes.get(k);
            if (a.measureIndex() != n.measureIndex() || b.measureIndex() != n.measureIndex()
                    || a.staffCount() != n.staffCount() || b.staffCount() != n.staffCount()
                    || a.stemDirection() >= 0 || b.stemDirection() >= 0 || a.augmentationDots() != 1
                    || b.augmentationDots() != 0 || a.beamCount() < 1 || b.beamCount() != a.beamCount()+1
                    || !plainHook(a) || !plainHook(b)) continue;
            int steps = b.staffStep() - n.staffStep();
            if (steps < 4 || steps > 9) continue;
            var bar = bars.get(n.measureIndex());
            float span = (bar.right()-bar.left())*w;
            float gap = 2*h*(n.pageY()-b.pageY())/steps;
            float right = (b.positionInMeasure()-n.positionInMeasure())*span;
            float left = (n.positionInMeasure()-a.positionInMeasure())*span;
            if (!(gap >= 10 && gap <= 32 && right > 1.05f*gap && right < 1.85f*gap
                    && left > 1.45f*gap && left < 4.5f*gap)) continue;
            int x = Math.round(bar.left()*w+span*n.positionInMeasure()), y = Math.round(n.pageY()*h);
            if (!backwardHook(gray,w,h,x,y,gap) || !backwardHook(raw,w,h,x,y,gap)) continue;
            if (result == null) result = new ArrayList<>(notes);
            result.remove(i);
            owners.remove(i);
        }
        return result == null ? notes : result;
    }

    private static boolean plainHook(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.tupletDivisor() == 1 && !n.crossStaffBeam() && !n.tiedFromPrevious()
                && n.boundaryTies() == 0 && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0;
    }

    static boolean backwardHook(byte[] g, int w, int h, int x, int y, float gap) {
        if (x < 2*gap || x+2*gap >= w || y < 2*gap || y+2*gap >= h) return false;
        int row = y*w, a = x, b = x;
        while (a > x-gap && (g[row+a-1]&255) < 155) a--;
        while (b < x+1.3f*gap && (g[row+b+1]&255) < 155) b++;
        if (x-a < .15f*gap || x-a > .6f*gap || b-x < .55f*gap || b-x > 1.1f*gap) return false;
        int shaft = 0;
        for (int dy = 1; dy < 1.5f*gap; dy++) {
            boolean ink = false;
            for (int dx=-Math.round(.25f*gap); dx<=1; dx++) if ((g[(y-dy)*w+b+dx]&255) < 155) ink = true;
            if (ink) shaft++;
        }
        if (shaft < 1.32f*gap) return false;
        int rails = 0;
        for (int dy = Math.round(.6f*gap); dy <= 1.35f*gap; dy++) {
            int dark = 0;
            for (int dx=-Math.round(1.25f*gap); dx<=.5f*gap; dx++)
                if ((g[(y+dy)*w+x+dx]&255) < 155) dark++;
            if (dark > 1.5f*gap) rails++;
        }
        return rails >= .26f*gap;
    }

    private static boolean interiorCandidate(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.staffIndex() == 1 && n.beamCount() == 2 && n.stemDirection() == 0
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && !n.crossStaffBeam()
                && n.tupletDivisor() == 1 && n.articulations() == 0 && n.augmentationDots() == 0
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0 && !n.tiedFromPrevious()
                && n.boundaryTies() == 0 && n.openStringTouch() == null && n.harmonicSemitones() == 0;
    }

    private static boolean betweenShafts(byte[] ink, int width, float ax, float bx, float x, float y, float gap) {
        int top = Math.round(y - 1.55f * gap), bottom = Math.round(y - .32f * gap);
        int left = shaftAt(ink, width, ax, gap, top, bottom);
        int right = shaftAt(ink, width, bx, gap, top, bottom);
        if (left < 0 || right < 0) return false;
        int from = Math.round(left + .23f * gap), to = Math.round(right - .23f * gap);
        // A real stem would cross at least one of the clear margins around the candidate.
        for (int u = Math.round(x - .65f * gap); u <= Math.round(x + .65f * gap); u++) {
            if (denseColumn(ink, width, u, top, bottom)
                    || denseColumn(ink, width, u, Math.round(y + 1.45f * gap), Math.round(y + 1.95f * gap)))
                return false;
        }
        for (int t = -5; t <= 5; t++) {
            float slope = .04f * t;
            int matched = 0, gutter = 0;
            for (int u = from; u <= to; u++) {
                float center = y + slope * (u - x);
                for (int v = Math.round(center + .39f * gap); v <= Math.round(center + .78f * gap); v++)
                    if ((ink[v * width + u] & 255) > 162) {
                        gutter++;
                        break;
                    }
                if ((ink[Math.round(center + .20f * gap) * width + u] & 255) < 155
                        && (ink[Math.round(center + .97f * gap) * width + u] & 255) < 155
                        && (ink[Math.round(center - .48f * gap) * width + u] & 255) > 190
                        && (ink[Math.round(center + 1.49f * gap) * width + u] & 255) > 190) matched++;
            }
            if (gutter >= .50f * (to - from + 1) && matched >= .88f * (to - from + 1)) return true;
        }
        return false;
    }

    private static int shaftAt(byte[] ink, int width, float x, float gap, int top, int bottom) {
        for (int u = Math.round(x - .75f * gap); u <= Math.round(x - .3f * gap); u++)
            if (denseColumn(ink, width, u, top, bottom)) return u;
        return -1;
    }

    private static boolean denseColumn(byte[] ink, int width, int x, int top, int bottom) {
        int dark = 0;
        for (int y = top; y <= bottom; y++) if ((ink[y * width + x] & 255) < 175) dark++;
        return dark >= .85f * (bottom - top + 1);
    }

    static List<ScoreNoteEvent> remove(
            List<ScoreNoteEvent> notes, List<MeasureRegion> measures, byte[] gray, byte[] raw,
            int width, int height) {
        return removeRailAliases(notes, measures, gray, raw, width, height, true);
    }

    /** Remove aliases with their own shaft or lower chord rail witnesses. */
    static List<ScoreNoteEvent> removeSharedShaftAliases(
            List<ScoreNoteEvent> notes, List<MeasureRegion> measures, byte[] gray, byte[] raw,
            int width, int height) {
        return removeRailAliases(notes, measures, gray, raw, width, height, false);
    }

    private static List<ScoreNoteEvent> removeRailAliases(
            List<ScoreNoteEvent> notes, List<MeasureRegion> measures, byte[] gray, byte[] raw,
            int width, int height, boolean includeDyads) {
        if (gray == null || raw == null || width < 1 || height < 1
                || gray.length != (long) width * height || raw.length != gray.length) return notes;
        Map<Integer, List<ScoreNoteEvent>> rows = new HashMap<>();
        for (var note : notes)
            rows.computeIfAbsent(note.measureIndex(), ignored -> new ArrayList<>()).add(note);
        var removed = new HashSet<ScoreNoteEvent>();
        for (var entry : rows.entrySet()) {
            int measure = entry.getKey();
            var row = entry.getValue();
            if (measure < 0 || measure >= measures.size()) continue;
            var bar = measures.get(measure);
            ScoreNoteEvent alias = null;
            if (row.size() == 15) {
                alias = sharedShaftAlias(row, bar, gray, raw, width, height);
            } else if (includeDyads && row.size() == 25) {
                alias = ownedAlias(row, bar, gray, raw, width, height);
            }
            if (alias == null) alias = lowerChordRailAlias(row, bar, gray, raw, width, height);
            if (alias == null) alias = rectangularRail(row, bar, gray, raw, width, height);
            if (alias == null) alias = ensembleRail(row, bar, gray, raw, width, height);
            if (alias != null) removed.add(alias);
        }
        return removed.isEmpty() ? notes : notes.stream().filter(note -> !removed.contains(note)).toList();
    }

    // A double beam can swallow the upper staff line and produce a
    // stemless chord member at its right endpoint. The lower member owns
    // the stem. Require an uninterrupted rectangular rail in both images.
    private static ScoreNoteEvent ensembleRail(List<ScoreNoteEvent> row, MeasureRegion bar,
            byte[] gray, byte[] raw, int w, int h) {
        if (row.size() > 128) return null;
        float span = (bar.right() - bar.left()) * w;
        for (var n : row) {
            if (n.staffCount() < 3 || n.stemDirection() != 0 || n.beamCount() != 2
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.augmentationDots() != 0
                    || n.boundaryTies() != 0 || n.tiedFromPrevious() || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                    || n.octaveShift() != 0 || n.harmonicSemitones() != 0 || n.tupletDivisor() != 1) continue;
            for (var p : row) {
                int steps = n.staffStep() - p.staffStep();
                if (p.staffIndex() != n.staffIndex() || p.stemDirection() != 1 || p.beamCount() != 1
                        || p.articulations() != n.articulations() || steps < 5 || steps > 10) continue;
                float gap = 2 * (p.pageY() - n.pageY()) * h / steps;
                if (!(gap >= 10 && gap <= 32)
                        || Math.abs(n.positionInMeasure() - p.positionInMeasure()) * span > .22f * gap) continue;
                int x = Math.round(bar.left() * w + span * n.positionInMeasure());
                int y = Math.round(n.pageY() * h);
                for (var q : row) {
                    float advance = (n.positionInMeasure() - q.positionInMeasure()) * span;
                    if (q.staffIndex() != n.staffIndex() || q.stemDirection() != 1 || q.beamCount() != 2
                            || advance < 2 * gap || advance > 4 * gap) continue;
                    if (railEnd(gray, w, h, x, y, gap) && railEnd(raw, w, h, x, y, gap)) return n;
                }
            }
        }
        return null;
    }

    private static boolean railEnd(byte[] gray, int width, int height, int x, int y, float gap) {
        int left = Math.round(x - 1.25f * gap), right = Math.round(x + .35f * gap);
        int radius = Math.round(.8f * gap);
        if (left < 0 || right >= width || y < radius || y + radius >= height) return false;
        int fullRows = 0;
        for (int j = -radius; j <= radius; j++) {
            int ink = 0;
            for (int i = left; i <= right; i++)
                if ((gray[(y + j) * width + i] & 255) < 150) ink++;
            if (Math.abs(j) == radius && ink > (right - left + 1) * .15f) return false;
            if (ink >= (right - left + 1) * .93f) fullRows++;
        }
        return fullRows >= 1.05f * gap;
    }


    // A false head on a thick rail has a long rectangular footprint with
    // paper above and below. Require both attacks and their common beam.
    private static ScoreNoteEvent rectangularRail(List<ScoreNoteEvent> row, MeasureRegion bar,
            byte[] gray, byte[] raw, int w, int h) {
        float span = (bar.right() - bar.left()) * w;
        if (row.size() > 96) return null;
        for (var n : row) {
            if (n.staffCount() != 2 || n.octaveShift() != 0 || n.stemDirection() != 0 || n.beamCount() < 2 || n.tupletDivisor() != 1
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam()
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.articulations() != 0 || n.augmentationDots() != 0 || ScoreNoteTiming.grace(n)) continue;
            int x = Math.round(bar.left() * w + span * n.positionInMeasure());
            int y = Math.round(n.pageY() * h);
            for (var p : row) {
                int stem = p.stemDirection();
                int steps = (n.staffStep() - p.staffStep()) * stem;
                if (p.staffIndex() != n.staffIndex() || steps < 4 || steps > 9 || p.beamCount() != 1) continue;
                float gap = 2 * stem * (p.pageY() - n.pageY()) * h / steps;
                if (!(gap >= 11 && gap <= 32)
                        || Math.abs(p.positionInMeasure() - n.positionInMeasure()) * span > .28f * gap) continue;
                for (var q : row) {
                    float advance = (q.positionInMeasure() - p.positionInMeasure()) * span;
                    if (q.staffIndex() != n.staffIndex() || q.stemDirection() != stem || q.beamCount() != 1
                            || advance < 1.4f * gap || advance > 4 * gap || Math.abs(p.staffStep() - q.staffStep()) > 2)
                        continue;
                    if (bareBeam(gray, w, h, x, y, gap, stem, advance)
                            && bareBeam(raw, w, h, x, y, gap, stem, advance)) return n;
                }
            }
        }
        return null;
    }

    private static boolean bareBeam(byte[] g, int w, int h, int x, int y, float gap, int stem, float advance) {
        int left = Math.round(x - .4f * gap);
        int right = Math.round(x + advance + (.55f * stem - .1f) * gap);
        if (x < gap || x + gap >= w || left < 0 || right >= w || y < gap || y + gap >= h) return false;
        int edge = Math.round(.5f * gap);
        for (int sign = -1; sign <= 1; sign += 2) {
            int dark = 0;
            for (int i = -edge; i <= edge; i++) if ((g[(y + sign * edge) * w + x + i] & 255) < 170) dark++;
            if (dark > .28f * (2 * edge + 1)) return false;
        }
        for (int j = y - Math.round(.21f * gap); j <= y + Math.round(.21f * gap); j++)
            for (int i = left; i <= right; i++) if ((g[j * w + i] & 255) >= 170) return false;
        return true;
    }

    /** A broad lower beam can masquerade as a bar-adjacent ledger head. */
    private static ScoreNoteEvent lowerChordRailAlias(List<ScoreNoteEvent> row, MeasureRegion bar,
            byte[] gray, byte[] raw, int width, int height) {
        var bass = row.stream().filter(n -> n.staffCount() == 2 && n.staffIndex() == 1).toList();
        if (bass.size() != 7 && bass.size() != 8) return null;
        int clef = bass.get(0).clefBottomDiatonic();
        var heads = new ArrayList<ScoreNoteEvent>(6);
        ScoreNoteEvent alias = null;
        for (var note : bass) {
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.clefBottomDiatonic() != clef || note.crossStaffBeam() || note.tupletDivisor() != 1
                    || note.tupletNormalNotes() != 1 || note.augmentationDots() != 0
                    || note.tiedFromPrevious() || note.boundaryTies() != 0
                    || (note.articulations() & NoteOrnament.GRACE) != 0) return null;
            if (note.staffStep() >= 0) {
                heads.add(note);
            } else if (note.positionInMeasure() >= .22f) {
                if (alias != null || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || note.articulations() != 0 || note.octaveShift() != 0 || note.harmonicSemitones() != 0
                        || note.openStringTouch() != null || note.leadingRestBeats() != 0
                        || note.followingRestBeats() != 0 || note.stemDirection() < 0) return null;
                alias = note;
            }
        }
        if (alias == null || heads.size() != 6) return null;
        heads.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float barLeft = bar.left() * width, span = (bar.right() - bar.left()) * width;
        float[] x = new float[3], y = new float[3];
        float gap = 0;
        for (int col = 0; col < 3; col++) {
            var a = heads.get(2 * col);
            var b = heads.get(2 * col + 1);
            var low = lower(a, b);
            var high = low == a ? b : a;
            int steps = high.staffStep() - low.staffStep();
            if (steps < 3 || steps > 7 || b.positionInMeasure() - a.positionInMeasure() > .016f
                    || a.beamCount() != 1 && b.beamCount() != 1) return null;
            x[col] = barLeft + low.positionInMeasure() * span;
            y[col] = low.pageY() * height;
            gap += 2 * (low.pageY() - high.pageY()) * height / steps;
        }
        gap /= 3;
        float ax = barLeft + alias.positionInMeasure() * span, ay = alias.pageY() * height;
        float advance = x[1] - x[0], tail = x[2] - x[1];
        if (gap < 11 || gap > 28 || advance < 1.55f * gap || advance > 4.7f * gap
                || tail < 1.55f * gap || tail > 4.7f * gap || ax < x[0] - .12f * gap
                || ax > x[2] - .75f * gap || ay - Math.max(y[0], y[2]) < 1.7f * gap
                || ay - Math.min(y[0], y[2]) > 3.35f * gap) return null;
        return ownsLowerChordRail(gray, width, height, x, y, ax, ay, gap)
                        && (gray == raw || ownsLowerChordRail(raw, width, height, x, y, ax, ay, gap))
                ? alias : null;
    }

    private static boolean ownsLowerChordRail(byte[] ink, int width, int height, float[] x, float[] y,
            float ax, float ay, float gap) {
        int first = Math.round(x[0] - .26f * gap), last = Math.round(x[2] - .78f * gap);
        int cx = Math.round(ax), cy = Math.round(ay);
        if (x[0] < gap || first < 0 || last >= width || cx < first || cx >= last
                || cy < 4 * gap || cy + 2.5f * gap >= height) return false;
        // The outer downstems bound the rail. A staff line under an isolated head cannot supply them.
        for (int side = 0; side < 3; side += 2) {
            int from = Math.round(y[side] + .33f * gap), through = Math.round(ay - .29f * gap);
            boolean attached = false;
            for (int px = Math.round(x[side] - .72f * gap); px <= Math.round(x[side] - .34f * gap); px++) {
                int dark = 0;
                for (int py = from; py <= through; py++) if ((ink[py * width + px] & 255) < 205) dark++;
                if (dark >= (through - from + 1) * .77f) {
                    attached = true;
                    break;
                }
            }
            if (!attached) return false;
        }
        int edge = Math.round(.16f * gap), stride = Math.max(1, Math.round(.10f * gap));
        for (int tilt = -7; tilt <= 7; tilt++) {
            float slope = tilt * .02f;
            if (beamRow(ink, width, first, last, cx, cy - edge, slope) < .90f
                    || beamRow(ink, width, first, last, cx, cy, slope) < .90f
                    || beamRow(ink, width, first, last, cx, cy + edge, slope) < .90f) continue;
            // Require white paper directly below the band and below the alleged head,
            // so independent ink descending from its bottom edge preserves the note.
            for (int depth = Math.round(.39f * gap); depth <= Math.round(.84f * gap); depth += stride) {
                if (beamRow(ink, width, first, last, cx, cy + depth, slope) > .12f) continue;
                int clearLeft = Math.max(first, cx - Math.round(.62f * gap));
                int clearRight = Math.min(last, cx + Math.round(.62f * gap));
                if (beamRow(ink, width, clearLeft, clearRight, cx, cy + depth, slope) == 0
                        && beamRow(ink, width, clearLeft, clearRight, cx, cy + depth + stride, slope) == 0)
                    return true;
                break;
            }
        }
        return false;
    }

    private static float beamRow(byte[] gray, int width, int first, int last, int cx, int y, float slope) {
        int dark = 0;
        for (int x = first; x <= last; x++) {
            int py = y + Math.round(slope * (x - cx));
            if ((gray[py * width + x] & 255) < 200) dark++;
        }
        return dark / (float) (last - first + 1);
    }

    private static ScoreNoteEvent sharedShaftAlias(List<ScoreNoteEvent> row, MeasureRegion bar,
            byte[] gray, byte[] raw, int width, int height) {
        float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
        float gap = (bar.bottom() - bar.top()) * height / 8.2f;
        if (gap < 10 || gap > 25) return null;
        row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        ScoreNoteEvent candidate = null;
        for (var note : row) {
            if (!regular(note) || note.harmonicSemitones() != 0 || note.openStringTouch() != null
                    || note.boundaryTies() != 0 || note.tiedFromPrevious()) return null;
            if (note.stemDirection() == -1 && note.beamCount() >= 1 && note.beamCount() <= 2
                    && note.unbeamedDurationBeats() == 0) continue;
            if (candidate != null || note.stemDirection() != 1
                    || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || note.articulations() != 0
                    || !((note.beamCount() == 0 && note.unbeamedDurationBeats() == 1)
                            || (note.beamCount() == 1 && note.unbeamedDurationBeats() == 0))) return null;
            candidate = note;
        }
        if (candidate == null) return null;
        int index = row.indexOf(candidate);
        if (index == 0 || index + 1 == row.size()) return null;
        var before = row.get(index - 1);
        var after = row.get(index + 1);
        if (before.beamCount() != 2 || after.beamCount() != 2) return null;
        float x = left + span * candidate.positionInMeasure(), y = candidate.pageY() * height;
        float lx = left + span * before.positionInMeasure(), ly = before.pageY() * height;
        float rx = left + span * after.positionInMeasure(), ry = after.pageY() * height;
        if (x - lx < .75f * gap || x - lx > 1.6f * gap
                || rx - x < .75f * gap || rx - x > 1.6f * gap) return null;
        var track = StaffPitchTrack.linear(width, bar.bottom() * height - 2.1f * gap, gap, 0);
        return sharedShaftRailInk(gray, width, height, x, y, lx, ly, rx, ry, gap, track)
                && sharedShaftRailInk(raw, width, height, x, y, lx, ly, rx, ry, gap, track) ? candidate : null;
    }

    private static boolean sharedShaftRailInk(byte[] ink, int width, int height,
            float x, float y, float lx, float ly, float rx, float ry, float gap, StaffPitchTrack track) {
        var budget = new PrintedBeamShafts.Budget(120_000);
        var before = PrintedBeamShafts.at(ink, width, height, lx, ly, gap, budget);
        var after = PrintedBeamShafts.at(ink, width, height, rx, ry, gap, budget);
        var aliases = PrintedBeamShafts.at(ink, width, height, x, y, gap, budget);
        if (budget.refused() || before.size() != 1 || after.size() > 1 || aliases.size() != 1) return false;
        var a = before.get(0);
        var b = after.isEmpty() ? FadedTripletDownshaft.measure(ink, width, height, rx, ry, gap) : after.get(0);
        var alias = aliases.get(0);
        if (b == null || a.direction() != 1 || b.direction() != 1 || alias.direction() != -1
                || alias.left() < b.left() || alias.right() > b.right()
                || Math.abs(ry - alias.endY()) > gap * .46f
                || !WrappedEighthTriplets.matchesExactlyTwoBeamRails(ink, width, height, a, b, gap, track))
            return false;
        float start = (a.left() + a.right()) * .5f, stop = (b.left() + b.right()) * .5f;
        if (x <= start || x >= stop) return false;
        float slope = (b.endY() - a.endY()) / (stop - start);
        float depth = (a.endY() + slope * (x - start) - y) / gap;
        int from = Math.max(a.right() + 2, Math.round(x - .85f * gap));
        int to = Math.min(b.left() - 2, Math.round(x + .70f * gap));
        int cx = Math.round(x), cy = Math.round(y), radius = Math.round(.44f * gap);
        if (depth < .55f || depth > 1.12f || to - from < gap * .90f
                || from < 0 || to >= width || cx < from || cx > to
                || cy - radius < 3 || cy + radius >= height - 3) return false;
        int rows = 0;
        for (int off = -radius; off <= radius; off++) {
            int sample = cy + off;
            if ((ink[sample * width + cx] & 255) >= 165) continue;
            rows++;
            int hits = 0;
            for (int col = from; col <= to; col++) {
                int yy = sample + Math.round(slope * (col - cx));
                if (yy >= 0 && yy < height && (ink[yy * width + col] & 255) < 190) hits++;
            }
            if (hits < (to - from + 1) * .80f) return false;
        }
        return rows >= Math.round(gap * .45f)
                && paperGutter(ink, width, height, start, a.endY(), slope, from, to, gap);
    }

    private static ScoreNoteEvent ownedAlias(
            List<ScoreNoteEvent> notes,
            MeasureRegion region,
            byte[] gray,
            byte[] raw,
            int width,
            int height) {
        float left = region.left() * width, span = (region.right() - region.left()) * width;
        float gap = (region.bottom() - region.top()) * height / 8.2f;
        if (gap < 9 || gap > 25 || span < gap * 25 || span > gap * 37) return null;
        notes.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var isolated = notes.stream().filter(SixteenthBeamRailAlias::possibleAlias).toList();
        if (isolated.size() != 1) return null;
        var alias = isolated.get(0);
        int index = notes.indexOf(alias);
        if (index < 2 || index > 22 || index % 2 != 0) return null;
        var dyads = new ArrayList<>(notes);
        dyads.remove(index);
        float col = -1;
        for (int i = 0; i < dyads.size(); i += 2) {
            var a = dyads.get(i);
            var b = dyads.get(i + 1);
            float x = a.positionInMeasure() * span;
            if (!member(a)
                    || !member(b)
                    || Math.abs(a.staffStep() - b.staffStep()) != 5
                    || b.positionInMeasure() * span - x > gap * .23f
                    || (i > 0 && (x - col < gap * 1.65f || x - col > gap * 3.9f))) return null;
            col = x;
        }
        var before = lower(dyads.get(index - 2), dyads.get(index - 1));
        var after = lower(dyads.get(index), dyads.get(index + 1));
        float ax = left + alias.positionInMeasure() * span, ay = alias.pageY() * height;
        float bx = left + before.positionInMeasure() * span, by = before.pageY() * height;
        float cx = left + after.positionInMeasure() * span, cy = after.pageY() * height;
        if (ax - bx < gap * .95f
                || cx - ax < gap * .95f
                || ax - bx > gap * 2.2f
                || cx - ax > gap * 2.2f
                || ay - Math.max(by, cy) < gap * 1.5f
                || ay - Math.min(by, cy) > gap * 3.2f) return null;

        return railOwns(gray, width, height, ax, ay, bx, by, cx, cy, gap)
                        && railOwns(raw, width, height, ax, ay, bx, by, cx, cy, gap)
                ? alias
                : null;
    }

    static List<ScoreNoteEvent> removeClosedOctaveAliases(
            List<ScoreNoteEvent> notes,
            List<MeasureRegion> measures,
            List<ScoreMeterChange> meters,
            ScoreMeterChange inheritedMeter,
            byte[] gray,
            byte[] raw,
            int width,
            int height) {
        if (gray == null
                || raw == null
                || width < 1
                || height < 1
                || gray.length != (long) width * height
                || raw.length != gray.length) return notes;
        var rows = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var note : notes)
            rows.computeIfAbsent(note.measureIndex(), unused -> new ArrayList<>()).add(note);
        var removed = new HashSet<ScoreNoteEvent>();
        for (var entry : rows.entrySet()) {
            var row = entry.getValue();
            int index = entry.getKey();
            if (index < 0 || index >= measures.size()
                    || row.size() < 25 || row.size() > 34) continue;
            int pairs = closedOctavePairCount(meters, inheritedMeter, index);
            if (pairs > 0 && row.size() > pairs * 2 && row.size() <= pairs * 2 + 2) {
                var bar = measures.get(index);
                var aliases = closedOctaveAliases(row, bar, pairs, gray, raw, width, height);
                removed.addAll(aliases);
                if (aliases.isEmpty() && pairs == 16 && row.size() == 33) {
                    var atShaft = closingOctaveBeamTipAlias(row, bar, gray, raw, width, height);
                    if (atShaft != null) removed.add(atShaft);
                }
            }
        }
        return removed.isEmpty()
                ? notes
                : notes.stream().filter(note -> !removed.contains(note)).toList();
    }

    /**
     * A common-time row of fourteen sixteenth-note thirds and one eighth closes
     * without an extra head when the two enclosing shafts own its rail ink.
     */
    static List<ScoreNoteEvent> removeClosingThirdAliases(
            List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            List<ScoreMeterChange> meters, ScoreMeterChange inheritedMeter,
            byte[] gray, byte[] raw, int width, int height) {
        if (gray == null || raw == null || width < 1 || height < 1
                || gray.length != (long) width * height || raw.length != gray.length) return notes;
        var rows = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var note : notes)
            rows.computeIfAbsent(note.measureIndex(), unused -> new ArrayList<>()).add(note);
        var removed = new HashSet<ScoreNoteEvent>();
        for (var entry : rows.entrySet()) {
            int measure = entry.getKey();
            if (entry.getValue().size() != 31 || measure < 0 || measure >= measures.size()
                    || closedOctavePairCount(meters, inheritedMeter, measure) != 16) continue;
            var alias = closingThirdAlias(entry.getValue(), measures.get(measure), gray, raw, width, height);
            if (alias != null) removed.add(alias);
        }
        return removed.isEmpty()
                ? notes : notes.stream().filter(note -> !removed.contains(note)).toList();
    }

    private static ScoreNoteEvent closingThirdAlias(
            List<ScoreNoteEvent> row, MeasureRegion region, byte[] gray, byte[] raw, int width, int height) {
        float span = (region.right() - region.left()) * width;
        float gap = (region.bottom() - region.top()) * height / 8.2f;
        if (region.cadenceQuarterBeats() != 0 || gap < 11 || gap > 23
                || span < 30 * gap || span > 46 * gap) return null;
        row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var suspicious = row.stream().filter(n -> possibleOctaveAlias(n)
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.stemDirection() == 0 && n.beamCount() == 0
                && n.articulations() == 0).toList();
        if (suspicious.size() != 1) return null;
        var alias = suspicious.get(0);
        int at = row.indexOf(alias);
        if (at < 2 || at > 26 || at % 2 != 0) return null;
        row.remove(at);
        float previous = -1;
        for (int i = 0; i < row.size(); i += 2) {
            var a = row.get(i);
            var b = row.get(i + 1);
            int beams = i == row.size() - 2 ? 1 : 2;
            float x = a.positionInMeasure() * span;
            if (!closingThirdMember(a, beams) || !closingThirdMember(b, beams)
                    || a.octaveShift() != alias.octaveShift() || b.octaveShift() != alias.octaveShift()
                    || Math.abs(a.staffStep() - b.staffStep()) != 2
                    || Math.abs(Math.abs(a.pageY() - b.pageY()) * height - gap) > .28f * gap
                    || b.positionInMeasure() * span - x > .22f * gap
                    || i > 0 && (x - previous < 1.7f * gap || x - previous > 3.9f * gap)) return null;
            previous = x;
        }
        var before = lower(row.get(at - 2), row.get(at - 1));
        var after = lower(row.get(at), row.get(at + 1));
        float left = region.left() * width;
        float ax = left + alias.positionInMeasure() * span, ay = alias.pageY() * height;
        float bx = left + before.positionInMeasure() * span, by = before.pageY() * height;
        float cx = left + after.positionInMeasure() * span, cy = after.pageY() * height;
        for (var plane : List.of(gray, raw)) {
            var budget = new PrintedBeamShafts.Budget(40_000);
            if (!PrintedBeamShafts.at(plane, width, height, ax, ay, gap, budget).isEmpty()
                    || budget.refused()
                    || !octaveRailOwns(plane, width, height, ax, ay, bx, by, cx, cy, gap)) return null;
        }
        return alias;
    }

    private static boolean closingThirdMember(ScoreNoteEvent n, int beams) {
        return regular(n) && n.stemDirection() == -1 && n.beamCount() == beams
                && n.unbeamedDurationBeats() == 0 && n.harmonicSemitones() == 0
                && n.openStringTouch() == null;
    }

    /** An upward closing rail may borrow the preceding shaft as a contradictory downstem. */
    static List<ScoreNoteEvent> removeBeforeHalfAliases(
            List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            List<ScoreMeterChange> meters, ScoreMeterChange inherited,
            byte[] gray, byte[] raw, int width, int height) {
        if (gray == null || raw == null || gray.length != (long) width * height || raw.length != gray.length)
            return notes;
        var rows = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : notes) rows.computeIfAbsent(n.measureIndex(), unused -> new ArrayList<>()).add(n);
        var removed = new HashSet<ScoreNoteEvent>();
        for (var entry : rows.entrySet()) {
            int bar = entry.getKey();
            var row = entry.getValue();
            if (bar < 0 || bar >= measures.size() || row.size() != 19
                    || closedOctavePairCount(meters, inherited, bar) != 16) continue;
            var region = measures.get(bar);
            float gap = (region.bottom() - region.top()) * height / 8.2f;
            float left = region.left() * width, span = (region.right() - region.left()) * width;
            if (region.cadenceQuarterBeats() != 0 || gap < 10 || gap > 25
                    || span < gap * 19 || span > gap * 29) continue;
            row.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var alias = row.get(14);
            if (!regular(alias) || alias.beamCount() != 0 || alias.stemDirection() != -1
                    || alias.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_QUARTER
                    || alias.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || alias.articulations() != 0 || alias.tiedFromPrevious() || alias.boundaryTies() != 0)
                continue;
            row.remove(14);
            if (!plainClosingThirds(row, gap, span)) continue;
            if (upwardRailBeforeHalf(gray, width, height, region, row, alias, left, span, gap)
                    && upwardRailBeforeHalf(raw, width, height, region, row, alias, left, span, gap))
                removed.add(alias);
        }
        return removed.isEmpty() ? notes : notes.stream().filter(n -> !removed.contains(n)).toList();
    }

    private static boolean plainClosingThirds(List<ScoreNoteEvent> row, float gap, float span) {
        float previous = -1;
        for (int i = 0; i < row.size(); i += 2) {
            var a = row.get(i);
            var b = row.get(i + 1);
            float position = a.positionInMeasure() * span;
            if (i > 0 && (position - previous < gap * 1.65f || position - previous > gap * 3.2f)
                    || (b.positionInMeasure() - a.positionInMeasure()) * span > gap * .22f
                    || Math.abs(a.staffStep() - b.staffStep()) != 2) return false;
            previous = position;
            for (var n : List.of(a, b)) {
                if (!regular(n) || n.tiedFromPrevious() || n.boundaryTies() != 0
                        || n.articulations() != 0 || n.harmonicSemitones() != 0 || n.openStringTouch() != null)
                    return false;
                if (i == 16) {
                    if (n.beamCount() != 0 || n.unbeamedDurationBeats() != ScoreNoteEvent.DURATION_HALF
                            || n.stemDirection() != 1) return false;
                } else if (n.beamCount() != 2 || n.unbeamedDurationBeats() != 0
                        || n.stemDirection() != (i < 8 ? -1 : 1)) return false;
            }
        }
        return true;
    }

    private static boolean upwardRailBeforeHalf(
            byte[] ink, int width, int height, MeasureRegion region, List<ScoreNoteEvent> row,
            ScoreNoteEvent alias, float left, float span, float gap) {
        var before = row.get(12).pageY() < row.get(13).pageY() ? row.get(12) : row.get(13);
        var after = row.get(14).pageY() < row.get(15).pageY() ? row.get(14) : row.get(15);
        float x = left + alias.positionInMeasure() * span, y = alias.pageY() * height;
        var budget = new PrintedBeamShafts.Budget(70_000);
        var a = PrintedBeamShafts.at(ink, width, height, left + before.positionInMeasure() * span,
                before.pageY() * height, gap, budget);
        var b = PrintedBeamShafts.at(ink, width, height, left + after.positionInMeasure() * span,
                after.pageY() * height, gap, budget);
        var borrowed = PrintedBeamShafts.at(ink, width, height, x, y, gap, budget);
        if (a.size() != 1 || b.size() != 1 || borrowed.size() != 1) return false;
        var first = a.get(0);
        var last = b.get(0);
        var reused = borrowed.get(0);
        float from = (first.left() + first.right()) * .5f, to = (last.left() + last.right()) * .5f;
        if (first.direction() != -1 || last.direction() != -1 || reused.direction() != 1
                || reused.left() < first.left() - 2 || reused.right() > first.right() + 1
                || x - from < gap * .45f || x - from > gap * .80f || to - x < gap * 1.35f
                || to - from > gap * 3.2f || Math.abs(last.endY() - first.endY()) > gap * .55f) return false;
        float outer = first.endY() + (last.endY() - first.endY()) * ((x - from) / (to - from));
        if (y - outer < gap * .49f || y - outer > gap * .82f
                || !WrappedEighthTriplets.matchesBeamRails(ink, width, height, first, last, gap, 2))
            return false;
        var track = WrappedMeasureBoundaries.verifiedTripletStaff(ink, width, height, region, true);
        if (track == null) return false;
        var bottom = track.at(to);
        var staff = new PlayingTechniqueDetector.Staff(bottom[0] - 4 * bottom[1], bottom[0], bottom[1], 0, 1);
        int edge = PrintedCadenceDurations.boundaryColumn(
                ink, width, staff, region.right() * width + gap * .5f, false, false);
        if (edge < 0) return false;
        for (var half : row.subList(16, 18)) {
            float headX = left + half.positionInMeasure() * span;
            if (edge - headX < gap * 3.4f || edge - headX > gap * 5f
                    || !PrintedCadenceDurations.hollowPocket(
                            ink, width, height, headX, half.pageY() * height, gap)) return false;
        }
        return true;
    }

    private static int closedOctavePairCount(
            List<ScoreMeterChange> meters, ScoreMeterChange inherited, int measure) {
        var used = inherited;
        for (var meter : meters) {
            if (meter.measureIndex() > measure) break;
            used = meter;
        }
        if (used == null || used.denominator() != 4) return 0;
        return switch (used.numerator()) {
            case 3 -> 12;
            case 4 -> 16;
            default -> 0;
        };
    }

    /** The only unpaired readings in a complete octave row may be ink shared with its rails. */
    private static List<ScoreNoteEvent> closedOctaveAliases(
            List<ScoreNoteEvent> row,
            MeasureRegion region,
            int pairs,
            byte[] gray,
            byte[] raw,
            int width,
            int height) {
        float left = region.left() * width, span = (region.right() - region.left()) * width;
        float gap = (region.bottom() - region.top()) * height / 8.2f;
        if (gap < 11 || gap > 23 || span < 30 * gap || span > 53 * gap) return List.of();
        var suspicious = row.stream().filter(SixteenthBeamRailAlias::possibleOctaveAlias).toList();
        if (row.size() - suspicious.size() != pairs * 2) return List.of();
        var notes =
                row.stream()
                        .filter(n -> !suspicious.contains(n))
                        .sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure))
                        .toList();
        var lower = new ArrayList<ScoreNoteEvent>(pairs);
        for (int i = 0; i < notes.size(); i += 2) {
            var a = notes.get(i);
            var b = notes.get(i + 1);
            if (!ordinaryOctaveMember(a)
                    || !ordinaryOctaveMember(b)
                    || a.stemDirection() != b.stemDirection()
                    || Math.abs(a.staffStep() - b.staffStep()) != 7
                    || (b.positionInMeasure() - a.positionInMeasure()) * span > .24f * gap
                    || Math.abs(a.pageY() - b.pageY()) * height < 3.1f * gap
                    || Math.abs(a.pageY() - b.pageY()) * height > 3.9f * gap) return List.of();
            var bottom = lower(a, b);
            if (!lower.isEmpty()) {
                float advance =
                        (bottom.positionInMeasure()
                                        - lower.get(lower.size() - 1).positionInMeasure())
                                * span;
                if (advance < 1.55f * gap || advance > 4.1f * gap) return List.of();
            }
            lower.add(bottom);
        }
        for (var alias : suspicious) {
            boolean proved = false;
            for (int i = 1; i < lower.size(); i++) {
                var before = lower.get(i - 1);
                var after = lower.get(i);
                if (alias.positionInMeasure() <= before.positionInMeasure()
                        || alias.positionInMeasure() >= after.positionInMeasure()) continue;
                if (before.stemDirection() != -1
                        || after.stemDirection() != -1
                        || before.octaveShift() != alias.octaveShift()
                        || after.octaveShift() != alias.octaveShift()) break;
                float ax = left + alias.positionInMeasure() * span, ay = alias.pageY() * height;
                float bx = left + before.positionInMeasure() * span, by = before.pageY() * height;
                float cx = left + after.positionInMeasure() * span, cy = after.pageY() * height;
                proved =
                        octaveRailOwns(gray, width, height, ax, ay, bx, by, cx, cy, gap)
                                && octaveRailOwns(raw, width, height, ax, ay, bx, by, cx, cy, gap);
                break;
            }
            if (!proved) return List.of();
        }
        return suspicious;
    }

    /** A descending quartet can leave a detached reading just before a shared downshaft. */
    private static ScoreNoteEvent closingOctaveBeamTipAlias(
            List<ScoreNoteEvent> row, MeasureRegion bar, byte[] gray, byte[] raw, int width, int height) {
        float span = (bar.right() - bar.left()) * width;
        float left = bar.left() * width;
        float gap = (bar.bottom() - bar.top()) * height / 8.2f;
        if (bar.cadenceQuarterBeats() != 0 || gap < 12 || gap > 23
                || span < 34 * gap || span > 44 * gap) return null;
        var suspects = row.stream().filter(note -> possibleOctaveAlias(note)
                && note.stemDirection() == 1 && note.beamCount() == 0
                && note.articulations() == 0).toList();
        if (suspects.size() != 1) return null;
        var alias = suspects.get(0);
        var heads = row.stream().filter(note -> note != alias)
                .sorted(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).toList();
        var lower = new ArrayList<ScoreNoteEvent>(16);
        int unconfirmedSteps = 0, overreadRails = 0;
        for (int i = 0; i < heads.size(); i += 2) {
            var a = heads.get(i);
            var b = heads.get(i + 1);
            int beams = a.beamCount();
            int steps = Math.abs(a.staffStep() - b.staffStep());
            if (!regular(a) || !regular(b) || beams != b.beamCount()
                    || !(beams == 2 || i < 24 && beams == 3)
                    || a.stemDirection() != -1 || b.stemDirection() != -1
                    || a.harmonicSemitones() != 0 || b.harmonicSemitones() != 0
                    || a.openStringTouch() != null || b.openStringTouch() != null
                    || a.unbeamedDurationBeats() != 0 || b.unbeamedDurationBeats() != 0
                    || a.octaveShift() != b.octaveShift()
                    || Math.abs(a.pageY() - b.pageY()) * height < 3.2f * gap
                    || Math.abs(a.pageY() - b.pageY()) * height > 3.85f * gap
                    || (b.positionInMeasure() - a.positionInMeasure()) * span > .20f * gap) return null;
            if (steps != 7 && (i >= 24 || steps != 6 || a.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                    || b.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP || ++unconfirmedSteps > 1))
                return null;
            if (beams == 3 && ++overreadRails > 1) return null;
            var current = lower(a, b);
            if (i > 0) {
                float advance = (current.positionInMeasure() - lower.get(lower.size() - 1).positionInMeasure()) * span;
                if (advance < 1.7f * gap || advance > 3.7f * gap) return null;
            }
            lower.add(current);
        }
        var before = lower.get(12);
        var after = lower.get(13);
        if (alias.positionInMeasure() <= before.positionInMeasure()
                || alias.positionInMeasure() >= after.positionInMeasure()
                || lower.subList(12, 16).stream().anyMatch(n -> n.octaveShift() != alias.octaveShift()))
            return null;
        float x = left + alias.positionInMeasure() * span, y = alias.pageY() * height;
        for (var plane : List.of(gray, raw)) {
            if (!doubleRailReachesNextShaft(plane, width, height, left, span, lower.subList(12, 16), x, y, gap))
                return null;
        }
        return alias;
    }

    private static boolean doubleRailReachesNextShaft(byte[] ink, int width, int height, float left, float span,
            List<ScoreNoteEvent> ending, float x, float y, float gap) {
        var budget = new PrintedBeamShafts.Budget(100_000);
        var shafts = new ArrayList<PrintedBeamShafts.Shaft>();
        for (var member : ending) {
            var found = PrintedBeamShafts.at(ink, width, height,
                    left + member.positionInMeasure() * span, member.pageY() * height, gap, budget);
            if (found.size() != 1 || found.get(0).direction() != 1) return false;
            shafts.add(found.get(0));
        }
        if (!PrintedBeamShafts.at(ink, width, height, x, y, gap, budget).isEmpty() || budget.refused())
            return false;
        for (int i = 1; i < shafts.size(); i++)
            if (!WrappedEighthTriplets.matchesBeamRails(
                    ink, width, height, shafts.get(i - 1), shafts.get(i), gap, 2)) return false;
        var a = shafts.get(0);
        var b = shafts.get(1);
        float ax = (a.left() + a.right()) * .5f, bx = (b.left() + b.right()) * .5f;
        float slope = (b.endY() - a.endY()) / (bx - ax);
        float depth = b.endY() - slope * (bx - x) - y;
        if (x < b.left() - .25f * gap || x > b.left() || slope < .10f || slope > .31f
                || depth < .52f * gap || depth > .75f * gap
                || y - ending.get(1).pageY() * height < 2.55f * gap) return false;
        int sample = Math.round(.50f * gap);
        int dark = 0, paper = 0;
        for (int i = 2; i <= sample; i++) {
            int col = Math.round(x) - i;
            int ribbon = Math.round(y - i * slope);
            if ((ink[ribbon * width + col] & 255) < 162) dark++;
            int below = Math.round(b.endY() - slope * (bx - col) + .27f * gap);
            if ((ink[below * width + col] & 255) > 205) paper++;
        }
        return dark >= (sample - 1) * .84f && paper >= (sample - 1) * .84f;
    }

    private static boolean ordinaryOctaveMember(ScoreNoteEvent note) {
        return regular(note)
                && note.stemDirection() != 0
                && note.beamCount() == 2
                && note.unbeamedDurationBeats() == 0;
    }

    private static boolean possibleOctaveAlias(ScoreNoteEvent n) {
        return regular(n)
                && !n.tiedFromPrevious()
                && n.boundaryTies() == 0
                && n.harmonicSemitones() == 0
                && n.openStringTouch() == null
                && (n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_NATURAL)
                && ((n.stemDirection() >= 0 && n.beamCount() == 1 && n.unbeamedDurationBeats() == 0)
                        || (n.stemDirection() == 0 && n.beamCount() == 3 && n.unbeamedDurationBeats() == 0)
                        || (n.stemDirection() >= 0
                                && n.beamCount() == 0
                                && n.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER));
    }

    private static boolean octaveRailOwns(
            byte[] ink,
            int width,
            int height,
            float ax,
            float ay,
            float bx,
            float by,
            float cx,
            float cy,
            float gap) {
        float rise = (ay - Math.min(by, cy)) / gap;
        if (ax - bx < .52f * gap || cx - ax < .74f * gap
                || ay - Math.max(by, cy) < 1.7f * gap || rise > 4.48f) return false;
        var budget = new PrintedBeamShafts.Budget(40_000);
        var own = PrintedBeamShafts.at(ink, width, height, ax, ay, gap, budget);
        var a = PrintedBeamShafts.at(ink, width, height, bx, by, gap, budget);
        var b = PrintedBeamShafts.at(ink, width, height, cx, cy, gap, budget);
        if (budget.refused() || a.size() != 1 || b.size() != 1 || own.size() > 1) return false;
        var from = a.get(0);
        var to = b.get(0);
        if (from.direction() != 1 || to.direction() != 1) return false;
        boolean narrowOwnedColumn = false;
        if (own.isEmpty()) {
            if (ax - bx < .74f * gap) return false;
        } else {
            var borrowed = own.get(0);
            // The reverse trace must be enclosed by the genuine downstroke and end at
            // its printed upper octave. A separate upward shaft is a real independent witness.
            if (borrowed.direction() != -1
                    || borrowed.left() < to.left()
                    || borrowed.right() > to.right()
                    || Math.abs(borrowed.endY() - (cy - 3.5f * gap)) > .62f * gap) return false;
            narrowOwnedColumn = borrowed.left() == borrowed.right() && to.left() < to.right()
                    && Math.abs(borrowed.endY() - (cy - 3.5f * gap)) <= .34f * gap;
        }
        if (rise > 4.4f && !narrowOwnedColumn) return false;
        float x0 = (from.left() + from.right()) * .5f, x1 = (to.left() + to.right()) * .5f;
        if (ax <= x0 || ax >= x1 || x1 - x0 < 1.75f * gap || x1 - x0 > 3.9f * gap) return false;
        float slope = (to.endY() - from.endY()) / (x1 - x0);
        if (own.isEmpty() && slope < -.35f) {
            var recovered = clippedDownstrokeEnd(ink, width, height, from, to, gap);
            if (recovered != null) {
                to = recovered;
                slope = (to.endY() - from.endY()) / (x1 - x0);
            }
        }
        float depth = (from.endY() + slope * (ax - x0) - ay) / gap;
        if (Math.abs(slope) > .35f
                || depth < (narrowOwnedColumn ? .27f : .29f)
                || depth > .89f
                || !WrappedEighthTriplets.matchesBeamRails(ink, width, height, from, to, gap, 2)
                || !PrintedTupletBeamOwner.connectedHeads(
                        ink, width, height, bx, by, cx, cy, gap, -1)) return false;
        // A candidate completely contained by the rails leaves the same nearby paper
        // gutter as the independently owned shafts; crossing staff rules may occupy it.
        int fromX = Math.max(from.right() + 3, Math.round(ax - .42f * gap));
        int throughX = Math.min(to.left() - 2, Math.round(ax + .42f * gap));
        if (throughX - fromX < .33f * gap) return false;
        return paperGutter(ink, width, height, x0, from.endY(), slope, fromX, throughX, gap);
    }

    private static boolean paperGutter(byte[] ink, int width, int height, float shaftX, int shaftTip,
            float slope, int fromX, int throughX, float gap) {
        int paperColumns = 0;
        for (int x = fromX; x <= throughX; x++) {
            float y = shaftTip + slope * (x - shaftX);
            int start = Math.round(y + .09f * gap), end = Math.round(y + .52f * gap);
            if (start < 0 || end >= height) return false;
            for (int at = start; at <= end; at++) {
                if ((ink[at * width + x] & 255) > 205) {
                    paperColumns++;
                    break;
                }
            }
        }
        return paperColumns >= (throughX - fromX + 1) * .90f;
    }

    /** Follow a faint continuation through a staff crossing to the attached beam band. */
    private static PrintedBeamShafts.Shaft clippedDownstrokeEnd(
            byte[] ink, int width, int height, PrintedBeamShafts.Shaft left,
            PrintedBeamShafts.Shaft shortRight, float gap) {
        int first = shortRight.endY() + 1;
        int last = shortRight.endY() + Math.round(1.8f * gap);
        if (first < 0 || last + 1 >= height) return null;
        int endpoint = -1;
        for (int y = first; y <= last; y++) {
            int row = y * width;
            boolean continuation = false;
            for (int x = shortRight.left(); x <= shortRight.right(); x++) {
                if ((ink[row + x] & 255) < 208) {
                    continuation = true;
                    break;
                }
            }
            if (!continuation) {
                endpoint = y - 1;
                break;
            }
        }
        if (endpoint < first + .85f * gap || endpoint < left.endY()
                || endpoint > left.endY() + .55f * gap) return null;
        return new PrintedBeamShafts.Shaft(shortRight.left(), shortRight.right(),
                shortRight.startY(), endpoint, shortRight.direction(), shortRight.columns());
    }

    private static boolean regular(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.staffIndex() == 0
                && n.staffCount() == 1
                && n.tupletDivisor() == 1
                && n.augmentationDots() == 0
                && !n.crossStaffBeam()
                && n.leadingRestBeats() == 0
                && n.followingRestBeats() == 0
                && (n.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static boolean possibleAlias(ScoreNoteEvent n) {
        return regular(n)
                && !n.tiedFromPrevious()
                && n.boundaryTies() == 0
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.octaveShift() == 0
                && n.harmonicSemitones() == 0
                && n.openStringTouch() == null
                && ((n.stemDirection() == 0 && n.beamCount() == 2 && n.unbeamedDurationBeats() == 0)
                        || (n.stemDirection() == 1
                                && n.beamCount() == 0
                                && n.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER));
    }

    private static boolean member(ScoreNoteEvent n) {
        return regular(n)
                && n.stemDirection() == -1
                && n.beamCount() >= 2
                && n.beamCount() <= 3
                && n.unbeamedDurationBeats() == 0;
    }

    private static ScoreNoteEvent lower(ScoreNoteEvent a, ScoreNoteEvent b) {
        return a.pageY() > b.pageY() ? a : b;
    }

    private static boolean railOwns(
            byte[] gray,
            int width,
            int height,
            float ax,
            float ay,
            float bx,
            float by,
            float cx,
            float cy,
            float gap) {
        var budget = new PrintedBeamShafts.Budget(30_000);
        if (!PrintedBeamShafts.at(gray, width, height, ax, ay, gap, budget).isEmpty()) return false;
        var a = PrintedBeamShafts.at(gray, width, height, bx, by, gap, budget);
        var b = PrintedBeamShafts.at(gray, width, height, cx, cy, gap, budget);
        if (a.size() != 1
                || b.size() != 1
                || a.get(0).direction() != 1
                || b.get(0).direction() != 1) return false;
        var from = a.get(0);
        var to = b.get(0);
        float startX = (from.left() + from.right()) * .5f, endX = (to.left() + to.right()) * .5f;
        if (endX - startX < gap * 2
                || ax <= startX
                || ax >= endX
                || Math.abs(to.endY() - from.endY()) > gap * .70f) return false;
        float slope = (to.endY() - from.endY()) / (endX - startX);
        float stemEnd = from.endY() + slope * (ax - startX);
        if (stemEnd - ay < gap * .48f
                || stemEnd - ay > gap * .84f
                || !PrintedTupletBeamOwner.connectedHeads(
                        gray, width, height, bx, by, cx, cy, gap, -1)) return false;
        int first = Math.round(startX + gap * .24f), last = Math.round(endX - gap * .24f);
        int limit = last - first + 1;
        int upper = 0, lower = 0, whiteBelow = 0;
        for (int x = first; x <= last; x++) {
            float y = from.endY() + slope * (x - startX);
            int edge = Math.round(y - gap), base = Math.round(y - gap * .26f);
            int below = Math.round(y + gap * .30f);
            if (x < 0 || x >= width || edge < 0 || below >= height) return false;
            if ((gray[edge * width + x] & 255) < 155) upper++;
            if ((gray[base * width + x] & 255) < 155) lower++;
            if ((gray[below * width + x] & 255) > 180) whiteBelow++;
        }
        return upper >= limit * .84f && lower >= limit * .90f && whiteBelow >= limit * .92f;
    }

    // A handwritten single beam can be broadest at its first shaft. Require
    // the upper head, its thin shaft and an uninterrupted rising band exiting
    // the lower candidate, with blank paper behind the tip.
    private static List<ScoreNoteEvent> removeSlopingTips(List<ScoreNoteEvent> notes, List<?> owners,
            List<MeasureRegion> bars, byte[] ink, int w, int h, List<Tip> rejected) {
        if (notes.size() < 2 || notes.size() + rejected.size() < 4 || notes.size() > 2048
                || notes.stream().noneMatch(n -> n.staffCount() >= 3))
            return notes;
        var remove = new java.util.BitSet();
        var upper = new java.util.BitSet();
        var columns = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (plainTip(n) && n.staffStep() >= 2)
                columns.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(i);
        }
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (!plainTip(n) || n.staffStep() > 2 || n.staffStep() < -3
                    || n.measureIndex() < 0 || n.measureIndex() >= bars.size()) continue;
            var b = bars.get(n.measureIndex());
            float span = (b.right() - b.left()) * w;
            int x = Math.round(b.left() * w + span * n.positionInMeasure());
            int y = Math.round(n.pageY() * h);
            for (int j : columns.getOrDefault(n.measureIndex(), List.of())) {
                var a = notes.get(j);
                if (a.staffIndex() != n.staffIndex()
                        || a.staffCount() != n.staffCount()) continue;
                int steps = a.staffStep() - n.staffStep();
                if (steps < 5 || steps > 7) continue;
                int ax = Math.round(b.left() * w + span * a.positionInMeasure());
                int ay = Math.round(a.pageY() * h);
                float gap = 2f * (y - ay) / steps;
                if (gap >= 8 && gap <= 32 && Math.abs(ax - x) <= .4f * gap
                        && x + 1.8f * gap < b.right() * w && singleTip(ink, w, h, x, y, ax, ay, gap)) {
                    remove.set(i);
                    upper.set(j);
                    break;
                }
            }
        }
        if (remove.cardinality() != upper.cardinality() || remove.intersects(upper)) return notes;
        // The mask filter can already have removed a tip. Keep its shaft evidence
        // without adding a phantom event or counting the same owner twice.
        for (var tip : rejected) {
            int owner = -1;
            for (var entry : columns.entrySet()) {
                int m = entry.getKey();
                if (m < 0 || m >= bars.size()) continue;
                var bar = bars.get(m);
                if (tip.x < bar.left() * w || tip.x + 1.8f * tip.gap >= bar.right() * w) continue;
                for (int j : entry.getValue()) {
                    var a = notes.get(j);
                    if (a.staffIndex() != tip.staff || a.staffCount() != tip.count) continue;
                    int ax = Math.round(bar.left() * w + (bar.right() - bar.left()) * w * a.positionInMeasure());
                    int ay = Math.round(a.pageY() * h);
                    int steps = Math.round(2f * (tip.y - ay) / tip.gap);
                    if (steps < 5 || steps > 7 || a.staffStep() - steps < -3 || a.staffStep() - steps > 2) continue;
                    float gap = 2f * (tip.y - ay) / steps;
                    if (gap < 8 || gap > 32 || Math.abs(ax - tip.x) > .4f * gap
                            || !singleTip(ink, w, h, tip.x, tip.y, ax, ay, gap)) continue;
                    owner = owner == -1 ? j : -2;
                }
            }
            if (owner >= 0 && !remove.get(owner)) upper.set(owner);
        }
        if (upper.cardinality() < 2) return notes;
        var result = new ArrayList<>(notes);
        for (int i = upper.nextSetBit(0); i >= 0; i = upper.nextSetBit(i + 1))
            result.set(i, notes.get(i).withBeamAndStem(1, -1, 0));
        for (int i = remove.length() - 1; i >= 0; i = remove.previousSetBit(i - 1)) {
            result.remove(i);
            owners.remove(i);
        }
        return result;
    }

    private static boolean plainTip(ScoreNoteEvent n) {
        return n.staffCount() >= 3 && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.stemDirection() == 0
                && n.beamCount() <= 2 && n.unbeamedDurationBeats() <= 1 && !n.crossStaffBeam()
                && n.augmentationDots() == 0 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0 && n.articulations() == 0
                && n.tupletDivisor() == 1 && n.boundaryTies() == 0 && !n.tiedFromPrevious();
    }

    static boolean singleTip(byte[] ink, int w, int h, int x, int y, int ax, int ay, float gap) {
        if (x < gap || x + 2 * gap >= w || y + gap >= h || ay < gap) return false;
        int pixels = 0, radius = Math.round(.39f * gap);
        for (int row = ay - radius; row <= ay + radius; row++)
            for (int col = ax - radius; col <= ax + radius; col++)
                if ((ink[row * w + col] & 255) < 135) pixels++;
        if (pixels < .35f * gap * gap) return false;
        int left = x - Math.round(.68f * gap), right = x + Math.round(1.74f * gap);
        for (int row = y - Math.round(.5f * gap); row <= y + Math.round(.65f * gap); row++)
            if ((ink[row * w + left] & 255) < 135) return false;
        int count = 0, rows = 0;
        for (int row = ay + Math.round(.65f * gap); row < y - .8f * gap; row++) {
            int centre = Math.round(ax + (x - ax) * (row - ay) / (float)(y - ay));
            int dark = 0;
            for (int col = centre - Math.round(.28f * gap); col <= centre + Math.round(.28f * gap); col++)
                if ((ink[row * w + col] & 255) < 155) dark++;
            if (dark > 0 && dark <= .38f * gap) count++;
            rows++;
        }
        if (count < .82f * rows) return false;
        int first = 0, last = 0, start = x + Math.round(.24f * gap);
        for (int col = start; col <= right; col++) {
            int lo = h, hi = -1;
            for (int row = y - Math.round(1.6f * gap); row <= y + Math.round(.8f * gap); row++) {
                if ((ink[row * w + col] & 255) >= 130) continue;
                if (hi >= 0 && row != hi + 1) return false;
                lo = Math.min(lo, row);
                hi = row;
            }
            if (hi - lo + 1 < .28f * gap || hi - lo + 1 > 1.02f * gap) return false;
            int mid = (hi + lo) / 2;
            if (col == start) first = mid;
            else if (Math.abs(mid - last) > 2) return false;
            last = mid;
        }
        return Math.abs(first - y) < .45f * gap && first - last > .32f * gap && first - last < 1.2f * gap;
    }

}
