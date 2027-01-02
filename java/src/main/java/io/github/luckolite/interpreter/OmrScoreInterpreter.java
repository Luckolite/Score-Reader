// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Entry points and shared observations for interpreting one page of labeled staff and notehead pixels. */
final class OmrScoreInterpreter {
    /** Key-signature order is shared only after an inherited accidental needs it. */
    static final class TieKeyOrder {
        static final int[] SHARPS = {3, 0, 4, 1, 5, 2, 6};
        static final int[] FLATS = {6, 2, 5, 1, 4, 0, 3};
    }

    private OmrScoreInterpreter() {}

    static List<PlayingTechniqueDetector.Staff> techniqueStaffs(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures) {
        return techniqueStaffs(labels, gray, width, height, measures, List.of());
    }

    static List<PlayingTechniqueDetector.Staff> techniqueStaffs(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures,
            List<MeasureRegion> rejectedLedgerRows) {
        List<Staff> staffs = PrintedStaffDiscovery.findStaffs(labels, gray, width, height, measures);
        PrintedStaffDiscovery.removeRejectedLedgerStaffs(staffs, rejectedLedgerRows, measures, height);
        return techniqueGeometry(staffs);
    }

    static List<PlayingTechniqueDetector.Staff> techniqueGeometry(List<Staff> staffs) {
        List<PlayingTechniqueDetector.Staff> result = new ArrayList<>();
        for (Staff staff : staffs)
            result.add(
                    new PlayingTechniqueDetector.Staff(
                            staff.top, staff.bottom, staff.gap, staff.index, staff.count));
        return result;
    }

    static List<ScoreNoteEvent> extract(
            byte[] labels, int width, int height, List<MeasureRegion> measures) {
        return extract(labels, null, width, height, measures);
    }

    static List<ScoreNoteEvent> extract(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures) {
        return analyze(labels, gray, width, height, measures).notes();
    }

    static Analysis analyzeSingleStaffJoin(
            byte[] labels, byte[] gray, int width, int height, MeasureRegion bar, byte[] annotationGray) {
        var measures = List.of(bar);
        var staffs = PrintedStaffDiscovery.findStaffs(labels, gray, width, height, measures);
        if (BeamedFlatBarline.multipleStaves(techniqueGeometry(staffs), bar, height))
            return new Analysis(List.of(), List.of());
        return PageNoteAnalysis.analyzeDetectedStaffs(labels, gray, width, height, measures, annotationGray,
                new RawCourtesyBudget(64_000_000L, 16L * 1024 * 1024), List.of(), staffs, null);
    }

    static Analysis analyze(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures) {
        return analyze(labels, gray, width, height, measures,
                new RawCourtesyBudget(64_000_000L, 16L * 1024 * 1024));
    }

    static Analysis analyze(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures,
            byte[] annotationGray) {
        return analyze(
                labels,
                gray,
                width,
                height,
                measures,
                annotationGray,
                new RawCourtesyBudget(64_000_000L, 16L * 1024 * 1024));
    }

    static Analysis analyze(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures,
            byte[] annotationGray, List<MeasureRegion> rejectedLedgerRows) {
        return analyze(labels, gray, width, height, measures, annotationGray,
                new RawCourtesyBudget(64_000_000L, 16L * 1024 * 1024), rejectedLedgerRows);
    }

    record Analysis(
            List<ScoreNoteEvent> notes,
            List<ScoreKeyChange> keyChanges,
            List<ScoreRestEvent> rests,
            ScoreTremoloSource tremoloSource,
            ScoreClockProducerSource clockProducerSource,
            ScoreClockContextSource clockContextSource) {

        Analysis(
                List<ScoreNoteEvent> notes,
                List<ScoreKeyChange> keys,
                List<ScoreRestEvent> rests,
                ScoreTremoloSource tremolo,
                ScoreClockProducerSource producer) {
            this(
                    notes,
                    keys,
                    rests,
                    tremolo,
                    producer,
                    ScoreClockContextSource.unavailable(
                            notes == null ? 0 : notes.size(),
                            java.util.stream.Stream.concat(
                                                    notes == null
                                                            ? java.util.stream.Stream.empty()
                                                            : notes.stream()
                                                                    .map(
                                                                            ScoreNoteEvent
                                                                                    ::measureIndex),
                                                    rests == null
                                                            ? java.util.stream.Stream.empty()
                                                            : rests.stream()
                                                                    .map(
                                                                            ScoreRestEvent
                                                                                    ::measureIndex))
                                            .mapToInt(Integer::intValue)
                                            .max()
                                            .orElse(-1)
                                    + 1,
                            rests == null ? 0 : rests.size()));
        }

        Analysis(
                List<ScoreNoteEvent> notes,
                List<ScoreKeyChange> keys,
                List<ScoreRestEvent> rests,
                ScoreTremoloSource source) {
            this(
                    notes,
                    keys,
                    rests,
                    source,
                    ScoreClockProducerSource.unavailable(notes == null ? 0 : notes.size()));
        }

        Analysis(
                List<ScoreNoteEvent> notes, List<ScoreKeyChange> keys, List<ScoreRestEvent> rests) {
            this(notes, keys, rests, ScoreTremoloSource.empty(notes == null ? 0 : notes.size()));
        }

        Analysis(List<ScoreNoteEvent> notes, List<ScoreKeyChange> keyChanges) {
            this(notes, keyChanges, List.of());
        }

        Analysis {
            notes = notes == null ? List.of() : List.copyOf(notes);
            keyChanges = keyChanges == null ? List.of() : List.copyOf(keyChanges);
            rests = rests == null ? List.of() : List.copyOf(rests);
            java.util.Objects.requireNonNull(clockContextSource)
                    .validateCounts(notes.size(), clockContextSource.measureCount(), rests.size());
            clockProducerSource =
                    clockProducerSource == null
                            ? ScoreClockProducerSource.unavailable(notes.size())
                            : clockProducerSource;
        }
    }

