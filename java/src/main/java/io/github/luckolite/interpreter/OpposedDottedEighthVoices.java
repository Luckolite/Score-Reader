// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Preserves the two upper voices over a separately proved three-part bass pulse. */
final class OpposedDottedEighthVoices {
    private static final List<Integer> SINGLE_RAIL = List.of(1, 1);

    private record Voices(int held, int reply, List<Integer> moving) {}
    private record Shaft(int x, int end) {}

    private OpposedDottedEighthVoices() {}

    static ScorePageInterpretation capture(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int width, int height, int page) {
        if (page < 0 || gray == null || raw == null || width < 1 || height < 1
                || gray.length != (long) width * height || raw.length != gray.length) return score;
        var candidates = voices(score, RepeatedTripleRailBass.onsets(score), true);
        if (candidates.isEmpty()) return score;
        var beamSource = score.beamSource();
        var recovered = new ArrayList<ScoreBeamSource.Group>();
        var byId = new java.util.HashMap<String, Voices>();
        var occupiedIds = beamSource.groups().stream().map(ScoreBeamSource.Group::id)
                .collect(java.util.stream.Collectors.toSet());
        for (var voice : candidates) {
            if (voice.moving().stream().anyMatch(i -> beamSource.noteOrigins().get(i).isPresent())) continue;
            var held = score.notes().get(voice.held());
            var first = score.notes().get(voice.moving().get(0));
            var bar = score.measures().get(first.measureIndex());
            float gap = 2 * height * (first.pageY() - held.pageY()) / (held.staffStep() - first.staffStep());
            if (!(gap >= 10 && gap <= 32)
                    || !printedRail(raw, width, height, bar, score.notes(), voice.moving(), gap)
                    || !printedRail(gray, width, height, bar, score.notes(), voice.moving(), gap)) continue;
            var columns = voice.moving().stream().map(i -> new ScoreBeamSource.Column(
                    List.of(new ScoreBeamSource.Anchor(page, i)))).toList();
            String groupId = "opposed-dotted-beam:" + page + ":" + voice.moving().get(0);
            if (occupiedIds.contains(groupId)) continue;
            recovered.add(new ScoreBeamSource.Group(groupId, columns, SINGLE_RAIL, List.of()));
            byId.put(groupId, voice);
        }
        if (recovered.isEmpty()) return score;
        var captured = ScoreBeamSource.capture(page, score.notes().size(), recovered, List.of());
        // A retained source index may already own a different head after note removal.
        var merged = PrintedBeamSource.supplement(beamSource, captured, page);
        if (merged == beamSource) return score;
        var notes = new ArrayList<>(score.notes());
        var changed = new HashSet<Integer>();
        for (var group : merged.groups()) {
            var voice = byId.get(group.id());
            if (voice == null) continue;
            int tail = voice.moving().get(2);
            if (notes.get(tail).beamCount() == 0) {
                notes.set(tail, notes.get(tail).withBeamAndStem(1, -1));
                changed.add(tail);
            }
        }
        var updated = score.withBeamSource(merged);
        if (changed.isEmpty()) return updated;
        return updated.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource().withoutNoteObservations(changed));
    }

    static Map<ScoreNoteEvent, Double> onsets(ScorePageInterpretation score, Map<ScoreNoteEvent, Double> bassClock) {
        var candidates = voices(score, bassClock, false);
        if (candidates.isEmpty()) return Map.of();
        var printed = new HashSet<List<Integer>>();
        for (var group : score.beamSource().resolve().groups()) {
            if (!group.source().bridges().equals(SINGLE_RAIL) || !group.source().hooks().isEmpty()) continue;
            var owners = new ArrayList<Integer>();
            for (var column : group.columns()) {
                if (!column.usable() || column.owners().size() != 1) break;
                owners.add(column.owners().get(0));
            }
            if (owners.size() == 3) printed.add(owners);
        }
        var result = new IdentityHashMap<ScoreNoteEvent, Double>();
        for (var voice : candidates) {
            if (!printed.contains(voice.moving())) continue;
            result.put(score.notes().get(voice.held()), 0d);
            result.put(score.notes().get(voice.reply()), 1.5);
            for (int i = 0; i < 3; i++) result.put(score.notes().get(voice.moving().get(i)), i * .75);
        }
        return result;
    }

    /** Neighboring complete two-voice phrases establish a short bar even when the page omits its meter. */
    static java.util.Set<Integer> closedCompoundMeasures(ScorePageInterpretation score) {
        if (score.measures().size() < 4 || score.beamSource().groups().isEmpty()) return java.util.Set.of();
        var bass = RepeatedTripleRailBass.onsets(score);
        var upper = onsets(score, bass);
        if (upper.isEmpty()) return java.util.Set.of();
        int count = score.measures().size();
        var admitted = new int[count];
        var observed = new int[count];
        for (var note : score.notes()) {
            int m = note.measureIndex();
            if (m < 0 || m >= count) continue;
            observed[m]++;
            if (note.staffCount() == 2 && !note.crossStaffBeam()
                    && (note.staffIndex() == 1 && bass.containsKey(note)
                        || note.staffIndex() == 0 && upper.containsKey(note))) admitted[m]++;
        }
        var withRests = new HashSet<Integer>();
        for (var rest : score.rests()) withRests.add(rest.measureIndex());
        var proof = new HashSet<Integer>();
        int firstPrintedMeter = score.meterChanges().stream().mapToInt(ScoreMeterChange::measureIndex)
                .min().orElse(count);
        for (int m = 1; m < Math.min(count - 1, firstPrintedMeter); m++) {
            if (admitted[m] == 23 && observed[m] == admitted[m] && !withRests.contains(m)) proof.add(m);
        }
        var repeated = new HashSet<Integer>();
        for (int m : proof)
            if (proof.contains(m - 1) || proof.contains(m + 1)) repeated.add(m);
        repeated.addAll(OpposedOpeningChordVoices.closedMeasures(score, repeated));
        return java.util.Set.copyOf(repeated);
    }

    private static List<Voices> voices(ScorePageInterpretation score,
            Map<ScoreNoteEvent, Double> clock, boolean allowUnreadTail) {
        if (clock.isEmpty()) return List.of();
        var upper = new java.util.HashMap<Integer, List<Integer>>();
        var bassStarts = new java.util.HashMap<Integer, float[]>();
        var rests = new HashSet<Integer>();
        for (var rest : score.rests()) if (rest.staffIndex() == 0) rests.add(rest.measureIndex());
        for (int i = 0; i < score.notes().size(); i++) {
            var note = score.notes().get(i);
            if (note.staffCount() != 2 || rests.contains(note.measureIndex())) continue;
            if (note.staffIndex() == 0) {
                upper.computeIfAbsent(note.measureIndex(), unused -> new ArrayList<>()).add(i);
                continue;
            }
            Double beat = clock.get(note);
            if (beat == null || note.crossStaffBeam()) continue;
            int slot = beat == 0 ? 0 : beat == .75 ? 1 : beat == 1.5 ? 2 : -1;
            if (slot >= 0) bassStarts.computeIfAbsent(note.measureIndex(),
                    unused -> new float[] {Float.NaN, Float.NaN, Float.NaN})[slot] = note.positionInMeasure();
        }
        var result = new ArrayList<Voices>();
        for (var entry : upper.entrySet()) {
            var owners = entry.getValue();
            var bass = bassStarts.get(entry.getKey());
            if (owners.size() != 5 || bass == null || owners.stream().anyMatch(i -> !fullDot(score.notes().get(i))))
                continue;
            var down = owners.stream().filter(i -> score.notes().get(i).stemDirection() == -1)
                    .sorted(Comparator.comparingDouble(i -> score.notes().get(i).positionInMeasure())).toList();
            var up = owners.stream().filter(i -> score.notes().get(i).stemDirection() == 1)
                    .sorted(Comparator.comparingDouble(i -> score.notes().get(i).positionInMeasure())).toList();
            if (down.size() != 3 || up.size() != 2) continue;
            var notes = score.notes();
            var a = notes.get(down.get(0));
            var mid = notes.get(down.get(1));
            var end = notes.get(down.get(2));
            var held = notes.get(up.get(0));
            var reply = notes.get(up.get(1));
            if (a.beamCount() != 1 || mid.beamCount() != 1
                    || (end.beamCount() != 1 && !(allowUnreadTail && end.beamCount() == 0
                        && end.unbeamedDurationBeats() == 1))
                    || held.beamCount() != 0 || held.unbeamedDurationBeats() != 1 || reply.beamCount() != 1
                    || held.staffStep() - a.staffStep() < 2 || reply.staffStep() - end.staffStep() < 2
                    || held.clefBottomDiatonic() != a.clefBottomDiatonic()
                    || down.stream().anyMatch(i -> notes.get(i).clefBottomDiatonic() != held.clefBottomDiatonic())
                    || reply.clefBottomDiatonic() != held.clefBottomDiatonic()
                    || !near(a, bass[0]) || !near(mid, bass[1]) || !near(end, bass[2])
                    || !near(held, a.positionInMeasure()) || !near(reply, end.positionInMeasure())) continue;
            result.add(new Voices(up.get(0), up.get(1), down));
        }
        return result;
    }

    private static boolean near(ScoreNoteEvent note, float position) {
        return Math.abs(note.positionInMeasure() - position) <= .018f;
    }

    private static boolean fullDot(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.augmentationDots() == 1 && note.tupletDivisor() == 1 && note.tupletNormalNotes() == 1
                && !note.crossStaffBeam() && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0
                && (note.articulations() & NoteOrnament.GRACE) == 0
                && NoteOrnament.tremoloBeams(note.articulations()) == 0;
    }

    // A dotted pair followed by two plain eighths can share every downstem
    // onset with the opposing sixteenths. A real hook must survive that clock.
    static ScorePageInterpretation closeDuplePairs(ScorePageInterpretation score,
            byte[] gray, byte[] raw, int width, int height) {
        var beams = score.beamSource();
        if (gray == raw || beams.groups().isEmpty() || score.meterChanges().isEmpty()) return score;
        var hook = new ScoreBeamSource.Hook(1, 2, ScoreBeamSource.Direction.BACKWARD);
        if (beams.groups().stream().noneMatch(g -> g.hooks().equals(List.of(hook)))) return score;
        var changes = new ScoreMeterMap(4, score.meterChanges());
        var openings = new java.util.HashMap<Integer, Integer>();
        int page = -1;
        for (var group : beams.resolve().groups()) {
            if (!group.source().bridges().equals(List.of(1)) || !group.source().hooks().equals(List.of(hook)))
                continue;
            var a = group.columns().get(0);
            var b = group.columns().get(1);
            int sourcePage = a.source().members().get(0).pageIndex();
            if (sourcePage != b.source().members().get(0).pageIndex()
                    || page >= 0 && page != sourcePage) return score;
            page = sourcePage;
            if (a.usable() && b.usable() && a.owners().size() == 1 && b.owners().size() == 1)
                openings.put(a.owners().get(0), b.owners().get(0));
        }
        if (openings.isEmpty()) return score;
        var bars = new java.util.HashMap<Integer, List<Integer>>();
        var notes = score.notes();
        for (int i : openings.keySet()) {
            var n = notes.get(i);
            int m = n.measureIndex();
            if (n.staffCount() == 1 && n.stemDirection() == -1 && n.beamCount() == 1 && fullDot(n)
                    && m >= 0 && m < score.measures().size() && changes.quarterBeatsInMeasure(m) == 2)
                bars.put(m, new ArrayList<>());
        }
        for (var rest : score.rests()) bars.remove(rest.measureIndex());
        if (bars.isEmpty()) return score;
        for (int i = 0; i < notes.size(); i++) {
            var ids = bars.get(notes.get(i).measureIndex());
            if (ids != null) ids.add(i);
        }
        int physicalPage = page;
        var groups = new ArrayList<ScoreBeamSource.Group>();
        var tails = new java.util.HashMap<String, Integer>();
        for (var entry : bars.entrySet()) {
            var ids = entry.getValue();
            if (ids.size() != 12) continue;
            ids.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var upper = new ArrayList<ScoreNoteEvent>();
            var lower = new ArrayList<Integer>();
            for (int i : ids) {
                var n = notes.get(i);
                if (n.staffCount() != 1 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.crossStaffBeam()
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.tupletDivisor() != 1 || n.unbeamedDurationBeats() != 0
                        || (n.articulations() & NoteOrnament.GRACE) != 0
                        || NoteOrnament.tremoloBeams(n.articulations()) != 0) break;
                if (n.stemDirection() == 1 && n.beamCount() == 2 && n.augmentationDots() == 0)
                    upper.add(n);
                else if (n.stemDirection() == -1) lower.add(i);
            }
            if (upper.size() != 8 || lower.size() != 4 || !lower.get(1).equals(openings.get(lower.get(0))))
                continue;
            int a = lower.get(2), b = lower.get(3);
            if (beams.noteOrigins().get(a).isPresent() || beams.noteOrigins().get(b).isPresent()
                    || notes.get(lower.get(1)).beamCount() != 2 || notes.get(a).beamCount() != 1
                    || notes.get(b).beamCount() != 2
                    || lower.subList(1,4).stream().anyMatch(i -> notes.get(i).augmentationDots() != 0)) continue;
            float gap = gridGap(upper, lower.stream().map(notes::get).toList(), height);
            var bar = score.measures().get(entry.getKey());
            if (!(gap >= 9 && gap <= 30) || !plainPair(gray, width, height, bar, notes.get(a), notes.get(b), gap, 168)
                    || !plainPair(raw, width, height, bar, notes.get(a), notes.get(b), gap, 184)) continue;
            String id = "opposed-eighth-pair:" + page + ":" + a;
            if (beams.groups().stream().anyMatch(g -> g.id().equals(id))) continue;
            var columns = List.of(a,b).stream().map(i -> new ScoreBeamSource.Column(
                    List.of(new ScoreBeamSource.Anchor(physicalPage, i)))).toList();
            groups.add(new ScoreBeamSource.Group(id, columns, List.of(1), List.of()));
            tails.put(id,b);
        }
        if (groups.isEmpty()) return score;
        var merged = PrintedBeamSource.supplement(beams, ScoreBeamSource.capture(page,notes.size(),groups,List.of()),page);
        if (merged == beams) return score;
        var edited = new ArrayList<>(notes);
        var changed = new HashSet<Integer>();
        for (var group : merged.groups()) {
            var tail = tails.get(group.id());
            if (tail == null) continue;
            edited.set(tail, notes.get(tail).withBeamCount(1));
            changed.add(tail);
        }
        return score.withBeamSource(merged).withNotes(edited,
                java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(score.clockContextSource().withoutNoteObservations(changed));
    }

    private static float gridGap(List<ScoreNoteEvent> upper, List<ScoreNoteEvent> lower, int height) {
        for (int i = 1; i < upper.size(); i++)
            if (upper.get(i).positionInMeasure() - upper.get(i-1).positionInMeasure() <= .04f) return 0;
        int[] slots = {0,3,4,6};
        float sum = 0;
        int steps = 0;
        for (int i = 0; i < slots.length; i++) {
            var a = upper.get(slots[i]);
            var b = lower.get(i);
            if (!near(a,b.positionInMeasure()) || a.staffStep() - b.staffStep() < 2
                    || a.pageY() >= b.pageY()) return 0;
            sum += (b.pageY() - a.pageY()) * 2 * height;
            steps += a.staffStep() - b.staffStep();
        }
        return sum / steps;
    }

    private static boolean plainPair(byte[] ink, int width, int height, MeasureRegion box,
            ScoreNoteEvent left, ScoreNoteEvent right, float gap, int threshold) {
        float span = box.right() - box.left();
        var a = downShaft(ink, width, height, (box.left() + span*left.positionInMeasure())*width,
                Math.round(left.pageY()*height), gap, threshold);
        var b = downShaft(ink, width, height, (box.left() + span*right.positionInMeasure())*width,
                Math.round(right.pageY()*height), gap, threshold);
        if (a == null || b == null || !singleRail(ink, width, height, a, b, gap, true)) return false;
        int margin = Math.round(.35f * gap);
        for (int x = a.x()+margin; x <= b.x()-margin; x++) {
            int edge = a.end() + Math.round((b.end()-a.end()) * (float)(x-a.x()) / (b.x()-a.x()));
            int start = edge - Math.round(1.5f * gap), stop = edge - Math.round(.77f * gap);
            if (start < 0 || darkBand(ink, width, x, start, stop)) return false;
        }
        return true;
    }

    private static boolean printedRail(byte[] ink, int width, int height, MeasureRegion box,
            List<ScoreNoteEvent> notes, List<Integer> moving, float gap) {
        Shaft previous = null;
        for (int id : moving) {
            var note = notes.get(id);
            float x = (box.left() + (box.right() - box.left()) * note.positionInMeasure()) * width;
            int y = Math.round(note.pageY() * height);
            var stem = downShaft(ink, width, height, x, y, gap);
            if (stem == null || previous != null && !singleRail(ink, width, height, previous, stem, gap))
                return false;
            previous = stem;
        }
        return true;
    }

    private static Shaft downShaft(byte[] ink, int width, int height, float headX, int headY, float gap) {
        return downShaft(ink, width, height, headX, headY, gap, 168);
    }

    private static Shaft downShaft(byte[] ink, int width, int height, float headX, int headY, float gap, int threshold) {
        int left = Math.round(headX - gap * .83f), right = Math.round(headX - gap * .28f);
        if (left < 1 || right >= width - 1 || headY < 0 || headY >= height) return null;
        int extent = 0, owner = 0;
        for (int x = left; x <= right; x++) {
            if ((ink[headY * width + x] & 255) >= 172) continue;
            int last = 0, missing = 0, attached = 0;
            for (int step = 1; step <= Math.round(gap * 4); step++) {
                int y = headY + step;
                if (y >= height) break;
                int p = y * width + x;
                if (Math.min(ink[p - 1] & 255, Math.min(ink[p] & 255, ink[p + 1] & 255)) < threshold) {
                    attached++;
                    last = step;
                    missing = 0;
                } else if (++missing > 2) break;
            }
            if (last > extent && attached >= .88f * last) {
                extent = last;
                owner = x;
            }
        }
        return extent >= 1.28f * gap ? new Shaft(owner, headY + extent) : null;
    }

    private static boolean singleRail(byte[] ink, int width, int height, Shaft a, Shaft b, float gap) {
        return singleRail(ink, width, height, a, b, gap, false);
    }

    private static boolean singleRail(byte[] ink, int width, int height, Shaft a, Shaft b, float gap, boolean narrow) {
        int dx = b.x() - a.x(), dy = b.end() - a.end();
        if (dx < 3 * gap || dx > 13 * gap || Math.abs(dy) > .22f * dx) return false;
        int hits = 0;
        int above = Math.round(gap * .88f), below = Math.round(gap * .26f);
        int secondRailLimit = Math.round(gap * 1.5f);
        for (int i = 1; i <= 9; i++) {
            float progress = i * .1f;
            int x = Math.round(a.x() + progress * dx);
            int edge = Math.round(a.end() + progress * dy);
            if (edge < secondRailLimit || edge + below >= height) return false;
            int middle = edge - Math.round(gap * (narrow ? .27f : .34f)), radius = narrow ? 1 : 2;
            if ((ink[middle * width + x] & 255) < 136
                    && (ink[(middle - radius) * width + x] & 255) < 155
                    && (ink[(middle + radius) * width + x] & 255) < 155
                    && (ink[(edge - above) * width + x] & 255) >= 144
                    && (ink[(edge + below) * width + x] & 255) >= 144
                    && !darkBand(ink, width, x, edge - secondRailLimit, edge - above)) hits++;
        }
        return hits >= 7;
    }

    private static boolean darkBand(byte[] ink, int width, int x, int first, int last) {
        int dark = 0;
        for (int y = first; y < last; y++) {
            dark = (ink[y * width + x] & 255) < 136 ? dark + 1 : 0;
            if (dark >= 3) return true;
        }
        return false;
    }
}
