// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static io.github.luckolite.interpreter.BassClefHeaders.bassTailCenter;
import static io.github.luckolite.interpreter.BassClefHeaders.rawBassClef;
import static io.github.luckolite.interpreter.EnsembleKeySignatures.headerPrintedFrame;
import static io.github.luckolite.interpreter.RasterEvidence.sameRaster;

import io.github.luckolite.interpreter.OmrScoreInterpreter.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class PrintedClefChanges {
    private PrintedClefChanges() {}

    /** Each printed stave has its own clef stream, including small in-row changes. */
    private static List<DetectedNote> applyPrintedClefs(
            List<DetectedNote> notes,
            List<Staff> staffs,
            List<Component> glyphs,
            byte[] labels,
            byte[] gray,
            int width,
            int height) {
        return applyPrintedClefs(notes, staffs, glyphs, labels, gray, width, height, null, null);
    }

    private static List<DetectedNote> applyPrintedClefs(
            List<DetectedNote> notes,
            List<Staff> staffs,
            List<Component> glyphs,
            byte[] labels,
            byte[] gray,
            int width,
            int height,
            ExactComponentMembers.Collector clefMembers,
            List<Component> headerAccidentals) {
        return applyPrintedClefs(notes, staffs, glyphs, labels, gray, gray, width, height,
                clefMembers, headerAccidentals);
    }

    private static List<DetectedNote> applyPrintedClefs(
            List<DetectedNote> notes,
            List<Staff> staffs,
            List<Component> glyphs,
            byte[] labels,
            byte[] gray,
            byte[] source,
            int width,
            int height,
            ExactComponentMembers.Collector clefMembers,
            List<Component> headerAccidentals) {
        return applyPrintedClefs(notes, staffs, glyphs, labels, gray, source, width, height,
                clefMembers, headerAccidentals, Map.of());
    }

    static List<DetectedNote> applyPrintedClefs(
            List<DetectedNote> notes,
            List<Staff> staffs,
            List<Component> glyphs,
            byte[] labels,
            byte[] gray,
            byte[] source,
            int width,
            int height,
            ExactComponentMembers.Collector clefMembers,
            List<Component> headerAccidentals,
            Map<Component, Staff> paleBassOwners) {
        List<DetectedNote> result = new ArrayList<>(notes);
        if (staffs.isEmpty()) return result;
        Staff[] noteStaffs = new Staff[result.size()];
        var cueFragments = new java.util.HashSet<Component>();
        for (int i = 0; i < result.size(); i++) {
            var note = result.get(i);
            var proved = paleBassOwners.get(note.head());
            noteStaffs[i] = proved != null ? proved : writtenHeadStaff(labels, gray, source, width, height, staffs, note);
        }
        var sharpHeaders = OpeningSignatureRuns.repeatedTrebleSharps(staffs, labels, gray, width, height);
        var altoHeaders = gray != null && staffs.stream().anyMatch(s -> s.count >= 3)
                ? ensembleAltoHeaders(staffs, glyphs, gray, width, height)
                : EnsembleKeySignatures.repeatedAltoHeaders(staffs, glyphs, gray, width, height);
        Map<Staff, ChoralTreble.Mark> choir = Map.of();
        if (staffs.size() >= 4 && staffs.get(0).count == staffs.size()) {
            choir = new IdentityHashMap<>();
            for (var part : staffs) {
                var local = headerPrintedFrame(part, width * .09f);
                for (var glyph : glyphs) {
                    var mark = ChoralTreble.read(gray, width, height, glyph.minX(), glyph.minY(),
                            glyph.maxX(), glyph.maxY(), local.top, local.gap);
                    if (mark != null) {
                        if (mark.dots() && source != gray) {
                            var raw = ChoralTreble.read(source, width, height, glyph.minX(), glyph.minY(),
                                    glyph.maxX(), glyph.maxY(), local.top, local.gap);
                            if (raw == null || !raw.dots())
                                mark = new ChoralTreble.Mark(mark.x(), mark.gap(), false);
                        }
                        choir.put(part, mark);
                        break;
                    }
                }
            }
        }
        Map<Integer, Integer> inherited = new HashMap<>();
        // Raster-only C clefs are fallback evidence. A later staff must still
        // get its own chance to disambiguate a bowl mistaken for a bass clef.
        Map<Integer, Integer> recoveredClefs = new HashMap<>();
        List<AccidentalCandidate> headerPieces = null;
        var cohortBudget =
                new ExactComponentMembers.Budget(8L * labels.length, 16L * labels.length);
        // A linked in-row clef needs at least two fragments and a note to follow.
        boolean cohortReady =
                glyphs.size() >= 2
                        && !notes.isEmpty()
                        && clefMembers != null
                        && headerAccidentals != null
                        && clefMembers.sameInputFrame(labels, gray, width, height)
                        && clefMembers.revalidateForExport(cohortBudget);
        for (Staff staff : staffs) {
            List<ClefGlyph> clefs = new ArrayList<>();
            float gap = staff.gap;
            float firstNoteX = width;
            Component firstHead = null;
            for (int i = 0; i < result.size(); i++)
                if (noteStaffs[i] == staff && result.get(i).head().minX() < firstNoteX) {
                    firstHead = result.get(i).head();
                    firstNoteX = firstHead.minX();
                }
            for (Component original : glyphs) {
                Component glyph =
                        BassClefHeaders.joinTrebleCurl(
                                BassClefHeaders.joinSmallTrebleFragments(original, glyphs, staff), glyphs, staff);
                float gh = glyph.maxY() - glyph.minY() + 1, gw = glyph.maxX() - glyph.minX() + 1;
                int clef = ScoreNoteEvent.CLEF_UNKNOWN;
                Staff clefReference = staff;
                // A treble clef crosses the whole stave and projects beyond both outer lines.
                // This excludes tall accidentals and the thin bracket joining two staves.
                if (gh >= gap * 4.8f
                        && gh <= gap * 8.8f
                        && gw >= gap * 1.25f
                        && gw <= gap * 3.8f
                        && glyph.area() >= gap * gap * 1.65f
                        && glyph.minY() < staff.top - gap * .35f
                        && glyph.maxY() > staff.bottom + gap * .20f
                        && Math.abs(glyph.centerY() - (staff.top + staff.bottom) * .5f) < gap * 1.1f)
                    clef = ScoreNoteEvent.CLEF_TREBLE;
                // Bass clef: curved body plus the two distinct dots straddling the F line.
                if (gh >= gap * 2.3f
                        && gh <= gap * 3.7f
                        && gw >= gap * 1.35f
                        && gw <= gap * 2.8f
                        && Math.abs(glyph.minY() - staff.top) < gap * .65f) {
                    boolean above = false, below = false;
                    for (Component dot : glyphs) {
                        float dh = dot.maxY() - dot.minY() + 1, dw = dot.maxX() - dot.minX() + 1;
                        if (dot.centerX() < glyph.maxX() + gap * .1f
                                || dot.centerX() > glyph.maxX() + gap * 1.1f
                                || dw < gap * .2f
                                || dw > gap * .7f
                                || dh < gap * .2f
                                || dh > gap * .7f) continue;
                        above |= Math.abs(dot.centerY() - (staff.top + gap * .5f)) < gap * .3f;
                        below |= Math.abs(dot.centerY() - (staff.top + gap * 1.5f)) < gap * .3f;
                    }
                    if (above && below) clef = ScoreNoteEvent.CLEF_BASS;
                }
                if (clef == ScoreNoteEvent.CLEF_UNKNOWN) {
                    int cClef =
                            PrintedCClef.detect(
                                    gray,
                                    width,
                                    height,
                                    original.minX(),
                                    original.maxX(),
                                    original.minY(),
                                    original.maxY(),
                                    staff.pitchBottom,
                                    staff.pitchGap);
                    if (cClef == ScoreNoteEvent.CLEF_UNKNOWN && staff.pitchTrack != null) {
                        // On a sloped staff the whole C clef can sit a line away
                        // from the page-wide pitch phase at its printed column.
                        float[] local = staff.pitchTrack.at(original.centerX());
                        cClef = PrintedCClef.detect(gray, width, height, original.minX(),
                                original.maxX(), original.minY(), original.maxY(), local[0], local[1]);
                        if (cClef == ScoreNoteEvent.CLEF_UNKNOWN)
                            cClef = PrintedCClef.detectCompressed(gray, width, height, original.minX(),
                                    original.maxX(), original.minY(), original.maxY(), local[0], local[1]);
                    }
                    if (cClef == ScoreNoteEvent.CLEF_UNKNOWN && staff.count == 1) {
                        cClef = PrintedCClef.detectCueBeforeBar(gray, width, height, original.minX(),
                                original.maxX(), original.minY(), original.maxY(), staff.pitchBottom, staff.pitchGap);
                        if (cClef != ScoreNoteEvent.CLEF_UNKNOWN && sameRaster(gray, source) && source != gray
                                && cClef != PrintedCClef.detectCueBeforeBar(source, width, height, original.minX(),
                                        original.maxX(), original.minY(), original.maxY(),
                                        staff.pitchBottom, staff.pitchGap))
                            cClef = ScoreNoteEvent.CLEF_UNKNOWN;
                    }
                    if (cClef == ScoreNoteEvent.CLEF_UNKNOWN
                            && sameRaster(gray, source) && gray != source
                            && original.maxX() < firstNoteX
                            && firstNoteX - original.maxX() <= gap * 10f
                            && original.maxX() - original.minX() + 1 >= gap * 1.1f
                            && original.maxX() - original.minX() + 1 <= gap * 2.05f) {
                        // The track may extrapolate poorly left of the first heads.
                        float[] rules = PrintedDirectionStaff.printedRules(source, width, height,
                                original.maxX() + gap * 1.3f, staff.bottom, gap);
                        if (rules != null)
                            cClef = PrintedCClef.detectShadedOpening(source, gray, width, height,
                                    original.minX(), original.maxX(), original.minY(), original.maxY(), rules[0], rules[1]);
                    }
                    if (cClef != ScoreNoteEvent.CLEF_UNKNOWN) {
                        if (original.minX() > firstNoteX
                                && crowdedClefBar(original, staff, result, noteStaffs, gray, width)) continue;
                        clef = cClef;
                    }
                }
                if (clef == ScoreNoteEvent.CLEF_UNKNOWN
                        && BassOctaveDigit.above(
                                gray,
                                width,
                                height,
                                original.minX(),
                                original.maxX(),
                                staff.pitchBottom - 4 * staff.pitchGap,
                                staff.pitchGap)) {
                    Component body = bassBodyBelowOctave(original, labels, width, height, staff);
                    if (body != null && rawBassClef(body, labels, gray, width, height, staff)) {
                        glyph = body;
                        clef = ScoreNoteEvent.CLEF_BASS_OTTAVA;
                    }
                }
                if (clef == ScoreNoteEvent.CLEF_UNKNOWN
                        && (rawBassClef(original, labels, gray, width, height, staff)
                            || rawBassClefWithMergedDot(original, labels, gray, width, height, staff)))
                    clef = ScoreNoteEvent.CLEF_BASS;
                if (clef == ScoreNoteEvent.CLEF_UNKNOWN
                        && splitBassClef(original, labels, gray, width, height, staff)
                        && (original.minX() <= firstNoteX
                                || !chordOwnsSplitCurl(original, staff, result, noteStaffs, gray, width)))
                    clef = ScoreNoteEvent.CLEF_BASS;
                if (clef == ScoreNoteEvent.CLEF_UNKNOWN) {
                    Component cue = joinCueTreble(original, glyphs, staff);
                    if (cue != null) {
                        glyph = cue;
                        clef = ScoreNoteEvent.CLEF_TREBLE;
                    } else if (!AccidentalPitchCenters.isFlatGlyph(
                            labels,
                            width,
                            height,
                            new AccidentalCandidate(original, OmrMeasurePostProcessor.CLEF_OR_KEY),
                            staff.gap))
                        for (float scale : new float[] {.7f, .8f, .9f}) {
                            float cueGap = staff.pitchGap * scale;
                            float cueTop = staff.pitchBottom - 3 * staff.pitchGap - cueGap;
                            Staff cueStaff = new Staff(cueTop, cueTop + 4 * cueGap, cueGap);
                            Component cueBass = joinCueBassTail(original, glyphs, cueStaff);
                            // The narrow cue window can crop two near-note edges into a false pair.
                            // Require the distinct dots in the padded source crop as well.
                            if (rawBassClef(cueBass, labels, gray, width, height, cueStaff)
                                    && rawBassClef(cueBass, gray, width, height, cueStaff, true)) {
                                glyph = cueBass;
                                clef = ScoreNoteEvent.CLEF_BASS;
                                break;
                            }
                        }
                }
                // A globally curved staff can move its header beyond the flat
                // frame. Recover only a complete treble glyph; keep existing bass
                // and cue-clef decisions unchanged.
                if (clef == ScoreNoteEvent.CLEF_UNKNOWN && staff.pitchTrack != null) {
                    float[] local = staff.pitchTrack.at(original.centerX());
                    Staff printed = new Staff(local[0] - 4 * local[1], local[0], local[1]);
                    Component candidate =
                            BassClefHeaders.joinTrebleCurl(
                                    BassClefHeaders.joinSmallTrebleFragments(original, glyphs, printed),
                                    glyphs,
                                    printed);
                    Component joined = HeaderHeadExclusions.joinHeaderClefFragments(candidate, glyphs, printed);
                    // A large addition above the first rule can borrow neighboring notation.
                    // Keep small joins that complete an inline clef interrupted by the rule.
                    if (original.maxX() < firstNoteX
                            || candidate.minY() < printed.top - printed.gap * .25f
                            || joined.minY() >= printed.top - printed.gap
                            || joined.area() - candidate.area() < printed.gap * printed.gap * .65f) {
                        candidate = joined;
                    }
                    float cg = printed.gap,
                            ch = candidate.maxY() - candidate.minY() + 1,
                            cw = candidate.maxX() - candidate.minX() + 1;
                    if (ch >= cg * 4.8f
                            && ch <= cg * 8.8f
                            && cw >= cg * 1.25f
                            && cw <= cg * 3.8f
                            && candidate.area() >= cg * cg * 1.65f
                            && candidate.minY() < printed.top - cg * .35f
                            && candidate.maxY() > printed.bottom + cg * .20f
                            && Math.abs(candidate.centerY() - (printed.top + printed.bottom) * .5f)
                                    < cg * 1.1f) {
                        glyph = candidate;
                        clef = ScoreNoteEvent.CLEF_TREBLE;
                        clefReference = printed;
                    }
                }
                if (clef == ScoreNoteEvent.CLEF_UNKNOWN) {
                    Staff printed = headerPrintedFrame(staff, original.centerX());
                    if (CompactTrebleClef.matches(labels, gray, width, height,
                            original.minX(), original.minY(), original.maxX(), original.maxY(),
                            printed.pitchBottom, printed.pitchGap)) {
                        glyph = original;
                        clef = ScoreNoteEvent.CLEF_TREBLE;
                        clefReference = printed;
                    }
                }
                Staff recoveredBassFrame = null;
                if (clef == ScoreNoteEvent.CLEF_UNKNOWN) {
                    recoveredBassFrame = displacedBassHeader(original, staff, result,
                            noteStaffs, gray, width, height);
                    if (recoveredBassFrame == null && staff.count == 2 && staff.index == 1
                            && original.maxX() < firstNoteX && source != null) {
                        Staff printed = headerPrintedFrame(staff, original.centerX());
                        recoveredBassFrame = alignedBassHeader(original, labels, gray, source,
                                width, height, printed, firstNoteX);
                    }
                    if (recoveredBassFrame != null) clef = ScoreNoteEvent.CLEF_BASS;
                }
                if (clef == ScoreNoteEvent.CLEF_BASS) {
                    Staff printed = recoveredBassFrame == null
                            ? headerPrintedFrame(staff, glyph.centerX()) : recoveredBassFrame;
                    int octaves =
                            ClefOctaveNumerals.aboveBass(
                                    gray,
                                    width,
                                    height,
                                    glyph.minX(),
                                    glyph.maxX(),
                                    printed.top,
                                    printed.gap);
                    if (octaves == 2) clef = ScoreNoteEvent.CLEF_BASS_QUINDICESIMA;
                    else if (octaves == 1) clef = ScoreNoteEvent.CLEF_BASS_OTTAVA;
                }
                if (clef == ScoreNoteEvent.CLEF_UNKNOWN && firstHead != null
                        && staff.pitchTrack != null && original.maxX() < firstNoteX) {
                    Staff curved = curvedOpeningTreble(original, firstHead, staff, gray, source, width, height);
                    if (curved != null) {
                        glyph = original;
                        clef = ScoreNoteEvent.CLEF_TREBLE;
                        clefReference = curved;
                    }
                }
                if (clef == ScoreNoteEvent.CLEF_TREBLE
                        && OctaveClefDigit.aboveAtRoundedBoundary(
                                gray,
                                width,
                                height,
                                glyph.minX(),
                                glyph.minY(),
                                glyph.maxX(),
                                clefReference.top,
                                clefReference.gap)) clef = ScoreNoteEvent.CLEF_TREBLE_OTTAVA;
                // A reduced in-row G clef can lose its upper tip at the staff line in the
                // label plane. Require a complete cue-sized body and the raw printed 8.
                if (clef == ScoreNoteEvent.CLEF_UNKNOWN) {
                    Staff printed = headerPrintedFrame(staff, glyph.centerX());
                    float localGap = printed.gap;
                    float bodyHeight = glyph.maxY() - glyph.minY() + 1;
                    float bodyWidth = glyph.maxX() - glyph.minX() + 1;
                    if (Math.abs(glyph.minY() - printed.top) <= localGap * .15f
                            && glyph.maxY() >= printed.bottom + localGap * .6f
                            && bodyHeight >= localGap * 4.7f && bodyHeight <= localGap * 6.4f
                            && bodyWidth >= localGap * 1.65f && bodyWidth <= localGap * 2.65f
                            && glyph.area() >= localGap * localGap * 2.4f
                            && OctaveClefDigit.aboveAtRoundedBoundary(gray, width, height, glyph.minX(), glyph.minY(),
                                    glyph.maxX(), printed.top, localGap))
                        clef = ScoreNoteEvent.CLEF_TREBLE_OTTAVA;
                }
                if (clef == ScoreNoteEvent.CLEF_TREBLE && staff.count == 2
                        && glyph.minX() > firstNoteX && headerAccidentals != null
                        && inlineSignatureOwnsClefBox(glyph, headerAccidentals, labels, gray, source,
                                width, height, staff.gap))
                    continue;
                if (clef != ScoreNoteEvent.CLEF_UNKNOWN) clefs.add(new ClefGlyph(glyph.maxX(), clef));
            }
            // A staff rule may split the printed upper loop into SYMBOL while
            // leaving the large lower curl in CLEF_OR_KEY. Use the same complete
            // bounded header proof as key recognition, only before the first note.
            if (staff.count == 2 && firstNoteX < width && gray != null && source != null)
                excludeMergedOpeningSharps(clefs, glyphs, labels, gray, source, width, height,
                        gap, firstNoteX);
            if (cohortReady && firstNoteX < width)
                for (Component complete :
                        ClefFrameEvidence.inRowTrebleCohorts(
                                glyphs,
                                notes,
                                staffs,
                                staff,
                                firstNoteX,
                                clefs,
                                labels,
                                gray,
                                width,
                                height,
                                clefMembers,
                                headerAccidentals,
                                cohortBudget)) {
                    Staff frame = headerPrintedFrame(staff, complete.centerX());
                    int clef =
                            OctaveClefDigit.aboveAtRoundedBoundary(
                                            gray,
                                            width,
                                            height,
                                            complete.minX(),
                                            complete.minY(),
                                            complete.maxX(),
                                            frame.top,
                                            frame.gap)
                                    ? ScoreNoteEvent.CLEF_TREBLE_OTTAVA
                                    : ScoreNoteEvent.CLEF_TREBLE;
                    clefs.add(new ClefGlyph(complete.maxX(), clef));
                }
            addReducedTrebleChanges(clefs, glyphs, result, noteStaffs, staff, labels, gray, source, width, height);
            singleStaffTrebleReturns(clefs, result, noteStaffs, staff, labels, gray, source, width, height);
            boolean alreadyPrinted = false;
            for (ClefGlyph c : clefs) if (c.x() < firstNoteX) alreadyPrinted = true;
            if (!alreadyPrinted && firstNoteX < width && staff.pitchTrack != null) {
                if (headerPieces == null) {
                    headerPieces = new ArrayList<>();
                    for (Component glyph : glyphs)
                        headerPieces.add(
                                new AccidentalCandidate(
                                        glyph, OmrMeasurePostProcessor.CLEF_OR_KEY));
                    for (Component symbol :
                            ComponentExtraction.findComponents(labels, width, height, OmrMeasurePostProcessor.SYMBOL))
                        headerPieces.add(
                                new AccidentalCandidate(symbol, OmrMeasurePostProcessor.SYMBOL));
                }
                Component header =
                        OpeningSignatureRuns.fragmentedHeaderClef(headerPieces, gray, width, height, staff, firstNoteX);
                if (header != null && EnsembleKeySignatures.completeHeaderTreble(header, staff)) {
                    Staff printed = headerPrintedFrame(staff, header.centerX());
                    int clef =
                            OctaveClefDigit.aboveAtRoundedBoundary(
                                            gray,
                                            width,
                                            height,
                                            header.minX(),
                                            header.minY(),
                                            header.maxX(),
                                            printed.top,
                                            printed.gap)
                                    ? ScoreNoteEvent.CLEF_TREBLE_OTTAVA
                                    : ScoreNoteEvent.CLEF_TREBLE;
                    clefs.add(new ClefGlyph(header.maxX(), clef));
                } else if (staff == staffs.get(0) && staff.count == 1) {
                    var alto = OpeningSignatureRuns.splitOpeningAlto(headerPieces, source, gray, width, height, staff, firstNoteX);
                    if (alto != null) clefs.add(new ClefGlyph(alto.maxX(), ScoreNoteEvent.CLEF_ALTO));
                }
            }
            if (staff == staffs.get(0) && staff.count == 1 && firstNoteX < width
                    && sameRaster(gray, source)) {
                var frame = headerPrintedFrame(staff, firstNoteX);
                var proof = PairedStaffHeader.openingClefSignature(labels, gray, source, width, height,
                        firstNoteX, frame.pitchBottom - 4 * frame.pitchGap, frame.pitchGap);
                if (proof != null && clefs.stream().anyMatch(c -> c.clef() == ScoreNoteEvent.CLEF_BASS
                        && c.x() >= proof.bassLeft() && c.x() <= proof.bassRight() + frame.pitchGap * .5f)) {
                    for (int i = 0; i < result.size(); i++) {
                        var n = result.get(i);
                        if (noteStaffs[i] == staff && n.head().minX() == firstNoteX
                                && n.head().centerX() >= proof.bassLeft() - .15f * frame.pitchGap
                                && n.head().centerX() < proof.bassRight()
                                && n.event().stemDirection() == 0 && n.event().beamCount() == 0
                                && !n.event().tiedFromPrevious() && n.event().boundaryTies() == 0)
                            cueFragments.add(n.head());
                    }
                }
            }
            if (staff == staffs.get(0) && staff.count == 1) {
                DetectedNote first = null;
                for (int i = 0; i < result.size(); i++) {
                    var note = result.get(i);
                    if (noteStaffs[i] == staff && note.event().measureIndex() == 0
                            && (first == null || note.head().minX() < first.head().minX())) first = note;
                }
                if (first != null && first.event().positionInMeasure() < .12f) {
                    var curl = first.head();
                    if (clefs.stream().noneMatch(clef -> clef.x() < curl.maxX() + gap * 2.5f
                            && clef.clef() != ScoreNoteEvent.CLEF_BASS)) {
                        var recovered = openingBassClef(curl, staff, glyphs, labels, gray, width, height);
                        if (recovered != null && clefs.stream().noneMatch(clef ->
                                clef.x() < curl.maxX() + gap * 2.5f && clef.x() != recovered.x())) {
                            cueFragments.add(curl);
                            if (!clefs.contains(recovered)) clefs.add(recovered);
                        }
                    }
                }
            }
            var altoHeader = altoHeaders.get(staff);
            if (altoHeader != null && altoHeader.maxX() < firstNoteX && firstNoteX < width) {
                // A detached upper bowl alone resembles a bass clef. Only resolve
                // that exact fragment when both C bowls recur across systems.
                if (altoHeaders.size() >= 3 && altoHeaders.size() * 2 > staffs.size())
                    clefs.removeIf(c -> c.x() == altoHeader.maxX() && c.clef() == ScoreNoteEvent.CLEF_BASS);
                if (clefs.stream().noneMatch(c -> c.x() <= altoHeader.maxX()))
                    clefs.add(new ClefGlyph(altoHeader.maxX(), ScoreNoteEvent.CLEF_ALTO));
            }
            addFragmentedUpperTrebleReturns(clefs, glyphs, result, noteStaffs, staff,
                    inherited.getOrDefault(staff.count * 16 + staff.index, ScoreNoteEvent.CLEF_UNKNOWN),
                    labels, gray, source, width, height);
            addDarkCoreBassReturns(clefs, glyphs, result, noteStaffs, staff, gray, source, width, height);
            addRuleTouchingBassReturns(clefs, glyphs, result, noteStaffs, staff,
                    inherited.getOrDefault(staff.count * 16 + staff.index, ScoreNoteEvent.CLEF_UNKNOWN),
                    gray, source, width, height);
            ClefFrameEvidence.addSplitClefChanges(clefs, glyphs, result, noteStaffs, staff,
                    inherited.getOrDefault(staff.count * 16 + staff.index, ScoreNoteEvent.CLEF_UNKNOWN),
                    gray, source, width, height, headerAccidentals);
            ClefFrameEvidence.pairedClefFragments(clefs, glyphs, result, noteStaffs, staff, gray, source, width, height, cueFragments);
            var cue = splitClefPair(staff, glyphs, result, noteStaffs, clefs, labels, gray, width, height);
            if (cue != null) cueFragments.add(cue);
            var headerRun = sharpHeaders.get(staff);
            if (headerRun == null && !alreadyPrinted && staff == staffs.get(0) && staff.count == 2
                    && firstNoteX < width && sharpHeaders.isEmpty() && staffs.size() >= 4) {
                // The paired sharp reader independently verifies the G loop and the F-clef body
                // twice. Use it only at the start of a system with no surviving opening clef.
                var pieces = headerPieces;
                if (pieces == null) {
                    pieces = new ArrayList<>();
                    for (Component glyph : glyphs)
                        pieces.add(new AccidentalCandidate(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY));
                }
                var pair = OpeningSignatureRuns.pairedOpeningSharps(staffs, pieces, labels, gray, width, height);
                if (pair != null && pair.end() < firstNoteX && firstNoteX - pair.end() < staff.gap * 6
                        && clefs.isEmpty())
                    clefs.add(new ClefGlyph(pair.start(), ScoreNoteEvent.CLEF_TREBLE));
            }
            if (headerRun != null && headerRun.end() < firstNoteX && firstNoteX < width) {
                // A split sharp with nearby fragments can resemble a bass clef with two dots.
                clefs.removeIf(c -> c.clef() == ScoreNoteEvent.CLEF_BASS
                        && c.x() >= headerRun.start() && c.x() <= headerRun.end());
                if (clefs.stream().noneMatch(c -> c.x() <= headerRun.start()))
                    clefs.add(new ClefGlyph(headerRun.start(), ScoreNoteEvent.CLEF_TREBLE));
            }
            if (clefs.isEmpty() && !inherited.containsKey(staff.count * 16 + staff.index)) {
                var opening = ensembleOpening(staffs, staff, glyphs, labels, gray, source, width, height, firstNoteX);
                if (opening != null) clefs.add(opening);
            }
            if (staff.count == 2 && staff.index == 1 && firstNoteX < width) {
                // A sequence of small clefs may lose the F-clef dots to staff labels.
                // Avoid a silhouette search unless at least one compact G body survives.
                int tall = 0;
                for (var glyph : glyphs) {
                    float gh = glyph.maxY() - glyph.minY() + 1, gw = glyph.maxX() - glyph.minX() + 1;
                    if (gh >= 4.2f*gap && gh <= 6.3f*gap && gw >= 1.4f*gap && gw <= 3.3f*gap
                            && Math.abs(glyph.centerY() - staff.top - 2*gap) <= 1.25f*gap) tall++;
                }
                if (tall > 0) {
                    int left = Math.max(0, Math.round(firstNoteX - 12*gap));
                    for (var copy : PairedStaffHeader.alternatingClefs(gray, width, height,
                            staff.top, gap, left, width-1)) {
                        // Stacked accidentals before the first chord may mimic a small
                        // treble clef. Prefer the complete return immediately after it.
                        if (copy.clef() == ScoreNoteEvent.CLEF_TREBLE && copy.left() > firstNoteX
                                && copy.left() < firstNoteX + 2.5f*gap) {
                            final float firstX = firstNoteX;
                            if (clefs.stream().anyMatch(c -> c.clef() == ScoreNoteEvent.CLEF_BASS
                                    && c.x() < firstX && c.x() > firstX-5*gap))
                                clefs.removeIf(c -> c.clef() == ScoreNoteEvent.CLEF_TREBLE
                                        && c.x() < firstX && c.x() > firstX-gap);
                        }
                        if (clefs.stream().noneMatch(c -> c.x() >= copy.left() && c.x() < copy.right()+.35f*gap))
                            clefs.add(new ClefGlyph(copy.right(), copy.clef()));
                        for (int i = 0; i < result.size(); i++) {
                            var head = result.get(i).head();
                            if (noteStaffs[i] == staff && head.centerX() >= copy.left() && head.centerX() <= copy.right()
                                    && head.centerY() >= staff.top && head.centerY() <= staff.bottom)
                                cueFragments.add(head);
                        }
                    }
                }
            }

            if (staff.count == 2 && firstNoteX < width && staff.gap >= 8 && staff.gap <= 30
                    && inherited.containsKey(staff.count * 16 + staff.index)
                    && firstNoteX >= 3 * gap) {
                int index = staffs.indexOf(staff) - staff.index;
                if (index >= 0 && index + 1 < staffs.size()) {
                    var upper = staffs.get(index);
                    var lower = staffs.get(index + 1);
                    float attack = firstNoteX;
                    for (int i = 0; i < result.size(); i++)
                        if (noteStaffs[i] == upper || noteStaffs[i] == lower)
                            attack = Math.min(attack, result.get(i).head().centerX());
                    if (upper.count == 2 && lower.count == 2 && upper.index == 0 && lower.index == 1
                            && PairedStaffHeader.pairedBassEntry(labels, gray, source, width, height,
                                    upper.top, upper.gap, lower.top, lower.gap, attack)) {
                        final float first = firstNoteX;
                        if (clefs.stream().noneMatch(c -> c.x() < first))
                            clefs.add(new ClefGlyph(attack - .25f * gap, ScoreNoteEvent.CLEF_BASS));
                        // A cue-size G can be split at the rails. Both the crown and
                        // tail have to survive at the same printed x on the upper staff.
                        if (staff == upper) for (var glyph : glyphs) {
                            if (glyph.minY() >= staff.top || glyph.minY() < staff.top - gap
                                    || glyph.centerX() < firstNoteX + 4 * gap || glyph.area() < .07f * gap * gap
                                    || glyph.maxX() - glyph.minX() > gap * 1.6f) continue;
                            var fragment = PairedStaffHeader.splitTreble(labels, gray, source, width, height,
                                    staff.top, gap, glyph.centerX());
                            if (fragment != null && clefs.stream().noneMatch(c -> c.x() >= fragment.left()
                                    && c.x() <= fragment.right() + .3f * gap))
                                clefs.add(new ClefGlyph(fragment.right(), fragment.clef()));
                        }
                    }
                }
            }


            clefs.sort(Comparator.comparingDouble(ClefGlyph::x));
            int voice = staff.count * 16 + staff.index;
            int initial = inherited.getOrDefault(voice, ScoreNoteEvent.CLEF_UNKNOWN);
            var mark = choir.get(staff);
            boolean tenor = false;
            if (mark != null && firstNoteX > mark.x() + 3.5f * gap) {
                var prev = staff.index > 0 ? choir.get(staffs.get(staff.index - 1)) : null;
                var next = staff.index + 1 < staffs.size() ? choir.get(staffs.get(staff.index + 1)) : null;
                if ((mark.aligned(prev) || mark.aligned(next)) && initial == ScoreNoteEvent.CLEF_UNKNOWN)
                    initial = ScoreNoteEvent.CLEF_TREBLE;
                tenor = mark.dots() && mark.aligned(prev) && !prev.dots() && next == null
                        && staff.index + 1 < staffs.size() && staff.index >= 2
                        && prev.aligned(choir.get(staffs.get(staff.index - 2)))
                        && !choir.get(staffs.get(staff.index - 2)).dots();
            }
            if (staff.count >= 3 && staffs.size() > staff.count && staff.index > 0
                    && staff.index + 1 < staff.count && firstNoteX < width && mark == null
                    && (clefs.isEmpty() || clefs.get(0).x() > firstNoteX)) {
                int local = SquareAltoClef.innerOpening(gray, source, width, height,
                        firstNoteX, staff.bottom, gap);
                if (local != ScoreNoteEvent.CLEF_UNKNOWN) initial = local;
            }
            if (staff.count == 2 && initial == ScoreNoteEvent.CLEF_UNKNOWN
                    && (clefs.isEmpty() || clefs.get(0).x() > firstNoteX))
                initial = PrintedCClef.pairedOpening(gray, source, width, height,
                        staff.pitchBottom, staff.pitchGap, firstNoteX);
            if (staff.count == 2 && staff.index == 0 && initial == ScoreNoteEvent.CLEF_UNKNOWN
                    && (clefs.isEmpty() || clefs.get(0).x() > firstNoteX || clefs.get(0).clef() == ScoreNoteEvent.CLEF_BASS)) {
                // A clipped C clef may leave a single bowl labeled as F. Only
                // the overlapping return can belong to this opening body.
                var body = PrintedCClef.clippedOpening(gray, source, width, height, staff.bottom, gap, firstNoteX);
                if (body != null && clefs.stream().noneMatch(c -> c.x() < body.left()
                        || c.x() <= body.right() + .15f * gap && c.clef() != ScoreNoteEvent.CLEF_BASS)) {
                    clefs.removeIf(c -> c.x() <= body.right() + .15f * gap);
                    initial = body.clef();
                }
            }
            if (staff.count == 1 && firstNoteX < width && initial == ScoreNoteEvent.CLEF_UNKNOWN
                    && (clefs.isEmpty() || clefs.get(0).x() > firstNoteX || clefs.get(0).clef() == ScoreNoteEvent.CLEF_BASS)) {
                // Either bowl may look like a bass clef or a detached head.
                // Only replace overlapping bass evidence, retaining later clefs.
                var body = PrintedCClef.openingBody(gray, source, width, height, staff.bottom, gap, firstNoteX);
                if (body != null && clefs.stream().noneMatch(c -> c.x() < body.left()
                        || c.x() <= body.right() + .15f * gap && c.clef() != ScoreNoteEvent.CLEF_BASS)) {
                    clefs.removeIf(c -> c.x() <= body.right() + .15f * gap);
                    initial = body.clef();
                    for (int i = 0; i < result.size(); i++) {
                        var note = result.get(i);
                        if (noteStaffs[i] == staff && note.event().measureIndex() == 0
                                && note.head().centerX() >= body.left() && note.head().centerX() < body.right()
                                && Math.abs(note.head().centerY() - body.center()) <= 2 * gap
                                // The two matched spines are part of the clef.
                                && !clefSideStem(labels, width, height, note.head(), gap,
                                        Math.round(body.left() + gap))
                                && note.event().kind() == ScoreNoteEvent.Kind.PITCHED
                                && note.event().visualSize() == ScoreNoteEvent.VisualSize.FULL
                                && note.event().stemDirection() == 0 && !note.event().tiedFromPrevious()
                                && (note.event().boundaryTies() & 12) == 0) cueFragments.add(note.head());
                    }
                }
            }
            if (staff.count == 1 && firstNoteX < width && initial == ScoreNoteEvent.CLEF_UNKNOWN
                    && (clefs.isEmpty() || clefs.get(0).x() > firstNoteX)) {
                int opening = PrintedCClef.opening(gray, width, height, staff.bottom, gap, firstNoteX);
                if (opening != ScoreNoteEvent.CLEF_UNKNOWN && (source == gray || source == null
                        || PrintedCClef.opening(source, width, height, staff.bottom, gap, firstNoteX) == opening))
                    initial = opening;
                else if (opening == ScoreNoteEvent.CLEF_UNKNOWN
                        && PairedStaffHeader.fragmentedOpeningBass(labels, gray, source,
                                width, height, staff.top, gap, firstNoteX))
                    initial = ScoreNoteEvent.CLEF_BASS;
                else if (opening == ScoreNoteEvent.CLEF_UNKNOWN && (clefs.isEmpty()
                        || clefs.get(0).clef() == ScoreNoteEvent.CLEF_BASS
                                && clefs.get(0).x() - firstNoteX <= 3.5f * gap)) {
                    // If the first prediction is on the clef, its own x clips
                    // the body. Bound a second check by the first real stem.
                    float stem = width;
                    for (int i = 0; i < result.size(); i++) {
                        var n = result.get(i);
                        if (noteStaffs[i] == staff && n.event().measureIndex() == 0
                                && clefSideStem(labels, width, height, n.head(), gap, 0))
                            stem = Math.min(stem, n.head().minX());
                    }
                    var body = stem < width && stem > firstNoteX + gap
                            ? PairedStaffHeader.openingBassBounds(labels, gray, source,
                                    width, height, staff.top, gap, stem) : null;
                    // An already detected F sign can coexist with a false
                    // head on its left lobe. Require their extents to agree.
                    if (body != null && (clefs.isEmpty() || body.matchesClefEnd(clefs.get(0).x(), gap))) {
                        var aliases = new ArrayList<Component>();
                        for (int i = 0; i < result.size(); i++) {
                            var n = result.get(i);
                            if (noteStaffs[i] != staff || n.head().centerX() > body.right()) continue;
                            if (!body.owns(n.event(), n.head().centerX())) {
                                aliases.clear();
                                break;
                            }
                            aliases.add(n.head());
                        }
                        if (!aliases.isEmpty()) {
                            initial = ScoreNoteEvent.CLEF_BASS;
                            cueFragments.addAll(aliases);
                        }
                    }
                }
            }
            // Either staff can have a treble clef. Require its own complete
            // crown and two eyes even if the opposite staff is already known.
            if (staffs.size() == 2 && staff.count == 2 && firstNoteX < width
                    && initial == ScoreNoteEvent.CLEF_UNKNOWN && clefs.isEmpty() && sameRaster(gray, source)) {
                for (var glyph : glyphs) {
                    float w = glyph.maxX() - glyph.minX() + 1, h = glyph.maxY() - glyph.minY() + 1;
                    if (glyph.maxX() >= firstNoteX || w < gap * 1.2f || w > gap * 3
                            || h < gap * 3.5f || h > gap * 6 || Math.abs(glyph.minY() - staff.top) > 1.5f * gap
                            || Math.abs(glyph.maxY() - staff.bottom) > 1.5f * gap) continue;
                    int x = (glyph.minX() + glyph.maxX()) / 2;
                    var box = OpeningTrebleInk.narrowCrown(labels, gray, width, height, x, staff.top, gap, firstNoteX);
                    if (box != null && (gray == source || box.equals(OpeningTrebleInk.narrowCrown(
                            labels, source, width, height, x, staff.top, gap, firstNoteX)))) {
                        initial = OctaveClefDigit.aboveAtRoundedBoundary(gray, width, height,
                                box.left(), box.top(), box.right(), staff.top, gap)
                                ? ScoreNoteEvent.CLEF_TREBLE_OTTAVA : ScoreNoteEvent.CLEF_TREBLE;
                        break;
                    }
                }
            }
            if (staff.count == 2 && staff.index == 1 && firstNoteX < width
                    && initial == ScoreNoteEvent.CLEF_UNKNOWN && clefs.isEmpty()) {
                // A confirmed repeat closes the clef and key header even when rests delay the first attack.
                float headerEnd = staff.openingRepeat == null ? firstNoteX : Math.min(firstNoteX, staff.openingRepeat.left());
                Component confirmed = null;
                for (var glyph : glyphs) {
                    if (glyph.area() < gap * gap * 2) continue;
                    var box = new OpeningTrebleInk.Box(glyph.minX(), glyph.minY(), glyph.maxX(), glyph.maxY());
                    if (!OpeningTrebleInk.refittedOpening(gray, source, width, height, box,
                            staff.bottom, gap, firstNoteX)
                            && (headerEnd == firstNoteX || !OpeningTrebleInk.refittedOpening(
                                    gray, source, width, height, box, staff.bottom, gap, headerEnd))) {
                        if (staff.pitchTrack == null) continue;
                        var frame = headerPrintedFrame(staff, glyph.centerX());
                        if (!OpeningTrebleInk.localOpening(gray, source, width, height, box,
                                frame.bottom, frame.gap, firstNoteX)
                                && (headerEnd == firstNoteX || !OpeningTrebleInk.localOpening(
                                        gray, source, width, height, box, frame.bottom, frame.gap, headerEnd))) continue;
                    }
                    if (confirmed != null) {
                        confirmed = null;
                        break;
                    }
                    confirmed = glyph;
                }
                if (confirmed != null) {
                    initial = ScoreNoteEvent.CLEF_TREBLE;
                }
            }
            if (staff.clipped != null && staff.index == 1 && staff.count == 2
                    && staff.pitchBottom > height - 1 && initial == ScoreNoteEvent.CLEF_BASS && clefs.isEmpty()) {
                var change = clippedTrebleChange(glyphs, result, noteStaffs, staff, gray, source, width, height);
                if (change != null) clefs.add(change);
            }
            if (initial == ScoreNoteEvent.CLEF_UNKNOWN && (clefs.isEmpty() || clefs.get(0).x() > firstNoteX)
                    && SquareAltoClef.slantedAlto(gray, source, width, height, firstNoteX, staff.bottom, gap))
                initial = ScoreNoteEvent.CLEF_ALTO;
            if (initial == ScoreNoteEvent.CLEF_UNKNOWN)
                initial = recoveredClefs.getOrDefault(voice, ScoreNoteEvent.CLEF_UNKNOWN);
            for (int i = 0; i < result.size(); i++) {
                DetectedNote n = result.get(i);
                if (noteStaffs[i] != staff) continue;
                int active = initial;
                for (ClefGlyph clef : clefs) if (clef.x() < n.head().centerX()) active = clef.clef();
                if (staff.count == 2 && staff.index == 1 && n.event().kind() == ScoreNoteEvent.Kind.PITCHED
                        && (active == ScoreNoteEvent.CLEF_UNKNOWN || active == ScoreNoteEvent.CLEF_BASS)
                        && n.event().staffStep() >= 2 && n.event().staffStep() <= 7 && n.event().beamCount() > 0
                        && brokenTrebleReturn(labels, gray, source, width, height, Math.round(n.head().centerX()),
                                headerPrintedFrame(staff, n.head().centerX()))
                        && isolatedClefTransfer(result, n)) active = ScoreNoteEvent.CLEF_TREBLE;
                // A recovered rectangular head can cover the dots of an inline F clef.
                // Displaced-second alignment has already snapped it onto the following chord.
                if (active == ScoreNoteEvent.CLEF_TREBLE && !clefs.isEmpty()
                        && n.event().staffStep() >= 5 && n.event().staffStep() <= 7
                        && n.head().area() == (n.head().maxX() - n.head().minX() + 1) * (n.head().maxY() - n.head().minY() + 1)) {
                    for (var clef : clefs) {
                        if (clef.clef() != ScoreNoteEvent.CLEF_BASS || clef.x() < n.head().centerX()
                                || clef.x() - n.head().centerX() > .3f * staff.gap) continue;
                        for (int k = 0; k < result.size(); k++) {
                            var other = result.get(k);
                            if (noteStaffs[k] == staff && other.event().measureIndex() == n.event().measureIndex()
                                    && other.event().positionInMeasure() == n.event().positionInMeasure()
                                    && other.head().minX() > clef.x() && other.head().centerX() - clef.x() < 2 * staff.gap
                                    && Math.abs(other.event().staffStep() - n.event().staffStep()) == 1) {
                                cueFragments.add(n.head());
                                break;
                            }
                        }
                    }
                }
                if (active == ScoreNoteEvent.CLEF_TREBLE && n.event().stemDirection() == 0
                        && n.event().unbeamedDurationBeats() == 4 && n.event().augmentationDots() == 1
                        && n.event().staffStep() >= 5 && n.event().staffStep() <= 8
                        && !n.event().tiedFromPrevious() && n.event().boundaryTies() == 0
                        && n.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FROM_KEY) {
                    for (var clef : clefs) {
                        if (clef.clef() == ScoreNoteEvent.CLEF_BASS
                                && (Math.abs(clef.x() - n.head().maxX()) < .36f * staff.gap
                                    && bassBowlInk(gray, width, height, Math.round(n.head().centerX()),
                                            Math.round(n.head().centerY()), staff.gap)
                                    || clef.x() >= n.head().centerX() && clef.x() <= n.head().centerX() + 2 * staff.gap
                                    && pairedBassBowl(gray, source, width, height,
                                            Math.round(n.head().centerX()), Math.round(n.head().centerY()), staff.gap))) {
                            cueFragments.add(n.head());
                            break;
                        }
                    }
                }
                var event = n.event().withClef(active);
                if (tenor && active == ScoreNoteEvent.CLEF_TREBLE && event.octaveShift() == 0
                        && event.kind() == ScoreNoteEvent.Kind.PITCHED
                        && clefs.stream().noneMatch(clef -> clef.x() > mark.x() + 4 * gap && clef.x() < n.head().centerX()))
                    event = event.withClef(ScoreNoteEvent.CLEF_CHORAL_TREBLE);
                result.set(i, new DetectedNote(event, n.head(), n.staffGap()));            }
            if (!clefs.isEmpty()) inherited.put(voice, clefs.get(clefs.size() - 1).clef());
            else if (initial == ScoreNoteEvent.CLEF_ALTO || initial == ScoreNoteEvent.CLEF_TENOR)
                recoveredClefs.put(voice, initial);
        }
        if (!cueFragments.isEmpty()) {
            var consumed = cueFragments;
            result.removeIf(note -> consumed.contains(note.head()));
        }
        return result;
    }

    // A small inline F clef can also be read as a dotted whole note. Its filled
    // bulb, pair of dots and descending tail must all belong to the same bowl.
    private static boolean pairedBassBowl(byte[] gray, byte[] raw, int width, int height,
            int x, int y, float gap) {
        for (int j = y - 1; j <= y + 1; j++) for (int i = x - 1; i <= x + 1; i++)
            if (compactBassBowl(gray, width, height, i, j, gap)
                    && compactBassBowl(raw, width, height, i, j, gap)) return true;
        return false;
    }

    static boolean compactBassBowl(byte[] ink, int width, int height, int x, int y, float gap) {
        if (ink == null || ink.length != (long) width * height || !(gap >= 10 && gap <= 28)
                || x < gap || x + 1.8f * gap >= width || y < gap || y + 2.5f * gap >= height) return false;
        int cx = x + Math.round(1.24f * gap);
        int radius = Math.round(.10f * gap);
        int dark = 0;
        for (int dy = -radius; dy <= radius; dy++)
            for (int dx = -radius; dx <= radius; dx++) {
                int pos = (y+dy)*width+dx;
                if ((ink[pos+cx+width*Math.round(.22f * gap)] & 255) < 155
                        && (ink[pos+cx+width*Math.round(1.06f * gap)] & 255) < 155
                        && (ink[pos+x-Math.round(.46f*gap)+width*Math.round(.29f*gap)] & 255) < 155
                        && (ink[pos+x+Math.round(.40f*gap)+width*Math.round(1.09f*gap)] & 255) < 155
                        && (ink[pos+x-Math.round(.20f*gap)+width*Math.round(1.92f*gap)] & 255) < 165
                        && (ink[pos+x+Math.round(.10f*gap)] & 255) > 165) dark++;
            }
        return dark >= .50f * (2*radius+1) * (2*radius+1);
    }

    static boolean bassBowlInk(byte[] gray, int w, int h, int x, int y, float gap) {
        if (gray == null || gray.length != (long) w * h || !(gap >= 10 && gap <= 36)
                || x < gap || x + 2 * gap >= w || y < gap || y + 2 * gap >= h) return false;
        int r = Math.round(gap * .09f);
        int dotX = x + Math.round(1.2f * gap);
        int dark = 0;
        for (int j = -r; j <= r; j++) for (int i = -r; i <= r; i++) {
            int p = (y + j) * w + i;
            if ((gray[p + dotX] & 255) < 155
                    && (gray[p + dotX + Math.round(.78f * gap) * w] & 255) < 155
                    && (gray[p + x - Math.round(.42f * gap) + Math.round(.22f * gap) * w] & 255) < 155
                    && (gray[p + x - Math.round(.2f * gap) + Math.round(1.65f * gap) * w] & 255) < 155
                    && (gray[p + x + Math.round(.08f * gap)] & 255) > 170) dark++;
        }
        return dark >= .55f * (2 * r + 1) * (2 * r + 1);
    }

    // A split G clef may have its remaining loops labelled as generic symbols.
    // Look only inside a gap between two written attacks following a confirmed F clef.
    private static void singleStaffTrebleReturns(List<ClefGlyph> clefs, List<DetectedNote> notes,
            Staff[] owners, Staff staff, byte[] labels, byte[] gray, byte[] source, int width, int height) {
        if (staff.count != 1 || gray == null || source == null || gray.length != source.length
                || clefs.stream().noneMatch(c -> c.clef() == ScoreNoteEvent.CLEF_BASS)) return;
        var heads = new ArrayList<Component>();
        for (int i = 0; i < notes.size(); i++) {
            if (owners[i] == staff && notes.get(i).event().kind() == ScoreNoteEvent.Kind.PITCHED)
                heads.add(notes.get(i).head());
        }
        heads.sort(Comparator.comparingDouble(c -> c.centerX()));
        for (int i = 1; i < heads.size(); i++) {
            var before = heads.get(i-1); var after = heads.get(i);
            float distance = after.centerX() - before.centerX(), gap = staff.pitchGap;
            if (distance < 2.2f * gap || distance > 5.7f * gap) continue;
            ClefGlyph prior = null;
            boolean intervening = false;
            for (var c : clefs) {
                if (c.x() < before.centerX() && (prior == null || c.x() > prior.x())) prior = c;
                if (c.x() >= before.centerX() && c.x() < after.centerX()) intervening = true;
            }
            if (intervening || prior == null || prior.clef() != ScoreNoteEvent.CLEF_BASS) continue;
            int left = Math.max(before.maxX() + 1, Math.round(before.centerX() + .45f * gap));
            int right = Math.min(after.minX() - 1, Math.round(after.centerX() - .45f * gap));
            var frame = headerPrintedFrame(staff, (left + right) * .5f);
            float top = frame.pitchBottom - 4 * frame.pitchGap;
            if (PairedStaffHeader.isolatedTreble(labels, gray, width, height, left, right, top, frame.pitchGap)
                    && (source == gray || PairedStaffHeader.isolatedTreble(labels, source, width, height,
                            left, right, top, frame.pitchGap)))
                clefs.add(new ClefGlyph(right, ScoreNoteEvent.CLEF_TREBLE));
        }
    }

    /** A second clef starts a new pitch stream only after a preceding printed F clef. */
    // A crop can remove the G clef's tail and separate the upper eye from the coil.
    private static ClefGlyph clippedTrebleChange(List<Component> glyphs, List<DetectedNote> notes,
            Staff[] owners, Staff staff, byte[] gray, byte[] source, int width, int height) {
        float gap = staff.pitchGap;
        if (gap < 10 || gap > 32 || source == null || gray == null || source.length != gray.length) return null;
        for (var body : glyphs) {
            if (body.maxY() < height - 1 - .15f * gap || body.area() < 1.5f * gap * gap
                    || body.maxX() - body.minX() < 1.7f * gap || body.maxX() - body.minX() > 2.7f * gap
                    || Math.abs(body.minY() - staff.top - .65f * gap) > .50f * gap) continue;
            int x = Math.round((body.minX() + body.maxX()) * .5f);
            boolean crown = false;
            for (var cap : glyphs) {
                if (cap.minX() >= x && cap.maxX() <= body.maxX() + .25f * gap
                        && cap.area() >= gap * gap * .3f && cap.minY() <= staff.top - gap * .7f
                        && cap.maxY() >= staff.top - gap * .2f && cap.maxY() < body.minY()) crown = true;
            }
            if (!crown || !clippedTrebleInk(gray, width, height, x, staff.top, gap)
                    || !clippedTrebleInk(source, width, height, x, staff.top, gap)) continue;
            boolean before = false, after = false;
            for (int i = 0; i < notes.size(); i++) {
                if (owners[i] != staff || notes.get(i).event().kind() != ScoreNoteEvent.Kind.PITCHED) continue;
                float headX = notes.get(i).head().centerX();
                before |= headX < body.minX();
                after |= headX > body.maxX() && headX - body.maxX() < 4 * gap;
            }
            if (before && after) return new ClefGlyph(body.maxX(), ScoreNoteEvent.CLEF_TREBLE);
        }
        return null;
    }

    static boolean clippedTrebleInk(byte[] ink, int width, int height, int x, float top, float gap) {
        if (x < gap * 1.5f || x >= width - gap * 1.5f || top < gap || top + 3.25f * gap >= height)
            return false;
        int eye = 0, coil = 0, curl = 0;
        for (int dy = Math.round(.23f * gap); dy < .65f * gap; dy++) {
            if (ClefFrameEvidence.splitClefStroke(ink, width, x, Math.round(top) - dy,
                    gap, -.25f, .4f, .77f, 1.25f)) eye++;
            if (ClefFrameEvidence.splitClefStroke(ink, width, x, Math.round(top + gap * 2) + dy,
                    gap, -1.35f, -.75f, -.15f, .10f)) coil++;
            int y = Math.round(top + gap * 3) + dy;
            if (y < height && ClefFrameEvidence.splitClefStroke(ink, width, x, y,
                    gap, -1.25f, -.62f, .7f, 1.25f)) curl++;
        }
        return eye >= gap * .16f && coil >= gap * .14f && curl >= gap * .12f;
    }

    private static void addReducedTrebleChanges(List<ClefGlyph> clefs, List<Component> glyphs,
            List<DetectedNote> notes, Staff[] noteStaffs, Staff staff, byte[] labels, byte[] gray,
            byte[] source, int width, int height) {
        if (source == null || gray == null || source.length != gray.length || staff.count != 2
                || clefs.stream().noneMatch(c -> c.clef() == ScoreNoteEvent.CLEF_BASS)) return;
        for (Component glyph : glyphs) {
            if (clefs.stream().anyMatch(c -> c.x() >= glyph.minX() && c.x() <= glyph.maxX())) continue;
            var prior = clefs.stream().filter(c -> c.x() < glyph.minX())
                    .max(Comparator.comparingDouble(ClefGlyph::x)).orElse(null);
            if (prior == null || prior.clef() != ScoreNoteEvent.CLEF_BASS) continue;
            var printed = headerPrintedFrame(staff, glyph.centerX());
            boolean reduced = CompactTrebleClef.matchesReduced(labels, gray, width, height,
                    glyph.minX(), glyph.minY(), glyph.maxX(), glyph.maxY(), printed.pitchBottom, printed.pitchGap)
                    && (source == gray || CompactTrebleClef.matchesReduced(labels, source, width, height,
                            glyph.minX(), glyph.minY(), glyph.maxX(), glyph.maxY(), printed.pitchBottom, printed.pitchGap));
            if (!reduced && (staff.index != 1 || source == gray
                    || !CompactTrebleClef.matchesRuleClosedReduced(labels, gray, width, height,
                            glyph.minX(), glyph.minY(), glyph.maxX(), glyph.maxY(), printed.pitchBottom, printed.pitchGap)
                    || !CompactTrebleClef.matchesRuleClosedReduced(labels, source, width, height,
                            glyph.minX(), glyph.minY(), glyph.maxX(), glyph.maxY(), printed.pitchBottom, printed.pitchGap)))
                continue;
            for (int i = 0; i < notes.size(); i++) {
                float distance = notes.get(i).head().centerX() - glyph.maxX();
                if (noteStaffs[i] != staff || notes.get(i).event().kind() != ScoreNoteEvent.Kind.PITCHED
                        || distance <= 0 || distance > printed.pitchGap * 4) continue;
                clefs.add(new ClefGlyph(glyph.maxX(), ScoreNoteEvent.CLEF_TREBLE));
                break;
            }
        }
    }

    // In handwritten ensembles the semantic clef body can span a wide loop
    // or stop short of the two dots. Never turn a staff index into a witness.
    private static ClefGlyph ensembleOpening(List<Staff> staffs, Staff staff, List<Component> glyphs,
            byte[] labels, byte[] gray, byte[] source, int width, int height, float firstNoteX) {
        if (staff.count < 3 || staffs.size() <= staff.count || firstNoteX >= width
                || source == gray || !sameRaster(gray, source) || gray.length != (long) width * height
                || labels == null || labels.length != gray.length) return null;
        ClefGlyph found = null;
        for (var body : glyphs) {
            if (body.maxX() >= firstNoteX || body.minX() > width * .22f
                    || Math.abs(body.centerY() - staff.top) > 4 * staff.gap) continue;
            var local = headerPrintedFrame(staff, body.centerX());
            float gap = local.gap, w = body.maxX() - body.minX() + 1, h = body.maxY() - body.minY() + 1;
            if (!(gap >= 10 && gap <= 32) || firstNoteX - body.maxX() < 2 * gap
                    || firstNoteX - body.maxX() > gap * 10) continue;
            ClefGlyph mark = null;
            if (wideEnsembleLoop(body, local, gray, source, width, height)) {
                for (var other : staffs) {
                    if (other == staff || other.count != staff.count || other.index != staff.index) continue;
                    for (var peer : glyphs) {
                        if (Math.abs(peer.minX() - body.minX()) > gap || Math.abs(peer.centerY() - other.top) > gap * 4)
                            continue;
                        var frame = headerPrintedFrame(other, peer.centerX());
                        if (Math.abs(gap - frame.gap) < gap * .12f
                                && wideEnsembleLoop(peer, frame, gray, source, width, height)) {
                            mark = new ClefGlyph(body.maxX(), ScoreNoteEvent.CLEF_TREBLE);
                            break;
                        }
                    }
                    if (mark != null) break;
                }
            } else if (w >= gap * 1.35f && w <= gap * 2.6f && h >= gap * 2.3f && h <= gap * 3.6f
                    && body.area() >= gap * gap && Math.abs(body.minY() - local.top) <= .45f * gap) {
                var candidate = new AccidentalCandidate(body, OmrMeasurePostProcessor.CLEF_OR_KEY);
                if (AccidentalPitchCenters.isSharpGlyph(labels, width, height, candidate, gap)
                        || AccidentalPitchCenters.isFlatGlyph(labels, width, height, candidate, gap)
                        || AccidentalPitchCenters.isNaturalGlyph(labels, width, height, candidate, gap)) continue;
                var frame = new Staff(body.minY(), body.minY() + 4 * gap, gap);
                int edge = ClefFrameEvidence.ruleTouchingBassEnd(gray, source, width, height, body.minX(),
                        body.maxX() + Math.round(.2f * gap), frame);
                if (edge > body.maxX() + .55f * gap && edge < firstNoteX - gap
                        && ensembleDot(labels, width, edge, body.minY() + .5f * gap, gap)
                        && ensembleDot(labels, width, edge, body.minY() + 1.5f * gap, gap))
                    mark = new ClefGlyph(edge, ScoreNoteEvent.CLEF_BASS);
            }
            if (mark == null) continue;
            if (found != null) return null;
            found = mark;
        }
        return found;
    }

    private static boolean ensembleDot(byte[] labels, int width, int edge, float y, float gap) {
        int votes = 0;
        for (int row = Math.round(y - .21f * gap); row <= y + .21f * gap; row++)
            for (int x = edge - Math.round(.22f * gap); x <= edge; x++)
                if (labels[row * width + x] == OmrMeasurePostProcessor.SYMBOL) votes++;
        return votes >= .035f * gap * gap;
    }

    private static boolean wideEnsembleLoop(Component body, Staff frame, byte[] gray, byte[] raw,
            int width, int height) {
        float g = frame.gap, w = body.maxX() - body.minX() + 1;
        if (w < 3.4f * g || w > 4.6f * g || body.area() < g * g * 3
                || body.minY() > frame.top - .3f * g || body.minY() < frame.top - 2.65f * g
                || body.maxY() < frame.bottom + .65f * g || body.maxY() > frame.bottom + 2.4f * g) return false;
        int span = Math.round(3.2f * g);
        int bottom = Math.max(body.maxY(), Math.round(frame.top + 5.2f * g));
        // A spanning bracket or a detached curl can widen either side of the mask.
        for (int left : new int[]{body.minX(), body.maxX() - span}) {
            var a = ChoralTreble.readTallOpening(gray, width, height, left, body.minY(),
                    left + span, bottom, frame.top, g);
            if (a == null || a.dots()) continue;
            var b = ChoralTreble.readTallOpening(raw, width, height, left, body.minY(),
                    left + span, bottom, frame.top, g);
            if (b != null && !b.dots()) return true;
        }
        return false;
    }

    /** A curved opening can shift all five rules locally by a fraction of a space. */
    private static Staff alignedBassHeader(Component body, byte[] labels, byte[] gray,
            byte[] source, int width, int height, Staff printed, float firstNoteX) {
        if (ClefFrameEvidence.provesLocalBassHeader(body, labels, gray, source, width, height, printed, firstNoteX))
            return printed;
        float gap = printed.pitchGap, top = printed.pitchBottom - 4 * gap;
        float shift = Math.abs(body.minY() - top);
        if (source == gray || gray == null || gray.length != source.length || gap < 6
                || shift < .18f * gap || shift > .65f * gap
                || body.area() < 2.1f * gap * gap || body.maxY() - body.minY() + 1 < 3.6f * gap
                || body.maxY() - body.minY() + 1 > 4.2f * gap
                || firstNoteX - body.maxX() < 1.2f * gap || firstNoteX - body.maxX() > 11 * gap)
            return null;
        int left = body.minX(), right = Math.min(width - 1, body.maxX() + Math.round(1.5f * gap));
        if (left < 0 || right - left < 3 * gap || right - left > 4.4f * gap) return null;
        // Fit the five strongest jointly inked rows. A single curl or ledger cannot
        // supply the missing phase, and the fit alone never establishes a clef.
        int[] rows = new int[5];
        int sum = 0, slope = 0;
        for (int line = 0; line < 5; line++) {
            int center = Math.round(body.minY() + line * gap), radius = Math.round(.22f * gap);
            int best = 0;
            for (int y = Math.max(0, center - radius); y <= Math.min(height - 1, center + radius); y++) {
                int support = 0;
                for (int x = left; x <= right; x++) {
                    int index = y * width + x;
                    if ((gray[index] & 255) < 165 && (source[index] & 255) < 165) support++;
                }
                if (support > best) {
                    best = support;
                    rows[line] = y;
                }
            }
            if (best < .54f * (right - left + 1)) return null;
            sum += rows[line];
            slope += (line - 2) * rows[line];
        }
        float spacing = slope / 10f, first = sum / 5f - 2 * spacing;
        if (Math.abs(spacing - gap) > .08f * gap || Math.abs(first - top) > .65f * gap) return null;
        for (int line = 0; line < 5; line++)
            if (Math.abs(rows[line] - first - line * spacing) > .12f * gap) return null;
        Staff aligned = new Staff(first, first + 4 * spacing, spacing);
        return ClefFrameEvidence.provesLocalBassHeader(body, labels, gray, source, width, height, aligned, firstNoteX)
                ? aligned : null;
    }

    /** Trust a shifted F-clef header only when two following columns prove the same staff. */
    private static Staff displacedBassHeader(
            Component glyph, Staff staff, List<DetectedNote> notes, Staff[] noteStaffs,
            byte[] gray, int width, int height) {
        if (gray == null || staff.count != 2) return null;
        var current = headerPrintedFrame(staff, glyph.centerX());
        float gap = current.gap;
        float difference = Math.abs(glyph.minY() - current.top);
        int glyphWidth = glyph.maxX() - glyph.minX() + 1, glyphHeight = glyph.maxY() - glyph.minY() + 1;
        if (difference < gap * .8f || difference > gap * 1.55f
                || glyphWidth < gap * 1.7f || glyphWidth > gap * 2.55f
                || glyphHeight < gap * 2.65f || glyphHeight > gap * 3.65f
                || glyph.area() < gap * 1.8f * gap) return null;
        float firstNote = width;
        for (int i = 0; i < notes.size(); i++)
            if (noteStaffs[i] == staff) firstNote = Math.min(firstNote, notes.get(i).head().minX());
        float reserve = firstNote - glyph.maxX();
        if (reserve < gap * 4.4f || reserve > gap * 15) return null;
        float hint = glyph.minY() + 4 * gap;
        var near = PrintedDirectionStaff.printedRules(gray, width, height, glyph.maxX() + gap * 2, hint, gap);
        var far = PrintedDirectionStaff.printedRules(gray, width, height, glyph.maxX() + gap * 4, hint, gap);
        if (near == null || far == null || Math.abs(near[0] - far[0]) > gap * .14f
                || Math.abs(near[1] - far[1]) > gap * .07f) return null;
        float bottom = (near[0] + far[0]) * .5f;
        float localGap = (near[1] + far[1]) * .5f;
        var physical = new Staff(bottom - 4 * localGap, bottom, localGap);
        return rawBassClef(glyph, gray, width, height, physical, true) ? physical : null;
    }

    /** Confirm a bass return after a played treble passage when a nearby rest joins one dot. */
    private static void addDarkCoreBassReturns(
            List<ClefGlyph> clefs, List<Component> glyphs, List<DetectedNote> notes, Staff[] noteStaffs,
            Staff staff, byte[] gray, byte[] source, int width, int height) {
        if (staff.count != 2 || staff.index != 1 || gray == null || source == null
                || source.length != gray.length
                || clefs.stream().noneMatch(clef -> clef.clef() == ScoreNoteEvent.CLEF_TREBLE)) return;
        for (Component glyph : glyphs) {
            if (clefs.stream().anyMatch(clef -> clef.x() >= glyph.minX() && clef.x() <= glyph.maxX())) continue;
            var prior = clefs.stream().filter(clef -> clef.x() < glyph.minX())
                    .max(Comparator.comparingDouble(ClefGlyph::x)).orElse(null);
            if (prior == null || prior.clef() != ScoreNoteEvent.CLEF_TREBLE) continue;
            var printed = headerPrintedFrame(staff, glyph.centerX());
            float gap = printed.pitchGap;
            float bodyWidth = glyph.maxX() - glyph.minX() + 1;
            float bodyHeight = glyph.maxY() - glyph.minY() + 1;
            if (bodyWidth < gap * 1.25f || bodyWidth > gap * 2.5f
                    || bodyHeight < gap * 2.15f || bodyHeight > gap * 3.35f
                    || glyph.area() < gap * gap * .72f
                    || Math.abs(glyph.minY() - printed.top) > gap * .45f) continue;
            boolean before = false, after = false;
            for (int i = 0; i < notes.size(); i++) {
                if (noteStaffs[i] != staff || notes.get(i).event().kind() != ScoreNoteEvent.Kind.PITCHED)
                    continue;
                var head = notes.get(i).head();
                before |= head.minX() > prior.x() && head.maxX() < glyph.minX();
                after |= head.minX() > glyph.maxX() && head.centerX() - glyph.maxX() <= gap * 4;
            }
            if (!before || !after || !bassClefDarkCores(glyph, gray, width, height, printed)
                    || source != gray && !bassClefDarkCores(glyph, source, width, height, printed))
                continue;
            float upper = bassTailCenter(gray, width, height, glyph.minX(), glyph.maxX(),
                    printed.top, gap, 1.78f, 2.24f);
            float lower = bassTailCenter(gray, width, height, glyph.minX(), glyph.maxX(),
                    printed.top, gap, 2.35f, 2.90f);
            if (lower < upper - gap * .31f)
                clefs.add(new ClefGlyph(glyph.maxX(), ScoreNoteEvent.CLEF_BASS));
        }
    }

    /**
     * Engraved bass-clef dots can touch a staff rule or the incoming bar. Check their dark centers
     * against the surrounding white space, and independently require the clef's left-turning tail.
     */
    private static void addRuleTouchingBassReturns(
            List<ClefGlyph> clefs, List<Component> glyphs, List<DetectedNote> notes, Staff[] noteStaffs,
            Staff staff, int inherited, byte[] gray, byte[] source, int width, int height) {
        if (staff.count != 2 || staff.index != 1 || gray == null || source == null
                || source.length != gray.length || inherited != ScoreNoteEvent.CLEF_TREBLE
                        && clefs.stream().noneMatch(clef -> clef.clef() == ScoreNoteEvent.CLEF_TREBLE))
            return;
        for (Component glyph : glyphs) {
            if (clefs.stream().anyMatch(clef -> clef.x() >= glyph.minX() && clef.x() <= glyph.maxX())) continue;
            var prior = clefs.stream().filter(clef -> clef.x() < glyph.minX())
                    .max(Comparator.comparingDouble(ClefGlyph::x)).orElse(null);
            if ((prior == null ? inherited : prior.clef()) != ScoreNoteEvent.CLEF_TREBLE) continue;
            Staff frame = headerPrintedFrame(staff, glyph.centerX());
            float gap = frame.gap;
            int bodyWidth = glyph.maxX() - glyph.minX() + 1, bodyHeight = glyph.maxY() - glyph.minY() + 1;
            if (gap < 8 || gap > 34 || bodyWidth < gap * 1.14f || bodyWidth > gap * 2.75f
                    || bodyHeight < gap * 1.40f || bodyHeight > gap * 3.55f
                    || glyph.area() < gap * gap * .47f || glyph.minY() < frame.top - gap * .30f
                    || glyph.minY() > frame.top + gap * .82f) continue;
            int right = glyph.maxX();
            for (int x = glyph.minX() + Math.round(gap * 1.25f); x < right; x++)
                if (SignatureCancellationInk.fullStaffRule(gray, width, height, x, frame, 160)) {
                    right = x - 1;
                    break;
                }
            int end = ClefFrameEvidence.ruleTouchingBassEnd(gray, source, width, height, glyph.minX(), right, frame);
            if (end < 0) continue;
            boolean before = false, after = false;
            for (int i = 0; i < notes.size(); i++) {
                if (noteStaffs[i] != staff || notes.get(i).event().kind() != ScoreNoteEvent.Kind.PITCHED)
                    continue;
                var head = notes.get(i).head();
                before |= head.centerX() < glyph.minX() && glyph.minX() - head.centerX() <= gap * 4f
                        && (prior == null || head.centerX() > prior.x());
                after |= head.centerX() > end && head.centerX() - end <= gap * 3.7f;
            }
            if (before && after) clefs.add(new ClefGlyph(end, ScoreNoteEvent.CLEF_BASS));
        }
    }

    private static boolean isolatedClefTransfer(List<DetectedNote> notes, DetectedNote target) {
        boolean ledger = false;
        for (var other : notes) {
            if (other == target || other.event().measureIndex() != target.event().measureIndex()
                    || other.event().staffIndex() != target.event().staffIndex()) continue;
            float dx = (target.head().centerX() - other.head().centerX()) / target.staffGap();
            if (dx < 2.6f) return false;
            if (dx < 5.5f && other.event().staffStep() > 8) ledger = true;
        }
        return ledger;
    }

    // A tiny treble cue can fragment at every staff rule. The upper
    // loop, descending bridge, bowl and hanging tail must all survive
    // before a separately printed return to bass can close the passage.
    static boolean brokenTrebleReturn(byte[] labels, byte[] gray, byte[] raw, int w, int h, int x, Staff frame) {
        float g = frame.gap;
        int y = Math.round(frame.bottom);
        if (!sameRaster(gray, raw) || !sameRaster(gray, labels) || gray.length != (long) w * h
                || !(g >= 12 && g <= 28) || x < 3*g || x + 4*g >= w || y < 5*g || y + 2*g >= h)
            return false;
        if (!clefBand(labels, gray, raw, w, x, y, g, -2.7f, -1.3f, .36f, 1.38f, .24f)
                || !clefBand(labels, gray, raw, w, x, y, g, -1.55f, -.86f, -2.95f, -2.12f, .08f)
                || !clefBand(labels, gray, raw, w, x, y, g, -2.74f, -.84f, -.95f, -.25f, .1f)) return false;
        int bridge = 0;
        for (int row = Math.round(y - 1.82f*g); row <= y - 1.28f*g; row++) {
            int dark = 0;
            for (int col = Math.round(x - 2.34f*g); col <= x - 1.54f*g; col++) {
                int p = row*w + col;
                if ((gray[p]&255) < 155 && (raw[p]&255) < 155) dark++;
            }
            if (dark >= .28f*g) bridge++;
        }
        if (bridge < .26f*g) return false;
        for (int cx = Math.round(x + 2.1f*g); cx < x + 6*g && cx < w - 2*g; cx++)
            if (ClefFrameEvidence.reducedBassEnd(gray, raw, w, h, cx, frame) > cx + .45f*g) return true;
        return false;
    }

    private static boolean clefBand(byte[] labels, byte[] gray, byte[] raw, int w, int x, int y, float g,
            float left, float right, float top, float bottom, float area) {
        int marked = 0, dark = 0;
        for (int row = Math.round(y+g*top); row <= y+g*bottom; row++)
            for (int col = Math.round(x+g*left); col <= x+g*right; col++) {
                int p = row*w + col;
                if (labels[p] != OmrMeasurePostProcessor.CLEF_OR_KEY) continue;
                marked++;
                if ((gray[p]&255) < 155 && (raw[p]&255) < 155) dark++;
            }
        return marked >= area*g*g && dark >= .35f*area*g*g;
    }

    private static boolean bassClefDarkCores(Component glyph, byte[] gray, int width, int height, Staff printed) {
        return BassClefHeaders.rawBassClef(glyph, gray, width, height, printed, true, 110)
                || BassClefHeaders.rawBassClef(glyph, gray, width, height, printed, true, 125);
    }

    /** Recover a treble return whose crown shares a label with the next upright glyph. */
    private static void addFragmentedUpperTrebleReturns(
            List<ClefGlyph> clefs, List<Component> glyphs, List<DetectedNote> notes, Staff[] noteStaffs,
            Staff staff, int inherited, byte[] labels, byte[] gray, byte[] source, int width, int height) {
        if (staff.count != 2 || staff.index != 0 || gray == null || source == null
                || source.length != gray.length
                || inherited != ScoreNoteEvent.CLEF_BASS
                        && clefs.stream().noneMatch(clef -> clef.clef() == ScoreNoteEvent.CLEF_BASS)) return;
        for (var body : glyphs) {
            float gap = staff.pitchGap;
            int bodyWidth = body.maxX() - body.minX() + 1, bodyHeight = body.maxY() - body.minY() + 1;
            if (bodyWidth < gap * 1.65f || bodyWidth > gap * 2.4f
                    || bodyHeight < gap * 2.75f || bodyHeight > gap * 3.55f
                    || body.area() < gap * 1.85f * gap
                    || clefs.stream().anyMatch(clef -> clef.x() >= body.minX() && clef.x() <= body.maxX()))
                continue;
            var prior = clefs.stream().filter(clef -> clef.x() < body.minX())
                    .max(Comparator.comparingDouble(ClefGlyph::x)).orElse(null);
            int previous = prior == null ? inherited : prior.clef();
            if (previous != ScoreNoteEvent.CLEF_BASS) continue;
            float previousX = prior == null ? -1 : prior.x();
            var printed = headerPrintedFrame(staff, body.centerX());
            if (Math.abs(body.minY() - (printed.pitchBottom - 2 * printed.pitchGap))
                    > printed.pitchGap * .45f) continue;
            boolean before = false, after = false;
            for (int i = 0; i < notes.size(); i++) {
                if (noteStaffs[i] != staff || notes.get(i).event().kind() != ScoreNoteEvent.Kind.PITCHED)
                    continue;
                var head = notes.get(i).head();
                before |= head.minX() > previousX && head.maxX() < body.minX();
                after |= head.centerX() > body.maxX() && head.centerX() - body.maxX() <= gap * 3;
            }
            if (!before || !after) continue;
            var caps = glyphs.stream().filter(cap -> cap != body
                    && cap.minX() > body.minX() + gap * .60f && cap.minX() < body.minX() + gap * 1.20f
                    && cap.maxX() >= body.maxX() - gap * .18f && cap.maxX() <= body.maxX() + gap * .45f
                    && Math.abs(cap.maxY() - body.minY()) < gap * .40f
                    && cap.minY() < printed.pitchBottom - printed.pitchGap * 4.6f)
                    .toList();
            if (caps.size() != 1) continue;
            var cap = caps.get(0);
            if (CompactTrebleClef.matchesFragmentedReturn(labels, gray, width, height,
                        body.minX(), body.minY(), body.maxX(), body.maxY(), cap.minY(), cap.maxX(),
                        printed.pitchBottom, printed.pitchGap)
                    && (gray == source || CompactTrebleClef.matchesFragmentedReturn(
                        labels, source, width, height, body.minX(), body.minY(), body.maxX(), body.maxY(),
                        cap.minY(), cap.maxX(), printed.pitchBottom, printed.pitchGap)))
                clefs.add(new ClefGlyph(body.maxX(), ScoreNoteEvent.CLEF_TREBLE));
        }
    }

    /** A merged treble-shaped box can be owned entirely by previously proved inline sharps. */
    private static boolean inlineSignatureOwnsClefBox(
            Component box, List<Component> signature, byte[] labels, byte[] gray, byte[] source,
            int width, int height, float gap) {
        if (signature.isEmpty() || gray == null || source == null || gray.length != source.length
                || box.maxX() - box.minX() + 1 > gap * 7 || box.maxY() - box.minY() + 1 > gap * 7
                || signature.stream().noneMatch(owner -> ClefFrameEvidence.boxesIntersect(box, owner))) return false;
        var run = EnsembleKeySignatures.splitSignatureSharpRun(labels, width, height,
                new AccidentalCandidate(box, OmrMeasurePostProcessor.CLEF_OR_KEY), gap, 7);
        return run.size() >= 3 && run.stream().allMatch(sharp -> {
            var owner = sharp.component();
            // The source-plane antialiasing can extend one pixel outside the semantic box.
            return signature.contains(owner)
                    && provesBoundedSharpInk(gray, width, height, owner.centerX(), owner.centerY(),
                            gap, owner.minX(), owner.maxX())
                    && (source == gray || provesBoundedSharpInk(source, width, height, owner.centerX(),
                            owner.centerY(), gap, owner.minX() - 1, owner.maxX() + 1));
        });
    }

    /** Joined signature sharps can occupy a G-clef bounding box. */
    private static void excludeMergedOpeningSharps(
            List<ClefGlyph> clefs, List<Component> glyphs, byte[] labels, byte[] gray,
            byte[] source, int width, int height, float gap, float firstNote) {
        var basses = clefs.stream().filter(c -> c.clef() == ScoreNoteEvent.CLEF_BASS).toList();
        if (basses.isEmpty()) return;
        clefs.removeIf(clef -> clef.clef() == ScoreNoteEvent.CLEF_TREBLE && clef.x() < firstNote
                && glyphs.stream().anyMatch(glyph -> {
                    int glyphHeight = glyph.maxY() - glyph.minY() + 1;
                    int glyphWidth = glyph.maxX() - glyph.minX() + 1;
                    if (glyph.maxX() != clef.x() || glyphHeight > gap * 7 || glyphWidth > gap * 7
                            || basses.stream().noneMatch(bass -> glyph.minX() - bass.x() >= gap * .5f
                                    && glyph.minX() - bass.x() <= gap * 1.8f)) return false;
                    int maximum = Math.min(7, Math.max(2, Math.round(glyphWidth / gap) + 1));
                    var run = EnsembleKeySignatures.splitSignatureSharpRun(labels, width, height,
                            new AccidentalCandidate(glyph, (byte) 0), gap, maximum);
                    int minimum = glyphHeight > gap * 5.2f ? 3 : 2;
                    if (run.size() < minimum || run.size() > 2
                            && (run.get(0).component().minX() - glyph.minX() > gap * .25f
                                    || glyph.maxX() - run.get(run.size() - 1).component().maxX() > gap * .25f))
                        return false;
                    return run.stream().allMatch(sharp -> {
                        var box = sharp.component();
                        return provesBoundedSharpInk(gray, width, height, box.centerX(), box.centerY(),
                                gap, box.minX(), box.maxX())
                                && provesBoundedSharpInk(source, width, height, box.centerX(), box.centerY(),
                                        gap, box.minX(), box.maxX());
                    });
                }));
    }

    private static ClefGlyph openingBassClef(Component curl, Staff staff, List<Component> glyphs,
            byte[] labels, byte[] gray, int width, int height) {
        Staff frame = headerPrintedFrame(staff, curl.centerX());
        float gap = frame.gap;
        if (gray == null || Math.abs(curl.minY() - frame.top) > gap * .45f
                || curl.centerY() < frame.top || curl.centerY() > frame.top + gap * .8f)
            return null;
        for (var stem : glyphs) {
            if (stem.minX() <= curl.minX() || stem.minX() > curl.maxX() + 1
                    || stem.maxX() < curl.maxX() + gap * .4f
                    || stem.maxX() - curl.minX() > gap * 2.8f
                    || stem.minY() > curl.maxY() || stem.maxY() < frame.top + gap * 2)
                continue;
            var body = new Component(stem.area() + curl.area(), curl.minX(), stem.maxX(),
                    Math.min(stem.minY(), curl.minY()), Math.max(stem.maxY(), curl.maxY()),
                    (stem.centerX() + curl.centerX()) * .5f, (stem.centerY() + curl.centerY()) * .5f);
            if (rawBassClef(body, labels, gray, width, height, frame))
                return new ClefGlyph(body.maxX(), ScoreNoteEvent.CLEF_BASS);
        }
        return null;
    }

    /** Prove a printed cue-sized F clef and its later G clef before changing the staff's pitch stream. */
    private static Component splitClefPair(
            Staff staff, List<Component> glyphs, List<DetectedNote> notes, Staff[] noteStaffs,
            List<ClefGlyph> clefs, byte[] labels, byte[] gray, int width, int height) {
        if (gray == null || staff.count != 2) return null;
        for (var glyph : glyphs) {
            if (!nearStaff(glyph.centerY(), staff, staff.gap * .5f)) continue;
            var curl = splitCueBassOwner(glyph, staff, notes, noteStaffs, labels, gray, width, height);
            if (curl == null || clefs.stream().anyMatch(clef -> Math.abs(clef.x() - glyph.maxX()) < staff.gap * .6f))
                continue;
            Component firstReturn = null;
            for (var returnGlyph : glyphs) {
                if (returnGlyph.minX() <= glyph.maxX() || !nearStaff(returnGlyph.centerY(), staff, 0)
                        || firstReturn != null && returnGlyph.minX() >= firstReturn.minX()) continue;
                Staff frame = headerPrintedFrame(staff, returnGlyph.centerX());
                if (CompactTrebleClef.matchesReturnCue(labels, gray, width, height,
                        returnGlyph.minX(), returnGlyph.minY(), returnGlyph.maxX(), returnGlyph.maxY(),
                        frame.pitchBottom, frame.pitchGap)) firstReturn = returnGlyph;
            }
            if (firstReturn != null) {
                clefs.add(new ClefGlyph(glyph.maxX(), ScoreNoteEvent.CLEF_BASS));
                clefs.add(new ClefGlyph(firstReturn.maxX(), ScoreNoteEvent.CLEF_TREBLE));
                return curl;
            }
        }
        return null;
    }

    private static boolean nearStaff(float y, Staff staff, float margin) {
        return y >= staff.top - margin && y <= staff.bottom + margin;
    }

    private static Component splitCueBassOwner(
            Component glyph, Staff staff, List<DetectedNote> notes, Staff[] noteStaffs,
            byte[] labels, byte[] gray, int width, int height) {
        Staff frame = headerPrintedFrame(staff, glyph.centerX());
        float gap = frame.gap;
        int glyphWidth = glyph.maxX() - glyph.minX() + 1, glyphHeight = glyph.maxY() - glyph.minY() + 1;
        if (glyphWidth < gap * .64f || glyphWidth > gap * 1.05f
                || glyphHeight < gap * 1.65f || glyphHeight > gap * 2.25f
                || glyph.area() < gap * gap * .6f
                || Math.abs(glyph.minY() - frame.top) > gap * .35f) return null;
        var mask = new AccidentalCandidate(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY);
        if (AccidentalPitchCenters.isSharpGlyph(labels, width, height, mask, gap)) return null;

        float cueGap = gap * .82f, cueTop = frame.top + gap - cueGap;
        int left = Math.round(glyph.maxX() - 2.05f * cueGap);
        var shape = new Component(glyph.area(), left, glyph.maxX(), glyph.minY(),
                Math.round(glyph.maxY() + gap * .48f), glyph.centerX(), glyph.centerY());
        if (!rawBassClef(shape, gray, width, height, new Staff(cueTop, cueTop + 4 * cueGap, cueGap), true))
            return null;
        float upper = bassTailCenter(gray, width, height, left, glyph.maxX(), cueTop, cueGap, 1.78f, 2.24f);
        float lower = bassTailCenter(gray, width, height, left, glyph.maxX(), cueTop, cueGap, 2.35f, 2.90f);
        if (!(lower < upper - cueGap * .37f)) return null;
        Component curl = null;
        boolean matchingAttack = false;
        for (int i = 0; i < notes.size(); i++) {
            if (noteStaffs[i] != staff) continue;
            Component head = notes.get(i).head();
            if (head.centerX() >= left && head.centerX() < glyph.minX()
                    && head.maxX() < glyph.minX() + gap * .16f
                    && head.centerY() > frame.top + gap * .32f && head.centerY() < frame.top + gap * 1.12f
                    && head.maxY() - head.minY() + 1 <= gap * 1.12f
                    && StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap) == null) {
                if (curl != null) return null;
                curl = head;
            }
            if (head.centerX() > glyph.maxX() + gap * .95f && head.centerX() < glyph.maxX() + gap * 2.4f
                    && StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap) != null) matchingAttack = true;
        }
        return matchingAttack ? curl : null;
    }

    /** A cue-sized bass tail can cross a staff rule and lose its lower-left classified tip. */
    private static Component joinCueBassTail(Component body, List<Component> glyphs, Staff staff) {
        float g = staff.gap;
        if (body.maxY() - body.minY() < g * 1.8f
                || body.maxY() - body.minY() > g * 3f
                || body.maxX() - body.minX() < g * .9f
                || body.maxX() - body.minX() > g * 1.7f
                || Math.abs(body.minY() - staff.top) > g * .65f) return body;
        Component joined = body;
        for (Component part : glyphs)
            if (part != body
                    && part.minX() >= body.minX() - g * 1.5f
                    && part.maxX() <= body.maxX()
                    && part.minY() >= body.minY()
                    && part.maxY() <= staff.top + g * 3.7f
                    && part.area() <= body.area() * .4f
                    && part.maxY() >= staff.top + g * .7f) {
                int area = joined.area() + part.area();
                joined =
                        new Component(
                                area,
                                Math.min(joined.minX(), part.minX()),
                                Math.max(joined.maxX(), part.maxX()),
                                Math.min(joined.minY(), part.minY()),
                                Math.max(joined.maxY(), part.maxY()),
                                (joined.centerX() * joined.area() + part.centerX() * part.area()) / area,
                                (joined.centerY() * joined.area() + part.centerY() * part.area()) / area);
            }
        return joined;
    }

    /** An in-row treble change is smaller, but its G curl still owns the second staff line. */
    private static Component joinCueTreble(Component body, List<Component> glyphs, Staff staff) {
        float gap = staff.pitchGap, bottom = staff.pitchBottom, top = bottom - 4 * gap;
        if (body.maxY() - body.minY() < gap * 2.6f
                || body.maxY() - body.minY() > gap * 4.1f
                || body.maxX() - body.minX() < gap * .9f
                || body.maxX() - body.minX() > gap * 1.55f
                || Math.abs(body.minY() - top) > gap * .3f
                || body.maxY() < bottom - gap * .8f
                || body.maxY() > bottom) return null;
        Component joined = body;
        for (Component part : glyphs)
            if (part != body
                    && part.minX() >= body.minX() - gap * .55f
                    && part.maxX() <= body.maxX() + gap * .55f
                    && part.minY() >= top - gap * .75f
                    && part.maxY() <= bottom + gap * 1.3f
                    && part.minY() < body.maxY()
                    && part.maxY() > body.minY()) {
                int area = joined.area() + part.area();
                joined =
                        new Component(
                                area,
                                Math.min(joined.minX(), part.minX()),
                                Math.max(joined.maxX(), part.maxX()),
                                Math.min(joined.minY(), part.minY()),
                                Math.max(joined.maxY(), part.maxY()),
                                (joined.centerX() * joined.area() + part.centerX() * part.area()) / area,
                                (joined.centerY() * joined.area() + part.centerY() * part.area()) / area);
            }
        float gh = joined.maxY() - joined.minY() + 1, gw = joined.maxX() - joined.minX() + 1;
        if (joined == body
                || gh < gap * 4.7f
                || gh > gap * 6.4f
                || gw < gap * 1.65f
                || gw > gap * 2.65f
                || joined.area() < gap * gap * 2.4f
                || joined.maxY() < bottom + gap * .6f
                || joined.minY() > top + gap * .1f
                || Math.abs(joined.centerY() - (bottom - gap * 1.5f)) > gap * .65f) return null;
        return joined;
    }

    private static Component bassBodyBelowOctave(
            Component source, byte[] labels, int width, int height, Staff staff) {
        int top = Math.max(source.minY(), Math.round(staff.pitchBottom - 4 * staff.pitchGap));
        int area = 0, minX = width, maxX = -1, minY = height, maxY = -1;
        long sx = 0, sy = 0;
        for (int y = Math.max(0, top); y <= Math.min(height - 1, source.maxY()); y++)
            for (int x = Math.max(0, source.minX()); x <= Math.min(width - 1, source.maxX()); x++)
                if (labels[y * width + x] == OmrMeasurePostProcessor.CLEF_OR_KEY) {
                    area++;
                    sx += x;
                    sy += y;
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
        return area == 0
                ? null
                : new Component(area, minX, maxX, minY, maxY, sx / (float) area, sy / (float) area);
    }

    /** Recover the bass body when the semantic clef region has swallowed a detached dot. */
    private static boolean rawBassClefWithMergedDot(
            Component joined, byte[] labels, byte[] gray, int width, int height, Staff staff) {
        if (gray == null) return false;
        Staff printed = headerPrintedFrame(staff, joined.centerX());
        float gap = printed.pitchGap;
        float bodyWidth = joined.maxX() - joined.minX() + 1;
        float bodyHeight = joined.maxY() - joined.minY() + 1;
        if (gap < 7 || bodyWidth < gap * 1.7f || bodyWidth > gap * 2.8f
                || bodyHeight < gap * 2.2f || bodyHeight > gap * 3.6f
                || Math.abs(joined.minY() - printed.top) > gap * .55f
                || joined.area() < gap * gap * .9f) return false;

        int top = Math.max(0, Math.round(printed.top)), bottom = Math.min(height - 1, Math.round(printed.bottom));
        int end = Math.min(width - 1, joined.maxX() + Math.round(gap * 1.35f));
        boolean divider = false;
        for (int x = joined.maxX() + Math.max(2, Math.round(gap * .25f)); x <= end && !divider; x++)
            divider = OmrMeasurePostProcessor.verticalRuleAt(gray, width, x, top, bottom, gap);
        if (!divider) return false;

        int from = Math.max(joined.minX() + Math.round(gap * 1.1f), joined.maxX() - Math.round(gap * .72f));
        int to = joined.maxX() - Math.max(2, (int) Math.ceil(gap * .28f));
        int dotTop = Math.max(0, Math.round(printed.top + gap * .18f));
        int dotBottom = Math.min(height - 1, Math.round(printed.top + gap * 1.86f));
        for (int split = from; split <= to; split++) {
            boolean clear = true;
            for (int y = dotTop; y <= dotBottom && clear; y++)
                if (HeaderMeterInk.offHeaderStaffLine(y, printed.top, gap) && (gray[y * width + split] & 255) < 165)
                    clear = false;
            if (!clear) continue;
            var body = new Component(joined.area(), joined.minX(), split - 1, joined.minY(), joined.maxY(),
                    (joined.minX() + split - 1) * .5f, joined.centerY());
            if (rawBassClef(body, labels, gray, width, height, printed)) return true;
        }
        return false;
    }

    /** A bar can supply a C-clef spine, with bowls borrowed from two flanking attacks. */
    private static boolean crowdedClefBar(Component box, Staff staff, List<DetectedNote> notes,
            Staff[] owners, byte[] gray, int width) {
        float gap = staff.gap;
        if (box.maxX() - box.minX() + 1 > .92f * gap || box.maxY() - box.minY() < 3 * gap) return false;
        DetectedNote left = null, right = null;
        for (int i = 0; i < notes.size(); i++) {
            if (owners[i] != staff) continue;
            DetectedNote note = notes.get(i);
            Component head = note.head();
            if (note.event().kind() != ScoreNoteEvent.Kind.PITCHED || note.event().beamCount() == 0
                    || Math.abs(head.centerX() - box.centerX()) > 1.85f * gap) continue;
            if (head.maxX() < box.minX() && (left == null || head.maxX() > left.head().maxX())) left = note;
            if (head.minX() > box.maxX() && (right == null || head.minX() < right.head().minX())) right = note;
        }
        return left != null && right != null
                && right.event().measureIndex() == left.event().measureIndex() + 1
                && right.head().minX() - left.head().maxX() < gap * 1.75f
                && clefThroughStroke(gray, width, box.minX(), box.maxX(), box.minY(), box.maxY());
    }

    /** Tremolo strokes can mimic a divided F curl. Verify the stem through both chord heads. */
    private static boolean chordOwnsSplitCurl(Component box, Staff staff, List<DetectedNote> notes,
            Staff[] owners, byte[] gray, int width) {
        float gap = staff.gap;
        for (int i = 0; i < notes.size(); i++) {
            if (owners[i] != staff) continue;
            DetectedNote upper = notes.get(i);
            Component head = upper.head();
            if (upper.event().kind() != ScoreNoteEvent.Kind.PITCHED
                    || head.centerY() < box.maxY() || head.centerY() > box.maxY() + gap
                    || Math.abs(head.maxX() - box.centerX()) > .4f * gap) continue;
            for (int j = 0; j < notes.size(); j++) {
                if (owners[j] != staff) continue;
                DetectedNote lower = notes.get(j);
                if (lower.event().kind() != ScoreNoteEvent.Kind.PITCHED
                        || lower.event().measureIndex() != upper.event().measureIndex()
                        || Math.abs(lower.head().centerX() - head.centerX()) > .3f * gap
                        || lower.head().centerY() < head.centerY() + gap
                        || lower.head().centerY() > head.centerY() + 5 * gap) continue;
                if (clefThroughStroke(gray, width, Math.max(box.minX(), Math.round(head.maxX() - .35f * gap)),
                        Math.min(box.maxX(), head.maxX() + 1), box.minY(), Math.round(lower.head().centerY()))) return true;
            }
        }
        return false;
    }

    private static boolean clefThroughStroke(byte[] gray, int width, int left, int right, int top, int bottom) {
        if (gray == null || width <= 0 || top < 0 || bottom >= gray.length / width) return false;
        for (int x = Math.max(0, left); x <= right && x < width; x++) {
            int paper = 0;
            for (int y = top; y <= bottom; y++)
                if ((gray[y * width + x] & 255) >= 160 && ++paper > (bottom - top + 1) / 10) break;
            if (paper <= (bottom - top + 1) / 10) return true;
        }
        return false;
    }

    /** A bass-clef label may absorb a dot or lose both ends of its descending curl. */
    private static boolean splitBassClef(
            Component glyph, byte[] labels, byte[] gray, int width, int height, Staff staff) {
        if (gray == null) return false;
        Staff frame = headerPrintedFrame(staff, glyph.centerX());
        float gap = frame.pitchGap, top = frame.pitchBottom - 4 * gap;
        float glyphWidth = glyph.maxX() - glyph.minX() + 1, glyphHeight = glyph.maxY() - glyph.minY() + 1;
        if (glyphWidth < gap * .65f || glyphWidth > gap * 2.85f
                || glyphHeight < gap * 1.3f || glyphHeight > gap * 3.65f
                || glyph.area() < gap * gap * .5f
                || Math.abs(glyph.minY() - top) > gap * .45f) return false;
        var candidate = new AccidentalCandidate(glyph, OmrMeasurePostProcessor.CLEF_OR_KEY);
        if (AccidentalPitchCenters.isSharpGlyph(labels, width, height, candidate, gap)
                || AccidentalPitchCenters.isFlatGlyph(labels, width, height, candidate, gap)
                || AccidentalPitchCenters.isNaturalGlyph(labels, width, height, candidate, gap)) return false;

        for (int inset = 0; inset <= Math.round(gap * .6f);
                inset += Math.max(1, Math.round(gap * .15f))) {
            int right = glyph.maxX() - inset;
            int left = Math.round(right - gap * 2.05f);
            if (left <= 0 || right >= width - 1 || right < glyph.centerX() - gap * .1f) continue;
            var body = new Component(glyph.area(), left, right, glyph.minY(), glyph.maxY(),
                    glyph.centerX(), glyph.centerY());
            if (!rawBassClef(body, gray, width, height, frame, true)) continue;
            float upper = bassTailCenter(gray, width, height, left, right, top, gap, 1.78f, 2.24f);
            float lower = bassTailCenter(gray, width, height, left, right, top, gap, 2.35f, 2.90f);
            if (!(lower < upper - gap * .31f)) continue;
            // Expansion can borrow the dots and curve from neighbors of a tightly spaced natural.
            if (glyphWidth < gap * 1.10f) {
                int tolerance = Math.max(1, Math.round(gap * .14f));
                for (int offset = -tolerance; offset <= tolerance; offset++)
                    if (AccidentalPitchCenters.provesNaturalMeterInk(gray, width, height, glyph.minX(), glyph.maxX(),
                            glyph.centerY(), gap, Math.round(top) + offset)) return false;
            }
            return glyphWidth > gap * 1.2f || !AccidentalPitchCenters.isNaturalGlyph(labels, width, height, candidate, gap);
        }
        return false;
    }

    // At low resolution the two bowls can merge while the vertical spine
    // remains separate. Require the same full-height glyph on a peer system.
    private static Map<Staff, Component> ensembleAltoHeaders(List<Staff> staffs, List<Component> glyphs,
            byte[] gray, int width, int height) {
        if (glyphs.size() > 512 || staffs.size() > 64) return Map.of();
        var found = new IdentityHashMap<Staff, Component>();
        for (Staff staff : staffs) {
            float g = staff.gap;
            if (staff.count < 3 || g < 8 || g > 32) continue;
            for (Component bowl : glyphs) {
                if (bowl.maxX() > width * .25f || Math.abs(bowl.minY() - staff.top) > .45f * g
                        || Math.abs(bowl.maxY() - staff.bottom) > .45f * g
                        || bowl.maxX() - bowl.minX() < .9f * g || bowl.maxX() - bowl.minX() > 2.5f * g) continue;
                for (Component spine : glyphs) {
                    if (spine.maxX() >= bowl.minX() || bowl.minX() - spine.maxX() > .8f * g
                            || Math.abs(spine.minY() - staff.top) > .45f * g
                            || Math.abs(spine.maxY() - staff.bottom) > .45f * g
                            || spine.maxX() - spine.minX() < .35f * g || spine.maxX() - spine.minX() > 2 * g
                            || Math.abs(bowl.maxX() - spine.minX() - 3 * g) > .45f * g) continue;
                    // The inner bowls may be joined to the spine. Sample the
                    // spine itself, not the centroid of that combined component.
                    float axis = Math.min(spine.centerX(), spine.minX() + .35f * g);
                    float center = (spine.minY() + spine.maxY()) * .5f;
                    if (pairedBowls(gray, width, height, axis, center, g)
                            || pairedBowls(gray, width, height, axis + .1f*g, center, g)
                            || pairedBowls(gray, width, height, axis - .1f*g, center, g)) {
                        found.put(staff, bowl);
                        break;
                    }
                }
                if (found.containsKey(staff)) break;
            }
        }
        var peers = List.copyOf(found.keySet());
        found.keySet().removeIf(s -> peers.stream().noneMatch(t -> t != s && t.count == s.count
                && t.index == s.index && Math.abs(t.gap - s.gap) < s.gap * .15f));
        return found;
    }

    static boolean pairedBowls(byte[] gray, int width, int height, float x, float y, float gap) {
        if (x < 1 || x + 3 * gap >= width || y < 2.6f * gap || y + 2.6f * gap >= height) return false;
        for (int sign : new int[]{-1, 1}) {
            int row = Math.round(y + sign * 1.35f * gap) * width;
            int core = gray[row + Math.round(x)] & 255;
            int inner = gray[row + Math.round(x + 1.3f * gap)] & 255;
            int hole = gray[row + Math.round(x + 1.95f * gap)] & 255;
            int outer = gray[row + Math.round(x + 2.4f * gap)] & 255;
            if (core >= 125 || hole < Math.max(inner, outer) + 24
                    || (gray[Math.round(y + sign * 2.4f * gap) * width + Math.round(x)] & 255) < core + 50)
                return false;
        }
        return true;
    }

    // Left of the first notes a projected track can miss the opening by a full line.
    // Recover a complete treble only from nearby rules confirmed on both image planes.
    private static Staff curvedOpeningTreble(Component glyph, Component head, Staff staff,
            byte[] gray, byte[] source, int width, int height) {
        float gap = staff.gap;
        if (glyph.maxY() - glyph.minY() + 1 < 6 * gap || glyph.maxX() - glyph.minX() + 1 < 1.6f * gap
                || glyph.area() < gap * gap * 3 || head.centerX() - glyph.centerX() > 9 * gap
                || glyph.maxX() >= head.minX()) return null;
        Staff projected = headerPrintedFrame(staff, glyph.centerX());
        float offset = Math.abs(glyph.centerY() - projected.bottom + 2 * projected.gap);
        if (offset < gap * 1.1f || offset > gap * 2.2f) return null;
        var phase = StaffLocalRules.confirmedCurvedPhase(gray, source, width, height,
                head.centerX(), head.centerY(), head.minX(), head.maxX(), projected.bottom, gap, staff.pitchSlope);
        if (phase == null || !Float.isFinite(phase.slope()) || Math.abs(phase.slope()) < .05f) return null;
        float floor = phase.bottom() + (glyph.centerX() - head.centerX()) * phase.slope();
        Staff local = new Staff(floor - 4 * phase.gap(), floor, phase.gap());
        return Math.abs(glyph.centerY() - floor + 2 * phase.gap()) < phase.gap() * .55f
                && EnsembleKeySignatures.completeHeaderTreble(glyph, local) ? local : null;
    }

    // Event stem directions may still be unset during clef recognition.
    private static boolean clefSideStem(byte[] labels, int w, int h, Component head, float gap, int start) {
        return UpperLedgerChains.attachedStemReach(labels, w, h, head, gap, true, start) >= 1.25f * gap
                || UpperLedgerChains.attachedStemReach(labels, w, h, head, gap, false, start) >= 1.25f * gap;
    }

    /** The page-wide nearest row can be the provisional upper owner twice.
     * In a close split, let the local tracks nominate the next system. The
     * caller still has to verify its printed staff, stem and entire ledger chain. */
    static Staff followingSoloCandidate(List<Staff> staffs, Staff owner, Staff nearest, Component head) {
        if (nearest == null || owner != nearest || owner.count != 1 || owner.bottom >= head.centerY()
                || owner.pitchTrack == null) return nearest;
        Staff lower = BassLedgerEvidence.firstStaffBelow(staffs, head.centerY());
        if (lower == null || lower.count != 1 || lower.pitchTrack == null
                || lower.top - head.centerY() > lower.gap * 4.7f
                || lower.top - head.centerY() < lower.gap * 2.2f
                || lower.top - head.centerY() > head.centerY() - owner.bottom + lower.gap) return nearest;
        float[] above = owner.pitchTrack.at(head.centerX());
        float[] below = lower.pitchTrack.at(head.centerX());
        float fromUpper = head.centerY() - above[0];
        float fromLower = below[0] - 4 * below[1] - head.centerY();
        return fromLower > 0 && fromLower + below[1] * .25f < fromUpper ? lower : nearest;
    }

    /** The lower staff's actual rails and a reaching downstem outweigh incidental ink above. */
    static int followingSoloLedgerStep(
            byte[] labels, byte[] gray, byte[] source, int width, int height,
            Component head, Staff upper, Staff lower) {
        if (upper == null || lower == null || upper.count != 1 || lower.count != 1
                || upper.bottom >= head.centerY() || head.centerY() >= lower.top
                || gray == source || !sameRaster(gray, source)) return 0;
        float distance = (lower.top - head.centerY()) / lower.gap;
        if (distance < 2.2f || distance > 4.7f) return 0;
        float[] hint = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, lower, head);
        var prepared = PrintedDirectionStaff.printedRules(gray, width, height, head.centerX(), hint[0], hint[1]);
        var original = PrintedDirectionStaff.printedRules(source, width, height, head.centerX(), hint[0], hint[1]);
        if (prepared == null || original == null) return 0;
        float gap = prepared[1], bottom = prepared[0], top = bottom - 4 * gap;
        if (Math.abs(bottom - original[0]) > gap * .14f
                || Math.abs(gap - original[1]) > gap * .07f
                || !FilledHeadContours.printedFilledOval(gray, width, head, gap)
                || !FilledHeadContours.printedFilledOval(source, width, head, original[1])) return 0;
        float phase = (bottom - head.centerY()) * 2 / gap;
        int step = Math.round(phase);
        if (step < 13 || step > 17 || Math.abs(phase - step) > .26f
                || Math.abs((original[0] - head.centerY()) * 2 / original[1] - step) > .26f) return 0;
        int[] stem = StemAttachmentEvidence.attachedRawStem(gray, width, height, head, gap, 2, 170);
        int[] rawStem = StemAttachmentEvidence.attachedRawStem(source, width, height, head, original[1], 2, 170);
        if (stem == null || rawStem == null || stem[2] != 1 || rawStem[2] != 1
                || stem[1] < top + gap || rawStem[1] < original[0] - 3 * original[1]
                || Math.abs(stem[0] - rawStem[0]) > gap * .20f
                || Math.abs(stem[1] - rawStem[1]) > gap * .30f) return 0;
        float previous = top;
        for (int line = 5; line <= step / 2; line++) {
            // Four paired ledger lines and the reaching stem can establish a high space
            // even when a ledger wing ends at the stem.
            float preparedRow = bottom - line * gap;
            float sourceRow = original[0] - line * original[1];
            float found = step == 17 ? CrossedChordRecovery.upperLedgerWing(gray, width, height, head, preparedRow, gap)
                    : LedgerLineEvidence.printedLedgerLine(gray, width, height, head, preparedRow, gap, true);
            float raw = step == 17 ? CrossedChordRecovery.upperLedgerWing(source, width, height, head, sourceRow, original[1])
                    : LedgerLineEvidence.printedLedgerLine(source, width, height, head, sourceRow, original[1], true);
            if (!Float.isFinite(found) || !Float.isFinite(raw)
                    || Math.abs(previous - found - gap) > gap * .18f
                    || Math.abs(found - raw) > gap * .16f) return 0;
            previous = found;
        }
        return step;
    }

    static Staff writtenHeadStaff(byte[] labels, byte[] gray, byte[] source,
            int width, int height, List<Staff> staffs, DetectedNote note) {
        Staff owner = StaffHeadAssignment.staffForHead(labels, gray, width, height, staffs, note.head());
        int step = note.event().staffStep();
        if (note.event().staffCount() == 1 && step >= 13 && step <= 17) {
            Staff nearest = followingSoloCandidate(staffs, owner, StaffHeadAssignment.nearestHeadStaff(staffs, note.head().centerY()), note.head());
            if (followingSoloLedgerStep(labels, gray, source, width, height, note.head(), owner, nearest) == step)
                return nearest;
        }
        if (note.event().staffCount() == 2 && note.event().staffIndex() == 1
                && step >= 14 && step <= 16 && (owner == null || owner.index != 1)) {
            Staff nearest = StaffHeadAssignment.nearestHeadStaff(staffs, note.head().centerY());
            var proved = BassLedgerEvidence.highBassLedger(labels, gray, source, width, height, note.head(), nearest, staffs, List.of());
            if (proved != null && proved.step() == step) return proved.staff();
        }
        if (note.event().staffCount() == 2 && note.event().staffIndex() == 1 && step == 13
                && (owner == null || owner.index != 1)) {
            Staff bass = StaffHeadAssignment.nearestHeadStaff(staffs, note.head().centerY());
            if (bass != null && bass.count == 2 && bass.index == 1 && sameRaster(gray, source)) {
                if (note.event().stemDirection() == 1
                        && note.event().unbeamedDurationBeats() == ScoreNoteEvent.DURATION_QUARTER) {
                    float[] pitch = RegionalPitchFrames.localStaffPitch(labels, gray, width, height, bass, note.head());
                    if (BassLedgerEvidence.upstemTwoLedgerBassQuarter(labels, gray, source, width, height, note.head(),
                            pitch[0] - 4 * pitch[1], pitch[1], List.of())) return bass;
                }
                if (note.event().writtenAccidental() == ScoreNoteEvent.ACCIDENTAL_FLAT
                        && CrossedChordRecovery.twoUpperLedgerBassSpace(gray, source, width, height, note.head(), bass) != null)
                    return bass;
            }
        }
        return owner;
    }

    static boolean provesBoundedSharpInk(
            byte[] gray, int width, int height, float x, float y, float gap, int left, int right) {
        int top = Math.round(y - 1.54f * gap), bottom = Math.round(y + 1.46f * gap);
        return left >= 0 && right < width && left < right && top >= 0 && bottom < height
                && DoubleSharpEvidence.rawSharpInBounds(gray, width, height, WrittenAccidentalSelection.accidentalReferenceHead(x, y, gap), gap,
                        left, right, top, bottom, false);
    }
}
