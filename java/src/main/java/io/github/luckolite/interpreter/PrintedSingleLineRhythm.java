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
    private final PrintedRestBeamEnd restBeam;

    private PrintedSingleLineRhythm(MeasureRegion bar, byte[] gray, byte[] source, int width, int height) {
        this.gray = gray;
        this.source = source;
        this.width = width;
        this.height = height;
        left = bar.left() * width;
        span = (bar.right() - bar.left()) * width;
        gap = (bar.bottom() - bar.top()) * height / 8.2f;
        bottom = bar.bottom() * height - 2.1f * gap;
        restBeam = new PrintedRestBeamEnd(gray, source, width, height, gap);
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
        var eighth = new ScoreRestEvent[count];
        var blocked = new boolean[count];
        for (var r : score.rests()) {
            int bar = r.measureIndex();
            if (bar < 0 || bar >= count) continue;
            if (r.isFullMeasure() || r.staffCount() != 1) blocked[bar] = true;
            if (r.durationBeats() == .5) eighth[bar] = r;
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
            double deficit = expected - beats[bar];
            boolean missing = silence[bar] == 0 && (deficit == .25 || deficit == .5 || deficit == 1);
            boolean unowned = deficit == 0 && silence[bar] == .5 && eighth[bar] != null
                    && notes.get(end - 1).followingRestBeats() == 0;
            if (!blocked[bar] && deficit == 0 && silence[bar] > .25 && end - start <= 12
                    && !(bar == 0 && score.openingPickup()) && score.measures().get(bar).cadenceQuarterBeats() == 0)
                changed |= leadingSilence(edits.subList(start, end), rests, silence[bar]);
            if (!blocked[bar] && (deficit != 0 || unowned) && end - start <= 12) {
                var image = new PrintedSingleLineRhythm(score.measures().get(bar), gray, source, width, height);
                if (image.gap >= 8 && image.gap <= 30 && image.span >= 4 * image.gap) {
                    if ((missing || unowned) && !(bar == 0 && score.openingPickup())
                            && score.measures().get(bar).cadenceQuarterBeats() == 0
                            && image.displacedRests(edits.subList(start, end), rests, deficit, eighth[bar])) {
                        changed = true;
                    } else if (silence[bar] == 0 && deficit == 2 && end - start > 1
                            && !(bar == 0 && score.openingPickup())
                            && score.measures().get(bar).cadenceQuarterBeats() == 0
                            && image.interiorHalfRest(edits.subList(start, end), rests)) {
                        changed = true;
                    } else if (deficit != 0 && end - start > 1) {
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

    private static boolean leadingSilence(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, double silence) {
        var first = row.get(0);
        if (first.leadingRestBeats() != 0 || first.beamCount() != 2 || first.tiedFromPrevious()
                || first.augmentationDots() != 0 || row.size() < 2) return false;
        double claimed = 0;
        float previous = -1;
        for (var n : row) {
            if (n.leadingRestBeats() != 0 || n.positionInMeasure() <= previous + .018f
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(n)) return false;
            claimed += n.followingRestBeats();
            previous = n.positionInMeasure();
        }
        if (silence - claimed != .25 || claimed == 0) return false;
        int opening = 0;
        double[] tails = new double[row.size()];
        for (var r : rests) {
            if (r.measureIndex() != first.measureIndex()) continue;
            if (r.kind() != ScoreRestEvent.Kind.LITERAL) return false;
            int owner = -1;
            for (int i = 0; i < row.size(); i++) {
                float dx = r.positionInMeasure() - row.get(i).positionInMeasure();
                if (Math.abs(dx) < .018f) return false;
                if (dx < 0) break;
                owner = i;
            }
            if (owner >= 0) tails[owner] += r.durationBeats();
            else {
                if (r.durationBeats() != .25 || first.positionInMeasure() - r.positionInMeasure() < .05f)
                    return false;
                opening++;
            }
        }
        if (opening != 1) return false;
        for (int i = 0; i < tails.length; i++)
            if (tails[i] != row.get(i).followingRestBeats()) return false;
        row.set(0, first.withLeadingRest(.25f));
        return true;
    }

    // A short rest between matching attacks can sit below the staff to
    // clear their beam. Require a single empty subdivision, its printed
    // contour and the complete crossing beam on both images.
    private boolean internalSixteenth(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests) {
        int index = -1;
        ScoreRestEvent found = null;
        for (int i = 1; i < row.size(); i++) {
            var a = row.get(i - 1);
            var b = row.get(i);
            if (a.beamCount() != 2 || b.beamCount() != 2 || a.stemDirection() != b.stemDirection()
                    || a.stemDirection() == 0) continue;
            float stride = (x(b) - x(a)) * .5f;
            if (stride < 1.5f * gap || stride > 4.5f * gap) continue;
            float center = x(a) + stride;
            float mid = bottom - 2 * gap;
            int y = Math.round(mid - 3 * gap);
            while (y <= mid + 4 * gap && !(FlaggedRestContourEvidence.doublePost(gray, width, center, y, gap, .54f)
                    && FlaggedRestContourEvidence.doublePost(source, width, center, y, gap, .54f))) y++;
            if (y > mid + 4 * gap || !RawBeamedTwoBulbRests.undottedPost(gray, source,
                    width, height, center, y, gap, (int) Math.floor(x(b) - .7f * gap))) continue;
            var mark = new ScoreRestEvent(a.measureIndex(), (center - left) / span,
                    (y - .3f * gap) / height, 2.6f * gap / height, 0, 1, .25);
            var region = new MeasureRegion(left / width, (left + span) / width, 0, 1);
            if (!BeamedRestVoice.owns(mark, a, row, region, gray, width, height, gap)
                    || !BeamedRestVoice.owns(mark, a, row, region, source, width, height, gap)) continue;
            if (found != null) return false;
            index = i - 1;
            found = mark;
        }
        if (found == null) return false;
        row.set(index, row.get(index).withFollowingRest(.25f));
        rests.add(found);
        return true;
    }

    // A rest can sit outside its ordinary lane to clear the beam it belongs to.
    // Require an unambiguous single voice and an exact written meter after repair.
    private boolean displacedRests(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests,
            double deficit, ScoreRestEvent retained) {
        if (!(span <= 40 * gap && gap >= 10 && gap <= 28 && left >= 0 && left + span <= width
                && bottom >= 4 * gap && bottom <= height)) return false;
        var first = row.get(0);
        boolean eighthSlot = deficit == .5 || retained != null;
        float prior = left;
        for (var note : row) {
            if (note.leadingRestBeats() != 0 || note.followingRestBeats() != 0
                    || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.tiedFromPrevious() || note.articulations() != 0
                    || note.augmentationDots() != 0 && !(eighthSlot
                            && note.augmentationDots() == 1 && note.beamCount() <= 1)
                    || note.beamCount() == 0 && note.unbeamedDurationBeats() != 1
                            && !(eighthSlot && note.unbeamedDurationBeats() == 2)
                    || !(x(note) - prior >= gap * .8f && x(note) < left + span)) return false;
            prior = x(note);
        }
        float mid = bottom - 2 * gap;
        if (deficit == .25 && row.size() >= 2 && first.beamCount() == 2
                && row.get(1).beamCount() == 2 && first.stemDirection() == -1
                && row.get(1).stemDirection() == -1) {
            int l = Math.round(left), r = Math.round(x(first) - .5f * gap);
            int t = Math.round(mid - 4.4f * gap), b = Math.round(mid - .5f * gap);
            var prepared = RawBeamedTwoBulbRests.find(gray, width, height, l, t, r, b, gap);
            if (prepared.size() != 1) return false;
            var original = source == gray ? prepared : RawBeamedTwoBulbRests.find(source, width, height, l, t, r, b, gap);
            if (original.size() != 1) return false;
            var mark = prepared.get(0);
            float rx = .5f * (mark.left() + mark.right());
            if (rx - left < .7f * gap || x(first) - rx < 1.5f * gap
                    || Math.abs(mark.upper().y() - original.get(0).upper().y()) > .25f * gap
                    || Math.abs(mark.lower().x() - original.get(0).lower().x()) > .25f * gap
                    || Math.abs(mark.upper().x() - original.get(0).upper().x()) > .25f * gap
                    || Math.abs(mark.lower().y() - original.get(0).lower().y()) > .25f * gap
                    || Math.abs(x(first) - rx - (x(row.get(1)) - x(first))) > .55f * gap
                    || !restBeam.beamEnd(rx, mid, x(first), first.stemDirection(), true)) return false;
            row.set(0, first.withLeadingRest(.25f));
            rests.add(new ScoreRestEvent(first.measureIndex(), (rx - left) / span,
                    .5f * (mark.top() + mark.bottom()) / height,
                    (mark.bottom() - mark.top() + 1f) / height, 0, 1));
            return true;
        }
        if (deficit == 1)
            return closingPair(row, rests, mid);
        if (deficit == .25) return internalSixteenth(row, rests);
        ScoreRestEvent found = null;
        int slot = -1;
        for (int i = 0; i <= row.size(); i++) {
            float from = i == 0 ? left : x(row.get(i - 1));
            float to = i == row.size() ? left + span : x(row.get(i));
            if (to - from < 2.5f * gap) continue;
            for (int owner = i - 1; owner <= i; owner++) {
                if (owner < 0 || owner >= row.size()) continue;
                var note = row.get(owner);
                if (note.beamCount() != 1 || note.stemDirection() == 0) continue;
                int sign = note.stemDirection();
                for (int x = Math.round(from + gap); x < to - gap; x++) {
                    if (retained != null && Math.abs(left + span * retained.positionInMeasure() - x) > .45f * gap)
                        continue;
                    for (int step = 1; step <= 3; step++) {
                        float cy = mid + sign * step * gap;
                        if (retained != null && Math.abs(retained.pageY() * height - cy) > .5f * gap) continue;
                        // With a hook outside the staff, the beam can cross the middle rule.
                        // Keep the full endpoint and continuous rail proof in both images.
                        float limit = step == 3 ? mid + .55f * gap * sign : mid;
                        if (!restBeam.hook(x, cy, false) || !restBeam.beamEnd(x, limit, x(note), sign, false))
                            continue;
                        if (found != null && (slot != i
                                || Math.abs(left + span * found.positionInMeasure() - x) > .45f * gap
                                || Math.abs(found.pageY() * height - cy) > .35f * gap)) return false;
                        found = new ScoreRestEvent(first.measureIndex(), (x - left) / span,
                                cy / height, 1.75f * gap / height, 0, 1, .5);
                        slot = i;
                    }
                }
            }
        }
        if (found == null) return false;
        if (slot == 0) row.set(0, first.withLeadingRest(.5f));
        else row.set(slot - 1, row.get(slot - 1).withFollowingRest(.5f));
        if (retained == null) rests.add(found);
        return true;
    }


    // A detached beam can join two rests with no stem at either endpoint.
    private boolean closingPair(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests, float mid) {
        int last = row.size() - 1;
        var note = row.get(last);
        float cy = mid - 2 * gap;
        int a = -1, b = -1;
        for (int x = Math.round(x(note) + 1.5f * gap); x < left + span - gap; x++) {
            if (!restBeam.hook(x, cy, true)) continue;
            if (a < 0) a = x;
            else if (x - a > .45f * gap) {
                if (b < 0) b = x;
                else if (x - b > .45f * gap) return false;
            }
        }
        if (a < 0 || b < 0 || b - a < 2 * gap || b - a > 10 * gap) return false;
        boolean joined = false;
        for (int y = Math.round(cy - .55f * gap); y < cy; y++) {
            if (rail(a - gap, y) || rail(b + gap, y)) continue;
            int col = Math.round(a + .6f * gap);
            while (col < b - .6f * gap && rail(col, y)) col++;
            if (col >= b - .6f * gap) joined = true;
        }
        if (!joined) return false;
        for (int x : new int[] {a, b})
            rests.add(new ScoreRestEvent(note.measureIndex(), (x - left) / span,
                    cy / height, 1.75f * gap / height, 0, 1, .5));
        row.set(last, note.withFollowingRest(1));
        return true;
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

    // A compact half rest immediately after a beam can be lost to shaft exclusion.
    // Require a single isolated rectangle at the middle rule on both images.
    private boolean interiorHalfRest(List<ScoreNoteEvent> row, List<ScoreRestEvent> rests) {
        if (gray == source) return false;
        int slot = -1, firstX = 0, lastX = 0, ry = 0;
        int middle = Math.round(bottom - 2 * gap);
        for (int i = 0; i < row.size(); i++) {
            var note = row.get(i);
            if (note.leadingRestBeats() != 0 || note.followingRestBeats() != 0
                    || (note.articulations() & NoteOrnament.GRACE) != 0) return false;
            if (i == 0) continue;
            float from = x(row.get(i - 1)), to = x(note);
            if (!(from >= 0 && to < width && to - from >= gap)) return false;
            if (to - from < 4 * gap || note.tiedFromPrevious()) continue;
            for (int col = Math.round(from + 1.3f * gap); col <= to - 1.3f * gap; col++) {
                for (int y = middle - 1; y <= middle + 1; y++) {
                    if (!HollowCadence.boundedHalfRest(gray, width, height, col, y, gap)
                            || !HollowCadence.boundedHalfRest(source, width, height, col, y, gap)) continue;
                    if (slot >= 0 && (slot != i || col - firstX > .4f * gap)) return false;
                    if (slot < 0) {
                        slot = i;
                        firstX = col;
                        ry = y;
                    }
                    lastX = col;
                }
            }
        }
        if (slot < 0) return false;
        float rx = .5f * (firstX + lastX);
        var owner = row.get(slot - 1);
        row.set(slot - 1, owner.withFollowingRest(2));
        rests.add(new ScoreRestEvent(owner.measureIndex(), (rx - left) / span,
                (ry - .3f * gap) / height, .6f * gap / height, 0, 1, 2));
        return true;
    }

    // A dotted eighth can leave a bar one subdivision too long if its
    // companion's two curved tails were counted as one. Require a unique
    // pair and two thick, separated strokes at several offsets from the stem.
    private boolean restoreDottedPair(List<ScoreNoteEvent> row) {
        int candidate = -1;
        float previous = -1;
        for (int i = 0; i < row.size(); i++) {
            var note = row.get(i);
            if (note.visualSize() != ScoreNoteEvent.VisualSize.FULL || ScoreNoteTiming.grace(note)
                    || NoteOrnament.tremoloBeams(note.articulations()) != 0
                    || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0
                    || note.positionInMeasure() <= previous + .018f) return false;
            previous = note.positionInMeasure();
            if (i == 0 || note.beamCount() != 1 || note.augmentationDots() != 0
                    || note.tiedFromPrevious() || note.stemDirection() == 0) continue;
            var dotted = row.get(i - 1);
            if (dotted.beamCount() != 1 || dotted.augmentationDots() != 1
                    || dotted.stemDirection() != note.stemDirection()
                    || x(note) - x(dotted) < 2 * gap) continue;
            if (candidate >= 0) return false;
            candidate = i;
        }
        if (candidate < 0) return false;
        var n = row.get(candidate);
        int dir = n.stemDirection();
        float stem = shaft(x(n), y(n), dir);
        if (!Float.isFinite(stem)) return false;
        int confirmed = 0;
        for (int offset = 4; offset <= 7; offset++) {
            float column = stem + offset * gap / 10;
            int run = 0, end = -1;
            for (int step = 22; step <= 74; step++) {
                if (shade(column, y(n) - dir * gap * step / 20) < 145) {
                    if (++run > 14) break;
                } else {
                    if (run >= 6) {
                        if (end >= 0 && step - run - end >= 2 && step - run - end <= 10
                                && step - end >= 11 && step - end <= 21) {
                            confirmed++;
                            break;
                        }
                        end = step;
                    }
                    run = 0;
                }
            }
        }
        if (confirmed < 3) return false;
        row.set(candidate, n.withBeamAndStem(2, dir, 0));
        return true;
    }

    private boolean repair(List<ScoreNoteEvent> row, List<Integer> owners,
            double expected, double actual, double silence, List<ScoreRestEvent> rests) {
        if (expected > 0 && silence == 0 && actual == expected + .25 && restoreDottedPair(row)) return true;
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
        return restBeam.dark(x, y);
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
        return restBeam.rail(x, y);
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
