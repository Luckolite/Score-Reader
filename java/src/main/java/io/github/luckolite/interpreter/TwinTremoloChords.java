// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Two repeated detached tremolos can share their first attack with a held voice. */
final class TwinTremoloChords {
    private TwinTremoloChords() {}

    private record Duo(int first, int last, int retained, int topStep, int rightStep,
                       float x, float topY, FloatingTremoloStrokes.Mark mark) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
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
}
