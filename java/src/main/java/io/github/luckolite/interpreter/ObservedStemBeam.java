// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;

/** Beams and ledger rules with literal shaft ownership cannot also issue a slur. */
final class ObservedStemBeam {
    private final List<ScoreNoteEvent> notes;
    private final byte[] gray;
    private final int w, h;
    private long work;
    private boolean refused;

    boolean refused() {
        return refused;
    }

    private record Stem(int left, int right, int end, int start) {}

    ObservedStemBeam(List<ScoreNoteEvent> notes, byte[] gray, int w, int h) {
        this(notes, gray, w, h, 8_000_000L);
    }

    ObservedStemBeam(List<ScoreNoteEvent> notes, byte[] gray, int w, int h, long budget) {
        Objects.requireNonNull(notes);
        if (gray == null
                || w < 3
                || h < 3
                || gray.length != (long) w * h
                || budget < 0
                || budget > 8_000_000L)
            throw new IllegalArgumentException("Invalid raw beam source");
        this.notes = notes;
        this.gray = gray;
        this.w = w;
        this.h = h;
        work = budget;
    }

    private boolean take(long cost) {
        if (cost < 0 || cost > work) {
            refused = true;
            return false;
        }
        work -= cost;
        return true;
    }

    private int oriented(int y, int direction) {
        return direction > 0 ? y : h - 1 - y;
    }

    private int actual(int y, int direction) {
        return direction > 0 ? y : h - 1 - y;
    }

    private int raw(int x, int y, int direction) {
        return gray[actual(y, direction) * w + x] & 255;
    }

    /** Separate a compact bow from the attached beam before applying the raw contour proof. */
    Optional<PrintedSlurContours.Bow> compactBowAbove(
            PrintedSlurOwners.Location a, PrintedSlurOwners.Location b, StaffPitchTrack track) {
        var first = notes.get(a.owner());
        var last = notes.get(b.owner());
        float gap = track.at((a.x() + b.x()) * .5f)[1];
        float span = b.x() - a.x();
        if (a.grace() && !b.grace()) return compactGraceBowAbove(a, b, track, first, last, gap);
        if (first.kind() != ScoreNoteEvent.Kind.PITCHED || last.kind() != ScoreNoteEvent.Kind.PITCHED
                || a.grace() || b.grace() || first.measureIndex() != last.measureIndex()
                || first.diatonicPitchIdentity() == last.diatonicPitchIdentity()
                || first.staffIndex() != last.staffIndex() || first.staffCount() != last.staffCount()
                || first.crossStaffBeam() || last.crossStaffBeam()
                || first.beamCount() < 1 || first.beamCount() != last.beamCount()
                || first.stemDirection() != 1 || last.stemDirection() != 1
                || gap < 8 || gap > 64 || span < gap * 1.65f || span > gap * 2.9f
                || !take((long) Math.ceil(gap * gap * 32 + w * 4L))) return Optional.empty();
        Stem sa = stem(a, gap, -1), sb = stem(b, gap, -1);
        if (sa == null || sb == null || !connectedShaft(sa, -1) || !connectedShaft(sb, -1))
            return Optional.empty();
        int ay = actual(sa.end(), -1), by = actual(sb.end(), -1);
        if (Math.abs(ay - by) > gap * .4f) return Optional.empty();
        int bottom = Math.round(Math.min(ay, by) - gap * .2f);
        var result = PrintedSlurContours.findAboveStemTips(gray, w, h, Math.round(a.x()),
                Math.round(bottom - gap * 1.3f), Math.round(b.x() + gap), bottom, track);
        if (result.limitReached()) return Optional.empty();
        var bows = result.bows().stream().filter(bow ->
                bow.above()
                        && Math.abs(bow.start().x() - (sa.left() + sa.right()) * .5f) <= gap * .35f
                        && Math.abs(bow.end().x() - (sb.left() + sb.right()) * .5f) <= gap * .35f
                        && ay - bow.start().y() <= gap * .8f
                        && by - bow.end().y() <= gap * .8f).toList();
        return bows.size() == 1 ? Optional.of(bows.get(0)) : Optional.empty();
    }

    /** Bind a detached bow beside a reduced upstem to the following downstem head. */
    private Optional<PrintedSlurContours.Bow> compactGraceBowAbove(
            PrintedSlurOwners.Location grace, PrintedSlurOwners.Location principal, StaffPitchTrack track,
            ScoreNoteEvent graceNote, ScoreNoteEvent principalNote, float gap) {
        float span = principal.x() - grace.x(), rise = grace.y() - principal.y();
        if (grace.owner() + 1 != principal.owner()
                || graceNote.kind() != ScoreNoteEvent.Kind.PITCHED || principalNote.kind() != ScoreNoteEvent.Kind.PITCHED
                || graceNote.measureIndex() != principalNote.measureIndex()
                || grace.staffIndex() != principal.staffIndex() || grace.staffCount() != principal.staffCount()
                || graceNote.stemDirection() != 1 || graceNote.beamCount() != 2
                || principalNote.stemDirection() != -1 || graceNote.crossStaffBeam() || principalNote.crossStaffBeam()
                || gap < 9 || gap > 28 || span < gap * 1.8f || span > gap * 2.9f
                || rise < gap * .22f || rise > gap * .8f
                || !take((long) Math.ceil(gap * gap * 64 + 1024))) return Optional.empty();
        if (!PrintedSlurOwners.headBody(gray, w, h, grace, gap)
                || !PrintedSlurOwners.headBody(gray, w, h, principal, gap)
                || !ShortDownstemGrace.unslashedDoubleUpFlags(gray, w, h, grace.x(), grace.y(), gap))
            return Optional.empty();
        var stem = PairedTremoloInk.stem(gray, w, h, grace.x(), grace.y(), gap * .65f, 1);
        if (stem == null || grace.y() - stem.endY() > gap * 2.5f
                || PairedTremoloInk.stem(gray, w, h, principal.x(), principal.y(), gap, -1) == null)
            return Optional.empty();
        return Optional.ofNullable(DetachedPrintedBow.aboveGraceShaft(gray, w, h, track, stem,
                grace.y(), principal.x(), principal.y(), gap));
    }

