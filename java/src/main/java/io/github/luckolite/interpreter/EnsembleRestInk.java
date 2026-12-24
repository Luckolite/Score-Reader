// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Read repeated semibreve rests and aligned common time across an ensemble. */
final class EnsembleRestInk {
    private EnsembleRestInk() {}
    static ScorePageInterpretation apply(ScorePageInterpretation score, byte[] labels,
            byte[] gray, int w, int h, List<PlayingTechniqueDetector.Staff> staffs) {
        if (gray == null || labels == null || gray.length != (long) w * h || labels.length != gray.length
                || staffs.size() < 4 || score.measures().isEmpty()) return score;
        var bar = score.measures().get(0);
        var lines = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (var s : staffs)
            if (s.count() >= 4 && s.top() >= h * bar.top() && s.bottom() <= h * bar.bottom()
                    && s.gap() >= 10 && s.gap() <= 32) lines.add(s);
        if (lines.size() < 4) return score;
        score = ParallelRestFigures.recover(score, labels, w, h, lines);
        int[] marks = new int[lines.size()];
        var image = new Raster(gray, w, h);
        int support = 0;
        int left = Math.round(bar.left() * w);
        for (int i = 0; i < lines.size(); i++) {
            var s = lines.get(i);
            marks[i] = image.header(left, Math.round((s.top()+s.bottom())*.5f), s.gap());
            if (marks[i] >= 0 && Math.abs(marks[i]-left) <= s.gap()) support++;
        }
        var rejects = new BitSet();
        boolean pickup = support == lines.size() && commonPickup(score, marks, lines, w, h, rejects);
        var removedRests = new BitSet();
        var context = score.clockContextSource();
        int[] opening = new int[3];
        for (int m = 0; m < score.measures().size(); m++) {
            var region = score.measures().get(m);
            if (region.left() < bar.left() || region.top() > bar.bottom() || region.bottom() < bar.top()) break;
            int[] blocks = new int[lines.size()];
            int repeated = 0;
            for (int i = 0; i < lines.size(); i++) {
                var s = lines.get(i);
                blocks[i] = image.whole(Math.round((region.left()+region.right())*.5f*w),
                        Math.round((s.top()+s.bottom())*.5f), s.gap());
                if (blocks[i] >= 0) repeated++;
            }
            if (m < opening.length) opening[m] = blocks[0];
            if (repeated < 3) continue;
            for (int i = 0; i < lines.size(); i++) {
                var s = lines.get(i);
                float gap = s.gap(), middle = (s.top()+s.bottom())*.5f;
                int mark = marks[i], block = blocks[i];
                int peers = 0;
                for (int ref : blocks)
                    if (ref >= 0 && Math.abs(block-ref) <= 1.3f*gap) peers++;
                boolean header = m == 0 && support >= 4 && support * 2 >= lines.size()
                        && mark >= 0 && Math.abs(mark-left) <= gap;
                float origin = region.left()*w, span = (region.right()-region.left())*w;
                if (header) for (int j = 0; j < score.rests().size(); j++) {
                    var rest = score.rests().get(j);
                    if (rest.measureIndex() == 0 && rest.staffIndex() == s.index()
                            && rest.staffCount() == s.count() && rest.durationBeats() == .5
                            && Math.abs(origin + span*rest.positionInMeasure()-mark) <= 1.3f*gap
                            && Math.abs(rest.pageY()*h-middle) < 1.35f*gap
                            && !context.ownsRest(j, 0)) removedRests.set(j);
                }
                if (!header && (block < 0 || peers < 3)) continue;
                for (int j = 0; j < score.notes().size(); j++) {
                    var n = score.notes().get(j);
                    if (n.measureIndex() != m || n.staffIndex() != s.index() || n.staffCount() != s.count()
                            || n.beamCount() != 0 || n.tiedFromPrevious()) continue;
                    int x = Math.round(origin + span*n.positionInMeasure()), y = Math.round(n.pageY()*h);
                    boolean inSign = header && Math.abs(x-mark) < 1.3f*gap && n.staffStep() >= 2 && n.staffStep() <= 6;
                    boolean inRest = block >= 0 && peers >= 3 && n.stemDirection() == 0
                            && n.unbeamedDurationBeats() == 1 && Math.abs(x-block) < 4.5f*gap;
                    if (!inSign && !inRest) continue;
                    int area = 0, r = Math.round(gap*.65f);
                    for (int ty = Math.max(0,y-r); ty <= Math.min(h-1,y+r); ty++)
                        for (int tx = Math.max(0,x-r); tx <= Math.min(w-1,x+r); tx++)
                            if (labels[ty*w+tx] == OmrMeasurePostProcessor.NOTEHEAD) area++;
                    // For texture away from the block require very little semantic head support.
                    float threshold = inSign ? .95f : Math.abs(x-block) < 1.3f*gap ? .55f : .26f;
                    if (area < threshold*gap*gap && !context.ownsNote(j)) rejects.set(j);
                }
            }
        }
        if (opening[0] > 0 && opening[1] > 0 && opening[2] > 0)
            silentOpening(score, labels, image, lines.get(0), opening, rejects);
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.staffCount() != lines.size() || n.staffIndex() < 0 || n.staffIndex() >= lines.size()
                    || n.measureIndex() < 0 || n.measureIndex() >= score.measures().size()
                    || n.stemDirection() != 0 || n.staffStep() > -2 || n.beamCount() == 0
                    || n.tiedFromPrevious() || n.boundaryTies() != 0 || context.ownsNote(i)) continue;
            var staff = lines.get(n.staffIndex());
            var region = score.measures().get(n.measureIndex());
            int x = Math.round((region.left() + n.positionInMeasure() * (region.right() - region.left())) * w);
            int y = Math.round(n.pageY() * h);
            if (image.wordEnding(x, y, staff.gap())) rejects.set(i);
        }
        if (rejects.isEmpty() && removedRests.isEmpty()) return score;
        if (!removedRests.isEmpty()) {
            var rests = new ArrayList<ScoreRestEvent>();
            for (int i = 0; i < score.rests().size(); i++)
                if (!removedRests.get(i)) rests.add(score.rests().get(i));
            score = score.withRests(rests);
        }
        if (!rejects.isEmpty()) {
            var notes = new ArrayList<ScoreNoteEvent>();
            var owners = new ArrayList<Integer>();
            for (int i = 0; i < score.notes().size(); i++) if (!rejects.get(i)) {
                notes.add(score.notes().get(i));
                owners.add(i);
            }
            score = score.withNotes(notes, owners);
        }
        if (pickup) score = score.withOpeningPickup(true);
        return score.withClockContextSource(context.withoutUnownedNotes(rejects).withoutRestAliases(removedRests));
    }

    // Repeated centered whole rests on the upper part isolate the heading above
    // them. Any possible sounding note, including a grace or cue, vetoes removal.
    // Repeated common time may be read as a chord before a one-note
    // pickup. Require every part to agree on a separate eighth slot.
    private static boolean commonPickup(ScorePageInterpretation score, int[] marks,
            List<PlayingTechniqueDetector.Staff> lines, int width, int height, BitSet rejects) {
        if (score.firstMeasureNumber() > 1 || score.measures().size() < 2) return false;
        var bar = score.measures().get(0);
        float span = (bar.right() - bar.left()) * width, left = bar.left() * width;
        float gap = lines.get(0).gap();
        if (span < 4 * gap || span > 10 * gap || bar.cadenceQuarterBeats() != 0) return false;
        for (var meter : score.meterChanges())
            if (meter.measureIndex() == 0 && (meter.numerator() != 4 || meter.denominator() != 4)) return false;
        int count = marks.length;
        var aliases = new BitSet();
        var slots = new BitSet();
        var rows = new BitSet();
        int attacks = 0;
        float low = Float.POSITIVE_INFINITY, high = 0;
        for (int i = 0; i < count; i++)
            if (lines.get(i).index() != i || lines.get(i).count() != count
                    || Math.abs(marks[i] - left) > .6f * gap) return false;
        for (int i = 0; i < score.notes().size(); i++) {
            var n = score.notes().get(i);
            if (n.measureIndex() != 0) continue;
            int s = n.staffIndex();
            if (n.staffCount() != count || s < 0 || s >= count || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.augmentationDots() != 0 || n.tupletDivisor() != 1
                    || ScoreNoteTiming.grace(n) || n.crossStaffBeam()) return false;
            float x = left + n.positionInMeasure() * span;
            if (n.stemDirection() == 0 && n.beamCount() == 0 && n.unbeamedDurationBeats() == 1
                    && Math.abs(x - marks[s]) < .65f * gap && n.staffStep() >= 3 && n.staffStep() <= 5
                    && Math.abs(n.pageY() * height - (lines.get(s).top() + lines.get(s).bottom()) * .5f) < gap
                    && !score.clockContextSource().ownsNote(i)) {
                aliases.set(i);
                rows.set(s);
                continue;
            }
            if (n.beamCount() != 1 || n.stemDirection() == 0 || n.leadingRestBeats() != 0
                    || n.followingRestBeats() != 0 || slots.get(s)) return false;
            attacks++;
            slots.set(s);
            low = Math.min(low, x);
            high = Math.max(high, x);
        }
        if (rows.cardinality() < 2 || attacks == 0 || attacks == count) return false;
        for (var r : score.rests()) {
            if (r.measureIndex() != 0) continue;
            int s = r.staffIndex();
            if (r.staffCount() != count || s < 0 || s >= count || slots.get(s) || r.durationBeats() != .5)
                return false;
            slots.set(s);
            float x = left + r.positionInMeasure() * span;
            low = Math.min(low, x);
            high = Math.max(high, x);
        }
        if (slots.cardinality() != count || low - left < 2 * gap || high - low > gap) return false;
        rejects.or(aliases);
        return true;
    }


    private static void silentOpening(ScorePageInterpretation page, byte[] labels, Raster image,
            PlayingTechniqueDetector.Staff upper, int[] marks, BitSet rejects) {
        if (upper.index() != 0) return;
        float gap = upper.gap();
        for (int m = 0; m < marks.length; m++) {
            var bar = page.measures().get(m);
            if (Math.abs((bar.left()+bar.right())*.5f*image.w-marks[m]) > gap) return;
        }
        var found = new BitSet();
        var heading = new BitSet();
        for (int i = 0; i < page.notes().size(); i++) {
            var n = page.notes().get(i);
            int m = n.measureIndex();
            if (m >= marks.length || n.staffIndex() != 0) continue;
            if (n.staffCount() != upper.count() || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                    || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.tiedFromPrevious()
                    || n.boundaryTies() != 0 || n.crossStaffBeam() || n.tupletDivisor() != 1
                    || n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    || page.clockContextSource().ownsNote(i)) return;
            var bar = page.measures().get(m);
            int x = Math.round((bar.left()+n.positionInMeasure()*(bar.right()-bar.left()))*image.w);
            int y = Math.round(n.pageY()*image.h);
            boolean rest = Math.abs(x-marks[m]) < .65f*gap && n.staffStep() >= 5 && n.staffStep() <= 6
                    && n.stemDirection() == 0 && n.beamCount() == 0;
            if (!rest) {
                if (n.staffStep() < 12 || n.pageY()*image.h > upper.top()-1.5f*gap) return;
                int symbols = 0, stems = 0, r = Math.round(gap);
                if (x < r || y < r || x+r >= image.w || y+r >= image.h) return;
                for (int row = y-r; row <= y+r; row++) for (int col = x-r; col <= x+r; col++) {
                    int label = labels[row*image.w+col];
                    if (label == OmrMeasurePostProcessor.SYMBOL) symbols++;
                    if (label == OmrMeasurePostProcessor.STEM_OR_REST) stems++;
                }
                if (symbols < .5f*gap*gap || stems > .25f*gap*gap) return;
                heading.set(m);
            }
            found.set(i);
        }
        if (heading.cardinality() >= 2) rejects.or(found);
    }

    record Raster(byte[] g, int w, int h) {
        boolean ink(int x, int y) {
            return x >= 0 && x < w && y >= 0 && y < h && (g[y * w + x] & 255) < 165;
        }

        int header(int reference, int middle, float gap) {
            int r = Math.round(gap);
            if (reference < 2*r || reference+4*r >= w || middle < 3*r || middle+3*r >= h) return -1;
            for (int shift = -r; shift <= r; shift++) {
                int y = middle + shift;
                for (int x = reference - r/2; x <= reference + 2*r; x++) {
                    int u = y - r/2, l = y + r/2;
                    if (!ink(x-r/2,u) || !ink(x-r/2,l) || !ink(x+r/2,u)
                            || ink(x,l) || ink(x,u) || ink(x+r/2,l)) continue;
                    int hits = 0;
                    for (int i=-r/6; i<=r/6; i++)
                        if (ink(x-r/2,u+i) && ink(x-r/2,l+i)
                                && ink(x+r/2,u+i) && !ink(x,l+i) && !ink(x+r/2,l+i)) hits++;
                    if (hits >= .20f*r) return x;
                }
            }
            return -1;
        }

        // The curve of a final lowercase letter and its period can resemble
        // a dotted note. Look for the word's shared baseline and blank edges.
        boolean wordEnding(int x, int y, float gap) {
            int left = x - Math.round(5.4f * gap), right = x + Math.round(2 * gap);
            int top = y - Math.round(1.45f * gap), bottom = y + Math.round(.75f * gap);
            if (left < 0 || right >= w || top < 0 || bottom >= h) return false;
            int[] counts = new int[3];
            new PrintedInkComponents().scan(g, w, left, top, right, bottom, 165, (l, t, r, b, area) -> {
                if (b >= bottom || t <= top || b < y || b > y + .46f * gap) return true;
                int width = r - l, height = b - t;
                if (width >= .65f * gap && width <= 1.5f * gap && height >= .85f * gap
                        && height <= 1.5f * gap && area > .32f * gap * gap) {
                    if (x >= l && x < r && y >= t && y < b) counts[0]++;
                    else if (r < x) counts[1]++;
                } else if (l > x + .65f * gap && width > .2f * gap && width < .6f * gap
                        && height > .2f * gap && height < .6f * gap) counts[2]++;
                return true;
            });
            return counts[0] == 1 && counts[1] >= 3 && counts[2] == 1;
        }

        int whole(int x0, int middle, float gap) {
            int r = Math.round(gap);
            if (x0 < 4*r || x0+4*r >= w || middle < 3*r || middle+3*r >= h) return -1;
            for (int y = middle - r - 3*r/4; y <= middle - r/4; y++) {
                for (int x = x0 - 2*r; x <= x0 + 2*r; x++) {
                    if (!ink(x,y+r/3) || !ink(x-r/2,y+r/3) || !ink(x+r/2,y+r/3)
                            || ink(x, y-r/2) || ink(x-r,y+r/3) || ink(x+r,y+r/3)) continue;
                    int solid = 0, empty = 0, line = 0;
                    for (int i = -r/2; i <= r/2; i++) {
                        if (ink(x+i,y+r/4) && ink(x+i,y+r/2)) solid++;
                        if (!ink(x+i,y-r/2) && !ink(x+i,y+3*r/4)) empty++;
                        if (ink(x+i-r,y) && ink(x+i+r,y)) line++;
                    }
                    if (solid >= .85f*r && empty >= .67f*r && line >= .65f*r) return x;
                }
            }
            return -1;
        }
    }
}
