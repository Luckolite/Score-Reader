// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import io.github.luckolite.interpreter.TripletRhythmDetector.Glyph;
import io.github.luckolite.interpreter.TripletRhythmDetector.Onset;
import java.util.List;

/** Ownership checks for printed tuplet numerals along note and beam lanes. */
final class TupletNumeralOwnership {
    private TupletNumeralOwnership() {}

    // A folio digit can follow an abbreviated word with a small baseline
    // offset. The period and adjacent letter bodies must form one text run.
    static boolean afterAbbreviation(Glyph glyph, byte[] ink, int width, int height) {
        int h = glyph.bottom() - glyph.top() + 1;
        if (h < 8 || h > 72 || glyph.left() < 3 * h) return false;
        int left = Math.max(0, glyph.left() - 4 * h);
        int right = glyph.left() - Math.round(.24f * h);
        int top = Math.max(0, glyph.top() - h / 2);
        int bottom = Math.min(height, glyph.bottom() + 1 + Math.round(.6f * h));
        record Box(int left, int right, int bottom, int height) {}
        var bodies = new java.util.ArrayList<Box>();
        boolean complete = new PrintedInkComponents().scan(ink, width, left, top, right, bottom, 155,
                (l,t,r,b,count) -> {
                    if (l > left && r < right && t > top && b < bottom
                            && Math.abs(b - glyph.bottom() - 1) <= .38f * h
                            && count >= .026f * h * h && r - l <= 1.15f * h && b - t <= 1.34f * h)
                        bodies.add(new Box(l, r, b, b-t));
                    return bodies.size() < 16;
                });
        if (!complete || bodies.size() < 4) return false;
        bodies.sort(java.util.Comparator.comparingInt(Box::right).reversed());
        var period = bodies.get(0);
        if (period.height() > .38f * h || period.right() - period.left() > .38f * h
                || glyph.left() - period.right() > 1.1f * h) return false;
        int prior = period.left(), tall = 0;
        for (int i = 1; i <= 3; i++) {
            var letter = bodies.get(i);
            if (letter.height() < .56f * h || Math.abs(letter.bottom() - period.bottom()) > .16f * h
                    || prior - letter.right() > .34f * h || letter.right() > prior + .12f * h) return false;
            if (letter.height() >= .90f * h) tall++;
            prior = letter.left();
        }
        return tall > 0 && tall < 3 && period.left() - prior >= 1.45f * h;
    }

