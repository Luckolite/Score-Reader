// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

/** Resolve dense detached flags only when the raster and a complete voice agree. */
final class DenseFlagClosure {
    private DenseFlagClosure() {}

    private record Lane(int measure, int staff, int direction) {}
    private record Flag(int index, int ribbons, float length) {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] gray, byte[] original,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        var recovered = inspect(page, gray, original, width, height, staffs, null, null);
        var meter = firstMeter(page);
        var closed = closeProvenFlags(recovered, gray, original, width, height, staffs, meter);
        if (meter == null || gray == null || original == null || gray.length != (long) width * height
                || gray.length != original.length) return closed;
        return paired(closed, gray, original, width, height, staffs, meter);
    }

    static ScorePageInterpretation applyInherited(ScorePageInterpretation page, byte[] gray, byte[] original,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs, ScoreMeterChange inherited) {
        if (!page.meterChanges().isEmpty() || inherited == null) return page;
        page = opposedFlags(page, gray, original, width, height, staffs, inherited);
        var recovered = inspect(page, gray, original, width, height, staffs, null, inherited);
        return closeProvenFlags(recovered, gray, original, width, height, staffs, inherited);
    }

    private static ScorePageInterpretation inspect(ScorePageInterpretation page, byte[] gray, byte[] original,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs, BitSet confirmed,
            ScoreMeterChange inherited) {
        var notes = page.notes();
        if (notes.size() < 16 || gray == null || original == null
                || gray.length != (long) width * height || gray.length != original.length
                || (inherited == null && (page.meterChanges().size() != 1
                        || page.meterChanges().get(0).measureIndex() != 0))) {
            return page;
        }
        double beats = (inherited == null ? page.meterChanges().get(0) : inherited).quarterBeats();
        var lanes = lanes(notes);
        if (lanes.values().stream().noneMatch(owners -> owners.size() >= 16)) return page;

        var beamed = beamOwners(page);
        var edited = confirmed == null ? new ArrayList<>(notes) : List.<ScoreNoteEvent>of();
        for (var entry : lanes.entrySet()) {
            var lane = entry.getKey();
            var owners = entry.getValue();
            if (owners.size() < 16 || owners.size() > 48 || lane.measure() < 0
                    || lane.measure() >= page.measures().size()
                    || lane.measure() == 0 && page.openingPickup()) continue;
            var bar = page.measures().get(lane.measure());
            if (bar.cadenceQuarterBeats() != 0 || page.rests().stream().anyMatch(rest ->
                    rest.measureIndex() == lane.measure() && rest.staffIndex() == lane.staff())) continue;

            // In eighth-of-a-beat units a detached sixteenth occupies two
            // units and a thirty-second occupies one.
            double shortCount = 2 * owners.size() - 8 * beats;
            int thirds = (int) shortCount;
            if (thirds != shortCount || thirds < 2 || thirds > owners.size() - 2) continue;
            owners.sort(noteOrder(notes));
            var first = notes.get(owners.get(0));
            var last = notes.get(owners.get(owners.size() - 1));
            if (first.positionInMeasure() > .27f || last.positionInMeasure() < .72f) continue;
            var matches = staffs.stream().filter(staff -> staff.count() == first.staffCount()
                    && staff.index() == first.staffIndex()
                    && Math.abs(first.pageY() * height + first.staffStep() * .5 * staff.gap()
                            - staff.bottom()) < .55 * staff.gap()).toList();
            if (matches.size() != 1) continue;
            float gap = matches.get(0).gap();
            if (gap < 6 || gap > 24) continue;

            var flags = new ArrayList<Flag>(owners.size());
            boolean exactContours = confirmed != null;
            float previousX = -gap;
            double written = 0;
            for (int index : owners) {
                var note = notes.get(index);
                float x = (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
                float y = note.pageY() * height;
                if (!Float.isFinite(x + y) || x - previousX < gap || !eligible(note)
                        || beamed.get(index) || page.clockContextSource().ownsNote(index)) break;
                var a = PairedTremoloInk.stem(gray, width, height, x, y, gap, lane.direction());
                var b = PairedTremoloInk.stem(original, width, height, x, y, gap, lane.direction());
                // One antialiased pixel can disconnect the shaft at the rounded head center.
                // Keep the head fixed and require agreement on the adjacent row in both planes.
                if (confirmed != null && a == null && b == null && gap >= 6 && gap <= 10) {
                    a = PairedTremoloInk.stem(gray, width, height, x, y - lane.direction(), gap, lane.direction());
                    b = PairedTremoloInk.stem(original, width, height, x, y - lane.direction(), gap, lane.direction());
                }
                if (a == null || b == null || Math.abs(a.x() - b.x()) > .2 * gap
                        || Math.abs(a.endY() - b.endY()) > .2 * gap) break;
                int ribbons = ribbons(gray, original, width, height, a, b, gap, lane.direction());
                if (ribbons == 0 || dotCandidate(gray, width, height, x, y, gap)
                        && dotCandidate(original, width, height, x, y, gap)) break;
                if (note.augmentationDots() == 1 && (lane.direction() != 1 || ribbons != 3
                        || !returnDot(gray, original, width, height, x, y, gap))) break;
                if (exactContours) {
                    int seen = ribbons == 2 && tripleContour(gray, width, height, a, gap, lane.direction())
                            && tripleContour(original, width, height, b, gap, lane.direction()) ? 3 : ribbons;
                    exactContours = note.beamCount() == seen && note.augmentationDots() == 0
                            && note.unbeamedDurationBeats() == 0 && !note.compactOpening();
                }
                flags.add(new Flag(index, ribbons, Math.abs(a.headY() - a.endY()) / gap));
                written += ScoreNoteTiming.writtenDurationBeats(note);
                previousX = x;
            }
            if (flags.size() != owners.size() || (confirmed == null
                    ? written <= beats + .125 : written != beats)) continue;
            // Recheck the same physical returns used by closeProvenFlags. Flag counts
            // need not be ordered by stem length when every contour is explicit.
            if (exactContours && consistentSpacing(owners.stream().map(notes::get).toArray(ScoreNoteEvent[]::new),
                    notes, (bar.right() - bar.left()) * width, gap)) {
                for (int index : owners) confirmed.set(index);
                continue;
            }
            flags.sort(Comparator.comparingDouble(Flag::length).thenComparingInt(Flag::ribbons).reversed());
            var shortestThird = flags.get(thirds - 1);
            var longestSecond = flags.get(thirds);
            if (shortestThird.length() - longestSecond.length() < .2 && longestSecond.ribbons() != 2
                    || flags.subList(0, thirds).stream().anyMatch(flag -> flag.ribbons() != 3)) continue;
            if (confirmed != null) {
                boolean exact = true;
                for (int i = 0; i < flags.size(); i++) {
                    var note = notes.get(flags.get(i).index());
                    if (note.beamCount() != (i < thirds ? 3 : 2) || note.augmentationDots() != 0
                            || note.unbeamedDurationBeats() != 0) {
                        exact = false;
                        break;
                    }
                }
                if (exact) for (int index : owners) confirmed.set(index);
                continue;
            }
            for (int i = 0; i < flags.size(); i++) {
                int index = flags.get(i).index();
                var note = notes.get(index);
                edited.set(index, note.withBeamDotsAndStem(i < thirds ? 3 : 2, 0, note.stemDirection()));
            }
        }
        if (confirmed != null || edited.equals(notes)) return page;
        return page.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }


    private record StaffVoice(int measure, int staff) {}

    /** Restore locally proven hooks only when the entire detached staff voice closes. */
    private static ScorePageInterpretation closeProvenFlags(ScorePageInterpretation page, byte[] gray,
            byte[] original, int width, int height, List<PlayingTechniqueDetector.Staff> staffs,
            ScoreMeterChange meter) {
        var notes = page.notes();
        if (meter == null || notes.size() < 16 || gray == null || original == null
                || gray.length != (long) width * height || gray.length != original.length) return page;
        var voices = lanes(notes);
        if (voices.values().stream().noneMatch(ids -> ids.size() >= 16)) return page;
        double beats = meter.quarterBeats();
        var staffCounts = new HashMap<StaffVoice, Integer>();
        var unknown = new HashMap<StaffVoice, Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            var staff = new StaffVoice(note.measureIndex(), note.staffIndex());
            staffCounts.merge(staff, 1, Integer::sum);
            if (note.stemDirection() == 0) unknown.put(staff, i);
        }
        var beamed = beamOwners(page);
        ArrayList<ScoreNoteEvent> edited = null;
        for (var entry : voices.entrySet()) {
            var lane = entry.getKey();
            var ids = entry.getValue();
            var key = new StaffVoice(lane.measure(), lane.staff());
            // A missing direction can join a single voice only after the same two-plane
            // stem and flag checks as its neighbors, with no conflicting opposite shaft.
            if (ids.size() >= 16 && ids.size() + 1 == staffCounts.get(key) && unknown.containsKey(key))
                ids.add(unknown.get(key));
            int size = ids.size();
            if (size < 16 || size > 48 || lane.measure() < 0 || lane.measure() >= page.measures().size()
                    || lane.measure() == 0 && page.openingPickup()
                    || staffCounts.get(key) != size) continue;
            double observed = 0;
            for (int id : ids) observed += ScoreNoteTiming.writtenDurationBeats(notes.get(id));
            if (!(observed > beats)) continue;
            var bar = page.measures().get(lane.measure());
            if (bar.cadenceQuarterBeats() != 0 || page.rests().stream().anyMatch(rest ->
                    rest.measureIndex() == lane.measure() && rest.staffIndex() == lane.staff())) continue;
            ids.sort(noteOrder(notes));
            var first = notes.get(ids.get(0));
            if (first.positionInMeasure() > .23f
                    || notes.get(ids.get(size - 1)).positionInMeasure() < .77f) continue;
            var matches = staffs.stream().filter(s -> s.count() == first.staffCount() && s.index() == first.staffIndex()
                    && Math.abs(first.pageY() * height + first.staffStep() * .5 * s.gap()
                            - s.bottom()) < .55 * s.gap()).toList();
            if (matches.size() != 1) continue;
            var staff = matches.get(0);
            float gap = staff.gap();
            if (gap < 6 || gap > 24) continue;

            ScoreNoteEvent[] replacements = new ScoreNoteEvent[size];
            long thirdReturns = 0; // at most 48 notes per lane
            double revised = 0, priorX = Double.NEGATIVE_INFINITY;
            boolean valid = true;
            for (int i = 0; i < size; i++) {
                int id = ids.get(i);
                var note = notes.get(id);
                float x = (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
                float y = note.pageY() * height;
                if (!eligible(note) || note.compactOpening() || beamed.get(id)
                        || page.clockContextSource().ownsNote(id) || !(x - priorX >= 1.45 * gap)
                        || note.staffCount() != first.staffCount()
                        || Math.abs(y + note.staffStep() * .5 * gap - staff.bottom()) >= .65 * gap
                        || ScoreRhythmGeometry.rhythmicBeamCount(note) != note.beamCount()) {
                    valid = false;
                    break;
                }
                var a = PairedTremoloInk.stem(gray, width, height, x, y, gap, lane.direction());
                var b = PairedTremoloInk.stem(original, width, height, x, y, gap, lane.direction());
                // One antialiased pixel can disconnect the shaft at the rounded head center.
                // Keep the head fixed and require agreement on the adjacent row in both planes.
                if (a == null && b == null && gap >= 6 && gap <= 10) {
                    a = PairedTremoloInk.stem(gray, width, height, x, y - lane.direction(), gap, lane.direction());
                    b = PairedTremoloInk.stem(original, width, height, x, y - lane.direction(), gap, lane.direction());
                }
                if (a == null || b == null || Math.abs(a.x() - b.x()) > .2 * gap
                        || Math.abs(a.endY() - b.endY()) > .2 * gap) {
                    valid = false;
                    break;
                }
                if (note.stemDirection() == 0
                        && (PairedTremoloInk.stem(gray, width, height, x, y, gap, -lane.direction()) != null
                            || PairedTremoloInk.stem(original, width, height, x, y, gap, -lane.direction()) != null)) {
                    valid = false;
                    break;
                }
                int hooks = ribbons(gray, original, width, height, a, b, gap, lane.direction());
                if (hooks < 3 && tripleContour(gray, width, height, a, gap, lane.direction())
                        && tripleContour(original, width, height, b, gap, lane.direction())) {
                    if (hooks < note.beamCount()) hooks = 3;
                    else thirdReturns |= 1L << i;
                }
                if (hooks < note.beamCount() || hooks == 0) {
                    valid = false;
                    break;
                }
                var candidate = hooks == note.beamCount() && note.stemDirection() != 0 ? note
                        : note.withBeamDotsAndStem(hooks, note.augmentationDots(), lane.direction(), 0);
                replacements[i] = candidate;
                revised += ScoreNoteTiming.writtenDurationBeats(candidate);
                priorX = x;
            }
            if (!valid) continue;
            if (revised > beats && lane.direction() == 1) {
                for (int i = 0; i < size; i++) {
                    var note = replacements[i];
                    if (note.augmentationDots() == 0) continue;
                    float x = (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
                    float y = note.pageY() * height;
                    if (!thinReturn(original, width, height, x, y, gap)) continue;
                    var clean = note.withBeamDotsAndStem(note.beamCount(), 0, lane.direction(), 0);
                    revised -= ScoreNoteTiming.writtenDurationBeats(note) - ScoreNoteTiming.writtenDurationBeats(clean);
                    replacements[i] = clean;
                }
            }
            // Preserve a complete reading. Otherwise use all supported third
            // returns together, so a subset cannot be chosen to fit the meter.
            if (revised > beats && thirdReturns != 0) {
                for (int i = 0; i < size; i++) {
                    if ((thirdReturns & (1L << i)) == 0) continue;
                    var note = replacements[i];
                    var triple = note.withBeamDotsAndStem(3, note.augmentationDots(), lane.direction(), 0);
                    revised -= ScoreNoteTiming.writtenDurationBeats(note) - ScoreNoteTiming.writtenDurationBeats(triple);
                    replacements[i] = triple;
                }
            }
            if (revised != beats
                    || !consistentSpacing(replacements, notes, (bar.right() - bar.left()) * width, gap)) continue;
            if (edited == null) edited = new ArrayList<>(notes);
            for (int i = 0; i < size; i++) edited.set(ids.get(i), replacements[i]);
        }
        if (edited == null) return page;
        return page.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    // A thin curved return can be segmented again as a dot. Require a continuous
    // pale track from the last hook and veto any separate dark body beside it.
    private static boolean thinReturn(byte[] ink, int w, int h, float x, float y, float gap) {
        if (!(gap >= 6 && gap <= 9)) return false;
        int start = Math.round(x + gap), end = Math.round(x + 2.4f * gap);
        int top = Math.round(y - 1.24f * gap), bottom = Math.round(y + .4f * gap);
        if (start < 0 || top < 0 || end >= w || bottom >= h) return false;
        int left = Math.round(x + 1.15f * gap), right = Math.round(x + 1.8f * gap);
        int last = -1, support = 0;
        for (int row = top; row <= bottom; row++) {
            int offset = row * w;
            if (row >= y - .72f * gap) {
                boolean rule = (ink[offset + end] & 255) < 215 && (ink[offset + start] & 255) < 215;
                int first = -1;
                for (int col = start; col <= end; col++) {
                    int level = ink[offset + col] & 255;
                    if (level < 100) return false;
                    if (rule || level >= 210) continue;
                    if (first < 0) first = col;
                    if (col - first > 1 || col < left - 1 || col > right + 1) return false;
                }
            }
            if (row > y - .28f * gap) continue;
            if ((ink[offset + end] & 255) < 215) continue;
            int darkest = 210, at = -1;
            for (int col = left; col <= right; col++) {
                int value = ink[offset + col] & 255;
                if (value < darkest) {
                    darkest = value;
                    at = col;
                }
            }
            if (at < 0 || last >= 0 && Math.abs(last - at) > 1) return false;
            last = at;
            support++;
        }
        return support >= .65f * gap;
    }


    // Staff rules can darken the white seams between printed hooks. Two adjacent
    // columns must retain three separate high-contrast bands and a clear outer edge.
    private static boolean tripleContour(byte[] ink, int w, int h, PairedTremoloInk.Stem stem,
            float gap, int direction) {
        if (!(gap >= 6 && gap <= 12)) return false;
        int reach = Math.round(1.35f * gap);
        int first = Math.round(.25f * gap), last = Math.round(.76f * gap);
        int drift = Math.round(.15f * gap) + 2;
        int hook = Math.round(.27f * gap), seam = Math.round(.67f * gap);
        int second = Math.round(1.06f * gap), channel = Math.round(1.45f * gap);
        int third = Math.round(1.86f * gap);
        int near = stem.endY() + direction * (first - drift);
        int far = stem.endY() + direction * (last + drift + third);
        if (stem.x() < 0 || stem.x() + reach + 1 >= w || near < 0 || near >= h || far < 0 || far >= h)
            return false;
        int row = w * direction;
        for (int phase = -drift; phase <= drift; phase++) {
            boolean prior = false;
            for (int c = first; c <= last; c++) {
                int at = stem.endY() * w + (c + phase) * row + stem.x() + c;
                int tip = ink[at + third * row] & 255;
                int pale = Math.min(ink[at] & 255, Math.min(ink[at + seam * row] & 255,
                        ink[at + channel * row] & 255));
                int dark = Math.max(tip, Math.max(ink[at + hook * row] & 255, ink[at + second * row] & 255));
                int outside = at + third * row + reach - c;
                boolean clear = dark <= 120 && pale >= 110 && pale - dark >= 80
                        && Math.min(ink[outside] & 255, ink[outside + 1] & 255) - tip >= 55;
                if (clear && prior) return true;
                prior = clear;
            }
        }
        return false;
    }


    private static boolean consistentSpacing(ScoreNoteEvent[] notes, List<ScoreNoteEvent> all,
            float width, float gap) {
        double min = Double.POSITIVE_INFINITY, max = 0, runnerUp = 0;
        int split = -1;
        for (int i = 0; i + 1 < notes.length; i++) {
            var n = notes[i];
            double spacing = (notes[i + 1].positionInMeasure() - n.positionInMeasure())
                    / Math.sqrt(ScoreNoteTiming.writtenDurationBeats(n));
            min = Math.min(min, spacing);
            if (spacing > max) {
                runnerUp = max;
                max = spacing;
                split = i;
            } else runnerUp = Math.max(runnerUp, spacing);
        }
        if (max <= 2.4 * min) return true;
        // One wide sixteenth may span two printed 32nd columns on the other
        // staff. Require both endpoints, a centered attack and no extra ink owners.
        if (runnerUp > 2.4 * min || max > 2.4 * min * Math.sqrt(2) || notes[0].staffCount() != 2
                || width <= 0 || split < 0 || notes[split].beamCount() != 2) return false;
        for (var note : notes) if (note.augmentationDots() != 0) return false;
        double left = notes[split].positionInMeasure();
        double right = notes[split + 1].positionInMeasure();
        double tolerance = .24 * gap / width;
        if ((right - left) < 4 * gap / width) return false;
        int mask = 0;
        for (var n : all) {
            if (n.measureIndex() != notes[0].measureIndex() || n.staffIndex() == notes[0].staffIndex()) continue;
            double at = n.positionInMeasure();
            if (at < left - tolerance || at > right + tolerance) continue;
            int index = (int) Math.round(2 * (at - left) / (right - left));
            if (Math.abs(at - left - index * (right - left) * .5) > tolerance
                    || (mask & (1 << index)) != 0 || !eligible(n) || n.staffCount() != 2
                    || index < 2 && (n.beamCount() != 3 || n.augmentationDots() != 0
                        || n.stemDirection() != -notes[0].stemDirection())) return false;
            mask |= 1 << index;
        }
        return mask == 7;
    }

    private static ScoreMeterChange firstMeter(ScorePageInterpretation page) {
        return page.meterChanges().size() == 1 && page.meterChanges().get(0).measureIndex() == 0
                ? page.meterChanges().get(0) : null;
    }

    static boolean hasDenseLane(ScorePageInterpretation page) {
        return page.notes().size() >= 16 && page.meterChanges().size() == 1
                && lanes(page.notes()).values().stream().anyMatch(owners -> owners.size() >= 16);
    }

    static boolean needsDetail(ScorePageInterpretation page) {
        if (page == null || !hasDenseLane(page)) return false;
        var meter = firstMeter(page);
        if (meter == null) return false;
        var notes = page.notes();
        var ownersByStaff = staffLanes(notes);
        var beams = beamOwners(page);
        for (var entry : ownersByStaff.entrySet()) {
            var lane = entry.getKey();
            var ids = entry.getValue();
            int bar = lane.measure();
            if (ids.size() < 16 || ids.size() > 48 || bar < 0 || bar >= page.measures().size()
                    || bar == 0 && page.openingPickup() || page.measures().get(bar).cadenceQuarterBeats() != 0
                    || page.rests().stream().anyMatch(r -> r.measureIndex() == bar && r.staffIndex() == lane.staff()))
                continue;
            int direction = 0, directed = 0, counted = 0;
            float first = 1, last = 0;
            double written = 0;
            for (int id : ids) {
                var note = notes.get(id);
                if (!eligible(note) || note.compactOpening() || beams.get(id)
                        || page.clockContextSource().ownsNote(id)) break;
                int stem = note.stemDirection();
                if (stem != 0) {
                    if (direction != 0 && direction != stem) break;
                    direction = stem;
                    directed++;
                }
                first = Math.min(first, note.positionInMeasure());
                last = Math.max(last, note.positionInMeasure());
                written += ScoreNoteTiming.writtenDurationBeats(note);
                counted++;
            }
            if (counted == ids.size() && directed >= 16 && first <= .27f && last >= .72f
                    && written > meter.quarterBeats() + .125) return true;
        }
        return false;
    }

    private static HashMap<StaffVoice, List<Integer>> staffLanes(List<ScoreNoteEvent> notes) {
        var lanes = new HashMap<StaffVoice, List<Integer>>();
        for (int id = 0; id < notes.size(); id++) {
            var n = notes.get(id);
            lanes.computeIfAbsent(new StaffVoice(n.measureIndex(), n.staffIndex()), ignored -> new ArrayList<>()).add(id);
        }
        return lanes;
    }

    /** Transfer duration only when an entire independently verified alternate lane has the same owners. */
    static ScorePageInterpretation reconcile(ScorePageInterpretation primary, ScorePageInterpretation alternate,
            byte[] labels, byte[] original, byte[] prepared, int width, int height, int inheritedKey) {
        if (width <= 0 || height <= 0 || labels == null || original == null || prepared == null
                || labels.length != (long) width * height || original.length != labels.length
                || prepared.length != labels.length || primary.openingPickup() != alternate.openingPickup()
                || primary.measures().size() != alternate.measures().size()
                || !primary.meterChanges().equals(alternate.meterChanges())
                || !effectiveKeys(primary, inheritedKey).equals(effectiveKeys(alternate, inheritedKey))
                || primary.meterChanges().size() != 1) return primary;
        var before = lanes(primary.notes());
        var after = lanes(alternate.notes());
        if (after.values().stream().noneMatch(ids -> ids.size() >= 16)) return primary;
        var staffs = OmrScoreInterpreter.techniqueStaffs(labels, prepared, width, height, alternate.measures());
        var confirmed = new BitSet();
        inspect(alternate, prepared, original, width, height, staffs, confirmed, null);
        if (confirmed.isEmpty()) return primary;

        var notes = primary.notes();
        var primaryStaffs = staffLanes(notes);
        var alternateStaffs = staffLanes(alternate.notes());
        var edited = new ArrayList<>(notes);
        var beamOwners = beamOwners(primary);
        double beats = primary.meterChanges().get(0).quarterBeats();
        boolean changed = false;
        for (var entry : after.entrySet()) {
            var lane = entry.getKey();
            var proposal = entry.getValue();
            var retained = before.get(lane);
            if (!confirmed.get(proposal.get(0))) continue;
            if (retained == null || retained.size() != proposal.size()) {
                // An unknown stem can inherit the alternate's direction only in
                // a complete, optically proved staff lane with the same heads.
                var staff = new StaffVoice(lane.measure(), lane.staff());
                retained = primaryStaffs.get(staff);
                if (retained == null || retained.size() != proposal.size()
                        || alternateStaffs.get(staff).size() != proposal.size()) continue;
            }
            retained.sort(noteOrder(notes));
            proposal.sort(noteOrder(alternate.notes()));
            var bar = primary.measures().get(lane.measure());
            var other = alternate.measures().get(lane.measure());
            if (bar.cadenceQuarterBeats() != other.cadenceQuarterBeats()
                    || Math.abs(bar.left() - other.left()) > .022 || Math.abs(bar.right() - other.right()) > .022
                    || Math.abs(bar.top() - other.top()) > .022 || Math.abs(bar.bottom() - other.bottom()) > .022
                    || primary.rests().stream().anyMatch(rest -> rest.measureIndex() == lane.measure()
                            && rest.staffIndex() == lane.staff())) continue;

            double sum = 0;
            boolean same = true;
            for (int i = 0; i < retained.size(); i++) {
                int id = retained.get(i);
                var a = notes.get(id);
                var b = alternate.notes().get(proposal.get(i));
                if (!sameOwner(a, b, bar, other) || !confirmed.get(proposal.get(i))
                        || a.stemDirection() != 0 && a.stemDirection() != b.stemDirection()
                        || beamOwners.get(id) || primary.clockContextSource().ownsNote(id)) {
                    same = false;
                    break;
                }
                sum += ScoreNoteTiming.writtenDurationBeats(a);
            }
            if (!same || sum <= beats + .125) continue;
            for (int i = 0; i < retained.size(); i++) {
                int id = retained.get(i);
                var a = notes.get(id);
                var b = alternate.notes().get(proposal.get(i));
                edited.set(id, a.withBeamDotsAndStem(b.beamCount(), 0, b.stemDirection(), 0));
            }
            changed = true;
        }
        return changed ? primary.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(primary.clockContextSource()) : primary;
    }

    // Measure edges can shift across resampling even where all physical attacks stay fixed.
    private static boolean registered(ScoreNoteEvent a, ScoreNoteEvent b, MeasureRegion bar, MeasureRegion other) {
        float x = bar.left() + (bar.right() - bar.left()) * a.positionInMeasure();
        float alternateX = other.left() + (other.right() - other.left()) * b.positionInMeasure();
        return Math.abs(x - alternateX) <= .0005f && Math.abs(a.pageY() - b.pageY()) <= .004f;
    }

    private static boolean sameOwner(ScoreNoteEvent a, ScoreNoteEvent b, MeasureRegion bar, MeasureRegion other) {
        return a.staffCount() == b.staffCount() && a.staffStep() == b.staffStep()
                && a.clefBottomDiatonic() == b.clefBottomDiatonic()
                && a.writtenAccidental() == b.writtenAccidental() && a.octaveShift() == b.octaveShift()
                && a.harmonicSemitones() == b.harmonicSemitones()
                && a.openStringTouch() == null && b.openStringTouch() == null
                && a.kind() == b.kind() && a.visualSize() == b.visualSize()
                && !a.crossStaffBeam() && !a.compactOpening() && !a.tiedFromPrevious() && a.boundaryTies() == 0
                && a.articulations() == 0 && a.tupletDivisor() == 1 && a.tupletNormalNotes() == 1
                && a.leadingRestBeats() == 0 && a.followingRestBeats() == 0
                && (Math.abs(a.positionInMeasure() - b.positionInMeasure()) <= .015f
                        || registered(a, b, bar, other))
                && Math.abs(a.pageY() - b.pageY()) <= .014f;
    }

    private static HashMap<Lane, List<Integer>> lanes(List<ScoreNoteEvent> notes) {
        var lanes = new HashMap<Lane, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.stemDirection() == 0) continue;
            var lane = new Lane(note.measureIndex(), note.staffIndex(), note.stemDirection());
            lanes.computeIfAbsent(lane, ignored -> new ArrayList<>()).add(i);
        }
        return lanes;
    }

    private static Comparator<Integer> noteOrder(List<ScoreNoteEvent> notes) {
        return Comparator.comparingDouble(index -> notes.get(index).positionInMeasure());
    }

    private static List<ScoreKeyChange> effectiveKeys(ScorePageInterpretation page, int inheritedKey) {
        var keys = page.keyChanges();
        if (!keys.isEmpty() && keys.get(0).measureIndex() == 0 && keys.get(0).fifths() == inheritedKey)
            return keys.subList(1, keys.size());
        return keys;
    }

    private static BitSet beamOwners(ScorePageInterpretation page) {
        var owners = new BitSet();
        for (var group : page.beamSource().resolve().groups()) {
            for (var column : group.columns()) {
                for (int index : column.owners()) owners.set(index);
            }
        }
        return owners;
    }

    /** A shared head can have a single down flag and two up flags. Resolve the
     * moving value only when the repeated up attacks and the slower pulse both close. */
    static ScorePageInterpretation opposedFlags(ScorePageInterpretation page, byte[] gray, byte[] raw,
            int w, int h, List<PlayingTechniqueDetector.Staff> staffs, ScoreMeterChange meter) {
        var notes = page.notes();
        if (gray == null || raw == null || gray.length != (long) w * h || raw.length != gray.length
                || meter == null || meter.denominator() != 4 || notes.size() > 1024
                || notes.stream().noneMatch(n -> n.stemDirection() == 0 && n.beamCount() == 1)) return page;
        var rows = staffLanes(notes);
        for (var r : page.rests()) rows.remove(new StaffVoice(r.measureIndex(), r.staffIndex()));
        BitSet protectedIds = null;
        ArrayList<ScoreNoteEvent> result = null;
        int pulses = meter.numerator() * 2;
        for (var entry : rows.entrySet()) {
            int measure = entry.getKey().measure();
            var ids = entry.getValue();
            int pairs = ids.size() - pulses;
            if (pairs < 2 || pairs > pulses || measure < 0 || measure >= page.measures().size()
                    || measure == 0 && page.openingPickup()) continue;
            var bar = page.measures().get(measure);
            if (bar.cadenceQuarterBeats() != 0) continue;
            ids.sort(noteOrder(notes));
            var first = notes.get(ids.get(0));
            var lines = staffs.stream().filter(s -> s.count() == first.staffCount() && s.index() == first.staffIndex()
                    && Math.abs(first.pageY() * h + first.staffStep() * .5 * s.gap()
                            - s.bottom()) < .65 * s.gap()).toList();
            if (lines.size() != 1) continue;
            var line = lines.get(0);
            float gap = line.gap();
            if (gap < 8 || gap > 24) continue;
            if (protectedIds == null) protectedIds = beamOwners(page);
            boolean valid = true, repeated = false;
            int proven = 0;
            float prior = -w;
            for (int i = 0; i < ids.size(); i++) {
                int id = ids.get(i);
                var n = notes.get(id);
                float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w;
                float y = n.pageY() * h;
                if (!eligibleIgnoringMarks(n) || n.augmentationDots() != 0 || n.beamCount() > 2
                        || (n.articulations() & ~NoteArticulation.TENUTO) != 0 || n.compactOpening()
                        || n.staffCount() != first.staffCount() || x - prior < 1.75f * gap
                        || Math.abs(y + n.staffStep() * .5f * gap - line.bottom()) > gap
                        || protectedIds.get(id) || page.clockContextSource().ownsNote(id)) {
                    valid = false;
                    break;
                }
                prior = x;
                if (!repeated && n.stemDirection() == -1 && n.beamCount() == 1) continue;
                if (repeated ? n.stemDirection() != 1 || n.staffStep() != notes.get(ids.get(i - 1)).staffStep()
                        : n.stemDirection() != 0 || n.beamCount() != 1) {
                    valid = false;
                    break;
                }
                var a = PairedTremoloInk.stem(gray, w, h, x, y, gap, 1);
                var b = PairedTremoloInk.stem(raw, w, h, x, y, gap, 1);
                if (a == null || b == null || Math.abs(a.x() - b.x()) > gap * .2f
                        || Math.abs(a.endY() - b.endY()) > gap * .25f
                        || ribbons(gray, raw, w, h, a, b, gap, 1) < 2
                        || (PairedTremoloInk.stem(gray, w, h, x, y, gap, -1) != null) == repeated
                        || (PairedTremoloInk.stem(raw, w, h, x, y, gap, -1) != null) == repeated) {
                    valid = false;
                    break;
                }
                if (repeated) proven++;
                repeated = !repeated;
            }
            if (!valid || repeated || proven != pairs) continue;
            if (result == null) result = new ArrayList<>(notes);
            for (int id : ids) {
                var n = notes.get(id);
                if (n.stemDirection() >= 0 && n.beamCount() == 1) result.set(id, n.withBeamCount(2));
            }
        }
        return result == null ? page : page.withNotes(result, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    private static boolean eligible(ScoreNoteEvent note) {
        return note.articulations() == 0 && eligibleIgnoringMarks(note);
    }

    private static boolean eligibleIgnoringMarks(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.augmentationDots() <= 1
                && note.tupletDivisor() == 1 && note.tupletNormalNotes() == 1
                && note.boundaryTies() == 0 && !note.tiedFromPrevious()
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0
                && !note.crossStaffBeam() && note.beamCount() >= 1 && note.beamCount() <= 3;
    }

    private static boolean returnDot(byte[] gray, byte[] original, int width, int height,
            float x, float y, float gap) {
        int left = Math.max(0, Math.round(x + gap * 1.3f));
        int right = Math.min(width - 1, Math.round(x + gap * 1.65f));
        int top = Math.max(0, Math.round(y - gap * .59f));
        int bottom = Math.min(height - 1, Math.round(y + gap * .08f));
        for (int col = left; col <= right; col++) {
            for (int row = top; row <= bottom; row++) {
                int at = row * width + col;
                if ((original[at] & 255) > 192 || (gray[at] & 255) > 192) continue;
                if (PairedTremoloInk.thirdFlagReturnOwns(gray, original, width, height,
                        x, y, col, row, gap)) return true;
            }
        }
        return false;
    }

    // A single staff's printed spacing can vary sharply when the other staff subdivides it.
    // Require two independent complete readings and all their visible coincidences.
    private record Attack(int id, ScoreNoteEvent value, float x, double beat) {}

    private static boolean aligned(List<Attack> upper, List<Attack> lower, float gap) {
        int matches = 0;
        for (var a : upper) for (var b : lower) {
            double dx = a.x() - b.x();
            if (a.beat() == b.beat()) {
                if (!(Math.abs(dx) <= .24 * gap)) return false;
                matches++;
            } else if (!(dx * Math.signum(a.beat() - b.beat()) >= 1.2 * gap)) return false;
        }
        return matches >= 6 && matches * 2 >= Math.max(upper.size(), lower.size());
    }

    private static ScorePageInterpretation paired(ScorePageInterpretation page, byte[] gray,
            byte[] original, int w, int h, List<PlayingTechniqueDetector.Staff> staffs, ScoreMeterChange meter) {
        if (page.notes().size() < 32 || gray == original || page.meterChanges().size() != 1
                || !meter.equals(firstMeter(page))) return page;
        var notes = page.notes();
        var lanes = staffLanes(notes);
        var beamed = beamOwners(page);
        ArrayList<ScoreNoteEvent> edited = null;
        for (int m = 0; m < page.measures().size(); m++) {
            var upper = lanes.get(new StaffVoice(m, 0));
            var lower = lanes.get(new StaffVoice(m, 1));
            if (upper == null || lower == null || upper.size() < 16 || lower.size() < 16
                    || upper.size() > 48 || lower.size() > 48 || m == 0 && page.openingPickup()
                    || page.measures().get(m).cadenceQuarterBeats() != 0) continue;
            int measure = m;
            if (page.rests().stream().anyMatch(r -> r.measureIndex() == measure)) continue;
            var top = new ArrayList<Attack>();
            var bottom = new ArrayList<Attack>();
            float gap = detached(page, upper, gray, original, w, h, staffs, meter, beamed, top);
            if (gap == 0) continue;
            float other = detached(page, lower, gray, original, w, h, staffs, meter, beamed, bottom);
            if (Math.abs(gap - other) > .1 * gap || !aligned(top, bottom, Math.min(gap, other))) continue;
            if (edited == null) edited = new ArrayList<>(notes);
            for (var a : top) edited.set(a.id(), a.value());
            for (var a : bottom) edited.set(a.id(), a.value());
        }
        if (edited == null) return page;
        return page.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    private static float detached(ScorePageInterpretation page, List<Integer> ids, byte[] gray,
            byte[] original, int w, int h, List<PlayingTechniqueDetector.Staff> staffs,
            ScoreMeterChange meter, BitSet beamed, List<Attack> out) {
        var notes = page.notes();
        double observed = 0;
        for (int id : ids) observed += ScoreNoteTiming.writtenDurationBeats(notes.get(id));
        if (!(observed > meter.quarterBeats())) return 0;
        ids.sort(noteOrder(notes));
        var first = notes.get(ids.get(0));
        var bar = page.measures().get(first.measureIndex());
        if (first.positionInMeasure() > .23 || notes.get(ids.get(ids.size()-1)).positionInMeasure() < .77) return 0;
        int dir = first.stemDirection();
        if (dir == 0) return 0;
        var matches = staffs.stream().filter(s -> s.count() == 2 && s.index() == first.staffIndex()
                && Math.abs(first.pageY() * h + first.staffStep() * .5 * s.gap()
                        - s.bottom()) < .55 * s.gap()).toList();
        if (matches.size() != 1) return 0;
        var staff = matches.get(0);
        float gap = staff.gap(), prior = Float.NEGATIVE_INFINITY;
        if (!(gap >= 6 && gap <= 24)) return 0;
        double beat = 0;
        for (int id : ids) {
            var n = notes.get(id);
            float x = (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure()) * w;
            float y = n.pageY() * h;
            if (n.staffCount() != 2 || n.stemDirection() != dir || n.compactOpening() || beamed.get(id)
                    || n.unbeamedDurationBeats() != 0 || page.clockContextSource().ownsNote(id)
                    || !(x - prior >= 1.45 * gap) || Math.abs(y + n.staffStep() * .5 * gap - staff.bottom()) >= .65 * gap
                    || ScoreRhythmGeometry.rhythmicBeamCount(n) != n.beamCount()
                    || !eligible(n.augmentationDots() == 2 ? n.withBeamDotsAndStem(n.beamCount(),1,dir) : n)) return 0;
            var a = PairedTremoloInk.stem(gray, w, h, x, y, gap, dir);
            var b = PairedTremoloInk.stem(original, w, h, x, y, gap, dir);
            if (a == null || b == null || Math.abs(a.x()-b.x()) > .2 * gap
                    || Math.abs(a.endY()-b.endY()) > .2 * gap) return 0;
            int hooks = ribbons(gray, original, w, h, a, b, gap, dir);
            // Preserve an existing triple only when returns are visible closer to the head.
            if (hooks == 0 && n.beamCount() == 3) {
                for (int p = 3; p <= .75 * gap; p++) {
                    var aa = new PairedTremoloInk.Stem(a.x(), a.headY(), a.endY()+p*dir);
                    var bb = new PairedTremoloInk.Stem(b.x(), b.headY(), b.endY()+p*dir);
                    if (Math.abs(aa.endY()-aa.headY()) < 3 * gap) break;
                    if (PairedTremoloInk.flagRibbons(gray,w,h,aa,gap,dir,2,true)
                            && PairedTremoloInk.flagRibbons(original,w,h,bb,gap,dir,2,true)) {
                        hooks = 3;
                        break;
                    }
                }
            }
            if (hooks < n.beamCount()) return 0;
            int dots = dotCount(gray, w, h, x, y, gap, 3.05f);
            if (dots < 0 || dots > 1 || dots != dotCount(original, w, h, x, y, gap, 3.05f)
                    || dots > n.augmentationDots() || n.augmentationDots() == 2 && dots != 1) return 0;
            var value = n.withBeamDotsAndStem(hooks, dots, dir, 0);
            out.add(new Attack(id, value, x, beat));
            beat += ScoreNoteTiming.writtenDurationBeats(value);
            prior = x;
        }
        return beat == meter.quarterBeats() ? gap : 0;
    }

    private static boolean dotCandidate(byte[] ink, int width, int height, float x, float y, float gap) {
        return dotCount(ink, width, height, x, y, gap, 2.34f) > 0;
    }

    private static int dotCount(byte[] ink, int width, int height, float x, float y, float gap, float reach) {
        int left = Math.round(x + .69f * gap), right = Math.round(x + reach * gap);
        int top = Math.round(y - .9f * gap), bottom = Math.round(y + .55f * gap);
        var box = RawNumeralComponents.captureWindow(ink, width, height, left, top, right, bottom, 155);
        if (box == null) return -1;
        int count = 0;
        for (var component : box.components()) {
            int dx = component.right - component.left + 1, dy = component.bottom - component.top + 1;
            if (component.left <= left || component.right >= right
                    || component.top <= top || component.bottom >= bottom) continue;
            if (dx < .16f * gap || dy < .16f * gap || dx > .56f * gap || dy > .53f * gap
                    || component.size() < .48f * dx * dy) continue;
            float center = (component.top + component.bottom) * .5f;
            if (Math.abs(center - y) < .25f * gap || Math.abs(center - y + .5f * gap) < .25f * gap)
                count++;
        }
        return count;
    }

    private static int ribbons(byte[] gray, byte[] original, int width, int height,
            PairedTremoloInk.Stem prepared, PairedTremoloInk.Stem source, float gap, int direction) {
        int support = 0;
        for (int phase = -2; phase <= 2; phase++) {
            var a = new PairedTremoloInk.Stem(prepared.x(), prepared.headY(), prepared.endY() + phase);
            var b = new PairedTremoloInk.Stem(source.x(), source.headY(), source.endY() + phase);
            if (PairedTremoloInk.flagRibbons(gray, width, height, a, gap, direction, 2, true)
                    && PairedTremoloInk.flagRibbons(original, width, height, b, gap, direction, 2, true)) return 3;
            if (support == 0 && PairedTremoloInk.flagRibbons(gray, width, height, a, gap, direction, 2, false)
                    && PairedTremoloInk.flagRibbons(original, width, height, b, gap, direction, 2, false)) support = 2;
        }
        return support;
    }
}