    record PageAnalysis(Analysis score, List<PlayingTechniqueDetector.Staff> physicalStaffs,
            List<MixedStaffBrace.SystemPair> tieBraces) {}

    interface DecodePreview {
        void staffs(List<PlayingTechniqueDetector.Staff> staffs);
        void notehead(int left, int top, int right, int bottom);
        void noteheadsScanned();
        void readingKeys();
        void keySignatures(List<ScoreKeyChange> keys);
    }

    // SheetInterpreter has already validated the page raster. Capture the unfiltered
    // staff lanes before pitch analysis removes rejected ledger rows or refines them.
    static PageAnalysis analyzePage(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures,
            byte[] annotationGray, List<MeasureRegion> rejectedLedgerRows) {
        return analyzePage(labels, gray, width, height, measures, annotationGray, rejectedLedgerRows, null);
    }

    static PageAnalysis analyzePage(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures,
            byte[] annotationGray, List<MeasureRegion> rejectedLedgerRows, DecodePreview preview) {
        return analyzePage(labels, gray, width, height, measures, annotationGray, rejectedLedgerRows, preview, List.of());
    }

    static PageAnalysis analyzePage(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures,
            byte[] annotationGray, List<MeasureRegion> rejectedLedgerRows, DecodePreview preview,
            List<SelectedMeasureOrigins.PhysicalMember> tracks) {
        return analyzePage(labels, gray, width, height, measures, annotationGray, rejectedLedgerRows,
                preview, tracks, List.of());
    }

    static PageAnalysis analyzePage(byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures, byte[] annotationGray, List<MeasureRegion> rejectedLedgerRows,
            DecodePreview preview, List<SelectedMeasureOrigins.PhysicalMember> tracks,

            List<SelectedMeasureOrigins.PhysicalMember> selectedFrames) {
        return analyzePage(labels,gray,width,height,measures,annotationGray,rejectedLedgerRows,preview,
                tracks,selectedFrames,List.of());
    }

    static PageAnalysis analyzePage(byte[] labels, byte[] gray, int width, int height,
            List<MeasureRegion> measures, byte[] annotationGray, List<MeasureRegion> rejectedLedgerRows,
            DecodePreview preview, List<SelectedMeasureOrigins.PhysicalMember> tracks,
            List<SelectedMeasureOrigins.PhysicalMember> selectedFrames,
            List<List<SelectedMeasureOrigins.PhysicalMember>> resolvedSystems) {
        var staffs = PrintedStaffDiscovery.findStaffs(labels, gray, width, height, measures);
        PrintedStaffDiscovery.resolveCurvedStaffAliases(staffs, measures, annotationGray, width, height);
        RepeatedStaffPairs.resolveFragments(staffs, resolvedSystems);
        PhysicalStaffOwnership.rejectUnprintedPairAliases(staffs, resolvedSystems, annotationGray, gray, width, height);
        if (!PhysicalStaffOwnership.useResolvedSystems(staffs,resolvedSystems,annotationGray,gray,width,height)) {
            staffs = PrintedStaffDiscovery.reconcilePhysicalTracks(staffs, tracks, measures, annotationGray, width, height);
            if (!PhysicalStaffOwnership.useResolvedSystems(staffs, resolvedSystems, annotationGray, gray, width, height))
                PhysicalStaffOwnership.recoverLocalSingletonOwnership(staffs, resolvedSystems, annotationGray, gray, width, height);
        }
        RegionalPitchFrames.bindRegionalPitchFrames(staffs, resolvedSystems, width, annotationGray, gray);
        RegionalPitchFrames.bindBowedOpening(staffs, tracks);
        var physicalStaffs = techniqueGeometry(staffs);
        if (preview != null) preview.staffs(List.copyOf(physicalStaffs));
        var tieBraces = selectedFrames.isEmpty() ? List.<MixedStaffBrace.SystemPair>of()
                : MixedStaffBrace.prove(selectedFrames, physicalStaffs, measures, annotationGray, gray, width, height);
        var score = measures.isEmpty() ? new Analysis(List.of(), List.of())
                : PageNoteAnalysis.analyzeDetectedStaffs(labels, gray, width, height, measures, annotationGray,
                        new RawCourtesyBudget(64_000_000L, 16L * 1024 * 1024), rejectedLedgerRows, staffs, preview, tieBraces);
        return new PageAnalysis(score, physicalStaffs, tieBraces);
    }

    private static Analysis analyze(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures,
            RawCourtesyBudget rawCourtesy) {
        return analyze(labels, gray, width, height, measures, gray, rawCourtesy);
    }

    private static Analysis analyze(
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            List<MeasureRegion> measures,
            byte[] annotationGray,
            RawCourtesyBudget rawCourtesy) {
        return analyze(labels, gray, width, height, measures, annotationGray, rawCourtesy, List.of());
    }

    private static Analysis analyze(
            byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures,
            byte[] annotationGray, RawCourtesyBudget rawCourtesy, List<MeasureRegion> rejectedLedgerRows) {
        if (labels == null
                || labels.length != width * height
                || width <= 0
                || height <= 0
                || measures == null
                || measures.isEmpty()) return new Analysis(List.of(), List.of());
        return PageNoteAnalysis.analyzeDetectedStaffs(labels, gray, width, height, measures, annotationGray, rawCourtesy,
                rejectedLedgerRows, PrintedStaffDiscovery.findStaffs(labels, gray, width, height, measures), null);
    }

