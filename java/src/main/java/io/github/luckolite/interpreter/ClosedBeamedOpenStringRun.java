// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

/** Closes an independently traced run of open-string diamonds and stopped fourths. */
final class ClosedBeamedOpenStringRun {
    private ClosedBeamedOpenStringRun() {}

    record Zero(float x, float y, boolean openFoot) {}
    record Head(float x, float y, int step, PrintedBeamShafts.Shaft shaft, boolean ruledDiamond) {}
    record Staff(StaffPitchTrack track, float gap, float floor) {}
    record Existing(int owner, ScoreNoteEvent note, float x, float y, int slot) {}
    record Attack(Head head, Existing existing, boolean stopped) {}

    static ScorePageInterpretation capture(
            ScorePageInterpretation score, List<Map<String,Object>> events, int page,
            byte[] labels, byte[] original, byte[] normalized, int w, int h,
            float[] beats, double[] starts, int[] keys) {
        if (page<0 || labels==null || original==null || normalized==null
                || original.length!=(long)w*h || labels.length!=original.length
                || normalized.length!=original.length || events.size()!=score.notes().size())
            return score;
        var measures=score.measures();
        var byBar=new ArrayList<List<Integer>>(measures.size());
        for (int i=0;i<measures.size();i++) byBar.add(new ArrayList<>());
        for (int i=0;i<events.size();i++) {
            int bar=score.notes().get(i).measureIndex();
            if (bar>=0 && bar<byBar.size()) byBar.get(bar).add(i);
        }
        for (int bar=0;bar<byBar.size();bar++) {
            int measure=bar;
            var row=byBar.get(bar);
            if (bar>=beats.length || bar>=starts.length || bar>=keys.length || beats[bar]!=4
                    || row.size()!=7 || row.stream().filter(i ->
                            Boolean.TRUE.equals(events.get(i).get("beamedOpenStringHarmonic"))).count()!=2
                    || score.rests().stream().anyMatch(r->r.measureIndex()==measure)) continue;
            var geometry=measures.get(bar);
            var existing=existing(score,events,geometry,row,starts[bar],w,h);
            if (existing.isEmpty()) continue;
            var left=prove(labels,original,w,h,geometry,existing);
            var right=prove(labels,normalized,w,h,geometry,existing);
            if (left.size()!=15 || right.size()!=15 || !samePrint(left,right)) continue;
            var repaired=retain(score,events,page,bar,geometry,w,h,starts[bar],keys[bar],left,right);
            if (repaired!=score) return repaired;
        }
        for (int bar=0;bar<byBar.size();bar++) {
            if (bar>=beats.length || bar>=keys.length || beats[bar]!=4) continue;
            if (bar < starts.length) {
                var before = score;
                score = restoreOpeningGraceAliases(score, events, page, bar, starts[bar], keys[bar],
                        byBar.get(bar), labels, original, normalized, w, h);
                if (score != before) {
                    restoreFollowingBeam(score, events, bar, starts[bar], keys[bar], byBar.get(bar),
                            labels, original, normalized, w, h);
                    score = restoreInteriorDiamond(score, events, page, bar, starts[bar], keys[bar], byBar.get(bar),
                            labels, original, normalized, w, h);
                }
            }
            retainDecodedNaturals(score,events,bar,keys[bar],byBar.get(bar),labels,original,normalized,w,h);
        }
        return score;
    }

    private static ScorePageInterpretation restoreOpeningGraceAliases(ScorePageInterpretation score,
            List<Map<String, Object>> events, int page, int bar, double start, int key, List<Integer> row,
            byte[] labels, byte[] raw, byte[] prepared, int w, int h) {
        if (row.size() < 6 || score.rests().stream().anyMatch(rest -> rest.measureIndex() == bar))
            return score;
        var ordered = row.stream().sorted(Comparator.comparingDouble(i ->
                score.notes().get(i).positionInMeasure())).toList();
        int grace = ordered.get(0), principal = ordered.get(1), stop = ordered.get(2);
        var graceNote = score.notes().get(grace);
        var principalNote = score.notes().get(principal);
        var stopNote = score.notes().get(stop);
        var metricalNote = graceNote.withArticulations(
                graceNote.articulations() & ~(NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH));
        if ((graceNote.articulations() & NoteOrnament.GRACE) == 0
                || !plain(metricalNote) || !plain(principalNote)
                || !plain(stopNote) || graceNote.octaveShift() != 0 || principalNote.octaveShift() != 0
                || stopNote.octaveShift() != 2 || graceNote.stemDirection() != principalNote.stemDirection()
                || graceNote.stemDirection() != stopNote.stemDirection()) return score;
        var ge = events.get(grace);
        var pe = events.get(principal);
        var se = events.get(stop);
        if (!(ge.get("writtenPlacement") instanceof ScoreNoteTiming.WrittenPlacement g)
                || !(pe.get("writtenPlacement") instanceof ScoreNoteTiming.WrittenPlacement p)
                || !(se.get("writtenPlacement") instanceof ScoreNoteTiming.WrittenPlacement t)
                || g.principalIndex() != principal || g.ordinal() != 0 || g.afterGrace()
                || g.onsetBeats() != .75 || g.durationBeats() != .25 || p.grace()
                || p.onsetBeats() != g.onsetBeats() || p.durationBeats() != .25
                || t.grace() || t.onsetBeats() != 1 || t.durationBeats() != .25
                || !owned(ge, grace) || !owned(pe, principal) || !owned(se, stop)
                || !(ge.get("durationBeats") instanceof Number gd)
                || !(pe.get("durationBeats") instanceof Number pd)
                || !(se.get("durationBeats") instanceof Number sd) || sd.doubleValue() != .25
                || gd.doubleValue() <= 0 || pd.doubleValue() <= 0 || gd.doubleValue() + pd.doubleValue() != .25)
            return score;
        var region = score.measures().get(bar);
        var owners = new ArrayList<Existing>();
        for (int slot = 0; slot < 4; slot++) {
            int index = ordered.get(slot);
            var note = score.notes().get(index);
            float x = (region.left() + note.positionInMeasure() * (region.right() - region.left())) * w;
            owners.add(new Existing(index, note, x, note.pageY() * h, slot + 1));
        }
        var left = openingBeam(labels, raw, w, h, region, owners);
        var right = openingBeam(labels, prepared, w, h, region, owners);
        if (left.size() != 4 || right.size() != 4) return score;
        for (int i = 0; i < 4; i++)
            if (!sameHead(left.get(i), right.get(i))) return score;

        int index = score.notes().size();
        var span = extendOpeningBeam(score.beamSource(), page, index, grace, principal, stop);
        if (span == null) return score;
        var head = left.get(0);
        float x = (head.x + right.get(0).x) * .5f, y = (head.y + right.get(0).y) * .5f;
        var missing = new ScoreNoteEvent(bar, (x / w - region.left()) / (region.right() - region.left()),
                head.step, 0, 1, y / h, false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                0, 1, 0, 0, ScoreNoteEvent.CLEF_TREBLE, false, 0, false, 0, 0, 1, -head.shaft.direction());
        var newEvent = new LinkedHashMap<String, Object>();
        newEvent.put("measureIndex", bar);
        newEvent.put("staffIndex", 0);
        newEvent.put("staffCount", 1);
        newEvent.put("clefInferred", false);
        newEvent.put("durationFallback", false);
        newEvent.put("tiedFromPrevious", false);
        newEvent.put("x", x);
        newEvent.put("y", y);
        newEvent.put("sourceNoteIndex", index);
        var first = new LinkedHashMap<>(ge);
        var second = new LinkedHashMap<>(pe);
        var fourth = new LinkedHashMap<>(se);
        if (!recoverNaturalPitch(newEvent, missing, key) || !recoverNaturalPitch(first, graceNote, key)
                || !recoverNaturalPitch(second, principalNote, key)) return score;
        assignSixteenth(newEvent, start, 0);
        assignSixteenth(first, start, 1);
        assignSixteenth(second, start, 2);
        assignSixteenth(fourth, start, 3);
        var notes = new ArrayList<>(score.notes());
        notes.add(missing);
        notes.set(grace, metricalNote);
        var retained = new ArrayList<>(IntStream.range(0, index).boxed().toList());
        retained.add(-1);
        var revised = score.withNotes(notes, retained).withBeamSource(span)
                .withClockContextSource(score.clockContextSource().withNoteCount(notes.size()));
        events.set(grace, first);
        events.set(principal, second);
        events.set(stop, fourth);
        events.add(newEvent);
        return revised;
    }

