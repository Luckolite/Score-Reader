// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

final class HeldBassRest {
    private HeldBassRest() {}
    private record Bar(List<Integer> ids, ScoreNoteEvent held, ScoreRestEvent rest, BitSet remove) {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, int width, int height,
            List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || width < 2L * height || height < 100 || gray.length != (long) width * height
                || score.notes().size() > 1024 || score.measures().size() > 64 || staffs.size() != 2
                || staffs.get(1).index() != 1 || score.meterChanges().size() > 1
                || (!score.meterChanges().isEmpty() && score.meterChanges().get(0).quarterBeats() != 3))
            return score;
        if (score.notes().stream().filter(n -> n.staffIndex() == 1 && n.staffStep() == 5
                && n.stemDirection() == 0 && n.positionInMeasure() >= .5f).limit(2).count() < 2) return score;
        var bars = new java.util.HashMap<Integer, Bar>();
        for (int m = 0; m < score.measures().size(); m++) {
            var result = read(score, m, gray, width, height, staffs.get(1));
            if (result != null) bars.put(m, result);
        }
        if (bars.size() < 2) return score;
        var removed = new BitSet();
        var notes = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            var b = bars.get(n.measureIndex());
            if (b == null || !b.ids.contains(i)) {
                notes.add(n);
                owners.add(i);
            } else if (b.ids.get(0) == i) {
                notes.add(b.held);
                owners.add(-1);
                removed.or(b.remove);
            }
        }
        if (score.clockContextSource().voiceGroups().stream().anyMatch(
                group -> group.restIndices().stream().anyMatch(removed::get))) return score;
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < score.rests().size(); i++) if (!removed.get(i)) rests.add(score.rests().get(i));
        for (int m = 0; m < score.measures().size(); m++) if (bars.containsKey(m)) rests.add(bars.get(m).rest);
        return score.withNotes(notes, owners).withRests(rests).withClockContextSource(score.clockContextSource()
                .afterNoteInsertions(owners).withoutRestAliases(removed).withRestCount(rests.size()));
    }

    private static Bar read(ScorePageInterpretation score, int m, byte[] g, int w, int h,
            PlayingTechniqueDetector.Staff staff) {
        var bar = score.measures().get(m);
        float gap = staff.gap();
        if (bar.cadenceQuarterBeats() != 0 || !(gap >= 12 && gap <= 30)) return null;
        var ids = new ArrayList<Integer>();
        float onset = 1;
        float anchor = Float.NaN;
        var attacks = new ArrayList<Float>();
        ScoreNoteEvent rest = null;
        float span = (bar.right() - bar.left()) * w;
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.measureIndex() != m) continue;
            if (n.staffCount() != 2) return null;
            if (n.staffIndex() == 0) {
                if (!ScoreNoteTiming.grace(n)) {
                    onset = Math.min(onset, n.positionInMeasure());
                    attacks.add(n.positionInMeasure());
                }
                continue;
            }
            if (n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.augmentationDots() != 0
                    || n.tupletDivisor() != 1 || n.beamCount() != 0 || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.articulations() != 0 || n.octaveShift() != 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY) return null;
            ids.add(i);
            if (n.positionInMeasure() < .5f) {
                if (n.unbeamedDurationBeats() == 2) anchor = n.positionInMeasure();
                continue;
            }
            if (rest != null || n.stemDirection() != 0 || n.unbeamedDurationBeats() != 1
                    || n.staffStep() != 5 || n.positionInMeasure() > .85f) return null;
            rest = n;
        }
        if (rest == null || ids.size() > 3 || onset >= .35f || rest.positionInMeasure() - onset < .35f) return null;
        int rx = Math.round(bar.left() * w + span * rest.positionInMeasure()), ry = Math.round(rest.pageY() * h);
        if (!hook(g, w, h, rx, ry, gap)) return null;
        // With an inferred meter, require six independent attacks in the other staff.
        if (score.meterChanges().isEmpty()) {
            attacks.sort(Float::compare);
            float previous = -1;
            int columns = 0;
            for (float value : attacks) {
                if ((value - previous) * span > .8f * gap) {
                    previous = value;
                    columns++;
                }
            }
            if (columns != 6) return null;
        }
        if (Float.isFinite(anchor)) {
            if (Math.abs(anchor - onset) * span > gap * .6f) return null;
            onset = anchor;
        }
        int x = Math.round(bar.left() * w + span * onset);
        if (x < 5 * gap || x + 5 * gap >= w) return null;
        var grid = HollowStemPairs.locate(g, w, h, x, staff, 1.8f);
        if (grid == null) return null;
        gap = grid.gap();
        ScoreNoteEvent candidate = null;
        for (int step = -4; step <= 10; step++) {
            int y = Math.round(grid.bottom() - step * gap / 2);
            if (y < 4 * gap || y + 4 * gap >= h) continue;
            if (HollowStemPairs.open(g, w, x, y, gap) == 0
                    && HollowStemPairs.open(g, w, x, y, gap * 1.27f) == 0) continue;
            boolean up = HollowStemPairs.shaft(g, w, x, gap, 1, Math.round(y - 2.7f * gap), y);
            boolean down = HollowStemPairs.shaft(g, w, x, gap, -1, y, Math.round(y + 2.7f * gap));
            if (up == down || candidate != null) return null;
            candidate = new ScoreNoteEvent(m, onset, step, 1, 2, (float) y / h, false, 0, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2).withClef(ScoreNoteEvent.CLEF_BASS)
                    .withStemDirection(up ? 1 : -1).withFollowingRest(1);
        }
        if (candidate == null) return null;
        for (int i : ids) {
            var n = score.notes().get(i);
            if (n != rest && (Math.abs(n.positionInMeasure() - onset) * span > gap * .6f
                    || Math.abs(n.staffStep() - candidate.staffStep()) > 1
                    || n.stemDirection() != candidate.stemDirection())) return null;
        }
        var removed = new BitSet();
        boolean collision = false;
        for (int i = 0; i < score.rests().size(); i++) {
            var r = score.rests().get(i);
            if (r.measureIndex() != m || r.staffIndex() != 1) continue;
            float offset = (onset - r.positionInMeasure()) * span;
            if (m != 0 || r.kind() != ScoreRestEvent.Kind.LITERAL || r.durationBeats() > 1
                    || r.pageHeight() * h < 2 * gap || offset < -.4f * gap || offset > 3 * gap) return null;
            if (Math.abs(offset) < .5f * gap) collision = true;
            removed.set(i);
        }
        if (!removed.isEmpty() && !collision) return null;
        return new Bar(ids, candidate, new ScoreRestEvent(m, rest.positionInMeasure(), rest.pageY(),
                2.2f * gap / h, 1, 2, 1), removed);
    }

    private static boolean hook(byte[] g, int w, int h, int x, int y, float gap) {
        if (x < gap * 2 || x + gap * 2 >= w || y < gap || y + gap * 2.5f >= h) return false;
        int toe = 0, clear = 0, diagonal = 0;
        for (int j = 0; j < 10; j++) {
            int rx = Math.round(x + (.5f - j * .11f) * gap);
            int ry = Math.round(y + (j - 5) * .1f * gap);
            if ((g[ry*w+rx]&255) < 155) diagonal++;
            int left = Math.round(x - .67f * gap);
            if ((g[Math.round(y + (.45f + j * .08f) * gap)*w+left]&255) < 155) toe++;
            if ((g[Math.round(y + (1.65f + j * .055f) * gap)*w+left]&255) >= 155) clear++;
        }
        return toe >= 6 && clear >= 6 && diagonal >= 7;
    }
}
