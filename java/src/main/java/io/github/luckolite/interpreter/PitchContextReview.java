// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Rank disagreements between independent optical readings. No score is changed here. */
final class PitchContextReview {
    private PitchContextReview() {}

    /** Positive favours the second reading. Zero retains the dispute for optical review. */
    record Flag(int measureIndex, int staffIndex, int sourceNoteIndex, int retryNoteIndex,
            int step, int retryStep, int preference) {}

    private record Lane(int bar, int staff) {}
    private record Head(int index, ScoreNoteEvent note) {}

    private static Map<Lane, List<Head>> lanes(ScorePageInterpretation page) {
        var result = new HashMap<Lane, List<Head>>();
        for (int i = 0; i < page.notes().size(); i++) {
            var n = page.notes().get(i);
            if (n.measureIndex() < 0 || n.measureIndex() >= page.measures().size()
                    || n.staffIndex() < 0 || n.staffIndex() >= n.staffCount()) continue;
            result.computeIfAbsent(new Lane(n.measureIndex(), n.staffIndex()), k -> new ArrayList<>())
                    .add(new Head(i, n));
        }
        for (var line : result.values())
            line.sort(Comparator.comparingDouble(h -> h.note.positionInMeasure()));
        return result;
    }

    private static boolean plain(ScoreNoteEvent n) {
        return n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                && !n.crossStaffBeam() && !n.tiedFromPrevious() && n.boundaryTies() == 0
                && n.harmonicSemitones() == 0 && n.openStringTouch() == null
                && n.writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                && !ScoreNoteTiming.grace(n) && Double.isFinite(ScoreNoteTiming.writtenDurationBeats(n));
    }

    // Ambiguous chords, shared heads and near unisons cannot identify a sole owner.
    private static int match(ScoreNoteEvent target, List<Head> line) {
        int result = -1;
        for (int i = 0; i < line.size(); i++) {
            var n = line.get(i).note;
            if (Math.abs(n.positionInMeasure() - target.positionInMeasure()) > .025f) continue;
            if (result >= 0) return -1;
            result = i;
        }
        return result;
    }

    private static boolean sameAttack(ScoreNoteEvent a, ScoreNoteEvent b) {
        return plain(a) && plain(b) && a.staffCount() == b.staffCount()
                && Math.abs(a.positionInMeasure() - b.positionInMeasure()) <= .025f
                && Math.abs(a.pageY() - b.pageY()) <= .003f
                && a.clefBottomDiatonic() == b.clefBottomDiatonic() && a.octaveShift() == b.octaveShift()
                && a.articulations() == b.articulations() && a.stemDirection() == b.stemDirection()
                && a.beamCount() == b.beamCount() && a.augmentationDots() == b.augmentationDots()
                && a.unbeamedDurationBeats() == b.unbeamedDurationBeats()
                && a.tupletDivisor() == b.tupletDivisor() && a.tupletNormalNotes() == b.tupletNormalNotes()
                && a.leadingRestBeats() == b.leadingRestBeats() && a.followingRestBeats() == b.followingRestBeats();
    }

    private static boolean freeOfCarry(List<Head> line, int i, int first, int second) {
        for (int j = 0; j < i; j++) {
            var prior = line.get(j).note;
            if (prior.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                    && (prior.staffStep() == first || prior.staffStep() == second)) return false;
        }
        return i + 1 >= line.size() || !line.get(i + 1).note.tiedFromPrevious();
    }

    // A changed staff, chord or competing voice can make melodic intervals meaningless.
    private static boolean stable(List<Head> a, List<Head> b, int dispute) {
        if (a == null || b == null || a.size() != b.size() || a.size() < 3 || a.size() > 128) return false;
        int stem = 0;
        for (int j = 0; j < a.size(); j++) {
            var x = a.get(j).note;
            var y = b.get(j).note;
            if (!sameAttack(x, y) || j != dispute && x.staffStep() != y.staffStep()
                    || x.clefBottomDiatonic() != a.get(0).note.clefBottomDiatonic()
                    || x.staffCount() != a.get(0).note.staffCount()
                    || x.octaveShift() != a.get(0).note.octaveShift()
                    || x.followingRestBeats() > 0 || x.leadingRestBeats() > 0
                    || j > 0 && (x.positionInMeasure() - a.get(j - 1).note.positionInMeasure() < .025f
                            || y.positionInMeasure() - b.get(j - 1).note.positionInMeasure() < .025f)) return false;
            if (x.stemDirection() != 0) {
                if (stem != 0 && x.stemDirection() != stem) return false;
                stem = x.stemDirection();
            }
        }
        return true;
    }

