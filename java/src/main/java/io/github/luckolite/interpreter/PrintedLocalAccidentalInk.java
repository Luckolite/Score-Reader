// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

/** Reattaches a printed mark only when its local optical proof agrees with the retained pitch. */
final class PrintedLocalAccidentalInk {
    private PrintedLocalAccidentalInk() {}

    // At small sizes the two projecting bars of a sharp can look like rest bulbs.
    // Require two continuous uprights around the same alternating slit on both planes.
    static boolean compactSharp(byte[] gray, byte[] source, int w, int h, float x, float y, float gap) {
        if (gray == null || source == null || gray.length != (long) w * h || source.length != gray.length
                || !(gap >= 5.5f && gap <= 11 && x >= gap && x + gap < w
                        && y >= 1.6f * gap && y + 1.6f * gap < h)) return false;
        int center = Math.round(x);
        for (int col = center - 1; col <= center + 1; col++) {
            if (sharpRails(gray, w, col, y, gap)
                    && (gray == source || sharpRails(source, w, col, y, gap))) return true;
        }
        return false;
    }

    private static boolean sharpRails(byte[] ink, int w, int x, float y, float gap) {
        for (int band = -2; band <= 2; band++) {
            int row = Math.round(y + .5f * band * gap);
            int support = 0;
            for (int j = -1; j <= 1; j++) {
                int value = ink[(row + j) * w + x] & 255;
                if ((band & 1) == 0 ? value > 210 : value < 145) support++;
            }
            if (support < 2) return false;
        }
        int top = Math.round(y - 1.18f * gap), bottom = Math.round(y + 1.18f * gap);
        for (int side = -1; side <= 1; side += 2) {
            boolean upright = false;
            for (int j = 1; j <= Math.round(.33f * gap); j++) {
                int count = 0;
                for (int row = top; row <= bottom; row++)
                    if ((ink[row * w + x + side * j] & 255) < 201) count++;
                if (count >= .9f * (bottom - top + 1)) upright = true;
            }
            if (!upright) return false;
        }
        return true;
    }

    /** A proved flag on the previous shaft can supply a natural-shaped slice of ink. */
    static boolean flagAlias(ScorePageInterpretation score, int owner,
            byte[] raw, byte[] gray, int width, int height) {
        var notes = score.notes();
        var note = notes.get(owner);
        if (note.staffCount() < 2 || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || (note.articulations() & NoteOrnament.GRACE) != 0) return false;
        var bar = score.measures().get(note.measureIndex());
        float x = headX(bar, note, width), y = note.pageY() * height;
        float nearest = Float.NEGATIVE_INFINITY;
        ScoreNoteEvent previous = null;
        for (int i = Math.max(0, owner - 8); i < owner; i++) {
            var other = notes.get(i);
            if (other.staffIndex() != note.staffIndex() || other.staffCount() != note.staffCount()
                    || other.measureIndex() != note.measureIndex() || other.kind() != ScoreNoteEvent.Kind.PITCHED)
                continue;
            float otherX = headX(bar, other, width);
            if (otherX < x - 4 && otherX > nearest) {
                previous = other;
                nearest = otherX;
            }
        }
        if (previous == null || previous.stemDirection() != 1 || previous.beamCount() != 2
                || previous.crossStaffBeam() || (previous.articulations() & NoteOrnament.GRACE) != 0) return false;
        int steps = note.staffStep() - previous.staffStep();
        if (steps < 3 || steps > 7 || previous.clefBottomDiatonic() != note.clefBottomDiatonic()) return false;
        float previousY = previous.pageY() * height, gap = 2 * (previousY - y) / steps;
        if (gap < 10 || gap > 25 || x - nearest < gap * 2.65f || x - nearest > gap * 3.45f) return false;
        return onlyPreviousFlag(gray, width, height, nearest, previousY, x, y, gap)
                && (gray == raw || onlyPreviousFlag(raw, width, height, nearest, previousY, x, y, gap));
    }

