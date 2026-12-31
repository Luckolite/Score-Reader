// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Recovers a detached phrase only when both scan planes retain the same two-ended stroke. */
final class DetachedPhraseBows {
    private record Stroke(PrintedSlurContours.Bow bow, float error) {}

    private static final int[] LEVELS = {110, 135, 85, 156};
    private static final int[] FAINT_LEVELS = {56};
    private static final int[] SHOULDER_LEVELS = {76, 95, 103};
    private static final int[] FAINT_SHOULDER_LEVELS = {47};
    private static final int[] CHORD_LEVELS = {103};
    private static final int[] CORE_LEVELS = {95, 76, 56};
    private static final int KEEP_SPLIT_COLUMNS = 0;
    private static final int CHORD_SPLIT_COLUMN = 1;
    private static final int LIMIT = 4;
    private DetachedPhraseBows() {}

    private static final int COLUMN_LOOKAHEAD = 4;
    private static final long PIXEL_BUDGET = 192_000_000L;
    private static final long CORE_AGREEMENT_BUDGET = 48_000_000L;
    private static final long DEEP_PHRASE_BUDGET = 16_000_000L;
    private record Owners(int first, int last, boolean above) {}

    static PrintedSlurPageCapture.Result add(PrintedSlurPageCapture.Result previous, int page,
            List<? extends PrintedSlurPageCapture.Frame<?>> frames, List<ScoreNoteEvent> notes,
            byte[] raw, byte[] gray, int width, int height) {
        return add(previous, page, frames, notes, raw, gray, width, height, List.of(), Set.of());
    }

    static PrintedSlurPageCapture.Result add(PrintedSlurPageCapture.Result previous, int page,
            List<? extends PrintedSlurPageCapture.Frame<?>> frames, List<ScoreNoteEvent> notes,
            byte[] raw, byte[] gray, int width, int height, List<MeasureRegion> measures) {
        return add(previous, page, frames, notes, raw, gray, width, height, measures, Set.of());
    }

    static PrintedSlurPageCapture.Result add(PrintedSlurPageCapture.Result previous, int page,
            List<? extends PrintedSlurPageCapture.Frame<?>> frames, List<ScoreNoteEvent> notes,
            byte[] raw, byte[] gray, int width, int height, List<MeasureRegion> measures,
            Set<PrintedSlurOwners.Tie> ties) {
        return add(previous, page, frames, notes, raw, gray, width, height, measures, ties, null);
    }