    // Only a stepwise bridge can corroborate a figure. Leaps and chromatic motion incur no penalty.
    private static boolean bridge(int before, int current, int after) {
        return Math.abs(current - before) == 1 && current - before == after - current;
    }

    private static int motif(List<Head> line, List<Head> peer, int i, ScoreNoteEvent retry, int fifths) {
        if (line.size() < 4 || peer.size() != line.size()) return 0;
        int anchor = i == 0 ? 1 : 0;
        var a = line.get(anchor).note;
        var p = peer.get(anchor).note;
        int shift = a.staffStep() - p.staffStep();
        boolean tonal = fifths != Integer.MIN_VALUE && a.clefBottomDiatonic() != ScoreNoteEvent.CLEF_UNKNOWN;
        int semitones = tonal ? pitch(a, fifths) - pitch(p, fifths) : 0;
        for (int j = 0; j < line.size(); j++) {
            var n = line.get(j).note;
            var ref = peer.get(j).note;
            if (n.staffCount() != ref.staffCount() || n.clefBottomDiatonic() != ref.clefBottomDiatonic()
                    || n.octaveShift() != ref.octaveShift()
                    || Math.abs(n.positionInMeasure() - ref.positionInMeasure()) > .03f
                    || Math.abs(ScoreNoteTiming.writtenDurationBeats(n)
                            - ScoreNoteTiming.writtenDurationBeats(ref)) > .001) return 0;
            if (j == i) continue;
            if (n.staffStep() - ref.staffStep() != shift
                    || tonal && pitch(n, fifths) - pitch(ref, fifths) != semitones) return 0;
        }
        var ref = peer.get(i).note;
        for (var option : new ScoreNoteEvent[] {line.get(i).note, retry})
            if (option.staffStep() - ref.staffStep() == shift
                    && (!tonal || pitch(option, fifths) - pitch(ref, fifths) == semitones))
                return option == retry ? 1 : -1;
        return 0;
    }

    private static int pitch(ScoreNoteEvent n, int fifths) {
        return ScoreTiePitchGuard.writtenMidi(n.diatonicPitchIdentity(), n.writtenAccidental(), fifths);
    }

    private record PrintedHead(int measure, int staff, int step) {}

    // Rejected reads can still disagree on which heads were printed. Never
    // substitute notes, infer an accidental or feed this into retry selection.
    static List<Integer> disputedHeads(ScorePageInterpretation primary, ScorePageInterpretation retry) {
        return disputedNotes(primary, retry, Integer.MIN_VALUE);
    }

