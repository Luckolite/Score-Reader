// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Check the ink between unique matching pitches in consecutive bar-edge chords. */
final class PrintedBarlineTies {
    private PrintedBarlineTies() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        return capture(score, gray, raw, width, height, staffs, 2);
    }

    // Ensemble clefs are resolved after beam completion. Carry a printed
    // alteration only after the lane clef and the returning arc agree.
    static ScorePageInterpretation ensemble(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() < 3 || staffs.size() > 8 || staffs.get(0).count() != staffs.size()) return score;
        score = EnsembleAccidentalShapes.recheck(score, gray, width, height, staffs);
        return capture(score, gray, raw, width, height, staffs, staffs.size());
    }

    private static ScorePageInterpretation capture(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs, int count) {
        if (gray == null || raw == null || gray == raw || width < 1 || height < 1
                || gray.length != (long) width * height || raw.length != gray.length
                || staffs == null || staffs.isEmpty() || staffs.size() > 256) return score;
        var bars = score.measures();
        var notes = score.notes();
        if (bars.size() < 2 || bars.size() > 1024 || notes.size() > 4096 || score.rests().size() > 4096)
            return score;
        var lanes = new ArrayList<List<Integer>>(count * bars.size());
        for (int i = 0; i < count * bars.size(); i++) lanes.add(new ArrayList<>());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() >= 0 && n.measureIndex() < bars.size() && (count == 2 ? n.staffCount() <= 2 : n.staffCount() == count)
                    && n.staffIndex() >= 0 && n.staffIndex() < n.staffCount())
                lanes.get(count * n.measureIndex() + n.staffIndex()).add(i);
        }
        List<ScoreNoteEvent> out = null;
        for (int m = 1; m < bars.size(); m++) {
            var left = bars.get(m - 1);
            var right = bars.get(m);
            if (!WrittenThreeBeatSpans.sameRow(left, right)) continue;
            int measure = m;
            if (score.keyChanges().stream().anyMatch(k -> k.measureIndex() == measure)) continue;
            for (int lane = count * m; lane < count * (m + 1); lane++) {
                var before = lanes.get(lane - count);
                var after = lanes.get(lane);
                if (before.isEmpty() || after.isEmpty() || before.size() > 96 || after.size() > 96) continue;
                float end = 0, start = 1;
                for (int i : before) end = Math.max(end, notes.get(i).positionInMeasure());
                int openingIndex = after.get(0);
                for (int i : after) {
                    float position = notes.get(i).positionInMeasure();
                    if (position < start) {
                        start = position;
                        openingIndex = i;
                    }
                }
                if (restBetween(score, m, lane % count, end, start)) continue;
                var firstNote = notes.get(openingIndex);
                float openingGap = staffGap(firstNote, staffs, height);
                float span = (right.left() + start * (right.right() - right.left())
                        - left.left() - end * (left.right() - left.left())) * width;
                boolean longChord = openingGap >= 6 && span > 13 * openingGap
                        && span <= 26 * openingGap && longChord(notes, before, after, end, start);
                float tolerance = longChord ? .035f : .02f;
                for (int j : after) {
                    var to = notes.get(j);
                    if (to.positionInMeasure() - start > tolerance || !ordinaryHead(to)
                            || to.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || to.tiedFromPrevious()
                            || to.leadingRestBeats() != 0) continue;
                    ScoreNoteEvent from = null;
                    boolean conflict = false;
                    int sign = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
                    for (int i : before) {
                        var n = notes.get(i);
                        if (n.staffStep() != to.staffStep()
                                && (!longChord || Math.abs(n.staffStep() - to.staffStep()) != 1)) continue;
                        if (n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                            if (sign != ScoreNoteEvent.ACCIDENTAL_FROM_KEY && sign != n.writtenAccidental())
                                conflict = true;
                            sign = n.writtenAccidental();
                        }
                        if (end - n.positionInMeasure() > tolerance) continue;
                        if (from != null) conflict = true;
                        from = n;
                    }
                    if (conflict || from == null || !ordinaryHead(from) || from.articulations() != 0
                            || from.followingRestBeats() != 0
                            || from.clefBottomDiatonic() != to.clefBottomDiatonic()
                            || from.staffCount() != to.staffCount()) continue;
                    // Never infer a sign from earlier notes alone. The closing head
                    // must itself carry the resolved alteration at this pitch.
                    boolean carry = sign != ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
                    if (from.staffCount() > 2 && !carry) continue;
                    if (carry && (longChord || from.staffStep() != to.staffStep()
                            || sign != from.writtenAccidental() || Math.abs(sign) > 1)) continue;
                    if (to.articulations() != 0 && (!carry
                            || NoteOrnament.withTremolo(to.articulations(), 0) != 0)) continue;
                    for (int k : after) {
                        var n = notes.get(k);
                        if (j != k && n.positionInMeasure() - start <= tolerance && n.staffStep() == to.staffStep())
                            conflict = true;
                    }
                    if (conflict || from.stemDirection() != to.stemDirection()) continue;
                    float x1 = (left.left() + from.positionInMeasure() * (left.right() - left.left())) * width;
                    float x2 = (right.left() + to.positionInMeasure() * (right.right() - right.left())) * width;
                    float y1 = from.pageY() * height, y2 = to.pageY() * height;
                    float gap = staffGap(to, staffs, height);
                    if (!(gap >= 6 && gap <= 45 && x1 >= 0 && x2 < width - 1
                            && x2 - x1 >= 3 * gap && x2 - x1 <= (longChord ? 26 : 13) * gap
                            && Math.abs(y2 - y1) <= .55f * gap
                            && Math.min(y1, y2) >= (longChord ? 4.3f : 4) * gap && Math.max(y1, y2) < height - (longChord ? 4.3f : 4) * gap))
                        continue;
                    boolean isLong = x2 - x1 > 13 * gap;
                    if (from.staffStep() != to.staffStep()) {
                        if (!isLong || Math.abs(y1 - y2) > .27f * gap) continue;
                        if (!supportedPitch(raw, gray, width, height, x1, y1, gap, from.staffStep(), .5f)
                                || !supportedPitch(raw, gray, width, height, x2, y2, gap, from.staffStep(), .62f))
                            continue;
                    }
                    // In a small ensemble print, a one-pixel phase change can
                    // skip the crest of a thin tie carrying an explicit sign.
                    boolean fine = count > 2 && carry && gap < 16;
                    if (isLong ? !longTrace(x1, y1, x2, y2, gap, 1, raw, gray, width)
                                    && !longTrace(x1, y1, x2, y2, gap, -1, raw, gray, width)
                            : !trace(x1, y1, x2, y2, gap, 1, raw, gray, width, fine)
                                    && !trace(x1, y1, x2, y2, gap, -1, raw, gray, width, fine)) continue;
                    if (out == null) out = new ArrayList<>(notes);
                    out.set(j, to.withStaffStep(from.staffStep()).withIncomingTie(sign));
                    if (carry) carryThroughTies(out, after, to, sign);
                }
            }
        }
        if (count == 2 && staffs.size() == 2)
            out = chordMembers(score, lanes, out, staffs, gray, raw, width, height);
        return out == null ? score : score.withNotes(out, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource());
    }

    // A tie on a neighboring pitch locates the two chord columns, but each
    // head still needs its own arch. No additional tie can seed another one.
    private static List<ScoreNoteEvent> chordMembers(ScorePageInterpretation score,
            List<List<Integer>> lanes, List<ScoreNoteEvent> out,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] gray, byte[] raw, int width, int height) {
        var notes = score.notes();
        int budget = 32;
        for (var row : lanes) {
            if (row.size() < 4 || row.size() > 64
                    || row.stream().noneMatch(i -> notes.get(i).tiedFromPrevious())) continue;
            var bar = score.measures().get(notes.get(row.get(0)).measureIndex());
            float span = (bar.right() - bar.left()) * width;
            for (int id : row) {
                var end = notes.get(id);
                if (end.staffCount() != 2 || end.tiedFromPrevious() || end.beamCount() != 1
                        || end.leadingRestBeats() != 0 || end.articulations() != 0 || !simpleMember(end)) continue;
                float gap = staffGap(end, staffs, height);
                if (!(gap >= 8 && gap <= 30 && span > 4 * gap)) continue;
                ScoreNoteEvent start = null;
                for (int other : row) {
                    var n = notes.get(other);
                    if (other == id || n.staffStep() != end.staffStep()) continue;
                    float distance = (end.positionInMeasure() - n.positionInMeasure()) * span;
                    if (distance < -.5f * gap) continue;
                    if (distance < 4 * gap) { start = null; break; }
                    if (distance > 10 * gap) continue;
                    if (start != null) { start = null; break; }
                    start = n;
                }
                if (start == null || !simpleMember(start) || start.staffCount() != end.staffCount()
                        || start.clefBottomDiatonic() != end.clefBottomDiatonic() || start.followingRestBeats() != 0
                        || start.beamCount() != 0 || start.unbeamedDurationBeats() != 1
                        || Math.abs(start.pageY() - end.pageY()) * height > gap * .4f) continue;
                boolean paired = false;
                int sides = 3;
                for (int j : row) {
                    var b = notes.get(j);
                    if (b.staffStep() == end.staffStep() || !b.tiedFromPrevious() || b.staffCount() != 2
                            || Math.abs(b.positionInMeasure() - end.positionInMeasure()) * span > .4f * gap) continue;
                    if (Math.abs(b.staffStep() - end.staffStep()) <= 2)
                        sides &= b.staffStep() > end.staffStep() ? 2 : 1;
                    for (int i : row) {
                        var a = notes.get(i);
                        if (a.staffStep() == b.staffStep() && a.staffCount() == 2
                                && a.clefBottomDiatonic() == b.clefBottomDiatonic()
                                && Math.abs(a.positionInMeasure() - start.positionInMeasure()) * span <= .4f * gap)
                            paired = true;
                    }
                }
                if (!paired || sides == 0) continue;
                if (--budget < 0) return out;
                float x1 = bar.left() * width + start.positionInMeasure() * span;
                float x2 = bar.left() * width + end.positionInMeasure() * span;
                float y1 = start.pageY() * height, y2 = end.pageY() * height;
                if (x1 < 0 || x2 >= width || Math.min(y1, y2) < 2 * gap || Math.max(y1, y2) >= height - 2 * gap)
                    continue;
                if (!shortArc(gray, raw, width, x1, y1, x2, y2, gap, sides)) continue;
                if (out == null) out = new ArrayList<>(notes);
                out.set(id, end.withIncomingTie(end.writtenAccidental()));
            }
        }
        return out;
    }

    private static boolean simpleMember(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY && n.tupletDivisor() == 1
                && n.augmentationDots() == 0 && !n.crossStaffBeam() && n.boundaryTies() == 0
                && n.harmonicSemitones() == 0 && n.octaveShift() == 0
                && n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN;
    }

    // A second or an accidental may shorten either shoulder independently.
    // Require a thin curved stroke with white gaps on both sides of its apex.
    private static boolean shortArc(byte[] gray, byte[] raw, int width, float x1, float y1,
            float x2, float y2, float gap, int sides) {
        int radius = Math.max(1, Math.round(.075f * gap)), edge = Math.round(.22f * gap) * width;
        for (int a = 2; a <= 5; a++) for (int b = 2; b <= 5; b++) {
            float left = x1 + .4f * a * gap, span = x2 - .4f * b * gap - left;
            if (span < 2.75f * gap) continue;
            for (int side = -1; side <= 1; side += 2) for (int base = 0; base <= 8; base++) {
                if ((sides & (side < 0 ? 1 : 2)) == 0) continue;
                float offset = -.12f + .1f * base;
                for (int bend = 0; bend <= 5; bend++) {
                    float rise = .42f + .08f * bend;
                    int misses = 0, isolated = 0, leftClear = 0, rightClear = 0;
                    for (int i = 0; i <= 20; i++) {
                        float t = .03f + .047f * i;
                        int x = Math.round(left + t * span);
                        float y = y1 + (y2 - y1) * (x - x1) / (x2 - x1);
                        if (i < 4 || i > 16) {
                            int peak = Math.round(y + side * gap * (offset + rise)) * width + x;
                            if ((gray[peak] & 255) > 180 && (raw[peak] & 255) > 180) {
                                if (i < 4) leftClear++;
                                else rightClear++;
                            }
                            if (i == 3 && leftClear < 3) break;
                        }
                        int center = Math.round(y + side * gap * (offset + rise * 4 * t * (1 - t))) * width + x;
                        int tone = 255;
                        for (int j = -radius; j <= radius; j++) {
                            int p = center + j * width;
                            tone = Math.min(tone, Math.max(raw[p] & 255, gray[p] & 255));
                        }
                        if (tone >= 175) {
                            if (++misses > 2) break;
                        } else if ((gray[center - edge] & 255) > tone + 75
                                && (gray[center + edge] & 255) > tone + 75) isolated++;
                    }
                    if (misses <= 2 && isolated >= 16 && leftClear >= 3 && rightClear >= 3) return true;
                }
            }
        }
        return false;
    }

    // A barline tie does not set the accidental for a later reattack.
    // Only follow already recognized links on the same pitch and staff.
    private static void carryThroughTies(List<ScoreNoteEvent> notes, List<Integer> row,
            ScoreNoteEvent opening, int sign) {
        var chain = row.stream().filter(i -> notes.get(i).staffStep() == opening.staffStep()
                && notes.get(i).positionInMeasure() > opening.positionInMeasure())
                .sorted(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure())).toList();
        for (int i = 0; i < chain.size(); i++) {
            int id = chain.get(i);
            var n = notes.get(id);
            if (!n.tiedFromPrevious() || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || n.clefBottomDiatonic() != opening.clefBottomDiatonic()
                    || n.staffCount() != opening.staffCount() || n.octaveShift() != 0
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.harmonicSemitones() != 0 || n.leadingRestBeats() != 0
                    || i + 1 < chain.size() && notes.get(chain.get(i + 1)).positionInMeasure()
                            - n.positionInMeasure() <= .02f) break;
            notes.set(id, n.withWrittenAccidental(sign));
        }
    }

    private static boolean longChord(List<ScoreNoteEvent> notes, List<Integer> before,
            List<Integer> after, float end, float start) {
        var closing = before.stream().map(notes::get)
                .filter(n -> end - n.positionInMeasure() <= .035f).toList();
        var opening = after.stream().map(notes::get)
                .filter(n -> n.positionInMeasure() - start <= .035f).toList();
        return closing.size() >= 3 && closing.size() == opening.size() && closing.size() <= 6
                && closing.stream().allMatch(PrintedBarlineTies::halfChordHead)
                && opening.stream().allMatch(PrintedBarlineTies::halfChordHead)
                && opening.stream().anyMatch(n -> n.tiedFromPrevious()
                        && closing.stream().anyMatch(p -> p.staffStep() == n.staffStep()))
                && opening.stream().filter(n -> closing.stream().noneMatch(p -> p.staffStep() == n.staffStep()))
                        .count() <= 1
                && opening.stream().allMatch(n -> closing.stream().filter(p -> pairedHead(p, n)).count() == 1)
                && closing.stream().allMatch(p -> opening.stream().filter(n -> pairedHead(p, n)).count() == 1);
    }

    private static boolean pairedHead(ScoreNoteEvent a, ScoreNoteEvent b) {
        return Math.abs(a.staffStep() - b.staffStep()) <= 1
                && a.stemDirection() == b.stemDirection() && a.clefBottomDiatonic() == b.clefBottomDiatonic();
    }

    private static float staffGap(ScoreNoteEvent note, List<PlayingTechniqueDetector.Staff> staffs, int height) {
        float y = note.pageY() * height;
        for (var staff : staffs)
            if (staff.count() == note.staffCount() && staff.index() == note.staffIndex()
                    && Math.abs(y + note.staffStep() * .5f * staff.gap() - staff.bottom()) < 1.5f * staff.gap())
                return staff.gap();
        return 0;
    }

    private static boolean supportedPitch(byte[] raw, byte[] gray, int width, int height,
            float x, float y, float gap, int step, float tolerance) {
        float bottom = y + step * .5f * gap;
        var a = PrintedDirectionStaff.printedRules(raw, width, height, x, bottom, gap);
        var b = PrintedDirectionStaff.printedRules(gray, width, height, x, bottom, gap);
        return a != null && b != null && Math.abs(a[0] - b[0]) <= gap * .15f
                && Math.abs(a[1] - b[1]) <= gap * .08f
                && Math.abs(2 * (a[0] - y) / a[1] - step) <= tolerance
                && Math.abs(2 * (b[0] - y) / b[1] - step) <= tolerance;
    }

    private static boolean halfChordHead(ScoreNoteEvent n) {
        return eligible(n) && n.unbeamedDurationBeats() == 2 && n.beamCount() == 0;
    }

    private static boolean longTrace(float x1, float y1, float x2, float y2, float gap, int side,
            byte[] raw, byte[] gray, int width) {
        int radius = Math.max(1, Math.round(.105f * gap));
        int edge = Math.round(.26f * gap) * width;
        for (int h = 0; h <= 24; h++) {
            float bend = .8f + .08f * h;
            for (int b = 0; b <= 20; b++) {
                float offset = -.5f + .08f * b;
                int misses = 0, isolated = 0, clearLeft = 0, clearRight = 0;
                for (int i = 0; i < 81; i++) {
                    float t = .06f + .88f * i / 80;
                    int x = Math.round(x1 + (x2 - x1) * t);
                    float y = y1 + (y2 - y1) * t;
                    if (i < 15 || i >= 66) {
                        int peak = Math.round(y + side * gap * (offset + bend)) * width + x;
                        if ((gray[peak] & 255) > 180 && (raw[peak] & 255) > 180) {
                            if (i < 15) clearLeft++;
                            else clearRight++;
                        }
                        if (i == 14 && clearLeft < 12) break;
                    }
                    int center = Math.round(y + side * gap * (offset + bend * 4 * t * (1 - t))) * width + x;
                    int tone = 255;
                    for (int j = -radius; j <= radius; j++) {
                        int p = center + j * width;
                        tone = Math.min(tone, Math.max(raw[p] & 255, gray[p] & 255));
                    }
                    if (tone >= 175) {
                        if (++misses > 7) break;
                    } else if ((gray[center - edge] & 255) > tone + 30
                            && (gray[center + edge] & 255) > tone + 30) isolated++;
                }
                if (misses <= 7 && isolated >= 63 && clearLeft >= 12 && clearRight >= 12) return true;
            }
        }
        return false;
    }

    private static boolean restBetween(ScorePageInterpretation score, int m, int staff, float end, float start) {
        for (var rest : score.rests()) {
            if (rest.staffIndex() == staff && (rest.measureIndex() == m - 1 && rest.positionInMeasure() > end
                    || rest.measureIndex() == m && rest.positionInMeasure() < start)) return true;
        }
        return false;
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return ordinaryHead(n) && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.articulations() == 0;
    }

    private static boolean ordinaryHead(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.crossStaffBeam() && n.boundaryTies() == 0 && n.octaveShift() == 0
                && n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN
                && n.tupletDivisor() == 1 && n.stemDirection() != 0
                && n.harmonicSemitones() == 0;
    }

    // Sample both images along the same arc. The apex must return to clear paper
    // at both shoulders, so a staff rule alone cannot establish a tie.
    /**
     * The tolerance band can borrow the very same staff row along a shallow arc.
     * Only veto when one straight, isolated row explains nearly the whole trace
     * in both exposures. A darker return beside the rule remains independent ink.
     */
    private static boolean straightRule(byte[] raw, byte[] gray, int width,
            float x1, float x2, float crest, float gap, int radius) {
        int edge = Math.round(.29f * gap);
        int middle = Math.round(crest);
        for (int y = middle - radius - 1; y <= middle + radius + 1; y++) {
            if (y < edge || y >= raw.length / width - edge) continue;
            int flat = 0;
            for (int i = 0; i <= 20; i++) {
                int x = Math.round(x1 + (x2 - x1) * (.18f + .032f * i));
                int p = y * width + x;
                int tone = raw[p] & 255;
                if (tone >= 175 || (gray[p] & 255) >= 175) {
                    flat = 0;
                    break;
                }
                if ((raw[p - edge * width] & 255) <= tone + 24
                        || (raw[p + edge * width] & 255) <= tone + 24) continue;
                int darkest = tone;
                for (int j = 1; j < edge; j++)
                    darkest = Math.min(darkest, Math.min(raw[p - j * width] & 255, raw[p + j * width] & 255));
                if (tone - darkest <= 20) flat++;
            }
            if (flat >= 16) return true;
        }
        return false;
    }

    private static boolean trace(float x1, float y1, float x2, float y2, float gap, int side,
            byte[] raw, byte[] gray, int width, boolean fine) {
        int radius = Math.max(1, Math.round(.097f * gap));
        int edge = Math.round(.27f * gap) * width;
        for (int height = 0; height <= 18; height += fine ? 1 : 2) {
            float bend = .92f + .06f * height;
            for (int base = 0; base <= 20; base += fine ? 1 : 2) {
                float offset = -.25f + .06f * base;
                if (offset + bend < .8f) continue;
                int misses = 0, isolated = 0, clearLeft = 0, clearRight = 0;
                for (int i = 0; i < 31; i++) {
                    float t = .1f + .8f * i / 30;
                    int x = Math.round(x1 + (x2 - x1) * t);
                    float y = y1 + (y2 - y1) * t;
                    if (i < 6 || i >= 25) {
                        int peak = Math.round(y + side * gap * (offset + bend)) * width + x;
                        if ((gray[peak] & 255) > 180 && (raw[peak] & 255) > 180) {
                            if (i < 6) clearLeft++;
                            else clearRight++;
                        }
                        if (i == 5 && clearLeft < 4) break;
                    }
                    int center = Math.round(y + side * gap * (offset + bend * 4 * t * (1 - t))) * width + x;
                    int tone = 255;
                    for (int j = -radius; j <= radius; j++) {
                        int p = center + j * width;
                        tone = Math.min(tone, Math.max(raw[p] & 255, gray[p] & 255));
                    }
                    if (tone >= 175) {
                        if (++misses > 2) break;
                    } else if ((gray[center - edge] & 255) > tone + 40
                            && (gray[center + edge] & 255) > tone + 40) isolated++;
                }
                if (misses <= 2 && isolated >= 21 && clearLeft >= 4 && clearRight >= 4
                        && !straightRule(raw, gray, width, x1, x2,
                                (y1 + y2) * .5f + side * gap * (offset + bend), gap, radius)) return true;
            }
        }
        return false;
    }
}