    static PrintedSlurPageCapture.Result add(PrintedSlurPageCapture.Result previous, int page,
            List<? extends PrintedSlurPageCapture.Frame<?>> frames, List<ScoreNoteEvent> notes,
            byte[] raw, byte[] gray, int width, int height, List<MeasureRegion> measures,
            Set<PrintedSlurOwners.Tie> ties, byte[] labels) {
        if (previous.limitReached() || raw == null || raw == gray || raw.length != gray.length)
            return previous;
        previous = addChordBows(previous, page, frames, notes, raw, gray, labels, width, height, ties);
        var current = previous.source();
        var occupied = new HashSet<Owners>();
        for (var spans : List.of(current.spans(), current.candidates()))
            for (var span : spans)
                if (span.start().pageIndex() == page && span.end().pageIndex() == page)
                    occupied.add(new Owners(span.start().noteIndex(), span.end().noteIndex(),
                            span.placement() == ScoreSlurSpan.Placement.ABOVE));
        var spans = new ArrayList<>(current.spans());
        var candidates = new ArrayList<>(current.candidates());
        var statuses = new EnumMap<PrintedSlurOwners.Status, Integer>(PrintedSlurOwners.Status.class);
        statuses.putAll(previous.statuses());
        long budget = PIXEL_BUDGET, coreBudget = CORE_AGREEMENT_BUDGET;
        long[] crossBarBudget = {CrossBarPhraseBows.PIXEL_BUDGET};
        long[] deepBudget = {DEEP_PHRASE_BUDGET};
        long[] railBudget = {4_000_000L};
        long[] symbolBudget = {8_000_000L};
        long wideShaftBudget = 1_250_000L;
        for (var frame : frames) {
            if (!measures.isEmpty() && crossBarBudget[0] > 0) {
                for (var binding : CrossBarPhraseBows.find(page, frame, notes, measures,
                        raw, gray, width, height, crossBarBudget)) {
                    var span = binding.span().orElseThrow();
                    var owners = new Owners(span.start().noteIndex(), span.end().noteIndex(),
                            span.placement() == ScoreSlurSpan.Placement.ABOVE);
                    if (occupied.add(owners)) {
                        candidates.add(span);
                        statuses.merge(binding.status(), 1, Integer::sum);
                    }
                }
            }
            var heads = frame.heads().stream()
                    .sorted(Comparator.comparingDouble(PrintedSlurOwners.Location::x)).toList();
            if (labels != null && labels.length == gray.length && !measures.isEmpty()
                    && wideShaftBudget > 0 && heads.size() >= 6) {
                var bars = new LinkedHashMap<Integer, List<PrintedSlurOwners.Location>>();
                for (var head : heads)
                    bars.computeIfAbsent(notes.get(head.owner()).measureIndex(), n -> new ArrayList<>()).add(head);
                for (var lane : bars.values()) {
                    if (lane.size() < 6) continue;
                    var first = lane.get(0);
                    var last = lane.get(lane.size() - 1);
                    var owners = new Owners(first.owner(), last.owner(), true);
                    float gap = frame.track().at((first.x() + last.x()) * .5f)[1];
                    float span = last.x() - first.x();
                    if (gap < 10 || gap > 26 || span < 25 * gap || span > 72 * gap
                            || lane.get(1).x() - first.x() < gap
                            || last.x() - lane.get(lane.size() - 2).x() < gap
                            || occupied.contains(owners)
                            || ties.contains(new PrintedSlurOwners.Tie(first.owner(), last.owner()))
                            || !widePhraseEndpoint(first, notes.get(first.owner()))
                            || !widePhraseEndpoint(last, notes.get(last.owner()))) continue;
                    wideShaftBudget -= Math.round(span + 3 * gap) * (long) Math.round(10 * gap);
                    if (wideShaftBudget < 0) break;
                    var recovered = wideShaftBow(gray, labels, width, height, frame, first, last, gap);
                    if (recovered == null) continue;
                    var original = wideShaftBow(raw, labels, width, height, frame, first, last, gap);
                    if (original == null || !singleCore(recovered, original, gap)) continue;
                    var binding = PrintedSlurOwners.geometryBinding("printed-page-" + page
                            + "-wide-stem-bow-" + first.owner() + "-" + last.owner(), page,
                            recovered, first, last, width, height);
                    occupied.add(owners);
                    candidates.add(binding.span().orElseThrow());
                    statuses.merge(binding.status(), 1, Integer::sum);
                }
            }
            for (int i = 0; i + 1 < heads.size(); i++) {
                var first = heads.get(i);
                var a = notes.get(first.owner());
                if (a.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
                for (int j = i + 1; j < heads.size() && j <= i + COLUMN_LOOKAHEAD + 1; j++) {
                    boolean wideChordBow = j > i + COLUMN_LOOKAHEAD;
                    boolean clippedShoulder = j == i + 1 || j == i + 2;
                    if (wideChordBow && !chordAtFirst(heads, i, frame.track())) break;
                    var last = heads.get(j);
                    var b = notes.get(last.owner());
                    if (b.kind() != ScoreNoteEvent.Kind.PITCHED || first.staffIndex() != last.staffIndex()
                            || first.staffCount() != last.staffCount() || first.owner() >= last.owner()
                            || a.measureIndex() != b.measureIndex()
                            || j == i + 1 && b.tiedFromPrevious()
                                    && a.diatonicPitchIdentity() == b.diatonicPitchIdentity()) continue;
                    float gap = frame.track().at((first.x() + last.x()) * .5f)[1];
                    float separation = last.x() - first.x();
                    if (gap < 7 || gap > 36 || separation <= gap * 1.25f || separation >= gap * 9) continue;
                    for (int side = -1; side <= 1; side += 2) {
                        var owners = new Owners(first.owner(), last.owner(), side < 0);
                        if (occupied.contains(owners)) continue;
                        long pixels = (long) Math.ceil(separation + 1.7f * gap + 2)
                                * (long) Math.ceil(Math.abs(first.y() - last.y()) + 4 * gap + 2);
                        budget -= pixels * (LEVELS.length + FAINT_LEVELS.length) * 2;
                        if (budget < 0) return previous;
                        var bow = wideChordBow
                                ? agreeChordCore(raw, gray, width, height, frame.track(), first, last, gap, side)
                                : agree(raw, gray, width, height, frame.track(), first, last, gap, side, LEVELS);
                        boolean isolatedBow = bow != null && !wideChordBow;
                        // Faint components can fragment a clear arc. Use them only after the regular fit fails.
                        if (bow == null && !wideChordBow)
                            bow = agree(raw, gray, width, height, frame.track(), first, last, gap, side, FAINT_LEVELS);
                        if (bow == null && clippedShoulder) {
                            boolean gracePair = first.grace() && !last.grace() && j == i + 2
                                    && heads.get(i + 1).grace();
                            if (!first.grace() || gracePair) {
                                bow = agreeShoulders(raw, gray, width, height, frame.track(),
                                        first, last, gap, side, gracePair, SHOULDER_LEVELS);
                                if (bow == null)
                                    bow = agreeShoulders(raw, gray, width, height, frame.track(),
                                            first, last, gap, side, gracePair, FAINT_SHOULDER_LEVELS);
                            }
                        }
                        if (bow == null && (j >= i + 2 || separation >= gap * 4)
                                && !wideChordBow && !first.grace() && !last.grace()
                                && (separation >= gap * 4.5f || Math.abs(first.y() - last.y()) >= gap * .80f)
                                && coreBudget >= pixels * CORE_LEVELS.length * 2) {
                            coreBudget -= pixels * CORE_LEVELS.length * 2;
                            bow = agreeOnCurveCore(raw, gray, width, height, frame.track(),
                                    first, last, gap, side, clippedShoulder ? 3 : 0);
                        }
                        if (bow == null) continue;
                        var binding = PrintedSlurOwners.bindPixelCells(
                                "printed-page-" + page + "-detached-" + first.owner() + "-"
                                        + last.owner() + (side < 0 ? "-above" : "-below"),
                                page, bow, frame.heads(), gray, width, height, frame.track());
                        if (binding.span().isEmpty()) continue;
                        var span = binding.span().orElseThrow();
                        if (span.start().noteIndex() != first.owner() || span.end().noteIndex() != last.owner())
                            continue;
                        var resolved = isolatedBow && j == i + 1
                                && first instanceof PrintedSlurOwners.Head start
                                && last instanceof PrintedSlurOwners.Head end
                                && ownsDescendingBow(bow, start, end, a, b, gap)
                                ? PrintedSlurOwners.resolveBinding(binding, List.of(start, end), ties).span()
                                : Optional.<ScoreSlurPages.Span>empty();
                        if (resolved.isPresent()) {
                            spans.add(resolved.orElseThrow());
                            statuses.merge(PrintedSlurOwners.Status.RESOLVED, 1, Integer::sum);
                        } else {
                            candidates.add(span);
                            statuses.merge(binding.status(), 1, Integer::sum);
                        }
                        occupied.add(owners);
                    }
                }
            }
            if (deepBudget[0] > 0) {
                for (var binding : deepPhrases(page, frame, heads, notes, occupied, ties,
                        raw, gray, width, height, deepBudget, railBudget)) {
                    var span = binding.span().orElseThrow();
                    var owners = new Owners(span.start().noteIndex(), span.end().noteIndex(),
                            span.placement() == ScoreSlurSpan.Placement.ABOVE);
                    if (occupied.add(owners)) {
                        candidates.add(span);
                        statuses.merge(binding.status(), 1, Integer::sum);
                    }
                }
            }
            if (labels != null && labels.length == gray.length && symbolBudget[0] > 0) {
                for (var binding : separatedSymbolPhrases(page, frame, heads, notes, occupied, ties,
                        raw, gray, labels, width, height, symbolBudget)) {
                    var span = binding.span().orElseThrow();
                    var owners = new Owners(span.start().noteIndex(), span.end().noteIndex(),
                            span.placement() == ScoreSlurSpan.Placement.ABOVE);
                    if (occupied.add(owners)) {
                        candidates.add(span);
                        statuses.merge(binding.status(), 1, Integer::sum);
                    }
                }
            }
        }
        if (!measures.isEmpty()) {
            for (var span : IsolatedSlurStrokes.find(page, frames, notes, raw, gray, width, height)) {
                int start = span.start().noteIndex(), end = span.end().noteIndex();
                boolean above = span.placement() == ScoreSlurSpan.Placement.ABOVE;
                if (ties.contains(new PrintedSlurOwners.Tie(start, end))
                        || occupied.stream().anyMatch(o -> o.first == start && o.last == end
                                || o.above == above && (o.first == start || o.last == end))) continue;
                occupied.add(new Owners(start, end, above));
                candidates.add(span);
                statuses.merge(PrintedSlurOwners.Status.GEOMETRY_OWNED, 1, Integer::sum);
            }
        }

        if (spans.size() == current.spans().size() && candidates.size() == current.candidates().size())
            return previous;
        var origins = current.noteOrigins();
        if (origins.stream().allMatch(Optional::isEmpty)) {
            var retained = new ArrayList<Optional<ScoreSlurPages.Anchor>>(notes.size());
            for (int owner = 0; owner < notes.size(); owner++)
                retained.add(Optional.of(new ScoreSlurPages.Anchor(page, owner)));
            origins = retained;
        }
        var source = new ScoreSlurSource(spans, origins, candidates);
        return new PrintedSlurPageCapture.Result(source, statuses, false, previous.declined(), previous.pageEdges());
    }

    // The full contour pass has a separate, bounded cost. An exhausted
    // pairwise search must not discard these independently proved candidates.
    private static PrintedSlurPageCapture.Result addChordBows(PrintedSlurPageCapture.Result previous,
            int page, List<? extends PrintedSlurPageCapture.Frame<?>> frames, List<ScoreNoteEvent> notes,
            byte[] raw, byte[] gray, byte[] labels, int width, int height, Set<PrintedSlurOwners.Tie> ties) {
        if (labels == null || labels.length != gray.length) return previous;
        var current = previous.source();
        var marks = new ArrayList<>(current.candidates());
        var budget = new long[]{2_500_000L};
        for (var frame : frames) {
            if (frame.heads().size() < 6 || frame.heads().size() > 256) continue;
            var bars = new LinkedHashMap<Integer, List<PrintedSlurOwners.Location>>();
            for (var head : frame.heads())
                bars.computeIfAbsent(notes.get(head.owner()).measureIndex(), n -> new ArrayList<>()).add(head);
            for (var lane : bars.values()) {
                if (lane.size() < 6) continue;
                lane.sort(Comparator.comparingDouble(PrintedSlurOwners.Location::x));
                for (var arc : PrintedSlurPageCapture.chordBows(page, frame, lane, notes,
                        gray, raw, labels, width, height, budget)) {
                    var span = arc.span().orElseThrow();
                    if (ties.contains(new PrintedSlurOwners.Tie(span.start().noteIndex(), span.end().noteIndex()))
                            || java.util.stream.Stream.concat(current.spans().stream(), marks.stream())
                                    .anyMatch(other -> other.start().equals(span.start()) || other.end().equals(span.end())))
                        continue;
                    marks.add(span);
                }
            }
        }
        if (marks.size() == current.candidates().size()) return previous;
        var source = ScoreSlurSource.capture(current.spans(), marks, List.of(new ScoreSlurPages.Page(page, notes.size())));
        return new PrintedSlurPageCapture.Result(source, previous.statuses(), false, previous.declined(), previous.pageEdges());
    }

    private static boolean widePhraseEndpoint(PrintedSlurOwners.Location head, ScoreNoteEvent note) {
        return !head.grace() && note.kind() == ScoreNoteEvent.Kind.PITCHED
                && note.visualSize() == ScoreNoteEvent.VisualSize.FULL && !note.crossStaffBeam()
                && note.stemDirection() == 1 && note.beamCount() > 0;
    }

    private static PrintedSlurContours.Bow wideShaftBow(
            byte[] ink, byte[] labels, int width, int height, PrintedSlurPageCapture.Frame<?> frame,
            PrintedSlurOwners.Location first, PrintedSlurOwners.Location last, float gap) {
        var a = PairedTremoloInk.stem(ink, width, height, first.x(), first.y(), gap, 1, 130);
        var b = PairedTremoloInk.stem(ink, width, height, last.x(), last.y(), gap, 1, 130);
        if (a == null || b == null || a.headY() - a.endY() < gap * 3.25f
                || b.headY() - b.endY() < gap * 2.8f
                || !PrintedSlurOwners.headBody(ink, width, height, first, gap)
                || !PrintedSlurOwners.headBody(ink, width, height, last, gap)) return null;

        var track = frame.track();
        float[] entry = track.at(a.x()), exit = track.at(b.x());
        float entryTop = entry[0] - 4 * entry[1], exitTop = exit[0] - 4 * exit[1];
        if (a.endY() - entryTop < .35f * gap || a.endY() - entryTop > 1.8f * gap
                || exitTop - b.endY() < .28f * gap || exitTop - b.endY() > 2.5f * gap) return null;
        int left = Math.max(frame.left(), Math.round(first.x() - gap * 1.4f));
        int right = Math.min(frame.right(), b.x() + Math.round(gap * .80f));
        int top = Math.max(frame.top(), Math.round(Math.min(entryTop, exitTop) - gap * 5.25f));
        int bottom = Math.min(frame.bottom(), a.endY() + Math.round(gap * 1.2f));
        if (left >= right || top >= bottom || bottom - top > gap * 9) return null;
        var heads = PrintedSlurOwners.headEvidence(frame.heads(), ink, width, height, track);
        var shaftCloser = new PrintedSlurContours.HeadEvidence() {
            public boolean contains(int x, int y) { return heads.contains(x, y); }
            public boolean closes(PrintedSlurContours.Point cap, int x, int y, boolean firstTip) {
                return heads.closes(cap, x, y, firstTip)
                        || !firstTip && terminalCapBesideShaft(ink, width, height, cap, b, gap);
            }
        };
        var scan = PrintedSlurContours.findOuterRuleCrossing(
                ink, labels, width, height, left, top, right, bottom, track, shaftCloser);
        if (scan.limitReached()) return null;
        PrintedSlurContours.Bow selected = null;
        for (var bow : scan.bows()) {
            if (!bow.above() || bow.asymmetric() || bow.rmsInGaps() > .065f
                    || bow.bendInGaps() < 1.6f || bow.bendInGaps() > 6
                    || Math.abs(bow.start().x() - a.x()) > gap * .8f
                    || !terminalCapBesideShaft(ink, width, height, bow.end(), b, gap)) continue;
            var entrance = wideShaftEntrance(ink, width, height, track, a, bow, gap);
            if (entrance == null) continue;
            var completeBow = new PrintedSlurContours.Bow(
                    entrance, true, bow.bendInGaps(), bow.rmsInGaps());
            var bound = PrintedSlurOwners.bind("wide-stem-optical-owners", 0, completeBow,
                    frame.heads(), ink, width, height, track).span();
            if (bound.isEmpty() || bound.orElseThrow().start().noteIndex() != first.owner()
                    || bound.orElseThrow().end().noteIndex() != last.owner()) continue;
            if (selected != null) return null;
            selected = completeBow;
        }
        return selected;
    }

    /** Bridge the staff crossing only along a measured arc leaving the known source shaft. */
    private static List<PrintedSlurContours.Point> wideShaftEntrance(
            byte[] ink, int width, int height, StaffPitchTrack track,
            PairedTremoloInk.Stem shaft, PrintedSlurContours.Bow bow, float gap) {
        int lower = shaft.endY() - Math.round(gap * .13f);
        int upper = shaft.endY() - Math.round(gap * .64f);
        var path = new ArrayList<PrintedSlurContours.Point>();
        for (int x = shaft.x() + Math.round(gap * .23f); x <= shaft.x() + Math.round(gap * .72f); x++) {
            int tip = entranceDarkRow(ink, width, height, x, upper, lower);
            if (tip < 0 || entranceDarkRow(ink, width, height, x + 1, tip - 2, tip) < 0
                    || entranceDarkRow(ink, width, height, x + 2, tip - 4, tip - 1) < 0) continue;
            path.add(new PrintedSlurContours.Point(x, tip));
            break;
        }
        if (path.isEmpty()) return null;
        var cap = path.get(0);
        var firstColumn = track.at(cap.x());
        if (cap.y() - (firstColumn[0] - 4 * firstColumn[1]) < gap * .25f) return null;
        int join = 0;
        while (join < bow.points().size() && bow.points().get(join).x() < cap.x() + gap * 2)
            join++;
        if (join == bow.points().size() || bow.points().get(join).x() - cap.x() > gap * 12) return null;
        var continuation = bow.points().get(join);
        float y = cap.y(), rise = -.8f;
        int ruled = 0;
        boolean pastRule = false;
        for (int x = cap.x() + 1; x < continuation.x(); x++) {
            var staff = track.at(x);
            float expected = y + rise;
            int predicted = Math.round(expected);
            int top = Math.round(staff[0] - 4 * staff[1]);
            if (!pastRule && top > 0 && top < height - 1 && (ruled > 0 || Math.abs(expected - top) <= gap * .22f)) {
                int exit = nearestEntranceInk(ink, width, height, x, predicted,
                        Math.round(gap * .36f), top - Math.max(2, Math.round(gap * .12f)));
                if (exit >= 0) {
                    y = exit;
                    rise = -.55f;
                    pastRule = true;
                } else {
                    if (++ruled > gap * .85f || (ink[top * width + x] & 255) > 165
                            || !FlagRootStaffRule.matches(ink, width, height, top, x, gap, 180))
                        return null;
                    y = expected;
                }
            } else {
                int row = nearestEntranceInk(
                        ink, width, height, x, predicted, Math.round(gap * .23f), height - 3);
                if (row < 0 || row - y > gap * .08f || y - row > gap * .22f) return null;
                rise = (rise * 3 + row - y) * .25f;
                y = row;
            }
            path.add(new PrintedSlurContours.Point(x, y));
        }
        if (!pastRule || ruled == 0 || Math.abs(y + rise - continuation.y()) > gap * .25f) return null;
        path.addAll(bow.points().subList(join, bow.points().size()));
        return path;
    }

    private static int entranceDarkRow(byte[] ink, int width, int height, int x, int low, int high) {
        if (x < 0 || x >= width || low < 1 || high >= height - 1 || low > high) return -1;
        for (int y = high; y >= low; y--)
            if ((ink[y * width + x] & 255) < 135) return y;
        return -1;
    }

    private static int nearestEntranceInk(byte[] ink, int width, int height, int x, int center, int reach, int bottom) {
        if (x < 0 || x >= width || center - reach < 2 || center + reach >= height - 2) return -1;
        for (int offset = 0; offset <= reach; offset++)
            for (int side : new int[] {-1, 1}) {
                int y = center + side * offset;
                if (y <= bottom && (ink[y * width + x] & 255) <= 155
                        && ((ink[(y - 2) * width + x] & 255) > 170
                                || (ink[(y + 2) * width + x] & 255) > 170)) return y;
            }
        return -1;
    }

    static boolean terminalCapBesideShaft(byte[] ink, int width, int height,
            PrintedSlurContours.Point cap, PairedTremoloInk.Stem shaft, float gap) {
        float offset = shaft.x() - cap.x(), rise = shaft.endY() - cap.y();
        if (offset < gap * .21f || offset > gap * .72f || rise < gap * .18f || rise > gap * .8f) return false;
        int row = Math.round(cap.y()), blank = Math.max(2, Math.round(gap * .12f));
        if (row < 0 || row + blank >= height || cap.x() < 1 || cap.x() >= width
                || (ink[row * width + cap.x()] & 255) > 165) return false;
        for (int y = row + 1; y <= row + blank; y++)
            if ((ink[y * width + cap.x()] & 255) <= 205) return false;
        return true;
    }

    /** Staff rails and heads have separate roles in the symbol mask, even where the ink touches. */
    private static List<PrintedSlurContours.Bow> isolatedSymbols(byte[] gray, byte[] labels,
            int width, int height, int left, int top, int w, int h, StaffPitchTrack track,
            float gap, long[] budget) {
        var result = new ArrayList<PrintedSlurContours.Bow>();
        for (var part : OuterRuleSlurInk.symbolComponents(gray, labels, width, left, top, w, h).components()) {
            int span = part.right - part.left;
            if (span < gap * 2.35f || span > gap * 44
                    || part.left == 0 || part.right == w - 1 || part.top == 0 || part.bottom == h - 1)
                continue;
            var columns = DetachedLedgerSlurComponents.columns(part, w, gap * 1.24f, left, top);
            var bow = PrintedSlurContours.fitPixelCells(columns, track);
            if (bow == null && columns.isEmpty() && span <= gap * 6) {
                var tipOcclusions = DetachedLedgerSlurComponents.columns(part, w, gap * 1.24f, left, top, 3);
                var lower = PrintedSlurContours.fitPixelCells(tipOcclusions, track);
                if (lower != null && !lower.above() && lower.rmsInGaps() > .065f
                        && budget[0] >= 7L * Math.round(49 * gap * gap)) {
                    budget[0] -= 7L * Math.round(49 * gap * gap);
                    var local = calibratedTrack(gray, width, height, track,
                            Math.round(lower.start().x() - .75f * gap),
                            Math.round(lower.end().x() + .75f * gap), gap);
                    if (local != null) {
                        var clipped = DetachedLedgerSlurComponents.columns(part, w, gap * 1.24f, left, top, 3, local);
                        lower = PrintedSlurContours.fitPixelCells(clipped, local);
                    }
                }
                if (lower != null && !lower.above() && supportedTipGaps(lower, gray, labels, width))
                    bow = lower;
            }
            if (bow != null && bow.rmsInGaps() <= .065f && bow.bendInGaps() >= .65f)
                result.add(bow);
        }
        return result;
    }

    private static boolean supportedTipGaps(PrintedSlurContours.Bow bow, byte[] gray, byte[] labels, int width) {
        var points = bow.points();
        for (int i = 1; i < points.size(); i++) {
            var before = points.get(i - 1);
            var after = points.get(i);
            for (int x = before.x() + 1; x < after.x(); x++) {
                float fraction = (x - before.x()) / (float) (after.x() - before.x());
                int y = Math.round(before.y() + fraction * (after.y() - before.y()));
                boolean supported = false;
                for (int dy = -2; dy <= 2; dy++) {
                    int at = (y + dy) * width + x;
                    if (at >= 0 && at < gray.length && labels[at] == OmrMeasurePostProcessor.SYMBOL
                            && (gray[at] & 255) <= 150) supported = true;
                }
                if (!supported) return false;
            }
        }
        return true;
    }

    private static List<PrintedSlurOwners.Binding> separatedSymbolPhrases(int page,
            PrintedSlurPageCapture.Frame<?> frame, List<? extends PrintedSlurOwners.Location> heads,
            List<ScoreNoteEvent> notes, Set<Owners> occupied, Set<PrintedSlurOwners.Tie> ties,
            byte[] raw, byte[] gray, byte[] labels, int width, int height, long[] budget) {
        if (heads.size() < 2 || heads.get(0).staffCount() < 2) return List.of();
        float firstX = heads.get(0).x(), lastX = heads.get(heads.size() - 1).x();
        var track = frame.track();
        float gap = track.at((firstX + lastX) * .5f)[1];
        int left = Math.max(0, Math.round(firstX - .75f * gap));
        int right = Math.min(width - 1, Math.round(lastX + .75f * gap));
        float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (var head : heads) {
            minY = Math.min(minY, head.y());
            maxY = Math.max(maxY, head.y());
        }
        int top = Math.max(0, Math.round(minY - 4.3f * gap));
        int bottom = Math.min(height - 1, Math.round(maxY + 4.3f * gap));
        int w = right - left + 1, h = bottom - top + 1;
        long pixels = (long) w * h;
        if (pixels > 650_000 || pixels * 2 > budget[0]) return List.of();
        budget[0] -= pixels * 2;
        var prepared = isolatedSymbols(gray, labels, width, height, left, top, w, h, track, gap, budget);
        if (prepared.isEmpty()) return List.of();
        var original = isolatedSymbols(raw, labels, width, height, left, top, w, h, track, gap, budget);
        var bindings = new ArrayList<PrintedSlurOwners.Binding>();
        for (var bow : prepared) {
            if (original.stream().filter(other -> OuterRuleSlurInk.sameStroke(bow, other)).count() != 1)
                continue;
            var proof = PrintedSlurOwners.bindPixelCells("separated-symbol", page, bow,
                    frame.heads(), gray, width, height, track);
            var span = proof.span().orElse(null);
            if (span == null) continue;
            int start = span.start().noteIndex(), end = span.end().noteIndex();
            int side = bow.above() ? -1 : 1;
            var a = notes.get(start);
            var b = notes.get(end);
            if (occupied.contains(new Owners(start, end, true))
                    || occupied.contains(new Owners(start, end, false))
                    || a.kind() != ScoreNoteEvent.Kind.PITCHED || b.kind() != ScoreNoteEvent.Kind.PITCHED
                    || a.stemDirection() != side || b.stemDirection() != side
                    || b.measureIndex() < a.measureIndex() || b.measureIndex() > a.measureIndex() + 1
                    || ties.contains(new PrintedSlurOwners.Tie(start, end))) continue;
            var first = heads.stream().filter(head -> head.owner() == start).findFirst().orElseThrow();
            var last = heads.stream().filter(head -> head.owner() == end).findFirst().orElseThrow();
            if (first.grace() || last.grace()
                    || Math.abs(bow.start().x() - first.x()) > .4f * gap
                    || Math.abs(bow.end().x() - last.x()) > .4f * gap
                    || side * (bow.start().y() - first.y()) < .30f * gap
                    || side * (bow.end().y() - last.y()) < .30f * gap) continue;
            bindings.add(PrintedSlurOwners.geometryBinding("printed-page-" + page
                    + "-separated-symbol-" + start + "-" + end, page, bow, first, last, width, height));
        }
        return bindings;
    }

    /** A long or deep bow can extend outside the ordinary phrase crop. */
    private static List<PrintedSlurOwners.Binding> deepPhrases(int page,
            PrintedSlurPageCapture.Frame<?> frame, List<? extends PrintedSlurOwners.Location> heads,
            List<ScoreNoteEvent> notes, Set<Owners> occupied, Set<PrintedSlurOwners.Tie> ties,
            byte[] raw, byte[] gray, int width, int height, long[] budget, long[] railBudget) {
        var bindings = new ArrayList<PrintedSlurOwners.Binding>();
        for (int i = 0; i + 2 < heads.size(); i++) {
            var first = heads.get(i);
            var a = notes.get(first.owner());
            int side = a.stemDirection();
            if (side == 0 || a.kind() != ScoreNoteEvent.Kind.PITCHED) continue;
            for (int j = i + 2; j < heads.size() && j <= i + 8; j++) {
                var last = heads.get(j);
                float gap = frame.track().at(first.x())[1];
                float length = last.x() - first.x();
                if (length > gap * 18) break;
                if (gap < 7 || gap > 36 || length < gap * 5) continue;
                var b = notes.get(last.owner());
                var owners = new Owners(first.owner(), last.owner(), side < 0);
                if (occupied.contains(owners) || b.kind() != ScoreNoteEvent.Kind.PITCHED
                        || b.stemDirection() != side || a.measureIndex() != b.measureIndex()
                        || a.diatonicPitchIdentity() == b.diatonicPitchIdentity()
                        || first.staffIndex() != last.staffIndex() || first.staffCount() != last.staffCount()
                        || ties.contains(new PrintedSlurOwners.Tie(first.owner(), last.owner()))) continue;
                budget[0] -= 3L * (long) Math.ceil(length + gap * 1.1f + 2)
                        * (long) Math.ceil(Math.abs(first.y() - last.y()) + gap * 2.75f + 2);
                if (budget[0] < 0) return List.of();
                int threshold = 130;
                var bow = DetachedPrintedBow.phrase(gray, width, height, frame.track(),
                        first.x(), first.y(), last.x(), last.y(), gap, side, threshold);
                if (bow == null) {
                    threshold = 100;
                    bow = DetachedPrintedBow.phrase(gray, width, height, frame.track(),
                            first.x(), first.y(), last.x(), last.y(), gap, side, threshold);
                }
                if (bow != null && bow.rmsInGaps() <= .055f && bow.bendInGaps() >= 1.2f) {
                    var original = DetachedPrintedBow.phrase(raw, width, height, frame.track(),
                            first.x(), first.y(), last.x(), last.y(), gap, side, threshold);
                    if (original == null || original.rmsInGaps() > .055f || !singleCore(bow, original, gap))
                        bow = null;
                } else {
                    bow = null;
                }
                int lowStep = Math.min(a.staffStep(), b.staffStep());
                int highStep = Math.max(a.staffStep(), b.staffStep());
                boolean nearOuterRule = side < 0 ? highStep >= 6 && lowStep <= 7 : lowStep <= 0 && highStep >= 0;
                if (bow == null && railBudget[0] > 0 && nearOuterRule && a.beamCount() > 0 && b.beamCount() > 0
                        && inkBeyondOuterRail(gray, width, height, frame.track(), first, last, gap, side))
                    bow = calibratedRailBow(gray, raw, width, height, frame, first, last, gap, side, railBudget);
                if (bow == null) continue;
                var binding = PrintedSlurOwners.bindPixelCells("printed-page-" + page + "-deep-"
                                + first.owner() + "-" + last.owner(),
                        page, bow, frame.heads(), gray, width, height, frame.track());
                var span = binding.span().orElse(null);
                if (span != null && span.start().noteIndex() == first.owner()
                        && span.end().noteIndex() == last.owner()) bindings.add(binding);
            }
        }
        return bindings;
    }

    /** A deep rail-crossing phrase leaves thin ink outside the staff on either side of its crown. */
    private static boolean inkBeyondOuterRail(byte[] gray, int width, int height, StaffPitchTrack track,
            PrintedSlurOwners.Location first, PrintedSlurOwners.Location last, float gap, int side) {
        int flank = Math.max(2, Math.round(gap * .30f));
        for (int eighths = 3; eighths <= 5; eighths++) {
            float fraction = eighths / 8f;
            int x = Math.round(first.x() + fraction * (last.x() - first.x()));
            float head = first.y() + fraction * (last.y() - first.y());
            var staff = track.at(x);
            float outer = side < 0 ? staff[0] - staff[1] * 4 : staff[0];
            int near = Math.round(head + side * gap * 1.3f);
            int far = Math.round(head + side * gap * 4);
            boolean found = false;
            for (int y = near; y != far; y += side) {
                if (y < flank || y + flank >= height || side * (y - outer) < gap * .45f) continue;
                int index = y * width + x;
                if ((gray[index] & 255) <= 130
                        && (gray[index - flank * width] & 255) >= 155
                        && (gray[index + flank * width] & 255) >= 155) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    private static PrintedSlurContours.Bow calibratedRailBow(byte[] gray, byte[] raw,
            int width, int height, PrintedSlurPageCapture.Frame<?> frame,
            PrintedSlurOwners.Location first, PrintedSlurOwners.Location last, float gap, int side,
            long[] budget) {
        int left = Math.round(first.x() - .7f * gap), right = Math.round(last.x() + .7f * gap);
        int top = Math.round(Math.min(first.y(), last.y()) + (side < 0 ? -4.3f : -.25f) * gap);
        int bottom = Math.round(Math.max(first.y(), last.y()) + (side < 0 ? .25f : 4.3f) * gap);
        if (left < 0 || top < 0 || right >= width || bottom >= height) return null;
        budget[0] -= 2L * (right - left + 1) * (bottom - top + 1) + 7L * Math.round(49 * gap * gap);
        if (budget[0] < 0) return null;

        var track = calibratedTrack(raw, width, height, frame.track(), left, right, gap);
        if (track == null || !track.verifiedAt(first.x() + gap) || !track.verifiedAt(last.x() - gap))
            return null;
        var prepared = railBow(gray, width, height, frame, first, last, track,
                gap, side, left, top, right, bottom);
        if (prepared == null) return null;
        var original = railBow(raw, width, height, frame, first, last, track,
                gap, side, left, top, right, bottom);
        return original != null && singleCore(prepared, original, gap) ? prepared : null;
    }

    private static StaffPitchTrack calibratedTrack(byte[] raw, int width, int height,
            StaffPitchTrack track, int left, int right, float gap) {
        var samples = new ArrayList<float[]>();
        for (int i = 0; i <= 6; i++) {
            int x = left + (right - left) * i / 6;
            var nominal = track.at(x);
            var rails = PrintedDirectionStaff.printedRules(raw, width, height, x, nominal[0], nominal[1]);
            if (rails != null && Math.abs(rails[0] - nominal[0]) <= gap * .65f
                    && Math.abs(rails[1] - gap) <= gap * .1f)
                samples.add(new float[] {x, rails[0], rails[1]});
        }
        return samples.size() >= 5 ? StaffPitchTrack.fromVerifiedSamples(samples) : null;
    }

    private static PrintedSlurContours.Bow railBow(byte[] gray, int width, int height,
            PrintedSlurPageCapture.Frame<?> frame, PrintedSlurOwners.Location first,
            PrintedSlurOwners.Location last, StaffPitchTrack track, float gap, int side,
            int left, int top, int right, int bottom) {
        var hints = PrintedSlurOwners.headEvidence(frame.heads(), gray, width, height, track);
        var scan = PrintedSlurContours.findOuterRuleCrossing(gray, null, width, height,
                left, top, right, bottom, track, hints);
        if (scan.limitReached()) return null;
        PrintedSlurContours.Bow selected = null;
        for (var bow : scan.bows()) {
            if (bow.above() != (side < 0) || bow.rmsInGaps() > .065f || bow.bendInGaps() < 1.3f
                    || Math.abs(bow.start().x() - first.x()) > gap * .40f
                    || Math.abs(bow.end().x() - last.x()) > gap * .40f
                    || side * (bow.start().y() - first.y()) < gap * .30f
                    || side * (bow.end().y() - last.y()) < gap * .30f) continue;
            if (selected != null) return null;
            selected = bow;
        }
        return selected;
    }

    /** An isolated arch over two adjacent upper heads can own both attacks on this page. */
    private static boolean ownsDescendingBow(PrintedSlurContours.Bow bow,
            PrintedSlurOwners.Head start, PrintedSlurOwners.Head end,
            ScoreNoteEvent first, ScoreNoteEvent last, float gap) {
        int descent = first.staffStep() - last.staffStep();
        if (!bow.above() || bow.asymmetric() || bow.rmsInGaps() > .055f
                || bow.bendInGaps() < .55f || bow.bendInGaps() > .95f
                || start.grace() || end.grace() || start.voice() != end.voice()
                || first.beamCount() != 1 || last.beamCount() != 1
                || first.stemDirection() != -1 || last.stemDirection() != -1
                || first.staffStep() < 8 || last.staffStep() < 6 || descent < 1 || descent > 4
                || last.tiedFromPrevious()) return false;
        float span = (end.x() - start.x()) / gap;
        return span >= 3 && span <= 4.8f
                && centeredAbove(bow.start(), start, gap)
                && centeredAbove(bow.end(), end, gap);
    }

    private static boolean centeredAbove(PrintedSlurContours.Point tip, PrintedSlurOwners.Head head, float gap) {
        float rise = (head.y() - tip.y()) / gap;
        return Math.abs(tip.x() - head.x()) <= gap * .22f && rise >= .70f && rise <= 1.30f;
    }

    private static PrintedSlurContours.Bow agree(byte[] raw, byte[] gray, int width, int height,
            StaffPitchTrack track, PrintedSlurOwners.Location first, PrintedSlurOwners.Location last,
            float gap, int side, int[] levels) {
        var original = read(raw, width, height, track, first, last, gap, side, levels, KEEP_SPLIT_COLUMNS);
        if (original.isEmpty()) return null;
        var prepared = read(gray, width, height, track, first, last, gap, side, levels, KEEP_SPLIT_COLUMNS);
        var ordinary = agreedStroke(original, prepared, gap, false);
        return ordinary != null ? ordinary : agreedStroke(original, prepared, gap, true);
    }

    private static PrintedSlurContours.Bow agreedStroke(List<Stroke> original, List<Stroke> prepared,
            float gap, boolean compareCenterline) {
        Stroke chosen = null;
        for (var hit : prepared) {
            if (original.stream().noneMatch(other ->
                    compareCenterline ? matches(other, hit, gap) : ordinaryMatch(other, hit, gap)))
                continue;
            if (chosen != null && !sameStroke(chosen.bow(), hit.bow(), gap)) return null;
            if (chosen == null || hit.error() < chosen.error()) chosen = hit;
        }
        return chosen == null ? null : chosen.bow();
    }

    /** Corrected paper may join a tip to a rule while leaving the curved interior unchanged. */
    private static PrintedSlurContours.Bow agreeOnCurveCore(byte[] raw, byte[] gray, int width, int height,
            StaffPitchTrack track, PrintedSlurOwners.Location first, PrintedSlurOwners.Location last,
            float gap, int side, int trim) {
        float cropGap = (float) Math.ceil(gap * 2) * .5f;
        for (int level : CORE_LEVELS) {
            int[] cutoff = {level};
            var original = read(raw, width, height, track, first, last, cropGap, side, cutoff, trim);
            if (original.size() != 1 || original.get(0).error() > .057f) continue;
            var prepared = read(gray, width, height, track, first, last, cropGap, side, cutoff, trim);
            if (prepared.size() != 1 || prepared.get(0).error() > .057f) continue;
            var a = original.get(0).bow();
            var b = prepared.get(0).bow();
            if (singleCore(a, b, gap)) return a;
        }
        return null;
    }

    private static boolean singleCore(PrintedSlurContours.Bow a, PrintedSlurContours.Bow b, float gap) {
        if (a.above() != b.above() || Math.abs(a.start().x() - b.start().x()) > gap * .40f
                || Math.abs(a.end().x() - b.end().x()) > gap * .40f
                || Math.abs(a.start().y() - b.start().y()) > gap * .49f
                || Math.abs(a.end().y() - b.end().y()) > gap * .49f) return false;
        int left = Math.max(a.start().x(), b.start().x()), right = Math.min(a.end().x(), b.end().x());
        if (right - left < gap * 1.5f) return false;
        for (int i = 2; i <= 6; i++) {
            int x = left + (right - left) * i / 8;
            if (Math.abs(yAt(a, x) - yAt(b, x)) > gap * .13f) return false;
        }
        return true;
    }

    private static boolean chordAtFirst(List<? extends PrintedSlurOwners.Location> heads,
            int index, StaffPitchTrack track) {
        var a = heads.get(index);
        float gap = track.at(a.x())[1];
        for (int j = Math.max(0, index - 1); j < Math.min(heads.size(), index + 2); j++) {
            if (j == index) continue;
            var b = heads.get(j);
            if (a.staffIndex() == b.staffIndex() && a.staffCount() == b.staffCount()
                    && Math.abs(a.x() - b.x()) <= gap * .28f && Math.abs(a.y() - b.y()) >= gap * 1.55f)
                return true;
        }
        return false;
    }

    /** A bright staff crossing can join a wide chord bow to a rule at the ordinary thresholds. */
    private static PrintedSlurContours.Bow agreeChordCore(byte[] raw, byte[] gray, int width, int height,
            StaffPitchTrack track, PrintedSlurOwners.Location first, PrintedSlurOwners.Location last,
            float gap, int side) {
        var a = read(raw, width, height, track, first, last, gap, side, CHORD_LEVELS, CHORD_SPLIT_COLUMN);
        if (a.size() != 1 || a.get(0).error() > .065f) return null;
        var b = read(gray, width, height, track, first, last, gap, side, CHORD_LEVELS, CHORD_SPLIT_COLUMN);
        if (b.size() != 1 || b.get(0).error() > .065f || !matches(a.get(0), b.get(0), gap)) return null;
        return b.get(0).bow();
    }

    /** A sloped tip can span tall columns or touch an independently drawn staff rule. */
    private static PrintedSlurContours.Bow agreeShoulders(byte[] raw, byte[] gray, int width, int height,
            StaffPitchTrack track, PrintedSlurOwners.Location first, PrintedSlurOwners.Location last,
            float gap, int side, boolean gracePair, int[] levels) {
        if (last.x() - first.x() > gap * 4.2f
                || !gracePair && Math.abs(first.y() - last.y()) < gap * .80f) return null;
        int trim = gracePair ? 6 : 3;
        var a = read(raw, width, height, track, first, last, gap, side, levels, trim);
        if (a.isEmpty()) return null;
        var b = read(gray, width, height, track, first, last, gap, side, levels, trim);
        Stroke found = null;
        for (var stroke : b) {
            if (stroke.error() > .057f || a.stream().noneMatch(other ->
                    other.error() <= .057f && matches(other, stroke, gap))) continue;
            if (found != null && !sameStroke(found.bow(), stroke.bow(), gap)) return null;
            if (found == null || stroke.error() < found.error()) found = stroke;
        }
        return found == null ? null : found.bow();
    }

    private static List<Stroke> read(byte[] gray, int width, int height, StaffPitchTrack track,
            PrintedSlurOwners.Location first, PrintedSlurOwners.Location last, float gap, int side,
            int[] levels, int omittedLimit) {
        float x0 = first.x(), y0 = first.y(), x1 = last.x(), y1 = last.y();
        float hi = Math.min(y0, y1), lo = Math.max(y0, y1);
        int l = Math.max(0, Math.round(x0 - .85f * gap)), r = Math.min(width - 1, Math.round(x1 + .85f * gap));
        int t = Math.max(0, Math.round(side < 0 ? hi - 4 * gap : hi + .12f * gap));
        int b = Math.min(height - 1, Math.round(side < 0 ? lo - .12f * gap : lo + 4 * gap));
        if (r - l < 12 || b <= t || r - l > 340 || b - t > 195) return List.of();
        var found = new ArrayList<Stroke>();
        var batch = RawNumeralComponents.batchLongWindow(gray, width, height, l, t, r, b, levels);
        for (int threshold : levels) {
            var columns = batch == null
                    ? phrasePixels(RawNumeralComponents.captureLongWindow(gray, width, height, l, t, r, b,
                            threshold), width, height, l, t, r, b, x0, x1, gap, omittedLimit)
                    : phraseRuns(batch.takeNext(), height, l, t, r, b, x0, x1, gap, omittedLimit);
            for (var column : columns) {
                int[] min = column.min(), max = column.max(), count = column.count();
                int span = min.length;
                var cols = new ArrayList<PrintedSlurContours.ForeignRun>(span);
                int interruptions = 0;
                for (int x = 0; x < span; x++) {
                    boolean thick = count[x] == 0 || count[x] > .62f * gap;
                    boolean split = max[x] - min[x] + 1 != count[x];
                    if (omittedLimit > 1 && (thick || split)) {
                        if (++interruptions > omittedLimit) break;
                        continue;
                    }
                    if (thick) break;
                    if (split) {
                        if (++interruptions > (omittedLimit == 1 ? 1 : 2)) break;
                        if (omittedLimit == 1 && x > 0 && x + 1 < span) continue;
                    }
                    cols.add(new PrintedSlurContours.ForeignRun(column.left() + x,
                            List.of(new PrintedSlurContours.RawBand(min[x], max[x]))));
                }
                int omitted = omittedLimit > 0 ? interruptions : 0;
                if (omitted > omittedLimit || cols.size() + omitted != span
                        || omittedLimit > 1 && cols.size() < span * .88f) continue;
                var bow = PrintedSlurContours.fitPixelCells(cols, track);
                if (bow == null || bow.above() != (side < 0)) continue;
                float startClear = side * (bow.start().y() - y0) / gap;
                float endClear = side * (bow.end().y() - y1) / gap;
                if (Math.min(startClear, endClear) < .15f || Math.max(startClear, endClear) > 2.65f)
                    continue;
                var stroke = new Stroke(bow, bow.rmsInGaps());
                boolean duplicate = false;
                for (int i = 0; i < found.size(); i++) {
                    var prior = found.get(i);
                    if (sameStroke(prior.bow(), stroke.bow(), gap)) {
                        if (stroke.error() < prior.error()) found.set(i, stroke);
                        duplicate = true;
                        break;
                    }
                }
                if (!duplicate) {
                    found.add(stroke);
                    if (found.size() >= LIMIT) return List.of();
                }
            }
        }
        return found;
    }


    private record Columns(int left, int[] min, int[] max, int[] count) {}

    private static boolean acceptColumns(int left, int top, int right, int bottom,
            int l, int t, int r, int b, float x0, float x1, float gap, int omittedLimit) {
        return !(right - left + 1 < Math.max(12, 1.23f * gap)
                || left == l || right == r || top == t || bottom == b
                || Math.abs(left - x0) > (omittedLimit > 1 ? .92f : .72f) * gap
                || Math.abs(right - x1) > .72f * gap);
    }

    private static List<Columns> phrasePixels(RawNumeralComponents components, int width, int height,
            int l, int t, int r, int b, float x0, float x1, float gap, int omittedLimit) {
        var result = new ArrayList<Columns>();
        for (var c : components.components()) {
            if (!acceptColumns(c.left, c.top, c.right, c.bottom, l, t, r, b, x0, x1, gap, omittedLimit))
                continue;
            int span = c.right - c.left + 1;
            int[] min = new int[span], max = new int[span], count = new int[span];
            Arrays.fill(min, height);
            for (int i = 0; i < c.size(); i++) {
                int pixel = c.pixel(i), x = pixel % width - c.left, y = pixel / width;
                min[x] = Math.min(min[x], y);
                max[x] = Math.max(max[x], y);
                count[x]++;
            }
            result.add(new Columns(c.left, min, max, count));
        }
        return result;
    }

    /** Phrase fitting uses unordered per-column totals, so each horizontal run can be visited once. */
    private static List<Columns> phraseRuns(java.util.BitSet pending, int height,
            int l, int t, int r, int b, float x0, float x1, float gap, int omittedLimit) {
        if (pending == null) return List.of();
        var result = new ArrayList<Columns>();
        int width = r - l + 1, cells = width * (b - t + 1);
        var queue = new SpanQueue(pending, width, cells);
        for (int seed = pending.nextSetBit(0); seed >= 0; seed = pending.nextSetBit(seed + 1)) {
            queue.size = 0;
            queue.take(seed);
            int left = width, right = -1, top = cells, bottom = -1;
            for (int head = 0; head < queue.size; head++) {
                long span = queue.spans[head];
                int start = (int) (span >>> 32), end = (int) span;
                int row = start - start % width;
                int localLeft = start - row, localEnd = end - row;
                left = Math.min(left, localLeft);
                right = Math.max(right, localEnd - 1);
                top = Math.min(top, row);
                bottom = Math.max(bottom, row);
                int from = Math.max(0, localLeft - 1), to = Math.min(width, localEnd + 1);
                if (row > 0) queue.neighbors(row - width + from, row - width + to);
                if (row + width < cells) queue.neighbors(row + width + from, row + width + to);
            }
            if (!acceptColumns(l + left, t + top / width, l + right, t + bottom / width,
                    l, t, r, b, x0, x1, gap, omittedLimit)) continue;
            int spanWidth = right - left + 1;
            int[] min = new int[spanWidth], max = new int[spanWidth], count = new int[spanWidth];
            Arrays.fill(min, height);
            for (int i = 0; i < queue.size; i++) {
                long span = queue.spans[i];
                int start = (int) (span >>> 32), end = (int) span;
                int row = start / width, rowStart = row * width + left;
                int y = t + row;
                for (int x = start - rowStart, limit = end - rowStart; x < limit; x++) {
                    min[x] = Math.min(min[x], y);
                    max[x] = Math.max(max[x], y);
                    count[x]++;
                }
            }
            result.add(new Columns(l + left, min, max, count));
        }
        return result;
    }

    private static final class SpanQueue {
        final java.util.BitSet pending;
        final int width, capacity;
        long[] spans;
        int size;

        SpanQueue(java.util.BitSet pending, int width, int capacity) {
            this.pending = pending;
            this.width = width;
            this.capacity = capacity;
            spans = new long[Math.min(32, capacity)];
        }

        int take(int seed) {
            int row = seed - seed % width;
            int start = Math.max(row, pending.previousClearBit(seed - 1) + 1);
            int end = Math.min(row + width, pending.nextClearBit(seed + 1));
            pending.clear(start, end);
            if (size == spans.length) spans = Arrays.copyOf(spans, Math.min(capacity, size * 2));
            spans[size++] = ((long) start << 32) | end;
            return end;
        }

        void neighbors(int from, int end) {
            int seed = pending.nextSetBit(from);
            while (seed >= 0 && seed < end) seed = pending.nextSetBit(take(seed));
        }
    }

    /** Different intensity cuts can trim tips of the same trace. Compare their common ink. */
    private static boolean sameStroke(PrintedSlurContours.Bow a, PrintedSlurContours.Bow b, float gap) {
        if (a.above() != b.above()
                || Math.abs(a.start().x() - b.start().x()) > gap * .52f
                || Math.abs(a.end().x() - b.end().x()) > gap * .52f
                || Math.abs(a.start().y() - b.start().y()) > gap * .52f
                || Math.abs(a.end().y() - b.end().y()) > gap * .52f) return false;
        int left = Math.max(a.start().x(), b.start().x());
        int right = Math.min(a.end().x(), b.end().x());
        if (right - left < gap) return false;
        for (int fraction = 1; fraction <= 3; fraction++) {
            int x = left + (right - left) * fraction / 4;
            if (Math.abs(yAt(a, x) - yAt(b, x)) > gap * .30f) return false;
        }
        return true;
    }

    private static float yAt(PrintedSlurContours.Bow bow, int x) {
        var points = bow.points();
        for (int i = 1; i < points.size(); i++) {
            var right = points.get(i);
            if (right.x() < x) continue;
            var left = points.get(i - 1);
            return right.x() == left.x() ? right.y()
                    : left.y() + (right.y() - left.y()) * (x - left.x()) / (right.x() - left.x());
        }
        return bow.end().y();
    }

    private static boolean matches(Stroke a, Stroke b, float gap) {
        // A quadratic and an ellipse can fit the same printed stroke with different bend values.
        return tipsAgree(a.bow(), b.bow(), gap) && centerlinesAgree(a.bow(), b.bow(), gap);
    }

    private static boolean ordinaryMatch(Stroke a, Stroke b, float gap) {
        return tipsAgree(a.bow(), b.bow(), gap)
                && Math.abs(a.bow().bendInGaps() - b.bow().bendInGaps()) <= .20f;
    }

    private static boolean tipsAgree(PrintedSlurContours.Bow a, PrintedSlurContours.Bow b, float gap) {
        return a.above() == b.above()
                && Math.abs(a.start().x() - b.start().x()) <= gap * .34f
                && Math.abs(a.end().x() - b.end().x()) <= gap * .34f
                && Math.abs(a.start().y() - b.start().y()) <= gap * .32f
                && Math.abs(a.end().y() - b.end().y()) <= gap * .32f;
    }

    private static boolean centerlinesAgree(PrintedSlurContours.Bow a, PrintedSlurContours.Bow b, float gap) {
        int left = Math.max(a.start().x(), b.start().x());
        int right = Math.min(a.end().x(), b.end().x());
        if (right - left < gap) return false;
        for (int n = 1; n < 8; n++) {
            int x = left + (right - left) * n / 8;
            if (Math.abs(yAt(a, x) - yAt(b, x)) > gap * .20f) return false;
        }
        return true;
    }

}
