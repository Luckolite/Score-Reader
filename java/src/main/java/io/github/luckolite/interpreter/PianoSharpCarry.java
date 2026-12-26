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

    private static boolean sharp(byte[] raw, byte[] gray, int width, float x, float y, float g, boolean paired) {
        // Several adjacent fits are required, even if a companion sharp corroborates the column.
        int hits = 0;
        for (int cx = Math.round(x - 1.7f * g); cx <= x - .65f * g; cx++) {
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
        // A sharp needs independent ink on each side of the crossbars.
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
                if (support >= 3) spine = true;
            }
            if (!spine) return false;
        }
        return true;
    }
}