    /** An upper ledger can look curved where its ends merge into the outer noteheads. */
    boolean ownsLedger(
            PrintedSlurContours.Bow bow,
            ScoreSlurPages.Span span,
            List<? extends PrintedSlurOwners.Location> heads,
            StaffPitchTrack track) {
        if (bow.asymmetric()
                || !track.verified()
                || span.start().pageIndex() != span.end().pageIndex()) return false;
        if (!bow.above()) return ownsLowerLedgerContact(bow, span, heads, track);
        int left = bow.start().x(),
                right = bow.end().x(),
                ai = span.start().noteIndex(),
                bi = span.end().noteIndex();
        int length = right - left;
        float[] center = track.at((left + right) * .5f);
        float gap = center[1];
        if (!Float.isFinite(center[0] + gap)
                || gap < 8
                || gap > 64
                || length < gap * 2
                || length > gap * 3.5f
                || ai >= notes.size()
                || bi >= notes.size()) return false;
        var first = notes.get(ai);
        var last = notes.get(bi);
        int step = first.staffStep();
        if (step < 10
                || (step & 1) != 0
                || last.staffStep() != step
                || !upperLedgerVoice(first, first)
                || !upperLedgerVoice(first, last)
                || !take(heads.size() * 8L + 64)) return false;

        PrintedSlurOwners.Location a = null, b = null, inner = null;
        for (var head : heads) {
            if (head.owner() == ai) a = head;
            else if (head.owner() == bi) b = head;
            else if (head.x() >= left - gap * .25f && head.x() <= right + gap * .25f) {
                var note = notes.get(head.owner());
                if (inner != null
                        || head.grace()
                        || head.x() < left + gap * .6f
                        || head.x() > right - gap * .6f
                        || note.staffStep() < step + 2
                        || !upperLedgerVoice(first, note)) return false;
                inner = head;
            }
        }
        if (a == null
                || b == null
                || inner == null
                || a.grace()
                || b.grace()
                || left <= a.x()
                || left - a.x() > gap
                || right >= b.x()
                || b.x() - right > gap
                || Math.abs(a.y() - ledgerY(track, a.x(), step)) > gap * .2f
                || Math.abs(b.y() - ledgerY(track, b.x(), step)) > gap * .2f
                || Math.abs(bow.start().y() - a.y()) > gap * .65f
                || Math.abs(bow.end().y() - b.y()) > gap * .65f
                || !take((long) Math.ceil(gap * gap * 5 + length * 12L))) return false;
        if (Math.abs(inner.y() - ledgerY(track, inner.x(), notes.get(inner.owner()).staffStep()))
                > gap * .25f) return false;
        Stem shaft = stem(inner, gap, 1);
        if (shaft == null) return false;
        float ledger = ledgerY(track, (shaft.left() + shaft.right()) * .5f, step);
        if (ledger - shaft.start() < gap * .5f
                || shaft.end() - ledger < gap * .5f
                || !connectedShaft(shaft, 1)
                || !TrackedLedgerMarkOwnership.shortRule(gray, w, h, inner.x(), gap, step, track))
            return false;

        // Every departure from the ledger must coincide with an owned head or shaft.
        int onRule = 0;
        for (var point : bow.points()) {
            int x = point.x(), y = Math.round(point.y());
            if (x < 0 || x >= w || y < 1 || y >= h - 1) return false;
            if (Math.abs(point.y() - ledgerY(track, x, step)) <= gap * .2f) {
                if (Math.min(
                                gray[(y - 1) * w + x] & 255,
                                Math.min(gray[y * w + x] & 255, gray[(y + 1) * w + x] & 255))
                        < 185) onRule++;
            } else if (x > a.x() + gap * .9f
                    && x < b.x() - gap * .75f
                    && (x < shaft.left() - gap * .18f || x > shaft.right() + gap * .18f))
                return false;
        }
        return onRule >= (length + 1) * .75f;
    }

