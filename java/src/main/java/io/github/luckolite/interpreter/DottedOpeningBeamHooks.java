// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Retains a physical backward hook or third bridge in a dotted opening group. */
final class DottedOpeningBeamHooks {
    private DottedOpeningBeamHooks() {}

    private record Head(int index, ScoreNoteEvent note, float x, float y) {}

    static ScorePageInterpretation apply(
            ScorePageInterpretation score, byte[] gray, byte[] source, int width, int height) {
        if (gray == null
                || source == null
                || width < 1
                || height < 1
                || (long) width * height != gray.length
                || gray.length != source.length) return score;
        var beams = score.beamSource();
        if (beams.groups().isEmpty()) return score;
        var byMeasure = new HashMap<Integer, List<Head>>();
        var byOrigin = new HashMap<ScoreBeamSource.Anchor, Head>();
        for (int i = 0; i < score.notes().size(); i++) {
            var note = score.notes().get(i);
            int measure = note.measureIndex();
            if (measure < 0 || measure >= score.measures().size()) continue;
            var bounds = score.measures().get(measure);
            float x =
                    (bounds.left() + note.positionInMeasure() * (bounds.right() - bounds.left()))
                            * width;
            var head = new Head(i, note, x, note.pageY() * height);
            byMeasure.computeIfAbsent(measure, ignored -> new ArrayList<>()).add(head);
            var origin = beams.noteOrigins().get(i);
            if (origin.isPresent())
                byOrigin.merge(origin.get(), head, (a, b) -> new Head(-1, a.note, a.x, a.y));
        }
        for (var row : byMeasure.values()) row.sort(Comparator.comparingDouble(Head::x));

        Set<ScoreBeamSource.Anchor> claimed = new HashSet<>();
        for (var group : beams.groups())
            for (var column : group.columns()) claimed.addAll(column.members());
        for (var column : beams.detachedColumns()) claimed.addAll(column.members());
        var revised = new ArrayList<ScoreBeamSource.Group>();
        boolean changed = false;
        ArrayList<ScoreNoteEvent> notes = null;
        for (var group : beams.groups()) {
            var next =
                    complete(
                            group,
                            beams,
                            byOrigin,
                            byMeasure,
                            claimed,
                            score.measures(),
                            gray,
                            source,
                            width,
                            height);
            if (group.bridges().equals(List.of(1, 3)) && group.hooks().isEmpty()) {
                var a = monophonic(group.columns().get(0), byOrigin);
                var b = monophonic(group.columns().get(1), byOrigin);
                var c = monophonic(group.columns().get(2), byOrigin);
                if (a != null && thirdBridge(score, a, b, c, byMeasure.get(a.note.measureIndex()), gray, source, width, height)) {
                    if (notes == null) notes = new ArrayList<>(score.notes());
                    notes.set(b.index, b.note.withBeamAndStem(3, -1));
                    notes.set(c.index, c.note.withBeamAndStem(3, -1));
                    next = new ScoreBeamSource.Group(group.id(), group.columns(), List.of(1, 7), List.of());
                }
            }

            changed |= next != group;
            revised.add(next);
        }
        if (notes != null) {
            var owners = new ArrayList<Integer>(notes.size());
            for (int i = 0; i < notes.size(); i++) owners.add(i);
            score = score.withNotes(notes, owners).withClockContextSource(score.clockContextSource());
        }
        return changed
                ? score.withBeamSource(
                        new ScoreBeamSource(revised, beams.detachedColumns(), beams.noteOrigins()))
                : score;
    }