    /** Closes the empty sixteenth between the proved opening and the next four-stem beam. */
    static void restoreFollowingBeam(ScorePageInterpretation score, List<Map<String, Object>> events,
            int bar, double start, int key, List<Integer> row, byte[] labels, byte[] raw, byte[] prepared,
            int w, int h) {
        if (row.size() < 7) return;
        var ordered = row.stream().sorted(Comparator.comparingDouble(i ->
                score.notes().get(i).positionInMeasure())).toList();
        var measure = score.measures().get(bar);
        var owners = new ArrayList<Existing>();
        for (int i = 2; i < 7; i++) {
            int index = ordered.get(i);
            var note = score.notes().get(index);
            var event = events.get(index);
            double onset = i == 2 ? .75 : (i + 2) * .25;
            if (!plain(note) || note.octaveShift() != (i == 2 || i == 6 ? 2 : 0)
                    || !owned(event, index) || !completeBeamedAttack(note, event)
                    || !(event.get("writtenPlacement") instanceof ScoreNoteTiming.WrittenPlacement p)
                    || p.onsetBeats() != onset
                    || !(event.get("startBeat") instanceof Number beat) || beat.doubleValue() != start + onset)
                return;
            float x = (measure.left() + note.positionInMeasure() * (measure.right() - measure.left())) * w;
            owners.add(new Existing(index, note, x, note.pageY() * h, i));
        }
        var a = followingBeam(labels, raw, w, h, measure, owners);
        var b = followingBeam(labels, prepared, w, h, measure, owners);
        if (a.size() != 5 || b.size() != 5) return;
        for (int i = 0; i < a.size(); i++)
            if (!sameHead(a.get(i), b.get(i))) return;

        for (int i = 1; i < owners.size(); i++)
            assignSixteenth(events.get(owners.get(i).owner), start, i + 3);

        var torn = owners.get(3);
        if (tornZeroOwns(labels, raw, w, h, measure, torn, a.get(3))
                && tornZeroOwns(labels, prepared, w, h, measure, torn, b.get(3)))
            recoverNaturalPitch(events.get(torn.owner), torn.note, key);
    }

    private static ScorePageInterpretation restoreInteriorDiamond(ScorePageInterpretation score,
            List<Map<String, Object>> events, int page, int bar, double start, int key, List<Integer> row,
            byte[] labels, byte[] raw, byte[] prepared, int w, int h) {
        if (row.size() < 4) return score;
        var ordered = row.stream().sorted(Comparator.comparingDouble(i ->
                score.notes().get(i).positionInMeasure())).toList();
        for (int i = 0; i + 4 <= ordered.size(); i++) {
            var recovered = recoverClosedBeamPrefix(score, events, page, bar, start, key,
                    ordered.subList(i, i + 4), labels, raw, prepared, w, h);
            if (recovered != score) return recovered;
        }
        return score;
    }

