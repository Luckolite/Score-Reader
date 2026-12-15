// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;

/** Three bass dyads can alternate with upper-staff heads on short rising beams beneath the bass staff. */
final class CrossStaffBassAccompaniment {
    private CrossStaffBassAccompaniment() {}

    static ScorePageInterpretation restore(ScorePageInterpretation score, byte[] labels, byte[] gray, byte[] original,
            int width, int height) {
        if (gray == null || original == null || gray == original
                || gray.length != (long) width * height || original.length != gray.length) return score;
        var notes = score.notes();
        var byMeasure = new ArrayList<List<Head>>(score.measures().size());
        for (int i = 0; i < score.measures().size(); i++) byMeasure.add(new ArrayList<>());
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.staffCount() != 2 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL || note.tupletDivisor() != 1
                    || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
            var region = score.measures().get(note.measureIndex());
            float x = (region.left() + note.positionInMeasure() * (region.right() - region.left())) * width;
            byMeasure.get(note.measureIndex()).add(new Head(i, x, note.pageY() * height, note));
        }
        var changed = new ArrayList<>(notes);
        var rejected = new BitSet();
        var additions = new java.util.HashMap<Integer, ScoreNoteEvent>();
        var revisedOwners = new HashSet<Integer>();
        var clock = score.clockContextSource();
        for (int bar = 0; bar < byMeasure.size(); bar++) {
            var heads = byMeasure.get(bar);
            var region = score.measures().get(bar);
            float gap = (region.bottom() - region.top()) * height / 20f;
            if (heads.size() < 11 || heads.size() > 24 || gap < 12 || gap > 28) continue;
            var pairs = pairs(heads, gray, original, width, height, gap);
            if (pairs.size() == 2 && labels != null && labels.length == gray.length) {
                Pair recovered = missingDyad(heads, pairs, labels, gray, original, width, height, gap);
                if (recovered != null) pairs.add(recovered);
            } else if (heads.size() < 12) continue;
            if (pairs.size() != 3) continue;
            pairs.sort(java.util.Comparator.comparingDouble(pair -> pair.bass.x));
            if (!distinctRepeatedPairs(pairs, gap)) continue;
            restoreFlaggedAnswer(score, heads, pairs.get(2), changed, gray, original, width, height, gap);
            for (var pair : pairs) {
                var bass = pair.bass.note;
                changed.set(pair.bass.index, bass.withBeamDotsAndStem(1, 0, -1, 0));
                if (pair.partner.index < 0) additions.put(pair.bass.index, pair.partner.note);
                else changed.set(pair.partner.index, pair.partner.note.withBeamDotsAndStem(1, 0, -1, 0));
                changed.set(pair.treble.index, pair.treble.note.withCrossedBassDyad(bass)
                        .withBeamDotsAndStem(1, 0, -1, 0));
                for (var head : heads) {
                    if (head == pair.bass || head == pair.partner || head == pair.treble
                            || head.note.staffIndex() != 1 || head.note.tiedFromPrevious()
                            || head.note.boundaryTies() != 0
                            || head.x < pair.leftX - .30f * gap || head.x > pair.rightX + .30f * gap
                            || head.y < pair.bass.y + 1.45f * gap) continue;
                    float railY = Math.round(pair.leftY
                            + (head.x - pair.leftX) * (pair.rightY - pair.leftY) / (pair.rightX - pair.leftX));
                    if (Math.abs(head.y - railY) <= gap * .49f && !clock.ownsNote(head.index)
                            && (head.note.articulations() == 0
                                || isolatedRailMark(head, pair, gray, original, width, height, gap, railY)))
                        rejected.set(head.index);
                }
            }
        }
        if (additions.isEmpty() && rejected.isEmpty() && changed.equals(notes)) return score;
        var retained = new ArrayList<ScoreNoteEvent>();
        var indices = new ArrayList<Integer>();
        for (int i = 0; i < changed.size(); i++) {
            if (!rejected.get(i)) {
                if (!changed.get(i).equals(notes.get(i))) revisedOwners.add(i);
                retained.add(changed.get(i));
                indices.add(i);
                var upper = additions.get(i);
                if (upper != null) {
                    retained.add(upper);
                    indices.add(-1);
                }
            }
        }
        var retainedClock = clock.withoutNoteObservations(revisedOwners);
        return score.withNotes(retained, indices).withClockContextSource(additions.isEmpty()
                ? retainedClock.withoutUnownedNotes(rejected) : retainedClock.afterNoteInsertions(indices));
    }

    private static List<Pair> pairs(List<Head> heads, byte[] gray, byte[] raw, int width, int height, float gap) {
        var pairs = new ArrayList<Pair>();
        for (var bass : heads) {
            if (bass.note.staffIndex() != 1 || bass.y < 0 || bass.note.crossStaffBeam()) continue;
            Head partner = null;
            for (var peer : heads) {
                if (peer.note.staffIndex() != 1 || Math.abs(peer.x - bass.x) > .23f * gap
                        || bass.y - peer.y < .72f * gap || bass.y - peer.y > 2.42f * gap) continue;
                if (bass.y - peer.y > 1.68f * gap && !sharedDownstem(peer, bass, gray, raw, width, gap)) continue;
                if (partner != null) { partner = null; break; }
                partner = peer;
            }
            if (partner == null) continue;
            Pair match = null;
            for (var treble : heads) {
                if (!crossing(bass, treble, gap)) continue;
                var pair = beam(bass, partner, treble, gray, raw, width, height, gap);
                if (pair == null) continue;
                if (match != null) return List.of();
                match = pair;
            }
            if (match != null) pairs.add(match);
        }
        return pairs;
    }

    // A flag can descend into the top staff rule and be mistaken for part of it.
    // Require a literal eighth rest and a matching final offbeat on the rising bass beam.
    private static void restoreFlaggedAnswer(ScorePageInterpretation score, List<Head> heads,
            Pair closing, List<ScoreNoteEvent> changed, byte[] gray, byte[] raw, int width, int height, float gap) {
        int bar = closing.bass.note.measureIndex();
        ScoreMeterChange meter = null;
        for (var m : score.meterChanges())
            if (m.measureIndex() <= bar && (meter == null || m.measureIndex() > meter.measureIndex())) meter = m;
        if (meter == null || meter.numerator() != 3 || meter.denominator() != 4) return;
        for (var head : heads) {
            var n = head.note;
            if (n.staffIndex() != 0 || n.stemDirection() != 1 || n.beamCount() != 0
                    || n.unbeamedDurationBeats() != 1 || n.augmentationDots() != 0
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.crossStaffBeam() || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || Math.abs(head.x - closing.treble.x) > .35f * gap
                    || head.y > closing.treble.y - 2 * gap) continue;
            Head previous = null;
            int melody = 0;
            for (var h : heads) {
                if (h.note.staffIndex() != 0 || h.y > closing.treble.y - 2 * gap || h == head) continue;
                if (h.x < closing.bass.x && h.note.beamCount() == 0
                        && h.note.unbeamedDurationBeats() == 1 && h.note.augmentationDots() == 0
                        && h.note.followingRestBeats() == 0 && h.note.leadingRestBeats() == 0) {
                    if (previous == null || h.x > previous.x) previous = h;
                } else return;
                melody++;
            }
            if (previous == null || melody != 2) return;
            int count = 0;
            for (var r : score.rests()) {
                if (r.measureIndex() == bar && r.staffIndex() == 0 && r.durationBeats() == .5
                        && r.kind() == ScoreRestEvent.Kind.LITERAL
                        && r.positionInMeasure() > previous.note.positionInMeasure()
                        && r.positionInMeasure() < n.positionInMeasure()) count++;
            }
            if (count != 1 || !downwardFlag(gray, raw, width, height, head.x, head.y, gap)) continue;
            changed.set(previous.index, previous.note.withFollowingRest(.5f));
            changed.set(head.index, n.withBeamDotsAndStem(1, 0, 1, 0));
        }
    }

    static boolean downwardFlag(byte[] gray, byte[] raw, int width, int height, float x, float y, float gap) {
        int axis = Math.round(x + .45f * gap), top = Math.round(y - 2.85f * gap);
        int radius = Math.round(.16f * gap), flank = Math.round(.28f * gap);
        if (axis - radius - flank < 0 || axis + 2 * gap >= width || top < 0 || y >= height) return false;
        if (!shaft(gray, raw, width, axis, top, Math.round(y - .6f * gap), radius, flank)) return false;
        int hits = 0;
        for (int i = 0; i <= 10; i++) {
            int row = Math.round(y - (1.55f - i * .11f) * gap);
            int center = axis + Math.round((.19f + .056f * i) * gap);
            for (int dx = -radius; dx <= radius; dx++) {
                int pixel = row * width + center + dx;
                if (stroke(gray, pixel, flank) && stroke(raw, pixel, flank)) {
                    hits++;
                    break;
                }
            }
        }
        return hits >= 9;
    }

    private static boolean isolatedRailMark(Head head, Pair pair, byte[] gray, byte[] raw,
            int width, int height, float gap, float railY) {
        if (head.note.articulations() != NoteOrnament.withTremolo(0, 1)
                || head.x < pair.leftX + gap || head.x > pair.rightX - .65f * gap
                || head.note.beamCount() != 0 || head.note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
            return false;
        int x = Math.round(head.x), y = Math.round(railY), extent = Math.round(.7f * gap);
        if (y < extent || y + extent >= height || !beamBody(gray, raw, width, x, y)) return false;
        int thickness = 1;
        for (int side = -1; side <= 1; side += 2) {
            int blank = 0;
            for (int dy = 1; dy <= extent && blank < 2; dy++) {
                int at = (y + side * dy) * width + x;
                if ((gray[at] & 255) >= 175 && (raw[at] & 255) >= 175) blank++;
                else {
                    thickness += 1 + blank;
                    blank = 0;
                }
            }
            if (blank < 2) return false;
        }
        return thickness <= .84f * gap;
    }

    private static boolean crossing(Head bass, Head treble, float gap) {
        return treble.note.staffIndex() == 0 && treble.note.staffStep() >= 0 && treble.note.staffStep() <= 3
                && treble.note.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                && treble.note.stemDirection() <= 0 && bass.y - treble.y >= 6.6f * gap
                && bass.y - treble.y <= 11f * gap
                && treble.x - bass.x >= 2.38f * gap && treble.x - bass.x <= 3.6f * gap;
    }

    // A short ledger can swallow the top head of one dyad. Require another printed
    // third, a separate filled head in both rasters, and a third closed rising beam.
    private static Pair missingDyad(List<Head> heads, List<Pair> found, byte[] labels,
            byte[] gray, byte[] raw, int width, int height, float gap) {
        Pair result = null;
        for (var bass : heads) {
            var n = bass.note;
            if (n.staffIndex() != 1 || n.stemDirection() >= 0
                    || n.beamCount() != 1 || n.staffStep() != 9 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.articulations() != 0 || n.augmentationDots() != 0) continue;
            if (heads.stream().anyMatch(h -> h != bass && h.note.staffIndex() == 1
                    && Math.abs(h.x - bass.x) < .55f * gap && h.y > bass.y - 2.5f * gap && h.y < bass.y + 1.45f * gap)) continue;
            float spacing = 0;
            for (var p : found) {
                if (p.bass.note.staffStep() == n.staffStep()
                        && p.partner.note.staffStep() == n.staffStep() + 2
                        && p.partner.note.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                    spacing = p.bass.y - p.partner.y;
                    break;
                }
            }
            if (spacing < gap || spacing > 1.45f * gap) continue;
            int x = Math.round(bass.x), y = Math.round(bass.y - spacing);
            int r = Math.round(.30f * gap);
            if (x < r || x + r >= width || y < r || y + 2 * r >= height) continue;
            int ink = 0, separation = 0;
            for (int row = y - r; row <= y + 2 * r; row++) {
                int filled = 0;
                for (int col = x - r; col <= x + r; col++) {
                    int at = row * width + col;
                    if (labels[at] == OmrMeasurePostProcessor.NOTEHEAD
                            && (gray[at] & 255) < 160 && (raw[at] & 255) < 170) filled++;
                }
                if (row <= y + r) ink += filled;
                else if (filled <= r / 2) separation++;
            }
            if (ink < .85f * (2 * r + 1) * (2 * r + 1) || separation < 2) continue;
            var note = new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), n.staffStep() + 2,
                    n.staffIndex(), n.staffCount(), y / (float) height, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1, 0, 0, n.clefBottomDiatonic(), false,
                    0, false, n.octaveShift(), 0, 1, -1, n.kind(), n.visualSize());
            var partner = new Head(-1, bass.x, y, note);
            for (var treble : heads) {
                if (!crossing(bass, treble, gap)) continue;
                var pair = beam(bass, partner, treble, gray, raw, width, height, gap);
                if (pair == null || n.crossStaffBeam() != treble.note.crossStaffBeam()) continue;
                if (result != null) return null;
                result = pair;
            }
        }
        return result;
    }


    private static boolean sharedDownstem(Head upper, Head lower, byte[] gray, byte[] raw, int width, float gap) {
        int axis = Math.round((upper.x + lower.x) * .5f - .53f * gap);
        int radius = Math.round(.17f * gap), flank = Math.round(.26f * gap);
        if (axis - radius - flank < 0 || axis + radius + flank >= width) return false;
        return shaft(gray, raw, width, axis, Math.round(upper.y + .5f * gap),
                Math.round(lower.y - .42f * gap), radius, flank);
    }

    private static boolean distinctRepeatedPairs(List<Pair> pairs, float gap) {
        for (int i = 1; i < pairs.size(); i++) {
            var first = pairs.get(i - 1);
            var second = pairs.get(i);
            if (second.leftX - first.rightX < 1.45f * gap || second.leftX - first.rightX > 4.0f * gap
                    || Math.abs(first.treble.y - second.treble.y) > .45f * gap
                    || Math.abs(first.leftY - second.leftY) > .64f * gap
                    || Math.abs((first.rightX - first.leftX) - (second.rightX - second.leftX)) > .63f * gap)
                return false;
        }
        return true;
    }

    private static Pair beam(Head bass, Head partner, Head treble, byte[] gray, byte[] raw,
            int width, int height, float gap) {
        int left = Math.round(bass.x - .53f * gap), right = Math.round(treble.x - .53f * gap);
        int inset = Math.round(.40f * gap), radius = Math.round(.17f * gap), flank = Math.round(.26f * gap);
        int first = Math.round(bass.y + 1.7f * gap), last = Math.round(bass.y + 3.65f * gap);
        if (left - radius - flank < 0 || right + radius + flank >= width
                || first - (right - left) < 4 || last + 4 >= height || treble.y < 0) return null;
        Pair best = null;
        int bestWeight = 0;
        for (int a = first; a <= last; a++)
            for (int fall = Math.round((right - left)*.12f); fall <= Math.round((right - left)*.35f); fall++) {
                int b = a - fall;
                float slope = (b - a) / (float) (right - left);
                int from = left + inset, to = right - inset;
                if (!beamBody(gray, raw, width, from, Math.round(a + slope * inset))
                        || !beamBody(gray, raw, width, to, Math.round(b - slope * inset))) continue;
                int weight = 0;
                for (int x = from; x <= to; x++) {
                    int y = Math.round(a + slope * (x - left));
                    if (beamBody(gray, raw, width, x, y)) weight++;
                }
                if (weight <= bestWeight || weight < (to - from + 1)*.88f
                        || !shaft(gray, raw, width, left, Math.round(bass.y+.52f*gap), a-4, radius, flank)
                        || !shaft(gray, raw, width, right, Math.round(treble.y+.52f*gap), b-4, radius, flank)) continue;
                best = new Pair(bass, partner, treble, left, right, a, b);
                bestWeight = weight;
            }
        return best;
    }

    private static boolean beamBody(byte[] gray, byte[] raw, int width, int x, int y) {
        int at = y * width + x;
        return (gray[at] & 255) < 161 && (raw[at] & 255) < 155
                && (gray[at - 2 * width] & 255) < 166 && (gray[at + 2 * width] & 255) < 166
                && (raw[at - 2 * width] & 255) < 160 && (raw[at + 2 * width] & 255) < 160;
    }

    private static boolean shaft(byte[] gray, byte[] raw, int width, int x, int top, int bottom,
            int radius, int flank) {
        if (bottom <= top) return false;
        int rows = 0;
        for (int y = top; y < bottom; y++) {
            for (int dx = -radius; dx <= radius; dx++) {
                int pixel=y * width + x + dx;
                if (stroke(gray,pixel,flank) && stroke(raw,pixel,flank)) { rows++; break; }
            }
        }
        return rows >= (bottom - top) * .67f;
    }

    private static boolean stroke(byte[] plane, int pixel, int flank) {
        int core = Math.min(plane[pixel] & 255, Math.min(plane[pixel - 1] & 255, plane[pixel + 1] & 255));
        return core < 210 && Math.min(plane[pixel - flank] & 255, plane[pixel + flank] & 255) - core >= 11;
    }

    private record Head(int index, float x, float y, ScoreNoteEvent note) {}
    private record Pair(Head bass, Head partner, Head treble, int leftX, int rightX, int leftY, int rightY) {}
}
