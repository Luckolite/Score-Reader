// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;

/** Resolve an ambiguous inner note against the local slope of a repeating ledger voice. */
final class InwardLedgerVoice {
    private InwardLedgerVoice() {}

    static List<ScoreNoteEvent> apply(List<ScoreNoteEvent> notes, List<MeasureRegion> measures,
            byte[] g, int w, int h) {
        if (g == null || w < 2L * h || h < 100 || g.length != (long) w * h || notes.size() > 1024) return notes;
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            int sign = n.staffIndex() == 1 ? 1 : -1;
            if (sign * (n.staffStep() - 4) < 10 || n.stemDirection() != -sign || !plain(n)
                    || n.beamCount() != 0 || n.unbeamedDurationBeats() != 1 || n.augmentationDots() != 0
                    || n.articulations() != 0 || n.boundaryTies() != 0 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || n.measureIndex() >= measures.size()) continue;
            var bar = measures.get(n.measureIndex());
            float span = (bar.right() - bar.left()) * w;
            var peers = new ArrayList<ScoreNoteEvent>();
            int expected = sign > 0 ? -4 : 12;
            for (var other : notes) {
                if (other.measureIndex() != n.measureIndex() || other.staffIndex() == n.staffIndex()
                        || other.stemDirection() != -sign || other.staffStep() != expected || !plain(other)) continue;
                peers.add(other);
            }
            if (peers.size() < 3) continue;
            peers.sort(java.util.Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
            var first = peers.get(0);
            var last = peers.get(peers.size() - 1);
            float length = (last.positionInMeasure() - first.positionInMeasure()) * span;
            float slope = (last.pageY() - first.pageY()) * h / length;
            if (length < 60 || Math.abs(slope) > .04f) continue;
            int x = Math.round(bar.left() * w + n.positionInMeasure() * span), y = Math.round(n.pageY() * h);
            float gap = spacing(g, w, h, x, y, sign);
            if (gap == 0 || length < 5 * gap || Math.abs(first.pageY() * h - y
                    - slope * (first.positionInMeasure() - n.positionInMeasure()) * span) > .2f * gap) continue;
            int clef = first.clefBottomDiatonic();
            boolean consistent = true;
            for (var peer : peers) {
                float offset = (peer.positionInMeasure() - n.positionInMeasure()) * span;
                if (Math.abs(offset) < gap || peer.clefBottomDiatonic() != clef
                        || Math.abs(peer.pageY() * h - y - slope * offset) > .2f * gap) consistent = false;
            }
            if (!consistent) continue;
            var fixed = new ArrayList<>(notes);
            fixed.set(i, new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), expected, 1 - n.staffIndex(),
                    2, n.pageY(), false, 0, 0, n.writtenAccidental(), 1).withClef(clef).withStemDirection(-sign));
            return fixed;
        }
        return notes;
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.staffCount() == 2 && !n.tiedFromPrevious() && !n.crossStaffBeam() && n.tupletDivisor() == 1
                && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.octaveShift() == 0 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
    }

    private static float spacing(byte[] g, int w, int h, int x, int y, int sign) {
        // The second ledger runs through the head, the first is a shorter isolated rule.
        if (x < 42 || x + 42 >= w || y < 40 || y + 40 >= h) return 0;
        int width = extent(g, w, x, y);
        for (int gap = 10; gap <= 32; gap++) {
            if (width < gap * 1.65f || width > gap * 2.65f) continue;
            int row = y - sign * gap;
            int line = extent(g, w, x, row);
            if (line < 1.65f * gap || line > 2.65f * gap || extent(g, w, x, row - sign) < 1.55f * gap
                    || extent(g, w, x, row + sign * Math.round(.3f * gap)) > gap) continue;
            return gap;
        }
        return 0;
    }

    private static int extent(byte[] g, int w, int x, int y) {
        int start = y * w + x, a = 0, b = 0;
        while (a < 40 && (g[start-a] & 255) < 155) a++;
        while (b < 40 && (g[start+b] & 255) < 155) b++;
        return Math.min(a, b) * 2;
    }
}