    private static ScorePageInterpretation recoverClosedBeamPrefix(ScorePageInterpretation score,
            List<Map<String, Object>> events, int page, int bar, double start, int key, List<Integer> row,
            byte[] labels, byte[] raw, byte[] prepared, int w, int h) {
        var prior = events.get(row.get(0)).get("writtenPlacement");
        if (!(prior instanceof ScoreNoteTiming.WrittenPlacement placement)) return score;
        double firstBeat = placement.onsetBeats();
        int missingSlot = (int) Math.round(firstBeat * 4) + 1;
        if ((missingSlot - 1) * .25 != firstBeat || missingSlot < 1 || missingSlot + 3 >= 16)
            return score;
        var measure = score.measures().get(bar);
        var retained = new ArrayList<Existing>();
        for (int i = 0; i < row.size(); i++) {
            int index = row.get(i);
            var note = score.notes().get(index);
            var event = events.get(index);
            double onset = firstBeat + (i == 0 ? 0 : (i + 1) * .25);
            if (!plain(note) || note.octaveShift() != (i == 0 || i == 3 ? 2 : 0)
                    || !owned(event, index) || !completeBeamedAttack(note, event)
                    || !(event.get("writtenPlacement") instanceof ScoreNoteTiming.WrittenPlacement p)
                    || p.onsetBeats() != onset)
                return score;
            float x = (measure.left() + note.positionInMeasure() * (measure.right() - measure.left())) * w;
            retained.add(new Existing(index, note, x, note.pageY() * h, i));
        }
        var a = interiorDiamond(labels, raw, w, h, measure, retained);
        var b = interiorDiamond(labels, prepared, w, h, measure, retained);
        if (a == null || b == null || !sameHead(a, b)) return score;
        int index = score.notes().size();
        float x = (a.x + b.x) * .5f, y = (a.y + b.y) * .5f;
        var missing = new ScoreNoteEvent(bar, (x / w - measure.left()) / (measure.right() - measure.left()),
                a.step, 0, 1, y / h, false, 0, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                0, 1, 0, 0, ScoreNoteEvent.CLEF_TREBLE, false, 0, false, 0, 0, 1, -a.shaft.direction());
        var event = new LinkedHashMap<String, Object>();
        event.put("measureIndex", bar);
        event.put("staffIndex", 0);
        event.put("staffCount", 1);
        event.put("clefInferred", false);
        event.put("durationFallback", false);
        event.put("tiedFromPrevious", false);
        event.put("x", x);
        event.put("y", y);
        event.put("sourceNoteIndex", index);
        if (!recoverNaturalPitch(event, missing, key)) return score;
        assignSixteenth(event, start, missingSlot);
        var source = score.beamSource();
        var origins = new ArrayList<>(source.noteOrigins());
        if (origins.size() != index) return score;
        var peers = retained.subList(1, 4);
        if (peers.stream().anyMatch(owner -> origins.get(owner.owner).isPresent())) return score;
        int last = java.util.stream.Stream.concat(origins.stream().flatMap(java.util.Optional::stream),
                java.util.stream.Stream.concat(source.groups().stream().flatMap(group -> group.columns().stream()),
                        source.detachedColumns().stream()).flatMap(column -> column.members().stream()))
                .filter(anchor -> anchor.pageIndex() == page)
                .mapToInt(ScoreBeamSource.Anchor::noteIndex).max().orElse(-1);
        if (last > Integer.MAX_VALUE - 4) return score;
        var begin = new ScoreBeamSource.Anchor(page, last + 1);
        origins.add(java.util.Optional.of(begin));
        var columns = new ArrayList<ScoreBeamSource.Column>();
        columns.add(new ScoreBeamSource.Column(List.of(begin)));
        for (int i = 0; i < peers.size(); i++) {
            var next = new ScoreBeamSource.Anchor(page, last + 2 + i);
            origins.set(peers.get(i).owner, java.util.Optional.of(next));
            columns.add(new ScoreBeamSource.Column(List.of(next)));
        }
        var groups = new ArrayList<>(source.groups());
        groups.add(new ScoreBeamSource.Group("recovered-harmonic-beam:" + page + ":" + begin.noteIndex(),
                columns, List.of(3, 3, 3), List.of()));
        var originsMap = new ArrayList<>(IntStream.range(0, index).boxed().toList());
        originsMap.add(-1);
        var notes = new ArrayList<>(score.notes());
        notes.add(missing);
        events.add(event);
        return score.withNotes(notes, originsMap).withBeamSource(new ScoreBeamSource(groups, source.detachedColumns(), origins))
                .withClockContextSource(score.clockContextSource().withNoteCount(notes.size()));
    }

    private static Head interiorDiamond(byte[] labels, byte[] ink, int w, int h, MeasureRegion measure,
            List<Existing> row) {
        var staff = staff(ink, w, h, measure);
        if (staff == null) return null;
        var prior = row.get(0);
        var first = row.get(1);
        var last = row.get(3);
        float gap = staff.gap;
        if (first.note.stemDirection() != -1 || last.note.stemDirection() != -1
                || first.x - prior.x < 3.6f * gap || first.x - prior.x > 6.5f * gap) return null;
        var missing = zeroes(ink, w, h, measure, staff).stream()
                .filter(z -> !z.openFoot && z.x - prior.x > 1.65f * gap && z.x - prior.x < 3.65f * gap
                        && first.x - z.x > 1.65f * gap && first.x - z.x < 3.65f * gap)
                .toList();
        if (missing.size() != 1) return null;
        var choices = readDiamond(labels, ink, w, h, staff, missing.get(0), -1,
                new PrintedBeamShafts.Budget(1_950_000)).stream().filter(Head::ruledDiamond).toList();
        if (choices.size() != 1) return null;
        var head = choices.get(0);
        var previous = stopped(labels, ink, w, h, staff, prior);
        if (previous == null || WrappedEighthTriplets.matchesBeamRails(ink, w, h, previous.shaft, head.shaft, gap, 2))
            return null;
        var shaft = head.shaft;
        for (var owner : row.subList(1, 4)) {
            if (owner.note.stemDirection() != -1) return null;
            var budget = new PrintedBeamShafts.Budget(150_000);
            var found = PrintedBeamShafts.at(ink, w, h, owner.x, owner.y, gap, budget);
            if (found.isEmpty())
                found = PrintedBeamShafts.at(ink, w, h, owner.x + .30f * gap, owner.y, gap, budget);
            if (found.size() != 1 || found.get(0).direction() != 1
                    || !WrappedEighthTriplets.matchesBeamRails(ink, w, h, shaft, found.get(0), gap, 2))
                return null;
            shaft = found.get(0);
        }
        return head;
    }

    static List<Head> followingBeam(byte[] labels, byte[] ink, int w, int h,
            MeasureRegion measure, List<Existing> owners) {
        var staff = staff(ink, w, h, measure);
        if (staff == null || owners.size() != 5) return List.of();
        var first = owners.get(1);
        var second = owners.get(2);
        var third = owners.get(3);
        var end = owners.get(4);
        var previous = stopped(labels, ink, w, h, staff, owners.get(0));
        var a = decodedTouch(labels, ink, w, h, staff, first.note, first.x, first.y);
        var b = decodedTouch(labels, ink, w, h, staff, second.note, second.x, second.y);
        var shafts = PrintedBeamShafts.at(ink, w, h, third.x, third.y, staff.gap,
                new PrintedBeamShafts.Budget(160_000));
        var d = stopped(labels, ink, w, h, staff, end);
        if (previous == null || a == null || b == null || d == null || shafts.size() != 1
                || shafts.get(0).direction() != -third.note.stemDirection()) return List.of();
        var c = new Head(third.x, third.y, third.note.staffStep(), shafts.get(0), false);
        var result = List.of(previous, a, b, c, d);
        for (int i = 1; i < result.size(); i++) {
            var left = result.get(i - 1);
            var right = result.get(i);
            float distance = right.x - left.x;
            if (distance < staff.gap * 1.65f || distance > staff.gap * 3.65f
                    || WrappedEighthTriplets.matchesBeamRails(ink, w, h, left.shaft, right.shaft,
                            staff.gap, 2) != (i > 1)) return List.of();
        }
        return result;
    }