    /** A ledger below the first head can lead into the upper edge of the next filled head. */
    private boolean ownsLowerLedgerContact(
            PrintedSlurContours.Bow bow, ScoreSlurPages.Span span,
            List<? extends PrintedSlurOwners.Location> heads, StaffPitchTrack track) {
        int ai = span.start().noteIndex(), bi = span.end().noteIndex();
        if (ai >= notes.size() || bi >= notes.size()) return false;
        var first = notes.get(ai);
        var last = notes.get(bi);
        int ledgerStep = last.staffStep();
        if (ledgerStep < 10 || (ledgerStep & 1) != 0 || first.staffStep() != ledgerStep + 1
                || !upperLedgerVoice(first, first) || !upperLedgerVoice(first, last)
                || first.beamCount() < 1 || first.beamCount() != last.beamCount()
                || !take(heads.size() * 8L + 64)) return false;
        PrintedSlurOwners.Location a = null, b = null;
        for (var head : heads) {
            if (head.owner() == ai) a = head;
            if (head.owner() == bi) b = head;
        }
        if (a == null || b == null || a.grace() || b.grace()) return false;
        int left = bow.start().x(), right = bow.end().x();
        float gap = track.at((left + right) * .5f)[1];
        int length = right - left + 1;
        if (gap < 8 || gap > 32 || length < gap * 1.55f || length > gap * 2.6f
                || Math.abs(a.y() - ledgerY(track, a.x(), ledgerStep + 1)) > gap * .2f
                || Math.abs(b.y() - ledgerY(track, b.x(), ledgerStep)) > gap * .2f
                || Math.abs(left - a.x()) > gap * .32f
                || right < b.x() - gap * .55f || right > b.x() + gap * .15f
                || bow.end().y() > b.y() - gap * .30f
                || !take(bow.points().size() * 14L + (long) Math.ceil(gap * gap * 2))) return false;
        if (!PrintedSlurOwners.headBody(gray, w, h, a, gap)
                || !PrintedSlurOwners.headBody(gray, w, h, b, gap)) return false;

        int rule = 0, exposedRule = 0, onHead = 0;
        int flank = Math.round(gap * .30f);
        for (var point : bow.points()) {
            int x = point.x(), y = Math.round(point.y());
            if (x < 0 || x >= w || y < flank || y + flank >= h
                    || Math.min(raw(x, y - 1, 1), Math.min(raw(x, y, 1), raw(x, y + 1, 1))) >= 185)
                return false;
            if (Math.abs(point.y() - ledgerY(track, x, ledgerStep)) <= gap * .20f) {
                rule++;
                if (x > a.x() + gap * .6f && x < b.x() - gap * .6f
                        && raw(x, y - flank, 1) >= 185 && raw(x, y + flank, 1) >= 185) exposedRule++;
            } else if (x >= b.x() - gap * .68f && x <= b.x()
                    && point.y() < b.y() && b.y() - point.y() <= gap * .70f) {
                onHead++;
            } else return false;
        }
        return rule >= length * .65f && exposedRule >= gap * .20f && onHead >= 2;
    }

    private static boolean upperLedgerVoice(ScoreNoteEvent a, ScoreNoteEvent b) {
        return b.kind() == ScoreNoteEvent.Kind.PITCHED
                && b.stemDirection() == -1
                && !b.crossStaffBeam()
                && a.measureIndex() == b.measureIndex()
                && a.staffIndex() == b.staffIndex()
                && a.staffCount() == b.staffCount();
    }

    private static float ledgerY(StaffPitchTrack track, float x, int step) {
        float[] frame = track.at(x);
        return frame[0] - step * frame[1] * .5f;
    }

    /** A main-voice beam can pass under a detached upper grace group. */
    boolean ownsRailUnderGrace(PrintedSlurContours.Bow bow, ScoreSlurPages.Span span,
            List<? extends PrintedSlurOwners.Location> heads, StaffPitchTrack track, byte[] original) {
        if (bow.above() || !track.verified() || original == null || original.length != gray.length) return false;
        int start = span.start().noteIndex(), end = span.end().noteIndex();
        var grace = notes.get(start);
        var principal = notes.get(end);
        if ((grace.articulations() & NoteOrnament.GRACE) == 0
                || (principal.articulations() & NoteOrnament.GRACE) != 0
                || principal.stemDirection() != -1 || principal.beamCount() < 1
                || grace.measureIndex() != principal.measureIndex()
                || grace.staffIndex() != principal.staffIndex() || grace.staffCount() != principal.staffCount())
            return false;
        float gap = track.at(bow.start().x())[1];
        if (gap < 8 || gap > 28 || !take(heads.size() * 8L + (long) (gap * gap * 24))) return false;
        PrintedSlurOwners.Location previous = null, landing = null;
        for (var head : heads) {
            if (head.owner() == end) {
                landing = head;
                continue;
            }
            var note = notes.get(head.owner());
            if (head.x() >= bow.start().x() || bow.start().x() - head.x() > 2.5f * gap
                    || head.grace() || note.stemDirection() != -1 || note.beamCount() < 1
                    || note.crossStaffBeam() || note.measureIndex() != principal.measureIndex()
                    || note.staffIndex() != principal.staffIndex() || note.staffCount() != principal.staffCount())
                continue;
            if (previous == null || head.x() > previous.x()) previous = head;
        }
        return previous != null && landing != null && !principal.crossStaffBeam()
                && coversLowerRail(bow, previous, landing, gap, gray)
                && (gray == original || coversLowerRail(bow, previous, landing, gap, original));
    }

    private boolean coversLowerRail(PrintedSlurContours.Bow bow, PrintedSlurOwners.Location previous,
            PrintedSlurOwners.Location landing, float gap, byte[] ink) {
        var a = PairedTremoloInk.stem(ink, w, h, previous.x(), previous.y(), gap, -1);
        var b = PairedTremoloInk.stem(ink, w, h, landing.x(), landing.y(), gap, -1);
        if (a == null || b == null || b.x() - a.x() < gap * 2 || b.x() - a.x() > gap * 7
                || Math.abs(b.endY() - a.endY()) > gap * .8f
                || Math.abs(bow.end().x() - b.x()) > gap * .3f) return false;
        int inset = Math.round(gap * .23f);
        if (!BeamInkConnectivity.connected(ink, w, h, a.x(), a.endY() - inset,
                b.x(), b.endY() - inset, gap)) return false;
        for (var point : bow.points()) {
            int x = point.x(), y = Math.round(point.y());
            if (x < a.x() || x > b.x() + 1 || x >= w || y < 1 || y >= h) return false;
            float edge = a.endY() + (b.endY() - a.endY()) * (x - a.x()) / (float) (b.x() - a.x());
            if (y > edge + 1 || y < edge - gap * .65f
                    || Math.min(ink[y * w + x] & 255, ink[(y - 1) * w + x] & 255) > 175) return false;
        }
        return true;
    }