    private static boolean onlyPreviousFlag(byte[] ink, int width, int height, float headX, float headY,
            float noteX, float noteY, float gap) {
        var shaft = PairedTremoloInk.stem(ink, width, height, headX, headY, gap, 1);
        if (shaft == null || ShortDownstemGrace.upFlag(ink, width, height, headX, headY, shaft.x(), gap) == 0)
            return false;
        int left = Math.round(shaft.x() + gap * 1.12f), right = Math.round(noteX - gap * .62f);
        int top = Math.round(noteY - gap * 1.55f), bottom = Math.round(noteY + gap * 1.55f);
        if (left < 0 || right >= width || right - left < gap * .65f || top < 0 || bottom >= height)
            return false;
        // The open space to the right of the curved flag has no independent natural spine.
        for (int x = left; x <= right; x++) {
            int run = 0;
            for (int y = top; y <= bottom; y++) {
                if ((ink[y * width + x] & 255) >= 155) run = 0;
                else if (++run >= gap * .85f) return false;
            }
        }
        return true;
    }

    static List<SourceLocalAccidental.ProvedMark> find(ScorePageInterpretation score,
            IntPredicate alreadyPrinted, byte[] raw, byte[] gray, int width, int height) {
        if (width <= 0 || height <= 0 || raw == null || gray == null
                || raw.length != (long) width * height || gray.length != raw.length
                || score.notes().size() > 4096) return List.of();
        var notes = score.notes();
        var proved = new ArrayList<SourceLocalAccidental.ProvedMark>();
        for (int owner = 0; owner < notes.size(); owner++) {
            var note = notes.get(owner);
            if (alreadyPrinted.test(owner)) continue;
            if (note.staffCount() > 1) {
                if (pairedOctaveSharp(score, owner, alreadyPrinted, raw, gray, width, height))
                    proved.add(new SourceLocalAccidental.ProvedMark(note, ScoreNoteEvent.ACCIDENTAL_SHARP, false));
                else if (printedOctaveNatural(score, owner, raw, gray, width, height)
                        || pairedNatural(score, owner, raw, gray, width, height))
                    proved.add(new SourceLocalAccidental.ProvedMark(note, ScoreNoteEvent.ACCIDENTAL_NATURAL, false));
                continue;
            }
            if (!eligible(note)) continue;
            var bar = score.measures().get(note.measureIndex());
            float gap = (bar.bottom() - bar.top()) * height / 8.2f;
            if (gap < 9 || gap > 27) continue;
            float x = headX(bar, note, width);
            float y = note.pageY() * height;
            float clearance = Float.NEGATIVE_INFINITY;
            if (owner > 0 && notes.get(owner - 1).measureIndex() == note.measureIndex())
                clearance = headX(bar, notes.get(owner - 1), width) + gap * .32f;
            if (clearance >= x - gap
                    || owner + 1 < notes.size() && notes.get(owner + 1).measureIndex() == note.measureIndex()
                            && headX(bar, notes.get(owner + 1), width) - x < gap * .65f) {
                if (provesDyadSign(notes, owner, bar, raw, gray, width, gap, x, y))
                    proved.add(new SourceLocalAccidental.ProvedMark(note, false));
                continue;
            }
            int sign = note.writtenAccidental();
            if ((note.articulations() & NoteOrnament.GRACE) != 0) {
                if (sign == ScoreNoteEvent.ACCIDENTAL_SHARP
                        && (note.articulations() & NoteOrnament.GRACE_SLASH) != 0
                        && owner + 1 < notes.size() && samePitchLane(note, notes.get(owner + 1))
                        && compactSharp(gray, width, height, x, y, gap, clearance)
                        && (gray == raw || compactSharp(raw, width, height, x, y, gap, clearance)))
                    proved.add(new SourceLocalAccidental.ProvedMark(note, sign, false));
                continue;
            }
            boolean afterGrace = owner > 0 && samePitchLane(note, notes.get(owner - 1))
                    && (notes.get(owner - 1).articulations() & NoteOrnament.GRACE) != 0;
            if (switch (sign) {
                case ScoreNoteEvent.ACCIDENTAL_SHARP ->
                        agree(raw, gray, width, height, x, y, gap, clearance, 1.95f, .86f, sign)
                        || agree(raw, gray, width, height, x, y, gap, clearance, 2.25f, 1.05f, sign)
                        || note.tiedFromPrevious() && agree(raw, gray, width, height, x, y, gap,
                                clearance, 1.65f, .95f, sign)
                        || afterGrace && agree(raw, gray, width, height, x, y, gap * .85f, clearance,
                                2.05f, .70f, sign)
                        || owner > 0 && repeatedDownstemSharp(notes.get(owner - 1), note, bar,
                                raw, gray, width, height, x, y, gap);
                case ScoreNoteEvent.ACCIDENTAL_NATURAL ->
                        agree(raw, gray, width, height, x, y, gap, clearance, 1.95f, 1.05f, sign)
                        || agree(raw, gray, width, height, x, y, gap, clearance, 2.55f, .86f, sign)
                        || agree(raw, gray, width, height, x, y, gap, clearance, 1.75f, 1.08f, sign)
                        || repeatedBeamedNatural(notes, owner, bar, raw, gray, width, x, y, gap)
                        || note.beamCount() > 0 && note.augmentationDots() == 0 && !note.tiedFromPrevious()
                                && compactBeamedNatural(raw, gray, width, height, x, y, gap, clearance);
                case ScoreNoteEvent.ACCIDENTAL_FLAT ->
                        agree(raw, gray, width, height, x, y, gap, clearance, 2.65f, .70f, sign)
                        || agree(raw, gray, width, height, x, y, gap, clearance, 1.95f, .70f, sign)
                        || flatAfterFullHead(notes, owner, bar, raw, gray, width, height, x, y, gap);
                default -> false;
            }) proved.add(new SourceLocalAccidental.ProvedMark(note, sign, false));
        }
        return proved;
    }