    static boolean tornZeroOwns(byte[] labels, byte[] ink, int w, int h, MeasureRegion measure,
            Existing owner, Head head) {
        var staff = staff(ink, w, h, measure);
        if (staff == null) return false;
        float gap = staff.gap;
        int left = Math.round(owner.x - gap * .83f), right = Math.round(owner.x + gap * .83f);
        int top = Math.round(staff.floor + gap * 1.85f), bottom = Math.round(staff.floor + gap * 5.5f);
        if (left < 0 || right >= w || top < 0 || bottom >= h) return false;
        var components = RawNumeralComponents.capture(ink, w, h, left, top, right, bottom,
                165, () -> {}, () -> {});
        var zeroes = new ArrayList<Zero>();
        for (var c : components.components()) {
            float x = (c.left + c.right) * .5f;
            if (c.left == left || c.right == right || c.top == top || c.bottom == bottom
                    || Math.abs(x - owner.x) > gap * .27f || !lowerTornRing(ink, w, c, gap)) continue;
            zeroes.add(new Zero(x, (c.top + c.bottom) * .5f, true));
        }
        if (zeroes.size() != 1) return false;
        var confirmed = readDiamond(labels, ink, w, h, staff, zeroes.get(0), owner.note.stemDirection(),
                new PrintedBeamShafts.Budget(1_950_000));
        return confirmed.stream().filter(candidate -> candidate.step == head.step && Math.abs(candidate.x - head.x) < gap * .4f
                && Math.abs(candidate.y - head.y) < gap * .34f
                && Math.abs(candidate.shaft.endY() - head.shaft.endY()) <= 2).count() == 1;
    }

    /** A broken lower joint leaves a rounded whole crown, long counter and a short, one-sided foot. */
    private static boolean lowerTornRing(byte[] ink, int w, RawNumeralComponents.Component c, float gap) {
        int width = c.right - c.left + 1, height = c.bottom - c.top + 1;
        if (width < gap * .75f || width > gap * 1.2f || height < gap || height > gap * 1.48f
                || c.size() < width * height * .48f || c.size() > width * height * .8f) return false;
        int crown = 0, pairs = 0, foot = 0, side = 0;
        for (int row = 0; row < height; row++) {
            int runs = 0, first = -1, last = -1, leftEnd = -1, rightStart = -1;
            boolean dark = false;
            for (int col = 0; col < width; col++) {
                boolean current = (ink[(c.top + row) * w + c.left + col] & 255) <= 165;
                if (current && !dark) {
                    runs++;
                    if (runs == 2) {
                        leftEnd = last;
                        rightStart = col;
                    }
                }
                if (current) {
                    if (first < 0) first = col;
                    last = col;
                }
                dark = current;
            }
            if (runs > 2) return false;
            if (row < height * .24f && runs == 1 && last - first + 1 >= width * .42f) crown++;
            if (row >= height * .24f && row < height * .76f && runs == 2
                    && leftEnd - first + 1 >= width * .22f && last - rightStart + 1 >= width * .22f
                    && rightStart - leftEnd - 1 >= width * .15f
                    && rightStart - leftEnd - 1 <= width * .45f) pairs++;
            if (row >= height * .76f && runs == 1 && last - first + 1 < width * .66f) {
                int next = first + last < width - 1 ? -1 : 1;
                if (side != 0 && next != side) return false;
                side = next;
                foot++;
            }
        }
        return crown >= 3 && pairs >= height * .46f && foot >= 2;
    }

    private static boolean owned(Map<String, Object> event, int index) {
        return event.get("sourceNoteIndex") instanceof Number owner && owner.intValue() == index
                && !Boolean.TRUE.equals(event.get("durationFallback"));
    }

    private static boolean recoverNaturalPitch(Map<String, Object> event, ScoreNoteEvent note, int key) {
        int written = ScoreTiePitchGuard.writtenMidi(note.diatonicPitchIdentity(), note.writtenAccidental(), key);
        var tuning = OpenStringHarmonics.sounding(written);
        if (tuning == null || event.containsKey("harmonicTouchMidi")
                || event.get("midi") instanceof Number midi && midi.intValue() != written) return false;
        event.put("midi", tuning.sounding());
        event.put("writtenMidi", written);
        event.put("harmonicTouchMidi", written);
        event.put("openStringMidi", tuning.open());
        event.put("beamedOpenStringHarmonic", true);
        return true;
    }

    private static void assignSixteenth(Map<String, Object> event, double start, int slot) {
        double onset = slot * .25;
        event.put("startBeat", start + onset);
        event.put("durationBeats", .25);
        event.put("writtenPlacement", new ScoreNoteTiming.WrittenPlacement(onset, .25, -1, -1, false, 0));
    }

    static List<Head> openingBeam(byte[] labels, byte[] ink, int w, int h,
            MeasureRegion bar, List<Existing> owners) {
        var staff = staff(ink, w, h, bar);
        if (staff == null || owners.size() != 4) return List.of();
        var first = owners.get(0);
        var second = owners.get(1);
        float gap = staff.gap;
        var zeros = zeroes(ink, w, h, bar, staff).stream()
                .filter(zero -> first.x - zero.x > gap * 1.65f && first.x - zero.x < gap * 3.65f).toList();
        if (zeros.size() != 1) return List.of();
        var missing = readDiamond(labels, ink, w, h, staff, zeros.get(0), first.note.stemDirection(),
                new PrintedBeamShafts.Budget(1_950_000));
        if (missing.size() != 1 || missing.get(0).x - bar.left() * w < gap * .92f) return List.of();
        var a = decodedTouch(labels, ink, w, h, staff, first.note, first.x, first.y);
        var b = decodedTouch(labels, ink, w, h, staff, second.note, second.x, second.y);
        var c = stopped(labels, ink, w, h, staff, owners.get(2));
        var after = owners.get(3);
        var d = decodedTouch(labels, ink, w, h, staff, after.note, after.x, after.y);
        if (a == null || b == null || c == null || d == null
                || WrappedEighthTriplets.matchesBeamRails(ink, w, h, c.shaft, d.shaft, gap, 2))
            return List.of();
        var result = List.of(missing.get(0), a, b, c);
        for (int i = 1; i < result.size(); i++) {
            var prev = result.get(i - 1);
            var next = result.get(i);
            float distance = next.x - prev.x;
            if (distance < gap * 1.65f || distance > gap * 3.65f
                    || !WrappedEighthTriplets.matchesBeamRails(ink, w, h, prev.shaft, next.shaft, gap, 2))
                return List.of();
        }
        return result;
    }

    private static boolean sameHead(Head a, Head b) {
        return a.step == b.step && Math.abs(a.x - b.x) <= 2 && Math.abs(a.y - b.y) <= 2
                && a.shaft.direction() == b.shaft.direction() && Math.abs(a.shaft.endY() - b.shaft.endY()) <= 2;
    }

