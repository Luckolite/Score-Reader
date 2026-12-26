// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;

/** Resolve dense detached flags only when the raster and a complete voice agree. */
final class DenseFlagClosure {
    private DenseFlagClosure() {}

    private record Lane(int measure, int staff, int direction) {}
    private record Flag(int index, int ribbons, float length) {}

    static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] gray, byte[] original,
            int width, int height, List<PlayingTechniqueDetector.Staff> staffs) {
        var notes = page.notes();
        if (notes.size() < 16 || gray == null || original == null
                || gray.length != (long) width * height || gray.length != original.length
                || page.meterChanges().size() != 1 || page.meterChanges().get(0).measureIndex() != 0) {
            return page;
        }
        double beats = page.meterChanges().get(0).quarterBeats();
        var lanes = new HashMap<Lane, List<Integer>>();
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.get(i);
            if (note.stemDirection() != 0) {
                var lane = new Lane(note.measureIndex(), note.staffIndex(), note.stemDirection());
                lanes.computeIfAbsent(lane, ignored -> new ArrayList<>()).add(i);
            }
        }
        if (lanes.values().stream().noneMatch(owners -> owners.size() >= 16)) return page;

        var beamed = new BitSet();
        for (var group : page.beamSource().resolve().groups()) {
            for (var column : group.columns()) {
                for (int index : column.owners()) beamed.set(index);
            }
        }
        var edited = new ArrayList<>(notes);
        for (var entry : lanes.entrySet()) {
            var lane = entry.getKey();
            var owners = entry.getValue();
            if (owners.size() < 16 || owners.size() > 48 || lane.measure() < 0
                    || lane.measure() >= page.measures().size()
                    || lane.measure() == 0 && page.openingPickup()) continue;
            var bar = page.measures().get(lane.measure());
            if (bar.cadenceQuarterBeats() != 0 || page.rests().stream().anyMatch(rest ->
                    rest.measureIndex() == lane.measure() && rest.staffIndex() == lane.staff())) continue;

            // In eighth-of-a-beat units a detached sixteenth occupies two
            // units and a thirty-second occupies one.
            double shortCount = 2 * owners.size() - 8 * beats;
            int thirds = (int) shortCount;
            if (thirds != shortCount || thirds < 2 || thirds > owners.size() - 2) continue;
            owners.sort(Comparator.comparingDouble(index -> notes.get(index).positionInMeasure()));
            var first = notes.get(owners.get(0));
            var last = notes.get(owners.get(owners.size() - 1));
            if (first.positionInMeasure() > .27f || last.positionInMeasure() < .72f) continue;
            var matches = staffs.stream().filter(staff -> staff.count() == first.staffCount()
                    && staff.index() == first.staffIndex()
                    && Math.abs(first.pageY() * height + first.staffStep() * .5 * staff.gap()
                            - staff.bottom()) < .55 * staff.gap()).toList();
            if (matches.size() != 1) continue;
            float gap = matches.get(0).gap();
            if (gap < 6 || gap > 24) continue;

            var flags = new ArrayList<Flag>(owners.size());
            float previousX = -gap;
            double written = 0;
            for (int index : owners) {
                var note = notes.get(index);
                float x = (bar.left() + (bar.right() - bar.left()) * note.positionInMeasure()) * width;
                float y = note.pageY() * height;
                if (!Float.isFinite(x + y) || x - previousX < gap || !eligible(note)
                        || beamed.get(index) || page.clockContextSource().ownsNote(index)) break;
                var a = PairedTremoloInk.stem(gray, width, height, x, y, gap, lane.direction());
                var b = PairedTremoloInk.stem(original, width, height, x, y, gap, lane.direction());
                if (a == null || b == null || Math.abs(a.x() - b.x()) > .2 * gap
                        || Math.abs(a.endY() - b.endY()) > .2 * gap) break;
                int ribbons = ribbons(gray, original, width, height, a, b, gap, lane.direction());
                if (ribbons == 0 || dotCandidate(gray, width, height, x, y, gap)
                        && dotCandidate(original, width, height, x, y, gap)) break;
                if (note.augmentationDots() == 1 && (lane.direction() != 1 || ribbons != 3
                        || !returnDot(gray, original, width, height, x, y, gap))) break;
                flags.add(new Flag(index, ribbons, Math.abs(a.headY() - a.endY()) / gap));
                written += ScoreNoteTiming.writtenDurationBeats(note);
                previousX = x;
            }
            if (flags.size() != owners.size() || written <= beats + .125) continue;
            flags.sort(Comparator.comparingDouble(Flag::length).thenComparingInt(Flag::ribbons).reversed());
            var shortestThird = flags.get(thirds - 1);
            var longestSecond = flags.get(thirds);
            if (shortestThird.length() - longestSecond.length() < .2 && longestSecond.ribbons() != 2
                    || flags.subList(0, thirds).stream().anyMatch(flag -> flag.ribbons() != 3)) continue;
            for (int i = 0; i < flags.size(); i++) {
                int index = flags.get(i).index();
                var note = notes.get(index);
                edited.set(index, note.withBeamDotsAndStem(i < thirds ? 3 : 2, 0, note.stemDirection()));
            }
        }
        if (edited.equals(notes)) return page;
        return page.withNotes(edited, IntStream.range(0, notes.size()).boxed().toList())
                .withClockContextSource(page.clockContextSource());
    }

    private static boolean eligible(ScoreNoteEvent note) {
        return note.kind() == ScoreNoteEvent.Kind.PITCHED && note.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && note.augmentationDots() <= 1 && note.articulations() == 0
                && note.tupletDivisor() == 1 && note.tupletNormalNotes() == 1
                && note.boundaryTies() == 0 && !note.tiedFromPrevious()
                && note.leadingRestBeats() == 0 && note.followingRestBeats() == 0
                && !note.crossStaffBeam() && note.beamCount() >= 1 && note.beamCount() <= 3;
    }

    private static boolean returnDot(byte[] gray, byte[] original, int width, int height,
            float x, float y, float gap) {
        int left = Math.max(0, Math.round(x + gap * 1.3f));
        int right = Math.min(width - 1, Math.round(x + gap * 1.65f));
        int top = Math.max(0, Math.round(y - gap * .59f));
        int bottom = Math.min(height - 1, Math.round(y + gap * .08f));
        for (int col = left; col <= right; col++) {
            for (int row = top; row <= bottom; row++) {
                int at = row * width + col;
                if ((original[at] & 255) > 192 || (gray[at] & 255) > 192) continue;
                if (PairedTremoloInk.thirdFlagReturnOwns(gray, original, width, height,
                        x, y, col, row, gap)) return true;
            }
        }
        return false;
    }

    private static boolean dotCandidate(byte[] ink, int width, int height, float x, float y, float gap) {
        int left = Math.round(x + .69f * gap), right = Math.round(x + 2.34f * gap);
        int top = Math.round(y - .9f * gap), bottom = Math.round(y + .55f * gap);
        var box = RawNumeralComponents.captureWindow(ink, width, height, left, top, right, bottom, 155);
        if (box == null) return false;
        for (var component : box.components()) {
            int dx = component.right - component.left + 1, dy = component.bottom - component.top + 1;
            if (component.left <= left || component.right >= right
                    || component.top <= top || component.bottom >= bottom) continue;
            if (dx < .16f * gap || dy < .16f * gap || dx > .56f * gap || dy > .53f * gap
                    || component.size() < .48f * dx * dy) continue;
            float center = (component.top + component.bottom) * .5f;
            if (Math.abs(center - y) < .25f * gap || Math.abs(center - y + .5f * gap) < .25f * gap)
                return true;
        }
        return false;
    }

    private static int ribbons(byte[] gray, byte[] original, int width, int height,
            PairedTremoloInk.Stem prepared, PairedTremoloInk.Stem source, float gap, int direction) {
        int support = 0;
        for (int phase = -2; phase <= 2; phase++) {
            var a = new PairedTremoloInk.Stem(prepared.x(), prepared.headY(), prepared.endY() + phase);
            var b = new PairedTremoloInk.Stem(source.x(), source.headY(), source.endY() + phase);
            if (PairedTremoloInk.flagRibbons(gray, width, height, a, gap, direction, 2, true)
                    && PairedTremoloInk.flagRibbons(original, width, height, b, gap, direction, 2, true)) return 3;
            if (support == 0 && PairedTremoloInk.flagRibbons(gray, width, height, a, gap, direction, 2, false)
                    && PairedTremoloInk.flagRibbons(original, width, height, b, gap, direction, 2, false)) support = 2;
        }
        return support;
    }
}