    boolean owns(
            PrintedSlurContours.Bow bow,
            ScoreSlurPages.Span span,
            List<? extends PrintedSlurOwners.Location> heads,
            StaffPitchTrack track) {
        if (bow == null
                || span == null
                || heads == null
                || track == null
                || !track.verified()
                || bow.points().size() < 2
                || bow.points().size() > 2048
                || span.start().pageIndex() != span.end().pageIndex()) return false;
        int ai = span.start().noteIndex(), bi = span.end().noteIndex();
        if (ai < 0
                || bi < 0
                || ai >= notes.size()
                || bi >= notes.size()
                || !take(heads.size() * 32L + 64)) return false;
        var na = notes.get(ai);
        var nb = notes.get(bi);
        int count = Math.min(na.beamCount(), nb.beamCount()), direction = bow.above() ? -1 : 1;
        boolean mixedCount = na.beamCount() != nb.beamCount();
        boolean compactTriplePair = count == 3
                && ((na.stemDirection() == 0) != (nb.stemDirection() == 0));
        if (count < 1
                || count > 4
                || (mixedCount && (count != 1 || Math.max(na.beamCount(), nb.beamCount()) != 2))
                || na.kind() != ScoreNoteEvent.Kind.PITCHED
                || nb.kind() != ScoreNoteEvent.Kind.PITCHED
                || na.crossStaffBeam()
                || nb.crossStaffBeam()
                || (na.stemDirection() != -direction
                        && !(compactTriplePair && na.stemDirection() == 0))
                || (nb.stemDirection() != -direction
                        && !(compactTriplePair && nb.stemDirection() == 0))
                || na.measureIndex() != nb.measureIndex()
                || na.staffIndex() != nb.staffIndex()
                || na.staffCount() != nb.staffCount()) return false;
        PrintedSlurOwners.Location a = null, b = null;
        for (var head : heads) {
            if (head.owner() == ai) {
                if (a != null) return false;
                a = head;
            }
            if (head.owner() == bi) {
                if (b != null) return false;
                b = head;
            }
        }
        if (a == null
                || b == null
                || !Float.isFinite(a.x() + a.y() + b.x() + b.y())
                || a.x() < 0
                || b.x() >= w
                || a.y() < 0
                || a.y() >= h
                || b.y() < 0
                || b.y() >= h
                || a.x() >= b.x()
                || a.staffIndex() != na.staffIndex()
                || a.staffCount() != na.staffCount()
                || b.staffIndex() != nb.staffIndex()
                || b.staffCount() != nb.staffCount()) return false;
        float gap = track.at((a.x() + b.x()) * .5f)[1];
        if (!Float.isFinite(gap)
                || gap < 6
                || gap > 64
                || b.x() - a.x() < gap * 1.5
                || b.x() - a.x() > gap * 16) return false;
        if (!take((long) Math.ceil(gap * gap * 80))) return false;
        if (!PrintedSlurOwners.headBody(gray, w, h, a, gap)
                || !PrintedSlurOwners.headBody(gray, w, h, b, gap)) return false;
        Stem sa = stem(a, gap, direction), sb = stem(b, gap, direction);
        if (sa == null || sb == null || sa.right >= sb.left) return false;
        for (var head : heads) {
            if (head.owner() != ai
                    && Math.abs(head.x() - (sa.left + sa.right) * .5f) <= gap * .75f
                    && oriented(Math.round(head.y()), direction) >= sa.start - gap * .6f
                    && oriented(Math.round(head.y()), direction) <= sa.end + gap * .6f)
                return false;
            if (head.owner() != bi
                    && Math.abs(head.x() - (sb.left + sb.right) * .5f) <= gap * .75f
                    && oriented(Math.round(head.y()), direction) >= sb.start - gap * .6f
                    && oriented(Math.round(head.y()), direction) <= sb.end + gap * .6f)
                return false;
        }
        if (compactTriplePair && b.x() - a.x() > gap * 2.3f) return false;
        if (!connectedShaft(sa, direction, compactTriplePair)
                || !connectedShaft(sb, direction, compactTriplePair)) return false;
        if (compactTriplePair && ownsCompactTripleRail(bow, sa, sb, gap, direction)) return true;
        if (count == 2 && direction == 1 && ownsJoinedLowerRails(bow, sa, sb, gap)) return true;
        int first = sa.right + 1, last = sb.left - 1, n = last - first + 1;
        if (n < Math.ceil(gap) || n > 256 || Math.abs(sa.end - sb.end) > gap * 1.5) return false;
        if (!take(
                (long) count * n * n * 64
                        + (long) n * (int) Math.ceil(gap * count * 32)
                        + bow.points().size() * 128L)) return false;
        int[][] top = new int[count][n], bottom = new int[count][n];
        for (int x = first; x <= last; x++) {
            double expected =
                    sa.end + (sb.end - sa.end) * (x - sa.right) / (double) (sb.left - sa.right);
            int lo = (int) Math.floor(expected - gap * (count + 1)),
                    hi = (int) Math.ceil(expected + gap * .35);
            if (lo < 1 || hi >= h - 1) return false;
            var bands = new ArrayList<int[]>();
            int start = -1;
            for (int y = lo; y <= hi + 1; y++) {
                if (y <= hi && raw(x, y, direction) < 165) {
                    if (start < 0) start = y;
                    continue;
                }
                if (start < 0) continue;
                int end = y - 1;
                if (start > lo
                        && end < hi
                        && end - start + 1 >= Math.max(3, Math.ceil(gap * .2))
                        && end - start + 1 <= gap * .8) bands.add(new int[] {start, end});
                start = -1;
            }
            int primary = -1;
            for (int i = 0; i < bands.size(); i++)
                if (Math.abs(bands.get(i)[1] - expected) <= gap * .35) {
                    if (primary >= 0) return false;
                    primary = i;
                }
            if (primary < 0 || primary < count - 1) return false;
            for (int beam = 0; beam < count; beam++) {
                var band = bands.get(primary - beam);
                top[beam][x - first] = band[0];
                bottom[beam][x - first] = band[1];
            }
        }
        if (mixedCount) {
            boolean left = na.beamCount() == 2;
            double slope = (bottom[0][n - 1] - bottom[0][0]) / (double) (n - 1);
            if (!secondaryRailBeyondShaft(left ? sa : sb, left, slope, gap, direction)) return false;
        }
        var certificates = new ArrayList<FiniteParallelBeamBand>();
        var thicknesses = new ArrayList<Integer>();
        for (int beam = 0; beam < count; beam++) {
            int thick = thickness(top[beam], bottom[beam]);
            boolean regular = regular(top[beam], bottom[beam], thick);
            var proof =
                    regular ? FiniteParallelBeamBand.prove(top[beam], bottom[beam], thick) : null;
            if (proof == null && beam > 0) {
                if (regular && !take(n * n * 64L))
                    return false; // A failed old fit already spent its allowance.
                int[][] separated =
                        beamWithStaff(
                                top[beam],
                                bottom[beam],
                                first,
                                gap,
                                direction,
                                track,
                                heads,
                                ai,
                                bi);
                if (separated == null) return false;
                top[beam] = separated[0];
                bottom[beam] = separated[1];
                thick = thickness(top[beam], bottom[beam]);
                if (!regular(top[beam], bottom[beam], thick)) return false;
                proof = FiniteParallelBeamBand.prove(top[beam], bottom[beam], thick);
            }
            if (proof == null) return false;
            if (beam > 0)
                for (int i = 0; i < n; i++) {
                    int gapPixels = top[beam - 1][i] - bottom[beam][i] - 1;
                    if (gapPixels < Math.max(1, gap * .1) || gapPixels > gap) return false;
                }
            if (!contact(sa, top[beam][0], bottom[beam][0], true, direction)
                    || !contact(sb, top[beam][n - 1], bottom[beam][n - 1], false, direction))
                return false;
            for (var prior : certificates) if (!proof.parallelTo(prior)) return false;
            certificates.add(proof);
            thicknesses.add(thick);
        }
        int halo = Math.max(1, (int) Math.ceil(gap * .2));
        for (int beam = 0; beam < count; beam++) {
            boolean all = true;
            for (var point : bow.points()) {
                int x = point.x();
                float y = direction > 0 ? point.y() : h - 1 - point.y();
                int low, high;
                if (x < 0 || x >= w || !Float.isFinite(y)) {
                    all = false;
                    break;
                }
                if (x >= first && x <= last) {
                    int i = x - first;
                    low = top[beam][i];
                    high = bottom[beam][i];
                } else {
                    if (x < sa.left - 1 || x > sb.right + 1) {
                        all = false;
                        break;
                    }
                    int off = x - first;
                    high = certificates.get(beam).terminalCeiling(off);
                    low = certificates.get(beam).terminalFloor(off) - thicknesses.get(beam) + 1;
                }
                if (y < low - halo || y > high + halo) {
                    all = false;
                    break;
                }
                int yy = Math.round(y);
                if (yy < 0 || yy >= h || raw(x, yy, direction) > 205) {
                    all = false;
                    break;
                }
            }
            if (all) return true;
        }
        return false;
    }