    // A dotted eighth followed by two short attacks closes one beat
    // only if the short pair carries a third bridge. Thick staff lines
    // can merge the observed strokes. Permit a missing direction only on
    // a short attack whose shaft and all three rails survive in both rasters.
    private static boolean thirdBridge(ScorePageInterpretation score, Head a, Head b, Head c,
            List<Head> row, byte[] gray, byte[] raw, int w, int h) {
        if (a == null || b == null || c == null || a.index < 0 || b.index < 0 || c.index < 0
                || a.note.beamCount() != 1 || a.note.augmentationDots() != 1
                || b.note.beamCount() != 2 || c.note.beamCount() != 2
                || b.note.augmentationDots() != 0 || c.note.augmentationDots() != 0
                || a.note.stemDirection() != -1 || b.note.stemDirection() > 0 || c.note.stemDirection() > 0
                || b.note.stemDirection() == 0 && c.note.stemDirection() == 0
                || a.note.staffIndex() != b.note.staffIndex() || a.note.staffIndex() != c.note.staffIndex()
                || a.note.measureIndex() != b.note.measureIndex() || a.note.measureIndex() != c.note.measureIndex())
            return false;
        int m = a.note.measureIndex();
        if (m == 0 && score.openingPickup() || score.measures().get(m).cadenceQuarterBeats() != 0) return false;
        double span = 4, beats = 0;
        for (var meter : score.meterChanges()) if (meter.measureIndex() <= m) span = meter.quarterBeats();
        if (span == 0 || span % 1 != 0) return false;
        float last = -1;
        for (var head : row) {
            var n = head.note;
            if (n.staffIndex() != a.note.staffIndex()) continue;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.tupletDivisor() != 1 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                    || n.stemDirection() == 0 && head != b && head != c
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.positionInMeasure() - last < .018f || head == a && beats % 1 != 0) return false;
            last = n.positionInMeasure();
            beats += ScoreNoteTiming.writtenDurationBeats(n);
        }
        int distance = c.note.staffStep() - a.note.staffStep();
        if (beats != span + .25 || Math.abs(distance) < 2) return false;
        float gap = 2 * (a.y - c.y) / distance;
        return gap >= 9 && gap <= 35 && a.x < b.x && c.x - b.x > 1.3f * gap && c.x - b.x < 4 * gap
                && threeRails(gray, w, h, b, c, gap) && (raw == gray || threeRails(raw, w, h, b, c, gap));
    }

    private static boolean threeRails(byte[] image, int w, int h, Head b, Head c, float gap) {
        var left = PairedTremoloInk.stem(image, w, h, b.x, b.y, gap, -1);
        var right = PairedTremoloInk.stem(image, w, h, c.x, c.y, gap, -1);
        if (left == null || right == null || Math.abs(left.endY() - right.endY()) > .45f * gap) return false;
        int margin = Math.round(.28f * gap), start = left.x() + margin, stop = right.x() - margin;
        int top = Math.min(left.endY(), right.endY()) - Math.round(3 * gap);
        int bottom = Math.max(left.endY(), right.endY()) + Math.round(.3f * gap);
        if (stop - start < .65f * gap || top < 0 || bottom >= h) return false;
        int count = 0, depth = 0, previous = -1;
        for (int y = top; y <= bottom; y++) {
            int dark = 0;
            for (int x = start; x <= stop; x++) if ((image[y * w + x] & 255) < 150) dark++;
            if (dark >= .78f * (stop - start + 1)) {
                depth++;
                continue;
            }
            if (depth >= .34f * gap) {
                if (depth > .90f * gap || previous >= 0 && (y - previous < .65f * gap || y - previous > 1.3f * gap))
                    return false;
                previous = y;
                count++;
            }
            depth = 0;
        }
        return count == 3 && Math.abs(previous - left.endY()) <= .3f * gap;
    }

    private static ScoreBeamSource.Group complete(
            ScoreBeamSource.Group group,
            ScoreBeamSource beamSource,
            HashMap<ScoreBeamSource.Anchor, Head> byOrigin,
            HashMap<Integer, List<Head>> byMeasure,
            Set<ScoreBeamSource.Anchor> claimed,
            List<MeasureRegion> measures,
            byte[] gray,
            byte[] source,
            int width,
            int height) {
        int columns = group.columns().size();
        if (columns < 2
                || columns > 3
                || group.bridges().get(0) != 1
                || !group.hooks().isEmpty()
                || columns == 3 && group.bridges().get(1) != 3) return group;
        var first = monophonic(group.columns().get(0), byOrigin);
        var dotted = monophonic(group.columns().get(1), byOrigin);
        if (!pitchedUp(first, 1, 0)
                || !pitchedUp(dotted, 2, 1)
                || first.note.measureIndex() != dotted.note.measureIndex()) return group;
        int measure = first.note.measureIndex();
        var row = byMeasure.get(measure);
        int offset = row.indexOf(first);
        if (offset < 0 || offset + 2 >= row.size() || row.get(offset + 1) != dotted) return group;
        var shortNote = row.get(offset + 2);
        if (!pitchedUp(shortNote, 3, 0)
                || first.note.staffIndex() != dotted.note.staffIndex()
                || first.note.staffIndex() != shortNote.note.staffIndex()
                || first.note.clefBottomDiatonic() != dotted.note.clefBottomDiatonic()
                || first.note.clefBottomDiatonic() != shortNote.note.clefBottomDiatonic())
            return group;
        var anchor = beamSource.noteOrigins().get(shortNote.index).orElse(null);
        if (anchor == null
                || byOrigin.get(anchor) != shortNote
                || anchor.pageIndex() != group.columns().get(0).members().get(0).pageIndex()
                || (columns == 3
                        ? monophonic(group.columns().get(2), byOrigin) != shortNote
                        : claimed.contains(anchor))) return group;

        var bounds = measures.get(measure);
        float gap = (bounds.bottom() - bounds.top()) * height / 8.2f;
        if (gap < 10
                || gap > 27
                || !distinctSpacing(first.x, dotted.x, gap)
                || !distinctSpacing(dotted.x, shortNote.x, gap)
                || offset > 0 && first.x - row.get(offset - 1).x < gap * 1.05f
                || offset + 3 < row.size() && row.get(offset + 3).x - shortNote.x < gap * 1.05f
                || !ownsHook(gray, width, height, shortNote, dotted, gap)
                || source != gray && !ownsHook(source, width, height, shortNote, dotted, gap))
            return group;

        List<ScoreBeamSource.Column> members = group.columns();
        List<Integer> bridges = group.bridges();
        if (columns == 2) {
            claimed.add(anchor);
            members =
                    List.of(
                            members.get(0),
                            members.get(1),
                            new ScoreBeamSource.Column(List.of(anchor)));
            bridges = List.of(1, 3);
        }
        return new ScoreBeamSource.Group(
                group.id(),
                members,
                bridges,
                List.of(new ScoreBeamSource.Hook(2, 3, ScoreBeamSource.Direction.BACKWARD)));
    }

    private static Head monophonic(
            ScoreBeamSource.Column column, HashMap<ScoreBeamSource.Anchor, Head> handles) {
        return column.members().size() == 1 ? handles.get(column.members().get(0)) : null;
    }

    private static boolean pitchedUp(Head head, int beams, int dots) {
        if (head == null || head.index < 0) return false;
        var n = head.note;
        return n.kind() == ScoreNoteEvent.Kind.PITCHED
                && n.staffCount() == 1
                && n.stemDirection() == 1
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.unbeamedDurationBeats() == 0
                && n.beamCount() == beams
                && n.augmentationDots() == dots
                && n.tupletDivisor() == 1
                && n.leadingRestBeats() == 0
                && n.followingRestBeats() == 0
                && !n.crossStaffBeam()
                && (n.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static boolean distinctSpacing(float a, float b, float gap) {
        return b - a >= gap * 1.65f && b - a <= gap * 4.1f;
    }

    private static boolean ownsHook(byte[] gray, int w, int h, Head owner, Head dotted, float gap) {
        return OwnedTertiaryBeamlets.provesMonophonicBackwardHook(
                gray,
                w,
                h,
                new OwnedTertiaryBeamlets.Head(owner.index, owner.note, owner.x, owner.y, gap),
                new OwnedTertiaryBeamlets.Head(dotted.index, dotted.note, dotted.x, dotted.y, gap),
                gap);
    }
}