    private static ScoreBeamSource extendOpeningBeam(ScoreBeamSource source, int page, int missing,
            int grace, int principal, int stop) {
        var origins = new ArrayList<>(source.noteOrigins());
        if (missing != origins.size() || origins.get(grace).isPresent()
                || origins.get(principal).isEmpty() || origins.get(stop).isEmpty()) return null;
        var principalAnchor = origins.get(principal).orElseThrow();
        var stopAnchor = origins.get(stop).orElseThrow();
        var groups = new ArrayList<>(source.groups());
        var oldColumns = List.of(new ScoreBeamSource.Column(List.of(principalAnchor)),
                new ScoreBeamSource.Column(List.of(stopAnchor)));
        int matched = -1;
        for (int i = 0; i < groups.size(); i++) {
            var group = groups.get(i);
            if (group.columns().equals(oldColumns) && group.bridges().equals(List.of(3)) && group.hooks().isEmpty()) {
                if (matched >= 0) return null;
                matched = i;
            }
        }
        if (matched < 0) return null;
        var occupied = new HashSet<ScoreBeamSource.Anchor>();
        for (var origin : origins) origin.ifPresent(occupied::add);
        for (var group : source.groups())
            for (var column : group.columns()) occupied.addAll(column.members());
        for (var column : source.detachedColumns()) occupied.addAll(column.members());
        int latest = occupied.stream().filter(anchor -> anchor.pageIndex() == page)
                .mapToInt(ScoreBeamSource.Anchor::noteIndex).max().orElse(-1);
        if (latest > Integer.MAX_VALUE - 2) return null;
        var missingAnchor = new ScoreBeamSource.Anchor(page, latest + 1);
        var graceAnchor = new ScoreBeamSource.Anchor(page, latest + 2);
        origins.set(grace, Optional.of(graceAnchor));
        origins.add(Optional.of(missingAnchor));
        var columns = new ArrayList<>(List.of(new ScoreBeamSource.Column(List.of(missingAnchor)),
                new ScoreBeamSource.Column(List.of(graceAnchor))));
        columns.addAll(oldColumns);
        groups.set(matched, new ScoreBeamSource.Group(groups.get(matched).id(), columns,
                List.of(3, 3, 3), List.of()));
        return new ScoreBeamSource(groups, source.detachedColumns(), origins);
    }

    /** Retain the sounding role of independently proved, already decoded touch heads. */
    static void retainDecodedNaturals(ScorePageInterpretation score,List<Map<String,Object>> events,
            int bar,int key,List<Integer> row,byte[] labels,byte[] raw,byte[] normalized,int w,int h) {
        if (row.size()<6 || row.stream().filter(i->score.notes().get(i).octaveShift()==2).count()<3)
            return;
        var geometry=score.measures().get(bar);
        var a=staff(raw,w,h,geometry);
        var b=staff(normalized,w,h,geometry);
        if(a==null || b==null || Math.abs(a.gap-b.gap)>.8f) return;
        var roles=new LinkedHashMap<Integer,OpenStringHarmonics.Pitch>();
        int stopped=0;
        for(int index:row) {
            var n=score.notes().get(index);
            var e=events.get(index);
            if(n.kind()!=ScoreNoteEvent.Kind.PITCHED || n.staffIndex()!=0 || n.staffCount()!=1
                    || n.clefBottomDiatonic()!=ScoreNoteEvent.CLEF_TREBLE || n.stemDirection()==0
                    || n.visualSize()!=ScoreNoteEvent.VisualSize.FULL || n.beamCount()<1 || n.beamCount()>2
                    || n.writtenAccidental()!=ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tupletDivisor()!=1
                    || n.harmonicSemitones()!=0 || n.openStringTouch()!=null || n.tiedFromPrevious()
                    || n.boundaryTies()!=0 || !(e.get("sourceNoteIndex") instanceof Number owner)
                    || owner.intValue()!=index || !(e.get("midi") instanceof Number pitch)
                    || e.containsKey("harmonicTouchMidi")) continue;
            int written=ScoreTiePitchGuard.writtenMidi(n.diatonicPitchIdentity(),n.writtenAccidental(),key);
            float x=(geometry.left()+n.positionInMeasure()*(geometry.right()-geometry.left()))*w;
            float y=n.pageY()*h;
            if(n.octaveShift()==2 && pitch.intValue()==written+24) {
                var existing=new Existing(index,n,x,y,-1);
                var first=stopped(labels,raw,w,h,a,existing);
                var last=stopped(labels,normalized,w,h,b,existing);
                if(first!=null && last!=null && first.shaft.direction()==last.shaft.direction()
                        && Math.abs(first.shaft.endY()-last.shaft.endY())<=2) stopped++;
            } else if (n.octaveShift() == 0 && pitch.intValue() == written
                    && completeBeamedAttack(n, e)) {
                var role=OpenStringHarmonics.sounding(written);
                if(role==null) continue;
                var first=decodedTouch(labels,raw,w,h,a,n,x,y);
                var last=decodedTouch(labels,normalized,w,h,b,n,x,y);
                if(first!=null && last!=null && Math.abs(first.x-last.x)<=2 && Math.abs(first.y-last.y)<=2
                        && Math.abs(first.shaft.endY()-last.shaft.endY())<=2) roles.put(index,role);
            }
        }
        if(stopped<3 || roles.size()<3) return;
        for(var update:roles.entrySet()) {
            var event=events.get(update.getKey());
            var role=update.getValue();
            int touch=((Number)event.get("midi")).intValue();
            event.put("midi",role.sounding());
            event.put("writtenMidi",touch);
            event.put("harmonicTouchMidi",touch);
            event.put("openStringMidi",role.open());
            event.put("beamedOpenStringHarmonic",true);
        }
    }

    private static boolean completeBeamedAttack(ScoreNoteEvent note, Map<String, Object> event) {
        double expectedDuration = note.beamCount() == 2 ? .25 : .5;
        return note.unbeamedDurationBeats() == 0 && note.augmentationDots() == 0
                && !note.crossStaffBeam() && !Boolean.TRUE.equals(event.get("tiedFromPrevious"))
                && !Boolean.TRUE.equals(event.get("durationFallback"))
                && !event.containsKey("tupletActualNotes")
                && event.get("durationBeats") instanceof Number duration
                && duration.doubleValue() == expectedDuration
                && event.get("writtenPlacement") instanceof ScoreNoteTiming.WrittenPlacement placement
                && placement.principalIndex() == -1 && placement.durationBeats() == expectedDuration;
    }

    private static Head decodedTouch(byte[] labels,byte[] ink,int w,int h,Staff staff,
            ScoreNoteEvent note,float x,float y) {
        float g=staff.gap;
        int left=Math.round(x-g*.94f),right=Math.round(x+g*.94f);
        int top=Math.round(staff.floor+g*1.15f),bottom=Math.round(staff.floor+g*6.5f);
        if(left<0 || right>=w || top<0 || bottom>=h) return null;
        var box=new NaturalHarmonicRingProof.Box(left,top,right,bottom);
        Zero zero=null;
        var budget=new NaturalHarmonicRingProof.Budget(1_200_000,1_200_000);
        for(int cutoff:new int[]{135,155,175,195}) {
            for(var ring:NaturalHarmonicRingProof.rings(ink,w,h,box,cutoff,Math.round(g*.52f),
                    Math.round(g*1.64f),1.75f,budget)) {
                if(Math.abs(ring.centerX()-x)>g*.38f || ring.counterPixels()<g*g*.10f
                        || ring.bounds().height()<=ring.bounds().width()) continue;
                if(zero!=null && (Math.abs(ring.centerX()-zero.x)>3 || Math.abs(ring.centerY()-zero.y)>3))
                    return null;
                if(zero==null) zero=new Zero(ring.centerX(),ring.centerY(),false);
            }
        }
        if(zero==null) return null;
        var heads=readDiamond(labels,ink,w,h,staff,zero,note.stemDirection(),new PrintedBeamShafts.Budget(1_950_000));
        var owners=heads.stream().filter(p->p.step==note.staffStep() && Math.abs(p.x-x)<g*.40f
                && Math.abs(p.y-y)<g*.34f).toList();
        return owners.size()==1?owners.get(0):null;
    }

