// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Two bass quartets with a shared opening shaft below a complete eighth/quarter/eighth. */
final class OpeningDyadQuartets {
    private OpeningDyadQuartets() {}

    private record Figure(List<ScoreNoteEvent> bass, List<ScoreNoteEvent> upper) {}

    static boolean proves(List<MeasureRegion> regions, List<ScoreNoteEvent> notes,
            int measure, int rowStart, int rowEnd, byte[] prepared, byte[] original,
            int width, int height) {
        var f = figure(notes);
        if (f == null) return false;
        var bar = regions.get(measure);
        if (bar.cadenceQuarterBeats() != 0) return false;
        float left = measure == rowStart ? bar.left() : (regions.get(measure - 1).right() + bar.left()) * .5f;
        float right = measure + 1 == rowEnd ? bar.right() : (bar.right() + regions.get(measure + 1).left()) * .5f;
        if (!WrittenThreeBeatSpans.separator(bar, left, prepared, original, width, height)
                || !WrittenThreeBeatSpans.separator(bar, right, prepared, original, width, height)) return false;
        // The upper head of the opening dyad is closest to its common beam shaft.
        var first = f.bass().get(0);
        var second = f.bass().get(1);
        var high = first.pageY() < second.pageY() ? first : second;
        var low = high == first ? second : first;
        var attacks = new ArrayList<>(f.bass());
        attacks.remove(low);
        float gap = ShortSixteenthMeasure.sourceSteepUpwardQuartets(attacks, bar, original, width, height);
        if (gap == 0 || ShortSixteenthMeasure.sourceSteepUpwardQuartets(attacks, bar, prepared, width, height) == 0
                || !WrittenTwoBeatSpans.contrastedDivider(bar, right, original, width, height, gap))
            return false;
        return witnessed(f, high, low, bar, original, width, height, gap)
                && witnessed(f, high, low, bar, prepared, width, height, gap);
    }

    private static boolean witnessed(Figure f, ScoreNoteEvent high, ScoreNoteEvent low,
            MeasureRegion bar, byte[] ink, int width, int height, float gap) {
        var a = stem(high, bar, ink, width, height, gap);
        var b = stem(low, bar, ink, width, height, gap);
        if (a == null || b == null || Math.abs(a.x() - b.x()) > .15f * gap
                || Math.abs(a.endY() - b.endY()) > .22f * gap) return false;
        var left = f.upper().get(0);
        var quarter = f.upper().get(1);
        var right = f.upper().get(2);
        return downFlag(left, bar, ink, width, height, gap)
                && downFlag(right, bar, ink, width, height, gap)
                && stem(quarter, bar, ink, width, height, gap) != null
                && !downFlag(quarter, bar, ink, width, height, gap);
    }

    private static PairedTremoloInk.Stem stem(ScoreNoteEvent note, MeasureRegion bar, byte[] ink,
            int width, int height, float gap) {
        return PairedTremoloInk.stem(ink, width, height, x(note, bar, width), note.pageY() * height,
                gap, note.stemDirection(), 165);
    }

    private static boolean downFlag(ScoreNoteEvent note, MeasureRegion bar, byte[] ink,
            int width, int height, float gap) {
        return DownFlagBranchOwnership.provesDownFlag(ink, width, height,
                new NoteSlideDetector.Head(x(note, bar, width), note.pageY() * height, gap,
                        note.staffIndex(), note.measureIndex()));
    }

    private static float x(ScoreNoteEvent note, MeasureRegion bar, int width) {
        return (bar.left() + note.positionInMeasure() * (bar.right() - bar.left())) * width;
    }

    // Two voices exchange the moving sixteenths at a repeated cross-staff dyad.
    private record Exchange(List<ScoreNoteEvent> down, List<ScoreNoteEvent> up,
            List<ScoreNoteEvent> top) {}