    /** An isolated letter can match a digit. Require a connected row of neighboring
     * letter bodies on its baseline before vetoing a detached numeral. */
    static boolean inLetterRun(Glyph glyph, byte[] gray, int width, int height) {
        int h = glyph.bottom() - glyph.top() + 1;
        if (h < 7 || h > 96 || gray == null || gray.length != (long) width * height) return false;
        int margin = Math.max(2, Math.round(.2f * h));
        int left = Math.max(0, glyph.left() - h * 4);
        int right = Math.min(width, glyph.right() + h * 4);
        int top = Math.max(0, glyph.top() - margin);
        int bottom = Math.min(height, glyph.bottom() + margin + 1);
        record Body(int left, int right, int height, boolean joined) {}
        var bodies = new java.util.ArrayList<Body>();
        boolean complete = new PrintedInkComponents().scan(gray, width, left, top, right, bottom, 155,
                (l, t, r, b, count) -> {
                    if (t > top && b < bottom && Math.abs(b - glyph.bottom() - 1) <= h * .13f
                            && b - t >= .42f * h && r - l >= .16f * h && r - l <= 1.38f * h
                            && count >= .055f * h * h) bodies.add(new Body(l, r, b - t, false));
                    else if (t > top && b < bottom && Math.abs(b - glyph.bottom() - 1) <= .18f * h
                            && b - t >= .84f * h && b - t <= 1.22f * h
                            && r - l >= 1.6f * h && r - l <= 2.35f * h
                            && (l > glyph.right() || r <= glyph.left())
                            && touchingBodies(gray, width, l, t, r, b, h))
                        bodies.add(new Body(l, r, b - t, true));
                    return bodies.size() <= 28;
                });
        if (!complete || bodies.size() < 3) return false;
        bodies.sort(java.util.Comparator.comparingInt(Body::left));
        // A narrow neck between two dense letters can merge them into one
        // component. Require detached neighbours on both sides, with the
        // suspected numeral itself at one end of this tight baseline run.
        for (int i = 1; i + 1 < bodies.size(); i++) {
            if (!bodies.get(i).joined()) continue;
            var leftBody = bodies.get(i - 1);
            var rightBody = bodies.get(i + 1);
            if (leftBody.joined() || rightBody.joined()
                    || Math.min(leftBody.height(), rightBody.height()) < .84f * h
                    || Math.max(leftBody.height(), rightBody.height()) > 1.22f * h) continue;
            int a = bodies.get(i).left() - leftBody.right();
            int b = rightBody.left() - bodies.get(i).right();
            if (a < 0 || b < 0 || Math.max(a, b) > .2f * h) continue;
            for (var end : List.of(leftBody, rightBody))
                if (Math.abs(end.left() - glyph.left()) <= .15f * h
                        && Math.abs(end.right() - glyph.right() - 1) <= .15f * h) return true;
        }
        int start = 0, last = 0, count = 0, shortLetters = 0, ascenders = 0;
        boolean includes = false;
        for (var body : bodies) {
            if (body.joined()) continue;
            boolean digit = Math.abs(body.left() - glyph.left()) <= .15f * h
                    && Math.abs(body.right() - glyph.right() - 1) <= .15f * h && body.height() >= .84f * h;
            if (count == 0 || body.left() - last > .32f * h) {
                // A number after a word may share its baseline across a word space.
                // Require both lower-case bodies and an ascender before bridging it.
                if (digit && count >= 3 && shortLetters >= 1
                        && ascenders > 0 && count - ascenders >= 2
                        && last - start >= 1.7f * h && body.left() - last <= 1.25f * h) return true;
                count = shortLetters = ascenders = 0;
                includes = false;
                start = body.left();
            }
            includes |= digit;
            if (body.height() >= .9f * h) ascenders++;
            last = body.right();
            count++;
            if (body.height() <= .83f * h) shortLetters++;
            if (includes && count >= 4 && shortLetters >= 2 && last - start >= 2.1f * h) return true;
        }
        return false;
    }


    private static boolean touchingBodies(byte[] gray, int width, int l, int t, int r, int b, int h) {
        int left = 0, right = 0, neck = h;
        for (int x = l; x < r; x++) {
            int ink = 0;
            for (int y = t; y < b; y++) if ((gray[y * width + x] & 255) <= 155) ink++;
            if (x - l < .7f * h) left += ink;
            else if (r - 1 - x < .7f * h) right += ink;
            else neck = Math.min(neck, ink);
        }
        return neck > 0 && neck <= .24f * h && Math.min(left, right) >= .32f * h * h;
    }

    static boolean numeralCrossedByShaft(
            Glyph glyph, byte[] gray, int width, int height, float gap) {
        int extension = Math.max(3, Math.round(gap * .7f)),
                flank = Math.max(2, Math.round(gap * .35f));
        int top = glyph.top() - extension, bottom = glyph.bottom() + extension;
        if (top < 0 || bottom >= height) return false;
        int local =
                BeamInkThreshold.at(
                        gray, width, height, (glyph.left() + glyph.right()) / 2, top, bottom, gap);
        int limit = local < 153 ? local + 15 : 205;
        int length = bottom - top + 1, maximumBlank = Math.max(1, Math.round(gap * .16f));
        for (int x = Math.max(flank, glyph.left());
                x <= Math.min(width - flank - 1, glyph.right());
                x++) {
            int dark = 0, narrow = 0, run = 0, longest = 0, blank = 0;
            for (int y = top; y <= bottom; y++) {
                int ink = gray[y * width + x] & 255;
                if (ink < limit) {
                    dark++;
                    run += blank + 1;
                    blank = 0;
                    longest = Math.max(longest, run);
                    if ((gray[y * width + x - flank] & 255) >= ink + 18
                            && (gray[y * width + x + flank] & 255) >= ink + 18) narrow++;
                } else if (++blank > maximumBlank) {
                    run = 0;
                    blank = 0;
                }
            }
            if (dark >= length * .85f && longest >= length * .9f && narrow >= length * .45f)
                return true;
        }
        return false;
    }

