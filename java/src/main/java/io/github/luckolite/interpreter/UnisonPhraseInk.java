// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Resolve contradictory values using aligned ensemble parts and printed stem evidence. */
final class UnisonPhraseInk {
    private UnisonPhraseInk() {}
    private record Row(int measure, int staff) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange initial,
            byte[] gray, int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() == 2 && gray != null && gray.length == (long) width * height && score.notes().size() <= 1024) {
            score = bassUnison(score, gray, width, height, staffs);
            score = sharedBeam(score, gray, width, height, staffs);
            return paired(score, gray, width, height, staffs);
        }
        if (gray == null || gray.length != (long) width * height || staffs.size() < 3
                || score.openingPickup() || score.notes().size() > 4096) return score;
        var notes = score.notes();
        var rows = new HashMap<Row, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size()) return score;
            rows.computeIfAbsent(new Row(n.measureIndex(), n.staffIndex()), k -> new ArrayList<>()).add(i);
        }
        var edits = new HashMap<Integer, ScoreNoteEvent>();
        closeParts(score, initial, rows, edits, gray, width, height, staffs);
        for (var r : score.rests()) rows.remove(new Row(r.measureIndex(), r.staffIndex()));
        for (var entry : rows.entrySet()) {
            var row = entry.getKey();
            var a = entry.getValue();
            var b = rows.get(new Row(row.measure, row.staff + 1));
            if (b == null || a.size() < 4 || a.size() > 12 || a.size() != b.size()) continue;
            var region = score.measures().get(row.measure);
            if (region.cadenceQuarterBeats() != 0) continue;
            var meter = initial;
            for (var m : score.meterChanges()) if (m.measureIndex() <= row.measure) meter = m;
            if (meter != null && meter.denominator() != 4) continue;
            int beats = meter == null ? 4 : meter.numerator();
            int last = a.size() - 1;
            int shortNotes = 2 * last - 4 * (beats - 2);
            if (shortNotes != 2 || !unison(notes, a, b)) continue;
            float gap = staffs.get(row.staff).gap();
            float other = staffs.get(row.staff + 1).gap();
            if (Math.abs(gap - other) > gap * .15f) continue;
            if (!half(notes.get(a.get(last)), region, gray, width, height, gap)
                    || !half(notes.get(b.get(last)), region, gray, width, height, other)) continue;
            for (var ids : List.of(a, b)) {
                for (int j = 0; j < last; j++) {
                    int i = ids.get(j);
                    int beams = j >= last - shortNotes ? 2 : 1;
                    if (notes.get(i).beamCount() != beams) edits.put(i, notes.get(i).withBeamCount(beams));
                }
                int i = ids.get(last);
                edits.put(i, notes.get(i).withBeamAndStem(0, 1, 2));
            }
        }
        if (edits.isEmpty()) return score;
        var clock = score.clockContextSource();
        for (var value : clock.printedValues())
            if (edits.containsKey(value.noteIndex()) && value.status() == ScoreClockContextSource.Status.SOURCE_PREMISE)
                return score;
        var changed = new ArrayList<>(notes);
        edits.forEach(changed::set);
        return new ScorePageInterpretation(score.measures(), changed, score.firstMeasureNumber(), score.keyChanges(),
                score.tempoChanges(), score.meterChanges(), score.rests(), score.techniqueChanges(), score.dynamicChanges(),
                score.playbackDirections(), score.expressiveEvents(), score.slurSource(), score.openingPickup(),
                score.tremoloSource(), score.multiRestGroups(), score.beamSource(), clock.withoutNoteObservations(edits.keySet()));
    }

    private static ScorePageInterpretation sharedBeam(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> lines) {
        var notes = score.notes();
        ArrayList<ScoreNoteEvent> edits = null;
        ArrayList<Integer> owners = null;
        for (int i = notes.size()-1; i >= 0; i--) {
            var n = notes.get(i);
            if (n.staffIndex() != 0 || n.staffCount() != 2 || n.staffStep() >= 0 || n.beamCount() != 0
                    || n.unbeamedDurationBeats() != 1 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam() || n.articulations() != 0
                    || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0) continue;
            var b = score.measures().get(n.measureIndex());
            float x = w * (b.left() + n.positionInMeasure() * (b.right() - b.left()));
            float y = h * n.pageY(), gap = lines.get(0).gap();
            if (!(gap >= 10 && gap <= 26) || !shaft(gray,w,h,x,y,gap,1) || !shaft(gray,w,h,x,y,gap,-1)
                    || score.clockContextSource().ownsNote(i) || !joined(score, n, gray, w, h, x, y, lines)) continue;
            if (edits == null) {
                edits = new ArrayList<>(notes);
                owners = new ArrayList<>();
                for (int j = 0; j < notes.size(); j++) owners.add(j);
            }
            edits.set(i, n.withBeamAndStem(2, 1, 0));
            edits.add(i+1, n.withBeamAndStem(2, -1, 0));
            owners.add(i+1, -1);
        }
        return edits == null ? score : score.withNotes(edits, owners)
                .withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
    }

    // A unison between two paired runs has one head, two shafts and one
    // missing attack on the lower beam. Verify the actual inter-staff stroke
    // before assigning the extra voice, never from spacing alone.
    private static boolean joined(ScorePageInterpretation score, ScoreNoteEvent n, byte[] gray,
            int w, int h, float x, float y, List<PlayingTechniqueDetector.Staff> lines) {
        float gap = lines.get(0).gap(), end = lines.get(1).top();
        if (!(end - y > 4*gap && end - y < 16*gap) || end >= h || x < gap || x+gap >= w) return false;
        for (var r : score.rests()) if (r.measureIndex() == n.measureIndex()) return false;
        int hits = 0;
        for (int v = Math.round(y + gap); v < end; v++) {
            for (int u = Math.round(x - .85f*gap); u < x - .3f*gap; u++) {
                if ((gray[v*w+u]&255) < 175) {
                    hits++;
                    break;
                }
            }
        }
        if (hits < .85f*(end-y-gap)) return false;
        var row = new ArrayList<ScoreNoteEvent>();
        for (var a : score.notes()) {
            if (a.measureIndex() != n.measureIndex()) continue;
            if (n != a && Math.abs(n.positionInMeasure() - a.positionInMeasure()) < .02f) return false;
            row.add(a);
        }
        if (row.size() < 15 || row.size() > 55) return false;
        row.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        var beats = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        SharedSubdivisionGrid.alignedSixteenths(row, beats);
        var beat = beats.get(n);
        return beat != null && beat.duration() == .25;
    }

    // The moving bass can start on the same pitch as a held half. A separate
    // hollow head and downstem must lie beside the upward beamed attack.
    private static ScorePageInterpretation bassUnison(ScorePageInterpretation score, byte[] ink, int w, int h,
            List<PlayingTechniqueDetector.Staff> lines) {
        if (score.meterChanges().size() != 1 || score.meterChanges().get(0).quarterBeats() != 3) return score;
        float gap = lines.get(1).gap();
        if (!(gap >= 12 && gap <= 28)) return score;
        var notes = score.notes();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffIndex() != 1 || n.staffCount() != 2 || n.staffStep() >= 0 || n.stemDirection() != 1
                    || n.beamCount() != 1 || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                    || n.positionInMeasure() > .2f || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.crossStaffBeam() || ScoreNoteTiming.grace(n)
                    || score.clockContextSource().ownsNote(i)) continue;
            var bar = score.measures().get(n.measureIndex());
            float x = w*(bar.left() + n.positionInMeasure()*(bar.right()-bar.left()));
            int y = Math.round(n.pageY()*h), r = Math.round(.65f*gap), dy = Math.round(.55f*gap);
            if (!shaft(ink, w, h, x, y, gap, 1)
                    || !twoBassVoices(notes, n, (bar.right()-bar.left())*w, gap)) continue;
            for (int u = Math.round(x+1.2f*gap); u <= x+1.7f*gap; u++) {
                if (!shaft(ink, w, h, u, y, gap, -1)
                        || !WholeHeadPocketEvidence.slantedHalf(ink, w, h, u-r, y-dy, u+r, y+dy, gap)) continue;
                var edited = new ArrayList<>(notes);
                edited.add(i+1, n.withArticulations(0).withBeamAndStem(0, -1, 2));
                var owners = new ArrayList<Integer>();
                for (int j = 0; j < notes.size(); j++) owners.add(j);
                owners.add(i+1, -1);
                return score.withNotes(edited, owners)
                        .withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
            }
        }
        return score;
    }

    private static boolean twoBassVoices(List<ScoreNoteEvent> notes, ScoreNoteEvent first, float span, float gap) {
        int eighths = 0, quarters = 0;
        float end = 0, close = 0, quarter = 0;
        for (var n : notes) {
            if (n.measureIndex() != first.measureIndex() || n.staffIndex() != 1) continue;
            if (n.staffCount() != 2 || n.tupletDivisor() != 1 || n.augmentationDots() != 0
                    || n.crossStaffBeam() || ScoreNoteTiming.grace(n)) return false;
            if (n.stemDirection() == 1 && n.beamCount() == 1) {
                if (eighths == 0 && n != first || eighths > 0 && (n.positionInMeasure()-end)*span < gap) return false;
                if (++eighths == 5) close = n.positionInMeasure();
                end = n.positionInMeasure();
            } else if (n.stemDirection() == -1 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1) {
                quarter = n.positionInMeasure();
                quarters++;
            } else return false;
        }
        return eighths == 6 && quarters == 1 && Math.abs(close-quarter)*span < .6f*gap;
    }

    private static ScorePageInterpretation paired(ScorePageInterpretation score, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> lines) {
        var notes = score.notes();
        for (int i = 0; i < notes.size(); i++) {
            var a = notes.get(i);
            if (a.staffCount() != 2 || a.stemDirection() != 0 || a.augmentationDots() != 1
                    || a.beamCount() != 0 || a.unbeamedDurationBeats() != 1 || a.tiedFromPrevious()
                    || a.staffIndex() < 0 || a.staffIndex() > 1 || a.boundaryTies() != 0 || a.tupletDivisor() != 1
                    || a.crossStaffBeam() || a.articulations() != 0 || a.leadingRestBeats() != 0
                    || a.followingRestBeats() != 0 || score.clockContextSource().ownsNote(i)) continue;
            var b = score.measures().get(a.measureIndex());
            float x = w * (b.left() + a.positionInMeasure() * (b.right() - b.left()));
            float y = h * a.pageY(), gap = lines.get(a.staffIndex()).gap();
            if (!(gap >= 10 && gap <= 26) || !shaft(gray, w, h, x, y, gap, 1)
                    || !shaft(gray, w, h, x, y, gap, -1)
                    || !divided(score, a, w * (b.right() - b.left()), gap)) continue;
            var edited = new ArrayList<>(notes);
            edited.set(i, a.withStemDirection(1));
            edited.add(i + 1, a.withStemDirection(-1));
            var owners = new ArrayList<Integer>();
            for (int j = 0; j < notes.size(); j++) owners.add(j);
            owners.add(i + 1, -1);
            return score.withNotes(edited, owners)
                    .withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
        }
        return score;
    }

    private static boolean shaft(byte[] g, int w, int h, float x, float y, float gap, int direction) {
        if (x < gap || x + gap >= w || y < 3*gap || y + 3*gap >= h) return false;
        for (int d = Math.round(.35f * gap); d <= .75f * gap; d++) {
            int u = Math.round(x) + direction * d;
            int hits = 0;
            for (int j = Math.round(.6f * gap); j <= 2.2f * gap; j++)
                if ((g[(Math.round(y) - direction * j) * w + u] & 255) < 200) hits++;
            if (hits >= 1.45f * gap) return true;
        }
        return false;
    }

    // When independent lines meet on one dotted head the stem detector can
    // cancel the two opposite shafts. Check both voices before and after it.
    private static boolean divided(ScorePageInterpretation score, ScoreNoteEvent shared, float span, float gap) {
        float after = Float.MAX_VALUE;
        int preceding = 0, following = 0;
        for (var n : score.notes()) {
            if (n == shared || n.measureIndex() != shared.measureIndex() || n.staffIndex() != shared.staffIndex()) continue;
            if (n.staffCount() != 2 || n.stemDirection() == 0 || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || ScoreNoteTiming.grace(n)) return false;
            float dx = (n.positionInMeasure() - shared.positionInMeasure()) * span;
            if (Math.abs(dx) < gap) return false;
            int bit = n.stemDirection() == 1 ? 1 : 2;
            if (dx < 0) {
                preceding |= bit;
            } else {
                if (after - dx > .45f * gap) following = 0;
                after = Math.min(after, dx);
                if (dx <= after + .45f * gap) following |= bit;
            }
        }
        return preceding == 3 && following == 3;
    }

    // One unflagged quarter or one missing augmentation can leave a part
    // half a beat short while the other voices still agree on its attacks.
    private static void closeParts(ScorePageInterpretation score, ScoreMeterChange initial,
            HashMap<Row, List<Integer>> rows, HashMap<Integer, ScoreNoteEvent> edits,
            byte[] ink, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        var rests = new HashMap<Row, List<ScoreRestEvent>>();
        for (var r : score.rests())
            rests.computeIfAbsent(new Row(r.measureIndex(), r.staffIndex()), k -> new ArrayList<>()).add(r);
        for (var entry : rows.entrySet()) {
            var key = entry.getKey();
            var line = entry.getValue();
            if (line.size() != 4 || key.measure < 0 || key.measure >= score.measures().size()) continue;
            var bar = score.measures().get(key.measure);
            var meter = initial;
            for (var m : score.meterChanges()) if (m.measureIndex() <= key.measure) meter = m;
            if (bar.cadenceQuarterBeats() != 0 || meter != null && meter.quarterBeats() != 4) continue;
            var a = notes.get(line.get(0));
            var b = notes.get(line.get(1));
            var c = notes.get(line.get(2));
            var d = notes.get(line.get(3));
            if (!simple(line, notes) || b.unbeamedDurationBeats() != 1 || b.augmentationDots() != 0
                    || c.unbeamedDurationBeats() != 1 || d.beamCount() != 1 || d.augmentationDots() != 0
                    || a.augmentationDots() != 0 || a.tiedFromPrevious() || a.positionInMeasure() > .18f) continue;
            var silence = rests.getOrDefault(key, List.of());
            if (silence.size() > 1 || !silence.isEmpty() && (silence.get(0).durationBeats() != .5
                    || silence.get(0).positionInMeasure() <= d.positionInMeasure())) continue;
            float gap = staffs.get(key.staff).gap();
            if (!(gap >= 9 && gap <= 32)) continue;
            if (a.beamCount() == 1 && a.stemDirection() == -1
                    && c.augmentationDots() + silence.size() == 1
                    && pairedQuarters(key, line, rows, notes, staffs.size())
                    && unflagged(ink, w, h, bar, a, gap)) {
                edits.put(line.get(0), a.withBeamAndStem(0, -1, 1));
            } else if (a.unbeamedDurationBeats() == 1 && c.augmentationDots() == 0 && silence.isEmpty()
                    && d.positionInMeasure() > .8f && d.positionInMeasure() - c.positionInMeasure() > .24f
                    && dot(ink, w, h, bar, c, gap)) {
                edits.put(line.get(2), c.withBeamDotsAndStem(0, 1, c.stemDirection(), 1));
            }
        }
    }

    private static boolean simple(List<Integer> ids, List<ScoreNoteEvent> notes) {
        float previous = -1;
        for (int i : ids) {
            var n = notes.get(i);
            if (n.positionInMeasure() - previous < .09f || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.stemDirection() == 0 || n.leadingRestBeats() != 0 || ScoreNoteTiming.grace(n)
                    || n.followingRestBeats() != 0 && i != ids.get(ids.size() - 1)) return false;
            previous = n.positionInMeasure();
        }
        return true;
    }

    private static boolean pairedQuarters(Row key, List<Integer> line, HashMap<Row, List<Integer>> rows,
            List<ScoreNoteEvent> notes, int count) {
        for (int staff = 0; staff < count; staff++) {
            var peer = rows.get(new Row(key.measure, staff));
            if (peer == null || peer == line || peer.size() != 4 || !simple(peer, notes)) continue;
            boolean match = true;
            for (int i = 0; i < 4; i++) {
                var a = notes.get(line.get(i));
                var b = notes.get(peer.get(i));
                if (Math.abs(a.positionInMeasure() - b.positionInMeasure()) > .035f
                        || ScoreNoteTiming.writtenDurationBeats(b) != (i == 0 ? 1 : ScoreNoteTiming.writtenDurationBeats(a)))
                    match = false;
            }
            if (match) return true;
        }
        return false;
    }

    private static boolean unflagged(byte[] ink, int w, int h, MeasureRegion bar, ScoreNoteEvent n, float gap) {
        float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w;
        int y = Math.round(n.pageY() * h);
        if (x < gap || x + gap >= w || y < 0 || y + 3.3f * gap >= h) return false;
        int best = 0;
        for (int i = Math.round(x - .8f * gap); i <= x - .3f * gap; i++) {
            int shaft = 0;
            for (int j = 0; j < 2.25f * gap; j++) if ((ink[(y + j) * w + i] & 255) < 155) shaft++;
            best = Math.max(best, shaft);
        }
        int clear = 0;
        for (int j = Math.round(1.25f * gap); j <= 2.52f * gap; j++) {
            int dark = 0;
            for (int i = Math.round(x - .23f * gap); i <= x + .63f * gap; i++)
                if ((ink[(y + j) * w + i] & 255) < 155) dark++;
            if (dark < .12f * gap) clear++;
        }
        return best > 1.85f * gap && clear > .84f * gap;
    }

    private static boolean dot(byte[] ink, int w, int h, MeasureRegion bar, ScoreNoteEvent n, float gap) {
        if ((n.staffStep() & 1) != 0) return false;
        float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * w;
        float y = n.pageY() * h;
        return DottedSlurEnding.dot(ink, w, h, x, y, gap);
    }

    private static boolean unison(List<ScoreNoteEvent> notes, List<Integer> a, List<Integer> b) {
        int last = a.size() - 1;
        boolean paired = false;
        for (int i = 0; i <= last; i++) {
            var x = notes.get(a.get(i));
            var y = notes.get(b.get(i));
            if (Math.abs(x.positionInMeasure() - y.positionInMeasure()) > .035f
                    || x.staffStep() != y.staffStep() || x.clefBottomDiatonic() != y.clefBottomDiatonic()
                    || x.writtenAccidental() != y.writtenAccidental()) return false;
            if (i > 0 && (x.positionInMeasure() - notes.get(a.get(i-1)).positionInMeasure() < .04f
                    || y.positionInMeasure() - notes.get(b.get(i-1)).positionInMeasure() < .04f)) return false;
            for (var n : List.of(x, y))
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || n.tiedFromPrevious() || n.tupletDivisor() != 1
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.augmentationDots() != 0)
                    return false;
            if (i == last) return paired && x.beamCount() == 0 && y.beamCount() == 0
                    && ((x.unbeamedDurationBeats() == 4 && y.unbeamedDurationBeats() == 1)
                            || (x.unbeamedDurationBeats() == 1 && y.unbeamedDurationBeats() == 4))
                    && x.stemDirection() + y.stemDirection() == 1;
            if (x.stemDirection() != 1 || y.stemDirection() != 1 || x.beamCount() < 1 || y.beamCount() < 1
                    || x.beamCount() > 2 || y.beamCount() > 2) return false;
            if (i < last - 2 && Math.min(x.beamCount(), y.beamCount()) != 1) return false;
            if (i == last - 2 && Math.min(x.beamCount(), y.beamCount()) != 2) return false;
            if (i == last - 1) paired = Math.max(x.beamCount(), y.beamCount()) == 2;
        }
        return false;
    }

    private static boolean half(ScoreNoteEvent n, MeasureRegion region, byte[] gray, int w, int h, float g) {
        int x = Math.round((region.left() + n.positionInMeasure() * (region.right() - region.left())) * w);
        return openStem(gray, w, h, x, Math.round(n.pageY() * h), g);
    }

    static boolean openStem(byte[] gray, int w, int h, int x, int y, float g) {
        if (!(g >= 8 && g <= 40) || x < g || x + g >= w || y < 3*g || y + g >= h) return false;
        int span = Math.round(2.3f * g);
        boolean stem = false;
        for (int dx = Math.round(.35f*g); dx <= .85f*g && !stem; dx++) {
            int dark = 0;
            for (int j = 0; j < span; j++)
                if ((gray[(y - Math.round(.5f*g) - j)*w + x + dx] & 255) < 175) dark++;
            stem = dark >= .88f * span;
        }
        if (!stem) return false;
        int radius = Math.round(.15f*g);
        for (int dy = -Math.round(.32f*g); dy <= .25f*g; dy++) {
            int light = 0, p = (y + dy)*w + x;
            for (int dx = -radius; dx <= radius; dx++) if ((gray[p+dx] & 255) > 180) light++;
            if (light < .75f * (2*radius + 1)) continue;
            boolean left = false, right = false;
            for (int dx = radius+1; dx <= .8f*g; dx++) {
                left |= (gray[p-dx] & 255) < 150;
                right |= (gray[p+dx] & 255) < 150;
            }
            if (left && right) return true;
        }
        return false;
    }

    // A quarter chord can share its top head with an independently beamed voice.
    // Require all four bare downstems, every moving upstem and both continuous
    // four - note beams. Geometry alone must never create the extra owners.
    private static <T> ArrayList<ScoreNoteEvent> movingEighths(List<ScoreNoteEvent> notes, List<T> owners,
            List<Integer> ids, MeasureRegion bar, float gap, byte[] gray, byte[] raw, int w, int h,
            ArrayList<ScoreNoteEvent> edits) {
        if (gray == raw || gap < 9 || gap > 24 || !Float.isFinite(gap)) return null;
        int[] up = new int[8], low = new int[8];
        java.util.Arrays.fill(up, -1);
        java.util.Arrays.fill(low, -1);
        var first = notes.get(ids.get(0));
        float start = first.positionInMeasure();
        float step = (notes.get(ids.get(ids.size() - 1)).positionInMeasure() - start) / 7;
        float span = (bar.right() - bar.left()) * w;
        if (!(step * span >= gap * 3 && step * span <= gap * 8)
                || start > step || start < 0 || 1 - start > 8.35f * step) return null;
        for (int i : ids) {
            var n = notes.get(i);
            float slot = (n.positionInMeasure() - start) / step;
            int j = Math.round(slot);
            if (j < 0 || j >= 8 || Math.abs(slot - j) > .14f || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || n.augmentationDots() != 0
                    || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || n.beamCount() == 0 && n.unbeamedDurationBeats() != 1 || n.beamCount() > 1 || n.articulations() != 0
                    || n.crossStaffBeam() || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return null;
            if (up[j] < 0) up[j] = i;
            else {
                if ((j & 1) != 0 || low[j] >= 0) return null;
                var a = notes.get(up[j]);
                if (Math.abs(a.positionInMeasure() - n.positionInMeasure()) * span > gap * .31f) return null;
                if (a.staffStep() < n.staffStep() || a.staffStep() == n.staffStep() && a.stemDirection() < 0) {
                    low[j] = up[j];
                    up[j] = i;
                } else low[j] = i;
            }
        }
        float[] x = new float[8], y = new float[8], tail = new float[8];
        int chords = 0, shared = 0;
        for (int j = 0; j < 8; j++) {
            if (up[j] < 0) return null;
            var n = notes.get(up[j]);
            if ((j & 1) == 1 && (n.beamCount() != 1 || n.stemDirection() != 1)) return null;
            x[j] = bar.left() * w + n.positionInMeasure() * span;
            tail[j] = y[j] = n.pageY() * h;
            if (low[j] >= 0) {
                var b = notes.get(low[j]);
                if (b.beamCount() != 0 || b.stemDirection() > 0 || b.unbeamedDurationBeats() != 1) return null;
                tail[j] = b.pageY() * h;
                if (n.staffStep() == b.staffStep()) {
                    if (n.pageY() != b.pageY() || n.stemDirection() != 1 || b.stemDirection() != -1
                            || n.writtenAccidental() != b.writtenAccidental() || n.clefBottomDiatonic() != b.clefBottomDiatonic()) return null;
                } else {
                    if (tail[j] - y[j] < .8f * gap || tail[j] - y[j] > 3 * gap) return null;
                    chords++;
                }
            }
            if ((j & 1) == 0 && y[j] == tail[j]) shared++;
        }
        if (chords == 0 || shared == 0 || !opposingInk(gray, w, h, x, y, tail, gap)
                || !opposingInk(raw, w, h, x, y, tail, gap)) return null;
        if (edits == null) edits = new ArrayList<>(notes);
        for (int j = 0; j < 8; j += 2) {
            var n = notes.get(up[j]);
            edits.set(up[j], n.withBeamAndStem(1, 1, 0));
            // A visibly exposed stem between the two heads proves that the
            // quarter includes the upper pitch too. Close heads can merely touch.
            if (low[j] < 0 || tail[j] - y[j] >= 1.6f * gap) {
                edits.add(n.withBeamAndStem(0, -1, 1));
                owners.add(owners.get(up[j]));
            }
        }
        return edits;
    }

    private static boolean opposingInk(byte[] ink, int w, int h, float[] x, float[] y, float[] tail, float gap) {
        for (int j = 0; j < 8; j++) {
            if (!(x[j] >= 2 * gap && x[j] < w - 2 * gap && y[j] >= 6 * gap && tail[j] < h - 5 * gap)) return false;
        }
        for (int j = 0; j < 8; j += 4) {
            float high = Math.min(Math.min(y[j], y[j + 1]),Math.min(y[j + 2], y[j + 3]));
            float low = Math.max(Math.max(y[j], y[j + 1]),Math.max(y[j + 2], y[j + 3]));
            if (low - high > 2.4f * gap) return false;
            int a = Math.round(x[j] + gap),b = Math.round(x[j + 3] + .2f * gap);
            int center = -1, run = 0, thickness = 0;
            int start = Math.round(low - 5.3f * gap), stop = Math.round(high - .8f * gap);
            for (int v = start; v <= stop; v++) {
                int hits = 0;
                for (int u = a; u <= b; u++) if ((ink[v * w + u] & 255) < 125) hits++;
                if (hits>=(b - a + 1) * .81f) {
                    run++;
                    if (run >= gap * .27f) {
                        if (thickness != 0 && run != thickness + 1) return false;
                        thickness = run;
                        center = v - run/2;
                    }
                } else run = 0;
            }
            if (thickness < Math.round(.37f * gap) || thickness > .95f * gap || high - center < 2 * gap) return false;
            for (int u = a; u <= b; u++) {
                int hits = 0;
                for (int v = center - Math.round(.6f * gap); v <= center + .6f * gap; v++)
                    if ((ink[v * w + u] & 255) < 125) hits++;
                if (hits < Math.round(.25f * gap)) return false;
            }
            // Reject an isolated second rail or hook that covers only a fraction of the group.
            for (int v = center + Math.round(gap * .65f); v <= center + gap * 1.36f; v++) {
                int length = 0;
                for (int u = a; u <= b; u++) {
                    if ((ink[v * w + u] & 255) < 115) length++; else length = 0;
                    if (length > gap * 1.1f) return false;
                }
            }
            for (int k = j; k < j + 4; k++) {
                if (!joinedShaft(ink, w, x[k], center, y[k] - .4f * gap, gap, 1)) return false;
                if ((k & 1) != 0) continue;
                if (!joinedShaft(ink, w, x[k], y[k] + .38f * gap, tail[k] + 2.6f * gap, gap, -1)) return false;
                int paper = 0;
                for (int v = Math.round(tail[k] + gap); v < tail[k] + 4.3f * gap; v += 2)
                    for (int u = Math.round(x[k] - gap); u < x[k] + gap; u += 2)
                        paper = Math.max(paper, ink[v * w + u] & 255);
                if (paper < 100) return false;
                int cut = Math.min(120, Math.round(.58f * paper));
                int branches = 0, continued = 0;
                for (int v = Math.round(tail[k] + gap); v < tail[k] + 4.3f * gap; v++) {
                    int dark = 0, opposite = 0;
                    for (int u = Math.round(x[k] - 1.9f * gap); u < x[k] - 1.05f * gap; u++)
                        if ((ink[v * w + u] & 255) < cut) opposite++;
                    for (int u = Math.round(x[k] - .27f * gap); u < x[k] + 1.25f * gap; u++)
                        if ((ink[v * w + u] & 255) < cut) dark++;
                    if (dark > .75f * gap || opposite > .6f * gap) branches++; else branches = 0;
                    if (v > tail[k] + 3.9f * gap)
                        for (int u = Math.round(x[k] - .9f * gap); u <= x[k] - .35f * gap; u++) {
                            if ((ink[v * w + u] & 255) < cut) {
                                continued++;
                                break;
                            }
                        }
                    if (branches >= .33f * gap || continued >= .31f * gap) return false;
                }
            }
        }
        return true;
    }

    private static boolean joinedShaft(byte[] ink, int w, float x, float from, float to, float gap, int side) {
        int a = Math.round(from), b = Math.round(to), hits = 0, missing = 0;
        for (int v = a; v <= b; v++) {
            int dark = 255;
            for (int d = Math.round(.39f * gap); d <= .9f * gap; d++)
                dark = Math.min(dark, ink[v * w + Math.round(x) + d * side] & 255);
            int light = 0;
            for (int d = 0; d <= Math.round(1.15f * gap); d++)
                light = Math.max(light, ink[v * w + Math.round(x) + d * side] & 255);
            if (dark < 110 || dark < 220 && light - dark >= 23) {
                hits++;
                missing = 0;
            }
            else if (++missing > .35f * gap) return false;
        }
        return hits>=(b - a + 1) * .81f;
    }

    /** A downstem beside a beamed unison belongs to the sustained voice. A single
     * continuous beam over each group proves the moving notes' own subdivision. */
    static <T> List<ScoreNoteEvent> opposedBeamValues(List<ScoreNoteEvent> notes, List<T> owners,
            List<ScoreRestEvent> rests,
            List<MeasureRegion> bars, List<SixteenthRestDetector.Staff> staffs,
            byte[] gray, byte[] raw, int w, int h) {
        if (gray == null || raw == null || gray.length != (long) w * h || raw.length != gray.length
                || owners.size() != notes.size() || notes.size() < 9) return notes;
        var byBar = new java.util.LinkedHashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffIndex() == 1 && n.staffCount() == 2)
                byBar.computeIfAbsent(n.measureIndex(), ignored -> new ArrayList<>()).add(i);
        }
        for (var r : rests) if (r.staffIndex() == 1) byBar.remove(r.measureIndex());
        ArrayList<ScoreNoteEvent> changed = null;
        for (var entry : byBar.entrySet()) {
            var ids = entry.getValue();
            if (ids.size() < 9 || ids.size() > 12) continue;
            var bar = bars.get(entry.getKey());
            if (bar.cadenceQuarterBeats() != 0) continue;
            ids.sort(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var first = notes.get(ids.get(0));
            float gap = 0, pulseGap = 0;
            for (var staff : staffs) {
                if (staff.count() != 2 || staff.index() != 1) continue;
                float dy = staff.bottom() - first.pageY() * h;
                if (Math.abs(dy) < staff.gap() * 2.5f) gap = staff.gap();
                if (Math.abs(dy - first.staffStep() * .5f * staff.gap()) < staff.gap() * 1.3f)
                    pulseGap = pulseGap == 0 ? staff.gap() : -1;
            }
            var movingVoice = movingEighths(notes, owners, ids, bar, pulseGap, gray, raw, w, h, changed);
            if (movingVoice != null) {
                changed = movingVoice;
                continue;
            }
            if (ids.size() > 10 || gap < 10 || gap > 30) continue;
            int[] moving = new int[8], held = {-1,-1};
            float[] x = new float[8];
            int count = 0;
            boolean valid = true;
            for (int i : ids) {
                var n = notes.get(i);
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.augmentationDots() != 0
                        || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0 || n.crossStaffBeam()
                        || n.tupletDivisor() != 1 || n.boundaryTies() != 0 || n.tiedFromPrevious()
                        || n.visualSize() != ScoreNoteEvent.VisualSize.FULL) {
                    valid = false;
                    break;
                }
                float px = w * (bar.left() + (bar.right() - bar.left()) * n.positionInMeasure());
                if (count % 4 == 1 && n.stemDirection() <= 0 && held[count/4] == -1) {
                    var up = notes.get(moving[count-1]);
                    if ((n.articulations() & ~NoteOrnament.GRACE) != 0
                            || n.clefBottomDiatonic() != up.clefBottomDiatonic()
                            || n.staffStep() != up.staffStep() || n.writtenAccidental() != up.writtenAccidental()
                            || Math.abs(n.pageY() - up.pageY()) * h > gap * .25f
                            || px - x[count-1] < gap || px - x[count-1] > gap * 1.75f
                            || !downStem(raw, w, h, px, n.pageY()*h, gap)
                            || !downStem(gray, w, h, px, n.pageY()*h, gap)) {
                        valid = false;
                        break;
                    }
                    held[count/4] = i;
                } else {
                    if (count == 8 || n.stemDirection() != 1 || n.beamCount() < 1 || n.beamCount() > 2
                            || ScoreNoteTiming.grace(n) || !shaft(raw, w, h, px, n.pageY()*h, gap, 1)
                            || count > 0 && (px - x[count-1] < 1.9f*gap || px - x[count-1] > 4.5f*gap)) {
                        valid = false;
                        break;
                    }
                    moving[count] = i;
                    x[count++] = px;
                }
            }
            if (!valid || count != 8) continue;
            for (int k = 0; k < 8; k += 4) {
                float y = notes.get(moving[k]).pageY()*h;
                // An unlabelled companion must still have a separate shaft and a smaller
                // printed head to the right of the first moving attack.
                if (held[k/4] < 0 && (!smallCompanion(raw, w, h, x[k], y, gap)
                        || !smallCompanion(gray, w, h, x[k], y, gap))) valid = false;
                if (!singleFlatBeam(raw, w, h, x[k], x[k+3], y, gap)
                        || !singleFlatBeam(gray, w, h, x[k], x[k+3], y, gap)) valid = false;
            }
            if (!valid) continue;
            if (changed == null) changed = new ArrayList<>(notes);
            for (int i : moving) changed.set(i, notes.get(i).withBeamAndStem(1, 1, 0));
            for (int k = 0; k < 2; k++) {
                int i = held[k];
                int up = moving[k*4];
                var attack = notes.get(up);
                if (i >= 0) {
                    changed.set(i, notes.get(i).withBeamAndStem(0, -1, 2).withArticulations(0)
                            .withPositionInMeasure(attack.positionInMeasure()));
                } else {
                    // Keep the same source owner as the shared attack, appending so
                    // previously established clock and tremolo indices remain stable.
                    changed.add(attack.withBeamAndStem(0, -1, 2).withArticulations(0));
                    owners.add(owners.get(up));
                }
            }
        }
        return dividedBeams(changed == null ? notes : changed, bars, gray, raw, w, h);
    }

    // A shorter lower beam can start under an independent, longer upper one.
    // Resolve the owners before shared-column timing merges their values.
    static List<ScoreNoteEvent> dividedBeams(List<ScoreNoteEvent> notes, List<MeasureRegion> bars,
            byte[] gray, byte[] raw, int w, int h) {
        if (gray == raw) return notes;
        var rows = new HashMap<Row, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffIndex() > 0 && n.staffIndex()+1 < n.staffCount())
                rows.computeIfAbsent(new Row(n.measureIndex(), n.staffIndex()), k -> new ArrayList<>()).add(i);
        }
        ArrayList<ScoreNoteEvent> edited = null;
        for (var entry : rows.entrySet()) {
            var ids = entry.getValue();
            int bar = entry.getKey().measure();
            if (ids.size() < 5 || bar < 0 || bar >= bars.size()) continue;
            ids.sort(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var m = bars.get(bar);
            float span = (m.right()-m.left())*w;
            for (int k = 0; k+4 < ids.size(); k++) {
                if (bareRepeatedChord(notes, ids, k, m.left()*w, span, gray, raw, w, h)) {
                    if (edited == null) edited = new ArrayList<>(notes);
                    for (int j=k; j<k+3; j++) {
                        int id = ids.get(j);
                        edited.set(id, notes.get(id).withBeamAndStem(0, 1, 1));
                    }
                }
                int up = ids.get(k), down = ids.get(k+1), next = ids.get(k+2);
                if (notes.get(up).pageY() > notes.get(down).pageY()) {
                    int swap = up; up = down; down = swap;
                }
                var a = notes.get(up);
                var b = notes.get(down);
                var c = notes.get(next);
                if (c.beamCount() != 2 || c.stemDirection() != -1 || a.stemDirection() != 1
                        || a.staffStep()-b.staffStep() != 2 || c.staffStep() != b.staffStep()-1
                        || a.beamCount() < 1 || a.beamCount() > 2 || b.beamCount() < 1 || b.beamCount() > 2
                        || b.stemDirection() == -1 && b.beamCount() == 2 && a.beamCount() == 1) continue;
                float g = (b.pageY()-a.pageY())*h;
                if (g < 9 || g > 24 || Math.abs(a.positionInMeasure()-b.positionInMeasure())*span > .3f*g)
                    continue;
                boolean plain = true;
                for (int i = k; i <= k+4; i++) {
                    var n = notes.get(ids.get(i));
                    if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.augmentationDots() != 0
                            || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.tupletDivisor() != 1
                            || n.crossStaffBeam() || n.articulations() != 0) plain = false;
                }
                if (!plain) continue;
                int hi = ids.get(k+3), lo = ids.get(k+4);
                if (notes.get(hi).pageY() > notes.get(lo).pageY()) {
                    int swap = hi; hi = lo; lo = swap;
                }
                var d = notes.get(hi);
                var e = notes.get(lo);
                float x = m.left()*w+b.positionInMeasure()*span;
                float cx = m.left()*w+c.positionInMeasure()*span;
                float end = m.left()*w+d.positionInMeasure()*span;
                if (d.beamCount() != 1 || d.stemDirection() != 1 || e.stemDirection() != 1
                        || e.beamCount() > 1 || d.staffStep() <= a.staffStep() || e.staffStep() >= c.staffStep()
                        || Math.abs(d.positionInMeasure()-e.positionInMeasure())*span > .3f*g
                        || cx-x < 3*g || cx-x > 7*g || Math.abs((cx-x)-(end-cx)) > g
                        || x < 2*g || end+2*g >= w || b.pageY()*h < 7*g || b.pageY()*h+5*g >= h) continue;
                if (!dividedInk(gray, w, h, x, b.pageY()*h, cx, c.pageY()*h, end, d.pageY()*h, g)
                        || !dividedInk(raw, w, h, x, b.pageY()*h, cx, c.pageY()*h, end, d.pageY()*h, g)) continue;
                if (edited == null) edited = new ArrayList<>(notes);
                edited.set(up, a.withBeamAndStem(1, 1, 0));
                edited.set(down, b.withBeamAndStem(2, -1, 0));
                edited.set(lo, e.withBeamAndStem(1, 1, 0));
            }
        }
        return edited == null ? notes : edited;
    }

    // Three upstem heads cannot carry a mixture of flags and a bare quarter
    // when the same three pitches return together farther along the staff.
    // Require a continuous shaft with no beam on either side of its tip.
    private static boolean bareRepeatedChord(List<ScoreNoteEvent> notes, List<Integer> ids,
            int k, float left, float span, byte[] gray, byte[] raw, int w, int h) {
        if (k+5 >= ids.size()) return false;
        var first = notes.get(ids.get(k));
        var next = notes.get(ids.get(k+3));
        if (Math.abs(notes.get(ids.get(k+2)).positionInMeasure()-first.positionInMeasure())*span > 8
                || Math.abs(notes.get(ids.get(k+5)).positionInMeasure()-next.positionInMeasure())*span > 8)
            return false;
        int high = k, low = k, flags = 0, quarters = 0;
        for (int i=k; i<k+3; i++) {
            var n = notes.get(ids.get(i));
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.stemDirection() != 1 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                    || n.articulations() != 0 || n.crossStaffBeam()) return false;
            if (n.beamCount() == 1) flags++;
            if (n.beamCount() == 0 && n.unbeamedDurationBeats() == 1) quarters++;
            if (n.staffStep() > notes.get(ids.get(high)).staffStep()) high = i;
            if (n.staffStep() < notes.get(ids.get(low)).staffStep()) low = i;
            boolean repeated = false;
            for (int j=k+3; j<k+6; j++) {
                var echo = notes.get(ids.get(j));
                if (echo.staffStep() == n.staffStep() && echo.beamCount() == 1
                        && echo.stemDirection() == 1) repeated = true;
            }
            if (!repeated) return false;
        }
        if (flags != 2 || quarters != 1) return false;
        var top = notes.get(ids.get(high));
        var bottom = notes.get(ids.get(low));
        int steps = top.staffStep()-bottom.staffStep();
        if (steps < 4 || steps > 10) return false;
        float g = 2*(bottom.pageY()-top.pageY())*h/steps;
        float distance = (next.positionInMeasure()-first.positionInMeasure())*span;
        float x = left + top.positionInMeasure()*span, y = top.pageY()*h;
        if (!(g >= 9 && g <= 24 && distance > 8*g && distance < 16*g && x >= 2*g
                && x+3*g < w && y >= 6*g && bottom.pageY()*h < h-1)
                || k>0 && (first.positionInMeasure()-notes.get(ids.get(k-1)).positionInMeasure())*span < 2*g
                || k+6<ids.size() && (notes.get(ids.get(k+6)).positionInMeasure()-next.positionInMeasure())*span < 2*g)
            return false;
        for (byte[] ink : new byte[][] {gray,raw}) {
            if (!joinedShaft(ink,w,x,y-2.75f*g,bottom.pageY()*h,g,1)) return false;
            for (int side : new int[]{-1,1})
                if (!dividedBands(ink,w,h,Math.round(x+(.6f+side*1.2f)*g),y-5*g,y-1.2f*g,g,0)) return false;
        }
        return true;
    }


    private static boolean dividedInk(byte[] ink, int w, int h, float x, float y, float cx, float cy,
            float end, float ey, float g) {
        if (Math.abs(cy-y) > g || Math.abs(ey-y) > 2.5f*g
                || !joinedShaft(ink,w,x,y,y+1.85f*g,g,-1)
                || !joinedShaft(ink,w,cx,cy,y+1.85f*g,g,-1)
                || !joinedShaft(ink,w,x,y-3.8f*g,y-g,g,1)
                || !joinedShaft(ink,w,end,y-3.8f*g,ey,g,1)) return false;
        int lower = 0, upper = 0;
        for (int i = 1; i <= 5; i++) {
            int u = Math.round(x-.62f*g+(cx-x)*(.125f+i*.125f));
            int v = Math.round(x+.62f*g+(end-x)*i/6);
            if (dividedBands(ink,w,h,u,y+1.1f*g,y+4*g,g,2)) lower++;
            if (dividedBands(ink,w,h,v,y-6*g,y-2.7f*g,g,1)) upper++;
        }
        return lower >= 4 && upper >= 4;
    }

    private static boolean dividedBands(byte[] ink, int w, int h, int x, float top, float bottom,
            float gap, int expected) {
        int first = Math.round(top), last = Math.round(bottom);
        int darkest = 255, paper = 0;
        for (int row=first; row<=last; row++) {
            int tone = ink[row*w+x]&255;
            darkest = Math.min(darkest, tone);
            paper = Math.max(paper, tone);
        }
        if (paper - darkest < 42) return false;
        int threshold = darkest + (paper - darkest) * 2 / 5;
        int run = 0, bands = 0;
        for (int row=first; row<=last+1; row++) {
            if (row<=last && (ink[row*w+x]&255) < threshold) run++;
            else {
                if (run > .92f*gap) return false;
                if (run >= .38f*gap) bands++;
                run = 0;
            }
        }
        return bands == expected;
    }



    private static boolean smallCompanion(byte[] ink, int w, int h, float x, float y, float gap) {
        if (x < 0 || x + 2.5f*gap >= w || y < gap || y + 2*gap >= h) return false;
        int radius = Math.round(.25f*gap);
        for (int u = Math.round(x+gap); u <= x+1.65f*gap; u++) {
            if (!downStem(ink, w, h, u, y, gap)) continue;
            int rows = 0;
            for (int v = Math.round(y-.57f*gap); v <= y+.32f*gap; v++) {
                int dark = 0;
                for (int j = u-radius; j <= u+radius; j++) if ((ink[v*w+j]&255) < 150) dark++;
                if (dark >= 1.6f*radius) rows++;
            }
            if (rows > .55f*gap) return true;
        }
        return false;
    }

    private static boolean downStem(byte[] ink, int w, int h, float x, float y, float gap) {
        int top = Math.round(y + gap*.24f), bottom = Math.round(y + gap*1.38f);
        if (top < 0 || bottom >= h || x < gap || x >= w) return false;
        for (int u = Math.round(x - gap*.7f); u <= x - gap*.17f; u++) {
            int hits = 0;
            for (int v = top; v <= bottom; v++) if ((ink[v*w+u]&255)<185) hits++;
            if (hits >= (bottom-top+1)*.87f) return true;
        }
        return false;
    }

    private static boolean singleFlatBeam(byte[] ink, int w, int h, float a, float b, float y, float gap) {
        int left = Math.round(a + gap*.8f), right = Math.round(b + gap*.2f);
        int top = Math.round(y - 6*gap), bottom = Math.round(y - 2.7f*gap);
        if (top < 0 || bottom >= h || left < 0 || right >= w) return false;
        int runs = 0, thickness = 0;
        for (int v = top; v <= bottom; v++) {
            int hits = 0;
            for (int u = left; u <= right; u++) if ((ink[v*w+u]&255)<140) hits++;
            if (hits >= (right-left+1)*.9f) {
                if (++thickness == Math.round(gap*.5f)) runs++;
            } else thickness = 0;
        }
        return runs == 1;
    }
}