    private static List<Existing> existing(ScorePageInterpretation score, List<Map<String,Object>> events,
            MeasureRegion bar, List<Integer> row, double start, int w, int h) {
        var result=new ArrayList<Existing>();
        var slots=new HashSet<Integer>();
        for(int owner:row) {
            var n=score.notes().get(owner);
            var e=events.get(owner);
            if (!plain(n) || !(e.get("sourceNoteIndex") instanceof Number id)
                    || id.intValue()!=owner || !(e.get("startBeat") instanceof Number onset)
                    || !(e.get("durationBeats") instanceof Number duration) || duration.doubleValue()!=.25
                    || !(e.get("writtenPlacement") instanceof ScoreNoteTiming.WrittenPlacement p)
                    || p.grace() || p.durationBeats()!=.25
                    || Math.abs(p.onsetBeats()-(onset.doubleValue()-start))>1e-6
                    || score.beamSource().noteOrigins().get(owner).isPresent()) return List.of();
            int slot=(int)Math.rint(p.onsetBeats()*4);
            if (slot<0 || slot>13 || Math.abs(p.onsetBeats()-slot*.25)>1e-6 || !slots.add(slot))
                return List.of();
            float x=(bar.left()+n.positionInMeasure()*(bar.right()-bar.left()))*w;
            result.add(new Existing(owner,n,x,n.pageY()*h,slot));
        }
        if (result.stream().filter(a->a.note.octaveShift()==2).count()!=3) return List.of();
        result.sort(Comparator.comparingDouble(Existing::x));
        return result;
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.kind()==ScoreNoteEvent.Kind.PITCHED && n.staffIndex()==0 && n.staffCount()==1
                && n.clefBottomDiatonic()==ScoreNoteEvent.CLEF_TREBLE
                && n.visualSize()==ScoreNoteEvent.VisualSize.FULL && n.beamCount()==2
                && n.unbeamedDurationBeats()==0 && n.augmentationDots()==0
                && n.stemDirection()!=0 && n.tupletDivisor()==1 && !n.crossStaffBeam()
                && n.tupletNormalNotes()==1 && n.writtenAccidental()==ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && n.harmonicSemitones()==0 && n.openStringTouch()==null
                && !n.tiedFromPrevious() && n.boundaryTies()==0 && n.articulations()==0
                && n.leadingRestBeats()==0 && n.followingRestBeats()==0;
    }

    static List<Attack> prove(byte[] labels, byte[] ink, int w, int h, MeasureRegion bar,
            List<Existing> existing) {
        var staff=staff(ink,w,h,bar);
        if (staff==null) return List.of();
        var stops=existing.stream().filter(a->a.note.octaveShift()==2).toList();
        if (stops.size()!=3 || stops.get(0).note.stemDirection()!=1
                || stops.get(1).note.stemDirection()!=-1 || stops.get(2).note.stemDirection()!=1)
            return List.of();
        var zeros=zeroes(ink,w,h,bar,staff);
        if (zeros.size()!=12 || zeros.stream().filter(Zero::openFoot).count()>1) return List.of();
        var result=new ArrayList<Attack>(15);
        var used=new HashSet<Integer>();
        float gap=staff.gap;
        for (int group=0;group<4;group++) {
            var stop=group<3?stops.get(group):null;
            int direction=stop==null?1:stop.note.stemDirection();
            for (var z:zeros.subList(group*3,group*3+3)) {
                var nearby=existing.stream().filter(e->e.note.octaveShift()==0
                        && Math.abs(e.x-z.x)<gap*.40f).toList();
                if (nearby.size()>1 || stop!=null && z.x>=stop.x-gap*.9f) return List.of();
                var owner=nearby.isEmpty()?null:nearby.get(0);
                var choices=readDiamond(labels,ink,w,h,staff,z,direction,
                        new PrintedBeamShafts.Budget(1_950_000));
                if (owner!=null) {
                    if (!used.add(owner.owner)) return List.of();
                    choices=choices.stream().filter(a->a.step==owner.note.staffStep()
                            && Math.abs(a.y-owner.y)<gap*.32f).toList();
                } else if (choices.size()>1) {
                    choices=choices.stream().filter(Head::ruledDiamond).toList();
                }
                if (choices.size()!=1) return List.of();
                result.add(new Attack(choices.get(0),owner,false));
            }
            if (stop!=null) {
                var shaft=stopped(labels,ink,w,h,staff,stop);
                if (shaft==null || !used.add(stop.owner)) return List.of();
                result.add(new Attack(shaft,stop,true));
            }
        }
        if (used.size()!=existing.size()) return List.of();
        return closedRails(ink,w,h,bar,staff,result)?result:List.of();
    }

    private static Head stopped(byte[] labels, byte[] ink, int w, int h, Staff staff,
            Existing base) {
        var local=staff.track.at(base.x);
        float gap=local[1], touch=local[0]-(base.note.staffStep()+3)*gap*.5f;
        int direction=base.note.stemDirection();
        var budget=new PrintedBeamShafts.Budget(160_000);
        var found=PrintedBeamShafts.at(ink,w,h,base.x,base.y,gap,budget);
        if (found.size()!=1 || found.get(0).direction()!=-direction) return null;
        var shaft=found.get(0);
        if (!diamond(labels,ink,w,h,base.x,touch,gap,shaft,direction)
                && !ArtificialHarmonics.symbolDiamond(labels,ink,w,h,base.x,touch,gap)) return null;
        int axis=(shaft.left()+shaft.right())/2;
        for (int y=Math.round(touch);y<=Math.round(base.y);y++)
            if (y<0 || y>=h || (ink[y*w+axis]&255)>=185) return null;
        int rx=Math.round(gap*.27f), ry=Math.round(gap*.18f), x=Math.round(base.x), y=Math.round(base.y);
        if (x-rx<0 || x+rx>=w || y-ry<0 || y+ry>=h) return null;
        int dark=0;
        for (int j=y-ry;j<=y+ry;j++)
            for (int i=x-rx;i<=x+rx;i++)
                if ((ink[j*w+i]&255)<155) dark++;
        return dark>=(2*rx+1)*(2*ry+1)*.75f
                ?new Head(base.x,base.y,base.note.staffStep(),shaft,false):null;
    }

