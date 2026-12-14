// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

/** Captures returning bows over moving voices in opposed piano chords. */
final class OpposedChordSlurs {
    private record Chord(PrintedSlurOwners.Head upper, PrintedSlurOwners.Head lower,
                         float upperHeight, float lowerHeight) {}

    private record Arc(int left, float start, int right, float end, float depth) {
        boolean agrees(Arc other, float gap) {
            return other != null && Math.abs(start - other.start) <= .16f * gap
                    && Math.abs(end - other.end) <= .16f * gap && Math.abs(depth - other.depth) <= .16f * gap;
        }
    }

    private OpposedChordSlurs() {}

    static ScoreSlurSource append(ScoreSlurSource source, ScorePageInterpretation score, int page,
            List<PrintedSlurOwners.Head> heads, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] original, byte[] prepared, int width, int height, Set<PrintedSlurOwners.Tie> ties) {
        if (original == null || prepared == null || original == prepared || original.length != (long) width * height
                || prepared.length != original.length) return source;
        var attacks = new TreeMap<Long, List<PrintedSlurOwners.Head>>();
        var notes = score.notes();
        for (var head : heads) {
            if (head.staffCount() != 2 || head.grace()) continue;
            attacks.computeIfAbsent(head.attack(), ignored -> new ArrayList<>()).add(head);
        }
        var spans = new ArrayList<>(source.spans());
        var candidates = new ArrayList<>(source.candidates());
        List<PrintedSlurOwners.Head> prior = null, priorBass = null;
        for (var entry : attacks.values()) {
            for (var head : entry) {
                if (head.staffIndex() != 1) continue;
                if (priorBass != null)
                    appendMovingVoice(spans, candidates, page, priorBass, entry, notes, staffs,
                            original, prepared, width, height, ties);
                priorBass = entry;
                break;
            }
            var first = prior == null ? null : chord(prior, notes);
            var last = chord(entry, notes);
            prior = entry;
            if (first == null || last == null || last.upper.attack() - first.upper.attack() != 10080
                    || notes.get(first.upper.owner()).measureIndex() != notes.get(last.upper.owner()).measureIndex()
                    || !changingPitch(first.upper, last.upper, ties) || !changingPitch(first.lower, last.lower, ties))
                continue;
            float gap = 0;
            for (var staff : staffs) {
                float size = staff.gap();
                if (staff.count() == 2 && staff.index() == 0 && first.upper.y() >= staff.top() - 1.3f * size
                        && first.lower.y() >= staff.bottom() - 1.1f * size
                        && first.lower.y() <= staff.bottom() + .2f * size) {
                    gap = size;
                    break;
                }
            }
            if (gap < 12 || gap > 25 || !shape(first, last, gap)) continue;
            var upper = trace(original, width, height, first.upper, last.upper, gap, true);
            var lower = trace(original, width, height, first.lower, last.lower, gap, false);
            if (upper == null || lower == null
                    || !upper.agrees(trace(prepared, width, height, first.upper, last.upper, gap, true), gap)
                    || !lower.agrees(trace(prepared, width, height, first.lower, last.lower, gap, false), gap))
                continue;
            add(spans, candidates, page, first.upper, last.upper, upper, width, height, ScoreSlurSpan.Placement.ABOVE);
            add(spans, candidates, page, first.lower, last.lower, lower, width, height, ScoreSlurSpan.Placement.BELOW);
        }
        return spans.size() == source.spans().size() ? source
                : ScoreSlurSource.capture(spans, candidates, List.of(new ScoreSlurPages.Page(page, notes.size())));
    }

    /** A moving upstem voice can share its opening pitch with a sustained downstem dyad. */
    private static void appendMovingVoice(List<ScoreSlurPages.Span> spans, List<ScoreSlurPages.Span> candidates,
            int page, List<PrintedSlurOwners.Head> opening, List<PrintedSlurOwners.Head> closing,
            List<ScoreNoteEvent> notes, List<PlayingTechniqueDetector.Staff> staffs,
            byte[] original, byte[] prepared, int width, int height, Set<PrintedSlurOwners.Tie> ties) {
        if (opening.size() < 3 || closing.get(0).attack() - opening.get(0).attack() != 10080) return;
        PrintedSlurOwners.Head first = null, last = null, held = null, other = null;
        for (var head : opening) {
            if (head.staffIndex() != 1) continue;
            var note = notes.get(head.owner());
            if (!plain(note)) return;
            if (note.stemDirection() == 1 && note.unbeamedDurationBeats() == 1 && first == null) first = head;
            else if (note.stemDirection() <= 0 && note.unbeamedDurationBeats() == 2 && other == null) {
                other = held;
                held = head;
            } else return;
        }
        if (first == null || other == null) return;
        for (var head : closing) {
            if (head.staffIndex() != 1) continue;
            var note = notes.get(head.owner());
            if (last != null || !plain(note) || note.stemDirection() != 1 || note.unbeamedDurationBeats() != 1)
                return;
            last = head;
        }
        if (last == null || !changingPitch(first, last, ties)) return;
        var a = notes.get(first.owner());
        var b = notes.get(last.owner());
        var c = notes.get(held.owner());
        var d = notes.get(other.owner());
        if (a.measureIndex() != b.measureIndex() || a.measureIndex() != c.measureIndex()
                || a.measureIndex() != d.measureIndex() || Math.min(c.stemDirection(), d.stemDirection()) != -1
                || a.staffStep() < Math.max(c.staffStep(), d.staffStep()) || c.staffStep() == d.staffStep()
                || Math.min(a.staffStep(), b.staffStep()) < 9) return;
        for (var span : spans)
            if ((span.start().pageIndex() == page && span.start().noteIndex() == first.owner())
                    || (span.end().pageIndex() == page && span.end().noteIndex() == last.owner())) return;
        for (var staff : staffs) {
            float gap = staff.gap();
            if (staff.count() != 2 || staff.index() != 1 || gap < 12 || gap > 25
                    || Math.abs(staff.bottom() - first.y() - a.staffStep() * .5f * gap) > gap
                    || Math.abs(held.x() - first.x()) > 1.5f * gap || Math.abs(other.x() - first.x()) > 1.5f * gap
                    || last.x() - first.x() < 4.8f * gap || last.x() - first.x() > 7.6f * gap
                    || Math.abs(first.y() - last.y()) < .7f * gap || Math.abs(first.y() - last.y()) > 2 * gap)
                continue;
            boolean adjacent = Math.abs(c.staffStep() - d.staffStep()) == 1;
            var bow = movingBow(original, width, height, first, last, gap, adjacent);
            if (bow != null && bow.agrees(movingBow(prepared, width, height, first, last, gap, adjacent), gap))
                add(spans, candidates, page, first, last, bow, width, height, ScoreSlurSpan.Placement.ABOVE);
            return;
        }
    }

    private static boolean plain(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.beamCount() == 0 && note.augmentationDots() == 0 && note.tupletDivisor() == 1
                && !note.crossStaffBeam() && !note.tiedFromPrevious();
    }

    private static Arc movingBow(byte[] ink, int width, int height, PrintedSlurOwners.Head a,
            PrintedSlurOwners.Head b, float gap, boolean adjacent) {
        // A second in the held chord can displace the moving stem by a head width.
        int x0 = Math.round(a.x() + (adjacent ? 1.78f : .65f) * gap);
        int x1 = Math.round(b.x() - .61f * gap);
        float slope = (b.y() - a.y()) / (b.x() - a.x());
        if (x0 < 0 || x1 >= width || x0 >= x1) return null;
        // The bow can start higher to clear an accidental on the destination note.
        float baseline = a.y() + slope * (x0 - a.x());
        int top = Math.round(baseline - 2.35f * gap), bottom = Math.round(baseline - .56f * gap);
        if (top < 0 || bottom >= height) return null;
        float y0 = ribbon(ink, width, x0, top, bottom, 1, Math.round(.4f * gap),
                baseline - 1.25f * gap, Float.NaN, gap);
        if (!Float.isFinite(y0)) return null;
        float y1 = b.y() + slope * (x1 - b.x()) - 1.23f * gap;
        return follow(ink, width, height, x0, x1, y0, y1, gap, true, true);
    }

    private static Chord chord(List<PrintedSlurOwners.Head> group, List<ScoreNoteEvent> notes) {
        if (group.size() < 4 || group.size() > 6) return null;
        PrintedSlurOwners.Head upper = null, lower = null;
        float upperBottom = 0, lowerBottom = 0;
        int ups = 0, downs = 0;
        for (var head : group) {
            var note = notes.get(head.owner());
            int measure = notes.get(group.get(0).owner()).measureIndex();
            int direction = head.staffIndex() == 0 ? 1 : -1;
            if (note.measureIndex() != measure || note.stemDirection() != direction
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || note.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || note.beamCount() != 0 || note.unbeamedDurationBeats() != 1 || note.augmentationDots() != 0
                    || note.tupletDivisor() != 1 || note.crossStaffBeam() || note.tiedFromPrevious()) return null;
            if (direction == 1) {
                ups++;
                if (upper == null || head.y() < upper.y()) upper = head;
                upperBottom = Math.max(upperBottom, head.y());
            } else {
                downs++;
                if (lower == null || head.y() < lower.y()) lower = head;
                lowerBottom = Math.max(lowerBottom, head.y());
            }
        }
        if (ups < 2 || downs != 2) return null;
        for (var head : group) {
            if (Math.abs(head.x() - upper.x()) > 5) return null;
        }
        return new Chord(upper, lower, upperBottom - upper.y(), lowerBottom - lower.y());
    }

    private static boolean changingPitch(PrintedSlurOwners.Head first, PrintedSlurOwners.Head last,
            Set<PrintedSlurOwners.Tie> ties) {
        return first.owner() < last.owner() && first.soundingPitch() >= 0 && last.soundingPitch() >= 0
                && first.soundingPitch() != last.soundingPitch()
                && !ties.contains(new PrintedSlurOwners.Tie(first.owner(), last.owner()));
    }

    private static boolean shape(Chord first, Chord last, float gap) {
        float span = (last.upper.x() - first.upper.x()) / gap;
        float rise = (last.upper.y() - first.upper.y()) / gap;
        float lowerRise = (last.lower.y() - first.lower.y()) / gap;
        return span >= 3.4f && span <= 4.75f && rise >= .36f && rise <= .80f
                && lowerRise >= .26f && lowerRise <= .74f
                && first.upperHeight >= 1.5f * gap && last.upperHeight >= 1.5f * gap
                && first.lowerHeight >= 2.2f * gap && last.lowerHeight >= 2.2f * gap
                && first.lower.y() - first.upper.y() >= 3.1f * gap
                && last.lower.y() - last.upper.y() >= 3.1f * gap;
    }

    /** Follow one separated vertical ribbon at each column, requiring curvature on both arms. */
    private static Arc trace(byte[] ink, int width, int height, PrintedSlurOwners.Head a,
            PrintedSlurOwners.Head b, float gap, boolean above) {
        int x0 = Math.round(a.x() + (above ? .61f : -.22f) * gap);
        int x1 = Math.round(b.x() + (above ? .10f : -.94f) * gap);
        float y0 = a.y() + (above ? -.85f : 1.10f) * gap;
        float y1 = b.y() + (above ? -1.06f : .85f) * gap;
        return follow(ink, width, height, x0, x1, y0, y1, gap, above, false);
    }

    private static Arc follow(byte[] ink, int width, int height, int x0, int x1, float y0, float y1,
            float gap, boolean above, boolean fine) {
        if (x0 < 0 || x1 >= width || x1 - x0 < gap * 2.7f) return null;
        int size = x1 - x0 + 1, radius = Math.round((fine ? .68f : .53f) * gap);
        int maximum = Math.round((fine ? .40f : .72f) * gap);
        float[] path = new float[size];
        float last = Float.NaN, sign = above ? -1 : 1;
        int holes = 0, totalHoles = 0;
        for (int x = x0; x <= x1; x++) {
            float t = (x - x0) / (float) (size - 1);
            float expected = y0 + (y1 - y0) * t + sign * gap * .59f * 4 * t * (1 - t);
            int from = Math.round(expected) - radius, to = Math.round(expected) + radius;
            if (from <= 0 || to >= height - 1) return null;
            float y = ribbon(ink, width, x, from, to, fine ? 1 : 2, maximum, expected, last, gap);
            if (!Float.isFinite(y)) {
                if (x == x0 || x == x1 || ++holes > (fine ? 4 : 2) || ++totalHoles > (fine ? .12f : .075f) * size) return null;
            } else {
                holes = 0;
                last = y;
            }
            path[x - x0] = y;
        }
        float start = path[0], end = path[size - 1];
        if (Math.abs(start - y0) > .25f * gap || Math.abs(end - y1) > .25f * gap) return null;
        float peak = 0, near = 0, far = 0;
        for (int i = 0; i < size; i++) {
            if (!Float.isFinite(path[i])) continue;
            float t = i / (float) (size - 1);
            float depth = sign * (path[i] - (start + (end - start) * t));
            if (t >= .35f && t <= .65f) peak = Math.max(peak, depth);
            if (t >= .20f && t <= .32f) near = Math.max(near, depth);
            if (t >= .68f && t <= .80f) far = Math.max(far, depth);
        }
        return peak >= (fine ? .35f : .39f) * gap && peak <= (fine ? .87f : .81f) * gap && near >= .27f * gap && far >= .27f * gap
                ? new Arc(x0, start, x1, end, peak) : null;
    }

    private static float ribbon(byte[] ink, int width, int x, int from, int to, int minimum, int maximum,
            float expected, float previous, float gap) {
        int start = from;
        float nearest = Float.NaN, distance = Float.POSITIVE_INFINITY;
        for (int y = from; y <= to + 1; y++) {
            if (y <= to && (ink[y * width + x] & 255) < 163) continue;
            int length = y - start;
            if (length >= minimum && length <= maximum && start > from && y <= to) {
                float center = (start + y - 1) * .5f;
                if ((!Float.isFinite(previous) || Math.abs(center - previous) <= .22f * gap)
                        && Math.abs(center - expected) < distance) {
                    distance = Math.abs(center - expected);
                    nearest = center;
                }
            }
            start = y + 1;
        }
        return nearest;
    }

    private static void add(List<ScoreSlurPages.Span> spans, List<ScoreSlurPages.Span> candidates,
            int page, PrintedSlurOwners.Head first, PrintedSlurOwners.Head last, Arc arc,
            int width, int height, ScoreSlurSpan.Placement placement) {
        var a = new ScoreSlurPages.Anchor(page, first.owner());
        var b = new ScoreSlurPages.Anchor(page, last.owner());
        if (spans.stream().anyMatch(s -> s.start().equals(a) && s.end().equals(b))) return;
        var proof = new ScoreSlurSpan.ArcEvidence(page, arc.left / (float) width, arc.start / height,
                arc.right / (float) width, arc.end / height);
        spans.add(new ScoreSlurPages.Span("printed-opposed-chord:" + page + ":" + first.owner(),
                a, b, placement, ScoreSlurSpan.LineType.SOLID, List.of(proof)));
        candidates.removeIf(s -> s.start().equals(a) && s.end().equals(b));
    }
}