    static List<Integer> disputedNotes(ScorePageInterpretation primary, ScorePageInterpretation retry, int openingKey) {
        if (primary == retry || primary == null || retry == null || primary.notes().isEmpty() || retry.notes().isEmpty()
                || primary.notes().size() > 1024 || retry.notes().size() > 1024
                || primary.measures().size() > 96 || primary.measures().size() != retry.measures().size()
                || primary.firstMeasureNumber() != retry.firstMeasureNumber()
                || primary.openingPickup() != retry.openingPickup()
                || !primary.meterChanges().equals(retry.meterChanges())) return List.of();
        int fifths = pageKey(primary, openingKey);
        boolean known = fifths >= -7 && fifths <= 7 && fifths == pageKey(retry, openingKey);
        if (!known && !primary.keyChanges().equals(retry.keyChanges())) return List.of();
        int count = primary.measures().size();
        for (int i = 0; i < count; i++) {
            var a = primary.measures().get(i);
            var b = retry.measures().get(i);
            if (a.cadenceQuarterBeats() != b.cadenceQuarterBeats()
                    || Math.abs(a.left() - b.left()) > .02f || Math.abs(a.right() - b.right()) > .02f
                    || Math.abs(a.top() - b.top()) > .03f || Math.abs(a.bottom() - b.bottom()) > .03f)
                return List.of();
        }
        var delta = new HashMap<PrintedHead, Integer>();
        for (var page : List.of(primary, retry)) {
            for (var n : page.notes()) {
                if (n.measureIndex() < 0 || n.measureIndex() >= count || n.staffIndex() < 0
                        || n.staffIndex() >= n.staffCount() || n.crossStaffBeam()
                        || n.kind() != ScoreNoteEvent.Kind.PITCHED || n.visualSize() != ScoreNoteEvent.VisualSize.FULL
                        || ScoreNoteTiming.grace(n)) return List.of();
                if (page == retry && impossibleOpening(primary, retry, n)) continue;
                var key = new PrintedHead(n.measureIndex(), n.staffIndex(), n.staffStep());
                delta.merge(key, page == primary ? 1 : -1, Integer::sum);
            }
        }
        var measures = new java.util.TreeSet<Integer>();
        delta.forEach((key, balance) -> {
            if (balance != 0) measures.add(key.measure());
        });
        if (known) disputedMarks(primary, retry, fifths, measures);
        return List.copyOf(measures);
    }

    // A short meter can supply a false opening oval. A new untied whole
    // before the first attack cannot fit that bar, even as a separate voice.
    private static boolean impossibleOpening(ScorePageInterpretation first, ScorePageInterpretation retry,
            ScoreNoteEvent n) {
        if (n.measureIndex() != 0 || n.unbeamedDurationBeats() != 4 || n.beamCount() != 0
                || n.stemDirection() != 0 || n.tiedFromPrevious() || n.boundaryTies() != 0
                || retry.openingPickup() || retry.notes().size() != first.notes().size() + 1
                || retry.meterChanges().isEmpty() || retry.meterChanges().get(0).measureIndex() != 0
                || retry.meterChanges().get(0).quarterBeats() >= 4) return false;
        double x = n.positionInMeasure();
        return first.notes().stream().anyMatch(t -> t.measureIndex() == 0 && t.staffIndex() == n.staffIndex())
                && first.notes().stream().noneMatch(t -> t.measureIndex() == 0 && t.positionInMeasure() < x + .10)
                && retry.notes().stream().noneMatch(t -> t.measureIndex() == 0 && t != n
                        && t.positionInMeasure() < x + .10);
    }

    private record DotPair(ScoreNoteEvent first, ScoreNoteEvent second) {}

    // A restored clock can already have neutralized a weak dot. Only report
    // paired printed marks that still disagree musically after resolution.
    private static void disputedMarks(ScorePageInterpretation primary, ScorePageInterpretation retry,
            int key, java.util.Set<Integer> measures) {
        if (primary.meterChanges().size() != 1 || primary.meterChanges().get(0).measureIndex() != 0
                || primary.openingPickup() || primary.notes().size() > 384 || retry.notes().size() > 384) return;
        var first = lanes(primary);
        var second = lanes(retry);
        var dots = new ArrayList<DotPair>();
        for (var entry : first.entrySet()) {
            int m = entry.getKey().bar();
            if (measures.contains(m) || primary.measures().get(m).cadenceQuarterBeats() != 0) continue;
            var a = entry.getValue();
            var b = second.get(entry.getKey());
            if (!aligned(a, b)) continue;
            for (int i = 0; i < a.size(); i++) {
                var n = a.get(i).note();
                var t = b.get(i).note();
                if (n.writtenAccidental() != t.writtenAccidental()
                        && explicitOrClear(a, i, n) && explicitOrClear(b, i, t)
                        && pitch(n, key) != pitch(t, key)) {
                    measures.add(m);
                    break;
                }
                if (n.augmentationDots() != t.augmentationDots() && n.beamCount() == t.beamCount()
                        && n.beamCount() >= 2 && n.beamCount() <= 3 && dots.size() < 32)
                    dots.add(new DotPair(n, t));
            }
        }
        if (dots.isEmpty()) return;
        float span = primary.meterChanges().get(0).quarterBeats();
        double[] durations = new double[dots.size()];
        try (var session = ScoreNoteTiming.beginTimingSession(primary)) {
            for (int i = 0; i < dots.size(); i++)
                durations[i] = ScoreNoteTiming.resolvedWrittenDurationBeats(dots.get(i).first(), primary.notes(), span);
        }
        try (var session = ScoreNoteTiming.beginTimingSession(retry)) {
            for (int i = 0; i < dots.size(); i++) {
                var t = dots.get(i).second();
                double value = ScoreNoteTiming.resolvedWrittenDurationBeats(t, retry.notes(), span);
                if (value > 0 && durations[i] > 0 && Double.isFinite(value) && Double.isFinite(durations[i])
                        && Math.abs(value - durations[i]) > .001)
                    measures.add(t.measureIndex());
            }
        }
    }

