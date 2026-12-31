// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Cross-checks isolated rhythm outliers against printed glyphs in single-line music. */
final class PrintedSingleLineRhythm {
    private final byte[] gray;
    private final byte[] source;
    private final int width;
    private final int height;
    private final float left;
    private final float span;
    private final float gap;
    private final float bottom;

    private PrintedSingleLineRhythm(MeasureRegion bar, byte[] gray, byte[] source, int width, int height) {
        this.gray = gray;
        this.source = source;
        this.width = width;
        this.height = height;
        left = bar.left() * width;
        span = (bar.right() - bar.left()) * width;
        gap = (bar.bottom() - bar.top()) * height / 8.2f;
        bottom = bar.bottom() * height - 2.1f * gap;
    }

    private float x(ScoreNoteEvent note) {
        return left + span * note.positionInMeasure();
    }

    private float y(ScoreNoteEvent note) {
        return note.pageY() * height;
    }

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] source,
            int width, int height) {
        var notes = score.notes();
        int count = score.measures().size();
        if (count == 0 || notes.isEmpty() || gray == null || source == null
                || gray.length != (long) width * height || gray.length != source.length) return score;
        var beats = new double[count];
        var silence = new double[count];
        var blocked = new boolean[count];
        for (var r : score.rests()) {
            int bar = r.measureIndex();
            if (bar < 0 || bar >= count) continue;
            if (r.isFullMeasure() || r.staffCount() != 1) blocked[bar] = true;
            silence[bar] += r.durationBeats();
            beats[bar] += r.durationBeats();
        }
        int previous = -1;
        for (var n : notes) {
            int bar = n.measureIndex();
            if (bar < previous || bar >= count || bar < 0) return score;
            previous = bar;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffCount() != 1
                    || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.harmonicSemitones() != 0 || n.openStringTouch() != null)
                blocked[bar] = true;
            if ((n.articulations() & NoteOrnament.GRACE) == 0)
                beats[bar] += (n.beamCount() == 0 ? n.unbeamedDurationBeats() : Math.scalb(1., -n.beamCount()))
                        * (2 - Math.scalb(1., -n.augmentationDots()));
        }
        // A continuation page may have no local time signature. Only a majority of
        // complete, simple bars can supply a comparison span in that case.
        int[] tally = new int[5];
        for (int i = 0; i < count; i++) {
            int value = (int) beats[i];
            if (!blocked[i] && value >= 2 && value <= 4 && value == beats[i]) tally[value]++;
        }
        int common = 0;
        for (int n = 2; n <= 4; n++) if (tally[n] >= 5 && tally[n] * 2 > count) common = n;

        // Traverse backwards so insertions and removals leave earlier source indices intact.
        var edits = new ArrayList<ScoreNoteEvent>(notes);
        var owners = new ArrayList<Integer>(notes.size());
        for (int i = 0; i < notes.size(); i++) owners.add(i);
        boolean changed = false;
        var rests = new ArrayList<>(score.rests());
        for (int end = notes.size(); end > 0; ) {
            int bar = notes.get(end - 1).measureIndex();
            int start = end - 1;
            while (start > 0 && notes.get(start - 1).measureIndex() == bar) start--;
            double expected = common;
            for (var meter : score.meterChanges()) {
                if (meter.measureIndex() > bar) break;
                expected = meter.quarterBeats();
            }
            if (!blocked[bar] && expected != beats[bar] && end - start <= 12) {
                var image = new PrintedSingleLineRhythm(score.measures().get(bar), gray, source, width, height);
                if (image.gap >= 8 && image.gap <= 30 && image.span >= 4 * image.gap) {
                    if (end - start > 1) {
                        changed |= image.repair(edits.subList(start, end), owners.subList(start, end),
                                expected, beats[bar], silence[bar], rests);
                    } else if (start > 0 && expected == 3 && beats[bar] == 2 && silence[bar] == 0
                            && image.dottedContinuation(notes.get(start - 1), notes.get(start))) {
                        var held = notes.get(start);
                        edits.set(start, held.withBeamDotsAndStem(0, 1, held.stemDirection(), 2));
                        changed = true;
                    }
                }
            }
            end = start;
        }
        if (!changed) return score;
        var result = score.withNotes(edits, owners);
        if (rests.size() == score.rests().size()) return result;
        rests.sort(java.util.Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return result.withRests(rests);
    }

    private boolean dottedContinuation(ScoreNoteEvent previous, ScoreNoteEvent held) {
        return held.tiedFromPrevious() && previous.measureIndex() + 1 == held.measureIndex()
                && previous.staffStep() == held.staffStep() && previous.staffCount() == 1
                && previous.augmentationDots() == 1 && previous.unbeamedDurationBeats() == 2
                && held.unbeamedDurationBeats() == 2 && held.augmentationDots() == 0
                && held.positionInMeasure() < .4f && dot(x(held), y(held));
    }

    private static boolean quarter(ScoreNoteEvent n) {
        return n.beamCount() == 0 && n.unbeamedDurationBeats() == 1 && n.augmentationDots() == 0;
    }

    // A sloping common shaft can leave the two head centers outside the
    // ordinary attack window. Keep a separately stemmed voice independent.
    private boolean sharedShaft(ScoreNoteEvent a, ScoreNoteEvent b, int dir) {
        if (a.stemDirection() == -dir || b.stemDirection() == -dir
                || a.stemDirection() == 0 && b.stemDirection() == 0
                || Math.abs(x(a) - x(b)) > gap * .45f
                || Math.abs(y(a) - y(b)) < gap * .8f || Math.abs(y(a) - y(b)) > gap * 4.5f
                || (y(a) - y(b)) * (a.staffStep() - b.staffStep()) >= 0) return false;
        var near = dir * (y(a) - y(b)) < 0 ? a : b;
        var far = near == a ? b : a;
        float slope = (x(far) - x(near)) / (y(far) - y(near));
        if (Math.abs(slope) > .21f) return false;
        int length = Math.round(Math.abs(y(a) - y(b)) + 1.35f * gap);
        for (int offset = Math.round(gap * .4f); offset <= gap * .81f; offset++) {
            int hits = 0, blanks = 0;
            for (int i = 0; i <= length; i++) {
                float at = y(far) - dir * i;
                float sx = x(far) + dir * offset + slope * (at - y(far));
                if (dark(sx, at) || dark(sx + 1, at) || dark(sx - 1, at)) {
                    hits++;
                    blanks = 0;
                } else if (++blanks > gap * .3f) break;
            }
            if (hits >= length * .89f) return true;
        }
        return false;
    }

    private boolean dottedDyads(List<ScoreNoteEvent> row) {
        var a = row.get(0);
        var b = row.get(1);
        var c = row.get(2);
        var d = row.get(3);
        if (a.beamCount() != 0 || b.beamCount() != 0 || a.unbeamedDurationBeats() != 1
                || b.unbeamedDurationBeats() != 1 || a.augmentationDots() + b.augmentationDots() != 1
                || c.beamCount() != 1 || d.beamCount() != 1
                || c.augmentationDots() != 0 || d.augmentationDots() != 0
                || x(c) - x(b) < 2.5f * gap || x(c) - x(b) > 9 * gap) return false;
        for (var n : row)
            if (n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.followingRestBeats() != 0
                    || n.leadingRestBeats() != 0 || (n.articulations() & NoteOrnament.GRACE) != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) > 0) return false;
        int dir = a.stemDirection() != 0 ? a.stemDirection() : b.stemDirection();
        var dotted = a.augmentationDots() == 1 ? a : b;
        if (dir == 0 || !sharedShaft(a, b, dir) || !sharedShaft(c, d, dir)
                || !dot(x(dotted), y(dotted))) return false;
        for (int i = 0; i < 4; i++) {
            var n = row.get(i);
            float pos = i < 2 ? (a.positionInMeasure() + b.positionInMeasure()) / 2
                    : (c.positionInMeasure() + d.positionInMeasure()) / 2;
            row.set(i, n.withPositionInMeasure(pos).withBeamDotsAndStem(n.beamCount(), i < 2 ? 1 : 0, dir));
        }
        return true;
    }

    // A full-size chord on a flagged stem can lose its lower head to the flag,
    // or be mistaken for a grace note. Require both head interiors and a
    // separate pair of sixteenths before counting this as one full beat.
    private boolean flaggedThird(List<ScoreNoteEvent> row, List<Integer> owners) {
        int count = row.size() - 3;
        if (count < 1 || count > 2 || !quarter(row.get(count + 2))) return false;
        var a = row.get(count);
        var b = row.get(count + 1);
        if (a.beamCount() != 2 && b.beamCount() != 2 || a.beamCount() < 1 || b.beamCount() < 1
                || x(b) - x(a) < 1.4f * gap || x(b) - x(a) > 4f * gap
                || Math.abs(y(a) - y(b)) > .5f * gap || x(row.get(count + 2)) - x(b) < 1.35f * gap)
            return false;
        for (int i = 0; i < row.size(); i++) {
            var n = row.get(i);
            if (n.augmentationDots() != 0 || i < count + 2 && n.stemDirection() != -1
                    || i >= count && (n.articulations() & NoteOrnament.GRACE) != 0) return false;
        }
        var top = row.get(0);
        var low = count == 1 ? null : row.get(1);
        if (low != null && top.staffStep() < low.staffStep()) {
            top = low;
            low = row.get(0);
        }
        if ((top.staffStep() & 1) == 0 || x(a) - x(top) < 2f * gap
                || top.beamCount() != 1 && (top.articulations() & NoteOrnament.GRACE) == 0
                || low != null && (top.staffStep() - low.staffStep() != 2
                || Math.abs(x(low) - x(top)) > .33f * gap || Math.abs(y(low) - y(top) - gap) > .25f * gap))
            return false;
        if (low != null && low.beamCount() == 1 && top.beamCount() == 1
                && ((low.articulations() | top.articulations()) & NoteOrnament.GRACE) == 0
                && a.beamCount() == 2 && b.beamCount() == 2) return false;
        float cx = x(top), cy = y(top);
        if (!fullCore(cx, cy) || !fullCore(low == null ? cx : x(low), cy + gap)
                || !downFlag(cx, cy) || !lowerRails(a, b)) return false;
        if (low == null) {
            row.add(1, attack(top, cx, top.staffStep() - 2, 1, 0, -1, 0));
            owners.add(1, -1);
        }
        for (int i = 0; i < 4; i++) {
            var n = row.get(i);
            var next = n.withBeamAndStem(i < 2 ? 1 : 2, -1, 0);
            if (i < 2) next = next.withPositionInMeasure(top.positionInMeasure())
                    .withArticulations(n.articulations() & ~(NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH));
            row.set(i, next);
        }
        return true;
    }

    private boolean fullCore(float x, float y) {
        int hits = 0;
        for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++)
            if (dark(x + i * .15f * gap, y + j * .12f * gap)) hits++;
        return hits >= 17;
    }

    private boolean downFlag(float x, float y) {
        for (int dx = 4; dx <= 9; dx++) {
            float stem = x - dx * .1f * gap;
            int hits = 0, holes = 0;
            for (int i = 0; i <= 24; i++)
                if (dark(stem, y + i * .125f * gap)) hits++;
            if (hits < 21) continue;
            for (int i = 0; i < 6; i++) {
                float yy = y + (1.8f + .08f * i) * gap;
                if (dark(stem + .42f * gap, yy)) continue;
                for (int j = 7; j <= 12; j++) if (dark(stem + .1f * j * gap, yy)) {
                    holes++;
                    break;
                }
            }
            if (holes >= 4) return true;
        }
        return false;
    }

    private boolean lowerRails(ScoreNoteEvent a, ScoreNoteEvent b) {
        for (int start = 23; start <= 35; start++) for (int offset = 7; offset <= 10; offset++) {
            int hits = 0, holes = 0;
            for (int i = 0; i < 9; i++) {
                float f = i / 8f;
                float xx = x(a) - .3f * gap + f * (x(b) - x(a) - .6f * gap);
                float yy = y(a) + f * (y(b) - y(a)) + start * .1f * gap;
                float end = yy + offset * .1f * gap;
                if (dark(xx, yy - .1f * gap) && dark(xx, yy + .1f * gap)
                        && dark(xx, end - .1f * gap) && dark(xx, end + .1f * gap)) hits++;
                if (!dark(xx, (yy + end) * .5f)) holes++;
            }
            if (hits >= 7 && holes >= 4) return true;
        }
        return false;
    }

    private boolean repair(List<ScoreNoteEvent> row, List<Integer> owners,
            double expected, double actual, double silence, List<ScoreRestEvent> rests) {
        var first = row.get(0);
        var last = row.get(row.size() - 1);
        if (silence == 0 && (expected == 0 || expected == 2) && row.size() == 4 && dottedDyads(row)) return true;
        if (silence == 0 && (expected == 0 || expected == 2) && row.size() == 8) {
            boolean repaired = false;
            for (int start = 0; start <= 4; start += 4) {
                if (!doubleQuartet(row.subList(start, start + 4))) continue;
                for (int i = start; i < start + 4; i++) {
                    var note = row.get(i);
                    if (note.beamCount() != 2) row.set(i, note.withBeamAndStem(2, note.stemDirection(), 0));
                }
                repaired = true;
            }
            if (repaired) return true;
        }
        if (silence == 0 && (expected == 0 || expected == 2) && flaggedThird(row, owners)) return true;
        if (silence == 0 && expected == 4 && row.size() == 2 && first.beamCount() == 0
                && first.unbeamedDurationBeats() == 4 && first.augmentationDots() == 0
                && last.positionInMeasure() == 1 && last.stemDirection() == 0
                && last.beamCount() > 0 && last.articulations() == 0 && !last.tiedFromPrevious()
                && beyondClosingRule(last)) {
            row.remove(1);
            owners.remove(1);
            return true;
        }
        if (silence == 0 && expected == 3 && actual == 2.75 && row.size() == 3
                && first.unbeamedDurationBeats() == 1 && first.augmentationDots() == 1
                && quarter(last)) {
            var shortNote = row.get(1);
            if (shortNote.beamCount() == 2 && shortNote.stemDirection() == 1
                    && x(last) - x(shortNote) > 2.1f * gap && singleTail(shortNote)) {
                row.set(1, shortNote.withBeamAndStem(1, 1, 0));
                return true;
            }
        }
        if (expected == 3 && silence == 0) {
            if (row.size() == 2 && quarter(last) && first.positionInMeasure() < .36f
                    && last.positionInMeasure() > .63f && (quarter(first) || first.beamCount() == 1)
                    && (hollow(first) || lightCore(x(first), y(first)))) {
                row.set(0, first.withBeamDotsAndStem(0, 0, first.stemDirection(), 2));
                return true;
            }
        }
        if (expected == 3 && silence == 0 && row.size() == 2 && first.positionInMeasure() > .42f
                && first.beamCount() == 1 && last.positionInMeasure() > .68f
                && (quarter(last) || last.beamCount() == 1)) {
            var missing = opening(first, quarter(last));
            if (missing != null) {
                row.add(0, missing);
                owners.add(0, -1);
                return true;
            }
        }
        if (expected == 3 && silence == 0 && row.size() == 3 && quarter(first)
                && row.get(1).beamCount() == 1 && quarter(last) && first.positionInMeasure() < .25f
                && row.get(1).positionInMeasure() > .45f && dot(x(first), y(first))) {
            row.set(0, first.withBeamDotsAndStem(0, 1, first.stemDirection(), 1));
            return true;
        }
        if (silence == 0 && expected == 4 && actual == 4.5) {
            var next = row.get(1);
            if (quarter(next) && first.augmentationDots() == 1 && first.unbeamedDurationBeats() == 1
                    && next.stemDirection() == 1 && row.size() > 2 && next.staffStep() == row.get(2).staffStep()
                    && row.get(2).beamCount() == 1 && eighthFlag(next)) {
                row.set(1, next.withBeamAndStem(1, 1, 0));
                return true;
            }
        }
        if (actual == expected + .5 && expected >= 3) {
            var penultimate = row.get(row.size() - 2);
            if (quarter(penultimate) && terminalPair(penultimate, last)) {
                row.set(row.size() - 2, penultimate.withBeamAndStem(1, 1, 0));
                return true;
            }
        }
        if (actual == expected + 4 && expected >= 3 && quarter(last)) {
            var before = row.get(row.size() - 2);
            if (before.unbeamedDurationBeats() == 4 && before.stemDirection() == 0
                    && before.staffStep() == last.staffStep() && last.stemDirection() != 0
                    && Math.abs(x(last) - x(before)) < 1.35f * gap && shade(x(before), y(before)) > 195
                    && Float.isFinite(shaft(x(last), y(last), last.stemDirection()))) {
                remove(row, owners, row.size() - 2);
                return true;
            }
        }
        if (expected == 3 && silence == 0 && actual == 2.5 && row.size() == 3
                && quarter(last) && uniform(row, .09f)) {
            int i = quarter(first) ? 1 : 0;
            var shorter = row.get(i);
            if (shorter.beamCount() == 1 && shorter.stemDirection() == 1 && quarter(row.get(1 - i))
                    && Float.isFinite(shaft(x(shorter), y(shorter), 1)) && !eighthFlag(shorter)) {
                row.set(i, shorter.withBeamAndStem(0, 1, 1));
                return true;
            }
        }
        if (expected == 3 && silence == 0 && row.size() == 4 && first.augmentationDots() == 1) {
            var alias = row.get(1);
            var flagged = row.get(2);
            if (alias.unbeamedDurationBeats() == 2 && flagged.beamCount() == 1
                    && last.beamCount() == 1 && last.stemDirection() == -1
                    && Math.abs(x(flagged) - x(alias)) < .4f * gap
                    && y(alias) - y(flagged) >= 1.15f * gap && shade(x(alias), y(alias)) > 195
                    && Float.isFinite(shaft(x(last), y(last), -1))) {
                remove(row, owners, 1);
                row.set(2, last.withBeamAndStem(0, -1, 1));
                return true;
            }
        }
        if (expected == 3 && silence == .5 && actual >= 4.5 && row.size() >= 7) {
            var eighths = row.stream().filter(n -> n.beamCount() == 1 && n.staffStep() >= 0
                    && n.staffStep() <= 8 && (n.articulations() & NoteOrnament.GRACE) == 0).toList();
            if (eighths.size() == 5 && uniform(eighths, .16f)
                    && eighths.stream().allMatch(n -> dark(x(n), y(n)))
                    && row.stream().filter(n -> !eighths.contains(n)).allMatch(n -> {
                        if (n.staffStep() > -4 && n.staffStep() < 11) return false;
                        float ledger = y(n);
                        if ((n.staffStep() & 1) != 0) ledger += Math.signum(n.staffStep()) * gap * .5f;
                        int ink = 0;
                        for (int i = -9; i <= 9; i++) if (dark(x(n) + i * .1f * gap, ledger)) ink++;
                        return ink < 18 || n.stemDirection() == 0;
                    })) {
                for (int i = row.size() - 1; i >= 0; i--)
                    if (!eighths.contains(row.get(i))) remove(row, owners, i);
                return true;
            }
        }
        if (silence == 0 && sixteenths(row, owners, expected)) return true;
        if (silence == 0 && (expected == 3 || expected == 4) && actual > expected + 1
                && fadedEighths(row, owners, (int) expected)) return true;
        return silence == 0 && (expected == 0 || expected == 1.5) && descendingRun(row, owners, rests);
    }

    private int shade(float x, float y) {
        int col = Math.round(x), row = Math.round(y);
        if (row < 0 || row >= height || col < 0 || col >= width) return 255;
        return source[row * width + col] & 255;
    }

    private boolean dark(float x, float y) {
        int col = Math.round(x), row = Math.round(y);
        if (row < 0 || row >= height || col < 0 || col >= width) return false;
        int i = row * width + col;
        return (gray[i] & 255) < 155 && (source[i] & 255) < 175;
    }

    // Look for one continuous stem, ignoring the gaps occupied by the head itself.
    private float shaft(float x, float y, int direction) {
        int best = 0;
        float at = Float.NaN;
        for (int dx = Math.round(.32f * gap); dx <= .82f * gap; dx++) {
            int hits = 0;
            for (int i = 0; i < 24; i++)
                if (shade(x + direction * dx, y - direction * (.38f + i * .095f) * gap) < 192) hits++;
            if (hits > best) {
                best = hits;
                at = x + direction * dx;
            }
        }
        return best >= 18 ? at : Float.NaN;
    }

    // On illustrated pages a clipped mark outside the staff can land at position 1.
    private boolean beyondClosingRule(ScoreNoteEvent n) {
        float end = x(n);
        for (int dx = Math.round(gap); dx <= 2.5f * gap; dx++) {
            int hits = 0;
            for (int i = 0; i <= 40; i++)
                if (shade(end - dx, bottom - i * gap / 10) < 110) hits++;
            if (hits < 38) continue;
            for (int i = 1; i < 4; i++)
                for (int j = 1; j <= 6; j++)
                    if (shade(end - dx + j * gap / 8, bottom - (i - .5f) * gap) < 130)
                        return false;
            return shade(end, y(n)) > 100;
        }
        return false;
    }

    // A single flag curves away from the shaft. A second flag fills the inner gap.
    private boolean singleTail(ScoreNoteEvent n) {
        float stem = shaft(x(n), y(n), 1);
        if (!Float.isFinite(stem)) return false;
        int tip = 0, clear = 0, run = 0;
        for (int i = 10; i <= 22; i++) {
            float row = y(n) - gap * i / 10;
            if (!dark(stem + .55f * gap, row)) {
                clear++;
                run = 0;
            } else if (++run >= 6) return false;
            for (int j = 6; j <= 12; j++) {
                if (dark(stem + gap * j / 10, row)) {
                    tip++;
                    break;
                }
            }
        }
        return clear >= 6 && tip >= 10 && dark(stem + .5f * gap, y(n) - 2.5f * gap);
    }

    // Fit a shared pair of rails to the four stems. A staff rule can hide the
    // seam in one span, but cannot provide two thick rails through every span.
    private boolean doubleQuartet(List<ScoreNoteEvent> row) {
        int direction = row.get(0).stemDirection();
        if (Math.abs(direction) != 1) return false;
        int known = 0;
        for (var n : row) {
            if (n.stemDirection() != direction || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.unbeamedDurationBeats() > 1
                    || n.augmentationDots() != 0 || n.beamCount() > 3
                    || (n.articulations() & NoteOrnament.GRACE) != 0) return false;
            if (n.beamCount() == 2) known++;
        }
        if (known < 2 || known == 4) return false;
        float[] stems = new float[4], heads = new float[4];
        for (int i = 0; i < 4; i++) {
            var note = row.get(i);
            heads[i] = y(note);
            stems[i] = shaft(x(note), heads[i], direction);
            if (!Float.isFinite(stems[i]) || i > 0 && (stems[i] - stems[i-1] < 1.5f*gap
                    || stems[i] - stems[i-1] > 4*gap)) return false;
        }
        float run = stems[3] - stems[0];
        for (int a = 19; a <= 53; a++) {
            float first = heads[0] - direction * .1f * a * gap;
            for (int b = 19; b <= 53; b++) {
                float last = heads[3] - direction * .1f * b * gap;
                float slope = (last - first) / run;
                if (Math.abs(slope) > .36f) continue;
                if (bothRails(stems, heads, direction, first, slope)) return true;
            }
        }
        return false;
    }

    private boolean bothRails(float[] stems, float[] heads, int direction, float first, float slope) {
        int open = 0, separate = 0;
        for (int i = 0; i < 3; i++) {
            float reach = direction * (heads[i] - first - slope * (stems[i] - stems[0])) / gap;
            if (reach < 1.8f || reach > 5.7f) return false;
            int missing = 0, extra = 0, seam = 0;
            for (int j = 2; j <= 8; j++) {
                float x = stems[i] + (stems[i+1] - stems[i]) * j * .1f;
                float center = first + (x - stems[0]) * slope;
                if (!rail(x, center - gap * .38f) || !rail(x, center + gap * .38f)) {
                    if (++missing > 1) return false;
                    continue;
                }
                if (rail(x, center - 1.14f*gap) || rail(x, center + 1.14f*gap)) extra++;
                int mid = Math.round(center)*width + Math.round(x);
                int upper = Math.round(center - gap * .38f)*width + Math.round(x);
                int lower = Math.round(center + gap * .38f)*width + Math.round(x);
                if (contrast(gray, mid, upper, lower) >= 38
                        && contrast(source, mid, upper, lower) >= 20) seam++;
            }
            if (extra >= 5) return false;
            if (seam >= 1) separate++;
            open += seam;
        }
        if (open < 5 || separate < 2) return false;
        // Longer stems must actually meet the fitted pair, even when the
        // semantic stem mask broke off at an intervening staff line.
        for (int i = 0; i < stems.length; i++) {
            float end = first + slope * (stems[i] - stems[0]);
            int missing = 0;
            for (int j = 2; j <= 18; j++) {
                float y = heads[i] + (end - heads[i]) * j / 20;
                boolean joined = false;
                for (int dx = -Math.round(.23f * gap); dx <= .23f * gap; dx++)
                    if (dark(stems[i] + dx, y)) {
                        joined = true;
                        break;
                    }
                if (!joined && ++missing > 2) return false;
            }
        }
        return true;
    }

    private int contrast(byte[] ink, int middle, int upper, int lower) {
        int d = (lower - upper) / width >= 7 ? width : 0;
        int peak = Math.max(ink[middle] & 255, Math.max(ink[middle+d] & 255, ink[middle-d] & 255));
        return peak - Math.max(ink[upper] & 255, ink[lower] & 255);
    }

    private boolean rail(float x, float y) {
        return dark(x, y - .13f*gap) && dark(x, y + .13f*gap);
    }

    private boolean eighthFlag(ScoreNoteEvent n) {
        float stem = shaft(x(n), y(n), 1);
        if (!Float.isFinite(stem)) return false;
        int rows = 0;
        for (int j = 0; j < 18; j++) {
            float y = y(n) - (1.43f + .1f * j) * gap;
            for (int i = 3; i <= 11; i++) {
                if (dark(stem + i * .1f * gap, y)) {
                    rows++;
                    break;
                }
            }
        }
        return rows >= 14;
    }

    private boolean terminalPair(ScoreNoteEvent a, ScoreNoteEvent b) {
        if (a.stemDirection() != 1 || b.stemDirection() != 1 || b.beamCount() != 1) return false;
        float sx = shaft(x(a), y(a), 1), ex = shaft(x(b), y(b), 1);
        if (!(ex - sx >= 1.2f * gap && ex - sx < 4.5f * gap)) return false;
        // A continuous thick stroke reaching both stem columns distinguishes the beam from a slur.
        float top = Math.min(y(a), y(b));
        for (int d = Math.round(2.35f * gap); d < 4.5f * gap; d++) {
            for (int slope = -3; slope <= 3; slope++) {
                int hits = 0;
                for (int i = 0; i <= 20; i++) {
                    float px = sx + (ex - sx) * i / 20;
                    float py = top - d + (ex - sx) * slope * i / 200;
                    if (dark(px, py) && dark(px, py + .25f * gap)) hits++;
                }
                if (hits >= 19) return true;
            }
        }
        return false;
    }

    private static void remove(List<ScoreNoteEvent> row, List<Integer> owners, int index) {
        row.remove(index);
        owners.remove(index);
    }

    private boolean uniform(List<ScoreNoteEvent> row, float tolerance) {
        float start = x(row.get(0));
        float spacing = (x(row.get(row.size() - 1)) - start) / (row.size() - 1);
        if (spacing < gap || start - left > spacing * 1.75f
                || left + span - x(row.get(row.size() - 1)) > spacing * 1.9f) return false;
        for (int i = 1; i < row.size(); i++)
            if (Math.abs(x(row.get(i)) - (start + spacing * i)) > spacing * tolerance) return false;
        return true;
    }

    private boolean dot(float x, float y) {
        for (int dx = Math.round(.91f * gap); dx <= 1.65f * gap; dx++) {
            for (int dy = Math.round(-.7f * gap); dy <= .2f * gap; dy++) {
                float a = x + dx, b = y + dy;
                if (dark(a, b) && dark(a, b + 1) && dark(a + 1, b)
                        && !dark(a - .27f * gap, b) && !dark(a + .27f * gap, b)
                        && !dark(a, b - .28f * gap) && !dark(a, b + .28f * gap)) return true;
            }
        }
        return false;
    }

    private boolean lightCore(float x, float y) {
        int score = 0;
        for (int i = -3; i <= 3; i++) {
            float px = x + .1f * gap * i;
            float py = y - .052f * gap * i;
            int core = Math.max(shade(px, py), Math.max(shade(px, py - gap * .12f), shade(px, py + gap * .12f)));
            int upper = Math.min(shade(px, py - .32f * gap), shade(px, py - .4f * gap));
            int lower = Math.min(shade(px, py + .32f * gap), shade(px, py + .4f * gap));
            if (core > 100 && core - Math.max(upper, lower) > 27) score++;
        }
        return score >= 2;
    }

    private ScoreNoteEvent attack(ScoreNoteEvent reference, float x, int step, int beams, int dots,
            int direction, float beats) {
        return new ScoreNoteEvent(reference.measureIndex(), (x - left) / span, step, 0, 1,
                (bottom - .5f * gap * step) / height, false, dots, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                beats, 1, 0, 0, reference.clefBottomDiatonic(), false, 0, false,
                reference.octaveShift(), 0, 1, direction);
    }

    private ScoreNoteEvent opening(ScoreNoteEvent reference, boolean dotted) {
        int best = 0;
        ScoreNoteEvent result = null;
        for (int step = 4; step <= 16; step++) {
            float y = bottom - .5f * gap * step;
            for (int col = Math.round(left + .8f * gap); col < left + .3f * span; col++) {
                float stem = shaft(col, y, -1);
                if (!Float.isFinite(stem) || Math.abs(stem + .58f * gap - col) > .16f * gap) continue;
                var note = attack(reference, col, step, 0, dotted ? 1 : 0, -1, dotted ? 1 : 2);
                if (dotted ? !dot(col, y) : !(hollow(note) || lightCore(col, y))) continue;
                int hits = 0;
                for (int i = -4; i <= 4; i++) {
                    float x = col + i * .1f * gap;
                    if (shade(x, y - .28f * gap) < 175) hits++;
                    if (shade(x, y + .28f * gap) < 175) hits++;
                }
                if (hits >= 7 && hits > best) {
                    result = note;
                    best = hits;
                }
            }
        }
        return result;
    }

    // A second rail may be segmented as a stemless notehead. Test its long, thick stroke
    // across neighboring columns, including the exposed side of a sloped beam.
    private boolean railAt(ScoreNoteEvent n, int direction) {
        float centerX = x(n), centerY = y(n);
        for (int dy = -6; dy <= 6; dy += 2) {
            for (int slope = -4; slope <= 4; slope++) {
                int hits = 0;
                for (int i = 0; i < 24; i++) {
                    float dx = direction * gap * i * .1f;
                    float py = centerY + dy * .1f * gap + slope * .1f * dx;
                    if (dark(centerX + dx, py) && dark(centerX + dx, py + gap * .25f)) hits++;
                }
                if (hits >= 21) return true;
            }
        }
        return false;
    }

    private boolean sixteenths(List<ScoreNoteEvent> row, List<Integer> owners, double expected) {
        if (expected != 1.5 && expected != 2) return false;
        int slots = (int) (4 * expected);
        boolean closingQuarter = expected == 2 && quarter(row.get(row.size() - 1))
                && row.get(row.size() - 1).stemDirection() != 0 && row.size() < slots;
        if (closingQuarter) slots -= 4;
        int end = row.size() - (closingQuarter ? 1 : 0);
        if (end <= slots || end > slots + 2) return false;
        var group = row.subList(0, end);
        var strong = group.stream().filter(n -> n.beamCount() == 2 && n.augmentationDots() == 0).toList();
        if (strong.size() < slots - 1 || strong.size() > slots) return false;
        var kept = new ArrayList<Integer>();
        int direction = 0;
        for (var note : strong) direction += note.stemDirection();
        int stem = direction > 0 ? 1 : -1;
        boolean rail = false;
        for (int i = 0; i < end; i++) {
            var n = row.get(i);
            if (n.beamCount() == 2) {
                kept.add(i);
                continue;
            }
            if (n.beamCount() != 0 || n.augmentationDots() != 0) return false;
            boolean onRail = railAt(n, -1) || railAt(n, 1);
            boolean adjacent = group.stream().anyMatch(other -> Math.abs(x(other) - x(n)) <= 1.25f * gap
                    && stem * (y(other) - y(n)) >= 1.85f * gap);
            if (onRail && adjacent) rail = true;
            else if (quarter(n)) kept.add(i);
            else if (!adjacent || n.stemDirection() != 0) return false;
        }
        if (!rail || kept.size() != slots) return false;
        var groupNotes = kept.stream().map(row::get).toList();
        if (!closingQuarter && !uniform(groupNotes, .26f)) return false;
        if (closingQuarter && !uniform(rowWithQuarter(groupNotes, row.get(row.size() - 1)), .27f)) return false;
        for (int i = end - 1; i >= 0; i--) {
            if (!kept.contains(i)) remove(row, owners, i);
            else if (quarter(row.get(i))) row.set(i, row.get(i).withBeamAndStem(2, stem, 0));
        }
        return true;
    }

    private static List<ScoreNoteEvent> rowWithQuarter(List<ScoreNoteEvent> group, ScoreNoteEvent quarter) {
        var result = new ArrayList<>(group);
        result.add(quarter);
        return result;
    }

    /** A regular run can lose a head where a faded stem still reaches the shared bottom beam. */
    private boolean fadedEighths(List<ScoreNoteEvent> row, List<Integer> owners, int beats) {
        var attacks = row.stream().filter(n -> (n.articulations() & NoteOrnament.GRACE) == 0).toList();
        int missing = beats * 2 - attacks.size();
        if (missing < 1 || missing > 2 || attacks.size() < 5) return false;
        for (int i = 0; i < 3; i++) if (attacks.get(i).beamCount() != 1) return false;
        for (int i = attacks.size() - 2; i < attacks.size(); i++)
            if (attacks.get(i).unbeamedDurationBeats() < 2 || attacks.get(i).augmentationDots() != 0) return false;
        float start = x(attacks.get(0));
        float pitch = (x(attacks.get(attacks.size() - 1)) - start) / (2 * beats - 1);
        if (pitch < gap * 2.4f || pitch > gap * 4.8f || start - left > pitch
                || left + span - start > 2 * beats * pitch) return false;
        for (int i = 0; i < attacks.size(); i++) {
            float point = start + (i < 3 ? i : i + missing) * pitch;
            if (Math.abs(x(attacks.get(i)) - point) > .27f * pitch) return false;
        }
        float firstShaft = start + beats * pitch - .6f * gap;
        float lastShaft = firstShaft + (beats - 1) * pitch;
        if (!bottomRail(firstShaft, lastShaft)) return false;
        if (missing == 2 && !bottomRail(start - .6f * gap, firstShaft - pitch)) return false;
        var restored = new ArrayList<ScoreNoteEvent>();
        for (int i = 3; i < 3 + missing; i++) {
            var note = fadedAttack(attacks.get(0), start + i * pitch);
            if (note == null) return false;
            restored.add(note);
        }
        for (int i = row.size() - 2; i < row.size(); i++) {
            if (!attacks.contains(row.get(i))) return false;
        }
        for (int i = row.size() - 2; i < row.size(); i++)
            row.set(i, row.get(i).withBeamAndStem(1, -1, 0));
        int insertion = row.indexOf(attacks.get(2)) + 1;
        row.addAll(insertion, restored);
        for (int i = 0; i < missing; i++) owners.add(insertion, -1);
        return true;
    }

    private boolean bottomRail(float from, float to) {
        for (int level = 10; level <= 22; level++) {
            for (int slope = -4; slope <= 1; slope++) {
                int hits = 0;
                for (int i = 0; i < 32; i++) {
                    float delta = (to - from) * i / 32;
                    float py = bottom + level * gap * .1f + slope * delta * .05f;
                    if (shade(from + delta, py) < 205 && shade(from + delta, py + .18f * gap) < 215) hits++;
                }
                if (hits >= 24) return true;
            }
        }
        return false;
    }

    private ScoreNoteEvent fadedAttack(ScoreNoteEvent reference, float center) {
        int best = 0;
        ScoreNoteEvent result = null;
        for (int step = 2; step <= 8; step++) {
            float y = bottom - step * .5f * gap;
            for (int col = Math.round(center - gap * .45f); col <= center + gap * .45f; col++) {
                int hits = 0;
                for (int i = -4; i <= 4; i++) {
                    float x = col + .1f * gap * i;
                    if (shade(x, y - .34f * gap) < 191) hits++;
                    if (shade(x, y + .34f * gap) < 191) hits++;
                }
                if (hits < 6) continue;
                int shaft = 0;
                for (int offset = Math.round(.45f * gap); offset <= .75f * gap; offset++) {
                    int length = 0;
                    for (int k = 4; k <= 29; k++) {
                        float sy = y + .1f * k * gap;
                        if (shade(col - offset, sy) < 211) length++;
                    }
                    shaft = Math.max(length, shaft);
                }
                if (shaft >= 14 && hits * 2 + shaft > best) {
                    best = hits * 2 + shaft;
                    result = attack(reference, col, step, 1, 0, -1, 0);
                }
            }
        }
        return result;
    }

    /** Three descending rails can absorb a short stem and emit duplicate heads at either end. */
    private boolean descendingRun(List<ScoreNoteEvent> row, List<Integer> owners, List<ScoreRestEvent> rests) {
        var terminal = row.get(row.size() - 1);
        if (row.size() < 6 || terminal.beamCount() != 1 || terminal.stemDirection() != 1
                || terminal.positionInMeasure() > .8f || terminal.staffStep() > 0
                || row.stream().filter(n -> n.beamCount() == 3).count() < 2) return false;
        var descending = row.stream().filter(n -> n.stemDirection() == -1 && n.staffStep() > 0).toList();
        if (descending.size() != 4) return false;
        var first = descending.get(0);
        var last = descending.get(3);
        for (int i = 1; i < 4; i++) {
            var a = descending.get(i - 1);
            var b = descending.get(i);
            float interval = x(b) - x(a);
            if (a.staffStep() <= b.staffStep() || interval < .9f * gap || interval > 1.9f * gap)
                return false;
        }
        if (!tripleRail(x(first) - .5f * gap, x(last) - .5f * gap, y(last))) return false;
        var discarded = row.stream().filter(n -> !descending.contains(n) && n != terminal).toList();
        for (var n : discarded)
            if (n.beamCount() != 0 || n.stemDirection() != 0 || n.staffStep() > last.staffStep()
                    || !(railAt(n, -1) || railAt(n, 1))) return false;
        float rest = closingRest(x(terminal) + gap, left + span);
        if (!Float.isFinite(rest)) return false;
        for (int i = row.size() - 2; i >= 0; i--) {
            if (discarded.contains(row.get(i))) remove(row, owners, i);
            else row.set(i, row.get(i).withBeamAndStem(3, -1, 0));
        }
        rests.add(new ScoreRestEvent(first.measureIndex(), (rest - left) / span,
                (bottom - .25f * gap) / height, 1.4f * gap / height, 0, 1, .5));
        return true;
    }

    private boolean tripleRail(float start, float end, float y) {
        for (int slope = 2; slope <= 8; slope++) {
            for (int offset = -4; offset <= 11; offset++) {
                int strong = 0;
                for (int i = 1; i <= 12; i++) {
                    float x = start + (end - start) * i / 13;
                    float py = y + offset * .1f * gap - slope * .1f * (end - x);
                    int ink = 0;
                    for (int j = 0; j < 23; j++) if (dark(x, py + j * .1f * gap)) ink++;
                    if (ink >= 17) strong++;
                }
                if (strong >= 10) return true;
            }
        }
        return false;
    }

    private float closingRest(float from, float to) {
        for (int col = Math.round(from); col < to - .2f * gap; col++) {
            if (!dark(col, bottom - .7f * gap) || !dark(col - .35f * gap, bottom - .7f * gap)
                    || dark(col - .35f * gap, bottom - .25f * gap)) continue;
            int ink = 0;
            for (int j = -4; j <= 4; j++) if (dark(col, bottom + j * .1f * gap)) ink++;
            if (ink >= 7) return col;
        }
        return Float.NaN;
    }

    private boolean hollow(ScoreNoteEvent n) {
        return PrintedCadenceDurations.hollowPocket(gray, width, height, x(n), y(n), gap)
                && PrintedCadenceDurations.hollowPocket(source, width, height, x(n), y(n), gap);
    }
}
