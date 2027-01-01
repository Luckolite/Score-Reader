// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Recover printed sharps in compressed piano columns and follow their written staff positions.
 * An octave bracket changes sounding pitch without moving the accidental to another line. */
final class PianoSharpCarry {
    private PianoSharpCarry() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels, byte[] raw,
            byte[] gray, int width, int height, Consumer<SourceLocalAccidental.ProvedMark> printed) {
        if (raw == gray || raw == null || gray == null || labels == null || width < 1 || height < 1
                || raw.length != (long) width * height || gray.length != raw.length || labels.length != raw.length)
            return score;
        var original = score.notes();
        ArrayList<ScoreNoteEvent> edits = null;
        for (int i = 0; i < original.size(); i++) {
            var n = original.get(i);
            if (!eligible(n) || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) continue;
            var bar = score.measures().get(n.measureIndex());
            int mark = n.writtenAccidental();
            if (cancelledSecond(original, i, bar, labels, raw, gray, width, height)) {
                if (edits == null) edits = new ArrayList<>(original);
                var fixed = n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                edits.set(i, fixed);
                printed.accept(new SourceLocalAccidental.ProvedMark(fixed, fixed.writtenAccidental(), false));
                continue;
            }
            if (mark == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && compactOpeningSharp(original, i, bar, labels, raw, gray, width, height)) {
                if (edits == null) edits = new ArrayList<>(original);
                var fixed = n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
                edits.set(i, fixed);
                printed.accept(new SourceLocalAccidental.ProvedMark(fixed, fixed.writtenAccidental(), false));
                continue;
            }
            if (mark != ScoreNoteEvent.ACCIDENTAL_SHARP) {
                float gap = staggeredSharpGap(original, i, bar, labels, raw, gray, width, height);
                boolean displaced = gap == 0;
                if (displaced) gap = displacedSharpGap(original, i, bar, labels, raw, gray, width, height);
                if (gap > 0) {
                    if (edits == null) edits = new ArrayList<>(original);
                    var fixed = n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP);
                    edits.set(i, fixed);
                    printed.accept(new SourceLocalAccidental.ProvedMark(fixed, fixed.writtenAccidental(), false));
                    carry(original, edits, i, fixed.writtenAccidental(), bar, labels, raw, gray, width, height, gap, displaced);
                    continue;
                }
                if (mark != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) continue;
            }
            float g = (bar.bottom() - bar.top()) * height / 20;
            float x = x(n, bar, width), y = n.pageY() * height;
            if (!Float.isFinite(g + x + y) || g < 13 || g > 24 || x < 3 * g || x + g >= width
                    || y < 2 * g || y + 2 * g >= height) continue;
            boolean known = n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP;
            int other = known ? -1 : columnPartner(original, i, bar, width, g);
            if (!known && n.beamCount() == 0 && other < 0 && n.staffIndex() == 0) continue;
            int sign = 0;
            boolean onLine = n.stemDirection() == 1 && n.beamCount() == 0 && (n.staffStep() & 1) == 0;
            if (!known && n.staffIndex() == 1
                    && (onLine || n.stemDirection() == -1 && (n.beamCount() == 0 || n.staffStep() > 8))
                    && doubleSharp(raw, gray, width, height, x, y, g, labels, onLine, n.beamCount() > 0))
                sign = ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP;
            else if (sharp(raw, gray, width, x, y, g, other >= 0))
                sign = ScoreNoteEvent.ACCIDENTAL_SHARP;
            if (sign == 0) continue;
            if (!known && sign == ScoreNoteEvent.ACCIDENTAL_SHARP && n.beamCount() > 0
                    && lowerNatural(original, i, bar, labels, raw, gray, width, height, g))
                sign = ScoreNoteEvent.ACCIDENTAL_NATURAL;
            if (!known && sign == ScoreNoteEvent.ACCIDENTAL_SHARP && n.beamCount() > 0) {
                int edge = precedingFlag(original, n, bar, raw, gray, width, height, x, y, g);
                if (edge >= 0 && !sharp(raw, gray, width, x, y, g, other >= 0, edge + 1)) continue;
            }
            if (edits == null) edits = new ArrayList<>(original);
            if (!known) {
                var fixed = n.withWrittenAccidental(sign);
                edits.set(i, fixed);
                printed.accept(new SourceLocalAccidental.ProvedMark(fixed, sign, false));
                if (other >= 0) {
                    var low = original.get(other);
                    if (low.staffStep() + 1 == n.staffStep() && low.beamCount() == 0 && n.beamCount() == 0
                            && low.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                            && Math.abs((low.pageY() - n.pageY()) * height - .5f * g) <= .15f * g
                            && !sharp(raw, gray, width, x(low, bar, width), low.pageY() * height, g, false)) {
                        edits.set(other, low.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
                        carry(original, edits, other, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                                bar, labels, raw, gray, width, height, g, false);
                    }
                }
            }
            carry(original, edits, i, sign, bar, labels, raw, gray, width, height, g, false);
        }
        return edits == null || edits.equals(original) ? score : score.withNotes(edits,
                java.util.stream.IntStream.range(0, original.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    // A short bar can leave only a few columns between its opening rule
    // and the first head. Accept an isolated space note only when the mark
    // is assigned by the labels and its two projecting strokes survive.
    private static boolean compactOpeningSharp(List<ScoreNoteEvent> notes, int i, MeasureRegion bar,
            byte[] labels, byte[] raw, byte[] gray, int w, int h) {
        var n = notes.get(i);
        float gap = (bar.bottom() - bar.top()) * h / 20;
        float x = x(n, bar, w), y = n.pageY() * h, center = x - 1.4f * gap;
        if (n.measureIndex() <= 0 || n.positionInMeasure() > .25f || n.staffStep() % 2 == 0
                || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                || !(gap >= 5.5f && gap < 11 && center - bar.left() * w > .64f * gap
                        && x >= 3 * gap && x + gap < w && y >= 2 * gap && y + 2 * gap < h)) return false;
        int rows = 0;
        for (int row = Math.round(y - gap); row <= y + gap; row++) {
            for (int col = Math.round(center - .48f * gap); col <= center + .48f * gap; col++) {
                int at = row * w + col;
                if (labels[at] == OmrMeasurePostProcessor.CLEF_OR_KEY && (gray[at] & 255) < 175) {
                    rows++;
                    break;
                }
            }
        }
        if (rows < gap || !PrintedLocalAccidentalInk.compactSharp(gray, raw, w, h, center, y, gap))
            return false;
        for (int j = 0; j < notes.size(); j++) {
            var other = notes.get(j);
            if (j != i && other.measureIndex() == n.measureIndex() && other.staffIndex() == n.staffIndex()
                    && (x(other, bar, w) - x < gap || n.staffStep() == other.staffStep())) return false;
        }
        return true;
    }

    // A carried sign can survive on the upper note of a displaced second
    // because the natural is printed to the left of the displaced lower head.
    private static boolean cancelledSecond(List<ScoreNoteEvent> notes, int i, MeasureRegion bar,
            byte[] labels, byte[] raw, byte[] gray, int w, int h) {
        var n = notes.get(i);
        if (Math.abs(n.writtenAccidental()) != 1) return false;
        float gap = (bar.bottom() - bar.top()) * h / 20;
        float cx = x(n, bar, w), cy = n.pageY() * h;
        if (!(gap >= 5 && gap < 13 && cx >= 3 * gap && cx + gap < w
                && cy >= 2 * gap && cy + 2 * gap < h)) return false;
        int y = Math.round(cy), edge = Math.round(cx - 2.55f * gap);
        int marked = 0, nearby = 0;
        for (int row = y - Math.round(gap); row <= y + gap; row++)
            for (int col = edge; col <= cx - 1.4f * gap; col++)
                if (labels[row * w + col] == OmrMeasurePostProcessor.CLEF_OR_KEY) marked++;
                else if (labels[row * w + col] == OmrMeasurePostProcessor.SYMBOL) nearby++;
        if (marked < .1f * gap * gap || marked + nearby < .24f * gap * gap) return false;
        boolean prior = false, lower = false;
        for (int j = 0; j < notes.size(); j++) {
            var other = notes.get(j);
            if (i == j || n.measureIndex() != other.measureIndex() || n.staffIndex() != other.staffIndex())
                continue;
            float dx = x(other, bar, w) - cx;
            if (Math.abs(dx) < .3f * gap) {
                if (lower || !eligible(other) || n.staffStep() - other.staffStep() != 1
                        || n.clefBottomDiatonic() != other.clefBottomDiatonic()
                        || other.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        || n.stemDirection() * other.stemDirection() < 0
                        || n.stemDirection() + other.stemDirection() == 0
                        || Math.abs(other.pageY() * h - cy - .5f * gap) > .18f * gap) return false;
                lower = true;
            } else if (n.staffStep() == other.staffStep()) {
                if (dx > -3 * gap || !eligible(other) || n.clefBottomDiatonic() != other.clefBottomDiatonic()
                        || other.writtenAccidental() != n.writtenAccidental()) return false;
                prior = true;
            }
        }
        if (!prior || !lower) return false;
        // A natural extends above the box only on the left, below only on the right.
        for (int left = edge; left <= cx - 2.05f * gap; left++) {
            int right = left + Math.round(.56f * gap);
            int upper = 0, bottom = 0;
            for (int row = Math.round(.8f * gap); row <= 1.45f * gap; row++) {
                int a = (y - row) * w, b = (y + row) * w;
                if ((gray[a + left] & 255) < 195 && (gray[b + left] & 255) > 215) upper++;
                if ((gray[b + right] & 255) < 195 && (gray[a + right] & 255) > 215) bottom++;
            }
            if (upper < .31f * gap || bottom < .31f * gap) continue;
            // Rounding both uprights inward can make the whole symbol
            // taller than the generic contour limit. Require a closed box
            // and both full rails in that case, on both planes.
            if (right - left + 1 < .65f * gap
                    && narrowBox(raw, w, left, right, y, gap) && narrowBox(gray, w, left, right, y, gap))
                return true;
            for (int offset = 2; offset <= 8; offset += 3)
                if (PrintedLocalAccidentalInk.provesCloseNatural(raw, gray, w, h,
                        cx - offset * .1f * gap, cy, gap, cx - 3 * gap)) return true;
        }
        return false;
    }

    private static boolean narrowBox(byte[] ink, int w, int left, int right, int y, float gap) {
        int mid = (left + right) / 2;
        for (int side = -1; side <= 1; side += 2) {
            int rail = side < 0 ? left : right;
            for (int i = 0; i <= 1.25f * gap; i++)
                if ((ink[(y + side * i) * w + rail] & 255) > 150) return false;
            for (int i = 0; i <= .2f * gap; i++)
                if ((ink[(y + side * i) * w + mid] & 255) < 210) return false;
            for (int x = left; x <= right; x++) {
                int row = y + Math.round(side * .5f * gap - (x - mid) * .5f);
                if ((ink[row * w + x] & 255) > 145) return false;
            }
        }
        return true;
    }

    // In a packed chord the upper sharp sits one column farther left. Require both
    // printed signs independently, even when the nearer sign was classified as flat.
    private static float staggeredSharpGap(List<ScoreNoteEvent> notes, int i, MeasureRegion bar,
            byte[] labels, byte[] raw, byte[] gray, int width, int height) {
        var n = notes.get(i);
        if (n.beamCount() != 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FLAT) return 0;
        float x = x(n, bar, width);
        for (int j = Math.max(0, i - 5); j < Math.min(notes.size(), i + 6); j++) {
            var a = notes.get(j);
            if (a.measureIndex() != n.measureIndex() || a.staffIndex() != n.staffIndex()
                    || a.clefBottomDiatonic() != n.clefBottomDiatonic() || !eligible(a)
                    || a.beamCount() != 0 || a.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                    || Math.abs(a.staffStep() - n.staffStep()) != 7) continue;
            float gap = (n.pageY() - a.pageY()) * height * 2 / (a.staffStep() - n.staffStep());
            float top = Math.min(a.pageY(), n.pageY()) * height;
            if (!Float.isFinite(gap + top + x) || gap < 13 || gap > 24
                    || Math.abs(x(a, bar, width) - x) > .2f * gap
                    || x < gap * 3.5f || x >= width || top < 2 * gap || top + 5 * gap >= height) continue;
            if (markedSharp(labels, gray, raw, width, x - gap * 2.1f, top, gap)
                    && markedSharp(labels, gray, raw, width, x - gap * .95f, top + gap * 3.5f, gap))
                return gap;
        }
        return 0;
    }

    // A second displaced to the left pushes even a lower chord member's sign
    // past the usual column. Require the offset head and both printed bars.
    private static float displacedSharpGap(List<ScoreNoteEvent> notes, int i, MeasureRegion bar,
            byte[] labels, byte[] raw, byte[] gray, int width, int height) {
        var n = notes.get(i);
        if (n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.stemDirection() != -1
                || n.beamCount() != 0 || n.positionInMeasure() > .25f) return 0;
        float x = x(n, bar, width), y = n.pageY() * height;
        int start = Math.max(0, i - 7), end = Math.min(notes.size(), i + 8);
        for (int j = start; j < end; j++) {
            var upper = notes.get(j);
            int steps = upper.staffStep() - n.staffStep();
            if (upper.measureIndex() != n.measureIndex() || upper.staffIndex() != n.staffIndex()
                    || steps < 3 || upper.stemDirection() != -1 || upper.beamCount() != 0) continue;
            float gap = 2 * (y - upper.pageY() * height) / steps;
            if (!Float.isFinite(gap + x + y) || gap < 13 || gap > 24 || y < 2 * gap || y + 2 * gap >= height
                    || Math.abs(x(upper, bar, width) - x) > .25f * gap || x < 4 * gap || x >= width) continue;
            for (int k = start; k < end; k++) {
                var offset = notes.get(k);
                if (offset.measureIndex() != n.measureIndex() || offset.staffIndex() != n.staffIndex()
                        || offset.staffStep() != upper.staffStep() - 1 || offset.beamCount() != 0
                        || offset.stemDirection() > 0 || !eligible(offset)) continue;
                float edge = x(offset, bar, width);
                if (x - edge < .8f * gap || x - edge > 1.65f * gap || edge - bar.left() * width < 2.2f * gap)
                    continue;
                if (markedSharp(labels, gray, raw, width, edge - 1.5f * gap, y, gap)) return gap;
            }
        }
        return 0;
    }

    private static boolean markedSharp(byte[] labels, byte[] gray, byte[] raw, int width,
            float x, float y, float gap) {
        int reach = Math.round(.32f * gap);
        for (int col = Math.round(x) - reach; col <= Math.round(x) + reach; col++)
            for (int row = Math.round(y) - 3; row <= Math.round(y) + 3; row++)
                if (OmrScoreInterpreter.sharpBarInk(labels, gray, raw, width, col, row, gap)) return true;
        return false;
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return n.staffCount() == 2 && n.kind() == ScoreNoteEvent.Kind.PITCHED
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && !n.tiedFromPrevious()
                && !n.crossStaffBeam() && n.openStringTouch() == null && n.harmonicSemitones() == 0
                && (n.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static float x(ScoreNoteEvent n, MeasureRegion b, int width) {
        return (b.left() + n.positionInMeasure() * (b.right() - b.left())) * width;
    }

    // In a beamed third two staggered naturals can form a false sharp between them.
    // The distance between heads measures one local staff space, even on tightly cropped pages.
    private static boolean lowerNatural(List<ScoreNoteEvent> notes, int i, MeasureRegion bar,
            byte[] labels, byte[] raw, byte[] gray, int width, int height, float gap) {
        var lower = notes.get(i);
        float x = x(lower, bar, width);
        for (int j = Math.max(0, i - 4); j <= Math.min(notes.size() - 1, i + 4); j++) {
            var upper = notes.get(j);
            if (upper.measureIndex() != lower.measureIndex() || upper.staffIndex() != lower.staffIndex()
                    || upper.clefBottomDiatonic() != lower.clefBottomDiatonic() || !eligible(upper)
                    || upper.staffStep() != lower.staffStep() + 2
                    || Math.abs(x(upper, bar, width) - x) > gap * .25f) continue;
            float space = (lower.pageY() - upper.pageY()) * height;
            if (space >= gap * .75f && space <= gap * 1.35f
                    && StackedNaturalColumn.offsetNatural(labels, raw, gray, width, height,
                            Math.round(x - 2.45f * space), Math.round(x - 1.55f * space),
                            lower.pageY() * height, space)) return true;
        }
        return false;
    }

    private static int columnPartner(List<ScoreNoteEvent> notes, int i, MeasureRegion b, int width, float gap) {
        var n = notes.get(i);
        int best = -1;
        for (int j = Math.max(0, i - 4); j <= Math.min(notes.size() - 1, i + 4); j++) {
            var a = notes.get(j);
            if (i != j && a.measureIndex() == n.measureIndex() && a.staffIndex() == n.staffIndex()
                    && a.clefBottomDiatonic() == n.clefBottomDiatonic() && eligible(a)
                    && Math.abs(x(a, b, width) - x(n, b, width)) < .3f * gap
                    && a.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                    && (best < 0 || Math.abs(n.staffStep() - a.staffStep())
                            < Math.abs(n.staffStep() - notes.get(best).staffStep()))) best = j;
        }
        return best;
    }

    private static void carry(List<ScoreNoteEvent> original, List<ScoreNoteEvent> edits, int owner, int sign,
            MeasureRegion bar, byte[] labels, byte[] raw, byte[] gray, int width, int height, float gap, boolean displaced) {
        var n = original.get(owner);
        float previous = x(n, bar, width), priorColumn = previous;
        for (int i = owner + 1; i < original.size() && i - owner <= 32; i++) {
            var next = original.get(i);
            if (next.measureIndex() != n.measureIndex()) break;
            if (next.staffIndex() != n.staffIndex()) continue;
            float pos = x(next, bar, width);
            if (next.clefBottomDiatonic() != n.clefBottomDiatonic() || pos < previous - gap * .4f) break;
            if (pos > previous + (displaced ? 1f : .4f) * gap) {
                priorColumn = previous;
                previous = pos;
            }
            if (next.staffStep() == n.staffStep()) {
                if (next.writtenAccidental() == sign) continue;
                if (!eligible(next) || next.writtenAccidental() != (sign == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                        ? ScoreNoteEvent.ACCIDENTAL_SHARP : ScoreNoteEvent.ACCIDENTAL_FROM_KEY)) break;
                float y = next.pageY() * height;
                if (!Float.isFinite(pos + y) || pos - priorColumn < gap || pos + gap >= width
                        || y < 2 * gap || y + 2 * gap >= height
                        || Math.abs(next.pageY() - n.pageY()) * height > .34f * gap
                        || !PrintedAccidentalSpineRecovery.unmarkedRepeat(labels, raw, gray, width, height,
                                Math.min(priorColumn, pos - 1.4f * gap), pos, y, gap)) break;
                edits.set(i, next.withWrittenAccidental(sign));
            }
        }
    }

    private static boolean doubleSharp(byte[] raw, byte[] gray, int width, int height,
            float x, float y, float gap, byte[] symbols, boolean onLine, boolean beamed) {
        int r = Math.round(.45f * gap), cy = Math.round(y);
        for (int cx = Math.round(x - (onLine ? 1.9f : 1.45f) * gap); cx <= x - .94f * gap; cx++) {
            // For a beamed ledger note the cross must also own its semantic center.
            if (beamed && symbols[cy * width + cx] != OmrMeasurePostProcessor.SYMBOL) continue;
            // A staff rule can occupy the waist. Require symbol ink on the arms instead.
            if (onLine) {
                int arms = 0;
                for (int dy = -1; dy <= 1; dy += 2) {
                    for (int dx = -1; dx <= 1; dx += 2) {
                        for (int d = Math.round(.28f * gap); d <= r; d++) {
                            if (symbols[(cy + dy * d) * width + cx + dx * d] == OmrMeasurePostProcessor.SYMBOL) {
                                arms++;
                                break;
                            }
                        }
                    }
                }
                if (arms < 3) continue;
            }
            if (DoubleSharpGlyph.matchesRaw(raw, width, height, cx - r, cy - r, cx + r, cy + r, gap)
                    && DoubleSharpGlyph.matchesRaw(gray, width, height, cx - r, cy - r, cx + r, cy + r, gap)) return true;
        }
        return false;
    }

    // A third hook can still be provisional here. The stacked strokes of
    // a preceding flag can supply two oblique bars
    // and both apparent spines. Keep looking for a sharp outside its ink.
    static int precedingFlag(List<ScoreNoteEvent> notes, ScoreNoteEvent current, MeasureRegion bar,
            byte[] raw, byte[] gray, int w, int h, float x, float y, float gap) {
        for (var prior : notes) {
            if (prior.measureIndex() != current.measureIndex() || prior.staffIndex() != current.staffIndex()
                    || prior.beamCount() < 2 || prior.stemDirection() != 1 || !eligible(prior)) continue;
            float cx = x(prior, bar, w), cy = prior.pageY() * h;
            if (!(x - cx >= 1.5f * gap && x - cx <= 3.5f * gap && cy > y && cy - y < 4 * gap)) continue;
            var a = PairedTremoloInk.stem(raw, w, h, cx, cy, gap, 1);
            var b = PairedTremoloInk.stem(gray, w, h, cx, cy, gap, 1);
            if (a == null || b == null || Math.abs(a.x() - b.x()) > .16f * gap
                    || Math.abs(a.endY() - b.endY()) > .2f * gap
                    || y - a.endY() < gap || y - a.endY() > 3.2f * gap) continue;
            if (PairedTremoloInk.flagRibbons(raw, w, h, a, gap, 1, .23 * gap, true)
                    && PairedTremoloInk.flagRibbons(gray, w, h, b, gap, 1, .23 * gap, true))
                return Math.round(a.x() + gap);
        }
        return -1;
    }

    private static boolean sharp(byte[] raw, byte[] gray, int width, float x, float y, float g, boolean paired) {
        return sharp(raw, gray, width, x, y, g, paired, 0);
    }

    private static boolean sharp(byte[] raw, byte[] gray, int width, float x, float y, float g, boolean paired,
            int left) {
        // Several adjacent fits are required, even if a companion sharp corroborates the column.
        int hits = 0;
        for (int cx = Math.max(left, Math.round(x - 1.7f * g)); cx <= x - .65f * g; cx++) {
            for (int cy = Math.round(y - .24f * g); cy <= y + .24f * g; cy++) {
                if (angledSharp(raw, width, cx, cy, g) && angledSharp(gray, width, cx, cy, g)
                        && (cx <= x - 1.05f * g || outerSpine(raw, width, cx, cy, g)
                                && outerSpine(gray, width, cx, cy, g))
                        && ++hits >= (paired ? 2 : 5)) return true;
            }
        }
        return false;
    }

    // Next to a chord, one long stem can supply both ends of a supposed sharp.
    // Its outer spine must also cross the space between the two crossbars.
    private static boolean outerSpine(byte[] plane, int width, int x, int y, float gap) {
        int at = y * width + x - Math.round(.27f * gap);
        int radius = Math.round(.12f * gap);
        for (int row = -1; row <= 1; row++)
            for (int dx = -radius; dx <= radius; dx++)
                if ((plane[at + row * width + dx] & 255) < 166) return true;
        return false;
    }

    private static boolean angledSharp(byte[] plane, int width, int x, int y, float gap) {
        int wing = Math.round(.27f * gap);
        int lift = Math.round(.2f * gap);
        for (int side = -1; side <= 1; side += 2) {
            int at = y * width + x + side * wing;
            for (int dir = -1; dir <= 1; dir += 2) {
                int row = at + dir * Math.round(.51f * gap) * width;
                int p = row - side * lift * width;
                int q = row + side * lift * width;
                int dark = Math.min(plane[p] & 255, plane[p - side] & 255);
                int light = plane[q - 3 * side] & 255;
                if (dark > 130 || dark + 30 > light) return false;
            }
        }
        // Two adjacent stems can supply both spines, with the staff
        // supplying thin rules. A printed crossbar also fills the centre.
        int minRun = Math.max(2, Math.round(.17f * gap));
        int radius = Math.round(.26f * gap);
        for (int dir = -1; dir <= 1; dir += 2) {
            int center = y + dir * Math.round(.51f * gap);
            int run = 0;
            for (int row = center - radius; row <= center + radius; row++) {
                int p = row * width + x;
                if ((plane[p] & 255) < 166) {
                    if (++run >= minRun) break;
                } else run = 0;
            }
            if (run < minRun) return false;
        }
        // A single nearby stem can supply both ends on one side.
        // Require both spines and ink above and below the crossbars.
        // One end alone can belong to a sign on a neighboring chord tone.
        int ends = 0;
        for (int side = -1; side <= 1; side += 2) {
            boolean spine = false;
            for (int end = -1; end <= 1; end += 2) {
                int support = 0;
                for (int i = 0; i < 5; i++) {
                    int at = (y + end * Math.round((.92f + i * .065f) * gap)) * width + x + side * wing;
                    int dark = Math.min(plane[at] & 255, Math.min(plane[at + 1] & 255, plane[at - 1] & 255));
                    int paper = plane[at - side * wing] & 255;
                    if (dark < 156 && dark + 16 < paper) support++;
                }
                if (support >= 3) {
                    spine = true;
                    ends |= end < 0 ? 1 : 2;
                }
            }
            if (!spine) return false;
        }
        return ends == 3;
    }
}
