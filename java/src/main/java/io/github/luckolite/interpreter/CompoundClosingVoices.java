// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;

/** Recover independently flagged closing attacks in opposed compound voices. */
final class CompoundClosingVoices {
    private CompoundClosingVoices() {}

    static ScorePageInterpretation apply(ScorePageInterpretation score, ScoreMeterChange inherited,
            byte[] gray, byte[] raw, int w, int h, List<PlayingTechniqueDetector.Staff> rows) {
        if (gray == null || raw == null || gray == raw || gray.length != (long) w * h
                || raw.length != gray.length || rows.size() < 3 || score.rests().size() < 2
                || score.notes().size() > 4096) return score;
        var notes = score.notes();
        int pianoTop = MixedStaffBrace.independentBassLimit(rows, score, raw, gray, w, h);
        var context = score.clockContextSource();
        var blocked = new BitSet();
        var beams = score.beamSource().resolve();
        for (var group : beams.groups()) for (var col : group.columns()) col.owners().forEach(blocked::set);
        for (var col : beams.detachedColumns()) col.owners().forEach(blocked::set);
        var restored = new HashMap<Integer, ScoreNoteEvent>();
        for (var rest : score.rests()) {
            int bar = rest.measureIndex();
            if (bar < 0 || bar >= score.measures().size() || (bar == 0 && score.openingPickup())
                    || rest.staffCount() < 3 || rest.durationBeats() != .5
                    || rest.positionInMeasure() < .55f || rest.positionInMeasure() > .8f) continue;
            var meter = inherited;
            for (var change : score.meterChanges()) if (change.measureIndex() <= bar) meter = change;
            var bounds = score.measures().get(bar);
            if (meter == null || meter.numerator() != 6 || meter.denominator() != 8
                    || bounds.cadenceQuarterBeats() != 0) continue;
            var frame = rows.stream().filter(r -> r.index() == rest.staffIndex() && r.count() == rest.staffCount()
                    && r.top() >= bounds.top() * h && r.bottom() <= bounds.bottom() * h).findFirst().orElse(null);
            if (frame == null || frame.gap() < 9 || frame.gap() > 24) continue;
            var lane = new ArrayList<Integer>();
            for (int i = 0; i < notes.size(); i++) {
                var n = notes.get(i);
                if (n.measureIndex() == bar && n.staffIndex() == rest.staffIndex() && n.staffCount() == rest.staffCount())
                    lane.add(i);
            }
            if (lane.size() < 4 || lane.size() > 12) continue;
            int last = lane.stream().max(java.util.Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()))
                    .orElse(-1);
            var n = notes.get(last);
            if (!plain(n, pianoTop) || blocked.get(last) || context.ownsNote(last)
                    || n.positionInMeasure() < .78f || n.positionInMeasure() - rest.positionInMeasure() < .08f)
                continue;
            float left = bounds.left() * w, span = (bounds.right() - bounds.left()) * w;
            float g = frame.gap(), aperture = Math.max(.026f, 1.25f * g / span);
            if (lane.stream().anyMatch(i -> i != last && n.positionInMeasure() - notes.get(i).positionInMeasure() < aperture)
                    || lane.stream().noneMatch(i -> notes.get(i).positionInMeasure() < rest.positionInMeasure() - .10f))
                continue;
            int x = Math.round(left + span * n.positionInMeasure()), y = Math.round(h * n.pageY());
            var a = new LoopedDownFlags.Ink(gray, w, h, g);
            var b = new LoopedDownFlags.Ink(raw, w, h, g);
            if (sharedEnding(a, x, y) && sharedEnding(b, x, y)) {
                restored.put(last, n.withBeamAndStem(1, -n.stemDirection(), 0));
            } else if (n.stemDirection() == 1 && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && n.staffStep() >= 2 && n.octaveShift() == 0
                    && separateLowerEnding(a, x, y) && separateLowerEnding(b, x, y)) {
                int lowerY = y + a.dx(1);
                var lower = new ScoreNoteEvent(n.measureIndex(), n.positionInMeasure(), n.staffStep() - 2,
                        n.staffIndex(), n.staffCount(), lowerY / (float) h, false)
                        .withBeamAndStem(1, -1, 0).withClef(n.clefBottomDiatonic());
                restored.put(last, lower);
            }
        }
        if (restored.isEmpty()) return score;
        var edited = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) {
            edited.add(notes.get(i));
            owners.add(i);
            var second = restored.get(i);
            if (second == null) continue;
            edited.add(second);
            owners.add(-1);
        }
        return score.withNotes(edited, owners).withClockContextSource(context.afterNoteInsertions(owners));
    }

    private static boolean plain(ScoreNoteEvent n, int pianoTop) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && (n.clefBottomDiatonic() != ScoreNoteEvent.CLEF_BASS || n.staffIndex() < pianoTop)
                && n.tupletDivisor() == 1
                && n.beamCount() == 1 && n.augmentationDots() == 0 && n.unbeamedDurationBeats() == 0
                && Math.abs(n.stemDirection()) == 1 && n.leadingRestBeats() == 0 && n.followingRestBeats() == 0
                && !n.crossStaffBeam() && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.articulations() == 0;
    }

    private static boolean sharedEnding(LoopedDownFlags.Ink ink, int x, int y) {
        return OpposedCompoundAttacks.attachedFlags(ink, x, y, -1) == 1
                && OpposedCompoundAttacks.attachedFlags(ink, x, y, 1) == 1
                && body(ink, x, y)
                && !body(ink, x, y - ink.dx(1)) && !body(ink, x, y + ink.dx(1));
    }

    private static boolean separateLowerEnding(LoopedDownFlags.Ink ink, int x, int y) {
        int lower = y + ink.dx(1);
        return OpposedCompoundAttacks.attachedFlags(ink, x, y, -1) == 1
                && OpposedCompoundAttacks.attachedFlags(ink, x, lower, 1) == 1
                && body(ink, x, y) && body(ink, x, lower)
                && !body(ink, x, y + ink.dx(.55))
                && !body(ink, x, lower + ink.dx(.64)) && !possibleAccidental(ink, x, lower);
    }
    // A newly admitted pitch cannot inherit the original head's accidental.
    private static boolean possibleAccidental(LoopedDownFlags.Ink ink, int x, int y) {
        int radius = ink.dx(.6);
        for (int u = x - ink.dx(2.6); u <= x - ink.dx(.82); u++) {
            int hits = 0;
            for (int v = y - radius; v <= y + radius; v++) if (ink.band(v, u - 1, u + 1, 130) > 0) hits++;
            if (hits >= .65 * (2 * radius + 1)) return true;
        }
        return false;
    }

    // One compact body has several rows of dark lateral ink beyond the thin shaft.
    // Ignore rows whose ink extends through the surrounding staff.
    private static boolean body(LoopedDownFlags.Ink ink, int x, int y) {
        int accepted = 0;
        for (int v = y - ink.dx(.26); v <= y + ink.dx(.26); v++) {
            if (ink.band(v, x - ink.dx(1.6), x + ink.dx(1.6), 132) >= ink.dx(2.1)) continue;
            if (ink.band(v, x - ink.dx(.66), x + ink.dx(.68), 104) >= ink.dx(.54)) accepted++;
        }
        return accepted >= ink.dx(.23);
    }
}