    private static boolean pairedNatural(ScorePageInterpretation score, int owner,
            byte[] raw, byte[] gray, int width, int height) {
        var notes = score.notes();
        var n = notes.get(owner);
        if (n.staffCount() != 2 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                || n.tiedFromPrevious() || n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || (n.articulations() & NoteOrnament.GRACE) != 0
                || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size() || raw == gray) return false;
        var bar = score.measures().get(n.measureIndex());
        float x = headX(bar, n, width), center = n.pageY() * height;
        float base = (bar.bottom() - bar.top()) * height / 18;
        if (!Float.isFinite(base) || !Float.isFinite(x) || !Float.isFinite(center)
                || base < 7 || base > 32 || x < 0 || x >= width) return false;
        float clearance = 0;
        for (int i = 0; i < notes.size(); i++) {
            var other = notes.get(i);
            if (i == owner || other.measureIndex() != n.measureIndex() || other.staffIndex() != n.staffIndex()) continue;
            float sx = headX(bar, other, width);
            if (Math.abs(center - other.pageY() * height) < base * .4f && Math.abs(x - sx) < base) return false;
            if (sx < x - base * .6f && Math.abs(center - other.pageY() * height) < base * 1.4f)
                clearance = Math.max(clearance, sx + base * .5f);
        }
        // The two staves need not have uniform separation. Both images
        // must agree at one scale and on the same pair of offset posts.
        for (int scale = 70; scale <= 130; scale += 10) {
            float g = base * scale / 100;
            if (g < 8 || g > 28 || center < 1.7f * g || center >= height - 1.7f * g) continue;
            int from = Math.max(Math.round(clearance), Math.round(x - 2.35f * g));
            int to = Math.min(width - 1, Math.round(x - .75f * g));
            if (to - from < .55f * g) continue;
            for (int shift = -1; shift <= 1; shift++) {
                float y = center + shift * .10f * g;
                for (int left = from; left <= to - .4f * g; left++) {
                    if (!post(gray, width, left, y, g, -1)) continue;
                    for (int right = left + Math.round(.4f * g); right <= to && right <= left + .8f * g; right++) {
                        if (post(gray, width, right, y, g, 1) && bars(gray, width, left, right, y, g)
                                && post(raw, width, left, y, g, -1) && post(raw, width, right, y, g, 1)
                                && bars(raw, width, left, right, y, g)) return true;
                    }
                }
            }
        }
        return false;
    }

