// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntToDoubleFunction;

/** Complementary partial bars when a new staff enters above an accompaniment. */
final class SystemEntrance {
    private SystemEntrance() {}

    private static boolean possible(List<MeasureRegion> bars, int m) {
        var left = bars.get(m - 1);
        var right = bars.get(m);
        var next = bars.get(m + 1);
        float width = right.right() - right.left();
        return left.bottom() < right.top() && WrittenThreeBeatSpans.sameRow(right, next)
                && WrittenThreeBeatSpans.sameRow(bars.get(m - 2), left)
                && width > 0 && width <= .23f * Math.min(left.right() - left.left(), next.right() - next.left())
                && left.cadenceQuarterBeats() == 0 && right.cadenceQuarterBeats() == 0;
    }

    static ScorePageInterpretation normalize(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || raw == gray || raw == null || gray.length != (long) w * h
                || raw.length != gray.length || staffs == null) return score;
        score = compactFlags(score, gray, raw, w, h, staffs);
        for (int m = 2; m + 1 < score.measures().size(); m++) {
            if (!possible(score.measures(), m)) continue;
            var bar = score.measures().get(m);
            var before = score.measures().get(m - 1);
            float gap = 0;
            for (var staff : staffs)
                if (staff.count() == 2 && staff.index() == 0 && staff.top() >= before.top() * h
                        && staff.bottom() <= before.bottom() * h) gap = staff.gap();
            if (!(gap >= 8 && gap <= 32)) continue;
            var notes = new ArrayList<>(score.notes());
            var rests = new ArrayList<>(score.rests());
            boolean changed = false;
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() == m && n.staffIndex() == 0 && n.staffCount() == 3
                        && n.beamCount() == 1 && n.followingRestBeats() > 0) {
                    for (var rest : score.rests()) {
                        if (rest.measureIndex() != m || rest.staffIndex() != 0 || rest.staffCount() != 3
                                || rest.durationBeats() != n.followingRestBeats()
                                || rest.positionInMeasure() < .74f || rest.isFullMeasure()) continue;
                        int x = Math.round((bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())) * w);
                        int y = Math.round(rest.pageY() * h);
                        if (bareBarline(gray,w,h,x,y,gap) && bareBarline(raw,w,h,x,y,gap)) {
                            rests.remove(rest);
                            notes.set(i, n.withFollowingRest(0));
                            changed = true;
                            break;
                        }
                    }
                }
                if (n.measureIndex() != m - 1 || n.staffCount() != 2) continue;
                if (n.staffIndex() == 0 && n.stemDirection() > 0 && n.augmentationDots() == 1
                        && n.beamCount() == 1 && n.positionInMeasure() >= .80f && (n.staffStep() & 1) == 0) {
                    int x = Math.round((before.left() + n.positionInMeasure() * (before.right() - before.left())) * w);
                    int y = Math.round(n.pageY() * h);
                    if (flagWithoutDot(gray,w,h,x,y,gap) && flagWithoutDot(raw,w,h,x,y,gap)) {
                        notes.set(i, n.withoutAugmentationDots());
                        changed = true;
                    }
                }
                if (n.staffIndex() == 1 && n.positionInMeasure() >= .5f && n.stemDirection() < 0
                        && n.unbeamedDurationBeats() == 1 && n.beamCount() == 0 && n.augmentationDots() == 0) {
                    for (var other : score.notes()) {
                        if (other.measureIndex() != n.measureIndex() || other.staffIndex() != 1
                                || other.stemDirection() >= 0 || other.beamCount() != 1
                                || other.staffStep() >= n.staffStep()
                                || Math.abs(other.positionInMeasure() - n.positionInMeasure()) > .022f) continue;
                        int x = Math.round((before.left() + n.positionInMeasure() * (before.right() - before.left())) * w);
                        int y = Math.round(n.pageY() * h), bottom = Math.round(other.pageY() * h);
                        if (sharedStem(gray,w,h,x,y,bottom,gap) && sharedStem(raw,w,h,x,y,bottom,gap)) {
                            notes.set(i, n.withBeamAndStem(1, -1, 0));
                            changed = true;
                            break;
                        }
                    }
                }
            }
            if (!changed) continue;
            var candidate = score.withRestTiming(notes, score.rests());
            if (rests.size() != score.rests().size()) candidate = candidate.withRests(rests);
            if (entranceContents(candidate, m)) score = candidate;
        }
        return score;
    }

    private static boolean sharedStem(byte[] ink, int w, int h, int x, int y, int end, float gap) {
        if (x < 2 * gap || x >= w - gap || y < 0 || end >= h || end - y < 1.4f * gap || end - y > 5 * gap) return false;
        int tolerance = Math.round(.12f * gap);
        for (int lean = -2; lean <= 2; lean++) {
            for (int col = x - Math.round(.84f * gap); col <= x - .28f * gap; col++) {
                int covered = 0;
                for (int row = y; row <= end; row++) {
                    int p = row * w + col + Math.round(.05f * lean * (row - y));
                    for (int dx = -tolerance; dx <= tolerance; dx++)
                        if ((ink[p + dx] & 255) < 138) { covered++; break; }
                }
                if (covered >= .92f * (end - y + 1)) return true;
            }
        }
        return false;
    }

    private static boolean bareBarline(byte[] ink, int w, int h, int x, int y, float gap) {
        if (x < 2 * gap || x >= w - 2 * gap || y < 2 * gap || y >= h - 2 * gap) return false;
        int reach = Math.round(.9f * gap);
        for (int col = x - Math.round(.55f * gap); col <= x + .55f * gap; col++) {
            int full = 0, thin = 0;
            for (int dy = -reach; dy <= reach; dy++) {
                int p = (y + dy) * w + col;
                if ((ink[p] & 255) >= 115) continue;
                full++;
                int arm = Math.round(.38f * gap);
                if ((ink[p - arm] & 255) >= 115 && (ink[p + arm] & 255) >= 115) thin++;
            }
            if (full >= .9f * (2 * reach + 1) && thin >= .56f * (2 * reach + 1)) return true;
        }
        return false;
    }

    // An attached flag can end in the usual dot window. Require its return
    // to the shaft and clear paper between the following staff rules.
    private static boolean flagWithoutDot(byte[] ink, int w, int h, int x, int y, float gap) {
        if (x < gap || x >= w - 3 * gap || y < 2 * gap || y >= h - gap) return false;
        int previous = -1;
        for (int dy = Math.round(.35f * gap); dy <= 1.35f * gap; dy++) {
            int left = w, right = -1;
            for (int dx = Math.round(1.06f * gap); dx <= 2.40f * gap; dx++) {
                if ((ink[(y - dy) * w + x + dx] & 255) < 140) {
                    left = Math.min(left, dx);
                    right = dx;
                }
                if (dy <= .68f * gap && (ink[(y + dy) * w + x + dx] & 255) < 114) return false;
            }
            if (right < 0 || right - left > .48f * gap) return false;
            int center = (left + right) / 2;
            if (previous >= 0 && Math.abs(center - previous) > .25f * gap) return false;
            previous = center;
        }
        return true;
    }

    // A cadence and its short upbeat can be printed as distinct cells before
    // a repeat sign. Keep the two physical bars and account for both voices.
    private static boolean pairedCadence(List<MeasureRegion> bars, int m) {
        if (m < 2 || m + 1 >= bars.size()) return false;
        var left = bars.get(m - 1);
        var right = bars.get(m);
        var prev = bars.get(m - 2);
        var next = bars.get(m + 1);
        float span = left.right() - left.left(), pickup = right.right() - right.left();
        return WrittenThreeBeatSpans.sameRow(prev, left) && WrittenThreeBeatSpans.sameRow(left, right)
                && WrittenThreeBeatSpans.sameRow(right, next) && left.cadenceQuarterBeats() == 0
                && right.cadenceQuarterBeats() == 0 && span > 0 && pickup > 0 && pickup < .8f * span
                && span <= .55f * Math.min(prev.right() - prev.left(), next.right() - next.left());
    }

    private static boolean ordinary(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !note.crossStaffBeam() && note.tupletDivisor() == 1 && note.tupletNormalNotes() == 1
                && note.augmentationDots() == 0 && note.leadingRestBeats() == 0
                && !note.tiedFromPrevious() && note.boundaryTies() == 0
                && NoteOrnament.tremoloBeams(note.articulations()) == 0
                && (note.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static int pickupIndex(ScorePageInterpretation score, int m) {
        int pickup = -1, attacks = 0, rests = 0;
        float first = 1, last = 0;
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.measureIndex() != m - 1 && n.measureIndex() != m) continue;
            if (!ordinary(n) || n.staffCount() != 2) return -1;
            if (n.measureIndex() == m) {
                if (pickup >= 0 || n.staffIndex() != 0 || n.stemDirection() != 1
                        || n.followingRestBeats() != 0 || n.positionInMeasure() > .55f
                        || !(n.beamCount() == 1 && n.unbeamedDurationBeats() == 0
                        || n.beamCount() == 0 && n.unbeamedDurationBeats() == 1)) return -1;
                pickup = i;
            } else {
                if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                        || n.followingRestBeats() != 0 && n.followingRestBeats() != .5) return -1;
                first = Math.min(first, n.positionInMeasure());
                last = Math.max(last, n.positionInMeasure());
                attacks |= 1 << n.staffIndex();
            }
        }
        if (pickup < 0 || attacks != 3 || last > .55f || last - first > .1f) return -1;
        for (var rest : score.rests()) {
            if (rest.measureIndex() != m - 1 && rest.measureIndex() != m) continue;
            if (rest.staffCount() != 2 || rest.durationBeats() != .5) return -1;
            int bit = 1 << rest.staffIndex();
            if (rest.measureIndex() == m) {
                if (rest.staffIndex() != 1 || Math.abs(rest.positionInMeasure()
                        - score.notes().get(pickup).positionInMeasure()) > .15f) return -1;
                bit = 4;
            } else if (rest.positionInMeasure() < last + .2f) return -1;
            if ((rests & bit) != 0) return -1;
            rests |= bit;
        }
        return rests == 7 ? pickup : -1;
    }

    private static boolean upFlag(ScoreNoteEvent head, MeasureRegion bar, byte[] ink, int w, int h, float gap) {
        int x = Math.round((bar.left() + head.positionInMeasure() * (bar.right() - bar.left())) * w);
        int y = Math.round(head.pageY() * h);
        int threshold = head.staffCount() == 3 ? BeamInkThreshold.at(ink,w,h,x,Math.round(y - 4 * gap),y,gap) : 170;
        var stem = OpposedSixteenthVoice.sourceStem(head, bar, ink, w, h, gap, 1, threshold);
        if (stem == null || stem.headY() - stem.endY() < 2.6f * gap) return false;
        if (head.staffCount() == 3) return ShortDownstemGrace.upFlag(ink,w,h,x,y,stem.x(),gap) == 1;
        // Sample just outside the shaft to avoid counting the staff rule
        // through the inner edge of a thick stem as another flag.
        int edge = stem.x();
        while (edge < x + .86f * gap && edge + 1 < w) {
            int dark = 0;
            for (int yy = stem.endY(); yy <= y; yy++) if ((ink[yy*w+edge] & 255) < 160) dark++;
            if (dark < .8f * (y - stem.endY())) break;
            edge++;
        }
        return ShortDownstemGrace.upFlag(ink,w,h,x,y,edge,gap) == 1;
    }

    // On a tilted photograph the last chord can sit several spaces above
    // the staff's page-wide projection. Require the entire chord to agree
    // with the same five local rules on both image planes.
    static boolean terminalRules(List<ScoreNoteEvent> notes, List<Integer> owners, MeasureRegion box,
            byte[] gray, byte[] raw, int width, int height, PlayingTechniqueDetector.Staff staff) {
        if (owners.isEmpty() || gray == raw) return false;
        var n = notes.get(owners.get(0));
        float x = (box.left() + (box.right() - box.left()) * n.positionInMeasure()) * width;
        float gap = staff.gap(), bottom = height * n.pageY() + .5f * gap * n.staffStep();
        if (Math.abs(staff.bottom() - bottom) > Math.min(4 * gap, gap + .06f * Math.abs(x - .5f * width)))
            return false;
        var a = PrintedDirectionStaff.printedRules(gray, width, height, x, bottom, gap);
        var b = PrintedDirectionStaff.printedRules(raw, width, height, x, bottom, gap);
        if (a == null || b == null || Math.abs(a[0] - b[0]) > .16f * gap
                || Math.abs(a[1] - b[1]) > .08f * gap || Math.abs(a[1] - gap) > .10f * gap) return false;
        for (int i : owners) {
            var member = notes.get(i);
            float y = member.pageY() * height;
            if (Math.abs(y + .5f * member.staffStep() * a[1] - a[0]) > .23f * gap
                    || Math.abs(y + .5f * member.staffStep() * b[1] - b[0]) > .23f * gap) return false;
        }
        return true;
    }

    private static ScorePageInterpretation compactFlags(ScorePageInterpretation score, byte[] gray,
            byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var bars = score.measures();
        for (int m = 2; m < bars.size(); m++) {
            boolean terminal = m == bars.size() - 1;
            if (!terminal && !pairedCadence(bars, m)) continue;
            var box = bars.get(m);
            var owners = new ArrayList<Integer>();
            int head = -1;
            if (terminal) {
                if (!closingColumn(score, m)) continue;
                float first = 1, last = 0;
                int outer = 0;
                for (int i = 0; i < score.notes().size(); i++) {
                    var n = score.notes().get(i);
                    if (n.measureIndex() != m) continue;
                    if (!ordinary(n) || n.staffCount() != 3 || n.followingRestBeats() != 0) return score;
                    first = Math.min(first,n.positionInMeasure());
                    last = Math.max(last,n.positionInMeasure());
                    if (n.staffIndex() != 1) {
                        if (n.beamCount() != 1) return score;
                        outer |= 1 << n.staffIndex();
                    } else {
                        if (n.beamCount() != 0 || n.unbeamedDurationBeats() != 1) return score;
                        owners.add(i);
                        if (n.stemDirection() == 1 && (head < 0 || n.staffStep() > score.notes().get(head).staffStep())) head = i;
                    }
                }
                if (last - first > .16f || last > .55f || head < 0 || outer != 5 || owners.size() < 2 || owners.size() > 6) continue;
                var center = score.notes().get(head);
                for (int i : owners)
                    if (Math.abs(score.notes().get(i).positionInMeasure() - center.positionInMeasure()) > .02f) return score;
            } else {
                head = pickupIndex(score, m);
                if (head < 0 || score.notes().get(head).beamCount() != 0) continue;
                owners.add(head);
            }
            var n = score.notes().get(head);
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.count() != n.staffCount() || staff.index() != n.staffIndex() || !(gap >= 9 && gap <= 28)
                        || (Math.abs(staff.bottom() - .5f * gap * n.staffStep() - h * n.pageY()) > gap
                        && (!terminal || !terminalRules(score.notes(), owners, box, gray, raw, w, h, staff)))
                        || !upFlag(n, box, gray, w, h, gap) || !upFlag(n, box, raw, w, h, gap)) continue;
                if (terminal && owners.stream().map(score.notes()::get).anyMatch(t -> t.stemDirection() < 0
                        && OpposedSixteenthVoice.sourceStem(t, box, gray, w, h, gap, -1) != null)) continue;
                var notes = new ArrayList<>(score.notes());
                for (int i : owners) notes.set(i, notes.get(i).withBeamAndStem(1,1,0));
                score = score.withRestTiming(notes, score.rests()).withClockContextSource(
                        score.clockContextSource().withoutNoteObservations(java.util.Set.copyOf(owners)));
                break;
            }
        }
        return score;
    }

    private static void shortCadences(ScorePageInterpretation score, IntToDoubleFunction nominal,
            Map<Integer, Double> result) {
        for (var direction : score.playbackDirections()) {
            int m = direction.measureBoundary() - 1;
            if (direction.kind() != ScorePlaybackDirection.Kind.REPEAT_START || direction.details().quarterBeatOffset() != 0
                    || !pairedCadence(score.measures(),m) || nominal.applyAsDouble(m-1) != 2
                    || nominal.applyAsDouble(m) != 2 || keyChanged(score,m)
                    || score.playbackDirections().stream().anyMatch(d -> d.measureBoundary() == m)) continue;
            int head = pickupIndex(score,m);
            if (head < 0 || score.notes().get(head).beamCount() != 1) continue;
            result.put(m-1,1.5);
            result.put(m,.5);
        }
    }

    static boolean synchronizedAttack(List<ScoreNoteEvent> notes, float beats) {
        int mask = 0, count = 0;
        float[] positions = {-1, -1, -1};
        float first = 1, last = 0;
        for (var n : notes) {
            if (!ordinary(n) || count != 0 && n.staffCount() != count) return false;
            count = n.staffCount();
            int staff = n.staffIndex();
            if (staff < 0 || staff >= 3 || positions[staff] >= 0
                    && Math.abs(positions[staff] - n.positionInMeasure()) > .04f) return false;
            positions[staff] = n.positionInMeasure();
            first = Math.min(first, n.positionInMeasure());
            last = Math.max(last, n.positionInMeasure());
            if (beats == 1.5f) {
                if (count != 2 || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1
                        || n.followingRestBeats() != 0 && n.followingRestBeats() != .5) return false;
            } else if (n.beamCount() != 1 || n.followingRestBeats() != 0) return false;
            mask |= 1 << n.staffIndex();
        }
        if (beats == .5f) return count == 2 && notes.size() == 1 && mask == 1;
        if (beats == 1.5f) return mask == 3 && last - first <= .1f && last <= .55f
                && notes.stream().anyMatch(n -> n.followingRestBeats() == .5);
        return count == 3 && mask == 7 && last - first <= .16f && last <= .55f;
    }

    static boolean closingColumn(ScorePageInterpretation score, int m) {
        if (score == null || m < 1 || m != score.measures().size() - 1
                || score.rests().stream().anyMatch(r -> r.measureIndex() == m)) return false;
        var prev = score.measures().get(m - 1);
        var box = score.measures().get(m);
        return WrittenThreeBeatSpans.sameRow(prev, box)
                && box.right() - box.left() <= .50f * (prev.right() - prev.left());
    }

    // A new top staff may enter for the last eighth of the previous system.
    // Keep both physical regions so the accompaniment retains its staff owners.
    static Map<Integer, Double> entranceSpans(ScorePageInterpretation score, IntToDoubleFunction nominal) {
        var bars = score.measures();
        var result = new HashMap<Integer, Double>();
        for (int m = 2; m + 1 < bars.size(); m++) {
            if (!possible(bars, m)
                    || nominal.applyAsDouble(m - 1) != 4 || nominal.applyAsDouble(m) != 4
                    || !entranceContents(score, m)) continue;
            result.put(m - 1, 3.5);
            result.put(m, .5);
        }
        shortCadences(score, nominal, result);
        return result;
    }

    private static boolean entranceContents(ScorePageInterpretation score, int m) {
        boolean common = false;
        for (var meter : score.meterChanges()) {
            if (meter.measureIndex() == m) return false;
            if (meter.measureIndex() < m) common = meter.numerator() == 4 && meter.denominator() == 4;
        }
        if (!common || keyChanged(score, m)
                || score.playbackDirections().stream().anyMatch(d -> d.measureBoundary() == m)
                || score.multiRestGroups().stream().anyMatch(g -> g.firstMeasureIndex() <= m
                    && g.firstMeasureIndex() + g.measureCount() >= m)) return false;
        var upper = new ArrayList<ScoreNoteEvent>();
        var otherVoice = new ArrayList<ScoreNoteEvent>();
        var lower = new ArrayList<ScoreNoteEvent>();
        int nextStaffs = 0;
        boolean pickup = false;
        for (var note : score.notes()) {
            if (note.measureIndex() == m + 1) {
                if (note.staffCount() != 3) return false;
                nextStaffs |= 1 << note.staffIndex();
            }
            if (note.measureIndex() != m && note.measureIndex() != m - 1) continue;
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.crossStaffBeam() || ScoreNoteTiming.grace(note)
                    || note.tupletDivisor() != 1 || note.tupletNormalNotes() != 1
                    || note.followingRestBeats() != 0 || note.leadingRestBeats() != 0) return false;
            if (note.measureIndex() == m) {
                if (pickup || !entranceEighth(note)) return false;
                pickup = true;
            } else {
                if (note.staffCount() != 2) return false;
                if (note.staffIndex() == 1) lower.add(note);
                else if (note.stemDirection() < 0) upper.add(note);
                else otherVoice.add(note);
            }
        }
        if (!pickup || nextStaffs != 7 || upper.size() != 7) return false;
        for (var rest : score.rests()) {
            if (rest.measureIndex() == m - 1) return false;
            if (rest.measureIndex() == m && (rest.staffCount() != 3 || rest.isFullMeasure()
                    || rest.staffIndex() == 0 || rest.durationBeats() != .5)) return false;
        }
        upper.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        float first = upper.get(0).positionInMeasure();
        float stride = (upper.get(6).positionInMeasure() - first) / 6;
        if (!(first <= .14f && stride >= .12f && stride <= .16f)) return false;
        // Require independent closing evidence from both parts, not just a short box.
        for (int i = 0; i < 7; i++) {
            var attack = upper.get(i);
            if (attack.beamCount() != 1 || attack.augmentationDots() != 0
                    || Math.abs(attack.positionInMeasure() - first - stride * i) > stride * .3f) return false;
        }
        for (var note : otherVoice) {
            float column = (note.positionInMeasure() - first) / stride;
            int slot = Math.round(column);
            if (slot < 0 || slot > 6 || Math.abs(column - slot) > .32f || note.augmentationDots() != 0
                    || note.beamCount() == 0 && (!(note.unbeamedDurationBeats() > 0)
                        || slot + 2 * note.unbeamedDurationBeats() > 7)) return false;
        }
        int covered = 0;
        for (var note : lower) {
            float column = (note.positionInMeasure() - first) / stride;
            int slot = Math.round(column);
            if (slot < 0 || slot > 6 || Math.abs(column - slot) > .32f || note.augmentationDots() != 0)
                return false;
            if (note.beamCount() == 1) covered |= 1 << slot;
            else if (note.beamCount() == 0 && note.unbeamedDurationBeats() == 1 && slot < 6)
                covered |= 3 << slot;
            else return false;
        }
        return covered == (1 << 7) - 1;
    }

    static boolean entranceEighth(ScoreNoteEvent note) {
        return note.staffCount() == 3 && note.staffIndex() == 0 && note.beamCount() == 1
                && note.augmentationDots() == 0 && !note.tiedFromPrevious() && note.leadingRestBeats() == 0
                && note.followingRestBeats() == 0 && note.tupletDivisor() == 1 && note.tupletNormalNotes() == 1;
    }

    private static boolean keyChanged(ScorePageInterpretation score, int m) {
        Integer previous = null;
        for (var key : score.keyChanges()) {
            if (key.measureIndex() < m) previous = key.fifths();
            if (key.measureIndex() == m && (previous == null || previous != key.fifths())) return true;
        }
        return false;
    }
}