    private static boolean explicitOrClear(List<Head> line, int i, ScoreNoteEvent n) {
        return n.writtenAccidental() != ScoreNoteEvent.ACCIDENTAL_FROM_KEY
                || freeOfCarry(line, i, n.staffStep(), n.staffStep());
    }

    private static boolean aligned(List<Head> a, List<Head> b) {
        if (b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            var n = a.get(i).note();
            var t = b.get(i).note();
            if (n.staffStep() != t.staffStep() || n.staffCount() != t.staffCount()
                    || n.clefBottomDiatonic() != t.clefBottomDiatonic() || n.octaveShift() != t.octaveShift()
                    || n.tiedFromPrevious() || t.tiedFromPrevious() || n.boundaryTies() != 0 || t.boundaryTies() != 0
                    || n.tupletDivisor() != 1 || t.tupletDivisor() != 1
                    || Math.abs(n.positionInMeasure() - t.positionInMeasure()) > .018f
                    || Math.abs(n.pageY() - t.pageY()) > .009f) return false;
        }
        return true;
    }

    private static int pageKey(ScorePageInterpretation page, int openingKey) {
        var changes = page.keyChanges();
        if (changes.isEmpty()) return openingKey;
        return changes.size() == 1 && changes.get(0).measureIndex() == 0
                ? changes.get(0).fifths() : Integer.MIN_VALUE;
    }