    // A natural extends upward only on the left and downward only on the
    // right. A sharp or a pair of stems keeps ink on both ends.
    private static boolean post(byte[] ink, int width, int x, float y, float gap, int sign) {
        int full = 0, open = 0, extension = 0;
        for (int i = -3; i <= 11; i++) {
            int tone = ink[Math.round(y + sign * gap * .1f * i) * width + x] & 255;
            if (tone < 170) full++;
            else if (i + 4 - full > 3) return false;
            if (i < 8) continue;
            int opposite = ink[Math.round(y - sign * gap * .1f * i) * width + x] & 255;
            if (opposite > 174) open++;
            if (tone + 35 < opposite) extension++;
        }
        return full >= 12 && open >= 2 && extension >= 2;
    }

    // Require both diagonal crossbars and the open counter between them.
    private static boolean bars(byte[] ink, int width, int left, int right, float y, float gap) {
        int pad = Math.max(1, Math.round(gap * .1f)), clear = 0;
        for (int x = left + pad; x <= right - pad; x++) {
            float middle = y - .42f * (x - .5f * (left + right));
            int radius = Math.round(.18f * gap);
            int above = 0, below = 0;
            for (int d = -radius; d <= radius; d++) {
                if ((ink[(Math.round(middle - gap * .43f) + d) * width + x] & 255) < 165) above++;
                if ((ink[(Math.round(middle + gap * .43f) + d) * width + x] & 255) < 165) below++;
            }
            if (above < gap * .12f || below < gap * .12f) return false;
            if ((ink[Math.round(middle) * width + x] & 255) >= 170
                    || (ink[Math.round(middle + gap * .14f) * width + x] & 255) >= 170) clear++;
        }
        return clear >= (right - left - 2 * pad + 1) * .5f;
    }

    /** A lower natural can cancel a different alteration from the note an octave above. */
    private static boolean printedOctaveNatural(ScorePageInterpretation score, int owner,
            byte[] raw, byte[] gray, int width, int height) {
        var notes = score.notes();
        var lower = notes.get(owner);
        if (lower.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_NATURAL
                || raw == gray || !octaveBeamHead(lower)) return false;
        var bar = score.measures().get(lower.measureIndex());
        float x = headX(bar, lower, width), y = lower.pageY() * height;
        for (int i = Math.max(0, owner - 1); i <= Math.min(owner + 1, notes.size() - 1); i++) {
            var upper = notes.get(i);
            if (upper.measureIndex() != lower.measureIndex() || upper.staffIndex() != lower.staffIndex()
                    || upper.staffCount() != lower.staffCount() || !octaveBeamHead(upper)
                    || upper.clefBottomDiatonic() != lower.clefBottomDiatonic()
                    || upper.staffStep() - lower.staffStep() != 7) continue;
            float gap = (y - upper.pageY() * height) / 3.5f;
            if (gap < 10 || gap > 26 || Math.abs(headX(bar, upper, width) - x) > gap * .18f) continue;
            float clearance = bar.left() * width;
            for (int j = Math.min(owner, i) - 1; j >= 0; j--) {
                var prior = notes.get(j);
                if (prior.measureIndex() != lower.measureIndex()) break;
                if (prior.staffIndex() != lower.staffIndex()) continue;
                clearance = headX(bar, prior, width) + gap * .6f;
                break;
            }
            return provesCloseNatural(raw, gray, width, height, x, y, gap, clearance);
        }
        return false;
    }