    /** A bottom staff rule can merge with the upper rail before both rails meet a soft shaft edge. */
    private boolean ownsJoinedLowerRails(PrintedSlurContours.Bow bow, Stem a, Stem b, float gap) {
        int first = a.right + 1, last = b.left - 2, columns = last - first + 1;
        if (bow.asymmetric() || gap < 10 || gap > 22 || columns < gap * 2.8f || columns > gap * 4.6f) return false;
        int skirt = b.left - 1, junction = b.end - Math.round(gap * .9f);
        if (junction < 0) return false;
        for (int y = junction; y < b.end; y++)
            if (raw(skirt, y, 1) >= 165 || raw(b.left, y, 1) >= 165) return false;
        if (!take(columns * columns * 64L + columns * 70L)) return false;
        int[] low = new int[columns], high = new int[columns], upper = new int[columns];
        for (int x = first; x <= last; x++) {
            int i = x - first;
            float floor = a.end + (b.end - a.end) * (x - a.right) / (float) (b.left - a.right);
            int center = Math.round(floor - gap * .25f);
            if (center < gap || center + gap >= h || raw(x, center, 1) >= 150) return false;
            int top = center, bottom = center;
            while (top > 0 && center - top <= gap && raw(x, top - 1, 1) < 165) top--;
            while (bottom + 1 < h && bottom - center <= gap && raw(x, bottom + 1, 1) < 165) bottom++;
            if (bottom - top + 1 < gap * .39f || bottom - top + 1 > gap * .72f
                    || Math.abs(bottom - floor) > gap * .23f) return false;
            low[i] = top;
            high[i] = bottom;
            int ridge = top - Math.round(gap * .33f);
            if (raw(x, top - 1, 1) < 165 && raw(x, top - 2, 1) < 165) return false;
            int core = 0;
            for (int y = ridge - 1; y <= ridge + 1; y++) if (raw(x, y, 1) < 150) core++;
            if (core < 2) return false;
            upper[i] = ridge;
        }
        int thick = thickness(low, high);
        if (!regular(low, high, thick) || FiniteParallelBeamBand.prove(low, high, thick) == null
                || !contact(a, low[0], high[0], true, 1) || !contact(a, upper[0] - 1, upper[0] + 1, true, 1))
            return false;
        for (int y = upper[columns - 1]; y <= high[columns - 1]; y++)
            if (raw(skirt, y, 1) >= 165 || raw(b.left, y, 1) >= 165) return false;

        int seenInRail = 0, atRightShaft = 0;
        for (var point : bow.points()) {
            int x = point.x(), y = Math.round(point.y());
            if (y < 0 || y >= h) return false;
            if (x >= b.left && x <= b.right && y >= b.start && y <= b.end && raw(x, y, 1) < 150) {
                atRightShaft++;
                continue;
            }
            if (x < first || x > skirt) return false;
            int ridge = upper[Math.min(x - first, columns - 1)];
            if (Math.abs(y - ridge) > gap * .55f) return false;
            for (int yy = Math.min(y, ridge); yy <= Math.max(y, ridge); yy++)
                if (raw(x, yy, 1) > 205) return false;
            seenInRail++;
        }
        return atRightShaft > 0 && seenInRail >= bow.points().size() * .88f;
    }