    static List<Flag> rank(ScorePageInterpretation primary, ScorePageInterpretation retry) {
        if (primary == null || retry == null || primary.measures().size() != retry.measures().size()
                || primary.firstMeasureNumber() != retry.firstMeasureNumber()
                || primary.openingPickup() != retry.openingPickup()
                || !primary.keyChanges().equals(retry.keyChanges())
                || !primary.meterChanges().equals(retry.meterChanges())) return List.of();
        var first = lanes(primary);
        var second = lanes(retry);
        var blocked = new java.util.HashSet<Lane>();
        for (var page : new ScorePageInterpretation[] {primary, retry})
            for (var rest : page.rests()) blocked.add(new Lane(rest.measureIndex(), rest.staffIndex()));
        int bars = primary.measures().size();
        boolean[] boundary = new boolean[bars];
        int[] key = new int[bars];
        java.util.Arrays.fill(key, Integer.MIN_VALUE);
        for (var change : primary.keyChanges()) {
            if (change.measureIndex() >= bars || boundary[change.measureIndex()]) return List.of();
            key[change.measureIndex()] = change.fifths();
            boundary[change.measureIndex()] = true;
        }
        for (int i = 1; i < bars; i++) if (!boundary[i]) key[i] = key[i - 1];
        for (var meter : primary.meterChanges())
            if (meter.measureIndex() < bars) boundary[meter.measureIndex()] = true;
        var result = new ArrayList<Flag>();
        for (var entry : first.entrySet()) {
            var lane = entry.getKey();
            int m = lane.bar;
            var line = entry.getValue();
            var other = second.get(lane);
            if (other == null || line.size() > 128 || other.size() > 128) continue;
            var region = primary.measures().get(m);
            var peerRegion = retry.measures().get(m);
            if (Math.abs(region.left() - peerRegion.left()) > .045f
                    || Math.abs(region.right() - peerRegion.right()) > .045f
                    || Math.abs(region.top() - peerRegion.top()) > .045f
                    || Math.abs(region.bottom() - peerRegion.bottom()) > .045f) continue;
            for (int i = 0; i < line.size(); i++) {
                var source = line.get(i);
                var n = source.note;
                int j = match(n, other);
                if (j < 0) continue;
                var replacement = other.get(j);
                var candidate = replacement.note;
                if (Math.abs(n.staffStep() - candidate.staffStep()) != 1 || !sameAttack(n, candidate)
                        || match(candidate, line) != i
                        || !freeOfCarry(line, i, n.staffStep(), candidate.staffStep())
                        || !freeOfCarry(other, j, n.staffStep(), candidate.staffStep())) continue;
                int preference = 0;
                if (i == j && !blocked.contains(lane) && stable(line, other, i)
                        && !(m == 0 && primary.openingPickup()) && region.cadenceQuarterBeats() == 0) {
                    for (int d : new int[] {-1, 1}) {
                        int bar = m + d;
                        if (bar < 0 || bar >= bars || boundary[Math.max(bar, m)]
                                || bar == 0 && primary.openingPickup()
                                || primary.measures().get(bar).cadenceQuarterBeats() != 0) continue;
                        var peer = new Lane(bar, lane.staff);
                        if (!blocked.contains(peer) && stable(first.get(peer), second.get(peer), -1))
                            preference += motif(line, first.get(peer), i, candidate, key[m]);
                    }
                    if (preference != 0 && i > 0 && i + 1 < line.size()) {
                        int before = line.get(i - 1).note.staffStep();
                        int after = line.get(i + 1).note.staffStep();
                        if (bridge(before, n.staffStep(), after)) preference = preference < 0 ? preference - 1 : 0;
                        if (bridge(before, candidate.staffStep(), after)) preference = preference > 0 ? preference + 1 : 0;
                    }
                }
                result.add(new Flag(m, lane.staff, source.index, replacement.index, n.staffStep(),
                        candidate.staffStep(), preference));
            }
        }
        result.sort(Comparator.comparingInt((Flag f) -> -Math.abs(f.preference))
                .thenComparingInt(Flag::sourceNoteIndex));
        return List.copyOf(result);
    }
    /** A lone half note may hide a second printed hollow head. Evidence only. */
    static final class Hollow {
        private record Entry(ScorePageInterpretation owner, List<Integer> bars) {}
        private final List<Entry> pages = new ArrayList<>(2);
        private Entry dispute;

        void observe(ScorePageInterpretation page, byte[] raw, int width, int height) {
            if (pages.size() >= 6) return;
            var bars = inspect(page, raw, width, height);
            if (!bars.isEmpty()) pages.add(new Entry(page, bars));
        }

        void add(ScorePageInterpretation page, List<Integer> bars) {
            if (page != null && !bars.isEmpty()) dispute = new Entry(page, List.copyOf(bars));
        }

        List<Integer> selected(ScorePageInterpretation score) {
            if (score == null || (pages.isEmpty() && dispute == null)) return List.of();
            var out = new java.util.TreeSet<Integer>();
            if (dispute != null && matches(score, dispute.owner())) out.addAll(dispute.bars());
            for (var entry : pages) {
                var page = entry.owner();
                if (matches(score, page))
                    out.addAll(entry.bars());
            }
            return List.copyOf(out);
        }

        private static boolean matches(ScorePageInterpretation score, ScorePageInterpretation candidate) {
            return candidate == score || (candidate.notes().equals(score.notes())
                    && candidate.measures().equals(score.measures()));
        }

        private static boolean anchor(ScoreNoteEvent n) {
            return n.staffCount() == 2 && n.staffIndex() >= 0 && n.staffIndex() < 2
                    && n.kind() == ScoreNoteEvent.Kind.PITCHED && n.visualSize() == ScoreNoteEvent.VisualSize.FULL
                    && n.beamCount() == 0 && n.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_HALF;
        }

