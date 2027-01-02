// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.TerminalFingeringDigits.matchTerminalDigit;
import static io.github.luckolite.interpreter.TerminalFingeringDigits.terminalDigitReferences;
import static io.github.luckolite.interpreter.TerminalFingeringDigits.terminalDigitShape;

import io.github.luckolite.interpreter.PrintedFingeringDigits.Head;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Mark;
import io.github.luckolite.interpreter.PrintedFingeringDigits.Placement;
import io.github.luckolite.interpreter.PrintedFingeringWordEvidence.WordDigit;
import io.github.luckolite.interpreter.TerminalFingeringDigits.TerminalDigitCrop;
import io.github.luckolite.interpreter.TerminalFingeringDigits.TerminalDigitReference;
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
