// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Verify an isolated rest bulb by its descending tail and a second impression in the same staff. */
final class RepeatedRestTail {
    private RepeatedRestTail() {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] g, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (g == null || w <= 0 || h <= 0 || g.length != (long) w * h || notes.size() > 512) return page;
        var drop = new BitSet();
        int comparisons = 0;
        var rests = new ArrayList<>(page.rests());
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != staffs.size() || n.stemDirection() != 0 || n.beamCount() < 2
                    || n.staffStep() < 4 || n.staffStep() > 9 || n.crossStaffBeam() || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.articulations() != 0 || n.augmentationDots() != 0
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY || n.tupletDivisor() != 1
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.leadingRestBeats() > 0 || page.clockContextSource().ownsNote(i)) continue;
            float gap = staffs.get(n.staffIndex()).gap();
            if (!(gap >= 10 && gap <= 32)) continue;
            var bar = page.measures().get(n.measureIndex());
            float width = (bar.right() - bar.left()) * w;
            int x = Math.round(bar.left() * w + n.positionInMeasure() * width), y = Math.round(n.pageY() * h);
            if (x < gap || x + gap >= w || y < gap || y + 2.2f * gap >= h || !tail(g, w, x, y, gap)) continue;
            if (notes.stream().anyMatch(a -> a != n && a.staffIndex() == n.staffIndex()
                    && a.measureIndex() == n.measureIndex() && Math.abs(a.pageY() * h - y) < 2 * gap
                    && Math.abs(a.positionInMeasure() - n.positionInMeasure()) * width < gap)) continue;
            // Older prints may pair a reflected quarter rest with a regular eighth.
            boolean peer = false;
            for (var r : page.rests()) {
                if (n.followingRestBeats() != 1 || r.measureIndex() != n.measureIndex() || r.staffIndex() != n.staffIndex()
                        || r.durationBeats() != 1 || Math.abs(r.pageY() * h - y) > gap) continue;
                float dx = width * (r.positionInMeasure() - n.positionInMeasure());
                if (dx <= 1.5f * gap || dx >= 6 * gap) continue;
                if (++comparisons > 32) return page;
                if (match(g, w, x, y, x + dx, gap, -1)) {
                    peer = true;
                    break;
                }
            }
            if (!peer && n.followingRestBeats() == 0 && notes.stream().anyMatch(a ->
                    a.measureIndex() == n.measureIndex() && a.staffIndex() == n.staffIndex()
                    && a.stemDirection() == -1 && a.unbeamedDurationBeats() >= 2 && (a.pageY() * h - y) > 2 * gap
                    && Math.abs(a.positionInMeasure() - n.positionInMeasure()) * width < gap)) {
                // A held lower voice may align each rest with the start of a sustained chord.
                for (var a : notes) {
                    if (a.staffIndex() != n.staffIndex() || a.measureIndex() != n.measureIndex()
                            || a.stemDirection() != -1 || a.unbeamedDurationBeats() < 2 || (a.pageY() * h - y) < 2 * gap) continue;
                    float dx = width * (a.positionInMeasure() - n.positionInMeasure());
                    if (Math.abs(dx) < 3 * gap) continue;
                    if (++comparisons > 32) return page;
                    if (!match(g, w, x, y, x + dx, gap, 1)) continue;
                    peer = true;
                    break;
                }
            }
            if (!peer || rests.stream().anyMatch(r -> r.measureIndex() == n.measureIndex()
                    && r.staffIndex() == n.staffIndex() && Math.abs(r.positionInMeasure() - n.positionInMeasure()) * width < gap))
                continue;
            drop.set(i);
            // An unassigned gap above a sounding bass must not interrupt the held voice.
            if (n.followingRestBeats() > 0) rests.add(new ScoreRestEvent(n.measureIndex(), n.positionInMeasure(), (y + .65f * gap) / h,
                    1.8f * gap / h, n.staffIndex(), n.staffCount(), .5));
        }
        if (drop.isEmpty()) return page;
        var keep = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (!drop.get(i)) {
            keep.add(notes.get(i));
            owners.add(i);
        }
        return page.withNotes(keep, owners).withRests(rests).withClockContextSource(
                page.clockContextSource().withoutUnownedNotes(drop).withRestCount(rests.size()));
    }

    private static boolean tail(byte[] g, int w, int x, int y, float gap) {
        int hits = 0;
        for (int v = Math.round(.65f * gap); v <= 1.32f * gap; v++) {
            int left = 0, right = 0;
            for (int u = -Math.round(.5f * gap); u <= .9f * gap; u++) {
                if ((g[(y + v) * w + x + u] & 255) >= 180) continue;
                if (u < .10f * gap) left++;
                else right++;
            }
            if (left == 0 && right >= .08f * gap && right <= .36f * gap) hits++;
        }
        if (hits < .32f * gap) return false;
        // A stem continuing below the putative tail belongs to a note.
        for (int v = Math.round(1.52f * gap); v < 2.2f * gap; v++) {
            boolean clear = true;
            for (int u = 0; u <= .9f * gap; u++)
                if ((g[(y + v) * w + x + u] & 255) < 180) clear = false;
            if (clear) return true;
        }
        return false;
    }

    private static boolean match(byte[] g, int w, int x, int y, float center, float gap, int dir) {
        int radius = Math.round(.9f * gap), step = Math.max(1, Math.round(.10f * gap));
        for (int u = Math.round(center) - radius; u <= Math.round(center) + radius; u++) {
            if (u < radius || u + radius >= w) continue;
            for (int v = -Math.round(.13f * gap); v <= .13f * gap; v++) {
                long a = 0, b = 0, aa = 0, bb = 0, ab = 0, count = 0;
                for (int j = -Math.round(.44f * gap); j <= 1.6f * gap; j += step) {
                    for (int i = -Math.round(.65f * gap); i <= radius; i += step) {
                        int p = g[(y + j) * w + x + i] & 255, q = g[(y + j + v) * w + u + i * dir] & 255;
                        a += p;
                        b += q;
                        aa += p * p;
                        bb += q * q;
                        ab += p * q;
                        count++;
                    }
                }
                if (count * ab - a * b > .81 * Math.sqrt((double) (count * aa - a * a) * (count * bb - b * b)))
                    return true;
            }
        }
        return false;
    }
}
