// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/** A two-staff source system can be incomplete even when the surrounding systems read correctly. */
final class SystemStaffRosterReview {
    private SystemStaffRosterReview() {}

    record Bars(int first, int afterLast, float top, float bottom, float right) {
        boolean contains(int measure) {
            return first <= measure && measure < afterLast;
        }
    }

    record Plan(Bars bars, int kept, StaffRosterReview.Evidence evidence, List<StaffRosterReview.Crop> crops) {}

    static Plan plan(ScorePageInterpretation page, byte[] labels, byte[] raw, int width, int height) {
        if (width < 1024 || page.measures().size() < 2 || page.notes().isEmpty()
                || (long) width * height != labels.length || labels.length != raw.length) return null;
        var systems = systems(page.measures());
        if (systems.size() < 2) return null;
        int[] owners = new int[systems.size()], byBar = new int[page.measures().size()];
        for (int i = 0; i < systems.size(); i++) {
            var bars = systems.get(i);
            Arrays.fill(byBar, bars.first(), bars.afterLast(), i);
        }
        for (var note : page.notes()) {
            int i = byBar[note.measureIndex()];
            owners[i] |= note.staffIndex() > 1 || note.staffCount() > 2 ? 4 : 1 << note.staffIndex();
        }
        if (Arrays.stream(owners).noneMatch(mask -> mask == 3)) return null;

        Plan candidate = null;
        for (int i = 0; i < systems.size(); i++) {
            if (owners[i] != 1 && owners[i] != 2) continue;
            var bars = systems.get(i);
            int top = Math.max(0, Math.round(bars.top() * height) - 12);
            int bottom = i + 1 == systems.size() ? height
                    : Math.round(systems.get(i + 1).top() * height) - 12;
            if (top + 32 > bottom || bottom > height
                    || i > 0 && top < Math.round(systems.get(i - 1).bottom() * height)) continue;
            var proof = StaffRosterReview.find(Arrays.copyOfRange(labels, top * width, bottom * width),
                    Arrays.copyOfRange(raw, top * width, bottom * width), width, bottom - top);
            if (proof == null) continue;
            var evidence = new StaffRosterReview.Evidence(shift(proof.upper(), top), shift(proof.lower(), top),
                    proof.left(), proof.right());
            int kept = keptStaff(page, bars, evidence, height);
            if (kept < 0) continue;
            int right = Math.min(width, Math.round(bars.right() * width) + 20);
            if (right < evidence.right() - .04 * width) continue;
            int upperMargin = Math.max(i == 0 ? 0 : Math.round(systems.get(i - 1).bottom() * height), top - 6);
            var first = StaffRosterReview.Crop.system(right, 1280, top, bottom);
            var second = StaffRosterReview.Crop.system(Math.min(width, right + 24), 1536, upperMargin, bottom);
            if (first.height() < 1 || second.height() < 1 || first.pixels() + second.pixels() > 20_000_000) continue;
            // One independently bounded region can be handled in the current review request.
            if (candidate != null) return null;
            candidate = new Plan(bars, kept, evidence, List.of(first, second));
        }
        return candidate;
    }

    private static List<Bars> systems(List<MeasureRegion> measures) {
        var systems = new ArrayList<Bars>();
        int first = 0;
        while (first < measures.size()) {
            var head = measures.get(first);
            float bottom = head.bottom(), right = head.right();
            int end = first + 1;
            while (end < measures.size() && Math.abs(measures.get(end).top() - head.top()) < .025f) {
                bottom = Math.max(bottom, measures.get(end).bottom());
                right = Math.max(right, measures.get(end).right());
                end++;
            }
            systems.add(new Bars(first, end, head.top(), bottom, right));
            first = end;
        }
        return systems;
    }

    private static StaffRosterReview.Rail shift(StaffRosterReview.Rail rail, int top) {
        return new StaffRosterReview.Rail(rail.top() + top, rail.bottom() + top, rail.gap());
    }

    private static int keptStaff(ScorePageInterpretation page, Bars bars,
            StaffRosterReview.Evidence proof, int height) {
        int kept = -1;
        for (var note : page.notes()) {
            if (!bars.contains(note.measureIndex())) continue;
            int owner = proof.owner(note.pageY() * height);
            if (owner < 0 || kept >= 0 && owner != kept
                    || note.staffCount() == 2 && note.staffIndex() != owner) return -1;
            kept = owner;
        }
        return kept;
    }

