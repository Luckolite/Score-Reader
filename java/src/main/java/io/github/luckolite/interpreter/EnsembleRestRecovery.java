// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

final class EnsembleRestRecovery {
    private EnsembleRestRecovery() {}

    // A blurred third beam can become a dot or vanish into the second.
    // Require two independently printed, aligned parts with a complete
    // sixteenth pulse on either side of a single short subdivision.
    static void recoverEnsembleSubdivision(List<DetectedNote> heads, List<ScoreNoteEvent> events,
            byte[] source, int width, int height) {
        if (source == null || heads.size() != events.size()) return;
        for (int start = 0, end; start < events.size(); start = end) {
            int measure = events.get(start).measureIndex();
            end = start + 1;
            while (end < events.size() && events.get(end).measureIndex() == measure) end++;
            if (events.get(start).staffCount() < 3 || end - start > 512) continue;
            var voices = new java.util.LinkedHashMap<Integer, List<Integer>>();
            for (int i = start; i < end; i++)
                voices.computeIfAbsent(events.get(i).staffIndex(), unused -> new ArrayList<>()).add(i);
            OpeningSignatureRuns.alignOpeningFlags(events, voices.values());
            var confirmed = new ArrayList<List<Integer>>();
            int pair = -1;
            for (var voice : voices.values()) {
                if (voice.size() < 9 || voice.size() % 4 != 1) continue;
                int singles = 0, candidate = -1;
                for (int i = 0; i < voice.size(); i++) {
                    int index = voice.get(i);
                    var e = events.get(index);
                    if (e.beamCount() < 1 || e.beamCount() > 3 || e.crossStaffBeam()
                            || e.tupletDivisor() > 1 || (e.articulations() & NoteOrnament.GRACE) != 0
                            || e.kind() != ScoreNoteEvent.Kind.PITCHED) { singles = voice.size(); break; }
                    if (e.beamCount() == 1) singles++;
                    if (i + 1 == voice.size()) continue;
                    var left = heads.get(index);
                    var right = heads.get(voice.get(i + 1));
                    float gap = left.staffGap();
                    float span = right.head().centerX() - left.head().centerX();
                    if (span < 1.5f * gap) { singles = voice.size(); break; }
                    if (span > 9 * gap || gap < 9 || gap > 30 || e.stemDirection() == 0) continue;
                    int x = Math.round((left.head().centerX() + right.head().centerX()) * .5f);
                    int y = Math.round((left.head().centerY() + right.head().centerY()) * .5f);
                    if (OpeningSignatureRuns.threePrintedBeams(source, width, height, x, y, gap, e.stemDirection())) {
                        if (candidate >= 0) { singles = voice.size(); break; }
                        candidate = i;
                    }
                }
                if (singles > voice.size()/2 || candidate < 0 || (pair >= 0 && pair != candidate)) continue;
                if (!confirmed.isEmpty()) {
                    var prior = confirmed.get(0);
                    if (prior.size() != voice.size()) continue;
                    boolean aligned = true;
                    for (int i = 0; i < voice.size(); i++) {
                        var head = heads.get(voice.get(i));
                        if (Math.abs(head.head().centerX() - heads.get(prior.get(i)).head().centerX()) > head.staffGap())
                            aligned = false;
                    }
                    if (!aligned) continue;
                }
                pair = candidate;
                confirmed.add(voice);
            }
            if (confirmed.size() < 2) continue;
            // The timing pass needs a complete pulse. Only extend the
            // subdivision when each other column has a witnessed double beam.
            boolean complete = true;
            for (int i = 0; i < confirmed.get(0).size(); i++) {
                if (i == pair || i == pair + 1) continue;
                boolean doubled = false;
                for (var voice : confirmed) {
                    var event = events.get(voice.get(i));
                    if (event.beamCount() == 2 && event.augmentationDots() == 0) doubled = true;
                    if (event.beamCount() > 2) complete = false;
                }
                if (!doubled) complete = false;
            }
            if (!complete) continue;
            for (var voice : confirmed) {
                for (int i = 0; i < voice.size(); i++) {
                    int index = voice.get(i);
                    var e = events.get(index);
                    events.set(index, e.withBeamDotsAndStem(i == pair || i == pair + 1 ? 3 : 2,
                            0, e.stemDirection()));
                }
            }
        }
    }