    static Glyph findOwnedNumeral(
            byte[] gray,
            int width,
            int height,
            float firstX,
            float lastX,
            float firstY,
            float lastY,
            float gap,
            boolean shortNotes,
            float headX,
            float headY,
            int number,
            boolean contrasted,
            boolean boundedSecondary,
            ScoreNoteEvent first,
            List<ScoreNoteEvent> soundingHeads,
            MeasureRegion bar,
            List<MeasureRegion> measures) {
        return findOwnedNumeral(
                gray,
                width,
                height,
                firstX,
                lastX,
                firstY,
                lastY,
                gap,
                shortNotes,
                headX,
                headY,
                number,
                contrasted,
                boundedSecondary,
                first,
                soundingHeads,
                bar,
                measures,
                null);
    }

    static Glyph findOwnedNumeral(
            byte[] gray,
            int width,
            int height,
            float firstX,
            float lastX,
            float firstY,
            float lastY,
            float gap,
            boolean shortNotes,
            float headX,
            float headY,
            int number,
            boolean contrasted,
            boolean boundedSecondary,
            ScoreNoteEvent first,
            List<ScoreNoteEvent> soundingHeads,
            MeasureRegion bar,
            List<MeasureRegion> measures,
            java.util.function.Predicate<Glyph> completeBeamGroup) {
        return findOwnedNumeral(
                gray,
                width,
                height,
                firstX,
                lastX,
                firstY,
                lastY,
                gap,
                shortNotes,
                headX,
                headY,
                number,
                contrasted,
                boundedSecondary,
                first,
                soundingHeads,
                bar,
                measures,
                completeBeamGroup,
                null);
    }

