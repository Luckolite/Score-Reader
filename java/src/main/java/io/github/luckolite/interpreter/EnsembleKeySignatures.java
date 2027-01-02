// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.AccidentalPitchCenters.flatPitchCenter;
import static io.github.luckolite.interpreter.AccidentalPitchCenters.sharpPitchCenter;
import static io.github.luckolite.interpreter.ComponentExtraction.findComponents;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class EnsembleKeySignatures {
    private EnsembleKeySignatures() {}

    // A small beamed grace pair can fragment into two heads and a third
    // semantic head on the beam. Check the two note rows and both full-size anchors.
    static void resolveEnsembleFragments(List<DetectedNote> notes, List<MeasureRegion> measures, byte[] labels,
            byte[] source, int w, int h) {
        if (source == null || labels == null || source.length != labels.length) return;
        for (int i = notes.size() - 1; i >= 0; i--) {
            var n = notes.get(i);
            var e = n.event();
            float g = n.staffGap();
            if (e.staffCount() < 3 || e.kind() != ScoreNoteEvent.Kind.PITCHED
                    || g < 9 || g > 30 || e.crossStaffBeam() || e.tiedFromPrevious()) continue;
            int x = Math.round(n.head().centerX()), y = Math.round(n.head().centerY());
            if (x < g || x + g >= w || y < g || y + g >= h) continue;
            // Reject a small header fragment outside the playable measure,
            // or a nominal quarter entirely inside a continuous thick beam.
            if (e.stemDirection() == 0 && e.measureIndex() >= 0 && e.measureIndex() < measures.size()
                    && e.positionInMeasure() == 0 && n.head().area() < .5f*g*g
                    && n.head().maxX() < measures.get(e.measureIndex()).left()*w
                    && x < measures.get(e.measureIndex()).left()*w - .8f*g) {
                notes.remove(i);
                continue;
            }
            if (e.beamCount() == 0 && e.stemDirection() == 0 && e.unbeamedDurationBeats() == 1
                    && continuousBeam(source, w, h, x, y, g)) {
                notes.remove(i);
                continue;
            }
            int pixels = labelMass(labels, w, x, y, g);
            if (pixels > .95f * g * g) continue;
            int dark = 255;
            int r = Math.round(.35f * g);
            for (int py = y - r; py <= y + r; py++)
                for (int px = x - r; px <= x + r; px++)
                    dark = Math.min(dark, source[py*w+px] & 255);
            boolean faintFragment = dark >= 100 && e.beamCount() > 0 && n.head().area() < .95f*g*g;
            if (n.head().area() < .28f*g*g && e.beamCount() >= 2 && continuousBeam(source,w,h,x,y,g)) {
                notes.remove(i);
                continue;
            }
            if (e.stemDirection() == 0 && (faintFragment || dark >= 60 && n.head().area() < .32f*g*g)
                    && (source[y*w+x] & 255) >= 75 && e.augmentationDots() == 0) {
                for (int k = Math.max(0,i-32); k < Math.min(notes.size(),i+33); k++) {
                    var anchor = notes.get(k);
                    if (anchor.event().measureIndex() == e.measureIndex()
                            && anchor.event().staffIndex() == e.staffIndex()
                            && anchor.head().area() > .8f*g*g && anchor.event().beamCount() > 0
                            && Math.abs(anchor.head().centerX() - x) < (faintFragment ? .6f : 4f)*g
                            && Math.abs(anchor.head().centerY() - y) < 5*g
                            && (source[Math.round(anchor.head().centerY())*w + Math.round(anchor.head().centerX())] & 255)
                                    < dark - 35) {
                        notes.remove(i);
                        break;
                    }
                }
            }
        }
        for (int i = 0; i < notes.size(); i++) {
            var left = notes.get(i);
            float g = left.staffGap();
            if (left.event().staffCount() < 3 || left.event().beamCount() != 2
                    || left.head().area() < .8f*g*g || g < 9 || g > 30) continue;
            int first = -1, second = -1, beam = -1, end = -1;
            for (int j = i+1; j < Math.min(notes.size(),i+40); j++) {
                var next = notes.get(j);
                if (next.event().measureIndex() != left.event().measureIndex()
                        || next.event().staffIndex() != left.event().staffIndex()) continue;
                float dx = (next.head().centerX()-left.head().centerX())/g;
                float dy = (next.head().centerY()-left.head().centerY())/g;
                if (dx > 5.9f) break;
                if (dx > 4.4f && dy > .15f && dy < .85f && next.event().beamCount() == 1
                        && next.head().area() > .8f*g*g) { end = j; break; }
                if (dx > 1.25f && dx < 2.1f && dy < -.2f && dy > -.85f) first = j;
                else if (dx > 2.6f && dx < 3.65f && Math.abs(dy) < .3f) second = j;
                else if (dx > 1.8f && dx < 2.8f && dy < -1.2f && dy > -2.15f
                        && next.event().stemDirection() == 0 && next.head().area() < g*g) beam = j;
                else break;
            }
            if (first < 0 && second >= 0 && end >= 0 && beam < 0
                    && smallPrintedHead(notes.get(second), labels, w, h, g)) {
                var right = notes.get(second);
                int x = Math.round((left.head().centerX() + right.head().centerX()) * .5f);
                int y = Math.round(left.head().centerY() - .5f*g);
                // A notehead touching a slur may lose its event while retaining
                // an isolated small semantic island and a dark printed center.
                int radius = Math.round(.65f*g);
                if (x <= radius || x+radius >= w || y <= radius || y+radius >= h) continue;
                int count = 0, sx = 0, sy = 0, minX = w, maxX = 0, minY = h, maxY = 0;
                for (int row = y-radius; row <= y+radius; row++)
                    for (int col = x-radius; col <= x+radius; col++)
                        if (labels[row*w+col] == OmrMeasurePostProcessor.NOTEHEAD) {
                            count++; sx += col; sy += row;
                            minX = Math.min(minX, col); maxX = Math.max(maxX, col);
                            minY = Math.min(minY, row); maxY = Math.max(maxY, row);
                        }
                if (count < .25f*g*g || count > .65f*g*g || minX <= x-radius || maxX >= x+radius
                        || minY <= y-radius || maxY >= y+radius || Math.abs((float)sy/count-y) > .2f*g
                        || (source[(sy/count)*w + sx/count] & 255) > 90) continue;
                var head = new Component(count, minX, maxX, minY, maxY, (float)sx/count, (float)sy/count);
                var origin = left.event();
                float position = origin.positionInMeasure() + (right.event().positionInMeasure()
                        - origin.positionInMeasure()) * (head.centerX()-left.head().centerX())
                        / (right.head().centerX()-left.head().centerX());
                var event = new ScoreNoteEvent(origin.measureIndex(), position, origin.staffStep()+1,
                        origin.staffIndex(), origin.staffCount(), head.centerY()/h, false, 0, 1,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 1);
                first = second;
                while (first > i+1 && notes.get(first-1).event().positionInMeasure() > position) first--;
                notes.add(first, new DetectedNote(event, head, g));
                second++;
            }


            if (first < 0 || second < 0 || end < 0) continue;
            var a = notes.get(first);
            var b = notes.get(second);
            if (!smallPrintedHead(a, labels, w, h, g) || !smallPrintedHead(b, labels, w, h, g)) continue;
            // The first small head occupies the apparent augmentation dot.
            if (left.event().augmentationDots() == 1 && a.head().centerX() - left.head().centerX() < 2*g)
                notes.set(i, new DetectedNote(left.event().withoutAugmentationDots(), left.head(), g));
            notes.set(first, new DetectedNote(GraceNoteOwnership.asEngravedGrace(a.event(), 1).withStemDirection(1), a.head(), g));
            notes.set(second, new DetectedNote(GraceNoteOwnership.asEngravedGrace(b.event(), 1).withStemDirection(1), b.head(), g));
            if (beam >= 0) notes.remove(beam);
        }
    }

    private static boolean smallPrintedHead(DetectedNote n, byte[] labels, int w, int h, float g) {
        int x = Math.round(n.head().centerX()), y = Math.round(n.head().centerY());
        if (x < g || x + g >= w || y < g || y + g >= h) return false;
        int mass = labelMass(labels, w, x, y, g);
        return mass > .2f*g*g && mass < .65f*g*g;
    }

    private static int labelMass(byte[] labels, int width, int x, int y, float g) {
        int count = 0, dx = Math.round(.65f*g), dy = Math.round(.5f*g);
        for (int row = y-dy; row <= y+dy; row++)
            for (int col = x-dx; col <= x+dx; col++)
                if (labels[row*width+col] == OmrMeasurePostProcessor.NOTEHEAD) count++;
        return count;
    }

    static boolean continuousBeam(byte[] source, int w, int h, int x, int y, float gap) {
        int radius = Math.round(1.8f * gap);
        if (x < radius || x + radius >= w || y < gap || y + gap >= h) return false;
        // A thin staff line on shaded paper must not look like a solid beam.
        int paper = 0;
        int step = Math.max(1, Math.round(.25f * gap));
        for (int dy = -(int) gap; dy <= gap && paper < 132; dy += step)
            for (int col = x - radius; col <= x + radius; col += step)
                paper = Math.max(paper, source[(y + dy) * w + col] & 255);
        int limit = Math.min(100, paper - 32);
        int thick = 0;
        for (int row = y - Math.round(.5f * gap); row <= y + .5f * gap; row++) {
            int col = x - radius;
            while (col <= x + radius && (source[row * w + col] & 255) < limit) col++;
            thick = col > x + radius ? thick + 1 : 0;
            if (thick >= gap * .32f) return true;
        }
        return false;
    }

    static Map<Staff, Component> repeatedAltoHeaders(
            List<Staff> staffs, List<Component> glyphs, byte[] gray, int width, int height) {
        if (staffs.size() < 2 || gray == null || staffs.stream().anyMatch(s -> s.count != 1))
            return Map.of();
        var found = new IdentityHashMap<Staff, Component>();
        for (Staff staff : staffs) {
            for (Component glyph : glyphs) {
                // The upper bowl may be the only surviving connected component.
                if (glyph.minX() > width * .25f || glyph.maxX() - glyph.minX() < staff.gap * .6f
                        || glyph.maxX() - glyph.minX() > staff.gap * 3.1f
                        || glyph.maxY() - glyph.minY() < staff.gap * .95f
                        || Math.abs(glyph.minY() - staff.top) > staff.gap) continue;
                var frame = headerPrintedFrame(staff, glyph.centerX());
                if (Math.abs(glyph.minY() - frame.top) > frame.gap * .45f
                        || glyph.maxY() > frame.bottom + frame.gap * .45f) continue;
                int left = Math.round(glyph.maxX() - 2.65f * frame.gap);
                if (PrintedCClef.softAlto(gray, width, height, left, glyph.maxX(), frame.bottom, frame.gap)) {
                    found.put(staff, glyph);
                    break;
                }
            }
        }
        return found.size() >= 2 ? found : Map.of();
    }

    static Staff headerPrintedFrame(Staff staff, float x) {
        if (staff.pitchTrack == null) return staff;
        float[] local = staff.pitchTrack.at(x);
        if (!Float.isFinite(local[0]) || !Float.isFinite(local[1]) || local[1] <= 0) return staff;
        return new Staff(local[0] - 4 * local[1], local[0], local[1]);
    }

    /** A SYMBOL label may own a header only as a complete bounded treble body. */
    static boolean completeHeaderTreble(Component glyph, Staff staff) {
        Staff printed = headerPrintedFrame(staff, glyph.centerX());
        float gap = printed.gap,
                glyphHeight = glyph.maxY() - glyph.minY() + 1,
                glyphWidth = glyph.maxX() - glyph.minX() + 1;
        return glyphHeight >= gap * 4.8f
                && glyphHeight <= gap * 8.8f
                && glyphWidth >= gap * 1.25f
                && glyphWidth <= gap * 3.8f
                && glyph.area() >= gap * gap * 1.65f
                && OpeningSignatureRuns.completeHeaderClef(glyph, staff)
                && Math.abs(glyph.centerY() - (printed.top + printed.bottom) * .5f) < gap * 1.1f;
    }

    static boolean orderedPrintedSharpSubset(List<SignatureGlyph> run, Staff staff, int omitted) {
        int previous = -1;
        float previousX = 0;
        for (int i = 0; i < run.size(); i++) {
            var glyph = run.get(i);
            int index = i < omitted ? i : i + 1;
            var frame = headerPrintedFrame(staff, glyph.x());
            float expected = frame.top - KeySignatureChanges.TREBLE_SHARP_STEPS[index] * frame.gap * .5f;
            if (!Float.isFinite(glyph.pitchY()) || Math.abs(glyph.pitchY() - expected) > frame.gap * .37f)
                return false;
            if (i > 0) {
                float advance = (glyph.x() - previousX) / (index - previous);
                if (advance < frame.gap * .8f || advance > frame.gap * 1.42f) return false;
            }
            previous = index;
            previousX = glyph.x();
        }
        return true;
    }

    static boolean orderedPrintedSharpPitches(List<SignatureGlyph> run, Staff staff) {
        if (run.size() < 2 || run.size() > KeySignatureChanges.TREBLE_SHARP_STEPS.length) return false;
        for (int i = 0; i < run.size(); i++) {
            var glyph = run.get(i);
            if (glyph.printedBody() == null || !Float.isFinite(glyph.pitchY())) return false;
            Staff frame = headerPrintedFrame(staff, glyph.x());
            int step = Math.round((frame.top - glyph.pitchY()) * 2 / frame.gap);
            if (Math.floorMod(step, 7) != Math.floorMod(KeySignatureChanges.TREBLE_SHARP_STEPS[i], 7)) return false;
            if (i > 0
                    && (glyph.x() - run.get(i - 1).x() < frame.gap * .65f
                            || glyph.x() - run.get(i - 1).x() > frame.gap * 2.2f)) return false;
        }
        return true;
    }

    static boolean firstPrintedHeaderSharp(
            SignatureGlyph glyph, Component clef, Staff staff) {
        if (clef == null
                || glyph.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                || !Float.isFinite(glyph.pitchY())) return false;
        Staff printed = headerPrintedFrame(staff, glyph.x());
        return glyph.x() > clef.maxX()
                && glyph.x() - clef.maxX() < printed.gap * 2.2f
                && Math.abs(glyph.pitchY() - printed.top) <= printed.gap * .35f;
    }

    /** A mask island contained by the proved printed sharp cannot truncate its header. */
    static boolean headerSharpOwnsFragment(
            List<SignatureGlyph> glyphs, Component head, Component clef, Staff staff) {
        for (SignatureGlyph glyph : glyphs) {
            if (!firstPrintedHeaderSharp(glyph, clef, staff) || glyph.printedBody() == null) continue;
            Component body = glyph.printedBody();
            if (head.minX() >= body.minX() - 1
                    && head.maxX() <= body.maxX() + 1
                    && head.minY() >= body.minY() - 1
                    && head.maxY() <= body.maxY() + 1) return true;
        }
        return false;
    }

    /** A flat pair printed alongside a natural can belong to one opening chord. */
    static boolean openingChordOwnsFlatPair(byte[] labels, byte[] gray, byte[] source,
            int width, int height, List<Component> heads, List<Staff> staffs, Staff staff, float firstHead,
            List<SignatureGlyph> run, Map<AccidentalCandidate, Float> recognized,
            Map<Component, Component> openingChordFlats) {
        if (gray == null || source == null || source.length != gray.length || !Float.isFinite(firstHead))
            return false;
        float gap = staff.pitchGap;
        float near = run.get(1).x();
        if (firstHead - near < gap * .35f || firstHead - near > gap * 1.1f) return false;
        var column = new ArrayList<Component>();
        for (var head : heads)
            if (Math.abs(head.minX() - firstHead) <= gap * .25f
                    && StaffHeadAssignment.nearestHeadStaff(staffs, head.centerY()) == staff
                    && head.maxX() - head.minX() >= gap * .8f
                    && head.maxY() - head.minY() >= gap * .7f)
                column.add(head);
        if (column.size() != 3) return false;
        column.sort(Comparator.comparingDouble(Component::centerY));
        Component[] flatOwners = new Component[2];
        for (int i = 0; i < 2; i++) {
            float flat = run.get(i).x();
            Component head = column.get(1 - i);
            boolean clear = false;
            for (var candidate : recognized.keySet()) {
                Component glyph = candidate.component();
                if (Math.abs(glyph.centerX() - flat) > gap * .11f
                        || Math.abs(flatPitchCenter(labels, width, candidate, gap) - head.centerY()) > gap * .46f
                        || glyph.maxX() > head.minX()
                        || !chordAccidentalInk(labels, gray, source, width, candidate, gap, false)) continue;
                clear = true;
                flatOwners[1 - i] = glyph;
                break;
            }
            if (!clear) return false;
        }
        Component bottom = column.get(2);
        for (var candidate : recognized.keySet()) {
            Component glyph = candidate.component();
            if (Math.abs(glyph.centerX() - near) <= gap * .32f
                    && glyph.maxX() <= bottom.minX()
                    && Math.abs(glyph.centerY() - bottom.centerY()) <= gap * .34f
                    && chordAccidentalInk(labels, gray, source, width, candidate, gap, true)) {
                if (openingChordFlats != null)
                    for (int i = 0; i < flatOwners.length; i++)
                        openingChordFlats.put(column.get(i), flatOwners[i]);
                return true;
            }
        }
        return false;
    }

    static boolean chordAccidentalInk(byte[] labels, byte[] gray, byte[] source, int width,
            AccidentalCandidate candidate, float gap, boolean natural) {
        Component glyph = candidate.component();
        int w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
        if (w < gap * .45f || w > gap * 1.65f || h < gap * 1.7f || h > gap * 3.45f)
            return false;
        byte[] ink = new byte[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int at = (y + glyph.minY()) * width + x + glyph.minX();
                if (candidate.matches(labels[at]) && (gray[at] & 255) < 205 && (source[at] & 255) < 205)
                    ink[y * w + x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
        for (var shape : findComponents(ink, w, h, OmrMeasurePostProcessor.CLEF_OR_KEY)) {
            if (shape.area() < glyph.area() * .76f) continue;
            var literal = new AccidentalCandidate(shape, OmrMeasurePostProcessor.CLEF_OR_KEY);
            if (natural ? AccidentalPitchCenters.isNaturalGlyph(ink, w, h, literal, gap)
                    : AccidentalPitchCenters.isFlatGlyph(ink, w, h, literal, gap)) return true;
        }
        return false;
    }

    /** A staff stripe can separate the upper spine from the bowl of the first flat. */
    static List<SignatureGlyph> recoverSplitOpeningFlat(
            byte[] labels, byte[] gray, int width, int height,
            List<AccidentalCandidate> candidates, Staff staff, Component clef,
            List<SignatureGlyph> run, Map<AccidentalCandidate, Float> recognized,
            List<SignatureGlyph> rawHeader, java.util.Set<AccidentalCandidate> corroboratedSharps,
            float firstHead) {
        if (run.size() < 3 || run.size() > 7 || gray == null) return run;
        float gap = staff.gap;
        SignatureGlyph leading = run.get(0);
        if (leading.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP
                || leading.x() - clef.maxX() > gap * 2.2f
                || firstHead - run.get(run.size() - 1).x() < gap * 1.65f
                || rawHeader.stream().anyMatch(g -> g.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                        && Math.abs(g.x() - leading.x()) < gap * .45f)) return run;
        for (int i = 1; i < run.size(); i++) {
            float spacing = run.get(i).x() - run.get(i - 1).x();
            if (run.get(i).accidental() != ScoreNoteEvent.ACCIDENTAL_FLAT
                    || spacing < gap * .7f || spacing > gap * 1.6f) return run;
        }
        for (var entry : recognized.entrySet()) {
            AccidentalCandidate lower = entry.getKey();
            Component bowl = lower.component();
            if (lower.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                    || corroboratedSharps.contains(lower)
                    || Math.abs(entry.getValue() - leading.x()) >= gap * .1f
                    || bowl.minX() <= clef.maxX()
                    || bowl.minY() <= staff.top + gap * .8f
                    || bowl.minY() >= staff.top + gap * 1.65f) continue;
            for (var upper : candidates) {
                Component spine = upper.component();
                if (upper.label() != lower.label() || Math.abs(spine.minX() - bowl.minX()) > gap * .18f
                        || spine.maxX() - spine.minX() > gap * .34f
                        || spine.maxY() - spine.minY() < gap * .7f
                        || bowl.minY() <= spine.maxY() || bowl.minY() - spine.maxY() > gap * .35f)
                    continue;
                int left = Math.min(spine.minX(), bowl.minX()), top = spine.minY();
                int right = bowl.maxX(), bottom = bowl.maxY();
                if (right - left > gap * 1.25f
                        || bottom - top < gap * 2.3f || bottom - top > gap * 3.2f
                        || !PrintedFlatGlyph.matches(gray, width, height, left, top, right, bottom, gap))
                    continue;
                var joined = new AccidentalCandidate(
                        new Component(spine.area() + bowl.area(), left, right, top, bottom,
                                leading.x(), (top + bottom) * .5f), lower.label());
                float pitch = flatPitchCenter(labels, width, joined, staff.pitchGap);
                if (Math.abs(pitch - (staff.top + gap * 2)) > gap * .45f) continue;
                var corrected = new ArrayList<>(run);
                corrected.set(0, new SignatureGlyph(leading.x(), ScoreNoteEvent.ACCIDENTAL_FLAT));
                var owners = new HashMap<>(recognized);
                owners.remove(lower);
                owners.put(joined, leading.x());
                if (!orderedSignaturePitches(labels, width, height, corrected, owners, staff))
                    continue;
                recognized.clear();
                recognized.putAll(owners);
                return corrected;
            }
        }
        return run;
    }

    // F then C in a conventional two-sharp signature descends a fourth.
    // The same pitch classes rising a fifth can belong to a compact chord.
    static boolean ascendingChordSharps(byte[] labels, byte[] gray, byte[] source, int width,
            int height, float boundary, float firstHead, Staff staff, List<Component> heads, List<SignatureGlyph> run,
            Map<AccidentalCandidate, Float> recognized, List<Component> aliases) {
        float gap = staff.pitchGap;
        if (gap < 9 || gap > 40 || gray == null || gray.length != (long) width * height
                || run.get(0).x() - boundary < .74f * gap || run.get(1).x() - boundary > 4 * gap)
            return false;
        AccidentalCandidate a = null, b = null;
        for (var e : recognized.entrySet()) {
            if (Math.abs(e.getValue() - run.get(0).x()) < gap * .1f) a = e.getKey();
            if (Math.abs(e.getValue() - run.get(1).x()) < gap * .1f) b = e.getKey();
        }
        if (a == null || b == null || a == b || firstHead - b.component().maxX() > .52f * gap) return false;
        float y1 = sharpPitchCenter(labels, width, height, a, gap);
        float y2 = sharpPitchCenter(labels, width, height, b, gap);
        if (!(Math.abs(y1 - y2 - 2 * gap) < .28f * gap)) return false;
        Component alias = null;
        if (firstHead < b.component().maxX() && aliases != null && RasterEvidence.sameRaster(gray, source)) {
            // A shard inside the second sharp can precede both genuine heads. Verify
            // both crossbar ends and the gap between them before moving the boundary.
            float next = Float.MAX_VALUE;
            for (var h : heads) {
                if (Math.abs(h.centerY() - y2) > .75f * gap) continue;
                if (h.minX() == firstHead) {
                    if (alias != null || h.minX() <= run.get(1).x() || h.maxX() > b.component().maxX() + 1
                            || h.maxX() - h.minX() > .48f * gap || h.maxY() - h.minY() > .48f * gap
                            || h.centerY() < y2 + .18f * gap) return false;
                    alias = h;
                } else if (h.minX() > firstHead) next = Math.min(next, h.minX());
            }
            if (alias == null || !splitSharpTips(labels, gray, source, width, height,
                    run.get(1).x(), y2, alias, gap)) return false;
            firstHead = next;
        }
        float clearance = firstHead - b.component().maxX();
        if (clearance < .05f * gap || clearance > .52f * gap) return false;
        Component one = null, two = null;
        for (var h : heads) {
            if (Math.abs(h.minX() - firstHead) > .18f * gap
                    || h.maxX() - h.minX() < .75f * gap || h.maxX() - h.minX() > 1.75f * gap
                    || h.maxY() - h.minY() < .58f * gap || h.maxY() - h.minY() > 1.43f * gap) continue;
            if (Math.abs(h.centerY() - y1) <= .34f * gap) one = h;
            if (Math.abs(h.centerY() - y2) <= .34f * gap) two = h;
        }
        if (one == null || two == null || Math.abs(one.centerX() - two.centerX()) > .18f * gap) return false;
        if (!chordBodies(gray, width, one, two, gap) || source != null && source != gray
                && (source.length != gray.length || !chordBodies(source, width, one, two, gap))) return false;
        if (alias != null) aliases.add(alias);
        return true;
    }

    private static boolean splitSharpTips(byte[] labels, byte[] gray, byte[] raw, int width, int height,
            float cx, float cy, Component alias, float gap) {
        int x = Math.round(alias.centerX()), y = Math.round(cy), left = Math.round(cx);
        int reach = Math.round(gap * .92f);
        if (left < 0 || x >= width || x - left < gap * .30f || y < reach || y + reach >= height) return false;
        int middle = y * width + x;
        if ((gray[middle] & 255) < 190 || (raw[middle] & 255) < 190) return false;
        for (int dir = -1; dir <= 1; dir += 2) {
            int joined = 0;
            for (int i = Math.round(gap * .15f); i <= reach; i++) {
                int row = y + dir * i, at = row * width;
                if (labels[at + x] != OmrMeasurePostProcessor.NOTEHEAD
                        || dir > 0 && (row < alias.minY() || row > alias.maxY())) continue;
                int col = left;
                while (col <= x && (gray[at + col] & 255) < 175 && (raw[at + col] & 255) < 175) col++;
                if (col > x) joined++;
            }
            if (joined < .14f * gap) return false;
        }
        return true;
    }

    static boolean chordBodies(byte[] gray, int width, Component a, Component b, float gap) {
        return chordBody(gray, width, a, gap) && chordBody(gray, width, b, gap);
    }

    static boolean chordBody(byte[] gray, int width, Component h, float gap) {
        if (h.minX() < 0 || h.minY() < 0 || h.maxX() >= width || h.maxY() >= gray.length / width) return false;
        int n = 0;
        for (int y = h.minY(); y <= h.maxY(); y++)
            for (int x = h.minX(); x <= h.maxX(); x++)
                if ((gray[y * width + x] & 255) < 160) n++;
        return n >= .37f * gap * gap;
    }

    // A stroke of the opening cut-time sign can be segmented as a flat.
    // Both exposures must show the complete sign on two separate staves.
    static boolean cutAtFlat(byte[] gray, byte[] source, int width, int height,
            float x, float top, float gap) {
        if (gap < 7 || gap > 32 || x < gap * 2 || x >= width - gap * 2) return false;
        for (int dy = -2; dy <= 2; dy++) {
            int first = Math.round(top) + dy;
            for (int left = Math.round(x - gap * 1.25f); left <= x - gap * .5f; left++)
                for (int right = Math.round(x + gap * .35f); right <= x + gap * 1.35f; right++)
                    if (CommonTimeMeter.readTerminalCut(gray, width, height, left, right, first, gap)
                            && CommonTimeMeter.readTerminalCut(source, width, height, left, right, first, gap))
                        return true;
        }
        return false;
    }

    static LocalFlatColumn localFlatColumn(byte[] labels, byte[] gray, byte[] raw, int width,
            List<Component> heads, Staff staff, float firstHead, List<SignatureGlyph> run,
            Map<AccidentalCandidate, Float> recognized, boolean afterRest) {
        return localFlatColumn(labels, gray, raw, width, heads, staff, firstHead, run, recognized, afterRest, .96f);
    }

    static LocalFlatColumn localFlatColumn(byte[] labels, byte[] gray, byte[] raw, int width,
            List<Component> heads, Staff staff, float firstHead, List<SignatureGlyph> run,
            Map<AccidentalCandidate, Float> recognized, boolean afterRest, float reach) {
        return localFlatColumn(labels, gray, raw, width, heads, staff, firstHead, run, recognized,
                afterRest, reach, afterRest ? .50f : .42f);
    }

    static LocalFlatColumn localFlatColumn(byte[] labels, byte[] gray, byte[] raw, int width,
            List<Component> heads, Staff staff, float firstHead, List<SignatureGlyph> run,
            Map<AccidentalCandidate, Float> recognized, boolean afterRest, float reach, float clearance) {
        float gap = staff.pitchGap;
        if (!RasterEvidence.sameRaster(gray, raw) || !(gap >= 7 && gap <= 40)
                || firstHead - run.get(1).x() < gap * .35f || firstHead - run.get(1).x() > gap * reach) return null;
        Component low = null, high = null, lowFlat = null, highFlat = null;
        int overlap = 0;
        for (int i = 0; i < 2; i++) {
            AccidentalCandidate flat = null;
            for (var entry : recognized.entrySet()) {
                if (Math.abs(entry.getValue() - run.get(i).x()) > gap * .10f) continue;
                if (flat != null) return null;
                flat = entry.getKey();
            }
            if (flat == null || firstHead <= flat.component().maxX()
                    || i == 1 && firstHead - flat.component().maxX() > clearance * gap
                    || !(afterRest ? AccidentalPitchCenters.isFlatGlyph(labels, width, gray.length / width, flat, gap)
                            : chordAccidentalInk(labels, gray, raw, width, flat, gap, false))) return null;
            if (i == 0) overlap = flat.component().maxX() + 1;
            else overlap -= flat.component().minX();
            float center = flatPitchCenter(labels, width, flat, gap);
            Component owner = null;
            for (var h : heads) {
                if (Math.abs(h.minX() - firstHead) > gap * .17f || Math.abs(h.centerY() - center) > gap * (afterRest ? .4f : .34f)
                        || h.maxX() - h.minX() < gap * (afterRest ? .5f : .8f)
                        || h.maxY() - h.minY() < gap * (afterRest ? .5f : .7f)) continue;
                if (owner != null) return null;
                owner = h;
            }
            if (owner == null) return null;
            if (i == 0) {
                low = owner;
                lowFlat = flat.component();
            } else {
                high = owner;
                highFlat = flat.component();
            }
        }
        float interval = (low.centerY() - high.centerY()) * 2 / gap;
        int steps = Math.round(interval);
        float bodyGap = afterRest ? gap * .66f : gap;
        // A third can own two aligned flats without forming the fourth or
        // fifth required by a matching pair of printed key signatures.
        if (steps < 2 || steps > 4 || Math.abs(interval - steps) > (afterRest ? .33f : .20f)
                || Math.abs(low.centerX() - high.centerX()) > gap * .14f
                || !chordBodies(gray, width, low, high, bodyGap) || !chordBodies(raw, width, low, high, bodyGap)) return null;
        float spacing = run.get(1).x() - run.get(0).x();
        return new LocalFlatColumn(staff.index, steps, run.get(0).x(), run.get(1).x(), low.centerX(), gap,
                !afterRest && overlap >= .18f * gap && spacing >= .2f * gap && spacing < .65f * gap, low, lowFlat, high, highFlat);
    }

    /** Adjacent key symbols follow fourths/fifths; a nearby note accidental need not. */
    static boolean orderedSignaturePitches(
            byte[] labels,
            int width,
            int height,
            List<SignatureGlyph> run,
            Map<AccidentalCandidate, Float> recognized,
            Staff staff) {
        if (run.size() < 2) return false;
        int family = run.get(0).accidental();
        float previous = 0;
        if (family != ScoreNoteEvent.ACCIDENTAL_FLAT && family != ScoreNoteEvent.ACCIDENTAL_SHARP)
            return false;
        for (int i = 0; i < run.size(); i++) {
            SignatureGlyph symbol = run.get(i);
            if (symbol.accidental() != family) return false;
            AccidentalCandidate owner = null;
            for (var entry : recognized.entrySet())
                if (Math.abs(entry.getValue() - symbol.x()) < staff.gap * .1f) {
                    owner = entry.getKey();
                    break;
                }
            if (owner == null) return false;
            float center =
                    family == ScoreNoteEvent.ACCIDENTAL_FLAT
                            ? flatPitchCenter(labels, width, owner, staff.pitchGap)
                            : sharpPitchCenter(labels, width, height, owner, staff.pitchGap);
            if (!Float.isFinite(center)) return false;
            int interval = Math.round((previous - center) * 2 / staff.pitchGap);
            if (i > 0
                    && Math.floorMod(interval, 7)
                            != (family == ScoreNoteEvent.ACCIDENTAL_FLAT ? 3 : 4)) return false;
            previous = center;
        }
        return true;
    }

    /**
     * A staff stripe can leave only one lobe of a sharp in the semantic mask. Recover its narrow
     * printed column only when both complete spines and both crossbars prove a sharp; a flat's bowl
     * alone cannot supply that evidence.
     */
    static float printedSignatureSharpCenter(
            byte[] gray, int width, int height, AccidentalCandidate candidate, float gap) {
        return printedSignatureSharp(gray, width, height, candidate, gap, false);
    }

    static float printedSignatureSharp(
            byte[] gray,
            int width,
            int height,
            AccidentalCandidate candidate,
            float gap,
            boolean pitch) {
        for (float margin : new float[] {.3f, .45f, .6f}) {
            float result =
                    AccidentalPitchCenters.printedSignatureSharpInCrop(gray, width, height, candidate, gap, pitch, margin);
            if (Float.isFinite(result)) return result;
        }
        return Float.NaN;
    }

    /** A visibly unfinished extra sharp cannot prove that a repeated key has fewer sharps. */
    static boolean unfinishedSharpTail(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<AccidentalCandidate> candidates,
            List<SignatureGlyph> run,
            Staff staff,
            float firstHead,
            boolean allowPartialConfidence) {
        float lastX = run.get(run.size() - 1).x(), lastPitch = Float.NaN;
        for (AccidentalCandidate candidate : candidates)
            if (Math.abs(candidate.component().centerX() - lastX) < staff.gap * .35f
                    && candidate.component().centerY() >= staff.top - staff.gap * 2.25f
                    && candidate.component().centerY() <= staff.bottom + staff.gap * 2.25f) {
                float pitch = sharpPitchCenter(labels, width, height, candidate, staff.gap);
                if (!Float.isFinite(pitch))
                    pitch = printedSignatureSharp(gray, width, height, candidate, staff.gap, true);
                if (Float.isFinite(pitch)) lastPitch = pitch;
            }
        if (!Float.isFinite(lastPitch))
            for (var glyph :
                    OpeningSignatureRuns.printedHeaderSymbols(
                            gray,
                            width,
                            height,
                            run.get(0).x() - staff.gap,
                            firstHead - staff.gap * .28f,
                            staff))
                if (glyph.accidental() == ScoreNoteEvent.ACCIDENTAL_SHARP
                        && Math.abs(glyph.x() - lastX) < staff.gap * .35f
                        && Float.isFinite(glyph.pitchY())) lastPitch = glyph.pitchY();
        if (!Float.isFinite(lastPitch)) return false;
        // A source-supported possible next sharp makes this staff's smaller
        // repeated signature unproven. This grants no glyph/head ownership;
        // the sole caller already limits this to a positive-key decrease.
        if (allowPartialConfidence) {
            var partial =
                    PartialSignatureConfidence.inspect(
                            gray, labels, width, height, lastX, lastPitch, staff.gap, firstHead);
            if (partial.state == PartialSignatureConfidence.State.PARTIAL_POSSIBLE_SHARP
                    && partial.sameSource(gray, labels, width, height)) return true;
        }

        for (AccidentalCandidate candidate : candidates) {
            Component c = candidate.component();
            float dx = c.centerX() - lastX;
            if (candidate.label() != OmrMeasurePostProcessor.CLEF_OR_KEY
                            && candidate.label() != OmrMeasurePostProcessor.SYMBOL
                    || c.centerY() < staff.top - staff.gap * 2.25f
                    || c.centerY() > staff.bottom + staff.gap * 2.25f
                    || dx < staff.gap * .65f
                    || dx > staff.gap * 1.85f
                    || firstHead - c.centerX() < staff.gap * 1.35f
                    || c.maxX() - c.minX() + 1 < staff.gap * .5f
                    || c.maxX() - c.minX() + 1 > staff.gap * 1.8f
                    || c.maxY() - c.minY() + 1 < staff.gap * 1.2f
                    || c.maxY() - c.minY() + 1 > staff.gap * 3.65f
                    || c.area() < staff.gap * staff.gap * .3f
                    || AccidentalPitchCenters.isNaturalGlyph(labels, width, height, candidate, staff.gap)
                    || AccidentalPitchCenters.isFlatGlyph(labels, width, height, candidate, staff.gap)
                    || AccidentalPitchCenters.isSharpGlyph(labels, width, height, candidate, staff.gap)) continue;
            for (float expected :
                    new float[] {lastPitch + staff.gap * 1.5f, lastPitch - staff.gap * 2f})
                if (expected >= c.minY() - staff.gap * .2f && expected <= c.maxY() + staff.gap * .2f)
                    return true;
        }
        return false;
    }

    static List<AccidentalCandidate> splitSignatureSharpRun(
            byte[] labels,
            int width,
            int height,
            AccidentalCandidate candidate,
            float gap,
            int remaining) {
        Component box = candidate.component();
        if (AccidentalPitchCenters.isSharpGlyph(labels, width, height, candidate, gap)) return List.of(candidate);
        if (remaining < 2
                || box.maxX() - box.minX() + 1 < gap * 1.65f
                || box.maxX() - box.minX() + 1 > gap * remaining * 1.8f
                || box.maxY() - box.minY() + 1 > gap * 7f) return List.of();
        int first = box.minX() + Math.max(3, Math.round(gap * .65f));
        int last =
                Math.min(
                        box.maxX() - Math.max(3, Math.round(gap * .65f)),
                        box.minX() + Math.round(gap * 1.8f));
        for (int cut = first; cut <= last; cut++) {
            AccidentalCandidate left = signatureSlice(labels, width, candidate, box.minX(), cut);
            if (left == null) continue;
            float leftPitch = sharpPitchCenter(labels, width, height, left, gap);
            if (!Float.isFinite(leftPitch)) continue;
            AccidentalCandidate right = signatureSlice(labels, width, candidate, cut + 1, box.maxX());
            if (right == null) continue;
            List<AccidentalCandidate> rest =
                    splitSignatureSharpRun(labels, width, height, right, gap, remaining - 1);
            if (rest.isEmpty()) continue;
            float delta = sharpPitchCenter(labels, width, height, rest.get(0), gap) - leftPitch;
            // Consecutive signature sharps alternate a fourth down or a fifth up.
            if (Math.abs(delta - gap * 1.5f) > gap * .55f
                    && Math.abs(delta + gap * 2f) > gap * .55f) continue;
            List<AccidentalCandidate> result = new ArrayList<>();
            result.add(left);
            result.addAll(rest);
            return result;
        }
        return List.of();
    }

    static AccidentalCandidate signatureSlice(
            byte[] labels, int width, AccidentalCandidate candidate, int left, int right) {
        Component box = candidate.component();
        int cropWidth = right - left + 1, cropHeight = box.maxY() - box.minY() + 1;
        byte[] crop = new byte[cropWidth * cropHeight];
        for (int y = box.minY(); y <= box.maxY(); y++)
            for (int x = left; x <= right; x++)
                if (candidate.matches(labels[y * width + x]))
                    crop[(y - box.minY()) * cropWidth + x - left] = 3;
        Component best = null;
        for (Component piece : findComponents(crop, cropWidth, cropHeight, (byte) 3))
            if (best == null || piece.area() > best.area()) best = piece;
        return best == null
                ? null
                : new AccidentalCandidate(
                        new Component(
                                best.area(),
                                best.minX() + left,
                                best.maxX() + left,
                                best.minY() + box.minY(),
                                best.maxY() + box.minY(),
                                best.centerX() + left,
                                best.centerY() + box.minY()),
                        candidate.label());
    }

    /** Reconnect a signature glyph cut horizontally by a staff-labelled scan line. */
    static List<AccidentalCandidate> joinSignatureFragments(
            byte[] labels, int width, List<AccidentalCandidate> candidates, List<Staff> staffs) {
        List<AccidentalCandidate> joined = new ArrayList<>(candidates);
        for (int i = 0; i < joined.size(); i++) {
            AccidentalCandidate a = joined.get(i);
            if (a.label() != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
            Staff staff = StaffHeadAssignment.nearestHeadStaff(staffs, a.component().centerY());
            if (staff == null) continue;
            float gap = staff.gap;
            for (int j = i + 1; j < joined.size(); j++) {
                AccidentalCandidate b = joined.get(j);
                if (b.label() != a.label()) continue;
                Component upper = a.component().minY() < b.component().minY() ? a.component() : b.component();
                Component lower = upper == a.component() ? b.component() : a.component();
                int separation = lower.minY() - upper.maxY() - 1;
                int left = Math.max(upper.minX(), lower.minX()),
                        right = Math.min(upper.maxX(), lower.maxX());
                if (separation < 0
                        || separation > gap * .35f
                        // A staff line can separate a flat's thin upper stem from its wider
                        // lower bowl. Require overlap of the narrower fragment; requiring
                        // the bowl's width leaves a truncated glyph that can resemble a sharp.
                        || right - left + 1
                                < Math.min(upper.maxX() - upper.minX() + 1, lower.maxX() - lower.minX() + 1)
                                        * .70f
                        || lower.maxY() - upper.minY() + 1 > gap * 3.65f
                        || Math.max(upper.maxX(), lower.maxX()) - Math.min(upper.minX(), lower.minX()) + 1
                                > gap * 1.65f) continue;
                boolean staffCut = false;
                for (int y = upper.maxY(); y <= lower.minY(); y++)
                    if (StemStrokeEvidence.rowLabelCount(labels, width, y, left, right, OmrMeasurePostProcessor.STAFF)
                            >= (right - left + 1) * .7f) staffCut = true;
                if (!staffCut) continue;
                int area = upper.area() + lower.area();
                Component merged =
                        new Component(
                                area,
                                Math.min(upper.minX(), lower.minX()),
                                Math.max(upper.maxX(), lower.maxX()),
                                upper.minY(),
                                lower.maxY(),
                                (upper.centerX() * upper.area() + lower.centerX() * lower.area()) / area,
                                (upper.centerY() * upper.area() + lower.centerY() * lower.area()) / area);
                a = new AccidentalCandidate(merged, a.label());
                joined.set(i, a);
                joined.remove(j--);
            }
        }
        return joined;
    }

    private static int countFlatSpines(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            float boundary,
            float right,
            Staff staff,
            boolean doubleBar) {
        return SignatureCancellationInk.countHeaderFlatSpines(
                labels, gray, width, height, boundary, right, staff, doubleBar, false);
    }

    /** Returns the start of an exact repeated flat signature after a complete raw treble clef. */
    static int inheritedFlatHeaderStart(
            byte[] gray, byte[] labels, int width, int height, int staffStart,
            int signatureEnd, float bottom, float gap, int expectedFlats) {
        var clef = inheritedHeaderTreble(
                gray, labels, width, height, staffStart, signatureEnd, bottom, gap);
        if (clef == null || clef.maxX() + 1 >= signatureEnd) return -1;
        int start = clef.maxX() + 1;
        var staff = new Staff(bottom - gap * 4, bottom, gap);
        return SignatureCancellationInk.countHeaderFlatSpines(
                        labels, gray, width, height, start, signatureEnd, staff, false, true)
                        == expectedFlats
                ? start
                : -1;
    }

    static int inheritedSharpHeaderStart(
            byte[] gray, byte[] labels, int width, int height, int staffStart,
            int signatureEnd, float bottom, float gap, int expectedSharps) {
        if (expectedSharps < 2 || expectedSharps > 7) return -1;
        var clef = inheritedHeaderTreble(
                gray, labels, width, height, staffStart, signatureEnd, bottom, gap);
        if (clef == null || clef.maxX() + 1 >= signatureEnd) return -1;
        int start = clef.maxX() + 1;
        var staff = new Staff(bottom - gap * 4, bottom, gap);
        int top = Math.round(bottom - gap * 6.5f), end = Math.round(bottom + gap * 2.5f);
        int columns = signatureEnd - start + 1, rows = end - top + 1;
        byte[] mask = new byte[columns * rows];
        byte key = OmrMeasurePostProcessor.CLEF_OR_KEY;
        for (int y = 0; y < rows; y++)
            for (int x = 0; x < columns; x++) {
                int pixel = (top + y) * width + start + x;
                if (labels[pixel] == key && (gray[pixel] & 255) <= 210)
                    mask[y * columns + x] = key;
            }
        var sharps = new ArrayList<SignatureGlyph>();
        for (var body : findComponents(mask, columns, rows, key)) {
            if (body.area() < gap * gap * .10f) continue;
            var symbol = new Component(body.area(), body.minX() + start, body.maxX() + start,
                    body.minY() + top, body.maxY() + top, body.centerX() + start, body.centerY() + top);
            var candidate = new AccidentalCandidate(symbol, key);
            float center = AccidentalPitchCenters.isSharpGlyph(labels, width, height, candidate, gap)
                    ? top + sharpPitchCenter(mask, columns, rows, new AccidentalCandidate(body, key), gap)
                    : Float.NaN;
            if (!Float.isFinite(center)) {
                // A staff crossing can truncate a key sharp's semantic spines.
                // Keep the owned column and measure the intact sharp in the original ink.
                center = DoubleSharpEvidence.rawSharpPitchInBounds(gray, width, height, symbol, gap,
                        symbol.minX(), symbol.maxX(),
                        Math.max(top, symbol.minY() - Math.round(gap * .8f)),
                        Math.min(end, symbol.maxY() + Math.round(gap * .4f)), true, true);
            }
            if (!Float.isFinite(center)) return -1;
            sharps.add(new SignatureGlyph(symbol.centerX(), ScoreNoteEvent.ACCIDENTAL_SHARP,
                    center, symbol));
        }
        sharps.sort(Comparator.comparingDouble(SignatureGlyph::x));
        if (sharps.size() != expectedSharps
                || sharps.stream().anyMatch(glyph -> glyph.accidental() != ScoreNoteEvent.ACCIDENTAL_SHARP)
                || !firstPrintedHeaderSharp(sharps.get(0), clef, staff)
                || !orderedPrintedSharpPitches(sharps, staff)) return -1;
        return start;
    }

    private static Component inheritedHeaderTreble(
            byte[] gray, byte[] labels, int width, int height, int staffStart,
            int signatureEnd, float bottom, float gap) {
        int right = Math.min(signatureEnd, Math.round(staffStart + gap * 4.25f));
        int top = Math.round(bottom - gap * 6.5f), end = Math.round(bottom + gap * 2.5f);
        if (staffStart < 0
                || right >= width
                || right <= staffStart
                || signatureEnd >= width
                || top < 0
                || end >= height
                || end <= top) return null;
        int cropWidth = right - staffStart + 1, cropHeight = end - top + 1;
        byte[] crop = new byte[cropWidth * cropHeight];
        byte target = OmrMeasurePostProcessor.CLEF_OR_KEY;
        for (int y = 0; y < cropHeight; y++) {
            for (int x = 0; x < cropWidth; x++) {
                int pixel = (top + y) * width + staffStart + x;
                if (labels[pixel] == target && (gray[pixel] & 255) <= 200)
                    crop[y * cropWidth + x] = target;
            }
        }
        var staff = new Staff(bottom - gap * 4, bottom, gap);
        Component owner = null;
        for (var body : findComponents(crop, cropWidth, cropHeight, target)) {
            if (body.minX() > gap * 1.75f || body.maxX() == cropWidth - 1) continue;
            var clef =
                    new Component(
                            body.area(),
                            body.minX() + staffStart,
                            body.maxX() + staffStart,
                            body.minY() + top,
                            body.maxY() + top,
                            body.centerX() + staffStart,
                            body.centerY() + top);
            if (!completeHeaderTreble(clef, staff)) continue;
            if (owner != null) return null;
            owner = clef;
        }
        return owner;
    }
}
