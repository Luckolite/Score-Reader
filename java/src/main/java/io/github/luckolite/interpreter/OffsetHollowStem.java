// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Handwritten open heads can have a downstem attached on their right edge. */
final class OffsetHollowStem {
    private OffsetHollowStem() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] gray, byte[] raw,
            int width, int height, List<PlayingTechniqueDetector.Staff> rows) {
        if (gray == null || raw == null || gray == raw || gray.length != (long) width * height
                || raw.length != gray.length || rows.size() < 3) return score;
        var context = score.clockContextSource();
        if (context.noteCount() != score.notes().size()) return score;
        var notes = new ArrayList<>(score.notes());
        var changed = new HashSet<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffCount() < 3 || n.stemDirection() != 0
                    || n.beamCount() != 0 || n.unbeamedDurationBeats() != 4 || n.tupletDivisor() != 1
                    || n.augmentationDots() != 0 || n.tiedFromPrevious() || n.boundaryTies() != 0
                    || n.crossStaffBeam() || context.ownsNote(i)) continue;
            var bar = score.measures().get(n.measureIndex());
            float x = width * (bar.left() + n.positionInMeasure() * (bar.right() - bar.left()));
            float y = height * n.pageY();
            for (var row : rows) {
                float g = row.gap();
                if (row.index() != n.staffIndex() || row.count() != n.staffCount()
                        || row.bottom() / height < bar.top() || row.top() / height > bar.bottom()
                        || Math.abs(y - (row.bottom() - n.staffStep() * g / 2)) > .8f * g
                        || x - bar.left() * width < 1.6f * g || bar.right() * width - x < 2.6f * g) continue;
                if (read(gray, width, height, Math.round(x), Math.round(y), g)
                        && read(raw, width, height, Math.round(x), Math.round(y), g)) {
                    notes.set(i, n.withBeamAndStem(0, -1, 2));
                    changed.add(i);
                }
                break;
            }
        }
        return changed.isEmpty() ? score : score.withNotes(notes, java.util.stream.IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(context.withoutNoteObservations(changed));
    }

    static boolean read(byte[] raster, int width, int height, int x, int y, float g) {
        int rx = Math.round(1.55f * g), ry = Math.round(.85f * g);
        int left = x - rx, top = y - ry, w = 2 * rx + 1, h = 2 * ry + 1;
        if (g < 7 || g > 28 || left < 0 || top < 0 || left + w > width
                || y + 3 * g >= height) return false;
        var inverse = new byte[w * h];
        for (int v = 0; v < h; v++) for (int u = 0; u < w; u++)
            inverse[v * w + u] = (byte) ~raster[(top + v) * width + left + u];
        int[] right = {-1};
        new PrintedInkComponents().scan(inverse, w, 0, 0, w, h, 95, (l,t,r,b,count) -> {
            if (l > 0 && t > 0 && r < w && b < h && r-l >= .86f*g && r-l <= 1.75f*g
                    && b-t >= .3f*g && b-t <= .85f*g && count >= .25f*g*g
                    && Math.abs((l+r)/2f-rx) <= .55f*g && Math.abs((t+b)/2f-ry) <= .38f*g)
                right[0] = left+r;
            return true;
        });
        if (right[0] < 0) return false;
        int reach = Math.round(.38f*g), span = Math.round(2.45f*g);
        for (int u = Math.max(x+Math.round(.5f*g),right[0]-2);
                u <= Math.min(x+Math.round(1.32f*g),right[0]+Math.round(.35f*g)); u++) {
            if (u-reach < 0 || u+reach >= width) continue;
            int covered = 0, narrow = 0, rows = 0, narrowRows = 0;
            for (int v = Math.round(.45f*g); v <= span; v++) {
                int mass = 0;
                for (int dx = -reach; dx <= reach; dx++)
                    if ((raster[(y+v)*width+u+dx]&255) < 160) mass++;
                boolean ink = false;
                for (int dx = -2; dx <= 2; dx++)
                    ink |= (raster[(y+v)*width+u+dx]&255) < 160;
                if (ink) covered++;
                rows++;
                if (v >= .8f*g) {
                    narrowRows++;
                    if (mass <= Math.max(4,.45f*g)) narrow++;
                }
            }
            if (covered >= .90f*rows && narrow >= .76f*narrowRows) return true;
        }
        return false;
    }
}
