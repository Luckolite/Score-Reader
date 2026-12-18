// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A long, tapered upper beam between a tied quarter and a closed quintuplet.
 * Require independent bass anchors and measured rail depths before repairing the pulse. */
final class FirstRunEvidence {
    private FirstRunEvidence() {}

    static ScorePageInterpretation recover(ScorePageInterpretation score, byte[] labels,
            byte[] gray, byte[] raw, int width, int height) {
        if (score.openingPickup() || score.firstMeasureNumber() > 1 || score.measures().isEmpty()) return score;
        var bar = score.measures().get(0);
        float gap = (bar.bottom() - bar.top()) * height / 20;
        float span = (bar.right() - bar.left()) * width;
        if (!(gap >= 11 && gap <= 28 && span >= gap * 20 && bar.left() * width >= gap
                && bar.right() * width < width)) return score;
        var rests = score.rests().stream().filter(r -> r.measureIndex() == 0).toList();
        if (rests.size() != 1 || rests.get(0).staffIndex() != 1 || rests.get(0).durationBeats() != .5) return score;
        float rest = rests.get(0).positionInMeasure();
        List<Integer> upper = new ArrayList<>(), bass = new ArrayList<>();
        var notes = score.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != 0 || ScoreNoteTiming.grace(n)) continue;
            if (n.staffCount() != 2 || n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.leadingRestBeats() != 0
                    || n.augmentationDots() != 0 || !(n.positionInMeasure() >= 0 && n.positionInMeasure() <= 1))
                return score;
            (n.staffIndex() == 0 ? upper : bass).add(i);
        }
        if (upper.size() < 22 || upper.size() > 128 || bass.size() < 8 || bass.size() > 32) return score;
        var order = Comparator.comparingDouble((Integer i) -> score.notes().get(i).positionInMeasure());
        upper.sort(order);
        bass.sort(order);
        int ornament = -1, cap = -1;
        // Segmentation may put an attack on the end of the grace stem
        // and a second one on the actual rail, below a tied ledger head.
        if (notes.get(upper.get(0)).beamCount() != 0) {
            ornament = upper.remove(0);
            cap = upper.remove(1);
            for (var group : score.clockContextSource().voiceGroups())
                if (group.noteIndices().contains(ornament) || group.noteIndices().contains(cap)) return score;
        }
        int end = upper.size() - 5;
        var last = notes.get(upper.get(end));
        var first = notes.get(upper.get(0));
        var second = notes.get(upper.get(1));
        if (last.tupletDivisor() != 5 || Math.abs(rest - last.positionInMeasure()) > .007f
                || first.beamCount() != 0 || first.unbeamedDurationBeats() != 1
                || first.tiedFromPrevious() || second.tiedFromPrevious() || second.beamCount() != 4)
            return score;
        int strong = 0;
        for (int i = 1; i < end; i++) {
            var n = notes.get(upper.get(i));
            if (n.tupletDivisor() != 1 || n.stemDirection() > 0 || n.followingRestBeats() != 0) return score;
            if (n.beamCount() == 4) strong++;
        }
        if (strong < (end - 1) * .75f) return score;

        // Two chord attacks before a literal eighth rest and a quarter/eighth answer.
        var chords = new ArrayList<List<Integer>>();
        float column = -1;
        for (int i : bass) {
            var n = notes.get(i);
            if (n.tupletDivisor() != 1 || n.stemDirection() > 0) return score;
            if (n.positionInMeasure() - column > .006f) {
                chords.add(new ArrayList<>());
                column = n.positionInMeasure();
            }
            chords.get(chords.size() - 1).add(i);
        }
        if (chords.size() != 4) return score;
        float[] pos = new float[4];
        for (int c = 0; c < 4; c++) {
            var group = chords.get(c);
            if (group.size() < 2) return score;
            pos[c] = notes.get(group.get(0)).positionInMeasure();
            int supported = 0;
            for (int i : group) {
                var n = notes.get(i);
                if (n.followingRestBeats() != (c == 1 ? .5f : 0)) return score;
                if (c == 3 ? n.beamCount() == 1 : n.beamCount() == 0 && n.unbeamedDurationBeats() == 1) supported++;
            }
            if (supported == 0 || c == 0 && supported != group.size() || c == 3 && 2 * supported <= group.size() && (cap < 0 || group.size() < 3))
                return score;
        }
        if (Math.abs(pos[0] - first.positionInMeasure()) > .007f || pos[1] >= second.positionInMeasure()
                || pos[2] <= rest || pos[3] - pos[2] < 1.3f * (pos[2] - rest)) return score;

        float left = bar.left() * width;
        int x = Math.round(left + pos[1] * span - gap * .2f);
        int y = Math.round(first.pageY() * height);
        int base = Math.round(last.pageY() * height);
        int opening = Math.round(left + first.positionInMeasure() * span);
        float advance = (left + second.positionInMeasure() * span - x) / gap;
        if (advance < .75f || advance > 2.3f || x - opening < gap * 1.5f || x - opening > gap * 5
                || y < gap * 2 || base < y + gap * 2 || base + gap * 7 >= height
                || !tiedHead(labels, gray, raw, width, opening, x, y, gap)) return score;
        int step = last.staffStep() + Math.round((base - y) * 2 / gap);
        if (Math.abs(step - first.staffStep()) > 1 || Math.abs(step - second.staffStep()) > 2) return score;

        // Four rails fill almost three staff spaces. Locate the change to the
        // two continuing rails from the ink, independently of the head labels.
        notes = new ArrayList<>(notes);
        int taper = 0;
        float prior = x;
        for (int i = 1; i < end; i++) {
            int index = upper.get(i);
            var n = notes.get(index);
            float next = left + span * n.positionInMeasure();
            if (next - prior < .61f * gap || next - prior > 2.3f * gap) return score;
            int at = Math.round((prior + next) / 2 - .42f * gap);
            int beams = depth(labels, gray, raw, width, at, base, gap);
            if (beams == 2) taper++;
            else if (beams != 4 || taper > 0) return score;
            notes.set(index, n.withBeamAndStem(beams, -1, 0));
            prior = next;
        }
        if (taper == 0 || taper > 4) return score;
        for (int c = 1; c < 4; c++)
            for (int i : chords.get(c)) notes.set(i, notes.get(i).withBeamAndStem(c == 3 ? 1 : 0, -1, c == 3 ? 0 : 1));
        if (cap >= 0) {
            var mark = notes.get(ornament);
            var beam = notes.get(cap);
            int gx = Math.round(left + span * mark.positionInMeasure());
            int gy = Math.round(mark.pageY() * height);
            int cx = Math.round(left + span * beam.positionInMeasure());
            int cy = Math.round(beam.pageY() * height);
            if (mark.stemDirection() != 1 || mark.beamCount() != 2 || beam.stemDirection() != 0
                    || mark.tiedFromPrevious() || beam.tiedFromPrevious() || beam.beamCount() != 1
                    || Math.abs(cx - x) > .3 * gap || Math.abs(cy - base) > .5 * gap
                    || gy < y + 2 * gap || gy > y + 4 * gap || gx < 2 * gap || opening - gx > gap * 2
                    || gx + gap >= width || x + gap >= width || cy < gap || cy + gap >= height
                    || gy + gap >= height || gy < 3 * gap
                    || density(labels, gray, raw, width, gx, gy, gap) > .07 * gap * gap
                    || density(labels, gray, raw, width, cx, cy, gap) > .18 * gap * gap) return score;
            // Find the smaller, filled head above and left of the empty stem.
            int best = 0, px = 0, py = 0;
            for (int yy = Math.round(gy - 2 * gap); yy <= gy - gap; yy += 2)
                for (int xx = Math.round(gx - 1.25f * gap); xx <= gx - .45f * gap; xx += 2) {
                    int hits = density(labels, gray, raw, width, xx, yy, gap);
                    if (hits > best) {
                        best = hits;
                        px = xx;
                        py = yy;
                    }
                }
            if (best < gap * gap * .15 || px < left || py < y + gap || py > y + 2.1 * gap) return score;
            notes.set(ornament, new ScoreNoteEvent(0, (px - left) / span, step - Math.round((py - y) * 2 / gap),
                    0, 2, py / (float) height, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                    .withClef(first.clefBottomDiatonic()).withArticulations(NoteOrnament.GRACE));
        }
        var quarter = first.withStaffStep(step);
        notes.set(upper.get(0), quarter);
        var tied = quarter.withPositionInMeasure((x - left) / span).withBeamAndStem(4, -1, 0)
                .withIncomingTie(quarter.writtenAccidental());
        restoreSharps(notes, upper, labels, gray, raw, width, height, left, span, gap, x);
        int insert = upper.get(1);
        var owners = new ArrayList<Integer>(notes.size() + 1);
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        if (cap < 0) {
            notes.add(insert, tied);
            owners.add(insert, -1);
        } else notes.set(cap, tied);
        recoverGraceOctave(notes, owners, labels, gray, raw, width, height, left, span, pos, gap);
        var repaired = score.withNotes(notes, owners);
        return ScoreNoteTiming.openingBeamPulse(repaired, ScoreNoteTiming.openingTiedQuarter(repaired),
                TerminalQuintuplet.clock(repaired)).size() == end ? repaired : score;
    }

    // A small lower grace can disappear on a ledger line. Require a measured
    // octave in the following chord and an independent head at the grace column.
    private static void recoverGraceOctave(List<ScoreNoteEvent> notes, List<Integer> owners,
            byte[] labels, byte[] gray, byte[] raw, int w, int h, float left, float span, float[] pos, float gap) {
        int grace = -1;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != 0 || n.staffIndex() != 1 || !ScoreNoteTiming.grace(n)
                    || n.positionInMeasure() <= pos[0] || n.positionInMeasure() >= pos[1]) continue;
            if (grace >= 0) return;
            grace = i;
        }
        if (grace < 0) return;
        var upper = notes.get(grace);
        if (upper.beamCount() != 1 || upper.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return;
        boolean anchored = false;
        ScoreNoteEvent lower = null;
        for (var n : notes) {
            if (n.measureIndex() != 0 || n.staffIndex() != 1
                    || Math.abs(n.positionInMeasure() - pos[1]) > .006f) continue;
            if (n.staffStep() == upper.staffStep()) anchored = true;
            if (n.staffStep() == upper.staffStep() - 7) lower = n;
        }
        if (!anchored || lower == null || lower.writtenAccidental() != upper.writtenAccidental()
                || Math.abs((lower.pageY() - upper.pageY()) * h / gap - 3.5f) > .25f) return;
        int x = Math.round(left + span * upper.positionInMeasure()), y = Math.round(lower.pageY() * h);
        int radius = Math.round(gap * .29f), hits = 0;
        if (x < radius || x + radius >= w || y < radius || y + radius >= h) return;
        for (int j = -radius; j <= radius; j++)
            for (int i = -radius; i <= radius; i++) {
                int p = (y + j) * w + x + i;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD
                        && (raw[p] & 255) < 175 && (gray[p] & 255) < 140) hits++;
            }
        if (hits < gap * gap * .1f) return;
        notes.add(grace + 1, new ScoreNoteEvent(0, upper.positionInMeasure(), lower.staffStep(), 1, 2,
                lower.pageY(), false, 0, 1, lower.writtenAccidental(), 0, 1, 0, upper.articulations(),
                lower.clefBottomDiatonic(), false, 0, false, lower.octaveShift()));
        owners.add(grace + 1, -1);
    }

    // Compressed sharps have an upper-right and lower-left extension; a
    // natural has the opposite polarity. Require two independently read bars.
    private static void restoreSharps(List<ScoreNoteEvent> notes, List<Integer> upper, byte[] labels,
            byte[] gray, byte[] raw, int w, int h, float left, float span, float gap, int previous) {
        var active = new java.util.HashSet<Integer>();
        for (int i = 1; i < upper.size(); i++) {
            int index = upper.get(i);
            var n = notes.get(index);
            int x = Math.round(left + span * n.positionInMeasure());
            int y = Math.round(n.pageY() * h);
            if (n.clefBottomDiatonic() != notes.get(upper.get(0)).clefBottomDiatonic()
                    || n.tiedFromPrevious() || y < gap || y + gap >= h || x < 2 * gap) {
                active.remove(n.staffStep());
                previous = x;
                continue;
            }
            boolean fromKey = n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
            boolean pairedDouble = n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP
                    && active.contains(n.staffStep()) && i + 1 < upper.size();
            if (!fromKey) active.remove(n.staffStep());
            if ((fromKey || pairedDouble) && x - previous >= 1.32f * gap) {
                int count = 0, total = 0;
                for (int yy = y - Math.round(.8f * gap); yy < y + .8f * gap; yy++)
                    for (int xx = x - Math.round(1.25f * gap); xx < x - gap * .5f; xx++) {
                        int p = yy * w + xx;
                        if (labels[p] == OmrMeasurePostProcessor.CLEF_OR_KEY && (gray[p] & 255) < 175) {
                            count++;
                            total += xx;
                        }
                    }
                if (count > gap * gap * .12f) {
                    active.remove(n.staffStep());
                    int center = Math.round(total / (float) count);
                    if (pairedDouble) {
                        // A natural mistaken for a double sharp can mark both closely packed heads.
                        int following = upper.get(i + 1);
                        var next = notes.get(following);
                        if (next.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_DOUBLE_SHARP
                                && Math.abs(next.staffStep() - n.staffStep()) == 1
                                && left + span * next.positionInMeasure() - x < gap
                                && natural(gray, w, center, y, gap) && natural(raw, w, center, y, gap)) {
                            notes.set(index, n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL));
                            notes.set(following, next.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
                        }
                    } else if (count >= gap * gap * .27f) {
                        for (float size : new float[] {gap, gap * .72f})
                            if (sharp(gray, w, center, y, size) && sharp(raw, w, center, y, size))
                                active.add(n.staffStep());
                    }
                }
            }
            if (active.contains(n.staffStep())) notes.set(index, n.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_SHARP));
            previous = x;
        }
    }

    private static boolean natural(byte[] ink, int w, int x, int y, float gap) {
        int radius = Math.round(gap * .28f), start = Math.round(.5f * gap), stop = Math.round(.76f * gap);
        int center = 0;
        for (int i = -2; i <= 2; i++) center += ink[y * w + x + i] & 255;
        int first = 0;
        for (int side : new int[] {-1, 1}) {
            int bar = Integer.MAX_VALUE;
            for (int j = Math.round(.16f * gap); j <= start; j++) {
                int row = 0;
                for (int i = -2; i <= 2; i++) row += ink[(y + j * side) * w + x + i] & 255;
                bar = Math.min(bar, row);
            }
            if (center - bar < 5 * 12) return false;
            int darkest = Integer.MAX_VALUE, lightest = 0, at = 0;
            for (int i = -radius; i <= radius; i++) {
                int column = 0;
                for (int j = start; j <= stop; j++) column += ink[(y + side * j) * w + x + i] & 255;
                if (column < darkest) {
                    at = i;
                    darkest = column;
                }
                lightest = Math.max(lightest, column);
            }
            if (lightest - darkest < 18 * (stop - start + 1)) return false;
            if (side == -1) first = at;
            else if (at - first < gap * .12f) return false;
        }
        return true;
    }

    private static boolean sharp(byte[] ink, int w, int x, int y, float gap) {
        int radius = Math.round(.27f * gap), extent = Math.round(.8f * gap);
        int upper = 255, lower = 255, seam = 0;
        for (int j = -extent; j <= extent; j++) {
            int sum = 0;
            for (int i = -radius; i <= radius; i++) sum += ink[(y + j) * w + x + i] & 255;
            int mean = sum / (radius * 2 + 1);
            if (j <= -gap * .24f) upper = Math.min(upper, mean);
            else if (j >= gap * .08f) lower = Math.min(lower, mean);
            else seam = Math.max(seam, mean);
        }
        if (seam - Math.max(upper, lower) < 6 || Math.max(upper, lower) > 163) return false;
        for (int side : new int[] {-1, 1}) {
            int contrast = 0;
            for (int j = Math.round(gap * .46f); j <= extent; j++)
                for (int i = 1; i <= radius; i++) {
                    int p = (y + j * side) * w + x;
                    contrast += (ink[p + i * side] & 255) - (ink[p - i * side] & 255);
                }
            if (contrast < gap * gap) return false;
        }
        return true;
    }

    private static int density(byte[] labels, byte[] gray, byte[] raw, int width, int x, int y, float gap) {
        int radius = Math.round(.38f * gap), count = 0;
        for (int yy = y - radius; yy <= y + radius; yy++)
            for (int xx = x - radius; xx <= x + radius; xx++) {
                int p = yy * width + xx;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD && (gray[p] & 255) < 140
                        && (raw[p] & 255) < 175) count++;
            }
        return count;
    }

    private static boolean tiedHead(byte[] labels, byte[] gray, byte[] raw, int w,
            int first, int x, int y, float gap) {
        int radius = Math.round(.43f * gap), head = 0;
        for (int yy = y - radius; yy <= y + radius; yy++)
            for (int xx = x - radius; xx <= x + radius; xx++) {
                int p = yy * w + xx;
                if (labels[p] == OmrMeasurePostProcessor.NOTEHEAD
                        && (gray[p] & 255) < 140 && (raw[p] & 255) < 175) head++;
            }
        if (head < .33f * gap * gap) return false;
        int arc = 0;
        for (int xx = first + radius; xx < x - radius; xx++)
            for (int yy = Math.round(y - gap); yy < y - gap * .38f; yy++) {
                int p = yy * w + xx;
                if ((gray[p] & 255) < 170 && (raw[p] & 255) < 200) {
                    arc++;
                    break;
                }
            }
        return arc > (x - first - 2 * radius) * .73f;
    }

    private static int depth(byte[] labels, byte[] gray, byte[] raw, int w, int x, int base, float gap) {
        int radius = Math.round(gap * .13f);
        int ink = 0, mask = 0;
        for (int y = Math.round(base - gap * 1.6f); y < base + gap * 6; y++) {
            int dark = 0, symbol = 0;
            for (int xx = x - radius; xx <= x + radius; xx++) {
                int p = y * w + xx;
                if ((gray[p] & 255) < 160 && (raw[p] & 255) < 175) dark++;
                if (labels[p] == OmrMeasurePostProcessor.SYMBOL) symbol++;
            }
            if (dark > radius) ink++;
            if (symbol > radius) mask++;
        }
        if (ink > gap * 2.3f && mask > gap * .8f) return 4;
        return ink >= gap && ink < gap * 2.1f && mask >= gap * .6f ? 2 : 0;
    }
}
