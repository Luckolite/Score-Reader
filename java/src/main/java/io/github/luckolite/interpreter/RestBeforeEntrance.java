// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Distinguish a quarter rest from a flagged note before a late entrance. */
final class RestBeforeEntrance {
    private RestBeforeEntrance() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange initial, byte[] gray, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = score.notes();
        if (gray == null || gray.length != (long) w * h || score.rests().size() < 2) return score;
        ArrayList<ScoreNoteEvent> fixed = null;
        ArrayList<ScoreRestEvent> rests = null;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.stemDirection() != 0 || n.beamCount() != 1 || n.leadingRestBeats() <= 0
                    || n.followingRestBeats() <= 0 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.articulations() != 0 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.staffCount() != staffs.size()
                    || n.staffIndex() < 0 || n.staffIndex() >= staffs.size()) continue;
            var bar = score.measures().get(n.measureIndex());
            float gap = staffs.get(n.staffIndex()).gap();
            float span = w * (bar.right() - bar.left());
            int x = Math.round(bar.left() * w + span * n.positionInMeasure());
            int y = Math.round(n.pageY() * h);
            if (!hook(gray, w, h, x, y, gap)) continue;
            int next = -1;
            for (int j = 0; j < notes.size(); j++) {
                var other = notes.get(j);
                if (j == i || other.staffIndex() != n.staffIndex() || other.measureIndex() != n.measureIndex()) continue;
                if (next >= 0 || other.stemDirection() == 0 || other.positionInMeasure() <= n.positionInMeasure()
                        || other.positionInMeasure() < .7f || other.leadingRestBeats() != 0
                        || other.followingRestBeats() != 0 || other.tupletDivisor() != 1) {
                    next = -1;
                    break;
                }
                next = j;
            }
            if (next < 0) continue;
            var attack = notes.get(next);
            double before = 0, after = 0;
            for (var rest : score.rests()) {
                if (rest.measureIndex() != n.measureIndex() || rest.staffIndex() != n.staffIndex()) continue;
                if (rest.isFullMeasure() || rest.positionInMeasure() >= attack.positionInMeasure()
                        || Math.abs(rest.positionInMeasure() - n.positionInMeasure()) * span < gap) {
                    before = -1;
                    break;
                }
                if (rest.positionInMeasure() < n.positionInMeasure()) before += rest.durationBeats();
                else after += rest.durationBeats();
            }
            if (before != n.leadingRestBeats() || after != n.followingRestBeats()) continue;
            float silence = (float) (before + 1 + after);
            if (n.measureIndex() == 0 && score.openingPickup()) continue;
            float length = initial == null ? 4 : initial.quarterBeats();
            for (var meter : score.meterChanges())
                if (meter.measureIndex() <= n.measureIndex()) length = meter.quarterBeats();
            if (silence + ScoreNoteTiming.writtenDurationBeats(attack) != length) continue;
            if (fixed == null) {
                fixed = new ArrayList<>(notes);
                rests = new ArrayList<>(score.rests());
            }
            fixed.set(i, null);
            fixed.set(next, attack.withLeadingRest(silence));
            rests.add(new ScoreRestEvent(n.measureIndex(), n.positionInMeasure(), n.pageY(), gap * 2 / h,
                    n.staffIndex(), n.staffCount(), 1));
        }
        if (fixed == null) return score;
        var keep = new ArrayList<Integer>();
        for (int i = 0; i < fixed.size(); i++) if (fixed.get(i) != null) keep.add(i);
        fixed.removeIf(java.util.Objects::isNull);
        // The existing rest indices own clock observations. Append new rests.
        return score.withNotes(fixed, keep).withRests(rests).withClockContextSource(
                score.clockContextSource().afterNoteInsertions(keep).withRestCount(rests.size()));
    }

    // The two lobes are joined by a narrow diagonal. A vertical shaft or
    // continuous filled body is not sufficient.
    private static boolean hook(byte[] g, int w, int h, int x, int y, float gap) {
        if (!(gap >= 10 && gap <= 40) || x < gap || x + gap >= w || y < gap || y + 2 * gap >= h) return false;
        int narrow = 0, broad = 0;
        float first = 0, last = 0;
        for (int i = Math.round(gap * .3f); i <= Math.round(gap * 1.3f); i++) {
            int count = 0, sum = 0;
            for (int j = -Math.round(.85f * gap); j <= .35f * gap; j++) {
                if ((g[(y + i) * w + x + j] & 255) >= 175) continue;
                count++;
                sum += j;
            }
            if (count == 0) return false;
            float center = sum / (count * gap);
            if (i < .94f * gap && count <= .3f * gap && center < -.07f && center > -.6f) {
                if (narrow == 0) first = center;
                last = center;
                narrow++;
            }
            if (i >= gap && count >= .48f * gap && center < -.2f) broad++;
        }
        return narrow >= .32f * gap && broad >= .14f * gap && last - first > .1f;
    }
}