    static Glyph findOwnedNumeral(
            byte[] gray,
            int width,
            int height,
            float firstX,
            float lastX,
            float firstY,
            float lastY,
            float gap,
            boolean shortNotes,
            float headX,
            float headY,
            int number,
            boolean contrasted,
            boolean boundedSecondary,
            ScoreNoteEvent first,
            List<ScoreNoteEvent> soundingHeads,
            MeasureRegion bar,
            List<MeasureRegion> measures,
            java.util.function.Predicate<Glyph> completeBeamGroup,
            PrintedTupletBeamOwner.LiteralProof literal) {
        java.util.Set<Glyph> physicalNumerals =
                completeBeamGroup == null ? null : new java.util.HashSet<>();
        java.util.function.Predicate<Glyph> ownership =
                glyph -> {
                    if (insideOtherSystem(glyph, bar, measures, width, height)) return false;
                    if (numeralCrossedByShaft(glyph, gray, width, height, gap)) return false;
                    boolean physical =
                            beamOwnsNumeral(
                                    glyph,
                                    first,
                                    soundingHeads,
                                    bar,
                                    gray,
                                    width,
                                    height,
                                    firstX,
                                    lastX,
                                    gap);
                    if (!physical && inLetterRun(glyph, gray, width, height)
                            && !(TupletBracketEvidence.bracketHook(
                                            gray, width, height, firstX, glyph.top(), glyph.bottom(), gap)
                                    && TupletBracketEvidence.bracketHook(
                                            gray, width, height, lastX, glyph.top(), glyph.bottom(), gap)
                                    && TupletBracketEvidence.bracketArm(gray, width, height, Math.round(firstX),
                                            glyph.left() - 2, glyph.top(), glyph.bottom(), gap)
                                    && TupletBracketEvidence.bracketArm(gray, width, height, glyph.right() + 2,
                                            Math.round(lastX), glyph.top(), glyph.bottom(), gap)))
                        return false;
                    if (!physical
                            && !ownsNumeral(glyph, first, soundingHeads, bar, gap, width, height))
                        return false;
                    float ownDistance =
                            physical
                                    ? attachedBeamDistance(
                                            glyph,
                                            first,
                                            soundingHeads,
                                            bar,
                                            gray,
                                            width,
                                            height,
                                            firstX,
                                            lastX,
                                            gap)
                                    : Float.POSITIVE_INFINITY;
                    boolean uncontested =
                            !TripletRhythmDetector.otherSystemBeamOwns(
                                    glyph,
                                    first,
                                    soundingHeads,
                                    bar,
                                    measures,
                                    gray,
                                    width,
                                    height,
                                    gap,
                                    ownDistance);
                    if (physical && uncontested && physicalNumerals != null)
                        physicalNumerals.add(glyph);
                    return uncontested;
                };
        java.util.function.Predicate<Glyph> physicalGroupContext =
                glyph ->
                        physicalNumerals != null
                                && physicalNumerals.contains(glyph)
                                && completeBeamGroup.test(glyph);
        Glyph normal =
                contrasted
                        ? TupletNumeralSearch.findContrastedNumeral(
                                gray,
                                width,
                                height,
                                firstX,
                                lastX,
                                firstY,
                                lastY,
                                gap,
                                shortNotes,
                                headX,
                                headY,
                                number,
                                boundedSecondary,
                                ownership,
                                physicalGroupContext,
                                literal)
                        : TripletRhythmDetector.findPrintedNumeral(
                                gray,
                                width,
                                height,
                                firstX,
                                lastX,
                                firstY,
                                lastY,
                                gap,
                                shortNotes,
                                headX,
                                headY,
                                number,
                                boundedSecondary,
                                ownership);
        if (normal != null
                || number != 3
                || !shortNotes
                || !(boundedSecondary
                        || (first.staffStep() <= -3 && first.stemDirection() == 1)
                        || (first.staffStep() >= 11 && first.stemDirection() == -1))) return normal;
        Glyph extended =
                TripletRhythmDetector.findPrintedNumeral(
                        gray,
                        width,
                        height,
                        firstX,
                        lastX,
                        firstY,
                        lastY,
                        gap,
                        shortNotes,
                        headX,
                        headY,
                        number,
                        boundedSecondary,
                        ownership,
                        10,
                        glyph ->
                                boundedSecondary
                                        || ledgerBeamOwns(
                                                glyph,
                                                first,
                                                soundingHeads,
                                                bar,
                                                gray,
                                                width,
                                                height,
                                                firstX,
                                                lastX,
                                                gap,
                                                measures));
        return extended != null
                        && TupletNumeralInk.hasGlyphContrast(
                                gray,
                                width,
                                height,
                                extended.left(),
                                extended.top(),
                                extended.right(),
                                extended.bottom(),
                                gap)
                        && TupletNumeralSearch.validNumeralContext(
                                gray, width, height, extended, firstX, lastX, gap, number)
                ? extended
                : null;
    }

    /**
     * Staff-rule context can be overridden only by actual ownership of all three real heads.
     * Same-operation glyph/beam ownership is separately required by the caller.
     */
    static boolean completePrintedThree(
            List<Onset> group,
            List<ScoreNoteEvent> notes,
            int virtualStart,
            MeasureRegion bar,
            byte[] gray,
            int width,
            int height,
            float gap) {
        return completePrintedThree(group, notes, virtualStart, bar, gray, width, height, gap, 1);
    }