    private static boolean closedRails(byte[] gray,int w,int h,MeasureRegion bar,Staff staff,
            List<Attack> row) {
        float g=staff.gap;
        float right=bar.right()*w;
        var local=staff.track.at(right-1.25f*g);
        var rules=new PlayingTechniqueDetector.Staff(local[0]-4*local[1],local[0],local[1],0,1);
        if (PrintedCadenceDurations.boundaryColumn(gray,w,rules,right,true,false)<0
                || row.get(0).head.x-bar.left()*w<g*.92f
                || right-row.get(row.size() - 1).head.x<g*1.82f
                || right-row.get(row.size() - 1).head.x>g*3.8f) return false;
        for (int i=0;i<row.size();i++) {
            var next=row.get(i);
            if (next.existing!=null && next.existing.slot!=i) return false;
            if (i==0) continue;
            var a=row.get(i-1).head;
            var b=next.head;
            float space=b.x-a.x;
            if (space<g*1.65f || space>g*3.65f) return false;
            if (i==4 || i==8) {
                if (a.shaft.direction()==b.shaft.direction()
                        || Math.abs(a.shaft.endY()-b.shaft.endY())<g*4) return false;
            } else if (!WrappedEighthTriplets.matchesBeamRails(
                    gray,w,h,a.shaft,b.shaft,g,i==12?0:i==14?1:2)) return false;
        }
        return true;
    }

    private static boolean samePrint(List<Attack> a,List<Attack> b) {
        for (int i=0;i<a.size();i++) {
            var x=a.get(i);var y=b.get(i);
            if (x.existing!=y.existing || x.stopped!=y.stopped || x.head.step!=y.head.step
                    || Math.abs(x.head.x-y.head.x)>2 || Math.abs(x.head.y-y.head.y)>2
                    || x.head.shaft.direction()!=y.head.shaft.direction()
                    || Math.abs(x.head.shaft.endY()-y.head.shaft.endY())>2) return false;
        }
        return true;
    }

    private static ScorePageInterpretation retain(ScorePageInterpretation score,
            List<Map<String,Object>> events,int page,int bar,MeasureRegion region,int w,int h,
            double start,int key,List<Attack> raw,List<Attack> normalized) {
        var notes=new ArrayList<>(score.notes());
        var changed=new LinkedHashMap<Integer,Map<String,Object>>();
        var indices=new ArrayList<>(IntStream.range(0,notes.size()).boxed().toList());
        var owners=new ArrayList<Integer>(15);
        for(int slot=0;slot<15;slot++) {
            var a=raw.get(slot);
            int step=a.head.step, diatonic=ScoreNoteEvent.CLEF_TREBLE+step;
            int written=ScoreTiePitchGuard.writtenMidi(diatonic,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,key);
            int owner=a.existing==null?notes.size():a.existing.owner;
            double duration=slot==14?.5:.25, onset=start+slot*.25;
            Map<String,Object> event=a.existing==null?new LinkedHashMap<>()
                    :new LinkedHashMap<>(events.get(owner));
            if (a.stopped) {
                int touch=written+5;
                // The score gives the stopped pitch and the shared, two-octave harmonic role.
                // Its touching pitch is the perfect fourth on that same string.
                if(Math.abs(ScoreTiePitchGuard.writtenMidi(
                            diatonic+3,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,key)-touch)>1
                        || !Integer.valueOf(written+24).equals(event.get("midi")))
                    return score;
                notes.set(owner,a.existing.note.withOctaveShift(0).withHarmonicSemitones(24));
                event.remove("octaveShift");
                event.put("writtenMidi",written);
                event.put("harmonicTouchMidi",touch);
                event.put("artificialHarmonicFourth",true);
                event.put("beamedArtificialHarmonicFourth",true);
            } else {
                var pitch=OpenStringHarmonics.sounding(written);
                if(pitch==null) return score;
                if(a.existing==null) {
                    float x=(a.head.x+normalized.get(slot).head.x)*.5f;
                    float y=(a.head.y+normalized.get(slot).head.y)*.5f;
                    var note=new ScoreNoteEvent(bar,(x/w-region.left())/(region.right()-region.left()),
                            step,0,1,y/h,false,0,slot==14?1:2,ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                            0,1,0,0,ScoreNoteEvent.CLEF_TREBLE,false,0,false,0,0,1,-a.head.shaft.direction());
                    notes.add(note);
                    indices.add(-1);
                    event.put("measureIndex",bar);
                    event.put("staffIndex",0);
                    event.put("staffCount",1);
                    event.put("sourceNoteIndex",owner);
                    event.put("x",x);
                    event.put("y",y);
                    event.put("clefInferred",false);
                    event.put("durationFallback",false);
                    event.put("tiedFromPrevious",false);
                    event.put("startBeat",onset);
                    event.put("durationBeats",duration);
                    event.put("writtenPlacement",new ScoreNoteTiming.WrittenPlacement(
                            slot*.25,duration,-1,-1,false,0));
                }
                event.put("midi",pitch.sounding());
                event.put("writtenMidi",written);
                event.put("harmonicTouchMidi",written);
                event.put("openStringMidi",pitch.open());
                event.put("beamedOpenStringHarmonic",true);
            }
            owners.add(owner);
            changed.put(owner,event);
        }
        var edited=score.withNotes(notes,indices)
                .withClockContextSource(score.clockContextSource().withNoteCount(notes.size()));
        var beams=beams(edited.beamSource(),owners,page);
        if (beams==null) return score;
        for(var update:changed.entrySet()) {
            int owner=update.getKey();
            if(owner==events.size()) events.add(update.getValue());
            else events.set(owner,update.getValue());
        }
        return edited.withBeamSource(beams);
    }

    private static ScoreBeamSource beams(ScoreBeamSource old,List<Integer> owners,int page) {
        var origins=new ArrayList<>(old.noteOrigins());
        var unavailable=new HashSet<ScoreBeamSource.Anchor>();
        for(var o:origins)o.ifPresent(unavailable::add);
        for(var g:old.groups())for(var c:g.columns())unavailable.addAll(c.members());
        for(var c:old.detachedColumns())unavailable.addAll(c.members());
        var groups=new ArrayList<>(old.groups());
        for(int first:new int[]{0,4,8,12}) {
            var columns=new ArrayList<ScoreBeamSource.Column>();
            for(int i=first;i<Math.min(first+4,owners.size());i++) {
                int owner=owners.get(i);
                var anchor=new ScoreBeamSource.Anchor(page,owner);
                if(origins.get(owner).isPresent() || !unavailable.add(anchor))return null;
                origins.set(owner,Optional.of(anchor));
                columns.add(new ScoreBeamSource.Column(List.of(anchor)));
            }
            String id="closed-open-beams:"+page+":"+owners.get(first);
            if(groups.stream().anyMatch(g->g.id().equals(id)))return null;
            groups.add(new ScoreBeamSource.Group(id,columns,first==12?List.of(3,1):List.of(3,3,3),List.of()));
        }
        return new ScoreBeamSource(groups,old.detachedColumns(),origins);
    }