    private static int thickness(int[] top, int[] bottom) {
        int[] values = new int[top.length];
        for (int i = 0; i < values.length; i++) values[i] = bottom[i] - top[i] + 1;
        Arrays.sort(values);
        return values[values.length / 2];
    }

    private static boolean regular(int[] top, int[] bottom, int thick) {
        for (int i = 0; i < top.length; i++)
            if (Math.abs(bottom[i] - top[i] + 1 - thick) > 1
                    || i > 0
                            && (Math.abs(top[i] - top[i - 1]) > 1
                                    || Math.abs(bottom[i] - bottom[i - 1]) > 1)) return false;
        return true;
    }

    /** A foreground partition, never a background or pixel-removal certificate. */
    private int[][] beamWithStaff(
            int[] top,
            int[] bottom,
            int first,
            float gap,
            int direction,
            StaffPitchTrack track,
            List<? extends PrintedSlurOwners.Location> heads,
            int ai,
            int bi) {
        int n = top.length, last = first + n - 1;
        if (!take((n + (long) Math.ceil(gap * 4)) * (long) Math.ceil(gap * 128))) return null;
        int[][] result = null;
        for (int line = 0; line < 5; line++) {
            int[][] carrier = staffCarrier(first, last, gap, direction, track, line, heads, ai, bi);
            if (carrier == null) continue;
            var exposed = new ArrayList<Integer>();
            int longest = 0, run = 0, joined = 0;
            for (int i = 0; i < n; i++) {
                boolean separate = bottom[i] < carrier[0][i] || top[i] > carrier[1][i];
                if (separate) {
                    exposed.add(bottom[i] - top[i] + 1);
                    longest = Math.max(longest, ++run);
                } else {
                    run = 0;
                    joined++;
                }
            }
            if (longest < Math.max(3, Math.ceil(gap * .2)) || joined < 3) continue;
            Collections.sort(exposed);
            int minimum =
                    Math.max(
                            exposed.get(exposed.size() - 1) - 1,
                            Math.max(3, (int) Math.ceil(gap * .2)));
            int maximum = Math.min(exposed.get(0) + 1, (int) Math.floor(gap * .8));
            // Quantized beam width can vary by one pixel across columns. At each column,
            // intersect EVERY literal partition admitted by the exposed width constraints.
            int[][] common = partition(top, bottom, carrier, first, direction, minimum, maximum);
            if (common == null) continue;
            int[] a = common[0], b = common[1];
            int thick = thickness(a, b);
            if (!regular(a, b, thick))
                continue; // The caller issues the mandatory exact parallel proof.
            if (result != null) return null; // Competing carrier identities stay unknown.
            result = new int[][] {a, b};
        }
        return result;
    }