    static boolean completePrintedThree(
            List<Onset> group, List<ScoreNoteEvent> notes, int virtualStart, MeasureRegion bar,
            byte[] gray, int width, int height, float gap, int beamCount) {
        if (group.size() != 3) return false;
        ScoreNoteEvent[] heads = new ScoreNoteEvent[3];
        for (int i = 0; i < 3; i++) {
            var members = group.get(i).indices();
            if (members.size() != 1) return false;
            int index = members.get(0);
            if (index < 0 || index >= virtualStart || index >= notes.size()) return false;
            heads[i] = notes.get(index);
            if (heads[i].kind() != ScoreNoteEvent.Kind.PITCHED
                    || heads[i].beamCount() != beamCount
                    || heads[i].stemDirection() == 0
                    || heads[i].crossStaffBeam()
                    || (heads[i].articulations() & NoteOrnament.GRACE) != 0
                    || !TripletRhythmDetector.sameVoice(heads[0], heads[i])
                    || heads[i].stemDirection() != heads[0].stemDirection()) return false;
        }
        for (int i = 0; i < 2; i++) {
            float x1 =
                    (bar.left() + heads[i].positionInMeasure() * (bar.right() - bar.left()))
                            * width;
            float x2 =
                    (bar.left() + heads[i + 1].positionInMeasure() * (bar.right() - bar.left()))
                            * width;
            if (!PrintedTupletBeamOwner.connectedHeads(
                    gray,
                    width,
                    height,
                    x1,
                    heads[i].pageY() * height,
                    x2,
                    heads[i + 1].pageY() * height,
                    gap,
                    heads[0].stemDirection())) return false;
        }
        return true;
    }

    static boolean beamOwnsNumeral(
            Glyph glyph,
            ScoreNoteEvent first,
            List<ScoreNoteEvent> heads,
            MeasureRegion bar,
            byte[] gray,
            int width,
            int height,
            float firstX,
            float lastX,
            float gap) {
        if (first.beamCount() < 1 || first.stemDirection() == 0 || !heads.contains(first))
            return false;
        float firstHeadX =
                (bar.left() + first.positionInMeasure() * (bar.right() - bar.left())) * width;
        if (Math.abs(firstHeadX - firstX) > gap * .4f) return false;
        for (var last : heads) {
            if (last.measureIndex() != first.measureIndex()
                    || last.staffCount() != first.staffCount()
                    || last.staffIndex() != first.staffIndex()
                    || last.beamCount() < 1
                    || last.stemDirection() != first.stemDirection()) continue;
            float lastHeadX =
                    (bar.left() + last.positionInMeasure() * (bar.right() - bar.left())) * width;
            if (Math.abs(lastHeadX - lastX) > gap * .4f) continue;
            float ownDistance =
                    PrintedTupletBeamOwner.distance(
                            gray,
                            width,
                            height,
                            firstHeadX,
                            first.pageY() * height,
                            lastHeadX,
                            last.pageY() * height,
                            gap,
                            first.stemDirection(),
                            glyph.left(),
                            glyph.top(),
                            glyph.right(),
                            glyph.bottom());
            if (!Float.isFinite(ownDistance)) continue;
            if (!hasCompetingBeamOwner(
                    glyph, first, heads, bar, gray, width, height, gap, ownDistance)) return true;
        }
        return false;
    }

