// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads the two left-facing bulbs and descending diagonal tail from raw score ink. The model often
 * labels this entire glyph as background, so semantic symbol components cannot seed it.
 */
final class SixteenthRestDetector {
    private static final float HIGH_CLOSING_REST_LIFT = 2.25f;
    record Staff(
            float top, float bottom, float gap, int index, int count, StaffPitchTrack pitchTrack) {
        Staff(float top, float bottom, float gap, int index, int count) {
            this(top, bottom, gap, index, count, null);
        }
    }

    record RestDot(float x, float y, ScoreRestEvent rest) {}

    record Detection(List<ScoreRestEvent> rests, List<RestDot> dots) {}

    record ContrastViews(byte[] ordinary, byte[] faint) {}

    record InkDot(float x, float y) {}

    /** Optional accepted proposal bounds for one rectified view; recognition is unchanged. */
    private static final ThreadLocal<IsolationMemo> ISOLATION_MEMO = new ThreadLocal<>();

    static IsolationMemo memoizeRestIsolation() {
        var scope = new IsolationMemo(ISOLATION_MEMO.get());
        ISOLATION_MEMO.set(scope);
        return scope;
    }

    /** One reusable isolation plane per page and thread. */
    static final class IsolationMemo implements AutoCloseable {
        private static final int MAX_BYTES = 12 * 1024 * 1024;
        private final IsolationMemo previous;
        private byte[] idleIsolation;

        private IsolationMemo(IsolationMemo previous) {
            this.previous = previous;
        }

        private byte[] borrowIsolation(byte[] source) {
            byte[] buffer = idleIsolation;
            if (buffer == null || buffer.length != source.length) return source.clone();
            idleIsolation = null;
            // The same backing array may be written between detector passes.
            System.arraycopy(source, 0, buffer, 0, source.length);
            return buffer;
        }

        private void recycleIsolation(byte[] buffer) {
            if (buffer != null && buffer.length <= MAX_BYTES
                    && (idleIsolation == null || idleIsolation.length < buffer.length)) {
                idleIsolation = buffer;
            }
        }

        @Override
        public void close() {
            idleIsolation = null;
            if (previous == null) ISOLATION_MEMO.remove();
            else ISOLATION_MEMO.set(previous);
        }
    }

    private static final class ContourRests extends ArrayList<ScoreRestEvent> {
        final java.util.Map<ScoreRestEvent, int[]> bounds;

        ContourRests(java.util.Map<ScoreRestEvent, int[]> bounds) {
            this.bounds = bounds;
        }
    }

    private record Placement(Staff staff, float printedCenter) {}

    static List<ScoreRestEvent> detect(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes) {
        return detectWithDots(gray, width, height, measures, staffs, notes).rests();
    }

    static Detection detectWithDots(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes) {
        return detectWithDots(
                gray,
                width,
                height,
                measures,
                staffs,
                notes,
                RawWholeRestVoiceEvidence.unknown(notes));
    }

    static List<ScoreRestEvent> detect(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            List<ScoreNoteEvent> classificationNotes) {
        return detectWithDots(gray, width, height, measures, staffs, notes, classificationNotes)
                .rests();
    }

    static Detection detectWithDots(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            List<ScoreNoteEvent> classificationNotes) {
        Detection found = detectWithDotsRecovery(
                gray,
                width,
                height,
                measures,
                staffs,
                notes,
                classificationNotes,
                FaintRecovery.open(gray, width, height, measures, staffs, notes));
        if (found.rests().isEmpty()) {
            var recovered = softContours(gray, width, height, measures, staffs, notes);
            if (!recovered.isEmpty()) return new Detection(recovered, List.of());
        }
        var resolved = resolveRepeatedInterstaffEighths(resolveRaisedOverlap(resolveDottedFoot(found, measures, width, height), notes),
                gray, width, height, measures, staffs, notes);
        resolved = raisedSixteenths(resolved, gray, width, height, measures, staffs, notes);
        resolved = beamRestOwners(resolved, gray, width, height, measures, staffs, notes);
        return RawBeamedTwoBulbRests.repeated(resolved, gray, width, height, measures);
    }

    // In narrow measures the upper flag can move the complete glyph's center
    // beyond the normal column tolerance. Its cropped lower two flags still
    // share the exact foot. Do not treat a neighboring stroke as an extra rest.
    private static Detection resolveDottedFoot(Detection found, List<MeasureRegion> measures, int width, int height) {
        if (found.rests().size() < 2 || found.dots().isEmpty()) return found;
        List<ScoreRestEvent> kept = null;
        ScoreRestEvent prior = null;
        for (var full : found.rests()) {
            if (prior != null && prior.durationBeats() == .25
                    && (full.durationBeats() == .1875 || full.durationBeats() == .21875)
                    && prior.measureIndex() == full.measureIndex() && full.measureIndex() >= 0
                    && full.measureIndex() < measures.size() && prior.staffCount() == full.staffCount()
                    && prior.staffIndex() == full.staffIndex()
                    && prior.kind() == ScoreRestEvent.Kind.LITERAL && full.kind() == ScoreRestEvent.Kind.LITERAL) {
                var bar = measures.get(full.measureIndex());
                float dx = (full.positionInMeasure() - prior.positionInMeasure()) * (bar.right() - bar.left()) * width;
                float h = full.pageHeight(), dh = h - prior.pageHeight();
                if (dx >= 0 && dx < .07f * h * height && dh > .17f * h && dh < .36f * h
                        && Math.abs(prior.pageY() - full.pageY() - dh * .5f) <= h * .06f
                        && found.dots().stream().anyMatch(dot -> full.equals(dot.rest())
                                && dot.y() < (full.pageY() - .25f * h) * height)) {
                    if (kept == null) kept = new ArrayList<>(found.rests());
                    kept.remove(prior);
                }
            }
            prior = full;
        }
        return kept == null ? found : new Detection(List.copyOf(kept), found.dots());
    }

    /** A raised crop from below can rediscover an upper rest over a moving bass
     * voice. Require the same glyph and a beamed lower run under its column. */
    static Detection resolveRaisedOverlap(Detection found, List<ScoreNoteEvent> notes) {
        if (found.rests().size() < 2 || notes.size() < 6) return found;
        // The detector merges in measure and column order. Only adjacent readings
        // can claim this body unambiguously, in either staff order.
        java.util.HashMap<Integer, List<ScoreNoteEvent>> bass = null;
        java.util.HashMap<Integer, ScoreRestEvent> candidates = null;
        ScoreRestEvent prior = null;
        for (var rest : found.rests()) {
            if (prior != null && sharedEighthBody(prior, rest)) {
                if (bass == null) {
                    bass = new java.util.HashMap<>();
                    candidates = new java.util.HashMap<>();
                }
                // Multiple conflicts in one bar leave voice ownership ambiguous.
                int bar = rest.measureIndex();
                if (bass.putIfAbsent(bar, new ArrayList<>()) == null)
                    candidates.put(bar, rest.staffIndex() == 1 ? rest : prior);
                else candidates.remove(bar);
            }
            prior = rest;
        }
        if (bass == null) return found;
        for (var note : notes) {
            if (note.staffCount() != 2 || note.staffIndex() != 1) continue;
            var group = bass.get(note.measureIndex());
            if (group != null) group.add(note);
        }
        var removed = new java.util.HashSet<ScoreRestEvent>();
        for (var lower : candidates.values())
            if (beamedBassUnder(lower, bass.get(lower.measureIndex()))) removed.add(lower);
        if (removed.isEmpty()) return found;
        var rests = new ArrayList<>(found.rests());
        rests.removeAll(removed);
        var dots = new ArrayList<>(found.dots());
        dots.removeIf(dot -> removed.contains(dot.rest()));
        return new Detection(List.copyOf(rests), List.copyOf(dots));
    }


    // A flagged rest can sit nearer the opposite staff, or touch the beam below
    // its own staff. Resolve only when the actual beam supports the reading.
    static Detection beamRestOwners(Detection found, byte[] gray, int width, int height,
            List<MeasureRegion> measures, List<Staff> staffs, List<ScoreNoteEvent> notes) {
        if (gray == null || width <= 0 || height <= 0 || gray.length != (long) width * height
                || staffs.size() < 2 || notes.isEmpty()) return found;
        java.util.Map<ScoreRestEvent, ScoreRestEvent> changed = null;
        for (var r : found.rests()) {
            boolean raised = r.staffCount() == 2 && r.staffIndex() == 0 && r.durationBeats() == .5;
            if (r.isFullMeasure() || !raised && (r.staffCount() < 2 || r.durationBeats() != 1)
                    || r.measureIndex() < 0 || r.measureIndex() >= measures.size()) continue;
            var bar = measures.get(r.measureIndex());
            int owner = raised ? 1 : r.staffIndex();
            Staff frame = null;
            for (var staff : staffs) {
                if (staff.index() != owner || staff.count() != r.staffCount()) continue;
                float mid = (staff.top() + staff.bottom()) * .5f / height;
                if (mid <= bar.top() || mid >= bar.bottom()) continue;
                if (frame != null) { frame = null; break; }
                frame = staff;
            }
            if (frame == null || frame.pitchTrack() != null) continue;
            float gap = frame.gap(), y = r.pageY() * height;
            if (!(gap >= 10 && gap <= 32)) continue;
            float span = (bar.right() - bar.left()) * width;
            float x = bar.left() * width + r.positionInMeasure() * span;
            if (!(x >= gap && x + gap < width && y >= 0 && y < height)) continue;
            if (raised && (y > frame.top() + gap || y < frame.top() - 1.5f * gap)
                    || !raised && !FlaggedRestContourEvidence.doublePost(gray, width, x, y, gap)) continue;
            ScoreNoteEvent left = null, right = null;
            for (var n : notes) {
                if (n.measureIndex() != r.measureIndex() || n.staffIndex() != owner
                        || n.staffCount() != r.staffCount()) continue;
                if (n.positionInMeasure() < r.positionInMeasure()) {
                    if (left == null || left.positionInMeasure() < n.positionInMeasure()) left = n;
                } else if (right == null || right.positionInMeasure() > n.positionInMeasure()) right = n;
            }
            if (right == null || right.crossStaffBeam() || right.beamCount() != (raised ? 1 : 2)
                    || right.stemDirection() > 0) continue;
            var replacement = new ScoreRestEvent(r.measureIndex(), r.positionInMeasure(), r.pageY(),
                    r.pageHeight(), owner, r.staffCount(), raised ? .5 : .25);
            if (raised) {
                if (left != null || found.rests().stream().anyMatch(s -> s.measureIndex() == r.measureIndex()
                        && s.staffIndex() == owner && s.positionInMeasure() >= r.positionInMeasure() - .018f))
                    continue;
                float head = bar.left() * width + right.positionInMeasure() * span;
                if (!leftBeamEnd(gray, width, height, x, head, right.pageY() * height, frame)) continue;
            } else if (left == null || left.beamCount() != 2 || left.stemDirection() > 0
                    || !BeamedRestVoice.owns(replacement, left, notes, bar, gray, width, height, gap)) continue;
            if (found.dots().stream().anyMatch(d -> d.rest().equals(r))) continue;
            if (changed == null) changed = new java.util.HashMap<>();
            changed.put(r, replacement);
        }
        return changed == null ? found : moveRests(found, changed);
    }

    private static boolean leftBeamEnd(byte[] gray, int width, int height, float x,
            float head, float headY, Staff frame) {
        float gap = frame.gap();
        if (head - x < 1.9f * gap || head - x > 4 * gap || x < gap || head >= width
                || !(headY >= 0 && headY >= frame.top() - 5 * gap && frame.bottom() + gap < height)) return false;
        int first = Math.round(x + .35f * gap), last = Math.round(head - .85f * gap);
        for (int y = Math.round(Math.max(headY + 2 * gap, frame.top() + 2 * gap));
                y <= frame.bottom() + .6f * gap; y++) {
            if ((gray[y * width + Math.round(x - gap * .45f)] & 255) < 150) continue;
            int col = first;
            while (col <= last && (gray[y * width + col] & 255) < 150) col++;
            if (col <= last) continue;
            int end = y + 1;
            while (end < height && (gray[end * width + first] & 255) < 150
                    && (gray[end * width + last] & 255) < 150) end++;
            if (end - y < .34f * gap || end - y > .72f * gap) continue;
            for (int shaft = last; shaft <= head - .35f * gap; shaft++) {
                if (shaft > last && (gray[y * width + shaft] & 255) >= 150) break;
                int row = y;
                while (row > headY && (gray[row * width + shaft] & 255) < 150) row--;
                if (row <= headY) return true;
            }
        }
        return false;
    }

