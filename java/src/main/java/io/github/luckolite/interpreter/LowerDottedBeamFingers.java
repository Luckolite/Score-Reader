// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.PrintedFingeringDigits.Head;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Mark;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Placement;
import io.github.luckolite.interpreter.PrintedFingeringWordEvidence.WordDigit;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;

/** Reads lower fingering digits attached to fully owned dotted-beam terminals. */
final class LowerDottedBeamFingers {
    private LowerDottedBeamFingers() {}

    record Proof(int owner, int digit, TerminalDigitCrop raw, TerminalDigitCrop prepared) {}

    static List<Mark> retain(List<Mark> existing, ScorePageInterpretation score,
            byte[] raw, byte[] normalized, int width, int height) {
        var result = new ArrayList<>(existing);
        var occupied = new HashSet<Integer>();
        for (var mark : existing) if (mark.placement() == Placement.BELOW) occupied.add(mark.noteIndex());
        for (var proof : proofs(existing, score, raw, normalized, width, height))
            if (occupied.add(proof.owner())) result.add(new Mark(proof.owner(), proof.digit(), Placement.BELOW));
        return result.size() == existing.size() ? existing : List.copyOf(result);
    }

    static List<Proof> proofs(List<Mark> marks, ScorePageInterpretation score,
            byte[] raw, byte[] normalized, int width, int height) {
        var notes = score.notes();
        if (raw == null || normalized == null || raw == normalized || raw.length != (long) width * height
                || normalized.length != raw.length || notes.isEmpty() || notes.size() > 2048) return List.of();
        var result = new ArrayList<Proof>();
        var indexed = new Head[notes.size()];
        for (int i = 0; i < notes.size(); i++) indexed[i] = printedHead(score, i, width, height);
        List<TerminalDigitReference> references = null;
        for (int first = 0; first + 11 < notes.size();) {
            int m = notes.get(first).measureIndex(), end = first + 1;
            while (end < notes.size() && notes.get(end).measureIndex() == m) end++;
            if (end - first == 12 && score.rests().stream().noneMatch(rest -> rest.measureIndex() == m)) {
                var row = notes.subList(first, end);
                if (dottedTriplets(row)) {
                    var region = score.measures().get(m);
                    var a = WrappedMeasureBoundaries.verifiedTripletStaff(raw, width, height, region, true);
                    var b = WrappedMeasureBoundaries.verifiedTripletStaff(normalized, width, height, region, true);
                    if (a != null && b != null) {
                        if (references == null)
                            references = terminalDigitReferences(marks, indexed, raw, normalized, width, height);
                        for (int i = first + 2; i < end; i += 3) {
                            var one = terminalDigitShape(raw, width, height, indexed[i], a);
                            var two = terminalDigitShape(normalized, width, height, indexed[i], b);
                            if (one == null || two == null || !one.crop().agrees(two.crop())) continue;
                            int digit = matchTerminalDigit(one, references, m, false);
                            if (digit > 0 && digit == matchTerminalDigit(two, references, m, true))
                                result.add(new Proof(i, digit, one.crop(), two.crop()));
                        }
                    }
                } else if (turningDottedSixteenths(row)) {
                    for (int i = end - 2; i < end; i++) {
                        var head = indexed[i];
                        float gap = (float) ((head.bottom() - head.top()) / 8.2);
                        var a = beyondBeamDigitBox(raw, width, height, head, gap);
                        var b = beyondBeamDigitBox(normalized, width, height, head, gap);
                        if (a == null || b == null || !a.agrees(b)) continue;
                        int digit = detachedDigit(raw, width, height, a);
                        if (digit != 0 && digit == detachedDigit(normalized, width, height, b))
                            result.add(new Proof(i, digit, cropOf(a), cropOf(b)));
                    }
                }
            }
            first = end;
        }
        return List.copyOf(result);
    }

    private static TerminalDigitCrop cropOf(WordDigit box) {
        return new TerminalDigitCrop(box.left(), box.top(), box.right(), box.bottom());
    }

    private static int detachedDigit(byte[] ink, int width, int height, WordDigit box) {
        var mask = new BitSet();
        var fit = JoinedDigitTemplates.inspect(ink, width, height, mask,
                box.left(), box.top(), box.right(), box.bottom(), () -> {});
        if (fit == null) return 0;
        if ((fit.digit() == 2 || fit.digit() == 3) && fit.best() >= .67f && fit.best() - fit.runner() >= .065f)
            return fit.digit();
        return FingeringThreeInk.proves(ink, width, mask, box.left(), box.top(), box.right(), box.bottom(), fit) ? 3 : 0;
    }

