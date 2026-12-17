// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

/** Retains independently proved fingering ink around the bottom rule at dotted beam terminals. */
final class RuledBeamTerminalFingerings {
    private RuledBeamTerminalFingerings() {}

    record Glyph(int directDigit, int left, int top, int right, int bottom, int firstRule, int lastRule,
            float[] samples, BitSet visible, boolean possibleTwo, boolean possibleThree) {
        boolean agrees(Glyph other) {
            return other != null && Math.abs(left - other.left) <= 2 && Math.abs(right - other.right) <= 2
                    && Math.abs(top - other.top) <= 2 && Math.abs(bottom - other.bottom) <= 2
                    && Math.abs(firstRule - other.firstRule) <= 1 && Math.abs(lastRule - other.lastRule) <= 1;
        }
    }

    record Proof(int owner, int digit, Glyph raw, Glyph prepared) {}
    private record Pair(int owner, Glyph raw, Glyph prepared) {}
    private record Row(int left, int right, int count) {}

    static List<PrintedFingeringDigits.Mark> retain(List<PrintedFingeringDigits.Mark> existing,
            ScorePageInterpretation score, byte[] raw, byte[] prepared, int width, int height) {
        var owners = new HashSet<Integer>();
        for (var mark : existing)
            if (mark.placement() == PrintedFingeringDigits.Placement.BELOW) owners.add(mark.noteIndex());
        var result = new ArrayList<>(existing);
        for (var proof : proofs(score, raw, prepared, width, height))
            if (owners.add(proof.owner()))
                result.add(new PrintedFingeringDigits.Mark(
                        proof.owner(), proof.digit(), PrintedFingeringDigits.Placement.BELOW));
        if (result.size() == existing.size()) return existing;
        result.sort(Comparator.comparingInt(PrintedFingeringDigits.Mark::noteIndex)
                .thenComparing(PrintedFingeringDigits.Mark::placement));
        return List.copyOf(result);
    }

    static List<Proof> proofs(ScorePageInterpretation score, byte[] raw, byte[] prepared, int width, int height) {
        if (raw == null || prepared == null || raw == prepared || raw.length != (long) width * height
                || raw.length != prepared.length || score.notes().size() > 2048) return List.of();
        var candidates = new ArrayList<Pair>();
        var notes = score.notes();
        for (int start = 0; start < notes.size();) {
            int measure = notes.get(start).measureIndex(), end = start + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == measure) end++;
            var line = notes.subList(start, end);
            int stride = line.size() == 12 && closedDottedBeams(line, 3) ? 3
                    : line.size() == 16 && closedDottedBeams(line, 4) ? 4 : 0;
            if (stride > 0) capture(candidates, score.measures().get(measure), line, start, stride,
                    raw, prepared, width, height);
            if (stride == 0 && line.size() == 16)
                captureStemTurn(candidates, score.measures().get(measure), line, start,
                        raw, prepared, width, height);
            start = end;
        }

