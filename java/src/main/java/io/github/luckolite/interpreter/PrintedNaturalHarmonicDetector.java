// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Conservative note-owned ring annotation stage for use after final note decoding. */
public final class PrintedNaturalHarmonicDetector {
    private PrintedNaturalHarmonicDetector() {}

    /**
     * Materializes only when a real opening meter is supplied. Ring geometry selects no beat;
     * written timing is resolved from the exact score note inside ScoreNoteTiming's session.
     */
    public static ScorePageInterpretation apply(
            ScorePageInterpretation score,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<PlayingTechniqueDetector.Staff> staffs,
            List<PlayingTechniqueDetector.Word> recognizedText,
            int physicalPage,
            float openingBeats) {
        long pixels = (long) width * height;
        if (score == null
                || labels == null
                || gray == null
                || width <= 0
                || height <= 0
                || pixels != gray.length
                || pixels != labels.length
                || staffs == null
                || recognizedText == null
                || physicalPage < 0
                || Float.isInfinite(openingBeats)
                || openingBeats == 0
                || openingBeats < 0
                || score.measures().isEmpty()
                || score.notes().isEmpty()) return score;
        var meter =
                Float.isNaN(openingBeats)
                        ? null
                        : new ScoreMeterMap(openingBeats, score.meterChanges());
        if (score.notes().size() > 4096 || recognizedText.size() > 10_000) return score;
        List<NaturalHarmonicRingProof.NoteIdentity> identities = new ArrayList<>();
        for (ScoreNoteEvent note : score.notes()) {
            if (note.measureIndex() >= score.measures().size()) continue;
            String target = ScoreNaturalHarmonicNotation.target(note);
            if (target == null) continue;
            var region = score.measures().get(note.measureIndex());
            var staff =
                    NaturalHarmonicStaffBinding.uniqueForMeasure(
                            staffs, note.staffIndex(), note.staffCount(), region, height);
            if (staff == null) continue;
            NaturalHarmonicRingProof.ReconstructedCenter point;
            try {
                point =
                        NaturalHarmonicRingProof.reconstruct(
                                note.positionInMeasure(),
                                note.pageY(),
                                new NaturalHarmonicRingProof.MeasureBounds(
                                        region.left(), region.right()),
                                width,
                                height);
            } catch (IllegalArgumentException invalidGeometry) {
                // An off-page note has no reliable position for ring ownership.
                continue;
            }
            identities.add(
                    new NaturalHarmonicRingProof.NoteIdentity(
                            target,
                            note.measureIndex(),
                            note.staffIndex(),
                            note.staffCount(),
                            note.staffStep(),
                            point.x(),
                            point.y(),
                            staff.gap(),
                            staff.top(),
                            point.xError(),
                            point.yError()));
        }
        if (identities.isEmpty()) return score;
        var searches = new ArrayList<NaturalHarmonicRingProof.Search>();
        for (var note : identities) {
            int radiusX = Math.max(8, (int) Math.ceil(note.staffGap() * 1.3f));
            int radiusY = Math.max(8, (int) Math.ceil(note.staffGap() * 4.5f));
            int l = Math.max(0, (int) Math.floor(note.centerX() - radiusX));
            int r = Math.min(width - 1, (int) Math.ceil(note.centerX() + radiusX));
            int t = Math.max(0, (int) Math.floor(note.centerY() - radiusY));
            int b = Math.min(height - 1, (int) Math.ceil(note.centerY() + radiusY));
            var roi = new NaturalHarmonicRingProof.Box(l, t, r, b);
            int minD = Math.max(5, (int) Math.floor(note.staffGap() * .4f));
            int maxD = Math.max(minD, (int) Math.ceil(note.staffGap() * 1.35f));
            searches.add(new NaturalHarmonicRingProof.Search(roi, minD, maxD));
        }
        NaturalHarmonicRingProof.WorkPlan workPlan;
        NaturalHarmonicRingProof.Budget budget;
        try {
            workPlan = NaturalHarmonicRingProof.pageWorkPlan(width, height, searches, identities);
            budget = new NaturalHarmonicRingProof.Budget(workPlan.workLimit(), 64 * 1024 * 1024);
            budget.consume(identities.size(), Math.multiplyExact(identities.size(), 64));
        } catch (IllegalArgumentException | ArithmeticException boundedRefusal) {
            return score;
        }
        List<NaturalHarmonicRingProof.Box> textBoxes = new ArrayList<>();
        for (var word : recognizedText) {
            try {
                budget.consume(1, 48);
            } catch (IllegalArgumentException exhausted) {
                return score;
            }
            int l = clamp((int) Math.floor(word.left() * width), 0, width - 1);
            int r = clamp((int) Math.ceil(word.right() * width), 0, width - 1);
            int t = clamp((int) Math.floor(word.top() * height), 0, height - 1);
            int b = clamp((int) Math.ceil(word.bottom() * height), 0, height - 1);
            if (r >= l && b >= t) textBoxes.add(new NaturalHarmonicRingProof.Box(l, t, r, b));
        }
        List<NaturalHarmonicRingProof.Ring> found;
        try {
            found =
                    NaturalHarmonicRingProof.ringsInUnion(
                            gray, width, height, searches, 180, 3, 64, budget);
            if (found.isEmpty()) return score;
            List<ScoreExpressiveEvent> events = new ArrayList<>(score.expressiveEvents());
            Set<String> ids = new HashSet<>();
            for (var existing : events) ids.add(existing.eventId());
            Map<String, List<NaturalHarmonicRingProof.OwnedRing>> ringsByNote = new HashMap<>();
            try (var timing = ScoreNoteTiming.beginTimingSession(score)) {
                for (var ring : found) {
                    var owned =
                            NaturalHarmonicRingProof.uniqueOwner(
                                    ring,
                                    identities,
                                    gray,
                                    labels,
                                    width,
                                    height,
                                    OmrMeasurePostProcessor.NOTEHEAD,
                                    textBoxes,
                                    budget);
                    if (owned == null) continue;
                    ringsByNote
                            .computeIfAbsent(owned.note().target(), ignored -> new ArrayList<>())
                            .add(owned);
                }
                for (var entry : ringsByNote.entrySet()) {
                    // Multiple complete rings competing for one exact note are ambiguous.
                    if (entry.getValue().size() != 1) continue;
                    var owned = entry.getValue().get(0);
                    var note =
                            score.notes().stream()
                                    .filter(
                                            n ->
                                                    entry.getKey()
                                                            .equals(
                                                                    ScoreNaturalHarmonicNotation
                                                                            .target(n)))
                                    .findFirst()
                                    .orElse(null);
                    if (note == null || note.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
                    String id = "printed-natural-harmonic:" + owned.note().target();
                    if (!ids.add(id)) continue;
                    float visualX = Math.max(0, Math.min(1, owned.ring().centerX() / width));
                    ScoreAnchor anchor = null;
                    if (meter != null) {
                        float beats = meter.beatsInMeasure(note.measureIndex());
                        double onset = ScoreNoteTiming.beatInMeasure(note, score.notes(), beats);
                        if (!Double.isFinite(onset) || onset < 0 || onset >= beats) continue;
                        anchor =
                                ScoreAnchor.fromComputedTiming(
                                        note.measureIndex(), onset, meter, score.measures().size());
                    }
                    events.add(harmonic(note, owned.note().target(), visualX, physicalPage, anchor));
                }
            }
            return events.size() == score.expressiveEvents().size()
                    ? score
                    : score.withExpressiveEvents(events);
        } catch (IllegalArgumentException boundedRefusal) {
            // An exhausted or invalid local proof cannot emit a partial semantic interpretation.
            return score;
        }
    }

    private record OctaveRing(ScoreNoteEvent note, NaturalHarmonicRingProof.Ring ring, float rise, boolean readAsZero) {}

    // Pale circles may close only at a lighter cutoff. Limit the second pass to
    // contiguous beamed octave passages, independently of the page union budget.
    static ScorePageInterpretation octaveRings(ScorePageInterpretation score, byte[] labels,
            byte[] gray, byte[] source, int width, int height, List<PlayingTechniqueDetector.Staff> staffs,
            List<PlayingTechniqueDetector.Word> words, int page) {
        if (page < 0 || gray == null || labels == null || source == null || gray == source
                || gray.length != (long) width * height || source.length != gray.length
                || labels.length != gray.length || score.notes().size() > 4096 || words.size() > 10000) return score;
        int count = 0;
        for (var n : score.notes()) if (eligible(n)) count++;
        if (count < 3 || count > 96) return score;
        var events = new ArrayList<>(score.expressiveEvents());
        var ids = new HashSet<String>();
        for (var event : events) ids.add(event.eventId());
        var budget = new NaturalHarmonicRingProof.Budget(12_000_000, 24 * 1024 * 1024);
        var run = new ArrayList<OctaveRing>();
        try {
            for (var n : score.notes()) {
                var candidate = eligible(n) ? octaveRing(score, n, labels, gray, source, width, height,
                        staffs, words, budget) : null;
                if (!run.isEmpty() && (candidate == null || n.measureIndex() != run.get(0).note.measureIndex()
                        || Math.abs(candidate.rise - run.get(0).rise) > .23f
                        || candidate.ring.centerX() <= run.get(run.size() - 1).ring.centerX())) {
                    retainRun(run, events, ids, width, page);
                    run.clear();
                }
                if (candidate != null) run.add(candidate);
            }
            retainRun(run, events, ids, width, page);
        } catch (IllegalArgumentException boundedRefusal) {
            return score;
        }
        return events.size() == score.expressiveEvents().size() ? score : score.withExpressiveEvents(events);
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.staffCount() == 1 && n.octaveShift() > 0
                && n.staffStep() >= 10 && n.stemDirection() == -1 && n.beamCount() > 0
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.harmonicSemitones() == 0
                && n.openStringTouch() == null && !n.tiedFromPrevious()
                && (n.articulations() & NoteOrnament.GRACE) == 0;
    }

    private static void retainRun(List<OctaveRing> run, List<ScoreExpressiveEvent> events,
            Set<String> ids, int width, int page) {
        if (run.size() < 3) return;
        int high = Integer.MIN_VALUE, low = Integer.MAX_VALUE, aliases = 0;
        for (var hit : run) {
            if (hit.readAsZero && ++aliases > 1) return;
            high = Math.max(high, hit.note.staffStep());
            low = Math.min(low, hit.note.staffStep());
        }
        // Require the circles to follow a changing contour, not a row of text.
        if (high - low < 2) return;
        for (var hit : run) {
            String target = ScoreNaturalHarmonicNotation.target(hit.note);
            if (target == null || !ids.add("printed-natural-harmonic:" + target)) continue;
            events.add(harmonic(hit.note, target, hit.ring.centerX() / width, page, null));
        }
    }

    private static OctaveRing octaveRing(ScorePageInterpretation score, ScoreNoteEvent n, byte[] labels,
            byte[] gray, byte[] source, int width, int height, List<PlayingTechniqueDetector.Staff> staffs,
            List<PlayingTechniqueDetector.Word> words, NaturalHarmonicRingProof.Budget budget) {
        if (n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()) return null;
        var bar = score.measures().get(n.measureIndex());
        var staff = NaturalHarmonicStaffBinding.uniqueForMeasure(staffs, n.staffIndex(), n.staffCount(), bar, height);
        if (staff == null) return null;
        float g = staff.gap(), span = width * (bar.right() - bar.left());
        float x = width * bar.left() + span * n.positionInMeasure(), y = height * n.pageY();
        if (!(g >= 9 && g <= 32 && x > 1.5f * g && x < width - 1.5f * g
                && y > 4.5f * g && y < height - 2.1f * g)) return null;
        for (var other : score.notes())
            if (other != n && n.measureIndex() == other.measureIndex()
                    && Math.abs(other.positionInMeasure() - n.positionInMeasure()) * span <= .8f * g) return null;
        int cx = Math.round(x), cy = Math.round(y);
        int radius = Math.round(.28f * g);
        for (int r = cy - radius; r <= cy + radius; r++)
            for (int c = cx - radius; c <= cx + radius; c++) {
                int p = r * width + c;
                if (labels[p] != OmrMeasurePostProcessor.NOTEHEAD || (gray[p] & 255) >= 180
                        || (source[p] & 255) >= 180) return null;
            }
        boolean shaft = false;
        int length = Math.round(g * 1.5f);
        for (int c = cx - Math.round(.75f * g); c <= cx - Math.round(.35f * g); c++) {
            int dark = 0;
            int start = (cy + Math.round(.45f * g)) * width + c;
            for (int j = 0; j < length; j++) {
                int p = start + j * width;
                if ((gray[p] & 255) < 180 && (source[p] & 255) < 180) dark++;
            }
            if (dark >= length * .86f) shaft = true;
        }
        if (!shaft) return null;
        var box = new NaturalHarmonicRingProof.Box(Math.round(x - 1.25f * g), Math.round(y - 4.3f * g),
                Math.round(x + 1.25f * g), Math.round(y - 1.5f * g));
        int min = Math.round(.75f * g), max = Math.round(1.4f * g);
        var a = NaturalHarmonicRingProof.rings(gray, width, height, box, 220, min, max, budget);
        var b = NaturalHarmonicRingProof.rings(source, width, height, box, 220, min, max, budget);
        if (a.size() != 1 || b.size() != 1) return null;
        var ring = a.get(0);
        float rise = (y - ring.centerY()) / g;
        if (rise < 2.35f || rise > 3.55f || Math.abs(ring.centerX() - x) > .22f * g
                || Math.abs(ring.centerX() - b.get(0).centerX()) > .12f * g
                || Math.abs(ring.centerY() - b.get(0).centerY()) > .12f * g
                || Math.min(ring.counterPixels(), b.get(0).counterPixels()) < .14f * g * g) return null;
        var bounds = ring.bounds();
        boolean readAsZero = false;
        for (var word : words)
            if (bounds.left() <= word.right() * width && bounds.right() >= word.left() * width
                    && bounds.top() <= word.bottom() * height && bounds.bottom() >= word.top() * height) {
                // A single OCR zero may outline the very same closed ring. Other
                // text, including any larger overlapping box, remains a veto.
                if (readAsZero || !"0".equals(word.text())
                        || Math.abs(bounds.left() - word.left() * width) > .2f * g
                        || Math.abs(bounds.right() - word.right() * width) > .2f * g
                        || Math.abs(bounds.top() - word.top() * height) > .2f * g
                        || Math.abs(bounds.bottom() - word.bottom() * height) > .2f * g) return null;
                readAsZero = true;
            }
        return new OctaveRing(n, ring, rise, readAsZero);
    }

    private static ScoreExpressiveEvent harmonic(ScoreNoteEvent note, String target, float visualX,
            int page, ScoreAnchor anchor) {
        return new ScoreExpressiveEvent("printed-natural-harmonic:" + target, ScoreExpressiveEvent.Kind.NATURAL_HARMONIC,
                java.util.Optional.ofNullable(anchor), java.util.Optional.empty(),
                anchor == null ? ScoreExpressiveEvent.Scope.UNRESOLVED : ScoreExpressiveEvent.Scope.NOTE,
                note.staffIndex(), note.staffCount(), java.util.Optional.of(target),
                ScoreExpressiveEvent.Strength.UNSPECIFIED, "",
                List.of(new ScoreExpressiveEvent.Evidence(ScoreNaturalHarmonicNotation.SOURCE, page,
                        visualX, note.staffIndex(), note.staffCount(), "\u25cb")));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