    static RestLead repairEnsembleShortRests(List<ScoreNoteEvent> notes,
            List<ScoreRestEvent> rests, List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs,
            byte[] raw, int width, int height) {
        if (raw == null || raw.length != (long) width * height
                || staffs.stream().noneMatch(s -> s.count() >= 3)) return null;
        var edited = new ArrayList<>(notes);
        var silence = new ArrayList<>(rests);
        var byBar = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() >= 3 && n.kind() == ScoreNoteEvent.Kind.PITCHED && !ScoreNoteTiming.grace(n))
                byBar.computeIfAbsent(n.measureIndex(), unused -> new ArrayList<>()).add(i);
        }
        for (var entry : byBar.entrySet()) {
            int m = entry.getKey();
            if (m < 0 || m >= bars.size()) continue;
            var bar = bars.get(m);
            float left = bar.left() * width, span = (bar.right() - bar.left()) * width;
            for (var staff : staffs) {
                float y = (staff.top() + staff.bottom()) * .5f;
                if (staff.count() < 3 || y < bar.top() * height || y > bar.bottom() * height) continue;
                var lane = entry.getValue().stream().filter(i -> edited.get(i).staffIndex() == staff.index()
                        && edited.get(i).staffCount() == staff.count())
                        .sorted(Comparator.comparingDouble(i -> edited.get(i).positionInMeasure())).toList();
                if (lane.isEmpty()) continue;
                boolean monophonic = true;
                float previous = -1;
                for (int id : lane) {
                    var note = edited.get(id);
                    if (note.positionInMeasure() - previous <= .018f || note.crossStaffBeam()
                            || note.tupletDivisor() != 1 || note.visualSize() != ScoreNoteEvent.VisualSize.FULL) {
                        monophonic = false;
                        break;
                    }
                    previous = note.positionInMeasure();
                }
                if (!monophonic) continue;
                float gap = staff.gap();
                if (gap < 10 || gap > 30) continue;
                silence.removeIf(r -> r.measureIndex() == m && r.staffIndex() == staff.index()
                        && r.staffCount() == staff.count() && r.durationBeats() == .25
                        && Math.abs(r.pageY() * height - y) > gap * 3.1f
                        && rests.stream().anyMatch(other -> other.measureIndex() == m
                                && other.staffIndex() != r.staffIndex() && other.staffCount() == r.staffCount()
                                && other.durationBeats() == r.durationBeats()
                                && Math.abs(other.positionInMeasure() - r.positionInMeasure()) * span < gap * .28f
                                && Math.abs(other.pageY() - r.pageY()) * height < gap * .3f));

                var firstNote = edited.get(lane.get(0));
                if (lane.size() == 1 && firstNote.beamCount() == 1 && firstNote.leadingRestBeats() == 1
                        && firstNote.positionInMeasure() > .30f && firstNote.positionInMeasure() < .88f) {
                    var prior = silence.stream().filter(rest -> rest.measureIndex() == m && rest.staffIndex() == staff.index()
                            && rest.durationBeats() == 1 && rest.positionInMeasure() < firstNote.positionInMeasure()).toList();
                    if (prior.size() == 1) {
                        float start = prior.get(0).positionInMeasure();
                        float at = start + (firstNote.positionInMeasure() - start) * .67f;
                        var found = ensembleEighth(raw, width, height, bar, staff, m, left + at * span);
                        if (found != null) {
                            silence.add(found);
                            edited.set(lane.get(0), firstNote.withLeadingRest(1.5f));
                        }
                    }
                }
                for (int k = 0; k < lane.size(); k++) {
                    int id = lane.get(k);
                    var before = edited.get(id);
                    var after = k + 1 < lane.size() ? edited.get(lane.get(k + 1)) : null;
                    if (before.crossStaffBeam() || before.tupletDivisor() != 1
                            || after != null && (after.crossStaffBeam() || after.tupletDivisor() != 1)) continue;
                    float a = before.positionInMeasure(), z = after == null ? 1 : after.positionInMeasure();
                    if ((z - a) * span < gap * 3 || (z - a) * span > gap * 22) continue;
                    var between = silence.stream().filter(r -> r.measureIndex() == m && r.staffIndex() == staff.index()
                            && r.staffCount() == staff.count() && r.positionInMeasure() > a && r.positionInMeasure() < z).toList();
                    if (between.size() > 1) continue;
                    float x = left + span * (a + z) * .5f;
                    var frame = PrintedRestFrameEvidence.restFrame(staff, x);
                    if (between.size() == 1 && between.get(0).durationBeats() == 1) {
                        var quarter = between.get(0);
                        var shortHits = RawBeamedTwoBulbRests.find(raw, width, height,
                                Math.round(left + span * a + gap * 1.25f), Math.round(frame[0] - gap * 5),
                                Math.round(left + span * z - gap * .9f), Math.round(frame[0] + gap * .9f), gap);
                        if (shortHits.size() != 1) continue;
                        var glyph = shortHits.get(0);
                        float position = ((glyph.upper().x() + glyph.lower().x()) * .5f - left) / span;
                        if (Math.abs(quarter.positionInMeasure() - position) * span > gap) continue;
                        silence.remove(quarter);
                        silence.add(new ScoreRestEvent(m, position, (glyph.top() + glyph.bottom()) * .5f / height,
                                (glyph.bottom() - glyph.top() + 1f) / height, staff.index(), staff.count(), .25));
                        edited.set(id, before.withFollowingRest(.25f));
                    } else if (between.isEmpty() && after != null && before.followingRestBeats() == 0
                            && after.beamCount() > 0) {
                        var found = ensembleEighth(raw, width, height, bar, staff, m, x);
                        if (found != null) {
                            silence.add(found);
                            edited.set(id, before.withFollowingRest(.5f));
                        }
                    }
                }
            }
        }
        if (edited.equals(notes) && silence.equals(rests)) return null;
        silence.sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return new RestLead(edited, silence);
    }

    private static ScoreRestEvent ensembleEighth(byte[] raw, int width, int height,
            MeasureRegion bar, SixteenthRestDetector.Staff staff, int measure, float x) {
        float gap = staff.gap();
        for (float shift : new float[] {0, -.33f, .33f, -.66f, .66f, -1f, 1f}) {
            float at = x + shift * gap;
            float bottom = PrintedRestFrameEvidence.restFrame(staff, at)[0];
            float middle = bottom - gap * 2;
            if (at < gap * 3.2f || at >= width - gap * 3.2f
                    || middle < gap * 2.5f || middle >= height - gap * 2.5f) continue;
            for (float offset : new float[] {0, .4f, -.4f, .8f, -.8f, 1.2f, 1.6f, 2f, 2.3f}) {
                float center = middle + offset * gap;
                if (center < gap * 2.5f || center >= height - gap * 2.5f
                        || !StaffRestSilhouette.matchesShortEighth(raw, width, at, Math.round(center), gap / 10))
                    continue;
                float position = (at / width - bar.left()) / (bar.right() - bar.left());
                return new ScoreRestEvent(measure, position, center / height, 1.7f * gap / height,
                        staff.index(), staff.count(), .5);
            }
        }
        return null;
    }

    /** Keep a detected sixteenth rest between a sustained note and the following beamed run. */
    static List<ScoreNoteEvent> attachEnsembleInteriorRest(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        List<ScoreNoteEvent> edited = null;
        for (var rest : rests) {
            if (rest.staffCount() < 3 || rest.kind() != ScoreRestEvent.Kind.LITERAL || rest.durationBeats() != .25)
                continue;
            var lane = new ArrayList<Integer>();
            for (int i = 0; i < notes.size(); i++) {
                var note = notes.get(i);
                if (note.measureIndex() == rest.measureIndex() && note.staffIndex() == rest.staffIndex()
                        && note.staffCount() == rest.staffCount()) lane.add(i);
            }
            if (lane.size() != 4) continue;
            lane.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var prior = notes.get(lane.get(0));
            var first = notes.get(lane.get(1));
            var second = notes.get(lane.get(2));
            var third = notes.get(lane.get(3));
            if (prior.beamCount() != 0 || prior.unbeamedDurationBeats() < 1
                    || lane.stream().map(notes::get).anyMatch(n -> n.kind() != ScoreNoteEvent.Kind.PITCHED
                            || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                            || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || ScoreNoteTiming.grace(n))
                    || first.beamCount() != 2 || second.beamCount() != 2 || third.beamCount() != 2
                    || first.tiedFromPrevious()) continue;
            float pulse = (third.positionInMeasure() - first.positionInMeasure()) / 2;
            if (pulse <= 0 || Math.abs(second.positionInMeasure() - first.positionInMeasure() - pulse) > pulse * .2f
                    || Math.abs(first.positionInMeasure() - rest.positionInMeasure() - pulse) > pulse * .25f
                    || rest.positionInMeasure() - prior.positionInMeasure() < pulse * 1.7f) continue;
            if (edited == null) edited = new ArrayList<>(notes);
            edited.set(lane.get(0), prior.withFollowingRest(.25f));
        }
        return edited == null ? notes : edited;
    }

    /** Recover an opening sixteenth rest aligned with attacks on the other ensemble staves. */
    static RestLead recoverEnsembleOpeningRest(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests, List<MeasureRegion> bars,
            List<SixteenthRestDetector.Staff> staffs, byte[] raw, int width, int height) {
        if (raw == null || raw.length != (long) width * height) return null;
        var byMeasure = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.staffCount() < 3
                    || note.kind() != ScoreNoteEvent.Kind.PITCHED || ScoreNoteTiming.grace(note)
                    || note.measureIndex() < 0 || note.measureIndex() >= bars.size()) continue;
            byMeasure.computeIfAbsent(note.measureIndex(), key -> new ArrayList<>()).add(i);
        }
        RestLead recovered = null;
        for (var entry : byMeasure.entrySet()) {
            int measure = entry.getKey();
            var bar = bars.get(measure);
            float span = (bar.right() - bar.left()) * width;
            if (span <= 0) continue;
            var opening = entry.getValue();
            opening.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var anchor = notes.get(opening.get(0));
            float x = bar.left() * width + anchor.positionInMeasure() * span;
            for (var staff : staffs) {
                if (staff.count() != anchor.staffCount() || staff.index() == anchor.staffIndex()
                        || (staff.top() + staff.bottom()) * .5f < bar.top() * height
                        || (staff.top() + staff.bottom()) * .5f > bar.bottom() * height) continue;
                var lane = opening.stream().filter(i -> notes.get(i).staffIndex() == staff.index()).limit(3).toList();
                if (lane.size() != 3) continue;
                var first = notes.get(lane.get(0));
                var frame = PrintedRestFrameEvidence.restFrame(staff, x);
                float gap = frame[1];
                float offset = (first.positionInMeasure() - anchor.positionInMeasure()) * span;
                if (first.positionInMeasure() >= .35f || gap < 10 || gap > 28
                        || offset < gap * 1.2f || offset > gap * 5.5f
                        || x - bar.left() * width < gap * .65f || first.tiedFromPrevious()
                        || first.leadingRestBeats() != 0 || lane.stream().map(notes::get).anyMatch(
                                n -> n.beamCount() != 2 || n.augmentationDots() != 0
                                        || n.crossStaffBeam() || n.tupletDivisor() != 1)
                        || rests.stream().anyMatch(r -> r.measureIndex() == measure
                                && r.staffIndex() == staff.index() && r.positionInMeasure() < first.positionInMeasure()))
                    continue;
                if (opening.stream().map(notes::get).noneMatch(n ->
                        n.staffIndex() != staff.index() && n.staffIndex() != anchor.staffIndex()
                                && Math.abs(n.positionInMeasure() - anchor.positionInMeasure()) * span < gap * .35f))
                    continue;
                var glyphs = RawBeamedTwoBulbRests.find(raw, width, height,
                        Math.round(x - gap), Math.round(frame[0] - gap * 6),
                        Math.round(x + gap), Math.round(frame[0] - gap), gap);
                if (glyphs.size() != 1) continue;
                var glyph = glyphs.get(0);
                if (recovered == null) recovered = new RestLead(new ArrayList<>(notes), new ArrayList<>(rests));
                recovered.notes().set(lane.get(0), first.withLeadingRest(.25f));
                recovered.rests().add(new ScoreRestEvent(measure, anchor.positionInMeasure(),
                        (glyph.top() + glyph.bottom()) * .5f / height,
                        (glyph.bottom() - glyph.top() + 1f) / height, first.staffIndex(), first.staffCount(), .25));
            }
        }
        if (recovered != null) recovered.rests().sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return recovered;
    }

    // A dotted eighth on the lower staff places the third upper sixteenth.
    // Require both printed hooks and a tail before adding or shortening a rest.
    static RestLead recoverDoubleHookLead(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs,
            byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (!RasterEvidence.sameRaster(gray, raw) || gray == raw) return null;
        var openings = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == 2 && n.positionInMeasure() < .42f && n.measureIndex() >= 0
                    && n.measureIndex() < bars.size())
                openings.computeIfAbsent(n.measureIndex(), key -> new ArrayList<>()).add(i);
        }
        RestLead result = null;
        for (var entry : openings.entrySet()) {
            int m = entry.getKey();
            var indexes = entry.getValue();
            if (indexes.size() < 5) continue;
            indexes.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var bass = notes.get(indexes.get(0));
            if (bass.staffIndex() != 1 || bass.augmentationDots() != 1 || bass.beamCount() != 1
                    || bass.tupletDivisor() != 1 || bass.leadingRestBeats() != 0) continue;
            var upper = new ArrayList<Integer>(3);
            ScoreNoteEvent nextBass = null;
            for (int i : indexes) {
                var n = notes.get(i);
                if (n.staffIndex() == 0 && upper.size() < 3) upper.add(i);
                if (n.staffIndex() == 1 && nextBass == null
                        && n.positionInMeasure() > bass.positionInMeasure() + .015f) nextBass = n;
            }
            if (nextBass == null || upper.size() != 3 || nextBass.tupletDivisor() != 1
                    || nextBass.augmentationDots() != 0 || nextBass.crossStaffBeam()) continue;
            var first = notes.get(upper.get(0));
            var bar = bars.get(m);
            float span = (bar.right() - bar.left()) * width;
            float unit = (nextBass.positionInMeasure() - bass.positionInMeasure()) / 3;
            // A lost secondary beam on the short end of a dotted pair must
            // also have a fourth, independently aligned attack on both staves.
            int shortEnd = -1;
            if (nextBass.beamCount() == 1 && nextBass.stemDirection() == 1 && bass.stemDirection() == 1
                    && nextBass.followingRestBeats() == 0 && nextBass.leadingRestBeats() == 0) {
                int owners = 0;
                boolean upperBeat = false, lowerBeat = false;
                for (int i : indexes) {
                    var n = notes.get(i);
                    if (n == nextBass) shortEnd = i;
                    if (n.staffIndex() == 1 && Math.abs(n.positionInMeasure()
                            - nextBass.positionInMeasure()) < unit * .25f) owners++;
                    if (Math.abs(n.positionInMeasure() - nextBass.positionInMeasure() - unit)
                            > unit * .18f) continue;
                    if (n.staffIndex() == 0 && n.beamCount() == 2 && n.augmentationDots() == 0)
                        upperBeat = true;
                    if (n.staffIndex() == 1 && n.beamCount() == 1 && n.stemDirection() == -1)
                        lowerBeat = true;
                }
                if (owners != 1 || !upperBeat || !lowerBeat) continue;
            } else if (nextBass.beamCount() != 2) continue;
            boolean aligned = true;
            for (int k = 0; k < 3; k++) {
                var n = notes.get(upper.get(k));
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.beamCount() != 2
                        || n.augmentationDots() != 0 || n.tupletDivisor() != 1 || n.crossStaffBeam()
                        || n.followingRestBeats() != 0 || (n.articulations() & NoteOrnament.GRACE) != 0
                        || k != 0 && n.leadingRestBeats() != 0
                        || Math.abs(n.positionInMeasure() - bass.positionInMeasure() - (k + 1) * unit)
                                > .25f * unit) aligned = false;
            }
            if (!aligned || first.tiedFromPrevious()) continue;
            var prior = rests.stream().filter(r -> r.measureIndex() == m && r.staffIndex() == 0
                    && r.positionInMeasure() < notes.get(upper.get(2)).positionInMeasure()).toList();
            if (prior.isEmpty() ? first.leadingRestBeats() != 0
                    : prior.size() != 1 || prior.get(0).durationBeats() != .5
                            || first.leadingRestBeats() != .5f
                            || Math.abs(prior.get(0).positionInMeasure() - bass.positionInMeasure()) > .30f * unit)
                continue;
            float x = bar.left() * width + bass.positionInMeasure() * span;
            for (var staff : staffs) {
                if (staff.index() != 0 || staff.count() != 2) continue;
                float[] f = PrintedRestFrameEvidence.restFrame(staff, x);
                float gap = f[1];
                if (gap < 12 || gap > 26 || x - bar.left() * width < gap
                        || unit * span < 1.6f * gap || unit * span > 3.4f * gap
                        || Math.abs(f[0] - first.staffStep() * gap * .5f - first.pageY() * height) > gap
                        || !prior.isEmpty() && Math.abs(prior.get(0).pageY() * height
                                - (f[0] - 1.5f * gap)) > gap * .65f
                        || !doubleHookInk(labels, gray, raw, width, height, x, f[0], gap, !prior.isEmpty()))
                    continue;
                if (result == null) result = new RestLead(new ArrayList<>(notes), new ArrayList<>(rests));
                result.notes().set(upper.get(0), first.withLeadingRest(.25f));
                if (shortEnd >= 0) result.notes().set(shortEnd, nextBass.withBeamCount(2));
                if (!prior.isEmpty()) result.rests().remove(prior.get(0));
                result.rests().add(new ScoreRestEvent(m, bass.positionInMeasure(),
                        (f[0] - gap * 1.5f) / height, 2.6f * gap / height, 0, 2, .25));
                break;
            }
        }
        if (result != null) result.rests().sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return result;
    }

    // A pair of octave figures can exchange a sixteenth rest between the staves.
    // Require both hooks in both rasters and the same four-column grid on both staves.
    static RestLead recoverOctaveHookRests(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs,
            byte[] labels, byte[] gray, byte[] raw, int width, int height) {
        if (rests.size() < 2 || !RasterEvidence.sameRaster(gray, raw) || gray == raw) return null;
        var heads = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == 2 && n.positionInMeasure() < .75f)
                heads.computeIfAbsent(n.measureIndex(), key -> new ArrayList<>()).add(i);
        }
        RestLead result = null;
        for (int ri = 0; ri < rests.size(); ri++) {
            var treble = rests.get(ri);
            int m = treble.measureIndex();
            if (m < 0 || m >= bars.size() || treble.staffCount() != 2 || treble.staffIndex() != 0
                    || treble.positionInMeasure() > .12f
                    || treble.durationBeats() != .25 && treble.durationBeats() != .5) continue;
            var ids = heads.get(m);
            if (ids == null || ids.size() < 10) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            float origin = treble.positionInMeasure();
            float unit = (notes.get(ids.get(9)).positionInMeasure() - origin) / 3;
            float span = width * (bars.get(m).right() - bars.get(m).left());
            if (unit <= 0 || unit * span < 10) continue;
            int bi = -1;
            for (int k = 0; k < rests.size(); k++) {
                var r = rests.get(k);
                if (k == ri || r.measureIndex() != m || r.positionInMeasure() >= origin + unit * 3.4f) continue;
                if (bi != -1 || r.staffCount() != 2 || r.staffIndex() != 1
                        || Math.abs(r.positionInMeasure() - origin - 2 * unit) > .20f * unit
                        || r.durationBeats() != .25 && r.durationBeats() != .5 && r.durationBeats() != 1) {
                    bi = -1;
                    break;
                }
                bi = k;
            }
            if (bi < 0) continue;
            var bass = rests.get(bi);
            var columns = new int[5][2];
            var counts = new int[5];
            boolean valid = true;
            for (int i : ids) {
                var n = notes.get(i);
                float slot = (n.positionInMeasure() - origin) / unit;
                if (slot > 3.4f) break;
                int beat = Math.round(slot);
                boolean low = n.staffIndex() == 1;
                int col = low ? (beat == 0 ? 0 : beat == 3 ? 4 : -1) : beat;
                if (col < 0 || col >= 5 || counts[col] == 2 || !low && beat < 1
                        || Math.abs(slot - beat) > .2f || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.crossStaffBeam() || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                        || n.stemDirection() != (low ? 1 : -1) || n.tiedFromPrevious()
                        || (n.articulations() & NoteOrnament.GRACE) != 0
                        || n.leadingRestBeats() != (col == 1 ? treble.durationBeats() : 0)
                        || col == 0 && n.followingRestBeats() != bass.durationBeats()
                        || col > 0 && col < 4 && n.followingRestBeats() != 0
                        || n.beamCount() != (col == 0 ? 1 : 2) && !((col == 2 || col == 4) && n.beamCount() == 1)) {
                    valid = false;
                    break;
                }
                columns[col][counts[col]++] = i;
            }
            if (!valid) continue;
            for (int col = 0; col < 5; col++) {
                if (counts[col] != 2) { valid = false; break; }
                var a = notes.get(columns[col][0]);
                var b = notes.get(columns[col][1]);
                if (Math.abs(a.staffStep() - b.staffStep()) != 7
                        || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .10f * unit
                        || a.beamCount() != b.beamCount()) valid = false;
            }
            if (!valid || !octaveRestInk(treble, bars.get(m), staffs, labels, gray, raw, width, height, unit)
                    || !octaveRestInk(bass, bars.get(m), staffs, labels, gray, raw, width, height, unit)) continue;
            if (result == null) result = new RestLead(new ArrayList<>(notes), new ArrayList<>(rests));
            for (int i : new int[]{ri, bi}) {
                var r = rests.get(i);
                result.rests().set(i, new ScoreRestEvent(m, r.positionInMeasure(), r.pageY(),
                        r.pageHeight(), r.staffIndex(), 2, .25));
            }
            for (int i : columns[0]) result.notes().set(i, notes.get(i).withFollowingRest(.25f));
            for (int i : columns[1]) result.notes().set(i, notes.get(i).withLeadingRest(.25f));
            for (int col : new int[]{2, 4})
                for (int i : columns[col]) result.notes().set(i, notes.get(i).withBeamCount(2));
            closeDottedOctaveBeforeTie(result.notes(), ids, origin + 4 * unit, unit);
            restoreExchangedEighth(result, ids, columns[4], bars.get(m), staffs,
                    labels, gray, raw, width, height, origin + 4 * unit, unit);
        }
        if (result != null && result.rests().size() != rests.size())
            result.rests().sort(Comparator.comparingInt(ScoreRestEvent::measureIndex)
                    .thenComparingDouble(ScoreRestEvent::positionInMeasure));
        return result;
    }

    // Check for a separate eighth rest after the exchanged sixteenths.
    // An omitted hook here would lengthen the preceding bass octave.
    private static void restoreExchangedEighth(RestLead result, List<Integer> ids, int[] preceding,
            MeasureRegion bar, List<SixteenthRestDetector.Staff> staffs, byte[] labels,
            byte[] gray, byte[] raw, int width, int height, float start, float unit) {
        var notes = result.notes();
        for (int id : preceding) if (notes.get(id).followingRestBeats() != 0) return;
        int measure = notes.get(preceding[0]).measureIndex();
        for (var r : result.rests())
            if (r.measureIndex() == measure && r.staffIndex() == 1
                    && Math.abs(r.positionInMeasure() - start) < unit) return;
        int upper = 0, bass = 0, tied = 0;
        float position = 0;
        for (int id : ids) {
            var n = notes.get(id);
            float slot = (n.positionInMeasure() - start) / unit;
            if (slot < -.4f || slot > 3.2f) continue;
            if (n.staffIndex() == 0) {
                if (Math.abs(slot) < .2f && n.beamCount() == 1 && n.augmentationDots() == 1) {
                    position += n.positionInMeasure();
                    upper++;
                }
            } else if (Math.abs(slot - 1.3f) < .22f && n.beamCount() == 1
                    && n.augmentationDots() == 0 && n.leadingRestBeats() == 0
                    && n.followingRestBeats() == 0 && !n.tiedFromPrevious()) bass++;
            else if (Math.abs(slot - 2.85f) < .27f && n.tiedFromPrevious()
                    && n.unbeamedDurationBeats() == 1) tied++;
            else return;
        }
        if (upper != 2 || bass != 2 || tied != 2) return;
        position /= upper;
        float x = (bar.left() + position * (bar.right() - bar.left())) * width;
        for (var staff : staffs) {
            if (staff.index() != 1 || staff.count() != 2 || staff.top() < bar.top() * height
                    || staff.top() > bar.bottom() * height) continue;
            var local = PrintedDirectionStaff.printedRules(gray, width, height, x, staff.bottom(), staff.gap());
            if (local == null || Math.abs(local[0] - staff.bottom()) > staff.gap() * .5f) continue;
            float gap = local[1];
            for (int dx = -2; dx <= 2; dx++) {
                int cx = Math.round(x) + dx, cy = Math.round(local[0] - gap * 2.5f);
                if (!singleHookInk(labels, gray, raw, width, height, cx, cy, gap)) continue;
                for (int id : preceding) notes.set(id, notes.get(id).withFollowingRest(.5f));
                result.rests().add(new ScoreRestEvent(measure, position,
                        (local[0] - gap * 2) / height, 1.75f * gap / height, 1, 2, .5));
                return;
            }
        }
    }

    static boolean singleHookInk(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            int x, int y, float gap) {
        if (gap < 12 || gap > 26 || x < gap || x + gap >= width || y < gap || y + 2 * gap >= height)
            return false;
        int hits = 0, mask = 0;
        for (int dy = -2; dy <= 2; dy++) {
            int center = (y + dy) * width + x;
            int bulb = center - Math.round(.4f * gap);
            for (int offset = -2; offset <= 2; offset++) {
                int at = bulb + offset;
                if ((gray[at] & 255) < 115 && (raw[at] & 255) < 115) hits++;
                if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST) mask++;
            }
        }
        if (hits < 18 || mask < 3) return false;
        // The upper tip lies right of the bulb. The narrow tail slopes back
        // to the left in the space below, with clear paper on both sides.
        for (float row : new float[]{.05f, .75f, 1f, 1.18f}) {
            int at = (y + Math.round(row * gap)) * width + x + Math.round((.31f - row * .44f) * gap);
            boolean dark = false;
            for (int dx = -1; dx <= 1; dx++)
                if ((gray[at + dx] & 255) < 140 && (raw[at + dx] & 255) < 140) dark = true;
            if (!dark) return false;
            if (row < .5f) continue;
            int flank = Math.round(.42f * gap);
            if (Math.min(gray[at - flank] & 255, gray[at + flank] & 255) < 170
                    || Math.min(raw[at - flank] & 255, raw[at + flank] & 255) < 150) return false;
        }
        return true;
    }

    // The tied lower attack fixes the end of the beat independently of the
    // upper beam. A dotted eighth leaves one sixteenth before that attack.
    static void closeDottedOctaveBeforeTie(List<ScoreNoteEvent> notes, List<Integer> ids,
            float start, float unit) {
        int[] counts = new int[4];
        int[][] pairs = new int[4][2];
        for (int id : ids) {
            var n = notes.get(id);
            float slot = (n.positionInMeasure() - start) / unit;
            if (slot < -.35f || slot > 3.25f) continue;
            if (n.staffIndex() == 1 && slot < 2.4f) continue;
            int col = n.staffIndex() == 1 ? 3 : slot < .4f ? 0 : slot < 2.4f ? 1 : 2;
            if (counts[col] == 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.augmentationDots() != (col == 0 ? 1 : 0) || n.tiedFromPrevious() != (col == 3)
                    || n.beamCount() != (col == 3 ? 0 : col == 2 ? 2 : 1)
                    || col == 3 && n.unbeamedDurationBeats() != 1
                    || col != 3 && (n.stemDirection() != -1 || n.articulations() != 0)
                    || col == 1 && Math.abs(slot - 1.85f) > .25f
                    || col >= 2 && Math.abs(slot - 2.85f) > .30f) return;
            pairs[col][counts[col]++] = id;
        }
        for (int col = 0; col < 4; col++) {
            if (counts[col] != 2) return;
            var a = notes.get(pairs[col][0]);
            var b = notes.get(pairs[col][1]);
            if (Math.abs(a.staffStep() - b.staffStep()) != 7
                    || Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .1f * unit) return;
        }
        float end = notes.get(pairs[2][0]).positionInMeasure();
        if (Math.abs(end - notes.get(pairs[3][0]).positionInMeasure()) > .1f * unit
                || Math.abs(end - notes.get(pairs[1][0]).positionInMeasure() - unit) > .15f * unit) return;
        for (int id : pairs[1]) notes.set(id, notes.get(id).withBeamCount(2));
    }

    private static boolean octaveRestInk(ScoreRestEvent r, MeasureRegion bar,
            List<SixteenthRestDetector.Staff> staffs, byte[] labels, byte[] gray, byte[] raw,
            int width, int height, float unit) {
        float span = width * (bar.right() - bar.left());
        float x = bar.left() * width + span * r.positionInMeasure();
        for (var staff : staffs) {
            if (staff.index() != r.staffIndex() || staff.count() != 2) continue;
            float[] f = PrintedRestFrameEvidence.restFrame(staff, x);
            float gap = f[1];
            if (gap < 12 || gap > 26 || unit * span < 1.6f * gap || unit * span > 3.4f * gap
                    || Math.abs(r.pageY() * height - (f[0] - 1.5f * gap)) > gap * .8f) continue;
            if (doubleHookInk(labels, gray, raw, width, height, x, f[0], gap, true)) return true;
            // The system-wide fit can miss the rest at a bent outer edge.
            // Retry only when both planes locate the same five printed rules.
            var a = PrintedDirectionStaff.printedRules(gray, width, height, x, f[0], gap);
            if (a == null || Math.abs(a[0] - f[0]) > gap * .45f || Math.abs(a[1] - gap) > gap * .10f)
                continue;
            var b = PrintedDirectionStaff.printedRules(raw, width, height, x, f[0], gap);
            if (b != null && Math.abs(a[0] - b[0]) < gap * .12f && Math.abs(a[1] - b[1]) < gap * .06f
                    && doubleHookInk(labels, gray, raw, width, height, x, a[0], a[1], true)) return true;
        }
        return false;
    }

    /** A broken secondary hook can leave a dotted octave followed by an eighth.
     * Two independent upper eighths and the following aligned attacks bound one beat. */
    static List<ScoreNoteEvent> closeDottedBassOctaves(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        var bars = new HashMap<Integer, List<Integer>>();
        for (var n : notes)
            if (n.staffCount() == 2 && n.staffIndex() == 1 && n.beamCount() == 1
                    && n.augmentationDots() == 1 && n.stemDirection() == 1 && n.positionInMeasure() < .13f)
                bars.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>());
        if (bars.isEmpty()) return notes;
        for (var rest : rests)
            if (rest.positionInMeasure() < .40f) bars.remove(rest.measureIndex());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            var row = bars.get(n.measureIndex());
            if (row == null || n.positionInMeasure() > .48f || ScoreNoteTiming.grace(n)) continue;
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.crossStaffBeam()
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.staffIndex() == 1 && NoteOrnament.tremoloBeams(n.articulations()) != 0) bars.remove(n.measureIndex());
            else row.add(i);
        }
        List<ScoreNoteEvent> updated = null;
        for (var row : bars.values()) {
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var lower = new ArrayList<Integer>();
            var upper = new ArrayList<Integer>();
            for (int i : row) (notes.get(i).staffIndex() == 1 ? lower : upper).add(i);
            if (lower.size() < 6 || upper.size() < 4) continue;
            var a = notes.get(lower.get(0));
            var b = notes.get(lower.get(1));
            var tail = notes.get(lower.get(2));
            var chord = notes.get(lower.get(3));
            var mate = notes.get(lower.get(4));
            var next = notes.get(lower.get(5));
            if (Math.abs(a.staffStep() - b.staffStep()) != 7 || b.positionInMeasure() - a.positionInMeasure() > .014f
                    || a.augmentationDots() != 1 || b.augmentationDots() != 1
                    || a.beamCount() != 1 || b.beamCount() != 1 || tail.beamCount() != 1
                    || a.stemDirection() != 1 || b.stemDirection() != 1 || tail.stemDirection() != 1
                    || tail.augmentationDots() != 0 || tail.tiedFromPrevious() || tail.boundaryTies() != 0
                    || tail.positionInMeasure() - b.positionInMeasure() < .1f
                    || chord.positionInMeasure() - tail.positionInMeasure() < .035f
                    || chord.positionInMeasure() - tail.positionInMeasure() > .10f
                    || mate.positionInMeasure() - chord.positionInMeasure() > .014f
                    || chord.stemDirection() != -1 || mate.stemDirection() != -1
                    || next.positionInMeasure() - mate.positionInMeasure() < .06f
                    || next.stemDirection() != -1 || chord.beamCount() != 1 || mate.beamCount() != 1
                    || chord.augmentationDots() != 0 || mate.augmentationDots() != 0) continue;
            float[] anchors = {a.positionInMeasure(), Float.NaN, chord.positionInMeasure(), next.positionInMeasure()};
            int col = -1;
            boolean valid = true;
            for (int i : upper) {
                var n = notes.get(i);
                float x = n.positionInMeasure();
                if (x > anchors[3] + .018f) break;
                if (col < 0 || x > anchors[col] + .018f) col++;
                if (col == 1 && Float.isNaN(anchors[1])) anchors[1] = x;
                if (col >= 4 || Math.abs(x - anchors[col]) > .018f
                        || col < 3 && (n.beamCount() != 1 || n.augmentationDots() != 0
                                || NoteOrnament.tremoloBeams(n.articulations()) != 0)) {
                    valid = false;
                    break;
                }
            }
            if (!valid || col != 3 || tail.positionInMeasure() - anchors[1] < .025f
                    || anchors[1] - anchors[0] < .06f) continue;
            if (updated == null) updated = new ArrayList<>(notes);
            updated.set(lower.get(2), tail.withBeamCount(2));
        }
        return updated == null ? notes : updated;
    }

    // Shadow can merge the two beams leaving a lone sixteenth. A double rail must
    // end at the second octave shaft, with only the primary continuing to the third.
    static List<ScoreNoteEvent> closeOctaveBeams(List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            byte[] gray, byte[] raw, int width, int height) {
        if (!RasterEvidence.sameRaster(gray, raw) || gray == raw) return notes;
        var rows = new HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() == 2 && n.staffIndex() == 1 && n.measureIndex() >= 0
                    && n.measureIndex() < bars.size())
                rows.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        List<ScoreNoteEvent> changed = null;
        for (var entry : rows.entrySet()) {
            var row = entry.getValue();
            if (row.size() < 6) continue;
            row.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var bar = bars.get(entry.getKey());
            for (int at = 0; at + 5 < row.size(); at++) {
                if (notes.get(row.get(at)).beamCount() != 2 || notes.get(row.get(at + 2)).beamCount() != 1)
                    continue;
                var top = new ScoreNoteEvent[3];
                float gap = 0;
                boolean valid = true;
                for (int k = 0; k < 6; k++) {
                    var n = notes.get(row.get(at + k));
                    if (n.stemDirection() != 1 || n.beamCount() != (k < 2 ? 2 : 1)
                            || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                            || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || n.crossStaffBeam()
                            || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.tiedFromPrevious()
                            || n.boundaryTies() != 0 || n.articulations() != 0) { valid = false; break; }
                    if ((k & 1) == 0) continue;
                    var p = notes.get(row.get(at + k - 1));
                    float size = Math.abs(n.pageY() - p.pageY()) * height / 3.5f;
                    if (Math.abs(n.staffStep() - p.staffStep()) != 7 || size < 12 || size > 26
                            || k > 1 && Math.abs(size - gap) > .15f * gap
                            || n.positionInMeasure() - p.positionInMeasure() > .012f) { valid = false; break; }
                    gap = size;
                    top[k / 2] = n.pageY() < p.pageY() ? n : p;
                }
                if (!valid) continue;
                float span = width * (bar.right() - bar.left());
                float x = bar.left() * width + top[0].positionInMeasure() * span + .55f * gap;
                float step = (top[1].positionInMeasure() - top[0].positionInMeasure()) * span;
                if (step < gap * 1.5f || step > gap * 3.5f
                        || Math.abs((top[2].positionInMeasure() - top[1].positionInMeasure()) * span - step) > .19f * step
                        || !pairedOctaveSecondary(gray, raw, width, height, x, top[0].pageY() * height, gap, step))
                    continue;
                if (changed == null) changed = new ArrayList<>(notes);
                for (int k = 2; k <= 3; k++) changed.set(row.get(at + k), notes.get(row.get(at + k)).withBeamCount(2));
                at += 5;
            }
        }
        return changed == null ? notes : changed;
    }

    static boolean pairedOctaveSecondary(byte[] gray, byte[] raw, int width, int height,
            float x, float y, float gap, float step) {
        int distance = Math.round(.37f * gap), radius = Math.round(.12f * gap);
        if (gap < 12 || gap > 26 || step < 1.5f * gap || step > 3.5f * gap || x < 0
                || x + 2 * step >= width || y < 6 * gap || y + 1 >= height) return false;
        for (float slope : new float[]{0, -.10f, .10f, -.20f, .20f}) {
            for (int offset = Math.round(2.2f * gap); offset <= 3.6f * gap; offset++) {
                int primary = 0, paired = 0, clear = 0;
                for (int sample = 0; sample < 16; sample++) {
                    float dx = step * ((sample % 8 + 1) / 9f + sample / 8);
                    int p = Math.round(y - offset + slope * dx) * width + Math.round(x + dx);
                    boolean a = true, b = true;
                    for (int dy = -radius; dy <= radius; dy += radius) {
                        int first = p + (dy - distance) * width;
                        int second = p + (dy + distance) * width;
                        a &= (gray[first] & 255) < 135 && (raw[first] & 255) < 122;
                        b &= (gray[second] & 255) < 135 && (raw[second] & 255) < 122;
                    }
                    if (a) primary++;
                    if (sample < 8 && a && b && (gray[p] & 255) > 138 && (raw[p] & 255) > 94) paired++;
                    if (sample >= 8 && (gray[p + distance * width] & 255) > 184
                            && (raw[p + distance * width] & 255) > 125) clear++;
                }
                if (primary >= 14 && paired >= 6 && clear >= 6) return true;
            }
        }
        return false;
    }

    // A stray beam can halve an attack in either hand. Require matching beat
    // boundaries, and an independent repeated figure for the held upper note.
    static List<ScoreNoteEvent> closeIsolatedBassSubdivision(
            List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        var bars = new HashMap<Integer, List<Integer>>();
        for (var n : notes)
            if (n.staffCount() == 2 && n.staffIndex() == 1 && n.stemDirection() == 1
                    && (n.beamCount() == 3 || n.beamCount() == 2) && n.augmentationDots() == 0)
                bars.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>());
        if (bars.isEmpty()) return notes;
        for (var r : rests) bars.remove(r.measureIndex());
        for (int i = 0; i < notes.size(); i++) {
            var row = bars.get(notes.get(i).measureIndex());
            if (row != null) row.add(i);
        }
        List<ScoreNoteEvent> result = null;
        for (var row : bars.values()) {
            if (row.size() < 10 || row.size() > 96) continue;
            var bass = row.stream().filter(i -> notes.get(i).staffIndex() == 1)
                    .sorted(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure())).toList();
            for (int at = 0; at + 5 < bass.size(); at++) {
                var start = notes.get(bass.get(at));
                var next = notes.get(bass.get(at + 4));
                if (start.stemDirection() != 1 || next.stemDirection() != -1 || next.beamCount() != 1) continue;
                float x = start.positionInMeasure(), unit = (next.positionInMeasure() - x) * .25f;
                if (unit < .032f || unit > .14f) continue;
                int suspect = -1, anchors = 0, chords = 0, singles = 0;
                int held = -1;
                boolean valid = true;
                for (int id : row) {
                    var n = notes.get(id);
                    float slot = (n.positionInMeasure() - x) / unit;
                    if (slot < -.35f || slot > 4.35f) continue;
                    int k = Math.round(slot);
                    if (Math.abs(slot - k) > .22f || n.staffCount() != 2 || n.tupletDivisor() != 1
                            || n.crossStaffBeam() || n.kind() != ScoreNoteEvent.Kind.PITCHED
                            || n.augmentationDots() != 0 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                            || n.tiedFromPrevious() || n.boundaryTies() != 0 || ScoreNoteTiming.grace(n)
                            || NoteOrnament.tremoloBeams(n.articulations()) != 0) { valid = false; break; }
                    if (n.staffIndex() == 0) {
                        if (k == 2 && n.beamCount() == 2 && n.stemDirection() == -1 && held < 0) held = id;
                        else if (n.stemDirection() != -1 || k == 3 || n.beamCount() != (k == 2 ? 1 : 2)) {
                            valid = false;
                            break;
                        }
                        anchors |= 1 << k;
                    } else if (k == 4) {
                        if (n.stemDirection() != -1 || n.beamCount() != 1) { valid = false; break; }
                        chords++;
                    } else {
                        if (n.stemDirection() != 1 || (singles & (1 << k)) != 0) { valid = false; break; }
                        singles |= 1 << k;
                        if (n.beamCount() == 3 && suspect < 0) suspect = id;
                        else if (n.beamCount() != 2) { valid = false; break; }
                    }
                }
                if (!valid || anchors != 0b10111 || singles != 0b1111 || chords < 2) continue;
                if (held >= 0) {
                    if (suspect >= 0 || !repeatedUpperBeat(row, notes, x, unit)) continue;
                    if (result == null) result = new ArrayList<>(notes);
                    result.set(held, notes.get(held).withBeamCount(1));
                    continue;
                }
                if (suspect < 0) continue;
                if (result == null) result = new ArrayList<>(notes);
                result.set(suspect, notes.get(suspect).withBeamCount(2));
            }
        }
        return result == null ? notes : result;
    }

    private static boolean repeatedUpperBeat(List<Integer> row, List<ScoreNoteEvent> notes,
            float x, float unit) {
        int mask = 0;
        int[] steps = new int[7];
        for (int id : row) {
            var n = notes.get(id);
            if (n.staffIndex() != 0) continue;
            float slot = (n.positionInMeasure() - x) / unit;
            if (slot < -.3f || slot > 7.3f) continue;
            int k = Math.round(slot);
            if (k == 3 || k > 6 || (mask & (1 << k)) != 0 || Math.abs(slot - k) > .20f
                    || n.beamCount() != (k == 6 ? 1 : 2) || n.stemDirection() != -1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tupletDivisor() != 1
                    || n.crossStaffBeam() || n.augmentationDots() != 0 || ScoreNoteTiming.grace(n)
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) return false;
            mask |= 1 << k;
            steps[k] = n.staffStep();
        }
        return mask == 0b1110111 && steps[0] == steps[4] && steps[1] == steps[5] && steps[2] == steps[6];
    }

    private static boolean doubleHookInk(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            float x, float bottom, float gap, boolean recognized) {
        int left = Math.round(x - .72f * gap), right = Math.round(x + .88f * gap);
        if (left < 0 || right >= width || bottom < 3 * gap || bottom >= height) return false;
        float previous = 0;
        for (int band = 0; band < 3; band++) {
            int middle = Math.round(bottom - (2.5f - band) * gap);
            int radius = Math.round(.21f * gap);
            int widest = 0, semantic = 0;
            float center = 0;
            for (int y = middle - radius; y <= middle + radius; y++) {
                int run = 0;
                for (int col = left; col <= right; col++) {
                    int at = y * width + col;
                    if ((gray[at] & 255) >= 166 || (raw[at] & 255) >= 176) { run = 0; continue; }
                    if (labels[at] == OmrMeasurePostProcessor.STEM_OR_REST) semantic++;
                    if (++run > widest) { widest = run; center = col - (run - 1) * .5f; }
                }
            }
            if (band < 2 && ((!recognized && semantic < 3) || widest < .38f * gap || widest > 1.4f * gap)
                    || band == 1 && center > previous + .08f * gap
                    || band == 2 && (widest < .12f * gap || widest > .60f * gap)) return false;
            previous = center;
        }
        return true;
    }
}