    /** An isolated raised crop can claim an upper-voice eighth rest for the bass.
     * Require repeated printed geometry and the surrounding chord/rest placement. */
    static Detection resolveRepeatedInterstaffEighths(Detection found, byte[] gray, int width,
            int height, List<MeasureRegion> measures, List<Staff> staffs, List<ScoreNoteEvent> notes) {
        if (found.rests().size() < 2 || staffs.size() < 2 || gray == null) return found;
        var candidates = new ArrayList<InterstaffEighth>();
        for (var rest : found.rests()) {
            if (rest.staffIndex() != 1 || rest.staffCount() != 2 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                    || rest.durationBeats() != .5 || rest.measureIndex() < 0
                    || rest.measureIndex() >= measures.size() || rest.positionInMeasure() < .04f
                    || rest.positionInMeasure() > .26f) continue;

            var bar = measures.get(rest.measureIndex());
            float x = width * (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left()));
            float y = rest.pageY() * height;
            Staff upper = null, lower = null;
            float[] upperFrame = null, lowerFrame = null;
            boolean ambiguous = false;
            for (var staff : staffs) {
                if (staff.count() != 2) continue;
                float[] frame = PrintedRestFrameEvidence.restFrame(staff, x);
                float center = (frame[0] - 2 * frame[1]) / height;
                if (center <= bar.top() || center >= bar.bottom()) continue;
                if (staff.index() == 0) {
                    if (upper != null) ambiguous = true;
                    upper = staff;
                    upperFrame = frame;
                } else if (staff.index() == 1) {
                    if (lower != null) ambiguous = true;
                    lower = staff;
                    lowerFrame = frame;
                }
            }
            if (ambiguous || upper == null || lower == null) continue;
            float gap = upperFrame[1], lowerGap = lowerFrame[1];
            if (gap < 6 || lowerGap < 6 || Math.abs(gap - lowerGap) > gap * .12f) continue;
            float depth = (y - upperFrame[0]) / gap;
            float rise = (lowerFrame[0] - 4 * lowerGap - y) / lowerGap;
            float body = rest.pageHeight() * height / gap;
            if (depth < 1.15f || depth > 1.95f || rise < 3.1f || body < 1.4f || body > 2.2f)
                continue;
            if (found.rests().stream().anyMatch(old -> old.measureIndex() == rest.measureIndex()
                    && old.staffIndex() == 0 && old.staffCount() == 2
                    && Math.abs(old.positionInMeasure() - rest.positionInMeasure()) < .025f)) continue;
            float chord = repeatedUpperChordAfter(rest, bar, upper, notes, width, height);
            if (!Float.isFinite(chord) || !heldBassBeforeUpperChord(rest, chord, notes)) continue;
            if (!provedRestRules(gray, width, height, x, upper, upperFrame)
                    || !provedRestRules(gray, width, height, x, lower, lowerFrame)) continue;
            candidates.add(new InterstaffEighth(rest, upper, lower, depth, body,
                    chord - rest.positionInMeasure()));
        }
        var reassigned = new java.util.HashMap<ScoreRestEvent, ScoreRestEvent>();
        for (var candidate : candidates) {
            boolean repeated = candidates.stream().anyMatch(other ->
                    other.rest().measureIndex() != candidate.rest().measureIndex()
                    && other.upper() == candidate.upper() && other.lower() == candidate.lower()
                    && Math.abs(other.rest().positionInMeasure() - candidate.rest().positionInMeasure()) < .035f
                    && Math.abs(other.depth() - candidate.depth()) < .25f
                    && Math.abs(other.body() - candidate.body()) < .25f
                    && Math.abs(other.chordPhase() - candidate.chordPhase()) < .04f);
            if (!repeated) continue;
            var rest = candidate.rest();
            reassigned.put(rest, new ScoreRestEvent(rest.measureIndex(), rest.positionInMeasure(),
                    rest.pageY(), rest.pageHeight(), 0, rest.staffCount(), rest.durationBeats(), rest.kind()));
        }
        return moveRests(found, reassigned);
    }

    // A lowered search window can reach the next staff's raised rests. Require
    // two matching short attacks with a rest in each following slot.
    static Detection raisedSixteenths(Detection found, byte[] gray, int width, int height,
            List<MeasureRegion> measures, List<Staff> staffs, List<ScoreNoteEvent> notes) {
        if (found.rests().size() < 2 || staffs.size() < 2 || gray == null) return found;
        java.util.Map<ScoreRestEvent, ScoreRestEvent> moves = null;
        for (int i = 1; i < found.rests().size(); i++) {
            var first = found.rests().get(i - 1);
            var second = found.rests().get(i);
            int m = first.measureIndex(), owner = first.staffIndex() + 1;
            if (owner >= first.staffCount() || m < 0 || m >= measures.size() || second.measureIndex() != m
                    || second.staffIndex() != first.staffIndex() || second.staffCount() != first.staffCount()
                    || first.durationBeats() != .25 || second.durationBeats() != .25
                    || first.kind() != ScoreRestEvent.Kind.LITERAL || second.kind() != first.kind()) continue;
            var bar = measures.get(m);
            float span = (bar.right() - bar.left()) * width;
            float stride = (second.positionInMeasure() - first.positionInMeasure()) * span;
            Staff upper = null, lower = null;
            for (var staff : staffs) {
                if (staff.count() != first.staffCount() || staff.top() < bar.top() * height
                        || staff.bottom() > bar.bottom() * height) continue;
                if (staff.index() == owner - 1) upper = staff;
                if (staff.index() == owner) lower = staff;
            }
            if (upper == null || lower == null || stride < lower.gap() * 2 || stride > lower.gap() * 7
                    || !raisedSlot(first, upper, lower, bar, width, height, notes, stride)
                    || !raisedSlot(second, upper, lower, bar, width, height, notes, stride)
                    || occupiedPair(found.rests(), owner, first, second)) continue;
            float x = bar.left() * width + first.positionInMeasure() * span;
            if (!provedRestRules(gray, width, height, x, upper, PrintedRestFrameEvidence.restFrame(upper, x))
                    || !provedRestRules(gray, width, height, x, lower, PrintedRestFrameEvidence.restFrame(lower, x))) continue;
            if (moves == null) moves = new java.util.HashMap<>();
            for (var r : List.of(first, second))
                moves.put(r, new ScoreRestEvent(m, r.positionInMeasure(), r.pageY(), r.pageHeight(),
                        owner, r.staffCount(), r.durationBeats()));
        }
        return moves == null ? found : moveRests(found, moves);
    }

    private static boolean occupiedPair(List<ScoreRestEvent> rests, int owner,
            ScoreRestEvent first, ScoreRestEvent second) {
        for (var r : rests)
            if (r.measureIndex() == first.measureIndex() && r.staffIndex() == owner
                    && (sameRestBody(r, first) || sameRestBody(r, second))) return true;
        return false;
    }

    private static boolean raisedSlot(ScoreRestEvent r, Staff upper, Staff lower, MeasureRegion bar,
            int width, int height, List<ScoreNoteEvent> notes, float stride) {
        float span = (bar.right() - bar.left()) * width;
        float x = bar.left() * width + r.positionInMeasure() * span;
        float y = r.pageY() * height;
        var from = PrintedRestFrameEvidence.restFrame(upper, x);
        var to = PrintedRestFrameEvidence.restFrame(lower, x);
        float gap = to[1];
        if (!(gap > 0) || y < from[0] + 3 * from[1] || Math.abs(y - (to[0] - 4 * gap)) > gap * 1.6f
                || r.pageHeight() * height < gap * 2 || r.pageHeight() * height > gap * 3.5f) return false;
        boolean attack = false;
        for (var n : notes) {
            if (n.measureIndex() != r.measureIndex() || n.staffCount() != r.staffCount()) continue;
            float dx = (r.positionInMeasure() - n.positionInMeasure()) * span;
            if (n.staffIndex() == upper.index() && Math.abs(y - n.pageY() * height) < 3 * gap) return false;
            if (n.staffIndex() != lower.index() || Math.abs(dx) > stride * .75f) continue;
            if (Math.abs(dx) < .65f * gap) return false;
            if (Math.abs(dx - stride * .5f) < .4f * gap && n.beamCount() == 2
                    && n.stemDirection() <= 0 && Math.abs(y - n.pageY() * height) < 1.3f * gap) attack = true;
        }
        return attack;
    }

    private static Detection moveRests(Detection found, java.util.Map<ScoreRestEvent, ScoreRestEvent> reassigned) {
        if (reassigned.isEmpty()) return found;
        var rests = new ArrayList<ScoreRestEvent>();
        for (var rest : found.rests()) rests.add(reassigned.getOrDefault(rest, rest));
        var dots = new ArrayList<RestDot>();
        for (var dot : found.dots()) dots.add(new RestDot(dot.x(), dot.y(),
                reassigned.getOrDefault(dot.rest(), dot.rest())));
        return new Detection(List.copyOf(rests), List.copyOf(dots));
    }

    private record InterstaffEighth(ScoreRestEvent rest, Staff upper, Staff lower,
            float depth, float body, float chordPhase) {}

    private static boolean provedRestRules(byte[] gray, int width, int height, float x,
            Staff staff, float[] frame) {
        var printed = PrintedDirectionStaff.printedRules(gray, width, height, x, frame[0], frame[1]);
        if (printed != null && Math.abs(printed[0] - frame[0]) <= .2f * frame[1]
                && Math.abs(printed[1] - frame[1]) <= .1f * frame[1]) return true;
        // A rest can sit beside a dense chord and a diagonal slur. Read the same five
        // individually supported rules over a wider bilateral strip at the local slope.
        float gap = frame[1];
        float slope = (PrintedRestFrameEvidence.restFrame(staff, x + gap)[0]
                - PrintedRestFrameEvidence.restFrame(staff, x - gap)[0]) / (2 * gap);
        int center = Math.round(x), radius = Math.round(6.5f * gap),
                exclusion = Math.round(gap), band = Math.max(1, Math.round(gap * .25f)),
                flank = Math.max(2, Math.round(gap * .3f));
        for (int line = 0; line < 5; line++)
            if (!StaffPitchRasterEvidence.printedRuleOnBothSides(gray, width, height, x,
                    center, center, frame[0] - line * gap, slope, center - radius, center + radius,
                    exclusion, band, flank, 190)) return false;
        return true;
    }

    private static float repeatedUpperChordAfter(ScoreRestEvent rest, MeasureRegion bar, Staff upper,
            List<ScoreNoteEvent> notes, int width, int height) {
        float first = Float.POSITIVE_INFINITY;
        for (var note : notes) {
            if (note.measureIndex() != rest.measureIndex() || note.staffIndex() != 0
                    || note.staffCount() != 2 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.positionInMeasure() < rest.positionInMeasure() + .035f) continue;
            first = Math.min(first, note.positionInMeasure());
        }
        float offset = first - rest.positionInMeasure();
        if (offset < .075f || offset > .22f) return Float.NaN;
        var steps = new java.util.HashSet<Integer>();
        for (var note : notes) {
            if (note.measureIndex() != rest.measureIndex() || note.staffIndex() != 0 || note.staffCount() != 2
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.beamCount() != 0
                    || note.unbeamedDurationBeats() != 1 || note.augmentationDots() != 0
                    || Math.abs(note.positionInMeasure() - first) > .018f) continue;
            float x = width * (bar.left() + note.positionInMeasure() * (bar.right() - bar.left()));
            float[] frame = PrintedRestFrameEvidence.restFrame(upper, x);
            float dy = (note.pageY() * height - frame[0]) / frame[1];
            if (dy >= -1 && dy <= .7f) steps.add(note.staffStep());
        }
        return steps.size() >= 2 ? first : Float.NaN;
    }

    private static boolean heldBassBeforeUpperChord(ScoreRestEvent rest, float chord, List<ScoreNoteEvent> notes) {
        var pitches = new java.util.HashSet<Integer>();
        for (var note : notes) {
            if (note.measureIndex() != rest.measureIndex() || note.staffIndex() != 1 || note.staffCount() != 2
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            float offset = note.positionInMeasure() - rest.positionInMeasure();
            if (offset >= -.085f && offset <= .065f && note.beamCount() == 0
                    && note.unbeamedDurationBeats() >= 3.75f && note.stemDirection() == 0) {
                pitches.add(note.staffStep());
            } else if (offset >= -.015f && note.positionInMeasure() <= chord + .025f) return false;
        }
        return pitches.size() >= 2;
    }

    private static boolean sharedEighthBody(ScoreRestEvent a, ScoreRestEvent b) {
        if (a.measureIndex() != b.measureIndex() || a.staffCount() != 2 || b.staffCount() != 2
                || a.staffIndex() == b.staffIndex() || a.durationBeats() != .5 || b.durationBeats() != .5
                || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .002f) return false;
        float height = Math.min(a.pageHeight(), b.pageHeight());
        return Math.abs(a.pageY() - b.pageY()) < .10f * height
                && Math.abs(a.pageHeight() - b.pageHeight()) < .12f * height;
    }

    private static boolean beamedBassUnder(ScoreRestEvent rest, List<ScoreNoteEvent> bass) {
        if (bass.size() < 6) return false;
        boolean aligned = false;
        float[] attacks = new float[6];
        int count = 0;
        for (var note : bass) {
            if (note.beamCount() < 1 || note.unbeamedDurationBeats() > 0) return false;
            if (note.beamCount() < 2 || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
            float x = note.positionInMeasure();
            if (Math.abs(x - rest.positionInMeasure()) < .025f
                    && note.pageY() > rest.pageY() + rest.pageHeight()) aligned = true;
            // Stacked and slightly displaced chord heads count as one attack.
            if (count == attacks.length) continue;
            int i = 0;
            while (i < count && Math.abs(attacks[i] - x) >= .018f) i++;
            if (i == count) attacks[count++] = x;
        }
        return aligned && count == attacks.length;
    }

    static Detection detectWithDotsRecovery(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            List<ScoreNoteEvent> classificationNotes,
            FaintRecovery recovery) {
        var counter = ClosedCounterRestInvocation.open(gray, width, height, notes);
        List<Staff> originalFrames = staffs;
        staffs = PrintedRestFrameEvidence.printedRestFrames(gray, width, height, staffs);
        Detection baseline =
                detectWithDotsReleased(
                        gray, width, height, measures, staffs, notes, recovery, counter);
        List<ScoreRestEvent> combined = new ArrayList<>(baseline.rests());
        List<RestDot> dots = new ArrayList<>(baseline.dots());
        Detection additional =
                PolyphonicHalfRests.detectWithDots(gray, width, height, measures, staffs, notes);
        var candidates = new ArrayList<>(additional.rests());
        var candidateDots = new ArrayList<>(additional.dots());
        for (var staff : staffs)
            if (staff.pitchTrack() != null) {
                var curved =
                        detectOnPrintedStaff(
                                gray, width, height, measures, staff, notes, false, true, true);
                candidates.addAll(curved.rests());
                candidateDots.addAll(curved.dots());
            }
        for (var rest : candidates) {
            boolean duplicate =
                    combined.stream()
                            .anyMatch(
                                    old ->
                                            old.measureIndex() == rest.measureIndex()
                                                    && old.staffIndex() == rest.staffIndex()
                                                    && old.staffCount() == rest.staffCount()
                                                    && Math.abs(
                                                                    old.positionInMeasure()
                                                                            - rest
                                                                                    .positionInMeasure())
                                                            < .025f
                                                    && Math.abs(old.pageY() - rest.pageY())
                                                            < Math.max(
                                                                    .001f,
                                                                    Math.max(
                                                                            old.pageHeight(),
                                                                            rest.pageHeight())));
            if (!duplicate) {
                combined.add(rest);
                for (var dot : candidateDots) if (dot.rest().equals(rest)) dots.add(dot);
            }
        }
        Detection strong =
                ClassifiedWholeRests.apply(
                        collected(combined, dots),
                        gray,
                        width,
                        height,
                        measures,
                        staffs,
                        classificationNotes);
        Detection current = addSupportedCore(strong, gray, width, height, measures, staffs, notes);
        current =
                addOriginalFrameRests(
                        current,
                        gray,
                        width,
                        height,
                        measures,
                        originalFrames,
                        staffs,
                        notes,
                        counter);
        Detection complete =
                RawBeamedTwoBulbRests.add(current, gray, width, height, measures, staffs, notes);
        complete = RawBeamedTwoBulbRests.addDottedNoteRests(complete, gray, width, height, measures, staffs, notes);
        Detection legacy =
                recovery == null
                        ? complete
                        : recovery.finishEighth(recovery.finish(complete), staffs);
        return counter == null ? legacy : counter.finish(legacy);
    }

    /** A supported original frame remains a valid glyph view after quantized rule snapping. */
    private static Detection addOriginalFrameRests(
            Detection current,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> original,
            List<Staff> snapped,
            List<ScoreNoteEvent> notes) {
        return addOriginalFrameRests(
                current, gray, width, height, measures, original, snapped, notes, null);
    }

    private static Detection addOriginalFrameRests(
            Detection current,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> original,
            List<Staff> snapped,
            List<ScoreNoteEvent> notes,
            ClosedCounterRestInvocation counter) {
        if (original == null
                || snapped == null
                || original.size() != snapped.size()
                || original.size() > 64) return current;
        var contrastCache = new FrameContrastCache(gray, width, height);
        var rejected = new java.util.HashSet<ScoreRestEvent>();
        List<ScoreRestEvent> rests = new ArrayList<>();
        List<RestDot> dots = new ArrayList<>();
        for (int i = 0; i < original.size(); i++) {
            Staff frame = original.get(i), mapped = snapped.get(i);
            if (frame == null
                    || mapped == null
                    || frame.pitchTrack() != null
                    || frame.equals(mapped)
                    || !OriginalRestFrameRules.supported(
                            gray, width, height, frame.top(), frame.bottom(), frame.gap()))
                continue;
            Detection found =
                    detectWithDotsReleased(
                            gray, width, height, measures, List.of(frame), notes, null, counter, contrastCache);
            rests.addAll(found.rests());
            dots.addAll(found.dots());
            for (var rest : found.rests()) {
                if (rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != 1) continue;
                var region = measures.get(rest.measureIndex());
                float y = rest.pageY() * height;
                float ownerDistance = Math.max(frame.top() - y, y - frame.bottom()) / frame.gap();
                for (var old : current.rests()) {
                    if (old.measureIndex() != rest.measureIndex()
                            || old.staffCount() != rest.staffCount()
                            || Math.abs(old.staffIndex() - rest.staffIndex()) != 1
                            || old.kind() != rest.kind()
                            || old.durationBeats() != rest.durationBeats()
                            || Math.abs(old.pageHeight() - rest.pageHeight()) * height > 1
                            || Math.abs(old.pageY() - rest.pageY()) * height > 1
                            || Math.abs(old.positionInMeasure() - rest.positionInMeasure())
                                    * (region.right() - region.left()) * width > 1) continue;
                    for (var other : original) {
                        if (other == null || other.index() != old.staffIndex()
                                || other.count() != old.staffCount()
                                || other.top() / height < region.top()
                                || other.bottom() / height > region.bottom()) continue;
                        float distance = Math.max(other.top() - y, y - other.bottom()) / other.gap();
                        if (ownerDistance + .65f < distance) rejected.add(old);
                    }
                }
            }
        }
        if (!rejected.isEmpty())
            current = new Detection(
                    current.rests().stream().filter(rest -> !rejected.contains(rest)).toList(),
                    current.dots().stream().filter(dot -> !rejected.contains(dot.rest())).toList());
        return mergeSupportedCore(current, collected(rests, dots));
    }

    /** Merge only after all released detector phases; no new proposal can replace a released rest. */
    private static Detection addSupportedCore(
            Detection strong,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes) {
        if (gray == null
                || (long) width * height != gray.length
                || width < 3
                || height < 3
                || width > 8192
                || height > 16384
                || measures == null
                || staffs == null
                || notes == null
                || staffs.size() > 64) return strong;
        List<ScoreRestEvent> pending = new ArrayList<>();
        List<RestDot> dots = new ArrayList<>();
        for (Staff staff : staffs) {
            if (staff == null
                    || !Float.isFinite(staff.gap())
                    || staff.gap() < 4
                    || staff.gap() > 64) continue;
            Detection found =
                    staff.pitchTrack() == null
                            ? PrintedRestFrameEvidence.supportedCoreFlat(gray, width, height, measures, staff, notes)
                            : detectOnPrintedStaff(
                                    gray, width, height, measures, staff, notes, false, false,
                                    false, true);
            pending.addAll(found.rests());
            dots.addAll(found.dots());
        }
        return mergeSupportedCore(strong, collected(pending, dots));
    }

    private static Detection mergeSupportedCore(Detection strong, Detection extra) {
        if (extra.rests().isEmpty()) return strong;
        var byMeasure = restsByMeasure(strong.rests());
        var extraDots = dotsByRest(extra.dots());
        List<ScoreRestEvent> rests = null;
        List<RestDot> dots = null;
        for (ScoreRestEvent rest : extra.rests()) {
            var measure = byMeasure.computeIfAbsent(
                    rest.measureIndex(), ignored -> new ArrayList<>());
            if (firstRecoveryMatch(measure, rest, .001f) != null) continue;
            if (rests == null) {
                rests = new ArrayList<>(strong.rests());
                dots = new ArrayList<>(strong.dots());
            }
            // Stable insertion never sorts or reconstructs the released records, including
            // intentional voices.
            int at = 0;
            while (at < rests.size()
                    && (rests.get(at).measureIndex() < rest.measureIndex()
                            || rests.get(at).measureIndex() == rest.measureIndex()
                                    && rests.get(at).positionInMeasure()
                                            <= rest.positionInMeasure())) at++;
            rests.add(at, rest);
            measure.add(rest);
            dots.addAll(extraDots.getOrDefault(rest, List.of()));
        }
        return rests == null ? strong : new Detection(List.copyOf(rests), List.copyOf(dots));
    }

    private static Detection detectWithDotsReleased(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes) {
        return detectWithDotsReleased(gray, width, height, measures, staffs, notes, null);
    }

    private static Detection detectWithDotsReleased(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            FaintRecovery recovery) {
        return detectWithDotsReleased(gray, width, height, measures, staffs, notes, recovery, null);
    }

    private static Detection detectWithDotsReleased(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            FaintRecovery recovery,
            ClosedCounterRestInvocation counter) {
        return detectWithDotsReleased(gray, width, height, measures, staffs, notes, recovery, counter, null);
    }

    private static Detection detectWithDotsReleased(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            FaintRecovery recovery,
            ClosedCounterRestInvocation counter,
            FrameContrastCache contrastCache) {
        Detection baseline =
                detectWithDotsStandard(
                        gray, width, height, measures, staffs, notes, recovery, counter, contrastCache);
        Detection contact =
                BeamedHeadQuarterRests.detectWithDots(gray, width, height, measures, staffs, notes);
        List<ScoreRestEvent> candidates = new ArrayList<>(contact.rests());
        List<RestDot> candidateDots = new ArrayList<>(contact.dots());
        for (Staff staff : staffs)
            if (staff.pitchTrack() != null) {
                Detection curved =
                        detectOnPrintedStaff(
                                gray, width, height, measures, staff, notes, false, true);
                candidates.addAll(curved.rests());
                candidateDots.addAll(curved.dots());
            }
        if (candidates.isEmpty()) return collected(baseline.rests(), baseline.dots());
        var byMeasure = restsByMeasure(baseline.rests());
        var dotsByCandidate = dotsByRest(candidateDots);
        List<ScoreRestEvent> combined = new ArrayList<>(baseline.rests());
        List<RestDot> dots = new ArrayList<>(baseline.dots());
        for (ScoreRestEvent rest : candidates) {
            var measure = byMeasure.getOrDefault(rest.measureIndex(), List.of());
            if (firstRecoveryMatch(measure, rest, .001f) == null) {
                combined.add(rest);
                dots.addAll(dotsByCandidate.getOrDefault(rest, List.of()));
            }
        }
        return collected(combined, dots);
    }

    private static Detection detectWithDotsStandard(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes) {
        return detectWithDotsStandard(gray, width, height, measures, staffs, notes, null);
    }

    private static Detection detectWithDotsStandard(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            FaintRecovery recovery) {
        return detectWithDotsStandard(gray, width, height, measures, staffs, notes, recovery, null);
    }

    private static Detection detectWithDotsStandard(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            FaintRecovery recovery,
            ClosedCounterRestInvocation counter) {
        return detectWithDotsStandard(gray, width, height, measures, staffs, notes, recovery, counter, null);
    }

    private static Detection detectWithDotsStandard(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            FaintRecovery recovery,
            ClosedCounterRestInvocation counter,
            FrameContrastCache contrastCache) {
        Detection original =
                detectWithDots(
                        gray, width, height, measures, staffs, notes, true, false, null, recovery,
                        null, counter);
        var joined = CompoundShortRestEvidence.joinedEighthRests(gray, width, height, measures, staffs, notes);
        joined.addAll(CompoundShortRestEvidence.independentUpQuarterRests(gray, width, height, measures, staffs, notes));
        joined.addAll(CompoundShortRestEvidence.independentDownQuarterContacts(gray, width, height, measures, staffs, notes));
        if (!joined.isEmpty()) {
            var combined = new ArrayList<>(original.rests());
            combined.addAll(joined);
            original = collected(combined, original.dots());
        }
        float gap = medianStaffGap(staffs);
        var contrast = staffs.isEmpty()
                ? new ContrastViews(gray, gray)
                : contrastCache == null
                        ? contrastedRestInk(gray, width, height, gap)
                        : contrastCache.view(gap);
        byte[] contrasted = contrast.ordinary();
        Detection stable;
        List<ScoreRestEvent> rests;
        List<RestDot> dots;
        if (contrasted != gray) {
            var contrastedNotes =
                    RestFigureOrigins.photometricView(notes, gray, contrasted, width, height);
            Detection additional =
                    detectWithDots(
                                contrasted,
                                width,
                                height,
                                measures,
                                staffs,
                                contrastedNotes,
                                true,
                                false,
                                null,
                                null,
                                null,
                                counter);
            rests = new ArrayList<>(original.rests());
            rests.addAll(additional.rests());
            dots = new ArrayList<>(original.dots());
            dots.addAll(additional.dots());
            stable = collected(rests, dots);
        } else {
            stable = collected(original.rests(), original.dots());
        }
        var paperEstimate = RestPaperTone.estimate(gray, width, height, gap);
        if (paperEstimate != null) {
            byte[] paper = paperEstimate.normalize(340f);
            var paperNotes = RestFigureOrigins.photometricView(notes, gray, paper, width, height);
            Detection isolated =
                    detectWithDots(
                            paper,
                            width,
                            height,
                            measures,
                            staffs,
                            paperNotes,
                            true,
                            false,
                            null,
                            null,
                            null,
                            counter);
            List<ScoreRestEvent> complete = new ArrayList<>(isolated.rests());
            List<RestDot> completeDots = new ArrayList<>(isolated.dots());
            java.util.Set<ScoreRestEvent> localSeeds = new java.util.HashSet<>();
            for (var body : QuarterRestLocalBody.find(paper, gray, width, height, staffs)) {
                List<ScoreRestEvent> local = new ArrayList<>();
                List<RestDot> localDots = new ArrayList<>();
                inspect(
                        paper,
                        width,
                        height,
                        measures,
                        paperNotes,
                        body.staff(),
                        body.top(),
                        body.bottom(),
                        new boolean[body.bottom() - body.top() + 1],
                        body.left(),
                        body.right(),
                        local,
                        localDots,
                        true,
                        false,
                        false,
                        false,
                        false,
                        true,
                        false,
                        (body.staff().top() + body.staff().bottom()) * .5f / height,
                        false);
                for (ScoreRestEvent rest : local)
                    if (seededOrdinaryRest(
                            gray, width, height, measures, List.of(body.staff()), rest)) {
                        complete.add(rest);
                        localSeeds.add(rest);
                        for (RestDot dot : localDots)
                            if (dot.rest().equals(rest)) completeDots.add(dot);
                    }
            }
            isolated = new Detection(complete, completeDots);
            rests = new ArrayList<>(stable.rests());
            dots = new ArrayList<>(stable.dots());
            var byMeasure = restsByMeasure(rests);
            var isolatedDots = dotsByRest(isolated.dots());
            for (ScoreRestEvent rest : isolated.rests()) {
                if (!seededOrdinaryRest(gray, width, height, measures, staffs, rest)
                        && !localSeeds.contains(rest)) continue;
                if (FlaggedRestContourEvidence.continuedRecoveredTail(paper, width, height, measures, staffs, rest)) continue;
                var measure = byMeasure.computeIfAbsent(
                        rest.measureIndex(), ignored -> new ArrayList<>());
                if (firstRecoveryMatch(measure, rest, Float.NEGATIVE_INFINITY) != null) continue;
                measure.add(rest);
                rests.add(rest);
                dots.addAll(isolatedDots.getOrDefault(rest, List.of()));
            }
            stable = collected(rests, dots);
        }
        if (paperEstimate != null) {
            for (float paperLevel : new float[] {220, 230, 250}) {
                byte[] ordinaryPaper = paperEstimate.normalize(paperLevel);
                var ordinaryNotes =
                        RestFigureOrigins.photometricView(
                                notes, gray, ordinaryPaper, width, height);
                Detection ordinary =
                        detectWithDots(
                                ordinaryPaper,
                                width,
                                height,
                                measures,
                                staffs,
                                ordinaryNotes,
                                true,
                                false,
                                null,
                                null,
                                null,
                                counter);
                rests = new ArrayList<>(stable.rests());
                dots = new ArrayList<>(stable.dots());
                var ordinaryDots = dotsByRest(ordinary.dots());
                for (ScoreRestEvent rest : ordinary.rests()) {
                    // Only a complete body in its printed ordinary phase can add silence.
                    // Keep the detector's note/flag owners and reject a continuing shaft.
                    if (!ordinaryPrintedBody(width, height, measures, staffs, rest)
                            || !seededOrdinaryRest(
                                    ordinaryPaper, width, height, measures, staffs, rest)
                            || FlaggedRestContourEvidence.continuedRecoveredTail(
                                    ordinaryPaper, width, height, measures, staffs, rest)) continue;
                    rests.add(rest);
                    dots.addAll(ordinaryDots.getOrDefault(rest, List.of()));
                }
                if (paperLevel == 220)
                    rests.addAll(
                            shadedHalfRests(
                                    ordinaryPaper,
                                    width,
                                    height,
                                    measures,
                                    staffs,
                                    ordinaryNotes,
                                    dots));
                stable = collected(rests, dots);
            }
        }
        byte[] faint = contrast.faint();
        if (faint == gray) return stable;
        var faintNotes = RestFigureOrigins.photometricView(notes, gray, faint, width, height);
        Detection recovered =
                detectWithDots(
                        faint,
                        width,
                        height,
                        measures,
                        staffs,
                        faintNotes,
                        true,
                        true,
                        null,
                        null,
                        null,
                        counter);
        rests = new ArrayList<>(stable.rests());
        dots = new ArrayList<>(stable.dots());
        var byMeasure = restsByMeasure(rests);
        var recoveredDots = dotsByRest(recovered.dots());
        for (ScoreRestEvent rest : recovered.rests()) {
            if (!seededOrdinaryRest(gray, width, height, measures, staffs, rest)) continue;
            var measure = byMeasure.computeIfAbsent(
                    rest.measureIndex(), ignored -> new ArrayList<>());
            ScoreRestEvent duplicate = firstRecoveryMatch(measure, rest, Float.NEGATIVE_INFINITY);
            if (duplicate != null) {
                // A dark lower contour can resemble two rest bulbs before the pale
                // zigzag is recovered. Prefer the proved full quarter only when it
                // encloses that shorter reading; adjacent rests retain their identity.
                if (!QuarterRestRasterEvidence.completeRecoveredQuarter(rest, duplicate)) continue;
                rests.remove(duplicate);
                measure.remove(duplicate);
                dots.removeIf(dot -> dot.rest().equals(duplicate));
            }
            measure.add(rest);
            rests.add(rest);
            dots.addAll(recoveredDots.getOrDefault(rest, List.of()));
        }
        return collected(rests, dots);
    }

    private static java.util.Map<Integer, List<ScoreRestEvent>> restsByMeasure(
            List<ScoreRestEvent> rests) {
        var index = new java.util.HashMap<Integer, List<ScoreRestEvent>>();
        for (ScoreRestEvent rest : rests)
            index.computeIfAbsent(rest.measureIndex(), ignored -> new ArrayList<>()).add(rest);
        return index;
    }

    private static ScoreRestEvent firstRecoveryMatch(
            List<ScoreRestEvent> measure, ScoreRestEvent rest, float minimumHeight) {
        for (ScoreRestEvent old : measure)
            if (old.staffIndex() == rest.staffIndex()
                    && old.staffCount() == rest.staffCount()
                    && Math.abs(old.positionInMeasure() - rest.positionInMeasure()) < .025f
                    && Math.abs(old.pageY() - rest.pageY())
                            < Math.max(minimumHeight, Math.max(old.pageHeight(), rest.pageHeight())))
                return old;
        return null;
    }

    private static java.util.Map<ScoreRestEvent, List<RestDot>> dotsByRest(List<RestDot> dots) {
        if (dots.isEmpty()) return java.util.Map.of();
        var index = new java.util.HashMap<ScoreRestEvent, List<RestDot>>();
        for (RestDot dot : dots)
            index.computeIfAbsent(dot.rest(), ignored -> new ArrayList<>()).add(dot);
        return index;
    }

    /**
     * A shaded sitting rectangle needs its whole body and five printed rules. Sample along the
     * existing track and keep the stricter note-column owner.
     */
    private static List<ScoreRestEvent> shadedHalfRests(
            byte[] paper,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            List<RestDot> restDots) {
        List<ScoreRestEvent> result = new ArrayList<>();
        for (Staff staff : staffs) {
            int start = -1;
            for (int x = 0; x <= width; x++) {
                if (x < width && shadedHalfRestColumn(paper, width, height, staff, x)) {
                    if (start < 0) start = x;
                    continue;
                }
                if (start < 0) continue;
                int left = start, right = x - 1;
                start = -1;
                float center = (left + right) * .5f;
                float[] frame = PrintedRestFrameEvidence.restFrame(staff, center);
                float gap = frame[1];
                int[] body = sittingRectangle(paper, width, height, staff, left, right, frame);
                if (body == null) continue;
                float centerX = center / width, printedCenter = (frame[0] - 2 * gap) / height;
                for (int m = 0; m < measures.size(); m++) {
                    MeasureRegion region = measures.get(m);
                    if (centerX <= region.left()
                            || centerX >= region.right()
                            || printedCenter <= region.top()
                            || printedCenter >= region.bottom()) continue;
                    if (m > 0 && region.equals(measures.get(m - 1))
                            || m + 1 < measures.size() && region.equals(measures.get(m + 1))) break;
                    boolean owned = false;
                    for (ScoreNoteEvent note : notes)
                        if (note.measureIndex() == m
                                && note.staffIndex() == staff.index()
                                && note.staffCount() == staff.count()) {
                            float noteX =
                                    (region.left()
                                                    + note.positionInMeasure()
                                                            * (region.right() - region.left()))
                                            * width;
                            if (noteX >= left - gap * .65f && noteX <= right + gap * .65f) {
                                owned = true;
                                break;
                            }
                        }
                    if (!owned) {
                        Staff local =
                                new Staff(
                                        frame[0] - 4 * gap,
                                        frame[0],
                                        gap,
                                        staff.index(),
                                        staff.count());
                        List<InkDot> augmentation =
                                PrintedRestDotEvidence.augmentationDots(
                                        paper, width, height, local, right, region, notes, m);
                        ScoreRestEvent rest =
                                new ScoreRestEvent(
                                        m,
                                        (centerX - region.left())
                                                / (region.right() - region.left()),
                                        (body[0] + body[1]) * .5f / height,
                                        (body[1] - body[0] + 1f) / height,
                                        staff.index(),
                                        staff.count(),
                                        augmentation.size() == 2
                                                ? 3.5
                                                : augmentation.size() == 1 ? 3 : 2);
                        result.add(rest);
                        for (InkDot dot : augmentation)
                            restDots.add(new RestDot(dot.x(), dot.y(), rest));
                    }
                    break;
                }
            }
        }
        return result;
    }

    private static boolean shadedHalfRestColumn(
            byte[] paper, int width, int height, Staff staff, int x) {
        float bottom = staff.bottom(), gap = staff.gap();
        if (staff.pitchTrack() != null) {
            float[] frame = staff.pitchTrack().at(x);
            bottom = frame[0];
            gap = frame[1];
        }
        if (!Float.isFinite(bottom) || !Float.isFinite(gap) || gap < 4 || gap > height * .25f)
            return false;
        float middle = bottom - 2 * gap;
        int first = Math.max(0, Math.round(middle - gap * .55f));
        int last = Math.min(height - 1, Math.round(middle - gap * .30f));
        int needed = Math.max(3, Math.round(gap * .2f));
        for (int y = first, pixel = first * width + x;
                needed <= last - y + 1; y++, pixel += width)
            if ((paper[pixel] & 255) < 170 && --needed == 0) return true;
        return false;
    }

    private record RestRectangleInk(
            byte[] gray, int width, int height, float bottom, float flatBottom,
            int firstColumn, float[] sourceBottoms) {
        private float sourceBottom(int x) {
            return sourceBottoms == null ? flatBottom : sourceBottoms[x - firstColumn];
        }

        private int pixel(int x, int y, float sourceBottom) {
            int sourceY = Math.round(y + sourceBottom - bottom);
            return sourceY < 0 || sourceY >= height ? 255 : gray[sourceY * width + x] & 255;
        }

        int rowInk(int left, int right, int y) {
            int count = 0;
            for (int x = left; x <= right; x++)
                if (pixel(x, y, sourceBottom(x)) < 170) count++;
            return count;
        }

        boolean supportsRule(int y, int contrast, int first, int last, int needed) {
            for (int x = first; needed <= last - x + 1; x++) {
                float source = sourceBottom(x);
                int ink = pixel(x, y, source);
                if (ink <= 225
                        && pixel(x, y - contrast, source) >= ink + 12
                        && pixel(x, y + contrast, source) >= ink + 12
                        && --needed == 0) return true;
            }
            return false;
        }
    }

    private static int[] sittingRectangle(
            byte[] gray, int width, int height, Staff staff, int left, int right, float[] frame) {
        float bottom = frame[0], gap = frame[1];
        int bodyWidth = right - left + 1;
        if (!Float.isFinite(bottom)
                || !Float.isFinite(gap)
                || gap < 4
                || gap > height * .25f
                || bodyWidth < gap * .7f
                || bodyWidth > gap * 1.6f) return null;
        int reach = Math.max(4, Math.round(gap * 2)), margin = Math.max(2, Math.round(gap * .25f));
        if (left - reach < 0 || right + reach >= width) return null;
        int firstColumn = left - reach;
        float[] sourceBottoms = null;
        if (staff.pitchTrack() != null) {
            sourceBottoms = new float[right + reach - firstColumn + 1];
            for (int i = 0; i < sourceBottoms.length; i++)
                sourceBottoms[i] = staff.pitchTrack().at(firstColumn + i)[0];
        }
        var ink = new RestRectangleInk(
                gray, width, height, bottom, staff.bottom(), firstColumn, sourceBottoms);
        int contrast = Math.max(2, Math.round(gap * .32f)),
                search = Math.max(1, Math.round(gap * .15f));
        int needed = (int) Math.ceil((reach - margin) * .5f);
        for (int line = 0; line < 5; line++) {
            int expected = Math.round(bottom - (4 - line) * gap);
            boolean supported = false;
            for (int y = expected - search; y <= expected + search && !supported; y++) {
                supported = ink.supportsRule(y, contrast, left - reach, left - margin - 1, needed)
                        && ink.supportsRule(y, contrast, right + margin + 1, right + reach, needed);
            }
            if (!supported) return null;
        }
        int rule = Math.round(bottom - 2 * gap), first = rule - 1;
        while (first >= 0
                && rule - first <= gap * .7f
                && ink.rowInk(left, right, first) >= bodyWidth * .8f) first--;
        first++;
        int rows = rule - first;
        if (rows < Math.max(3, Math.round(gap * .25f))
                || rows > gap * .65f
                || ink.rowInk(left, right, first - 1) > bodyWidth * .8f
                || ink.rowInk(left, right, first - 2) > bodyWidth * .25f) return null;
        int ruleEdge = Math.max(2, Math.round(gap * .2f));
        for (int y = first; y < rule - ruleEdge; y++)
            if (ink.rowInk(left - margin, left - 1, y) > 1
                    || ink.rowInk(right + 1, right + margin, y) > 1) return null;
        int outside = 0, outsideLimit = Math.max(2, Math.round(gap * .2f));
        int outsideEnd = Math.round(bottom + gap * .3f);
        for (int y = Math.round(bottom - 4 * gap + gap * .15f); y <= outsideEnd; y++) {
            if (y >= first - 1 && y < rule) continue;
            float nearest = bottom + Math.round((y - bottom) / gap) * gap;
            if (Math.abs(y - nearest) <= ruleEdge) continue;
            outside += ink.rowInk(left, right, y);
            if (outside > outsideLimit) return null;
        }
        return new int[] {first, rule - 1};
    }

    /** A terminal quarter rest can disappear where its shallow tail meets a sloping rule. */
    static List<ScoreRestEvent> recoverClosingQuarterRests(List<ScoreRestEvent> existing,
            List<ScoreNoteEvent> notes, List<MeasureRegion> bars, List<Staff> staffs,
            byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        existing = EnsembleRestShapes.recover(existing, notes, bars, staffs, labels, prepared, width, height);
        existing = ReflectedQuarterRests.recover(existing, notes, bars, prepared, original, width, height);
        if (prepared == null || original == null || prepared == original || labels == null
                || prepared.length != (long) width * height || original.length != prepared.length
                || labels.length != prepared.length) return existing;
        existing = StaffRestSilhouette.repeatedQuarters(existing, notes, bars, prepared, original, width, height);
        var first = new ScoreNoteEvent[bars.size()];
        var last = new ScoreNoteEvent[bars.size()];
        var attacks = new int[bars.size()];
        var displaced = new boolean[bars.size()];
        var chord = new boolean[bars.size()];
        var trailing = new ScoreRestEvent[bars.size()];
        for (var note : notes) {
            int m = note.measureIndex();
            if (m >= 0 && m < bars.size() && (note.staffCount() != 1 || note.crossStaffBeam()
                    || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0
                    || note.tupletDivisor() != 1 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || (note.articulations() & NoteOrnament.GRACE) != 0)) displaced[m] = true;
            if (m < 0 || m >= bars.size() || note.staffCount() != 1 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
            attacks[m]++;
            if (attacks[m] == 3 && last[m] != null && first[m] != null)
                chord[m] = Math.abs(last[m].positionInMeasure()-note.positionInMeasure())
                                <= ScoreNoteTiming.SAME_ONSET_POSITION
                        && last[m].positionInMeasure()-first[m].positionInMeasure() > .15f
                        && last[m].staffStep() != note.staffStep()
                        && last[m].beamCount() == 0 && last[m].augmentationDots() == 0
                        && last[m].unbeamedDurationBeats() == 1 && note.unbeamedDurationBeats() == 1
                        && last[m].stemDirection()*note.stemDirection() >= 0;
            if (first[m] == null || note.positionInMeasure() < first[m].positionInMeasure()) first[m] = note;
            if (last[m] == null || note.positionInMeasure() > last[m].positionInMeasure()) last[m] = note;
        }
        for (var rest : existing) {
            int m = rest.measureIndex();
            if (m >= 0 && m < bars.size() && rest.staffCount() == 1
                    && (trailing[m] == null || rest.positionInMeasure() > trailing[m].positionInMeasure()))
                trailing[m] = rest;
        }
        List<ScoreRestEvent> added = null;
        for (int m = 0; m < bars.size(); m++) {
            var tail = last[m];
            if (attacks[m] == 2 && trailing[m] == null && tail.beamCount() == 1
                    && tail.positionInMeasure() <= .28f) {
                var pair = StaffRestSilhouette.trailingPair(notes, m, bars.get(m), labels, prepared, original, width, height);
                if (!pair.isEmpty()) {
                    if (added == null) added = new ArrayList<>(existing);
                    added.addAll(pair);
                }
            }
            if (tail == null || tail.beamCount() != 0 || tail.augmentationDots() != 0
                    || tail.tupletDivisor() != 1 || tail.unbeamedDurationBeats() != 1) continue;
            var closing = trailing[m];
            float lastRest = closing == null ? 0 : closing.positionInMeasure();
            boolean terminal = attacks[m] >= 3 && tail.positionInMeasure() >= .50f
                    && tail.positionInMeasure() < .90f && tail.positionInMeasure() > lastRest;
            boolean beforeHalf = attacks[m] == 2 && closingQuarterBeforeHalf(existing, m, first[m], tail, closing);
            boolean afterChord = attacks[m] == 3 && chord[m] && !displaced[m] && closing == null
                    && tail.positionInMeasure() >= .42f && tail.positionInMeasure() <= .70f;
            if (!terminal && !beforeHalf && !afterChord) continue;
            var bar = bars.get(m);
            float attackX = (bar.left() + tail.positionInMeasure() * (bar.right() - bar.left())) * width;
            for (var staff : staffs) {
                if (staff.count() != 1 || staff.index() != tail.staffIndex()) continue;
                float middle = (staff.top() + staff.bottom()) * .5f;
                if (middle < bar.top() * height || middle > bar.bottom() * height) continue;
                float endX = beforeHalf
                        ? (bar.left() + lastRest * (bar.right() - bar.left())) * width - staff.gap() * .30f
                        : bar.right() * width;
                var rest = terminal || beforeHalf ? terminalQuarterRest(labels, prepared, original, width, height,
                        staff, bar, m, attackX, endX, false) : null;
                if (rest == null && afterChord) {
                    var frame = PrintedRestFrameEvidence.restFrame(staff, attackX);
                    rest = StaffRestSilhouette.quarterAfterChord(labels, prepared, original, width, height,
                            bar, m, attackX, endX, frame[0], frame[1]);
                }
                if (rest == null) continue;
                if (added == null) added = new ArrayList<>(existing);
                added.add(rest);
                break;
            }
        }
        return added == null ? existing : List.copyOf(added);
    }

    /** A closed cross-staff triplet can obscure a quarter rest opposite the last upper octave. */
    static List<ScoreRestEvent> recoverOpposedClosingQuarter(List<ScoreRestEvent> existing,
            List<ScoreNoteEvent> notes, List<MeasureRegion> bars, List<Staff> staffs,
            byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        if (prepared == null || original == null || prepared == original || labels == null
                || prepared.length != (long) width * height || original.length != prepared.length
                || labels.length != prepared.length) return existing;
        var crossed = new java.util.HashMap<Integer, List<ScoreNoteEvent>>();
        for (var note : notes)
            if (note.staffCount() == 2 && note.crossStaffBeam() && note.beamCount() == 1
                    && note.tupletDivisor() == 3 && note.tupletNormalNotes() == 2)
                crossed.computeIfAbsent(note.measureIndex(), ignored -> new ArrayList<>(6)).add(note);
        List<ScoreRestEvent> restored = null;
        for (var entry : crossed.entrySet()) {
            int m = entry.getKey();
            if (m < 1 || m >= bars.size() || !crossedOctaveColumns(entry.getValue())) continue;
            var bar = bars.get(m);
            var preceding = bars.get(m - 1);
            if (!WrittenThreeBeatSpans.sameRow(preceding, bar)) continue;
            float span = (bar.right() - bar.left()) * width;
            for (var staff : staffs) {
                float gap = staff.gap();
                if (staff.index() != 1 || staff.count() != 2 || gap < 12 || gap > 25
                        || span < gap * 10 || span > gap * 24
                        || (staff.top() + staff.bottom()) * .5f / height < bar.top()
                        || (staff.top() + staff.bottom()) * .5f / height > bar.bottom()) continue;
                float tolerance = gap * .65f / span;
                float x = terminalUpperOctave(notes, m, entry.getValue().get(5).positionInMeasure(), tolerance);
                if (!Float.isFinite(x)) continue;
                boolean occupied = false;
                ScoreRestEvent exemplar = null;
                for (var rest : existing) {
                    if (rest.staffIndex() != 1 || rest.staffCount() != 2) continue;
                    if (rest.measureIndex() == m && Math.abs(rest.positionInMeasure() - x) <= tolerance)
                        occupied = true;
                    if (rest.measureIndex() != m - 1 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                            || rest.durationBeats() != 1 || rest.positionInMeasure() < .68f
                            || rest.positionInMeasure() > .88f) continue;
                    if (exemplar != null) {
                        occupied = true;
                        break;
                    }
                    exemplar = rest;
                }
                if (occupied || exemplar == null) continue;
                float sourceX = (preceding.left() + exemplar.positionInMeasure()
                        * (preceding.right() - preceding.left())) * width;
                float target = bar.left() * width + x * span;
                var matched = opposedQuarterInk(labels, prepared, original, width, height,
                        sourceX, exemplar.pageY() * height, target, staff);
                if (matched == null) continue;
                if (restored == null) restored = new ArrayList<>(existing);
                restored.add(new ScoreRestEvent(m, (matched[0] - bar.left() * width) / span,
                        matched[1] / height, matched[2] / height, 1, 2, 1));
                break;
            }
        }
        if (restored == null) return existing;
        restored.sort(java.util.Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure).thenComparingInt(ScoreRestEvent::staffIndex));
        return List.copyOf(restored);
    }

    private static boolean crossedOctaveColumns(List<ScoreNoteEvent> group) {
        if (group.size() != 6) return false;
        group.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (int i = 0; i < 6; i += 2) {
            var a = group.get(i);
            var b = group.get(i + 1);
            int staff = i == 2 ? 0 : 1;
            int stem = i == 2 ? -1 : 1;
            if (a.staffIndex() != staff || b.staffIndex() != staff || a.stemDirection() != stem
                    || b.stemDirection() != stem || Math.abs(a.staffStep() - b.staffStep()) != 7
                    || b.positionInMeasure() - a.positionInMeasure() > .018f
                    || i > 0 && a.positionInMeasure() - group.get(i - 1).positionInMeasure() < .08f)
                return false;
        }
        return true;
    }

    /** The last two written notes form a bare octave on the upper staff. */
    private static float terminalUpperOctave(List<ScoreNoteEvent> notes, int measure, float previous,
            float tolerance) {
        ScoreNoteEvent first = null;
        ScoreNoteEvent second = null;
        for (var note : notes) {
            if (note.measureIndex() != measure || note.positionInMeasure() < previous + .055f) continue;
            if (note.staffIndex() != 0 || note.staffCount() != 2 || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || note.beamCount() != 0 || note.unbeamedDurationBeats() != 1 || note.augmentationDots() != 0
                    || note.crossStaffBeam() || note.tupletDivisor() != 1 || note.tiedFromPrevious()
                    || (note.articulations() & NoteOrnament.GRACE) != 0 || second != null) return Float.NaN;
            if (first == null) first = note;
            else second = note;
        }
        if (second == null || Math.abs(first.staffStep() - second.staffStep()) != 7
                || Math.abs(first.positionInMeasure() - second.positionInMeasure()) > tolerance) return Float.NaN;
        float x = (first.positionInMeasure() + second.positionInMeasure()) * .5f;
        return x >= .72f && x <= .86f ? x : Float.NaN;
    }

    /** Compare phase-aligned source ink, omitting the printed staff lines in each plane. */
    private static float[] opposedQuarterInk(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            float sourceX, float sourceY, float targetX, Staff staff) {
        var source = PrintedRestFrameEvidence.restFrame(staff, sourceX);
        var target = PrintedRestFrameEvidence.restFrame(staff, targetX);
        float gap = target[1];
        if (Math.abs(source[1] - gap) > gap * .10f) return null;
        var pa = PrintedDirectionStaff.printedRules(gray, width, height, sourceX, source[0], source[1]);
        var pb = PrintedDirectionStaff.printedRules(gray, width, height, targetX, target[0], gap);
        var ra = PrintedDirectionStaff.printedRules(raw, width, height, sourceX, source[0], source[1]);
        var rb = PrintedDirectionStaff.printedRules(raw, width, height, targetX, target[0], gap);
        if (pa == null || pb == null || ra == null || rb == null
                || Math.abs(pa[0] - ra[0]) > gap * .15f || Math.abs(pb[0] - rb[0]) > gap * .15f
                || Math.abs(pa[1] - ra[1]) > gap * .08f || Math.abs(pb[1] - rb[1]) > gap * .08f
                || Math.abs(pa[0] - pa[1] * 2.35f - sourceY) > gap * .48f) return null;
        int shift = Math.round(gap * .28f);
        float best = .83f, found = Float.NaN;
        for (int dx = -shift; dx <= shift; dx++) {
            int x = Math.round(targetX) + dx;
            float prepared = opposedQuarterMatch(labels, gray, width, height, Math.round(sourceX), pa, x, pb, gap);
            if (prepared < best) continue;
            float original = opposedQuarterMatch(labels, raw, width, height, Math.round(sourceX), ra, x, rb, gap);
            float joint = Math.min(prepared, original);
            if (joint < best) continue;
            best = joint;
            found = x;
        }
        return Float.isFinite(found) ? new float[]{found, pb[0] - pb[1] * 2.35f, gap * 2.60f} : null;
    }

    private static float opposedQuarterMatch(byte[] labels, byte[] ink, int width, int height,
            int source, float[] sourceFrame, int target, float[] targetFrame, float gap) {
        int reach = Math.round(gap * .65f);
        if (Math.min(source, target) < reach || Math.max(source, target) + reach >= width) return 0;
        int original = 0, repeated = 0, common = 0, labeled = 0;
        int upper = 0, lower = 0;
        for (int y = 0; y < 58; y++) {
            float phase = .52f + y * (2.70f / 57);
            if (Math.abs(phase - Math.round(phase)) < .18f) continue;
            int a = Math.round(sourceFrame[0] - (4 - phase) * sourceFrame[1]);
            int b = Math.round(targetFrame[0] - (4 - phase) * targetFrame[1]);
            if (Math.min(a, b) < 0 || Math.max(a, b) >= height) return 0;
            for (int dx = -reach; dx <= reach; dx++) {
                int sourcePixel = a * width + source + dx, targetPixel = b * width + target + dx;
                boolean seen = (ink[sourcePixel] & 255) < 161;
                boolean found = (ink[targetPixel] & 255) < 161;
                if (seen) original++;
                if (found) repeated++;
                if (seen && found) {
                    common++;
                    if (phase < 1.8f) upper++;
                    if (phase > 2.2f) lower++;
                    if (labels[targetPixel] == OmrMeasurePostProcessor.STEM_OR_REST) labeled++;
                }
            }
        }
        if (Math.min(original, repeated) < gap * gap * .36f || Math.min(upper, lower) < gap * 2.6f
                || labeled < gap * gap * .055f) return 0;
        return 2f * common / (original + repeated);
    }

    /** Adjacent quarter rests can look like separated bulbs where they cross dark local rules. */
    record ClosingQuarterPairs(List<ScoreRestEvent> rests, List<ScoreNoteEvent> crossedAttacks) {}

    static ClosingQuarterPairs recoverClosingQuarterRestPair(
            List<ScoreRestEvent> existing, List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            List<Staff> staffs, byte[] labels, byte[] prepared, byte[] original, int width, int height,
            List<ScoreNoteEvent> crossedWitnesses) {
        if (prepared == null || original == null || prepared == original || labels == null
                || prepared.length != (long) width * height || original.length != prepared.length
                || labels.length != prepared.length) return new ClosingQuarterPairs(existing, List.of());
        var first = new ScoreNoteEvent[bars.size()];
        var count = new int[bars.size()];
        for (var note : notes) {
            int m = note.measureIndex();
            if (m < 0 || m >= bars.size() || note.staffCount() != 2 || note.staffIndex() != 1
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            var attack = first[m];
            if (note.beamCount() != 0 || note.unbeamedDurationBeats() != 1
                    || note.augmentationDots() != 0 || note.tupletDivisor() != 1
                    || note.crossStaffBeam() || (note.articulations() & NoteOrnament.GRACE) != 0
                    || attack != null && Math.abs(note.positionInMeasure() - attack.positionInMeasure()) > .014f) {
                count[m] = -1;
                continue;
            }
            if (count[m] < 0) continue;
            if (attack == null) first[m] = note;
            count[m]++;
        }
        List<ScoreRestEvent> result = null;
        var crossedAttacks = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < bars.size(); m++) {
            var head = first[m];
            boolean crossed = false;
            if (count[m] == 0) {
                for (var witness : crossedWitnesses) {
                    if (witness.measureIndex() != m) continue;
                    if (head != null) {
                        head = null;
                        break;
                    }
                    head = witness;
                }
                crossed = head != null;
            }
            if (!crossed && (count[m] < 2 || count[m] > 4)) continue;
            if (head == null || head.positionInMeasure() > .22f) continue;
            var bar = bars.get(m);
            for (var staff : staffs) {
                if (staff.index() != 1 || staff.count() != 2
                        || staff.bottom() < bar.top() * height || staff.top() > bar.bottom() * height) continue;
                var pair = pairedQuarterBodies(labels, prepared, original, width, height, bar, m, staff, head, crossed);
                if (pair.size() != 2) continue;
                float tolerance = staff.gap() / ((bar.right() - bar.left()) * width);
                List<ScoreRestEvent> aliases = new ArrayList<>();
                boolean occupied = false;
                for (var old : existing) {
                    if (old.measureIndex() != m || old.staffIndex() != 1 || old.staffCount() != 2) continue;
                    if (old.kind() != ScoreRestEvent.Kind.LITERAL || old.durationBeats() > 1
                            || pair.stream().noneMatch(rest ->
                                    Math.abs(rest.positionInMeasure() - old.positionInMeasure()) < tolerance)) {
                        occupied = true;
                        break;
                    }
                    aliases.add(old);
                }
                if (occupied) continue;
                if (result == null) result = new ArrayList<>(existing);
                result.removeAll(aliases);
                result.addAll(pair);
                if (crossed) crossedAttacks.add(head);
                break;
            }
        }
        return new ClosingQuarterPairs(result == null ? existing : List.copyOf(result), crossedAttacks);
    }

    private static List<ScoreRestEvent> pairedQuarterBodies(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, MeasureRegion bar, int measure, Staff staff, ScoreNoteEvent attack,
            boolean crossed) {
        float barWidth = (bar.right() - bar.left()) * width, gap = staff.gap();
        if (gap < 10 || gap > 25 || barWidth < gap * 10 || barWidth > gap * 34) return List.of();
        int left = Math.round(bar.left() * width + attack.positionInMeasure() * barWidth + gap * 2.6f);
        int right = Math.round(bar.right() * width - gap * .75f);
        float[] track = PrintedRestFrameEvidence.restFrame(staff, (left + right) * .5f);
        int top = Math.round(track[0] - track[1] * 4.55f);
        int bottom = Math.round(track[0] + track[1] * .65f);
        if (left < 0 || right >= width || right - left < gap * 5
                || top < 0 || bottom >= height || bottom <= top) return List.of();
        int[] first = new int[right - left + 1], last = new int[first.length];
        int[] count = new int[first.length];
        java.util.Arrays.fill(first, height);
        for (int y = top; y <= bottom; y++) {
            for (int x = left; x <= right; x++) {
                int pixel = y * width + x, col = x - left;
                if (labels[pixel] != OmrMeasurePostProcessor.STEM_OR_REST
                        || (prepared[pixel] & 255) >= 185) continue;
                first[col] = Math.min(first[col], y);
                last[col] = y;
                count[col]++;
            }
        }
        var rests = new ArrayList<ScoreRestEvent>(2);
        for (int col = 0; col < count.length; ) {
            if (count[col] < 2) {
                col++;
                continue;
            }
            int start = col, end = col, y0 = height, y1 = -1, area = 0;
            for (; col < count.length && col - end <= 2; col++) {
                if (count[col] < 2) continue;
                end = col;
                y0 = Math.min(y0, first[col]);
                y1 = Math.max(y1, last[col]);
                area += count[col];
            }
            int w = end - start + 1, h = y1 - y0 + 1;
            if (start == 0 || end == count.length - 1 || w < gap * .72f || w > gap * 1.42f
                    || h < gap * 2.5f || h > gap * 3.35f || area < w * h * .30f) continue;
            int x0 = left + start, x1 = left + end;
            float center = (x0 + x1) * .5f;
            var phase = PrintedRestFrameEvidence.restFrame(staff, center);
            var a = PrintedDirectionStaff.printedRules(prepared, width, height, center, y0 + gap * 3.85f, gap);
            var b = PrintedDirectionStaff.printedRules(original, width, height, center, y0 + gap * 3.85f, gap);
            if (a == null || b == null || Math.abs(a[0] - phase[0]) > gap * 1.15f
                    || Math.abs(a[0] - b[0]) > gap * .16f || Math.abs(a[1] - b[1]) > gap * .10f
                    || !closingQuarterContour(prepared, width, x0, x1, y0, y1, a, crossed)
                    || !closingQuarterContour(original, width, x0, x1, y0, y1, b, crossed)) continue;
            float position = (center - bar.left() * width) / barWidth;
            if (rests.size() == 2 || !rests.isEmpty()
                    && position - rests.get(0).positionInMeasure() < gap * 2.5f / barWidth) return List.of();
            rests.add(new ScoreRestEvent(measure, position, (y0 + y1) * .5f / height,
                    h / (float) height, staff.index(), staff.count(), 1));
        }
        return rests;
    }

    private static boolean closingQuarterContour(byte[] image, int width, int left, int right,
            int first, int last, float[] phase, boolean crossed) {
        return ruleCrossingQuarter(image, width, left, right, first, last, phase)
                || crossed && phasedClosingQuarter(image, width, left, right, first, last, phase);
    }

    /** The complete zigzag opens twice and finishes with a narrow hook on the left. */
    private static boolean ruleCrossingQuarter(byte[] image, int width, int left, int right,
            int first, int last, float[] phase) {
        float gap = phase[1], top = phase[0] - 4 * gap;
        int h = last - first + 1;
        if (first < top - .18f * gap || first > top + .60f * gap
                || last < phase[0] - 1.35f * gap || last > phase[0] - .55f * gap) return false;
        int edge = Math.round(gap * .22f);
        int l = left - edge, r = right + edge;
        if (l - edge * 3 < 0 || r + edge * 3 >= width) return false;
        int[] count = new int[5], widest = new int[5];
        double[] centers = new double[5];
        double upperShoulder = Double.NEGATIVE_INFINITY;
        double lowerShoulder = 0;
        int shoulderRows = 0;
        for (int y = first; y <= last; y++) {
            float rule = top + Math.round((y - top) / gap) * gap;
            if (Math.abs(y - rule) < gap * .16f) continue;
            double fraction = (y - first) / (double) h;
            int band = fraction < .17 ? 0 : fraction < .39 ? 1 : fraction < .59 ? 2 : fraction < .82 ? 3 : 4;
            if (fraction >= .94) continue;
            int row = y * width;
            int flank = 0;
            for (int i = 0; i < edge; i++)
                flank += (image[row + l - edge * 2 - i] & 255) + (image[row + r + edge * 2 + i] & 255);
            int limit = Math.min(177, flank / (2 * edge) - 32);
            int sum = 0, ink = 0;
            for (int x = l; x <= r; x++)
                if ((image[row + x] & 255) < limit) {
                    ink++;
                    sum += x - l;
                }
            if (ink < 3) continue;
            widest[band] = Math.max(widest[band], ink);
            double center = (double) sum / ink;
            centers[band] += center;
            if (band == 1 && ink >= gap * .60f) upperShoulder = Math.max(upperShoulder, center);
            if (band == 3 && ink >= gap * .84f) {
                lowerShoulder += center;
                shoulderRows++;
            }
            count[band]++;
        }
        for (int band = 0; band < count.length; band++) {
            if (count[band] < 2) return false;
            centers[band] /= count[band];
        }
        return shoulderRows >= 2 && widest[0] <= gap * .69f && widest[1] >= gap * .63f
                && widest[1] > widest[0] + gap * .12f && widest[2] <= gap * .67f
                && widest[3] >= gap * .86f && widest[4] <= gap * .69f
                && upperShoulder > centers[2] + gap * .08f && lowerShoulder / shoulderRows > centers[4] + gap * .17f;
    }


    /** Follow the two zigzag turns across the independently aligned rules. */
    private static boolean phasedClosingQuarter(byte[] image, int width, int left, int right,
            int first, int last, float[] phase) {
        float gap = phase[1], top = phase[0] - 4 * gap;
        if (first < top - .2f * gap || first > top + .72f * gap
                || last < phase[0] - 1.3f * gap || last > phase[0] - .55f * gap) return false;
        int edge = Math.round(gap * .21f), l = left - edge, r = right + edge;
        var bands = new float[][] {{.18f,.53f}, {.58f,.90f}, {1.15f,1.46f},
                {1.61f,1.84f}, {2.15f,2.57f}, {2.60f,2.90f}};
        double[] center = new double[bands.length];
        int[] hits = new int[bands.length], largest = new int[bands.length];
        if (l - edge * 3 < 0 || r + edge * 3 >= width) return false;
        for (int i = 0; i < bands.length; i++) {
            int from = Math.round(top + gap * bands[i][0]), to = Math.round(top + gap * bands[i][1]);
            if (from < 0 || to >= image.length / width) return false;
            for (int y = from; y <= to; y++) {
                if (Math.abs((y - top) / gap - Math.round((y - top) / gap)) < .15f) continue;
                int at = y * width, paper = 0;
                for (int x = 0; x < edge; x++)
                    paper += (image[at + l - edge * 2 - x] & 255) + (image[at + r + edge * 2 + x] & 255);
                int cutoff = Math.min(177, paper / (edge * 2) - 32);
                int size = 0, sum = 0;
                for (int x = l; x <= r; x++) {
                    if ((image[at + x] & 255) >= cutoff) continue;
                    size++;
                    sum += x - l;
                }
                if (size < 3 || i == 5 && size > gap * .68f) continue;
                largest[i] = Math.max(largest[i], size);
                center[i] += (double) sum / size;
                hits[i]++;
            }
            if (hits[i] < (i == 0 ? 4 : 2)) return false;
            center[i] /= hits[i];
        }
        return largest[0] <= gap * .64f && largest[2] >= gap * .62f && largest[3] <= gap * .74f
                && largest[4] >= gap * .86f && center[1] - center[0] > gap * .065f
                && center[1] - center[2] > gap * .11f && center[4] - center[5] > gap * .15f;
    }


    record UpperChordRest(List<ScoreNoteEvent> chord, ScoreRestEvent rest, int x, int first, int last, float gap) {}

    /** A raised quarter rest can share its column with a low, separately stemmed accompaniment. */
    static List<UpperChordRest> recoverUpperChordRests(
            List<ScoreRestEvent> existing, List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            List<Staff> staffs, byte[] labels, byte[] prepared, byte[] raw, int width, int height) {
        if (prepared == null || raw == null || prepared == raw || labels == null
                || prepared.length != (long) width * height || raw.length != prepared.length
                || labels.length != prepared.length) return List.of();
        var result = new ArrayList<UpperChordRest>();
        for (int m = 0; m < bars.size(); m++) {
            var bar = bars.get(m);
            int measure = m;
            if (existing.stream().anyMatch(rest -> rest.measureIndex() == measure
                    && rest.staffIndex() == 0 && rest.staffCount() == 2)) continue;
            for (var staff : staffs) {
                float centerY = (staff.top() + staff.bottom()) * .5f, gap = staff.gap();
                if (staff.count() != 2 || staff.index() != 0 || gap < 12 || gap > 24
                        || centerY < bar.top() * height || centerY > bar.bottom() * height) continue;
                float bw = (bar.right() - bar.left()) * width;
                var melody = new ArrayList<ScoreNoteEvent>();
                for (var note : notes) {
                    if (note.measureIndex() != m || note.staffIndex() != 0 || note.staffCount() != 2
                            || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.crossStaffBeam()
                            || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
                    float x = bar.left() * width + note.positionInMeasure() * bw;
                    float[] phase = PrintedRestFrameEvidence.restFrame(staff, x);
                    if (note.pageY() * height < phase[0] - phase[1] * 1.2f) melody.add(note);
                }
                var chord = terminalUpperQuarterChord(melody, gap / bw);
                if (chord.isEmpty()) continue;
                float x = bar.left() * width + chord.get(0).positionInMeasure() * bw;
                var rest = raisedChordBody(chord, labels, prepared, raw, width, height, bar, m, staff, x);
                if (rest != null) {
                    result.add(rest);
                    break;
                }
            }
        }
        return result;
    }

    private static List<ScoreNoteEvent> terminalUpperQuarterChord(List<ScoreNoteEvent> notes, float gap) {
        for (var attack : notes) {
            if (attack.beamCount() != 0 || attack.unbeamedDurationBeats() != 1 || attack.augmentationDots() != 0
                    || attack.tupletDivisor() != 1 || attack.positionInMeasure() < .32f
                    || attack.positionInMeasure() > .64f) continue;
            var chord = new ArrayList<ScoreNoteEvent>();
            int dotted = 0, shortHeads = 0;
            for (var note : notes) {
                float delta = attack.positionInMeasure() - note.positionInMeasure();
                if (Math.abs(delta) < gap * .25f && note.beamCount() == 0
                        && note.unbeamedDurationBeats() == 1 && note.augmentationDots() == 0
                        && note.tupletDivisor() == 1) chord.add(note);
                if (delta > gap && note.beamCount() == 1 && note.augmentationDots() == 1) dotted++;
                if (delta > gap * .55f && note.beamCount() == 2 && note.augmentationDots() == 0) shortHeads++;
            }
            if (chord.size() == 2 && dotted >= 2 && shortHeads >= 1) return chord;
        }
        return List.of();
    }

    private static UpperChordRest raisedChordBody(List<ScoreNoteEvent> chord, byte[] labels,
            byte[] prepared, byte[] raw, int width, int height, MeasureRegion bar, int measure,
            Staff staff, float attack) {
        float[] hint = PrintedRestFrameEvidence.restFrame(staff, attack);
        float gap = hint[1], top = hint[0] - 4 * gap;
        int left = Math.round(attack + gap * 2.0f);
        int right = Math.round(Math.min(attack + gap * 6.5f, bar.right() * width - gap * .7f));
        int from = Math.round(top - gap * 1.35f), through = Math.round(top + gap * 2.32f);
        if (left < 0 || right >= width || right - left < gap || from < 0 || through >= height) return null;
        int l = right, r = left, count = 0;
        for (int y = from; y <= through; y++) {
            int row = y * width;
            for (int x = left; x <= right; x++) {
                if (labels[row + x] != OmrMeasurePostProcessor.STEM_OR_REST
                        || (prepared[row + x] & 255) >= 185) continue;
                l = Math.min(l, x);
                r = Math.max(r, x);
                count++;
            }
        }
        if (l <= left || r >= right || r - l < gap * .32f || r - l > gap * 1.25f || count < gap * 3) return null;
        int x = Math.round((l + r) * .5f);
        var local = PrintedRestFrameEvidence.restFrame(staff, x);
        var phase = PrintedDirectionStaff.printedRules(prepared, width, height, x, local[0], local[1]);
        if (phase == null || !raisedRestRawRails(raw, width, height, x, phase)
                || !raisedChordContour(prepared, width, height, x, phase)
                || !raisedChordContour(raw, width, height, x, phase)) return null;
        float fittedGap = phase[1], fittedTop = phase[0] - 4 * fittedGap;
        int first = Math.round(fittedTop - fittedGap * .96f), last = Math.round(fittedTop + fittedGap * 2.12f);
        double position = (x / (float) width - bar.left()) / (bar.right() - bar.left());
        var rest = new ScoreRestEvent(measure, (float) position, (first + last) * .5f / height,
                (last - first + 1f) / height, 0, 2, 1);
        return new UpperChordRest(chord, rest, x, first, last, fittedGap);
    }

    private static boolean raisedRestRawRails(byte[] raw, int width, int height, int x, float[] phase) {
        float gap = phase[1];
        int near = Math.round(gap * 1.2f), far = Math.round(gap * 2.2f);
        if (x - far < 0 || x + far >= width) return false;
        int supported = 0;
        for (int line = 0; line < 3; line++) {
            int y = Math.round(phase[0] - (4 - line) * gap);
            int space = Math.round(gap * .40f), radius = Math.round(gap * .20f);
            if (y - space < 0 || y + space >= height) return false;
            int left = raisedRestRuleRow(raw, width, x - far, x - near, y, space, radius);
            int right = raisedRestRuleRow(raw, width, x + near, x + far, y, space, radius);
            if (left >= 0 && right >= 0 && Math.abs(left - right) <= gap * .22f) supported++;
        }
        return supported == 3;
    }

    private static int raisedRestRuleRow(byte[] image, int width, int left, int right,
            int guess, int space, int radius) {
        int paper = Math.min(restMean(image, width, left, right, guess - space),
                restMean(image, width, left, right, guess + space));
        int best = paper - 17, selected = -1;
        for (int y = guess - radius; y <= guess + radius; y++) {
            int value = restMean(image, width, left, right, y);
            if (value < best) {
                best = value;
                selected = y;
            }
        }
        return selected;
    }

    private static int restMean(byte[] gray, int width, int left, int right, int y) {
        int sum = 0, row = y * width;
        for (int x = left; x <= right; x++) sum += gray[row + x] & 255;
        return sum / (right - left + 1);
    }

    private static boolean raisedChordContour(byte[] gray, int width, int height, int x, float[] phase) {
        float gap = phase[1], top = phase[0] - gap * 4;
        int half = Math.round(gap * .73f), near = Math.round(gap * 1.12f), far = Math.round(gap * 1.58f);
        if (x - far < 0 || x + far >= width) return false;
        var bands = new float[][] {{-.91f,-.64f}, {-.53f,-.24f}, {.17f,.58f},
                {.65f,.87f}, {1.19f,1.53f}, {1.67f,1.89f}};
        double[] centers = new double[bands.length];
        int[] widest = new int[bands.length];
        for (int i = 0; i < bands.length; i++) {
            int from = Math.round(top + gap * bands[i][0]), to = Math.round(top + gap * bands[i][1]);
            if (from < 0 || to >= height) return false;
            int hits = 0;
            for (int y = from; y <= to; y++) {
                float phaseY = (y - top) / gap;
                if (phaseY >= 0 && Math.abs(phaseY - Math.round(phaseY)) < .12f) continue;
                int paper = Math.min(restMean(gray, width, x - far, x - near, y),
                        restMean(gray, width, x + near, x + far, y));
                int cutoff = Math.min(179, paper - 28), row = y * width;
                int count = 0, sum = 0;
                for (int dx = -half; dx <= half; dx++)
                    if ((gray[row + x + dx] & 255) < cutoff) {
                        sum += dx;
                        count++;
                    }
                if (count < 3 || count > gap * 1.3f) continue;
                widest[i] = Math.max(widest[i], count);
                centers[i] += (double) sum / count;
                hits++;
            }
            if (hits < 2) return false;
            centers[i] /= hits;
        }
        return widest[0] < gap * .55f && widest[2] >= gap * .70f && widest[4] >= gap * .82f
                && widest[3] + gap * .12f <= widest[2] && widest[3] + gap * .12f <= widest[4]
                && centers[1] - centers[0] >= gap * .09f && centers[1] - centers[2] >= gap * .10f
                && centers[4] - centers[5] >= gap * .11f;
    }


    record RaisedClosingQuarter(ScoreNoteEvent attack, ScoreRestEvent rest, ScoreNoteEvent dottedLead) {
        RaisedClosingQuarter(ScoreNoteEvent attack, ScoreRestEvent rest) {
            this(attack, rest, null);
        }
    }

    /** A displaced upper-voice rest can start entirely above its staff. */
    static List<RaisedClosingQuarter> recoverRaisedClosingQuarterRests(
            List<ScoreRestEvent> existing, List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            List<Staff> staffs, byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        if (prepared == null || original == null || prepared == original || labels == null
                || prepared.length != (long) width * height || original.length != prepared.length
                || labels.length != prepared.length) return List.of();
        var upper = new ScoreNoteEvent[bars.size()][3];
        int[] count = new int[bars.size()];
        for (var note : notes) {
            int m = note.measureIndex();
            if (m < 0 || m >= bars.size() || note.staffCount() != 2 || note.staffIndex() != 0
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED
                    || (note.articulations() & NoteOrnament.GRACE) != 0) continue;
            var bar = bars.get(m);
            float y = note.pageY() * height;
            boolean melodyBand = false;
            for (var staff : staffs) {
                if (staff.count() != 2 || staff.index() != 0) continue;
                float mid = (staff.top() + staff.bottom()) * .5f;
                if (mid < bar.top() * height || mid > bar.bottom() * height) continue;
                float x = (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * width;
                var frame = PrintedRestFrameEvidence.restFrame(staff, x);
                float middle = frame[0] - frame[1] * 2;
                if (y >= middle - frame[1] * 1.75f && y <= middle + frame[1] * .55f) {
                    melodyBand = true;
                    break;
                }
            }
            if (!melodyBand) continue;
            if (count[m] < 3) upper[m][count[m]] = note;
            count[m]++;
        }
        List<RaisedClosingQuarter> added = new ArrayList<>();
        for (int m = 0; m < bars.size(); m++) {
            if (count[m] != 3) continue;
            java.util.Arrays.sort(upper[m], java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var first = upper[m][0];
            var shortNote = upper[m][1];
            var quarter = upper[m][2];
            if (first.beamCount() != 1 || first.augmentationDots() < 1 || shortNote.beamCount() != 2
                    || shortNote.augmentationDots() != 0 || quarter.beamCount() != 0
                    || quarter.unbeamedDurationBeats() != 1 || quarter.augmentationDots() != 0
                    || quarter.positionInMeasure() < .35f
                    || quarter.positionInMeasure() > .65f || first.positionInMeasure() >= shortNote.positionInMeasure()
                    || shortNote.positionInMeasure() >= quarter.positionInMeasure()
                    || first.crossStaffBeam() || shortNote.crossStaffBeam() || quarter.crossStaffBeam()
                    || first.tupletDivisor() != 1 || shortNote.tupletDivisor() != 1
                    || quarter.tupletDivisor() != 1) continue;
            boolean alreadyOwned = false;
            for (var rest : existing)
                if (rest.measureIndex() == m && rest.staffCount() == 2 && rest.staffIndex() == 0
                        && rest.positionInMeasure() > quarter.positionInMeasure()) {
                    alreadyOwned = true;
                    break;
                }
            if (alreadyOwned) continue;
            var bar = bars.get(m);
            float attack = (bar.left() + quarter.positionInMeasure() * (bar.right() - bar.left())) * width;
            for (var staff : staffs) {
                if (staff.count() != 2 || staff.index() != 0) continue;
                float middle = (staff.top() + staff.bottom()) * .5f;
                if (middle < bar.top() * height || middle > bar.bottom() * height) continue;
                var rest = terminalQuarterRest(labels, prepared, original, width, height,
                        staff, bar, m, attack, bar.right() * width, true);
                if (rest == null) continue;
                added.add(new RaisedClosingQuarter(quarter, rest));
                break;
            }
        }
        recoverHighClosingQuarterRests(added, existing, notes, bars, staffs, labels,
                prepared, original, width, height);
        return added;
    }

    /** The rest of a high melody may be raised above the rules by more than one staff space. */
    private static void recoverHighClosingQuarterRests(List<RaisedClosingQuarter> added,
            List<ScoreRestEvent> existing, List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            List<Staff> staffs, byte[] labels, byte[] prepared, byte[] original, int width, int height) {
        var upper = new ArrayList<List<ScoreNoteEvent>>(bars.size());
        for (int m = 0; m < bars.size(); m++) upper.add(new ArrayList<>(4));
        for (var note : notes) {
            int m = note.measureIndex();
            if (m >= 0 && m < bars.size() && note.staffCount() == 2
                    && note.staffIndex() == 0 && note.staffStep() >= 7) upper.get(m).add(note);
        }
        for (int m = 0; m < bars.size(); m++) {
            var lane = upper.get(m);
            if (lane.size() < 3) continue;
            boolean dotted = lane.size() == 3;
            if (!dotted) lane.removeIf(note -> note.staffStep() < 8);
            if (!dotted && lane.size() != 4) continue;
            lane.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var tail = highClosingQuarterOwner(lane);
            if (tail == null) continue;
            int measure = m;
            if (existing.stream().anyMatch(rest -> rest.measureIndex() == measure && rest.staffIndex() == 0
                            && rest.staffCount() == 2)
                    || added.stream().anyMatch(rest -> rest.attack().measureIndex() == measure)) continue;
            var bar = bars.get(m);
            float x = (bar.left() + tail.positionInMeasure() * (bar.right() - bar.left())) * width;
            for (var staff : staffs) {
                float middle = (staff.top() + staff.bottom()) * .5f;
                if (staff.count() != 2 || staff.index() != 0 || middle < bar.top() * height
                        || middle > bar.bottom() * height) continue;
                var frame = PrintedRestFrameEvidence.restFrame(staff, x);
                float gap = frame[1], top = frame[0] - 4 * gap;
                if (tail.pageY() * height < top - gap || tail.pageY() * height > top + (dotted ? .75f : .35f) * gap
                        || lane.subList(0, lane.size() - 1).stream()
                                .anyMatch(note -> note.pageY() * height > top + (dotted ? .2f : 0) * gap)) continue;
                float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
                if (span < gap * 12 || span > gap * 27) continue;
                int from = Math.round(Math.max(x + 1.6f * gap, left + .62f * span));
                int to = Math.round(left + (dotted ? .82f : .91f) * span);
                var rest = terminalQuarterRestWindow(labels, prepared, original, width, height, staff,
                        bar, m, frame, from, to, HIGH_CLOSING_REST_LIFT);
                if (rest == null) continue;
                added.add(new RaisedClosingQuarter(tail, rest, dotted ? lane.get(0) : null));
                break;
            }
        }
    }

    private static ScoreNoteEvent highClosingQuarterOwner(List<ScoreNoteEvent> lane) {
        if (lane.get(0).positionInMeasure() > .20f) return null;
        int last = lane.size() - 1;
        for (int i = 0; i <= last; i++) {
            var note = lane.get(i);
            int beams = i == last ? 0 : i == 0 ? 1 : 2;
            if (note.kind() != ScoreNoteEvent.Kind.PITCHED || note.beamCount() != beams
                    || note.unbeamedDurationBeats() != (i == last ? 1 : 0)
                    || note.tupletDivisor() != 1 || note.augmentationDots() != (i == 0 && last == 2 ? 1 : 0)
                    || note.crossStaffBeam()
                    || note.leadingRestBeats() != 0 || note.followingRestBeats() != 0
                    || note.stemDirection() < 0 || (note.articulations() & NoteOrnament.GRACE) != 0
                    || i > 0 && note.positionInMeasure() - lane.get(i - 1).positionInMeasure() < .025f) return null;
        }
        var tail = lane.get(last);
        return tail.positionInMeasure() >= .34f
                && tail.positionInMeasure() <= .60f ? tail : null;
    }

    /** Distinguish a missing quarter before an already recognized terminal half rest. */
    private static boolean closingQuarterBeforeHalf(List<ScoreRestEvent> rests, int measure,
            ScoreNoteEvent first, ScoreNoteEvent last, ScoreRestEvent half) {
        if (first == null || half == null || half.kind() != ScoreRestEvent.Kind.LITERAL
                || half.durationBeats() != 2 || half.staffIndex() != last.staffIndex()
                || half.positionInMeasure() <= last.positionInMeasure()
                || first.beamCount() != 0 || first.unbeamedDurationBeats() != 1
                || first.augmentationDots() != 0 || first.tupletDivisor() != 1
                || first.staffIndex() != last.staffIndex()) return false;
        int intervening = 0;
        for (var rest : rests) {
            if (rest.measureIndex() != measure || rest.equals(half)) continue;
            if (rest.staffCount() != 1 || rest.staffIndex() != last.staffIndex()
                    || rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != 1
                    || rest.positionInMeasure() <= first.positionInMeasure()
                    || rest.positionInMeasure() >= last.positionInMeasure()) return false;
            intervening++;
        }
        return intervening == 1;
    }

    private static ScoreRestEvent terminalQuarterRest(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, Staff staff, MeasureRegion bar, int measure, float attackX, float endX, boolean raised) {
        float[] track = PrintedRestFrameEvidence.restFrame(staff, attackX);
        float gap = track[1];
        int left = Math.round(attackX + gap * 1.6f), right = Math.round(endX - gap * .6f);
        return terminalQuarterRestWindow(labels, prepared, original, width, height, staff, bar,
                measure, track, left, right, raised ? 1.5f : 0);
    }

    private static ScoreRestEvent terminalQuarterRestWindow(byte[] labels, byte[] prepared, byte[] original,
            int width, int height, Staff staff, MeasureRegion bar, int measure, float[] track,
            int left, int right, float lift) {
        float gap = track[1];
        if (gap < 10 || gap > 24) return null;
        boolean raised = lift != 0;
        boolean high = lift == HIGH_CLOSING_REST_LIFT;
        int top = Math.round(track[0] - (raised ? 4 + lift + (high ? .15f : 0) : 4.3f) * gap);
        int bottom = Math.round(track[0] + (raised ? .1f - lift : .25f) * gap);
        if (left < 0 || right >= width || top < 0 || bottom >= height
                || right - left < gap || right - left > gap * (raised ? 10 : 7)) return null;
        int x0 = right, x1 = left, y0 = bottom, y1 = top, count = 0;
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                int pixel = y * width + x;
                if (labels[pixel] != OmrMeasurePostProcessor.STEM_OR_REST
                        || (prepared[pixel] & 255) >= 205) continue;
                x0 = Math.min(x0, x); x1 = Math.max(x1, x);
                y0 = Math.min(y0, y); y1 = Math.max(y1, y);
                count++;
            }
        int bodyWidth = x1 - x0 + 1, bodyHeight = y1 - y0 + 1;
        if (x0 <= left || x1 >= right || y0 <= top || y1 >= bottom
                || bodyWidth < gap * .65f || bodyWidth > gap * 1.35f
                || bodyHeight < gap * 2.2f || bodyHeight > gap * 3.4f
                || count < bodyWidth * bodyHeight * .27f) return null;
        float center = (x0 + x1) * .5f;
        int leftEdge = raised ? Math.round(gap * .11f) : 0;
        int rightEdge = raised ? Math.round(gap * .22f) : 0;
        float[] a = PrintedDirectionStaff.printedRules(prepared, width, height, center, track[0], gap);
        float[] b = PrintedDirectionStaff.printedRules(original, width, height, center, track[0], gap);
        if (a == null || b == null || Math.abs(a[0] - b[0]) > gap * .16f
                || Math.abs(a[1] - b[1]) > gap * .10f) return null;
        if (high) {
            if (!highQuarterRestContour(labels, prepared, width, x0, x1, y0, y1, a)
                    || !highQuarterRestContour(labels, original, width, x0, x1, y0, y1, b)) return null;
        } else if (!provedTerminalQuarter(prepared, width, height, x0 - leftEdge, x1 + rightEdge, y0, y1, a, raised)
                || !provedTerminalQuarter(original, width, height, x0 - leftEdge, x1 + rightEdge, y0, y1, b, raised)) return null;
        return new ScoreRestEvent(measure, (center / width - bar.left()) / (bar.right() - bar.left()),
                (y0 + y1) * .5f / height, bodyHeight / (float) height, staff.index(), staff.count(), 1);
    }

    /** The lower hook crosses a rule, leaving two dark lobes separated by a thin neck. */
    private static boolean highQuarterRestContour(byte[] labels, byte[] ink, int width,
            int left, int right, int top, int bottom, float[] phase) {
        float gap = phase[1], staffTop = phase[0] - 4 * gap;
        float protrusion = (staffTop - top) / gap, overlap = (bottom - staffTop) / gap;
        if (protrusion < 1.55f || protrusion > 2.20f || overlap < .38f || overlap > 1.20f) return false;
        // A tall foot starts at the upper rule. Sample its neck just above that rule.
        int neckWidth = 0, neckInk = 0, neckSum = 0;
        int[] rowWidth = new int[4], population = new int[4], xSum = new int[4];
        for (int y = top; y <= bottom; y++) {
            float heightPhase = (y - top + .5f) / (bottom - top + 1);
            int band = heightPhase < .13f ? 0 : heightPhase >= .28f && heightPhase <= .49f ? 1
                    : heightPhase >= .63f && heightPhase <= .79f ? 2
                    : heightPhase >= .81f && heightPhase <= .94f ? 3 : -1;
            boolean neck = heightPhase >= .57f && heightPhase <= .69f;
            if (band < 0 && !neck) continue;
            int count = 0, sum = 0;
            for (int x = left; x <= right; x++) {
                int at = y * width + x;
                if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST && (ink[at] & 255) < 177) {
                    count++;
                    sum += x - left;
                }
            }
            if (neck) {
                neckInk += count;
                neckWidth = Math.max(neckWidth, count);
                neckSum += sum;
            }
            if (band < 0) continue;
            xSum[band] += sum;
            population[band] += count;
            rowWidth[band] = Math.max(rowWidth[band], count);
        }
        return population[0] >= gap * .60f && rowWidth[0] <= gap * .34f
                && population[1] >= gap * 3.2f && rowWidth[1] >= gap * .66f
                && population[3] >= gap * 1.25f && rowWidth[3] >= gap * .38f
                && (population[2] >= gap * .50f && rowWidth[2] <= gap * .38f
                        && xSum[1] / (float) population[1] - xSum[3] / (float) population[3] >= gap * .17f
                    || neckInk >= gap * .8f && neckWidth <= gap * .38f && rowWidth[3] >= gap * .62f
                        && neckSum / (float) neckInk - xSum[3] / (float) population[3] >= gap * .15f
                        && xSum[1] / (float) population[1] - xSum[3] / (float) population[3] >= gap * .10f);
    }

    /** Normalize surrounding paper separately on each image while preserving the rail mask. */
    private static boolean provedTerminalQuarter(byte[] image, int width, int height,
            int left, int right, int first, int last, float[] phase, boolean raised) {
        float gap = phase[1], bottom = phase[0], top = bottom - 4 * gap;
        int margin = Math.round(gap * 2.2f);
        int x0 = left - margin, y0 = Math.round(top - gap * (raised ? 1.55f : .9f));
        int w = right - left + 1 + 2 * margin, h = Math.round(bottom + gap) - y0 + 1;
        if (x0 < 0 || x0 + w > width || y0 < 0 || y0 + h > height
                || first < y0 || last >= y0 + h) return false;
        boolean[] rules = new boolean[h];
        int[] histogram = new int[256];
        int count = 0;
        for (int y = 0; y < h; y++) {
            for (int line = 0; line < 5; line++)
                if (Math.abs(y - Math.round(top + line * gap - y0)) <= 1) rules[y] = true;
            if (rules[y]) continue;
            for (int x = 0; x < w; x++)
                if (x < margin / 2 || x >= w - margin / 2) {
                    histogram[image[(y0 + y) * width + x0 + x] & 255]++;
                    count++;
                }
        }
        int cumulative = 0, paper = 0;
        while (paper < 255 && (cumulative += histogram[paper]) < count * .78f) paper++;
        if (paper < 90) return false;
        float scale = 255f / Math.max(85, paper - 5);
        byte[] crop = new byte[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                crop[y * w + x] = (byte) Math.min(255,
                        Math.round((image[(y0 + y) * width + x0 + x] & 255) * scale));
        int min = h, max = -1;
        for (int y = first - y0; y <= last - y0; y++)
            if (!rules[y])
                for (int x = left - x0; x <= right - x0; x++)
                    if ((crop[y * w + x] & 255) < 170) {
                        min = Math.min(min, y);
                        max = Math.max(max, y);
                        break;
                    }
        if (min - (first - y0) > gap * .18f || (last - y0) - max > gap * .18f) return false;
        float displacement = raised ? gap * 1.5f : 0;
        var staff = new Staff(top - y0 - displacement, bottom - y0 - displacement, gap, 0, 1);
        return raised
                ? quarterRestMasked(crop, w, staff, 0, rules, left - x0, right - x0, min, max, true)
                : quarterRest(crop, w, staff, 0, rules, left - x0, right - x0, min, max, true);
    }

    /** Recover the terminal sitting rest when the printed middle rule has drifted off the track. */
    /** The half rest sits on the bottom rule below a separately occupied upper voice. */
    static List<ScoreRestEvent> recoverParallelLowerHalfRests(
            List<ScoreRestEvent> existing, List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            List<Staff> staffs, byte[] gray, byte[] raw, int width, int height) {
        if (gray == null || raw == null || gray == raw || gray.length != raw.length
                || gray.length != (long) width * height) return existing;
        List<ScoreRestEvent> result = new ArrayList<>(existing);
        for (var first : notes) {
            if (first.measureIndex() < 0 || first.measureIndex() + 1 != bars.size()
                    || first.staffCount() != 2 || first.staffIndex() != 1
                    || first.positionInMeasure() > .26f || first.staffStep() < 7
                    || first.stemDirection() != 1 || first.beamCount() != 0
                    || first.unbeamedDurationBeats() != 1) continue;
            if (result.stream().anyMatch(r -> r.measureIndex() == first.measureIndex()
                    && r.staffCount() == 2 && r.staffIndex() == 1)) continue;
            var bar = bars.get(first.measureIndex());
            float x = (bar.left() + first.positionInMeasure() * (bar.right() - bar.left())) * width;
            for (var staff : staffs) {
                if (staff.count() != 2 || staff.index() != 1
                        || staff.top() < bar.top() * height - staff.gap()
                        || staff.bottom() > bar.bottom() * height + staff.gap()
                        || staff.gap() < 8 || staff.gap() > 48) continue;
                float[] hint = PrintedRestFrameEvidence.restFrame(staff, x);
                var a = PrintedDirectionStaff.printedRules(gray, width, height, x, hint[0], hint[1]);
                var b = PrintedDirectionStaff.printedRules(raw, width, height, x, hint[0], hint[1]);
                if (a == null || b == null || Math.abs(a[0] - b[0]) > a[1] * .11f
                        || Math.abs(a[1] - b[1]) > a[1] * .10f) continue;
                int left = Math.round(x - a[1] * .78f), right = Math.round(x + a[1] * 1.08f);
                if (left < 0 || right >= width || left < bar.left() * width) continue;
                int top = Math.round(a[0] - a[1] * .48f);
                int end = Math.round(a[0] - a[1] * .24f);
                if (top < 0 || end >= height) continue;
                while (left <= right && !lowerHalfColumn(gray, width, left, top, end)) left++;
                while (right >= left && !lowerHalfColumn(gray, width, right, top, end)) right--;
                if (right < left) continue;
                int[] body = parallelBottomRectangle(gray, width, height, left, right, a[0], a[1]);
                int[] source = parallelBottomRectangle(raw, width, height, left, right, b[0], b[1]);
                if (body == null || source == null || Math.abs(body[0] - source[0]) > a[1] * .15f)
                    continue;
                float position = ((left + right) * .5f / width - bar.left()) / (bar.right() - bar.left());
                var rest = new ScoreRestEvent(first.measureIndex(), position,
                        (source[0] + source[1]) * .5f / height,
                        (source[1] - source[0] + 1f) / height, 1, 2, 2);
                if (!Double.isFinite(RestFermataClock.parallelLowerHalfOnset(rest, notes, 4))) continue;
                result.add(rest);
                break;
            }
        }
        return result.size() == existing.size() ? existing : List.copyOf(result);
    }

    /** A separate lowest voice begins with a sitting ledger rest before its written half note. */
    static List<ScoreRestEvent> recoverLedgerLowerHalfRests(
            List<ScoreRestEvent> existing, List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            List<PlayingTechniqueDetector.Staff> staffs, byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (gray == null || raw == null || gray == raw || labels == null || raw.length != gray.length
                || labels.length != gray.length || gray.length != (long) width * height)
            return existing;
        var lowerByMeasure = new java.util.HashMap<Integer, List<ScoreNoteEvent>>();
        for (var note : notes) {
            if (note.staffCount() == 2 && note.staffIndex() == 1
                    && note.measureIndex() >= 0 && note.measureIndex() < bars.size())
                lowerByMeasure.computeIfAbsent(note.measureIndex(), key -> new ArrayList<>(7)).add(note);
        }
        var occupied = new java.util.BitSet(bars.size());
        for (var rest : existing)
            if (rest.staffCount() == 2 && rest.staffIndex() == 1 && rest.measureIndex() >= 0)
                occupied.set(rest.measureIndex());

        List<ScoreRestEvent> result = null;
        for (int m = 0; m < bars.size(); m++) {
            var lower = lowerByMeasure.get(m);
            if (lower == null || occupied.get(m)) continue;
            var voice = RestFermataClock.ledgerHalfVoice(lower);
            if (voice == null) continue;
            var bar = bars.get(m);
            float span = (bar.right() - bar.left()) * width;
            float x = bar.left() * width + voice.opening().positionInMeasure() * span;
            float lowY = voice.low().pageY() * height;
            for (var staff : staffs) {
                if (staff.index() != 1 || staff.count() != 2
                        || staff.top() < bar.top() * height - staff.gap()
                        || staff.bottom() > bar.bottom() * height + staff.gap()) continue;
                float gap = staff.gap();
                if (gap < 9 || gap > 40 || lowY < staff.bottom() + 2.4f * gap
                        || lowY > staff.bottom() + 4.6f * gap) continue;
                var a = ledgerHalfRectangle(gray, labels, width, height, x, lowY, staff.bottom(), gap);
                var b = ledgerHalfRectangle(raw, labels, width, height, x, lowY, staff.bottom(), gap);
                if (a == null || b == null || Math.abs(a[0] - b[0]) > gap * .18f
                        || Math.abs(a[1] - b[1]) > gap * .18f || Math.abs(a[2] - b[2]) > gap * .15f
                        || Math.abs(a[3] - b[3]) > gap * .15f) continue;
                var rest = new ScoreRestEvent(m, ((b[0] + b[1]) * .5f - bar.left() * width) / span,
                        (b[2] + b[3]) * .5f / height, (b[3] - b[2] + 1f) / height, 1, 2, 2);
                if (!Double.isFinite(RestFermataClock.ledgerLowerHalfOnset(rest, voice, notes, 4))) continue;
                if (result == null) result = new ArrayList<>(existing);
                result.add(rest);
                break;
            }
        }
        return result == null ? existing : List.copyOf(result);
    }

    private static int[] ledgerHalfRectangle(byte[] gray, byte[] labels, int width, int height,
            float x, float lowY, float floor, float gap) {
        int center = Math.round(x), radius = Math.round(gap * 1.35f);
        int first = Math.round(Math.max(floor + gap * 1.45f, lowY - gap * 1.45f));
        int last = Math.round(lowY - gap * .38f);
        int inset = Math.max(3, Math.round(gap * .33f));
        int extension = Math.max(2, Math.round(gap * .16f));
        if (center - radius < 0 || center + radius >= width
                || first - inset < 0 || last >= height) return null;
        for (int rule = first; rule <= last; rule++) {
            int coreY = (rule - inset) * width;
            int left = center, right = center;
            if ((gray[coreY + center] & 255) >= 170) continue;
            while (left > center - radius && (gray[coreY + left - 1] & 255) < 170) left--;
            while (right < center + radius && (gray[coreY + right + 1] & 255) < 170) right++;
            if (left - extension < center - radius || right + extension > center + radius
                    || right - left + 1 > gap * 1.4f || Math.abs((left + right) * .5f - x) > gap * .48f)
                continue;
            int across = right - left + 1;
            if (lowerHalfRow(gray, width, left - extension, right + extension, rule)
                    < (across + 2 * extension) * .91f
                    || lowerHalfRow(gray, width, left - extension, left - 1, rule) != extension
                    || lowerHalfRow(gray, width, right + 1, right + extension, rule) != extension) continue;
            int[] body = parallelBottomRectangle(gray, width, height, left, right, rule, gap);
            if (body == null) continue;
            int symbol = 0, heads = 0;
            for (int y = body[0]; y <= body[1]; y++)
                for (int col = left; col <= right; col++) {
                    byte label = labels[y * width + col];
                    if (label == OmrMeasurePostProcessor.NOTEHEAD) heads++;
                    if (label == OmrMeasurePostProcessor.SYMBOL || label == OmrMeasurePostProcessor.STEM_OR_REST)
                        symbol++;
                }
            int area = across * (body[1] - body[0] + 1);
            if (symbol < area * .50f || heads > area * .08f) continue;
            return new int[] {left, right, body[0], body[1]};
        }
        return null;
    }

    private static int[] parallelBottomRectangle(
            byte[] gray, int width, int height, int left, int right, float rule, float gap) {
        int across = right - left + 1, bottom = Math.round(rule);
        int flank = Math.max(3, Math.round(gap * .22f));
        int depth = Math.round(gap * .65f);
        if (across < gap * .8f || across > gap * 1.55f
                || left - flank < 0 || right + flank >= width
                || bottom - depth - 2 < 0 || bottom + flank >= height) return null;
        int first = bottom - 1;
        while (bottom - first <= depth
                && lowerHalfRow(gray, width, left, right, first) >= across * .84f) first--;
        first++;
        if (bottom - first < gap * .28f || bottom - first >= depth
                || lowerHalfRow(gray, width, left, right, first - 2) > across * .14f
                || lowerHalfRow(gray, width, left, right, bottom + flank) > across * .16f)
            return null;
        for (int y = first + 1; y < bottom - 2; y++)
            if (lowerHalfRow(gray, width, left - flank, left - 1, y) > 1
                    || lowerHalfRow(gray, width, right + 1, right + flank, y) > 1) return null;
        return new int[] {first, bottom - 1};
    }

    private static int lowerHalfRow(byte[] gray, int width, int left, int right, int y) {
        int ink = 0;
        for (int x = left; x <= right; x++)
            if ((gray[y * width + x] & 255) < 170) ink++;
        return ink;
    }

    private static boolean lowerHalfColumn(byte[] gray, int width, int x, int top, int last) {
        int ink = 0;
        for (int y = top; y <= last; y++)
            if ((gray[y * width + x] & 255) < 165) ink++;
        return ink >= Math.max(2, (last - top + 1) * .6f);
    }

    static List<ScoreRestEvent> recoverClosingHalfRests(List<ScoreRestEvent> existing,
            List<ScoreNoteEvent> notes, List<MeasureRegion> bars, List<Staff> staffs,
            byte[] labels, byte[] gray, byte[] source, int width, int height) {
        if (gray == null || source == null || source == gray || labels == null
                || source.length != gray.length || labels.length != gray.length
                || gray.length != (long) width * height || existing.isEmpty()) return existing;
        var tails = new ScoreRestEvent[bars.size()];
        var lastAttack = new float[bars.size()];
        java.util.Arrays.fill(lastAttack, -1);
        for (var rest : existing) {
            int index = rest.measureIndex();
            if (index >= 0 && index < tails.length && rest.staffCount() == 1
                    && (tails[index] == null || rest.positionInMeasure() > tails[index].positionInMeasure()))
                tails[index] = rest;
        }
        for (var note : notes)
            if (note.measureIndex() >= 0 && note.measureIndex() < lastAttack.length && note.staffCount() == 1)
                lastAttack[note.measureIndex()] = Math.max(lastAttack[note.measureIndex()], note.positionInMeasure());
        List<ScoreRestEvent> result = null;
        for (int m = 0; m < tails.length; m++) {
            var tail = tails[m];
            if (tail == null || tail.kind() != ScoreRestEvent.Kind.LITERAL || tail.durationBeats() != 1
                    || lastAttack[m] < 0 || lastAttack[m] >= tail.positionInMeasure()) continue;
            var bar = bars.get(m);
            float restX = (bar.left() + tail.positionInMeasure() * (bar.right() - bar.left())) * width;
            for (var staff : staffs) {
                if (staff.count() != 1 || staff.index() != tail.staffIndex()) continue;
                float[] track = PrintedRestFrameEvidence.restFrame(staff, restX);
                float middle = track[0] - 2 * track[1];
                if (middle < bar.top() * height || middle > bar.bottom() * height) continue;
                var rest = findClosingHalfRest(labels, gray, source, width, height, staff, bar, m, restX);
                if (rest != null) {
                    if (result == null) result = new ArrayList<>(existing);
                    result.add(result.indexOf(tail) + 1, rest);
                    break;
                }
            }
        }
        return result == null ? existing : List.copyOf(result);
    }

    private static ScoreRestEvent findClosingHalfRest(byte[] labels, byte[] gray, byte[] source,
            int width, int height, Staff staff, MeasureRegion bar, int measure, float previousRestX) {
        float gap = PrintedRestFrameEvidence.restFrame(staff, previousRestX)[1];
        if (gap < 10 || gap > 28) return null;
        int first = Math.round(previousRestX + gap * 1.28f), last = Math.round(bar.right() * width - gap * .45f);
        if (first < gap * 3 || last + gap * 3 >= width || last - first < gap * .8f
                || last - first > gap * 8) return null;
        int start = -1;
        for (int x = first; x <= last + 1; x++) {
            float[] track = PrintedRestFrameEvidence.restFrame(staff, x);
            float middle = track[0] - 2 * track[1];
            int top = Math.round(middle - gap * .9f), bottom = Math.round(middle + gap * .26f), ink = 0;
            if (x <= last && top >= 0 && bottom < height)
                for (int y = top; y <= bottom; y++) {
                    int at = y * width + x;
                    if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST && (gray[at] & 255) < 170) ink++;
                }
            if (ink >= Math.max(3, Math.round(gap * .23f))) {
                if (start < 0) start = x;
                continue;
            }
            if (start < 0) continue;
            int left = start - 1, right = x - 1;
            start = -1;
            if (right - left + 1 < gap * .73f || right - left + 1 > gap * 1.4f) continue;
            float center = (left + right) * .5f;
            float[] hint = PrintedRestFrameEvidence.restFrame(staff, center);
            if (hint[0] < gap * 5 || hint[0] + gap >= height) continue;
            float witnessX = center - gap * .37f;
            var prepared = PrintedDirectionStaff.printedRules(gray, width, height, witnessX, hint[0], hint[1]);
            var original = PrintedDirectionStaff.printedRules(source, width, height, witnessX, hint[0], hint[1]);
            if (prepared == null || original == null || Math.abs(prepared[0] - hint[0]) > gap * .65f
                    || Math.abs(prepared[0] - original[0]) > gap * .15f
                    || Math.abs(prepared[1] - original[1]) > gap * .10f) continue;
            var a = closingHalfBody(gray, width, height, left, right, prepared);
            var b = closingHalfBody(source, width, height, left, right, original);
            if (a == null || b == null || Math.abs(a[0] - b[0]) > gap * .18f
                    || Math.abs(a[1] - b[1]) > gap * .18f) continue;
            return new ScoreRestEvent(measure, (center / width - bar.left()) / (bar.right() - bar.left()),
                    (b[0] + b[1]) * .5f / height, (b[1] - b[0] + 1f) / height, staff.index(), 1, 2);
        }
        return null;
    }

    private static int[] closingHalfBody(byte[] gray, int width, int height, int left, int right, float[] phase) {
        float bottom = phase[0], gap = phase[1];
        var local = new Staff(bottom - 4 * gap, bottom, gap, 0, 1);
        return sittingRectangle(gray, width, height, local, left, right, phase);
    }

    private static boolean ordinaryPrintedBody(
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            ScoreRestEvent rest) {
        if (rest.durationBeats() != .5 && rest.durationBeats() != 1
                || rest.measureIndex() < 0
                || rest.measureIndex() >= measures.size()) return false;
        MeasureRegion region = measures.get(rest.measureIndex());
        float x =
                (region.left() + rest.positionInMeasure() * (region.right() - region.left()))
                        * width;
        float first = (rest.pageY() - rest.pageHeight() * .5f) * height;
        float last = (rest.pageY() + rest.pageHeight() * .5f) * height - 1;
        for (Staff staff : staffs) {
            if (staff.index() != rest.staffIndex() || staff.count() != rest.staffCount()) continue;
            float bottom = staff.bottom(), gap = staff.gap();
            if (staff.pitchTrack() != null) {
                float[] frame = staff.pitchTrack().at(x);
                bottom = frame[0];
                gap = frame[1];
            }
            float top = bottom - 4 * gap;
            if (rest.durationBeats() == .5) {
                if (last >= bottom - gap * 1.5f
                        && last <= bottom - gap * .75f
                        && first >= top + gap * .85f - 1
                        && first <= top + gap * 1.55f + 1) return true;
            } else if (first >= top + gap * .2f - 1
                    && first <= top + gap * 1.1f + 1
                    && last + 1 >= Math.floor(bottom - gap * 1.2f)
                    && last <= bottom - gap * .1f + 1) return true;
        }
        return false;
    }

    /**
     * Recover an occluded eighth-rest bulb only from its separate diagonal tail, a continuing
     * quarter shaft, and an owned printed rest-plus-two-note triplet.
     */

    private static boolean seededOrdinaryRest(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            ScoreRestEvent rest) {
        if (rest.durationBeats() != .25 && rest.durationBeats() != .5 && rest.durationBeats() != 1)
            return false;
        if (rest.measureIndex() < 0 || rest.measureIndex() >= measures.size()) return false;
        MeasureRegion region = measures.get(rest.measureIndex());
        float x =
                (region.left() + rest.positionInMeasure() * (region.right() - region.left()))
                        * width;
        float y = rest.pageY() * height;
        for (Staff staff : staffs) {
            if (staff.index() != rest.staffIndex() || staff.count() != rest.staffCount()) continue;
            float bottom = staff.bottom(), gap = staff.gap();
            if (staff.pitchTrack() != null) {
                float[] frame = staff.pitchTrack().at(x);
                bottom = frame[0];
                gap = frame[1];
            }
            if (y < bottom - gap * 2.25f || y > bottom - gap * .6f) continue;
            int seeds = 0, seedRows = 0;
            int top = Math.max(0, Math.round(y - rest.pageHeight() * height * .5f));
            int end = Math.min(height - 1, Math.round(y + rest.pageHeight() * height * .5f));
            int left = Math.max(0, Math.round(x - gap * .65f));
            int right = Math.min(width - 1, Math.round(x + gap * .65f));
            for (int row = top; row <= end; row++) {
                if (seedRows + (long) end - row + 1 < 3) break;
                float rule = bottom + Math.round((row - bottom) / gap) * gap;
                if (Math.abs(row - rule) <= gap * .25f) continue;
                int count = 0;
                int offset = row * width;
                for (int col = left; col <= right; col++)
                    if ((gray[offset + col] & 255) < 155) count++;
                seeds += count;
                if (count >= 2) seedRows++;
                if (seeds >= 12 && seedRows >= 3) return true;
            }
        }
        return false;
    }

    private static float medianStaffGap(List<Staff> staffs) {
        if (staffs.isEmpty()) return Float.NaN;
        if (staffs.size() == 1) return staffs.get(0).gap();
        float[] gaps = new float[staffs.size()];
        int i = 0;
        for (Staff staff : staffs) gaps[i++] = staff.gap();
        java.util.Arrays.sort(gaps);
        return gaps[gaps.length / 2];
    }

    /** Original frames replay the same pixels, often at the same integer contrast radius. */
    private static final class FrameContrastCache {
        private final byte[] gray;
        private final int width, height;
        private int radius;
        private ContrastViews retained;

        FrameContrastCache(byte[] gray, int width, int height) {
            this.gray = gray;
            this.width = width;
            this.height = height;
        }

        ContrastViews view(float gap) {
            int requestedRadius = Math.max(3, Math.round(gap * .6f));
            if (retained == null || requestedRadius != radius) {
                // Release the previous views before two full-page clones can be allocated.
                retained = null;
                retained = contrastedRestInk(gray, width, height, gap);
                radius = requestedRadius;
            }
            return retained;
        }
    }

    static ContrastViews contrastedRestInk(byte[] gray, int width, int height, float gap) {
        if (gray == null || gray.length != (long) width * height)
            return new ContrastViews(gray, gray);
        int radius = Math.max(3, Math.round(gap * .6f));
        if ((long) radius * 2 >= Math.min(width, height)) return new ContrastViews(gray, gray);
        int vertical = radius * width;
        byte[] ordinary = gray, faint = gray;
        for (int row = vertical, stop = gray.length - vertical; row < stop; row += width) {
            for (int base = row + radius, end = row + width - radius; base < end; base += 8) {
                // The excluded bottom border leaves at least one full word after this row.
                long lanes = PackedGrayInk.restContrastLanes(gray, base);
                if (end - base < 8) lanes &= (1L << (8 * (end - base))) - 1;
                while (lanes != 0) {
                    int at = base + (Long.numberOfTrailingZeros(lanes) >>> 3);
                    lanes &= lanes - 1;
                    int ink = gray[at] & 255;
                    int threshold = ink + 40;
                    int bright = (gray[at - radius] & 255) >= threshold ? 1 : 0;
                    if ((gray[at + radius] & 255) >= threshold) bright++;
                    if (bright < 2) {
                        if ((gray[at - vertical] & 255) >= threshold) bright++;
                        if (bright < 2 && (bright == 0 || (gray[at + vertical] & 255) < threshold))
                            continue;
                    }
                    if (ink < 185) {
                        if (ordinary == gray) {
                            ordinary = gray.clone();
                            if (faint == gray) faint = ordinary;
                        }
                        ordinary[at] = (byte) 169;
                        if (faint == ordinary) continue;
                    } else if (faint == ordinary) {
                        // The views share their ordinary edits until the first
                        // additional faint pixel needs its own raster.
                        faint = ordinary.clone();
                    }
                    faint[at] = (byte) 169;
                }
            }
        }
        return new ContrastViews(ordinary, faint);
    }

    private static Detection detectWithDots(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            boolean refineSymbols) {
        return detectWithDots(gray, width, height, measures, staffs, notes, refineSymbols, false);
    }

    private static Detection detectWithDots(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            boolean refineSymbols,
            boolean faintShapes) {
        return detectWithDots(
                gray, width, height, measures, staffs, notes, refineSymbols, faintShapes, null);
    }

    private static Detection detectWithDots(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            boolean refineSymbols,
            boolean faintShapes,
            java.util.Map<ScoreRestEvent, int[]> bounds) {
        return detectWithDots(
                gray,
                width,
                height,
                measures,
                staffs,
                notes,
                refineSymbols,
                faintShapes,
                bounds,
                null,
                null);
    }

    private static Detection detectWithDots(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            boolean refineSymbols,
            boolean faintShapes,
            java.util.Map<ScoreRestEvent, int[]> bounds,
            FaintRecovery recovery,
            FaintView view) {
        return detectWithDots(
                gray,
                width,
                height,
                measures,
                staffs,
                notes,
                refineSymbols,
                faintShapes,
                bounds,
                recovery,
                view,
                null);
    }

    private static Detection detectWithDots(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<Staff> staffs,
            List<ScoreNoteEvent> notes,
            boolean refineSymbols,
            boolean faintShapes,
            java.util.Map<ScoreRestEvent, int[]> bounds,
            FaintRecovery recovery,
            FaintView view,
            ClosedCounterRestInvocation counter) {
        if (gray == null || gray.length != width * height)
            return new Detection(List.of(), List.of());
        if (staffs.stream().anyMatch(staff -> staff.pitchTrack() != null)) {
            List<Staff> straight = new ArrayList<>();
            for (Staff staff : staffs) if (staff.pitchTrack() == null) straight.add(staff);
            Detection plain =
                    detectWithDots(
                            gray,
                            width,
                            height,
                            measures,
                            straight,
                            notes,
                            refineSymbols,
                            faintShapes,
                            null,
                            recovery,
                            view,
                            counter);
            List<ScoreRestEvent> combined = new ArrayList<>(plain.rests());
            List<RestDot> dots = new ArrayList<>(plain.dots());
            for (Staff staff : staffs)
                if (staff.pitchTrack() != null) {
                    Detection curved =
                            detectOnPrintedStaff(
                                    gray,
                                    width,
                                    height,
                                    measures,
                                    staff,
                                    notes,
                                    faintShapes,
                                    false,
                                    false,
                                    false,
                                    recovery,
                                    counter);
                    combined.addAll(curved.rests());
                    dots.addAll(curved.dots());
                }
            return collected(combined, dots);
        }
        List<ScoreRestEvent> result = bounds == null ? new ArrayList<>() : new ContourRests(bounds);
        List<RestDot> restDots = new ArrayList<>();
        List<Runnable> componentReads = new ArrayList<>();
        final byte[][] isolatedInk = new byte[1][];
        IsolationMemo isolationMemo = ISOLATION_MEMO.get();
        List<Placement> placements = new ArrayList<>();
        for (Staff s : staffs) placements.add(new Placement(s, (s.top() + s.bottom()) * .5f));
        // In polyphonic engraving rests for the upper voice move one space above their
        // usual centre to clear the simultaneously held lower voice.
        for (Staff s : staffs)
            for (int offset = 1; offset <= 6; offset++)
                placements.add(
                        new Placement(
                                new Staff(
                                        s.top() - offset * s.gap(),
                                        s.bottom() - offset * s.gap(),
                                        s.gap(),
                                        s.index(),
                                        s.count()),
                                (s.top() + s.bottom()) * .5f));
        for (Staff s : staffs)
            for (int offset = 1; offset <= 6; offset++)
                placements.add(
                        new Placement(
                                new Staff(
                                        s.top() + offset * s.gap(),
                                        s.bottom() + offset * s.gap(),
                                        s.gap(),
                                        s.index(),
                                        s.count()),
                                (s.top() + s.bottom()) * .5f));
        var componentScratch = new SeparatedRestInk.Scratch(gray, width, height);
        byte[] componentOriginal = null;
        boolean componentOriginalResolved = false;
        RestColumnProjection projection = null;
        RestStaffRuleEdge.OrdinaryRuns ordinaryRuleRuns = null;
        int[] rowDark = null, rowLongest = null;
        for (Placement placement : placements) {
            Staff staff = placement.staff();
            float gap = staff.gap();
            float tolerance = gap * .1f, maximumShift = gap * 6.1f;
            boolean ordinary = false, deepVoice = false, shallowLowered = false, lowered = false;
            boolean highVoice = false, farRaised = false;
            for (Staff printed : staffs) {
                if (printed.index() != staff.index() || printed.count() != staff.count()) continue;
                float down = staff.top() - printed.top(), up = printed.top() - staff.top();
                ordinary |= Math.abs(up) < tolerance;
                deepVoice |= down > gap * 1.9f && down < maximumShift;
                lowered |= down > gap * .9f && down < maximumShift;
                shallowLowered |= Math.abs(down - gap) < tolerance;
                highVoice |= Math.abs(down - gap * 2) < tolerance;
                farRaised |= up > gap * 2.9f && up < maximumShift;
            }
            int top = Math.max(0, Math.round(staff.top() + gap * .25f));
            final boolean ordinaryPlacement = ordinary, deepPlacement = deepVoice, farPlacement = farRaised;
            int bottom =
                    Math.min(height - 1, Math.round(staff.bottom() + (highVoice ? 0 : gap * .3f)));
            if (bottom < top) continue;
            final boolean loweredPlacement = lowered;
            boolean[] line = new boolean[bottom - top + 1];
            boolean[] narrowLine = new boolean[line.length];
            // Remove only long horizontal ink rows, including a line's antialiased edge.
            // Raw row counts are shared; each placement still builds its own staff mask.
            if (rowDark == null) {
                rowDark = new int[height];
                rowLongest = new int[height];
                java.util.Arrays.fill(rowDark, -1);
                projection = new RestColumnProjection(gray, width, height, rowDark);
                ordinaryRuleRuns = new RestStaffRuleEdge.OrdinaryRuns(gray, width, rowLongest);
            }
            for (int y = top; y <= bottom; y++) {
                if (rowDark[y] < 0) projection.readRow(y, rowLongest);
                int dark = rowDark[y], longest = rowLongest[y];
                float nearestLine = staff.top() + Math.round((y - staff.top()) / gap) * gap;
                // Rectification can leave only a local antialiased edge of a rule.
                // A continuous five-gap segment still establishes line ink; rest
                // bulbs are far narrower and cannot satisfy this support.
                boolean longInk = dark > width * .25f || longest >= gap * 5;
                narrowLine[y - top] = Math.abs(y - nearestLine) <= gap * .2f && longInk;
                line[y - top] = Math.abs(y - nearestLine) <= gap * .35f && longInk;
            }
            // A broad line halo can clean a warped rule but also erase a real
            // rest bulb. Read both masks, sharing the expensive raw-row counts.
            boolean[] edgeLine =
                    RestStaffRuleEdge.extend(
                            gray, width, height, top, staff.top(), gap, narrowLine, ordinaryRuleRuns);
            boolean sameMask = java.util.Arrays.equals(narrowLine, line);
            boolean[][] masks =
                    edgeLine == narrowLine
                            ? (sameMask
                                    ? new boolean[][] {line}
                                    : new boolean[][] {narrowLine, line})
                            : (sameMask
                                    ? new boolean[][] {line, edgeLine}
                                    : new boolean[][] {narrowLine, line, edgeLine});
            boolean[] contrasted =
                    ordinary
                            ? RestStaffRuleEdge.extendContrasted(
                                    gray, width, height, top, staff.top(), gap, narrowLine)
                            : narrowLine;
            if (contrasted != narrowLine && !java.util.Arrays.equals(contrasted, edgeLine)) {
                masks = java.util.Arrays.copyOf(masks, masks.length + 1);
                masks[masks.length - 1] = contrasted;
            }
            for (boolean[] baseMask : masks) {
                // A detached beam above a rest can join unrelated columns in a full-height
                // projection. A second, bulb-only band excludes that beam without clipping
                // an eighth or sixteenth rest; it cannot classify cropped quarter rectangles.
                for (int pass = 0;
                        pass < (ordinary || deepVoice ? 3 : shallowLowered || farRaised ? 2 : 1);
                        pass++) {
                    boolean quarterOnly = deepVoice && pass == 1;
                    int scanTop =
                            deepVoice && pass != 1
                                    ? Math.max(top, Math.round(staff.top() + gap * .75f))
                                    : (ordinary
                                                            || shallowLowered
                                                            || farRaised
                                                            || deepVoice && pass == 2)
                                                    && pass > 0
                                            ? Math.max(top, Math.round(staff.top() + gap * .85f))
                                            : top;
                    int scanBottom =
                            deepVoice && pass == 0 || farRaised && pass > 0 || ordinary && pass == 2
                                    ? Math.min(bottom, Math.round(staff.bottom() - gap * .7f))
                                    : bottom;
                    if (scanTop > scanBottom) continue;
                    boolean[] mask =
                            scanTop == top && scanBottom == bottom
                                    ? baseMask
                                    : java.util.Arrays.copyOfRange(
                                            baseMask, scanTop - top, scanBottom - top + 1);
                    int[] columnInk = projection.restBandCounts(scanTop, scanBottom, mask);
                    if (columnInk == null) continue;
                    for (int x = 0; x < width; ) {
                        while (x < width && columnInk[x] < 2) x++;
                        if (x == width) break;
                        int start = x++;
                        while (x < width && columnInk[x] >= 2) x++;
                        if (recovery != null && ordinary && pass == 0 && baseMask == line)
                            recovery.capture(
                                    view,
                                    gray,
                                    height,
                                    measures,
                                    notes,
                                    staff,
                                    scanTop,
                                    scanBottom,
                                    mask,
                                    start,
                                    x - 1,
                                    columnInk);
                        int previousRestCount = result.size();
                        inspectCounter(
                                gray,
                                width,
                                height,
                                measures,
                                notes,
                                staff,
                                scanTop,
                                scanBottom,
                                mask,
                                start,
                                x - 1,
                                result,
                                restDots,
                                ordinary,
                                loweredPlacement,
                                deepVoice,
                                baseMask != line && baseMask != narrowLine,
                                (ordinary
                                                || shallowLowered
                                                || farRaised
                                                || deepVoice && pass == 2)
                                        && pass > 0,
                                quarterOnly,
                                farRaised,
                                placement.printedCenter() / height,
                                faintShapes,
                                counter);
                        if (result.size() == previousRestCount
                                && x - start >= staff.gap() * .7f) {
                            if (!componentOriginalResolved) {
                                componentOriginal = RestComponentRuleDomain.originalPlane(
                                        notes, gray, width, height);
                                componentOriginalResolved = true;
                            }
                            var componentDomain =
                                    RestComponentRuleDomain.bindResolved(
                                            gray,
                                            width,
                                            height,
                                            start,
                                            x - 1,
                                            scanTop,
                                            scanBottom,
                                            mask,
                                            placement.printedCenter(),
                                            staff.gap(),
                                            componentOriginal);
                            for (var body :
                                    componentDomain == null
                                            ? List.<SeparatedRestInk.Body>of()
                                            : SeparatedRestInk.find(
                                                    gray,
                                                    width,
                                                    height,
                                                    componentDomain.left(),
                                                    componentDomain.right(),
                                                    scanTop,
                                                    scanBottom,
                                                    componentDomain.line(),
                                                    staff.gap(),
                                                    componentScratch)) {
                                int bodyTop = Math.max(scanTop, body.top() - 1);
                                int bodyBottom = Math.min(scanBottom, body.bottom() + 1);
                                boolean[] bodyMask =
                                        java.util.Arrays.copyOfRange(
                                                componentDomain.line(),
                                                bodyTop - scanTop,
                                                bodyBottom - scanTop + 1);
                                boolean componentBulbOnly =
                                        (ordinary
                                                        || shallowLowered
                                                        || farRaised
                                                        || deepVoice && pass == 2)
                                                && pass > 0;
                                componentReads.add(
                                        () -> {
                                            if (SeparatedRestInk.represented(
                                                    body, staff, measures, result, width,
                                                    height)) return;
                                            if (isolatedInk[0] == null)
                                                isolatedInk[0] = isolationMemo == null
                                                        ? gray.clone() : isolationMemo.borrowIsolation(gray);
                                            try {
                                                inspectOwnedCounter(
                                                        body.owned(
                                                                gray,
                                                                isolatedInk[0],
                                                                width,
                                                                height,
                                                                bodyMask,
                                                                bodyTop),
                                                        gray,
                                                        width,
                                                        height,
                                                        measures,
                                                        notes,
                                                        staff,
                                                        bodyTop,
                                                        bodyBottom,
                                                        bodyMask,
                                                        body.left(),
                                                        body.right(),
                                                        result,
                                                        restDots,
                                                        ordinaryPlacement,
                                                        loweredPlacement,
                                                        deepPlacement,
                                                        baseMask != line
                                                                && baseMask != narrowLine,
                                                        componentBulbOnly,
                                                        quarterOnly,
                                                        farPlacement,
                                                        placement.printedCenter() / height,
                                                        faintShapes,
                                                        counter);
                                            } finally {
                                                body.restore(
                                                        isolatedInk[0], gray, width, height);
                                            }
                                        });
                            }
                        }
                    }
                }
            }
        }
        if (refineSymbols)
            for (Staff staff : staffs) {
                StaffPitchTrack track =
                        StaffPitchTrack.detectForSymbols(
                                gray, width, height, staff.top(), staff.bottom(), staff.gap());
                if (track == null) continue;
                float localGap = track.at(width * .5f)[1];
                Staff calibrated =
                        new Staff(
                                staff.bottom() - 4 * localGap,
                                staff.bottom(),
                                localGap,
                                staff.index(),
                                staff.count(),
                                track);
                Detection additional =
                        detectOnPrintedStaff(
                                gray,
                                width,
                                height,
                                measures,
                                calibrated,
                                notes,
                                faintShapes,
                                false,
                                false,
                                false,
                                null,
                                counter);
                result.addAll(additional.rests());
                restDots.addAll(additional.dots());
            }
        Detection standard = collected(result, restDots);
        result.clear();
        result.addAll(standard.rests());
        restDots.clear();
        restDots.addAll(standard.dots());
        try {
            for (Runnable read : componentReads) read.run();
        } finally {
            if (isolationMemo != null) isolationMemo.recycleIsolation(isolatedInk[0]);
        }
        return collected(result, restDots);
    }

    private static boolean sameRestBody(ScoreRestEvent a, ScoreRestEvent b) {
        return a.staffCount() == b.staffCount()
                && Math.abs(a.positionInMeasure() - b.positionInMeasure()) < .018f
                && Math.abs(a.pageY() - b.pageY()) < Math.max(.001f, Math.max(a.pageHeight(), b.pageHeight()) * .5f);
    }

    static Detection collected(List<ScoreRestEvent> result, List<RestDot> restDots) {
        if (result.isEmpty()) return new Detection(List.of(), List.of());
        var byMeasure = new java.util.HashMap<Integer, List<ScoreRestEvent>>();
        for (ScoreRestEvent rest : result) {
            // Keep insertion order within each measure for the first-match rule.
            List<ScoreRestEvent> measure = byMeasure.computeIfAbsent(
                    rest.measureIndex(), ignored -> new ArrayList<>());
            int duplicate = -1;
            for (int i = 0; i < measure.size(); i++) {
                ScoreRestEvent r = measure.get(i);
                if (r.staffIndex() == rest.staffIndex() && sameRestBody(r, rest)) {
                    duplicate = i;
                    break;
                }
            }
            if (duplicate < 0) measure.add(rest);
            // A shifted crop may see only the lower bulb of a complete sixteenth rest.
            // Prefer the taller complete glyph, not the crop with a slightly earlier x.
            else if (rest.pageHeight() > measure.get(duplicate).pageHeight() * 1.1f)
                measure.set(duplicate, rest);
        }
        // Original staff/full-glyph passes precede shifted crops. A subpixel x
        // difference must not give a later, cropped interpretation priority.
        List<Integer> measureOrder = new ArrayList<>(byMeasure.keySet());
        measureOrder.sort(Integer::compare);
        List<ScoreRestEvent> unique = new ArrayList<>();
        for (int index : measureOrder) {
            var measure = byMeasure.get(index);
            measure.sort(java.util.Comparator.comparingDouble(ScoreRestEvent::positionInMeasure));
            unique.addAll(measure);
        }
        if (restDots.isEmpty()) return new Detection(List.copyOf(unique), List.of());
        List<RestDot> selectedDots = new ArrayList<>();
        for (RestDot dot : restDots) {
            ScoreRestEvent rest = dot.rest();
            if (rest == null) continue;
            var measure = byMeasure.get(rest.measureIndex());
            if (measure != null && measure.contains(rest)) selectedDots.add(dot);
        }
        return new Detection(List.copyOf(unique), List.copyOf(selectedDots));
    }

    /**
     * Translate columns in a narrow staff band; map results back to the source page. Keep glyph
     * height intact: small local spacing errors must not stretch the rest and leave partial staff
     * rules connected to its hook.
     */
    private static Detection detectOnPrintedStaff(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            Staff staff,
            List<ScoreNoteEvent> notes,
            boolean faintShapes) {
        return detectOnPrintedStaff(
                gray, width, height, measures, staff, notes, faintShapes, false);
    }

    private static Detection detectOnPrintedStaff(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            Staff staff,
            List<ScoreNoteEvent> notes,
            boolean faintShapes,
            boolean contactOnly) {
        return detectOnPrintedStaff(
                gray, width, height, measures, staff, notes, faintShapes, contactOnly, false);
    }

    private static Detection detectOnPrintedStaff(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            Staff staff,
            List<ScoreNoteEvent> notes,
            boolean faintShapes,
            boolean contactOnly,
            boolean halfOnly) {
        return detectOnPrintedStaff(
                gray,
                width,
                height,
                measures,
                staff,
                notes,
                faintShapes,
                contactOnly,
                halfOnly,
                false);
    }

    private static Detection detectOnPrintedStaff(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            Staff staff,
            List<ScoreNoteEvent> notes,
            boolean faintShapes,
            boolean contactOnly,
            boolean halfOnly,
            boolean supportedCoreOnly) {
        return detectOnPrintedStaff(
                gray,
                width,
                height,
                measures,
                staff,
                notes,
                faintShapes,
                contactOnly,
                halfOnly,
                supportedCoreOnly,
                null);
    }

    private static Detection detectOnPrintedStaff(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            Staff staff,
            List<ScoreNoteEvent> notes,
            boolean faintShapes,
            boolean contactOnly,
            boolean halfOnly,
            boolean supportedCoreOnly,
            FaintRecovery recovery) {
        return detectOnPrintedStaff(
                gray,
                width,
                height,
                measures,
                staff,
                notes,
                faintShapes,
                contactOnly,
                halfOnly,
                supportedCoreOnly,
                recovery,
                null);
    }

    private static Detection detectOnPrintedStaff(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            Staff staff,
            List<ScoreNoteEvent> notes,
            boolean faintShapes,
            boolean contactOnly,
            boolean halfOnly,
            boolean supportedCoreOnly,
            FaintRecovery recovery,
            ClosedCounterRestInvocation counter) {
        int first = Math.max(0, (int) Math.floor(staff.top() - staff.gap() * 6));
        int last = Math.min(height, (int) Math.ceil(staff.bottom() + staff.gap() * 6.4f));
        if (last <= first) return new Detection(List.of(), List.of());
        int bandHeight = last - first;
        byte[] flat = new byte[width * bandHeight];
        float[] originBottoms = null;
        if (width > 0 && height > 0 && gray != null && (long) width * height <= gray.length) {
            originBottoms = staff.pitchTrack().columnBottoms(width);
            StaffBandRows.rectify(gray, width, height, first, staff.bottom(), originBottoms, flat);
        } else {
            for (int x = 0; x < width; x++) {
                float[] local = staff.pitchTrack().at(x);
                for (int y = 0; y < bandHeight; y++) {
                    int sourceY = Math.round(local[0] + (first + y - staff.bottom()));
                    flat[y * width + x] =
                            sourceY >= 0 && sourceY < height
                                    ? gray[sourceY * width + x]
                                    : (byte) 255;
                }
            }
        }
        List<MeasureRegion> mappedMeasures = new ArrayList<>();
        for (MeasureRegion region : measures) {
            float x = (region.left() + region.right()) * .5f * width;
            mappedMeasures.add(
                    new MeasureRegion(
                            region.left(),
                            region.right(),
                            (PrintedRestFrameEvidence.flatY(staff, x, region.top() * height) - first) / bandHeight,
                            (PrintedRestFrameEvidence.flatY(staff, x, region.bottom() * height) - first) / bandHeight));
        }
        List<ScoreNoteEvent> mappedNotes = new ArrayList<>();
        List<ScoreNoteEvent> mappedSources = new ArrayList<>();
        for (ScoreNoteEvent n : notes) {
            if (n.measureIndex() < 0 || n.measureIndex() >= measures.size()) continue;
            MeasureRegion region = measures.get(n.measureIndex());
            float x =
                    (region.left() + n.positionInMeasure() * (region.right() - region.left()))
                            * width;
            float y = (PrintedRestFrameEvidence.flatY(staff, x, n.pageY() * height) - first) / bandHeight;
            mappedNotes.add(
                    new ScoreNoteEvent(
                                    n.measureIndex(),
                                    n.positionInMeasure(),
                                    n.staffStep(),
                                    n.staffIndex(),
                                    n.staffCount(),
                                    y,
                                    n.tiedFromPrevious(),
                                    n.augmentationDots(),
                                    n.beamCount(),
                                    n.writtenAccidental(),
                                    n.unbeamedDurationBeats(),
                                    n.tupletDivisor(),
                                    n.followingRestBeats(),
                                    n.articulations(),
                                    n.clefBottomDiatonic(),
                                    n.crossStaffBeam(),
                                    n.leadingRestBeats(),
                                    n.compactOpening(),
                                    n.octaveShift(),
                                    n.boundaryTies(),
                                    n.tupletNormalNotes())
                            .withStemDirection(n.stemDirection())
                            .withTupletRatio(n.tupletDivisor(), n.tupletNormalNotes())
                            .withKind(n.kind())
                            .withVisualSize(n.visualSize())
                            .withHarmonicSemitones(n.harmonicSemitones())
                            .withOpenStringTouch(n.openStringTouch()));
            mappedSources.add(n);
        }
        mappedNotes =
                RestFigureOrigins.rectified(
                        notes,
                        mappedNotes,
                        mappedSources,
                        gray,
                        width,
                        height,
                        flat,
                        bandHeight,
                        originBottoms,
                        first,
                        staff.bottom());
        Staff rectified =
                new Staff(
                        staff.top() - first,
                        staff.bottom() - first,
                        staff.gap(),
                        staff.index(),
                        staff.count());
        FaintView view =
                recovery == null
                        ? null
                        : recovery.rectified(
                                flat,
                                bandHeight,
                                mappedMeasures,
                                mappedNotes,
                                mappedSources,
                                rectified,
                                staff,
                                first,
                                originBottoms);
        var contourBounds = new java.util.HashMap<ScoreRestEvent, int[]>();
        Detection detected =
                supportedCoreOnly
                        ? PrintedRestFrameEvidence.supportedCoreFlat(
                                flat, width, bandHeight, mappedMeasures, rectified, mappedNotes)
                        : halfOnly
                                ? PolyphonicHalfRests.detectWithDots(
                                        flat,
                                        width,
                                        bandHeight,
                                        mappedMeasures,
                                        List.of(rectified),
                                        mappedNotes)
                                : contactOnly
                                        ? BeamedHeadQuarterRests.detectWithDots(
                                                flat,
                                                width,
                                                bandHeight,
                                                mappedMeasures,
                                                List.of(rectified),
                                                mappedNotes)
                                        : detectWithDots(
                                                flat,
                                                width,
                                                bandHeight,
                                                mappedMeasures,
                                                List.of(rectified),
                                                mappedNotes,
                                                false,
                                                faintShapes,
                                                contourBounds,
                                                recovery,
                                                view,
                                                counter);
        List<ScoreRestEvent> rests = new ArrayList<>();
        List<RestDot> dots = new ArrayList<>();
        var rejectedViewRests = new java.util.HashSet<ScoreRestEvent>();
        for (ScoreRestEvent rest : detected.rests()) {
            ScoreRestEvent mapped =
                    PrintedRestFrameEvidence.sourceCounterRest(
                            rest, staff, measures, width, height, first, bandHeight, counter);
            if (belongsToLowerLedger(mapped, notes, measures, width, height, staff.gap())) {
                rejectedViewRests.add(rest);
                continue;
            }
            int[] contour = contourBounds.get(rest);
            if (contour != null
                    && mapped.durationBeats() == 1
                    && mapped.kind() == ScoreRestEvent.Kind.LITERAL
                    && mapped.measureIndex() >= 0
                    && mapped.measureIndex() < measures.size()) {
                float originalTop = Float.POSITIVE_INFINITY,
                        originalBottom = Float.NEGATIVE_INFINITY;
                for (int x = contour[0]; x <= contour[1]; x++) {
                    originalTop = Math.min(originalTop, PrintedRestFrameEvidence.sourceY(staff, x, first + contour[2]));
                    originalBottom =
                            Math.max(originalBottom, PrintedRestFrameEvidence.sourceY(staff, x, first + contour[3]));
                }
                // Classify the exact transported proposal in the original raster, not an
                // estimated box around the event or the rectified contour that admitted it.
                if (PrintedBoundaryRestInk.owns(
                        gray,
                        width,
                        height,
                        measures.get(mapped.measureIndex()),
                        mapped,
                        staff.gap(),
                        contour[0],
                        contour[1],
                        (int) Math.floor(originalTop),
                        (int) Math.ceil(originalBottom))) {
                    rejectedViewRests.add(rest);
                    continue;
                }
            }
            rests.add(mapped);
        }
        for (RestDot dot : detected.dots()) {
            if (rejectedViewRests.contains(dot.rest())) continue;
            dots.add(
                    new RestDot(
                            dot.x(),
                            PrintedRestFrameEvidence.sourceY(staff, dot.x(), first + dot.y()),
                            PrintedRestFrameEvidence.sourceCounterRest(
                                    dot.rest(),
                                    staff,
                                    measures,
                                    width,
                                    height,
                                    first,
                                    bandHeight,
                                    counter)));
        }
        return new Detection(List.copyOf(rests), List.copyOf(dots));
    }

    /** Adjudicates paper-correction changes using the ink of the same printed staff. */
    static List<ScoreRestEvent> reconcileIllustratedRests(List<ScoreRestEvent> rests,
            byte[] gray, byte[] source, int width, int height, List<MeasureRegion> measures,
            List<Staff> staffs, List<ScoreNoteEvent> notes) {
        if (source == gray || source == null || source.length != (long) width * height) return rests;
        var corrected = new ArrayList<ScoreRestEvent>(rests.size());
        var sourceByStaff = new java.util.HashMap<Staff, List<ScoreRestEvent>>();
        for (var rest : rests) {
            ScoreRestEvent chosen = rest;
            int bar = rest.measureIndex();
            var region = measures.get(bar);
            float gap = (region.bottom() - region.top()) * height / 8.2f;
            if (rest.staffCount() != 1 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                    || gap < 8 || gap > 32) {
                corrected.add(rest);
                continue;
            }
            float x = (region.left() + rest.positionInMeasure() * (region.right() - region.left())) * width;
            float y = rest.pageY() * height, half = rest.pageHeight() * height * .5f;
            if ((y + half < region.top() * height || y - half > region.bottom() * height)
                    && !darkOriginalRestInk(source, width, height, x, y, half, gap)) continue;
            if (rest.durationBeats() == .25 && half >= gap * 1.25f && half <= gap * 1.8f
                    && rest.positionInMeasure() >= .82f
                    && notes.stream().noneMatch(n -> n.measureIndex() == bar
                            && n.positionInMeasure() > rest.positionInMeasure())) {
                for (var staff : staffs) {
                    if (staff.count() != 1 || staff.index() != rest.staffIndex()
                            || staff.top() < region.top() * height || staff.bottom() > region.bottom() * height)
                        continue;
                    var original = sourceByStaff.computeIfAbsent(staff, key ->
                            detectWithDots(source, width, height, measures, List.of(key), notes).rests());
                    var matches = original.stream().filter(candidate -> candidate.measureIndex() == bar
                            && candidate.staffCount() == 1 && candidate.staffIndex() == rest.staffIndex()
                            && candidate.kind() == ScoreRestEvent.Kind.LITERAL && candidate.durationBeats() == 1
                            && Math.abs(candidate.positionInMeasure() - rest.positionInMeasure())
                                    * (region.right() - region.left()) * width <= gap * .30f
                            && Math.abs(candidate.pageY() - rest.pageY()) * height <= gap * .55f
                            && Math.abs(candidate.pageHeight() - rest.pageHeight()) * height <= gap * .35f).toList();
                    if (matches.size() == 1) chosen = matches.get(0);
                    break;
                }
            }
            corrected.add(chosen);
        }
        return List.copyOf(corrected);
    }

    private static boolean darkOriginalRestInk(
            byte[] gray, int width, int height, float x, float y, float half, float gap) {
        int left = Math.max(0, Math.round(x - gap * .64f)), right = Math.min(width - 1, Math.round(x + gap * .64f));
        int top = Math.max(0, Math.round(y - half)), bottom = Math.min(height - 1, Math.round(y + half));
        for (int row = top; row <= bottom; row++)
            for (int col = left; col <= right; col++)
                if ((gray[row * width + col] & 255) <= 112) return true;
        return false;
    }

    static void inspect(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            Staff staff,
            int top,
            int bottom,
            boolean[] line,
            int left,
            int right,
            List<ScoreRestEvent> result,
            List<RestDot> restDots,
            boolean ordinary,
            boolean lowered,
            boolean deepLowered,
            boolean edgeFallback,
            boolean bulbOnly,
            boolean quarterOnly,
            boolean farRaised,
            float printedStaffCenter,
            boolean faintShapes) {
        var counter =
                deepLowered ? ClosedCounterRestInvocation.open(gray, width, height, notes) : null;
        inspectCounter(
                gray,
                width,
                height,
                measures,
                notes,
                staff,
                top,
                bottom,
                line,
                left,
                right,
                result,
                restDots,
                ordinary,
                lowered,
                deepLowered,
                edgeFallback,
                bulbOnly,
                quarterOnly,
                farRaised,
                printedStaffCenter,
                faintShapes,
                counter);
        if (counter != null) {
            var committed = counter.finish(new Detection(result, restDots));
            if (committed.rests() != result) {
                result.clear();
                result.addAll(committed.rests());
                restDots.clear();
                restDots.addAll(committed.dots());
            }
        }
    }

    private static void inspectCounter(
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            Staff staff,
            int top,
            int bottom,
            boolean[] line,
            int left,
            int right,
            List<ScoreRestEvent> result,
            List<RestDot> restDots,
            boolean ordinary,
            boolean lowered,
            boolean deepLowered,
            boolean edgeFallback,
            boolean bulbOnly,
            boolean quarterOnly,
            boolean farRaised,
            float printedStaffCenter,
            boolean faintShapes,
            ClosedCounterRestInvocation counter) {
        inspectOwnedCounter(
                gray,
                gray,
                width,
                height,
                measures,
                notes,
                staff,
                top,
                bottom,
                line,
                left,
                right,
                result,
                restDots,
                ordinary,
                lowered,
                deepLowered,
                edgeFallback,
                bulbOnly,
                quarterOnly,
                farRaised,
                printedStaffCenter,
                faintShapes,
                counter);
    }

    private static void inspectOwned(
            byte[] gray,
            byte[] ownershipGray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            Staff staff,
            int top,
            int bottom,
            boolean[] line,
            int left,
            int right,
            List<ScoreRestEvent> result,
            List<RestDot> restDots,
            boolean ordinary,
            boolean lowered,
            boolean deepLowered,
            boolean edgeFallback,
            boolean bulbOnly,
            boolean quarterOnly,
            boolean farRaised,
            float printedStaffCenter,
            boolean faintShapes) {
        inspectOwnedCounter(
                gray,
                ownershipGray,
                width,
                height,
                measures,
                notes,
                staff,
                top,
                bottom,
                line,
                left,
                right,
                result,
                restDots,
                ordinary,
                lowered,
                deepLowered,
                edgeFallback,
                bulbOnly,
                quarterOnly,
                farRaised,
                printedStaffCenter,
                faintShapes,
                null);
    }

    private static void inspectOwnedCounter(
            byte[] gray,
            byte[] ownershipGray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            Staff staff,
            int top,
            int bottom,
            boolean[] line,
            int left,
            int right,
            List<ScoreRestEvent> result,
            List<RestDot> restDots,
            boolean ordinary,
            boolean lowered,
            boolean deepLowered,
            boolean edgeFallback,
            boolean bulbOnly,
            boolean quarterOnly,
            boolean farRaised,
            float printedStaffCenter,
            boolean faintShapes,
            ClosedCounterRestInvocation counter) {
        inspectOwnedModeCounter(
                gray,
                ownershipGray,
                width,
                height,
                measures,
                notes,
                staff,
                top,
                bottom,
                line,
                left,
                right,
                result,
                restDots,
                ordinary,
                lowered,
                deepLowered,
                edgeFallback,
                bulbOnly,
                quarterOnly,
                farRaised,
                printedStaffCenter,
                faintShapes,
                null,
                null,
                counter);
    }

    static void inspectOwnedMode(
            byte[] gray,
            byte[] ownershipGray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            Staff staff,
            int top,
            int bottom,
            boolean[] line,
            int left,
            int right,
            List<ScoreRestEvent> result,
            List<RestDot> restDots,
            boolean ordinary,
            boolean lowered,
            boolean deepLowered,
            boolean edgeFallback,
            boolean bulbOnly,
            boolean quarterOnly,
            boolean farRaised,
            float printedStaffCenter,
            boolean faintShapes,
            int[] supportedCoreBounds) {
        inspectOwnedMode(
                gray,
                ownershipGray,
                width,
                height,
                measures,
                notes,
                staff,
                top,
                bottom,
                line,
                left,
                right,
                result,
                restDots,
                ordinary,
                lowered,
                deepLowered,
                edgeFallback,
                bulbOnly,
                quarterOnly,
                farRaised,
                printedStaffCenter,
                faintShapes,
                supportedCoreBounds,
                null);
    }

    static void inspectOwnedMode(
            byte[] gray,
            byte[] ownershipGray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            Staff staff,
            int top,
            int bottom,
            boolean[] line,
            int left,
            int right,
            List<ScoreRestEvent> result,
            List<RestDot> restDots,
            boolean ordinary,
            boolean lowered,
            boolean deepLowered,
            boolean edgeFallback,
            boolean bulbOnly,
            boolean quarterOnly,
            boolean farRaised,
            float printedStaffCenter,
            boolean faintShapes,
            int[] supportedCoreBounds,
            FaintQuarterRestInk.Budget quarterBudget) {
        inspectOwnedModeCounter(
                gray,
                ownershipGray,
                width,
                height,
                measures,
                notes,
                staff,
                top,
                bottom,
                line,
                left,
                right,
                result,
                restDots,
                ordinary,
                lowered,
                deepLowered,
                edgeFallback,
                bulbOnly,
                quarterOnly,
                farRaised,
                printedStaffCenter,
                faintShapes,
                supportedCoreBounds,
                quarterBudget,
                null);
    }

    // The beam-avoiding pass starts below the top bulb of a 32nd rest. Reopen
    // only that clipped column and require one uninterrupted descending stroke,
    // three staggered lobes and the ordinary full-contour foot proof.
    private static boolean clippedThirdBulb(byte[] pixels, int width, int height,
            List<MeasureRegion> measures, List<ScoreNoteEvent> notes, Staff staff,
            int left, int right, int minY, int maxY, float gap) {
        if (pixels == null || pixels.length != (long) width * height || !(gap >= 8 && gap <= 28)
                || right - left < .95f * gap || right - left > 1.7f * gap
                || Math.abs(staff.bottom() - maxY) > .4f * gap
                || Math.abs(staff.top() + .85f * gap - minY) > .24f * gap) return false;
        int top = Math.round(staff.top() + .16f * gap), end = left + Math.round(1.8f * gap);
        if (top < 0 || top >= minY || left < 0 || end >= width || maxY >= height || maxY - top > 5 * gap)
            return false;
        int[] ink = new int[maxY - top + 1];
        boolean[] lines = new boolean[ink.length];
        int first = maxY, edge = right;
        for (int y = top; y <= maxY; y++) {
            int count = 0, last = -1;
            for (int x = left; x <= end; x++) {
                if ((pixels[y * width + x] & 255) < 170) {
                    count++;
                    last = x;
                }
            }
            if (count > .88f * (end - left + 1)) {
                if (Math.abs(y - staff.top() - Math.round((y - staff.top()) / gap) * gap) > .18f * gap)
                    return false;
                lines[y - top] = true;
            } else if (count > 0) {
                first = Math.min(first, y);
                edge = Math.max(edge, last);
                ink[y - top] = count;
            }
        }
        if (first > minY - .3f * gap) return false;
        if (edge == end) {
            // An adjacent dot can enter the reopened band. Require a clear
            // vertical gap after the shaft before excluding the detached ink.
            int blank = 0;
            for (int x = right + 1; x <= end; x++) {
                boolean occupied = false;
                for (int y = first; y <= maxY; y++) {
                    if (!lines[y - top] && (pixels[y * width + x] & 255) < 170) {
                        occupied = true;
                        break;
                    }
                }
                blank = occupied ? 0 : blank + 1;
                if (blank >= Math.max(2, Math.round(.12f * gap))) {
                    edge = x - blank;
                    break;
                }
            }
            if (edge == end) return false;
            for (int y = first; y <= maxY; y++) {
                if (lines[y - top]) continue;
                for (int x = edge + 1; x <= end; x++)
                    if ((pixels[y * width + x] & 255) < 170) ink[y - top]--;
            }
        }
        var bulbs = FlaggedRestContourEvidence.restBulbs(ink, lines, top, first, maxY, gap, false);
        // Heavy outlines can meet at the antialiased shoulders of the upper
        // lobes. Separate only the dark cores and retain the raw shaft proof.
        if (bulbs.size() == 2 && bulbs.get(0) >= minY - .15f * gap && minY - first >= .5f * gap) {
            for (int y = first; y <= maxY; y++) {
                if (lines[y - top]) continue;
                int count = 0;
                for (int x = left; x <= edge; x++) if ((pixels[y * width + x] & 255) < 100) count++;
                ink[y - top] = count;
            }
            bulbs = FlaggedRestContourEvidence.restBulbs(ink, lines, top, first, maxY, gap, false);
        }
        if (bulbs.size() != 3 || bulbs.get(0) >= minY || bulbs.get(1) <= minY) return false;
        if (!descendingBulbShaft(pixels, width, left, edge, gap, bulbs)) return false;
        return FlaggedRestContourEvidence.completeFlaggedRestContour(pixels, width, height, measures, notes,
                staff, top, maxY, lines, left, edge, first, maxY, gap, false, false, true,
                false, false, false, ink, false, null);
    }

    private static boolean sameRestInk(byte[] gray, byte[] source, int width, int left, int right,
            int top, int bottom) {
        if (gray == source) return true;
        if (source == null || source.length != gray.length) return false;
        for (int y = top; y <= bottom; y++) {
            for (int i = y * width + left, last = i + right - left; i <= last; i++)
                if (((gray[i] & 255) < 170) != ((source[i] & 255) < 170)) return false;
        }
        return true;
    }

    private static boolean descendingBulbShaft(byte[] pixels, int width, int left, int edge,
            float gap, List<Integer> bulbs) {
        if (bulbs.size() != 3) return false;
        int priorX = -1, priorY = -1;
        for (int center : bulbs) {
            int x = edge;
            while (x >= left && (pixels[center * width + x] & 255) >= 170) x--;
            if (x < left) return false;
            if (priorX >= 0) {
                int shift = priorX - x;
                if (shift < gap * .1f || shift > gap * .5f) return false;
                // A separate mark above a sixteenth cannot supply its diagonal link.
                int margin = Math.round(gap * .17f);
                for (int row = priorY + 1; row < center; row++) {
                    int shaft = priorX - Math.round((float) shift * (row - priorY) / (center - priorY));
                    int col = Math.max(left, shaft - margin), limit = Math.min(edge, shaft + margin);
                    while (col <= limit && (pixels[row * width + col] & 255) >= 170) col++;
                    if (col > limit) return false;
                }
            }
            priorX = x;
            priorY = center;
        }
        return true;
    }

    // Restore masked rows only where the rule has faded on both sides of
    // the candidate. Keep the original mask and the stored proposal intact.
    static int localRestBody(byte[] gray, int width, int left, int right, int top, boolean[] mask,
            int[] rows, int first, int last, float gap) {
        int span = Math.round(gap);
        if (span < 5 || left < span || right + span >= width) return first;
        int start = first, exposed = 0;
        for (int y = first + 1; y < last; y++) {
            int i = y - top;
            if (mask[i]) {
                int a = counterRowInk(gray, y * width + left - span, y * width + left, null);
                int b = counterRowInk(gray, y * width + right + 1, y * width + right + 1 + span, null);
                if (Math.max(a, b) < gap * .5f) {
                    mask[i] = false;
                    rows[i] = counterRowInk(gray, y * width + left, y * width + right + 1, null);
                    if (mask[i - 1] && rows[i] >= gap * .65f) exposed++;
                }
            }
            if (start == first && rows[i] > 0) start = y;
        }
        return exposed >= 2 ? start : first;
    }

    private static int counterRowInk(
            byte[] gray, int start, int end, FaintQuarterRestInk.Budget quarterBudget) {
        int count = 0;
        if (quarterBudget != null
                && !(start >= 0 && end >= start && end <= gray.length
                        && quarterBudget.tryPrepayLocal(1L + end - start))) {
            // Keep the original charge sequence for linked or insufficient budgets.
            FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            for (int at = start; at < end; at++) {
                FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                if ((gray[at] & 255) < 170) count++;
            }
            return count;
        }
        int at = start;
        if (end - at >= 16 && at >= 0 && end <= gray.length) {
            for (int wordEnd = end - Long.BYTES; at <= wordEnd; at += Long.BYTES) {
                long word = (long) CounterInkWords.PIXELS.get(gray, at);
                // Guard the high bit of every byte so subtraction cannot borrow between bytes.
                long bright = ((word | CounterInkWords.HIGH_BITS) - CounterInkWords.CUTOFF)
                        & word & CounterInkWords.HIGH_BITS;
                count += Long.BYTES - Long.bitCount(bright);
            }
        }
        for (; at < end; at++) {
            if ((gray[at] & 255) < 170) count++;
        }
        return count;
    }

    private static final class CounterInkWords {
        static final java.lang.invoke.VarHandle PIXELS = java.lang.invoke.MethodHandles.byteArrayViewVarHandle(
                long[].class, java.nio.ByteOrder.nativeOrder());
        static final long HIGH_BITS = 0x8080808080808080L;
        static final long CUTOFF = 0x0101010101010101L * (170 - 128);
    }

    // A staff rule missed by the mask can extend an eighth to sixteenth height.
    // Require a complete eighth, blank tail space and a separate through-rule.
    static boolean detachedEighthRule(byte[] gray, int w, int h, int left, int right, int end, float gap) {
        if (gap < 8 || gap > 24 || left < gap + 2 || right + gap >= w || end < 4.5f * gap || end + gap >= h)
            return false;
        int pad = Math.round(.4f * gap);
        for (int x = left - pad; x <= right + pad; x++)
            if (!OmrMeasurePostProcessor.thinHorizontalInk(gray,w,h,x,end,Math.round(.30f*gap),gap))
                return false;
        for (int y = end - Math.round(.70f * gap); y <= end - Math.round(.38f * gap); y++)
            for (int x = left - pad; x <= right + pad; x++)
                if ((gray[y*w+x] & 255) < 170) return false;
        int center = (left + right) / 2;
        for (int x = center; x <= center + Math.round(.32f * gap); x++)
            for (int y = end - Math.round(2.32f * gap); y <= end - Math.round(1.85f * gap); y++)
                if (OmrMeasurePostProcessor.isolatedEighthInk(gray,w,x,y,gap))
                    return true;
        return false;
    }

    private static void inspectOwnedModeCounter(
            byte[] gray,
            byte[] ownershipGray,
            int width,
            int height,
            List<MeasureRegion> measures,
            List<ScoreNoteEvent> notes,
            Staff staff,
            int top,
            int bottom,
            boolean[] line,
            int left,
            int right,
            List<ScoreRestEvent> result,
            List<RestDot> restDots,
            boolean ordinary,
            boolean lowered,
            boolean deepLowered,
            boolean edgeFallback,
            boolean bulbOnly,
            boolean quarterOnly,
            boolean farRaised,
            float printedStaffCenter,
            boolean faintShapes,
            int[] supportedCoreBounds,
            FaintQuarterRestInk.Budget quarterBudget,
            ClosedCounterRestInvocation counter) {
        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
        if (quarterBudget != null
                && (!ordinary
                        || lowered
                        || deepLowered
                        || edgeFallback
                        || bulbOnly
                        || (!quarterOnly
                                && !(result instanceof EighthContours e
                                        && e.notes == notes
                                        && e.regions == measures
                                        && e.proof.binds(
                                                ownershipGray,
                                                width,
                                                height,
                                                staff,
                                                left,
                                                right,
                                                quarterBudget)))
                        || farRaised
                        || supportedCoreBounds != null)) throw new FaintQuarterRestInk.Refusal();

        float gap = staff.gap();
        if (right - left + 1 < gap * .7f || right - left + 1 > gap * 2f) return;
        int minY = bottom + 1, maxY = top - 1;
        int[] ink =
                (quarterBudget == null
                                || quarterBudget.allocate(
                                        (Math.max(0L, (long) (bottom - top + 1))) + 1,
                                        32L * 1 + 8L * (Math.max(0L, (long) (bottom - top + 1))))
                        ? new int[bottom - top + 1]
                        : null);
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            int rowWidth = right - left + 1;
            for (int y = top, at = top * width + left; y <= bottom; y++, at += width) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                if (line[y - top]) continue;
                int count = counterRowInk(gray, at, at + rowWidth, quarterBudget);
                ink[y - top] = count;
                if (count > 0) {
                    minY = Math.min(minY, y);
                    maxY = y;
                }
            }
        }

        if (ordinary && !lowered && faintShapes && quarterBudget == null && gray == ownershipGray
                && maxY - minY >= 2.35f * gap && Math.abs(maxY - staff.bottom()) <= .30f * gap
                && detachedEighthRule(gray, width, height, left, right, maxY, gap)) {
            maxY -= Math.round(.70f * gap);
            while (maxY > minY && ink[maxY - top] == 0) maxY--;
        }
        int firstInk = minY;
        int fullBottom = maxY;
        // Budgeted calls charge at the same point. Others snapshot the mask on demand.
        RestFigureOrigins.ProposalOrigin finiteProposal =
                (quarterBudget != null
                                && quarterBudget.allocate(
                                        1L + (line == null ? 0 : line.length),
                                        256L + 8L * (line == null ? 0 : line.length))
                        ? new RestFigureOrigins.ProposalOrigin(
                                gray,
                                ownershipGray,
                                width,
                                height,
                                top,
                                bottom,
                                line,
                                left,
                                right,
                                minY,
                                fullBottom)
                        : null);
        maxY =
                PrintedRestDotEvidence.withoutFollowingNoteDot(
                        width,
                        height,
                        measures,
                        notes,
                        staff,
                        left,
                        right,
                        top,
                        ink,
                        line,
                        minY,
                        maxY,
                        quarterBudget);
        boolean noteDotRemoved = maxY < fullBottom;
        boolean wideContour = right - left + 1 > gap * 1.6f && !noteDotRemoved;
        if (wideContour
                && RestShaftEvidence.staffSpanningShaft(
                        ownershipGray,
                        width,
                        height,
                        left,
                        right,
                        staff.top(),
                        staff.bottom(),
                        quarterBudget)) return;
        // Shifted voices need the complete raw rectangle and supporting rule;
        // a masked beam fragment can otherwise resemble a half or whole rest.
        boolean half =
                !bulbOnly
                        && !quarterOnly
                        && ordinary
                        && RectangularRestEvidence.halfRest(staff, top, line, ink, left, right, minY, maxY, quarterBudget);
        if (!bulbOnly && !quarterOnly && !half) {
            int[] bounds =
                    HalfRestRuleBody.find(
                            gray,
                            width,
                            height,
                            staff.top(),
                            gap,
                            left,
                            right,
                            top,
                            ink,
                            quarterBudget);
            if (bounds == null && supportedCoreBounds != null) bounds = supportedCoreBounds;
            if (bounds != null) {
                half = true;
                minY = bounds[0];
                maxY = bounds[1];
            }
        }
        int[] wholeBounds =
                !bulbOnly && !quarterOnly && ordinary
                        ? RectangularRestEvidence.wholeRest(gray, width, staff, top, ink, left, right, quarterBudget)
                        : null;
        if (!bulbOnly && !quarterOnly && wholeBounds == null)
            wholeBounds =
                    HalfRestRuleBody.hanging(
                            gray,
                            width,
                            height,
                            staff.top(),
                            gap,
                            left,
                            right,
                            top,
                            ink,
                            quarterBudget);
        boolean whole = wholeBounds != null;
        if (whole) {
            minY = wholeBounds[0];
            maxY = wholeBounds[1];
        }
        // Three regularly spaced bulbs prove a flagged rest, even when its zigzag
        // silhouette also resembles a quarter rest. Read the complete glyph first.
        boolean thirtySecond =
                !quarterOnly
                        && !half
                        && !whole
                        && maxY - minY >= gap * 2.9f
                        && maxY - minY <= gap * 4.25f
                        && Math.abs(maxY - staff.bottom()) <= gap * .55f
                        && FlaggedRestContourEvidence.restBulbs(ink, line, top, minY, maxY, gap, faintShapes, quarterBudget)
                                        .size()
                                == 3;
        boolean quarter =
                !thirtySecond
                        && !bulbOnly
                        && (!deepLowered || quarterOnly)
                        && quarterRest(
                                gray,
                                width,
                                staff,
                                top,
                                line,
                                left,
                                right,
                                minY,
                                maxY,
                                faintShapes,
                                quarterBudget);
        if (quarterOnly && !quarter) return;
        if (!bulbOnly && !quarter && !half && !whole && !thirtySecond && ordinary) {
            int tail = QuarterRestRasterEvidence.quarterTailWithoutSpeck(ink, top, minY, maxY, gap, quarterBudget);
            if (tail == maxY)
                tail =
                        QuarterRestRasterEvidence.quarterTailWithoutRuleEdge(
                                ink, line, top, minY, maxY, gap, staff.bottom(), quarterBudget);
            if (tail < maxY
                    && quarterRest(
                            gray,
                            width,
                            staff,
                            top,
                            line,
                            left,
                            right,
                            minY,
                            tail,
                            faintShapes,
                            quarterBudget)) {
                quarter = true;
                maxY = tail;
            }
        }
        if (deepLowered && (minY <= top || maxY >= bottom)) return;
        if (lowered
                && !half
                && (quarter
                        ? RestShaftEvidence.straightShafts(
                                gray,
                                width,
                                left,
                                right,
                                minY,
                                maxY,
                                line,
                                top,
                                gap,
                                true,
                                quarterBudget)
                        : QuarterRestRasterEvidence.parallelSpines(
                                gray,
                                width,
                                left,
                                right,
                                minY,
                                maxY,
                                line,
                                top,
                                gap,
                                quarterBudget))) return;
        if (!half
                && !whole
                && !QuarterRestRasterEvidence.hasContrastedInk(
                        gray, width, left, right, minY, maxY, line, top, gap, quarterBudget))
            return;
        boolean eighth =
                maxY - minY >= gap * 1.3f
                        && maxY - minY <= gap * 2.2f
                        && Math.abs(maxY - (staff.bottom() - gap)) <= gap * .4f;
        boolean sixteenth =
                (!deepLowered || bulbOnly)
                        && maxY - minY >= (faintShapes ? Math.round(gap * 2.35f) : gap * 2.35f)
                        && maxY - minY <= gap * 3.25f
                        && Math.abs(maxY - staff.bottom()) <= gap * .35f;
        if (!quarter && !half && !whole && !thirtySecond && ordinary && !lowered
                && !bulbOnly && !quarterOnly && !noteDotRemoved && supportedCoreBounds == null
                && gray == ownershipGray && quarterBudget == null && minY == firstInk && maxY == fullBottom
                && FlaggedRestContourEvidence.broadQuarter(
                        gray, width, left, right, minY, maxY, staff.top(), gap, measures, notes, staff)) {
            quarter = true;
            eighth = sixteenth = false;
        }
        // Complete repeated bulbs and their tail disambiguate coarse quarter-rest centers.
        // Require the original direct-ink proposal, with no trimmed bounds.
        boolean completeSixteenth =
                quarter
                        && sixteenth
                        && !eighth
                        && !thirtySecond
                        && !half
                        && !whole
                        && !quarterOnly
                        && !noteDotRemoved
                        && supportedCoreBounds == null
                        && gray == ownershipGray
                        && minY == firstInk
                        && maxY == fullBottom
                        && !RestShaftEvidence.straightShafts(
                                gray,
                                width,
                                left,
                                right,
                                minY,
                                maxY,
                                line,
                                top,
                                gap,
                                true,
                                quarterBudget)
                        && FlaggedRestContourEvidence.completeFlaggedRestContour(
                                gray,
                                width,
                                height,
                                measures,
                                notes,
                                staff,
                                top,
                                bottom,
                                line,
                                left,
                                right,
                                minY,
                                maxY,
                                gap,
                                eighth,
                                sixteenth,
                                thirtySecond,
                                lowered,
                                deepLowered,
                                noteDotRemoved,
                                ink,
                                faintShapes,
                                quarterBudget);
        // A page-wide mask may cover the rounded tips of both flags, leaving
        // a one-row fringe just before the first staff rule. Recheck a direct
        // quarter candidate only when it also fits a sixteenth. Even on an
        // enhanced image require the ordinary two-bulb and diagonal tail proof.
        if (!completeSixteenth && quarter && sixteenth && !half && !whole && ordinary && !lowered
                && !deepLowered && !quarterOnly && !noteDotRemoved && supportedCoreBounds == null
                && gray == ownershipGray && quarterBudget == null && minY == firstInk && maxY == fullBottom
                && minY < staff.top() + gap * .85f && ink[minY - top] <= gap * .20f && line[minY + 1 - top]) {
            boolean[] local = line.clone();
            int[] rows = ink.clone();
            int start = localRestBody(gray, width, left, right, top, local, rows, minY, maxY, gap);
            int end = maxY;
            if (end < bottom && line[end + 1 - top] && rows[end - top] <= gap * .20f) {
                end--;
                while (end > start && rows[end - top] == 0 && !local[end - top]) end--;
            }
            if (start > minY && end - start >= gap * 2.35f && end - start <= gap * 3.25f
                    && Math.abs(end - staff.bottom()) <= gap * .55f
                    && !RestShaftEvidence.straightShafts(gray, width, left, right, start, end, local, top, gap, true, null)
                    && FlaggedRestContourEvidence.completeFlaggedRestContour(gray, width, height, measures, notes,
                            staff, top, bottom, local, left, right, start, end, gap, false, true, false,
                            false, false, false, rows, false, null)) {
                completeSixteenth = true;
                minY = start;
                maxY = end;
            }
        }
        if (quarter && !sixteenth && !eighth && !thirtySecond && ordinary && !lowered
                && !quarterOnly && !noteDotRemoved && quarterBudget == null && staff.count() == 1
                && FlaggedRestContourEvidence.raisedDoubleFlag(
                        gray, width, left, right, minY, maxY, staff.top(), gap)
                && (gray == ownershipGray || ownershipGray != null && FlaggedRestContourEvidence.raisedDoubleFlag(
                        ownershipGray, width, left, right, minY, maxY, staff.top(), gap))) {
            sixteenth = true;
            completeSixteenth = true;
        }
        if (completeSixteenth) quarter = false;

        // The new full-depth bulb-only view is restricted to a complete two-bulb
        // rest. It cannot reinterpret existing deep eighth or quarter phases.
        if (deepLowered && bulbOnly && (!sixteenth || thirtySecond)) return;
        // A third staggered bulb adds width. Retain the ordinary contour and
        // foot checks below, and require the actual diagonal through all three.
        if (wideContour) {
            if (thirtySecond) {
                if (quarterBudget != null || !ordinary || lowered || bulbOnly
                        || right - left + 1 > 1.8f * gap
                        || !sameRestInk(gray, ownershipGray, width, left, right, minY, maxY)
                        || !descendingBulbShaft(gray, width, left, right, gap,
                                FlaggedRestContourEvidence.restBulbs(ink, line, top, minY, maxY, gap, false))) return;
            } else if (!sixteenth || quarter || half || whole) return;
        }
        if (sixteenth
                && !quarter
                && !half
                && !whole
                && !completeSixteenth
                && RestShaftEvidence.straightShafts(
                        gray, width, left, right, minY, maxY, line, top, gap, true, quarterBudget)
                && (!ordinary || lowered || deepLowered || gray != ownershipGray || quarterBudget != null
                        || FlaggedRestContourEvidence.sharedShaftWindow(gray, width, left, right, minY, maxY, line, top, gap)))
            return;
        if (!quarter
                && !half
                && !whole
                && !completeSixteenth
                && !FlaggedRestContourEvidence.completeFlaggedRestContour(
                        gray,
                        width,
                        height,
                        measures,
                        notes,
                        staff,
                        top,
                        bottom,
                        line,
                        left,
                        right,
                        minY,
                        maxY,
                        gap,
                        eighth,
                        sixteenth,
                        thirtySecond,
                        lowered,
                        deepLowered,
                        noteDotRemoved,
                        ink,
                        faintShapes,
                        quarterBudget)) {
            // An unusually short printed tail can leave two joined bulbs
            // outside the regular fractional-rest height ranges.
            if (!ordinary || lowered || deepLowered || bulbOnly || quarterOnly || thirtySecond
                    || noteDotRemoved || supportedCoreBounds != null || gray != ownershipGray
                    || quarterBudget != null || minY != firstInk || maxY != fullBottom
                    || !FlaggedRestContourEvidence.shortDoubleBulb(
                            gray, width, left, right, minY, maxY, staff.top(), gap)
                    || FlaggedRestContourEvidence.sharedShaftWindow(
                            gray, width, left, right, minY, maxY, line, top, gap)) return;
            sixteenth = true;
            eighth = false;
        }

        // Component isolation is only for contour classification. Printed-note,
        // voice, text and augmentation-dot ownership still use all original ink.
        boolean isolatedContour = gray != ownershipGray;
        gray = ownershipGray;
        if (eighth
                && deepLowered
                && ForteRestGuard.owns(gray, width, height, left, right, minY, maxY, gap)) return;
        if (eighth
                && deepLowered
                && FlaggedRestContourEvidence.eighthRestLetterRow(gray, width, height, left, right, minY, maxY, gap, false)) return;
        float centerX = (left + right) * .5f / width;
        float centerY = (minY + maxY) * .5f / height;
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            for (int m = 0; m < measures.size(); m++) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

                MeasureRegion region = measures.get(m);
                if (centerX <= region.left()
                        || centerX >= region.right()
                        || printedStaffCenter < region.top()
                        || printedStaffCenter > region.bottom()) continue;
                if (thirtySecond && quarterBudget == null
                        && (closingDividerOwnsShortRest(gray, width, height, staff,
                                left, right, minY, maxY, region.right() * width)
                        || shiftedDividerOwnsShortRest(gray, width, height, printedStaffCenter * height,
                                gap, left, right, minY, maxY, region))) return;
                if ((m > 0 && region.equals(measures.get(m - 1)))
                        || (m + 1 < measures.size() && region.equals(measures.get(m + 1)))) return;
                if (farRaised) {
                    boolean heldBelow = false;
                    {
                        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 64);
                        for (ScoreNoteEvent note : notes) {
                            if (quarterBudget != null)
                                FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                            if (note.measureIndex() == m
                                    && note.staffIndex() == staff.index()
                                    && note.staffCount() == staff.count()
                                    && (ScoreNoteTiming.hasIndependentSustain(note)
                                            || eighth && !sixteenth && !thirtySecond && !quarter && !half && !whole
                                            && note.pageY() * height > maxY + gap * 2.5f
                                                    && ShortRestVoiceEvidence.movingVoiceBelow(
                                                            gray, width, height, region, note, gap, quarterBudget)
                                            || quarter
                                                    && (ShortRestVoiceEvidence.movingVoiceBelow(
                                                                    gray,
                                                                    width,
                                                                    height,
                                                                    region,
                                                                    note,
                                                                    gap,
                                                                    quarterBudget)
                                                            || ShortRestVoiceEvidence.connectedUpStemVoice(
                                                                    gray,
                                                                    width,
                                                                    height,
                                                                    region,
                                                                    notes,
                                                                    note,
                                                                    gap,
                                                                    quarterBudget)))
                                    && note.pageY() * height > maxY + gap * .65f
                                    && Math.abs(
                                                    (region.left()
                                                                            + note
                                                                                            .positionInMeasure()
                                                                                    * (region
                                                                                                    .right()
                                                                                            - region
                                                                                                    .left()))
                                                                    * width
                                                            - (left + right) * .5f)
                                            < gap * .9f) {
                                heldBelow = true;
                                break;
                            }
                        }
                    }

                    if (!heldBelow && quarter)
                        heldBelow =
                                ShortRestVoiceEvidence.raisedQuarterAfterHeldVoice(
                                        gray, width, height, region, notes, m, staff, left, right,
                                        minY, maxY, gap);
                    if (!heldBelow) continue;
                    if (eighth && !sixteenth && !thirtySecond && !quarter && !half && !whole
                            && raisedCheckMark(ownershipGray, width, height, left, right, minY, maxY, gap))
                        return;
                }
                if (lowered && !half && !whole) {
                    boolean heldAbove = false;
                    {
                        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 64);
                        for (ScoreNoteEvent note : notes) {
                            if (quarterBudget != null)
                                FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                            if (note.measureIndex() == m
                                    && note.staffIndex() == staff.index()
                                    && note.staffCount() == staff.count()
                                    && note.pageY() * height < minY - gap * .7f
                                    && (ScoreNoteTiming.hasIndependentSustain(note)
                                            || ShortRestVoiceEvidence.movingVoiceAbove(
                                                    gray, width, height, region, note, gap)
                                            || quarter
                                                    && Math.abs(
                                                                    (region.left()
                                                                                            + note
                                                                                                            .positionInMeasure()
                                                                                                    * (region
                                                                                                                    .right()
                                                                                                            - region
                                                                                                                    .left()))
                                                                                    * width
                                                                            - (left + right) * .5f)
                                                            > gap * 1.8f)) {
                                heldAbove = true;
                                break;
                            }
                        }
                    }

                    if (!heldAbove
                            && !(quarter
                                    && StackedVoiceRestEvidence.above(
                                            result,
                                            m,
                                            staff.index(),
                                            staff.count(),
                                            region,
                                            width,
                                            height,
                                            left,
                                            right,
                                            minY,
                                            gap))
                            && !((eighth || sixteenth)
                                    && ShortRestVoiceEvidence.beamedVoiceAroundRest(
                                            gray, width, height, region, notes, m, staff, left,
                                            right, minY, maxY))
                            && !(isolatedContour
                                    && eighth
                                    && ShortRestVoiceEvidence.adjacentBeamedVoice(
                                            gray, width, height, region, notes, m, staff, left,
                                            right, minY))) continue;
                }
                {
                    if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 64);
                    for (ScoreNoteEvent note : notes) {
                        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                        if (eighth && !quarter && !half && !whole && !thirtySecond
                                && note.measureIndex() == m
                                && note.staffCount() == staff.count()
                                && Math.abs(note.staffIndex() - staff.index()) == 1
                                && note.kind() == ScoreNoteEvent.Kind.PITCHED
                                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                                && note.pageY() * height >= minY
                                && note.pageY() * height <= maxY
                                && Math.abs((region.left() + note.positionInMeasure()
                                        * (region.right() - region.left())) - centerX) * width
                                        <= gap * .25f) return;
                        if (note.measureIndex() == m
                                && note.staffIndex() == staff.index()
                                && note.staffCount() == staff.count()) {
                            float noteX =
                                    (region.left()
                                                    + note.positionInMeasure()
                                                            * (region.right() - region.left()))
                                            * width;
                            if ((eighth || sixteenth)
                                    && AccentedHeadRestOwnership.owns(
                                            gray,
                                            width,
                                            height,
                                            notes,
                                            note,
                                            left,
                                            right,
                                            minY,
                                            maxY,
                                            line,
                                            top,
                                            gap,
                                            quarterBudget)) return;
                            if (lowered
                                    && !ScoreNoteTiming.hasIndependentSustain(note)
                                    && (RestStaffRuleEdge.noteStem(
                                                    gray,
                                                    width,
                                                    height,
                                                    left,
                                                    right,
                                                    minY,
                                                    gap,
                                                    noteX,
                                                    note.pageY() * height)
                                            || FaintRestStemInk.owns(
                                                    gray,
                                                    width,
                                                    height,
                                                    notes,
                                                    note,
                                                    left,
                                                    right,
                                                    minY,
                                                    gap,
                                                    noteX,
                                                    note.pageY() * height,
                                                    quarterBudget))) return;
                            if (!ordinary
                                    && !lowered
                                    && !ScoreNoteTiming.hasIndependentSustain(note)
                                    && RestStaffRuleEdge.noteStemAbove(
                                            gray,
                                            width,
                                            height,
                                            left,
                                            right,
                                            maxY,
                                            gap,
                                            noteX,
                                            note.pageY() * height)) return;
                            if (noteX >= left - gap * .65f && noteX <= right + gap * .65f) {
                                // A rest may share an attack column with a separate held voice.
                                // Keep
                                // rejecting note fragments unless the whole rest is clear of its
                                // head.
                                float noteY = note.pageY() * height;
                                float restColumnOffset = noteX - (left + right) * .5f;
                                if (farRaised && eighth && !sixteenth && !thirtySecond && !quarter && !half && !whole
                                        && note.kind() == ScoreNoteEvent.Kind.PITCHED
                                        && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                                        && note.unbeamedDurationBeats() == 2 && note.beamCount() == 0
                                        && noteY - maxY > gap * 2.5f
                                        && (Math.abs(restColumnOffset) <= gap * .25f
                                            && DetachedAnnotationInk.downBowRest(
                                                    gray, width, height, left, minY, right, maxY, gap)
                                            || restColumnOffset > gap * .25f
                                                    && restColumnOffset <= gap * 1.1f
                                                    && FlaggedRestContourEvidence.raisedEighthRestInitial(
                                                            gray, width, height, left, right, minY, maxY, gap))) return;
                                boolean independentMovingVoice =
                                        !ordinary
                                                        && (lowered
                                                                || noteY > maxY + gap * .65f
                                                                        && ShortRestVoiceEvidence.movingVoiceBelow(
                                                                                gray,
                                                                                width,
                                                                                height,
                                                                                region,
                                                                                note,
                                                                                gap,
                                                                                quarterBudget)
                                                                || quarter
                                                                        && noteY > maxY + gap * .65f
                                                                        && ShortRestVoiceEvidence.connectedUpStemVoice(
                                                                                gray,
                                                                                width,
                                                                                height,
                                                                                region,
                                                                                notes,
                                                                                note,
                                                                                gap,
                                                                                quarterBudget))
                                                || ordinary
                                                        && noteY > maxY + gap * .65f
                                                        && (ShortRestVoiceEvidence.movingVoiceBelow(
                                                                        gray,
                                                                        width,
                                                                        height,
                                                                        region,
                                                                        note,
                                                                        gap,
                                                                        quarterBudget)
                                                                || quarter
                                                                        && ShortRestVoiceEvidence.connectedUpStemVoice(
                                                                                gray,
                                                                                width,
                                                                                height,
                                                                                region,
                                                                                notes,
                                                                                note,
                                                                                gap,
                                                                                quarterBudget));
                                if (!ScoreNoteTiming.hasIndependentSustain(note)
                                                && !independentMovingVoice
                                        || noteY >= minY - gap * .65f && noteY <= maxY + gap * .65f)
                                    return;
                            }
                            if (note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                                    && noteX > right
                                    && noteX < right + gap * 1.8f
                                    && note.pageY() * height >= minY
                                    && note.pageY() * height <= maxY
                                    && (!sixteenth
                                            || QuarterRestRasterEvidence.parallelSpines(
                                                    gray,
                                                    width,
                                                    left,
                                                    right,
                                                    minY,
                                                    maxY,
                                                    line,
                                                    top,
                                                    gap,
                                                    quarterBudget)
                                            || note.writtenAccidental()
                                                            == ScoreNoteEvent.ACCIDENTAL_SHARP
                                                    && (RestShaftEvidence.straightShafts(
                                                            gray,
                                                            width,
                                                            left,
                                                            right,
                                                            minY,
                                                            maxY,
                                                            line,
                                                            top,
                                                            gap,
                                                            true,
                                                            true,
                                                            quarterBudget)
                                                            || quarterBudget == null
                                                                    && Math.abs(note.pageY() * height - (minY + maxY) * .5f) < .2f * gap
                                                                    && PrintedLocalAccidentalInk.compactSharp(gray, ownershipGray,
                                                                            width, height, (left + right) * .5f, (minY + maxY) * .5f, gap)))) return;
                        }
                    }
                }

                if (quarter && lowered && !half && !whole) {
                    if (finiteProposal == null) {
                        finiteProposal = new RestFigureOrigins.ProposalOrigin(
                                gray, ownershipGray, width, height, top, bottom,
                                line, left, right, firstInk, fullBottom);
                    }
                    if (FiniteBeamQuarterOwnership.proposalOwnership(
                                        gray,
                                        width,
                                        height,
                                        region,
                                        notes,
                                        m,
                                        staff.index(),
                                        staff.count(),
                                        printedStaffCenter,
                                        gap,
                                        left,
                                        right,
                                        minY,
                                        maxY,
                                        finiteProposal)
                                == FiniteBeamQuarterOwnership.ProposalResult.OWNED) return;
                }
                List<InkDot> dots =
                        PrintedRestDotEvidence.augmentationDots(
                                gray, width, height, staff, right, region, notes, m, quarterBudget);
                double duration =
                        (whole
                                        ? 4
                                        : half
                                                ? 2
                                                : quarter
                                                        ? 1
                                                        : thirtySecond ? .125 : eighth ? .5 : .25)
                                * (dots.size() == 2 ? 1.75 : dots.size() == 1 ? 1.5 : 1);
                if (duration == .25 && sixteenth && ordinary && bulbOnly && !lowered && quarterBudget == null
                        && right < region.right() * width - gap * .5f
                        && clippedThirdBulb(gray, width, height, measures, notes, staff, left, right, minY, maxY, gap)
                        && (ownershipGray == gray || clippedThirdBulb(ownershipGray, width, height, measures, notes, staff,
                                left, right, minY, maxY, gap))) duration = .125;
                // The top flag of a 32nd rest reaches the first space. Search
                // there only when the usual second-space pass found no owner.
                if (duration == .125 && dots.isEmpty() && ordinary && !lowered && quarterBudget == null) {
                    var upper = new Staff(staff.top() - gap, staff.bottom() - gap, gap, staff.index(), staff.count());
                    var adjacent = PrintedRestDotEvidence.augmentationDots(
                            gray, width, height, upper, right, region, notes, m);
                    if (!adjacent.isEmpty() && adjacent.get(0).x() - right <= gap * .85f
                            && (gray == ownershipGray || ownershipGray != null && ownershipGray.length == gray.length
                                    && adjacent.equals(PrintedRestDotEvidence.augmentationDots(
                                            ownershipGray, width, height, upper, right, region, notes, m)))) {
                        dots = adjacent;
                        duration *= dots.size() == 2 ? 1.75 : 1.5;
                    }
                }
                if (ownershipGray != null && staff.count() > 1 && quarterBudget == null) {
                    float center = printedStaffCenter * height;
                    if (quarter && duration == 1 && staff.index() > 0
                            && RestShaftEvidence.dividerQuarter(ownershipGray, width, height,
                                    left, right, center, gap, region.left() * width)) return;
                    if (whole && duration == 4 && RestShaftEvidence.edgeFleck(ownershipGray,
                            width, height, left, right, minY, maxY, center, gap, region.right() * width)) return;
                    if (duration == .25 && !eighth && RestShaftEvidence.ledgerStem(ownershipGray,
                            width, height, left, right, minY, maxY, center, staff, m, region, notes)) return;
                }
                if (!ordinary && staff.count() > 1 && eighth && duration == .5 && quarterBudget == null
                        && (centerY - printedStaffCenter) * height > gap * 3.5f
                        && RestShaftEvidence.uprightLetter(gray, width, height, left, right, minY, maxY, gap)
                        && (ownershipGray == null || ownershipGray == gray
                                || RestShaftEvidence.uprightLetter(
                                        ownershipGray, width, height, left, right, minY, maxY, gap))) return;
                if (farRaised && staff.index() > 0 && eighth && duration == .5 && quarterBudget == null
                        && printedStaffCenter * height - centerY * height > 5.5f * gap
                        && RestShaftEvidence.textBelowStem(gray, width, height, left, right, minY, maxY, gap)
                        && (ownershipGray == null || ownershipGray == gray || RestShaftEvidence.textBelowStem(
                                ownershipGray, width, height, left, right, minY, maxY, gap))) return;
                if (quarter && duration == 1 && quarterBudget == null && right - left >= .75f * gap
                        && right - left <= 1.7f * gap && RestShaftEvidence.ownsQuarter(
                                gray, ownershipGray, width, height, Math.round(centerX * width),
                                Math.round(centerY * height), staff, m, region, notes)) return;
                ScoreRestEvent rest =
                        (quarterBudget == null || quarterBudget.allocate(1, 256)
                                ? new ScoreRestEvent(
                                        m,
                                        (centerX - region.left())
                                                / (region.right() - region.left()),
                                        centerY,
                                        (maxY - minY + 1f) / height,
                                        staff.index(),
                                        staff.count(),
                                        duration)
                                : null);
                ScoreRestEvent previousEdgeRest = null;
                if (edgeFallback) {
                    for (var candidate : result) {
                        if (candidate.measureIndex() != rest.measureIndex()
                                || candidate.staffIndex() != rest.staffIndex()
                                || candidate.staffCount() != rest.staffCount()
                                || Math.abs(candidate.positionInMeasure() - rest.positionInMeasure()) >= .018f)
                            continue;
                        if (previousEdgeRest != null) return;
                        previousEdgeRest = candidate;
                    }
                    if (previousEdgeRest != null) {
                        if (quarterBudget != null || !ordinary) return;
                        if (finiteProposal == null)
                            finiteProposal = new RestFigureOrigins.ProposalOrigin(
                                    gray, ownershipGray, width, height, top, bottom,
                                    line, left, right, firstInk, fullBottom);
                        if (!finiteProposal.direct
                                || !QuarterRestRasterEvidence.quarterOwnsRuleEdgeCrop(rest, previousEdgeRest, height,
                                        (region.right() - region.left()) * width, gap,
                                        staff.bottom(), top, line)) return;
                        result.remove(previousEdgeRest);
                        ScoreRestEvent removed = previousEdgeRest;
                        restDots.removeIf(dot -> dot.rest().equals(removed));
                    }
                }
                if (counter != null) {
                    if (finiteProposal == null) {
                        finiteProposal = new RestFigureOrigins.ProposalOrigin(
                                gray, ownershipGray, width, height, top, bottom,
                                line, left, right, firstInk, fullBottom);
                    }
                    if (counter.disproves(
                                eighth,
                                deepLowered,
                                ownershipGray,
                                width,
                                height,
                                notes,
                                finiteProposal,
                                left,
                                right,
                                minY,
                                maxY,
                                gap)) counter.record(rest);
                }
                if (rest.durationBeats() == 1 && result instanceof ContourRests contours)
                    FaintQuarterRestInk.putAbsent(
                            quarterBudget,
                            contours.bounds,
                            rest,
                            (quarterBudget == null
                                            || quarterBudget.allocate(
                                                    (Math.max(0L, (long) (4))) + 1,
                                                    32L * 1 + 8L * (Math.max(0L, (long) (4))))
                                    ? new int[] {left, right, minY, maxY}
                                    : null));
                if (quarterBudget != null
                        && rest.durationBeats() == .5
                        && result instanceof EighthContours e) {
                    FaintQuarterRestInk.charge(quarterBudget, 5, 64);
                    FaintQuarterRestInk.putAbsent(
                            quarterBudget, e.bounds, rest, new int[] {left, right, minY, maxY});
                }
                FaintQuarterRestInk.add(quarterBudget, result, rest);
                {
                    if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 64);
                    for (InkDot dot : dots) {
                        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                        FaintQuarterRestInk.add(
                                quarterBudget,
                                restDots,
                                (quarterBudget == null || quarterBudget.allocate(1, 256)
                                        ? new RestDot(dot.x(), dot.y(), rest)
                                        : null));
                    }
                }

                return;
            }
        }
    }

    // A gap twice the preceding stride after a short attack nominates a
    // search point, never a rest. Both rasters must independently locate
    // the full glyph there. Collapse only a tightly aligned closing chord.
    private static int interiorEighthGap(List<ScoreNoteEvent> notes,float span,float gap) {
        if (notes.size()>16 || gap<8 || gap>28) return -1;
        int ticks=0,slot=-1;
        for (int i=0;i<notes.size();i++) {
            var n=notes.get(i);
            if (n.tiedFromPrevious() || n.boundaryTies()!=0 || n.augmentationDots()!=0
                    || n.leadingRestBeats()!=0 || n.followingRestBeats()!=0
                    || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || n.beamCount()>2) return -1;
            double value=ScoreNoteTiming.writtenDurationBeats(n);
            if (value!=.25 && value!=.5 && value!=1 && value!=2) return -1;
            if (i>0) {
                var prev=notes.get(i-1);
                float distance=(n.positionInMeasure()-prev.positionInMeasure())*span;
                if (distance<=.26f*gap && i==notes.size()-1 && value>=1
                        && prev.staffStep()!=n.staffStep() && prev.stemDirection()==n.stemDirection()
                        && ScoreNoteTiming.writtenDurationBeats(prev)==value) continue;
                if (distance<1.5f*gap) return -1;
                if (i>=2 && value>=1 && prev.beamCount()==1) {
                    float stride=(prev.positionInMeasure()-notes.get(i-2).positionInMeasure())*span;
                    if (distance>=1.84f*stride && distance<=2.16f*stride) {
                        if (slot!=-1) return -1;
                        slot=i;
                    }
                }
            }
            ticks+=(int)(value*4);
        }
        return ticks>=6 && ticks<=22 && ticks%4==2?slot:-1;
    }

    /** A shifted tracked phase can hide a rest between an opening quarter and a printed run. */
    static List<ScoreRestEvent> recoverLocallyFramedEighths(
            List<ScoreRestEvent> rests, List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            List<Staff> staffs, byte[] labels, byte[] gray, byte[] source, int width, int height) {
        if (source == null || gray == null || source == gray || source.length != gray.length
                || labels == null || labels.length != gray.length || gray.length != (long) width * height
                || staffs.stream().noneMatch(s -> s.count() == 1 && s.pitchTrack() != null))
            return rests;
        var byMeasure = new java.util.HashMap<Integer, List<ScoreNoteEvent>>();
        for (var note : notes)
            byMeasure.computeIfAbsent(note.measureIndex(), ignored -> new ArrayList<>()).add(note);
        var occupied = new java.util.HashSet<Integer>();
        for (var rest : rests) occupied.add(rest.measureIndex());
        var recovered = new ArrayList<ScoreRestEvent>();
        for (var entry : byMeasure.entrySet()) {
            int measure = entry.getKey();
            var voice = entry.getValue();
            if (measure < 0 || measure >= measures.size() || occupied.contains(measure)
                    || voice.size() < 4 || voice.stream().anyMatch(n -> n.staffCount() != 1
                            || n.staffIndex() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                            || n.crossStaffBeam() || n.tupletDivisor() != 1
                            || (n.articulations() & NoteOrnament.GRACE) != 0)) continue;
            voice.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var first = voice.get(0);
            boolean quarterAndRun = plainQuarter(first)
                    && voice.subList(1, voice.size()).stream().allMatch(n ->
                            n.beamCount() == 2 && n.augmentationDots() == 0);
            var bar = measures.get(measure);
            float span = (bar.right() - bar.left()) * width;
            float nominal = (bar.bottom() - bar.top()) * height / 8.2f;
            int chord = splitChordAttack(voice, span, nominal);
            boolean openingChord = chord > 0 || voice.size() == 5
                    && voice.subList(0, 2).stream().allMatch(n ->
                            n.beamCount() == 1 && n.augmentationDots() == 0)
                    && voice.subList(2, 5).stream().allMatch(SixteenthRestDetector::plainQuarter);
            int slot = quarterAndRun || openingChord ? -1
                    : interiorEighthGap(voice,span,(bar.bottom()-bar.top())*height/8.2f);
            if (!quarterAndRun && !openingChord && slot<0) continue;
            float opening = openingChord
                    ? (first.positionInMeasure() + voice.get(1).positionInMeasure()) * .5f
                    : first.positionInMeasure();
            if (slot>0) opening=voice.get(slot-1).positionInMeasure();
            int following = slot > 0 ? slot : chord > 0 ? chord : openingChord ? 2 : 1;
            float distance = (voice.get(following).positionInMeasure() - opening) * span;
            float x = bar.left() * width + opening * span + distance * .5f;
            for (var staff : staffs) {
                float center = (staff.top() + staff.bottom()) * .5f / height;
                if (staff.count() != 1 || staff.index() != 0 || staff.pitchTrack() == null
                        || center < bar.top() || center > bar.bottom()) continue;
                var tracked = PrintedRestFrameEvidence.restFrame(staff, x);
                float gap = tracked[1];
                if (gap < 8 || distance < gap * (chord > 0 ? 4 : 5) || distance > gap * 11
                        || openingChord && (voice.get(1).positionInMeasure() - first.positionInMeasure())
                                * span > gap * .26f) continue;
                float hint = tracked[0];
                if (slot > 0) {
                    // The tracked staff can lag behind a local bend. Project
                    // both flanking heads to the bottom line. Agreement only
                    // seeds the search. Both scans still have to find all five rules.
                    var left = voice.get(slot - 1);
                    var right = voice.get(slot);
                    float before = left.pageY() * height + left.staffStep() * gap * .5f;
                    float after = right.pageY() * height + right.staffStep() * gap * .5f;
                    if (Math.abs(before - after) > .9f * gap
                            || Math.abs(before - hint) > gap || Math.abs(after - hint) > gap) continue;
                    hint = (before + after) * .5f;
                }
                var a = PrintedEighthRestRecovery.localFramedEighth(labels, gray, width, height, measures, notes, measure,
                        x, hint, gap, 1, false, !openingChord && slot<0, chord > 0);
                if (a == null) continue;
                var b = PrintedEighthRestRecovery.localFramedEighth(labels, source, width, height, measures, notes, measure,
                        x, hint, gap, 1, false, !openingChord && slot<0, chord > 0);
                if (b != null && Math.abs(a.positionInMeasure() - b.positionInMeasure()) * span <= gap * .16f
                        && Math.abs(a.pageY() - b.pageY()) * height <= gap * .16f) {
                    recovered.add(a);
                    break;
                }
            }
        }
        if (recovered.isEmpty()) return rests;
        recovered.addAll(rests);
        recovered.sort(java.util.Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return List.copyOf(recovered);
    }

    // An eighth chord followed by a quarter chord can leave a slot for
    // a printed rest. Head count is independent of each chord's duration.
    private static int splitChordAttack(List<ScoreNoteEvent> notes, float span, float gap) {
        if (notes.size() < 4 || notes.size() > 10 || !(gap >= 8 && gap <= 28)) return -1;
        int split = 0;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.tiedFromPrevious() || n.boundaryTies() != 0 || n.augmentationDots() != 0
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return -1;
            if (n.beamCount() == 1 && split == 0) {
                // In a narrow bar the physical tolerance can span distinct clock
                // onsets. Preserve the later shaft alignment and rest ownership.
                float offset = n.positionInMeasure() - notes.get(0).positionInMeasure();
                if (offset > ScoreNoteTiming.SAME_ONSET_POSITION || offset * span > .26f * gap) return -1;
            } else {
                if (!plainQuarter(n) || i < 2) return -1;
                if (split == 0) split = i;
                if ((n.positionInMeasure() - notes.get(split).positionInMeasure()) * span > .34f * gap) return -1;
            }
        }
        return split > 0 && notes.size() - split >= 2 ? split : -1;
    }

    private static boolean plainQuarter(ScoreNoteEvent note) {
        return note.beamCount() == 0 && note.unbeamedDurationBeats() == 1 && note.augmentationDots() == 0;
    }

    /** Quarter rests have a narrow zigzag above a left-facing lower hook. */
    private static boolean quarterRest(
            byte[] gray,
            int width,
            Staff staff,
            int top,
            boolean[] line,
            int left,
            int right,
            int minY,
            int maxY) {
        return quarterRest(gray, width, staff, top, line, left, right, minY, maxY, null);
    }

    private static boolean quarterRest(
            byte[] gray,
            int width,
            Staff staff,
            int top,
            boolean[] line,
            int left,
            int right,
            int minY,
            int maxY,
            FaintQuarterRestInk.Budget quarterBudget) {
        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

        return quarterRest(
                gray, width, staff, top, line, left, right, minY, maxY, false, quarterBudget);
    }

    private static boolean quarterRest(
            byte[] gray,
            int width,
            Staff staff,
            int top,
            boolean[] line,
            int left,
            int right,
            int minY,
            int maxY,
            boolean pairedContours) {
        return quarterRest(
                gray, width, staff, top, line, left, right, minY, maxY, pairedContours, null);
    }

    private static boolean quarterRest(
            byte[] gray,
            int width,
            Staff staff,
            int top,
            boolean[] line,
            int left,
            int right,
            int minY,
            int maxY,
            boolean pairedContours,
            FaintQuarterRestInk.Budget quarterBudget) {
        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

        if (quarterBudget == null) {
            // Contrast requires the original height to fit, and trimming can only
            // shrink it. An oversized body is rejected before any trimming.
            int bodyHeight = maxY - minY + 1;
            float gap = staff.gap();
            if (bodyHeight < gap * 2.1f || bodyHeight > gap * 3.6f) return false;
        }

        if (quarterRestMasked(
                gray,
                width,
                staff,
                top,
                line,
                left,
                right,
                minY,
                maxY,
                pairedContours,
                quarterBudget)) return true;
        var contrast =
                QuarterRestRuleContrast.view(
                        gray,
                        width,
                        gray.length / width,
                        staff,
                        left,
                        right,
                        minY,
                        maxY,
                        top,
                        line,
                        quarterBudget);
        if (contrast != null
                && quarterRestMasked(
                        contrast.gray(),
                        contrast.width(),
                        (quarterBudget == null || quarterBudget.allocate(1, 256)
                                ? new Staff(
                                        contrast.top(),
                                        contrast.bottom(),
                                        contrast.gap(),
                                        staff.index(),
                                        staff.count())
                                : null),
                        0,
                        (quarterBudget == null
                                        || quarterBudget.allocate(
                                                (Math.max(0L, (long) (contrast.height()))) + 1,
                                                32L * 1
                                                        + 8L
                                                                * (Math.max(
                                                                        0L,
                                                                        (long)
                                                                                (contrast
                                                                                        .height()))))
                                ? new boolean[contrast.height()]
                                : null),
                        contrast.left(),
                        contrast.right(),
                        contrast.first(),
                        contrast.last(),
                        pairedContours,
                        quarterBudget)) return true;
        float gap = staff.gap();
        int height = gray.length / width, margin = Math.max(4, Math.round(gap * 2));
        if (left - margin < 0 || right + margin >= width) return false;
        boolean budgeted = quarterBudget != null;
        float minimumFlankInk = margin * .8f;
        boolean[] local =
                (quarterBudget == null
                                || quarterBudget.allocate(
                                        (Math.max(0L, (long) (line.length))) + 1,
                                        32L * 1 + 8L * (Math.max(0L, (long) (line.length))))
                        ? new boolean[line.length]
                        : null);
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            for (int rule = 0; rule < 5; rule++) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

                float expected = staff.top() + rule * gap;
                boolean found = false;
                {
                    if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                    for (int y = Math.max(0, (int) Math.floor(expected - gap * .35f));
                            y <= Math.min(height - 1, (int) Math.ceil(expected + gap * .35f));
                            y++) {
                        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

                        int row = y * width;
                        boolean both;
                        // A successful local reservation pays both original setup and pixel costs.
                        boolean prepaid = budgeted && row + left - margin >= 0
                                && row + (long) right + margin < gray.length
                                && right >= 0 && left <= width
                                && quarterBudget.tryPrepayLocal(2L * (margin + 1L));
                        if (budgeted && !prepaid) {
                            int ln = 0, rn = 0;
                            FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                            for (int x = left - margin; x < left; x++) {
                                FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                                if ((gray[row + x] & 255) < 170) ln++;
                            }
                            FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                            for (int x = right + 1; x <= right + margin; x++) {
                                FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                                if ((gray[row + x] & 255) < 170) rn++;
                            }
                            both = ln >= minimumFlankInk && rn >= minimumFlankInk;
                        } else {
                            both = quarterRuleFlank(gray, row + left - margin, margin, minimumFlankInk)
                                    && quarterRuleFlank(gray, row + right + 1, margin, minimumFlankInk);
                        }

                        if (both) {
                            found = true;
                            if (y >= top && y - top < local.length) local[y - top] = true;
                        }
                    }
                }

                if (!found) return false;
            }
        }

        if (quarterRestMasked(
                gray,
                width,
                staff,
                top,
                local,
                left,
                right,
                minY,
                maxY,
                pairedContours,
                quarterBudget)) return true;
        // Ownership uses the outer bounds: a trimmed core cannot authorize an oversized glyph.
        if (maxY - minY + 1 > gap * 3.6f) return false;
        int cw = right - left + 1 + 2 * margin, ch = line.length;
        byte[] core =
                (quarterBudget == null
                                || quarterBudget.allocate(
                                        (Math.max(0L, (long) (cw * ch))) + 1,
                                        32L * 1 + 8L * (Math.max(0L, (long) (cw * ch))))
                        ? new byte[cw * ch]
                        : null);
        int accepted = 0;
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 64);
            for (int threshold :
                    (quarterBudget == null
                                    || quarterBudget.allocate(
                                            (Math.max(0L, (long) (3))) + 1,
                                            32L * 1 + 8L * (Math.max(0L, (long) (3))))
                            ? new int[] {140, 115, 90}
                            : null)) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                if (!budgeted && threshold == 90 && accepted == 0) return false;

                if (threshold == 140
                        && !QuarterRestRasterEvidence.isolatedQuarterContour(
                                gray,
                                width,
                                left,
                                right,
                                minY,
                                maxY,
                                local,
                                top,
                                gap,
                                quarterBudget)) continue;
                boolean[] coreRules =
                        (quarterBudget == null
                                        || quarterBudget.allocate(
                                                (Math.max(0L, (long) (ch))) + 1,
                                                32L * 1 + 8L * (Math.max(0L, (long) (ch))))
                                ? new boolean[ch]
                                : null);
                int lo = ch, hi = -1;
                {
                    if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                    for (int y = 0; y < ch; y++) {
                        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

                        int ln = 0, rn = 0;
                        boolean bodyInk = false;
                        if (budgeted) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                        int start = (y + top) * width + left - margin;
                        int target = y * cw;
                        boolean prepaid = !budgeted || (start >= 0 && cw >= 0
                                && start + (long) cw <= gray.length
                                && target >= 0 && target + (long) cw <= core.length
                                && quarterBudget.tryPrepayLocal(cw));
                        for (int x = 0, source = start, pixel = target; x < cw;
                                x++, source++, pixel++) {
                            if (!prepaid) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                            int value = gray[source] & 255;
                            core[pixel] = (byte) (value < threshold ? value : 255);
                            if (value < threshold) {
                                if (x < margin) ln++;
                                if (x >= cw - margin) rn++;
                                else if (x >= margin) bodyInk = true;
                            }
                        }

                        coreRules[y] = ln >= minimumFlankInk && rn >= minimumFlankInk;
                        if (!coreRules[y] && y + top >= minY && y + top <= maxY) {
                            if (budgeted) {
                                // The threshold pass already measured the body. Preserve the
                                // original debits, including incremental parent and refusal paths.
                                FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                                int columns = Math.max(0, cw - 2 * margin);
                                if (!quarterBudget.tryPrepayLocal(columns))
                                    for (int x = 0; x < columns; x++)
                                        FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                            }
                            if (bodyInk) {
                                lo = Math.min(lo, y);
                                hi = Math.max(hi, y);
                            }
                        }
                    }
                }

                if (lo <= hi
                        && quarterRestMasked(
                                core,
                                cw,
                                (quarterBudget == null || quarterBudget.allocate(1, 256)
                                        ? new Staff(
                                                staff.top() - top,
                                                staff.bottom() - top,
                                                gap,
                                                staff.index(),
                                                staff.count())
                                        : null),
                                0,
                                coreRules,
                                margin,
                                cw - margin - 1,
                                lo,
                                hi,
                                pairedContours,
                                quarterBudget)) {
                    accepted++;
                    if (!budgeted && accepted == 2) return true;
                }
            }
        }

        return accepted >= 2;
    }

    private static boolean quarterRuleFlank(byte[] gray, int start, int length, float minimumInk) {
        int end = start + length, ink = 0;
        for (int at = start; at < end; at++) {
            if ((gray[at] & 255) < 170 && ++ink >= minimumInk) return true;
            if (ink + end - at - 1 < minimumInk) return false;
        }
        return false;
    }

    private static boolean quarterRestMasked(
            byte[] gray,
            int width,
            Staff staff,
            int top,
            boolean[] line,
            int left,
            int right,
            int minY,
            int maxY) {
        return quarterRestMasked(gray, width, staff, top, line, left, right, minY, maxY, null);
    }

    private static boolean quarterRestMasked(
            byte[] gray,
            int width,
            Staff staff,
            int top,
            boolean[] line,
            int left,
            int right,
            int minY,
            int maxY,
            FaintQuarterRestInk.Budget quarterBudget) {
        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

        return quarterRestMasked(
                gray, width, staff, top, line, left, right, minY, maxY, false, quarterBudget);
    }

    private static boolean quarterRestMasked(
            byte[] gray,
            int width,
            Staff staff,
            int top,
            boolean[] line,
            int left,
            int right,
            int minY,
            int maxY,
            boolean pairedContours) {
        return quarterRestMasked(
                gray, width, staff, top, line, left, right, minY, maxY, pairedContours, null);
    }

    private static boolean quarterRestMasked(
            byte[] gray,
            int width,
            Staff staff,
            int top,
            boolean[] line,
            int left,
            int right,
            int minY,
            int maxY,
            boolean pairedContours,
            FaintQuarterRestInk.Budget quarterBudget) {
        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

        float gap = staff.gap();
        int h = maxY - minY + 1;
        if (h < gap * 2.1f
                || h > gap * 3.6f
                || minY < staff.top() + gap * .2f
                || minY > staff.top() + gap * 1.1f
                || maxY + 1 < Math.floor(staff.bottom() - gap * 1.2f)
                || maxY > staff.bottom() - gap * .1f) return false;
        double[] centers =
                (quarterBudget == null
                                || quarterBudget.allocate(
                                        (Math.max(0L, (long) (h))) + 1,
                                        32L * 1 + 8L * (Math.max(0L, (long) (h))))
                        ? new double[h]
                        : null);
        FaintQuarterRestInk.fill(quarterBudget, centers, Double.NaN);
        double[]
                leftEdges =
                        (quarterBudget == null
                                        || quarterBudget.allocate(
                                                (Math.max(0L, (long) (h))) + 1,
                                                32L * 1 + 8L * (Math.max(0L, (long) (h))))
                                ? new double[h]
                                : null),
                rightEdges =
                        (quarterBudget == null
                                        || quarterBudget.allocate(
                                                (Math.max(0L, (long) (h))) + 1,
                                                32L * 1 + 8L * (Math.max(0L, (long) (h))))
                                ? new double[h]
                                : null);
        FaintQuarterRestInk.fill(quarterBudget, leftEdges, Double.NaN);
        FaintQuarterRestInk.fill(quarterBudget, rightEdges, Double.NaN);
        boolean[] observedRows =
                (quarterBudget == null
                                || quarterBudget.allocate(
                                        (Math.max(0L, (long) (h))) + 1,
                                        32L * 1 + 8L * (Math.max(0L, (long) (h))))
                        ? new boolean[h]
                        : null);
        int widest = 0;
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            for (int y = minY; y <= maxY; y++) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                if (!line[y - top]) {
                    int n = 0;
                    double sum = 0;
                    {
                        int row = y * width + left;
                        long rowWidth = (long) right - left + 1;
                        boolean prepaid = quarterBudget == null || (row >= 0 && rowWidth >= 0
                                && row + rowWidth <= gray.length
                                && quarterBudget.tryPrepayLocal(1 + rowWidth));
                        if (!prepaid) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                        for (int x = left; x <= right; x++, row++) {
                            if (!prepaid) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                            if ((gray[row] & 255) < 170) {
                                if (n == 0) leftEdges[y - minY] = x - left;
                                rightEdges[y - minY] = x - left;
                                n++;
                                sum += x - left;
                            }
                        }
                    }

                    if (n > 0) {
                        centers[y - minY] = sum / n;
                        observedRows[y - minY] =
                                rightEdges[y - minY] - leftEdges[y - minY] + 1 == n;
                    }
                    widest = Math.max(widest, n);
                }
            }
        }

        if (widest < gap * .65f) return false;
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            int nextObserved = 0;
            for (int i = 0; i < h; i++) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                if (!Double.isFinite(centers[i])) {
                    int a = i - 1, b = i + 1;
                    boolean prepaid = false;
                    if (quarterBudget == null && a < 0) return false;
                    if (quarterBudget == null || (a >= 0 && Double.isFinite(centers[a])
                            && quarterBudget.canPrepayLocal(2L + h - b))) {
                        if (nextObserved <= i) {
                            nextObserved = b;
                            while (nextObserved < h && !Double.isFinite(centers[nextObserved]))
                                nextObserved++;
                        }
                        // The old lookahead charges once per skipped row and once per search.
                        prepaid = quarterBudget == null
                                || quarterBudget.tryPrepayLocal(2L + nextObserved - b);
                        if (prepaid) b = nextObserved;
                    }
                    if (quarterBudget != null && !prepaid) {
                        FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                        while (a >= 0 && !Double.isFinite(centers[a])) {
                            FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                            a--;
                        }
                        FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                        while (b < h && !Double.isFinite(centers[b])) {
                            FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                            b++;
                        }
                    }

                    if (a < 0 || b >= h) return false;
                    centers[i] = centers[a] + (centers[b] - centers[a]) * (i - a) / (b - a);
                    leftEdges[i] = leftEdges[a] + (leftEdges[b] - leftEdges[a]) * (i - a) / (b - a);
                    rightEdges[i] =
                            rightEdges[a] + (rightEdges[b] - rightEdges[a]) * (i - a) / (b - a);
                }
            }
        }

        double a = QuarterRestRasterEvidence.bandCenter(centers, 0, .18, quarterBudget),
                b = QuarterRestRasterEvidence.bandCenter(centers, .22, .38, quarterBudget),
                c = QuarterRestRasterEvidence.bandCenter(centers, .43, .58, quarterBudget),
                d = QuarterRestRasterEvidence.bandCenter(centers, .62, .73, quarterBudget),
                e = QuarterRestRasterEvidence.bandCenter(centers, .80, .91, quarterBudget),
                f = QuarterRestRasterEvidence.bandCenter(centers, .94, 1, quarterBudget);
        if (b - a > gap * .10
                && b > c
                && b - c + .5 > gap * .055
                && d > c
                && d - c + .5 > gap * .055
                && d - e > gap * .12
                && f - e > gap * .10) return true;
        // Some engravings end the lower hook with a straight downstroke, without a curled foot.
        double hookRight = -Double.MAX_VALUE, hookLeft = Double.MAX_VALUE;
        int window = Math.max(2, Math.round(gap * .18f));
        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            for (int i = (int) (h * .58); i + window <= h * .80; i++) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

                double mean = 0;
                {
                    if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                    for (int j = 0; j < window; j++) {
                        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                        mean += centers[i + j];
                    }
                }

                hookRight = Math.max(hookRight, mean / window);
            }
        }

        {
            if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
            for (int i = (int) (h * .78); i + window <= h * .94; i++) {
                if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);

                double mean = 0;
                {
                    if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                    for (int j = 0; j < window; j++) {
                        if (quarterBudget != null) FaintQuarterRestInk.charge(quarterBudget, 1, 0);
                        mean += centers[i + j];
                    }
                }

                hookLeft = Math.min(hookLeft, mean / window);
            }
        }

        return b - a > gap * .10
                        && b - c > gap * .055
                        && hookRight - c > gap * .08
                        && hookRight - hookLeft > gap * .18
                        && f - hookLeft >= -gap * .06
                        && f - hookLeft < gap * .15
                || QuarterRestRasterEvidence.shortQuarterHook(a, b, c, hookRight, hookLeft, f, gap, quarterBudget)
                        && QuarterRestRasterEvidence.hasContrastedInk(
                                gray, width, left, right, minY, maxY, line, top, gap, quarterBudget)
                        && !QuarterRestRasterEvidence.parallelSpines(
                                gray, width, left, right, minY, maxY, line, top, gap, quarterBudget)
                || (CompactQuarterRestContour.matches(centers, gap, quarterBudget)
                                || (CompactQuarterRestContour.matchesNarrow(
                                                centers, gap, quarterBudget)
                                        && QuarterRestRasterEvidence.isolatedQuarterContour(
                                                gray,
                                                width,
                                                left,
                                                right,
                                                minY,
                                                maxY,
                                                line,
                                                top,
                                                gap,
                                                quarterBudget))
                                || CompactQuarterRestContour.leftSilhouette(
                                        leftEdges, rightEdges, gap, quarterBudget))
                        && QuarterRestRasterEvidence.hasContrastedInk(
                                gray, width, left, right, minY, maxY, line, top, gap, quarterBudget)
                || pairedContours
                        && CompactQuarterRestContour.pairedSilhouette(
                                leftEdges, rightEdges, observedRows, gap, quarterBudget)
                        && CompactQuarterRestContour.connectedInk(
                                gray, width, left, right, minY, maxY, quarterBudget)
                        && QuarterRestRasterEvidence.isolatedQuarterContour(
                                gray, width, left, right, minY, maxY, line, top, gap, quarterBudget)
                        && QuarterRestRasterEvidence.hasContrastedInk(
                                gray, width, left, right, minY, maxY, line, top, gap, quarterBudget)
                        && !QuarterRestRasterEvidence.parallelSpines(
                                gray,
                                width,
                                left,
                                right,
                                minY,
                                maxY,
                                line,
                                top,
                                gap,
                                quarterBudget);
    }

    /** One optional invocation, with no authority beyond its actual caller descriptors. */
    private static final class FaintRecovery {
        final byte[] raw;
        final int width, height;
        final List<MeasureRegion> measures;
        final List<ScoreNoteEvent> notes;
        final FaintQuarterRestInk.Budget budget;
        final ArrayList<FaintView> views;
        final ArrayList<FaintPending> pending;
        boolean aborted;

        static FaintRecovery open(
                byte[] raw,
                int width,
                int height,
                List<MeasureRegion> measures,
                List<Staff> staffs,
                List<ScoreNoteEvent> notes) {
            if (raw == null
                    || width <= 0
                    || width > 8192
                    || height <= 0
                    || (long) width * height > 20_000_000
                    || raw.length != (long) width * height
                    || measures == null
                    || staffs == null
                    || notes == null
                    || measures.size() > 4096
                    || staffs.size() > 64
                    || notes.size() > 4096) return null;
            // Fixed meter bootstrap is bounded before allocation by these constant limits.
            var budget = new FaintQuarterRestInk.Budget(64_000_000, 64_000_000);
            if (!budget.prepay(16, 1024)) return null;
            return new FaintRecovery(raw, width, height, measures, notes, budget);
        }

        FaintRecovery(
                byte[] raw,
                int width,
                int height,
                List<MeasureRegion> measures,
                List<ScoreNoteEvent> notes,
                FaintQuarterRestInk.Budget budget) {
            this.raw = raw;
            this.width = width;
            this.height = height;
            this.measures = measures;
            this.notes = notes;
            this.budget = budget;
            views = new ArrayList<>();
            pending = new ArrayList<>();
        }

        void pay(long work, long bytes) {
            FaintQuarterRestInk.charge(budget, work, bytes);
        }

        void abort() {
            aborted = true;
        }

        // Called once from the actual existing rectifier, after its genuine identity binding.
        FaintView rectified(
                byte[] flat,
                int flatHeight,
                List<MeasureRegion> mappedMeasures,
                List<ScoreNoteEvent> mappedNotes,
                List<ScoreNoteEvent> mappedSources,
                Staff frame,
                Staff source,
                int first,
                float[] originBottoms) {
            if (aborted) return null;
            try {
                pay(8, 0);
                if (views.size() >= 64
                        || originBottoms == null
                        || originBottoms.length != width
                        || mappedNotes.size() > 4096
                        || mappedMeasures.size() != measures.size()
                        || mappedSources == null
                        || mappedNotes.size() != notes.size()
                        || mappedSources.size() != notes.size()) {
                    abort();
                    return null;
                }
                // The existing rectifier may filter invalid measure indices. Such an owner
                // must remain a rival: require its actual ordered source-ordinal receipt,
                // including duplicate occurrences, rather than trusting the filtered view.
                pay(1, 0);
                for (int ordinal = 0; ordinal < notes.size(); ordinal++) {
                    pay(1, 0);
                    if (mappedSources.get(ordinal) != notes.get(ordinal)) {
                        abort();
                        return null;
                    }
                }
                // This storage was already allocated by the legacy rectifier. Its NEW retention
                // includes the worst original per-head bottoms clone and identity metadata.
                pay(
                        32L + mappedNotes.size() + mappedMeasures.size(),
                        1024L
                                + flat.length
                                + 8L * width
                                + (512L + 8L * width) * mappedNotes.size()
                                + 128L * mappedMeasures.size());
                var view =
                        new FaintView(
                                flat,
                                flatHeight,
                                mappedMeasures,
                                mappedNotes,
                                frame,
                                source,
                                first,
                                originBottoms);
                FaintQuarterRestInk.add(budget, views, view);
                return view;
            } catch (FaintQuarterRestInk.Refusal refusal) {
                abort();
                return null;
            }
        }

        FaintView straight(
                byte[] input,
                int h,
                List<MeasureRegion> regions,
                List<ScoreNoteEvent> heads,
                Staff staff) {
            for (int i = 0; i < views.size(); i++) {
                pay(1, 0);
                var view = views.get(i);
                if (view.raw == input && view.frame == staff) return view;
            }
            if (views.size() >= 64) {
                abort();
                return null;
            }
            pay(16, 512);
            var view = new FaintView(input, h, regions, heads, staff, null, 0, null);
            FaintQuarterRestInk.add(budget, views, view);
            return view;
        }

        void capture(
                FaintView view,
                byte[] input,
                int h,
                List<MeasureRegion> regions,
                List<ScoreNoteEvent> heads,
                Staff staff,
                int top,
                int bottom,
                boolean[] mask,
                int left,
                int right,
                int[] columns) {
            if (aborted) return;
            try {
                pay(16, 0);
                if (right - left + 1 < staff.gap() * .35f || right - left + 1 > staff.gap() * 2f)
                    return;
                if (view == null) view = straight(input, h, regions, heads, staff);
                if (view == null) return;
                if (view.raw != input
                        || view.frame != staff
                        || view.notes != heads
                        || view.measures != regions) {
                    abort();
                    return;
                }
                if (!view.opened) {
                    view.opened = true;
                    view.scan =
                            FaintQuarterRestInk.open(
                                    input,
                                    width,
                                    h,
                                    staff.top(),
                                    staff.bottom(),
                                    staff.gap(),
                                    budget);
                }
                if (budget.exhausted) {
                    abort();
                    return;
                }
                if (view.scan == null) return;
                var seed = view.scan.seed(left, right, top, bottom, mask, columns);
                if (budget.exhausted) {
                    abort();
                    return;
                }
                if (seed == null) return;
                if (pending.size() >= 4096) {
                    abort();
                    return;
                }
                pay(4, 128);
                FaintQuarterRestInk.add(budget, pending, new FaintPending(view, seed));
            } catch (FaintQuarterRestInk.Refusal refusal) {
                abort();
            }
        }

        Detection finish(Detection legacy) {
            if (aborted || budget.exhausted || pending.isEmpty()) return legacy;
            try {
                if (legacy.rests().size() > 4096) return legacy;
                pay(16, 256);
                var accepted = new ArrayList<ScoreRestEvent>();
                for (int index = 0; index < pending.size(); index++) {
                    pay(1, 0);
                    var proposal = pending.get(index);
                    var view = proposal.view;
                    var candidate = view.scan.candidate(proposal.seed);
                    if (budget.exhausted) throw new FaintQuarterRestInk.Refusal();
                    if (candidate == null) continue;
                    int left = candidate.left + candidate.x0, right = candidate.left + candidate.x1;
                    int top = candidate.top + candidate.y0, bottom = candidate.top + candidate.y1;
                    var frame =
                            QuarterRestLocalBody.frame(
                                    view.raw, width, view.height, left, right, view.frame, budget);
                    if (frame == null
                            || Math.abs(frame[0] - view.frame.bottom()) > view.frame.gap() * .2f
                            || Math.abs(frame[1] - view.frame.gap()) > view.frame.gap() * .12f)
                        continue;
                    // Full actual same-call head roster. Projection is veto-only, never ownership.
                    boolean rival = false;
                    for (int n = 0; n < view.notes.size(); n++) {
                        pay(1, 0);
                        var head = view.notes.get(n);
                        if (head.measureIndex() < 0
                                || head.measureIndex() >= view.measures.size()) {
                            rival = true;
                            break;
                        }
                        var region = view.measures.get(head.measureIndex());
                        float x =
                                (region.left()
                                                + head.positionInMeasure()
                                                        * (region.right() - region.left()))
                                        * width;
                        float y = head.pageY() * view.height;
                        if (!Float.isFinite(x) || !Float.isFinite(y)) {
                            rival = true;
                            break;
                        }
                        if (x >= left - view.frame.gap() * .3f
                                && x <= right + view.frame.gap() * .3f
                                && y >= top - view.frame.gap() * .5f
                                && y <= bottom + view.frame.gap() * .5f) {
                            rival = true;
                            break;
                        }
                    }
                    if (rival) continue;
                    var promoted = candidate.promotedView();
                    var line = candidate.ruleRowsCopy();
                    if (promoted == null || line == null) throw new FaintQuarterRestInk.Refusal();
                    pay(16, 1024);
                    var bounds = new java.util.HashMap<ScoreRestEvent, int[]>();
                    var rests = new ContourRests(bounds);
                    var dots = new ArrayList<RestDot>();
                    inspectOwnedMode(
                            promoted,
                            view.raw,
                            width,
                            view.height,
                            view.measures,
                            view.notes,
                            view.frame,
                            candidate.top,
                            candidate.top + candidate.height - 1,
                            line,
                            left,
                            right,
                            rests,
                            dots,
                            true,
                            false,
                            false,
                            false,
                            false,
                            true,
                            false,
                            (view.frame.top() + view.frame.bottom()) * .5f / view.height,
                            false,
                            null,
                            budget);
                    if (rests.size() != 1 || !dots.isEmpty()) continue;
                    var rest = rests.get(0);
                    var contour = bounds.get(rest);
                    if (rest.durationBeats() != 1
                            || rest.kind() != ScoreRestEvent.Kind.LITERAL
                            || contour == null
                            || rest.measureIndex() < 0
                            || rest.measureIndex() >= measures.size()) continue;
                    ScoreRestEvent mapped = rest;
                    float originalTop = contour[2], originalBottom = contour[3];
                    if (view.source != null) {
                        mapped =
                                PrintedRestFrameEvidence.sourceRest(
                                        rest,
                                        view.source,
                                        measures,
                                        width,
                                        height,
                                        view.first,
                                        view.height,
                                        budget);
                        originalTop = Float.POSITIVE_INFINITY;
                        originalBottom = Float.NEGATIVE_INFINITY;
                        for (int x = contour[0]; x <= contour[1]; x++) {
                            pay(1, 0);
                            originalTop =
                                    Math.min(
                                            originalTop,
                                            PrintedRestFrameEvidence.sourceY(
                                                    view.source,
                                                    x,
                                                    view.first + contour[2],
                                                    budget));
                            originalBottom =
                                    Math.max(
                                            originalBottom,
                                            PrintedRestFrameEvidence.sourceY(
                                                    view.source,
                                                    x,
                                                    view.first + contour[3],
                                                    budget));
                        }
                    }
                    if (PrintedBoundaryRestInk.owns(
                            raw,
                            width,
                            height,
                            measures.get(mapped.measureIndex()),
                            mapped,
                            view.frame.gap(),
                            contour[0],
                            contour[1],
                            (int) Math.floor(originalTop),
                            (int) Math.ceil(originalBottom),
                            budget)) continue;
                    if (overlaps(mapped, legacy.rests(), view.frame.gap())) continue;
                    // Distinct complete proposals may not contend; no accepted prefix on ambiguity.
                    if (overlaps(mapped, accepted, view.frame.gap())) return legacy;
                    FaintQuarterRestInk.add(budget, accepted, mapped);
                }
                if (accepted.isEmpty()) return legacy;
                pay(
                        16L + 4L * legacy.rests().size() + accepted.size(),
                        256L + 32L * (legacy.rests().size() + accepted.size()));
                var merged = new ArrayList<ScoreRestEvent>(legacy.rests());
                for (int i = 0; i < accepted.size(); i++) {
                    pay(1, 0);
                    FaintQuarterRestInk.add(budget, merged, accepted.get(i));
                }
                pay(1, 128);
                return new Detection(merged, legacy.dots());
            } catch (FaintQuarterRestInk.Refusal refusal) {
                abort();
                return legacy;
            }
        }

        /** Optional eighth pass spends only the same invocation's post-quarter remainder. */
        Detection finishEighth(Detection prior, List<Staff> staffs) {
            if (aborted || budget.exhausted) return prior;
            try {
                pay(16, 512);
                if (staffs == null || staffs.size() > 64 || prior.rests().size() > 4096)
                    return prior;
                pay(1, 0);
                for (int ri = 0; ri < prior.rests().size(); ri++) {
                    pay(1, 0);
                    var old = prior.rests().get(ri);
                    if (old == null
                            || old.measureIndex() < 0
                            || old.measureIndex() >= measures.size()
                            || old.staffCount() <= 0
                            || old.staffIndex() < 0
                            || old.staffIndex() >= old.staffCount()
                            || !Float.isFinite(old.positionInMeasure())
                            || !Float.isFinite(old.pageY())
                            || !Float.isFinite(old.pageHeight())
                            || !Double.isFinite(old.durationBeats())
                            || old.durationBeats() <= 0) return prior;
                }
                var accepted = new ArrayList<ScoreRestEvent>();
                var completed = new ArrayList<FaintEighthRestInk.Proof>();
                pay(1, 0);
                for (int si = 0; si < staffs.size(); si++) {
                    pay(1, 0);
                    Staff source = staffs.get(si);
                    FaintView view = null;
                    if (source == null) throw new FaintQuarterRestInk.Refusal();
                    pay(1, 0);
                    for (int vi = 0; vi < views.size(); vi++) {
                        pay(1, 0);
                        var candidate = views.get(vi);
                        if (source.pitchTrack() != null
                                ? candidate.source == source
                                : candidate.raw == raw && candidate.frame == source) {
                            view = candidate;
                            break;
                        }
                    }
                    if (view == null) {
                        if (source.pitchTrack() != null) throw new FaintQuarterRestInk.Refusal();
                        view = straight(raw, height, measures, notes, source);
                    }
                    if (view == null
                            || view.notes.size() != notes.size()
                            || view.measures.size() != measures.size())
                        throw new FaintQuarterRestInk.Refusal();
                    if (!view.opened) {
                        view.opened = true;
                        view.scan =
                                FaintQuarterRestInk.open(
                                        view.raw,
                                        width,
                                        view.height,
                                        view.frame.top(),
                                        view.frame.bottom(),
                                        view.frame.gap(),
                                        budget);
                    }
                    if (budget.exhausted) throw new FaintQuarterRestInk.Refusal();
                    if (view.scan == null) continue;
                    FaintQuarterRestFloodEvidence.Seed seed = null;
                    pay(1, 0);
                    for (int pi = 0; pi < pending.size(); pi++) {
                        pay(1, 0);
                        var proposal = pending.get(pi);
                        if (proposal.view == view && proposal.seed.belongsTo(view.scan, budget)) {
                            seed = proposal.seed;
                            break;
                        }
                    }
                    final int top;
                    final boolean[] narrow;
                    if (seed != null) {
                        top = seed.bandTop(budget);
                        narrow = seed.narrowRows(budget);
                    } else {
                        float gap = view.frame.gap();
                        boolean highVoice = false;
                        // A rectified legacy invocation has a singleton ordinary staff roster.
                        if (view.source == null) {
                            pay(1, 0);
                            for (int sj = 0; sj < staffs.size(); sj++) {
                                pay(1, 0);
                                var other = staffs.get(sj);
                                if (other == null) throw new FaintQuarterRestInk.Refusal();
                                if (other.pitchTrack() == null
                                        && other.index() == view.frame.index()
                                        && other.count() == view.frame.count()
                                        && Math.abs(other.top() - view.frame.top() - gap * 2)
                                                < gap * .1f) highVoice = true;
                            }
                        }
                        top = Math.max(0, Math.round(view.frame.top() + gap * .25f));
                        int bottom =
                                Math.min(
                                        view.height - 1,
                                        Math.round(
                                                view.frame.bottom() + (highVoice ? 0 : gap * .3f)));
                        if (bottom < top) continue;
                        pay(1L + bottom - top + 1, 32L + 8L * (bottom - top + 1));
                        narrow = new boolean[bottom - top + 1];
                        pay(1, 0);
                        for (int y = top; y <= bottom; y++) {
                            pay(1, 0);
                            int dark = 0, longest = 0, run = 0;
                            pay(1, 0);
                            for (int x = 0; x < width; x++) {
                                pay(1, 0);
                                if ((view.raw[y * width + x] & 255) < 170) {
                                    dark++;
                                    longest = Math.max(longest, ++run);
                                } else run = 0;
                            }
                            float nearest =
                                    view.frame.top()
                                            + Math.round((y - view.frame.top()) / gap) * gap;
                            narrow[y - top] =
                                    Math.abs(y - nearest) <= gap * .2f
                                            && (dark > width * .25f || longest >= gap * 5);
                        }
                    }
                    if (top < 0 || top + narrow.length > view.height)
                        throw new FaintQuarterRestInk.Refusal();
                    boolean[] rules = view.scan.rawRuleRows(budget);
                    pay(1L + width, 32L + 8L * width);
                    int[] columns = new int[width];
                    pay(1, 0);
                    for (int y = top; y < top + narrow.length; y++) {
                        pay(1, 0);
                        if (narrow[y - top]) continue;
                        pay(1, 0);
                        for (int x = 0; x < width; x++) {
                            pay(1, 0);
                            if ((view.raw[y * width + x] & 255) < 170) columns[x]++;
                        }
                    }
                    byte[] scratch = null;
                    pay(1, 0);
                    for (int cursor = 0; cursor < width; cursor++) {
                        pay(1, 0);
                        if (columns[cursor] < 2) continue;
                        int left = cursor;
                        pay(1, 0);
                        while (cursor + 1 < width && columns[cursor + 1] >= 2) {
                            pay(1, 0);
                            cursor++;
                        }
                        int right = cursor;
                        if (right - left + 1 < view.frame.gap() * .35f
                                || right - left + 1 > view.frame.gap() * 2) continue;
                        if (!eighthDarkMotif(view, left, right, top, narrow)) continue;
                        var proof =
                                FaintEighthRestInk.prove(
                                        view.raw,
                                        width,
                                        view.height,
                                        view.frame,
                                        left,
                                        right,
                                        top,
                                        narrow,
                                        rules,
                                        budget);
                        if (proof == null) continue;
                        var physical =
                                QuarterRestLocalBody.frame(
                                        view.raw,
                                        width,
                                        view.height,
                                        proof.l,
                                        proof.r,
                                        view.frame,
                                        budget);
                        if (physical == null
                                || Math.abs(physical[0] - view.frame.bottom())
                                        > view.frame.gap() * .2f
                                || Math.abs(physical[1] - view.frame.gap())
                                        > view.frame.gap() * .12f) continue;
                        if (eighthHeadRival(view, proof)) continue;
                        if (scratch == null) {
                            pay(1L + view.raw.length, 32L + 8L * view.raw.length);
                            scratch = view.raw.clone();
                        }
                        int area = proof.w * proof.h;
                        pay(3L + 2L * area + proof.h, 96L + 16L * area + 8L * proof.h);
                        int[] indices = new int[area];
                        byte[] oldValues = new byte[area];
                        boolean[] line = new boolean[proof.h];
                        int changed =
                                FaintEighthRestInk.classify(
                                        proof, scratch, indices, oldValues, line, budget);
                        pay(16, 1024);
                        var bounds = new java.util.HashMap<ScoreRestEvent, int[]>();
                        var rests = new EighthContours(proof, view.notes, view.measures, bounds);
                        var dots = new ArrayList<RestDot>();
                        inspectOwnedMode(
                                scratch,
                                view.raw,
                                width,
                                view.height,
                                view.measures,
                                view.notes,
                                view.frame,
                                proof.first,
                                proof.first + proof.h - 1,
                                line,
                                proof.l,
                                proof.r,
                                rests,
                                dots,
                                true,
                                false,
                                false,
                                false,
                                false,
                                false,
                                false,
                                (view.frame.top() + view.frame.bottom()) * .5f / view.height,
                                false,
                                null,
                                budget);
                        FaintEighthRestInk.restore(scratch, indices, oldValues, changed, budget);
                        if (rests.size() != 1 || !dots.isEmpty()) continue;
                        var rest = rests.get(0);
                        var contour = bounds.get(rest);
                        if (rest.durationBeats() != .5
                                || rest.kind() != ScoreRestEvent.Kind.LITERAL
                                || contour == null
                                || contour[0] != proof.l
                                || contour[1] != proof.r
                                || contour[2] != proof.t
                                || contour[3] != proof.b
                                || rest.measureIndex() < 0
                                || rest.measureIndex() >= measures.size()) continue;
                        ScoreRestEvent mapped = rest;
                        float originalTop = contour[2], originalBottom = contour[3];
                        if (view.source != null) {
                            mapped =
                                    PrintedRestFrameEvidence.sourceRest(
                                            rest,
                                            view.source,
                                            measures,
                                            width,
                                            height,
                                            view.first,
                                            view.height,
                                            budget);
                            originalTop = Float.POSITIVE_INFINITY;
                            originalBottom = Float.NEGATIVE_INFINITY;
                            pay(1, 0);
                            for (int x = contour[0]; x <= contour[1]; x++) {
                                pay(1, 0);
                                originalTop =
                                        Math.min(
                                                originalTop,
                                                PrintedRestFrameEvidence.sourceY(
                                                        view.source,
                                                        x,
                                                        view.first + contour[2],
                                                        budget));
                                originalBottom =
                                        Math.max(
                                                originalBottom,
                                                PrintedRestFrameEvidence.sourceY(
                                                        view.source,
                                                        x,
                                                        view.first + contour[3],
                                                        budget));
                            }
                        }
                        if (PrintedBoundaryRestInk.owns(
                                raw,
                                width,
                                height,
                                measures.get(mapped.measureIndex()),
                                mapped,
                                view.frame.gap(),
                                contour[0],
                                contour[1],
                                (int) Math.floor(originalTop),
                                (int) Math.ceil(originalBottom),
                                budget)) continue;
                        if (overlaps(mapped, prior.rests(), view.frame.gap())) continue;
                        boolean duplicate = false;
                        pay(1, 0);
                        for (int ci = 0; ci < completed.size(); ci++) {
                            pay(1, 0);
                            if (proof.same(completed.get(ci), budget)) {
                                duplicate = true;
                                break;
                            }
                        }
                        if (duplicate) continue;
                        if (overlaps(mapped, accepted, view.frame.gap())) return prior;
                        if (accepted.size() >= 4096) throw new FaintQuarterRestInk.Refusal();
                        FaintQuarterRestInk.add(budget, accepted, mapped);
                        FaintQuarterRestInk.add(budget, completed, proof);
                    }
                }
                if (accepted.isEmpty()) return prior;
                pay(
                        16L + 4L * prior.rests().size() + accepted.size(),
                        256L + 32L * (prior.rests().size() + accepted.size()));
                var merged = new ArrayList<ScoreRestEvent>(prior.rests());
                pay(1, 0);
                for (int i = 0; i < accepted.size(); i++) {
                    pay(1, 0);
                    FaintQuarterRestInk.add(budget, merged, accepted.get(i));
                }
                pay(1, 128);
                return new Detection(merged, prior.dots());
            } catch (FaintQuarterRestInk.Refusal refusal) {
                abort();
                return prior;
            }
        }

        boolean eighthDarkMotif(FaintView view, int left, int right, int top, boolean[] narrow) {
            // Necessary literal motif already required by prove; this is not a shape owner.
            pay(2, 0); // Method entry and first loop header.
            for (int y = top; y + 1 < top + narrow.length; y++) {
                pay(1, 0);
                if (narrow[y - top] || narrow[y + 1 - top]) continue;
                pay(1, 0);
                for (int x = left; x < right; x++) {
                    pay(1, 0);
                    int at = y * width + x;
                    if ((view.raw[at] & 255) < 155
                            && (view.raw[at + 1] & 255) < 155
                            && (view.raw[at + width] & 255) < 155
                            && (view.raw[at + width + 1] & 255) < 155) return true;
                }
            }
            return false;
        }

        boolean eighthHeadRival(FaintView view, FaintEighthRestInk.Proof proof) {
            pay(2, 0); // Method entry and first loop header.
            for (int n = 0; n < view.notes.size(); n++) {
                pay(1, 0);
                var head = view.notes.get(n);
                if (head == null
                        || head.measureIndex() < 0
                        || head.measureIndex() >= view.measures.size()) return true;
                var region = view.measures.get(head.measureIndex());
                float x =
                        (region.left()
                                        + head.positionInMeasure()
                                                * (region.right() - region.left()))
                                * width;
                float y = head.pageY() * view.height;
                if (!Float.isFinite(x) || !Float.isFinite(y)) return true;
                if (x >= proof.l - view.frame.gap() * .3f
                        && x <= proof.r + view.frame.gap() * .3f
                        && y >= proof.t - view.frame.gap() * .5f
                        && y <= proof.b + view.frame.gap() * .5f) return true;
            }
            return false;
        }

        boolean overlaps(ScoreRestEvent rest, List<ScoreRestEvent> roster, float gap) {
            var region = measures.get(rest.measureIndex());
            for (int i = 0; i < roster.size(); i++) {
                pay(1, 0);
                var old = roster.get(i);
                if (old.measureIndex() < 0 || old.measureIndex() >= measures.size()) return true;
                if (old.measureIndex() != rest.measureIndex()
                        || old.staffIndex() != rest.staffIndex()
                        || old.staffCount() != rest.staffCount()) continue;
                if (old.kind() != ScoreRestEvent.Kind.LITERAL) return true;
                if (!Float.isFinite(old.positionInMeasure())
                        || !Float.isFinite(old.pageY())
                        || !Float.isFinite(old.pageHeight())) return true;
                if (Math.abs(old.positionInMeasure() - rest.positionInMeasure())
                                        * (region.right() - region.left())
                                        * width
                                < gap
                        && Math.abs(old.pageY() - rest.pageY()) * height
                                <= (old.pageHeight() + rest.pageHeight()) * .5f * height
                                        + gap * .5f) return true;
            }
            return false;
        }
    }

    private static final class FaintView {
        final byte[] raw;
        final int height, first;
        final List<MeasureRegion> measures;
        final List<ScoreNoteEvent> notes;
        final Staff frame, source;
        final float[] originBottoms;
        boolean opened;
        FaintQuarterRestInk.Scan scan;

        FaintView(
                byte[] raw,
                int height,
                List<MeasureRegion> measures,
                List<ScoreNoteEvent> notes,
                Staff frame,
                Staff source,
                int first,
                float[] originBottoms) {
            this.raw = raw;
            this.height = height;
            this.measures = measures;
            this.notes = notes;
            this.frame = frame;
            this.source = source;
            this.first = first;
            this.originBottoms = originBottoms;
        }
    }

    private record FaintPending(FaintView view, FaintQuarterRestFloodEvidence.Seed seed) {}

    private static final class EighthContours extends ArrayList<ScoreRestEvent> {
        final FaintEighthRestInk.Proof proof;
        final List<ScoreNoteEvent> notes;
        final List<MeasureRegion> regions;
        final java.util.Map<ScoreRestEvent, int[]> bounds;

        EighthContours(
                FaintEighthRestInk.Proof proof,
                List<ScoreNoteEvent> notes,
                List<MeasureRegion> regions,
                java.util.Map<ScoreRestEvent, int[]> bounds) {
            this.proof = proof;
            this.notes = notes;
            this.regions = regions;
            this.bounds = bounds;
        }
    }
    // A shifted search can mistake the end of a sloping divider and its
    // intersections for three bulbs. Prove the same narrow stroke continues
    // through all four spaces at the original staff, beyond the proposed rest.
    private static boolean shiftedDividerOwnsShortRest(byte[] ink, int width, int height,
            float center, float gap, int left, int right, int minY, int maxY, MeasureRegion region) {
        if (gap < 8 || gap > 32 || right - left + 1 > .95f * gap
                || Math.abs(center - (minY + maxY) * .5f) < 1.4f * gap
                || minY > center + .5f * gap || maxY < center - .5f * gap) return false;
        float x = (left + right) * .5f;
        float boundary = x - region.left() * width < region.right() * width - x
                ? region.left() * width : region.right() * width;
        if (Math.abs(x - boundary) > .2f * gap) return false;
        int low = Math.round(boundary - gap), high = Math.round(boundary + gap);
        if (low < 0 || high >= width || center < 2.3f * gap || center + 2.3f * gap >= height) return false;
        int previous = -1;
        for (int i = -2; i <= 2; i++) {
            int line = Math.round(center + i * gap), reach = Math.round(.16f * gap);
            boolean rule = false;
            for (int y = line - reach; y <= line + reach; y++) {
                int dark = 0;
                for (int u = low; u <= high; u++) if ((ink[y * width + u] & 255) < 174) dark++;
                if (dark >= .72f * (high - low + 1)) { rule = true; break; }
            }
            if (!rule) return false;
            if (i == 2) break;
            for (int y = line + Math.round(.28f * gap); y <= line + .72f * gap; y++) {
                int start = -1, end = -1;
                for (int u = low; u <= high; u++) {
                    if ((ink[y * width + u] & 255) >= 158) continue;
                    if (start < 0) start = u;
                    end = u;
                }
                int mid = (start + end) / 2;
                if (start < 0 || end - start + 1 > .43f * gap || Math.abs(mid - boundary) > .62f * gap
                        || previous >= 0 && Math.abs(mid - previous) > .24f * gap) return false;
                previous = mid;
            }
        }
        return true;
    }

    /** Prove a closing divider from its shaft and terminating staff rules. */
    private static boolean closingDividerOwnsShortRest(byte[] ink, int width, int height,
            Staff staff, int left, int right, int minY, int maxY, float closingX) {
        float gap = staff.gap();
        if (gap < 8 || gap > 32 || closingX - (left + right) * .5f > gap * .92f) return false;
        int reach = Math.round(gap * 1.22f), shoulder = Math.round(gap * .36f);
        int outside = Math.round(gap * .65f), tolerance = Math.max(2, Math.round(gap * .20f));
        int top = Math.round(staff.top()), bottom = Math.round(staff.bottom());
        if (top - tolerance < 0 || bottom + tolerance >= height) return false;
        for (int x = Math.max(left, Math.round(closingX - gap * .47f));
                x <= Math.min(right, Math.round(closingX + gap * .25f)); x++) {
            if (x - reach < 0 || x + outside >= width
                    || !RestShaftEvidence.staffSpanningShaft(ink, width, height, x, x, top, bottom - 1)) continue;
            int endingRules = 0;
            for (int line = 0; line < 5; line++) {
                int expected = Math.round(staff.top() + gap * line);
                for (int y = expected - tolerance; y <= expected + tolerance; y++) {
                    int incoming = 0, outgoing = 0;
                    for (int col = x - reach; col <= x - shoulder; col++)
                        if ((ink[y * width + col] & 255) < 172) incoming++;
                    for (int col = x + shoulder; col <= x + outside; col++)
                        if ((ink[y * width + col] & 255) < 172) outgoing++;
                    if (incoming >= (reach - shoulder + 1) * .77f && outgoing <= 1) {
                        endingRules++;
                        break;
                    }
                }
            }
            if (endingRules < 4) continue;
            int branch = 0;
            boolean hasIndependentInk = false;
            for (int y = minY; y <= maxY; y++) {
                float nearest = staff.top() + Math.round((y - staff.top()) / gap) * gap;
                int dark = 0;
                if (Math.abs(y - nearest) > tolerance) {
                    for (int col = left; col <= right; col++) {
                        if (Math.abs(col - x) > shoulder && (ink[y * width + col] & 255) < 168) dark++;
                    }
                }
                branch = dark >= Math.max(3, Math.round(gap * .22f)) ? branch + 1 : 0;
                if (branch >= Math.max(2, Math.round(gap * .12f))) {
                    hasIndependentInk = true;
                    break;
                }
            }
            if (!hasIndependentInk) return true;
        }
        return false;
    }



    /** A narrow window can cut off the short arm of a check mark above the staff.
     * Require both arms, their continuous joined tip and clear paper around the mark. */
    static boolean raisedCheckMark(byte[] gray, int w, int h, int left, int right,
            int top, int bottom, float gap) {
        if (!(gap >= 6 && gap <= 96) || right - left < .8f * gap || right - left > 2 * gap
                || bottom - top < 1.5f * gap || bottom - top > 3 * gap) return false;
        int x0 = left - Math.round(1.6f * gap), x1 = right + Math.round(.4f * gap);
        int stop = bottom + Math.round(.8f * gap);
        if (gray == null || gray.length != (long) w * h || x0 < 0 || x1 >= w || top < 1
                || stop >= h) return false;
        int prevL = -1, prevR = -1, armL = -1, armR = -1, first = -1;
        int fork = 0, joined = 0, spread = 0;
        for (int y = top - 1; y <= stop; y++) {
            int l = -1, r = -1, end = -1, start = -1;
            for (int x = x0; x <= x1; x++) {
                if ((gray[y * w + x] & 255) >= 155) continue;
                if (l == -1) l = x;
                else if (x > r + 1) {
                    if (start != -1) return false;
                    end = r;
                    start = x;
                }
                r = x;
            }
            if (y == top - 1) {
                if (l != -1) return false;
                continue;
            }
            if (l == -1)
                return y >= bottom && fork >= .55f * gap && joined >= .2f * gap
                        && spread >= .6f * gap && Math.abs(prevL - left) <= .5f * gap
                        && Math.abs(prevR - left) <= .5f * gap;
            if (l == x0 || r == x1) return false;
            if (y == top) {
                if (l < right - .55f * gap || start != -1) return false;
            } else if (r < prevL - 1 || (start == -1 ? l : start) > prevR + 1) return false;
            if (start != -1) {
                if (joined != 0 || y - top < .65f * gap || end - l > .6f * gap
                        || r - start > .75f * gap) return false;
                if (fork == 0) {
                    if (end > left - .4f * gap) return false;
                    first = l;
                } else if (l > armR + 1 || end < armL - 1) return false;
                fork++;
                spread = Math.max(spread, start - end - 1);
                armL = l;
                armR = end;
            } else if (fork > 0) {
                if (joined == 0 && (l > armR + 1 || r < armL - 1 || l < first + .25f * gap))
                    return false;
                if (r - l > gap) return false;
                joined++;
            } else if (r - l > .65f * gap) return false;
            prevL = start == -1 ? l : start;
            prevR = r;
        }
        return false;
    }
    // In a soft scan the staff rules can join every hook into one
    // component. Read the silhouette only between the lines. A single
    // ambiguous patch cannot establish this recovery for a whole page.
    static List<ScoreRestEvent> softContours(byte[] gray, int width, int height,
            List<MeasureRegion> measures, List<Staff> staffs, List<ScoreNoteEvent> notes) {
        if (measures.size() < 3 || staffs.size() < 2 || notes.size() < 12
                || gray == null || gray.length != (long) width * height) return List.of();
        var hits = new ArrayList<ScoreRestEvent>();
        var rows = new java.util.HashMap<Integer, List<ScoreNoteEvent>>();
        for (var n : notes) rows.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(n);
        int aligned = 0;
        for (int m = 0; m < measures.size(); m++) {
            var bar = measures.get(m);
            var row = rows.getOrDefault(m, List.of());
            if (row.isEmpty()) continue;
            float left = bar.left() * width, right = bar.right() * width;
            for (var staff : staffs) {
                int first = hits.size();
                float center = (staff.top() + staff.bottom()) * .5f / height;
                if (staff.count() != 2 || center < bar.top() || center > bar.bottom()
                        || staff.gap() < 11 || staff.gap() > 27) continue;
                for (int x = Math.round(left + staff.gap() * .62f); x < right - staff.gap() * .62f; x++) {
                    var frame = PrintedRestFrameEvidence.restFrame(staff, x);
                    float g = frame[1], mid = frame[0] - 2 * g;
                    if (g < 10 || g > 28 || x < g || x + g >= width || mid < g * 2.5f || mid + g * 1.35f >= height - 1)
                        continue;
                    boolean peer = false, occupied = false;
                    for (var n : row) {
                        if (Math.abs(left + (right - left) * n.positionInMeasure() - x) > .65f * g) continue;
                        if (n.staffIndex() != staff.index()) peer = true;
                        else if (Math.abs(n.pageY() * height - mid) < 1.7f * g && n.stemDirection() != 0
                                && n.beamCount() == 0) occupied = true;
                    }
                    int shape = 0;
                    for (int d = 0; !occupied && d <= Math.round(g * .51f); d++) {
                        if (mid + d + g * 1.35f < height - 1) shape = softHook(gray, width, x, mid + d, g);
                        if (shape == 0 && d > 0) shape = softHook(gray, width, x, mid - d, g);
                        if (shape != 0) break;
                    }
                    if (shape == 0 && staff.index() == 0 && mid + g * 4.5f < height
                            && (x - left < (right - left) * .23f && highHalf(row, left, right, x, mid, g, height)
                                    || x - left > (right - left) * .68f && hasLateSilence(row, left, right, x, g))) {
                        for (int d = Math.round(.85f * g); d <= 2.90f * g; d++) {
                            if (softHook(gray, width, x, mid + d, g) != 4) continue;
                            shape = 4;
                            mid += d;
                            break;
                        }
                    }
                    if (shape == 0) continue;
                    if (peer) aligned++;
                    hits.add(new ScoreRestEvent(m, (x - left) / (right - left),
                            (mid - (shape == 4 ? g * .33f : 0)) / height, (shape == 4 ? 3 : 2) * g / height,
                            staff.index(), 2, shape == 4 ? 1 : .5));
                    x += Math.round(1.82f * g);
                }
                // Adjacent flats can enter the outer edge of the silhouette. Only
                // test the smaller window at a repeated, independently anchored pulse.
                if (hits.size() - first == 3 && hits.subList(first, hits.size()).stream()
                        .allMatch(r -> r.durationBeats() == .5)) {
                    for (var n : row) {
                        if (n.staffIndex() == staff.index()) continue;
                        int at = Math.round(left + (right - left) * n.positionInMeasure());
                        if (hits.subList(first, hits.size()).stream().anyMatch(r ->
                                Math.abs(r.positionInMeasure() - n.positionInMeasure()) * (right - left) < staff.gap()))
                            continue;
                        float[] frame = PrintedRestFrameEvidence.restFrame(staff, at);
                        float g = frame[1], mid = frame[0] - 2 * g;
                        if (g < 10 || g > 28 || at < 2 * g || at + 2 * g >= width || mid < g * 2.5f
                                || mid + g * 1.62f >= height - 1) continue;
                        boolean found = false;
                        for (int x = Math.round(at - .5f * g); x <= at + .5f * g && !found; x++)
                            for (int d = Math.round(-g * .25f); d <= g * .25f; d++)
                                if (softHook(gray, width, x, mid + d, g, true) == 8) {
                                    hits.add(new ScoreRestEvent(m, (x - left) / (right - left),
                                            mid / height, 2 * g / height, staff.index(), 2, .5));
                                    found = true;
                                    break;
                                }
                        if (found) break;
                    }
                }
            }
        }
        if (hits.stream().filter(r -> r.durationBeats() == .5).count() < 4
                || hits.stream().filter(r -> r.durationBeats() == 1).count() < 3) return List.of();
        hits.removeIf(r -> r.durationBeats() == 1 && hits.stream().noneMatch(next ->
                next != r && next.measureIndex() == r.measureIndex())
                && rows.get(r.measureIndex()).stream().noneMatch(n -> n.staffIndex() != r.staffIndex()
                        && Math.abs(n.positionInMeasure() - r.positionInMeasure()) < .035f));
        if (aligned < 4 || hits.size() < 6 || hits.stream().map(ScoreRestEvent::measureIndex).distinct().count() < 3)
            return List.of();
        hits.sort(java.util.Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return hits;
    }

    private static int softHook(byte[] gray, int width, int x, float mid, float g) {
        return softHook(gray, width, x, mid, g, false);
    }

    private static boolean hasLateSilence(List<ScoreNoteEvent> row, float left, float right, int x, float g) {
        for (var n : row)
            if (n.staffIndex() == 1 && left + (right - left) * n.positionInMeasure() > x - 1.6f * g)
                return false;
        return true;
    }

    private static boolean highHalf(List<ScoreNoteEvent> row, float left, float right,
            int x, float mid, float g, int height) {
        for (var n : row)
            if (n.staffIndex() == 0 && n.unbeamedDurationBeats() == 2 && n.pageY() * height < mid - .7f * g
                    && Math.abs(left + (right - left) * n.positionInMeasure() - x) < .6f * g) return true;
        return false;
    }

    private static int softHook(byte[] gray, int width, int x, float mid, float g, boolean anchored) {
        int radius = Math.round((anchored ? .69f : .84f) * g);
        int base = Math.round(mid - .4f * g) * width + x;
        if ((gray[base] & 255) >= 133) return 0;
        int left = -radius, right = radius;
        while (left < 0 && (gray[base + left] & 255) >= 133) left++;
        while (right > 0 && (gray[base + right] & 255) >= 133) right--;
        if (Math.abs(right + left) > 1 || right - left > 1.30f * g || right - left < .32f * g) return 0;
        int throat = darkBand(gray, width, x, mid - .4f * g, radius);
        int cap = darkBand(gray, width, x, mid - .65f * g, radius);
        if (throat < .42f * g || throat > 1.30f * g || cap < .48f * g || cap > 1.30f * g
                || darkBand(gray, width, x, mid + 1.35f * g, anchored ? Math.round(.48f * g) : radius) > .25f * g) return 0;
        int crown = darkBand(gray, width, x, mid - 1.65f * g, radius);
        int neck = darkBand(gray, width, x, mid - 1.40f * g, radius);
        int lowerRadius = anchored ? Math.round(.48f * g) : radius;
        int turn = darkBand(gray, width, x, mid + .35f * g, lowerRadius);
        int foot = darkBand(gray, width, x, mid + .60f * g, lowerRadius);
        if (crown >= .13f * g && crown < .5f * g && neck > .12f * g && neck < .60f * g
                && turn > .50f * g && turn < 1.3f * g && foot > .38f * g && foot < 1.3f * g) return 4;
        if (!anchored && (crown >= .18f * g || neck >= .18f * g) || throat < .72f * g
                || turn < .13f * g || turn > .40f * g || foot < .13f * g || foot > .50f * g) return 0;
        int a = Math.round(mid + .35f * g) * width + x, b = Math.round(mid + .60f * g) * width + x;
        float first = 0, last = 0;
        for (int dx = -lowerRadius; dx <= lowerRadius; dx++) {
            if ((gray[a + dx] & 255) < 133) first += dx;
            if ((gray[b + dx] & 255) < 133) last += dx;
        }
        first /= turn;
        last /= foot;
        return Math.abs(first) <= .30f * g && Math.abs(last) <= .33f * g && first - last >= .05f * g ? 8 : 0;
    }

    private static int darkBand(byte[] gray, int width, int x, float y, int radius) {
        int ink = 0, offset = Math.round(y) * width + x;
        for (int i = offset - radius; i <= offset + radius; i++) if ((gray[i] & 255) < 133) ink++;
        return ink;
    }

    // A rest may donate a compact, apparently solid fragment. Verify its
    // entire profile again in each raster at the proposed rest position.
    static boolean pairedHook(byte[] gray, int width, int height, float x, float y, float gap, boolean eighth) {
        if (gray == null || gray.length != (long) width * height || !(gap >= 10 && gap <= 28)
                || x < 1.4f * gap || x + 1.4f * gap >= width) return false;
        int mid = Math.round(eighth ? y : y + .33f * gap);
        for (int j = Math.round(mid - .56f * gap); j <= mid + .56f * gap; j++) {
            if (j < 1.8f * gap || j + 1.35f * gap >= height - 1) continue;
            for (int i = Math.round(x - .13f * gap); i <= x + .15f * gap; i++) {
                if (softHook(gray, width, i, j, gap) == (eighth ? 8 : 4)
                        || eighth && softHook(gray, width, i, j, gap, true) == 8) return true;
            }
        }
        return false;
    }
    // A rectified band can contain ledger notes from the following system.
    // Use the original page coordinates before transferring either rest or dots.
    static boolean belongsToLowerLedger(ScoreRestEvent rest, List<ScoreNoteEvent> notes,
            List<MeasureRegion> bars, int width, int height, float gap) {
        int m = rest.measureIndex();
        if (rest.staffCount() != 1 || rest.kind() != ScoreRestEvent.Kind.LITERAL
                || rest.durationBeats() != .25 || m < 0 || m >= bars.size() || gap < 6) return false;
        var bar = bars.get(m);
        if ((rest.pageY() - bar.bottom()) * height < gap || rest.pageHeight()*height < 1.8f*gap)
            return false;
        float x = (bar.left() + rest.positionInMeasure() * (bar.right() - bar.left())) * width;
        for (var n : notes) {
            int j = n.measureIndex();
            if (j <= m || j >= bars.size() || n.staffCount() != 1 || n.staffStep() < 12
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.stemDirection() > 0
                    || n.crossStaffBeam() || ScoreNoteTiming.grace(n)) continue;
            var lower = bars.get(j);
            if (n.stemDirection() == 0 && n.pageY() >= lower.top()) continue;
            if (lower.top() <= bar.bottom() || rest.pageY() < lower.top()
                    || rest.pageY() > lower.bottom() || n.pageY() <= bar.bottom()
                    || Math.abs(n.pageY() - rest.pageY())*height > gap) continue;
            float nx = (lower.left() + n.positionInMeasure() * (lower.right() - lower.left())) * width;
            if (Math.abs(nx - x) <= gap*.28f) return true;
        }
        return false;
    }


    // A tilted closing divider may be tested in a shifted staff frame. Verify
    // its five terminating rules in the source frame and exclude any extra ink
    // in the spaces, where the flags of a true short rest must extend.
    static boolean closingRuleStack(byte[] ink, int w, int h, float edge, float x, float y, float height) {
        if (ink == null || ink.length != (long)w*h || !Float.isFinite(edge+x+y+height)
                || height < 30 || height > 100 || edge-x < 0 || edge-x > .22f*height
                || edge < height || edge+height >= w || y < height || y+height >= h) return false;
        int reach = Math.round(.48f*height), shoulder = Math.round(.17f*height);
        int stop = Math.round(edge), lines = 0, first = -1, last = -1, previous = -1;
        for (int row = Math.round(y-.74f*height); row <= y+.74f*height; row++) {
            int incoming = 0, outgoing = 0;
            for (int i = shoulder; i <= reach; i++) {
                if ((ink[row*w+stop-i]&255) < 165) incoming++;
                if ((ink[row*w+stop+i]&255) < 165) outgoing++;
            }
            if (incoming < .82f*(reach-shoulder+1) || outgoing > 1) continue;
            if (previous < 0 || row-previous > .10f*height) {
                if (last >= 0 && (row-last < .20f*height || row-last > .38f*height)) return false;
                if (lines++ == 0) first = row;
                last = row;
            }
            previous = row;
        }
        if (lines != 5 || Math.abs((first+previous)*.5f-y) > .16f*height) return false;
        float gap = (last-first)*.25f;
        if (gap < 8 || gap > 28 || !RestShaftEvidence.staffSpanningShaft(
                ink, w, h, stop-shoulder, stop+shoulder, first, last)) return false;
        for (int space = 0; space < 4; space++) {
            float mid = first + (space+.5f)*gap + (previous-last)*.5f;
            for (int row = Math.round(mid-.15f*gap); row <= mid+.15f*gap; row++) {
                int lo = stop-reach, hi = stop+reach;
                while (lo <= hi && (ink[row*w+lo]&255) >= 166) lo++;
                while (hi > lo && (ink[row*w+hi]&255) >= 166) hi--;
                if (lo > hi || hi-lo > .55f*gap || Math.abs((lo+hi)*.5f-edge) > .4f*gap) return false;
            }
        }
        return true;
    }
}