        static List<Integer> inspect(ScorePageInterpretation page, byte[] raw, int w, int h) {
            if (page == null || raw == null || w < 128 || w > 4096 || h < 64 || h > w
                    || raw.length != (long) w * h || page.notes().size() > 384
                    || page.notes().stream().noneMatch(Hollow::anchor)) return List.of();
            double gap = spacing(raw, w, h);
            if (!(gap >= 5 && gap <= 29)) return List.of();
            var out = new java.util.TreeSet<Integer>();
            var scan = new Window(raw, w, gap);
            int checked = 0;
            for (var note : page.notes()) {
                int mi = note.measureIndex();
                if (!anchor(note) || mi < 0 || mi >= page.measures().size() || out.contains(mi)) continue;
                if (++checked > 96 || out.size() == 12) break;
                var bar = page.measures().get(mi);
                double span = w * (bar.right() - bar.left());
                double x = w * bar.left() + span * note.positionInMeasure();
                double y = h * note.pageY();
                if (!(span > 3 * gap && x > 2.6 * gap && x < w - 2.6 * gap
                        && y > 2.4 * gap && y < h - 2.4 * gap)) continue;
                boolean chord = false;
                for (var other : page.notes()) {
                    if (other != note && mi == other.measureIndex() && note.staffIndex() == other.staffIndex()
                            && Math.abs(other.positionInMeasure() - note.positionInMeasure()) * span < 1.6 * gap
                            && Math.abs(other.pageY() - note.pageY()) * h < 1.36 * gap) {
                        chord = true;
                        break;
                    }
                }
                if (!chord && scan.unowned(x, y)) out.add(mi);
            }
            return List.copyOf(out);
        }

        // Abstain unless one pair of evenly ruled staves spans the image.
        private static double spacing(byte[] raw, int w, int h) {
            double[] rows = new double[10];
            int count = 0, start = -1;
            for (int y = 0; y <= h; y++) {
                int dark = 0;
                if (y < h)
                    for (int x = 0; x < w; x += 4) if ((raw[y * w + x] & 255) < 235) dark++;
                if (4 * dark > .62 * w) {
                    if (start < 0) start = y;
                } else if (start >= 0) {
                    if (count == rows.length) return 0;
                    rows[count++] = (start + y - 1) * .5;
                    start = -1;
                }
            }
            if (count != 10) return 0;
            double gap = (rows[4] - rows[0] + rows[9] - rows[5]) / 8;
            for (int i = 1; i < count; i++)
                if (i != 5 && Math.abs(rows[i] - rows[i - 1] - gap) > .24 * gap) return 0;
            return gap;
        }

        static final class Window {
            final byte[] image;
            final double gap;
            final int width, radius, side;
            final int[] queue;
            final boolean[] paper;
            final double[] xs = new double[32], ys = new double[32], areas = new double[32];

            Window(byte[] raw, int width, double gap) {
                this.image = raw;
                this.width = width;
                this.gap = gap;
                radius = (int) Math.ceil(2 * gap);
                side = 2 * radius + 1;
                paper = new boolean[side * side];
                queue = new int[paper.length];
            }

            // For compact vertical thirds the two counters must each agree with
            // a specific staff position, not just lie near the same chord.
            // Reject a lone head before walking the local connected components.
            private boolean rim(int x, int y) {
                int dx = (int) Math.ceil(gap * .9);
                int dy = (int) Math.round(gap * .25);
                int enclosed = 0;
                for (int r = y - dy; r <= y + dy; r++) {
                    int start = r * width + x - dx, end = start + 2 * dx;
                    while (start < end && (image[start] & 255) > 135) start++;
                    while (end > start && (image[end] & 255) > 135) end--;
                    for (int i = start + 1; i < end; i++) {
                        if ((image[i] & 255) > 135 && ++enclosed >= 3) return true;
                    }
                }
                return false;
            }