    private static boolean dottedTriplets(List<ScoreNoteEvent> row) {
        for (int i = 0; i < row.size(); i++) {
            var note = row.get(i);
            if (!ordinary(note) || note.stemDirection() != -1 || note.staffStep() < 6
                    || note.tupletDivisor() != 3 || note.tupletNormalNotes() != 2
                    || note.augmentationDots() != (i % 3 == 0 ? 1 : 0)
                    || note.beamCount() != (i % 3 == 1 ? 2 : 1)) return false;
        }
        return true;
    }

    private static boolean turningDottedSixteenths(List<ScoreNoteEvent> row) {
        for (int i = 0; i < row.size(); i++) {
            var note = row.get(i);
            if (!ordinary(note) || note.tupletDivisor() != 1 || note.stemDirection() != (i < 8 ? 1 : -1)
                    || note.augmentationDots() != (i % 2 == 0 ? 1 : 0)
                    || note.beamCount() != (i % 2 == 0 ? 2 : 3)
                    || i > 0 && note.staffStep() < row.get(i - 1).staffStep()) return false;
        }
        return true;
    }

    private static boolean ordinary(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.staffCount() == 1 && note.staffIndex() == 0 && !note.crossStaffBeam()
                && !note.tiedFromPrevious() && note.boundaryTies() == 0 && note.harmonicSemitones() == 0
                && note.openStringTouch() == null && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static Head printedHead(ScorePageInterpretation score, int index, int width, int height) {
        var note = score.notes().get(index);
        var bar = score.measures().get(note.measureIndex());
        float x = (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
        double top = (double) bar.top() * height, bottom = (double) bar.bottom() * height;
        return new Head(index, note, x, note.pageY() * height, 0, top, bottom, (bottom - top) / 8,
                note.openStringTouch() != null || note.harmonicSemitones() != 0);
    }

    private record TerminalDigitReference(int digit, int measure, float[] raw, float[] normalized) {}
    private record TerminalDigitShape(float[] pixels, BitSet maskedRows, int literal, boolean narrow, TerminalDigitCrop crop) {}
    record TerminalDigitCrop(int left, int top, int right, int bottom) {
        boolean agrees(TerminalDigitCrop other) {
            return Math.abs(left - other.left) <= 2 && Math.abs(right - other.right) <= 2
                    && Math.abs(top - other.top) <= 2 && Math.abs(bottom - other.bottom) <= 2;
        }

        float[] samples(byte[] ink, int width) {
            return MatchedDetachedThreeShape.vector(ink, width, left, top, right, bottom);
        }

        boolean provesThree(byte[] ink, int width, int height) {
            var mask = new BitSet();
            var fit = JoinedDigitTemplates.inspect(ink, width, height, mask, left, top, right, bottom, () -> {});
            return fit != null && (fit.digit() == 3
                    || FingeringThreeInk.proves(ink, width, mask, left, top, right, bottom, fit));
        }
    }

    private static boolean readsDetachedTwo(TerminalDigitCrop box, byte[] raster, int width, int height) {
        var read = JoinedDigitTemplates.inspect(raster, width, height, new BitSet(),
                box.left(), box.top(), box.right(), box.bottom(), () -> {});
        return read != null && read.digit() == 2 && read.best() >= .73f && read.best() - read.runner() >= .10f;
    }

    private static List<TerminalDigitReference> terminalDigitReferences(
            List<Mark> marks, Head[] indexed, byte[] raw, byte[] normalized, int width, int height) {
        var result = new ArrayList<TerminalDigitReference>();
        var occupied = new HashSet<Integer>();
        for (var mark : marks) {
            if (mark.placement() != Placement.BELOW || mark.digit() < 1 || mark.digit() > 4) continue;
            occupied.add(mark.noteIndex());
            var head = indexed[mark.noteIndex()];
            if (head == null) continue;
            var a = terminalDigitReference(raw, width, height, head);
            var b = terminalDigitReference(normalized, width, height, head);
            if (a != null && b != null)
                result.add(new TerminalDigitReference(mark.digit(), head.note().measureIndex(),
                        a.samples(raw, width), b.samples(normalized, width)));
        }
        // A clear detached two or optically open three can supply an independent reference.
        for (var head : indexed) {
            if (head == null || occupied.contains(head.index()) || head.harmonic()
                    || head.note().stemDirection() != -1 || head.note().beamCount() == 0
                    || head.y() > head.bottom() - 6.3 * head.gap()) continue;
            var a = terminalDigitReference(raw, width, height, head);
            var b = terminalDigitReference(normalized, width, height, head);
            if (a == null || !a.equals(b)) continue;
            int digit = a.provesThree(raw, width, height) && b.provesThree(normalized, width, height) ? 3 : 0;
            if (digit == 0 && head.note().beamCount() >= 2 && readsDetachedTwo(a, raw, width, height)
                    && readsDetachedTwo(b, normalized, width, height)) digit = 2;
            if (digit > 0) result.add(new TerminalDigitReference(digit, head.note().measureIndex(),
                    a.samples(raw, width), b.samples(normalized, width)));
        }
        return result;
    }

    private static TerminalDigitCrop terminalDigitReference(byte[] ink, int width, int height, Head head) {
        float gap = (float) ((head.bottom() - head.top()) / 8.2);
        if (gap < 10 || gap > 27) return null;
        float floor = (float) head.bottom() - 2.1f * gap;
        int left = (int) Math.round(head.x() - .84 * gap), right = (int) Math.round(head.x() + .84 * gap);
        int top = Math.round(floor + .20f * gap), bottom = Math.round(floor + 2.14f * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return null;
        var image = RawNumeralComponents.captureLongWindow(ink, width, height, left, top, right, bottom, 165);
        var candidates = image.components().stream().filter(c -> c.left > left && c.right < right
                && c.top > top && c.bottom < bottom
                && terminalDigitExtent(c.right - c.left + 1, c.bottom - c.top + 1, gap)).toList();
        if (candidates.size() != 1) return null;
        var glyph = candidates.get(0);
        return new TerminalDigitCrop(glyph.left, glyph.top, glyph.right, glyph.bottom);
    }

    private static TerminalDigitShape terminalDigitShape(
            byte[] ink, int width, int height, Head head, StaffPitchTrack track) {
        var staff = track.at((float) head.x());
        float floor = staff[0], gap = staff[1];
        if (gap < 10 || gap > 27 || head.y() > floor - 4 * gap) return null;
        var stem = PairedTremoloInk.stem(ink, width, height, head.x(), head.y(), gap, -1);
        if (stem == null) return null;
        int left = (int) Math.round(head.x() - .72 * gap), right = (int) Math.round(head.x() + .72 * gap);
        int top = Math.round(stem.endY() + .34f * gap);
        int bottom = Math.round(floor + 1.85f * gap), flank = Math.round(.55f * gap);
        if (left - flank < 0 || right + flank >= width || top < 0 || top >= bottom || bottom >= height)
            return null;
        var ruled = new BitSet();
        int[] columnInk = new int[right - left + 1];
        for (int y = top; y <= bottom; y++) {
            float line = (floor - y) / gap;
            if (line >= -.23f && line <= 4.23f && Math.abs(line - Math.round(line)) <= .23f) {
                int leftInk = 0, rightInk = 0;
                for (int k = 1; k <= flank; k++) {
                    if ((ink[y * width + left - k] & 255) < 205) leftInk++;
                    if ((ink[y * width + right + k] & 255) < 205) rightInk++;
                }
                if (Math.min(leftInk, rightInk) >= flank * .66f) {
                    ruled.set(y);
                    continue;
                }
            }
            for (int x = left; x <= right; x++) {
                if ((ink[y * width + x] & 255) >= 155) continue;
                columnInk[x - left]++;
            }
        }
        int l = left, r = right;
        while (l < right && columnInk[l - left] < 2) l++;
        while (r > left && columnInk[r - left] < 2) r--;
        if (l >= r) return null;
        int t = bottom, b = top;
        for (int y = top; y <= bottom; y++) {
            if (ruled.get(y)) continue;
            for (int x = l; x <= r; x++) {
                if ((ink[y * width + x] & 255) >= 155) continue;
                t = Math.min(t, y);
                b = Math.max(b, y);
                break;
            }
        }
        if (l <= left || r >= right || t <= top || b >= bottom || head.x() < l || head.x() > r
                || !terminalDigitExtent(r - l + 1, b - t + 1, gap)) return null;
        var mask = new BitSet(24);
        for (int y = 0; y < 24; y++)
            if (ruled.get(t + (int) ((y + .5f) * (b - t + 1) / 24))) mask.set(y);
        if (mask.cardinality() > 6) return null;
        var pixels = new BitSet();
        for (int y = ruled.nextSetBit(t); y >= 0 && y <= b; y = ruled.nextSetBit(y + 1))
            pixels.set(y * width + l, y * width + r + 1);
        var fit = JoinedDigitTemplates.inspect(ink, width, height, pixels, l, t, r, b, () -> {});
        int literal = fit != null && fit.digit() >= 1 && fit.digit() <= 4
                && fit.best() >= .68f && fit.best() - fit.runner() >= .10f ? fit.digit() : -1;
        return new TerminalDigitShape(MatchedDetachedThreeShape.vector(ink, width, l, t, r, b),
                mask, literal, r - l + 1 <= (b - t + 1) * .58f, new TerminalDigitCrop(l, t, r, b));
    }

    private static boolean terminalDigitExtent(int width, int height, float gap) {
        return width >= .52f * gap && width <= 1.15f * gap && height >= .89f * gap && height <= 1.65f * gap;
    }

    private static int matchTerminalDigit(TerminalDigitShape shape, List<TerminalDigitReference> references,
            int measure, boolean normalized) {
        if (shape == null) return -1;
        if (shape.literal() > 0) return shape.literal();
        var scores = new double[5];
        for (var reference : references) {
            if (reference.measure() == measure) continue;
            var sample = normalized ? reference.normalized() : reference.raw();
            double dot = 0, u = 0, v = 0;
            for (int i = 0; i < shape.pixels().length; i++) {
                if (shape.maskedRows().get(i / 16)) continue;
                double a = shape.pixels()[i], b = sample[i];
                dot += a * b;
                u += a * a;
                v += b * b;
            }
            scores[reference.digit()] = Math.max(scores[reference.digit()], dot / Math.sqrt(u * v));
        }
        int best = 0;
        double rival = 0;
        for (int i = 1; i <= 4; i++) {
            if (scores[i] > scores[best]) {
                rival = scores[best];
                best = i;
            } else rival = Math.max(rival, scores[i]);
        }
        if (best == 1 && shape.narrow() && !shape.maskedRows().isEmpty()
                && scores[1] >= .69 && scores[1] - rival >= .16) return 1;
        return scores[best] >= (shape.maskedRows().isEmpty() ? .84 : .75)
                && scores[best] - rival > .07 ? best : -1;
    }

    private static WordDigit beyondBeamDigitBox(byte[] ink, int width, int height, Head head, float gap) {
        float x = (float) head.x(), y = (float) head.y();
        var budget = new PrintedBeamShafts.Budget(60_000);
        var shafts = PrintedBeamShafts.at(ink, width, height, x, y, gap, budget);
        int side = -head.note().stemDirection();
        if (budget.refused() || shafts.size() != 1 || shafts.get(0).direction() != side) return null;
        var shaft = shafts.get(0);
        int tip = shaft.endY();
        if (!PrintedFingeringWordEvidence.hasHorizontalBeamAtTip(ink, width, height, (shaft.left() + shaft.right()) / 2, tip, gap)) return null;
        int left = Math.round(x - .90f * gap), right = Math.round(x + .90f * gap);
        int top = Math.round(tip + (side < 0 ? -2.85f : -.22f) * gap);
        int bottom = Math.round(tip + (side < 0 ? .22f : 2.85f) * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height) return null;
        WordDigit result = null;
        var inkParts = RawNumeralComponents.capture(ink, width, height, left, top, right, bottom,
                165, () -> {}, () -> {});
        for (var glyph : inkParts.components()) {
            int w = glyph.right - glyph.left + 1, h = glyph.bottom - glyph.top + 1;
            float center = (glyph.left + glyph.right) * .5f;
            float separation = side < 0 ? tip - glyph.bottom : glyph.top - tip;
            if (glyph.left <= left || glyph.right >= right || glyph.top <= top || glyph.bottom >= bottom
                    || h < .77f * gap || h > 1.55f * gap || w < .38f * gap || w > 1.15f * gap
                    || Math.abs(center - x) > .36f * gap || separation < .06f * gap || separation > 1.55f * gap) continue;
            if (result != null) return null;
            result = new WordDigit(glyph.left, glyph.top, glyph.right, glyph.bottom);
        }
        return result;
    }

}