    /** A nearer foreign beam prevents borrowing its numeral across piano staves. */
    static boolean hasCompetingBeamOwner(
            Glyph glyph,
            ScoreNoteEvent first,
            List<ScoreNoteEvent> heads,
            MeasureRegion bar,
            byte[] gray,
            int width,
            int height,
            float gap,
            float ownDistance) {
        float numeralX = (glyph.left() + glyph.right()) * .5f;
        for (var a : heads) {
            if (a.measureIndex() != first.measureIndex()
                    || a.staffCount() != first.staffCount()
                    || a.staffIndex() == first.staffIndex()
                    || a.beamCount() < 1
                    || a.stemDirection() == 0) continue;
            float ax = (bar.left() + a.positionInMeasure() * (bar.right() - bar.left())) * width;
            if (ax >= numeralX || numeralX - ax > gap * 26) continue;
            for (var b : heads) {
                if (b.measureIndex() != a.measureIndex()
                        || b.staffIndex() != a.staffIndex()
                        || b.staffCount() != a.staffCount()
                        || b.beamCount() != a.beamCount()
                        || b.stemDirection() != a.stemDirection()) continue;
                float bx =
                        (bar.left() + b.positionInMeasure() * (bar.right() - bar.left())) * width;
                if (bx <= numeralX || bx - ax > gap * 26) continue;
                float other =
                        PrintedTupletBeamOwner.distance(
                                gray,
                                width,
                                height,
                                ax,
                                a.pageY() * height,
                                bx,
                                b.pageY() * height,
                                gap,
                                a.stemDirection(),
                                glyph.left(),
                                glyph.top(),
                                glyph.right(),
                                glyph.bottom());
                if (Float.isFinite(other) && other <= ownDistance + gap * .1f) return true;
            }
        }
        return false;
    }

    private static float attachedBeamDistance(
            Glyph glyph,
            ScoreNoteEvent first,
            List<ScoreNoteEvent> heads,
            MeasureRegion bar,
            byte[] gray,
            int width,
            int height,
            float firstX,
            float lastX,
            float gap) {
        float x = (bar.left() + first.positionInMeasure() * (bar.right() - bar.left())) * width;
        if (first.beamCount() < 1 || first.stemDirection() == 0 || Math.abs(x - firstX) > gap * .4f)
            return Float.POSITIVE_INFINITY;
        float nearest = Float.POSITIVE_INFINITY;
        for (var last : heads) {
            if (last.measureIndex() != first.measureIndex()
                    || last.staffIndex() != first.staffIndex()
                    || last.staffCount() != first.staffCount()
                    || last.beamCount() < 1
                    || last.stemDirection() != first.stemDirection()) continue;
            float lx = (bar.left() + last.positionInMeasure() * (bar.right() - bar.left())) * width;
            if (Math.abs(lx - lastX) > gap * .4f) continue;
            nearest =
                    Math.min(
                            nearest,
                            PrintedTupletBeamOwner.distance(
                                    gray,
                                    width,
                                    height,
                                    x,
                                    first.pageY() * height,
                                    lx,
                                    last.pageY() * height,
                                    gap,
                                    first.stemDirection(),
                                    glyph.left(),
                                    glyph.top(),
                                    glyph.right(),
                                    glyph.bottom()));
        }
        return nearest;
    }

    static boolean ownsNumeral(
            Glyph glyph,
            ScoreNoteEvent first,
            List<ScoreNoteEvent> notes,
            MeasureRegion bar,
            float gap,
            int width,
            int height) {
        if (first.staffCount() < 2 || first.crossStaffBeam()) return true;
        float center = (glyph.top() + glyph.bottom()) * .5f;
        float x = (glyph.left() + glyph.right()) * .5f / width;
        float position = (x - bar.left()) / (bar.right() - bar.left());
        double own = Double.POSITIVE_INFINITY, other = Double.POSITIVE_INFINITY;
        boolean inward = first.staffCount() == 2 && first.beamCount() > 0
                && (first.pageY() * height - center) * first.stemDirection() > 0;
        boolean left = false, right = false;
        for (ScoreNoteEvent note : notes) {
            if (note.measureIndex() != first.measureIndex()
                    || note.staffCount() != first.staffCount()
                    || Math.abs(note.positionInMeasure() - position) > .3f) continue;
            if (note.crossStaffBeam() && note.staffIndex() == first.staffIndex()) return true;
            float bottom = note.pageY() * height + note.staffStep() * gap * .5f;
            double distance = Math.max(0, Math.max(bottom - 4 * gap - center, center - bottom));
            if (note.staffIndex() == first.staffIndex()) own = Math.min(own, distance);
            else {
                other = Math.min(other, distance);
                if (inward && !note.crossStaffBeam() && note.beamCount() == first.beamCount()
                        && note.stemDirection() == -first.stemDirection()
                        && (note.pageY() * height - center) * note.stemDirection() > 0) {
                    left |= note.positionInMeasure() < position;
                    right |= note.positionInMeasure() > position;
                }
            }
        }
        // A digit midway between facing beams needs positive beam evidence.
        // Tied staff distances alone cannot give that one digit to both rows.
        if (left && right && own >= gap && Math.abs(own - other) <= gap * .35) return false;
        return own <= other + gap * .35;
    }