            int third(int x, int y, double anchor) {
                if (!rim(x, (int) Math.round(anchor - gap))
                        && !rim(x, (int) Math.round(anchor + gap))) return 0;
                int origin = (y - radius) * width + x - radius;
                int count = holes(origin, 115, 0);
                if (count != 2) return 0;
                int end = holes(origin, 135, count);
                if (end != 4 || !stable(0, count, end) || !stable(1, count, end)
                        || Math.abs(xs[0] - xs[1]) >= .20
                        || Math.min(areas[0], areas[1]) < .5 * Math.max(areas[0], areas[1])) return 0;
                double dy = ys[0] - ys[1];
                if (Math.abs(dy) <= .8 || Math.abs(dy) >= 1.2) return 0;
                for (int i = 0; i < 2; i++) {
                    int direction = ys[i] > ys[1 - i] ? 1 : -1;
                    if (Math.abs(xs[i]) <= .40 && Math.abs(ys[i]) <= .36
                            && Math.abs(y + ys[i] * gap - anchor) <= .22 * gap
                            && Math.abs(y + ys[1 - i] * gap - anchor + direction * gap) <= .22 * gap)
                        return direction;
                }
                return 0;
            }

            boolean unowned(double x, double y) {
                int origin = ((int) Math.round(y) - radius) * width + (int) Math.round(x) - radius;
                int count = holes(origin, 115, 0);
                if (count < 2 || count >= 16) return false;
                int end = holes(origin, 135, count);
                if (end >= xs.length) return false;
                for (int i = 0; i < count; i++) {
                    if (!stable(i, count, end)) continue;
                    for (int j = 0; j < count; j++) {
                        double dx = xs[i] - xs[j], dy = ys[j] - ys[i];
                        if (!((dx > .68 && dx < 1.5 && dy > .25 && dy < .74)
                                || (Math.abs(dx) < .23 && dy > .78 && dy < 1.22))) continue;
                        if (Math.abs(xs[i] + xs[j]) > 2.4 || Math.abs(ys[i] + ys[j]) > 1.8
                                || Math.min(areas[i], areas[j]) < .45 * Math.max(areas[i], areas[j])) continue;
                        if (stable(j, count, end)) return true;
                    }
                }
                return false;
            }

            private boolean stable(int i, int start, int end) {
                for (int j = start; j < end; j++)
                    if (Math.abs(xs[i] - xs[j]) < .19 && Math.abs(ys[i] - ys[j]) < .19) return true;
                return false;
            }

            private int holes(int origin, int threshold, int count) {
                for (int r = 0; r < side; r++)
                    for (int c = 0; c < side; c++)
                        paper[r * side + c] = (image[origin + r * width + c] & 255) > threshold;
                for (int k = 0; k < paper.length; k++) {
                    if (!paper[k]) continue;
                    int left = side, right = 0, top = side, bottom = 0, sx = 0, sy = 0;
                    int tail = visit(k, 0);
                    for (int p = 0; p < tail; p++) {
                        int pos = queue[p], x = pos % side, y = pos / side;
                        sx += x;
                        sy += y;
                        left = Math.min(left, x);
                        right = Math.max(right, x);
                        top = Math.min(top, y);
                        bottom = Math.max(bottom, y);
                        if (x > 0) tail = visit(pos - 1, tail);
                        if (x + 1 < side) tail = visit(pos + 1, tail);
                        if (y > 0) tail = visit(pos - side, tail);
                        if (y + 1 < side) tail = visit(pos + side, tail);
                    }
                    if (left == 0 || top == 0 || right == side - 1 || bottom == side - 1) continue;
                    double a = tail / (gap * gap);
                    int w = right - left + 1, h = bottom - top + 1;
                    if (a < .105 || a > .56 || w < .45 * gap || w > 1.28 * gap
                            || h <= .27 * gap || h > 1.10 * gap) continue;
                    xs[count] = ((double) sx / tail - radius) / gap;
                    ys[count] = ((double) sy / tail - radius) / gap;
                    areas[count++] = a;
                    if (count == xs.length) break;
                }
                return count;
            }

            private int visit(int at, int tail) {
                if (paper[at]) {
                    paper[at] = false;
                    queue[tail++] = at;
                }
                return tail;
            }
        }
    }
}