    static Staff staff(byte[] gray, int w, int h, MeasureRegion bar) {
        float gap = (bar.bottom() - bar.top()) * h / 8.2f;
        if (gap < 10 || gap > 24) return null;
        float floor = bar.bottom() * h - 2.1f * gap;
        var track = StaffPitchTrack.forPrintedSlurs(gray, w, h, floor - gap * 4, floor, gap);
        if (track == null) return null;
        var center = track.at((bar.left() + bar.right()) * w * .5f);
        return new Staff(track, center[1], center[0]);
    }

    static List<Zero> zeroes(byte[] gray, int w, int h, MeasureRegion bar, Staff staff) {
        float gap = staff.gap;
        int left = Math.round(bar.left() * w), right = Math.round(bar.right() * w);
        int top = Math.round(staff.floor + gap), bottom = Math.round(staff.floor + 6.1f * gap);
        if (right-left < 30*gap || right-left > 42*gap || top < 0 || bottom >= h) return List.of();
        int reach = Math.round(gap * 1.1f), strip = Math.round(gap * 3.7f);
        var zeros = new ArrayList<Zero>();
        var budget = new NaturalHarmonicRingProof.Budget(5_000_000, 13_000_000);
        for (int x = left; x < right; x += strip) {
            int next = Math.min(right, x + strip);
            var box = new NaturalHarmonicRingProof.Box(
                    Math.max(0, x-reach), top, Math.min(w-1, next+reach), bottom);
            for (int cutoff : new int[] {150, 175, 195, 215}) {
                for (var ring : NaturalHarmonicRingProof.rings(gray,w,h,box,cutoff,
                        Math.round(.57f*gap),Math.round(1.56f*gap),1.70f,budget)) {
                    if (ring.centerX() < x || ring.centerX() >= next
                            || ring.counterPixels() < gap*gap*.16f
                            || ring.bounds().height() < ring.bounds().width() + 1) continue;
                    var old = zeros.stream().anyMatch(z -> Math.abs(z.x-ring.centerX()) < gap*.28f
                            && Math.abs(z.y-ring.centerY()) < gap*.30f);
                    if (!old) zeros.add(new Zero(ring.centerX(),ring.centerY(),false));
                }
            }
            var components = RawNumeralComponents.capture(
                    gray,w,h,box.left(),box.top(),box.right(),box.bottom(),165,() -> {},() -> {});
            for (var c : components.components()) {
                if (c.left==box.left() || c.right==box.right() || c.top==box.top()
                        || c.bottom==box.bottom() || !taperedOpenFoot(gray,w,c,gap)) continue;
                float cx=(c.left+c.right)*.5f, cy=(c.top+c.bottom)*.5f;
                if (cx<x || cx>=next || zeros.stream().anyMatch(z -> Math.abs(z.x-cx)<gap*.28f
                        && Math.abs(z.y-cy)<gap*.30f)) continue;
                zeros.add(new Zero(cx,cy,true));
            }
        }
        return zeros.stream().sorted(Comparator.comparingDouble(Zero::x)).toList();
    }

    /** The two sides of a damaged zero still join at its crown and taper toward its open foot. */
    private static boolean taperedOpenFoot(byte[] gray, int w, RawNumeralComponents.Component box,
            float gap) {
        int width=box.right-box.left+1, height=box.bottom-box.top+1;
        if (width<.82f*gap || width>1.20f*gap || height<1.06f*gap || height>1.57f*gap
                || box.size()<width*height*.39f || box.size()>width*height*.69f) return false;
        int crown=0, paired=0, tapered=0, widest=0, footWidth=width;
        for (int j=0; j<height; j++) {
            int starts=0, first=box.right+1,last=-1, leftEnd=-1, rightStart=-1;
            boolean dark=false;
            for (int x=box.left; x<=box.right; x++) {
                boolean ink=(gray[(box.top+j)*w+x]&255)<=165;
                if (ink && !dark) {
                    starts++;
                    if (starts==2) { rightStart=x; leftEnd=last; }
                }
                if (ink) { first=Math.min(first,x); last=x; }
                dark=ink;
            }
            if (starts>2) return false;
            int span=last-first+1;
            if (j<height*.25f && starts==1 && span>=width*.51f) crown++;
            if (j>=height*.27f && j<height*.79f && starts==2) {
                int pocket=rightStart-leftEnd-1;
                if (pocket<gap*.19f || pocket>gap*.58f || leftEnd-first+1<2
                        || last-rightStart+1<2 || span<width*.73f) return false;
                paired++;
                widest=Math.max(widest,span);
            }
            if (j>=height*.79f) {
                if (starts!=2) return false;
                if (span<=width*.82f) tapered++;
                footWidth=Math.min(footWidth,span);
            }
        }
        return crown>=2 && paired>=Math.round(height*.43f) && tapered>=2
                && widest-footWidth>=Math.round(gap*.22f);
    }

    static List<Head> readDiamond(byte[] labels, byte[] gray, int w, int h, Staff staff,
            Zero zero, int direction, PrintedBeamShafts.Budget budget) {
        var local = staff.track.at(zero.x);
        var result = new ArrayList<Head>();
        for (int step = -3; step <= 11; step++) {
            float y = local[0] - step*local[1]*.5f;
            for (int dx : new int[] {0,-1,1,-2,2,-3,3}) {
                float x = zero.x+dx;
                var axes = PrintedBeamShafts.at(gray,w,h,x,y,local[1],budget);
                if (budget.refused()) return List.of();
                if (axes.size()!=1 || axes.get(0).direction()!=-direction
                        || !diamond(labels,gray,w,h,x,y,local[1],axes.get(0),direction))
                    continue;
                var shaft=axes.get(0);
                boolean onRule=LedgerCrossedHarmonicDiamond.proved(labels,gray,w,h,x,y,local[1],
                        (shaft.left()+shaft.right())/2,direction);
                result.add(new Head(x,y,step,shaft,onRule));
                break;
            }
        }
        return result;
    }

    static boolean diamond(byte[] labels, byte[] gray, int w, int h, float x, float y, float gap,
            PrintedBeamShafts.Shaft shaft, int direction) {
        int axis = (shaft.left()+shaft.right())/2;
        return ArtificialHarmonics.shaftCrossedDiamond(gray,w,h,x,y,gap,axis,direction,true)
                || LedgerCrossedHarmonicDiamond.proved(labels,gray,w,h,x,y,gap,axis,direction);
    }
}