    /** A numeral printed inside another system cannot change this row's rhythm. */
    static boolean insideOtherSystem(
            Glyph numeral,
            MeasureRegion current,
            List<MeasureRegion> measures,
            int width,
            int height) {
        float x = (numeral.left() + numeral.right()) * .5f / width;
        float y = (numeral.top() + numeral.bottom()) * .5f / height;
        if (y >= current.top() && y <= current.bottom()) return false;
        for (var other : measures)
            if ((other.top() > current.bottom() || other.bottom() < current.top())
                    && x >= other.left()
                    && x <= other.right()
                    && y >= other.top()
                    && y <= other.bottom()) return true;
        return false;
    }

    /**
     * Extra search height requires a connected ledger-note beam and independently printed staff.
     */
    private static boolean ledgerBeamOwns(
            Glyph glyph,
            ScoreNoteEvent first,
            List<ScoreNoteEvent> heads,
            MeasureRegion bar,
            byte[] gray,
            int width,
            int height,
            float firstX,
            float lastX,
            float gap,
            List<MeasureRegion> measures) {
        boolean upper = first.stemDirection() == -1;
        ScoreNoteEvent last = null;
        for (var n : heads) {
            float x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * width;
            if (n.measureIndex() == first.measureIndex()
                    && n.staffIndex() == first.staffIndex()
                    && n.staffCount() == first.staffCount()
                    && (upper ? n.staffStep() >= 11 : n.staffStep() <= -3)
                    && n.stemDirection() == first.stemDirection()
                    && n.beamCount() > 0
                    && Math.abs(x - lastX) < gap * .4f) last = n;
        }
        if (last == null
                || !PrintedTupletBeamOwner.connectedHeads(
                        gray,
                        width,
                        height,
                        firstX,
                        first.pageY() * height,
                        lastX,
                        last.pageY() * height,
                        gap,
                        first.stemDirection())) return false;
        float expectedBottom = first.pageY() * height + first.staffStep() * gap * .5f;
        float expectedTop = expectedBottom - 4 * gap;
        int left = Math.max(0, Math.round(upper ? bar.left() * width : firstX - gap)),
                right = Math.min(width - 1, Math.round(upper ? bar.right() * width : lastX + gap));
        int top = Math.max(0, Math.round(expectedTop - gap)),
                bottom = Math.min(height - 1, Math.round(expectedBottom + gap));
        int w = right - left + 1, h = bottom - top + 1;
        if (w < 24 || h < 1) return false;
        byte[] crop = new byte[w * h];
        for (int y = 0; y < h; y++)
            System.arraycopy(gray, (top + y) * width + left, crop, y * w, w);
        int matches = 0;
        for (var staff : RawStaffLineDetector.detect(crop, w, h)) {
            float staffTop = top + staff.top(), staffBottom = top + staff.bottom();
            if (staff.gap() < gap * .8f
                    || staff.gap() > gap * 1.2f
                    || Math.abs(staffTop - expectedTop) > gap * .7f) continue;
            if (upper) {
                if (glyph.top() <= staffBottom + gap * .15f
                        || glyph.bottom() > staffBottom + gap * 2.5f
                        || first.pageY() * height > staffTop - gap
                        || last.pageY() * height > staffTop - gap) continue;
            } else if (glyph.bottom() >= staffTop - gap * .15f
                    || glyph.top() < staffTop - gap * 2.5f
                    || first.pageY() * height < staffBottom + gap
                    || last.pageY() * height < staffBottom + gap) continue;
            matches++;
        }
        if (matches != 0) return matches == 1;
        return ledgerRowStaffOwns(
                glyph, first, last, heads, bar, measures, gray, width, height, gap);
    }