    /** Two pitches may both see a bow on one side. Assign only the shared ink,
     * never suppress a second bow merely because a chord has another tie. */
    record BoundaryArc(int index, int bit, DetectedNote note, SystemTieInk ink) {
        boolean ownsSharedInk(BoundaryArc other) {
            if (bit != other.bit || index == other.index) return false;
            var e = note.event;
            var f = other.note.event;
            if (e.measureIndex() != f.measureIndex() || e.staffIndex() != f.staffIndex()
                    || e.staffCount() != f.staffCount() || e.staffStep() == f.staffStep()
                    || Math.abs(e.positionInMeasure() - f.positionInMeasure()) > .018f) return false;
            boolean outgoing = bit >= 4;
            float gap = Math.min(note.staffGap, other.note.staffGap);
            float here = Math.abs(ink.nearY(outgoing) - note.head.centerY);
            float there = Math.abs(other.ink.nearY(outgoing) - other.note.head.centerY);
            return here <= .55f * gap && there - here >= .4f * gap && ink.overlaps(other.ink);
        }
    }

    record SplitHeader(List<Component> signs, Component terminalFlat) {}

    record OpeningCommonTime(Staff staff, int left, int right) {}

    /**
     * A small head prediction can cover just one corner of a repeated meter digit. Require two tall
     * matching printed glyphs after a full barline, with no upper note prediction or attached stem
     * extending beyond the staff.
     */

    /**
     * Two enclosed counters in an inline 8, immediately after a complete barline, cannot be the two
     * attacks that a semantic notehead mask may suggest.
     */
    /** Shares exact page geometry across the candidate counted-rest measures. */
    static final class RestLedgerEvidence {
        private final byte[] labels, gray;
        private final int width, height;
        private final List<MeasureRegion> measures;
        private final List<Component> heads;
        private List<Staff> staffs;
        private final IdentityHashMap<Component, Boolean> supported = new IdentityHashMap<>();

        RestLedgerEvidence(
                byte[] labels, byte[] gray, int width, int height, List<MeasureRegion> measures) {
            this.labels = labels;
            this.gray = gray;
            this.width = width;
            this.height = height;
            this.measures = measures;
            heads = ComponentExtraction.findComponents(labels, width, height, OmrMeasurePostProcessor.NOTEHEAD);
        }

        int unsupportedHeads(
                MeasureRegion parent,
                MeasureRegion noteRegion,
                MeasureNumberReconciler.NumberToken countGlyph, boolean provedCappedRest) {
            int ignored = 0;
            for (Component head : heads) {
                // The count glyph already has its own exemption; never subtract it twice.
                if (countGlyph != null
                        && head.maxX >= Math.round(countGlyph.left() * width)
                        && head.minX <= Math.round(countGlyph.right() * width)
                        && head.maxY >= Math.round(countGlyph.top() * height)
                        && head.minY <= Math.round(countGlyph.bottom() * height)) continue;
                if (head.minX < noteRegion.left() * width
                        || head.maxX > noteRegion.right() * width
                        || head.minY < noteRegion.top() * height
                        || head.maxY > noteRegion.bottom() * height) continue;
                if (head.maxY >= parent.top() * height && head.minY <= parent.bottom() * height)
                    continue;
                if (staffs == null) staffs = PrintedStaffDiscovery.findStaffs(labels, gray, width, height, measures);
                if (staffs.isEmpty()) return 0;
                if (!supported.computeIfAbsent(head, this::hasStaffSupport)
                        || provedCappedRest && belongsToDifferentStaff(head, parent))
                    ignored += head.area;
            }
            return ignored;
        }

        // A nearby system can extend past its last detected measure rectangle.
        private boolean belongsToDifferentStaff(Component head, MeasureRegion parent) {
            boolean parentStaffFound = false;
            boolean neighboringStaffOwnsHead = false;
            for (var staff : staffs) {
                float center = (staff.top + staff.bottom) * .5f / height;
                boolean inParent = center >= parent.top() && center <= parent.bottom();
                if (inParent) {
                    parentStaffFound = true;
                    if (hasStaffSupport(head, staff)) return false;
                } else if (!neighboringStaffOwnsHead && hasStaffSupport(head, staff)) {
                    neighboringStaffOwnsHead = true;
                }
            }
            return parentStaffFound && neighboringStaffOwnsHead;
        }

        private boolean hasStaffSupport(Component head) {
            // Any plausible physical staff or faint ledger support keeps the note veto.
            for (var staff : staffs)
                if (hasStaffSupport(head, staff)) return true;
            return false;
        }