        var twos = new ArrayList<Pair>();
        var threes = new ArrayList<Pair>();
        for (var pair : candidates) {
            if (pair.raw().directDigit() == 2 && pair.prepared().directDigit() == 2) twos.add(pair);
            if (pair.raw().directDigit() == 3 && pair.prepared().directDigit() == 3) threes.add(pair);
        }
        var result = new ArrayList<Proof>();
        for (var pair : candidates) {
            var a = pair.raw();
            var b = pair.prepared();
            int digit = a.directDigit() == b.directDigit() ? a.directDigit() : -1;
            if (digit < 0 && a.possibleTwo() && b.possibleTwo() && matching(pair, twos, .80f)) digit = 2;
            if (digit < 0 && a.possibleThree() && b.possibleThree() && matching(pair, threes, .88f)) digit = 3;
            if (digit > 0) result.add(new Proof(pair.owner(), digit, a, b));
        }
        return List.copyOf(result);
    }

    private static void captureStemTurn(List<Pair> candidates, MeasureRegion region,
            List<ScoreNoteEvent> line, int start, byte[] raw, byte[] prepared, int width, int height) {
        int first = line.get(0).staffStep();
        for (int i = 0; i < line.size(); i++) {
            var note = line.get(i);
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.staffCount() != 1 || note.crossStaffBeam() || note.tiedFromPrevious()
                    || note.boundaryTies() != 0 || note.tupletDivisor() != 1
                    || (note.articulations() & NoteOrnament.GRACE) != 0
                    || note.staffStep() != first + i / 2 + 2 * (i % 2)
                    || note.stemDirection() != (i < 8 ? 1 : -1)
                    || note.augmentationDots() != (i % 2 == 0 ? 1 : 0)
                    || note.beamCount() != (i % 2 == 0 ? 2 : 3)) return;
        }
        float gap = (region.bottom() - region.top()) * height / 8.2f;
        if (gap < 12 || gap > 24) return;
        var left = line.get(7);
        float x = FingeringStaffRuleEvidence.fingeringHeadX(region, left, width);
        float low = FingeringStaffRuleEvidence.fingeringHeadX(region, line.get(6), width);
        float high = FingeringStaffRuleEvidence.fingeringHeadX(region, line.get(8), width);
        if (x - low < gap * 1.6f || high - x < gap * 1.6f) return;
        float floor = region.bottom() * height - 2.23f * gap;
        var a = read(raw, width, height, x, floor, gap, false);
        if (a == null || !a.possibleTwo()) return;
        var b = read(prepared, width, height, x, floor, gap, false);
        if (a.agrees(b) && b.possibleTwo()) candidates.add(new Pair(start + 7, a, b));
    }

    private static void capture(List<Pair> candidates, MeasureRegion region, List<ScoreNoteEvent> notes,
            int firstOwner, int stride, byte[] raw, byte[] prepared, int width, int height) {
        float spacing = (region.bottom() - region.top()) * height / 8.2f;
        if (spacing < 10 || spacing > 26) return;
        float floor = region.bottom() * height - 2.13f * spacing;
        for (int i = stride - 1; i < notes.size(); i += stride) {
            var head = notes.get(i);
            float x = FingeringStaffRuleEvidence.fingeringHeadX(region, head, width);
            float closest = FingeringStaffRuleEvidence.fingeringHeadX(region, notes.get(i - 1), width);
            if (x - closest < spacing * 1.58f || i + 1 < notes.size()
                    && FingeringStaffRuleEvidence.fingeringHeadX(region, notes.get(i + 1), width)
                            - x < spacing * 1.58f) continue;
            var original = read(raw, width, height, x, floor, spacing, stride == 3);
            if (original == null) continue;
            var normalized = read(prepared, width, height, x, floor, spacing, stride == 3);
            if (original.agrees(normalized)) candidates.add(new Pair(firstOwner + i, original, normalized));
        }
    }

    private static boolean closedDottedBeams(List<ScoreNoteEvent> notes, int stride) {
        int clef = notes.get(0).clefBottomDiatonic(), stem = notes.get(0).stemDirection();
        if (stem == 0 || stride == 4 && stem != -1) return false;
        float previous = -1;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.staffCount() != 1 || n.staffIndex() != 0 || n.crossStaffBeam()
                    || n.clefBottomDiatonic() != clef || n.stemDirection() != stem
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.harmonicSemitones() != 0
                    || n.openStringTouch() != null || (n.articulations() & NoteOrnament.GRACE) != 0
                    || n.positionInMeasure() <= previous) return false;
            previous = n.positionInMeasure();
            int pos = i % stride;
            if (stride == 3) {
                if (n.tupletDivisor() != 3 || n.tupletNormalNotes() != 2
                        || n.beamCount() != (pos == 1 ? 2 : 1)
                        || n.augmentationDots() != (pos == 0 ? 1 : 0)) return false;
            } else if (n.tupletDivisor() != 1 || (n.beamCount() != (pos % 2 == 0 ? 2 : 3)
                    && !(pos % 2 == 1 && n.beamCount() == 2))
                    || n.augmentationDots() != (pos % 2 == 0 ? 1 : 0)) return false;
        }
        return true;
    }

    private static Glyph read(byte[] ink, int width, int height, float x, float floor, float gap, boolean triplet) {
        int left = Math.round(x - .72f * gap), right = Math.round(x + .77f * gap);
        int top = Math.round(floor - .74f * gap), bottom = Math.round(floor + 2.15f * gap);
        int flank = Math.round(.66f * gap);
        if (left - flank < 0 || right + flank >= width || top < 0 || bottom >= height) return null;
        int w = right - left + 1, h = bottom - top + 1;
        var mask = new BitSet(w * h);
        var raster = new byte[w * h];
        var rows = new Row[h];
        int firstRule = -1, lastRule = -1;
        for (int row = 0; row < h; row++) {
            int y = top + row;
            System.arraycopy(ink, y * width + left, raster, row * w, w);
            if (Math.abs(y - floor) <= .33f * gap && isRule(ink, width, left, right, y, flank)) {
                if (lastRule >= 0 && row != lastRule + 1) return null;
                if (firstRule < 0) firstRule = row;
                lastRule = row;
                mask.set(row * w, (row + 1) * w);
                continue;
            }
            rows[row] = readRow(raster, w, row);
        }
        if (firstRule < 0 || lastRule - firstRule + 1 > gap * .30f) return null;
        Glyph found = null;
        for (int row = 0; row < h;) {
            Row start = rows[row];
            if (start == null) {
                row++;
                continue;
            }
            int from = row, end = row, low = start.left(), high = start.right(), mass = start.count();
            while (++row < h) {
                if (row >= firstRule && row <= lastRule) continue;
                Row next = rows[row];
                // The first or last row beside a sloped rule can have only one clean flank.
                if (next == null && row == firstRule - 1 && from < row && rows[lastRule + 1] != null) continue;
                if (next == null && row == lastRule + 1 && from < firstRule && rows[row + 1] != null) continue;
                if (next == null || next.left() > high + 2 || next.right() < low - 2) break;
                end = row;
                low = Math.min(low, next.left());
                high = Math.max(high, next.right());
                mass += next.count();
            }
            int glyphWidth = high - low + 1, glyphHeight = end - from + 1;
            if (from == 0 || end == h - 1 || end <= lastRule || from > lastRule + gap
                    || glyphHeight < gap * .88f || glyphHeight > gap * 1.50f
                    || glyphWidth < gap * .35f || glyphWidth > gap * 1.15f
                    || Math.abs(left + (low + high) * .5f - x) > gap * .30f
                    || mass < glyphWidth * glyphHeight * .27f) continue;
            var glyph = classify(raster, w, mask, low, from, high, end, left, top, firstRule, lastRule, gap, triplet);
            if (glyph == null) continue;
            if (found != null) return null;
            found = glyph;
        }
        return found;
    }

    private static Row readRow(byte[] raster, int stride, int row) {
        int low = stride, high = -1, count = 0;
        for (int x = 0; x < stride; x++) {
            if ((raster[row * stride + x] & 255) >= 155) continue;
            low = Math.min(low, x);
            high = x;
            count++;
        }
        return low > 0 && high < stride - 1 && count >= 2 && count >= (high - low + 1) * .55f
                ? new Row(low, high, count) : null;
    }

    private static Glyph classify(byte[] raster, int stride, BitSet mask, int left, int top, int right, int bottom,
            int pageX, int pageY, int firstRule, int lastRule, float gap, boolean triplet) {
        var fit = JoinedDigitTemplates.inspect(raster, stride, raster.length / stride, mask, left, top, right, bottom, () -> {});
        if (fit == null || fit.independentInk() < 32) return null;
        int width = right - left + 1, height = bottom - top + 1;
        boolean openTop = FingeringThreeInk.opening(raster, stride, mask, left, top, width, height, .16f, .45f);
        boolean openBottom = FingeringThreeInk.opening(raster, stride, mask, left, top, width, height, .55f, .86f);
        boolean ruled = top < firstRule && bottom > lastRule;
        boolean possibleThree = triplet && !ruled && openTop && fit.scores()[3] >= .65f;
        boolean possibleTwo = (!triplet || ruled) && width >= gap * .67f && fit.scores()[2] >= .56f
                && (!triplet || fit.scores()[2] == fit.best()
                        && fit.best() >= .625f && fit.best() - fit.runner() >= .032f);
        int digit = -1;
        if (triplet && ruled && width <= gap * .76f && fit.scores()[1] == fit.best()
                && fit.best() >= .60f && fit.best() - fit.runner() >= .055f) digit = 1;
        if (possibleThree && openBottom) digit = 3;
        if (possibleTwo && fit.scores()[2] == fit.best() && fit.best() >= .625f
                && fit.best() - fit.runner() >= .032f) digit = 2;
        if (digit < 0 && !possibleTwo && !possibleThree) return null;
        var samples = MatchedDetachedThreeShape.vector(raster, stride, left, top, right, bottom);
        var visible = new BitSet(samples.length / 16);
        int sampleRows = samples.length / 16;
        for (int y = 0; y < sampleRows; y++) {
            float at = top + (y + .5f) * height / sampleRows - .5f;
            if (at <= firstRule - 1 || at >= lastRule + 1) visible.set(y);
        }
        float white = 0;
        for (float value : samples) white = Math.min(white, value);
        for (int i = 0; i < samples.length; i++) samples[i] -= white;
        return new Glyph(digit, pageX + left, pageY + top, pageX + right, pageY + bottom,
                pageY + firstRule, pageY + lastRule, samples, visible, possibleTwo, possibleThree);
    }

    private static boolean matching(Pair candidate, List<Pair> references, float threshold) {
        int matches = 0;
        for (var ref : references) {
            if (!similar(candidate.raw(), ref.raw(), threshold)
                    || !similar(candidate.prepared(), ref.prepared(), threshold)) continue;
            if (++matches == 2) return true;
        }
        return false;
    }

    private static boolean similar(Glyph a, Glyph b, float threshold) {
        float aa = 0, bb = 0, dot = 0;
        var common = (BitSet) a.visible().clone();
        common.and(b.visible());
        if (common.cardinality() < 13) return false;
        for (int y = common.nextSetBit(0); y >= 0; y = common.nextSetBit(y + 1)) {
            for (int i = y * 16; i < (y + 1) * 16; i++) {
                float x = a.samples()[i], z = b.samples()[i];
                aa += x * x;
                bb += z * z;
                dot += x * z;
            }
        }
        return dot > 0 && dot * dot >= threshold * threshold * aa * bb;
    }

    private static boolean isRule(byte[] raster, int stride, int left, int right, int y, int flank) {
        int west = 0, east = 0;
        for (int i = 1; i <= flank; i++) {
            if ((raster[y * stride + left - i] & 255) < 160) west++;
            if ((raster[y * stride + right + i] & 255) < 160) east++;
        }
        return Math.min(west, east) >= flank * .76f;
    }
}