    /** A dense beam can merge rules in a group projection; separate head columns prove the row. */
    private static boolean ledgerRowStaffOwns(
            Glyph glyph,
            ScoreNoteEvent first,
            ScoreNoteEvent last,
            List<ScoreNoteEvent> heads,
            MeasureRegion bar,
            List<MeasureRegion> measures,
            byte[] gray,
            int width,
            int height,
            float gap) {
        if (first.staffCount() != 1 || first.crossStaffBeam() || last.crossStaffBeam())
            return false;
        float rowLeft = bar.left() * width, rowRight = bar.right() * width;
        for (int pass = 0; pass < measures.size(); pass++) {
            float beforeLeft = rowLeft, beforeRight = rowRight;
            for (var next : measures) {
                if (Math.abs(next.top() - bar.top()) * height > gap * .7f
                        || Math.abs(next.bottom() - bar.bottom()) * height > gap * .7f) continue;
                float left = next.left() * width, right = next.right() * width;
                if (left > rowRight + gap * 2 || right < rowLeft - gap * 2) continue;
                rowLeft = Math.min(rowLeft, left);
                rowRight = Math.max(rowRight, right);
            }
            if (rowLeft == beforeLeft && rowRight == beforeRight) break;
        }
        float expectedBottom = first.pageY() * height + first.staffStep() * gap * .5f;
        float proofX = Float.NaN, proofBottom = 0, proofGap = 0;
        boolean separated = false;
        for (var head : heads) {
            if (head.measureIndex() == first.measureIndex()
                    || head.measureIndex() < 0
                    || head.measureIndex() >= measures.size()) continue;
            var region = measures.get(head.measureIndex());
            if (Math.abs(region.top() - bar.top()) * height > gap * .7f
                    || Math.abs(region.bottom() - bar.bottom()) * height > gap * .7f) continue;
            float x =
                    (region.left() + head.positionInMeasure() * (region.right() - region.left()))
                            * width;
            if (x < rowLeft || x > rowRight) continue;
            if (head.staffIndex() != first.staffIndex()
                    || head.staffCount() != first.staffCount()
                    || head.crossStaffBeam()) return false;
            if (head.kind() == ScoreNoteEvent.Kind.UNPITCHED
                    || (head.articulations() & NoteOrnament.GRACE) != 0) continue;
            float bottom = head.pageY() * height + head.staffStep() * gap * .5f;
            if (Math.abs(bottom - expectedBottom) > gap * .7f) continue;
            float[] rules = PrintedDirectionStaff.printedRules(gray, width, height, x, bottom, gap);
            if (rules == null) continue;
            if (Math.abs(rules[0] - expectedBottom) > gap * .7f
                    || rules[1] < gap * .8f
                    || rules[1] > gap * 1.2f) return false;
            if (!Float.isFinite(proofX)) {
                proofX = x;
                proofBottom = rules[0];
                proofGap = rules[1];
            } else {
                if (Math.abs(proofBottom - rules[0]) > gap * .2f
                        || Math.abs(proofGap - rules[1]) > gap * .08f) return false;
                separated |= Math.abs(proofX - x) >= gap * 3;
            }
        }
        if (!separated) return false;
        float staffTop = proofBottom - proofGap * 4;
        if (first.stemDirection() == -1)
            return glyph.top() > proofBottom + gap * .15f
                    && glyph.bottom() <= proofBottom + gap * 2.5f
                    && first.pageY() * height <= staffTop - gap
                    && last.pageY() * height <= staffTop - gap;
        return glyph.bottom() < staffTop - gap * .15f
                && glyph.top() >= staffTop - gap * 2.5f
                && first.pageY() * height >= proofBottom + gap
                && last.pageY() * height >= proofBottom + gap;
    }
}
