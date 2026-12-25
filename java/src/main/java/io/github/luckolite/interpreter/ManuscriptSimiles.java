// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Distinguish faint handwritten repeat slashes from the much darker vertical
 * shafts of a repeated chord accompaniment. The page must confirm both shapes. */
final class ManuscriptSimiles {
    private ManuscriptSimiles() {}

    record Result(ScorePageInterpretation score, List<PrintedMeasureRepeatGlyphs.Glyph> glyphs) {}
    private record Chord(int x, int lower, int upper) {}

    static Result read(ScorePageInterpretation score, byte[] ink, int width, int height) {
        if (score.notes().size() < 3 || ink == null || width <= 0 || height <= 0 || ink.length != (long) width * height
                || score.measures().size() < 4 || !score.meterChanges().isEmpty() || score.openingPickup()
                || !score.playbackDirections().isEmpty() || !score.multiRestGroups().isEmpty()) return null;
        for (var n : score.notes()) if (n.staffCount() != 1 || n.beamCount() != 0 || n.tupletDivisor() != 1
                || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.augmentationDots() != 0
                || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || n.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(n)) return null;
        var glyphs = new ArrayList<PrintedMeasureRepeatGlyphs.Glyph>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        var rests = new ArrayList<ScoreRestEvent>();
        int anchors = 0;
        for (int m = 0; m < score.measures().size(); m++) {
            var b = score.measures().get(m);
            float g = (b.bottom() - b.top()) * height / 8;
            int mid = Math.round((b.top() + b.bottom()) * height / 2);
            int left = Math.round(b.left() * width), right = Math.round(b.right() * width);
            if (!Float.isFinite(g) || g < 12 || g > 35 || left < 0 || right > width || mid < 4*g || mid + 4*g >= height
                    || right - left < 10*g || right - left > 28*g || b.cadenceQuarterBeats() != 0) return null;
            var raster = new Raster(ink, width, left, right, mid, g);
            var shafts = raster.shafts();
            if (shafts.isEmpty() && m > 0 && raster.slash()) {
                for (var r : score.rests()) if (r.measureIndex() == m) return null;
                for (var n : score.notes()) if (n.measureIndex() == m
                        && (Math.abs(n.positionInMeasure() - .5f) > .24f || n.stemDirection() != 0)) return null;
                glyphs.add(new PrintedMeasureRepeatGlyphs.Glyph(m, left, mid - Math.round(2*g),
                        right, mid + Math.round(2*g), g));
                continue;
            }
            if (shafts.size() != 2) return null;
            var a = raster.chord(shafts.get(0));
            var c = raster.chord(shafts.get(1));
            if (a == null || c == null || c.lower != a.lower || c.upper != a.upper
                    || c.x - a.x < 2*g || c.x - a.x > 7*g) return null;
            int rest = raster.rest(a.x);
            if (rest < 0) return null;
            rests.add(new ScoreRestEvent(m, Math.max(.02f, (rest - left) / (float)(right - left)),
                    mid / (float)height, 2*g/height, 0, 1, 1));
            for (var r : score.rests()) if (r.measureIndex() == m && !(r.durationBeats() == .25
                    && Math.abs(left + (right-left)*r.positionInMeasure() - c.x) < g)) return null;
            // Preserve any other source attack. Only a stemless alias on the
            // printed rest or a member of these two inked columns may be replaced.
            for (var n : score.notes()) if (n.measureIndex() == m) {
                float x = left + n.positionInMeasure() * (right - left);
                if (n.stemDirection() == 0 && Math.abs(x - rest) < 1.5f*g) continue;
                if (Math.min(Math.abs(x - a.x), Math.abs(x - c.x)) >= g
                        || n.staffStep() != a.lower && n.staffStep() != a.upper) return null;
            }
            for (var chord : List.of(a, c)) for (int step : new int[] {chord.lower, chord.upper}) {
                float x = (chord.x - left) / (float)(right - left);
                int owner = -1;
                for (int i = 0; i < score.notes().size(); i++) {
                    var n = score.notes().get(i);
                    if (n.measureIndex() == m && n.staffStep() == step
                            && Math.abs(n.positionInMeasure() - x) * (right - left) < g) owner = i;
                }
                if (owner >= 0) anchors++;
                var n = new ScoreNoteEvent(m, x, step, 0, 1, (mid + (4-step)*g/2)/height,
                        false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1);
                notes.add(chord == a ? n.withLeadingRest(1) : n);
                owners.add(owner);
            }
        }
        if (glyphs.size() < 2 || rests.size() < 2 || anchors < 3) return null;
        return new Result(score.withNotes(notes, owners).withRests(rests)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4))), glyphs);
    }

    private record Raster(byte[] ink, int w, int left, int right, int mid, float g) {
        boolean dark(int x, int y) {
            return (ink[y*w+x] & 255) < 105;
        }

        List<Integer> shafts() {
            var found = new ArrayList<Integer>();
            int last = -100;
            for (int x = left + Math.round(g); x < right - g; x++) {
                int hits = 0;
                for (int y = mid - Math.round(3*g); y < mid + 3*g; y++) if (dark(x,y)) hits++;
                if (hits < 1.65f*g) continue;
                if (x - last > g) found.add(x);
                last = x;
                if (found.size() > 2) break;
            }
            return found;
        }

        Chord chord(int x) {
            int top = -1, bottom = -1, start = -1;
            for (int y = mid - Math.round(3*g); y < mid + 3*g; y++) {
                int span = 0;
                for (int dx = -Math.round(g); dx <= g; dx++) if (x + dx < right && dark(x + dx, y)) span++;
                if (span >= .48f*g) {
                    if (start < 0) start = y;
                } else if (start >= 0) {
                    if (y - start >= .32f*g) {
                        if (y - start > .82f*g) return null;
                        int step = 4 + Math.round((2*mid - start - y + 1)/g);
                        if (top < 0) top = step;
                        else if (bottom < 0) bottom = step;
                        else return null;
                    }
                    start = -1;
                }
            }
            if (bottom < 0 || top <= bottom || top > 8) return null;
            return new Chord(x, bottom, top);
        }

        int rest(int x) {
            int from = Math.max(Math.max(0, left - Math.round(4*g)), x - Math.round(6*g));
            int to = x - Math.round(1.4f*g);
            int first = -1, last = -1, mass = 0;
            if (to <= from) return -1;
            int[] vertical = new int[to - from];
            for (int y = mid - Math.round(g); y < mid + 1.5f*g; y++) {
                int span = 0;
                for (int i = from; i < to; i++) if ((ink[y*w+i] & 255) < 128) span++;
                if (span > 1.5f*g) continue;
                for (int i = from; i < to; i++) if ((ink[y*w+i] & 255) < 128) vertical[i-from]++;
            }
            for (int i = from; i < to; i++) {
                int hits = vertical[i-from];
                if (hits < 2) continue;
                if (first < 0) first = i;
                last = i;
                mass += hits;
            }
            return last-first > 1.4f*g && last-first < 4.5f*g && mass > .28f*g*g
                    && mass < 1.4f*g*g ? (last + first)/2 : -1;
        }

        boolean slash() {
            // A sloping stroke must pass between two detached opposing spots.
            int center = (left + right)/2;
            for (int cy = mid - Math.round(g); cy < mid + g; cy += 2)
                for (int cx = center - Math.round(2.55f*g); cx < center + 2.55f*g; cx += 2)
                    for (float slope : new float[] {1.2f, 1.5f, 1.8f, 2.1f}) {
                        int rows = 0;
                        for (int dy = -Math.round(.9f*g); dy <= .9f*g; dy++) {
                            int x = Math.round(cx - dy*slope);
                            for (int dx = -Math.round(.2f*g); dx <= .2f*g; dx++)
                                if (x + dx >= left && x + dx < right && dark(x + dx, cy + dy)) { rows++; break; }
                        }
                        if (rows >= 1.25f*g && spot(cx, cy, -1) && spot(cx, cy, 1)) return true;
                    }
            return false;
        }

        boolean spot(int x, int y, int side) {
            int mass = 0;
            for (int dy = Math.round(.22f*g); dy < g; dy++)
                for (int dx = Math.round(.24f*g); dx < 1.5f*g; dx++)
                    if (dark(x + side*dx, y + side*dy)) mass++;
            return mass > .055f*g*g && mass < .4f*g*g;
        }
    }
}
