// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import io.github.luckolite.interpreter.ContinuousTripleBeams.Head;

/** A printed nine over a deep beam, closed by eight independently owned ordinary thirty-seconds. */
final class PrintedNonuplets {
    private PrintedNonuplets() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] raw, byte[] prepared,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (raw == null || prepared == null || raw == prepared || raw.length != (long) width * height
                || prepared.length != raw.length || staffs == null || staffs.size() > 128
                || score.notes().size() > 4096 || score.beamSource().noteOrigins().size() != score.notes().size() || score.openingPickup())
            return score;
        var source = score.beamSource();
        var partners = source.resolve().groups().stream().filter(g -> literalGroup(g, score.notes(), 8, false)).toList();
        if (partners.isEmpty()) return score;
        var notes = score.notes();
        var updated = new ArrayList<>(notes);
        var changed = new HashSet<Integer>();
        for (var partner : partners) {
            var ordinary = owners(partner, notes);
            var first = ordinary.get(0);
            var last = ordinary.get(7);
            if (first.positionInMeasure() > .20f || first.staffCount() != 2) continue;
            int staffIndex = 1 - first.staffIndex();
            var region = score.measures().get(first.measureIndex());
            for (var staff : staffs) {
                float gap = staff.gap();
                float center = (staff.top() + staff.bottom()) * .5f / height;
                if (staff.count() != 2 || staff.index() != staffIndex || gap < 10 || gap > 28
                        || center < region.top() || center > region.bottom()) continue;
                var run = new ArrayList<Head>();
                for (int i = 0; i < notes.size(); i++) {
                    var n = notes.get(i);
                    if (n.measureIndex() != first.measureIndex() || n.staffIndex() != staffIndex
                            || n.positionInMeasure() < first.positionInMeasure() - .04f
                            || n.positionInMeasure() > last.positionInMeasure() + .04f) continue;
                    run.add(new Head(i, n, (region.left() + n.positionInMeasure()
                            * (region.right() - region.left())) * width, n.pageY() * height));
                }
                run.sort(Comparator.comparingDouble(Head::x));
                if (run.size() != 9 || run.stream().anyMatch(h -> !candidate(h.note()))
                        || run.stream().filter(h -> h.note().beamCount() == 3).count() < 2) continue;
                var written = run.stream().map(Head::note).toList();
                if (!sameOpeningPulse(score, written, ordinary) || !regularSpacing(run, gap)) continue;
                long up = written.stream().filter(n -> n.stemDirection() > 0).count();
                long down = written.stream().filter(n -> n.stemDirection() < 0).count();
                if (up > 0 && down > 0 || Math.max(up, down) < written.size() * .7f) continue;
                int direction = up > 0 ? 1 : -1;
                if (!printedNine(run, gap, raw, prepared, width, height)
                        || ContinuousTripleBeams.provesRun(run, gap, -direction, raw, prepared, width, height, true) == null)
                    continue;
                var rebuilt = ContinuousTripleBeams.graph(source, run);
                if (rebuilt == source) continue;
                source = rebuilt;
                for (var h : run) {
                    updated.set(h.owner(), h.note().withBeamAndStem(3, direction, 0)
                            .withArticulations(NoteOrnament.withTremolo(h.note().articulations(), 0))
                            .withTupletRatio(9, 8));
                    changed.add(h.owner());
                }
            }
        }
        return changed.isEmpty() ? score
                : score.withNotes(updated, IntStream.range(0, notes.size()).boxed().toList())
                        .withBeamSource(source).withClockContextSource(score.clockContextSource().withoutNoteObservations(changed));
    }

    private static boolean candidate(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.staffCount() == 2 && note.beamCount() >= 3 && note.beamCount() <= 4
                && note.tupletDivisor() == 1 && note.augmentationDots() == 0 && !note.crossStaffBeam()
                && !ScoreNoteTiming.grace(note) && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0;
    }

    private static boolean regularSpacing(List<Head> run, float gap) {
        for (int i = 1; i < run.size(); i++) {
            float spacing = run.get(i).x() - run.get(i - 1).x();
            if (spacing < 1.2f * gap || spacing > 3.2f * gap) return false;
        }
        return true;
    }

    private static boolean printedNine(List<Head> run, float gap, byte[] raw, byte[] prepared, int width, int height) {
        float center = (run.get(0).x() + run.get(8).x()) * .5f;
        float topHead = run.stream().map(Head::y).min(Float::compare).orElseThrow();
        float middle = run.get(4).x();
        int left = Math.max(0, Math.round(Math.min(center, middle) - gap * 1.6f));
        int right = Math.min(width - 1, Math.round(Math.max(center, middle) + gap * 1.6f));
        int top = Math.max(0, Math.round(topHead - gap * 3f));
        int bottom = Math.min(height - 1, Math.round(topHead - gap * .6f));
        if (right <= left || bottom <= top) return false;
        var a = nineIn(raw, width, height, left, top, right, bottom, gap);
        var b = nineIn(prepared, width, height, left, top, right, bottom, gap);
        return a != null && b != null && Math.abs(a.left - b.left) <= gap * .25f
                && Math.abs(a.top - b.top) <= gap * .25f && Math.abs(a.right - b.right) <= gap * .25f
                && Math.abs(a.bottom - b.bottom) <= gap * .25f;
    }

    private static RawNumeralComponents.Component nineIn(byte[] gray, int width, int height,
            int left, int top, int right, int bottom, float gap) {
        RawNumeralComponents.Component found = null;
        for (var c : RawNumeralComponents.captureLongWindow(gray, width, height, left, top, right, bottom, 160).components()) {
            int w = c.right - c.left + 1, h = c.bottom - c.top + 1;
            if (c.left <= left || c.right >= right || c.top <= top || c.bottom >= bottom
                    || w < gap * .35f || w > gap * 1.35f || h < gap * .75f || h > gap * 1.65f) continue;
            byte[] rotated = new byte[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                rotated[y * w + x] = gray[(c.bottom - y) * width + c.right - x];
            if (TupletSixGlyph.matches(rotated, w, 0, 0, w, h) && OctaveClefDigit.holes(rotated, w, 0, 0, w, h) == 1) {
                if (found != null) return null;
                found = c;
            }
        }
        return found;
    }

    /** Only complete ordinary and explicit 9:8 source groups may provide the opposed metric clock. */
    private static boolean literalGroup(ScoreBeamSource.ResolvedGroup group, List<ScoreNoteEvent> notes,
            int count, boolean nonuplet) {
        if (group.columns().size() != count || group.source().bridges().stream().anyMatch(mask -> mask != 7)
                || !group.source().hooks().isEmpty() || group.source().tupletMark() != null
                || group.columns().stream().anyMatch(c -> !c.usable() || c.owners().size() != 1)) return false;
        var written = owners(group, notes);
        var first = written.get(0);
        return written.stream().allMatch(n -> n.kind() == ScoreNoteEvent.Kind.PITCHED
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.staffCount() == 2
                && n.measureIndex() == first.measureIndex() && n.staffIndex() == first.staffIndex()
                && n.beamCount() == 3 && n.augmentationDots() == 0 && !n.crossStaffBeam() && !ScoreNoteTiming.grace(n)
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && (nonuplet ? n.printedNonuplet() : n.tupletDivisor() == 1));
    }

    private static List<ScoreNoteEvent> owners(ScoreBeamSource.ResolvedGroup group, List<ScoreNoteEvent> notes) {
        return group.columns().stream().map(c -> notes.get(c.owners().get(0))).toList();
    }

    private static boolean sameOpeningPulse(ScorePageInterpretation score, List<ScoreNoteEvent> written,
            List<ScoreNoteEvent> ordinary) {
        var first = written.get(0);
        var partner = ordinary.get(0);
        int measure = first.measureIndex();
        if (first.positionInMeasure() > .20f || first.staffIndex() == partner.staffIndex()
                || partner.measureIndex() != measure || Math.abs(first.positionInMeasure() - partner.positionInMeasure()) > .04f
                || Math.abs(written.get(8).positionInMeasure() - ordinary.get(7).positionInMeasure()) > .04f) return false;
        if (score.notes().stream().anyMatch(n -> n.measureIndex() == measure
                && (n.staffIndex() == first.staffIndex() && n.positionInMeasure() < first.positionInMeasure() - .012f
                    || n.staffIndex() == partner.staffIndex() && n.positionInMeasure() < partner.positionInMeasure() - .012f))) return false;
        return score.rests().stream().noneMatch(r -> r.measureIndex() == measure
                && (r.staffIndex() == first.staffIndex() && r.positionInMeasure() <= written.get(8).positionInMeasure()
                    || r.staffIndex() == partner.staffIndex() && r.positionInMeasure() <= ordinary.get(7).positionInMeasure()));
    }

    static Map<ScoreNoteEvent, Double> onsets(ScorePageInterpretation score) {
        if (score.openingPickup() || score.notes().stream().noneMatch(ScoreNoteEvent::printedNonuplet)) return Map.of();
        var groups = score.beamSource().resolve().groups();
        var notes = score.notes();
        var result = new IdentityHashMap<ScoreNoteEvent, Double>();
        for (var group : groups) {
            if (!literalGroup(group, notes, 9, true)) continue;
            var written = owners(group, notes);
            for (var partner : groups) {
                if (!literalGroup(partner, notes, 8, false)) continue;
                var ordinary = owners(partner, notes);
                if (!sameOpeningPulse(score, written, ordinary)) continue;
                for (int i = 0; i < 9; i++) result.put(written.get(i), i / 9.0);
                for (int i = 0; i < 8; i++) result.put(ordinary.get(i), i / 8.0);
                anchorFollowing(notes, written.get(8), ordinary.get(7), result);
                break;
            }
        }
        return result;
    }

    private static void anchorFollowing(List<ScoreNoteEvent> notes, ScoreNoteEvent writtenEnd,
            ScoreNoteEvent ordinaryEnd, Map<ScoreNoteEvent, Double> onsets) {
        var a = following(notes, writtenEnd);
        var b = following(notes, ordinaryEnd);
        if (a == null || b == null || Math.abs(a.positionInMeasure() - b.positionInMeasure()) >= .025f) return;
        for (var n : notes) {
            if (n.measureIndex() == a.measureIndex()
                    && (n.staffIndex() == a.staffIndex() && Math.abs(n.positionInMeasure() - a.positionInMeasure()) < .018f
                        || n.staffIndex() == b.staffIndex() && Math.abs(n.positionInMeasure() - b.positionInMeasure()) < .018f))
                onsets.put(n, 1.0);
        }
    }

    private static ScoreNoteEvent following(List<ScoreNoteEvent> notes, ScoreNoteEvent end) {
        return notes.stream().filter(n -> n.measureIndex() == end.measureIndex() && n.staffIndex() == end.staffIndex()
                && n.positionInMeasure() > end.positionInMeasure() + .025f)
                .min(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure)).orElse(null);
    }
}