    private int[][] partition(
            int[] top,
            int[] bottom,
            int[][] carrier,
            int first,
            int direction,
            int minimum,
            int maximum) {
        int[] a = top.clone(), b = bottom.clone();
        for (int i = 0; i < top.length; i++) {
            int lo = carrier[0][i], hi = carrier[1][i];
            if (bottom[i] < lo || top[i] > hi) continue;
            boolean topExposed = top[i] < lo, bottomExposed = bottom[i] > hi;
            if (!topExposed && !bottomExposed) return null;
            int commonTop = Integer.MIN_VALUE, commonBottom = Integer.MAX_VALUE;
            boolean found = false;
            for (int thick = minimum; thick <= maximum; thick++) {
                int aa = top[i], bb = bottom[i];
                if (topExposed && !bottomExposed) bb = top[i] + thick - 1;
                if (bottomExposed && !topExposed) aa = bottom[i] - thick + 1;
                if (aa < 1 || bb >= h - 1) continue;
                boolean valid = true;
                // Every assigned beam pixel remains literal ink. All residual ink in this
                // connected band must belong to the independently observed staff stripe.
                for (int y = Math.min(aa, top[i]); y <= Math.max(bb, bottom[i]); y++) {
                    if (y >= aa && y <= bb) {
                        if (raw(first + i, y, direction) >= 165) {
                            valid = false;
                            break;
                        }
                    } else if (y < lo || y > hi) {
                        valid = false;
                        break;
                    }
                }
                if (valid) {
                    found = true;
                    commonTop = Math.max(commonTop, aa);
                    commonBottom = Math.min(commonBottom, bb);
                }
            }
            if (!found || commonTop > commonBottom) return null;
            a[i] = commonTop;
            b[i] = commonBottom;
        }
        return new int[][] {a, b};
    }

    private int[][] staffCarrier(
            int first,
            int last,
            float gap,
            int direction,
            StaffPitchTrack track,
            int line,
            List<? extends PrintedSlurOwners.Location> heads,
            int ai,
            int bi) {
        int reach = (int) Math.ceil(gap * 2),
                clear = (int) Math.ceil(gap * .6),
                left = first - reach,
                right = last + reach;
        if (left < 1 || right >= w - 1) return null;
        int lowOffset = Integer.MIN_VALUE,
                highOffset = Integer.MAX_VALUE,
                minLow = Integer.MAX_VALUE,
                maxHigh = Integer.MIN_VALUE;
        for (int side = 0; side < 2; side++) {
            int from = side == 0 ? left : last + clear, to = side == 0 ? first - clear : right;
            if (to - from + 1 < Math.max(3, Math.ceil(gap))) return null;
            int[] ruleColumns = new int[5];
            int fullRun = 0, longestFullRun = 0;
            for (int x = from; x <= to; x++) {
                int[] band = staffBand(x, line, gap, direction, track);
                if (band == null) return null;
                ruleColumns[line]++;
                int corroborating = 0;
                for (int other = 0; other < 5; other++)
                    if (other != line && staffBand(x, other, gap, direction, track) != null) {
                        corroborating++;
                        ruleColumns[other]++;
                    }
                if (corroborating == 4) longestFullRun = Math.max(longestFullRun, ++fullRun);
                else fullRun = 0;
                int lo = band[0], hi = band[1];
                lowOffset = Math.max(lowOffset, lo);
                highOffset = Math.min(highOffset, hi);
                minLow = Math.min(minLow, lo);
                maxHigh = Math.max(maxHigh, hi);
            }
            // A track estimate only seeds this search. All five rules must be independently
            // observed on BOTH sides, including when the old track's sampled extent ends here.
            for (int columns : ruleColumns)
                if (columns < Math.max(3, Math.ceil(gap * .3))) return null;
            if (longestFullRun < Math.max(3, Math.ceil(gap * .3))) return null;
        }
        // This optional partition currently certifies a locally straight horizontal rule.
        // Every reference has the SAME literal edges; the old track only seeds the search
        // and never extends its sampled proof or supplies an inferred carrier boundary.
        if (lowOffset != minLow || maxHigh != highOffset) return null;
        int[][] carrier = new int[2][last - first + 1];
        for (var head : heads)
            if (head.owner() != ai && head.owner() != bi && head.x() >= left && head.x() <= right) {
                if (Math.abs(
                                oriented(Math.round(head.y()), direction)
                                        - (lowOffset + highOffset) * .5f)
                        <= gap * .8) return null;
            }
        for (int x = left; x <= right; x++) {
            int lo = lowOffset, hi = highOffset;
            if (lo < 1 || hi >= h - 1) return null;
            for (int y = lo; y <= hi; y++) if (raw(x, y, direction) >= 165) return null;
            if (x >= first && x <= last) {
                carrier[0][x - first] = lo;
                carrier[1][x - first] = hi;
            }
        }
        return carrier;
    }

    private int staffCenter(int x, int line, int direction, StaffPitchTrack track) {
        float[] f = track.at(x);
        float y = f[0] - line * f[1];
        return Math.round(direction > 0 ? y : h - 1 - y);
    }

    private int[] staffBand(int x, int line, float gap, int direction, StaffPitchTrack track) {
        int center = staffCenter(x, line, direction, track),
                radius = (int) Math.ceil(gap * .4),
                lo = center - radius,
                hi = center + radius;
        if (lo < 1 || hi >= h - 1 || raw(x, lo, direction) < 230 || raw(x, hi, direction) < 230)
            return null;
        int first = -1, last = -1, runs = 0;
        boolean prior = false;
        for (int y = lo; y <= hi; y++) {
            boolean ink = raw(x, y, direction) < 165;
            if (ink && !prior) {
                runs++;
                first = y;
            }
            if (ink) last = y;
            prior = ink;
        }
        if (runs != 1
                || first <= lo
                || last >= hi
                || last - first + 1 > Math.max(3, Math.ceil(gap * .3))
                || Math.abs((first + last) * .5f - center) > gap * .2) return null;
        return new int[] {first, last};
    }