        private boolean hasStaffSupport(Component head, Staff staff) {
            float[] frame = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, staff, head);
            var physical = new Staff(frame[0] - 4 * frame[1], frame[0], frame[1]);
            physical.printedPhase = true;
            return head.centerY >= physical.top - physical.gap * 1.8f
                            && head.centerY <= physical.bottom + physical.gap * 1.8f
                    || CrossedChordRecovery.hasHeadLedgerSupport(labels, gray, width, height, head, physical, true, staffs);
        }
    }

    record DyadShaft(int x, float lean) {}

    // The global staff can be several spaces away at a warped edge. Keep
    // the measured rest frame local to the two proved glyphs and their dyad.
    record DyadRestPlacement(ScoreRestEvent opening, ScoreRestEvent tail, float x, float middle,
            float slope, float gap, float left, float width) {
        boolean sharesVoice(ScoreRestEvent rest, int height, int direction) {
            if (rest != opening && rest != tail) return false;
            float dx = left + rest.positionInMeasure() * width - x;
            return WrittenRestAttackOwnership.restSharesStemVoice(
                    rest.pageY() * height, middle + slope * dx, gap, direction);
        }
    }

    record InclinedRailPoint(int x, float y) {}

    record ClefGlyph(float x, int clef) {}

    record BassHeaderSharps(float clefX, float firstX, float secondX, float gap) {}

    record InlineSharpVote(Staff staff, float boundary, float firstHead,
            List<SignatureGlyph> run, Map<AccidentalCandidate, Float> owners) {}

    record RepeatedSharp(int measure, Staff staff, float x) {}

    /** Complete end-of-system courtesy signatures apply at the next row. */
    record CourtesyEnding(Staff staff, int lastMeasure, float boundary) {}

    /** Deferred until the sequential accepted prior key is available. */
    record NaturalCancellation(
            List<Integer> pitchClasses, int staffIndex, int staffCount, boolean qualified) {
        NaturalCancellation {
            pitchClasses = List.copyOf(pitchClasses);
        }

        boolean cancels(Integer prior) {
            if (!qualified
                    || prior == null
                    || prior == 0
                    || Math.abs(prior) > 7
                    || pitchClasses.size() != Math.abs(prior)) return false;
            int seen = 0, expected = 0;
            int[] order = prior > 0 ? TieKeyOrder.SHARPS : TieKeyOrder.FLATS;
            for (int i = 0; i < Math.abs(prior); i++) expected |= 1 << order[i];
            for (int pitch : pitchClasses) {
                if (pitch < 0 || pitch > 6 || (seen & (1 << pitch)) != 0) return false;
                seen |= 1 << pitch;
            }
            return seen == expected;
        }
    }

    record KeyVote(int fifths, NaturalCancellation cancellation) {
        static KeyVote signature(int fifths) {
            return new KeyVote(fifths, null);
        }

        static KeyVote cancellation(NaturalCancellation evidence) {
            return new KeyVote(0, evidence);
        }

        Integer resolve(Integer prior) {
            return cancellation == null
                    ? Integer.valueOf(fifths)
                    : cancellation.cancels(prior) ? Integer.valueOf(0) : null;
        }
    }

    /** Charged upper work/allocation accounting for ONLY the new optional raw path. */
    static final class RawCourtesyBudget {
        final long workLimit, byteLimit;
        long workUsed, bytesUsed;
        boolean exhausted;

        RawCourtesyBudget(long workLimit, long byteLimit) {
            if (workLimit < 0 || byteLimit < 0)
                throw new IllegalArgumentException("Negative budget");
            this.workLimit = workLimit;
            this.byteLimit = byteLimit;
        }

        static RawCourtesyBudget unavailable() {
            return new RawCourtesyBudget(0, 0);
        }

        boolean prepay(long work, long bytes) {
            if (work < 0 || bytes < 0) throw new IllegalArgumentException("Negative charge");
            if (exhausted || work > workLimit - workUsed || bytes > byteLimit - bytesUsed) {
                exhausted = true;
                return false;
            }
            workUsed += work;
            bytesUsed += bytes;
            return true;
        }
    }

    /** The private mask is produced once by exact-component retention and never escapes. */
    record CourtesyNaturalBody(
            Component component,
            byte[] ink,
            int width,
            int left,
            int top,
            byte[] heads,
            float pitchY) {
        // A model island belongs to the complete raw glyph only if the WHOLE
        // island is contained by that body and intersects its retained literal ink.
        // The one-pixel exterior proves the island was not clipped by this crop.
        CourtesyNaturalBody withHeadOwnership(byte[] labels, int pageWidth, int pageHeight) {
            int x0 = Math.max(0, component.minX - 1), y0 = Math.max(0, component.minY - 1);
            int x1 = Math.min(pageWidth - 1, component.maxX + 1);
            int y1 = Math.min(pageHeight - 1, component.maxY + 1);
            int w = x1 - x0 + 1, h = y1 - y0 + 1;
            boolean[] seen = new boolean[w * h];
            int[] queue = new int[w * h];
            byte[] owned = new byte[ink.length];
            for (int at = 0; at < seen.length; at++) {
                if (seen[at]
                        || labels[(y0 + at / w) * pageWidth + x0 + at % w]
                                != OmrMeasurePostProcessor.NOTEHEAD) continue;
                int count = 1;
                queue[0] = at;
                seen[at] = true;
                boolean contained = true, overlap = false;
                for (int i = 0; i < count; i++) {
                    int local = queue[i], x = local % w, y = local / w;
                    int gx = x0 + x, gy = y0 + y;
                    if (gx < component.minX
                            || gx > component.maxX
                            || gy < component.minY
                            || gy > component.maxY) contained = false;
                    if (owns(gx, gy)) overlap = true;
                    for (int yy = Math.max(0, y - 1); yy <= Math.min(h - 1, y + 1); yy++)
                        for (int xx = Math.max(0, x - 1); xx <= Math.min(w - 1, x + 1); xx++) {
                            int next = yy * w + xx;
                            if (!seen[next]
                                    && labels[(y0 + yy) * pageWidth + x0 + xx]
                                            == OmrMeasurePostProcessor.NOTEHEAD) {
                                seen[next] = true;
                                queue[count++] = next;
                            }
                        }
                }
                if (contained && overlap)
                    for (int i = 0; i < count; i++) {
                        int local = queue[i], gx = x0 + local % w, gy = y0 + local / w;
                        owned[(gy - top) * width + gx - left] = 1;
                    }
            }
            return new CourtesyNaturalBody(component, ink, width, left, top, owned, pitchY);
        }

        boolean ownsSeed(
                AccidentalCandidate seed, byte[] labels, int pageWidth, RawCourtesyBudget budget) {
            Component c = seed.component;
            if (c.minX < component.minX
                    || c.maxX > component.maxX
                    || c.minY < component.minY
                    || c.maxY > component.maxY) return false;
            long area = (long) (c.maxX - c.minX + 1) * (c.maxY - c.minY + 1);
            if (budget == null || !budget.prepay(8 * area + 32, 0)) return false;
            for (int y = c.minY; y <= c.maxY; y++)
                for (int x = c.minX; x <= c.maxX; x++)
                    if (seed.matches(labels[y * pageWidth + x]) && owns(x, y)) return true;
            return false;
        }

        boolean ownsHead(int x, int y) {
            int xx = x - left, yy = y - top;
            return xx >= 0
                    && xx < width
                    && yy >= 0
                    && yy < ink.length / width
                    && heads != null
                    && heads[yy * width + xx] != 0;
        }

        boolean owns(int x, int y) {
            int xx = x - left, yy = y - top;
            return xx >= 0
                    && xx < width
                    && yy >= 0
                    && yy < ink.length / width
                    && ink[yy * width + xx] != 0;
        }
    }

    record SharpBars(List<Component> fragments, java.util.Set<Component> owners, List<Component> solo) {
        boolean owns(Component head, float gap) {
            for (var sharp : solo) {
                float dx = head.centerX - sharp.centerX;
                if (dx >= 1.2f * gap && dx <= 1.95f * gap && Math.abs(head.centerY - sharp.centerY) < .3f * gap)
                    return true;
            }
            return owners.contains(head);
        }
    }

    record LocalFlatColumn(int staff, int steps, float first, float second, float head, float gap,
            boolean interlocked, Component low, Component lowFlat, Component high, Component highFlat) {
        void assignTo(Map<Component, Component> owners) {
            owners.put(low, lowFlat);
            owners.put(high, highFlat);
        }

        boolean contradicts(LocalFlatColumn other) {
            return aligns(other) && steps != other.steps;
        }

        boolean sharedChord(LocalFlatColumn other) {
            return interlocked && steps == 3 && aligns(other) && other.interlocked && other.steps == 3;
        }

        boolean aligns(LocalFlatColumn other) {
            if (other == null || other.staff == staff || Math.abs(gap - other.gap) > gap * .10f) return false;
            float tolerance = Math.min(gap, other.gap) * .18f;
            return Math.abs(first - other.first) <= tolerance
                    && Math.abs(second - other.second) <= tolerance && Math.abs(head - other.head) <= tolerance;
        }
    }

    record CompactSecondTriad(List<Component> heads, int stemDirection) {}

    record TailChordAttack(int beams, float x) {}

    record LinkedThird(Component parent, int[] axis) {}

    // Opposed voices can put an upper head left of a shaft and a lower one right.
    // A single duration for the connected mask would erase one voice's rhythm.
    record OpposedSecond(Component upper, Component open) {
        ScoreNoteEvent assign(ScoreNoteEvent event, Component body) {
            return event.withBeamAndStem(0, body == upper ? 1 : -1,
                    body == open ? ScoreNoteEvent.DURATION_HALF : ScoreNoteEvent.DURATION_QUARTER);
        }
    }

    record StemmedPair(List<Component> heads, int stem) {}

    record RestLead(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {}

    // The classifier can split a rest at a staff rule. A solitary bulb is
    // evidence for later rest recovery, so start only from a separated tail.
    record RestCrossing(int x, int y, int gap) {
        boolean coversBulb(float cx, float cy) {
            return coversBulb(cx, cy, x, y, gap);
        }

        static boolean coversBulb(float cx, float cy, int x, int y, int gap) {
            return Math.abs(cx - x) <= .34f * gap && y - cy >= .25f * gap && y - cy <= .78f * gap;
        }
    }

    /**
     * A displaced second shares a stem between two ovals. Its combined bounds are not one stemless
     * head: require ledger evidence for both actual tones.
     */
    record LongLowerLedgerTie(Component predecessor, UpperLedgerTie upperTie) {}

    /** A second arc needs its own centered ledger heads and cannot borrow the lower tie. */
    record UpperLedgerTie(Component first, Component last) {}

    /** Retain a full-size chord member in the space below two pale lower ledger rules. */
    record LedgerGrace(float x, int flags) {}

    record CrossedLedgerDyads(Staff staff, List<Component> notes) {}

    record BassLedgerQuarter(Component upperSource, Component lower, Component lowerSource) {}

    record DoubleRail(float first, float second) {}

    record HighBassLedger(Staff staff, int step, int quarterStemDirection,
            NoteArticulationDetector.LedgerRows ownedLedgers) {
        HighBassLedger(Staff staff, int step, int quarterStemDirection) {
            this(staff, step, quarterStemDirection, null);
        }

        HighBassLedger(Staff staff, int step) {
            this(staff, step, 0);
        }

        boolean isolatedQuarter() {
            return quarterStemDirection != 0;
        }
    }

    record ParallelRows(float top, float gap) {}

    record CompactGraceRail(float left, float right, int y, float gap) {}

    record BassBeamStrip(int top, int bottom) {}

    record CurvedExitHeads(List<Component> heads, List<CurvedExitInk.Mark> marks) {}

    record HollowChordBody(Component head, Component dot, int[] stem, float score) {}

    record OpeningBassFlagChord(Component lower, Component middle, Component upper) {}

    record OpeningBassFlagHead(float attackX, int step) {}

    record DisplacedLedgerHalf(Component lower, float ledger) {}

    static final class WrittenAccidentalChoice {
        private final int accidental;
        private final Object glyph, head;
        private final int glyphAlternatives, headAlternatives;
        private final boolean ambiguous;
        private final boolean naturalPrefix;
        private final boolean provedSharp;

        WrittenAccidentalChoice(
                int accidental,
                Object glyph,
                Object head,
                int glyphAlternatives,
                int headAlternatives,
                boolean ambiguous) {
            this(accidental, glyph, head, glyphAlternatives, headAlternatives, ambiguous, false);
        }

        WrittenAccidentalChoice(
                int accidental,
                Object glyph,
                Object head,
                int glyphAlternatives,
                int headAlternatives,
                boolean ambiguous,
                boolean naturalPrefix) {
            this(accidental, glyph, head, glyphAlternatives, headAlternatives, ambiguous, naturalPrefix, false);
        }

        WrittenAccidentalChoice(int accidental, Object glyph, Object head, int glyphAlternatives,
                int headAlternatives, boolean ambiguous, boolean naturalPrefix, boolean provedSharp) {
            this.accidental = accidental;
            this.glyph = glyph;
            this.head = head;
            this.glyphAlternatives = glyphAlternatives;
            this.headAlternatives = headAlternatives;
            this.ambiguous = ambiguous;
            this.naturalPrefix = naturalPrefix;
            this.provedSharp = provedSharp;
        }

        WrittenAccidentalChoice withAccidental(int value) {
            return new WrittenAccidentalChoice(value, glyph, head, glyphAlternatives, headAlternatives,
                    ambiguous, naturalPrefix && value == ScoreNoteEvent.ACCIDENTAL_SHARP);
        }

        WrittenAccidentalChoice withProvedSharp() {
            return new WrittenAccidentalChoice(ScoreNoteEvent.ACCIDENTAL_SHARP, glyph, head,
                    glyphAlternatives, headAlternatives, ambiguous, false, true);
        }

        boolean provedSharp() {
            return provedSharp;
        }

        boolean naturalPrefix() {
            return naturalPrefix;
        }

        int accidental() {
            return accidental;
        }

        Object glyph() {
            return glyph;
        }

        Object head() {
            return head;
        }

        int glyphAlternatives() {
            return glyphAlternatives;
        }

        int headAlternatives() {
            return headAlternatives;
        }

        boolean ambiguous() {
            return ambiguous;
        }
    }

    record RegisteredSign(int accidental, float pitch, boolean counter) {}

    record NaturalCorners(int left, int right, int top, int bottom) {}

    record MixedOctaveSign(int accidental, Component glyph) {}

    record AccidentalInk(
            byte[] labels, int width, int height, AccidentalCandidate candidate) {}

    record UpperLedgerLadder(List<Float> rows, int step) {}

    record SplitThirdFrame(float[] phase, RecoveredStaffHead owner) {}

    record RecoveredStaffHead(Staff staff, MeasureRegion measure, float[] phase) {}

    record RegionalRail(float x, float floor, float gap, float nominal) {}

    static final class RegionalPitchBudget {
        // Use the bounded reserve for each row's first two nine-position windows.
        // Further cache misses, or an exhausted reserve, draw from the shared pool.
        private static final int ROW_PROBES = 18;
        int sparseProbes = 96;
        private int shared = 1800 / 7;
        private int reserved = 1800 / 7;

        boolean claim(int rowSamples) {
            if (rowSamples < ROW_PROBES && reserved > 0) {
                reserved--;
                return true;
            }
            if (shared == 0) return false;
            shared--;
            return true;
        }
    }

    static final class RegionalPitchFrame {
        final SelectedMeasureOrigins.PhysicalMember physical;
        final RegionalPitchBudget budget;
        final java.util.Map<Integer, List<RegionalRail>> samples = new java.util.HashMap<>();

        RegionalPitchFrame(SelectedMeasureOrigins.PhysicalMember physical, RegionalPitchBudget budget) {
            this.physical = physical;
            this.budget = budget;
        }
    }

    record HeadFrames(float[] displacedPitch, float[] rhythm, boolean innerClosing, int lowerStep) {
        HeadFrames(float[] displacedPitch, float[] rhythm, boolean innerClosing) {
            this(displacedPitch, rhythm, innerClosing, 0);
        }
    }

    record DotAccidentalSource(byte[] labels, byte[] original, List<AccidentalCandidate> candidates) {}

    record WideMergedRailShaft(int[] trace, Component upper, Component lower) {}

    record BeamBodyInk(byte[] gray, byte[] raw, int width, int grayLimit, int rawLimit) {
        boolean dark(int x, int y) {
            int at = y * width + x;
            return (gray[at] & 255) < grayLimit && (raw[at] & 255) < rawLimit;
        }
    }

    record BeamInkBand(int top, int bottom) {}

    interface ArcWitness {
        boolean accept(int[] columns, float[] rows);
    }

    // A meter bowl and an accidental can contain a continuous short curve.
    // A page has no preceding note to corroborate its incoming shoulder.
    // At either end a displaced hollow head can also imitate a bow.
    record BoundaryShoulder(byte[] labels, byte[] gray, int width, int height,
            DetectedNote note, List<DetectedNote> notes, boolean outgoing, SystemTieInk ink) implements ArcWitness {
        @Override public boolean accept(int[] columns, float[] rows) {
            return admissible(columns, rows) && (ink == null || ink.accept(columns, rows));
        }

        private boolean admissible(int[] columns, float[] rows) {
            float gap = note.staffGap;
            if (labels == null || labels.length != gray.length || !(gap >= 4 && gap <= 64)) return true;
            int a = 0, b = rows.length - 1;
            while (a <= b && !Float.isFinite(rows[a])) a++;
            while (b >= a && !Float.isFinite(rows[b])) b--;
            if (a >= b) return true;
            int left = columns[a], right = columns[b];
            if (left < 0 || right >= width || right <= left) return true;
            // A clef loop can trace a long, smooth bow well before the first attack.
            // Require the detached arc itself to belong to the header.
            if (!outgoing && note.head.centerX - right > 1.5f * gap) {
                int seen = 0, header = 0;
                for (int i = a; i <= b; i++) {
                    if (!Float.isFinite(rows[i])) continue;
                    int x = columns[i], y = Math.round(rows[i]);
                    if (x < 0 || x >= width || y < 0 || y >= height) return true;
                    seen++;
                    if (labels[y * width + x] == OmrMeasurePostProcessor.CLEF_OR_KEY) header++;
                }
                if (seen >= 5 && header * 5 >= seen * 3) return false;
                // The lower bowl of a large 3 can be as smooth as an incoming tie.
                // A separate bow outside the numeral still belongs to the note.
                if (seen >= 5 && gap >= 12 && gap <= 32 && right - left >= 1.6f * gap
                        && right - left <= 2.2f * gap && note.event.staffCount() == 2) {
                    float top = note.head.centerY + (note.event.staffStep() - 8) * .5f * gap;
                    boolean inside = true;
                    for (int i = a; i <= b; i++)
                        if (rows[i] < top + .75f * gap || rows[i] > top + 1.95f * gap) inside = false;
                    if (inside && BassClefHeaders.tallThreeFour(gray, width, height, new Staff(top, top + 4 * gap, gap),
                            (left + right) * .5f)) return false;
                }
            }
            if (right - left > gap * 2.2f) return true;
            if (hollowSecondOwns(left, right, rows, a, b, gap)) return false;
            if (outgoing && stackedRim(left, right, rows, a, b, gap)) return false;
            if (outgoing) return true;
            float center = note.head.centerY + (note.event.staffStep() - 4) * .5f * gap;
            if (center - 2 * gap < 0 || center + 2 * gap >= height) return true;
            int samples = 0, overlapping = 0;
            for (int i = a; i <= b; i++) {
                if (!Float.isFinite(rows[i])) continue;
                samples++;
                if (Math.abs(rows[i] - center) <= 2.05f * gap) overlapping++;
            }
            if (overlapping * 2 < samples) return true;
            int occupied = 0, total = 0;
            float area = (right - left + 1) * gap;
            for (int band = -2; band < 2; band++) {
                int ink = 0;
                int start = (int) Math.ceil(center + (band + .14f) * gap);
                int end = (int) Math.floor(center + (band + .86f) * gap);
                for (int y = start; y <= end; y++) {
                    for (int x = left; x <= right; x++) {
                        int index = y * width + x;
                        if (glyph(index) && (gray[index] & 255) < 165) ink++;
                    }
                }
                if (ink >= .14f * area) occupied++;
                total += ink;
            }
            return occupied < 3 || total < .85f * area;
        }

        private boolean glyph(int index) {
            return labels[index] == OmrMeasurePostProcessor.SYMBOL
                    || labels[index] == OmrMeasurePostProcessor.CLEF_OR_KEY;
        }

        // A touching hollow dyad can be read as one head. Its outer rim
        // crosses the shaft column but never projects toward the next system.
        private boolean stackedRim(int left, int right, float[] rows, int a, int b, float gap) {
            float cx = note.head.centerX;
            if (left > cx - .35f * gap || right < cx + .35f * gap
                    || right > cx + .85f * gap || right - left > 1.6f * gap
                    || note.event.kind() != ScoreNoteEvent.Kind.PITCHED || note.event.beamCount() != 0)
                return false;
            float rim = rows[(a + b) / 2];
            float distance = Math.abs(rim - note.head.centerY);
            if (!(distance >= .65f * gap && distance <= 1.8f * gap)) return false;
            int dy = rim < note.head.centerY ? 1 : -1;
            int radius = Math.round(.18f * gap), found = 0;
            int x0 = Math.round(cx), y0 = Math.round(rim);
            int reach = Math.round(2.2f * gap);
            if (x0 - radius < 0 || x0 + radius >= width || y0 < 0 || y0 >= height
                    || y0 + dy * reach < 0 || y0 + dy * reach >= height) return false;
            // Read inward along the column. Each light pocket must sit
            // between dark rims, with a common dark seam one space in.
            for (int x = x0 - radius; x <= x0 + radius; x++) {
                int bands = 0;
                for (int j = 0; j <= reach; j++) {
                    int shade = gray[(y0 + j * dy) * width + x] & 255;
                    int band = Math.round(2f * j / gap);
                    if ((band & 1) == 0 ? shade < 72 : shade > 180) bands |= 1 << band;
                }
                if (bands == 31 && ++found >= Math.max(2, radius + 1)) return true;
            }
            return false;
        }

        // The lower rim of a hollow head is itself a bow. In a displaced
        // second that rim can be claimed by both pitches at the same onset.
        private boolean hollowSecondOwns(int left, int right, float[] rows, int a, int b, float gap) {
            var e = note.event;
            if (e.unbeamedDurationBeats() < 2 || e.beamCount() != 0 || right - left > 1.5f * gap)
                return false;
            for (var other : notes) {
                var f = other.event;
                if (other == note || e.measureIndex() != f.measureIndex() || e.staffIndex() != f.staffIndex()
                        || e.staffCount() != f.staffCount() || Math.abs(e.staffStep() - f.staffStep()) != 1
                        || f.unbeamedDurationBeats() < 2 || f.beamCount() != 0
                        || Math.abs(e.positionInMeasure() - f.positionInMeasure()) > .018f) continue;
                float separation = Math.abs(note.head.centerX - other.head.centerX);
                if (separation < .65f * gap || separation > 1.5f * gap) continue;
                boolean onRight = note.head.centerX > other.head.centerX;
                var h = onRight == outgoing ? note.head : other.head;
                // At low resolution the seam and sampled shoulder can each round a pixel.
                if (left < h.minX - (outgoing ? Math.max(2f, .15f * gap) : .4f * gap)
                        || right > h.maxX + (outgoing ? .4f : .15f) * gap) continue;
                boolean inside = true;
                for (int i = a; i <= b; i++) {
                    if (Float.isFinite(rows[i]) && (rows[i] < h.minY - .3f * gap || rows[i] > h.maxY + .3f * gap))
                        inside = false;
                }
                if (inside) return true;
            }
            return false;
        }
    }

    static final class SystemTieInk implements ArcWitness {
        int[] columns;
        float[] rows;
        private int firstRow;
        private int lastRow;

        @Override public boolean accept(int[] columns, float[] rows) {
            this.columns = columns.clone();
            this.rows = rows.clone();
            firstRow = 0;
            while (firstRow < rows.length && !Float.isFinite(rows[firstRow])) firstRow++;
            lastRow = rows.length - 1;
            while (lastRow >= firstRow && !Float.isFinite(rows[lastRow])) lastRow--;
            return true;
        }

        float nearY(boolean outgoing) {
            return firstRow <= lastRow ? rows[outgoing ? firstRow : lastRow] : Float.NaN;
        }

        boolean overlaps(SystemTieInk other) {
            int shared = 0, compared = 0;
            int j = other.firstRow;
            for (int i = firstRow; i <= lastRow; i++) {
                if (compared + (lastRow - i + 1) < 8) return false;
                if (!Float.isFinite(rows[i])) continue;
                while (j <= other.lastRow
                        && (other.columns[j] < columns[i] || !Float.isFinite(other.rows[j]))) j++;
                if (j > other.lastRow) break;
                // Rounded sample columns can repeat. Every sample compares to the first finite match.
                if (columns[i] != other.columns[j]) continue;
                compared++;
                if (Math.abs(rows[i] - other.rows[j]) <= 1) shared++;
            }
            return compared >= 8 && shared >= compared * .8f;
        }
    }

    /** Explicit ownership context; the original gray samples and arc search stay intact. */
    record TieFrame(StaffPitchTrack track) {}

    static final int TIE_PROBE_SLOTS = 16;

    static final class Staff {
        OmrMeasurePostProcessor.RepeatInk openingRepeat;
        final float top, bottom, gap;
        int firstTrackedColumn;
        float pitchBottom, pitchGap, pitchSlope;
        boolean printedPhase, printedSlope;
        StaffPitchTrack bowedPair;
        List<float[]> curvedQuarters;
        StaffPitchTrack pitchTrack;
        StaffLocalRules.Curl curl, lowerCurl;
        MeasureRegion inclinedMeasure;
        StaffLocalRules.CurvedPhase incline;
        MeasureRegion bendMeasure;
        StaffLocalRules.Bend bend;
        SelectedMeasureOrigins.PhysicalMember provedContinuation;
        SelectedMeasureOrigins.PhysicalMember locallyResolvedFrame;
        SelectedMeasureOrigins.PhysicalMember sourceClosingFrame;
        SelectedMeasureOrigins.PhysicalMember recoveredClosingFrame;
        SelectedMeasureOrigins.PhysicalMember recoveredOpeningFrame;
        SelectedMeasureOrigins.PhysicalMember measuredTailFrame;
        IdentityHashMap<MeasureRegion,Boolean> producedRegions;
        SelectedMeasureOrigins.RegisteredPitch registeredPitch;
        SelectedMeasureOrigins.RegisteredPitch verifiedSuffix;
        RegionalPitchFrame regionalPitchFrame;
        ClippedStaffFrame.Frame clipped;
        StaffPitchTrack sharedRuleTrack;
        boolean sharedRuleTrackChecked;
        int ledgerStepOffset;
        int index, count = 1;

        Staff(float top, float bottom, float gap) {
            this.top = top;
            this.bottom = bottom;
            this.gap = gap;
            this.pitchBottom = bottom;
            this.pitchGap = gap;
        }
    }

    record SignatureGlyph(float x, int accidental, float pitchY, Component printedBody) {
        SignatureGlyph(float x, int accidental) {
            this(x, accidental, Float.NaN, null);
        }

        SignatureGlyph(float x, int accidental, float pitchY) {
            this(x, accidental, pitchY, null);
        }
    }

    /** Repeated short releases can lose their tails to the horizontal rules. Preserve
     * a pair only if four independent bodies align behind one shared attack. */
    record PrintedRelease(int bar, float attack, float gap, List<ScoreRestEvent> rests) {}

    record RecoveredBassTail(
            CrossStaffBeamDetector.AlignedBassTail optical, List<Component> ownedHeads) {}

    record Component(
            int area, int minX, int maxX, int minY, int maxY, float centerX, float centerY) {}

    record AccidentalCandidate(Component component, byte label) {
        boolean matches(byte value) {
            return label == 0
                    ? value == OmrMeasurePostProcessor.SYMBOL
                            || value == OmrMeasurePostProcessor.CLEF_OR_KEY
                    : label == value;
        }
    }

    record LedgerHeads(Map<Component,Integer> steps, Map<Component,Staff> owners) {
        List<DetectedNote> shareBeams(List<DetectedNote> notes) {
            if (owners.isEmpty()) return notes;
            for (int i=0; i<notes.size(); i++) {
                var low = notes.get(i);
                var n = low.event;
                if (!owners.containsKey(low.head) || !StemAttachmentEvidence.plainStemMember(n) || n.staffStep()!=-5
                        || n.beamCount()!=0 || n.unbeamedDurationBeats()!=1) continue;
                for (var upper : notes) {
                    var a = upper.event;
                    if (a.measureIndex()!=n.measureIndex() || a.positionInMeasure()!=n.positionInMeasure()
                            || a.staffStep()!=2 || a.beamCount()!=1 || !StemAttachmentEvidence.plainStemMember(a)) continue;
                    notes.set(i,new DetectedNote(n.withBeamAndStem(1,1,0),low.head,low.staffGap));
                    break;
                }
            }
            return notes;
        }
        boolean containsKey(Component head) { return steps.containsKey(head); }
        int get(Component head) { return steps.get(head); }
        Staff owner(Component head, Staff fallback, RecoveredStaffHead recovered) {
            return recovered == null ? owners.getOrDefault(head, fallback) : recovered.staff;
        }
    }

    record DetectedNote(ScoreNoteEvent event, Component head, float staffGap) {}
}
