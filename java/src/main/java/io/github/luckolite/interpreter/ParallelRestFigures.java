// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.TreeMap;
import java.util.HashMap;

/** Verify repeated sixteenth-note figures against all parts of the system. */
final class ParallelRestFigures {
    private ParallelRestFigures() {}

    static ScorePageInterpretation recover(ScorePageInterpretation page, byte[] labels, int w, int h,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int count = staffs.size();
        if (count < 4 || page.notes().size() > 4096 || labels == null || w < 1 || h < 1
                || labels.length != (long) w * h || page.meterChanges().isEmpty()) return page;
        for (int i = 0; i < count; i++) {
            var s = staffs.get(i);
            if (s.index() != i || s.count() != count || !(s.gap() >= 9 && s.gap() <= 32)) return page;
        }
        var restBars = new HashMap<Integer, List<ScoreRestEvent>>();
        for (var rest : page.rests())
            restBars.computeIfAbsent(rest.measureIndex(), k -> new ArrayList<>()).add(rest);
        var rows = new TreeMap<Integer, List<List<Integer>>>();
        var notes = page.notes();
        // A segmented rest can be missing from every decoded part. Only propose
        // a replacement from a stemless fragment and independent two-bulb masks.
        var inferred = new HashMap<Integer, Integer>();
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            int m = n.measureIndex();
            if (m <= 0 || m >= page.measures().size() || restBars.containsKey(m)
                    || n.staffCount() != count || n.staffIndex() < 0 || n.staffIndex() >= count
                    || n.stemDirection() != 0 || n.beamCount() != 3 || !plain(n)) continue;
            var bar = page.measures().get(m);
            float span = (bar.right() - bar.left()) * w;
            var owner = staffs.get(n.staffIndex());
            if (!(span > 0)) continue;
            float pos = n.positionInMeasure() + .6f * owner.gap() / span;
            float x = bar.left() * w + pos * span;
            if (pos >= 1 || !pairedBulbs(labels, w, h, x, staffs)) continue;
            restBars.put(m, List.of(new ScoreRestEvent(m, pos, (owner.top() + owner.bottom()) * .5f / h,
                    2.5f * owner.gap() / h, owner.index(), count, .25)));
            inferred.put(m, i);
        }
        for (int i = 0; i < notes.size(); i++) {
            var n = notes.get(i);
            if (n.staffCount() != count || n.measureIndex() < 0 || n.measureIndex() >= page.measures().size())
                continue;
            if (n.staffIndex() < 0 || n.staffIndex() >= count) return page;
            if (n.measureIndex() != 0 && !restBars.containsKey(n.measureIndex())) continue;
            var parts = rows.computeIfAbsent(n.measureIndex(), k -> new ArrayList<>());
            if (parts.isEmpty()) for (int j = 0; j < count; j++) parts.add(new ArrayList<>());
            parts.get(n.staffIndex()).add(i);
        }
        var revised = new ArrayList<>(notes);
        var rests = new ArrayList<>(page.rests());
        var aliases = new BitSet();
        var changed = new HashSet<Integer>();
        boolean pickup = false;
        for (var e : rows.entrySet()) {
            int m = e.getKey();
            var bar = page.measures().get(m);
            if (bar.cadenceQuarterBeats() != 0 || staffs.get(0).top() < bar.top() * h
                    || staffs.get(count - 1).bottom() > bar.bottom() * h) continue;
            ScoreMeterChange meter = null;
            for (var change : page.meterChanges()) if (change.measureIndex() <= m) meter = change;
            if (meter == null || meter.denominator() != 4) continue;
            var parts = e.getValue();
            int attacks = meter.numerator() * 4 - 1;
            var local = restBars.getOrDefault(m, List.of());
            boolean opening = m == 0 && page.firstMeasureNumber() <= 1 && local.isEmpty();
            if (opening) attacks = 2;
            else if (local.size() != 1 || local.get(0).durationBeats() != .25 || attacks < 5 || attacks > 15) continue;
            float left = bar.left() * w, width = (bar.right() - bar.left()) * w;
            if (width < attacks * staffs.get(0).gap() * 1.5f) continue;
            if (!opening && (local.get(0).staffCount() != count || local.get(0).staffIndex() < 0
                    || local.get(0).staffIndex() >= count)) continue;
            var remove = new BitSet();
            int clean = 0;
            boolean valid = true;
            // Keep an independently decoded copy of every attack. A
            // stemless symbol is the only extra item allowed in a part.
            for (var part : parts) {
                if (part.size() < attacks || part.size() > attacks + 1) { valid = false; break; }
                part.sort(Comparator.comparingDouble(i -> notes.get(i).positionInMeasure()));
                if (part.size() == attacks + 1) {
                    int index = -1;
                    for (int i : part) if (notes.get(i).stemDirection() == 0) index = i;
                    if (index < 0 || page.clockContextSource().ownsNote(index)) { valid = false; break; }
                    var n = notes.get(index);
                    if (!plain(n) || n.augmentationDots() != 0 || n.articulations() != 0
                            || n.staffStep() < 1 || n.staffStep() > 7 || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                            || n.followingRestBeats() != 0) { valid = false; break; }
                    if (opening) {
                        if (part.get(0) != index || n.positionInMeasure() > .16f || n.beamCount() != 0
                                || n.unbeamedDurationBeats() != 1) { valid = false; break; }
                    } else if (n.beamCount() < 2 || Math.abs(n.positionInMeasure()
                            - local.get(0).positionInMeasure()) * width > staffs.get(n.staffIndex()).gap()) {
                        valid = false; break;
                    }
                    if (!symbol(labels, w, h, left + width * n.positionInMeasure(), n.pageY() * h,
                            staffs.get(n.staffIndex()).gap(), opening)) { valid = false; break; }
                    remove.set(index);
                    part.remove(Integer.valueOf(index));
                }
                boolean dotted = false;
                float prior = -1;
                for (int j = 0; j < attacks; j++) {
                    var n = notes.get(part.get(j));
                    var peer = notes.get(parts.get(0).get(j));
                    if (!plain(n) || n.beamCount() != 2 || n.stemDirection() == 0
                            || n.augmentationDots() > (opening ? 0 : 1)
                            || (n.positionInMeasure() - prior) * width < 1.1f * staffs.get(n.staffIndex()).gap()
                            || Math.abs(n.positionInMeasure() - peer.positionInMeasure()) * width > staffs.get(n.staffIndex()).gap()
                            || n.staffStep() - notes.get(part.get(0)).staffStep()
                                != peer.staffStep() - notes.get(parts.get(0).get(0)).staffStep()) valid = false;
                    prior = n.positionInMeasure();
                    dotted |= n.augmentationDots() != 0;
                }
                if (!dotted) clean++;
            }
            if (!valid || clean == 0 || remove.isEmpty()) continue;
            Integer candidate = inferred.get(m);
            if (candidate != null && (clean < 2 || remove.cardinality() != 1 || !remove.get(candidate)
                    || page.beamSource().resolve().groups().stream().anyMatch(group ->
                            group.columns().stream().anyMatch(column -> column.owners().contains(candidate))))) continue;
            // With one undotted part, require a separate printed-rest witness.
            // The same attacks and rest must fill the bar on every staff.
            if (clean == 1 && (opening || parts.get(local.get(0).staffIndex()).stream()
                    .noneMatch(i -> notes.get(i).augmentationDots() != 0))) continue;
            if (opening) {
                if (remove.cardinality() < 2 || parts.stream().anyMatch(row ->
                        notes.get(row.get(0)).positionInMeasure() < .30f || notes.get(row.get(1)).positionInMeasure() < .65f))
                    continue;
                pickup = true;
            } else {
                var rest = local.get(0);
                var witness = parts.get(rest.staffIndex());
                int before = -1;
                for (int j = 0; j + 1 < attacks; j++) {
                    var a = notes.get(witness.get(j));
                    var b = notes.get(witness.get(j + 1));
                    if (a.positionInMeasure() < rest.positionInMeasure() && b.positionInMeasure() > rest.positionInMeasure()
                            && (candidate != null || a.followingRestBeats() == .25f)) before = j;
                }
                if (before < 0) continue;
                // Only transfer a rest into a matching, independently
                // labelled gap. Reject conflicts with existing owners.
                for (var part : parts) {
                    var n = notes.get(part.get(before));
                    var s = staffs.get(n.staffIndex());
                    if (rest.positionInMeasure() <= n.positionInMeasure()
                            || rest.positionInMeasure() >= notes.get(part.get(before + 1)).positionInMeasure())
                        valid = false;
                    for (int j = 0; j < attacks; j++) {
                        var attack = notes.get(part.get(j));
                        if (attack.followingRestBeats() != 0 && (j != before || attack.followingRestBeats() != .25f))
                            valid = false;
                        if (attack.augmentationDots() != 0 && page.clockContextSource().ownsNote(part.get(j))) valid = false;
                    }
                    if (n.staffIndex() != rest.staffIndex() && !symbol(labels, w, h,
                            left + width * rest.positionInMeasure(), (s.top() + s.bottom()) * .5f, s.gap(), false))
                        valid = false;
                }
                if (!valid) continue;
                if (candidate != null) rests.add(rest);
                for (var part : parts) {
                    for (int j = 0; j < attacks; j++) {
                        int index = part.get(j);
                        var n = notes.get(index);
                        if (n.augmentationDots() == 0 && (j != before || n.followingRestBeats() == .25f)) continue;
                        revised.set(index, n.withoutAugmentationDots().withFollowingRest(j == before ? .25f : 0));
                        changed.add(index);
                    }
                    var s = staffs.get(notes.get(part.get(0)).staffIndex());
                    if (s.index() != rest.staffIndex())
                        rests.add(new ScoreRestEvent(m, rest.positionInMeasure(), (s.top() + s.bottom()) * .5f / h,
                                rest.pageHeight(), s.index(), count, .25));
                }
            }
            aliases.or(remove);
        }
        if (aliases.isEmpty()) return page;
        var kept = new ArrayList<ScoreNoteEvent>();
        var owners = new ArrayList<Integer>();
        for (int i = 0; i < notes.size(); i++) if (!aliases.get(i)) {
            kept.add(revised.get(i));
            owners.add(i);
        }
        var clock = page.clockContextSource().withoutNoteObservations(changed)
                .withoutUnownedNotes(aliases).withRestCount(rests.size());
        var result = page.withNotes(kept, owners).withRests(rests);
        if (pickup) result = result.withOpeningPickup(true);
        return result.withClockContextSource(clock);
    }

    private static boolean pairedBulbs(byte[] labels, int w, int h, float x,
            List<PlayingTechniqueDetector.Staff> staffs) {
        int pairs = 0;
        for (var line : staffs) {
            float mid = (line.top() + line.bottom()) * .5f, g = line.gap();
            if (!(x >= 1.2f * g && x + g < w && mid >= g && mid + 2 * g < h)) return false;
            for (int y = Math.round(mid + 1.25f * g); y < mid + 1.7f * g; y++) {
                int stem = 0;
                for (int u = Math.round(x - .65f * g); u <= x + .65f * g; u++)
                    if (labels[y * w + u] == OmrMeasurePostProcessor.STEM_OR_REST) stem++;
                if (stem < .12f * g || stem > .45f * g) return false;
            }
            int clear = 0;
            for (int u = Math.round(x - 1.1f * g); u < x - .28f * g; u++) {
                byte v = labels[Math.round(mid) * w + u];
                if (v == 0 || v == OmrMeasurePostProcessor.STAFF) clear++;
            }
            if (clear < .15f * g) continue;
            int upper = 0, lower = 0;
            for (int d = Math.round(.25f * g); d <= .8f * g; d++) {
                for (int u = Math.round(x - 1.1f * g); u < x - .28f * g; u++) {
                    byte a = labels[(Math.round(mid) - d) * w + u];
                    byte b = labels[(Math.round(mid) + d) * w + u];
                    if (a == OmrMeasurePostProcessor.SYMBOL || a == OmrMeasurePostProcessor.STEM_OR_REST) upper++;
                    if (b == OmrMeasurePostProcessor.SYMBOL || b == OmrMeasurePostProcessor.STEM_OR_REST) lower++;
                }
            }
            if (Math.min(upper, lower) > .15f * g * g) pairs++;
        }
        return pairs >= 3;
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && n.tupletDivisor() == 1 && !ScoreNoteTiming.grace(n) && !n.crossStaffBeam()
                && !n.tiedFromPrevious() && n.boundaryTies() == 0 && n.leadingRestBeats() == 0;
    }

    private static boolean symbol(byte[] labels, int w, int h, float x, float y, float gap, boolean header) {
        int left = Math.round(x - gap), right = Math.round(x + gap);
        int top = Math.round(y - 1.35f * gap), bottom = Math.round(y + 1.35f * gap);
        if (left < 0 || top < 0 || right >= w || bottom >= h) return false;
        int symbol = 0, heads = 0;
        for (int j = top; j <= bottom; j++) for (int i = left; i <= right; i++) {
            int v = labels[j * w + i];
            if (v == OmrMeasurePostProcessor.SYMBOL || !header && v == OmrMeasurePostProcessor.STEM_OR_REST) symbol++;
            if (v == OmrMeasurePostProcessor.NOTEHEAD) heads++;
        }
        return symbol > gap * gap && heads < .52f * gap * gap;
    }
}
