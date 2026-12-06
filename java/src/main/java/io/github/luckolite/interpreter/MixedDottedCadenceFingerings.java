// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/** Reads staff - adjacent fingerings at the owners of a mixed dotted triplet and sixteenth figure. */
final class MixedDottedCadenceFingerings {
    // Lower-row targets across the two triplets and the dotted-sixteenth continuation.
    private static final int[] FINGERING_SLOTS = {2, 5, 8, 13};

    private MixedDottedCadenceFingerings() {}

    record Box(int left, int top, int right, int bottom) {
        int width() { return right - left + 1; }
        int height() { return bottom - top + 1; }
        Box union(Box b) {
            return new Box(Math.min(left, b.left), Math.min(top, b.top), Math.max(right, b.right), Math.max(bottom, b.bottom));
        }
    }
    record Glyph(int digit, Box box, int firstRule, int lastRule) {}
    record Proof(int owner, Glyph original, Glyph prepared) {}

    static List< PrintedFingeringDigits.Mark> capture(ScorePageInterpretation score,
            byte[] raw, byte[] prepared, int width, int height) {
        return proofs(score, raw, prepared, width, height).stream()
                .map(p -> new PrintedFingeringDigits.Mark(p.owner(), p.original().digit(),
                        PrintedFingeringDigits.Placement.BELOW))
                .toList();
    }