    private static boolean octaveBeamHead(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() == 1 && note.stemDirection() == -1 && !note.crossStaffBeam()
                && !note.tiedFromPrevious() && !ScoreNoteTiming.grace(note);
    }

    private static boolean pairedOctaveSharp(ScorePageInterpretation score, int owner,
            IntPredicate alreadyPrinted, byte[] raw, byte[] gray, int width, int height) {
        var note = score.notes().get(owner);
        if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                || (note.articulations() & NoteOrnament.GRACE) != 0) return false;
        var bar = score.measures().get(note.measureIndex());
        float x = headX(bar, note, width), y = note.pageY() * height;
        for (int i = Math.max(0, owner - 8); i < Math.min(score.notes().size(), owner + 9); i++) {
            var other = score.notes().get(i);
            if (!alreadyPrinted.test(i) || other.measureIndex() != note.measureIndex()
                    || other.staffIndex() != note.staffIndex() || other.staffCount() != note.staffCount()
                    || other.kind() != ScoreNoteEvent.Kind.PITCHED
                    || other.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                    || Math.abs(other.diatonicPitchIdentity() - note.diatonicPitchIdentity()) != 7
                    || (other.articulations() & NoteOrnament.GRACE) != 0) continue;
            float otherX = headX(bar, other, width), otherY = other.pageY() * height;
            float gap = Math.abs(otherY - y) / 3.5f;
            if (gap < 9 || gap > 27 || Math.abs(x - otherX) > gap * .15f) continue;
            int sharp = ScoreNoteEvent.ACCIDENTAL_SHARP;
            if (agree(raw, gray, width, height, x, y, gap, Float.NEGATIVE_INFINITY, 2.1f, 1.05f, sharp)
                    && agree(raw, gray, width, height, otherX, otherY, gap, Float.NEGATIVE_INFINITY,
                            2.1f, 1.05f, sharp)) return true;
        }
        return false;
    }

    // Paper normalization can darken the counter between otherwise clear natural bars.
    // Require the original asymmetric contour and both crossbars in the same prepared columns.
    static boolean compactBeamedNatural(byte[] raw, byte[] gray, int width, int height,
            float x, float y, float gap, float clearance) {
        int left = Math.round(x - 1.72f * gap), right = Math.round(x - .96f * gap);
        if (raw == gray || left < clearance || y < gap || y + gap >= height
                || !OmrScoreInterpreter.provesBoundedNaturalInk(raw, width, height, x, y, gap, left, right))
            return false;
        int paired = 0;
        for (int col = left; col <= right; col++) {
            boolean upper = false, lower = false;
            int center = Math.round(y);
            for (int dy = Math.round(.28f * gap); dy <= .9f * gap; dy++) {
                int a = (center - dy) * width + col, b = (center + dy) * width + col;
                upper |= (raw[a] & 255) < 90 && (gray[a] & 255) < 90;
                lower |= (raw[b] & 255) < 90 && (gray[b] & 255) < 90;
            }
            if (upper && lower && (raw[center * width + col] & 255) > 120
                    && (gray[center * width + col] & 255) > 90) paired++;
        }
        return paired >= gap * .2f;
    }

    /** A ledger head can sit close to the natural's lower right spine. */
    static boolean provesCloseNatural(byte[] raw, byte[] gray, int width, int height,
            float x, float y, float gap, float clearance) {
        return agree(raw, gray, width, height, x, y, gap, clearance, 1.95f, .80f,
                ScoreNoteEvent.ACCIDENTAL_NATURAL);
    }

    /** Keep the previous full notehead outside a detached flat's component window. */
    private static boolean flatAfterFullHead(List<ScoreNoteEvent> notes, int owner, MeasureRegion bar,
            byte[] raw, byte[] gray, int width, int height, float x, float y, float gap) {
        if (owner == 0 || raw == gray) return false;
        var note = notes.get(owner);
        var previous = notes.get(owner - 1);
        if (previous.measureIndex() != note.measureIndex() || previous.staffIndex() != note.staffIndex()
                || previous.staffCount() != 1 || previous.kind() != ScoreNoteEvent.Kind.PITCHED
                || previous.visualSize() != ScoreNoteEvent.VisualSize.FULL) return false;
        float before = headX(bar, previous, width);
        return agree(raw, gray, width, height, x, y, gap, before + .72f * gap,
                1.83f, .70f, ScoreNoteEvent.ACCIDENTAL_FLAT);
    }

    /** A staff-crossed sharp may merge with its head while retaining both printed spines. */
    private static boolean repeatedDownstemSharp(ScoreNoteEvent previous, ScoreNoteEvent note, MeasureRegion bar,
            byte[] raw, byte[] gray, int width, int height, float x, float y, float gap) {
        if (raw == gray || !samePitchLane(previous, note) || note.stemDirection() != -1
                || previous.stemDirection() != -1 || note.beamCount() < 2 || previous.beamCount() < 2
                || note.tiedFromPrevious() || (previous.articulations() & NoteOrnament.GRACE) != 0)
            return false;
        float last = headX(bar, previous, width);
        if (x - last < 2.55f * gap || x - last > 3.6f * gap) return false;
        var original = AccidentalSlurSpines.proveInterruptedSharp(raw, width, last, x, y, gap);
        return original.size() == 2
                && original.equals(AccidentalSlurSpines.proveInterruptedSharp(gray, width, last, x, y, gap));
    }

    // Staff lines can cut a natural crop between opposed ends. Let the independent spine
    // proof retain the literal sign on a repeated beamed pitch.
    private static boolean repeatedBeamedNatural(List<ScoreNoteEvent> notes, int owner, MeasureRegion bar,
            byte[] raw, byte[] gray, int width, float x, float y, float gap) {
        if (owner == 0 || raw == gray) return false;
        var note = notes.get(owner);
        var prior = notes.get(owner - 1);
        if (!samePitchLane(note, prior) || note.octaveShift() != prior.octaveShift()
                || prior.visualSize() != ScoreNoteEvent.VisualSize.FULL
                || note.tiedFromPrevious() || note.stemDirection() != -1 || prior.stemDirection() != -1
                || note.beamCount() < 2 || prior.beamCount() < 2
                || (prior.articulations() & NoteOrnament.GRACE) != 0) return false;
        float previous = headX(bar, prior, width);
        if (x - previous < gap * 2.1f || x - previous > gap * 3.7f) return false;
        int sign = ScoreNoteEvent.ACCIDENTAL_NATURAL;
        var spines = AccidentalSlurSpines.prove(raw, width, previous, x, y, gap, sign);
        return spines.size() == 2
                && Math.abs((spines.get(0).top() + spines.get(1).bottom()) * .5f - y) <= gap * .25f
                && spines.equals(AccidentalSlurSpines.prove(gray, width, previous, x, y, gap, sign));
    }

    /** A wide beamed dyad can carry a sign beside either head on their common stem. */
    private static boolean provesDyadSign(List<ScoreNoteEvent> notes, int owner, MeasureRegion bar,
            byte[] raw, byte[] gray, int width, float gap, float x, float y) {
        var note = notes.get(owner);
        int sign = note.writtenAccidental();
        if ((sign != ScoreNoteEvent.ACCIDENTAL_NATURAL && sign != ScoreNoteEvent.ACCIDENTAL_SHARP)
                || note.stemDirection() == 0 || note.beamCount() < 2 || note.augmentationDots() != 0
                || note.tupletDivisor() != 1 || note.tiedFromPrevious()
                || (note.articulations() & NoteOrnament.GRACE) != 0) return false;
        boolean previousShares = sameAttack(notes, owner - 1, note, bar, width, x, gap);
        boolean nextShares = sameAttack(notes, owner + 1, note, bar, width, x, gap);
        if (previousShares == nextShares) return false;
        int first = previousShares ? owner - 1 : owner;
        if (sameAttack(notes, first - 1, note, bar, width, x, gap)
                || sameAttack(notes, first + 2, note, bar, width, x, gap)
                || first == 0 || notes.get(first - 1).measureIndex() != note.measureIndex()) return false;
        var other = notes.get(previousShares ? first : first + 1);
        if (other.kind() != ScoreNoteEvent.Kind.PITCHED || other.staffCount() != 1
                || other.stemDirection() != note.stemDirection() || other.beamCount() != note.beamCount()
                || other.augmentationDots() != 0 || other.tupletDivisor() != 1
                || other.clefBottomDiatonic() != note.clefBottomDiatonic()) return false;
        float otherX = headX(bar, other, width), otherY = other.pageY() * (gray.length / width);
        float span = Math.abs(y - otherY);
        float before = headX(bar, notes.get(first - 1), width);
        if (span < 2.23f * gap || span > 2.78f * gap || x - before < 3.15f * gap) return false;
        var spines = AccidentalSlurSpines.prove(raw, width, before, x, y, gap, sign);
        if (spines.size() != 2 || !spines.equals(AccidentalSlurSpines.prove(gray, width, before, x, y, gap, sign)))
            return false;
        var left = spines.get(0);
        var right = spines.get(1);
        float center = (sign == ScoreNoteEvent.ACCIDENTAL_NATURAL
                ? left.top() + right.bottom() : right.top() + left.bottom()) * .5f;
        return Math.abs(center - y) <= .27f * gap
                && sharedStem(raw, width, x, y, otherX, otherY, gap, note.stemDirection())
                && (raw == gray || sharedStem(gray, width, x, y, otherX, otherY, gap, note.stemDirection()));
    }

    private static boolean sameAttack(List<ScoreNoteEvent> notes, int index, ScoreNoteEvent note,
            MeasureRegion bar, int width, float x, float gap) {
        if (index < 0 || index >= notes.size()) return false;
        var other = notes.get(index);
        return other.measureIndex() == note.measureIndex()
                && Math.abs(headX(bar, other, width) - x) <= .22f * gap;
    }

    private static boolean sharedStem(byte[] ink, int width, float x, float y, float otherX,
            float otherY, float gap, int direction) {
        int height = ink.length / width;
        var first = PairedTremoloInk.stem(ink, width, height, x, y, gap, direction);
        var second = PairedTremoloInk.stem(ink, width, height, otherX, otherY, gap, direction);
        return first != null && second != null && Math.abs(first.x() - second.x()) <= 2
                && Math.abs(first.endY() - second.endY()) <= 2;
    }

    private static boolean eligible(ScoreNoteEvent note) {
        int sign = note.writtenAccidental();
        return note.staffCount() == 1 && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && (sign == ScoreNoteEvent.ACCIDENTAL_FLAT || sign == ScoreNoteEvent.ACCIDENTAL_NATURAL
                        || sign == ScoreNoteEvent.ACCIDENTAL_SHARP);
    }

    private static boolean samePitchLane(ScoreNoteEvent a, ScoreNoteEvent b) {
        return a.measureIndex() == b.measureIndex() && a.staffIndex() == b.staffIndex()
                && a.staffCount() == b.staffCount()
                && a.kind() == ScoreNoteEvent.Kind.PITCHED && b.kind() == ScoreNoteEvent.Kind.PITCHED
                && a.diatonicPitchIdentity() == b.diatonicPitchIdentity();
    }

    /** Tiny crossed sharps can have their clear center struck through by the staff. */
    private static boolean compactSharp(byte[] gray, int width, int height, float x, float y,
            float gap, float clearance) {
        int start = Math.max(Math.round(x - gap * 1.42f), (int) Math.ceil(clearance));
        int end = Math.round(x - gap * .36f);
        if (start < 2 || end + 2 >= width || y - gap < 2 || y + gap >= height - 2) return false;
        boolean[] stems = new boolean[Math.max(0, end - start + 1)];
        for (int c = start; c <= end; c++)
            stems[c - start] = shaftInk(gray, width, c, y, gap, -.86f, -.55f)
                    && shaftInk(gray, width, c, y, gap, .46f, .69f);
        for (int left = start; left < end; left++) {
            if (!stems[left - start]) continue;
            for (int right = left + Math.round(gap * .26f);
                    right <= Math.min(end, left + Math.round(gap * .53f)); right++) {
                if (stems[right - start] && pairedMiniatureBars(gray, width, height, left, right, y, gap))
                    return true;
            }
        }
        return false;
    }

    private static boolean shaftInk(byte[] gray, int width, int x, float y,
            float gap, float from, float to) {
        int support = 0;
        for (int row = Math.round(y + from * gap); row <= Math.round(y + to * gap); row++) {
            int pixel = row * width + x;
            if ((gray[pixel - 1] & 255) < 172 || (gray[pixel] & 255) < 172
                    || (gray[pixel + 1] & 255) < 172) support++;
        }
        return support >= 3;
    }

    private static boolean pairedMiniatureBars(byte[] gray, int width, int height, int left, int right,
            float y, float gap) {
        for (float slope : new float[] {.30f, .42f, .55f}) {
            for (int upper = Math.round(y - gap * .63f); upper <= y - gap * .24f; upper++) {
                if (!miniatureBar(gray, width, left, right, upper, slope)) continue;
                int start = Math.max(Math.round(y + gap * .10f), upper + Math.round(gap * .51f));
                int end = Math.min(Math.round(y + gap * .54f), upper + Math.round(gap * .93f));
                for (int lower = start; lower <= end; lower++) {
                    if (!miniatureBar(gray, width, left, right, lower, slope)) continue;
                    int middle = (upper + lower) / 2;
                    int x = (left + right) / 2;
                    if ((gray[middle * width + x] & 255) >= 171
                            || FlagRootStaffRule.matches(gray, width, height, middle, x, gap, 155))
                        return true;
                }
            }
        }
        return false;
    }

    private static boolean miniatureBar(byte[] gray, int width, int left, int right,
            int center, float slope) {
        int misses = 0;
        for (int x = left - 1; x <= right + 1; x++) {
            int y = Math.round(center - slope * (x - (left + right) * .5f));
            int i = y * width + x;
            if ((gray[i - width] & 255) < 160 || (gray[i] & 255) < 160
                    || (gray[i + width] & 255) < 160) continue;
            if (x == left - 1 || x == right + 1 || ++misses > 1) return false;
        }
        return true;
    }

    private static float headX(MeasureRegion bar, ScoreNoteEvent note, int width) {
        return (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
    }

    private static boolean agree(byte[] raw, byte[] gray, int width, int height,
            float x, float y, float gap, float clearance, float leftGaps, float rightGaps, int sign) {
        int left = Math.max(Math.round(x - leftGaps * gap), (int) Math.ceil(clearance));
        int right = Math.round(x - rightGaps * gap);
        if (left < 0 || right >= width || right - left < gap * .65f) return false;
        return proves(gray, width, height, x, y, gap, left, right, sign)
                && (raw == gray || proves(raw, width, height, x, y, gap, left, right, sign));
    }

    private static boolean proves(byte[] gray, int width, int height, float x, float y, float gap,
            int left, int right, int sign) {
        return switch (sign) {
            case ScoreNoteEvent.ACCIDENTAL_SHARP ->
                    OmrScoreInterpreter.provesBoundedSharpInk(gray, width, height, x, y, gap, left, right);
            case ScoreNoteEvent.ACCIDENTAL_NATURAL ->
                    OmrScoreInterpreter.provesBoundedNaturalInk(gray, width, height, x, y, gap, left, right);
            case ScoreNoteEvent.ACCIDENTAL_FLAT ->
                    OmrScoreInterpreter.provesBoundedFlatInk(gray, width, height, y, gap, left, right);
            default -> false;
        };
    }
}