    static ScorePageInterpretation recover(ScorePageInterpretation primary, ScorePageInterpretation a,
            ScorePageInterpretation b, Plan plan, byte[] labels, byte[] raw, int width, int height,
            int key, ScoreMeterChange meter) {
        var bars = plan.bars();
        int count = bars.afterLast() - bars.first();
        if (count != a.measures().size() || count != b.measures().size()
                || !solelyNotes(a) || !solelyNotes(b)
                || primary.rests().stream().anyMatch(rest -> bars.contains(rest.measureIndex()))
                || primary.clockContextSource().voiceGroups().stream().anyMatch(group -> bars.contains(group.measure())))
            return primary;

        int total = primary.measures().size();
        int[] beforeKeys = Arrays.copyOfRange(StaffRosterReview.keys(total, key, primary.keyChanges()),
                bars.first(), bars.afterLast());
        int[] beforeMeters = Arrays.copyOfRange(StaffRosterReview.metres(total, meter, primary.meterChanges()),
                bars.first(), bars.afterLast());
        var localMeter = new ScoreMeterChange(0, beforeMeters[0] / 1024, beforeMeters[0] % 1024);
        if (!Arrays.equals(beforeKeys, StaffRosterReview.keys(count, beforeKeys[0], a.keyChanges()))
                || !Arrays.equals(beforeKeys, StaffRosterReview.keys(count, beforeKeys[0], b.keyChanges()))
                || !Arrays.equals(beforeMeters, StaffRosterReview.metres(count, localMeter, a.meterChanges()))
                || !Arrays.equals(beforeMeters, StaffRosterReview.metres(count, localMeter, b.meterChanges()))) return primary;

        var first = plan.crops().get(0);
        var second = plan.crops().get(1);
        var evidence = plan.evidence();
        float gap = Math.max(evidence.upper().gap(), evidence.lower().gap());
        var measures = new ArrayList<>(primary.measures());
        for (int i = 0; i < count; i++) {
            int bar = bars.first() + i;
            var old = primary.measures().get(bar);
            var x = a.measures().get(i);
            var y = b.measures().get(i);
            float right = old.right() * width;
            if (old.cadenceQuarterBeats() != x.cadenceQuarterBeats()
                    || old.cadenceQuarterBeats() != y.cadenceQuarterBeats()
                    || Math.abs(right - first.sourceX(x.right())) > gap
                    || Math.abs(right - second.sourceX(y.right())) > gap
                    || Math.abs(old.left() * width - first.sourceX(x.left())) > gap
                    || StaffRosterReview.supportedBarline(raw, width, evidence, Math.round(right),
                            Math.round(.75f * gap)) < 0) return primary;
            measures.set(bar, new MeasureRegion(old.left(), old.right(),
                    Math.min(old.top(), first.sourceY(x.top(), height) / height),
                    Math.max(old.bottom(), first.sourceY(x.bottom(), height) / height),
                    old.cadenceQuarterBeats()));
        }

        var notes = new ArrayList<ScoreNoteEvent>(primary.notes().size() + a.notes().size());
        var owners = new ArrayList<Integer>(primary.notes().size() + a.notes().size());
        for (var note : primary.notes()) {
            owners.add(notes.size());
            notes.add(bars.contains(note.measureIndex())
                    ? StaffRosterReview.rehome(note, note.measureIndex(), plan.kept(), note.positionInMeasure(), note.pageY()) : note);
        }

        int missing = 1 - plan.kept();
        var matched = new BitSet();
        for (var note : a.notes()) {
            if (note.staffIndex() != missing) continue;
            if (!StaffRosterReview.eligibleHead(note) || note.boundaryTies() != 0 || note.tiedFromPrevious())
                return primary;
            var left = a.measures().get(note.measureIndex());
            float x = first.sourceX(left.left() + (left.right() - left.left()) * note.positionInMeasure());
            float y = first.sourceY(note.pageY(), height);
            var rail = missing == 0 ? evidence.upper() : evidence.lower();
            if (evidence.owner(y) != missing || !StaffRosterReview.noteInk(labels, raw, width, height,
                    Math.round(x), Math.round(y), rail)) return primary;
            int match = otherHead(note, x, y, b, second, height, gap, matched);
            if (match < 0) return primary;
            matched.set(match);
            int bar = bars.first() + note.measureIndex();
            var old = primary.measures().get(bar);
            float position = (x / width - old.left()) / (old.right() - old.left());
            if (position < 0 || position > 1) return primary;
            notes.add(StaffRosterReview.rehome(note, bar, missing, position, y / height));
            owners.add(-1);
        }
        if (matched.isEmpty() || matched.cardinality() != b.notes().stream().filter(n -> n.staffIndex() == missing).count())
            return primary;

        var edited = primary.withNotes(List.copyOf(notes), owners);
        return new ScorePageInterpretation(List.copyOf(measures), edited.notes(), edited.firstMeasureNumber(),
                edited.keyChanges(), edited.tempoChanges(), edited.meterChanges(), edited.rests(),
                edited.techniqueChanges(), edited.dynamicChanges(), edited.playbackDirections(),
                edited.expressiveEvents(), edited.slurSource(), edited.openingPickup(), edited.tremoloSource(),
                edited.multiRestGroups(), edited.beamSource(), primary.clockContextSource().afterNoteInsertions(owners));
    }

    private static boolean solelyNotes(ScorePageInterpretation score) {
        return !score.openingPickup() && score.rests().isEmpty()
                && score.slurSource().spans().isEmpty() && score.slurSource().candidates().isEmpty()
                && score.tremoloSource().pairs().isEmpty() && score.beamSource().groups().isEmpty()
                && score.beamSource().detachedColumns().isEmpty() && score.multiRestGroups().isEmpty()
                && score.playbackDirections().isEmpty() && score.expressiveEvents().isEmpty()
                && score.techniqueChanges().isEmpty() && score.tempoChanges().isEmpty()
                && score.dynamicChanges().isEmpty();
    }

    private static int otherHead(ScoreNoteEvent note, float x, float y, ScorePageInterpretation score,
            StaffRosterReview.Crop crop, int height, float gap, BitSet matched) {
        int found = -1;
        var identity = StaffRosterReview.rehome(note, note.measureIndex(), note.staffIndex(), 0, 0);
        for (int i = 0; i < score.notes().size(); i++) {
            var other = score.notes().get(i);
            if (matched.get(i) || !StaffRosterReview.eligibleHead(other)
                    || !identity.equals(StaffRosterReview.rehome(other, other.measureIndex(), other.staffIndex(), 0, 0))) continue;
            var bar = score.measures().get(other.measureIndex());
            float ox = crop.sourceX(bar.left() + (bar.right() - bar.left()) * other.positionInMeasure());
            if (Math.abs(ox - x) > .75f * gap || Math.abs(crop.sourceY(other.pageY(), height) - y) > .5f * gap)
                continue;
            if (found >= 0) return -1;
            found = i;
        }
        return found;
    }

}