    static List< Proof> proofs(ScorePageInterpretation score, byte[] raw, byte[] prepared, int width, int height) {
        if (raw == null || prepared == null || raw == prepared || raw.length != (long) width * height
                || raw.length != prepared.length || score.notes().size() > 2048) return List.of();
        var result = new ArrayList< Proof>();
        var notes = score.notes();
        for (int first = 0; first < notes.size();) {
            int bar = notes.get(first).measureIndex(), end = first + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == bar) end++;
            if (bar >= 0 && bar < score.measures().size() && dottedLine(notes.subList(first, end))) {
                var region = score.measures().get(bar);
                float gap = (region.bottom() - region.top()) * height / 8.2f;
                float floor = region.bottom() * height - 2.13f * gap;
                if (gap >= 10 && gap <= 26) {
                    for (int slot : FINGERING_SLOTS) {
                        int owner = first + slot;
                        var head = notes.get(owner);
                        float x = FingeringStaffRuleEvidence.fingeringHeadX(region, head, width);
                        float neighbor = FingeringStaffRuleEvidence.fingeringHeadX(region, notes.get(owner - 1), width);
                        if (x - neighbor < gap * 1.5f || owner + 1 < end
                                && FingeringStaffRuleEvidence.fingeringHeadX(region, notes.get(owner + 1), width) - x
                                    < gap * 1.5f) continue;
                        var a = read(raw, width, height, x, floor, gap);
                        var b = a == null ? null : read(prepared, width, height, x, floor, gap);
                        if (a != null && a.equals(b)) result.add(new Proof(owner, a, b));
                    }
                }
            }
            first = end;
        }
        return List.copyOf(result);
    }

    private static boolean dottedLine(List< ScoreNoteEvent> row) {
        if (row.size() != 14) return false;
        int clef = row.get(0).clefBottomDiatonic();
        float previous = -1;
        for (int i = 0; i < row.size(); i++) {
            var note = row.get(i);
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.staffCount() != 1 || note.staffIndex() != 0 || note.crossStaffBeam()
                    || note.clefBottomDiatonic() != clef || note.stemDirection() == 0
                    || note.tiedFromPrevious() || note.boundaryTies() != 0 || note.harmonicSemitones() != 0
                    || note.openStringTouch() != null || (note.articulations() & NoteOrnament.GRACE) != 0
                    || note.positionInMeasure() <= previous) return false;
            previous = note.positionInMeasure();
            if (i < 6) {
                int sub = i % 3;
                if (note.tupletDivisor() != 3 || note.tupletNormalNotes() != 2
                        || note.beamCount() != (sub == 1 ? 2 : 1)
                        || note.augmentationDots() != (sub == 0 ? 1 : 0)) return false;
            } else if (note.tupletDivisor() != 1 || note.beamCount() != (i % 2 == 0 ? 2 : 3)
                    || note.augmentationDots() != (i % 2 == 0 ? 1 : 0)) return false;
        }
        return true;
    }

    private static Glyph read(byte[] ink, int width, int height, float x, float floor, float gap) {
        int left = Math.round(x - gap * .85f), right = Math.round(x + gap * .88f);
        int top = Math.round(floor - gap * .66f), bottom = Math.round(floor + gap * 2.9f);
        int flank = Math.round(gap * .67f);
        if (left - flank < 0 || right + flank >= width || top < 0 || bottom >= height) return null;
        int stride = right - left + 1, rows = bottom - top + 1;
        var crop = new byte[stride * rows];
        var mask = new BitSet(crop.length);
        int first = -1, last = -1;
        for (int y = top; y <= bottom; y++) {
            int row = y - top;
            System.arraycopy(ink, y * width + left, crop, row * stride, stride);
            if (Math.abs(y - floor) > gap * .4f) continue;
            int west = 0, east = 0;
            for (int i = 1; i <= flank; i++) {
                if ((ink[y * width + left - i] & 255) < 160) west++;
                if ((ink[y * width + right + i] & 255) < 160) east++;
            }
            if (Math.min(west, east) < flank * .72f) continue;
            if (last >= 0 && row != last + 1) return null;
            if (first < 0) first = row;
            last = row;
            mask.set(row * stride, (row + 1) * stride);
            Arrays.fill(crop, row * stride, (row + 1) * stride, (byte)255);
        }
        if (first < 0 || last - first + 1 > gap * .32f) return null;
        var upper = new ArrayList< Box>();
        var lower = new ArrayList< Box>();
        for (var c : RawNumeralComponents.capture(crop, stride, rows, 0, 0, stride - 1, rows - 1,
                155, () -> {}, () -> {}).components()) {
            var box = new Box(c.left, c.top, c.right, c.bottom);
            if (box.left <= 0 || box.right >= stride - 1 || box.top <= 0 || box.bottom >= rows - 1
                    || box.width() < gap * .20f || box.width() > gap * 1.17f
                    || Math.abs(left + (c.left + c.right) * .5f - x) > gap * .40f
                    || c.size() < gap * gap * .027f) continue;
            if (box.bottom == first - 1) upper.add(box);
            if (box.top > last) lower.add(box);
        }
        Glyph result = null;
        for (var box : lower) {
            var combined = box;
            if (box.top == last + 1) {
                for (var edge : lower) {
                    if (edge.top == last + 1 && edge.height() <= gap * .2f
                            && edge.left <= box.right && box.left <= edge.right + 2) combined = combined.union(edge);
                }
                for (var a : upper)
                    if (a.left <= box.right && box.left <= a.right) combined = combined.union(a);
            }
            if (combined.width() < gap * .40f || combined.height() < gap * .82f
                    || combined.height() > gap * 1.45f || combined.width() > gap * 1.17f) continue;
            var fit = JoinedDigitTemplates.inspect(crop, stride, rows, mask, combined.left, combined.top,
                    combined.right, combined.bottom, () -> {});
            if (fit == null) continue;
            int digit = fit.digit();
            if (digit < 0 && combined.top > last && fit.scores()[3] >= .65f
                    && fit.scores()[3] >= fit.best() - .055f && detachedThree(crop, stride, mask, combined, fit))
                digit = 3;
            if (digit < 0 && combined.top < first && fit.scores()[2] == fit.best() && fit.best() >= .53f
                    && crossedTwo(crop, stride, mask, combined)) digit = 2;
            if (digit < 0 && combined.top < first && fit.scores()[4] == fit.best() && fit.best() >= .63f
                    && fit.best() - fit.runner() >= .05f) digit = 4;
            if (digit < 1 || digit > 4) continue;
            var proof = new Glyph(digit, new Box(left + combined.left, top + combined.top, left + combined.right,
                    top + combined.bottom), top + first, top + last);
            if (result != null && !proof.equals(result)) return null;
            result = proof;
        }
        return result;
    }

    private static boolean detachedThree(byte[] crop, int stride, BitSet mask, Box box, JoinedDigitTemplates.Reading fit) {
        int l = box.left, t = box.top, width = box.width(), height = box.height();
        return FingeringThreeInk.opening(crop, stride, mask, l, t, width, height, .14f, .48f)
                && (FingeringThreeInk.proves(crop, stride, mask, l, t, box.right, box.bottom, fit)
                        || FingeringThreeInk.opening(crop, stride, mask, l, t, width, height, .54f, .86f));
    }

    private static boolean crossedTwo(byte[] crop, int stride, BitSet mask, Box box) {
        int width = box.width(), height = box.height();
        int diagonal = 0, foot = 0;
        for (int y = box.top + 1; y < box.bottom; y++) {
            if (mask.get(y * stride + box.left)) continue;
            float fraction = (y - box.top) / (float) (height - 1);
            int ink = 0, left = 0, middle = 0;
            for (int x = box.left; x <= box.right; x++) {
                if ((crop[y * stride + x] & 255) >= 170) continue;
                ink++;
                if (x < box.left + width * .35f) left++;
                else if (x < box.left + width * .68f) middle++;
            }
            if (fraction >= .45f && fraction <= .68f && middle >= 2
                    && left + middle >= width * .28f && ink <= width * .68f) diagonal++;
            if (fraction >= .66f && fraction <= .93f && ink >= width * .76f) foot++;
        }
        return diagonal >= 2 && foot >= 3;
    }
}