    private static Exchange exchange(List<ScoreNoteEvent> notes, ScoreRestEvent rest) {
        if (notes == null || notes.size() != 12 || rest.staffCount() != 2 || rest.staffIndex() != 1
                || rest.durationBeats() != .5 || rest.positionInMeasure() < .70f
                || rest.positionInMeasure() > .91f) return null;
        var down = new ArrayList<ScoreNoteEvent>();
        var up = new ArrayList<ScoreNoteEvent>();
        var top = new ArrayList<ScoreNoteEvent>();
        for (var n : notes) {
            if (n.staffCount() != 2 || n.kind() != ScoreNoteEvent.Kind.PITCHED
                    || n.visualSize() != ScoreNoteEvent.VisualSize.FULL || n.stemDirection() == 0
                    || n.tupletDivisor() != 1 || n.augmentationDots() != 0 || ScoreNoteTiming.grace(n)
                    || n.beamCount() > 2 || n.unbeamedDurationBeats() > 1 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 && n.followingRestBeats() != .5f) return null;
            if (n.staffIndex() == 0 && n.stemDirection() != 1) return null;
            (n.staffIndex() == 0 ? top : n.stemDirection() < 0 ? down : up).add(n);
        }
        if (top.size() != 2 || down.size() != 5 || up.size() != 5) return null;
        for (var lane : List.of(down, up, top))
            lane.sort(Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure));
        for (int i = 0; i < 2; i++) {
            float x = top.get(i).positionInMeasure();
            if (Math.abs(x - down.get(i * 4).positionInMeasure()) > .03f
                    || Math.abs(x - up.get(i).positionInMeasure()) > .03f
                    || top.get(i).staffStep() != top.get(0).staffStep()
                    || up.get(i).staffStep() != up.get(0).staffStep()
                    || up.get(i).staffStep() <= down.get(i * 4).staffStep()) return null;
        }
        if (top.get(0).positionInMeasure() > .18f || up.get(4).positionInMeasure() < .85f
                || down.get(4).beamCount() != 1 || down.get(0).beamCount() != 2
                || up.get(4).beamCount() != 2 || !top.get(1).tiedFromPrevious()) return null;
        for (int i = 1; i < 8; i++) {
            float step = i <= 4 ? down.get(i).positionInMeasure() - down.get(i - 1).positionInMeasure()
                    : up.get(i - 3).positionInMeasure() - up.get(i - 4).positionInMeasure();
            if (step < .065f || step > .21f) return null;
        }
        return new Exchange(down, up, top);
    }

    static boolean repairExchange(ScorePageInterpretation score, List<ScoreNoteEvent> notes, int measure,
            byte[] gray, byte[] raw, int width, int height, Map<ScoreNoteEvent, ScoreNoteEvent> edits) {
        if (notes.size() != 12 || raw == gray) return false;
        var rests = score.rests().stream().filter(r -> r.measureIndex() == measure).toList();
        if (rests.size() != 1) return false;
        var f = exchange(notes, rests.get(0));
        if (f == null) return false;
        var bar = score.measures().get(measure);
        float gap = (bar.bottom() - bar.top()) * height / 18;
        if (gap < 10 || gap > 26 || bar.cadenceQuarterBeats() != 0) return false;
        for (var ink : List.of(gray, raw))
            if (!doubleRail(ink, width, height, bar, f.down.get(0), f.down.get(3), gap, false)
                    || !doubleRail(ink, width, height, bar, f.top.get(1), f.up.get(4), gap, true)) return false;
        for (int i = 0; i < 5; i++) {
            var bass = f.down.get(i);
            var upper = f.up.get(i);
            edits.put(bass, bass.withBeamAndStem(i == 4 ? 1 : 2, -1, 0).withFollowingRest(i == 4 ? .5f : 0));
            var attack = upper.withBeamAndStem(i == 0 ? 0 : 2, 1, i == 0 ? 1 : 0).withFollowingRest(0);
            if (i == 1 && !upper.tiedFromPrevious()
                    && lowerDyadTie(f, bar, gray, raw, width, height, gap))
                attack = attack.withIncomingTie(upper.writtenAccidental());
            edits.put(upper, i == 0 ? attack : attack.withCrossStaffBeam());
        }
        var partner = f.top.get(1);
        edits.put(partner, partner.withBeamAndStem(2, 1, 0).withCrossStaffBeam());
        return true;
    }

    // The upper tie establishes the partners, but the lower voice may reattack.
    // Require its own thin, returning bow in the space between the two staves.
    private static boolean lowerDyadTie(Exchange f, MeasureRegion bar, byte[] gray, byte[] raw,
            int w, int h, float gap) {
        var a = f.up.get(0);
        var b = f.up.get(1);
        if (a.diatonicPitchIdentity() != b.diatonicPitchIdentity()
                || a.octaveShift() != b.octaveShift() || a.harmonicSemitones() != b.harmonicSemitones()
                || a.writtenAccidental() != b.writtenAccidental()) return false;
        for (var moving : f.down)
            if (moving.staffStep() >= a.staffStep()) return false;
        float left = x(a, bar, w), right = x(b, bar, w);
        if (left < 0 || right >= w || right - left < 5 * gap || right - left > 11 * gap
                || Math.abs(a.pageY() - b.pageY()) * h > .4f * gap) return false;
        int reach = Math.round(.17f * gap), margin = Math.round(.30f * gap);
        for (int shoulder = 4; shoulder <= 6; shoulder++) {
            int misses = 0;
            for (int i = 1; i < 24; i++) {
                float t = i / 24f;
                int column = Math.round(left + (right - left) * t);
                int y = Math.round((a.pageY() + (b.pageY() - a.pageY()) * t) * h
                        - gap * (shoulder * .25f + 4 * t * (1 - t)));
                if (y < reach + margin || y + reach + margin >= h || column >= w) return false;
                boolean found = false;
                for (int row = y - reach; row <= y + reach; row++) {
                    int index = row * w + column;
                    if (thinStroke(gray, index, margin * w) && thinStroke(raw, index, margin * w)) {
                        found = true;
                        break;
                    }
                }
                if (!found && ++misses > 2) break;
            }
            if (misses <= 2) return true;
        }
        return false;
    }

    private static boolean thinStroke(byte[] ink, int index, int margin) {
        int center = ink[index] & 255;
        return center < 145 && (ink[index - margin] & 255) > center + 28
                && (ink[index + margin] & 255) > center + 28;
    }

    /** Check both slanted rails, including the pale channel between them. */
    private static boolean doubleRail(byte[] ink, int w, int h, MeasureRegion bar,
            ScoreNoteEvent first, ScoreNoteEvent last, float gap, boolean up) {
        int left = Math.round(x(first, bar, w) + (up ? .6f : -.6f) * gap);
        int right = Math.round(x(last, bar, w) + (up ? .6f : -.6f) * gap);
        if (left < 0 || right >= w || right - left < 4 * gap || right - left > 9 * gap) return false;
        float origin = first.pageY() * h;
        int from = Math.round(origin + (up ? -5 : .75f) * gap);
        int to = Math.round(origin + (up ? -1 : 3.5f) * gap);
        for (int y = from; y <= to; y++) {
            for (int slope = 6; slope <= 14; slope++) {
                int hits = 0, clear = 0;
                for (int i = 1; i <= 20; i++) {
                    int x = left + (right - left) * i / 21;
                    int center = y + Math.round((up ? 1 : -1) * slope * (x - left) / 20f);
                    int offset = Math.round(.43f * gap);
                    if (center < offset || center + offset >= h) break;
                    if ((ink[(center - offset) * w + x] & 255) < 145
                            && (ink[(center + offset) * w + x] & 255) < 145) {
                        hits++;
                        if ((ink[center * w + x] & 255) > 158) clear++;
                    }
                }
                if (hits >= 18 && clear >= 7) return true;
            }
        }
        return false;
    }

    private static void exchangeOnsets(Exchange f, Map<ScoreNoteEvent, Double> onsets) {
        if (!f.top.get(1).crossStaffBeam() || f.down.get(4).followingRestBeats() != .5f
                || f.up.get(0).unbeamedDurationBeats() != 1) return;
        for (int i = 1; i <= 4; i++)
            if (!f.up.get(i).crossStaffBeam() || f.up.get(i).beamCount() != 2
                    || f.down.get(i - 1).beamCount() != 2) return;
        for (int i = 0; i < 5; i++) {
            onsets.put(f.down.get(i), i * .25);
            onsets.put(f.up.get(i), i == 0 ? 0 : 1 + (i - 1) * .25);
        }
        onsets.put(f.top.get(0), 0d);
        onsets.put(f.top.get(1), 1d);
    }

    /** Apply only after the effective written meter establishes a two-beat bar. */
    static Map<ScoreNoteEvent, Double> onsets(ScorePageInterpretation score) {
        var byBar = new HashMap<Integer, List<ScoreNoteEvent>>();
        for (var note : score.notes())
            byBar.computeIfAbsent(note.measureIndex(), ignored -> new ArrayList<>()).add(note);
        if (score.openingPickup()) byBar.remove(0);
        var onsets = new IdentityHashMap<ScoreNoteEvent, Double>();
        for (var rest : score.rests()) {
            var pair = exchange(byBar.remove(rest.measureIndex()), rest);
            if (pair != null) exchangeOnsets(pair, onsets);
        }
        for (var bar : byBar.values()) {
            var f = figure(bar);
            if (f == null) continue;
            var bass = f.bass();
            for (int i = 0; i < bass.size(); i++)
                onsets.put(bass.get(i), Math.max(0, i - 1) * .25);
        }
        return onsets;
    }

    private static Figure figure(List<ScoreNoteEvent> notes) {
        if (notes.size() != 13) return null;
        var bass = new ArrayList<ScoreNoteEvent>();
        var upper = new ArrayList<ScoreNoteEvent>();
        ScoreNoteEvent grace = null;
        for (var n : notes) {
            if (n.kind() != ScoreNoteEvent.Kind.PITCHED || n.staffCount() != 2 || n.crossStaffBeam()
                    || n.stemDirection() == 0 && n.staffIndex() == 0 || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                    || n.tupletNormalNotes() != 1 || n.leadingRestBeats() != 0 || n.followingRestBeats() != 0
                    || NoteOrnament.tremoloBeams(n.articulations()) != 0) return null;
            if ((n.articulations() & NoteOrnament.GRACE) != 0) {
                if (n.staffIndex() != 0 || grace != null) return null;
                grace = n;
            } else if (n.visualSize() != ScoreNoteEvent.VisualSize.FULL) return null;
            else if (n.staffIndex() == 0) upper.add(n);
            else if (n.staffIndex() == 1) bass.add(n);
            else return null;
        }
        if (grace == null || bass.size() != 9 || upper.size() != 3
                || bass.stream().anyMatch(n -> n.beamCount() != 2 || n.stemDirection() < 0
                        || n.clefBottomDiatonic() != bass.get(0).clefBottomDiatonic())) return null;
        var order = Comparator.comparingDouble(ScoreNoteEvent::positionInMeasure);
        bass.sort(order);
        upper.sort(order);
        var a = bass.get(0);
        var b = bass.get(1);
        double start = a.positionInMeasure(), last = bass.get(8).positionInMeasure();
        double step = (last - start) / 7;
        if (start > .20 || last < .87 || step < .09 || step > .14
                || b.positionInMeasure() - start > .018 || Math.abs(a.staffStep() - b.staffStep()) != 2
                || a.stemDirection() != 1 || b.stemDirection() != 1
                || grace.positionInMeasure() >= start || start - grace.positionInMeasure() > step * 1.2)
            return null;
        for (int i = 2; i < bass.size(); i++) {
            double dx = bass.get(i).positionInMeasure() - bass.get(i - 1).positionInMeasure();
            if (dx < .65 * step || dx > 1.5 * step) return null;
        }
        for (int i = 0; i < upper.size(); i++) {
            var n = upper.get(i);
            double nominal = ScoreNoteTiming.writtenDurationBeats(n);
            if (n.stemDirection() != -1 || nominal != (i == 1 ? 1 : .5)
                    || n.beamCount() != (i == 1 ? 0 : 1)
                    || Math.abs(n.positionInMeasure() - bass.get(i == 0 ? 0 : i == 1 ? 3 : 7).positionInMeasure())
                            > .065) return null;
        }
        return new Figure(bass, upper);
    }
}
