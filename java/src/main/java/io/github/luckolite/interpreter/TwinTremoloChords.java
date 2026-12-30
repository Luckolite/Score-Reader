// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Distinguish measured strokes on a shared chord stem from detached tremolo pairs. */
final class TwinTremoloChords {
    private TwinTremoloChords() {}

    private record Duo(int first, int last, int retained, int topStep, int rightStep,
                       float x, float topY, FloatingTremoloStrokes.Mark mark) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] labels, byte[] ink, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        var revised = measured(score, inherited, ink, w, h);
        return detached(revised, inherited, labels, ink, w, h, staffs);
    }

    private static ScorePageInterpretation detached(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] labels, byte[] ink, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (staffs.size() != 2 || !score.tremoloSource().pairs().isEmpty()
                || inherited != null && inherited.quarterBeats() != 4
                || score.meterChanges().stream().anyMatch(m -> m.quarterBeats() != 4)
                || ink == null || labels == null || ink.length != (long) w * h || labels.length != ink.length)
            return score;
        float gap = staffs.get(1).gap();
        if (!(gap >= 12 && gap <= 32)) return score;
        var notes = score.notes();
        var bars = new java.util.HashMap<Integer, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != 2) return score;
            if (n.staffIndex() == 1) bars.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>()).add(i);
        }
        for (var entry : bars.entrySet()) {
            int m = entry.getKey();
            var ids = entry.getValue();
            if (m < 0 || m >= score.measures().size() || ids.size() < 6 || ids.size() > 12
                    || m == 0 && score.openingPickup() || score.measures().get(m).cadenceQuarterBeats() != 0
                    || score.rests().stream().anyMatch(r -> r.measureIndex() == m && r.staffIndex() == 1)) continue;
            ids.sort(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
            var ends = new ArrayList<Integer>();
            for (int i = 0; i < ids.size(); i++) {
                var n = notes.get(ids.get(i));
                if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || n.crossStaffBeam() || n.tiedFromPrevious() || i != 0 && n.boundaryTies() != 0 || n.articulations() != 0
                        || n.tupletDivisor() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                        || n.augmentationDots() != 0 && (n.augmentationDots() != 1 || n.stemDirection() != 0 || n.unbeamedDurationBeats() != 2) || n.octaveShift() != 0 || score.clockContextSource().ownsNote(ids.get(i))) { ends.clear(); break; }
                if (n.stemDirection() == 1 && n.unbeamedDurationBeats() == 2 && n.beamCount() == 0) ends.add(i);
            }
            if (ends.size() != 2 || ends.get(1) != ids.size() - 1) continue;
            boolean ordered = true;
            for (int i = 1; i < ids.size(); i++) if (ids.get(i) < ids.get(i - 1)) ordered = false;
            if (!ordered) continue;
            var bar = score.measures().get(m);
            var a = read(notes, ids, 0, ends.get(0), bar, labels, ink, w, h, gap);
            if (a == null) continue;
            var b = read(notes, ids, ends.get(0) + 1, ends.get(1), bar, labels, ink, w, h, gap);
            if (b == null || a.topStep != b.topStep || a.rightStep != b.rightStep
                    || notes.get(a.first).staffStep() != notes.get(b.first).staffStep()
                    || Math.abs(a.mark.slope() - b.mark.slope()) > .12) continue;
            var right = notes.get(a.last);
            float rx = (bar.left() + (bar.right() - bar.left()) * right.positionInMeasure()) * w;
            boolean natural = right.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && StackedNaturalColumn.naturalBesideSixth(labels, ink, ink, w, h,
                            rx - gap, right.pageY() * h + .5f * gap, gap);
            if (!natural && right.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && (a.retained >= 0 || b.retained >= 0)) {
                // The second hollow center may fall a pixel above the shaft.
                natural = StackedNaturalColumn.naturalBesideSixth(labels, ink, ink, w, h,
                        rx - gap, right.pageY() * h + .57f * gap, gap);
            }
            var edited = new ArrayList<ScoreNoteEvent>();
            var owners = new ArrayList<Integer>();
            var pairs = new ArrayList<ScoreTremoloSource.Pair>();
            int start = -1;
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() != m || n.staffIndex() != 1) {
                    edited.add(n);
                    owners.add(i);
                    continue;
                }
                Duo d = i <= a.last ? a : b;
                if (i == d.first) {
                    float position = (d.x / w - bar.left()) / (bar.right() - bar.left());
                    edited.add(n.withPositionInMeasure(position).withBeamDotsAndStem(0, 0, -1, 2));
                    owners.add(i);
                    start = edited.size();
                    edited.add(new ScoreNoteEvent(m, position, d.topStep, 1, 2, d.topY / h, false,
                            0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withClef(n.clefBottomDiatonic())
                            .withStemDirection(1));
                    owners.add(d.retained);
                } else if (i == d.last) {
                    int end = edited.size();
                    var endNote = n.withStaffStep(d.rightStep);
                    if (natural && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY)
                        endNote = endNote.withWrittenAccidental(ScoreNoteEvent.ACCIDENTAL_NATURAL);
                    edited.add(endNote);
                    owners.add(i);
                    var mark = d.mark;
                    var box = new ScoreTremoloSource.Evidence(0, mark.left() / (float) w, mark.top() / (float) h,
                            mark.right() / (float) w, mark.bottom() / (float) h);
                    pairs.add(new ScoreTremoloSource.Pair("detached:" + start,
                            List.of(new ScoreTremoloSource.Anchor(0, start)),
                            List.of(new ScoreTremoloSource.Anchor(0, end)), 3, List.of(box),
                            ScoreTremoloSource.ClockPolicy.SHARED_DURATION));
                }
            }
            if (m + 1 < score.measures().size() && !ownsBass(score, m+1)) continuation(edited, m + 1, score.measures().get(m + 1),
                    labels, ink, w, h, gap, pairs);
            return score.withNotes(edited, owners)
                    .withTremoloSource(ScoreTremoloSource.capture(0, edited.size(), pairs))
                    .withClockContextSource(score.clockContextSource().afterNoteInsertions(owners));
        }
        return score;
    }

    private static boolean ownsBass(ScorePageInterpretation score, int measure) {
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.measureIndex() == measure && n.staffIndex() == 1 && score.clockContextSource().ownsNote(i))
                return true;
        }
        return false;
    }

    // A following bar can have both upper half notes intact, with a moving
    // lower voice. Require fresh stroke evidence for each pair independently.
    static void continuation(List<ScoreNoteEvent> notes, int measure, MeasureRegion bar,
            byte[] labels, byte[] ink, int w, int h, float gap, List<ScoreTremoloSource.Pair> pairs) {
        var ids = new ArrayList<Integer>();
        var held = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.measureIndex() != measure || n.staffIndex() != 1) continue;
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.crossStaffBeam() || n.tupletDivisor() != 1 || n.articulations() != 0
                    || (n.augmentationDots() != 0 && (n.augmentationDots() != 1 || n.beamCount() != 1 || n.stemDirection() != 0))
                    || n.leadingRestBeats() != 0 || n.boundaryTies() != 0)
                return;
            if (n.stemDirection() <= 0) {
                if (n.followingRestBeats() != 0) return;
                held.add(i);
                continue;
            }
            if (n.tiedFromPrevious() || n.beamCount() != 0 || n.unbeamedDurationBeats() != 2
                    || ids.size() != 3 && n.followingRestBeats() != 0) return;
            ids.add(i);
        }
        if (ids.size() != 4 || held.size() != 3 || bar.cadenceQuarterBeats() != 0) return;
        var firstBass = notes.get(held.get(0));
        var bass = notes.get(held.get(1));
        var end = notes.get(held.get(2));
        var release = notes.get(ids.get(3));
        boolean splitFlag = bass.beamCount() == 1 && bass.augmentationDots() == 1
                && end.beamCount() == 0 && end.unbeamedDurationBeats() == 1
                && bass.stemDirection() == 0 && end.stemDirection() == 0;
        if (firstBass.augmentationDots() != 0 || end.augmentationDots() != 0 || firstBass.tiedFromPrevious() || bass.tiedFromPrevious() || !end.tiedFromPrevious()
                || firstBass.unbeamedDurationBeats() != 2 || firstBass.beamCount() != 0
                || !splitFlag && (bass.beamCount() != 2 || end.beamCount() != 1) || release.followingRestBeats() != .5f
                || bass.staffStep() != firstBass.staffStep() || bass.staffStep() != end.staffStep()
                || bass.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || end.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || Math.abs(firstBass.positionInMeasure() - notes.get(ids.get(0)).positionInMeasure()) > .018
                || Math.abs(bass.positionInMeasure() - notes.get(ids.get(2)).positionInMeasure()) > .018
                || end.positionInMeasure() < bass.positionInMeasure() + .10
                || end.positionInMeasure() >= release.positionInMeasure() - .018) return;
        var found = new ArrayList<ScoreTremoloSource.Pair>();
        float unit = (bar.right() - bar.left()) * w;
        if (splitFlag && !downFlag(ink, w, h, bar.left()*w + unit*end.positionInMeasure(),
                end.pageY()*h, gap)) return;
        for (int id : held) {
            var n = notes.get(id);
            float x = bar.left() * w + unit * n.positionInMeasure();
            float y = n.pageY() * h;
            if (DottedOpenChordInk.stem(ink, w, h, x, y, y + gap * 2, gap, 1) < 0) return;
        }
        for (int i = 0; i < ids.size(); i += 2) {
            int a = ids.get(i), b = ids.get(i + 1);
            var first = notes.get(a);
            var last = notes.get(b);
            if (first.staffStep() <= bass.staffStep() || last.staffStep() <= bass.staffStep()
                    || Math.abs(first.positionInMeasure() - (.10 + i * .25)) > .12
                    || Math.abs(last.positionInMeasure() - (.35 + i * .25)) > .12) return;
            float x = bar.left() * w + unit * first.positionInMeasure();
            float rx = bar.left() * w + unit * last.positionInMeasure();
            float y = first.pageY() * h;
            if (rx - x < 4 * gap || rx - x > 9 * gap) return;
            var mark = FloatingTremoloStrokes.find(labels, ink, w, h, Math.round(x - gap), Math.round(rx + gap),
                    Math.round(y - 4 * gap), Math.round(y + 2 * gap), gap);
            if (mark == null || mark.left() < x + .7 * gap || mark.right() > rx + .85 * gap) return;
            var box = new ScoreTremoloSource.Evidence(0, mark.left() / (float) w, mark.top() / (float) h,
                    mark.right() / (float) w, mark.bottom() / (float) h);
            found.add(new ScoreTremoloSource.Pair("detached:" + a,
                    List.of(new ScoreTremoloSource.Anchor(0, a)),
                    List.of(new ScoreTremoloSource.Anchor(0, b)), 3, List.of(box),
                    ScoreTremoloSource.ClockPolicy.SHARED_DURATION));
        }
        notes.set(held.get(0), firstBass.withStemDirection(-1));
        notes.set(held.get(1), bass.withBeamDotsAndStem(0, 0, -1, 1));
        notes.set(held.get(2), end.withBeamAndStem(1, -1, 0).withFollowingRest(.5f));
        notes.set(ids.get(3), release.withFollowingRest(0));
        pairs.addAll(found);
    }


    // A detached lower eighth has a second ink trace bowing away
    // from its stem, then returning to the same shaft at the tip.
    static boolean downFlag(byte[] ink, int w, int h, float x, float y, float gap) {
        if (!(gap >= 12 && gap <= 32 && x >= 0 && x + 2*gap < w && y >= 0 && y + 3.5f*gap < h)) return false;
        for (float dx = .35f; dx <= .8f; dx += .05f) {
            int stem = Math.round(x+dx*gap), straight = 0, separated = 0, joined = 0;
            for (int j = 8; j <= 30; j++) {
                int offset = Math.round(y + gap*j*.1f)*w + stem;
                if ((ink[offset]&255) >= 160) continue;
                straight++;
                if (j < 18 && (ink[offset+Math.round(.4f*gap)]&255) >= 160) {
                    for (int i = Math.round(.65f*gap); i <= gap*1.08f; i++) {
                        if ((ink[offset+i]&255) >= 160) continue;
                        separated++;
                        break;
                    }
                }
                if (j >= 21 && (ink[offset+Math.round(.28f*gap)]&255) < 160) joined++;
            }
            if (straight >= 20 && separated >= 6 && joined >= 5) return true;
        }
        return false;
    }

    private static Duo read(List<ScoreNoteEvent> notes, List<Integer> ids, int from, int end,
            MeasureRegion bar, byte[] labels, byte[] ink, int w, int h, float gap) {
        if (end < from + 2) return null;
        var low = notes.get(ids.get(from));
        int next = from + 1;
        while (next < end && notes.get(ids.get(next)).staffStep() != low.staffStep() - 1) next++;
        boolean intact = next == end;
        if (intact && (low.stemDirection() != -1 || low.unbeamedDurationBeats() != 2 || low.beamCount() != 0)) return null;
        var fragment = intact ? low : notes.get(ids.get(next));
        var right = notes.get(ids.get(end));
        if ((!intact && (low.staffStep() != fragment.staffStep() + 1 || low.stemDirection() > 0
                || fragment.stemDirection() != 0 || fragment.beamCount() == 0
                || low.writtenAccidental() != fragment.writtenAccidental() && fragment.writtenAccidental() != 2))
                || low.clefBottomDiatonic() != right.clefBottomDiatonic() || low.augmentationDots() != 0 || right.augmentationDots() != 0) return null;
        float unit = (bar.right() - bar.left()) * w;
        float x = bar.left() * w + unit * (low.positionInMeasure() + fragment.positionInMeasure()) * .5f;
        float y = low.pageY() * h;
        if (x < 3 * gap || x + 3 * gap >= w || y < 6 * gap || y + 4 * gap >= h) return null;
        // Unrelated attacks must veto the repair. Only a faint, stemless
        // fragment below a held head can belong to the pedal lettering.
        int retained = -1;
        for (int i = from + 1; i < end; i++) {
            if (i == next) continue;
            var n = notes.get(ids.get(i));
            float nx = bar.left() * w + unit * n.positionInMeasure(), ny = n.pageY() * h;
            if (retained < 0 && n.stemDirection() == 0 && n.unbeamedDurationBeats() == 2 && n.beamCount() == 0
                    && n.writtenAccidental()==2 && n.clefBottomDiatonic()==low.clefBottomDiatonic()
                    && Math.abs(nx-x)<gap*.55f && ny<y-gap) {
                retained = ids.get(i);
                continue;
            }
            if (Math.abs(nx - x) > 2.2f * gap || ny < y + 2.5f * gap || ny + gap >= h
                    || n.stemDirection() != 0 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || aperture(ink, w, nx, ny, gap) >= gap * gap * .02) return null;
            int total = 0, black = 0;
            for (int row = Math.round(ny - gap * .38f); row <= ny + gap * .38f; row++)
                for (int col = Math.round(nx - gap * .5f); col <= nx + gap * .5f; col++) {
                    if ((ink[row * w + col] & 255) < 145) black++;
                    total++;
                }
            if (black > total * .68) return null;
        }
        float bestY = y;
        for (float cy = y - gap / 4; cy <= y + gap / 4; cy += 1) {
            if (aperture(ink, w, x, cy, gap) > aperture(ink, w, x, bestY, gap)) bestY = cy;
        }
        y = bestY;
        float rx = bar.left() * w + unit * right.positionInMeasure();
        float ry = right.pageY() * h;
        if (x < 3 * gap || rx + 2 * gap >= w || y < 6 * gap || y + 3 * gap >= h
                || Math.abs(fragment.pageY() * h - y) > gap * .8 || rx - x < 4 * gap || rx - x > 9 * gap) return null;
        var mark = FloatingTremoloStrokes.find(labels, ink, w, h, Math.round(x - gap), Math.round(rx + gap),
                Math.round(y - 5 * gap), Math.round(y), gap);
        if (mark == null || mark.left() < x + .7 * gap || mark.right() > rx + .5 * gap) return null;
        int best = 0, step = 0;
        for (int k = 3; k <= 8; k++) {
            int evidence = aperture(ink, w, x, y - k * gap / 2, gap);
            if (evidence > best) { best = evidence; step = k; }
        }
        int offset = Math.round((y - ry) * 2 / gap);
        if (best < .05 * gap * gap || offset <= 0 || offset >= step || Math.abs(low.staffStep() + offset - right.staffStep()) > 1
                || aperture(ink, w, x, y, gap) < .035 * gap * gap
                || aperture(ink, w, rx, y - offset * gap / 2, gap) < .03 * gap * gap) return null;
        float top = y - step * gap / 2;
        float rightY = y - offset * gap / 2;
        if (DottedOpenChordInk.stem(ink, w, h, x, top - gap * 1.3f, top, gap, 1) < 0
                || DottedOpenChordInk.stem(ink, w, h, rx, rightY - gap * 1.3f, rightY, gap, 1) < 0
                || DottedOpenChordInk.stem(ink, w, h, x, y, y + gap * 2, gap, -1) < 0
                && DottedOpenChordInk.stem(ink, w, h, x, y, y + gap * 2, gap, 1) < 0) return null;
        if (retained >= 0 && (notes.get(retained).staffStep()!=low.staffStep()+step
                || Math.abs(notes.get(retained).pageY()*h-top)>gap*.4f)) return null;
        return new Duo(ids.get(from), ids.get(end), retained, low.staffStep() + step, low.staffStep() + offset,
                x, y - step * gap / 2, mark);
    }

    private static int aperture(byte[] ink, int width, float x, float y, float gap) {
        int hits = 0, flank = Math.round(.56f * gap);
        for (int row = Math.round(y - .28f * gap); row <= y + .28 * gap; row++)
            for (int col = Math.round(x - .36f * gap); col <= x + .36 * gap; col++) {
                int p = row * width + col;
                if ((ink[p] & 255) >= 155 && (ink[p - flank] & 255) < 145 && (ink[p + flank] & 255) < 145) hits++;
            }
        return hits;
    }

    // A line of four detached dots below a chord can declare four attacks.
    // Require two independent, sloping strokes through its shared bare shaft.
    private static ScorePageInterpretation measured(ScorePageInterpretation page, ScoreMeterChange inherited,
            byte[] ink, int w, int h) {
        var notes = page.notes();
        if (notes.size() < 4 || w <= 0 || h <= 0 || ink == null || ink.length != (long) w * h
                || !page.tremoloSource().pairs().isEmpty()) return page;
        boolean tied = false;
        for (var note : notes) if (note.staffCount() == 1 && note.tiedFromPrevious()) {
            tied = true;
            break;
        }
        if (!tied) return page;
        List<ScoreRestEvent> rests = null;
        var removed = new java.util.BitSet();
        var revised = new java.util.HashMap<Integer, ScoreNoteEvent>();
        for (int end = notes.size(); end >= 4;) {
            int last = end;
            int bar = notes.get(last - 1).measureIndex();
            while (end > 0 && notes.get(end - 1).measureIndex() == bar) end--;
            if (last - end < 4 || last - end > 20 || bar < 0 || bar >= page.measures().size()) continue;
            var box = page.measures().get(bar);
            float width = w * (box.right() - box.left());
            // Look for two successive dyads with a common, tied ending.
            for (int i = last - 2; i >= Math.max(end + 2, last - 4); i--) {
                var a = notes.get(i);
                var b = notes.get(i + 1);
                if (!a.tiedFromPrevious() && !b.tiedFromPrevious()
                        || !eligible(a) || !eligible(b) || a.stemDirection() < 0 || b.stemDirection() < 0) continue;
                var upper = a.pageY() < b.pageY() ? a : b;
                var lower = a == upper ? b : a;
                int steps = upper.staffStep() - lower.staffStep();
                if (steps < 2 || steps > 6) continue;
                float gap = 2 * h * (lower.pageY() - upper.pageY()) / steps;
                if (!(gap >= 9 && gap <= 40) || Math.abs(a.positionInMeasure() - b.positionInMeasure()) * width > gap * .24f
                        || !paired(notes.get(i - 2), notes.get(i - 1), upper, lower, width, gap, h)) continue;
                int x = Math.round(box.left() * w + upper.positionInMeasure() * width);
                int top = Math.round(upper.pageY() * h), bottom = Math.round(lower.pageY() * h);
                if (x < gap * 2 || x + gap * 3 >= w || top < gap * 5 || bottom + gap * 3 >= h
                        || !fourDots(ink, w, x, bottom, gap)) continue;
                int shaft = shaft(ink, w, x, top, bottom, gap);
                if (shaft < 0) continue;
                int valley = doubleStroke(ink, w, shaft, top, gap);
                if (valley < 0) continue;
                ScoreRestEvent opening = null;
                if (last == i + 3 && i == end + 2 && notes.get(i + 2).articulations() == NoteArticulation.STACCATO
                        && notes.get(end).beamCount() == 1 && notes.get(end + 1).beamCount() == 1
                        && !page.clockContextSource().ownsNote(end) && !page.clockContextSource().ownsNote(end + 1))
                    opening = openingEighth(ink, w, h, box, notes.get(end), top, upper.staffStep(), gap);
                boolean clear = true;
                for (int j = i; j < last; j++) {
                    var note = notes.get(j);
                    if (page.clockContextSource().ownsNote(j) || linked(page, j)
                            || j > i + 1 && (!eligible(note) || note.tiedFromPrevious()
                            || note.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            || Math.abs(box.left() * w + note.positionInMeasure() * width - shaft) > .48f * gap
                            || Math.abs(note.pageY() * h - valley) > .86f * gap
                            || slurEndpoint(page, j)
                            || note.articulations() != 0 && (last != i + 3
                            || Math.abs(note.pageY() * h - valley) > .42f * gap + .5f
                            || !sharedDots(page, inherited, end, i, width, gap, opening != null)))) {
                        clear = false;
                        break;
                    }
                }
                if (!clear) continue;
                for (int j = i; j <= i + 1; j++) {
                    var note = notes.get(j);
                    if (note.beamCount() == 0 && note.unbeamedDurationBeats() == 1
                            && NoteOrnament.tremoloBeams(note.articulations()) == 2) continue;
                    revised.put(j, note.withBeamAndStem(0, 1, ScoreNoteEvent.DURATION_QUARTER)
                            .withArticulations(NoteOrnament.withTremolo(note.articulations(), 2)));
                }
                if (opening != null) {
                    if (rests == null) rests = new ArrayList<>(page.rests());
                    rests.add(opening);
                    for (int j = end; j < i; j++) revised.put(j, notes.get(j).withLeadingRest(.5f));
                }
                removed.set(i + 2, last);
                break;
            }
        }
        if (removed.isEmpty() && revised.isEmpty()) return page;
        var kept = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (!removed.get(i)) {
            kept.add(revised.getOrDefault(i, notes.get(i)));
            owners.add(i);
        }
        var result = page.withNotes(kept, owners);
        if (rests != null) result = result.withRests(rests);
        var clock = page.clockContextSource().withoutNoteObservations(revised.keySet()).withoutUnownedNotes(removed);
        return result.withClockContextSource(rests == null ? clock : clock.withRestCount(rests.size()));
    }

    // The preceding dyad may follow an unclaimed eighth rest. Accept only
    // one compact cluster of complete glyphs on the middle staff line.
    private static ScoreRestEvent openingEighth(byte[] ink, int w, int h, MeasureRegion box,
            ScoreNoteEvent first, int top, int step, float gap) {
        float left = box.left() * w, width = (box.right() - box.left()) * w;
        float onset = width * first.positionInMeasure();
        if (onset < 2.5f * gap || onset > 5 * gap || left + onset >= w) return null;
        int mid = Math.round(top + (step - 4) * .5f * gap);
        if (mid < 3 * gap || mid + 2 * gap >= h) return null;
        int start = -1, end = -1, row = 0;
        int limit = Math.max(Math.round(left + .8f * gap), (int) gap + 2);
        for (int x = limit; x < left + onset - gap; x++) {
            for (int y = mid - 2; y <= mid + 2; y++) {
                if (!OmrMeasurePostProcessor.isolatedEighthInk(ink, w, x, y, gap)) continue;
                if (start < 0) { start = x; row = y; }
                end = x;
            }
        }
        if (end <= start || end - start > .5f * gap) return null;
        return new ScoreRestEvent(first.measureIndex(), ((start + end) * .5f - left) / width,
                (float) row / h, 1.8f * gap / h, 0, 1, .5);
    }

    // The four dots can also mark the slash candidate as staccato. Require
    // unanimous ownership and a complete, independent count of dyad attacks.
    private static boolean sharedDots(ScorePageInterpretation page, ScoreMeterChange inherited,
            int first, int chord, float width, float gap, boolean opening) {
        var notes = page.notes();
        int bar = notes.get(chord).measureIndex();
        if ((chord - first) % 2 != 0 || bar == 0 && page.openingPickup()
                || page.measures().get(bar).cadenceQuarterBeats() != 0) return false;
        for (int i = chord; i <= chord + 2; i++)
            if (notes.get(i).articulations() != NoteArticulation.STACCATO) return false;
        for (var rest : page.rests()) if (rest.measureIndex() == bar) return false;
        var meter = inherited;
        for (var change : page.meterChanges()) if (change.measureIndex() <= bar) meter = change;
        if (meter == null) return false;
        double beats = opening ? 1.5 : 1;
        for (int i = first; i < chord; i += 2) {
            var a = notes.get(i);
            var b = notes.get(i + 1);
            if (!eligible(a) || !eligible(b) || a.stemDirection() == 0 || a.stemDirection() != b.stemDirection()
                    || a.beamCount() == 0 || a.beamCount() != b.beamCount()
                    || Math.abs(a.positionInMeasure() - b.positionInMeasure()) * width > .24f * gap
                    || (notes.get(i + 2).positionInMeasure() - b.positionInMeasure()) * width < gap) return false;
            beats += ScoreNoteTiming.writtenDurationBeats(a);
        }
        return beats == meter.quarterBeats();
    }

    private static boolean eligible(ScoreNoteEvent n) {
        return n.staffCount() == 1 && n.kind() == ScoreNoteEvent.Kind.PITCHED
                && n.visualSize() == ScoreNoteEvent.VisualSize.FULL && n.tupletDivisor() == 1
                && n.boundaryTies() == 0 && !n.crossStaffBeam() && n.augmentationDots() == 0
                && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && n.harmonicSemitones() == 0 && n.unbeamedDurationBeats() <= 1;
    }

    private static boolean paired(ScoreNoteEvent a, ScoreNoteEvent b, ScoreNoteEvent upper,
            ScoreNoteEvent lower, float width, float gap, int h) {
        var high = a.pageY() < b.pageY() ? a : b;
        var low = high == a ? b : a;
        return high.staffCount() == 1 && low.staffCount() == 1
                && high.staffStep() == upper.staffStep() && low.staffStep() == lower.staffStep()
                && Math.abs(high.pageY() - upper.pageY()) * h < .32f * gap
                && Math.abs(low.pageY() - lower.pageY()) * h < .32f * gap
                && (upper.positionInMeasure() - high.positionInMeasure()) * width > gap * 1.4f
                && Math.abs(a.positionInMeasure() - b.positionInMeasure()) * width < .28f * gap;
    }

    private static boolean slurEndpoint(ScorePageInterpretation page, int index) {
        var source = page.slurSource();
        var anchor = source.noteOrigins().get(index);
        return anchor.isPresent() && (source.spans().stream().anyMatch(s ->
                s.start().equals(anchor.get()) || s.end().equals(anchor.get()))
                || source.candidates().stream().anyMatch(s ->
                s.start().equals(anchor.get()) || s.end().equals(anchor.get())));
    }

    private static boolean linked(ScorePageInterpretation page, int index) {
        var origins = page.beamSource().noteOrigins();
        if (index >= origins.size() || origins.get(index).isEmpty()) return false;
        var origin = origins.get(index).get();
        for (var group : page.beamSource().groups())
            for (var column : group.columns()) if (column.members().contains(origin)) return true;
        return false;
    }

    private static boolean fourDots(byte[] ink, int w, int x, int y, float gap) {
        int span = Math.round(1.6f * gap), rim = Math.round(.33f * gap);
        for (int row = y + Math.round(.8f * gap); row <= y + gap * 2.1f; row++) {
            int count = 0, start = -1, first = 0, prev = 0, min = span, max = 0;
            for (int u = x - span; u <= x + span; u++) {
                if ((ink[row * w + u] & 255) < 150) {
                    if (start < 0) start = u;
                } else if (start >= 0) {
                    int mid = (u + start) / 2;
                    if (u - start >= gap * .17f && u - start <= gap * .56f
                            && (ink[(row - rim) * w + mid] & 255) > 160
                            && (ink[(row + rim) * w + mid] & 255) > 160) {
                        if (count == 0) first = mid;
                        else {
                            min = Math.min(min, mid - prev);
                            max = Math.max(max, mid - prev);
                        }
                        prev = mid;
                        count++;
                    }
                    start = -1;
                }
            }
            if (count == 4 && min >= .38f * gap && max <= .85f * gap && max <= min * 1.6f
                    && Math.abs(first + prev - 2 * x) < .8f * gap) return true;
        }
        return false;
    }

    private static int shaft(byte[] ink, int w, int x, int top, int bottom, float gap) {
        int y = top - Math.round(gap * 2.5f), best = -1, left = -1, right = -1;
        for (int u = x + Math.round(.3f * gap); u <= x + .86f * gap; u++) {
            int hits = 0;
            for (int v = y; v <= bottom; v++) if ((ink[v * w + u] & 255) < 165) hits++;
            if (hits > .9f * (bottom - y) && hits > best) { best = hits; left = right = u; }
            else if (hits == best) right = u;
        }
        return (left + right) / 2;
    }

    private static int doubleStroke(byte[] ink, int w, int x, int top, float gap) {
        int near = Math.round(.18f * gap), far = Math.round(.50f * gap);
        int separation = Math.round(.43f * gap);
        int left = valley(ink, w, x, top, gap, near, far, separation, -1);
        int right = valley(ink, w, x, top, gap, near, far, separation, 1);
        if (right >= 0 && left >= 0 && left < right && separation > 2) {
            // A staff line can win over the true valley on one side.
            // Recheck both sides at the same adjacent pixel spacing.
            left = valley(ink, w, x, top, gap, near, far, separation - 1, -1);
            right = valley(ink, w, x, top, gap, near, far, separation - 1, 1);
        }
        if (right < 0 || left - right < .16f * gap || left - right > .84f * gap) return -1;
        // A bridge to another shaft takes precedence over a tremolo.
        for (int side = -1; side <= 1; side += 2) {
            int depth = 0;
            for (int y = top - Math.round(3.4f * gap); y < top - gap * .8f; y++) {
                int dark = 0, span = Math.round(.50f * gap);
                for (int u = 0; u < span; u++) {
                    int xx = x + side * (Math.round(.92f * gap) + u);
                    if ((ink[y * w + xx] & 255) < 155) dark++;
                }
                if (dark < span * .8f) depth = 0;
                else if (++depth > .37f * gap) return -1;
            }
        }
        return (left + right) / 2;
    }

    private static int valley(byte[] ink, int w, int x, int top, float gap,
                              int near, int far, int separation, int side) {
        // The light gap between the inclined strokes rises across the shaft.
        int best = -1, bestContrast = 0;
        for (int y = top - Math.round(1.2f * gap); y >= top - gap * 2.6f; y--) {
            int contrast = 0, hits = 0, apertures = 0;
            for (int u = near; u <= far; u++) {
                int p = (y - Math.round(.5f * (u - near) * side)) * w + x + side * u;
                int upper = ink[p - separation * w] & 255;
                int lower = ink[p + separation * w] & 255;
                if (upper > 155 || lower > 155) continue;
                hits++;
                int light = (ink[p] & 255) - Math.max(upper, lower);
                if (light > 38) apertures++;
                contrast += light;
            }
            int count = far - near + 1;
            if (hits >= .75f * count && apertures >= .28f * count
                    && contrast > count * 35 && contrast > bestContrast) {
                bestContrast = contrast;
                best = y - Math.round(.25f * (far - near) * side);
            }
        }
        return best;
    }
}