    private Stem stem(PrintedSlurOwners.Location head, float gap, int direction) {
        int cy = oriented(Math.round(head.y()), direction),
                edge = Math.round(head.x() - direction * .6f * gap),
                left = w,
                right = -1,
                end = -1,
                start = cy + Math.round(gap * .2f);
        for (int x = Math.max(1, Math.round(edge - gap * .2f));
                x < w - 1 && x <= edge + gap * .2f;
                x++) {
            int hits = 0, total = 0, blank = 0, last = start;
            for (int y = start; y < h - 1 && y <= start + Math.ceil(gap * 7); y++) {
                if (raw(x, y, direction) < 165) {
                    hits++;
                    blank = 0;
                    last = y;
                } else if (++blank >= 2) break;
                total++;
            }
            if (last - cy < gap * 1.7f || last - cy > gap * 7 || hits < total * .9f) continue;
            if (right >= 0 && x != right + 1) return null;
            if (end >= 0 && Math.abs(last - end) > 1) return null;
            left = Math.min(left, x);
            right = x;
            end = Math.max(end, last);
        }
        if (right < left || right - left + 1 > Math.max(3, gap * .35f)) return null;
        return new Stem(left, right, end, start);
    }

    /** Mixed metadata can suppress a bow only when the extra rail continues past its shaft. */
    private boolean secondaryRailBeyondShaft(
            Stem stem, boolean left, double slope, float gap, int direction) {
        int edge = left ? stem.left : stem.right;
        int step = left ? -1 : 1;
        int length = Math.max(3, Math.round(gap * .65f));
        int radius = Math.max(1, Math.round(gap * .24f));
        int minThickness = Math.max(2, (int) Math.ceil(gap * .25f));
        int end = edge + step * length;
        if (end < 1 || end >= w - 1 || !take(length * (2L * radius + 3))) return false;

        int separated = 0;
        for (int offset = 1; offset <= length; offset++) {
            int x = edge + step * offset;
            double primaryEnd = stem.end + step * offset * slope;
            int center = (int) Math.round(primaryEnd - gap);
            if (center - radius < 1 || center + radius >= h - 1) return false;
            int run = 0, longest = 0;
            for (int y = center - radius; y <= center + radius; y++) {
                run = raw(x, y, direction) < 165 ? run + 1 : 0;
                longest = Math.max(longest, run);
            }
            if (longest < minThickness) return false;
            int gutter = (int) Math.round(primaryEnd - gap * .62f);
            if (raw(x, gutter, direction) >= 175) separated++;
        }
        return separated >= Math.ceil(length * .7);
    }

    private boolean contact(Stem stem, int top, int bottom, boolean left, int direction) {
        int x = left ? stem.right : stem.left;
        for (int y = top; y <= bottom; y++)
            for (int dy = -1; dy <= 1; dy++) {
                int yy = y + dy;
                if (yy >= stem.start && yy <= stem.end && raw(x, yy, direction) < 165) return true;
            }
        return false;
    }

    /** Narrow grace rails can merge with neighboring ink at the first and last columns. */
    private boolean ownsCompactTripleRail(
            PrintedSlurContours.Bow bow, Stem left, Stem right, float gap, int direction) {
        int columns = right.left - left.right - 1;
        int terminal = Math.max(1, Math.round(gap * .2f));
        if (columns < gap || bow.bendInGaps() > .45f || bow.asymmetric()
                || Math.abs(bow.start().x() - left.right) > terminal
                || Math.abs(bow.end().x() - right.left) > terminal
                || !take(bow.points().size() * 80L)) return false;

        int railSpacing = Math.round(gap * .47f);
        int gutter = Math.round(railSpacing * .5f);
        int tolerance = Math.max(1, Math.round(gap * .12f));
        int verified = 0;
        for (var point : bow.points()) {
            int x = point.x();
            if (x <= left.right || x >= right.left) continue;
            int y = oriented(Math.round(point.y()), direction);
            for (int shift = -tolerance; shift <= tolerance; shift++) {
                int inner = y + shift;
                if (inner < 1 || inner + 2 * railSpacing >= h - 1) continue;
                if (raw(x, inner, direction) < 140
                        && raw(x, inner + railSpacing, direction) < 140
                        && raw(x, inner + 2 * railSpacing, direction) < 140
                        && raw(x, inner + gutter, direction) >= 175
                        && raw(x, inner + railSpacing + gutter, direction) >= 175) {
                    verified++;
                    break;
                }
            }
        }
        return verified >= columns * .85f && verified >= bow.points().size() * .8f;
    }

    private boolean connectedShaft(Stem stem, int direction) {
        return connectedShaft(stem, direction, false);
    }

    private boolean connectedShaft(Stem stem, int direction, boolean thinAttachment) {
        int width = stem.right - stem.left + 1;
        boolean[] prior = new boolean[width];
        for (int y = stem.start; y <= stem.end; y++) {
            boolean[] next = new boolean[width];
            boolean any = false;
            for (int x = 0; x < width; x++)
                // A miniature shaft can begin inside the antialiased notehead fringe.
                if (raw(stem.left + x, y, direction)
                        < (thinAttachment && y == stem.start ? 210 : 165)) {
                    next[x] =
                            y == stem.start
                                    || prior[x]
                                    || x > 0 && prior[x - 1]
                                    || x + 1 < width && prior[x + 1];
                    any |= next[x];
                }
            if (!any) return false;
            prior = next;
        }
        return true;
    }
}
